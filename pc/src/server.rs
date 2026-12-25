use crate::audio::AudioCommand;
use crate::media::{MediaCommand, MediaSnapshot};
use crate::protocol::{ClientMessage, ServerMessage, PROTOCOL_VERSION};
use crate::security::{is_private_or_loopback, SecurityState};
use crate::system_telemetry;
use futures_util::{SinkExt, StreamExt};
use mdns_sd::{ServiceDaemon, ServiceInfo};
use serde::Serialize;
use std::net::SocketAddr;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};

static NEXT_CONN_ID: AtomicU64 = AtomicU64::new(1);
use std::sync::{mpsc as std_mpsc, Arc};
use std::time::{SystemTime, UNIX_EPOCH};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{broadcast, mpsc, Mutex, RwLock};
use tokio_rustls::TlsAcceptor;
use tokio_tungstenite::tungstenite::Message;

pub const WS_PORT: u16 = 9443;
const MAX_UNAUTHED_CONNS: usize = 16;
const HANDSHAKE_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(10);

#[derive(Debug, Clone)]
pub enum PhoneDeckCommand {
    Trigger { button_id: String, confirmed: bool, new_window: bool },
    SetProfile(String),
    SetAutoContextEnabled(bool),
    ResumeAutoContext,
}

#[derive(Debug, Clone, Serialize)]
pub struct ConnectedDevice {
    #[serde(skip)]
    pub conn_id: u64,
    pub name: String,
    pub ip: String,
    pub connection_type: String, // "USB" | "Wi-Fi"
    pub battery_pct: Option<u8>,
    pub battery_charging: Option<bool>,
}

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

pub fn start_mdns(cert_fp: &str) -> Option<ServiceDaemon> {
    let mdns = ServiceDaemon::new().ok()?;
    let host_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "Solenne-PC".into());
    let host_fqdn = format!("{host_name}.local.");
    let fp_short: String = cert_fp.chars().take(16).collect();
    let properties = [("v", "1"), ("fp", fp_short.as_str())];

    let service_info = ServiceInfo::new(
        "_solenne._tcp.local.",
        &host_name,
        &host_fqdn,
        "",
        WS_PORT,
        &properties[..],
    )
    .ok()?
    .enable_addr_auto();

    mdns.register(service_info).ok()?;
    println!("[mDNS] Advertising _solenne._tcp.local. on port {WS_PORT}");
    Some(mdns)
}

#[allow(clippy::too_many_arguments)]
pub async fn run_ws_server(
    tls_config: Arc<rustls::ServerConfig>,
    security: Arc<Mutex<SecurityState>>,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    connected: Arc<RwLock<Vec<ConnectedDevice>>>,
    sharing_paused: Arc<AtomicBool>,
    on_clients_changed: Arc<dyn Fn(Option<bool>) + Send + Sync>,
    broadcast_tx: broadcast::Sender<ServerMessage>,
    media_cmd_tx: mpsc::UnboundedSender<MediaCommand>,
    audio_cmd_tx: std_mpsc::Sender<AudioCommand>,
    deck_cmd_tx: mpsc::UnboundedSender<PhoneDeckCommand>,
) -> std::io::Result<()> {
    let addr = format!("0.0.0.0:{WS_PORT}");
    let listener = TcpListener::bind(&addr).await?;
    let acceptor = TlsAcceptor::from(tls_config);
    let unauthed_sem = Arc::new(tokio::sync::Semaphore::new(MAX_UNAUTHED_CONNS));

    println!("[Server] Listening on wss://{addr}");

    loop {
        let (stream, peer) = match listener.accept().await {
            Ok(v) => v,
            Err(e) => {
                eprintln!("[Server] Accept error: {e}");
                continue;
            }
        };

        if !is_private_or_loopback(peer.ip()) {
            eprintln!("[Server] Rejected non-LAN connection from {peer}");
            continue;
        }

        let Ok(unauthed_permit) = unauthed_sem.clone().try_acquire_owned() else {
            eprintln!("[Server] Rejected connection from {peer}: too many unauthenticated sockets");
            continue;
        };

        let acceptor = acceptor.clone();
        let security = security.clone();
        let snapshot = snapshot.clone();
        let connected = connected.clone();
        let sharing_paused = sharing_paused.clone();
        let on_clients_changed = on_clients_changed.clone();
        let rx = broadcast_tx.subscribe();
        let media_cmd_tx = media_cmd_tx.clone();
        let audio_cmd_tx = audio_cmd_tx.clone();
        let deck_cmd_tx = deck_cmd_tx.clone();

        tokio::spawn(async move {
            let conn_id = NEXT_CONN_ID.fetch_add(1, Ordering::Relaxed);
            let res = handle_client(
                conn_id,
                stream,
                peer,
                acceptor,
                Some(unauthed_permit),
                security,
                snapshot,
                connected.clone(),
                sharing_paused,
                on_clients_changed.clone(),
                rx,
                media_cmd_tx,
                audio_cmd_tx,
                deck_cmd_tx,
            )
            .await;

            // Remove ONLY this specific socket's entry (never clobber a newer reconnect from the same IP!)
            {
                let mut list = connected.write().await;
                let before = list.len();
                list.retain(|d| d.conn_id != conn_id);
                let after = list.len();
                if after != before {
                    drop(list);
                    let disconnected_all = if after == 0 { Some(false) } else { None };
                    on_clients_changed(disconnected_all);
                }
            }

            if let Err(e) = res {
                eprintln!("[Client {peer}] disconnected: {e}");
            }
        });
    }
}

#[allow(clippy::too_many_arguments)]
async fn handle_client(
    conn_id: u64,
    stream: TcpStream,
    peer: SocketAddr,
    acceptor: TlsAcceptor,
    mut unauthed_permit: Option<tokio::sync::OwnedSemaphorePermit>,
    security: Arc<Mutex<SecurityState>>,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    connected: Arc<RwLock<Vec<ConnectedDevice>>>,
    sharing_paused: Arc<AtomicBool>,
    on_clients_changed: Arc<dyn Fn(Option<bool>) + Send + Sync>,
    mut broadcast_rx: broadcast::Receiver<ServerMessage>,
    media_cmd_tx: mpsc::UnboundedSender<MediaCommand>,
    audio_cmd_tx: std_mpsc::Sender<AudioCommand>,
    deck_cmd_tx: mpsc::UnboundedSender<PhoneDeckCommand>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    let tls_stream = tokio::time::timeout(HANDSHAKE_TIMEOUT, acceptor.accept(stream))
        .await
        .map_err(|_| "TLS handshake timed out")??;
    let mut ws = tokio::time::timeout(HANDSHAKE_TIMEOUT, tokio_tungstenite::accept_async(tls_stream))
        .await
        .map_err(|_| "WebSocket handshake timed out")??;

    let (cert_fp, server_name) = {
        let sec = security.lock().await;
        let name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "Solenne PC".into());
        (sec.cert_fp.clone(), name)
    };

    let hello = serde_json::to_string(&ServerMessage::Hello {
        version: PROTOCOL_VERSION,
        server_name,
        cert_fp,
    })?;
    ws.send(Message::Text(hello.into())).await?;

    let mut authed = false;
    let mut logged_lag = false;
    let mut session_token: Option<String> = None;
    let mut last_seen = std::time::Instant::now();
    let mut heartbeat = tokio::time::interval(std::time::Duration::from_secs(5));
    heartbeat.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
    let peer_ip = peer.ip().to_string();
    let conn_type = if peer.ip().is_loopback() {
        "USB".to_string()
    } else {
        "Wi-Fi".to_string()
    };

    loop {
        tokio::select! {
            _ = heartbeat.tick() => {
                if last_seen.elapsed() > std::time::Duration::from_secs(12) {
                    let _ = ws.close(None).await;
                    break;
                }
                if ws.send(Message::Ping(Vec::<u8>::new().into())).await.is_err() {
                    break;
                }
            }
            incoming = ws.next() => {
                let Some(frame) = incoming else { break; };
                let msg = frame?;
                last_seen = std::time::Instant::now();
                if let Message::Pong(_) = msg {
                    continue;
                }
                if let Message::Text(txt) = msg {
                    match serde_json::from_str::<ClientMessage>(&txt) {
                        Ok(ClientMessage::PairVerify { code, device_name }) => {
                            let res = {
                                let mut sec = security.lock().await;
                                sec.verify_pairing_code(&code, &device_name)
                            };
                            match res {
                                Ok(token) => {
                                    authed = true;
                                    unauthed_permit.take();
                                    session_token = Some(token.clone());
                                    let was_empty = {
                                        let mut list = connected.write().await;
                                        let empty = list.is_empty();
                                        list.retain(|d| d.conn_id != conn_id);
                                        list.push(ConnectedDevice {
                                            conn_id,
                                            name: device_name.clone(),
                                            ip: peer_ip.clone(),
                                            connection_type: conn_type.clone(),
                                            battery_pct: None,
                                            battery_charging: None,
                                        });
                                        empty
                                    };
                                    on_clients_changed(if was_empty { Some(true) } else { None });
                                    let reply = serde_json::to_string(&ServerMessage::PairOk { token })?;
                                    ws.send(Message::Text(reply.into())).await?;
                                    if !sharing_paused.load(Ordering::Relaxed) {
                                        send_initial_snapshot(&mut ws, &snapshot).await?;
                                    }
                                }
                                Err(err_msg) => {
                                    let reply = serde_json::to_string(&ServerMessage::Error {
                                        code: "pair_failed".into(),
                                        message: err_msg.into(),
                                    })?;
                                    ws.send(Message::Text(reply.into())).await?;
                                }
                            }
                        }
                        Ok(ClientMessage::Auth { token }) => {
                            let dev_name = {
                                let mut sec = security.lock().await;
                                if sec.is_valid_token(&token) {
                                    sec.touch_device(&token);
                                    Some(sec.device_name_for_token(&token).unwrap_or_else(|| "Android".into()))
                                } else {
                                    None
                                }
                            };
                            if let Some(name) = dev_name {
                                authed = true;
                                unauthed_permit.take();
                                session_token = Some(token.clone());
                                let was_empty = {
                                    let mut list = connected.write().await;
                                    let empty = list.is_empty();
                                    list.retain(|d| d.conn_id != conn_id);
                                    list.push(ConnectedDevice {
                                        conn_id,
                                        name,
                                        ip: peer_ip.clone(),
                                        connection_type: conn_type.clone(),
                                        battery_pct: None,
                                        battery_charging: None,
                                    });
                                    empty
                                };
                                on_clients_changed(if was_empty { Some(true) } else { None });
                                let ack = serde_json::to_string(&ServerMessage::Ack { ref_type: "auth".into() })?;
                                ws.send(Message::Text(ack.into())).await?;
                                if !sharing_paused.load(Ordering::Relaxed) {
                                    send_initial_snapshot(&mut ws, &snapshot).await?;
                                }
                            } else {
                                let err = serde_json::to_string(&ServerMessage::Error {
                                    code: "unauthorized".into(),
                                    message: "Invalid token".into(),
                                })?;
                                ws.send(Message::Text(err.into())).await?;
                                break;
                            }
                        }
                        Ok(ClientMessage::Ping { client_ts_ms }) => {
                            if authed {
                                let pong = serde_json::to_string(&ServerMessage::Pong {
                                    client_ts_ms,
                                    server_ts_ms: now_ms(),
                                })?;
                                ws.send(Message::Text(pong.into())).await?;
                            }
                        }
                        Ok(ClientMessage::Command { id, value }) => {
                            if !authed {
                                continue;
                            }
                            if id == "unpair_self" {
                                if let Some(ref tok) = session_token {
                                    let mut sec = security.lock().await;
                                    sec.revoke_device(tok);
                                }
                                let _ = ws.close(None).await;
                                break;
                            }
                            if id == "top_processes" {
                                let metric = value
                                    .as_ref()
                                    .and_then(|v| v.as_str())
                                    .unwrap_or("cpu")
                                    .to_string();
                                let m_clone = metric.clone();
                                let items = tokio::task::spawn_blocking(move || {
                                    crate::deck_controls::sample_top_processes(&m_clone)
                                })
                                .await
                                .unwrap_or_default();
                                let msg = ServerMessage::TopProcesses { metric, items };
                                ws.send(Message::Text(serde_json::to_string(&msg)?.into())).await?;
                                continue;
                            }

                            let handled = match id.as_str() {
                                "media_play_pause" => media_cmd_tx.send(MediaCommand::PlayPause).is_ok(),
                                "media_next" => media_cmd_tx.send(MediaCommand::Next).is_ok(),
                                "media_prev" => media_cmd_tx.send(MediaCommand::Prev).is_ok(),
                                "media_toggle_shuffle" => media_cmd_tx.send(MediaCommand::ToggleShuffle).is_ok(),
                                "media_cycle_repeat" => media_cmd_tx.send(MediaCommand::CycleRepeat).is_ok(),
                                "media_seek" => value
                                    .and_then(|v| v.as_u64())
                                    .map(|ms| media_cmd_tx.send(MediaCommand::Seek(ms)).is_ok())
                                    .unwrap_or(false),
                                "volume_set" => value
                                    .and_then(|v| v.as_u64())
                                    .map(|p| audio_cmd_tx.send(AudioCommand::SetMaster(p.min(100) as u8)).is_ok())
                                    .unwrap_or(false),
                                "volume_step" => value
                                    .and_then(|v| v.as_i64())
                                    .map(|d| audio_cmd_tx.send(AudioCommand::StepMaster(d.clamp(-50, 50) as i8)).is_ok())
                                    .unwrap_or(false),
                                "volume_toggle_mute" => audio_cmd_tx.send(AudioCommand::ToggleMute).is_ok(),
                                "mic_toggle_mute" => audio_cmd_tx.send(AudioCommand::ToggleMicMute).is_ok(),
                                "app_volume_set" => value
                                    .as_ref()
                                    .and_then(|v| {
                                        let app_id = v.get("id")?.as_str()?.to_string();
                                        let vol = v.get("volume")?.as_u64()?.min(100) as u8;
                                        Some(
                                            audio_cmd_tx
                                                .send(AudioCommand::SetAppVolume {
                                                    id: app_id,
                                                    volume: vol,
                                                })
                                                .is_ok(),
                                        )
                                    })
                                    .unwrap_or(false),
                                "app_toggle_mute" => value
                                    .as_ref()
                                    .and_then(|v| {
                                        v.as_str()
                                            .or_else(|| v.get("id").and_then(|x| x.as_str()))
                                            .map(|s| s.to_string())
                                    })
                                    .map(|app_id| {
                                        audio_cmd_tx
                                            .send(AudioCommand::ToggleAppMute { id: app_id })
                                            .is_ok()
                                    })
                                    .unwrap_or(false),
                                "deck_trigger" => value
                                    .as_ref()
                                    .and_then(|v| {
                                        if let Some(s) = v.as_str() {
                                            Some((s.to_string(), false, false))
                                        } else {
                                            let bid = v.get("button_id")?.as_str()?.to_string();
                                            let conf = v
                                                .get("confirmed")
                                                .and_then(|c| c.as_bool())
                                                .unwrap_or(false);
                                            let new_win = v
                                                .get("new_window")
                                                .and_then(|c| c.as_bool())
                                                .unwrap_or(false);
                                            Some((bid, conf, new_win))
                                        }
                                    })
                                    .map(|(button_id, confirmed, new_window)| {
                                        deck_cmd_tx
                                            .send(PhoneDeckCommand::Trigger {
                                                button_id,
                                                confirmed,
                                                new_window,
                                            })
                                            .is_ok()
                                    })
                                    .unwrap_or(false),
                                "deck_set_profile" => value
                                    .as_ref()
                                    .and_then(|v| {
                                        v.as_str()
                                            .or_else(|| v.get("profile").and_then(|x| x.as_str()))
                                            .map(|s| s.to_string())
                                    })
                                    .map(|profile| {
                                        deck_cmd_tx
                                            .send(PhoneDeckCommand::SetProfile(profile))
                                            .is_ok()
                                    })
                                    .unwrap_or(false),
                                "auto_context_toggle" => {
                                    let next_en = value
                                        .as_ref()
                                        .and_then(|v| v.as_bool())
                                        .unwrap_or(true);
                                    deck_cmd_tx
                                        .send(PhoneDeckCommand::SetAutoContextEnabled(next_en))
                                        .is_ok()
                                }
                                "auto_context_resume" => deck_cmd_tx
                                    .send(PhoneDeckCommand::ResumeAutoContext)
                                    .is_ok(),
                                "display_mode" => value
                                    .as_ref()
                                    .and_then(|v| v.as_str())
                                    .map(|m| {
                                        let ok = system_telemetry::switch_display_mode(m).is_ok();
                                        if ok {
                                            crate::deck_controls::invalidate_display_cache();
                                            tokio::spawn(async {
                                                tokio::time::sleep(std::time::Duration::from_millis(1200)).await;
                                                crate::deck_controls::invalidate_display_cache();
                                            });
                                        }
                                        ok
                                    })
                                    .unwrap_or(false),
                                "display_brightness" => value
                                    .as_ref()
                                    .and_then(|v| {
                                        let target = v.get("target")?.as_str()?;
                                        let pct = v.get("value")?.as_u64()?.min(100) as u8;
                                        let mode = v
                                            .get("linked_mode")
                                            .and_then(|x| x.as_str())
                                            .unwrap_or("offset");
                                        Some(crate::deck_controls::set_monitor_brightness(
                                            target, pct, mode,
                                        ))
                                    })
                                    .unwrap_or(false),
                                "night_light_toggle"
                                | "dnd_toggle"
                                | "power_mode_cycle"
                                | "audio_output_cycle"
                                | "screen_snip"
                                | "lock_pc" => crate::deck_controls::handle_deck_system_command(&id),
                                "window_focus" => value
                                    .as_ref()
                                    .and_then(|v| v.as_i64())
                                    .map(|h| {
                                        system_telemetry::focus_window(h as isize);
                                        true
                                    })
                                    .unwrap_or(false),
                                "window_close" => value
                                    .as_ref()
                                    .and_then(|v| v.as_i64())
                                    .map(|h| {
                                        system_telemetry::close_window(h as isize);
                                        true
                                    })
                                    .unwrap_or(false),
                                "numpad_key" => value
                                    .as_ref()
                                    .and_then(|v| v.as_str())
                                    .map(system_telemetry::send_numpad_key)
                                    .unwrap_or(false),
                                "clipboard_set" => value
                                    .as_ref()
                                    .and_then(|v| v.as_str())
                                    .map(|txt| {
                                        system_telemetry::set_pc_clipboard_text(txt);
                                        true
                                    })
                                    .unwrap_or(false),
                                _ => false,
                            };

                            let reply = if handled {
                                ServerMessage::Ack { ref_type: id }
                            } else {
                                ServerMessage::Error {
                                    code: "unknown_command".into(),
                                    message: format!("Unknown or invalid command: {id}"),
                                }
                            };
                            ws.send(Message::Text(serde_json::to_string(&reply)?.into())).await?;
                        }
                        Ok(ClientMessage::DeviceStatus { battery_pct, charging }) => {
                            if !authed {
                                continue;
                            }
                            let clamped = battery_pct.map(|p| p.min(100));
                            let mut changed = false;
                            {
                                let mut list = connected.write().await;
                                if let Some(dev) = list.iter_mut().find(|d| d.conn_id == conn_id) {
                                    let next_charging = clamped.map(|_| charging);
                                    if dev.battery_pct != clamped || dev.battery_charging != next_charging {
                                        dev.battery_pct = clamped;
                                        dev.battery_charging = next_charging;
                                        changed = true;
                                    }
                                }
                            }
                            if changed {
                                on_clients_changed(None);
                            }
                        }
                        Err(_) => {}
                    }
                } else if matches!(msg, Message::Close(_)) {
                    break;
                }
            }
            evt = broadcast_rx.recv(), if authed => {
                match evt {
                    Ok(server_msg) => {
                        if matches!(&server_msg, ServerMessage::Error { code, .. } if code == "device_revoked") {
                            let still_valid = if let Some(ref tok) = session_token {
                                let sec = security.lock().await;
                                sec.is_valid_token(tok)
                            } else {
                                false
                            };
                            if !still_valid {
                                let kick = serde_json::to_string(&ServerMessage::Error {
                                    code: "unauthorized".into(),
                                    message: "Device unpaired from PC".into(),
                                })?;
                                let _ = ws.send(Message::Text(kick.into())).await;
                                let _ = ws.close(None).await;
                                break;
                            }
                            continue;
                        }
                        if !sharing_paused.load(Ordering::Relaxed) {
                            let json = serde_json::to_string(&server_msg)?;
                            ws.send(Message::Text(json.into())).await?;
                        }
                    }
                    Err(broadcast::error::RecvError::Lagged(skipped)) => {
                        if !logged_lag {
                            eprintln!("[Client {peer}] broadcast lagged by {skipped} message(s); pushing fresh snapshot");
                            logged_lag = true;
                        }
                        let still_valid = if let Some(ref tok) = session_token {
                            let sec = security.lock().await;
                            sec.is_valid_token(tok)
                        } else {
                            false
                        };
                        if !still_valid {
                            let _ = ws.close(None).await;
                            break;
                        }
                        if !sharing_paused.load(Ordering::Relaxed) {
                            send_initial_snapshot(&mut ws, &snapshot).await?;
                        }
                    }
                    Err(broadcast::error::RecvError::Closed) => break,
                }
            }
        }
    }

    Ok(())
}

async fn send_initial_snapshot<S>(
    ws: &mut tokio_tungstenite::WebSocketStream<S>,
    snapshot: &Arc<RwLock<MediaSnapshot>>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>>
where
    S: tokio::io::AsyncRead + tokio::io::AsyncWrite + Unpin,
{
    let snap = snapshot.read().await.clone();
    let track_dur_ms = match &snap.track {
        Some(ServerMessage::Track { duration_ms, .. }) => *duration_ms,
        _ => 0,
    };
    if let Some(t) = snap.track {
        ws.send(Message::Text(serde_json::to_string(&t)?.into())).await?;
    }
    if let Some(th) = snap.thumb {
        ws.send(Message::Text(serde_json::to_string(&th)?.into())).await?;
    }
    if let Some(mut pb) = snap.playback {
        if let ServerMessage::Playback {
            ref state,
            ref mut position_ms,
            rate,
            ref mut updated_at_ms,
            ..
        } = pb
        {
            let now = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis() as i64)
                .unwrap_or(0);
            if state == "playing" && *updated_at_ms > 0 && now > *updated_at_ms {
                let elapsed = (now - *updated_at_ms) as f64;
                let eff_rate = if rate > 0.0 { rate } else { 1.0 };
                let mut next_pos = position_ms.saturating_add((elapsed * eff_rate).round() as u64);
                if track_dur_ms > 0 && next_pos > track_dur_ms {
                    next_pos = track_dur_ms;
                }
                *position_ms = next_pos;
                *updated_at_ms = now;
            }
        }
        ws.send(Message::Text(serde_json::to_string(&pb)?.into())).await?;
    }
    if let Some(vol) = snap.volume {
        ws.send(Message::Text(serde_json::to_string(&vol)?.into())).await?;
    }
    if let Some(toggles) = snap.system_toggles {
        ws.send(Message::Text(serde_json::to_string(&toggles)?.into())).await?;
    }
    if let Some(mixer) = snap.audio_mixer {
        ws.send(Message::Text(serde_json::to_string(&mixer)?.into())).await?;
    }
    if let Some(deck) = snap.deck_sync {
        ws.send(Message::Text(serde_json::to_string(&deck)?.into())).await?;
    }
    if let Some(cw) = snap.clock_weather {
        ws.send(Message::Text(serde_json::to_string(&cw)?.into())).await?;
    }
    if let Some(st) = snap.system_stats {
        ws.send(Message::Text(serde_json::to_string(&st)?.into())).await?;
    }
    if let Some(wl) = snap.windows_list {
        ws.send(Message::Text(serde_json::to_string(&wl)?.into())).await?;
    }
    if let Some(cb) = snap.clipboard_sync {
        ws.send(Message::Text(serde_json::to_string(&cb)?.into())).await?;
    }
    if let Some(nf) = snap.notification_feed {
        ws.send(Message::Text(serde_json::to_string(&nf)?.into())).await?;
    }
    if let Some(lyr) = snap.local_lyrics {
        ws.send(Message::Text(serde_json::to_string(&lyr)?.into())).await?;
    }
    if let Some(ac) = crate::auto_context::latest_state_msg() {
        ws.send(Message::Text(serde_json::to_string(&ac)?.into())).await?;
    }
    // Resend the persisted Faces deck automatically whenever a phone connects/reconnects.
    let deck_path = SecurityState::data_dir().join("faces_deck.json");
    if let Ok(faces_json) = std::fs::read_to_string(&deck_path) {
        if faces_json.trim().starts_with('[') {
            for msg in crate::protocol::build_faces_deck_messages(&faces_json) {
                ws.send(Message::Text(serde_json::to_string(&msg)?.into())).await?;
            }
        }
    }
    Ok(())
}
