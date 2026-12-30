package com.solenne.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.BatteryManager
import android.os.SystemClock
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

@Immutable
data class TrackInfo(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val source: String = "",
)

@Immutable
data class PlaybackInfo(
    val state: String = "stopped",
    val positionMs: Long = 0L,
    val rate: Double = 0.0,
    val updatedAtMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: String = "none",
    val receivedAtElapsedMs: Long = SystemClock.elapsedRealtime(),
)

@Immutable
data class DeckButtonInfo(
    val id: String,
    val name: String,
    val icon: String = "spark",
    val color: String = "neutral",
    val size: String = "1x1",
    val action: String = "",
    val target: String = "",
    val col: Int = -1,
    val row: Int = -1,
    val iconDataUrl: String = "",
    val toggleMode: String = "",
    val holdToConfirm: Boolean = false,
)

@Immutable
data class DeckPageInfo(
    val id: String,
    val name: String,
    val buttons: List<DeckButtonInfo> = emptyList(),
)

@Immutable
data class DeckProfileInfo(
    val id: String,
    val name: String,
    val pages: List<DeckPageInfo> = emptyList(),
)

@Immutable
data class AppAudioSessionInfo(
    val id: String,
    val name: String,
    val pid: Int = 0,
    val volume: Int = 100,
    val muted: Boolean = false,
)

@Immutable
data class HourlyForecastInfo(
    val hour: Int,
    val tempC: Double,
    val weatherCode: Int,
    val precipProb: Int,
    val isDay: Boolean,
)

@Immutable
data class SyncedWeatherInfo(
    val clock24h: Boolean = false,
    val clockShowSeconds: Boolean = false,
    val clockFace: String = "matrix_dot",
    val showHourly: Boolean = true,
    val showNowPlaying: Boolean = true,
    val pixelShift: Boolean = true,
    val nightDim: Boolean = true,
    val nightStartHour: Int = 23,
    val nightEndHour: Int = 7,
    val bgMode: String = "weather_sky",
    val bgPreset: String = "amber",
    val clockFont: String = "sans",
    val digitStyle: String = "solid",
    val accent: String = "auto",
    val nightRed: Boolean = true,
    val bgDim: Int = 35,
    val clockOpacity: Int = 100,
    val clockWeight: Int = 700,
    val clockScale: Float = 1.0f,
    val clockStretchY: Float = 1.0f,
    val depthEffect: Boolean = false,
    val depthThreshold: Int = 52,
    val weatherUnit: String = "C",
    val city: String = "",
    val tempC: Double = 0.0,
    val feelsLikeC: Double = 0.0,
    val highC: Double = 0.0,
    val lowC: Double = 0.0,
    val humidityPct: Int = 0,
    val windKmh: Double = 0.0,
    val weatherCode: Int = 0,
    val precipProbPct: Int = 0,
    val uvIndex: Double = 0.0,
    val sunrise: String = "",
    val sunset: String = "",
    val condition: String = "",
    val isDay: Boolean = true,
    val updatedAtMs: Long = 0L,
    val hourly: List<HourlyForecastInfo> = emptyList(),
    val hasWeather: Boolean = false,
    val fromCache: Boolean = false,
)

@Immutable
data class DriveInfoItem(
    val letter: String,
    val label: String,
    val usedGb: Float,
    val totalGb: Float,
)

@Immutable
data class MonitorInfoItem(
    val name: String,
    val width: Int,
    val height: Int,
    val primary: Boolean,
    val brightness: Int = 75,
    val backend: String = "DDC/CI",
    val isInternal: Boolean = false,
)

@Immutable
data class TopProcessInfo(
    val name: String,
    val value: Float,
    val display: String,
)

@Immutable
data class SystemStatsInfo(
    val cpuPct: Float = 0f,
    val ramUsedGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val ramPct: Float = 0f,
    val gpuName: String = "",
    val gpuPct: Float = 0f,
    val gpuTempC: Float? = null,
    val gpuVramUsedMb: Float = 0f,
    val gpuVramTotalMb: Float = 0f,
    val gpuPowerW: Float? = null,
    val cpuTempC: Float? = null,
    val netDownMbps: Float = 0f,
    val netUpMbps: Float = 0f,
    val diskReadMbps: Float = 0f,
    val diskWriteMbps: Float = 0f,
    val drives: List<DriveInfoItem> = emptyList(),
    val monitors: List<MonitorInfoItem> = emptyList(),
    val recycleBinBytes: Long = 0L,
    val recycleBinItems: Long = 0L,
    val batteryPct: Int? = null,
    val batteryCharging: Boolean = false,
    val foregroundHwnd: Long = 0L,
    val obsConnected: Boolean = false,
    val obsRecording: Boolean = false,
    val obsRecordingMs: Long = 0L,
    val obsStreaming: Boolean = false,
    val obsScene: String = "",
    val topCpuName: String = "",
    val topCpuPct: Float = 0f,
    val topRamName: String = "",
    val topRamDisplay: String = "",
)

@Immutable
data class WindowItemInfo(
    val hwnd: Long,
    val title: String,
    val process: String,
    val icon: String = "",
)

@Immutable
data class ClipboardEntryInfo(
    val text: String,
    val tsMs: Long,
)

@Immutable
data class NotificationItemInfo(
    val title: String,
    val body: String,
    val tsMs: Long,
    val level: String,
)

@Immutable
data class FaceDeckItem(
    val id: String,
    val name: String,
    val badge: String = "",
    val background: String = "",
    val thumbnailDataUrl: String = "",
    val presetJson: String = "",
)

data class PairingUriParams(
    val host: String,
    val port: Int,
    val fp: String,
    val secret: String,
)

internal fun parsePairingUri(raw: String): PairingUriParams? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.length > 1024) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!"solenne".equals(uri.scheme, ignoreCase = true)) return null
    if (!"pair".equals(uri.host, ignoreCase = true)) return null
    if (uri.rawUserInfo != null || uri.rawFragment != null) return null
    val rawPath = uri.rawPath.orEmpty()
    if (rawPath.isNotEmpty() && rawPath != "/") return null
    val query = uri.rawQuery ?: return null
    val params = LinkedHashMap<String, String>()
    for (part in query.split('&')) {
        if (part.isEmpty()) continue
        val eq = part.indexOf('=')
        if (eq <= 0) return null
        val k = runCatching { URLDecoder.decode(part.substring(0, eq), "UTF-8") }.getOrNull() ?: return null
        val v = runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrNull() ?: return null
        if (params.containsKey(k)) return null
        params[k] = v
    }
    if (params["v"] != "2") return null
    val host = params["host"]?.trim() ?: return null
    if (!SolenneSecurityUtils.isValidSolenneHost(host)) return null
    val portStr = params["port"]
    val port = if (portStr.isNullOrBlank()) 9443 else portStr.toIntOrNull() ?: return null
    if (port !in 1..65535) return null
    val fp = params["fp"]?.trim()?.lowercase(Locale.ROOT) ?: return null
    if (!SolenneSecurityUtils.isValidHex64(fp)) return null
    val secret = params["secret"]?.trim()?.lowercase(Locale.ROOT) ?: return null
    if (!SolenneSecurityUtils.isValidHex32(secret)) return null
    return PairingUriParams(host = host, port = port, fp = fp, secret = secret)
}

internal fun computePairingSas(
    certFp: String,
    serverNonce: String,
    clientNonce: String,
    code: String,
): String {
    val input = "solenne-sas-v1\u0000" +
        certFp.lowercase(Locale.ROOT) + "|" +
        serverNonce.lowercase(Locale.ROOT) + "|" +
        clientNonce.lowercase(Locale.ROOT) + "|" +
        code
    val digest = SolenneSecurityUtils.sha256Bytes(input.toByteArray(Charsets.UTF_8))
    val hex = SolenneSecurityUtils.bytesToHex(digest.copyOfRange(0, 8)).uppercase(Locale.ROOT)
    return "${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}"
}

internal fun verifyAssetDigestMatches(hash: String, dataBytes: ByteArray): Boolean {
    if (!SolenneSecurityUtils.isValidAssetHash(hash)) return false
    val actual = SolenneSecurityUtils.sha256Hex(dataBytes)
    return if (hash.length == 64) {
        SolenneSecurityUtils.constantTimeEqualsHex(actual, hash)
    } else {
        SolenneSecurityUtils.constantTimeEqualsAscii(actual.take(hash.length), hash)
    }
}

internal fun shouldAcceptPairOk(
    isQrPinned: Boolean,
    isManualCode: Boolean,
    @Suppress("UNUSED_PARAMETER") sasVerified: Boolean,
): Boolean = isQrPinned || isManualCode


data class RemotePhoneSettings(
    val nonce: Long = 0L,
    val layoutMode: Int = 1,
    val coverStyle: String = "canvas",
    val cinemaAnimMode: String = "studio",
    val mvAnimMode: String = "flow",
    val artSizeScale: Float = 1.0f,
    val artCornerDp: Int = 22,
    val bgDimAlpha: Float = 0.72f,
    val standbyClockSizeSp: Int = 24,
    val autoPosterDelaySec: Int = 0,
    val animatedArtEnabled: Boolean = true,
    val highResArtEnabled: Boolean = true,
    val useBlurredBg: Boolean = true,
    val dynamicAccentEnabled: Boolean = true,
    val audioVisualizerEnabled: Boolean = true,
    val showSourceLabel: Boolean = true,
    val showShuffleRepeat: Boolean = true,
    val showRemainingTime: Boolean = false,
    val liteVisualsEnabled: Boolean = false,
    val dockShowClock: Boolean = false,
    val standbyClockEnabled: Boolean = true,
    val posterModeEnabled: Boolean = true,
    val pauseWhenMutedEnabled: Boolean = false,
    val softVolumeFadeEnabled: Boolean = true,
    val lyricsSizeSp: Int = 22,
    val lyricsSpacingDp: Int = 16,
    val lyricsOffsetMs: Int = 0,
    val standardLyricsWeight: Int = 700,
    val lyricsAlignment: String = "center",
    val lyricsAnimMode: String = "smooth",
    val lyricsRomanizedMode: String = "off",
    val standardLyricsFont: String = "inter",
    val lyricsFontMode: String = "random",
    val lyricsColorMode: String = "dynamic",
    val lyricsWordSync: Boolean = true,
    val lyricsFocusSpotlight: Boolean = true,
    val lyricsBlurInactive: Boolean = true,
    val lyricsLineScale: Boolean = true,
    val lyricsBeatJumpEnabled: Boolean = true,
    val lyricsGapDots: Boolean = true,
    val lyricsTapToSeek: Boolean = true,
    val lyricsCanvasBgEnabled: Boolean = true,
    val lyricsHidePlayed: Boolean = false,
    val lyricsHideUnplayed: Boolean = false,
    val dockBgDimPct: Int = 30,
    val faceAutoCycleMin: Int = 0,
    val nightClockDelaySec: Int = 12,
    val dockIdleTimeoutSec: Int = 300,
    val clock24Hour: Boolean = false,
    val faceNowPlayingLineEnabled: Boolean = true,
    val dockModeEnabled: Boolean = true,
    val dockDimOnPcLock: Boolean = true,
    val nightClockModeEnabled: Boolean = true,
    val oledBurnInProtection: Boolean = true,
    val autoSwitchToMusicOnPlay: Boolean = false,
    val autoEnterMusicOnPlay: Boolean = false,
    val homeThemeMode: String = "dark",
    val defaultDockScreen: String = "last",
    val keepScreenOnMode: String = "always",
    val doubleTapSeekSec: Int = 10,
    val autoStartOnPcConnect: Boolean = false,
    val autoStartOnCharge: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val artworkGesturesEnabled: Boolean = true,
    val edgeVolumeGestureEnabled: Boolean = true,
    val edgeBrightnessGestureEnabled: Boolean = true,
    val doubleTapSeekEnabled: Boolean = true,
    val hwVolumeKeysEnabled: Boolean = true,
)

@Stable
data class SolenneUiState(
    val isPaired: Boolean = false,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val certMismatch: Boolean = false,
    val isManuallyDisconnected: Boolean = false,
    val connectedHost: String = "",
    val connectionTransport: String = "",
    val statusText: String = "Searching for PC...",
    val discoveredHost: String = "",
    val discoveredName: String = "",
    val usbTunnelAvailable: Boolean = false,
    val selectedFaceId: String = "",
    val errorText: String? = null,
    val deckErrorText: String? = null,
    val deckErrorSeq: Int = 0,
    val pairPendingSas: String? = null,
    val pairSasConfirmed: Boolean = false,
    val track: TrackInfo? = null,
    val playback: PlaybackInfo = PlaybackInfo(),
    val thumb: Bitmap? = null,
    val highResArt: Bitmap? = null,
    val animatedArtFile: File? = null,
    val animatedPosterFrame: Bitmap? = null,
    val animatedBackdropFrames: List<Bitmap> = emptyList(),
    val animatedLoopDurationMs: Long = 0L,
    val blurredBg: Bitmap? = null,
    val accentColor: Int? = null,
    val lyrics: LyricsResult? = null,
    val lyricsLoading: Boolean = false,
    val sponsorBlockSegments: List<SponsorBlockSegment> = emptyList(),
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val micMuted: Boolean = false,
    val nightLightOn: Boolean = false,
    val dndOn: Boolean = false,
    val darkModeOn: Boolean = true,
    val pcLocked: Boolean = false,
    val pcIdleSec: Int = 0,
    val pcShutdownSeq: Int = 0,
    val pcShutdownReason: String = "",
    val clockOffsetMs: Long = 0L,
    val deckActiveProfile: String = "Music",
    val deckProfiles: List<DeckProfileInfo> = emptyList(),
    val deckPowerEnabled: Boolean = false,
    val deckConfirmPower: Boolean = true,
    val autoContextEnabled: Boolean = false,
    val autoContextLockedManual: Boolean = false,
    val autoContextApp: String = "",
    val autoContextProfile: String = "",
    val autoContextReason: String = "",
    val audioSessions: List<AppAudioSessionInfo> = emptyList(),
    val syncedWeather: SyncedWeatherInfo? = null,
    val remotePhoneSettings: RemotePhoneSettings? = null,
    val systemStats: SystemStatsInfo? = null,
    val cpuHistory: List<Float> = emptyList(),
    val gpuHistory: List<Float> = emptyList(),
    val ramHistory: List<Float> = emptyList(),
    val netDownHistory: List<Float> = emptyList(),
    val netUpHistory: List<Float> = emptyList(),
    val diskReadHistory: List<Float> = emptyList(),
    val diskWriteHistory: List<Float> = emptyList(),
    val topProcessesMetric: String = "",
    val topProcesses: List<TopProcessInfo> = emptyList(),
    val openWindows: List<WindowItemInfo> = emptyList(),
    val clipboardItems: List<ClipboardEntryInfo> = emptyList(),
    val notifications: List<NotificationItemInfo> = emptyList(),
    val facesDeck: List<FaceDeckItem> = emptyList(),
) {
    val displayArt: Bitmap? get() = highResArt ?: thumb
}

class SolenneClient(
    private val context: Context,
    private val artworkProvider: ArtworkProvider = ItunesArtworkProvider(context),
    private val animatedArtworkProvider: AppleMusicArtworkProvider = AppleMusicArtworkProvider(context),
    private val lyricsProvider: LyricsProvider = LyricsProvider(context),
    private val sponsorBlockProvider: SponsorBlockProvider = SponsorBlockProvider(),
) {
    private val store = AuthStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(SolenneUiState())
    val state: StateFlow<SolenneUiState> = _state

    @Volatile var highResEnabled: Boolean = true
    @Volatile var animatedArtEnabled: Boolean = true
    @Volatile var softVolumeFadeEnabled: Boolean = true
    @Volatile var onlineLyricsEnabled: Boolean = true
    @Volatile var sponsorBlockEnabled: Boolean = true
    @Volatile var mvLookupEnabled: Boolean = true

    private val secureRandom = SecureRandom()
    private val connLock = Any()
    private val connSeqGen = AtomicLong(0L)
    @Volatile private var activeConnSeq: Long = 0L
    @Volatile private var stopped: Boolean = false
    private var activeAttempt: ConnectionAttempt? = null

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(8, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private class ConnectionAttempt(
        val seq: Long,
        val host: String,
        val port: Int,
        val pinnedFp: String?,
        val pairCode: String?,
        val pairSecret: String?,
        val clientNonce: String,
        val onAuthResult: CompletableDeferred<Boolean>? = null,
        val isUpgradeCandidate: Boolean = false,
    ) {
        val observedFp = AtomicReference<String?>(null)
        val serverNonce = AtomicReference<String?>(null)
        val expectedSas = AtomicReference<String?>(null)
        val sasVerified = AtomicBoolean(false)
        val pendingPairOk = AtomicReference<JSONObject?>(null)
        val pendingPairOkSocket = AtomicReference<WebSocket?>(null)
        val authed = AtomicBoolean(false)
    }

    @Volatile private var ws: WebSocket? = null
    @Volatile private var upgradeAttempt: ConnectionAttempt? = null
    @Volatile private var upgradeWs: WebSocket? = null
    @Volatile private var isConnecting: Boolean = false
    private var handshakeJob: Job? = null
    private var upgradeHandshakeJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private fun setConnecting(value: Boolean) {
        isConnecting = value
        _state.update { if (it.isConnecting == value) it else it.copy(isConnecting = value) }
    }

    private fun isCertMismatchThrowable(t: Throwable?): Boolean {
        var cur = t
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is CertificateException || cur.message?.contains("certificate mismatch", ignoreCase = true) == true) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }
    @Volatile private var manualDisconnect: Boolean = false
    @Volatile private var appInForeground: Boolean = true
    @Volatile private var currentPairing: SavedPairing? = null

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val serviceInfoCallbacks = ArrayList<Any>()
    private val pendingResolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolveInFlight: Boolean = false
    private var multicastLock: WifiManager.MulticastLock? = null
    private var reconnectJob: Job? = null
    private var lanScanJob: Job? = null
    private val fadeLock = Any()
    private var fadeJob: Job? = null
    @Volatile private var fadeRestoreVolume: Int? = null
    private var pingJob: Job? = null
    private var thumbJob: Job? = null
    private var artworkJob: Job? = null
    private var animatedJob: Job? = null
    private var lyricsJob: Job? = null
    private var sponsorBlockJob: Job? = null
    @Volatile private var localLyricsTrackId: String? = null
    private var batteryReceiver: BroadcastReceiver? = null
    @Volatile private var lastSentBatteryPct: Int? = null
    @Volatile private var lastSentBatteryCharging: Boolean? = null
    @Volatile private var backoffMs = 1000L

    private fun generateClientNonceHex(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return SolenneSecurityUtils.bytesToHex(bytes)
    }

    private fun clearPendingAssetChunks() {
        synchronized(pendingAssetChunks) {
            pendingAssetChunks.clear()
        }
    }

    fun start() {
        if (stopped) return
        scope.launch {
            val loaded = store.load()
            synchronized(connLock) {
                currentPairing = loaded
            }
            val savedHost = loaded?.host.orEmpty()
            loadCachedWeather()?.let { cached ->
                _state.update { it.copy(syncedWeather = cached) }
            }
            loadCachedFacesDeck().let { cachedDeck ->
                if (cachedDeck.isNotEmpty()) {
                    val savedFaceId = facesPrefs.getString("selected_face_id", null).orEmpty()
                    _state.update { it.copy(facesDeck = cachedDeck, selectedFaceId = savedFaceId) }
                }
            }
            _state.update {
                it.copy(
                    isPaired = loaded != null,
                    discoveredHost = it.discoveredHost.ifBlank { savedHost },
                )
            }
            if (stopped) return@launch
            facesPrefs.registerOnSharedPreferenceChangeListener(facesPrefsListener)
            registerBatteryMonitor()
            registerNetworkCallback()
            startMdnsDiscovery()
            val usbReady = probeUsbTunnel()
            if (loaded == null) {
                startLanScan()
            } else {
                val targetHost = when (connectionMode) {
                    "wired" -> "127.0.0.1"
                    "auto" -> if (usbReady) "127.0.0.1" else loaded.host
                    else -> loaded.host
                }
                connect(targetHost, port = 9443, pinnedFp = loaded.certFp, pairCode = null, pairSecret = null)
            }
        }
    }

    private suspend fun probeUsbTunnel(): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", 9443), 350)
                true
            }
        }.getOrDefault(false)
        _state.update { it.copy(usbTunnelAvailable = ok) }
        ok
    }

    private suspend fun resolveTargetHost(p: SavedPairing): String {
        val usbReady = probeUsbTunnel()
        return when (connectionMode) {
            "wired" -> "127.0.0.1"
            "auto" -> if (usbReady) "127.0.0.1" else p.host
            else -> p.host
        }
    }

    @Volatile private var lastWifiRescanMs: Long = 0L

    /** Lightweight USB-only probe (127.0.0.1:9443). Zero NsdManager / MulticastLock / LAN traffic. */
    fun probeUsbTunnelNow() {
        if (stopped) return
        scope.launch {
            val usbReady = probeUsbTunnel()
            if (usbReady) {
                val p = synchronized(connLock) { currentPairing }
                val curState = _state.value
                if (!curState.isConnected) {
                    _state.update { it.copy(statusText = "USB cable connected", errorText = null) }
                    if (p != null && !manualDisconnect && connectionMode != "wireless" && !isConnecting) {
                        backoffMs = 0L
                        connect("127.0.0.1", port = 9443, pinnedFp = p.certFp, pairCode = null, pairSecret = null)
                    }
                } else if (
                    p != null &&
                    !manualDisconnect &&
                    connectionMode != "wireless" &&
                    curState.connectedHost != "127.0.0.1"
                ) {
                    // Make-before-break USB upgrade: keep Wi-Fi alive until USB TLS+auth succeeds
                    connect("127.0.0.1", port = 9443, pinnedFp = p.certFp, pairCode = null, pairSecret = null, makeBeforeBreak = true)
                }
            }
        }
    }

    fun rescanForPc() {
        if (stopped) return
        manualDisconnect = false
        scope.launch {
            val usbReady = probeUsbTunnel()
            _state.update {
                it.copy(
                    statusText = if (usbReady) "USB cable connected" else "Scanning for PC...",
                    errorText = null,
                )
            }
            // Throttle heavy NsdManager + LAN subnet scan to >= 6s so rapid rescans never hammer system_server
            val now = System.currentTimeMillis()
            if (now - lastWifiRescanMs < 6_000L) return@launch
            lastWifiRescanMs = now
            // Never tear down and re-register NsdManager if discovery is already active
            val hasDiscovery = synchronized(connLock) { discoveryListener != null }
            if (!hasDiscovery) {
                startMdnsDiscovery()
            }
            val scanActive = synchronized(connLock) { lanScanJob?.isActive == true }
            if (!scanActive) {
                startLanScan()
            }
        }
    }

    fun setAppInForeground(inForeground: Boolean) {
        if (stopped || appInForeground == inForeground) return
        appInForeground = inForeground
        if (!inForeground) {
            synchronized(connLock) { lanScanJob?.cancel() }
            stopMdnsDiscovery()
            if (manualDisconnect || !_state.value.isConnected) {
                synchronized(connLock) { reconnectJob?.cancel() }
            }
        } else if (!manualDisconnect) {
            val p = synchronized(connLock) { currentPairing }
            if (p == null) {
                stopMdnsDiscovery()
                startMdnsDiscovery()
                startLanScan()
            } else if (!_state.value.isConnected && !isConnecting && !_state.value.certMismatch) {
                backoffMs = 1000L
                stopMdnsDiscovery()
                startMdnsDiscovery()
                scope.launch {
                    val targetHost = resolveTargetHost(p)
                    if (!_state.value.isConnected && !isConnecting && !manualDisconnect) {
                        connect(targetHost, port = 9443, pinnedFp = p.certFp, pairCode = null, pairSecret = null)
                    }
                }
            }
        }
    }

    fun refreshAnimatedArtIfEnabled() {
        val t = _state.value.track ?: return
        if (animatedArtEnabled && _state.value.animatedArtFile == null) {
            fetchAnimatedForTrack(t)
        } else if (!animatedArtEnabled && (_state.value.animatedArtFile != null || _state.value.animatedBackdropFrames.isNotEmpty())) {
            animatedJob?.cancel()
            val fallbackArt = _state.value.displayArt
            if (fallbackArt != null) {
                scope.launch(Dispatchers.Default) {
                    val blurred = createStaticBlurredBackground(fallbackArt)
                    val accent = extractAccentColor(fallbackArt)
                    _state.update {
                        it.copy(
                            animatedArtFile = null,
                            animatedPosterFrame = null,
                            animatedBackdropFrames = emptyList(),
                            animatedLoopDurationMs = 0L,
                            blurredBg = blurred,
                            accentColor = accent,
                        )
                    }
                }
            } else {
                _state.update {
                    it.copy(animatedArtFile = null, animatedPosterFrame = null, animatedBackdropFrames = emptyList(), animatedLoopDurationMs = 0L)
                }
            }
        }
    }

    fun pair(host: String, code: String) {
        if (stopped) return
        manualDisconnect = false
        val cleanHost = host.trim()
        val cleanCode = code.trim()
        if (cleanHost.startsWith("solenne://", ignoreCase = true)) {
            pairWithUri(cleanHost)
            return
        }
        if (!SolenneSecurityUtils.isValidSolenneHost(cleanHost)) {
            _state.update {
                it.copy(
                    pairPendingSas = null,
                    errorText = "Enter a valid IPv4 address or hostname (no paths, symbols, or spaces).",
                )
            }
            return
        }
        if (cleanCode.length != 6 || !cleanCode.all { it.isDigit() }) {
            _state.update {
                it.copy(
                    pairPendingSas = null,
                    errorText = "Enter the 6-digit pairing code shown on your PC.",
                )
            }
            return
        }
        _state.update { it.copy(errorText = null, pairPendingSas = null, statusText = "Pairing with $cleanHost...") }
        connect(cleanHost, port = 9443, pinnedFp = null, pairCode = cleanCode, pairSecret = null)
    }

    fun pairWithUri(rawUri: String) {
        if (stopped) return
        manualDisconnect = false
        val parsed = parsePairingUri(rawUri)
        if (parsed == null) {
            _state.update {
                it.copy(
                    pairPendingSas = null,
                    errorText = "Invalid pairing link. Expected solenne://pair?v=2&host=...&port=9443&fp=...&secret=...",
                )
            }
            return
        }
        _state.update {
            it.copy(
                errorText = null,
                pairPendingSas = null,
                discoveredHost = parsed.host,
                statusText = "Connecting to ${parsed.host} with pinned certificate...",
            )
        }
        connect(
            host = parsed.host,
            port = parsed.port,
            pinnedFp = parsed.fp,
            pairCode = "",
            pairSecret = parsed.secret,
        )
    }

    @Volatile private var connectionMode: String = "auto"

    fun setConnectionMode(mode: String) {
        val clean = when (mode) {
            "wireless", "wired", "auto" -> mode
            else -> "auto"
        }
        val changed = connectionMode != clean
        connectionMode = clean
        if (clean == "wired") {
            _state.update { it.copy(connectionTransport = "Wired") }
        } else if (clean == "wireless") {
            _state.update { it.copy(connectionTransport = "Wi-Fi") }
        }
        if (changed && !stopped && !manualDisconnect) {
            val p = synchronized(connLock) { currentPairing }
            if (p != null) {
                reconnectNow()
            } else {
                scope.launch { probeUsbTunnel() }
            }
        }
    }

    private val facesPrefs by lazy {
        context.getSharedPreferences("solenne_faces_prefs", Context.MODE_PRIVATE)
    }

    // Keeps the gallery highlight in step with swipes made on the Clock Faces screen.
    private val facesPrefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        if (key == "selected_face_id") {
            val id = p.getString(key, null)
            if (id != null) _state.update { it.copy(selectedFaceId = id) }
        }
    }

    @Volatile private var unpairInProgress: Boolean = false

    fun selectFace(faceId: String) {
        _state.update { it.copy(selectedFaceId = faceId) }
        // The Clock Faces screen reads the selection from prefs, so it must be written here.
        facesPrefs.edit().putString("selected_face_id", faceId).apply()
    }

    fun deleteFace(faceId: String) {
        var nextSelId = ""
        _state.update { st ->
            val next = st.facesDeck.filterNot { it.id == faceId }
            val nextSel = if (st.selectedFaceId == faceId) next.firstOrNull()?.id.orEmpty() else st.selectedFaceId
            nextSelId = nextSel
            st.copy(facesDeck = next, selectedFaceId = nextSel)
        }
        facesPrefs.edit().putString("selected_face_id", nextSelId).apply()
        // Persist, otherwise the deleted face comes back on next launch.
        scope.launch(Dispatchers.IO) {
            val arr = JSONArray()
            for (item in _state.value.facesDeck) {
                runCatching { JSONObject(item.presetJson) }.getOrNull()?.let { arr.put(it) }
            }
            saveCachedFacesDeck(arr.toString())
        }
    }

    fun restoreStarterFaces() {
        scope.launch(Dispatchers.IO) {
            val bundled = loadBundledFacesDeck()
            val bundledIds = bundled.map { it.id }.toHashSet()
            var merged: List<FaceDeckItem> = bundled
            var nextSelId = ""
            _state.update { st ->
                val existingCustom = st.facesDeck.filterNot { it.id in bundledIds }
                merged = bundled + existingCustom
                val keepSel = merged.any { it.id == st.selectedFaceId }
                nextSelId = if (keepSel) st.selectedFaceId else merged.firstOrNull()?.id.orEmpty()
                st.copy(
                    facesDeck = merged,
                    selectedFaceId = nextSelId,
                )
            }
            facesPrefs.edit().putString("selected_face_id", nextSelId).apply()
            val arr = JSONArray()
            for (item in merged) {
                if (item.presetJson.isNotBlank()) {
                    runCatching { JSONObject(item.presetJson) }.getOrNull()?.let { arr.put(it) }
                }
            }
            if (arr.length() > 0) {
                saveCachedFacesDeck(arr.toString())
            } else {
                runCatching { facesDeckCacheFile().delete() }
            }
        }
        sendCommand("restore_starter_faces")
    }

    fun disconnectManually() {
        manualDisconnect = true
        cancelActiveFade(restoreTarget = true)
        clearPendingAssetChunks()
        val oldWs: WebSocket?
        synchronized(connLock) {
            reconnectJob?.cancel()
            lanScanJob?.cancel()
            pingJob?.cancel()
            connSeqGen.incrementAndGet().also { activeConnSeq = it }
            activeAttempt?.onAuthResult?.complete(false)
            activeAttempt = null
            oldWs = ws
            handshakeJob?.cancel()
            handshakeJob = null
            upgradeHandshakeJob?.cancel()
            upgradeHandshakeJob = null
            upgradeAttempt = null
            upgradeWs?.close(1000, "manual_disconnect")
            upgradeWs = null
            ws = null
            setConnecting(false)
        }
        stopMdnsDiscovery()
        oldWs?.close(1000, "manual_disconnect")
        _state.update {
            it.copy(
                isConnected = false,
                isManuallyDisconnected = true,
                pairPendingSas = null,
                statusText = "Disconnected",
                playback = it.playback.copy(state = "paused", rate = 0.0),
            )
        }
    }

    fun reconnectNow() {
        if (stopped) return
        manualDisconnect = false
        backoffMs = 0L
        _state.update {
            it.copy(
                isManuallyDisconnected = false,
                certMismatch = false,
                errorText = null,
                pairPendingSas = null,
                statusText = "Reconnecting to PC...",
            )
        }
        scope.launch {
            val p = synchronized(connLock) { currentPairing }
            stopMdnsDiscovery()
            startMdnsDiscovery()
            if (p != null) {
                val targetHost = resolveTargetHost(p)
                connect(targetHost, port = 9443, pinnedFp = p.certFp, pairCode = null, pairSecret = null)
            } else {
                probeUsbTunnel()
                startLanScan()
            }
        }
    }

    fun unpair(fromRemote: Boolean = false, reason: String? = null) {
        if (stopped || unpairInProgress) return
        unpairInProgress = true
        scope.launch {
            try {
                manualDisconnect = false
                cancelActiveFade(restoreTarget = true)
                clearPendingAssetChunks()
                val oldWs: WebSocket?
                val oldUpgradeWs: WebSocket?
                val wasAuthed: Boolean
                val lastHost: String
                synchronized(connLock) {
                    reconnectJob?.cancel()
                    pingJob?.cancel()
                    thumbJob?.cancel()
                    artworkJob?.cancel()
                    animatedJob?.cancel()
                    lyricsJob?.cancel()
                    sponsorBlockJob?.cancel()
                    wasAuthed = activeAttempt?.authed?.get() == true
                    activeAttempt?.onAuthResult?.complete(false)
                    activeAttempt = null
                    connSeqGen.incrementAndGet().also { activeConnSeq = it }
                    handshakeJob?.cancel()
                    handshakeJob = null
                    upgradeHandshakeJob?.cancel()
                    upgradeHandshakeJob = null
                    upgradeAttempt = null
                    oldUpgradeWs = upgradeWs
                    upgradeWs = null
                    oldWs = ws
                    ws = null
                    lastHost = _state.value.discoveredHost.ifBlank { currentPairing?.host.orEmpty() }
                    currentPairing = null
                }
                setConnecting(false)
                oldUpgradeWs?.close(1000, "unpair")
                artworkProvider.cancelInFlight()
                sponsorBlockProvider.cancelInFlight()
                if (oldWs != null) {
                    if (wasAuthed && !fromRemote) {
                        runCatching {
                            oldWs.send(JSONObject().put("type", "command").put("id", "unpair_self").toString())
                        }
                    }
                    oldWs.close(1000, "unpair")
                }
                store.clear()
                _state.update { prev ->
                    SolenneUiState(
                        isPaired = false,
                        statusText = "Scanning Wi-Fi for PC...",
                        errorText = if (fromRemote) reason else null,
                        discoveredHost = lastHost,
                        facesDeck = prev.facesDeck,
                        selectedFaceId = prev.selectedFaceId,
                    )
                }
                if (!stopped && appInForeground) {
                    stopMdnsDiscovery()
                    startMdnsDiscovery()
                    startLanScan()
                }
            } finally {
                unpairInProgress = false
            }
        }
    }

    fun clearPushedFaces() {
        clearPendingAssetChunks()
        scope.launch(Dispatchers.IO) {
            runCatching { facesDeckCacheFile().delete() }
            runCatching {
                facesAssetsDir().listFiles()?.forEach { it.delete() }
            }
            runCatching {
                context.getSharedPreferences("solenne_faces_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .remove("selected_face_id")
                    .putInt("bundled_deck_version", BUNDLED_DECK_VERSION)
                    .apply()
            }
            val bundled = loadBundledFacesDeck()
            _state.update {
                it.copy(
                    facesDeck = bundled,
                    selectedFaceId = bundled.firstOrNull()?.id.orEmpty(),
                )
            }
        }
    }

    fun clearAllCachesAndWebData() {
        clearPendingAssetChunks()
        scope.launch(Dispatchers.IO) {
            lyricsProvider.clearMemoryCache()
            sponsorBlockProvider.clearMemoryCache()
            animatedArtworkProvider.clearMemoryCaches()
            SolenneMusicVideoMatcher.clearMemoryCaches()
            SolenneOnPhoneVideoDownloader.clearAllCaches(context)
            withContext(Dispatchers.Main) {
                runCatching { CookieManager.getInstance().removeAllCookies(null) }
                runCatching { WebStorage.getInstance().deleteAllData() }
            }
        }
    }

    fun sendCommand(id: String, value: Any? = null) {
        val (socket, authed) = synchronized(connLock) {
            ws to (activeAttempt?.authed?.get() == true)
        }
        if (socket == null || !authed) return
        val obj = JSONObject().put("type", "command").put("id", id)
        if (value != null) obj.put("value", value)
        socket.send(obj.toString())
    }

    private fun cancelActiveFade(restoreTarget: Boolean = false) {
        val saved: Int?
        synchronized(fadeLock) {
            fadeJob?.cancel()
            fadeJob = null
            saved = fadeRestoreVolume
            fadeRestoreVolume = null
        }
        if (restoreTarget && saved != null) {
            sendCommand("volume_set", saved.coerceIn(0, 100))
        }
    }

    fun playPause() {
        val cur = _state.value
        val activeVol = synchronized(fadeLock) { fadeRestoreVolume ?: cur.volume }
        if (!softVolumeFadeEnabled || !cur.isConnected || cur.isMuted || activeVol <= 4) {
            cancelActiveFade(restoreTarget = false)
            sendCommand("media_play_pause")
            return
        }
        val wasPlaying = cur.playback.state == "playing"
        synchronized(fadeLock) {
            fadeJob?.cancel()
            fadeRestoreVolume = activeVol
            var selfJob: Job? = null
            selfJob = scope.launch {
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
                    synchronized(fadeLock) {
                        if (fadeJob === selfJob) {
                            fadeRestoreVolume = null
                            fadeJob = null
                        }
                    }
                }
            }
            fadeJob = selfJob
        }
    }

    fun nextTrack() {
        cancelActiveFade(restoreTarget = true)
        sendCommand("media_next")
    }

    fun prevTrack() {
        cancelActiveFade(restoreTarget = true)
        sendCommand("media_prev")
    }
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

    fun toggleMicMute() = sendCommand("mic_toggle_mute")

    fun setAppVolume(id: String, pct: Int) {
        val payload = JSONObject()
            .put("id", id)
            .put("volume", pct.coerceIn(0, 100))
        sendCommand("app_volume_set", payload)
    }

    fun toggleAppMute(id: String) = sendCommand("app_toggle_mute", id)

    fun triggerDeckButton(buttonId: String, @Suppress("UNUSED_PARAMETER") confirmed: Boolean = false, newWindow: Boolean = false) {
        // Omit client-supplied `confirmed` — PC enforces confirmation policy directly.
        val payload = JSONObject()
            .put("button_id", buttonId)
            .put("new_window", newWindow)
        sendCommand("deck_trigger", payload)
    }

    fun setDeckProfile(profile: String) = sendCommand("deck_set_profile", profile)
    fun setAutoContextEnabled(enabled: Boolean) = sendCommand("auto_context_toggle", enabled)
    fun resumeAutoContext() = sendCommand("auto_context_resume", true)
    fun sendStatsSubscribe(subscribed: Boolean) = sendCommand("stats_subscribe", subscribed)

    fun sendPhoneSettings(s: SolenneSettings) {
        if (!_state.value.isConnected) return
        val payload = JSONObject().apply {
            put("synced_from_pc", true)
            put("layout_mode", s.layoutMode.coerceIn(1, 5))
            put("cover_style", s.coverStyle)
            put("cinema_anim_mode", s.cinemaAnimMode)
            put("mv_anim_mode", s.mvAnimMode)
            put("art_size_scale", s.artSizeScale.toDouble())
            put("art_corner_dp", s.artCornerDp)
            put("bg_dim_alpha", s.bgDimAlpha.toDouble())
            put("standby_clock_size_sp", s.standbyClockSizeSp)
            put("auto_poster_delay_sec", s.autoPosterDelaySec)
            put("animated_art_enabled", s.animatedArtEnabled)
            put("high_res_art_enabled", s.highResArtEnabled)
            put("use_blurred_bg", s.useBlurredBg)
            put("dynamic_accent_enabled", s.dynamicAccentEnabled)
            put("audio_visualizer_enabled", s.audioVisualizerEnabled)
            put("show_source_label", s.showSourceLabel)
            put("show_shuffle_repeat", s.showShuffleRepeat)
            put("show_remaining_time", s.showRemainingTime)
            put("lite_visuals_enabled", s.liteVisualsEnabled)
            put("dock_show_clock", s.dockShowClock)
            put("standby_clock_enabled", s.standbyClockEnabled)
            put("poster_mode_enabled", s.posterModeEnabled)
            put("pause_when_muted_enabled", s.pauseWhenMutedEnabled)
            put("soft_volume_fade_enabled", s.softVolumeFadeEnabled)
            put("lyrics_size_sp", s.lyricsSizeSp)
            put("lyrics_spacing_dp", s.lyricsSpacingDp)
            put("lyrics_offset_ms", s.lyricsOffsetMs)
            put("standard_lyrics_weight", s.standardLyricsWeight)
            put("lyrics_alignment", s.lyricsAlignment)
            put("lyrics_anim_mode", s.lyricsAnimMode)
            put("lyrics_romanized_mode", s.lyricsRomanizedMode)
            put("standard_lyrics_font", s.standardLyricsFont)
            put("lyrics_font_mode", s.lyricsFontMode)
            put("lyrics_color_mode", s.lyricsColorMode)
            put("lyrics_word_sync", s.lyricsWordSync)
            put("lyrics_focus_spotlight", s.lyricsFocusSpotlight)
            put("lyrics_blur_inactive", s.lyricsBlurInactive)
            put("lyrics_line_scale", s.lyricsLineScale)
            put("lyrics_beat_jump_enabled", s.lyricsBeatJumpEnabled)
            put("lyrics_gap_dots", s.lyricsGapDots)
            put("lyrics_tap_to_seek", s.lyricsTapToSeek)
            put("lyrics_canvas_bg_enabled", s.lyricsCanvasBgEnabled)
            put("lyrics_hide_played", s.lyricsHidePlayed)
            put("lyrics_hide_unplayed", s.lyricsHideUnplayed)
            put("dock_bg_dim_pct", s.dockBgDimPct)
            put("face_auto_cycle_min", s.faceAutoCycleMin)
            put("night_clock_delay_sec", s.nightClockDelaySec)
            put("dock_idle_timeout_sec", s.dockIdleTimeoutSec)
            put("clock_24h", s.clock24Hour)
            put("face_now_playing_line_enabled", s.faceNowPlayingLineEnabled)
            put("dock_mode_enabled", s.dockModeEnabled)
            put("dock_dim_on_pc_lock", s.dockDimOnPcLock)
            put("night_clock_mode_enabled", s.nightClockModeEnabled)
            put("oled_burn_in_protection", s.oledBurnInProtection)
            put("auto_switch_to_music_on_play", s.autoSwitchToMusicOnPlay)
            put("auto_enter_music_on_play", s.autoEnterMusicOnPlay)
            put("home_theme_mode", s.homeThemeMode)
            put("default_dock_screen", s.defaultDockScreen)
            put("keep_screen_on_mode", s.keepScreenOnMode)
            put("double_tap_seek_sec", s.doubleTapSeekSec)
            put("auto_start_on_pc_connect", s.autoStartOnPcConnect)
            put("auto_start_on_charge", s.autoStartOnCharge)
            put("haptics_enabled", s.hapticsEnabled)
            put("artwork_gestures_enabled", s.artworkGesturesEnabled)
            put("edge_volume_gesture_enabled", s.edgeVolumeGestureEnabled)
            put("edge_brightness_gesture_enabled", s.edgeBrightnessGestureEnabled)
            put("double_tap_seek_enabled", s.doubleTapSeekEnabled)
            put("hw_volume_keys_enabled", s.hwVolumeKeysEnabled)
        }
        sendCommand("phone_settings_update", payload)
    }

    fun switchDisplayMode(mode: String) = sendCommand("display_mode", mode)

    fun setMonitorBrightness(target: String, pct: Int, linkedMode: String = "offset") {
        val payload = JSONObject()
            .put("target", target)
            .put("value", pct.coerceIn(0, 100))
            .put("linked_mode", linkedMode)
        sendCommand("display_brightness", payload)
    }

    fun sendDeckSystemCommand(action: String) {
        sendCommand(action)
    }

    fun requestTopProcesses(metric: String) {
        _state.update { it.copy(topProcessesMetric = "", topProcesses = emptyList()) }
        sendCommand("top_processes", metric)
    }
    fun focusWindow(hwnd: Long) = sendCommand("window_focus", hwnd)
    fun closeWindow(hwnd: Long) = sendCommand("window_close", hwnd)
    fun sendNumpadKey(key: String) = sendCommand("numpad_key", key)
    fun setPcClipboard(text: String) = sendCommand("clipboard_set", text)

    fun stop() {
        stopped = true
        cancelActiveFade(restoreTarget = false)
        clearPendingAssetChunks()
        val oldWs: WebSocket?
        synchronized(connLock) {
            reconnectJob?.cancel()
            lanScanJob?.cancel()
            pingJob?.cancel()
            thumbJob?.cancel()
            artworkJob?.cancel()
            animatedJob?.cancel()
            lyricsJob?.cancel()
            sponsorBlockJob?.cancel()
            artworkProvider.cancelInFlight()
            sponsorBlockProvider.cancelInFlight()
            activeAttempt?.onAuthResult?.complete(false)
            activeAttempt = null
            connSeqGen.incrementAndGet().also { activeConnSeq = it }
            handshakeJob?.cancel()
            handshakeJob = null
            upgradeHandshakeJob?.cancel()
            upgradeHandshakeJob = null
            upgradeAttempt = null
            upgradeWs?.close(1000, "stop")
            upgradeWs = null
            oldWs = ws
            ws = null
            setConnecting(false)
        }
        oldWs?.close(1000, "stop")
        facesPrefs.unregisterOnSharedPreferenceChangeListener(facesPrefsListener)
        unregisterBatteryMonitor()
        unregisterNetworkCallback()
        stopMdnsDiscovery()
        runCatching { baseClient.dispatcher.executorService.shutdown() }
        runCatching { baseClient.connectionPool.evictAll() }
        runCatching { baseClient.cache?.close() }
        scope.cancel()
    }

    private fun extractBatteryStatus(intent: Intent?): Pair<Int, Boolean>? {
        if (intent == null) return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val pct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    private fun readBatteryStatus(): Pair<Int, Boolean>? {
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        return extractBatteryStatus(sticky)
    }

    private fun sendDeviceStatus(
        socket: WebSocket? = ws,
        statusOverride: Pair<Int, Boolean>? = null,
        force: Boolean = false,
    ) {
        val (activeWs, isAuthed) = synchronized(connLock) {
            (socket ?: ws) to (activeAttempt?.authed?.get() == true)
        }
        if (activeWs == null || !isAuthed) return
        if (!force && !_state.value.isConnected) return
        val (pct, charging) = statusOverride ?: readBatteryStatus() ?: return
        if (!force && lastSentBatteryPct == pct && lastSentBatteryCharging == charging) return
        lastSentBatteryPct = pct
        lastSentBatteryCharging = charging
        val msg = JSONObject()
            .put("type", "device_status")
            .put("battery_pct", pct)
            .put("charging", charging)
        activeWs.send(msg.toString())
    }

    private fun registerBatteryMonitor() {
        synchronized(connLock) {
            if (stopped || batteryReceiver != null) return
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (stopped) return
                    val info = extractBatteryStatus(intent) ?: return
                    sendDeviceStatus(socket = ws, statusOverride = info, force = false)
                }
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(
                        receiver,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        Context.RECEIVER_NOT_EXPORTED,
                    )
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                }
                batteryReceiver = receiver
            }
        }
    }

    private fun unregisterBatteryMonitor() {
        val receiver = synchronized(connLock) {
            val r = batteryReceiver
            batteryReceiver = null
            r
        } ?: return
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun buildClient(pinnedFp: String?, observedFpOut: AtomicReference<String?>): OkHttpClient {
        val expectedBytes = pinnedFp?.let { SolenneSecurityUtils.hexToBytes(it.lowercase(Locale.ROOT)) }
        if (pinnedFp != null && (expectedBytes == null || expectedBytes.size != 32)) {
            throw IllegalArgumentException("Invalid SHA-256 certificate pin")
        }

        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                throw CertificateException("Client certificates are not accepted")
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val cert = chain?.firstOrNull() ?: throw CertificateException("No server cert")
                cert.checkValidity()
                val digest = SolenneSecurityUtils.sha256Bytes(cert.encoded)
                val fpHex = SolenneSecurityUtils.bytesToHex(digest)
                observedFpOut.set(fpHex)
                if (expectedBytes != null && !MessageDigest.isEqual(digest, expectedBytes)) {
                    throw CertificateException("PC certificate mismatch!")
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(trustManager), secureRandom)

        return baseClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { _, session ->
                val peerCert = runCatching {
                    session.peerCertificates.firstOrNull() as? X509Certificate
                }.getOrNull() ?: return@hostnameVerifier false
                if (runCatching { peerCert.checkValidity() }.isFailure) return@hostnameVerifier false
                val peerDigest = runCatching { SolenneSecurityUtils.sha256Bytes(peerCert.encoded) }.getOrNull()
                    ?: return@hostnameVerifier false
                if (expectedBytes != null) {
                    MessageDigest.isEqual(peerDigest, expectedBytes)
                } else {
                    val obsBytes = observedFpOut.get()?.let { SolenneSecurityUtils.hexToBytes(it) }
                        ?: return@hostnameVerifier false
                    MessageDigest.isEqual(peerDigest, obsBytes)
                }
            }
            .build()
    }

    private fun connect(
        host: String,
        port: Int = 9443,
        pinnedFp: String?,
        pairCode: String?,
        pairSecret: String?,
        onAuthResult: CompletableDeferred<Boolean>? = null,
        makeBeforeBreak: Boolean = false,
    ) {
        if (stopped) {
            onAuthResult?.complete(false)
            return
        }
        if (!SolenneSecurityUtils.isValidSolenneHost(host) || port !in 1..65535) {
            onAuthResult?.complete(false)
            _state.update { it.copy(errorText = "Invalid PC host address.") }
            return
        }
        val isPairing = pairCode != null || pairSecret != null
        if (!isPairing && pinnedFp == null) {
            onAuthResult?.complete(false)
            _state.update { it.copy(errorText = "Refusing unpinned connection.") }
            return
        }
        if (pairSecret != null && pinnedFp == null) {
            onAuthResult?.complete(false)
            _state.update { it.copy(errorText = "QR pairing requires a pinned certificate fingerprint.") }
            return
        }

        val useUpgrade = makeBeforeBreak && !isPairing && synchronized(connLock) {
            ws != null && _state.value.isConnected
        }
        val attempt = ConnectionAttempt(
            seq = connSeqGen.incrementAndGet(),
            host = host,
            port = port,
            pinnedFp = pinnedFp?.lowercase(Locale.ROOT),
            pairCode = pairCode,
            pairSecret = pairSecret?.lowercase(Locale.ROOT),
            clientNonce = generateClientNonceHex(),
            onAuthResult = onAuthResult,
            isUpgradeCandidate = useUpgrade,
        )

        val prevWs: WebSocket?
        val prevUpgradeWs: WebSocket?
        synchronized(connLock) {
            if (stopped) {
                onAuthResult?.complete(false)
                return
            }
            if (useUpgrade) {
                upgradeHandshakeJob?.cancel()
                upgradeHandshakeJob = null
                prevUpgradeWs = upgradeWs
                upgradeWs = null
                upgradeAttempt = attempt
                prevWs = null
            } else {
                reconnectJob?.cancel()
                handshakeJob?.cancel()
                handshakeJob = null
                upgradeHandshakeJob?.cancel()
                upgradeHandshakeJob = null
                pingJob?.cancel()
                activeConnSeq = attempt.seq
                activeAttempt?.onAuthResult?.complete(false)
                activeAttempt = attempt
                upgradeAttempt = null
                prevUpgradeWs = upgradeWs
                upgradeWs = null
                prevWs = ws
                ws = null
                setConnecting(true)
            }
        }
        prevUpgradeWs?.close(1000, "superseded_upgrade")
        if (!useUpgrade) {
            prevWs?.close(1000, "reconnect")
            clearPendingAssetChunks()
        }

        val client = runCatching { buildClient(attempt.pinnedFp, attempt.observedFp) }.getOrElse { err ->
            synchronized(connLock) {
                if (useUpgrade) {
                    if (upgradeAttempt?.seq == attempt.seq) upgradeAttempt = null
                } else if (attempt.seq == activeConnSeq) {
                    setConnecting(false)
                }
            }
            onAuthResult?.complete(false)
            if (!useUpgrade) {
                _state.update { it.copy(errorText = err.message ?: "TLS setup failed") }
            }
            return
        }
        val req = Request.Builder().url("wss://$host:$port").build()
        if (!useUpgrade) {
            _state.update { it.copy(statusText = "Connecting to $host...") }
        }

        val timeoutJob = scope.launch {
            delay(10_000L)
            if (attempt.authed.get() || stopped) return@launch
            if (useUpgrade) {
                val staleUpgrade: WebSocket?
                synchronized(connLock) {
                    if (upgradeAttempt?.seq != attempt.seq) return@launch
                    staleUpgrade = upgradeWs
                    upgradeWs = null
                    upgradeAttempt = null
                }
                staleUpgrade?.close(1000, "upgrade_timeout")
                attempt.onAuthResult?.complete(false)
                return@launch
            }
            if (attempt.seq != activeConnSeq) return@launch
            // Do not kill an active manual SAS prompt while the user is verifying the code.
            if (attempt.expectedSas.get() != null) return@launch
            val staleSock: WebSocket?
            synchronized(connLock) {
                if (attempt.seq != activeConnSeq) return@launch
                staleSock = ws
                ws = null
                setConnecting(false)
            }
            staleSock?.close(1000, "handshake_timeout")
            attempt.onAuthResult?.complete(false)
            _state.update { it.copy(isConnected = false, statusText = "Connection timed out") }
            val hasPairing = synchronized(connLock) { currentPairing != null }
            if (!manualDisconnect && hasPairing && !_state.value.certMismatch) scheduleReconnect()
        }
        synchronized(connLock) {
            if (useUpgrade) {
                upgradeHandshakeJob = timeoutJob
            } else {
                handshakeJob = timeoutJob
            }
        }

        val socket = client.newWebSocket(req, object : WebSocketListener() {
            private fun isCurrentAttempt(): Boolean = synchronized(connLock) {
                attempt.seq == activeConnSeq || (attempt.isUpgradeCandidate && upgradeAttempt?.seq == attempt.seq)
            }

            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (stopped || !isCurrentAttempt()) {
                    webSocket.close(1000, "stale")
                    return
                }
                backoffMs = 1000L
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (stopped || !isCurrentAttempt()) return
                handleMessage(attempt, webSocket, text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val isStillUpgrade = synchronized(connLock) {
                    attempt.isUpgradeCandidate && upgradeAttempt?.seq == attempt.seq && attempt.seq != activeConnSeq
                }
                if (isStillUpgrade) {
                    synchronized(connLock) {
                        upgradeHandshakeJob?.cancel()
                        upgradeHandshakeJob = null
                        if (upgradeWs === webSocket) upgradeWs = null
                        if (upgradeAttempt?.seq == attempt.seq) upgradeAttempt = null
                    }
                    attempt.onAuthResult?.complete(false)
                    return
                }
                if (attempt.seq != activeConnSeq) return
                clearPendingAssetChunks()
                synchronized(connLock) {
                    handshakeJob?.cancel()
                    handshakeJob = null
                    setConnecting(false)
                    pingJob?.cancel()
                    if (ws === webSocket) ws = null
                }
                attempt.onAuthResult?.complete(false)
                if (stopped) return
                // LAN-scan probes (onAuthResult != null) may hit any device with port 9443 open;
                // a different certificate there does not mean the paired PC changed identity.
                val isCertMismatch = !isPairing && attempt.onAuthResult == null && isCertMismatchThrowable(t)
                if (isCertMismatch) {
                    _state.update {
                        it.copy(
                            isConnected = false,
                            certMismatch = true,
                            statusText = "PC identity changed — tap to re-pair",
                            errorText = "PC identity changed — tap to re-pair",
                            playback = it.playback.copy(state = "paused", rate = 0.0),
                        )
                    }
                    return
                }
                _state.update {
                    it.copy(
                        isConnected = false,
                        pairPendingSas = if (attempt.pairCode != null || attempt.pairSecret != null) null else it.pairPendingSas,
                        statusText = "Waiting for PC...",
                        playback = it.playback.copy(state = "paused", rate = 0.0),
                        errorText = if (attempt.pairCode != null || attempt.pairSecret != null) (t.message ?: "Connection failed") else null,
                    )
                }
                val hasPairing = synchronized(connLock) { currentPairing != null }
                if (!manualDisconnect && hasPairing) scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                val isStillUpgrade = synchronized(connLock) {
                    attempt.isUpgradeCandidate && upgradeAttempt?.seq == attempt.seq && attempt.seq != activeConnSeq
                }
                if (isStillUpgrade) {
                    synchronized(connLock) {
                        upgradeHandshakeJob?.cancel()
                        upgradeHandshakeJob = null
                        if (upgradeWs === webSocket) upgradeWs = null
                        if (upgradeAttempt?.seq == attempt.seq) upgradeAttempt = null
                    }
                    attempt.onAuthResult?.complete(false)
                    return
                }
                if (attempt.seq != activeConnSeq) return
                clearPendingAssetChunks()
                synchronized(connLock) {
                    handshakeJob?.cancel()
                    handshakeJob = null
                    setConnecting(false)
                    pingJob?.cancel()
                    if (ws === webSocket) ws = null
                }
                attempt.onAuthResult?.complete(false)
                if (stopped) return
                _state.update {
                    it.copy(
                        isConnected = false,
                        pairPendingSas = if (attempt.pairCode != null || attempt.pairSecret != null) null else it.pairPendingSas,
                        statusText = "Disconnected",
                        playback = it.playback.copy(state = "paused", rate = 0.0),
                    )
                }
                val hasPairing = synchronized(connLock) { currentPairing != null }
                if (!manualDisconnect && hasPairing && !_state.value.certMismatch) scheduleReconnect()
            }
        })
        synchronized(connLock) {
            if (!stopped && useUpgrade && upgradeAttempt?.seq == attempt.seq) {
                upgradeWs = socket
            } else if (!stopped && !useUpgrade && attempt.seq == activeConnSeq) {
                ws = socket
            } else {
                socket.close(1000, "stale")
            }
        }
    }

    private fun handleMessage(attempt: ConnectionAttempt, socket: WebSocket, text: String) {
        if (text.length > MAX_WS_TEXT_CHARS) {
            socket.close(1009, "message_too_large")
            return
        }
        val obj = try {
            JSONObject(text)
        } catch (_: org.json.JSONException) {
            return
        } catch (_: StackOverflowError) {
            return
        } catch (_: OutOfMemoryError) {
            return
        }
        val type = obj.optString("type")
        when (type) {
            "hello" -> {
                val obsFp = attempt.observedFp.get()?.lowercase(Locale.ROOT)
                if (obsFp.isNullOrBlank() || !SolenneSecurityUtils.isValidHex64(obsFp)) {
                    socket.close(1008, "missing_cert_fp")
                    return
                }
                val helloFp = obj.optString("cert_fp", "").trim().lowercase(Locale.ROOT)
                val isPairing = attempt.pairCode != null || attempt.pairSecret != null
                if (isPairing && !SolenneSecurityUtils.isValidHex64(helloFp)) {
                    socket.close(1008, "missing_hello_fp")
                    _state.update { it.copy(pairPendingSas = null, errorText = "PC did not provide a valid certificate fingerprint.") }
                    return
                }
                if (helloFp.isNotEmpty() && !SolenneSecurityUtils.constantTimeEqualsHex(obsFp, helloFp)) {
                    socket.close(1008, "cert_fp_mismatch")
                    _state.update { it.copy(pairPendingSas = null, errorText = "Security warning: PC certificate fingerprint mismatch.") }
                    return
                }
                val srvNonce = obj.optString("server_nonce", "").trim().lowercase(Locale.ROOT)
                if (isPairing) {
                    if (!SolenneSecurityUtils.isValidHex32(srvNonce)) {
                        socket.close(1008, "missing_server_nonce")
                        _state.update { it.copy(pairPendingSas = null, errorText = "PC handshake missing valid nonce. Update Solenne PC.") }
                        return
                    }
                    attempt.serverNonce.set(srvNonce)
                }

                val pairSecret = attempt.pairSecret
                val pairCode = attempt.pairCode
                if (pairSecret != null) {
                    if (attempt.pinnedFp == null || !SolenneSecurityUtils.constantTimeEqualsHex(obsFp, attempt.pinnedFp)) {
                        socket.close(1008, "pin_mismatch")
                        _state.update { it.copy(pairPendingSas = null, errorText = "Security warning: certificate pin mismatch.") }
                        return
                    }
                    val req = JSONObject()
                        .put("type", "pair_verify")
                        .put("code", "")
                        .put("pair_secret", pairSecret)
                        .put("device_name", Build.MODEL ?: "Android")
                        .put("client_nonce", attempt.clientNonce)
                    socket.send(req.toString())
                } else if (pairCode != null) {
                    val sas = computePairingSas(obsFp, srvNonce, attempt.clientNonce, pairCode)
                    attempt.expectedSas.set(sas)
                    val req = JSONObject()
                        .put("type", "pair_verify")
                        .put("code", pairCode)
                        .put("device_name", Build.MODEL ?: "Android")
                        .put("client_nonce", attempt.clientNonce)
                    socket.send(req.toString())
                } else {
                    if (attempt.pinnedFp == null || !SolenneSecurityUtils.constantTimeEqualsHex(obsFp, attempt.pinnedFp)) {
                        socket.close(1008, "pin_mismatch")
                        return
                    }
                    val token = synchronized(connLock) { currentPairing?.token } ?: run {
                        socket.close(1008, "no_token")
                        return
                    }
                    val req = JSONObject()
                        .put("type", "auth")
                        .put("token", token)
                    socket.send(req.toString())
                }
            }
            "pair_pending" -> {
                if (attempt.pairCode == null || attempt.pairSecret != null) return
                val expected = attempt.expectedSas.get() ?: run {
                    socket.close(1008, "unexpected_pair_pending")
                    return
                }
                val serverSas = obj.optString("sas", "").trim().uppercase(Locale.ROOT)
                if (!SolenneSecurityUtils.constantTimeEqualsAscii(expected, serverSas)) {
                    attempt.sasVerified.set(false)
                    attempt.pendingPairOk.set(null)
                    attempt.pendingPairOkSocket.set(null)
                    socket.close(1008, "sas_mismatch")
                    _state.update {
                        it.copy(
                            pairPendingSas = null,
                            pairSasConfirmed = false,
                            errorText = "MITM detected / verification code mismatch. Pairing aborted.",
                            statusText = "Pairing aborted",
                        )
                    }
                    return
                }
                // SAS verified against server; single-click approval on PC completes pairing cleanly.
                attempt.sasVerified.set(true)
                _state.update {
                    it.copy(
                        pairPendingSas = expected,
                        pairSasConfirmed = true,
                        errorText = null,
                        statusText = "Approve on your PC to finish pairing.",
                    )
                }
            }
            "pair_ok" -> {
                val isQrPinned = attempt.pairSecret != null && attempt.pinnedFp != null
                val isManualCode = attempt.pairCode != null && attempt.pairSecret == null
                if (!shouldAcceptPairOk(isQrPinned, isManualCode, attempt.sasVerified.get())) {
                    if (isManualCode && attempt.expectedSas.get() != null) {
                        // Buffer pair_ok until the user explicitly confirms the SAS code on the phone.
                        attempt.pendingPairOk.set(obj)
                        attempt.pendingPairOkSocket.set(socket)
                        _state.update {
                            it.copy(
                                pairPendingSas = attempt.expectedSas.get(),
                                pairSasConfirmed = false,
                                statusText = "PC approved. Confirm the verification code matches your PC.",
                            )
                        }
                        return
                    }
                    socket.close(1008, "unverified_pair_ok")
                    _state.update {
                        it.copy(
                            pairPendingSas = null,
                            pairSasConfirmed = false,
                            errorText = "Verification code was not confirmed. Pairing aborted.",
                        )
                    }
                    return
                }
                finalizePairOk(attempt, socket, obj)
            }
            "ack" -> {
                if (obj.optString("ref_type") == "auth") {
                    if (attempt.pairCode != null || attempt.pairSecret != null || attempt.pinnedFp == null) {
                        socket.close(1008, "unexpected_auth_ack")
                        return
                    }
                    attempt.authed.set(true)
                    val updatedPairing: SavedPairing?
                    val evictedWifiWs: WebSocket?
                    synchronized(connLock) {
                        if (attempt.isUpgradeCandidate && upgradeAttempt?.seq == attempt.seq) {
                            evictedWifiWs = ws
                            ws = socket
                            activeConnSeq = attempt.seq
                            activeAttempt = attempt
                            upgradeAttempt = null
                            upgradeWs = null
                            upgradeHandshakeJob?.cancel()
                            upgradeHandshakeJob = null
                            pingJob?.cancel()
                        } else {
                            evictedWifiWs = null
                        }
                        handshakeJob?.cancel()
                        handshakeJob = null
                        setConnecting(false)
                        val existing = currentPairing
                        if (existing != null) {
                            val ackDeviceId = obj.optString("device_id", "").ifBlank { existing.deviceId }
                            val ackExpires = if (obj.has("expires_at_ms")) obj.optLong("expires_at_ms", existing.expiresAtMs) else existing.expiresAtMs
                            // Preserve saved Wi-Fi LAN IP when connected via USB loopback so unplugging falls back instantly
                            val savedHost = if (attempt.host == "127.0.0.1" && existing.host.isNotBlank() && existing.host != "127.0.0.1") {
                                existing.host
                            } else {
                                attempt.host
                            }
                            val next = existing.copy(
                                host = savedHost,
                                deviceId = ackDeviceId,
                                expiresAtMs = ackExpires,
                            )
                            currentPairing = next
                            updatedPairing = if (next != existing) next else null
                        } else {
                            updatedPairing = null
                        }
                    }
                    evictedWifiWs?.close(1000, "upgraded_to_usb")
                    if (updatedPairing != null) {
                        scope.launch { store.save(updatedPairing) }
                    }
                    val curExpires = updatedPairing?.expiresAtMs ?: synchronized(connLock) { currentPairing?.expiresAtMs ?: 0L }
                    if (curExpires > 0L && (curExpires - System.currentTimeMillis()) <= TOKEN_ROTATE_WINDOW_MS) {
                        runCatching {
                            socket.send(JSONObject().put("type", "command").put("id", "rotate_token").toString())
                        }
                    }
                    attempt.onAuthResult?.complete(true)
                    val isWiredConn = attempt.host == "127.0.0.1"
                    _state.update {
                        it.copy(
                            isConnected = true,
                            isManuallyDisconnected = false,
                            connectedHost = attempt.host,
                            connectionTransport = if (isWiredConn) "Wired" else "Wi-Fi",
                            usbTunnelAvailable = if (isWiredConn) true else it.usbTunnelAvailable,
                            discoveredHost = attempt.host,
                            pairPendingSas = null,
                            errorText = null,
                            statusText = "Connected",
                        )
                    }
                    sendDeviceStatus(socket = socket, force = true)
                    startPingLoop(socket)
                }
            }
            "token_rotated" -> {
                if (!attempt.authed.get()) return
                val newToken = obj.optString("token", "").trim()
                if (!SolenneSecurityUtils.isValidHex64(newToken)) return
                val updated = synchronized(connLock) {
                    val existing = currentPairing ?: return@synchronized null
                    val next = existing.copy(
                        token = newToken,
                        deviceId = obj.optString("device_id", "").ifBlank { existing.deviceId },
                        expiresAtMs = if (obj.has("expires_at_ms")) obj.optLong("expires_at_ms", existing.expiresAtMs) else existing.expiresAtMs,
                    )
                    currentPairing = next
                    next
                } ?: return
                scope.launch { store.save(updated) }
            }
            "error" -> {
                val code = obj.optString("code")
                val msg = obj.optString("message", "Error")
                val isDeckErr = code == "deck_error" || code == "approval_required"
                _state.update {
                    it.copy(
                        errorText = msg,
                        deckErrorText = if (isDeckErr) msg else it.deckErrorText,
                        deckErrorSeq = if (isDeckErr) it.deckErrorSeq + 1 else it.deckErrorSeq,
                        pairPendingSas = if (code == "pair_failed") null else it.pairPendingSas,
                    )
                }
                if (code == "unauthorized" && attempt.pairCode == null && attempt.pairSecret == null) {
                    unpair(fromRemote = true, reason = msg)
                }
            }
            else -> {
                if (!attempt.authed.get()) return
                handleAuthedDataMessage(obj, text)
            }
        }
    }

    private fun finalizePairOk(attempt: ConnectionAttempt, socket: WebSocket, obj: JSONObject) {
        val token = obj.optString("token", "").trim()
        val fp = attempt.observedFp.get()?.lowercase(Locale.ROOT)
        if (!SolenneSecurityUtils.isValidHex64(token) || fp.isNullOrBlank() || !SolenneSecurityUtils.isValidHex64(fp)) {
            socket.close(1008, "invalid_pair_ok")
            return
        }
        val deviceId = obj.optString("device_id", "")
        val expiresAtMs = obj.optLong("expires_at_ms", 0L)
        val saved = SavedPairing(
            host = attempt.host,
            token = token,
            certFp = fp,
            deviceId = deviceId,
            expiresAtMs = expiresAtMs,
        )
        // Mark authenticated synchronously before async disk persistence so the PC's immediate
        // initial snapshot (track, playback, artwork, volume) is never dropped during store.save().
        attempt.authed.set(true)
        scope.launch {
            val persisted = store.save(saved)
            if (!persisted) {
                socket.close(1011, "storage_failed")
                attempt.authed.set(false)
                synchronized(connLock) {
                    if (attempt.seq == activeConnSeq) {
                        handshakeJob?.cancel()
                        handshakeJob = null
                        setConnecting(false)
                    }
                }
                attempt.onAuthResult?.complete(false)
                _state.update {
                    it.copy(
                        isPaired = false,
                        isConnected = false,
                        pairPendingSas = null,
                        pairSasConfirmed = false,
                        errorText = "Failed to securely save pairing credentials. Please try again.",
                        statusText = "Pairing failed",
                    )
                }
                return@launch
            }
            if (stopped || attempt.seq != activeConnSeq) return@launch
            attempt.authed.set(true)
            synchronized(connLock) {
                handshakeJob?.cancel()
                handshakeJob = null
                currentPairing = saved
                setConnecting(false)
            }
            attempt.onAuthResult?.complete(true)
            _state.update {
                val isWiredConn = attempt.host == "127.0.0.1"
                it.copy(
                    isPaired = true,
                    isConnected = true,
                    isManuallyDisconnected = false,
                    connectedHost = attempt.host,
                    connectionTransport = if (isWiredConn) "Wired" else "Wi-Fi",
                    usbTunnelAvailable = if (isWiredConn) true else it.usbTunnelAvailable,
                    discoveredHost = attempt.host,
                    pairPendingSas = null,
                    pairSasConfirmed = false,
                    errorText = null,
                    statusText = "Connected",
                )
            }
            sendDeviceStatus(socket = socket, force = true)
            startPingLoop(socket)
        }
    }

    fun confirmPairingSas() {
        val attempt = synchronized(connLock) { activeAttempt } ?: return
        if (attempt.pairCode == null || attempt.pairSecret != null) return
        if (attempt.expectedSas.get() == null) return
        attempt.sasVerified.set(true)
        _state.update {
            it.copy(
                pairSasConfirmed = true,
                statusText = "Code confirmed. Waiting for PC approval...",
            )
        }
        val buffered = attempt.pendingPairOk.getAndSet(null)
        val bufferedSock = attempt.pendingPairOkSocket.getAndSet(null)
        if (buffered != null && bufferedSock != null && attempt.seq == activeConnSeq) {
            finalizePairOk(attempt, bufferedSock, buffered)
        }
    }

    fun rejectPairingSas() {
        val attempt: ConnectionAttempt?
        val sock: WebSocket?
        synchronized(connLock) {
            handshakeJob?.cancel()
            handshakeJob = null
            attempt = activeAttempt
            sock = ws
            setConnecting(false)
        }
        attempt?.sasVerified?.set(false)
        attempt?.pendingPairOk?.set(null)
        attempt?.pendingPairOkSocket?.set(null)
        attempt?.onAuthResult?.complete(false)
        sock?.close(1008, "sas_rejected")
        _state.update {
            it.copy(
                pairPendingSas = null,
                pairSasConfirmed = false,
                errorText = "Pairing cancelled because the verification code was rejected.",
                statusText = "Pairing cancelled",
            )
        }
    }

    private fun handleAuthedDataMessage(obj: JSONObject, text: String) {
        when (obj.optString("type")) {
            "track" -> {
                val id = obj.optString("id")
                val title = obj.optString("title")
                if (id.isEmpty() && title.isEmpty()) {
                    thumbJob?.cancel()
                    artworkJob?.cancel()
                    artworkProvider.cancelInFlight()
                    animatedJob?.cancel()
                    lyricsJob?.cancel()
                    sponsorBlockJob?.cancel()
                    sponsorBlockProvider.cancelInFlight()
                    _state.update {
                        it.copy(
                            track = null,
                            thumb = null,
                            highResArt = null,
                            animatedArtFile = null,
                            animatedPosterFrame = null,
                            animatedBackdropFrames = emptyList(),
                            animatedLoopDurationMs = 0L,
                            blurredBg = null,
                            accentColor = null,
                            lyrics = null,
                            lyricsLoading = false,
                            sponsorBlockSegments = emptyList(),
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
                val prevTrack = _state.value.track
                val sameTrack = prevTrack?.id == track.id
                val durationUpdated = sameTrack &&
                    track.durationMs >= 30_000L &&
                    kotlin.math.abs(track.durationMs - (prevTrack?.durationMs ?: 0L)) >= 4000L
                if (!sameTrack) {
                    thumbJob?.cancel()
                    artworkJob?.cancel()
                    animatedJob?.cancel()
                    lyricsJob?.cancel()
                    sponsorBlockJob?.cancel()
                    artworkProvider.cancelInFlight()
                    sponsorBlockProvider.cancelInFlight()
                }
                _state.update {
                    if (sameTrack) it.copy(track = track)
                    else it.copy(
                        track = track,
                        thumb = null,
                        highResArt = null,
                        animatedArtFile = null,
                        animatedPosterFrame = null,
                        animatedBackdropFrames = emptyList(),
                        animatedLoopDurationMs = 0L,
                        lyrics = null,
                        lyricsLoading = true,
                        sponsorBlockSegments = emptyList(),
                    )
                }
                if (!sameTrack) {
                    localLyricsTrackId = null
                    if (highResEnabled) fetchHighResForTrack(track)
                    if (animatedArtEnabled) fetchAnimatedForTrack(track)
                    fetchLyricsForTrack(track)
                    fetchSponsorBlockForTrack(track)
                } else {
                    if (highResEnabled && _state.value.highResArt == null && artworkJob?.isActive != true) {
                        fetchHighResForTrack(track)
                    }
                    if (durationUpdated) {
                        fetchSponsorBlockForTrack(track)
                        if (localLyricsTrackId != track.id) {
                            fetchLyricsForTrack(track)
                        }
                    }
                }
            }
            "playback" -> {
                val nowElapsed = SystemClock.elapsedRealtime()
                val nextState = obj.optString("state", "stopped")
                val nextPosMs = obj.optLong("position_ms", 0L).coerceAtLeast(0L)
                val nextRate = obj.optDouble("rate", 0.0)
                val nextUpdatedAt = obj.optLong("updated_at_ms", System.currentTimeMillis())
                val nextShuffle = obj.optBoolean("shuffle", false)
                val nextRepeat = obj.optString("repeat", "none")

                _state.update { cur ->
                    val prev = cur.playback
                    // Avoid micro-jitter on periodic 5s SMTC heartbeats when local clock is already within 250ms
                    val keepSmoothAnchor = nextState == "playing" &&
                        prev.state == "playing" &&
                        kotlin.math.abs(nextRate - prev.rate) < 0.01 &&
                        prev.receivedAtElapsedMs > 0L && run {
                            val effRate = if (prev.rate > 0.0) prev.rate else 1.0
                            val localEst = prev.positionMs + ((nowElapsed - prev.receivedAtElapsedMs).coerceAtLeast(0L) * effRate).toLong()
                            kotlin.math.abs(nextPosMs - localEst) < 250L
                        }
                    val pb = if (keepSmoothAnchor) {
                        prev.copy(
                            updatedAtMs = nextUpdatedAt,
                            shuffle = nextShuffle,
                            repeat = nextRepeat,
                        )
                    } else {
                        PlaybackInfo(
                            state = nextState,
                            positionMs = nextPosMs,
                            rate = nextRate,
                            updatedAtMs = nextUpdatedAt,
                            shuffle = nextShuffle,
                            repeat = nextRepeat,
                            receivedAtElapsedMs = nowElapsed,
                        )
                    }
                    cur.copy(playback = pb)
                }
            }
            "volume" -> {
                val master = obj.optInt("master", 50).coerceIn(0, 100)
                val muted = obj.optBoolean("muted", false)
                _state.update { it.copy(volume = master, isMuted = muted) }
            }
            "system_toggles" -> {
                val micMuted = obj.optBoolean("mic_muted", false)
                val nightLight = obj.optBoolean("night_light", false)
                val dnd = obj.optBoolean("dnd", false)
                val darkMode = obj.optBoolean("dark_mode", true)
                val pcLocked = obj.optBoolean("pc_locked", false)
                val pcIdleSec = obj.optInt("pc_idle_sec", 0).coerceAtLeast(0)
                _state.update {
                    it.copy(
                        micMuted = micMuted,
                        nightLightOn = nightLight,
                        dndOn = dnd,
                        darkModeOn = darkMode,
                        pcLocked = pcLocked,
                        pcIdleSec = pcIdleSec,
                    )
                }
            }
            "audio_mixer" -> {
                val arr = obj.optJSONArray("sessions")
                val list = mutableListOf<AppAudioSessionInfo>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val appId = item.optString("id")
                        if (appId.isBlank()) continue
                        list.add(
                            AppAudioSessionInfo(
                                id = appId,
                                name = item.optString("name", appId),
                                pid = item.optInt("pid", 0),
                                volume = item.optInt("volume", 100).coerceIn(0, 100),
                                muted = item.optBoolean("muted", false),
                            ),
                        )
                    }
                }
                _state.update { it.copy(audioSessions = list) }
            }
            "deck_sync" -> {
                val activeProf = obj.optString("active_profile", "Music")
                val powerEnabled = obj.optBoolean("power_actions_enabled", false)
                val confirmPower = obj.optBoolean("confirm_power", true)
                val profArr = obj.optJSONArray("profiles")
                val profiles = mutableListOf<DeckProfileInfo>()
                if (profArr != null) {
                    for (i in 0 until profArr.length()) {
                        val pObj = profArr.optJSONObject(i) ?: continue
                        val pageArr = pObj.optJSONArray("pages")
                        val pages = mutableListOf<DeckPageInfo>()
                        if (pageArr != null) {
                            for (j in 0 until pageArr.length()) {
                                val pgObj = pageArr.optJSONObject(j) ?: continue
                                val btnArr = pgObj.optJSONArray("buttons")
                                val buttons = mutableListOf<DeckButtonInfo>()
                                if (btnArr != null) {
                                    for (k in 0 until btnArr.length()) {
                                        val bObj = btnArr.optJSONObject(k) ?: continue
                                        buttons.add(
                                            DeckButtonInfo(
                                                id = bObj.optString("id"),
                                                name = bObj.optString("name", "Action"),
                                                icon = bObj.optString("icon", "spark"),
                                                color = bObj.optString("color", "neutral"),
                                                size = bObj.optString("size", "1x1"),
                                                action = bObj.optString("action"),
                                                target = bObj.optString("target"),
                                                col = bObj.optInt("col", -1),
                                                row = bObj.optInt("row", -1),
                                                iconDataUrl = bObj.optString("icon_data_url", ""),
                                                toggleMode = bObj.optString("toggle_mode", ""),
                                                holdToConfirm = bObj.optBoolean("hold_to_confirm", false),
                                            ),
                                        )
                                    }
                                }
                                pages.add(
                                    DeckPageInfo(
                                        id = pgObj.optString("id"),
                                        name = pgObj.optString("name", "Page ${j + 1}"),
                                        buttons = buttons,
                                    ),
                                )
                            }
                        }
                        profiles.add(
                            DeckProfileInfo(
                                id = pObj.optString("id"),
                                name = pObj.optString("name", "Profile"),
                                pages = pages,
                            ),
                        )
                    }
                }
                _state.update {
                    it.copy(
                        deckActiveProfile = activeProf,
                        deckProfiles = profiles,
                        deckPowerEnabled = powerEnabled,
                        deckConfirmPower = confirmPower,
                    )
                }
            }
            "auto_context_state" -> {
                val en = obj.optBoolean("enabled", true)
                val locked = obj.optBoolean("locked_manual", false)
                val app = obj.optString("app_name", "")
                val prof = obj.optString("matched_profile", "")
                val reason = obj.optString("reason", "")
                _state.update {
                    it.copy(
                        autoContextEnabled = en,
                        autoContextLockedManual = locked,
                        autoContextApp = app,
                        autoContextProfile = prof,
                        autoContextReason = reason,
                    )
                }
            }
            "clock_weather_sync" -> {
                val cw = parseClockWeatherJson(obj, fromCache = false)
                _state.update { it.copy(syncedWeather = cw) }
                if (cw.hasWeather) {
                    saveCachedWeather(text)
                }
            }
            "phone_settings_sync" -> {
                val s = obj.optJSONObject("settings")
                if (s != null) {
                    val remote = RemotePhoneSettings(
                        nonce = System.currentTimeMillis(),
                        layoutMode = s.optInt("layout_mode", 1).coerceIn(1, 5),
                        coverStyle = s.optString("cover_style", "canvas").ifBlank { "canvas" },
                        cinemaAnimMode = s.optString("cinema_anim_mode", "studio").ifBlank { "studio" },
                        mvAnimMode = s.optString("mv_anim_mode", "flow").ifBlank { "flow" },
                        artSizeScale = s.optDouble("art_size_scale", 1.0).toFloat().coerceIn(0.75f, 1.45f),
                        artCornerDp = s.optInt("art_corner_dp", 22).coerceIn(0, 36),
                        bgDimAlpha = s.optDouble("bg_dim_alpha", 0.72).toFloat().coerceIn(0.20f, 0.90f),
                        standbyClockSizeSp = s.optInt("standby_clock_size_sp", 24).coerceIn(16, 52),
                        autoPosterDelaySec = s.optInt("auto_poster_delay_sec", 0).coerceIn(0, 300),
                        animatedArtEnabled = s.optBoolean("animated_art_enabled", true),
                        highResArtEnabled = s.optBoolean("high_res_art_enabled", true),
                        useBlurredBg = s.optBoolean("use_blurred_bg", true),
                        dynamicAccentEnabled = s.optBoolean("dynamic_accent_enabled", true),
                        audioVisualizerEnabled = s.optBoolean("audio_visualizer_enabled", true),
                        showSourceLabel = s.optBoolean("show_source_label", true),
                        showShuffleRepeat = s.optBoolean("show_shuffle_repeat", true),
                        showRemainingTime = s.optBoolean("show_remaining_time", false),
                        liteVisualsEnabled = s.optBoolean("lite_visuals_enabled", false),
                        dockShowClock = s.optBoolean("dock_show_clock", false),
                        standbyClockEnabled = s.optBoolean("standby_clock_enabled", true),
                        posterModeEnabled = s.optBoolean("poster_mode_enabled", true),
                        pauseWhenMutedEnabled = s.optBoolean("pause_when_muted_enabled", false),
                        softVolumeFadeEnabled = s.optBoolean("soft_volume_fade_enabled", true),
                        lyricsSizeSp = s.optInt("lyrics_size_sp", 22).coerceIn(14, 36),
                        lyricsSpacingDp = s.optInt("lyrics_spacing_dp", 16).coerceIn(8, 32),
                        lyricsOffsetMs = s.optInt("lyrics_offset_ms", 0).coerceIn(-2000, 2000),
                        standardLyricsWeight = s.optInt("standard_lyrics_weight", 700).coerceIn(500, 900),
                        lyricsAlignment = s.optString("lyrics_alignment", "center").ifBlank { "center" },
                        lyricsAnimMode = s.optString("lyrics_anim_mode", "smooth").ifBlank { "smooth" },
                        lyricsRomanizedMode = s.optString("lyrics_romanized_mode", "off").ifBlank { "off" },
                        standardLyricsFont = s.optString("standard_lyrics_font", "inter").ifBlank { "inter" },
                        lyricsFontMode = s.optString("lyrics_font_mode", "random").ifBlank { "random" },
                        lyricsColorMode = s.optString("lyrics_color_mode", "dynamic").ifBlank { "dynamic" },
                        lyricsWordSync = s.optBoolean("lyrics_word_sync", true),
                        lyricsFocusSpotlight = s.optBoolean("lyrics_focus_spotlight", true),
                        lyricsBlurInactive = s.optBoolean("lyrics_blur_inactive", true),
                        lyricsLineScale = s.optBoolean("lyrics_line_scale", true),
                        lyricsBeatJumpEnabled = s.optBoolean("lyrics_beat_jump_enabled", true),
                        lyricsGapDots = s.optBoolean("lyrics_gap_dots", true),
                        lyricsTapToSeek = s.optBoolean("lyrics_tap_to_seek", true),
                        lyricsCanvasBgEnabled = s.optBoolean("lyrics_canvas_bg_enabled", true),
                        lyricsHidePlayed = s.optBoolean("lyrics_hide_played", false),
                        lyricsHideUnplayed = s.optBoolean("lyrics_hide_unplayed", false),
                        dockBgDimPct = s.optInt("dock_bg_dim_pct", 30).coerceIn(10, 60),
                        faceAutoCycleMin = s.optInt("face_auto_cycle_min", 0).coerceIn(0, 1440),
                        nightClockDelaySec = s.optInt("night_clock_delay_sec", 12).coerceIn(5, 300),
                        dockIdleTimeoutSec = s.optInt("dock_idle_timeout_sec", 300).coerceIn(0, 1200),
                        clock24Hour = s.optBoolean("clock_24h", false),
                        faceNowPlayingLineEnabled = s.optBoolean("face_now_playing_line_enabled", true),
                        dockModeEnabled = s.optBoolean("dock_mode_enabled", true),
                        dockDimOnPcLock = s.optBoolean("dock_dim_on_pc_lock", true),
                        nightClockModeEnabled = s.optBoolean("night_clock_mode_enabled", true),
                        oledBurnInProtection = s.optBoolean("oled_burn_in_protection", true),
                        autoSwitchToMusicOnPlay = s.optBoolean("auto_switch_to_music_on_play", false),
                        autoEnterMusicOnPlay = s.optBoolean("auto_enter_music_on_play", false),
                        homeThemeMode = s.optString("home_theme_mode", "dark").ifBlank { "dark" },
                        defaultDockScreen = s.optString("default_dock_screen", "last").ifBlank { "last" },
                        keepScreenOnMode = s.optString("keep_screen_on_mode", "always").ifBlank { "always" },
                        doubleTapSeekSec = s.optInt("double_tap_seek_sec", 10).coerceIn(5, 30),
                        autoStartOnPcConnect = s.optBoolean("auto_start_on_pc_connect", false),
                        autoStartOnCharge = s.optBoolean("auto_start_on_charge", false),
                        hapticsEnabled = s.optBoolean("haptics_enabled", true),
                        artworkGesturesEnabled = s.optBoolean("artwork_gestures_enabled", true),
                        edgeVolumeGestureEnabled = s.optBoolean("edge_volume_gesture_enabled", true),
                        edgeBrightnessGestureEnabled = s.optBoolean("edge_brightness_gesture_enabled", true),
                        doubleTapSeekEnabled = s.optBoolean("double_tap_seek_enabled", true),
                        hwVolumeKeysEnabled = s.optBoolean("hw_volume_keys_enabled", true),
                    )
                    _state.update { it.copy(remotePhoneSettings = remote) }
                }
            }
            "system_stats" -> {
                val drivesArr = obj.optJSONArray("drives")
                val drives = mutableListOf<DriveInfoItem>()
                if (drivesArr != null) {
                    for (i in 0 until drivesArr.length()) {
                        val d = drivesArr.optJSONObject(i) ?: continue
                        drives.add(
                            DriveInfoItem(
                                letter = d.optString("letter"),
                                label = d.optString("label"),
                                usedGb = d.optDouble("used_gb", 0.0).toFloat(),
                                totalGb = d.optDouble("total_gb", 0.0).toFloat(),
                            ),
                        )
                    }
                }
                val monArr = obj.optJSONArray("monitors")
                val monitors = mutableListOf<MonitorInfoItem>()
                if (monArr != null) {
                    for (i in 0 until monArr.length()) {
                        val m = monArr.optJSONObject(i) ?: continue
                        monitors.add(
                            MonitorInfoItem(
                                name = m.optString("name", "Display ${i + 1}"),
                                width = m.optInt("width", 0),
                                height = m.optInt("height", 0),
                                primary = m.optBoolean("primary", false),
                                brightness = m.optInt("brightness", 75),
                                backend = m.optString("backend", "DDC/CI"),
                                isInternal = m.optBoolean("is_internal", false),
                            ),
                        )
                    }
                }
                val stats = SystemStatsInfo(
                    cpuPct = obj.optDouble("cpu_pct", 0.0).toFloat().coerceIn(0f, 100f),
                    ramUsedGb = obj.optDouble("ram_used_gb", 0.0).toFloat().coerceAtLeast(0f),
                    ramTotalGb = obj.optDouble("ram_total_gb", 0.0).toFloat().coerceAtLeast(0f),
                    ramPct = obj.optDouble("ram_pct", 0.0).toFloat().coerceIn(0f, 100f),
                    gpuName = obj.optString("gpu_name", ""),
                    gpuPct = obj.optDouble("gpu_pct", 0.0).toFloat().coerceIn(0f, 100f),
                    gpuTempC = if (obj.isNull("gpu_temp_c")) null else obj.optDouble("gpu_temp_c").toFloat(),
                    gpuVramUsedMb = obj.optDouble("gpu_vram_used_mb", 0.0).toFloat().coerceAtLeast(0f),
                    gpuVramTotalMb = obj.optDouble("gpu_vram_total_mb", 0.0).toFloat().coerceAtLeast(0f),
                    gpuPowerW = if (obj.isNull("gpu_power_w")) null else obj.optDouble("gpu_power_w").toFloat(),
                    cpuTempC = if (obj.isNull("cpu_temp_c")) null else obj.optDouble("cpu_temp_c").toFloat(),
                    netDownMbps = obj.optDouble("net_down_mbps", 0.0).toFloat().coerceAtLeast(0f),
                    netUpMbps = obj.optDouble("net_up_mbps", 0.0).toFloat().coerceAtLeast(0f),
                    diskReadMbps = obj.optDouble("disk_read_mbps", 0.0).toFloat().coerceAtLeast(0f),
                    diskWriteMbps = obj.optDouble("disk_write_mbps", 0.0).toFloat().coerceAtLeast(0f),
                    drives = drives,
                    monitors = monitors,
                    recycleBinBytes = obj.optLong("recycle_bin_bytes", 0L),
                    recycleBinItems = obj.optLong("recycle_bin_items", 0L),
                    batteryPct = if (obj.isNull("battery_pct")) null else obj.optInt("battery_pct", -1).takeIf { it in 0..100 },
                    batteryCharging = obj.optBoolean("battery_charging", false),
                    foregroundHwnd = obj.optLong("foreground_hwnd", 0L),
                    obsConnected = obj.optBoolean("obs_connected", false),
                    obsRecording = obj.optBoolean("obs_recording", false),
                    obsRecordingMs = obj.optLong("obs_recording_ms", 0L),
                    obsStreaming = obj.optBoolean("obs_streaming", false),
                    obsScene = obj.optString("obs_scene", ""),
                    topCpuName = obj.optString("top_cpu_name", ""),
                    topCpuPct = obj.optDouble("top_cpu_pct", 0.0).toFloat().coerceIn(0f, 100f),
                    topRamName = obj.optString("top_ram_name", ""),
                    topRamDisplay = obj.optString("top_ram_display", ""),
                )
                _state.update { cur ->
                    cur.copy(
                        systemStats = stats,
                        cpuHistory = (cur.cpuHistory + stats.cpuPct).takeLast(40),
                        gpuHistory = (cur.gpuHistory + stats.gpuPct).takeLast(40),
                        ramHistory = (cur.ramHistory + stats.ramPct).takeLast(40),
                        netDownHistory = (cur.netDownHistory + stats.netDownMbps).takeLast(40),
                        netUpHistory = (cur.netUpHistory + stats.netUpMbps).takeLast(40),
                        diskReadHistory = (cur.diskReadHistory + stats.diskReadMbps).takeLast(40),
                        diskWriteHistory = (cur.diskWriteHistory + stats.diskWriteMbps).takeLast(40),
                    )
                }
            }
            "top_processes" -> {
                val metric = obj.optString("metric", "cpu")
                val arr = obj.optJSONArray("items")
                val items = mutableListOf<TopProcessInfo>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val itObj = arr.optJSONObject(i) ?: continue
                        items.add(
                            TopProcessInfo(
                                name = itObj.optString("name", "Process"),
                                value = itObj.optDouble("value", 0.0).toFloat(),
                                display = itObj.optString("display", ""),
                            ),
                        )
                    }
                }
                _state.update { cur ->
                    cur.copy(topProcessesMetric = metric, topProcesses = items)
                }
            }
            "windows_list" -> {
                val arr = obj.optJSONArray("windows")
                val list = mutableListOf<WindowItemInfo>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val w = arr.optJSONObject(i) ?: continue
                        val title = w.optString("title")
                        if (title.isBlank()) continue
                        list.add(
                            WindowItemInfo(
                                hwnd = w.optLong("hwnd", 0L),
                                title = title,
                                process = w.optString("process"),
                                icon = w.optString("icon"),
                            ),
                        )
                    }
                }
                _state.update { it.copy(openWindows = list) }
            }
            "clipboard_sync" -> {
                val arr = obj.optJSONArray("items")
                val list = mutableListOf<ClipboardEntryInfo>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        val txt = c.optString("text")
                        if (txt.isBlank()) continue
                        list.add(
                            ClipboardEntryInfo(
                                text = txt,
                                tsMs = c.optLong("ts_ms", System.currentTimeMillis()),
                            ),
                        )
                    }
                }
                _state.update { it.copy(clipboardItems = list) }
            }
            "notification_feed" -> {
                val arr = obj.optJSONArray("items")
                val list = mutableListOf<NotificationItemInfo>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val n = arr.optJSONObject(i) ?: continue
                        list.add(
                            NotificationItemInfo(
                                title = n.optString("title", "Solenne"),
                                body = n.optString("body"),
                                tsMs = n.optLong("ts_ms", System.currentTimeMillis()),
                                level = n.optString("level", "info"),
                            ),
                        )
                    }
                }
                _state.update { it.copy(notifications = list) }
            }
            "faces_deck_asset_chunk" -> {
                val hash = obj.optString("asset_hash", "")
                val idx = obj.optInt("chunk_index", -1)
                val total = obj.optInt("total_chunks", 0)
                val data = obj.optString("data", "")
                if (hash.isNotBlank() && idx >= 0 && total > 0) {
                    receiveFacesAssetChunk(hash, idx, total, data)
                }
            }
            "faces_deck_sync" -> {
                val facesJson = obj.optString("faces_json", "")
                scope.launch(Dispatchers.IO) {
                    val pushed = parseFacesDeck(facesJson)
                    if (pushed.isNotEmpty()) {
                        // PC pushed selected faces -> temporarily hide pre-bundled 12 and show ONLY user's pushed choices
                        saveCachedFacesDeck(facesJson)
                        _state.update { st ->
                            val keepSel = pushed.any { it.id == st.selectedFaceId }
                            st.copy(
                                facesDeck = pushed,
                                selectedFaceId = if (keepSel) st.selectedFaceId else pushed.first().id,
                            )
                        }
                    } else {
                        // Empty push -> restore the 12 pre-bundled starter faces
                        runCatching { facesDeckCacheFile().delete() }
                        val bundled = loadBundledFacesDeck()
                        _state.update {
                            it.copy(
                                facesDeck = bundled,
                                selectedFaceId = bundled.firstOrNull()?.id.orEmpty(),
                            )
                        }
                    }
                }
            }
            "artwork_thumb" -> {
                val trackId = obj.optString("track_id")
                val b64 = obj.optString("data_b64")
                if (b64.isNotEmpty() && b64.length <= MAX_ARTWORK_B64_CHARS && (_state.value.track?.id == trackId || _state.value.track == null)) {
                    thumbJob?.cancel()
                    thumbJob = scope.launch(Dispatchers.Default) {
                        val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return@launch
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        var sample = 1
                        val maxSrc = maxOf(bounds.outWidth, bounds.outHeight)
                        while (maxSrc / (sample * 2) >= 720) sample *= 2
                        val bmp = BitmapFactory.decodeByteArray(
                            bytes, 0, bytes.size,
                            BitmapFactory.Options().apply { inSampleSize = sample },
                        ) ?: return@launch
                        if (isLikelyBrowserAppIcon(bmp)) {
                            bmp.recycle()
                            return@launch
                        }
                        if (_state.value.track?.id != trackId && _state.value.track != null) {
                            bmp.recycle()
                            return@launch
                        }
                        val blurred = createStaticBlurredBackground(bmp)
                        val accent = extractAccentColor(bmp)
                        _state.update { cur ->
                            if (cur.track?.id == trackId || (cur.track == null && trackId.isEmpty())) {
                                val keepBetterBackdrop = cur.highResArt != null || cur.animatedBackdropFrames.isNotEmpty()
                                cur.copy(
                                    thumb = bmp,
                                    blurredBg = if (keepBetterBackdrop) cur.blurredBg else blurred,
                                    accentColor = if (keepBetterBackdrop) cur.accentColor else accent,
                                )
                            } else cur
                        }
                    }
                }
            }
            "local_lyrics" -> {
                val trackId = obj.optString("track_id")
                val syncedRaw = obj.optString("synced_lrc", "").takeIf { it.isNotBlank() && it != "null" }
                val plainRaw = obj.optString("plain", "").takeIf { it.isNotBlank() && it != "null" }
                val source = obj.optString("source", "Local File")
                val parsed = lyricsProvider.parseLocalLyrics(syncedRaw, plainRaw, source)
                if (parsed != null && (_state.value.track?.id == trackId || _state.value.track == null)) {
                    localLyricsTrackId = trackId
                    lyricsJob?.cancel()
                    _state.update { cur ->
                        if (cur.track?.id == trackId || cur.track == null) {
                            cur.copy(lyrics = parsed, lyricsLoading = false)
                        } else cur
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
            "pc_shutdown" -> {
                val reason = obj.optString("reason", "windows_shutdown")
                _state.update {
                    it.copy(
                        pcShutdownSeq = it.pcShutdownSeq + 1,
                        pcShutdownReason = reason,
                    )
                }
            }
        }
    }

    private fun parseClockWeatherJson(obj: JSONObject, fromCache: Boolean): SyncedWeatherInfo {
        val hourlyArr = obj.optJSONArray("hourly")
        val hourly = mutableListOf<HourlyForecastInfo>()
        if (hourlyArr != null) {
            for (i in 0 until hourlyArr.length()) {
                val h = hourlyArr.optJSONObject(i) ?: continue
                hourly.add(
                    HourlyForecastInfo(
                        hour = h.optInt("hour", 0),
                        tempC = h.optDouble("temp_c", 0.0),
                        weatherCode = h.optInt("weather_code", 0),
                        precipProb = h.optInt("precip_prob", 0),
                        isDay = h.optBoolean("is_day", true),
                    ),
                )
            }
        }
        return SyncedWeatherInfo(
            clock24h = obj.optBoolean("clock_24h", false),
            clockShowSeconds = obj.optBoolean("clock_show_seconds", false),
            clockFace = obj.optString("clock_face", "matrix_dot").ifBlank { "matrix_dot" },
            showHourly = obj.optBoolean("show_hourly", true),
            showNowPlaying = obj.optBoolean("show_now_playing", true),
            pixelShift = obj.optBoolean("pixel_shift", true),
            nightDim = obj.optBoolean("night_dim", true),
            nightStartHour = obj.optInt("night_start_hour", 23).coerceIn(0, 23),
            nightEndHour = obj.optInt("night_end_hour", 7).coerceIn(0, 23),
            bgMode = obj.optString("bg_mode", "weather_sky").ifBlank { "weather_sky" },
            bgPreset = obj.optString("bg_preset", "amber").ifBlank { "amber" },
            clockFont = obj.optString("clock_font", "sans").ifBlank { "sans" },
            digitStyle = obj.optString("digit_style", "solid").ifBlank { "solid" },
            accent = obj.optString("accent", "auto").ifBlank { "auto" },
            nightRed = obj.optBoolean("night_red", true),
            bgDim = obj.optInt("bg_dim", 35).coerceIn(0, 85),
            clockOpacity = obj.optInt("clock_opacity", 100).coerceIn(15, 100),
            clockWeight = obj.optInt("clock_weight", 700).coerceIn(100, 900),
            clockScale = obj.optDouble("clock_scale", 1.0).toFloat().coerceIn(0.55f, 1.85f),
            clockStretchY = obj.optDouble("clock_stretch_y", 1.0).toFloat().coerceIn(0.75f, 1.85f),
            depthEffect = obj.optBoolean("depth_effect", false),
            depthThreshold = obj.optInt("depth_threshold", 52).coerceIn(10, 90),
            weatherUnit = obj.optString("weather_unit", "C"),
            city = obj.optString("city"),
            tempC = obj.optDouble("temp_c", 0.0),
            feelsLikeC = obj.optDouble("feels_like_c", 0.0),
            highC = obj.optDouble("high_c", 0.0),
            lowC = obj.optDouble("low_c", 0.0),
            humidityPct = obj.optInt("humidity_pct", 0),
            windKmh = obj.optDouble("wind_kmh", 0.0),
            weatherCode = obj.optInt("weather_code", 0),
            precipProbPct = obj.optInt("precip_prob_pct", 0),
            uvIndex = obj.optDouble("uv_index", 0.0),
            sunrise = obj.optString("sunrise"),
            sunset = obj.optString("sunset"),
            condition = obj.optString("condition"),
            isDay = obj.optBoolean("is_day", true),
            updatedAtMs = obj.optLong("updated_at_ms", 0L),
            hourly = hourly,
            hasWeather = obj.optBoolean("has_weather", false),
            fromCache = fromCache,
        )
    }

    private fun saveCachedWeather(rawJson: String) {
        runCatching {
            context.getSharedPreferences("solenne_weather_cache", Context.MODE_PRIVATE)
                .edit()
                .putString("last_cw_json", rawJson)
                .apply()
        }
    }

    private class PendingAsset(
        val total: Int,
        val slots: Array<String?>,
        var totalChars: Int,
        val createdAtMs: Long,
    )

    private val pendingAssetChunks = HashMap<String, PendingAsset>()

    private fun facesAssetsDir(): File = File(context.filesDir, "faces_assets").apply { mkdirs() }

    private fun receiveFacesAssetChunk(hash: String, index: Int, total: Int, data: String) {
        val cleanHash = hash.trim().lowercase(Locale.ROOT)
        if (!SolenneSecurityUtils.isValidAssetHash(cleanHash)) return
        if (total !in 1..MAX_ASSET_CHUNKS || index !in 0 until total) return
        if (data.length > MAX_ASSET_CHUNK_CHARS) return

        val now = System.currentTimeMillis()
        val assembled: String?
        synchronized(pendingAssetChunks) {
            // Evict stale incomplete transfers older than 60s
            val iter = pendingAssetChunks.entries.iterator()
            while (iter.hasNext()) {
                if (now - iter.next().value.createdAtMs > ASSET_CHUNK_TTL_MS) {
                    iter.remove()
                }
            }
            val entry = pendingAssetChunks[cleanHash] ?: run {
                if (pendingAssetChunks.size >= MAX_PENDING_ASSETS) return
                PendingAsset(
                    total = total,
                    slots = arrayOfNulls(total),
                    totalChars = 0,
                    createdAtMs = now,
                ).also { pendingAssetChunks[cleanHash] = it }
            }
            // Reject conflicting total or duplicate chunk index
            if (entry.total != total) {
                pendingAssetChunks.remove(cleanHash)
                return
            }
            if (entry.slots[index] != null) return
            if (entry.totalChars + data.length > MAX_ASSET_BYTES) {
                pendingAssetChunks.remove(cleanHash)
                return
            }
            entry.slots[index] = data
            entry.totalChars += data.length
            if (entry.slots.all { it != null }) {
                pendingAssetChunks.remove(cleanHash)
                assembled = buildString(entry.totalChars) {
                    for (part in entry.slots) append(part)
                }
            } else {
                assembled = null
            }
        }

        if (assembled != null) {
            scope.launch(Dispatchers.IO) {
                val bytes = assembled.toByteArray(Charsets.UTF_8)
                if (bytes.size > MAX_ASSET_BYTES) return@launch
                if (!verifyAssetDigestMatches(cleanHash, bytes)) return@launch
                val dir = facesAssetsDir()
                val target = SolenneSecurityUtils.isCanonicalChildFile(dir, "$cleanHash.txt") ?: return@launch
                writeFileAtomically(dir, target, bytes)
            }
        }
    }

    private fun writeFileAtomically(dir: File, target: File, bytes: ByteArray) {
        runCatching {
            val tmp = File.createTempFile("solenne_", ".tmp", dir)
            try {
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
        }
    }

    private fun hydrateFacesDeckAssets(raw: String): String {
        if (!raw.contains("asset_ref:")) return raw
        val dir = facesAssetsDir()
        return Regex("asset_ref:([a-f0-9]{16,64})").replace(raw) { m ->
            val hash = m.groupValues[1]
            val f = SolenneSecurityUtils.isCanonicalChildFile(dir, "$hash.txt") ?: return@replace m.value
            if (f.exists()) runCatching { f.readText() }.getOrDefault(m.value) else m.value
        }
    }

    private fun facesDeckCacheFile(): File = File(context.filesDir, "faces_deck.json")

    private fun parseFacesDeck(raw: String): List<FaceDeckItem> {
        val items = mutableListOf<FaceDeckItem>()
        if (raw.isBlank() || raw.length > MAX_ASSET_BYTES) return items
        // Keep asset_ref:<hash> tokens lazy in RAM; SolenneFacesPage hydrates only the active face on Dispatchers.IO.
        runCatching {
            val arr = org.json.JSONArray(raw)
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                f.remove("thumbnailDataUrl")
                f.remove("thumbnailLandscapeDataUrl")
                items.add(
                    FaceDeckItem(
                        id = f.optString("id", "face_$i"),
                        name = f.optString("name", "Untitled Face"),
                        badge = f.optString("badge", ""),
                        background = f.optString("backgroundFile", f.optString("background", "")),
                        thumbnailDataUrl = "",
                        presetJson = f.toString(),
                    ),
                )
            }
        }
        return items
    }

    private fun saveCachedFacesDeck(raw: String) {
        val bytes = raw.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_ASSET_BYTES) return
        writeFileAtomically(context.filesDir, facesDeckCacheFile(), bytes)
    }

    private fun loadBundledFacesDeck(): List<FaceDeckItem> {
        return runCatching {
            val raw = context.assets.open("face-viewer/presets/default_presets.json")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val all = parseFacesDeck(raw)
            val byFile = HashMap<String, FaceDeckItem>(all.size)
            for (item in all) {
                val entryPath = runCatching {
                    JSONObject(item.presetJson).optJSONObject("background")?.optString("entryPath", "").orEmpty()
                }.getOrDefault("")
                val fname = entryPath.substringAfterLast('/')
                if (fname.isNotBlank()) byFile[fname] = item
            }
            val curated = ANDROID_BUNDLED_STARTER_BGS.mapNotNull { byFile[it] }
            if (curated.isNotEmpty()) curated else all.take(12)
        }.getOrDefault(emptyList())
    }

    private fun loadCachedFacesDeck(): List<FaceDeckItem> {
        val prefs = context.getSharedPreferences("solenne_faces_prefs", Context.MODE_PRIVATE)
        val deckVer = prefs.getInt("bundled_deck_version", 0)
        if (deckVer < BUNDLED_DECK_VERSION) {
            runCatching { facesDeckCacheFile().delete() }
            prefs.edit().putInt("bundled_deck_version", BUNDLED_DECK_VERSION).apply()
            return loadBundledFacesDeck()
        }
        val cached = runCatching {
            val file = facesDeckCacheFile()
            if (!file.exists()) return@runCatching emptyList()
            parseFacesDeck(file.readText())
        }.getOrDefault(emptyList())
        return if (cached.isNotEmpty()) cached else loadBundledFacesDeck()
    }

    private fun loadCachedWeather(): SyncedWeatherInfo? {
        val raw = runCatching {
            context.getSharedPreferences("solenne_weather_cache", Context.MODE_PRIVATE)
                .getString("last_cw_json", null)
        }.getOrNull() ?: return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return parseClockWeatherJson(obj, fromCache = true)
    }

    /**
     * Rejects browser app icons (e.g. Brave lion, Chrome, Edge) that Windows SMTC
     * briefly emits during track transitions before real album art loads.
     * Real album covers are opaque edge-to-edge; browser icons have transparent corners or tiny dimensions.
     */
    private fun isLikelyBrowserAppIcon(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w < 96 || h < 96) return true
        val corners = listOf(
            bmp.getPixel(0, 0),
            bmp.getPixel(w - 1, 0),
            bmp.getPixel(0, h - 1),
            bmp.getPixel(w - 1, h - 1),
        )
        val transparentCorners = corners.count { android.graphics.Color.alpha(it) < 220 }
        return transparentCorners >= 2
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
                    val keepAnimBackdrop = cur.animatedArtFile != null && cur.animatedBackdropFrames.isNotEmpty()
                    cur.copy(
                        highResArt = highRes,
                        blurredBg = if (keepAnimBackdrop) cur.blurredBg else blurred,
                        accentColor = if (keepAnimBackdrop) cur.accentColor else accent,
                    )
                } else cur
            }
        }
    }

    private fun fetchAnimatedForTrack(track: TrackInfo) {
        animatedJob?.cancel()
        animatedJob = scope.launch {
            val res = animatedArtworkProvider.fetchMotionAndStaticArt(track)
            if (res.mp4File != null) {
                _state.update { cur ->
                    if (cur.track?.id == track.id && animatedArtEnabled) {
                        cur.copy(animatedArtFile = res.mp4File)
                    } else cur
                }
                // Extract 1..3 representative 160x160 keyframes ONCE off-main-thread so the
                // blurred gradient & accent always match the actual animated cover (and smoothly
                // crossfade if the animated cover shifts scenes/colors across its loop!).
                val (posterFrame, animFrames, loopDurMs) = extractAnimatedBackdropKeyframes(res.mp4File)
                if (animFrames.isNotEmpty()) {
                    val primaryFrame = animFrames.first()
                    val (blurred, accent) = withContext(Dispatchers.Default) {
                        Pair(createStaticBlurredBackground(primaryFrame), extractAccentColor(primaryFrame))
                    }
                    _state.update { cur ->
                        if (cur.track?.id == track.id && animatedArtEnabled) {
                            cur.copy(
                                animatedPosterFrame = posterFrame ?: primaryFrame,
                                animatedBackdropFrames = animFrames,
                                animatedLoopDurationMs = loopDurMs,
                                blurredBg = blurred,
                                accentColor = accent,
                            )
                        } else cur
                    }
                }
            }
            // Fallback upgrade: if iTunes/Deezer/YTM missed a track (e.g. indie/regional) or returned low-res,
            // use Apple Music Catalog's official 1200x1200 static cover so artwork is ALWAYS razor-sharp!
            val staticUrl = res.staticArtworkUrl
            if (highResEnabled && !staticUrl.isNullOrBlank()) {
                val existing = _state.value.highResArt
                if (existing == null || existing.width < 500 || existing.height < 500) {
                    val amBmp = artworkProvider.downloadHighResUrl(staticUrl, track.id)
                    if (amBmp != null) {
                        val (blurred, accent) = withContext(Dispatchers.Default) {
                            Pair(createStaticBlurredBackground(amBmp), extractAccentColor(amBmp))
                        }
                        _state.update { cur ->
                            if (cur.track?.id == track.id && (cur.highResArt == null || cur.highResArt.width < amBmp.width)) {
                                val keepAnimBackdrop = cur.animatedArtFile != null && cur.animatedBackdropFrames.isNotEmpty()
                                cur.copy(
                                    highResArt = amBmp,
                                    blurredBg = if (keepAnimBackdrop) cur.blurredBg else blurred,
                                    accentColor = if (keepAnimBackdrop) cur.accentColor else accent,
                                )
                            } else cur
                        }
                    }
                }
            }
        }
    }

    /**
     * Extracts up to 3 tiny 160x160 keyframes (20%, 50%, 80%) from an animated cover MP4 once on IO.
     * If the animation changes scenes/colors noticeably across the loop, returns all distinct frames
     * so the UI smoothly crossfades the blurred gradient; otherwise returns 1 representative frame.
     */
    private fun extractAnimatedBackdropKeyframes(mp4: File): Triple<Bitmap?, List<Bitmap>, Long> {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(mp4.absolutePath)
            val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceIn(2000L, 30_000L)
                ?: 6000L
            val sampleFracs = floatArrayOf(0.20f, 0.50f, 0.80f)
            val rawFrames = ArrayList<Bitmap>(3)
            val posterCandidates = ArrayList<Bitmap>(3)
            for (frac in sampleFracs) {
                val timeUs = (durMs * 1000L * frac).toLong()
                val raw = runCatching {
                    mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                }.getOrNull() ?: continue
                val maxSide = maxOf(raw.width, raw.height).coerceAtLeast(1)
                val posterScale = (512f / maxSide.toFloat()).coerceAtMost(1f)
                val pw = (raw.width * posterScale).toInt().coerceAtLeast(1)
                val ph = (raw.height * posterScale).toInt().coerceAtLeast(1)
                val poster = if (posterScale < 0.99f) Bitmap.createScaledBitmap(raw, pw, ph, true) else raw
                val small = Bitmap.createScaledBitmap(poster, 160, 160, true)
                if (poster !== raw) raw.recycle()
                posterCandidates.add(poster)
                rawFrames.add(small)
            }
            if (rawFrames.isEmpty()) return Triple(null, emptyList(), durMs)

            // Compute average RGB per frame to filter black fade-in frames and detect scene color shifts
            fun avgRgb(bmp: Bitmap): IntArray {
                val step = 16
                var rSum = 0L; var gSum = 0L; var bSum = 0L; var cnt = 0L
                var y = 8
                while (y < bmp.height) {
                    var x = 8
                    while (x < bmp.width) {
                        val px = bmp.getPixel(x, y)
                        rSum += (px shr 16) and 0xFF
                        gSum += (px shr 8) and 0xFF
                        bSum += px and 0xFF
                        cnt++
                        x += step
                    }
                    y += step
                }
                if (cnt == 0L) return intArrayOf(0, 0, 0)
                return intArrayOf((rSum / cnt).toInt(), (gSum / cnt).toInt(), (bSum / cnt).toInt())
            }

            val rgbs = rawFrames.map { avgRgb(it) }
            val nonBlackIndices = rgbs.indices.filter { idx ->
                val c = rgbs[idx]
                (c[0] + c[1] + c[2]) / 3 >= 12
            }
            val keepIndices = if (nonBlackIndices.isNotEmpty()) nonBlackIndices else listOf(0)

            // Deduplicate visually similar frames (keep multiple only if color shifts >= 38 RGB units)
            val chosen = ArrayList<Bitmap>(keepIndices.size)
            val chosenRgbs = ArrayList<IntArray>(keepIndices.size)
            for (idx in keepIndices) {
                val c = rgbs[idx]
                val isDistinct = chosenRgbs.all { prev ->
                    kotlin.math.abs(c[0] - prev[0]) +
                        kotlin.math.abs(c[1] - prev[1]) +
                        kotlin.math.abs(c[2] - prev[2]) >= 38
                }
                if (chosen.isEmpty() || isDistinct) {
                    chosen.add(rawFrames[idx])
                    chosenRgbs.add(c)
                }
            }
            val posterIdx = keepIndices.firstOrNull() ?: 0
            val chosenPoster = posterCandidates.getOrNull(posterIdx)
            for (i in posterCandidates.indices) {
                if (i != posterIdx) posterCandidates[i].recycle()
            }
            for (bmp in rawFrames) {
                if (bmp !in chosen) bmp.recycle()
            }
            Triple(chosenPoster, chosen, durMs)
        } catch (_: Throwable) {
            Triple(null, emptyList(), 6000L)
        } finally {
            runCatching { mmr.release() }
        }
    }

    /**
     * Imports a user-selected local .lrc or .ttml file for the currently active track,
     * persists it to the offline lyrics cache, and updates the live UI immediately.
     */
    fun importLocalLyricsFile(rawContent: String, fileName: String): LyricsResult? {
        val track = _state.value.track ?: return null
        val parsed = lyricsProvider.importLocalFileForTrack(track, rawContent, fileName) ?: return null
        localLyricsTrackId = track.id
        lyricsJob?.cancel()
        _state.update { cur ->
            if (cur.track?.id == track.id) {
                cur.copy(lyrics = parsed, lyricsLoading = false)
            } else cur
        }
        return parsed
    }

    private fun fetchLyricsForTrack(track: TrackInfo) {
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            // Instant 0ms hit for already-cached tracks
            val cached = lyricsProvider.getCachedLyrics(track)
            if (cached != null) {
                _state.update { cur ->
                    if (cur.track?.id == track.id && localLyricsTrackId != track.id) {
                        cur.copy(lyrics = cached, lyricsLoading = false)
                    } else cur
                }
                return@launch
            }
            if (localLyricsTrackId == track.id) return@launch
            if (!onlineLyricsEnabled) {
                _state.update { cur ->
                    if (cur.track?.id == track.id && localLyricsTrackId != track.id) {
                        cur.copy(lyricsLoading = false)
                    } else cur
                }
                return@launch
            }
            val fetched = lyricsProvider.fetchLyrics(track)
            if (localLyricsTrackId == track.id) return@launch
            _state.update { cur ->
                if (cur.track?.id == track.id && localLyricsTrackId != track.id) {
                    cur.copy(lyrics = fetched, lyricsLoading = false)
                } else cur
            }
        }
    }

    private fun fetchSponsorBlockForTrack(track: TrackInfo) {
        sponsorBlockJob?.cancel()
        if (!sponsorBlockEnabled) return
        val src = track.source.lowercase(Locale.ROOT)
        // Only apply YouTube SponsorBlock off-topic adjustments to browser/YouTube sessions, never pure audio apps
        val isPureAudioApp = src.contains("spotify") || src.contains("applemusic") || src.contains("tidal") ||
            src.contains("musicbee") || src.contains("foobar") || src.contains("vlc") || src.contains("aimp")
        if (isPureAudioApp) return
        sponsorBlockJob = scope.launch {
            val segments = sponsorBlockProvider.fetchOfftopicSegments(track)
            if (segments.isEmpty()) return@launch
            _state.update { cur ->
                if (cur.track?.id == track.id) {
                    // Extra safety check: if synced lyrics are already loaded, verify subtracting
                    // non-music segments doesn't make the adjusted duration much shorter than the lyrics.
                    val totalOffMs = segments.sumOf { it.endMs - it.startMs }
                    val lastLyricMs = cur.lyrics?.synced?.lastOrNull()?.let {
                        if (it.endMs > it.timeMs) it.endMs else it.timeMs
                    } ?: 0L
                    val adjustedDurMs = track.durationMs - totalOffMs
                    if (lastLyricMs > 0L && adjustedDurMs < lastLyricMs - 18_000L) {
                        cur
                    } else {
                        cur.copy(sponsorBlockSegments = segments)
                    }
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

    private fun registerNetworkCallback() {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (stopped || manualDisconnect || _state.value.certMismatch) return
                    val p = synchronized(connLock) { currentPairing }
                    if (p != null && !_state.value.isConnected && !isConnecting) {
                        backoffMs = 0L
                        scope.launch {
                            stopMdnsDiscovery()
                            startMdnsDiscovery()
                            val targetHost = resolveTargetHost(p)
                            if (!_state.value.isConnected && !isConnecting && !manualDisconnect) {
                                connect(targetHost, port = 9443, pinnedFp = p.certFp, pairCode = null, pairSecret = null)
                            }
                        }
                    }
                }
            }
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            cm.registerNetworkCallback(req, cb)
            networkCallback = cb
        }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(cb)
        }
    }

    private fun scheduleReconnect() {
        if (manualDisconnect || stopped || _state.value.certMismatch) return
        synchronized(connLock) {
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                val waitMs = backoffMs
                if (waitMs > 0L) delay(waitMs)
                if (manualDisconnect || stopped || _state.value.certMismatch) return@launch
                backoffMs = (if (backoffMs <= 0L) 1000L else backoffMs * 2).coerceAtMost(5_000L)
                val p = synchronized(connLock) { currentPairing } ?: return@launch
                // If PC IP changed on DHCP or mDNS missed it, probe LAN in background while foregrounded
                val scanActive = synchronized(connLock) { lanScanJob?.isActive == true }
                if (appInForeground && backoffMs >= 2000L && !scanActive) {
                    startLanScan()
                }
                if (!manualDisconnect && !stopped && !_state.value.certMismatch) {
                    val targetHost = resolveTargetHost(p)
                    connect(targetHost, port = 9443, pinnedFp = p.certFp, pairCode = null, pairSecret = null)
                }
            }
        }
    }

    private fun onPcHostFound(ip: String, mdnsFpPrefix: String? = null, fromMdns: Boolean = false) {
        if (manualDisconnect || stopped) return
        val clean = ip.substringBefore('%').trim()
        // Reject IPv6 / loopback / empty / malformed hosts so wss://<ip>:9443 always gets a valid LAN IPv4
        if (clean.isEmpty() || clean.contains(':') || clean.startsWith("127.") || !SolenneSecurityUtils.isValidSolenneHost(clean)) return
        val p = synchronized(connLock) { currentPairing }
        if (p != null) {
            // Require a non-empty matching `fp` TXT prefix on mDNS when paired so rogue devices cannot hijack discovery.
            if (fromMdns && mdnsFpPrefix.isNullOrBlank()) return
            if (!mdnsFpPrefix.isNullOrBlank() && !p.certFp.startsWith(mdnsFpPrefix.lowercase(Locale.ROOT), ignoreCase = true)) {
                return
            }
            if (!_state.value.isConnected && !isConnecting && !manualDisconnect) {
                // Connect using pinned certFp; only persist the new host inside ack("auth") after verification.
                connect(clean, port = 9443, pinnedFp = p.certFp, pairCode = null, pairSecret = null)
            }
            return
        }
        _state.update { cur ->
            cur.copy(
                discoveredHost = clean,
                statusText = "Found PC at $clean",
            )
        }
    }

    private fun getLocalWifiIpv4WithPrefix(): Pair<String, Int>? {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork
            val props = if (active != null) cm.getLinkProperties(active) else null
            val v4Link = props?.linkAddresses?.firstOrNull { la ->
                val addr = la.address
                addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress
            }
            if (v4Link != null) {
                val ip = v4Link.address.hostAddress
                if (!ip.isNullOrBlank()) {
                    return ip to v4Link.prefixLength.coerceIn(24, 30)
                }
            }
        }
        return getLocalWifiIpv4()?.let { it to 24 }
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

    private fun ipv4ToInt(ip: String): Int? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        var acc = 0
        for (part in parts) {
            val v = part.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            acc = (acc shl 8) or v
        }
        return acc
    }

    private fun intToIpv4(v: Int): String =
        "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"

    /**
     * Fast parallel LAN TCP probe on port 9443 using the active interface's real subnet prefix
     * (safely clamped between /24 and /30 so huge networks never stall).
     * When paired, continues past hosts that fail TLS pin verification.
     */
    private fun startLanScan() {
        if (manualDisconnect || !appInForeground || stopped) return
        synchronized(connLock) {
            lanScanJob?.cancel()
            lanScanJob = scope.launch(Dispatchers.IO) {
                val (localIp, prefixLen) = getLocalWifiIpv4WithPrefix() ?: return@launch
                val selfInt = ipv4ToInt(localIp) ?: return@launch
                val clampedPrefix = prefixLen.coerceIn(24, 30)
                val hostBits = 32 - clampedPrefix
                val mask = if (clampedPrefix == 0) 0 else (-1 shl hostBits)
                val netStart = selfInt and mask
                val totalAddrs = 1 shl hostBits
                val candidates = ArrayList<String>(maxOf(0, totalAddrs - 2))
                for (offset in 1 until (totalAddrs - 1)) {
                    val ipInt = netStart or offset
                    if (ipInt == selfInt) continue
                    candidates.add(intToIpv4(ipInt))
                }

                var foundMatch = false
                val failedHosts = HashSet<String>()
                for (batchStart in candidates.indices step 64) {
                    if (foundMatch || !isActive || manualDisconnect || !appInForeground || stopped) break
                    val batchEnd = minOf(batchStart + 64, candidates.size)
                    val openHosts = java.util.Collections.synchronizedList(ArrayList<String>())
                    coroutineScope {
                        for (i in batchStart until batchEnd) {
                            val candidate = candidates[i]
                            if (candidate in failedHosts) continue
                            launch {
                                if (manualDisconnect || stopped) return@launch
                                val reachable = runCatching {
                                    Socket().use { s ->
                                        s.connect(InetSocketAddress(candidate, 9443), 260)
                                        true
                                    }
                                }.getOrDefault(false)
                                if (reachable) openHosts.add(candidate)
                            }
                        }
                    }

                    for (candidate in openHosts) {
                        if (!isActive || manualDisconnect || !appInForeground || stopped) break
                        val pairing = synchronized(connLock) { currentPairing }
                        if (pairing == null) {
                            onPcHostFound(candidate, fromMdns = false)
                            foundMatch = true
                            break
                        }
                        if (_state.value.isConnected) {
                            foundMatch = true
                            break
                        }
                        val authDeferred = CompletableDeferred<Boolean>()
                        connect(
                            host = candidate,
                            port = 9443,
                            pinnedFp = pairing.certFp,
                            pairCode = null,
                            pairSecret = null,
                            onAuthResult = authDeferred,
                        )
                        val verified = withTimeoutOrNull(7_000L) { authDeferred.await() } ?: false
                        if (verified) {
                            foundMatch = true
                            break
                        }
                        failedHosts.add(candidate)
                    }
                }
                if (!foundMatch && !manualDisconnect && !_state.value.isPaired && _state.value.discoveredHost.isBlank()) {
                    _state.update {
                        it.copy(statusText = "PC not found on Wi-Fi. Make sure Solenne is running on your PC or enter its IP manually.")
                    }
                }
            }
        }
    }

    private fun handleResolvedService(info: NsdServiceInfo) {
        if (manualDisconnect || !appInForeground || stopped) return
        val fpBytes = info.attributes?.get("fp")
        val fpPrefix = fpBytes?.let { String(it, Charsets.UTF_8).trim() }
        val ipv4 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        } else {
            @Suppress("DEPRECATION")
            info.host?.hostAddress
        }
        if (ipv4 != null) onPcHostFound(ipv4, mdnsFpPrefix = fpPrefix, fromMdns = true)
    }

    private fun enqueueResolve(service: NsdServiceInfo) {
        val nextToResolve: NsdServiceInfo?
        val mgr: NsdManager?
        synchronized(connLock) {
            if (stopped || manualDisconnect || !appInForeground) return
            if (pendingResolveQueue.size >= 32) return
            pendingResolveQueue.addLast(service)
            if (resolveInFlight) return
            resolveInFlight = true
            nextToResolve = pendingResolveQueue.removeFirstOrNull()
            mgr = nsdManager
        }
        if (nextToResolve != null && mgr != null) {
            resolveNextService(mgr, nextToResolve)
        } else {
            synchronized(connLock) { resolveInFlight = false }
        }
    }

    private fun finishResolveAndDrain() {
        val nextToResolve: NsdServiceInfo?
        val mgr: NsdManager?
        synchronized(connLock) {
            if (stopped || manualDisconnect || !appInForeground) {
                pendingResolveQueue.clear()
                resolveInFlight = false
                return
            }
            nextToResolve = pendingResolveQueue.removeFirstOrNull()
            if (nextToResolve == null) {
                resolveInFlight = false
                return
            }
            mgr = nsdManager
        }
        val serviceToResolve = nextToResolve
        if (mgr != null && serviceToResolve != null) {
            resolveNextService(mgr, serviceToResolve)
        } else {
            synchronized(connLock) { resolveInFlight = false }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNextService(mgr: NsdManager, service: NsdServiceInfo) {
        val ok = runCatching {
            mgr.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    finishResolveAndDrain()
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    handleResolvedService(info)
                    finishResolveAndDrain()
                }
            })
        }.isSuccess
        if (!ok) {
            finishResolveAndDrain()
        }
    }

    private fun startMdnsDiscovery() {
        synchronized(connLock) {
            if (manualDisconnect || !appInForeground || stopped || discoveryListener != null) return
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (multicastLock == null) {
                multicastLock = wifi?.createMulticastLock("solenne_mdns")?.apply {
                    setReferenceCounted(false)
                }
            }
            runCatching { if (multicastLock?.isHeld == false) multicastLock?.acquire() }
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            nsdManager = mgr
            if (mgr == null) {
                multicastLock?.let { if (it.isHeld) runCatching { it.release() } }
                return
            }

            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (manualDisconnect || !appInForeground || stopped) return
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val cb = object : NsdManager.ServiceInfoCallback {
                            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                                synchronized(connLock) { serviceInfoCallbacks.remove(this) }
                                runCatching { mgr.unregisterServiceInfoCallback(this) }
                            }
                            override fun onServiceUpdated(info: NsdServiceInfo) {
                                handleResolvedService(info)
                            }
                            override fun onServiceLost() {
                                synchronized(connLock) { serviceInfoCallbacks.remove(this) }
                                runCatching { mgr.unregisterServiceInfoCallback(this) }
                            }
                            override fun onServiceInfoCallbackUnregistered() {
                                synchronized(connLock) { serviceInfoCallbacks.remove(this) }
                            }
                        }
                        synchronized(connLock) {
                            if (serviceInfoCallbacks.size < 16) {
                                serviceInfoCallbacks.add(cb)
                            } else {
                                return
                            }
                        }
                        runCatching { mgr.registerServiceInfoCallback(service, { r -> scope.launch { r.run() } }, cb) }
                    } else {
                        enqueueResolve(service)
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    synchronized(connLock) {
                        discoveryListener = null
                        pendingResolveQueue.clear()
                        resolveInFlight = false
                        multicastLock?.let { if (it.isHeld) runCatching { it.release() } }
                    }
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            discoveryListener = listener
            val started = runCatching {
                mgr.discoverServices("_solenne._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
            }.isSuccess
            if (!started) {
                discoveryListener = null
                multicastLock?.let { if (it.isHeld) runCatching { it.release() } }
            }
        }
    }

    private fun stopMdnsDiscovery() {
        val listener: NsdManager.DiscoveryListener?
        val callbacks: List<Any>
        val mgr: NsdManager?
        val lock: WifiManager.MulticastLock?
        synchronized(connLock) {
            listener = discoveryListener
            discoveryListener = null
            callbacks = serviceInfoCallbacks.toList()
            serviceInfoCallbacks.clear()
            pendingResolveQueue.clear()
            resolveInFlight = false
            mgr = nsdManager
            lock = multicastLock
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            for (cb in callbacks) {
                if (cb is NsdManager.ServiceInfoCallback) {
                    runCatching { mgr?.unregisterServiceInfoCallback(cb) }
                }
            }
        }
        listener?.let { runCatching { mgr?.stopServiceDiscovery(it) } }
        lock?.let { if (it.isHeld) runCatching { it.release() } }
    }

    companion object {
        private const val MAX_WS_TEXT_CHARS = 2 * 1024 * 1024
        private const val MAX_ARTWORK_B64_CHARS = 4 * 1024 * 1024
        private const val BUNDLED_DECK_VERSION = 6
        private val ANDROID_BUNDLED_STARTER_BGS = listOf(
            "31 weather_sky_shader.html",
            "01 fluid_morph.html",
            "06 minecraft-meadow-bg.html",
            "27 16_9_pixel_art_kitchen_24_hour_loop.html",
            "28 16_9_sunlit_balcony_plant_24_hour_loop.html",
            "35 cozy_winter_room_living_pixel_scene.html",
            "37 sakura_dusk_alley_living_landscape_pixel_scene.html",
            "40 solenne_pixel_ramen_street_background.html",
            "18 orb.html",
            "25 ink_ridges.html",
            "30 koi_pond_water.html",
            "22 topography_background.html",
        )
        private const val MAX_ASSET_BYTES = 24 * 1024 * 1024
        private const val MAX_ASSET_CHUNKS = 512
        private const val MAX_ASSET_CHUNK_CHARS = 131_072
        private const val MAX_PENDING_ASSETS = 16
        private const val ASSET_CHUNK_TTL_MS = 60_000L
        private const val TOKEN_ROTATE_WINDOW_MS = 14L * 24L * 60L * 60L * 1000L
    }
}
