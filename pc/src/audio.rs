use crate::protocol::{AppAudioSession, ServerMessage};
use std::collections::BTreeMap;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{mpsc as std_mpsc, Arc};
use std::time::Duration;
use tokio::sync::mpsc;
use windows::core::{implement, Interface, GUID, PWSTR};
use windows::Win32::Foundation::{CloseHandle, S_OK};
use windows::Win32::Media::Audio::Endpoints::{
    IAudioEndpointVolume, IAudioEndpointVolumeCallback, IAudioEndpointVolumeCallback_Impl,
};
use windows::Win32::Media::Audio::{
    eCapture, eCommunications, eConsole, eRender, EDataFlow, IAudioSessionControl2,
    IAudioSessionManager2, IMMDeviceEnumerator, ISimpleAudioVolume,
    AUDIO_VOLUME_NOTIFICATION_DATA, DEVICE_STATE_ACTIVE,
};
use windows::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, CLSCTX_ALL,
    COINIT_MULTITHREADED,
};
use windows::Win32::System::Threading::{
    OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION,
};

#[derive(Debug)]
pub enum AudioCommand {
    SetMaster(u8),
    StepMaster(i8),
    ToggleMute,
    SetMute(bool),
    ToggleMicMute,
    SetMicMute(bool),
    SetAppVolume { id: String, volume: u8 },
    ToggleAppMute { id: String },
    RefreshMicState,
}

#[implement(IAudioEndpointVolumeCallback)]
struct VolumeCallback {
    out_tx: mpsc::Sender<ServerMessage>,
}

impl IAudioEndpointVolumeCallback_Impl for VolumeCallback_Impl {
    fn OnNotify(&self, pnotify: *mut AUDIO_VOLUME_NOTIFICATION_DATA) -> windows::core::Result<()> {
        if !pnotify.is_null() {
            unsafe {
                let data = &*pnotify;
                let master = (data.fMasterVolume * 100.0).round().clamp(0.0, 100.0) as u8;
                let muted = data.bMuted.as_bool();
                let _ = self.out_tx.try_send(ServerMessage::Volume { master, muted });
            }
        }
        Ok(())
    }
}

#[implement(IAudioEndpointVolumeCallback)]
struct MicVolumeCallback {
    mic_muted: Arc<AtomicBool>,
    notify_tx: std_mpsc::SyncSender<AudioCommand>,
}

impl IAudioEndpointVolumeCallback_Impl for MicVolumeCallback_Impl {
    fn OnNotify(&self, pnotify: *mut AUDIO_VOLUME_NOTIFICATION_DATA) -> windows::core::Result<()> {
        if !pnotify.is_null() {
            unsafe {
                let data = &*pnotify;
                let muted = data.bMuted.as_bool();
                let prev = self.mic_muted.swap(muted, Ordering::Relaxed);
                if prev != muted {
                    // Keep CoreAudio COM callback lock-free and fast; offload registry/IPC work to audio thread.
                    let _ = self.notify_tx.try_send(AudioCommand::RefreshMicState);
                }
            }
        }
        Ok(())
    }
}

struct BoundEndpoint {
    device_id: String,
    endpoint: IAudioEndpointVolume,
    cb: IAudioEndpointVolumeCallback,
}

impl BoundEndpoint {
    unsafe fn unbind(self) {
        let _ = self.endpoint.UnregisterControlChangeNotify(&self.cb);
    }
}

fn prettify_process_name(exe_lower: &str) -> String {
    let stem = exe_lower.strip_suffix(".exe").unwrap_or(exe_lower);
    match stem {
        "brave" => "Brave".into(),
        "chrome" => "Chrome".into(),
        "msedge" => "Edge".into(),
        "firefox" => "Firefox".into(),
        "opera" => "Opera".into(),
        "spotify" => "Spotify".into(),
        "discord" | "discordptb" | "discordcanary" => "Discord".into(),
        "vlc" => "VLC".into(),
        "obs64" | "obs32" => "OBS Studio".into(),
        "code" => "VS Code".into(),
        "steam" | "steamwebhelper" => "Steam".into(),
        "applemusic" => "Apple Music".into(),
        "foobar2000" => "foobar2000".into(),
        "musicbee" => "MusicBee".into(),
        "telegram" => "Telegram".into(),
        "whatsapp" => "WhatsApp".into(),
        "zoom" => "Zoom".into(),
        "teams" | "ms-teams" => "Teams".into(),
        "valorant-win64-shipping" => "VALORANT".into(),
        "cs2" => "Counter-Strike 2".into(),
        other => {
            let mut chars = other.chars();
            match chars.next() {
                Some(first) => format!("{}{}", first.to_uppercase(), chars.as_str()),
                None => "App".into(),
            }
        }
    }
}

unsafe fn process_identity_from_pid(pid: u32) -> Option<(String, String)> {
    if pid == 0 {
        return Some(("system_sounds".into(), "System Sounds".into()));
    }
    let handle = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid).ok()?;
    let mut cap = 1024usize;
    let mut buf = vec![0u16; cap];
    let res = loop {
        let mut len = buf.len() as u32;
        let r = QueryFullProcessImageNameW(
            handle,
            PROCESS_NAME_WIN32,
            PWSTR(buf.as_mut_ptr()),
            &mut len,
        );
        if r.is_ok() {
            break Some(String::from_utf16_lossy(&buf[..len as usize]));
        }
        if cap >= 32768 {
            break None;
        }
        cap *= 2;
        buf.resize(cap, 0);
    };
    let _ = CloseHandle(handle);
    let full = res?;
    let file_name = std::path::Path::new(&full)
        .file_name()
        .and_then(|s| s.to_str())?
        .to_string();
    let id = file_name.to_lowercase();
    let friendly = prettify_process_name(&id);
    Some((id, friendly))
}

unsafe fn enumerate_app_sessions(enumerator: &IMMDeviceEnumerator) -> Vec<AppAudioSession> {
    let Ok(device) = enumerator.GetDefaultAudioEndpoint(eRender, eConsole) else {
        return Vec::new();
    };
    let Ok(mgr) = device.Activate::<IAudioSessionManager2>(CLSCTX_ALL, None) else {
        return Vec::new();
    };
    let Ok(session_enum) = mgr.GetSessionEnumerator() else {
        return Vec::new();
    };
    let count = session_enum.GetCount().unwrap_or(0);
    let mut by_id: BTreeMap<String, AppAudioSession> = BTreeMap::new();

    for i in 0..count {
        let Ok(ctrl) = session_enum.GetSession(i) else {
            continue;
        };
        let Ok(ctrl2) = ctrl.cast::<IAudioSessionControl2>() else {
            continue;
        };
        let Ok(vol_iface) = ctrl.cast::<ISimpleAudioVolume>() else {
            continue;
        };

        let is_sys = ctrl2.IsSystemSoundsSession() == S_OK;
        let pid = ctrl2.GetProcessId().unwrap_or(0);
        let (id, name) = if is_sys {
            ("system_sounds".to_string(), "System Sounds".to_string())
        } else {
            match process_identity_from_pid(pid) {
                Some(pair) => pair,
                None => continue,
            }
        };

        // Skip Solenne itself from cluttering the mixer
        if id == "solenne-pc.exe" {
            continue;
        }

        let volume = vol_iface
            .GetMasterVolume()
            .map(|v| (v * 100.0).round().clamp(0.0, 100.0) as u8)
            .unwrap_or(100);
        let muted = vol_iface.GetMute().map(|b| b.as_bool()).unwrap_or(false);

        by_id
            .entry(id.clone())
            .and_modify(|existing| {
                if volume > existing.volume {
                    existing.volume = volume;
                }
                existing.muted = existing.muted && muted;
            })
            .or_insert(AppAudioSession {
                id,
                name,
                pid,
                volume,
                muted,
            });
    }

    let mut list: Vec<AppAudioSession> = by_id.into_values().collect();
    list.sort_by(|a, b| {
        let a_sys = a.id == "system_sounds";
        let b_sys = b.id == "system_sounds";
        a_sys
            .cmp(&b_sys)
            .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });
    list
}

unsafe fn set_app_session_volume(enumerator: &IMMDeviceEnumerator, target_id: &str, volume: u8) {
    let Ok(device) = enumerator.GetDefaultAudioEndpoint(eRender, eConsole) else {
        return;
    };
    let Ok(mgr) = device.Activate::<IAudioSessionManager2>(CLSCTX_ALL, None) else {
        return;
    };
    let Ok(session_enum) = mgr.GetSessionEnumerator() else {
        return;
    };
    let count = session_enum.GetCount().unwrap_or(0);
    let scalar = (volume.min(100) as f32) / 100.0;
    let target_lower = target_id.to_lowercase();

    for i in 0..count {
        let Ok(ctrl) = session_enum.GetSession(i) else {
            continue;
        };
        let Ok(ctrl2) = ctrl.cast::<IAudioSessionControl2>() else {
            continue;
        };
        let is_sys = ctrl2.IsSystemSoundsSession() == S_OK;
        let session_id = if is_sys {
            "system_sounds".to_string()
        } else {
            let pid = ctrl2.GetProcessId().unwrap_or(0);
            match process_identity_from_pid(pid) {
                Some((id, _)) => id,
                None => continue,
            }
        };
        if session_id == target_lower {
            if let Ok(vol_iface) = ctrl.cast::<ISimpleAudioVolume>() {
                let _ = vol_iface.SetMasterVolume(scalar, std::ptr::null());
                if volume > 0 {
                    let _ = vol_iface.SetMute(false, std::ptr::null());
                }
            }
        }
    }
}

unsafe fn toggle_app_session_mute(enumerator: &IMMDeviceEnumerator, target_id: &str) {
    let Ok(device) = enumerator.GetDefaultAudioEndpoint(eRender, eConsole) else {
        return;
    };
    let Ok(mgr) = device.Activate::<IAudioSessionManager2>(CLSCTX_ALL, None) else {
        return;
    };
    let Ok(session_enum) = mgr.GetSessionEnumerator() else {
        return;
    };
    let count = session_enum.GetCount().unwrap_or(0);
    let target_lower = target_id.to_lowercase();
    let mut matching: Vec<ISimpleAudioVolume> = Vec::new();
    let mut all_muted = true;

    for i in 0..count {
        let Ok(ctrl) = session_enum.GetSession(i) else {
            continue;
        };
        let Ok(ctrl2) = ctrl.cast::<IAudioSessionControl2>() else {
            continue;
        };
        let is_sys = ctrl2.IsSystemSoundsSession() == S_OK;
        let session_id = if is_sys {
            "system_sounds".to_string()
        } else {
            let pid = ctrl2.GetProcessId().unwrap_or(0);
            match process_identity_from_pid(pid) {
                Some((id, _)) => id,
                None => continue,
            }
        };
        if session_id == target_lower {
            if let Ok(vol_iface) = ctrl.cast::<ISimpleAudioVolume>() {
                if !vol_iface.GetMute().map(|b| b.as_bool()).unwrap_or(false) {
                    all_muted = false;
                }
                matching.push(vol_iface);
            }
        }
    }

    let next_mute = !all_muted;
    for vol_iface in matching {
        let _ = vol_iface.SetMute(next_mute, std::ptr::null());
    }
}

unsafe fn get_default_device_id(enumerator: &IMMDeviceEnumerator, flow: EDataFlow) -> Option<String> {
    let device = enumerator.GetDefaultAudioEndpoint(flow, eConsole).ok()?;
    let pwstr = device.GetId().ok()?;
    let id = pwstr.to_string().ok();
    CoTaskMemFree(Some(pwstr.0 as *const _));
    id
}

unsafe fn bind_default_endpoint(
    enumerator: &IMMDeviceEnumerator,
    out_tx: &mpsc::Sender<ServerMessage>,
) -> Option<BoundEndpoint> {
    let device = enumerator.GetDefaultAudioEndpoint(eRender, eConsole).ok()?;
    let pwstr = device.GetId().ok()?;
    let device_id = pwstr.to_string().unwrap_or_default();
    CoTaskMemFree(Some(pwstr.0 as *const _));

    let endpoint: IAudioEndpointVolume = device.Activate(CLSCTX_ALL, None).ok()?;
    let cb: IAudioEndpointVolumeCallback = VolumeCallback {
        out_tx: out_tx.clone(),
    }
    .into();
    let _ = endpoint.RegisterControlChangeNotify(&cb);

    if let (Ok(vol), Ok(muted)) = (endpoint.GetMasterVolumeLevelScalar(), endpoint.GetMute()) {
        let _ = out_tx.try_send(ServerMessage::Volume {
            master: (vol * 100.0).round().clamp(0.0, 100.0) as u8,
            muted: muted.as_bool(),
        });
    }

    Some(BoundEndpoint {
        device_id,
        endpoint,
        cb,
    })
}

unsafe fn bind_default_mic_endpoint(
    enumerator: &IMMDeviceEnumerator,
    mic_muted: &Arc<AtomicBool>,
    notify_tx: &std_mpsc::SyncSender<AudioCommand>,
    on_mic_changed: &Arc<dyn Fn() + Send + Sync>,
) -> Option<BoundEndpoint> {
    let device = enumerator.GetDefaultAudioEndpoint(eCapture, eConsole).ok()?;
    let pwstr = device.GetId().ok()?;
    let device_id = pwstr.to_string().unwrap_or_default();
    CoTaskMemFree(Some(pwstr.0 as *const _));

    let endpoint: IAudioEndpointVolume = device.Activate(CLSCTX_ALL, None).ok()?;
    let cb: IAudioEndpointVolumeCallback = MicVolumeCallback {
        mic_muted: mic_muted.clone(),
        notify_tx: notify_tx.clone(),
    }
    .into();
    let _ = endpoint.RegisterControlChangeNotify(&cb);

    if let Ok(muted) = endpoint.GetMute() {
        let m = muted.as_bool();
        let prev = mic_muted.swap(m, Ordering::Relaxed);
        if prev != m {
            (on_mic_changed)();
        }
    }

    Some(BoundEndpoint {
        device_id,
        endpoint,
        cb,
    })
}

unsafe fn ensure_current_endpoint(
    enumerator: &IMMDeviceEnumerator,
    bound: &mut Option<BoundEndpoint>,
    out_tx: &mpsc::Sender<ServerMessage>,
) {
    let latest_id = get_default_device_id(enumerator, eRender);
    let needs_rebind = match (&bound, &latest_id) {
        (Some(cur), Some(id)) => cur.device_id != *id,
        (None, Some(_)) => true,
        (Some(_), None) => true,
        (None, None) => false,
    };

    if needs_rebind {
        if let Some(old) = bound.take() {
            old.unbind();
        }
        if latest_id.is_some() {
            *bound = bind_default_endpoint(enumerator, out_tx);
            if bound.is_some() {
                println!("[Audio] Switched default output device (e.g. Bluetooth/Headphones)");
            }
        }
    }
}

unsafe fn ensure_current_mic_endpoint(
    enumerator: &IMMDeviceEnumerator,
    bound_mic: &mut Option<BoundEndpoint>,
    mic_muted: &Arc<AtomicBool>,
    notify_tx: &std_mpsc::SyncSender<AudioCommand>,
    on_mic_changed: &Arc<dyn Fn() + Send + Sync>,
) {
    let latest_id = get_default_device_id(enumerator, eCapture);
    let needs_rebind = match (&bound_mic, &latest_id) {
        (Some(cur), Some(id)) => cur.device_id != *id,
        (None, Some(_)) => true,
        (Some(_), None) => true,
        (None, None) => false,
    };

    if needs_rebind {
        if let Some(old) = bound_mic.take() {
            old.unbind();
        }
        if latest_id.is_some() {
            *bound_mic = bind_default_mic_endpoint(enumerator, mic_muted, notify_tx, on_mic_changed);
        } else {
            let prev = mic_muted.swap(false, Ordering::Relaxed);
            if prev {
                (on_mic_changed)();
            }
        }
    }
}

pub fn spawn_audio_thread(
    out_tx: mpsc::Sender<ServerMessage>,
    mic_muted: Arc<AtomicBool>,
    on_mic_changed: Arc<dyn Fn() + Send + Sync>,
    is_active: Arc<dyn Fn() -> bool + Send + Sync>,
) -> std_mpsc::SyncSender<AudioCommand> {
    let (cmd_tx, cmd_rx) = std_mpsc::sync_channel::<AudioCommand>(64);
    let cb_tx = cmd_tx.clone();

    std::thread::spawn(move || unsafe {
        struct ComGuard(bool);
        impl Drop for ComGuard {
            fn drop(&mut self) {
                if self.0 {
                    unsafe { CoUninitialize() };
                }
            }
        }
        let com_hr = CoInitializeEx(None, COINIT_MULTITHREADED);
        let _com = ComGuard(com_hr.is_ok());

        let clsid = GUID::from_u128(0xBCDE_0395_E52F_467C_8E3D_C457_9291_692E);
        let enumerator: IMMDeviceEnumerator = match CoCreateInstance(&clsid, None, CLSCTX_ALL) {
            Ok(e) => e,
            Err(e) => {
                eprintln!("[Audio] MMDeviceEnumerator failed: {e}");
                return;
            }
        };

        let mut bound: Option<BoundEndpoint> = bind_default_endpoint(&enumerator, &out_tx);
        let mut bound_mic: Option<BoundEndpoint> =
            bind_default_mic_endpoint(&enumerator, &mic_muted, &cb_tx, &on_mic_changed);
        let mut last_sessions: Vec<AppAudioSession> = enumerate_app_sessions(&enumerator);
        let _ = out_tx.try_send(ServerMessage::AudioMixer {
            sessions: last_sessions.clone(),
        });
        let (init_nl, init_dnd, init_dark) = crate::deck_controls::read_windows_toggle_states();
        let init_locked = crate::deck_controls::is_pc_locked();
        let init_idle = crate::deck_controls::get_pc_idle_seconds();
        let idle_bucket = |sec: u32| if sec < 10 { 0 } else { sec / 10 };
        let mut last_toggles = (
            mic_muted.load(Ordering::Relaxed),
            init_nl,
            init_dnd,
            init_dark,
            init_locked,
            idle_bucket(init_idle),
        );
        let _ = out_tx.try_send(ServerMessage::SystemToggles {
            mic_muted: last_toggles.0,
            night_light: last_toggles.1,
            dnd: last_toggles.2,
            dark_mode: last_toggles.3,
            pc_locked: init_locked,
            pc_idle_sec: init_idle,
        });

        let publish_sessions = |enumerator: &IMMDeviceEnumerator,
                                last_sessions: &mut Vec<AppAudioSession>,
                                out_tx: &mpsc::Sender<ServerMessage>| {
            let latest = enumerate_app_sessions(enumerator);
            if latest != *last_sessions {
                *last_sessions = latest.clone();
                let _ = out_tx.try_send(ServerMessage::AudioMixer { sessions: latest });
            }
        };

        let set_all_mics = |next: bool| {
            let mut applied = 0usize;
            if let Ok(collection) = enumerator.EnumAudioEndpoints(eCapture, DEVICE_STATE_ACTIVE) {
                let count = collection.GetCount().unwrap_or(0);
                for idx in 0..count {
                    if let Ok(dev) = collection.Item(idx) {
                        if let Ok(ep) = dev.Activate::<IAudioEndpointVolume>(CLSCTX_ALL, None) {
                            if ep.SetMute(next, std::ptr::null()).is_ok() {
                                applied += 1;
                            }
                        }
                    }
                }
            }
            for role in [eConsole, eCommunications] {
                if let Ok(dev) = enumerator.GetDefaultAudioEndpoint(eCapture, role) {
                    if let Ok(ep) = dev.Activate::<IAudioEndpointVolume>(CLSCTX_ALL, None) {
                        if ep.SetMute(next, std::ptr::null()).is_ok() {
                            applied += 1;
                        }
                    }
                }
            }
            applied
        };

        loop {
            let active_now = is_active();
            let wait_dur = if active_now {
                Duration::from_secs(2)
            } else {
                Duration::from_secs(6)
            };
            match cmd_rx.recv_timeout(wait_dur) {
                Ok(cmd) => match cmd {
                    AudioCommand::RefreshMicState => {
                        let m = mic_muted.load(Ordering::Relaxed);
                        let (nl, dnd, dark) = crate::deck_controls::read_windows_toggle_states();
                        let pc_locked = crate::deck_controls::is_pc_locked();
                        let pc_idle_sec = crate::deck_controls::get_pc_idle_seconds();
                        last_toggles = (m, nl, dnd, dark, pc_locked, idle_bucket(pc_idle_sec));
                        let _ = out_tx.try_send(ServerMessage::SystemToggles {
                            mic_muted: m,
                            night_light: nl,
                            dnd,
                            dark_mode: dark,
                            pc_locked,
                            pc_idle_sec,
                        });
                        (on_mic_changed)();
                    }
                    AudioCommand::ToggleMicMute | AudioCommand::SetMicMute(_) => {
                        ensure_current_mic_endpoint(
                            &enumerator,
                            &mut bound_mic,
                            &mic_muted,
                            &cb_tx,
                            &on_mic_changed,
                        );
                        let next = match cmd {
                            AudioCommand::SetMicMute(flag) => flag,
                            _ => {
                                let current_muted = bound_mic
                                    .as_ref()
                                    .and_then(|m| m.endpoint.GetMute().ok())
                                    .map(|b| b.as_bool())
                                    .unwrap_or_else(|| mic_muted.load(Ordering::Relaxed));
                                !current_muted
                            }
                        };

                        if set_all_mics(next) > 0 {
                            mic_muted.store(next, Ordering::Relaxed);
                            let (nl, dnd, dark) = crate::deck_controls::read_windows_toggle_states();
                            let pc_locked = crate::deck_controls::is_pc_locked();
                            let pc_idle_sec = crate::deck_controls::get_pc_idle_seconds();
                            last_toggles = (next, nl, dnd, dark, pc_locked, idle_bucket(pc_idle_sec));
                            let _ = out_tx.try_send(ServerMessage::SystemToggles {
                                mic_muted: next,
                                night_light: nl,
                                dnd,
                                dark_mode: dark,
                                pc_locked,
                                pc_idle_sec,
                            });
                            (on_mic_changed)();
                        }
                    }
                    AudioCommand::SetAppVolume { id, volume } => {
                        set_app_session_volume(&enumerator, &id, volume);
                        publish_sessions(&enumerator, &mut last_sessions, &out_tx);
                    }
                    AudioCommand::ToggleAppMute { id } => {
                        toggle_app_session_mute(&enumerator, &id);
                        publish_sessions(&enumerator, &mut last_sessions, &out_tx);
                    }
                    other => {
                        ensure_current_endpoint(&enumerator, &mut bound, &out_tx);
                        if let Some(ref b) = bound {
                            match other {
                                AudioCommand::SetMaster(pct) => {
                                    let scalar = (pct.min(100) as f32) / 100.0;
                                    let _ = b
                                        .endpoint
                                        .SetMasterVolumeLevelScalar(scalar, std::ptr::null());
                                }
                                AudioCommand::StepMaster(delta) => {
                                    if let Ok(cur) = b.endpoint.GetMasterVolumeLevelScalar() {
                                        let next = ((cur * 100.0).round() as i32 + delta as i32)
                                            .clamp(0, 100);
                                        let _ = b.endpoint.SetMasterVolumeLevelScalar(
                                            next as f32 / 100.0,
                                            std::ptr::null(),
                                        );
                                    }
                                }
                                AudioCommand::ToggleMute => {
                                    if let Ok(muted) = b.endpoint.GetMute() {
                                        let _ =
                                            b.endpoint.SetMute(!muted.as_bool(), std::ptr::null());
                                    }
                                }
                                AudioCommand::SetMute(flag) => {
                                    let _ = b.endpoint.SetMute(flag, std::ptr::null());
                                }
                                _ => {}
                            }
                        }
                    }
                },
                Err(std_mpsc::RecvTimeoutError::Timeout) => {
                    ensure_current_endpoint(&enumerator, &mut bound, &out_tx);
                    ensure_current_mic_endpoint(
                        &enumerator,
                        &mut bound_mic,
                        &mic_muted,
                        &cb_tx,
                        &on_mic_changed,
                    );
                    if !is_active() {
                        continue;
                    }
                    let (nl, dnd, dark) = crate::deck_controls::read_windows_toggle_states();
                    let pc_locked = crate::deck_controls::is_pc_locked();
                    let pc_idle_sec = crate::deck_controls::get_pc_idle_seconds();
                    let cur_toggles = (
                        mic_muted.load(Ordering::Relaxed),
                        nl,
                        dnd,
                        dark,
                        pc_locked,
                        idle_bucket(pc_idle_sec),
                    );
                    if cur_toggles != last_toggles {
                        last_toggles = cur_toggles;
                        let _ = out_tx.try_send(ServerMessage::SystemToggles {
                            mic_muted: cur_toggles.0,
                            night_light: cur_toggles.1,
                            dnd: cur_toggles.2,
                            dark_mode: cur_toggles.3,
                            pc_locked,
                            pc_idle_sec,
                        });
                    }
                    publish_sessions(&enumerator, &mut last_sessions, &out_tx);
                }
                Err(std_mpsc::RecvTimeoutError::Disconnected) => break,
            }
        }

        if let Some(old) = bound.take() {
            old.unbind();
        }
        if let Some(old_mic) = bound_mic.take() {
            old_mic.unbind();
        }
    });

    cmd_tx
}
