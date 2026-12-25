# Solenne — Architecture Map (Recon Baseline)

> Branch: `audit/pre-release` | Base commit: `db551f9`
> Note: This document reflects code inspected directly during Section 1 Recon. Areas marked for deep audit will be expanded after Swarm Agents A–F finish.

## 1. System Overview

Solenne is a phone companion for a Windows PC consisting of three applications and one shared asset library:

| Component | Path | Stack | Role |
|---|---|---|---|
| **Solenne Android** | `android/` | Kotlin 2.0.21, Jetpack Compose, OkHttp 4.12.0, DataStore 1.1.1, WebKit 1.12.1 (`minSdk 29`, `targetSdk 34`, `arm64-v8a`) | Connects over `wss://<ip>:9443` (Wi-Fi or USB `adb reverse`), displays synced media, lyrics, animated artwork, PC stats, touch deck, and live HTML/JS clock faces. |
| **Solenne PC** | `pc/` | Rust (2021), Tauri v2, Tokio, `tokio-rustls` (ring), `tokio-tungstenite`, `rcgen`, `mdns-sd`, `ureq`, `lofty`, `windows` 0.62 | Runs TLS WebSocket server (`0.0.0.0:9443`), mDNS (`_solenne._tcp.local.`), local Face Studio bridge (`127.0.0.1:9444`), OBS WebSocket v5 client (`ws://127.0.0.1:4455`), system tray daemon, Windows GSMTC/Audio/Telemetry/Deck controller, NSIS updater. |
| **Solenne PC Frontend** | `pc/frontend/` (staged to `pc/frontend-dist/`) | Vanilla HTML/CSS/JS calling Tauri IPC (`withGlobalTauri: true`) | Configuration UI, Deck Studio, Faces gallery, pairing modal/QR, update UI, logs viewer. |
| **Standalone Face Studio** | `face-studio/` | Pure Rust `std::net::TcpListener` (`127.0.0.1:0`) + web assets | Launches Edge/Chrome `--app=http://127.0.0.1:<port>/index.html`, serves static assets & `/custom-fonts/`, exposes `/api/custom-fonts` GET/POST, talks to PC bridge (`127.0.0.1:9444`) using `SOLENNE_BRIDGE_TOKEN`. |
| **Shared Faces Core** | `faces-core/` | HTML/CSS/JS + fonts + 41 HTML live scenes + Three.js vendor | Single source of truth synced into `pc/frontend/face-studio/` and `android/app/src/main/assets/face-viewer/` via `scripts/sync-faces.mjs`. |
| **Protocol Spec** | `protocol/v1.md` | Markdown | Out of date relative to `pc/src/protocol.rs` (only documents basic media/volume/ping; omits `deck_sync`, `audio_mixer`, `system_stats`, `windows_list`, `clipboard_sync`, `notification_feed`, `local_lyrics`, `faces_deck_*`, `top_processes`, `auto_context_state`, `device_status`). |

## 2. Data Flow Diagram

```mermaid
flowchart LR
    subgraph LAN["Local Wi-Fi / USB Loopback"]
        Phone["Android App<br/>(SolenneClient + Compose + WebViews)"]
    end

    subgraph PC["Windows PC (Current User)"]
        WSS["TLS WebSocket Server<br/>0.0.0.0:9443 (rustls, self-signed)"]
        MDNS["mDNS Advertiser<br/>_solenne._tcp.local."]
        TauriCore["Solenne PC Core<br/>(media, audio, telemetry, deck_studio, updater)"]
        TauriUI["Tauri WebView2 UI<br/>(main, optional face-studio)<br/>csp: null, withGlobalTauri: true"]
        Bridge["HTTP Bridge<br/>127.0.0.1:9444<br/>(X-Solenne-Token)"]
        FS["Standalone Face Studio<br/>127.0.0.1:0 HTTP<br/>(Edge/Chrome --app)"]
        OBS["OBS Studio WebSocket v5<br/>ws://127.0.0.1:4455"]
        Disk["%LOCALAPPDATA%\\Solenne<br/>server.der, server.key.der, tokens.json,<br/>pc_settings.json, custom_faces.json, faces_deck.json"]
        Fonts["%APPDATA%\\Solenne\\custom_fonts"]
    end

    subgraph Ext["External Internet Services"]
        GH["GitHub API & Releases<br/>(PC Updater)"]
        Weather["Open-Meteo, ipwho.is, ipapi.co<br/>(PC Weather)"]
        MediaExt["iTunes, Apple Music, Deezer, YTM,<br/>Lyrics Providers, SponsorBlock<br/>(Android — to be inventoried by Agent D)"]
    end

    Phone -- "mDNS discovery + TCP /24 scan :9443" --> MDNS
    Phone <-- "WSS :9443 JSON (token or 6-digit code)" --> WSS
    WSS <--> TauriCore
    TauriUI <-- "Tauri IPC (~56 commands)" --> TauriCore
    FS <-- "HTTP + X-Solenne-Token" --> Bridge
    Bridge <--> TauriCore
    FS <--> Fonts
    TauriCore <--> Disk
    TauriCore <-- "WS no-auth" --> OBS
    TauriCore -- "HTTPS" --> GH
    TauriCore -- "HTTPS" --> Weather
    Phone -- "HTTPS (to audit)" --> MediaExt
```

## 3. Entry Points & Exposure Surfaces

### PC (`pc/`)
- **Network listeners:**
  - `0.0.0.0:9443` — TLS WebSocket server (`pc/src/server.rs`). Accepts private/loopback IPv4/IPv6 peers (`is_private_or_loopback`). No client TLS cert auth; app-layer pairing code / bearer token.
  - `127.0.0.1:9444` — Local HTTP bridge (`pc/src/main.rs`) authenticated by `X-Solenne-Token` (32 random bytes hex from `OsRng`), Origin-checked if `Origin` header present.
  - mDNS UDP 5353 multicast advertisement `_solenne._tcp.local.` exposing hostname (`COMPUTERNAME`), port `9443`, and 16-hex-char cert fingerprint prefix (`fp`).
- **Outbound connections:**
  - `ws://127.0.0.1:4455` (OBS WebSocket v5, unauthenticated only).
  - `https://api.github.com/repos/omkarnub/Solenne/releases/...` and `https://github.com/omkarnub/Solenne/releases/download/...` (updater).
  - `https://geocoding-api.open-meteo.com`, `https://api.open-meteo.com`, `https://ipwho.is/`, `https://ipapi.co/json/` (weather).
  - Arbitrary `http://`/`https://` webhook URLs configured in deck buttons (`run_custom_webhook`).
- **IPC (`pc/src/main.rs`, `pc/capabilities/default.json`):**
  - 56+ Tauri commands exposed to both `main` and `face-studio` windows; `withGlobalTauri: true`, `csp: null`.
  - Notable privileged commands: `download_and_install_pc_update`, `open_external_url`, `execute_deck_action`, `deck_test_tile`, `update_pc_settings`, `import_settings_json`, `allow_firewall_port` (triggers UAC `netsh`), `bridge_usb_now` (`adb reverse`), `push_faces_to_phone`, `save_custom_face`.
- **OS Execution Surfaces:**
  - `cmd /C` via `raw_arg` (`pc_settings::run_custom_command`), `powershell.exe` (firewall UAC prompt, dark mode toggle, plus check `deck_controls.rs`/`system_telemetry.rs`/`apps.rs`), `ShellExecuteW`, `explorer.exe`, `rundll32.exe`, `shutdown`, `reg`, `netsh`, `adb`.
- **Local Storage:**
  - `%LOCALAPPDATA%\Solenne\server.der`, `server.key.der` (TLS private key — plaintext, default ACLs).
  - `%LOCALAPPDATA%\Solenne\tokens.json` (pairing bearer tokens — plaintext, default ACLs).
  - `%LOCALAPPDATA%\Solenne\pc_settings.json` (settings, deck profiles including `custom_command` and `custom_webhook` targets).
  - `%LOCALAPPDATA%\Solenne\custom_faces.json`, `faces_deck.json`.
  - `%APPDATA%\Solenne\custom_fonts\*.{ttf,otf}`.
  - `%TEMP%\Solenne-Update-<ver>.{exe,msi}` (updater download).
  - Registry `HKCU\Software\Microsoft\Windows\CurrentVersion\Run\Solenne` (autostart).

### Standalone Face Studio (`face-studio/`)
- **Network listener:** `127.0.0.1:0` plain HTTP (`face-studio/src/main.rs`).
- **Routes:** `GET /api/custom-fonts`, `POST /api/custom-fonts` (uploads `.ttf`/`.otf` up to 15 MB, NO token auth!), `GET /custom-fonts/*`, static files from `assets/`.
- **Env var secret:** `SOLENNE_BRIDGE_TOKEN` injected inline into `<head>` of `index.html` (`window.__SOLENNE_BRIDGE_TOKEN__`).

### Android (`android/`)
- **Manifest (`AndroidManifest.xml`):**
  - Permissions: `INTERNET`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `ACCESS_NETWORK_STATE`.
  - `allowBackup="false"`, single exported `MainActivity` (`MAIN`/`LAUNCHER`), `sensorLandscape`. No explicit `networkSecurityConfig` yet.
- **Storage:**
  - DataStore `solenne_auth` (`AuthStore.kt`): `host`, `token`, `cert_fp` in plaintext.
  - SharedPreferences `solenne_weather_cache`, `solenne_faces_prefs` (plus `SettingsStore.kt` to audit).
  - `context.filesDir/faces_deck.json`, `faces_assets/*.txt`, `custom_fonts/*`.
- **WebViews:**
  - `SolenneFacesViewer.kt`: loads `https://appassets.androidplatform.net/assets/face-viewer/viewer.html` via `WebViewAssetLoader`, serves `/custom-fonts/`, `javaScriptEnabled = true`, `domStorageEnabled = true`, injects face JSON and live data via `evaluateJavascript`.
  - `SolenneKineticLyrics.kt`: to be deeply audited by Agent A (reported to attach a JS interface).

## 4. Sensitive Data Inventory (High-Level; full details in `audit/DATA_INVENTORY.md`)
- Pairing bearer tokens (64-hex random) — grants full control of PC deck, media, volume, windows, clipboard, numpad.
- PC TLS private key (`server.key.der`).
- Face Studio loopback bridge token (`SOLENNE_BRIDGE_TOKEN`).
- PC clipboard history (opt-in `clipboard_sync_enabled`, default `false`).
- Currently playing track metadata, source app, artwork, local lyrics.
- Open PC window titles & process names (`WindowsList`), PC log messages (`NotificationFeed`), resource/process names (`TopProcesses`).
- Location / city (IP geolocation via `ipwho.is`/`ipapi.co` when `weather_city` is blank).
- Paired phone name (`Build.MODEL`), IP address, battery state.
- Android release signing keystore (`android/solenne-release.jks`, `android/keystore.properties` — untracked locally, gitignored; history scan pending Agent F).

## 5. Trust Boundaries
1. **LAN / Wi-Fi <-> PC WSS Server (`:9443`)**: Untrusted LAN hosts can connect, send arbitrary TLS/WS frames, spoof mDNS, attempt MITM during pairing, or brute-force pairing codes.
2. **Paired Phone <-> PC Core**: Authenticated device is semi-trusted; must NOT execute arbitrary shell commands supplied by phone, must NOT bypass PC confirmation/power gates, and must lose access immediately on revocation.
3. **External Web / Untrusted Strings <-> PC Tauri WebView2 / Face Studio Browser / Android WebViews**: Track titles, artist names, lyrics, device names, window titles, clipboard entries, process names, weather strings, imported face HTML/JSON/fonts are untrusted inputs rendered in privileged WebViews.
4. **Remote Release Infrastructure <-> PC Updater**: Downloaded binaries run as current user with full desktop privileges.
5. **Local Processes / Browsers <-> Localhost HTTP (`:9444`, Face Studio `:0`) & Files (`%LOCALAPPDATA%\Solenne`, `%TEMP%`)**: Other local users or browser tabs (DNS rebinding / CSRF / origin tricks) may probe localhost ports or tamper with predictable `%TEMP%` paths.
6. **External Media/Lyrics/Weather/OBS Endpoints <-> App Parsers**: Third-party JSON/XML/LRC/video/image responses must be treated as hostile (size caps, HTTPS, strict parsing).

## 6. Baseline Build & Test Status (Pre-Fix)
- `git branch`: created `audit/pre-release` from `main` (`db551f9`). Uncommitted BOM-only diffs exist in `pc/build-release.ps1` and `pc/stage-frontend.ps1` (left untouched).
- `pc/` `cargo test`: **PASS** (19 passed, 0 failed).
- `pc/` `cargo clippy --all-targets --all-features`: **PASS** (0 warnings with default lints; pedantic run pending Agent F).
- `face-studio/` `cargo check --all-targets` & `cargo clippy --all-targets --all-features`: **PASS** (0 warnings with default lints).
- `scripts/sync-faces.mjs --check`: **PASS**.
- `android/` `.\gradlew.bat test lint --no-daemon`: **FAIL** (`lintDebug`: 1 error, 25 warnings; 4 Kotlin compiler warnings in `SolenneLyricsView.kt` and `SolennePosterTypographyStages.kt`; **0 unit tests exist** (`NO-SOURCE`)). See `android/app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt`.
- Missing optional tools on host: `adb`, `gitleaks`, `semgrep`, `cargo-audit`, `cargo-deny`, `cargo-fuzz`, `detekt`, `rg`.
