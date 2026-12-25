<div align="center">

<a href="#download">
  <img src="docs/media/solenne-hero.svg" width="100%" alt="Solenne — Ambient Desk Clock, Media Deck, and Featherweight Windows Companion" />
</a>

<br /><br />

![Windows 11](https://img.shields.io/badge/Windows_11-1A1A1A?style=flat-square&logo=windows11&logoColor=FAF6EE)
![Android](https://img.shields.io/badge/Android-1A1A1A?style=flat-square&logo=android&logoColor=FAF6EE)
![Rust / Tauri v2](https://img.shields.io/badge/Rust_%2F_Tauri_v2-1A1A1A?style=flat-square&logo=rust&logoColor=FAF6EE)
![Kotlin](https://img.shields.io/badge/Kotlin-1A1A1A?style=flat-square&logo=kotlin&logoColor=FAF6EE)
![All Rights Reserved](https://img.shields.io/badge/License-All_Rights_Reserved-262626?style=flat-square)

<br />

<p>
  <a href="#typography">Typography</a> &nbsp;&middot;&nbsp;
  <a href="#download">Download</a> &nbsp;&middot;&nbsp;
  <a href="#android">Android</a> &nbsp;&middot;&nbsp;
  <a href="#windows-pc">Windows PC</a> &nbsp;&middot;&nbsp;
  <a href="#architecture">Architecture</a> &nbsp;&middot;&nbsp;
  <a href="#license">License</a>
</p>

</div>

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="typography"></a>
## Typography in Motion

<div align="center">
  <img src="docs/media/typography-showcase.gif" width="960" alt="Solenne Typography in Motion — live kinetic lyrics and editorial shader transitions" />
  <br />
  <sub><em>Live kinetic lyrics, editorial typography stages, and reactive transitions streamed directly from Windows playback.</em></sub>
</div>

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="download"></a>
## Download

| Platform | Primary Distribution | Notes |
| :--- | :--- | :--- |
| **Windows 11** *(Recommended)* | [**Microsoft Store**](https://apps.microsoft.com/detail/9NN7L4MWN5ZV) &nbsp;&middot;&nbsp; [Direct Installer Backup](https://github.com/omkarnub/Solenne/releases/latest) | Signed tray daemon (`solenne-pc.exe`) bundling standalone Face Studio & minimal ADB |
| **Android** | [**Signed APK**](https://github.com/omkarnub/Solenne/releases/latest) | Android 10+ (`minSdk 29`, `arm64-v8a`) — Desk Clock, Music Mode, Deck & PC Stats |

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="android"></a>
## Android Experience

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/android/clock-typography.png" width="100%" alt="Editorial Clock Faces and Typography" />
      <br />
      <sub><strong>Editorial Clock Faces &amp; Typography</strong></sub>
      <br />
      <sub><em>Instrument Serif numerals over live atmospheric shaders &amp; weather card</em></sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/android/music-mode.png" width="100%" alt="Live Music Mode and Lyrics Sync" />
      <br />
      <sub><strong>Live Music Mode &amp; Lyrics Sync</strong></sub>
      <br />
      <sub><em>Canvas artwork bleed, live audio indicator, playback &amp; synced lyrics</em></sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="middle">
      <img src="docs/media/android/deck-mode.png" width="100%" alt="Tactile Deck Mode" />
      <br />
      <sub><strong>Tactile Deck Mode</strong></sub>
      <br />
      <sub><em>8&times;3 customizable grid with live volume/brightness sliders, apps &amp; macros</em></sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/android/themes-presets.png" width="220" alt="28 Curated Faces and Procedural Shaders" />
      <br />
      <sub><strong>28 Curated Faces &amp; Procedural Shaders</strong></sub>
      <br />
      <sub><em>Live sky, topography, ink ridges, ambient pixel scenes &amp; custom presets</em></sub>
    </td>
  </tr>
</table>

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="windows-pc"></a>
## Windows PC Companion (`solenne-pc.exe`)

Three cohesive monochrome themes — zero visual clutter, crisp hairline geometry, and native Windows 11 Acrylic translucency.

### Themes

<table>
  <tr>
    <td width="33.3%" align="center" valign="top">
      <img src="docs/media/pc/theme-dark.png" width="100%" alt="Dark Theme #262626" />
      <br />
      <sub><strong>Dark (<code>#262626</code>)</strong></sub>
    </td>
    <td width="33.3%" align="center" valign="top">
      <img src="docs/media/pc/theme-light.png" width="100%" alt="Creamy Light Theme #FAF6EE" />
      <br />
      <sub><strong>Creamy Light (<code>#FAF6EE</code>)</strong></sub>
    </td>
    <td width="33.3%" align="center" valign="top">
      <img src="docs/media/pc/theme-glass.png" width="100%" alt="Clear Glass Acrylic Theme" />
      <br />
      <sub><strong>Clear Glass</strong></sub>
    </td>
  </tr>
</table>

### Built-In Studios

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/pc/deck-studio.png" width="100%" alt="Deck Studio" />
      <br />
      <sub><strong>Deck Studio</strong></sub>
      <br />
      <sub><em>Drag-and-drop 8&times;3 editor with profiles, undo/redo &amp; instant phone sync</em></sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/media/pc/face-studio.png" width="100%" alt="Face Studio" />
      <br />
      <sub><strong>Face Studio</strong></sub>
      <br />
      <sub><em>5-step guided composer for live scenes, typography, widgets &amp; presets</em></sub>
    </td>
  </tr>
</table>

### Engineering Metrics

| Metric | Measurement / Architecture |
| :--- | :--- |
| **Idle Private RAM** | `~5.8 MB` in tray (WebView2 destroys cleanly on close to tray) |
| **Idle CPU Usage** | `0%` (zero polling loops while idle) |
| **Native Binary Size** | `13.3 MB` slim release build (`opt-level = "s"`, LTO, stripped) |
| **Global Hotkeys** | Event-driven Win32 `GetMessageW` message pump |
| **Clipboard Integration** | Native Win32 clipboard handling |
| **Tray Boot Behavior** | Zero-flash silent tray startup with instant restore |

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="architecture"></a>
## Architecture &amp; Repo Structure

<div align="center">
  <img src="docs/media/solenne-flow.svg" width="100%" alt="Solenne Architecture Flow" />
</div>

<br />

| Directory | Purpose |
| :--- | :--- |
| `android/` | Kotlin &amp; Jetpack Compose desk client — Clock Faces, Music Mode, Typography Stages, Deck &amp; PC Stats |
| `pc/` | Rust / Tauri v2 Windows tray daemon, TLS WebSocket server (`wss://:9443`), Win32 media/audio/hotkey bridges &amp; Deck Studio |
| `face-studio/` | Standalone native Rust local server &amp; 5-step guided face composer UI |
| `faces-core/` | Shared live shader backgrounds, typography fonts, viewer engine &amp; curated preset definitions |
| `protocol/` | Wire protocol specification ([`protocol/v1.md`](protocol/v1.md)) covering pairing, auth, media sync &amp; clock sync |

<br />

<img src="docs/media/divider.svg" width="100%" alt="" />

<a id="license"></a>
## License

Copyright &copy; 2026 **Omkar Singh**. **All Rights Reserved.**

This repository is **source-available** strictly for personal, educational, and portfolio evaluation viewing. Copying, redistributing, rebranding, publishing derivative builds, or commercial use without prior written permission is prohibited. See [`LICENSE`](LICENSE) for full terms.
