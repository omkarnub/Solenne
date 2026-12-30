package com.solenne.app

import android.app.Activity
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
    private const val MAX_CACHE_BYTES = 4 * 1024 * 1024
    private const val MAX_B64_CHARS = 512 * 1024
    private const val MAX_ICON_PX = 128

    private class CachedIcon(val bitmap: ImageBitmap, val bytes: Int)

    private val cache = object : android.util.LruCache<String, CachedIcon>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: CachedIcon): Int = value.bytes.coerceAtLeast(1)
    }

    fun decode(dataUrl: String): ImageBitmap? {
        if (dataUrl.isBlank()) return null
        val b64 = dataUrl.substringAfter("base64,", "")
        if (b64.isBlank() || b64.length > MAX_B64_CHARS) return null
        val key = SolenneSecurityUtils.sha256Hex(dataUrl)
        cache.get(key)?.let { return it.bitmap }
        return runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxSrc = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxSrc <= 0) return null
            var sample = 1
            while (maxSrc / (sample * 2) >= MAX_ICON_PX) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            val img = bmp.asImageBitmap()
            cache.put(key, CachedIcon(img, bmp.allocationByteCount))
            img
        }.getOrNull()
    }
}

@Composable
private fun rememberAppIconBitmap(dataUrl: String): ImageBitmap? {
    var icon by remember(dataUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(dataUrl) {
        icon = if (dataUrl.isBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) { AppIconCache.decode(dataUrl) }
        }
    }
    return icon
}

private fun parseDeckSize(size: String): Pair<Int, Int> {
    val parts = size.trim().lowercase().split("x")
    val cs = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(1, GRID_COLS) ?: 1
    val rs = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, GRID_ROWS) ?: 1
    return cs to rs
}

private fun isSliderAction(action: String): Boolean =
    action == "widget_volume" || action == "widget_brightness"

private fun isHoldToConfirmDeckAction(btn: DeckButtonInfo): Boolean {
    if (btn.holdToConfirm) return true
    val act = btn.action.trim().lowercase()
    val nm = btn.name.trim().lowercase()
    return act == "empty_trash" || act == "empty_recycle_bin" || act == "trash_empty" ||
        (nm.contains("empty") && (nm.contains("trash") || nm.contains("recycle") || nm.contains("bin")))
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "Empty"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.roundToInt().coerceAtLeast(1)} KB"
    val mb = kb / 1024.0
    if (mb < 1024.0) return if (mb < 10.0) String.format(Locale.US, "%.1f MB", mb) else "${mb.roundToInt()} MB"
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.1f GB", gb)
}

private fun formatElapsedTimer(elapsedMs: Long): String {
    val sec = (elapsedMs / 1000L).coerceAtLeast(0L)
    val mins = sec / 60L
    val remSec = sec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, remSec)
}

/** Persists Deck recording timers & custom toggle states across pager swipes and profile switches. */
internal object SolenneDeckRuntimeState {
    val recordingStartMsMap = mutableStateMapOf<String, Long>()
    val customToggleActiveMap = mutableStateMapOf<String, Boolean>()
}

private fun normToken(s: String): String =
    s.lowercase().filter { it.isLetterOrDigit() }

private fun countMatchingOpenWindows(btn: DeckButtonInfo, windows: List<WindowItemInfo>, fgHwnd: Long): Pair<Int, Boolean> {
    if (windows.isEmpty()) return 0 to false
    val target = btn.target.trim()
    val stem = if (target.isNotEmpty() && !target.lowercase().startsWith("shell:appsfolder\\")) {
        target.substringAfterLast('\\').substringAfterLast('/').substringBeforeLast('.').let(::normToken)
    } else ""
    val labelNorm = normToken(btn.name)
    val firstWord = btn.name.trim().split(" ").firstOrNull()?.let(::normToken)?.takeIf { it.length >= 3 }.orEmpty()

    var count = 0
    var focused = false
    for (w in windows) {
        val pn = normToken(w.process)
        val tn = normToken(w.title)
        val hit = (stem.isNotEmpty() && pn == stem) ||
            (labelNorm.isNotEmpty() && (pn == labelNorm || (labelNorm.length >= 4 && pn.contains(labelNorm)))) ||
            (firstWord.isNotEmpty() && pn == firstWord) ||
            (labelNorm.length >= 4 && tn == labelNorm)
        if (hit) {
            count++
            if (fgHwnd != 0L && w.hwnd == fgHwnd) focused = true
        }
    }
    return count to focused
}

private fun deckTapFlashLabel(btn: DeckButtonInfo): String? {
    val act = btn.action.trim().lowercase()
    val nm = btn.name.trim().lowercase()
    return when {
        isHoldToConfirmDeckAction(btn) -> "Emptied"
        act == "copy" || act == "clipboard_copy" || nm == "copy" -> "Copied"
        act == "paste" || act == "clipboard_paste" || nm == "paste" -> "Pasted"
        act == "cut" || act == "clipboard_cut" || nm == "cut" -> "Cut"
        act == "undo" || nm == "undo" -> "Undone"
        act.contains("screenshot") || act.contains("capture") || nm.contains("capture") || nm.contains("screenshot") -> "Captured"
        else -> null
    }
}

@Composable
fun SolenneHybridDeckScreen(
    ui: SolenneUiState,
    onTriggerDeck: (buttonId: String, confirmed: Boolean, newWindow: Boolean) -> Unit,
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
    val lastTileTapMs = remember { mutableMapOf<String, Long>() }
    var lastOptimisticBtnId by remember { mutableStateOf<String?>(null) }
    var lastOptimisticMode by remember { mutableStateOf<String?>(null) }
    var lastOptimisticPrevRecMs by remember { mutableStateOf<Long?>(null) }
    var lastOptimisticPrevToggle by remember { mutableStateOf<Boolean?>(null) }
    var deckToastText by remember { mutableStateOf<String?>(null) }
    var lastHandledDeckErrSeq by remember { mutableIntStateOf(ui.deckErrorSeq) }
    val recordingStartMsMap = SolenneDeckRuntimeState.recordingStartMsMap
    val customToggleActiveMap = SolenneDeckRuntimeState.customToggleActiveMap
    val obsLiveRec = ui.systemStats?.obsConnected == true && ui.systemStats.obsRecording
    var recNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(recordingStartMsMap.size, obsLiveRec) {
        while (recordingStartMsMap.isNotEmpty() || obsLiveRec) {
            recNowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    LaunchedEffect(ui.deckErrorSeq) {
        if (ui.deckErrorSeq > lastHandledDeckErrSeq) {
            lastHandledDeckErrSeq = ui.deckErrorSeq
            val rollId = lastOptimisticBtnId
            if (rollId != null) {
                when (lastOptimisticMode) {
                    "recording" -> {
                        val prev = lastOptimisticPrevRecMs
                        if (prev != null) recordingStartMsMap[rollId] = prev else recordingStartMsMap.remove(rollId)
                    }
                    "toggle" -> {
                        val prev = lastOptimisticPrevToggle
                        if (prev != null) customToggleActiveMap[rollId] = prev else customToggleActiveMap.remove(rollId)
                    }
                }
                lastOptimisticBtnId = null
                lastOptimisticMode = null
            }
            val msg = ui.deckErrorText?.takeIf { it.isNotBlank() }
            if (msg != null) {
                deckToastText = msg
                delay(2000L)
                if (deckToastText == msg) deckToastText = null
            }
        }
    }
    var showWindowsPopup by remember { mutableStateOf(false) }
    var showClipboardPopup by remember { mutableStateOf(false) }
    val deckHostActivity = LocalContext.current as? Activity
    DisposableEffect(showClipboardPopup, deckHostActivity) {
        if (showClipboardPopup) {
            SolenneSecureOverlayGuard.acquire(deckHostActivity?.window, "deck_clipboard")
        }
        onDispose {
            SolenneSecureOverlayGuard.release(deckHostActivity?.window, "deck_clipboard")
        }
    }
    var showMixerPopup by remember { mutableStateOf(false) }
    var showBrightPopup by remember { mutableStateOf(false) }

    // Dynamic N-monitor brightness state (1 monitor = single slider, 2+ monitors = swipe M1..MN + All)
    val activeMonitors = ui.systemStats?.monitors.orEmpty()
    val hasMultiMonitors = activeMonitors.size >= 2
    val brightTotalSlots = if (hasMultiMonitors) activeMonitors.size + 1 else 1
    var brightTargetIdx by remember { mutableIntStateOf(0) } // 0..N-1 = individual monitor, N = All
    LaunchedEffect(brightTotalSlots) {
        if (brightTargetIdx >= brightTotalSlots) brightTargetIdx = 0
    }
    var localVolume by remember(ui.volume) { mutableIntStateOf(ui.volume.coerceIn(0, 100)) }
    val monitorBrightMap = remember { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(activeMonitors) {
        activeMonitors.forEachIndexed { idx, mon ->
            monitorBrightMap[idx] = mon.brightness.coerceIn(0, 100)
        }
    }
    fun getMonBright(idx: Int): Int =
        monitorBrightMap[idx] ?: (activeMonitors.getOrNull(idx)?.brightness ?: 75).coerceIn(0, 100)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeckBg)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Ultra-minimal top profile strip (zero "DECK" / "Page 1" clutter)
            val showAutoCtxPill = ui.autoContextEnabled && (ui.autoContextLockedManual || ui.autoContextApp.isNotBlank())
            if (profiles.size > 1 || pages.size > 1 || showAutoCtxPill) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp),
                ) {
                    if (showAutoCtxPill) {
                        val isManual = ui.autoContextLockedManual
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .clip(CircleShape)
                                .background(if (isManual) Color(0x28F5F5F7) else Color(0x14F5F5F7))
                                .border(
                                    0.6.dp,
                                    if (isManual) Color(0x55F5F5F7) else Color(0x22F5F5F7),
                                    CircleShape,
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (isManual) onResumeAutoContext() else onToggleAutoContext(false)
                                }
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = if (isManual) "Manual · Resume Auto" else "Auto · ${ui.autoContextApp.take(14)}",
                                color = if (isManual) DeckText else DeckTextMuted,
                                fontSize = 9.5.sp,
                                fontWeight = if (isManual) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (profiles.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            profiles.forEach { prof ->
                                val selected = prof.name == activeProfile?.name
                                val profInteraction = remember { MutableInteractionSource() }
                                val profPressed by profInteraction.collectIsPressedAsState()
                                val labelColor by animateColorAsState(
                                    targetValue = if (selected) DeckText else Color(0x52F5F5F7),
                                    animationSpec = tween(180),
                                    label = "profColor",
                                )
                                val profScale by animateFloatAsState(
                                    targetValue = if (profPressed) 0.91f else 1f,
                                    animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessHigh),
                                    label = "profScale",
                                )
                                val underlineW by animateDpAsState(
                                    targetValue = if (selected) 16.dp else 0.dp,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                    label = "profUnderline",
                                )
                                Column(
                                    modifier = Modifier
                                        .graphicsLayer(scaleX = profScale, scaleY = profScale)
                                        .clickable(
                                            interactionSource = profInteraction,
                                            indication = null,
                                        ) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectProfile(prof.name)
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = prof.name,
                                        color = labelColor,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        letterSpacing = 0.4.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(underlineW)
                                            .height(1.8.dp)
                                            .clip(CircleShape)
                                            .background(DeckText.copy(alpha = if (selected) 0.92f else 0f)),
                                    )
                                }
                            }
                        }
                    }

                    if (pages.size > 1) {
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            pages.forEachIndexed { idx, _ ->
                                val selected = idx == safePageIdx
                                Box(
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            activePageIndex = idx
                                        }
                                        .padding(horizontal = 3.dp, vertical = 4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(if (selected) 12.dp else 4.dp)
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) DeckText else Color(0x40F5F5F7)),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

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
                                val target = if (!hasMultiMonitors) 0 else brightTargetIdx.coerceIn(0, activeMonitors.size)
                                val isAllTarget = hasMultiMonitors && target == activeMonitors.size
                                val pct = if (isAllTarget) {
                                    (activeMonitors.indices.map { getMonBright(it) }.average()).roundToInt().coerceIn(0, 100)
                                } else {
                                    getMonBright(target)
                                }
                                val brightLabel = when {
                                    !hasMultiMonitors -> btn.name
                                    isAllTarget -> if (isSlim) "All" else if (activeMonitors.size == 2) "Both Displays" else "All Displays"
                                    else -> {
                                        val monName = activeMonitors.getOrNull(target)?.name?.take(12)?.ifBlank { "Display ${target + 1}" } ?: "Display ${target + 1}"
                                        if (isSlim) "M${target + 1}" else monName
                                    }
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
                                        onCrossSwipe = if (hasMultiMonitors) { dir ->
                                            brightTargetIdx = (brightTargetIdx + dir + brightTotalSlots) % brightTotalSlots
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
                                        onLongPress = if (hasMultiMonitors) {
                                            { showBrightPopup = true }
                                        } else null,
                                        onValueChange = { nextPct ->
                                            if (isAllTarget) {
                                                activeMonitors.indices.forEach { idx -> monitorBrightMap[idx] = nextPct }
                                                onSetMonitorBrightness("all", nextPct, "sync")
                                            } else {
                                                monitorBrightMap[target] = nextPct
                                                onSetMonitorBrightness("m${target + 1}", nextPct, "sync")
                                            }
                                        },
                                    )
                                    // Dynamic dot indicator (M1..MN + All) when 2+ monitors active
                                    if (hasMultiMonitors) {
                                        val dotInk = if ((!isHoriz && pct > 12) || (isHoriz && pct > 52)) DeckActiveInk else DeckText
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            for (dotIdx in 0 until brightTotalSlots) {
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
                            val sysStatsForObs = ui.systemStats
                            val obsConn = sysStatsForObs?.obsConnected == true
                            val isObsRecTile = btn.id.equals("str_obs_rec", ignoreCase = true) || btn.name.contains("obs record", ignoreCase = true)
                            val isObsStmTile = btn.id.equals("str_obs_stm", ignoreCase = true) || btn.name.contains("obs stream", ignoreCase = true)
                            val recStartMs = recordingStartMsMap[btn.id]
                            val isRecordingActive = when {
                                obsConn && isObsRecTile -> sysStatsForObs?.obsRecording == true
                                obsConn && isObsStmTile -> sysStatsForObs?.obsStreaming == true
                                else -> btn.toggleMode == "recording" && recStartMs != null
                            }
                            val isCustomToggleActive = btn.toggleMode == "toggle" && (customToggleActiveMap[btn.id] == true)
                            val isActiveToggle = when (btn.action) {
                                "mic_mute" -> ui.micMuted
                                "mute_audio" -> ui.isMuted
                                "night_light", "night_light_toggle" -> ui.nightLightOn
                                "dnd_toggle", "dnd" -> ui.dndOn
                                "win_dark_mode" -> ui.darkModeOn
                                else -> isCustomToggleActive
                            }
                            val liveIcon = when {
                                btn.action == "mic_mute" && ui.micMuted -> "mic_off"
                                btn.action == "mute_audio" && ui.isMuted -> "vol_mute"
                                btn.action == "media_play_pause" && isPlaying -> "pause"
                                else -> btn.icon
                            }
                            val sysStats = ui.systemStats
                            val (appWinCount, appFocused) = if (btn.action == "open_app" || btn.action == "terminal" || btn.action == "calculator") {
                                countMatchingOpenWindows(btn, ui.openWindows, sysStats?.foregroundHwnd ?: 0L)
                            } else {
                                0 to false
                            }
                            val statBigMetric: String? = when (btn.action) {
                                "stat_battery" -> sysStats?.batteryPct?.let { "$it%" } ?: "AC"
                                "stat_cpu" -> sysStats?.let { "${it.cpuPct.roundToInt()}%" } ?: "--"
                                "stat_ram" -> sysStats?.let { String.format(Locale.US, "%.1fG", it.ramUsedGb) } ?: "--"
                                "stat_gpu" -> sysStats?.gpuTempC?.let { "${it.roundToInt()}°" }
                                    ?: sysStats?.let { "${it.gpuPct.roundToInt()}%" } ?: "--"
                                else -> null
                            }
                            val vitalSubLabel: String? = when {
                                isRecordingActive -> when {
                                    obsConn && isObsRecTile -> formatElapsedTimer(sysStats?.obsRecordingMs ?: 0L)
                                    obsConn && isObsStmTile -> "LIVE"
                                    else -> formatElapsedTimer(recNowMs - (recStartMs ?: recNowMs))
                                }
                                btn.action == "empty_trash" -> sysStats?.let { formatBytesCompact(it.recycleBinBytes) }
                                btn.action == "open_windows" -> if (ui.openWindows.isEmpty()) "None" else "${ui.openWindows.size} open"
                                btn.action == "open_clipboard" -> if (ui.clipboardItems.isEmpty()) "Empty" else "${ui.clipboardItems.size} clips"
                                btn.action == "display_mode" -> sysStats?.monitors?.size?.takeIf { it > 0 }?.let { n ->
                                    if (n == 1) "1 display" else "$n displays"
                                }
                                btn.action == "mute_audio" -> if (ui.isMuted) "Muted" else "${ui.volume}%"
                                btn.action == "mic_mute" -> if (ui.micMuted) "Muted" else "Live"
                                btn.action == "night_light" || btn.action == "night_light_toggle" -> if (ui.nightLightOn) "On" else "Off"
                                btn.action == "dnd_toggle" || btn.action == "dnd" -> if (ui.dndOn) "On" else "Off"
                                btn.action == "win_dark_mode" -> if (ui.darkModeOn) "Dark" else "Light"
                                btn.action == "stat_battery" -> if (sysStats?.batteryCharging == true) "Plugged" else "Battery"
                                appWinCount > 1 -> "$appWinCount win"
                                else -> null
                            }
                            DeckButtonTile(
                                btn = btn,
                                iconOverride = liveIcon,
                                isActive = isActiveToggle,
                                isSubtleActive = (btn.action == "media_play_pause" && isPlaying) || appWinCount > 0,
                                isFocusedApp = appFocused,
                                isRecordingActive = isRecordingActive,
                                subLabel = vitalSubLabel,
                                statBigMetric = statBigMetric,
                                isWide = cs > rs,
                                isCompactSquare = cs == 1 && rs == 1,
                                colSpan = cs,
                                rowSpan = rs,
                                holdToConfirm = isHoldToConfirmDeckAction(btn),
                                feedbackLabel = deckTapFlashLabel(btn),
                                onLongPressNewWindow = if (
                                    btn.action == "open_app" ||
                                    btn.action == "terminal" ||
                                    btn.action == "calculator" ||
                                    btn.action == "file_explorer"
                                ) {
                                    { onTriggerDeck(btn.id, false, true) }
                                } else {
                                    null
                                },
                                onClick = {
                                    val tapNowMs = System.currentTimeMillis()
                                    val prevTapMs = lastTileTapMs[btn.id] ?: 0L
                                    if (tapNowMs - prevTapMs < 250L) return@DeckButtonTile
                                    lastTileTapMs[btn.id] = tapNowMs

                                    lastOptimisticBtnId = null
                                    lastOptimisticMode = null
                                    if (btn.toggleMode == "recording" && !(obsConn && (isObsRecTile || isObsStmTile))) {
                                        lastOptimisticBtnId = btn.id
                                        lastOptimisticMode = "recording"
                                        lastOptimisticPrevRecMs = recordingStartMsMap[btn.id]
                                        if (recordingStartMsMap.containsKey(btn.id)) {
                                            recordingStartMsMap.remove(btn.id)
                                        } else {
                                            recNowMs = tapNowMs
                                            recordingStartMsMap[btn.id] = tapNowMs
                                        }
                                    } else if (btn.toggleMode == "toggle") {
                                        lastOptimisticBtnId = btn.id
                                        lastOptimisticMode = "toggle"
                                        val prev = customToggleActiveMap[btn.id]
                                        lastOptimisticPrevToggle = prev
                                        customToggleActiveMap[btn.id] = !(prev ?: false)
                                    }
                                    when (btn.action) {
                                        "display_mode" -> showDisplayPopup = true
                                        "open_windows" -> showWindowsPopup = true
                                        "open_clipboard" -> showClipboardPopup = true
                                        "mute_audio" -> onToggleMute()
                                        "mic_mute" -> onToggleMicMute()
                                        "stat_battery", "stat_cpu", "stat_ram", "stat_gpu" -> {}
                                        "shutdown", "restart", "hibernate", "sign_out", "sleep" -> {
                                            if (!ui.deckPowerEnabled) return@DeckButtonTile
                                            if (ui.deckConfirmPower) {
                                                pendingPowerBtn = btn
                                            } else {
                                                onTriggerDeck(btn.id, true, false)
                                            }
                                        }
                                        else -> onTriggerDeck(btn.id, false, false)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // Deck Error Toast (auto-dismisses after 2s, e.g., "OBS not running")
        AnimatedVisibility(
            visible = deckToastText != null,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xEE18181B))
                    .border(0.8.dp, Color(0x33FFFFFF), CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = deckToastText.orEmpty(),
                    color = DeckText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Power Confirmation Overlay (smooth fade + spring scale)
        var lastPowerBtn by remember { mutableStateOf<DeckButtonInfo?>(null) }
        if (pendingPowerBtn != null) lastPowerBtn = pendingPowerBtn
        DeckModalOverlay(
            visible = pendingPowerBtn != null,
            title = "Confirm ${lastPowerBtn?.name.orEmpty()}",
            subtitle = "This will execute ${lastPowerBtn?.name.orEmpty()} on your connected PC immediately.",
            onDismiss = { pendingPowerBtn = null },
        ) {
            val btn = lastPowerBtn
            if (btn != null) {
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
                            onTriggerDeck(id, true, false)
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

        // Hold-on-Brightness Multi-Display Modal (dynamic N-monitor support)
        AnimatedVisibility(
            visible = showBrightPopup && hasMultiMonitors,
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
                    activeMonitors.forEachIndexed { idx, mon ->
                        val monPct = getMonBright(idx)
                        SolenneInlineSlider(
                            value = monPct / 100f,
                            onValueChange = { f ->
                                val p = (f * 100f).roundToInt().coerceIn(0, 100)
                                monitorBrightMap[idx] = p
                                onSetMonitorBrightness("m${idx + 1}", p, "sync")
                            },
                            label = mon.name.ifBlank { "Display ${idx + 1}" },
                            valueLabel = "$monPct%",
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
                    val allAvg = (activeMonitors.indices.map { getMonBright(it) }.average()).roundToInt().coerceIn(0, 100)
                    SolenneInlineSlider(
                        value = allAvg / 100f,
                        onValueChange = { f ->
                            val p = (f * 100f).roundToInt().coerceIn(0, 100)
                            activeMonitors.indices.forEach { idx -> monitorBrightMap[idx] = p }
                            onSetMonitorBrightness("all", p, "sync")
                        },
                        label = if (activeMonitors.size == 2) "Both Displays" else "All Displays",
                        valueLabel = "$allAvg%",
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

        // Display Switcher Popup (4-tile visual grid with spring modal + staggered tile entrance)
        DeckModalOverlay(
            visible = showDisplayPopup,
            title = "Displays",
            subtitle = "Choose projection mode",
            maxWidth = 540.dp,
            widthFraction = 0.90f,
            onDismiss = { showDisplayPopup = false },
        ) {
            val haptic = LocalHapticFeedback.current
            val modes = listOf(
                "internal" to "PC Only",
                "clone" to "Duplicate",
                "extend" to "Extend",
                "external" to "Second Only",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                modes.forEachIndexed { idx, (key, label) ->
                    val enterAlpha = remember { Animatable(0f) }
                    val enterOffsetY = remember { Animatable(14f) }
                    LaunchedEffect(showDisplayPopup) {
                        if (showDisplayPopup) {
                            enterAlpha.snapTo(0f)
                            enterOffsetY.snapTo(14f)
                            delay(idx * 28L)
                            launch { enterAlpha.animateTo(1f, tween(170, easing = FastOutSlowInEasing)) }
                            launch { enterOffsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)) }
                        }
                    }
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val tileScale by animateFloatAsState(
                            targetValue = if (pressed) 0.94f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessHigh),
                            label = "dispTileScale",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(104.dp)
                                .graphicsLayer {
                                    scaleX = tileScale
                                    scaleY = tileScale
                                    alpha = enterAlpha.value
                                    translationY = enterOffsetY.value
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (pressed) Color(0xFF222229) else DeckTileBg)
                                .border(1.dp, if (pressed) Color(0x55FFFFFF) else DeckTileBorder, RoundedCornerShape(14.dp))
                                .clickable(interactionSource = interaction, indication = null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSwitchDisplayMode(key)
                                    showDisplayPopup = false
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            DisplayModeGlyph(
                                mode = key,
                                modifier = Modifier.size(width = 62.dp, height = 42.dp),
                            )
                            Text(
                                text = label,
                                color = DeckText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                    }
                }
            }
        }

        // Open Windows Popup (4-column tile grid with spring modal + staggered tiles + real app icons)
        DeckModalOverlay(
            visible = showWindowsPopup,
            title = "Open Windows",
            subtitle = "Tap tile to focus · × to close",
            maxWidth = 660.dp,
            widthFraction = 0.92f,
            onDismiss = { showWindowsPopup = false },
        ) {
            val haptic = LocalHapticFeedback.current
                if (ui.openWindows.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("No open windows", color = DeckTextMuted, fontSize = 12.sp)
                    }
                } else {
                    val cols = 4
                    val rows = ui.openWindows.chunked(cols)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 236.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rows.forEachIndexed { rIdx, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEachIndexed { cIdx, win ->
                                    val flatIdx = (rIdx * cols + cIdx).coerceAtMost(8)
                                    val tileAlpha = remember(win.hwnd) { Animatable(0f) }
                                    val tileSlideY = remember(win.hwnd) { Animatable(12f) }
                                    LaunchedEffect(showWindowsPopup, win.hwnd) {
                                        if (showWindowsPopup) {
                                            tileAlpha.snapTo(0f)
                                            tileSlideY.snapTo(12f)
                                            delay(flatIdx * 20L)
                                            launch { tileAlpha.animateTo(1f, tween(150, easing = FastOutSlowInEasing)) }
                                            launch { tileSlideY.animateTo(0f, spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium)) }
                                        }
                                    }
                                    val interaction = remember { MutableInteractionSource() }
                                    val pressed by interaction.collectIsPressedAsState()
                                    val tileScale by animateFloatAsState(
                                        targetValue = if (pressed) 0.94f else 1f,
                                        animationSpec = spring(stiffness = Spring.StiffnessHigh),
                                        label = "winTileScale",
                                    )
                                    val iconBitmap = rememberAppIconBitmap(win.icon)
                                    val procLabel = remember(win.process, win.title) {
                                        val raw = win.process.trim()
                                        when {
                                            raw.isBlank() -> win.title.ifBlank { "Window" }
                                            raw.all { it.isLowerCase() || !it.isLetter() } ->
                                                raw.replaceFirstChar { it.uppercase() }
                                            else -> raw
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(94.dp)
                                            .graphicsLayer {
                                                scaleX = tileScale
                                                scaleY = tileScale
                                                alpha = tileAlpha.value
                                                translationY = tileSlideY.value
                                            }
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(if (pressed) Color(0xFF222229) else DeckTileBg)
                                            .border(
                                                1.dp,
                                                if (pressed) Color(0x55FFFFFF) else DeckTileBorder,
                                                RoundedCornerShape(13.dp),
                                            )
                                            .clickable(interactionSource = interaction, indication = null) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onFocusWindow(win.hwnd)
                                                showWindowsPopup = false
                                            },
                                    ) {
                                        // Compact close pill in top-right corner
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(5.dp)
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(Color(0x1FFFFFFF))
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onCloseWindow(win.hwnd)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "×",
                                                color = Color(0xBBFFFFFF),
                                                fontSize = 12.sp,
                                                lineHeight = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 8.dp, vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            if (iconBitmap != null) {
                                                Image(
                                                    bitmap = iconBitmap,
                                                    contentDescription = procLabel,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier.size(28.dp),
                                                )
                                            } else {
                                                Canvas(modifier = Modifier.size(24.dp)) {
                                                    drawUnifiedStrokeIcon("windows", DeckText)
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = procLabel,
                                                color = DeckText,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center,
                                            )
                                            if (win.title.isNotBlank() && !win.title.equals(procLabel, ignoreCase = true)) {
                                                Text(
                                                    text = win.title,
                                                    color = DeckTextMuted,
                                                    fontSize = 9.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                }
                                repeat(cols - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                    }
                }
            }
        }

        // Clipboard Sync Popup (spring modal + tactile press tiles)
        DeckModalOverlay(
            visible = showClipboardPopup,
            title = "Clipboard History",
            subtitle = "Tap an entry to send to PC",
            maxWidth = 440.dp,
            widthFraction = 0.88f,
            onDismiss = { showClipboardPopup = false },
        ) {
            val haptic = LocalHapticFeedback.current
            if (ui.clipboardItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Clipboard history is empty", color = DeckTextMuted, fontSize = 12.sp)
                }
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ui.clipboardItems.forEach { item ->
                        val clipInteraction = remember { MutableInteractionSource() }
                        val clipPressed by clipInteraction.collectIsPressedAsState()
                        val clipScale by animateFloatAsState(
                            targetValue = if (clipPressed) 0.96f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessHigh),
                            label = "clipScale",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(scaleX = clipScale, scaleY = clipScale)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (clipPressed) Color(0xFF222229) else DeckTileBg)
                                .border(1.dp, if (clipPressed) Color(0x55FFFFFF) else DeckTileBorder, RoundedCornerShape(10.dp))
                                .clickable(interactionSource = clipInteraction, indication = null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
    isFocusedApp: Boolean = false,
    isRecordingActive: Boolean = false,
    subLabel: String? = null,
    statBigMetric: String? = null,
    isWide: Boolean,
    isCompactSquare: Boolean = false,
    colSpan: Int = 1,
    rowSpan: Int = 1,
    holdToConfirm: Boolean = false,
    feedbackLabel: String? = null,
    onLongPressNewWindow: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val tapPressed by interactionSource.collectIsPressedAsState()
    var holdPressed by remember { mutableStateOf(false) }
    val pressed = tapPressed || holdPressed

    var tapFlash by remember { mutableStateOf(false) }
    var statusFlashText by remember { mutableStateOf<String?>(null) }
    val holdProgress = remember { Animatable(0f) }
    val iconBounce = remember { Animatable(1f) }
    val curOnClick by rememberUpdatedState(onClick)
    val curOnLongPressNewWindow by rememberUpdatedState(onLongPressNewWindow)
    val curFeedbackLabel by rememberUpdatedState(feedbackLabel)

    fun triggerIconPop() {
        scope.launch {
            iconBounce.snapTo(1.16f)
            iconBounce.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }

    val scale by animateFloatAsState(
        targetValue = when {
            holdPressed -> 0.93f
            pressed || tapFlash -> 0.92f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "tileScale",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isActive && (pressed || tapFlash) -> Color(0xFFDCDCE2)
            isActive -> DeckActiveBg
            isRecordingActive -> Color(0xFF1F1214)
            tapFlash -> Color(0xFF2D2D38)
            pressed -> Color(0xFF24242E)
            else -> DeckTileBg
        },
        animationSpec = tween(durationMillis = 140),
        label = "tileBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isActive -> DeckActiveBg
            isRecordingActive -> Color(0xB8FF3B30)
            holdPressed && holdToConfirm -> Color(0xCCFF6B6B)
            holdPressed -> Color(0xCCFFFFFF)
            pressed || tapFlash -> Color(0xD9FFFFFF)
            isFocusedApp -> Color(0x88FFFFFF)
            isSubtleActive -> Color(0x44FFFFFF)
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

    val appBitmap = rememberAppIconBitmap(btn.iconDataUrl)

    // Scaled icon hierarchy: crisp & readable across 1x1, 1x2/2x1, and 2x2+ tiles
    val iconSize = when {
        colSpan >= 2 && rowSpan >= 2 -> 38.dp
        colSpan > 1 || rowSpan > 1 -> 30.dp
        else -> 25.dp
    }
    val labelSize = when {
        colSpan >= 2 && rowSpan >= 2 -> 13.sp
        isCompactSquare -> 10.5.sp
        else -> 12.sp
    }

    val gestureMod = if (holdToConfirm) {
        Modifier.pointerInput(btn.id) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                holdPressed = true
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                var completed = false
                val holdJob = scope.launch {
                    holdProgress.snapTo(0f)
                    holdProgress.animateTo(1f, animationSpec = tween(durationMillis = 680))
                    completed = true
                    holdPressed = false
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    tapFlash = true
                    statusFlashText = curFeedbackLabel ?: "Done"
                    curOnClick()
                    delay(140)
                    tapFlash = false
                    holdProgress.snapTo(0f)
                    delay(800)
                    statusFlashText = null
                }
                while (true) {
                    val ev = awaitPointerEvent()
                    val stillDown = ev.changes.any { it.pressed }
                    if (!stillDown) break
                }
                holdPressed = false
                if (!completed) {
                    holdJob.cancel()
                    scope.launch {
                        holdProgress.animateTo(0f, animationSpec = tween(140))
                        statusFlashText = "Hold to confirm"
                        delay(950)
                        if (statusFlashText == "Hold to confirm") statusFlashText = null
                    }
                }
            }
        }
    } else if (onLongPressNewWindow != null) {
        Modifier.pointerInput(btn.id) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                holdPressed = true
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                var firedNewWin = false
                val holdJob = scope.launch {
                    delay(110) // brief grace so quick taps never show the hold bar
                    holdProgress.snapTo(0f)
                    holdProgress.animateTo(1f, animationSpec = tween(durationMillis = 390))
                    firedNewWin = true
                    holdPressed = false
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    triggerIconPop()
                    tapFlash = true
                    statusFlashText = "New window"
                    curOnLongPressNewWindow?.invoke()
                    delay(145)
                    tapFlash = false
                    holdProgress.snapTo(0f)
                    delay(820)
                    if (statusFlashText == "New window") statusFlashText = null
                }
                var canceled = false
                while (true) {
                    val ev = awaitPointerEvent()
                    val stillDown = ev.changes.any { it.pressed }
                    if (!stillDown) break
                    if (ev.changes.any { it.isConsumed }) {
                        canceled = true
                        break
                    }
                }
                holdPressed = false
                if (!firedNewWin) {
                    holdJob.cancel()
                    scope.launch { holdProgress.snapTo(0f) }
                    if (!canceled) {
                        triggerIconPop()
                        scope.launch {
                            tapFlash = true
                            val lbl = curFeedbackLabel
                            if (lbl != null) statusFlashText = lbl
                            delay(145)
                            tapFlash = false
                            if (lbl != null) {
                                delay(780)
                                if (statusFlashText == lbl) statusFlashText = null
                            }
                        }
                        curOnClick()
                    }
                }
            }
        }
    } else {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                triggerIconPop()
                scope.launch {
                    tapFlash = true
                    val lbl = curFeedbackLabel
                    if (lbl != null) statusFlashText = lbl
                    delay(145)
                    tapFlash = false
                    if (lbl != null) {
                        delay(780)
                        if (statusFlashText == lbl) statusFlashText = null
                    }
                }
                curOnClick()
            },
        )
    }

    val flash = statusFlashText
    val displayText = when {
        holdPressed && holdToConfirm -> "Hold…"
        flash != null -> flash
        else -> btn.name
    }
    val displayTextColor = when {
        statusFlashText == "Hold to confirm" -> Color(0xFFFF8A80)
        statusFlashText != null && !isActive -> Color(0xFFFFFFFF)
        else -> inkColor
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(if (pressed || tapFlash) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .then(gestureMod),
        contentAlignment = if (isWide) Alignment.CenterStart else Alignment.Center,
    ) {
        // Hold progress fill sweep (red for destructive Hold-to-Confirm, crisp white for Hold -> New Window)
        if ((holdToConfirm || onLongPressNewWindow != null) && holdProgress.value > 0.005f) {
            val prog = holdProgress.value.coerceIn(0f, 1f)
            val fillCol = if (holdToConfirm) Color(0x42FF5252) else Color(0x22FFFFFF)
            val barCol = if (holdToConfirm) Color(0xFFFF6B6B) else Color(0xDDFFFFFF)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(prog)
                    .align(Alignment.BottomCenter)
                    .background(fillCol),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(prog)
                    .height(2.5.dp)
                    .align(Alignment.BottomStart)
                    .background(barCol),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isCompactSquare) 5.dp else 10.dp, vertical = if (isCompactSquare) 6.dp else 8.dp),
            contentAlignment = if (isWide) Alignment.CenterStart else Alignment.Center,
        ) {
            // Blinking red recording light when active, else subtle active/running dot
            if (isRecordingActive) {
                val recPulse = rememberInfiniteTransition(label = "recBlink")
                val recAlpha by recPulse.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.16f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 620, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "recAlpha",
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .graphicsLayer(alpha = recAlpha)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3B30)),
                )
            } else if (isActive || isSubtleActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isActive -> DeckActiveInk
                                isFocusedApp -> Color(0xE6FFFFFF)
                                else -> Color(0x78FFFFFF)
                            },
                        ),
                )
            }

            val subColor = when {
                isRecordingActive -> Color(0xCCFF6B6B)
                isActive -> DeckActiveInk.copy(alpha = 0.65f)
                else -> Color(0x66F5F5F7)
            }
            if (isWide) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (statBigMetric != null) {
                        Text(
                            text = statBigMetric,
                            color = inkColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    } else {
                        Box(Modifier.graphicsLayer(scaleX = iconBounce.value, scaleY = iconBounce.value)) {
                            TileVisualIcon(iconOverride, appBitmap, iconSize, inkColor)
                        }
                    }
                    Column(verticalArrangement = Arrangement.Center) {
                        Text(
                            text = displayText,
                            color = displayTextColor,
                            fontSize = labelSize,
                            fontWeight = if (isActive || statusFlashText != null) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subLabel != null && statusFlashText == null) {
                            Text(
                                text = subLabel,
                                color = subColor,
                                fontSize = 9.5.sp,
                                fontWeight = if (isRecordingActive) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (statBigMetric != null) {
                        Text(
                            text = statBigMetric,
                            color = inkColor,
                            fontSize = if (colSpan >= 2 && rowSpan >= 2) 26.sp else 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    } else {
                        Box(Modifier.graphicsLayer(scaleX = iconBounce.value, scaleY = iconBounce.value)) {
                            TileVisualIcon(iconOverride, appBitmap, iconSize, inkColor)
                        }
                    }
                    Spacer(Modifier.height(if (isCompactSquare) 4.dp else 6.dp))
                    Text(
                        text = displayText,
                        color = displayTextColor,
                        fontSize = labelSize,
                        fontWeight = if (isActive || statusFlashText != null) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (subLabel != null && statusFlashText == null) {
                        Text(
                            text = subLabel,
                            color = subColor,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            fontWeight = if (isRecordingActive) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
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
        "trash" -> {
            // Clean minimal trash can: lid + handle + tapered body + 2 inner lines
            drawLine(color, p(4f, 6.5f), p(20f, 6.5f), stroke.width, StrokeCap.Round)
            val handle = Path().apply {
                moveTo(9f * s, 6.5f * s)
                lineTo(9f * s, 4.2f * s)
                lineTo(15f * s, 4.2f * s)
                lineTo(15f * s, 6.5f * s)
            }
            drawPath(handle, color, style = stroke)
            val bin = Path().apply {
                moveTo(6f * s, 6.5f * s)
                lineTo(7.2f * s, 19.8f * s)
                lineTo(16.8f * s, 19.8f * s)
                lineTo(18f * s, 6.5f * s)
            }
            drawPath(bin, color, style = stroke)
            drawLine(color, p(10.2f, 10.5f), p(10.5f, 16.2f), stroke.width * 0.85f, StrokeCap.Round)
            drawLine(color, p(13.8f, 10.5f), p(13.5f, 16.2f), stroke.width * 0.85f, StrokeCap.Round)
        }
        "video" -> {
            drawRoundRect(color, p(2.5f, 6.5f), Size(13f * s, 11f * s), CornerRadius(2.2f * s), style = stroke)
            val lens = Path().apply {
                moveTo(15.5f * s, 10f * s)
                lineTo(21.5f * s, 7f * s)
                lineTo(21.5f * s, 17f * s)
                lineTo(15.5f * s, 14f * s)
                close()
            }
            drawPath(lens, color, style = stroke)
        }
        else -> {
            // Crisp monochrome geometric glyph for remaining icon keys
            drawRoundRect(color, p(4f, 4f), Size(16f * s, 16f * s), CornerRadius(4f * s), style = stroke)
            drawCircle(color, radius = 2.5f * s, center = p(12f, 12f), style = stroke)
        }
    }
}

@Composable
private fun DisplayModeGlyph(
    mode: String,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val ink = Color(0xFFF5F5F7)
        val dim = Color(0x52F5F5F7)
        val subtleFill = Color(0x18F5F5F7)
        val stroke = 1.65.dp.toPx()
        val thin = 1.25.dp.toPx()
        val r = CornerRadius(3.dp.toPx(), 3.dp.toPx())

        when (mode) {
            // Sleek centered laptop silhouette
            "internal" -> {
                val sw = w * 0.62f
                val sh = sw * 0.62f
                val sx = (w - sw) * 0.5f
                val sy = (h - sh) * 0.36f
                drawRoundRect(subtleFill, Offset(sx, sy), Size(sw, sh), r)
                drawRoundRect(ink, Offset(sx, sy), Size(sw, sh), r, style = Stroke(stroke))
                // Slim laptop deck base
                val baseY = sy + sh + 3.2.dp.toPx()
                drawLine(
                    ink,
                    Offset(sx - w * 0.08f, baseY),
                    Offset(sx + sw + w * 0.08f, baseY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
            // Layered overlapping screens (universal mirror / duplicate icon)
            "clone" -> {
                val sw = w * 0.52f
                val sh = sw * 0.66f
                val dx = w * 0.14f
                val dy = h * 0.14f
                val bx = (w - sw - dx) * 0.5f + dx
                val by = (h - sh - dy) * 0.5f
                // Back mirrored screen
                drawRoundRect(dim, Offset(bx, by), Size(sw, sh), r, style = Stroke(thin))
                // Front primary screen (opaque card fill behind stroke for clean overlap)
                val fx = bx - dx
                val fy = by + dy
                drawRoundRect(Color(0xFF141418), Offset(fx, fy), Size(sw, sh), r)
                drawRoundRect(subtleFill, Offset(fx, fy), Size(sw, sh), r)
                drawRoundRect(ink, Offset(fx, fy), Size(sw, sh), r, style = Stroke(stroke))
            }
            // Two crisp side-by-side 16:10 widescreen panels (clean extended workspace)
            "extend" -> {
                val gap = 4.dp.toPx()
                val sw = (w - gap) * 0.46f
                val sh = sw * 0.66f
                val totalW = sw * 2f + gap
                val sx = (w - totalW) * 0.5f
                val sy = (h - sh) * 0.46f
                drawRoundRect(subtleFill, Offset(sx, sy), Size(sw, sh), r)
                drawRoundRect(ink, Offset(sx, sy), Size(sw, sh), r, style = Stroke(stroke))
                val rx = sx + sw + gap
                drawRoundRect(subtleFill, Offset(rx, sy), Size(sw, sh), r)
                drawRoundRect(ink, Offset(rx, sy), Size(sw, sh), r, style = Stroke(stroke))
                // Minimal subtle dots beneath each screen to anchor horizontally
                val dotY = sy + sh + 4.dp.toPx()
                drawLine(dim, Offset(sx + sw * 0.34f, dotY), Offset(sx + sw * 0.66f, dotY), strokeWidth = thin, cap = StrokeCap.Round)
                drawLine(dim, Offset(rx + sw * 0.34f, dotY), Offset(rx + sw * 0.66f, dotY), strokeWidth = thin, cap = StrokeCap.Round)
            }
            // Sleek centered external monitor silhouette
            else -> {
                val sw = w * 0.66f
                val sh = sw * 0.60f
                val sx = (w - sw) * 0.5f
                val sy = (h - sh) * 0.30f
                drawRoundRect(subtleFill, Offset(sx, sy), Size(sw, sh), r)
                drawRoundRect(ink, Offset(sx, sy), Size(sw, sh), r, style = Stroke(stroke))
                val cx = w * 0.5f
                val footY = sy + sh + 5.dp.toPx()
                drawLine(ink, Offset(cx, sy + sh), Offset(cx, footY), strokeWidth = thin, cap = StrokeCap.Round)
                drawLine(ink, Offset(cx - sw * 0.22f, footY), Offset(cx + sw * 0.22f, footY), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun DeckModalOverlay(
    visible: Boolean = true,
    title: String,
    subtitle: String,
    maxWidth: Dp = 360.dp,
    widthFraction: Float = 0.85f,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + scaleIn(
            initialScale = 0.90f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        ),
        exit = fadeOut(tween(130)) + scaleOut(
            targetScale = 0.94f,
            animationSpec = tween(130),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB8000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = maxWidth)
                    .fillMaxWidth(widthFraction)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF141418))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = false,
                    ) {}
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(title, color = DeckText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = DeckTextMuted, fontSize = 12.sp)
                content()
            }
        }
    }
}
