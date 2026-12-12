use crate::protocol::ServerMessage;
use std::sync::mpsc as std_mpsc;
use std::time::Duration;
use tokio::sync::mpsc;
use windows::core::{implement, GUID};
use windows::Win32::Media::Audio::Endpoints::{
    IAudioEndpointVolume, IAudioEndpointVolumeCallback, IAudioEndpointVolumeCallback_Impl,
};
use windows::Win32::Media::Audio::{
    eConsole, eRender, IMMDeviceEnumerator, AUDIO_VOLUME_NOTIFICATION_DATA,
};
use windows::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CoTaskMemFree, CLSCTX_ALL, COINIT_MULTITHREADED,
};

#[derive(Debug)]
pub enum AudioCommand {
    SetMaster(u8),
    StepMaster(i8),
    ToggleMute,
}

#[implement(IAudioEndpointVolumeCallback)]
struct VolumeCallback {
    out_tx: mpsc::UnboundedSender<ServerMessage>,
}

impl IAudioEndpointVolumeCallback_Impl for VolumeCallback_Impl {
    fn OnNotify(&self, pnotify: *mut AUDIO_VOLUME_NOTIFICATION_DATA) -> windows::core::Result<()> {
        if !pnotify.is_null() {
            unsafe {
                let data = &*pnotify;
                let master = (data.fMasterVolume * 100.0).round().clamp(0.0, 100.0) as u8;
                let muted = data.bMuted.as_bool();
                let _ = self.out_tx.send(ServerMessage::Volume { master, muted });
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

unsafe fn get_default_device_id(enumerator: &IMMDeviceEnumerator) -> Option<String> {
    let device = enumerator.GetDefaultAudioEndpoint(eRender, eConsole).ok()?;
    let pwstr = device.GetId().ok()?;
    let id = pwstr.to_string().ok();
    CoTaskMemFree(Some(pwstr.0 as *const _));
    id
}

unsafe fn bind_default_endpoint(
    enumerator: &IMMDeviceEnumerator,
    out_tx: &mpsc::UnboundedSender<ServerMessage>,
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
        let _ = out_tx.send(ServerMessage::Volume {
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

unsafe fn ensure_current_endpoint(
    enumerator: &IMMDeviceEnumerator,
    bound: &mut Option<BoundEndpoint>,
    out_tx: &mpsc::UnboundedSender<ServerMessage>,
) {
    let latest_id = get_default_device_id(enumerator);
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

pub fn spawn_audio_thread(
    out_tx: mpsc::UnboundedSender<ServerMessage>,
) -> std_mpsc::Sender<AudioCommand> {
    let (cmd_tx, cmd_rx) = std_mpsc::channel::<AudioCommand>();

    std::thread::spawn(move || {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            let clsid = GUID::from_u128(0xBCDE0395_E52F_467C_8E3D_C457_9291_692E);
            let enumerator: IMMDeviceEnumerator = match CoCreateInstance(&clsid, None, CLSCTX_ALL) {
                Ok(e) => e,
                Err(e) => {
                    eprintln!("[Audio] MMDeviceEnumerator failed: {e}");
                    return;
                }
            };

            let mut bound: Option<BoundEndpoint> = bind_default_endpoint(&enumerator, &out_tx);

            loop {
                match cmd_rx.recv_timeout(Duration::from_secs(2)) {
                    Ok(cmd) => {
                        // Always ensure we target the live default output (Bluetooth/USB/Speakers)
                        ensure_current_endpoint(&enumerator, &mut bound, &out_tx);
                        if let Some(ref b) = bound {
                            match cmd {
                                AudioCommand::SetMaster(pct) => {
                                    let scalar = (pct.min(100) as f32) / 100.0;
                                    let _ = b.endpoint.SetMasterVolumeLevelScalar(scalar, std::ptr::null());
                                }
                                AudioCommand::StepMaster(delta) => {
                                    if let Ok(cur) = b.endpoint.GetMasterVolumeLevelScalar() {
                                        let next = ((cur * 100.0).round() as i32 + delta as i32).clamp(0, 100);
                                        let _ = b.endpoint.SetMasterVolumeLevelScalar(
                                            next as f32 / 100.0,
                                            std::ptr::null(),
                                        );
                                    }
                                }
                                AudioCommand::ToggleMute => {
                                    if let Ok(muted) = b.endpoint.GetMute() {
                                        let _ = b.endpoint.SetMute(!muted.as_bool(), std::ptr::null());
                                    }
                                }
                            }
                        }
                    }
                    Err(std_mpsc::RecvTimeoutError::Timeout) => {
                        // Lightweight check every 2s so Bluetooth connect/disconnect auto-syncs volume
                        ensure_current_endpoint(&enumerator, &mut bound, &out_tx);
                    }
                    Err(std_mpsc::RecvTimeoutError::Disconnected) => break,
                }
            }

            if let Some(old) = bound.take() {
                old.unbind();
            }
        }
    });

    cmd_tx
}
