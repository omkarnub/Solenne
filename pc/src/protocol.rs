use crate::pc_settings::{DeckProfile, PhoneDockSettings};
use serde::{Deserialize, Serialize};
use serde_json::Value;

pub const PROTOCOL_VERSION: u32 = 2;
const MAX_EXTRACT_DEPTH: usize = 32;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct AppAudioSession {
    pub id: String,
    pub name: String,
    pub pid: u32,
    pub volume: u8,
    pub muted: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct DriveInfo {
    pub letter: String,
    pub label: String,
    pub used_gb: f32,
    pub total_gb: f32,
}

fn default_brightness() -> u8 {
    75
}
fn default_backend() -> String {
    "DDC/CI".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct MonitorInfo {
    pub name: String,
    pub width: u32,
    pub height: u32,
    pub primary: bool,
    #[serde(default = "default_brightness")]
    pub brightness: u8,
    #[serde(default = "default_backend")]
    pub backend: String,
    #[serde(default)]
    pub is_internal: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct TopProcessItem {
    pub name: String,
    pub value: f32,
    pub display: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct WindowItem {
    pub hwnd: isize,
    pub title: String,
    pub process: String,
    #[serde(default, skip_serializing_if = "String::is_empty")]
    pub icon: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ClipboardEntry {
    pub text: String,
    pub ts_ms: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct NotificationItem {
    pub title: String,
    pub body: String,
    pub ts_ms: i64,
    pub level: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct HourlyForecastSync {
    pub hour: u8,
    pub temp_c: f64,
    pub weather_code: i64,
    pub precip_prob: u8,
    pub is_day: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum ServerMessage {
    Hello {
        version: u32,
        server_name: String,
        cert_fp: String,
        #[serde(default)]
        server_nonce: String,
    },
    PairPending {
        sas: String,
        message: String,
    },
    PairOk {
        token: String,
        #[serde(default)]
        device_id: String,
        #[serde(default)]
        expires_at_ms: i64,
    },
    TokenRotated {
        token: String,
        device_id: String,
        expires_at_ms: i64,
    },
    Ack {
        ref_type: String,
        #[serde(default, skip_serializing_if = "Option::is_none")]
        device_id: Option<String>,
        #[serde(default, skip_serializing_if = "Option::is_none")]
        expires_at_ms: Option<i64>,
    },
    Error {
        code: String,
        message: String,
    },
    Track {
        id: String,
        title: String,
        artist: String,
        album: String,
        duration_ms: u64,
        source: String,
    },
    Playback {
        state: String,
        position_ms: u64,
        rate: f64,
        updated_at_ms: i64,
        #[serde(default)]
        shuffle: bool,
        #[serde(default)]
        repeat: String,
    },
    ArtworkThumb {
        track_id: String,
        mime: String,
        data_b64: String,
    },
    LocalLyrics {
        track_id: String,
        synced_lrc: Option<String>,
        plain: Option<String>,
        source: String,
    },
    Volume {
        master: u8,
        muted: bool,
    },
    SystemToggles {
        mic_muted: bool,
        night_light: bool,
        dnd: bool,
        dark_mode: bool,
        #[serde(default)]
        pc_locked: bool,
        #[serde(default)]
        pc_idle_sec: u32,
    },
    AudioMixer {
        sessions: Vec<AppAudioSession>,
    },
    DeckSync {
        active_profile: String,
        profiles: Vec<DeckProfile>,
        power_actions_enabled: bool,
        confirm_power: bool,
    },
    ClockWeatherSync {
        clock_24h: bool,
        clock_show_seconds: bool,
        clock_face: String,
        show_hourly: bool,
        show_now_playing: bool,
        pixel_shift: bool,
        night_dim: bool,
        night_start_hour: u8,
        night_end_hour: u8,
        bg_mode: String,
        bg_preset: String,
        clock_font: String,
        digit_style: String,
        accent: String,
        night_red: bool,
        bg_dim: u8,
        clock_opacity: u8,
        clock_weight: u16,
        clock_scale: f32,
        clock_stretch_y: f32,
        depth_effect: bool,
        depth_threshold: u8,
        weather_unit: String,
        city: String,
        temp_c: f64,
        feels_like_c: f64,
        high_c: f64,
        low_c: f64,
        humidity_pct: u8,
        wind_kmh: f64,
        weather_code: i64,
        precip_prob_pct: u8,
        uv_index: f64,
        sunrise: String,
        sunset: String,
        condition: String,
        is_day: bool,
        updated_at_ms: i64,
        hourly: Vec<HourlyForecastSync>,
        has_weather: bool,
    },
    SystemStats {
        cpu_pct: f32,
        ram_used_gb: f32,
        ram_total_gb: f32,
        ram_pct: f32,
        gpu_name: String,
        gpu_pct: f32,
        gpu_temp_c: Option<f32>,
        gpu_vram_used_mb: f32,
        gpu_vram_total_mb: f32,
        gpu_power_w: Option<f32>,
        cpu_temp_c: Option<f32>,
        net_down_mbps: f32,
        net_up_mbps: f32,
        #[serde(default)]
        disk_read_mbps: f32,
        #[serde(default)]
        disk_write_mbps: f32,
        drives: Vec<DriveInfo>,
        monitors: Vec<MonitorInfo>,
        #[serde(default)]
        recycle_bin_bytes: u64,
        #[serde(default)]
        recycle_bin_items: u64,
        #[serde(default)]
        battery_pct: Option<u8>,
        #[serde(default)]
        battery_charging: bool,
        #[serde(default)]
        foreground_hwnd: isize,
        #[serde(default)]
        obs_connected: bool,
        #[serde(default)]
        obs_recording: bool,
        #[serde(default)]
        obs_recording_ms: u64,
        #[serde(default)]
        obs_streaming: bool,
        #[serde(default)]
        obs_scene: String,
        #[serde(default)]
        top_cpu_name: String,
        #[serde(default)]
        top_cpu_pct: f32,
        #[serde(default)]
        top_ram_name: String,
        #[serde(default)]
        top_ram_display: String,
    },
    TopProcesses {
        metric: String,
        items: Vec<TopProcessItem>,
    },
    AutoContextState {
        enabled: bool,
        locked_manual: bool,
        app_name: String,
        process_name: String,
        matched_profile: String,
        reason: String,
    },
    WindowsList {
        windows: Vec<WindowItem>,
    },
    ClipboardSync {
        items: Vec<ClipboardEntry>,
    },
    NotificationFeed {
        items: Vec<NotificationItem>,
    },
    FacesDeckAssetChunk {
        asset_hash: String,
        chunk_index: usize,
        total_chunks: usize,
        data: String,
    },
    FacesDeckSync {
        faces_json: String,
    },
    PhoneSettingsSync {
        settings: PhoneDockSettings,
    },
    /// Lightweight broadcast notifying connected clients to stream the updated deck from disk.
    #[serde(skip_serializing)]
    FacesDeckUpdated,
    Pong {
        client_ts_ms: i64,
        server_ts_ms: i64,
    },
    /// Explicit signal sent on Windows shutdown/logoff or Solenne PC quit so Android Dock
    /// can fade out immediately instead of waiting for the accidental-disconnect grace window.
    PcShutdown {
        reason: String,
    },
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum ClientMessage {
    Auth {
        token: String,
    },
    PairVerify {
        #[serde(default)]
        code: String,
        #[serde(default)]
        pair_secret: String,
        #[serde(default = "default_device_name")]
        device_name: String,
        #[serde(default)]
        client_nonce: String,
    },
    Ping {
        client_ts_ms: i64,
    },
    Command {
        id: String,
        #[serde(default)]
        value: Option<Value>,
    },
    DeviceStatus {
        battery_pct: Option<u8>,
        #[serde(default)]
        charging: bool,
    },
}

fn default_device_name() -> String {
    "Android".to_string()
}

/// Splits a UTF-8 string into chunks of at most `max_bytes`, never splitting a multibyte character.
pub fn split_utf8_chunks(s: &str, max_bytes: usize) -> Vec<&str> {
    if s.is_empty() {
        return Vec::new();
    }
    let step = max_bytes.max(4);
    let mut chunks = Vec::new();
    let mut start = 0usize;
    while start < s.len() {
        let mut end = (start + step).min(s.len());
        while end > start && !s.is_char_boundary(end) {
            end -= 1;
        }
        if end == start {
            // Advance by one full character if max_bytes was smaller than a single scalar value.
            let ch_len = s[start..].chars().next().map(char::len_utf8).unwrap_or(1);
            end = (start + ch_len).min(s.len());
        }
        chunks.push(&s[start..end]);
        start = end;
    }
    chunks
}

/// Split large inline media fields (> 32 KiB) in `faces_json` into hash-addressed
/// `FacesDeckAssetChunk` messages (48 KiB UTF-8 safe each) followed by a compact `FacesDeckSync`.
/// Uses full 256-bit (64-hex) SHA-256 hashes and enforces a max JSON nesting depth.
pub fn build_faces_deck_messages(faces_json: &str) -> Vec<ServerMessage> {
    use sha2::{Digest, Sha256};
    const INLINE_THRESHOLD: usize = 32 * 1024;
    const CHUNK_SIZE: usize = 48 * 1024;

    let Ok(mut val) = serde_json::from_str::<Value>(faces_json) else {
        return Vec::new();
    };

    // Strip unused gallery thumbnails so the phone never downloads/hydrates megabytes of base64 PNGs.
    if let Value::Array(ref mut arr) = val {
        for item in arr.iter_mut() {
            if let Value::Object(map) = item {
                map.remove("thumbnailDataUrl");
                map.remove("thumbnailLandscapeDataUrl");
            }
        }
    }

    let mut extracted: Vec<(String, String)> = Vec::new();
    let mut seen_hashes = std::collections::HashSet::<String>::new();

    fn hash_payload(s: &str) -> String {
        let mut hasher = Sha256::new();
        hasher.update(s.as_bytes());
        hex::encode(hasher.finalize())
    }

    fn extract_large_strings(
        v: &mut Value,
        depth: usize,
        threshold: usize,
        seen: &mut std::collections::HashSet<String>,
        out: &mut Vec<(String, String)>,
    ) {
        if depth > MAX_EXTRACT_DEPTH {
            return;
        }
        match v {
            Value::Object(map) => {
                for key in ["dataUrl", "thumbnailDataUrl", "thumbnailLandscapeDataUrl"] {
                    if let Some(Value::String(s)) = map.get_mut(key) {
                        if s.len() > threshold && !s.starts_with("asset_ref:") {
                            let hash = hash_payload(s);
                            let payload = std::mem::take(s);
                            *s = format!("asset_ref:{hash}");
                            if seen.insert(hash.clone()) {
                                out.push((hash, payload));
                            }
                        }
                    }
                }
                if let Some(Value::Object(files)) = map.get_mut("files") {
                    for (_, fv) in files.iter_mut() {
                        if let Value::String(s) = fv {
                            if s.len() > threshold && !s.starts_with("asset_ref:") {
                                let hash = hash_payload(s);
                                let payload = std::mem::take(s);
                                *s = format!("asset_ref:{hash}");
                                if seen.insert(hash.clone()) {
                                    out.push((hash, payload));
                                }
                            }
                        }
                    }
                }
                for (_, child) in map.iter_mut() {
                    if matches!(child, Value::Object(_) | Value::Array(_)) {
                        extract_large_strings(child, depth + 1, threshold, seen, out);
                    }
                }
            }
            Value::Array(arr) => {
                for child in arr.iter_mut() {
                    extract_large_strings(child, depth + 1, threshold, seen, out);
                }
            }
            _ => {}
        }
    }

    extract_large_strings(&mut val, 0, INLINE_THRESHOLD, &mut seen_hashes, &mut extracted);

    let compact_json = serde_json::to_string(&val).unwrap_or_default();
    if extracted.is_empty() {
        return vec![ServerMessage::FacesDeckSync {
            faces_json: compact_json,
        }];
    }

    let mut msgs = Vec::new();
    for (asset_hash, payload) in extracted {
        let chunks = split_utf8_chunks(&payload, CHUNK_SIZE);
        let total_chunks = chunks.len();
        for (idx, chunk_str) in chunks.into_iter().enumerate() {
            msgs.push(ServerMessage::FacesDeckAssetChunk {
                asset_hash: asset_hash.clone(),
                chunk_index: idx,
                total_chunks,
                data: chunk_str.to_string(),
            });
        }
    }

    msgs.push(ServerMessage::FacesDeckSync {
        faces_json: compact_json,
    });
    msgs
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn roundtrip_track_message() {
        let msg = ServerMessage::Track {
            id: "abc".into(),
            title: "Afterthought".into(),
            artist: "Tame Impala".into(),
            album: "Deadbeat".into(),
            duration_ms: 242_000,
            source: "Brave".into(),
        };
        let json = serde_json::to_string(&msg).unwrap();
        let parsed: ServerMessage = serde_json::from_str(&json).unwrap();
        assert_eq!(msg, parsed);
    }

    #[test]
    fn parse_client_command() {
        let raw = r#"{"type":"command","id":"media_seek","value":45000}"#;
        let parsed: ClientMessage = serde_json::from_str(raw).unwrap();
        assert_eq!(
            parsed,
            ClientMessage::Command {
                id: "media_seek".into(),
                value: Some(serde_json::json!(45000)),
            }
        );
    }

    #[test]
    fn chunks_large_faces_deck_media_by_full_sha256_and_preserves_utf8() {
        // Place a 4-byte emoji right across the 48 KiB byte boundary.
        let prefix = "A".repeat(48 * 1024 - 1);
        let big = format!("{prefix}🌙{}", "B".repeat(5000));
        let deck = serde_json::json!([{
            "id": "f1",
            "name": "UTF8 Face",
            "thumbnailDataUrl": "data:image/png;base64,tiny",
            "background": { "dataUrl": big }
        }])
        .to_string();
        let msgs = build_faces_deck_messages(&deck);
        let chunks: Vec<&str> = msgs
            .iter()
            .filter_map(|m| match m {
                ServerMessage::FacesDeckAssetChunk { data, asset_hash, .. } => {
                    assert_eq!(asset_hash.len(), 64, "hash must be full 64-hex SHA-256");
                    Some(data.as_str())
                }
                _ => None,
            })
            .collect();
        let total_expected = match &msgs[0] {
            ServerMessage::FacesDeckAssetChunk { total_chunks, .. } => *total_chunks,
            _ => panic!("expected chunk first"),
        };
        assert_eq!(chunks.len(), total_expected, "no chunk may be dropped");
        assert_eq!(chunks.concat(), big, "reassembled UTF-8 payload must match exactly");
        match msgs.last().unwrap() {
            ServerMessage::FacesDeckSync { faces_json } => {
                assert!(faces_json.contains("asset_ref:"));
                assert!(!faces_json.contains("thumbnailDataUrl"));
            }
            other => panic!("expected FacesDeckSync last, got {other:?}"),
        }
    }

    #[test]
    fn small_deck_still_strips_thumbnails() {
        let deck = serde_json::json!([{
            "id": "f1",
            "name": "Small Face",
            "thumbnailDataUrl": "data:image/png;base64,tiny",
            "thumbnailLandscapeDataUrl": "data:image/png;base64,tiny2"
        }])
        .to_string();
        let msgs = build_faces_deck_messages(&deck);
        assert_eq!(msgs.len(), 1);
        match &msgs[0] {
            ServerMessage::FacesDeckSync { faces_json } => {
                assert!(!faces_json.contains("thumbnailDataUrl"));
                assert!(!faces_json.contains("thumbnailLandscapeDataUrl"));
            }
            other => panic!("expected FacesDeckSync, got {other:?}"),
        }
    }

    #[test]
    fn deeply_nested_faces_json_does_not_stack_overflow() {
        let mut s = String::new();
        for _ in 0..80 {
            s.push_str(r#"{"a":"#);
        }
        s.push('1');
        for _ in 0..80 {
            s.push('}');
        }
        let _ = build_faces_deck_messages(&s);
    }
}
