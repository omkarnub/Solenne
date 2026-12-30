use crate::audio::AudioCommand;
use crate::media::{MediaCommand, MediaSnapshot};
use crate::protocol::{ClientMessage, ServerMessage, PROTOCOL_VERSION};
use crate::security::{
    is_private_or_loopback, random_hex, sanitize_device_name,
    PendingPairApprovalInfo, SecurityState,
};
use crate::system_telemetry;
use futures_util::{SinkExt, StreamExt};
use mdns_sd::{ServiceDaemon, ServiceInfo};
use serde::Serialize;
use std::collections::HashMap;
use std::net::{IpAddr, SocketAddr};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{mpsc as std_mpsc, Arc};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{broadcast, mpsc, oneshot, watch, Mutex, RwLock};
use tokio_rustls::TlsAcceptor;
use tokio_tungstenite::tungstenite::protocol::WebSocketConfig;
use tokio_tungstenite::tungstenite::Message;

static NEXT_CONN_ID: AtomicU64 = AtomicU64::new(1);
static STATS_SUBSCRIBED: AtomicBool = AtomicBool::new(false);

pub fn is_stats_subscribed() -> bool {
    STATS_SUBSCRIBED.load(Ordering::Relaxed)
}

pub fn set_stats_subscribed(subscribed: bool) {
    STATS_SUBSCRIBED.store(subscribed, Ordering::Relaxed);
}

pub const WS_PORT: u16 = 9443;
const MAX_UNAUTHED_CONNS: usize = 16;
const MAX_UNAUTHED_PER_IP: usize = 6;
const MAX_AUTHED_CONNS: usize = 1;
const MAX_AUTHED_PER_DEVICE: usize = 1;
const MAX_PENDING_APPROVALS: usize = 4;
const MAX_MALFORMED_FRAMES: u32 = 3;
const MAX_WS_MESSAGE_BYTES: usize = 256 * 1024;
const MAX_WS_FRAME_BYTES: usize = 128 * 1024;
const MAX_CLIPBOARD_SET_BYTES: usize = 64 * 1024;
const MAX_STRING_ARG_BYTES: usize = 256;
const HANDSHAKE_TIMEOUT: Duration = Duration::from_secs(10);
const AUTH_TIMEOUT: Duration = Duration::from_secs(15);
const PENDING_APPROVAL_TIMEOUT: Duration = Duration::from_secs(60);
const WS_WRITE_TIMEOUT: Duration = Duration::from_secs(12);

#[derive(Debug, Clone)]
pub enum PhoneDeckCommand {
    /// Note: `confirmed` is intentionally NOT accepted from the phone!
    Trigger {
        button_id: String,
        new_window: bool,
        reply_tx: mpsc::Sender<ServerMessage>,
    },
    SetProfile(String),
    SetAutoContextEnabled(bool),
    ResumeAutoContext,
    UpdatePhoneSettings(crate::pc_settings::PhoneDockSettings),
}

#[derive(Debug, Clone, Serialize)]
pub struct ConnectedDevice {
    #[serde(skip)]
    pub conn_id: u64,
    #[serde(skip)]
    #[allow(dead_code)]
    pub device_id: String,
    pub name: String,
    pub ip: String,
    pub connection_type: String, // "USB" | "Wi-Fi"
    pub battery_pct: Option<u8>,
    pub battery_charging: Option<bool>,
}

pub struct PendingPairEntry {
    pub info: PendingPairApprovalInfo,
    pub device_name: String,
    #[allow(dead_code)]
    pub peer_ip: IpAddr,
    pub expires_at: Instant,
    pub reply_tx: oneshot::Sender<Option<(String, String, i64)>>,
}

pub type PendingApprovalsMap = Arc<Mutex<HashMap<String, PendingPairEntry>>>;

struct RateLimiter {
    tokens: f64,
    capacity: f64,
    refill_per_sec: f64,
    last_refill: Instant,
    last_top_procs: Option<Instant>,
    last_display_mode: Option<Instant>,
}

impl RateLimiter {
    fn new() -> Self {
        Self {
            tokens: 120.0,
            capacity: 120.0,
            refill_per_sec: 60.0,
            last_refill: Instant::now(),
            last_top_procs: None,
            last_display_mode: None,
        }
    }

    fn allow_command(&mut self) -> bool {
        let now = Instant::now();
        let elapsed = now.saturating_duration_since(self.last_refill).as_secs_f64();
        self.last_refill = now;
        self.tokens = (self.tokens + elapsed * self.refill_per_sec).min(self.capacity);
        if self.tokens >= 1.0 {
            self.tokens -= 1.0;
            true
        } else {
            false
        }
    }

    fn allow_top_processes(&mut self) -> bool {
        static GLOBAL_LAST_TOP_PROCS: std::sync::OnceLock<std::sync::Mutex<Option<Instant>>> =
            std::sync::OnceLock::new();
        let now = Instant::now();
        let lock = GLOBAL_LAST_TOP_PROCS.get_or_init(|| std::sync::Mutex::new(None));
        if let Ok(mut g) = lock.lock() {
            if let Some(prev) = *g {
                if now.saturating_duration_since(prev) < Duration::from_secs(2) {
                    return false;
                }
            }
            *g = Some(now);
            self.last_top_procs = Some(now);
            return true;
        }
        false
    }

    fn allow_display_mode(&mut self) -> bool {
        static GLOBAL_LAST_DISPLAY_MODE: std::sync::OnceLock<std::sync::Mutex<Option<Instant>>> =
            std::sync::OnceLock::new();
        let now = Instant::now();
        let lock = GLOBAL_LAST_DISPLAY_MODE.get_or_init(|| std::sync::Mutex::new(None));
        if let Ok(mut g) = lock.lock() {
            if let Some(prev) = *g {
                if now.saturating_duration_since(prev) < Duration::from_secs(2) {
                    return false;
                }
            }
            *g = Some(now);
            self.last_display_mode = Some(now);
            return true;
        }
        false
    }
}

struct IpConnGuard {
    map: Arc<Mutex<HashMap<IpAddr, usize>>>,
    ip: IpAddr,
    active: bool,
}

impl IpConnGuard {
    async fn try_acquire(map: Arc<Mutex<HashMap<IpAddr, usize>>>, ip: IpAddr, max: usize) -> Option<Self> {
        let mut g = map.lock().await;
        let cnt = g.entry(ip).or_insert(0);
        if *cnt >= max {
            return None;
        }
        *cnt += 1;
        Some(Self { map: map.clone(), ip, active: true })
    }

    async fn release(mut self) {
        if self.active {
            self.active = false;
            let mut g = self.map.lock().await;
            if let Some(c) = g.get_mut(&self.ip) {
                *c = c.saturating_sub(1);
                if *c == 0 {
                    g.remove(&self.ip);
                }
            }
        }
    }
}

impl Drop for IpConnGuard {
    fn drop(&mut self) {
        if self.active {
            let map = self.map.clone();
            let ip = self.ip;
            self.active = false;
            if let Ok(rt) = tokio::runtime::Handle::try_current() {
                rt.spawn(async move {
                    let mut g = map.lock().await;
                    if let Some(c) = g.get_mut(&ip) {
                        *c = c.saturating_sub(1);
                        if *c == 0 {
                            g.remove(&ip);
                        }
                    }
                });
            }
        }
    }
}

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn ws_server_config() -> WebSocketConfig {
    let mut cfg = WebSocketConfig::default();
    cfg.max_message_size = Some(MAX_WS_MESSAGE_BYTES);
    cfg.max_frame_size = Some(MAX_WS_FRAME_BYTES);
    cfg.max_write_buffer_size = 2 * 1024 * 1024;
    cfg
}

async fn send_ws_json<S>(
    ws: &mut tokio_tungstenite::WebSocketStream<S>,
    msg: &ServerMessage,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>>
where
    S: tokio::io::AsyncRead + tokio::io::AsyncWrite + Unpin,
{
    let txt = serde_json::to_string(msg)?;
    tokio::time::timeout(WS_WRITE_TIMEOUT, ws.send(Message::Text(txt.into())))
        .await
        .map_err(|_| "WebSocket send timed out")??;
    Ok(())
}

pub fn start_mdns(cert_fp: &str) -> Option<ServiceDaemon> {
    let mdns = ServiceDaemon::new().ok()?;
    let host_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "Solenne-PC".into());
    let host_fqdn = format!("{host_name}.local.");
    // Advertise the full 64-hex SHA-256 certificate fingerprint (fits well inside 255-byte TXT record).
    let properties = [("v", "2"), ("fp", cert_fp)];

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
    pending_approvals: PendingApprovalsMap,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    connected: Arc<RwLock<Vec<ConnectedDevice>>>,
    sharing_paused: Arc<AtomicBool>,
    share_song_info: Arc<AtomicBool>,
    revoke_tx: watch::Sender<u64>,
    revoke_rx: watch::Receiver<u64>,
    on_clients_changed: Arc<dyn Fn() + Send + Sync>,
    broadcast_tx: broadcast::Sender<ServerMessage>,
    media_cmd_tx: mpsc::Sender<MediaCommand>,
    audio_cmd_tx: std_mpsc::SyncSender<AudioCommand>,
    deck_cmd_tx: mpsc::Sender<PhoneDeckCommand>,
) -> std::io::Result<()> {
    let addr = format!("0.0.0.0:{WS_PORT}");
    let listener = TcpListener::bind(&addr).await?;
    let acceptor = TlsAcceptor::from(tls_config);
    let unauthed_sem = Arc::new(tokio::sync::Semaphore::new(MAX_UNAUTHED_CONNS));
    let unauthed_per_ip: Arc<Mutex<HashMap<IpAddr, usize>>> = Arc::new(Mutex::new(HashMap::new()));
    let conn_evictors: Arc<Mutex<HashMap<u64, oneshot::Sender<()>>>> = Arc::new(Mutex::new(HashMap::new()));

    println!("[Server] Listening on wss://{addr}");

    loop {
        let (stream, peer) = match listener.accept().await {
            Ok(v) => v,
            Err(e) => {
                eprintln!("[Server] Accept error: {e}");
                continue;
            }
        };
        let _ = stream.set_nodelay(true);

        if !is_private_or_loopback(peer.ip()) {
            #[cfg(debug_assertions)]
            eprintln!("[Server] Rejected non-LAN connection from {peer}");
            continue;
        }

        let Ok(unauthed_permit) = unauthed_sem.clone().try_acquire_owned() else {
            #[cfg(debug_assertions)]
            eprintln!("[Server] Rejected connection: too many unauthenticated sockets");
            continue;
        };

        let Some(ip_guard) =
            IpConnGuard::try_acquire(unauthed_per_ip.clone(), peer.ip(), MAX_UNAUTHED_PER_IP).await
        else {
            #[cfg(debug_assertions)]
            eprintln!("[Server] Rejected connection from {peer}: per-IP unauthed cap reached");
            continue;
        };

        let acceptor = acceptor.clone();
        let security = security.clone();
        let pending_approvals = pending_approvals.clone();
        let snapshot = snapshot.clone();
        let connected = connected.clone();
        let sharing_paused = sharing_paused.clone();
        let share_song_info = share_song_info.clone();
        let revoke_tx = revoke_tx.clone();
        let revoke_rx = revoke_rx.clone();
        let on_clients_changed = on_clients_changed.clone();
        let rx = broadcast_tx.subscribe();
        let media_cmd_tx = media_cmd_tx.clone();
        let audio_cmd_tx = audio_cmd_tx.clone();
        let deck_cmd_tx = deck_cmd_tx.clone();
        let conn_evictors = conn_evictors.clone();

        tokio::spawn(async move {
            let conn_id = NEXT_CONN_ID.fetch_add(1, Ordering::Relaxed);
            let res = handle_client(
                conn_id,
                stream,
                peer,
                acceptor,
                Some(unauthed_permit),
                Some(ip_guard),
                security,
                pending_approvals.clone(),
                snapshot,
                connected.clone(),
                conn_evictors.clone(),
                sharing_paused,
                share_song_info,
                revoke_tx,
                revoke_rx,
                on_clients_changed.clone(),
                rx,
                media_cmd_tx,
                audio_cmd_tx,
                deck_cmd_tx,
            )
            .await;

            conn_evictors.lock().await.remove(&conn_id);

            // Remove ONLY this specific socket's entry.
            {
                let mut list = connected.write().await;
                let before = list.len();
                list.retain(|d| d.conn_id != conn_id);
                if list.len() != before {
                    let now_empty = list.is_empty();
                    drop(list);
                    if now_empty {
                        set_stats_subscribed(false);
                    }
                    on_clients_changed();
                }
            }

            #[cfg(debug_assertions)]
            if let Err(e) = res {
                eprintln!("[Client {peer}] disconnected: {e}");
            }
            #[cfg(not(debug_assertions))]
            let _ = res;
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
    mut ip_guard: Option<IpConnGuard>,
    security: Arc<Mutex<SecurityState>>,
    pending_approvals: PendingApprovalsMap,
    snapshot: Arc<RwLock<MediaSnapshot>>,
    connected: Arc<RwLock<Vec<ConnectedDevice>>>,
    conn_evictors: Arc<Mutex<HashMap<u64, oneshot::Sender<()>>>>,
    sharing_paused: Arc<AtomicBool>,
    share_song_info: Arc<AtomicBool>,
    revoke_tx: watch::Sender<u64>,
    mut revoke_rx: watch::Receiver<u64>,
    on_clients_changed: Arc<dyn Fn() + Send + Sync>,
    mut broadcast_rx: broadcast::Receiver<ServerMessage>,
    media_cmd_tx: mpsc::Sender<MediaCommand>,
    audio_cmd_tx: std_mpsc::SyncSender<AudioCommand>,
    deck_cmd_tx: mpsc::Sender<PhoneDeckCommand>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    let tls_stream = tokio::time::timeout(HANDSHAKE_TIMEOUT, acceptor.accept(stream))
        .await
        .map_err(|_| "TLS handshake timed out")??;
    let mut ws = tokio::time::timeout(
        HANDSHAKE_TIMEOUT,
        tokio_tungstenite::accept_async_with_config(tls_stream, Some(ws_server_config())),
    )
    .await
    .map_err(|_| "WebSocket handshake timed out")??;

    let (cert_fp, server_name) = {
        let sec = security.lock().await;
        let name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "Solenne PC".into());
        (sec.cert_fp.clone(), name)
    };
    let server_nonce = random_hex(16);

    send_ws_json(
        &mut ws,
        &ServerMessage::Hello {
            version: PROTOCOL_VERSION,
            server_name,
            cert_fp,
            server_nonce: server_nonce.clone(),
        },
    )
    .await?;

    let (reply_tx, mut reply_rx) = mpsc::channel::<ServerMessage>(8);
    let (evict_tx, mut evict_rx) = oneshot::channel::<()>();
    let mut evict_tx = Some(evict_tx);
    let mut authed = false;
    let mut device_id: Option<String> = None;
    let mut logged_lag = false;
    let mut malformed_count: u32 = 0;
    let mut pending_id: Option<String> = None;
    let mut pending_approval_rx: Option<oneshot::Receiver<Option<(String, String, i64)>>> = None;
    let auth_deadline = Instant::now() + AUTH_TIMEOUT;
    let mut last_seen = Instant::now();
    let mut heartbeat = tokio::time::interval(Duration::from_secs(5));
    heartbeat.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
    let mut rate_limiter = RateLimiter::new();
    let peer_ip = peer.ip().to_string();
    let conn_type = if peer.ip().is_loopback() {
        "USB".to_string()
    } else {
        "Wi-Fi".to_string()
    };

    // Admit authenticated connection under strict 1-phone <-> 1-PC model, evicting any stale socket.
    async fn admit_authed(
        connected: &Arc<RwLock<Vec<ConnectedDevice>>>,
        conn_evictors: &Arc<Mutex<HashMap<u64, oneshot::Sender<()>>>>,
        evict_tx: &mut Option<oneshot::Sender<()>>,
        conn_id: u64,
        dev_id: &str,
        dev_name: &str,
        peer_ip: &str,
        conn_type: &str,
    ) -> Result<(), &'static str> {
        let _ = (MAX_AUTHED_CONNS, MAX_AUTHED_PER_DEVICE);
        let evicted_ids: Vec<u64> = {
            let mut list = connected.write().await;
            let old_ids: Vec<u64> = list.iter().map(|d| d.conn_id).filter(|&id| id != conn_id).collect();
            list.clear();
            list.push(ConnectedDevice {
                conn_id,
                device_id: dev_id.to_string(),
                name: dev_name.to_string(),
                ip: peer_ip.to_string(),
                connection_type: conn_type.to_string(),
                battery_pct: None,
                battery_charging: None,
            });
            old_ids
        };
        let mut evictors = conn_evictors.lock().await;
        for old_id in evicted_ids {
            if let Some(tx) = evictors.remove(&old_id) {
                let _ = tx.send(());
            }
        }
        if let Some(tx) = evict_tx.take() {
            evictors.insert(conn_id, tx);
        }
        Ok(())
    }

    loop {
        let has_pending = pending_approval_rx.is_some();
        let pending_wait = async {
            if let Some(rx) = pending_approval_rx.as_mut() {
                rx.await
            } else {
                std::future::pending().await
            }
        };

        tokio::select! {
            _ = &mut evict_rx => {
                let _ = ws.close(None).await;
                break;
            }
            _ = heartbeat.tick() => {
                if !authed && !has_pending && Instant::now() >= auth_deadline {
                    let _ = ws.close(None).await;
                    break;
                }
                if has_pending {
                    if let Some(ref pid) = pending_id {
                        let expired = {
                            let map = pending_approvals.lock().await;
                            map.get(pid).map(|e| Instant::now() >= e.expires_at).unwrap_or(false)
                        };
                        if expired {
                            let mut map = pending_approvals.lock().await;
                            map.remove(pid);
                            drop(map);
                            pending_id = None;
                            let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                code: "pair_failed".into(),
                                message: "Pairing approval timed out on PC.".into(),
                            }).await;
                            on_clients_changed();
                            let _ = ws.close(None).await;
                            break;
                        }
                    }
                }
                if last_seen.elapsed() > Duration::from_secs(35) {
                    let _ = ws.close(None).await;
                    break;
                }
                if tokio::time::timeout(WS_WRITE_TIMEOUT, ws.send(Message::Ping(Vec::<u8>::new().into()))).await.is_err() {
                    break;
                }
            }
            approval = pending_wait, if has_pending => {
                pending_approval_rx = None;
                pending_id = None;
                match approval {
                    Ok(Some((dev_id, token, expires_at_ms))) => {
                        let dev_name = {
                            let sec = security.lock().await;
                            sec.list_paired_devices()
                                .into_iter()
                                .find(|d| d.id == dev_id)
                                .map(|d| d.name)
                                .unwrap_or_else(|| "Android".into())
                        };
                        if let Err(err_msg) = admit_authed(&connected, &conn_evictors, &mut evict_tx, conn_id, &dev_id, &dev_name, &peer_ip, &conn_type).await {
                            let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                code: "pair_failed".into(),
                                message: err_msg.into(),
                            }).await;
                            break;
                        }
                        authed = true;
                        device_id = Some(dev_id.clone());
                        unauthed_permit.take();
                        if let Some(g) = ip_guard.take() {
                            g.release().await;
                        }
                        on_clients_changed();
                        send_ws_json(&mut ws, &ServerMessage::PairOk {
                            token,
                            device_id: dev_id,
                            expires_at_ms,
                        }).await?;
                        if !sharing_paused.load(Ordering::Relaxed) {
                            send_initial_snapshot(&mut ws, &snapshot, share_song_info.load(Ordering::Relaxed)).await?;
                        }
                    }
                    _ => {
                        let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                            code: "pair_failed".into(),
                            message: "Pairing request rejected on PC.".into(),
                        }).await;
                        let _ = ws.close(None).await;
                        break;
                    }
                }
            }
            Some(direct_msg) = reply_rx.recv() => {
                send_ws_json(&mut ws, &direct_msg).await?;
            }
            rev = revoke_rx.changed(), if authed => {
                if rev.is_err() {
                    break;
                }
                let still_valid = if let Some(ref did) = device_id {
                    let sec = security.lock().await;
                    sec.is_valid_device_id(did)
                } else {
                    false
                };
                if !still_valid {
                    let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                        code: "unauthorized".into(),
                        message: "Device unpaired from PC".into(),
                    }).await;
                    let _ = ws.close(None).await;
                    break;
                }
            }
            incoming = ws.next() => {
                let Some(frame) = incoming else { break; };
                let msg = frame?;
                match msg {
                    Message::Pong(_) => {
                        // Only extend liveness on Pong once authenticated so unauthed sockets cannot stall forever.
                        if authed {
                            last_seen = Instant::now();
                        }
                        continue;
                    }
                    Message::Ping(data) => {
                        if authed {
                            last_seen = Instant::now();
                        }
                        let _ = tokio::time::timeout(WS_WRITE_TIMEOUT, ws.send(Message::Pong(data))).await;
                        continue;
                    }
                    Message::Close(_) => break,
                    Message::Binary(_) => {
                        let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                            code: "invalid_message".into(),
                            message: "Binary frames are not supported".into(),
                        }).await;
                        break;
                    }
                    Message::Text(txt) => {
                        if txt.len() > MAX_WS_MESSAGE_BYTES {
                            break;
                        }
                        let parsed = serde_json::from_str::<ClientMessage>(&txt);
                        let Ok(client_msg) = parsed else {
                            malformed_count = malformed_count.saturating_add(1);
                            if malformed_count >= MAX_MALFORMED_FRAMES {
                                break;
                            }
                            continue;
                        };
                        last_seen = Instant::now();
                        match client_msg {
                            ClientMessage::PairVerify { code, pair_secret, device_name, client_nonce } => {
                                if authed || pending_approval_rx.is_some() {
                                    let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                        code: "invalid_state".into(),
                                        message: "Already authenticated or awaiting approval".into(),
                                    }).await;
                                    continue;
                                }
                                let clean_name = sanitize_device_name(&device_name);
                                if !pair_secret.trim().is_empty() {
                                    // Path 1: Pinned QR pairing (128-bit single-use secret + full 64-hex cert_fp pinned by phone).
                                    let res = {
                                        let mut sec = security.lock().await;
                                        sec.verify_qr_secret(peer.ip(), &pair_secret, &clean_name)
                                    };
                                    match res {
                                        Ok((dev_id, token, expires_at_ms)) => {
                                            if let Err(err_msg) = admit_authed(&connected, &conn_evictors, &mut evict_tx, conn_id, &dev_id, &clean_name, &peer_ip, &conn_type).await {
                                                let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                                    code: "pair_failed".into(),
                                                    message: err_msg.into(),
                                                }).await;
                                                break;
                                            }
                                            authed = true;
                                            device_id = Some(dev_id.clone());
                                            unauthed_permit.take();
                                            if let Some(g) = ip_guard.take() {
                                                g.release().await;
                                            }
                                            on_clients_changed();
                                            send_ws_json(&mut ws, &ServerMessage::PairOk {
                                                token,
                                                device_id: dev_id,
                                                expires_at_ms,
                                            }).await?;
                                            if !sharing_paused.load(Ordering::Relaxed) {
                                                send_initial_snapshot(&mut ws, &snapshot, share_song_info.load(Ordering::Relaxed)).await?;
                                            }
                                        }
                                        Err(err_msg) => {
                                            let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                                code: "pair_failed".into(),
                                                message: err_msg.into(),
                                            }).await;
                                        }
                                    }
                                } else if peer.ip().is_loopback() && code.trim().is_empty() {
                                    // Path 1B: First-time USB (ADB loopback) auto-approve (physical cable = trusted).
                                    let (dev_id, token, expires_at_ms) = {
                                        let mut sec = security.lock().await;
                                        sec.issue_device_token(&clean_name)
                                    };
                                    if let Err(err_msg) = admit_authed(&connected, &conn_evictors, &mut evict_tx, conn_id, &dev_id, &clean_name, &peer_ip, &conn_type).await {
                                        let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                            code: "pair_failed".into(),
                                            message: err_msg.into(),
                                        }).await;
                                        break;
                                    }
                                    authed = true;
                                    device_id = Some(dev_id.clone());
                                    unauthed_permit.take();
                                    if let Some(g) = ip_guard.take() {
                                        g.release().await;
                                    }
                                    on_clients_changed();
                                    send_ws_json(&mut ws, &ServerMessage::PairOk {
                                        token,
                                        device_id: dev_id,
                                        expires_at_ms,
                                    }).await?;
                                    if !sharing_paused.load(Ordering::Relaxed) {
                                        send_initial_snapshot(&mut ws, &snapshot, share_song_info.load(Ordering::Relaxed)).await?;
                                    }
                                } else {
                                    // Path 2: Manual 6-digit pairing -> compute TLS-cert-bound SAS & require PC approval!
                                    let sas_res = {
                                        let mut sec = security.lock().await;
                                        sec.verify_manual_code_for_sas(peer.ip(), &code, &server_nonce, &client_nonce)
                                    };
                                    match sas_res {
                                        Ok(sas) => {
                                            let pid = random_hex(8);
                                            let (otx, orx) = oneshot::channel();
                                            let inserted = {
                                                let mut map = pending_approvals.lock().await;
                                                map.retain(|_, v| Instant::now() < v.expires_at);
                                                if map.len() >= MAX_PENDING_APPROVALS {
                                                    false
                                                } else {
                                                    map.insert(
                                                        pid.clone(),
                                                        PendingPairEntry {
                                                            info: PendingPairApprovalInfo {
                                                                pending_id: pid.clone(),
                                                                device_name: clean_name.clone(),
                                                                peer_ip: peer_ip.clone(),
                                                                sas: sas.clone(),
                                                                expires_in_secs: PENDING_APPROVAL_TIMEOUT.as_secs(),
                                                            },
                                                            device_name: clean_name,
                                                            peer_ip: peer.ip(),
                                                            expires_at: Instant::now() + PENDING_APPROVAL_TIMEOUT,
                                                            reply_tx: otx,
                                                        },
                                                    );
                                                    true
                                                }
                                            };
                                            if !inserted {
                                                let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                                    code: "pair_failed".into(),
                                                    message: "Too many pending pairing approvals on PC.".into(),
                                                }).await;
                                                continue;
                                            }
                                            pending_id = Some(pid);
                                            pending_approval_rx = Some(orx);
                                            on_clients_changed();
                                            send_ws_json(&mut ws, &ServerMessage::PairPending {
                                                sas,
                                                message: "Verify this code matches your PC and click Approve on PC.".into(),
                                            }).await?;
                                        }
                                        Err(err_msg) => {
                                            let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                                code: "pair_failed".into(),
                                                message: err_msg.into(),
                                            }).await;
                                        }
                                    }
                                }
                            }
                            ClientMessage::Auth { token } => {
                                if authed || pending_approval_rx.is_some() {
                                    continue;
                                }
                                let auth_res = {
                                    let mut sec = security.lock().await;
                                    sec.authenticate_token(&token)
                                };
                                if let Some(info) = auth_res {
                                    if let Err(err_msg) = admit_authed(&connected, &conn_evictors, &mut evict_tx, conn_id, &info.device_id, &info.name, &peer_ip, &conn_type).await {
                                        let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                            code: "pair_failed".into(),
                                            message: err_msg.into(),
                                        }).await;
                                        break;
                                    }
                                    authed = true;
                                    device_id = Some(info.device_id.clone());
                                    unauthed_permit.take();
                                    if let Some(g) = ip_guard.take() {
                                        g.release().await;
                                    }
                                    on_clients_changed();
                                    send_ws_json(&mut ws, &ServerMessage::Ack {
                                        ref_type: "auth".into(),
                                        device_id: Some(info.device_id),
                                        expires_at_ms: Some(info.expires_at_ms),
                                    }).await?;
                                    if !sharing_paused.load(Ordering::Relaxed) {
                                        send_initial_snapshot(&mut ws, &snapshot, share_song_info.load(Ordering::Relaxed)).await?;
                                    }
                                } else {
                                    let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                        code: "unauthorized".into(),
                                        message: "Invalid or expired token".into(),
                                    }).await;
                                    break;
                                }
                            }
                            ClientMessage::Ping { client_ts_ms } => {
                                if authed && rate_limiter.allow_command() {
                                    send_ws_json(&mut ws, &ServerMessage::Pong {
                                        client_ts_ms,
                                        server_ts_ms: now_ms(),
                                    }).await?;
                                }
                            }
                            ClientMessage::Command { id, value } => {
                                if !authed {
                                    continue;
                                }
                                let Some(ref did) = device_id else {
                                    break;
                                };
                                // Re-verify revocation status before processing any command.
                                {
                                    let sec = security.lock().await;
                                    if !sec.is_valid_device_id(did) {
                                        let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                            code: "unauthorized".into(),
                                            message: "Device unpaired from PC".into(),
                                        }).await;
                                        let _ = ws.close(None).await;
                                        break;
                                    }
                                }
                                if !rate_limiter.allow_command() {
                                    let _ = send_ws_json(&mut ws, &ServerMessage::Error {
                                        code: "rate_limited".into(),
                                        message: "Too many commands; slow down.".into(),
                                    }).await;
                                    continue;
                                }
                                if id.len() > 64 {
                                    continue;
                                }
                                if id == "unpair_self" {
                                    {
                                        let mut sec = security.lock().await;
                                        sec.revoke_device(did);
                                    }
                                    revoke_tx.send_modify(|v| *v = v.wrapping_add(1));
                                    let _ = ws.close(None).await;
                                    break;
                                }
                                if id == "rotate_token" {
                                    let rotated = {
                                        let mut sec = security.lock().await;
                                        sec.rotate_device_token(did)
                                    };
                                    if let Some((new_token, expires_at_ms)) = rotated {
                                        send_ws_json(&mut ws, &ServerMessage::TokenRotated {
                                            token: new_token,
                                            device_id: did.clone(),
                                            expires_at_ms,
                                        }).await?;
                                    }
                                    continue;
                                }
                                if id == "top_processes" {
                                    if !rate_limiter.allow_top_processes() {
                                        continue;
                                    }
                                    let metric = value
                                        .as_ref()
                                        .and_then(|v| v.as_str())
                                        .filter(|s| matches!(*s, "cpu" | "ram" | "memory"))
                                        .unwrap_or("cpu")
                                        .to_string();
                                    let m_clone = metric.clone();
                                    let items = tokio::task::spawn_blocking(move || {
                                        crate::deck_controls::sample_top_processes(&m_clone)
                                    })
                                    .await
                                    .unwrap_or_default();
                                    send_ws_json(&mut ws, &ServerMessage::TopProcesses { metric, items }).await?;
                                    continue;
                                }

                                let handled = match id.as_str() {
                                    "media_play_pause" => media_cmd_tx.try_send(MediaCommand::PlayPause).is_ok(),
                                    "media_next" => media_cmd_tx.try_send(MediaCommand::Next).is_ok(),
                                    "media_prev" => media_cmd_tx.try_send(MediaCommand::Prev).is_ok(),
                                    "media_toggle_shuffle" => media_cmd_tx.try_send(MediaCommand::ToggleShuffle).is_ok(),
                                    "media_cycle_repeat" => media_cmd_tx.try_send(MediaCommand::CycleRepeat).is_ok(),
                                    "media_seek" => value
                                        .and_then(|v| v.as_u64())
                                        .map(|ms| media_cmd_tx.try_send(MediaCommand::Seek(ms.min(86_400_000))).is_ok())
                                        .unwrap_or(false),
                                    "volume_set" => value
                                        .and_then(|v| v.as_u64())
                                        .map(|p| audio_cmd_tx.try_send(AudioCommand::SetMaster(p.min(100) as u8)).is_ok())
                                        .unwrap_or(false),
                                    "volume_step" => value
                                        .and_then(|v| v.as_i64())
                                        .map(|d| audio_cmd_tx.try_send(AudioCommand::StepMaster(d.clamp(-50, 50) as i8)).is_ok())
                                        .unwrap_or(false),
                                    "volume_toggle_mute" => audio_cmd_tx.try_send(AudioCommand::ToggleMute).is_ok(),
                                    "mic_toggle_mute" => audio_cmd_tx.try_send(AudioCommand::ToggleMicMute).is_ok(),
                                    "app_volume_set" => value
                                        .as_ref()
                                        .and_then(|v| {
                                            let app_id = v.get("id")?.as_str()?;
                                            if app_id.is_empty() || app_id.len() > MAX_STRING_ARG_BYTES {
                                                return None;
                                            }
                                            let vol = v.get("volume")?.as_u64()?.min(100) as u8;
                                            Some(
                                                audio_cmd_tx
                                                    .try_send(AudioCommand::SetAppVolume {
                                                        id: app_id.to_string(),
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
                                                .filter(|s| !s.is_empty() && s.len() <= MAX_STRING_ARG_BYTES)
                                                .map(|s| s.to_string())
                                        })
                                        .map(|app_id| {
                                            audio_cmd_tx
                                                .try_send(AudioCommand::ToggleAppMute { id: app_id })
                                                .is_ok()
                                        })
                                        .unwrap_or(false),
                                    "deck_trigger" => value
                                        .as_ref()
                                        .and_then(|v| {
                                            if let Some(s) = v.as_str() {
                                                if s.is_empty() || s.len() > MAX_STRING_ARG_BYTES {
                                                    return None;
                                                }
                                                Some((s.to_string(), false))
                                            } else {
                                                let bid = v.get("button_id")?.as_str()?;
                                                if bid.is_empty() || bid.len() > MAX_STRING_ARG_BYTES {
                                                    return None;
                                                }
                                                let new_win = v
                                                    .get("new_window")
                                                    .and_then(|c| c.as_bool())
                                                    .unwrap_or(false);
                                                Some((bid.to_string(), new_win))
                                            }
                                        })
                                        .map(|(button_id, new_window)| {
                                            // `confirmed` is intentionally ignored from the phone!
                                            deck_cmd_tx
                                                .try_send(PhoneDeckCommand::Trigger {
                                                    button_id,
                                                    new_window,
                                                    reply_tx: reply_tx.clone(),
                                                })
                                                .is_ok()
                                        })
                                        .unwrap_or(false),
                                    "deck_set_profile" => value
                                        .as_ref()
                                        .and_then(|v| {
                                            v.as_str()
                                                .or_else(|| v.get("profile").and_then(|x| x.as_str()))
                                                .filter(|s| !s.is_empty() && s.len() <= 64)
                                                .map(|s| s.to_string())
                                        })
                                        .map(|profile| {
                                            deck_cmd_tx
                                                .try_send(PhoneDeckCommand::SetProfile(profile))
                                                .is_ok()
                                        })
                                        .unwrap_or(false),
                                    "auto_context_toggle" => {
                                        let next_en = value
                                            .as_ref()
                                            .and_then(|v| v.as_bool())
                                            .unwrap_or(true);
                                        deck_cmd_tx
                                            .try_send(PhoneDeckCommand::SetAutoContextEnabled(next_en))
                                            .is_ok()
                                    }
                                    "auto_context_resume" => deck_cmd_tx
                                        .try_send(PhoneDeckCommand::ResumeAutoContext)
                                        .is_ok(),
                                    "phone_settings_update" => value
                                        .as_ref()
                                        .and_then(|v| serde_json::from_value::<crate::pc_settings::PhoneDockSettings>(v.clone()).ok())
                                        .map(|ps| {
                                            deck_cmd_tx
                                                .try_send(PhoneDeckCommand::UpdatePhoneSettings(ps))
                                                .is_ok()
                                        })
                                        .unwrap_or(false),
                                    "display_mode" => {
                                        if !rate_limiter.allow_display_mode() {
                                            false
                                        } else {
                                            let mode = value
                                                .as_ref()
                                                .and_then(|v| v.as_str())
                                                .filter(|s| s.len() <= 32)
                                                .map(|s| s.to_string());
                                            match mode {
                                                Some(m) => {
                                                    let ok = tokio::task::spawn_blocking(move || {
                                                        system_telemetry::switch_display_mode(&m).is_ok()
                                                    })
                                                    .await
                                                    .unwrap_or(false);
                                                    if ok {
                                                        crate::deck_controls::invalidate_display_cache();
                                                        tokio::spawn(async {
                                                            tokio::time::sleep(Duration::from_millis(1200)).await;
                                                            crate::deck_controls::invalidate_display_cache();
                                                        });
                                                    }
                                                    ok
                                                }
                                                None => false,
                                            }
                                        }
                                    }
                                    "display_brightness" => {
                                        let parsed = value.as_ref().and_then(|v| {
                                            let target = v.get("target")?.as_str()?;
                                            if target.len() > 64 {
                                                return None;
                                            }
                                            let pct = v.get("value")?.as_u64()?.min(100) as u8;
                                            let mode = v
                                                .get("linked_mode")
                                                .and_then(|x| x.as_str())
                                                .filter(|s| matches!(*s, "offset" | "sync" | "single"))
                                                .unwrap_or("offset")
                                                .to_string();
                                            Some((target.to_string(), pct, mode))
                                        });
                                        match parsed {
                                            Some((target, pct, mode)) => tokio::task::spawn_blocking(move || {
                                                crate::deck_controls::set_monitor_brightness(&target, pct, &mode)
                                            })
                                            .await
                                            .unwrap_or(false),
                                            None => false,
                                        }
                                    }
                                    "night_light_toggle"
                                    | "dnd_toggle"
                                    | "power_mode_cycle"
                                    | "audio_output_cycle"
                                    | "screen_snip" => {
                                        let cmd_id = id.clone();
                                        tokio::task::spawn_blocking(move || {
                                            crate::deck_controls::handle_deck_system_command(&cmd_id)
                                        })
                                        .await
                                        .unwrap_or(false)
                                    }
                                    "lock_pc" => {
                                        tokio::task::spawn_blocking(|| {
                                            crate::deck_controls::handle_deck_system_command("lock_pc")
                                        })
                                        .await
                                        .unwrap_or(false)
                                    }
                                    "window_focus" => match value.as_ref().and_then(|v| v.as_i64()) {
                                        Some(h) if system_telemetry::is_allowed_window_hwnd(h as isize) => {
                                            let hwnd = h as isize;
                                            tokio::task::spawn_blocking(move || {
                                                system_telemetry::focus_window(hwnd);
                                            })
                                            .await
                                            .is_ok()
                                        }
                                        _ => false,
                                    },
                                    "window_close" => match value.as_ref().and_then(|v| v.as_i64()) {
                                        Some(h) if system_telemetry::is_allowed_window_hwnd(h as isize) => {
                                            let hwnd = h as isize;
                                            tokio::task::spawn_blocking(move || {
                                                system_telemetry::close_window(hwnd);
                                            })
                                            .await
                                            .is_ok()
                                        }
                                        _ => false,
                                    },
                                    "numpad_key" => match value.as_ref().and_then(|v| v.as_str()).filter(|s| s.len() <= 16) {
                                        Some(k) => {
                                            let owned = k.to_string();
                                            tokio::task::spawn_blocking(move || {
                                                system_telemetry::send_numpad_key(&owned)
                                            })
                                            .await
                                            .unwrap_or(false)
                                        }
                                        None => false,
                                    },
                                    "clipboard_set" => match value.as_ref().and_then(|v| v.as_str()) {
                                        Some(txt) if txt.len() <= MAX_CLIPBOARD_SET_BYTES && !txt.contains('\0') => {
                                            let owned = txt.to_string();
                                            tokio::task::spawn_blocking(move || {
                                                system_telemetry::set_pc_clipboard_text(&owned);
                                            })
                                            .await
                                            .is_ok()
                                        }
                                        _ => false,
                                    },
                                    "stats_subscribe" => {
                                        let on = value.as_ref().and_then(|v| v.as_bool()).unwrap_or(false);
                                        set_stats_subscribed(on);
                                        true
                                    }
                                    "restore_starter_faces" => true,
                                    _ => false,
                                };

                                // deck_trigger replies asynchronously via reply_tx with the
                                // real execution result (Ack or Error), so skip the immediate Ack.
                                if !(id == "deck_trigger" && handled) {
                                    let reply = if handled {
                                        ServerMessage::Ack {
                                            ref_type: id,
                                            device_id: None,
                                            expires_at_ms: None,
                                        }
                                    } else {
                                        ServerMessage::Error {
                                            code: "unknown_command".into(),
                                            message: "Unknown or invalid command".into(),
                                        }
                                    };
                                    send_ws_json(&mut ws, &reply).await?;
                                }
                            }
                            ClientMessage::DeviceStatus { battery_pct, charging } => {
                                if !authed || !rate_limiter.allow_command() {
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
                                    on_clients_changed();
                                }
                            }
                        }
                    }
                    _ => {}
                }
            }
            evt = broadcast_rx.recv(), if authed => {
                match evt {
                    Ok(ServerMessage::FacesDeckUpdated) => {
                        if !sharing_paused.load(Ordering::Relaxed) {
                            stream_faces_deck(&mut ws).await?;
                        }
                    }
                    Ok(server_msg) => {
                        let is_private_media = matches!(
                            &server_msg,
                            ServerMessage::Track { .. }
                                | ServerMessage::ArtworkThumb { .. }
                                | ServerMessage::LocalLyrics { .. }
                                | ServerMessage::Playback { .. }
                        );
                        if is_private_media && !share_song_info.load(Ordering::Relaxed) {
                            continue;
                        }
                        if matches!(&server_msg, ServerMessage::PcShutdown { .. })
                            || !sharing_paused.load(Ordering::Relaxed)
                        {
                            send_ws_json(&mut ws, &server_msg).await?;
                        }
                    }
                    Err(broadcast::error::RecvError::Lagged(skipped)) => {
                        if !logged_lag {
                            #[cfg(debug_assertions)]
                            eprintln!("[Client {peer}] broadcast lagged by {skipped} message(s); pushing fresh snapshot");
                            let _ = skipped;
                            logged_lag = true;
                        }
                        let still_valid = if let Some(ref did) = device_id {
                            let sec = security.lock().await;
                            sec.is_valid_device_id(did)
                        } else {
                            false
                        };
                        if !still_valid {
                            let _ = ws.close(None).await;
                            break;
                        }
                        if !sharing_paused.load(Ordering::Relaxed) {
                            send_initial_snapshot(&mut ws, &snapshot, share_song_info.load(Ordering::Relaxed)).await?;
                        }
                    }
                    Err(broadcast::error::RecvError::Closed) => break,
                }
            }
        }
    }

    // Cleanup pending approval if socket dropped before user clicked Approve/Reject.
    if let Some(pid) = pending_id {
        let mut map = pending_approvals.lock().await;
        if map.remove(&pid).is_some() {
            drop(map);
            on_clients_changed();
        }
    }

    Ok(())
}

async fn stream_faces_deck<S>(
    ws: &mut tokio_tungstenite::WebSocketStream<S>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>>
where
    S: tokio::io::AsyncRead + tokio::io::AsyncWrite + Unpin,
{
    let msgs = tokio::task::spawn_blocking(|| {
        use std::io::Read;
        const MAX_FACES_DECK_BYTES: u64 = 64 * 1024 * 1024;
        let deck_path = SecurityState::data_dir().join("faces_deck.json");
        let Ok(file) = std::fs::File::open(&deck_path) else {
            return Vec::new();
        };
        let Ok(meta) = file.metadata() else {
            return Vec::new();
        };
        if meta.len() > MAX_FACES_DECK_BYTES {
            return Vec::new();
        }
        let mut buf = Vec::with_capacity(meta.len().min(1024 * 1024) as usize);
        if file.take(MAX_FACES_DECK_BYTES + 1).read_to_end(&mut buf).is_err() {
            return Vec::new();
        }
        if buf.len() as u64 > MAX_FACES_DECK_BYTES {
            return Vec::new();
        }
        let Ok(faces_json) = String::from_utf8(buf) else {
            return Vec::new();
        };
        if !faces_json.trim().starts_with('[') {
            return Vec::new();
        }
        crate::protocol::build_faces_deck_messages(&faces_json)
    })
    .await
    .unwrap_or_default();

    for msg in msgs {
        send_ws_json(ws, &msg).await?;
    }
    Ok(())
}

async fn send_initial_snapshot<S>(
    ws: &mut tokio_tungstenite::WebSocketStream<S>,
    snapshot: &Arc<RwLock<MediaSnapshot>>,
    include_song_info: bool,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>>
where
    S: tokio::io::AsyncRead + tokio::io::AsyncWrite + Unpin,
{
    let snap = snapshot.read().await.clone();
    if include_song_info {
        let track_dur_ms = match &snap.track {
            Some(ServerMessage::Track { duration_ms, .. }) => *duration_ms,
            _ => 0,
        };
        if let Some(t) = snap.track {
            send_ws_json(ws, &t).await?;
        }
        if let Some(th) = snap.thumb {
            send_ws_json(ws, &th).await?;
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
                let now = now_ms();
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
            send_ws_json(ws, &pb).await?;
        }
        if let Some(lyr) = snap.local_lyrics {
            send_ws_json(ws, &lyr).await?;
        }
    }
    if let Some(vol) = snap.volume {
        send_ws_json(ws, &vol).await?;
    }
    if let Some(toggles) = snap.system_toggles {
        send_ws_json(ws, &toggles).await?;
    }
    if let Some(mixer) = snap.audio_mixer {
        send_ws_json(ws, &mixer).await?;
    }
    if let Some(deck) = snap.deck_sync {
        send_ws_json(ws, &deck).await?;
    }
    if let Some(cw) = snap.clock_weather {
        send_ws_json(ws, &cw).await?;
    }
    if let Some(ps) = snap.phone_settings {
        send_ws_json(ws, &ps).await?;
    }
    if let Some(st) = snap.system_stats {
        send_ws_json(ws, &st).await?;
    }
    if let Some(wl) = snap.windows_list {
        send_ws_json(ws, &wl).await?;
    }
    if let Some(cb) = snap.clipboard_sync {
        send_ws_json(ws, &cb).await?;
    }
    if let Some(nf) = snap.notification_feed {
        send_ws_json(ws, &nf).await?;
    }
    if let Some(ac) = crate::auto_context::latest_state_msg() {
        send_ws_json(ws, &ac).await?;
    }
    stream_faces_deck(ws).await?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::security::is_valid_hex;

    #[test]
    fn rate_limiter_enforces_burst_and_cooldowns() {
        let mut rl = RateLimiter::new();
        let mut allowed = 0;
        for _ in 0..150 {
            if rl.allow_command() {
                allowed += 1;
            }
        }
        assert!(
            (120..=125).contains(&allowed),
            "expected burst ~120, got {allowed}"
        );
        assert!(!rl.allow_command());
        assert!(rl.allow_top_processes());
        assert!(!rl.allow_top_processes());
        assert!(rl.allow_display_mode());
        assert!(!rl.allow_display_mode());
    }

    #[test]
    fn ws_config_bounds_frame_and_message_sizes() {
        let cfg = ws_server_config();
        assert_eq!(cfg.max_message_size, Some(MAX_WS_MESSAGE_BYTES));
        assert_eq!(cfg.max_frame_size, Some(MAX_WS_FRAME_BYTES));
        assert!(is_valid_hex(&random_hex(16), 32));
    }
}
