package com.solenne.app

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// =========================================================================
// PURE NEUTRAL OLED OBSIDIAN PALETTE (UNIFIED WITH PC STATS & HYBRID DECK)
// =========================================================================
private val FocusBg = Color(0xFF000000)
private val FocusCard = Color(0xFF0C0C0D)
private val FocusSurface = Color(0xFF141416)
private val FocusHairline = Color(0x14FFFFFF)
private val FocusTrack = Color(0xFF1D1D1F)
private val FocusActiveBg = Color(0xFFF5F5F7)
private val FocusActiveInk = Color(0xFF050506)
private val FocusInk = Color(0xFFF5F5F7)
private val FocusInkSec = Color(0xB3F5F5F7)
private val FocusInkMuted = Color(0x66F5F5F7)

private data class FocusPreset(val label: String, val focusMin: Int, val breakMin: Int)
private data class StopwatchLap(val index: Int, val splitMs: Long, val totalMs: Long)

private val FOCUS_PRESETS = listOf(
    FocusPreset("25 / 5", 25, 5),
    FocusPreset("50 / 10", 50, 10),
    FocusPreset("45 / 15", 45, 15),
    FocusPreset("15 / 3", 15, 3),
)

private val TIMER_QUICK_MINS = listOf(1, 3, 5, 10, 15, 30)
private val SUITE_MODES = listOf("Focus", "Timer", "Stopwatch")

/**
 * Hoisted runtime state so Pomodoro, Timer, and Stopwatch keep ticking accurately
 * across HorizontalPager swipes (Clock, Music, Deck, PC Stats) without ever resetting.
 */
private object SolenneFocusRuntimeState {
    var activePage by mutableIntStateOf(0)

    // Focus (Pomodoro)
    var focusPresetIdx by mutableIntStateOf(0)
    var focusInBreak by mutableStateOf(false)
    var focusTotalMs by mutableLongStateOf(25 * 60_000L)
    var focusRemainingMs by mutableLongStateOf(25 * 60_000L)
    var focusRunning by mutableStateOf(false)
    var focusEndElapsedMs by mutableLongStateOf(0L)
    var focusSessionsDone by mutableIntStateOf(0)
    var autoStudyProfile by mutableStateOf(true)
    var autoPauseMusic by mutableStateOf(false)

    // Quick Timer
    var timerTotalMs by mutableLongStateOf(5 * 60_000L)
    var timerRemainingMs by mutableLongStateOf(5 * 60_000L)
    var timerRunning by mutableStateOf(false)
    var timerEndElapsedMs by mutableLongStateOf(0L)

    // Stopwatch
    var swRunning by mutableStateOf(false)
    var swBaseMs by mutableLongStateOf(0L)
    var swStartElapsedMs by mutableLongStateOf(0L)
    var swElapsedMs by mutableLongStateOf(0L)
    val swLaps = mutableStateListOf<StopwatchLap>()

    fun syncFromClock(onPhaseDone: () -> Unit = {}) {
        val now = SystemClock.elapsedRealtime()
        if (focusRunning) {
            val rem = (focusEndElapsedMs - now).coerceAtLeast(0L)
            focusRemainingMs = rem
            if (rem == 0L) {
                val preset = FOCUS_PRESETS[focusPresetIdx]
                if (!focusInBreak) {
                    focusSessionsDone = (focusSessionsDone + 1).coerceAtMost(8)
                    focusInBreak = true
                    focusTotalMs = preset.breakMin * 60_000L
                    focusRemainingMs = focusTotalMs
                } else {
                    focusInBreak = false
                    focusTotalMs = preset.focusMin * 60_000L
                    focusRemainingMs = focusTotalMs
                }
                focusRunning = false
                onPhaseDone()
            }
        }
        if (timerRunning) {
            val rem = (timerEndElapsedMs - now).coerceAtLeast(0L)
            timerRemainingMs = rem
            if (rem == 0L) {
                timerRunning = false
                onPhaseDone()
            }
        }
        if (swRunning) {
            swElapsedMs = swBaseMs + (now - swStartElapsedMs).coerceAtLeast(0L)
        }
    }
}

/**
 * Full-screen, edge-to-edge pure neutral monochrome 3-in-1 Focus Suite.
 * Switch modes via top segmented tabs OR vertical swipe:
 *   0: Focus (Pomodoro + Study Deck / Pause Music automation)
 *   1: Timer (Quick countdown + custom adjusters)
 *   2: Stopwatch (Centisecond chronometer + live laps with best/slowest markers)
 */
@Composable
fun SolenneFocusSuiteScreen(
    onSelectStudyProfile: () -> Unit,
    onPauseMusic: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val state = SolenneFocusRuntimeState
    val pagerState = rememberPagerState(
        initialPage = state.activePage.coerceIn(0, 2),
        pageCount = { 3 },
    )

    LaunchedEffect(pagerState.currentPage) {
        state.activePage = pagerState.currentPage
    }

    // Immediate clock catch-up when returning from another screen
    LaunchedEffect(Unit) {
        state.syncFromClock {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Unified smooth ticker while any instrument is running
    LaunchedEffect(state.focusRunning, state.timerRunning, state.swRunning) {
        if (!state.focusRunning && !state.timerRunning && !state.swRunning) return@LaunchedEffect
        while (state.focusRunning || state.timerRunning || state.swRunning) {
            state.syncFromClock {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            delay(if (state.swRunning) 33L else 100L)
        }
    }

    // Subtle breathing pulse for active dial/status dots
    val pulseTrans = rememberInfiniteTransition(label = "focusPulse")
    val livePulse by pulseTrans.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "livePulse",
    )

    val switchMode: (Int) -> Unit = { idx ->
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch { pagerState.animateScrollToPage(idx) }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(FocusBg),
    ) {
        val compact = maxHeight < 375.dp
        val padH = if (compact) 10.dp else 14.dp
        val padTop = if (compact) 8.dp else 10.dp
        val padBottom = 24.dp // Clean clearance above bottom pager dots

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = padH, end = padH + 10.dp, top = padTop, bottom = padBottom),
        ) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val curPreset = FOCUS_PRESETS[state.focusPresetIdx]
                when (page) {
                    0 -> FocusPomodoroSlide(
                        compact = compact,
                        activeMode = 0,
                        livePulse = livePulse,
                        presetIdx = state.focusPresetIdx,
                        inBreak = state.focusInBreak,
                        totalMs = state.focusTotalMs,
                        remainingMs = state.focusRemainingMs,
                        running = state.focusRunning,
                        sessionsDone = state.focusSessionsDone,
                        autoStudyProfile = state.autoStudyProfile,
                        autoPauseMusic = state.autoPauseMusic,
                        onSwitchMode = switchMode,
                        onSelectPreset = { idx ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.focusPresetIdx = idx
                            state.focusRunning = false
                            state.focusInBreak = false
                            state.focusTotalMs = FOCUS_PRESETS[idx].focusMin * 60_000L
                            state.focusRemainingMs = state.focusTotalMs
                        },
                        onToggleRun = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val next = !state.focusRunning
                            if (next) {
                                if (!state.focusInBreak) {
                                    if (state.autoStudyProfile) onSelectStudyProfile()
                                    if (state.autoPauseMusic) onPauseMusic()
                                }
                                if (state.focusRemainingMs <= 0L) {
                                    state.focusRemainingMs = state.focusTotalMs
                                }
                                state.focusEndElapsedMs = SystemClock.elapsedRealtime() + state.focusRemainingMs
                            }
                            state.focusRunning = next
                        },
                        onReset = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.focusRunning = false
                            state.focusTotalMs = (if (state.focusInBreak) curPreset.breakMin else curPreset.focusMin) * 60_000L
                            state.focusRemainingMs = state.focusTotalMs
                        },
                        onSkipPhase = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.focusRunning = false
                            state.focusInBreak = !state.focusInBreak
                            state.focusTotalMs = (if (state.focusInBreak) curPreset.breakMin else curPreset.focusMin) * 60_000L
                            state.focusRemainingMs = state.focusTotalMs
                        },
                        onToggleAutoStudy = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.autoStudyProfile = !state.autoStudyProfile
                        },
                        onToggleAutoPause = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.autoPauseMusic = !state.autoPauseMusic
                        },
                    )

                    1 -> QuickTimerSlide(
                        compact = compact,
                        activeMode = 1,
                        livePulse = livePulse,
                        totalMs = state.timerTotalMs,
                        remainingMs = state.timerRemainingMs,
                        running = state.timerRunning,
                        onSwitchMode = switchMode,
                        onPickMinutes = { mins ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.timerRunning = false
                            state.timerTotalMs = mins * 60_000L
                            state.timerRemainingMs = state.timerTotalMs
                        },
                        onNudgeSeconds = { deltaSec ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val next = (state.timerRemainingMs + deltaSec * 1000L).coerceIn(10_000L, 180 * 60_000L)
                            state.timerRemainingMs = next
                            if (!state.timerRunning || next > state.timerTotalMs) state.timerTotalMs = next
                            if (state.timerRunning) {
                                state.timerEndElapsedMs = SystemClock.elapsedRealtime() + next
                            }
                        },
                        onToggleRun = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val next = !state.timerRunning
                            if (next) {
                                if (state.timerRemainingMs <= 0L) state.timerRemainingMs = state.timerTotalMs
                                state.timerEndElapsedMs = SystemClock.elapsedRealtime() + state.timerRemainingMs
                            }
                            state.timerRunning = next
                        },
                        onReset = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.timerRunning = false
                            state.timerRemainingMs = state.timerTotalMs
                        },
                    )

                    else -> StopwatchSlide(
                        compact = compact,
                        activeMode = 2,
                        livePulse = livePulse,
                        elapsedMs = state.swElapsedMs,
                        running = state.swRunning,
                        laps = state.swLaps,
                        onSwitchMode = switchMode,
                        onToggleRun = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (state.swRunning) {
                                state.syncFromClock()
                                state.swBaseMs = state.swElapsedMs
                                state.swRunning = false
                            } else {
                                state.swStartElapsedMs = SystemClock.elapsedRealtime()
                                state.swRunning = true
                            }
                        },
                        onLap = {
                            if (state.swElapsedMs > 0L) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val prevTotal = state.swLaps.firstOrNull()?.totalMs ?: 0L
                                val split = (state.swElapsedMs - prevTotal).coerceAtLeast(0L)
                                state.swLaps.add(0, StopwatchLap(state.swLaps.size + 1, split, state.swElapsedMs))
                            }
                        },
                        onReset = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.swRunning = false
                            state.swBaseMs = 0L
                            state.swElapsedMs = 0L
                            state.swLaps.clear()
                        },
                    )
                }
            }
        }

        // Right-edge animated vertical rail indicator
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 5.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            for (idx in 0..2) {
                val active = pagerState.currentPage == idx
                val pillHeight by animateDpAsState(
                    targetValue = if (active) 20.dp else 6.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "railH$idx",
                )
                val pillColor by animateColorAsState(
                    targetValue = if (active) FocusInk else FocusInkMuted.copy(alpha = 0.45f),
                    animationSpec = tween(220),
                    label = "railC$idx",
                )
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(pillHeight)
                        .clip(CircleShape)
                        .background(pillColor)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { switchMode(idx) },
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
    activeMode: Int,
    livePulse: Float,
    presetIdx: Int,
    inBreak: Boolean,
    totalMs: Long,
    remainingMs: Long,
    running: Boolean,
    sessionsDone: Int,
    autoStudyProfile: Boolean,
    autoPauseMusic: Boolean,
    onSwitchMode: (Int) -> Unit,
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
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "focusRing",
    )

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left (52%): Precision Monochrome Dial
        FocusTile(
            modifier = Modifier
                .weight(0.52f)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 10.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                PrecisionMonoDial(
                    progress = animProgress,
                    running = running,
                    livePulse = livePulse,
                    modifier = Modifier
                        .fillMaxHeight(0.94f)
                        .aspectRatio(1f),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (running) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(FocusInk.copy(alpha = livePulse)),
                            )
                        }
                        AnimatedContent(
                            targetState = if (inBreak) "BREAK" else "FOCUS",
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "phaseLabel",
                        ) { label ->
                            Text(
                                text = label,
                                color = if (running) FocusInkSec else FocusInkMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 2.0.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    Text(
                        text = formatMinSec(remainingMs),
                        color = FocusInk,
                        fontSize = if (compact) 44.sp else 54.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.2).sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )

                    Spacer(Modifier.height(8.dp))

                    // Animated 4-session cycle indicators
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val completedInCycle = if (sessionsDone > 0 && sessionsDone % 4 == 0) 4 else sessionsDone % 4
                        for (i in 0 until 4) {
                            val filled = i < completedInCycle
                            val isCurrent = i == completedInCycle && !inBreak && running
                            val dotW by animateDpAsState(
                                targetValue = if (isCurrent) 14.dp else 6.dp,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                                label = "sessDot$i",
                            )
                            val dotColor by animateColorAsState(
                                targetValue = when {
                                    filled -> FocusInk
                                    isCurrent -> FocusInkSec
                                    else -> FocusTrack
                                },
                                animationSpec = tween(220),
                                label = "sessColor$i",
                            )
                            Box(
                                modifier = Modifier
                                    .width(dotW)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                        }
                    }
                }
            }
        }

        // Right (48%): Mode Switcher + Presets + PC Automation + Controls
        FocusTile(
            modifier = Modifier
                .weight(0.48f)
                .fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                ModeSegmentedBar(
                    selectedIndex = activeMode,
                    onSelect = onSwitchMode,
                )

                // 2x2 Presets
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    FOCUS_PRESETS.chunked(2).forEachIndexed { rIdx, rowList ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            rowList.forEachIndexed { cIdx, preset ->
                                val idx = rIdx * 2 + cIdx
                                FocusSelectChip(
                                    label = preset.label,
                                    selected = idx == presetIdx,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelectPreset(idx) },
                                )
                            }
                        }
                    }
                }

                // PC Automation Toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    FocusSelectChip(
                        label = "Study Deck",
                        selected = autoStudyProfile,
                        subtleActive = true,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleAutoStudy,
                    )
                    FocusSelectChip(
                        label = "Pause Music",
                        selected = autoPauseMusic,
                        subtleActive = true,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleAutoPause,
                    )
                }

                // Primary Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FocusActionButton(
                        label = if (running) "Pause" else "Start",
                        primary = true,
                        modifier = Modifier.weight(1.4f),
                        onClick = onToggleRun,
                    )
                    FocusActionButton(
                        label = "Reset",
                        primary = false,
                        modifier = Modifier.weight(0.85f),
                        onClick = onReset,
                    )
                    FocusActionButton(
                        label = "Skip",
                        primary = false,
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
    activeMode: Int,
    livePulse: Float,
    totalMs: Long,
    remainingMs: Long,
    running: Boolean,
    onSwitchMode: (Int) -> Unit,
    onPickMinutes: (Int) -> Unit,
    onNudgeSeconds: (Int) -> Unit,
    onToggleRun: () -> Unit,
    onReset: () -> Unit,
) {
    val progress = if (totalMs > 0L) (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f
    val animProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "timerRing",
    )

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left (52%): Precision Dial + Quick Nudgers
        FocusTile(
            modifier = Modifier
                .weight(0.52f)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 10.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                PrecisionMonoDial(
                    progress = animProgress,
                    running = running,
                    livePulse = livePulse,
                    modifier = Modifier
                        .fillMaxHeight(0.94f)
                        .aspectRatio(1f),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (running) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(FocusInk.copy(alpha = livePulse)),
                            )
                        }
                        Text(
                            text = "TIMER",
                            color = if (running) FocusInkSec else FocusInkMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 2.0.sp,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatMinSec(remainingMs),
                        color = FocusInk,
                        fontSize = if (compact) 44.sp else 54.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.2).sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Spacer(Modifier.height(7.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniNudgeChip("-1m") { onNudgeSeconds(-60) }
                        MiniNudgeChip("+30s") { onNudgeSeconds(30) }
                        MiniNudgeChip("+1m") { onNudgeSeconds(60) }
                    }
                }
            }
        }

        // Right (48%): Mode Switcher + 2x3 Quick Minute Grid + Actions
        FocusTile(
            modifier = Modifier
                .weight(0.48f)
                .fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                ModeSegmentedBar(
                    selectedIndex = activeMode,
                    onSelect = onSwitchMode,
                )

                // 2x3 Quick Minute Presets
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    TIMER_QUICK_MINS.chunked(3).forEach { rowMins ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            rowMins.forEach { mins ->
                                val selected = totalMs == mins * 60_000L && !running && remainingMs == totalMs
                                FocusSelectChip(
                                    label = "${mins}m",
                                    selected = selected,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onPickMinutes(mins) },
                                )
                            }
                        }
                    }
                }

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    FocusActionButton(
                        label = if (running) "Pause" else "Start",
                        primary = true,
                        modifier = Modifier.weight(1.5f),
                        onClick = onToggleRun,
                    )
                    FocusActionButton(
                        label = "Reset",
                        primary = false,
                        modifier = Modifier.weight(1f),
                        onClick = onReset,
                    )
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 2: STOPWATCH
// =========================================================================
@Composable
private fun StopwatchSlide(
    compact: Boolean,
    activeMode: Int,
    livePulse: Float,
    elapsedMs: Long,
    running: Boolean,
    laps: List<StopwatchLap>,
    onSwitchMode: (Int) -> Unit,
    onToggleRun: () -> Unit,
    onLap: () -> Unit,
    onReset: () -> Unit,
) {
    val secSweep = ((elapsedMs % 60_000L).toFloat() / 60_000f).coerceIn(0f, 1f)
    val bestSplit = remember(laps.size) { if (laps.size >= 2) laps.minOfOrNull { it.splitMs } else null }
    val worstSplit = remember(laps.size) { if (laps.size >= 2) laps.maxOfOrNull { it.splitMs } else null }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left (52%): Chronometer Dial
        FocusTile(
            modifier = Modifier
                .weight(0.52f)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 10.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                PrecisionMonoDial(
                    progress = if (elapsedMs == 0L) 0f else secSweep,
                    running = running,
                    livePulse = livePulse,
                    modifier = Modifier
                        .fillMaxHeight(0.94f)
                        .aspectRatio(1f),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (running) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(FocusInk.copy(alpha = livePulse)),
                            )
                        }
                        Text(
                            text = "STOPWATCH",
                            color = if (running) FocusInkSec else FocusInkMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.9.sp,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    val mainStr = formatMinSec(elapsedMs)
                    val csStr = String.format(Locale.US, ".%02d", (elapsedMs % 1000L) / 10L)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = mainStr,
                            color = FocusInk,
                            fontSize = if (compact) 40.sp else 48.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                        Text(
                            text = csStr,
                            color = FocusInkMuted,
                            fontSize = if (compact) 20.sp else 24.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (laps.isEmpty()) "0 LAPS" else "${laps.size} ${if (laps.size == 1) "LAP" else "LAPS"}",
                        color = FocusInkMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }

        // Right (48%): Mode Switcher + Lap Tape + Actions
        FocusTile(
            modifier = Modifier
                .weight(0.48f)
                .fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ModeSegmentedBar(
                    selectedIndex = activeMode,
                    onSelect = onSwitchMode,
                )

                // Laps Container
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(FocusSurface)
                        .border(0.6.dp, FocusHairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    if (laps.isEmpty()) {
                        Text(
                            text = "Tap Lap to record splits",
                            color = FocusInkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(laps, key = { _, lap -> lap.index }) { _, lap ->
                                val isBest = bestSplit != null && lap.splitMs == bestSplit
                                val isWorst = worstSplit != null && lap.splitMs == worstSplit && bestSplit != worstSplit
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "#%02d", lap.index),
                                            color = FocusInkMuted,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                        if (isBest || isWorst) {
                                            Text(
                                                text = if (isBest) "BEST" else "SLOW",
                                                color = if (isBest) FocusInk else FocusInkMuted,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.8.sp,
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "+${formatLapMs(lap.splitMs)}",
                                            color = if (isBest) FocusInk else FocusInkSec,
                                            fontSize = 12.sp,
                                            fontWeight = if (isBest) FontWeight.SemiBold else FontWeight.Medium,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                        Text(
                                            text = formatLapMs(lap.totalMs),
                                            color = FocusInkMuted,
                                            fontSize = 12.sp,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    FocusActionButton(
                        label = if (running) "Pause" else "Start",
                        primary = true,
                        modifier = Modifier.weight(1.4f),
                        onClick = onToggleRun,
                    )
                    FocusActionButton(
                        label = "Lap",
                        primary = false,
                        modifier = Modifier.weight(0.85f),
                        onClick = onLap,
                    )
                    FocusActionButton(
                        label = "Reset",
                        primary = false,
                        modifier = Modifier.weight(0.85f),
                        onClick = onReset,
                    )
                }
            }
        }
    }
}

// =========================================================================
// SHARED MONOCHROME INSTRUMENT COMPONENTS
// =========================================================================
@Composable
private fun FocusTile(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(FocusCard)
            .border(0.6.dp, FocusHairline, shape),
        content = content,
    )
}

@Composable
private fun ModeSegmentedBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(FocusSurface)
            .border(0.6.dp, FocusHairline, RoundedCornerShape(11.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        SUITE_MODES.forEachIndexed { idx, title ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) FocusActiveBg else Color.Transparent,
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                label = "segBg$idx",
            )
            val ink by animateColorAsState(
                targetValue = if (selected) FocusActiveInk else FocusInkMuted,
                animationSpec = tween(200),
                label = "segInk$idx",
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(idx) },
                    )
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    text = title,
                    color = ink,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PrecisionMonoDial(
    progress: Float,
    running: Boolean,
    livePulse: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val strokePx = 4.5.dp.toPx()
        val inset = strokePx * 1.8f
        val d = minOf(size.width, size.height) - inset * 2f
        if (d <= 20f) return@Canvas
        val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
        val arcSize = Size(d, d)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = d / 2f

        // Subtle outer 60-tick precision bezel
        val tickCount = 60
        for (i in 0 until tickCount) {
            val frac = i.toFloat() / tickCount.toFloat()
            val angleRad = (-90.0 + i * 6.0) * PI / 180.0
            val isMajor = i % 5 == 0
            val outerR = radius + 6.dp.toPx()
            val innerR = radius + if (isMajor) 2.5.dp.toPx() else 4.dp.toPx()
            val lit = frac <= progress && progress > 0.002f
            val tickAlpha = when {
                lit && isMajor -> 0.55f
                lit -> 0.25f
                isMajor -> 0.14f
                else -> 0.06f
            }
            drawLine(
                color = FocusInk.copy(alpha = tickAlpha),
                start = Offset(cx + (cos(angleRad) * innerR).toFloat(), cy + (sin(angleRad) * innerR).toFloat()),
                end = Offset(cx + (cos(angleRad) * outerR).toFloat(), cy + (sin(angleRad) * outerR).toFloat()),
                strokeWidth = if (isMajor) 1.2.dp.toPx() else 0.8.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // Neutral track ring
        drawArc(
            color = FocusTrack,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )

        // Active sweep arc + leading tip dot
        val sweep = (progress.coerceIn(0f, 1f)) * 360f
        if (sweep > 0.5f) {
            if (running) {
                drawArc(
                    color = FocusInk.copy(alpha = 0.08f + 0.07f * livePulse),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx * 2.1f, cap = StrokeCap.Round),
                )
            }
            drawArc(
                color = FocusInk.copy(alpha = if (running) 0.96f else 0.82f),
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            val tipAngle = (-90.0 + sweep) * PI / 180.0
            val tipCenter = Offset(
                cx + (cos(tipAngle) * radius).toFloat(),
                cy + (sin(tipAngle) * radius).toFloat(),
            )
            drawCircle(
                color = FocusInk,
                radius = strokePx * 0.72f,
                center = tipCenter,
            )
        }
    }
}

@Composable
private fun FocusSelectChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    subtleActive: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "chipScale",
    )
    val bg by animateColorAsState(
        targetValue = when {
            selected && subtleActive -> Color(0xFF222226)
            selected -> FocusActiveBg
            pressed -> Color(0xFF1C1C20)
            else -> FocusSurface
        },
        animationSpec = tween(200),
        label = "chipBg",
    )
    val ink by animateColorAsState(
        targetValue = when {
            selected && subtleActive -> FocusInk
            selected -> FocusActiveInk
            else -> FocusInkSec
        },
        animationSpec = tween(180),
        label = "chipInk",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected && subtleActive) Color(0x38FFFFFF) else FocusHairline,
        animationSpec = tween(200),
        label = "chipBorder",
    )

    Row(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .border(0.6.dp, borderColor, RoundedCornerShape(11.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (subtleActive) {
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (selected) FocusInk else FocusInkMuted.copy(alpha = 0.45f)),
            )
        }
        Text(
            text = label,
            color = ink,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FocusActionButton(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "btnScale",
    )
    val bg by animateColorAsState(
        targetValue = when {
            primary && pressed -> Color(0xFFDCDCE0)
            primary -> FocusActiveBg
            pressed -> Color(0xFF202024)
            else -> FocusSurface
        },
        animationSpec = tween(160),
        label = "btnBg",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(0.6.dp, if (primary) Color.Transparent else FocusHairline, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 11.dp),
    ) {
        AnimatedContent(
            targetState = label,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
            label = "btnLabel",
        ) { txt ->
            Text(
                text = txt,
                color = if (primary) FocusActiveInk else FocusInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MiniNudgeChip(
    label: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "nudgeScale",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (pressed) Color(0xFF222226) else FocusSurface)
            .border(0.6.dp, FocusHairline, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = FocusInkSec,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

private fun formatMinSec(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun formatLapMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val cs = (ms % 1000L) / 10L
    return String.format(Locale.US, "%02d:%02d.%02d", mins, secs, cs)
}
