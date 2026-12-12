use crate::protocol::ServerMessage;
use base64::{engine::general_purpose::STANDARD as B64, Engine as _};
use sha2::{Digest, Sha256};
use std::time::{SystemTime, UNIX_EPOCH};
use tokio::sync::mpsc;
use windows::Foundation::TypedEventHandler;
use windows::Media::Control::{
    GlobalSystemMediaTransportControlsSession as MediaSession,
    GlobalSystemMediaTransportControlsSessionManager as SessionManager,
    GlobalSystemMediaTransportControlsSessionMediaProperties as MediaProperties,
    GlobalSystemMediaTransportControlsSessionPlaybackStatus as PlaybackStatus,
};
use windows::Storage::Streams::{Buffer, DataReader, InputStreamOptions};

#[derive(Debug)]
pub enum MediaEvent {
    SessionsChanged,
    MediaChanged,
    PlaybackChanged,
    TimelineChanged,
}

#[derive(Debug)]
pub enum MediaCommand {
    PlayPause,
    Next,
    Prev,
    Seek(u64),
}

#[derive(Debug, Clone, Default)]
pub struct MediaSnapshot {
    pub track: Option<ServerMessage>,
    pub playback: Option<ServerMessage>,
    pub thumb: Option<ServerMessage>,
    pub volume: Option<ServerMessage>,
}

struct ActiveSession {
    session: MediaSession,
    media_token: i64,
    playback_token: i64,
    timeline_token: i64,
}

impl ActiveSession {
    fn attach(session: MediaSession, tx: &mpsc::UnboundedSender<MediaEvent>) -> windows::core::Result<Self> {
        let tx_m = tx.clone();
        let media_token = session.MediaPropertiesChanged(&TypedEventHandler::new(move |_, _| {
            let _ = tx_m.send(MediaEvent::MediaChanged);
            Ok(())
        }))?;

        let tx_p = tx.clone();
        let playback_token = session.PlaybackInfoChanged(&TypedEventHandler::new(move |_, _| {
            let _ = tx_p.send(MediaEvent::PlaybackChanged);
            Ok(())
        }))?;

        let tx_t = tx.clone();
        let timeline_token = session.TimelinePropertiesChanged(&TypedEventHandler::new(move |_, _| {
            let _ = tx_t.send(MediaEvent::TimelineChanged);
            Ok(())
        }))?;

        Ok(Self {
            session,
            media_token,
            playback_token,
            timeline_token,
        })
    }

    fn detach(self) {
        let _ = self.session.RemoveMediaPropertiesChanged(self.media_token);
        let _ = self.session.RemovePlaybackInfoChanged(self.playback_token);
        let _ = self.session.RemoveTimelinePropertiesChanged(self.timeline_token);
    }
}

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn pick_best_session(manager: &SessionManager) -> Option<MediaSession> {
    let sessions = manager.GetSessions().ok()?;
    let count = sessions.Size().ok()?;
    let mut brave_fallback: Option<MediaSession> = None;

    for i in 0..count {
        if let Ok(s) = sessions.GetAt(i) {
            let app_id = s
                .SourceAppUserModelId()
                .map(|id| id.to_string_lossy().to_lowercase())
                .unwrap_or_default();

            if app_id.contains("brave") {
                let is_playing = s
                    .GetPlaybackInfo()
                    .and_then(|info| info.PlaybackStatus())
                    .map(|st| st == PlaybackStatus::Playing)
                    .unwrap_or(false);
                if is_playing {
                    return Some(s);
                }
                if brave_fallback.is_none() {
                    brave_fallback = Some(s);
                }
            }
        }
    }
    brave_fallback.or_else(|| manager.GetCurrentSession().ok())
}

fn make_track_id(title: &str, artist: &str, album: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(title.as_bytes());
    hasher.update(b"|");
    hasher.update(artist.as_bytes());
    hasher.update(b"|");
    hasher.update(album.as_bytes());
    hex::encode(&hasher.finalize()[..8])
}

fn build_playback_msg(session: &MediaSession) -> Option<ServerMessage> {
    let info = session.GetPlaybackInfo().ok()?;
    let status = info.PlaybackStatus().ok()?;
    let is_playing = status == PlaybackStatus::Playing;
    let state = match status {
        PlaybackStatus::Playing => "playing",
        PlaybackStatus::Paused => "paused",
        PlaybackStatus::Stopped => "stopped",
        _ => "paused",
    }
    .to_string();

    let rate = info
        .PlaybackRate()
        .and_then(|r| r.Value())
        .unwrap_or(1.0);

    let position_ms = session
        .GetTimelineProperties()
        .and_then(|tl| tl.Position())
        .map(|d| (d.Duration / 10_000).max(0) as u64)
        .unwrap_or(0);

    Some(ServerMessage::Playback {
        state,
        position_ms,
        rate: if is_playing { rate } else { 0.0 },
        updated_at_ms: now_ms(),
    })
}

fn read_thumbnail_b64(props: &MediaProperties) -> Option<(String, String)> {
    let thumb_ref = props.Thumbnail().ok()?;
    let stream = thumb_ref.OpenReadAsync().ok()?.join().ok()?;
    let size = stream.Size().ok()? as u32;
    if size == 0 || size > 2 * 1024 * 1024 {
        return None;
    }
    let content_type = stream
        .ContentType()
        .map(|s| s.to_string_lossy())
        .unwrap_or_else(|_| "image/jpeg".to_string());

    let buf = Buffer::Create(size).ok()?;
    stream
        .ReadAsync(&buf, size, InputStreamOptions::None)
        .ok()?
        .join()
        .ok()?;

    let reader = DataReader::FromBuffer(&buf).ok()?;
    let mut bytes = vec![0u8; size as usize];
    reader.ReadBytes(&mut bytes).ok()?;

    Some((content_type, B64.encode(&bytes)))
}

fn read_track_and_thumb(session: &MediaSession) -> Option<(ServerMessage, Option<ServerMessage>)> {
    let props = session.TryGetMediaPropertiesAsync().ok()?.join().ok()?;
    let title = props.Title().map(|s| s.to_string_lossy()).unwrap_or_default();
    let artist = props.Artist().map(|s| s.to_string_lossy()).unwrap_or_default();
    let album = props.AlbumTitle().map(|s| s.to_string_lossy()).unwrap_or_default();

    if title.is_empty() && artist.is_empty() {
        return None;
    }

    let duration_ms = session
        .GetTimelineProperties()
        .and_then(|tl| tl.EndTime())
        .map(|d| (d.Duration / 10_000).max(0) as u64)
        .unwrap_or(0);

    let source = session
        .SourceAppUserModelId()
        .map(|s| s.to_string_lossy())
        .unwrap_or_else(|_| "Unknown".to_string());

    let id = make_track_id(&title, &artist, &album);
    let track_msg = ServerMessage::Track {
        id: id.clone(),
        title,
        artist,
        album,
        duration_ms,
        source,
    };

    let thumb_msg = read_thumbnail_b64(&props).map(|(mime, data_b64)| {
        ServerMessage::ArtworkThumb {
            track_id: id,
            mime,
            data_b64,
        }
    });

    Some((track_msg, thumb_msg))
}

pub async fn run_media_loop(
    out_tx: mpsc::UnboundedSender<ServerMessage>,
    shared_state: std::sync::Arc<tokio::sync::RwLock<MediaSnapshot>>,
    mut cmd_rx: mpsc::UnboundedReceiver<MediaCommand>,
) -> windows::core::Result<()> {
    let manager = SessionManager::RequestAsync()?.join()?;
    let (tx, mut rx) = mpsc::unbounded_channel::<MediaEvent>();

    let tx_s = tx.clone();
    let _s_tok = manager.SessionsChanged(&TypedEventHandler::new(move |_, _| {
        let _ = tx_s.send(MediaEvent::SessionsChanged);
        Ok(())
    }))?;

    let tx_c = tx.clone();
    let _c_tok = manager.CurrentSessionChanged(&TypedEventHandler::new(move |_, _| {
        let _ = tx_c.send(MediaEvent::SessionsChanged);
        Ok(())
    }))?;

    let mut active: Option<ActiveSession> = None;

    if let Some(session) = pick_best_session(&manager) {
        if let Some((track, thumb)) = read_track_and_thumb(&session) {
            let pb = build_playback_msg(&session);
            let mut st = shared_state.write().await;
            st.track = Some(track.clone());
            st.thumb = thumb.clone();
            st.playback = pb.clone();
            let _ = out_tx.send(track);
            if let Some(t) = thumb {
                let _ = out_tx.send(t);
            }
            if let Some(p) = pb {
                let _ = out_tx.send(p);
            }
        }
        active = ActiveSession::attach(session, &tx).ok();
    }

    loop {
        tokio::select! {
            Some(evt) = rx.recv() => {
                match evt {
                    MediaEvent::SessionsChanged => {
                        let next = pick_best_session(&manager);
                        let changed = match (&active, &next) {
                            (Some(cur), Some(n)) => cur.session != *n,
                            (None, None) => false,
                            _ => true,
                        };
                        if changed {
                            if let Some(old) = active.take() {
                                old.detach();
                            }
                            if let Some(session) = next {
                                if let Some((track, thumb)) = read_track_and_thumb(&session) {
                                    let pb = build_playback_msg(&session);
                                    let mut st = shared_state.write().await;
                                    if st.track.as_ref() != Some(&track) {
                                        st.track = Some(track.clone());
                                        st.thumb = thumb.clone();
                                        let _ = out_tx.send(track);
                                        if let Some(t) = thumb {
                                            let _ = out_tx.send(t);
                                        }
                                    }
                                    if let Some(p) = pb {
                                        st.playback = Some(p.clone());
                                        let _ = out_tx.send(p);
                                    }
                                }
                                active = ActiveSession::attach(session, &tx).ok();
                            }
                        }
                    }
                    MediaEvent::MediaChanged => {
                        if let Some(ref cur) = active {
                            if let Some((track, thumb)) = read_track_and_thumb(&cur.session) {
                                let mut st = shared_state.write().await;
                                if st.track.as_ref() != Some(&track) {
                                    println!("[Media] Track -> {:?}", track);
                                    st.track = Some(track.clone());
                                    st.thumb = thumb.clone();
                                    let _ = out_tx.send(track);
                                    if let Some(t) = thumb {
                                        let _ = out_tx.send(t);
                                    }
                                }
                            }
                        }
                    }
                    MediaEvent::PlaybackChanged | MediaEvent::TimelineChanged => {
                        if let Some(ref cur) = active {
                            if let Some(pb) = build_playback_msg(&cur.session) {
                                let mut st = shared_state.write().await;
                                st.playback = Some(pb.clone());
                                let _ = out_tx.send(pb);
                            }
                        }
                    }
                }
            }
            Some(cmd) = cmd_rx.recv() => {
                if let Some(ref cur) = active {
                    match cmd {
                        MediaCommand::PlayPause => {
                            let _ = cur.session.TryTogglePlayPauseAsync().and_then(|op| op.join());
                        }
                        MediaCommand::Next => {
                            let _ = cur.session.TrySkipNextAsync().and_then(|op| op.join());
                        }
                        MediaCommand::Prev => {
                            let _ = cur.session.TrySkipPreviousAsync().and_then(|op| op.join());
                        }
                        MediaCommand::Seek(pos_ms) => {
                            let ticks = (pos_ms as i64) * 10_000;
                            let _ = cur.session.TryChangePlaybackPositionAsync(ticks).and_then(|op| op.join());
                        }
                    }
                }
            }
        }
    }
}
