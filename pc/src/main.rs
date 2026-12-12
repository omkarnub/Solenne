mod media;
mod protocol;
mod security;
mod server;

use media::{run_media_loop, MediaSnapshot};
use protocol::ServerMessage;
use security::SecurityState;
use server::{run_ws_server, start_mdns};
use std::sync::Arc;
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::sync::{broadcast, mpsc, Mutex, RwLock};

#[tokio::main(flavor = "current_thread")]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    println!("=== Solenne PC v0.1 ===");

    let (sec_state, tls_config) = SecurityState::load_or_init()?;
    println!("[TLS] Cert Fingerprint: {}", sec_state.cert_fp);

    let _mdns = start_mdns(&sec_state.cert_fp);
    let security = Arc::new(Mutex::new(sec_state));
    let snapshot = Arc::new(RwLock::new(MediaSnapshot::default()));

    let (media_tx, mut media_rx) = mpsc::unbounded_channel::<ServerMessage>();
    let (broadcast_tx, _) = broadcast::channel::<ServerMessage>(64);

    let bcast_clone = broadcast_tx.clone();
    tokio::spawn(async move {
        while let Some(msg) = media_rx.recv().await {
            let _ = bcast_clone.send(msg);
        }
    });

    let snap_media = snapshot.clone();
    tokio::spawn(async move {
        if let Err(e) = run_media_loop(media_tx, snap_media).await {
            eprintln!("[Media] Loop error: {e}");
        }
    });

    let sec_srv = security.clone();
    let snap_srv = snapshot.clone();
    tokio::spawn(async move {
        if let Err(e) = run_ws_server(tls_config, sec_srv, snap_srv, broadcast_tx).await {
            eprintln!("[Server] Fatal error: {e}");
        }
    });

    println!("Type 'pair' and press Enter to generate a 6-digit pairing code (Ctrl+C to exit).");

    let mut stdin = BufReader::new(tokio::io::stdin()).lines();
    loop {
        tokio::select! {
            Ok(Some(line)) = stdin.next_line() => {
                if line.trim().eq_ignore_ascii_case("pair") {
                    let code = security.lock().await.generate_pairing_code();
                    println!("\n>>> PAIRING CODE (valid 2 min): {code} <<<\n");
                }
            }
            _ = tokio::signal::ctrl_c() => {
                println!("Shutting down...");
                break;
            }
        }
    }

    Ok(())
}