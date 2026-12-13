use crate::security::SecurityState;
use serde::{Deserialize, Serialize};
use std::fs;
use std::os::windows::process::CommandExt;
use std::path::PathBuf;
use std::process::Command;

const CREATE_NO_WINDOW: u32 = 0x0800_0000;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct DeckButton {
    pub id: String,
    pub name: String,
    #[serde(default = "default_btn_icon")]
    pub icon: String,
    #[serde(default = "default_btn_color")]
    pub color: String,
    #[serde(default = "default_btn_size")]
    pub size: String, // "1x1" | "2x1"
    pub action: String, // "open_app" | "open_website" | "open_folder" | "custom_command" | "custom_webhook" | "volume_set" | "volume_up" | "volume_down" | "mute_audio" | "mic_mute" | "lock" | "sleep" | "shutdown" | "restart"
    #[serde(default)]
    pub target: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct DeckPage {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub buttons: Vec<DeckButton>,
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

pub fn default_deck_profiles() -> Vec<DeckProfile> {
    vec![
        DeckProfile {
            id: "prof-music".into(),
            name: "Music".into(),
            pages: vec![DeckPage {
                id: "page-music-1".into(),
                name: "Page 1".into(),
                buttons: vec![
                    DeckButton {
                        id: "btn-m1".into(),
                        name: "Mute Audio".into(),
                        icon: "vol".into(),
                        color: "neutral".into(),
                        size: "1x1".into(),
                        action: "mute_audio".into(),
                        target: String::new(),
                    },
                    DeckButton {
                        id: "btn-m2".into(),
                        name: "Vol 50%".into(),
                        icon: "vol".into(),
                        color: "sage".into(),
                        size: "1x1".into(),
                        action: "volume_set".into(),
                        target: "50".into(),
                    },
                    DeckButton {
                        id: "btn-m3".into(),
                        name: "Vol +10%".into(),
                        icon: "vol".into(),
                        color: "neutral".into(),
                        size: "1x1".into(),
                        action: "volume_up".into(),
                        target: String::new(),
                    },
                    DeckButton {
                        id: "btn-m4".into(),
                        name: "Vol -10%".into(),
                        icon: "vol".into(),
                        color: "neutral".into(),
                        size: "1x1".into(),
                        action: "volume_down".into(),
                        target: String::new(),
                    },
                    DeckButton {
                        id: "btn-m5".into(),
                        name: "YouTube Music".into(),
                        icon: "globe".into(),
                        color: "rose".into(),
                        size: "2x1".into(),
                        action: "open_website".into(),
                        target: "https://music.youtube.com".into(),
                    },
                    DeckButton {
                        id: "btn-m6".into(),
                        name: "Mic Mute".into(),
                        icon: "mic".into(),
                        color: "amber".into(),
                        size: "1x1".into(),
                        action: "mic_mute".into(),
                        target: String::new(),
                    },
                    DeckButton {
                        id: "btn-m7".into(),
                        name: "Lock PC".into(),
                        icon: "lock".into(),
                        color: "slate".into(),
                        size: "1x1".into(),
                        action: "lock".into(),
                        target: String::new(),
                    },
                ],
            }],
        },
        DeckProfile {
            id: "prof-study".into(),
            name: "Study".into(),
            pages: vec![DeckPage {
                id: "page-study-1".into(),
                name: "Page 1".into(),
                buttons: vec![
                    DeckButton {
                        id: "btn-s1".into(),
                        name: "Mic Mute".into(),
                        icon: "mic".into(),
                        color: "amber".into(),
                        size: "1x1".into(),
                        action: "mic_mute".into(),
                        target: String::new(),
                    },
                    DeckButton {
                        id: "btn-s2".into(),
                        name: "Focus Vol 25%".into(),
                        icon: "vol".into(),
                        color: "sage".into(),
                        size: "1x1".into(),
                        action: "volume_set".into(),
                        target: "25".into(),
                    },
                    DeckButton {
                        id: "btn-s3".into(),
                        name: "GitHub".into(),
                        icon: "globe".into(),
                        color: "slate".into(),
                        size: "2x1".into(),
                        action: "open_website".into(),
                        target: "https://github.com".into(),
                    },
                    DeckButton {
                        id: "btn-s4".into(),
                        name: "Terminal".into(),
                        icon: "terminal".into(),
                        color: "neutral".into(),
                        size: "1x1".into(),
                        action: "open_app".into(),
                        target: "wt.exe".into(),
                    },
                    DeckButton {
                        id: "btn-s5".into(),
                        name: "Notepad".into(),
                        icon: "app".into(),
                        color: "neutral".into(),
                        size: "1x1".into(),
                        action: "open_app".into(),
                        target: "notepad.exe".into(),
                    },
                ],
            }],
        },
        DeckProfile {
            id: "prof-gaming".into(),
            name: "Gaming".into(),
            pages: vec![DeckPage {
                id: "page-gaming-1".into(),
                name: "Page 1".into(),
                buttons: vec![
                    DeckButton {
                        id: "btn-g1".into(),
                        name: "Mic Mute".into(),
                        icon: "mic".into(),
                        color: "rose".into(),
                        size: "2x1".into(),
                        action: "mic_mute".into(),
                        target: String::new(),
                    },
                    DeckButton {
                        id: "btn-g2".into(),
                        name: "Vol 80%".into(),
                        icon: "vol".into(),
                        color: "violet".into(),
                        size: "1x1".into(),
                        action: "volume_set".into(),
                        target: "80".into(),
                    },
                    DeckButton {
                        id: "btn-g3".into(),
                        name: "Mute Audio".into(),
                        icon: "vol".into(),
                        color: "neutral".into(),
                        size: "1x1".into(),
                        action: "mute_audio".into(),
                        target: String::new(),
                    },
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
    #[serde(default = "default_auto")]
    pub media_source_mode: String, // "auto" or app_id substring
    #[serde(default)]
    pub ignored_apps: Vec<String>,
    #[serde(default = "default_true")]
    pub discord_rpc_enabled: bool,
    #[serde(default)]
    pub discord_client_id: String,
    #[serde(default = "default_music_folders")]
    pub music_folders: Vec<String>,
    #[serde(default)]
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
            media_source_mode: default_auto(),
            ignored_apps: Vec::new(),
            discord_rpc_enabled: true,
            discord_client_id: String::new(),
            music_folders: default_music_folders(),
            usb_auto_bridge: false,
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
        let dir = SecurityState::data_dir();
        let _ = fs::create_dir_all(&dir);
        if let Ok(json) = serde_json::to_string_pretty(self) {
            let _ = fs::write(Self::file_path(), json);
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
pub fn run_adb_reverse(adb_path: &str, port: u16) -> Result<String, String> {
    let bin = if adb_path.trim().is_empty() {
        "adb"
    } else {
        adb_path.trim()
    };
    let spec = format!("tcp:{port}");
    let out = Command::new(bin)
        .args(["reverse", &spec, &spec])
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .map_err(|e| format!("Could not run '{bin}': {e}"))?;

    if out.status.success() {
        Ok(format!("USB bridged (tcp:{port})"))
    } else {
        let err = String::from_utf8_lossy(&out.stderr).trim().to_string();
        if err.is_empty() {
            Err("No USB Android device detected (check USB debugging)".into())
        } else {
            Err(err)
        }
    }
}

/// Checks whether Windows Firewall has an inbound allow rule mentioning Solenne or port 9443.
pub fn check_windows_firewall(port: u16) -> String {
    let out = Command::new("netsh")
        .args(["advfirewall", "firewall", "show", "rule", "name=all", "dir=in"])
        .creation_flags(CREATE_NO_WINDOW)
        .output();

    match out {
        Ok(o) if o.status.success() => {
            let txt = String::from_utf8_lossy(&o.stdout).to_lowercase();
            let port_str = port.to_string();
            if txt.contains("solenne") || txt.contains(&port_str) {
                format!("Allowed (port {port} rule found)")
            } else {
                format!("No explicit rule for port {port}")
            }
        }
        _ => "Unable to query Windows Firewall".to_string(),
    }
}

/// Opens %LOCALAPPDATA%\Solenne in Windows Explorer.
pub fn open_data_folder() {
    let dir = SecurityState::data_dir();
    let _ = fs::create_dir_all(&dir);
    let _ = Command::new("explorer.exe").arg(dir).spawn();
}

/// Launches an application or executable on Windows.
pub fn open_windows_app(target: &str) -> Result<(), String> {
    let clean = target.trim();
    if clean.is_empty() {
        return Err("No application path or command configured".into());
    }
    Command::new("cmd")
        .args(["/C", "start", "", clean])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Failed to launch '{clean}': {e}"))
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

/// Opens a website URL in the default Windows browser.
pub fn open_windows_url(raw_url: &str) -> Result<(), String> {
    let clean = raw_url.trim();
    if clean.is_empty() {
        return Err("No website URL configured".into());
    }
    let url = if clean.starts_with("http://") || clean.starts_with("https://") {
        clean.to_string()
    } else {
        format!("https://{clean}")
    };
    Command::new("cmd")
        .args(["/C", "start", "", &url])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Failed to open '{url}': {e}"))
}

/// Runs a user-defined custom Windows shell / PowerShell / CLI command silently.
pub fn run_custom_command(cmd_line: &str) -> Result<(), String> {
    let clean = cmd_line.trim();
    if clean.is_empty() {
        return Err("No custom command configured".into());
    }
    Command::new("cmd")
        .args(["/C", clean])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map(|_| ())
        .map_err(|e| format!("Custom command failed: {e}"))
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

/// Puts the Windows PC to sleep.
pub fn sleep_windows_pc() {
    let _ = Command::new("rundll32.exe")
        .args(["powrprof.dll,SetSuspendState", "0,1,0"])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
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
