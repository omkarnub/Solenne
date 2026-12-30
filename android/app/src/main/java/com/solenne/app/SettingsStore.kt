package com.solenne.app

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "solenne_settings")

data class SolenneSettings(
    // Look & Layout (v60: 5 clean layouts — 1=Dock, 2=Split, 3=Lyrics, 4=Typography, 5=MV)
    val layoutMode: Int = 1,                      // 1=Dock, 2=Split Lyrics, 3=Pure Lyrics, 4=Typography, 5=MV
    val dockShowClock: Boolean = false,           // Layout 1: toggle big StandBy clock + date
    val cinemaMusicVideoEnabled: Boolean = true,  // Legacy compat; Layout 5 is dedicated MV
    val cinemaAnimMode: String = "studio",        // Layout 4 (Typography) ONLY: "editorial", "collage", "flight", "studio", "cutout"
    val mvAnimMode: String = "flow",              // Layout 5 (MV) ONLY: "flow", "off"
    val typographyBlurBgEnabled: Boolean = true,  // Blurred album gradient behind Links / MV fallback
    val retroDeckStyle: String = "vinyl",         // "vinyl", "cassette"
    val autoFallbackNoLyrics: Boolean = true,     // Always on: auto-switch to Dock + Clock when track has no lyrics
    val noLyricsFallbackLayout: Int = 1,          // Always Layout 1 (Dock with Clock)
    val coverStyle: String = "canvas",            // ONLY "canvas", "minimal", "vinyl", "cassette"
    val artSizeScale: Float = 1.0f,               // 0.75..1.45x album art size scale
    val animatedArtEnabled: Boolean = true,       // Apple Music animated album covers
    val highResArtEnabled: Boolean = true,
    val artCornerDp: Int = 22,
    val useBlurredBg: Boolean = true,
    val bgStyle: String = "mesh",                 // Automatic album-art adaptive gradient
    val bgDimAlpha: Float = 0.72f,
    val dynamicAccentEnabled: Boolean = true,
    val showSourceLabel: Boolean = true,
    val audioVisualizerEnabled: Boolean = true,   // Minimal 5-bar iOS waveform next to source label
    val liteVisualsEnabled: Boolean = false,      // Battery/low-end saver: disables blur, ambient drift & motion covers
    val lyricsCanvasBgEnabled: Boolean = true,    // Full-bleed Apple Music animated cover behind Lyrics views
    // Standard Lyrics Font (Layouts 1, 2, 3 ONLY — strictly isolated from Layout 4 Typography)
    val standardLyricsFont: String = "inter",     // "inter", "outfit", "custom"
    val standardLyricsCustomFontName: String = "",
    val standardLyricsWeight: Int = 700,          // 500..900 (Medium..Black, no Regular)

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
    val lyricsBeatJumpEnabled: Boolean = true,    // LYRICS_BEAT_JUMP (rhythmic beat pulse on Typography/MV lyrics)
    val lyricsHidePlayed: Boolean = false,        // LYRICS_HIDE_PLAYED
    val lyricsHideUnplayed: Boolean = false,      // LYRICS_HIDE_UNPLAYED
    val lyricsGapDots: Boolean = true,            // LYRICS_GAP_DOTS
    val lyricsTapToSeek: Boolean = true,          // LYRICS_TAP_TO_SEEK
    val lyricsFontMode: String = "random",        // "single" (1 of 12), "random", "custom" (.ttf/.otf)
    val lyricsCustomFont: String = "poppins",       // chosen single font id from SOLENNE_KINETIC_FONTS
    val lyricsCustomFontName: String = "",        // display name of imported .ttf/.otf file
    val lyricsColorMode: String = "dynamic",      // "dynamic" (album art) or "static" (chosen swatch)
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
    val dockIdleTimeoutSec: Int = 300,            // 0=Off, 30, 60, 120, 300s
    val dockBgDimPct: Int = 30,                   // 10..60% background brightness during standby
    val faceAutoCycleMin: Int = 0,                // 0=Off, 15, 30, 60, 1440 (Daily)
    val faceNowPlayingLineEnabled: Boolean = true, // Bare Track · Artist caption on Clock Faces
    val autoSwitchToMusicOnPlay: Boolean = false, // Open Music at dock launch if playback is already active
    val autoEnterMusicOnPlay: Boolean = false,    // Fade from Clock Faces to Music when playback starts
    val keepScreenOnUnplugged: Boolean = false,   // Only keep screen awake when charging unless user enables this
    val hapticsEnabled: Boolean = true,
    val homeThemeMode: String = "dark",
    val onboardingCompleted: Boolean = false,
    val autoStartOnCharge: Boolean = false,
    val autoStartOnPcConnect: Boolean = false,
    val keepScreenOnMode: String = "always",
    val connectionMode: String = "auto",
    val oledBurnInProtection: Boolean = true,
    val defaultDockScreen: String = "last",
    val lastDockPageId: String = "clock",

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

    // Privacy & External Data Lookups
    val onlineLyricsEnabled: Boolean = true,
    val sponsorBlockEnabled: Boolean = true,
    val mvLookupEnabled: Boolean = true,

)

class SettingsStore(private val context: Context) {
    private object Keys {
        val LAYOUT_MODE = intPreferencesKey("ui_layout_mode")
        val DOCK_SHOW_CLOCK = booleanPreferencesKey("ui_dock_show_clock")
        val CINEMA_MUSIC_VIDEO = booleanPreferencesKey("ui_cinema_music_video")
        val CINEMA_ANIM_MODE = stringPreferencesKey("ui_cinema_anim_mode")
        val MV_ANIM_MODE = stringPreferencesKey("ui_mv_anim_mode")
        val TYPOGRAPHY_BLUR_BG = booleanPreferencesKey("ui_typography_blur_bg")
        val ART_SIZE_SCALE = floatPreferencesKey("ui_art_size_scale")
        val AUDIO_VISUALIZER = booleanPreferencesKey("ui_audio_visualizer")
        val STD_LYRICS_FONT = stringPreferencesKey("ui_std_lyrics_font")
        val STD_LYRICS_CUSTOM_FONT_NAME = stringPreferencesKey("ui_std_lyrics_custom_font_name")
        val STD_LYRICS_WEIGHT = intPreferencesKey("ui_std_lyrics_weight")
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
        val LITE_VISUALS = booleanPreferencesKey("ui_lite_visuals")
        val LYRICS_CANVAS_BG = booleanPreferencesKey("ui_lyrics_canvas_bg")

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
        val LYRICS_BEAT_JUMP = booleanPreferencesKey("ui_lyrics_beat_jump")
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
        val DOCK_BG_DIM_PCT = intPreferencesKey("ui_dock_bg_dim_pct")
        val FACE_AUTO_CYCLE_MIN = intPreferencesKey("ui_face_auto_cycle_min")
        val FACE_NOW_PLAYING_LINE = booleanPreferencesKey("ui_face_now_playing_line")
        val AUTO_SWITCH_TO_MUSIC_ON_PLAY = booleanPreferencesKey("ui_auto_switch_to_music_on_play")
        val AUTO_ENTER_MUSIC_ON_PLAY = booleanPreferencesKey("ui_auto_enter_music_on_play")
        val KEEP_SCREEN_ON_UNPLUGGED = booleanPreferencesKey("ui_keep_screen_on_unplugged")
        val HAPTICS_ENABLED = booleanPreferencesKey("ui_haptics_enabled")
        val HOME_THEME_MODE = stringPreferencesKey("ui_home_theme_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("ui_onboarding_completed")
        val AUTO_START_ON_CHARGE = booleanPreferencesKey("ui_auto_start_on_charge")
        val AUTO_START_ON_PC_CONNECT = booleanPreferencesKey("ui_auto_start_on_pc_connect")
        val KEEP_SCREEN_ON_MODE = stringPreferencesKey("ui_keep_screen_on_mode")
        val CONNECTION_MODE = stringPreferencesKey("ui_connection_mode")
        val OLED_BURN_IN_PROTECTION = booleanPreferencesKey("ui_oled_burn_in_protection")
        val DEFAULT_DOCK_SCREEN = stringPreferencesKey("ui_default_dock_screen")
        val LAST_DOCK_PAGE_ID = stringPreferencesKey("ui_last_dock_page_id")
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

        val ONLINE_LYRICS_ENABLED = booleanPreferencesKey("privacy_online_lyrics")
        val SPONSOR_BLOCK_ENABLED = booleanPreferencesKey("privacy_sponsor_block")
        val MV_LOOKUP_ENABLED = booleanPreferencesKey("privacy_mv_lookup")

    }

    private fun mapPreferences(p: Preferences): SolenneSettings {
        val rawAnim = p[Keys.LYRICS_ANIM] ?: "smooth"
        val normalizedStdAnim = when (rawAnim) {
            "smooth", "karaoke", "character", "sharp" -> rawAnim
            "type" -> "sharp"
            else -> "smooth"
        }
        val rawCinemaAnim = p[Keys.CINEMA_ANIM_MODE] ?: "studio"
        val normalizedCinemaAnim = if (rawCinemaAnim in listOf("editorial", "collage", "flight", "studio", "cutout")) rawCinemaAnim else "studio"
        val rawMvAnim = p[Keys.MV_ANIM_MODE] ?: "flow"
        val normalizedMvAnim = if (rawMvAnim in listOf("flow", "off")) rawMvAnim else "flow"
        val rawLayout = p[Keys.LAYOUT_MODE] ?: 1
        val migratedLayout = when (rawLayout) {
            1, 2, 3, 4, 5 -> rawLayout
            6 -> 4
            7 -> 5
            else -> 1
        }
        val migratedDockClock = p[Keys.DOCK_SHOW_CLOCK] ?: (rawLayout == 4)
        val migratedCinemaVideo = p[Keys.CINEMA_MUSIC_VIDEO] ?: (rawLayout == 7)
        val rawCover = p[Keys.COVER_STYLE] ?: "canvas"
        val normalizedCover = when (rawCover) {
            "canvas", "minimal", "vinyl", "cassette" -> rawCover
            else -> "canvas"
        }
        val rawStdFont = p[Keys.STD_LYRICS_FONT] ?: "inter"
        val normalizedStdFont = when (rawStdFont) {
            "inter", "sf_pro" -> "inter"
            "outfit", "google_sans" -> "outfit"
            "custom" -> "custom"
            else -> "inter"
        }
        return SolenneSettings(
            layoutMode = migratedLayout,
            dockShowClock = migratedDockClock,
            cinemaMusicVideoEnabled = migratedCinemaVideo,
            cinemaAnimMode = normalizedCinemaAnim,
            mvAnimMode = normalizedMvAnim,
            typographyBlurBgEnabled = p[Keys.TYPOGRAPHY_BLUR_BG] ?: true,
            retroDeckStyle = (p[Keys.RETRO_DECK_STYLE] ?: "vinyl").let { if (it in listOf("vinyl", "cassette")) it else "vinyl" },
            autoFallbackNoLyrics = true,
            noLyricsFallbackLayout = 1,
            coverStyle = normalizedCover,
            artSizeScale = (p[Keys.ART_SIZE_SCALE] ?: 1.0f).coerceIn(0.75f, 1.45f),
            animatedArtEnabled = p[Keys.ANIMATED_ART] ?: true,
            highResArtEnabled = p[Keys.HIGH_RES_ART] ?: true,
            artCornerDp = (p[Keys.ART_CORNER] ?: 22).coerceIn(0, 36),
            useBlurredBg = p[Keys.BLUR_BG] ?: true,
            bgStyle = "mesh",
            bgDimAlpha = (p[Keys.BG_DIM] ?: 0.72f).coerceIn(0.35f, 0.92f),
            dynamicAccentEnabled = p[Keys.DYNAMIC_ACCENT] ?: true,
            showSourceLabel = p[Keys.SHOW_SOURCE_LABEL] ?: true,
            audioVisualizerEnabled = p[Keys.AUDIO_VISUALIZER] ?: true,
            liteVisualsEnabled = p[Keys.LITE_VISUALS] ?: false,
            lyricsCanvasBgEnabled = p[Keys.LYRICS_CANVAS_BG] ?: (normalizedCover == "canvas"),
            standardLyricsFont = normalizedStdFont,
            standardLyricsCustomFontName = p[Keys.STD_LYRICS_CUSTOM_FONT_NAME] ?: "",
            standardLyricsWeight = ((p[Keys.STD_LYRICS_WEIGHT] ?: 700).coerceIn(500, 900) / 100) * 100,

            lyricsSizeSp = (p[Keys.LYRICS_SIZE] ?: 22).coerceIn(14, 36),
            lyricsSpacingDp = (p[Keys.LYRICS_SPACING] ?: 16).coerceIn(8, 32),
            lyricsAlignment = p[Keys.LYRICS_ALIGN] ?: "center",
            lyricsRomanizedMode = (p[Keys.LYRICS_ROMANIZED] ?: "off").let { if (it in listOf("off", "below", "replace")) it else "off" },
            lyricsWordSync = p[Keys.LYRICS_WORD_SYNC] ?: true,
            lyricsAnimMode = normalizedStdAnim,
            lyricsOffsetMs = (p[Keys.LYRICS_OFFSET] ?: 0).coerceIn(-2000, 2000),
            lyricsFocusSpotlight = p[Keys.LYRICS_SPOTLIGHT] ?: true,
            lyricsBlurInactive = p[Keys.LYRICS_BLUR_INACTIVE] ?: true,
            lyricsLineScale = p[Keys.LYRICS_SCALE] ?: true,
            lyricsBeatJumpEnabled = p[Keys.LYRICS_BEAT_JUMP] ?: true,
            lyricsHidePlayed = p[Keys.LYRICS_HIDE_PLAYED] ?: false,
            lyricsHideUnplayed = p[Keys.LYRICS_HIDE_UNPLAYED] ?: false,
            lyricsGapDots = p[Keys.LYRICS_GAP_DOTS] ?: true,
            lyricsTapToSeek = p[Keys.LYRICS_TAP_SEEK] ?: true,
            lyricsFontMode = (p[Keys.LYRICS_FONT_MODE] ?: "random").let { if (it in listOf("single", "random", "custom")) it else "random" },
            lyricsCustomFont = p[Keys.LYRICS_CUSTOM_FONT]?.takeIf { it.isNotBlank() } ?: "poppins",
            lyricsCustomFontName = p[Keys.LYRICS_CUSTOM_FONT_NAME] ?: "",
            lyricsColorMode = (p[Keys.LYRICS_COLOR_MODE] ?: "dynamic").let { if (it in listOf("dynamic", "static")) it else "dynamic" },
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
            dockIdleTimeoutSec = (p[Keys.DOCK_IDLE_TIMEOUT_SEC] ?: 300).let { if (it in listOf(0, 30, 60, 120, 300, 600, 1200)) it else 300 },
            dockBgDimPct = (p[Keys.DOCK_BG_DIM_PCT] ?: 30).coerceIn(10, 60),
            faceAutoCycleMin = (p[Keys.FACE_AUTO_CYCLE_MIN] ?: 0).let { if (it in listOf(0, 15, 30, 60, 1440)) it else 0 },
            faceNowPlayingLineEnabled = p[Keys.FACE_NOW_PLAYING_LINE] ?: true,
            autoSwitchToMusicOnPlay = p[Keys.AUTO_SWITCH_TO_MUSIC_ON_PLAY] ?: false,
            autoEnterMusicOnPlay = p[Keys.AUTO_ENTER_MUSIC_ON_PLAY] ?: false,
            keepScreenOnUnplugged = p[Keys.KEEP_SCREEN_ON_UNPLUGGED] ?: false,
            hapticsEnabled = p[Keys.HAPTICS_ENABLED] ?: true,
            homeThemeMode = p[Keys.HOME_THEME_MODE] ?: "dark",
            onboardingCompleted = p[Keys.ONBOARDING_COMPLETED] ?: false,
            autoStartOnCharge = p[Keys.AUTO_START_ON_CHARGE] ?: false,
            autoStartOnPcConnect = p[Keys.AUTO_START_ON_PC_CONNECT] ?: false,
            keepScreenOnMode = p[Keys.KEEP_SCREEN_ON_MODE] ?: "always",
            connectionMode = p[Keys.CONNECTION_MODE] ?: "auto",
            oledBurnInProtection = p[Keys.OLED_BURN_IN_PROTECTION] ?: true,
            defaultDockScreen = p[Keys.DEFAULT_DOCK_SCREEN] ?: "last",
            lastDockPageId = p[Keys.LAST_DOCK_PAGE_ID] ?: "clock",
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
            onlineLyricsEnabled = p[Keys.ONLINE_LYRICS_ENABLED] ?: true,
            sponsorBlockEnabled = p[Keys.SPONSOR_BLOCK_ENABLED] ?: true,
            mvLookupEnabled = p[Keys.MV_LOOKUP_ENABLED] ?: true,
        )
    }

    val flow: Flow<SolenneSettings> = context.settingsDataStore.data.map(::mapPreferences)

    suspend fun update(transform: (SolenneSettings) -> SolenneSettings) {
        context.settingsDataStore.edit { p ->
            val s = transform(mapPreferences(p))
            p[Keys.LAYOUT_MODE] = s.layoutMode.coerceIn(1, 5)
            p[Keys.DOCK_SHOW_CLOCK] = s.dockShowClock
            p[Keys.CINEMA_MUSIC_VIDEO] = s.cinemaMusicVideoEnabled
            p[Keys.CINEMA_ANIM_MODE] = if (s.cinemaAnimMode in listOf("editorial", "collage", "flight", "studio", "cutout")) s.cinemaAnimMode else "studio"
            p[Keys.MV_ANIM_MODE] = if (s.mvAnimMode in listOf("flow", "off")) s.mvAnimMode else "flow"
            p[Keys.TYPOGRAPHY_BLUR_BG] = s.typographyBlurBgEnabled
            p[Keys.RETRO_DECK_STYLE] = if (s.retroDeckStyle == "cassette") "cassette" else "vinyl"
            p[Keys.AUTO_FALLBACK_NO_LYRICS] = true
            p[Keys.NO_LYRICS_FALLBACK_LAYOUT] = 1
            p[Keys.COVER_STYLE] = if (s.coverStyle in listOf("canvas", "minimal", "vinyl", "cassette")) s.coverStyle else "canvas"
            p[Keys.ART_SIZE_SCALE] = s.artSizeScale.coerceIn(0.75f, 1.45f)
            p[Keys.ANIMATED_ART] = s.animatedArtEnabled
            p[Keys.HIGH_RES_ART] = s.highResArtEnabled
            p[Keys.ART_CORNER] = s.artCornerDp
            p[Keys.BLUR_BG] = s.useBlurredBg
            p[Keys.BG_STYLE] = "mesh"
            p[Keys.BG_DIM] = s.bgDimAlpha
            p[Keys.DYNAMIC_ACCENT] = s.dynamicAccentEnabled
            p[Keys.SHOW_SOURCE_LABEL] = s.showSourceLabel
            p[Keys.AUDIO_VISUALIZER] = s.audioVisualizerEnabled
            p[Keys.LITE_VISUALS] = s.liteVisualsEnabled
            p[Keys.LYRICS_CANVAS_BG] = s.lyricsCanvasBgEnabled
            p[Keys.STD_LYRICS_FONT] = when (s.standardLyricsFont) {
                "inter", "sf_pro" -> "inter"
                "outfit", "google_sans" -> "outfit"
                "custom" -> "custom"
                else -> "inter"
            }
            p[Keys.STD_LYRICS_CUSTOM_FONT_NAME] = s.standardLyricsCustomFontName
            p[Keys.STD_LYRICS_WEIGHT] = ((s.standardLyricsWeight.coerceIn(500, 900)) / 100) * 100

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
            p[Keys.LYRICS_BEAT_JUMP] = s.lyricsBeatJumpEnabled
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
            p[Keys.DOCK_BG_DIM_PCT] = s.dockBgDimPct.coerceIn(10, 60)
            p[Keys.FACE_AUTO_CYCLE_MIN] = s.faceAutoCycleMin
            p[Keys.FACE_NOW_PLAYING_LINE] = s.faceNowPlayingLineEnabled
            p[Keys.AUTO_SWITCH_TO_MUSIC_ON_PLAY] = s.autoSwitchToMusicOnPlay
            p[Keys.AUTO_ENTER_MUSIC_ON_PLAY] = s.autoEnterMusicOnPlay
            p[Keys.KEEP_SCREEN_ON_UNPLUGGED] = s.keepScreenOnUnplugged
            p[Keys.HAPTICS_ENABLED] = s.hapticsEnabled
            p[Keys.HOME_THEME_MODE] = s.homeThemeMode
            p[Keys.ONBOARDING_COMPLETED] = s.onboardingCompleted
            p[Keys.AUTO_START_ON_CHARGE] = s.autoStartOnCharge
            p[Keys.AUTO_START_ON_PC_CONNECT] = s.autoStartOnPcConnect
            p[Keys.KEEP_SCREEN_ON_MODE] = s.keepScreenOnMode
            p[Keys.CONNECTION_MODE] = s.connectionMode
            p[Keys.OLED_BURN_IN_PROTECTION] = s.oledBurnInProtection
            p[Keys.DEFAULT_DOCK_SCREEN] = s.defaultDockScreen
            p[Keys.LAST_DOCK_PAGE_ID] = s.lastDockPageId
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
            p[Keys.ONLINE_LYRICS_ENABLED] = s.onlineLyricsEnabled
            p[Keys.SPONSOR_BLOCK_ENABLED] = s.sponsorBlockEnabled
            p[Keys.MV_LOOKUP_ENABLED] = s.mvLookupEnabled

        }
    }
}
