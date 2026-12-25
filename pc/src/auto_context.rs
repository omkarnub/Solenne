use crate::pc_settings::DeckProfile;
use crate::protocol::ServerMessage;
use crate::security::SecurityState;
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::PathBuf;
use std::sync::{OnceLock, RwLock};
use std::time::{Instant, SystemTime};
use windows::core::PWSTR;
use windows::Win32::Foundation::{CloseHandle, HWND, RECT};
use windows::Win32::System::Threading::{
    OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION,
};
use windows::Win32::UI::WindowsAndMessaging::{
    GetClassNameW, GetForegroundWindow, GetSystemMetrics, GetWindowLongW, GetWindowRect,
    GetWindowTextLengthW, GetWindowTextW, GetWindowThreadProcessId, IsIconic, IsWindowVisible,
    GWL_STYLE, SM_CXSCREEN, SM_CYSCREEN, WS_CAPTION,
};

// =========================================================================
// SOLENNE AUTO-CONTEXT ENGINE (Zero-Jitter Native Win32 Foreground Tracker)
// - 200ms pure-Win32 foreground inspection (<0.02% CPU, zero PowerShell/WMI)
// - Ignores Windows shell overlays (Start, Search, Taskbar, Alt+Tab, Lock)
// - 650ms hysteresis debounce prevents flicker during fast Alt+Tab
// - Smart manual-override pin: tapping a profile manually pins it for the
//   current app and resumes automatically when you switch to another app
// - 4-tier classifier: Custom Rules -> Browser Titles -> 50+ Apps -> Fullscreen Game
// =========================================================================

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AutoContextRule {
    #[serde(default)]
    pub process_contains: String,
    #[serde(default)]
    pub title_contains: String,
    pub profile_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AutoContextConfig {
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default = "default_debounce_ms")]
    pub debounce_ms: u64,
    #[serde(default = "default_true")]
    pub fullscreen_gaming: bool,
    #[serde(default)]
    pub custom_rules: Vec<AutoContextRule>,
}

fn default_true() -> bool {
    true
}

fn default_debounce_ms() -> u64 {
    650
}

impl Default for AutoContextConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            debounce_ms: 650,
            fullscreen_gaming: true,
            custom_rules: Vec::new(),
        }
    }
}

impl AutoContextConfig {
    fn path() -> PathBuf {
        SecurityState::data_dir().join("auto_context.json")
    }

    pub fn load() -> Self {
        let p = Self::path();
        if let Ok(raw) = fs::read_to_string(&p) {
            if let Ok(cfg) = serde_json::from_str::<Self>(&raw) {
                return cfg;
            }
        }
        let def = Self::default();
        def.save();
        def
    }

    pub fn save(&self) {
        if let Err(e) = crate::security::atomic_write_json(&Self::path(), self) {
            eprintln!("[AutoContext] Failed to save config: {e}");
        }
    }
}

#[derive(Debug, Clone)]
pub struct AutoContextDecision {
    pub profile_to_switch: Option<String>,
    pub state_msg: ServerMessage,
}

#[derive(Debug, Clone)]
struct ForegroundInfo {
    process_stem: String,
    display_name: String,
    title: String,
    is_fullscreen: bool,
}

struct SharedControl {
    config: AutoContextConfig,
    config_mtime: Option<SystemTime>,
    pinned_process: Option<String>,
    pinned_profile: Option<String>,
    force_reeval: bool,
    latest_msg: Option<ServerMessage>,
}

static SHARED: OnceLock<RwLock<SharedControl>> = OnceLock::new();

fn shared() -> &'static RwLock<SharedControl> {
    SHARED.get_or_init(|| {
        let cfg = AutoContextConfig::load();
        let mtime = fs::metadata(AutoContextConfig::path())
            .ok()
            .and_then(|m| m.modified().ok());
        RwLock::new(SharedControl {
            config: cfg,
            config_mtime: mtime,
            pinned_process: None,
            pinned_profile: None,
            force_reeval: true,
            latest_msg: None,
        })
    })
}

pub fn get_config_snapshot() -> AutoContextConfig {
    shared()
        .read()
        .map(|g| g.config.clone())
        .unwrap_or_default()
}

pub fn update_config(next: AutoContextConfig) -> ServerMessage {
    let clamped = AutoContextConfig {
        enabled: next.enabled,
        debounce_ms: next.debounce_ms.clamp(250, 2500),
        fullscreen_gaming: next.fullscreen_gaming,
        custom_rules: next.custom_rules,
    };
    if let Ok(mut g) = shared().write() {
        g.config = clamped.clone();
        g.config.save();
        g.config_mtime = fs::metadata(AutoContextConfig::path())
            .ok()
            .and_then(|m| m.modified().ok());
        g.pinned_process = None;
        g.pinned_profile = None;
        g.force_reeval = true;
        let msg = ServerMessage::AutoContextState {
            enabled: clamped.enabled,
            locked_manual: false,
            app_name: String::new(),
            process_name: String::new(),
            matched_profile: String::new(),
            reason: if clamped.enabled { "updated".into() } else { "paused".into() },
        };
        g.latest_msg = Some(msg.clone());
        return msg;
    }
    ServerMessage::AutoContextState {
        enabled: clamped.enabled,
        locked_manual: false,
        app_name: String::new(),
        process_name: String::new(),
        matched_profile: String::new(),
        reason: "updated".into(),
    }
}

pub fn latest_state_msg() -> Option<ServerMessage> {
    shared().read().ok().and_then(|g| g.latest_msg.clone())
}

pub fn set_enabled(enabled: bool) -> ServerMessage {
    if let Ok(mut g) = shared().write() {
        g.config.enabled = enabled;
        g.config.save();
        g.config_mtime = fs::metadata(AutoContextConfig::path())
            .ok()
            .and_then(|m| m.modified().ok());
        if enabled {
            g.pinned_process = None;
            g.pinned_profile = None;
            g.force_reeval = true;
        }
        let msg = match &g.latest_msg {
            Some(ServerMessage::AutoContextState {
                app_name,
                process_name,
                matched_profile,
                ..
            }) => ServerMessage::AutoContextState {
                enabled,
                locked_manual: false,
                app_name: app_name.clone(),
                process_name: process_name.clone(),
                matched_profile: matched_profile.clone(),
                reason: if enabled { "resumed".into() } else { "paused".into() },
            },
            _ => ServerMessage::AutoContextState {
                enabled,
                locked_manual: false,
                app_name: String::new(),
                process_name: String::new(),
                matched_profile: String::new(),
                reason: if enabled { "resumed".into() } else { "paused".into() },
            },
        };
        g.latest_msg = Some(msg.clone());
        return msg;
    }
    ServerMessage::AutoContextState {
        enabled,
        locked_manual: false,
        app_name: String::new(),
        process_name: String::new(),
        matched_profile: String::new(),
        reason: if enabled { "resumed".into() } else { "paused".into() },
    }
}

pub fn resume_auto() -> Option<ServerMessage> {
    if let Ok(mut g) = shared().write() {
        g.config.enabled = true;
        g.pinned_process = None;
        g.pinned_profile = None;
        g.force_reeval = true;
        if let Some(ServerMessage::AutoContextState {
            app_name,
            process_name,
            matched_profile,
            ..
        }) = &g.latest_msg
        {
            let msg = ServerMessage::AutoContextState {
                enabled: true,
                locked_manual: false,
                app_name: app_name.clone(),
                process_name: process_name.clone(),
                matched_profile: matched_profile.clone(),
                reason: "resumed".into(),
            };
            g.latest_msg = Some(msg.clone());
            return Some(msg);
        }
    }
    None
}

/// Called whenever the user manually taps a profile on the phone or PC UI.
/// Pins that manual choice for the current foreground app so Auto-Context
/// never fights the user, and resumes smoothly once they switch to another app.
pub fn notify_manual_profile_selected(profile: &str) -> Option<ServerMessage> {
    let fg = sample_foreground_window();
    if let Ok(mut g) = shared().write() {
        let proc_stem = fg
            .as_ref()
            .map(|f| f.process_stem.clone())
            .unwrap_or_default();
        let app_name = fg
            .as_ref()
            .map(|f| f.display_name.clone())
            .unwrap_or_default();
        if g.config.enabled && !proc_stem.is_empty() {
            g.pinned_process = Some(proc_stem.clone());
            g.pinned_profile = Some(profile.to_string());
        }
        let msg = ServerMessage::AutoContextState {
            enabled: g.config.enabled,
            locked_manual: g.config.enabled && g.pinned_process.is_some(),
            app_name,
            process_name: proc_stem,
            matched_profile: profile.to_string(),
            reason: "manual_pin".into(),
        };
        g.latest_msg = Some(msg.clone());
        return Some(msg);
    }
    None
}

pub struct AutoContextEngine {
    pending_key: Option<String>,
    pending_since: Option<Instant>,
    last_committed_proc: String,
    last_committed_profile: String,
    last_emitted_msg: Option<ServerMessage>,
    last_cfg_check: Instant,
}

impl AutoContextEngine {
    pub fn new() -> Self {
        Self {
            pending_key: None,
            pending_since: None,
            last_committed_proc: String::new(),
            last_committed_profile: String::new(),
            last_emitted_msg: None,
            last_cfg_check: Instant::now(),
        }
    }

    fn maybe_hot_reload_config(&mut self) {
        if self.last_cfg_check.elapsed().as_secs() < 5 {
            return;
        }
        self.last_cfg_check = Instant::now();
        let p = AutoContextConfig::path();
        let mtime = fs::metadata(&p).ok().and_then(|m| m.modified().ok());
        if let Ok(mut g) = shared().write() {
            if mtime.is_some() && mtime != g.config_mtime {
                if let Ok(raw) = fs::read_to_string(&p) {
                    if let Ok(mut cfg) = serde_json::from_str::<AutoContextConfig>(&raw) {
                        cfg.debounce_ms = cfg.debounce_ms.clamp(250, 2500);
                        g.config = cfg;
                        g.config_mtime = mtime;
                        g.force_reeval = true;
                    }
                }
            }
        }
    }

    /// Runs every ~200ms on a lightweight blocking tick.
    /// Returns `Some(AutoContextDecision)` only when state or active profile should update.
    pub fn tick(
        &mut self,
        current_active_profile: &str,
        available_profiles: &[DeckProfile],
    ) -> Option<AutoContextDecision> {
        self.maybe_hot_reload_config();

        let (cfg, pinned_proc, pinned_prof, force_reeval) = {
            let mut g = shared().write().ok()?;
            let force = g.force_reeval;
            g.force_reeval = false;
            (
                g.config.clone(),
                g.pinned_process.clone(),
                g.pinned_profile.clone(),
                force,
            )
        };

        let fg = sample_foreground_window()?;

        // If Auto-Context is paused, only update app_name display quietly without switching
        if !cfg.enabled {
            let msg = ServerMessage::AutoContextState {
                enabled: false,
                locked_manual: false,
                app_name: fg.display_name,
                process_name: fg.process_stem,
                matched_profile: current_active_profile.to_string(),
                reason: "paused".into(),
            };
            if self.last_emitted_msg.as_ref() != Some(&msg) {
                self.last_emitted_msg = Some(msg.clone());
                if let Ok(mut g) = shared().write() {
                    g.latest_msg = Some(msg.clone());
                }
                return Some(AutoContextDecision {
                    profile_to_switch: None,
                    state_msg: msg,
                });
            }
            return None;
        }

        // Check manual pin: stays pinned while user remains in the same app,
        // automatically unpins once the user switches to a different app!
        if let Some(ref p_proc) = pinned_proc {
            if p_proc == &fg.process_stem {
                let pinned_name = pinned_prof
                    .clone()
                    .unwrap_or_else(|| current_active_profile.to_string());
                let msg = ServerMessage::AutoContextState {
                    enabled: true,
                    locked_manual: true,
                    app_name: fg.display_name,
                    process_name: fg.process_stem,
                    matched_profile: pinned_name,
                    reason: "manual_pin".into(),
                };
                if self.last_emitted_msg.as_ref() != Some(&msg) {
                    self.last_emitted_msg = Some(msg.clone());
                    if let Ok(mut g) = shared().write() {
                        g.latest_msg = Some(msg.clone());
                    }
                    return Some(AutoContextDecision {
                        profile_to_switch: None,
                        state_msg: msg,
                    });
                }
                return None;
            }
        }

        // Classify foreground app -> (target_profile_name, reason)
        let (target_profile, reason) = classify_context(
            &fg,
            &cfg,
            available_profiles,
            current_active_profile,
        );

        let candidate_key = format!("{}::{}", fg.process_stem, target_profile);

        // If this is a new context candidate (and not force_reeval), apply stability debounce
        if !force_reeval && (fg.process_stem != self.last_committed_proc || target_profile != self.last_committed_profile) {
            if self.pending_key.as_deref() != Some(candidate_key.as_str()) {
                self.pending_key = Some(candidate_key);
                self.pending_since = Some(Instant::now());
                return None;
            }
            let elapsed_ms = self
                .pending_since
                .map(|t| t.elapsed().as_millis() as u64)
                .unwrap_or(0);
            if elapsed_ms < cfg.debounce_ms {
                return None;
            }
        }

        // Candidate is stable -> commit!
        self.pending_key = None;
        self.pending_since = None;
        self.last_committed_proc = fg.process_stem.clone();
        self.last_committed_profile = target_profile.clone();

        // Clear any stale manual pin since we switched to a new stable app
        if pinned_proc.is_some() {
            if let Ok(mut g) = shared().write() {
                g.pinned_process = None;
                g.pinned_profile = None;
            }
        }

        let should_switch = !target_profile.is_empty()
            && !target_profile.eq_ignore_ascii_case(current_active_profile);

        let msg = ServerMessage::AutoContextState {
            enabled: true,
            locked_manual: false,
            app_name: fg.display_name,
            process_name: fg.process_stem,
            matched_profile: target_profile.clone(),
            reason,
        };

        if !should_switch && self.last_emitted_msg.as_ref() == Some(&msg) {
            return None;
        }

        self.last_emitted_msg = Some(msg.clone());
        if let Ok(mut g) = shared().write() {
            g.latest_msg = Some(msg.clone());
        }

        Some(AutoContextDecision {
            profile_to_switch: if should_switch { Some(target_profile) } else { None },
            state_msg: msg,
        })
    }
}

// =========================================================================
// NATIVE WIN32 FOREGROUND SAMPLER
// =========================================================================

fn sample_foreground_window() -> Option<ForegroundInfo> {
    unsafe {
        let hwnd: HWND = GetForegroundWindow();
        if hwnd.0.is_null() {
            return None;
        }
        if !IsWindowVisible(hwnd).as_bool() || IsIconic(hwnd).as_bool() {
            return None;
        }

        let mut pid = 0u32;
        GetWindowThreadProcessId(hwnd, Some(&mut pid));
        if pid == 0 {
            return None;
        }

        let raw_stem = process_stem_for_pid(pid);
        if raw_stem.is_empty() {
            return None;
        }
        let stem_lower = raw_stem.to_lowercase();

        // Read window class name to ignore transient shell overlays / taskbar / Alt+Tab
        let mut cls_buf = [0u16; 128];
        let cls_len = GetClassNameW(hwnd, &mut cls_buf);
        let class_name = if cls_len > 0 {
            String::from_utf16_lossy(&cls_buf[..cls_len as usize])
        } else {
            String::new()
        };

        if is_ignored_shell_or_transient(&stem_lower, &class_name) {
            return None;
        }

        let title_len = GetWindowTextLengthW(hwnd);
        let title = if title_len > 0 {
            let mut tbuf = vec![0u16; (title_len + 1) as usize];
            let copied = GetWindowTextW(hwnd, &mut tbuf);
            if copied > 0 {
                String::from_utf16_lossy(&tbuf[..copied as usize]).trim().to_string()
            } else {
                String::new()
            }
        } else {
            String::new()
        };

        // Detect borderless or exclusive fullscreen across any monitor
        let mut rect = RECT::default();
        let is_fullscreen = if GetWindowRect(hwnd, &mut rect).is_ok() {
            let w = rect.right - rect.left;
            let h = rect.bottom - rect.top;
            let sw = GetSystemMetrics(SM_CXSCREEN);
            let sh = GetSystemMetrics(SM_CYSCREEN);
            let style = GetWindowLongW(hwnd, GWL_STYLE);
            let has_caption = (style & (WS_CAPTION.0 as i32)) != 0;
            (w >= 1272 && h >= 712) && (!has_caption || (w >= sw - 6 && h >= sh - 6))
        } else {
            false
        };

        let display_name = pretty_app_name(&stem_lower, &raw_stem);

        Some(ForegroundInfo {
            process_stem: stem_lower,
            display_name,
            title,
            is_fullscreen,
        })
    }
}

unsafe fn process_stem_for_pid(pid: u32) -> String {
    let Ok(handle) = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) else {
        return String::new();
    };
    let mut cap = 1024usize;
    let mut buf = vec![0u16; cap];
    let full_opt = loop {
        let mut len = buf.len() as u32;
        if QueryFullProcessImageNameW(
            handle,
            PROCESS_NAME_WIN32,
            PWSTR(buf.as_mut_ptr()),
            &mut len,
        )
        .is_ok()
        {
            break Some(String::from_utf16_lossy(&buf[..len as usize]));
        }
        if cap >= 32768 {
            break None;
        }
        cap *= 2;
        buf.resize(cap, 0);
    };
    let _ = CloseHandle(handle);
    let Some(full) = full_opt else {
        return String::new();
    };
    std::path::Path::new(&full)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_string()
}

fn is_ignored_shell_or_transient(stem: &str, class_name: &str) -> bool {
    matches!(
        stem,
        "shellexperiencehost"
            | "startmenuexperiencehost"
            | "searchhost"
            | "searchapp"
            | "textinputhost"
            | "lockapp"
            | "logonui"
            | "screenclippinghost"
            | "snippingtool"
            | "applicationframehost"
            | "solenne-pc"
            | "solenne"
            | "pickerhost"
            | "credentialuibroker"
            | "consent"
    ) || matches!(
        class_name,
        "Shell_TrayWnd"
            | "Shell_SecondaryTrayWnd"
            | "NotifyIconOverflowWindow"
            | "MultitaskingViewFrame"
            | "TaskListThumbnailWnd"
            | "Windows.UI.Core.CoreWindow"
            | "Progman"
            | "WorkerW"
            | "XamlExplorerHostIslandWindow"
    )
}

// =========================================================================
// 4-TIER SMART CLASSIFIER & PROFILE RESOLVER
// =========================================================================

fn classify_context(
    fg: &ForegroundInfo,
    cfg: &AutoContextConfig,
    profiles: &[DeckProfile],
    current_profile: &str,
) -> (String, String) {
    let proc = fg.process_stem.as_str();
    let title_l = fg.title.to_lowercase();

    // Tier 1: User Custom Rules (highest priority)
    for rule in &cfg.custom_rules {
        let p_ok = rule.process_contains.trim().is_empty()
            || proc.contains(&rule.process_contains.trim().to_lowercase());
        let t_ok = rule.title_contains.trim().is_empty()
            || title_l.contains(&rule.title_contains.trim().to_lowercase());
        if p_ok && t_ok && !rule.profile_name.trim().is_empty() {
            if let Some(matched) = resolve_exact_or_fuzzy_profile(profiles, &rule.profile_name) {
                return (matched, "custom_rule".into());
            }
        }
    }

    // Tier 2: Browser & Multi-purpose App Window Title Intelligence
    let is_browser = matches!(
        proc,
        "chrome" | "msedge" | "brave" | "firefox" | "opera" | "vivaldi" | "zen" | "arc" | "waterfox" | "thorium"
    );
    if is_browser {
        if contains_any(
            &title_l,
            &[
                "youtube music",
                "spotify",
                "soundcloud",
                "apple music",
                "tidal",
                "netflix",
                "prime video",
                "hotstar",
                "crunchyroll",
                "twitch",
            ],
        ) {
            return (
                resolve_category_profile(profiles, "music", current_profile),
                "title".into(),
            );
        }
        if contains_any(
            &title_l,
            &[
                "github",
                "gitlab",
                "stack overflow",
                "leetcode",
                "chatgpt",
                "claude",
                "gemini",
                "notion",
                "figma",
                "localhost",
                "127.0.0.1",
                "coursera",
                "udemy",
                "colab",
                "jupyter",
                "overleaf",
                "arxiv",
                "documentation",
                "mdn web docs",
            ],
        ) {
            return (
                resolve_category_profile(profiles, "study", current_profile),
                "title".into(),
            );
        }
        // Neutral browser tab -> keep current profile to avoid annoying flips
        return (current_profile.to_string(), "neutral".into());
    }

    if (proc == "javaw" || proc == "java") && title_l.contains("minecraft") {
        return (
            resolve_category_profile(profiles, "gaming", current_profile),
            "rule".into(),
        );
    }

    // Tier 3: Built-in Process Rules
    let is_study = matches!(
        proc,
        "code"
            | "cursor"
            | "windsurf"
            | "antigravity"
            | "devenv"
            | "idea64"
            | "pycharm64"
            | "studio64"
            | "clion64"
            | "webstorm64"
            | "goland64"
            | "rider64"
            | "zed"
            | "sublime_text"
            | "notepad++"
            | "nvim"
            | "windowsterminal"
            | "wt"
            | "powershell"
            | "pwsh"
            | "cmd"
            | "alacritty"
            | "wezterm-gui"
            | "obsidian"
            | "notion"
            | "onenote"
            | "winword"
            | "excel"
            | "powerpnt"
            | "acrobat"
            | "acrord32"
            | "foxitpdfreader"
            | "sumatrapdf"
            | "anki"
            | "figma"
            | "blender"
            | "matlab"
            | "acad"
            | "sldworks"
    );
    if is_study {
        return (
            resolve_category_profile(profiles, "study", current_profile),
            "rule".into(),
        );
    }

    let is_gaming = matches!(
        proc,
        "valorant-win64-shipping"
            | "valorant"
            | "cs2"
            | "csgo"
            | "gta5"
            | "gtav"
            | "playgtav"
            | "eldenring"
            | "cyberpunk2077"
            | "minecraft.windows"
            | "fortniteclient-win64-shipping"
            | "r5apex"
            | "overwatch"
            | "rocketleague"
            | "league of legends"
            | "dota2"
            | "genshinimpact"
            | "client-win64-shipping"
            | "tslgame"
            | "cod"
            | "modernwarfare"
            | "forzahorizon5"
            | "rdr2"
            | "witcher3"
            | "bg3"
            | "bg3_dx11"
            | "helldivers2"
            | "palworld-win64-shipping"
            | "hollow_knight"
            | "celeste"
            | "hades"
            | "hades2"
            | "obs64"
            | "retroarch"
            | "ryujinx"
            | "pcsx2-qt"
            | "rpcs3"
            | "playnite.fullscreenapp"
    );
    if is_gaming {
        return (
            resolve_category_profile(profiles, "gaming", current_profile),
            "rule".into(),
        );
    }

    let is_media = matches!(
        proc,
        "spotify"
            | "applemusic"
            | "tidal"
            | "foobar2000"
            | "musicbee"
            | "vlc"
            | "mpv"
            | "potplayermini64"
            | "wmplayer"
            | "ytmdesktop"
            | "pear-desktop"
    );
    if is_media {
        return (
            resolve_category_profile(profiles, "music", current_profile),
            "rule".into(),
        );
    }

    // Tier 4: Automatic Fullscreen Game Detector (catches any Steam/indie game automatically!)
    let is_non_game_app = matches!(
        proc,
        "explorer" | "taskmgr" | "discord" | "telegram" | "whatsapp" | "slack" | "teams" | "zoom" | "photos"
    );
    if cfg.fullscreen_gaming && fg.is_fullscreen && !is_non_game_app {
        return (
            resolve_category_profile(profiles, "gaming", current_profile),
            "fullscreen_game".into(),
        );
    }

    // Unmapped neutral desktop app (e.g. File Explorer, Discord) -> keep current profile smoothly
    (current_profile.to_string(), "neutral".into())
}

fn contains_any(haystack: &str, needles: &[&str]) -> bool {
    needles.iter().any(|n| haystack.contains(n))
}

fn resolve_exact_or_fuzzy_profile(profiles: &[DeckProfile], name: &str) -> Option<String> {
    let target = name.trim().to_lowercase();
    profiles
        .iter()
        .find(|p| p.name.to_lowercase() == target)
        .or_else(|| profiles.iter().find(|p| p.name.to_lowercase().contains(&target)))
        .map(|p| p.name.clone())
}

fn resolve_category_profile(
    profiles: &[DeckProfile],
    category: &str,
    fallback: &str,
) -> String {
    let aliases: &[&str] = match category {
        "study" => &["study", "work", "dev", "code", "focus", "prod"],
        "gaming" => &["gaming", "game", "play", "stream"],
        "music" => &["music", "media", "chill", "audio", "default"],
        _ => &[category],
    };
    for alias in aliases {
        if let Some(p) = profiles.iter().find(|p| p.name.to_lowercase().contains(alias)) {
            return p.name.clone();
        }
    }
    fallback.to_string()
}

fn pretty_app_name(stem_lower: &str, raw_stem: &str) -> String {
    match stem_lower {
        "code" => "VS Code".into(),
        "cursor" => "Cursor".into(),
        "windsurf" => "Windsurf".into(),
        "devenv" => "Visual Studio".into(),
        "studio64" => "Android Studio".into(),
        "idea64" => "IntelliJ IDEA".into(),
        "pycharm64" => "PyCharm".into(),
        "windowsterminal" | "wt" => "Terminal".into(),
        "pwsh" | "powershell" => "PowerShell".into(),
        "msedge" => "Edge".into(),
        "chrome" => "Chrome".into(),
        "brave" => "Brave".into(),
        "firefox" => "Firefox".into(),
        "winword" => "Word".into(),
        "powerpnt" => "PowerPoint".into(),
        "excel" => "Excel".into(),
        "obs64" => "OBS Studio".into(),
        "valorant-win64-shipping" | "valorant" => "Valorant".into(),
        "fortniteclient-win64-shipping" => "Fortnite".into(),
        "cs2" => "CS2".into(),
        "gta5" | "gtav" | "playgtav" => "GTA V".into(),
        "eldenring" => "Elden Ring".into(),
        "cyberpunk2077" => "Cyberpunk 2077".into(),
        "r5apex" => "Apex Legends".into(),
        "spotify" => "Spotify".into(),
        "vlc" => "VLC".into(),
        "explorer" => "Explorer".into(),
        _ => {
            let clean = raw_stem
                .replace("-Win64-Shipping", "")
                .replace("-win64-shipping", "")
                .replace(['_', '-'], " ");
            let mut chars = clean.chars();
            match chars.next() {
                None => String::new(),
                Some(first) => first.to_uppercase().collect::<String>() + chars.as_str(),
            }
        }
    }
}
