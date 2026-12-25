#![cfg_attr(windows, windows_subsystem = "windows")]
use std::env;
use std::fs;
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream};
use std::path::{Component, Path, PathBuf};
use std::process::Command;
use std::thread;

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
    } else {
        "application/octet-stream"
    }
}

fn percent_decode(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let (Some(h), Some(l)) = (
                (bytes[i + 1] as char).to_digit(16),
                (bytes[i + 2] as char).to_digit(16),
            ) {
                out.push((h * 16 + l) as u8);
                i += 3;
                continue;
            }
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

fn safe_join(root: &Path, raw_path: &str) -> Option<PathBuf> {
    let decoded = percent_decode(raw_path.split('?').next().unwrap_or("/"));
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
            _ => return None,
        }
    }
    let canon_root = root.canonicalize().ok()?;
    let canon_full = full.canonicalize().ok()?;
    if !canon_full.starts_with(&canon_root) || !canon_full.is_file() {
        return None;
    }
    Some(canon_full)
}

fn is_loopback_origin(origin: &str) -> bool {
    let lo = origin.trim().to_ascii_lowercase();
    if lo == "null" || lo.is_empty() {
        return false;
    }
    if lo == "tauri://localhost"
        || lo == "https://tauri.localhost"
        || lo == "http://tauri.localhost"
        || lo == "http://localhost"
        || lo == "http://127.0.0.1"
    {
        return true;
    }
    for prefix in ["http://localhost:", "http://127.0.0.1:"] {
        if let Some(port_str) = lo.strip_prefix(prefix) {
            return !port_str.is_empty()
                && port_str.len() <= 5
                && port_str.bytes().all(|b| b.is_ascii_digit())
                && port_str.parse::<u16>().is_ok_and(|p| p > 0);
        }
    }
    false
}

fn inject_bridge_token(body: &[u8], token: &str) -> Vec<u8> {
    if token.is_empty() || !token.bytes().all(|b| b.is_ascii_hexdigit()) {
        return body.to_vec();
    }
    let html = String::from_utf8_lossy(body);
    let snippet = format!("<script>window.__SOLENNE_BRIDGE_TOKEN__=\"{token}\";</script>");
    if let Some(idx) = html.to_ascii_lowercase().find("<head>") {
        let insert_at = idx + "<head>".len();
        let mut out = String::with_capacity(html.len() + snippet.len());
        out.push_str(&html[..insert_at]);
        out.push_str(&snippet);
        out.push_str(&html[insert_at..]);
        out.into_bytes()
    } else {
        let mut out = Vec::with_capacity(snippet.len() + body.len());
        out.extend_from_slice(snippet.as_bytes());
        out.extend_from_slice(body);
        out
    }
}

fn custom_fonts_dir() -> PathBuf {
    let base = env::var_os("APPDATA")
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from("."));
    base.join("Solenne").join("custom_fonts")
}

fn sanitize_font_filename(raw: &str) -> Option<String> {
    let base = raw.trim().rsplit(['/', '\\']).next().unwrap_or("");
    if base.is_empty() || base.contains("..") {
        return None;
    }
    let clean: String = base
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_' | ' '))
        .collect::<String>()
        .trim()
        .to_string();
    let lower = clean.to_ascii_lowercase();
    if !(lower.ends_with(".ttf") || lower.ends_with(".otf")) || clean.len() < 5 {
        return None;
    }
    Some(clean)
}

fn decode_base64(input: &str) -> Option<Vec<u8>> {
    let clean: Vec<u8> = input
        .bytes()
        .filter(|b| !b.is_ascii_whitespace())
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
    let mut out = Vec::with_capacity((clean.len() / 4) * 3);
    for chunk in clean.as_chunks::<4>().0 {
        let a = val(chunk[0])?;
        let b = val(chunk[1])?;
        out.push((a << 2) | (b >> 4));
        if chunk[2] != b'=' {
            let c = val(chunk[2])?;
            out.push((b << 4) | (c >> 2));
            if chunk[3] != b'=' {
                let d = val(chunk[3])?;
                out.push((c << 6) | d);
            }
        }
    }
    Some(out)
}

fn extract_json_string(body: &str, key: &str) -> Option<String> {
    let needle = format!("\"{key}\"");
    let idx = body.find(&needle)?;
    let rest = body[idx + needle.len()..].trim_start();
    let rest = rest.strip_prefix(':')?.trim_start();
    let rest = rest.strip_prefix('"')?;
    let mut out = String::new();
    let mut chars = rest.chars();
    while let Some(ch) = chars.next() {
        match ch {
            '"' => return Some(out),
            '\\' => match chars.next()? {
                '"' => out.push('"'),
                '\\' => out.push('\\'),
                '/' => out.push('/'),
                'n' => out.push('\n'),
                'r' => out.push('\r'),
                't' => out.push('\t'),
                other => out.push(other),
            },
            other => out.push(other),
        }
    }
    None
}

fn json_escape(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for c in s.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c => out.push(c),
        }
    }
    out
}

fn list_custom_fonts_json() -> String {
    let dir = custom_fonts_dir();
    let Ok(rd) = fs::read_dir(&dir) else {
        return "[]".to_string();
    };
    let mut items = Vec::<(String, String)>::new();
    for entry in rd.flatten() {
        let p = entry.path();
        if !p.is_file() {
            continue;
        }
        let Some(file_name) = p.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        let lower = file_name.to_ascii_lowercase();
        if !(lower.ends_with(".ttf") || lower.ends_with(".otf")) {
            continue;
        }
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

fn is_localhost_http_url(url: &str) -> bool {
    let lo = url.trim().to_ascii_lowercase();
    let Some(rest) = lo.strip_prefix("http://127.0.0.1:") else {
        return false;
    };
    let (port_str, tail) = rest.split_once('/').unwrap_or((rest, ""));
    let _ = tail;
    !port_str.is_empty()
        && port_str.len() <= 5
        && port_str.bytes().all(|b| b.is_ascii_digit())
        && port_str.parse::<u16>().is_ok_and(|p| p > 0)
        && !url.chars().any(|c| c.is_control() || c.is_whitespace())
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
    unsafe {
        let _ = ShellExecuteW(
            0,
            op.as_ptr(),
            target.as_ptr(),
            std::ptr::null(),
            std::ptr::null(),
            1,
        );
    }
}

fn write_http_response(stream: &mut TcpStream, status: &str, ctype: &str, body: &[u8], send_body: bool) {
    let hdr = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {ctype}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n",
        body.len()
    );
    let _ = stream.write_all(hdr.as_bytes());
    if send_body {
        let _ = stream.write_all(body);
    }
}

fn handle_client(mut stream: TcpStream, root: &Path, bridge_token: &str) {
    const MAX_HDR: usize = 32 * 1024;
    const MAX_FONT_UPLOAD_BYTES: usize = 20 * 1024 * 1024;
    let _ = stream.set_read_timeout(Some(std::time::Duration::from_secs(10)));
    let _ = stream.set_write_timeout(Some(std::time::Duration::from_secs(10)));

    let mut hdr_buf = Vec::<u8>::with_capacity(4096);
    let mut tmp = [0u8; 4096];
    let he = loop {
        let n = match stream.read(&mut tmp) {
            Ok(n) if n > 0 => n,
            _ => return,
        };
        if hdr_buf.len() + n > MAX_HDR {
            write_http_response(&mut stream, "431 Request Header Fields Too Large", "text/plain", b"", false);
            return;
        }
        hdr_buf.extend_from_slice(&tmp[..n]);
        if let Some(pos) = hdr_buf.windows(4).position(|w| w == *b"\r\n\r\n") {
            break pos + 4;
        }
    };
    let req = String::from_utf8_lossy(&hdr_buf[..he - 4]);
    let mut lines = req.lines();
    let mut parts = lines.next().unwrap_or("").split_whitespace();
    let method = parts.next().unwrap_or("");
    let raw_path = parts.next().unwrap_or("/");
    let path = raw_path.split('?').next().unwrap_or("/");

    let mut content_len: usize = 0;
    for line in lines {
        if line.is_empty() {
            break;
        }
        if let Some((k, v)) = line.split_once(':') {
            let key = k.trim();
            if key.eq_ignore_ascii_case("origin") && !is_loopback_origin(v) {
                write_http_response(&mut stream, "403 Forbidden", "text/plain", b"", false);
                return;
            }
            if key.eq_ignore_ascii_case("content-length") {
                let parsed = v.trim().parse::<u128>().unwrap_or(u128::MAX);
                if parsed > MAX_FONT_UPLOAD_BYTES as u128 {
                    write_http_response(&mut stream, "413 Payload Too Large", "application/json", br#"{"error":"too large"}"#, true);
                    return;
                }
                content_len = parsed as usize;
            }
        }
    }

    if path == "/api/custom-fonts" && method == "GET" {
        let json = list_custom_fonts_json();
        write_http_response(&mut stream, "200 OK", "application/json; charset=utf-8", json.as_bytes(), true);
        return;
    }

    if path == "/api/custom-fonts" && method == "POST" {
        let mut body = Vec::new();
        let initial = &hdr_buf[he..];
        let copy_n = initial.len().min(content_len);
        body.extend_from_slice(&initial[..copy_n]);
        while body.len() < content_len {
            let need = (content_len - body.len()).min(tmp.len());
            let Ok(n) = stream.read(&mut tmp[..need]) else {
                write_http_response(&mut stream, "400 Bad Request", "application/json", br#"{"error":"incomplete body"}"#, true);
                return;
            };
            if n == 0 {
                write_http_response(&mut stream, "400 Bad Request", "application/json", br#"{"error":"incomplete body"}"#, true);
                return;
            }
            body.extend_from_slice(&tmp[..n]);
        }
        let body_str = String::from_utf8_lossy(&body);
        let Some(raw_name) = extract_json_string(&body_str, "fileName") else {
            write_http_response(&mut stream, "400 Bad Request", "application/json", br#"{"error":"missing fileName"}"#, true);
            return;
        };
        let Some(file_name) = sanitize_font_filename(&raw_name) else {
            write_http_response(&mut stream, "400 Bad Request", "application/json", br#"{"error":"invalid font fileName"}"#, true);
            return;
        };
        let Some(b64) = extract_json_string(&body_str, "base64") else {
            write_http_response(&mut stream, "400 Bad Request", "application/json", br#"{"error":"missing base64"}"#, true);
            return;
        };
        let Some(bytes) = decode_base64(&b64) else {
            write_http_response(&mut stream, "400 Bad Request", "application/json", br#"{"error":"invalid base64"}"#, true);
            return;
        };
        if bytes.len() < 128 || bytes.len() > 15 * 1024 * 1024 {
            write_http_response(&mut stream, "400 Bad Request", "application/json", br#"{"error":"invalid font size"}"#, true);
            return;
        }
        let dir = custom_fonts_dir();
        if fs::create_dir_all(&dir).is_err() {
            write_http_response(&mut stream, "500 Internal Server Error", "application/json", br#"{"error":"mkdir failed"}"#, true);
            return;
        }
        let dst = dir.join(&file_name);
        let tmp_dst = dir.join(format!("{file_name}.tmp"));
        let wrote = fs::File::create(&tmp_dst)
            .and_then(|mut f| {
                f.write_all(&bytes)?;
                f.sync_all()
            })
            .and_then(|_| fs::rename(&tmp_dst, &dst));
        if wrote.is_err() {
            let _ = fs::remove_file(&tmp_dst);
            write_http_response(&mut stream, "500 Internal Server Error", "application/json", br#"{"error":"save failed"}"#, true);
            return;
        }
        let stem = Path::new(&file_name)
            .file_stem()
            .and_then(|s| s.to_str())
            .unwrap_or(&file_name);
        let url_name = file_name.replace(' ', "%20");
        let resp = format!(
            "{{\"ok\":true,\"name\":\"{}\",\"fileName\":\"{}\",\"url\":\"/custom-fonts/{}\"}}",
            json_escape(stem),
            json_escape(&file_name),
            json_escape(&url_name)
        );
        write_http_response(&mut stream, "200 OK", "application/json; charset=utf-8", resp.as_bytes(), true);
        return;
    }

    if method != "GET" && method != "HEAD" {
        write_http_response(&mut stream, "405 Method Not Allowed", "text/plain", b"", false);
        return;
    }

    if let Some(rel_font) = path.strip_prefix("/custom-fonts/") {
        let dir = custom_fonts_dir();
        let Some(font_path) = safe_join(&dir, rel_font) else {
            write_http_response(&mut stream, "404 Not Found", "text/plain", b"", false);
            return;
        };
        match fs::read(&font_path) {
            Ok(body) => write_http_response(&mut stream, "200 OK", content_type(&font_path), &body, method == "GET"),
            Err(_) => write_http_response(&mut stream, "404 Not Found", "text/plain", b"", false),
        }
        return;
    }

    let Some(file_path) = safe_join(root, path) else {
        write_http_response(&mut stream, "400 Bad Request", "text/plain", b"", false);
        return;
    };
    let is_index = file_path
        .file_name()
        .and_then(|n| n.to_str())
        .is_some_and(|n| n.eq_ignore_ascii_case("index.html"))
        && file_path.parent().and_then(|p| p.canonicalize().ok()) == root.canonicalize().ok();
    match fs::read(&file_path) {
        Ok(raw_body) => {
            let body = if is_index {
                inject_bridge_token(&raw_body, bridge_token)
            } else {
                raw_body
            };
            write_http_response(&mut stream, "200 OK", content_type(&file_path), &body, method == "GET");
        }
        Err(_) => {
            write_http_response(&mut stream, "404 Not Found", "text/plain", b"", false);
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
        let _ = Command::new("xdg-open").arg(url).spawn();
    }
}

fn main() {
    let root = assets_root();
    if !root.join("index.html").is_file() {
        eprintln!("[solenne-face-studio] Missing assets/index.html in {}", root.display());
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
    let bridge_token = env::var("SOLENNE_BRIDGE_TOKEN")
        .ok()
        .map(|t| t.trim().to_string())
        .filter(|t| !t.is_empty() && t.bytes().all(|b| b.is_ascii_hexdigit()))
        .unwrap_or_default();
    let url = format!("http://127.0.0.1:{port}/index.html");
    println!("[solenne-face-studio] Serving {} on {url}", root.display());
    open_app_window(&url);

    for stream in listener.incoming().flatten() {
        let root_clone = root.clone();
        let token_clone = bridge_token.clone();
        thread::spawn(move || handle_client(stream, &root_clone, &token_clone));
    }
}
