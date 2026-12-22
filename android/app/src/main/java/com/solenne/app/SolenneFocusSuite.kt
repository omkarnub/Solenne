package com.solenne.app

import android.os.SystemClock
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

// =========================================================================
// PURE MONOCHROME FOCUS SUITE TOKENS (MATCHING DECK & PC STATS)
// =========================================================================
private val FocusBg = Color(0xFF000000)
private val FocusCard = Color(0xFF101013)
private val FocusBorderTop = Color(0x2CFFFFFF)
private val FocusBorderBottom = Color(0x10FFFFFF)
private val FocusTrack = Color(0xFF1C1C20)
private val FocusActiveBg = Color(0xFFF5F5F7)
private val FocusActiveInk = Color(0xFF050506)
private val FocusInk = Color(0xFFF5F5F7)
private val FocusInkSec = Color(0xA6F5F5F7)
private val FocusInkMuted = Color(0x55F5F5F7)

private data class FocusPreset(val label: String, val focusMin: Int, val breakMin: Int)
private data class StopwatchLap(val index: Int, val splitMs: Long, val totalMs: Long)

private val FOCUS_PRESETS = listOf(
    FocusPreset("25 / 5", 25, 5),
    FocusPreset("50 / 10", 50, 10),
    FocusPreset("45 / 15", 45, 15),
    FocusPreset("15 / 3", 15, 3),
)

private val TIMER_QUICK_MINS = listOf(1, 3, 5, 10, 15, 30)

/**
 * Full-screen, zero-scroll, landscape-only pure monochrome 3-in-1 Focus Suite.
 * Swipe UP / DOWN to switch seamlessly between:
 *   0: Focus (Pomodoro + PC Study Profile / Pause Music integration)
 *   1: Timer (Quick countdown + custom adjusters)
 *   2: Stopwatch (Centisecond chronometer + live laps)
 */
@Composable
fun SolenneFocusSuiteScreen(
    onSelectStudyProfile: () -> Unit,
    onPauseMusic: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })

    // ===== PAGE 0: FOCUS (POMODORO) STATE (HOISTED SO IT KEEPS RUNNING ACROSS SWIPES) =====
    var focusPresetIdx by remember { mutableIntStateOf(0) }
    val curPreset = FOCUS_PRESETS[focusPresetIdx]
    var focusInBreak by remember { mutableStateOf(false) }
    var focusTotalMs by remember { mutableLongStateOf(curPreset.focusMin * 60_000L) }
    var focusRemainingMs by remember { mutableLongStateOf(curPreset.focusMin * 60_000L) }
    var focusRunning by remember { mutableStateOf(false) }
    var focusLastTick by remember { mutableLongStateOf(0L) }
    var focusSessionsDone by remember { mutableIntStateOf(0) }
    var autoStudyProfile by remember { mutableStateOf(true) }
    var autoPauseMusic by remember { mutableStateOf(false) }

    LaunchedEffect(focusRunning) {
        if (focusRunning) {
            focusLastTick = SystemClock.elapsedRealtime()
            while (focusRunning) {
                delay(100L)
                val now = SystemClock.elapsedRealtime()
                val dt = (now - focusLastTick).coerceAtLeast(0L)
                focusLastTick = now
                focusRemainingMs = (focusRemainingMs - dt).coerceAtLeast(0L)
                if (focusRemainingMs == 0L) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (!focusInBreak) {
                        focusSessionsDone = (focusSessionsDone + 1).coerceAtMost(8)
                        focusInBreak = true
                        focusTotalMs = curPreset.breakMin * 60_000L
                        focusRemainingMs = focusTotalMs
                    } else {
                        focusInBreak = false
                        focusTotalMs = curPreset.focusMin * 60_000L
                        focusRemainingMs = focusTotalMs
                    }
                    focusRunning = false
                }
            }
        }
    }

    // ===== PAGE 1: QUICK TIMER STATE =====
    var timerTotalMs by remember { mutableLongStateOf(5 * 60_000L) }
    var timerRemainingMs by remember { mutableLongStateOf(5 * 60_000L) }
    var timerRunning by remember { mutableStateOf(false) }
    var timerLastTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(timerRunning) {
        if (timerRunning) {
            timerLastTick = SystemClock.elapsedRealtime()
            while (timerRunning) {
                delay(80L)
                val now = SystemClock.elapsedRealtime()
                val dt = (now - timerLastTick).coerceAtLeast(0L)
                timerLastTick = now
                timerRemainingMs = (timerRemainingMs - dt).coerceAtLeast(0L)
                if (timerRemainingMs == 0L) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    timerRunning = false
                }
            }
        }
    }

    // ===== PAGE 2: STOPWATCH STATE =====
    var swRunning by remember { mutableStateOf(false) }
    var swElapsedMs by remember { mutableLongStateOf(0L) }
    var swStartMark by remember { mutableLongStateOf(0L) }
    var swBaseMs by remember { mutableLongStateOf(0L) }
    val swLaps = remember { mutableStateListOf<StopwatchLap>() }

    LaunchedEffect(swRunning) {
        if (swRunning) {
            swStartMark = SystemClock.elapsedRealtime()
            while (swRunning) {
                delay(30L)
                swElapsedMs = swBaseMs + (SystemClock.elapsedRealtime() - swStartMark)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(FocusBg),
    ) {
        val compact = maxHeight < 390.dp
        val padH = if (compact) 14.dp else 20.dp
        val padV = if (compact) 10.dp else 14.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .padding(start = padH, end = padH + 14.dp, top = padV, bottom = padV),
        ) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                when (page) {
                    0 -> FocusPomodoroSlide(
                        compact = compact,
                        presetIdx = focusPresetIdx,
                        inBreak = focusInBreak,
                        totalMs = focusTotalMs,
                        remainingMs = focusRemainingMs,
                        running = focusRunning,
                        sessionsDone = focusSessionsDone,
                        autoStudyProfile = autoStudyProfile,
                        autoPauseMusic = autoPauseMusic,
                        onSelectPreset = { idx ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            focusPresetIdx = idx
                            focusRunning = false
                            focusInBreak = false
                            focusTotalMs = FOCUS_PRESETS[idx].focusMin * 60_000L
                            focusRemainingMs = focusTotalMs
                        },
                        onToggleRun = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val next = !focusRunning
                            if (next && !focusInBreak) {
                                if (autoStudyProfile) onSelectStudyProfile()
                                if (autoPauseMusic) onPauseMusic()
                            }
                            if (next && focusRemainingMs == 0L) focusRemainingMs = focusTotalMs
                            focusRunning = next
                        },
                        onReset = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            focusRunning = false
                            focusTotalMs = (if (focusInBreak) curPreset.breakMin else curPreset.focusMin) * 60_000L
                            focusRemainingMs = focusTotalMs
                        },
                        onSkipPhase = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            focusRunning = false
                            focusInBreak = !focusInBreak
                            focusTotalMs = (if (focusInBreak) curPreset.breakMin else curPreset.focusMin) * 60_000L
                            focusRemainingMs = focusTotalMs
                        },
                        onToggleAutoStudy = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            autoStudyProfile = !autoStudyProfile
                        },
                        onToggleAutoPause = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            autoPauseMusic = !autoPauseMusic
                        },
                    )

                    1 -> QuickTimerSlide(
                        compact = compact,
                        totalMs = timerTotalMs,
                        remainingMs = timerRemainingMs,
                        running = timerRunning,
                        onPickMinutes = { mins ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            timerRunning = false
                            timerTotalMs = mins * 60_000L
                            timerRemainingMs = timerTotalMs
                        },
                        onNudgeSeconds = { deltaSec ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val next = (timerRemainingMs + deltaSec * 1000L).coerceIn(10_000L, 180 * 60_000L)
                            timerRemainingMs = next
                            if (!timerRunning || next > timerTotalMs) timerTotalMs = next
                        },
                        onToggleRun = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (!timerRunning && timerRemainingMs == 0L) timerRemainingMs = timerTotalMs
                            timerRunning = !timerRunning
                        },
                        onReset = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            timerRunning = false
                            timerRemainingMs = timerTotalMs
                        },
                    )

                    else -> StopwatchSlide(
                        compact = compact,
                        elapsedMs = swElapsedMs,
                        running = swRunning,
                        laps = swLaps,
                        onToggleRun = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (swRunning) {
                                swBaseMs = swElapsedMs
                                swRunning = false
                            } else {
                                swRunning = true
                            }
                        },
                        onLap = {
                            if (swElapsedMs > 0L) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val prevTotal = swLaps.firstOrNull()?.totalMs ?: 0L
                                val split = (swElapsedMs - prevTotal).coerceAtLeast(0L)
                                swLaps.add(0, StopwatchLap(swLaps.size + 1, split, swElapsedMs))
                            }
                        },
                        onReset = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            swRunning = false
                            swBaseMs = 0L
                            swElapsedMs = 0L
                            swLaps.clear()
                        },
                    )
                }
            }
        }

        // ===== RIGHT-EDGE VERTICAL SWIPE INDICATOR (FOCUS · TIMER · STOPWATCH) =====
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .displayCutoutPadding()
                .padding(end = 7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            for (idx in 0..2) {
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(if (active) 22.dp else 7.dp)
                        .clip(CircleShape)
                        .background(if (active) FocusInk else FocusInkMuted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        },
                )
            }
        }
    }
}

// =========================================================================
// SLIDE 0: FOCUS (POMODORO)
// =========================================================================
@Composable
private fun FocusPomodoroSlide(
    compact: Boolean,
    presetIdx: Int,
    inBreak: Boolean,
    totalMs: Long,
    remainingMs: Long,
    running: Boolean,
    sessionsDone: Int,
    autoStudyProfile: Boolean,
    autoPauseMusic: Boolean,
    onSelectPreset: (Int) -> Unit,
    onToggleRun: () -> Unit,
    onReset: () -> Unit,
    onSkipPhase: () -> Unit,
    onToggleAutoStudy: () -> Unit,
    onToggleAutoPause: () -> Unit,
) {
    val progress = if (totalMs > 0L) (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f
    val animProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "focusRing",
    )

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Precision Monochrome Dial
        FocusGlassPanel(
            modifier = Modifier
                .weight(1.12f)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                PrecisionMonoDial(
                    progress = animProgress,
                    modifier = Modifier
                        .fillMaxHeight(0.92f)
                        .aspectRatio(1f),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (inBreak) "BREAK" else "FOCUS",
                        color = FocusInkMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.2.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatMinSec(remainingMs),
                        color = FocusInk,
                        fontSize = if (compact) 42.sp else 52.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1).sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Spacer(Modifier.height(6.dp))
                    // Session progress dots (4-session cycle)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in 0 until 4) {
                            val filled = i < (sessionsDone % 4) || (sessionsDone > 0 && sessionsDone % 4 == 0)
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (filled) FocusInk else FocusInkMuted),
                            )
                        }
                    }
                }
            }
        }

        // Right: Presets + Controls + PC Automation
        FocusGlassPanel(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Header + Phase switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Focus",
                        color = FocusInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "SWIPE ↓ TIMER",
                        color = FocusInkMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                }

                // 2x2 Presets
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    FOCUS_PRESETS.chunked(2).forEachIndexed { rIdx, rowList ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            rowList.forEachIndexed { cIdx, preset ->
                                val idx = rIdx * 2 + cIdx
                                val selected = idx == presetIdx
                                FocusSelectChip(
                                    label = preset.label,
                                    selected = selected,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelectPreset(idx) },
                                )
                            }
                        }
                    }
                }

                // PC Integration toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    FocusSelectChip(
                        label = "Study Deck",
                        selected = autoStudyProfile,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleAutoStudy,
                    )
                    FocusSelectChip(
                        label = "Pause Music",
                        selected = autoPauseMusic,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleAutoPause,
                    )
                }

                // Primary Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FocusPrimaryButton(
                        label = if (running) "Pause" else "Start",
                        inverted = true,
                        modifier = Modifier.weight(1.4f),
                        onClick = onToggleRun,
                    )
                    FocusPrimaryButton(
                        label = "Reset",
                        inverted = false,
                        modifier = Modifier.weight(0.85f),
                        onClick = onReset,
                    )
                    FocusPrimaryButton(
                        label = "Skip",
                        inverted = false,
                        modifier = Modifier.weight(0.75f),
                        onClick = onSkipPhase,
                    )
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 1: QUICK TIMER
// =========================================================================
@Composable
private fun QuickTimerSlide(
    compact: Boolean,
    totalMs: Long,
    remainingMs: Long,
    running: Boolean,
    onPickMinutes: (Int) -> Unit,
    onNudgeSeconds: (Int) -> Unit,
    onToggleRun: () -> Unit,
    onReset: () -> Unit,
) {
    val progress = if (totalMs > 0L) (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f
    val animProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "timerRing",
    )

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Dial + Quick Nudgers
        FocusGlassPanel(
            modifier = Modifier
                .weight(1.12f)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                PrecisionMonoDial(
                    progress = animProgress,
                    modifier = Modifier
                        .fillMaxHeight(0.92f)
                        .aspectRatio(1f),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "TIMER",
                        color = FocusInkMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.2.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatMinSec(remainingMs),
                        color = FocusInk,
                        fontSize = if (compact) 42.sp else 52.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1).sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniNudgeChip("-1m") { onNudgeSeconds(-60) }
                        MiniNudgeChip("+1m") { onNudgeSeconds(60) }
                        MiniNudgeChip("+30s") { onNudgeSeconds(30) }
                    }
                }
            }
        }

        // Right: Quick Presets + Controls
        FocusGlassPanel(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Timer",
                        color = FocusInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "SWIPE ↓ STOPWATCH",
                        color = FocusInkMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                }

                // 2x3 Quick Minute Chips
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    TIMER_QUICK_MINS.chunked(3).forEach { rowMins ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            rowMins.forEach { m ->
                                val isSel = !running && totalMs == m * 60_000L && remainingMs == totalMs
                                FocusSelectChip(
                                    label = "${m}m",
                                    selected = isSel,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onPickMinutes(m) },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FocusPrimaryButton(
                        label = if (running) "Pause" else "Start",
                        inverted = true,
                        modifier = Modifier.weight(1.4f),
                        onClick = onToggleRun,
                    )
                    FocusPrimaryButton(
                        label = "Reset",
                        inverted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onReset,
                    )
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 2: PRECISION STOPWATCH + LAPS
// =========================================================================
@Composable
private fun StopwatchSlide(
    compact: Boolean,
    elapsedMs: Long,
    running: Boolean,
    laps: List<StopwatchLap>,
    onToggleRun: () -> Unit,
    onLap: () -> Unit,
    onReset: () -> Unit,
) {
    val totalSec = elapsedMs / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val centis = (elapsedMs % 1000L) / 10L
    val mainStr = String.format(Locale.US, "%02d:%02d", mins, secs)
    val fracStr = String.format(Locale.US, ".%02d", centis)

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Giant Chronometer + Controls
        FocusGlassPanel(
            modifier = Modifier
                .weight(1.12f)
                .fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Stopwatch",
                        color = FocusInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "SWIPE ↑ TIMER",
                        color = FocusInkMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                }

                // Giant crisp tabular readout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = mainStr,
                        color = FocusInk,
                        fontSize = if (compact) 54.sp else 64.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.5).sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = fracStr,
                        color = FocusInkSec,
                        fontSize = if (compact) 26.sp else 32.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = if (compact) 6.dp else 8.dp),
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FocusPrimaryButton(
                        label = if (running) "Stop" else "Start",
                        inverted = true,
                        modifier = Modifier.weight(1.3f),
                        onClick = onToggleRun,
                    )
                    FocusPrimaryButton(
                        label = "Lap",
                        inverted = false,
                        modifier = Modifier.weight(0.85f),
                        onClick = onLap,
                    )
                    FocusPrimaryButton(
                        label = "Reset",
                        inverted = false,
                        modifier = Modifier.weight(0.85f),
                        onClick = onReset,
                    )
                }
            }
        }

        // Right: Monochrome Laps Panel
        FocusGlassPanel(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Laps",
                        color = FocusInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${laps.size}",
                        color = FocusInkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (laps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Tap Lap to record splits",
                            color = FocusInkMuted,
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(laps) { _, lap ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0x10FFFFFF))
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = String.format(Locale.US, "#%02d", lap.index),
                                    color = FocusInkMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                Text(
                                    text = "+${formatStopwatchMs(lap.splitMs)}",
                                    color = FocusInkSec,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                Text(
                                    text = formatStopwatchMs(lap.totalMs),
                                    color = FocusInk,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// SHARED MONOCHROME PRIMITIVES
// =========================================================================
@Composable
private fun FocusGlassPanel(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val borderBrush = remember {
        Brush.verticalGradient(listOf(FocusBorderTop, FocusBorderBottom))
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(FocusCard)
            .border(0.85.dp, borderBrush, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content,
    )
}

@Composable
private fun PrecisionMonoDial(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.padding(6.dp)) {
        val strokePx = 6.dp.toPx()
        val inset = strokePx / 2f + 6.dp.toPx()
        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        val topLeft = Offset(inset, inset)
        val center = Offset(size.width / 2f, size.height / 2f)
        val outerR = size.minDimension / 2f - 1.dp.toPx()

        // 36 subtle precision dial ticks around the outer perimeter
        for (i in 0 until 36) {
            val deg = i * 10.0 - 90.0
            val rad = Math.toRadians(deg)
            val isMajor = i % 9 == 0
            val tickLen = if (isMajor) 4.5.dp.toPx() else 2.2.dp.toPx()
            val p1 = Offset(
                center.x + (outerR - tickLen) * cos(rad).toFloat(),
                center.y + (outerR - tickLen) * sin(rad).toFloat(),
            )
            val p2 = Offset(
                center.x + outerR * cos(rad).toFloat(),
                center.y + outerR * sin(rad).toFloat(),
            )
            drawLine(
                color = if (isMajor) Color(0x40FFFFFF) else Color(0x1CFFFFFF),
                start = p1,
                end = p2,
                strokeWidth = if (isMajor) 1.4.dp.toPx() else 1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // Track ring
        drawArc(
            color = FocusTrack,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
        // Pure white progress sweep
        if (progress > 0.002f) {
            drawArc(
                color = FocusInk,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun FocusSelectChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) FocusActiveBg else FocusTrack)
            .border(
                0.7.dp,
                if (selected) FocusActiveBg else Color(0x1EFFFFFF),
                RoundedCornerShape(12.dp),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) FocusActiveInk else FocusInkSec,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

@Composable
private fun MiniNudgeChip(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0x16FFFFFF))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 9.dp, vertical = 3.5.dp),
    ) {
        Text(
            text = label,
            color = FocusInkSec,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun FocusPrimaryButton(
    label: String,
    inverted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "focusBtnPress",
    )
    Box(
        modifier = modifier
            .height(44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(if (inverted) FocusActiveBg else FocusTrack)
            .border(
                0.8.dp,
                if (inverted) FocusActiveBg else Color(0x26FFFFFF),
                RoundedCornerShape(14.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (inverted) FocusActiveInk else FocusInk,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

private fun formatMinSec(ms: Long): String {
    val totalSec = ((ms + 999L) / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun formatStopwatchMs(ms: Long): String {
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val centis = (ms % 1000L) / 10L
    return String.format(Locale.US, "%02d:%02d.%02d", mins, secs, centis)
}
