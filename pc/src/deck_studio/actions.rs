use crate::audio::AudioCommand;
use crate::deck_controls;
use crate::deck_studio::model::{CatalogGroup, CatalogItem, DeckCatalogResponse};
use crate::pc_settings::{
    lock_windows_workstation, open_windows_app, open_windows_file, open_windows_folder,
    open_windows_url, restart_windows_pc, run_custom_command, run_custom_webhook,
    shutdown_windows_pc, sleep_windows_pc, MacroStep, PcSettings,
};
use std::sync::mpsc as std_mpsc;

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
        mk("sc_gbar", "Game Bar", "gamepad", "hotkey", "1x1", "Win+G", "win+g"),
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

/// Toggles Windows 10/11 Dark Mode (`AppsUseLightTheme` & `SystemUsesLightTheme`).
fn toggle_windows_dark_mode() -> Result<(), String> {
    let ps = r#"
$k = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize'
$cur = (Get-ItemProperty -Path $k -Name AppsUseLightTheme -ErrorAction SilentlyContinue).AppsUseLightTheme
$next = if ($cur -eq 0) { 1 } else { 0 }
Set-ItemProperty -Path $k -Name AppsUseLightTheme -Value $next -Type DWord -Force
Set-ItemProperty -Path $k -Name SystemUsesLightTheme -Value $next -Type DWord -Force
"#;
    run_custom_command(&format!(
        "powershell -NoProfile -NonInteractive -WindowStyle Hidden -Command \"{ps}\""
    ))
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
    audio_cmd_tx: &std_mpsc::Sender<AudioCommand>,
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
            let _ = audio_cmd_tx.send(AudioCommand::SetMaster(pct));
        }
        "volume_up" => {
            let _ = audio_cmd_tx.send(AudioCommand::StepMaster(10));
        }
        "volume_down" => {
            let _ = audio_cmd_tx.send(AudioCommand::StepMaster(-10));
        }
        "mute_audio" => {
            let _ = audio_cmd_tx.send(AudioCommand::ToggleMute);
        }
        "mic_mute" => {
            let _ = audio_cmd_tx.send(AudioCommand::ToggleMicMute);
        }
        "night_light" | "night_light_toggle" => {
            deck_controls::handle_deck_system_command("night_light_toggle");
        }
        "dnd_toggle" | "dnd" => {
            deck_controls::handle_deck_system_command("dnd_toggle");
        }
        "screen_snip" | "snip" => {
            deck_controls::handle_deck_system_command("screen_snip");
        }
        "audio_cycle" => {
            deck_controls::handle_deck_system_command("audio_output_cycle");
        }
        "hotkey" => {
            deck_controls::send_hotkey_combo(target)?;
        }
        // New Windows controls from mac_dock reference
        "win_project" => deck_controls::send_hotkey_combo("win+p")?,
        "win_cast" => deck_controls::send_hotkey_combo("win+k")?,
        "win_captions" => deck_controls::send_hotkey_combo("win+ctrl+l")?,
        "win_accessibility" => deck_controls::send_hotkey_combo("win+u")?,
        "win_dark_mode" => toggle_windows_dark_mode()?,
        "win_osk" => open_windows_app("osk.exe")?,
        "win_touch_kbd" => launch_touch_keyboard()?,
        "win_x_menu" => deck_controls::send_hotkey_combo("win+x")?,
        // Existing system & window controls
        "task_manager" => deck_controls::send_hotkey_combo("ctrl+shift+esc")?,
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
        "display_off" => {
            run_custom_command(r##"powershell -NoProfile -WindowStyle Hidden -Command "(Add-Type '[DllImport(\"user32.dll\")]public static extern int SendMessage(int hWnd,int hMsg,int wParam,int lParam);' -Name a -Pas)::SendMessage(-1,0x0112,0xF170,2)""##)?;
        }
        "power_saver" => {
            run_custom_command("powercfg /setactive a1841308-3541-4fab-bc81-f71556f20b4a")?;
        }
        "power_balanced" => {
            run_custom_command("powercfg /setactive 381b4222-f694-41f0-9685-ff5bb260df2e")?;
        }
        "power_performance" => {
            run_custom_command("powercfg /setactive 8c5e7fda-e8bf-4a96-9a85-a6e23a8c635c")?;
        }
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
        "empty_trash" => {
            run_custom_command(r#"powershell -NoProfile -WindowStyle Hidden -Command "Clear-RecycleBin -Force -ErrorAction SilentlyContinue""#)?;
        }
        "calculator" => open_windows_app("calc.exe")?,
        "terminal" => open_windows_app("wt.exe")?,
        "widget_brightness" | "widget_volume" | "display_mode" | "open_windows" | "open_clipboard" => {
            // Interactive sliders & popups handled directly on Android / PC UI
        }
        "lock" => lock_windows_workstation(),
        "sleep" => sleep_windows_pc(),
        "hibernate" => run_custom_command("shutdown /h")?,
        "sign_out" => run_custom_command("shutdown /l")?,
        "shutdown" => shutdown_windows_pc(),
        "restart" => restart_windows_pc(),
        other => return Err(format!("Unsupported deck action: {other}")),
    }
    Ok(())
}

pub fn execute_button(
    button_id: &str,
    confirmed: bool,
    cur: &PcSettings,
    audio_cmd_tx: &std_mpsc::Sender<AudioCommand>,
) -> Result<String, String> {
    let mut found = None;
    'outer: for prof in &cur.deck_profiles {
        for page in &prof.pages {
            for btn in &page.buttons {
                if btn.id == button_id {
                    found = Some(btn.clone());
                    break 'outer;
                }
            }
        }
    }
    let btn = found.ok_or_else(|| "Deck button not found".to_string())?;
    let is_power = matches!(
        btn.action.as_str(),
        "lock" | "sleep" | "hibernate" | "sign_out" | "shutdown" | "restart"
    );
    if is_power && !cur.deck_power_actions_enabled {
        return Err(format!(
            "Blocked '{}' — power actions are disabled in Deck Safety",
            btn.name
        ));
    }
    if matches!(
        btn.action.as_str(),
        "shutdown" | "restart" | "hibernate" | "sign_out" | "sleep"
    ) && cur.deck_confirm_power
        && !confirmed
    {
        return Err("Confirmation required before power/session action".into());
    }

    if btn.action == "macro_chain" {
        if !btn.steps.is_empty() {
            for step in &btn.steps {
                match step.kind.as_str() {
                    "delay" => {
                        let ms = step.value.trim().parse::<u64>().unwrap_or(200).min(10_000);
                        std::thread::sleep(std::time::Duration::from_millis(ms));
                    }
                    "hotkey" => {
                        deck_controls::send_hotkey_combo(&step.value)?;
                    }
                    "open_app" => open_windows_app(&step.value)?,
                    "open_website" => open_windows_url(&step.value)?,
                    "custom_command" => run_custom_command(&step.value)?,
                    _ => execute_single_action(&step.value, "", audio_cmd_tx)?,
                }
                std::thread::sleep(std::time::Duration::from_millis(45));
            }
        } else {
            // Backward compatibility for legacy ';' separated macro_chain targets
            for raw_step in btn.target.split(';') {
                let step = raw_step.trim();
                if step.is_empty() {
                    continue;
                }
                let lower = step.to_lowercase();
                if let Some(rest) = step.strip_prefix("volume:").or_else(|| step.strip_prefix("vol:")) {
                    let pct = rest.trim().parse::<u8>().unwrap_or(50).min(100);
                    let _ = audio_cmd_tx.send(AudioCommand::SetMaster(pct));
                } else if let Some(rest) = step.strip_prefix("brightness:").or_else(|| step.strip_prefix("bright:")) {
                    let pct = rest.trim().parse::<u8>().unwrap_or(65).min(100);
                    deck_controls::set_monitor_brightness("both", pct, "sync");
                } else if let Some(rest) = step.strip_prefix("hotkey:") {
                    deck_controls::send_hotkey_combo(rest.trim())?;
                } else if let Some(rest) = step.strip_prefix("open_app:") {
                    open_windows_app(rest.trim())?;
                } else if let Some(rest) = step.strip_prefix("open_website:") {
                    open_windows_url(rest.trim())?;
                } else if let Some(rest) = step.strip_prefix("cmd:") {
                    run_custom_command(rest.trim())?;
                } else {
                    execute_single_action(&lower, "", audio_cmd_tx)?;
                }
                std::thread::sleep(std::time::Duration::from_millis(60));
            }
        }
    } else {
        execute_single_action(&btn.action, &btn.target, audio_cmd_tx)?;
    }

    Ok(format!("Deck: triggered '{}' ({})", btn.name, btn.action))
}
