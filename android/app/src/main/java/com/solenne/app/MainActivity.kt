package com.solenne.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private lateinit var client: SolenneClient
    private lateinit var settingsStore: SettingsStore
    private var hwVolumeEnabled: Boolean = true
    private var userBrightness: Float? = null
    private var isIdleDimmedState: Boolean = false
    private var dismissedToSleep: Boolean = false
    private val externalDockLaunchNonce = mutableIntStateOf(0)
    private val externalDockLaunchReason = mutableStateOf("")

    private fun applyLockScreenWake(enabled: Boolean) {
        setShowWhenLocked(enabled)
        setTurnScreenOn(enabled)
        @Suppress("DEPRECATION")
        val legacyFlags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        if (enabled) {
            window.addFlags(legacyFlags)
        } else {
            window.clearFlags(legacyFlags)
        }
    }

    fun releaseLockScreenWake() {
        applyLockScreenWake(false)
    }

    private fun applySmoothWindowFade() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(
                    OVERRIDE_TRANSITION_OPEN,
                    android.R.anim.fade_in,
                    android.R.anim.fade_out,
                )
                overrideActivityTransition(
                    OVERRIDE_TRANSITION_CLOSE,
                    android.R.anim.fade_in,
                    android.R.anim.fade_out,
                )
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
        }
    }

    fun sleepAndDismissDock() {
        dismissedToSleep = true
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val lp = window.attributes
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
        applyLockScreenWake(false)
        applySmoothWindowFade()
        moveTaskToBack(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLockScreenWake(true)
        applySmoothWindowFade()
        val startInDock = intent?.getBooleanExtra(EXTRA_START_DOCK, false) == true
        if (startInDock) {
            externalDockLaunchReason.value = intent?.getStringExtra(EXTRA_START_REASON).orEmpty()
            externalDockLaunchNonce.intValue += 1
        }
        requestedOrientation = if (startInDock) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        window.setBackgroundDrawableResource(android.R.color.black)
        enableImmersiveMode()
        Thread { SolenneOnPhoneVideoDownloader.runStartupMaintenance(applicationContext) }.start()

        settingsStore = SettingsStore(applicationContext)
        client = SolenneClient(applicationContext)
        client.start()

        setContent {
            val scope = rememberCoroutineScope()
            val storedSettingsOrNull by settingsStore.flow.collectAsState(initial = null)
            val ui by client.state.collectAsState()

            // Seamless minimal obsidian launch splash covering the ~1.5s WebView + WebSocket warm-up
            var showLaunchSplash by remember { mutableStateOf(true) }
            val latestSettingsReady by rememberUpdatedState(storedSettingsOrNull != null)
            val latestUiConnected by rememberUpdatedState(ui.isConnected)
            LaunchedEffect(Unit) {
                val startMs = SystemClock.uptimeMillis()
                // Hold at least 1350ms so WebView first-paint & initial WebSocket state settle cleanly
                delay(1350L)
                while (SystemClock.uptimeMillis() - startMs < 1850L) {
                    if (latestSettingsReady && latestUiConnected) break
                    delay(40L)
                }
                showLaunchSplash = false
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF0E0E10),
                    primary = Color.White,
                    onPrimary = Color.Black,
                ),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF060607)) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val storedSettings = storedSettingsOrNull
                        if (storedSettings != null) {
                            var liveSettings by remember { mutableStateOf(storedSettings.copy(lyricsOffsetMs = 0)) }
                            var startupOffsetResetDone by remember { mutableStateOf(false) }
                            val settingsWriteMutex = remember { Mutex() }
                            var settingsWriteSeq by remember { mutableLongStateOf(0L) }
                            var settingsPersistedSeq by remember { mutableLongStateOf(0L) }
                            LaunchedEffect(Unit) {
                                if (storedSettings.lyricsOffsetMs != 0) {
                                    settingsWriteMutex.withLock {
                                        settingsStore.update { it.copy(lyricsOffsetMs = 0) }
                                    }
                                }
                                startupOffsetResetDone = true
                            }
                            LaunchedEffect(storedSettings, startupOffsetResetDone) {
                                if (startupOffsetResetDone && settingsPersistedSeq >= settingsWriteSeq) {
                                    liveSettings = storedSettings
                                }
                            }

                            // Live-apply Remote Phone Dock Settings pushed from Solenne PC
                            fun applyRemoteTo(base: SolenneSettings, r: RemotePhoneSettings): SolenneSettings = base.copy(
                                layoutMode = r.layoutMode,
                                coverStyle = r.coverStyle,
                                cinemaAnimMode = r.cinemaAnimMode,
                                mvAnimMode = r.mvAnimMode,
                                artSizeScale = r.artSizeScale,
                                artCornerDp = r.artCornerDp,
                                bgDimAlpha = r.bgDimAlpha,
                                standbyClockSizeSp = r.standbyClockSizeSp,
                                autoPosterDelaySec = r.autoPosterDelaySec,
                                animatedArtEnabled = r.animatedArtEnabled,
                                highResArtEnabled = r.highResArtEnabled,
                                useBlurredBg = r.useBlurredBg,
                                dynamicAccentEnabled = r.dynamicAccentEnabled,
                                audioVisualizerEnabled = r.audioVisualizerEnabled,
                                showSourceLabel = r.showSourceLabel,
                                showShuffleRepeat = r.showShuffleRepeat,
                                showRemainingTime = r.showRemainingTime,
                                liteVisualsEnabled = r.liteVisualsEnabled,
                                dockShowClock = r.dockShowClock,
                                standbyClockEnabled = r.standbyClockEnabled,
                                posterModeEnabled = r.posterModeEnabled,
                                pauseWhenMutedEnabled = r.pauseWhenMutedEnabled,
                                softVolumeFadeEnabled = r.softVolumeFadeEnabled,
                                lyricsSizeSp = r.lyricsSizeSp,
                                lyricsSpacingDp = r.lyricsSpacingDp,
                                lyricsOffsetMs = r.lyricsOffsetMs,
                                standardLyricsWeight = r.standardLyricsWeight,
                                lyricsAlignment = r.lyricsAlignment,
                                lyricsAnimMode = r.lyricsAnimMode,
                                lyricsRomanizedMode = r.lyricsRomanizedMode,
                                standardLyricsFont = r.standardLyricsFont,
                                lyricsFontMode = r.lyricsFontMode,
                                lyricsColorMode = r.lyricsColorMode,
                                lyricsWordSync = r.lyricsWordSync,
                                lyricsFocusSpotlight = r.lyricsFocusSpotlight,
                                lyricsBlurInactive = r.lyricsBlurInactive,
                                lyricsLineScale = r.lyricsLineScale,
                                lyricsBeatJumpEnabled = r.lyricsBeatJumpEnabled,
                                lyricsGapDots = r.lyricsGapDots,
                                lyricsTapToSeek = r.lyricsTapToSeek,
                                lyricsCanvasBgEnabled = r.lyricsCanvasBgEnabled,
                                lyricsHidePlayed = r.lyricsHidePlayed,
                                lyricsHideUnplayed = r.lyricsHideUnplayed,
                                dockBgDimPct = r.dockBgDimPct,
                                faceAutoCycleMin = r.faceAutoCycleMin,
                                nightClockDelaySec = r.nightClockDelaySec,
                                dockIdleTimeoutSec = r.dockIdleTimeoutSec,
                                clock24Hour = r.clock24Hour,
                                faceNowPlayingLineEnabled = r.faceNowPlayingLineEnabled,
                                dockModeEnabled = r.dockModeEnabled,
                                dockDimOnPcLock = r.dockDimOnPcLock,
                                nightClockModeEnabled = r.nightClockModeEnabled,
                                oledBurnInProtection = r.oledBurnInProtection,
                                autoSwitchToMusicOnPlay = r.autoSwitchToMusicOnPlay,
                                autoEnterMusicOnPlay = r.autoEnterMusicOnPlay,
                                homeThemeMode = r.homeThemeMode,
                                defaultDockScreen = r.defaultDockScreen,
                                keepScreenOnMode = r.keepScreenOnMode,
                                doubleTapSeekSec = r.doubleTapSeekSec,
                                autoStartOnPcConnect = r.autoStartOnPcConnect,
                                autoStartOnCharge = r.autoStartOnCharge,
                                hapticsEnabled = r.hapticsEnabled,
                                artworkGesturesEnabled = r.artworkGesturesEnabled,
                                edgeVolumeGestureEnabled = r.edgeVolumeGestureEnabled,
                                edgeBrightnessGestureEnabled = r.edgeBrightnessGestureEnabled,
                                doubleTapSeekEnabled = r.doubleTapSeekEnabled,
                                hwVolumeKeysEnabled = r.hwVolumeKeysEnabled,
                            )

                            LaunchedEffect(ui.remotePhoneSettings?.nonce) {
                                val r = ui.remotePhoneSettings ?: return@LaunchedEffect
                                val seq = ++settingsWriteSeq
                                val updated = applyRemoteTo(liveSettings, r)
                                liveSettings = updated
                                settingsWriteMutex.withLock {
                                    try {
                                        runCatching {
                                            settingsStore.update { cur -> applyRemoteTo(cur, r) }
                                        }
                                    } finally {
                                        if (seq > settingsPersistedSeq) settingsPersistedSeq = seq
                                    }
                                }
                            }

                            // When PC connects without prior PC-pushed settings, mirror Phone's current settings to PC
                            LaunchedEffect(ui.isConnected) {
                                if (ui.isConnected) {
                                    delay(550L)
                                    if (ui.isConnected && ui.remotePhoneSettings == null) {
                                        client.sendPhoneSettings(liveSettings)
                                    }
                                }
                            }

                            LaunchedEffect(
                                liveSettings.highResArtEnabled,
                                liveSettings.animatedArtEnabled,
                                liveSettings.hwVolumeKeysEnabled,
                                liveSettings.softVolumeFadeEnabled,
                                liveSettings.connectionMode,
                                liveSettings.onlineLyricsEnabled,
                                liveSettings.sponsorBlockEnabled,
                                liveSettings.mvLookupEnabled,
                            ) {
                                client.onlineLyricsEnabled = liveSettings.onlineLyricsEnabled
                                client.sponsorBlockEnabled = liveSettings.sponsorBlockEnabled
                                SolenneMusicVideoMatcher.sponsorEnabled = liveSettings.sponsorBlockEnabled
                                SolenneMusicVideoMatcher.lookupEnabled = liveSettings.mvLookupEnabled
                                client.highResEnabled = liveSettings.highResArtEnabled
                                client.animatedArtEnabled = liveSettings.animatedArtEnabled
                                client.softVolumeFadeEnabled = liveSettings.softVolumeFadeEnabled
                                client.setConnectionMode(liveSettings.connectionMode)
                                client.refreshAnimatedArtIfEnabled()
                                hwVolumeEnabled = liveSettings.hwVolumeKeysEnabled
                            }

                            val workspaceAlpha by animateFloatAsState(
                                targetValue = if (showLaunchSplash) 0f else 1f,
                                animationSpec = tween(durationMillis = 480, easing = AppleFluidEasing),
                                label = "startup_workspace_alpha",
                            )
                            val workspaceScale by animateFloatAsState(
                                targetValue = if (showLaunchSplash) 0.975f else 1f,
                                animationSpec = tween(durationMillis = 520, easing = AppleFluidEasing),
                                label = "startup_workspace_scale",
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = workspaceAlpha
                                        scaleX = workspaceScale
                                        scaleY = workspaceScale
                                    },
                            ) {
                                SolennePagedWorkspace(
                                    ui = ui,
                                    settings = liveSettings,
                                    client = client,
                                    externalDockLaunchNonce = externalDockLaunchNonce.intValue,
                                    externalDockLaunchReason = externalDockLaunchReason.value,
                                    initialBrightness = getInitialScreenBrightness(),
                                    onSetBrightness = { level -> setUserBrightness(level) },
                                    onSetIdleDimmed = { dimmed -> setScreenDimmed(dimmed) },
                                    onPreviewSettings = { next -> liveSettings = next },
                                    onCommitSettings = { next ->
                                        val seq = ++settingsWriteSeq
                                        liveSettings = next
                                        scope.launch {
                                            settingsWriteMutex.withLock {
                                                try {
                                                    runCatching {
                                                        settingsStore.update { next }
                                                    }
                                                } finally {
                                                    if (seq > settingsPersistedSeq) settingsPersistedSeq = seq
                                                }
                                            }
                                        }
                                        client.sendPhoneSettings(next)
                                    },
                                )
                            }
                        }

                        // Minimal Obsidian Launch Splash (fades in smoothly and dissolves cleanly once workspace is warm)
                        AnimatedVisibility(
                            visible = showLaunchSplash,
                            enter = fadeIn(tween(320, easing = AppleFluidEasing)),
                            exit = fadeOut(tween(520, easing = AppleFluidEasing)) +
                                scaleOut(targetScale = 1.035f, animationSpec = tween(520, easing = AppleFluidEasing)),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            SolenneLaunchSplash()
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) setImmersiveFullScreen(isImmersiveDesired)
    }

    @Volatile private var isImmersiveDesired: Boolean = false

    private fun enableImmersiveMode() {
        setImmersiveFullScreen(isImmersiveDesired)
    }

    fun setImmersiveFullScreen(enabled: Boolean) {
        isImmersiveDesired = enabled
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val lp = window.attributes
        lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        window.attributes = lp
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        if (enabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun getInitialScreenBrightness(): Float {
        val winB = window.attributes.screenBrightness
        if (winB > 0f) return winB.coerceIn(0.02f, 1.0f)
        val sysInt = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128)
        return (sysInt / 255f).coerceIn(0.05f, 1.0f)
    }

    private fun applyWindowBrightness() {
        val lp = window.attributes
        val target = if (isIdleDimmedState) {
            0.04f
        } else {
            userBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        if (lp.screenBrightness != target) {
            lp.screenBrightness = target
            window.attributes = lp
        }
    }

    private fun setScreenDimmed(dimmed: Boolean) {
        isIdleDimmedState = dimmed
        applyWindowBrightness()
    }

    private fun setUserBrightness(level: Float) {
        userBrightness = level.coerceIn(0.02f, 1.0f)
        isIdleDimmedState = false
        applyWindowBrightness()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (hwVolumeEnabled && client.state.value.isConnected) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    client.stepVolume(+4)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    client.stepVolume(-4)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_DOCK, false)) {
            dismissedToSleep = false
            SolenneAutoStartService.cancelWakeNotification(this)
            applyLockScreenWake(true)
            applySmoothWindowFade()
            externalDockLaunchReason.value = intent.getStringExtra(EXTRA_START_REASON).orEmpty()
            externalDockLaunchNonce.intValue += 1
        }
    }

    override fun onResume() {
        super.onResume()
        dismissedToSleep = false
        SolenneAutoStartService.cancelWakeNotification(this)
        SolenneAppLifecycle.isForeground = true
    }

    override fun onPause() {
        SolenneAppLifecycle.isForeground = false
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        client.setAppInForeground(true)
    }

    override fun onStop() {
        super.onStop()
        // Stops LAN scan, mDNS and the multicast lock while hidden.
        client.setAppInForeground(false)
        if (dismissedToSleep && !isFinishing) {
            // Finish dismissed activity so the next lock-screen Auto-Start creates a fresh Activity with showWhenLocked=true
            finish()
        }
    }

    override fun onDestroy() {
        SolenneAppLifecycle.isForeground = false
        SolenneAppLifecycle.isInDockMode = false
        super.onDestroy()
        client.stop()
    }
}

@Composable
fun PairingScreen(
    ui: SolenneUiState,
    onPair: (String, String) -> Unit,
    onRescan: () -> Unit,
    onProbeUsb: () -> Unit = onRescan,
    onPairUri: ((String) -> Unit)? = null,
    onConfirmSas: (() -> Unit)? = null,
    onRejectSas: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onPairingComplete: (() -> Unit)? = null,
    onGoHome: (() -> Unit)? = null,
    isFirstTimeWalkthrough: Boolean = false,
    homeThemeMode: String = "dark",
) {
    SolennePairScreen(
        ui = ui,
        onPair = onPair,
        onRescan = onRescan,
        onProbeUsb = onProbeUsb,
        onPairUri = onPairUri,
        onConfirmSas = onConfirmSas,
        onRejectSas = onRejectSas,
        onBack = onBack,
        onPairingComplete = onPairingComplete,
        onGoHome = onGoHome,
        isFirstTimeWalkthrough = isFirstTimeWalkthrough,
        homeThemeMode = homeThemeMode,
    )
}

@Composable
private fun SolennePcDisconnectedFrame(
    isConnected: Boolean,
    isConnecting: Boolean,
    isLightTheme: Boolean,
    onReconnect: () -> Unit,
    content: @Composable () -> Unit,
) {
    val contentAlpha by animateFloatAsState(
        targetValue = if (isConnected) 1f else 0.14f,
        animationSpec = tween(durationMillis = 360, easing = AppleFluidEasing),
        label = "pc_disc_content_alpha",
    )
    val contentScale by animateFloatAsState(
        targetValue = if (isConnected) 1f else 0.985f,
        animationSpec = tween(durationMillis = 360, easing = AppleFluidEasing),
        label = "pc_disc_content_scale",
    )
    val veilColor = if (isLightTheme) Color(0xFFFAF6EE).copy(alpha = 0.62f) else Color.Black.copy(alpha = 0.56f)
    val primaryInk = if (isLightTheme) Color(0xFF231F1B) else Color(0xFFFAF9F5)
    val secondaryInk = if (isLightTheme) Color(0xFF665F56) else Color(0xFF9A9A96)
    val outlineColor = if (isLightTheme) Color(0xFFCBBFA9) else Color(0x38FFFFFF)

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = contentAlpha
                    scaleX = contentScale
                    scaleY = contentScale
                },
        ) {
            content()
        }

        AnimatedVisibility(
            visible = !isConnected,
            enter = fadeIn(tween(300, easing = AppleFluidEasing)),
            exit = fadeOut(tween(220, easing = AppleFluidEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(veilColor)
                    .pointerInput(Unit) {
                        // Consume taps so underlying controls stay disabled while horizontal pager swipes still work
                        detectTapGestures { }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    SolenneMonitorIcon(
                        color = secondaryInk,
                        strokeWidthViewBox = 2f,
                        modifier = Modifier.size(width = 44.dp, height = 34.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isConnecting) "Reconnecting" else "PC not connected",
                        color = primaryInk,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.2).sp,
                    )
                    Text(
                        text = if (isConnecting) "Searching for your Windows PC" else "Waiting for connection on local Wi-Fi",
                        color = secondaryInk,
                        fontSize = 12.5.sp,
                    )
                    if (!isConnecting) {
                        Spacer(Modifier.height(6.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, outlineColor, RoundedCornerShape(10.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { onReconnect() }
                                .padding(horizontal = 18.dp),
                        ) {
                            Text(
                                text = "Reconnect",
                                color = primaryInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SolenneLaunchSplash() {
    val enterAnim = remember { Animatable(0f) }
    val pulseTransition = rememberInfiniteTransition(label = "splash_pulse")
    val barAlpha by pulseTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "splash_bar_alpha",
    )
    LaunchedEffect(Unit) {
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 440, easing = AppleFluidEasing),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                alpha = enterAnim.value
                val s = 0.96f + (0.04f * enterAnim.value)
                scaleX = s
                scaleY = s
            },
        ) {
            // Crisp 4-quadrant Solenne brand mark matching the system splash & app icon
            Image(
                painter = painterResource(id = R.drawable.ic_solenne_mark),
                contentDescription = "Solenne",
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "SOLENNE",
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 7.sp,
            )
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(1.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = barAlpha)),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SolennePagedWorkspace(
    ui: SolenneUiState,
    settings: SolenneSettings,
    client: SolenneClient,
    externalDockLaunchNonce: Int = 0,
    externalDockLaunchReason: String = "",
    initialBrightness: Float,
    onSetBrightness: (Float) -> Unit,
    onSetIdleDimmed: (Boolean) -> Unit,
    onPreviewSettings: (SolenneSettings) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val enabledPages = remember(settings.enabledPages) { SolennePage.parseEnabled(settings.enabledPages) }
    val appContext = LocalContext.current
    var isCharging by remember {
        val sticky = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        mutableStateOf(plugged != 0)
    }
    var batteryPct by remember {
        val sticky = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        mutableIntStateOf(if (lvl >= 0 && scale > 0) ((lvl * 100f) / scale).toInt().coerceIn(0, 100) else 100)
    }
    DisposableEffect(appContext) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context?, intent: Intent?) {
                val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                isCharging = plugged != 0
                val lvl = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                if (lvl >= 0 && scale > 0) {
                    batteryPct = ((lvl * 100f) / scale).toInt().coerceIn(0, 100)
                }
            }
        }
        appContext.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose {
            try { appContext.unregisterReceiver(receiver) } catch (_: Throwable) {}
        }
    }

    var showPairingModal by remember {
        mutableStateOf(!settings.onboardingCompleted && !ui.isPaired)
    }
    // Existing paired users upgrading to v131 silently complete onboarding so auto-dock keeps working
    LaunchedEffect(ui.isPaired, settings.onboardingCompleted, showPairingModal) {
        if (ui.isPaired && !settings.onboardingCompleted && !showPairingModal) {
            onCommitSettings(settings.copy(onboardingCompleted = true))
        }
    }
    var inDockMode by remember {
        mutableStateOf(
            settings.onboardingCompleted && !showPairingModal && (
                externalDockLaunchNonce > 0 ||
                    (ui.isConnected && settings.autoStartOnPcConnect && !ui.isManuallyDisconnected) ||
                    (isCharging && settings.autoStartOnCharge)
                )
        )
    }
    LaunchedEffect(inDockMode) {
        SolenneAppLifecycle.isInDockMode = inDockMode
    }
    val lifecycleOwnerForAutoStart = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var autoStartResumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwnerForAutoStart) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                autoStartResumeTick++
            }
        }
        lifecycleOwnerForAutoStart.lifecycle.addObserver(obs)
        onDispose { lifecycleOwnerForAutoStart.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(
        settings.autoStartOnCharge,
        settings.autoStartOnPcConnect,
        settings.onboardingCompleted,
        showPairingModal,
        autoStartResumeTick,
    ) {
        SolenneAutoStartService.sync(
            appContext,
            settings.onboardingCompleted && !showPairingModal && (settings.autoStartOnCharge || settings.autoStartOnPcConnect),
        )
    }
    var userExitedDock by remember { mutableStateOf(false) }
    var launchedByPcAutoStart by remember { mutableStateOf(false) }
    var sawPcConnectedInDock by remember { mutableStateOf(false) }
    var prevCharging by remember { mutableStateOf(isCharging) }
    LaunchedEffect(externalDockLaunchNonce) {
        if (externalDockLaunchNonce > 0 && settings.onboardingCompleted && !showPairingModal) {
            userExitedDock = false
            launchedByPcAutoStart = (externalDockLaunchReason == "pc_connect")
            sawPcConnectedInDock = ui.isConnected
            inDockMode = true
            if (!ui.isConnected) {
                client.reconnectNow()
            }
        }
    }
    var showQuickSettings by remember { mutableStateOf(false) }
    val showSettings = !inDockMode || showQuickSettings

    // Auto-Start on PC Connect: reserved for regular daily use after first-time onboarding completes
    LaunchedEffect(
        ui.isConnected,
        ui.isManuallyDisconnected,
        settings.autoStartOnPcConnect,
        settings.onboardingCompleted,
        showPairingModal,
    ) {
        if (!ui.isConnected) {
            userExitedDock = false
        } else {
            if (inDockMode) sawPcConnectedInDock = true
            if (
                settings.onboardingCompleted &&
                !showPairingModal &&
                settings.autoStartOnPcConnect &&
                !userExitedDock &&
                !ui.isManuallyDisconnected &&
                !inDockMode
            ) {
                launchedByPcAutoStart = true
                sawPcConnectedInDock = true
                inDockMode = true
            }
        }
    }
    // Auto-Start on Charge: reserved for regular daily use after first-time onboarding completes
    LaunchedEffect(isCharging, settings.autoStartOnCharge, settings.onboardingCompleted, showPairingModal) {
        if (!isCharging) {
            userExitedDock = false
        } else if (!prevCharging && settings.onboardingCompleted && !showPairingModal && settings.autoStartOnCharge) {
            userExitedDock = false
            launchedByPcAutoStart = false
            inDockMode = true
        }
        prevCharging = isCharging
    }
    var musicChromeVisible by remember { mutableStateOf(true) }
    var isFacesEditing by remember { mutableStateOf(false) }
    val pagerScope = rememberCoroutineScope()

    val resolveDefaultDockPageIdx: () -> Int = {
        val playingNow = ui.isConnected && ui.playback.state.equals("playing", ignoreCase = true)
        val musicIdx = enabledPages.indexOf(SolennePage.MUSIC)
        if (settings.autoSwitchToMusicOnPlay && playingNow && musicIdx >= 0) {
            musicIdx
        } else {
            val targetId = if (settings.defaultDockScreen == "last") settings.lastDockPageId else settings.defaultDockScreen
            val idx = enabledPages.indexOfFirst { it.id == targetId }
            if (idx >= 0) idx else 0
        }
    }
    val pagerState = rememberPagerState(
        initialPage = resolveDefaultDockPageIdx(),
        pageCount = { enabledPages.size },
    )
    var prevInDockMode by remember { mutableStateOf(inDockMode) }
    var explicitDockTargetPending by remember { mutableStateOf(false) }
    var startupMusicHandled by remember { mutableStateOf(false) }
    var dockSessionStartMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(inDockMode) {
        if (inDockMode && !prevInDockMode) {
            dockSessionStartMs = System.currentTimeMillis()
            startupMusicHandled = explicitDockTargetPending
            if (!explicitDockTargetPending) {
                val targetIdx = resolveDefaultDockPageIdx()
                if (targetIdx in enabledPages.indices && pagerState.currentPage != targetIdx) {
                    pagerState.scrollToPage(targetIdx)
                }
            }
            explicitDockTargetPending = false
        }
        prevInDockMode = inDockMode
    }

    LaunchedEffect(enabledPages.size) {
        if (pagerState.currentPage >= enabledPages.size) {
            pagerState.scrollToPage((enabledPages.size - 1).coerceAtLeast(0))
        }
    }

    // Silky GPU-composited fade-out -> instant swap -> fade-in transition for automated & tap page switches
    val transitionVeil = remember { Animatable(0f) }
    var pendingFadeTarget by remember { mutableStateOf<Int?>(null) }
    var transitionBannerLabel by remember { mutableStateOf<String?>(null) }
    var fadeRequestSeq by remember { mutableIntStateOf(0) }
    val requestSmoothFadeToPageWithBanner: (Int, String?) -> Unit = { targetIdx, banner ->
        if (targetIdx in enabledPages.indices && targetIdx != pagerState.currentPage) {
            transitionBannerLabel = banner
            pendingFadeTarget = targetIdx
            fadeRequestSeq += 1
        }
    }
    val requestSmoothFadeToPage: (Int) -> Unit = { targetIdx ->
        requestSmoothFadeToPageWithBanner(targetIdx, null)
    }
    LaunchedEffect(fadeRequestSeq) {
        val target = pendingFadeTarget ?: return@LaunchedEffect
        val hasBanner = !transitionBannerLabel.isNullOrBlank()
        try {
            if (target in enabledPages.indices && pagerState.currentPage != target) {
                transitionVeil.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = if (hasBanner) 240 else 320,
                        easing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f),
                    ),
                )
                pagerState.scrollToPage(target)
                delay(if (hasBanner) 460L else 40L)
            }
            transitionVeil.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = if (hasBanner) 300 else 440,
                    easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f),
                ),
            )
        } finally {
            pendingFadeTarget = null
            transitionBannerLabel = null
        }
    }
    LaunchedEffect(pendingFadeTarget) {
        if (pendingFadeTarget == null && transitionVeil.value > 0.001f) {
            transitionVeil.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        }
    }
    // Silky fade-in from obsidian whenever entering Dock Mode or waking via Auto-Start
    LaunchedEffect(inDockMode, externalDockLaunchNonce) {
        if (inDockMode) {
            transitionVeil.snapTo(1f)
            transitionVeil.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 540, easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)),
            )
        }
    }
    // Explicit PC Shutdown / App Quit signal: immediately fade to black and dismiss Dock to sleep
    // (works for both PC-auto-started and manually opened Dock Mode, with zero false triggers on Wi-Fi blips).
    var lastHandledPcShutdownSeq by remember { mutableIntStateOf(ui.pcShutdownSeq) }
    LaunchedEffect(ui.pcShutdownSeq, inDockMode) {
        if (ui.pcShutdownSeq > lastHandledPcShutdownSeq) {
            lastHandledPcShutdownSeq = ui.pcShutdownSeq
            SolenneFocusRuntimeState.stopAndResetOnShutdown()
            if (inDockMode) {
                delay(450L)
                if (inDockMode) {
                    transitionVeil.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 480, easing = AppleFluidEasing),
                    )
                    showQuickSettings = false
                    launchedByPcAutoStart = false
                    sawPcConnectedInDock = false
                    inDockMode = false
                    SolenneAppLifecycle.pendingPcReconnectWake = true
                    (appContext as? MainActivity)?.sleepAndDismissDock()
                    transitionVeil.snapTo(0f)
                }
            }
        }
    }

    // Unplugged battery safety cutoff: when unplugged and <= 20%, close Dock & lock screen (never triggers while charging)
    LaunchedEffect(inDockMode, isCharging, batteryPct) {
        if (inDockMode && !isCharging && batteryPct in 1..20) {
            transitionVeil.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = AppleFluidEasing),
            )
            showQuickSettings = false
            launchedByPcAutoStart = false
            sawPcConnectedInDock = false
            inDockMode = false
            SolenneAppLifecycle.pendingPcReconnectWake = true
            (appContext as? MainActivity)?.sleepAndDismissDock()
            transitionVeil.snapTo(0f)
        }
    }

    // Accidental-disconnect fallback: if PC disconnects WITHOUT sending pc_shutdown (e.g. Wi-Fi drop or power cut),
    // show tappable "Reconnecting to PC..." pill and retry for 2 minutes before closing & locking
    // — ONLY if we were actually connected in this session (manual open while PC off stays open).
    LaunchedEffect(inDockMode, ui.isConnected, ui.certMismatch, sawPcConnectedInDock) {
        if (inDockMode && sawPcConnectedInDock && !ui.isConnected && !ui.certMismatch) {
            delay(120_000L)
            if (!ui.isConnected && !ui.certMismatch && inDockMode && sawPcConnectedInDock) {
                transitionVeil.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 480, easing = AppleFluidEasing),
                )
                showQuickSettings = false
                launchedByPcAutoStart = false
                sawPcConnectedInDock = false
                inDockMode = false
                SolenneAppLifecycle.pendingPcReconnectWake = true
                (appContext as? MainActivity)?.sleepAndDismissDock()
                transitionVeil.snapTo(0f)
            }
        }
    }

    // PC Lock vs PC Idle state (strictly PC-driven; never interrupts Deck, Stats, Numpad, Focus, or playing Music)
    val isMusicPlaying = ui.isConnected && ui.playback.state.equals("playing", ignoreCase = true)
    val activePageForStandby = enabledPages.getOrElse(pagerState.currentPage) { enabledPages.first() }
    val isClockOrStoppedMusic = activePageForStandby == SolennePage.CLOCK ||
        (activePageForStandby == SolennePage.MUSIC && !isMusicPlaying)

    // Win+L: stay on current screen (Clock/Deck/Stats/Numpad/Music) and dim brightness until unlock
    val pcLockDimmed = settings.dockModeEnabled &&
        settings.dockDimOnPcLock &&
        ui.isConnected &&
        ui.pcLocked

    // PC Idle: applies ONLY on Clock (dim in place) or Stopped Music (switch to Clock + dim); wakes on PC activity
    val standbyTriggered = settings.dockModeEnabled &&
        settings.dockIdleTimeoutSec > 0 &&
        ui.isConnected &&
        !ui.pcLocked &&
        !isMusicPlaying &&
        isClockOrStoppedMusic &&
        ui.pcIdleSec >= settings.dockIdleTimeoutSec

    LaunchedEffect(inDockMode, showQuickSettings, pcLockDimmed, standbyTriggered) {
        onSetIdleDimmed(inDockMode && !showQuickSettings && (pcLockDimmed || standbyTriggered))
    }

    var pageBeforeStandby by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(standbyTriggered, enabledPages) {
        val clockIdx = enabledPages.indexOf(SolennePage.CLOCK)
        if (standbyTriggered) {
            if (clockIdx >= 0 && pagerState.currentPage != clockIdx && activePageForStandby == SolennePage.MUSIC) {
                if (pageBeforeStandby == null) {
                    pageBeforeStandby = pagerState.currentPage
                }
                requestSmoothFadeToPage(clockIdx)
            }
        } else {
            val prev = pageBeforeStandby
            if (prev != null) {
                pageBeforeStandby = null
                if (prev in enabledPages.indices && pagerState.currentPage == clockIdx) {
                    requestSmoothFadeToPage(prev)
                }
            }
        }
    }

    // Remember last active Dock screen for "Last Used" default screen mode
    val latestSettingsForPage by rememberUpdatedState(settings)
    LaunchedEffect(pagerState.settledPage, inDockMode, standbyTriggered, pendingFadeTarget, enabledPages) {
        if (inDockMode && !standbyTriggered && pendingFadeTarget == null) {
            val settled = enabledPages.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
            if (settled.id != latestSettingsForPage.lastDockPageId) {
                onCommitSettings(latestSettingsForPage.copy(lastDockPageId = settled.id))
            }
        }
    }

    // AMOLED burn-in protection: subtle +-3dp micro-orbit every 3 min in Dock Mode
    var dockBurnInStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(inDockMode, settings.oledBurnInProtection, showQuickSettings, isFacesEditing) {
        if (!inDockMode || !settings.oledBurnInProtection || showQuickSettings || isFacesEditing) {
            dockBurnInStep = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(180_000L)
            dockBurnInStep = (dockBurnInStep + 1) % 8
        }
    }
    val burnInOrbit = remember {
        listOf(0f to 0f, 3f to 0f, 3f to 3f, 0f to 3f, -3f to 3f, -3f to 0f, -3f to -3f, 0f to -3f)
    }
    val targetBurnInDp = if (inDockMode && settings.oledBurnInProtection) burnInOrbit[dockBurnInStep % burnInOrbit.size] else (0f to 0f)
    val burnInShiftX by animateFloatAsState(
        targetValue = targetBurnInDp.first,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "oledShiftX",
    )
    val burnInShiftY by animateFloatAsState(
        targetValue = targetBurnInDp.second,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "oledShiftY",
    )

    // Open Music on Startup (toggleable): only opens Music during initial Dock launch when audio
    // is already playing (within the first 4s warm-up before any manual swipe). Never interrupts later!
    var musicAutoSwitchedToClock by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.isScrollInProgress, inDockMode) {
        if (inDockMode && pagerState.isScrollInProgress) {
            startupMusicHandled = true
        }
    }
    LaunchedEffect(
        inDockMode,
        isMusicPlaying,
        startupMusicHandled,
        settings.autoSwitchToMusicOnPlay,
        enabledPages,
        showSettings,
        isFacesEditing,
    ) {
        if (!inDockMode || startupMusicHandled || !settings.autoSwitchToMusicOnPlay || showSettings || isFacesEditing) {
            return@LaunchedEffect
        }
        if ((System.currentTimeMillis() - dockSessionStartMs) > 4_000L) {
            startupMusicHandled = true
            return@LaunchedEffect
        }
        if (!isMusicPlaying) return@LaunchedEffect
        startupMusicHandled = true
        val musicIdx = enabledPages.indexOf(SolennePage.MUSIC)
        if (musicIdx >= 0 && pagerState.currentPage != musicIdx) {
            requestSmoothFadeToPage(musicIdx)
        }
    }
    LaunchedEffect(pagerState.settledPage, enabledPages, pendingFadeTarget) {
        if (pendingFadeTarget == null && musicAutoSwitchedToClock && enabledPages.getOrNull(pagerState.settledPage) != SolennePage.CLOCK) {
            musicAutoSwitchedToClock = false
        }
    }

    // Auto-Enter Music Mode from Clock Faces when playback starts (1.2s debounce + manual swipe-back respect)
    var userDismissedAutoMusicForSession by remember { mutableStateOf(false) }
    var prevSettledPageForAutoMusic by remember { mutableStateOf<SolennePage?>(null) }
    LaunchedEffect(pagerState.settledPage, enabledPages, pendingFadeTarget, inDockMode) {
        if (!inDockMode) {
            prevSettledPageForAutoMusic = null
            userDismissedAutoMusicForSession = false
            return@LaunchedEffect
        }
        val settled = enabledPages.getOrNull(pagerState.settledPage)
        val prev = prevSettledPageForAutoMusic
        if (settled == SolennePage.MUSIC) {
            userDismissedAutoMusicForSession = false
        } else if (
            prev == SolennePage.MUSIC &&
            settled == SolennePage.CLOCK &&
            isMusicPlaying &&
            !musicAutoSwitchedToClock &&
            pendingFadeTarget == null
        ) {
            // User manually swiped from Music back to Clock while audio is playing — respect their choice
            userDismissedAutoMusicForSession = true
        }
        prevSettledPageForAutoMusic = settled
    }
    LaunchedEffect(isMusicPlaying) {
        if (!isMusicPlaying && userDismissedAutoMusicForSession) {
            // Reset once playback genuinely pauses/stops (2s grace avoids track-change blips)
            delay(2_000L)
            if (!isMusicPlaying) {
                userDismissedAutoMusicForSession = false
            }
        }
    }
    LaunchedEffect(
        inDockMode,
        isMusicPlaying,
        settings.autoEnterMusicOnPlay,
        pagerState.settledPage,
        enabledPages,
        showSettings,
        isFacesEditing,
        standbyTriggered,
        userDismissedAutoMusicForSession,
        pendingFadeTarget,
    ) {
        if (
            !inDockMode ||
            !isMusicPlaying ||
            !settings.autoEnterMusicOnPlay ||
            showSettings ||
            isFacesEditing ||
            standbyTriggered ||
            userDismissedAutoMusicForSession ||
            pendingFadeTarget != null
        ) {
            return@LaunchedEffect
        }
        val settled = enabledPages.getOrNull(pagerState.settledPage)
        if (settled != SolennePage.CLOCK) return@LaunchedEffect
        val musicIdx = enabledPages.indexOf(SolennePage.MUSIC)
        if (musicIdx < 0 || pagerState.currentPage == musicIdx) return@LaunchedEffect
        // 1.2s debounce so brief Shorts/notification sounds never hijack Clock Faces
        delay(1_200L)
        val stillOnClock = enabledPages.getOrNull(pagerState.settledPage) == SolennePage.CLOCK
        if (
            inDockMode &&
            isMusicPlaying &&
            settings.autoEnterMusicOnPlay &&
            stillOnClock &&
            !showSettings &&
            !isFacesEditing &&
            !standbyTriggered &&
            !userDismissedAutoMusicForSession &&
            pendingFadeTarget == null
        ) {
            startupMusicHandled = true
            musicAutoSwitchedToClock = false
            requestSmoothFadeToPageWithBanner(musicIdx, "ENTERING MUSIC MODE")
        }
    }

    // Smooth fade-out if PC abruptly disconnects during Music playback (900ms grace for Wi-Fi blips,
    // then silky obsidian veil fade-out to Clock Faces so it never abruptly cuts/freezes mid-song).
    var hadConnectedMusic by remember { mutableStateOf(false) }
    LaunchedEffect(inDockMode, ui.isConnected, pagerState.settledPage, enabledPages, showSettings, isFacesEditing) {
        val onMusicPage = inDockMode && enabledPages.getOrNull(pagerState.settledPage) == SolennePage.MUSIC
        if (onMusicPage && ui.isConnected) {
            hadConnectedMusic = true
            return@LaunchedEffect
        }
        if (!onMusicPage) {
            hadConnectedMusic = false
            return@LaunchedEffect
        }
        if (hadConnectedMusic && !ui.isConnected && !showSettings && !isFacesEditing) {
            delay(900L)
            if (!ui.isConnected && inDockMode && enabledPages.getOrNull(pagerState.settledPage) == SolennePage.MUSIC) {
                hadConnectedMusic = false
                val clockIdx = enabledPages.indexOf(SolennePage.CLOCK)
                if (clockIdx >= 0 && pagerState.currentPage != clockIdx) {
                    musicAutoSwitchedToClock = true
                    requestSmoothFadeToPage(clockIdx)
                }
            }
        }
    }

    val currentPage = enabledPages.getOrElse(pagerState.currentPage) { enabledPages.first() }
    val showBottomIndicator = enabledPages.size > 1 && (currentPage != SolennePage.MUSIC || musicChromeVisible)

    // Unified auto-hide HUD for Dock Mode (back-to-home arrow + minimal settings gear)
    // Auto-hides after 3.8s so it never overlaps screen components; reappears only on an
    // unconsumed tap on empty/non-interactive space (or when Music chrome wakes up).
    var dockHudVisible by remember { mutableStateOf(true) }
    var dockHudTouchNonce by remember { mutableIntStateOf(0) }
    var dockBrightness by remember { mutableFloatStateOf(initialBrightness.coerceIn(0.02f, 1.0f)) }
    LaunchedEffect(inDockMode) {
        if (inDockMode) {
            dockHudVisible = true
            dockHudTouchNonce += 1
        }
    }
    LaunchedEffect(musicChromeVisible) {
        if (inDockMode && currentPage == SolennePage.MUSIC && musicChromeVisible) {
            dockHudVisible = true
            dockHudTouchNonce += 1
        }
    }
    LaunchedEffect(dockHudVisible, dockHudTouchNonce, inDockMode, showQuickSettings) {
        if (inDockMode && dockHudVisible && !showQuickSettings) {
            delay(3800L)
            dockHudVisible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060607))
            .pointerInput(inDockMode, showQuickSettings, isFacesEditing) {
                awaitPointerEventScope {
                    var downPos: Offset? = null
                    var downTime = 0L
                    var downId: androidx.compose.ui.input.pointer.PointerId? = null
                    var movedTooMuch = false
                    var consumedDuringGesture = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (!inDockMode || showQuickSettings || isFacesEditing) {
                            downPos = null
                            downId = null
                            continue
                        }
                        val changes = event.changes
                        if (changes.size > 1) {
                            downPos = null
                            downId = null
                            continue
                        }
                        val change = changes.firstOrNull() ?: continue
                        if (change.pressed && !change.previousPressed) {
                            downPos = change.position
                            downTime = change.uptimeMillis
                            downId = change.id
                            movedTooMuch = false
                            consumedDuringGesture = change.isConsumed
                        } else if (downId == change.id && change.pressed) {
                            if (change.isConsumed) consumedDuringGesture = true
                            val start = downPos
                            if (start != null && (change.position - start).getDistance() > viewConfiguration.touchSlop) {
                                movedTooMuch = true
                            }
                        } else if (downId == change.id && !change.pressed && change.previousPressed) {
                            val start = downPos
                            val elapsed = change.uptimeMillis - downTime
                            val wasConsumed = consumedDuringGesture || change.isConsumed
                            val isCleanEmptyTap = start != null &&
                                !movedTooMuch &&
                                !wasConsumed &&
                                elapsed in 0L..420L &&
                                (change.position - start).getDistance() <= viewConfiguration.touchSlop
                            if (isCleanEmptyTap) {
                                if (dockHudVisible) {
                                    dockHudVisible = false
                                } else {
                                    dockHudVisible = true
                                    dockHudTouchNonce += 1
                                }
                            }
                            downPos = null
                            downId = null
                        }
                    }
                }
            },
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isFacesEditing && pendingFadeTarget == null,
            beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapPositionalThreshold = 0.24f,
            ),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f - (0.014f * transitionVeil.value)
                    scaleX = s
                    scaleY = s
                    translationX = burnInShiftX.dp.toPx()
                    translationY = burnInShiftY.dp.toPx()
                },
        ) { pageIdx ->
            Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
            when (enabledPages[pageIdx]) {
                SolennePage.MUSIC -> MusicScreen(
                    ui = ui,
                    settings = settings,
                    isActivePage = (enabledPages.getOrNull(pagerState.settledPage) == SolennePage.MUSIC),
                    onPlayPause = { client.playPause() },
                    onNext = { client.nextTrack() },
                    onPrev = { client.prevTrack() },
                    onToggleShuffle = { client.toggleShuffle() },
                    onCycleRepeat = { client.cycleRepeat() },
                    onSeek = { client.seekTo(it) },
                    onVolume = { client.setVolume(it) },
                    onToggleMute = { client.toggleMute() },
                    showSettings = showSettings,
                    onOpenSettings = { showQuickSettings = true },
                    onChromeVisibilityChanged = { musicChromeVisible = it },
                    onSwitchToClockFace = {
                        val clockIdx = enabledPages.indexOf(SolennePage.CLOCK)
                        if (clockIdx >= 0 && pagerState.currentPage != clockIdx && !showSettings) {
                            musicAutoSwitchedToClock = true
                            requestSmoothFadeToPage(clockIdx)
                        }
                    },
                    dockHudVisible = dockHudVisible,
                    onWakeDockHud = {
                        dockHudVisible = true
                        dockHudTouchNonce += 1
                    },
                    initialBrightness = dockBrightness,
                    onSetBrightness = { lvl ->
                        dockBrightness = lvl.coerceIn(0.02f, 1.0f)
                        onSetBrightness(dockBrightness)
                    },
                    onSetIdleDimmed = onSetIdleDimmed,
                    onCommitSettings = onCommitSettings,
                )
                SolennePage.CLOCK -> SolenneFacesPage(
                    isLandscape = isLandscape,
                    isActivePage = (enabledPages.getOrNull(pagerState.settledPage) == SolennePage.CLOCK),
                    isNearViewport = (
                        enabledPages.getOrNull(pagerState.currentPage) == SolennePage.CLOCK ||
                        enabledPages.getOrNull(pagerState.targetPage) == SolennePage.CLOCK ||
                        enabledPages.getOrNull(pagerState.settledPage) == SolennePage.CLOCK
                    ),
                    ui = ui,
                    settings = settings,
                    onPreviewSettings = onPreviewSettings,
                    onCommitSettings = onCommitSettings,
                    onPlayPause = { client.playPause() },
                    onSetNightDimmed = onSetIdleDimmed,
                    onOpenSettings = { showQuickSettings = true },
                    onOpenMusic = {
                        val musicIdx = enabledPages.indexOf(SolennePage.MUSIC)
                        if (musicIdx >= 0 && pagerState.currentPage != musicIdx) {
                            requestSmoothFadeToPage(musicIdx)
                        }
                    },
                    onEditModeChanged = { isFacesEditing = it },
                )
                SolennePage.DECK -> {
                    SolennePcDisconnectedFrame(
                        isConnected = ui.isConnected,
                        isConnecting = ui.isConnecting,
                        isLightTheme = false,
                        onReconnect = { client.reconnectNow() },
                    ) {
                        MonochromeDeckPage(
                            isLandscape = isLandscape,
                            ui = ui,
                            onTriggerDeck = { id, conf, newWin -> client.triggerDeckButton(id, conf, newWin) },
                            onSelectProfile = { prof -> client.setDeckProfile(prof) },
                            onSetVolume = { pct -> client.setVolume(pct) },
                            onToggleMute = { client.toggleMute() },
                            onToggleMicMute = { client.toggleMicMute() },
                            onSetAppVolume = { id, pct -> client.setAppVolume(id, pct) },
                            onToggleAppMute = { id -> client.toggleAppMute(id) },
                            onSetMonitorBrightness = { target, pct, mode -> client.setMonitorBrightness(target, pct, mode) },
                            onSwitchDisplayMode = { mode -> client.switchDisplayMode(mode) },
                            onSystemToggle = { cmd -> client.sendDeckSystemCommand(cmd) },
                            initialNote = settings.scratchpadNote,
                            onSaveNote = { note -> onCommitSettings(settings.copy(scratchpadNote = note)) },
                            onSendClipboardToPc = { txt -> client.setPcClipboard(txt) },
                            onFocusWindow = { client.focusWindow(it) },
                            onCloseWindow = { client.closeWindow(it) },
                            onToggleAutoContext = { en -> client.setAutoContextEnabled(en) },
                            onResumeAutoContext = { client.resumeAutoContext() },
                            homeThemeMode = settings.homeThemeMode,
                            onOpenSettings = { showQuickSettings = true },
                        )
                    }
                }
                SolennePage.STATS -> {
                    SolennePcDisconnectedFrame(
                        isConnected = ui.isConnected,
                        isConnecting = ui.isConnecting,
                        isLightTheme = false,
                        onReconnect = { client.reconnectNow() },
                    ) {
                        PcStatsPage(
                            isLandscape = isLandscape,
                            ui = ui,
                            // The pager keeps neighbour pages composed; only poll while Stats is on screen.
                            onRequestTopProcesses = { metric ->
                                if (enabledPages.getOrNull(pagerState.currentPage) == SolennePage.STATS) {
                                    client.requestTopProcesses(metric)
                                }
                            },
                            homeThemeMode = settings.homeThemeMode,
                            onOpenSettings = { showQuickSettings = true },
                        )
                    }
                }
                SolennePage.FOCUS -> FocusPomodoroPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onSelectStudyProfile = { client.setDeckProfile("Study") },
                    onPauseMusic = { if (ui.playback.state == "playing") client.playPause() },
                    homeThemeMode = settings.homeThemeMode,
                    onOpenSettings = { showQuickSettings = true },
                )
                SolennePage.NUMPAD -> {
                    SolennePcDisconnectedFrame(
                        isConnected = ui.isConnected,
                        isConnecting = ui.isConnecting,
                        isLightTheme = false,
                        onReconnect = { client.reconnectNow() },
                    ) {
                        QuickNumpadPage(
                            isLandscape = isLandscape,
                            ui = ui,
                            onSendKey = { client.sendNumpadKey(it) },
                            hapticsEnabled = settings.hapticsEnabled,
                            homeThemeMode = settings.homeThemeMode,
                            onOpenSettings = { showQuickSettings = true },
                        )
                    }
                }
            }
            }
        }

        // Visibility-gated PC telemetry: only sample CPU/GPU/RAM while Stats page is visible
        val isStatsPageVisible = inDockMode && ui.isConnected && enabledPages.getOrNull(pagerState.currentPage) == SolennePage.STATS
        // connectedHost key: a Wi-Fi -> USB upgrade swaps sockets and the new one must re-subscribe.
        LaunchedEffect(isStatsPageVisible, ui.connectedHost) {
            if (ui.isConnected) {
                client.sendStatsSubscribe(isStatsPageVisible)
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                client.sendStatsSubscribe(false)
            }
        }

        // Hoisted Focus/Timer/Stopwatch ticker so timers keep running across Dock page swipes
        val focusHaptics = LocalHapticFeedback.current
        LaunchedEffect(
            SolenneFocusRuntimeState.focusRunning,
            SolenneFocusRuntimeState.timerRunning,
            SolenneFocusRuntimeState.swRunning,
        ) {
            if (!SolenneFocusRuntimeState.focusRunning && !SolenneFocusRuntimeState.timerRunning && !SolenneFocusRuntimeState.swRunning) {
                return@LaunchedEffect
            }
            while (SolenneFocusRuntimeState.focusRunning || SolenneFocusRuntimeState.timerRunning || SolenneFocusRuntimeState.swRunning) {
                SolenneFocusRuntimeState.syncFromClock {
                    if (settings.hapticsEnabled) {
                        focusHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                delay(if (SolenneFocusRuntimeState.swRunning) 33L else 100L)
            }
        }

        // Unified minimal Dock Mode top-left back-to-home arrow (ALL Dock screens including Clock Faces, auto-hides after 3.8s)
        AnimatedVisibility(
            visible = inDockMode && dockHudVisible && !showQuickSettings && !isFacesEditing,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.90f),
            exit = fadeOut(tween(260)) + scaleOut(tween(260), targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .zIndex(25f)
                .padding(top = 12.dp, start = 12.dp),
        ) {
            val activeDockPage = enabledPages.getOrNull(pagerState.currentPage)
            val deckPaletteIsLight = (
                activeDockPage == SolennePage.DECK ||
                    activeDockPage == SolennePage.STATS ||
                    activeDockPage == SolennePage.FOCUS ||
                    activeDockPage == SolennePage.NUMPAD
                ) && !rememberHomePalette(settings.homeThemeMode).isDark
            SolenneDockMinimalBackIcon(
                darkInk = deckPaletteIsLight,
                onClick = {
                    userExitedDock = true
                    showQuickSettings = false
                    inDockMode = false
                },
            )
        }

        // Global left-edge vertical swipe for Volume across ALL Dock Mode screens
        if (inDockMode && !showQuickSettings && !isFacesEditing && settings.edgeVolumeGestureEnabled) {
            PosterLeftEdgeVolumeOverlay(
                currentVolume = ui.volume,
                isMuted = ui.isMuted,
                accentColor = Color(0xFFFAF9F5),
                onVolumeChange = { vol -> client.setVolume(vol) },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(vertical = 52.dp),
            )
        }

        // Global right-edge vertical swipe for Brightness across ALL Dock Mode screens
        if (inDockMode && !showQuickSettings && !isFacesEditing && settings.edgeBrightnessGestureEnabled) {
            PosterRightEdgeBrightnessOverlay(
                currentBrightness = dockBrightness,
                onBrightnessChange = { lvl ->
                    dockBrightness = lvl.coerceIn(0.02f, 1.0f)
                    onSetBrightness(dockBrightness)
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(vertical = 52.dp),
            )
        }

        // Unified minimal Dock Mode top-right settings gear (synced with Back arrow & Music Layout icon, auto-hides after 3.8s)
        AnimatedVisibility(
            visible = inDockMode && dockHudVisible && !showQuickSettings && !isFacesEditing,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.90f),
            exit = fadeOut(tween(260)) + scaleOut(tween(260), targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .zIndex(25f)
                .padding(top = 12.dp, end = 12.dp),
        ) {
            val activeDockPage = enabledPages.getOrNull(pagerState.currentPage)
            val deckPaletteIsLight = (
                activeDockPage == SolennePage.DECK ||
                    activeDockPage == SolennePage.STATS ||
                    activeDockPage == SolennePage.FOCUS ||
                    activeDockPage == SolennePage.NUMPAD
                ) && !rememberHomePalette(settings.homeThemeMode).isDark
            SolenneDockMinimalSettingsIcon(
                darkInk = deckPaletteIsLight,
                onClick = { showQuickSettings = true },
            )
        }

        // First-visit per-page contextual hint strip (shown once per Dock page, monochrome editorial style)
        val activeDockHintPage = enabledPages.getOrNull(pagerState.currentPage)
        val hintPrefs = remember(appContext) {
            appContext.getSharedPreferences("solenne_page_hints", android.content.Context.MODE_PRIVATE)
        }
        var activeHintKey by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(inDockMode, activeDockHintPage, showQuickSettings, isFacesEditing) {
            if (!inDockMode || showQuickSettings || isFacesEditing || activeDockHintPage == null) {
                activeHintKey = null
                return@LaunchedEffect
            }
            val key = "seen_${activeDockHintPage.id}"
            if (hintPrefs.getBoolean(key, false)) {
                activeHintKey = null
                return@LaunchedEffect
            }
            activeHintKey = null
            delay(650L)
            if (!hintPrefs.getBoolean(key, false)) {
                activeHintKey = activeDockHintPage.id
            }
        }
        val hintContent: Pair<String, String>? = when (activeHintKey) {
            SolennePage.MUSIC.id -> "Music Dock" to "Swipe up/down for layouts · Left/right edges adjust volume & brightness · Double-tap cover for Poster Mode"
            SolennePage.CLOCK.id -> "Clock Faces" to "Swipe up or down to switch faces · Tap anywhere for controls · Push custom faces anytime from PC"
            SolennePage.DECK.id -> "Macro Deck" to "Tap tiles to trigger PC actions · Drag sliders for live volume & brightness · Switch profiles above"
            SolennePage.STATS.id -> "PC Telemetry" to "Live CPU, GPU & RAM metrics · Tap any metric card to inspect top running processes"
            SolennePage.FOCUS.id -> "Focus Timer" to "Tap Start for a Pomodoro session · Switch Focus, Short Break, or Long Break anytime"
            SolennePage.NUMPAD.id -> "Wireless Numpad" to "Tap keys to type numbers directly on your connected Windows PC"
            else -> null
        }
        val hintIsLight = (
            activeDockHintPage == SolennePage.DECK ||
                activeDockHintPage == SolennePage.STATS ||
                activeDockHintPage == SolennePage.FOCUS ||
                activeDockHintPage == SolennePage.NUMPAD
            ) && !rememberHomePalette(settings.homeThemeMode).isDark

        AnimatedVisibility(
            visible = inDockMode && !showQuickSettings && !isFacesEditing && hintContent != null,
            enter = fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(24f)
                .padding(horizontal = 24.dp)
                .padding(bottom = 26.dp),
        ) {
            val (hintTitle, hintBody) = hintContent ?: ("" to "")
            val dismissHint: () -> Unit = {
                activeHintKey?.let { id ->
                    hintPrefs.edit().putBoolean("seen_$id", true).apply()
                }
                activeHintKey = null
            }
            val bgCol = if (hintIsLight) Color(0xF2FAF6EE) else Color(0xEB18181A)
            val borderCol = if (hintIsLight) Color(0x26231F1B) else Color(0x28FFFFFF)
            val titleCol = if (hintIsLight) Color(0xFF1F1D1A) else Color(0xFFF5F3EE)
            val bodyCol = if (hintIsLight) Color(0xB8231F1B) else Color(0xB3FFFFFF)
            val btnBg = if (hintIsLight) Color(0xFF231F1B) else Color(0xFFF5F3EE)
            val btnInk = if (hintIsLight) Color(0xFFFAF6EE) else Color(0xFF141416)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgCol)
                    .border(1.dp, borderCol, RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = dismissHint,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hintTitle,
                        color = titleCol,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = hintBody,
                        color = bodyCol,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(btnBg)
                        .clickable(onClick = dismissHint)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "Got it",
                        color = btnInk,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Ultra-minimal bottom-center screen indicator (active line + inactive dots; zero card chrome)
        AnimatedVisibility(
            visible = showBottomIndicator && !isFacesEditing && !showSettings,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                enabledPages.forEachIndexed { idx, _ ->
                    val isActive = idx == pagerState.currentPage
                    val dotWidth by animateDpAsState(
                        targetValue = if (isActive) 18.dp else 4.dp,
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        label = "deckDotW",
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (isActive) Color.White.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.28f),
                        animationSpec = tween(220),
                        label = "deckDotC",
                    )
                    Box(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                requestSmoothFadeToPage(idx)
                            }
                            .padding(horizontal = 3.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(dotWidth)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
                }
            }
        }

        // Tappable bottom-center reconnect / cert-mismatch pill in Dock Mode (only when paired; avoids duplicating center scrim)
        val curDockPage = enabledPages.getOrNull(pagerState.currentPage)
        val pageHasDisconnectedScrim = curDockPage == SolennePage.DECK || curDockPage == SolennePage.STATS || curDockPage == SolennePage.NUMPAD
        AnimatedVisibility(
            visible = inDockMode && ui.isPaired && !ui.isConnected && !showQuickSettings && (ui.certMismatch || !pageHasDisconnectedScrim),
            enter = fadeIn(tween(220, easing = AppleFluidEasing)),
            exit = fadeOut(tween(180, easing = AppleFluidEasing)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 30.dp)
                .zIndex(35f),
        ) {
            val isCertErr = ui.certMismatch
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isCertErr) Color(0xD93B1218) else Color(0xCC111216),
                    )
                    .border(
                        1.dp,
                        if (isCertErr) Color(0x88FF6B6B) else Color(0x33FFFFFF),
                        RoundedCornerShape(999.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (isCertErr) {
                            client.unpair()
                            inDockMode = false
                            showPairingModal = true
                        } else {
                            client.reconnectNow()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isCertErr) Color(0xFFFF6B6B) else Color(0xFFF5B942)),
                )
                Text(
                    text = if (isCertErr) "PC identity changed — tap to re-pair" else "Reconnecting to PC...",
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.1.sp,
                )
            }
        }

        // Top-level obsidian cross-fade veil (smoothly fades both Compose pages and WebView at 60fps)
        if (transitionVeil.value > 0.002f) {
            val activeBanner = transitionBannerLabel
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(40f)
                    .graphicsLayer { alpha = transitionVeil.value }
                    .background(Color(0xFF060607)),
            ) {
                if (!activeBanner.isNullOrBlank()) {
                    val loaderTransition = rememberInfiniteTransition(label = "enteringMusicLoader")
                    val loaderShift by loaderTransition.animateFloat(
                        initialValue = -0.35f,
                        targetValue = 1.05f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Restart,
                        ),
                        label = "enteringMusicBarShift",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = activeBanner,
                            color = Color.White.copy(alpha = 0.84f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 2.8.sp,
                        )
                        Canvas(
                            modifier = Modifier
                                .width(116.dp)
                                .height(1.5.dp),
                        ) {
                            val trackW = size.width
                            val trackH = size.height
                            val radius = CornerRadius(trackH / 2f, trackH / 2f)
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.16f),
                                topLeft = Offset.Zero,
                                size = Size(trackW, trackH),
                                cornerRadius = radius,
                            )
                            val segW = trackW * 0.38f
                            val rawStart = loaderShift * trackW
                            val clampedStart = rawStart.coerceIn(0f, trackW)
                            val clampedEnd = (rawStart + segW).coerceIn(0f, trackW)
                            val drawW = (clampedEnd - clampedStart).coerceAtLeast(0f)
                            if (drawW > 0.5f) {
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.88f),
                                    topLeft = Offset(clampedStart, 0f),
                                    size = Size(drawW, trackH),
                                    cornerRadius = radius,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Orientation follows Dock Mode (Landscape) vs Home Screen (Portrait); Quick Settings stays Landscape!
        val hostActivity = LocalContext.current as? android.app.Activity
        LaunchedEffect(inDockMode) {
            (hostActivity as? MainActivity)?.setImmersiveFullScreen(inDockMode)
            hostActivity?.requestedOrientation = if (inDockMode) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        LaunchedEffect(inDockMode, ui.isConnected, isCharging, settings.keepScreenOnMode, hostActivity) {
            val win = hostActivity?.window ?: return@LaunchedEffect
            val keepOn = when (settings.keepScreenOnMode) {
                "always" -> inDockMode && (ui.isConnected || isCharging)
                "charging" -> inDockMode && isCharging
                else -> false
            }
            if (keepOn) {
                win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                win.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                // Never drop over-lock-screen flags while Dock is showing: on charger / PC-boot wake
                // the PC socket is not connected yet, and releasing here hides Dock behind the keyguard.
                if (!inDockMode) {
                    (hostActivity as? MainActivity)?.releaseLockScreenWake()
                }
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                hostActivity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        BackHandler(enabled = showQuickSettings) { showQuickSettings = false }

        // PART 2: Compact Landscape Quick Settings Overlay inside Dock Mode (zero rotation!)
        AnimatedVisibility(
            visible = inDockMode && showQuickSettings,
            enter = fadeIn(tween(220, easing = AppleFluidEasing)) +
                scaleIn(initialScale = 0.94f, animationSpec = tween(240, easing = AppleFluidEasing)),
            exit = fadeOut(tween(170, easing = AppleFluidEasing)) +
                scaleOut(targetScale = 0.96f, animationSpec = tween(170, easing = AppleFluidEasing)),
        ) {
            DockQuickSettingsOverlay(
                ui = ui,
                settings = settings,
                onCommit = onCommitSettings,
                onExitDockMode = {
                    showQuickSettings = false
                    userExitedDock = true
                    launchedByPcAutoStart = false
                    inDockMode = false
                },
                onClose = { showQuickSettings = false },
            )
        }

        val reducedMotion = rememberReducedMotion()
        val completeOnboardingIfNeeded: () -> Unit = {
            if (!settings.onboardingCompleted) {
                onCommitSettings(settings.copy(onboardingCompleted = true))
            }
        }
        val enterDockAfterPairing: () -> Unit = {
            completeOnboardingIfNeeded()
            val idx = resolveDefaultDockPageIdx()
            if (idx in enabledPages.indices) {
                explicitDockTargetPending = true
                pagerScope.launch { pagerState.scrollToPage(idx) }
            }
            userExitedDock = false
            launchedByPcAutoStart = false
            showQuickSettings = false
            inDockMode = true
            showPairingModal = false
        }
        val goHomeAfterPairing: () -> Unit = {
            completeOnboardingIfNeeded()
            userExitedDock = true
            launchedByPcAutoStart = false
            showQuickSettings = false
            inDockMode = false
            showPairingModal = false
        }

        // PART 1: Dedicated Portrait Home Screen & Settings Hub
        AnimatedVisibility(
            visible = !inDockMode && !showPairingModal,
            enter = if (reducedMotion) {
                fadeIn(tween(140))
            } else {
                fadeIn(tween(260, easing = AppleFluidEasing)) +
                    scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = AppleFluidEasing))
            },
            exit = if (reducedMotion) {
                fadeOut(tween(120))
            } else {
                fadeOut(tween(220, easing = AppleFluidEasing)) +
                    scaleOut(targetScale = 1.05f, animationSpec = tween(220, easing = AppleFluidEasing))
            },
        ) {
            SolenneHomeScreen(
                ui = ui,
                settings = settings,
                currentTrack = ui.track,
                onImportLocalLyrics = { raw, name -> client.importLocalLyricsFile(raw, name) },
                onPreview = onPreviewSettings,
                onCommit = onCommitSettings,
                onEnterDockMode = { targetPage ->
                    if (targetPage != null) {
                        val idx = enabledPages.indexOf(targetPage)
                        if (idx >= 0) {
                            explicitDockTargetPending = true
                            pagerScope.launch { pagerState.scrollToPage(idx) }
                        }
                    } else {
                        val idx = resolveDefaultDockPageIdx()
                        if (idx in enabledPages.indices) {
                            explicitDockTargetPending = true
                            pagerScope.launch { pagerState.scrollToPage(idx) }
                        }
                    }
                    userExitedDock = false
                    launchedByPcAutoStart = false
                    showQuickSettings = false
                    inDockMode = true
                },
                onDisconnect = {
                    userExitedDock = true
                    client.disconnectManually()
                },
                onReconnect = { client.reconnectNow() },
                onUnpair = {
                    userExitedDock = true
                    inDockMode = false
                    client.unpair()
                },
                onOpenPairing = {
                    showPairingModal = true
                },
                onPair = { host, code -> client.pair(host, code) },
                onRescan = { client.rescanForPc() },
                onSelectFace = { id -> client.selectFace(id) },
                onDeleteFace = { id -> client.deleteFace(id) },
                onRestoreStarterFaces = { client.restoreStarterFaces() },
            )
        }

        // Pairing flow overlay triggered from "Pair your PC" pill or Settings -> Connection
        AnimatedVisibility(
            visible = showPairingModal,
            enter = if (reducedMotion) {
                fadeIn(tween(120))
            } else {
                fadeIn(tween(320, easing = AppleFluidEasing)) +
                    scaleIn(initialScale = 0.965f, animationSpec = tween(360, easing = AppleFluidEasing))
            },
            exit = if (reducedMotion) {
                fadeOut(tween(120))
            } else {
                fadeOut(tween(340, easing = AppleFluidEasing)) +
                    scaleOut(targetScale = 1.035f, animationSpec = tween(360, easing = AppleFluidEasing))
            },
        ) {
            PairingScreen(
                ui = ui,
                onPair = { host, code -> client.pair(host, code) },
                onRescan = { client.rescanForPc() },
                onProbeUsb = { client.probeUsbTunnelNow() },
                onPairUri = { rawUri -> client.pairWithUri(rawUri) },
                onConfirmSas = { client.confirmPairingSas() },
                onRejectSas = { client.rejectPairingSas() },
                onBack = {
                    completeOnboardingIfNeeded()
                    showPairingModal = false
                },
                onPairingComplete = enterDockAfterPairing,
                onGoHome = goHomeAfterPairing,
                isFirstTimeWalkthrough = !settings.onboardingCompleted,
                homeThemeMode = settings.homeThemeMode,
            )
        }
    }
}

@Composable
fun MusicScreen(
    ui: SolenneUiState,
    settings: SolenneSettings,
    isActivePage: Boolean = true,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    showSettings: Boolean,
    onOpenSettings: () -> Unit,
    onChromeVisibilityChanged: (Boolean) -> Unit,
    onSwitchToClockFace: () -> Unit = {},
    dockHudVisible: Boolean = true,
    onWakeDockHud: () -> Unit = {},
    initialBrightness: Float,
    onSetBrightness: (Float) -> Unit,
    onSetIdleDimmed: (Boolean) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
) {
    var isPosterMode by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var isIdleDimmed by remember { mutableStateOf(false) }
    var lastSlideDir by remember { mutableIntStateOf(1) }
    var autoPausedByMute by remember { mutableStateOf(false) }
    var currentBrightness by remember { mutableFloatStateOf(initialBrightness.coerceIn(0.02f, 1.0f)) }

    val musicCtx = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isPlaying = ui.isConnected && ui.playback.state == "playing"
    val durationMs = ui.track?.durationMs ?: 0L
    val animatedFile = if (settings.animatedArtEnabled && !settings.liteVisualsEnabled) ui.animatedArtFile else null

    // Resolve per-track lyrics sync offset + Lite Visuals overrides once for all layouts
    val trackOffsetVer = TrackLyricsOffsetStore.versionState.intValue
    val effectiveLyricsOffsetMs = remember(ui.track?.title, ui.track?.artist, settings.lyricsOffsetMs, trackOffsetVer) {
        TrackLyricsOffsetStore.resolveOffsetMs(musicCtx, ui.track, settings.lyricsOffsetMs)
    }
    val effectiveSettings = remember(settings, effectiveLyricsOffsetMs) {
        var out = if (effectiveLyricsOffsetMs != settings.lyricsOffsetMs) {
            settings.copy(lyricsOffsetMs = effectiveLyricsOffsetMs)
        } else settings
        if (out.liteVisualsEnabled && out.lyricsBlurInactive) {
            out = out.copy(lyricsBlurInactive = false)
        }
        out
    }

    // Zero-recomposition 60 FPS playback clock holder:
    // Stored as MutableLongState and read ONLY inside draw passes / 1Hz timestamp derivedStateOf
    // so MusicScreen, SplitLyricsLayout, AnimatedArtworkVideo & TransportRow recompose 0 times/sec!
    val livePosMsState = remember { mutableLongStateOf(ui.playback.positionMs) }
    // Optimistic seek pin & resume-anchor:
    // 1) Survives pause -> seek -> play cleanly (never expires while paused, and resets anchor on Play!)
    // 2) Guards against Windows SMTC emitting a transient positionMs=0L packet right when resuming from pause.
    var seekPinTargetMs by remember { mutableLongStateOf(-1L) }
    var seekPinAtElapsedMs by remember { mutableLongStateOf(0L) }
    var seekPinBasePlaybackElapsed by remember { mutableLongStateOf(-1L) }
    var lastTrackIdForPos by remember { mutableStateOf(ui.track?.id) }
    var lastValidPosMs by remember { mutableLongStateOf(ui.playback.positionMs.coerceAtLeast(0L)) }
    var prevPlaybackState by remember { mutableStateOf(ui.playback.state) }

    LaunchedEffect(ui.track?.id) {
        if (ui.track?.id != lastTrackIdForPos) {
            lastTrackIdForPos = ui.track?.id
            seekPinTargetMs = -1L
            lastValidPosMs = ui.playback.positionMs.coerceAtLeast(0L)
        }
    }

    LaunchedEffect(ui.playback.receivedAtElapsedMs, ui.playback.state, ui.playback.positionMs) {
        val now = SystemClock.elapsedRealtime()
        // When transitioning paused -> playing while a seek pin is active, anchor play start to NOW!
        if (prevPlaybackState != "playing" && ui.playback.state == "playing" && seekPinTargetMs >= 0L) {
            seekPinAtElapsedMs = now
        }
        prevPlaybackState = ui.playback.state

        if (seekPinTargetMs >= 0L && ui.playback.receivedAtElapsedMs != seekPinBasePlaybackElapsed) {
            // Only release the seek pin once PC actually confirms a position near our seek target
            // (prevents stale paused/0ms SMTC packets from snapping typography back to the start!)
            val closeToPin = kotlin.math.abs(ui.playback.positionMs - seekPinTargetMs) <= 3500L
            val timedOutWhilePlaying = ui.playback.state == "playing" && (now - seekPinAtElapsedMs) > 2500L
            if (closeToPin || timedOutWhilePlaying) {
                seekPinTargetMs = -1L
            }
        }
        if (ui.playback.positionMs > 0L) {
            lastValidPosMs = ui.playback.positionMs
        }
    }

    LaunchedEffect(ui.isConnected, ui.playback, durationMs, ui.clockOffsetMs, settings.liteVisualsEnabled, seekPinTargetMs, seekPinAtElapsedMs) {
        val now0 = SystemClock.elapsedRealtime()
        if (!ui.isConnected || ui.playback.state != "playing" || durationMs <= 0L) {
            val pausedPos = when {
                durationMs <= 0L -> 0L
                seekPinTargetMs >= 0L -> seekPinTargetMs.coerceIn(0L, durationMs)
                ui.playback.state == "stopped" -> 0L
                ui.playback.positionMs > 0L -> ui.playback.positionMs.coerceIn(0L, durationMs)
                else -> lastValidPosMs.coerceIn(0L, durationMs)
            }
            livePosMsState.longValue = pausedPos
            if (pausedPos > 0L) lastValidPosMs = pausedPos
            return@LaunchedEffect
        }
        // Playing: if SMTC briefly reports positionMs == 0L right after resuming from a mid-song pause,
        // hold lastValidPosMs instead of snapping typography back to 0:00!
        val bogusZeroOnResume = seekPinTargetMs < 0L &&
            ui.playback.positionMs == 0L &&
            lastValidPosMs > 3000L &&
            (now0 - ui.playback.receivedAtElapsedMs) < 1800L
        val resumeAnchorElapsed = now0
        val resumeAnchorPos = lastValidPosMs

        while (true) {
            withFrameMillis {
                val now = SystemClock.elapsedRealtime()
                val effRate = if (ui.playback.rate > 0.0) ui.playback.rate else 1.0
                val pinActive = seekPinTargetMs >= 0L && (now - seekPinAtElapsedMs) in 0L..2500L
                val computed = when {
                    pinActive -> seekPinTargetMs + ((now - seekPinAtElapsedMs) * effRate).toLong()
                    bogusZeroOnResume && (now - resumeAnchorElapsed) < 1800L ->
                        resumeAnchorPos + ((now - resumeAnchorElapsed) * effRate).toLong()
                    else -> {
                        if (seekPinTargetMs >= 0L) seekPinTargetMs = -1L
                        val elapsed = (now - ui.playback.receivedAtElapsedMs).coerceAtLeast(0L)
                        ui.playback.positionMs + (elapsed * effRate).toLong()
                    }
                }
                val clamped = computed.coerceIn(0L, durationMs)
                livePosMsState.longValue = clamped
                if (clamped > 0L) lastValidPosMs = clamped
            }
            if (settings.liteVisualsEnabled) delay(50L)
        }
    }

    LaunchedEffect(isPlaying, settings.pauseWhenMutedEnabled) {
        if (isPlaying || !settings.pauseWhenMutedEnabled) autoPausedByMute = false
    }

    val targetAccent = if (settings.dynamicAccentEnabled && ui.accentColor != null) {
        Color(ui.accentColor)
    } else Color.White
    val accentColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 680, easing = AppleFluidEasing),
        label = "dynamic_accent",
    )

    var showLayoutPicker by remember { mutableStateOf(false) }

    LaunchedEffect(showSettings) {
        if (showSettings) showLayoutPicker = false
    }
    LaunchedEffect(showSettings, showLayoutPicker, settings.posterModeEnabled) {
        if (showSettings || showLayoutPicker || !settings.posterModeEnabled) isPosterMode = false
    }

    // Auto Poster Mode timer (enters Poster Mode after inactivity while actively playing)
    LaunchedEffect(
        isPlaying,
        showSettings,
        showLayoutPicker,
        isPosterMode,
        settings.posterModeEnabled,
        settings.autoPosterDelaySec,
        lastInteractionMs,
    ) {
        if (!isPlaying || showSettings || showLayoutPicker || isPosterMode || !settings.posterModeEnabled || settings.autoPosterDelaySec <= 0) {
            return@LaunchedEffect
        }
        delay(settings.autoPosterDelaySec * 1000L)
        isPosterMode = true
    }

    // Auto-switch to the user's selected Clock Face when music is paused or PC is disconnected.
    // Always respect the full configured delay while connected (and reset on track changes) so
    // brief stopped/buffering gaps between songs never falsely trigger a switch.
    val trackKey = ui.track?.let { "${it.title}|${it.artist}" }
    LaunchedEffect(
        isActivePage,
        isPlaying,
        ui.isConnected,
        trackKey,
        showSettings,
        settings.nightClockModeEnabled,
        settings.nightClockDelaySec,
        lastInteractionMs,
    ) {
        if (!isActivePage || isPlaying || showSettings || !settings.nightClockModeEnabled) {
            return@LaunchedEffect
        }
        val delayMs = settings.nightClockDelaySec.coerceIn(5, 300) * 1000L
        val waitMs = if (!ui.isConnected) minOf(8_000L, delayMs) else delayMs
        delay(waitMs)
        onSwitchToClockFace()
    }
    LaunchedEffect(isPosterMode) {
        onChromeVisibilityChanged(!isPosterMode)
    }

    // Smart Idle Auto-Dim local visual state (window brightness is owned solely by SolennePagedWorkspace)
    LaunchedEffect(
        isPlaying,
        showSettings,
        settings.dockModeEnabled,
        settings.dockDimOnPcLock,
        settings.dockIdleTimeoutSec,
        ui.isConnected,
        ui.pcLocked,
        ui.pcIdleSec,
    ) {
        if (!settings.dockModeEnabled || showSettings) {
            isIdleDimmed = false
            return@LaunchedEffect
        }
        if (settings.dockDimOnPcLock && ui.isConnected && ui.pcLocked) {
            isIdleDimmed = true
            return@LaunchedEffect
        }
        isIdleDimmed = !isPlaying &&
            settings.dockIdleTimeoutSec > 0 &&
            ui.isConnected &&
            ui.pcIdleSec >= settings.dockIdleTimeoutSec
    }

    // Gentle Pixel Shift in Poster Mode (every 45s when AMOLED protection is on)
    var shiftStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(isPosterMode, settings.oledBurnInProtection) {
        if (!isPosterMode || !settings.oledBurnInProtection) {
            shiftStep = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(45_000L)
            shiftStep = (shiftStep + 1) % 8
        }
    }
    val shiftAngle = shiftStep * (Math.PI / 4.0)
    val shiftX by animateDpAsState(
        targetValue = if (isPosterMode) (cos(shiftAngle) * 5.0).dp else 0.dp,
        animationSpec = tween(durationMillis = 2800, easing = LinearEasing),
        label = "pixel_shift_x",
    )
    val shiftY by animateDpAsState(
        targetValue = if (isPosterMode) (sin(shiftAngle) * 4.0).dp else 0.dp,
        animationSpec = tween(durationMillis = 2800, easing = LinearEasing),
        label = "pixel_shift_y",
    )

    val idleVeilAlpha by animateFloatAsState(
        targetValue = if (isIdleDimmed) 0.50f else 0f,
        animationSpec = tween(durationMillis = if (isIdleDimmed) 900 else 280, easing = AppleFluidEasing),
        label = "idle_veil",
    )
    val contentScale by animateFloatAsState(
        targetValue = if (showSettings) 0.94f else 1f,
        animationSpec = tween(durationMillis = 320, easing = AppleFluidEasing),
        label = "bg_depth_scale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (showSettings) 0.42f else 1f,
        animationSpec = tween(durationMillis = 260, easing = AppleFluidEasing),
        label = "bg_depth_alpha",
    )
    val gearRotation by animateFloatAsState(
        targetValue = if (showSettings) 60f else 0f,
        animationSpec = tween(durationMillis = 320, easing = AppleFluidEasing),
        label = "gear_rot",
    )

    val curDockHudVisible by rememberUpdatedState(dockHudVisible)
    val curOnWakeDockHud by rememberUpdatedState(onWakeDockHud)
    val togglePoster: () -> Unit = {
        if (!isPosterMode && !curDockHudVisible) {
            curOnWakeDockHud()
        } else if (settings.posterModeEnabled) {
            val nextPoster = !isPosterMode
            isPosterMode = nextPoster
            if (!nextPoster) curOnWakeDockHud()
        } else {
            curOnWakeDockHud()
        }
    }
    val handlePlayPause: () -> Unit = { autoPausedByMute = false; onPlayPause() }
    val handleNext: () -> Unit = { lastSlideDir = 1; autoPausedByMute = false; onNext() }
    val handlePrev: () -> Unit = { lastSlideDir = -1; autoPausedByMute = false; onPrev() }
    val handleSeek: (Long) -> Unit = { targetMs ->
        val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        seekPinTargetMs = clamped
        seekPinAtElapsedMs = SystemClock.elapsedRealtime()
        seekPinBasePlaybackElapsed = ui.playback.receivedAtElapsedMs
        lastValidPosMs = clamped
        livePosMsState.longValue = clamped
        onSeek(clamped)
    }
    val handleSeekRelative: (Long) -> Unit = { deltaMs ->
        val dur = ui.track?.durationMs ?: 0L
        if (dur > 0L) {
            val target = (livePosMsState.longValue + deltaMs).coerceIn(0L, dur)
            seekPinTargetMs = target
            seekPinAtElapsedMs = SystemClock.elapsedRealtime()
            seekPinBasePlaybackElapsed = ui.playback.receivedAtElapsedMs
            livePosMsState.longValue = target
            onSeek(target)
        }
    }
    val handleBrightness: (Float) -> Unit = { level ->
        val clamped = level.coerceIn(0.02f, 1.0f)
        currentBrightness = clamped
        onSetBrightness(clamped)
    }

    val handleToggleMute: () -> Unit = {
        val willMute = !ui.isMuted
        onToggleMute()
        if (settings.pauseWhenMutedEnabled) {
            if (willMute && isPlaying) {
                autoPausedByMute = true
                onPlayPause()
            } else if (!willMute && autoPausedByMute && !isPlaying) {
                autoPausedByMute = false
                onPlayPause()
            }
        }
    }
    val handleVolume: (Int) -> Unit = { pct ->
        onVolume(pct)
        if (settings.pauseWhenMutedEnabled) {
            if (pct == 0 && isPlaying && !autoPausedByMute) {
                autoPausedByMute = true
                onPlayPause()
            } else if (pct > 0 && autoPausedByMute && !isPlaying) {
                autoPausedByMute = false
                onPlayPause()
            }
        }
    }

    val haptic = LocalHapticFeedback.current
    var layoutSwipeDir by remember { mutableIntStateOf(1) }
    var layoutToastName by remember { mutableStateOf<String?>(null) }
    var layoutToastToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(layoutToastToken) {
        if (layoutToastToken > 0) {
            delay(900L)
            layoutToastName = null
        }
    }

    val curSettings by rememberUpdatedState(settings)
    val selectLayout: (Int, Boolean) -> Unit = { target, showToast ->
        val cur = curSettings.layoutMode.coerceIn(1, 5)
        val next = target.coerceIn(1, 5)
        val missingLyricsForChoice = next in listOf(2, 3) &&
            ui.track != null &&
            !ui.lyricsLoading &&
            !(ui.lyrics != null && ui.lyrics.hasDisplayableLyrics)
        if (missingLyricsForChoice) {
            layoutToastName = "No lyrics available"
            layoutToastToken++
        }
        if (next != cur) {
            layoutSwipeDir = if (next > cur) 1 else -1
            if (showToast && !missingLyricsForChoice) {
                layoutToastName = when (next) {
                    1 -> "Dock"
                    2 -> "Split"
                    3 -> "Lyrics"
                    4 -> "Typography"
                    else -> "MV"
                }
                layoutToastToken++
            }
            lastInteractionMs = SystemClock.uptimeMillis()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onCommitSettings(curSettings.copy(layoutMode = next))
        }
    }
    val stepLayout: (Int) -> Unit = { delta ->
        val cur = curSettings.layoutMode.coerceIn(1, 5)
        val next = ((cur - 1 + delta + 5) % 5) + 1
        layoutSwipeDir = if (delta >= 0) 1 else -1
        layoutToastName = when (next) {
            1 -> "Dock"
            2 -> "Split"
            3 -> "Lyrics"
            4 -> "Typography"
            else -> "MV"
        }
        layoutToastToken++
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onCommitSettings(curSettings.copy(layoutMode = next))
    }
    val curStepLayout by rememberUpdatedState(stepLayout)
    val layoutSwipeThresholdPx = with(LocalDensity.current) { 68.dp.toPx() }

    val hasAnyLyrics = ui.lyrics != null && ui.lyrics.hasDisplayableLyrics
    val shouldFallbackFromLyrics = settings.layoutMode in listOf(2, 3) &&
        ui.track != null &&
        !ui.lyricsLoading &&
        !hasAnyLyrics
    val effectiveLayoutMode = if (shouldFallbackFromLyrics) 1 else settings.layoutMode.coerceIn(1, 5)
    val isCinemaLayout = effectiveLayoutMode == 4 || effectiveLayoutMode == 5
    // iOS Apple Music landscape split bleed: active on Layout 1 (Dock) & Layout 2 (Split) when Cover Style is "canvas"
    val useIosSplitCanvas = (effectiveLayoutMode == 1 || effectiveLayoutMode == 2) &&
        isLandscape &&
        settings.coverStyle == "canvas" &&
        !settings.liteVisualsEnabled &&
        (animatedFile != null || ui.displayArt != null)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            lastInteractionMs = SystemClock.uptimeMillis()
                        }
                    }
                }
            }
            .pointerInput(settings.posterModeEnabled, dockHudVisible, isPosterMode) {
                detectTapGestures(
                    onTap = {
                        if (!isPosterMode && !dockHudVisible) {
                            onWakeDockHud()
                        } else if (settings.posterModeEnabled) {
                            togglePoster()
                        } else {
                            onWakeDockHud()
                        }
                    },
                )
            },
    ) {
        val effectiveBgStyle = if (useIosSplitCanvas) "black" else "mesh"

        // Automatic 3-color GPU ambient gradient pulled from album art (or sampled animated cover frame)
        AnimatedVisibility(
            visible = !isCinemaLayout && effectiveBgStyle == "mesh",
            enter = fadeIn(tween(520, easing = AppleFluidEasing)),
            exit = fadeOut(tween(400, easing = AppleFluidEasing)),
        ) {
            SolenneAmbientMeshBackground(
                artworkBitmap = ui.blurredBg ?: ui.displayArt,
                accentColor = accentColor,
                dimAlpha = settings.bgDimAlpha,
                isPlaying = isPlaying && !settings.liteVisualsEnabled,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Static pre-blurred cover glow filling 100% edge-to-edge (rich iOS blurred wash behind Split Canvas & lyrics)
        AnimatedVisibility(
            visible = !isCinemaLayout && effectiveBgStyle == "blur" && ui.blurredBg != null,
            enter = fadeIn(tween(520, easing = AppleFluidEasing)),
            exit = fadeOut(tween(400, easing = AppleFluidEasing)),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Crossfade(
                    targetState = ui.blurredBg,
                    animationSpec = tween(durationMillis = 650, easing = AppleFluidEasing),
                    label = "bg_fade",
                ) { bg ->
                    if (bg != null) {
                        Image(
                            bitmap = bg.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                val bgDim = if (useIosSplitCanvas) (settings.bgDimAlpha * 0.62f).coerceIn(0.28f, 0.56f) else settings.bgDimAlpha
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = (bgDim * 0.78f).coerceIn(0f, 1f)),
                                    Color.Black.copy(alpha = bgDim.coerceIn(0f, 1f)),
                                    Color.Black.copy(alpha = (bgDim + 0.16f).coerceAtMost(0.92f)),
                                ),
                            ),
                        ),
                )
            }
        }

        // Subtle dynamic accent radial glow (skipped in Lite Visuals)
        if (!isCinemaLayout && !settings.liteVisualsEnabled && settings.dynamicAccentEnabled && ui.accentColor != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                            radius = 900f,
                        ),
                    ),
            )
        }

        val curEffectiveLayoutMode by rememberUpdatedState(effectiveLayoutMode)
        val curIsLandscape by rememberUpdatedState(isLandscape)

        val disconnectFadeAlpha by animateFloatAsState(
            targetValue = if (!ui.isConnected && ui.track != null) 0.28f else 1f,
            animationSpec = tween(durationMillis = 680, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
            label = "music_disconnect_fade",
        )

        // Main Music Surface (layout switching uses the dedicated auto-hide Layout icon)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = contentScale
                    scaleY = contentScale
                    alpha = contentAlpha * disconnectFadeAlpha
                    translationX = shiftX.toPx()
                    translationY = shiftY.toPx()
                },
        ) {
            AnimatedContent(
                targetState = effectiveLayoutMode,
                transitionSpec = {
                    val dir = layoutSwipeDir
                    (fadeIn(tween(260, easing = AppleFluidEasing)) +
                        slideInVertically(tween(280, easing = AppleFluidEasing)) { h -> dir * (h / 7) }) togetherWith
                        (fadeOut(tween(180, easing = AppleFluidEasing)) +
                            slideOutVertically(tween(220, easing = AppleFluidEasing)) { h -> -dir * (h / 7) })
                },
                label = "layout_switch",
                modifier = Modifier.fillMaxSize(),
            ) { mode ->
                val isEdgeToEdgeSplit = ((mode == 1 || mode == 2) && isLandscape && settings.coverStyle == "canvas" && !settings.liteVisualsEnabled && (animatedFile != null || ui.displayArt != null))
                val padMod = if (mode == 4 || mode == 5 || isEdgeToEdgeSplit) Modifier.fillMaxSize() else Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (isLandscape) 26.dp else 20.dp,
                        vertical = if (isLandscape) 16.dp else 22.dp,
                    )

                Box(modifier = padMod) {
                    when (mode) {
                        2 -> SplitLyricsLayout(
                            isLandscape, isPosterMode, ui, effectiveSettings, isPlaying, animatedFile, livePosMsState,
                            accentColor, lastSlideDir, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative, handleVolume, handleToggleMute,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                        )
                        3 -> PureLyricsLayout(
                            isLandscape, isPosterMode, ui, effectiveSettings, isPlaying, livePosMsState, accentColor,
                            togglePoster, handlePlayPause, handleNext, handlePrev, onToggleShuffle,
                            onCycleRepeat, handleSeek,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                            onCommitSettings,
                        )
                        4 -> TypographyPosterLayout(
                            isLandscape, isPosterMode, dockHudVisible, ui, effectiveSettings, isPlaying,
                            livePosMsState,
                            accentColor, togglePoster, curOnWakeDockHud, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                        )
                        5 -> MusicVideoLyricsLayout(
                            isLandscape, isPosterMode, ui, effectiveSettings, isPlaying, animatedFile,
                            livePosMsState,
                            accentColor, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                            onCommitSettings,
                        )
                        else -> {
                            if (effectiveSettings.dockShowClock || shouldFallbackFromLyrics) {
                                StandByClockDockLayout(
                                    isLandscape, isPosterMode, ui, effectiveSettings, isPlaying, animatedFile, livePosMsState,
                                    accentColor, lastSlideDir, togglePoster, handlePlayPause, handleNext, handlePrev,
                                    onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative, handleVolume, handleToggleMute,
                                    { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                                )
                            } else {
                                ClassicDockLayout(
                                    isLandscape, isPosterMode, ui, effectiveSettings, isPlaying, animatedFile, livePosMsState,
                                    accentColor, lastSlideDir, togglePoster, handlePlayPause, handleNext, handlePrev,
                                    onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative, handleVolume, handleToggleMute,
                                    { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                                )
                            }
                        }
                    }
                }
            }

            // Plain resizeable Clock on the RIGHT side in Poster Mode (hidden on Layout 4 which already has a giant StandBy clock)
            AnimatedVisibility(
                visible = isPosterMode && settings.standbyClockEnabled && !(effectiveLayoutMode == 1 && (settings.dockShowClock || shouldFallbackFromLyrics)),
                enter = fadeIn(tween(340, easing = AppleFluidEasing)) +
                    slideInVertically(tween(340, easing = AppleFluidEasing)) { -10 },
                exit = fadeOut(tween(200, easing = AppleFluidEasing)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = if (isLandscape) 26.dp else 20.dp, vertical = if (isLandscape) 16.dp else 22.dp),
            ) {
                PlainStandByClock(sizeSp = settings.standbyClockSizeSp, use24Hour = settings.clock24Hour)
            }


            // Subtle transient layout label when swiping vertically between layouts
            AnimatedVisibility(
                visible = layoutToastName != null && !showLayoutPicker,
                enter = fadeIn(tween(160, easing = AppleFluidEasing)) +
                    scaleIn(initialScale = 0.92f, animationSpec = tween(180, easing = AppleFluidEasing)),
                exit = fadeOut(tween(260, easing = AppleFluidEasing)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isLandscape) 16.dp else 24.dp),
            ) {
                Text(
                    text = (layoutToastName ?: "").uppercase(Locale.getDefault()),
                    color = Color.White.copy(alpha = 0.84f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.6.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.44f))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            // Minimal borderless Layout icon (auto-hides with Dock HUD; sits cleanly side-by-side left of the 44.dp Settings gear)
            AnimatedVisibility(
                visible = !isPosterMode && (dockHudVisible || showLayoutPicker),
                enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.90f),
                exit = fadeOut(tween(260)) + scaleOut(tween(260), targetScale = 0.90f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(25f)
                    .padding(top = 12.dp, end = 56.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnimatedVisibility(
                        visible = !ui.isConnected,
                        enter = fadeIn(tween(220, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(180, easing = AppleFluidEasing)),
                    ) {
                        Text(
                            text = "Disconnected",
                            color = Color.White.copy(alpha = 0.54f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.3.sp,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }

                    // Minimal borderless Layout icon (matches 44.dp touch target & vertical center of Settings gear)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    lastInteractionMs = SystemClock.uptimeMillis()
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showLayoutPicker = !showLayoutPicker
                                },
                            ),
                    ) {
                        val iconAlpha by animateFloatAsState(
                            targetValue = if (showLayoutPicker) 0.96f else 0.72f,
                            animationSpec = tween(200, easing = AppleFluidEasing),
                            label = "layout_icon_alpha",
                        )
                        Canvas(modifier = Modifier.size(18.dp)) {
                            val w = size.width
                            val h = size.height
                            val stroke = Stroke(
                                width = 1.45.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            )
                            val col = Color.White.copy(alpha = iconAlpha)
                            val gap = 2.4.dp.toPx()
                            val r = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx())
                            val leftW = (w - gap) * 0.48f
                            val rightX = leftW + gap
                            val rightW = w - rightX
                            val rightTopH = (h - gap) * 0.54f
                            val rightBotY = rightTopH + gap
                            val rightBotH = h - rightBotY

                            // Left tall pane
                            drawRoundRect(
                                color = col,
                                topLeft = Offset(0f, 0f),
                                size = Size(leftW, h),
                                cornerRadius = r,
                                style = stroke,
                            )
                            // Top-right pane
                            drawRoundRect(
                                color = col,
                                topLeft = Offset(rightX, 0f),
                                size = Size(rightW, rightTopH),
                                cornerRadius = r,
                                style = stroke,
                            )
                            // Bottom-right pane
                            drawRoundRect(
                                color = col,
                                topLeft = Offset(rightX, rightBotY),
                                size = Size(rightW, rightBotH),
                                cornerRadius = r,
                                style = stroke,
                            )
                        }
                    }
                }
            }

            // Sleek SVG-preview Layout Picker Overlay (+ contextual Lyrics / Typography animation controls)
            MusicLayoutPickerOverlay(
                visible = showLayoutPicker,
                isLandscape = isLandscape,
                activeMode = effectiveLayoutMode,
                lyricsAnimMode = settings.lyricsAnimMode,
                cinemaAnimMode = settings.cinemaAnimMode,
                onSelect = { modeId ->
                    lastInteractionMs = SystemClock.uptimeMillis()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectLayout(modeId, false)
                },
                onSelectLyricsAnim = { animId ->
                    lastInteractionMs = SystemClock.uptimeMillis()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCommitSettings(settings.copy(lyricsAnimMode = animId))
                },
                onSelectCinemaAnim = { animId ->
                    lastInteractionMs = SystemClock.uptimeMillis()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCommitSettings(settings.copy(cinemaAnimMode = animId))
                },
                onDismiss = { showLayoutPicker = false },
            )
        }

        if (idleVeilAlpha > 0.005f) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = idleVeilAlpha)))
        }


    }
}

// =========================================================================
// LAYOUT 1: CLASSIC DESK DOCK
// =========================================================================
@Composable
private fun ClassicDockLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    animatedFile: File?,
    livePosMsState: State<Long>,
    accentColor: Color,
    slideDirection: Int,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleRemaining: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (isLandscape) {
            val useEdgeCanvas = settings.coverStyle == "canvas" &&
                !settings.liteVisualsEnabled &&
                (animatedFile != null || ui.displayArt != null)

            if (useEdgeCanvas) {
                val curOnTap by rememberUpdatedState(onTogglePoster)
                val curOnDoubleTap by rememberUpdatedState(onPlayPause)
                val curOnNext by rememberUpdatedState(onNext)
                val curOnPrev by rememberUpdatedState(onPrev)

                Box(modifier = Modifier.fillMaxSize()) {
                    // Left-side edge-to-edge animated / static artwork (0..52%)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .fillMaxWidth(0.52f)
                            .pointerInput(settings.artworkGesturesEnabled, settings.posterModeEnabled) {
                                detectTapGestures(
                                    onTap = { if (settings.posterModeEnabled) curOnTap() },
                                    onDoubleTap = { if (settings.artworkGesturesEnabled) curOnDoubleTap() },
                                )
                            }
                            .pointerInput(settings.artworkGesturesEnabled) {
                                if (settings.artworkGesturesEnabled) {
                                    var totalDrag = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = { totalDrag = 0f },
                                        onHorizontalDrag = { _, amt -> totalDrag += amt },
                                        onDragEnd = {
                                            if (totalDrag < -72f) curOnNext()
                                            else if (totalDrag > 72f) curOnPrev()
                                        },
                                    )
                                }
                            },
                    ) {
                        val coverBmp = if (animatedFile != null) (ui.animatedPosterFrame ?: ui.displayArt) else ui.displayArt
                        if (coverBmp != null) {
                            Image(
                                bitmap = coverBmp.asImageBitmap(),
                                contentDescription = "Album Art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (animatedFile != null) {
                            AnimatedArtworkVideo(
                                file = animatedFile,
                                isPlaying = isPlaying,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    // Smoothly crossfaded optical blur melt over the seam (28..100%):
                    // Samples animated cover keyframes when animated art is active (and crossfades if
                    // the animated scene shifts colors), or static art whenever it changes/upgrades.
                    AnimatedSeamBackdrop(
                        animatedFrames = if (animatedFile != null) ui.animatedBackdropFrames else emptyList(),
                        loopDurationMs = ui.animatedLoopDurationMs,
                        fallbackArt = ui.displayArt ?: ui.blurredBg,
                        isPlaying = isPlaying && !settings.liteVisualsEnabled,
                        dimAlpha = (settings.bgDimAlpha * 0.58f).coerceIn(0.26f, 0.54f),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.80f),
                    )

                    // Far-left cutout-safe vertical volume rail
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(240, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(160, easing = AppleFluidEasing)),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .displayCutoutPadding()
                            .padding(start = 14.dp, top = 28.dp, bottom = 28.dp),
                    ) {
                        VerticalVolumeRail(
                            serverVolume = ui.volume,
                            isMuted = ui.isMuted,
                            accentColor = accentColor,
                            onVolume = onVolume,
                            onToggleMute = onToggleMute,
                            modifier = Modifier.fillMaxHeight(0.76f),
                        )
                    }

                    // Right side: metadata + seekbar + transport controls (50..100%)
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.50f)
                            .padding(start = 12.dp, end = 28.dp, top = 20.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TrackMetadata(
                            ui.track,
                            large = true,
                            showSource = settings.showSourceLabel,
                            showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled,
                            isPlaying = isPlaying,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        AnimatedVisibility(
                            visible = !isPosterMode,
                            enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandVertically(tween(320, easing = AppleFluidEasing)),
                            exit = fadeOut(tween(200, easing = AppleFluidEasing)) + shrinkVertically(tween(260, easing = AppleFluidEasing)),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(Modifier.height(20.dp))
                                LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                                Spacer(Modifier.height(16.dp))
                                TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                            }
                        }
                        AnimatedVisibility(
                            visible = isPosterMode,
                            enter = fadeIn(tween(300, easing = AppleFluidEasing)) + expandVertically(tween(340, easing = AppleFluidEasing)),
                            exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(tween(240, easing = AppleFluidEasing)),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
                                LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                            }
                        }
                    }
                }
            } else {
            val baseArt = if (isPosterMode) {
                minOf(maxHeight * 0.74f, maxWidth * 0.42f)
            } else {
                minOf(maxHeight * 0.82f, maxWidth * 0.42f)
            }
            val targetArtSize = (baseArt * settings.artSizeScale).coerceIn(110.dp, minOf(maxHeight * 0.94f, maxWidth * 0.56f))
            val artSize by animateDpAsState(targetArtSize, tween(360, easing = AppleFluidEasing), label = "l1_art")

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                AnimatedVisibility(
                    visible = !isPosterMode,
                    enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandHorizontally(tween(320, easing = AppleFluidEasing)),
                    exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkHorizontally(tween(260, easing = AppleFluidEasing)),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VerticalVolumeRail(ui.volume, ui.isMuted, accentColor, onVolume, onToggleMute, Modifier.height(artSize * 0.90f))
                        Spacer(Modifier.width(16.dp))
                    }
                }

                Column(
                    modifier = Modifier.width(artSize),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    ArtworkCard(
                        bitmap = ui.displayArt,
                        animatedFile = animatedFile,
                        animatedPosterFrame = ui.animatedPosterFrame,
                        trackKey = ui.track?.id ?: "",
                        isPlaying = isPlaying,
                        cornerDp = settings.artCornerDp,
                        coverStyle = settings.coverStyle,
                        accentColor = accentColor,
                        slideDirection = slideDirection,
                        gesturesEnabled = settings.artworkGesturesEnabled,
                        posterEnabled = settings.posterModeEnabled,
                        doubleTapSeekEnabled = settings.doubleTapSeekEnabled,
                        seekStepSec = settings.doubleTapSeekSec,
                        onSingleTap = onTogglePoster,
                        onDoubleTapPlayPause = onPlayPause,
                        onSeekRelative = onSeekRelative,
                        onSwipeNext = onNext,
                        onSwipePrev = onPrev,
                        modifier = Modifier.size(artSize),
                    )
                    AnimatedVisibility(
                        visible = isPosterMode,
                        enter = fadeIn(tween(300, easing = AppleFluidEasing)) + expandVertically(tween(340, easing = AppleFluidEasing)) +
                            slideInVertically(tween(340, easing = AppleFluidEasing)) { -12 },
                        exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(tween(240, easing = AppleFluidEasing)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(10.dp))
                            LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                        }
                    }
                }

                Spacer(Modifier.width(28.dp))

                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(0.86f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TrackMetadata(ui.track, large = true, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.padding(horizontal = 8.dp))
                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandVertically(tween(320, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(200, easing = AppleFluidEasing)) + shrinkVertically(tween(260, easing = AppleFluidEasing)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(Modifier.height(20.dp))
                            LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                            Spacer(Modifier.height(16.dp))
                            TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                        }
                    }
                }
            }
            }
        } else {
            val baseArt = if (isPosterMode) {
                minOf(maxWidth * 0.86f, maxHeight * 0.46f)
            } else {
                minOf(maxWidth - 52.dp, maxHeight * 0.42f)
            }
            val targetArtSize = (baseArt * settings.artSizeScale).coerceIn(130.dp, minOf(maxWidth - 20.dp, maxHeight * 0.58f))
            val artSize by animateDpAsState(targetArtSize, tween(360, easing = AppleFluidEasing), label = "l1_port_art")

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (isPosterMode) Arrangement.Center else Arrangement.SpaceBetween,
            ) {
                if (!isPosterMode) Spacer(Modifier.height(36.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandHorizontally(tween(320, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkHorizontally(tween(260, easing = AppleFluidEasing)),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VerticalVolumeRail(ui.volume, ui.isMuted, accentColor, onVolume, onToggleMute, Modifier.height(artSize * 0.88f))
                            Spacer(Modifier.width(12.dp))
                        }
                    }
                    ArtworkCard(
                        bitmap = ui.displayArt,
                        animatedFile = animatedFile,
                        animatedPosterFrame = ui.animatedPosterFrame,
                        trackKey = ui.track?.id ?: "",
                        isPlaying = isPlaying,
                        cornerDp = settings.artCornerDp,
                        coverStyle = settings.coverStyle,
                        accentColor = accentColor,
                        slideDirection = slideDirection,
                        gesturesEnabled = settings.artworkGesturesEnabled,
                        posterEnabled = settings.posterModeEnabled,
                        doubleTapSeekEnabled = settings.doubleTapSeekEnabled,
                        seekStepSec = settings.doubleTapSeekSec,
                        onSingleTap = onTogglePoster,
                        onDoubleTapPlayPause = onPlayPause,
                        onSeekRelative = onSeekRelative,
                        onSwipeNext = onNext,
                        onSwipePrev = onPrev,
                        modifier = Modifier.size(artSize),
                    )
                }
                AnimatedVisibility(
                    visible = isPosterMode,
                    enter = fadeIn(tween(300, easing = AppleFluidEasing)) + expandVertically(tween(340, easing = AppleFluidEasing)) +
                        slideInVertically(tween(340, easing = AppleFluidEasing)) { -12 },
                    exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(tween(240, easing = AppleFluidEasing)),
                ) {
                    Column(modifier = Modifier.width(artSize).padding(top = 14.dp)) {
                        LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                    }
                }
                Spacer(Modifier.height(if (isPosterMode) 18.dp else 16.dp))
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    TrackMetadata(ui.track, large = true, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.padding(horizontal = 8.dp))
                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandVertically(tween(320, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(200, easing = AppleFluidEasing)) + shrinkVertically(tween(260, easing = AppleFluidEasing)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(16.dp))
                            LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                            Spacer(Modifier.height(18.dp))
                            TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = false)
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// LAYOUT 2: SPLIT LYRICS (Volume + Art Left | Lyrics + Bottom Controls Right)
// =========================================================================
@Composable
private fun SplitLyricsLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    animatedFile: File?,
    livePosMsState: State<Long>,
    accentColor: Color,
    slideDirection: Int,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleRemaining: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (isLandscape) {
            val useEdgeCanvas = settings.coverStyle == "canvas" &&
                !settings.liteVisualsEnabled &&
                (animatedFile != null || ui.displayArt != null)

            if (useEdgeCanvas) {
                // 1:1 iOS Apple Music landscape split:
                // Full-bleed edge-to-edge animated cover on the left half dissolving smoothly
                // into the blurred album backdrop on the right half where lyrics & controls stay.
                val curOnTap by rememberUpdatedState(onTogglePoster)
                val curOnDoubleTap by rememberUpdatedState(onPlayPause)
                val curOnNext by rememberUpdatedState(onNext)
                val curOnPrev by rememberUpdatedState(onPrev)

                Box(modifier = Modifier.fillMaxSize()) {
                    // Left-side edge-to-edge animated / static artwork (0..52%; melts seamlessly into blur before 49%!)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .fillMaxWidth(0.52f)
                            .pointerInput(settings.artworkGesturesEnabled, settings.posterModeEnabled) {
                                detectTapGestures(
                                    onTap = { if (settings.posterModeEnabled) curOnTap() },
                                    onDoubleTap = { if (settings.artworkGesturesEnabled) curOnDoubleTap() },
                                )
                            }
                            .pointerInput(settings.artworkGesturesEnabled) {
                                if (settings.artworkGesturesEnabled) {
                                    var totalDrag = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = { totalDrag = 0f },
                                        onHorizontalDrag = { _, amt -> totalDrag += amt },
                                        onDragEnd = {
                                            if (totalDrag < -72f) curOnNext()
                                            else if (totalDrag > 72f) curOnPrev()
                                        },
                                    )
                                }
                            },
                    ) {
                        val coverBmp = if (animatedFile != null) (ui.animatedPosterFrame ?: ui.displayArt) else ui.displayArt
                        if (coverBmp != null) {
                            Image(
                                bitmap = coverBmp.asImageBitmap(),
                                contentDescription = "Album Art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (animatedFile != null) {
                            AnimatedArtworkVideo(
                                file = animatedFile,
                                isPlaying = isPlaying,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        // Bottom scrim for crisp iOS-style title & artist legibility over left artwork
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(0.42f)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.42f),
                                            Color.Black.copy(alpha = 0.78f),
                                        ),
                                    ),
                                ),
                        )
                    }

                    // Smoothly crossfaded optical blur melt over the seam (28..100%):
                    // Samples animated cover keyframes when animated art is active (and crossfades if
                    // the animated scene shifts colors), or static art whenever it changes/upgrades.
                    AnimatedSeamBackdrop(
                        animatedFrames = if (animatedFile != null) ui.animatedBackdropFrames else emptyList(),
                        loopDurationMs = ui.animatedLoopDurationMs,
                        fallbackArt = ui.displayArt ?: ui.blurredBg,
                        isPlaying = isPlaying && !settings.liteVisualsEnabled,
                        dimAlpha = (settings.bgDimAlpha * 0.58f).coerceIn(0.26f, 0.54f),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.80f),
                    )

                    // Far-left sleek iOS translucent vertical volume rail (cutout-safe so it clears punch-hole camera)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(240, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(160, easing = AppleFluidEasing)),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .displayCutoutPadding()
                            .padding(start = 14.dp, top = 24.dp, bottom = 92.dp),
                    ) {
                        VerticalVolumeRail(
                            serverVolume = ui.volume,
                            isMuted = ui.isMuted,
                            accentColor = accentColor,
                            onVolume = onVolume,
                            onToggleMute = onToggleMute,
                            modifier = Modifier.fillMaxHeight(0.72f),
                        )
                    }

                    // Bottom-left Title & Artist sitting cleanly over the full-bleed cover (cutout-safe, like iOS Apple Music)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .displayCutoutPadding()
                            .fillMaxWidth(0.42f)
                            .padding(start = 20.dp, end = 16.dp, bottom = 22.dp),
                    ) {
                        Text(
                            text = ui.track?.title?.ifBlank { "Not Playing" } ?: "Not Playing",
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val artistStr = ui.track?.artist.orEmpty()
                        if (artistStr.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = artistStr,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val srcLabel = if (settings.showSourceLabel && ui.track != null) formatSourceLabel(ui.track.source) else null
                        if (!srcLabel.isNullOrBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = srcLabel.uppercase(),
                                    color = Color.White.copy(alpha = 0.52f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 1.1.sp,
                                    maxLines = 1,
                                )
                                if (settings.audioVisualizerEnabled) {
                                    MiniAudioWaveform(
                                        isPlaying = isPlaying && !settings.liteVisualsEnabled,
                                        color = Color.White.copy(alpha = 0.70f),
                                    )
                                }
                            }
                        }
                    }

                    // Right side: crisp lyrics + zero-recomp iOS seekbar + large iOS transport buttons (50..100%)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.50f)
                            .padding(start = 8.dp, end = 26.dp, top = 20.dp, bottom = 14.dp),
                    ) {
                        if (false) {
                            SolenneKineticStageRouter(
                                lyrics = ui.lyrics,
                                isLoading = ui.lyricsLoading,
                                hasTrack = ui.track != null,
                                livePosMs = livePosMsState.value,
                                settings = settings,
                                accentColor = accentColor,
                                overVideo = false,
                                onTapStage = onTogglePoster,
                                artworkBitmap = ui.displayArt ?: ui.blurredBg,
                                compactMode = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = if (isPosterMode) 12.dp else 124.dp),
                            )
                        } else {
                            SyncedLyricsPanel(
                                lyrics = ui.lyrics,
                                isLoading = ui.lyricsLoading,
                                hasTrack = ui.track != null,
                                isConnected = ui.isConnected,
                                playback = ui.playback,
                                clockOffsetMs = ui.clockOffsetMs,
                                durationMs = ui.track?.durationMs ?: 0L,
                                settings = settings,
                                accentColor = accentColor,
                                onTapPanel = onTogglePoster,
                                onSeekToLine = onSeek,
                                sponsorBlockSegments = ui.sponsorBlockSegments,
                                bottomContentPadding = 136.dp,
                                bottomFadeHeight = if (isPosterMode) 36.dp else 164.dp,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !isPosterMode,
                            enter = fadeIn(tween(240, easing = AppleFluidEasing)) + slideInVertically(tween(260, easing = AppleFluidEasing)) { it / 3 },
                            exit = fadeOut(tween(160, easing = AppleFluidEasing)) + slideOutVertically(tween(200, easing = AppleFluidEasing)) { it / 3 },
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 4.dp),
                            ) {
                                LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                                Spacer(Modifier.height(6.dp))
                                TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                            }
                        }
                    }
                }
            } else {
                val baseArt = if (isPosterMode) {
                    minOf(maxHeight * 0.64f, maxWidth * 0.34f)
                } else {
                    minOf(maxHeight * 0.60f, maxWidth * 0.32f)
                }
                val targetArtSize = (baseArt * settings.artSizeScale).coerceIn(110.dp, minOf(maxHeight * 0.84f, maxWidth * 0.46f))
                val artSize by animateDpAsState(targetArtSize, tween(360, easing = AppleFluidEasing), label = "l2_art")

                Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandHorizontally(tween(320, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkHorizontally(tween(260, easing = AppleFluidEasing)),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VerticalVolumeRail(ui.volume, ui.isMuted, accentColor, onVolume, onToggleMute, Modifier.height(artSize * 1.05f))
                            Spacer(Modifier.width(14.dp))
                        }
                    }

                    Column(
                        modifier = Modifier.width(artSize + 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ArtworkCard(
                            bitmap = ui.displayArt,
                            animatedFile = animatedFile,
                            trackKey = ui.track?.id ?: "",
                            isPlaying = isPlaying,
                            cornerDp = settings.artCornerDp,
                            coverStyle = settings.coverStyle,
                            accentColor = accentColor,
                            slideDirection = slideDirection,
                            gesturesEnabled = settings.artworkGesturesEnabled,
                            posterEnabled = settings.posterModeEnabled,
                            doubleTapSeekEnabled = settings.doubleTapSeekEnabled,
                            seekStepSec = settings.doubleTapSeekSec,
                            onSingleTap = onTogglePoster,
                            onDoubleTapPlayPause = onPlayPause,
                            onSeekRelative = onSeekRelative,
                            onSwipeNext = onNext,
                            onSwipePrev = onPrev,
                            modifier = Modifier.size(artSize),
                        )
                        Spacer(Modifier.height(12.dp))
                        TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.fillMaxWidth())
                    }

                    Spacer(Modifier.width(22.dp))

                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight().padding(top = 18.dp),
                    ) {
                        if (false) {
                            SolenneKineticStageRouter(
                                lyrics = ui.lyrics,
                                isLoading = ui.lyricsLoading,
                                hasTrack = ui.track != null,
                                livePosMs = livePosMsState.value,
                                settings = settings,
                                accentColor = accentColor,
                                overVideo = false,
                                onTapStage = onTogglePoster,
                                artworkBitmap = ui.displayArt ?: ui.blurredBg,
                                compactMode = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = if (isPosterMode) 12.dp else 120.dp),
                            )
                        } else {
                            SyncedLyricsPanel(
                                lyrics = ui.lyrics,
                                isLoading = ui.lyricsLoading,
                                hasTrack = ui.track != null,
                                isConnected = ui.isConnected,
                                playback = ui.playback,
                                clockOffsetMs = ui.clockOffsetMs,
                                durationMs = ui.track?.durationMs ?: 0L,
                                settings = settings,
                                accentColor = accentColor,
                                onTapPanel = onTogglePoster,
                                onSeekToLine = onSeek,
                                sponsorBlockSegments = ui.sponsorBlockSegments,
                                bottomContentPadding = 136.dp,
                                bottomFadeHeight = if (isPosterMode) 36.dp else 164.dp,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !isPosterMode,
                            enter = fadeIn(tween(240, easing = AppleFluidEasing)) + slideInVertically(tween(260, easing = AppleFluidEasing)) { it / 3 },
                            exit = fadeOut(tween(160, easing = AppleFluidEasing)) + slideOutVertically(tween(200, easing = AppleFluidEasing)) { it / 3 },
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp, bottom = 4.dp),
                            ) {
                                LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                                Spacer(Modifier.height(6.dp))
                                TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                            }
                        }
                    }
                }
            }
        } else {
            val miniArtSize = 92.dp
            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(Modifier.height(22.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(240, easing = AppleFluidEasing)) + expandHorizontally(),
                        exit = fadeOut(tween(160, easing = AppleFluidEasing)) + shrinkHorizontally(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VerticalVolumeRail(ui.volume, ui.isMuted, accentColor, onVolume, onToggleMute, Modifier.height(miniArtSize))
                            Spacer(Modifier.width(10.dp))
                        }
                    }
                    ArtworkCard(
                        bitmap = ui.displayArt,
                        animatedFile = animatedFile,
                        animatedPosterFrame = ui.animatedPosterFrame,
                        trackKey = ui.track?.id ?: "",
                        isPlaying = isPlaying,
                        cornerDp = (settings.artCornerDp * 0.7f).toInt().coerceAtLeast(8),
                        coverStyle = settings.coverStyle,
                        accentColor = accentColor,
                        slideDirection = slideDirection,
                        gesturesEnabled = settings.artworkGesturesEnabled,
                        posterEnabled = settings.posterModeEnabled,
                        doubleTapSeekEnabled = settings.doubleTapSeekEnabled,
                        seekStepSec = settings.doubleTapSeekSec,
                        onSingleTap = onTogglePoster,
                        onDoubleTapPlayPause = onPlayPause,
                        onSeekRelative = onSeekRelative,
                        onSwipeNext = onNext,
                        onSwipePrev = onPrev,
                        modifier = Modifier.size(miniArtSize),
                    )
                    Spacer(Modifier.width(14.dp))
                    TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (false) {
                        SolenneKineticStageRouter(
                            lyrics = ui.lyrics,
                            isLoading = ui.lyricsLoading,
                            hasTrack = ui.track != null,
                            livePosMs = livePosMsState.value,
                            settings = settings,
                            accentColor = accentColor,
                            overVideo = false,
                            onTapStage = onTogglePoster,
                            artworkBitmap = ui.displayArt ?: ui.blurredBg,
                            compactMode = true,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = if (isPosterMode) 12.dp else 132.dp),
                        )
                    } else {
                        SyncedLyricsPanel(
                            lyrics = ui.lyrics,
                            isLoading = ui.lyricsLoading,
                            hasTrack = ui.track != null,
                            isConnected = ui.isConnected,
                            playback = ui.playback,
                            clockOffsetMs = ui.clockOffsetMs,
                            durationMs = ui.track?.durationMs ?: 0L,
                            settings = settings,
                            accentColor = accentColor,
                            onTapPanel = onTogglePoster,
                            onSeekToLine = onSeek,
                                sponsorBlockSegments = ui.sponsorBlockSegments,
                            bottomContentPadding = 148.dp,
                            bottomFadeHeight = if (isPosterMode) 40.dp else 172.dp,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(240, easing = AppleFluidEasing)) + slideInVertically(tween(260, easing = AppleFluidEasing)) { it / 3 },
                        exit = fadeOut(tween(160, easing = AppleFluidEasing)) + slideOutVertically(tween(200, easing = AppleFluidEasing)) { it / 3 },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 6.dp),
                        ) {
                            LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                            Spacer(Modifier.height(12.dp))
                            TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// LAYOUT 3: PURE LYRICS & CONTROLS (Dead-Center Header in Poster & Normal Mode)
// =========================================================================
@Composable
private fun PureLyricsLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    livePosMsState: State<Long>,
    accentColor: Color,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleRemaining: () -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isLandscape) 24.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(if (isLandscape) 6.dp else 28.dp))

        // Symmetric horizontal padding guarantees both Title & Artist stay dead-center in Poster & Normal Mode
        TrackMetadata(
            track = ui.track,
            large = false,
            showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isLandscape) 96.dp else 20.dp),
        )

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (false) {
                SolenneKineticStageRouter(
                    lyrics = ui.lyrics,
                    isLoading = ui.lyricsLoading,
                    hasTrack = ui.track != null,
                    livePosMs = 0L,
                    livePosMsProvider = { livePosMsState.value },
                    settings = settings,
                    accentColor = accentColor,
                    overVideo = false,
                    onTapStage = onTogglePoster,
                            artworkBitmap = ui.displayArt ?: ui.blurredBg,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (isPosterMode) 0.dp else 96.dp),
                )
            } else {
                SyncedLyricsPanel(
                    lyrics = ui.lyrics,
                    isLoading = ui.lyricsLoading,
                    hasTrack = ui.track != null,
                    isConnected = ui.isConnected,
                    playback = ui.playback,
                    clockOffsetMs = ui.clockOffsetMs,
                    durationMs = ui.track?.durationMs ?: 0L,
                    settings = settings,
                    accentColor = accentColor,
                    onTapPanel = onTogglePoster,
                    onSeekToLine = onSeek,
                                sponsorBlockSegments = ui.sponsorBlockSegments,
                    bottomContentPadding = if (isLandscape) 128.dp else 148.dp,
                    bottomFadeHeight = if (isPosterMode) 40.dp else if (isLandscape) 156.dp else 172.dp,
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (isLandscape) 0.88f else 1f),
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !isPosterMode,
                enter = fadeIn(tween(240, easing = AppleFluidEasing)) + slideInVertically(tween(260, easing = AppleFluidEasing)) { it / 3 },
                exit = fadeOut(tween(160, easing = AppleFluidEasing)) + slideOutVertically(tween(200, easing = AppleFluidEasing)) { it / 3 },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                        Spacer(Modifier.height(10.dp))
                        TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = isLandscape)
                    }
                }
            }
        }
    }
}

// =========================================================================
// LAYOUT 4: APPLE STANDBY CLOCK DOCK (Big Clock + Date + Album Art)
// =========================================================================
@Composable
private fun StandByClockDockLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    animatedFile: File?,
    livePosMsState: State<Long>,
    accentColor: Color,
    slideDirection: Int,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleRemaining: () -> Unit,
) {
    var clockStr by remember { mutableStateOf("") }
    var dateStr by remember { mutableStateOf("") }
    LaunchedEffect(settings.clock24Hour) {
        val timeFmt = SimpleDateFormat(if (settings.clock24Hour) "HH:mm" else "h:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        while (true) {
            val now = Date()
            clockStr = timeFmt.format(now)
            dateStr = dateFmt.format(now)
            delay(10_000L)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (isLandscape) {
            val useEdgeCanvas = settings.coverStyle == "canvas" &&
                !settings.liteVisualsEnabled &&
                (animatedFile != null || ui.displayArt != null)

            if (useEdgeCanvas) {
                val curOnTap by rememberUpdatedState(onTogglePoster)
                val curOnDoubleTap by rememberUpdatedState(onPlayPause)
                val curOnNext by rememberUpdatedState(onNext)
                val curOnPrev by rememberUpdatedState(onPrev)

                Box(modifier = Modifier.fillMaxSize()) {
                    // Left-side edge-to-edge animated / static artwork (0..52%)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .fillMaxWidth(0.52f)
                            .pointerInput(settings.artworkGesturesEnabled, settings.posterModeEnabled) {
                                detectTapGestures(
                                    onTap = { if (settings.posterModeEnabled) curOnTap() },
                                    onDoubleTap = { if (settings.artworkGesturesEnabled) curOnDoubleTap() },
                                )
                            }
                            .pointerInput(settings.artworkGesturesEnabled) {
                                if (settings.artworkGesturesEnabled) {
                                    var totalDrag = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = { totalDrag = 0f },
                                        onHorizontalDrag = { _, amt -> totalDrag += amt },
                                        onDragEnd = {
                                            if (totalDrag < -72f) curOnNext()
                                            else if (totalDrag > 72f) curOnPrev()
                                        },
                                    )
                                }
                            },
                    ) {
                        val coverBmp = if (animatedFile != null) (ui.animatedPosterFrame ?: ui.displayArt) else ui.displayArt
                        if (coverBmp != null) {
                            Image(
                                bitmap = coverBmp.asImageBitmap(),
                                contentDescription = "Album Art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (animatedFile != null) {
                            AnimatedArtworkVideo(
                                file = animatedFile,
                                isPlaying = isPlaying,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    // Smoothly crossfaded optical blur melt over the seam (28..100%):
                    // Samples animated cover keyframes when animated art is active (and crossfades if
                    // the animated scene shifts colors), or static art whenever it changes/upgrades.
                    AnimatedSeamBackdrop(
                        animatedFrames = if (animatedFile != null) ui.animatedBackdropFrames else emptyList(),
                        loopDurationMs = ui.animatedLoopDurationMs,
                        fallbackArt = ui.displayArt ?: ui.blurredBg,
                        isPlaying = isPlaying && !settings.liteVisualsEnabled,
                        dimAlpha = (settings.bgDimAlpha * 0.58f).coerceIn(0.26f, 0.54f),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.80f),
                    )

                    // Far-left cutout-safe vertical volume rail
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(240, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(160, easing = AppleFluidEasing)),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .displayCutoutPadding()
                            .padding(start = 14.dp, top = 28.dp, bottom = 28.dp),
                    ) {
                        VerticalVolumeRail(
                            serverVolume = ui.volume,
                            isMuted = ui.isMuted,
                            accentColor = accentColor,
                            onVolume = onVolume,
                            onToggleMute = onToggleMute,
                            modifier = Modifier.fillMaxHeight(0.76f),
                        )
                    }

                    // Right side: big StandBy clock + date + metadata + controls (50..100%)
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .fillMaxWidth(0.50f)
                            .padding(start = 12.dp, end = 28.dp, top = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = clockStr,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = if (isPosterMode) 76.sp else 58.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = (-2.0).sp,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = dateStr.uppercase(Locale.getDefault()),
                            color = accentColor.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 1.6.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                        TrackMetadata(
                            ui.track,
                            large = false,
                            showSource = settings.showSourceLabel,
                            showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled,
                            isPlaying = isPlaying,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AnimatedVisibility(
                            visible = !isPosterMode,
                            enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandVertically(),
                            exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                                Spacer(Modifier.height(10.dp))
                                TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                            }
                        }
                    }
                }
            } else {
            val baseArt = minOf(maxHeight * 0.78f, maxWidth * 0.38f)
            val targetArtSize = (baseArt * settings.artSizeScale).coerceIn(110.dp, minOf(maxHeight * 0.94f, maxWidth * 0.54f))
            val artSize by animateDpAsState(targetArtSize, tween(360, easing = AppleFluidEasing), label = "l1_clock_art")
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                AnimatedVisibility(
                    visible = !isPosterMode,
                    enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandHorizontally(),
                    exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkHorizontally(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VerticalVolumeRail(ui.volume, ui.isMuted, accentColor, onVolume, onToggleMute, Modifier.height(artSize * 0.90f))
                        Spacer(Modifier.width(16.dp))
                    }
                }

                ArtworkCard(
                    bitmap = ui.displayArt,
                    animatedFile = animatedFile,
                    animatedPosterFrame = ui.animatedPosterFrame,
                    trackKey = ui.track?.id ?: "",
                    isPlaying = isPlaying,
                    cornerDp = settings.artCornerDp,
                    coverStyle = settings.coverStyle,
                    accentColor = accentColor,
                    slideDirection = slideDirection,
                    gesturesEnabled = settings.artworkGesturesEnabled,
                    posterEnabled = settings.posterModeEnabled,
                    doubleTapSeekEnabled = settings.doubleTapSeekEnabled,
                    seekStepSec = settings.doubleTapSeekSec,
                    onSingleTap = onTogglePoster,
                    onDoubleTapPlayPause = onPlayPause,
                    onSeekRelative = onSeekRelative,
                    onSwipeNext = onNext,
                    onSwipePrev = onPrev,
                    modifier = Modifier.size(artSize),
                )

                Spacer(Modifier.width(28.dp))

                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = clockStr,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = if (isPosterMode) 76.sp else 58.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (-2.0).sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = dateStr.uppercase(Locale.getDefault()),
                        color = accentColor.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 1.6.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.fillMaxWidth())

                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandVertically(),
                        exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                            LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                            Spacer(Modifier.height(10.dp))
                            TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                        }
                    }
                }
            }
            }
        } else {
            val artSize = minOf(maxWidth * 0.62f, maxHeight * 0.32f).coerceAtLeast(120.dp)
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = clockStr,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 68.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (-2.0).sp,
                    )
                    Text(
                        text = dateStr.uppercase(Locale.getDefault()),
                        color = accentColor.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 1.6.sp,
                    )
                }
                ArtworkCard(
                    bitmap = ui.displayArt,
                    animatedFile = animatedFile,
                    animatedPosterFrame = ui.animatedPosterFrame,
                    trackKey = ui.track?.id ?: "",
                    isPlaying = isPlaying,
                    cornerDp = settings.artCornerDp,
                    coverStyle = settings.coverStyle,
                    accentColor = accentColor,
                    slideDirection = slideDirection,
                    gesturesEnabled = settings.artworkGesturesEnabled,
                    posterEnabled = settings.posterModeEnabled,
                    doubleTapSeekEnabled = settings.doubleTapSeekEnabled,
                    seekStepSec = settings.doubleTapSeekSec,
                    onSingleTap = onTogglePoster,
                    onDoubleTapPlayPause = onPlayPause,
                    onSeekRelative = onSeekRelative,
                    onSwipeNext = onNext,
                    onSwipePrev = onPrev,
                    modifier = Modifier.size(artSize),
                )
                TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.fillMaxWidth())
                AnimatedVisibility(
                    visible = !isPosterMode,
                    enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandVertically(),
                    exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                        Spacer(Modifier.height(12.dp))
                        TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                    }
                }
            }
        }
    }
}

// =========================================================================
// LAYOUT 5: CENTER HERO SHOWCASE (Ideal for Vinyl & Animated Apple Music Art)
// =========================================================================
@Composable
private fun CenterShowcaseLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    animatedFile: File?,
    livePosMs: Long,
    accentColor: Color,
    slideDirection: Int,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleRemaining: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val targetArtSize = if (isLandscape) {
            if (isPosterMode) (maxHeight * 0.68f).coerceAtLeast(120.dp)
            else (maxHeight * 0.50f).coerceAtLeast(110.dp)
        } else {
            minOf(maxWidth * 0.78f, maxHeight * 0.44f).coerceAtLeast(140.dp)
        }
        val artSize by animateDpAsState(targetArtSize, tween(360, easing = AppleFluidEasing), label = "l5_art")
        val railHeight = (maxHeight * 0.65f).coerceAtLeast(120.dp)

        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = !isPosterMode,
                enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandHorizontally(),
                exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkHorizontally(),
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                VerticalVolumeRail(
                    ui.volume, ui.isMuted, accentColor, onVolume, onToggleMute,
                    Modifier.height(railHeight),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isLandscape) 48.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                ArtworkCard(
                    bitmap = ui.displayArt,
                    animatedFile = animatedFile,
                    animatedPosterFrame = ui.animatedPosterFrame,
                    trackKey = ui.track?.id ?: "",
                    isPlaying = isPlaying,
                    cornerDp = settings.artCornerDp,
                    coverStyle = settings.coverStyle,
                    accentColor = accentColor,
                    slideDirection = slideDirection,
                    gesturesEnabled = settings.artworkGesturesEnabled,
                    posterEnabled = settings.posterModeEnabled,
                    doubleTapSeekEnabled = settings.doubleTapSeekEnabled,
                    seekStepSec = settings.doubleTapSeekSec,
                    onSingleTap = onTogglePoster,
                    onDoubleTapPlayPause = onPlayPause,
                    onSeekRelative = onSeekRelative,
                    onSwipeNext = onNext,
                    onSwipePrev = onPrev,
                    modifier = Modifier.size(artSize),
                )
                Spacer(Modifier.height(12.dp))
                TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.widthIn(max = 460.dp))

                AnimatedVisibility(
                    visible = !isPosterMode,
                    enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandVertically(),
                    exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(),
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
                        Spacer(Modifier.height(8.dp))
                        TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                    }
                }
            }
        }
    }
}

// =========================================================================
// LAYOUT 4: PURE TYPOGRAPHY STAGE (Links, Editorial, Collage & Flight — Zero MV/Video!)
// =========================================================================
@Composable
private fun TypographyPosterLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    dockHudVisible: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    livePosMsState: State<Long>,
    accentColor: Color,
    onTogglePoster: () -> Unit,
    onWakeDockHud: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleRemaining: () -> Unit,
) {
    val trackTitle = ui.track?.title.orEmpty()
    val trackArtist = ui.track?.artist.orEmpty()
    val activeTypoMode = if (settings.cinemaAnimMode in listOf("editorial", "collage", "flight", "studio", "cutout")) {
        settings.cinemaAnimMode
    } else {
        "editorial"
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    val showHud = !isPosterMode && controlsVisible

    // Auto-hide seekbar & transport controls after 5s of inactivity while playing
    LaunchedEffect(controlsVisible, interactionNonce, isPlaying, isPosterMode) {
        if (!controlsVisible || isPosterMode || !isPlaying) return@LaunchedEffect
        delay(5_000L)
        controlsVisible = false
    }

    val bumpControls: () -> Unit = {
        controlsVisible = true
        interactionNonce++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Pure Full-Bleed Colorful Typography Stage (Links, Editorial, Collage, Flight, Studio)
        SolenneKineticStageRouter(
            lyrics = ui.lyrics,
            isLoading = ui.lyricsLoading,
            hasTrack = ui.track != null,
            livePosMs = 0L,
            livePosMsProvider = { adjustPosForSponsorBlock(livePosMsState.value, ui.sponsorBlockSegments) },
            settings = settings,
            accentColor = accentColor,
            overVideo = false,
            onTapStage = {
                if (isPosterMode) {
                    onTogglePoster()
                    bumpControls()
                } else if (!dockHudVisible || !controlsVisible) {
                    bumpControls()
                    onWakeDockHud()
                } else {
                    controlsVisible = false
                }
            },
            artworkBitmap = ui.displayArt ?: ui.blurredBg,
            trackArtist = trackArtist,
            trackTitle = trackTitle,
            isPlaying = isPlaying,
            forcedMode = activeTypoMode,
            modifier = Modifier.fillMaxSize(),
        )

        // Minimal Top HUD (Auto-hides after 5s while playing or in Poster Mode)
        androidx.compose.animation.AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(tween(240, easing = AppleFluidEasing)),
            exit = fadeOut(tween(260, easing = AppleFluidEasing)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 18.dp, end = 128.dp, top = 12.dp),
        ) {
            Text(
                text = if (trackTitle.isNotBlank()) "$trackTitle · $trackArtist" else "Typography",
                color = Color.White.copy(alpha = 0.90f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Compact Bottom Transport HUD (Auto-hides after 5s while playing or in Poster Mode)
        androidx.compose.animation.AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(tween(240, easing = AppleFluidEasing)) + slideInVertically(tween(280, easing = AppleFluidEasing)) { it / 2 },
            exit = fadeOut(tween(240, easing = AppleFluidEasing)) + slideOutVertically(tween(280, easing = AppleFluidEasing)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 10.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LiveSeekBarSection(
                        livePosMsState = livePosMsState,
                        durationMs = ui.track?.durationMs ?: 0L,
                        showRemaining = settings.showRemainingTime,
                        onToggleRemaining = { bumpControls(); onToggleRemaining() },
                        onSeek = { pos -> bumpControls(); onSeek(pos) },
                    )
                    Spacer(Modifier.height(6.dp))
                    TransportRow(
                        isPlaying = isPlaying,
                        shuffle = ui.playback.shuffle,
                        repeat = ui.playback.repeat,
                        showShuffleRepeat = settings.showShuffleRepeat,
                        accentColor = accentColor,
                        onPrev = { bumpControls(); onPrev() },
                        onPlayPause = { bumpControls(); onPlayPause() },
                        onNext = { bumpControls(); onNext() },
                        onToggleShuffle = { bumpControls(); onToggleShuffle() },
                        onCycleRepeat = { bumpControls(); onCycleRepeat() },
                        compact = true,
                    )
                }
            }
        }
    }
}

// =========================================================================
// LAYOUT 5: DEDICATED MUSIC VIDEO STAGE (MV + Flow / Links / Clean Video)
// =========================================================================
@Composable
private fun MusicVideoLyricsLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    animatedFile: File?,
    livePosMsState: State<Long>,
    accentColor: Color,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleRemaining: () -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
) {
    val activeMvMode = if (settings.mvAnimMode in listOf("flow", "off")) settings.mvAnimMode else "flow"
    val trackTitle = ui.track?.title.orEmpty()
    val trackArtist = ui.track?.artist.orEmpty()
    val trackKey = "$trackArtist|$trackTitle"

    var candidates by remember(trackKey) {
        mutableStateOf(SolenneMusicVideoMatcher.getCachedVideos(trackTitle, trackArtist))
    }
    var selectedIdx by remember(trackKey) { mutableIntStateOf(0) }
    var reloadNonce by remember(trackKey, selectedIdx) { mutableIntStateOf(0) }
    var videoReady by remember(trackKey, selectedIdx, reloadNonce) { mutableStateOf(false) }
    val activeVideo = candidates.getOrNull(selectedIdx)
    var sponsorSegments by remember(trackKey, activeVideo?.videoId) {
        mutableStateOf(
            activeVideo?.videoId?.let { SolenneMusicVideoMatcher.getCachedSponsorSegments(it) }.orEmpty()
        )
    }

    LaunchedEffect(trackKey) {
        if (trackTitle.isBlank()) {
            candidates = emptyList()
            return@LaunchedEffect
        }
        if (candidates.isEmpty()) {
            candidates = SolenneMusicVideoMatcher.findOfficialVideos(trackTitle, trackArtist)
            selectedIdx = 0
        }
    }

    LaunchedEffect(activeVideo?.videoId) {
        val vid = activeVideo?.videoId
        if (vid.isNullOrBlank()) {
            sponsorSegments = emptyList()
            return@LaunchedEffect
        }
        val cached = SolenneMusicVideoMatcher.getCachedSponsorSegments(vid)
        sponsorSegments = cached ?: SolenneMusicVideoMatcher.fetchSponsorSkipSegments(vid)
    }

    // Opaque Album Cover Curtain sits ON TOP of the always-active WebView (alpha = 1f)
    // so Android 14 NEVER suspends video decoding, while hiding 100% of YouTube's loading/controls!
    val context = LocalContext.current
    var localVideoFile by remember(activeVideo?.videoId) {
        mutableStateOf(activeVideo?.videoId?.let { SolenneOnPhoneVideoDownloader.getCachedVideo(context, it) })
    }
    var phoneFetchAttempted by remember(activeVideo?.videoId) {
        mutableStateOf(localVideoFile != null)
    }

    LaunchedEffect(activeVideo?.videoId) {
        val vid = activeVideo?.videoId ?: return@LaunchedEffect
        if (localVideoFile != null) {
            phoneFetchAttempted = true
            return@LaunchedEffect
        }
        val fetched = SolenneOnPhoneVideoDownloader.ensureVideoCached(context, vid)
        localVideoFile = fetched
        phoneFetchAttempted = true
    }

    val usingLocalNative = localVideoFile != null
    val showLiveVideo = activeVideo != null && videoReady && (usingLocalNative || isPlaying)
    val curtainAlpha by animateFloatAsState(
        targetValue = if (showLiveVideo) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (showLiveVideo) (if (usingLocalNative) 520 else 900) else 280,
            easing = FastOutSlowInEasing,
        ),
        label = "mv_album_curtain",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // 1. BOTTOM LAYER: 100% On-Phone Native Hardware MP4 Player
        if (activeVideo != null) {
            val cachedMp4 = localVideoFile
            if (cachedMp4 != null) {
                key("local_${cachedMp4.absolutePath}") {
                    SolenneLocalFileVideoPlayer(
                        videoFile = cachedMp4,
                        isPlaying = isPlaying,
                        livePosMs = adjustPosForSponsorBlock(livePosMsState.value, ui.sponsorBlockSegments),
                        sponsorSegments = sponsorSegments,
                        onVideoReady = { videoReady = true },
                        onVideoError = {
                            videoReady = false
                            runCatching { cachedMp4.delete() }
                            localVideoFile = null
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (phoneFetchAttempted) {
                key("${activeVideo.videoId}_$reloadNonce") {
                    YouTubeEmbedFallbackPlayer(
                        videoId = activeVideo.videoId,
                        isPlaying = isPlaying,
                        livePosMs = adjustPosForSponsorBlock(livePosMsState.value, ui.sponsorBlockSegments),
                        sponsorSegments = sponsorSegments,
                        onVideoReady = { videoReady = true },
                        onVideoPaused = { videoReady = false },
                        onVideoStalled = {
                            videoReady = false
                            if (reloadNonce < 2) {
                                reloadNonce++
                            } else if (selectedIdx + 1 < candidates.size) {
                                selectedIdx++
                            } else {
                                candidates = emptyList()
                            }
                        },
                        onVideoError = {
                            videoReady = false
                            if (selectedIdx + 1 < candidates.size) {
                                selectedIdx++
                            } else {
                                candidates = emptyList()
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // 2. OPAQUE ALBUM-COVER CURTAIN (while MV loads or when unavailable)
        if (curtainAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(curtainAlpha)
                    .background(Color.Black),
            ) {
                Crossfade(
                    targetState = ui.displayArt ?: ui.blurredBg,
                    animationSpec = tween(durationMillis = 480, easing = AppleFluidEasing),
                    label = "mv_curtain_art",
                    modifier = Modifier.fillMaxSize(),
                ) { bmp ->
                    if (!settings.liteVisualsEnabled) {
                        SolenneAmbientMeshBackground(
                            artworkBitmap = ui.blurredBg ?: bmp,
                            accentColor = accentColor,
                            dimAlpha = (settings.bgDimAlpha * 0.85f).coerceIn(0.32f, 0.78f),
                            isPlaying = isPlaying,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.04f
                                    scaleY = 1.04f
                                },
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A0D)))
                    }
                }

                // Full-bleed Animated Album Art when the track has NO MV (exclusive Snapdragon 439 decoder)
                if (animatedFile != null && activeVideo == null) {
                    AnimatedArtworkVideo(
                        file = animatedFile,
                        isPlaying = isPlaying,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // 3. Cinema contrast scrim for razor-sharp typography legibility (lighter when overlay is Off)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = if (activeMvMode == "off") {
                            listOf(
                                Color.Black.copy(alpha = 0.22f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.36f),
                            )
                        } else {
                            listOf(
                                Color.Black.copy(alpha = 0.36f),
                                Color.Black.copy(alpha = 0.20f),
                                Color.Black.copy(alpha = 0.58f),
                            )
                        }
                    )
                )
        )

        // 4. MV Kinetic Overlay (Flow, Links, or Off for pure unobstructed MV)
        if (activeMvMode != "off") {
            SolenneKineticStageRouter(
                lyrics = ui.lyrics,
                isLoading = ui.lyricsLoading,
                hasTrack = ui.track != null,
                livePosMs = adjustPosForSponsorBlock(livePosMsState.value, ui.sponsorBlockSegments),
                settings = settings,
                accentColor = accentColor,
                overVideo = true,
                onTapStage = onTogglePoster,
                artworkBitmap = ui.displayArt ?: ui.blurredBg,
                trackArtist = trackArtist,
                trackTitle = trackTitle,
                isPlaying = isPlaying,
                forcedMode = activeMvMode,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (isPosterMode) 10.dp else 46.dp,
                        bottom = if (isPosterMode) 12.dp else 90.dp,
                    ),
            )
        } else {
            val curTogglePoster by rememberUpdatedState(onTogglePoster)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { curTogglePoster() })
                    },
            )
        }

        // 5. Ultra-clean Minimal Top HUD (Hidden in Poster Mode)
        androidx.compose.animation.AnimatedVisibility(
            visible = !isPosterMode,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 18.dp, end = 128.dp, top = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (trackTitle.isNotBlank()) "$trackTitle · $trackArtist" else "Music Video",
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (showLiveVideo && candidates.size > 1) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                videoReady = false
                                selectedIdx = (selectedIdx + 1) % candidates.size
                            }
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "${selectedIdx + 1}/${candidates.size} ↻",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // 6. Compact Bottom Transport HUD (Hidden in Poster Mode)
        androidx.compose.animation.AnimatedVisibility(
            visible = !isPosterMode,
            enter = fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 3 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 3 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 10.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LiveSeekBarSection(livePosMsState, ui.track?.durationMs ?: 0L, settings.showRemainingTime, onToggleRemaining, onSeek)
                    Spacer(Modifier.height(6.dp))
                    TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                }
            }
        }
    }
}

// LAYOUT 6: FULL-BLEED CINEMA POSTER (Edge-to-Edge Art/Video + Floating Glass HUD)
// =========================================================================
@Composable
private fun CinemaPosterLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    animatedFile: File?,
    livePosMs: Long,
    accentColor: Color,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onToggleRemaining: () -> Unit,
) {
    // Current synced lyric snippet (+ optional romanized subtitle) for Cinema HUD
    val currentLyricPair = remember(ui.lyrics, livePosMs, settings.lyricsOffsetMs, settings.lyricsRomanizedMode) {
        val synced = ui.lyrics?.synced.orEmpty()
        if (synced.isEmpty()) null
        else {
            val active = synced.lastOrNull { it.timeMs <= livePosMs + settings.lyricsOffsetMs }
            if (active == null) null
            else {
                val rom = if (settings.lyricsRomanizedMode == "off") null
                else active.romanized?.takeIf { it.isNotBlank() } ?: LyricsTransliterator.romanizeIfNeeded(active.text)
                when {
                    settings.lyricsRomanizedMode == "replace" && !rom.isNullOrBlank() -> rom to null
                    settings.lyricsRomanizedMode == "below" && !rom.isNullOrBlank() -> active.text to rom
                    else -> active.text to null
                }
            }
        }
    }

    var cinemaHudToken by remember { mutableIntStateOf(0) }
    var cinemaHudMode by remember { mutableIntStateOf(0) } // -1 = -10s, 0 = play/pause, 1 = +10s
    var cinemaHudPlaying by remember { mutableStateOf(isPlaying) }
    var showCinemaHud by remember { mutableStateOf(false) }
    LaunchedEffect(cinemaHudToken) {
        if (cinemaHudToken > 0) {
            showCinemaHud = true
            delay(500L)
            showCinemaHud = false
        }
    }
    val curTogglePoster by rememberUpdatedState(onTogglePoster)
    val curCinemaPlayPause by rememberUpdatedState(onPlayPause)
    val curCinemaSeekRel by rememberUpdatedState(onSeekRelative)
    val curCinemaIsPlaying by rememberUpdatedState(isPlaying)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(settings.posterModeEnabled, settings.artworkGesturesEnabled, settings.doubleTapSeekEnabled, settings.doubleTapSeekSec) {
                detectTapGestures(
                    onTap = { curTogglePoster() },
                    onDoubleTap = if (settings.artworkGesturesEnabled || settings.doubleTapSeekEnabled) {
                        { offset ->
                            val fracX = if (size.width > 0) offset.x / size.width.toFloat() else 0.5f
                            val stepMs = settings.doubleTapSeekSec.coerceIn(5, 30) * 1000L
                            when {
                                settings.doubleTapSeekEnabled && fracX < 0.32f -> {
                                    cinemaHudMode = -1
                                    cinemaHudToken++
                                    curCinemaSeekRel(-stepMs)
                                }
                                settings.doubleTapSeekEnabled && fracX > 0.68f -> {
                                    cinemaHudMode = 1
                                    cinemaHudToken++
                                    curCinemaSeekRel(stepMs)
                                }
                                settings.artworkGesturesEnabled -> {
                                    cinemaHudMode = 0
                                    cinemaHudPlaying = !curCinemaIsPlaying
                                    cinemaHudToken++
                                    curCinemaPlayPause()
                                }
                            }
                        }
                    } else null,
                )
            },
    ) {
        // Full-bleed edge-to-edge cover (uses animated poster frame when motion cover is active so layout swipes never flash static art)
        Crossfade(
            targetState = if (animatedFile != null) (ui.animatedPosterFrame ?: ui.displayArt) else ui.displayArt,
            animationSpec = tween(durationMillis = 520, easing = AppleFluidEasing),
            label = "cinema_art",
            modifier = Modifier.fillMaxSize(),
        ) { bmp ->
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0E0E10)))
            }
        }

        // Full-bleed animated Apple Music motion cover when available
        if (animatedFile != null) {
            AnimatedArtworkVideo(
                file = animatedFile,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Soft cinema vignette gradient for crisp legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.25f),
                        0.45f to Color.Black.copy(alpha = 0.12f),
                        0.78f to Color.Black.copy(alpha = 0.72f),
                        1f to Color.Black.copy(alpha = 0.92f),
                    ),
                ),
        )

        // Kinetic Typography overlay over Cinema Poster when Typography mode is selected
        if (false) {
            SolenneKineticStageRouter(
                lyrics = ui.lyrics,
                isLoading = ui.lyricsLoading,
                hasTrack = ui.track != null,
                livePosMs = livePosMs,
                settings = settings,
                accentColor = accentColor,
                overVideo = true,
                onTapStage = onTogglePoster,
                            artworkBitmap = ui.displayArt ?: ui.blurredBg,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = 24.dp,
                        bottom = if (isPosterMode) 82.dp else 156.dp,
                    ),
            )
        }

        // Bottom centered Cinema overlay
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = if (isLandscape) 32.dp else 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (settings.lyricsAnimMode != "typography" && settings.lyricsAnimMode != "links" && currentLyricPair != null && currentLyricPair.first.isNotBlank()) {
                AnimatedContent(
                    targetState = currentLyricPair,
                    contentAlignment = Alignment.Center,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                    label = "cinema_lyric",
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) { (line, romSub) ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = line,
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!romSub.isNullOrBlank()) {
                            Text(
                                text = romSub,
                                color = Color.White.copy(alpha = 0.58f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            )
                        }
                    }
                }
            }

            TrackMetadata(ui.track, large = true, showSource = settings.showSourceLabel, showVisualizer = settings.audioVisualizerEnabled && !settings.liteVisualsEnabled, isPlaying = isPlaying, modifier = Modifier.fillMaxWidth())

            AnimatedVisibility(
                visible = !isPosterMode,
                enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandVertically(),
                exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
                    Spacer(Modifier.height(10.dp))
                    TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                }
            }
        }

        // Double-tap seek / play-pause HUD feedback in Cinema Mode
        androidx.compose.animation.AnimatedVisibility(
            visible = showCinemaHud,
            enter = fadeIn(tween(140, easing = AppleFluidEasing)) + scaleIn(initialScale = 0.84f, animationSpec = tween(180, easing = AppleFluidEasing)),
            exit = fadeOut(tween(240, easing = AppleFluidEasing)) + scaleOut(targetScale = 1.06f, animationSpec = tween(240, easing = AppleFluidEasing)),
            modifier = Modifier.align(
                when (cinemaHudMode) {
                    -1 -> Alignment.CenterStart
                    1 -> Alignment.CenterEnd
                    else -> Alignment.Center
                },
            ).padding(horizontal = 44.dp),
        ) {
            if (cinemaHudMode == 0) {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (cinemaHudPlaying) SolenneIcons.Play else SolenneIcons.Pause,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.60f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (cinemaHudMode < 0) "-${settings.doubleTapSeekSec}s" else "+${settings.doubleTapSeekSec}s",
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                    )
                }
            }
        }
    }
}


// =========================================================================
// SHARED UI BUILDING BLOCKS
// =========================================================================

@Composable
private fun FrostedGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    topAlpha: Float = 0.16f,
    bottomAlpha: Float = 0.06f,
    tintColor: Color = Color.White,
    pressedScale: Float = 0.90f,
    nudgeX: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    PressScaleButton(
        onClick = onClick,
        pressedScale = pressedScale,
        nudgeX = nudgeX,
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(tintColor.copy(alpha = topAlpha), tintColor.copy(alpha = bottomAlpha)),
                ),
            )
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.09f)),
                ),
                shape = shape,
            ),
        content = content,
    )
}

@Composable
private fun PlainStandByClock(sizeSp: Int, use24Hour: Boolean = false) {
    var timeText by remember { mutableStateOf("") }
    LaunchedEffect(use24Hour) {
        val fmt = SimpleDateFormat(if (use24Hour) "HH:mm" else "h:mm", Locale.getDefault())
        while (true) {
            timeText = fmt.format(Date())
            delay(10_000L)
        }
    }
    Text(
        text = timeText,
        style = TextStyle(fontFeatureSettings = "tnum"),
        color = Color.White.copy(alpha = 0.88f),
        fontSize = sizeSp.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.5).sp,
    )
}

@Composable
private fun PosterLeftEdgeVolumeOverlay(
    currentVolume: Int,
    isMuted: Boolean,
    accentColor: Color,
    onVolumeChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isDragging by remember { mutableStateOf(false) }
    var showHud by remember { mutableStateOf(false) }
    var dragVolFloat by remember { mutableFloatStateOf(currentVolume.toFloat()) }
    var hudHideTick by remember { mutableIntStateOf(0) }

    val curVolume by rememberUpdatedState(currentVolume)
    val curOnVol by rememberUpdatedState(onVolumeChange)

    LaunchedEffect(currentVolume) {
        if (!isDragging) dragVolFloat = currentVolume.toFloat()
    }

    LaunchedEffect(hudHideTick, isDragging) {
        if (isDragging) {
            showHud = true
        } else if (showHud) {
            delay(1100L)
            showHud = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(38.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = {
                        isDragging = true
                        showHud = true
                        dragVolFloat = curVolume.toFloat()
                    },
                    onDragEnd = {
                        isDragging = false
                        hudHideTick++
                    },
                    onDragCancel = {
                        isDragging = false
                        hudHideTick++
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val trackPx = (size.height * 0.62f).coerceAtLeast(160f)
                        val deltaPct = (-dragAmount / trackPx) * 100f
                        dragVolFloat = (dragVolFloat + deltaPct).coerceIn(0f, 100f)
                        val target = dragVolFloat.toInt().coerceIn(0, 100)
                        if (target != curVolume) {
                            curOnVol(target)
                        }
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(tween(180, easing = AppleFluidEasing)) +
                scaleIn(initialScale = 0.92f, animationSpec = tween(220, easing = AppleFluidEasing)),
            exit = fadeOut(tween(260, easing = AppleFluidEasing)),
            modifier = Modifier
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .padding(start = 14.dp),
        ) {
            val shownPct = if (isDragging) dragVolFloat.toInt().coerceIn(0, 100) else currentVolume.coerceIn(0, 100)
            val fillFrac = if (isMuted && !isDragging) 0f else (shownPct / 100f).coerceIn(0f, 1f)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(9.dp)
                        .height(128.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fillFrac)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.78f)),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "$shownPct",
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun PosterRightEdgeBrightnessOverlay(
    currentBrightness: Float,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isDragging by remember { mutableStateOf(false) }
    var showHud by remember { mutableStateOf(false) }
    var dragLevel by remember { mutableFloatStateOf(currentBrightness.coerceIn(0.02f, 1.0f)) }
    var hudHideTick by remember { mutableIntStateOf(0) }

    val curBrightness by rememberUpdatedState(currentBrightness)
    val curOnBrightness by rememberUpdatedState(onBrightnessChange)

    LaunchedEffect(currentBrightness) {
        if (!isDragging) dragLevel = currentBrightness.coerceIn(0.02f, 1.0f)
    }

    LaunchedEffect(hudHideTick, isDragging) {
        if (isDragging) {
            showHud = true
        } else if (showHud) {
            delay(1100L)
            showHud = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(38.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = {
                        isDragging = true
                        showHud = true
                        dragLevel = curBrightness.coerceIn(0.02f, 1.0f)
                    },
                    onDragEnd = {
                        isDragging = false
                        hudHideTick++
                    },
                    onDragCancel = {
                        isDragging = false
                        hudHideTick++
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val trackPx = (size.height * 0.62f).coerceAtLeast(160f)
                        val delta = -dragAmount / trackPx
                        dragLevel = (dragLevel + delta).coerceIn(0.02f, 1.0f)
                        curOnBrightness(dragLevel)
                    },
                )
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(tween(180, easing = AppleFluidEasing)) +
                scaleIn(initialScale = 0.92f, animationSpec = tween(220, easing = AppleFluidEasing)),
            exit = fadeOut(tween(260, easing = AppleFluidEasing)),
            modifier = Modifier
                .wrapContentWidth(align = Alignment.End, unbounded = true)
                .padding(end = 14.dp),
        ) {
            val shownFrac = if (isDragging) dragLevel else currentBrightness.coerceIn(0.02f, 1.0f)
            val shownPct = (shownFrac * 100f).toInt().coerceIn(2, 100)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(9.dp)
                        .height(128.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(shownFrac.coerceIn(0.02f, 1f))
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.78f)),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "$shownPct%",
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
internal fun LiveSeekBarSection(
    livePosMsState: State<Long>,
    durationMs: Long,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val safeDur = durationMs.coerceAtLeast(1L)

    // Recompose timestamp text at most 1x/second (never 60x/second!)
    val shownSec by remember(durationMs, isDragging, dragFraction) {
        derivedStateOf {
            val ms = if (isDragging) (dragFraction * safeDur).toLong() else livePosMsState.value
            (ms / 1000L).coerceAtLeast(0L)
        }
    }
    val shownMs = shownSec * 1000L
    val rightText = if (showRemaining && durationMs > 0L) {
        "-${formatMs((durationMs - shownMs).coerceAtLeast(0L))}"
    } else formatMs(durationMs)

    Column(modifier = Modifier.fillMaxWidth()) {
        LiveSolenneScrubber(
            progressProvider = { (livePosMsState.value.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f) },
            onDragChange = { f ->
                if (durationMs > 0L) {
                    isDragging = true
                    dragFraction = f
                }
            },
            onDragFinished = { f ->
                if (durationMs > 0L) onSeek((f * safeDur).toLong())
                isDragging = false
            },
            activeColor = Color.White.copy(alpha = 0.62f),
            trackColor = Color.White.copy(alpha = 0.22f),
            idleHeight = 7.dp,
            activeHeight = 11.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().offset(y = (-3).dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                formatMs(shownMs),
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
            )
            Text(
                rightText,
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleRemaining,
                ),
            )
        }
    }
}

@Composable
internal fun SeekBarSection(
    livePosMs: Long,
    durationMs: Long,
    accentColor: Color,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val safeDur = durationMs.coerceAtLeast(1L)
    val frac = if (isDragging) dragFraction else (livePosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
    val shownMs = if (isDragging) (dragFraction * safeDur).toLong() else livePosMs
    val rightText = if (showRemaining && durationMs > 0L) {
        "-${formatMs((durationMs - shownMs).coerceAtLeast(0L))}"
    } else formatMs(durationMs)

    Column(modifier = Modifier.fillMaxWidth()) {
        SolenneScrubber(
            value = frac,
            onValueChange = {
                if (durationMs > 0L) {
                    isDragging = true
                    dragFraction = it
                }
            },
            onValueChangeFinished = {
                if (durationMs > 0L) onSeek((dragFraction * safeDur).toLong())
                isDragging = false
            },
            activeColor = Color.White.copy(alpha = 0.62f),
            trackColor = Color.White.copy(alpha = 0.22f),
            idleHeight = 7.dp,
            activeHeight = 11.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().offset(y = (-3).dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                formatMs(shownMs),
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.54f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
            )
            Text(
                rightText,
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.54f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleRemaining,
                ),
            )
        }
    }
}

@Composable
private fun VerticalVolumeRail(
    serverVolume: Int,
    isMuted: Boolean,
    accentColor: Color,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var localVol by remember { mutableFloatStateOf(serverVolume / 100f) }
    var isDragging by remember { mutableStateOf(false) }
    var ignoreEchoUntil by remember { mutableLongStateOf(0L) }
    var lastSentAt by remember { mutableLongStateOf(0L) }
    var lastSentPct by remember { mutableIntStateOf(-1) }

    LaunchedEffect(serverVolume) {
        if (!isDragging && SystemClock.uptimeMillis() > ignoreEchoUntil) {
            localVol = (serverVolume / 100f).coerceIn(0f, 1f)
        }
    }

    val effectiveMuted = isMuted || (localVol * 100f).toInt() == 0
    val iconTint by animateColorAsState(
        targetValue = if (effectiveMuted) Color.White.copy(alpha = 0.36f) else Color.White.copy(alpha = 0.84f),
        animationSpec = tween(200, easing = AppleFluidEasing),
        label = "v_vol_tint",
    )

    Column(
        modifier = modifier.width(30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SolenneVerticalScrubber(
            value = if (isMuted) 0f else localVol,
            onValueChange = { frac ->
                isDragging = true
                localVol = frac
                val pct = (frac * 100f).toInt().coerceIn(0, 100)
                val now = SystemClock.uptimeMillis()
                if (pct != lastSentPct && now - lastSentAt >= 60L) {
                    lastSentAt = now
                    lastSentPct = pct
                    onVolume(pct)
                }
            },
            onValueChangeFinished = {
                val pct = (localVol * 100f).toInt().coerceIn(0, 100)
                lastSentPct = pct
                onVolume(pct)
                ignoreEchoUntil = SystemClock.uptimeMillis() + 350L
                isDragging = false
            },
            activeColor = if (isMuted) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.62f),
            trackColor = Color.White.copy(alpha = 0.22f),
            idleWidth = 7.dp,
            activeWidth = 11.dp,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.height(10.dp))
        PressScaleButton(
            onClick = onToggleMute,
            pressedScale = 0.84f,
            modifier = Modifier.size(28.dp),
        ) {
            AnimatedContent(
                targetState = effectiveMuted,
                transitionSpec = {
                    (scaleIn(initialScale = 0.80f, animationSpec = tween(180, easing = AppleFluidEasing)) +
                        fadeIn(tween(160, easing = AppleFluidEasing))) togetherWith
                        (scaleOut(targetScale = 0.80f, animationSpec = tween(130)) + fadeOut(tween(130)))
                },
                label = "v_vol_icon",
            ) { muted ->
                Icon(
                    imageVector = if (muted) SolenneIcons.VolumeOff else SolenneIcons.VolumeUp,
                    contentDescription = "Mute",
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun IosMusicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pressedScale: Float = 0.84f,
    nudgeX: Dp = 0.dp,
    activePill: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
        label = "ios_btn_scale",
    )
    val pressHaloAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.15f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 80 else 220, easing = AppleFluidEasing),
        label = "ios_btn_halo",
    )
    val tx by animateDpAsState(
        targetValue = if (isPressed) nudgeX else 0.dp,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 540f),
        label = "ios_btn_nudge",
    )
    val pillAlpha by animateFloatAsState(
        targetValue = if (activePill) 0.16f else 0f,
        animationSpec = tween(durationMillis = 200, easing = AppleFluidEasing),
        label = "ios_btn_pill",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = tx.toPx()
            }
            .clip(if (activePill) RoundedCornerShape(10.dp) else CircleShape)
            .background(
                when {
                    pressHaloAlpha > 0.005f -> Color.White.copy(alpha = maxOf(pressHaloAlpha, pillAlpha))
                    pillAlpha > 0.005f -> Color.White.copy(alpha = pillAlpha)
                    else -> Color.Transparent
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
internal fun TransportRow(
    isPlaying: Boolean,
    shuffle: Boolean,
    repeat: String,
    showShuffleRepeat: Boolean,
    accentColor: Color,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    compact: Boolean,
) {
    val repeatActive = repeat == "list" || repeat == "track" || repeat == "all" || repeat == "one"
    val isRepeatOne = repeat == "track" || repeat == "one"
    val shuffleTint by animateColorAsState(
        targetValue = if (shuffle) Color.White else Color.White.copy(alpha = 0.44f),
        animationSpec = tween(200, easing = AppleFluidEasing),
        label = "shuffle_tint",
    )
    val repeatTint by animateColorAsState(
        targetValue = if (repeatActive) Color.White else Color.White.copy(alpha = 0.44f),
        animationSpec = tween(200, easing = AppleFluidEasing),
        label = "repeat_tint",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showShuffleRepeat) {
            IosMusicButton(
                onClick = onToggleShuffle,
                pressedScale = 0.86f,
                activePill = shuffle,
                modifier = Modifier.size(if (compact) 42.dp else 46.dp),
            ) {
                Icon(
                    imageVector = SolenneIcons.Shuffle,
                    contentDescription = "Shuffle",
                    tint = shuffleTint,
                    modifier = Modifier.size(if (compact) 21.dp else 23.dp),
                )
            }
        }

        IosMusicButton(
            onClick = onPrev,
            pressedScale = 0.84f,
            nudgeX = (-3).dp,
            modifier = Modifier.size(if (compact) 58.dp else 64.dp),
        ) {
            Icon(
                imageVector = SolenneIcons.SkipPrevious,
                contentDescription = "Previous",
                tint = Color.White,
                modifier = Modifier.size(if (compact) 35.dp else 40.dp),
            )
        }

        IosMusicButton(
            onClick = onPlayPause,
            pressedScale = 0.84f,
            modifier = Modifier.size(if (compact) 68.dp else 76.dp),
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(initialScale = 0.78f, animationSpec = tween(180, easing = AppleFluidEasing)) +
                        fadeIn(tween(150, easing = AppleFluidEasing))) togetherWith
                        (scaleOut(targetScale = 0.78f, animationSpec = tween(120)) + fadeOut(tween(120)))
                },
                label = "play_pause_morph",
            ) { playing ->
                Icon(
                    imageVector = if (playing) SolenneIcons.Pause else SolenneIcons.Play,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(if (compact) 43.dp else 49.dp),
                )
            }
        }

        IosMusicButton(
            onClick = onNext,
            pressedScale = 0.84f,
            nudgeX = 3.dp,
            modifier = Modifier.size(if (compact) 58.dp else 64.dp),
        ) {
            Icon(
                imageVector = SolenneIcons.SkipNext,
                contentDescription = "Next",
                tint = Color.White,
                modifier = Modifier.size(if (compact) 35.dp else 40.dp),
            )
        }

        if (showShuffleRepeat) {
            IosMusicButton(
                onClick = onCycleRepeat,
                pressedScale = 0.86f,
                activePill = repeatActive,
                modifier = Modifier.size(if (compact) 42.dp else 46.dp),
            ) {
                Icon(
                    imageVector = if (isRepeatOne) SolenneIcons.RepeatOne else SolenneIcons.Repeat,
                    contentDescription = "Repeat",
                    tint = repeatTint,
                    modifier = Modifier.size(if (compact) 21.dp else 23.dp),
                )
            }
        }
    }
}

@Composable
private fun ArtworkCard(
    bitmap: Bitmap?,
    animatedFile: File?,
    animatedPosterFrame: Bitmap? = null,
    trackKey: String,
    isPlaying: Boolean,
    cornerDp: Int,
    coverStyle: String,
    accentColor: Color,
    slideDirection: Int,
    gesturesEnabled: Boolean,
    posterEnabled: Boolean,
    doubleTapSeekEnabled: Boolean = true,
    seekStepSec: Int = 10,
    onSingleTap: () -> Unit,
    onDoubleTapPlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit = {},
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 52.dp.toPx() }
    val maxDragPx = with(density) { 120.dp.toPx() }

    var rawDragPx by remember { mutableFloatStateOf(0f) }
    var isSwiping by remember { mutableStateOf(false) }
    var hudFlashToken by remember { mutableIntStateOf(0) }
    var hudMode by remember { mutableIntStateOf(0) } // -1 = -10s, 0 = play/pause, 1 = +10s
    var hudIconPlaying by remember { mutableStateOf(isPlaying) }

    val glideBackPx by animateFloatAsState(
        targetValue = if (isSwiping) rawDragPx else 0f,
        animationSpec = tween(durationMillis = 240, easing = AppleFluidEasing),
        label = "art_slide_x",
    )
    val displayDragPx = if (isSwiping) rawDragPx else glideBackPx
    val dragFade = (1f - (abs(displayDragPx) / (maxDragPx * 2.2f))).coerceIn(0.55f, 1f)

    val artScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.93f,
        animationSpec = tween(durationMillis = 380, easing = AppleFluidEasing),
        label = "art_play_scale",
    )
    val shadowElev by animateDpAsState(
        targetValue = if (isPlaying) 24.dp else 10.dp,
        animationSpec = tween(durationMillis = 380, easing = AppleFluidEasing),
        label = "art_shadow",
    )

    val vinylAngle = remember { Animatable(0f) }
    LaunchedEffect(coverStyle, isPlaying) {
        if ((coverStyle == "vinyl" || coverStyle == "cassette") && isPlaying) {
            while (true) {
                val start = vinylAngle.value % 360f
                vinylAngle.snapTo(start)
                vinylAngle.animateTo(start + 360f, tween(durationMillis = 14_000, easing = LinearEasing))
            }
        }
    }

    var showHud by remember { mutableStateOf(false) }
    LaunchedEffect(hudFlashToken) {
        if (hudFlashToken > 0) {
            showHud = true
            delay(440)
            showHud = false
        }
    }

    val curOnSingleTap by rememberUpdatedState(onSingleTap)
    val curOnDoubleTap by rememberUpdatedState(onDoubleTapPlayPause)
    val curOnSeekRelative by rememberUpdatedState(onSeekRelative)
    val curOnNext by rememberUpdatedState(onSwipeNext)
    val curOnPrev by rememberUpdatedState(onSwipePrev)
    val curIsPlaying by rememberUpdatedState(isPlaying)

    val isVinyl = coverStyle == "vinyl"
    val isGlass = false
    val outerShape = if (isVinyl) CircleShape else RoundedCornerShape(cornerDp.dp)
    val innerCornerDp = (cornerDp - 6).coerceAtLeast(4)

    val gestureMod = modifier
        .graphicsLayer {
            scaleX = artScale
            scaleY = artScale
            translationX = displayDragPx
            alpha = dragFade
        }
        .pointerInput(gesturesEnabled, posterEnabled, doubleTapSeekEnabled, seekStepSec) {
            if (gesturesEnabled || posterEnabled || doubleTapSeekEnabled) {
                detectTapGestures(
                    onTap = { if (posterEnabled) curOnSingleTap() },
                    onDoubleTap = if (gesturesEnabled || doubleTapSeekEnabled) {
                        { offset ->
                            val fracX = if (size.width > 0) offset.x / size.width.toFloat() else 0.5f
                            val stepMs = seekStepSec.coerceIn(5, 30) * 1000L
                            when {
                                doubleTapSeekEnabled && fracX < 0.32f -> {
                                    hudMode = -1
                                    hudFlashToken++
                                    curOnSeekRelative(-stepMs)
                                }
                                doubleTapSeekEnabled && fracX > 0.68f -> {
                                    hudMode = 1
                                    hudFlashToken++
                                    curOnSeekRelative(stepMs)
                                }
                                gesturesEnabled -> {
                                    hudMode = 0
                                    hudIconPlaying = !curIsPlaying
                                    hudFlashToken++
                                    curOnDoubleTap()
                                }
                            }
                        }
                    } else null,
                )
            }
        }
        // Horizontal drag intentionally left unhandled so main HorizontalPager swipes smoothly across Music

    if (coverStyle == "vinyl" || coverStyle == "cassette" || coverStyle == "cd") {
        BoxWithConstraints(
            modifier = gestureMod,
            contentAlignment = Alignment.Center,
        ) {
            val deckDim = minOf(maxWidth, maxHeight).coerceAtLeast(120.dp)
            val titlePart = trackKey.substringBefore(" — ", trackKey).ifBlank { "Solenne" }
            val artistPart = trackKey.substringAfter(" — ", "")
            when (coverStyle) {
                "cassette" -> TransparentCassetteDeckVisual(
                    artwork = bitmap,
                    trackTitle = titlePart,
                    trackArtist = artistPart,
                    spinDeg = vinylAngle.value,
                    progressFrac = 0.45f,
                    isPlaying = isPlaying,
                    accentColor = accentColor,
                    widthDp = maxWidth.coerceAtLeast(160.dp),
                )
                "cd" -> MinimalCdDeckVisual(
                    artwork = bitmap,
                    spinDeg = vinylAngle.value,
                    isPlaying = isPlaying,
                    accentColor = accentColor,
                    sizeDp = deckDim,
                )
                else -> VinylTurntableVisual(
                    artwork = bitmap,
                    spinDeg = vinylAngle.value,
                    isPlaying = isPlaying,
                    accentColor = accentColor,
                    sizeDp = deckDim,
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(tween(140, easing = AppleFluidEasing)) + scaleIn(initialScale = 0.82f, animationSpec = tween(180, easing = AppleFluidEasing)),
                exit = fadeOut(tween(240, easing = AppleFluidEasing)),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.60f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    when (hudMode) {
                        -1 -> Text("-${seekStepSec}s", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        1 -> Text("+${seekStepSec}s", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        else -> Icon(imageVector = if (hudIconPlaying) SolenneIcons.Play else SolenneIcons.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
            }
        }
        return
    }

    Box(
        modifier = gestureMod
            .shadow(shadowElev, outerShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(outerShape)
            .then(
                when {
                    isVinyl -> Modifier
                        .background(Color(0xFF0A0A0C))
                        .border(1.2.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    isGlass -> Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.20f), accentColor.copy(alpha = 0.10f), Color.White.copy(alpha = 0.06f)),
                            ),
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.22f)),
                            ),
                            shape = outerShape,
                        )
                        .padding(8.dp)
                    else -> Modifier
                        .background(Color(0xFF141416))
                        .border(0.5.dp, Color.White.copy(alpha = 0.10f), outerShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isVinyl) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent, Color.White.copy(alpha = 0.13f), Color.Transparent,
                            Color.Transparent, Color.White.copy(alpha = 0.11f), Color.Transparent,
                        ),
                        center = center,
                    ),
                    radius = maxR,
                    center = center,
                )
                drawCircle(Color.White.copy(alpha = 0.18f), radius = maxR * 0.985f, center = center, style = Stroke(width = 1.5f))
                val grooveCount = 16
                for (i in 0 until grooveCount) {
                    val t = i.toFloat() / (grooveCount - 1).toFloat()
                    val r = maxR * (0.56f + t * 0.40f)
                    val alpha = when {
                        i == 0 || i == grooveCount - 1 -> 0.18f
                        i % 3 == 0 -> 0.15f
                        i % 2 == 0 -> 0.10f
                        else -> 0.065f
                    }
                    drawCircle(Color.White.copy(alpha = alpha), radius = r, center = center, style = Stroke(width = if (i % 3 == 0) 1.4f else 1.0f))
                }
            }
        }

        val artInnerModifier = when {
            isVinyl -> Modifier
                .fillMaxSize(0.54f)
                .graphicsLayer { rotationZ = vinylAngle.value }
                .clip(CircleShape)
                .border(1.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            isGlass -> Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(innerCornerDp.dp))
                .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(innerCornerDp.dp))
            else -> Modifier.fillMaxSize()
        }

        Box(modifier = artInnerModifier, contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = Pair(trackKey, if (animatedFile != null && !isVinyl) (animatedPosterFrame ?: bitmap) else bitmap),
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    val trackChanged = initialState.first != targetState.first && initialState.first.isNotEmpty()
                    if (trackChanged) {
                        val dir = if (slideDirection >= 0) 1 else -1
                        (slideInHorizontally(tween(340, easing = AppleFluidEasing)) { w -> dir * (w / 3) } +
                            fadeIn(tween(280, easing = AppleFluidEasing))) togetherWith
                            (slideOutHorizontally(tween(260, easing = AppleFluidEasing)) { w -> -dir * (w / 3) } +
                                fadeOut(tween(220, easing = AppleFluidEasing)))
                    } else {
                        fadeIn(tween(320, easing = AppleFluidEasing)) togetherWith fadeOut(tween(260, easing = AppleFluidEasing))
                    }
                },
                label = "art_swap",
            ) { (_, bmp) ->
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Album Art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text("Solenne", color = Color.White.copy(alpha = 0.20f), fontSize = 18.sp, fontWeight = FontWeight.Normal)
                }
            }

            // Apple Music Animated Motion Artwork (smoothly crossfades over static art when ready)
            if (animatedFile != null && !isVinyl) {
                AnimatedArtworkVideo(
                    file = animatedFile,
                    isPlaying = isPlaying,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (isVinyl) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.2.dp, Color.White.copy(alpha = 0.34f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0A0A0C))
                            .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(tween(140, easing = AppleFluidEasing)) + scaleIn(initialScale = 0.82f, animationSpec = tween(180, easing = AppleFluidEasing)),
            exit = fadeOut(tween(240, easing = AppleFluidEasing)) + scaleOut(targetScale = 1.08f, animationSpec = tween(240, easing = AppleFluidEasing)),
        ) {
            if (hudMode == 0) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (hudIconPlaying) SolenneIcons.Play else SolenneIcons.Pause,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (hudMode < 0) "-${seekStepSec}s" else "+${seekStepSec}s",
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                    )
                }
            }
        }
    }
}

/**
 * Guaranteed dead-center TrackMetadata (contentAlignment = Alignment.Center on AnimatedContent
 * fixes artist/title left-shift in Lyrics Poster Mode and across all 6 layouts).
 */
private fun formatSourceLabel(rawSource: String?): String? {
    val s = rawSource?.trim().orEmpty()
    if (s.isEmpty() || s.equals("Unknown", ignoreCase = true)) return null
    val low = s.lowercase()
    return when {
        low.contains("youtube music") || low.contains("youtubemusic") || low.contains("ytmusic") || low.contains("youtube_music") || low.contains("ytmdesktop") -> "YouTube Music"
        low.contains("spotify") -> "Spotify"
        low.contains("apple music") || low.contains("applemusic") || low.contains("itunes") -> "Apple Music"
        low.contains("cider") -> "Cider"
        low.contains("tidal") -> "TIDAL"
        low.contains("amazon music") || low.contains("amazonmusic") || low.contains("amazon.music") -> "Amazon Music"
        low.contains("deezer") -> "Deezer"
        low.contains("qobuz") -> "Qobuz"
        low.contains("soundcloud") -> "SoundCloud"
        low.contains("bandcamp") -> "Bandcamp"
        low.contains("pandora") -> "Pandora"
        low.contains("jiosaavn") || low.contains("saavn") -> "JioSaavn"
        low.contains("gaana") -> "Gaana"
        low.contains("wynk") -> "Wynk Music"
        low.contains("hungama") -> "Hungama"
        low.contains("anghami") -> "Anghami"
        low.contains("qq music") || low.contains("qqmusic") -> "QQ Music"
        low.contains("netease") || low.contains("cloudmusic") -> "NetEase Music"
        low.contains("kugou") -> "KuGou"
        low.contains("kuwo") -> "KuWo"
        low.contains("melon") -> "Melon"
        low.contains("genie") -> "Genie"
        low.contains("line music") -> "LINE Music"
        low.contains("yandex") -> "Yandex Music"
        low.contains("vk music") || low.contains("vkmusic") -> "VK Music"
        low.contains("zvuk") -> "Zvuk"
        low.contains("plexamp") -> "Plexamp"
        low.contains("plex") -> "Plex"
        low.contains("jellyfin") -> "Jellyfin"
        low.contains("navidrome") -> "Navidrome"
        low.contains("mixcloud") -> "Mixcloud"
        low.contains("audiomack") -> "Audiomack"
        low.contains("boomplay") -> "Boomplay"
        low.contains("iheart") -> "iHeartRadio"
        low.contains("tunein") -> "TuneIn"
        low.contains("musicbee") -> "MusicBee"
        low.contains("foobar") -> "foobar2000"
        low.contains("aimp") -> "AIMP"
        low.contains("winamp") -> "Winamp"
        low.contains("dopamine") -> "Dopamine"
        low.contains("harmonoid") -> "Harmonoid"
        low.contains("nuclear") -> "Nuclear"
        low.contains("mediamonkey") -> "MediaMonkey"
        low.contains("roon") -> "Roon"
        low.contains("audirvana") -> "Audirvana"
        low.contains("zunemusic") || low.contains("windowsmediaplayer") || low.contains("wmplayer") || low.contains("media.player") -> "Media Player"
        low.contains("vlc") -> "VLC"
        low.contains("mpv") -> "mpv"
        low.contains("potplayer") -> "PotPlayer"
        low.contains("mpc-hc") || low.contains("mpc-be") -> "MPC"
        low.contains("kodi") -> "Kodi"
        low.contains("youtube") -> "YouTube"
        low.contains("bilibili") -> "Bilibili"
        low.contains("twitch") -> "Twitch"
        low.contains("brave") -> "Brave"
        low.contains("chrome") -> "Chrome"
        low.contains("msedge") || low.contains("edge") -> "Edge"
        low.contains("firefox") -> "Firefox"
        low.contains("opera") -> "Opera"
        low.contains("vivaldi") -> "Vivaldi"
        low.contains("arc") -> "Arc"
        low.contains("zen") -> "Zen"
        else -> s.substringAfterLast('!').substringAfterLast('.').removeSuffix(".exe").trim().takeIf { it.length in 2..20 }
    }
}

@Composable
internal fun MiniAudioWaveform(
    isPlaying: Boolean,
    color: Color = Color.White.copy(alpha = 0.72f),
    modifier: Modifier = Modifier,
) {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            withFrameMillis { ms ->
                phase.floatValue = (ms % 60000L) / 1000f
            }
        }
    }
    Canvas(modifier = modifier.size(width = 16.dp, height = 10.dp)) {
        val barCount = 5
        val barW = size.width / (barCount * 2f - 1f)
        val t = phase.floatValue
        val freqs = floatArrayOf(4.2f, 5.9f, 4.9f, 6.4f, 3.8f)
        val offsets = floatArrayOf(0.0f, 1.3f, 2.5f, 3.7f, 4.9f)
        for (i in 0 until barCount) {
            val hFrac = if (isPlaying) {
                val wave = 0.5f + 0.5f * kotlin.math.sin(t * freqs[i] + offsets[i])
                (0.24f + wave * 0.76f).coerceIn(0.22f, 1f)
            } else {
                0.24f
            }
            val barH = size.height * hFrac
            val x = i * barW * 2f
            val y = (size.height - barH) * 0.5f
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = androidx.compose.ui.geometry.Size(barW, barH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

@Composable
private fun TrackMetadata(
    track: TrackInfo?,
    large: Boolean,
    showSource: Boolean = true,
    showVisualizer: Boolean = false,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cleanTitle = track?.title
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.ifBlank { "Nothing playing" }
        ?: "Nothing playing"

    val cleanArtist = track?.artist
        ?.replace(Regex("\\s+"), " ")
        ?.replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
        ?.trim()
        ?.takeIf { it.isNotBlank() }

    val cleanAlbum = track?.album
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.takeIf { it.isNotBlank() && !it.equals(cleanTitle, ignoreCase = true) }

    val sourceLabel = if (showSource && track != null) formatSourceLabel(track.source) else null

    // In compact layouts (like Split / Lyrics), show clean Artist only so it never overflows/clips
    val sub = if (large) {
        listOfNotNull(cleanArtist, cleanAlbum).joinToString(" • ").ifBlank { "Play music on your PC" }
    } else {
        cleanArtist ?: cleanAlbum ?: "Play music on your PC"
    }

    Crossfade(
        targetState = Triple(cleanTitle, sub, sourceLabel),
        animationSpec = tween(durationMillis = 260, easing = AppleFluidEasing),
        label = "track_meta",
        modifier = modifier.fillMaxWidth(),
    ) { (t, s, src) ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = t,
                color = Color.White,
                fontSize = if (large) 27.sp else 20.sp,
                lineHeight = if (large) 32.sp else 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                textAlign = TextAlign.Center,
                maxLines = if (large) 2 else 1,
                softWrap = large,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = s,
                color = Color.White.copy(alpha = 0.62f),
                fontSize = if (large) 15.sp else 13.sp,
                lineHeight = if (large) 20.sp else 17.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            if (src != null) {
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = src.uppercase(Locale.getDefault()),
                        color = Color.White.copy(alpha = 0.42f),
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.4.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showVisualizer) {
                        Spacer(Modifier.width(6.dp))
                        MiniAudioWaveform(
                            isPlaying = isPlaying,
                            color = Color.White.copy(alpha = 0.62f),
                        )
                    }
                }
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(totalSec / 60, totalSec % 60)
}

/**
 * Pre-bakes the horizontal left-feathered blurred backdrop + vertical readability scrim
 * into a lightweight 180x100 ARGB_8888 bitmap ONCE per track so Split Canvas runs with
 * ZERO per-frame Offscreen FBO / BlendMode.DstIn GPU passes over the hardware TextureView.
 */
@Composable
private fun AnimatedSeamBackdrop(
    animatedFrames: List<Bitmap>,
    loopDurationMs: Long,
    fallbackArt: Bitmap?,
    isPlaying: Boolean,
    dimAlpha: Float,
    modifier: Modifier = Modifier,
) {
    val bakedFrames = remember(animatedFrames, fallbackArt, dimAlpha) {
        if (animatedFrames.isNotEmpty()) {
            animatedFrames.map { bakeFeatheredSeamBitmap(it, dimAlpha) }
        } else {
            listOf(bakeFeatheredSeamBitmap(fallbackArt, dimAlpha))
        }
    }

    var activeIdx by remember(bakedFrames) { mutableIntStateOf(0) }
    LaunchedEffect(bakedFrames, isPlaying, loopDurationMs) {
        activeIdx = 0
        if (bakedFrames.size > 1 && isPlaying) {
            val stepMs = (loopDurationMs / bakedFrames.size).coerceIn(1800L, 4500L)
            while (true) {
                delay(stepMs)
                activeIdx = (activeIdx + 1) % bakedFrames.size
            }
        }
    }

    val currentSeam = bakedFrames[activeIdx.coerceIn(0, bakedFrames.lastIndex)]
    // True 100%-opaque dissolve: keep previous seam at alpha=1.0 underneath while incoming seam
    // fades 0->1 on top. Standard Crossfade drops combined opacity to 75% mid-transition, which
    // lets the 52% artwork edge bleed through as a vertical partition line!
    var baseSeam by remember { mutableStateOf(currentSeam) }
    var incomingSeam by remember { mutableStateOf<Bitmap?>(null) }
    val fadeAnim = remember { Animatable(1f) }

    LaunchedEffect(currentSeam) {
        if (currentSeam !== baseSeam) {
            incomingSeam = currentSeam
            fadeAnim.snapTo(0f)
            fadeAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = if (bakedFrames.size > 1) 1100 else 560,
                    easing = AppleFluidEasing,
                ),
            )
            baseSeam = currentSeam
            incomingSeam = null
        }
    }

    Box(modifier = modifier) {
        Image(
            bitmap = baseSeam.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        val overlay = incomingSeam
        if (overlay != null) {
            Image(
                bitmap = overlay.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = fadeAnim.value },
            )
        }
    }
}

private fun bakeFeatheredSeamBitmap(sourceBmp: Bitmap?, dimAlpha: Float): Bitmap {
    // High-quality 320x180 2-pass blurred backdrop + anti-banding dither + 12-stop smoothstep S-curve melt.
    // The seam overlay spans x = 28%..100% (width = 72%), while the video spans x = 0%..52%.
    // At seam u = 0.29 (x = 28% + 0.29*72% = 48.9%), alpha hits 100% OPAQUE — 3% BEFORE the video ends at 52%,
    // making any hard vertical division mathematically impossible!
    val w = 320
    val h = 180
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(out)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)

    if (sourceBmp != null && !sourceBmp.isRecycled && sourceBmp.width > 0 && sourceBmp.height > 0) {
        // Downsample + 2-pass fast box blur for creamy Apple Music optical blur with zero harsh banding
        val bw = 80
        val bh = 45
        val small = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val sc = android.graphics.Canvas(small)
        val srcRatio = sourceBmp.width.toFloat() / sourceBmp.height.toFloat()
        val dstRatio = bw.toFloat() / bh.toFloat()
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (sourceBmp.height * dstRatio).toInt().coerceAtLeast(1)
            val left = ((sourceBmp.width - cropW) / 2).coerceAtLeast(0)
            android.graphics.Rect(left, 0, left + cropW, sourceBmp.height)
        } else {
            val cropH = (sourceBmp.width / dstRatio).toInt().coerceAtLeast(1)
            val top = ((sourceBmp.height - cropH) / 2).coerceAtLeast(0)
            android.graphics.Rect(0, top, sourceBmp.width, top + cropH)
        }
        sc.drawBitmap(sourceBmp, srcRect, android.graphics.Rect(0, 0, bw, bh), paint)
        fastBoxBlurInPlace(small, radius = 9)
        fastBoxBlurInPlace(small, radius = 6)
        c.drawBitmap(small, null, android.graphics.Rect(0, 0, w, h), paint)
        small.recycle()
    } else {
        c.drawColor(android.graphics.Color.rgb(10, 10, 14))
    }

    // Bake vertical dark readability scrim + subtle horizontal darkening toward right for lyrics pop
    val topA = ((dimAlpha * 0.76f).coerceIn(0f, 1f) * 255f).toInt()
    val midA = (dimAlpha.coerceIn(0f, 1f) * 255f).toInt()
    val botA = ((dimAlpha + 0.14f).coerceAtMost(0.90f) * 255f).toInt()
    val scrimPaint = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG).apply {
        shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                android.graphics.Color.argb(topA, 0, 0, 0),
                android.graphics.Color.argb(midA, 0, 0, 0),
                android.graphics.Color.argb(botA, 0, 0, 0),
            ),
            floatArrayOf(0f, 0.5f, 1f),
            android.graphics.Shader.TileMode.CLAMP,
        )
    }
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)

    // Apply pixel-accurate smoothstep S-curve alpha melt (u = 0.0 -> 0%, u = 0.29 -> 100% solid)
    // plus tiny 1-LSB triangular dither to eliminate 8-bit color banding completely.
    val pixels = IntArray(w * h)
    out.getPixels(pixels, 0, w, 0, 0, w, h)
    // Seam spans x = 20%..100% (width 80%); hits 100% opaque at u = 0.375 (x = 50.0%, 2% before 52% art edge)
    val fadeEndX = (w * 0.375f).toInt().coerceAtLeast(1)
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            val idx = row + x
            val p = pixels[idx]
            // 2x2 ordered Bayer dither (-1..+1 LSB) eliminates dark-blue concentric banding
            val bayer = (((x and 1) shl 1) or (y and 1)) - 1
            val r = (((p ushr 16) and 0xFF) + bayer).coerceIn(0, 255)
            val g = (((p ushr 8) and 0xFF) + bayer).coerceIn(0, 255)
            val b = ((p and 0xFF) + bayer).coerceIn(0, 255)
            val alpha = if (x >= fadeEndX) {
                255
            } else {
                val t = x.toFloat() / fadeEndX.toFloat()
                // Quintic smootherstep (6t^5 - 15t^4 + 10t^3): zero 1st & 2nd derivative at both edges -> invisible melt
                val sCurve = t * t * t * (t * (t * 6f - 15f) + 10f)
                (sCurve * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
            pixels[idx] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    return out
}

private fun fastBoxBlurInPlace(bmp: Bitmap, radius: Int) {
    val w = bmp.width
    val h = bmp.height
    if (w <= 2 || h <= 2 || radius < 1) return
    val src = IntArray(w * h)
    val tmp = IntArray(w * h)
    bmp.getPixels(src, 0, w, 0, 0, w, h)
    val div = radius * 2 + 1

    // Horizontal pass
    for (y in 0 until h) {
        val row = y * w
        var rSum = 0; var gSum = 0; var bSum = 0
        for (i in -radius..radius) {
            val p = src[row + i.coerceIn(0, w - 1)]
            rSum += (p ushr 16) and 0xFF
            gSum += (p ushr 8) and 0xFF
            bSum += p and 0xFF
        }
        for (x in 0 until w) {
            tmp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val pOut = src[row + (x - radius).coerceIn(0, w - 1)]
            val pIn = src[row + (x + radius + 1).coerceIn(0, w - 1)]
            rSum += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
            gSum += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
            bSum += (pIn and 0xFF) - (pOut and 0xFF)
        }
    }
    // Vertical pass
    for (x in 0 until w) {
        var rSum = 0; var gSum = 0; var bSum = 0
        for (i in -radius..radius) {
            val p = tmp[i.coerceIn(0, h - 1) * w + x]
            rSum += (p ushr 16) and 0xFF
            gSum += (p ushr 8) and 0xFF
            bSum += p and 0xFF
        }
        for (y in 0 until h) {
            src[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val pOut = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
            val pIn = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
            rSum += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
            gSum += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
            bSum += (pIn and 0xFF) - (pOut and 0xFF)
        }
    }
    bmp.setPixels(src, 0, w, 0, 0, w, h)
}


@Composable
private fun MusicLayoutPickerOverlay(
    visible: Boolean,
    isLandscape: Boolean,
    activeMode: Int,
    lyricsAnimMode: String,
    cinemaAnimMode: String,
    onSelect: (Int) -> Unit,
    onSelectLyricsAnim: (String) -> Unit,
    onSelectCinemaAnim: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val layouts = remember {
        listOf(
            1 to "Dock",
            2 to "Split",
            3 to "Lyrics",
            4 to "Typo",
            5 to "MV",
        )
    }
    val standardLyricsAnims = remember {
        listOf(
            "smooth" to "Smooth",
            "karaoke" to "Karaoke",
            "character" to "Char",
            "sharp" to "Sharp",
        )
    }
    val typographyAnims = remember {
        listOf(
            "editorial" to "Editorial",
            "collage" to "Collage",
            "flight" to "Flight",
            "studio" to "Studio",
            "cutout" to "Cutout",
        )
    }
    BackHandler(enabled = visible) { onDismiss() }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180, easing = AppleFluidEasing)),
        exit = fadeOut(tween(150, easing = AppleFluidEasing)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = if (isLandscape) 28.dp else 18.dp),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = if (isLandscape) 600.dp else 360.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF101012).copy(alpha = 0.96f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .animateContentSize(animationSpec = tween(220, easing = AppleFluidEasing))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Text(
                            text = "Music Layout",
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.2.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Choose player view & lyrics motion",
                            color = Color.White.copy(alpha = 0.46f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Normal,
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(9.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss,
                            ),
                    ) {
                        Canvas(modifier = Modifier.size(10.dp)) {
                            val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                            val ink = Color.White.copy(alpha = 0.76f)
                            drawLine(ink, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = stroke.width, cap = stroke.cap)
                            drawLine(ink, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = stroke.width, cap = stroke.cap)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))

                if (isLandscape) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        layouts.forEach { (modeId, label) ->
                            MusicLayoutPreviewTile(
                                modeId = modeId,
                                label = label,
                                isSelected = activeMode == modeId,
                                onClick = { onSelect(modeId) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            layouts.take(3).forEach { (modeId, label) ->
                                MusicLayoutPreviewTile(
                                    modeId = modeId,
                                    label = label,
                                    isSelected = activeMode == modeId,
                                    onClick = { onSelect(modeId) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            layouts.drop(3).forEach { (modeId, label) ->
                                MusicLayoutPreviewTile(
                                    modeId = modeId,
                                    label = label,
                                    isSelected = activeMode == modeId,
                                    onClick = { onSelect(modeId) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                // Contextual Lyrics Animation selector (Layouts 1-3: Standard Lyrics; Layout 4: Typography; Layout 5 MV: hidden)
                val animSectionKind = when (activeMode) {
                    1, 2, 3 -> 1
                    4 -> 2
                    else -> 0
                }
                if (animSectionKind != 0) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.75.dp)
                            .background(Color.White.copy(alpha = 0.08f)),
                    )
                    Spacer(Modifier.height(12.dp))
                    AnimatedContent(
                        targetState = animSectionKind,
                        transitionSpec = {
                            fadeIn(tween(180, easing = AppleFluidEasing)) togetherWith
                                fadeOut(tween(120, easing = AppleFluidEasing))
                        },
                        label = "layoutPickerAnimSection",
                    ) { kind ->
                        val isTypo = (kind == 2)
                        val sectionTitle = if (isTypo) "TYPOGRAPHY ANIMATION" else "LYRICS ANIMATION"
                        val options = if (isTypo) typographyAnims else standardLyricsAnims
                        val selectedKey = if (isTypo) cinemaAnimMode else lyricsAnimMode
                        val onPick: (String) -> Unit = if (isTypo) onSelectCinemaAnim else onSelectLyricsAnim

                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text(
                                text = sectionTitle,
                                color = Color.White.copy(alpha = 0.44f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.4.sp,
                            )
                            if (isLandscape || options.size <= 4) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    options.forEach { (key, label) ->
                                        MusicLayoutAnimOptionButton(
                                            label = label,
                                            isSelected = selectedKey.equals(key, ignoreCase = true),
                                            onClick = { onPick(key) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        options.take(3).forEach { (key, label) ->
                                            MusicLayoutAnimOptionButton(
                                                label = label,
                                                isSelected = selectedKey.equals(key, ignoreCase = true),
                                                onClick = { onPick(key) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        options.drop(3).forEach { (key, label) ->
                                            MusicLayoutAnimOptionButton(
                                                label = label,
                                                isSelected = selectedKey.equals(key, ignoreCase = true),
                                                onClick = { onPick(key) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicLayoutAnimOptionButton(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (isSelected) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.05f),
        animationSpec = tween(180, easing = AppleFluidEasing),
        label = "animOptBg",
    )
    val border by animateColorAsState(
        targetValue = if (isSelected) Color.White else Color.White.copy(alpha = 0.12f),
        animationSpec = tween(180, easing = AppleFluidEasing),
        label = "animOptBorder",
    )
    val textCol by animateColorAsState(
        targetValue = if (isSelected) Color(0xFF0E0E10) else Color.White.copy(alpha = 0.78f),
        animationSpec = tween(180, easing = AppleFluidEasing),
        label = "animOptText",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(0.8.dp, border, RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 6.dp),
    ) {
        Text(
            text = label,
            color = textCol,
            fontSize = 11.5.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MusicLayoutPreviewTile(
    modeId: Int,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "layout_tile_scale_$modeId",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) Color.White.copy(alpha = 0.11f) else Color.White.copy(alpha = 0.035f),
        animationSpec = tween(200, easing = AppleFluidEasing),
        label = "layout_tile_bg_$modeId",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) Color.White.copy(alpha = 0.54f) else Color.White.copy(alpha = 0.10f),
        animationSpec = tween(200, easing = AppleFluidEasing),
        label = "layout_tile_border_$modeId",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (isSelected) 1.dp else 0.7.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        MusicLayoutPreviewGlyph(
            modeId = modeId,
            isSelected = isSelected,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.55f),
        )
        Spacer(Modifier.height(9.dp))
        Text(
            text = label,
            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.68f),
            fontSize = 11.5.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.2.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun MusicLayoutPreviewGlyph(
    modeId: Int,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = 2.dp.toPx()
        val fw = w - pad * 2f
        val fh = h - pad * 2f
        val frameR = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        val innerR = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
        val barR = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())

        val hi = Color.White.copy(alpha = if (isSelected) 0.94f else 0.76f)
        val mid = Color.White.copy(alpha = if (isSelected) 0.44f else 0.30f)
        val dim = Color.White.copy(alpha = if (isSelected) 0.22f else 0.14f)
        val frameStroke = Stroke(width = 1.15.dp.toPx())

        // Outer minimal 16:10 display bezel
        drawRoundRect(
            color = if (isSelected) Color.White.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.24f),
            topLeft = Offset(pad, pad),
            size = Size(fw, fh),
            cornerRadius = frameR,
            style = frameStroke,
        )

        val ix = pad + fw * 0.09f
        val iy = pad + fh * 0.14f
        val iw = fw * 0.82f
        val ih = fh * 0.72f

        when (modeId) {
            1 -> {
                // Dock: left square cover + right title/artist/scrubber
                val artSide = minOf(ih, iw * 0.40f)
                val artY = pad + (fh - artSide) / 2f
                drawRoundRect(
                    color = hi,
                    topLeft = Offset(ix, artY),
                    size = Size(artSide, artSide),
                    cornerRadius = innerR,
                )
                val rx = ix + artSide + iw * 0.09f
                val rw = (ix + iw) - rx
                drawRoundRect(color = hi, topLeft = Offset(rx, artY + artSide * 0.12f), size = Size(rw * 0.88f, fh * 0.09f), cornerRadius = barR)
                drawRoundRect(color = mid, topLeft = Offset(rx, artY + artSide * 0.38f), size = Size(rw * 0.58f, fh * 0.07f), cornerRadius = barR)
                // Scrubber track + progress
                val barY = artY + artSide * 0.78f
                drawRoundRect(color = dim, topLeft = Offset(rx, barY), size = Size(rw, fh * 0.055f), cornerRadius = barR)
                drawRoundRect(color = hi, topLeft = Offset(rx, barY), size = Size(rw * 0.48f, fh * 0.055f), cornerRadius = barR)
            }
            2 -> {
                // Split: left cover + right stacked synced lyrics
                val artSide = minOf(ih * 0.76f, iw * 0.36f)
                val artY = pad + fh * 0.18f
                drawRoundRect(
                    color = hi,
                    topLeft = Offset(ix, artY),
                    size = Size(artSide, artSide),
                    cornerRadius = innerR,
                )
                drawRoundRect(
                    color = dim,
                    topLeft = Offset(ix, artY + artSide + fh * 0.09f),
                    size = Size(artSide * 0.75f, fh * 0.055f),
                    cornerRadius = barR,
                )
                val lx = ix + artSide + iw * 0.11f
                val lw = (ix + iw) - lx
                drawRoundRect(color = dim, topLeft = Offset(lx, iy + ih * 0.06f), size = Size(lw * 0.76f, fh * 0.07f), cornerRadius = barR)
                drawRoundRect(color = hi, topLeft = Offset(lx, iy + ih * 0.34f), size = Size(lw * 0.96f, fh * 0.10f), cornerRadius = barR)
                drawRoundRect(color = mid, topLeft = Offset(lx, iy + ih * 0.64f), size = Size(lw * 0.68f, fh * 0.07f), cornerRadius = barR)
                drawRoundRect(color = dim, topLeft = Offset(lx, iy + ih * 0.86f), size = Size(lw * 0.52f, fh * 0.06f), cornerRadius = barR)
            }
            3 -> {
                // Pure Lyrics: full-width expressive lyric lines
                drawRoundRect(color = dim, topLeft = Offset(ix, iy + ih * 0.02f), size = Size(iw * 0.56f, fh * 0.075f), cornerRadius = barR)
                drawRoundRect(color = hi, topLeft = Offset(ix, iy + ih * 0.28f), size = Size(iw * 0.90f, fh * 0.125f), cornerRadius = barR)
                drawRoundRect(color = mid, topLeft = Offset(ix, iy + ih * 0.58f), size = Size(iw * 0.74f, fh * 0.085f), cornerRadius = barR)
                drawRoundRect(color = dim, topLeft = Offset(ix, iy + ih * 0.84f), size = Size(iw * 0.44f, fh * 0.07f), cornerRadius = barR)
            }
            4 -> {
                // Typography: bold editorial poster composition (big "A" + editorial blocks)
                val letterH = ih * 0.72f
                val letterW = iw * 0.36f
                val lx = ix + iw * 0.04f
                val ly = iy + ih * 0.12f
                val aPath = Path().apply {
                    moveTo(lx + letterW * 0.5f, ly)
                    lineTo(lx, ly + letterH)
                    moveTo(lx + letterW * 0.5f, ly)
                    lineTo(lx + letterW, ly + letterH)
                    moveTo(lx + letterW * 0.18f, ly + letterH * 0.68f)
                    lineTo(lx + letterW * 0.82f, ly + letterH * 0.68f)
                }
                drawPath(
                    path = aPath,
                    color = hi,
                    style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                val rx = lx + letterW + iw * 0.12f
                val rw = (ix + iw) - rx
                drawRoundRect(color = mid, topLeft = Offset(rx, ly + letterH * 0.08f), size = Size(rw, fh * 0.11f), cornerRadius = barR)
                drawRoundRect(color = dim, topLeft = Offset(rx, ly + letterH * 0.38f), size = Size(rw * 0.72f, fh * 0.08f), cornerRadius = barR)
                drawRoundRect(color = hi, topLeft = Offset(rx, ly + letterH * 0.72f), size = Size(rw * 0.52f, fh * 0.08f), cornerRadius = barR)
            }
            else -> {
                // MV: cinema widescreen frame + play triangle + floating bottom subtitle bar
                val cx = pad + fw * 0.5f
                val cy = pad + fh * 0.40f
                val triR = fh * 0.16f
                val playPath = Path().apply {
                    moveTo(cx - triR * 0.55f, cy - triR * 0.75f)
                    lineTo(cx + triR * 0.90f, cy)
                    lineTo(cx - triR * 0.55f, cy + triR * 0.75f)
                    close()
                }
                drawPath(path = playPath, color = hi)
                // Floating bottom MV subtitle line
                val subW = iw * 0.64f
                drawRoundRect(
                    color = mid,
                    topLeft = Offset(pad + (fw - subW) / 2f, pad + fh * 0.74f),
                    size = Size(subW, fh * 0.08f),
                    cornerRadius = barR,
                )
            }
        }
    }
}
