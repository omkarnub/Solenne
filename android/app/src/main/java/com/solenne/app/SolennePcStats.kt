package com.solenne.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

// =========================================================================
// CLEAN OBSIDIAN MONOCHROME CARDS + GRAPH-ONLY LOAD COLORS (GREEN/YELLOW/RED)
// =========================================================================
private val StatsBg = Color(0xFF000000)
private val StatsTile = Color(0xFF101013)
private val StatsTileBorderTop = Color(0x2CFFFFFF)
private val StatsTileBorderBottom = Color(0x10FFFFFF)
private val StatsTrack = Color(0xFF1C1C20)
private val StatsInk = Color(0xFFF5F5F7)
private val StatsInkSec = Color(0xB3F5F5F7)
private val StatsInkMuted = Color(0x66F5F5F7)
private val StatsGridLine = Color(0x18FFFFFF)
private val StatsSheetBg = Color(0xF5101013)

// Semantic load colors applied ONLY to graph lines, area fills, and RAM ring arc
private val LoadGreen = Color(0xFF30D158)   // Low (< 55%)
private val LoadYellow = Color(0xFFFFD60A)  // Moderate (55% - 84%)
private val LoadRed = Color(0xFFFF453A)     // Extreme (>= 85%)

private const val MAX_HISTORY_SAMPLES = 36

private fun loadColorForPct(pct: Float): Color = when {
    pct >= 85f -> LoadRed
    pct >= 55f -> LoadYellow
    else -> LoadGreen
}

/**
 * Full-screen, zero-scroll, header-free landscape PC Stats dashboard.
 * - Row 1: CPU (tap -> on-demand Top 3 processes) | GPU
 * - Row 2: Memory (tap -> on-demand Top 3 processes) | Network (Down/Up) | Disk (Read/Write)
 * - Cards/icons/pills remain pure obsidian monochrome; only graph curves/fills & RAM arc use Green/Yellow/Red.
 */
@Composable
fun SolennePcStatsScreen(
    ui: SolenneUiState,
    onRequestTopProcesses: (String) -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val stats = ui.systemStats

    // Use SolenneClient's persistent histories when populated so charts don't reset on page switch
    val cpuHistory = remember { mutableStateListOf<Float>() }
    val gpuHistory = remember { mutableStateListOf<Float>() }
    val ramHistory = remember { mutableStateListOf<Float>() }
    val downHistory = remember { mutableStateListOf<Float>() }
    val upHistory = remember { mutableStateListOf<Float>() }
    val diskReadHistory = remember { mutableStateListOf<Float>() }
    val diskWriteHistory = remember { mutableStateListOf<Float>() }

    LaunchedEffect(Unit) {
        if (cpuHistory.isEmpty() && ui.cpuHistory.isNotEmpty()) cpuHistory.addAll(ui.cpuHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (gpuHistory.isEmpty() && ui.gpuHistory.isNotEmpty()) gpuHistory.addAll(ui.gpuHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (ramHistory.isEmpty() && ui.ramHistory.isNotEmpty()) ramHistory.addAll(ui.ramHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (downHistory.isEmpty() && ui.netDownHistory.isNotEmpty()) downHistory.addAll(ui.netDownHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (upHistory.isEmpty() && ui.netUpHistory.isNotEmpty()) upHistory.addAll(ui.netUpHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (diskReadHistory.isEmpty() && ui.diskReadHistory.isNotEmpty()) diskReadHistory.addAll(ui.diskReadHistory.takeLast(MAX_HISTORY_SAMPLES))
        if (diskWriteHistory.isEmpty() && ui.diskWriteHistory.isNotEmpty()) diskWriteHistory.addAll(ui.diskWriteHistory.takeLast(MAX_HISTORY_SAMPLES))
    }

    LaunchedEffect(stats) {
        if (stats != null) {
            appendSample(cpuHistory, stats.cpuPct.coerceIn(0f, 100f))
            appendSample(gpuHistory, stats.gpuPct.coerceIn(0f, 100f))
            appendSample(ramHistory, stats.ramPct.coerceIn(0f, 100f))
            appendSample(downHistory, stats.netDownMbps.coerceAtLeast(0f))
            appendSample(upHistory, stats.netUpMbps.coerceAtLeast(0f))
            appendSample(diskReadHistory, stats.diskReadMbps.coerceAtLeast(0f))
            appendSample(diskWriteHistory, stats.diskWriteMbps.coerceAtLeast(0f))
        }
    }

    // On-demand Top 3 Processes popup state ("cpu" | "ram" | null)
    var activeProcMetric by remember { mutableStateOf<String?>(null) }

    val cpuPct by animateFloatAsState(
        targetValue = (stats?.cpuPct ?: 0f).coerceIn(0f, 100f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "cpuAnim",
    )
    val gpuPct by animateFloatAsState(
        targetValue = (stats?.gpuPct ?: 0f).coerceIn(0f, 100f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "gpuAnim",
    )
    val ramPct by animateFloatAsState(
        targetValue = (stats?.ramPct ?: 0f).coerceIn(0f, 100f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "ramAnim",
    )

    val cpuGraphColor by animateColorAsState(loadColorForPct(cpuPct), tween(420), label = "cpuClr")
    val gpuGraphColor by animateColorAsState(loadColorForPct(gpuPct), tween(420), label = "gpuClr")
    val ramGraphColor by animateColorAsState(loadColorForPct(ramPct), tween(420), label = "ramClr")

    val shortGpuName = remember(stats?.gpuName) {
        val raw = stats?.gpuName.orEmpty().trim()
        when {
            raw.isBlank() -> "GPU"
            raw.contains("RTX", ignoreCase = true) -> raw.substring(raw.indexOf("RTX", ignoreCase = true)).take(18)
            raw.contains("GTX", ignoreCase = true) -> raw.substring(raw.indexOf("GTX", ignoreCase = true)).take(18)
            raw.contains("Radeon", ignoreCase = true) -> raw.substring(raw.indexOf("Radeon", ignoreCase = true)).take(18)
            else -> raw.take(18)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StatsBg),
    ) {
        val compact = maxHeight < 390.dp
        val padH = if (compact) 11.dp else 15.dp
        val padV = if (compact) 9.dp else 13.dp
        val gap = if (compact) 8.dp else 10.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .padding(horizontal = padH, vertical = padV),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            // ===== ROW 1: CPU (tap -> Top 3) + GPU =====
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                // CPU CARD
                val cpuPeak = remember(cpuHistory.size, stats?.cpuPct) {
                    (cpuHistory.maxOrNull() ?: cpuPct).roundToInt()
                }
                val cpuAvg = remember(cpuHistory.size, stats?.cpuPct) {
                    if (cpuHistory.isEmpty()) cpuPct.roundToInt()
                    else (cpuHistory.sum() / cpuHistory.size).roundToInt()
                }
                val cpuBadge = stats?.cpuTempC?.let { "${it.roundToInt()}°C" }

                StatsGlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeProcMetric = "cpu"
                        onRequestTopProcesses("cpu")
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            StatsGlyphBadge(StatsGlyph.CPU)
                            Column {
                                Text(
                                    text = "CPU",
                                    color = StatsInk,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Peak $cpuPeak% · Avg $cpuAvg%",
                                    color = StatsInkMuted,
                                    fontSize = 10.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (cpuBadge != null) StatsMonoPill(cpuBadge)
                            Text(
                                text = "${cpuPct.roundToInt()}%",
                                color = StatsInk,
                                fontSize = if (compact) 24.sp else 28.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    Spacer(Modifier.height(7.dp))

                    SmoothDynamicSparkline(
                        primary = cpuHistory,
                        primaryColor = cpuGraphColor,
                        secondary = null,
                        secondaryColor = null,
                        ceiling = 100f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }

                // GPU CARD
                val gpuTempStr = stats?.gpuTempC?.let { "${it.roundToInt()}°C" }
                val gpuPowerStr = stats?.gpuPowerW?.let { "${it.roundToInt()}W" }
                val gpuBadge = listOfNotNull(gpuTempStr, gpuPowerStr).joinToString(" · ")
                val vramUsedGb = (stats?.gpuVramUsedMb ?: 0f) / 1024f
                val vramTotalGb = (stats?.gpuVramTotalMb ?: 0f) / 1024f
                val gpuSub = if (vramTotalGb > 0.1f) {
                    String.format(Locale.US, "%s · %.1f/%.1f GB", shortGpuName, vramUsedGb, vramTotalGb)
                } else {
                    shortGpuName
                }

                StatsGlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            StatsGlyphBadge(StatsGlyph.GPU)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "GPU",
                                    color = StatsInk,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = gpuSub,
                                    color = StatsInkMuted,
                                    fontSize = 10.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (gpuBadge.isNotBlank()) StatsMonoPill(gpuBadge)
                            Text(
                                text = "${gpuPct.roundToInt()}%",
                                color = StatsInk,
                                fontSize = if (compact) 24.sp else 28.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    Spacer(Modifier.height(7.dp))

                    SmoothDynamicSparkline(
                        primary = gpuHistory,
                        primaryColor = gpuGraphColor,
                        secondary = null,
                        secondaryColor = null,
                        ceiling = 100f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }

            // ===== ROW 2: MEMORY (tap -> Top 3) | NETWORK (DOWN/UP) | DISK (READ/WRITE) =====
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                // MEMORY CARD (Cleaner GB breakdown + Ring Gauge + Live Graph)
                val ramUsed = stats?.ramUsedGb ?: 0f
                val ramTotal = stats?.ramTotalGb ?: 0f
                val ramFree = (ramTotal - ramUsed).coerceAtLeast(0f)

                StatsGlassCard(
                    modifier = Modifier
                        .weight(1.12f)
                        .fillMaxHeight(),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeProcMetric = "ram"
                        onRequestTopProcesses("ram")
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatsGlyphBadge(StatsGlyph.RAM, size = 28.dp)
                            Text(
                                text = "Memory",
                                color = StatsInk,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (ramTotal > 0f) {
                            Text(
                                text = String.format(Locale.US, "%.1f / %.0f GB", ramUsed, ramTotal),
                                color = StatsInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DynamicRingGauge(
                            pct = ramPct,
                            accent = ramGraphColor,
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(1f),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text("USED", color = StatsInkMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                                    Text(
                                        text = String.format(Locale.US, "%.1f GB", ramUsed),
                                        color = StatsInk,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("FREE", color = StatsInkMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                                    Text(
                                        text = String.format(Locale.US, "%.1f GB", ramFree),
                                        color = StatsInkSec,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            SmoothDynamicSparkline(
                                primary = ramHistory,
                                primaryColor = ramGraphColor,
                                secondary = null,
                                secondaryColor = null,
                                ceiling = 100f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            )
                        }
                    }
                }

                // NETWORK CARD (Compact width — Down ↓ & Up ↑)
                val netDown = stats?.netDownMbps ?: 0f
                val netUp = stats?.netUpMbps ?: 0f
                val netCeiling = remember(downHistory.size, upHistory.size, netDown, netUp) {
                    val rawMax = max(downHistory.maxOrNull() ?: netDown, upHistory.maxOrNull() ?: netUp)
                    when {
                        rawMax <= 1f -> 1f
                        rawMax <= 5f -> 5f
                        rawMax <= 20f -> 20f
                        rawMax <= 50f -> 50f
                        rawMax <= 100f -> 100f
                        rawMax <= 250f -> 250f
                        else -> rawMax * 1.2f
                    }
                }
                val netDownColor by animateColorAsState(
                    targetValue = when {
                        netDown >= 200f -> LoadRed
                        netDown >= 80f -> LoadYellow
                        else -> LoadGreen
                    },
                    animationSpec = tween(420),
                    label = "netDownClr",
                )

                StatsGlassCard(
                    modifier = Modifier
                        .weight(0.94f)
                        .fillMaxHeight(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            StatsGlyphBadge(StatsGlyph.NETWORK, size = 28.dp)
                            Text(
                                text = "Network",
                                color = StatsInk,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = "${netCeiling.roundToInt()}M",
                            color = StatsInkMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }

                    Spacer(Modifier.height(5.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(netDownColor))
                            Text(
                                text = "↓ ${formatMbps(netDown)}",
                                color = StatsInk,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(LoadYellow))
                            Text(
                                text = "↑ ${formatMbps(netUp)}",
                                color = StatsInkSec,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                    }

                    Spacer(Modifier.height(5.dp))

                    SmoothDynamicSparkline(
                        primary = downHistory,
                        primaryColor = netDownColor,
                        secondary = upHistory,
                        secondaryColor = LoadYellow,
                        ceiling = netCeiling,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }

                // DISK READ / WRITE CARD (Right beside Network with matching dual graph!)
                val diskRead = stats?.diskReadMbps ?: 0f
                val diskWrite = stats?.diskWriteMbps ?: 0f
                val diskCeiling = remember(diskReadHistory.size, diskWriteHistory.size, diskRead, diskWrite) {
                    val rawMax = max(
                        diskReadHistory.maxOrNull() ?: diskRead,
                        diskWriteHistory.maxOrNull() ?: diskWrite,
                    )
                    when {
                        rawMax <= 1f -> 1f
                        rawMax <= 10f -> 10f
                        rawMax <= 50f -> 50f
                        rawMax <= 150f -> 150f
                        rawMax <= 500f -> 500f
                        else -> rawMax * 1.2f
                    }
                }
                val diskReadColor by animateColorAsState(
                    targetValue = when {
                        diskRead >= 400f -> LoadRed
                        diskRead >= 120f -> LoadYellow
                        else -> LoadGreen
                    },
                    animationSpec = tween(420),
                    label = "diskReadClr",
                )

                StatsGlassCard(
                    modifier = Modifier
                        .weight(0.94f)
                        .fillMaxHeight(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            StatsGlyphBadge(StatsGlyph.DISK, size = 28.dp)
                            Text(
                                text = "Disk I/O",
                                color = StatsInk,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = "${diskCeiling.roundToInt()}MB/s",
                            color = StatsInkMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }

                    Spacer(Modifier.height(5.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(diskReadColor))
                            Text(
                                text = "R ${formatMBps(diskRead)}",
                                color = StatsInk,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(LoadYellow))
                            Text(
                                text = "W ${formatMBps(diskWrite)}",
                                color = StatsInkSec,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                    }

                    Spacer(Modifier.height(5.dp))

                    SmoothDynamicSparkline(
                        primary = diskReadHistory,
                        primaryColor = diskReadColor,
                        secondary = diskWriteHistory,
                        secondaryColor = LoadYellow,
                        ceiling = diskCeiling,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )

                    val drives = stats?.drives.orEmpty()
                    if (drives.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        val hasMultiDrives = drives.size >= 2
                        val drivePagerState = rememberPagerState(
                            initialPage = 0,
                            pageCount = { drives.size },
                        )
                        LaunchedEffect(drives.size) {
                            if (drivePagerState.currentPage >= drives.size) {
                                drivePagerState.scrollToPage(0)
                            }
                        }

                        HorizontalPager(
                            state = drivePagerState,
                            userScrollEnabled = hasMultiDrives,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    enabled = hasMultiDrives,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    val next = (drivePagerState.currentPage + 1) % drives.size
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch { drivePagerState.animateScrollToPage(next) }
                                },
                        ) { dIdx ->
                            val drv = drives[dIdx]
                            val used = drv.usedGb.coerceAtLeast(0f)
                            val total = drv.totalGb.coerceAtLeast(0.1f)
                            val frac = (used / total).coerceIn(0f, 1f)
                            val pct = (frac * 100f).roundToInt()
                            val barColor = when {
                                pct >= 90 -> LoadRed
                                pct >= 75 -> LoadYellow
                                else -> LoadGreen
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = drv.letter,
                                            color = StatsInk,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.0f / %.0f GB", used, total),
                                            color = StatsInkSec,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                            maxLines = 1,
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (hasMultiDrives) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                for (dotIdx in drives.indices) {
                                                    val active = drivePagerState.currentPage == dotIdx
                                                    Box(
                                                        modifier = Modifier
                                                            .width(if (active) 10.dp else 4.dp)
                                                            .height(4.dp)
                                                            .clip(CircleShape)
                                                            .background(if (active) StatsInk else StatsInkMuted),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "$pct%",
                                            color = StatsInkMuted,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.5.dp)
                                        .clip(CircleShape)
                                        .background(StatsTrack),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(frac.coerceAtLeast(0.02f))
                                            .clip(CircleShape)
                                            .background(barColor),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Minimal offline badge only when disconnected
        if (!ui.isConnected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(CircleShape)
                    .background(Color(0xE6000000))
                    .border(0.8.dp, Color(0x33FFFFFF), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "PC OFFLINE",
                    color = StatsInkSec,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.1.sp,
                )
            }
        }

        // ===== ON-DEMAND TOP 3 PROCESSES MINI-POPUP (CPU / MEMORY) =====
        AnimatedVisibility(
            visible = activeProcMetric != null,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
        ) {
            val metric = activeProcMetric ?: "cpu"
            val isReady = ui.topProcessesMetric.equals(metric, ignoreCase = true) && ui.topProcesses.isNotEmpty()
            val items = if (isReady) ui.topProcesses.take(3) else emptyList()
            val title = if (metric == "ram") "Top Memory Processes" else "Top CPU Processes"

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xC8000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { activeProcMetric = null },
                    )
                    .padding(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(StatsSheetBg)
                        .border(0.9.dp, Color(0x33FFFFFF), RoundedCornerShape(22.dp))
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
                        Text(
                            text = title,
                            color = StatsInk,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(0x16FFFFFF))
                                .clickable { activeProcMetric = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("×", color = StatsInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (!isReady) {
                        Text(
                            text = "Sampling active processes…",
                            color = StatsInkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    } else {
                        val maxVal = (items.maxOfOrNull { it.value } ?: 1f).coerceAtLeast(1f)
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            items.forEachIndexed { idx, proc ->
                                val barFrac = (proc.value / maxVal).coerceIn(0.08f, 1f)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${idx + 1}. ${proc.name}",
                                            color = StatsInk,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = proc.display,
                                            color = StatsInkSec,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(CircleShape)
                                            .background(StatsTrack),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(barFrac)
                                                .clip(CircleShape)
                                                .background(StatsInk),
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
}

private fun appendSample(list: MutableList<Float>, value: Float) {
    list.add(value)
    while (list.size > MAX_HISTORY_SAMPLES) {
        list.removeAt(0)
    }
}

private fun formatMbps(mbps: Float): String {
    val safe = mbps.coerceAtLeast(0f)
    return when {
        safe < 0.01f -> "0K"
        safe < 1f -> String.format(Locale.US, "%.0fK", safe * 1000f)
        safe < 10f -> String.format(Locale.US, "%.1fM", safe)
        else -> String.format(Locale.US, "%.0fM", safe)
    }
}

private fun formatMBps(mbps: Float): String {
    val safe = mbps.coerceAtLeast(0f)
    return when {
        safe < 0.01f -> "0 KB/s"
        safe < 1f -> String.format(Locale.US, "%.0f KB/s", safe * 1024f)
        safe < 10f -> String.format(Locale.US, "%.1f MB/s", safe)
        else -> String.format(Locale.US, "%.0f MB/s", safe)
    }
}

/**
 * Pure obsidian glass card with directional specular hairline border (zero colored tint).
 */
@Composable
private fun StatsGlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val borderBrush = remember {
        Brush.verticalGradient(
            colors = listOf(StatsTileBorderTop, StatsTileBorderBottom),
        )
    }
    Column(
        modifier = modifier
            .clip(shape)
            .background(StatsTile)
            .border(0.85.dp, borderBrush, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                } else Modifier
            )
            .padding(horizontal = 13.dp, vertical = 11.dp),
        content = content,
    )
}

@Composable
private fun StatsMonoPill(text: String) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0x14FFFFFF))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = StatsInkSec,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

@Composable
private fun DynamicRingGauge(
    pct: Float,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = pct.coerceIn(0f, 100f)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
            val strokePx = 6.5.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = StatsTrack,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            drawArc(
                color = accent.copy(alpha = 0.20f),
                startAngle = -90f,
                sweepAngle = (clamped / 100f) * 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx + 4.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = (clamped / 100f) * 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${clamped.roundToInt()}%",
                color = StatsInk,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            Text(
                text = "USED",
                color = StatsInkMuted,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
            )
        }
    }
}

@Composable
private fun SmoothDynamicSparkline(
    primary: List<Float>,
    primaryColor: Color,
    secondary: List<Float>?,
    secondaryColor: Color?,
    ceiling: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val gridDash = PathEffect.dashPathEffect(floatArrayOf(4f, 6f), 0f)
        for (frac in listOf(0.25f, 0.5f, 0.75f)) {
            val y = h * frac
            drawLine(
                color = StatsGridLine,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
                pathEffect = gridDash,
            )
        }
        drawLine(
            color = Color(0x26FFFFFF),
            start = Offset(0f, h - 0.8f),
            end = Offset(w, h - 0.8f),
            strokeWidth = 1f,
        )

        val safeCeiling = ceiling.coerceAtLeast(1f)
        val padTop = 6f
        val padBottom = 4f
        val usableH = (h - padTop - padBottom).coerceAtLeast(2f)

        fun buildSmoothPaths(points: List<Float>): Triple<Path, Path, Offset>? {
            if (points.isEmpty()) return null
            val pts = if (points.size == 1) listOf(points[0], points[0]) else points
            val stepX = w / (pts.size - 1).coerceAtLeast(1)
            val coords = pts.mapIndexed { idx, v ->
                val x = idx * stepX
                val norm = (v / safeCeiling).coerceIn(0f, 1f)
                val y = padTop + usableH * (1f - norm)
                Offset(x, y)
            }
            val line = Path().apply {
                moveTo(coords[0].x, coords[0].y)
                for (i in 0 until coords.size - 1) {
                    val p0 = coords[i]
                    val p1 = coords[i + 1]
                    val cx = (p0.x + p1.x) * 0.5f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }
            val fill = Path().apply {
                addPath(line)
                lineTo(coords.last().x, h)
                lineTo(coords.first().x, h)
                close()
            }
            return Triple(line, fill, coords.last())
        }

        if (!secondary.isNullOrEmpty() && secondaryColor != null) {
            buildSmoothPaths(secondary)?.let { (secLine, secFill, secLast) ->
                drawPath(
                    path = secFill,
                    brush = Brush.verticalGradient(
                        colors = listOf(secondaryColor.copy(alpha = 0.16f), Color.Transparent),
                    ),
                )
                drawPath(
                    path = secLine,
                    color = secondaryColor.copy(alpha = 0.90f),
                    style = Stroke(
                        width = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f), 0f),
                    ),
                )
                drawCircle(color = secondaryColor.copy(alpha = 0.35f), radius = 4.5.dp.toPx(), center = secLast)
                drawCircle(color = secondaryColor, radius = 2.4.dp.toPx(), center = secLast)
            }
        }

        buildSmoothPaths(primary)?.let { (priLine, priFill, priLast) ->
            drawPath(
                path = priFill,
                brush = Brush.verticalGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.36f), primaryColor.copy(alpha = 0.02f)),
                ),
            )
            drawPath(
                path = priLine,
                color = primaryColor.copy(alpha = 0.26f),
                style = Stroke(
                    width = 5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawPath(
                path = priLine,
                color = primaryColor,
                style = Stroke(
                    width = 2.3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawCircle(color = primaryColor.copy(alpha = 0.35f), radius = 6.5.dp.toPx(), center = priLast)
            drawCircle(color = primaryColor, radius = 3.dp.toPx(), center = priLast)
            drawCircle(color = StatsInk, radius = 1.2.dp.toPx(), center = priLast)
        }
    }
}

private enum class StatsGlyph { CPU, GPU, RAM, NETWORK, DISK }

@Composable
private fun StatsGlyphBadge(
    glyph: StatsGlyph,
    size: Dp = 30.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0x14FFFFFF)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(15.dp)) {
            val w = this.size.width
            val h = this.size.height
            val sw = 1.55.dp.toPx()
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (glyph) {
                StatsGlyph.CPU -> {
                    drawRoundRect(
                        color = StatsInk,
                        topLeft = Offset(w * 0.24f, h * 0.24f),
                        size = Size(w * 0.52f, h * 0.52f),
                        cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
                        style = stroke,
                    )
                    drawRoundRect(
                        color = StatsInk,
                        topLeft = Offset(w * 0.40f, h * 0.40f),
                        size = Size(w * 0.20f, h * 0.20f),
                        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
                    )
                    for (t in listOf(0.38f, 0.62f)) {
                        drawLine(StatsInk, Offset(w * t, h * 0.06f), Offset(w * t, h * 0.22f), sw, StrokeCap.Round)
                        drawLine(StatsInk, Offset(w * t, h * 0.78f), Offset(w * t, h * 0.94f), sw, StrokeCap.Round)
                        drawLine(StatsInk, Offset(w * 0.06f, h * t), Offset(w * 0.22f, h * t), sw, StrokeCap.Round)
                        drawLine(StatsInk, Offset(w * 0.78f, h * t), Offset(w * 0.94f, h * t), sw, StrokeCap.Round)
                    }
                }
                StatsGlyph.GPU -> {
                    drawRoundRect(
                        color = StatsInk,
                        topLeft = Offset(w * 0.10f, h * 0.24f),
                        size = Size(w * 0.80f, h * 0.52f),
                        cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                        style = stroke,
                    )
                    drawCircle(StatsInk, radius = w * 0.13f, center = Offset(w * 0.36f, h * 0.50f), style = stroke)
                    drawCircle(StatsInk, radius = w * 0.13f, center = Offset(w * 0.68f, h * 0.50f), style = stroke)
                }
                StatsGlyph.RAM -> {
                    drawRoundRect(
                        color = StatsInk,
                        topLeft = Offset(w * 0.10f, h * 0.26f),
                        size = Size(w * 0.80f, h * 0.40f),
                        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                        style = stroke,
                    )
                    for (x in listOf(0.24f, 0.42f, 0.60f, 0.76f)) {
                        drawLine(StatsInk, Offset(w * x, h * 0.68f), Offset(w * x, h * 0.84f), sw, StrokeCap.Round)
                    }
                }
                StatsGlyph.NETWORK -> {
                    drawLine(StatsInk, Offset(w * 0.32f, h * 0.16f), Offset(w * 0.32f, h * 0.82f), sw, StrokeCap.Round)
                    drawLine(StatsInk, Offset(w * 0.16f, h * 0.64f), Offset(w * 0.32f, h * 0.82f), sw, StrokeCap.Round)
                    drawLine(StatsInk, Offset(w * 0.48f, h * 0.64f), Offset(w * 0.32f, h * 0.82f), sw, StrokeCap.Round)
                    drawLine(StatsInkSec, Offset(w * 0.68f, h * 0.84f), Offset(w * 0.68f, h * 0.18f), sw, StrokeCap.Round)
                    drawLine(StatsInkSec, Offset(w * 0.52f, h * 0.36f), Offset(w * 0.68f, h * 0.18f), sw, StrokeCap.Round)
                    drawLine(StatsInkSec, Offset(w * 0.84f, h * 0.36f), Offset(w * 0.68f, h * 0.18f), sw, StrokeCap.Round)
                }
                StatsGlyph.DISK -> {
                    // Sleek NVMe / drive enclosure with status LED
                    drawRoundRect(
                        color = StatsInk,
                        topLeft = Offset(w * 0.12f, h * 0.20f),
                        size = Size(w * 0.76f, h * 0.60f),
                        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                        style = stroke,
                    )
                    drawLine(StatsInk, Offset(w * 0.14f, h * 0.58f), Offset(w * 0.86f, h * 0.58f), sw * 0.85f)
                    drawCircle(StatsInk, radius = w * 0.06f, center = Offset(w * 0.72f, h * 0.69f))
                    drawLine(StatsInk, Offset(w * 0.26f, h * 0.69f), Offset(w * 0.52f, h * 0.69f), sw, StrokeCap.Round)
                }
            }
        }
    }
}
