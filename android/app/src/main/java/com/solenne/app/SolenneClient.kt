package com.solenne.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.*
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

data class TrackInfo(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val source: String = "",
)

data class PlaybackInfo(
    val state: String = "stopped",
    val positionMs: Long = 0L,
    val rate: Double = 0.0,
    val updatedAtMs: Long = 0L,
)

data class SolenneUiState(
    val isPaired: Boolean = false,
    val isConnected: Boolean = false,
    val statusText: String = "Searching for PC...",
    val discoveredHost: String = "",
    val errorText: String? = null,
    val track: TrackInfo? = null,
    val playback: PlaybackInfo = PlaybackInfo(),
    val thumb: Bitmap? = null,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val clockOffsetMs: Long = 0L,
)

class SolenneClient(private val context: Context) {
    private val store = AuthStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(SolenneUiState())
    val state: StateFlow<SolenneUiState> = _state

    private var ws: WebSocket? = null
    private var currentPairing: SavedPairing? = null
    private var pendingPairCode: String? = null
    private var pendingHost: String? = null
    private var lastObservedCertFp: String? = null

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var reconnectJob: Job? = null
    private var pingJob: Job? = null
    private var backoffMs = 1000L

    fun start() {
        scope.launch {
            currentPairing = store.load()
            _state.update { it.copy(isPaired = currentPairing != null) }
            startMdnsDiscovery()
            currentPairing?.let { connect(it.host, it.certFp, pairCode = null) }
        }
    }

    fun pair(host: String, code: String) {
        val cleanHost = host.trim()
        val cleanCode = code.trim()
        if (cleanHost.isEmpty() || cleanCode.length != 6) {
            _state.update { it.copy(errorText = "PC IP aur 6-digit code dono dalo.") }
            return
        }
        _state.update { it.copy(errorText = null, statusText = "Pairing with $cleanHost...") }
        connect(cleanHost, pinnedFp = null, pairCode = cleanCode)
    }

    fun unpair() {
        scope.launch {
            reconnectJob?.cancel()
            pingJob?.cancel()
            ws?.close(1000, "unpair")
            ws = null
            currentPairing = null
            store.clear()
            _state.value = SolenneUiState(
                isPaired = false,
                statusText = "Unpaired. Enter code to pair again.",
                discoveredHost = _state.value.discoveredHost,
            )
        }
    }

    fun sendCommand(id: String, value: Any? = null) {
        val socket = ws ?: return
        val obj = JSONObject().put("type", "command").put("id", id)
        if (value != null) obj.put("value", value)
        socket.send(obj.toString())
    }

    fun playPause() = sendCommand("media_play_pause")
    fun nextTrack() = sendCommand("media_next")
    fun prevTrack() = sendCommand("media_prev")
    fun seekTo(ms: Long) = sendCommand("media_seek", ms.coerceAtLeast(0L))
    fun setVolume(pct: Int) = sendCommand("volume_set", pct.coerceIn(0, 100))
    fun stepVolume(delta: Int) = sendCommand("volume_step", delta)
    fun toggleMute() = sendCommand("volume_toggle_mute")

    fun stop() {
        reconnectJob?.cancel()
        pingJob?.cancel()
        ws?.close(1000, "stop")
        stopMdnsDiscovery()
        scope.cancel()
    }

    private fun buildClient(pinnedFp: String?): OkHttpClient {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val cert = chain?.firstOrNull() ?: throw CertificateException("No server cert")
                val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                val fp = digest.joinToString("") { "%02x".format(it) }
                lastObservedCertFp = fp
                if (pinnedFp != null && !fp.equals(pinnedFp, ignoreCase = true)) {
                    throw CertificateException("PC certificate mismatch!")
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(trustManager), SecureRandom())

        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    private fun connect(host: String, pinnedFp: String?, pairCode: String?) {
        reconnectJob?.cancel()
        pingJob?.cancel()
        ws?.cancel()

        pendingPairCode = pairCode
        pendingHost = host
        lastObservedCertFp = null

        val client = buildClient(pinnedFp)
        val req = Request.Builder().url("wss://$host:9443").build()
        _state.update { it.copy(statusText = "Connecting to $host...") }

        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                backoffMs = 1000L
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(webSocket, text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                pingJob?.cancel()
                _state.update {
                    it.copy(
                        isConnected = false,
                        statusText = "Waiting for PC...",
                        errorText = if (pendingPairCode != null) t.message else null,
                    )
                }
                if (currentPairing != null) scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                pingJob?.cancel()
                _state.update { it.copy(isConnected = false, statusText = "Disconnected") }
                if (currentPairing != null) scheduleReconnect()
            }
        })
    }

    private fun handleMessage(socket: WebSocket, text: String) {
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (obj.optString("type")) {
            "hello" -> {
                val code = pendingPairCode
                if (code != null) {
                    val req = JSONObject()
                        .put("type", "pair_verify")
                        .put("code", code)
                        .put("device_name", Build.MODEL ?: "Android")
                    socket.send(req.toString())
                } else {
                    val token = currentPairing?.token ?: return
                    val req = JSONObject()
                        .put("type", "auth")
                        .put("token", token)
                    socket.send(req.toString())
                }
            }
            "pair_ok" -> {
                val token = obj.optString("token")
                val host = pendingHost ?: return
                val fp = lastObservedCertFp ?: return
                pendingPairCode = null
                val saved = SavedPairing(host, token, fp)
                currentPairing = saved
                scope.launch { store.save(saved) }
                _state.update {
                    it.copy(isPaired = true, isConnected = true, errorText = null, statusText = "Connected • Wi-Fi")
                }
                startPingLoop(socket)
            }
            "ack" -> {
                if (obj.optString("ref_type") == "auth") {
                    _state.update {
                        it.copy(isConnected = true, errorText = null, statusText = "Connected • Wi-Fi")
                    }
                    startPingLoop(socket)
                }
            }
            "error" -> {
                val code = obj.optString("code")
                val msg = obj.optString("message", "Error")
                _state.update { it.copy(errorText = msg) }
                if (code == "unauthorized") unpair()
            }
            "track" -> {
                val track = TrackInfo(
                    id = obj.optString("id"),
                    title = obj.optString("title"),
                    artist = obj.optString("artist"),
                    album = obj.optString("album"),
                    durationMs = obj.optLong("duration_ms", 0L),
                    source = obj.optString("source"),
                )
                _state.update { it.copy(track = track) }
            }
            "playback" -> {
                val pb = PlaybackInfo(
                    state = obj.optString("state", "paused"),
                    positionMs = obj.optLong("position_ms", 0L),
                    rate = obj.optDouble("rate", 0.0),
                    updatedAtMs = obj.optLong("updated_at_ms", System.currentTimeMillis()),
                )
                _state.update { it.copy(playback = pb) }
            }
            "volume" -> {
                val master = obj.optInt("master", 50).coerceIn(0, 100)
                val muted = obj.optBoolean("muted", false)
                _state.update { it.copy(volume = master, isMuted = muted) }
            }
            "artwork_thumb" -> {
                val b64 = obj.optString("data_b64")
                if (b64.isNotEmpty()) {
                    val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                    val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    if (bmp != null) _state.update { it.copy(thumb = bmp) }
                }
            }
            "pong" -> {
                val now = System.currentTimeMillis()
                val clientTs = obj.optLong("client_ts_ms", now)
                val serverTs = obj.optLong("server_ts_ms", now)
                val rtt = (now - clientTs).coerceAtLeast(0)
                val offset = serverTs - (clientTs + rtt / 2)
                _state.update { it.copy(clockOffsetMs = offset) }
            }
        }
    }

    private fun startPingLoop(socket: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive) {
                val ping = JSONObject()
                    .put("type", "ping")
                    .put("client_ts_ms", System.currentTimeMillis())
                socket.send(ping.toString())
                delay(15_000)
            }
        }
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(15_000)
            val p = currentPairing ?: return@launch
            connect(p.host, p.certFp, pairCode = null)
        }
    }

    @Suppress("DEPRECATION")
    private fun startMdnsDiscovery() {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        multicastLock = wifi?.createMulticastLock("solenne_mdns")?.apply {
            setReferenceCounted(true)
            acquire()
        }
        nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val ip = info.host?.hostAddress ?: return
                        _state.update { it.copy(discoveredHost = ip) }
                        val p = currentPairing
                        if (p != null && !_state.value.isConnected) {
                            if (p.host != ip) {
                                currentPairing = p.copy(host = ip)
                                scope.launch { store.updateHost(ip) }
                            }
                            connect(ip, p.certFp, pairCode = null)
                        }
                    }
                })
            }
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discoveryListener = listener
        runCatching {
            nsdManager?.discoverServices("_solenne._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun stopMdnsDiscovery() {
        discoveryListener?.let { runCatching { nsdManager?.stopServiceDiscovery(it) } }
        multicastLock?.let { if (it.isHeld) it.release() }
    }
}
