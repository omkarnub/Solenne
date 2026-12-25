#![cfg_attr(windows, windows_subsystem = "windows")]
use std::collections::HashMap;
use std::env;
use std::fs::{self, OpenOptions};
use std::io::{ErrorKind, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::path::{Component, Path, PathBuf};
use std::process::Command;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::Arc;
use std::thread;
use std::time::{Duration, Instant};

const MAX_CONCURRENT_CONNS: usize = 16;
const MAX_HDR_BYTES: usize = 32 * 1024;
const MAX_FONT_UPLOAD_BYTES: usize = 20 * 1024 * 1024;
const MIN_FONT_BYTES: usize = 128;
const MAX_FONT_BYTES: usize = 15 * 1024 * 1024;
const MAX_FONT_FILES: usize = 64;
const MAX_FONT_DIR_BYTES: u64 = 100 * 1024 * 1024;
const MAX_FONT_FILENAME_LEN: usize = 100;
const MAX_JSON_DEPTH: usize = 32;
const DEFAULT_BRIDGE_PORT: u16 = 9444;
const HEADER_TIMEOUT: Duration = Duration::from_secs(15);
const BODY_TIMEOUT: Duration = Duration::from_secs(30);
const WRITE_TIMEOUT: Duration = Duration::from_secs(10);

struct ServerConfig {
    root: PathBuf,
    fonts_dir: PathBuf,
    port: u16,
    fs_token: String,
    bridge_token: String,
    bridge_port: u16,
    boot_nonces: Arc<std::sync::Mutex<HashMap<String, Instant>>>,
    font_write_lock: std::sync::Mutex<()>,
    upload_conns: Arc<AtomicUsize>,
}

const MAX_CONCURRENT_FONT_UPLOADS: usize = 2;
const MAX_ACTIVE_BOOT_NONCES: usize = 16;
const BOOT_NONCE_TTL: Duration = Duration::from_secs(30);

fn mint_boot_nonce(nonces: &std::sync::Mutex<HashMap<String, Instant>>) -> Option<String> {
    let mut raw = [0u8; 16];
    fill_csprng(&mut raw).ok()?;
    let nonce = hex_encode(&raw);
    let now = Instant::now();
    let mut map = nonces.lock().ok()?;
    map.retain(|_, exp| *exp > now);
    while map.len() >= MAX_ACTIVE_BOOT_NONCES {
        let oldest = map
            .iter()
            .min_by_key(|(_, exp)| **exp)
            .map(|(k, _)| k.clone());
        if let Some(k) = oldest {
            map.remove(&k);
        } else {
            break;
        }
    }
    map.insert(nonce.clone(), now + BOOT_NONCE_TTL);
    Some(nonce)
}

fn consume_boot_nonce(
    nonces: &std::sync::Mutex<HashMap<String, Instant>>,
    nonce: &str,
) -> bool {
    if nonce.len() != 32 || !nonce.bytes().all(|b| b.is_ascii_hexdigit()) {
        return false;
    }
    let now = Instant::now();
    let Ok(mut map) = nonces.lock() else {
        return false;
    };
    map.retain(|_, exp| *exp > now);
    matches!(map.remove(nonce), Some(exp) if exp > now)
}

fn extract_query_param<'a>(raw_target: &'a str, key: &str) -> Option<&'a str> {
    let query = raw_target.split_once('?')?.1;
    for pair in query.split('&') {
        if let Some((k, v)) = pair.split_once('=') {
            if k == key {
                return Some(v);
            }
        }
    }
    None
}

struct ConnGuard(Arc<AtomicUsize>);

impl Drop for ConnGuard {
    fn drop(&mut self) {
        self.0.fetch_sub(1, Ordering::AcqRel);
    }
}

fn try_acquire_conn(counter: &Arc<AtomicUsize>, max: usize) -> Option<ConnGuard> {
    counter
        .try_update(Ordering::AcqRel, Ordering::Acquire, |cur| {
            if cur < max {
                Some(cur + 1)
            } else {
                None
            }
        })
        .ok()
        .map(|_| ConnGuard(Arc::clone(counter)))
}

fn assets_root() -> PathBuf {
    if let Ok(exe) = env::current_exe() {
        if let Some(dir) = exe.parent() {
            let bundled = dir.join("assets");
            if bundled.is_dir() {
                return bundled;
            }
            // Fallback when running from target/release/
            if let Some(p1) = dir.parent().and_then(|d| d.parent()) {
                let repo_assets = p1.join("assets");
                if repo_assets.is_dir() {
                    return repo_assets;
                }
            }
        }
    }
    PathBuf::from("assets")
}

fn resolve_custom_fonts_dir() -> Option<PathBuf> {
    let base = env::var_os("APPDATA")
        .filter(|v| !v.is_empty())
        .map(PathBuf::from)?;
    Some(base.join("Solenne").join("custom_fonts"))
}

fn hex_encode(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(HEX[(b >> 4) as usize] as char);
        out.push(HEX[(b & 0x0f) as usize] as char);
    }
    out
}

#[cfg(target_os = "windows")]
fn fill_csprng(buf: &mut [u8]) -> Result<(), String> {
    #[link(name = "bcrypt")]
    extern "system" {
        fn BCryptGenRandom(
            h_algorithm: *mut std::ffi::c_void,
            pb_buffer: *mut u8,
            cb_buffer: u32,
            dw_flags: u32,
        ) -> i32;
    }
    const BCRYPT_USE_SYSTEM_PREFERRED_RNG: u32 = 0x0000_0002;
    let len = u32::try_from(buf.len()).map_err(|_| "rng buffer too large".to_string())?;
    let status = unsafe {
        BCryptGenRandom(
            std::ptr::null_mut(),
            buf.as_mut_ptr(),
            len,
            BCRYPT_USE_SYSTEM_PREFERRED_RNG,
        )
    };
    if status == 0 {
        Ok(())
    } else {
        Err(format!("BCryptGenRandom failed with NTSTATUS 0x{status:08x}"))
    }
}

#[cfg(not(target_os = "windows"))]
fn fill_csprng(buf: &mut [u8]) -> Result<(), String> {
    let mut f = fs::File::open("/dev/urandom").map_err(|e| format!("open /dev/urandom: {e}"))?;
    f.read_exact(buf)
        .map_err(|e| format!("read /dev/urandom: {e}"))
}

fn generate_session_token() -> Result<String, String> {
    let mut raw = [0u8; 32];
    fill_csprng(&mut raw)?;
    Ok(hex_encode(&raw))
}

fn constant_time_eq(a: &str, b: &str) -> bool {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    let mut diff: usize = ab.len() ^ bb.len();
    let max_len = ab.len().max(bb.len());
    for i in 0..max_len {
        let x = ab.get(i).copied().unwrap_or(0);
        let y = bb.get(i).copied().unwrap_or(0);
        diff |= (x ^ y) as usize;
    }
    !ab.is_empty() && diff == 0
}

fn is_valid_hex_token(s: &str) -> bool {
    !s.is_empty() && s.len() <= 256 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

fn parse_bridge_port(raw: Option<String>) -> u16 {
    raw.and_then(|s| {
        let t = s.trim();
        if t.is_empty() || t.starts_with('0') || !t.bytes().all(|b| b.is_ascii_digit()) {
            return None;
        }
        t.parse::<u16>().ok().filter(|&p| p > 0)
    })
    .unwrap_or(DEFAULT_BRIDGE_PORT)
}

fn content_type(path: &Path) -> &'static str {
    let Some(ext) = path.extension().and_then(|e| e.to_str()) else {
        return "application/octet-stream";
    };
    if ext.eq_ignore_ascii_case("html") || ext.eq_ignore_ascii_case("htm") {
        "text/html; charset=utf-8"
    } else if ext.eq_ignore_ascii_case("css") {
        "text/css; charset=utf-8"
    } else if ext.eq_ignore_ascii_case("js") || ext.eq_ignore_ascii_case("mjs") {
        "application/javascript; charset=utf-8"
    } else if ext.eq_ignore_ascii_case("json") {
        "application/json; charset=utf-8"
    } else if ext.eq_ignore_ascii_case("svg") {
        "image/svg+xml"
    } else if ext.eq_ignore_ascii_case("png") {
        "image/png"
    } else if ext.eq_ignore_ascii_case("jpg") || ext.eq_ignore_ascii_case("jpeg") {
        "image/jpeg"
    } else if ext.eq_ignore_ascii_case("webp") {
        "image/webp"
    } else if ext.eq_ignore_ascii_case("gif") {
        "image/gif"
    } else if ext.eq_ignore_ascii_case("ttf") {
        "font/ttf"
    } else if ext.eq_ignore_ascii_case("otf") {
        "font/otf"
    } else if ext.eq_ignore_ascii_case("woff2") {
        "font/woff2"
    } else if ext.eq_ignore_ascii_case("woff") {
        "font/woff"
    } else if ext.eq_ignore_ascii_case("mp4") {
        "video/mp4"
    } else if ext.eq_ignore_ascii_case("webm") {
        "video/webm"
    } else {
        "application/octet-stream"
    }
}

fn is_allowed_font_ext(path: &Path) -> bool {
    path.extension()
        .and_then(|e| e.to_str())
        .is_some_and(|e| e.eq_ignore_ascii_case("ttf") || e.eq_ignore_ascii_case("otf"))
}

fn is_windows_reserved_stem(stem: &str) -> bool {
    let s = stem.trim_end_matches(['.', ' ']).to_ascii_lowercase();
    matches!(
        s.as_str(),
        "con"
            | "prn"
            | "aux"
            | "nul"
            | "com1"
            | "com2"
            | "com3"
            | "com4"
            | "com5"
            | "com6"
            | "com7"
            | "com8"
            | "com9"
            | "lpt1"
            | "lpt2"
            | "lpt3"
            | "lpt4"
            | "lpt5"
            | "lpt6"
            | "lpt7"
            | "lpt8"
            | "lpt9"
    )
}

fn sanitize_font_filename(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.len() > MAX_FONT_FILENAME_LEN
        || trimmed.starts_with('.')
        || trimmed.ends_with('.')
        || trimmed.contains("..")
        || trimmed.contains(['/', '\\', ':', '\0'])
        || trimmed.chars().any(|c| c.is_control())
    {
        return None;
    }
    if !trimmed
        .chars()
        .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_' | ' '))
    {
        return None;
    }
    let lower = trimmed.to_ascii_lowercase();
    if !(lower.ends_with(".ttf") || lower.ends_with(".otf")) || trimmed.len() < 5 {
        return None;
    }
    let first_stem = lower.split('.').next().unwrap_or("");
    let full_stem = &lower[..lower.len() - 4];
    if first_stem.is_empty()
        || full_stem.trim().is_empty()
        || is_windows_reserved_stem(first_stem)
        || is_windows_reserved_stem(full_stem)
    {
        return None;
    }
    Some(trimmed.to_string())
}

fn is_valid_font_magic(bytes: &[u8]) -> bool {
    if bytes.len() < 4 {
        return false;
    }
    matches!(&bytes[..4], [0, 1, 0, 0] | b"OTTO" | b"true" | b"typ1")
}

fn percent_decode(input: &str) -> Option<String> {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' {
            if i + 2 >= bytes.len() {
                return None;
            }
            let hi = (bytes[i + 1] as char).to_digit(16)?;
            let lo = (bytes[i + 2] as char).to_digit(16)?;
            let b = (hi * 16 + lo) as u8;
            if b == 0 {
                return None;
            }
            out.push(b);
            i += 3;
        } else {
            if bytes[i] == 0 {
                return None;
            }
            out.push(bytes[i]);
            i += 1;
        }
    }
    String::from_utf8(out).ok()
}

enum SafeJoinError {
    BadRequest,
    NotFound,
}

fn safe_join(root: &Path, raw_path: &str) -> Result<PathBuf, SafeJoinError> {
    let path_only = raw_path.split('?').next().unwrap_or("/");
    let decoded = percent_decode(path_only).ok_or(SafeJoinError::BadRequest)?;
    if decoded.contains('\0') || decoded.contains('\\') {
        return Err(SafeJoinError::BadRequest);
    }
    let trimmed = decoded.trim_start_matches('/');
    let rel = if trimmed.is_empty() {
        "index.html"
    } else {
        trimmed
    };
    let mut full = root.to_path_buf();
    for comp in Path::new(rel).components() {
        match comp {
            Component::Normal(p) => full.push(p),
            Component::CurDir => {}
            _ => return Err(SafeJoinError::BadRequest),
        }
    }
    let canon_root = root.canonicalize().map_err(|_| SafeJoinError::NotFound)?;
    let canon_full = full.canonicalize().map_err(|_| SafeJoinError::NotFound)?;
    if !canon_full.starts_with(&canon_root) {
        return Err(SafeJoinError::BadRequest);
    }
    if !canon_full.is_file() {
        return Err(SafeJoinError::NotFound);
    }
    Ok(canon_full)
}

fn is_valid_host_header(host: &str, port: u16) -> bool {
    let trimmed = host.trim();
    if trimmed.is_empty() || trimmed.chars().any(|c| c.is_control() || c.is_whitespace()) {
        return false;
    }
    let lo = trimmed.to_ascii_lowercase();
    lo == format!("127.0.0.1:{port}") || lo == format!("localhost:{port}")
}

fn is_valid_origin_header(origin: &str, port: u16) -> bool {
    let trimmed = origin.trim();
    if trimmed.is_empty() || trimmed.chars().any(|c| c.is_control() || c.is_whitespace()) {
        return false;
    }
    let lo = trimmed.to_ascii_lowercase();
    lo == format!("http://127.0.0.1:{port}") || lo == format!("http://localhost:{port}")
}

fn is_valid_referer_header(referer: &str, port: u16) -> bool {
    let trimmed = referer.trim();
    if trimmed.is_empty() || trimmed.chars().any(|c| c.is_control() || c.is_whitespace()) {
        return false;
    }
    let lo = trimmed.to_ascii_lowercase();
    for origin in [
        format!("http://127.0.0.1:{port}"),
        format!("http://localhost:{port}"),
    ] {
        if lo == origin || lo.starts_with(&format!("{origin}/")) {
            return true;
        }
    }
    false
}

fn is_http_token_name(name: &str) -> bool {
    !name.is_empty()
        && name.bytes().all(|b| {
            b.is_ascii_alphanumeric()
                || matches!(
                    b,
                    b'!' | b'#'
                        | b'$'
                        | b'%'
                        | b'&'
                        | b'\''
                        | b'*'
                        | b'+'
                        | b'-'
                        | b'.'
                        | b'^'
                        | b'_'
                        | b'`'
                        | b'|'
                        | b'~'
                )
        })
}

fn is_json_content_type(ct: &str) -> bool {
    let media = ct.split(';').next().unwrap_or("").trim();
    media.eq_ignore_ascii_case("application/json")
}

fn decode_base64(input: &str) -> Option<Vec<u8>> {
    let clean: Vec<u8> = input
        .bytes()
        .filter(|b| !matches!(b, b' ' | b'\t' | b'\r' | b'\n'))
        .collect();
    if clean.is_empty() || !clean.len().is_multiple_of(4) {
        return None;
    }
    let val = |b: u8| -> Option<u8> {
        match b {
            b'A'..=b'Z' => Some(b - b'A'),
            b'a'..=b'z' => Some(b - b'a' + 26),
            b'0'..=b'9' => Some(b - b'0' + 52),
            b'+' => Some(62),
            b'/' => Some(63),
            _ => None,
        }
    };
    let chunks = clean.as_chunks::<4>().0;
    let last_idx = chunks.len() - 1;
    let mut out = Vec::with_capacity(chunks.len() * 3);
    for (i, chunk) in chunks.iter().enumerate() {
        let a = val(chunk[0])?;
        let b = val(chunk[1])?;
        if i < last_idx {
            let c = val(chunk[2])?;
            let d = val(chunk[3])?;
            out.push((a << 2) | (b >> 4));
            out.push((b << 4) | (c >> 2));
            out.push((c << 6) | d);
        } else if chunk[2] == b'=' {
            if chunk[3] != b'=' || (b & 0x0f) != 0 {
                return None;
            }
            out.push((a << 2) | (b >> 4));
        } else if chunk[3] == b'=' {
            let c = val(chunk[2])?;
            if (c & 0x03) != 0 {
                return None;
            }
            out.push((a << 2) | (b >> 4));
            out.push((b << 4) | (c >> 2));
        } else {
            let c = val(chunk[2])?;
            let d = val(chunk[3])?;
            out.push((a << 2) | (b >> 4));
            out.push((b << 4) | (c >> 2));
            out.push((c << 6) | d);
        }
    }
    Some(out)
}

enum JsonValue {
    String(String),
    Other,
}

struct JsonParser<'a> {
    bytes: &'a [u8],
    pos: usize,
}

impl<'a> JsonParser<'a> {
    fn new(input: &'a str) -> Self {
        Self {
            bytes: input.as_bytes(),
            pos: 0,
        }
    }

    fn peek(&self) -> Option<u8> {
        self.bytes.get(self.pos).copied()
    }

    fn skip_ws(&mut self) {
        while let Some(b) = self.peek() {
            if matches!(b, b' ' | b'\t' | b'\r' | b'\n') {
                self.pos += 1;
            } else {
                break;
            }
        }
    }

    fn expect_byte(&mut self, expected: u8) -> Result<(), ()> {
        if self.peek() == Some(expected) {
            self.pos += 1;
            Ok(())
        } else {
            Err(())
        }
    }

    fn parse_hex4(&mut self) -> Result<u16, ()> {
        if self.pos + 4 > self.bytes.len() {
            return Err(());
        }
        let mut val: u16 = 0;
        for _ in 0..4 {
            let b = self.bytes[self.pos];
            self.pos += 1;
            let d = match b {
                b'0'..=b'9' => (b - b'0') as u16,
                b'a'..=b'f' => (b - b'a' + 10) as u16,
                b'A'..=b'F' => (b - b'A' + 10) as u16,
                _ => return Err(()),
            };
            val = (val << 4) | d;
        }
        Ok(val)
    }

    fn parse_string(&mut self) -> Result<String, ()> {
        self.expect_byte(b'"')?;
        let mut out = String::new();
        while let Some(b) = self.peek() {
            if b == b'"' {
                self.pos += 1;
                return Ok(out);
            }
            if b < 0x20 {
                return Err(());
            }
            if b == b'\\' {
                self.pos += 1;
                let esc = self.peek().ok_or(())?;
                self.pos += 1;
                match esc {
                    b'"' => out.push('"'),
                    b'\\' => out.push('\\'),
                    b'/' => out.push('/'),
                    b'b' => out.push('\u{0008}'),
                    b'f' => out.push('\u{000c}'),
                    b'n' => out.push('\n'),
                    b'r' => out.push('\r'),
                    b't' => out.push('\t'),
                    b'u' => {
                        let code = self.parse_hex4()?;
                        if (0xD800..=0xDBFF).contains(&code) {
                            if self.pos + 2 > self.bytes.len()
                                || self.bytes[self.pos] != b'\\'
                                || self.bytes[self.pos + 1] != b'u'
                            {
                                return Err(());
                            }
                            self.pos += 2;
                            let low = self.parse_hex4()?;
                            if !(0xDC00..=0xDFFF).contains(&low) {
                                return Err(());
                            }
                            let scalar = 0x10000
                                + (((code - 0xD800) as u32) << 10)
                                + ((low - 0xDC00) as u32);
                            out.push(char::from_u32(scalar).ok_or(())?);
                        } else if (0xDC00..=0xDFFF).contains(&code) {
                            return Err(());
                        } else {
                            out.push(char::from_u32(code as u32).ok_or(())?);
                        }
                    }
                    _ => return Err(()),
                }
            } else if b < 0x80 {
                self.pos += 1;
                out.push(b as char);
            } else {
                let tail = std::str::from_utf8(&self.bytes[self.pos..]).map_err(|_| ())?;
                let ch = tail.chars().next().ok_or(())?;
                out.push(ch);
                self.pos += ch.len_utf8();
            }
        }
        Err(())
    }

    fn skip_number(&mut self) -> Result<(), ()> {
        if self.peek() == Some(b'-') {
            self.pos += 1;
        }
        match self.peek() {
            Some(b'0') => self.pos += 1,
            Some(b'1'..=b'9') => {
                self.pos += 1;
                while matches!(self.peek(), Some(b'0'..=b'9')) {
                    self.pos += 1;
                }
            }
            _ => return Err(()),
        }
        if self.peek() == Some(b'.') {
            self.pos += 1;
            if !matches!(self.peek(), Some(b'0'..=b'9')) {
                return Err(());
            }
            while matches!(self.peek(), Some(b'0'..=b'9')) {
                self.pos += 1;
            }
        }
        if matches!(self.peek(), Some(b'e' | b'E')) {
            self.pos += 1;
            if matches!(self.peek(), Some(b'+' | b'-')) {
                self.pos += 1;
            }
            if !matches!(self.peek(), Some(b'0'..=b'9')) {
                return Err(());
            }
            while matches!(self.peek(), Some(b'0'..=b'9')) {
                self.pos += 1;
            }
        }
        Ok(())
    }

    fn skip_literal(&mut self, lit: &[u8]) -> Result<(), ()> {
        if self.bytes.get(self.pos..self.pos + lit.len()) == Some(lit) {
            self.pos += lit.len();
            Ok(())
        } else {
            Err(())
        }
    }

    fn skip_value(&mut self, depth: usize) -> Result<(), ()> {
        if depth > MAX_JSON_DEPTH {
            return Err(());
        }
        self.skip_ws();
        match self.peek().ok_or(())? {
            b'"' => {
                let _ = self.parse_string()?;
                Ok(())
            }
            b'{' => {
                let _ = self.parse_object_inner(depth + 1, false)?;
                Ok(())
            }
            b'[' => {
                self.pos += 1;
                self.skip_ws();
                if self.peek() == Some(b']') {
                    self.pos += 1;
                    return Ok(());
                }
                loop {
                    self.skip_value(depth + 1)?;
                    self.skip_ws();
                    match self.peek().ok_or(())? {
                        b',' => self.pos += 1,
                        b']' => {
                            self.pos += 1;
                            return Ok(());
                        }
                        _ => return Err(()),
                    }
                }
            }
            b't' => self.skip_literal(b"true"),
            b'f' => self.skip_literal(b"false"),
            b'n' => self.skip_literal(b"null"),
            b'-' | b'0'..=b'9' => self.skip_number(),
            _ => Err(()),
        }
    }

    fn parse_object_inner(
        &mut self,
        depth: usize,
        capture_top: bool,
    ) -> Result<HashMap<String, JsonValue>, ()> {
        if depth > MAX_JSON_DEPTH {
            return Err(());
        }
        self.expect_byte(b'{')?;
        self.skip_ws();
        let mut map = HashMap::new();
        if self.peek() == Some(b'}') {
            self.pos += 1;
            return Ok(map);
        }
        let mut seen_nested = std::collections::HashSet::new();
        loop {
            self.skip_ws();
            let key = self.parse_string()?;
            if capture_top {
                if map.contains_key(&key) {
                    return Err(());
                }
            } else if !seen_nested.insert(key.clone()) {
                return Err(());
            }
            self.skip_ws();
            self.expect_byte(b':')?;
            self.skip_ws();
            if capture_top && self.peek() == Some(b'"') {
                let s = self.parse_string()?;
                map.insert(key, JsonValue::String(s));
            } else {
                self.skip_value(depth + 1)?;
                if capture_top {
                    map.insert(key, JsonValue::Other);
                }
            }
            self.skip_ws();
            match self.peek().ok_or(())? {
                b',' => self.pos += 1,
                b'}' => {
                    self.pos += 1;
                    return Ok(map);
                }
                _ => return Err(()),
            }
        }
    }
}

fn parse_json_object(input: &str) -> Result<HashMap<String, JsonValue>, ()> {
    let mut parser = JsonParser::new(input);
    parser.skip_ws();
    let map = parser.parse_object_inner(0, true)?;
    parser.skip_ws();
    if parser.pos != parser.bytes.len() {
        return Err(());
    }
    Ok(map)
}

fn get_json_string<'a>(obj: &'a HashMap<String, JsonValue>, key: &str) -> Option<&'a str> {
    match obj.get(key) {
        Some(JsonValue::String(s)) => Some(s.as_str()),
        _ => None,
    }
}

fn json_escape(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for c in s.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\u{0008}' => out.push_str("\\b"),
            '\u{000c}' => out.push_str("\\f"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => {
                out.push_str(&format!("\\u{:04x}", c as u32));
            }
            c => out.push(c),
        }
    }
    out
}

fn list_custom_fonts_json_in_dir(dir: &Path) -> String {
    let Ok(rd) = fs::read_dir(dir) else {
        return "[]".to_string();
    };
    let mut items = Vec::<(String, String)>::new();
    for entry in rd.flatten() {
        let p = entry.path();
        if !p.is_file() || !is_allowed_font_ext(&p) {
            continue;
        }
        let Some(file_name) = p.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        let stem = p
            .file_stem()
            .and_then(|s| s.to_str())
            .unwrap_or(file_name)
            .to_string();
        items.push((stem, file_name.to_string()));
    }
    items.sort_by_key(|a| a.0.to_lowercase());
    let mut out = String::from("[");
    for (i, (stem, file_name)) in items.iter().enumerate() {
        if i > 0 {
            out.push(',');
        }
        let id = format!("user_{}", stem.to_lowercase().replace(' ', "_"));
        let url_name = file_name.replace(' ', "%20");
        out.push_str(&format!(
            "{{\"id\":\"{}\",\"name\":\"{}\",\"fileName\":\"{}\",\"url\":\"/custom-fonts/{}\"}}",
            json_escape(&id),
            json_escape(stem),
            json_escape(file_name),
            json_escape(&url_name)
        ));
    }
    out.push(']');
    out
}

fn check_font_dir_quota(dir: &Path, incoming_len: usize) -> Result<(), &'static str> {
    let rd = match fs::read_dir(dir) {
        Ok(r) => r,
        Err(e) if e.kind() == ErrorKind::NotFound => return Ok(()),
        Err(_) => return Err("mkdir failed"),
    };
    let mut count: usize = 0;
    let mut total_bytes: u64 = 0;
    for entry in rd.flatten() {
        if let Ok(meta) = entry.metadata() {
            if meta.is_file() {
                count = count.saturating_add(1);
                total_bytes = total_bytes.saturating_add(meta.len());
            }
        }
    }
    if count >= MAX_FONT_FILES || total_bytes.saturating_add(incoming_len as u64) > MAX_FONT_DIR_BYTES
    {
        return Err("font quota exceeded");
    }
    Ok(())
}

enum SaveFontError {
    BadRequest(&'static str),
    Conflict(&'static str),
    Quota(&'static str),
    Internal(&'static str),
}

fn save_custom_font_in_dir_locked(
    dir: &Path,
    body_str: &str,
    lock: &std::sync::Mutex<()>,
) -> Result<String, SaveFontError> {
    let _guard = lock
        .lock()
        .map_err(|_| SaveFontError::Internal("font write lock poisoned"))?;
    save_custom_font_in_dir(dir, body_str)
}

fn save_custom_font_in_dir(dir: &Path, body_str: &str) -> Result<String, SaveFontError> {
    let obj = parse_json_object(body_str)
        .map_err(|_| SaveFontError::BadRequest("invalid json"))?;
    let raw_name = get_json_string(&obj, "fileName")
        .ok_or(SaveFontError::BadRequest("missing fileName"))?;
    let file_name = sanitize_font_filename(raw_name)
        .ok_or(SaveFontError::BadRequest("invalid font fileName"))?;
    let b64 = get_json_string(&obj, "base64")
        .ok_or(SaveFontError::BadRequest("missing base64"))?;
    let bytes = decode_base64(b64)
        .ok_or(SaveFontError::BadRequest("invalid base64"))?;
    if bytes.len() < MIN_FONT_BYTES || bytes.len() > MAX_FONT_BYTES {
        return Err(SaveFontError::BadRequest("invalid font size"));
    }
    if !is_valid_font_magic(&bytes) {
        return Err(SaveFontError::BadRequest("invalid font magic bytes"));
    }

    fs::create_dir_all(dir).map_err(|_| SaveFontError::Internal("mkdir failed"))?;
    let dst = dir.join(&file_name);
    if dst.exists() {
        return Err(SaveFontError::Conflict("font already exists"));
    }
    check_font_dir_quota(dir, bytes.len()).map_err(|msg| {
        if msg == "font quota exceeded" {
            SaveFontError::Quota(msg)
        } else {
            SaveFontError::Internal(msg)
        }
    })?;

    let mut tmp_dst = None;
    let mut tmp_file = None;
    for _ in 0..8 {
        let mut nonce = [0u8; 16];
        fill_csprng(&mut nonce).map_err(|_| SaveFontError::Internal("rng failed"))?;
        let candidate = dir.join(format!(".upload-{}.tmp", hex_encode(&nonce)));
        match OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&candidate)
        {
            Ok(f) => {
                tmp_dst = Some(candidate);
                tmp_file = Some(f);
                break;
            }
            Err(e) if e.kind() == ErrorKind::AlreadyExists => continue,
            Err(_) => return Err(SaveFontError::Internal("save failed")),
        }
    }
    let (Some(tmp_path), Some(mut f)) = (tmp_dst, tmp_file) else {
        return Err(SaveFontError::Internal("save failed"));
    };

    if f.write_all(&bytes).and_then(|_| f.sync_all()).is_err() {
        drop(f);
        let _ = fs::remove_file(&tmp_path);
        return Err(SaveFontError::Internal("save failed"));
    }
    drop(f);

    let mut link_err = None;
    for attempt in 0..3 {
        match fs::hard_link(&tmp_path, &dst) {
            Ok(()) => {
                link_err = None;
                break;
            }
            Err(e) if e.kind() == ErrorKind::AlreadyExists => {
                let _ = fs::remove_file(&tmp_path);
                return Err(SaveFontError::Conflict("font already exists"));
            }
            Err(e) if e.kind() == ErrorKind::PermissionDenied && attempt < 2 => {
                link_err = Some(e);
                thread::sleep(Duration::from_millis(20));
            }
            Err(e) => {
                link_err = Some(e);
                break;
            }
        }
    }
    let _ = fs::remove_file(&tmp_path);
    if link_err.is_some() {
        return Err(SaveFontError::Internal("save failed"));
    }

    let stem = Path::new(&file_name)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or(&file_name);
    let url_name = file_name.replace(' ', "%20");
    Ok(format!(
        "{{\"ok\":true,\"name\":\"{}\",\"fileName\":\"{}\",\"url\":\"/custom-fonts/{}\"}}",
        json_escape(stem),
        json_escape(&file_name),
        json_escape(&url_name)
    ))
}

fn is_localhost_http_url(url: &str) -> bool {
    if url.is_empty() || url.chars().any(|c| c.is_control() || c.is_whitespace()) {
        return false;
    }
    if url.contains(['@', '?', '#', '\\']) {
        return false;
    }
    let lo = url.to_ascii_lowercase();
    let Some(rest) = lo.strip_prefix("http://127.0.0.1:") else {
        return false;
    };
    let (port_str, tail) = match rest.split_once('/') {
        Some((p, t)) => (p, Some(t)),
        None => (rest, None),
    };
    if port_str.is_empty()
        || port_str.len() > 5
        || port_str.starts_with('0')
        || !port_str.bytes().all(|b| b.is_ascii_digit())
        || port_str.parse::<u16>().ok().is_none_or(|p| p == 0)
    {
        return false;
    }
    match tail {
        None | Some("") | Some("index.html") => true,
        Some(t) => {
            !t.contains("//")
                && t.split('/').all(|seg| {
                    !seg.is_empty()
                        && seg != "."
                        && seg != ".."
                        && seg
                            .bytes()
                            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'-' | b'_'))
                })
        }
    }
}

#[cfg(target_os = "windows")]
fn shell_open_localhost(url: &str) {
    if !is_localhost_http_url(url) {
        return;
    }
    #[link(name = "shell32")]
    extern "system" {
        fn ShellExecuteW(
            hwnd: isize,
            lp_operation: *const u16,
            lp_file: *const u16,
            lp_parameters: *const u16,
            lp_directory: *const u16,
            n_show_cmd: i32,
        ) -> isize;
    }
    let op: Vec<u16> = "open".encode_utf16().chain(std::iter::once(0)).collect();
    let target: Vec<u16> = url.encode_utf16().chain(std::iter::once(0)).collect();
    let rc = unsafe {
        ShellExecuteW(
            0,
            op.as_ptr(),
            target.as_ptr(),
            std::ptr::null(),
            std::ptr::null(),
            1,
        )
    };
    if rc <= 32 {
        eprintln!("[solenne-face-studio] ShellExecuteW failed (code {rc})");
    }
}

fn build_csp(bridge_port: u16) -> String {
    format!(
        "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self' http://127.0.0.1:{bridge_port}; frame-src 'self' blob: data:; object-src 'none'; base-uri 'none'; frame-ancestors 'none'"
    )
}

fn write_http_response(
    stream: &mut TcpStream,
    status: &str,
    ctype: &str,
    csp: &str,
    body: &[u8],
    send_body: bool,
) {
    let hdr = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {ctype}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\nCross-Origin-Resource-Policy: same-origin\r\nContent-Security-Policy: {csp}\r\nConnection: close\r\n\r\n",
        body.len()
    );
    let _ = stream.write_all(hdr.as_bytes());
    if send_body {
        let _ = stream.write_all(body);
    }
}

fn write_busy_response(mut stream: TcpStream) {
    let _ = stream.set_write_timeout(Some(Duration::from_secs(2)));
    let body = br#"{"error":"too many connections"}"#;
    let hdr = format!(
        "HTTP/1.1 503 Service Unavailable\r\nContent-Type: application/json\r\nContent-Length: {}\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\nCross-Origin-Resource-Policy: same-origin\r\nConnection: close\r\n\r\n",
        body.len()
    );
    let _ = stream.write_all(hdr.as_bytes());
    let _ = stream.write_all(body);
}

fn remaining_timeout(deadline: Instant) -> Option<Duration> {
    deadline
        .checked_duration_since(Instant::now())
        .filter(|d| !d.is_zero())
}

fn build_boot_script(fs_token: &str, bridge_port: u16, bridge_token: &str) -> String {
    let mut js = String::new();
    if is_valid_hex_token(fs_token) {
        js.push_str(&format!("window.__SOLENNE_FS_TOKEN__=\"{fs_token}\";\n"));
    }
    js.push_str(&format!("window.__SOLENNE_BRIDGE_PORT__={bridge_port};\n"));
    if is_valid_hex_token(bridge_token) {
        js.push_str(&format!(
            "window.__SOLENNE_BRIDGE_TOKEN__=\"{bridge_token}\";\n"
        ));
    }
    js
}

fn handle_client(mut stream: TcpStream, cfg: &ServerConfig) {
    let csp = build_csp(cfg.bridge_port);
    let _ = stream.set_write_timeout(Some(WRITE_TIMEOUT));

    let hdr_deadline = Instant::now() + HEADER_TIMEOUT;
    let mut hdr_buf = Vec::<u8>::with_capacity(4096);
    let mut tmp = [0u8; 4096];
    let he = loop {
        let Some(rem) = remaining_timeout(hdr_deadline) else {
            write_http_response(&mut stream, "408 Request Timeout", "text/plain", &csp, b"", false);
            return;
        };
        let _ = stream.set_read_timeout(Some(rem));
        let n = match stream.read(&mut tmp) {
            Ok(n) if n > 0 => n,
            Err(e) if e.kind() == ErrorKind::Interrupted => continue,
            Err(e) if matches!(e.kind(), ErrorKind::TimedOut | ErrorKind::WouldBlock) => {
                write_http_response(
                    &mut stream,
                    "408 Request Timeout",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            _ => return,
        };
        if hdr_buf.len() + n > MAX_HDR_BYTES {
            write_http_response(
                &mut stream,
                "431 Request Header Fields Too Large",
                "text/plain",
                &csp,
                b"",
                false,
            );
            return;
        }
        hdr_buf.extend_from_slice(&tmp[..n]);
        if let Some(pos) = hdr_buf.windows(4).position(|w| w == *b"\r\n\r\n") {
            break pos + 4;
        }
    };

    let Ok(req) = std::str::from_utf8(&hdr_buf[..he - 4]) else {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
        return;
    };
    let mut lines = req.split("\r\n");
    let Some(req_line) = lines.next() else {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
        return;
    };
    if req_line.chars().any(|c| c.is_control()) {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
        return;
    }
    let req_parts: Vec<&str> = req_line.split(' ').collect();
    if req_parts.len() != 3 {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
        return;
    }
    let method = req_parts[0];
    let raw_target = req_parts[1];
    let version = req_parts[2];
    if method.is_empty()
        || !is_http_token_name(method)
        || raw_target.is_empty()
        || !raw_target.starts_with('/')
        || raw_target.chars().any(|c| c.is_control() || c.is_whitespace())
        || !matches!(version, "HTTP/1.1" | "HTTP/1.0")
    {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
        return;
    }
    let path = raw_target.split('?').next().unwrap_or("/");

    let mut host_hdr: Option<&str> = None;
    let mut origin_hdr: Option<&str> = None;
    let mut token_hdr: Option<&str> = None;
    let mut content_type_hdr: Option<&str> = None;
    let mut content_len: Option<usize> = None;
    let mut sec_fetch_site: Option<&str> = None;
    let mut referer_hdr: Option<&str> = None;

    for line in lines {
        if line.is_empty() || line.chars().any(|c| c.is_control()) {
            write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
            return;
        }
        let Some((key, val)) = line.split_once(':') else {
            write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
            return;
        };
        if !is_http_token_name(key) {
            write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
            return;
        }
        let val_trimmed = val.trim();
        if key.eq_ignore_ascii_case("transfer-encoding") {
            write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
            return;
        } else if key.eq_ignore_ascii_case("host") {
            if host_hdr.is_some() {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            host_hdr = Some(val_trimmed);
        } else if key.eq_ignore_ascii_case("origin") {
            if origin_hdr.is_some() {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            origin_hdr = Some(val_trimmed);
        } else if key.eq_ignore_ascii_case("x-solenne-token") {
            if token_hdr.is_some() {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            token_hdr = Some(val_trimmed);
        } else if key.eq_ignore_ascii_case("content-type") {
            if content_type_hdr.is_some() {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            content_type_hdr = Some(val_trimmed);
        } else if key.eq_ignore_ascii_case("content-length") {
            if content_len.is_some() {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            if val_trimmed.is_empty() || !val_trimmed.bytes().all(|b| b.is_ascii_digit()) {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            let Ok(parsed) = val_trimmed.parse::<u128>() else {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            };
            if parsed > MAX_FONT_UPLOAD_BYTES as u128 {
                write_http_response(
                    &mut stream,
                    "413 Payload Too Large",
                    "application/json",
                    &csp,
                    br#"{"error":"too large"}"#,
                    true,
                );
                return;
            }
            content_len = Some(parsed as usize);
        } else if key.eq_ignore_ascii_case("sec-fetch-site") {
            if sec_fetch_site.is_some() {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            sec_fetch_site = Some(val_trimmed);
        } else if key.eq_ignore_ascii_case("referer") {
            if referer_hdr.is_some() {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "text/plain",
                    &csp,
                    b"",
                    false,
                );
                return;
            }
            referer_hdr = Some(val_trimmed);
        }
    }

    if !host_hdr.is_some_and(|h| is_valid_host_header(h, cfg.port)) {
        write_http_response(
            &mut stream,
            "421 Misdirected Request",
            "text/plain",
            &csp,
            b"",
            false,
        );
        return;
    }

    if let Some(origin) = origin_hdr {
        if !is_valid_origin_header(origin, cfg.port) {
            write_http_response(&mut stream, "403 Forbidden", "text/plain", &csp, b"", false);
            return;
        }
    }

    if path == "/solenne-boot.js" {
        if method != "GET" && method != "HEAD" {
            write_http_response(
                &mut stream,
                "405 Method Not Allowed",
                "text/plain",
                &csp,
                b"",
                false,
            );
            return;
        }
        let sfs_ok = sec_fetch_site.is_some_and(|s| s.eq_ignore_ascii_case("same-origin"));
        let ref_ok = referer_hdr.is_none_or(|r| is_valid_referer_header(r, cfg.port));
        if !sfs_ok || !ref_ok {
            write_http_response(&mut stream, "403 Forbidden", "text/plain", &csp, b"", false);
            return;
        }
        // Per-page-load single-use nonce delivery: allows F5 reload / reopening the tab
        // while blocking replay and direct unprompted requests.
        if method == "GET" {
            let Some(nonce) = extract_query_param(raw_target, "n") else {
                write_http_response(&mut stream, "403 Forbidden", "text/plain", &csp, b"", false);
                return;
            };
            if !consume_boot_nonce(&cfg.boot_nonces, nonce) {
                write_http_response(&mut stream, "403 Forbidden", "text/plain", &csp, b"", false);
                return;
            }
        }
        let js = build_boot_script(&cfg.fs_token, cfg.bridge_port, &cfg.bridge_token);
        write_http_response(
            &mut stream,
            "200 OK",
            "application/javascript; charset=utf-8",
            &csp,
            js.as_bytes(),
            method == "GET",
        );
        return;
    }

    if path == "/api/custom-fonts" {
        if !token_hdr.is_some_and(|tok| constant_time_eq(tok, &cfg.fs_token)) {
            write_http_response(
                &mut stream,
                "401 Unauthorized",
                "application/json",
                &csp,
                br#"{"error":"unauthorized"}"#,
                true,
            );
            return;
        }

        if method == "GET" {
            let json = list_custom_fonts_json_in_dir(&cfg.fonts_dir);
            write_http_response(
                &mut stream,
                "200 OK",
                "application/json; charset=utf-8",
                &csp,
                json.as_bytes(),
                true,
            );
            return;
        }

        if method == "POST" {
            if !content_type_hdr.is_some_and(is_json_content_type) {
                write_http_response(
                    &mut stream,
                    "415 Unsupported Media Type",
                    "application/json",
                    &csp,
                    br#"{"error":"expected application/json"}"#,
                    true,
                );
                return;
            }
            let Some(clen) = content_len.filter(|&n| n > 0) else {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "application/json",
                    &csp,
                    br#"{"error":"invalid content-length"}"#,
                    true,
                );
                return;
            };
            let Some(_upload_guard) =
                try_acquire_conn(&cfg.upload_conns, MAX_CONCURRENT_FONT_UPLOADS)
            else {
                write_http_response(
                    &mut stream,
                    "503 Service Unavailable",
                    "application/json",
                    &csp,
                    br#"{"error":"upload busy"}"#,
                    true,
                );
                return;
            };
            let body_deadline = Instant::now() + BODY_TIMEOUT;
            let mut body = Vec::with_capacity(clen.min(64 * 1024));
            let initial = &hdr_buf[he..];
            let copy_n = initial.len().min(clen);
            body.extend_from_slice(&initial[..copy_n]);
            while body.len() < clen {
                let Some(rem) = remaining_timeout(body_deadline) else {
                    write_http_response(
                        &mut stream,
                        "408 Request Timeout",
                        "application/json",
                        &csp,
                        br#"{"error":"body timeout"}"#,
                        true,
                    );
                    return;
                };
                let _ = stream.set_read_timeout(Some(rem));
                let need = (clen - body.len()).min(tmp.len());
                match stream.read(&mut tmp[..need]) {
                    Ok(n) if n > 0 => body.extend_from_slice(&tmp[..n]),
                    Err(e) if e.kind() == ErrorKind::Interrupted => continue,
                    Err(e) if matches!(e.kind(), ErrorKind::TimedOut | ErrorKind::WouldBlock) => {
                        write_http_response(
                            &mut stream,
                            "408 Request Timeout",
                            "application/json",
                            &csp,
                            br#"{"error":"body timeout"}"#,
                            true,
                        );
                        return;
                    }
                    _ => {
                        write_http_response(
                            &mut stream,
                            "400 Bad Request",
                            "application/json",
                            &csp,
                            br#"{"error":"incomplete body"}"#,
                            true,
                        );
                        return;
                    }
                }
            }
            let Ok(body_str) = std::str::from_utf8(&body) else {
                write_http_response(
                    &mut stream,
                    "400 Bad Request",
                    "application/json",
                    &csp,
                    br#"{"error":"invalid utf-8"}"#,
                    true,
                );
                return;
            };
            match save_custom_font_in_dir_locked(&cfg.fonts_dir, body_str, &cfg.font_write_lock) {
                Ok(resp) => {
                    write_http_response(
                        &mut stream,
                        "200 OK",
                        "application/json; charset=utf-8",
                        &csp,
                        resp.as_bytes(),
                        true,
                    );
                }
                Err(SaveFontError::BadRequest(msg)) => {
                    let resp = format!("{{\"error\":\"{}\"}}", json_escape(msg));
                    write_http_response(
                        &mut stream,
                        "400 Bad Request",
                        "application/json",
                        &csp,
                        resp.as_bytes(),
                        true,
                    );
                }
                Err(SaveFontError::Conflict(msg)) => {
                    let resp = format!("{{\"error\":\"{}\"}}", json_escape(msg));
                    write_http_response(
                        &mut stream,
                        "409 Conflict",
                        "application/json",
                        &csp,
                        resp.as_bytes(),
                        true,
                    );
                }
                Err(SaveFontError::Quota(msg)) => {
                    let resp = format!("{{\"error\":\"{}\"}}", json_escape(msg));
                    write_http_response(
                        &mut stream,
                        "507 Insufficient Storage",
                        "application/json",
                        &csp,
                        resp.as_bytes(),
                        true,
                    );
                }
                Err(SaveFontError::Internal(msg)) => {
                    let resp = format!("{{\"error\":\"{}\"}}", json_escape(msg));
                    write_http_response(
                        &mut stream,
                        "500 Internal Server Error",
                        "application/json",
                        &csp,
                        resp.as_bytes(),
                        true,
                    );
                }
            }
            return;
        }

        write_http_response(
            &mut stream,
            "405 Method Not Allowed",
            "text/plain",
            &csp,
            b"",
            false,
        );
        return;
    }

    if path.starts_with("/api/") {
        write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false);
        return;
    }

    if method != "GET" && method != "HEAD" {
        write_http_response(
            &mut stream,
            "405 Method Not Allowed",
            "text/plain",
            &csp,
            b"",
            false,
        );
        return;
    }

    if content_len.is_some_and(|n| n > 0) {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
        return;
    }

    if let Some(rel_font) = path.strip_prefix("/custom-fonts/") {
        let Some(decoded_name) = percent_decode(rel_font) else {
            write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false);
            return;
        };
        let Some(clean_name) = sanitize_font_filename(&decoded_name) else {
            write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false);
            return;
        };
        let font_path = match safe_join(&cfg.fonts_dir, &clean_name) {
            Ok(p) if is_allowed_font_ext(&p) => p,
            _ => {
                write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false);
                return;
            }
        };
        let font_file = match fs::File::open(&font_path) {
            Ok(f) => f,
            Err(_) => {
                write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false);
                return;
            }
        };
        let meta_len = font_file.metadata().map(|m| m.len()).unwrap_or(u64::MAX);
        if meta_len > MAX_FONT_BYTES as u64 {
            write_http_response(&mut stream, "413 Payload Too Large", "text/plain", &csp, b"", false);
            return;
        }
        let mut body = Vec::with_capacity(meta_len as usize);
        match font_file.take((MAX_FONT_BYTES as u64) + 1).read_to_end(&mut body) {
            Ok(_) if body.len() <= MAX_FONT_BYTES => write_http_response(
                &mut stream,
                "200 OK",
                content_type(&font_path),
                &csp,
                &body,
                method == "GET",
            ),
            Ok(_) => write_http_response(&mut stream, "413 Payload Too Large", "text/plain", &csp, b"", false),
            Err(_) => write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false),
        }
        return;
    }

    let file_path = match safe_join(&cfg.root, path) {
        Ok(p) => p,
        Err(SafeJoinError::BadRequest) => {
            write_http_response(&mut stream, "400 Bad Request", "text/plain", &csp, b"", false);
            return;
        }
        Err(SafeJoinError::NotFound) => {
            write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false);
            return;
        }
    };
    match fs::read(&file_path) {
        Ok(mut body) => {
            if method == "GET" && (path == "/" || path == "/index.html") {
                if let (Ok(html), Some(nonce)) = (
                    String::from_utf8(body.clone()),
                    mint_boot_nonce(&cfg.boot_nonces),
                ) {
                    let rewritten = html.replace(
                        r#"<script src="/solenne-boot.js">"#,
                        &format!(r#"<script src="/solenne-boot.js?n={nonce}">"#),
                    );
                    body = rewritten.into_bytes();
                }
            }
            write_http_response(
                &mut stream,
                "200 OK",
                content_type(&file_path),
                &csp,
                &body,
                method == "GET",
            );
        }
        Err(_) => {
            write_http_response(&mut stream, "404 Not Found", "text/plain", &csp, b"", false);
        }
    }
}

fn open_app_window(url: &str) {
    if !is_localhost_http_url(url) {
        return;
    }
    #[cfg(target_os = "windows")]
    {
        let candidates = [
            r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
            r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
            r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        ];
        for bin in candidates {
            if Path::new(bin).is_file() {
                let _ = Command::new(bin)
                    .env_remove("SOLENNE_BRIDGE_TOKEN")
                    .arg(format!("--app={url}"))
                    .arg("--window-size=1366,820")
                    .spawn();
                return;
            }
        }
        shell_open_localhost(url);
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = Command::new("xdg-open")
            .env_remove("SOLENNE_BRIDGE_TOKEN")
            .arg(url)
            .spawn();
    }
}

fn main() {
    // Read bridge token from inherited stdin pipe first (avoids env var exposure),
    // falling back to SOLENNE_BRIDGE_TOKEN for standalone manual launches.
    let stdin_token = {
        use std::io::{self, IsTerminal};
        if !io::stdin().is_terminal() {
            let mut line = String::new();
            let _ = io::stdin().take(256).read_to_string(&mut line);
            let t = line.lines().next().unwrap_or("").trim().to_string();
            if is_valid_hex_token(&t) {
                Some(t)
            } else {
                None
            }
        } else {
            None
        }
    };
    let bridge_token = stdin_token
        .or_else(|| {
            env::var("SOLENNE_BRIDGE_TOKEN")
                .ok()
                .map(|t| t.trim().to_string())
                .filter(|t| is_valid_hex_token(t))
        })
        .unwrap_or_default();
    env::remove_var("SOLENNE_BRIDGE_TOKEN");

    let bridge_port = parse_bridge_port(env::var("SOLENNE_BRIDGE_PORT").ok());

    let fs_token = match generate_session_token() {
        Ok(t) => t,
        Err(e) => {
            eprintln!("[solenne-face-studio] Failed to generate session token: {e}");
            std::process::exit(1);
        }
    };

    let Some(fonts_dir) = resolve_custom_fonts_dir() else {
        eprintln!("[solenne-face-studio] APPDATA is unset; refusing to fall back to cwd");
        std::process::exit(1);
    };

    let root = assets_root();
    if !root.join("index.html").is_file() {
        eprintln!(
            "[solenne-face-studio] Missing assets/index.html in {}",
            root.display()
        );
        std::process::exit(1);
    }

    let listener = match TcpListener::bind("127.0.0.1:0") {
        Ok(l) => l,
        Err(e) => {
            eprintln!("[solenne-face-studio] Failed to bind localhost: {e}");
            std::process::exit(1);
        }
    };
    let port = match listener.local_addr() {
        Ok(addr) => addr.port(),
        Err(e) => {
            eprintln!("[solenne-face-studio] Failed to read local address: {e}");
            std::process::exit(1);
        }
    };

    let cfg = Arc::new(ServerConfig {
        root,
        fonts_dir,
        port,
        fs_token,
        bridge_token,
        bridge_port,
        boot_nonces: Arc::new(std::sync::Mutex::new(HashMap::new())),
        font_write_lock: std::sync::Mutex::new(()),
        upload_conns: Arc::new(AtomicUsize::new(0)),
    });
    let active_conns = Arc::new(AtomicUsize::new(0));

    let url = format!("http://127.0.0.1:{port}/index.html");
    println!(
        "[solenne-face-studio] Serving {} on {url}",
        cfg.root.display()
    );
    open_app_window(&url);

    for stream in listener.incoming().flatten() {
        let Some(guard) = try_acquire_conn(&active_conns, MAX_CONCURRENT_CONNS) else {
            write_busy_response(stream);
            continue;
        };
        let cfg_clone = Arc::clone(&cfg);
        thread::spawn(move || {
            let _guard = guard;
            handle_client(stream, &cfg_clone);
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn make_temp_dir(label: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let dir = env::temp_dir().join(format!(
            "solenne_fs_test_{label}_{}_{nanos}",
            std::process::id()
        ));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    fn base64_encode(input: &[u8]) -> String {
        const TBL: &[u8; 64] =
            b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        let mut out = String::new();
        for chunk in input.chunks(3) {
            let b0 = chunk[0];
            let b1 = if chunk.len() > 1 { chunk[1] } else { 0 };
            let b2 = if chunk.len() > 2 { chunk[2] } else { 0 };
            out.push(TBL[(b0 >> 2) as usize] as char);
            out.push(TBL[(((b0 & 0x03) << 4) | (b1 >> 4)) as usize] as char);
            if chunk.len() > 1 {
                out.push(TBL[(((b1 & 0x0f) << 2) | (b2 >> 6)) as usize] as char);
            } else {
                out.push('=');
            }
            if chunk.len() > 2 {
                out.push(TBL[(b2 & 0x3f) as usize] as char);
            } else {
                out.push('=');
            }
        }
        out
    }

    fn send_raw(cfg: Arc<ServerConfig>, raw: &[u8]) -> String {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let mut cfg_val = ServerConfig {
            root: cfg.root.clone(),
            fonts_dir: cfg.fonts_dir.clone(),
            port,
            fs_token: cfg.fs_token.clone(),
            bridge_token: cfg.bridge_token.clone(),
            bridge_port: cfg.bridge_port,
            boot_nonces: Arc::clone(&cfg.boot_nonces),
            font_write_lock: std::sync::Mutex::new(()),
            upload_conns: Arc::new(AtomicUsize::new(0)),
        };
        if cfg_val.port == 0 {
            cfg_val.port = port;
        }
        let srv_cfg = Arc::new(cfg_val);
        let t = thread::spawn(move || {
            let (stream, _) = listener.accept().unwrap();
            handle_client(stream, &srv_cfg);
        });
        let mut client = TcpStream::connect(("127.0.0.1", port)).unwrap();
        let payload = String::from_utf8_lossy(raw).replace("__PORT__", &port.to_string());
        client.write_all(payload.as_bytes()).unwrap();
        let mut resp = Vec::new();
        client.read_to_end(&mut resp).unwrap();
        t.join().unwrap();
        String::from_utf8_lossy(&resp).into_owned()
    }

    fn test_cfg(root: PathBuf, fonts_dir: PathBuf) -> Arc<ServerConfig> {
        Arc::new(ServerConfig {
            root,
            fonts_dir,
            port: 0,
            fs_token: "a".repeat(64),
            bridge_token: "b".repeat(64),
            bridge_port: 9555,
            boot_nonces: Arc::new(std::sync::Mutex::new(HashMap::new())),
            font_write_lock: std::sync::Mutex::new(()),
            upload_conns: Arc::new(AtomicUsize::new(0)),
        })
    }

    #[test]
    fn host_and_origin_validation() {
        assert!(is_valid_host_header("127.0.0.1:8080", 8080));
        assert!(is_valid_host_header("LOCALHOST:8080", 8080));
        assert!(!is_valid_host_header("127.0.0.1:9999", 8080));
        assert!(!is_valid_host_header("127.0.0.1", 8080));
        assert!(!is_valid_host_header("evil.com", 8080));

        assert!(is_valid_origin_header("http://127.0.0.1:8080", 8080));
        assert!(is_valid_origin_header("http://LOCALHOST:8080", 8080));
        assert!(!is_valid_origin_header("http://127.0.0.1:9999", 8080));
        assert!(!is_valid_origin_header("http://localhost:8081", 8080));
        assert!(!is_valid_origin_header("null", 8080));
        assert!(!is_valid_origin_header("tauri://localhost", 8080));
        assert!(!is_valid_origin_header("http://127.0.0.1:8080/", 8080));
    }

    #[test]
    fn reserved_dos_and_bad_font_filenames() {
        for bad in [
            "CON.ttf",
            "con.otf",
            "PRN.ttf",
            "AUX.TTF",
            "NUL.otf",
            "COM1.ttf",
            "com9.otf",
            "LPT1.ttf",
            "lpt9.TTF",
            "CON.extra.ttf",
            ".hidden.ttf",
            "../evil.ttf",
            "sub/evil.ttf",
            "sub\\evil.ttf",
            "bad.html",
            "a.tt",
            "bad<name>.ttf",
            &format!("{}.ttf", "a".repeat(97)),
        ] {
            assert!(sanitize_font_filename(bad).is_none(), "should reject {bad}");
        }
        assert_eq!(
            sanitize_font_filename("My Font-1_v2.ttf").as_deref(),
            Some("My Font-1_v2.ttf")
        );
        assert_eq!(
            sanitize_font_filename("Clean.OTF").as_deref(),
            Some("Clean.OTF")
        );
    }

    #[test]
    fn json_parser_nested_collision_and_unicode() {
        let nested = r#"{"outer":{"fileName":"evil.ttf"},"fileName":"good\u0020\uD83D\uDE00.ttf","base64":"AAAA"}"#;
        let obj = parse_json_object(nested).unwrap();
        assert_eq!(get_json_string(&obj, "fileName"), Some("good 😀.ttf"));
        assert_eq!(get_json_string(&obj, "base64"), Some("AAAA"));

        // Duplicate top-level key rejected
        assert!(parse_json_object(r#"{"a":"1","a":"2"}"#).is_err());
        // Trailing junk rejected
        assert!(parse_json_object(r#"{"a":"1"} trailing"#).is_err());
        // Lone surrogate rejected
        assert!(parse_json_object(r#"{"a":"\uD800"}"#).is_err());
        // Unescaped control char rejected
        assert!(parse_json_object("{\"a\":\"\x01\"}").is_err());
        // Invalid number rejected
        assert!(parse_json_object(r#"{"n":01}"#).is_err());
    }

    #[test]
    fn json_escape_control_chars() {
        let escaped = json_escape("a\"\n\r\t\x00\x08\x0c\x1f\\");
        assert_eq!(escaped, r#"a\"\n\r\t\u0000\b\f\u001f\\"#);
    }

    #[test]
    fn strict_base64_validation() {
        assert_eq!(decode_base64("Zg==").as_deref(), Some(b"f".as_slice()));
        assert_eq!(decode_base64("Zm8=").as_deref(), Some(b"fo".as_slice()));
        assert_eq!(decode_base64("Zm9v").as_deref(), Some(b"foo".as_slice()));
        // Padding in non-final chunk
        assert!(decode_base64("Zg==Zg==").is_none());
        // Single '=' at pos 2 without pos 3 '='
        assert!(decode_base64("Zg=A").is_none());
        // Non-zero unused trailing padding bits: 'h' (33 = 0b100001) has low 4 bits != 0
        assert!(decode_base64("Zh==").is_none());
        // 'p' (41 = 0b101001) has low 2 bits != 0
        assert!(decode_base64("Zm9=").is_none());
        // Wrong length
        assert!(decode_base64("abc").is_none());
    }

    #[test]
    fn localhost_url_validation() {
        assert!(is_localhost_http_url("http://127.0.0.1:8080/index.html"));
        assert!(is_localhost_http_url("http://127.0.0.1:1/"));
        assert!(!is_localhost_http_url("http://127.0.0.1:0/index.html"));
        assert!(!is_localhost_http_url("http://127.0.0.1:8080/index.html\0"));
        assert!(!is_localhost_http_url("http://127.0.0.1:8080/index.html "));
        assert!(!is_localhost_http_url("http://127.0.0.1:8080@evil.com/index.html"));
        assert!(!is_localhost_http_url("http://127.0.0.1:8080/../index.html"));
        assert!(!is_localhost_http_url("https://127.0.0.1:8080/index.html"));
        assert!(!is_localhost_http_url("http://localhost:8080/index.html"));
    }

    #[test]
    fn http_rejects_bad_host_origin_te_and_unauth_api() {
        let root = make_temp_dir("http_root");
        let fonts = make_temp_dir("http_fonts");
        fs::write(root.join("index.html"), b"<html><head></head></html>").unwrap();
        let cfg = test_cfg(root.clone(), fonts.clone());

        let r_no_host = send_raw(Arc::clone(&cfg), b"GET /index.html HTTP/1.1\r\n\r\n");
        assert!(r_no_host.starts_with("HTTP/1.1 421"), "got: {r_no_host}");

        let r_bad_host = send_raw(
            Arc::clone(&cfg),
            b"GET /index.html HTTP/1.1\r\nHost: evil.example:1234\r\n\r\n",
        );
        assert!(r_bad_host.starts_with("HTTP/1.1 421"), "got: {r_bad_host}");

        let r_bad_origin = send_raw(
            Arc::clone(&cfg),
            b"GET /index.html HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nOrigin: http://127.0.0.1:9999\r\n\r\n",
        );
        assert!(r_bad_origin.starts_with("HTTP/1.1 403"), "got: {r_bad_origin}");

        let r_te = send_raw(
            Arc::clone(&cfg),
            b"POST /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nTransfer-Encoding: chunked\r\n\r\n",
        );
        assert!(r_te.starts_with("HTTP/1.1 400"), "got: {r_te}");

        let r_dup_cl = send_raw(
            Arc::clone(&cfg),
            b"POST /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nContent-Length: 5\r\nContent-Length: 6\r\n\r\n",
        );
        assert!(r_dup_cl.starts_with("HTTP/1.1 400"), "got: {r_dup_cl}");

        let r_unauth = send_raw(
            Arc::clone(&cfg),
            b"GET /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\n\r\n",
        );
        assert!(r_unauth.starts_with("HTTP/1.1 401"), "got: {r_unauth}");

        let r_wrong_tok = send_raw(
            Arc::clone(&cfg),
            b"GET /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nX-Solenne-Token: wrong\r\n\r\n",
        );
        assert!(r_wrong_tok.starts_with("HTTP/1.1 401"), "got: {r_wrong_tok}");

        let _ = fs::remove_dir_all(&root);
        let _ = fs::remove_dir_all(&fonts);
    }

    #[test]
    fn http_font_upload_magic_conflict_and_serving() {
        let root = make_temp_dir("font_root");
        let fonts = make_temp_dir("font_fonts");
        fs::write(root.join("index.html"), b"<html><head></head></html>").unwrap();
        fs::write(fonts.join("evil.html"), b"<script>alert(1)</script>").unwrap();
        let cfg = test_cfg(root.clone(), fonts.clone());
        let tok = &cfg.fs_token;

        // /custom-fonts/evil.html must 404
        let r_evil = send_raw(
            Arc::clone(&cfg),
            b"GET /custom-fonts/evil.html HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\n\r\n",
        );
        assert!(r_evil.starts_with("HTTP/1.1 404"), "got: {r_evil}");
        assert!(r_evil.contains("X-Content-Type-Options: nosniff"));

        // Wrong content-type -> 415
        let bad_ct_body = r#"{"fileName":"Good.ttf","base64":"AAAA"}"#;
        let r_ct = send_raw(
            Arc::clone(&cfg),
            format!(
                "POST /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nX-Solenne-Token: {tok}\r\nContent-Type: text/plain\r\nContent-Length: {}\r\n\r\n{bad_ct_body}",
                bad_ct_body.len()
            )
            .as_bytes(),
        );
        assert!(r_ct.starts_with("HTTP/1.1 415"), "got: {r_ct}");

        // Invalid magic bytes -> 400
        let bad_font = vec![0x41u8; 256];
        let bad_body = format!(
            "{{\"fileName\":\"Fake.ttf\",\"base64\":\"{}\"}}",
            base64_encode(&bad_font)
        );
        let r_magic = send_raw(
            Arc::clone(&cfg),
            format!(
                "POST /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nX-Solenne-Token: {tok}\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n{bad_body}",
                bad_body.len()
            )
            .as_bytes(),
        );
        assert!(r_magic.starts_with("HTTP/1.1 400"), "got: {r_magic}");
        assert!(r_magic.contains("magic bytes"), "got: {r_magic}");

        // Valid TTF upload -> 200
        let mut good_font = vec![0u8; 256];
        good_font[..4].copy_from_slice(&[0, 1, 0, 0]);
        let good_body = format!(
            "{{\"fileName\":\"Valid.ttf\",\"base64\":\"{}\"}}",
            base64_encode(&good_font)
        );
        let r_ok = send_raw(
            Arc::clone(&cfg),
            format!(
                "POST /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nX-Solenne-Token: {tok}\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: {}\r\n\r\n{good_body}",
                good_body.len()
            )
            .as_bytes(),
        );
        assert!(r_ok.starts_with("HTTP/1.1 200"), "got: {r_ok}");

        // Re-uploading same name -> 409 Conflict
        let r_dup = send_raw(
            Arc::clone(&cfg),
            format!(
                "POST /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nX-Solenne-Token: {tok}\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n{good_body}",
                good_body.len()
            )
            .as_bytes(),
        );
        assert!(r_dup.starts_with("HTTP/1.1 409"), "got: {r_dup}");

        // Serving valid font succeeds with nosniff
        let r_get = send_raw(
            Arc::clone(&cfg),
            b"GET /custom-fonts/Valid.ttf HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\n\r\n",
        );
        assert!(r_get.starts_with("HTTP/1.1 200"), "got: {r_get}");
        assert!(r_get.contains("Content-Type: font/ttf"));
        assert!(r_get.contains("X-Content-Type-Options: nosniff"));

        // Authenticated GET /api/custom-fonts lists Valid.ttf
        let r_list = send_raw(
            Arc::clone(&cfg),
            format!(
                "GET /api/custom-fonts HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nX-Solenne-Token: {tok}\r\n\r\n"
            )
            .as_bytes(),
        );
        assert!(r_list.starts_with("HTTP/1.1 200"), "got: {r_list}");
        assert!(r_list.contains("Valid.ttf"), "got: {r_list}");

        // /solenne-boot.js requires Sec-Fetch-Site: same-origin and a valid per-page-load nonce
        let r_boot_denied = send_raw(
            Arc::clone(&cfg),
            b"GET /solenne-boot.js HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nSec-Fetch-Site: cross-site\r\n\r\n",
        );
        assert!(r_boot_denied.starts_with("HTTP/1.1 403"), "got: {r_boot_denied}");

        let r_boot_no_nonce = send_raw(
            Arc::clone(&cfg),
            b"GET /solenne-boot.js HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nSec-Fetch-Site: same-origin\r\n\r\n",
        );
        assert!(r_boot_no_nonce.starts_with("HTTP/1.1 403"), "got: {r_boot_no_nonce}");

        // Prepare index.html with boot script tag and verify F5 reload mints fresh working nonces
        fs::write(
            root.join("index.html"),
            r#"<!doctype html><html><head><script src="/solenne-boot.js"></script></head><body></body></html>"#,
        )
        .unwrap();
        let extract_nonce = |html_resp: &str| -> String {
            let marker = "/solenne-boot.js?n=";
            let start = html_resp.find(marker).expect("missing nonce in index.html") + marker.len();
            html_resp[start..start + 32].to_string()
        };

        let r_index1 = send_raw(
            Arc::clone(&cfg),
            b"GET /index.html HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\n\r\n",
        );
        assert!(r_index1.starts_with("HTTP/1.1 200"), "got: {r_index1}");
        let n1 = extract_nonce(&r_index1);

        let r_boot_ok = send_raw(
            Arc::clone(&cfg),
            format!(
                "GET /solenne-boot.js?n={n1} HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nSec-Fetch-Site: same-origin\r\n\r\n"
            )
            .as_bytes(),
        );
        assert!(r_boot_ok.starts_with("HTTP/1.1 200"), "got: {r_boot_ok}");
        assert!(r_boot_ok.contains("__SOLENNE_FS_TOKEN__"));
        assert!(r_boot_ok.contains("__SOLENNE_BRIDGE_PORT__=9555"));
        assert!(r_boot_ok.contains("script-src 'self'"));
        assert!(r_boot_ok.contains("connect-src 'self' http://127.0.0.1:9555"));

        // Replaying the consumed nonce must fail with 403
        let r_boot_replay = send_raw(
            Arc::clone(&cfg),
            format!(
                "GET /solenne-boot.js?n={n1} HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nSec-Fetch-Site: same-origin\r\n\r\n"
            )
            .as_bytes(),
        );
        assert!(r_boot_replay.starts_with("HTTP/1.1 403"), "got: {r_boot_replay}");

        // Reloading / (F5) must mint a distinct fresh nonce that works once
        let r_index2 = send_raw(
            Arc::clone(&cfg),
            b"GET / HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\n\r\n",
        );
        assert!(r_index2.starts_with("HTTP/1.1 200"), "got: {r_index2}");
        let n2 = extract_nonce(&r_index2);
        assert_ne!(n1, n2);
        let r_boot_reload = send_raw(
            Arc::clone(&cfg),
            format!(
                "GET /solenne-boot.js?n={n2} HTTP/1.1\r\nHost: 127.0.0.1:__PORT__\r\nSec-Fetch-Site: same-origin\r\n\r\n"
            )
            .as_bytes(),
        );
        assert!(r_boot_reload.starts_with("HTTP/1.1 200"), "got: {r_boot_reload}");

        let _ = fs::remove_dir_all(&root);
        let _ = fs::remove_dir_all(&fonts);
    }

    #[test]
    fn conn_guard_caps_concurrency() {
        let counter = Arc::new(AtomicUsize::new(0));
        let mut guards = Vec::new();
        for _ in 0..MAX_CONCURRENT_CONNS {
            guards.push(try_acquire_conn(&counter, MAX_CONCURRENT_CONNS).unwrap());
        }
        assert!(try_acquire_conn(&counter, MAX_CONCURRENT_CONNS).is_none());
        drop(guards.pop());
        assert!(try_acquire_conn(&counter, MAX_CONCURRENT_CONNS).is_some());
    }
}
