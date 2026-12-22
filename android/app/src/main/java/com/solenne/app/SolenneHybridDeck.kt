package com.solenne.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlinx.coroutines.launch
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// =========================================================================
// PURE MONOCHROME TOKENS (TRUE BLACK + GRAPHITE GLASS + PURE WHITE)
// =========================================================================
private val PureBg = Color(0xFF000000)
private val PureTile = Color(0xFF121214)
private val PureTileBorder = Color(0x1EFFFFFF)
private val PureTileBorderHi = Color(0x33FFFFFF)
private val PureTrack = Color(0xFF1B1B1E)
private val PureActiveBg = Color(0xFFF5F5F7)
private val PureActiveInk = Color(0xFF050506)
private val PureInk = Color(0xFFF5F5F7)
private val PureInkSec = Color(0x99F5F5F7)
private val PureInkMuted = Color(0x55F5F5F7)
private val PureSheetBg = Color(0xF5101012)

private enum class MonitorTarget(val id: String, val label: String) {
    M1("m1", "M1"),
    M2("m2", "M2"),
    BOTH("both", "Both"),
}

private enum class LinkMode(val id: String, val label: String) {
    OFFSET("offset", "Keep Offset"),
    SYNC("sync", "Match %"),
}

private enum class DisplayTopologyMode(
    val cmd: String,
    val title: String,
    val subtitle: String,
    val glyph: DeckGlyph,
) {
    INTERNAL("internal", "PC Screen Only", "Show only on 1", DeckGlyph.TOPO_ONLY_1),
    EXTERNAL("external", "Second Screen Only", "Show only on 2", DeckGlyph.TOPO_ONLY_2),
    CLONE("clone", "Duplicate", "Mirror both displays", DeckGlyph.TOPO_DUPLICATE),
    EXTEND("extend", "Extend", "Use both displays", DeckGlyph.TOPO_EXTEND),
}

private enum class DeckGlyph {
    SUN, VOLUME, MIC_ON, MIC_OFF, CAPTURE, LOCK, CODE, TERMINAL,
    MACRO, DISPLAY, MOON, NIGHT_LIGHT, BOLT, HEADPHONES, MIXER,
    EXPAND, CLOSE, SETTINGS, SPARK,
    TOPO_ONLY_1, TOPO_ONLY_2, TOPO_DUPLICATE, TOPO_EXTEND,
    CLIPBOARD, WINDOWS
}

private data class DeckTileSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val glyph: DeckGlyph,
    val span: Int = 1, // 1 = Square (1x1), 2 = Rectangle (2x1)
    val active: Boolean = false,
    val macroSteps: Int = 0,
    val macroDone: Int = 0,
    val onClick: () -> Unit,
)

/**
 * Full-screen, zero-scroll, landscape-only pure monochrome Hybrid Deck.
 * - Dynamically adapts to active monitors only (1 monitor = clean single slider, 2+ = M1 | M2 | Both).
 * - Streams slider updates live while dragging (throttled ~30ms) with drag-lock to prevent jump-back.
 * - Includes dedicated Display Switcher popup (Only on 1 / Only on 2 / Duplicate / Extend).
 */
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
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    // Strictly active monitors reported by Windows QDC_ONLY_ACTIVE_PATHS
    val activeMonitors = ui.systemStats?.monitors.orEmpty()
    val hasDualMonitors = activeMonitors.size >= 2
    val m1Info = activeMonitors.getOrNull(0)
    val m2Info = activeMonitors.getOrNull(1)
    val m1Name = m1Info?.name?.ifBlank { "Display 1" } ?: "Display 1"
    val m2Name = m2Info?.name?.ifBlank { "Display 2" } ?: "Display 2"
    val m1Backend = m1Info?.backend?.ifBlank { "WMI" } ?: "WMI"
    val m2Backend = m2Info?.backend?.ifBlank { "DDC/CI" } ?: "DDC/CI"

    val scope = rememberCoroutineScope()
    var linkMode by remember { mutableStateOf(LinkMode.OFFSET) }

    // Swipeable brightness pager: 1 page when 1 monitor active, 3 pages (M1 -> M2 -> Both) when 2+ active
    val brightnessPageCount = if (hasDualMonitors) 3 else 1
    val brightnessPagerState = rememberPagerState(initialPage = 0, pageCount = { brightnessPageCount })

    LaunchedEffect(hasDualMonitors) {
        if (!hasDualMonitors && brightnessPagerState.currentPage != 0) {
            brightnessPagerState.scrollToPage(0)
        }
    }

    var m1Brightness by remember { mutableIntStateOf(m1Info?.brightness ?: 75) }
    var m2Brightness by remember { mutableIntStateOf(m2Info?.brightness ?: 75) }
    var isDraggingBrightness by remember { mutableStateOf(false) }
    var lastBrightDragEndMs by remember { mutableLongStateOf(0L) }

    // Sync from PC only when NOT dragging AND outside 850ms post-release grace window (zero snap-back)
    LaunchedEffect(m1Info?.brightness, isDraggingBrightness) {
        val inGrace = SystemClock.elapsedRealtime() - lastBrightDragEndMs < 850L
        if (!isDraggingBrightness && !inGrace) m1Info?.brightness?.let { m1Brightness = it }
    }
    LaunchedEffect(m2Info?.brightness, isDraggingBrightness) {
        val inGrace = SystemClock.elapsedRealtime() - lastBrightDragEndMs < 850L
        if (!isDraggingBrightness && !inGrace) m2Info?.brightness?.let { m2Brightness = it }
    }

    var localVolume by remember { mutableIntStateOf(ui.volume) }
    var isDraggingVolume by remember { mutableStateOf(false) }
    var lastVolDragEndMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(ui.volume, isDraggingVolume) {
        val inGrace = SystemClock.elapsedRealtime() - lastVolDragEndMs < 700L
        if (!isDraggingVolume && !inGrace) localVolume = ui.volume
    }

    // Ultra-responsive live drag throttle timestamps (16ms = ~60Hz)
    var lastBrightSendMs by remember { mutableLongStateOf(0L) }
    var lastVolSendMs by remember { mutableLongStateOf(0L) }
    var lastSelectedTopology by remember { mutableStateOf<DisplayTopologyMode?>(null) }

    var micMutedLocal by remember { mutableStateOf(false) }
    var nightLightLocal by remember { mutableStateOf(false) }
    var dndLocal by remember { mutableStateOf(false) }
    var focusMacroActive by remember { mutableStateOf(false) }
    var focusMacroStep by remember { mutableIntStateOf(0) }

    var selectedPageIdx by remember { mutableIntStateOf(0) }
    var pendingConfirmBtn by remember { mutableStateOf<DeckButtonInfo?>(null) }
    var showDisplaysSheet by remember { mutableStateOf(false) }
    var showDisplayModePopup by remember { mutableStateOf(false) }
    var showClipboardPopup by remember { mutableStateOf(false) }
    var showWindowsPopup by remember { mutableStateOf(false) }
    var noteText by remember(initialNote) { mutableStateOf(initialNote) }
    var clipboardStatus by remember { mutableStateOf("") }
    var showMixerSheet by remember { mutableStateOf(false) }
    var toastText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastText) {
        if (toastText != null) {
            delay(1400L)
            toastText = null
        }
    }

    LaunchedEffect(focusMacroActive) {
        if (focusMacroActive) {
            focusMacroStep = 0
            for (step in 1..4) {
                delay(120L)
                focusMacroStep = step
            }
        } else {
            focusMacroStep = 0
        }
    }

    val profiles = ui.deckProfiles
    val activeProfile = profiles.firstOrNull { it.name == ui.deckActiveProfile } ?: profiles.firstOrNull()
    val pages = activeProfile?.pages.orEmpty()
    val safePageIdx = selectedPageIdx.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val currentPage = pages.getOrNull(safePageIdx)
    LaunchedEffect(ui.deckActiveProfile) { selectedPageIdx = 0 }

    fun applyBrightnessForTarget(target: MonitorTarget, newVal: Int, forceSend: Boolean) {
        val v = newVal.coerceIn(0, 100)
        when (target) {
            MonitorTarget.M1 -> m1Brightness = v
            MonitorTarget.M2 -> m2Brightness = v
            MonitorTarget.BOTH -> {
                if (linkMode == LinkMode.SYNC) {
                    m1Brightness = v
                    m2Brightness = v
                } else {
                    val avg = (m1Brightness + m2Brightness) / 2f
                    val delta = v - avg
                    m1Brightness = (m1Brightness + delta).roundToInt().coerceIn(0, 100)
                    m2Brightness = (m2Brightness + delta).roundToInt().coerceIn(0, 100)
                }
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (forceSend || now - lastBrightSendMs >= 16L) {
            lastBrightSendMs = now
            onSetMonitorBrightness(target.id, v, linkMode.id)
        }
    }

    fun applyVolume(newVal: Int, forceSend: Boolean) {
        val v = newVal.coerceIn(0, 100)
        localVolume = v
        val now = SystemClock.elapsedRealtime()
        if (forceSend || now - lastVolSendMs >= 16L) {
            lastVolSendMs = now
            onSetVolume(v)
        }
    }

    // Build 2 non-scrolling full-height button rows (Square 1x1 + Rectangle 2x1)
    val syncedButtons = currentPage?.buttons.orEmpty()
    val buttonRows: List<List<DeckTileSpec>> = remember(
        syncedButtons,
        micMutedLocal,
        nightLightLocal,
        dndLocal,
        focusMacroActive,
        focusMacroStep,
        ui.deckConfirmPower,
        ui.openWindows.size,
        ui.clipboardItems.size,
        hasDualMonitors,
        lastSelectedTopology,
        showDisplayModePopup,
        showWindowsPopup,
        showClipboardPopup,
    ) {
        fun buildDisplayTile(span: Int = 1) = DeckTileSpec(
            id = "display_switch",
            title = "Displays",
            subtitle = lastSelectedTopology?.title
                ?: if (hasDualMonitors) "2 Active · Switch" else "1 Active · Switch",
            badge = "WIN+P",
            glyph = DeckGlyph.DISPLAY,
            span = span,
            active = showDisplayModePopup,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showDisplayModePopup = true
            },
        )

        fun buildWindowsTile(span: Int = 1) = DeckTileSpec(
            id = "windows_popup",
            title = "Windows",
            subtitle = if (ui.openWindows.isEmpty()) "No apps open" else "${ui.openWindows.size} open apps",
            badge = "APPS",
            glyph = DeckGlyph.WINDOWS,
            span = span,
            active = showWindowsPopup,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showWindowsPopup = true
            },
        )

        fun buildClipboardTile(span: Int = 1) = DeckTileSpec(
            id = "clipboard_popup",
            title = "Clipboard",
            subtitle = if (ui.clipboardItems.isEmpty()) "2-way sync" else "${ui.clipboardItems.size} saved",
            badge = "SYNC",
            glyph = DeckGlyph.CLIPBOARD,
            span = span,
            active = showClipboardPopup,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                clipboardStatus = ""
                showClipboardPopup = true
            },
        )

        fun ensureUtilityTile(
            rows: MutableList<MutableList<DeckTileSpec>>,
            matchIds: Set<String>,
            builder: (Int) -> DeckTileSpec,
        ) {
            if (rows.any { r -> r.any { it.id in matchIds } }) return
            if (rows.isEmpty()) rows.add(mutableListOf())
            if (rows.size == 1 && rows[0].sumOf { it.span } >= 4) rows.add(mutableListOf())
            val targetRow = rows.last()
            val freeUnits = 4 - targetRow.sumOf { it.span }
            if (freeUnits >= 1) {
                targetRow.add(builder(1))
            } else {
                // Replace the last non-utility tile cleanly while preserving row span = 4
                val protectedIds = setOf("display_switch", "windows_popup", "clipboard_popup")
                val replaceIdx = targetRow.indexOfLast { it.id !in protectedIds }
                if (replaceIdx >= 0) {
                    val removed = targetRow.removeAt(replaceIdx)
                    targetRow.add(replaceIdx, builder(1))
                    if (removed.span == 2) {
                        // Fill freed 1-unit slot if a 2x1 tile was replaced
                        val remaining = 4 - targetRow.sumOf { it.span }
                        if (remaining > 0) {
                            targetRow[replaceIdx] = builder(1 + remaining)
                        }
                    }
                }
            }
        }

        val nonSliderButtons = syncedButtons.filterNot {
            it.action.equals("widget_brightness", true) || it.action.equals("widget_volume", true)
        }
        val hasAnySliderWidget = syncedButtons.any {
            it.action.equals("widget_brightness", true) || it.action.equals("widget_volume", true)
        }
        val maxButtonRows = if (hasAnySliderWidget) 2 else 3
        if (currentPage != null) {
            val rows = mutableListOf<MutableList<DeckTileSpec>>()
            var currentRow = mutableListOf<DeckTileSpec>()
            var used = 0
            for (btn in nonSliderButtons) {
                val span = if (btn.size == "2x1") 2 else 1
                if (used + span > 4) {
                    if (rows.size >= maxButtonRows) break
                    rows.add(currentRow)
                    currentRow = mutableListOf()
                    used = 0
                }
                if (rows.size >= maxButtonRows) break
                val isMic = btn.action.equals("mic_mute", true)
                val isClipBtn = btn.action.equals("clipboard", true) || btn.action.equals("open_clipboard", true) || btn.id == "clipboard_popup"
                val isWinBtn = btn.action.equals("windows", true) || btn.action.equals("open_windows", true) || btn.id == "windows_popup"
                val isDispBtn = btn.action.equals("display_mode", true) || btn.id == "display_switch"
                currentRow.add(
                    when {
                        isClipBtn -> buildClipboardTile(span)
                        isWinBtn -> buildWindowsTile(span)
                        isDispBtn -> buildDisplayTile(span)
                        else -> DeckTileSpec(
                            id = btn.id,
                            title = btn.name,
                            subtitle = btn.target.ifBlank { btn.action.replace('_', ' ') },
                            badge = resolveTagForAction(btn.action),
                            glyph = resolveGlyphForAction(btn.action, btn.icon, micMutedLocal),
                            span = span,
                            active = isMic && micMutedLocal,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (isMic) micMutedLocal = !micMutedLocal
                                val needsConfirm = (btn.action == "shutdown" || btn.action == "restart") && ui.deckConfirmPower
                                if (needsConfirm) pendingConfirmBtn = btn
                                else {
                                    onTriggerDeck(btn.id, false)
                                    toastText = btn.name
                                }
                            },
                        )
                    }
                )
                used += span
                if (used >= 4) {
                    rows.add(currentRow)
                    currentRow = mutableListOf()
                    used = 0
                }
            }
            if (currentRow.isNotEmpty() && rows.size < maxButtonRows) rows.add(currentRow)
            rows
        } else {
            listOf(
                // Row 2: [Mic 1x1] [Displays 1x1] [Windows 1x1] [Clipboard 1x1]
                listOf(
                    DeckTileSpec(
                        id = "mic",
                        title = if (micMutedLocal) "Mic Muted" else "Mic Live",
                        subtitle = if (micMutedLocal) "Silenced" else "Active",
                        badge = if (micMutedLocal) "OFF" else "ON",
                        glyph = if (micMutedLocal) DeckGlyph.MIC_OFF else DeckGlyph.MIC_ON,
                        span = 1,
                        active = micMutedLocal,
                        onClick = {
                            micMutedLocal = !micMutedLocal
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleMicMute()
                            toastText = if (micMutedLocal) "Mic Muted" else "Mic Live"
                        },
                    ),
                    buildDisplayTile(1),
                    buildWindowsTile(1),
                    buildClipboardTile(1),
                ),
                // Row 3: [Focus Mode 2x1] [Capture 1x1] [Lock PC 1x1]
                listOf(
                    DeckTileSpec(
                        id = "focus_macro",
                        title = "Focus Mode",
                        subtitle = "65% Displays · DND · Night Light",
                        badge = "MACRO",
                        glyph = DeckGlyph.MACRO,
                        span = 2,
                        active = focusMacroActive,
                        macroSteps = 4,
                        macroDone = focusMacroStep,
                        onClick = {
                            focusMacroActive = !focusMacroActive
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (focusMacroActive) {
                                m1Brightness = 65
                                m2Brightness = 65
                                dndLocal = true
                                nightLightLocal = true
                                onSetMonitorBrightness(if (hasDualMonitors) "both" else "m1", 65, "sync")
                                onSystemToggle("dnd_toggle")
                                onSystemToggle("night_light_toggle")
                                toastText = "Focus Mode Active"
                            } else {
                                dndLocal = false
                                nightLightLocal = false
                                onSystemToggle("dnd_toggle")
                                onSystemToggle("night_light_toggle")
                                toastText = "Focus Mode Off"
                            }
                        },
                    ),
                    DeckTileSpec(
                        id = "capture",
                        title = "Capture",
                        subtitle = "Win + Shift + S",
                        badge = "SNIP",
                        glyph = DeckGlyph.CAPTURE,
                        span = 1,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSystemToggle("screen_snip")
                            toastText = "Screen Snipping"
                        },
                    ),
                    DeckTileSpec(
                        id = "lock_pc",
                        title = "Lock PC",
                        subtitle = "Win + L",
                        badge = "LOCK",
                        glyph = DeckGlyph.LOCK,
                        span = 1,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSystemToggle("lock_pc")
                            toastText = "Workstation Locked"
                        },
                    ),
                ),
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBg),
    ) {
        val compact = maxHeight < 390.dp
        val outerPadH = if (compact) 12.dp else 18.dp
        val outerPadV = if (compact) 8.dp else 12.dp
        val gap = if (compact) 8.dp else 10.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .padding(horizontal = outerPadH, vertical = outerPadV),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            // ===== MINIMAL TOP BAR (CLEAN DECK LABEL + CENTERED PROFILES) =====
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "DECK",
                        color = PureInk,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.2.sp,
                    )
                    if (!ui.isConnected) {
                        Text(
                            text = "· OFFLINE",
                            color = PureInkMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                        )
                    }
                }

                if (profiles.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = 360.dp)
                            .clip(CircleShape)
                            .background(PureTile)
                            .border(0.8.dp, PureTileBorder, CircleShape)
                            .horizontalScroll(rememberScrollState())
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        profiles.forEach { prof ->
                            val isActive = prof.name == activeProfile?.name
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isActive) PureActiveBg else Color.Transparent)
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectProfile(prof.name)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = prof.name,
                                    color = if (isActive) PureActiveInk else PureInkSec,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Auto-Context Engine live status & 1-tap toggle / resume pill
                    val acEnabled = ui.autoContextEnabled
                    val acPinned = acEnabled && ui.autoContextLockedManual
                    val acApp = ui.autoContextApp
                    val acLabel = when {
                        !acEnabled -> "AUTO OFF"
                        acPinned -> "PINNED · RESUME"
                        acApp.isNotBlank() -> "AUTO · $acApp"
                        else -> "AUTO"
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (acPinned) Color(0x22F5F5F7) else PureTile)
                            .border(
                                width = 0.8.dp,
                                color = if (acEnabled) PureTileBorderHi else PureTileBorder,
                                shape = CircleShape,
                            )
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (acPinned) {
                                    onResumeAutoContext()
                                    toastText = "Auto-Context Resumed"
                                } else {
                                    val next = !acEnabled
                                    onToggleAutoContext(next)
                                    toastText = if (next) "Auto-Context On" else "Auto-Context Paused"
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !acEnabled -> PureInkMuted
                                        acPinned -> PureInkSec
                                        else -> Color(0xFF34D399)
                                    }
                                ),
                        )
                        Text(
                            text = acLabel,
                            color = if (acEnabled) PureInk else PureInkMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 132.dp),
                        )
                    }

                    if (pages.size > 1) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            pages.forEachIndexed { idx, _ ->
                                val active = idx == safePageIdx
                                Box(
                                    modifier = Modifier
                                        .width(if (active) 16.dp else 6.dp)
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(if (active) PureInk else PureInkMuted)
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedPageIdx = idx
                                        }
                                )
                            }
                        }
                    }
                }
            }

            val isBlankCanvas = currentPage != null && syncedButtons.isEmpty()
            val showBrightSlider = if (currentPage == null) true else syncedButtons.any { it.action.equals("widget_brightness", true) }
            val showVolSlider = if (currentPage == null) true else syncedButtons.any { it.action.equals("widget_volume", true) }

            if (isBlankCanvas) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF0A0A0C))
                        .border(0.8.dp, PureTileBorder, RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "BLANK DECK",
                            color = PureInkSec,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                        )
                        Text(
                            text = "Add sliders, apps, or shortcuts in Solenne PC Deck Studio",
                            color = PureInkMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            } else if (currentPage != null) {
                // ===== UNIFIED 4x3 CANVAS ENGINE (1:1 MIRROR OF PC DECK STUDIO) =====
                val placedItems = remember(syncedButtons) { layoutDeckGrid(syncedButtons) }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    val cellW = (maxWidth - gap * 3) / 4f
                    val cellH = (maxHeight - gap * 2) / 3f

                    placedItems.forEach { item ->
                        val btn = item.btn
                        val itemX = (cellW + gap) * item.col
                        val itemY = (cellH + gap) * item.row
                        val itemW = cellW * item.colSpan + gap * (item.colSpan - 1)
                        val itemH = cellH * item.rowSpan + gap * (item.rowSpan - 1)
                        val cellMod = Modifier
                            .offset(x = itemX, y = itemY)
                            .size(width = itemW, height = itemH)

                        val isBright = btn.action.equals("widget_brightness", true)
                        val isVol = btn.action.equals("widget_volume", true)
                        val isVert = item.rowSpan > item.colSpan

                        when {
                            isBright && isVert -> {
                                val curTarget = when {
                                    !hasDualMonitors -> MonitorTarget.M1
                                    brightnessPagerState.currentPage == 0 -> MonitorTarget.M1
                                    brightnessPagerState.currentPage == 1 -> MonitorTarget.M2
                                    else -> MonitorTarget.BOTH
                                }
                                val curPct = when (curTarget) {
                                    MonitorTarget.M1 -> m1Brightness
                                    MonitorTarget.M2 -> m2Brightness
                                    MonitorTarget.BOTH -> ((m1Brightness + m2Brightness) / 2f).roundToInt()
                                }
                                VerticalDeckSliderCard(
                                    label = btn.name.ifBlank { "Bright" },
                                    value = curPct,
                                    glyph = DeckGlyph.SUN,
                                    modifier = cellMod,
                                    onIconTap = {
                                        if (hasDualMonitors) {
                                            val next = (brightnessPagerState.currentPage + 1) % brightnessPageCount
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            scope.launch { brightnessPagerState.animateScrollToPage(next) }
                                        }
                                    },
                                    onDragStateChange = { dragging ->
                                        isDraggingBrightness = dragging
                                        if (!dragging) lastBrightDragEndMs = SystemClock.elapsedRealtime()
                                    },
                                    onValueChange = { applyBrightnessForTarget(curTarget, it, forceSend = false) },
                                    onValueCommit = { applyBrightnessForTarget(curTarget, it, forceSend = true) },
                                )
                            }
                            isBright -> {
                                Box(
                                    modifier = cellMod
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(PureTile)
                                        .border(0.8.dp, PureTileBorder, RoundedCornerShape(20.dp)),
                                ) {
                                    HorizontalPager(
                                        state = brightnessPagerState,
                                        userScrollEnabled = hasDualMonitors,
                                        modifier = Modifier.fillMaxSize(),
                                    ) { page ->
                                        val pageTarget = when {
                                            !hasDualMonitors -> MonitorTarget.M1
                                            page == 0 -> MonitorTarget.M1
                                            page == 1 -> MonitorTarget.M2
                                            else -> MonitorTarget.BOTH
                                        }
                                        val pageTitle = when (pageTarget) {
                                            MonitorTarget.M1 -> m1Name
                                            MonitorTarget.M2 -> m2Name
                                            MonitorTarget.BOTH -> "Both Displays"
                                        }
                                        val pageValue = when (pageTarget) {
                                            MonitorTarget.M1 -> m1Brightness
                                            MonitorTarget.M2 -> m2Brightness
                                            MonitorTarget.BOTH -> ((m1Brightness + m2Brightness) / 2f).roundToInt()
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(
                                                        enabled = hasDualMonitors,
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null,
                                                    ) {
                                                        val next = (brightnessPagerState.currentPage + 1) % brightnessPageCount
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        scope.launch { brightnessPagerState.animateScrollToPage(next) }
                                                    },
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = pageTitle,
                                                    color = PureInk,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "$pageValue%",
                                                    color = PureInk,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                            IosPillSlider(
                                                value = pageValue,
                                                muted = false,
                                                glyph = DeckGlyph.SUN,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f)
                                                    .padding(top = 6.dp),
                                                onDragStateChange = { dragging ->
                                                    isDraggingBrightness = dragging
                                                    if (!dragging) lastBrightDragEndMs = SystemClock.elapsedRealtime()
                                                },
                                                onValueChange = { applyBrightnessForTarget(pageTarget, it, forceSend = false) },
                                                onValueCommit = { applyBrightnessForTarget(pageTarget, it, forceSend = true) },
                                            )
                                        }
                                    }
                                }
                            }
                            isVol && isVert -> {
                                VerticalDeckSliderCard(
                                    label = if (ui.isMuted) "Muted" else btn.name.ifBlank { "Vol" },
                                    value = if (ui.isMuted) 0 else localVolume,
                                    glyph = DeckGlyph.VOLUME,
                                    modifier = cellMod,
                                    onIconTap = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleMute()
                                    },
                                    onDragStateChange = { dragging ->
                                        isDraggingVolume = dragging
                                        if (!dragging) lastVolDragEndMs = SystemClock.elapsedRealtime()
                                    },
                                    onValueChange = { applyVolume(it, forceSend = false) },
                                    onValueCommit = { applyVolume(it, forceSend = true) },
                                )
                            }
                            isVol -> {
                                Column(
                                    modifier = cellMod
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(PureTile)
                                        .border(0.8.dp, PureTileBorder, RoundedCornerShape(20.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = btn.name.ifBlank { "Master Volume" },
                                            color = PureInk,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (ui.isMuted) "MUTED" else "$localVolume%",
                                            color = if (ui.isMuted) PureInkSec else PureInk,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    IosPillSlider(
                                        value = if (ui.isMuted) 0 else localVolume,
                                        muted = ui.isMuted,
                                        glyph = DeckGlyph.VOLUME,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .padding(top = 6.dp),
                                        onIconTap = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleMute()
                                        },
                                        onDragStateChange = { dragging ->
                                            isDraggingVolume = dragging
                                            if (!dragging) lastVolDragEndMs = SystemClock.elapsedRealtime()
                                        },
                                        onValueChange = { applyVolume(it, forceSend = false) },
                                        onValueCommit = { applyVolume(it, forceSend = true) },
                                    )
                                }
                            }
                            else -> {
                                val isMic = btn.action.equals("mic_mute", true)
                                val isClipBtn = btn.action.equals("clipboard", true) || btn.action.equals("open_clipboard", true) || btn.id == "clipboard_popup"
                                val isWinBtn = btn.action.equals("windows", true) || btn.action.equals("open_windows", true) || btn.id == "windows_popup"
                                val isDispBtn = btn.action.equals("display_mode", true) || btn.id == "display_switch"
                                val tileSpec = when {
                                    isClipBtn -> DeckTileSpec(
                                        id = btn.id,
                                        title = btn.name.ifBlank { "Clipboard" },
                                        subtitle = "${ui.clipboardItems.size} items",
                                        badge = "SYNC",
                                        glyph = DeckGlyph.CLIPBOARD,
                                        span = item.colSpan,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            clipboardStatus = ""
                                            showClipboardPopup = true
                                        },
                                    )
                                    isWinBtn -> DeckTileSpec(
                                        id = btn.id,
                                        title = btn.name.ifBlank { "Windows" },
                                        subtitle = "${ui.openWindows.size} open",
                                        badge = "LIVE",
                                        glyph = DeckGlyph.WINDOWS,
                                        span = item.colSpan,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            showWindowsPopup = true
                                        },
                                    )
                                    isDispBtn -> DeckTileSpec(
                                        id = btn.id,
                                        title = btn.name.ifBlank { "Displays" },
                                        subtitle = if (hasDualMonitors) "2 screens" else "1 screen",
                                        badge = "MODE",
                                        glyph = DeckGlyph.DISPLAY,
                                        span = item.colSpan,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            showDisplayModePopup = true
                                        },
                                    )
                                    else -> DeckTileSpec(
                                        id = btn.id,
                                        title = btn.name,
                                        subtitle = btn.target.ifBlank { btn.action.replace('_', ' ') },
                                        badge = resolveTagForAction(btn.action),
                                        glyph = resolveGlyphForAction(btn.action, btn.icon, micMutedLocal),
                                        span = item.colSpan,
                                        active = isMic && micMutedLocal,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (isMic) micMutedLocal = !micMutedLocal
                                            val needsConfirm = (btn.action == "shutdown" || btn.action == "restart" || btn.action == "hibernate" || btn.action == "sign_out") && ui.deckConfirmPower
                                            if (needsConfirm) pendingConfirmBtn = btn
                                            else {
                                                onTriggerDeck(btn.id, false)
                                                toastText = btn.name
                                            }
                                        },
                                    )
                                }
                                BigMonoButtonTile(
                                    spec = tileSpec,
                                    modifier = cellMod,
                                )
                            }
                        }
                    }
                }
            } else {
            // ===== OFFLINE / UNPAIRED DEFAULT FALLBACK =====

            if (showBrightSlider || showVolSlider) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.92f),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                // Left Rectangle: Swipeable Active-Monitor Brightness Card (M1 <-> M2 <-> Both)
                if (showBrightSlider) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .background(PureTile)
                        .border(0.8.dp, PureTileBorder, RoundedCornerShape(20.dp)),
                ) {
                    HorizontalPager(
                        state = brightnessPagerState,
                        userScrollEnabled = hasDualMonitors,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        val pageTarget = when {
                            !hasDualMonitors -> MonitorTarget.M1
                            page == 0 -> MonitorTarget.M1
                            page == 1 -> MonitorTarget.M2
                            else -> MonitorTarget.BOTH
                        }
                        val pageTitle = when (pageTarget) {
                            MonitorTarget.M1 -> m1Name
                            MonitorTarget.M2 -> m2Name
                            MonitorTarget.BOTH -> "Both Displays"
                        }
                        val pageBadge = when (pageTarget) {
                            MonitorTarget.M1 -> m1Backend
                            MonitorTarget.M2 -> m2Backend
                            MonitorTarget.BOTH -> if (linkMode == LinkMode.SYNC) "SYNC" else "OFFSET"
                        }
                        val pageValue = when (pageTarget) {
                            MonitorTarget.M1 -> m1Brightness
                            MonitorTarget.M2 -> m2Brightness
                            MonitorTarget.BOTH -> ((m1Brightness + m2Brightness) / 2f).roundToInt()
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            // Swipeable / tappable header strip (swipe left/right here to switch Monitor 1 -> Monitor 2 -> Both)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        enabled = hasDualMonitors,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        val next = (brightnessPagerState.currentPage + 1) % brightnessPageCount
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch { brightnessPagerState.animateScrollToPage(next) }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = pageTitle,
                                        color = PureInk,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (pageTarget == MonitorTarget.BOTH) PureTrack else Color.Transparent)
                                            .then(
                                                if (pageTarget == MonitorTarget.BOTH) {
                                                    Modifier
                                                        .border(0.6.dp, PureTileBorder, CircleShape)
                                                        .clickable {
                                                            linkMode = if (linkMode == LinkMode.OFFSET) LinkMode.SYNC else LinkMode.OFFSET
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            toastText = if (linkMode == LinkMode.SYNC) "Both: Match %" else "Both: Keep Offset"
                                                        }
                                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                                } else Modifier
                                            ),
                                    ) {
                                        Text(
                                            text = pageBadge,
                                            color = if (pageTarget == MonitorTarget.BOTH) PureInkSec else PureInkMuted,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.5.sp,
                                        )
                                    }
                                }

                                if (hasDualMonitors) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        // Clean monochrome swipe dots (M1 · M2 · Both)
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            for (dotIdx in 0 until brightnessPageCount) {
                                                val isCur = brightnessPagerState.currentPage == dotIdx
                                                Box(
                                                    modifier = Modifier
                                                        .width(if (isCur) 14.dp else 5.dp)
                                                        .height(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isCur) PureInk else PureInkMuted)
                                                        .clickable {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            scope.launch { brightnessPagerState.animateScrollToPage(dotIdx) }
                                                        },
                                                )
                                            }
                                        }
                                        MonoCircleIconBtn(
                                            glyph = DeckGlyph.EXPAND,
                                            active = false,
                                            size = 24.dp,
                                            iconSize = 11.dp,
                                            onClick = { showDisplaysSheet = true },
                                        )
                                    }
                                }
                            }

                            IosPillSlider(
                                value = pageValue,
                                muted = false,
                                glyph = DeckGlyph.SUN,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 6.dp),
                                onDragStateChange = { dragging ->
                                    isDraggingBrightness = dragging
                                    if (!dragging) lastBrightDragEndMs = SystemClock.elapsedRealtime()
                                },
                                onValueChange = { applyBrightnessForTarget(pageTarget, it, forceSend = false) },
                                onValueCommit = { applyBrightnessForTarget(pageTarget, it, forceSend = true) },
                            )
                        }
                    }
                }

                }

                // Right Rectangle: Live Master Volume Slider
                if (showVolSlider) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .background(PureTile)
                        .border(0.8.dp, PureTileBorder, RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Volume",
                                color = PureInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (ui.isMuted) "MUTED" else "MASTER",
                                color = PureInkMuted,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp,
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            MonoCircleIconBtn(
                                glyph = DeckGlyph.HEADPHONES,
                                active = false,
                                size = 24.dp,
                                iconSize = 12.dp,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSystemToggle("audio_output_cycle")
                                    toastText = "Switched Audio Output"
                                },
                            )
                            MonoCircleIconBtn(
                                glyph = DeckGlyph.MIXER,
                                active = false,
                                size = 24.dp,
                                iconSize = 12.dp,
                                onClick = { showMixerSheet = true },
                            )
                        }
                    }

                    IosPillSlider(
                        value = if (ui.isMuted) 0 else localVolume,
                        muted = ui.isMuted,
                        glyph = DeckGlyph.VOLUME,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(top = 6.dp),
                        onIconTap = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleMute()
                        },
                        onDragStateChange = { dragging ->
                            isDraggingVolume = dragging
                            if (!dragging) lastVolDragEndMs = SystemClock.elapsedRealtime()
                        },
                        onValueChange = { applyVolume(it, forceSend = false) },
                        onValueCommit = { applyVolume(it, forceSend = true) },
                    )
                }
                }
            }
            }

            // ===== ROW 2 & ROW 3: ZERO-SCROLL FULL-HEIGHT BIG SQUARE & RECTANGLE BUTTONS =====
            buttonRows.forEach { rowItems ->
                val rowUsed = rowItems.sumOf { it.span }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1.04f),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    rowItems.forEach { spec ->
                        BigMonoButtonTile(
                            spec = spec,
                            modifier = Modifier
                                .weight(spec.span.toFloat())
                                .fillMaxHeight(),
                        )
                    }
                    if (rowUsed < 4) {
                        Spacer(Modifier.weight((4 - rowUsed).toFloat()))
                    }
                }
            }
            }
        }

        // ===== DYNAMIC ISLAND MONOCHROME TOAST =====
        AnimatedVisibility(
            visible = toastText != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black)
                    .border(0.9.dp, PureTileBorderHi, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = toastText.orEmpty(),
                    color = PureInk,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // ===== DISPLAY MODE SWITCHER POPUP (ONLY ON 1 / ONLY ON 2 / DUPLICATE / EXTEND) =====
        AnimatedVisibility(
            visible = showDisplayModePopup,
            enter = fadeIn() + scaleIn(initialScale = 0.93f),
            exit = fadeOut() + scaleOut(targetScale = 0.93f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showDisplayModePopup = false },
                    )
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(PureSheetBg)
                        .border(0.9.dp, PureTileBorderHi, RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Display Mode", color = PureInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (hasDualMonitors) "2 active monitors · Choose output topology" else "1 active monitor · Choose output topology",
                                color = PureInkSec,
                                fontSize = 11.sp,
                            )
                        }
                        MonoCircleIconBtn(DeckGlyph.CLOSE, false, 28.dp, 12.dp) {
                            showDisplayModePopup = false
                        }
                    }

                    // Clean 2x2 grid of monochrome topology buttons
                    val pairs = DisplayTopologyMode.entries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        pairs.forEach { rowModes ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                rowModes.forEach { mode ->
                                    val selected = lastSelectedTopology == mode
                                    val interaction = remember { MutableInteractionSource() }
                                    val pressed by interaction.collectIsPressedAsState()
                                    val scale by animateFloatAsState(
                                        targetValue = if (pressed) 0.96f else 1f,
                                        animationSpec = spring(stiffness = Spring.StiffnessHigh),
                                        label = "topoPress",
                                    )
                                    val bg = if (selected) PureActiveBg else PureTile
                                    val ink = if (selected) PureActiveInk else PureInk
                                    val subInk = if (selected) Color(0x99050506) else PureInkSec
                                    val iconBg = if (selected) Color(0x16050506) else Color(0x14FFFFFF)

                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(74.dp)
                                            .graphicsLayer { scaleX = scale; scaleY = scale }
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(bg)
                                            .border(0.8.dp, if (selected) PureActiveBg else PureTileBorder, RoundedCornerShape(18.dp))
                                            .clickable(
                                                interactionSource = interaction,
                                                indication = null,
                                                onClick = {
                                                    lastSelectedTopology = mode
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onSwitchDisplayMode(mode.cmd)
                                                    showDisplayModePopup = false
                                                    toastText = mode.title
                                                },
                                            )
                                            .padding(horizontal = 13.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(iconBg),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            DeckVectorIcon(glyph = mode.glyph, tint = ink, size = 22.dp)
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = mode.title,
                                                color = ink,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = mode.subtitle,
                                                color = subInk,
                                                fontSize = 10.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ===== 2-WAY CLIPBOARD & QUICK SCRATCHPAD POPUP =====
        AnimatedVisibility(
            visible = showClipboardPopup,
            enter = fadeIn() + scaleIn(initialScale = 0.93f),
            exit = fadeOut() + scaleOut(targetScale = 0.93f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showClipboardPopup = false },
                    )
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(PureSheetBg)
                        .border(0.9.dp, PureTileBorderHi, RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Clipboard", color = PureInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = clipboardStatus.ifBlank { "2-way PC ↔ Phone clipboard & desk scratchpad" },
                                color = PureInkSec,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(PureActiveBg)
                                    .clickable {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                        if (text.isNotBlank()) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onSendClipboardToPc(text)
                                            clipboardStatus = "Sent phone clipboard to PC"
                                            toastText = "Sent to PC"
                                        } else {
                                            clipboardStatus = "Phone clipboard is empty"
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "Phone → PC",
                                    color = PureActiveInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            MonoCircleIconBtn(DeckGlyph.CLOSE, false, 28.dp, 12.dp) {
                                showClipboardPopup = false
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Left: Desk Scratchpad
                        Column(
                            modifier = Modifier
                                .weight(0.42f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(16.dp))
                                .background(PureTile)
                                .border(0.8.dp, PureTileBorder, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "SCRATCHPAD",
                                        color = PureInkMuted,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp,
                                    )
                                    if (noteText.isNotBlank()) {
                                        Text(
                                            text = "Push → PC",
                                            color = PureInkSec,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onSendClipboardToPc(noteText)
                                                clipboardStatus = "Scratchpad pushed to PC"
                                                toastText = "Note sent to PC"
                                            },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                BasicTextField(
                                    value = noteText,
                                    onValueChange = {
                                        noteText = it
                                        onSaveNote(it)
                                    },
                                    textStyle = TextStyle(color = PureInk, fontSize = 12.5.sp),
                                    cursorBrush = SolidColor(PureInk),
                                    modifier = Modifier.fillMaxSize(),
                                    decorationBox = { inner ->
                                        if (noteText.isEmpty()) {
                                            Text(
                                                text = "Tap to jot a quick note...",
                                                color = PureInkMuted,
                                                fontSize = 12.sp,
                                            )
                                        }
                                        inner()
                                    },
                                )
                            }
                        }

                        // Right: PC Clipboard History
                        Column(
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(16.dp))
                                .background(PureTile)
                                .border(0.8.dp, PureTileBorder, RoundedCornerShape(16.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "PC CLIPBOARD HISTORY",
                                color = PureInkMuted,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            )
                            if (ui.clipboardItems.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Copy text on your PC to see it here.",
                                        color = PureInkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ui.clipboardItems.forEach { entry ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(PureTrack)
                                                .border(0.7.dp, PureTileBorder, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    cm?.setPrimaryClip(ClipData.newPlainText("Solenne", entry.text))
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    clipboardStatus = "Copied to phone clipboard"
                                                    toastText = "Copied"
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = entry.text,
                                                color = PureInk,
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "Copy",
                                                color = PureInkSec,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ===== OPEN WINDOWS SWITCHER POPUP =====
        AnimatedVisibility(
            visible = showWindowsPopup,
            enter = fadeIn() + scaleIn(initialScale = 0.93f),
            exit = fadeOut() + scaleOut(targetScale = 0.93f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showWindowsPopup = false },
                    )
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(PureSheetBg)
                        .border(0.9.dp, PureTileBorderHi, RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Open Windows", color = PureInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${ui.openWindows.size} active desktop windows · Tap to focus",
                                color = PureInkSec,
                                fontSize = 11.sp,
                            )
                        }
                        MonoCircleIconBtn(DeckGlyph.CLOSE, false, 28.dp, 12.dp) {
                            showWindowsPopup = false
                        }
                    }

                    if (ui.openWindows.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No open desktop windows detected.",
                                color = PureInkMuted,
                                fontSize = 12.5.sp,
                            )
                        }
                    } else {
                        val windowPairs = ui.openWindows.chunked(2)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            windowPairs.forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { win ->
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(15.dp))
                                                .background(PureTile)
                                                .border(0.8.dp, PureTileBorder, RoundedCornerShape(15.dp))
                                                .clickable {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onFocusWindow(win.hwnd)
                                                    showWindowsPopup = false
                                                    toastText = win.process.ifBlank { win.title }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = win.title,
                                                    color = PureInk,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (win.process.isNotBlank()) {
                                                    Text(
                                                        text = win.process,
                                                        color = PureInkMuted,
                                                        fontSize = 10.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(PureTrack)
                                                    .border(0.7.dp, PureTileBorder, CircleShape)
                                                    .clickable {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onCloseWindow(win.hwnd)
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text("×", color = PureInkSec, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ===== EXPANDED DUAL-DISPLAYS OVERLAY SHEET (ONLY WHEN 2+ ACTIVE) =====
        AnimatedVisibility(
            visible = showDisplaysSheet && hasDualMonitors,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showDisplaysSheet = false },
                    )
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(PureSheetBg)
                        .border(0.9.dp, PureTileBorderHi, RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Displays", color = PureInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Independent or linked brightness", color = PureInkSec, fontSize = 11.sp)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(PureTrack)
                                    .border(0.7.dp, PureTileBorder, CircleShape)
                                    .padding(2.dp),
                            ) {
                                LinkMode.entries.forEach { mode ->
                                    val selected = linkMode == mode
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (selected) PureActiveBg else Color.Transparent)
                                            .clickable {
                                                linkMode = mode
                                                if (mode == LinkMode.SYNC) {
                                                    val avg = ((m1Brightness + m2Brightness) / 2f).roundToInt()
                                                    m1Brightness = avg
                                                    m2Brightness = avg
                                                    onSetMonitorBrightness("both", avg, mode.id)
                                                }
                                            }
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = mode.label,
                                            color = if (selected) PureActiveInk else PureInkSec,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            MonoCircleIconBtn(DeckGlyph.CLOSE, false, 28.dp, 12.dp) {
                                showDisplaysSheet = false
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("M1 · $m1Name", color = PureInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(m1Backend, color = PureInkMuted, fontSize = 10.5.sp)
                        }
                        IosPillSlider(
                            value = m1Brightness,
                            muted = false,
                            glyph = DeckGlyph.SUN,
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            onDragStateChange = { isDraggingBrightness = it },
                            onValueChange = { v ->
                                m1Brightness = v
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastBrightSendMs >= 32L) {
                                    lastBrightSendMs = now
                                    onSetMonitorBrightness("m1", v, linkMode.id)
                                }
                            },
                            onValueCommit = {
                                m1Brightness = it
                                onSetMonitorBrightness("m1", it, linkMode.id)
                            },
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("M2 · $m2Name", color = PureInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(m2Backend, color = PureInkMuted, fontSize = 10.5.sp)
                        }
                        IosPillSlider(
                            value = m2Brightness,
                            muted = false,
                            glyph = DeckGlyph.SUN,
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            onDragStateChange = { isDraggingBrightness = it },
                            onValueChange = { v ->
                                m2Brightness = v
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastBrightSendMs >= 32L) {
                                    lastBrightSendMs = now
                                    onSetMonitorBrightness("m2", v, linkMode.id)
                                }
                            },
                            onValueCommit = {
                                m2Brightness = it
                                onSetMonitorBrightness("m2", it, linkMode.id)
                            },
                        )
                    }
                }
            }
        }

        // ===== EXPANDED PER-APP AUDIO MIXER SHEET =====
        AnimatedVisibility(
            visible = showMixerSheet,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showMixerSheet = false },
                    )
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(PureSheetBg)
                        .border(0.9.dp, PureTileBorderHi, RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Audio Mixer", color = PureInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Core Audio per-app sessions", color = PureInkSec, fontSize = 11.sp)
                        }
                        MonoCircleIconBtn(DeckGlyph.CLOSE, false, 28.dp, 12.dp) {
                            showMixerSheet = false
                        }
                    }

                    if (ui.audioSessions.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("No active per-app audio sessions on PC", color = PureInkMuted, fontSize = 12.sp)
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ui.audioSessions.forEach { session ->
                                var appVol by remember(session.id) { mutableIntStateOf(session.volume) }
                                var draggingApp by remember(session.id) { mutableStateOf(false) }
                                var lastAppSend by remember(session.id) { mutableLongStateOf(0L) }
                                LaunchedEffect(session.volume, draggingApp) {
                                    if (!draggingApp) appVol = session.volume
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(session.name, color = PureInk, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(if (session.muted) "Muted" else "$appVol%", color = PureInkMuted, fontSize = 11.sp)
                                    }
                                    IosPillSlider(
                                        value = if (session.muted) 0 else appVol,
                                        muted = session.muted,
                                        glyph = DeckGlyph.VOLUME,
                                        modifier = Modifier.fillMaxWidth().height(38.dp),
                                        onIconTap = { onToggleAppMute(session.id) },
                                        onDragStateChange = { draggingApp = it },
                                        onValueChange = { v ->
                                            appVol = v
                                            val now = SystemClock.elapsedRealtime()
                                            if (now - lastAppSend >= 28L) {
                                                lastAppSend = now
                                                onSetAppVolume(session.id, v)
                                            }
                                        },
                                        onValueCommit = {
                                            appVol = it
                                            onSetAppVolume(session.id, it)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ===== DESTRUCTIVE POWER ACTION CONFIRMATION =====
        val confirmBtn = pendingConfirmBtn
        if (confirmBtn != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { pendingConfirmBtn = null },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(PureSheetBg)
                        .border(0.9.dp, PureTileBorderHi, RoundedCornerShape(20.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Confirm ${confirmBtn.name}?", color = PureInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("This will immediately ${confirmBtn.action} your PC.", color = PureInkSec, fontSize = 12.5.sp)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { pendingConfirmBtn = null }) {
                            Text("Cancel", color = PureInkSec)
                        }
                        Spacer(Modifier.width(6.dp))
                        Button(
                            onClick = {
                                val id = confirmBtn.id
                                pendingConfirmBtn = null
                                onTriggerDeck(id, true)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PureActiveBg, contentColor = PureActiveInk),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Confirm", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// BIG TACTILE SQUARE (1x1) & RECTANGLE (2x1) MONOCHROME BUTTON TILE
// =========================================================================
@Composable
private fun BigMonoButtonTile(
    spec: DeckTileSpec,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "bigTilePress",
    )

    val bg = if (spec.active) PureActiveBg else PureTile
    val ink = if (spec.active) PureActiveInk else PureInk
    val subInk = if (spec.active) Color(0x99050506) else PureInkSec
    val badgeBg = if (spec.active) Color(0x18050506) else Color(0x14FFFFFF)
    val iconBg = if (spec.active) Color(0x16050506) else Color(0x14FFFFFF)

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(0.8.dp, if (spec.active) PureActiveBg else PureTileBorder, RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = spec.onClick,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                DeckVectorIcon(glyph = spec.glyph, tint = ink, size = 17.dp)
            }

            if (spec.macroSteps > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (i in 1..spec.macroSteps) {
                        val done = i <= spec.macroDone
                        Box(
                            modifier = Modifier
                                .size(6.5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        spec.active && done -> PureActiveInk
                                        spec.active -> Color(0x33050506)
                                        done -> PureInk
                                        else -> Color(0x2EFFFFFF)
                                    }
                                )
                        )
                    }
                }
            } else if (spec.badge.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 7.dp, vertical = 2.5.dp),
                ) {
                    Text(
                        text = spec.badge,
                        color = subInk,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = spec.title,
                color = ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = spec.subtitle,
                color = subInk,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// =========================================================================
// iOS CONTROL CENTER LIVE RUBBER-BANDING PILL SLIDER
// =========================================================================
@Composable
private fun IosPillSlider(
    value: Int,
    muted: Boolean,
    glyph: DeckGlyph,
    modifier: Modifier = Modifier,
    onIconTap: (() -> Unit)? = null,
    onDragStateChange: (Boolean) -> Unit = {},
    onValueChange: (Int) -> Unit,
    onValueCommit: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    var overshootPx by remember { mutableFloatStateOf(0f) }
    var lastDetent by remember { mutableIntStateOf(value / 5) }
    var currentDragVal by remember { mutableIntStateOf(value) }

    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueCommit by rememberUpdatedState(onValueCommit)
    val latestOnDragStateChange by rememberUpdatedState(onDragStateChange)

    LaunchedEffect(value) { currentDragVal = value }

    val animOvershoot by animateFloatAsState(
        targetValue = overshootPx,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "sliderRubberband",
    )

    val fraction = (value.coerceIn(0, 100) / 100f)
    val label = if (muted) "Muted" else "$value%"
    val radius = 15.dp

    fun updateFromX(x: Float) {
        val ratio = x / widthPx.coerceAtLeast(1f)
        overshootPx = when {
            ratio < 0f -> {
                val over = ratio * widthPx
                (over * widthPx * 0.14f) / (widthPx + 0.14f * abs(over))
            }
            ratio > 1f -> {
                val over = (ratio - 1f) * widthPx
                (over * widthPx * 0.14f) / (widthPx + 0.14f * abs(over))
            }
            else -> 0f
        }
        val pct = (ratio.coerceIn(0f, 1f) * 100f).roundToInt()
        if (pct != currentDragVal) {
            currentDragVal = pct
            val detent = pct / 5
            if (detent != lastDetent) {
                lastDetent = detent
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            latestOnValueChange(pct)
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                translationX = animOvershoot * 0.45f
                scaleX = 1f + (abs(animOvershoot) / 520f)
            }
            .clip(RoundedCornerShape(radius))
            .background(PureTrack)
            .border(0.8.dp, PureTileBorder, RoundedCornerShape(radius))
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(onIconTap) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val iconZone = onIconTap != null && startX < size.width * 0.18f
                    var dragging = !iconZone

                    if (dragging) {
                        down.consume()
                        latestOnDragStateChange(true)
                        updateFromX(startX)
                    }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed) {
                            change.consume()
                            if (dragging) {
                                overshootPx = 0f
                                latestOnDragStateChange(false)
                                latestOnValueCommit(currentDragVal)
                            } else if (iconZone) {
                                onIconTap?.invoke()
                            }
                            break
                        }
                        if (!dragging && abs(change.position.x - startX) > 10f) {
                            dragging = true
                            latestOnDragStateChange(true)
                        }
                        if (dragging) {
                            change.consume()
                            updateFromX(change.position.x)
                        }
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(if (muted) Color(0x47F5F5F7) else PureActiveBg)
        )

        SliderOverlayContent(
            glyph = glyph,
            value = value,
            muted = muted,
            label = label,
            ink = PureInk,
            modifier = Modifier.fillMaxSize(),
        )

        SliderOverlayContent(
            glyph = glyph,
            value = value,
            muted = muted,
            label = label,
            ink = PureActiveInk,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(right = size.width * fraction) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
    }
}

@Composable
private fun SliderOverlayContent(
    glyph: DeckGlyph,
    value: Int,
    muted: Boolean,
    label: String,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        DeckVectorIcon(
            glyph = glyph,
            tint = ink,
            size = 18.dp,
            level = if (muted) 0 else value,
            muted = muted,
        )
        Text(
            text = label,
            color = ink,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun MonoCircleIconBtn(
    glyph: DeckGlyph,
    active: Boolean,
    size: Dp,
    iconSize: Dp = 14.dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "circlePress",
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (active) PureActiveBg else PureTile)
            .border(0.8.dp, if (active) PureActiveBg else PureTileBorder, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        DeckVectorIcon(
            glyph = glyph,
            tint = if (active) PureActiveInk else PureInkSec,
            size = iconSize,
        )
    }
}

// =========================================================================
// CRISP SF-INSPIRED MONOCHROME VECTOR GLYPHS (COMPOSE CANVAS)
// =========================================================================
@Composable
private fun DeckVectorIcon(
    glyph: DeckGlyph,
    tint: Color,
    size: Dp,
    level: Int = 70,
    muted: Boolean = false,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = minOf(w, h)
        val stroke = Stroke(width = s * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (glyph) {
            DeckGlyph.SUN -> {
                val c = Offset(w / 2f, h / 2f)
                drawCircle(tint, radius = s * 0.19f, center = c, style = stroke)
                val inner = s * 0.31f
                val outer = s * (0.41f + (level / 100f) * 0.06f)
                for (i in 0 until 8) {
                    val rad = Math.toRadians(i * 45.0)
                    drawLine(
                        tint,
                        Offset(c.x + (cos(rad) * inner).toFloat(), c.y + (sin(rad) * inner).toFloat()),
                        Offset(c.x + (cos(rad) * outer).toFloat(), c.y + (sin(rad) * outer).toFloat()),
                        strokeWidth = stroke.width,
                        cap = StrokeCap.Round,
                    )
                }
            }
            DeckGlyph.VOLUME -> {
                val p = Path().apply {
                    moveTo(s * 0.14f, s * 0.38f)
                    lineTo(s * 0.30f, s * 0.38f)
                    lineTo(s * 0.48f, s * 0.22f)
                    lineTo(s * 0.48f, s * 0.78f)
                    lineTo(s * 0.30f, s * 0.62f)
                    lineTo(s * 0.14f, s * 0.62f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                if (muted || level <= 0) {
                    drawLine(tint, Offset(s * 0.64f, s * 0.38f), Offset(s * 0.88f, s * 0.62f), stroke.width, StrokeCap.Round)
                    drawLine(tint, Offset(s * 0.88f, s * 0.38f), Offset(s * 0.64f, s * 0.62f), stroke.width, StrokeCap.Round)
                } else {
                    drawArc(tint, -45f, 90f, false, Offset(s * 0.50f, s * 0.32f), Size(s * 0.22f, s * 0.36f), style = stroke)
                    if (level > 50) {
                        drawArc(tint, -45f, 90f, false, Offset(s * 0.52f, s * 0.20f), Size(s * 0.36f, s * 0.60f), style = stroke)
                    }
                }
            }
            DeckGlyph.MIC_ON, DeckGlyph.MIC_OFF -> {
                drawRoundRect(tint, Offset(s * 0.36f, s * 0.14f), Size(s * 0.28f, s * 0.44f), CornerRadius(s * 0.14f), style = stroke)
                drawArc(tint, 0f, 180f, false, Offset(s * 0.22f, s * 0.26f), Size(s * 0.56f, s * 0.48f), style = stroke)
                drawLine(tint, Offset(s * 0.50f, s * 0.74f), Offset(s * 0.50f, s * 0.88f), stroke.width, StrokeCap.Round)
                if (glyph == DeckGlyph.MIC_OFF) {
                    drawLine(tint, Offset(s * 0.16f, s * 0.16f), Offset(s * 0.84f, s * 0.84f), stroke.width, StrokeCap.Round)
                }
            }
            DeckGlyph.CAPTURE -> {
                drawCorner(tint, s, 0.18f, 0.18f, 1f, 1f, stroke.width)
                drawCorner(tint, s, 0.82f, 0.18f, -1f, 1f, stroke.width)
                drawCorner(tint, s, 0.18f, 0.82f, 1f, -1f, stroke.width)
                drawCorner(tint, s, 0.82f, 0.82f, -1f, -1f, stroke.width)
                drawCircle(tint, s * 0.12f, Offset(s * 0.5f, s * 0.5f), style = stroke)
            }
            DeckGlyph.LOCK -> {
                drawRoundRect(tint, Offset(s * 0.22f, s * 0.46f), Size(s * 0.56f, s * 0.40f), CornerRadius(s * 0.10f), style = stroke)
                drawArc(tint, 180f, 180f, false, Offset(s * 0.32f, s * 0.18f), Size(s * 0.36f, s * 0.56f), style = stroke)
            }
            DeckGlyph.CODE -> {
                val l = Path().apply { moveTo(s * 0.36f, s * 0.28f); lineTo(s * 0.16f, s * 0.50f); lineTo(s * 0.36f, s * 0.72f) }
                val r = Path().apply { moveTo(s * 0.64f, s * 0.28f); lineTo(s * 0.84f, s * 0.50f); lineTo(s * 0.64f, s * 0.72f) }
                drawPath(l, tint, style = stroke)
                drawPath(r, tint, style = stroke)
            }
            DeckGlyph.TERMINAL -> {
                val p = Path().apply { moveTo(s * 0.20f, s * 0.30f); lineTo(s * 0.42f, s * 0.50f); lineTo(s * 0.20f, s * 0.70f) }
                drawPath(p, tint, style = stroke)
                drawLine(tint, Offset(s * 0.50f, s * 0.72f), Offset(s * 0.82f, s * 0.72f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.MACRO, DeckGlyph.SPARK -> {
                val top = Path().apply {
                    moveTo(s * 0.50f, s * 0.16f); lineTo(s * 0.84f, s * 0.36f); lineTo(s * 0.50f, s * 0.56f); lineTo(s * 0.16f, s * 0.36f); close()
                }
                val mid = Path().apply { moveTo(s * 0.18f, s * 0.56f); lineTo(s * 0.50f, s * 0.74f); lineTo(s * 0.82f, s * 0.56f) }
                val bot = Path().apply { moveTo(s * 0.18f, s * 0.72f); lineTo(s * 0.50f, s * 0.88f); lineTo(s * 0.82f, s * 0.72f) }
                drawPath(top, tint, style = stroke)
                drawPath(mid, tint, style = stroke)
                drawPath(bot, tint, style = stroke)
            }
            DeckGlyph.DISPLAY -> {
                drawRoundRect(tint, Offset(s * 0.14f, s * 0.20f), Size(s * 0.72f, s * 0.50f), CornerRadius(s * 0.08f), style = stroke)
                drawLine(tint, Offset(s * 0.34f, s * 0.84f), Offset(s * 0.66f, s * 0.84f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.50f, s * 0.70f), Offset(s * 0.50f, s * 0.84f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.TOPO_ONLY_1 -> {
                // Left monitor filled (active), right monitor dimmed outline
                drawRoundRect(tint, Offset(s * 0.08f, s * 0.24f), Size(s * 0.38f, s * 0.44f), CornerRadius(s * 0.07f))
                drawRoundRect(tint.copy(alpha = 0.32f), Offset(s * 0.54f, s * 0.24f), Size(s * 0.38f, s * 0.44f), CornerRadius(s * 0.07f), style = stroke)
                drawLine(tint, Offset(s * 0.20f, s * 0.80f), Offset(s * 0.34f, s * 0.80f), stroke.width, StrokeCap.Round)
                drawLine(tint.copy(alpha = 0.32f), Offset(s * 0.66f, s * 0.80f), Offset(s * 0.80f, s * 0.80f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.TOPO_ONLY_2 -> {
                // Left monitor dimmed outline, right monitor filled (active)
                drawRoundRect(tint.copy(alpha = 0.32f), Offset(s * 0.08f, s * 0.24f), Size(s * 0.38f, s * 0.44f), CornerRadius(s * 0.07f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.54f, s * 0.24f), Size(s * 0.38f, s * 0.44f), CornerRadius(s * 0.07f))
                drawLine(tint.copy(alpha = 0.32f), Offset(s * 0.20f, s * 0.80f), Offset(s * 0.34f, s * 0.80f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.66f, s * 0.80f), Offset(s * 0.80f, s * 0.80f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.TOPO_DUPLICATE -> {
                // Overlapping twin screens
                drawRoundRect(tint.copy(alpha = 0.45f), Offset(s * 0.14f, s * 0.18f), Size(s * 0.52f, s * 0.44f), CornerRadius(s * 0.08f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.34f, s * 0.36f), Size(s * 0.52f, s * 0.44f), CornerRadius(s * 0.08f), style = stroke)
            }
            DeckGlyph.TOPO_EXTEND -> {
                // Side-by-side active twin screens
                drawRoundRect(tint, Offset(s * 0.08f, s * 0.24f), Size(s * 0.38f, s * 0.44f), CornerRadius(s * 0.07f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.54f, s * 0.24f), Size(s * 0.38f, s * 0.44f), CornerRadius(s * 0.07f), style = stroke)
                drawLine(tint, Offset(s * 0.20f, s * 0.80f), Offset(s * 0.34f, s * 0.80f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.66f, s * 0.80f), Offset(s * 0.80f, s * 0.80f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.MOON -> {
                val p = Path().apply {
                    moveTo(s * 0.68f, s * 0.64f)
                    cubicTo(s * 0.42f, s * 0.64f, s * 0.34f, s * 0.38f, s * 0.48f, s * 0.18f)
                    cubicTo(s * 0.24f, s * 0.22f, s * 0.14f, s * 0.48f, s * 0.26f, s * 0.70f)
                    cubicTo(s * 0.38f, s * 0.88f, s * 0.72f, s * 0.84f, s * 0.82f, s * 0.62f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            DeckGlyph.NIGHT_LIGHT -> {
                drawCircle(tint, s * 0.22f, Offset(s * 0.5f, s * 0.5f), style = stroke)
                drawLine(tint, Offset(s * 0.5f, s * 0.12f), Offset(s * 0.5f, s * 0.20f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.5f, s * 0.80f), Offset(s * 0.5f, s * 0.88f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.12f, s * 0.5f), Offset(s * 0.20f, s * 0.5f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.80f, s * 0.5f), Offset(s * 0.88f, s * 0.5f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.BOLT -> {
                val p = Path().apply {
                    moveTo(s * 0.56f, s * 0.12f); lineTo(s * 0.22f, s * 0.54f); lineTo(s * 0.48f, s * 0.54f)
                    lineTo(s * 0.44f, s * 0.88f); lineTo(s * 0.78f, s * 0.46f); lineTo(s * 0.52f, s * 0.46f); close()
                }
                drawPath(p, tint, style = stroke)
            }
            DeckGlyph.HEADPHONES -> {
                drawArc(tint, 180f, 180f, false, Offset(s * 0.18f, s * 0.20f), Size(s * 0.64f, s * 0.64f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.16f, s * 0.52f), Size(s * 0.16f, s * 0.30f), CornerRadius(s * 0.06f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.68f, s * 0.52f), Size(s * 0.16f, s * 0.30f), CornerRadius(s * 0.06f), style = stroke)
            }
            DeckGlyph.MIXER -> {
                val xs = listOf(0.24f, 0.50f, 0.76f)
                val ys = listOf(0.62f, 0.36f, 0.68f)
                xs.indices.forEach { i ->
                    drawLine(tint, Offset(s * xs[i], s * 0.16f), Offset(s * xs[i], s * 0.84f), stroke.width, StrokeCap.Round)
                    drawCircle(tint, s * 0.09f, Offset(s * xs[i], s * ys[i]))
                }
            }
            DeckGlyph.EXPAND -> {
                drawLine(tint, Offset(s * 0.58f, s * 0.42f), Offset(s * 0.84f, s * 0.16f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.64f, s * 0.16f), Offset(s * 0.84f, s * 0.16f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.84f, s * 0.16f), Offset(s * 0.84f, s * 0.36f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.42f, s * 0.58f), Offset(s * 0.16f, s * 0.84f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.16f, s * 0.64f), Offset(s * 0.16f, s * 0.84f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.16f, s * 0.84f), Offset(s * 0.36f, s * 0.84f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.CLOSE -> {
                drawLine(tint, Offset(s * 0.24f, s * 0.24f), Offset(s * 0.76f, s * 0.76f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.76f, s * 0.24f), Offset(s * 0.24f, s * 0.76f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.SETTINGS -> {
                drawCircle(tint, s * 0.18f, Offset(s * 0.5f, s * 0.5f), style = stroke)
                for (i in 0 until 6) {
                    val rad = Math.toRadians(i * 60.0)
                    drawLine(
                        tint,
                        Offset(s * 0.5f + (cos(rad) * s * 0.28f).toFloat(), s * 0.5f + (sin(rad) * s * 0.28f).toFloat()),
                        Offset(s * 0.5f + (cos(rad) * s * 0.40f).toFloat(), s * 0.5f + (sin(rad) * s * 0.40f).toFloat()),
                        stroke.width,
                        StrokeCap.Round,
                    )
                }
            }
            DeckGlyph.CLIPBOARD -> {
                drawRoundRect(tint, Offset(s * 0.22f, s * 0.22f), Size(s * 0.56f, s * 0.64f), CornerRadius(s * 0.08f), style = stroke)
                drawRoundRect(tint, Offset(s * 0.36f, s * 0.14f), Size(s * 0.28f, s * 0.14f), CornerRadius(s * 0.05f), style = stroke)
                drawLine(tint, Offset(s * 0.34f, s * 0.48f), Offset(s * 0.66f, s * 0.48f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.34f, s * 0.64f), Offset(s * 0.56f, s * 0.64f), stroke.width, StrokeCap.Round)
            }
            DeckGlyph.WINDOWS -> {
                drawRoundRect(tint, Offset(s * 0.14f, s * 0.26f), Size(s * 0.54f, s * 0.46f), CornerRadius(s * 0.08f), style = stroke)
                drawLine(tint, Offset(s * 0.16f, s * 0.38f), Offset(s * 0.66f, s * 0.38f), stroke.width * 0.85f, StrokeCap.Round)
                drawRoundRect(tint, Offset(s * 0.34f, s * 0.40f), Size(s * 0.52f, s * 0.42f), CornerRadius(s * 0.08f), style = stroke)
            }
        }
    }
}

private fun DrawScope.drawCorner(tint: Color, s: Float, x: Float, y: Float, dx: Float, dy: Float, sw: Float) {
    val len = 0.16f
    drawLine(tint, Offset(s * x, s * y), Offset(s * (x + dx * len), s * y), sw, StrokeCap.Round)
    drawLine(tint, Offset(s * x, s * y), Offset(s * x, s * (y + dy * len)), sw, StrokeCap.Round)
}

private fun resolveGlyphForAction(action: String, icon: String, micMuted: Boolean): DeckGlyph {
    val a = action.lowercase()
    val ic = icon.lowercase()
    return when {
        a.contains("mic") || ic == "mic" -> if (micMuted) DeckGlyph.MIC_OFF else DeckGlyph.MIC_ON
        a.contains("volume") || a.contains("mute") || a.contains("media_") || ic.startsWith("vol") -> DeckGlyph.VOLUME
        a.contains("brightness") || ic.contains("bright") || ic == "sun" -> DeckGlyph.SUN
        a.contains("lock") || a.contains("sleep") || a.contains("hibernate") || a.contains("sign_out") || a.contains("shutdown") || a.contains("restart") -> DeckGlyph.LOCK
        a.contains("power_saver") || a.contains("power_balanced") || a.contains("power_performance") || a.contains("battery") -> DeckGlyph.BOLT
        a.contains("capture") || a.contains("snip") || a.contains("screenshot") || ic == "camera" -> DeckGlyph.CAPTURE
        a.contains("night") || ic == "moon" -> DeckGlyph.NIGHT_LIGHT
        a.contains("dnd") || ic == "bell_off" -> DeckGlyph.MOON
        a.contains("command") || a == "terminal" || ic.contains("term") -> DeckGlyph.TERMINAL
        a.contains("settings") || a == "quick_settings" || ic == "settings" || ic == "sliders" -> DeckGlyph.SETTINGS
        a.contains("app") || ic.contains("code") -> DeckGlyph.CODE
        a.contains("display") || a.contains("monitor") || a == "show_desktop" || a.startsWith("desktop_") -> DeckGlyph.DISPLAY
        a.contains("clipboard") -> DeckGlyph.CLIPBOARD
        a.contains("window") || a == "task_view" || a.startsWith("snap_") || a.startsWith("win_") -> DeckGlyph.WINDOWS
        a.contains("macro") -> DeckGlyph.MACRO
        a.contains("hotkey") -> DeckGlyph.BOLT
        a.contains("audio_cycle") || ic == "headphones" -> DeckGlyph.HEADPHONES
        else -> DeckGlyph.SPARK
    }
}

private fun resolveTagForAction(action: String): String = when (action.lowercase()) {
    "mute_audio", "volume_set", "volume_up", "volume_down" -> "AUDIO"
    "mic_mute" -> "MIC"
    "open_website" -> "WEB"
    "open_app" -> "APP"
    "open_folder" -> "DIR"
    "custom_command" -> "CMD"
    "custom_webhook" -> "HOOK"
    "hotkey" -> "KEY"
    "macro_chain" -> "MACRO"
    "night_light" -> "WARM"
    "dnd_toggle" -> "DND"
    "screen_snip" -> "SNIP"
    "audio_cycle" -> "OUT"
    "lock", "sleep", "shutdown", "restart" -> "PWR"
    else -> "ACT"
}

private data class PlacedDeckItem(
    val btn: DeckButtonInfo,
    val col: Int,
    val row: Int,
    val colSpan: Int,
    val rowSpan: Int,
)

private fun parseDeckSpan(size: String): Pair<Int, Int> = when (size) {
    "2x1" -> 2 to 1
    "4x1" -> 4 to 1
    "1x2" -> 1 to 2
    "1x3" -> 1 to 3
    else -> 1 to 1
}

private fun layoutDeckGrid(buttons: List<DeckButtonInfo>): List<PlacedDeckItem> {
    val cols = 4
    val rows = 3
    val occ = Array(rows) { BooleanArray(cols) }
    val out = mutableListOf<PlacedDeckItem>()

    fun fits(c: Int, r: Int, w: Int, h: Int): Boolean {
        if (c < 0 || r < 0 || c + w > cols || r + h > rows) return false
        for (rr in r until r + h) {
            for (cc in c until c + w) {
                if (occ[rr][cc]) return false
            }
        }
        return true
    }

    fun mark(c: Int, r: Int, w: Int, h: Int) {
        for (rr in r until r + h) {
            for (cc in c until c + w) {
                occ[rr][cc] = true
            }
        }
    }

    for (btn in buttons) {
        val (w, h) = parseDeckSpan(btn.size)
        if (btn.col >= 0 && btn.row >= 0 && fits(btn.col, btn.row, w, h)) {
            mark(btn.col, btn.row, w, h)
            out.add(PlacedDeckItem(btn, btn.col, btn.row, w, h))
        } else {
            var placed = false
            outer@ for (r in 0..(rows - h)) {
                for (c in 0..(cols - w)) {
                    if (fits(c, r, w, h)) {
                        mark(c, r, w, h)
                        out.add(PlacedDeckItem(btn, c, r, w, h))
                        placed = true
                        break@outer
                    }
                }
            }
            if (!placed) continue
        }
    }
    return out
}

@Composable
private fun VerticalDeckSliderCard(
    label: String,
    value: Int,
    glyph: DeckGlyph,
    modifier: Modifier = Modifier,
    onIconTap: (() -> Unit)? = null,
    onDragStateChange: (Boolean) -> Unit = {},
    onValueChange: (Int) -> Unit,
    onValueCommit: (Int) -> Unit,
) {
    val clamped = value.coerceIn(0, 100)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnCommit by rememberUpdatedState(onValueCommit)
    val latestOnDrag by rememberUpdatedState(onDragStateChange)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(PureTile)
            .border(0.8.dp, PureTileBorder, RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    latestOnDrag(true)
                    fun yToPct(y: Float): Int {
                        val h = size.height.coerceAtLeast(1).toFloat()
                        return ((1f - (y / h).coerceIn(0f, 1f)) * 100f).roundToInt().coerceIn(0, 100)
                    }
                    var lastPct = yToPct(down.position.y)
                    latestOnChange(lastPct)
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val change = ev.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            latestOnCommit(lastPct)
                            latestOnDrag(false)
                            break
                        }
                        change.consume()
                        val nextPct = yToPct(change.position.y)
                        if (nextPct != lastPct) {
                            lastPct = nextPct
                            latestOnChange(nextPct)
                        }
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(fraction = clamped / 100f)
                .background(Color(0x28FFFFFF)),
        )
        Text(
            text = "$clamped%",
            color = PureInk,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp, start = 6.dp, end = 6.dp)
                .then(
                    if (onIconTap != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onIconTap,
                        )
                    } else Modifier
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            DeckVectorIcon(glyph = glyph, tint = PureInk, size = 18.dp)
            Text(
                text = label,
                color = PureInkSec,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
