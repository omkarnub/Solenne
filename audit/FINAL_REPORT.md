# Solenne Pre-Release Security Audit & Remediation — Final Report

- **Branch:** `audit/pre-release` (branched from `main` at `db551f9`; not merged, not pushed)
- **Scope:** `android/` (Kotlin + Compose), `pc/` (Rust + Tauri v2), `pc/frontend/` (JS), `face-studio/` (Rust + JS), `faces-core/` (shared HTML/JS viewer & backgrounds), `scripts/`, `protocol/v1.md`, CI & security policy.
- **Total findings tracked:** `F-001`–`F-090` (8 Critical, 29 High, 37 Medium, 16 Low/Info).

---

## Executive Summary & Release Verdict

### **VERDICT: CONDITIONAL GO (NO-GO until manual release gates below are completed)**

All **Critical** and **High** code-level vulnerabilities identified across Android, Rust/Tauri PC, Face Studio, Faces Core, and the Android↔PC pairing protocol have been **fixed and verified with automated tests and an independent adversarial review pass** (0 Critical / 0 High bypasses found; all 6 Medium/Low items flagged by the adversarial verifier were also fixed and re-tested).

However, **do not publish a release** until the manual release-engineering gates listed in §4 below are completed (most notably: removing untracked proprietary font files from local disk before packaging, configuring `SOLENNE_UPDATE_PUBKEY_HEX` for signed updates, Authenticode-signing the Windows installer, and running end-to-end tests on a physical Android phone).

---

## 1. What Was Fixed

### Critical (`F-001`–`F-008`)
- **`F-001` MITM during pairing:** Upgraded pairing & mDNS to Protocol v2. QR URIs embed the full 64-hex SHA-256 certificate fingerprint + 128-bit single-use secret (`solenne://pair?v=2&...`). Manual 6-digit pairing computes a TLS-cert-and-nonce-bound 64-bit SAS (`XXXX-XXXX-XXXX-XXXX`) and requires explicit PC-side approval (`approve_pairing` / `reject_pairing`). Android enforces `cert.checkValidity()` and constant-time SHA-256 fingerprint pinning in both `checkServerTrusted` and `hostnameVerifier`, and never falls back to unpinned TLS.
- **`F-002` Updater unverified/downgraded code execution:** `download_and_install_pc_update()` now fails closed unless `SHA256SUMS.txt` and its detached Ed25519 signature (`SHA256SUMS.txt.sig`) verify against build-time `SOLENNE_UPDATE_PUBKEY_HEX` (`ring::signature::ED25519`). Enforces `https_only(true)`, strict HTTPS redirect allowlist (`github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`; rejects query/userinfo confusion and `%2e%2e`), semver upgrade check bound to the URL release tag (prerelease < release), private random-suffix directory under `%LOCALAPPDATA%\Solenne\updates` with `create_new(true)` + 300 MiB cap, pre-launch SHA-256 re-verification, and `msiexec.exe /i` for `.msi`.
- **`F-003` Remote command/power bypass:** `check_button_policy` recursively validates `macro_chain` (structured `steps` + legacy `;` targets). Phone-supplied `confirmed` flags are never accepted; destructive/power actions require PC-side approval when `deck_confirm_power` is enabled. Remote `custom_command` is gated by `deck_allow_remote_commands` (default `false`). Raw WS `lock_pc` command is also gated by `deck_power_actions_enabled`.
- **`F-004` Unsandboxed `srcdoc` iframe & WebView navigation:** Added `sandbox="allow-scripts"` (no `allow-same-origin` / `allow-top-navigation`) to `#bgIframe` in `faces-core/viewer.html`, removed `contentDocument` access, and locked `shouldOverrideUrlLoading` in `SolenneFacesViewer.kt` to `viewer.html`.
- **`F-005` Stored/DOM XSS in Faces Core & Viewer:** Added `SFM.Security` escaping/validation helpers in `faces-core/js/constants.js`; escaped all dynamic HTML/SVG/attribute interpolations across `widgets.js`, `effects.js`, `app.js`, and `viewer.js`; replaced `innerHTML` with `createElementNS` in `glass.js`; synced hardened JS into `face-studio/assets/js/`.
- **`F-006` Protocol chunking / recursion DoS / truncated hash:** Fixed UTF-8 char-boundary splitting in `split_utf8_chunks`, full 64-hex SHA-256 asset hashes, `MAX_EXTRACT_DEPTH = 32`, and thumbnail stripping even for small decks.
- **`F-007` Android `OkHttpClient` leak:** Reused a single shared `baseClient` via `newBuilder()` per pin and shut it down in `stop()`.
- **`F-008` Unaligned FFI casts & PDH bounds UB:** Replaced `Vec<u8>` with aligned `Vec<u64>` backing buffers in `list_active_ipv4_adapters()` (`main.rs`) and `read_pdh_array_sum()` (`deck_controls.rs`) with checked slice bounds.

### High, Medium & Low Highlights
- **Secrets at rest (`F-013`):** Android Keystore `AES/GCM/NoPadding` encryption in `AuthStore.kt` (no plaintext fallback) + API 29–30/31+ backup exclusions (`data_extraction_rules.xml`, `full_backup_content.xml`). PC DPAPI wrapping for `server.key.der`, owner-only DACLs, SHA-256 hashed tokens keyed by opaque `device_id` with 90-day expiry & rotation.
- **Tauri WebView & IPC (`F-010`, `F-045`, `F-046`):** Strict CSP (`default-src 'none'; script-src 'self'; ...`) in `pc/tauri.conf.json`, capability scoped strictly to `windows: ["main"]`, `isSafeImageDataUrl()` guards in `pc/frontend/`, `__TAURI_INTERNALS__` fallback removed, PC approval overlay for pending SAS pairing & remote deck actions.
- **Face Studio HTTP & Bridge (`F-011`, `F-012`, `F-034`, `F-051`, `F-052`, `F-082`):** Strict loopback `Host`/`Origin`, duplicate header rejection, `Transfer-Encoding` rejection, cumulative timeouts, max concurrency (`16` Face Studio / `8` PC bridge), CSPRNG `fs_token` + `X-Solenne-Token` auth on font endpoints, font magic-byte & DOS reserved-stem checks, `.ttf`/`.otf`-only serving with `nosniff`, dynamic `/solenne-boot.js` CSP, scrubbed `SOLENNE_BRIDGE_TOKEN` from child browser env, dynamic bridge port (`127.0.0.1:0`), debug-only dev binary lookup.
- **WebSocket server limits & device management (`F-014`, `F-019`, `F-021`, `F-055`, `F-056`):** 256 KiB msg / 128 KiB frame limits, 15s hard auth deadline, per-IP (2) and global (8) / per-device (2) caps, 5s write timeout, binary/malformed disconnect, command rate limiter, per-IP + global lockout (never reset on code regeneration), exact-ID `revoke_device`/`rename_device`, immediate session revocation via `watch` channel, sanitized `device_name`, clearing sibling pending SAS approvals on approve.
- **Zip & background isolation (`F-015`, `F-016`, `F-043`, `F-044`):** Bounds/ZIP64/Zip Slip/CRC-32/streaming-cap hardening in `zip.js`, `Object.create(null)` + `stripProtoDeep` in `presets.js`, CSP meta injection + `ev.source === window.parent` checks in `background.js` and interactive `bgs/*.html`.
- **Android WebViews, Providers & Stability (`F-009`, `F-024`, `F-028`, `F-033`, `F-038`–`F-042`, `F-062`–`F-066`, `F-075`–`F-079`, `F-090`):** Origin-restricted `WebViewCompat.addWebMessageListener` replacing `@JavascriptInterface`, hardened `YouTubeEmbedFallbackPlayer`, bounded HTTP reads with `followSslRedirects(false)`, `XmlPullParser` TTML parser, SHA-256 artwork cache keys + canonical path checks, R8/ProGuard enabled for release, privacy toggles (`onlineLyricsEnabled`, `sponsorBlockEnabled`, `mvLookupEnabled`), `FLAG_SECURE` ref-counted overlay guard, `filterTouchesWhenObscured = true`, NSD serialization, atomic DataStore edits, `0` lint errors / `0` Kotlin warnings.
- **Privacy, System Hardening & Build (`F-017`, `F-018`, `F-020`, `F-022`, `F-023`, `F-025`–`F-027`, `F-029`–`F-032`, `F-035`–`F-037`, `F-049`–`F-050`, `F-053`–`F-060`, `F-067`–`F-074`, `F-080`–`F-089`):** SSRF webhook validation, `LOAD_LIBRARY_SEARCH_SYSTEM32` + resolved system binaries, scoped firewall rule (`private` / `localsubnet` / `program`), `share_song_info` / `share_window_titles` / `weather_auto_location` privacy gates, `FacesDeckUpdated` off-lock streaming, `ComGuard` + `CoTaskMemFree`, idempotent `Pause`/`SetMute`/`SetMicMute`, `run_on_main_thread` hotkeys, `SECURITY.md`, `.github/workflows/ci.yml`, `pc/deny.toml`, updated `protocol/v1.md`.

---

## 2. What Was NOT Fixed & Why

- **`F-061` (Apple Music web-player JWT scraping / YouTube `visitorData`):** Marked `DEFERRED (User Decision)`. Removing Apple Music JWT scraping would break animated album covers; users can now disable `mvLookupEnabled` / `sponsorBlockEnabled` / `onlineLyricsEnabled` in Settings.
- **`withGlobalTauri: true` in `pc/tauri.conf.json`:** Retained because `pc/frontend/` is vanilla JS without a bundler. Mitigated by strict `script-src 'self'` CSP, command scoping to `windows: ["main"]`, and strict Rust-side validation of all IPC arguments.
- **`paste 1.0.15` (`RUSTSEC-2024-0436`):** Unmaintained proc-macro transitive dependency (no runtime CVE). Explicitly documented/ignored in `pc/deny.toml`.
- **Android Kotlin `2.0.21` & `targetSdk = 34` (`F-072`):** Not bumped to avoid breaking the offline build/Compose compiler compatibility; upgrade cleanly in a dedicated dependency PR with network access and full device testing.
- **Face Studio `srcdoc` + CSP3 caveat:** Under Chromium CSP3, `srcdoc` iframes inherit the parent's `script-src 'self'`, which may block inline `<script>` inside certain `bgs/*.html` scenes in Edge/Chrome. Verify all 41 scenes visually in the standalone Face Studio binary before release.
- **Bundled `three.min.js` r128 (`F-089`):** Outdated Three.js version; upgrade requires visual regression testing across 3D backgrounds.

---

## 3. Secrets to Rotate

- **Git history scan (75 commits):** **0 committed secrets, API keys, or keystores found.**
- All 4 local sensitive files (`android/keystore.properties`, `android/solenne-release.jks`, `android/solenne.zip`, `android/local.properties`) are gitignored and local-only. No secret rotation is required based on git history.

---

## 4. What Was NOT Tested (Host Limitations)

- **Physical Android phone / emulator E2E testing:** `adb` is not installed on this host, so install/pair/disconnect/reconnect/kill/restart end-to-end testing between Android and Windows was not executed.
- **Signed release APK & NSIS installer builds:** Release signing credentials were not used, and `SOLENNE_UPDATE_PUBKEY_HEX` is not yet provisioned.
- **External CLI scanners not installed locally:** `cargo-audit`, `cargo-deny`, `cargo-fuzz`, `gitleaks`, `semgrep`, `detekt` (all configured in `.github/workflows/ci.yml` to run on GitHub Actions).

---

## 5. Verification Summary

| Component | Command | Result |
|---|---|---|
| PC (`pc/`) | `cargo test --manifest-path pc\Cargo.toml` | **PASS** (37/37 unit tests) |
| Face Studio (`face-studio/`) | `cargo test` & `cargo clippy --all-targets --all-features -- -D warnings` | **PASS** (9/9 tests, 0 warnings) |
| Faces Core (`faces-core/`) | `node scripts/sync-faces.mjs --check && node scripts/test-faces.mjs` | **PASS** (`ALL AUTOMATED CHECKS PASSED!`) |
| PC Frontend JS | `node --check pc/frontend/{app,deck_studio,setup_wizard}.js` | **PASS** |
| Android (`android/`) | `.\gradlew.bat test lint --no-daemon` | **PASS** (0 lint errors, 0 Kotlin warnings, 8/8 debug + 8/8 release tests) |
| Adversarial Review | Fresh read-only reviewer across all 5 focus areas | **PASS** (0 Critical/High bypasses; 6 Medium/Low gaps fixed & re-tested) |

---

## 6. Manual Steps Required Before Release

1. **Delete untracked proprietary fonts locally** (`face-studio/assets/fonts/user/SF-Pro-Display-*.otf`, `GoogleSansFlex_*.ttf`) and confirm `android/solenne.zip` is excluded from release archives.
2. **Generate an Ed25519 update signing keypair:** store the private key in GitHub Actions secrets, sign `SHA256SUMS.txt` into `SHA256SUMS.txt.sig` during release builds, and pass the public key hex via `SOLENNE_UPDATE_PUBKEY_HEX` at compile time.
3. **Code-sign the Windows installer & executable** (Authenticode) to avoid SmartScreen warnings and binary tampering.
4. **Visually test standalone Face Studio** with all 41 `bgs/*.html` backgrounds to verify CSP3 `srcdoc` compatibility.
5. **Run physical-device E2E testing:** fresh install on Android + Windows, QR v2 pairing, manual 6-digit SAS pairing (approve & reject), token rotation, revoke (verify immediate drop), deck button policy (`lock_pc`, `macro_chain`, `custom_command`), disconnect/reconnect, sleep/wake.
6. **Review & merge `audit/pre-release`**, and let `.github/workflows/ci.yml` run `cargo audit`, `cargo deny`, and `gitleaks` on GitHub Actions.
7. **Plan follow-up PR** to bump Android `targetSdk` (Play Store requirement), Kotlin/Compose dependencies, and `three.min.js`.
