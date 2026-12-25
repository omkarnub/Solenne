//! Lightweight, zero-overhead OBS WebSocket v5 (`ws://127.0.0.1:4455`) two-way sync.
//!
//! - Quietly probes `127.0.0.1:4455` every 6s when disconnected (zero CPU, no log spam when OBS is closed).
//! - Tracks live `connected`, `recording`, `recording_ms`, `streaming`, `current_scene`, and `scenes`.
//! - Supports instant `ToggleRecord`, `ToggleStream`, `ToggleReplayBuffer`, and `SetSceneByIndex` commands.

use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Value};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, OnceLock, RwLock};
use std::time::{Duration, Instant};
use tokio::sync::{mpsc, Notify};
use tokio_tungstenite::{connect_async, tungstenite::Message};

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
static OBS_CMD_TX: OnceLock<mpsc::UnboundedSender<ObsCommand>> = OnceLock::new();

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
        tx.send(cmd).is_ok()
    } else {
        false
    }
}

pub fn spawn_obs_sync_task(has_client: Arc<AtomicBool>, wake_notify: Arc<Notify>) {
    let (tx, mut rx) = mpsc::unbounded_channel::<ObsCommand>();
    if OBS_CMD_TX.set(tx).is_err() {
        return; // already spawned
    }

    tauri::async_runtime::spawn(async move {
        let mut req_seq: u64 = 1;
        loop {
            // Drain stale commands while disconnected
            while rx.try_recv().is_ok() {}

            // Zero-CPU idle: wait passively until a phone client is connected before probing OBS.
            if !has_client.load(Ordering::Relaxed) {
                reset_disconnected();
                wake_notify.notified().await;
                continue;
            }

            let connect_res = tokio::time::timeout(
                Duration::from_secs(2),
                connect_async("ws://127.0.0.1:4455"),
            )
            .await;

            let ws_stream = match connect_res {
                Ok(Ok((ws, _))) => ws,
                _ => {
                    reset_disconnected();
                    tokio::time::sleep(Duration::from_secs(6)).await;
                    continue;
                }
            };

            let (mut write, mut read) = ws_stream.split();
            let mut identified = false;
            let mut poll_interval = tokio::time::interval(Duration::from_secs(2));
            poll_interval.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);

            loop {
                tokio::select! {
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
                        let Ok(v) = serde_json::from_str::<Value>(&txt) else { continue };
                        let op = v.get("op").and_then(|x| x.as_u64()).unwrap_or(99);
                        let d = v.get("d").unwrap_or(&Value::Null);

                        match op {
                            // Hello -> Identify (no-auth OBS WebSocket v5)
                            0 => {
                                // If OBS requires authentication, skip silently so we don't spam failed auths
                                if d.get("authentication").is_some() {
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
                            // Identified -> fetch initial Record, Stream, and Scene state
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
                            // Event (RecordStateChanged, StreamStateChanged, CurrentProgramSceneChanged)
                            5 => {
                                let ev_type = d.get("eventType").and_then(|x| x.as_str()).unwrap_or("");
                                let ed = d.get("eventData").unwrap_or(&Value::Null);
                                handle_obs_event(ev_type, ed);
                            }
                            // RequestResponse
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
                        if !has_client.load(Ordering::Relaxed) {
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
                g.current_scene = name.to_string();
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
                g.current_scene = cur.to_string();
            }
            if let Some(arr) = rd.get("scenes").and_then(|x| x.as_array()) {
                let mut names: Vec<String> = arr
                    .iter()
                    .filter_map(|item| item.get("sceneName").and_then(|x| x.as_str()).map(|s| s.to_string()))
                    .collect();
                // OBS returns scenes bottom-to-top; reverse so Scene 1 matches top of OBS UI
                names.reverse();
                g.scenes = names;
            }
        }
        _ => {}
    }
}
