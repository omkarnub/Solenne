use crate::protocol::ServerMessage;
use serde::Serialize;
use std::sync::{Arc, RwLock as StdRwLock};
use base64::{engine::general_purpose::STANDARD as B64, Engine as _};
use sha2::{Digest, Sha256};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tokio::sync::mpsc;
use windows::Foundation::TypedEventHandler;
use windows::Media::MediaPlaybackAutoRepeatMode;
use windows::Media::Control::{
    GlobalSystemMediaTransportControlsSession as MediaSession,
    GlobalSystemMediaTransportControlsSessionManager as SessionManager,
    GlobalSystemMediaTransportControlsSessionMediaProperties as MediaProperties,
    GlobalSystemMediaTransportControlsSessionPlaybackStatus as PlaybackStatus,
};
use windows::Storage::Streams::{Buffer, DataReader, InputStreamOptions};
use windows::core::BOOL;
use windows::Win32::Foundation::{HWND, LPARAM};
use windows::Win32::UI::WindowsAndMessaging::{EnumWindows, GetWindowTextLengthW, GetWindowTextW, IsWindowVisible};

const TAB_CLOSE_GRACE: Duration = Duration::from_millis(1800);

#[derive(Debug)]
pub enum MediaEvent {
    Sessions,
    Media,
    Playback,
    Timeline,
}

#[derive(Debug)]
pub enum MediaCommand {
    PlayPause,
    Pause,
    Next,
    Prev,
    Seek(u64),
    ToggleShuffle,
    CycleRepeat,
    RefreshFilter,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct DetectedSession {
    pub app_id: String,
    pub label: String,
    pub is_playing: bool,
    pub is_followed: bool,
    pub is_ignored: bool,
}

#[derive(Debug, Clone, Default)]
pub struct MediaFilterConfig {
    pub pinned_source: String,
    pub ignored_apps: Vec<String>,
}

#[derive(Debug, Clone, Default)]
pub struct MediaSnapshot {
    pub track: Option<ServerMessage>,
    pub playback: Option<ServerMessage>,
    pub thumb: Option<ServerMessage>,
    pub volume: Option<ServerMessage>,
    pub system_toggles: Option<ServerMessage>,
    pub audio_mixer: Option<ServerMessage>,
    pub deck_sync: Option<ServerMessage>,
    pub clock_weather: Option<ServerMessage>,
    pub phone_settings: Option<ServerMessage>,
    pub system_stats: Option<ServerMessage>,
    pub windows_list: Option<ServerMessage>,
    pub clipboard_sync: Option<ServerMessage>,
    pub notification_feed: Option<ServerMessage>,
    pub local_lyrics: Option<ServerMessage>,
    pub detected_sessions: Vec<DetectedSession>,
}

struct ActiveSession {
    session: MediaSession,
    media_token: i64,
    playback_token: i64,
    timeline_token: i64,
}

impl ActiveSession {
    fn attach(
        session: MediaSession,
        tx: &mpsc::Sender<MediaEvent>,
    ) -> windows::core::Result<Self> {
        let tx_m = tx.clone();
        let media_token = session.MediaPropertiesChanged(&TypedEventHandler::new(move |_, _| {
            let _ = tx_m.try_send(MediaEvent::Media);
            Ok(())
        }))?;

        let tx_p = tx.clone();
        let playback_token =
            session.PlaybackInfoChanged(&TypedEventHandler::new(move |_, _| {
                let _ = tx_p.try_send(MediaEvent::Playback);
                Ok(())
            }))?;

        let tx_t = tx.clone();
        let timeline_token =
            session.TimelinePropertiesChanged(&TypedEventHandler::new(move |_, _| {
                let _ = tx_t.try_send(MediaEvent::Timeline);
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

fn session_status(session: &MediaSession) -> Option<PlaybackStatus> {
    session
        .GetPlaybackInfo()
        .and_then(|info| info.PlaybackStatus())
        .ok()
}

/// True if session is currently Playing, Paused, or Changing (not Closed/Stopped/Errored).
fn is_session_alive(session: &MediaSession) -> bool {
    let Some(status) = session_status(session) else {
        return false;
    };
    if status == PlaybackStatus::Closed || status == PlaybackStatus::Stopped {
        return false;
    }
    if status == PlaybackStatus::Changing {
        return true;
    }
    match session.TryGetMediaPropertiesAsync().and_then(|op| op.join()) {
        Ok(props) => {
            let title = props.Title().map(|s| s.to_string_lossy()).unwrap_or_default();
            let artist = props.Artist().map(|s| s.to_string_lossy()).unwrap_or_default();
            !title.is_empty() || !artist.is_empty()
        }
        Err(_) => false,
    }
}

/// Checks if a given session handle is still listed in Windows GSMTC GetSessions().
fn session_still_registered(manager: &SessionManager, target: &MediaSession) -> bool {
    let Ok(sessions) = manager.GetSessions() else {
        return false;
    };
    let Ok(count) = sessions.Size() else {
        return false;
    };
    for i in 0..count {
        if let Ok(s) = sessions.GetAt(i) {
            if s == *target {
                return true;
            }
        }
    }
    false
}

/// Scores a Windows GSMTC app ID across all popular music apps, browsers, and local media players.
/// Higher score wins when multiple sessions exist; an actively Playing session always beats a Paused one.
fn app_priority_score(app_id_lower: &str) -> i32 {
    const DEDICATED_MUSIC: &[&str] = &[
        "spotify",
        "applemusic",
        "appleinc.applemusic",
        "itunes",
        "cider",
        "youtubemusic",
        "ytmusic",
        "youtube_music",
        "tidal",
        "amazonmusic",
        "amazon.music",
        "deezer",
        "qobuz",
        "soundcloud",
        "musicbee",
        "foobar2000",
        "aimp",
        "winamp",
        "dopamine",
        "mediamonkey",
        "plexamp",
        "jellyfin",
        "roon",
        "zunemusic",
        "microsoft.zunemusic",
        "windowsmediaplayer",
        "microsoft.windowsmediaplayer",
    ];
    if DEDICATED_MUSIC.iter().any(|k| app_id_lower.contains(k)) {
        return 30;
    }

    const BROWSERS: &[&str] = &[
        "brave",
        "chrome",
        "msedge",
        "firefox",
        "opera",
        "vivaldi",
        "arc",
        "zen",
        "chromium",
        "waterfox",
    ];
    if BROWSERS.iter().any(|k| app_id_lower.contains(k)) {
        return 22;
    }

    const LOCAL_MEDIA: &[&str] = &[
        "vlc",
        "mpv",
        "potplayer",
        "mpc-hc",
        "mpc-be",
        "kodi",
        "wmplayer",
        "media.player",
        "zunevideo",
        "microsoft.zunevideo",
    ];
    if LOCAL_MEDIA.iter().any(|k| app_id_lower.contains(k)) {
        return 16;
    }

    10
}

fn is_browser_app_id(app_id_lower: &str) -> bool {
    const BROWSERS: &[&str] = &[
        "chrome", "msedge", "edge", "brave", "firefox", "opera",
        "vivaldi", "arc", "zen", "waterfox", "chromium", "floorp", "librewolf",
    ];
    BROWSERS.iter().any(|k| app_id_lower.contains(k))
}

fn match_web_player_from_title(title_lower: &str) -> Option<&'static str> {
    const WEB_PLAYERS: &[(&str, &str)] = &[
        ("youtube music", "YouTube Music"),
        ("music.youtube.com", "YouTube Music"),
        ("spotify", "Spotify"),
        ("apple music", "Apple Music"),
        ("music.apple.com", "Apple Music"),
        ("tidal", "TIDAL"),
        ("deezer", "Deezer"),
        ("amazon music", "Amazon Music"),
        ("music.amazon", "Amazon Music"),
        ("soundcloud", "SoundCloud"),
        ("bandcamp", "Bandcamp"),
        ("qobuz", "Qobuz"),
        ("pandora", "Pandora"),
        ("jiosaavn", "JioSaavn"),
        ("saavn", "JioSaavn"),
        ("gaana", "Gaana"),
        ("wynk", "Wynk Music"),
        ("hungama", "Hungama"),
        ("anghami", "Anghami"),
        ("qq music", "QQ Music"),
        ("y.qq.com", "QQ Music"),
        ("netease", "NetEase Music"),
        ("music.163.com", "NetEase Music"),
        ("网易云音乐", "NetEase Music"),
        ("kugou", "KuGou"),
        ("酷狗", "KuGou"),
        ("kuwo", "KuWo"),
        ("melon", "Melon"),
        ("genie", "Genie"),
        ("line music", "LINE Music"),
        ("yandex music", "Yandex Music"),
        ("яндекс музыка", "Yandex Music"),
        ("vk music", "VK Music"),
        ("zvuk", "Zvuk"),
        ("plexamp", "Plexamp"),
        ("plex", "Plex"),
        ("jellyfin", "Jellyfin"),
        ("navidrome", "Navidrome"),
        ("mixcloud", "Mixcloud"),
        ("audiomack", "Audiomack"),
        ("boomplay", "Boomplay"),
        ("iheartradio", "iHeartRadio"),
        ("iheart", "iHeartRadio"),
        ("tunein", "TuneIn"),
        ("twitch", "Twitch"),
        ("bilibili", "Bilibili"),
        ("niconico", "Niconico"),
        ("youtube", "YouTube"),
    ];
    for (needle, label) in WEB_PLAYERS {
        if title_lower.contains(needle) {
            return Some(*label);
        }
    }
    None
}

fn detect_browser_web_player(track_title: &str, track_artist: &str) -> Option<String> {
    unsafe extern "system" fn enum_proc(hwnd: HWND, lparam: LPARAM) -> BOOL {
        if !IsWindowVisible(hwnd).as_bool() {
            return BOOL(1);
        }
        let len = GetWindowTextLengthW(hwnd);
        if len <= 0 || len > 512 {
            return BOOL(1);
        }
        let mut buf = vec![0u16; (len as usize) + 1];
        let copied = GetWindowTextW(hwnd, &mut buf);
        if copied > 0 {
            let text = String::from_utf16_lossy(&buf[..copied as usize]);
            let titles = &mut *(lparam.0 as *mut Vec<String>);
            titles.push(text);
        }
        BOOL(1)
    }

    let mut titles: Vec<String> = Vec::with_capacity(48);
    unsafe {
        let ptr = &mut titles as *mut Vec<String> as isize;
        let _ = EnumWindows(Some(enum_proc), LPARAM(ptr));
    }

    let t_low = track_title.trim().to_lowercase();
    let a_low = track_artist.trim().to_lowercase();
    let mut fallback_match: Option<&'static str> = None;

    for raw_win in &titles {
        let w_low = raw_win.to_lowercase();
        let Some(player) = match_web_player_from_title(&w_low) else {
            continue;
        };
        if (!t_low.is_empty() && w_low.contains(&t_low))
            || (!a_low.is_empty() && a_low.len() >= 3 && w_low.contains(&a_low))
        {
            return Some(player.to_string());
        }
        if fallback_match.is_none() || (fallback_match == Some("YouTube") && player != "YouTube") {
            fallback_match = Some(player);
        }
    }
    fallback_match.map(|s| s.to_string())
}

fn clean_app_label(raw: &str) -> String {
    let low = raw.to_lowercase();
    const KNOWN_APPS: &[(&str, &str)] = &[
        ("youtube music", "YouTube Music"),
        ("youtubemusic", "YouTube Music"),
        ("ytmdesktop", "YouTube Music"),
        ("pear-desktop", "YouTube Music"),
        ("spotify", "Spotify"),
        ("applemusic", "Apple Music"),
        ("apple music", "Apple Music"),
        ("itunes", "Apple Music"),
        ("cider", "Cider"),
        ("tidal", "TIDAL"),
        ("deezer", "Deezer"),
        ("amazonmusic", "Amazon Music"),
        ("amazon music", "Amazon Music"),
        ("qobuz", "Qobuz"),
        ("soundcloud", "SoundCloud"),
        ("pandora", "Pandora"),
        ("jiosaavn", "JioSaavn"),
        ("gaana", "Gaana"),
        ("wynk", "Wynk Music"),
        ("anghami", "Anghami"),
        ("cloudmusic", "NetEase Music"),
        ("netease", "NetEase Music"),
        ("qqmusic", "QQ Music"),
        ("kugou", "KuGou"),
        ("kuwo", "KuWo"),
        ("melon", "Melon"),
        ("yandex", "Yandex Music"),
        ("vkmusic", "VK Music"),
        ("plexamp", "Plexamp"),
        ("plex", "Plex"),
        ("jellyfin", "Jellyfin"),
        ("foobar", "foobar2000"),
        ("musicbee", "MusicBee"),
        ("aimp", "AIMP"),
        ("winamp", "Winamp"),
        ("mediamonkey", "MediaMonkey"),
        ("dopamine", "Dopamine"),
        ("harmonoid", "Harmonoid"),
        ("nuclear", "Nuclear"),
        ("roon", "Roon"),
        ("audirvana", "Audirvana"),
        ("vlc", "VLC"),
        ("potplayer", "PotPlayer"),
        ("mpv", "mpv"),
        ("mpc-hc", "MPC-HC"),
        ("mpc-be", "MPC-BE"),
        ("kodi", "Kodi"),
        ("zune", "Media Player"),
        ("media.player", "Media Player"),
        ("discord", "Discord"),
        ("brave", "Brave"),
        ("chrome", "Chrome"),
        ("msedge", "Edge"),
        ("edge", "Edge"),
        ("firefox", "Firefox"),
        ("opera", "Opera"),
        ("vivaldi", "Vivaldi"),
        ("arc", "Arc"),
        ("zen", "Zen"),
    ];
    for (needle, label) in KNOWN_APPS {
        if low.contains(needle) {
            return (*label).into();
        }
    }
    let base = raw.trim_end_matches(".exe").rsplit('!').next().unwrap_or(raw);
    let short = base.rsplit('.').next().unwrap_or(base);
    if short.is_empty() { "Media Player".into() } else { short.chars().take(22).collect() }
}

fn resolve_worldwide_source_label(raw_app_id: &str, title: &str, artist: &str) -> String {
    let low = raw_app_id.to_lowercase();
    if is_browser_app_id(&low) {
        if let Some(web_player) = detect_browser_web_player(title, artist) {
            return web_player;
        }
    }
    clean_app_label(raw_app_id)
}

fn is_app_ignored(app_id_lower: &str, ignored: &[String]) -> bool {
    ignored.iter().any(|pat| {
        let p = pat.trim().to_lowercase();
        !p.is_empty() && app_id_lower.contains(&p)
    })
}

fn collect_detected_sessions(
    manager: &SessionManager,
    followed_app_id: Option<&str>,
    filter: &MediaFilterConfig,
) -> Vec<DetectedSession> {
    let mut out = Vec::new();
    let Ok(sessions) = manager.GetSessions() else { return out; };
    let Ok(count) = sessions.Size() else { return out; };
    let followed_low = followed_app_id.map(|s| s.to_lowercase()).unwrap_or_default();

    for i in 0..count {
        if let Ok(s) = sessions.GetAt(i) {
            if session_status(&s) == Some(PlaybackStatus::Closed) {
                continue;
            }
            let app_id = s
                .SourceAppUserModelId()
                .map(|id| id.to_string_lossy().to_string())
                .unwrap_or_default();
            if app_id.is_empty() {
                continue;
            }
            let low = app_id.to_lowercase();
            let is_playing = session_status(&s) == Some(PlaybackStatus::Playing);
            let is_ignored = is_app_ignored(&low, &filter.ignored_apps);
            let is_followed = !followed_low.is_empty() && low == followed_low;
            out.push(DetectedSession {
                label: clean_app_label(&app_id),
                app_id,
                is_playing,
                is_followed,
                is_ignored,
            });
        }
    }
    out
}

fn pick_best_session(
    manager: &SessionManager,
    filter: &MediaFilterConfig,
) -> Option<MediaSession> {
    let sessions = manager.GetSessions().ok()?;
    let count = sessions.Size().ok()?;
    let mut best_alive: Option<MediaSession> = None;
    let mut best_alive_score = i32::MIN;
    let mut best_any: Option<MediaSession> = None;
    let mut best_any_score = i32::MIN;

    let pinned = filter.pinned_source.trim().to_lowercase();
    let has_pin = !pinned.is_empty() && pinned != "auto";

    for i in 0..count {
        if let Ok(s) = sessions.GetAt(i) {
            let app_id = s
                .SourceAppUserModelId()
                .map(|id| id.to_string_lossy().to_lowercase())
                .unwrap_or_default();

            if is_app_ignored(&app_id, &filter.ignored_apps) {
                continue;
            }
            if has_pin && !app_id.contains(&pinned) {
                continue;
            }

            let base_score = app_priority_score(&app_id);

            if session_status(&s) != Some(PlaybackStatus::Closed) && base_score > best_any_score {
                best_any_score = base_score;
                best_any = Some(s.clone());
            }

            if is_session_alive(&s) {
                let is_playing = session_status(&s) == Some(PlaybackStatus::Playing);
                let score = (if is_playing { 100 } else { 0 }) + base_score;
                if score > best_alive_score {
                    best_alive_score = score;
                    best_alive = Some(s);
                }
            }
        }
    }

    if best_alive.is_some() {
        return best_alive;
    }

    if !has_pin {
        if let Ok(cur) = manager.GetCurrentSession() {
            let app_id = cur
                .SourceAppUserModelId()
                .map(|id| id.to_string_lossy().to_lowercase())
                .unwrap_or_default();
            if !is_app_ignored(&app_id, &filter.ignored_apps) && is_session_alive(&cur) {
                return Some(cur);
            }
        }
    }

    best_any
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

/// Returns (ServerMessage::Playback, is_playing, is_terminal_closed_or_stopped)
fn build_playback_msg(session: &MediaSession) -> Option<(ServerMessage, bool, bool)> {
    let info = session.GetPlaybackInfo().ok()?;
    let status = info.PlaybackStatus().ok()?;

    let is_playing = status == PlaybackStatus::Playing;
    let is_stopped_or_closed =
        status == PlaybackStatus::Closed || status == PlaybackStatus::Stopped;

    // During track skip or seek, Brave briefly reports Stopped/Changing;
    // send "paused" so the seekbar holds steady without flashing "Nothing playing".
    let state = if is_playing { "playing" } else { "paused" }.to_string();

    let raw_rate = info
        .PlaybackRate()
        .and_then(|r| r.Value())
        .unwrap_or(1.0);
    let rate = if raw_rate.is_finite() && raw_rate > 0.0 {
        raw_rate.clamp(0.25, 4.0)
    } else {
        1.0
    };

    let now = now_ms();
    let position_ms = if let Ok(tl) = session.GetTimelineProperties() {
        let raw_pos = tl
            .Position()
            .map(|d| (d.Duration / 10_000).max(0) as u64)
            .unwrap_or(0);
        let end_ms = tl
            .EndTime()
            .map(|d| (d.Duration / 10_000).max(0) as u64)
            .unwrap_or(0);
        let mut extrapolated = raw_pos;
        if is_playing {
            if let Ok(dt) = tl.LastUpdatedTime() {
                // Windows FILETIME (100ns ticks since 1601-01-01) -> Unix ms
                const FILETIME_EPOCH_DIFF_MS: i64 = 11_644_473_600_000;
                const MIN_VALID_UNIX_MS: i64 = 1_577_836_800_000; // 2020-01-01
                let updated_unix_ms = (dt.UniversalTime / 10_000) - FILETIME_EPOCH_DIFF_MS;
                let max_delta_ms = if end_ms > raw_pos {
                    ((end_ms - raw_pos) as i64).saturating_add(5_000)
                } else {
                    3_600_000
                };
                if updated_unix_ms >= MIN_VALID_UNIX_MS && now > updated_unix_ms {
                    let delta_ms = now - updated_unix_ms;
                    if delta_ms <= max_delta_ms {
                        extrapolated = raw_pos.saturating_add(((delta_ms as f64) * rate).round() as u64);
                        if end_ms > 0 && extrapolated > end_ms {
                            extrapolated = end_ms;
                        }
                    }
                }
            }
        }
        extrapolated
    } else {
        0
    };

    let shuffle = info
        .IsShuffleActive()
        .and_then(|v| v.Value())
        .unwrap_or(false);

    let repeat = info
        .AutoRepeatMode()
        .and_then(|v| v.Value())
        .map(|m| match m {
            MediaPlaybackAutoRepeatMode::Track => "one",
            MediaPlaybackAutoRepeatMode::List => "all",
            _ => "none",
        })
        .unwrap_or("none")
        .to_string();

    Some((
        ServerMessage::Playback {
            state,
            position_ms,
            rate: if is_playing { rate } else { 0.0 },
            updated_at_ms: now,
            shuffle,
            repeat,
        },
        is_playing,
        is_stopped_or_closed,
    ))
}

fn read_thumbnail_b64(props: &MediaProperties) -> Option<(String, String)> {
    let thumb_ref = props.Thumbnail().ok()?;
    let stream = thumb_ref.OpenReadAsync().ok()?.join().ok()?;
    let size_u64 = stream.Size().ok()?;
    if size_u64 == 0 || size_u64 > 2 * 1024 * 1024 {
        return None;
    }
    let size = size_u64 as u32;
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
    let album = props
        .AlbumTitle()
        .map(|s| s.to_string_lossy())
        .unwrap_or_default();

    if title.is_empty() && artist.is_empty() {
        return None;
    }

    let duration_ms = session
        .GetTimelineProperties()
        .and_then(|tl| tl.EndTime())
        .map(|d| (d.Duration / 10_000).max(0) as u64)
        .unwrap_or(0);

    let raw_source = session
        .SourceAppUserModelId()
        .map(|s| s.to_string_lossy())
        .unwrap_or_else(|_| "Unknown".to_string());
    let source = resolve_worldwide_source_label(&raw_source, &title, &artist);

    let id = make_track_id(&title, &artist, &album);
    let track_msg = ServerMessage::Track {
        id: id.clone(),
        title,
        artist,
        album,
        duration_ms,
        source,
    };

    let thumb_msg = read_thumbnail_b64(&props).map(|(mime, data_b64)| ServerMessage::ArtworkThumb {
        track_id: id,
        mime,
        data_b64,
    });

    Some((track_msg, thumb_msg))
}

fn read_track_metadata_only(session: &MediaSession) -> Option<ServerMessage> {
    let props = session.TryGetMediaPropertiesAsync().ok()?.join().ok()?;
    let title = props.Title().map(|s| s.to_string_lossy()).unwrap_or_default();
    let artist = props.Artist().map(|s| s.to_string_lossy()).unwrap_or_default();
    let album = props
        .AlbumTitle()
        .map(|s| s.to_string_lossy())
        .unwrap_or_default();
    if title.is_empty() && artist.is_empty() {
        return None;
    }
    let duration_ms = session
        .GetTimelineProperties()
        .and_then(|tl| tl.EndTime())
        .map(|d| (d.Duration / 10_000).max(0) as u64)
        .unwrap_or(0);
    let raw_source = session
        .SourceAppUserModelId()
        .map(|s| s.to_string_lossy())
        .unwrap_or_else(|_| "Unknown".to_string());
    let source = resolve_worldwide_source_label(&raw_source, &title, &artist);
    let id = make_track_id(&title, &artist, &album);
    Some(ServerMessage::Track {
        id,
        title,
        artist,
        album,
        duration_ms,
        source,
    })
}

async fn broadcast_stopped(
    out_tx: &mpsc::Sender<ServerMessage>,
    shared_state: &std::sync::Arc<tokio::sync::RwLock<MediaSnapshot>>,
    stopped_sent: &mut bool,
    is_playing: &mut bool,
    closing_since: &mut Option<Instant>,
) {
    *is_playing = false;
    *closing_since = None;
    if *stopped_sent {
        return;
    }
    *stopped_sent = true;

    let empty_track = ServerMessage::Track {
        id: String::new(),
        title: String::new(),
        artist: String::new(),
        album: String::new(),
        duration_ms: 0,
        source: String::new(),
    };
    let stopped_pb = ServerMessage::Playback {
        state: "stopped".into(),
        position_ms: 0,
        rate: 0.0,
        updated_at_ms: now_ms(),
        shuffle: false,
        repeat: "none".into(),
    };
    let mut st = shared_state.write().await;
    st.track = Some(empty_track.clone());
    st.thumb = None;
    st.playback = Some(stopped_pb.clone());
    let _ = out_tx.try_send(empty_track);
    let _ = out_tx.try_send(stopped_pb);
    #[cfg(debug_assertions)]
    println!("[Media] Session closed -> stopped");
}

async fn publish_session_state(
    session: &MediaSession,
    out_tx: &mpsc::Sender<ServerMessage>,
    shared_state: &std::sync::Arc<tokio::sync::RwLock<MediaSnapshot>>,
    stopped_sent: &mut bool,
    is_playing: &mut bool,
    closing_since: &mut Option<Instant>,
) -> bool {
    let track_opt = read_track_and_thumb(session);
    let pb_opt = build_playback_msg(session);

    match (track_opt, pb_opt) {
        (Some((track, thumb)), Some((pb, playing, is_closed))) => {
            if is_closed {
                // Hold steady during grace period (could be track switch or seek)
                *is_playing = false;
                closing_since.get_or_insert_with(Instant::now);
                let mut st = shared_state.write().await;
                st.playback = Some(pb.clone());
                let _ = out_tx.try_send(pb);
                return false;
            }
            *stopped_sent = false;
            *is_playing = playing;
            *closing_since = None;

            let mut st = shared_state.write().await;
            if st.track.as_ref() != Some(&track) {
                #[cfg(debug_assertions)]
                println!("[Media] Track -> {:?}", track);
                st.track = Some(track.clone());
                st.thumb = thumb.clone();
                let _ = out_tx.try_send(track);
                if let Some(t) = thumb {
                    let _ = out_tx.try_send(t);
                }
            }
            st.playback = Some(pb.clone());
            let _ = out_tx.try_send(pb);
            true
        }
        _ => {
            *is_playing = false;
            closing_since.get_or_insert_with(Instant::now);
            false
        }
    }
}

pub async fn run_media_loop(
    out_tx: mpsc::Sender<ServerMessage>,
    shared_state: std::sync::Arc<tokio::sync::RwLock<MediaSnapshot>>,
    filter_cfg: Arc<StdRwLock<MediaFilterConfig>>,
    mut cmd_rx: mpsc::Receiver<MediaCommand>,
) -> windows::core::Result<()> {
    let manager = SessionManager::RequestAsync()?.join()?;
    let (tx, mut rx) = mpsc::channel::<MediaEvent>(128);

    let tx_s = tx.clone();
    let _s_tok = manager.SessionsChanged(&TypedEventHandler::new(move |_, _| {
        let _ = tx_s.try_send(MediaEvent::Sessions);
        Ok(())
    }))?;

    let tx_c = tx.clone();
    let _c_tok = manager.CurrentSessionChanged(&TypedEventHandler::new(move |_, _| {
        let _ = tx_c.try_send(MediaEvent::Sessions);
        Ok(())
    }))?;

    let mut active: Option<ActiveSession> = None;
    let mut is_playing = false;
    let mut stopped_sent = true;
    let mut closing_since: Option<Instant> = None;
    let mut last_pb_sync: Option<(u64, f64, Instant)> = None;

    if let Some(session) = pick_best_session(&manager, &filter_cfg.read().map(|g| g.clone()).unwrap_or_default()) {
        let _ = publish_session_state(
            &session,
            &out_tx,
            &shared_state,
            &mut stopped_sent,
            &mut is_playing,
            &mut closing_since,
        )
        .await;
        active = ActiveSession::attach(session, &tx).ok();
    }

    loop {
        {
            let cur_filter = filter_cfg.read().map(|g| g.clone()).unwrap_or_default();
            let followed_id = active.as_ref().and_then(|a| {
                a.session.SourceAppUserModelId().ok().map(|s| s.to_string_lossy().to_string())
            });
            let detected = collect_detected_sessions(&manager, followed_id.as_deref(), &cur_filter);
            if shared_state.read().await.detected_sessions != detected {
                shared_state.write().await.detected_sessions = detected;
            }
        }
        // Lightweight watchdog: runs ONLY while actively playing OR confirming a tab close.
        // Zero wakeups (0% CPU) when paused or stopped.
        let need_tick = is_playing || closing_since.is_some();
        let tick_ms = if closing_since.is_some() { 450 } else { 1000 };
        let watchdog = async move {
            if need_tick {
                tokio::time::sleep(Duration::from_millis(tick_ms)).await;
            } else {
                std::future::pending::<()>().await;
            }
        };

        tokio::select! {
            _ = watchdog => {
                // First check if active session recovered or is still alive
                let active_registered = active
                    .as_ref()
                    .map(|cur| session_still_registered(&manager, &cur.session))
                    .unwrap_or(false);
                let active_alive = active
                    .as_ref()
                    .map(|cur| is_session_alive(&cur.session))
                    .unwrap_or(false);

                if active_registered && active_alive {
                    // Session is healthy! Sync playback if it paused/resumed silently.
                    if closing_since.is_some() {
                        if let Some(ref cur) = active {
                            let _ = publish_session_state(
                                &cur.session,
                                &out_tx,
                                &shared_state,
                                &mut stopped_sent,
                                &mut is_playing,
                                &mut closing_since,
                            ).await;
                        }
                    } else if let Some(ref cur) = active {
                        if let Some((pb, playing, is_closed)) = build_playback_msg(&cur.session) {
                            if is_closed {
                                is_playing = false;
                                last_pb_sync = None;
                                closing_since.get_or_insert_with(Instant::now);
                            } else if !playing {
                                is_playing = false;
                                last_pb_sync = None;
                                let mut st = shared_state.write().await;
                                st.playback = Some(pb.clone());
                                let _ = out_tx.try_send(pb);
                            } else if let ServerMessage::Playback { position_ms, rate, .. } = &pb {
                                // Resync Android if SMTC position drifted >= 600ms (seek/buffer) or every 5s
                                let should_resync = match last_pb_sync {
                                    None => true,
                                    Some((prev_pos, prev_rate, prev_at)) => {
                                        let elapsed_ms = prev_at.elapsed().as_millis() as f64;
                                        let eff_r = if prev_rate > 0.0 { prev_rate } else { 1.0 };
                                        let expected = prev_pos.saturating_add((elapsed_ms * eff_r).round() as u64);
                                        let drift = (*position_ms).abs_diff(expected);
                                        drift >= 600 || prev_at.elapsed() >= Duration::from_secs(5)
                                    }
                                };
                                if should_resync {
                                    last_pb_sync = Some((*position_ms, *rate, Instant::now()));
                                    let mut st = shared_state.write().await;
                                    st.playback = Some(pb.clone());
                                    let _ = out_tx.try_send(pb);
                                }
                            }
                        }
                    }
                } else {
                    // Session appears closed or missing -> check if another live session exists
                    let best = pick_best_session(&manager, &filter_cfg.read().map(|g| g.clone()).unwrap_or_default()).filter(is_session_alive);
                    if let Some(session) = best {
                        let same = active.as_ref().map(|c| c.session == session).unwrap_or(false);
                        if !same {
                            if let Some(old) = active.take() {
                                old.detach();
                            }
                            active = ActiveSession::attach(session.clone(), &tx).ok();
                        }
                        let _ = publish_session_state(
                            &session,
                            &out_tx,
                            &shared_state,
                            &mut stopped_sent,
                            &mut is_playing,
                            &mut closing_since,
                        ).await;
                    } else {
                        // Debounce before declaring stopped so track skips / seeks never flash "Nothing playing"
                        let started = closing_since.get_or_insert_with(Instant::now);
                        if started.elapsed() >= TAB_CLOSE_GRACE {
                            if !active_registered {
                                if let Some(old) = active.take() {
                                    old.detach();
                                }
                            }
                            broadcast_stopped(
                                &out_tx,
                                &shared_state,
                                &mut stopped_sent,
                                &mut is_playing,
                                &mut closing_since,
                            ).await;
                        }
                    }
                }
            }
            Some(evt) = rx.recv() => {
                match evt {
                    MediaEvent::Sessions => {
                        let next = pick_best_session(&manager, &filter_cfg.read().map(|g| g.clone()).unwrap_or_default());
                        let same_session = match (&active, &next) {
                            (Some(cur), Some(n)) => cur.session == *n,
                            _ => false,
                        };
                        if same_session {
                            if let Some(ref cur) = active {
                                let _ = publish_session_state(
                                    &cur.session,
                                    &out_tx,
                                    &shared_state,
                                    &mut stopped_sent,
                                    &mut is_playing,
                                    &mut closing_since,
                                ).await;
                            }
                        } else if let Some(session) = next {
                            if let Some(old) = active.take() {
                                old.detach();
                            }
                            let _ = publish_session_state(
                                &session,
                                &out_tx,
                                &shared_state,
                                &mut stopped_sent,
                                &mut is_playing,
                                &mut closing_since,
                            ).await;
                            active = ActiveSession::attach(session, &tx).ok();
                        } else {
                            // No session in GSMTC right now -> detach old and start grace timer
                            if let Some(old) = active.take() {
                                old.detach();
                            }
                            is_playing = false;
                            closing_since.get_or_insert_with(Instant::now);
                        }
                    }
                    MediaEvent::Media => {
                        // NEVER detach `active` here — Brave briefly emits empty props during Next/Prev/Seek!
                        if let Some(ref cur) = active {
                            let _ = publish_session_state(
                                &cur.session,
                                &out_tx,
                                &shared_state,
                                &mut stopped_sent,
                                &mut is_playing,
                                &mut closing_since,
                            ).await;
                        }
                    }
                    MediaEvent::Playback | MediaEvent::Timeline => {
                        // NEVER detach `active` here — Brave briefly emits Stopped during Next/Prev/Seek!
                        if let Some(ref cur) = active {
                            match build_playback_msg(&cur.session) {
                                Some((pb, playing, is_closed)) => {
                                    if is_closed {
                                        is_playing = false;
                                        closing_since.get_or_insert_with(Instant::now);
                                    } else {
                                        stopped_sent = false;
                                        is_playing = playing;
                                        closing_since = None;
                                    }
                                    // Refresh metadata only; fetch 2 MiB thumbnail only if track ID actually changed.
                                    if !is_closed {
                                        if let Some(meta) = read_track_metadata_only(&cur.session) {
                                            let prev_id = match &shared_state.read().await.track {
                                                Some(ServerMessage::Track { id, .. }) => id.clone(),
                                                _ => String::new(),
                                            };
                                            let new_id = match &meta {
                                                ServerMessage::Track { id, .. } => id.clone(),
                                                _ => String::new(),
                                            };
                                            if new_id != prev_id {
                                                if let Some((track, thumb)) = read_track_and_thumb(&cur.session) {
                                                    let mut st = shared_state.write().await;
                                                    st.track = Some(track.clone());
                                                    st.thumb = thumb.clone();
                                                    let _ = out_tx.try_send(track);
                                                    if let Some(t) = thumb {
                                                        let _ = out_tx.try_send(t);
                                                    }
                                                }
                                            } else {
                                                let mut st = shared_state.write().await;
                                                if st.track.as_ref() != Some(&meta) {
                                                    st.track = Some(meta.clone());
                                                    let _ = out_tx.try_send(meta);
                                                }
                                            }
                                        }
                                    }
                                    let mut st = shared_state.write().await;
                                    st.playback = Some(pb.clone());
                                    let _ = out_tx.try_send(pb);
                                }
                                None => {
                                    is_playing = false;
                                    closing_since.get_or_insert_with(Instant::now);
                                }
                            }
                        }
                    }
                }
            }
            Some(mut cmd) = cmd_rx.recv() => {
                // Coalesce burst Seek commands without dropping a trailing non-Seek command.
                let mut trailing_cmd: Option<MediaCommand> = None;
                if matches!(cmd, MediaCommand::Seek(_)) {
                    while let Ok(next_cmd) = cmd_rx.try_recv() {
                        if matches!(next_cmd, MediaCommand::Seek(_)) {
                            cmd = next_cmd;
                        } else {
                            trailing_cmd = Some(next_cmd);
                            break;
                        }
                    }
                }
                let cmds_to_run = std::iter::once(cmd).chain(trailing_cmd);
                for run_cmd in cmds_to_run {
                    if matches!(run_cmd, MediaCommand::RefreshFilter) {
                        let _ = tx.send(MediaEvent::Sessions);
                        continue;
                    }
                    if active.is_none() {
                        if let Some(session) = pick_best_session(&manager, &filter_cfg.read().map(|g| g.clone()).unwrap_or_default()) {
                            active = ActiveSession::attach(session, &tx).ok();
                        }
                    }
                    if let Some(ref cur) = active {
                        match run_cmd {
                            MediaCommand::PlayPause => {
                                let _ = cur.session.TryTogglePlayPauseAsync();
                            }
                            MediaCommand::Pause => {
                                let _ = cur.session.TryPauseAsync();
                            }
                            MediaCommand::Next => {
                                let _ = cur.session.TrySkipNextAsync();
                            }
                            MediaCommand::Prev => {
                                let _ = cur.session.TrySkipPreviousAsync();
                            }
                            MediaCommand::Seek(pos_ms) => {
                                let mut ticks = (pos_ms as i64).saturating_mul(10_000).max(0);
                                if let Ok(tl) = cur.session.GetTimelineProperties() {
                                    if let Ok(end) = tl.EndTime() {
                                        if end.Duration > 0 {
                                            ticks = ticks.min(end.Duration);
                                        }
                                    }
                                }
                                let _ = cur.session.TryChangePlaybackPositionAsync(ticks);
                            }
                            MediaCommand::ToggleShuffle => {
                                let current = cur.session
                                    .GetPlaybackInfo()
                                    .and_then(|i| i.IsShuffleActive())
                                    .and_then(|v| v.Value())
                                    .unwrap_or(false);
                                let _ = cur.session.TryChangeShuffleActiveAsync(!current);
                            }
                            MediaCommand::RefreshFilter => {}
                            MediaCommand::CycleRepeat => {
                                let current = cur.session
                                    .GetPlaybackInfo()
                                    .and_then(|i| i.AutoRepeatMode())
                                    .and_then(|v| v.Value())
                                    .unwrap_or(MediaPlaybackAutoRepeatMode::None);
                                let next = match current {
                                    MediaPlaybackAutoRepeatMode::None => MediaPlaybackAutoRepeatMode::List,
                                    MediaPlaybackAutoRepeatMode::List => MediaPlaybackAutoRepeatMode::Track,
                                    _ => MediaPlaybackAutoRepeatMode::None,
                                };
                                let _ = cur.session.TryChangeAutoRepeatModeAsync(next);
                            }
                        }
                    }
                }
            }
        }
    }
}
