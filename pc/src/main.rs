#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod audio;
mod auto_context;
mod deck_controls;
mod deck_studio;
mod hotkeys;
mod metrics;
mod system_telemetry;
mod obs_sync;
mod weather;
mod local_lyrics;
mod media;
mod pc_settings;
mod protocol;
mod security;
mod server;

use audio::{spawn_audio_thread, AudioCommand};
use local_lyrics::LocalLyricsIndex;
use media::{run_media_loop, DetectedSession, MediaCommand, MediaFilterConfig, MediaSnapshot};
use hotkeys::{spawn_hotkey_thread, HotkeyAction, HotkeyConfig, HotkeyController};
use metrics::{ProcessMetricsSampler, ResourceUsage};
use weather::{fetch_weather, WeatherData};
use pc_settings::{
    add_windows_firewall_rule, check_windows_firewall, default_deck_profiles, lock_windows_workstation,
    open_data_folder as open_solenne_folder, run_adb_reverse, set_windows_autostart, PcSettings,
};
use protocol::{AppAudioSession, ClipboardEntry, NotificationItem, ServerMessage};
use qrcode::render::svg;
use qrcode::QrCode;
use security::{PairedDeviceInfo, SecurityState};
use server::{run_ws_server, start_mdns, ConnectedDevice, PhoneDeckCommand, WS_PORT};
use serde::Serialize;
use std::net::UdpSocket;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{mpsc as std_mpsc, Arc, RwLock as StdRwLock};
use std::time::{SystemTime, UNIX_EPOCH};
use tauri::menu::{CheckMenuItem, Menu, MenuItem, PredefinedMenuItem, Submenu};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, State, WebviewUrl, WebviewWindow, WebviewWindowBuilder};
use tokio::sync::{broadcast, mpsc, Mutex, Notify, RwLock};
use window_vibrancy::{apply_acrylic, apply_mica, clear_acrylic, clear_mica};

#[derive(Debug, Clone, Serialize)]
struct GuiTrack {
    title: String,
    artist: String,
    album: String,
    source: String,
    duration_ms: u64,
    art_data_url: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
struct GuiPlayback {
    state: String,
    position_ms: u64,
    rate: f64,
    updated_at_ms: i64,
    shuffle: bool,
    repeat: String,
}

#[derive(Debug, Clone, Serialize)]
struct LogEntry {
    ts_ms: i64,
    level: String,
    message: String,
}

#[derive(Debug, Clone, Serialize)]
struct GuiState {
    pc_name: String,
    pc_ip: String,
    ws_port: u16,
    track: Option<GuiTrack>,
    playback: GuiPlayback,
    volume: u8,
    muted: bool,
    mic_muted: bool,
    audio_sessions: Vec<AppAudioSession>,
    connected_devices: Vec<ConnectedDevice>,
    paired_devices: Vec<PairedDeviceInfo>,
    pairing_code: Option<String>,
    pairing_qr_svg: Option<String>,
    pairing_ttl_secs: u64,
    sharing_paused: bool,
    settings: PcSettings,
    local_index_count: usize,
    lyrics_source: String,
    detected_sessions: Vec<DetectedSession>,
    sleep_timer_remaining_secs: u64,
    usb_status: String,
    firewall_status: String,
    server_error: Option<String>,
    hotkey_warnings: Vec<String>,
    is_store_msix: bool,
    resource_usage: ResourceUsage,
    weather: WeatherData,
    logs: Vec<LogEntry>,
}

#[derive(Clone)]
struct RuntimeStatus {
    server_error: Arc<StdRwLock<Option<String>>>,
    hotkey_warnings: Arc<StdRwLock<Vec<String>>>,
    is_store_msix: bool,
}

const STORE_PDP_URI: &str = "ms-windows-store://pdp/?productid=9NN7L4MWN5ZV";
const RELEASE_DOWNLOAD_PREFIX: &str =
    "https://github.com/omkarnub/Solenne/releases/download/";
const BRIDGE_MAX_HEADER_BYTES: usize = 64 * 1024;
const BRIDGE_MAX_BODY_BYTES: usize = 24 * 1024 * 1024;

fn generate_bridge_token() -> String {
    use rand::RngCore;
    let mut bytes = [0u8; 32];
    rand::rngs::OsRng.fill_bytes(&mut bytes);
    hex::encode(bytes)
}

pub(crate) fn is_packaged_msix() -> bool {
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

struct TrayHandles {
    status_item: MenuItem<tauri::Wry>,
    pause_item: MenuItem<tauri::Wry>,
    prof_music: CheckMenuItem<tauri::Wry>,
    prof_study: CheckMenuItem<tauri::Wry>,
    prof_gaming: CheckMenuItem<tauri::Wry>,
}

pub(crate) struct AppState {
    security: Arc<Mutex<SecurityState>>,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    connected: Arc<RwLock<Vec<ConnectedDevice>>>,
    sharing_paused: Arc<AtomicBool>,
    mic_muted: Arc<AtomicBool>,
    sleep_timer_end_epoch: Arc<AtomicU64>,
    sleep_timer_notify: Arc<Notify>,
    settings: Arc<StdRwLock<PcSettings>>,
    media_filter: Arc<StdRwLock<MediaFilterConfig>>,
    usb_status: Arc<StdRwLock<String>>,
    firewall_status: Arc<StdRwLock<String>>,
    runtime_status: RuntimeStatus,
    bridge_token: String,
    local_lyrics: Arc<StdRwLock<LocalLyricsIndex>>,
    resource_usage: Arc<StdRwLock<ResourceUsage>>,
    weather: Arc<StdRwLock<WeatherData>>,
    logs: Arc<StdRwLock<Vec<LogEntry>>>,
    tray_handles: Arc<TrayHandles>,
    broadcast_tx: broadcast::Sender<ServerMessage>,
    media_cmd_tx: mpsc::UnboundedSender<MediaCommand>,
    audio_cmd_tx: std_mpsc::Sender<AudioCommand>,
    hotkey_ctrl: HotkeyController,
    _mdns: Option<mdns_sd::ServiceDaemon>,
}

fn now_unix_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn now_unix_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

pub(crate) fn build_deck_sync_msg(s: &PcSettings) -> ServerMessage {
    ServerMessage::DeckSync {
        active_profile: s.active_profile.clone(),
        profiles: deck_studio::profiles_for_phone_sync(&s.deck_profiles),
        power_actions_enabled: s.deck_power_actions_enabled,
        confirm_power: s.deck_confirm_power,
    }
}

fn build_clock_weather_msg(s: &PcSettings, w: &WeatherData) -> ServerMessage {
    let hourly = w
        .hourly
        .iter()
        .map(|h| protocol::HourlyForecastSync {
            hour: h.hour,
            temp_c: h.temp_c,
            weather_code: h.weather_code,
            precip_prob: h.precip_prob,
            is_day: h.is_day,
        })
        .collect();
    ServerMessage::ClockWeatherSync {
        clock_24h: s.clock_24h,
        clock_show_seconds: s.clock_show_seconds,
        clock_face: s.clock_face.clone(),
        show_hourly: s.clock_show_hourly,
        show_now_playing: s.clock_show_now_playing,
        pixel_shift: s.clock_pixel_shift,
        night_dim: s.clock_night_dim,
        night_start_hour: s.clock_night_start_hour,
        night_end_hour: s.clock_night_end_hour,
        bg_mode: s.clock_bg_mode.clone(),
        bg_preset: s.clock_bg_preset.clone(),
        clock_font: s.clock_font.clone(),
        digit_style: s.clock_digit_style.clone(),
        accent: s.clock_accent.clone(),
        night_red: s.clock_night_red,
        bg_dim: s.clock_bg_dim,
        clock_opacity: s.clock_opacity,
        clock_weight: s.clock_weight,
        clock_scale: s.clock_scale,
        clock_stretch_y: s.clock_stretch_y,
        depth_effect: s.clock_depth_effect,
        depth_threshold: s.clock_depth_threshold,
        weather_unit: s.weather_unit.clone(),
        city: w.city.clone(),
        temp_c: w.temp_c,
        feels_like_c: w.feels_like_c,
        high_c: w.high_c,
        low_c: w.low_c,
        humidity_pct: w.humidity_pct,
        wind_kmh: w.wind_kmh,
        weather_code: w.weather_code,
        precip_prob_pct: w.precip_prob_pct,
        uv_index: w.uv_index,
        sunrise: w.sunrise.clone(),
        sunset: w.sunset.clone(),
        condition: w.condition.clone(),
        is_day: w.is_day,
        updated_at_ms: w.updated_at_ms,
        hourly,
        has_weather: w.error.is_none() && !w.city.is_empty(),
    }
}

async fn execute_deck_action_core(
    button_id: &str,
    confirmed: bool,
    new_window: bool,
    cur: &PcSettings,
    audio_cmd_tx: std_mpsc::Sender<AudioCommand>,
    logs: &Arc<StdRwLock<Vec<LogEntry>>>,
) -> Result<(), String> {
    match deck_studio::actions::execute_button(button_id, confirmed, new_window, cur, audio_cmd_tx)
        .await
    {
        Ok(msg) => {
            push_log(logs, "info", msg);
            Ok(())
        }
        Err(err) => {
            push_log(logs, "warn", err.clone());
            Err(err)
        }
    }
}

pub(crate) fn push_log(logs: &Arc<StdRwLock<Vec<LogEntry>>>, level: &str, message: impl Into<String>) {
    if let Ok(mut guard) = logs.write() {
        guard.push(LogEntry {
            ts_ms: now_unix_ms(),
            level: level.to_string(),
            message: message.into(),
        });
        if guard.len() > 100 {
            let excess = guard.len() - 100;
            guard.drain(0..excess);
        }
    }
}

static EXPLICIT_QUIT: AtomicBool = AtomicBool::new(false);

#[derive(Debug, Clone)]
struct AdapterCandidate {
    friendly_name: String,
    description: String,
    if_type: u32,
    ip: std::net::Ipv4Addr,
}

fn contains_token(haystack: &str, token: &str) -> bool {
    let h = haystack.as_bytes();
    let t = token.as_bytes();
    if t.is_empty() || h.len() < t.len() {
        return false;
    }
    let mut start = 0;
    while start + t.len() <= h.len() {
        if &h[start..start + t.len()] == t {
            let left_ok = start == 0 || !h[start - 1].is_ascii_alphanumeric();
            let right_ok =
                start + t.len() == h.len() || !h[start + t.len()].is_ascii_alphanumeric();
            if left_ok && right_ok {
                return true;
            }
        }
        start += 1;
    }
    false
}

fn is_virtual_or_vpn_adapter(friendly_name: &str, description: &str) -> bool {
    let combined = format!(
        "{} {}",
        friendly_name.to_ascii_lowercase(),
        description.to_ascii_lowercase()
    );
    const SUBSTRINGS: &[&str] = &[
        "wireguard",
        "tailscale",
        "wintun",
        "nordlynx",
        "nordvpn",
        "protonvpn",
        "mullvad",
        "openvpn",
        "zerotier",
        "hyper-v",
        "vethernet",
        "virtualbox",
        "vmware",
        "vmnet",
        "hamachi",
        "radmin",
        "teredo",
        "isatap",
        "loopback",
        "docker",
        "npcap",
        "bluetooth",
        "virtual",
        "tap-windows",
        "tunnel",
    ];
    if SUBSTRINGS.iter().any(|k| combined.contains(k)) {
        return true;
    }
    const TOKENS: &[&str] = &["tap", "tun", "vpn", "wsl", "vbox", "wg"];
    TOKENS.iter().any(|t| contains_token(&combined, t))
}

fn is_rfc1918_lan(ip: std::net::Ipv4Addr) -> bool {
    ip.is_private() && !ip.is_loopback() && !ip.is_link_local() && !ip.is_unspecified()
}

fn select_best_lan_ip(
    candidates: &[AdapterCandidate],
    route_ip: Option<std::net::Ipv4Addr>,
) -> String {
    const IF_TYPE_ETHERNET_CSMACD: u32 = 6;
    const IF_TYPE_IEEE80211: u32 = 71;

    let mut valid: Vec<&AdapterCandidate> = candidates
        .iter()
        .filter(|c| is_rfc1918_lan(c.ip))
        .filter(|c| !is_virtual_or_vpn_adapter(&c.friendly_name, &c.description))
        .collect();

    if !valid.is_empty() {
        valid.sort_by_key(|c| {
            let matches_route = route_ip == Some(c.ip);
            let is_wifi = c.if_type == IF_TYPE_IEEE80211;
            let is_eth = c.if_type == IF_TYPE_ETHERNET_CSMACD;
            let type_rank = if is_wifi {
                0
            } else if is_eth {
                1
            } else {
                2
            };
            let octets = c.ip.octets();
            let range_rank = if octets[0] == 192 && octets[1] == 168 {
                0
            } else if octets[0] == 10 {
                1
            } else {
                2
            };
            (if matches_route { 0 } else { 1 }, type_rank, range_rank, octets)
        });
        return valid[0].ip.to_string();
    }

    if let Some(ip) = route_ip {
        if is_rfc1918_lan(ip) {
            return ip.to_string();
        }
    }
    "127.0.0.1".to_string()
}

fn list_active_ipv4_adapters() -> Vec<AdapterCandidate> {
    use windows::Win32::Foundation::ERROR_BUFFER_OVERFLOW;
    use windows::Win32::NetworkManagement::IpHelper::{
        GetAdaptersAddresses, GAA_FLAG_INCLUDE_PREFIX, IP_ADAPTER_ADDRESSES_LH,
    };
    use windows::Win32::NetworkManagement::Ndis::IfOperStatusUp;
    use windows::Win32::Networking::WinSock::{AF_INET, SOCKADDR_IN};

    let mut out = Vec::new();
    let mut buf_len: u32 = 16 * 1024;
    let mut buf: Vec<u8> = vec![0u8; buf_len as usize];

    unsafe {
        let mut rc = GetAdaptersAddresses(
            AF_INET.0 as u32,
            GAA_FLAG_INCLUDE_PREFIX,
            None,
            Some(buf.as_mut_ptr() as *mut IP_ADAPTER_ADDRESSES_LH),
            &mut buf_len,
        );
        if rc == ERROR_BUFFER_OVERFLOW.0 {
            buf.resize(buf_len as usize, 0);
            rc = GetAdaptersAddresses(
                AF_INET.0 as u32,
                GAA_FLAG_INCLUDE_PREFIX,
                None,
                Some(buf.as_mut_ptr() as *mut IP_ADAPTER_ADDRESSES_LH),
                &mut buf_len,
            );
        }
        if rc != 0 {
            return out;
        }

        let mut cur = buf.as_ptr() as *const IP_ADAPTER_ADDRESSES_LH;
        while !cur.is_null() {
            let adapter = &*cur;
            if adapter.OperStatus == IfOperStatusUp {
                let friendly_name = if !adapter.FriendlyName.is_null() {
                    adapter.FriendlyName.to_string().unwrap_or_default()
                } else {
                    String::new()
                };
                let description = if !adapter.Description.is_null() {
                    adapter.Description.to_string().unwrap_or_default()
                } else {
                    String::new()
                };
                let mut uni = adapter.FirstUnicastAddress;
                while !uni.is_null() {
                    let addr = &*uni;
                    let sa = addr.Address.lpSockaddr;
                    if !sa.is_null() && (*sa).sa_family == AF_INET {
                        let sin = &*(sa as *const SOCKADDR_IN);
                        let raw = sin.sin_addr.S_un.S_addr.to_ne_bytes();
                        let ip = std::net::Ipv4Addr::new(raw[0], raw[1], raw[2], raw[3]);
                        out.push(AdapterCandidate {
                            friendly_name: friendly_name.clone(),
                            description: description.clone(),
                            if_type: adapter.IfType,
                            ip,
                        });
                    }
                    uni = addr.Next;
                }
            }
            cur = adapter.Next;
        }
    }
    out
}

fn detect_local_lan_ip() -> String {
    let route_ip = UdpSocket::bind("0.0.0.0:0").ok().and_then(|sock| {
        sock.connect("8.8.8.8:80").ok()?;
        match sock.local_addr().ok()?.ip() {
            std::net::IpAddr::V4(v4) => Some(v4),
            _ => None,
        }
    });
    let adapters = list_active_ipv4_adapters();
    select_best_lan_ip(&adapters, route_ip)
}

fn render_pair_qr_svg(host: &str, port: u16, code: &str, cert_fp: &str) -> Option<String> {
    let fp_short: String = cert_fp.chars().take(16).collect();
    let payload = format!("solenne://pair?host={host}&port={port}&code={code}&fp={fp_short}");
    let qr = QrCode::new(payload.as_bytes()).ok()?;
    Some(
        qr.render::<svg::Color>()
            .min_dimensions(200, 200)
            .quiet_zone(true)
            .dark_color(svg::Color("#000000"))
            .light_color(svg::Color("#FFFFFF"))
            .build(),
    )
}

fn apply_window_theme(window: &WebviewWindow, theme_mode: &str, glass_tint: u8) {
    match theme_mode {
        "blurred_glass" | "glass" => {
            // Pure crystal-clear Windows 11 frosted glass at 0% (alpha=1, zero white/color washout),
            // gently deepening neutral translucency (alpha 1..88) as Glass Clarity slider increases.
            let pct = glass_tint.min(100) as u32;
            let alpha = (1 + (pct * 87) / 100) as u8;
            if apply_acrylic(window, Some((18, 18, 20, alpha))).is_err() {
                let _ = apply_mica(window, None);
            }
        }
        _ => {
            let _ = clear_acrylic(window);
            let _ = clear_mica(window);
        }
    }
}

fn attach_main_window_close_handler(window: &WebviewWindow, settings: Arc<StdRwLock<PcSettings>>, app: AppHandle) {
    let win_for_close = window.clone();
    window.on_window_event(move |event| {
        if let tauri::WindowEvent::CloseRequested { api, .. } = event {
            let close_to_tray = settings.read().map(|g| g.close_to_tray).unwrap_or(true);
            if close_to_tray {
                // Allow the WebView2 window to destroy completely so tray RAM drops below 15 MB;
                // RunEvent::ExitRequested keeps the lightweight Rust daemon alive in the tray.
                let _ = win_for_close.destroy();
            } else {
                api.prevent_close();
                EXPLICIT_QUIT.store(true, Ordering::SeqCst);
                app.exit(0);
            }
        }
    });
}

fn destroy_main_window_to_tray(app: &AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.destroy();
    }
}

fn spawn_or_show_main_window(app: &AppHandle, settings: &Arc<StdRwLock<PcSettings>>) -> Option<WebviewWindow> {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.show();
        let _ = w.unminimize();
        let _ = w.set_focus();
        return Some(w);
    }
    let (theme, tint) = settings
        .read()
        .map(|g| (g.theme_mode.clone(), g.glass_tint))
        .unwrap_or_else(|_| ("greyish_black".to_string(), 35));
    let created = WebviewWindowBuilder::new(app, "main", WebviewUrl::App("index.html".into()))
        .title("Solenne")
        .inner_size(880.0, 600.0)
        .min_inner_size(760.0, 520.0)
        .resizable(true)
        .maximizable(true)
        .decorations(false)
        .transparent(true)
        .shadow(true)
        .center()
        .visible(true)
        .build()
        .ok()?;
    apply_window_theme(&created, &theme, tint);
    attach_main_window_close_handler(&created, settings.clone(), app.clone());
    let _ = created.set_focus();
    Some(created)
}

fn sync_tray_labels(
    tray: &TrayHandles,
    connected: &[ConnectedDevice],
    sharing_paused: bool,
    active_profile: &str,
) {
    let status_text = if let Some(first) = connected.first() {
        format!("● {} ({})", first.name, first.connection_type)
    } else {
        "○ Disconnected".to_string()
    };
    let _ = tray.status_item.set_text(status_text);
    let _ = tray.pause_item.set_text(if sharing_paused {
        "Resume Sharing"
    } else {
        "Pause Sharing"
    });
    let _ = tray.prof_music.set_checked(active_profile == "Music");
    let _ = tray.prof_study.set_checked(active_profile == "Study");
    let _ = tray.prof_gaming.set_checked(active_profile == "Gaming");
}

#[allow(clippy::too_many_arguments)]
async fn build_gui_state(
    security: &Arc<Mutex<SecurityState>>,
    snapshot: &Arc<RwLock<MediaSnapshot>>,
    connected: &Arc<RwLock<Vec<ConnectedDevice>>>,
    sharing_paused: &Arc<AtomicBool>,
    mic_muted: &Arc<AtomicBool>,
    sleep_timer_end_epoch: &Arc<AtomicU64>,
    settings: &Arc<StdRwLock<PcSettings>>,
    usb_status: &Arc<StdRwLock<String>>,
    firewall_status: &Arc<StdRwLock<String>>,
    runtime_status: &RuntimeStatus,
    local_lyrics: &Arc<StdRwLock<LocalLyricsIndex>>,
    resource_usage: &Arc<StdRwLock<ResourceUsage>>,
    weather: &Arc<StdRwLock<WeatherData>>,
    logs: &Arc<StdRwLock<Vec<LogEntry>>>,
    tray: &Arc<TrayHandles>,
) -> GuiState {
    let pc_ip = detect_local_lan_ip();
    let snap = snapshot.read().await.clone();
    let art_data_url = match snap.thumb {
        Some(ServerMessage::ArtworkThumb { mime, data_b64, .. }) if !data_b64.is_empty() => {
            Some(format!("data:{mime};base64,{data_b64}"))
        }
        _ => None,
    };

    let track = match snap.track {
        Some(ServerMessage::Track {
            title,
            artist,
            album,
            duration_ms,
            source,
            ..
        }) if !title.trim().is_empty() || !artist.trim().is_empty() => Some(GuiTrack {
            title,
            artist,
            album,
            source,
            duration_ms,
            art_data_url,
        }),
        _ => None,
    };

    let playback = match snap.playback {
        Some(ServerMessage::Playback {
            state,
            position_ms,
            rate,
            updated_at_ms,
            shuffle,
            repeat,
        }) => GuiPlayback {
            state,
            position_ms,
            rate,
            updated_at_ms,
            shuffle,
            repeat,
        },
        _ => GuiPlayback {
            state: "stopped".into(),
            position_ms: 0,
            rate: 0.0,
            updated_at_ms: 0,
            shuffle: false,
            repeat: "none".into(),
        },
    };

    let (volume, muted) = match snap.volume {
        Some(ServerMessage::Volume { master, muted }) => (master, muted),
        _ => (50, false),
    };

    let audio_sessions = match snap.audio_mixer {
        Some(ServerMessage::AudioMixer { sessions }) => sessions,
        _ => Vec::new(),
    };

    let lyrics_source = match &snap.local_lyrics {
        Some(ServerMessage::LocalLyrics { source, .. }) if !source.is_empty() => source.clone(),
        _ => {
            if track.is_some() {
                "Online".to_string()
            } else {
                "Idle".to_string()
            }
        }
    };

    let (pairing_code, pairing_qr_svg, pairing_ttl_secs, paired_devices) = {
        let mut sec = security.lock().await;
        let active = sec.active_pairing_code();
        let paired = sec.list_paired_devices();
        let fp = sec.cert_fp.clone();
        match active {
            Some((c, ttl)) => {
                let qr = render_pair_qr_svg(&pc_ip, WS_PORT, &c, &fp);
                (Some(c), qr, ttl, paired)
            }
            None => (None, None, 0, paired),
        }
    };

    let connected_devices = connected.read().await.clone();
    let paused = sharing_paused.load(Ordering::Relaxed);
    let is_mic_muted = mic_muted.load(Ordering::Relaxed);
    let end_ts = sleep_timer_end_epoch.load(Ordering::Relaxed);
    let sleep_timer_remaining_secs = end_ts.saturating_sub(now_unix_secs());

    let cur_settings = settings.read().map(|g| g.clone()).unwrap_or_default();
    let cur_usb = usb_status
        .read()
        .map(|g| g.clone())
        .unwrap_or_else(|_| "Idle".into());
    let cur_fw = firewall_status
        .read()
        .map(|g| g.clone())
        .unwrap_or_else(|_| "Not checked".into());
    let cur_server_error = runtime_status
        .server_error
        .read()
        .ok()
        .and_then(|g| g.clone());
    let cur_hotkey_warnings = runtime_status
        .hotkey_warnings
        .read()
        .map(|g| g.clone())
        .unwrap_or_default();
    let local_index_count = local_lyrics.read().map(|g| g.file_count()).unwrap_or(0);
    let cur_logs = logs.read().map(|g| g.clone()).unwrap_or_default();

    sync_tray_labels(tray, &connected_devices, paused, &cur_settings.active_profile);

    let pc_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "Windows PC".to_string());
    GuiState {
        pc_name,
        pc_ip,
        ws_port: WS_PORT,
        track,
        playback,
        volume,
        muted,
        mic_muted: is_mic_muted,
        audio_sessions,
        connected_devices,
        paired_devices,
        pairing_code,
        pairing_qr_svg,
        pairing_ttl_secs,
        sharing_paused: paused,
        settings: cur_settings,
        local_index_count,
        lyrics_source,
        detected_sessions: snap.detected_sessions,
        sleep_timer_remaining_secs,
        usb_status: cur_usb,
        firewall_status: cur_fw,
        server_error: cur_server_error,
        hotkey_warnings: cur_hotkey_warnings,
        is_store_msix: runtime_status.is_store_msix,
        resource_usage: resource_usage.read().map(|g| g.clone()).unwrap_or_default(),
        weather: weather.read().map(|g| g.clone()).unwrap_or_default(),
        logs: cur_logs,
    }
}

#[allow(clippy::too_many_arguments)]
fn emit_state_async(
    app: AppHandle,
    security: Arc<Mutex<SecurityState>>,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    connected: Arc<RwLock<Vec<ConnectedDevice>>>,
    sharing_paused: Arc<AtomicBool>,
    mic_muted: Arc<AtomicBool>,
    sleep_timer_end_epoch: Arc<AtomicU64>,
    settings: Arc<StdRwLock<PcSettings>>,
    usb_status: Arc<StdRwLock<String>>,
    firewall_status: Arc<StdRwLock<String>>,
    runtime_status: RuntimeStatus,
    local_lyrics: Arc<StdRwLock<LocalLyricsIndex>>,
    resource_usage: Arc<StdRwLock<ResourceUsage>>,
    weather: Arc<StdRwLock<WeatherData>>,
    logs: Arc<StdRwLock<Vec<LogEntry>>>,
    tray: Arc<TrayHandles>,
) {
    tauri::async_runtime::spawn(async move {
        if app.get_webview_window("main").is_none() {
            // Ultra-lightweight tray mode: update tray labels only, skip GuiState/QR serialization
            let connected_devices = connected.read().await.clone();
            let paused = sharing_paused.load(Ordering::Relaxed);
            let active_prof = settings
                .read()
                .map(|g| g.active_profile.clone())
                .unwrap_or_else(|_| "Music".into());
            sync_tray_labels(&tray, &connected_devices, paused, &active_prof);
            return;
        }
        let state = build_gui_state(
            &security,
            &snapshot,
            &connected,
            &sharing_paused,
            &mic_muted,
            &sleep_timer_end_epoch,
            &settings,
            &usb_status,
            &firewall_status,
            &runtime_status,
            &local_lyrics,
            &resource_usage,
            &weather,
            &logs,
            &tray,
        )
        .await;
        let _ = app.emit("solenne://state", state);
    });
}


fn spawn_local_lyrics_lookup(
    track: (String, String, String),
    local_lyrics: Arc<StdRwLock<LocalLyricsIndex>>,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    settings: Arc<StdRwLock<PcSettings>>,
    broadcast_tx: broadcast::Sender<ServerMessage>,
    notify_ui: Arc<dyn Fn() + Send + Sync>,
) {
    let (track_id, title, artist) = track;
    tauri::async_runtime::spawn(async move {
        let found = tokio::task::spawn_blocking(move || {
            local_lyrics
                .read()
                .ok()
                .and_then(|idx| idx.lookup(&title, &artist))
        })
        .await
        .ok()
        .flatten();

        let mut snap = snapshot.write().await;
        let still_same =
            matches!(&snap.track, Some(ServerMessage::Track { id, .. }) if *id == track_id);
        if !still_same {
            return;
        }

        if let Some(res) = found {
            let msg = ServerMessage::LocalLyrics {
                track_id,
                synced_lrc: res.synced_lrc,
                plain: res.plain,
                source: res.source,
            };
            snap.local_lyrics = Some(msg.clone());
            drop(snap);
            let share = settings.read().map(|g| g.share_song_info).unwrap_or(true);
            if share {
                let _ = broadcast_tx.send(msg);
            }
            notify_ui();
        } else {
            snap.local_lyrics = None;
            drop(snap);
            notify_ui();
        }
    });
}

pub(crate) async fn current_gui_from_state(state: &State<'_, AppState>) -> GuiState {
    build_gui_state(
        &state.security,
        &state.snapshot,
        &state.connected,
        &state.sharing_paused,
        &state.mic_muted,
        &state.sleep_timer_end_epoch,
        &state.settings,
        &state.usb_status,
        &state.firewall_status,
        &state.runtime_status,
        &state.local_lyrics,
        &state.resource_usage,
        &state.weather,
        &state.logs,
        &state.tray_handles,
    )
    .await
}

#[tauri::command]
async fn get_ui_state(state: State<'_, AppState>) -> Result<GuiState, String> {
    Ok(current_gui_from_state(&state).await)
}

#[tauri::command]
async fn generate_pair_code(app: AppHandle, state: State<'_, AppState>) -> Result<GuiState, String> {
    {
        let mut sec = state.security.lock().await;
        let _ = sec.generate_pairing_code();
    }
    push_log(&state.logs, "info", "Generated new 6-digit pairing code");
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn rename_device(
    id: String,
    name: String,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    {
        let mut sec = state.security.lock().await;
        if sec.rename_device(&id, &name) {
            push_log(&state.logs, "info", format!("Renamed paired device to '{}'", name.trim()));
        }
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn revoke_device(
    id: String,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let revoked = {
        let mut sec = state.security.lock().await;
        sec.revoke_device(&id)
    };
    if revoked {
        push_log(&state.logs, "warn", "Unpaired a device");
        let _ = state.broadcast_tx.send(ServerMessage::Error {
            code: "device_revoked".into(),
            message: id.clone(),
        });
        tokio::time::sleep(std::time::Duration::from_millis(60)).await;
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn toggle_sharing_paused(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let next = !state.sharing_paused.load(Ordering::Relaxed);
    state.sharing_paused.store(next, Ordering::Relaxed);
    push_log(
        &state.logs,
        "info",
        if next { "Paused sharing to phone" } else { "Resumed sharing to phone" },
    );

    if !next {
        let share = state.settings.read().map(|g| g.share_song_info).unwrap_or(true);
        let snap = state.snapshot.read().await.clone();
        if share {
            if let Some(t) = snap.track { let _ = state.broadcast_tx.send(t); }
            if let Some(th) = snap.thumb { let _ = state.broadcast_tx.send(th); }
            if let Some(lyr) = snap.local_lyrics { let _ = state.broadcast_tx.send(lyr); }
        }
        if let Some(pb) = snap.playback { let _ = state.broadcast_tx.send(pb); }
        if let Some(vol) = snap.volume { let _ = state.broadcast_tx.send(vol); }
    }

    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn set_theme_mode(
    mode: String,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let clean = match mode.as_str() {
        "blurred_glass" | "glass" => "blurred_glass".to_string(),
        "greyish_black" | "dark" => "greyish_black".to_string(),
        "creamy_white" | "light" => "creamy_white".to_string(),
        "system" => "system".to_string(),
        _ => "greyish_black".to_string(),
    };
    let tint = if let Ok(mut g) = state.settings.write() {
        g.theme_mode = clean.clone();
        g.save();
        g.glass_tint
    } else {
        35
    };
    if let Some(w) = app.get_webview_window("main") {
        apply_window_theme(&w, &clean, tint);
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn set_glass_tint(
    tint: u8,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let clamped = tint.min(100);
    let mode = if let Ok(mut g) = state.settings.write() {
        g.glass_tint = clamped;
        g.save();
        g.theme_mode.clone()
    } else {
        "blurred_glass".to_string()
    };
    if mode == "blurred_glass" {
        if let Some(w) = app.get_webview_window("main") {
            apply_window_theme(&w, &mode, clamped);
        }
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn set_active_profile(
    profile: String,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let trimmed = profile.trim().to_string();
    let clean = if trimmed.is_empty() {
        "Music".to_string()
    } else {
        trimmed
    };
    let deck_msg = if let Ok(mut g) = state.settings.write() {
        g.active_profile = clean.clone();
        g.save();
        Some(build_deck_sync_msg(&g))
    } else {
        None
    };
    if let Some(msg) = deck_msg {
        state.snapshot.write().await.deck_sync = Some(msg.clone());
        let _ = state.broadcast_tx.send(msg);
    }
    push_log(&state.logs, "info", format!("Switched active profile to {clean}"));
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn set_sleep_timer(
    minutes: u64,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    if minutes == 0 {
        state.sleep_timer_end_epoch.store(0, Ordering::Relaxed);
        push_log(&state.logs, "info", "Sleep timer cancelled");
    } else {
        let target = now_unix_secs() + minutes * 60;
        state.sleep_timer_end_epoch.store(target, Ordering::Relaxed);
        state.sleep_timer_notify.notify_one();
        push_log(&state.logs, "info", format!("Sleep timer set for {minutes} min"));
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn rescan_local_lyrics(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let folders = state
        .settings
        .read()
        .map(|g| g.music_folders.clone())
        .unwrap_or_default();
    let idx = state.local_lyrics.clone();
    let count = tokio::task::spawn_blocking(move || {
        idx.write().map(|mut g| g.rebuild(&folders)).unwrap_or(0)
    })
    .await
    .unwrap_or(0);
    push_log(&state.logs, "info", format!("Re-scanned local lyrics: {count} files indexed"));

    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn check_firewall(app: AppHandle, state: State<'_, AppState>) -> Result<GuiState, String> {
    let status = tokio::task::spawn_blocking(|| check_windows_firewall(WS_PORT))
        .await
        .unwrap_or_else(|_| "Check failed".into());
    if let Ok(mut g) = state.firewall_status.write() {
        *g = status.clone();
    }
    push_log(&state.logs, "info", format!("Firewall check: {status}"));
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn allow_firewall_port(app: AppHandle, state: State<'_, AppState>) -> Result<GuiState, String> {
    let res = tokio::task::spawn_blocking(|| add_windows_firewall_rule(WS_PORT))
        .await
        .map_err(|e| e.to_string())?;
    match &res {
        Ok(status) => {
            if let Ok(mut g) = state.firewall_status.write() {
                *g = status.clone();
            }
            push_log(&state.logs, "info", format!("Firewall updated: {status}"));
        }
        Err(err) => {
            push_log(&state.logs, "warn", err.clone());
        }
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    res.map(|_| gui)
}

#[tauri::command]
async fn complete_setup_wizard(
    auto_start: Option<bool>,
    usb_auto_bridge: Option<bool>,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let mut next = state.settings.read().map(|g| g.clone()).unwrap_or_default();
    next.setup_completed = true;
    if let Some(a) = auto_start {
        next.auto_start = a;
    }
    if let Some(u) = usb_auto_bridge {
        next.usb_auto_bridge = u;
    }
    push_log(&state.logs, "info", "Completed Windows first-time setup wizard");
    update_pc_settings(next, app, state).await
}

#[tauri::command]
async fn reset_setup_wizard(app: AppHandle, state: State<'_, AppState>) -> Result<GuiState, String> {
    let mut next = state.settings.read().map(|g| g.clone()).unwrap_or_default();
    next.setup_completed = false;
    update_pc_settings(next, app, state).await
}

#[tauri::command]
fn open_data_folder() {
    open_solenne_folder();
}

#[tauri::command]
async fn export_settings_json(state: State<'_, AppState>) -> Result<String, String> {
    let cur = state.settings.read().map(|g| g.clone()).unwrap_or_default();
    serde_json::to_string_pretty(&cur).map_err(|e| e.to_string())
}

#[tauri::command]
async fn import_settings_json(
    raw_json: String,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let parsed: PcSettings =
        serde_json::from_str(&raw_json).map_err(|e| format!("Invalid settings JSON: {e}"))?;
    update_pc_settings(parsed, app, state).await
}

#[tauri::command]
async fn reset_settings_defaults(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    push_log(&state.logs, "warn", "Reset PC settings to defaults");
    update_pc_settings(PcSettings::default(), app, state).await
}

#[tauri::command]
async fn bridge_usb_now(app: AppHandle, state: State<'_, AppState>) -> Result<GuiState, String> {
    let adb_path = state
        .settings
        .read()
        .map(|g| g.adb_path.clone())
        .unwrap_or_else(|_| "adb".into());
    let res = tokio::task::spawn_blocking(move || run_adb_reverse(&adb_path, WS_PORT))
        .await
        .map_err(|e| e.to_string())?;

    match res {
        Ok(msg) => {
            if let Ok(mut g) = state.usb_status.write() { *g = msg.clone(); }
            push_log(&state.logs, "info", msg);
        }
        Err(err) => {
            if let Ok(mut g) = state.usb_status.write() { *g = err.clone(); }
            push_log(&state.logs, "warn", err);
        }
    }

    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn clear_logs(app: AppHandle, state: State<'_, AppState>) -> Result<GuiState, String> {
    if let Ok(mut g) = state.logs.write() {
        g.clear();
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn media_command(
    action: String,
    value: Option<u64>,
    state: State<'_, AppState>,
) -> Result<(), String> {
    match action.as_str() {
        "play_pause" => { let _ = state.media_cmd_tx.send(MediaCommand::PlayPause); }
        "next" => { let _ = state.media_cmd_tx.send(MediaCommand::Next); }
        "prev" => { let _ = state.media_cmd_tx.send(MediaCommand::Prev); }
        "toggle_shuffle" => { let _ = state.media_cmd_tx.send(MediaCommand::ToggleShuffle); }
        "cycle_repeat" => { let _ = state.media_cmd_tx.send(MediaCommand::CycleRepeat); }
        "seek" => {
            if let Some(ms) = value {
                let _ = state.media_cmd_tx.send(MediaCommand::Seek(ms));
            }
        }
        _ => {}
    }
    Ok(())
}

#[tauri::command]
async fn set_volume(pct: u8, state: State<'_, AppState>) -> Result<(), String> {
    let _ = state.audio_cmd_tx.send(AudioCommand::SetMaster(pct.min(100)));
    Ok(())
}

#[tauri::command]
async fn toggle_mute(state: State<'_, AppState>) -> Result<(), String> {
    let _ = state.audio_cmd_tx.send(AudioCommand::ToggleMute);
    Ok(())
}

#[tauri::command]
async fn toggle_mic_mute(state: State<'_, AppState>) -> Result<(), String> {
    let _ = state.audio_cmd_tx.send(AudioCommand::ToggleMicMute);
    Ok(())
}

#[tauri::command]
async fn set_app_volume(id: String, pct: u8, state: State<'_, AppState>) -> Result<(), String> {
    let _ = state.audio_cmd_tx.send(AudioCommand::SetAppVolume {
        id,
        volume: pct.min(100),
    });
    Ok(())
}

#[tauri::command]
async fn toggle_app_mute(id: String, state: State<'_, AppState>) -> Result<(), String> {
    let _ = state.audio_cmd_tx.send(AudioCommand::ToggleAppMute { id });
    Ok(())
}

#[tauri::command]
async fn refresh_weather(app: AppHandle, state: State<'_, AppState>) -> Result<GuiState, String> {
    let city = state
        .settings
        .read()
        .map(|g| g.weather_city.clone())
        .unwrap_or_default();
    let w = tokio::task::spawn_blocking(move || fetch_weather(&city))
        .await
        .unwrap_or_default();
    if let Ok(mut g) = state.weather.write() {
        *g = w.clone();
    }
    let cw_msg = state.settings.read().ok().map(|cur_s| build_clock_weather_msg(&cur_s, &w));
    if let Some(cw_msg) = cw_msg {
        state.snapshot.write().await.clock_weather = Some(cw_msg.clone());
        let _ = state.broadcast_tx.send(cw_msg);
    }
    if let Some(ref err) = w.error {
        push_log(&state.logs, "warn", format!("Weather: {err}"));
    } else {
        push_log(&state.logs, "info", format!("Weather updated for {}", w.city));
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
fn get_auto_context_config() -> auto_context::AutoContextConfig {
    auto_context::get_config_snapshot()
}

#[tauri::command]
fn save_auto_context_config(
    config: auto_context::AutoContextConfig,
    state: State<'_, AppState>,
) -> auto_context::AutoContextConfig {
    let msg = auto_context::update_config(config);
    let _ = state.broadcast_tx.send(msg);
    auto_context::get_config_snapshot()
}

#[tauri::command]
async fn list_installed_apps(force_refresh: Option<bool>) -> Result<Vec<deck_studio::InstalledApp>, String> {
    deck_studio::commands::deck_list_apps(force_refresh).await
}

#[tauri::command]
fn list_running_apps() -> Vec<String> {
    let wins = system_telemetry::list_open_windows();
    let mut apps: Vec<String> = wins
        .into_iter()
        .map(|w| w.process.trim().to_string())
        .filter(|p| !p.is_empty())
        .collect();
    apps.sort_by_key(|a| a.to_lowercase());
    apps.dedup_by(|a, b| a.eq_ignore_ascii_case(b));
    apps
}

#[tauri::command]
async fn execute_deck_action(
    button_id: String,
    confirmed: Option<bool>,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let cur = state.settings.read().map(|g| g.clone()).unwrap_or_default();
    if let Err(err) = execute_deck_action_core(
        &button_id,
        confirmed.unwrap_or(false),
        false,
        &cur,
        state.audio_cmd_tx.clone(),
        &state.logs,
    )
    .await {
        let gui = current_gui_from_state(&state).await;
        let _ = app.emit("solenne://state", gui.clone());
        return Err(err);
    }
    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
async fn update_pc_settings(
    settings: PcSettings,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<GuiState, String> {
    let mut next = settings;
    let cleaned_folders: Vec<String> = next
        .music_folders
        .iter()
        .map(|f| f.trim().to_string())
        .filter(|f| !f.is_empty())
        .collect();
    let cleaned_ignored: Vec<String> = next
        .ignored_apps
        .iter()
        .map(|a| a.trim().to_string())
        .filter(|a| !a.is_empty())
        .collect();

    if next.deck_profiles.is_empty() {
        next.deck_profiles = default_deck_profiles();
    }
    if !next.deck_profiles.iter().any(|p| p.name == next.active_profile) {
        next.active_profile = next.deck_profiles[0].name.clone();
    }
    next.music_folders = cleaned_folders.clone();
    next.ignored_apps = cleaned_ignored.clone();
    next.adb_path = if next.adb_path.trim().is_empty() {
        "adb".into()
    } else {
        next.adb_path.trim().to_string()
    };

    let (folders_changed, theme_changed, filter_changed, share_changed, clipboard_changed, hotkeys_changed, weather_city_changed) = state
        .settings
        .read()
        .map(|g| {
            (
                g.music_folders != cleaned_folders,
                g.theme_mode != next.theme_mode || g.glass_tint != next.glass_tint,
                g.media_source_mode != next.media_source_mode || g.ignored_apps != cleaned_ignored,
                g.share_song_info != next.share_song_info,
                g.clipboard_sync_enabled != next.clipboard_sync_enabled,
                g.hotkey_open != next.hotkey_open
                    || g.hotkey_pair != next.hotkey_pair
                    || g.hotkey_pause != next.hotkey_pause,
                g.weather_city.trim() != next.weather_city.trim(),
            )
        })
        .unwrap_or((true, false, true, false, false, true, false));

    if let Ok(mut g) = state.settings.write() {
        *g = next.clone();
    }
    next.save();
    set_windows_autostart(next.auto_start);

    // Sync updated Deck & Clock/Weather prefs live to connected phones
    {
        let deck_msg = build_deck_sync_msg(&next);
        let cur_w = state.weather.read().map(|g| g.clone()).unwrap_or_default();
        let cw_msg = build_clock_weather_msg(&next, &cur_w);
        {
            let mut snap = state.snapshot.write().await;
            snap.deck_sync = Some(deck_msg.clone());
            snap.clock_weather = Some(cw_msg.clone());
        }
        let _ = state.broadcast_tx.send(deck_msg);
        let _ = state.broadcast_tx.send(cw_msg);
    }

    if theme_changed {
        if let Some(w) = app.get_webview_window("main") {
            apply_window_theme(&w, &next.theme_mode, next.glass_tint);
        }
    }

    if hotkeys_changed {
        state.hotkey_ctrl.update(HotkeyConfig {
            open: next.hotkey_open.clone(),
            pair: next.hotkey_pair.clone(),
            pause: next.hotkey_pause.clone(),
        });
    }

    if weather_city_changed {
        let city = next.weather_city.clone();
        let w_arc = state.weather.clone();
        let app_w = app.clone();
        let sec_w = state.security.clone();
        let snap_w = state.snapshot.clone();
        let conn_w = state.connected.clone();
        let pause_w = state.sharing_paused.clone();
        let mic_w = state.mic_muted.clone();
        let sleep_w = state.sleep_timer_end_epoch.clone();
        let set_w = state.settings.clone();
        let bcast_w = state.broadcast_tx.clone();
        let ustat_w = state.usb_status.clone();
        let fw_w = state.firewall_status.clone();
        let rt_w = state.runtime_status.clone();
        let lyr_w = state.local_lyrics.clone();
        let res_w = state.resource_usage.clone();
        let logs_w = state.logs.clone();
        let tray_w = state.tray_handles.clone();
        tauri::async_runtime::spawn(async move {
            let fetched = tokio::task::spawn_blocking(move || fetch_weather(&city))
                .await
                .unwrap_or_default();
            if let Ok(mut g) = w_arc.write() {
                *g = fetched.clone();
            }
            let cw_msg = set_w.read().ok().map(|cur_s| build_clock_weather_msg(&cur_s, &fetched));
            if let Some(cw_msg) = cw_msg {
                snap_w.write().await.clock_weather = Some(cw_msg.clone());
                let _ = bcast_w.send(cw_msg);
            }
            emit_state_async(
                app_w, sec_w, snap_w, conn_w, pause_w, mic_w, sleep_w, set_w, ustat_w, fw_w,
                rt_w, lyr_w, res_w, w_arc, logs_w, tray_w,
            );
        });
    }

    if clipboard_changed && !next.clipboard_sync_enabled {
        state.snapshot.write().await.clipboard_sync = None;
        let _ = state
            .broadcast_tx
            .send(ServerMessage::ClipboardSync { items: Vec::new() });
    }

    if filter_changed {
        if let Ok(mut f) = state.media_filter.write() {
            f.pinned_source = next.media_source_mode.clone();
            f.ignored_apps = cleaned_ignored;
        }
        let _ = state.media_cmd_tx.send(MediaCommand::RefreshFilter);
    }

    if share_changed {
        if !next.share_song_info {
            let _ = state.broadcast_tx.send(ServerMessage::Track {
                id: String::new(),
                title: String::new(),
                artist: String::new(),
                album: String::new(),
                duration_ms: 0,
                source: String::new(),
            });
        } else {
            let snap = state.snapshot.read().await.clone();
            if let Some(t) = snap.track { let _ = state.broadcast_tx.send(t); }
            if let Some(th) = snap.thumb { let _ = state.broadcast_tx.send(th); }
            if let Some(lyr) = snap.local_lyrics { let _ = state.broadcast_tx.send(lyr); }
        }
    }

    if folders_changed {
        let idx_arc = state.local_lyrics.clone();
        let app_c = app.clone();
        let sec_c = state.security.clone();
        let snap_c = state.snapshot.clone();
        let conn_c = state.connected.clone();
        let pause_c = state.sharing_paused.clone();
        let mic_c = state.mic_muted.clone();
        let sleep_c = state.sleep_timer_end_epoch.clone();
        let set_c = state.settings.clone();
        let ustat_c = state.usb_status.clone();
        let fw_c = state.firewall_status.clone();
        let rt_c = state.runtime_status.clone();
        let res_c = state.resource_usage.clone();
        let w_c = state.weather.clone();
        let logs_c = state.logs.clone();
        let tray_c = state.tray_handles.clone();
        let bcast_c = state.broadcast_tx.clone();
        tauri::async_runtime::spawn(async move {
            let idx_for_build = idx_arc.clone();
            let count = tokio::task::spawn_blocking(move || {
                idx_for_build
                    .write()
                    .map(|mut guard| guard.rebuild(&cleaned_folders))
                    .unwrap_or(0)
            })
            .await
            .unwrap_or(0);
            push_log(&logs_c, "info", format!("Indexed {count} local audio/LRC files"));

            let cur_track = snap_c.read().await.track.clone();
            if let Some(ServerMessage::Track { id, title, artist, .. }) = cur_track {
                if !title.trim().is_empty() {
                    let app_n = app_c.clone();
                    let sec_n = sec_c.clone();
                    let snap_n = snap_c.clone();
                    let conn_n = conn_c.clone();
                    let pause_n = pause_c.clone();
                    let mic_n = mic_c.clone();
                    let sleep_n = sleep_c.clone();
                    let set_n = set_c.clone();
                    let ustat_n = ustat_c.clone();
                    let fw_n = fw_c.clone();
                    let rt_n = rt_c.clone();
                    let idx_n = idx_arc.clone();
                    let res_n = res_c.clone();
                    let w_n = w_c.clone();
                    let logs_n = logs_c.clone();
                    let tray_n = tray_c.clone();
                    let notify_cb: Arc<dyn Fn() + Send + Sync> = Arc::new(move || {
                        emit_state_async(
                            app_n.clone(), sec_n.clone(), snap_n.clone(), conn_n.clone(),
                            pause_n.clone(), mic_n.clone(), sleep_n.clone(), set_n.clone(),
                            ustat_n.clone(), fw_n.clone(), rt_n.clone(), idx_n.clone(),
                            res_n.clone(), w_n.clone(), logs_n.clone(), tray_n.clone(),
                        );
                    });
                    spawn_local_lyrics_lookup(
                        (id, title, artist), idx_arc.clone(), snap_c.clone(), set_c.clone(),
                        bcast_c, notify_cb,
                    );
                }
            }

            emit_state_async(
                app_c, sec_c, snap_c, conn_c, pause_c, mic_c, sleep_c, set_c, ustat_c,
                fw_c, rt_c, idx_arc, res_c, w_c, logs_c, tray_c,
            );
        });
    }

    let gui = current_gui_from_state(&state).await;
    let _ = app.emit("solenne://state", gui.clone());
    Ok(gui)
}

#[tauri::command]
fn minimize_window(app: AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.minimize();
    }
}

#[tauri::command]
fn toggle_maximize_window(app: AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        if w.is_maximized().unwrap_or(false) {
            let _ = w.unmaximize();
        } else {
            let _ = w.maximize();
        }
    }
}

#[tauri::command]
fn close_or_hide_window(app: AppHandle, state: State<'_, AppState>) {
    let close_to_tray = state
        .settings
        .read()
        .map(|g| g.close_to_tray)
        .unwrap_or(true);
    if close_to_tray {
        destroy_main_window_to_tray(&app);
    } else {
        EXPLICIT_QUIT.store(true, Ordering::SeqCst);
        app.exit(0);
    }
}

#[tauri::command]
fn quit_app(app: AppHandle) {
    EXPLICIT_QUIT.store(true, Ordering::SeqCst);
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.destroy();
    }
    let app_exit = app.clone();
    std::thread::spawn(move || {
        std::thread::sleep(std::time::Duration::from_millis(80));
        app_exit.exit(0);
        std::thread::sleep(std::time::Duration::from_millis(250));
        std::process::exit(0);
    });
}

#[derive(Debug, Clone, Serialize)]
struct PcUpdateInfo {
    current_version: String,
    latest_version: String,
    update_available: bool,
    release_url: String,
    release_notes: String,
    published_at: String,
    download_url: Option<String>,
    checksum_url: Option<String>,
    asset_name: Option<String>,
    is_store_msix: bool,
}

#[derive(Debug, Clone, Serialize)]
struct UpdateDownloadProgress {
    downloaded: u64,
    total: u64,
    percent: u8,
}

fn is_allowed_update_url(url: &str) -> bool {
    let trimmed = url.trim();
    trimmed.starts_with(RELEASE_DOWNLOAD_PREFIX) && !trimmed.contains("..")
}

fn parse_sha256_sums(contents: &str, asset_name: &str) -> Option<String> {
    let target = asset_name.trim().to_ascii_lowercase();
    for raw_line in contents.lines() {
        let line = raw_line.trim();
        if line.is_empty() || line.starts_with('#') {
            continue;
        }
        let mut parts = line.splitn(2, char::is_whitespace);
        let hash = parts.next()?.trim();
        let file = parts
            .next()?
            .trim()
            .trim_start_matches('*')
            .trim()
            .rsplit(['/', '\\'])
            .next()
            .unwrap_or("")
            .to_ascii_lowercase();
        if hash.len() == 64 && hash.bytes().all(|b| b.is_ascii_hexdigit()) && file == target {
            return Some(hash.to_ascii_lowercase());
        }
    }
    None
}

fn build_update_agent() -> ureq::Agent {
    ureq::AgentBuilder::new()
        .timeout_connect(std::time::Duration::from_secs(20))
        .timeout(std::time::Duration::from_secs(600))
        .build()
}

fn parse_semver_tuple(v: &str) -> (u32, u32, u32) {
    let clean = v.trim().trim_start_matches('v').trim_start_matches('V');
    let core = clean.split('-').next().unwrap_or(clean);
    let mut parts = core.split('.');
    let major = parts.next().and_then(|s| s.parse().ok()).unwrap_or(0);
    let minor = parts.next().and_then(|s| s.parse().ok()).unwrap_or(0);
    let patch = parts.next().and_then(|s| s.parse().ok()).unwrap_or(0);
    (major, minor, patch)
}

#[tauri::command]
async fn check_pc_update() -> Result<PcUpdateInfo, String> {
    let current = env!("CARGO_PKG_VERSION").to_string();
    let store_msix = is_packaged_msix();
    tokio::task::spawn_blocking(move || {
        let ua = format!("Solenne-PC/{current}");
        let fetch_json = |url: &str| -> Result<serde_json::Value, String> {
            let resp = ureq::get(url)
                .set("Accept", "application/vnd.github+json")
                .set("User-Agent", &ua)
                .timeout(std::time::Duration::from_secs(15))
                .call()
                .map_err(|e| format!("GitHub request failed: {e}"))?;
            resp.into_json::<serde_json::Value>()
                .map_err(|e| format!("Invalid GitHub JSON: {e}"))
        };

        let release_obj = match fetch_json("https://api.github.com/repos/omkarnub/Solenne/releases/latest") {
            Ok(v) => Some(v),
            Err(_) => match fetch_json("https://api.github.com/repos/omkarnub/Solenne/releases?per_page=1") {
                Ok(arr) => arr.as_array().and_then(|a| a.first().cloned()),
                Err(e) if e.contains("404") => None,
                Err(e) => return Err(e),
            },
        };
        let Some(release_obj) = release_obj else {
            return Ok(PcUpdateInfo {
                current_version: current.clone(),
                latest_version: current,
                update_available: false,
                release_url: "https://github.com/omkarnub/Solenne/releases".to_string(),
                release_notes: String::new(),
                published_at: String::new(),
                download_url: None,
                checksum_url: None,
                asset_name: None,
                is_store_msix: store_msix,
            });
        };

        let tag = release_obj
            .get("tag_name")
            .and_then(|v| v.as_str())
            .unwrap_or(&current)
            .trim()
            .to_string();
        let latest_clean = tag.trim_start_matches('v').trim_start_matches('V').to_string();
        let release_url = release_obj
            .get("html_url")
            .and_then(|v| v.as_str())
            .unwrap_or("https://github.com/omkarnub/Solenne/releases")
            .to_string();
        let release_notes = release_obj
            .get("body")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .chars()
            .take(600)
            .collect::<String>();
        let published_at = release_obj
            .get("published_at")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();

        let mut download_url: Option<String> = None;
        let mut checksum_url: Option<String> = None;
        let mut asset_name: Option<String> = None;
        if let Some(assets) = release_obj.get("assets").and_then(|v| v.as_array()) {
            let mut best_rank = 0u8;
            for a in assets {
                let name = a.get("name").and_then(|v| v.as_str()).unwrap_or("");
                let url = a.get("browser_download_url").and_then(|v| v.as_str()).unwrap_or("");
                if !is_allowed_update_url(url) {
                    continue;
                }
                let low = name.to_ascii_lowercase();
                if low == "sha256sums.txt" {
                    checksum_url = Some(url.to_string());
                    continue;
                }
                let rank = if low.ends_with("-setup.exe") || (low.contains("setup") && low.ends_with(".exe")) {
                    3
                } else if low.ends_with(".exe") {
                    2
                } else if low.ends_with(".msi") {
                    1
                } else {
                    0
                };
                if rank > best_rank {
                    best_rank = rank;
                    download_url = Some(url.to_string());
                    asset_name = Some(name.to_string());
                }
            }
        }

        let update_available = parse_semver_tuple(&latest_clean) > parse_semver_tuple(&current);
        Ok(PcUpdateInfo {
            current_version: current,
            latest_version: latest_clean,
            update_available,
            release_url,
            release_notes,
            published_at,
            download_url,
            checksum_url,
            asset_name,
            is_store_msix: store_msix,
        })
    })
    .await
    .map_err(|e| format!("Update check task failed: {e}"))?
}

#[tauri::command]
async fn download_and_install_pc_update(
    download_url: String,
    version: String,
    checksum_url: Option<String>,
    asset_name: Option<String>,
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<String, String> {
    if is_packaged_msix() {
        pc_settings::shell_execute_open(STORE_PDP_URI)
            .map_err(|e| format!("Failed to open Microsoft Store: {e}"))?;
        return Ok(STORE_PDP_URI.to_string());
    }

    let url = download_url.trim().to_string();
    if !is_allowed_update_url(&url) {
        return Err("Refusing to download update from untrusted URL".to_string());
    }

    let derived_checksum_url = checksum_url
        .map(|u| u.trim().to_string())
        .filter(|u| !u.is_empty())
        .or_else(|| {
            url.rsplit_once('/')
                .map(|(dir, _)| format!("{dir}/SHA256SUMS.txt"))
        });
    if let Some(ref c_url) = derived_checksum_url {
        if !is_allowed_update_url(c_url) {
            return Err("Refusing to fetch checksum file from untrusted URL".to_string());
        }
    }

    let target_asset_name = asset_name
        .map(|n| n.trim().to_string())
        .filter(|n| !n.is_empty())
        .unwrap_or_else(|| url.rsplit('/').next().unwrap_or("").to_string());

    let safe_ver: String = version
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '.' || *c == '-' || *c == '_')
        .collect();
    let ext = if url.to_ascii_lowercase().ends_with(".msi") { "msi" } else { "exe" };
    let dest = std::env::temp_dir().join(format!(
        "Solenne-Update-{}.{ext}",
        if safe_ver.is_empty() { "latest" } else { &safe_ver }
    ));

    let app_prog = app.clone();
    let dest_dl = dest.clone();
    tokio::task::spawn_blocking(move || -> Result<(), String> {
        use sha2::{Digest, Sha256};
        use std::io::{Read, Write};

        let ua = format!("Solenne-PC/{}", env!("CARGO_PKG_VERSION"));
        let agent = build_update_agent();
        let resp = agent
            .get(&url)
            .set("User-Agent", &ua)
            .call()
            .map_err(|e| format!("Download failed: {e}"))?;
        let total = resp
            .header("Content-Length")
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(0);

        let mut reader = resp.into_reader();
        let mut file = std::fs::File::create(&dest_dl)
            .map_err(|e| format!("Cannot create installer file: {e}"))?;
        let mut hasher = Sha256::new();

        let mut buf = [0u8; 65536];
        let mut downloaded: u64 = 0;
        let mut last_emit: u64 = 0;
        loop {
            let n = match reader.read(&mut buf) {
                Ok(n) => n,
                Err(e) => {
                    drop(file);
                    let _ = std::fs::remove_file(&dest_dl);
                    return Err(format!("Read error: {e}"));
                }
            };
            if n == 0 {
                break;
            }
            if let Err(e) = file.write_all(&buf[..n]) {
                drop(file);
                let _ = std::fs::remove_file(&dest_dl);
                return Err(format!("Write error: {e}"));
            }
            hasher.update(&buf[..n]);
            downloaded += n as u64;
            if downloaded - last_emit >= 131072 || (total > 0 && downloaded >= total) {
                last_emit = downloaded;
                let pct = downloaded
                    .saturating_mul(100)
                    .checked_div(total)
                    .map(|p| p.min(100) as u8)
                    .unwrap_or(0);
                let _ = app_prog.emit(
                    "update_download_progress",
                    UpdateDownloadProgress {
                        downloaded,
                        total,
                        percent: pct,
                    },
                );
            }
        }
        if let Err(e) = file.flush() {
            drop(file);
            let _ = std::fs::remove_file(&dest_dl);
            return Err(format!("Flush error: {e}"));
        }
        drop(file);

        let actual_hex = hex::encode(hasher.finalize());
        if let Some(c_url) = derived_checksum_url {
            match agent.get(&c_url).set("User-Agent", &ua).call() {
                Ok(c_resp) => {
                    let sums_text = c_resp.into_string().map_err(|e| {
                        let _ = std::fs::remove_file(&dest_dl);
                        format!("Failed to read SHA256SUMS.txt: {e}")
                    })?;
                    let Some(expected_hex) = parse_sha256_sums(&sums_text, &target_asset_name) else {
                        let _ = std::fs::remove_file(&dest_dl);
                        return Err(format!(
                            "Update verification failed: no SHA-256 entry found for {target_asset_name} in SHA256SUMS.txt."
                        ));
                    };
                    if !security::constant_time_eq(expected_hex.as_bytes(), actual_hex.as_bytes()) {
                        let _ = std::fs::remove_file(&dest_dl);
                        return Err(
                            "Update verification failed: SHA-256 checksum mismatch. The download was removed for your safety."
                                .to_string(),
                        );
                    }
                }
                Err(ureq::Error::Status(404, _)) => {
                    // Older releases may not publish SHA256SUMS.txt.
                }
                Err(e) => {
                    let _ = std::fs::remove_file(&dest_dl);
                    return Err(format!("Failed to fetch SHA256SUMS.txt for verification: {e}"));
                }
            }
        }

        let _ = app_prog.emit(
            "update_download_progress",
            UpdateDownloadProgress {
                downloaded,
                total: if total > 0 { total } else { downloaded },
                percent: 100,
            },
        );
        Ok(())
    })
    .await
    .map_err(|e| format!("Download task failed: {e}"))??;

    push_log(&state.logs, "info", format!("Launching verified installer: {}", dest.display()));
    std::process::Command::new(&dest)
        .spawn()
        .map_err(|e| format!("Failed to launch installer: {e}"))?;

    let app_exit = app.clone();
    std::thread::spawn(move || {
        std::thread::sleep(std::time::Duration::from_millis(450));
        EXPLICIT_QUIT.store(true, Ordering::SeqCst);
        app_exit.exit(0);
    });

    Ok(dest.to_string_lossy().to_string())
}

#[tauri::command]
fn open_external_url(url: String) -> Result<(), String> {
    let trimmed = url.trim();
    let allowed = trimmed.starts_with("https://")
        || trimmed.starts_with("http://")
        || trimmed == STORE_PDP_URI;
    if !allowed {
        return Err("Only http/https URLs or the Microsoft Store listing are allowed".to_string());
    }
    pc_settings::shell_execute_open(trimmed)
        .map_err(|e| format!("Failed to open URL: {e}"))
}

fn spawn_or_focus_face_studio(app: &AppHandle, _theme_mode: &str, _glass_tint: u8) -> Result<(), String> {
    if let Some(w) = app.get_webview_window("face-studio") {
        let _ = w.show();
        let _ = w.unminimize();
        let _ = w.set_focus();
        return Ok(());
    }
    WebviewWindowBuilder::new(
        app,
        "face-studio",
        WebviewUrl::App("face-studio/index.html".into()),
    )
    .title("Solenne Face Studio")
    .inner_size(1400.0, 860.0)
    .min_inner_size(1080.0, 680.0)
    .resizable(true)
    .maximizable(true)
    .decorations(true)
    .transparent(false)
    .shadow(true)
    .center()
    .build()
    .map_err(|e| format!("Failed to open Face Studio: {e}"))?;
    Ok(())
}

fn launch_face_studio(
    app: &AppHandle,
    bridge_token: &str,
    settings: &Arc<StdRwLock<PcSettings>>,
    logs: &Arc<StdRwLock<Vec<LogEntry>>>,
) -> Result<(), String> {
    // Prefer the standalone peak-optimized Rust Face Studio binary (0% idle RAM in Solenne PC).
    let mut candidates = Vec::<std::path::PathBuf>::new();
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            candidates.push(dir.join("bundle-resources").join("face-studio").join("solenne-face-studio.exe"));
            candidates.push(dir.join("resources").join("face-studio").join("solenne-face-studio.exe"));
            candidates.push(dir.join("solenne-face-studio.exe"));
            candidates.push(dir.join("face-studio").join("solenne-face-studio.exe"));
            // Dev layout: pc/target/{debug,release}/solenne-pc.exe -> ../../../face-studio/target/release/
            if let Some(root) = dir.parent().and_then(|p| p.parent()).and_then(|p| p.parent()) {
                candidates.push(
                    root.join("face-studio")
                        .join("target")
                        .join("release")
                        .join("solenne-face-studio.exe"),
                );
            }
        }
    }
    candidates.push(std::path::PathBuf::from(
        "face-studio/target/release/solenne-face-studio.exe",
    ));

    for bin in candidates {
        if bin.is_file() {
            use std::os::windows::process::CommandExt;
            if std::process::Command::new(&bin)
                .env("SOLENNE_BRIDGE_TOKEN", bridge_token)
                .creation_flags(0x0800_0000)
                .spawn()
                .is_ok()
            {
                push_log(
                    logs,
                    "info",
                    format!("Launched standalone Face Studio: {}", bin.display()),
                );
                return Ok(());
            }
        }
    }

    // Fallback to built-in Tauri window if standalone binary isn't present.
    let (theme, tint) = settings
        .read()
        .map(|g| (g.theme_mode.clone(), g.glass_tint))
        .unwrap_or_else(|_| ("blurred_glass".to_string(), 72));
    spawn_or_focus_face_studio(app, &theme, tint)
}

#[tauri::command]
async fn open_face_studio(app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    launch_face_studio(&app, &state.bridge_token, &state.settings, &state.logs)
}


fn custom_faces_path() -> std::path::PathBuf {
    SecurityState::data_dir().join("custom_faces.json")
}

fn read_custom_faces_vec() -> Vec<serde_json::Value> {
    let path = custom_faces_path();
    std::fs::read_to_string(&path)
        .ok()
        .and_then(|s| serde_json::from_str::<Vec<serde_json::Value>>(&s).ok())
        .unwrap_or_default()
}

fn write_custom_faces_vec(list: &[serde_json::Value]) -> Result<(), String> {
    let json = serde_json::to_string(list)
        .map_err(|e| format!("Failed to serialize custom faces: {e}"))?;
    security::atomic_write_bytes(&custom_faces_path(), json.as_bytes())
        .map_err(|e| format!("Failed to save custom faces: {e}"))
}

fn upsert_custom_face_on_disk(face_json: &str) -> Result<serde_json::Value, String> {
    let face: serde_json::Value =
        serde_json::from_str(face_json).map_err(|e| format!("Invalid face JSON: {e}"))?;
    let id = face
        .get("id")
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let mut list = read_custom_faces_vec();
    if !id.is_empty() {
        list.retain(|item| item.get("id").and_then(|v| v.as_str()) != Some(id.as_str()));
    }
    list.insert(0, face.clone());
    write_custom_faces_vec(&list)?;
    Ok(face)
}

fn delete_custom_face_on_disk(id: &str) -> Result<(), String> {
    let mut list = read_custom_faces_vec();
    list.retain(|item| item.get("id").and_then(|v| v.as_str()) != Some(id));
    write_custom_faces_vec(&list)
}

#[tauri::command]
fn list_custom_faces() -> Result<String, String> {
    let list = read_custom_faces_vec();
    serde_json::to_string(&list).map_err(|e| e.to_string())
}

/// Lightweight gallery list: strips multi-megabyte full-res background dataUrls/files
/// so opening the PC Faces tab stays instant while keeping thumbnails and metadata intact.
#[tauri::command]
fn list_custom_faces_meta() -> Result<String, String> {
    let mut list = read_custom_faces_vec();
    for item in &mut list {
        if let Some(bg) = item.get_mut("background").and_then(|v| v.as_object_mut()) {
            bg.remove("dataUrl");
            bg.remove("files");
        }
        if let Some(obj) = item.as_object_mut() {
            obj.insert("_metaOnly".to_string(), serde_json::Value::Bool(true));
        }
    }
    serde_json::to_string(&list).map_err(|e| e.to_string())
}

/// Loads full custom face payloads only for the selected IDs right before pushing to phone.
#[tauri::command]
fn get_custom_faces_by_ids(ids: Vec<String>) -> Result<String, String> {
    let wanted: std::collections::HashSet<String> = ids.into_iter().collect();
    let list: Vec<serde_json::Value> = read_custom_faces_vec()
        .into_iter()
        .filter(|item| {
            item.get("id")
                .and_then(|v| v.as_str())
                .map(|id| wanted.contains(id))
                .unwrap_or(false)
        })
        .collect();
    serde_json::to_string(&list).map_err(|e| e.to_string())
}

#[tauri::command]
fn save_custom_face(app: AppHandle, face_json: String) -> Result<(), String> {
    let _ = upsert_custom_face_on_disk(&face_json)?;
    let _ = app.emit("custom-faces-updated", serde_json::json!({}));
    Ok(())
}

#[tauri::command]
fn delete_custom_face(app: AppHandle, id: String) -> Result<(), String> {
    delete_custom_face_on_disk(&id)?;
    let _ = app.emit("custom-faces-updated", serde_json::json!({}));
    Ok(())
}

fn broadcast_faces_payload(
    app: &AppHandle,
    broadcast_tx: &broadcast::Sender<ServerMessage>,
    logs: &Arc<StdRwLock<Vec<LogEntry>>>,
    faces_json: &str,
) -> usize {
    let dir = SecurityState::data_dir();
    let _ = security::atomic_write_bytes(&dir.join("faces_deck.json"), faces_json.as_bytes());
    let count = serde_json::from_str::<Vec<serde_json::Value>>(faces_json)
        .map(|v| v.len())
        .unwrap_or(0);
    let msgs = crate::protocol::build_faces_deck_messages(faces_json);
    let total = msgs.len().max(1);
    let mut receivers = 0usize;
    for (idx, msg) in msgs.into_iter().enumerate() {
        receivers = receivers.max(broadcast_tx.send(msg).unwrap_or(0));
        let current = idx + 1;
        let pct = ((current * 100) / total).min(100);
        let stage = if current == total {
            format!("Finalizing {count} face(s)…")
        } else {
            format!("Sending chunk {current} / {total}…")
        };
        let _ = app.emit(
            "faces-push-progress",
            serde_json::json!({
                "current": current,
                "total": total,
                "pct": pct,
                "stage": stage
            }),
        );
    }
    push_log(
        logs,
        "info",
        format!("Pushed {count} face preset(s) to {receivers} connected phone(s)"),
    );
    receivers
}

fn is_allowed_bridge_origin(origin: &str) -> bool {
    let lo = origin.trim().to_ascii_lowercase();
    if lo.is_empty() || lo == "null" {
        return false;
    }
    if lo == "tauri://localhost"
        || lo == "https://tauri.localhost"
        || lo == "http://tauri.localhost"
        || lo == "http://localhost"
        || lo == "http://127.0.0.1"
    {
        return true;
    }
    for prefix in ["http://localhost:", "http://127.0.0.1:"] {
        if let Some(port_str) = lo.strip_prefix(prefix) {
            return !port_str.is_empty()
                && port_str.len() <= 5
                && port_str.bytes().all(|b| b.is_ascii_digit())
                && port_str.parse::<u16>().is_ok_and(|p| p > 0);
        }
    }
    false
}

async fn write_bridge_response(
    stream: &mut tokio::net::TcpStream,
    status: &str,
    body: &str,
    allow_origin: Option<&str>,
) {
    use tokio::io::AsyncWriteExt;
    let cors = match allow_origin {
        Some(origin) => format!(
            "Access-Control-Allow-Origin: {origin}\r\nVary: Origin\r\nAccess-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type, X-Solenne-Token\r\n"
        ),
        None => String::new(),
    };
    let resp = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json\r\n{cors}Content-Length: {}\r\nConnection: close\r\n\r\n{}",
        body.len(),
        body
    );
    let _ = stream.write_all(resp.as_bytes()).await;
    let _ = stream.flush().await;
    let _ = stream.shutdown().await;
}

async fn handle_bridge_connection<F>(
    mut stream: tokio::net::TcpStream,
    expected_token: &str,
    on_push_face: F,
    on_faces_updated: Arc<dyn Fn() + Send + Sync>,
) where
    F: Fn(&str) -> usize + Send + Sync,
{
    use tokio::io::AsyncReadExt;

    let mut hdr_buf = Vec::<u8>::with_capacity(4096);
    let mut tmp = [0u8; 4096];
    let mut header_end: Option<usize> = None;

    let hdr_read = tokio::time::timeout(std::time::Duration::from_secs(10), async {
        loop {
            let n = match stream.read(&mut tmp).await {
                Ok(0) | Err(_) => return Err("closed"),
                Ok(n) => n,
            };
            let remaining_hdr = BRIDGE_MAX_HEADER_BYTES.saturating_sub(hdr_buf.len());
            if n > remaining_hdr {
                return Err("header_too_large");
            }
            hdr_buf.extend_from_slice(&tmp[..n]);
            if let Some(pos) = hdr_buf.windows(4).position(|w| w == *b"\r\n\r\n") {
                header_end = Some(pos + 4);
                return Ok(());
            }
            if hdr_buf.len() >= BRIDGE_MAX_HEADER_BYTES {
                return Err("header_too_large");
            }
        }
    })
    .await;

    match hdr_read {
        Ok(Ok(())) => {}
        Ok(Err("header_too_large")) => {
            write_bridge_response(
                &mut stream,
                "431 Request Header Fields Too Large",
                r#"{"error":"headers too large"}"#,
                None,
            )
            .await;
            return;
        }
        _ => return,
    }

    let Some(he) = header_end else { return; };
    let hdr_str = String::from_utf8_lossy(&hdr_buf[..he - 4]);

    let mut origin_hdr: Option<String> = None;
    let mut token_hdr: Option<String> = None;
    let mut content_len: Option<usize> = None;
    for line in hdr_str.lines().skip(1) {
        let Some((k, v)) = line.split_once(':') else {
            continue;
        };
        let key = k.trim();
        let val = v.trim();
        if key.eq_ignore_ascii_case("origin") {
            origin_hdr = Some(val.to_string());
        } else if key.eq_ignore_ascii_case("x-solenne-token") {
            token_hdr = Some(val.to_string());
        } else if key.eq_ignore_ascii_case("transfer-encoding") {
            write_bridge_response(
                &mut stream,
                "400 Bad Request",
                r#"{"error":"transfer-encoding not supported"}"#,
                None,
            )
            .await;
            return;
        } else if key.eq_ignore_ascii_case("content-length") {
            if val.is_empty() || !val.bytes().all(|b| b.is_ascii_digit()) {
                write_bridge_response(
                    &mut stream,
                    "400 Bad Request",
                    r#"{"error":"invalid content-length"}"#,
                    None,
                )
                .await;
                return;
            }
            let parsed_u128 = val.parse::<u128>().unwrap_or(u128::MAX);
            if parsed_u128 > BRIDGE_MAX_BODY_BYTES as u128 {
                write_bridge_response(
                    &mut stream,
                    "413 Payload Too Large",
                    r#"{"error":"payload too large"}"#,
                    None,
                )
                .await;
                return;
            }
            let parsed = parsed_u128 as usize;
            if let Some(prev) = content_len {
                if prev != parsed {
                    write_bridge_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"conflicting content-length"}"#,
                        None,
                    )
                    .await;
                    return;
                }
            } else {
                content_len = Some(parsed);
            }
        }
    }

    let allow_origin = match origin_hdr.as_deref() {
        None => None,
        Some(o) if is_allowed_bridge_origin(o) => Some(o),
        Some(_) => {
            write_bridge_response(
                &mut stream,
                "403 Forbidden",
                r#"{"error":"forbidden origin"}"#,
                None,
            )
            .await;
            return;
        }
    };

    let mut req_line = hdr_str.lines().next().unwrap_or("").split_whitespace();
    let method = req_line.next().unwrap_or("");
    let raw_path = req_line.next().unwrap_or("/");
    let path = raw_path.split('?').next().unwrap_or("/");

    if method == "OPTIONS" {
        write_bridge_response(&mut stream, "204 No Content", "", allow_origin).await;
        return;
    }

    let token_valid = !expected_token.is_empty()
        && token_hdr
            .as_deref()
            .is_some_and(|t| security::constant_time_eq(t.as_bytes(), expected_token.as_bytes()));
    if !token_valid {
        write_bridge_response(
            &mut stream,
            "401 Unauthorized",
            r#"{"error":"unauthorized"}"#,
            allow_origin,
        )
        .await;
        return;
    }

    let expected_len = content_len.unwrap_or(0);
    let mut body_bytes = Vec::<u8>::new();
    let initial_body = &hdr_buf[he..];
    if initial_body.len() > BRIDGE_MAX_BODY_BYTES {
        write_bridge_response(
            &mut stream,
            "413 Payload Too Large",
            r#"{"error":"payload too large"}"#,
            allow_origin,
        )
        .await;
        return;
    }
    let copy_len = initial_body.len().min(expected_len);
    body_bytes.extend_from_slice(&initial_body[..copy_len]);

    if body_bytes.len() < expected_len {
        let mut chunk = [0u8; 8192];
        let body_read = tokio::time::timeout(std::time::Duration::from_secs(15), async {
            while body_bytes.len() < expected_len {
                let remaining = expected_len - body_bytes.len();
                let to_read = remaining.min(chunk.len());
                let n = match stream.read(&mut chunk[..to_read]).await {
                    Ok(0) => return Err("incomplete"),
                    Err(_) => return Err("read_error"),
                    Ok(n) => n,
                };
                if body_bytes.len() + n > BRIDGE_MAX_BODY_BYTES {
                    return Err("too_large");
                }
                body_bytes.extend_from_slice(&chunk[..n]);
            }
            Ok(())
        })
        .await;

        match body_read {
            Ok(Ok(())) => {}
            Ok(Err("too_large")) => {
                write_bridge_response(
                    &mut stream,
                    "413 Payload Too Large",
                    r#"{"error":"payload too large"}"#,
                    allow_origin,
                )
                .await;
                return;
            }
            _ => {
                write_bridge_response(
                    &mut stream,
                    "400 Bad Request",
                    r#"{"error":"incomplete request body"}"#,
                    allow_origin,
                )
                .await;
                return;
            }
        }
    }

    let body_str = String::from_utf8_lossy(&body_bytes);
    let (status, resp_body) = match (method, path) {
        ("GET", "/api/custom-faces") => {
            let list = read_custom_faces_vec();
            (
                "200 OK",
                serde_json::to_string(&list).unwrap_or_else(|_| "[]".into()),
            )
        }
        ("POST", "/api/custom-faces") => match upsert_custom_face_on_disk(&body_str) {
            Ok(_) => {
                on_faces_updated();
                ("200 OK", r#"{"ok":true}"#.to_string())
            }
            Err(e) => (
                "400 Bad Request",
                serde_json::json!({"ok": false, "error": e}).to_string(),
            ),
        },
        ("POST", "/api/push-face") => match upsert_custom_face_on_disk(&body_str) {
            Ok(face) => {
                on_faces_updated();
                let arr_json =
                    serde_json::to_string(&vec![face]).unwrap_or_else(|_| "[]".into());
                let receivers = on_push_face(&arr_json);
                (
                    "200 OK",
                    serde_json::json!({"ok": true, "receivers": receivers}).to_string(),
                )
            }
            Err(e) => (
                "400 Bad Request",
                serde_json::json!({"ok": false, "error": e}).to_string(),
            ),
        },
        ("DELETE", p) if p.starts_with("/api/custom-faces/") => {
            let id = p.trim_start_matches("/api/custom-faces/");
            match delete_custom_face_on_disk(id) {
                Ok(_) => {
                    on_faces_updated();
                    ("200 OK", r#"{"ok":true}"#.to_string())
                }
                Err(e) => (
                    "500 Internal Server Error",
                    serde_json::json!({"ok": false, "error": e}).to_string(),
                ),
            }
        }
        _ => ("404 Not Found", r#"{"error":"not found"}"#.to_string()),
    };

    write_bridge_response(&mut stream, status, &resp_body, allow_origin).await;
}

fn spawn_face_studio_bridge(
    app: AppHandle,
    bridge_token: String,
    broadcast_tx: broadcast::Sender<ServerMessage>,
    logs: Arc<StdRwLock<Vec<LogEntry>>>,
) {
    tauri::async_runtime::spawn(async move {
        let listener = match tokio::net::TcpListener::bind("127.0.0.1:9444").await {
            Ok(l) => {
                push_log(&logs, "info", "Face Studio bridge listening on http://127.0.0.1:9444");
                l
            }
            Err(e) => {
                push_log(&logs, "warn", format!("Face Studio bridge could not bind :9444: {e}"));
                return;
            }
        };
        let token_arc = Arc::new(bridge_token);
        loop {
            let Ok((stream, _)) = listener.accept().await else {
                continue;
            };
            let app_c = app.clone();
            let app_u = app.clone();
            let bcast_c = broadcast_tx.clone();
            let logs_c = logs.clone();
            let tok_c = token_arc.clone();
            tauri::async_runtime::spawn(async move {
                let on_updated: Arc<dyn Fn() + Send + Sync> = Arc::new(move || {
                    let _ = app_u.emit("custom-faces-updated", serde_json::json!({}));
                });
                handle_bridge_connection(
                    stream,
                    &tok_c,
                    |arr_json| broadcast_faces_payload(&app_c, &bcast_c, &logs_c, arr_json),
                    on_updated,
                )
                .await;
            });
        }
    });
}

#[tauri::command]
async fn push_faces_to_phone(app: AppHandle, state: State<'_, AppState>, faces_json: String) -> Result<usize, String> {
    Ok(broadcast_faces_payload(&app, &state.broadcast_tx, &state.logs, &faces_json))
}

fn main() {
    let (sec_state, tls_config) = match SecurityState::load_or_init() {
        Ok(pair) => pair,
        Err(e) => {
            eprintln!("[Solenne] Failed to initialize TLS/Security: {e}");
            return;
        }
    };
    let cert_fp = sec_state.cert_fp.clone();
    let mdns_daemon = start_mdns(&cert_fp);

    let security = Arc::new(Mutex::new(sec_state));
    let snapshot = Arc::new(RwLock::new(MediaSnapshot::default()));
    let connected = Arc::new(RwLock::new(Vec::<ConnectedDevice>::new()));
    let sharing_paused = Arc::new(AtomicBool::new(false));
    let mic_muted = Arc::new(AtomicBool::new(false));
    let sleep_timer_end_epoch = Arc::new(AtomicU64::new(0));
    let sleep_timer_notify = Arc::new(Notify::new());
    let has_client = Arc::new(AtomicBool::new(false));
    let client_wake = Arc::new(Notify::new());
    let loaded_settings = PcSettings::load();
    let media_filter = Arc::new(StdRwLock::new(MediaFilterConfig {
        pinned_source: loaded_settings.media_source_mode.clone(),
        ignored_apps: loaded_settings.ignored_apps.clone(),
    }));
    let settings = Arc::new(StdRwLock::new(loaded_settings.clone()));
    let usb_status = Arc::new(StdRwLock::new(String::from("Idle")));
    let firewall_status = Arc::new(StdRwLock::new(String::from("Not checked")));
    let runtime_status = RuntimeStatus {
        server_error: Arc::new(StdRwLock::new(None)),
        hotkey_warnings: Arc::new(StdRwLock::new(Vec::new())),
        is_store_msix: is_packaged_msix(),
    };
    let bridge_token = generate_bridge_token();
    let local_lyrics = Arc::new(StdRwLock::new(LocalLyricsIndex::default()));
    let resource_usage = Arc::new(StdRwLock::new(ResourceUsage::default()));
    let weather = Arc::new(StdRwLock::new(WeatherData::default()));
    let logs = Arc::new(StdRwLock::new(Vec::<LogEntry>::new()));
    push_log(&logs, "info", format!("Solenne PC v{} started", env!("CARGO_PKG_VERSION")));

    let (event_tx, mut event_rx) = mpsc::unbounded_channel::<ServerMessage>();
    let (broadcast_tx, _) = broadcast::channel::<ServerMessage>(64);
    let (media_cmd_tx, media_cmd_rx) = mpsc::unbounded_channel::<MediaCommand>();
    let (deck_cmd_tx, mut deck_cmd_rx) = mpsc::unbounded_channel::<PhoneDeckCommand>();

    let app_result = tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| {
            if let Some(st) = app.try_state::<AppState>() {
                let _ = spawn_or_show_main_window(app, &st.settings);
            }
        }))
        .setup(move |app| {
            let app_handle = app.handle().clone();

            // Zero-flash startup: when start_hidden is enabled, NEVER create or show the main window.
            // The app boots silently into the <15 MB tray daemon with zero GUI flash.
            if !loaded_settings.start_hidden {
                let _ = spawn_or_show_main_window(&app_handle, &settings);
            }

            // Rich Native Windows System Tray Menu
            let status_item = MenuItem::with_id(app, "status", "○ Disconnected", false, None::<&str>)?;
            let sep1 = PredefinedMenuItem::separator(app)?;
            let show_item = MenuItem::with_id(app, "show", "Open Solenne", true, None::<&str>)?;
            let studio_item = MenuItem::with_id(app, "face_studio", "Face Studio", true, None::<&str>)?;
            let pair_item = MenuItem::with_id(app, "pair", "Pair Device", true, None::<&str>)?;
            let prof_music = CheckMenuItem::with_id(app, "prof_music", "Music", true, loaded_settings.active_profile == "Music", None::<&str>)?;
            let prof_study = CheckMenuItem::with_id(app, "prof_study", "Study", true, loaded_settings.active_profile == "Study", None::<&str>)?;
            let prof_gaming = CheckMenuItem::with_id(app, "prof_gaming", "Gaming", true, loaded_settings.active_profile == "Gaming", None::<&str>)?;
            let profile_submenu = Submenu::with_items(app, "Switch Profile", true, &[&prof_music, &prof_study, &prof_gaming])?;
            let pause_item = MenuItem::with_id(app, "pause", "Pause Sharing", true, None::<&str>)?;
            let sep2 = PredefinedMenuItem::separator(app)?;
            let quit_item = MenuItem::with_id(app, "quit", "Quit Solenne", true, None::<&str>)?;
            let tray_menu = Menu::with_items(
                app,
                &[&status_item, &sep1, &show_item, &studio_item, &pair_item, &profile_submenu, &pause_item, &sep2, &quit_item],
            )?;

            let tray_handles = Arc::new(TrayHandles {
                status_item,
                pause_item,
                prof_music,
                prof_study,
                prof_gaming,
            });

            let notify_ui: Arc<dyn Fn() + Send + Sync> = {
                let app_c = app_handle.clone();
                let sec_c = security.clone();
                let snap_c = snapshot.clone();
                let conn_c = connected.clone();
                let pause_c = sharing_paused.clone();
                let mic_c = mic_muted.clone();
                let sleep_c = sleep_timer_end_epoch.clone();
                let set_c = settings.clone();
                let ustat_c = usb_status.clone();
                let fw_c = firewall_status.clone();
                let rt_c = runtime_status.clone();
                let lyr_c = local_lyrics.clone();
                let res_c = resource_usage.clone();
                let w_c = weather.clone();
                let logs_c = logs.clone();
                let tray_c = tray_handles.clone();
                Arc::new(move || {
                    emit_state_async(
                        app_c.clone(), sec_c.clone(), snap_c.clone(), conn_c.clone(),
                        pause_c.clone(), mic_c.clone(), sleep_c.clone(), set_c.clone(),
                        ustat_c.clone(), fw_c.clone(), rt_c.clone(), lyr_c.clone(),
                        res_c.clone(), w_c.clone(), logs_c.clone(), tray_c.clone(),
                    );
                })
            };

            let audio_is_active: Arc<dyn Fn() -> bool + Send + Sync> = {
                let app_a = app_handle.clone();
                let client_a = has_client.clone();
                Arc::new(move || {
                    client_a.load(Ordering::Relaxed) || app_a.get_webview_window("main").is_some()
                })
            };
            let audio_cmd_tx = spawn_audio_thread(
                event_tx.clone(),
                mic_muted.clone(),
                notify_ui.clone(),
                audio_is_active,
            );
            obs_sync::spawn_obs_sync_task(has_client.clone(), client_wake.clone());

            let sec_tray = security.clone();
            let set_tray = settings.clone();
            let pause_tray = sharing_paused.clone();
            let logs_tray = logs.clone();
            let notify_tray = notify_ui.clone();
            let bridge_tok_tray = bridge_token.clone();

            let mut tray_builder = TrayIconBuilder::new()
                .menu(&tray_menu)
                .show_menu_on_left_click(false)
                .tooltip("Solenne PC")
                .on_menu_event(move |app, event| match event.id.as_ref() {
                    "show" => {
                        let _ = spawn_or_show_main_window(app, &set_tray);
                    }
                    "face_studio" => {
                        let _ = launch_face_studio(app, &bridge_tok_tray, &set_tray, &logs_tray);
                    }
                    "pair" => {
                        let sec_c = sec_tray.clone();
                        let logs_c = logs_tray.clone();
                        let notify_c = notify_tray.clone();
                        let app_c = app.clone();
                        tauri::async_runtime::spawn(async move {
                            { let mut s = sec_c.lock().await; let _ = s.generate_pairing_code(); }
                            push_log(&logs_c, "info", "Generated pairing code from tray");
                            notify_c();
                            let _ = app_c.emit("solenne://navigate", "devices");
                        });
                        let _ = spawn_or_show_main_window(app, &set_tray);
                    }
                    "prof_music" | "prof_study" | "prof_gaming" => {
                        let next_prof = match event.id.as_ref() {
                            "prof_study" => "Study",
                            "prof_gaming" => "Gaming",
                            _ => "Music",
                        };
                        if let Ok(mut g) = set_tray.write() {
                            g.active_profile = next_prof.to_string();
                            g.save();
                        }
                        push_log(&logs_tray, "info", format!("Switched profile to {next_prof} (tray)"));
                        notify_tray();
                    }
                    "pause" => {
                        let next = !pause_tray.load(Ordering::Relaxed);
                        pause_tray.store(next, Ordering::Relaxed);
                        push_log(&logs_tray, "info", if next { "Paused sharing (tray)" } else { "Resumed sharing (tray)" });
                        notify_tray();
                    }
                    "quit" => {
                        EXPLICIT_QUIT.store(true, Ordering::SeqCst);
                        app.exit(0);
                    }
                    _ => {}
                })
                .on_tray_icon_event({
                    let set_click = settings.clone();
                    move |tray, event| {
                        if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = event {
                            let app = tray.app_handle();
                            if app.get_webview_window("main").is_some() {
                                destroy_main_window_to_tray(app);
                            } else {
                                let _ = spawn_or_show_main_window(app, &set_click);
                            }
                        }
                    }
                });

            if let Some(icon) = app.default_window_icon().cloned() {
                tray_builder = tray_builder.icon(icon);
            }
            let _tray = tray_builder.build(app)?;

            // Background startup scan of local music folders
            {
                let idx_boot = local_lyrics.clone();
                let folders_boot = loaded_settings.music_folders.clone();
                let logs_boot = logs.clone();
                let notify_boot = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    let count = tokio::task::spawn_blocking(move || {
                        idx_boot.write().map(|mut g| g.rebuild(&folders_boot)).unwrap_or(0)
                    })
                    .await
                    .unwrap_or(0);
                    push_log(&logs_boot, "info", format!("Indexed {count} local audio/LRC files"));
                    notify_boot();
                });
            }

            // Sleep timer watchdog (0 wakeups/sec when inactive; wakes immediately on arming)
            {
                let sleep_watch = sleep_timer_end_epoch.clone();
                let sleep_notify = sleep_timer_notify.clone();
                let snap_watch = snapshot.clone();
                let media_watch = media_cmd_tx.clone();
                let logs_watch = logs.clone();
                let notify_watch = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    loop {
                        let end_ts = sleep_watch.load(Ordering::Relaxed);
                        if end_ts == 0 {
                            sleep_notify.notified().await;
                            continue;
                        }
                        let now = now_unix_secs();
                        if now >= end_ts {
                            sleep_watch.store(0, Ordering::Relaxed);
                            let playing = matches!(
                                &snap_watch.read().await.playback,
                                Some(ServerMessage::Playback { state, .. }) if state == "playing"
                            );
                            if playing {
                                let _ = media_watch.send(MediaCommand::PlayPause);
                            }
                            push_log(&logs_watch, "info", "Sleep timer finished — paused playback");
                            notify_watch();
                            continue;
                        }
                        let sleep_dur = std::time::Duration::from_secs((end_ts - now).min(60));
                        tokio::select! {
                            _ = tokio::time::sleep(sleep_dur) => {}
                            _ = sleep_notify.notified() => {}
                        }
                    }
                });
            }

            // 2.5s Live PC System Telemetry Sampler (lazy init + 0 wakeups/sec when no phone is connected)
            {
                let snap_tel = snapshot.clone();
                let bcast_tel = broadcast_tx.clone();
                let logs_tel = logs.clone();
                let set_tel = settings.clone();
                let conn_tel = connected.clone();
                let wake_tel = client_wake.clone();
                tauri::async_runtime::spawn(async move {
                    let mut collector: Option<system_telemetry::FullTelemetryCollector> = None;
                    let mut last_windows: Vec<protocol::WindowItem> = Vec::new();
                    let mut clip_history: Vec<ClipboardEntry> = Vec::new();
                    let mut last_notif_items: Vec<NotificationItem> = Vec::new();
                    let mut tick: u64 = 0;
                    let mut interval = tokio::time::interval(std::time::Duration::from_millis(2500));
                    interval.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);
                    loop {
                        if conn_tel.read().await.is_empty() {
                            // Zero-CPU idle: park completely until a phone connects (no eager PowerShell spawns on tray boot).
                            wake_tel.notified().await;
                            continue;
                        }
                        interval.tick().await;
                        if conn_tel.read().await.is_empty() {
                            continue;
                        }
                        tick = tick.wrapping_add(1);

                        if collector.is_none() {
                            collector = tokio::task::spawn_blocking(system_telemetry::FullTelemetryCollector::new)
                                .await
                                .ok();
                        }

                        // Sample CPU/GPU/RAM/Net/Drives/Monitors on blocking pool
                        if let Some(mut col) = collector.take() {
                            let (col_back, stats_msg) = tokio::task::spawn_blocking(move || {
                                let msg = col.sample_message();
                                (col, msg)
                            })
                            .await
                            .unwrap_or_else(|_| (system_telemetry::FullTelemetryCollector::new(), ServerMessage::Pong { client_ts_ms: 0, server_ts_ms: 0 }));
                            collector = Some(col_back);
                            if matches!(stats_msg, ServerMessage::SystemStats { .. }) {
                                snap_tel.write().await.system_stats = Some(stats_msg.clone());
                                let _ = bcast_tel.send(stats_msg);
                            }
                        }

                        // Every 4s: refresh open windows + opt-in clipboard + notification feed
                        if tick % 2 == 1 {
                            let clip_sync_enabled = set_tel
                                .read()
                                .map(|g| g.clipboard_sync_enabled)
                                .unwrap_or(false);
                            if !clip_sync_enabled && !clip_history.is_empty() {
                                clip_history.clear();
                            }
                            let (wins, clip_opt) = tokio::task::spawn_blocking(move || {
                                (
                                    system_telemetry::list_open_windows(),
                                    if clip_sync_enabled {
                                        system_telemetry::read_pc_clipboard_text()
                                    } else {
                                        None
                                    },
                                )
                            })
                            .await
                            .unwrap_or_default();

                            if wins != last_windows {
                                last_windows = wins.clone();
                                let msg = ServerMessage::WindowsList { windows: wins };
                                snap_tel.write().await.windows_list = Some(msg.clone());
                                let _ = bcast_tel.send(msg);
                            }

                            if clip_sync_enabled {
                                if let Some(txt) = clip_opt {
                                    if system_telemetry::push_clipboard_history(&mut clip_history, txt) {
                                        let msg = ServerMessage::ClipboardSync {
                                            items: clip_history.clone(),
                                        };
                                        snap_tel.write().await.clipboard_sync = Some(msg.clone());
                                        let _ = bcast_tel.send(msg);
                                    }
                                }
                            }

                            let notif_items: Vec<NotificationItem> = logs_tel
                                .read()
                                .map(|g| {
                                    g.iter()
                                        .rev()
                                        .take(15)
                                        .map(|e| NotificationItem {
                                            title: if e.level == "warn" {
                                                "Warning".into()
                                            } else {
                                                "Solenne PC".into()
                                            },
                                            body: e.message.clone(),
                                            ts_ms: e.ts_ms,
                                            level: e.level.clone(),
                                        })
                                        .collect()
                                })
                                .unwrap_or_default();
                            if notif_items != last_notif_items || tick == 1 {
                                last_notif_items = notif_items.clone();
                                let msg = ServerMessage::NotificationFeed { items: notif_items };
                                snap_tel.write().await.notification_feed = Some(msg.clone());
                                let _ = bcast_tel.send(msg);
                            }
                        }
                    }
                });
            }

            // Live App Resource Usage Sampler (pauses completely when closed to tray for ~0% idle CPU)
            {
                let res_m = resource_usage.clone();
                let app_m = app_handle.clone();
                std::thread::spawn(move || {
                    let mut sampler = ProcessMetricsSampler::new();
                    loop {
                        if app_m.get_webview_window("main").is_none() {
                            std::thread::sleep(std::time::Duration::from_secs(3));
                            continue;
                        }
                        std::thread::sleep(std::time::Duration::from_secs(2));
                        if app_m.get_webview_window("main").is_none() {
                            continue;
                        }
                        let usage = sampler.sample();
                        if let Ok(mut g) = res_m.write() {
                            *g = usage.clone();
                        }
                        let _ = app_m.emit("solenne://metrics", usage);
                    }
                });
            }

            // Seed initial Deck & Clock/Weather snapshot + startup live weather fetch
            {
                let snap_seed = snapshot.clone();
                let set_seed = settings.clone();
                let w_boot = weather.clone();
                let bcast_boot = broadcast_tx.clone();
                let city_boot = loaded_settings.weather_city.clone();
                let notify_w = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    let deck_msg = set_seed.read().ok().map(|cur_s| build_deck_sync_msg(&cur_s));
                    if let Some(deck_msg) = deck_msg {
                        snap_seed.write().await.deck_sync = Some(deck_msg);
                    }
                    let fetched = tokio::task::spawn_blocking(move || fetch_weather(&city_boot))
                        .await
                        .unwrap_or_default();
                    if let Ok(mut g) = w_boot.write() {
                        *g = fetched.clone();
                    }
                    let cw_msg = set_seed.read().ok().map(|cur_s| build_clock_weather_msg(&cur_s, &fetched));
                    if let Some(cw_msg) = cw_msg {
                        snap_seed.write().await.clock_weather = Some(cw_msg.clone());
                        let _ = bcast_boot.send(cw_msg);
                    }
                    notify_w();
                });
            }

            // Phone Touch Deck command executor
            {
                let set_deck = settings.clone();
                let audio_deck = audio_cmd_tx.clone();
                let logs_deck = logs.clone();
                let snap_deck = snapshot.clone();
                let bcast_deck = broadcast_tx.clone();
                let notify_deck = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    while let Some(cmd) = deck_cmd_rx.recv().await {
                        match cmd {
                            PhoneDeckCommand::Trigger { button_id, confirmed, new_window } => {
                                let cur = set_deck.read().map(|g| g.clone()).unwrap_or_default();
                                if let Err(err) = execute_deck_action_core(
                                    &button_id,
                                    confirmed,
                                    new_window,
                                    &cur,
                                    audio_deck.clone(),
                                    &logs_deck,
                                )
                                .await
                                {
                                    push_log(&logs_deck, "warn", format!("Phone Deck: {err}"));
                                }
                                notify_deck();
                            }
                            PhoneDeckCommand::SetProfile(profile) => {
                                let clean = profile.trim().to_string();
                                if !clean.is_empty() {
                                    let deck_msg = if let Ok(mut g) = set_deck.write() {
                                        g.active_profile = clean.clone();
                                        g.save();
                                        Some(build_deck_sync_msg(&g))
                                    } else {
                                        None
                                    };
                                    if let Some(msg) = deck_msg {
                                        snap_deck.write().await.deck_sync = Some(msg.clone());
                                        let _ = bcast_deck.send(msg);
                                    }
                                    if let Some(ac_msg) = auto_context::notify_manual_profile_selected(&clean) {
                                        let _ = bcast_deck.send(ac_msg);
                                    }
                                    push_log(&logs_deck, "info", format!("Phone switched active profile to {clean}"));
                                    notify_deck();
                                }
                            }
                            PhoneDeckCommand::SetAutoContextEnabled(enabled) => {
                                let msg = auto_context::set_enabled(enabled);
                                let _ = bcast_deck.send(msg);
                                push_log(
                                    &logs_deck,
                                    "info",
                                    format!("Auto-Context {}", if enabled { "enabled" } else { "paused" }),
                                );
                                notify_deck();
                            }
                            PhoneDeckCommand::ResumeAutoContext => {
                                if let Some(msg) = auto_context::resume_auto() {
                                    let _ = bcast_deck.send(msg);
                                }
                                notify_deck();
                            }
                        }
                    }
                });
            }

            // Auto-Context Engine (250ms native Win32 foreground app watcher; 0 wakeups/sec when disconnected)
            {
                let set_ac = settings.clone();
                let snap_ac = snapshot.clone();
                let conn_ac = connected.clone();
                let wake_ac = client_wake.clone();
                let bcast_ac = broadcast_tx.clone();
                let logs_ac = logs.clone();
                let notify_ac = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    let mut interval = tokio::time::interval(std::time::Duration::from_millis(250));
                    interval.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);
                    let mut engine = Some(auto_context::AutoContextEngine::new());
                    loop {
                        if conn_ac.read().await.is_empty() {
                            wake_ac.notified().await;
                            continue;
                        }
                        interval.tick().await;
                        if conn_ac.read().await.is_empty() {
                            continue;
                        }
                        let (cur_prof, profiles) = set_ac
                            .read()
                            .map(|g| (g.active_profile.clone(), g.deck_profiles.clone()))
                            .unwrap_or_else(|_| ("Music".into(), Vec::new()));
                        if profiles.is_empty() {
                            continue;
                        }
                        if let Some(mut eng) = engine.take() {
                            let (eng_back, decision) = tokio::task::spawn_blocking(move || {
                                let dec = eng.tick(&cur_prof, &profiles);
                                (eng, dec)
                            })
                            .await
                            .unwrap_or_else(|_| (auto_context::AutoContextEngine::new(), None));
                            engine = Some(eng_back);

                            if let Some(dec) = decision {
                                if let Some(next_prof) = dec.profile_to_switch {
                                    // Update live active profile in memory (avoid SSD disk-write spam on Alt+Tab)
                                    let deck_msg = if let Ok(mut g) = set_ac.write() {
                                        g.active_profile = next_prof.clone();
                                        Some(build_deck_sync_msg(&g))
                                    } else {
                                        None
                                    };
                                    if let Some(msg) = deck_msg {
                                        snap_ac.write().await.deck_sync = Some(msg.clone());
                                        let _ = bcast_ac.send(msg);
                                    }
                                    push_log(&logs_ac, "info", format!("Auto-Context switched profile to {next_prof}"));
                                    notify_ac();
                                }
                                let _ = bcast_ac.send(dec.state_msg);
                            }
                        }
                    }
                });
            }

            // Optional USB ADB Auto-Bridge loop
            {
                let fw_init = firewall_status.clone();
                let notify_fw = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    if let Ok(status) = tokio::task::spawn_blocking(|| check_windows_firewall(WS_PORT)).await {
                        if let Ok(mut g) = fw_init.write() {
                            *g = status;
                        }
                        notify_fw();
                    }
                });
            }

            {
                let set_usb = settings.clone();
                let conn_usb = connected.clone();
                let ustat_usb = usb_status.clone();
                let notify_usb = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    let mut adb_missing_backoff = false;
                    loop {
                        let wait_secs = if adb_missing_backoff { 60 } else { 10 };
                        tokio::time::sleep(std::time::Duration::from_secs(wait_secs)).await;
                        // Skip spawning adb.exe if a phone is already connected via USB
                        if conn_usb.read().await.iter().any(|d| d.connection_type.eq_ignore_ascii_case("usb")) {
                            adb_missing_backoff = false;
                            continue;
                        }
                        let (enabled, adb_bin) = set_usb
                            .read()
                            .map(|g| (g.usb_auto_bridge, g.adb_path.clone()))
                            .unwrap_or((false, "adb".into()));
                        if !enabled {
                            continue;
                        }
                        let res = tokio::task::spawn_blocking(move || run_adb_reverse(&adb_bin, WS_PORT))
                            .await
                            .ok();
                        match res {
                            Some(Ok(msg)) => {
                                adb_missing_backoff = false;
                                let mut changed = false;
                                if let Ok(mut g) = ustat_usb.write() {
                                    if *g != msg {
                                        *g = msg;
                                        changed = true;
                                    }
                                }
                                if changed {
                                    notify_usb();
                                }
                            }
                            Some(Err(err)) => {
                                adb_missing_backoff = err.starts_with("ADB not found");
                            }
                            None => {}
                        }
                    }
                });
            }

            // Native Windows Global Hotkeys (Open Window, Pair Device, Pause Sharing)
            let hotkey_ctrl = {
                let app_hk = app_handle.clone();
                let set_hk = settings.clone();
                let sec_hk = security.clone();
                let pause_hk = sharing_paused.clone();
                let logs_hk = logs.clone();
                let notify_hk = notify_ui.clone();
                let init_hk = HotkeyConfig {
                    open: loaded_settings.hotkey_open.clone(),
                    pair: loaded_settings.hotkey_pair.clone(),
                    pause: loaded_settings.hotkey_pause.clone(),
                };
                let app_hkw = app_handle.clone();
                let set_hkw = settings.clone();
                let logs_hkw = logs.clone();
                let warnings_hkw = runtime_status.hotkey_warnings.clone();
                let notify_hkw = notify_ui.clone();
                spawn_hotkey_thread(
                    init_hk,
                    move |action| match action {
                        HotkeyAction::OpenWindow => {
                            if app_hk.get_webview_window("main").is_some() {
                                destroy_main_window_to_tray(&app_hk);
                            } else {
                                let _ = spawn_or_show_main_window(&app_hk, &set_hk);
                            }
                        }
                        HotkeyAction::PairDevice => {
                            let _ = spawn_or_show_main_window(&app_hk, &set_hk);
                            let _ = app_hk.emit("solenne://navigate", "devices");
                            let sec_p = sec_hk.clone();
                            let logs_p = logs_hk.clone();
                            let notify_p = notify_hk.clone();
                            tauri::async_runtime::spawn(async move {
                                let (code, _) = sec_p.lock().await.generate_pairing_code();
                                push_log(&logs_p, "info", format!("Pairing code {code} (hotkey)"));
                                notify_p();
                            });
                        }
                        HotkeyAction::TogglePause => {
                            let next = !pause_hk.load(Ordering::Relaxed);
                            pause_hk.store(next, Ordering::Relaxed);
                            push_log(
                                &logs_hk,
                                "info",
                                if next { "Paused sharing (hotkey)" } else { "Resumed sharing (hotkey)" },
                            );
                            notify_hk();
                        }
                    },
                    move |warnings| {
                        if let Ok(mut g) = warnings_hkw.write() {
                            *g = warnings.clone();
                        }
                        if !warnings.is_empty() {
                            for w in &warnings {
                                push_log(&logs_hkw, "warn", format!("Hotkey: {w}"));
                            }
                            let should_toast = set_hkw
                                .read()
                                .map(|g| g.notify_errors)
                                .unwrap_or(true);
                            if should_toast {
                                let _ = app_hkw.emit(
                                    "solenne://toast",
                                    format!("Hotkey conflict: {}", warnings.join("; ")),
                                );
                            }
                        }
                        notify_hkw();
                    },
                )
            };

            app.manage(AppState {
                security: security.clone(),
                snapshot: snapshot.clone(),
                connected: connected.clone(),
                sharing_paused: sharing_paused.clone(),
                mic_muted: mic_muted.clone(),
                sleep_timer_end_epoch: sleep_timer_end_epoch.clone(),
                sleep_timer_notify: sleep_timer_notify.clone(),
                settings: settings.clone(),
                media_filter: media_filter.clone(),
                usb_status: usb_status.clone(),
                firewall_status: firewall_status.clone(),
                runtime_status: runtime_status.clone(),
                bridge_token: bridge_token.clone(),
                local_lyrics: local_lyrics.clone(),
                resource_usage: resource_usage.clone(),
                weather: weather.clone(),
                logs: logs.clone(),
                tray_handles: tray_handles.clone(),
                broadcast_tx: broadcast_tx.clone(),
                media_cmd_tx: media_cmd_tx.clone(),
                audio_cmd_tx: audio_cmd_tx.clone(),
                hotkey_ctrl,
                _mdns: mdns_daemon,
            });

            // 0. Face Studio local loopback bridge (127.0.0.1:9444, session-token authenticated)
            spawn_face_studio_bridge(
                app_handle.clone(),
                bridge_token.clone(),
                broadcast_tx.clone(),
                logs.clone(),
            );

            // 1. Event bridge
            {
                let bcast_clone = broadcast_tx.clone();
                let snap_bcast = snapshot.clone();
                let set_bcast = settings.clone();
                let notify_c = notify_ui.clone();
                let lyr_c = local_lyrics.clone();
                tauri::async_runtime::spawn(async move {
                    while let Some(msg) = event_rx.recv().await {
                        let is_private_media = matches!(
                            msg,
                            ServerMessage::Track { .. }
                                | ServerMessage::ArtworkThumb { .. }
                                | ServerMessage::LocalLyrics { .. }
                        );
                        let track_for_local_lyrics = match &msg {
                            ServerMessage::Track { id, title, artist, .. } => {
                                Some((id.clone(), title.clone(), artist.clone()))
                            }
                            _ => None,
                        };
                        if matches!(msg, ServerMessage::Volume { .. }) {
                            snap_bcast.write().await.volume = Some(msg.clone());
                        }
                        if matches!(msg, ServerMessage::SystemToggles { .. }) {
                            snap_bcast.write().await.system_toggles = Some(msg.clone());
                        }
                        if matches!(msg, ServerMessage::AudioMixer { .. }) {
                            snap_bcast.write().await.audio_mixer = Some(msg.clone());
                        }
                        if track_for_local_lyrics.is_some() {
                            snap_bcast.write().await.local_lyrics = None;
                        }
                        let share = set_bcast.read().map(|g| g.share_song_info).unwrap_or(true);
                        if share || !is_private_media {
                            let _ = bcast_clone.send(msg);
                        }
                        if let Some((id, title, artist)) = track_for_local_lyrics {
                            if !title.trim().is_empty() {
                                spawn_local_lyrics_lookup(
                                    (id, title, artist), lyr_c.clone(), snap_bcast.clone(),
                                    set_bcast.clone(), bcast_clone.clone(), notify_c.clone(),
                                );
                            }
                        }
                        notify_c();
                    }
                });
            }

            // 2. Windows GSMTC Media Loop (dedicated COM-MTA single-thread runtime so WinRT sessions
            //    never hop OS threads across .await points and never trigger STATUS_HEAP_CORRUPTION!)
            {
                let snap_media = snapshot.clone();
                let filter_media = media_filter.clone();
                let _ = std::thread::Builder::new()
                    .name("solenne-media".into())
                    .spawn(move || {
                        unsafe {
                            let _ = windows::Win32::System::Com::CoInitializeEx(
                                None,
                                windows::Win32::System::Com::COINIT_MULTITHREADED,
                            );
                        }
                        if let Ok(rt) = tokio::runtime::Builder::new_current_thread()
                            .enable_all()
                            .build()
                        {
                            rt.block_on(async move {
                                if let Err(e) = run_media_loop(event_tx, snap_media, filter_media, media_cmd_rx).await {
                                    eprintln!("[Media] Loop error: {e}");
                                }
                            });
                        }
                        unsafe {
                            windows::Win32::System::Com::CoUninitialize();
                        }
                    });
            }

            // 3. TLS WebSocket Server
            {
                let sec_srv = security.clone();
                let snap_srv = snapshot.clone();
                let conn_srv = connected.clone();
                let pause_srv = sharing_paused.clone();
                let set_dock = settings.clone();
                let pause_dock = sharing_paused.clone();
                let media_dock = media_cmd_tx.clone();
                let audio_dock = audio_cmd_tx.clone();
                let logs_dock = logs.clone();
                let app_dock = app_handle.clone();
                let notify_c = notify_ui.clone();

                let has_client_evt = has_client.clone();
                let wake_evt = client_wake.clone();
                let on_clients_changed: Arc<dyn Fn(Option<bool>) + Send + Sync> =
                    Arc::new(move |dock_evt| {
                        if let Some(is_connect) = dock_evt {
                            has_client_evt.store(is_connect, Ordering::Relaxed);
                            if is_connect {
                                wake_evt.notify_waiters();
                            }
                            let cur = set_dock.read().map(|g| g.clone()).unwrap_or_default();
                            if is_connect {
                                pause_dock.store(false, Ordering::Relaxed);
                                push_log(&logs_dock, "info", "Phone connected");
                                if cur.notify_connected {
                                    let _ = app_dock.emit("solenne://toast", "Phone connected");
                                }
                                match cur.on_connect_action.as_str() {
                                    "profile_music" | "profile_study" | "profile_gaming" => {
                                        let prof = match cur.on_connect_action.as_str() {
                                            "profile_study" => "Study",
                                            "profile_gaming" => "Gaming",
                                            _ => "Music",
                                        };
                                        if let Ok(mut g) = set_dock.write() {
                                            g.active_profile = prof.into();
                                            g.save();
                                        }
                                    }
                                    "vol_50" => { let _ = audio_dock.send(AudioCommand::SetMaster(50)); }
                                    "vol_75" => { let _ = audio_dock.send(AudioCommand::SetMaster(75)); }
                                    "unmute_audio" => { let _ = audio_dock.send(AudioCommand::ToggleMute); }
                                    _ => {}
                                }
                            } else {
                                push_log(&logs_dock, "info", "Phone disconnected");
                                if cur.notify_disconnected {
                                    let _ = app_dock.emit("solenne://toast", "Phone disconnected");
                                }
                                match cur.on_disconnect_action.as_str() {
                                    "pause_media" => { let _ = media_dock.send(MediaCommand::PlayPause); }
                                    "mute_audio" => { let _ = audio_dock.send(AudioCommand::ToggleMute); }
                                    "mute_mic" => { let _ = audio_dock.send(AudioCommand::ToggleMicMute); }
                                    "pause_and_mute" => {
                                        let _ = media_dock.send(MediaCommand::PlayPause);
                                        let _ = audio_dock.send(AudioCommand::ToggleMute);
                                    }
                                    "lock_pc" => lock_windows_workstation(),
                                    _ => {}
                                }
                            }
                        }
                        notify_c();
                    });

                let logs_srv_err = logs.clone();
                let srv_err_slot = runtime_status.server_error.clone();
                let app_srv_err = app_handle.clone();
                let notify_srv_err = notify_ui.clone();
                tauri::async_runtime::spawn(async move {
                    if let Err(e) = run_ws_server(
                        tls_config, sec_srv, snap_srv, conn_srv, pause_srv, on_clients_changed,
                        broadcast_tx, media_cmd_tx, audio_cmd_tx, deck_cmd_tx,
                    )
                    .await
                    {
                        let msg = if e.kind() == std::io::ErrorKind::AddrInUse {
                            format!(
                                "Port {WS_PORT} is already in use by another app or Solenne instance. Close it and restart Solenne."
                            )
                        } else {
                            format!("Could not start local server on port {WS_PORT}: {e}")
                        };
                        eprintln!("[Server] Fatal error: {msg}");
                        if let Ok(mut g) = srv_err_slot.write() {
                            *g = Some(msg.clone());
                        }
                        push_log(&logs_srv_err, "error", msg.clone());
                        let _ = app_srv_err.emit("solenne://toast", msg);
                        notify_srv_err();
                    }
                });
            }

            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_ui_state,
            generate_pair_code,
            rename_device,
            revoke_device,
            toggle_sharing_paused,
            set_theme_mode,
            set_glass_tint,
            set_active_profile,
            set_sleep_timer,
            rescan_local_lyrics,
            check_firewall,
            allow_firewall_port,
            complete_setup_wizard,
            reset_setup_wizard,
            open_data_folder,
            export_settings_json,
            import_settings_json,
            reset_settings_defaults,
            bridge_usb_now,
            clear_logs,
            media_command,
            set_volume,
            toggle_mute,
            toggle_mic_mute,
            set_app_volume,
            toggle_app_mute,
            refresh_weather,
            get_auto_context_config,
            save_auto_context_config,
            list_installed_apps,
            deck_studio::commands::deck_get_state,
            deck_studio::commands::deck_get_catalog,
            deck_studio::commands::deck_apply_intent,
            deck_studio::commands::deck_undo,
            deck_studio::commands::deck_redo,
            deck_studio::commands::deck_test_tile,
            deck_studio::commands::deck_list_apps,
            deck_studio::commands::deck_browse_path,
            list_running_apps,
            execute_deck_action,
            update_pc_settings,
            minimize_window,
            toggle_maximize_window,
            close_or_hide_window,
            quit_app,
            open_face_studio,
            list_custom_faces,
            list_custom_faces_meta,
            get_custom_faces_by_ids,
            save_custom_face,
            delete_custom_face,
            push_faces_to_phone,
            check_pc_update,
            download_and_install_pc_update,
            open_external_url,
        ])
        .build(tauri::generate_context!());
    let app = match app_result {
        Ok(a) => a,
        Err(e) => {
            eprintln!("[Solenne] Failed to build Tauri application: {e}");
            return;
        }
    };
    app.run(|_app_handle, event| {
            if let tauri::RunEvent::ExitRequested { api, .. } = event {
                if !EXPLICIT_QUIT.load(Ordering::SeqCst) {
                    api.prevent_exit();
                }
            }
        });
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::Ipv4Addr;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};

    async fn send_raw_bridge_request(raw: &[u8]) -> String {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let token = "a".repeat(64);
        let srv = tokio::spawn(async move {
            let (stream, _) = listener.accept().await.unwrap();
            let cb: Arc<dyn Fn() + Send + Sync> = Arc::new(|| {});
            handle_bridge_connection(stream, &token, |_| 0, cb).await;
        });

        let mut client = tokio::net::TcpStream::connect(addr).await.unwrap();
        client.write_all(raw).await.unwrap();
        let mut resp = Vec::new();
        let _ = client.read_to_end(&mut resp).await;
        let _ = srv.await;
        String::from_utf8_lossy(&resp).to_string()
    }

    #[tokio::test]
    async fn bridge_rejects_missing_and_invalid_tokens() {
        let r1 = send_raw_bridge_request(
            b"GET /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\n\r\n",
        )
        .await;
        assert!(r1.starts_with("HTTP/1.1 401 Unauthorized"), "got: {r1}");

        let r2 = send_raw_bridge_request(
            b"GET /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nX-Solenne-Token: wrong\r\n\r\n",
        )
        .await;
        assert!(r2.starts_with("HTTP/1.1 401 Unauthorized"), "got: {r2}");
    }

    #[tokio::test]
    async fn bridge_rejects_null_and_non_loopback_origins() {
        let tok = "a".repeat(64);
        let req_null = format!(
            "GET /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nOrigin: null\r\nX-Solenne-Token: {tok}\r\n\r\n"
        );
        let r1 = send_raw_bridge_request(req_null.as_bytes()).await;
        assert!(r1.starts_with("HTTP/1.1 403 Forbidden"), "got: {r1}");

        let req_evil = format!(
            "GET /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nOrigin: https://evil.example\r\nX-Solenne-Token: {tok}\r\n\r\n"
        );
        let r2 = send_raw_bridge_request(req_evil.as_bytes()).await;
        assert!(r2.starts_with("HTTP/1.1 403 Forbidden"), "got: {r2}");

        let req_spoof = format!(
            "GET /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nOrigin: http://127.0.0.1.evil.example\r\nX-Solenne-Token: {tok}\r\n\r\n"
        );
        let r3 = send_raw_bridge_request(req_spoof.as_bytes()).await;
        assert!(r3.starts_with("HTTP/1.1 403 Forbidden"), "got: {r3}");
    }

    #[tokio::test]
    async fn bridge_rejects_oversized_content_length_before_allocating() {
        let tok = "a".repeat(64);
        let too_big = BRIDGE_MAX_BODY_BYTES + 1;
        let req = format!(
            "POST /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nX-Solenne-Token: {tok}\r\nContent-Length: {too_big}\r\n\r\n"
        );
        let r = send_raw_bridge_request(req.as_bytes()).await;
        assert!(r.starts_with("HTTP/1.1 413 Payload Too Large"), "got: {r}");

        let overflow = format!(
            "POST /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nX-Solenne-Token: {tok}\r\nContent-Length: 99999999999999999999999999999\r\n\r\n"
        );
        let r2 = send_raw_bridge_request(overflow.as_bytes()).await;
        assert!(r2.starts_with("HTTP/1.1 413 Payload Too Large"), "got: {r2}");
    }

    #[tokio::test]
    async fn bridge_allows_valid_token_and_loopback_preflight() {
        let tok = "a".repeat(64);
        let preflight = "OPTIONS /api/push-face HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nOrigin: http://127.0.0.1:51234\r\nAccess-Control-Request-Headers: X-Solenne-Token\r\n\r\n";
        let r_opt = send_raw_bridge_request(preflight.as_bytes()).await;
        assert!(r_opt.starts_with("HTTP/1.1 204 No Content"), "got: {r_opt}");
        assert!(r_opt.contains("X-Solenne-Token"));

        let req_ok = format!(
            "GET /api/custom-faces HTTP/1.1\r\nHost: 127.0.0.1:9444\r\nOrigin: http://127.0.0.1:51234\r\nX-Solenne-Token: {tok}\r\n\r\n"
        );
        let r_ok = send_raw_bridge_request(req_ok.as_bytes()).await;
        assert!(r_ok.starts_with("HTTP/1.1 200 OK"), "got: {r_ok}");
    }

    #[test]
    fn lan_ip_filter_skips_vpn_virtual_and_link_local() {
        let cands = vec![
            AdapterCandidate {
                friendly_name: "Tailscale".into(),
                description: "Tailscale Tunnel".into(),
                if_type: 53,
                ip: Ipv4Addr::new(100, 64, 1, 2),
            },
            AdapterCandidate {
                friendly_name: "vEthernet (WSL)".into(),
                description: "Hyper-V Virtual Ethernet Adapter".into(),
                if_type: 6,
                ip: Ipv4Addr::new(172, 24, 16, 1),
            },
            AdapterCandidate {
                friendly_name: "NordLynx".into(),
                description: "WireGuard Tunnel".into(),
                if_type: 53,
                ip: Ipv4Addr::new(10, 5, 0, 2),
            },
            AdapterCandidate {
                friendly_name: "Wi-Fi".into(),
                description: "Intel(R) Wi-Fi 6 AX201".into(),
                if_type: 71,
                ip: Ipv4Addr::new(192, 168, 1, 42),
            },
            AdapterCandidate {
                friendly_name: "Ethernet".into(),
                description: "Realtek Gaming GbE".into(),
                if_type: 6,
                ip: Ipv4Addr::new(169, 254, 12, 34),
            },
        ];
        assert_eq!(
            select_best_lan_ip(&cands, Some(Ipv4Addr::new(10, 5, 0, 2))),
            "192.168.1.42"
        );
    }

    #[test]
    fn update_url_and_sha256sums_validation() {
        assert!(is_allowed_update_url(
            "https://github.com/omkarnub/Solenne/releases/download/v1.0.1/Solenne_1.0.1_x64-setup.exe"
        ));
        assert!(!is_allowed_update_url(
            "https://evil.example/omkarnub/Solenne/releases/download/v1.0.1/setup.exe"
        ));
        assert!(!is_allowed_update_url(
            "https://github.com/omkarnub/Solenne/releases/download/v1.0.1/../evil.exe"
        ));
        assert!(!is_allowed_update_url(
            "https://objects.githubusercontent.com/some-other-repo.exe"
        ));

        let hash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        let sums = format!("# release checksums\n{hash} *Solenne_1.0.1_x64-setup.exe\n");
        assert_eq!(
            parse_sha256_sums(&sums, "Solenne_1.0.1_x64-setup.exe").as_deref(),
            Some(hash)
        );
        assert_eq!(parse_sha256_sums(&sums, "Other.exe"), None);
    }
}
