# Solenne Face Maker — Preset Schema (`v1.0.0`)

This document defines the versioned preset folder format and `preset.json` schema exported by **Solenne Face Maker** so the Kotlin Android app (**Solenne**) can render every saved clock face identically on any screen size, aspect ratio, or DPI.

## 1. Preset Folder Structure (ZIP Layout)

Every exported preset is stored in its own folder inside the `.zip` archive:

```text
<preset-slug>/
├── preset.json
├── thumbnail.png
├── background/
│   ├── <entry>.html
│   └── ... (any accompanying JS, CSS, image, or shader assets)
└── fonts/
    └── ... (only the local or custom .ttf/.otf/.woff2 fonts used by this preset)
```

Exporting multiple presets places each preset in its own top-level `<preset-slug>/` directory inside one `.zip`.

## 2. Cross-Device Exact Coordinate Math

To guarantee that a clock face looks **identical in layout, position, and proportion** across all Android phones (regardless of resolution, aspect ratio, or density), **zero raw editor pixels** are stored in `preset.json`.

Given a target screen (or WebView/Compose canvas) of width `W` and height `H` in pixels:

| Property | Stored Unit | Runtime Conversion Formula |
| :--- | :--- | :--- |
| `x` | `%` of `W` (`0..100`) | `centerX = (x / 100f) * W` |
| `y` | `%` of `H` (`0..100`) | `centerY = (y / 100f) * H` |
| `w` | `%` of `W` (`0..100`) | `boxWidth = (w / 100f) * W` |
| `h` | `%` of `H` (`0..100`) | `boxHeight = (h / 100f) * H` |
| Anchor | Center (`0.5, 0.5`) | `left = centerX - boxWidth / 2f`, `top = centerY - boxHeight / 2f` |
| `rotation` | Degrees (`-180..180`) | Rotate around `(centerX, centerY)` |
| Reference unit `u` | Derived | `u = min(W, H) / 100f` |
| `fontSize`, `strokeWidth`, `shadow.x/y/blur`, `cornerRadius`, `padding`, `borderWidth`, `blur`, `extrudeDepth`, `longShadowLength` | `u` units | `px = value * u` |
| `letterSpacing` | `em` | `px = letterSpacing * (fontSize * u)` |
| `lineHeight` | Unitless ratio | `px = lineHeight * (fontSize * u)` |

Because `u = min(W, H) / 100f`, typography, strokes, shadows, corner radii, and widget padding scale identically across 9:16, 9:19.3, 9:19.5, 9:20, and landscape screens.

## 3. Top-Level `preset.json` Structure

```json
{
  "schema": "solenne-face-preset",
  "schemaVersion": "1.0.0",
  "id": "preset_m4k2x9_ab12",
  "slug": "solenne-minimal",
  "name": "Solenne Minimal",
  "tags": ["minimal"],
  "createdAt": "2026-12-21T21:00:00.000Z",
  "updatedAt": "2026-12-21T21:05:00.000Z",
  "coordinateSystem": {
    "positionUnit": "percent_of_screen",
    "sizeUnit": "percent_of_screen",
    "anchor": "center",
    "scaleUnit": "u_equals_min_width_height_div_100"
  },
  "frame": {
    "presetId": "9_19_5",
    "width": 390,
    "height": 844,
    "notch": "pill"
  },
  "background": { ... },
  "fonts": [
    {
      "fontId": "instrument_serif",
      "fileName": "InstrumentSerif.ttf",
      "path": "fonts/InstrumentSerif.ttf",
      "source": "builtin"
    }
  ],
  "layouts": {
    "portrait": { "bgTransform": { ... }, "layers": [ ... ] },
    "landscape": { "bgTransform": { ... }, "layers": [ ... ] }
  },
  "thumbnail": "thumbnail.png"
}
```

## 4. `background` Object

| Field | Type | Description |
| :--- | :--- | :--- |
| `sourceType` | `"sample" \| "uploaded" \| "none"` | Origin of the HTML scene. |
| `entryFile` | `string \| null` | Relative path inside preset folder (e.g., `"background/02_tlou_part1_window.html"`). |
| `displayName` | `string` | Human-readable scene title. |
| `adjust` | `object` | `{ blur (u), brightness (%), contrast (%), saturation (%), hue (deg), grayscale (%), sepia (%), warmth (-50..50), dim (0..85 %) }`. |
| `overlays` | `object` | Color tint (`tintEnabled`, `tintColor`, `tintOpacity`, `tintBlend`), 3-stop gradient (`gradientEnabled`, `gradAngle`, `gradStartColor/Opacity`, `gradMidColor/Opacity`, `gradEndColor/Opacity`, `gradOpacity`, `gradBlend`), `vignette` (`0..100`), `grain` (`0..100`), `scanlines` (`0..100`), and progressive blur (`progBlurEnabled`, `progBlurEdge`: `"top"\|"bottom"`, `progBlurSize` %, `progBlurStrength` u). |
| `playback` | `object` | `{ paused: boolean, speed: number }`. |
| `hiddenSelectors` | `string[]` | CSS selectors inside the HTML scene to hide (`display: none !important`), e.g. `["header.hud", ".tlou-clock-block"]`. |

Each orientation (`portrait` / `landscape`) also has its own `bgTransform`:
`{ x (%), y (%), scale, rotation (deg), flipX, flipY, fit: "cover" | "contain" }`.

## 5. Layer Types (`layouts.<orient>.layers[]`)

Layers are ordered bottom-to-top (index `0` = back, last = front). Every layer shares:
`id`, `type` (`"clock" | "date" | "text" | "widget"`), `name`, `visible`, `locked`, `x`, `y`, `w`, `h`, `rotation`, `opacity`, `blendMode`.

### 5.1 Clock (`type: "clock"`)
- `layout`: `"center" | "left" | "right" | "stacked_center" | "stacked_left" | "stacked_offset" | "word_clock" | "inline_slim" | "analog_hybrid" | "split_corners"`
- `fontId`, `fontVariant`, `fontSize` (`u`), `letterSpacing` (`em`), `lineHeight`, `align`
- `hour24`, `showSeconds`, `leadingZero`, `colonStyle` (`"colon"|"dot"|"bar"|"space"|"none"`), `colonBlink`
- `parts`: `{ hours, minutes, colon, seconds }`, each `{ enabled, color, opacity, scale, weight, offsetY }`
- `effects`: full effects object (section 6)

### 5.2 Date (`type: "date"`)
- `format`: `"EEE_MMM_d" | "EEEE_MMMM_d" | "EEE_d_MMM" | "dd_MMM_yyyy" | "MM_dd_yyyy" | "yyyy_MM_dd" | "d_MMMM"`
- `uppercase`, `fontId`, `fontVariant`, `fontSize` (`u`), `letterSpacing` (`em`), `lineHeight`, `align`, `effects`

### 5.3 Free Text (`type: "text"`)
- `content`: template string supporting runtime tokens `{day}`, `{dayShort}`, `{date}`, `{month}`, `{monthShort}`, `{year}`, `{time}`, `{battery}`, `{temp}`, `{city}`
- `uppercase`, `fontId`, `fontVariant`, `fontSize` (`u`), `letterSpacing` (`em`), `lineHeight`, `align`, `effects`

### 5.4 Widget (`type: "widget"`)
- `widgetType`: `"weather" | "music" | "calendar" | "battery" | "focus" | "world_clock" | "habits" | "quote" | "date_badge" | "countdown" | "sun" | "aqi" | "todo" | "stopwatch"`
- `variant`: widget-specific layout variant id
- `material`: `"none" | "liquid" | "frost"`
- `appearance`: `"dark" | "light"`
- `refraction` (`0..48`), `dispersion` (`0..0.5`), `frostAmount` (`1..14`)
- `tintColor`, `tintOpacity`, `cornerRadius` (`u`), `borderWidth` (`u`), `borderColor`, `borderOpacity`, `shadowStrength` (`0..1`)
- `textColor`, `fontId`, `fontVariant`, `padding` (`u`)
- `dataRequirements`: `string[]` — declares which live Android data providers the widget needs (sample preview values are **never** saved in `preset.json`).

## 6. Text & Clock `effects` Object

Effects apply strictly to the glyphs themselves unless `backingEnabled` is `true`:
- **Fill**: `fillType` (`"solid"|"gradient"`), `fillColor`, `gradStart`, `gradEnd`, `gradAngle`
- **Outline / Stroke**: `strokeEnabled`, `outlineHollow` (boolean — hollow outline vs filled + outline), `strokeWidth` (`u`), `strokeColor`
- **Shadows**: `shadows` (array of up to 3 `{ enabled, x (u), y (u), blur (u), color, opacity }`)
- **Glow & Neon**: `glowEnabled`, `glowColor`, `glowIntensity` (`u`), `neonEnabled`, `neonColor`, `neonIntensity` (`u`)
- **Customizable Liquid Glass & Frosted Glass (Digits)**: `liquidGlassEnabled`, `frostedGlassEnabled`, `glassTone` (`"light"|"dark"`), `glassRefraction` (`0..48`), `glassFrost` (`0.5..12`), `glassRim` (`0..1`), `glassTintColor`, `glassTintOpacity` (`0..0.8`), `glassDispersion` (`0..0.5`)
- **Chrome & Blur**: `chromeEnabled`, `blurEnabled`, `blurAmount` (`u`)
- **3D & Depth**: `extrudeEnabled`, `extrudeDepth` (`u`), `extrudeAngle`, `extrudeColor`, `embossEnabled`, `embossStrength`, `longShadowEnabled`, `longShadowLength` (`u`), `longShadowAngle`, `longShadowColor`, `longShadowOpacity`
- **Curved text**: `curvedEnabled`, `curveRadius` (`-100..100`)
- **Readability backing**: `backingEnabled` (default `false`), `backingColor`, `backingOpacity`, `backingBlur` (`u`), `backingPadX` (`u`), `backingPadY` (`u`), `backingRadius` (`u`)

## 7. Android Rendering Notes

- **Single WebView renderer**: Matches the desktop Chromium editor 1:1 (including SVG `feDisplacementMap` Liquid Glass/Frost on both widgets and digits, CSS blend modes, curved text `<textPath>`, and HTML background element hiding via injected CSS).
- **Native Jetpack Compose over WebView**: All normalized coordinates (`x`, `y`, `w`, `h`, `u`), fonts, layouts, shadows, strokes, gradients, and widgets map directly to Compose `BoxWithConstraints` + `Canvas`. For `material: "liquid"` / `"frost"`, Android 13+ (API 33+) can replicate refraction via `RuntimeShader` (AGSL) + `RenderEffect.createRuntimeShaderEffect`, falling back to `RenderEffect.createBlurEffect` on Android 12 (API 31–32).
