package com.solenne.app

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "solenne_settings")

data class SolenneSettings(
    // Look & Layout
    val layoutMode: Int = 1,                      // 1=Classic, 2=Split, 3=Lyrics, 4=StandBy, 5=Center, 6=Cinema, 7=Video
    val retroDeckStyle: String = "vinyl",         // "vinyl", "cassette", "cd"
    val autoFallbackNoLyrics: Boolean = true,     // Auto-switch to Classic/StandBy when track/local media has no lyrics
    val noLyricsFallbackLayout: Int = 1,          // 1=Classic, 4=StandBy
    val coverStyle: String = "minimal",           // "minimal", "glass", "vinyl", "cassette", "cd"
    val animatedArtEnabled: Boolean = true,       // Apple Music animated album covers
    val highResArtEnabled: Boolean = true,
    val artCornerDp: Int = 22,
    val useBlurredBg: Boolean = true,
    val bgStyle: String = "mesh",                 // "mesh", "blur", "black"
    val bgDimAlpha: Float = 0.72f,
    val dynamicAccentEnabled: Boolean = true,
    val showSourceLabel: Boolean = true,

    // Morphe Lyrics Studio (1-to-1 with Morphe Settings.java)
    val lyricsSizeSp: Int = 22,                   // 14..36sp
    val lyricsSpacingDp: Int = 16,                // 8..32dp
    val lyricsAlignment: String = "center",       // "left", "center", "right"
    val lyricsRomanizedMode: String = "off",      // "off", "below", "replace"
    val lyricsWordSync: Boolean = true,           // LYRICS_WORD_SYNC
    val lyricsAnimMode: String = "smooth",        // "smooth", "karaoke", "character", "sharp"
    val lyricsOffsetMs: Int = 0,                  // -2000..+2000ms
    val lyricsFocusSpotlight: Boolean = true,     // LYRICS_FOCUS_SPOTLIGHT
    val lyricsBlurInactive: Boolean = true,       // LYRICS_BLUR_INACTIVE (Android 12+ GPU blur)
    val lyricsLineScale: Boolean = true,          // LYRICS_LINE_SCALE
    val lyricsHidePlayed: Boolean = false,        // LYRICS_HIDE_PLAYED
    val lyricsHideUnplayed: Boolean = false,      // LYRICS_HIDE_UNPLAYED
    val lyricsGapDots: Boolean = true,            // LYRICS_GAP_DOTS
    val lyricsTapToSeek: Boolean = true,          // LYRICS_TAP_TO_SEEK
    val lyricsFontMode: String = "random",        // "single" (1 of 12), "random", "custom" (.ttf/.otf)
    val lyricsCustomFont: String = "audex",       // chosen single font id from SOLENNE_KINETIC_FONTS
    val lyricsCustomFontName: String = "",        // display name of imported .ttf/.otf file
    val lyricsColorMode: String = "single",       // "single" (swatch), "random", "custom" (HSL picker)
    val lyricsSingleColorHex: Long = 0xFFFFFFFFL, // chosen single swatch hex
    val lyricsCustomColorHex: Long = 0xFF5EEAD4L, // chosen custom HSL hex

    // Controls & Gestures
    val showShuffleRepeat: Boolean = true,
    val pauseWhenMutedEnabled: Boolean = false,
    val softVolumeFadeEnabled: Boolean = true,
    val artworkGesturesEnabled: Boolean = true,
    val edgeVolumeGestureEnabled: Boolean = true,
    val edgeBrightnessGestureEnabled: Boolean = true,
    val doubleTapSeekEnabled: Boolean = true,
    val doubleTapSeekSec: Int = 10,               // 5, 10, 15s
    val posterModeEnabled: Boolean = true,
    val autoPosterDelaySec: Int = 0,              // 0=Off, 15, 30, 60s
    val hwVolumeKeysEnabled: Boolean = true,
    val showRemainingTime: Boolean = false,

    // StandBy & Desk
    val standbyClockEnabled: Boolean = true,
    val standbyClockSizeSp: Int = 24,             // 16..52sp
    val clock24Hour: Boolean = false,             // false=12h (h:mm), true=24h (HH:mm)
    val idleAutoDimSec: Int = 0,                  // 0=Off, 15, 30, 60
    val nightClockModeEnabled: Boolean = true,    // Pure-black desk clock + date + battery when idle/paused
    val nightClockDelaySec: Int = 12,             // 12, 30, 60, 120s
    val dockModeEnabled: Boolean = true,          // Gently dim clock + background when PC locks or idle
    val dockDimOnPcLock: Boolean = true,          // Dim immediately on Windows Lock (Win+L)
    val dockIdleTimeoutSec: Int = 60,             // 0=Off, 30, 60, 120, 300s

    // Swipeable Screens & Scratchpad (v6.0)
    val enabledPages: String = SolennePage.DEFAULT_CSV,
    val scratchpadNote: String = "",

    // Lock Screen & StandBy Clock Studio (v6.3)
    val clockFaceLocal: String = "",
    val clockBgModeLocal: String = "",
    val clockBgPresetLocal: String = "",
    val clockFontLocal: String = "",
    val clockDigitStyleLocal: String = "",
    val clockAccentLocal: String = "",
    val clockCustomHue: Float = -1f,          // -1 = use swatch/auto, 0..360 = custom hue
    val clockOpacity: Int = 100,              // 15..100
    val clockWeight: Int = 700,               // 100..900
    val clockScale: Float = 1.0f,             // 0.55..1.85
    val clockStretchY: Float = 1.0f,          // 0.75..1.85
    val clockOffsetX: Float = 0f,             // dp
    val clockOffsetY: Float = 0f,             // dp
    val clockBgDimLocal: Int = -1,            // -1 = use PC, 0..85
    val clockBgBlurDp: Int = 0,               // 0..24dp
    val clockDepthEnabled: Boolean = false,
    val clockDepthThreshold: Int = 52,        // 10..90
    val clockShowDate: Boolean = true,
    val clockShowWeather: Boolean = true,
    val clockShowHourlyLocal: Boolean = true,
    val clockShowNowPlayingLocal: Boolean = true,
    val clockNightRedLocal: Boolean = true,

)

class SettingsStore(private val context: Context) {
    private object Keys {
        val LAYOUT_MODE = intPreferencesKey("ui_layout_mode")
        val RETRO_DECK_STYLE = stringPreferencesKey("ui_retro_deck_style")
        val AUTO_FALLBACK_NO_LYRICS = booleanPreferencesKey("ui_auto_fallback_no_lyrics")
        val NO_LYRICS_FALLBACK_LAYOUT = intPreferencesKey("ui_no_lyrics_fallback_layout")
        val COVER_STYLE = stringPreferencesKey("ui_cover_style")
        val ANIMATED_ART = booleanPreferencesKey("ui_animated_art")
        val HIGH_RES_ART = booleanPreferencesKey("ui_high_res_art")
        val ART_CORNER = intPreferencesKey("ui_art_corner_dp")
        val BLUR_BG = booleanPreferencesKey("ui_use_blurred_bg")
        val BG_STYLE = stringPreferencesKey("ui_bg_style")
        val BG_DIM = floatPreferencesKey("ui_bg_dim_alpha")
        val DYNAMIC_ACCENT = booleanPreferencesKey("ui_dynamic_accent")
        val SHOW_SOURCE_LABEL = booleanPreferencesKey("ui_show_source_label")

        val LYRICS_SIZE = intPreferencesKey("ui_lyrics_size_sp")
        val LYRICS_SPACING = intPreferencesKey("ui_lyrics_spacing_dp")
        val LYRICS_ALIGN = stringPreferencesKey("ui_lyrics_alignment")
        val LYRICS_ROMANIZED = stringPreferencesKey("ui_lyrics_romanized_mode")
        val LYRICS_WORD_SYNC = booleanPreferencesKey("ui_lyrics_word_sync")
        val LYRICS_ANIM = stringPreferencesKey("ui_lyrics_anim_mode")
        val LYRICS_OFFSET = intPreferencesKey("ui_lyrics_offset_ms")
        val LYRICS_SPOTLIGHT = booleanPreferencesKey("ui_lyrics_focus_spotlight")
        val LYRICS_BLUR_INACTIVE = booleanPreferencesKey("ui_lyrics_blur_inactive")
        val LYRICS_SCALE = booleanPreferencesKey("ui_lyrics_line_scale")
        val LYRICS_HIDE_PLAYED = booleanPreferencesKey("ui_lyrics_hide_played")
        val LYRICS_HIDE_UNPLAYED = booleanPreferencesKey("ui_lyrics_hide_unplayed")
        val LYRICS_GAP_DOTS = booleanPreferencesKey("ui_lyrics_gap_dots")
        val LYRICS_TAP_SEEK = booleanPreferencesKey("ui_lyrics_tap_seek")
        val LYRICS_FONT_MODE = stringPreferencesKey("ui_lyrics_font_mode")
        val LYRICS_CUSTOM_FONT = stringPreferencesKey("ui_lyrics_custom_font")
        val LYRICS_CUSTOM_FONT_NAME = stringPreferencesKey("ui_lyrics_custom_font_name")
        val LYRICS_COLOR_MODE = stringPreferencesKey("ui_lyrics_color_mode")
        val LYRICS_SINGLE_COLOR = longPreferencesKey("ui_lyrics_single_color")
        val LYRICS_CUSTOM_COLOR = longPreferencesKey("ui_lyrics_custom_color")

        val SHOW_SHUFFLE_REPEAT = booleanPreferencesKey("ui_show_shuffle_repeat")
        val PAUSE_WHEN_MUTED = booleanPreferencesKey("ui_pause_when_muted")
        val SOFT_VOL_FADE = booleanPreferencesKey("ui_soft_vol_fade")
        val ART_GESTURES = booleanPreferencesKey("ui_artwork_gestures")
        val EDGE_VOL_GESTURE = booleanPreferencesKey("ui_edge_vol_gesture")
        val EDGE_BRIGHTNESS_GESTURE = booleanPreferencesKey("ui_edge_brightness_gesture")
        val DOUBLE_TAP_SEEK = booleanPreferencesKey("ui_double_tap_seek")
        val DOUBLE_TAP_SEEK_SEC = intPreferencesKey("ui_double_tap_seek_sec")
        val POSTER_MODE = booleanPreferencesKey("ui_poster_mode")
        val AUTO_POSTER_DELAY_SEC = intPreferencesKey("ui_auto_poster_delay_sec")
        val HW_VOL_KEYS = booleanPreferencesKey("ui_hw_vol_keys")
        val REMAINING_TIME = booleanPreferencesKey("ui_show_remaining_time")

        val STANDBY_CLOCK = booleanPreferencesKey("ui_standby_clock")
        val STANDBY_CLOCK_SIZE = intPreferencesKey("ui_standby_clock_size_sp")
        val CLOCK_24H = booleanPreferencesKey("ui_clock_24h")
        val IDLE_DIM_SEC = intPreferencesKey("ui_idle_auto_dim_sec")
        val NIGHT_CLOCK_MODE = booleanPreferencesKey("ui_night_clock_mode")
        val NIGHT_CLOCK_DELAY_SEC = intPreferencesKey("ui_night_clock_delay_sec")
        val DOCK_MODE_ENABLED = booleanPreferencesKey("ui_dock_mode_enabled")
        val DOCK_DIM_ON_PC_LOCK = booleanPreferencesKey("ui_dock_dim_on_pc_lock")
        val DOCK_IDLE_TIMEOUT_SEC = intPreferencesKey("ui_dock_idle_timeout_sec")
        val ENABLED_PAGES = stringPreferencesKey("ui_enabled_pages")
        val SCRATCHPAD_NOTE = stringPreferencesKey("ui_scratchpad_note")
        val CW_FACE = stringPreferencesKey("cw_face_local")
        val CW_BG_MODE = stringPreferencesKey("cw_bg_mode_local")
        val CW_BG_PRESET = stringPreferencesKey("cw_bg_preset_local")
        val CW_FONT = stringPreferencesKey("cw_font_local")
        val CW_DIGIT = stringPreferencesKey("cw_digit_style_local")
        val CW_ACCENT = stringPreferencesKey("cw_accent_local")
        val CW_HUE = floatPreferencesKey("cw_custom_hue")
        val CW_OPACITY = intPreferencesKey("cw_opacity")
        val CW_WEIGHT = intPreferencesKey("cw_weight")
        val CW_SCALE = floatPreferencesKey("cw_scale")
        val CW_STRETCH_Y = floatPreferencesKey("cw_stretch_y")
        val CW_OFFSET_X = floatPreferencesKey("cw_offset_x")
        val CW_OFFSET_Y = floatPreferencesKey("cw_offset_y")
        val CW_BG_DIM = intPreferencesKey("cw_bg_dim_local")
        val CW_BG_BLUR = intPreferencesKey("cw_bg_blur_dp")
        val CW_DEPTH_ON = booleanPreferencesKey("cw_depth_enabled")
        val CW_DEPTH_TH = intPreferencesKey("cw_depth_threshold")
        val CW_SHOW_DATE = booleanPreferencesKey("cw_show_date")
        val CW_SHOW_WEATHER = booleanPreferencesKey("cw_show_weather")
        val CW_SHOW_HOURLY = booleanPreferencesKey("cw_show_hourly_local")
        val CW_SHOW_NP = booleanPreferencesKey("cw_show_np_local")
        val CW_NIGHT_RED = booleanPreferencesKey("cw_night_red_local")

    }

    val flow: Flow<SolenneSettings> = context.settingsDataStore.data.map { p ->
        val rawAnim = p[Keys.LYRICS_ANIM] ?: "smooth"
        val normalizedAnim = when (rawAnim) {
            "smooth", "karaoke", "character", "sharp", "typography", "links" -> rawAnim
            "mograph", "kinetic_test" -> "links"
            "sweep", "aurora" -> "smooth"
            "type" -> "sharp"
            else -> "smooth"
        }
        SolenneSettings(
            layoutMode = (p[Keys.LAYOUT_MODE] ?: 1).let { if (it in 1..7) it else 1 },
            retroDeckStyle = (p[Keys.RETRO_DECK_STYLE] ?: "vinyl").let { if (it in listOf("vinyl", "cassette", "cd")) it else "vinyl" },
            autoFallbackNoLyrics = p[Keys.AUTO_FALLBACK_NO_LYRICS] ?: true,
            noLyricsFallbackLayout = if ((p[Keys.NO_LYRICS_FALLBACK_LAYOUT] ?: 1) == 4) 4 else 1,
            coverStyle = p[Keys.COVER_STYLE] ?: "minimal",
            animatedArtEnabled = p[Keys.ANIMATED_ART] ?: true,
            highResArtEnabled = p[Keys.HIGH_RES_ART] ?: true,
            artCornerDp = (p[Keys.ART_CORNER] ?: 22).coerceIn(0, 36),
            useBlurredBg = p[Keys.BLUR_BG] ?: true,
            bgStyle = (p[Keys.BG_STYLE] ?: if (p[Keys.BLUR_BG] == false) "black" else "mesh").let { if (it in listOf("mesh", "blur", "black")) it else "mesh" },
            bgDimAlpha = (p[Keys.BG_DIM] ?: 0.72f).coerceIn(0.35f, 0.92f),
            dynamicAccentEnabled = p[Keys.DYNAMIC_ACCENT] ?: true,
            showSourceLabel = p[Keys.SHOW_SOURCE_LABEL] ?: true,

            lyricsSizeSp = (p[Keys.LYRICS_SIZE] ?: 22).coerceIn(14, 36),
            lyricsSpacingDp = (p[Keys.LYRICS_SPACING] ?: 16).coerceIn(8, 32),
            lyricsAlignment = p[Keys.LYRICS_ALIGN] ?: "center",
            lyricsRomanizedMode = (p[Keys.LYRICS_ROMANIZED] ?: "off").let { if (it in listOf("off", "below", "replace")) it else "off" },
            lyricsWordSync = p[Keys.LYRICS_WORD_SYNC] ?: true,
            lyricsAnimMode = normalizedAnim,
            lyricsOffsetMs = (p[Keys.LYRICS_OFFSET] ?: 0).coerceIn(-2000, 2000),
            lyricsFocusSpotlight = p[Keys.LYRICS_SPOTLIGHT] ?: true,
            lyricsBlurInactive = p[Keys.LYRICS_BLUR_INACTIVE] ?: true,
            lyricsLineScale = p[Keys.LYRICS_SCALE] ?: true,
            lyricsHidePlayed = p[Keys.LYRICS_HIDE_PLAYED] ?: false,
            lyricsHideUnplayed = p[Keys.LYRICS_HIDE_UNPLAYED] ?: false,
            lyricsGapDots = p[Keys.LYRICS_GAP_DOTS] ?: true,
            lyricsTapToSeek = p[Keys.LYRICS_TAP_SEEK] ?: true,
            lyricsFontMode = (p[Keys.LYRICS_FONT_MODE] ?: "random").let { if (it in listOf("single", "random", "custom")) it else "random" },
            lyricsCustomFont = p[Keys.LYRICS_CUSTOM_FONT]?.takeIf { it.isNotBlank() } ?: "audex",
            lyricsCustomFontName = p[Keys.LYRICS_CUSTOM_FONT_NAME] ?: "",
            lyricsColorMode = (p[Keys.LYRICS_COLOR_MODE] ?: "single").let { if (it in listOf("single", "random", "custom")) it else "single" },
            lyricsSingleColorHex = p[Keys.LYRICS_SINGLE_COLOR] ?: 0xFFFFFFFFL,
            lyricsCustomColorHex = p[Keys.LYRICS_CUSTOM_COLOR] ?: 0xFF5EEAD4L,

            showShuffleRepeat = p[Keys.SHOW_SHUFFLE_REPEAT] ?: true,
            pauseWhenMutedEnabled = p[Keys.PAUSE_WHEN_MUTED] ?: false,
            softVolumeFadeEnabled = p[Keys.SOFT_VOL_FADE] ?: true,
            artworkGesturesEnabled = p[Keys.ART_GESTURES] ?: true,
            edgeVolumeGestureEnabled = p[Keys.EDGE_VOL_GESTURE] ?: true,
            edgeBrightnessGestureEnabled = p[Keys.EDGE_BRIGHTNESS_GESTURE] ?: true,
            doubleTapSeekEnabled = p[Keys.DOUBLE_TAP_SEEK] ?: true,
            doubleTapSeekSec = (p[Keys.DOUBLE_TAP_SEEK_SEC] ?: 10).let { if (it in listOf(5, 10, 15)) it else 10 },
            posterModeEnabled = p[Keys.POSTER_MODE] ?: true,
            autoPosterDelaySec = (p[Keys.AUTO_POSTER_DELAY_SEC] ?: 0).let { if (it in listOf(0, 15, 30, 60)) it else 0 },
            hwVolumeKeysEnabled = p[Keys.HW_VOL_KEYS] ?: true,
            showRemainingTime = p[Keys.REMAINING_TIME] ?: false,

            standbyClockEnabled = p[Keys.STANDBY_CLOCK] ?: true,
            standbyClockSizeSp = (p[Keys.STANDBY_CLOCK_SIZE] ?: 24).coerceIn(16, 52),
            clock24Hour = p[Keys.CLOCK_24H] ?: false,
            idleAutoDimSec = p[Keys.IDLE_DIM_SEC] ?: 0,
            nightClockModeEnabled = p[Keys.NIGHT_CLOCK_MODE] ?: true,
            nightClockDelaySec = (p[Keys.NIGHT_CLOCK_DELAY_SEC] ?: 12).let { if (it in listOf(12, 30, 60, 120)) it else 12 },
            dockModeEnabled = p[Keys.DOCK_MODE_ENABLED] ?: true,
            dockDimOnPcLock = p[Keys.DOCK_DIM_ON_PC_LOCK] ?: true,
            dockIdleTimeoutSec = (p[Keys.DOCK_IDLE_TIMEOUT_SEC] ?: 60).let { if (it in listOf(0, 30, 60, 120, 300)) it else 60 },
            enabledPages = p[Keys.ENABLED_PAGES]?.takeIf { it.isNotBlank() } ?: SolennePage.DEFAULT_CSV,
            scratchpadNote = p[Keys.SCRATCHPAD_NOTE] ?: "",
            clockFaceLocal = p[Keys.CW_FACE] ?: "",
            clockBgModeLocal = p[Keys.CW_BG_MODE] ?: "",
            clockBgPresetLocal = p[Keys.CW_BG_PRESET] ?: "",
            clockFontLocal = p[Keys.CW_FONT] ?: "",
            clockDigitStyleLocal = p[Keys.CW_DIGIT] ?: "",
            clockAccentLocal = p[Keys.CW_ACCENT] ?: "",
            clockCustomHue = p[Keys.CW_HUE] ?: -1f,
            clockOpacity = (p[Keys.CW_OPACITY] ?: 100).coerceIn(15, 100),
            clockWeight = (p[Keys.CW_WEIGHT] ?: 700).coerceIn(100, 900),
            clockScale = (p[Keys.CW_SCALE] ?: 1.0f).coerceIn(0.55f, 1.85f),
            clockStretchY = (p[Keys.CW_STRETCH_Y] ?: 1.0f).coerceIn(0.75f, 1.85f),
            clockOffsetX = (p[Keys.CW_OFFSET_X] ?: 0f).coerceIn(-220f, 220f),
            clockOffsetY = (p[Keys.CW_OFFSET_Y] ?: 0f).coerceIn(-220f, 220f),
            clockBgDimLocal = p[Keys.CW_BG_DIM] ?: -1,
            clockBgBlurDp = (p[Keys.CW_BG_BLUR] ?: 0).coerceIn(0, 24),
            clockDepthEnabled = p[Keys.CW_DEPTH_ON] ?: false,
            clockDepthThreshold = (p[Keys.CW_DEPTH_TH] ?: 52).coerceIn(10, 90),
            clockShowDate = p[Keys.CW_SHOW_DATE] ?: true,
            clockShowWeather = p[Keys.CW_SHOW_WEATHER] ?: true,
            clockShowHourlyLocal = p[Keys.CW_SHOW_HOURLY] ?: true,
            clockShowNowPlayingLocal = p[Keys.CW_SHOW_NP] ?: true,
            clockNightRedLocal = p[Keys.CW_NIGHT_RED] ?: true,
        )
    }

    suspend fun update(transform: (SolenneSettings) -> SolenneSettings) {
        val current = flow.first()
        val s = transform(current)
        context.settingsDataStore.edit { p ->
            p[Keys.LAYOUT_MODE] = s.layoutMode.coerceIn(1, 8)
            p[Keys.RETRO_DECK_STYLE] = s.retroDeckStyle
            p[Keys.AUTO_FALLBACK_NO_LYRICS] = s.autoFallbackNoLyrics
            p[Keys.NO_LYRICS_FALLBACK_LAYOUT] = if (s.noLyricsFallbackLayout == 4) 4 else 1
            p[Keys.COVER_STYLE] = s.coverStyle
            p[Keys.ANIMATED_ART] = s.animatedArtEnabled
            p[Keys.HIGH_RES_ART] = s.highResArtEnabled
            p[Keys.ART_CORNER] = s.artCornerDp
            p[Keys.BLUR_BG] = s.bgStyle != "black"
            p[Keys.BG_STYLE] = s.bgStyle
            p[Keys.BG_DIM] = s.bgDimAlpha
            p[Keys.DYNAMIC_ACCENT] = s.dynamicAccentEnabled
            p[Keys.SHOW_SOURCE_LABEL] = s.showSourceLabel

            p[Keys.LYRICS_SIZE] = s.lyricsSizeSp
            p[Keys.LYRICS_SPACING] = s.lyricsSpacingDp
            p[Keys.LYRICS_ALIGN] = s.lyricsAlignment
            p[Keys.LYRICS_ROMANIZED] = s.lyricsRomanizedMode
            p[Keys.LYRICS_WORD_SYNC] = s.lyricsWordSync
            p[Keys.LYRICS_ANIM] = s.lyricsAnimMode
            p[Keys.LYRICS_OFFSET] = s.lyricsOffsetMs
            p[Keys.LYRICS_SPOTLIGHT] = s.lyricsFocusSpotlight
            p[Keys.LYRICS_BLUR_INACTIVE] = s.lyricsBlurInactive
            p[Keys.LYRICS_SCALE] = s.lyricsLineScale
            p[Keys.LYRICS_HIDE_PLAYED] = s.lyricsHidePlayed
            p[Keys.LYRICS_HIDE_UNPLAYED] = s.lyricsHideUnplayed
            p[Keys.LYRICS_GAP_DOTS] = s.lyricsGapDots
            p[Keys.LYRICS_TAP_SEEK] = s.lyricsTapToSeek
            p[Keys.LYRICS_FONT_MODE] = s.lyricsFontMode
            p[Keys.LYRICS_CUSTOM_FONT] = s.lyricsCustomFont
            p[Keys.LYRICS_CUSTOM_FONT_NAME] = s.lyricsCustomFontName
            p[Keys.LYRICS_COLOR_MODE] = s.lyricsColorMode
            p[Keys.LYRICS_SINGLE_COLOR] = s.lyricsSingleColorHex
            p[Keys.LYRICS_CUSTOM_COLOR] = s.lyricsCustomColorHex

            p[Keys.SHOW_SHUFFLE_REPEAT] = s.showShuffleRepeat
            p[Keys.PAUSE_WHEN_MUTED] = s.pauseWhenMutedEnabled
            p[Keys.SOFT_VOL_FADE] = s.softVolumeFadeEnabled
            p[Keys.ART_GESTURES] = s.artworkGesturesEnabled
            p[Keys.EDGE_VOL_GESTURE] = s.edgeVolumeGestureEnabled
            p[Keys.EDGE_BRIGHTNESS_GESTURE] = s.edgeBrightnessGestureEnabled
            p[Keys.DOUBLE_TAP_SEEK] = s.doubleTapSeekEnabled
            p[Keys.DOUBLE_TAP_SEEK_SEC] = s.doubleTapSeekSec
            p[Keys.POSTER_MODE] = s.posterModeEnabled
            p[Keys.AUTO_POSTER_DELAY_SEC] = s.autoPosterDelaySec
            p[Keys.HW_VOL_KEYS] = s.hwVolumeKeysEnabled
            p[Keys.REMAINING_TIME] = s.showRemainingTime

            p[Keys.STANDBY_CLOCK] = s.standbyClockEnabled
            p[Keys.STANDBY_CLOCK_SIZE] = s.standbyClockSizeSp
            p[Keys.CLOCK_24H] = s.clock24Hour
            p[Keys.IDLE_DIM_SEC] = s.idleAutoDimSec
            p[Keys.NIGHT_CLOCK_MODE] = s.nightClockModeEnabled
            p[Keys.NIGHT_CLOCK_DELAY_SEC] = s.nightClockDelaySec
            p[Keys.DOCK_MODE_ENABLED] = s.dockModeEnabled
            p[Keys.DOCK_DIM_ON_PC_LOCK] = s.dockDimOnPcLock
            p[Keys.DOCK_IDLE_TIMEOUT_SEC] = s.dockIdleTimeoutSec
            p[Keys.ENABLED_PAGES] = s.enabledPages.ifBlank { SolennePage.DEFAULT_CSV }
            p[Keys.SCRATCHPAD_NOTE] = s.scratchpadNote
            p[Keys.CW_FACE] = s.clockFaceLocal
            p[Keys.CW_BG_MODE] = s.clockBgModeLocal
            p[Keys.CW_BG_PRESET] = s.clockBgPresetLocal
            p[Keys.CW_FONT] = s.clockFontLocal
            p[Keys.CW_DIGIT] = s.clockDigitStyleLocal
            p[Keys.CW_ACCENT] = s.clockAccentLocal
            p[Keys.CW_HUE] = s.clockCustomHue
            p[Keys.CW_OPACITY] = s.clockOpacity
            p[Keys.CW_WEIGHT] = s.clockWeight
            p[Keys.CW_SCALE] = s.clockScale
            p[Keys.CW_STRETCH_Y] = s.clockStretchY
            p[Keys.CW_OFFSET_X] = s.clockOffsetX
            p[Keys.CW_OFFSET_Y] = s.clockOffsetY
            p[Keys.CW_BG_DIM] = s.clockBgDimLocal
            p[Keys.CW_BG_BLUR] = s.clockBgBlurDp
            p[Keys.CW_DEPTH_ON] = s.clockDepthEnabled
            p[Keys.CW_DEPTH_TH] = s.clockDepthThreshold
            p[Keys.CW_SHOW_DATE] = s.clockShowDate
            p[Keys.CW_SHOW_WEATHER] = s.clockShowWeather
            p[Keys.CW_SHOW_HOURLY] = s.clockShowHourlyLocal
            p[Keys.CW_SHOW_NP] = s.clockShowNowPlayingLocal
            p[Keys.CW_NIGHT_RED] = s.clockNightRedLocal

        }
    }
}
