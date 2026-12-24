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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
 * Dedicated full-screen Portrait Settings page with clean iOS-style vertical list navigation.
 */
@Composable
fun CategorizedSettingsOverlay(
    isLandscape: Boolean,
    settings: SolenneSettings,
    currentTrack: TrackInfo? = null,
    onImportLocalLyrics: (String, String) -> LyricsResult? = { _, _ -> null },
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
    onClose: () -> Unit,
    onUnpair: () -> Unit,
) {
    var activeSection by remember { mutableStateOf<SettingsSection?>(null) }

    // Hardware Back returns to root Settings list first, then closes Settings
    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060607))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = if (isLandscape) 32.dp else 20.dp, vertical = 18.dp),
        ) {
            // Header bar: Root "Settings" or Detail "← Settings / Section Title"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (activeSection == null) {
                    Text(
                        "Settings",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FrostedGlassPillButton(onClick = { activeSection = null }) {
                            Text(
                                "← Back",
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
                        )
                    }
                }
                FrostedGlassPillButton(onClick = onClose) {
                    Text(
                        "Done",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Silky drill-down transition between Settings Root List and Section Detail Page
            AnimatedContent(
                targetState = activeSection,
                transitionSpec = {
                    if (targetState != null) {
                        (fadeIn(tween(200, easing = AppleFluidEasing)) +
                            slideInHorizontally(tween(240, easing = AppleFluidEasing)) { it / 6 }) togetherWith
                            (fadeOut(tween(150, easing = AppleFluidEasing)) +
                                slideOutHorizontally(tween(200, easing = AppleFluidEasing)) { -it / 10 })
                    } else {
                        (fadeIn(tween(200, easing = AppleFluidEasing)) +
                            slideInHorizontally(tween(240, easing = AppleFluidEasing)) { -it / 6 }) togetherWith
                            (fadeOut(tween(150, easing = AppleFluidEasing)) +
                                slideOutHorizontally(tween(200, easing = AppleFluidEasing)) { it / 10 })
                    }
                },
                label = "settings_nav_body",
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { section ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (section == null) {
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
                    } else {
                        when (section) {
                            SettingsSection.MUSIC_LOOK -> LookAndLayoutsTab(settings, onPreview, onCommit)
                            SettingsSection.LYRICS -> LyricsCustomizationTab(settings, currentTrack, onImportLocalLyrics, onPreview, onCommit)
                            SettingsSection.FACES_STANDBY -> StandByAndPcTab(settings, onPreview, onCommit, onUnpair)
                            SettingsSection.SCREENS -> ScreensSettingsTab(settings, onCommit)
                            SettingsSection.CONTROLS -> ControlsAndGesturesTab(settings, onCommit)
                        }
                    }
                    Spacer(Modifier.height(36.dp))
                }
            }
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
            // LAYOUTS 1, 2, 3 ONLY: Clean standard fonts (SF Pro, Google Sans, Inter, Custom)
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
                    "sf_pro" to "SF Pro",
                    "google_sans" to "Google Sans",
                    "inter" to "Inter",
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
                    subtitle = "Pure full-bleed Links, Editorial, Collage, or Flight",
                    options = listOf(
                        "links" to "Links",
                        "editorial" to "Editorial",
                        "collage" to "Collage",
                        "flight" to "Flight",
                    ),
                    selected = if (settings.cinemaAnimMode in listOf("links", "editorial", "collage", "flight")) settings.cinemaAnimMode else "editorial",
                    onSelect = { m -> onCommit(settings.copy(cinemaAnimMode = m)) },
                )
            } else {
                SegmentedSettingRow(
                    title = "MV Overlay",
                    subtitle = "Kinetic Flow, Links typography, or clean video only",
                    options = listOf(
                        "flow" to "Flow",
                        "links" to "Links",
                        "off" to "Off",
                    ),
                    selected = if (settings.mvAnimMode in listOf("flow", "links", "off")) settings.mvAnimMode else "flow",
                    onSelect = { m -> onCommit(settings.copy(mvAnimMode = m)) },
                )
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
                            val raw = syncCtx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                ?: return@runCatching null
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
            subtitle = "Smoothly fade to Music when playback starts or is detected on launch",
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
