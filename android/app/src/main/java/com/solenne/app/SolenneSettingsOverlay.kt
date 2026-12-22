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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import android.graphics.Color as AndroidColor
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalContext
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
    val tabs = listOf("Look", "Lyrics", "Controls", "StandBy", "Screens")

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
                        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Normal, maxLines = 1)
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
                        3 -> StandByAndPcTab(settings, onPreview, onCommit, onUnpair)
                        else -> ScreensSettingsTab(settings, onCommit)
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
    SettingsSectionHeader("DOCK LAYOUT (8 PRESETS)")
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
            subtitle = "Minimal, frosted glass, vinyl turntable, cassette, or CD player",
            options = listOf(
                "minimal" to "Minimal",
                "glass" to "Glass",
                "vinyl" to "Vinyl",
                "cassette" to "Cassette",
                "cd" to "CD",
            ),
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
        SegmentedSettingRow(
            title = "Background Style",
            subtitle = "Slow 18 FPS 3-color album mesh gradient, static blurred cover, or pure black",
            options = listOf("mesh" to "Mesh", "blur" to "Blur", "black" to "Black"),
            selected = settings.bgStyle,
            onSelect = { style ->
                onCommit(settings.copy(bgStyle = style, useBlurredBg = style != "black"))
            },
        )
        AnimatedVisibility(
            visible = settings.bgStyle != "black",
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
        SettingsHairline()
        val fontCtx = LocalContext.current
        val fontImportScope = rememberCoroutineScope()
        var fontImportStatus by remember { mutableStateOf<String?>(null) }
        val customFontVer = SolenneCustomFontManager.versionState.intValue
        val importedFontFamily = remember(customFontVer) {
            SolenneCustomFontManager.getCustomFontFamily(fontCtx)
        }
        val fontFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                fontImportStatus = "Importing…"
                fontImportScope.launch {
                    val importedName = withContext(Dispatchers.IO) {
                        SolenneCustomFontManager.importFontFromUri(fontCtx, uri)
                    }
                    if (importedName != null) {
                        onCommit(settings.copy(lyricsFontMode = "custom", lyricsCustomFontName = importedName))
                        fontImportStatus = "Loaded $importedName"
                    } else {
                        fontImportStatus = "Invalid .ttf / .otf file"
                    }
                }
            }
        }

        SegmentedSettingRow(
            title = "Lyrics Font",
            subtitle = "Single (pick 1 of 12), Random mixed, or Custom (.ttf / .otf file)",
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
                        text = if (settings.lyricsCustomFontName.isNotBlank() && importedFontFamily != null) {
                            settings.lyricsCustomFontName
                        } else {
                            "No custom font imported"
                        },
                        fontFamily = importedFontFamily ?: androidx.compose.ui.text.font.FontFamily.SansSerif,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = fontImportStatus ?: "Import any .ttf or .otf file from phone storage",
                        color = Color.White.copy(alpha = 0.48f),
                        fontSize = 11.sp,
                    )
                }
                PressScaleButton(
                    onClick = {
                        fontFilePicker.launch(
                            arrayOf(
                                "font/ttf",
                                "font/otf",
                                "application/x-font-ttf",
                                "application/x-font-opentype",
                                "application/octet-stream",
                                "*/*",
                            )
                        )
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = if (importedFontFamily != null) "Replace .ttf/.otf" else "Import .ttf/.otf",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        SettingsHairline()
        SegmentedSettingRow(
            title = "Lyrics Color",
            subtitle = "Single (curated swatch), Random palette, or Custom color sliders",
            options = listOf("single" to "Single", "random" to "Random", "custom" to "Custom"),
            selected = settings.lyricsColorMode,
            onSelect = { m -> onCommit(settings.copy(lyricsColorMode = m)) },
        )
        AnimatedVisibility(
            visible = settings.lyricsColorMode == "single",
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SOLENNE_LYRICS_COLOR_PRESETS.forEach { (hex, _) ->
                    val isSelected = settings.lyricsSingleColorHex == hex
                    val swatch = Color(hex)
                    PressScaleButton(
                        onClick = { onCommit(settings.copy(lyricsSingleColorHex = hex)) },
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (isSelected) 2.2.dp else 0.8.dp,
                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape,
                            ),
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                            )
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = settings.lyricsColorMode == "custom",
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            val curArgb = settings.lyricsCustomColorHex.toInt()
            val hsv = remember(curArgb) {
                FloatArray(3).also { AndroidColor.colorToHSV(curArgb, it) }
            }
            val hexStr = remember(curArgb) {
                String.format("#%06X", curArgb and 0xFFFFFF)
            }
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Custom Color", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(settings.lyricsCustomColorHex))
                                .border(1.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                        )
                        Text(
                            text = hexStr,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                SettingsSliderItem(
                    label = "Hue",
                    valueLabel = "${hsv[0].toInt()}°",
                    fraction = (hsv[0] / 360f).coerceIn(0f, 1f),
                    onChange = { f ->
                        val nextHex = (AndroidColor.HSVToColor(floatArrayOf((f * 360f).coerceIn(0f, 359f), hsv[1], hsv[2])).toLong() and 0xFFFFFFFFL) or 0xFF000000L
                        onPreview(settings.copy(lyricsCustomColorHex = nextHex))
                    },
                    onFinish = { onCommit(settings) },
                )
                SettingsSliderItem(
                    label = "Saturation",
                    valueLabel = "${(hsv[1] * 100f).toInt()}%",
                    fraction = hsv[1].coerceIn(0f, 1f),
                    onChange = { f ->
                        val nextHex = (AndroidColor.HSVToColor(floatArrayOf(hsv[0], f.coerceIn(0f, 1f), hsv[2])).toLong() and 0xFFFFFFFFL) or 0xFF000000L
                        onPreview(settings.copy(lyricsCustomColorHex = nextHex))
                    },
                    onFinish = { onCommit(settings) },
                )
                SettingsSliderItem(
                    label = "Brightness",
                    valueLabel = "${(hsv[2] * 100f).toInt()}%",
                    fraction = ((hsv[2] - 0.30f) / 0.70f).coerceIn(0f, 1f),
                    onChange = { f ->
                        val v = (0.30f + f * 0.70f).coerceIn(0.30f, 1f)
                        val nextHex = (AndroidColor.HSVToColor(floatArrayOf(hsv[0], hsv[1], v)).toLong() and 0xFFFFFFFFL) or 0xFF000000L
                        onPreview(settings.copy(lyricsCustomColorHex = nextHex))
                    },
                    onFinish = { onCommit(settings) },
                )
            }
        }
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
                    subtitle = "Smooth, Karaoke, Char, Sharp, Typography, or Links (Kinetic Network)",
                    options = listOf(
                        "smooth" to "Smooth",
                        "karaoke" to "Karaoke",
                        "character" to "Char",
                        "sharp" to "Sharp",
                        "typography" to "Typography",
                        "links" to "Links",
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
        SettingsToggleItem("Artwork Gestures", "Double-tap artwork to Play/Pause", settings.artworkGesturesEnabled) { v ->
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
        SettingsToggleItem(
            title = "Dock Mode",
            subtitle = "Gently dim clock & background when PC locks or goes idle",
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
                    subtitle = "Dim clock after no PC or screen activity",
                    options = listOf(0 to "Off", 30 to "30s", 60 to "1m", 120 to "2m", 300 to "5m"),
                    selected = settings.dockIdleTimeoutSec,
                    onSelect = { sec -> onCommit(settings.copy(dockIdleTimeoutSec = sec)) },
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
                                SolenneOnPhoneVideoDownloader.clearAllCaches(context)
                            }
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
    val row1 = listOf(1 to "1 · Classic", 2 to "2 · Split", 3 to "3 · Lyrics")
    val row2 = listOf(4 to "4 · StandBy", 5 to "5 · Center", 6 to "6 · Cinema")
    val row3 = listOf(7 to "7 · Music Video")
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(row1, row2, row3).forEach { rowItems ->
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
