# Changelog

## [2.0.0] - 2026-12-30

### Gate 1 — Connection, Power, Idle & Lock-Screen Auto-Start
- Enforced 1-to-1 socket eviction per paired device, USB make-before-break (`WM_DEVICECHANGE`), Sleep/Resume (`WM_POWERBROADCAST`), and `Win+L` (`WTSRegisterSessionNotification`) handling.
- Added 5-minute PC idle detection with fullscreen suppression, manual PC Reconnect button, and unified Windows boot-minimized (`--minimized`) startup toggle.
- Hardened Android Dock battery cutoff (dismisses when unplugged at `<= 20%`), over-lock-screen Auto-Start (`USE_FULL_SCREEN_INTENT`, `showWhenLocked`, `turnScreenOn`), persisted `pcWasReachable`, and certificate-fingerprint pinned probes.
- Removed legacy `SolenneDreamService`, fixed `10m`/`20m` idle chip persistence, moved offline reconnect pill to bottom-center (hidden when unpaired), and defaulted opt-in toggles (including Auto-Context) to OFF.

### Gate 2 — Deck Mode, Auto-Context, Face Studio & Screen Logic
- Switched `deck_trigger` to a single authoritative async reply (`Ack` or `Error`), returned `"OBS not running"` when OBS is disconnected, and checked system deck command return values.
- Protected the `Home` Deck profile from deletion in both Rust and Deck Studio UI, and escaped dynamic tile selectors with `CSS.escape`.
- Wired the PC Auto-Context drawer with `.exe`-only matching, 400ms debounce, Desktop (`Progman`/`WorkerW`) snap-back to Home, sticky unmapped apps, and Android manual override pill (`Manual · Resume Auto`).
- Added visibility-gated `stats_subscribe` telemetry sampling, non-destructive `restoreStarterFaces()`, Face Studio Save→Push with dedupe fix, Deck 250ms tap debounce with optimistic toggle rollback + 2s error toast, Numpad Backspace hold-to-repeat + `hapticsEnabled`, hoisted Focus/Timer/Stopwatch ticker with `PcShutdown` cleanup, locked `Faces` (Clock) page in Screens settings, removed leftover `"Android Screen Saver"` search entry, and added WebView error/crash fallback.

### Gate 3 — Morphe-Aligned Lyrics Sync Overhaul
- Hardened Windows SMTC `PlaybackRate` clamping (`0.25..=4.0`), `LastUpdatedTime` sanity checks, and watchdog drift resync (`>= 600ms` or every `5s`).
- Added Android playback smoothing within `250ms` of local clock, late-duration lyrics re-fetching, and pure-audio-app SponsorBlock exclusion.
- Upgraded `LyricsProvider` to `v3` cache keys (2s duration bucket), `8s` synced duration tolerance, `1200ms` LyricsPlus syllable-sync grace window, Enhanced LRC `<mm:ss.xx>` word sync + `[offset:±ms]` parsing, section-header stripping across all providers, derived `hasWordSync` for KuGou/PetitLyrics, and binary PetitLyrics rejection.

### Gate 4 — Smooth-Inspired Windows 11 PC Glass UI Redesign
- Tuned Windows 11 smoked Acrylic/Mica clarity and defaulted startup theme to `blurred_glass`.
- Upgraded cards and onboarding panels into floating `16px` glass islands with specular rim lighting, active sidebar pill indicator, glowing online status dot, spring-eased view transitions, tactile button press feedback, `:focus-visible` keyboard rings, and `prefers-reduced-motion` support.

### Gate 5 — 60fps Android Optimization & v2.0.0 Release
- Raised Dock `HorizontalPager` `beyondViewportPageCount` to `1` for smoother adjacent page swipes.
- Added Compose `@Immutable` / `@Stable` annotations to `SolenneUiState` and all core UI data models in `SolenneClient.kt`.
- Bumped PC (`Cargo.toml`, `tauri.conf.json`, `index.html`) and Android (`versionCode = 2`, `versionName = "2.0.0"`) versions and updated `protocol/v1.md`.
