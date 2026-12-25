package com.solenne.app

import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import android.graphics.Color as AndroidColor
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class SettingsSection(val title: String, val subtitle: String, val group: String) {
    MUSIC_LOOK("Music & Look", "Layouts, artwork, poster mode & theme", "PAGES"),
    LYRICS("Lyrics", "Typography, sync, alignment & effects", "PAGES"),
    FACES_STANDBY("Faces & StandBy", "Dock Mode, background dim, timeout & PC", "PAGES"),
    SCREENS("Screens", "Show or hide Music, Faces, Deck, Stats, Focus & Numpad", "PAGES"),
    CONTROLS("Controls & Gestures", "Touch gestures, haptics & hardware volume keys", "SYSTEM"),
}

/**
 * PART 1: Full-screen Portrait Home Screen — PC Connection Hero Card (PC SVG, live status,
 * Disconnect/Reconnect & Unpair) + All Full Settings Sections + Floating Dock Mode button.
 */
@Composable
fun SolenneHomeScreen(
    ui: SolenneUiState,
    settings: SolenneSettings,
    currentTrack: TrackInfo? = null,
    onImportLocalLyrics: (String, String) -> LyricsResult? = { _, _ -> null },
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
    onEnterDockMode: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onUnpair: () -> Unit,
    onClearPushedFaces: () -> Unit = {},
    onClearAllCaches: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    var activeSection by remember { mutableStateOf<SettingsSection?>(null) }

    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }

    val pulseTrans = rememberInfiniteTransition(label = "homePulse")
    val livePulse by pulseTrans.animateFloat(
        initialValue = 0.38f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "livePulse",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (activeSection == null) {
                    Text(
                        text = "Solenne",
                        color = Color(0xFFF5F5F7),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.6).sp,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF0C0C0D))
                            .border(0.6.dp, Color(0x14FFFFFF), CircleShape)
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (ui.isConnected) Color(0xFFF5F5F7).copy(alpha = livePulse)
                                    else Color(0x66F5F5F7),
                                ),
                        )
                        Text(
                            text = when {
                                ui.isConnected -> "Connected"
                                ui.isManuallyDisconnected -> "Disconnected"
                                else -> "Offline"
                            },
                            color = if (ui.isConnected) Color(0xFFF5F5F7) else Color(0x99F5F5F7),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FrostedGlassPillButton(onClick = { activeSection = null }) {
                            Text(
                                "← Home",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                        Text(
                            activeSection?.title.orEmpty(),
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.3).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            AnimatedContent(
                targetState = activeSection,
                transitionSpec = {
                    val forward = targetState != null
                    if (forward) {
                        (slideInHorizontally(tween(240, easing = AppleFluidEasing)) { it / 5 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(200, easing = AppleFluidEasing)) { -it / 6 } + fadeOut(tween(150)))
                    } else {
                        (slideInHorizontally(tween(240, easing = AppleFluidEasing)) { -it / 5 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(200, easing = AppleFluidEasing)) { it / 6 } + fadeOut(tween(150)))
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "home_section_nav",
            ) { section ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (section == null) {
                        // ===== PC CONNECTION HERO CARD =====
                        PcConnectionHeroCard(
                            ui = ui,
                            livePulse = livePulse,
                            onDisconnect = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDisconnect()
                            },
                            onReconnect = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReconnect()
                            },
                            onUnpair = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onUnpair()
                            },
                        )

                        // ===== ALL SETTINGS SECTIONS =====
                        val pageItems = SettingsSection.entries.filter { it.group == "PAGES" }
                        val sysItems = SettingsSection.entries.filter { it.group == "SYSTEM" }

                        SettingsSectionHeader("PAGES & APPEARANCE")
                        SettingsGroupCard {
                            pageItems.forEachIndexed { idx, item ->
                                if (idx > 0) SettingsHairline()
                                SettingsNavRow(
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    onClick = { activeSection = item },
                                )
                            }
                        }

                        SettingsSectionHeader("SYSTEM & CONTROLS")
                        SettingsGroupCard {
                            sysItems.forEachIndexed { idx, item ->
                                if (idx > 0) SettingsHairline()
                                SettingsNavRow(
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    onClick = { activeSection = item },
                                )
                            }
                        }

                        // Clearance for floating Dock Mode pill
                        Spacer(Modifier.height(84.dp))
                    } else {
                        when (section) {
                            SettingsSection.MUSIC_LOOK -> LookAndLayoutsTab(settings, onPreview, onCommit)
                            SettingsSection.LYRICS -> LyricsCustomizationTab(settings, currentTrack, onImportLocalLyrics, onPreview, onCommit)
                            SettingsSection.FACES_STANDBY -> StandByAndPcTab(
                                settings = settings,
                                onPreview = onPreview,
                                onCommit = onCommit,
                                onUnpair = onUnpair,
                                onClearPushedFaces = onClearPushedFaces,
                                onClearAllCaches = onClearAllCaches,
                            )
                            SettingsSection.SCREENS -> ScreensSettingsTab(settings, onCommit)
                            SettingsSection.CONTROLS -> ControlsAndGesturesTab(settings, onCommit)
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }
            }
        }

        // ===== FLOATING DOCK MODE BUTTON (Visible on Home root) =====
        AnimatedVisibility(
            visible = activeSection == null,
            enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
        ) {
            PressScaleButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEnterDockMode()
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFFF5F5F7))
                    .border(0.6.dp, Color(0x22000000), CircleShape)
                    .padding(horizontal = 22.dp, vertical = 13.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Canvas(modifier = Modifier.size(18.dp, 13.dp)) {
                        val sw = 1.5.dp.toPx()
                        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
                        val ink = Color(0xFF050506)
                        drawRoundRect(
                            color = ink,
                            topLeft = Offset(sw / 2f, sw / 2f),
                            size = Size(size.width - sw, size.height - sw),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            style = stroke,
                        )
                        drawLine(
                            color = ink,
                            start = Offset(size.width * 0.34f, size.height * 0.78f),
                            end = Offset(size.width * 0.66f, size.height * 0.78f),
                            strokeWidth = sw,
                            cap = StrokeCap.Round,
                        )
                    }
                    Text(
                        text = "Dock Mode",
                        color = Color(0xFF050506),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PcConnectionHeroCard(
    ui: SolenneUiState,
    livePulse: Float,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onUnpair: () -> Unit,
) {
    val stats = ui.systemStats
    val gpuShort = remember(stats?.gpuName) {
        val raw = stats?.gpuName.orEmpty().trim()
        raw.replace(Regex("(?i)^NVIDIA\\s+GeForce\\s+"), "")
            .replace(Regex("(?i)\\s+Laptop\\s+GPU$"), "")
            .trim()
    }
    val hostText = ui.connectedHost.ifBlank { ui.discoveredHost }
    val specsLine = remember(ui.isConnected, gpuShort, stats?.ramTotalGb, stats?.cpuTempC, hostText) {
        if (ui.isConnected) {
            val parts = mutableListOf<String>()
            if (gpuShort.isNotEmpty() && !gpuShort.equals("GPU", ignoreCase = true)) parts.add(gpuShort)
            val ram = stats?.ramTotalGb ?: 0f
            if (ram > 0.5f) parts.add("${ram.roundToInt()} GB RAM")
            stats?.cpuTempC?.let { parts.add("${it.roundToInt()}°C") }
            if (parts.isEmpty()) hostText.ifBlank { "Windows PC" } else parts.joinToString(" · ")
        } else if (ui.isManuallyDisconnected) {
            "Manually disconnected${if (hostText.isNotBlank()) " · $hostText" else ""}"
        } else {
            ui.statusText.ifBlank { "Searching for PC on Wi-Fi..." }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF0C0C0D))
            .border(0.6.dp, Color(0x14FFFFFF), RoundedCornerShape(20.dp))
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Minimalist Monochrome PC / Laptop Vector SVG
        Canvas(modifier = Modifier.size(72.dp, 48.dp)) {
            val w = size.width
            val h = size.height
            val sw = 1.6.dp.toPx()
            val stroke = Stroke(width = sw, cap = StrokeCap.Round)
            val ink = if (ui.isConnected) Color(0xFFF5F5F7) else Color(0x70F5F5F7)

            val lidLeft = w * 0.14f
            val lidW = w * 0.72f
            val lidH = h * 0.68f
            if (ui.isConnected) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.06f + 0.03f * livePulse),
                    topLeft = Offset(lidLeft, h * 0.06f),
                    size = Size(lidW, lidH),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                )
            }
            drawRoundRect(
                color = ink,
                topLeft = Offset(lidLeft, h * 0.06f),
                size = Size(lidW, lidH),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                style = stroke,
            )

            if (ui.isConnected) {
                drawLine(
                    color = ink.copy(alpha = 0.85f),
                    start = Offset(w * 0.34f, h * 0.36f),
                    end = Offset(w * 0.66f, h * 0.36f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = ink.copy(alpha = 0.35f),
                    start = Offset(w * 0.40f, h * 0.50f),
                    end = Offset(w * 0.60f, h * 0.50f),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            drawLine(
                color = ink,
                start = Offset(w * 0.04f, h * 0.84f),
                end = Offset(w * 0.96f, h * 0.84f),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = if (hostText.isNotBlank()) "Windows PC · $hostText" else "Windows PC",
                color = Color(0xFFF5F5F7),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = specsLine,
                color = Color(0x88F5F5F7),
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PressScaleButton(
                onClick = { if (ui.isConnected) onDisconnect() else onReconnect() },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (ui.isConnected) Color(0xFF141416) else Color(0xFFF5F5F7))
                    .border(
                        0.6.dp,
                        if (ui.isConnected) Color(0x18FFFFFF) else Color.Transparent,
                        RoundedCornerShape(12.dp),
                    ),
            ) {
                Text(
                    text = if (ui.isConnected) "Disconnect" else "Reconnect",
                    color = if (ui.isConnected) Color(0xFFF5F5F7) else Color(0xFF050506),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            PressScaleButton(
                onClick = onUnpair,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF141416))
                    .border(0.6.dp, Color(0x14FFFFFF), RoundedCornerShape(12.dp)),
            ) {
                Text(
                    text = "Unpair PC",
                    color = Color(0xFFFF6961),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

/**
 * PART 2: Compact Landscape Quick Settings Sheet inside Dock Mode.
 * Stays in Landscape (zero screen rotation on a desk stand!) with high-frequency toggles + Exit Dock Mode.
 */
@Composable
fun DockQuickSettingsOverlay(
    ui: SolenneUiState,
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
    onExitDockMode: () -> Unit,
    onClose: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF60F0F10))
                .border(0.7.dp, Color(0x14FFFFFF), RoundedCornerShape(22.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                            .background(if (ui.isConnected) Color(0xFFF5F5F7) else Color(0x66F5F5F7)),
                    )
                    Text(
                        text = "Quick Settings",
                        color = Color(0xFFF5F5F7),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = if (ui.isConnected) "PC Connected" else "Offline",
                    color = Color(0x70F5F5F7),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickSettingTile(
                        title = "Romanized",
                        subtitle = if (settings.lyricsRomanizedMode == "off") "Off" else "Below lyrics",
                        active = settings.lyricsRomanizedMode != "off",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val next = if (settings.lyricsRomanizedMode == "off") "below" else "off"
                            onCommit(settings.copy(lyricsRomanizedMode = next))
                        },
                    )
                    QuickSettingTile(
                        title = "Beat Jump",
                        subtitle = if (settings.lyricsBeatJumpEnabled) "Rhythmic pulse" else "Still",
                        active = settings.lyricsBeatJumpEnabled,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCommit(settings.copy(lyricsBeatJumpEnabled = !settings.lyricsBeatJumpEnabled))
                        },
                    )
                    QuickSettingTile(
                        title = "Poster Mode",
                        subtitle = if (settings.posterModeEnabled) "Clean cinema" else "Always show UI",
                        active = settings.posterModeEnabled,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCommit(settings.copy(posterModeEnabled = !settings.posterModeEnabled))
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickSettingTile(
                        title = "24H Clock",
                        subtitle = if (settings.clock24Hour) "24-hour" else "12-hour",
                        active = settings.clock24Hour,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCommit(settings.copy(clock24Hour = !settings.clock24Hour))
                        },
                    )
                    QuickSettingTile(
                        title = "Now Playing",
                        subtitle = if (settings.faceNowPlayingLineEnabled) "Shown on Faces" else "Hidden",
                        active = settings.faceNowPlayingLineEnabled,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCommit(settings.copy(faceNowPlayingLineEnabled = !settings.faceNowPlayingLineEnabled))
                        },
                    )
                    QuickSettingTile(
                        title = "Auto Dim",
                        subtitle = if (settings.dockModeEnabled) "Dim on lock/idle" else "Stay bright",
                        active = settings.dockModeEnabled,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCommit(settings.copy(dockModeEnabled = !settings.dockModeEnabled))
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PressScaleButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExitDockMode()
                    },
                    modifier = Modifier
                        .weight(1.25f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF141416))
                        .border(0.6.dp, Color(0x18FFFFFF), RoundedCornerShape(12.dp)),
                ) {
                    Text(
                        text = "Exit Dock · Full Settings",
                        color = Color(0xFFF5F5F7),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                PressScaleButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClose()
                    },
                    modifier = Modifier
                        .weight(0.75f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF5F5F7)),
                ) {
                    Text(
                        text = "Done",
                        color = Color(0xFF050506),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickSettingTile(
    title: String,
    subtitle: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (active) Color(0xFF1E1E22) else Color(0xFF121214),
        animationSpec = tween(180),
        label = "qtBg",
    )
    val border by animateColorAsState(
        targetValue = if (active) Color(0x30FFFFFF) else Color(0x12FFFFFF),
        animationSpec = tween(180),
        label = "qtBorder",
    )
    val dot by animateColorAsState(
        targetValue = if (active) Color(0xFFF5F5F7) else Color(0x38F5F5F7),
        animationSpec = tween(180),
        label = "qtDot",
    )

    PressScaleButton(
        onClick = onClick,
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .border(0.6.dp, border, RoundedCornerShape(13.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    color = if (active) Color(0xFFF5F5F7) else Color(0xB3F5F5F7),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dot),
                )
            }
            Text(
                text = subtitle,
                color = Color(0x66F5F5F7),
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
            )
        }
        Text(
            text = "›",
            color = Color.White.copy(alpha = 0.42f),
            fontSize = 22.sp,
            fontWeight = FontWeight.Light,
        )
    }
}

@Composable
private fun LookAndLayoutsTab(
    settings: SolenneSettings,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("LAYOUT")
    SettingsGroupCard {
        LayoutGridPicker(
            selected = settings.layoutMode,
            onSelect = { m -> onCommit(settings.copy(layoutMode = m)) },
        )
        AnimatedVisibility(
            visible = settings.layoutMode == 1,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SettingsToggleItem(
                    title = "Show Clock",
                    subtitle = "Display large StandBy clock and date on Dock layout",
                    checked = settings.dockShowClock,
                ) { v ->
                    onCommit(settings.copy(dockShowClock = v))
                }
            }
        }
        AnimatedVisibility(
            visible = settings.layoutMode == 5,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SettingsToggleItem(
                    title = "Blur Gradient Fallback",
                    subtitle = "Blurred album gradient while MV loads or when unavailable",
                    checked = settings.typographyBlurBgEnabled,
                ) { v ->
                    onCommit(settings.copy(typographyBlurBgEnabled = v))
                }
            }
        }
    }

    SettingsSectionHeader("ARTWORK")
    SettingsGroupCard {
        SegmentedSettingRow(
            title = "Cover Style",
            subtitle = "Canvas blur bleed, Minimal, Vinyl, or Cassette",
            options = listOf(
                "canvas" to "Canvas",
                "minimal" to "Minimal",
                "vinyl" to "Vinyl",
                "cassette" to "Cassette",
            ),
            selected = settings.coverStyle,
            onSelect = { s -> onCommit(settings.copy(coverStyle = s, lyricsCanvasBgEnabled = s == "canvas")) },
        )
        SettingsHairline()
        SettingsSliderItem(
            label = "Art Size",
            valueLabel = "${(settings.artSizeScale * 100).toInt()}%",
            fraction = ((settings.artSizeScale - 0.75f) / (1.45f - 0.75f)).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(artSizeScale = (0.75f + f * 0.70f).coerceIn(0.75f, 1.45f))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SettingsToggleItem("Animated Covers", "Loop Apple Music motion artwork", settings.animatedArtEnabled) { v ->
            onCommit(settings.copy(animatedArtEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("High-Res Art", "Fetch 1200px artwork over Wi-Fi", settings.highResArtEnabled) { v ->
            onCommit(settings.copy(highResArtEnabled = v))
        }
        SettingsHairline()
        SettingsSliderItem(
            label = "Corner Radius",
            valueLabel = "${settings.artCornerDp}dp",
            fraction = (settings.artCornerDp / 36f).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(artCornerDp = (f * 36f).toInt().coerceIn(0, 36))) },
            onFinish = { onCommit(settings) },
        )
    }

    SettingsSectionHeader("DISPLAY")
    SettingsGroupCard {
        SettingsSliderItem(
            label = "Background Dim",
            valueLabel = "${(settings.bgDimAlpha * 100).toInt()}%",
            fraction = ((settings.bgDimAlpha - 0.35f) / (0.92f - 0.35f)).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(bgDimAlpha = 0.35f + f * (0.92f - 0.35f))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SettingsToggleItem("Accent Tint", "Tint highlights from album palette", settings.dynamicAccentEnabled) { v ->
            onCommit(settings.copy(dynamicAccentEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Player Label", "Show active music service below artist", settings.showSourceLabel) { v ->
            onCommit(settings.copy(showSourceLabel = v))
        }
        SettingsHairline()
        SettingsToggleItem("Live Waveform", "5-bar iOS waveform indicator next to player label", settings.audioVisualizerEnabled) { v ->
            onCommit(settings.copy(audioVisualizerEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Lite Visuals", "Disable blur, motion covers & drift for older phones", settings.liteVisualsEnabled) { v ->
            onCommit(settings.copy(liteVisualsEnabled = v))
        }
    }
}

@Composable
private fun LyricsCustomizationTab(
    settings: SolenneSettings,
    currentTrack: TrackInfo?,
    onImportLocalLyrics: (String, String) -> LyricsResult?,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("LYRICS")
    SettingsGroupCard {
        SettingsSliderItem(
            label = "Lyrics Text Size",
            valueLabel = "${settings.lyricsSizeSp}sp",
            fraction = ((settings.lyricsSizeSp - 14f) / (36f - 14f)).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(lyricsSizeSp = (14 + f * 22f).toInt().coerceIn(14, 36))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SettingsSliderItem(
            label = "Line Spacing",
            valueLabel = "${settings.lyricsSpacingDp}dp",
            fraction = ((settings.lyricsSpacingDp - 8f) / (32f - 8f)).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(lyricsSpacingDp = (8 + f * 24f).toInt().coerceIn(8, 32))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SegmentedSettingRow(
            title = "Text Alignment",
            subtitle = "Align synced lyrics across all lyrics views",
            options = listOf("left" to "Left", "center" to "Center", "right" to "Right"),
            selected = settings.lyricsAlignment,
            onSelect = { a -> onCommit(settings.copy(lyricsAlignment = a)) },
        )
        SettingsHairline()
        SegmentedSettingRow(
            title = "Romanized Lyrics",
            subtitle = "Hinglish, Romaji & Korean transliteration for non-Latin lyrics",
            options = listOf("off" to "Off", "below" to "Below", "replace" to "Replace"),
            selected = settings.lyricsRomanizedMode,
            onSelect = { m -> onCommit(settings.copy(lyricsRomanizedMode = m)) },
        )
        SettingsHairline()
        val fontCtx = LocalContext.current
        val fontImportScope = rememberCoroutineScope()
        if (settings.layoutMode !in listOf(4, 5)) {
            // LAYOUTS 1, 2, 3 ONLY: Clean SIL OFL standard fonts (Inter, Outfit, Custom)
            var stdFontStatus by remember { mutableStateOf<String?>(null) }
            val stdFontVer = SolenneStandardCustomFontManager.versionState.intValue
            val stdImportedFamily = remember(stdFontVer) {
                SolenneStandardCustomFontManager.getCustomFontFamily(fontCtx)
            }
            val stdFontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    stdFontStatus = "Importing…"
                    fontImportScope.launch {
                        val importedName = withContext(Dispatchers.IO) {
                            SolenneStandardCustomFontManager.importFontFromUri(fontCtx, uri)
                        }
                        if (importedName != null) {
                            onCommit(settings.copy(standardLyricsFont = "custom", standardLyricsCustomFontName = importedName))
                            stdFontStatus = "Loaded $importedName"
                        } else {
                            stdFontStatus = "Invalid .ttf / .otf file"
                        }
                    }
                }
            }
            SegmentedSettingRow(
                title = "Font",
                subtitle = "Clean fonts for Dock, Split & Pure Lyrics",
                options = listOf(
                    "inter" to "Inter",
                    "outfit" to "Outfit",
                    "custom" to "Custom",
                ),
                selected = settings.standardLyricsFont,
                onSelect = { f -> onCommit(settings.copy(standardLyricsFont = f)) },
            )
            SettingsHairline()
            val weightLabel = when (settings.standardLyricsWeight) {
                500 -> "Medium (500)"
                600 -> "SemiBold (600)"
                700 -> "Bold (700)"
                800 -> "Heavy (800)"
                else -> "Black (900)"
            }
            SettingsSliderItem(
                label = "Font Weight",
                valueLabel = weightLabel,
                fraction = ((settings.standardLyricsWeight - 500f) / 400f).coerceIn(0f, 1f),
                onChange = { f ->
                    val stepped = (500 + kotlin.math.round(f * 4f).toInt() * 100).coerceIn(500, 900)
                    onPreview(settings.copy(standardLyricsWeight = stepped))
                },
                onFinish = { onCommit(settings) },
            )
            AnimatedVisibility(
                visible = settings.standardLyricsFont == "custom",
                enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = if (settings.standardLyricsCustomFontName.isNotBlank() && stdImportedFamily != null) {
                                settings.standardLyricsCustomFontName
                            } else {
                                "No custom font imported"
                            },
                            fontFamily = stdImportedFamily ?: androidx.compose.ui.text.font.FontFamily.SansSerif,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                        Text(
                            text = stdFontStatus ?: "Import any .ttf or .otf file",
                            color = Color.White.copy(alpha = 0.48f),
                            fontSize = 11.sp,
                        )
                    }
                    PressScaleButton(
                        onClick = {
                            stdFontPicker.launch(
                                arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype", "*/*")
                            )
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (stdImportedFamily != null) "Replace" else "Import",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        } else {
            // LAYOUT 4 (CINEMA / TYPOGRAPHY) ONLY: Strictly isolated fonts & colors
            var typoFontStatus by remember { mutableStateOf<String?>(null) }
            val typoFontVer = SolenneCustomFontManager.versionState.intValue
            val typoImportedFamily = remember(typoFontVer) {
                SolenneCustomFontManager.getCustomFontFamily(fontCtx)
            }
            val typoFontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    typoFontStatus = "Importing…"
                    fontImportScope.launch {
                        val importedName = withContext(Dispatchers.IO) {
                            SolenneCustomFontManager.importFontFromUri(fontCtx, uri)
                        }
                        if (importedName != null) {
                            onCommit(settings.copy(lyricsFontMode = "custom", lyricsCustomFontName = importedName))
                            typoFontStatus = "Loaded $importedName"
                        } else {
                            typoFontStatus = "Invalid .ttf / .otf file"
                        }
                    }
                }
            }
            SegmentedSettingRow(
                title = "Typography Font",
                subtitle = "Cinema Typography only (isolated from Layouts 1–3)",
                options = listOf("single" to "Single", "random" to "Random", "custom" to "Custom"),
                selected = settings.lyricsFontMode,
                onSelect = { m -> onCommit(settings.copy(lyricsFontMode = m)) },
            )
            AnimatedVisibility(
                visible = settings.lyricsFontMode == "single",
                enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SOLENNE_KINETIC_FONTS.forEach { spec ->
                        val isSelected = settings.lyricsCustomFont == spec.id
                        PressScaleButton(
                            onClick = { onCommit(settings.copy(lyricsCustomFont = spec.id)) },
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = if (isSelected) 0.22f else 0.06f))
                                .border(
                                    width = if (isSelected) 1.dp else 0.6.dp,
                                    color = Color.White.copy(alpha = if (isSelected) 0.72f else 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = spec.label,
                                fontFamily = spec.family,
                                color = Color.White.copy(alpha = if (isSelected) 1f else 0.72f),
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = settings.lyricsFontMode == "custom",
                enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = if (settings.lyricsCustomFontName.isNotBlank() && typoImportedFamily != null) {
                                settings.lyricsCustomFontName
                            } else {
                                "No custom font imported"
                            },
                            fontFamily = typoImportedFamily ?: androidx.compose.ui.text.font.FontFamily.SansSerif,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                        Text(
                            text = typoFontStatus ?: "Import any .ttf or .otf file for Typography",
                            color = Color.White.copy(alpha = 0.48f),
                            fontSize = 11.sp,
                        )
                    }
                    PressScaleButton(
                        onClick = {
                            typoFontPicker.launch(
                                arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype", "*/*")
                            )
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (typoImportedFamily != null) "Replace" else "Import",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

        }
    }

    SettingsSectionHeader("SYNC & ANIMATION")
    SettingsGroupCard {
        if (settings.layoutMode == 4 || settings.layoutMode == 5) {
            if (settings.layoutMode == 4) {
                SegmentedSettingRow(
                    title = "Typography Style",
                    subtitle = "Editorial, Collage, Flight, Studio, or Cutout",
                    options = listOf(
                        "editorial" to "Editorial",
                        "collage" to "Collage",
                        "flight" to "Flight",
                        "studio" to "Studio",
                        "cutout" to "Cutout",
                    ),
                    selected = if (settings.cinemaAnimMode in listOf("editorial", "collage", "flight", "studio", "cutout")) settings.cinemaAnimMode else "studio",
                    onSelect = { m -> onCommit(settings.copy(cinemaAnimMode = m)) },
                )
            } else {
                SegmentedSettingRow(
                    title = "MV Overlay",
                    subtitle = "Kinetic Flow or clean video only",
                    options = listOf(
                        "flow" to "Flow",
                        "off" to "Off",
                    ),
                    selected = if (settings.mvAnimMode in listOf("flow", "off")) settings.mvAnimMode else "flow",
                    onSelect = { m -> onCommit(settings.copy(mvAnimMode = m)) },
                )
            }
            SettingsHairline()
            SettingsToggleItem(
                title = "Beat Jump",
                subtitle = "Pulse lyrics rhythmically on the beat",
                checked = settings.lyricsBeatJumpEnabled,
            ) { v ->
                onCommit(settings.copy(lyricsBeatJumpEnabled = v))
            }
        } else {
            SettingsToggleItem("Word Sync", "Animate word-by-word highlight across active line", settings.lyricsWordSync) { v ->
                onCommit(settings.copy(lyricsWordSync = v))
            }
            AnimatedVisibility(
                visible = settings.lyricsWordSync,
                enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                Column {
                    SettingsHairline()
                    SegmentedSettingRow(
                        title = "Word Animation",
                        subtitle = "Available on Layouts 1–3 only",
                        options = listOf(
                            "smooth" to "Smooth",
                            "karaoke" to "Karaoke",
                            "character" to "Char",
                            "sharp" to "Sharp",
                        ),
                        selected = settings.lyricsAnimMode,
                        onSelect = { m -> onCommit(settings.copy(lyricsAnimMode = m)) },
                    )
                }
            }
        }
        SettingsHairline()
        val syncCtx = LocalContext.current
        val trackOffsetVer = TrackLyricsOffsetStore.versionState.intValue
        val trackOverrideMs = remember(currentTrack?.title, currentTrack?.artist, trackOffsetVer) {
            TrackLyricsOffsetStore.getOverride(syncCtx, currentTrack)
        }
        if (currentTrack != null && currentTrack.title.isNotBlank()) {
            var localTrackMs by remember(currentTrack.title, currentTrack.artist, trackOverrideMs, settings.lyricsOffsetMs) {
                mutableIntStateOf(trackOverrideMs ?: settings.lyricsOffsetMs)
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "This Track Offset",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = currentTrack.title,
                            color = Color.White.copy(alpha = 0.48f),
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                    if (trackOverrideMs != null) {
                        PressScaleButton(
                            onClick = { TrackLyricsOffsetStore.clearOverride(syncCtx, currentTrack) },
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("Reset", color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                SettingsSliderItem(
                    label = if (trackOverrideMs != null) "Per-Track Sync" else "Per-Track Sync (Using Default)",
                    valueLabel = "${if (localTrackMs >= 0) "+" else ""}${"%.2f".format(localTrackMs / 1000f)}s",
                    fraction = ((localTrackMs + 2000f) / 4000f).coerceIn(0f, 1f),
                    onChange = { f ->
                        val ms = (((f * 4000f) - 2000f) / 50f).toInt() * 50
                        localTrackMs = ms.coerceIn(-2000, 2000)
                    },
                    onFinish = {
                        TrackLyricsOffsetStore.setOverride(syncCtx, currentTrack, localTrackMs)
                    },
                )
            }
            SettingsHairline()
        }
        SettingsSliderItem(
            label = "Default Sync Offset (All Tracks)",
            valueLabel = "${if (settings.lyricsOffsetMs >= 0) "+" else ""}${"%.1f".format(settings.lyricsOffsetMs / 1000f)}s",
            fraction = ((settings.lyricsOffsetMs + 2000f) / 4000f).coerceIn(0f, 1f),
            onChange = { f ->
                val ms = (((f * 4000f) - 2000f) / 100f).toInt() * 100
                onPreview(settings.copy(lyricsOffsetMs = ms.coerceIn(-2000, 2000)))
            },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        val lrcImportScope = rememberCoroutineScope()
        var lrcImportStatus by remember(currentTrack?.id) { mutableStateOf<String?>(null) }
        val lrcFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && currentTrack != null) {
                lrcImportStatus = "Importing…"
                lrcImportScope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            var displayName = "lyrics.lrc"
                            syncCtx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (idx >= 0) displayName = c.getString(idx) ?: displayName
                                }
                            }
                            val raw = syncCtx.contentResolver.openInputStream(uri)?.use { inp ->
                                val bytes = SolenneSecurityUtils.readBoundedBytes(inp, SolenneSecurityUtils.MAX_LYRICS_IMPORT_BYTES)
                                    ?: return@use null
                                String(bytes, Charsets.UTF_8)
                            } ?: return@runCatching null
                            val parsed = onImportLocalLyrics(raw, displayName)
                            parsed?.let { displayName to it }
                        }.getOrNull()
                    }
                    lrcImportStatus = if (result != null) {
                        val (name, parsed) = result
                        val count = if (parsed.synced.isNotEmpty()) "${parsed.synced.size} synced lines" else "${parsed.plain.size} lines"
                        "Loaded $name ($count)"
                    } else {
                        "Could not parse .lrc / .ttml file"
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "Import Local .lrc / .ttml",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = lrcImportStatus ?: if (currentTrack != null && currentTrack.title.isNotBlank()) {
                        "Attach a local lyrics file to \"${currentTrack.title}\""
                    } else {
                        "Play a track first to attach a local .lrc or .ttml file"
                    },
                    color = Color.White.copy(alpha = 0.48f),
                    fontSize = 11.sp,
                    maxLines = 2,
                )
            }
            PressScaleButton(
                onClick = {
                    if (currentTrack != null && currentTrack.title.isNotBlank()) {
                        lrcFilePicker.launch(arrayOf("text/*", "application/xml", "application/ttml+xml", "application/octet-stream", "*/*"))
                    }
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = if (currentTrack != null) 0.14f else 0.06f))
                    .border(0.6.dp, Color.White.copy(alpha = if (currentTrack != null) 0.28f else 0.12f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "Import",
                    color = Color.White.copy(alpha = if (currentTrack != null) 1f else 0.42f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    SettingsSectionHeader("FOCUS")
    SettingsGroupCard {
        SettingsToggleItem("Spotlight", "Dim inactive lines by distance", settings.lyricsFocusSpotlight) { v ->
            onCommit(settings.copy(lyricsFocusSpotlight = v))
        }
        SettingsHairline()
        SettingsToggleItem("Blur Inactive", "Soft depth blur on surrounding lines", settings.lyricsBlurInactive) { v ->
            onCommit(settings.copy(lyricsBlurInactive = v))
        }
        SettingsHairline()
        SettingsToggleItem("Active Scale", "Slightly enlarge the active line", settings.lyricsLineScale) { v ->
            onCommit(settings.copy(lyricsLineScale = v))
        }
        SettingsHairline()
        SettingsToggleItem("Hide Played", "Fade out finished lines", settings.lyricsHidePlayed) { v ->
            onCommit(settings.copy(lyricsHidePlayed = v))
        }
        SettingsHairline()
        SettingsToggleItem("Hide Upcoming", "Keep unplayed lines hidden", settings.lyricsHideUnplayed) { v ->
            onCommit(settings.copy(lyricsHideUnplayed = v))
        }
        SettingsHairline()
        SettingsToggleItem("Gap Dots", "Pulsing dots during instrumental breaks", settings.lyricsGapDots) { v ->
            onCommit(settings.copy(lyricsGapDots = v))
        }
        SettingsHairline()
        SettingsToggleItem("Tap to Seek", "Jump to any line on tap", settings.lyricsTapToSeek) { v ->
            onCommit(settings.copy(lyricsTapToSeek = v))
        }
    }
}

@Composable
private fun ControlsAndGesturesTab(
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("CONTROLS")
    SettingsGroupCard {
        SettingsToggleItem("Shuffle & Repeat", "Show shuffle and repeat buttons", settings.showShuffleRepeat) { v ->
            onCommit(settings.copy(showShuffleRepeat = v))
        }
        SettingsHairline()
        SettingsToggleItem("Mute Auto-Pause", "Pause PC when muted, resume on unmute", settings.pauseWhenMutedEnabled) { v ->
            onCommit(settings.copy(pauseWhenMutedEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Volume Fade", "Smooth volume ramp on play and pause", settings.softVolumeFadeEnabled) { v ->
            onCommit(settings.copy(softVolumeFadeEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Cover Gestures", "Double-tap artwork to play or pause", settings.artworkGesturesEnabled) { v ->
            onCommit(settings.copy(artworkGesturesEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Edge Volume", "Slide left edge in Poster Mode", settings.edgeVolumeGestureEnabled) { v ->
            onCommit(settings.copy(edgeVolumeGestureEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Edge Brightness", "Slide right edge in Poster Mode", settings.edgeBrightnessGestureEnabled) { v ->
            onCommit(settings.copy(edgeBrightnessGestureEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Double-Tap Seek", "Rewind or skip on left/right cover tap", settings.doubleTapSeekEnabled) { v ->
            onCommit(settings.copy(doubleTapSeekEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.doubleTapSeekEnabled,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Double-Tap Seek Step",
                    subtitle = "Seconds skipped on left/right double-tap",
                    options = listOf(5 to "5s", 10 to "10s", 15 to "15s"),
                    selected = settings.doubleTapSeekSec,
                    onSelect = { sec -> onCommit(settings.copy(doubleTapSeekSec = sec)) },
                )
            }
        }
        SettingsHairline()
        SettingsToggleItem("Clean Poster Mode", "Tap screen/art/lyrics to hide controls", settings.posterModeEnabled) { v ->
            onCommit(settings.copy(posterModeEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.posterModeEnabled,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Auto Poster Mode",
                    subtitle = "Automatically hide controls while music is playing",
                    options = listOf(0 to "Off", 15 to "15s", 30 to "30s", 60 to "60s"),
                    selected = settings.autoPosterDelaySec,
                    onSelect = { sec -> onCommit(settings.copy(autoPosterDelaySec = sec)) },
                )
            }
        }
        SettingsHairline()
        SettingsToggleItem("Hardware Volume Keys", "Control PC volume with phone side keys", settings.hwVolumeKeysEnabled) { v ->
            onCommit(settings.copy(hwVolumeKeysEnabled = v))
        }
    }
}

@Composable
private fun StandByAndPcTab(
    settings: SolenneSettings,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
    onUnpair: () -> Unit,
    onClearPushedFaces: () -> Unit = {},
    onClearAllCaches: (() -> Unit)? = null,
) {
    SettingsSectionHeader("24/7 DESK STANDBY")
    SettingsGroupCard {
        SettingsToggleItem("Poster StandBy Clock", "Plain clock on top-right in Poster Mode", settings.standbyClockEnabled) { v ->
            onCommit(settings.copy(standbyClockEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.standbyClockEnabled,
            enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(200, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SettingsSliderItem(
                    label = "Clock Size",
                    valueLabel = "${settings.standbyClockSizeSp}sp",
                    fraction = ((settings.standbyClockSizeSp - 16f) / (52f - 16f)).coerceIn(0f, 1f),
                    onChange = { f -> onPreview(settings.copy(standbyClockSizeSp = (16 + f * 36f).toInt().coerceIn(16, 52))) },
                    onFinish = { onCommit(settings) },
                )
            }
        }
        SettingsHairline()
        SegmentedSettingRow(
            title = "Clock Format",
            subtitle = "Applies to StandBy, Poster Clock & Night Clock",
            options = listOf(false to "12-Hour", true to "24-Hour"),
            selected = settings.clock24Hour,
            onSelect = { is24 -> onCommit(settings.copy(clock24Hour = is24)) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Auto-Open Music on Play",
            subtitle = "Jump from Clock/Faces to Music when playback starts (never interrupts Deck, Stats, or Focus)",
            checked = settings.autoSwitchToMusicOnPlay,
        ) { v ->
            onCommit(settings.copy(autoSwitchToMusicOnPlay = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Auto Clock Face on Pause",
            subtitle = "Switch to your selected clock face when music is paused or PC is off",
            checked = settings.nightClockModeEnabled,
        ) { v ->
            onCommit(settings.copy(nightClockModeEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.nightClockModeEnabled,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Auto Switch Delay",
                    subtitle = "Wait time after pausing before switching to your clock face",
                    options = listOf(12 to "12s", 30 to "30s", 60 to "60s", 120 to "2m"),
                    selected = settings.nightClockDelaySec,
                    onSelect = { sec -> onCommit(settings.copy(nightClockDelaySec = sec)) },
                )
            }
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Dock Mode",
            subtitle = "Switch to your clock face and dim only the background on PC lock or idle",
            checked = settings.dockModeEnabled,
        ) { v ->
            onCommit(settings.copy(dockModeEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.dockModeEnabled,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SettingsToggleItem(
                    title = "Dim on PC Lock",
                    subtitle = "Dim automatically when Windows locks (Win+L)",
                    checked = settings.dockDimOnPcLock,
                ) { v ->
                    onCommit(settings.copy(dockDimOnPcLock = v))
                }
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Inactivity Timeout",
                    subtitle = "Dim background after no PC or screen activity",
                    options = listOf(0 to "Off", 30 to "30s", 60 to "1m", 120 to "2m", 300 to "5m"),
                    selected = settings.dockIdleTimeoutSec,
                    onSelect = { sec -> onCommit(settings.copy(dockIdleTimeoutSec = sec)) },
                )
                SettingsHairline()
                SettingsSliderItem(
                    label = "Standby BG Brightness",
                    valueLabel = "${settings.dockBgDimPct}%",
                    fraction = ((settings.dockBgDimPct - 10f) / 50f).coerceIn(0f, 1f),
                    onChange = { f -> onPreview(settings.copy(dockBgDimPct = (10 + f * 50f).toInt().coerceIn(10, 60))) },
                    onFinish = { onCommit(settings) },
                )
            }
        }
        SettingsHairline()
        SegmentedSettingRow(
            title = "Auto-Cycle Faces",
            subtitle = "Quietly cross-fade to the next face in your deck on a schedule",
            options = listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "1h", 1440 to "Daily"),
            selected = settings.faceAutoCycleMin,
            onSelect = { min -> onCommit(settings.copy(faceAutoCycleMin = min)) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Minimal Now Playing Line",
            subtitle = "Show bare Track · Artist caption on clock faces while music plays",
            checked = settings.faceNowPlayingLineEnabled,
        ) { v ->
            onCommit(settings.copy(faceNowPlayingLineEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Keep screen on when unplugged",
            subtitle = "Always stays awake while charging; enable to keep awake on battery",
            checked = settings.keepScreenOnUnplugged,
        ) { v ->
            onCommit(settings.copy(keepScreenOnUnplugged = v))
        }
        SettingsHairline()
        SegmentedSettingRow(
            title = "Idle Auto-Dim",
            subtitle = "Dim screen when paused or stopped",
            options = listOf(0 to "Off", 15 to "15s", 30 to "30s", 60 to "60s"),
            selected = settings.idleAutoDimSec,
            onSelect = { sec -> onCommit(settings.copy(idleAutoDimSec = sec)) },
        )
    }

    val context = LocalContext.current
    val cacheScope = rememberCoroutineScope()
    var cacheStats by remember { mutableStateOf<SolenneOnPhoneVideoDownloader.CacheStats?>(null) }
    var clearingCache by remember { mutableStateOf(false) }
    var justCleared by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cacheStats = withContext(Dispatchers.IO) {
            SolenneOnPhoneVideoDownloader.getCacheStats(context)
        }
    }

    SettingsSectionHeader("PRIVACY & DATA")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Online Lyrics",
            subtitle = "Fetch synced lyrics from external services (LyricsPlus, SimpMusic, LRCLIB)",
            checked = settings.onlineLyricsEnabled,
        ) { v ->
            onCommit(settings.copy(onlineLyricsEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "SponsorBlock Sync",
            subtitle = "Query SponsorBlock to skip non-music intros/outros on YouTube videos",
            checked = settings.sponsorBlockEnabled,
        ) { v ->
            onCommit(settings.copy(sponsorBlockEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Music Video Lookup",
            subtitle = "Search and stream official music videos on YouTube",
            checked = settings.mvLookupEnabled,
        ) { v ->
            onCommit(settings.copy(mvLookupEnabled = v))
        }
    }

    SettingsSectionHeader("STORAGE & CACHE")
    SettingsGroupCard {
        val stats = cacheStats
        val mvLabel = if (stats == null) "Calculating…" else {
            val clipWord = if (stats.mvCount == 1) "clip" else "clips"
            "${SolenneOnPhoneVideoDownloader.formatBytes(stats.mvBytes)} · ${stats.mvCount} $clipWord"
        }
        val lyricsLabel = if (stats == null) "Calculating…" else {
            val songWord = if (stats.lyricsCount == 1) "song" else "songs"
            "${SolenneOnPhoneVideoDownloader.formatBytes(stats.lyricsBytes)} · ${stats.lyricsCount} $songWord"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Music Videos", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                Text(
                    "Auto-pruned to 4 clips / 36 MB · 12h expiry",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                )
            }
            Text(
                mvLabel,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        SettingsHairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Offline Lyrics", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                Text(
                    "Saved synced & romanized lyrics on phone",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                )
            }
            Text(
                lyricsLabel,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        SettingsHairline()
        val hasCache = (stats?.totalBytes ?: 0L) > 0L
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (justCleared) "Cache cleared" else "Total · ${SolenneOnPhoneVideoDownloader.formatBytes(stats?.totalBytes ?: 0L)}",
                color = Color.White.copy(alpha = if (justCleared) 0.90f else 0.55f),
                fontSize = 12.sp,
            )
            PressScaleButton(
                onClick = {
                    if (!clearingCache && hasCache) {
                        clearingCache = true
                        cacheScope.launch {
                            withContext(Dispatchers.IO) {
                                if (onClearAllCaches != null) {
                                    onClearAllCaches()
                                } else {
                                    SolenneOnPhoneVideoDownloader.clearAllCaches(context)
                                }
                            }
                            delay(200L)
                            cacheStats = withContext(Dispatchers.IO) {
                                SolenneOnPhoneVideoDownloader.getCacheStats(context)
                            }
                            clearingCache = false
                            justCleared = true
                            delay(1800L)
                            justCleared = false
                        }
                    }
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = if (hasCache) 0.14f else 0.05f))
                    .border(
                        0.6.dp,
                        Color.White.copy(alpha = if (hasCache) 0.26f else 0.10f),
                        RoundedCornerShape(12.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = when {
                        clearingCache -> "Clearing…"
                        justCleared -> "Cleared"
                        else -> "Clear Cache"
                    },
                    color = Color.White.copy(alpha = if (hasCache || justCleared) 0.95f else 0.35f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        SettingsHairline()
        var facesCleared by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Pushed Clock Faces", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                Text(
                    text = if (facesCleared) "Saved faces removed" else "Remove faces & assets pushed from PC",
                    color = Color.White.copy(alpha = if (facesCleared) 0.85f else 0.45f),
                    fontSize = 11.sp,
                )
            }
            PressScaleButton(
                onClick = {
                    onClearPushedFaces()
                    facesCleared = true
                    cacheScope.launch {
                        delay(1800L)
                        facesCleared = false
                    }
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = if (facesCleared) "Cleared" else "Clear Faces",
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    SettingsSectionHeader("CONNECTION")
    PressScaleButton(
        onClick = onUnpair,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0C0C0D))
            .border(0.6.dp, Color(0x14FFFFFF), RoundedCornerShape(16.dp)),
    ) {
        Text("Unpair PC", color = Color(0xFFFF6961), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ScreensSettingsTab(
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
) {
    val enabledList = remember(settings.enabledPages) { SolennePage.parseEnabled(settings.enabledPages) }
    val disabledList = remember(enabledList) { SolennePage.entries.filter { it !in enabledList } }

    fun saveOrder(next: List<SolennePage>) {
        val safe = if (next.isEmpty()) listOf(SolennePage.MUSIC) else next.distinct()
        onCommit(settings.copy(enabledPages = safe.joinToString(",") { it.id }))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsSectionHeader("ACTIVE SWIPE SCREENS (${enabledList.size}/${SolennePage.entries.size})")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (disabledList.isNotEmpty()) {
                PressScaleButton(
                    onClick = { saveOrder(enabledList + disabledList) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("Enable All", color = Color.White, fontSize = 11.sp)
                }
            }
            PressScaleButton(
                onClick = { saveOrder(SolennePage.entries.toList()) },
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text("Reset Order", color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp)
            }
        }
    }

    Text(
        text = "Swipe left or right across enabled screens. Turn off any page you don't need, or use arrows to reorder.",
        color = Color.White.copy(alpha = 0.48f),
        fontSize = 11.5.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )

    SettingsGroupCard {
        enabledList.forEachIndexed { idx, page ->
            if (idx > 0) SettingsHairline()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(page.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                    Spacer(Modifier.height(2.dp))
                    Text(page.subtitle, color = Color.White.copy(alpha = 0.48f), fontSize = 11.sp)
                }
                if (enabledList.size > 1) {
                    PressScaleButton(
                        onClick = {
                            if (idx > 0) {
                                val m = enabledList.toMutableList()
                                val item = m.removeAt(idx)
                                m.add(idx - 1, item)
                                saveOrder(m)
                            }
                        },
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = if (idx > 0) 0.10f else 0.03f)),
                    ) {
                        Text("↑", color = Color.White.copy(alpha = if (idx > 0) 0.9f else 0.25f), fontSize = 12.sp)
                    }
                    PressScaleButton(
                        onClick = {
                            if (idx < enabledList.lastIndex) {
                                val m = enabledList.toMutableList()
                                val item = m.removeAt(idx)
                                m.add(idx + 1, item)
                                saveOrder(m)
                            }
                        },
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = if (idx < enabledList.lastIndex) 0.10f else 0.03f)),
                    ) {
                        Text("↓", color = Color.White.copy(alpha = if (idx < enabledList.lastIndex) 0.9f else 0.25f), fontSize = 12.sp)
                    }
                }
                val canDisable = enabledList.size > 1
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(26.dp)
                        .clip(CircleShape)
                        .background(if (canDisable) Color.White else Color.White.copy(alpha = 0.55f))
                        .clickable(
                            enabled = canDisable,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            saveOrder(enabledList.filterNot { it == page })
                        }
                        .padding(3.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = 18.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Black),
                    )
                }
            }
        }
    }

    if (disabledList.isNotEmpty()) {
        SettingsSectionHeader("HIDDEN SCREENS (${disabledList.size})")
        SettingsGroupCard {
            disabledList.forEachIndexed { idx, page ->
                if (idx > 0) SettingsHairline()
                SettingsToggleItem(
                    title = page.label,
                    subtitle = page.subtitle,
                    checked = false,
                ) { turnOn ->
                    if (turnOn) saveOrder(enabledList + page)
                }
            }
        }
    }
}

@Composable
private fun LayoutGridPicker(selected: Int, onSelect: (Int) -> Unit) {
    val row1 = listOf(1 to "1 · Dock", 2 to "2 · Split", 3 to "3 · Lyrics")
    val row2 = listOf(4 to "4 · Typography", 5 to "5 · MV")
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(row1, row2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { (mode, label) ->
                    val active = selected == mode
                    val bg by animateColorAsState(
                        targetValue = if (active) Color.White else Color.White.copy(alpha = 0.08f),
                        animationSpec = tween(200, easing = AppleFluidEasing),
                        label = "lgrid_bg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (active) Color.Black else Color.White.copy(alpha = 0.80f),
                        animationSpec = tween(200, easing = AppleFluidEasing),
                        label = "lgrid_fg",
                    )
                    PressScaleButton(
                        onClick = { onSelect(mode) },
                        pressedScale = 0.94f,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(bg),
                    ) {
                        Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> SegmentedSettingRow(
    title: String,
    subtitle: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = Color.White.copy(alpha = 0.48f), fontSize = 11.sp, fontWeight = FontWeight.Normal)
        Spacer(Modifier.height(10.dp))
        val isScrollable = options.size > 4
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isScrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (key, label) ->
                val active = selected == key
                val bg by animateColorAsState(
                    targetValue = if (active) Color.White else Color.White.copy(alpha = 0.08f),
                    animationSpec = tween(200, easing = AppleFluidEasing),
                    label = "seg_bg",
                )
                val fg by animateColorAsState(
                    targetValue = if (active) Color.Black else Color.White.copy(alpha = 0.78f),
                    animationSpec = tween(200, easing = AppleFluidEasing),
                    label = "seg_fg",
                )
                PressScaleButton(
                    onClick = { onSelect(key) },
                    pressedScale = 0.94f,
                    modifier = (if (isScrollable) Modifier else Modifier.weight(1f))
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
                        .then(if (isScrollable) Modifier.padding(horizontal = 13.dp) else Modifier),
                ) {
                    Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun FrostedGlassPillButton(
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    PressScaleButton(
        onClick = onClick,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0xFF141416))
            .border(0.6.dp, Color(0x1CFFFFFF), CircleShape),
        content = content,
    )
}

@Composable
private fun SettingsSectionHeader(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.42f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.1.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0C0C0D))
            .border(0.6.dp, Color(0x14FFFFFF), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 4.dp),
        content = content,
    )
}

@Composable
private fun SettingsHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(Color(0x10FFFFFF)),
    )
}

@Composable
private fun SettingsToggleItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onCheckedChange(!checked) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = Color.White.copy(alpha = 0.48f), fontSize = 11.sp, fontWeight = FontWeight.Normal)
        }
        val trackColor by animateColorAsState(
            targetValue = if (checked) Color.White else Color.White.copy(alpha = 0.16f),
            animationSpec = tween(220, easing = AppleFluidEasing),
            label = "sw_t",
        )
        val thumbColor by animateColorAsState(
            targetValue = if (checked) Color.Black else Color.White.copy(alpha = 0.82f),
            animationSpec = tween(220, easing = AppleFluidEasing),
            label = "sw_th",
        )
        val thumbOffset by animateDpAsState(
            targetValue = if (checked) 18.dp else 0.dp,
            animationSpec = tween(240, easing = AppleFluidEasing),
            label = "sw_o",
        )
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(26.dp)
                .clip(CircleShape)
                .background(trackColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onCheckedChange(!checked) }
                .padding(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}

@Composable
private fun SettingsSliderItem(
    label: String,
    valueLabel: String,
    fraction: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        SolenneInlineSlider(
            value = fraction,
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            label = label,
            valueLabel = valueLabel,
            showTicks = true,
            trackColor = Color.White.copy(alpha = 0.06f),
            borderColor = Color.White.copy(alpha = 0.09f),
            fillColor = Color.White.copy(alpha = 0.16f),
            handleColor = Color.White,
            textColor = Color.White,
            cornerRadius = 10.dp,
            height = 40.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
