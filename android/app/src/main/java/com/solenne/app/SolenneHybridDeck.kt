package com.solenne.app

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private val DeckBg = Color(0xFF000000)
private val DeckTileBg = Color(0xFF141418)
private val DeckTileBorder = Color(0x26FFFFFF)
private val DeckActiveBg = Color(0xFFF5F5F7)
private val DeckActiveInk = Color(0xFF09090B)
private val DeckText = Color(0xFFF5F5F7)
private val DeckTextMuted = Color(0x88F5F5F7)

private const val GRID_COLS = 8
private const val GRID_ROWS = 3

private object AppIconCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun decode(dataUrl: String): ImageBitmap? {
        if (dataUrl.isBlank()) return null
        cache[dataUrl]?.let { return it }
        val b64 = dataUrl.substringAfter("base64,", "")
        if (b64.isBlank()) return null
        return runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            bmp.asImageBitmap().also { cache[dataUrl] = it }
        }.getOrNull()
    }
}

private fun parseDeckSize(size: String): Pair<Int, Int> {
    val parts = size.trim().lowercase().split("x")
    val cs = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(1, GRID_COLS) ?: 1
    val rs = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, GRID_ROWS) ?: 1
    return cs to rs
}

private fun isSliderAction(action: String): Boolean =
    action == "widget_volume" || action == "widget_brightness"

@Composable
fun SolenneHybridDeckScreen(
    ui: SolenneUiState,
    onTriggerDeck: (buttonId: String, confirmed: Boolean) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSetVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleMicMute: () -> Unit,
    onSetAppVolume: (String, Int) -> Unit,
    onToggleAppMute: (String) -> Unit,
    onSetMonitorBrightness: (target: String, pct: Int, linkedMode: String) -> Unit,
    onSwitchDisplayMode: (String) -> Unit,
    onSystemToggle: (String) -> Unit,
    initialNote: String = "",
    onSaveNote: (String) -> Unit = {},
    onSendClipboardToPc: (String) -> Unit = {},
    onFocusWindow: (Long) -> Unit = {},
    onCloseWindow: (Long) -> Unit = {},
    onToggleAutoContext: (Boolean) -> Unit = {},
    onResumeAutoContext: () -> Unit = {},
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val profiles = ui.deckProfiles
    val activeProfile = profiles.find { it.name == ui.deckActiveProfile } ?: profiles.firstOrNull()
    val pages = activeProfile?.pages.orEmpty()

    var activePageIndex by remember(activeProfile?.id) { mutableIntStateOf(0) }
    val safePageIdx = activePageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val currentPage = pages.getOrNull(safePageIdx)

    var pendingPowerBtn by remember { mutableStateOf<DeckButtonInfo?>(null) }
    var showDisplayPopup by remember { mutableStateOf(false) }
    var showWindowsPopup by remember { mutableStateOf(false) }
    var showClipboardPopup by remember { mutableStateOf(false) }
    var showMixerPopup by remember { mutableStateOf(false) }
    var showBrightPopup by remember { mutableStateOf(false) }

    // Multi-display brightness state (1 monitor = single M1, 2+ monitors = swipe between M1 / M2 / Both)
    val activeMonitors = ui.systemStats?.monitors.orEmpty()
    val hasDualMonitors = activeMonitors.size >= 2
    val m1Info = activeMonitors.getOrNull(0)
    val m2Info = activeMonitors.getOrNull(1)
    var brightTargetIdx by remember { mutableIntStateOf(0) } // 0 = M1, 1 = M2, 2 = Both
    LaunchedEffect(hasDualMonitors) {
        if (!hasDualMonitors) brightTargetIdx = 0
    }
    var localVolume by remember(ui.volume) { mutableIntStateOf(ui.volume.coerceIn(0, 100)) }
    var m1Bright by remember(m1Info?.brightness) { mutableIntStateOf((m1Info?.brightness ?: 75).coerceIn(0, 100)) }
    var m2Bright by remember(m2Info?.brightness) { mutableIntStateOf((m2Info?.brightness ?: 75).coerceIn(0, 100)) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeckBg)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: brand + profile switcher + page pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "DECK",
                    color = DeckTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    profiles.forEach { prof ->
                        val selected = prof.name == activeProfile?.name
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .clip(CircleShape)
                                .background(if (selected) DeckActiveBg else Color(0x14FFFFFF))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectProfile(prof.name)
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = prof.name,
                                color = if (selected) DeckActiveInk else DeckTextMuted,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (pages.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pages.forEachIndexed { idx, pg ->
                            val selected = idx == safePageIdx
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) DeckActiveBg else Color(0x14FFFFFF))
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        activePageIndex = idx
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    color = if (selected) DeckActiveInk else DeckTextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = currentPage?.name ?: "Page 1",
                        color = DeckTextMuted,
                        fontSize = 11.sp,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // 1:1 8x3 Square Grid Canvas (blank page stays strictly blank)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                val gap = 8.dp
                val cellW = (maxWidth - gap * (GRID_COLS - 1)) / GRID_COLS
                val cellH = (maxHeight - gap * (GRID_ROWS - 1)) / GRID_ROWS

                val buttons = currentPage?.buttons.orEmpty()
                buttons.forEach { btn ->
                    val (cs, rs) = parseDeckSize(btn.size)
                    val col = btn.col.coerceIn(0, GRID_COLS - cs)
                    val row = btn.row.coerceIn(0, GRID_ROWS - rs)

                    val tileW = cellW * cs + gap * (cs - 1)
                    val tileH = cellH * rs + gap * (rs - 1)
                    val offsetX = (cellW + gap) * col
                    val offsetY = (cellH + gap) * row

                    Box(
                        modifier = Modifier
                            .offset(x = offsetX, y = offsetY)
                            .size(width = tileW, height = tileH),
                    ) {
                        if (isSliderAction(btn.action)) {
                            val isVol = btn.action == "widget_volume"
                            val isHoriz = cs > rs
                            val isSlim = cs == 1 && rs > 1
                            if (isVol) {
                                UnifiedDeckSlider(
                                    label = if (ui.isMuted) "Muted" else btn.name,
                                    icon = if (ui.isMuted) "vol_mute" else btn.icon,
                                    value = if (ui.isMuted) 0 else localVolume,
                                    isHorizontal = isHoriz,
                                    isSlim = isSlim,
                                    onLongPress = { showMixerPopup = true },
                                    onValueChange = { nextPct ->
                                        localVolume = nextPct
                                        onSetVolume(nextPct)
                                    },
                                )
                            } else {
                                val target = if (!hasDualMonitors) 0 else brightTargetIdx.coerceIn(0, 2)
                                val pct = when (target) {
                                    0 -> m1Bright
                                    1 -> m2Bright
                                    else -> ((m1Bright + m2Bright) / 2f).roundToInt()
                                }
                                val brightLabel = when {
                                    !hasDualMonitors -> btn.name
                                    target == 0 -> if (isSlim) "M1" else (m1Info?.name?.take(12)?.ifBlank { "Display 1" } ?: "Display 1")
                                    target == 1 -> if (isSlim) "M2" else (m2Info?.name?.take(12)?.ifBlank { "Display 2" } ?: "Display 2")
                                    else -> if (isSlim) "Both" else "Both Displays"
                                }
                                val swipeNudge = remember { Animatable(0f) }
                                val swipeScope = rememberCoroutineScope()
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            if (isHoriz) {
                                                translationY = swipeNudge.value
                                            } else {
                                                translationX = swipeNudge.value
                                            }
                                        },
                                ) {
                                    UnifiedDeckSlider(
                                        label = brightLabel,
                                        icon = btn.icon,
                                        value = pct,
                                        isHorizontal = isHoriz,
                                        isSlim = isSlim,
                                        onCrossSwipe = if (hasDualMonitors) { dir ->
                                            brightTargetIdx = (brightTargetIdx + dir + 3) % 3
                                            swipeScope.launch {
                                                swipeNudge.snapTo(if (dir > 0) -22f else 22f)
                                                swipeNudge.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.58f,
                                                        stiffness = Spring.StiffnessMedium,
                                                    ),
                                                )
                                            }
                                        } else null,
                                        onLongPress = if (hasDualMonitors) {
                                            { showBrightPopup = true }
                                        } else null,
                                        onValueChange = { nextPct ->
                                            when (target) {
                                                0 -> {
                                                    m1Bright = nextPct
                                                    onSetMonitorBrightness("m1", nextPct, "sync")
                                                }
                                                1 -> {
                                                    m2Bright = nextPct
                                                    onSetMonitorBrightness("m2", nextPct, "sync")
                                                }
                                                else -> {
                                                    m1Bright = nextPct
                                                    m2Bright = nextPct
                                                    onSetMonitorBrightness("both", nextPct, "sync")
                                                }
                                            }
                                        },
                                    )
                                    // Subtle 3-dot display target indicator (M1 / M2 / Both) when 2+ monitors active
                                    if (hasDualMonitors) {
                                        val dotInk = if ((!isHoriz && pct > 12) || (isHoriz && pct > 52)) DeckActiveInk else DeckText
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            for (dotIdx in 0..2) {
                                                val activeDot = dotIdx == target
                                                Box(
                                                    modifier = Modifier
                                                        .width(if (activeDot) 9.dp else 3.5.dp)
                                                        .height(3.dp)
                                                        .clip(CircleShape)
                                                        .background(dotInk.copy(alpha = if (activeDot) 0.85f else 0.28f)),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val isPlaying = ui.playback.state.equals("playing", ignoreCase = true)
                            val isActiveToggle = when (btn.action) {
                                "mic_mute" -> ui.micMuted
                                "mute_audio" -> ui.isMuted
                                "night_light", "night_light_toggle" -> ui.nightLightOn
                                "dnd_toggle", "dnd" -> ui.dndOn
                                "win_dark_mode" -> ui.darkModeOn
                                else -> false
                            }
                            val liveIcon = when {
                                btn.action == "mic_mute" && ui.micMuted -> "mic_off"
                                btn.action == "media_play_pause" && isPlaying -> "pause"
                                else -> btn.icon
                            }
                            DeckButtonTile(
                                btn = btn,
                                iconOverride = liveIcon,
                                isActive = isActiveToggle,
                                isSubtleActive = btn.action == "media_play_pause" && isPlaying,
                                isWide = cs > rs,
                                isCompactSquare = cs == 1 && rs == 1,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    when (btn.action) {
                                        "display_mode" -> showDisplayPopup = true
                                        "open_windows" -> showWindowsPopup = true
                                        "open_clipboard" -> showClipboardPopup = true
                                        "mute_audio" -> onToggleMute()
                                        "mic_mute" -> onToggleMicMute()
                                        "shutdown", "restart", "hibernate", "sign_out", "sleep" -> {
                                            if (!ui.deckPowerEnabled) return@DeckButtonTile
                                            if (ui.deckConfirmPower) {
                                                pendingPowerBtn = btn
                                            } else {
                                                onTriggerDeck(btn.id, true)
                                            }
                                        }
                                        else -> onTriggerDeck(btn.id, false)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // Power Confirmation Overlay
        pendingPowerBtn?.let { btn ->
            DeckModalOverlay(
                title = "Confirm ${btn.name}",
                subtitle = "This will execute ${btn.name} on your connected PC immediately.",
                onDismiss = { pendingPowerBtn = null },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { pendingPowerBtn = null }) {
                        Text("Cancel", color = DeckTextMuted)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val id = btn.id
                            pendingPowerBtn = null
                            onTriggerDeck(id, true)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DeckActiveBg,
                            contentColor = DeckActiveInk,
                        ),
                    ) {
                        Text(btn.name, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Hold-on-Volume App Audio Mixer Modal (smooth fade + spring scale bloom)
        AnimatedVisibility(
            visible = showMixerPopup,
            enter = fadeIn(tween(200, easing = AppleFluidEasing)) + scaleIn(initialScale = 0.92f, animationSpec = tween(240, easing = AppleFluidEasing)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.94f, animationSpec = tween(150)),
            modifier = Modifier.fillMaxSize(),
        ) {
            DeckModalOverlay(
                title = "Volume Mixer",
                subtitle = "Master & active PC applications",
                onDismiss = { showMixerPopup = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Master Volume row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SolenneInlineSlider(
                                value = (if (ui.isMuted) 0 else localVolume) / 100f,
                                onValueChange = { f ->
                                    val p = (f * 100f).roundToInt().coerceIn(0, 100)
                                    localVolume = p
                                    onSetVolume(p)
                                },
                                label = "Master",
                                valueLabel = if (ui.isMuted) "Muted" else "$localVolume%",
                                trackColor = DeckTileBg,
                                borderColor = DeckTileBorder,
                                fillColor = DeckActiveBg,
                                handleColor = DeckActiveInk,
                                textColor = DeckText,
                                activeTextColor = DeckActiveInk,
                                activeDotColor = DeckActiveInk.copy(alpha = 0.25f),
                                height = 38.dp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (ui.isMuted) DeckActiveBg else DeckTileBg)
                                .border(1.dp, DeckTileBorder, RoundedCornerShape(10.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleMute()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            TileVisualIcon(
                                iconName = if (ui.isMuted) "vol_mute" else "vol",
                                appBitmap = null,
                                size = 16.dp,
                                tint = if (ui.isMuted) DeckActiveInk else DeckText,
                            )
                        }
                    }

                    if (ui.audioSessions.isEmpty()) {
                        Text(
                            text = "No active audio apps on PC",
                            color = DeckTextMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        ui.audioSessions.forEach { app ->
                            var appLocalVol by remember(app.id, app.volume) {
                                mutableIntStateOf(app.volume.coerceIn(0, 100))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    SolenneInlineSlider(
                                        value = (if (app.muted) 0 else appLocalVol) / 100f,
                                        onValueChange = { f ->
                                            val p = (f * 100f).roundToInt().coerceIn(0, 100)
                                            appLocalVol = p
                                            onSetAppVolume(app.id, p)
                                        },
                                        label = app.name,
                                        valueLabel = if (app.muted) "Muted" else "$appLocalVol%",
                                        trackColor = DeckTileBg,
                                        borderColor = DeckTileBorder,
                                        fillColor = DeckActiveBg,
                                        handleColor = DeckActiveInk,
                                        textColor = DeckText,
                                        activeTextColor = DeckActiveInk,
                                        activeDotColor = DeckActiveInk.copy(alpha = 0.25f),
                                        height = 38.dp,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (app.muted) DeckActiveBg else DeckTileBg)
                                        .border(1.dp, DeckTileBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleAppMute(app.id)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    TileVisualIcon(
                                        iconName = if (app.muted) "vol_mute" else "vol",
                                        appBitmap = null,
                                        size = 16.dp,
                                        tint = if (app.muted) DeckActiveInk else DeckText,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Hold-on-Brightness Multi-Display Modal (smooth fade + spring scale bloom)
        AnimatedVisibility(
            visible = showBrightPopup && hasDualMonitors,
            enter = fadeIn(tween(200, easing = AppleFluidEasing)) + scaleIn(initialScale = 0.92f, animationSpec = tween(240, easing = AppleFluidEasing)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.94f, animationSpec = tween(150)),
            modifier = Modifier.fillMaxSize(),
        ) {
            DeckModalOverlay(
                title = "Display Brightness",
                subtitle = "Swipe the brightness tile to quick-switch displays",
                onDismiss = { showBrightPopup = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SolenneInlineSlider(
                        value = m1Bright / 100f,
                        onValueChange = { f ->
                            val p = (f * 100f).roundToInt().coerceIn(0, 100)
                            m1Bright = p
                            onSetMonitorBrightness("m1", p, "sync")
                        },
                        label = m1Info?.name?.ifBlank { "Display 1" } ?: "Display 1",
                        valueLabel = "$m1Bright%",
                        trackColor = DeckTileBg,
                        borderColor = DeckTileBorder,
                        fillColor = DeckActiveBg,
                        handleColor = DeckActiveInk,
                        textColor = DeckText,
                        activeTextColor = DeckActiveInk,
                        activeDotColor = DeckActiveInk.copy(alpha = 0.25f),
                        height = 38.dp,
                    )
                    SolenneInlineSlider(
                        value = m2Bright / 100f,
                        onValueChange = { f ->
                            val p = (f * 100f).roundToInt().coerceIn(0, 100)
                            m2Bright = p
                            onSetMonitorBrightness("m2", p, "sync")
                        },
                        label = m2Info?.name?.ifBlank { "Display 2" } ?: "Display 2",
                        valueLabel = "$m2Bright%",
                        trackColor = DeckTileBg,
                        borderColor = DeckTileBorder,
                        fillColor = DeckActiveBg,
                        handleColor = DeckActiveInk,
                        textColor = DeckText,
                        activeTextColor = DeckActiveInk,
                        activeDotColor = DeckActiveInk.copy(alpha = 0.25f),
                        height = 38.dp,
                    )
                    val bothAvg = ((m1Bright + m2Bright) / 2f).roundToInt()
                    SolenneInlineSlider(
                        value = bothAvg / 100f,
                        onValueChange = { f ->
                            val p = (f * 100f).roundToInt().coerceIn(0, 100)
                            m1Bright = p
                            m2Bright = p
                            onSetMonitorBrightness("both", p, "sync")
                        },
                        label = "Both Displays",
                        valueLabel = "$bothAvg%",
                        trackColor = DeckTileBg,
                        borderColor = DeckTileBorder,
                        fillColor = DeckActiveBg,
                        handleColor = DeckActiveInk,
                        textColor = DeckText,
                        activeTextColor = DeckActiveInk,
                        activeDotColor = DeckActiveInk.copy(alpha = 0.25f),
                        height = 38.dp,
                    )
                }
            }
        }

        // Display Switcher Popup
        if (showDisplayPopup) {
            DeckModalOverlay(
                title = "Display Mode",
                subtitle = "Choose Windows display topology",
                onDismiss = { showDisplayPopup = false },
            ) {
                val modes = listOf("internal" to "PC Screen Only", "clone" to "Duplicate", "extend" to "Extend", "external" to "Second Screen Only")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes.forEach { (key, label) ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(DeckTileBg)
                                .border(1.dp, DeckTileBorder, RoundedCornerShape(10.dp))
                                .clickable {
                                    onSwitchDisplayMode(key)
                                    showDisplayPopup = false
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(label, color = DeckText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // Open Windows Popup
        if (showWindowsPopup) {
            DeckModalOverlay(
                title = "Open Windows",
                subtitle = "Tap to focus on PC",
                onDismiss = { showWindowsPopup = false },
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ui.openWindows.forEach { win ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(DeckTileBg)
                                .clickable {
                                    onFocusWindow(win.hwnd)
                                    showWindowsPopup = false
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = win.title.ifBlank { win.process },
                                color = DeckText,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "×",
                                color = DeckTextMuted,
                                fontSize = 16.sp,
                                modifier = Modifier
                                    .clickable { onCloseWindow(win.hwnd) }
                                    .padding(start = 10.dp),
                            )
                        }
                    }
                }
            }
        }

        // Clipboard Sync Popup
        if (showClipboardPopup) {
            DeckModalOverlay(
                title = "Clipboard History",
                subtitle = "Tap an entry to send to PC",
                onDismiss = { showClipboardPopup = false },
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ui.clipboardItems.forEach { item ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(DeckTileBg)
                                .clickable {
                                    onSendClipboardToPc(item.text)
                                    showClipboardPopup = false
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = item.text,
                                color = DeckText,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckButtonTile(
    btn: DeckButtonInfo,
    iconOverride: String = btn.icon,
    isActive: Boolean = false,
    isSubtleActive: Boolean = false,
    isWide: Boolean,
    isCompactSquare: Boolean = false,
    onClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var tapFlash by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed || tapFlash) 0.94f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "tileScale",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isActive && (pressed || tapFlash) -> Color(0xFFDCDCE2)
            isActive -> DeckActiveBg
            pressed || tapFlash -> Color(0xFF2A2A34)
            else -> DeckTileBg
        },
        animationSpec = tween(durationMillis = 150),
        label = "tileBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isActive -> DeckActiveBg
            pressed || tapFlash -> Color(0xCCFFFFFF)
            isSubtleActive -> Color(0x66FFFFFF)
            else -> DeckTileBorder
        },
        animationSpec = tween(durationMillis = 140),
        label = "tileBorder",
    )
    val inkColor by animateColorAsState(
        targetValue = if (isActive) DeckActiveInk else DeckText,
        animationSpec = tween(durationMillis = 150),
        label = "tileInk",
    )

    val appBitmap = remember(btn.iconDataUrl) { AppIconCache.decode(btn.iconDataUrl) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(if (pressed || tapFlash) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    scope.launch {
                        tapFlash = true
                        delay(130)
                        tapFlash = false
                    }
                    onClick()
                },
            )
            .padding(horizontal = if (isCompactSquare) 5.dp else 10.dp, vertical = if (isCompactSquare) 6.dp else 8.dp),
        contentAlignment = if (isWide) Alignment.CenterStart else Alignment.Center,
    ) {
        // Subtle top-right active dot for live toggle / playing confirmation from across the desk
        if (isActive || isSubtleActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (isActive) DeckActiveInk else DeckActiveBg),
            )
        }

        if (isWide) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TileVisualIcon(iconOverride, appBitmap, 22.dp, inkColor)
                Text(
                    text = btn.name,
                    color = inkColor,
                    fontSize = 12.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                TileVisualIcon(iconOverride, appBitmap, if (isCompactSquare) 20.dp else 22.dp, inkColor)
                Spacer(Modifier.height(if (isCompactSquare) 4.dp else 6.dp))
                Text(
                    text = btn.name,
                    color = inkColor,
                    fontSize = if (isCompactSquare) 10.sp else 11.5.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun UnifiedDeckSlider(
    label: String,
    icon: String,
    value: Int,
    isHorizontal: Boolean,
    isSlim: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onCrossSwipe: ((Int) -> Unit)? = null,
    onValueChange: (Int) -> Unit,
) {
    val clamped = value.coerceIn(0, 100)
    val fraction = clamped / 100f
    val latestValue by rememberUpdatedState(clamped)
    val latestOnChange by rememberUpdatedState(onValueChange)

    val handleFracChange: (Float) -> Unit = { f ->
        val pct = (f * 100f).roundToInt().coerceIn(0, 100)
        if (pct != latestValue) {
            latestOnChange(pct)
        }
    }

    if (isHorizontal) {
        val iconTint = if (fraction > 0.22f) DeckActiveInk else DeckText
        SolenneInlineSlider(
            value = fraction,
            onValueChange = handleFracChange,
            label = label,
            valueLabel = "$clamped%",
            leadingIcon = { TileVisualIcon(icon, null, 16.dp, iconTint) },
            showTicks = true,
            trackColor = DeckTileBg,
            borderColor = DeckTileBorder,
            fillColor = DeckActiveBg,
            handleColor = DeckActiveInk,
            textColor = DeckText,
            activeTextColor = DeckActiveInk,
            activeDotColor = DeckActiveInk.copy(alpha = 0.25f),
            cornerRadius = 14.dp,
            fillContainer = true,
            onLongPress = onLongPress,
            onCrossSwipe = onCrossSwipe,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        val iconTint = if (fraction > 0.82f) DeckActiveInk else DeckText
        SolenneInlineVerticalSlider(
            value = fraction,
            onValueChange = handleFracChange,
            label = label,
            valueLabel = "$clamped%",
            topIcon = { TileVisualIcon(icon, null, if (isSlim) 15.dp else 17.dp, iconTint) },
            isSlim = isSlim,
            showTicks = true,
            trackColor = DeckTileBg,
            borderColor = DeckTileBorder,
            fillColor = DeckActiveBg,
            handleColor = DeckActiveInk,
            textColor = DeckText,
            activeTextColor = DeckActiveInk,
            activeDotColor = DeckActiveInk.copy(alpha = 0.25f),
            cornerRadius = 14.dp,
            onLongPress = onLongPress,
            onCrossSwipe = onCrossSwipe,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun TileVisualIcon(
    iconName: String,
    appBitmap: ImageBitmap?,
    size: androidx.compose.ui.unit.Dp,
    tint: Color,
) {
    if (appBitmap != null) {
        Image(
            bitmap = appBitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(4.dp)),
        )
    } else {
        Canvas(modifier = Modifier.size(size)) {
            drawUnifiedStrokeIcon(iconName, tint)
        }
    }
}

/**
 * Stroke-1.8 vector icon set keyed by the exact same icon names as PC deck_studio.
 */
private fun DrawScope.drawUnifiedStrokeIcon(name: String, color: Color) {
    val s = size.minDimension / 24f
    val stroke = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * s, y * s)

    when (name) {
        "sun" -> {
            drawCircle(color, radius = 4f * s, center = p(12f, 12f), style = stroke)
            listOf(
                p(12f, 2f) to p(12f, 4.5f),
                p(12f, 19.5f) to p(12f, 22f),
                p(2f, 12f) to p(4.5f, 12f),
                p(19.5f, 12f) to p(22f, 12f),
                p(4.9f, 4.9f) to p(6.6f, 6.6f),
                p(17.4f, 17.4f) to p(19.1f, 19.1f),
                p(4.9f, 19.1f) to p(6.6f, 17.4f),
                p(17.4f, 6.6f) to p(19.1f, 4.9f),
            ).forEach { (a, b) -> drawLine(color, a, b, strokeWidth = stroke.width, cap = StrokeCap.Round) }
        }
        "moon" -> {
            val path = Path().apply {
                moveTo(20f * s, 13f * s)
                cubicTo(19f * s, 18f * s, 14f * s, 21f * s, 9f * s, 20f * s)
                cubicTo(4f * s, 19f * s, 2f * s, 13f * s, 4f * s, 8f * s)
                cubicTo(5.5f * s, 5f * s, 9f * s, 3f * s, 12f * s, 3.5f * s)
                cubicTo(9.5f * s, 7f * s, 10.5f * s, 13f * s, 15f * s, 14.5f * s)
                cubicTo(17f * s, 15f * s, 18.8f * s, 14.3f * s, 20f * s, 13f * s)
                close()
            }
            drawPath(path, color, style = stroke)
        }
        "vol", "vol_up", "vol_down", "vol_mute" -> {
            val spk = Path().apply {
                moveTo(11f * s, 5f * s)
                lineTo(6f * s, 9f * s)
                lineTo(2.5f * s, 9f * s)
                lineTo(2.5f * s, 15f * s)
                lineTo(6f * s, 15f * s)
                lineTo(11f * s, 19f * s)
                close()
            }
            drawPath(spk, color, style = stroke)
            when (name) {
                "vol_mute" -> {
                    drawLine(color, p(16f, 9f), p(21.5f, 15f), stroke.width, StrokeCap.Round)
                    drawLine(color, p(21.5f, 9f), p(16f, 15f), stroke.width, StrokeCap.Round)
                }
                "vol_down" -> drawLine(color, p(15.5f, 12f), p(21.5f, 12f), stroke.width, StrokeCap.Round)
                "vol_up" -> {
                    drawLine(color, p(15.5f, 12f), p(21.5f, 12f), stroke.width, StrokeCap.Round)
                    drawLine(color, p(18.5f, 9f), p(18.5f, 15f), stroke.width, StrokeCap.Round)
                }
                else -> {
                    drawArc(color, -45f, 90f, false, p(12f, 8f), Size(7f * s, 8f * s), style = stroke)
                    drawArc(color, -45f, 90f, false, p(11f, 5f), Size(11f * s, 14f * s), style = stroke)
                }
            }
        }
        "mic" -> {
            drawRoundRect(color, p(9f, 2.5f), Size(6f * s, 11f * s), CornerRadius(3f * s), style = stroke)
            drawArc(color, 0f, 180f, false, p(5f, 6f), Size(14f * s, 12f * s), style = stroke)
            drawLine(color, p(12f, 18f), p(12f, 21.5f), stroke.width, StrokeCap.Round)
        }
        "mic_off" -> {
            drawRoundRect(color, p(9f, 2.5f), Size(6f * s, 11f * s), CornerRadius(3f * s), style = stroke)
            drawArc(color, 0f, 180f, false, p(5f, 6f), Size(14f * s, 12f * s), style = stroke)
            drawLine(color, p(12f, 18f), p(12f, 21.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(3.5f, 3.5f), p(20.5f, 20.5f), stroke.width, StrokeCap.Round)
        }
        "pause" -> {
            drawRoundRect(color, p(6f, 4.5f), Size(4f * s, 15f * s), CornerRadius(1.2f * s), style = stroke)
            drawRoundRect(color, p(14f, 4.5f), Size(4f * s, 15f * s), CornerRadius(1.2f * s), style = stroke)
        }
        "play" -> {
            val path = Path().apply {
                moveTo(6f * s, 4.5f * s)
                lineTo(19.5f * s, 12f * s)
                lineTo(6f * s, 19.5f * s)
                close()
            }
            drawPath(path, color, style = stroke)
        }
        "skip_next" -> {
            val path = Path().apply {
                moveTo(5f * s, 4.5f * s)
                lineTo(15f * s, 12f * s)
                lineTo(5f * s, 19.5f * s)
                close()
            }
            drawPath(path, color, style = stroke)
            drawLine(color, p(19f, 5f), p(19f, 19f), stroke.width, StrokeCap.Round)
        }
        "skip_prev" -> {
            val path = Path().apply {
                moveTo(19f * s, 4.5f * s)
                lineTo(9f * s, 12f * s)
                lineTo(19f * s, 19.5f * s)
                close()
            }
            drawPath(path, color, style = stroke)
            drawLine(color, p(5f, 5f), p(5f, 19f), stroke.width, StrokeCap.Round)
        }
        "lock" -> {
            drawRoundRect(color, p(4f, 11f), Size(16f * s, 10f * s), CornerRadius(2.5f * s), style = stroke)
            drawArc(color, 180f, 180f, false, p(8f, 3.5f), Size(8f * s, 14f * s), style = stroke)
        }
        "power" -> {
            drawArc(color, -60f, 300f, false, p(3.5f, 4.5f), Size(17f * s, 17f * s), style = stroke)
            drawLine(color, p(12f, 2.5f), p(12f, 12f), stroke.width, StrokeCap.Round)
        }
        "monitor", "desktop" -> {
            drawRoundRect(color, p(2.5f, 3.5f), Size(19f * s, 13f * s), CornerRadius(2f * s), style = stroke)
            drawLine(color, p(8f, 20.5f), p(16f, 20.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(12f, 16.5f), p(12f, 20.5f), stroke.width, StrokeCap.Round)
        }
        "windows" -> {
            drawRoundRect(color, p(3f, 3f), Size(7.5f * s, 7.5f * s), CornerRadius(1.2f * s), style = stroke)
            drawRoundRect(color, p(13.5f, 3f), Size(7.5f * s, 7.5f * s), CornerRadius(1.2f * s), style = stroke)
            drawRoundRect(color, p(3f, 13.5f), Size(7.5f * s, 7.5f * s), CornerRadius(1.2f * s), style = stroke)
            drawRoundRect(color, p(13.5f, 13.5f), Size(7.5f * s, 7.5f * s), CornerRadius(1.2f * s), style = stroke)
        }
        "terminal" -> {
            drawLine(color, p(4f, 6f), p(10f, 11.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(10f, 11.5f), p(4f, 17f), stroke.width, StrokeCap.Round)
            drawLine(color, p(12f, 18.5f), p(20f, 18.5f), stroke.width, StrokeCap.Round)
        }
        "folder" -> {
            val path = Path().apply {
                moveTo(3f * s, 6f * s)
                lineTo(9.5f * s, 6f * s)
                lineTo(11.5f * s, 8.5f * s)
                lineTo(21f * s, 8.5f * s)
                lineTo(21f * s, 19f * s)
                lineTo(3f * s, 19f * s)
                close()
            }
            drawPath(path, color, style = stroke)
        }
        "globe" -> {
            drawCircle(color, radius = 9f * s, center = p(12f, 12f), style = stroke)
            drawLine(color, p(3f, 12f), p(21f, 12f), stroke.width, StrokeCap.Round)
            drawOval(color, p(8f, 3f), Size(8f * s, 18f * s), style = stroke)
        }
        "clipboard" -> {
            drawRoundRect(color, p(8f, 2.5f), Size(8f * s, 3.5f * s), CornerRadius(1f * s), style = stroke)
            drawRoundRect(color, p(4.5f, 4.5f), Size(15f * s, 17f * s), CornerRadius(2f * s), style = stroke)
        }
        "camera" -> {
            drawRoundRect(color, p(2.5f, 6.5f), Size(19f * s, 13.5f * s), CornerRadius(2.5f * s), style = stroke)
            drawCircle(color, radius = 3.6f * s, center = p(12f, 13.2f), style = stroke)
        }
        "bell_off" -> {
            drawArc(color, 180f, 180f, false, p(6f, 3.5f), Size(12f * s, 12f * s), style = stroke)
            drawLine(color, p(4f, 17f), p(20f, 17f), stroke.width, StrokeCap.Round)
            drawLine(color, p(3f, 3f), p(21f, 21f), stroke.width, StrokeCap.Round)
        }
        "activity" -> {
            val path = Path().apply {
                moveTo(2f * s, 12f * s)
                lineTo(6.5f * s, 12f * s)
                lineTo(9.5f * s, 4f * s)
                lineTo(14.5f * s, 20f * s)
                lineTo(17.5f * s, 12f * s)
                lineTo(22f * s, 12f * s)
            }
            drawPath(path, color, style = stroke)
        }
        "zap" -> {
            val path = Path().apply {
                moveTo(13f * s, 2.5f * s)
                lineTo(4f * s, 13.5f * s)
                lineTo(12f * s, 13.5f * s)
                lineTo(11f * s, 21.5f * s)
                lineTo(20f * s, 10.5f * s)
                lineTo(12f * s, 10.5f * s)
                close()
            }
            drawPath(path, color, style = stroke)
        }
        "youtube" -> {
            drawRoundRect(color, p(2.5f, 5f), Size(19f * s, 14f * s), CornerRadius(4f * s), style = stroke)
            val tri = Path().apply {
                moveTo(10f * s, 9.2f * s)
                lineTo(15.8f * s, 12f * s)
                lineTo(10f * s, 14.8f * s)
                close()
            }
            drawPath(tri, color, style = stroke)
        }
        "github" -> {
            drawCircle(color, radius = 8.5f * s, center = p(12f, 12f), style = stroke)
            drawCircle(color, radius = 1.4f * s, center = p(9f, 9f), style = stroke)
            drawCircle(color, radius = 1.4f * s, center = p(15f, 9f), style = stroke)
            drawCircle(color, radius = 1.4f * s, center = p(12f, 15.5f), style = stroke)
            drawLine(color, p(9f, 10.4f), p(12f, 14.1f), stroke.width, StrokeCap.Round)
            drawLine(color, p(15f, 10.4f), p(12f, 14.1f), stroke.width, StrokeCap.Round)
        }
        "spotify" -> {
            drawCircle(color, radius = 9.5f * s, center = p(12f, 12f), style = stroke)
            drawArc(color, -125f, 70f, false, p(6f, 8.2f), Size(12f * s, 6f * s), style = stroke)
            drawArc(color, -125f, 70f, false, p(7.2f, 11.4f), Size(9.6f * s, 5f * s), style = stroke)
            drawArc(color, -125f, 70f, false, p(8.4f, 14.4f), Size(7.2f * s, 4f * s), style = stroke)
        }
        "discord" -> {
            drawRoundRect(color, p(3f, 5.5f), Size(18f * s, 12.5f * s), CornerRadius(5f * s), style = stroke)
            drawCircle(color, radius = 1.5f * s, center = p(9.2f, 12f), style = stroke)
            drawCircle(color, radius = 1.5f * s, center = p(14.8f, 12f), style = stroke)
            drawLine(color, p(8.5f, 18f), p(7f, 20f), stroke.width, StrokeCap.Round)
            drawLine(color, p(15.5f, 18f), p(17f, 20f), stroke.width, StrokeCap.Round)
        }
        "x_social" -> {
            drawLine(color, p(4.5f, 4.5f), p(19.5f, 19.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(19.5f, 4.5f), p(4.5f, 19.5f), stroke.width, StrokeCap.Round)
        }
        "instagram" -> {
            drawRoundRect(color, p(3f, 3f), Size(18f * s, 18f * s), CornerRadius(5f * s), style = stroke)
            drawCircle(color, radius = 4f * s, center = p(12f, 12f), style = stroke)
            drawCircle(color, radius = 1f * s, center = p(17.2f, 6.8f))
        }
        "reddit" -> {
            drawOval(color, p(4.5f, 8f), Size(15f * s, 12f * s), style = stroke)
            drawLine(color, p(12f, 8f), p(14f, 3.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(14f, 3.5f), p(18f, 4.5f), stroke.width, StrokeCap.Round)
            drawCircle(color, radius = 1.1f * s, center = p(9.5f, 13.5f))
            drawCircle(color, radius = 1.1f * s, center = p(14.5f, 13.5f))
        }
        "netflix" -> {
            val nPath = Path().apply {
                moveTo(6.5f * s, 20f * s)
                lineTo(6.5f * s, 4f * s)
                lineTo(17.5f * s, 20f * s)
                lineTo(17.5f * s, 4f * s)
            }
            drawPath(nPath, color, style = stroke)
        }
        "whatsapp" -> {
            drawArc(color, 150f, 300f, false, p(3f, 3f), Size(18f * s, 18f * s), style = stroke)
            drawLine(color, p(4.2f, 16.5f), p(3f, 21f), stroke.width, StrokeCap.Round)
            drawLine(color, p(3f, 21f), p(7.6f, 19.8f), stroke.width, StrokeCap.Round)
            drawArc(color, 25f, 110f, false, p(7.5f, 7.5f), Size(9f * s, 9f * s), style = stroke)
        }
        "gmail" -> {
            drawRoundRect(color, p(2.5f, 4.5f), Size(19f * s, 15f * s), CornerRadius(2f * s), style = stroke)
            drawLine(color, p(3.5f, 6f), p(12f, 13f), stroke.width, StrokeCap.Round)
            drawLine(color, p(20.5f, 6f), p(12f, 13f), stroke.width, StrokeCap.Round)
        }
        "chatgpt" -> {
            drawCircle(color, radius = 9f * s, center = p(12f, 12f), style = stroke)
            drawCircle(color, radius = 3f * s, center = p(12f, 12f), style = stroke)
            drawLine(color, p(12f, 3f), p(12f, 6.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(12f, 17.5f), p(12f, 21f), stroke.width, StrokeCap.Round)
            drawLine(color, p(4.5f, 7.8f), p(7.5f, 9.6f), stroke.width, StrokeCap.Round)
            drawLine(color, p(16.5f, 14.4f), p(19.5f, 16.2f), stroke.width, StrokeCap.Round)
        }
        "notion" -> {
            drawRoundRect(color, p(4f, 3f), Size(16f * s, 18f * s), CornerRadius(2f * s), style = stroke)
            val nPath = Path().apply {
                moveTo(8.5f * s, 16f * s)
                lineTo(8.5f * s, 8f * s)
                lineTo(15.5f * s, 16f * s)
                lineTo(15.5f * s, 8f * s)
            }
            drawPath(nPath, color, style = stroke)
        }
        "figma" -> {
            drawRoundRect(color, p(7f, 3f), Size(10f * s, 5f * s), CornerRadius(2.5f * s), style = stroke)
            drawRoundRect(color, p(7f, 8f), Size(5f * s, 5f * s), CornerRadius(2.5f * s), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(14.5f, 10.5f), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(9.5f, 16.5f), style = stroke)
        }
        "twitch" -> {
            val tw = Path().apply {
                moveTo(4f * s, 3f * s)
                lineTo(20f * s, 3f * s)
                lineTo(20f * s, 14f * s)
                lineTo(16f * s, 18f * s)
                lineTo(12f * s, 18f * s)
                lineTo(9f * s, 21f * s)
                lineTo(9f * s, 18f * s)
                lineTo(4f * s, 18f * s)
                close()
            }
            drawPath(tw, color, style = stroke)
            drawLine(color, p(10f, 7.5f), p(10f, 12f), stroke.width, StrokeCap.Round)
            drawLine(color, p(15f, 7.5f), p(15f, 12f), stroke.width, StrokeCap.Round)
        }
        "linkedin" -> {
            drawRoundRect(color, p(3f, 3f), Size(18f * s, 18f * s), CornerRadius(3f * s), style = stroke)
            drawLine(color, p(8f, 11f), p(8f, 16.5f), stroke.width, StrokeCap.Round)
            drawCircle(color, radius = 0.9f * s, center = p(8f, 8f))
            drawLine(color, p(12f, 11f), p(12f, 16.5f), stroke.width, StrokeCap.Round)
            drawArc(color, 180f, 180f, false, p(12f, 11f), Size(5f * s, 5f * s), style = stroke)
            drawLine(color, p(17f, 13.5f), p(17f, 16.5f), stroke.width, StrokeCap.Round)
        }
        "chrome" -> {
            drawCircle(color, radius = 9f * s, center = p(12f, 12f), style = stroke)
            drawCircle(color, radius = 3.5f * s, center = p(12f, 12f), style = stroke)
            drawLine(color, p(12f, 8.5f), p(20f, 8.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(9f, 13.8f), p(4.5f, 6.2f), stroke.width, StrokeCap.Round)
            drawLine(color, p(15f, 13.8f), p(10.8f, 20.8f), stroke.width, StrokeCap.Round)
        }
        "copy" -> {
            drawRoundRect(color, p(9f, 9f), Size(11f * s, 11f * s), CornerRadius(2f * s), style = stroke)
            drawRoundRect(color, p(4f, 4f), Size(11f * s, 11f * s), CornerRadius(2f * s), style = stroke)
        }
        "save" -> {
            drawRoundRect(color, p(4f, 4f), Size(16f * s, 16f * s), CornerRadius(2f * s), style = stroke)
            drawRoundRect(color, p(7.5f, 13f), Size(9f * s, 7f * s), CornerRadius(1f * s), style = stroke)
            drawLine(color, p(8f, 4f), p(8f, 8.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(15f, 4f), p(15f, 8.5f), stroke.width, StrokeCap.Round)
        }
        "undo" -> {
            drawLine(color, p(4.5f, 9f), p(9.5f, 4.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(4.5f, 9f), p(9.5f, 13.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(4.5f, 9f), p(14.5f, 9f), stroke.width, StrokeCap.Round)
            drawArc(color, -90f, 180f, false, p(10f, 9f), Size(10f * s, 10.5f * s), style = stroke)
        }
        "refresh" -> {
            drawArc(color, -30f, 300f, false, p(4f, 4f), Size(16f * s, 16f * s), style = stroke)
            drawLine(color, p(18f, 4.5f), p(20.5f, 9.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(15f, 9.5f), p(20.5f, 9.5f), stroke.width, StrokeCap.Round)
        }
        "search" -> {
            drawCircle(color, radius = 6.8f * s, center = p(10.8f, 10.8f), style = stroke)
            drawLine(color, p(16f, 16f), p(20.5f, 20.5f), stroke.width, StrokeCap.Round)
        }
        "x_square" -> {
            drawRoundRect(color, p(3.5f, 3.5f), Size(17f * s, 17f * s), CornerRadius(2.5f * s), style = stroke)
            drawLine(color, p(9f, 9f), p(15f, 15f), stroke.width, StrokeCap.Round)
            drawLine(color, p(15f, 9f), p(9f, 15f), stroke.width, StrokeCap.Round)
        }
        "command" -> {
            drawRoundRect(color, p(8.5f, 8.5f), Size(7f * s, 7f * s), CornerRadius(1f * s), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(6f, 6f), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(18f, 6f), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(6f, 18f), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(18f, 18f), style = stroke)
        }
        "headphones" -> {
            drawArc(color, 180f, 180f, false, p(3.5f, 4f), Size(17f * s, 17f * s), style = stroke)
            drawRoundRect(color, p(3.5f, 13f), Size(4f * s, 7f * s), CornerRadius(1.5f * s), style = stroke)
            drawRoundRect(color, p(16.5f, 13f), Size(4f * s, 7f * s), CornerRadius(1.5f * s), style = stroke)
        }
        "battery_saver", "battery_perf" -> {
            drawRoundRect(color, p(2.5f, 7f), Size(17f * s, 10f * s), CornerRadius(2f * s), style = stroke)
            drawLine(color, p(21.5f, 10f), p(21.5f, 14f), stroke.width, StrokeCap.Round)
            drawLine(color, p(7.5f, 12f), p(14.5f, 12f), stroke.width, StrokeCap.Round)
        }
        "layers" -> {
            drawLine(color, p(12f, 3f), p(21f, 7.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(21f, 7.5f), p(12f, 12f), stroke.width, StrokeCap.Round)
            drawLine(color, p(12f, 12f), p(3f, 7.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(3f, 7.5f), p(12f, 3f), stroke.width, StrokeCap.Round)
            drawLine(color, p(3f, 12.5f), p(12f, 17f), stroke.width, StrokeCap.Round)
            drawLine(color, p(12f, 17f), p(21f, 12.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(3f, 17f), p(12f, 21.5f), stroke.width, StrokeCap.Round)
            drawLine(color, p(12f, 21.5f), p(21f, 17f), stroke.width, StrokeCap.Round)
        }
        else -> {
            // Crisp monochrome geometric glyph for remaining icon keys
            drawRoundRect(color, p(4f, 4f), Size(16f * s, 16f * s), CornerRadius(4f * s), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(12f, 12f), style = stroke)
        }
    }
}

@Composable
private fun DeckModalOverlay(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.85f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF141418))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .clickable(enabled = false) {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, color = DeckText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = DeckTextMuted, fontSize = 12.sp)
            content()
        }
    }
}
