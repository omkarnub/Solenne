<div align="center">

<a href="#install">
  <img src="docs/media/solenne-hero.svg" width="100%" alt="Solenne — Release PC v1.0.0 / Android v1.0.0, Windows 11, Android 10+, ~5.8 MB RAM, 0% Idle CPU, All Rights Reserved" />
</a>

<br /><br />

<p>
  <a href="https://apps.microsoft.com/detail/9NN7L4MWN5ZV"><img src="docs/media/btn-store.svg" height="44" alt="Get on Microsoft Store" /></a>
  &nbsp;&nbsp;
  <a href="https://github.com/omkarnub/Solenne/releases/latest"><img src="docs/media/btn-apk.svg" height="44" alt="Download Android APK" /></a>
  &nbsp;&nbsp;
  <a href="https://github.com/omkarnub/Solenne/releases/latest"><img src="docs/media/btn-installer.svg" height="44" alt="Direct Windows x64 Installer" /></a>
</p>

<br />

<p>
  <strong>Turn any Android phone into a Stream Deck, Apple StandBy clock, synced-lyrics music display, and live PC telemetry panel for Windows 11.</strong><br />
  Local-first over encrypted Wi-Fi or zero-setup USB — powered by a <strong>~5.8 MB Rust tray daemon</strong> with <strong>0% idle CPU</strong>, zero cloud accounts, and zero subscriptions.
</p>

<br />

<img src="docs/media/showcase/hero-ecosystem-v2.png" width="100%" alt="Windows 11 desktop paired with Solenne Android landscape desk dock" />
<br />
<sub><em>Your Windows 11 desktop stays clean and distraction-free while Solenne runs silently in the tray and drives your desk dock.</em></sub>

<br /><br />

<p>
  <a href="#why-solenne">Why Solenne</a> &nbsp;&middot;&nbsp;
  <a href="#how-it-works">How It Works</a> &nbsp;&middot;&nbsp;
  <a href="#features">Features</a> &nbsp;&middot;&nbsp;
  <a href="#android">Android</a> &nbsp;&middot;&nbsp;
  <a href="#windows-pc">Windows PC</a> &nbsp;&middot;&nbsp;
  <a href="#install">Install</a> &nbsp;&middot;&nbsp;
  <a href="#license">License</a>
</p>

</div>

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="overview"></a>
## Kinetic Motion &amp; Ambient Display

<div align="center">
  <img src="docs/media/typography-showcase.gif" width="760" alt="Solenne Music Mode Kinetic Typography layout in motion" />
  <br />
  <sub><strong>Music Mode &mdash; Kinetic Typography</strong> &nbsp;&middot;&nbsp; <em>One of 5 player layouts: Dock &middot; Split &middot; Lyrics &middot; Typography &middot; MV</em></sub>
</div>

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="why-solenne"></a>
## Why Solenne?

Replacing dedicated desk hardware and single-purpose utilities with one quiet, local-first app built for Windows 11 and Android.

| | **Solenne** | Elgato Stream Deck | Apple StandBy | Touch Portal / Electron Decks | AIDA64 Sensor Panels |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Price** | **Free** | `$150–$250` hardware | iPhone required | Paid tiers / add-ons | Paid license + extra screen |
| **PC Footprint** | **`~5.8 MB RAM, 0% idle CPU`** | Heavy desktop app | N/A (iOS only) | Electron / background bloat | Persistent sensor polling |
| **Privacy** | **100% local TLS / USB, no account** | Local / account plugins | Cloud-linked OS | Mixed / cloud relays | Local |
| **All-in-One Scope** | **Clock + Lyrics + 8&times;3 Deck + Telemetry + Face Studio** | Macro buttons only | Clock &amp; widgets only | Deck buttons only | Stats overlay only |

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="how-it-works"></a>
## How It Works

<div align="center">
  <img src="docs/media/how-it-works.svg" width="100%" alt="Three steps: Install both apps, Pair once, Dock and forget" />
</div>

<br />

<div align="center">
  <img src="docs/media/solenne-flow.svg" width="100%" alt="Android Phone connected directly to Windows PC over encrypted Wi-Fi or Auto-USB ADB" />
  <br />
  <sub><em>Direct phone-to-PC link over local Wi-Fi (mDNS) or automatic USB bridging (ADB) — encrypted with TLS on <code>wss://:9443</code>.</em></sub>
</div>

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="features"></a>
## Features

<div align="center">
  <img src="docs/media/features-strip.svg" width="100%" alt="Core features: Ambient Desk Clock, Music and Synced Lyrics, Tactile Touch Deck, Live PC Telemetry, Featherweight Daemon, Built-In Studios" />
</div>

<br />

- **Ambient Desk Clock** — 38 curated presets and live procedural HTML/WebGL shaders, live weather card, Night Clock pure-black &amp; red-tint modes, and OLED burn-in protection.
- **Music &amp; Synced Lyrics** — 5 switchable player layouts with word- and line-synced lyrics, romanization, SponsorBlock offset sync, custom fonts, and local `.lrc` support.
- **Touch Deck &amp; Extra Screens** — Customizable `8×3` grid with multi-page profiles, live volume/brightness sliders, macros, Focus Suite (Pomodoro &amp; stopwatch), Numpad, and live PC telemetry.
- **Windows PC Companion** — Native Rust &amp; Tauri v2 tray daemon with 3 monochrome themes, Deck Studio, standalone Face Studio, OBS Studio control, global hotkeys, and automation hooks.
- **Connectivity &amp; Security** — Encrypted local TLS WebSocket (`wss://:9443`) with pinned certificate fingerprint, 6-digit PIN/QR pairing, Wi-Fi mDNS discovery, and zero-setup Auto-USB (ADB).

<details>
<summary><strong>Full technical feature list</strong></summary>

<br />

| Area | Included Capabilities |
| :--- | :--- |
| **Ambient Desk Clock** | 38 curated presets &amp; live procedural HTML/WebGL shaders (Weather Sky, Topography, Ink Ridges, Orb, Gradient Waves &amp; 24h ambient scenes) &middot; live weather card (condition, temp, high/low, humidity, wind) &middot; Night Clock pure-black mode &amp; red-tint night mode &middot; pixel-shift burn-in protection &middot; poster mode &amp; auto-dimming &middot; auto-start on charge or PC connect &middot; Android Screen Saver support &middot; Lite Visuals battery-saver mode |
| **Music &amp; Synced Lyrics** | 5 switchable layouts (**Dock**, **Split Lyrics**, **Pure Lyrics**, **Typography**, **MV**) &middot; Canvas bleed, Minimal, Vinyl &amp; Cassette cover styles &middot; optional animated artwork &middot; word- &amp; line-synced lyrics (`smooth`, `karaoke`, `character`, `sharp`) &middot; romanization (`off` / `below` / `replace`) &middot; tap-to-seek, focus spotlight, GPU blur on inactive lines &amp; beat pulse &middot; per-track sync offset (`&plusmn;2000ms`), custom `.ttf`/`.otf` fonts &amp; dynamic album colors &middot; local `.lrc` sidecar &amp; PC folder indexing &middot; **SponsorBlock** intro/skit/outro offset sync &middot; edge volume/brightness gestures, double-tap seek &amp; pause-when-muted |
| **Touch Deck &amp; Extra Screens** | Customizable `8&times;3` grid (`1&times;1` to `4&times;1` / `2&times;2` tiles) &middot; multi-page layouts &amp; profiles (*Music*, *Study*, *Gaming*, custom) &middot; live Master Volume &amp; Brightness sliders &middot; media keys, mic mute, app launchers with active-state dots, websites, custom commands &amp; multi-step **macros** with delays &middot; optional Sleep / Restart / Shut Down actions with confirmation guards &middot; **Focus Suite** (Pomodoro presets `25/5`, `50/10` &amp; lap stopwatch) &middot; **Numpad** &middot; **PC Telemetry** (CPU, RAM, GPU, VRAM, network &amp; disk) |
| **Windows PC Companion** | 3 monochrome themes (**Dark `#262626`**, **Creamy Light `#FAF6EE`**, **Clear Glass Acrylic** with adjustable clarity tint) &middot; Windows Media Control (SMTC) with source filter &amp; ignored-app list &middot; built-in **Deck Studio** (drag-and-drop editor, installed-app scanner, undo/redo) &middot; standalone **Face Studio** (5-step composer supporting images, GIF, MP4 &amp; HTML scenes) &middot; **OBS Studio** state &amp; control sync &middot; event-driven global hotkeys (`GetMessageW`) &middot; on-connect / on-disconnect automation hooks (switch profile, set volume, pause, mute, lock) &middot; native Win32 clipboard &amp; zero-flash tray boot |
| **Connectivity &amp; Security** | Local-First (Direct LAN / USB Sync) — optional weather &amp; lyrics lookups use external services when enabled &middot; encrypted TLS WebSocket (`wss://:9443`) with pinned certificate fingerprint &amp; paired token auth &middot; 6-digit PIN pairing &middot; Wi-Fi auto-discovery (`mDNS`) &middot; **Auto-USB (ADB)** reverse-port bridge |

</details>

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="android"></a>
## Android App

A dedicated landscape desk dock built in Kotlin and Jetpack Compose — designed to sit cleanly beside your monitor on a charging stand.

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/showcase/android-clock.png" width="100%" alt="Solenne Ambient Desk Clock on Android" />
      <br />
      <sub><strong>Ambient Desk Clock</strong> — <em>Live weather sky shader, crisp serif time &amp; night dimming</em></sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/showcase/android-music.png" width="100%" alt="Solenne Live Music Mode on Android" />
      <br />
      <sub><strong>Live Music Mode</strong> — <em>Seamless artwork bleed, volume control, playback &amp; synced lyrics</em></sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/showcase/android-deck.png" width="100%" alt="Solenne Tactile 8x3 Deck Mode on Android" />
      <br />
      <sub><strong>Tactile Touch Deck</strong> — <em>8&times;3 customizable grid with sliders, live apps, system toggles &amp; macros</em></sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/showcase/android-faces.png" width="100%" alt="Solenne Clock Faces Gallery on Android" />
      <br />
      <sub><strong>Curated Face Library</strong> — <em>38 pre-tuned faces &amp; offline procedural shaders ready to switch</em></sub>
    </td>
  </tr>
</table>

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="windows-pc"></a>
## Windows PC Companion

A native Rust &amp; Tauri v2 tray daemon (`solenne-pc.exe`) that bridges Windows media, audio, global hotkeys, clipboard, and system telemetry directly to your phone.

<div align="center">
  <img src="docs/media/showcase/pc-themes.png" width="100%" alt="Solenne PC themes: Dark #262626, Creamy Light #FAF6EE, and Clear Glass Acrylic" />
  <br />
  <sub><em>Three unified monochrome themes — Dark Charcoal, Creamy Paper, and untinted Windows 11 Acrylic glass.</em></sub>
</div>

<br />

### Built-In Tools

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/showcase/pc-deck-studio.png" width="100%" alt="Solenne Deck Studio" />
      <br />
      <sub><strong>Deck Studio</strong> — <em>Drag-and-drop 8&times;3 editor with profiles, undo/redo &amp; instant sync</em></sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/showcase/pc-face-studio.png" width="100%" alt="Solenne Face Studio" />
      <br />
      <sub><strong>Face Studio</strong> — <em>Standalone 5-step composer for custom clock faces &amp; live scenes</em></sub>
    </td>
  </tr>
</table>

<br />

### Performance &amp; Footprint

| Metric | Specification |
| :--- | :--- |
| **Idle Private RAM** | `~5.8 MB` in tray *(WebView2 destroys cleanly when closed to tray)* |
| **Idle CPU Usage** | `0%` *(event-driven architecture, zero idle polling loops)* |
| **Native Binary Size** | `13.3 MB` release build *(`opt-level = "s"`, LTO, stripped)* |
| **Global Hotkeys** | Win32 `GetMessageW` event-driven message pump |
| **Clipboard &amp; Media** | Native Win32 clipboard &amp; Windows Media Control (SMTC) |
| **Tray Boot &amp; Security** | Zero-flash silent tray boot &middot; pinned local TLS (`wss://:9443`) |

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="install"></a>
## Download &amp; Install

| Platform | Download | Details |
| :--- | :--- | :--- |
| **Windows 11** *(Recommended)* | [**Microsoft Store**](https://apps.microsoft.com/detail/9NN7L4MWN5ZV) | Automatic updates &middot; bundles `solenne-pc.exe`, Face Studio &amp; minimal ADB |
| **Windows 11** *(Backup)* | [**Direct Installer**](https://github.com/omkarnub/Solenne/releases/latest) | Standalone x64 NSIS installer (`currentUser`, no admin required) |
| **Android** | [**Signed APK**](https://github.com/omkarnub/Solenne/releases/latest) | Android 10+ (`minSdk 29`, `arm64-v8a`) |

### Quick Start

1. **Install** Solenne on Windows 11 and the signed APK on your Android phone.
2. **Pair once** by opening Solenne on Windows, choosing **Connect Device**, and scanning the QR code (or entering the 6-digit pairing PIN). Both devices must be on the same Wi-Fi network — or plug in via USB for automatic ADB bridging.
3. **Dock your phone** horizontally on a charger. Solenne can wake automatically on charge or PC connect, stay dim at night, and quietly keep everything in sync.

### System Requirements

| Component | Minimum |
| :--- | :--- |
| **Desktop OS** | Windows 11 (64-bit, `x64`) &middot; WebView2 Runtime |
| **Mobile OS** | Android 10 (API 29) or newer &middot; `arm64-v8a` |
| **Network** | Local Wi-Fi (mDNS) **or** USB cable with USB debugging enabled (Auto-ADB) |

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

## Repository Structure

| Directory | Contents |
| :--- | :--- |
| `android/` | Kotlin &amp; Jetpack Compose desk client — Clock, Music, Deck, PC Stats &amp; Settings |
| `pc/` | Rust / Tauri v2 tray daemon, local TLS server, Win32 bridges &amp; Deck Studio |
| `face-studio/` | Standalone native Rust asset server &amp; 5-step guided face composer |
| `faces-core/` | Shared live shader scenes, typography fonts, viewer engine &amp; 38 preset definitions |
| `protocol/` | Wire protocol specification ([`protocol/v1.md`](protocol/v1.md)) |

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="license"></a>
## License

Copyright &copy; 2026 **Omkar Singh**. **All Rights Reserved.**

This repository is **source-available** strictly for personal, educational, and portfolio evaluation viewing. Copying, redistributing, rebranding, publishing derivative builds, or commercial use without prior written permission is prohibited. See [`LICENSE`](LICENSE) for full terms.
