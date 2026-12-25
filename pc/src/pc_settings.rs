use crate::security::SecurityState;
use serde::{Deserialize, Serialize};
use std::fs;
use std::os::windows::process::CommandExt;
use std::path::PathBuf;
use std::process::Command;

const CREATE_NO_WINDOW: u32 = 0x0800_0000;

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
    pub col: i32, // 0..3 (-1 = auto-place)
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
    vec![
        DeckProfile {
            id: "prof-general".into(),
            name: "General".into(),
            pages: vec![DeckPage {
                id: "page-general-1".into(),
                name: "Page 1".into(),
                grid_cols: 8,
                buttons: vec![
                    mk_btn("w-bright", "Brightness", "sun", "4x1", "widget_brightness", "", (0, 0)),
                    mk_btn("w-vol", "Master Volume", "vol", "4x1", "widget_volume", "", (4, 0)),
                    mk_btn("btn-g1", "Displays", "monitor", "2x1", "display_mode", "", (0, 1)),
                    mk_btn("btn-g2", "Windows", "windows", "2x1", "open_windows", "", (2, 1)),
                    mk_btn("btn-g3", "Clipboard", "clipboard", "2x1", "open_clipboard", "", (4, 1)),
                    mk_btn("btn-g4", "Mic", "mic", "1x1", "mic_mute", "", (6, 1)),
                    mk_btn("btn-g9", "Mute", "vol_mute", "1x1", "mute_audio", "", (7, 1)),
                    mk_btn("btn-g5", "Desktop", "desktop", "2x1", "show_desktop", "", (0, 2)),
                    mk_btn("btn-g6", "Snip", "camera", "2x1", "screen_snip", "", (2, 2)),
                    mk_btn("btn-g7", "Night Light", "moon", "2x1", "night_light", "", (4, 2)),
                    mk_btn("btn-g8", "Lock PC", "lock", "2x1", "lock", "", (6, 2)),
                ],
            }],
        },
        DeckProfile {
            id: "prof-study".into(),
            name: "Study".into(),
            pages: vec![DeckPage {
                id: "page-study-1".into(),
                name: "Page 1".into(),
                grid_cols: 8,
                buttons: vec![
                    mk_btn("w-s-bright", "Brightness", "sun", "4x1", "widget_brightness", "", (0, 0)),
                    mk_btn("w-s-vol", "Master Volume", "vol", "4x1", "widget_volume", "", (4, 0)),
                    mk_btn("btn-s1", "Mic", "mic", "1x1", "mic_mute", "", (0, 1)),
                    mk_btn("btn-s2", "DND", "bell_off", "1x1", "dnd_toggle", "", (1, 1)),
                    mk_btn("btn-s8", "Play", "play", "2x1", "media_play_pause", "", (2, 1)),
                    mk_btn("btn-s3", "GitHub", "globe", "4x1", "open_website", "https://github.com", (4, 1)),
                    mk_btn("btn-s4", "Terminal", "terminal", "2x1", "terminal", "", (0, 2)),
                    mk_btn("btn-s5", "Explorer", "folder", "2x1", "file_explorer", "", (2, 2)),
                    mk_btn("btn-s6", "Snip", "camera", "2x1", "screen_snip", "", (4, 2)),
                    mk_btn("btn-s7", "Battery", "battery_saver", "2x1", "power_saver", "", (6, 2)),
                ],
            }],
        },
        DeckProfile {
            id: "prof-gaming".into(),
            name: "Gaming".into(),
            pages: vec![DeckPage {
                id: "page-gaming-1".into(),
                name: "Page 1".into(),
                grid_cols: 8,
                buttons: vec![
                    mk_btn("w-gm-vol", "Volume", "vol", "2x3", "widget_volume", "", (6, 0)),
                    mk_btn("btn-gm1", "Mic Mute", "mic", "2x1", "mic_mute", "", (0, 0)),
                    mk_btn("btn-gm2", "High Perf", "battery_perf", "2x1", "power_performance", "", (2, 0)),
                    mk_btn("btn-gm3", "Audio Out", "headphones", "2x1", "audio_cycle", "", (4, 0)),
                    mk_btn("btn-gm9", "Prev", "skip_prev", "1x1", "media_prev", "", (0, 1)),
                    mk_btn("btn-gm4", "Play", "play", "2x1", "media_play_pause", "", (1, 1)),
                    mk_btn("btn-gm5", "Next", "skip_next", "1x1", "media_next", "", (3, 1)),
                    mk_btn("btn-gm10", "Mute", "vol_mute", "2x1", "mute_audio", "", (4, 1)),
                    mk_btn("btn-gm6", "DND", "bell_off", "2x1", "dnd_toggle", "", (0, 2)),
                    mk_btn("btn-gm7", "Snip", "camera", "2x1", "screen_snip", "", (2, 2)),
                    mk_btn("btn-gm8", "Task Mgr", "activity", "2x1", "task_manager", "", (4, 2)),
                ],
            }],
        },
    ]
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PcSettings {
    #[serde(default = "default_theme_mode")]
    pub theme_mode: String, // "blurred_glass" | "greyish_black" | "creamy_white" | "system"
    #[serde(default = "default_accent_color")]
    pub accent_color: String, // "cream" | "sage" | "amber" | "slate" | "rose" | "violet"
    #[serde(default = "default_glass_tint")]
    pub glass_tint: u8, // 0..=100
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
    #[serde(default)]
    pub clipboard_sync_enabled: bool,
    #[serde(default = "default_auto")]
    pub media_source_mode: String, // "auto" or app_id substring
    #[serde(default)]
    pub ignored_apps: Vec<String>,
    #[serde(default = "default_music_folders")]
    pub music_folders: Vec<String>,
    #[serde(default = "default_true")]
    pub usb_auto_bridge: bool,
    #[serde(default = "default_adb_path")]
    pub adb_path: String,
    #[serde(default = "default_action_none")]
    pub on_connect_action: String, // "none" | "profile_music" | "vol_50"
    #[serde(default = "default_action_none")]
    pub on_disconnect_action: String, // "none" | "pause_media" | "mute_audio" | "lock_pc"
    #[serde(default)]
    pub deck_power_actions_enabled: bool,
    #[serde(default = "default_true")]
    pub deck_confirm_power: bool,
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
    pub weather_unit: String, // "c" | "f"
    #[serde(default = "default_clock_face")]
    pub clock_face: String, // "matrix_dot" (modular: add more one by one)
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
    pub clock_bg_mode: String, // "weather_sky" | "time_of_day" | "album_blur" | "aura" | "texture" | "photo" | "black"
    #[serde(default = "default_clock_bg_preset")]
    pub clock_bg_preset: String, // "amber" | "ocean" | "slate" | "forest" | "violet" | "paper" | "matte" | "dots" | "grid" | "titanium"
    #[serde(default = "default_clock_font")]
    pub clock_font: String, // "sans" | "rounded" | "serif" | "condensed" | "mono"
    #[serde(default = "default_clock_digit_style")]
    pub clock_digit_style: String, // "solid" | "glass" | "gradient"
    #[serde(default = "default_clock_accent")]
    pub clock_accent: String, // "auto" | "cream" | "orange" | "crimson" | "sky" | "sage" | "gold" | "violet"
    #[serde(default = "default_true")]
    pub clock_night_red: bool,
    #[serde(default = "default_clock_bg_dim")]
    pub clock_bg_dim: u8, // 0..90
    #[serde(default = "default_clock_opacity")]
    pub clock_opacity: u8, // 15..100
    #[serde(default = "default_clock_weight")]
    pub clock_weight: u16, // 100..900
    #[serde(default = "default_clock_scale")]
    pub clock_scale: f32, // 0.55..1.85
    #[serde(default = "default_clock_scale")]
    pub clock_stretch_y: f32, // 0.75..1.85
    #[serde(default)]
    pub clock_depth_effect: bool,
    #[serde(default = "default_depth_threshold")]
    pub clock_depth_threshold: u8, // 10..90
    #[serde(default)]
    pub setup_completed: bool,
}

fn default_clock_opacity() -> u8 {
    100
}

fn default_clock_weight() -> u16 {
    700
}

fn default_clock_scale() -> f32 {
    1.0
}

fn default_depth_threshold() -> u8 {
    52
}

fn default_clock_bg_mode() -> String {
    "weather_sky".to_string()
}

fn default_clock_bg_preset() -> String {
    "amber".to_string()
}

fn default_clock_font() -> String {
    "sans".to_string()
}

fn default_clock_digit_style() -> String {
    "solid".to_string()
}

fn default_clock_accent() -> String {
    "auto".to_string()
}

fn default_clock_bg_dim() -> u8 {
    35
}

fn default_clock_face() -> String {
    "matrix_dot".to_string()
}

fn default_night_start() -> u8 {
    23
}

fn default_night_end() -> u8 {
    7
}

fn default_weather_unit() -> String {
    "c".to_string()
}

fn default_true() -> bool {
    true
}

fn default_auto() -> String {
    "auto".to_string()
}

fn default_theme_mode() -> String {
    "blurred_glass".to_string()
}

fn default_accent_color() -> String {
    "cream".to_string()
}

fn default_glass_tint() -> u8 {
    35
}

fn default_profile() -> String {
    "Music".to_string()
}

fn default_adb_path() -> String {
    "adb".to_string()
}

fn default_action_none() -> String {
    "none".to_string()
}

pub fn default_hotkey_open() -> String {
    "Ctrl+Alt+S".to_string()
}

pub fn default_hotkey_pair() -> String {
    "Ctrl+Alt+P".to_string()
}

pub fn default_hotkey_pause() -> String {
    "Ctrl+Alt+M".to_string()
}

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
            clipboard_sync_enabled: false,
            media_source_mode: default_auto(),
            ignored_apps: Vec::new(),
            music_folders: default_music_folders(),
            usb_auto_bridge: true,
            adb_path: default_adb_path(),
            on_connect_action: default_action_none(),
            on_disconnect_action: default_action_none(),
            deck_power_actions_enabled: false,
            deck_confirm_power: true,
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
        }
    }
}

impl PcSettings {
    fn file_path() -> PathBuf {
        SecurityState::data_dir().join("pc_settings.json")
    }

    pub fn load() -> Self {
        let path = Self::file_path();
        if let Ok(raw) = fs::read_to_string(&path) {
            if let Ok(mut parsed) = serde_json::from_str::<PcSettings>(&raw) {
                if parsed.deck_profiles.is_empty() {
                    parsed.deck_profiles = default_deck_profiles();
                }
                return parsed;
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

/// Registers or removes Solenne from HKCU\Software\Microsoft\Windows\CurrentVersion\Run.
pub fn set_windows_autostart(enabled: bool) {
    let reg_key = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run";
    if enabled {
        if let Ok(exe) = std::env::current_exe() {
            let val = format!("\"{}\"", exe.display());
            let _ = Command::new("reg")
                .args(["add", reg_key, "/v", "Solenne", "/t", "REG_SZ", "/d", &val, "/f"])
                .creation_flags(CREATE_NO_WINDOW)
                .status();
        }
    } else {
        let _ = Command::new("reg")
            .args(["delete", reg_key, "/v", "Solenne", "/f"])
            .creation_flags(CREATE_NO_WINDOW)
            .status();
    }
}

/// Runs `adb reverse tcp:<port> tcp:<port>` silently to bridge USB-connected Android devices.
/// Resolves adb.exe automatically from explicit setting, bundled app folder, Android SDK, or PATH.
pub fn resolve_adb_binary(adb_path: &str) -> String {
    let trimmed = adb_path.trim();
    if !trimmed.is_empty() && !trimmed.eq_ignore_ascii_case("adb") && !trimmed.eq_ignore_ascii_case("adb.exe") {
        let p = PathBuf::from(trimmed);
        if p.exists() {
            return trimmed.to_string();
        }
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            for candidate in [
                dir.join("bundle-resources").join("adb").join("adb.exe"),
                dir.join("resources").join("adb").join("adb.exe"),
                dir.join("adb.exe"),
                dir.join("platform-tools").join("adb.exe"),
                dir.join("resources").join("adb.exe"),
            ] {
                if candidate.exists() {
                    return candidate.to_string_lossy().to_string();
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
        if sdk_adb.exists() {
            return sdk_adb.to_string_lossy().to_string();
        }
    }
    let common_adb = PathBuf::from(r"C:\platform-tools\adb.exe");
    if common_adb.exists() {
        return common_adb.to_string_lossy().to_string();
    }
    if !trimmed.is_empty() {
        trimmed.to_string()
    } else {
        "adb".to_string()
    }
}

pub fn run_adb_reverse(adb_path: &str, port: u16) -> Result<String, String> {
    let bin = resolve_adb_binary(adb_path);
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
        if err.is_empty() || err.to_lowercase().contains("no devices") || err.to_lowercase().contains("not found") {
            Err("No USB Android device detected — connect cable & enable USB debugging".into())
        } else {
            Err(err)
        }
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
/// Checks both Allow and Block inbound rules; never reports "Allowed" if a Block rule is active.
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

/// Checks whether Windows Firewall allows or blocks inbound traffic for Solenne or the given TCP port.
pub fn check_windows_firewall(port: u16) -> String {
    let exe_name = std::env::current_exe()
        .ok()
        .and_then(|p| p.file_name().map(|n| n.to_string_lossy().to_string()))
        .unwrap_or_else(|| "solenne-pc.exe".to_string());

    let out = Command::new("netsh")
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

/// Prompts UAC to add an inbound Windows Firewall allow rule for Solenne on Private and Public networks.
pub fn add_windows_firewall_rule(port: u16) -> Result<String, String> {
    let existing = check_windows_firewall(port);
    if existing.starts_with("Blocked") {
        return Err(existing);
    }
    if existing.starts_with("Allowed") {
        return Ok(existing);
    }
    let ps_cmd = format!(
        "Start-Process -FilePath 'netsh' -ArgumentList 'advfirewall','firewall','add','rule','name=\"Solenne PC Companion\"','dir=in','action=allow','protocol=TCP','localport={port}','profile=private,public,domain' -Verb RunAs -Wait"
    );
    let _ = Command::new("powershell.exe")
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

/// Opens %LOCALAPPDATA%\Solenne in Windows Explorer.
pub fn open_data_folder() {
    let dir = SecurityState::data_dir();
    let _ = fs::create_dir_all(&dir);
    let _ = Command::new("explorer.exe").arg(dir).spawn();
}

/// Launches an application, Store AppUserModelID (`shell:AppsFolder\<id>`), .lnk, or .exe on Windows.
pub fn open_windows_app(target: &str) -> Result<(), String> {
    let clean = target.trim();
    if clean.is_empty() {
        return Err("No application path or command configured".into());
    }
    if clean.to_lowercase().starts_with(r"shell:appsfolder\") {
        return Command::new("explorer.exe")
            .arg(clean)
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("Failed to launch Store/Start app '{clean}': {e}"));
    }
    shell_execute_open(clean).map_err(|e| format!("Failed to launch '{clean}': {e}"))
}

/// Launches a fresh window/instance of an app (used on Deck long-press).
/// Passes `--new-window` to Chromium/Firefox browsers and `-n` to Electron IDEs when targeting an `.exe`.
pub fn open_windows_app_new_window(target: &str) -> Result<(), String> {
    let clean = target.trim();
    if clean.is_empty() {
        return Err("No application path or command configured".into());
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
        "explorer" | "notepad" | "mspaint" | "cmd" | "powershell" | "pwsh" => &[],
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

/// Opens a file with its default Windows handler.
pub fn open_windows_file(path: &str) -> Result<(), String> {
    let clean = path.trim();
    if clean.is_empty() {
        return Err("No file path configured".into());
    }
    shell_execute_open(clean).map_err(|e| format!("Failed to open file '{clean}': {e}"))
}

/// Opens a folder path in Windows Explorer.
pub fn open_windows_folder(path: &str) -> Result<(), String> {
    let clean = path.trim();
    if clean.is_empty() {
        return Err("No folder path configured".into());
    }
    Command::new("explorer.exe")
        .arg(clean)
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Failed to open folder '{clean}': {e}"))
}

fn has_uri_scheme(s: &str) -> bool {
    let Some(colon) = s.find(':') else {
        return false;
    };
    if colon <= 1 {
        return false; // ignore single-char drive letters like C:\
    }
    let scheme = &s[..colon];
    if !scheme.bytes().all(|b| b.is_ascii_alphanumeric() || matches!(b, b'+' | b'-' | b'.')) {
        return false;
    }
    // Distinguish host:port (e.g. localhost:3000) from real URI schemes (ms-settings:, spotify:, https://)
    let rest = &s[colon + 1..];
    if rest.starts_with("//") {
        return true;
    }
    let port_part = rest.split('/').next().unwrap_or("");
    !(!port_part.is_empty() && port_part.bytes().all(|b| b.is_ascii_digit()))
}

/// Opens a file, app, or URL directly via Win32 ShellExecuteW (safe against cmd.exe metacharacters like `&` or `|`).
pub fn shell_execute_open(target: &str) -> Result<(), String> {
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

/// Opens a website URL or Windows URI scheme (`ms-settings:*`, `spotify:*`, etc.) via native ShellExecuteW.
pub fn open_windows_url(raw_url: &str) -> Result<(), String> {
    let clean = raw_url.trim();
    if clean.is_empty() {
        return Err("No website URL configured".into());
    }
    let url = if has_uri_scheme(clean) {
        clean.to_string()
    } else {
        format!("https://{clean}")
    };
    shell_execute_open(&url).map_err(|e| format!("Failed to open '{url}' ({e})"))
}

/// Runs a user-defined custom Windows shell / PowerShell / CLI command silently.
pub fn run_custom_command(cmd_line: &str) -> Result<(), String> {
    let clean = cmd_line.trim();
    if clean.is_empty() {
        return Err("No custom command configured".into());
    }
    // Use raw_arg so embedded quotes (e.g. PowerShell -Command "...") aren't mangled with \" for cmd.exe
    Command::new("cmd")
        .arg("/C")
        .raw_arg(clean)
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Custom command failed: {e}"))
}

/// Empties the Windows Recycle Bin across all drives silently via native Win32 SHEmptyRecycleBinW.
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
            // E_UNEXPECTED (0x8000FFFF) is returned by Windows when the Recycle Bin is already empty.
            if e.code() != E_UNEXPECTED {
                eprintln!("[Solenne Deck] SHEmptyRecycleBinW failed: {e}");
            }
        }
        if com_hr.is_ok() {
            unsafe { CoUninitialize() };
        }
    });
}

/// Fires a custom HTTP webhook request (POST by default, or `GET <url>` if prefixed with GET).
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
    if !url.starts_with("http://") && !url.starts_with("https://") {
        return Err("Webhook URL must start with http:// or https://".into());
    }
    let url_owned = url.to_string();
    let method_owned = method.to_string();
    std::thread::spawn(move || {
        let req = if method_owned == "GET" {
            ureq::get(&url_owned)
        } else {
            ureq::post(&url_owned)
        };
        let _ = req.timeout(std::time::Duration::from_secs(6)).call();
    });
    Ok(())
}

/// Locks the Windows workstation cleanly.
pub fn lock_windows_workstation() {
    let _ = Command::new("rundll32.exe")
        .args(["user32.dll,LockWorkStation"])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

/// Turns off connected displays immediately via native Win32 WM_SYSCOMMAND / SC_MONITORPOWER.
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

/// Toggles Windows 10/11 Dark Mode (`AppsUseLightTheme` & `SystemUsesLightTheme`) and broadcasts WM_SETTINGCHANGE.
pub fn toggle_windows_dark_mode() {
    std::thread::spawn(|| {
        let ps = r"$k='HKCU:\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize'; $cur=(Get-ItemProperty -Path $k -Name AppsUseLightTheme -ErrorAction SilentlyContinue).AppsUseLightTheme; $next=if($cur -eq 0){1}else{0}; Set-ItemProperty -Path $k -Name AppsUseLightTheme -Value $next -Type DWord -Force; Set-ItemProperty -Path $k -Name SystemUsesLightTheme -Value $next -Type DWord -Force";
        let _ = Command::new("powershell.exe")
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
                0xFFFF, // HWND_BROADCAST
                0x001A, // WM_SETTINGCHANGE
                0,
                param.as_ptr() as isize,
                0x0002, // SMTO_ABORTIFHUNG
                1000,
                &mut result,
            );
        }
    });
}

/// Puts the Windows PC to sleep cleanly (avoids rundll32 SetSuspendState hibernate bug).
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

/// Shuts down the Windows PC.
pub fn shutdown_windows_pc() {
    let _ = Command::new("shutdown")
        .args(["/s", "/t", "0"])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

/// Restarts the Windows PC.
pub fn restart_windows_pc() {
    let _ = Command::new("shutdown")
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
}
