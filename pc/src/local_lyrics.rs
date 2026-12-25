use lofty::file::TaggedFileExt;
use lofty::read_from_path;
use lofty::tag::{Accessor, ItemKey, ItemValue};
use std::fs;
use std::path::{Path, PathBuf};

const AUDIO_EXTS: &[&str] = &["mp3", "flac", "m4a", "mp4", "ogg", "opus", "wav", "aac", "aiff"];
const MAX_DEPTH: usize = 6;
const MAX_INDEXED_FILES: usize = 5000;
const MAX_LRC_BYTES: u64 = 2 * 1024 * 1024;
const FILE_ATTRIBUTE_REPARSE_POINT: u32 = 0x0400;

fn is_reparse_or_symlink(entry: &fs::DirEntry) -> bool {
    let Ok(ft) = entry.file_type() else {
        return true;
    };
    if ft.is_symlink() {
        return true;
    }
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::fs::MetadataExt;
        if let Ok(meta) = entry.metadata() {
            if (meta.file_attributes() & FILE_ATTRIBUTE_REPARSE_POINT) != 0 {
                return true;
            }
        }
    }
    false
}

#[derive(Debug, Clone)]
pub struct LocalLyricsResult {
    pub synced_lrc: Option<String>,
    pub plain: Option<String>,
    pub source: String,
}

#[derive(Debug, Clone)]
struct IndexedTrack {
    audio_path: Option<PathBuf>,
    lrc_path: Option<PathBuf>,
    norm_title: String,
    norm_artist: String,
    norm_stem: String,
}

#[derive(Debug, Default)]
pub struct LocalLyricsIndex {
    entries: Vec<IndexedTrack>,
}

impl LocalLyricsIndex {
    pub fn file_count(&self) -> usize {
        self.entries.len()
    }

    pub fn rebuild(&mut self, folders: &[String]) -> usize {
        self.entries.clear();
        for folder in folders {
            let trimmed = folder.trim();
            if trimmed.is_empty() {
                continue;
            }
            let root = PathBuf::from(trimmed);
            if root.is_dir() {
                self.walk_dir(&root, 0);
            }
        }
        self.entries.len()
    }

    fn walk_dir(&mut self, dir: &Path, depth: usize) {
        if depth > MAX_DEPTH || self.entries.len() >= MAX_INDEXED_FILES {
            return;
        }
        let Ok(read_dir) = fs::read_dir(dir) else {
            return;
        };
        for entry in read_dir.flatten() {
            if self.entries.len() >= MAX_INDEXED_FILES {
                break;
            }
            let path = entry.path();
            if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                if name.starts_with('.') {
                    continue;
                }
            }
            if is_reparse_or_symlink(&entry) {
                continue;
            }
            if path.is_dir() {
                self.walk_dir(&path, depth + 1);
                continue;
            }
            let ext = path
                .extension()
                .and_then(|e| e.to_str())
                .map(|e| e.to_ascii_lowercase())
                .unwrap_or_default();

            if AUDIO_EXTS.contains(&ext.as_str()) {
                let stem = path
                    .file_stem()
                    .and_then(|s| s.to_str())
                    .unwrap_or_default();
                let sidecar_lrc = path.with_extension("lrc");
                let lrc_path = match fs::symlink_metadata(&sidecar_lrc) {
                    Ok(meta) if meta.is_file() && !meta.file_type().is_symlink() => Some(sidecar_lrc),
                    _ => None,
                };

                let (mut title, mut artist) = read_basic_tags(&path);
                if title.is_empty() {
                    let (parsed_artist, parsed_title) = split_filename_stem(stem);
                    title = parsed_title;
                    if artist.is_empty() {
                        artist = parsed_artist;
                    }
                }

                let norm_stem = normalize(stem);
                self.entries.push(IndexedTrack {
                    audio_path: Some(path),
                    lrc_path,
                    norm_title: normalize(&title),
                    norm_artist: normalize(&artist),
                    norm_stem,
                });
            } else if ext == "lrc" {
                // Standalone .lrc without an adjacent audio file (still useful for offline matching)
                let stem = path
                    .file_stem()
                    .and_then(|s| s.to_str())
                    .unwrap_or_default();
                let has_sibling_audio = AUDIO_EXTS
                    .iter()
                    .any(|aext| path.with_extension(aext).is_file());
                if !has_sibling_audio {
                    let (parsed_artist, parsed_title) = split_filename_stem(stem);
                    let norm_stem = normalize(stem);
                    self.entries.push(IndexedTrack {
                        audio_path: None,
                        lrc_path: Some(path),
                        norm_title: normalize(&parsed_title),
                        norm_artist: normalize(&parsed_artist),
                        norm_stem,
                    });
                }
            }
        }
    }

    pub fn lookup(&self, title: &str, artist: &str) -> Option<LocalLyricsResult> {
        let q_title = normalize(title);
        if q_title.is_empty() {
            return None;
        }
        let q_artist = normalize(artist);

        let mut best_score = 0i32;
        let mut best_idx: Option<usize> = None;

        for (idx, entry) in self.entries.iter().enumerate() {
            let mut score = 0;

            if !entry.norm_title.is_empty() && entry.norm_title == q_title {
                score += 60;
            } else if !entry.norm_stem.is_empty() && entry.norm_stem == q_title {
                score += 48;
            } else if !entry.norm_title.is_empty()
                && (entry.norm_title.contains(&q_title) || q_title.contains(&entry.norm_title))
                && q_title.len() >= 4
            {
                score += 28;
            } else if !entry.norm_stem.is_empty()
                && entry.norm_stem.contains(&q_title)
                && q_title.len() >= 5
            {
                score += 22;
            } else {
                continue;
            }

            if !q_artist.is_empty() && !entry.norm_artist.is_empty() {
                if entry.norm_artist == q_artist {
                    score += 40;
                } else if entry.norm_artist.contains(&q_artist)
                    || q_artist.contains(&entry.norm_artist)
                {
                    score += 25;
                } else {
                    score -= 30;
                }
            }

            if score > best_score {
                best_score = score;
                best_idx = Some(idx);
            }
        }

        if best_score < 45 {
            return None;
        }

        let entry = &self.entries[best_idx?];

        // 1. Prefer sidecar/standalone .lrc if present (skip symlinks/reparse points and cap reads)
        if let Some(ref lrc) = entry.lrc_path {
            if let Ok(sym_meta) = fs::symlink_metadata(lrc) {
                if sym_meta.is_file() && !sym_meta.file_type().is_symlink() && sym_meta.len() <= MAX_LRC_BYTES {
                    if let Ok(file) = fs::File::open(lrc) {
                        use std::io::Read;
                        let mut buf = Vec::new();
                        if file.take(MAX_LRC_BYTES + 1).read_to_end(&mut buf).is_ok()
                            && (buf.len() as u64) <= MAX_LRC_BYTES
                        {
                            if let Ok(raw) = String::from_utf8(buf) {
                                if let Some(res) = classify_lyrics_text(&raw, "Local .lrc", "Local .lrc") {
                                    return Some(res);
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Fall back to embedded lyrics inside the audio file (ID3 USLT/SYLT, FLAC LYRICS, MP4 ©lyr)
        if let Some(ref audio) = entry.audio_path {
            if let Some(raw) = read_embedded_lyrics(audio) {
                if let Some(res) = classify_lyrics_text(&raw, "Embedded LRC", "Embedded Tag") {
                    return Some(res);
                }
            }
        }

        None
    }
}

fn read_basic_tags(path: &Path) -> (String, String) {
    let Ok(tagged) = read_from_path(path) else {
        return (String::new(), String::new());
    };
    let tag = tagged.primary_tag().or_else(|| tagged.first_tag());
    let Some(t) = tag else {
        return (String::new(), String::new());
    };
    let title = t.title().map(|s| s.to_string()).unwrap_or_default();
    let artist = t.artist().map(|s| s.to_string()).unwrap_or_default();
    (title, artist)
}

fn read_embedded_lyrics(path: &Path) -> Option<String> {
    let tagged = read_from_path(path).ok()?;

    // Check primary tag first, then remaining non-primary tags without double-scanning.
    let primary_type = tagged.primary_tag().map(|t| t.tag_type());
    let mut tags_to_check = Vec::new();
    if let Some(primary) = tagged.primary_tag() {
        tags_to_check.push(primary);
    }
    for t in tagged.tags() {
        if primary_type != Some(t.tag_type()) {
            tags_to_check.push(t);
        }
    }

    for tag in tags_to_check {
        if let Some(text) = tag.get_string(&ItemKey::Lyrics) {
            let trimmed = text.trim();
            if !trimmed.is_empty() {
                return Some(trimmed.to_string());
            }
        }
        // Fallback: check any custom/unknown tag key containing "LYRIC" (e.g. UNSYNCEDLYRICS, LYRICS)
        for item in tag.items() {
            let is_lyric_key = match item.key() {
                ItemKey::Lyrics => true,
                ItemKey::Unknown(k) => k.to_ascii_uppercase().contains("LYRIC"),
                _ => false,
            };
            if is_lyric_key {
                if let ItemValue::Text(ref s) = item.value() {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        return Some(trimmed.to_string());
                    }
                }
            }
        }
    }

    None
}

fn classify_lyrics_text(
    raw: &str,
    synced_source: &str,
    plain_source: &str,
) -> Option<LocalLyricsResult> {
    let cleaned = raw.trim_start_matches('\u{feff}').trim();
    if cleaned.is_empty() {
        return None;
    }
    if has_lrc_timestamps(cleaned) {
        Some(LocalLyricsResult {
            synced_lrc: Some(cleaned.to_string()),
            plain: None,
            source: synced_source.to_string(),
        })
    } else {
        Some(LocalLyricsResult {
            synced_lrc: None,
            plain: Some(cleaned.to_string()),
            source: plain_source.to_string(),
        })
    }
}

/// Detects standard `[mm:ss.xx]` or `[mm:ss]` LRC timestamps without external regex deps.
fn has_lrc_timestamps(text: &str) -> bool {
    let mut hits = 0usize;
    for line in text.lines() {
        let bytes = line.trim_start().as_bytes();
        if bytes.len() >= 7 && bytes[0] == b'[' {
            // Check [d:dd] or [dd:dd]
            let valid = (bytes[1].is_ascii_digit()
                && bytes[2].is_ascii_digit()
                && bytes[3] == b':'
                && bytes[4].is_ascii_digit()
                && bytes[5].is_ascii_digit())
                || (bytes[1].is_ascii_digit()
                    && bytes[2] == b':'
                    && bytes[3].is_ascii_digit()
                    && bytes[4].is_ascii_digit());
            if valid {
                hits += 1;
                if hits >= 2 {
                    return true;
                }
            }
        }
    }
    false
}

fn split_filename_stem(stem: &str) -> (String, String) {
    if let Some((left, right)) = stem.split_once(" - ") {
        return (left.trim().to_string(), right.trim().to_string());
    }
    (String::new(), stem.trim().to_string())
}

fn normalize(input: &str) -> String {
    // Strip trailing parentheticals like "(Official Video)", "[FLAC]"
    let mut base = input.to_string();
    for (open, close) in [('(', ')'), ('[', ']')] {
        while let Some(s) = base.find(open) {
            if let Some(e) = base[s..].find(close) {
                base.replace_range(s..=(s + e), " ");
            } else {
                break;
            }
        }
    }
    base.chars()
        .map(|c| {
            if c.is_alphanumeric() {
                c.to_lowercase().next().unwrap_or(c)
            } else {
                ' '
            }
        })
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}
