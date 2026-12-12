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
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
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
    val shuffle: Boolean = false,
    val repeat: String = "none",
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
    val highResArt: Bitmap? = null,
    val animatedArtFile: File? = null,
    val blurredBg: Bitmap? = null,
    val accentColor: Int? = null,
    val lyrics: LyricsResult? = null,
    val lyricsLoading: Boolean = false,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val clockOffsetMs: Long = 0L,
) {
    val displayArt: Bitmap? get() = highResArt ?: thumb
}

class SolenneClient(
    private val context: Context,
    private val artworkProvider: ArtworkProvider = ItunesArtworkProvider(context),
    private val animatedArtworkProvider: AppleMusicArtworkProvider = AppleMusicArtworkProvider(context),
    private val lyricsProvider: LyricsProvider = LyricsProvider(),
) {
    private val store = AuthStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(SolenneUiState())
    val state: StateFlow<SolenneUiState> = _state

    @Volatile var highResEnabled: Boolean = true
    @Volatile var animatedArtEnabled: Boolean = true
    @Volatile var softVolumeFadeEnabled: Boolean = true

    @Volatile private var ws: WebSocket? = null
    @Volatile private var isConnecting: Boolean = false
    private var currentPairing: SavedPairing? = null
    private var pendingPairCode: String? = null
    private var pendingHost: String? = null
    private var lastObservedCertFp: String? = null

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var reconnectJob: Job? = null
    private var lanScanJob: Job? = null
    private var fadeJob: Job? = null
    @Volatile private var fadeRestoreVolume: Int? = null
    private var pingJob: Job? = null
    private var artworkJob: Job? = null
    private var animatedJob: Job? = null
    private var lyricsJob: Job? = null
    private var backoffMs = 1000L

    fun start() {
        scope.launch {
            currentPairing = store.load()
            val savedHost = currentPairing?.host.orEmpty()
            _state.update {
                it.copy(
                    isPaired = currentPairing != null,
                    discoveredHost = it.discoveredHost.ifBlank { savedHost },
                )
            }
            startMdnsDiscovery()
            if (currentPairing == null) {
                startLanScan()
            } else {
                currentPairing?.let { connect(it.host, it.certFp, pairCode = null) }
            }
        }
    }

    fun rescanForPc() {
        scope.launch {
            _state.update { it.copy(statusText = "Scanning Wi-Fi for PC...", errorText = null) }
            stopMdnsDiscovery()
            startMdnsDiscovery()
            startLanScan()
        }
    }

    fun refreshAnimatedArtIfEnabled() {
        val t = _state.value.track ?: return
        if (animatedArtEnabled && _state.value.animatedArtFile == null) {
            fetchAnimatedForTrack(t)
        } else if (!animatedArtEnabled && _state.value.animatedArtFile != null) {
            animatedJob?.cancel()
            _state.update { it.copy(animatedArtFile = null) }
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
            artworkJob?.cancel()
            animatedJob?.cancel()
            lyricsJob?.cancel()
            val oldWs = ws
            ws = null
            isConnecting = false
            oldWs?.close(1000, "unpair")
            val lastHost = _state.value.discoveredHost.ifBlank { currentPairing?.host.orEmpty() }
            currentPairing = null
            store.clear()
            _state.value = SolenneUiState(
                isPaired = false,
                statusText = "Scanning Wi-Fi for PC...",
                discoveredHost = lastHost,
            )
            stopMdnsDiscovery()
            startMdnsDiscovery()
            startLanScan()
        }
    }

    fun sendCommand(id: String, value: Any? = null) {
        val socket = ws ?: return
        val obj = JSONObject().put("type", "command").put("id", id)
        if (value != null) obj.put("value", value)
        socket.send(obj.toString())
    }

    private fun cancelActiveFade(restoreTarget: Boolean = false) {
        fadeJob?.cancel()
        fadeJob = null
        val saved = fadeRestoreVolume
        fadeRestoreVolume = null
        if (restoreTarget && saved != null) {
            sendCommand("volume_set", saved.coerceIn(0, 100))
        }
    }

    fun playPause() {
        val cur = _state.value
        val activeVol = fadeRestoreVolume ?: cur.volume
        if (!softVolumeFadeEnabled || !cur.isConnected || cur.isMuted || activeVol <= 4) {
            cancelActiveFade(restoreTarget = false)
            sendCommand("media_play_pause")
            return
        }
        val wasPlaying = cur.playback.state == "playing"
        fadeJob?.cancel()
        fadeRestoreVolume = activeVol
        fadeJob = scope.launch {
            try {
                if (wasPlaying) {
                    val steps = 6
                    for (i in 1..steps) {
                        val v = ((activeVol * (steps - i)) / steps).coerceAtLeast(0)
                        sendCommand("volume_set", v)
                        delay(48L)
                    }
                    sendCommand("media_play_pause")
                    delay(90L)
                    sendCommand("volume_set", activeVol)
                } else {
                    sendCommand("volume_set", 0)
                    delay(35L)
                    sendCommand("media_play_pause")
                    val steps = 7
                    for (i in 1..steps) {
                        delay(52L)
                        val v = ((activeVol * i) / steps).coerceIn(0, activeVol)
                        sendCommand("volume_set", v)
                    }
                }
            } finally {
                fadeRestoreVolume = null
            }
        }
    }

    fun nextTrack() = sendCommand("media_next")
    fun prevTrack() = sendCommand("media_prev")
    fun toggleShuffle() = sendCommand("media_toggle_shuffle")
    fun cycleRepeat() = sendCommand("media_cycle_repeat")
    fun seekTo(ms: Long) = sendCommand("media_seek", ms.coerceAtLeast(0L))
    fun setVolume(pct: Int) {
        cancelActiveFade(restoreTarget = false)
        sendCommand("volume_set", pct.coerceIn(0, 100))
    }
    fun stepVolume(delta: Int) {
        cancelActiveFade(restoreTarget = false)
        sendCommand("volume_step", delta)
    }
    fun toggleMute() {
        cancelActiveFade(restoreTarget = false)
        sendCommand("volume_toggle_mute")
    }

    fun stop() {
        reconnectJob?.cancel()
        lanScanJob?.cancel()
        cancelActiveFade(restoreTarget = false)
        pingJob?.cancel()
        artworkJob?.cancel()
        animatedJob?.cancel()
        lyricsJob?.cancel()
        val oldWs = ws
        ws = null
        isConnecting = false
        oldWs?.close(1000, "stop")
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

        val prevWs = ws
        ws = null
        prevWs?.close(1000, "reconnect")

        isConnecting = true
        pendingPairCode = pairCode
        pendingHost = host
        lastObservedCertFp = null

        val client = buildClient(pinnedFp)
        val req = Request.Builder().url("wss://$host:9443").build()
        _state.update { it.copy(statusText = "Connecting to $host...") }

        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket !== ws) return
                backoffMs = 1000L
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (webSocket !== ws) return
                handleMessage(webSocket, text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (webSocket !== ws) return
                isConnecting = false
                pingJob?.cancel()
                _state.update {
                    it.copy(
                        isConnected = false,
                        statusText = "Waiting for PC...",
                        playback = it.playback.copy(state = "paused", rate = 0.0),
                        errorText = if (pendingPairCode != null) t.message else null,
                    )
                }
                if (currentPairing != null) scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket !== ws) return
                isConnecting = false
                pingJob?.cancel()
                _state.update {
                    it.copy(
                        isConnected = false,
                        statusText = "Disconnected",
                        playback = it.playback.copy(state = "paused", rate = 0.0),
                    )
                }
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
                isConnecting = false
                _state.update {
                    it.copy(isPaired = true, isConnected = true, errorText = null, statusText = "Connected")
                }
                startPingLoop(socket)
            }
            "ack" -> {
                if (obj.optString("ref_type") == "auth") {
                    isConnecting = false
                    _state.update {
                        it.copy(isConnected = true, errorText = null, statusText = "Connected")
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
                val id = obj.optString("id")
                val title = obj.optString("title")
                if (id.isEmpty() && title.isEmpty()) {
                    artworkJob?.cancel()
                    animatedJob?.cancel()
                    lyricsJob?.cancel()
                    _state.update {
                        it.copy(
                            track = null,
                            thumb = null,
                            highResArt = null,
                            animatedArtFile = null,
                            blurredBg = null,
                            accentColor = null,
                            lyrics = null,
                            lyricsLoading = false,
                            playback = PlaybackInfo(state = "stopped", positionMs = 0L, rate = 0.0),
                        )
                    }
                    return
                }
                val track = TrackInfo(
                    id = id,
                    title = title,
                    artist = obj.optString("artist"),
                    album = obj.optString("album"),
                    durationMs = obj.optLong("duration_ms", 0L),
                    source = obj.optString("source"),
                )
                val sameTrack = _state.value.track?.id == track.id
                _state.update {
                    if (sameTrack) it.copy(track = track)
                    else it.copy(
                        track = track,
                        highResArt = null,
                        animatedArtFile = null,
                        lyrics = null,
                        lyricsLoading = true,
                    )
                }
                if (!sameTrack) {
                    if (highResEnabled) fetchHighResForTrack(track)
                    if (animatedArtEnabled) fetchAnimatedForTrack(track)
                    fetchLyricsForTrack(track)
                }
            }
            "playback" -> {
                val pb = PlaybackInfo(
                    state = obj.optString("state", "stopped"),
                    positionMs = obj.optLong("position_ms", 0L),
                    rate = obj.optDouble("rate", 0.0),
                    updatedAtMs = obj.optLong("updated_at_ms", System.currentTimeMillis()),
                    shuffle = obj.optBoolean("shuffle", false),
                    repeat = obj.optString("repeat", "none"),
                )
                _state.update { it.copy(playback = pb) }
            }
            "volume" -> {
                val master = obj.optInt("master", 50).coerceIn(0, 100)
                val muted = obj.optBoolean("muted", false)
                _state.update { it.copy(volume = master, isMuted = muted) }
            }
            "artwork_thumb" -> {
                val trackId = obj.optString("track_id")
                val b64 = obj.optString("data_b64")
                if (b64.isNotEmpty()) {
                    val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                    val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    if (bmp != null) {
                        scope.launch(Dispatchers.Default) {
                            val blurred = createStaticBlurredBackground(bmp)
                            val accent = extractAccentColor(bmp)
                            _state.update { cur ->
                                if (cur.track?.id == trackId || cur.track == null) {
                                    cur.copy(
                                        thumb = bmp,
                                        blurredBg = cur.highResArt?.let { cur.blurredBg } ?: blurred,
                                        accentColor = cur.highResArt?.let { cur.accentColor } ?: accent,
                                    )
                                } else cur
                            }
                        }
                    }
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

    private fun fetchHighResForTrack(track: TrackInfo) {
        artworkJob?.cancel()
        artworkJob = scope.launch {
            val highRes = artworkProvider.fetchHighRes(track) ?: return@launch
            val (blurred, accent) = withContext(Dispatchers.Default) {
                Pair(createStaticBlurredBackground(highRes), extractAccentColor(highRes))
            }
            _state.update { cur ->
                if (cur.track?.id == track.id) {
                    cur.copy(highResArt = highRes, blurredBg = blurred, accentColor = accent)
                } else cur
            }
        }
    }

    private fun fetchAnimatedForTrack(track: TrackInfo) {
        animatedJob?.cancel()
        animatedJob = scope.launch {
            val mp4 = animatedArtworkProvider.fetchAnimatedMp4(track) ?: return@launch
            _state.update { cur ->
                if (cur.track?.id == track.id && animatedArtEnabled) {
                    cur.copy(animatedArtFile = mp4)
                } else cur
            }
        }
    }

    private fun fetchLyricsForTrack(track: TrackInfo) {
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val fetched = lyricsProvider.fetchLyrics(track)
            _state.update { cur ->
                if (cur.track?.id == track.id) {
                    cur.copy(lyrics = fetched, lyricsLoading = false)
                } else cur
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
            // If PC IP changed on DHCP or mDNS missed it, probe LAN in background
            if (backoffMs >= 4000L && (lanScanJob == null || lanScanJob?.isActive == false)) {
                startLanScan()
            }
            connect(p.host, p.certFp, pairCode = null)
        }
    }

    private fun onPcHostFound(ip: String) {
        val clean = ip.substringBefore('%').trim()
        // Reject IPv6 / loopback / empty so wss://<ip>:9443 always gets a valid LAN IPv4
        if (clean.isEmpty() || clean.contains(':') || clean.startsWith("127.")) return
        _state.update { cur ->
            cur.copy(
                discoveredHost = clean,
                statusText = if (!cur.isPaired) "Found PC at $clean" else cur.statusText,
            )
        }
        val p = currentPairing
        if (p != null) {
            val hostChanged = p.host != clean
            if (hostChanged) {
                currentPairing = p.copy(host = clean)
                scope.launch { store.updateHost(clean) }
            }
            if (hostChanged || (!_state.value.isConnected && !isConnecting)) {
                connect(clean, p.certFp, pairCode = null)
            }
        }
    }

    private fun getLocalWifiIpv4(): String? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            var fallback: String? = null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (iface.name.startsWith("wlan", ignoreCase = true)) return@runCatching ip
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        }.getOrNull()
    }

    /**
     * Fast parallel /24 LAN TCP probe on port 9443 (finishes in < 0.7s).
     * Automatically finds the Solenne PC daemon even when Wi-Fi routers or Windows Firewall drop mDNS (UDP 5353).
     */
    private fun startLanScan() {
        lanScanJob?.cancel()
        lanScanJob = scope.launch(Dispatchers.IO) {
            val localIp = getLocalWifiIpv4() ?: return@launch
            val parts = localIp.split('.')
            if (parts.size != 4) return@launch
            val prefix = "${parts[0]}.${parts[1]}.${parts[2]}."
            val selfOctet = parts[3].toIntOrNull() ?: -1

            // Probe in 4 concurrent batches of 64 IPs to stay gentle on Redmi 8 sockets
            val found = java.util.concurrent.atomic.AtomicReference<String?>(null)
            for (batchStart in 1..254 step 64) {
                if (found.get() != null || !isActive) break
                val batchEnd = minOf(batchStart + 63, 254)
                coroutineScope {
                    for (last in batchStart..batchEnd) {
                        if (last == selfOctet) continue
                        launch {
                            if (found.get() != null) return@launch
                            val candidate = "$prefix$last"
                            val reachable = runCatching {
                                Socket().use { s ->
                                    s.connect(InetSocketAddress(candidate, 9443), 260)
                                    true
                                }
                            }.getOrDefault(false)
                            if (reachable && found.compareAndSet(null, candidate)) {
                                onPcHostFound(candidate)
                            }
                        }
                    }
                }
            }
            if (found.get() == null && !_state.value.isPaired && _state.value.discoveredHost.isBlank()) {
                _state.update { it.copy(statusText = "PC not found on Wi-Fi. Check 'cargo run' or enter IP manually.") }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun startMdnsDiscovery() {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (multicastLock == null) {
            multicastLock = wifi?.createMulticastLock("solenne_mdns")?.apply {
                setReferenceCounted(false)
            }
        }
        runCatching { if (multicastLock?.isHeld == false) multicastLock?.acquire() }
        nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                runCatching {
                    nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val ipv4 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                info.hostAddresses
                                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                                    ?.hostAddress
                            } else {
                                null
                            } ?: info.host?.hostAddress
                            if (ipv4 != null) onPcHostFound(ipv4)
                        }
                    })
                }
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
        discoveryListener = null
        multicastLock?.let { if (it.isHeld) runCatching { it.release() } }
    }
}
