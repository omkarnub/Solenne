use crate::protocol::ServerMessage;
use std::sync::mpsc as std_mpsc;
use tokio::sync::mpsc;
use windows::core::{implement, GUID};
use windows::Win32::Media::Audio::Endpoints::{
    IAudioEndpointVolume, IAudioEndpointVolumeCallback, IAudioEndpointVolumeCallback_Impl,
};
use windows::Win32::Media::Audio::{
    eConsole, eRender, IMMDeviceEnumerator, AUDIO_VOLUME_NOTIFICATION_DATA,
};
use windows::Win32::System::Com::{CoCreateInstance, CoInitializeEx, CLSCTX_ALL, COINIT_MULTITHREADED};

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
            let device = match enumerator.GetDefaultAudioEndpoint(eRender, eConsole) {
                Ok(d) => d,
                Err(e) => {
                    eprintln!("[Audio] Default audio endpoint failed: {e}");
                    return;
                }
            };
            let endpoint: IAudioEndpointVolume = match device.Activate(CLSCTX_ALL, None) {
                Ok(ep) => ep,
                Err(e) => {
                    eprintln!("[Audio] IAudioEndpointVolume activate failed: {e}");
                    return;
                }
            };

            if let (Ok(vol), Ok(muted)) = (endpoint.GetMasterVolumeLevelScalar(), endpoint.GetMute()) {
                let _ = out_tx.send(ServerMessage::Volume {
                    master: (vol * 100.0).round().clamp(0.0, 100.0) as u8,
                    muted: muted.as_bool(),
                });
            }

            let cb: IAudioEndpointVolumeCallback = VolumeCallback {
                out_tx: out_tx.clone(),
            }
            .into();
            let _ = endpoint.RegisterControlChangeNotify(&cb);

            while let Ok(cmd) = cmd_rx.recv() {
                match cmd {
                    AudioCommand::SetMaster(pct) => {
                        let scalar = (pct.min(100) as f32) / 100.0;
                        let _ = endpoint.SetMasterVolumeLevelScalar(scalar, std::ptr::null());
                    }
                    AudioCommand::StepMaster(delta) => {
                        if let Ok(cur) = endpoint.GetMasterVolumeLevelScalar() {
                            let next = ((cur * 100.0).round() as i32 + delta as i32).clamp(0, 100);
                            let _ = endpoint.SetMasterVolumeLevelScalar(next as f32 / 100.0, std::ptr::null());
                        }
                    }
                    AudioCommand::ToggleMute => {
                        if let Ok(muted) = endpoint.GetMute() {
                            let _ = endpoint.SetMute(!muted.as_bool(), std::ptr::null());
                        }
                    }
                }
            }

            let _ = endpoint.UnregisterControlChangeNotify(&cb);
        }
    });

    cmd_tx
}
