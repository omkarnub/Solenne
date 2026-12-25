use rand::RngCore;
use rcgen::{CertificateParams, DnType, KeyPair};
use rustls_pki_types::{CertificateDer, PrivateKeyDer, PrivatePkcs8KeyDer};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs::{self, OpenOptions};
use std::io::Write;
use std::net::IpAddr;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const DPAPI_MAGIC: &[u8] = b"SOLDPAPI";
pub const TOKEN_TTL_MS: i64 = 90 * 24 * 60 * 60 * 1000; // 90 days
pub const PAIRING_TTL_SECS: u64 = 120;
pub const MAX_DEVICE_NAME_CHARS: usize = 64;
const MAX_TRACKED_FAIL_IPS: usize = 256;
#[allow(dead_code)]
const GLOBAL_FAIL_CEILING: u32 = 30;
const PER_IP_FAIL_THRESHOLD: u32 = 5;

static TMP_COUNTER: AtomicU64 = AtomicU64::new(1);

pub fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff: u8 = 0;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

pub fn sha256_hex(bytes: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(bytes);
    hex::encode(hasher.finalize())
}

pub fn random_hex(num_bytes: usize) -> String {
    let mut raw = vec![0u8; num_bytes];
    rand::rngs::OsRng.fill_bytes(&mut raw);
    hex::encode(raw)
}

pub fn generate_pairing_code_str() -> String {
    let mut buf = [0u8; 4];
    rand::rngs::OsRng.fill_bytes(&mut buf);
    // Uniform rejection sampling in [0, 1_000_000) to avoid modulo bias.
    let val = loop {
        let candidate = u32::from_le_bytes(buf);
        let limit = (u32::MAX / 1_000_000) * 1_000_000;
        if candidate < limit {
            break candidate % 1_000_000;
        }
        rand::rngs::OsRng.fill_bytes(&mut buf);
    };
    format!("{val:06}")
}

/// Computes the 64-bit (16 uppercase hex chars, grouped XXXX-XXXX-XXXX-XXXX)
/// TLS-certificate-bound Short Authentication String (SAS) for manual 6-digit pairing.
pub fn compute_pairing_sas(
    cert_fp_hex: &str,
    server_nonce_hex: &str,
    client_nonce_hex: &str,
    code: &str,
) -> String {
    let mut hasher = Sha256::new();
    hasher.update(b"solenne-sas-v1\0");
    hasher.update(cert_fp_hex.trim().to_ascii_lowercase().as_bytes());
    hasher.update(b"|");
    hasher.update(server_nonce_hex.trim().to_ascii_lowercase().as_bytes());
    hasher.update(b"|");
    hasher.update(client_nonce_hex.trim().to_ascii_lowercase().as_bytes());
    hasher.update(b"|");
    hasher.update(code.trim().as_bytes());
    let digest = hasher.finalize();
    let hex_str = hex::encode_upper(&digest[..8]);
    format!(
        "{}-{}-{}-{}",
        &hex_str[0..4],
        &hex_str[4..8],
        &hex_str[8..12],
        &hex_str[12..16]
    )
}

pub fn is_valid_hex(s: &str, expected_len: usize) -> bool {
    s.len() == expected_len && s.bytes().all(|b| b.is_ascii_hexdigit())
}

pub fn sanitize_device_name(raw: &str) -> String {
    let cleaned: String = raw
        .chars()
        .filter(|&c| {
            !c.is_control()
                && !matches!(
                    c,
                    '\u{200E}'
                        | '\u{200F}'
                        | '\u{202A}'..='\u{202E}'
                        | '\u{2066}'..='\u{2069}'
                        | '\u{FEFF}'
                )
        })
        .collect::<String>()
        .trim()
        .chars()
        .take(MAX_DEVICE_NAME_CHARS)
        .collect();
    if cleaned.is_empty() {
        "Android".to_string()
    } else {
        cleaned
    }
}

pub fn atomic_write_bytes(path: &Path, bytes: &[u8]) -> std::io::Result<()> {
    if let Some(parent) = path.parent() {
        if !parent.as_os_str().is_empty() {
            fs::create_dir_all(parent)?;
        }
    }
    let pid = std::process::id();
    let seq = TMP_COUNTER.fetch_add(1, Ordering::Relaxed);
    let file_name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("file");
    let tmp_path = path.with_file_name(format!(".{file_name}.{pid}.{seq}.tmp"));

    let write_res = (|| -> std::io::Result<()> {
        let file = OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&tmp_path)?;
        // Restrict temp file ACL before writing sensitive bytes.
        if let Err(e) = restrict_path_to_current_user(&tmp_path, false) {
            eprintln!("[Security] Warning: failed to restrict temp file ACL {}: {e}", tmp_path.display());
        }
        let mut file = file;
        file.write_all(bytes)?;
        file.sync_all()?;
        Ok(())
    })();

    if let Err(e) = write_res {
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }

    let mut last_err = None;
    for attempt in 0..5 {
        match fs::rename(&tmp_path, path) {
            Ok(()) => {
                if let Err(e) = restrict_path_to_current_user(path, false) {
                    return Err(std::io::Error::new(std::io::ErrorKind::PermissionDenied, e));
                }
                return Ok(());
            }
            Err(e) if attempt < 4 && e.kind() == std::io::ErrorKind::PermissionDenied => {
                last_err = Some(e);
                std::thread::sleep(Duration::from_millis(15 * (attempt + 1)));
            }
            Err(e) => {
                let _ = fs::remove_file(&tmp_path);
                return Err(e);
            }
        }
    }
    let _ = fs::remove_file(&tmp_path);
    Err(last_err.unwrap_or_else(|| std::io::Error::other("atomic rename failed")))
}

pub fn atomic_write_json<T: Serialize>(path: &Path, value: &T) -> std::io::Result<()> {
    let json = serde_json::to_string_pretty(value)
        .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
    atomic_write_bytes(path, json.as_bytes())
}

#[cfg(target_os = "windows")]
mod win_sec {
    use super::DPAPI_MAGIC;
    use std::ffi::c_void;
    use std::path::Path;

    #[repr(C)]
    struct DataBlob {
        cb_data: u32,
        pb_data: *mut u8,
    }

    #[repr(C)]
    struct TokenUser {
        sid: *mut c_void,
        attributes: u32,
    }

    #[link(name = "crypt32")]
    extern "system" {
        fn CryptProtectData(
            p_data_in: *const DataBlob,
            sz_data_descr: *const u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *mut c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;
        fn CryptUnprotectData(
            p_data_in: *const DataBlob,
            ppsz_data_descr: *mut *mut u16,
            p_optional_entropy: *const DataBlob,
            pv_reserved: *mut c_void,
            p_prompt_struct: *mut c_void,
            dw_flags: u32,
            p_data_out: *mut DataBlob,
        ) -> i32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn LocalFree(h_mem: *mut c_void) -> *mut c_void;
        fn GetCurrentProcess() -> *mut c_void;
        fn CloseHandle(h_object: *mut c_void) -> i32;
    }

    #[link(name = "advapi32")]
    extern "system" {
        fn OpenProcessToken(
            process_handle: *mut c_void,
            desired_access: u32,
            token_handle: *mut *mut c_void,
        ) -> i32;
        fn GetTokenInformation(
            token_handle: *mut c_void,
            token_information_class: u32,
            token_information: *mut c_void,
            token_information_length: u32,
            return_length: *mut u32,
        ) -> i32;
        fn ConvertSidToStringSidW(sid: *mut c_void, string_sid: *mut *mut u16) -> i32;
        fn ConvertStringSecurityDescriptorToSecurityDescriptorW(
            string_sd: *const u16,
            string_sd_revision: u32,
            security_descriptor: *mut *mut c_void,
            security_descriptor_size: *mut u32,
        ) -> i32;
        fn GetSecurityDescriptorDacl(
            security_descriptor: *mut c_void,
            dacl_present: *mut i32,
            dacl: *mut *mut c_void,
            dacl_defaulted: *mut i32,
        ) -> i32;
        fn SetNamedSecurityInfoW(
            object_name: *mut u16,
            object_type: u32,
            security_info: u32,
            psid_owner: *mut c_void,
            psid_group: *mut c_void,
            pdacl: *mut c_void,
            psacl: *mut c_void,
        ) -> u32;
    }

    const CRYPTPROTECT_UI_FORBIDDEN: u32 = 0x1;
    const TOKEN_QUERY: u32 = 0x0008;
    const TOKEN_USER_CLASS: u32 = 1;
    const SDDL_REVISION_1: u32 = 1;
    const SE_FILE_OBJECT: u32 = 1;
    const DACL_SECURITY_INFORMATION: u32 = 0x0000_0004;
    const PROTECTED_DACL_SECURITY_INFORMATION: u32 = 0x8000_0000;

    pub fn dpapi_protect(plain: &[u8]) -> std::io::Result<Vec<u8>> {
        let len_u32 = u32::try_from(plain.len())
            .map_err(|_| std::io::Error::new(std::io::ErrorKind::InvalidInput, "secret too large"))?;
        let in_blob = DataBlob {
            cb_data: len_u32,
            pb_data: plain.as_ptr() as *mut u8,
        };
        let mut out_blob = DataBlob {
            cb_data: 0,
            pb_data: std::ptr::null_mut(),
        };
        let descr: Vec<u16> = "Solenne\0".encode_utf16().collect();
        let ok = unsafe {
            CryptProtectData(
                &in_blob,
                descr.as_ptr(),
                std::ptr::null(),
                std::ptr::null_mut(),
                std::ptr::null_mut(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out_blob,
            )
        };
        if ok == 0 || out_blob.pb_data.is_null() {
            return Err(std::io::Error::last_os_error());
        }
        let slice = unsafe { std::slice::from_raw_parts(out_blob.pb_data, out_blob.cb_data as usize) };
        let mut wrapped = Vec::with_capacity(DPAPI_MAGIC.len() + slice.len());
        wrapped.extend_from_slice(DPAPI_MAGIC);
        wrapped.extend_from_slice(slice);
        unsafe {
            let _ = LocalFree(out_blob.pb_data as *mut c_void);
        }
        Ok(wrapped)
    }

    pub fn dpapi_unprotect(wrapped: &[u8]) -> std::io::Result<Vec<u8>> {
        let Some(cipher) = wrapped.strip_prefix(DPAPI_MAGIC) else {
            return Err(std::io::Error::new(
                std::io::ErrorKind::InvalidData,
                "missing DPAPI header",
            ));
        };
        let len_u32 = u32::try_from(cipher.len())
            .map_err(|_| std::io::Error::new(std::io::ErrorKind::InvalidInput, "ciphertext too large"))?;
        let in_blob = DataBlob {
            cb_data: len_u32,
            pb_data: cipher.as_ptr() as *mut u8,
        };
        let mut out_blob = DataBlob {
            cb_data: 0,
            pb_data: std::ptr::null_mut(),
        };
        let ok = unsafe {
            CryptUnprotectData(
                &in_blob,
                std::ptr::null_mut(),
                std::ptr::null(),
                std::ptr::null_mut(),
                std::ptr::null_mut(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out_blob,
            )
        };
        if ok == 0 || out_blob.pb_data.is_null() {
            return Err(std::io::Error::last_os_error());
        }
        let plain = unsafe {
            std::slice::from_raw_parts(out_blob.pb_data, out_blob.cb_data as usize).to_vec()
        };
        unsafe {
            let _ = LocalFree(out_blob.pb_data as *mut c_void);
        }
        Ok(plain)
    }

    fn current_user_sid_string() -> Option<String> {
        unsafe {
            let mut token: *mut c_void = std::ptr::null_mut();
            if OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY, &mut token) == 0 || token.is_null() {
                return None;
            }
            let mut needed = 0u32;
            let _ = GetTokenInformation(token, TOKEN_USER_CLASS, std::ptr::null_mut(), 0, &mut needed);
            if needed == 0 || needed > 4096 {
                let _ = CloseHandle(token);
                return None;
            }
            // Align backing buffer to 8 bytes for TokenUser pointer field.
            let words = (needed as usize).div_ceil(8);
            let mut buf = vec![0u64; words];
            let ok = GetTokenInformation(
                token,
                TOKEN_USER_CLASS,
                buf.as_mut_ptr() as *mut c_void,
                needed,
                &mut needed,
            );
            let _ = CloseHandle(token);
            if ok == 0 {
                return None;
            }
            let tu = &*(buf.as_ptr() as *const TokenUser);
            let mut sid_str_ptr: *mut u16 = std::ptr::null_mut();
            if ConvertSidToStringSidW(tu.sid, &mut sid_str_ptr) == 0 || sid_str_ptr.is_null() {
                return None;
            }
            let mut len = 0usize;
            while *sid_str_ptr.add(len) != 0 {
                len += 1;
            }
            let s = String::from_utf16_lossy(std::slice::from_raw_parts(sid_str_ptr, len));
            let _ = LocalFree(sid_str_ptr as *mut c_void);
            Some(s)
        }
    }

    pub fn restrict_path_to_current_user(path: &Path, is_dir: bool) -> Result<(), String> {
        let sid = current_user_sid_string()
            .ok_or_else(|| "Failed to resolve current user SID for ACL".to_string())?;
        let inherit = if is_dir { "OICI" } else { "" };
        let sddl = format!("D:P(A;{inherit};FA;;;{sid})(A;{inherit};FA;;;SY)");
        let sddl_w: Vec<u16> = sddl.encode_utf16().chain(std::iter::once(0)).collect();
        let mut path_w: Vec<u16> = path
            .as_os_str()
            .to_string_lossy()
            .encode_utf16()
            .chain(std::iter::once(0))
            .collect();
        unsafe {
            let mut sd: *mut c_void = std::ptr::null_mut();
            if ConvertStringSecurityDescriptorToSecurityDescriptorW(
                sddl_w.as_ptr(),
                SDDL_REVISION_1,
                &mut sd,
                std::ptr::null_mut(),
            ) == 0
                || sd.is_null()
            {
                return Err("ConvertStringSecurityDescriptorToSecurityDescriptorW failed".into());
            }
            let mut present = 0i32;
            let mut defaulted = 0i32;
            let mut dacl: *mut c_void = std::ptr::null_mut();
            let res = if GetSecurityDescriptorDacl(sd, &mut present, &mut dacl, &mut defaulted) != 0
                && present != 0
                && !dacl.is_null()
            {
                let status = SetNamedSecurityInfoW(
                    path_w.as_mut_ptr(),
                    SE_FILE_OBJECT,
                    DACL_SECURITY_INFORMATION | PROTECTED_DACL_SECURITY_INFORMATION,
                    std::ptr::null_mut(),
                    std::ptr::null_mut(),
                    dacl,
                    std::ptr::null_mut(),
                );
                if status == 0 {
                    Ok(())
                } else {
                    Err(format!("SetNamedSecurityInfoW failed with Win32 error {status}"))
                }
            } else {
                Err("GetSecurityDescriptorDacl failed".into())
            };
            let _ = LocalFree(sd);
            res
        }
    }
}

pub fn dpapi_protect_bytes(plain: &[u8]) -> std::io::Result<Vec<u8>> {
    #[cfg(target_os = "windows")]
    {
        win_sec::dpapi_protect(plain)
    }
    #[cfg(not(target_os = "windows"))]
    {
        Ok(plain.to_vec())
    }
}

pub fn dpapi_unprotect_bytes(wrapped: &[u8]) -> std::io::Result<Vec<u8>> {
    #[cfg(target_os = "windows")]
    {
        win_sec::dpapi_unprotect(wrapped)
    }
    #[cfg(not(target_os = "windows"))]
    {
        Ok(wrapped.to_vec())
    }
}

pub fn restrict_path_to_current_user(path: &Path, is_dir: bool) -> Result<(), String> {
    #[cfg(target_os = "windows")]
    {
        win_sec::restrict_path_to_current_user(path, is_dir)
    }
    #[cfg(not(target_os = "windows"))]
    {
        let _ = (path, is_dir);
        Ok(())
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct DeviceRecord {
    token_hash: String,
    name: String,
    #[serde(default)]
    created_at_ms: i64,
    #[serde(default)]
    last_connected_ms: i64,
    #[serde(default)]
    expires_at_ms: i64,
}

#[derive(Debug, Serialize, Deserialize, Default)]
struct TokenStoreV2 {
    #[serde(default)]
    version: u32,
    #[serde(default)]
    devices: HashMap<String, DeviceRecord>,
    // Legacy v1 fields retained strictly for seamless migration on load (never written back).
    #[serde(default, skip_serializing)]
    tokens: HashMap<String, String>,
    #[serde(default, skip_serializing)]
    last_connected: HashMap<String, i64>,
}

#[derive(Debug, Clone, Serialize)]
pub struct PairedDeviceInfo {
    pub id: String,
    pub name: String,
    pub last_connected_ms: i64,
    pub expires_at_ms: i64,
}

#[derive(Debug, Clone, Serialize)]
pub struct PendingPairApprovalInfo {
    pub pending_id: String,
    pub device_name: String,
    pub peer_ip: String,
    pub sas: String,
    pub expires_in_secs: u64,
}

pub struct AuthSuccess {
    pub device_id: String,
    pub name: String,
    pub expires_at_ms: i64,
}

fn now_unix_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn backup_corrupt_file(path: &Path) {
    if !path.exists() {
        return;
    }
    let bak = path.with_file_name(format!(
        "{}.corrupt.{}.bak",
        path.file_name().and_then(|n| n.to_str()).unwrap_or("file"),
        now_unix_ms()
    ));
    let _ = fs::rename(path, bak);
}

struct FailEntry {
    count: u32,
    locked_until: Option<Instant>,
    last_seen: Instant,
}

pub struct SecurityState {
    data_dir: PathBuf,
    pub cert_fp: String,
    devices: HashMap<String, DeviceRecord>,
    active_code: Option<(String, String, Instant)>, // (6-digit code, 32-hex qr_secret, expires_at)
    ip_failures: HashMap<IpAddr, FailEntry>,
    global_failures: u32,
    global_locked_until: Option<Instant>,
}

impl SecurityState {
    pub fn try_data_dir() -> std::io::Result<PathBuf> {
        let base = std::env::var_os("LOCALAPPDATA")
            .filter(|v| !v.is_empty())
            .map(PathBuf::from)
            .ok_or_else(|| {
                std::io::Error::new(
                    std::io::ErrorKind::NotFound,
                    "LOCALAPPDATA environment variable is missing",
                )
            })?;
        Ok(base.join("Solenne"))
    }

    pub fn data_dir() -> PathBuf {
        Self::try_data_dir().unwrap_or_else(|_| {
            // Only reached if LOCALAPPDATA is unset on a misconfigured environment;
            // prefer explicit temp path instead of current working directory.
            std::env::temp_dir().join("Solenne")
        })
    }

    pub fn load_or_init() -> Result<(Self, Arc<rustls::ServerConfig>), Box<dyn std::error::Error>> {
        #[allow(deprecated)]
        let crypto_provider = Arc::new(rustls::crypto::ring::default_provider());
        let _ = rustls::crypto::CryptoProvider::install_default((*crypto_provider).clone());
        let dir = Self::try_data_dir()?;
        fs::create_dir_all(&dir)?;
        restrict_path_to_current_user(&dir, true)
            .map_err(|e| format!("Failed to restrict Solenne data directory ACL: {e}"))?;

        let cert_path = dir.join("server.der");
        let key_path = dir.join("server.key.der");

        let (cert_der_bytes, mut key_der_bytes) = if cert_path.exists() && key_path.exists() {
            let cert_bytes = fs::read(&cert_path)?;
            let raw_key = fs::read(&key_path)?;
            let plain_key = if raw_key.starts_with(DPAPI_MAGIC) {
                dpapi_unprotect_bytes(&raw_key)?
            } else {
                // Transparently upgrade legacy plaintext private key to DPAPI-protected storage.
                let protected = dpapi_protect_bytes(&raw_key)?;
                atomic_write_bytes(&key_path, &protected)?;
                raw_key
            };
            restrict_path_to_current_user(&cert_path, false)
                .map_err(|e| format!("Failed to restrict cert ACL: {e}"))?;
            restrict_path_to_current_user(&key_path, false)
                .map_err(|e| format!("Failed to restrict private key ACL: {e}"))?;
            (cert_bytes, plain_key)
        } else {
            let mut params = CertificateParams::new(vec![
                "solenne.local".to_string(),
                "localhost".to_string(),
            ])?;
            params.distinguished_name.push(DnType::CommonName, "Solenne PC");
            let now = time::OffsetDateTime::now_utc();
            params.not_before = now - time::Duration::days(1);
            params.not_after = now + time::Duration::days(365 * 5);

            let key_pair = KeyPair::generate()?;
            let cert = params.self_signed(&key_pair)?;
            let cert_bytes = cert.der().to_vec();
            let key_bytes = key_pair.serialize_der();
            let protected_key = dpapi_protect_bytes(&key_bytes)?;
            atomic_write_bytes(&cert_path, &cert_bytes)?;
            atomic_write_bytes(&key_path, &protected_key)?;
            (cert_bytes, key_bytes)
        };

        let cert_fp = sha256_hex(&cert_der_bytes);

        let cert_der = CertificateDer::from(cert_der_bytes);
        let key_der = PrivateKeyDer::Pkcs8(PrivatePkcs8KeyDer::from(key_der_bytes.clone()));
        // Zeroize plaintext private key bytes in RAM once copied into PrivateKeyDer.
        for b in &mut key_der_bytes {
            unsafe { std::ptr::write_volatile(b, 0) };
        }
        std::sync::atomic::compiler_fence(std::sync::atomic::Ordering::SeqCst);

        let tls_config = rustls::ServerConfig::builder_with_provider(crypto_provider)
            .with_safe_default_protocol_versions()?
            .with_no_client_auth()
            .with_single_cert(vec![cert_der], key_der)?;

        let tokens_path = dir.join("tokens.json");
        let mut migrated = false;
        let mut devices: HashMap<String, DeviceRecord> = HashMap::new();
        if tokens_path.exists() {
            match fs::read_to_string(&tokens_path) {
                Ok(txt) => match serde_json::from_str::<TokenStoreV2>(&txt) {
                    Ok(store) => {
                        let now = now_unix_ms();
                        for (id, mut rec) in store.devices {
                            if rec.expires_at_ms == 0 {
                                rec.expires_at_ms = now.saturating_add(TOKEN_TTL_MS);
                                migrated = true;
                            }
                            if rec.created_at_ms == 0 {
                                rec.created_at_ms = rec.last_connected_ms.max(now);
                            }
                            if is_valid_hex(&rec.token_hash, 64) {
                                devices.insert(id, rec);
                            }
                        }
                        if !store.tokens.is_empty() {
                            migrated = true;
                            for (raw_tok, name) in store.tokens {
                                let last_ms = *store.last_connected.get(&raw_tok).unwrap_or(&now);
                                let device_id = random_hex(12);
                                devices.insert(
                                    device_id,
                                    DeviceRecord {
                                        token_hash: sha256_hex(raw_tok.as_bytes()),
                                        name: sanitize_device_name(&name),
                                        created_at_ms: if last_ms > 0 { last_ms } else { now },
                                        last_connected_ms: last_ms,
                                        expires_at_ms: now.saturating_add(TOKEN_TTL_MS),
                                    },
                                );
                            }
                        }
                    }
                    Err(e) => {
                        eprintln!("[Security] Corrupt tokens.json ({e}); backing up before reset");
                        backup_corrupt_file(&tokens_path);
                    }
                },
                Err(e) => {
                    eprintln!("[Security] Failed to read tokens.json: {e}");
                }
            }
        }

        let state = Self {
            data_dir: dir,
            cert_fp,
            devices,
            active_code: None,
            ip_failures: HashMap::new(),
            global_failures: 0,
            global_locked_until: None,
        };
        if migrated {
            state.save_tokens();
        }
        Ok((state, Arc::new(tls_config)))
    }

    #[cfg(test)]
    pub(crate) fn new_for_test(dir: PathBuf, cert_fp: String) -> Self {
        Self {
            data_dir: dir,
            cert_fp,
            devices: HashMap::new(),
            active_code: None,
            ip_failures: HashMap::new(),
            global_failures: 0,
            global_locked_until: None,
        }
    }

    /// Generates a new 6-digit manual pairing code AND a 128-bit single-use QR secret.
    /// IMPORTANT: Never resets per-IP or global lockout state!
    pub fn generate_pairing_code(&mut self) -> (String, String, u64) {
        let code_str = generate_pairing_code_str();
        let qr_secret = random_hex(16);
        self.active_code = Some((
            code_str.clone(),
            qr_secret.clone(),
            Instant::now() + Duration::from_secs(PAIRING_TTL_SECS),
        ));
        (code_str, qr_secret, PAIRING_TTL_SECS)
    }

    pub fn active_pairing_code(&mut self) -> Option<(String, String, u64)> {
        let (code, secret, exp) = self.active_code.as_ref()?;
        let now = Instant::now();
        if now >= *exp {
            self.active_code = None;
            return None;
        }
        let rem = exp.saturating_duration_since(now).as_secs();
        Some((code.clone(), secret.clone(), rem))
    }

    pub fn clear_active_pairing_code(&mut self) {
        self.active_code = None;
    }

    fn check_lockout(&mut self, peer_ip: IpAddr) -> Result<(), &'static str> {
        let now = Instant::now();
        if let Some(until) = self.global_locked_until {
            if now < until {
                return Err("Pairing temporarily locked due to excessive attempts. Try again shortly.");
            }
            self.global_locked_until = None;
            self.global_failures = 0;
        }
        if let Some(entry) = self.ip_failures.get_mut(&peer_ip) {
            if let Some(until) = entry.locked_until {
                if now < until {
                    return Err("Too many pairing attempts from this device. Wait before retrying.");
                }
                entry.locked_until = None;
            }
        }
        Ok(())
    }

    fn record_failure(&mut self, peer_ip: IpAddr) {
        let now = Instant::now();
        // Per-IP exponential backoff prevents one rogue LAN client from globally
        // locking out legitimate pairing attempts.
        self.global_failures = self.global_failures.saturating_add(1);

        // Evict stale entries before inserting a new IP.
        if !self.ip_failures.contains_key(&peer_ip) && self.ip_failures.len() >= MAX_TRACKED_FAIL_IPS {
            self.ip_failures
                .retain(|_, v| now.saturating_duration_since(v.last_seen) < Duration::from_secs(600));
            if self.ip_failures.len() >= MAX_TRACKED_FAIL_IPS {
                if let Some(oldest_ip) = self
                    .ip_failures
                    .iter()
                    .min_by_key(|(_, v)| v.last_seen)
                    .map(|(ip, _)| *ip)
                {
                    self.ip_failures.remove(&oldest_ip);
                }
            }
        }

        let entry = self.ip_failures.entry(peer_ip).or_insert(FailEntry {
            count: 0,
            locked_until: None,
            last_seen: now,
        });
        entry.count = entry.count.saturating_add(1);
        entry.last_seen = now;
        if entry.count >= PER_IP_FAIL_THRESHOLD {
            let exp_step = (entry.count - PER_IP_FAIL_THRESHOLD).min(3);
            let secs = (30u64 << exp_step).min(300);
            entry.locked_until = Some(now + Duration::from_secs(secs));
        }
    }

    fn record_success(&mut self, peer_ip: IpAddr) {
        self.ip_failures.remove(&peer_ip);
    }

    /// Validates a 128-bit single-use QR secret (used only when client already pinned full 64-hex cert_fp).
    /// Immediately consumes the active pairing code and issues a hashed token.
    pub fn verify_qr_secret(
        &mut self,
        peer_ip: IpAddr,
        secret: &str,
        device_name: &str,
    ) -> Result<(String, String, i64), &'static str> {
        self.check_lockout(peer_ip)?;
        let Some((_, expected_secret, expires_at)) = &self.active_code else {
            return Err("No active pairing session. Click Connect Device on PC.");
        };
        if Instant::now() >= *expires_at {
            self.active_code = None;
            return Err("Pairing session expired. Generate a new code on PC.");
        }
        let trimmed = secret.trim().to_ascii_lowercase();
        if !is_valid_hex(&trimmed, 32)
            || !constant_time_eq(trimmed.as_bytes(), expected_secret.as_bytes())
        {
            self.record_failure(peer_ip);
            return Err("Invalid pairing secret.");
        }
        self.active_code = None;
        self.record_success(peer_ip);
        Ok(self.issue_device_token(device_name))
    }

    /// Verifies a manual 6-digit pairing code and returns the TLS-cert-bound SAS code.
    /// Does NOT issue a token — caller MUST display SAS and wait for explicit PC-side approval!
    pub fn verify_manual_code_for_sas(
        &mut self,
        peer_ip: IpAddr,
        code: &str,
        server_nonce: &str,
        client_nonce: &str,
    ) -> Result<String, &'static str> {
        self.check_lockout(peer_ip)?;
        if !is_valid_hex(server_nonce, 32) || !is_valid_hex(client_nonce, 32) {
            self.record_failure(peer_ip);
            return Err("Invalid pairing nonce.");
        }
        let Some((expected_code, _, expires_at)) = &self.active_code else {
            return Err("No active pairing code. Click Connect Device on PC.");
        };
        if Instant::now() >= *expires_at {
            self.active_code = None;
            return Err("Pairing code expired. Click Connect Device on PC.");
        }
        let trimmed = code.trim();
        if trimmed.len() != 6 || !constant_time_eq(trimmed.as_bytes(), expected_code.as_bytes()) {
            self.record_failure(peer_ip);
            return Err("Invalid pairing code.");
        }
        let sas = compute_pairing_sas(&self.cert_fp, server_nonce, client_nonce, trimmed);
        // Consume the 6-digit code immediately on match so at most 1 pending approval
        // can be created per issued code.
        self.active_code = None;
        Ok(sas)
    }

    /// Consumes the active pairing code after explicit PC-side SAS approval and issues a hashed token.
    pub fn approve_pending_pairing(&mut self, device_name: &str) -> (String, String, i64) {
        self.clear_active_pairing_code();
        self.issue_device_token(device_name)
    }

    /// Mints a new random bearer token, persists only its SHA-256 hash keyed by opaque device_id.
    pub fn issue_device_token(&mut self, device_name: &str) -> (String, String, i64) {
        let token = random_hex(32);
        let device_id = random_hex(12);
        let now = now_unix_ms();
        let expires_at_ms = now.saturating_add(TOKEN_TTL_MS);
        let rec = DeviceRecord {
            token_hash: sha256_hex(token.as_bytes()),
            name: sanitize_device_name(device_name),
            created_at_ms: now,
            last_connected_ms: now,
            expires_at_ms,
        };
        self.devices.insert(device_id.clone(), rec);
        self.save_tokens();
        (device_id, token, expires_at_ms)
    }

    /// Authenticates a raw bearer token using constant-time comparison across stored SHA-256 hashes.
    /// Rejects expired tokens.
    pub fn authenticate_token(&mut self, raw_token: &str) -> Option<AuthSuccess> {
        if !is_valid_hex(raw_token, 64) {
            return None;
        }
        let candidate_hash = sha256_hex(raw_token.to_ascii_lowercase().as_bytes());
        let now = now_unix_ms();
        let mut matched_id: Option<String> = None;
        for (id, rec) in &self.devices {
            let eq = constant_time_eq(rec.token_hash.as_bytes(), candidate_hash.as_bytes());
            if eq && rec.expires_at_ms > now && matched_id.is_none() {
                matched_id = Some(id.clone());
            }
        }
        let device_id = matched_id?;
        let (name, expires_at_ms, should_flush) = {
            let rec = self.devices.get_mut(&device_id)?;
            let elapsed_ms = now.saturating_sub(rec.last_connected_ms);
            let flush = elapsed_ms >= 60_000;
            if flush {
                rec.last_connected_ms = now;
            }
            (rec.name.clone(), rec.expires_at_ms, flush)
        };
        if should_flush {
            self.save_tokens();
        }
        Some(AuthSuccess {
            device_id,
            name,
            expires_at_ms,
        })
    }

    pub fn is_valid_device_id(&self, device_id: &str) -> bool {
        let Some(rec) = self.devices.get(device_id) else {
            return false;
        };
        rec.expires_at_ms > now_unix_ms()
    }

    pub fn rotate_device_token(&mut self, device_id: &str) -> Option<(String, i64)> {
        let rec = self.devices.get_mut(device_id)?;
        let now = now_unix_ms();
        if rec.expires_at_ms <= now {
            return None;
        }
        let new_token = random_hex(32);
        let new_exp = now.saturating_add(TOKEN_TTL_MS);
        rec.token_hash = sha256_hex(new_token.as_bytes());
        rec.last_connected_ms = now;
        rec.expires_at_ms = new_exp;
        self.save_tokens();
        Some((new_token, new_exp))
    }

    pub fn list_paired_devices(&self) -> Vec<PairedDeviceInfo> {
        let now = now_unix_ms();
        let mut list: Vec<PairedDeviceInfo> = self
            .devices
            .iter()
            .filter(|(_, rec)| rec.expires_at_ms > now)
            .map(|(id, rec)| PairedDeviceInfo {
                id: id.clone(),
                name: rec.name.clone(),
                last_connected_ms: rec.last_connected_ms,
                expires_at_ms: rec.expires_at_ms,
            })
            .collect();
        list.sort_by_key(|a| std::cmp::Reverse(a.last_connected_ms));
        list
    }

    /// Exact device_id match only (never prefix matching!).
    pub fn rename_device(&mut self, device_id: &str, new_name: &str) -> bool {
        let clean_id = device_id.trim();
        let trimmed = new_name.trim();
        if clean_id.is_empty() || trimmed.is_empty() {
            return false;
        }
        let safe_name = sanitize_device_name(trimmed);
        if let Some(rec) = self.devices.get_mut(clean_id) {
            rec.name = safe_name;
            self.save_tokens();
            return true;
        }
        false
    }

    /// Exact device_id match only (never prefix matching!).
    pub fn revoke_device(&mut self, device_id: &str) -> bool {
        let clean_id = device_id.trim();
        if clean_id.is_empty() {
            return false;
        }
        if self.devices.remove(clean_id).is_some() {
            self.save_tokens();
            return true;
        }
        false
    }

    fn save_tokens(&self) {
        let store = TokenStoreV2 {
            version: 2,
            devices: self.devices.clone(),
            tokens: HashMap::new(),
            last_connected: HashMap::new(),
        };
        if let Err(e) = atomic_write_json(&self.data_dir.join("tokens.json"), &store) {
            eprintln!("[Security] Failed to atomically save tokens.json: {e}");
        }
    }
}

pub fn is_private_or_loopback(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => v4.is_loopback() || v4.is_private() || v4.is_link_local(),
        IpAddr::V6(v6) => {
            if let Some(mapped) = v6.to_ipv4_mapped() {
                mapped.is_loopback() || mapped.is_private() || mapped.is_link_local()
            } else {
                let seg0 = v6.segments()[0];
                let is_ula = (seg0 & 0xfe00) == 0xfc00;
                v6.is_loopback() || v6.is_unicast_link_local() || is_ula
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::Ipv4Addr;

    fn temp_test_dir(label: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "solenne_sec_{label}_{}_{}",
            std::process::id(),
            TMP_COUNTER.fetch_add(1, Ordering::Relaxed)
        ));
        let _ = fs::create_dir_all(&dir);
        dir
    }

    #[test]
    fn atomic_write_json_creates_overwrites_and_cleans_tmp() {
        let dir = temp_test_dir("atomic");
        let target = dir.join("tokens.json");

        let mut store1 = TokenStoreV2 {
            version: 2,
            ..Default::default()
        };
        store1.devices.insert(
            "dev1".into(),
            DeviceRecord {
                token_hash: sha256_hex(b"tok1"),
                name: "Pixel".into(),
                created_at_ms: 1,
                last_connected_ms: 1,
                expires_at_ms: 2,
            },
        );
        atomic_write_json(&target, &store1).expect("initial write succeeds");
        assert!(target.exists());
        let left_tmp = fs::read_dir(&dir)
            .unwrap()
            .flatten()
            .any(|e| e.file_name().to_string_lossy().ends_with(".tmp"));
        assert!(!left_tmp, "temp file must be moved away");

        let mut store2 = TokenStoreV2 {
            version: 2,
            ..Default::default()
        };
        store2.devices.insert(
            "dev2".into(),
            DeviceRecord {
                token_hash: sha256_hex(b"tok2"),
                name: "Galaxy".into(),
                created_at_ms: 3,
                last_connected_ms: 3,
                expires_at_ms: 4,
            },
        );
        atomic_write_json(&target, &store2).expect("overwrite succeeds");
        let read2: TokenStoreV2 =
            serde_json::from_str(&fs::read_to_string(&target).unwrap()).unwrap();
        assert!(!read2.devices.contains_key("dev1"));
        assert_eq!(read2.devices.get("dev2").map(|d| d.name.as_str()), Some("Galaxy"));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn constant_time_eq_checks_exact_match() {
        assert!(constant_time_eq(b"abcdef", b"abcdef"));
        assert!(!constant_time_eq(b"abcdef", b"abcdeg"));
        assert!(!constant_time_eq(b"abc", b"abcdef"));
    }

    #[test]
    fn revoke_and_rename_reject_empty_and_prefix_match() {
        let dir = temp_test_dir("exact_id");
        let mut sec = SecurityState::new_for_test(dir.clone(), "aa".repeat(32));
        let (dev_id, token, _) = sec.issue_device_token("Phone A");
        assert!(!sec.revoke_device(""));
        assert!(!sec.revoke_device(&dev_id[..6]));
        assert!(!sec.rename_device("", "Evil"));
        assert!(!sec.rename_device(&dev_id[..6], "Evil"));
        assert!(sec.is_valid_device_id(&dev_id));
        assert!(sec.authenticate_token(&token).is_some());
        assert!(sec.rename_device(&dev_id, "Phone Renamed"));
        assert_eq!(sec.list_paired_devices()[0].name, "Phone Renamed");
        assert!(sec.revoke_device(&dev_id));
        assert!(!sec.is_valid_device_id(&dev_id));
        assert!(sec.authenticate_token(&token).is_none());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn tokens_stored_as_hashes_and_support_rotation_and_expiry() {
        let dir = temp_test_dir("hash_rot");
        let mut sec = SecurityState::new_for_test(dir.clone(), "bb".repeat(32));
        let (dev_id, token, _) = sec.issue_device_token("Pixel");
        let disk = fs::read_to_string(dir.join("tokens.json")).unwrap();
        assert!(!disk.contains(&token), "raw token must NEVER be stored on disk");
        assert!(disk.contains(&sha256_hex(token.as_bytes())));

        let (new_token, _) = sec.rotate_device_token(&dev_id).unwrap();
        assert_ne!(new_token, token);
        assert!(sec.authenticate_token(&token).is_none());
        assert!(sec.authenticate_token(&new_token).is_some());

        // Expire device token
        sec.devices.get_mut(&dev_id).unwrap().expires_at_ms = now_unix_ms() - 1;
        assert!(sec.authenticate_token(&new_token).is_none());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn pairing_lockout_is_per_ip_and_survives_code_regeneration() {
        let dir = temp_test_dir("lockout");
        let mut sec = SecurityState::new_for_test(dir.clone(), "cc".repeat(32));
        let (code, _, _) = sec.generate_pairing_code();
        let attacker: IpAddr = IpAddr::V4(Ipv4Addr::new(192, 168, 1, 99));
        let phone: IpAddr = IpAddr::V4(Ipv4Addr::new(192, 168, 1, 50));
        let sn = "11".repeat(16);
        let cn = "22".repeat(16);

        for _ in 0..PER_IP_FAIL_THRESHOLD {
            assert!(sec.verify_manual_code_for_sas(attacker, "000000", &sn, &cn).is_err());
        }
        // Attacker is locked out.
        assert!(sec.verify_manual_code_for_sas(attacker, &code, &sn, &cn).is_err());
        // Legitimate phone on another IP can STILL pair!
        assert!(sec.verify_manual_code_for_sas(phone, &code, &sn, &cn).is_ok());

        // Regenerating code must NOT reset attacker lockout!
        let (code2, _, _) = sec.generate_pairing_code();
        assert!(sec.verify_manual_code_for_sas(attacker, &code2, &sn, &cn).is_err());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn sas_binds_cert_fingerprint_and_nonces() {
        let sas_real = compute_pairing_sas(&"aa".repeat(32), &"11".repeat(16), &"22".repeat(16), "123456");
        let sas_mitm = compute_pairing_sas(&"ff".repeat(32), &"11".repeat(16), &"22".repeat(16), "123456");
        assert_eq!(sas_real.len(), 19); // XXXX-XXXX-XXXX-XXXX
        assert_ne!(sas_real, sas_mitm);
    }

    #[test]
    fn sanitize_device_name_strips_control_and_truncates() {
        let raw = "  My\u{0000}\u{202E}Phone\n".to_string() + &"X".repeat(100);
        let out = sanitize_device_name(&raw);
        assert!(!out.contains('\0'));
        assert!(!out.contains('\u{202E}'));
        assert!(!out.contains('\n'));
        assert_eq!(out.chars().count(), MAX_DEVICE_NAME_CHARS);
        assert_eq!(sanitize_device_name("\u{0007}\u{200F}"), "Android");
    }

    #[test]
    fn is_private_or_loopback_handles_ipv4_mapped_ipv6() {
        let mapped_lan: IpAddr = "::ffff:192.168.1.5".parse().unwrap();
        let mapped_pub: IpAddr = "::ffff:8.8.8.8".parse().unwrap();
        assert!(is_private_or_loopback(mapped_lan));
        assert!(!is_private_or_loopback(mapped_pub));
    }

    #[cfg(target_os = "windows")]
    #[test]
    fn dpapi_roundtrip_works() {
        let secret = b"solenne-test-private-key-material";
        let wrapped = dpapi_protect_bytes(secret).expect("dpapi protect");
        assert!(wrapped.starts_with(DPAPI_MAGIC));
        assert_ne!(wrapped, secret);
        let plain = dpapi_unprotect_bytes(&wrapped).expect("dpapi unprotect");
        assert_eq!(plain, secret);
    }
}
