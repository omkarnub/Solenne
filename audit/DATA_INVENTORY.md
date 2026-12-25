# Solenne Data Privacy & Outbound Data Inventory

> **Auditor:** Agent D (Data Privacy Auditor) | **Branch:** `audit/pre-release` | **Mode:** Read-only code audit (no secret values included).
> **Status Tags:** `CONFIRMED` (verified in source) · `SUSPECTED` (depends on external service or runtime OS behavior not verifiable from repo alone).

## Executive Summary

Core PC↔Phone communication runs over self-signed TLS WebSocket (`wss://<lan-ip>:9443`) with certificate pinning and random bearer tokens (`SolenneClient.kt:701-741`, `pc/src/security.rs:107-218`, `pc/src/server.rs:86-306`). Neither Android nor PC embeds analytics, ad SDKs, or crash-reporting crates (`android/app/build.gradle.kts:102-112`, `pc/Cargo.toml:9-48`).

Key privacy flaws found:
1. **Unconsented automatic media-listening disclosure to 10+ third-party APIs** on track change (`SolenneClient.kt:919-922`, `MainActivity.kt:3199-3230`): LyricsPlus (5 mirrors), SimpMusic, LRCLIB, KuGou, PetitLyrics, iTunes, Deezer, Apple Music Catalog (scraped developer JWT), YouTube Music / YouTube InnerTube & HTML search, YouTube player/CDN (`visitorData`), SponsorBlock, and `youtube-nocookie.com` (3rd-party cookies enabled). Lyrics, SponsorBlock, and MV lookup have no opt-out toggle.
2. **Automatic IP geolocation at PC startup without consent** (`pc/src/main.rs:3038`, `pc/src/weather.rs:126-180`): when `weather_city` is blank (default `""`), queries `https://ipwho.is/` (fallback `https://ipapi.co/json/`) and sends 4-decimal coordinates (~11 m) to `https://api.open-meteo.com/v1/forecast`.
3. **6-digit pairing code leaked into `logs` and broadcast to connected phones** via `notification_feed` (`pc/src/main.rs:3281,2971-2995`).
4. **`share_song_info = false` bypass on reconnect/lag** (`pc/src/server.rs:625-630,684-686`, `pc/src/main.rs:3363-3389`): `send_initial_snapshot` sends cached `track`, `thumb`, and `local_lyrics` regardless of `share_song_info`, and `playback` is never gated.
5. **Sensitive PC data over-exposed to paired phones**: open window titles/executables/icons every ~5 s, raw Deck `target`/`steps` (potentially holding webhook URLs/API keys/shell commands/paths) cloned verbatim into `deck_sync`, and raw `logs` in `notification_feed`.
6. **Incomplete deletion/unpair paths**: Android `Clear Cache` only wipes `solenne_mv` and `lyrics_cache`; Android `unpair()` does not call `unpair_self` on PC; PC `delete_custom_face` does not remove deleted faces from `faces_deck.json`; clipboard sync ignores Windows password-manager exclusion formats.

---

## 1. Personal / Sensitive Data Matrix

| Data Element | Classification | Source | Collected By | Synced Over Wire? | Stored At | Purpose | Default Consent / Toggle | Exact `file:line` |
|---|---|---|---|---|---|---|---|---|
| **Pairing token** (32-byte random hex) | Credential / Auth Secret | PC CSPRNG | PC `SecurityState` → Android `AuthStore` | Yes (`pair_ok`/`auth` over `wss://`) | PC: `%LOCALAPPDATA%\Solenne\tokens.json`; Android: DataStore `solenne_auth` | Authenticate paired phone | User initiates pairing | `pc/src/security.rs:142,210-217`; `AuthStore.kt:9-36`; `SolenneClient.kt:799-815` |
| **TLS server private key & cert** | Crypto Key / Device ID | PC `rcgen` self-signed cert | PC `SecurityState` | Cert only (TLS + `hello.cert_fp` + mDNS `fp`) | PC: `%LOCALAPPDATA%\Solenne\server.der`, `server.key.der`; Android: `solenne_auth` (`cert_fp`) | Transport encryption & pinning | Automatic on first launch | `pc/src/security.rs:110-135`; `pc/src/server.rs:53-62,188-196`; `AuthStore.kt:18-35` |
| **6-digit pairing code** | Ephemeral Auth Secret | PC CSPRNG (120 s TTL) | PC `SecurityState` | Yes (`pair_verify`; QR SVG; **leaked in `notification_feed` on hotkey path**) | RAM (`active_code`); **`logs` vec on hotkey path** | One-time device pairing | User initiates pairing | `pc/src/security.rs:163-171`; `pc/src/main.rs:503-513,3281,2971-2995` |
| **Android device model (`device_name`)** | Device Identifier | `Build.MODEL` | Android → PC | Yes (`pair_verify`) | PC: `tokens.json` + `logs` on rename | Label paired phone | No disclosure/edit prompt before pairing | `SolenneClient.kt:793-795`; `pc/src/security.rs:66,214`; `pc/src/main.rs:922` |
| **PC hostname (`COMPUTERNAME`)** | Device Identifier | Windows env | PC `server.rs`, `main.rs` | Yes (`hello.server_name`, mDNS) | Broadcast on LAN via mDNS | Discovery & UI display | Automatic on startup | `pc/src/server.rs:51-69,189`; `pc/src/main.rs:687` |
| **LAN IP addresses** | Network Identifier | Adapters / socket `peer` | PC & Android | Yes (QR, PC GUI, saved `host`) | Android: `solenne_auth`; PC: RAM + stderr | Connection & pairing | Automatic | `pc/src/main.rs:481-492`; `pc/src/server.rs:103,108,157,204,587`; `AuthStore.kt:16,32` |
| **Currently playing media** (`title`, `artist`, `album`, `duration_ms`, `source`, `position_ms`, art) | Behavioral / Media Consumption | Windows GSMTC + window titles | PC `media.rs` → Android → **3rd-party APIs** | Yes (`wss://` + **HTTPS to 3rd parties**) | PC: RAM + stdout `println!`; Android: `solenne_artwork`, `solenne_animated_art`, `lyrics_cache`, `solenne_mv` | Now playing, lyrics, artwork, MV | PC `share_song_info` default `true` (**bypassed on snapshot**); **no toggle for lyrics/SponsorBlock/MV** | `pc/src/media.rs:550-559,700-725,778`; `SolenneClient.kt:300-301,919-922`; `pc/src/main.rs:3363-3389` |
| **Local music library metadata & lyrics** | Personal Content | User `music_folders` (default `%USERPROFILE%\Music`) | PC `local_lyrics.rs` | Yes (`local_lyrics` over `wss://`) | PC: RAM index | Offline lyrics | Default scans `%USERPROFILE%\Music` on startup | `pc/src/local_lyrics.rs:7-9,37-49,215-261`; `pc/src/pc_settings.rs:378-386` |
| **User-imported lyrics & offsets** | Personal Content | Android file picker | Android `LyricsProvider` | No | `filesDir/lyrics_cache/`, `filesDir/track_lyrics_offsets.json` | Offline lyrics & sync offset | Explicit user action | `LyricsProvider.kt:296-326,455-575,1270-1325` |
| **PC Clipboard text** (last 8 × 600 chars) | Highly Sensitive | Win32 `CF_UNICODETEXT` | PC `system_telemetry.rs` (~5 s poll) | Yes (`clipboard_sync` / `clipboard_set`) | RAM only on both ends | 2-way clipboard sync | **Opt-in** (`false` default), ignores password-manager exclusion formats | `pc/src/pc_settings.rs:203,406`; `pc/src/system_telemetry.rs:884-979`; `pc/src/main.rs:2930-2968` |
| **Open Windows list** (up to 24 visible windows: `hwnd`, `title`, `process`, icon) | Sensitive Activity | Win32 `EnumWindows` | PC `system_telemetry.rs` (~5 s poll) | Yes (`windows_list`) | RAM only | Window switcher | **Always on while connected**; no toggle | `pc/src/system_telemetry.rs:559-610`; `pc/src/main.rs:2930-2957` |
| **Foreground window/process** | Behavioral / Activity | Win32 `GetForegroundWindow` (250 ms) | PC `auto_context.rs` | Partial (`auto_context_state`) | PC RAM (rules in `auto_context.json`) | Auto-switch profile | `enabled` default `true` | `pc/src/auto_context.rs:42-48,60-73,95-100`; `pc/src/main.rs:3119-3179` |
| **Installed Windows apps & icons** | Software Inventory | COM `FOLDERID_AppsFolder` | PC `deck_studio/apps.rs` | Only placed Deck buttons | `%LOCALAPPDATA%\Solenne\installed_apps_cache_v2.json` | Deck Studio app picker | Cached on scan | `pc/src/deck_studio/apps.rs:47-49,84-116` |
| **Deck profiles, `target` & macro `steps`** | User Config (Potentially Secret) | PC user input | PC `pc_settings.rs` | Yes — **cloned verbatim in `deck_sync`** | `pc_settings.json` + `export_settings_json`; Android RAM | Remote Deck triggers | Always synced | `pc/src/pc_settings.rs:10-65,451`; `pc/src/deck_studio/mod.rs:101-130` |
| **PC audio sessions** | App Usage | `IAudioSessionManager2` (2 s) | PC `audio.rs` | Yes (`audio_mixer`) | RAM only | Per-app volume mixer | Always on while connected | `pc/src/audio.rs:159-215,503-649` |
| **PC system telemetry & top processes** | System Telemetry / Activity | Win32/WMI/PowerShell/`nvidia-smi`/OBS (2.5 s) | PC `system_telemetry.rs`, `obs_sync.rs` | Yes (`system_stats`, `top_processes`, Faces WebView) | RAM only | PC Stats & Faces widgets | Always on while connected | `pc/src/system_telemetry.rs:176-360`; `pc/src/obs_sync.rs:15-22,109` |
| **PC idle seconds & lock state** | Behavioral / Presence | `GetLastInputInfo` / `OpenInputDesktop` | PC `audio.rs` / `deck_controls.rs` | Yes (`system_toggles`) | RAM only | StandBy dimming | Always on while connected | `pc/src/audio.rs:70-79,630-645` |
| **Mic mute, Night Light, DND, Dark Mode** | Device State | Win32 audio / registry | PC `audio.rs` / `deck_controls.rs` | Yes (`system_toggles`) | RAM only | Toggle sync | Always on while connected | `pc/src/audio.rs:64-79` |
| **Phone battery & charging state** | Device Status | `ACTION_BATTERY_CHANGED` | Android | Yes (`device_status` + Faces WebView) | RAM only | Battery display | Always on while connected | `SolenneClient.kt:640-690`; `pc/src/server.rs:532-550` |
| **Coarse geolocation (IP → city/lat/lon)** | Location (Sensitive) | PC IP via `ipwho.is` / `ipapi.co`, or manual city | PC `weather.rs` | City/temp/forecast to phone; lat/lon to Open-Meteo only | PC RAM; Android `solenne_weather_cache` | Clock/Faces weather | **Automatic on startup (NO consent)** when `weather_city == ""` | `pc/src/main.rs:3038`; `pc/src/weather.rs:5,96-180,200` |
| **PC `logs` (`notification_feed`)** | Operational Logs | `push_log(...)` (max 100) | PC `main.rs` | Yes — **last 15 verbatim** | PC/Android RAM + Faces WebView | Notification widget | Always on while connected | `pc/src/main.rs:274-285,2971-2995` |
| **Scratchpad note** | User Free Text | Android UI | `SettingsStore` | No | DataStore `solenne_settings` | Desk scratchpad | User entry | `SettingsStore.kt:96,202,337,448` |
| **Custom Clock Faces & media** | User Content | Face Studio | PC → Android | Yes (`faces_deck_*`) | PC: `custom_faces.json`, `faces_deck.json`; Android: `filesDir/faces_deck.json`, `faces_assets/` | Live clock faces | User clicks Push (auto-resent on reconnect) | `pc/src/main.rs:2122,2222-2228`; `pc/src/server.rs:691-698` |
| **Custom fonts** (`.ttf`/`.otf`) | User Files | Face Studio / Android picker | Both locally | No | PC: `%APPDATA%\Solenne\custom_fonts\`; Android: `filesDir/custom_fonts/` | Custom typography | User upload | `face-studio/src/main.rs:156-162`; `SolenneKineticLyrics.kt:2601-2690` |
| **YouTube `visitorData` & 3rd-party cookies** | Tracking / Session ID | YouTube | `SolenneKineticLyrics.kt` | Sent back to YouTube | `visitorData`: RAM (6 h); WebView cookies/storage: persistent | InnerTube & embed playback | **Automatic in MV screen; no toggle** | `SolenneKineticLyrics.kt:636,801-873,1874-1882` |

*Note:* `pc/src/main.rs:483` (`sock.connect("8.8.8.8:80")`) is a UDP routing lookup; no packets are transmitted.

---

## 2. Third-Party Outbound Data Sharing Table

### 2A. Android (`com.solenne.app`)

| Caller | Exact Host / URL | Method / Proto | Data Sent | Cap | Retention / Cache | Toggle / Consent | `file:line` |
|---|---|---|---|---|---|---|---|
| `LyricsProvider` (LyricsPlus ×5 mirrors) | `lyricsplus.prjktla.workers.dev`, `lyricsplus.binimum.org`, `lyricsplus.atomix.one`, `lyricsplus-seven.vercel.app`, `lyrics-plus-backend.vercel.app` (`/v2/lyrics/get`) | GET HTTPS | `title`, `artist`, `album`, `duration`, IP, spoofed Chrome UA | None | RAM (40) + `lyrics_cache` (250 files) | **None** | `LyricsProvider.kt:82-88,220-260,567-609,951-963` |
| `LyricsProvider` (SimpMusic) | `https://api-lyrics.simpmusic.org/v1/search`, `/v1/{videoId}` | GET HTTPS | `title`, `artist`, IP, `SimpMusicLyrics/1.0` UA | None | Same `lyrics_cache` | **None** | `LyricsProvider.kt:688-731` |
| `LyricsProvider` (LRCLIB) | `https://lrclib.net/api/get`, `/api/search` | GET HTTPS | `title`, `artist`, `album`, `duration`, IP, `Solenne/2.6` UA w/ repo URL | None | Same `lyrics_cache` | **None** | `LyricsProvider.kt:763-780,953` |
| `LyricsProvider` (KuGou) | `https://krcs.kugou.com/search`, `https://lyrics.kugou.com/download` | GET HTTPS | `artist - title`, `duration` ms, IP | None | Same `lyrics_cache` | **None** | `LyricsProvider.kt:850-870` |
| `LyricsProvider` (PetitLyrics) | `https://p1.petitlyrics.com/api/GetPetitLyricsData.php` | POST HTTPS | `key_title`, `key_artist`, `clientAppId=p1110417`, IP | None | Same `lyrics_cache` | **None** | `LyricsProvider.kt:880-896` |
| `ArtworkProvider` (iTunes IN/US) | `https://itunes.apple.com/search` | GET HTTPS | `title`, primary `artist`, IP | None | `cacheDir/solenne_artwork` (120 files) | `highResArtEnabled` (default `true`) | `ArtworkProvider.kt:28,43,126-152,356-362` |
| `ArtworkProvider` (Deezer) | `https://api.deezer.com/search` | GET HTTPS | `title`, primary `artist`, IP | None | Same `solenne_artwork` | `highResArtEnabled` (default `true`) | `ArtworkProvider.kt:215-221` |
| `ArtworkProvider` (YTM + CDN) | `https://music.youtube.com/youtubei/v1/search?prettyPrint=false` + returned CDN URLs | POST/GET HTTPS | `title`, primary `artist`, IP, Chrome UA | None | Same `solenne_artwork` | `highResArtEnabled` (default `true`) | `ArtworkProvider.kt:270-303,356-362` |
| `AppleMusicArtworkProvider` | `music.apple.com`, `amp-api.music.apple.com/v1/catalog/{storefront}/...` + `editorialVideo` HLS | GET HTTPS (playlist accepts `http://` at `:366`) | `title`, `artist`, `Locale.country`, scraped Apple JWT, IP | JSON: None; MP4: 24 MB | `cacheDir/solenne_animated_art` (30 files / 48 MB) | `animatedArtEnabled` (default `true`) | `AppleMusicArtworkProvider.kt:31-36,91,217-245,365-392` |
| `SponsorBlockProvider` | `music.youtube.com`/`www.youtube.com` InnerTube + `https://sponsor.ajay.app/api/skipSegments` | POST/GET HTTPS | `title`, `artist`, derived `videoId`, IP | None | RAM LRU (120) | **None** | `SponsorBlockProvider.kt:74-145,184-191,305-312,368-373` |
| `SolenneMusicVideoMatcher` | `music.youtube.com`, `www.youtube.com` (InnerTube + HTML search), `sponsor.ajay.app` | POST/GET HTTPS | `title`, `artist`, `videoId`, IP | None | RAM LRU (64 each) | **None** | `SolenneKineticLyrics.kt:128-145,253-263,366-415,569-578` |
| `SolenneOnPhoneVideoDownloader` | `www.youtube.com/sw.js_data`, `embed/dQw4w9WgXcQ`, `youtubei/v1/player`, `googlevideo.com` | GET/POST HTTPS | `videoId`, cached `visitorData`, spoofed client UAs (`VISIONOS`, `ANDROID_VR`, `IOS_PRODUCER`), IP | JSON: None; MP4: 30 MB | `cacheDir/solenne_mv` (4 files / 36 MB / 12 h); `visitorData` RAM 6 h | **None** | `SolenneKineticLyrics.kt:628-712,801-1015` |
| `YouTubeEmbedFallbackPlayer` | `https://www.youtube-nocookie.com/embed/{videoId}` | WebView HTTPS | `videoId`, playback state, IP, 3rd-party cookies | WebView default | Persistent WebView cookies/DOM storage | **None** | `SolenneKineticLyrics.kt:1374-1495,1874-1899` |
| `SolenneFacesViewer` | `https://appassets.androidplatform.net/...` (local only) | Local WebViewAssetLoader | None (`29 ridgeline_dither.html` has static social `href`s) | Local | Local | N/A | `SolenneFacesViewer.kt:337-415` |
| `SolenneClient` | `wss://<lan-ip>:9443` (LAN only) | WSS pinned TLS | Pairing code, token, `Build.MODEL`, battery %, commands | — | `AuthStore`, caches | User pairs | `SolenneClient.kt:666-741,793-801` |

### 2B. PC (`solenne-pc` & `solenne-face-studio`)

| Caller | Exact Host / URL | Method / Proto | Data Sent | Cap | Toggle / Consent | `file:line` |
|---|---|---|---|---|---|---|
| `pc/src/weather.rs` (Geocode) | `https://geocoding-api.open-meteo.com/v1/search` | GET HTTPS | `weather_city`, IP | None | User enters city | `pc/src/weather.rs:96-123` |
| `pc/src/weather.rs` (IP geo) | `https://ipwho.is/`, fallback `https://ipapi.co/json/` | GET HTTPS | PC public IP | None | **NONE (auto on startup when city blank)** | `pc/src/weather.rs:5,126-180`; `pc/src/main.rs:3038` |
| `pc/src/weather.rs` (Forecast) | `https://api.open-meteo.com/v1/forecast` | GET HTTPS | Lat/lon (4 decimals, ~11 m), IP | None | **NONE when city blank** | `pc/src/weather.rs:199-215` |
| `pc/src/main.rs` (Updater) | `api.github.com/repos/omkarnub/Solenne/releases/...`, `github.com/omkarnub/Solenne/releases/download/...` | GET HTTPS | Version, IP | None | Manual click only | `pc/src/main.rs:112-113,1680-2006` |
| `pc/src/pc_settings.rs` (`run_custom_webhook`) | User-configured `http://` or `https://` | GET/POST | URL query params (secrets), IP | Ignored | User Deck button | `pc/src/pc_settings.rs:975-1002` |
| `pc/src/obs_sync.rs` | `ws://127.0.0.1:4455` | WS loopback | None leaves PC | Default 64 MiB | Auto-probes when phone connected | `pc/src/obs_sync.rs:1-155` |
| Face Studio bridge | `http://127.0.0.1:9444` | HTTP loopback | None leaves PC | 64 KB hdr / 24 MB body | Token auth | `pc/src/main.rs:2255-2615` |

---

## 3. Local Retention & Deletion Paths Summary
- **Android `Clear Cache` (`SolenneKineticLyrics.kt:1061-1070`)**: wipes `solenne_mv` and `lyrics_cache` ONLY. Leaves `solenne_artwork`, `solenne_animated_art`, `faces_deck.json`, `faces_assets/`, `track_lyrics_offsets.json`, `custom_fonts/`, `solenne_weather_cache`, `solenne_faces_prefs`, WebView cookies/storage, and `SolenneMusicVideoMatcher` RAM caches.
- **Android `unpair()` (`SolenneClient.kt:467-490`)**: clears `solenne_auth` locally, does **NOT** send `unpair_self` to PC (token stays valid in `tokens.json`) and does not reset provider LRU caches.
- **PC `delete_custom_face` (`pc/src/main.rs:2161-2165`)**: deletes from `custom_faces.json` only — `faces_deck.json` keeps deleted faces and re-pushes them on reconnect.
- **PC `clear_logs` (`pc/src/main.rs:1227-1235`)**: clears `logs` vec only — stale `snapshot.notification_feed` persists until next tick.
- **PC `Solenne-Update-{ver}.{exe|msi}`**: remains in `%TEMP%` after launch.

---

## 4. Google Play Data Safety Form Mapping (`com.solenne.app`)

| Category | Data Type | Leaves Device to 3rd Party? | Encrypted? | Opt-out / Deletion? |
|---|---|---|---|---|
| Personal info | Name / email / phone / address | No | — | — |
| Location | Approximate (`Locale.country` on Android; PC IP geolocation) | Yes | HTTPS | Android: No; PC: manual city |
| App/Music activity | `title`, `artist`, `album`, `duration_ms` | **Yes — 10+ 3rd-party APIs** | HTTPS | Partial (artwork only today; add Lyrics/SB/MV toggles) |
| Video/Web interactions | YouTube `videoId`, playback, `visitorData`, 3rd-party cookies | **Yes** | HTTPS | No toggle/clear yet |
| Device IDs | `Build.MODEL` (LAN-only), IP (inherent to all HTTPS requests) | IP yes; model LAN-only | WSS / HTTPS | Unpair clears local |
| Financial / Health / Contacts / Camera / Mic / SMS | None | No | — | — |

---

## 5. Privacy Findings (`PRV-001` – `PRV-020`)

| ID | Severity | Status | Location | Summary & Fix |
|---|---|---|---|---|
| `PRV-001` | High | CONFIRMED | `pc/src/main.rs:3281,2971-2995` | Active 6-digit pairing code logged into `logs` and broadcast via `notification_feed` -> remove `{code}` & stop forwarding raw logs. |
| `PRV-002` | High | CONFIRMED | `pc/src/main.rs:3038`; `pc/src/weather.rs:126-180` | Unconsented automatic IP geolocation on PC startup -> gate behind opt-in or manual city. |
| `PRV-003` | High | CONFIRMED | `SolenneClient.kt:919-928`; providers | Automatic listening-history disclosure to 10+ 3rd-party APIs with no opt-out for Lyrics/SponsorBlock/MV -> add toggles + disclosure. |
| `PRV-004` | High | CONFIRMED | `pc/src/server.rs:625-630,684-686`; `pc/src/main.rs:1518-1526,3363-3389` | `share_song_info = false` bypassed on connect/reconnect/lag snapshot and `playback` -> clear snapshot fields & gate all media messages. |
| `PRV-005` | Medium | CONFIRMED | `pc/src/deck_studio/mod.rs:101-130`; `pc/src/main.rs:1173-1176` | Raw Deck `target`/`steps` (URLs, paths, commands) cloned verbatim to phone -> strip in `profiles_for_phone_sync`. |
| `PRV-006` | Medium | CONFIRMED | `SolenneKineticLyrics.kt:1374-1495,1874-1888` | YouTube embed WebView enables 3rd-party cookies & persistent storage -> disable 3rd-party cookies & clear WebView data in `clearAllCaches`/unpair. |
| `PRV-007` | Medium | CONFIRMED | `SolenneKineticLyrics.kt:1061-1070`; `SolenneClient.kt:467-490`; `pc/src/main.rs:1227,2161` | Incomplete clear-cache, missing Clear Faces UI, `unpair()` omits `unpair_self`, `delete_custom_face` skips `faces_deck.json`, `clear_logs` skips snapshot. |
| `PRV-008` | Medium | CONFIRMED | `pc/src/main.rs:2930-2957,3119-3179` | Continuous streaming of open window titles & process telemetry without opt-out toggle. |
| `PRV-009` | Medium | CONFIRMED | `SolenneKineticLyrics.kt:636,657-712,801-873` | YouTube client spoofing & 6 h `visitorData` token caching -> gate behind MV toggle & avoid cross-track persistence. |
| `PRV-010` | Medium | CONFIRMED | `AppleMusicArtworkProvider.kt:217-245` | Scrapes Apple web-player developer JWT bearer token -> document/replace with official API or public iTunes/local art. |
| `PRV-011` | Medium | CONFIRMED | `android/app/src/main/AndroidManifest.xml:6-11` | Missing `android:dataExtractionRules` for API 31+ D2D transfers -> add `@xml/data_extraction_rules`. |
| `PRV-012` | Medium | CONFIRMED | `pc/src/pc_settings.rs:975-1002` | `run_custom_webhook` permits plaintext `http://` & unrestricted hosts. |
| `PRV-013` | Low | CONFIRMED | `pc/src/media.rs:778`; `pc/src/server.rs`; `pc/src/main.rs:922,1312,2005,2097` | Track titles, IPs, resolved city, username paths & raw errors logged to stdout/stderr/`logs` -> guard verbose prints & sanitize `notification_feed`. |
| `PRV-014` | Low | CONFIRMED | All HTTP callers | Unbounded HTTP response reads -> add strict byte caps. |
| `PRV-015` | Low | CONFIRMED | `pc/src/system_telemetry.rs:884-979` | Clipboard sync ignores Windows `ExcludeClipboardContentFromMonitorProcessing` / `Clipboard Viewer Ignore` formats -> honor exclusions + add clear button. |
| `PRV-016` | Low | CONFIRMED | `LyricsProvider.kt:953`; `ArtworkProvider.kt:357`; `AppleMusicArtworkProvider.kt:366` | UA version drift (`Solenne/2.6`) and non-HTTPS CDN URL acceptance. |
| `PRV-017` | Low | CONFIRMED | `pc/src/security.rs:110-149,282-289` | Plaintext `server.key.der` and `tokens.json` -> DPAPI + hashed tokens. |
| `PRV-018` | Low | CONFIRMED | `pc/src/main.rs:1886-2010`; `pc/src/weather.rs:5` | Leftover updater installer in `%TEMP%` & stale `CACHED_IP_COORDS`. |
| `PRV-019` | Info | CONFIRMED | `pc/src/server.rs:50-69` | mDNS broadcasts hostname & fp prefix -> optional disable toggle. |
| `PRV-020` | Info | SUSPECTED | `faces-core/bgs/29 ridgeline_dither.html:163-165` | Static external social links in scene HTML + missing `shouldOverrideUrlLoading`. |
