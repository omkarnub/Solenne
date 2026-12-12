use crate::audio::AudioCommand;
use crate::media::{MediaCommand, MediaSnapshot};
use crate::protocol::{ClientMessage, ServerMessage, PROTOCOL_VERSION};
use crate::security::{is_private_or_loopback, SecurityState};
use futures_util::{SinkExt, StreamExt};
use mdns_sd::{ServiceDaemon, ServiceInfo};
use std::net::SocketAddr;
use std::sync::{mpsc as std_mpsc, Arc};
use std::time::{SystemTime, UNIX_EPOCH};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{broadcast, mpsc, Mutex, RwLock};
use tokio_rustls::TlsAcceptor;
use tokio_tungstenite::tungstenite::Message;

pub const WS_PORT: u16 = 9443;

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

pub async fn run_ws_server(
    tls_config: Arc<rustls::ServerConfig>,
    security: Arc<Mutex<SecurityState>>,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    broadcast_tx: broadcast::Sender<ServerMessage>,
    media_cmd_tx: mpsc::UnboundedSender<MediaCommand>,
    audio_cmd_tx: std_mpsc::Sender<AudioCommand>,
) -> std::io::Result<()> {
    let addr = format!("0.0.0.0:{WS_PORT}");
    let listener = TcpListener::bind(&addr).await?;
    let acceptor = TlsAcceptor::from(tls_config);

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

        let acceptor = acceptor.clone();
        let security = security.clone();
        let snapshot = snapshot.clone();
        let rx = broadcast_tx.subscribe();
        let media_cmd_tx = media_cmd_tx.clone();
        let audio_cmd_tx = audio_cmd_tx.clone();

        tokio::spawn(async move {
            if let Err(e) = handle_client(
                stream,
                peer,
                acceptor,
                security,
                snapshot,
                rx,
                media_cmd_tx,
                audio_cmd_tx,
            )
            .await
            {
                eprintln!("[Client {peer}] disconnected: {e}");
            }
        });
    }
}

#[allow(clippy::too_many_arguments)]
async fn handle_client(
    stream: TcpStream,
    peer: SocketAddr,
    acceptor: TlsAcceptor,
    security: Arc<Mutex<SecurityState>>,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    mut broadcast_rx: broadcast::Receiver<ServerMessage>,
    media_cmd_tx: mpsc::UnboundedSender<MediaCommand>,
    audio_cmd_tx: std_mpsc::Sender<AudioCommand>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    let tls_stream = acceptor.accept(stream).await?;
    let mut ws = tokio_tungstenite::accept_async(tls_stream).await?;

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

    loop {
        tokio::select! {
            incoming = ws.next() => {
                let Some(frame) = incoming else { break; };
                let msg = frame?;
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
                                    println!("[Pair] Paired device '{device_name}' ({peer})");
                                    let reply = serde_json::to_string(&ServerMessage::PairOk { token })?;
                                    ws.send(Message::Text(reply.into())).await?;
                                    send_initial_snapshot(&mut ws, &snapshot).await?;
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
                            let ok = security.lock().await.is_valid_token(&token);
                            if ok {
                                authed = true;
                                println!("[Auth] Connected {peer}");
                                let ack = serde_json::to_string(&ServerMessage::Ack { ref_type: "auth".into() })?;
                                ws.send(Message::Text(ack.into())).await?;
                                send_initial_snapshot(&mut ws, &snapshot).await?;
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
                        Err(_) => {}
                    }
                } else if matches!(msg, Message::Close(_)) {
                    break;
                }
            }
            evt = broadcast_rx.recv(), if authed => {
                if let Ok(server_msg) = evt {
                    let json = serde_json::to_string(&server_msg)?;
                    ws.send(Message::Text(json.into())).await?;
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
    if let Some(t) = snap.track {
        ws.send(Message::Text(serde_json::to_string(&t)?.into())).await?;
    }
    if let Some(th) = snap.thumb {
        ws.send(Message::Text(serde_json::to_string(&th)?.into())).await?;
    }
    if let Some(pb) = snap.playback {
        ws.send(Message::Text(serde_json::to_string(&pb)?.into())).await?;
    }
    if let Some(vol) = snap.volume {
        ws.send(Message::Text(serde_json::to_string(&vol)?.into())).await?;
    }
    Ok(())
}
