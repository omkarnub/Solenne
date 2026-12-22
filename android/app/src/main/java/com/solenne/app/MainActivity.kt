package com.solenne.app

import android.content.Intent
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
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveMode()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Thread { SolenneOnPhoneVideoDownloader.runStartupMaintenance(applicationContext) }.start()

        settingsStore = SettingsStore(applicationContext)
        client = SolenneClient(applicationContext)
        client.start()

        setContent {
            val scope = rememberCoroutineScope()
            val storedSettings by settingsStore.flow.collectAsState(initial = SolenneSettings())
            var liveSettings by remember { mutableStateOf(storedSettings) }
            LaunchedEffect(storedSettings) { liveSettings = storedSettings }

            val ui by client.state.collectAsState()

            LaunchedEffect(
                liveSettings.highResArtEnabled,
                liveSettings.animatedArtEnabled,
                liveSettings.hwVolumeKeysEnabled,
                liveSettings.softVolumeFadeEnabled,
            ) {
                client.highResEnabled = liveSettings.highResArtEnabled
                client.animatedArtEnabled = liveSettings.animatedArtEnabled
                client.softVolumeFadeEnabled = liveSettings.softVolumeFadeEnabled
                client.refreshAnimatedArtIfEnabled()
                hwVolumeEnabled = liveSettings.hwVolumeKeysEnabled
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF0E0E10),
                    primary = Color.White,
                    onPrimary = Color.Black,
                ),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    AnimatedContent(
                        targetState = ui.isPaired,
                        transitionSpec = {
                            (fadeIn(tween(340, easing = AppleFluidEasing)) +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(340, easing = AppleFluidEasing))) togetherWith
                                fadeOut(tween(220, easing = AppleFluidEasing))
                        },
                        label = "root_screen",
                    ) { paired ->
                        if (!paired) {
                            PairingScreen(
                                ui = ui,
                                onPair = { host, code -> client.pair(host, code) },
                                onRescan = { client.rescanForPc() },
                            )
                        } else {
                            SolennePagedWorkspace(
                                ui = ui,
                                settings = liveSettings,
                                client = client,
                                initialBrightness = getInitialScreenBrightness(),
                                onSetBrightness = { level -> setUserBrightness(level) },
                                onSetIdleDimmed = { dimmed -> setScreenDimmed(dimmed) },
                                onPreviewSettings = { next -> liveSettings = next },
                                onCommitSettings = { next ->
                                    liveSettings = next
                                    scope.launch { settingsStore.update { next } }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveMode()
    }

    private fun enableImmersiveMode() {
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
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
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

    override fun onDestroy() {
        super.onDestroy()
        client.stop()
    }
}

@Composable
fun PairingScreen(
    ui: SolenneUiState,
    onPair: (String, String) -> Unit,
    onRescan: () -> Unit,
) {
    var host by remember { mutableStateOf(ui.discoveredHost) }
    var code by remember { mutableStateOf("") }

    LaunchedEffect(ui.discoveredHost) {
        if (ui.discoveredHost.isNotEmpty() && host.isBlank()) {
            host = ui.discoveredHost
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Solenne", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.6).sp)
        Spacer(Modifier.height(8.dp))
        Text("PC terminal mein 'pair' type kar aur 6-digit code daal.", color = Color(0xFF8E8E93), fontSize = 14.sp, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(
            value = host,
            onValueChange = { host = it },
            label = { Text("PC IP (auto-filled by Wi-Fi)", fontWeight = FontWeight.Normal) },
            trailingIcon = {
                Text(
                    text = "Scan",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            host = ""
                            onRescan()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { if (it.length <= 6) code = it },
            label = { Text("6-digit Pairing Code", fontWeight = FontWeight.Normal) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(18.dp))
        FrostedGlassButton(
            onClick = { onPair(host, code) },
            shape = RoundedCornerShape(14.dp),
            topAlpha = 0.22f,
            bottomAlpha = 0.10f,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Pair with PC", color = Color.White, fontWeight = FontWeight.Normal, fontSize = 15.sp)
        }
        AnimatedVisibility(visible = ui.errorText != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Text(ui.errorText ?: "", color = Color(0xFFFF6B6B), fontSize = 13.sp, fontWeight = FontWeight.Normal, modifier = Modifier.padding(top = 12.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(ui.statusText, color = Color(0xFF636366), fontSize = 12.sp, fontWeight = FontWeight.Normal)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SolennePagedWorkspace(
    ui: SolenneUiState,
    settings: SolenneSettings,
    client: SolenneClient,
    initialBrightness: Float,
    onSetBrightness: (Float) -> Unit,
    onSetIdleDimmed: (Boolean) -> Unit,
    onPreviewSettings: (SolenneSettings) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val enabledPages = remember(settings.enabledPages) { SolennePage.parseEnabled(settings.enabledPages) }
    var showSettings by remember { mutableStateOf(false) }
    var musicChromeVisible by remember { mutableStateOf(true) }
    var isFacesEditing by remember { mutableStateOf(false) }
    val pagerScope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { enabledPages.size })

    LaunchedEffect(enabledPages.size) {
        if (pagerState.currentPage >= enabledPages.size) {
            pagerState.scrollToPage((enabledPages.size - 1).coerceAtLeast(0))
        }
    }

    val currentPage = enabledPages.getOrElse(pagerState.currentPage) { enabledPages.first() }
    val showBottomIndicator = enabledPages.size > 1 && (currentPage != SolennePage.MUSIC || musicChromeVisible)

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF060607))) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isFacesEditing,
            modifier = Modifier.fillMaxSize(),
        ) { pageIdx ->
            when (enabledPages[pageIdx]) {
                SolennePage.MUSIC -> MusicScreen(
                    ui = ui,
                    settings = settings,
                    onPlayPause = { client.playPause() },
                    onNext = { client.nextTrack() },
                    onPrev = { client.prevTrack() },
                    onToggleShuffle = { client.toggleShuffle() },
                    onCycleRepeat = { client.cycleRepeat() },
                    onSeek = { client.seekTo(it) },
                    onVolume = { client.setVolume(it) },
                    onToggleMute = { client.toggleMute() },
                    showSettings = showSettings,
                    onOpenSettings = { showSettings = true },
                    onChromeVisibilityChanged = { musicChromeVisible = it },
                    initialBrightness = initialBrightness,
                    onSetBrightness = onSetBrightness,
                    onSetIdleDimmed = onSetIdleDimmed,
                    onCommitSettings = onCommitSettings,
                )
                SolennePage.CLOCK -> SolenneFacesPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    settings = settings,
                    onPreviewSettings = onPreviewSettings,
                    onCommitSettings = onCommitSettings,
                    onPlayPause = { client.playPause() },
                    onSetNightDimmed = onSetIdleDimmed,
                    onOpenSettings = { showSettings = true },
                    onEditModeChanged = { isFacesEditing = it },
                )
                SolennePage.DECK -> MonochromeDeckPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onTriggerDeck = { id, conf -> client.triggerDeckButton(id, conf) },
                    onSelectProfile = { prof -> client.setDeckProfile(prof) },
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.STATS -> PcStatsPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.MIXER -> MonochromeMixerPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onSetMasterVolume = { client.setVolume(it) },
                    onToggleMasterMute = { client.toggleMute() },
                    onToggleMicMute = { client.toggleMicMute() },
                    onSetAppVolume = { id, pct -> client.setAppVolume(id, pct) },
                    onToggleAppMute = { id -> client.toggleAppMute(id) },
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.DISPLAY -> DisplaySwitcherPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onSwitchDisplay = { client.switchDisplayMode(it) },
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.NETWORK -> NetworkDiskPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.FOCUS -> FocusPomodoroPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onSelectStudyProfile = { client.setDeckProfile("Study") },
                    onPauseMusic = { if (ui.playback.state == "playing") client.playPause() },
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.CLIPBOARD -> ClipboardScratchpadPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    initialNote = settings.scratchpadNote,
                    onSaveNote = { note -> onCommitSettings(settings.copy(scratchpadNote = note)) },
                    onSendClipboardToPc = { txt -> client.setPcClipboard(txt) },
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.WINDOWS -> WindowSwitcherPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onFocusWindow = { client.focusWindow(it) },
                    onCloseWindow = { client.closeWindow(it) },
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.NUMPAD -> QuickNumpadPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onSendKey = { client.sendNumpadKey(it) },
                    onOpenSettings = { showSettings = true },
                )
                SolennePage.NOTIFICATIONS -> NotificationsPage(
                    isLandscape = isLandscape,
                    ui = ui,
                    onOpenSettings = { showSettings = true },
                )
            }
        }

        // Subtle Left & Right Side Arrows to switch pages (swipe still works; hidden during Faces Edit Mode)
        val showSideArrows = enabledPages.size > 1 && !isFacesEditing && !showSettings &&
            (currentPage != SolennePage.MUSIC || musicChromeVisible)

        AnimatedVisibility(
            visible = showSideArrows && pagerState.currentPage > 0,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 26.dp, height = 46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x580D0E10))
                    .border(0.6.dp, Color(0x24F4EFE6), RoundedCornerShape(14.dp))
                    .clickable {
                        val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                        pagerScope.launch { pagerState.animateScrollToPage(target) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "‹",
                    color = Color(0xCCF4EFE6),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
        }

        AnimatedVisibility(
            visible = showSideArrows && pagerState.currentPage < enabledPages.lastIndex,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 26.dp, height = 46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x580D0E10))
                    .border(0.6.dp, Color(0x24F4EFE6), RoundedCornerShape(14.dp))
                    .clickable {
                        val target = (pagerState.currentPage + 1).coerceAtMost(enabledPages.lastIndex)
                        pagerScope.launch { pagerState.animateScrollToPage(target) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "›",
                    color = Color(0xCCF4EFE6),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
        }

        // Shared Settings Overlay (accessible from all 12 screens)
        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn(tween(240, easing = AppleFluidEasing)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(300, easing = AppleFluidEasing)),
            exit = fadeOut(tween(180, easing = AppleFluidEasing)) +
                scaleOut(targetScale = 0.97f, animationSpec = tween(200, easing = AppleFluidEasing)),
        ) {
            CategorizedSettingsOverlay(
                isLandscape = isLandscape,
                settings = settings,
                onPreview = onPreviewSettings,
                onCommit = onCommitSettings,
                onClose = { showSettings = false },
                onUnpair = { showSettings = false; client.unpair() },
            )
        }
    }
}

@Composable
fun MusicScreen(
    ui: SolenneUiState,
    settings: SolenneSettings,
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
    var nightClockDismissed by remember { mutableStateOf(false) }
    var isPausedLongEnough by remember { mutableStateOf(false) }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isPlaying = ui.isConnected && ui.playback.state == "playing"
    val durationMs = ui.track?.durationMs ?: 0L
    val animatedFile = if (settings.animatedArtEnabled) ui.animatedArtFile else null

    // Shared interpolated playback position for SeekBar & Synced Lyrics
    var livePosMs by remember { mutableLongStateOf(ui.playback.positionMs) }
    LaunchedEffect(ui.isConnected, ui.playback, durationMs, ui.clockOffsetMs) {
        if (!ui.isConnected || ui.playback.state != "playing" || durationMs <= 0L) {
            livePosMs = if (ui.playback.state == "stopped" || durationMs <= 0L) 0L
            else ui.playback.positionMs.coerceIn(0L, durationMs)
            return@LaunchedEffect
        }
        while (true) {
            val serverNow = System.currentTimeMillis() + ui.clockOffsetMs
            val elapsed = (serverNow - ui.playback.updatedAtMs).coerceAtLeast(0L)
            val computed = ui.playback.positionMs + (elapsed * ui.playback.rate).toLong()
            livePosMs = computed.coerceIn(0L, durationMs)
            delay(20L)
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

    LaunchedEffect(showSettings, settings.posterModeEnabled) {
        if (showSettings || !settings.posterModeEnabled) isPosterMode = false
    }

    // Auto Poster Mode timer (enters Poster Mode after inactivity while actively playing)
    LaunchedEffect(
        isPlaying,
        showSettings,
        isPosterMode,
        settings.posterModeEnabled,
        settings.autoPosterDelaySec,
        lastInteractionMs,
    ) {
        if (!isPlaying || showSettings || isPosterMode || !settings.posterModeEnabled || settings.autoPosterDelaySec <= 0) {
            return@LaunchedEffect
        }
        delay(settings.autoPosterDelaySec * 1000L)
        isPosterMode = true
    }

    // Auto Desk Night Clock trigger (customizable delay when paused, 3s grace when PC off/stopped)
    val isNoActiveTrack = !ui.isConnected || ui.track == null || ui.playback.state == "stopped"
    LaunchedEffect(isPlaying, isNoActiveTrack, settings.nightClockModeEnabled, settings.nightClockDelaySec, lastInteractionMs) {
        if (isPlaying) {
            isPausedLongEnough = false
            nightClockDismissed = false
            return@LaunchedEffect
        }
        if (!settings.nightClockModeEnabled) {
            isPausedLongEnough = false
            return@LaunchedEffect
        }
        isPausedLongEnough = false
        val delayMs = settings.nightClockDelaySec.coerceIn(5, 300) * 1000L
        val waitMs = if (isNoActiveTrack && !nightClockDismissed) minOf(3_000L, delayMs) else delayMs
        delay(waitMs)
        nightClockDismissed = false
        isPausedLongEnough = true
    }
    val showNightClock = settings.nightClockModeEnabled &&
        true &&
        !isPlaying &&
        isPausedLongEnough &&
        !nightClockDismissed
    LaunchedEffect(isPosterMode, showNightClock) {
        onChromeVisibilityChanged(!isPosterMode && !showNightClock)
    }

    // Idle Auto-Dim
    LaunchedEffect(isPlaying, showSettings, settings.idleAutoDimSec, lastInteractionMs) {
        if (isPlaying || showSettings || settings.idleAutoDimSec <= 0) {
            isIdleDimmed = false
            onSetIdleDimmed(false)
            return@LaunchedEffect
        }
        isIdleDimmed = false
        onSetIdleDimmed(false)
        delay(settings.idleAutoDimSec * 1000L)
        isIdleDimmed = true
        onSetIdleDimmed(true)
    }

    DisposableEffect(Unit) { onDispose { onSetIdleDimmed(false) } }

    // Gentle Pixel Shift in Poster Mode (every 45s)
    var shiftStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(isPosterMode) {
        if (!isPosterMode) {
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

    val togglePoster: () -> Unit = {
        if (settings.posterModeEnabled) isPosterMode = !isPosterMode
    }
    val handlePlayPause: () -> Unit = { autoPausedByMute = false; onPlayPause() }
    val handleNext: () -> Unit = { lastSlideDir = 1; autoPausedByMute = false; onNext() }
    val handlePrev: () -> Unit = { lastSlideDir = -1; autoPausedByMute = false; onPrev() }
    val handleSeek: (Long) -> Unit = { targetMs -> livePosMs = targetMs; onSeek(targetMs) }
    val handleSeekRelative: (Long) -> Unit = { deltaMs ->
        val dur = ui.track?.durationMs ?: 0L
        if (dur > 0L) {
            val target = (livePosMs + deltaMs).coerceIn(0L, dur)
            livePosMs = target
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

    val cycleLayout: () -> Unit = {
        val nextLayout = (settings.layoutMode % 8) + 1
        onCommitSettings(settings.copy(layoutMode = nextLayout))
    }

    val hasAnyLyrics = ui.lyrics != null && !ui.lyrics.isEmpty
    val shouldFallbackFromLyrics = settings.autoFallbackNoLyrics &&
        settings.layoutMode in listOf(2, 3) &&
        ui.track != null &&
        !ui.lyricsLoading &&
        !hasAnyLyrics
    val effectiveLayoutMode = if (shouldFallbackFromLyrics) {
        if (settings.noLyricsFallbackLayout == 4) 4 else 1
    } else {
        settings.layoutMode
    }
    val isCinemaLayout = effectiveLayoutMode == 6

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
            .pointerInput(settings.posterModeEnabled) {
                if (settings.posterModeEnabled) {
                    detectTapGestures(onTap = { togglePoster() })
                }
            },
    ) {
        val effectiveBgStyle = when {
            !settings.useBlurredBg && settings.bgStyle == "blur" -> "black"
            else -> settings.bgStyle
        }

        // Low-FPS (~18 FPS) 3-color GPU ambient mesh gradient pulled from album art
        AnimatedVisibility(
            visible = !isCinemaLayout && effectiveBgStyle == "mesh",
            enter = fadeIn(tween(520, easing = AppleFluidEasing)),
            exit = fadeOut(tween(400, easing = AppleFluidEasing)),
        ) {
            SolenneAmbientMeshBackground(
                artworkBitmap = ui.displayArt,
                accentColor = accentColor,
                dimAlpha = settings.bgDimAlpha,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Static pre-blurred cover glow filling 100% edge-to-edge (hidden in Layout 6 Cinema)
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = (settings.bgDimAlpha * 0.84f).coerceIn(0f, 1f)),
                                    Color.Black.copy(alpha = settings.bgDimAlpha.coerceIn(0f, 1f)),
                                    Color.Black.copy(alpha = (settings.bgDimAlpha + 0.18f).coerceAtMost(0.96f)),
                                ),
                            ),
                        ),
                )
            }
        }

        // Subtle dynamic accent radial glow
        if (!isCinemaLayout && settings.dynamicAccentEnabled && ui.accentColor != null) {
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

        // Main Music Surface
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = contentScale
                    scaleY = contentScale
                    alpha = contentAlpha
                    translationX = shiftX.toPx()
                    translationY = shiftY.toPx()
                },
        ) {
            AnimatedContent(
                targetState = effectiveLayoutMode,
                transitionSpec = {
                    (fadeIn(tween(320, easing = AppleFluidEasing)) +
                        scaleIn(initialScale = 0.97f, animationSpec = tween(320, easing = AppleFluidEasing))) togetherWith
                        (fadeOut(tween(200, easing = AppleFluidEasing)) +
                            scaleOut(targetScale = 0.98f, animationSpec = tween(200, easing = AppleFluidEasing)))
                },
                label = "layout_switch",
                modifier = Modifier.fillMaxSize(),
            ) { mode ->
                val padMod = if (mode == 6 || mode == 7) Modifier.fillMaxSize() else Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (isLandscape) 26.dp else 20.dp,
                        vertical = if (isLandscape) 16.dp else 22.dp,
                    )

                Box(modifier = padMod) {
                    when (mode) {
                        2 -> SplitLyricsLayout(
                            isLandscape, isPosterMode, ui, settings, isPlaying, animatedFile, livePosMs,
                            accentColor, lastSlideDir, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative, handleVolume, handleToggleMute,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                        )
                        3 -> PureLyricsLayout(
                            isLandscape, isPosterMode, ui, settings, isPlaying, livePosMs, accentColor,
                            togglePoster, handlePlayPause, handleNext, handlePrev, onToggleShuffle,
                            onCycleRepeat, handleSeek,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                            onCommitSettings,
                        )
                        4 -> StandByClockDockLayout(
                            isLandscape, isPosterMode, ui, settings, isPlaying, animatedFile, livePosMs,
                            accentColor, lastSlideDir, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative, handleVolume, handleToggleMute,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                        )
                        5 -> CenterShowcaseLayout(
                            isLandscape, isPosterMode, ui, settings, isPlaying, animatedFile, livePosMs,
                            accentColor, lastSlideDir, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative, handleVolume, handleToggleMute,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                        )
                        6 -> CinemaPosterLayout(
                            isLandscape, isPosterMode, ui, settings, isPlaying, animatedFile, livePosMs,
                            accentColor, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                        )
                        7 -> MusicVideoLyricsLayout(
                            isLandscape, isPosterMode, ui, settings, isPlaying, animatedFile, livePosMs,
                            accentColor, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                            onCommitSettings,
                        )
                        else -> ClassicDockLayout(
                            isLandscape, isPosterMode, ui, settings, isPlaying, animatedFile, livePosMs,
                            accentColor, lastSlideDir, togglePoster, handlePlayPause, handleNext, handlePrev,
                            onToggleShuffle, onCycleRepeat, handleSeek, handleSeekRelative, handleVolume, handleToggleMute,
                            { onCommitSettings(settings.copy(showRemainingTime = !settings.showRemainingTime)) },
                        )
                    }
                }
            }

            // Plain resizeable Clock on the RIGHT side in Poster Mode (hidden on Layout 4 which already has a giant StandBy clock)
            AnimatedVisibility(
                visible = isPosterMode && settings.standbyClockEnabled && effectiveLayoutMode != 4,
                enter = fadeIn(tween(340, easing = AppleFluidEasing)) +
                    slideInVertically(tween(340, easing = AppleFluidEasing)) { -10 },
                exit = fadeOut(tween(200, easing = AppleFluidEasing)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = if (isLandscape) 26.dp else 20.dp, vertical = if (isLandscape) 16.dp else 22.dp),
            ) {
                PlainStandByClock(sizeSp = settings.standbyClockSizeSp, use24Hour = settings.clock24Hour)
            }

            // Invisible left-edge vertical slide volume gesture in Poster Mode + floating frosted HUD
            if (isPosterMode && settings.edgeVolumeGestureEnabled && !showNightClock) {
                PosterLeftEdgeVolumeOverlay(
                    currentVolume = ui.volume,
                    isMuted = ui.isMuted,
                    accentColor = accentColor,
                    onVolumeChange = handleVolume,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }

            // Invisible right-edge vertical slide brightness gesture in Poster Mode + floating frosted HUD
            if (isPosterMode && settings.edgeBrightnessGestureEnabled && !showNightClock) {
                PosterRightEdgeBrightnessOverlay(
                    currentBrightness = currentBrightness,
                    onBrightnessChange = handleBrightness,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }

            // Top-right frosted glass Layout Switcher (1..6) + Settings button (hidden in Poster Mode)
            AnimatedVisibility(
                visible = !isPosterMode,
                enter = fadeIn(tween(260, easing = AppleFluidEasing)) +
                    scaleIn(initialScale = 0.92f, animationSpec = tween(260, easing = AppleFluidEasing)),
                exit = fadeOut(tween(180, easing = AppleFluidEasing)) +
                    scaleOut(targetScale = 0.92f, animationSpec = tween(180, easing = AppleFluidEasing)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = if (isLandscape) 24.dp else 18.dp, vertical = if (isLandscape) 16.dp else 20.dp),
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFBBF24)))
                            Spacer(Modifier.width(6.dp))
                            Text(ui.statusText, color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp, fontWeight = FontWeight.Normal)
                        }
                    }

                    FrostedGlassButton(
                        onClick = cycleLayout,
                        shape = CircleShape,
                        topAlpha = 0.14f,
                        bottomAlpha = 0.06f,
                        modifier = Modifier.height(36.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = if (settings.layoutMode == 3) SolenneIcons.Lyrics else SolenneIcons.LayoutGrid,
                                contentDescription = "Switch Layout",
                                tint = Color.White.copy(alpha = 0.86f),
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "${settings.layoutMode}",
                                color = Color.White.copy(alpha = 0.86f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                            )
                        }
                    }

                    FrostedGlassButton(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        topAlpha = 0.14f,
                        bottomAlpha = 0.06f,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = SolenneIcons.Settings,
                            contentDescription = "Settings",
                            tint = Color.White.copy(alpha = 0.86f),
                            modifier = Modifier
                                .size(17.dp)
                                .graphicsLayer { rotationZ = gearRotation },
                        )
                    }
                }
            }
        }

        // Pure-black OLED/Desk Burn-In Night Clock Mode (smoothly fades in when paused or PC stopped/off)
        androidx.compose.animation.AnimatedVisibility(
            visible = showNightClock,
            enter = fadeIn(tween(720, easing = AppleFluidEasing)),
            exit = fadeOut(tween(340, easing = AppleFluidEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            DeskNightClockOverlay(
                isLandscape = isLandscape,
                isConnected = ui.isConnected,
                hasTrack = ui.track != null,
                accentColor = accentColor,
                use24Hour = ui.syncedWeather?.clock24h ?: settings.clock24Hour,
                showSeconds = ui.syncedWeather?.clockShowSeconds ?: false,
                syncedWeather = ui.syncedWeather,
                onDismiss = {
                    nightClockDismissed = true
                    lastInteractionMs = SystemClock.uptimeMillis()
                },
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
        if (isLandscape) {
            val targetArtSize = if (isPosterMode) {
                minOf(maxHeight * 0.74f, maxWidth * 0.42f).coerceAtLeast(120.dp)
            } else {
                minOf(maxHeight * 0.84f, maxWidth * 0.43f).coerceAtLeast(120.dp)
            }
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
                            SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
                        }
                    }
                }

                Spacer(Modifier.width(28.dp))

                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(0.86f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TrackMetadata(ui.track, large = true, showSource = settings.showSourceLabel, modifier = Modifier.padding(horizontal = 8.dp))
                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandVertically(tween(320, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(200, easing = AppleFluidEasing)) + shrinkVertically(tween(260, easing = AppleFluidEasing)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(Modifier.height(20.dp))
                            SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
                            Spacer(Modifier.height(16.dp))
                            TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
                        }
                    }
                }
            }
        } else {
            val targetArtSize = if (isPosterMode) {
                minOf(maxWidth * 0.88f, maxHeight * 0.46f).coerceAtLeast(140.dp)
            } else {
                minOf(maxWidth - 52.dp, maxHeight * 0.42f).coerceAtLeast(140.dp)
            }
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
                        SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
                    }
                }
                Spacer(Modifier.height(if (isPosterMode) 18.dp else 16.dp))
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    TrackMetadata(ui.track, large = true, showSource = settings.showSourceLabel, modifier = Modifier.padding(horizontal = 8.dp))
                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(280, easing = AppleFluidEasing)) + expandVertically(tween(320, easing = AppleFluidEasing)),
                        exit = fadeOut(tween(200, easing = AppleFluidEasing)) + shrinkVertically(tween(260, easing = AppleFluidEasing)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(16.dp))
                            SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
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
        if (isLandscape) {
            val targetArtSize = if (isPosterMode) {
                minOf(maxHeight * 0.64f, maxWidth * 0.34f).coerceAtLeast(110.dp)
            } else {
                minOf(maxHeight * 0.60f, maxWidth * 0.32f).coerceAtLeast(110.dp)
            }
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
                    TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, modifier = Modifier.fillMaxWidth())
                }

                Spacer(Modifier.width(22.dp))

                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(top = 18.dp),
                ) {
                    if (settings.lyricsAnimMode == "typography" || settings.lyricsAnimMode == "links") {
                        SolenneKineticStageRouter(
                            lyrics = ui.lyrics,
                            isLoading = ui.lyricsLoading,
                            hasTrack = ui.track != null,
                            livePosMs = livePosMs,
                            settings = settings,
                            accentColor = accentColor,
                            overVideo = false,
                            onTapStage = onTogglePoster,
                            artworkBitmap = ui.displayArt ?: ui.blurredBg,
                            compactMode = true,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = if (isPosterMode) 12.dp else 112.dp),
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
                            bottomContentPadding = 128.dp,
                            bottomFadeHeight = if (isPosterMode) 36.dp else 156.dp,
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
                            SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
                            Spacer(Modifier.height(8.dp))
                            TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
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
                    TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (settings.lyricsAnimMode == "typography" || settings.lyricsAnimMode == "links") {
                        SolenneKineticStageRouter(
                            lyrics = ui.lyrics,
                            isLoading = ui.lyricsLoading,
                            hasTrack = ui.track != null,
                            livePosMs = livePosMs,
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
                            SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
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
    livePosMs: Long,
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
            showSource = settings.showSourceLabel,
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
            if (settings.lyricsAnimMode == "typography" || settings.lyricsAnimMode == "links") {
                SolenneKineticStageRouter(
                    lyrics = ui.lyrics,
                    isLoading = ui.lyricsLoading,
                    hasTrack = ui.track != null,
                    livePosMs = livePosMs,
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
                        SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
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
            val artSize = minOf(maxHeight * 0.78f, maxWidth * 0.38f).coerceAtLeast(120.dp)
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
                    TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, modifier = Modifier.fillMaxWidth())

                    AnimatedVisibility(
                        visible = !isPosterMode,
                        enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandVertically(),
                        exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                            SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
                            Spacer(Modifier.height(10.dp))
                            TransportRow(isPlaying, ui.playback.shuffle, ui.playback.repeat, settings.showShuffleRepeat, accentColor, onPrev, onPlayPause, onNext, onToggleShuffle, onCycleRepeat, compact = true)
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
                TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, modifier = Modifier.fillMaxWidth())
                AnimatedVisibility(
                    visible = !isPosterMode,
                    enter = fadeIn(tween(260, easing = AppleFluidEasing)) + expandVertically(),
                    exit = fadeOut(tween(180, easing = AppleFluidEasing)) + shrinkVertically(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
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
                TrackMetadata(ui.track, large = false, showSource = settings.showSourceLabel, modifier = Modifier.widthIn(max = 460.dp))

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
// =========================================================================
// LAYOUT 7: MUSIC VIDEO + LYRICFLOW TYPOGRAPHY STAGE
// =========================================================================
@Composable
private fun MusicVideoLyricsLayout(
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
    onToggleRemaining: () -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
) {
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
        // 1. BOTTOM LAYER: 100% On-Phone Native Hardware MP4 Player (Zero PC Load, Zero Stalls!)
        if (activeVideo != null) {
            val cachedMp4 = localVideoFile
            if (cachedMp4 != null) {
                key("local_${cachedMp4.absolutePath}") {
                    SolenneLocalFileVideoPlayer(
                        videoFile = cachedMp4,
                        isPlaying = isPlaying,
                        livePosMs = livePosMs,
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
                        livePosMs = livePosMs,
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

        // 2. OPAQUE ALBUM-COVER CURTAIN (Sits ON TOP while loading/paused, or permanently when song has no MV!)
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
                    if (bmp != null) {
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

        // 3. Cinema contrast scrim for razor-sharp typography legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.36f),
                            Color.Black.copy(alpha = 0.20f),
                            Color.Black.copy(alpha = 0.58f),
                        )
                    )
                )
        )

        // 4. Kinetic Typography Overlay (supports both LyricFlow Typography & smooth Mograph!)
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
                    top = if (isPosterMode) 10.dp else 46.dp,
                    bottom = if (isPosterMode) 12.dp else 90.dp,
                ),
        )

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
                            .clickable {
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
                    SeekBarSection(livePosMs, ui.track?.durationMs ?: 0L, accentColor, settings.showRemainingTime, onToggleRemaining, onSeek)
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
                    onTap = { if (settings.posterModeEnabled) curTogglePoster() },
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
        // Full-bleed edge-to-edge high-res static cover
        Crossfade(
            targetState = ui.displayArt,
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
        if (settings.lyricsAnimMode == "typography" || settings.lyricsAnimMode == "links") {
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

            TrackMetadata(ui.track, large = true, showSource = settings.showSourceLabel, modifier = Modifier.fillMaxWidth())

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
            .width(68.dp)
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
            modifier = Modifier.padding(start = 18.dp),
        ) {
            val shownPct = if (isDragging) dragVolFloat.toInt().coerceIn(0, 100) else currentVolume.coerceIn(0, 100)
            val fillFrac = if (isMuted && !isDragging) 0f else (shownPct / 100f).coerceIn(0f, 1f)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF141418).copy(alpha = 0.78f))
                    .border(0.7.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(126.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fillFrac)
                            .clip(CircleShape)
                            .background(accentColor),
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
            .width(68.dp)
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
            modifier = Modifier.padding(end = 18.dp),
        ) {
            val shownFrac = if (isDragging) dragLevel else currentBrightness.coerceIn(0.02f, 1.0f)
            val shownPct = (shownFrac * 100f).toInt().coerceIn(2, 100)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF141418).copy(alpha = 0.78f))
                    .border(0.7.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(126.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(shownFrac.coerceIn(0.02f, 1f))
                            .clip(CircleShape)
                            .background(Color(0xFFFFE7A8)),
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
private fun DeskNightClockOverlay(
    isLandscape: Boolean,
    isConnected: Boolean,
    hasTrack: Boolean,
    accentColor: Color,
    use24Hour: Boolean = false,
    showSeconds: Boolean = false,
    syncedWeather: SyncedWeatherInfo? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var clockStr by remember { mutableStateOf("") }
    var dateStr by remember { mutableStateOf("") }
    var batteryPct by remember { mutableIntStateOf(-1) }
    var isCharging by remember { mutableStateOf(false) }

    LaunchedEffect(use24Hour, showSeconds) {
        val pattern = when {
            use24Hour && showSeconds -> "HH:mm:ss"
            use24Hour -> "HH:mm"
            showSeconds -> "h:mm:ss"
            else -> "h:mm"
        }
        val timeFmt = SimpleDateFormat(pattern, Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        while (true) {
            val now = Date()
            clockStr = timeFmt.format(now)
            dateStr = dateFmt.format(now)
            val battIntent = runCatching {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            if (battIntent != null) {
                val level = battIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = battIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                if (level >= 0) {
                    batteryPct = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
                }
                val status = battIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
            delay(if (showSeconds) 1_000L else 15_000L)
        }
    }

    // Gentle OLED/Desk burn-in pixel shift every 45s
    var shiftStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(45_000L)
            shiftStep = (shiftStep + 1) % 8
        }
    }
    val shiftAngle = shiftStep * (Math.PI / 4.0)
    val shiftX by animateDpAsState(
        targetValue = (cos(shiftAngle) * 10.0).dp,
        animationSpec = tween(durationMillis = 3000, easing = LinearEasing),
        label = "night_shift_x",
    )
    val shiftY by animateDpAsState(
        targetValue = (sin(shiftAngle) * 8.0).dp,
        animationSpec = tween(durationMillis = 3000, easing = LinearEasing),
        label = "night_shift_y",
    )

    val statusCaption = when {
        !isConnected -> "PC Disconnected · Tap to wake"
        hasTrack -> "Paused · Tap to wake"
        else -> "Standby · Tap to wake"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    translationX = shiftX.toPx()
                    translationY = shiftY.toPx()
                }
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = clockStr,
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.88f),
                fontSize = if (isLandscape) 114.sp else 86.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-3.0).sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = dateStr.uppercase(Locale.getDefault()),
                color = Color.White.copy(alpha = 0.44f),
                fontSize = if (isLandscape) 15.sp else 13.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 2.4.sp,
                textAlign = TextAlign.Center,
            )
            if (syncedWeather != null && syncedWeather.hasWeather) {
                val isF = syncedWeather.weatherUnit.equals("F", ignoreCase = true)
                val fmtTemp: (Double) -> String = { c ->
                    val v = if (isF) (c * 9.0 / 5.0 + 32.0) else c
                    "${kotlin.math.round(v).toInt()}°${if (isF) "F" else "C"}"
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${fmtTemp(syncedWeather.tempC)} · ${syncedWeather.condition} · ${syncedWeather.city}",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = if (isLandscape) 16.sp else 14.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "H ${fmtTemp(syncedWeather.highC)}  ·  L ${fmtTemp(syncedWeather.lowC)}  ·  ${syncedWeather.humidityPct}% humidity",
                    color = Color.White.copy(alpha = 0.38f),
                    fontSize = if (isLandscape) 12.sp else 11.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }
            if (batteryPct >= 0) {
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Canvas(modifier = Modifier.width(19.dp).height(9.dp)) {
                        val bodyW = size.width - 2.5.dp.toPx()
                        val bodyH = size.height
                        val strokePx = 0.9.dp.toPx()
                        val cornerPx = 2.2.dp.toPx()
                        val tint = if (batteryPct <= 20 && !isCharging) {
                            Color(0xFFFF6961).copy(alpha = 0.72f)
                        } else {
                            Color.White.copy(alpha = 0.40f)
                        }
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(0f, 0f),
                            size = androidx.compose.ui.geometry.Size(bodyW, bodyH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = strokePx),
                        )
                        val pad = 1.8.dp.toPx()
                        val innerW = ((bodyW - pad * 2f) * (batteryPct / 100f).coerceIn(0.06f, 1f)).coerceAtLeast(1f)
                        val innerH = (bodyH - pad * 2f).coerceAtLeast(1f)
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(pad, pad),
                            size = androidx.compose.ui.geometry.Size(innerW, innerH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                        )
                        val nubH = bodyH * 0.42f
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(bodyW + 0.9.dp.toPx(), (bodyH - nubH) / 2f),
                            size = androidx.compose.ui.geometry.Size(1.5.dp.toPx(), nubH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                        )
                    }
                    Text(
                        text = if (isCharging) "$batteryPct%  ·  Charging" else "$batteryPct%",
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.36f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.4.sp,
                    )
                }
            }
        }

        Text(
            text = statusCaption,
            color = Color.White.copy(alpha = 0.26f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.4.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isLandscape) 18.dp else 28.dp),
        )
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
            activeColor = accentColor.copy(alpha = 0.94f),
            trackColor = Color.White.copy(alpha = 0.18f),
            idleHeight = 5.dp,
            activeHeight = 9.dp,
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
            activeColor = if (isMuted) Color.White.copy(alpha = 0.35f) else accentColor.copy(alpha = 0.94f),
            trackColor = Color.White.copy(alpha = 0.18f),
            idleWidth = 5.dp,
            activeWidth = 9.dp,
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
    val repeatActive = repeat == "list" || repeat == "track"
    val shuffleTint by animateColorAsState(
        targetValue = if (shuffle) accentColor else Color.White.copy(alpha = 0.52f),
        animationSpec = tween(220, easing = AppleFluidEasing),
        label = "shuffle_tint",
    )
    val repeatTint by animateColorAsState(
        targetValue = if (repeatActive) accentColor else Color.White.copy(alpha = 0.52f),
        animationSpec = tween(220, easing = AppleFluidEasing),
        label = "repeat_tint",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showShuffleRepeat) {
            FrostedGlassButton(
                onClick = onToggleShuffle,
                topAlpha = if (shuffle) 0.18f else 0.09f,
                bottomAlpha = if (shuffle) 0.08f else 0.03f,
                tintColor = if (shuffle) accentColor else Color.White,
                pressedScale = 0.86f,
                modifier = Modifier.size(if (compact) 38.dp else 42.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(SolenneIcons.Shuffle, contentDescription = "Shuffle", tint = shuffleTint, modifier = Modifier.size(if (compact) 17.dp else 19.dp))
                    if (shuffle) {
                        Spacer(Modifier.height(2.dp))
                        Box(modifier = Modifier.size(3.5.dp).clip(CircleShape).background(accentColor))
                    }
                }
            }
        }

        FrostedGlassButton(
            onClick = onPrev,
            topAlpha = 0.14f,
            bottomAlpha = 0.05f,
            pressedScale = 0.88f,
            nudgeX = (-3).dp,
            modifier = Modifier.size(if (compact) 46.dp else 50.dp),
        ) {
            Icon(SolenneIcons.SkipPrevious, contentDescription = "Previous", tint = Color.White.copy(alpha = 0.94f), modifier = Modifier.size(if (compact) 23.dp else 25.dp))
        }

        FrostedGlassButton(
            onClick = onPlayPause,
            topAlpha = 0.24f,
            bottomAlpha = 0.10f,
            pressedScale = 0.90f,
            modifier = Modifier.size(if (compact) 58.dp else 64.dp),
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(initialScale = 0.78f, animationSpec = tween(200, easing = AppleFluidEasing)) +
                        fadeIn(tween(160, easing = AppleFluidEasing))) togetherWith
                        (scaleOut(targetScale = 0.78f, animationSpec = tween(130)) + fadeOut(tween(130)))
                },
                label = "play_pause_morph",
            ) { playing ->
                Icon(
                    imageVector = if (playing) SolenneIcons.Pause else SolenneIcons.Play,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(if (compact) 26.dp else 30.dp),
                )
            }
        }

        FrostedGlassButton(
            onClick = onNext,
            topAlpha = 0.14f,
            bottomAlpha = 0.05f,
            pressedScale = 0.88f,
            nudgeX = 3.dp,
            modifier = Modifier.size(if (compact) 46.dp else 50.dp),
        ) {
            Icon(SolenneIcons.SkipNext, contentDescription = "Next", tint = Color.White.copy(alpha = 0.94f), modifier = Modifier.size(if (compact) 23.dp else 25.dp))
        }

        if (showShuffleRepeat) {
            FrostedGlassButton(
                onClick = onCycleRepeat,
                topAlpha = if (repeatActive) 0.18f else 0.09f,
                bottomAlpha = if (repeatActive) 0.08f else 0.03f,
                tintColor = if (repeatActive) accentColor else Color.White,
                pressedScale = 0.86f,
                modifier = Modifier.size(if (compact) 38.dp else 42.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (repeat == "track") SolenneIcons.RepeatOne else SolenneIcons.Repeat,
                        contentDescription = "Repeat",
                        tint = repeatTint,
                        modifier = Modifier.size(if (compact) 17.dp else 19.dp),
                    )
                    if (repeatActive) {
                        Spacer(Modifier.height(2.dp))
                        Box(modifier = Modifier.size(3.5.dp).clip(CircleShape).background(accentColor))
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtworkCard(
    bitmap: Bitmap?,
    animatedFile: File?,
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
        if ((coverStyle == "vinyl" || coverStyle == "cassette" || coverStyle == "cd") && isPlaying) {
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
    val isGlass = coverStyle == "glass"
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
        .pointerInput(gesturesEnabled) {
            if (gesturesEnabled) {
                detectHorizontalDragGestures(
                    onDragStart = { isSwiping = true; rawDragPx = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        rawDragPx = (rawDragPx + dragAmount * 0.85f).coerceIn(-maxDragPx, maxDragPx)
                    },
                    onDragEnd = {
                        if (rawDragPx <= -swipeThresholdPx) curOnNext()
                        else if (rawDragPx >= swipeThresholdPx) curOnPrev()
                        isSwiping = false
                        rawDragPx = 0f
                    },
                    onDragCancel = { isSwiping = false; rawDragPx = 0f },
                )
            }
        }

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
                targetState = Pair(trackKey, bitmap),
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
        low.contains("spotify") -> "Spotify"
        low.contains("applemusic") || low.contains("itunes") -> "Apple Music"
        low.contains("cider") -> "Cider"
        low.contains("youtubemusic") || low.contains("ytmusic") || low.contains("youtube_music") -> "YouTube Music"
        low.contains("tidal") -> "TIDAL"
        low.contains("amazonmusic") || low.contains("amazon.music") -> "Amazon Music"
        low.contains("deezer") -> "Deezer"
        low.contains("qobuz") -> "Qobuz"
        low.contains("soundcloud") -> "SoundCloud"
        low.contains("musicbee") -> "MusicBee"
        low.contains("foobar2000") -> "foobar2000"
        low.contains("aimp") -> "AIMP"
        low.contains("winamp") -> "Winamp"
        low.contains("dopamine") -> "Dopamine"
        low.contains("mediamonkey") -> "MediaMonkey"
        low.contains("plexamp") -> "Plexamp"
        low.contains("jellyfin") -> "Jellyfin"
        low.contains("roon") -> "Roon"
        low.contains("zunemusic") || low.contains("windowsmediaplayer") || low.contains("wmplayer") || low.contains("media.player") -> "Media Player"
        low.contains("vlc") -> "VLC"
        low.contains("mpv") -> "mpv"
        low.contains("potplayer") -> "PotPlayer"
        low.contains("mpc-hc") || low.contains("mpc-be") -> "MPC"
        low.contains("kodi") -> "Kodi"
        low.contains("brave") -> "Brave"
        low.contains("chrome") -> "Chrome"
        low.contains("msedge") -> "Edge"
        low.contains("firefox") -> "Firefox"
        low.contains("opera") -> "Opera"
        low.contains("vivaldi") -> "Vivaldi"
        low.contains("arc") -> "Arc"
        low.contains("zen") -> "Zen"
        else -> s.substringAfterLast('!').substringAfterLast('.').removeSuffix(".exe").trim().takeIf { it.length in 2..18 }
    }
}

@Composable
private fun TrackMetadata(
    track: TrackInfo?,
    large: Boolean,
    showSource: Boolean = true,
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
                Text(
                    text = src.uppercase(Locale.getDefault()),
                    color = Color.White.copy(alpha = 0.30f),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 1.6.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(totalSec / 60, totalSec % 60)
}
