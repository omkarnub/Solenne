use rand::Rng;
use rcgen::{CertificateParams, DnType, KeyPair};
use rustls_pki_types::{CertificateDer, PrivateKeyDer, PrivatePkcs8KeyDer};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs;
use std::net::IpAddr;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::{Duration, Instant};

#[derive(Debug, Serialize, Deserialize, Default)]
struct TokenStore {
    tokens: HashMap<String, String>, // token -> device_name
}

pub struct SecurityState {
    data_dir: PathBuf,
    pub cert_fp: String,
    tokens: HashMap<String, String>,
    active_code: Option<(String, Instant)>,
    failed_attempts: u32,
    locked_until: Option<Instant>,
}

impl SecurityState {
    pub fn data_dir() -> PathBuf {
        let base = std::env::var_os("LOCALAPPDATA")
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("."));
        base.join("Solenne")
    }

    pub fn load_or_init() -> Result<(Self, Arc<rustls::ServerConfig>), Box<dyn std::error::Error>> {
        let _ = rustls::crypto::ring::default_provider().install_default();
        let dir = Self::data_dir();
        fs::create_dir_all(&dir)?;

        let cert_path = dir.join("server.der");
        let key_path = dir.join("server.key.der");

        let (cert_der_bytes, key_der_bytes) = if cert_path.exists() && key_path.exists() {
            (fs::read(&cert_path)?, fs::read(&key_path)?)
        } else {
            let mut params = CertificateParams::new(vec![
                "solenne.local".to_string(),
                "localhost".to_string(),
            ])?;
            params.distinguished_name.push(DnType::CommonName, "Solenne PC");
            let key_pair = KeyPair::generate()?;
            let cert = params.self_signed(&key_pair)?;
            let cert_bytes = cert.der().to_vec();
            let key_bytes = key_pair.serialize_der();
            fs::write(&cert_path, &cert_bytes)?;
            fs::write(&key_path, &key_bytes)?;
            (cert_bytes, key_bytes)
        };

        let mut hasher = Sha256::new();
        hasher.update(&cert_der_bytes);
        let cert_fp = hex::encode(hasher.finalize());

        let cert_der = CertificateDer::from(cert_der_bytes);
        let key_der = PrivateKeyDer::Pkcs8(PrivatePkcs8KeyDer::from(key_der_bytes));

        let tls_config = rustls::ServerConfig::builder()
            .with_no_client_auth()
            .with_single_cert(vec![cert_der], key_der)?;

        let tokens_path = dir.join("tokens.json");
        let store: TokenStore = if tokens_path.exists() {
            let txt = fs::read_to_string(&tokens_path).unwrap_or_default();
            serde_json::from_str(&txt).unwrap_or_default()
        } else {
            TokenStore::default()
        };

        let state = Self {
            data_dir: dir,
            cert_fp,
            tokens: store.tokens,
            active_code: None,
            failed_attempts: 0,
            locked_until: None,
        };

        Ok((state, Arc::new(tls_config)))
    }

    pub fn generate_pairing_code(&mut self) -> String {
        let code: u32 = rand::thread_rng().gen_range(100_000..1_000_000);
        let code_str = code.to_string();
        self.active_code = Some((code_str.clone(), Instant::now() + Duration::from_secs(120)));
        self.failed_attempts = 0;
        self.locked_until = None;
        code_str
    }

    pub fn verify_pairing_code(&mut self, code: &str, device_name: &str) -> Result<String, &'static str> {
        if let Some(until) = self.locked_until {
            if Instant::now() < until {
                return Err("Too many attempts. Wait 30 seconds.");
            }
            self.locked_until = None;
            self.failed_attempts = 0;
        }

        let Some((expected, expires_at)) = &self.active_code else {
            return Err("No active pairing code. Type 'pair' on PC.");
        };

        if Instant::now() > *expires_at {
            self.active_code = None;
            return Err("Pairing code expired. Type 'pair' on PC.");
        }

        if code.trim() != expected {
            self.failed_attempts += 1;
            if self.failed_attempts >= 5 {
                self.locked_until = Some(Instant::now() + Duration::from_secs(30));
            }
            return Err("Invalid pairing code.");
        }

        self.active_code = None;
        let mut raw = [0u8; 32];
        rand::thread_rng().fill(&mut raw);
        let token = hex::encode(raw);
        self.tokens.insert(token.clone(), device_name.to_string());
        self.save_tokens();
        Ok(token)
    }

    pub fn is_valid_token(&self, token: &str) -> bool {
        self.tokens.contains_key(token)
    }

    fn save_tokens(&self) {
        let store = TokenStore {
            tokens: self.tokens.clone(),
        };
        if let Ok(json) = serde_json::to_string_pretty(&store) {
            let _ = fs::write(self.data_dir.join("tokens.json"), json);
        }
    }
}

pub fn is_private_or_loopback(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => v4.is_loopback() || v4.is_private() || v4.is_link_local(),
        IpAddr::V6(v6) => v6.is_loopback() || v6.is_unicast_link_local(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::Ipv4Addr;

    #[test]
    fn rejects_public_ip() {
        assert!(!is_private_or_loopback(IpAddr::V4(Ipv4Addr::new(8, 8, 8, 8))));
        assert!(is_private_or_loopback(IpAddr::V4(Ipv4Addr::new(192, 168, 1, 20))));
        assert!(is_private_or_loopback(IpAddr::V4(Ipv4Addr::new(127, 0, 0, 1))));
    }
}