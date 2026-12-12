use serde::{Deserialize, Serialize};
use serde_json::Value;

pub const PROTOCOL_VERSION: u32 = 1;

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
    Volume {
        master: u8,
        muted: bool,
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
