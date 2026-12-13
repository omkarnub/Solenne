use discord_rich_presence::{activity, DiscordIpc, DiscordIpcClient};
use serde_json::Value;
use std::collections::HashMap;
use std::sync::{mpsc as std_mpsc, Arc, RwLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

#[derive(Debug, Clone)]
pub enum DiscordRpcCmd {
    Configure {
        enabled: bool,
        client_id: String,
    },
    TrackUpdate {
        title: String,
        artist: String,
        album: String,
        source: String,
        duration_ms: u64,
        position_ms: u64,
        is_playing: bool,
    },
    Clear,
}

fn now_epoch_secs() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

fn clean_query(s: &str) -> String {
    s.chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == ' ' {
                c
            } else {
                ' '
            }
        })
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join("+")
}

fn fetch_itunes_art_url(title: &str, artist: &str) -> Option<String> {
    let q = if artist.trim().is_empty() {
        clean_query(title)
    } else {
        format!("{} {}", title, artist)
            .split_whitespace()
            .collect::<Vec<_>>()
            .join("+")
    };
    if q.is_empty() {
        return None;
    }
    let url = format!(
        "https://itunes.apple.com/search?term={}&media=music&entity=song&limit=3",
        clean_query(&q)
    );
    let resp = ureq::get(&url)
        .timeout(Duration::from_secs(4))
        .set("User-Agent", "Solenne-PC/0.3")
        .call()
        .ok()?;
    let json: Value = resp.into_json().ok()?;
    let first = json.get("results")?.as_array()?.first()?;
    let art100 = first.get("artworkUrl100")?.as_str()?;
    Some(art100.replace("100x100bb", "600x600bb"))
}

fn pad_discord_str(s: &str, fallback: &str) -> String {
    let trimmed = s.trim();
    if trimmed.is_empty() {
        return fallback.to_string();
    }
    if trimmed.chars().count() < 2 {
        format!("{trimmed} ")
    } else {
        trimmed.chars().take(120).collect()
    }
}

pub fn spawn_discord_rpc_thread(
    initial_enabled: bool,
    initial_client_id: String,
    status_out: Arc<RwLock<String>>,
    on_status_change: Arc<dyn Fn() + Send + Sync>,
) -> std_mpsc::Sender<DiscordRpcCmd> {
    let (tx, rx) = std_mpsc::channel::<DiscordRpcCmd>();

    std::thread::spawn(move || {
        let mut enabled = initial_enabled;
        let mut client_id = initial_client_id.trim().to_string();
        let mut client: Option<DiscordIpcClient> = None;
        let mut art_cache: HashMap<String, Option<String>> = HashMap::new();
        let mut last_track: Option<(String, String, String, String, u64, u64, bool)> = None;

        let set_status = |msg: &str| {
            let mut changed = false;
            if let Ok(mut guard) = status_out.write() {
                if *guard != msg {
                    *guard = msg.to_string();
                    changed = true;
                }
            }
            if changed {
                on_status_change();
            }
        };

        let disconnect = |cli: &mut Option<DiscordIpcClient>| {
            if let Some(mut c) = cli.take() {
                let _ = c.clear_activity();
                let _ = c.close();
            }
        };

        let ensure_connected = |cli: &mut Option<DiscordIpcClient>, cid: &str| -> bool {
            if cid.is_empty() {
                return false;
            }
            if cli.is_some() {
                return true;
            }
            match DiscordIpcClient::new(cid) {
                Ok(mut c) => {
                    if c.connect().is_ok() {
                        *cli = Some(c);
                        true
                    } else {
                        false
                    }
                }
                Err(_) => false,
            }
        };

        let push_presence = |cli: &mut Option<DiscordIpcClient>,
                             cid: &str,
                             cache: &mut HashMap<String, Option<String>>,
                             title: &str,
                             artist: &str,
                             album: &str,
                             source: &str,
                             duration_ms: u64,
                             position_ms: u64,
                             is_playing: bool| {
            if !is_playing || title.trim().is_empty() {
                if let Some(ref mut c) = cli {
                    let _ = c.clear_activity();
                }
                set_status(if cli.is_some() { "Idle" } else { "Ready" });
                return;
            }
            if !ensure_connected(cli, cid) {
                set_status("Discord not detected");
                return;
            }
            let cache_key = format!("{}|{}", title.to_lowercase(), artist.to_lowercase());
            let art_url = if let Some(cached) = cache.get(&cache_key) {
                cached.clone()
            } else {
                let fetched = fetch_itunes_art_url(title, artist);
                if cache.len() > 64 {
                    cache.clear();
                }
                cache.insert(cache_key, fetched.clone());
                fetched
            };

            let details = pad_discord_str(title, "Listening");
            let state_text = if !artist.trim().is_empty() {
                pad_discord_str(&format!("by {}", artist.trim()), "Solenne")
            } else {
                pad_discord_str(source, "Solenne")
            };
            let large_text = if !album.trim().is_empty() {
                pad_discord_str(album, &details)
            } else {
                details.clone()
            };

            let now = now_epoch_secs();
            let start_ts = now - (position_ms / 1000) as i64;
            let mut ts = activity::Timestamps::new().start(start_ts);
            if duration_ms > 0 {
                let end_ts = start_ts + (duration_ms / 1000) as i64;
                if end_ts > now {
                    ts = ts.end(end_ts);
                }
            }

            let mut act = activity::Activity::new()
                .details(&details)
                .state(&state_text)
                .timestamps(ts);

            let img_ref = art_url.as_deref();
            if let Some(img) = img_ref {
                let assets = activity::Assets::new()
                    .large_image(img)
                    .large_text(&large_text);
                act = act.assets(assets);
            }

            if let Some(ref mut c) = cli {
                if c.set_activity(act).is_err() {
                    // Pipe dropped (Discord restarted) — close so next update reconnects cleanly
                    disconnect(cli);
                    set_status("Discord reconnecting...");
                } else {
                    set_status("Live on Discord");
                }
            }
        };

        if !enabled {
            set_status("Off");
        } else if client_id.is_empty() {
            set_status("Add Discord App ID");
        } else {
            set_status("Ready");
        }

        loop {
            match rx.recv_timeout(Duration::from_secs(15)) {
                Ok(DiscordRpcCmd::Configure {
                    enabled: next_en,
                    client_id: next_id,
                }) => {
                    let clean_id = next_id.trim().to_string();
                    let id_changed = clean_id != client_id;
                    enabled = next_en;
                    client_id = clean_id;

                    if !enabled || client_id.is_empty() || id_changed {
                        disconnect(&mut client);
                    }
                    if !enabled {
                        set_status("Off");
                    } else if client_id.is_empty() {
                        set_status("Add Discord App ID");
                    } else if let Some((ref t, ref a, ref al, ref src, dur, pos, playing)) =
                        last_track
                    {
                        push_presence(
                            &mut client,
                            &client_id,
                            &mut art_cache,
                            t,
                            a,
                            al,
                            src,
                            dur,
                            pos,
                            playing,
                        );
                    } else {
                        set_status("Ready");
                    }
                }
                Ok(DiscordRpcCmd::TrackUpdate {
                    title,
                    artist,
                    album,
                    source,
                    duration_ms,
                    position_ms,
                    is_playing,
                }) => {
                    last_track = Some((
                        title.clone(),
                        artist.clone(),
                        album.clone(),
                        source.clone(),
                        duration_ms,
                        position_ms,
                        is_playing,
                    ));
                    if !enabled {
                        set_status("Off");
                        continue;
                    }
                    if client_id.is_empty() {
                        set_status("Add Discord App ID");
                        continue;
                    }
                    push_presence(
                        &mut client,
                        &client_id,
                        &mut art_cache,
                        &title,
                        &artist,
                        &album,
                        &source,
                        duration_ms,
                        position_ms,
                        is_playing,
                    );
                }
                Ok(DiscordRpcCmd::Clear) => {
                    last_track = None;
                    if let Some(ref mut c) = client {
                        let _ = c.clear_activity();
                    }
                    if enabled && !client_id.is_empty() {
                        set_status("Idle");
                    }
                }
                Err(std_mpsc::RecvTimeoutError::Timeout) => {
                    // Retry connecting if Discord was opened after Solenne
                    if enabled && !client_id.is_empty() && client.is_none() {
                        if let Some((ref t, ref a, ref al, ref src, dur, pos, playing)) = last_track
                        {
                            if playing {
                                push_presence(
                                    &mut client,
                                    &client_id,
                                    &mut art_cache,
                                    t,
                                    a,
                                    al,
                                    src,
                                    dur,
                                    pos,
                                    playing,
                                );
                            }
                        }
                    }
                }
                Err(std_mpsc::RecvTimeoutError::Disconnected) => {
                    disconnect(&mut client);
                    break;
                }
            }
        }
    });

    tx
}
