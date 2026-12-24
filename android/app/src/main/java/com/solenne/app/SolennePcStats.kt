package com.solenne.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

// =========================================================================
// PURE NEUTRAL OLED OBSIDIAN INSTRUMENT PALETTE (ZERO BLUE CAST, ZERO RED BOXES)
// =========================================================================
private val StatsBg = Color(0xFF000000)
private val StatsCard = Color(0xFF0C0C0D)
private val StatsCardHairline = Color(0x14FFFFFF)
private val StatsTrack = Color(0xFF1D1D1F)
private val StatsInk = Color(0xFFF5F5F7)
private val StatsInkSec = Color(0xB3F5F5F7)
private val StatsInkMuted = Color(0x66F5F5F7)
private val StatsModalBg = Color(0xF60F0F10)

// Restrained semantic accents: ONLY tiny status dots & graph/bar stroke when truly hot
private val AccentCalm = Color(0xFFF5F5F7)
private val AccentWarm = Color(0xFFFFB340)
private val AccentHot = Color(0xFFFF453A)

// Clean neutral/cool pair for bidirectional I/O
private val IoPrimaryInk = Color(0xFFF5F5F7)   // Down / Read
private val IoSecondaryInk = Color(0xFF8A9BB0) // Up / Write

private const val MAX_HISTORY_SAMPLES = 36     // 36 * 2.5s = 90s window
private const val HISTORY_WINDOW_LABEL = "90s"

private enum class MetricHeat { CALM, WARM, HOT }

private fun computeHeat(pct: Float, tempC: Float?): MetricHeat = when {
    pct >= 90f || (tempC != null && tempC >= 86f) -> MetricHeat.HOT
    pct >= 72f || (tempC != null && tempC >= 74f) -> MetricHeat.WARM
    else -> MetricHeat.CALM
}

private fun memoryHeat(pct: Float): MetricHeat = when {
    pct >= 95f -> MetricHeat.HOT
    pct >= 92f -> MetricHeat.WARM
    else -> MetricHeat.CALM
}

private fun heatAccent(h: MetricHeat): Color = when (h) {
    MetricHeat.HOT -> AccentHot
    MetricHeat.WARM -> AccentWarm
    MetricHeat.CALM -> AccentCalm
}

private fun appendHistorySample(list: MutableList<Float>, value: Float) {
    list.add(value)
    if (list.size > MAX_HISTORY_SAMPLES) {
        list.removeAt(0)
    }
}

private fun formatRateMb(mbPerSec: Float): String {
    val v = mbPerSec.coerceAtLeast(0f)
    return when {
        v < 0.005f -> "0 KB/s"
        v < 1f -> "${(v * 1024f).roundToInt()} KB/s"
        v < 10f -> String.format(Locale.US, "%.1f MB/s", v)
        v < 1024f -> "${v.roundToInt()} MB/s"
        else -> String.format(Locale.US, "%.1f GB/s", v / 1024f)
    }
}

/** Formats true Megabits/sec (Mbps) from Windows PDH network counters to match Task Manager. */
private fun formatNetMbps(mbps: Float): String {
    val v = mbps.coerceAtLeast(0f)
    return when {
        v < 0.005f -> "0 Kbps"
        v < 1f -> "${(v * 1000f).roundToInt()} Kbps"
        v < 10f -> String.format(Locale.US, "%.1f Mbps", v)
        v < 1000f -> "${v.roundToInt()} Mbps"
        else -> String.format(Locale.US, "%.1f Gbps", v / 1000f)
    }
}

private fun formatShortGpuName(raw: String): String {
    val s = raw.trim()
    if (s.isBlank()) return "GPU"
    return s
        .replace(Regex("(?i)^NVIDIA\\s+GeForce\\s+"), "")
        .replace(Regex("(?i)^NVIDIA\\s+"), "")
        .replace(Regex("(?i)^AMD\\s+Radeon\\(TM\\)\\s+"), "Radeon ")
        .replace(Regex("(?i)^AMD\\s+"), "")
        .replace(Regex("(?i)^Intel\\(R\\)\\s+"), "Intel ")
        .replace(Regex("(?i)\\s+Laptop\\s+GPU$"), "")
        .replace(Regex("(?i)\\s+Graphics$"), "")
        .trim()
        .take(18)
        .ifBlank { "GPU" }
}

private fun cleanAppName(raw: String): String {
    val base = raw.trim().removeSuffix(".exe").removeSuffix(".EXE")
    if (base.isEmpty()) return ""
    val lc = base.lowercase(Locale.US)
    return when {
        lc.startsWith("qemu-system") -> "Emulator"
        lc == "code" -> "VS Code"
        lc == "msedge" -> "Edge"
        lc == "windowsterminal" || lc == "wt" -> "Terminal"
        lc == "explorer" -> "Explorer"
        else -> base.substringBefore('_').replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }.take(14)
    }
}

/**
 * Solenne Editorial Monochrome PC Stats Instrument Panel.
 * - Symmetric display-cutout centering + dedicated bottom clearance for global pager dots.
 * - Pure neutral OLED black + uniform `#0C0C0D` hairline cards (zero colored card borders or red wash).
 * - Left 56%: CPU (top) & GPU (bottom) with big tabular readout on left + smooth edge-to-edge Bezier curve on right.
 * - Right 44%: Memory (top, bold GB + sleek slim bar) & Network | Disk (bottom pair with explicit units & peak scale).
 */
@Composable
fun SolennePcStatsScreen(
    ui: SolenneUiState,
    onRequestTopProcesses: (String) -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val stats = ui.systemStats

    val cpuHistory = remember { mutableStateListOf<Float>() }
    val gpuHistory = remember { mutableStateListOf<Float>() }
    val downHistory = remember { mutableStateListOf<Float>() }
    val upHistory = remember { mutableStateListOf<Float>() }
    val diskReadHistory = remember { mutableStateListOf<Float>() }
    val diskWriteHistory = remember { mutableStateListOf<Float>() }

    LaunchedEffect(Unit) {
        if (cpuHistory.isEmpty() && ui.cpuHistory.isNotEmpty()) cpuHistory.addAll(ui.cpuHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (gpuHistory.isEmpty() && ui.gpuHistory.isNotEmpty()) gpuHistory.addAll(ui.gpuHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (downHistory.isEmpty() && ui.netDownHistory.isNotEmpty()) downHistory.addAll(ui.netDownHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (upHistory.isEmpty() && ui.netUpHistory.isNotEmpty()) upHistory.addAll(ui.netUpHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (diskReadHistory.isEmpty() && ui.diskReadHistory.isNotEmpty()) diskReadHistory.addAll(ui.diskReadHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (diskWriteHistory.isEmpty() && ui.diskWriteHistory.isNotEmpty()) diskWriteHistory.addAll(ui.diskWriteHistory.takeLast(MAX_HISTORY_SAMPLES))
    }

    LaunchedEffect(stats) {
        if (stats != null) {
            appendHistorySample(cpuHistory, stats.cpuPct.coerceIn(0f, 100f))
            appendHistorySample(gpuHistory, stats.gpuPct.coerceIn(0f, 100f))
            appendHistorySample(downHistory, stats.netDownMbps.coerceAtLeast(0f))
            appendHistorySample(upHistory, stats.netUpMbps.coerceAtLeast(0f))
            appendHistorySample(diskReadHistory, stats.diskReadMbps.coerceAtLeast(0f))
            appendHistorySample(diskWriteHistory, stats.diskWriteMbps.coerceAtLeast(0f))
        }
    }

    var activeProcMetric by remember { mutableStateOf<String?>(null) }

    // Keep Top Usage modal live while open (refresh every 3.5s)
    LaunchedEffect(activeProcMetric) {
        val m = activeProcMetric ?: return@LaunchedEffect
        while (true) {
            delay(3500L)
            onRequestTopProcesses(m)
        }
    }

    val cpuPct by animateFloatAsState(
        targetValue = (stats?.cpuPct ?: 0f).coerceIn(0f, 100f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "cpuPct",
    )
    val gpuPct by animateFloatAsState(
        targetValue = (stats?.gpuPct ?: 0f).coerceIn(0f, 100f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "gpuPct",
    )
    val ramPct by animateFloatAsState(
        targetValue = (stats?.ramPct ?: 0f).coerceIn(0f, 100f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "ramPct",
    )
    val ramUsedAnim by animateFloatAsState(
        targetValue = (stats?.ramUsedGb ?: 0f).coerceAtLeast(0f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "ramUsedAnim",
    )
    val vramUsedGbRaw = (stats?.gpuVramUsedMb ?: 0f) / 1024f
    val vramTotalGbRaw = (stats?.gpuVramTotalMb ?: 0f) / 1024f
    val vramFracAnim by animateFloatAsState(
        targetValue = if (vramTotalGbRaw > 0.1f) (vramUsedGbRaw / vramTotalGbRaw).coerceIn(0f, 1f) else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "vramFracAnim",
    )
    val downRateAnim by animateFloatAsState(
        targetValue = (stats?.netDownMbps ?: 0f).coerceAtLeast(0f),
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "downRateAnim",
    )
    val upRateAnim by animateFloatAsState(
        targetValue = (stats?.netUpMbps ?: 0f).coerceAtLeast(0f),
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "upRateAnim",
    )
    val readRateAnim by animateFloatAsState(
        targetValue = (stats?.diskReadMbps ?: 0f).coerceAtLeast(0f),
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "readRateAnim",
    )
    val writeRateAnim by animateFloatAsState(
        targetValue = (stats?.diskWriteMbps ?: 0f).coerceAtLeast(0f),
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "writeRateAnim",
    )

    val cpuHeat = computeHeat(cpuPct, stats?.cpuTempC)
    val gpuHeat = computeHeat(gpuPct, stats?.gpuTempC)
    val ramHeat = memoryHeat(ramPct)

    val cpuAccent by animateColorAsState(heatAccent(cpuHeat), tween(360), label = "cpuAccent")
    val gpuAccent by animateColorAsState(heatAccent(gpuHeat), tween(360), label = "gpuAccent")
    val ramAccent by animateColorAsState(heatAccent(ramHeat), tween(360), label = "ramAccent")

    val shortGpuName = remember(stats?.gpuName) { formatShortGpuName(stats?.gpuName.orEmpty()) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StatsBg),
    ) {
        val compact = maxHeight < 375.dp
        val padH = if (compact) 10.dp else 14.dp
        val padTop = if (compact) 8.dp else 10.dp
        val padBottom = 24.dp // Dedicated open space for bottom pager dots
        val gap = if (compact) 8.dp else 10.dp
        val heroSp = if (compact) 36.sp else 42.sp

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = padH, end = padH, top = padTop, bottom = padBottom),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            // =================================================================
            // LEFT COLUMN (55%): CPU (top) + GPU (bottom)
            // Horizontal internal split: crisp readout left, smooth Bezier curve right
            // =================================================================
            Column(
                modifier = Modifier
                    .weight(0.55f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                // --- CPU CARD ---
                val cpuPeak = remember(cpuHistory.size, stats?.cpuPct) {
                    (cpuHistory.maxOrNull() ?: cpuPct).roundToInt().coerceIn(0, 100)
                }
                val cpuTempStr = stats?.cpuTempC?.let { "${it.roundToInt()}°C" }
                val topCpuLabel = remember(stats?.topCpuName, stats?.topCpuPct) {
                    val nm = cleanAppName(stats?.topCpuName.orEmpty())
                    val p = stats?.topCpuPct ?: 0f
                    if (nm.isNotEmpty() && p >= 1.5f) "$nm · ${p.roundToInt()}%" else null
                }

                val cpuInteraction = remember { MutableInteractionSource() }
                val cpuPressed by cpuInteraction.collectIsPressedAsState()
                val cpuScale by animateFloatAsState(
                    targetValue = if (cpuPressed) 0.975f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "cpuScale",
                )

                MonochromeTile(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .graphicsLayer { scaleX = cpuScale; scaleY = cpuScale }
                        .clickable(
                            interactionSource = cpuInteraction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeProcMetric = "cpu"
                                onRequestTopProcesses("cpu")
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // Left: Metric identity + hero % + culprit
                        Column(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    text = "CPU",
                                    color = StatsInkSec,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.2.sp,
                                )
                                if (cpuTempStr != null) {
                                    SubtleTempChip(text = cpuTempStr, heat = cpuHeat, accent = cpuAccent)
                                }
                            }

                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "${cpuPct.roundToInt()}",
                                    color = StatsInk,
                                    fontSize = heroSp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    lineHeight = heroSp,
                                )
                                Text(
                                    text = "%",
                                    color = StatsInkMuted,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(start = 2.dp, bottom = 5.dp),
                                )
                            }

                            Text(
                                text = topCpuLabel ?: "Tap for top apps",
                                color = StatsInkMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Right: Edge-to-edge smooth Bezier sparkline + Peak/Window
                        Column(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Text(
                                    text = "Peak $cpuPeak% · $HISTORY_WINDOW_LABEL",
                                    color = StatsInkMuted,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                            SmoothBezierSparkline(
                                samples = cpuHistory,
                                maxScale = 100f,
                                lineColor = cpuAccent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 6.dp),
                            )
                        }
                    }
                }

                // --- GPU CARD ---
                val gpuPeak = remember(gpuHistory.size, stats?.gpuPct) {
                    (gpuHistory.maxOrNull() ?: gpuPct).roundToInt().coerceIn(0, 100)
                }
                val vramUsedGb = (stats?.gpuVramUsedMb ?: 0f) / 1024f
                val vramTotalGb = (stats?.gpuVramTotalMb ?: 0f) / 1024f
                val vramFrac = if (vramTotalGb > 0.1f) (vramUsedGb / vramTotalGb).coerceIn(0f, 1f) else 0f
                val gpuMeta = buildString {
                    stats?.gpuTempC?.let { append("${it.roundToInt()}°C") }
                    stats?.gpuPowerW?.let {
                        if (isNotEmpty()) append(" · ")
                        append("${it.roundToInt()}W")
                    }
                }

                MonochromeTile(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    text = shortGpuName.uppercase(Locale.US),
                                    color = StatsInkSec,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (gpuMeta.isNotEmpty()) {
                                    SubtleTempChip(text = gpuMeta, heat = gpuHeat, accent = gpuAccent)
                                }
                            }

                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "${gpuPct.roundToInt()}",
                                    color = StatsInk,
                                    fontSize = heroSp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    lineHeight = heroSp,
                                )
                                Text(
                                    text = "%",
                                    color = StatsInkMuted,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(start = 2.dp, bottom = 5.dp),
                                )
                            }

                            if (vramTotalGb > 0.1f) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = String.format(Locale.US, "VRAM %.1f / %.0f GB", vramUsedGb, vramTotalGb),
                                        color = StatsInkMuted,
                                        fontSize = 11.sp,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(StatsTrack),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(vramFracAnim.coerceIn(0.02f, 1f))
                                                .fillMaxHeight()
                                                .clip(CircleShape)
                                                .background(StatsInkSec),
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Peak $gpuPeak% · $HISTORY_WINDOW_LABEL",
                                    color = StatsInkMuted,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Text(
                                    text = "Peak $gpuPeak% · $HISTORY_WINDOW_LABEL",
                                    color = StatsInkMuted,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                            SmoothBezierSparkline(
                                samples = gpuHistory,
                                maxScale = 100f,
                                lineColor = gpuAccent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 6.dp),
                            )
                        }
                    }
                }
            }

            // =================================================================
            // RIGHT COLUMN (45%): MEMORY (top 46%) + NETWORK | DISK (bottom 54%)
            // =================================================================
            Column(
                modifier = Modifier
                    .weight(0.45f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                // --- MEMORY CARD (clean monochrome, sleek slim pill bar, zero red box!) ---
                val ramUsed = ramUsedAnim
                val ramTotal = stats?.ramTotalGb ?: 0f
                val ramFree = (ramTotal - ramUsed).coerceAtLeast(0f)
                val topRamLabel = remember(stats?.topRamName, stats?.topRamDisplay) {
                    val nm = cleanAppName(stats?.topRamName.orEmpty())
                    val disp = stats?.topRamDisplay.orEmpty().trim()
                    if (nm.isNotEmpty() && disp.isNotEmpty()) "$nm · $disp" else null
                }
                val ramInteraction = remember { MutableInteractionSource() }
                val ramPressed by ramInteraction.collectIsPressedAsState()
                val ramScale by animateFloatAsState(
                    targetValue = if (ramPressed) 0.975f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "ramScale",
                )

                MonochromeTile(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.46f)
                        .graphicsLayer { scaleX = ramScale; scaleY = ramScale }
                        .clickable(
                            interactionSource = ramInteraction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeProcMetric = "ram"
                                onRequestTopProcesses("ram")
                            },
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "MEMORY",
                                color = StatsInkSec,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp,
                            )
                            SubtleTempChip(
                                text = "${ramPct.roundToInt()}%",
                                heat = ramHeat,
                                accent = ramAccent,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = String.format(Locale.US, "%.1f", ramUsed),
                                    color = StatsInk,
                                    fontSize = if (compact) 30.sp else 34.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    lineHeight = if (compact) 30.sp else 34.sp,
                                )
                                Text(
                                    text = if (ramTotal > 0f) String.format(Locale.US, " / %.0f GB", ramTotal) else " GB",
                                    color = StatsInkMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            if (ramTotal > 0f) {
                                Text(
                                    text = String.format(Locale.US, "%.1f GB free", ramFree),
                                    color = StatsInkMuted,
                                    fontSize = 11.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                        }

                        // Sleek continuous capacity bar (clean white; only warms gently above 92%)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(StatsTrack),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((ramPct / 100f).coerceIn(0.02f, 1f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(ramAccent.copy(alpha = 0.90f)),
                            )
                        }

                        Text(
                            text = topRamLabel ?: "Tap for top apps",
                            color = StatsInkMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // --- BOTTOM PAIR: NETWORK | DISK ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.54f),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    // NETWORK
                    val downRate = stats?.netDownMbps ?: 0f
                    val upRate = stats?.netUpMbps ?: 0f
                    val netPeak = remember(downHistory.size, upHistory.size, downRate, upRate) {
                        max(
                            max(downHistory.maxOrNull() ?: 0f, upHistory.maxOrNull() ?: 0f),
                            max(downRate, upRate),
                        )
                    }

                    MonochromeTile(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 13.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "NET",
                                    color = StatsInkSec,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.1.sp,
                                )
                                Text(
                                    text = HISTORY_WINDOW_LABEL,
                                    color = StatsInkMuted,
                                    fontSize = 10.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("↓", color = IoPrimaryInk, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = formatNetMbps(downRateAnim),
                                        color = IoPrimaryInk,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("↑", color = IoSecondaryInk, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = formatNetMbps(upRateAnim),
                                        color = IoSecondaryInk,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                    )
                                }
                            }

                            SmoothDualBezierSparkline(
                                primary = downHistory,
                                secondary = upHistory,
                                primaryColor = IoPrimaryInk,
                                secondaryColor = IoSecondaryInk,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 6.dp),
                            )

                            Text(
                                text = if (netPeak > 0.005f) "Peak ${formatNetMbps(netPeak)}" else "Idle",
                                color = StatsInkMuted,
                                fontSize = 10.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                    }

                    // DISK
                    val readRate = stats?.diskReadMbps ?: 0f
                    val writeRate = stats?.diskWriteMbps ?: 0f
                    val diskPeak = remember(diskReadHistory.size, diskWriteHistory.size, readRate, writeRate) {
                        max(
                            max(diskReadHistory.maxOrNull() ?: 0f, diskWriteHistory.maxOrNull() ?: 0f),
                            max(readRate, writeRate),
                        )
                    }
                    val primaryDrive = stats?.drives?.firstOrNull()

                    MonochromeTile(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 13.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = primaryDrive?.letter?.let { "DISK $it" } ?: "DISK",
                                    color = StatsInkSec,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.0.sp,
                                )
                                Text(
                                    text = if (primaryDrive != null && primaryDrive.totalGb > 0f) {
                                        "${((primaryDrive.usedGb / primaryDrive.totalGb) * 100f).roundToInt()}%"
                                    } else HISTORY_WINDOW_LABEL,
                                    color = StatsInkMuted,
                                    fontSize = 10.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("R", color = IoPrimaryInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = formatRateMb(readRateAnim),
                                        color = IoPrimaryInk,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("W", color = IoSecondaryInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = formatRateMb(writeRateAnim),
                                        color = IoSecondaryInk,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                    )
                                }
                            }

                            SmoothDualBezierSparkline(
                                primary = diskReadHistory,
                                secondary = diskWriteHistory,
                                primaryColor = IoPrimaryInk,
                                secondaryColor = IoSecondaryInk,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 6.dp),
                            )

                            Text(
                                text = if (diskPeak > 0.005f) "Peak ${formatRateMb(diskPeak)}" else "Idle",
                                color = StatsInkMuted,
                                fontSize = 10.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // =================================================================
        // REDESIGNED TOP USAGE MODAL (Total Capacity Bar + 3 Icon/Bar Rows)
        // =================================================================
        AnimatedVisibility(
            visible = activeProcMetric != null,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            ),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.95f, animationSpec = tween(140)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val metric = activeProcMetric ?: "cpu"
            val isRam = !metric.equals("cpu", ignoreCase = true)
            val isReady = ui.topProcessesMetric.equals(metric, ignoreCase = true) && ui.topProcesses.isNotEmpty()
            val items = if (isReady) ui.topProcesses.take(3) else emptyList()

            TopUsageModalContent(
                isRam = isRam,
                totalPct = if (isRam) ramPct else cpuPct,
                ramUsedGb = ramUsedAnim,
                ramTotalGb = stats?.ramTotalGb ?: 16f,
                cpuTempC = stats?.cpuTempC,
                accentColor = if (isRam) ramAccent else cpuAccent,
                items = items,
                onDismiss = { activeProcMetric = null },
            )
        }
    }
}
@Composable
private fun MonochromeTile(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(StatsCard)
            .border(0.6.dp, StatsCardHairline, shape),
        content = content,
    )
}

@Composable
private fun SubtleTempChip(
    text: String,
    heat: MetricHeat,
    accent: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 8.dp, vertical = 2.5.dp),
    ) {
        if (heat != MetricHeat.CALM) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
        }
        Text(
            text = text,
            color = if (heat == MetricHeat.CALM) StatsInkSec else accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

/**
 * Edge-to-edge cubic Bezier sparkline (never starts mid-air with a vertical cliff!).
 */
@Composable
private fun SmoothBezierSparkline(
    samples: List<Float>,
    maxScale: Float,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        drawLine(
            color = Color.White.copy(alpha = 0.07f),
            start = Offset(0f, h - 1f),
            end = Offset(w, h - 1f),
            strokeWidth = 0.8.dp.toPx(),
        )

        if (samples.size < 2) return@Canvas
        val ceilVal = maxScale.coerceAtLeast(1f)
        val count = samples.size
        val stepX = w / (count - 1).coerceAtLeast(1)

        val pts = ArrayList<Offset>(count)
        for (i in 0 until count) {
            val x = i * stepX
            val norm = (samples[i] / ceilVal).coerceIn(0f, 1f)
            val y = h - 2.dp.toPx() - norm * (h - 6.dp.toPx())
            pts.add(Offset(x, y))
        }

        val linePath = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) {
                val p0 = pts[i - 1]
                val p1 = pts[i]
                val cx = (p0.x + p1.x) * 0.5f
                cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }
        }
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(pts.last().x, h)
            lineTo(pts.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.14f), Color.Transparent),
                startY = 0f,
                endY = h,
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor.copy(alpha = 0.88f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun SmoothDualBezierSparkline(
    primary: List<Float>,
    secondary: List<Float>,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        drawLine(
            color = Color.White.copy(alpha = 0.07f),
            start = Offset(0f, h - 1f),
            end = Offset(w, h - 1f),
            strokeWidth = 0.8.dp.toPx(),
        )

        val peak = max(
            primary.maxOrNull() ?: 0f,
            secondary.maxOrNull() ?: 0f,
        ).coerceAtLeast(0.1f)

        fun drawSmooth(series: List<Float>, color: Color, fillAlpha: Float, strokeDp: Float) {
            if (series.size < 2) return
            val count = series.size
            val stepX = w / (count - 1).coerceAtLeast(1)
            val pts = ArrayList<Offset>(count)
            for (i in 0 until count) {
                val x = i * stepX
                val norm = (series[i] / peak).coerceIn(0f, 1f)
                val y = h - 2.dp.toPx() - norm * (h - 5.dp.toPx())
                pts.add(Offset(x, y))
            }
            val lp = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) {
                    val p0 = pts[i - 1]
                    val p1 = pts[i]
                    val cx = (p0.x + p1.x) * 0.5f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }
            if (fillAlpha > 0f) {
                val fp = Path().apply {
                    addPath(lp)
                    lineTo(pts.last().x, h)
                    lineTo(pts.first().x, h)
                    close()
                }
                drawPath(
                    path = fp,
                    brush = Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = fillAlpha), Color.Transparent),
                        startY = 0f,
                        endY = h,
                    ),
                )
            }
            drawPath(
                path = lp,
                color = color.copy(alpha = 0.86f),
                style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        drawSmooth(secondary, secondaryColor, 0.05f, 1.3f)
        drawSmooth(primary, primaryColor, 0.12f, 1.6f)
    }
}


// =========================================================================
// REDESIGNED TOP USAGE MODAL COMPONENTS (MONOCHROME + SMOOTH ANIMATIONS)
// =========================================================================
private val RankTones = listOf(
    Color(0xFFF5F5F7), // #1 Process — Crisp White
    Color(0xFFB5B5BC), // #2 Process — Silver
    Color(0xFF7D7D84), // #3 Process — Slate
)
private val OtherUsageTone = Color(0xFF3A3A40)

@Composable
private fun TopUsageModalContent(
    isRam: Boolean,
    totalPct: Float,
    ramUsedGb: Float,
    ramTotalGb: Float,
    cpuTempC: Float?,
    accentColor: Color,
    items: List<TopProcessInfo>,
    onDismiss: () -> Unit,
) {
    // Animate entrance reveal so bars sweep smoothly from 0 on open
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(35L)
        revealed = true
    }

    val livePulse = rememberInfiniteTransition(label = "livePulse")
    val pulseAlpha by livePulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )

    val safeRamTotalMb = (ramTotalGb.coerceAtLeast(1f)) * 1024f
    val totalFracTarget = if (revealed) (totalPct / 100f).coerceIn(0f, 1f) else 0f
    val totalFracAnim by animateFloatAsState(
        targetValue = totalFracTarget,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessLow),
        label = "modalTotalFrac",
    )

    // Compute proportional share of total capacity for each of the top 3 processes
    val itemFracs = remember(items, isRam, safeRamTotalMb) {
        items.map { item ->
            if (isRam) {
                (item.value / safeRamTotalMb).coerceIn(0f, 1f)
            } else {
                (item.value / 100f).coerceIn(0f, 1f)
            }
        }
    }
    val animFrac0 by animateFloatAsState(
        targetValue = if (revealed) itemFracs.getOrElse(0) { 0f } else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessLow),
        label = "frac0",
    )
    val animFrac1 by animateFloatAsState(
        targetValue = if (revealed) itemFracs.getOrElse(1) { 0f } else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessLow),
        label = "frac1",
    )
    val animFrac2 by animateFloatAsState(
        targetValue = if (revealed) itemFracs.getOrElse(2) { 0f } else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessLow),
        label = "frac2",
    )
    val animFracs = listOf(animFrac0, animFrac1, animFrac2)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(StatsModalBg)
                .border(0.7.dp, StatsCardHairline, RoundedCornerShape(22.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // --- HEADER: Title + Live Dot + Total Readout ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = pulseAlpha)),
                    )
                    Text(
                        text = if (isRam) "Memory Breakdown" else "CPU Breakdown",
                        color = StatsInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Text(
                    text = if (isRam) {
                        String.format(Locale.US, "%.1f / %.0f GB · %d%%", ramUsedGb, ramTotalGb, totalPct.roundToInt())
                    } else {
                        val tempPart = cpuTempC?.let { " · ${it.roundToInt()}°C" } ?: ""
                        "${totalPct.roundToInt()}%$tempPart"
                    },
                    color = StatsInkSec,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            // --- TOTAL CAPACITY & SEGMENTED USAGE BAR ---
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                SegmentedCapacityBar(
                    totalFraction = totalFracAnim,
                    segmentFractions = animFracs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isRam) {
                            String.format(Locale.US, "%.1f GB in use", ramUsedGb)
                        } else {
                            "${totalPct.roundToInt()}% active load"
                        },
                        color = StatsInkMuted,
                        fontSize = 10.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = if (isRam) {
                            String.format(Locale.US, "%.1f GB free", (ramTotalGb - ramUsedGb).coerceAtLeast(0f))
                        } else {
                            "${(100f - totalPct).coerceIn(0f, 100f).roundToInt()}% headroom"
                        },
                        color = StatsInkMuted,
                        fontSize = 10.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }

            // --- TOP 3 PROCESSES (ICON + NAME + SHARE + PROPORTIONAL BAR) ---
            if (items.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) {
                        ShimmerProcessPlaceholder(pulseAlpha = pulseAlpha)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEachIndexed { index, item ->
                        AnimatedTopProcessRow(
                            index = index,
                            item = item,
                            shareFraction = animFracs.getOrElse(index) { 0f },
                            barColor = RankTones.getOrElse(index) { StatsInkSec },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Draws the total capacity track with animated top-3 process slices + remaining "other" usage.
 */
@Composable
private fun SegmentedCapacityBar(
    totalFraction: Float,
    segmentFractions: List<Float>,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .clip(CircleShape)
            .background(StatsTrack),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 1f) return@Canvas
        val gapPx = 1.6.dp.toPx()
        val totalPx = (w * totalFraction.coerceIn(0f, 1f))
        if (totalPx <= 1f) return@Canvas

        // Draw total used base in subtle dark silver ("Other / System")
        drawRoundRect(
            color = OtherUsageTone,
            topLeft = Offset.Zero,
            size = Size(totalPx, h),
            cornerRadius = CornerRadius(h / 2f, h / 2f),
        )

        // Overlay top 3 process slices proportionally within the total bar
        var cursor = 0f
        segmentFractions.forEachIndexed { idx, frac ->
            val rawW = (w * frac.coerceIn(0f, 1f))
            val segW = rawW.coerceAtMost((totalPx - cursor).coerceAtLeast(0f))
            if (segW >= 1.5f) {
                val drawW = (segW - if (cursor > 0f) gapPx else 0f).coerceAtLeast(1.5f)
                val x = if (cursor > 0f) cursor + gapPx else 0f
                drawRect(
                    color = RankTones.getOrElse(idx) { StatsInkSec },
                    topLeft = Offset(x, 0f),
                    size = Size(drawW, h),
                )
                cursor += segW
            }
        }
    }
}

@Composable
private fun AnimatedTopProcessRow(
    index: Int,
    item: TopProcessInfo,
    shareFraction: Float,
    barColor: Color,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index * 55L)
        shown = true
    }
    val rowAlpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "rowAlpha$index",
    )
    val rowOffsetY by animateFloatAsState(
        targetValue = if (shown) 0f else 14f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "rowSlide$index",
    )

    val displayName = remember(item.name) { cleanAppName(item.name).ifBlank { item.name } }
    val sharePct = (shareFraction * 100f).roundToInt().coerceIn(0, 100)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = rowAlpha
                translationY = rowOffsetY
            }
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = 0.042f))
            .border(0.5.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(13.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        ProcessAppIcon(
            rawName = item.name,
            displayName = displayName,
            tint = barColor,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayName,
                    color = StatsInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.display,
                        color = StatsInk,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "${sharePct}%",
                        color = StatsInkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }

            // Proportional capacity bar for this process
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(StatsTrack),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(shareFraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(barColor.copy(alpha = 0.92f)),
                )
            }
        }
    }
}

@Composable
private fun ShimmerProcessPlaceholder(pulseAlpha: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = 0.03f + 0.02f * pulseAlpha))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.06f * pulseAlpha)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.07f * pulseAlpha)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(StatsTrack),
            )
        }
    }
}

private enum class ProcessGlyph { BROWSER, CODE, DEVICE, TERMINAL, MEDIA, CHAT, GAME, SYSTEM, MONOGRAM }

private fun classifyProcessGlyph(rawName: String, displayName: String): ProcessGlyph {
    val s = "${rawName.lowercase(Locale.US)} ${displayName.lowercase(Locale.US)}"
    return when {
        listOf("chrome", "edge", "brave", "firefox", "opera", "arc", "vivaldi").any { it in s } -> ProcessGlyph.BROWSER
        listOf("code", "cursor", "antigravity", "studio", "idea", "pycharm", "rider", "devenv", "webstorm").any { it in s } -> ProcessGlyph.CODE
        listOf("qemu", "emulator", "adb", "vmware", "virtualbox", "docker", "wsl").any { it in s } -> ProcessGlyph.DEVICE
        listOf("java", "node", "python", "cargo", "rustc", "pwsh", "powershell", "cmd", "wt", "terminal", "gradle").any { it in s } -> ProcessGlyph.TERMINAL
        listOf("spotify", "obs", "vlc", "premiere", "photoshop", "blender", "figma", "resolve", "audacity").any { it in s } -> ProcessGlyph.MEDIA
        listOf("discord", "slack", "teams", "telegram", "whatsapp", "zoom").any { it in s } -> ProcessGlyph.CHAT
        listOf("steam", "epic", "riot", "valorant", "minecraft", "gta", "cs2", "game").any { it in s } -> ProcessGlyph.GAME
        listOf("explorer", "dwm", "svchost", "system", "msmpeng", "defender", "search", "runtimebroker").any { it in s } -> ProcessGlyph.SYSTEM
        else -> ProcessGlyph.MONOGRAM
    }
}

/**
 * Crisp Canvas-drawn monochrome vector icon for known Windows apps with 2-letter monogram fallback.
 */
@Composable
private fun ProcessAppIcon(
    rawName: String,
    displayName: String,
    tint: Color,
) {
    val glyph = remember(rawName, displayName) { classifyProcessGlyph(rawName, displayName) }
    val monogram = remember(displayName) {
        val parts = displayName.trim().split(Regex("[\\s._-]+")).filter { it.isNotEmpty() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.US)
            displayName.length >= 2 -> displayName.take(2).uppercase(Locale.US)
            displayName.isNotEmpty() -> displayName.take(1).uppercase(Locale.US)
            else -> "PC"
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF17171A))
            .border(0.6.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(8.dp)),
    ) {
        if (glyph == ProcessGlyph.MONOGRAM) {
            Text(
                text = monogram,
                color = tint,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            )
        } else {
            Canvas(modifier = Modifier.size(16.dp)) {
                val w = size.width
                val h = size.height
                val sw = 1.4.dp.toPx()
                val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                when (glyph) {
                    ProcessGlyph.BROWSER -> {
                        drawCircle(tint, radius = w * 0.42f, style = stroke)
                        drawLine(tint, Offset(w * 0.10f, h * 0.5f), Offset(w * 0.90f, h * 0.5f), sw * 0.85f)
                        drawOval(
                            color = tint,
                            topLeft = Offset(w * 0.28f, h * 0.08f),
                            size = Size(w * 0.44f, h * 0.84f),
                            style = Stroke(width = sw * 0.85f),
                        )
                    }
                    ProcessGlyph.CODE -> {
                        val left = Path().apply {
                            moveTo(w * 0.36f, h * 0.24f)
                            lineTo(w * 0.12f, h * 0.50f)
                            lineTo(w * 0.36f, h * 0.76f)
                        }
                        val right = Path().apply {
                            moveTo(w * 0.64f, h * 0.24f)
                            lineTo(w * 0.88f, h * 0.50f)
                            lineTo(w * 0.64f, h * 0.76f)
                        }
                        drawPath(left, tint, style = stroke)
                        drawPath(right, tint, style = stroke)
                        drawLine(tint.copy(alpha = 0.7f), Offset(w * 0.55f, h * 0.20f), Offset(w * 0.45f, h * 0.80f), sw * 0.9f)
                    }
                    ProcessGlyph.DEVICE -> {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(w * 0.22f, h * 0.08f),
                            size = Size(w * 0.56f, h * 0.84f),
                            cornerRadius = CornerRadius(2.4.dp.toPx(), 2.4.dp.toPx()),
                            style = stroke,
                        )
                        drawLine(tint, Offset(w * 0.42f, h * 0.78f), Offset(w * 0.58f, h * 0.78f), sw)
                    }
                    ProcessGlyph.TERMINAL -> {
                        val chevron = Path().apply {
                            moveTo(w * 0.16f, h * 0.28f)
                            lineTo(w * 0.42f, h * 0.50f)
                            lineTo(w * 0.16f, h * 0.72f)
                        }
                        drawPath(chevron, tint, style = stroke)
                        drawLine(tint, Offset(w * 0.50f, h * 0.72f), Offset(w * 0.84f, h * 0.72f), sw)
                    }
                    ProcessGlyph.MEDIA -> {
                        val tri = Path().apply {
                            moveTo(w * 0.28f, h * 0.18f)
                            lineTo(w * 0.82f, h * 0.50f)
                            lineTo(w * 0.28f, h * 0.82f)
                            close()
                        }
                        drawPath(tri, tint, style = stroke)
                    }
                    ProcessGlyph.CHAT -> {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(w * 0.10f, h * 0.16f),
                            size = Size(w * 0.80f, h * 0.56f),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            style = stroke,
                        )
                        drawLine(tint, Offset(w * 0.26f, h * 0.72f), Offset(w * 0.20f, h * 0.88f), sw)
                    }
                    ProcessGlyph.GAME -> {
                        val dia = Path().apply {
                            moveTo(w * 0.50f, h * 0.10f)
                            lineTo(w * 0.90f, h * 0.50f)
                            lineTo(w * 0.50f, h * 0.90f)
                            lineTo(w * 0.10f, h * 0.50f)
                            close()
                        }
                        drawPath(dia, tint, style = stroke)
                        drawCircle(tint, radius = w * 0.10f)
                    }
                    ProcessGlyph.SYSTEM -> {
                        val s = w * 0.34f
                        val r = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx())
                        drawRoundRect(tint, Offset(w * 0.10f, h * 0.10f), Size(s, s), r, style = stroke)
                        drawRoundRect(tint, Offset(w * 0.56f, h * 0.10f), Size(s, s), r, style = stroke)
                        drawRoundRect(tint, Offset(w * 0.10f, h * 0.56f), Size(s, s), r, style = stroke)
                        drawRoundRect(tint, Offset(w * 0.56f, h * 0.56f), Size(s, s), r, style = stroke)
                    }
                    ProcessGlyph.MONOGRAM -> Unit
                }
            }
        }
    }
}
