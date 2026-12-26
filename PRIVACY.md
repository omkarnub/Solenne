# Privacy Policy

**Effective Date:** December 26, 2026  
**Last Updated:** December 26, 2026  
**Developer:** Omkar Singh  
**Repository:** [https://github.com/omkarnub/Solenne](https://github.com/omkarnub/Solenne)

Solenne (the **Windows PC companion**, **Android app**, **Face Studio**, and shared face library) is designed as a **local-first** desk companion. We do **not** run developer-operated cloud servers, do **not** require user accounts, do **not** display ads, and do **not** sell, rent, or collect your personal data.

---

## 1. Summary

- **No accounts or sign-in:** Solenne does not ask for your name, email address, phone number, or password.
- **No developer telemetry or analytics:** We do not include analytics SDKs, crash-reporting trackers, or advertising identifiers.
- **Local-only PC ↔ Phone sync:** Communication between your Android phone and Windows PC occurs directly over your local Wi-Fi network (via mDNS discovery) or over USB (via ADB reverse port forwarding), encrypted with TLS (`wss://:9443`) and SHA-256 certificate fingerprint pinning.
- **Optional external lookups:** Certain optional features (weather, synced lyrics, artwork/music video metadata, SponsorBlock offsets, and app update checks) contact third-party public APIs directly from your device when enabled or triggered.

---

## 2. Information Processed Locally on Your Devices

All core Solenne data stays strictly on your own devices:

### Windows PC Companion (`solenne-pc.exe`)
- **Media & Playback State:** Current track title, artist, album, playback status, timeline position, and album art obtained from Windows Media Control (SMTC) to display on your paired phone.
- **System Telemetry & Controls:** Live CPU, RAM, GPU, VRAM, network, and disk statistics; master volume and brightness levels; optional OBS Studio state; and app-launcher status for your Deck Studio buttons.
- **Clipboard (on explicit user action):** Native Win32 clipboard access used only when you trigger clipboard sync or related deck actions.
- **Deck & Face Configuration:** Touch deck layouts, macros, profiles, hotkeys, themes, custom fonts, and custom faces created in Deck Studio or Face Studio.
- **Pairing & Security Data:** A locally generated TLS certificate and private key (protected via Windows DPAPI and current-user file ACLs), plus SHA-256 hashes of paired device bearer tokens (with 90-day expiry and rotation). Raw device tokens are not stored in plaintext on the PC.
- **Local Lyrics Indexing:** If you enable local `.lrc` sidecar/folder indexing, Solenne reads only the folders you configure locally on your PC.

### Android App
- **Paired Connection Details:** Host address, port, TLS certificate fingerprint, and paired bearer token. Credentials are stored in Android DataStore encrypted with an Android Keystore AES-256-GCM key.
- **App Preferences & Assets:** Selected clock face, layout, theme, brightness/dimming preferences, custom fonts, and cached artwork/lyrics stored privately inside the app sandbox (`android:allowBackup="false"`).
- **Backup Disabled:** Android automatic cloud backup and device-to-device data extraction are disabled for app secrets and pairing data (`allowBackup="false"`).

---

## 3. Permissions Used & Why

### Android Permissions
| Permission | Purpose |
| :--- | :--- |
| `INTERNET` | Direct encrypted WebSocket (`wss://`) connection to your Windows PC and optional third-party lookups (weather, lyrics, artwork, updates). |
| `ACCESS_WIFI_STATE` / `ACCESS_NETWORK_STATE` | Detecting local Wi-Fi connectivity and network changes to connect to your paired PC. |
| `CHANGE_WIFI_MULTICAST_STATE` | Discovering your Solenne PC on the local network via mDNS. |
| `CAMERA` *(optional)* | Scanning the pairing QR code displayed by your Windows PC. Camera frames are processed locally on-device to decode the pairing URI and are never stored, recorded, or transmitted. |
| `SYSTEM_ALERT_WINDOW` *(optional)* | Automatically bringing Solenne Dock Mode forward on supported triggers when enabled by the user. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` *(optional)* | Keeping the local desk-dock connection and auto-start listener reliable while docked. |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Running `SolenneAutoStartService` to detect local Wi-Fi PC availability and charger events so Dock Mode can launch automatically. |
| `POST_NOTIFICATIONS` | Showing the required foreground service notification and update/connection notices. |
| `WAKE_LOCK` | Keeping the screen awake while actively in Dock Mode. |
| `RECEIVE_BOOT_COMPLETED` | Restarting the optional auto-start listener after reboot or app update if enabled. |
| `REQUEST_INSTALL_PACKAGES` | Allowing you to install downloaded Solenne APK updates from GitHub Releases when you choose to update. |

### Windows PC Capabilities
- **Local Network & Firewall:** Listens for encrypted TLS WebSocket connections from paired devices on your local network (default port `9443`).
- **Auto-USB (ADB Bridge):** When connected via USB with USB debugging enabled, uses bundled minimal ADB locally to reverse-forward the encrypted connection over USB.
- **Global Hotkeys & Launchers:** Registers hotkeys via Win32 `GetMessageW` and launches apps/commands configured on the PC. Remote execution of custom commands and power actions requires explicit PC-side approval (`deck_allow_remote_commands` defaults to `false`).

---

## 4. Optional Third-Party Network Services

Because Solenne has no central backend server, your device connects directly to third-party services **only** for the optional features below. Each service handles requests under its own privacy policy.

### Weather & Approximate Location (Optional)
If the weather card/shader is enabled:
- **IP-based location lookup (only when no city is set manually):** `ipapi.co` or `ipwho.is` may be queried to estimate your approximate city/coordinates from your IP address.
- **Geocoding & weather forecast:** `geocoding-api.open-meteo.com` and `api.open-meteo.com` are queried with the selected city or coordinates to retrieve weather data.

### Synced Lyrics, Metadata & Artwork (Optional)
When music playback is active and online lyrics/artwork fetching is enabled, the **track title, artist, album, and duration** (no audio recordings and no personal identifiers) may be queried from one or more of the following services:
- **Lyrics providers:** `lrclib.net`, `api-lyrics.simpmusic.org`, `lyrics.kugou.com` / `krcs.kugou.com`, `p1.petitlyrics.com`, and LyricsPlus endpoints (`lyricsplus.atomix.one`, `lyricsplus.binimum.org`, `lyricsplus.prjktla.workers.dev`, `lyrics-plus-backend.vercel.app`, `lyricsplus-seven.vercel.app`).
- **Artwork & track metadata:** `itunes.apple.com`, `amp-api.music.apple.com`, `music.apple.com`, `api.deezer.com`.
- **Music Video (MV) playback & SponsorBlock (optional):** `www.youtube.com`, `www.youtube-nocookie.com`, `music.youtube.com`, and `sponsor.ajay.app` (for intro/skit/outro offset sync using the video ID).

### App Updates (Optional / Manual)
- Update checks query `api.github.com` and download release artifacts from `github.com`, `objects.githubusercontent.com`, or `release-assets.githubusercontent.com`.
- The PC updater verifies `SHA256SUMS.txt` and its detached Ed25519 signature (`SHA256SUMS.txt.sig`) against the embedded public key before applying an update, and refuses downgrades or non-HTTPS/non-GitHub redirects.
- Microsoft Store installations receive updates directly through the Microsoft Store.

---

## 5. Security

Solenne enforces the following security measures to protect your local data:
- **Transport Encryption:** Local TLS WebSocket (`wss://:9443`) with SHA-256 certificate fingerprint pinning on Android.
- **Authenticated Pairing:** QR pairing (v2) embeds a 64-hex SHA-256 certificate fingerprint and a single-use 128-bit secret; manual 6-digit pairing binds a Short Authentication String (SAS) to the TLS certificate and nonce and requires explicit PC approval.
- **Credential Protection:** Android Keystore AES-256-GCM encryption for bearer tokens; Windows DPAPI protection for the PC TLS private key and hashed token storage with expiry/rotation.
- **Cleartext Blocked:** Android enforces `usesCleartextTraffic="false"`.

For more details or to report a security issue privately, see [`SECURITY.md`](SECURITY.md).

---

## 6. Data Retention & Deletion

Because Solenne stores data solely on your devices and does not maintain cloud accounts or remote databases:
- **Unpair / Revoke:** You can unpair devices at any time from the PC companion or Android app settings, which revokes the stored device token.
- **Clear Data / Uninstall:** Clearing app storage or uninstalling Solenne from Android and/or Windows removes local settings, tokens, cached artwork/lyrics, and certificates stored by the app.
- **Local Files You Created:** Custom `.lrc` files, fonts, or exported faces placed in your own folders remain untouched unless you delete them manually.

---

## 7. Children's Privacy

Solenne is a general-purpose desktop utility and does not knowingly collect personal information from children or any other users.

---

## 8. Changes to This Policy

If Solenne adds features that change how data is processed locally or which optional third-party services are contacted, this document will be updated in the repository with a new "Last Updated" date.

---

## 9. Contact

If you have questions about this Privacy Policy, please open an issue on the [Solenne GitHub repository](https://github.com/omkarnub/Solenne/issues) or report security concerns privately via [GitHub Security Advisories](https://github.com/omkarnub/Solenne/security/advisories/new).
