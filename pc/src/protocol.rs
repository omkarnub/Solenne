use crate::pc_settings::DeckProfile;
use serde::{Deserialize, Serialize};
use serde_json::Value;

pub const PROTOCOL_VERSION: u32 = 1;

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

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct MonitorInfo {
    pub name: String,
    pub width: u32,
    pub height: u32,
    pub primary: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct WindowItem {
    pub hwnd: isize,
    pub title: String,
    pub process: String,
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
    },
    PairOk {
        token: String,
    },
    Ack {
        ref_type: String,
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
        drives: Vec<DriveInfo>,
        monitors: Vec<MonitorInfo>,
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
    FacesDeckSync {
        faces_json: String,
    },
    Pong {
        client_ts_ms: i64,
        server_ts_ms: i64,
    },
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum ClientMessage {
    Auth {
        token: String,
    },
    PairVerify {
        code: String,
        #[serde(default = "default_device_name")]
        device_name: String,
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
}
