use std::sync::mpsc as std_mpsc;
use std::time::Duration;
use windows::Win32::UI::Input::KeyboardAndMouse::{
    RegisterHotKey, UnregisterHotKey, HOT_KEY_MODIFIERS, MOD_ALT, MOD_CONTROL, MOD_NOREPEAT,
    MOD_SHIFT, MOD_WIN,
};
use windows::Win32::UI::WindowsAndMessaging::{PeekMessageW, MSG, PM_REMOVE, WM_HOTKEY};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HotkeyConfig {
    pub open: String,
    pub pair: String,
    pub pause: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum HotkeyAction {
    OpenWindow,
    PairDevice,
    TogglePause,
}

const ID_OPEN: i32 = 1;
const ID_PAIR: i32 = 2;
const ID_PAUSE: i32 = 3;

fn parse_vk(key: &str) -> Option<u32> {
    let k = key.trim().to_uppercase();
    if k.len() == 1 {
        let ch = k.chars().next()?;
        if ch.is_ascii_uppercase() || ch.is_ascii_digit() {
            return Some(ch as u32);
        }
    }
    match k.as_str() {
        "F1" => Some(0x70),
        "F2" => Some(0x71),
        "F3" => Some(0x72),
        "F4" => Some(0x73),
        "F5" => Some(0x74),
        "F6" => Some(0x75),
        "F7" => Some(0x76),
        "F8" => Some(0x77),
        "F9" => Some(0x78),
        "F10" => Some(0x79),
        "F11" => Some(0x7A),
        "F12" => Some(0x7B),
        "SPACE" => Some(0x20),
        "ENTER" | "RETURN" => Some(0x0D),
        "TAB" => Some(0x09),
        "ESC" | "ESCAPE" => Some(0x1B),
        "BACKSPACE" => Some(0x08),
        "DELETE" | "DEL" => Some(0x2E),
        "UP" | "ARROWUP" => Some(0x26),
        "DOWN" | "ARROWDOWN" => Some(0x28),
        "LEFT" | "ARROWLEFT" => Some(0x25),
        "RIGHT" | "ARROWRIGHT" => Some(0x27),
        _ => None,
    }
}

fn parse_shortcut(spec: &str) -> Option<(u32, u32)> {
    let clean = spec.trim();
    if clean.is_empty() {
        return None;
    }
    let mut mods: u32 = MOD_NOREPEAT.0;
    let mut vk: Option<u32> = None;

    for part in clean.split('+') {
        let token = part.trim().to_uppercase();
        match token.as_str() {
            "CTRL" | "CONTROL" => mods |= MOD_CONTROL.0,
            "ALT" => mods |= MOD_ALT.0,
            "SHIFT" => mods |= MOD_SHIFT.0,
            "WIN" | "SUPER" | "META" => mods |= MOD_WIN.0,
            other => {
                vk = parse_vk(other);
            }
        }
    }

    // Require at least one modifier so we never hijack normal typing keys
    let has_mod = (mods & (MOD_CONTROL.0 | MOD_ALT.0 | MOD_SHIFT.0 | MOD_WIN.0)) != 0;
    if has_mod {
        vk.map(|code| (mods, code))
    } else {
        None
    }
}

unsafe fn apply_registrations(cfg: &HotkeyConfig) {
    let _ = UnregisterHotKey(None, ID_OPEN);
    let _ = UnregisterHotKey(None, ID_PAIR);
    let _ = UnregisterHotKey(None, ID_PAUSE);

    let entries = [
        (ID_OPEN, cfg.open.as_str()),
        (ID_PAIR, cfg.pair.as_str()),
        (ID_PAUSE, cfg.pause.as_str()),
    ];

    for (id, spec) in entries {
        if let Some((mods, vk)) = parse_shortcut(spec) {
            let _ = RegisterHotKey(None, id, HOT_KEY_MODIFIERS(mods), vk);
        }
    }
}

pub fn spawn_hotkey_thread<F>(
    initial: HotkeyConfig,
    on_trigger: F,
) -> std_mpsc::Sender<HotkeyConfig>
where
    F: Fn(HotkeyAction) + Send + 'static,
{
    let (tx, rx) = std_mpsc::channel::<HotkeyConfig>();

    std::thread::spawn(move || unsafe {
        apply_registrations(&initial);
        let mut msg = MSG::default();

        loop {
            while let Ok(next_cfg) = rx.try_recv() {
                apply_registrations(&next_cfg);
            }

            while PeekMessageW(&mut msg, None, 0, 0, PM_REMOVE).as_bool() {
                if msg.message == WM_HOTKEY {
                    match msg.wParam.0 as i32 {
                        ID_OPEN => on_trigger(HotkeyAction::OpenWindow),
                        ID_PAIR => on_trigger(HotkeyAction::PairDevice),
                        ID_PAUSE => on_trigger(HotkeyAction::TogglePause),
                        _ => {}
                    }
                }
            }

            std::thread::sleep(Duration::from_millis(50));
        }
    });

    tx
}
