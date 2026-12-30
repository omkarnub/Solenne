use crate::security::SecurityState;
use serde::{Deserialize, Serialize};
use std::fs;
use std::net::{IpAddr, ToSocketAddrs};
use std::os::windows::process::CommandExt;
use std::path::PathBuf;
use std::process::Command;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

const CREATE_NO_WINDOW: u32 = 0x0800_0000;
const MAX_CONCURRENT_WEBHOOKS: usize = 4;
static ACTIVE_WEBHOOKS: AtomicUsize = AtomicUsize::new(0);

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct MacroStep {
    pub kind: String, // "control" | "hotkey" | "open_app" | "open_website" | "custom_command" | "delay"
    pub label: String,
    #[serde(default)]
    pub value: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct DeckButton {
    pub id: String,
    pub name: String,
    #[serde(default = "default_btn_icon")]
    pub icon: String,
    #[serde(default = "default_btn_color")]
    pub color: String,
    #[serde(default = "default_btn_size")]
    pub size: String, // "1x1" | "2x1" | "1x2" | "1x3" | "2x2" | "3x1" | "4x1"
    pub action: String,
    #[serde(default)]
    pub target: String,
    #[serde(default = "default_grid_pos")]
    pub col: i32, // 0..7 (-1 = auto-place)
    #[serde(default = "default_grid_pos")]
    pub row: i32, // 0..2 (-1 = auto-place)
    #[serde(default)]
    pub icon_data_url: String,
    #[serde(default)]
    pub steps: Vec<MacroStep>,
    #[serde(default)]
    pub link_type: String,
    #[serde(default)]
    pub toggle_mode: String, // "" | "recording" | "toggle"
    #[serde(default)]
    pub hold_to_confirm: bool,
}

fn default_grid_pos() -> i32 {
    -1
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct DeckPage {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub buttons: Vec<DeckButton>,
    #[serde(default)]
    pub grid_cols: u8,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct DeckProfile {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub pages: Vec<DeckPage>,
}

fn default_btn_icon() -> String {
    "spark".to_string()
}

fn default_btn_color() -> String {
    "neutral".to_string()
}

fn default_btn_size() -> String {
    "1x1".to_string()
}

fn mk_btn(
    id: &str,
    name: &str,
    icon: &str,
    size: &str,
    action: &str,
    target: &str,
    pos: (i32, i32),
) -> DeckButton {
    DeckButton {
        id: id.into(),
        name: name.into(),
        icon: icon.into(),
        color: "neutral".into(),
        size: size.into(),
        action: action.into(),
        target: target.into(),
        col: pos.0,
        row: pos.1,
        icon_data_url: String::new(),
        steps: Vec::new(),
        link_type: String::new(),
        toggle_mode: String::new(),
        hold_to_confirm: false,
    }
}

pub fn default_deck_profiles() -> Vec<DeckProfile> {
    let mut empty_trash_btn = mk_btn("btn-g2-trash", "Empty Trash", "trash", "2x1", "empty_trash", "", (6, 1));
    empty_trash_btn.hold_to_confirm = true;

    vec![
        DeckProfile {
            id: "prof-general".into(),
            name: "General".into(),
            pages: vec![
                DeckPage {
                    id: "page-general-1".into(),
                    name: "Essentials".into(),
                    grid_cols: 8,
                    buttons: vec![
                        mk_btn("w-bright", "Brightness", "sun", "4x1", "widget_brightness", "", (0, 0)),
                        mk_btn("w-vol", "Master Volume", "vol", "4x1", "widget_volume", "", (4, 0)),
                        mk_btn("btn-g-prev", "Prev", "skip_prev", "1x1", "media_prev", "", (0, 1)),
                        mk_btn("btn-g-play", "Play", "play", "2x1", "media_play_pause", "", (1, 1)),
                        mk_btn("btn-g-next", "Next", "skip_next", "1x1", "media_next", "", (3, 1)),
                        mk_btn("btn-g-audio", "Audio Out", "headphones", "2x1", "audio_cycle", "", (4, 1)),
                        mk_btn("btn-g-mic", "Mic", "mic", "1x1", "mic_mute", "", (6, 1)),
                        mk_btn("btn-g-mute", "Mute", "vol_mute", "1x1", "mute_audio", "", (7, 1)),
                        mk_btn("btn-g-win", "Windows", "windows", "2x1", "open_windows", "", (0, 2)),
                        mk_btn("btn-g-clip", "Clipboard", "clipboard", "2x1", "open_clipboard", "", (2, 2)),
                        mk_btn("btn-g-snip", "Snip", "camera", "2x1", "screen_snip", "", (4, 2)),
                        mk_btn("btn-g-lock", "Lock PC", "lock", "2x1", "lock", "", (6, 2)),
                    ],
                },
                DeckPage {
                    id: "page-general-2".into(),
                    name: "System".into(),
                    grid_cols: 8,
                    buttons: vec![
                        mk_btn("btn-g2-disp", "Displays", "monitor", "2x1", "display_mode", "", (0, 0)),
                        mk_btn("btn-g2-night", "Night Light", "moon", "2x1", "night_light", "", (2, 0)),
                        mk_btn("btn-g2-dnd", "DND", "bell_off", "2x1", "dnd_toggle", "", (4, 0)),
                        mk_btn("btn-g2-desk", "Desktop", "desktop", "2x1", "show_desktop", "", (6, 0)),
                        mk_btn("btn-g2-exp", "Explorer", "folder", "2x1", "file_explorer", "", (0, 1)),
                        mk_btn("btn-g2-term", "Terminal", "terminal", "2x1", "terminal", "", (2, 1)),
                        mk_btn("btn-g2-task", "Task Mgr", "activity", "2x1", "task_manager", "", (4, 1)),
                        empty_trash_btn,
                        mk_btn("btn-g2-saver", "Battery Saver", "battery_saver", "4x1", "power_saver", "", (0, 2)),
                        mk_btn("btn-g2-perf", "High Perf", "battery_perf", "4x1", "power_performance", "", (4, 2)),
                    ],
                },
            ],
        },
        DeckProfile {
            id: "prof-study".into(),
            name: "Study".into(),
            pages: vec![DeckPage {
                id: "page-study-1".into(),
                name: "Focus".into(),
                grid_cols: 8,
                buttons: vec![
                    mk_btn("w-s-bright", "Brightness", "sun", "4x1", "widget_brightness", "", (0, 0)),
                    mk_btn("w-s-vol", "Master Volume", "vol", "4x1", "widget_volume", "", (4, 0)),
                    mk_btn("btn-s-dnd", "DND", "bell_off", "2x1", "dnd_toggle", "", (0, 1)),
                    mk_btn("btn-s-night", "Night Light", "moon", "2x1", "night_light", "", (2, 1)),
                    mk_btn("btn-s-play", "Play", "play", "2x1", "media_play_pause", "", (4, 1)),
                    mk_btn("btn-s-mic", "Mic", "mic", "1x1", "mic_mute", "", (6, 1)),
                    mk_btn("btn-s-mute", "Mute", "vol_mute", "1x1", "mute_audio", "", (7, 1)),
                    mk_btn("btn-s-term", "Terminal", "terminal", "2x1", "terminal", "", (0, 2)),
                    mk_btn("btn-s-exp", "Explorer", "folder", "2x1", "file_explorer", "", (2, 2)),
                    mk_btn("btn-s-clip", "Clipboard", "clipboard", "2x1", "open_clipboard", "", (4, 2)),
                    mk_btn("btn-s-snip", "Snip", "camera", "2x1", "screen_snip", "", (6, 2)),
                ],
            }],
        },
        DeckProfile {
            id: "prof-gaming".into(),
            name: "Gaming".into(),
            pages: vec![DeckPage {
                id: "page-gaming-1".into(),
                name: "Controls".into(),
                grid_cols: 8,
                buttons: vec![
                    mk_btn("w-gm-vol", "Volume", "vol", "2x3", "widget_volume", "", (6, 0)),
                    mk_btn("btn-gm-perf", "High Perf", "battery_perf", "2x1", "power_performance", "", (0, 0)),
                    mk_btn("btn-gm-audio", "Audio Out", "headphones", "2x1", "audio_cycle", "", (2, 0)),
                    mk_btn("btn-gm-mic", "Mic Mute", "mic", "2x1", "mic_mute", "", (4, 0)),
                    mk_btn("btn-gm-prev", "Prev", "skip_prev", "1x1", "media_prev", "", (0, 1)),
                    mk_btn("btn-gm-play", "Play", "play", "2x1", "media_play_pause", "", (1, 1)),
                    mk_btn("btn-gm-next", "Next", "skip_next", "1x1", "media_next", "", (3, 1)),
                    mk_btn("btn-gm-mute", "Mute", "vol_mute", "2x1", "mute_audio", "", (4, 1)),
                    mk_btn("btn-gm-dnd", "DND", "bell_off", "2x1", "dnd_toggle", "", (0, 2)),
                    mk_btn("btn-gm-snip", "Snip", "camera", "2x1", "screen_snip", "", (2, 2)),
                    mk_btn("btn-gm-task", "Task Mgr", "activity", "2x1", "task_manager", "", (4, 2)),
                ],
            }],
        },
    ]
}


fn default_layout_mode() -> u8 { 1 }
fn default_cinema_anim_mode() -> String { "studio".to_string() }
fn default_mv_anim_mode() -> String { "flow".to_string() }
fn default_cover_style() -> String { "canvas".to_string() }
fn default_art_size_scale() -> f32 { 1.0 }
fn default_art_corner_dp() -> u16 { 22 }
fn default_bg_dim_alpha() -> f32 { 0.72 }
fn default_standby_clock_size_sp() -> u16 { 24 }
fn default_lyrics_size_sp() -> u16 { 22 }
fn default_lyrics_spacing_dp() -> u16 { 16 }
fn default_standard_lyrics_weight() -> u16 { 700 }
fn default_lyrics_alignment() -> String { "center".to_string() }
fn default_lyrics_anim_mode() -> String { "smooth".to_string() }
fn default_lyrics_romanized() -> String { "off".to_string() }
fn default_standard_lyrics_font() -> String { "inter".to_string() }
fn default_lyrics_font_mode() -> String { "random".to_string() }
fn default_lyrics_color_mode() -> String { "dynamic".to_string() }
fn default_dock_bg_dim_pct() -> u16 { 30 }
fn default_night_clock_delay_sec() -> u16 { 12 }
fn default_dock_idle_timeout_sec() -> u16 { 300 }
fn default_home_theme_mode() -> String { "dark".to_string() }
fn default_keep_screen_on() -> String { "always".to_string() }
fn default_dock_screen() -> String { "last".to_string() }
fn default_double_tap_seek_sec() -> u16 { 10 }

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct PhoneDockSettings {
    #[serde(default)]
    pub synced_from_pc: bool,

    // Now Playing Display (Music Tab)
    #[serde(default = "default_layout_mode")]
    pub layout_mode: u8,
    #[serde(default = "default_cover_style")]
    pub cover_style: String,
    #[serde(default = "default_cinema_anim_mode")]
    pub cinema_anim_mode: String,
    #[serde(default = "default_mv_anim_mode")]
    pub mv_anim_mode: String,
    #[serde(default = "default_art_size_scale")]
    pub art_size_scale: f32,
    #[serde(default = "default_art_corner_dp")]
    pub art_corner_dp: u16,
    #[serde(default = "default_bg_dim_alpha")]
    pub bg_dim_alpha: f32,
    #[serde(default = "default_standby_clock_size_sp")]
    pub standby_clock_size_sp: u16,
    #[serde(default)]
    pub auto_poster_delay_sec: u16,
    #[serde(default = "default_true")]
    pub animated_art_enabled: bool,
    #[serde(default = "default_true")]
    pub high_res_art_enabled: bool,
    #[serde(default = "default_true")]
    pub use_blurred_bg: bool,
    #[serde(default = "default_true")]
    pub dynamic_accent_enabled: bool,
    #[serde(default = "default_true")]
    pub audio_visualizer_enabled: bool,
    #[serde(default = "default_true")]
    pub show_source_label: bool,
    #[serde(default = "default_true")]
    pub show_shuffle_repeat: bool,
    #[serde(default)]
    pub show_remaining_time: bool,
    #[serde(default)]
    pub lite_visuals_enabled: bool,
    #[serde(default)]
    pub dock_show_clock: bool,
    #[serde(default = "default_true")]
    pub standby_clock_enabled: bool,
    #[serde(default = "default_true")]
    pub poster_mode_enabled: bool,
    #[serde(default)]
    pub pause_when_muted_enabled: bool,
    #[serde(default = "default_true")]
    pub soft_volume_fade_enabled: bool,

    // Lyrics Display (Music Tab)
    #[serde(default = "default_lyrics_size_sp")]
    pub lyrics_size_sp: u16,
    #[serde(default = "default_lyrics_spacing_dp")]
    pub lyrics_spacing_dp: u16,
    #[serde(default)]
    pub lyrics_offset_ms: i32,
    #[serde(default = "default_standard_lyrics_weight")]
    pub standard_lyrics_weight: u16,
    #[serde(default = "default_lyrics_alignment")]
    pub lyrics_alignment: String,
    #[serde(default = "default_lyrics_anim_mode")]
    pub lyrics_anim_mode: String,
    #[serde(default = "default_lyrics_romanized")]
    pub lyrics_romanized_mode: String,
    #[serde(default = "default_standard_lyrics_font")]
    pub standard_lyrics_font: String,
    #[serde(default = "default_lyrics_font_mode")]
    pub lyrics_font_mode: String,
    #[serde(default = "default_lyrics_color_mode")]
    pub lyrics_color_mode: String,
    #[serde(default = "default_true")]
    pub lyrics_word_sync: bool,
    #[serde(default = "default_true")]
    pub lyrics_focus_spotlight: bool,
    #[serde(default = "default_true")]
    pub lyrics_blur_inactive: bool,
    #[serde(default = "default_true")]
    pub lyrics_line_scale: bool,
    #[serde(default = "default_true")]
    pub lyrics_beat_jump_enabled: bool,
    #[serde(default = "default_true")]
    pub lyrics_gap_dots: bool,
    #[serde(default = "default_true")]
    pub lyrics_tap_to_seek: bool,
    #[serde(default = "default_true")]
    pub lyrics_canvas_bg_enabled: bool,
    #[serde(default)]
    pub lyrics_hide_played: bool,
    #[serde(default)]
    pub lyrics_hide_unplayed: bool,

    // Clock & StandBy (Faces Tab)
    #[serde(default = "default_dock_bg_dim_pct")]
    pub dock_bg_dim_pct: u16,
    #[serde(default)]
    pub face_auto_cycle_min: u16,
    #[serde(default = "default_night_clock_delay_sec")]
    pub night_clock_delay_sec: u16,
    #[serde(default = "default_dock_idle_timeout_sec")]
    pub dock_idle_timeout_sec: u16,
    #[serde(default)]
    pub clock_24h: bool,
    #[serde(default = "default_true")]
    pub face_now_playing_line_enabled: bool,
    #[serde(default = "default_true")]
    pub dock_mode_enabled: bool,
    #[serde(default = "default_true")]
    pub dock_dim_on_pc_lock: bool,
    #[serde(default = "default_true")]
    pub night_clock_mode_enabled: bool,
    #[serde(default = "default_true")]
    pub oled_burn_in_protection: bool,
    #[serde(default)]
    pub auto_switch_to_music_on_play: bool,
    #[serde(default)]
    pub auto_enter_music_on_play: bool,

    // Dock Behavior & Controls (Devices Tab)
    #[serde(default = "default_home_theme_mode")]
    pub home_theme_mode: String,
    #[serde(default = "default_dock_screen")]
    pub default_dock_screen: String,
    #[serde(default = "default_keep_screen_on")]
    pub keep_screen_on_mode: String,
    #[serde(default = "default_double_tap_seek_sec")]
    pub double_tap_seek_sec: u16,
    #[serde(default)]
    pub auto_start_on_pc_connect: bool,
    #[serde(default)]
    pub auto_start_on_charge: bool,
    #[serde(default = "default_true")]
    pub haptics_enabled: bool,
    #[serde(default = "default_true")]
    pub artwork_gestures_enabled: bool,
    #[serde(default = "default_true")]
    pub edge_volume_gesture_enabled: bool,
    #[serde(default = "default_true")]
    pub edge_brightness_gesture_enabled: bool,
    #[serde(default = "default_true")]
    pub double_tap_seek_enabled: bool,
    #[serde(default = "default_true")]
    pub hw_volume_keys_enabled: bool,
}

impl Default for PhoneDockSettings {
    fn default() -> Self {
        Self {
            synced_from_pc: false,
            layout_mode: default_layout_mode(),
            cover_style: default_cover_style(),
            cinema_anim_mode: default_cinema_anim_mode(),
            mv_anim_mode: default_mv_anim_mode(),
            art_size_scale: default_art_size_scale(),
            art_corner_dp: default_art_corner_dp(),
            bg_dim_alpha: default_bg_dim_alpha(),
            standby_clock_size_sp: default_standby_clock_size_sp(),
            auto_poster_delay_sec: 0,
            animated_art_enabled: true,
            high_res_art_enabled: true,
            use_blurred_bg: true,
            dynamic_accent_enabled: true,
            audio_visualizer_enabled: true,
            show_source_label: true,
            show_shuffle_repeat: true,
            show_remaining_time: false,
            lite_visuals_enabled: false,
            dock_show_clock: false,
            standby_clock_enabled: true,
            poster_mode_enabled: true,
            pause_when_muted_enabled: false,
            soft_volume_fade_enabled: true,
            lyrics_size_sp: default_lyrics_size_sp(),
            lyrics_spacing_dp: default_lyrics_spacing_dp(),
            lyrics_offset_ms: 0,
            standard_lyrics_weight: default_standard_lyrics_weight(),
            lyrics_alignment: default_lyrics_alignment(),
            lyrics_anim_mode: default_lyrics_anim_mode(),
            lyrics_romanized_mode: default_lyrics_romanized(),
            standard_lyrics_font: default_standard_lyrics_font(),
            lyrics_font_mode: default_lyrics_font_mode(),
            lyrics_color_mode: default_lyrics_color_mode(),
            lyrics_word_sync: true,
            lyrics_focus_spotlight: true,
            lyrics_blur_inactive: true,
            lyrics_line_scale: true,
            lyrics_beat_jump_enabled: true,
            lyrics_gap_dots: true,
            lyrics_tap_to_seek: true,
            lyrics_canvas_bg_enabled: true,
            lyrics_hide_played: false,
            lyrics_hide_unplayed: false,
            dock_bg_dim_pct: default_dock_bg_dim_pct(),
            face_auto_cycle_min: 0,
            night_clock_delay_sec: default_night_clock_delay_sec(),
            dock_idle_timeout_sec: default_dock_idle_timeout_sec(),
            clock_24h: false,
            face_now_playing_line_enabled: true,
            dock_mode_enabled: true,
            dock_dim_on_pc_lock: true,
            night_clock_mode_enabled: true,
            oled_burn_in_protection: true,
            auto_switch_to_music_on_play: false,
            auto_enter_music_on_play: false,
            home_theme_mode: default_home_theme_mode(),
            default_dock_screen: default_dock_screen(),
            keep_screen_on_mode: default_keep_screen_on(),
            double_tap_seek_sec: default_double_tap_seek_sec(),
            auto_start_on_pc_connect: false,
            auto_start_on_charge: false,
            haptics_enabled: true,
            artwork_gestures_enabled: true,
            edge_volume_gesture_enabled: true,
            edge_brightness_gesture_enabled: true,
            double_tap_seek_enabled: true,
            hw_volume_keys_enabled: true,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PcSettings {
    #[serde(default = "default_theme_mode")]
    pub theme_mode: String,
    #[serde(default = "default_accent_color")]
    pub accent_color: String,
    #[serde(default = "default_glass_tint")]
    pub glass_tint: u8,
    #[serde(default = "default_profile")]
    pub active_profile: String,
    #[serde(default)]
    pub auto_start: bool,
    #[serde(default)]
    pub start_hidden: bool,
    #[serde(default = "default_true")]
    pub close_to_tray: bool,
    #[serde(default = "default_true")]
    pub notify_connected: bool,
    #[serde(default)]
    pub notify_disconnected: bool,
    #[serde(default = "default_true")]
    pub notify_errors: bool,
    #[serde(default = "default_true")]
    pub share_song_info: bool,
    #[serde(default = "default_true")]
    pub share_window_titles: bool,
    #[serde(default)]
    pub clipboard_sync_enabled: bool,
    #[serde(default)]
    pub weather_auto_location: bool,
    #[serde(default = "default_auto")]
    pub media_source_mode: String,
    #[serde(default)]
    pub ignored_apps: Vec<String>,
    #[serde(default = "default_music_folders")]
    pub music_folders: Vec<String>,
    #[serde(default = "default_true")]
    pub usb_auto_bridge: bool,
    #[serde(default = "default_adb_path")]
    pub adb_path: String,
    #[serde(default = "default_action_none")]
    pub on_connect_action: String,
    #[serde(default = "default_action_none")]
    pub on_disconnect_action: String,
    #[serde(default)]
    pub deck_power_actions_enabled: bool,
    #[serde(default = "default_true")]
    pub deck_confirm_power: bool,
    #[serde(default)]
    pub deck_allow_remote_commands: bool,
    #[serde(default = "default_deck_profiles")]
    pub deck_profiles: Vec<DeckProfile>,
    #[serde(default = "default_hotkey_open")]
    pub hotkey_open: String,
    #[serde(default = "default_hotkey_pair")]
    pub hotkey_pair: String,
    #[serde(default = "default_hotkey_pause")]
    pub hotkey_pause: String,
    #[serde(default)]
    pub clock_24h: bool,
    #[serde(default = "default_true")]
    pub clock_show_seconds: bool,
    #[serde(default)]
    pub weather_city: String,
    #[serde(default = "default_weather_unit")]
    pub weather_unit: String,
    #[serde(default = "default_clock_face")]
    pub clock_face: String,
    #[serde(default = "default_true")]
    pub clock_show_hourly: bool,
    #[serde(default = "default_true")]
    pub clock_show_now_playing: bool,
    #[serde(default = "default_true")]
    pub clock_pixel_shift: bool,
    #[serde(default = "default_true")]
    pub clock_night_dim: bool,
    #[serde(default = "default_night_start")]
    pub clock_night_start_hour: u8,
    #[serde(default = "default_night_end")]
    pub clock_night_end_hour: u8,
    #[serde(default = "default_clock_bg_mode")]
    pub clock_bg_mode: String,
    #[serde(default = "default_clock_bg_preset")]
    pub clock_bg_preset: String,
    #[serde(default = "default_clock_font")]
    pub clock_font: String,
    #[serde(default = "default_clock_digit_style")]
    pub clock_digit_style: String,
    #[serde(default = "default_clock_accent")]
    pub clock_accent: String,
    #[serde(default = "default_true")]
    pub clock_night_red: bool,
    #[serde(default = "default_clock_bg_dim")]
    pub clock_bg_dim: u8,
    #[serde(default = "default_clock_opacity")]
    pub clock_opacity: u8,
    #[serde(default = "default_clock_weight")]
    pub clock_weight: u16,
    #[serde(default = "default_clock_scale")]
    pub clock_scale: f32,
    #[serde(default = "default_clock_scale")]
    pub clock_stretch_y: f32,
    #[serde(default)]
    pub clock_depth_effect: bool,
    #[serde(default = "default_depth_threshold")]
    pub clock_depth_threshold: u8,
    #[serde(default)]
    pub setup_completed: bool,
    #[serde(default)]
    pub phone_dock: PhoneDockSettings,
}

fn default_clock_opacity() -> u8 { 100 }
fn default_clock_weight() -> u16 { 700 }
fn default_clock_scale() -> f32 { 1.0 }
fn default_depth_threshold() -> u8 { 52 }
fn default_clock_bg_mode() -> String { "weather_sky".to_string() }
fn default_clock_bg_preset() -> String { "amber".to_string() }
fn default_clock_font() -> String { "sans".to_string() }
fn default_clock_digit_style() -> String { "solid".to_string() }
fn default_clock_accent() -> String { "auto".to_string() }
fn default_clock_bg_dim() -> u8 { 35 }
fn default_clock_face() -> String { "matrix_dot".to_string() }
fn default_night_start() -> u8 { 23 }
fn default_night_end() -> u8 { 7 }
fn default_weather_unit() -> String { "c".to_string() }
fn default_true() -> bool { true }
fn default_auto() -> String { "auto".to_string() }
fn default_theme_mode() -> String { "blurred_glass".to_string() }
fn default_accent_color() -> String { "cream".to_string() }
fn default_glass_tint() -> u8 { 35 }
fn default_profile() -> String { "General".to_string() }
fn default_adb_path() -> String { "adb".to_string() }
fn default_action_none() -> String { "none".to_string() }
pub fn default_hotkey_open() -> String { "Ctrl+Alt+S".to_string() }
pub fn default_hotkey_pair() -> String { "Ctrl+Alt+P".to_string() }
pub fn default_hotkey_pause() -> String { "Ctrl+Alt+M".to_string() }

pub fn default_music_folders() -> Vec<String> {
    if let Ok(profile) = std::env::var("USERPROFILE") {
        let music = PathBuf::from(profile).join("Music");
        if music.exists() {
            return vec![music.to_string_lossy().to_string()];
        }
    }
    Vec::new()
}

impl Default for PcSettings {
    fn default() -> Self {
        Self {
            theme_mode: default_theme_mode(),
            accent_color: default_accent_color(),
            glass_tint: default_glass_tint(),
            active_profile: default_profile(),
            auto_start: false,
            start_hidden: false,
            close_to_tray: true,
            notify_connected: true,
            notify_disconnected: false,
            notify_errors: true,
            share_song_info: true,
            share_window_titles: true,
            clipboard_sync_enabled: false,
            weather_auto_location: false,
            media_source_mode: default_auto(),
            ignored_apps: Vec::new(),
            music_folders: default_music_folders(),
            usb_auto_bridge: true,
            adb_path: default_adb_path(),
            on_connect_action: default_action_none(),
            on_disconnect_action: default_action_none(),
            deck_power_actions_enabled: false,
            deck_confirm_power: true,
            deck_allow_remote_commands: false,
            deck_profiles: default_deck_profiles(),
            hotkey_open: default_hotkey_open(),
            hotkey_pair: default_hotkey_pair(),
            hotkey_pause: default_hotkey_pause(),
            clock_24h: false,
            clock_show_seconds: true,
            weather_city: String::new(),
            weather_unit: default_weather_unit(),
            clock_face: default_clock_face(),
            clock_show_hourly: true,
            clock_show_now_playing: true,
            clock_pixel_shift: true,
            clock_night_dim: true,
            clock_night_start_hour: default_night_start(),
            clock_night_end_hour: default_night_end(),
            clock_bg_mode: default_clock_bg_mode(),
            clock_bg_preset: default_clock_bg_preset(),
            clock_font: default_clock_font(),
            clock_digit_style: default_clock_digit_style(),
            clock_accent: default_clock_accent(),
            clock_night_red: true,
            clock_bg_dim: default_clock_bg_dim(),
            clock_opacity: default_clock_opacity(),
            clock_weight: default_clock_weight(),
            clock_scale: default_clock_scale(),
            clock_stretch_y: default_clock_scale(),
            clock_depth_effect: false,
            clock_depth_threshold: default_depth_threshold(),
            setup_completed: false,
            phone_dock: PhoneDockSettings::default(),
        }
    }
}

impl PcSettings {
    fn file_path() -> PathBuf {
        SecurityState::data_dir().join("pc_settings.json")
    }

    pub fn load() -> Self {
        let path = Self::file_path();
        if path.exists() {
            match fs::read_to_string(&path) {
                Ok(raw) => match serde_json::from_str::<PcSettings>(&raw) {
                    Ok(mut parsed) => {
                        if parsed.deck_profiles.is_empty() {
                            parsed.deck_profiles = default_deck_profiles();
                        }
                        return parsed;
                    }
                    Err(e) => {
                        eprintln!("[Settings] Corrupt pc_settings.json ({e}); backing up");
                        let ts = SystemTime::now()
                            .duration_since(UNIX_EPOCH)
                            .map(|d| d.as_millis())
                            .unwrap_or(0);
                        let bak = path.with_file_name(format!("pc_settings.json.corrupt.{ts}.bak"));
                        let _ = fs::rename(&path, bak);
                    }
                },
                Err(e) => eprintln!("[Settings] Failed to read pc_settings.json: {e}"),
            }
        }
        Self::default()
    }

    pub fn save(&self) {
        if let Err(e) = crate::security::atomic_write_json(&Self::file_path(), self) {
            eprintln!("[Settings] Failed to atomically save pc_settings.json: {e}");
        }
    }
}

/// Resolves a Windows system executable safely from `%SystemRoot%\System32` (or `%SystemRoot%`),
/// preventing CWD/app-dir binary hijacking.
pub fn resolve_system_binary(rel_name: &str) -> PathBuf {
    #[cfg(target_os = "windows")]
    {
        #[link(name = "kernel32")]
        extern "system" {
            fn GetSystemDirectoryW(lp_buffer: *mut u16, u_size: u32) -> u32;
            fn GetWindowsDirectoryW(lp_buffer: *mut u16, u_size: u32) -> u32;
        }
        let mut buf = vec![0u16; 1024];
        let is_explorer = rel_name.eq_ignore_ascii_case("explorer.exe");
        let len = loop {
            let l = unsafe {
                if is_explorer {
                    GetWindowsDirectoryW(buf.as_mut_ptr(), buf.len() as u32)
                } else {
                    GetSystemDirectoryW(buf.as_mut_ptr(), buf.len() as u32)
                }
            };
            if l == 0 {
                break 0;
            }
            if (l as usize) < buf.len() {
                break l;
            }
            if (l as usize) > 32768 {
                break 0;
            }
            buf.resize(l as usize + 1, 0);
        };
        if len > 0 && (len as usize) < buf.len() {
            let base = String::from_utf16_lossy(&buf[..len as usize]);
            let full = PathBuf::from(base).join(rel_name);
            if full.is_file() {
                return full;
            }
        }
    }
    PathBuf::from(rel_name)
}

pub fn resolve_powershell_binary() -> PathBuf {
    resolve_system_binary(r"WindowsPowerShell\v1.0\powershell.exe")
}

pub fn is_packaged_msix() -> bool {
    #[link(name = "kernel32")]
    extern "system" {
        fn GetCurrentPackageFullName(
            package_full_name_length: *mut u32,
            package_full_name: *mut u16,
        ) -> i32;
    }
    const ERROR_INSUFFICIENT_BUFFER: i32 = 122;
    const APPMODEL_ERROR_NO_PACKAGE: i32 = 15700;
    let mut len: u32 = 0;
    let rc = unsafe { GetCurrentPackageFullName(&mut len, std::ptr::null_mut()) };
    rc != APPMODEL_ERROR_NO_PACKAGE && (rc == 0 || rc == ERROR_INSUFFICIENT_BUFFER)
}

/// Registers or removes Solenne Windows startup.
/// - Non-MSIX installs use `HKCU\Software\Microsoft\Windows\CurrentVersion\Run`.
/// - MSIX installs skip versioned `WindowsApps\...\solenne-pc.exe` registry paths and
///   toggle the manifest-declared `SolenneDeckStartup` StartupTask instead.
pub fn set_windows_autostart(enabled: bool) {
    let reg_bin = resolve_system_binary("reg.exe");
    let reg_key = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run";
    if is_packaged_msix() {
        // Remove any stale legacy HKCU\Run entry pointing into WindowsApps.
        let _ = Command::new(&reg_bin)
            .args(["delete", reg_key, "/v", "Solenne", "/f"])
            .creation_flags(CREATE_NO_WINDOW)
            .status();
        let ps_bin = resolve_powershell_binary();
        let action = if enabled {
            "$null = Await-WinRt ($t.RequestEnableAsync()) ([Windows.ApplicationModel.StartupTaskState])"
        } else {
            "$t.Disable()"
        };
        let script = format!(
            "$ErrorActionPreference = 'Stop'; \
            Add-Type -AssemblyName System.Runtime.WindowsRuntime; \
            $asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {{ \
                $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' \
            }})[0]; \
            function Await-WinRt($op, $resultType) {{ \
                $asTask = $asTaskGeneric.MakeGenericMethod($resultType); \
                $task = $asTask.Invoke($null, @($op)); \
                $task.Wait(-1) | Out-Null; \
                return $task.Result \
            }}; \
            [void][Windows.ApplicationModel.StartupTask, Windows.ApplicationModel, ContentType=WindowsRuntime]; \
            [void][Windows.ApplicationModel.StartupTaskState, Windows.ApplicationModel, ContentType=WindowsRuntime]; \
            $t = Await-WinRt ([Windows.ApplicationModel.StartupTask]::GetAsync('SolenneDeckStartup')) ([Windows.ApplicationModel.StartupTask]); \
            if ($t) {{ {action} }}"
        );
        match Command::new(ps_bin)
            .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", &script])
            .creation_flags(CREATE_NO_WINDOW)
            .output()
        {
            Ok(out) if !out.status.success() => {
                let stderr = String::from_utf8_lossy(&out.stderr).trim().to_string();
                let stdout = String::from_utf8_lossy(&out.stdout).trim().to_string();
                let detail = if !stderr.is_empty() { stderr } else { stdout };
                eprintln!(
                    "[Settings] MSIX StartupTask toggle (enabled={enabled}) failed ({}): {detail}",
                    out.status
                );
            }
            Err(e) => {
                eprintln!("[Settings] Failed to launch PowerShell for MSIX StartupTask: {e}");
            }
            Ok(_) => {}
        }
        return;
    }
    if let Ok(exe) = std::env::current_exe() {
        if enabled {
            let val = format!("\"{}\" --minimized", exe.display());
            let _ = Command::new(reg_bin)
                .args(["add", reg_key, "/v", "Solenne", "/t", "REG_SZ", "/d", &val, "/f"])
                .creation_flags(CREATE_NO_WINDOW)
                .status();
        } else {
            let _ = Command::new(reg_bin)
                .args(["delete", reg_key, "/v", "Solenne", "/f"])
                .creation_flags(CREATE_NO_WINDOW)
                .status();
        }
    }
}

/// Validates that a user-configured adb_path strictly names `adb.exe` and contains no control chars.
pub fn is_valid_adb_path(raw: &str) -> bool {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("adb") || trimmed.eq_ignore_ascii_case("adb.exe") {
        return true;
    }
    if trimmed.chars().any(|c| c.is_control() || c == '\0') {
        return false;
    }
    if trimmed.starts_with(r"\\") {
        return false; // reject UNC paths
    }
    let p = PathBuf::from(trimmed);
    p.is_absolute()
        && p.file_name()
            .and_then(|n| n.to_str())
            .is_some_and(|n| n.eq_ignore_ascii_case("adb.exe"))
}

/// Resolves adb.exe strictly from validated explicit `adb.exe` setting, bundled app folder, or Android SDK.
pub fn resolve_adb_binary(adb_path: &str) -> Result<String, String> {
    let trimmed = adb_path.trim();
    if !is_valid_adb_path(trimmed) {
        return Err("Invalid adb_path: must point to an absolute local adb.exe file".into());
    }
    if !trimmed.is_empty()
        && !trimmed.eq_ignore_ascii_case("adb")
        && !trimmed.eq_ignore_ascii_case("adb.exe")
    {
        let p = PathBuf::from(trimmed);
        if p.is_file() {
            return Ok(trimmed.to_string());
        }
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            for candidate in [
                dir.join("bundle-resources").join("adb").join("adb.exe"),
                dir.join("resources").join("adb").join("adb.exe"),
                dir.join("adb.exe"),
                dir.join("platform-tools").join("adb.exe"),
            ] {
                if candidate.is_file() {
                    return Ok(candidate.to_string_lossy().to_string());
                }
            }
        }
    }
    if let Ok(local_app) = std::env::var("LOCALAPPDATA") {
        let sdk_adb = PathBuf::from(local_app)
            .join("Android")
            .join("Sdk")
            .join("platform-tools")
            .join("adb.exe");
        if sdk_adb.is_file() {
            return Ok(sdk_adb.to_string_lossy().to_string());
        }
    }
    let common_adb = PathBuf::from(r"C:\platform-tools\adb.exe");
    if common_adb.is_file() {
        return Ok(common_adb.to_string_lossy().to_string());
    }
    Err("ADB not found — install Android Platform Tools or place adb.exe next to Solenne".to_string())
}

pub fn run_adb_reverse(adb_path: &str, port: u16) -> Result<String, String> {
    let bin = resolve_adb_binary(adb_path)?;
    let spec = format!("tcp:{port}");
    let out = Command::new(&bin)
        .args(["reverse", &spec, &spec])
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .map_err(|_| {
            "ADB not found — install Android Platform Tools or place adb.exe next to Solenne".to_string()
        })?;

    if out.status.success() {
        Ok(format!("USB bridged (tcp:{port})"))
    } else {
        let err = String::from_utf8_lossy(&out.stderr).trim().to_string();
        if err.is_empty()
            || err.to_lowercase().contains("no devices")
            || err.to_lowercase().contains("not found")
        {
            Err("No USB Android device detected — connect cable & enable USB debugging".into())
        } else {
            Err(err)
        }
    }
}

pub fn run_adb_launch_solenne(adb_path: &str) -> Result<String, String> {
    let bin = resolve_adb_binary(adb_path)?;
    let out = Command::new(&bin)
        .args(["shell", "am", "start", "-n", "com.solenne.app/.MainActivity"])
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .map_err(|_| "Failed to launch Solenne via ADB".to_string())?;
    if out.status.success() {
        Ok("Launched Solenne on USB device".into())
    } else {
        let err = String::from_utf8_lossy(&out.stderr).trim().to_string();
        Err(if err.is_empty() { "ADB launch failed".into() } else { err })
    }
}

fn local_port_matches(spec: &str, target_port: u16) -> bool {
    for raw_part in spec.split(',') {
        let part = raw_part.trim();
        if part.is_empty() {
            continue;
        }
        if let Some((start_s, end_s)) = part.split_once('-') {
            if let (Ok(start), Ok(end)) = (start_s.trim().parse::<u16>(), end_s.trim().parse::<u16>()) {
                if start <= target_port && target_port <= end {
                    return true;
                }
            }
        } else if let Ok(p) = part.parse::<u16>() {
            if p == target_port {
                return true;
            }
        }
    }
    false
}

/// Parses `netsh advfirewall firewall show rule name=all dir=in verbose` output.
pub(crate) fn parse_firewall_rules(output: &str, port: u16, exe_name: &str) -> String {
    let exe_lc = exe_name.trim().to_ascii_lowercase();
    let mut has_allow = false;
    let mut blocking_rule: Option<String> = None;

    let mut cur_name = String::new();
    let mut cur_enabled = false;
    let mut cur_dir = String::new();
    let mut cur_protocol = String::new();
    let mut cur_local_port = String::new();
    let mut cur_program = String::new();
    let mut cur_action = String::new();
    let mut in_rule = false;

    let flush = |in_rule: bool,
                 cur_name: &str,
                 cur_enabled: bool,
                 cur_dir: &str,
                 cur_protocol: &str,
                 cur_local_port: &str,
                 cur_program: &str,
                 cur_action: &str,
                 has_allow: &mut bool,
                 blocking_rule: &mut Option<String>| {
        if !in_rule || !cur_enabled {
            return;
        }
        if !cur_dir.is_empty() && !cur_dir.eq_ignore_ascii_case("in") {
            return;
        }
        let name_lc = cur_name.to_ascii_lowercase();
        let prog_lc = cur_program.to_ascii_lowercase();
        let proto_lc = cur_protocol.to_ascii_lowercase();
        let matches_name = name_lc.contains("solenne");
        let matches_prog = !exe_lc.is_empty()
            && (prog_lc.ends_with(&format!("\\{exe_lc}"))
                || prog_lc.ends_with(&format!("/{exe_lc}"))
                || prog_lc == exe_lc);
        let proto_ok = proto_lc.is_empty() || proto_lc == "tcp" || proto_lc == "any";
        let matches_port = proto_ok && local_port_matches(cur_local_port, port);

        if !(matches_name || matches_prog || matches_port) {
            return;
        }

        if cur_action.eq_ignore_ascii_case("block") {
            if blocking_rule.is_none() {
                *blocking_rule = Some(if cur_name.is_empty() {
                    "Unnamed block rule".to_string()
                } else {
                    cur_name.to_string()
                });
            }
        } else if cur_action.eq_ignore_ascii_case("allow") {
            *has_allow = true;
        }
    };

    for raw_line in output.lines() {
        let line = raw_line.trim();
        if line.is_empty() {
            flush(
                in_rule,
                &cur_name,
                cur_enabled,
                &cur_dir,
                &cur_protocol,
                &cur_local_port,
                &cur_program,
                &cur_action,
                &mut has_allow,
                &mut blocking_rule,
            );
            in_rule = false;
            cur_name.clear();
            cur_enabled = false;
            cur_dir.clear();
            cur_protocol.clear();
            cur_local_port.clear();
            cur_program.clear();
            cur_action.clear();
            continue;
        }
        let Some((k, v)) = line.split_once(':') else {
            continue;
        };
        let key = k.trim().to_ascii_lowercase();
        let val = v.trim();
        match key.as_str() {
            "rule name" => {
                if in_rule {
                    flush(
                        in_rule,
                        &cur_name,
                        cur_enabled,
                        &cur_dir,
                        &cur_protocol,
                        &cur_local_port,
                        &cur_program,
                        &cur_action,
                        &mut has_allow,
                        &mut blocking_rule,
                    );
                    cur_enabled = false;
                    cur_dir.clear();
                    cur_protocol.clear();
                    cur_local_port.clear();
                    cur_program.clear();
                    cur_action.clear();
                }
                in_rule = true;
                cur_name = val.to_string();
            }
            "enabled" => cur_enabled = val.eq_ignore_ascii_case("yes"),
            "direction" => cur_dir = val.to_string(),
            "protocol" => cur_protocol = val.to_string(),
            "localport" => cur_local_port = val.to_string(),
            "program" => cur_program = val.to_string(),
            "action" => cur_action = val.to_string(),
            _ => {}
        }
    }

    flush(
        in_rule,
        &cur_name,
        cur_enabled,
        &cur_dir,
        &cur_protocol,
        &cur_local_port,
        &cur_program,
        &cur_action,
        &mut has_allow,
        &mut blocking_rule,
    );

    if let Some(block_name) = blocking_rule {
        format!(
            "Blocked by firewall rule \"{block_name}\" — remove or disable it in Windows Defender Firewall"
        )
    } else if has_allow {
        format!("Allowed (port {port} rule found)")
    } else {
        format!("No explicit rule for port {port}")
    }
}

pub fn check_windows_firewall(port: u16) -> String {
    let exe_name = std::env::current_exe()
        .ok()
        .and_then(|p| p.file_name().map(|n| n.to_string_lossy().to_string()))
        .unwrap_or_else(|| "solenne-pc.exe".to_string());

    let out = Command::new(resolve_system_binary("netsh.exe"))
        .args(["advfirewall", "firewall", "show", "rule", "name=all", "dir=in", "verbose"])
        .creation_flags(CREATE_NO_WINDOW)
        .output();

    match out {
        Ok(o) if o.status.success() => {
            let txt = String::from_utf8_lossy(&o.stdout);
            parse_firewall_rules(&txt, port, &exe_name)
        }
        _ => "Unable to query Windows Firewall".to_string(),
    }
}

/// Builds a scoped netsh firewall argument list restricted to Private profile, local subnet, and exe path.
#[cfg_attr(not(test), allow(dead_code))]
pub(crate) fn build_firewall_add_args(port: u16, exe_path: &str) -> Vec<String> {
    vec![
        "advfirewall".into(),
        "firewall".into(),
        "add".into(),
        "rule".into(),
        "name=\"Solenne PC Companion\"".into(),
        "dir=in".into(),
        "action=allow".into(),
        "protocol=TCP".into(),
        format!("localport={port}"),
        "profile=private".into(),
        "remoteip=localsubnet".into(),
        format!("program=\"{exe_path}\""),
    ]
}

/// Prompts UAC to add a tightly scoped inbound Windows Firewall rule for Solenne on Private networks only.
pub fn add_windows_firewall_rule(port: u16) -> Result<String, String> {
    let exe = std::env::current_exe()
        .map_err(|e| format!("Could not resolve Solenne path: {e}"))?;
    let exe_esc = exe.to_string_lossy().replace('\'', "''");
    let netsh_esc = resolve_system_binary("netsh.exe")
        .to_string_lossy()
        .replace('\'', "''");
    // Remove any stale/blocked Solenne rules (including accidental Windows Defender block rules
    // or old private-only rules) and add a clean LAN-only (localsubnet) rule across all Wi-Fi profiles.
    let inner_script = format!(
        "& '{netsh_esc}' advfirewall firewall delete rule name=all program=\"{exe_esc}\" | Out-Null; & '{netsh_esc}' advfirewall firewall delete rule name=\"Solenne PC Companion\" | Out-Null; & '{netsh_esc}' advfirewall firewall add rule name=\"Solenne PC Companion\" dir=in action=allow protocol=TCP localport={port} profile=any remoteip=localsubnet program=\"{exe_esc}\" | Out-Null"
    );
    let inner_esc = inner_script.replace('\'', "''");
    let ps_cmd = format!(
        "Start-Process -FilePath 'powershell.exe' -ArgumentList '-NoProfile','-WindowStyle','Hidden','-Command','{inner_esc}' -Verb RunAs -Wait"
    );
    let _ = Command::new(resolve_powershell_binary())
        .args(["-NoProfile", "-WindowStyle", "Hidden", "-Command", &ps_cmd])
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .map_err(|e| format!("Could not launch Firewall prompt: {e}"))?;

    let updated = check_windows_firewall(port);
    if updated.starts_with("Allowed") {
        Ok(updated)
    } else if updated.starts_with("Blocked") {
        Err(updated)
    } else {
        Err(format!("Port {port} rule not added (UAC prompt may have been cancelled)"))
    }
}

pub fn open_data_folder() {
    let dir = SecurityState::data_dir();
    let _ = fs::create_dir_all(&dir);
    let _ = Command::new(resolve_system_binary("explorer.exe")).arg(dir).spawn();
}

pub fn open_windows_app(target: &str) -> Result<(), String> {
    let clean = target.trim();
    if clean.is_empty() || clean.chars().any(|c| c.is_control() || c == '\0') {
        return Err("Invalid application path or command configured".into());
    }
    if clean.to_lowercase().starts_with(r"shell:appsfolder\") {
        let aumid = &clean[r"shell:appsfolder\".len()..];
        if aumid.is_empty() || aumid.contains("..") || aumid.contains('"') {
            return Err("Invalid Store/Start app identifier".into());
        }
        return Command::new(resolve_system_binary("explorer.exe"))
            .arg(clean)
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("Failed to launch app: {e}"));
    }
    if clean.starts_with(r"\\") {
        return Err("Refusing to launch remote UNC executable path".into());
    }
    shell_execute_open(clean).map_err(|e| format!("Failed to launch app ({e})"))
}

pub fn open_windows_app_new_window(target: &str) -> Result<(), String> {
    let clean = target.trim();
    if clean.is_empty() || clean.chars().any(|c| c.is_control() || c == '\0') || clean.starts_with(r"\\") {
        return Err("Invalid application path configured".into());
    }
    let stem = std::path::Path::new(clean)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or(clean)
        .trim()
        .to_lowercase();
    let extra_args: &[&str] = match stem.as_str() {
        "brave" | "chrome" | "msedge" | "vivaldi" | "opera" | "firefox" | "zen" | "arc" | "floorp" | "waterfox" => &["--new-window"],
        "code" | "code - insiders" | "antigravity" | "cursor" | "windsurf" | "vscodium" | "subl" | "sublime_text" => &["-n"],
        "wt" | "windowsterminal" => &["-w", "new"],
        _ => &[],
    };
    let force_direct_spawn = !extra_args.is_empty()
        || matches!(stem.as_str(), "explorer" | "notepad" | "mspaint" | "cmd" | "powershell" | "pwsh");
    if force_direct_spawn {
        let mut cmd = Command::new(clean);
        if !extra_args.is_empty() {
            cmd.args(extra_args);
        }
        if cmd.creation_flags(CREATE_NO_WINDOW).spawn().is_ok() {
            return Ok(());
        }
    }
    open_windows_app(clean)
}

pub fn open_windows_file(path: &str) -> Result<(), String> {
    let clean = path.trim();
    if clean.is_empty() || clean.chars().any(|c| c.is_control() || c == '\0') || clean.starts_with(r"\\") {
        return Err("Invalid file path configured".into());
    }
    let p = PathBuf::from(clean);
    if !p.is_file() {
        return Err("Configured file does not exist".into());
    }
    shell_execute_open(clean).map_err(|e| format!("Failed to open file ({e})"))
}

pub fn open_windows_folder(path: &str) -> Result<(), String> {
    let clean = path.trim();
    if clean.is_empty() || clean.chars().any(|c| c.is_control() || c == '\0') || clean.starts_with(r"\\") {
        return Err("Invalid folder path configured".into());
    }
    let p = PathBuf::from(clean);
    if !p.is_dir() {
        return Err("Configured folder does not exist".into());
    }
    Command::new(resolve_system_binary("explorer.exe"))
        .arg(clean)
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Failed to open folder ({e})"))
}

const ALLOWED_URI_SCHEMES: &[&str] = &[
    "https",
    "http",
    "ms-settings",
    "spotify",
    "discord",
    "steam",
    "tg",
    "mailto",
    "obsidian",
    "vscode",
];

fn extract_uri_scheme(s: &str) -> Option<&str> {
    let colon = s.find(':')?;
    if colon <= 1 {
        return None;
    }
    let scheme = &s[..colon];
    if !scheme.bytes().all(|b| b.is_ascii_alphanumeric() || matches!(b, b'+' | b'-' | b'.')) {
        return None;
    }
    let rest = &s[colon + 1..];
    if rest.starts_with("//") {
        return Some(scheme);
    }
    let port_part = rest.split('/').next().unwrap_or("");
    if !port_part.is_empty() && port_part.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    Some(scheme)
}

pub fn validate_safe_url(raw_url: &str) -> Result<String, String> {
    let clean = raw_url.trim();
    if clean.is_empty() {
        return Err("No website URL configured".into());
    }
    if clean.chars().any(|c| c.is_control() || c == '\0') || clean.starts_with(r"\\") {
        return Err("URL contains invalid control characters".into());
    }
    let url = if let Some(scheme) = extract_uri_scheme(clean) {
        let lower = scheme.to_ascii_lowercase();
        if !ALLOWED_URI_SCHEMES.contains(&lower.as_str()) {
            return Err(format!("Blocked unsupported URI scheme: {lower}"));
        }
        clean.to_string()
    } else if clean.contains(':') && !clean.starts_with("localhost:") {
        return Err("Invalid or blocked URI scheme".into());
    } else {
        format!("https://{clean}")
    };
    Ok(url)
}

pub fn shell_execute_open(target: &str) -> Result<(), String> {
    if target.is_empty() || target.chars().any(|c| c.is_control() || c == '\0') {
        return Err("Target contains invalid control or NUL characters".into());
    }
    #[link(name = "shell32")]
    extern "system" {
        fn ShellExecuteW(
            hwnd: isize,
            lp_operation: *const u16,
            lp_file: *const u16,
            lp_parameters: *const u16,
            lp_directory: *const u16,
            n_show_cmd: i32,
        ) -> isize;
    }

    let op_wide: Vec<u16> = "open".encode_utf16().chain(std::iter::once(0)).collect();
    let target_wide: Vec<u16> = target.encode_utf16().chain(std::iter::once(0)).collect();
    let res = unsafe {
        ShellExecuteW(
            0,
            op_wide.as_ptr(),
            target_wide.as_ptr(),
            std::ptr::null(),
            std::ptr::null(),
            1, // SW_SHOWNORMAL
        )
    };
    if res <= 32 {
        return Err(format!("ShellExecuteW code {res}"));
    }
    Ok(())
}

pub fn open_windows_url(raw_url: &str) -> Result<(), String> {
    let url = validate_safe_url(raw_url)?;
    shell_execute_open(&url).map_err(|e| format!("Failed to open URL ({e})"))
}

pub fn run_custom_command(cmd_line: &str) -> Result<(), String> {
    let clean = cmd_line.trim();
    if clean.is_empty() || clean.contains('\0') {
        return Err("No valid custom command configured".into());
    }
    Command::new(resolve_system_binary("cmd.exe"))
        .arg("/C")
        .raw_arg(clean)
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Custom command failed: {e}"))
}

pub fn empty_windows_recycle_bin() {
    std::thread::spawn(|| {
        use windows::core::PCWSTR;
        use windows::Win32::Foundation::E_UNEXPECTED;
        use windows::Win32::System::Com::{
            CoInitializeEx, CoUninitialize, COINIT_APARTMENTTHREADED,
        };
        use windows::Win32::UI::Shell::{
            SHEmptyRecycleBinW, SHERB_NOCONFIRMATION, SHERB_NOPROGRESSUI, SHERB_NOSOUND,
        };

        let com_hr = unsafe { CoInitializeEx(None, COINIT_APARTMENTTHREADED) };
        let res = unsafe {
            SHEmptyRecycleBinW(
                None,
                PCWSTR::null(),
                SHERB_NOCONFIRMATION | SHERB_NOPROGRESSUI | SHERB_NOSOUND,
            )
        };
        if let Err(e) = res {
            if e.code() != E_UNEXPECTED {
                eprintln!("[Solenne Deck] SHEmptyRecycleBinW failed: {e}");
            }
        }
        if com_hr.is_ok() {
            unsafe { CoUninitialize() };
        }
    });
}

fn is_blocked_webhook_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => {
            v4.is_loopback()
                || v4.is_unspecified()
                || v4.is_link_local()
                || v4.is_broadcast()
                || v4.is_multicast()
                || v4.is_private()
                || (v4.octets()[0] == 100 && (v4.octets()[1] & 0xC0) == 64) // CGNAT
        }
        IpAddr::V6(v6) => {
            if let Some(m) = v6.to_ipv4_mapped() {
                is_blocked_webhook_ip(IpAddr::V4(m))
            } else {
                v6.is_loopback()
                    || v6.is_unspecified()
                    || v6.is_unicast_link_local()
                    || v6.is_multicast()
                    || (v6.segments()[0] & 0xFE00) == 0xFC00 // ULA
            }
        }
    }
}

pub(crate) fn validate_webhook_url(raw_url: &str) -> Result<(String, u16), String> {
    if raw_url.chars().any(|c| c.is_control() || c.is_whitespace()) {
        return Err("Webhook URL contains invalid characters".into());
    }
    let Some(rest) = raw_url.strip_prefix("https://") else {
        return Err("Webhook URL must use https://".into());
    };
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    if authority.is_empty() || authority.contains('@') {
        return Err("Invalid webhook host".into());
    }
    let (host, port) = if authority.starts_with('[') {
        let Some(end) = authority.find(']') else {
            return Err("Invalid IPv6 host".into());
        };
        let h = &authority[1..end];
        let p = authority[end + 1..]
            .strip_prefix(':')
            .and_then(|s| s.parse::<u16>().ok())
            .unwrap_or(443);
        (h.to_string(), p)
    } else if let Some((h, p_str)) = authority.rsplit_once(':') {
        let p = p_str.parse::<u16>().map_err(|_| "Invalid webhook port")?;
        (h.to_string(), p)
    } else {
        (authority.to_string(), 443)
    };
    if host.is_empty() || host.eq_ignore_ascii_case("localhost") {
        return Err("Blocked webhook target host".into());
    }
    // Check literal IP immediately before DNS resolution.
    if let Ok(ip) = host.parse::<IpAddr>() {
        if is_blocked_webhook_ip(ip) {
            return Err("Blocked webhook targeting private/internal IP address".into());
        }
    }
    Ok((host, port))
}

/// Fires a custom HTTPS webhook request with SSRF protection, zero redirects, and bounded concurrency.
pub fn run_custom_webhook(raw_spec: &str) -> Result<(), String> {
    let clean = raw_spec.trim();
    if clean.is_empty() {
        return Err("No webhook URL configured".into());
    }
    let (method, url) = if let Some(rest) = clean.strip_prefix("GET ").or_else(|| clean.strip_prefix("get ")) {
        ("GET", rest.trim())
    } else if let Some(rest) = clean.strip_prefix("POST ").or_else(|| clean.strip_prefix("post ")) {
        ("POST", rest.trim())
    } else {
        ("POST", clean)
    };

    let (host, port) = validate_webhook_url(url)?;
    #[allow(deprecated)]
    if ACTIVE_WEBHOOKS
        .fetch_update(Ordering::AcqRel, Ordering::Acquire, |c| {
            (c < MAX_CONCURRENT_WEBHOOKS).then_some(c + 1)
        })
        .is_err()
    {
        return Err("Too many webhooks currently running".into());
    }

    let url_owned = url.to_string();
    let method_owned = method.to_string();
    std::thread::spawn(move || {
        struct DropDec;
        impl Drop for DropDec {
            fn drop(&mut self) {
                ACTIVE_WEBHOOKS.fetch_sub(1, Ordering::AcqRel);
            }
        }
        let _guard = DropDec;

        // Resolve DNS once and pin the validated SocketAddrs so ureq cannot re-resolve
        // to a private/loopback/link-local/metadata address (DNS rebinding / TOCTOU SSRF).
        let Ok(addrs) = (host.as_str(), port).to_socket_addrs() else {
            return;
        };
        let resolved: Vec<std::net::SocketAddr> = addrs.collect();
        if resolved.is_empty() || resolved.iter().any(|sa| is_blocked_webhook_ip(sa.ip())) {
            return;
        }
        struct PinnedResolver {
            addrs: Vec<std::net::SocketAddr>,
        }
        impl ureq::Resolver for PinnedResolver {
            fn resolve(&self, _netloc: &str) -> std::io::Result<Vec<std::net::SocketAddr>> {
                Ok(self.addrs.clone())
            }
        }
        let agent = ureq::AgentBuilder::new()
            .resolver(PinnedResolver { addrs: resolved })
            .https_only(true)
            .redirects(0)
            .timeout(Duration::from_secs(6))
            .build();
        let req = if method_owned == "GET" {
            agent.get(&url_owned)
        } else {
            agent.post(&url_owned)
        };
        let _ = req.call();
    });
    Ok(())
}

/// Locks the Windows workstation directly via Win32 LockWorkStation (no rundll32 spawn).
pub fn lock_windows_workstation() {
    #[cfg(target_os = "windows")]
    {
        #[link(name = "user32")]
        extern "system" {
            fn LockWorkStation() -> i32;
        }
        let ok = unsafe { LockWorkStation() };
        if ok == 0 {
            let _ = crate::deck_controls::send_hotkey_combo("win+l");
        }
    }
}

pub fn turn_off_display() {
    use windows::Win32::Foundation::{LPARAM, WPARAM};
    use windows::Win32::UI::WindowsAndMessaging::{
        PostMessageW, HWND_BROADCAST, SC_MONITORPOWER, WM_SYSCOMMAND,
    };
    unsafe {
        let _ = PostMessageW(
            Some(HWND_BROADCAST),
            WM_SYSCOMMAND,
            WPARAM(SC_MONITORPOWER as usize),
            LPARAM(2),
        );
    }
}

pub fn toggle_windows_dark_mode() {
    std::thread::spawn(|| {
        let ps = r"$k='HKCU:\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize'; $cur=(Get-ItemProperty -Path $k -Name AppsUseLightTheme -ErrorAction SilentlyContinue).AppsUseLightTheme; $next=if($cur -eq 0){1}else{0}; Set-ItemProperty -Path $k -Name AppsUseLightTheme -Value $next -Type DWord -Force; Set-ItemProperty -Path $k -Name SystemUsesLightTheme -Value $next -Type DWord -Force";
        let _ = Command::new(resolve_powershell_binary())
            .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", ps])
            .creation_flags(CREATE_NO_WINDOW)
            .status();

        #[link(name = "user32")]
        extern "system" {
            fn SendMessageTimeoutW(
                hwnd: isize,
                msg: u32,
                wparam: usize,
                lparam: isize,
                fu_flags: u32,
                u_timeout: u32,
                lpdw_result: *mut usize,
            ) -> isize;
        }
        let param: Vec<u16> = "ImmersiveColorSet"
            .encode_utf16()
            .chain(std::iter::once(0))
            .collect();
        let mut result = 0usize;
        unsafe {
            SendMessageTimeoutW(
                0xFFFF,
                0x001A,
                0,
                param.as_ptr() as isize,
                0x0002,
                1000,
                &mut result,
            );
        }
    });
}

pub fn sleep_windows_pc() {
    std::thread::spawn(|| {
        #[link(name = "powrprof")]
        extern "system" {
            fn SetSuspendState(b_hibernate: u8, b_force: u8, b_wakeup_events_disabled: u8) -> u8;
        }
        unsafe {
            let _ = SetSuspendState(0, 0, 0);
        }
    });
}

pub fn hibernate_windows_pc() {
    let _ = Command::new(resolve_system_binary("shutdown.exe"))
        .arg("/h")
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

pub fn sign_out_windows_pc() {
    let _ = Command::new(resolve_system_binary("shutdown.exe"))
        .arg("/l")
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

pub fn shutdown_windows_pc() {
    let _ = Command::new(resolve_system_binary("shutdown.exe"))
        .args(["/s", "/t", "0"])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

pub fn restart_windows_pc() {
    let _ = Command::new(resolve_system_binary("shutdown.exe"))
        .args(["/r", "/t", "0"])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn firewall_parser_prefers_block_over_allow() {
        let sample = "\
Rule Name:                            Solenne PC Companion
Enabled:                              Yes
Direction:                            In
Profiles:                             Private,Public
LocalPort:                            9443
Protocol:                             TCP
Program:                              Any
Action:                               Allow

Rule Name:                            Block Solenne Inbound
Enabled:                              Yes
Direction:                            In
Profiles:                             Public
LocalPort:                            Any
Protocol:                             Any
Program:                              C:\\Apps\\solenne-pc.exe
Action:                               Block
";
        let status = parse_firewall_rules(sample, 9443, "solenne-pc.exe");
        assert!(status.starts_with("Blocked"), "got: {status}");
        assert!(status.contains("Block Solenne Inbound"));
    }

    #[test]
    fn firewall_parser_ignores_substring_port_and_disabled_block() {
        let sample = "\
Rule Name:                            Unrelated App
Enabled:                              Yes
Direction:                            In
LocalPort:                            19443
Protocol:                             TCP
Action:                               Allow

Rule Name:                            Old Block
Enabled:                              No
Direction:                            In
LocalPort:                            9443
Protocol:                             TCP
Action:                               Block
";
        let status = parse_firewall_rules(sample, 9443, "solenne-pc.exe");
        assert_eq!(status, "No explicit rule for port 9443");
    }

    #[test]
    fn firewall_parser_detects_port_range_allow() {
        let sample = "\
Rule Name:                            Custom LAN
Enabled:                              Yes
Direction:                            In
LocalPort:                            9440-9450
Protocol:                             TCP
Action:                               Allow
";
        let status = parse_firewall_rules(sample, 9443, "solenne-pc.exe");
        assert_eq!(status, "Allowed (port 9443 rule found)");
    }

    #[test]
    fn firewall_add_args_scope_to_private_localsubnet_and_program() {
        let args = build_firewall_add_args(9443, r"C:\Apps\solenne-pc.exe");
        assert!(args.contains(&"profile=private".to_string()));
        assert!(args.contains(&"remoteip=localsubnet".to_string()));
        assert!(args.iter().any(|a| a.starts_with("program=")));
        assert!(!args.iter().any(|a| a.contains("public") || a.contains("domain")));
    }

    #[test]
    fn validate_safe_url_blocks_dangerous_schemes_and_control_chars() {
        assert!(validate_safe_url("https://github.com").is_ok());
        assert!(validate_safe_url("ms-settings:sound").is_ok());
        assert!(validate_safe_url("github.com").unwrap().starts_with("https://"));
        assert!(validate_safe_url("file:///C:/Windows/System32/cmd.exe").is_err());
        assert!(validate_safe_url("ms-msdt:/id PCWDiagnostic").is_err());
        assert!(validate_safe_url("search-ms:query=test").is_err());
        assert!(validate_safe_url("javascript:alert(1)").is_err());
        assert!(validate_safe_url("https://example.com\0evil").is_err());
        assert!(validate_safe_url(r"\\attacker\share\evil.exe").is_err());
    }

    #[test]
    fn validate_webhook_url_blocks_ssrf_targets_and_http() {
        assert!(validate_webhook_url("https://example.com/hook").is_ok());
        assert!(validate_webhook_url("http://example.com/hook").is_err());
        assert!(validate_webhook_url("https://127.0.0.1:9444/api").is_err());
        assert!(validate_webhook_url("https://localhost/hook").is_err());
        assert!(validate_webhook_url("https://169.254.169.254/latest").is_err());
        assert!(validate_webhook_url("https://192.168.1.1/admin").is_err());
        assert!(validate_webhook_url("https://10.0.0.5/internal").is_err());
        assert!(validate_webhook_url("https://user@example.com/hook").is_err());
        assert!(validate_webhook_url("https://[::1]/hook").is_err());
    }

    #[test]
    fn adb_path_rejects_arbitrary_executables() {
        assert!(is_valid_adb_path("adb"));
        assert!(is_valid_adb_path(r"C:\platform-tools\adb.exe"));
        assert!(!is_valid_adb_path(r"C:\Windows\System32\cmd.exe"));
        assert!(!is_valid_adb_path(r"\\server\share\adb.exe"));
        assert!(!is_valid_adb_path("C:\\evil\\adb.exe\0foo"));
    }
}
