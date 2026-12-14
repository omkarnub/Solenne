package com.solenne.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// =========================================================================
// MONOCHROME DESIGN TOKENS (Matte Obsidian + Warm Cream Ink)
// =========================================================================
private val MonoBg = Color(0xFF060607)
private val MonoCard = Color(0xFF111214)
private val MonoCardRaised = Color(0xFF191B1F)
private val MonoInk = Color(0xFFF4EFE6)
private val MonoInkSec = Color(0xB3F4EFE6)
private val MonoInkMuted = Color(0x70F4EFE6)
private val MonoBorder = Color(0x22F4EFE6)
private val MonoBorderStrong = Color(0x48F4EFE6)

enum class SolennePage(val id: String, val label: String, val subtitle: String) {
    MUSIC("music", "Music", "Now Playing & synced lyrics"),
    CLOCK("clock", "Faces", "Custom lock-screen faces & widgets"),
    DECK("deck", "Deck", "Monochrome touch macro deck"),
    STATS("stats", "PC Stats", "CPU, GPU, RAM, thermals & power"),
    MIXER("mixer", "Mixer", "Master, mic & per-app volumes"),
    DISPLAY("display", "Displays", "Multi-monitor mode switcher"),
    NETWORK("network", "Network", "Live Mbps & drive storage"),
    FOCUS("focus", "Focus", "Pomodoro countdown timer"),
    CLIPBOARD("clipboard", "Clipboard", "2-way clipboard & scratchpad"),
    WINDOWS("windows", "Windows", "Open apps switcher"),
    NUMPAD("numpad", "Numpad", "Quick monochrome keypad"),
    NOTIFICATIONS("notifications", "Activity", "PC events & alerts feed");

    companion object {
        val DEFAULT_CSV: String = entries.joinToString(",") { it.id }

        fun fromId(id: String): SolennePage? = entries.firstOrNull { it.id == id.trim() }

        fun parseEnabled(raw: String): List<SolennePage> {
            val parsed = raw.split(",")
                .mapNotNull { fromId(it) }
                .distinct()
            return if (parsed.isEmpty()) listOf(MUSIC) else parsed
        }
    }
}

@Composable
private fun MonoPageShell(
    title: String,
    subtitle: String,
    isLandscape: Boolean,
    isConnected: Boolean,
    onOpenSettings: () -> Unit,
    headerEnd: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MonoBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(
                start = if (isLandscape) 26.dp else 18.dp,
                end = if (isLandscape) 26.dp else 18.dp,
                top = 14.dp,
                bottom = 44.dp,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MonoInk,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
                Text(
                    text = if (isConnected) subtitle else "PC disconnected",
                    color = MonoInkMuted,
                    fontSize = 11.5.sp,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                headerEnd()
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MonoCard)
                        .border(0.8.dp, MonoBorder, CircleShape)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SolenneIcons.Settings,
                        contentDescription = "Settings",
                        tint = MonoInkSec,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

// =========================================================================
// PAGE 3: FULL MONOCHROME DECK
// =========================================================================
@Composable
fun MonochromeDeckPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onTriggerDeck: (buttonId: String, confirmed: Boolean) -> Unit,
    onSelectProfile: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var selectedPageIdx by remember { mutableIntStateOf(0) }
    var pendingConfirmBtn by remember { mutableStateOf<DeckButtonInfo?>(null) }

    val profiles = ui.deckProfiles
    val activeProfile = profiles.firstOrNull { it.name == ui.deckActiveProfile } ?: profiles.firstOrNull()
    val pages = activeProfile?.pages.orEmpty()
    val safeIdx = selectedPageIdx.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val currentPage = pages.getOrNull(safeIdx)

    LaunchedEffect(ui.deckActiveProfile) { selectedPageIdx = 0 }

    Box(modifier = Modifier.fillMaxSize()) {
        MonoPageShell(
            title = "Deck",
            subtitle = activeProfile?.name ?: "Touch macros",
            isLandscape = isLandscape,
            isConnected = ui.isConnected,
            onOpenSettings = onOpenSettings,
            headerEnd = {
                if (profiles.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        profiles.forEach { prof ->
                            val active = prof.name == activeProfile?.name
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) MonoInk else MonoCard)
                                    .border(0.8.dp, if (active) MonoInk else MonoBorder, CircleShape)
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectProfile(prof.name)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = prof.name,
                                    color = if (active) MonoBg else MonoInkSec,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            },
        ) {
            if (pages.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pages.forEachIndexed { idx, pg ->
                        val active = idx == safeIdx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) MonoCardRaised else Color.Transparent)
                                .border(0.8.dp, if (active) MonoBorderStrong else MonoBorder, RoundedCornerShape(8.dp))
                                .clickable { selectedPageIdx = idx }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = pg.name.ifBlank { "Page ${idx + 1}" },
                                color = if (active) MonoInk else MonoInkMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }

            val buttons = currentPage?.buttons.orEmpty()
            if (buttons.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (ui.isConnected) "No Deck buttons yet — add them in Solenne PC → Deck"
                        else "Connect to PC to sync your monochrome Deck",
                        color = MonoInkMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val cols = if (isLandscape) 4 else 2
                val rows = remember(buttons, cols) {
                    val built = mutableListOf<List<Pair<DeckButtonInfo, Int>>>()
                    var row = mutableListOf<Pair<DeckButtonInfo, Int>>()
                    var used = 0
                    for (btn in buttons) {
                        val span = if (btn.size == "2x1" && cols >= 2) 2 else 1
                        if (used + span > cols) {
                            if (row.isNotEmpty()) built.add(row)
                            row = mutableListOf()
                            used = 0
                        }
                        row.add(btn to span)
                        used += span
                        if (used >= cols) {
                            built.add(row)
                            row = mutableListOf()
                            used = 0
                        }
                    }
                    if (row.isNotEmpty()) built.add(row)
                    built
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rows.forEach { rowItems ->
                        val rowUsed = rowItems.sumOf { it.second }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { (btn, span) ->
                                val tag = when (btn.action.lowercase()) {
                                    "mute_audio", "volume_set", "volume_up", "volume_down" -> "AUDIO"
                                    "mic_mute" -> "MIC"
                                    "open_website" -> "WEB"
                                    "open_app" -> "APP"
                                    "open_folder" -> "FOLDER"
                                    "custom_command" -> "CMD"
                                    "custom_webhook" -> "HOOK"
                                    "lock", "sleep", "shutdown", "restart" -> "POWER"
                                    else -> "ACTION"
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(span.toFloat())
                                        .height(if (isLandscape) 82.dp else 88.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MonoCard)
                                        .border(0.8.dp, MonoBorder, RoundedCornerShape(14.dp))
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val needsConfirm = (btn.action == "shutdown" || btn.action == "restart") && ui.deckConfirmPower
                                            if (needsConfirm) pendingConfirmBtn = btn
                                            else onTriggerDeck(btn.id, false)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = tag,
                                        color = MonoInkMuted,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.2.sp,
                                    )
                                    Text(
                                        text = btn.name,
                                        color = MonoInk,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (rowUsed < cols) {
                                Spacer(Modifier.weight((cols - rowUsed).toFloat()))
                            }
                        }
                    }
                }
            }
        }

        val confirmBtn = pendingConfirmBtn
        if (confirmBtn != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xBB000000))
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
                        .clip(RoundedCornerShape(16.dp))
                        .background(MonoCardRaised)
                        .border(0.9.dp, MonoBorderStrong, RoundedCornerShape(16.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Confirm ${confirmBtn.name}?",
                        color = MonoInk,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "This will immediately ${confirmBtn.action} your PC.",
                        color = MonoInkMuted,
                        fontSize = 13.sp,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { pendingConfirmBtn = null }) {
                            Text("Cancel", color = MonoInkMuted)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val id = confirmBtn.id
                                pendingConfirmBtn = null
                                onTriggerDeck(id, true)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MonoInk, contentColor = MonoBg),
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
// PAGE 4: PC STATS (CPU, GPU, RAM GRAPHS + THERMALS & POWER)
// =========================================================================
@Composable
fun PcStatsPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onOpenSettings: () -> Unit,
) {
    val st = ui.systemStats
    MonoPageShell(
        title = "PC Stats",
        subtitle = st?.gpuName?.ifBlank { "Live system telemetry" } ?: "CPU · GPU · RAM · Thermals",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatGraphCard(
                        label = "CPU",
                        valueText = "${st?.cpuPct?.roundToInt() ?: 0}%",
                        subText = st?.cpuTempC?.let { "${it.roundToInt()}°C" } ?: "System",
                        points = ui.cpuHistory,
                        maxVal = 100f,
                        modifier = Modifier.weight(1f).height(132.dp),
                    )
                    StatGraphCard(
                        label = "GPU",
                        valueText = "${st?.gpuPct?.roundToInt() ?: 0}%",
                        subText = st?.gpuTempC?.let { "${it.roundToInt()}°C" } ?: "Load",
                        points = ui.gpuHistory,
                        maxVal = 100f,
                        modifier = Modifier.weight(1f).height(132.dp),
                    )
                    StatGraphCard(
                        label = "RAM",
                        valueText = "${st?.ramPct?.roundToInt() ?: 0}%",
                        subText = if (st != null && st.ramTotalGb > 0f)
                            String.format(Locale.US, "%.1f / %.0f GB", st.ramUsedGb, st.ramTotalGb)
                        else "Memory",
                        points = ui.ramHistory,
                        maxVal = 100f,
                        modifier = Modifier.weight(1f).height(132.dp),
                    )
                }
            } else {
                StatGraphCard(
                    label = "CPU",
                    valueText = "${st?.cpuPct?.roundToInt() ?: 0}%",
                    subText = st?.cpuTempC?.let { "${it.roundToInt()}°C" } ?: "System",
                    points = ui.cpuHistory,
                    maxVal = 100f,
                    modifier = Modifier.fillMaxWidth().height(112.dp),
                )
                StatGraphCard(
                    label = "GPU",
                    valueText = "${st?.gpuPct?.roundToInt() ?: 0}%",
                    subText = st?.gpuTempC?.let { "${it.roundToInt()}°C" } ?: "Load",
                    points = ui.gpuHistory,
                    maxVal = 100f,
                    modifier = Modifier.fillMaxWidth().height(112.dp),
                )
                StatGraphCard(
                    label = "RAM",
                    valueText = "${st?.ramPct?.roundToInt() ?: 0}%",
                    subText = if (st != null && st.ramTotalGb > 0f)
                        String.format(Locale.US, "%.1f / %.0f GB", st.ramUsedGb, st.ramTotalGb)
                    else "Memory",
                    points = ui.ramHistory,
                    maxVal = 100f,
                    modifier = Modifier.fillMaxWidth().height(112.dp),
                )
            }

            // Thermals & Power readout row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MonoCard)
                    .border(0.8.dp, MonoBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricCell(
                    label = "GPU TEMP",
                    value = st?.gpuTempC?.let { "${it.roundToInt()}°C" } ?: "—",
                )
                MetricCell(
                    label = "GPU POWER",
                    value = st?.gpuPowerW?.let { String.format(Locale.US, "%.0f W", it) } ?: "—",
                )
                MetricCell(
                    label = "VRAM",
                    value = if (st != null && st.gpuVramTotalMb > 0f)
                        String.format(Locale.US, "%.1f / %.0f GB", st.gpuVramUsedMb / 1024f, st.gpuVramTotalMb / 1024f)
                    else "—",
                )
                MetricCell(
                    label = "DISPLAYS",
                    value = "${st?.monitors?.size ?: 0}",
                )
            }
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String) {
    Column {
        Text(label, color = MonoInkMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = MonoInk,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun StatGraphCard(
    label: String,
    valueText: String,
    subText: String,
    points: List<Float>,
    maxVal: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MonoCard)
            .border(0.8.dp, MonoBorder, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column {
                Text(label, color = MonoInkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                Text(subText, color = MonoInkMuted, fontSize = 10.5.sp)
            }
            Text(
                text = valueText,
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = MonoInk,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(6.dp))
        MonoSparkline(
            points = points,
            maxVal = maxVal,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}

@Composable
private fun MonoSparkline(
    points: List<Float>,
    maxVal: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas

        // Subtle baseline grid
        drawLine(
            color = Color(0x18F4EFE6),
            start = Offset(0f, h * 0.5f),
            end = Offset(w, h * 0.5f),
            strokeWidth = 1f,
        )
        drawLine(
            color = Color(0x22F4EFE6),
            start = Offset(0f, h - 1f),
            end = Offset(w, h - 1f),
            strokeWidth = 1f,
        )

        val safePts = if (points.size >= 2) points else listOf(0f, points.firstOrNull() ?: 0f)
        val ceiling = maxVal.coerceAtLeast(1f)
        val stepX = w / (safePts.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()
        safePts.forEachIndexed { idx, v ->
            val x = idx * stepX
            val norm = (v / ceiling).coerceIn(0f, 1f)
            val y = h - (norm * (h - 6f)) - 3f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0x38F4EFE6), Color(0x02F4EFE6)),
            ),
        )
        drawPath(
            path = linePath,
            color = MonoInk,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

// =========================================================================
// PAGE 5: MONOCHROME AUDIO MIXER
// =========================================================================
@Composable
fun MonochromeMixerPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onSetMasterVolume: (Int) -> Unit,
    onToggleMasterMute: () -> Unit,
    onToggleMicMute: () -> Unit,
    onSetAppVolume: (String, Int) -> Unit,
    onToggleAppMute: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    MonoPageShell(
        title = "Audio Mixer",
        subtitle = "${ui.audioSessions.size} active app streams",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
        headerEnd = {
            MonoPillBtn(
                label = if (ui.isMuted) "Unmute PC" else "Mute PC",
                inverted = ui.isMuted,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMasterMute()
                },
            )
            MonoPillBtn(
                label = "Mic Mute",
                inverted = false,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMicMute()
                },
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // Master slider row
            var masterVal by remember(ui.volume) { mutableFloatStateOf(ui.volume.toFloat()) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MonoCardRaised)
                    .border(0.8.dp, MonoBorderStrong, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Master",
                    color = MonoInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(86.dp),
                )
                Slider(
                    value = masterVal,
                    onValueChange = { masterVal = it },
                    onValueChangeFinished = { onSetMasterVolume(masterVal.roundToInt().coerceIn(0, 100)) },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = MonoInk,
                        activeTrackColor = MonoInk,
                        inactiveTrackColor = Color(0x2AF4EFE6),
                    ),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (ui.isMuted) "Muted" else "${masterVal.roundToInt()}%",
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = MonoInkSec,
                    fontSize = 12.sp,
                    modifier = Modifier.width(42.dp),
                )
            }

            if (ui.audioSessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MonoCard)
                        .border(0.8.dp, MonoBorder, RoundedCornerShape(14.dp))
                        .padding(18.dp),
                ) {
                    Text(
                        text = "No active app audio streams on PC right now.",
                        color = MonoInkMuted,
                        fontSize = 12.5.sp,
                    )
                }
            } else {
                ui.audioSessions.forEach { app ->
                    var appVal by remember(app.id, app.volume) { mutableFloatStateOf(app.volume.toFloat()) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MonoCard)
                            .border(0.8.dp, MonoBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MonoPillBtn(
                            label = if (app.muted) "OFF" else "ON",
                            inverted = app.muted,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleAppMute(app.id)
                            },
                        )
                        Text(
                            text = app.name,
                            color = if (app.muted) MonoInkMuted else MonoInk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(88.dp),
                        )
                        Slider(
                            value = appVal,
                            onValueChange = { appVal = it },
                            onValueChangeFinished = { onSetAppVolume(app.id, appVal.roundToInt().coerceIn(0, 100)) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = if (app.muted) MonoInkMuted else MonoInk,
                                activeTrackColor = if (app.muted) MonoInkMuted else MonoInk,
                                inactiveTrackColor = Color(0x24F4EFE6),
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (app.muted) "Muted" else "${appVal.roundToInt()}%",
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = MonoInkMuted,
                            fontSize = 11.5.sp,
                            modifier = Modifier.width(42.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonoPillBtn(label: String, inverted: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (inverted) MonoInk else MonoCard)
            .border(0.8.dp, if (inverted) MonoInk else MonoBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = if (inverted) MonoBg else MonoInkSec,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

// =========================================================================
// PAGE 6: MULTI-MONITOR DISPLAY SWITCHER
// =========================================================================
@Composable
fun DisplaySwitcherPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onSwitchDisplay: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var lastMode by remember { mutableStateOf("") }
    val monitors = ui.systemStats?.monitors.orEmpty()

    MonoPageShell(
        title = "Displays",
        subtitle = if (monitors.isNotEmpty()) "${monitors.size} monitor(s) detected" else "Multi-monitor projection",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val modes = listOf(
                Triple("internal", "Monitor 1 Only", "PC screen only"),
                Triple("external", "Monitor 2 Only", "Second screen only"),
                Triple("extend", "Extend", "Span across both displays"),
                Triple("clone", "Duplicate", "Mirror both displays"),
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                modes.take(2).forEach { (key, title, desc) ->
                    DisplayModeTile(
                        title = title,
                        desc = desc,
                        active = lastMode == key,
                        modifier = Modifier.weight(1f).height(94.dp),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            lastMode = key
                            onSwitchDisplay(key)
                        },
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                modes.drop(2).forEach { (key, title, desc) ->
                    DisplayModeTile(
                        title = title,
                        desc = desc,
                        active = lastMode == key,
                        modifier = Modifier.weight(1f).height(94.dp),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            lastMode = key
                            onSwitchDisplay(key)
                        },
                    )
                }
            }

            if (monitors.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    monitors.forEachIndexed { idx, mon ->
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MonoCard)
                                .border(0.8.dp, MonoBorder, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Display ${idx + 1}${if (mon.primary) " · Primary" else ""}",
                                color = MonoInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${mon.width} × ${mon.height}",
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                color = MonoInkMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DisplayModeTile(
    title: String,
    desc: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) MonoInk else MonoCard)
            .border(0.9.dp, if (active) MonoInk else MonoBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            color = if (active) MonoBg else MonoInk,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = desc,
            color = if (active) MonoBg.copy(alpha = 0.72f) else MonoInkMuted,
            fontSize = 11.5.sp,
        )
    }
}

// =========================================================================
// PAGE 7: NETWORK & DISK
// =========================================================================
@Composable
fun NetworkDiskPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onOpenSettings: () -> Unit,
) {
    val st = ui.systemStats
    val maxNet = ((ui.netDownHistory + ui.netUpHistory).maxOrNull() ?: 10f).coerceAtLeast(10f)

    MonoPageShell(
        title = "Network & Disk",
        subtitle = "Live throughput & local drives",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatGraphCard(
                    label = "DOWNLOAD",
                    valueText = String.format(Locale.US, "%.1f", st?.netDownMbps ?: 0f),
                    subText = "Mbps",
                    points = ui.netDownHistory,
                    maxVal = maxNet,
                    modifier = Modifier.weight(1f).height(118.dp),
                )
                StatGraphCard(
                    label = "UPLOAD",
                    valueText = String.format(Locale.US, "%.1f", st?.netUpMbps ?: 0f),
                    subText = "Mbps",
                    points = ui.netUpHistory,
                    maxVal = maxNet,
                    modifier = Modifier.weight(1f).height(118.dp),
                )
            }

            val drives = st?.drives.orEmpty()
            drives.forEach { d ->
                val pct = if (d.totalGb > 0f) (d.usedGb / d.totalGb).coerceIn(0f, 1f) else 0f
                val freeGb = (d.totalGb - d.usedGb).coerceAtLeast(0f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MonoCard)
                        .border(0.8.dp, MonoBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${d.letter} ${d.label}".trim(),
                            color = MonoInk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = String.format(Locale.US, "%.0f GB free / %.0f GB", freeGb, d.totalGb),
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = MonoInkMuted,
                            fontSize = 11.5.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color(0x22F4EFE6)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(pct)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(MonoInk),
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// PAGE 8: FOCUS / POMODORO TIMER
// =========================================================================
@Composable
fun FocusPomodoroPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onSelectStudyProfile: () -> Unit,
    onPauseMusic: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var presetMinutes by remember { mutableIntStateOf(25) }
    var remainingSec by remember { mutableIntStateOf(25 * 60) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(running, remainingSec) {
        SolenneFocusTimerStore.running = running
        SolenneFocusTimerStore.remainingSec = remainingSec
    }

    LaunchedEffect(running) {
        while (running && remainingSec > 0) {
            delay(1_000L)
            remainingSec = (remainingSec - 1).coerceAtLeast(0)
            SolenneFocusTimerStore.remainingSec = remainingSec
            if (remainingSec == 0) {
                running = false
                SolenneFocusTimerStore.running = false
                if (ui.playback.state == "playing") onPauseMusic()
            }
        }
    }

    val mins = remainingSec / 60
    val secs = remainingSec % 60

    MonoPageShell(
        title = "Focus",
        subtitle = if (running) "Session active" else "Monochrome Pomodoro timer",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
        headerEnd = {
            listOf(15, 25, 50, 5).forEach { m ->
                MonoPillBtn(
                    label = "${m}m",
                    inverted = presetMinutes == m,
                    onClick = {
                        running = false
                        presetMinutes = m
                        remainingSec = m * 60
                    },
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = String.format(Locale.US, "%02d:%02d", mins, secs),
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = MonoInk,
                fontSize = if (isLandscape) 94.sp else 74.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-2.5).sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (!running && remainingSec == 0) remainingSec = presetMinutes * 60
                        running = !running
                        if (running && ui.isConnected) onSelectStudyProfile()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MonoInk, contentColor = MonoBg),
                    shape = CircleShape,
                ) {
                    Text(
                        text = if (running) "Pause" else "Start Focus",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                }
                OutlinedButton(
                    onClick = {
                        running = false
                        remainingSec = presetMinutes * 60
                    },
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(0.9.dp, MonoBorderStrong),
                ) {
                    Text("Reset", color = MonoInkSec)
                }
            }
        }
    }
}

// =========================================================================
// PAGE 9: 2-WAY CLIPBOARD & SCRATCHPAD
// =========================================================================
@Composable
fun ClipboardScratchpadPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    initialNote: String,
    onSaveNote: (String) -> Unit,
    onSendClipboardToPc: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var noteText by remember(initialNote) { mutableStateOf(initialNote) }
    var statusMsg by remember { mutableStateOf("") }

    MonoPageShell(
        title = "Clipboard",
        subtitle = statusMsg.ifBlank { "2-way PC ↔ Phone clipboard & scratchpad" },
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
        headerEnd = {
            MonoPillBtn(
                label = "Send Phone → PC",
                inverted = true,
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (text.isNotBlank()) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSendClipboardToPc(text)
                        statusMsg = "Sent to PC clipboard"
                    } else {
                        statusMsg = "Phone clipboard is empty"
                    }
                },
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Scratchpad
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MonoCard)
                    .border(0.8.dp, MonoBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                Text("SCRATCHPAD", color = MonoInkMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                Spacer(Modifier.height(6.dp))
                BasicTextField(
                    value = noteText,
                    onValueChange = {
                        noteText = it
                        onSaveNote(it)
                    },
                    textStyle = TextStyle(color = MonoInk, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(MonoInk),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    decorationBox = { inner ->
                        if (noteText.isEmpty()) {
                            Text("Tap to jot a quick desk note...", color = MonoInkMuted, fontSize = 13.sp)
                        }
                        inner()
                    },
                )
            }

            // Recent PC clipboard items
            Text("PC CLIPBOARD HISTORY", color = MonoInkMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
            if (ui.clipboardItems.isEmpty()) {
                Text("Copy any text on your PC to see it here.", color = MonoInkMuted, fontSize = 12.5.sp)
            } else {
                ui.clipboardItems.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MonoCard)
                            .border(0.8.dp, MonoBorder, RoundedCornerShape(12.dp))
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Solenne", entry.text))
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                statusMsg = "Copied to phone"
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = entry.text,
                            color = MonoInk,
                            fontSize = 12.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Copy", color = MonoInkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// =========================================================================
// PAGE 10: WINDOW SWITCHER
// =========================================================================
@Composable
fun WindowSwitcherPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onFocusWindow: (Long) -> Unit,
    onCloseWindow: (Long) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    MonoPageShell(
        title = "Windows",
        subtitle = "${ui.openWindows.size} open desktop windows",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
    ) {
        if (ui.openWindows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No open windows detected on PC.", color = MonoInkMuted, fontSize = 13.sp)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ui.openWindows.forEach { win ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(MonoCard)
                            .border(0.8.dp, MonoBorder, RoundedCornerShape(13.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFocusWindow(win.hwnd)
                            }
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = win.title,
                                color = MonoInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (win.process.isNotBlank()) {
                                Text(win.process, color = MonoInkMuted, fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MonoCardRaised)
                                .border(0.8.dp, MonoBorder, CircleShape)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCloseWindow(win.hwnd)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("×", color = MonoInkSec, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// PAGE 11: QUICK NUMPAD
// =========================================================================
@Composable
fun QuickNumpadPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onSendKey: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val keys = listOf(
        listOf("7" to "7", "8" to "8", "9" to "9", "/" to "/"),
        listOf("4" to "4", "5" to "5", "6" to "6", "*" to "*"),
        listOf("1" to "1", "2" to "2", "3" to "3", "-" to "-"),
        listOf("0" to "0", "." to ".", "⌫" to "backspace", "+" to "+"),
        listOf("ESC" to "esc", "TAB" to "tab", "ENTER" to "enter"),
    )

    MonoPageShell(
        title = "Numpad",
        subtitle = "Sends real Windows keystrokes",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            keys.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { (label, code) ->
                        val isEnter = code == "enter"
                        Box(
                            modifier = Modifier
                                .weight(if (isEnter) 2f else 1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (isEnter) MonoInk else MonoCard)
                                .border(0.8.dp, if (isEnter) MonoInk else MonoBorder, RoundedCornerShape(13.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSendKey(code)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (isEnter) MonoBg else MonoInk,
                                fontSize = if (label.length > 2) 13.sp else 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// PAGE 12: NOTIFICATIONS / ACTIVITY FEED
// =========================================================================
@Composable
fun NotificationsPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onOpenSettings: () -> Unit,
) {
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    MonoPageShell(
        title = "Activity",
        subtitle = "PC alerts & live events",
        isLandscape = isLandscape,
        isConnected = ui.isConnected,
        onOpenSettings = onOpenSettings,
    ) {
        if (ui.notifications.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No recent PC notifications.", color = MonoInkMuted, fontSize = 13.sp)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ui.notifications.forEach { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(MonoCard)
                            .border(0.8.dp, MonoBorder, RoundedCornerShape(13.dp))
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(item.title, color = MonoInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = fmt.format(Date(item.tsMs)),
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                color = MonoInkMuted,
                                fontSize = 10.5.sp,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(item.body, color = MonoInkSec, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}


internal object SolenneFocusTimerStore {
    var running by mutableStateOf(false)
    var remainingSec by mutableIntStateOf(0)
}
