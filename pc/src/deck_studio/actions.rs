use crate::audio::AudioCommand;
use crate::deck_controls;
use crate::deck_studio::model::{CatalogGroup, CatalogItem, DeckCatalogResponse};
use crate::pc_settings::{
    empty_windows_recycle_bin, hibernate_windows_pc, lock_windows_workstation, open_windows_app,
    open_windows_app_new_window, open_windows_file, open_windows_folder, open_windows_url,
    restart_windows_pc, run_custom_command, run_custom_webhook, shutdown_windows_pc,
    sign_out_windows_pc, sleep_windows_pc, toggle_windows_dark_mode, turn_off_display,
    DeckButton, MacroStep, PcSettings,
};
use std::sync::mpsc as std_mpsc;

pub const CONFIRM_PREFIX: &str = "CONFIRMATION_REQUIRED:";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TriggerOrigin {
    PcLocal,
    PhoneRemote,
}

pub fn build_catalog() -> DeckCatalogResponse {
    let mk = |id: &str, label: &str, icon: &str, action: &str, size: &str, meta: &str, target: &str| CatalogItem {
        id: id.into(),
        label: label.into(),
        icon: icon.into(),
        action: action.into(),
        size: size.into(),
        meta: meta.into(),
        target: target.into(),
        steps: Vec::new(),
        link_type: String::new(),
        toggle_mode: String::new(),
        hold_to_confirm: action == "empty_trash",
    };
    let mk_ind = |id: &str, label: &str, icon: &str, action: &str, size: &str, meta: &str, target: &str, mode: &str| CatalogItem {
        id: id.into(),
        label: label.into(),
        icon: icon.into(),
        action: action.into(),
        size: size.into(),
        meta: meta.into(),
        target: target.into(),
        steps: Vec::new(),
        link_type: String::new(),
        toggle_mode: mode.into(),
        hold_to_confirm: false,
    };

    let controls = vec![
        CatalogGroup {
            group: "Sliders".into(),
            items: vec![
                mk("slider_vol", "Master Volume", "vol", "widget_volume", "4x1", "Horiz / Vert", ""),
                mk("slider_bright", "Brightness", "sun", "widget_brightness", "1x3", "Vert / Horiz", ""),
            ],
        },
        CatalogGroup {
            group: "Media & Audio".into(),
            items: vec![
                mk("c_play", "Play / Pause", "play", "media_play_pause", "1x1", "Media", ""),
                mk("c_prev", "Previous", "skip_prev", "media_prev", "1x1", "Media", ""),
                mk("c_next", "Next Track", "skip_next", "media_next", "1x1", "Media", ""),
                mk("c_mute", "Mute Audio", "vol_mute", "mute_audio", "1x1", "Audio", ""),
                mk("c_vup", "Volume +", "vol_up", "volume_up", "1x1", "Audio", ""),
                mk("c_vdn", "Volume -", "vol_down", "volume_down", "1x1", "Audio", ""),
                mk("c_mic", "Mute Mic", "mic", "mic_mute", "1x1", "Audio", ""),
                mk("c_aout", "Audio Output", "headphones", "audio_cycle", "1x1", "Cycle", ""),
            ],
        },
        CatalogGroup {
            group: "Windows Controls".into(),
            items: vec![
                mk("w_proj", "Project", "monitor", "win_project", "1x1", "Win+P", ""),
                mk("w_cast", "Cast", "cast", "win_cast", "1x1", "Win+K", ""),
                mk("w_cap", "Live Captions", "captions", "win_captions", "1x1", "Win+Ctrl+L", ""),
                mk("w_acc", "Accessibility", "accessibility", "win_accessibility", "1x1", "Win+U", ""),
                mk("w_dark", "Dark Mode", "contrast", "win_dark_mode", "1x1", "Theme Toggle", ""),
                mk("w_nl", "Night Light", "moon", "night_light", "1x1", "Display", ""),
                mk("w_dnd", "Do Not Disturb", "bell_off", "dnd_toggle", "1x1", "Focus", ""),
                mk("w_osk", "On-Screen Kbd", "keyboard", "win_osk", "1x1", "osk.exe", ""),
                mk("w_tkbd", "Touch Keyboard", "keyboard", "win_touch_kbd", "1x1", "TabTip.exe", ""),
                mk("w_winx", "Win+X Menu", "windows", "win_x_menu", "1x1", "Win+X", ""),
                mk("w_snip", "Snipping Tool", "camera", "screen_snip", "1x1", "Win+Shift+S", ""),
                mk("w_emoji", "Emoji Picker", "smile", "emoji_picker", "1x1", "Win+.", ""),
                mk("w_clip", "Clipboard", "clipboard", "win_clipboard", "1x1", "Win+V", ""),
                mk("w_desk", "Show Desktop", "desktop", "show_desktop", "1x1", "Win+D", ""),
                mk("w_tview", "Task View", "layers", "task_view", "1x1", "Win+Tab", ""),
                mk("w_tmgr", "Task Manager", "activity", "task_manager", "1x1", "Ctrl+Shift+Esc", ""),
                mk("w_exp", "File Explorer", "folder", "file_explorer", "1x1", "Win+E", ""),
                mk("w_set", "Win Settings", "settings", "win_settings", "1x1", "Win+I", ""),
                mk("w_calc", "Calculator", "calculator", "calculator", "1x1", "calc.exe", ""),
                mk("w_term", "Terminal", "terminal", "terminal", "1x1", "wt.exe", ""),
                mk("w_qset", "Quick Settings", "sliders", "quick_settings", "1x1", "Win+A", ""),
                mk("w_srch", "Win Search", "search", "win_search", "1x1", "Win+S", ""),
                mk("w_wifi", "Wi-Fi Settings", "wifi", "wifi_settings", "1x1", "ms-settings", ""),
                mk("w_bt", "Bluetooth", "bluetooth", "bluetooth_settings", "1x1", "ms-settings", ""),
                mk("w_snd", "Sound Settings", "vol", "sound_settings", "1x1", "ms-settings", ""),
                mk("w_bat", "Battery", "battery_saver", "battery_settings", "1x1", "ms-settings", ""),
            ],
        },
        CatalogGroup {
            group: "Window & Display".into(),
            items: vec![
                mk("wd_disp", "Displays Popup", "monitor", "display_mode", "1x1", "Phone Popup", ""),
                mk("wd_wins", "Windows Popup", "windows", "open_windows", "1x1", "Phone Popup", ""),
                mk("wd_clip", "Clip Sync", "clipboard", "open_clipboard", "1x1", "Phone Popup", ""),
                mk("wd_bup", "Bright +", "sun", "brightness_up", "1x1", "+10%", ""),
                mk("wd_bdn", "Bright -", "sun", "brightness_down", "1x1", "-10%", ""),
                mk("wd_doff", "Display Off", "moon", "display_off", "1x1", "Screen Off", ""),
                mk("wd_sl", "Snap Left", "layout", "snap_left", "1x1", "Win+Left", ""),
                mk("wd_sr", "Snap Right", "layout", "snap_right", "1x1", "Win+Right", ""),
                mk("wd_max", "Maximize", "layout", "win_maximize", "1x1", "Win+Up", ""),
                mk("wd_min", "Minimize", "layout", "win_minimize", "1x1", "Win+Down", ""),
                mk("wd_cls", "Close Window", "x_square", "win_close", "1x1", "Alt+F4", ""),
                mk("wd_dn", "Next Desktop", "skip_next", "desktop_next", "1x1", "Ctrl+Win+→", ""),
                mk("wd_dp", "Prev Desktop", "skip_prev", "desktop_prev", "1x1", "Ctrl+Win+←", ""),
                mk("wd_trash", "Empty Trash", "trash", "empty_trash", "1x1", "Recycle Bin", ""),
            ],
        },
        CatalogGroup {
            group: "Power Plans & Session".into(),
            items: vec![
                mk("pp_save", "Power Saver", "battery_saver", "power_saver", "1x1", "Power Plan", ""),
                mk("pp_bal", "Balanced", "battery_saver", "power_balanced", "1x1", "Power Plan", ""),
                mk("pp_perf", "High Perf", "battery_perf", "power_performance", "1x1", "Power Plan", ""),
                mk("p_lock", "Lock PC", "lock", "lock", "1x1", "Safety-gated", ""),
                mk("p_sleep", "Sleep", "moon", "sleep", "1x1", "Safety-gated", ""),
                mk("p_hib", "Hibernate", "moon", "hibernate", "1x1", "Safety-gated", ""),
                mk("p_out", "Sign Out", "log_out", "sign_out", "1x1", "Safety-gated", ""),
                mk("p_rst", "Restart", "refresh", "restart", "1x1", "Safety-gated", ""),
                mk("p_off", "Shut Down", "power", "shutdown", "1x1", "Safety-gated", ""),
            ],
        },
        CatalogGroup {
            group: "Live PC Stats".into(),
            items: vec![
                mk("st_bat", "Battery", "battery_saver", "stat_battery", "1x1", "Live %", ""),
                mk("st_cpu", "CPU Load", "activity", "stat_cpu", "1x1", "Live %", ""),
                mk("st_ram", "RAM Used", "layers", "stat_ram", "1x1", "Live GB", ""),
                mk("st_gpu", "GPU Temp", "zap", "stat_gpu", "1x1", "Live °C", ""),
            ],
        },
        CatalogGroup {
            group: "Streaming & Recording".into(),
            items: vec![
                mk_ind("str_nv_rec", "NVIDIA Record", "video", "hotkey", "1x1", "Alt+F9", "alt+f9", "recording"),
                mk("str_nv_rep", "Instant Replay", "refresh", "hotkey", "1x1", "Alt+F10", "alt+f10"),
                mk("str_nv_ovl", "NVIDIA Overlay", "gamepad", "hotkey", "1x1", "Alt+Z", "alt+z"),
                mk("str_nv_shot", "NVIDIA Shot", "camera", "hotkey", "1x1", "Alt+F1", "alt+f1"),
                mk_ind("str_nv_mic", "NVIDIA Mic", "mic", "hotkey", "1x1", "Alt+F7", "alt+f7", "toggle"),
                mk_ind("str_nv_hud", "NVIDIA Perf", "activity", "hotkey", "1x1", "Alt+R", "alt+r", "toggle"),
                mk_ind("str_amd_rec", "AMD Record", "video", "hotkey", "1x1", "Ctrl+Shift+E", "ctrl+shift+e", "recording"),
                mk("str_amd_rep", "AMD Replay", "refresh", "hotkey", "1x1", "Ctrl+Shift+S", "ctrl+shift+s"),
                mk_ind("str_amd_hud", "AMD Overlay", "activity", "hotkey", "1x1", "Ctrl+Shift+O", "ctrl+shift+o", "toggle"),
                mk_ind("str_xb_rec", "Game Bar Rec", "video", "hotkey", "1x1", "Win+Alt+R", "win+alt+r", "recording"),
                mk("str_xb_30s", "Clip Last 30s", "spark", "hotkey", "1x1", "Win+Alt+G", "win+alt+g"),
                mk("str_xb_shot", "Game Bar Shot", "camera", "hotkey", "1x1", "Win+Alt+PrtSc", "win+alt+printscreen"),
                mk_ind("str_xb_mic", "Game Bar Mic", "mic", "hotkey", "1x1", "Win+Alt+M", "win+alt+m", "toggle"),
                mk_ind("str_obs_rec", "OBS Record", "video", "hotkey", "1x1", "Ctrl+Alt+R", "ctrl+alt+r", "recording"),
                mk_ind("str_obs_stm", "OBS Stream", "cast", "hotkey", "1x1", "Ctrl+Alt+S", "ctrl+alt+s", "recording"),
                mk("str_obs_rep", "OBS Replay", "refresh", "hotkey", "1x1", "Ctrl+Alt+B", "ctrl+alt+b"),
                mk_ind("str_obs_std", "Studio Mode", "layout", "hotkey", "1x1", "Ctrl+Alt+M", "ctrl+alt+m", "toggle"),
                mk("str_obs_s1", "Scene 1", "layers", "hotkey", "1x1", "F13 (OBS)", "f13"),
                mk("str_obs_s2", "Scene 2", "layers", "hotkey", "1x1", "F14 (OBS)", "f14"),
                mk("str_obs_s3", "Scene 3", "layers", "hotkey", "1x1", "F15 (OBS)", "f15"),
                mk_ind("str_obs_brb", "BRB Scene", "moon", "hotkey", "1x1", "F16 (OBS)", "f16", "toggle"),
            ],
        },
        CatalogGroup {
            group: "Comms & Meetings".into(),
            items: vec![
                mk_ind("cm_dc_mute", "Discord Mute", "mic", "hotkey", "1x1", "Ctrl+Shift+M", "ctrl+shift+m", "toggle"),
                mk_ind("cm_dc_deaf", "Discord Deafen", "headphones", "hotkey", "1x1", "Ctrl+Shift+D", "ctrl+shift+d", "toggle"),
                mk_ind("cm_zm_mute", "Zoom Mute", "mic", "hotkey", "1x1", "Alt+A", "alt+a", "toggle"),
                mk_ind("cm_zm_cam", "Zoom Camera", "video", "hotkey", "1x1", "Alt+V", "alt+v", "toggle"),
                mk_ind("cm_mt_mute", "Meet Mute", "mic", "hotkey", "1x1", "Ctrl+D", "ctrl+d", "toggle"),
                mk_ind("cm_mt_cam", "Meet Camera", "video", "hotkey", "1x1", "Ctrl+E", "ctrl+e", "toggle"),
                mk_ind("cm_tm_mute", "Teams Mute", "mic", "hotkey", "1x1", "Ctrl+Shift+M", "ctrl+shift+m", "toggle"),
            ],
        },
        CatalogGroup {
            group: "Macros".into(),
            items: vec![
                CatalogItem {
                    id: "m_new".into(),
                    label: "New Macro".into(),
                    icon: "layers".into(),
                    action: "macro_chain".into(),
                    size: "1x1".into(),
                    meta: "Step Builder".into(),
                    target: String::new(),
                    steps: vec![
                        MacroStep { kind: "control".into(), label: "Mute Mic".into(), value: "mic_mute".into() },
                        MacroStep { kind: "delay".into(), label: "Delay 300ms".into(), value: "300".into() },
                    ],
                    link_type: String::new(),
                    toggle_mode: String::new(),
                    hold_to_confirm: false,
                },
                CatalogItem {
                    id: "m_focus".into(),
                    label: "Focus Mode".into(),
                    icon: "zap".into(),
                    action: "macro_chain".into(),
                    size: "2x1".into(),
                    meta: "3 steps".into(),
                    target: String::new(),
                    steps: vec![
                        MacroStep { kind: "control".into(), label: "Do Not Disturb".into(), value: "dnd_toggle".into() },
                        MacroStep { kind: "control".into(), label: "Night Light".into(), value: "night_light".into() },
                        MacroStep { kind: "control".into(), label: "Mute Audio".into(), value: "mute_audio".into() },
                    ],
                    link_type: String::new(),
                    toggle_mode: String::new(),
                    hold_to_confirm: false,
                },
            ],
        },
    ];

    let shortcut_presets = vec![
        mk("sc_copy", "Copy", "copy", "hotkey", "1x1", "Ctrl+C", "ctrl+c"),
        mk("sc_paste", "Paste", "clipboard", "hotkey", "1x1", "Ctrl+V", "ctrl+v"),
        mk("sc_cut", "Cut", "x_square", "hotkey", "1x1", "Ctrl+X", "ctrl+x"),
        mk("sc_undo", "Undo", "undo", "hotkey", "1x1", "Ctrl+Z", "ctrl+z"),
        mk("sc_redo", "Redo", "refresh", "hotkey", "1x1", "Ctrl+Y", "ctrl+y"),
        mk("sc_all", "Select All", "layers", "hotkey", "1x1", "Ctrl+A", "ctrl+a"),
        mk("sc_save", "Save", "save", "hotkey", "1x1", "Ctrl+S", "ctrl+s"),
        mk("sc_find", "Find", "search", "hotkey", "1x1", "Ctrl+F", "ctrl+f"),
        mk("sc_ctab", "Close Tab", "x_square", "hotkey", "1x1", "Ctrl+W", "ctrl+w"),
        mk("sc_rtab", "Reopen Tab", "refresh", "hotkey", "1x1", "Ctrl+Shift+T", "ctrl+shift+t"),
        mk("sc_atab", "Alt+Tab", "layers", "hotkey", "1x1", "Alt+Tab", "alt+tab"),
        mk("sc_ntab", "New Tab", "spark", "hotkey", "1x1", "Ctrl+T", "ctrl+t"),
        mk("sc_stab", "Next Tab", "skip_next", "hotkey", "1x1", "Ctrl+Tab", "ctrl+tab"),
        mk("sc_incog", "Incognito", "globe", "hotkey", "1x1", "Ctrl+Shift+N", "ctrl+shift+n"),
        mk("sc_pplain", "Paste Plain", "clipboard", "hotkey", "1x1", "Ctrl+Shift+V", "ctrl+shift+v"),
        mk("sc_ref", "Refresh", "refresh", "hotkey", "1x1", "F5", "f5"),
        mk("sc_full", "Fullscreen", "monitor", "hotkey", "1x1", "F11", "f11"),
        mk("sc_shot", "Full Shot", "camera", "hotkey", "1x1", "Win+PrtSc", "win+printscreen"),
        mk("sc_gbar", "Game Bar", "gamepad", "hotkey", "1x1", "Win+G", "win+g"),
        mk_ind("sc_rec", "Record Screen", "video", "hotkey", "1x1", "Win+Alt+R", "win+alt+r", "recording"),
        mk("sc_clip", "Record Clip", "video", "hotkey", "1x1", "Win+Alt+G", "win+alt+g"),
    ];

    let macro_step_options = vec![
        MacroStep { kind: "control".into(), label: "Play / Pause".into(), value: "media_play_pause".into() },
        MacroStep { kind: "control".into(), label: "Mute Audio".into(), value: "mute_audio".into() },
        MacroStep { kind: "control".into(), label: "Mute Mic".into(), value: "mic_mute".into() },
        MacroStep { kind: "control".into(), label: "Do Not Disturb".into(), value: "dnd_toggle".into() },
        MacroStep { kind: "control".into(), label: "Night Light".into(), value: "night_light".into() },
        MacroStep { kind: "control".into(), label: "Dark Mode Toggle".into(), value: "win_dark_mode".into() },
        MacroStep { kind: "control".into(), label: "Audio Output Cycle".into(), value: "audio_cycle".into() },
        MacroStep { kind: "control".into(), label: "Project (Win+P)".into(), value: "win_project".into() },
        MacroStep { kind: "control".into(), label: "Show Desktop".into(), value: "show_desktop".into() },
        MacroStep { kind: "control".into(), label: "Snipping Tool".into(), value: "screen_snip".into() },
        MacroStep { kind: "hotkey".into(), label: "Hotkey: Ctrl+S".into(), value: "ctrl+s".into() },
        MacroStep { kind: "hotkey".into(), label: "Hotkey: Win+Alt+G".into(), value: "win+alt+g".into() },
        MacroStep { kind: "delay".into(), label: "Delay 300ms".into(), value: "300".into() },
        MacroStep { kind: "delay".into(), label: "Delay 1000ms".into(), value: "1000".into() },
    ];

    let icon_names = vec![
        "spark", "sun", "moon", "contrast", "vol", "vol_up", "vol_down", "vol_mute",
        "mic", "headphones", "play", "skip_prev", "skip_next", "monitor", "cast",
        "captions", "accessibility", "keyboard", "windows", "desktop", "camera",
        "smile", "clipboard", "layout", "activity", "settings", "calculator",
        "folder", "file", "globe", "terminal", "wifi", "bluetooth", "bell_off",
        "battery_saver", "battery_perf", "lock", "power", "refresh", "log_out",
        "layers", "zap", "command", "copy", "save", "undo", "video", "gamepad",
        "code", "music", "message", "sliders", "search", "trash", "x_square", "app",
        "youtube", "github", "spotify", "discord", "x_social", "instagram", "reddit",
        "netflix", "whatsapp", "gmail", "chatgpt", "notion", "figma", "twitch",
        "linkedin", "chrome",
    ]
    .into_iter()
    .map(String::from)
    .collect();

    DeckCatalogResponse {
        controls,
        shortcut_presets,
        macro_step_options,
        icon_names,
    }
}

fn is_power_action(action: &str) -> bool {
    matches!(
        action,
        "sleep" | "hibernate" | "sign_out" | "shutdown" | "restart"
    )
}

fn is_destructive_power_action(action: &str) -> bool {
    matches!(
        action,
        "sleep" | "hibernate" | "sign_out" | "shutdown" | "restart"
    )
}

/// Validates a button (and recursively every step of a `macro_chain`) against PC safety policy.
/// Enforces `deck_power_actions_enabled`, `deck_confirm_power`, and `deck_allow_remote_commands`.
pub(crate) fn check_button_policy(
    btn: &DeckButton,
    origin: TriggerOrigin,
    pc_confirmed: bool,
    cur: &PcSettings,
) -> Result<(), String> {
    let check_action = |action: &str| -> Result<(), String> {
        if is_power_action(action) && !cur.deck_power_actions_enabled {
            return Err(format!(
                "Blocked '{}' — power actions are disabled in Deck Safety",
                btn.name
            ));
        }
        if is_destructive_power_action(action)
            && cur.deck_confirm_power
            && (origin == TriggerOrigin::PhoneRemote || !pc_confirmed)
        {
            return Err(format!(
                "{CONFIRM_PREFIX}Approve '{}' ({action}) on PC before running",
                btn.name
            ));
        }
        if action == "custom_command"
            && origin == TriggerOrigin::PhoneRemote
            && !cur.deck_allow_remote_commands
            && !pc_confirmed
        {
            return Err(format!(
                "{CONFIRM_PREFIX}Approve custom command '{}' on PC before running",
                btn.name
            ));
        }
        Ok(())
    };

    check_action(btn.action.as_str())?;

    if btn.action == "macro_chain" {
        if !btn.steps.is_empty() {
            for step in &btn.steps {
                match step.kind.as_str() {
                    "custom_command" => check_action("custom_command")?,
                    "delay" | "hotkey" | "open_app" | "open_website" => {}
                    _ => check_action(step.value.trim().to_ascii_lowercase().as_str())?,
                }
            }
        } else {
            for raw_step in btn.target.split(';') {
                let step = raw_step.trim();
                if step.is_empty() {
                    continue;
                }
                if step.starts_with("cmd:") {
                    check_action("custom_command")?;
                } else if !step.contains(':') {
                    check_action(&step.to_ascii_lowercase())?;
                }
            }
        }
    }
    Ok(())
}

fn launch_touch_keyboard() -> Result<(), String> {
    let tabtip = r"C:\Program Files\Common Files\microsoft shared\ink\TabTip.exe";
    if std::path::Path::new(tabtip).exists() {
        open_windows_app(tabtip)
    } else {
        open_windows_app("tabtip.exe")
    }
}

fn execute_single_action(
    action: &str,
    target: &str,
    audio_cmd_tx: &std_mpsc::SyncSender<AudioCommand>,
) -> Result<(), String> {
    match action {
        "open_app" => open_windows_app(target)?,
        "open_website" => open_windows_url(target)?,
        "open_folder" => open_windows_folder(target)?,
        "open_file" => open_windows_file(target)?,
        "custom_command" => run_custom_command(target)?,
        "custom_webhook" => run_custom_webhook(target)?,
        "volume_set" => {
            let pct = target.trim().parse::<u8>().unwrap_or(50).min(100);
            let _ = audio_cmd_tx.try_send(AudioCommand::SetMaster(pct));
        }
        "volume_up" => {
            let _ = audio_cmd_tx.try_send(AudioCommand::StepMaster(10));
        }
        "volume_down" => {
            let _ = audio_cmd_tx.try_send(AudioCommand::StepMaster(-10));
        }
        "mute_audio" => {
            let _ = audio_cmd_tx.try_send(AudioCommand::ToggleMute);
        }
        "mic_mute" => {
            let _ = audio_cmd_tx.try_send(AudioCommand::ToggleMicMute);
        }
        "night_light" | "night_light_toggle" => {
            if !deck_controls::handle_deck_system_command("night_light_toggle") {
                return Err("Night Light toggle failed".into());
            }
        }
        "dnd_toggle" | "dnd" => {
            if !deck_controls::handle_deck_system_command("dnd_toggle") {
                return Err("Do Not Disturb toggle failed".into());
            }
        }
        "screen_snip" | "snip" => {
            if !deck_controls::handle_deck_system_command("screen_snip") {
                return Err("Screen Snip failed".into());
            }
        }
        "audio_cycle" => {
            if !deck_controls::handle_deck_system_command("audio_output_cycle") {
                return Err("No other audio output found".into());
            }
        }
        "hotkey" => {
            deck_controls::send_hotkey_combo(target)?;
        }
        "win_project" => deck_controls::send_hotkey_combo("win+p")?,
        "win_cast" => deck_controls::send_hotkey_combo("win+k")?,
        "win_captions" => deck_controls::send_hotkey_combo("win+ctrl+l")?,
        "win_accessibility" => deck_controls::send_hotkey_combo("win+u")?,
        "win_dark_mode" => toggle_windows_dark_mode(),
        "win_osk" => open_windows_app("osk.exe")?,
        "win_touch_kbd" => launch_touch_keyboard()?,
        "win_x_menu" => deck_controls::send_hotkey_combo("win+x")?,
        "task_manager" => open_windows_app("taskmgr.exe")?,
        "show_desktop" => deck_controls::send_hotkey_combo("win+d")?,
        "file_explorer" => deck_controls::send_hotkey_combo("win+e")?,
        "win_settings" => deck_controls::send_hotkey_combo("win+i")?,
        "desktop_next" => deck_controls::send_hotkey_combo("ctrl+win+right")?,
        "desktop_prev" => deck_controls::send_hotkey_combo("ctrl+win+left")?,
        "media_play_pause" => deck_controls::send_hotkey_combo("play_pause")?,
        "media_next" => deck_controls::send_hotkey_combo("next")?,
        "media_prev" => deck_controls::send_hotkey_combo("prev")?,
        "brightness_up" => {
            deck_controls::step_monitor_brightness(10);
        }
        "brightness_down" => {
            deck_controls::step_monitor_brightness(-10);
        }
        "display_off" => turn_off_display(),
        "power_saver" => deck_controls::set_power_mode("saver"),
        "power_balanced" => deck_controls::set_power_mode("balanced"),
        "power_performance" => deck_controls::set_power_mode("performance"),
        "task_view" => deck_controls::send_hotkey_combo("win+tab")?,
        "snap_left" => deck_controls::send_hotkey_combo("win+left")?,
        "snap_right" => deck_controls::send_hotkey_combo("win+right")?,
        "win_maximize" => deck_controls::send_hotkey_combo("win+up")?,
        "win_minimize" => deck_controls::send_hotkey_combo("win+down")?,
        "win_close" => deck_controls::send_hotkey_combo("alt+f4")?,
        "win_search" => deck_controls::send_hotkey_combo("win+s")?,
        "quick_settings" => deck_controls::send_hotkey_combo("win+a")?,
        "emoji_picker" => deck_controls::send_hotkey_combo("win+.")?,
        "win_clipboard" => deck_controls::send_hotkey_combo("win+v")?,
        "wifi_settings" => open_windows_url("ms-settings:network-wifi")?,
        "bluetooth_settings" => open_windows_url("ms-settings:bluetooth")?,
        "battery_settings" => open_windows_url("ms-settings:powersleep")?,
        "sound_settings" => open_windows_url("ms-settings:sound")?,
        "empty_trash" => empty_windows_recycle_bin(),
        "calculator" => open_windows_app("calc.exe")?,
        "terminal" => open_windows_app("wt.exe")?,
        "widget_brightness" | "widget_volume" | "display_mode" | "open_windows" | "open_clipboard"
        | "stat_battery" | "stat_cpu" | "stat_ram" | "stat_gpu" => {}
        "lock" | "lock_pc" => lock_windows_workstation(),
        "sleep" => sleep_windows_pc(),
        "hibernate" => hibernate_windows_pc(),
        "sign_out" => sign_out_windows_pc(),
        "shutdown" => shutdown_windows_pc(),
        "restart" => restart_windows_pc(),
        other => return Err(format!("Unsupported deck action: {other}")),
    }
    Ok(())
}

pub fn find_button(cur: &PcSettings, button_id: &str) -> Option<DeckButton> {
    for prof in &cur.deck_profiles {
        for page in &prof.pages {
            for btn in &page.buttons {
                if btn.id == button_id {
                    return Some(btn.clone());
                }
            }
        }
    }
    None
}

pub async fn execute_button(
    button_id: &str,
    origin: TriggerOrigin,
    pc_confirmed: bool,
    new_window: bool,
    cur: &PcSettings,
    audio_cmd_tx: std_mpsc::SyncSender<AudioCommand>,
) -> Result<String, String> {
    let btn = find_button(cur, button_id).ok_or_else(|| "Deck button not found".to_string())?;
    check_button_policy(&btn, origin, pc_confirmed, cur)?;

    let btn_name = btn.name.clone();
    let btn_action = btn.action.clone();

    if btn.action == "macro_chain" {
        if !btn.steps.is_empty() {
            for step in btn.steps {
                if step.kind == "delay" {
                    let ms = step.value.trim().parse::<u64>().unwrap_or(200).min(10_000);
                    tokio::time::sleep(std::time::Duration::from_millis(ms)).await;
                } else {
                    let audio_c = audio_cmd_tx.clone();
                    tokio::task::spawn_blocking(move || match step.kind.as_str() {
                        "hotkey" => deck_controls::send_hotkey_combo(&step.value),
                        "open_app" => open_windows_app(&step.value),
                        "open_website" => open_windows_url(&step.value),
                        "custom_command" => run_custom_command(&step.value),
                        _ => execute_single_action(&step.value, "", &audio_c),
                    })
                    .await
                    .map_err(|e| format!("Macro step task failed: {e}"))??;
                }
                tokio::time::sleep(std::time::Duration::from_millis(45)).await;
            }
        } else {
            let steps: Vec<String> = btn
                .target
                .split(';')
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty())
                .collect();
            for step in steps {
                let audio_c = audio_cmd_tx.clone();
                tokio::task::spawn_blocking(move || {
                    let lower = step.to_lowercase();
                    if let Some(rest) = step.strip_prefix("volume:").or_else(|| step.strip_prefix("vol:")) {
                        let pct = rest.trim().parse::<u8>().unwrap_or(50).min(100);
                        let _ = audio_c.try_send(AudioCommand::SetMaster(pct));
                        Ok(())
                    } else if let Some(rest) = step.strip_prefix("brightness:").or_else(|| step.strip_prefix("bright:")) {
                        let pct = rest.trim().parse::<u8>().unwrap_or(65).min(100);
                        deck_controls::set_monitor_brightness("both", pct, "sync");
                        Ok(())
                    } else if let Some(rest) = step.strip_prefix("hotkey:") {
                        deck_controls::send_hotkey_combo(rest.trim())
                    } else if let Some(rest) = step.strip_prefix("open_app:") {
                        open_windows_app(rest.trim())
                    } else if let Some(rest) = step.strip_prefix("open_website:") {
                        open_windows_url(rest.trim())
                    } else if let Some(rest) = step.strip_prefix("cmd:") {
                        run_custom_command(rest.trim())
                    } else {
                        execute_single_action(&lower, "", &audio_c)
                    }
                })
                .await
                .map_err(|e| format!("Macro step task failed: {e}"))??;
                tokio::time::sleep(std::time::Duration::from_millis(60)).await;
            }
        }
    } else {
        let audio_c = audio_cmd_tx.clone();
        tokio::task::spawn_blocking(move || -> Result<(), String> {
            match btn.action.as_str() {
                "open_app" => {
                    if new_window {
                        open_windows_app_new_window(&btn.target)?;
                    } else if !crate::system_telemetry::smart_toggle_app_window(&btn.target, &btn.name) {
                        open_windows_app(&btn.target)?;
                    }
                }
                "terminal" => {
                    if new_window {
                        open_windows_app_new_window("wt.exe")?;
                    } else if !crate::system_telemetry::smart_toggle_app_window("WindowsTerminal.exe", "Terminal") {
                        open_windows_app("wt.exe")?;
                    }
                }
                "calculator" => {
                    if new_window
                        || !crate::system_telemetry::smart_toggle_app_window(
                            "CalculatorApp.exe",
                            "Calculator",
                        )
                    {
                        open_windows_app("calc.exe")?;
                    }
                }
                "file_explorer" if new_window => {
                    open_windows_app_new_window("explorer.exe")?;
                }
                "hotkey" => {
                    let id_lc = btn.id.to_lowercase();
                    let nm_lc = btn.name.to_lowercase();
                    let is_obs_btn = id_lc.starts_with("str_obs_")
                        || nm_lc.contains("obs record")
                        || nm_lc.contains("obs stream")
                        || nm_lc.contains("obs replay");
                    if is_obs_btn {
                        if !crate::obs_sync::is_connected() {
                            return Err("OBS not running".into());
                        }
                        let obs_handled = if id_lc == "str_obs_rec" || nm_lc.contains("obs record") {
                            crate::obs_sync::send_command(crate::obs_sync::ObsCommand::ToggleRecord)
                        } else if id_lc == "str_obs_stm" || nm_lc.contains("obs stream") {
                            crate::obs_sync::send_command(crate::obs_sync::ObsCommand::ToggleStream)
                        } else if id_lc == "str_obs_rep" || nm_lc.contains("obs replay") {
                            crate::obs_sync::send_command(crate::obs_sync::ObsCommand::SaveReplayBuffer)
                        } else if id_lc == "str_obs_s1" {
                            crate::obs_sync::send_command(crate::obs_sync::ObsCommand::SetSceneByIndex(0))
                        } else if id_lc == "str_obs_s2" {
                            crate::obs_sync::send_command(crate::obs_sync::ObsCommand::SetSceneByIndex(1))
                        } else if id_lc == "str_obs_s3" {
                            crate::obs_sync::send_command(crate::obs_sync::ObsCommand::SetSceneByIndex(2))
                        } else {
                            false
                        };
                        if !obs_handled {
                            execute_single_action(&btn.action, &btn.target, &audio_c)?;
                        }
                    } else {
                        execute_single_action(&btn.action, &btn.target, &audio_c)?;
                    }
                }
                _ => execute_single_action(&btn.action, &btn.target, &audio_c)?,
            }
            Ok(())
        })
        .await
        .map_err(|e| format!("Deck action task failed: {e}"))??;
    }

    Ok(format!("Deck: triggered '{btn_name}' ({btn_action})"))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn mk_macro(steps: Vec<MacroStep>, legacy_target: &str) -> DeckButton {
        DeckButton {
            id: "m1".into(),
            name: "Macro".into(),
            icon: "layers".into(),
            color: "neutral".into(),
            size: "1x1".into(),
            action: "macro_chain".into(),
            target: legacy_target.into(),
            col: 0,
            row: 0,
            icon_data_url: String::new(),
            steps,
            link_type: String::new(),
            toggle_mode: String::new(),
            hold_to_confirm: false,
        }
    }

    #[test]
    fn macro_chain_enforces_power_gate_and_confirmation() {
        let mut s = PcSettings {
            deck_power_actions_enabled: false,
            deck_confirm_power: true,
            deck_allow_remote_commands: false,
            ..Default::default()
        };

        let m_shutdown = mk_macro(
            vec![MacroStep {
                kind: "control".into(),
                label: "Shut Down".into(),
                value: "shutdown".into(),
            }],
            "",
        );
        assert!(check_button_policy(&m_shutdown, TriggerOrigin::PhoneRemote, true, &s).is_err());

        // Legacy `;` shutdown also blocked
        let m_legacy = mk_macro(vec![], "mute_audio; shutdown");
        assert!(check_button_policy(&m_legacy, TriggerOrigin::PhoneRemote, true, &s).is_err());

        // Enabling power actions still requires PC confirmation from PhoneRemote (ignoring pc_confirmed!)
        s.deck_power_actions_enabled = true;
        let err = check_button_policy(&m_shutdown, TriggerOrigin::PhoneRemote, true, &s).unwrap_err();
        assert!(err.starts_with(CONFIRM_PREFIX), "got: {err}");

        // PcLocal with explicit confirmation succeeds
        assert!(check_button_policy(&m_shutdown, TriggerOrigin::PcLocal, true, &s).is_ok());

        // custom_command inside macro requires PC confirmation on PhoneRemote when toggle is off
        let m_cmd = mk_macro(
            vec![MacroStep {
                kind: "custom_command".into(),
                label: "Echo".into(),
                value: "echo hi".into(),
            }],
            "",
        );
        let cmd_err = check_button_policy(&m_cmd, TriggerOrigin::PhoneRemote, false, &s).unwrap_err();
        assert!(cmd_err.starts_with(CONFIRM_PREFIX), "got: {cmd_err}");

        let m_legacy_cmd = mk_macro(vec![], "cmd:echo hi");
        let lcmd_err = check_button_policy(&m_legacy_cmd, TriggerOrigin::PhoneRemote, false, &s).unwrap_err();
        assert!(lcmd_err.starts_with(CONFIRM_PREFIX), "got: {lcmd_err}");
    }
}
