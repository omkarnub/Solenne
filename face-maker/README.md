# Solenne Face Maker

Browser-based clock face editor for the **Solenne** Android app.

## Quick Start (One Click)

Because local fonts and HTML background iframes require HTTP rather than `file://`, double-click the launcher for your OS:

- **Windows**: `start-windows.bat`
- **macOS**: `start-mac.command` (run `chmod +x start-mac.command` once if prompted)
- **Linux**: `start-linux.sh`

Or run manually from this folder:
```bash
python3 -m http.server 8765
```
Then open `http://localhost:8765/index.html` in Chrome/Edge (recommended for full Chromium SVG `feDisplacementMap` Liquid Glass refraction).

## Key Shortcuts
- **Drag / 8 Handles / Top Dot**: Move, resize, and rotate layers with smart snap guides (hold `Alt` to disable snapping, `Shift` while rotating for 15° steps).
- **Arrow Keys**: Nudge selected layer by `1%` (`Shift + Arrow` for `0.25%`).
- **Double-Click Slider or Label**: Reset to default value.
- **`Ctrl/Cmd + Z` / `Y`**: Undo / Redo.
- **`Ctrl/Cmd + C` / `V` / `D`**: Copy / Paste / Duplicate layer.
- **`Esc`**: Exit Clean Preview or Element Hider Picker.

See `SCHEMA.md` for the `v1.0.0` `preset.json` specification and exact cross-device coordinate math for Kotlin.
