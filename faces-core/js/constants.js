/* ============================================================================
   Solenne Face Maker — Constants, Fonts, Layouts, Widgets, Frame Presets
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.SCHEMA_VERSION = "1.0.0";

/* Shared Security Validators (used across editor, viewer, presets, effects, widgets) */
SFM.Security = (() => {
  const HEX_COLOR_RE = /^#(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i;
  const SAFE_ID_RE = /^[a-zA-Z0-9_-]{1,64}$/;
  const SAFE_FONT_NAME_RE = /^[a-zA-Z0-9 _-]{1,64}$/;
  const SAFE_FONT_FILE_RE = /^[a-zA-Z0-9._-]+\.(ttf|otf|woff2?)$/i;
  const SAFE_IMG_DATA_RE = /^data:image\/(?:png|jpeg|webp|gif);base64,[A-Za-z0-9+/=]+$/i;
  const SAFE_CAPTURE_DATA_RE = /^data:image\/(?:png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/i;
  const SAFE_MEDIA_DATA_RE = /^data:(?:image\/(?:png|jpeg|webp|gif)|video\/(?:mp4|webm));base64,[A-Za-z0-9+/=]+$/i;
  const SAFE_FONT_DATA_RE = /^data:font\/(?:ttf|otf|woff|woff2|sfnt);base64,[A-Za-z0-9+/=]+$/i;
  const MAX_SELECTORS = 64;
  const MAX_SELECTOR_LEN = 200;

  function escHtml(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, (c) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    }[c]));
  }

  function safeColor(c, fallback = "#ffffff") {
    if (typeof c !== "string") return fallback;
    const trimmed = c.trim();
    return HEX_COLOR_RE.test(trimmed) ? trimmed : fallback;
  }

  function clampPct(v) {
    const n = Number(v);
    if (!Number.isFinite(n)) return 0;
    return Math.max(0, Math.min(100, n));
  }

  function safeNum(v, fallback = 0, min = -Infinity, max = Infinity) {
    const n = Number(v);
    if (!Number.isFinite(n)) return fallback;
    return Math.max(min, Math.min(max, n));
  }

  let _idSeq = 0;
  function safeId(id, fallbackPrefix = "el") {
    if (typeof id === "string" && SAFE_ID_RE.test(id)) return id;
    return `${fallbackPrefix}_${++_idSeq}`;
  }

  function isSafeFontName(name) {
    return typeof name === "string" && SAFE_FONT_NAME_RE.test(name);
  }

  function isSafeFontFileName(fileName) {
    return typeof fileName === "string" && SAFE_FONT_FILE_RE.test(fileName) && !fileName.includes("..");
  }

  function isSafeRelPath(rel) {
    if (typeof rel !== "string" || !rel.length) return false;
    if (rel.includes("\0") || rel.includes("\\")) return false;
    if (rel.startsWith("/") || /^[a-zA-Z]:/.test(rel)) return false;
    const parts = rel.split("/");
    return parts.every((p) => p !== "..");
  }

  function isSafeImageDataUrl(url) {
    return typeof url === "string" && url.length <= 16 * 1024 * 1024 && SAFE_IMG_DATA_RE.test(url);
  }

  function isSafeCaptureDataUrl(url) {
    return typeof url === "string" && url.length <= 16 * 1024 * 1024 && SAFE_CAPTURE_DATA_RE.test(url);
  }

  function isSafeMediaDataUrl(url) {
    return typeof url === "string" && url.length <= 40 * 1024 * 1024 && SAFE_MEDIA_DATA_RE.test(url);
  }

  function isSafeCustomFontUrl(url) {
    if (typeof url !== "string" || !url.length || url.length > 8 * 1024 * 1024) return false;
    if (/[\0"'\\();{}\r\n]/.test(url)) return false;
    if (SAFE_FONT_DATA_RE.test(url)) return true;
    if (url.startsWith("https://appassets.androidplatform.net/custom-fonts/")) {
      const rest = url.slice("https://appassets.androidplatform.net/custom-fonts/".length);
      return rest.length > 0 && isSafeRelPath(rest) && !rest.includes("?") && !rest.includes("#");
    }
    if (url.startsWith("blob:")) {
      try {
        const u = new URL(url);
        return typeof location !== "undefined" && location.origin !== "null" && u.origin === location.origin;
      } catch {
        return false;
      }
    }
    if (url.startsWith("//") || /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(url)) return false;
    if (url.includes("..") || url.includes("\\")) return false;
    try {
      const base = (typeof location !== "undefined" && location.href) ? location.href : "http://127.0.0.1/";
      const u = new URL(url, base);
      return u.origin === new URL(base).origin;
    } catch {
      return false;
    }
  }

  function sanitizeSelector(sel) {
    if (typeof sel !== "string") return null;
    const s = sel.trim();
    if (!s.length || s.length > MAX_SELECTOR_LEN) return null;
    if (/[{};@\\\r\n\0]/.test(s)) return null;
    if (s.includes("/*") || s.includes("*/")) return null;
    if (/url\s*\(|expression\s*\(/i.test(s)) return null;
    return s;
  }

  function sanitizeSelectors(list) {
    if (!Array.isArray(list)) return [];
    const out = [];
    for (const item of list) {
      if (out.length >= MAX_SELECTORS) break;
      const clean = sanitizeSelector(item);
      if (clean && !out.includes(clean)) out.push(clean);
    }
    return out;
  }

  function isAllowedSamplePath(p) {
    if (typeof p !== "string" || !isSafeRelPath(p)) return false;
    return Array.isArray(SFM.SAMPLE_BACKGROUNDS) && SFM.SAMPLE_BACKGROUNDS.some((s) => s.path === p);
  }

  return {
    escHtml,
    safeColor,
    clampPct,
    safeNum,
    safeId,
    isSafeFontName,
    isSafeFontFileName,
    isSafeRelPath,
    isSafeImageDataUrl,
    isSafeCaptureDataUrl,
    isSafeMediaDataUrl,
    isSafeCustomFontUrl,
    sanitizeSelector,
    sanitizeSelectors,
    isAllowedSamplePath
  };
})();

/* 12 Color Swatches from clock_studio_reference.html */
SFM.COLOR_SWATCHES = [
  "#ffffff", "#f5f0e6", "#d8c3a5", "#fde047", "#fb923c", "#ff5a1f",
  "#f43f5e", "#c084fc", "#38bdf8", "#34d399", "#94a3b8", "#111111"
];

/* Curated Gradient Presets for Clock / Date / Text */
SFM.GRADIENT_PRESETS = [
  { id: "ice", name: "Ice", start: "#ffffff", end: "#7dd3fc", angle: 165 },
  { id: "sunset", name: "Sunset", start: "#fde047", end: "#f43f5e", angle: 150 },
  { id: "gold", name: "Champagne", start: "#fff7d6", end: "#c89b3c", angle: 180 },
  { id: "aurora", name: "Aurora", start: "#34d399", end: "#818cf8", angle: 135 },
  { id: "obsidian", name: "Silver Mist", start: "#f8fafc", end: "#64748b", angle: 180 },
  { id: "rose", name: "Rose Quartz", start: "#fbcfe8", end: "#a855f7", angle: 160 }
];

/* Quick Digit Finish Presets (Bottom Dock + Right Inspector) */
SFM.DIGIT_FINISHES = [
  { id: "clean", label: "Clean" },
  { id: "outline", label: "Outline" },
  { id: "gradient", label: "Gradient" },
  { id: "liquid", label: "Liquid Glass" },
  { id: "frost", label: "Frosted Glass" },
  { id: "neon", label: "Neon" },
  { id: "chrome", label: "Chrome" }
];

/* All 41 HTML backgrounds from bgs/ */
SFM.SAMPLE_BACKGROUNDS = [
  { id: "bg_01", name: "01 · Fluid Morph", path: "bgs/01 fluid_morph.html" },
  { id: "bg_02", name: "02 · TLOU Part 1 Window", path: "bgs/02 tlou-part1-window-bg.html" },
  { id: "bg_03", name: "03 · Holo Mosaic", path: "bgs/03 holo_mosaic.html" },
  { id: "bg_04", name: "04 · TLOU Part 2 Boat", path: "bgs/04 tlou-part2-boat-bg.html" },
  { id: "bg_05", name: "05 · Gradient ASCII", path: "bgs/05 gradient_ascii.html" },
  { id: "bg_06", name: "06 · Minecraft Meadow", path: "bgs/06 minecraft-meadow-bg.html" },
  { id: "bg_07", name: "07 · Denji & Reze Coffee", path: "bgs/07 denji-reze-coffee-bg.html" },
  { id: "bg_08", name: "08 · Ghost Fibers", path: "bgs/08 ghost_fibers.html" },
  { id: "bg_09", name: "09 · Spirited Away Train", path: "bgs/09 spirited-away-train-bg.html" },
  { id: "bg_10", name: "10 · CRT Warp", path: "bgs/10 crt_warp.html" },
  { id: "bg_11", name: "11 · Your Name Comet", path: "bgs/11 your-name-comet-bg.html" },
  { id: "bg_12", name: "12 · Gradient Waves", path: "bgs/12 gradient_waves.html" },
  { id: "bg_13", name: "13 · Cyberpunk Moon", path: "bgs/13 cyberpunk-edgerunners-moon-bg.html" },
  { id: "bg_14", name: "14 · Light Rays", path: "bgs/14 light_rays.html" },
  { id: "bg_15", name: "15 · Darkness Devil", path: "bgs/15 chainsawman-darkness-devil-bg.html" },
  { id: "bg_16", name: "16 · Aurora", path: "bgs/16 aurora.html" },
  { id: "bg_17", name: "17 · Jujutsu Kaisen", path: "bgs/17 jujutsu-kaisen-bg.html" },
  { id: "bg_18", name: "18 · Orb", path: "bgs/18 orb.html" },
  { id: "bg_19", name: "19 · Death Note L", path: "bgs/19 death-note-l-bg.html" },
  { id: "bg_20", name: "20 · Ballpit", path: "bgs/20 ballpit.html" },
  { id: "bg_21", name: "21 · Naruto Dojutsu", path: "bgs/21 naruto-dojutsu-bg.html" },
  { id: "bg_22", name: "22 · Topography", path: "bgs/22 topography_background.html" },
  { id: "bg_23", name: "23 · Demon Slayer Hinokami", path: "bgs/23 demon-slayer-hinokami-bg.html" },
  { id: "bg_24", name: "24 · Evangelion", path: "bgs/24 evangelion-bg.html" },
  { id: "bg_25", name: "25 · Ink Ridges", path: "bgs/25 ink_ridges.html" },
  { id: "bg_26", name: "26 · Living Museum Art", path: "bgs/26 living-museum-art-bg.html" },
  { id: "bg_27", name: "27 · Pixel Kitchen 24h", path: "bgs/27 16_9_pixel_art_kitchen_24_hour_loop.html" },
  { id: "bg_28", name: "28 · Sunlit Balcony 24h", path: "bgs/28 16_9_sunlit_balcony_plant_24_hour_loop.html" },
  { id: "bg_29", name: "29 · Ridgeline Dither", path: "bgs/29 ridgeline_dither.html" },
  { id: "bg_30", name: "30 · Koi Pond Water", path: "bgs/30 koi_pond_water.html" },
  { id: "bg_31", name: "31 · Weather Sky Shader", path: "bgs/31 weather_sky_shader.html" },
  { id: "bg_32", name: "32 · Coastal Hydrangeas", path: "bgs/32 after_the_rain_coastal_hydrangeas_dog.html" },
  { id: "bg_33", name: "33 · Alpine Meadow", path: "bgs/33 alpine_meadow_pixel_art_background.html" },
  { id: "bg_34", name: "34 · Castle Valley", path: "bgs/34 castle_valley_living_pixel_landscape.html" },
  { id: "bg_35", name: "35 · Cozy Winter Room", path: "bgs/35 cozy_winter_room_living_pixel_scene.html" },
  { id: "bg_36", name: "36 · Lakeside Wildflower", path: "bgs/36 lakeside_wildflower_meadow_pixel_art_background.html" },
  { id: "bg_37", name: "37 · Sakura Dusk Alley", path: "bgs/37 sakura_dusk_alley_living_landscape_pixel_scene.html" },
  { id: "bg_38", name: "38 · Sakura River Bridge", path: "bgs/38 sakura_river_bridge_living_pixel_scene.html" },
  { id: "bg_39", name: "39 · AoT Shiganshina 24h", path: "bgs/39 solenne_attack_on_titan_shiganshina_24h.html" },
  { id: "bg_40", name: "40 · Pixel Ramen Street", path: "bgs/40 solenne_pixel_ramen_street_background.html" },
  { id: "bg_41", name: "41 · Yanagibashi Canal", path: "bgs/41 solenne_yanagibashi_canal_night_background.html" }
];

/* Phone frame aspect ratio presets (dimensions are logical reference ratios) */
SFM.FRAME_PRESETS = [
  { id: "9_19_5", name: "9:19.5 Flagship", w: 390, h: 844, notch: "pill" },
  { id: "9_20", name: "9:20 Tall Android", w: 412, h: 915, notch: "punch" },
  { id: "9_19_3", name: "9:19.3 Redmi / Mid", w: 360, h: 772, notch: "punch" },
  { id: "9_16", name: "9:16 Classic", w: 360, h: 640, notch: "none" },
  { id: "10_16", name: "10:16 Tablet", w: 500, h: 800, notch: "none" },
  { id: "custom", name: "Custom Size", w: 400, h: 860, notch: "punch" }
];

/* All 21 built-in font families from clock_studio_reference.html */
SFM.BUILTIN_FONTS = [
  {
    id: "solenne_stencil", name: "Solenne Stencil", family: "'Outfit', sans-serif",
    tag: "Bespoke · Vector Cuts", special: "stencil", source: "google",
    variants: [
      { id: "800", label: "Bold Cut", weight: 800, style: "normal" },
      { id: "900", label: "Heavy Cut", weight: 900, style: "normal" }
    ]
  },
  {
    id: "solenne_rails", name: "Solenne Rails", family: "'Outfit', sans-serif",
    tag: "Bespoke · Double Stroke", special: "rails", source: "google",
    variants: [
      { id: "thin", label: "Thin Rails", weight: 500, style: "normal" },
      { id: "bold", label: "Bold Rails", weight: 800, style: "normal" }
    ]
  },
  {
    id: "newsreader", name: "Newsreader", family: "'Newsreader', 'Instrument Serif', Georgia, serif",
    tag: "Local · SIL OFL Serif", source: "local",
    files: ["fonts/Newsreader.ttf", "fonts/Newsreader-Italic.ttf"],
    variants: [
      { id: "400", label: "Regular", weight: 400, style: "normal" },
      { id: "500", label: "Medium", weight: 500, style: "normal" },
      { id: "600", label: "Semibold", weight: 600, style: "normal" },
      { id: "700", label: "Bold", weight: 700, style: "normal" },
      { id: "800", label: "ExtraBold", weight: 800, style: "normal" },
      { id: "400i", label: "Italic", weight: 400, style: "italic" },
      { id: "700i", label: "Bold Italic", weight: 700, style: "italic" }
    ]
  },
  {
    id: "instrument_serif", name: "Instrument Serif", family: "'Instrument Serif', Georgia, serif",
    tag: "Local · Editorial", source: "local",
    files: ["fonts/InstrumentSerif.ttf", "fonts/InstrumentSerif-Italic.ttf"],
    variants: [
      { id: "400", label: "Regular", weight: 400, style: "normal" },
      { id: "400i", label: "Italic", weight: 400, style: "italic" }
    ]
  },
  {
    id: "inter", name: "Inter", family: "'Inter', sans-serif",
    tag: "Local · SIL OFL Variable", source: "local",
    files: ["fonts/Inter.ttf"],
    variants: [
      { id: "400", label: "Regular", weight: 400, style: "normal" },
      { id: "500", label: "Medium", weight: 500, style: "normal" },
      { id: "600", label: "Semibold", weight: 600, style: "normal" },
      { id: "700", label: "Bold", weight: 700, style: "normal" },
      { id: "800", label: "ExtraBold", weight: 800, style: "normal" },
      { id: "900", label: "Black", weight: 900, style: "normal" }
    ]
  },
  {
    id: "outfit", name: "Outfit", family: "'Outfit', sans-serif",
    tag: "Google · 8 Weights", source: "google",
    variants: [
      { id: "200", label: "ExtraLight", weight: 200, style: "normal" },
      { id: "300", label: "Light", weight: 300, style: "normal" },
      { id: "400", label: "Regular", weight: 400, style: "normal" },
      { id: "500", label: "Medium", weight: 500, style: "normal" },
      { id: "600", label: "Semibold", weight: 600, style: "normal" },
      { id: "700", label: "Bold", weight: 700, style: "normal" },
      { id: "800", label: "ExtraBold", weight: 800, style: "normal" },
      { id: "900", label: "Black", weight: 900, style: "normal" }
    ]
  },
  {
    id: "inter_black", name: "Inter 24pt", family: "'Inter 24pt Black', 'Inter', sans-serif",
    tag: "Local + Google", source: "local",
    files: ["fonts/Inter24ptBlack.ttf"],
    variants: [
      { id: "400", label: "Regular", weight: 400, style: "normal", familyOverride: "'Inter', sans-serif" },
      { id: "600", label: "Semibold", weight: 600, style: "normal", familyOverride: "'Inter', sans-serif" },
      { id: "700", label: "Bold", weight: 700, style: "normal", familyOverride: "'Inter', sans-serif" },
      { id: "900", label: "24pt Black", weight: 900, style: "normal", familyOverride: "'Inter 24pt Black', 'Inter', sans-serif" }
    ]
  },
  {
    id: "tlou", name: "The Last Of Us", family: "'The Last Of Us', sans-serif",
    tag: "Local · 3 Versions", source: "local",
    files: ["fonts/TheLastOfUs.ttf", "fonts/TheLastOfUsRough.ttf", "fonts/TheLastOfUsExtreme.ttf"],
    variants: [
      { id: "clean", label: "Clean", weight: 400, style: "normal", familyOverride: "'The Last Of Us', sans-serif" },
      { id: "rough", label: "Rough", weight: 400, style: "normal", familyOverride: "'The Last Of Us Rough', sans-serif" },
      { id: "extreme", label: "Extreme", weight: 400, style: "normal", familyOverride: "'The Last Of Us Extreme', sans-serif" }
    ]
  },
  {
    id: "minecraft", name: "Minecraft", family: "'Minecraft', monospace", tag: "Local · Pixel", source: "local",
    files: ["fonts/Minecraft.ttf"],
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "american_captain", name: "American Captain", family: "'American Captain', sans-serif", tag: "Local · Display", source: "local",
    files: ["fonts/AmericanCaptain.otf"],
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "niagara_solid", name: "Niagara Solid", family: "'Niagara Solid', sans-serif", tag: "Local · Condensed", source: "local",
    files: ["fonts/NiagaraSolid.ttf"],
    variants: [{ id: "400", label: "Solid", weight: 400, style: "normal" }]
  },
  {
    id: "vellane", name: "Vellane", family: "'Vellane', serif", tag: "Local · Display Serif", source: "local",
    files: ["fonts/Vellane.otf"],
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "tempting", name: "Tempting", family: "'Tempting', serif", tag: "Local · Script", source: "local",
    files: ["fonts/Tempting.otf"],
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "seniors", name: "Seniors", family: "'Seniors', sans-serif", tag: "Local · Retro", source: "local",
    files: ["fonts/Seniors.otf"],
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "breaking", name: "Breaking", family: "'Breaking', sans-serif", tag: "Local · Stylized", source: "local",
    files: ["fonts/Breaking.ttf"],
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "square_sans_7", name: "Square Sans Serif 7", family: "'Square Sans Serif 7', monospace", tag: "Local · Tech Mono", source: "local",
    files: ["fonts/SquareSansSerif7.ttf"],
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "redaction_50", name: "Redaction 50", family: "'Redaction 50', Georgia, serif", tag: "Local · Editorial", source: "local",
    variants: [
      { id: "400", label: "Regular", weight: 400, style: "normal" },
      { id: "400i", label: "Italic", weight: 400, style: "italic" },
      { id: "700", label: "Bold", weight: 700, style: "normal" }
    ]
  },
  {
    id: "ndot_57", name: "Ndot 57", family: "'Ndot 57', monospace", tag: "Local · Dot Matrix", source: "local",
    variants: [
      { id: "400", label: "Regular", weight: 400, style: "normal" }
    ]
  },
  {
    id: "anton", name: "Anton", family: "'Anton', sans-serif", tag: "Local · Condensed", source: "local",
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  },
  {
    id: "lobster", name: "Lobster", family: "'Lobster', cursive", tag: "Local · Script", source: "local",
    variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
  }
];

/* All 10 Clock Layouts from clock_studio_reference.html */
SFM.CLOCK_LAYOUTS = [
  { id: "center", name: "Center" },
  { id: "left", name: "Left" },
  { id: "right", name: "Right" },
  { id: "stacked_center", name: "Stacked" },
  { id: "stacked_left", name: "Stack Left" },
  { id: "stacked_offset", name: "Offset" },
  { id: "word_clock", name: "Words" },
  { id: "inline_slim", name: "Inline" },
  { id: "analog_hybrid", name: "Hybrid" },
  { id: "split_corners", name: "Split" }
];

SFM.DATE_FORMATS = [
  { id: "EEE_MMM_d", label: "Tue, Dec 22" },
  { id: "EEEE_MMMM_d", label: "Tuesday, December 22" },
  { id: "EEE_d_MMM", label: "Tue 22 Dec" },
  { id: "dd_MMM_yyyy", label: "22 Dec 2026" },
  { id: "MM_dd_yyyy", label: "12/22/2026" },
  { id: "yyyy_MM_dd", label: "2026.12.22" },
  { id: "d_MMMM", label: "22 December" }
];

SFM.COLON_STYLES = [
  { id: "colon", label: "Colon (:)", char: ":" },
  { id: "dot", label: "Dot (·)", char: "·" },
  { id: "bar", label: "Bar (|)", char: "|" },
  { id: "space", label: "Space", char: " " },
  { id: "none", label: "None", char: "" }
];

SFM.BLEND_MODES = [
  "normal", "screen", "overlay", "soft-light", "hard-light",
  "multiply", "lighten", "darken", "difference", "exclusion", "color-dodge"
];

/* 5 Widget Size Presets (normalized % of screen) */
SFM.WIDGET_SIZE_PRESETS = [
  { id: "micro", label: "1×1", w: 28, h: 11 },
  { id: "pill", label: "2×1", w: 48, h: 9.5 },
  { id: "square", label: "2×2", w: 44, h: 19 },
  { id: "strip", label: "4×1", w: 86, h: 10.5 },
  { id: "card", label: "4×2", w: 86, h: 21 }
];

/* Widget Picker Sections (displayed in this exact order) */
SFM.WIDGET_CATEGORIES = [
  "Time & Weather",
  "Media & Audio",
  "System & Battery",
  "Productivity",
  "Lifestyle"
];

/* 20 Minimal Glass Widgets grouped by category */
SFM.WIDGET_CATALOG = [
  /* ── Time & Weather ── */
  {
    id: "weather", name: "Weather", category: "Time & Weather", defaultW: 48, defaultH: 10,
    dataRequirements: ["weather.current", "weather.hourly", "weather.location"],
    variants: [
      { id: "pill", name: "Minimal Pill" },
      { id: "hourly", name: "Hourly Strip" },
      { id: "telemetry", name: "Telemetry Pro" },
      { id: "editorial", name: "Editorial Mono" }
    ]
  },
  {
    id: "date_badge", name: "Date Pill", category: "Time & Weather", defaultW: 48, defaultH: 7.5,
    dataRequirements: ["time.date"],
    variants: [
      { id: "clean", name: "Clean Pill" },
      { id: "stack", name: "Weekday Stack" },
      { id: "yearbar", name: "Year Progress" }
    ]
  },
  {
    id: "world_clock", name: "World Clock", category: "Time & Weather", defaultW: 84, defaultH: 9,
    dataRequirements: ["time.zones"],
    variants: [
      { id: "cities", name: "3-City Strip" },
      { id: "dual", name: "Dual Split" },
      { id: "utc", name: "Zulu / UTC" }
    ]
  },
  {
    id: "analog_dial", name: "Analog Dial", category: "Time & Weather", defaultW: 32, defaultH: 15,
    dataRequirements: ["time.current"],
    variants: [
      { id: "minimal", name: "Minimal Dial" },
      { id: "roman", name: "Indexed + Digital" }
    ]
  },
  {
    id: "sun", name: "Sunrise / Sunset", category: "Time & Weather", defaultW: 48, defaultH: 10,
    dataRequirements: ["astronomy.sunrise", "astronomy.sunset", "astronomy.solarProgress"],
    variants: [
      { id: "arc", name: "Solar Arc" },
      { id: "pill", name: "Next Event Pill" },
      { id: "dual", name: "Rise & Set Split" }
    ]
  },
  {
    id: "moon_phase", name: "Moon Phase", category: "Time & Weather", defaultW: 48, defaultH: 10,
    dataRequirements: ["astronomy.moonPhase", "astronomy.moonIllumination"],
    variants: [
      { id: "card", name: "Lunar Card" },
      { id: "pill", name: "Compact Pill" }
    ]
  },
  {
    id: "aqi", name: "Air Quality", category: "Time & Weather", defaultW: 48, defaultH: 9.5,
    dataRequirements: ["environment.aqi", "environment.pm25", "environment.category"],
    variants: [
      { id: "badge", name: "Index Badge" },
      { id: "bar", name: "Spectrum Bar" },
      { id: "detail", name: "PM2.5 Detail" }
    ]
  },

  /* ── Media & Audio ── */
  {
    id: "music", name: "Music Player", category: "Media & Audio", defaultW: 86, defaultH: 11,
    dataRequirements: ["media.activeTrack", "media.playbackState"],
    variants: [
      { id: "bar", name: "Compact Bar" },
      { id: "vinyl", name: "Spinning Vinyl" },
      { id: "lyrics", name: "Lyrics Card" },
      { id: "waveform", name: "Live Waveform" }
    ]
  },
  {
    id: "now_playing_art", name: "Now Playing Card", category: "Media & Audio", defaultW: 54, defaultH: 12,
    dataRequirements: ["media.activeTrack", "media.artwork", "media.playbackState"],
    variants: [
      { id: "tile", name: "Art Tile" },
      { id: "ring", name: "Progress Ring" }
    ]
  },

  /* ── System & Battery ── */
  {
    id: "battery", name: "Battery", category: "System & Battery", defaultW: 84, defaultH: 12,
    dataRequirements: ["device.battery", "companion.pcStatus"],
    variants: [
      { id: "rings", name: "Ring Gauges" },
      { id: "strip", name: "Device Bars" },
      { id: "bar", name: "Charge Card" }
    ]
  },
  {
    id: "pc_telemetry", name: "PC Telemetry", category: "System & Battery", defaultW: 86, defaultH: 12.5,
    dataRequirements: ["pc.cpu", "pc.gpu", "pc.ram", "pc.temps"],
    variants: [
      { id: "rings", name: "CPU · GPU · RAM Rings" },
      { id: "bars", name: "Telemetry Bars" },
      { id: "compact", name: "Compact Pill" }
    ]
  },
  {
    id: "network", name: "Network Speed", category: "System & Battery", defaultW: 54, defaultH: 10,
    dataRequirements: ["pc.networkDown", "pc.networkUp", "pc.pingMs"],
    variants: [
      { id: "dual", name: "Down / Up Split" },
      { id: "graph", name: "Sparkline Card" },
      { id: "pill", name: "Minimal Pill" }
    ]
  },
  {
    id: "notifications", name: "Notifications", category: "System & Battery", defaultW: 84, defaultH: 12,
    dataRequirements: ["device.notifications"],
    variants: [
      { id: "card", name: "Alert Stack" },
      { id: "badge", name: "Unread Pill" }
    ]
  },

  /* ── Productivity ── */
  {
    id: "calendar", name: "Calendar", category: "Productivity", defaultW: 84, defaultH: 10,
    dataRequirements: ["calendar.upcomingEvents"],
    variants: [
      { id: "next", name: "Next Event" },
      { id: "agenda", name: "2-Row Agenda" },
      { id: "daytile", name: "Big Day Tile" }
    ]
  },
  {
    id: "focus", name: "Focus Timer", category: "Productivity", defaultW: 48, defaultH: 10,
    dataRequirements: ["focus.timerState"],
    variants: [
      { id: "pill", name: "Deep Work Pill" },
      { id: "ring", name: "Progress Ring" },
      { id: "minimal", name: "Mono Counter" }
    ]
  },
  {
    id: "todo", name: "To-Do", category: "Productivity", defaultW: 84, defaultH: 13,
    dataRequirements: ["tasks.pendingItems"],
    variants: [
      { id: "list", name: "3-Item Checklist" },
      { id: "compact", name: "Next Task Pill" },
      { id: "progress", name: "Done Counter" }
    ]
  },
  {
    id: "countdown", name: "Countdown", category: "Productivity", defaultW: 48, defaultH: 10,
    dataRequirements: ["countdown.targetDate", "countdown.label"],
    variants: [
      { id: "days", name: "Days Left" },
      { id: "detailed", name: "D · H · M Strip" },
      { id: "bar", name: "Progress Bar" }
    ]
  },
  {
    id: "stopwatch", name: "Stopwatch", category: "Productivity", defaultW: 48, defaultH: 10,
    dataRequirements: ["stopwatch.state"],
    variants: [
      { id: "pill", name: "Minimal Pill" },
      { id: "laps", name: "Lap Strip" },
      { id: "minimal", name: "Mono Chrono" }
    ]
  },

  /* ── Lifestyle ── */
  {
    id: "habits", name: "Daily Habits", category: "Lifestyle", defaultW: 84, defaultH: 10,
    dataRequirements: ["habits.todayProgress"],
    variants: [
      { id: "dots", name: "Check Dots" },
      { id: "rings", name: "Mini Rings" },
      { id: "streak", name: "Streak Pill" }
    ]
  },
  {
    id: "quote", name: "Editorial Quote", category: "Lifestyle", defaultW: 84, defaultH: 9,
    dataRequirements: ["quote.daily"],
    variants: [
      { id: "serif", name: "Italic Serif" },
      { id: "accent", name: "Accent Bar" },
      { id: "mono", name: "Typewriter" }
    ]
  }
];

/* Sample preview data — ONLY used for editor preview, NEVER saved in preset.json */
SFM.SAMPLE_DATA = {
  weather: { temp: "24°", hi: "28°", lo: "19°", cond: "Clear Dusk", city: "Mumbai", hum: "62%", wind: "11 km/h", hourly: [["19h", "24°"], ["20h", "23°"], ["21h", "22°"], ["22h", "21°"]] },
  music: { title: "Nights", artist: "Frank Ocean", elapsed: "2:14", total: "5:07", pct: 44, lyric: "Every night fucks every day up" },
  calendar: { nextTitle: "Design Review", nextTime: "10:30", inMin: "in 24m", secondTitle: "Solenne Sync", secondTime: "14:00" },
  battery: { phone: 84, pc: 92, buds: 38, charging: true },
  pcTelemetry: { cpu: 24, cpuTemp: 58, gpu: 41, gpuTemp: 62, ramPct: 68, ramText: "11.4G" },
  network: { down: "142.8", up: "28.4", ping: "14ms", points: [18, 34, 29, 52, 46, 68, 58, 74, 62, 82] },
  notifications: { unread: 3, items: [{ app: "Discord", text: "New message in #design", time: "2m" }, { app: "Solenne", text: "Redmi 8 connected", time: "9m" }] },
  moon: { phase: "Waxing Gibbous", illum: 78, nextFull: "Full in 4d" },
  focus: { label: "Deep Work", remaining: "24:18", pct: 68 },
  worldClock: [
    { city: "MUM", offset: 330 },
    { city: "LDN", offset: 0 },
    { city: "TYO", offset: 540 }
  ],
  habits: [
    { name: "Read", done: true },
    { name: "Walk", done: true },
    { name: "Code", done: true },
    { name: "Water", done: false }
  ],
  quote: { text: "Simplicity is about subtracting the obvious and adding the meaningful.", author: "John Maeda" },
  countdown: { label: "Launch Day", days: 14, hours: 6, mins: 42, pct: 72 },
  sun: { nextType: "Sunset", nextTime: "18:09", rise: "07:08", set: "18:09", progress: 0.74 },
  aqi: { index: 42, category: "Good", pm25: "9.8 µg/m³", color: "#34d399" },
  todo: [
    { text: "Export Solenne preset pack", done: true },
    { text: "Test 9:20 & 9:16 scaling", done: false },
    { text: "Verify Liquid Glass rim", done: false }
  ],
  stopwatch: { display: "00:14.82", lap: "Lap 2 · 00:06.40" }
};

/* Default factories */
SFM.defaultEffects = function () {
  return {
    fillType: "solid",            // "solid" | "gradient"
    fillColor: "#ffffff",
    gradStart: "#ffffff",
    gradEnd: "#7dd3fc",
    gradAngle: 165,
    strokeEnabled: false,
    outlineHollow: false,         // true = hollow outlined digits
    strokeWidth: 0.55,            // u units
    strokeColor: "#ffffff",
    shadows: [
      { enabled: true, x: 0, y: 0.8, blur: 3.2, color: "#000000", opacity: 0.45 },
      { enabled: false, x: 0, y: 2.0, blur: 6.0, color: "#000000", opacity: 0.35 },
      { enabled: false, x: 0, y: 0, blur: 1.5, color: "#ffffff", opacity: 0.25 }
    ],
    glowEnabled: false,
    glowColor: "#ffffff",
    glowIntensity: 3.5,
    neonEnabled: false,
    neonColor: "#38bdf8",
    neonIntensity: 3.0,
    chromeEnabled: false,
    /* Customizable Liquid Glass & Frosted Glass on digits */
    liquidGlassEnabled: false,
    frostedGlassEnabled: false,
    glassRefraction: 22,          // 0..48
    glassFrost: 4.5,              // 0.5..12
    glassRim: 0.72,               // 0..1
    glassTintColor: "#ffffff",
    glassTintOpacity: 0.22,       // 0..0.8
    glassDispersion: 0.16,        // 0..0.5
    glassTone: "light",           // "light" | "dark"
    blurEnabled: false,
    blurAmount: 0.4,
    extrudeEnabled: false,
    extrudeDepth: 1.4,
    extrudeAngle: 135,
    extrudeColor: "#111111",
    embossEnabled: false,
    embossStrength: 0.5,
    longShadowEnabled: false,
    longShadowLength: 5.0,
    longShadowAngle: 135,
    longShadowColor: "#000000",
    longShadowOpacity: 0.32,
    curvedEnabled: false,
    curveRadius: 42,
    backingEnabled: false,        // OFF by default: effects apply strictly to letters
    backingColor: "#000000",
    backingOpacity: 0.32,
    backingBlur: 2.0,
    backingPadX: 3.0,
    backingPadY: 1.6,
    backingRadius: 3.0
  };
};

SFM.defaultPartStyle = function () {
  return { enabled: false, color: "#ffffff", opacity: 1, scale: 1, weight: 0, offsetY: 0 };
};

SFM.defaultBgTransform = function () {
  return { x: 0, y: 0, scale: 1, rotation: 0, flipX: false, flipY: false, fit: "cover" };
};

SFM.defaultBgAdjust = function () {
  return { blur: 0, brightness: 100, contrast: 100, saturation: 100, hue: 0, grayscale: 0, sepia: 0, warmth: 0, dim: 12 };
};

SFM.defaultBgOverlays = function () {
  return {
    tintEnabled: false, tintColor: "#0a0e1a", tintOpacity: 0.25, tintBlend: "multiply",
    gradientEnabled: true, gradAngle: 180,
    gradStartColor: "#000000", gradStartOpacity: 0.35,
    gradMidColor: "#000000", gradMidOpacity: 0,
    gradEndColor: "#000000", gradEndOpacity: 0.45,
    gradOpacity: 0.85, gradBlend: "normal",
    vignette: 22, grain: 0,
    progBlurEnabled: false, progBlurEdge: "bottom", progBlurSize: 32, progBlurStrength: 2.2,
    scanlines: 0
  };
};

SFM.createClockLayer = function (id) {
  return {
    id: id || "layer_clock",
    type: "clock",
    name: "Clock",
    visible: true,
    locked: false,
    x: 50, y: 23, w: 84, h: 20, rotation: 0,
    opacity: 1, blendMode: "normal",
    layout: "center",
    fontId: "outfit", fontVariant: "700", fontSize: 22,
    letterSpacing: -0.02, lineHeight: 0.94, align: "center",
    hour24: false, showSeconds: false, leadingZero: true,
    colonStyle: "colon", colonBlink: false,
    parts: {
      hours: SFM.defaultPartStyle(),
      minutes: SFM.defaultPartStyle(),
      colon: SFM.defaultPartStyle(),
      seconds: SFM.defaultPartStyle()
    },
    effects: SFM.defaultEffects()
  };
};

SFM.createDateLayer = function (id) {
  const fx = SFM.defaultEffects();
  fx.shadows[0] = { enabled: true, x: 0, y: 0.4, blur: 1.8, color: "#000000", opacity: 0.45 };
  return {
    id: id || "layer_date",
    type: "date",
    name: "Date",
    visible: true,
    locked: false,
    x: 50, y: 12.5, w: 76, h: 5.5, rotation: 0,
    opacity: 0.9, blendMode: "normal",
    format: "EEE_MMM_d", uppercase: true,
    fontId: "outfit", fontVariant: "500", fontSize: 3.8,
    letterSpacing: 0.14, lineHeight: 1.1, align: "center",
    effects: fx
  };
};

SFM.createTextLayer = function (id, text) {
  const fx = SFM.defaultEffects();
  fx.shadows[0] = { enabled: true, x: 0, y: 0.4, blur: 1.8, color: "#000000", opacity: 0.45 };
  return {
    id: id || ("layer_text_" + Math.random().toString(36).slice(2, 7)),
    type: "text",
    name: "Text",
    visible: true,
    locked: false,
    x: 50, y: 36, w: 72, h: 6, rotation: 0,
    opacity: 0.92, blendMode: "normal",
    content: text || "{day} · {battery}", uppercase: false,
    fontId: "instrument_serif", fontVariant: "400i", fontSize: 4.6,
    letterSpacing: 0.02, lineHeight: 1.15, align: "center",
    effects: fx
  };
};

SFM.createWidgetLayer = function (widgetType, id) {
  const meta = SFM.WIDGET_CATALOG.find((w) => w.id === widgetType) || SFM.WIDGET_CATALOG[0];
  return {
    id: id || ("layer_widget_" + Math.random().toString(36).slice(2, 7)),
    type: "widget",
    widgetType: meta.id,
    name: meta.name,
    visible: true,
    locked: false,
    x: 50, y: 80, w: meta.defaultW, h: meta.defaultH, rotation: 0,
    opacity: 1, blendMode: "normal",
    variant: meta.variants[0].id,
    material: "liquid",
    appearance: "dark",
    refraction: 24, dispersion: 0.16, frostAmount: 4.5,
    tintColor: "#ffffff", tintOpacity: 0.06,
    cornerRadius: 5.5, borderWidth: 0.22, borderColor: "#ffffff", borderOpacity: 0.18,
    shadowStrength: 0.35, textColor: "#ffffff",
    fontId: "inter", fontVariant: "500", padding: 2.6,
    dataRequirements: [...meta.dataRequirements]
  };
};

SFM.createDefaultPreset = function (name) {
  const clock = SFM.createClockLayer("layer_clock");
  const date = SFM.createDateLayer("layer_date");
  const weather = SFM.createWidgetLayer("weather", "layer_weather");
  weather.x = 50; weather.y = 83; weather.w = 84; weather.h = 10.5; weather.variant = "hourly";

  const lsClock = JSON.parse(JSON.stringify(clock));
  lsClock.x = 32; lsClock.y = 48; lsClock.w = 48; lsClock.h = 36; lsClock.fontSize = 24;
  const lsDate = JSON.parse(JSON.stringify(date));
  lsDate.x = 32; lsDate.y = 26; lsDate.w = 44; lsDate.h = 10; lsDate.fontSize = 4.2;
  const lsWeather = JSON.parse(JSON.stringify(weather));
  lsWeather.x = 74; lsWeather.y = 50; lsWeather.w = 38; lsWeather.h = 26;

  return {
    schemaVersion: SFM.SCHEMA_VERSION,
    id: "preset_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 6),
    name: name || "Untitled Face",
    tags: ["minimal"],
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
    frame: { presetId: "9_19_5", width: 390, height: 844, notch: "pill" },
    background: {
      sourceType: "sample",
      entryPath: "bgs/01 fluid_morph.html",
      displayName: "01 · Fluid Morph",
      files: null,
      adjust: SFM.defaultBgAdjust(),
      overlays: SFM.defaultBgOverlays(),
      playback: { paused: false, speed: 1 },
      hiddenSelectors: []
    },
    layouts: {
      portrait: { bgTransform: SFM.defaultBgTransform(), layers: [date, clock, weather] },
      landscape: { bgTransform: SFM.defaultBgTransform(), layers: [lsDate, lsClock, lsWeather] }
    },
    customFonts: []
  };
};
