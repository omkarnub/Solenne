//! Lightweight, zero-overhead OBS WebSocket v5 (`ws://127.0.0.1:4455`) two-way sync.
//!
//! - Uses a stateful `watch::Receiver<bool>` to avoid lost wakeups when idle.
//! - Uses a strict `WebSocketConfig` (256 KiB max message) and bounded command queue.
//! - Caps scene count and name lengths.

use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Value};
use std::sync::{OnceLock, RwLock};
use std::time::{Duration, Instant};
use tokio::sync::{mpsc, watch};
use tokio_tungstenite::tungstenite::protocol::WebSocketConfig;
use tokio_tungstenite::tungstenite::Message;

const MAX_OBS_MSG_BYTES: usize = 256 * 1024;
const MAX_OBS_SCENES: usize = 64;
const MAX_SCENE_NAME_CHARS: usize = 128;

#[derive(Debug, Clone, Default)]
pub struct ObsSnapshot {
    pub connected: bool,
    pub recording: bool,
    pub recording_ms: u64,
    pub streaming: bool,
    pub current_scene: String,
}

#[derive(Debug, Default)]
struct ObsRuntime {
    connected: bool,
    recording: bool,
    recording_base_ms: u64,
    recording_sync_at: Option<Instant>,
    streaming: bool,
    current_scene: String,
    scenes: Vec<String>,
}

#[derive(Debug, Clone)]
pub enum ObsCommand {
    ToggleRecord,
    ToggleStream,
    SaveReplayBuffer,
    SetSceneByIndex(usize),
}

static OBS_STATE: OnceLock<RwLock<ObsRuntime>> = OnceLock::new();
static OBS_CMD_TX: OnceLock<mpsc::Sender<ObsCommand>> = OnceLock::new();

fn state_lock() -> &'static RwLock<ObsRuntime> {
    OBS_STATE.get_or_init(|| RwLock::new(ObsRuntime::default()))
}

pub fn snapshot() -> ObsSnapshot {
    if let Ok(g) = state_lock().read() {
        let rec_ms = if g.recording {
            let extra = g
                .recording_sync_at
                .map(|t| t.elapsed().as_millis() as u64)
                .unwrap_or(0);
            g.recording_base_ms.saturating_add(extra)
        } else {
            0
        };
        ObsSnapshot {
            connected: g.connected,
            recording: g.recording,
            recording_ms: rec_ms,
            streaming: g.streaming,
            current_scene: g.current_scene.clone(),
        }
    } else {
        ObsSnapshot::default()
    }
}

pub fn is_connected() -> bool {
    state_lock().read().map(|g| g.connected).unwrap_or(false)
}

pub fn send_command(cmd: ObsCommand) -> bool {
    if !is_connected() {
        return false;
    }
    if let Some(tx) = OBS_CMD_TX.get() {
        tx.try_send(cmd).is_ok()
    } else {
        false
    }
}

pub fn spawn_obs_sync_task(mut client_active_rx: watch::Receiver<bool>) {
    let (tx, mut rx) = mpsc::channel::<ObsCommand>(32);
    if OBS_CMD_TX.set(tx).is_err() {
        return; // already spawned
    }

    tauri::async_runtime::spawn(async move {
        let mut req_seq: u64 = 1;
        loop {
            while rx.try_recv().is_ok() {}

            if !*client_active_rx.borrow() {
                reset_disconnected();
                if client_active_rx.changed().await.is_err() {
                    break;
                }
                continue;
            }

            let mut ws_cfg = WebSocketConfig::default();
            ws_cfg.max_message_size = Some(MAX_OBS_MSG_BYTES);
            ws_cfg.max_frame_size = Some(MAX_OBS_MSG_BYTES);

            let connect_res = tokio::time::timeout(
                Duration::from_secs(2),
                tokio_tungstenite::connect_async_with_config(
                    "ws://127.0.0.1:4455",
                    Some(ws_cfg),
                    false,
                ),
            )
            .await;

            let ws_stream = match connect_res {
                Ok(Ok((ws, _))) => ws,
                _ => {
                    reset_disconnected();
                    tokio::select! {
                        _ = tokio::time::sleep(Duration::from_secs(6)) => {}
                        _ = client_active_rx.changed() => {}
                    }
                    continue;
                }
            };

            let (mut write, mut read) = ws_stream.split();
            let mut identified = false;
            let mut poll_interval = tokio::time::interval(Duration::from_secs(2));
            poll_interval.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);

            loop {
                tokio::select! {
                    changed = client_active_rx.changed() => {
                        if changed.is_err() || !*client_active_rx.borrow() {
                            break;
                        }
                    }
                    msg_opt = read.next() => {
                        let msg = match msg_opt {
                            Some(Ok(m)) => m,
                            _ => break,
                        };
                        let txt = match msg {
                            Message::Text(t) => t,
                            Message::Close(_) => break,
                            _ => continue,
                        };
                        if txt.len() > MAX_OBS_MSG_BYTES {
                            break;
                        }
                        let Ok(v) = serde_json::from_str::<Value>(&txt) else { continue };
                        let op = v.get("op").and_then(|x| x.as_u64()).unwrap_or(99);
                        let d = v.get("d").unwrap_or(&Value::Null);

                        match op {
                            0 => {
                                // Surface OBS authentication requirement instead of silently breaking.
                                if d.get("authentication").is_some() {
                                    eprintln!("[OBS] OBS WebSocket requires authentication; disable password auth to enable sync.");
                                    break;
                                }
                                let identify = json!({
                                    "op": 1,
                                    "d": {
                                        "rpcVersion": 1,
                                        "eventSubscriptions": 68
                                    }
                                });
                                if write.send(Message::Text(identify.to_string().into())).await.is_err() {
                                    break;
                                }
                            }
                            2 => {
                                identified = true;
                                if let Ok(mut g) = state_lock().write() {
                                    g.connected = true;
                                }
                                for req_type in ["GetRecordStatus", "GetStreamStatus", "GetSceneList"] {
                                    req_seq += 1;
                                    let req = json!({
                                        "op": 6,
                                        "d": {
                                            "requestType": req_type,
                                            "requestId": format!("init_{req_seq}")
                                        }
                                    });
                                    let _ = write.send(Message::Text(req.to_string().into())).await;
                                }
                            }
                            5 => {
                                let ev_type = d.get("eventType").and_then(|x| x.as_str()).unwrap_or("");
                                let ed = d.get("eventData").unwrap_or(&Value::Null);
                                handle_obs_event(ev_type, ed);
                            }
                            7 => {
                                let req_type = d.get("requestType").and_then(|x| x.as_str()).unwrap_or("");
                                let rd = d.get("responseData").unwrap_or(&Value::Null);
                                handle_obs_response(req_type, rd);
                            }
                            _ => {}
                        }
                    }
                    Some(cmd) = rx.recv() => {
                        if !identified {
                            continue;
                        }
                        req_seq += 1;
                        let req_id = format!("cmd_{req_seq}");
                        let payload = match cmd {
                            ObsCommand::ToggleRecord => json!({
                                "op": 6,
                                "d": { "requestType": "ToggleRecord", "requestId": req_id }
                            }),
                            ObsCommand::ToggleStream => json!({
                                "op": 6,
                                "d": { "requestType": "ToggleStream", "requestId": req_id }
                            }),
                            ObsCommand::SaveReplayBuffer => json!({
                                "op": 6,
                                "d": { "requestType": "SaveReplayBuffer", "requestId": req_id }
                            }),
                            ObsCommand::SetSceneByIndex(idx) => {
                                let scene_name = state_lock()
                                    .read()
                                    .ok()
                                    .and_then(|g| g.scenes.get(idx).cloned());
                                if let Some(name) = scene_name {
                                    json!({
                                        "op": 6,
                                        "d": {
                                            "requestType": "SetCurrentProgramScene",
                                            "requestId": req_id,
                                            "requestData": { "sceneName": name }
                                        }
                                    })
                                } else {
                                    continue;
                                }
                            }
                        };
                        if write.send(Message::Text(payload.to_string().into())).await.is_err() {
                            break;
                        }
                    }
                    _ = poll_interval.tick() => {
                        if !*client_active_rx.borrow() {
                            break;
                        }
                        if identified {
                            let is_rec = state_lock().read().map(|g| g.recording).unwrap_or(false);
                            if is_rec {
                                req_seq += 1;
                                let req = json!({
                                    "op": 6,
                                    "d": {
                                        "requestType": "GetRecordStatus",
                                        "requestId": format!("poll_{req_seq}")
                                    }
                                });
                                if write.send(Message::Text(req.to_string().into())).await.is_err() {
                                    break;
                                }
                            }
                        }
                    }
                }
            }

            reset_disconnected();
            tokio::time::sleep(Duration::from_secs(6)).await;
        }
    });
}

fn sanitize_scene_name(raw: &str) -> String {
    raw.chars()
        .filter(|c| !c.is_control())
        .take(MAX_SCENE_NAME_CHARS)
        .collect()
}

fn reset_disconnected() {
    if let Ok(mut g) = state_lock().write() {
        g.connected = false;
        g.recording = false;
        g.recording_base_ms = 0;
        g.recording_sync_at = None;
        g.streaming = false;
    }
}

fn handle_obs_event(ev_type: &str, ed: &Value) {
    let Ok(mut g) = state_lock().write() else { return };
    match ev_type {
        "RecordStateChanged" => {
            let active = ed.get("outputActive").and_then(|x| x.as_bool()).unwrap_or(false);
            if active && !g.recording {
                g.recording = true;
                g.recording_base_ms = 0;
                g.recording_sync_at = Some(Instant::now());
            } else if !active {
                g.recording = false;
                g.recording_base_ms = 0;
                g.recording_sync_at = None;
            }
        }
        "StreamStateChanged" => {
            g.streaming = ed.get("outputActive").and_then(|x| x.as_bool()).unwrap_or(false);
        }
        "CurrentProgramSceneChanged" => {
            if let Some(name) = ed.get("sceneName").and_then(|x| x.as_str()) {
                g.current_scene = sanitize_scene_name(name);
            }
        }
        _ => {}
    }
}

fn handle_obs_response(req_type: &str, rd: &Value) {
    let Ok(mut g) = state_lock().write() else { return };
    match req_type {
        "GetRecordStatus" => {
            let active = rd.get("outputActive").and_then(|x| x.as_bool()).unwrap_or(false);
            let dur = rd.get("outputDuration").and_then(|x| x.as_u64()).unwrap_or(0);
            g.recording = active;
            g.recording_base_ms = if active { dur } else { 0 };
            g.recording_sync_at = if active { Some(Instant::now()) } else { None };
        }
        "GetStreamStatus" => {
            g.streaming = rd.get("outputActive").and_then(|x| x.as_bool()).unwrap_or(false);
        }
        "GetSceneList" => {
            if let Some(cur) = rd.get("currentProgramSceneName").and_then(|x| x.as_str()) {
                g.current_scene = sanitize_scene_name(cur);
            }
            if let Some(arr) = rd.get("scenes").and_then(|x| x.as_array()) {
                let mut names: Vec<String> = arr
                    .iter()
                    .take(MAX_OBS_SCENES)
                    .filter_map(|item| {
                        item.get("sceneName")
                            .and_then(|x| x.as_str())
                            .map(sanitize_scene_name)
                    })
                    .collect();
                names.reverse();
                g.scenes = names;
            }
        }
        _ => {}
    }
}
