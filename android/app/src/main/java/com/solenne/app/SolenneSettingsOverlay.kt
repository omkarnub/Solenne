package com.solenne.app

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Clean, Apple-style 4-category tabbed Settings Overlay:
 * 0 = Look & Layouts | 1 = Lyrics | 2 = Controls | 3 = StandBy & PC
 */
@Composable
fun CategorizedSettingsOverlay(
    isLandscape: Boolean,
    settings: SolenneSettings,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
    onClose: () -> Unit,
    onUnpair: () -> Unit,
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Look", "Lyrics", "Controls", "StandBy")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF508080A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isLandscape) 34.dp else 20.dp, vertical = 18.dp),
        ) {
            // Header row + Done button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Settings",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = (-0.4).sp,
                )
                FrostedGlassPillButton(onClick = onClose) {
                    Text(
                        "Done",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 4-Category Frosted Glass Segmented Tab Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tabs.forEachIndexed { index, label ->
                    val selected = activeTab == index
                    val bg by animateColorAsState(
                        targetValue = if (selected) Color.White.copy(alpha = 0.18f) else Color.Transparent,
                        animationSpec = tween(220, easing = AppleFluidEasing),
                        label = "tab_bg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.54f),
                        animationSpec = tween(220, easing = AppleFluidEasing),
                        label = "tab_fg",
                    )
                    PressScaleButton(
                        onClick = { activeTab = index },
                        pressedScale = 0.95f,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bg)
                            .then(
                                if (selected) Modifier.border(0.6.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(10.dp))
                                else Modifier,
                            ),
                    ) {
                        Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Normal)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Tab Content with silky AnimatedContent transition
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    (fadeIn(tween(220, easing = AppleFluidEasing)) +
                        slideInVertically(tween(240, easing = AppleFluidEasing)) { 10 }) togetherWith
                        fadeOut(tween(140, easing = AppleFluidEasing))
                },
                label = "settings_tab_body",
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when (tab) {
                        0 -> LookAndLayoutsTab(settings, onPreview, onCommit)
                        1 -> LyricsCustomizationTab(settings, onPreview, onCommit)
                        2 -> ControlsAndGesturesTab(settings, onCommit)
                        else -> StandByAndPcTab(settings, onPreview, onCommit, onUnpair)
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
    }
}

@Composable
private fun LookAndLayoutsTab(
    settings: SolenneSettings,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("DOCK LAYOUT (6 PRESETS)")
    SettingsGroupCard {
        LayoutGridPicker(
            selected = settings.layoutMode,
            onSelect = { m -> onCommit(settings.copy(layoutMode = m)) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Auto Fallback on No Lyrics",
            subtitle = "Switch to Classic or StandBy when a track or local media has no lyrics, and return automatically",
            checked = settings.autoFallbackNoLyrics,
        ) { v ->
            onCommit(settings.copy(autoFallbackNoLyrics = v))
        }
        AnimatedVisibility(
            visible = settings.autoFallbackNoLyrics,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SegmentedSettingRow(
                    title = "No-Lyrics Fallback Style",
                    subtitle = "Layout used while playing tracks or random media without lyrics",
                    options = listOf(1 to "1 · Classic", 4 to "4 · StandBy"),
                    selected = settings.noLyricsFallbackLayout,
                    onSelect = { f -> onCommit(settings.copy(noLyricsFallbackLayout = f)) },
                )
            }
        }
    }

    SettingsSectionHeader("ALBUM ART & STYLE")
    SettingsGroupCard {
        SegmentedSettingRow(
            title = "Cover Style",
            subtitle = "Minimal borderless, frosted glass frame, or grooved vinyl",
            options = listOf("minimal" to "Minimal", "glass" to "Glass", "vinyl" to "Vinyl"),
            selected = settings.coverStyle,
            onSelect = { s -> onCommit(settings.copy(coverStyle = s)) },
        )
        SettingsHairline()
        SettingsToggleItem("Animated Apple Music Art", "Loop motion covers from Apple Music catalog", settings.animatedArtEnabled) { v ->
            onCommit(settings.copy(animatedArtEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("High-Res Album Art", "Load 1200px cover over Wi-Fi", settings.highResArtEnabled) { v ->
            onCommit(settings.copy(highResArtEnabled = v))
        }
        SettingsHairline()
        SettingsSliderItem(
            label = "Artwork Corners",
            valueLabel = "${settings.artCornerDp}dp",
            fraction = (settings.artCornerDp / 36f).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(artCornerDp = (f * 36f).toInt().coerceIn(0, 36))) },
            onFinish = { onCommit(settings) },
        )
    }

    SettingsSectionHeader("AMBIENT BACKGROUND")
    SettingsGroupCard {
        SettingsToggleItem("Blurred Cover Glow", "Static low-CPU ambient backdrop", settings.useBlurredBg) { v ->
            onCommit(settings.copy(useBlurredBg = v))
        }
        AnimatedVisibility(
            visible = settings.useBlurredBg,
            enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(200, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SettingsSliderItem(
                    label = "Background Dimming",
                    valueLabel = "${(settings.bgDimAlpha * 100).toInt()}%",
                    fraction = ((settings.bgDimAlpha - 0.35f) / (0.92f - 0.35f)).coerceIn(0f, 1f),
                    onChange = { f -> onPreview(settings.copy(bgDimAlpha = 0.35f + f * (0.92f - 0.35f))) },
                    onFinish = { onCommit(settings) },
                )
            }
        }
        SettingsHairline()
        SettingsToggleItem("Dynamic Accent Tint", "Tint bars & glow from album art palette", settings.dynamicAccentEnabled) { v ->
            onCommit(settings.copy(dynamicAccentEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Subtle Source Label", "Show playing app name (Spotify, Brave, VLC) below artist", settings.showSourceLabel) { v ->
            onCommit(settings.copy(showSourceLabel = v))
        }
    }
}

@Composable
private fun LyricsCustomizationTab(
    settings: SolenneSettings,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("TYPOGRAPHY & ALIGNMENT")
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
    }

    SettingsSectionHeader("MORPHE WORD SYNC & TIMING")
    SettingsGroupCard {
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
                    title = "Word Animation Mode",
                    subtitle = "Morphe modes: Smooth Apple sweep, Karaoke, Character, Sharp",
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
        SettingsHairline()
        SettingsSliderItem(
            label = "Sync Timing Offset",
            valueLabel = "${if (settings.lyricsOffsetMs >= 0) "+" else ""}${"%.1f".format(settings.lyricsOffsetMs / 1000f)}s",
            fraction = ((settings.lyricsOffsetMs + 2000f) / 4000f).coerceIn(0f, 1f),
            onChange = { f ->
                val ms = (((f * 4000f) - 2000f) / 100f).toInt() * 100
                onPreview(settings.copy(lyricsOffsetMs = ms.coerceIn(-2000, 2000)))
            },
            onFinish = { onCommit(settings) },
        )
    }

    SettingsSectionHeader("MORPHE FOCUS & DISPLAY")
    SettingsGroupCard {
        SettingsToggleItem("Focus Spotlight", "Dim inactive lines by distance so active line pops", settings.lyricsFocusSpotlight) { v ->
            onCommit(settings.copy(lyricsFocusSpotlight = v))
        }
        SettingsHairline()
        SettingsToggleItem("Blur Inactive Lines", "Soft GPU depth-of-field blur on other lines", settings.lyricsBlurInactive) { v ->
            onCommit(settings.copy(lyricsBlurInactive = v))
        }
        SettingsHairline()
        SettingsToggleItem("Active Line Scale", "Gently enlarge the currently sung line", settings.lyricsLineScale) { v ->
            onCommit(settings.copy(lyricsLineScale = v))
        }
        SettingsHairline()
        SettingsToggleItem("Hide Played Lines", "Fade out lines after they finish", settings.lyricsHidePlayed) { v ->
            onCommit(settings.copy(lyricsHidePlayed = v))
        }
        SettingsHairline()
        SettingsToggleItem("Hide Unplayed Lines", "Keep upcoming lines hidden until sung", settings.lyricsHideUnplayed) { v ->
            onCommit(settings.copy(lyricsHideUnplayed = v))
        }
        SettingsHairline()
        SettingsToggleItem("Instrumental Gap Dots", "Pulsing dots during intros and breaks", settings.lyricsGapDots) { v ->
            onCommit(settings.copy(lyricsGapDots = v))
        }
        SettingsHairline()
        SettingsToggleItem("Tap Line to Seek", "Tap any lyric line to jump to that timestamp", settings.lyricsTapToSeek) { v ->
            onCommit(settings.copy(lyricsTapToSeek = v))
        }
    }
}

@Composable
private fun ControlsAndGesturesTab(
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("PLAYBACK & GESTURES")
    SettingsGroupCard {
        SettingsToggleItem("Shuffle & Repeat", "Show shuffle and loop glass buttons", settings.showShuffleRepeat) { v ->
            onCommit(settings.copy(showShuffleRepeat = v))
        }
        SettingsHairline()
        SettingsToggleItem("Pause When Muted", "Auto-pause PC at 0% or mute, resume on unmute", settings.pauseWhenMutedEnabled) { v ->
            onCommit(settings.copy(pauseWhenMutedEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Soft Volume Fade", "Smoothly fade PC volume out on pause and back in on play", settings.softVolumeFadeEnabled) { v ->
            onCommit(settings.copy(softVolumeFadeEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Artwork Gestures", "Slide left/right for Next/Prev, double-tap Play", settings.artworkGesturesEnabled) { v ->
            onCommit(settings.copy(artworkGesturesEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Poster Edge Volume", "Slide up/down on left edge in Poster Mode to adjust volume", settings.edgeVolumeGestureEnabled) { v ->
            onCommit(settings.copy(edgeVolumeGestureEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Poster Edge Brightness", "Slide up/down on right edge in Poster Mode to adjust screen brightness", settings.edgeBrightnessGestureEnabled) { v ->
            onCommit(settings.copy(edgeBrightnessGestureEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem("Double-Tap Seek", "Double-tap left/right side of artwork to rewind or skip", settings.doubleTapSeekEnabled) { v ->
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
            title = "Auto Desk Night Clock",
            subtitle = "Fade to pure-black clock, date & battery when paused or PC is off",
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
                    title = "Night Clock Delay",
                    subtitle = "Wait time after pausing before Night Clock fades in",
                    options = listOf(12 to "12s", 30 to "30s", 60 to "60s", 120 to "2m"),
                    selected = settings.nightClockDelaySec,
                    onSelect = { sec -> onCommit(settings.copy(nightClockDelaySec = sec)) },
                )
            }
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

    SettingsSectionHeader("CONNECTION")
    PressScaleButton(
        onClick = onUnpair,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFFF453A).copy(alpha = 0.12f))
            .border(0.6.dp, Color(0xFFFF453A).copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
    ) {
        Text("Unpair PC", color = Color(0xFFFF6961), fontSize = 14.sp, fontWeight = FontWeight.Normal)
    }
}

@Composable
private fun LayoutGridPicker(selected: Int, onSelect: (Int) -> Unit) {
    val row1 = listOf(1 to "1 · Classic", 2 to "2 · Split", 3 to "3 · Lyrics")
    val row2 = listOf(4 to "4 · StandBy", 5 to "5 · Center", 6 to "6 · Cinema")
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
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg),
                ) {
                    Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Normal)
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
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.08f)),
                ),
            )
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.09f)),
                ),
                shape = CircleShape,
            ),
        content = content,
    )
}

@Composable
private fun SettingsSectionHeader(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.42f),
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 1.1.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .border(0.6.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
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
            .background(Color.White.copy(alpha = 0.08f)),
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
                    .offset(x = thumbOffset)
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
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Normal)
            Text(
                valueLabel,
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
            )
        }
        Spacer(Modifier.height(6.dp))
        SolenneScrubber(
            value = fraction,
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
