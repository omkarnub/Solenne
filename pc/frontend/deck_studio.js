/* ============================================================================
   Solenne Deck Studio v3 — Pure Monochrome Intelligent 4×3 Grid Engine
   - Unified 4×3 canvas: place Sliders (Vertical or Horizontal) OR Buttons anywhere
   - True Blank Canvas support (zero forced sliders or auto-injected tiles)
   - Zero colors / no color picker — strict obsidian monochrome
   - Full MacDock-style System Activities library with bespoke monochrome SVGs
   - MacDock-style Installed Windows Apps scanner with real icons
   - Interactive physical keyboard shortcut recorder + Multi-Step Macro builder
   ============================================================================ */
(function () {
  "use strict";

  const invoke =
    window.__TAURI__?.core?.invoke ||
    window.__TAURI__?.tauri?.invoke ||
    (async () => {
      throw new Error("Tauri IPC unavailable");
    });

  const COLS = 4;
  const ROWS = 3;

  // ── 45+ Bespoke Pure Monochrome SVGs (24x24, stroke 1.8) ──────────────────
  const ICONS = {
    sun: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2.5M12 19.5V22M4.93 4.93l1.77 1.77M17.3 17.3l1.77 1.77M2 12h2.5M19.5 12H22M4.93 19.07l1.77-1.77M17.3 6.7l1.77-1.77"/></svg>',
    brightness_up: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="10" cy="12" r="3.5"/><path d="M10 4v1.8M10 18.2V20M3.8 12H2M18 12h-1.8M5.6 7.6 4.3 6.3M14.4 16.4l1.3 1.3M5.6 16.4l-1.3 1.3M14.4 7.6l1.3-1.3M19 6v6M16 9h6"/></svg>',
    brightness_down: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="10" cy="12" r="3.5"/><path d="M10 4v1.8M10 18.2V20M3.8 12H2M5.6 7.6 4.3 6.3M5.6 16.4l-1.3 1.3M16 12h6"/></svg>',
    moon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/></svg>',
    vol: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.5 8.5a5 5 0 0 1 0 7M18.8 5.2a9.5 9.5 0 0 1 0 13.6"/></svg>',
    vol_up: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="10 5 5 9 2 9 2 15 5 15 10 19 10 5"/><path d="M14 9.5a3.5 3.5 0 0 1 0 5M19 9v6M16 12h6"/></svg>',
    vol_down: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="10 5 5 9 2 9 2 15 5 15 10 19 10 5"/><path d="M15 12h6"/></svg>',
    vol_mute: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><line x1="22" y1="9" x2="16" y2="15"/><line x1="16" y1="9" x2="22" y2="15"/></svg>',
    mic: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 10v2a7 7 0 0 0 14 0v-2M12 19v3M8 22h8"/></svg>',
    headphones: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M3 18v-6a9 9 0 0 1 18 0v6"/><path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/></svg>',
    play: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="6 4 16 12 6 20 6 4"/><line x1="19" y1="5" x2="19" y2="19"/></svg>',
    skip_next: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="5 4 15 12 5 20 5 4"/><line x1="19" y1="5" x2="19" y2="19"/></svg>',
    skip_prev: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="19 20 9 12 19 4 19 20"/><line x1="5" y1="19" x2="5" y2="5"/></svg>',
    battery: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="7" width="18" height="10" rx="2"/><line x1="22" y1="11" x2="22" y2="13"/><rect x="5" y="10" width="9" height="4" rx="0.5" fill="currentColor" stroke="none"/></svg>',
    battery_saver: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="7" width="18" height="10" rx="2"/><line x1="22" y1="11" x2="22" y2="13"/><path d="M9 14c1-2.5 3.5-3.5 5.5-3.5-.5 2.5-2 4-4.5 4"/></svg>',
    battery_balanced: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="7" width="18" height="10" rx="2"/><line x1="22" y1="11" x2="22" y2="13"/><line x1="6" y1="12" x2="14" y2="12"/><circle cx="10" cy="12" r="2"/></svg>',
    battery_perf: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="7" width="18" height="10" rx="2"/><line x1="22" y1="11" x2="22" y2="13"/><polygon points="12 9 8.5 12.5 11 12.5 10 15.5 13.5 12 11 12 12 9" fill="currentColor" stroke="none"/></svg>',
    display_off: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="3" width="20" height="14" rx="2"/><path d="M8 21h8M12 17v4M4 4l16 12"/></svg>',
    monitor: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="3" width="20" height="14" rx="2"/><path d="M8 21h8M12 17v4"/></svg>',
    lock: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="11" width="16" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/></svg>',
    sleep: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h6l-6 7h6"/><path d="M13 11h7l-7 8h7"/></svg>',
    hibernate: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>',
    signout: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/></svg>',
    restart: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/></svg>',
    power: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M12 2v10"/><path d="M18.36 6.64a9 9 0 1 1-12.73 0"/></svg>',
    desktop: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="14" rx="2"/><line x1="3" y1="14" x2="21" y2="14"/><line x1="9" y1="20" x2="15" y2="20"/></svg>',
    task_view: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="8" height="7" rx="1.5"/><rect x="13" y="4" width="8" height="7" rx="1.5"/><rect x="3" y="13" width="8" height="7" rx="1.5"/><rect x="13" y="13" width="8" height="7" rx="1.5"/></svg>',
    desktop_prev: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><polyline points="13 9 10 12 13 15"/></svg>',
    desktop_next: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><polyline points="11 9 14 12 11 15"/></svg>',
    snap_left: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><line x1="12" y1="4" x2="12" y2="20"/><rect x="5.5" y="6.5" width="4" height="11" rx="0.8" fill="currentColor" stroke="none"/></svg>',
    snap_right: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><line x1="12" y1="4" x2="12" y2="20"/><rect x="14.5" y="6.5" width="4" height="11" rx="0.8" fill="currentColor" stroke="none"/></svg>',
    maximize: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 3 21 3 21 9"/><polyline points="9 21 3 21 3 15"/><line x1="21" y1="3" x2="14" y2="10"/><line x1="3" y1="21" x2="10" y2="14"/></svg>',
    minimize: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><line x1="8" y1="15" x2="16" y2="15"/></svg>',
    close_win: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><line x1="9" y1="9" x2="15" y2="15"/><line x1="15" y1="9" x2="9" y2="15"/></svg>',
    windows: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="14" height="11" rx="2"/><path d="M7 19h12a2 2 0 0 0 2-2V9"/></svg>',
    clipboard: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="8" y="2" width="8" height="4" rx="1"/><path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"/><path d="M9 12h6M9 16h4"/></svg>',
    folder: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6a2 2 0 0 1 2-2h5l2 2h7a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6z"/></svg>',
    activity: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/></svg>',
    settings: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.85 1 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/></svg>',
    camera: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/><circle cx="12" cy="13" r="4"/></svg>',
    bell_off: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M13.73 21a2 2 0 0 1-3.46 0"/><path d="M18.63 13A17.89 17.89 0 0 1 18 8a6 6 0 0 0-9.33-5"/><path d="M6.26 6.26A5.86 5.86 0 0 0 6 8c0 7-3 9-3 9h14"/><line x1="1" y1="1" x2="23" y2="23"/></svg>',
    search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>',
    sliders: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/><line x1="1" y1="14" x2="7" y2="14"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="17" y1="16" x2="23" y2="16"/></svg>',
    smile: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M8 14s1.5 2 4 2 4-2 4-2"/><line x1="9" y1="9" x2="9.01" y2="9"/><line x1="15" y1="9" x2="15.01" y2="9"/></svg>',
    wifi: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12.55a11 11 0 0 1 14.08 0"/><path d="M1.42 9a16 16 0 0 1 21.16 0"/><path d="M8.53 16.11a6 6 0 0 1 6.95 0"/><line x1="12" y1="20" x2="12.01" y2="20"/></svg>',
    bluetooth: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="6.5 6.5 17.5 17.5 12 23 12 1 17.5 6.5 6.5 17.5"/></svg>',
    trash: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6M14 11v6"/><path d="M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2"/></svg>',
    calc: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="2" width="16" height="20" rx="2"/><line x1="8" y1="6" x2="16" y2="6"/><line x1="8" y1="11" x2="8.01" y2="11"/><line x1="12" y1="11" x2="12.01" y2="11"/><line x1="16" y1="11" x2="16.01" y2="11"/><line x1="8" y1="15" x2="8.01" y2="15"/><line x1="12" y1="15" x2="12.01" y2="15"/><line x1="16" y1="15" x2="16.01" y2="15"/><line x1="8" y1="19" x2="12" y2="19"/></svg>',
    terminal: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="4 17 10 11 4 5"/><line x1="12" y1="19" x2="20" y2="19"/></svg>',
    keyboard: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="5" width="20" height="14" rx="2"/><path d="M6 9h.01M10 9h.01M14 9h.01M18 9h.01M6 13h.01M18 13h.01M9 15h6"/></svg>',
    macro: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="16 3 21 3 21 8"/><line x1="4" y1="20" x2="21" y2="3"/><polyline points="21 16 21 21 16 21"/><line x1="15" y1="15" x2="21" y2="21"/><line x1="4" y1="4" x2="9" y2="9"/></svg>',
    globe: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M3.6 9h16.8M3.6 15h16.8M12 3a14 14 0 0 0 0 18M12 3a14 14 0 0 1 0 18"/></svg>',
    app: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="4" width="16" height="16" rx="4"/><circle cx="12" cy="12" r="3"/></svg>',
    spark: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l2.2 6.8L21 12l-6.8 2.2L12 21l-2.2-6.8L3 12l6.8-2.2L12 3z"/></svg>',
  };

  function svgFor(name) {
    return ICONS[name] || ICONS.spark;
  }

  // ── Full MacDock-Style System Activities Catalog ──────────────────────────
  const WIDGET_GROUPS = [
    {
      title: "Live Interactive Sliders (Horizontal & Vertical)",
      items: [
        { name: "Brightness (Horiz)", action: "widget_brightness", icon: "sun", size: "2x1", sub: "2×1 horizontal" },
        { name: "Brightness (Vert)", action: "widget_brightness", icon: "sun", size: "1x3", sub: "1×3 vertical" },
        { name: "Volume (Horiz)", action: "widget_volume", icon: "vol", size: "2x1", sub: "2×1 horizontal" },
        { name: "Volume (Vert)", action: "widget_volume", icon: "vol", size: "1x3", sub: "1×3 vertical" },
      ],
    },
    {
      title: "Solenne Live Popups",
      items: [
        { name: "Displays", action: "display_mode", icon: "monitor", size: "1x1", sub: "Multi-display" },
        { name: "Open Windows", action: "open_windows", icon: "windows", size: "1x1", sub: "Window switcher" },
        { name: "Clipboard", action: "open_clipboard", icon: "clipboard", size: "1x1", sub: "Sync history" },
      ],
    },
    {
      title: "Volume & Media",
      items: [
        { name: "Volume Up", action: "volume_up", icon: "vol_up", size: "1x1", sub: "+10%" },
        { name: "Volume Down", action: "volume_down", icon: "vol_down", size: "1x1", sub: "-10%" },
        { name: "Mute Audio", action: "mute_audio", icon: "vol_mute", size: "1x1", sub: "Toggle mute" },
        { name: "Mic Mute", action: "mic_mute", icon: "mic", size: "1x1", sub: "Toggle mic" },
        { name: "Audio Output", action: "audio_cycle", icon: "headphones", size: "1x1", sub: "Cycle device" },
        { name: "Play / Pause", action: "media_play_pause", icon: "play", size: "1x1", sub: "Media" },
        { name: "Next Track", action: "media_next", icon: "skip_next", size: "1x1", sub: "Media" },
        { name: "Prev Track", action: "media_prev", icon: "skip_prev", size: "1x1", sub: "Media" },
        { name: "Sound Settings", action: "sound_settings", icon: "sliders", size: "1x1", sub: "Windows Audio" },
      ],
    },
    {
      title: "Display & Battery Modes",
      items: [
        { name: "Brightness +", action: "brightness_up", icon: "brightness_up", size: "1x1", sub: "+10% screen" },
        { name: "Brightness -", action: "brightness_down", icon: "brightness_down", size: "1x1", sub: "-10% screen" },
        { name: "Night Light", action: "night_light", icon: "moon", size: "1x1", sub: "Warm tint" },
        { name: "Display Off", action: "display_off", icon: "display_off", size: "1x1", sub: "Screen blank" },
        { name: "Battery Saver", action: "power_saver", icon: "battery_saver", size: "1x1", sub: "Low power" },
        { name: "Balanced Mode", action: "power_balanced", icon: "battery_balanced", size: "1x1", sub: "Balanced plan" },
        { name: "High Perf", action: "power_performance", icon: "battery_perf", size: "1x1", sub: "Max power" },
        { name: "Battery Info", action: "battery_settings", icon: "battery", size: "1x1", sub: "Power settings" },
      ],
    },
    {
      title: "Power & Session",
      items: [
        { name: "Lock PC", action: "lock", icon: "lock", size: "1x1", sub: "Win + L" },
        { name: "Sleep PC", action: "sleep", icon: "sleep", size: "1x1", sub: "Suspend" },
        { name: "Hibernate", action: "hibernate", icon: "hibernate", size: "1x1", sub: "Deep sleep" },
        { name: "Sign Out", action: "sign_out", icon: "signout", size: "1x1", sub: "Log off" },
        { name: "Restart PC", action: "restart", icon: "restart", size: "1x1", sub: "Reboot" },
        { name: "Shutdown", action: "shutdown", icon: "power", size: "1x1", sub: "Power off" },
      ],
    },
    {
      title: "Windows & Productivity",
      items: [
        { name: "Show Desktop", action: "show_desktop", icon: "desktop", size: "1x1", sub: "Win + D" },
        { name: "Task View", action: "task_view", icon: "task_view", size: "1x1", sub: "Win + Tab" },
        { name: "Desktop Left", action: "desktop_prev", icon: "desktop_prev", size: "1x1", sub: "Prev space" },
        { name: "Desktop Right", action: "desktop_next", icon: "desktop_next", size: "1x1", sub: "Next space" },
        { name: "Snap Left", action: "snap_left", icon: "snap_left", size: "1x1", sub: "Win + Left" },
        { name: "Snap Right", action: "snap_right", icon: "snap_right", size: "1x1", sub: "Win + Right" },
        { name: "Maximize", action: "win_maximize", icon: "maximize", size: "1x1", sub: "Win + Up" },
        { name: "Minimize", action: "win_minimize", icon: "minimize", size: "1x1", sub: "Win + Down" },
        { name: "Close Window", action: "win_close", icon: "close_win", size: "1x1", sub: "Alt + F4" },
        { name: "File Explorer", action: "file_explorer", icon: "folder", size: "1x1", sub: "Win + E" },
        { name: "Task Manager", action: "task_manager", icon: "activity", size: "1x1", sub: "Ctrl+Shift+Esc" },
        { name: "Settings", action: "win_settings", icon: "settings", size: "1x1", sub: "Win + I" },
        { name: "Screen Snip", action: "screen_snip", icon: "camera", size: "1x1", sub: "Screenshot" },
        { name: "Do Not Disturb", action: "dnd_toggle", icon: "bell_off", size: "1x1", sub: "Focus Assist" },
        { name: "Search", action: "win_search", icon: "search", size: "1x1", sub: "Win + S" },
        { name: "Quick Settings", action: "quick_settings", icon: "sliders", size: "1x1", sub: "Win + A" },
        { name: "Emoji Picker", action: "emoji_picker", icon: "smile", size: "1x1", sub: "Win + ." },
        { name: "Win Clipboard", action: "win_clipboard", icon: "clipboard", size: "1x1", sub: "Win + V" },
        { name: "Wi-Fi Settings", action: "wifi_settings", icon: "wifi", size: "1x1", sub: "Network" },
        { name: "Bluetooth", action: "bluetooth_settings", icon: "bluetooth", size: "1x1", sub: "Devices" },
        { name: "Empty Trash", action: "empty_trash", icon: "trash", size: "1x1", sub: "Recycle Bin" },
        { name: "Calculator", action: "calculator", icon: "calc", size: "1x1", sub: "calc.exe" },
        { name: "Terminal", action: "terminal", icon: "terminal", size: "1x1", sub: "wt.exe" },
      ],
    },
  ];

  const QUICK_SHORTCUTS = [
    { name: "Copy", combo: "ctrl+c" },
    { name: "Paste", combo: "ctrl+v" },
    { name: "Undo", combo: "ctrl+z" },
    { name: "Close Tab", combo: "ctrl+w" },
    { name: "Reopen Tab", combo: "ctrl+shift+t" },
    { name: "Mute Discord", combo: "ctrl+shift+m" },
    { name: "Game Bar", combo: "win+g" },
    { name: "Record Clip", combo: "win+alt+r" },
    { name: "App Switch", combo: "alt+tab" },
    { name: "Save", combo: "ctrl+s" },
  ];

  const QUICK_LINKS = [
    { name: "YouTube", url: "https://youtube.com" },
    { name: "GitHub", url: "https://github.com" },
    { name: "ChatGPT", url: "https://chatgpt.com" },
    { name: "Gemini", url: "https://gemini.google.com" },
    { name: "Spotify Web", url: "https://open.spotify.com" },
    { name: "Gmail", url: "https://mail.google.com" },
    { name: "Notion", url: "https://notion.so" },
    { name: "Localhost", url: "http://localhost:3000" },
  ];

  // ── State ──────────────────────────────────────────────────────────────────
  let latestState = null;
  let selectedProfileId = null;
  let selectedPageId = null;
  let selectedTileId = null;
  let selectedEmptyCell = null; // { col, row }
  let activeTab = "widgets";
  let installedApps = [];
  let appsLoaded = false;
  let appsLoading = false;
  let dragTileId = null;
  let acConfig = null;
  let acOpen = false;
  let recordedCombo = "";
  let isRecordingNew = false;
  let isRecordingEdit = false;

  const $ = (id) => document.getElementById(id);

  function uid(prefix) {
    return `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;
  }

  function escHtml(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function flashStatus(msg, isErr = false) {
    const el = $("dsFeedback");
    if (!el) return;
    el.textContent = msg;
    el.classList.remove("hidden", "err");
    if (isErr) el.classList.add("err");
    clearTimeout(el._t);
    el._t = setTimeout(() => el.classList.add("hidden"), isErr ? 4200 : 2200);
  }

  // ── Intelligent 4×3 Grid Geometry Helpers ─────────────────────────────────
  function isSliderAction(action) {
    return action === "widget_brightness" || action === "widget_volume";
  }

  function parseSize(size) {
    switch (size) {
      case "2x1": return { w: 2, h: 1 };
      case "4x1": return { w: 4, h: 1 };
      case "1x2": return { w: 1, h: 2 };
      case "1x3": return { w: 1, h: 3 };
      default: return { w: 1, h: 1 };
    }
  }

  function isVerticalSlider(btn) {
    if (!isSliderAction(btn.action)) return false;
    const { w, h } = parseSize(btn.size);
    return h > w;
  }

  function buildOccupancy(buttons, ignoreId = null) {
    const grid = Array.from({ length: ROWS }, () => Array(COLS).fill(null));
    for (const b of buttons) {
      if (b.id === ignoreId) continue;
      if (typeof b.col !== "number" || typeof b.row !== "number" || b.col < 0 || b.row < 0) continue;
      const { w, h } = parseSize(b.size);
      for (let r = b.row; r < Math.min(ROWS, b.row + h); r++) {
        for (let c = b.col; c < Math.min(COLS, b.col + w); c++) {
          grid[r][c] = b.id;
        }
      }
    }
    return grid;
  }

  function canPlace(buttons, col, row, w, h, ignoreId = null) {
    if (col < 0 || row < 0 || col + w > COLS || row + h > ROWS) return false;
    const grid = buildOccupancy(buttons, ignoreId);
    for (let r = row; r < row + h; r++) {
      for (let c = col; c < col + w; c++) {
        if (grid[r][c] !== null) return false;
      }
    }
    return true;
  }

  function findSlotFor(buttons, w, h, prefCol = null, prefRow = null, ignoreId = null) {
    // 1. Try clamped preferred slot first
    if (prefCol !== null && prefRow !== null) {
      const cc = Math.max(0, Math.min(COLS - w, prefCol));
      const cr = Math.max(0, Math.min(ROWS - h, prefRow));
      if (canPlace(buttons, cc, cr, w, h, ignoreId)) return { col: cc, row: cr };
    }
    // 2. Nearest valid slot (or top-left scan if no preference)
    let best = null;
    let bestDist = Infinity;
    for (let r = 0; r <= ROWS - h; r++) {
      for (let c = 0; c <= COLS - w; c++) {
        if (canPlace(buttons, c, r, w, h, ignoreId)) {
          if (prefCol === null || prefRow === null) return { col: c, row: r };
          const d = Math.abs(c - prefCol) + Math.abs(r - prefRow);
          if (d < bestDist) {
            bestDist = d;
            best = { col: c, row: r };
          }
        }
      }
    }
    return best;
  }

  function normalizePageLayout(buttons) {
    const placed = [];
    for (const raw of buttons) {
      const b = { ...raw };
      const { w, h } = parseSize(b.size);
      const hasPos = typeof b.col === "number" && typeof b.row === "number" && b.col >= 0 && b.row >= 0;
      if (hasPos && canPlace(placed, b.col, b.row, w, h)) {
        placed.push(b);
      } else {
        const slot = findSlotFor(placed, w, h, hasPos ? b.col : null, hasPos ? b.row : null);
        if (slot) {
          b.col = slot.col;
          b.row = slot.row;
          placed.push(b);
        }
      }
    }
    return placed;
  }

  function usedCellCount(buttons) {
    return buttons.reduce((acc, b) => {
      const { w, h } = parseSize(b.size);
      return acc + w * h;
    }, 0);
  }

  // ── Profile & Page Helpers ────────────────────────────────────────────────
  function getProfiles() {
    return latestState?.settings?.deck_profiles || [];
  }

  function getActiveProfile() {
    const profiles = getProfiles();
    if (!profiles.length) return null;
    const bySel = profiles.find((p) => p.id === selectedProfileId);
    if (bySel) return bySel;
    const bySetting = profiles.find((p) => p.id === latestState?.settings?.active_profile);
    const chosen = bySetting || profiles[0];
    selectedProfileId = chosen.id;
    return chosen;
  }

  function getActivePage() {
    const prof = getActiveProfile();
    if (!prof || !prof.pages?.length) return null;
    const found = prof.pages.find((pg) => pg.id === selectedPageId) || prof.pages[0];
    selectedPageId = found.id;
    return found;
  }

  async function saveSettings(mutator, toastMsg) {
    if (!latestState?.settings) return;
    const nextSettings = JSON.parse(JSON.stringify(latestState.settings));
    mutator(nextSettings);
    try {
      // FIX: Tauri command update_pc_settings expects `{ settings: nextSettings }`
      const updated = await invoke("update_pc_settings", { settings: nextSettings });
      if (updated) {
        latestState = updated;
        if (typeof window.__solenneSetState === "function") {
          window.__solenneSetState(updated);
        }
      } else {
        latestState.settings = nextSettings;
      }
      renderStudio();
      if (toastMsg) flashStatus(toastMsg);
    } catch (err) {
      flashStatus(String(err), true);
    }
  }

  function buildDefaultDeckButtons() {
    return [
      { id: uid("w"), name: "Brightness", icon: "sun", color: "neutral", size: "2x1", action: "widget_brightness", target: "", col: 0, row: 0 },
      { id: uid("w"), name: "Master Volume", icon: "vol", color: "neutral", size: "2x1", action: "widget_volume", target: "", col: 2, row: 0 },
      { id: uid("b"), name: "Displays", icon: "monitor", color: "neutral", size: "1x1", action: "display_mode", target: "", col: 0, row: 1 },
      { id: uid("b"), name: "Windows", icon: "windows", color: "neutral", size: "1x1", action: "open_windows", target: "", col: 1, row: 1 },
      { id: uid("b"), name: "Clipboard", icon: "clipboard", color: "neutral", size: "1x1", action: "open_clipboard", target: "", col: 2, row: 1 },
      { id: uid("b"), name: "Mic Mute", icon: "mic", color: "neutral", size: "1x1", action: "mic_mute", target: "", col: 3, row: 1 },
      { id: uid("b"), name: "Show Desktop", icon: "desktop", color: "neutral", size: "1x1", action: "show_desktop", target: "", col: 0, row: 2 },
      { id: uid("b"), name: "Screen Snip", icon: "camera", color: "neutral", size: "1x1", action: "screen_snip", target: "", col: 1, row: 2 },
      { id: uid("b"), name: "Night Light", icon: "moon", color: "neutral", size: "1x1", action: "night_light", target: "", col: 2, row: 2 },
      { id: uid("b"), name: "Lock PC", icon: "lock", color: "neutral", size: "1x1", action: "lock", target: "", col: 3, row: 2 },
    ];
  }

  // ── Intelligent Add / Move / Swap / Resize ────────────────────────────────
  function addTileToPage(tileSpec) {
    const page = getActivePage();
    if (!page) return;
    const normalized = normalizePageLayout(page.buttons || []);
    if (isSliderAction(tileSpec.action)) {
      const existing = normalized.find((b) => b.action === tileSpec.action);
      if (existing) {
        selectedTileId = existing.id;
        selectedEmptyCell = null;
        renderStudio();
        flashStatus(`${existing.name} already on canvas — edit orientation on the right`);
        return;
      }
    }
    const { w, h } = parseSize(tileSpec.size || "1x1");
    const prefCol = selectedEmptyCell ? selectedEmptyCell.col : null;
    const prefRow = selectedEmptyCell ? selectedEmptyCell.row : null;
    const slot = findSlotFor(normalized, w, h, prefCol, prefRow);
    if (!slot) {
      flashStatus(`Not enough space for ${tileSpec.size || "1x1"} (${usedCellCount(normalized)}/12 cells used)`, true);
      return;
    }

    const newTile = {
      id: uid("tile"),
      name: tileSpec.name || "Tile",
      icon: tileSpec.icon || "spark",
      color: "neutral",
      size: tileSpec.size || "1x1",
      action: tileSpec.action,
      target: tileSpec.target || "",
      col: slot.col,
      row: slot.row,
    };

    saveSettings((s) => {
      const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
      const pg = p?.pages.find((x) => x.id === selectedPageId);
      if (!pg) return;
      pg.buttons = [...normalizePageLayout(pg.buttons || []), newTile];
    }, `Added ${newTile.name}`);

    selectedTileId = newTile.id;
    selectedEmptyCell = null;
  }

  function removeTileFromPage(tileId) {
    saveSettings((s) => {
      const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
      const pg = p?.pages.find((x) => x.id === selectedPageId);
      if (!pg) return;
      pg.buttons = normalizePageLayout(pg.buttons || []).filter((b) => b.id !== tileId);
    }, "Removed");
    if (selectedTileId === tileId) selectedTileId = null;
  }

  function moveOrSwapTile(sourceId, targetCol, targetRow) {
    const page = getActivePage();
    if (!page) return;
    const buttons = normalizePageLayout(page.buttons || []);
    const src = buttons.find((b) => b.id === sourceId);
    if (!src) return;
    const { w, h } = parseSize(src.size);
    const clampedCol = Math.max(0, Math.min(COLS - w, targetCol));
    const clampedRow = Math.max(0, Math.min(ROWS - h, targetRow));

    if (clampedCol === src.col && clampedRow === src.row) return;

    // 1. Direct move into empty space
    if (canPlace(buttons, clampedCol, clampedRow, w, h, src.id)) {
      saveSettings((s) => {
        const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
        const pg = p?.pages.find((x) => x.id === selectedPageId);
        if (!pg) return;
        const norm = normalizePageLayout(pg.buttons || []);
        const item = norm.find((b) => b.id === sourceId);
        if (item) {
          item.col = clampedCol;
          item.row = clampedRow;
        }
        pg.buttons = norm;
      }, "Moved");
      return;
    }

    // 2. Smart swap if colliding with exactly ONE other tile and both fit swapped
    const occ = buildOccupancy(buttons, src.id);
    const hitIds = new Set();
    for (let r = clampedRow; r < clampedRow + h; r++) {
      for (let c = clampedCol; c < clampedCol + w; c++) {
        if (occ[r][c]) hitIds.add(occ[r][c]);
      }
    }
    if (hitIds.size === 1) {
      const otherId = [...hitIds][0];
      const other = buttons.find((b) => b.id === otherId);
      if (other) {
        const ow = parseSize(other.size).w;
        const oh = parseSize(other.size).h;
        const withoutBoth = buttons.filter((b) => b.id !== src.id && b.id !== other.id);
        const otherNewCol = Math.max(0, Math.min(COLS - ow, src.col));
        const otherNewRow = Math.max(0, Math.min(ROWS - oh, src.row));
        if (
          canPlace(withoutBoth, clampedCol, clampedRow, w, h) &&
          canPlace([...withoutBoth, { ...src, col: clampedCol, row: clampedRow }], otherNewCol, otherNewRow, ow, oh)
        ) {
          saveSettings((s) => {
            const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
            const pg = p?.pages.find((x) => x.id === selectedPageId);
            if (!pg) return;
            const norm = normalizePageLayout(pg.buttons || []);
            const a = norm.find((b) => b.id === src.id);
            const b = norm.find((x) => x.id === other.id);
            if (a && b) {
              a.col = clampedCol;
              a.row = clampedRow;
              b.col = otherNewCol;
              b.row = otherNewRow;
            }
            pg.buttons = norm;
          }, "Swapped");
          return;
        }
      }
    }
    flashStatus("Slot blocked — move or resize nearby tiles first", true);
  }

  function resizeTileIntelligently(tileId, newSize) {
    const page = getActivePage();
    if (!page) return;
    const buttons = normalizePageLayout(page.buttons || []);
    const tile = buttons.find((b) => b.id === tileId);
    if (!tile || tile.size === newSize) return;
    const { w, h } = parseSize(newSize);
    const slot = findSlotFor(buttons, w, h, tile.col, tile.row, tile.id);
    if (!slot) {
      flashStatus(`No free ${newSize} space on this 4×3 grid`, true);
      return;
    }
    saveSettings((s) => {
      const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
      const pg = p?.pages.find((x) => x.id === selectedPageId);
      if (!pg) return;
      const norm = normalizePageLayout(pg.buttons || []);
      const item = norm.find((b) => b.id === tileId);
      if (item) {
        item.size = newSize;
        item.col = slot.col;
        item.row = slot.row;
      }
      pg.buttons = norm;
    }, `Resized to ${newSize}`);
  }

  // ── Main Render ────────────────────────────────────────────────────────────
  function renderStudio() {
    if (!latestState?.settings) return;
    renderProfileBar();
    renderPageBar();
    renderCanvas();
    renderQuickSliderBar();
    renderSafetyToggles();
    renderRightPane();
    renderAutoContextPill();
  }

  function renderProfileBar() {
    const host = $("dsProfileTabs");
    const phoneProfs = $("dsPhoneProfiles");
    if (!host) return;
    const profiles = getProfiles();
    const active = getActiveProfile();
    host.innerHTML = "";
    if (phoneProfs) phoneProfs.innerHTML = "";

    profiles.forEach((p) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `ds-pill ${active && p.id === active.id ? "active" : ""}`;
      btn.textContent = p.name;
      btn.onclick = () => {
        selectedProfileId = p.id;
        selectedPageId = p.pages?.[0]?.id || null;
        selectedTileId = null;
        selectedEmptyCell = null;
        saveSettings((s) => {
          s.active_profile = p.id;
        });
      };
      host.appendChild(btn);

      if (phoneProfs) {
        const chip = document.createElement("span");
        chip.className = `ds-phone-prof ${active && p.id === active.id ? "active" : ""}`;
        chip.textContent = p.name;
        phoneProfs.appendChild(chip);
      }
    });
  }

  function renderPageBar() {
    const host = $("dsPageTabs");
    if (!host) return;
    const prof = getActiveProfile();
    const activePage = getActivePage();
    host.innerHTML = "";
    (prof?.pages || []).forEach((pg, idx) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `ds-pill sm ${activePage && pg.id === activePage.id ? "active" : ""}`;
      btn.textContent = pg.name || `Page ${idx + 1}`;
      btn.onclick = () => {
        selectedPageId = pg.id;
        selectedTileId = null;
        selectedEmptyCell = null;
        renderStudio();
      };
      host.appendChild(btn);
    });
    const delBtn = $("dsBtnDelPage");
    if (delBtn) delBtn.classList.toggle("hidden", (prof?.pages?.length || 0) <= 1);
  }

  function renderQuickSliderBar() {
    const page = getActivePage();
    const buttons = normalizePageLayout(page?.buttons || []);
    const bright = buttons.find((b) => b.action === "widget_brightness");
    const vol = buttons.find((b) => b.action === "widget_volume");

    const bBtn = $("dsBtnQuickBright");
    if (bBtn) {
      bBtn.classList.toggle("active", !!bright);
      bBtn.textContent = bright ? `✓ Brightness (${bright.size})` : "+ Brightness Slider";
    }
    const vBtn = $("dsBtnQuickVol");
    if (vBtn) {
      vBtn.classList.toggle("active", !!vol);
      vBtn.textContent = vol ? `✓ Volume (${vol.size})` : "+ Volume Slider";
    }
    const hint = $("dsTargetHint");
    if (hint) {
      if (selectedEmptyCell) {
        hint.textContent = `Target: Row ${selectedEmptyCell.row + 1}, Col ${selectedEmptyCell.col + 1} · Pick any item →`;
      } else {
        hint.textContent = "Click any + slot to place there · Drag tiles to move or swap";
      }
    }
  }

  function clearDropHighlights() {
    document.querySelectorAll(".ds-grid-cell.drop-valid, .ds-grid-cell.drop-invalid").forEach((el) => {
      el.classList.remove("drop-valid", "drop-invalid");
    });
  }

  function previewDropFootprint(buttons, sourceId, targetCol, targetRow) {
    clearDropHighlights();
    const src = buttons.find((b) => b.id === sourceId);
    if (!src) return;
    const { w, h } = parseSize(src.size);
    const cc = Math.max(0, Math.min(COLS - w, targetCol));
    const cr = Math.max(0, Math.min(ROWS - h, targetRow));
    const ok = canPlace(buttons, cc, cr, w, h, src.id);
    for (let r = cr; r < cr + h; r++) {
      for (let c = cc; c < cc + w; c++) {
        const cell = document.querySelector(`.ds-grid-cell[data-col="${c}"][data-row="${r}"]`);
        if (cell) cell.classList.add(ok ? "drop-valid" : "drop-invalid");
      }
    }
  }

  function renderCanvas() {
    const gridEl = $("dsCanvasGrid");
    const counter = $("dsSlotCounter");
    const blankNotice = $("dsBlankNotice");
    if (!gridEl) return;

    const page = getActivePage();
    const buttons = normalizePageLayout(page?.buttons || []);
    const occ = buildOccupancy(buttons);
    const used = usedCellCount(buttons);

    if (counter) counter.textContent = `${used} / 12 cells`;
    if (blankNotice) blankNotice.classList.toggle("hidden", buttons.length > 0);

    gridEl.innerHTML = "";

    // 1. Render background 4×3 empty slots so user can click OR drop on ANY cell
    for (let r = 0; r < ROWS; r++) {
      for (let c = 0; c < COLS; c++) {
        if (occ[r][c] !== null) continue;
        const cell = document.createElement("button");
        cell.type = "button";
        cell.className = "ds-grid-cell";
        cell.dataset.col = String(c);
        cell.dataset.row = String(r);
        cell.style.gridColumn = `${c + 1} / span 1`;
        cell.style.gridRow = `${r + 1} / span 1`;
        const isTargeted = selectedEmptyCell && selectedEmptyCell.col === c && selectedEmptyCell.row === r;
        if (isTargeted) cell.classList.add("targeted");
        cell.innerHTML = isTargeted ? '<span style="font-size:11px;font-weight:600;">TARGET</span>' : "<span>+</span>";
        cell.title = `Row ${r + 1}, Col ${c + 1} — Click to target this cell`;

        cell.onclick = () => {
          selectedTileId = null;
          selectedEmptyCell = isTargeted ? null : { col: c, row: r };
          renderStudio();
        };
        cell.ondragover = (e) => {
          e.preventDefault();
          if (dragTileId) previewDropFootprint(buttons, dragTileId, c, r);
        };
        cell.ondrop = (e) => {
          e.preventDefault();
          clearDropHighlights();
          if (dragTileId) moveOrSwapTile(dragTileId, c, r);
        };
        gridEl.appendChild(cell);
      }
    }

    // 2. Render every placed Slider & Tile at its exact (col, row, w, h)
    buttons.forEach((btn) => {
      const { w, h } = parseSize(btn.size);
      const isSlider = isSliderAction(btn.action);
      const isVert = isVerticalSlider(btn);
      const isSel = selectedTileId === btn.id;

      const card = document.createElement("div");
      card.draggable = true;
      card.dataset.tileId = btn.id;
      card.style.gridColumn = `${btn.col + 1} / span ${w}`;
      card.style.gridRow = `${btn.row + 1} / span ${h}`;

      if (isSlider) {
        const isBright = btn.action === "widget_brightness";
        const pct = isBright
          ? (latestState?.monitors?.[0]?.brightness ?? 75)
          : (latestState?.master_volume ?? 65);
        card.className = `ds-tile ds-slider-tile ${isVert ? "vertical" : ""} ${isSel ? "selected" : ""}`;
        const fillStyle = isVert ? `height:${pct}%` : `width:${pct}%`;
        card.innerHTML = `
          <div class="ds-slider-fill" style="${fillStyle}"></div>
          <button type="button" class="ds-tile-del" title="Remove slider">×</button>
          ${isVert ? `<span class="ds-slider-val mono-num">${pct}%</span>` : ""}
          <div class="ds-slider-meta">
            <span class="ds-ico">${svgFor(isBright ? "sun" : "vol")}</span>
            <span class="ds-tile-name">${escHtml(btn.name)}</span>
          </div>
          ${!isVert ? `<span class="ds-slider-val mono-num">${pct}%</span>` : ""}
          <span class="ds-slider-orient-badge">${isVert ? "VERT" : "HORIZ"}</span>
        `;
      } else {
        card.className = `ds-tile ${w > 1 ? "is-wide" : ""} ${h > 1 ? "is-tall" : ""} ${isSel ? "selected" : ""}`;
        const sub =
          btn.action === "hotkey"
            ? btn.target.toUpperCase()
            : btn.action === "open_app"
              ? (btn.target.split(/[\\/]/).pop() || "App").replace(/\.(lnk|exe)$/i, "")
              : btn.action === "open_website"
                ? btn.target.replace(/^https?:\/\//i, "").split("/")[0]
                : "";
        card.innerHTML = `
          <button type="button" class="ds-tile-del" title="Remove tile">×</button>
          <span class="ds-ico">${svgFor(btn.icon)}</span>
          <span class="ds-tile-name">${escHtml(btn.name)}</span>
          ${sub ? `<span class="ds-tile-sub">${escHtml(sub)}</span>` : ""}
        `;
      }

      card.onclick = (e) => {
        if (e.target.closest(".ds-tile-del")) return;
        selectedTileId = btn.id;
        selectedEmptyCell = null;
        renderStudio();
      };
      card.querySelector(".ds-tile-del").onclick = (e) => {
        e.stopPropagation();
        removeTileFromPage(btn.id);
      };

      card.ondragstart = (e) => {
        dragTileId = btn.id;
        card.classList.add("dragging");
        e.dataTransfer.effectAllowed = "move";
      };
      card.ondragend = () => {
        dragTileId = null;
        card.classList.remove("dragging");
        clearDropHighlights();
      };
      card.ondragover = (e) => {
        e.preventDefault();
        if (dragTileId && dragTileId !== btn.id) {
          card.classList.add("drop-over");
        }
      };
      card.ondragleave = () => card.classList.remove("drop-over");
      card.ondrop = (e) => {
        e.preventDefault();
        card.classList.remove("drop-over");
        clearDropHighlights();
        if (dragTileId && dragTileId !== btn.id) {
          moveOrSwapTile(dragTileId, btn.col, btn.row);
        }
      };

      gridEl.appendChild(card);
    });
  }

  function renderSafetyToggles() {
    const pwr = $("toggleDeckPower");
    const cnf = $("toggleDeckConfirmPower");
    if (pwr) pwr.checked = !!latestState?.settings?.deck_power_actions_enabled;
    if (cnf) cnf.checked = !!latestState?.settings?.deck_confirm_power;
  }

  // ── Right Pane: Library OR Tile Inspector ─────────────────────────────────
  function renderRightPane() {
    const libWrap = $("dsLibraryWrap");
    const inspWrap = $("dsInspectorWrap");
    const page = getActivePage();
    const selTile = (page?.buttons || []).find((b) => b.id === selectedTileId) || null;

    if (selTile) {
      libWrap?.classList.add("hidden");
      inspWrap?.classList.remove("hidden");
      renderInspector(selTile);
    } else {
      inspWrap?.classList.add("hidden");
      libWrap?.classList.remove("hidden");
      renderLibraryTab();
    }
  }

  function renderLibraryTab() {
    document.querySelectorAll(".ds-tab-btn").forEach((b) => {
      b.classList.toggle("active", b.dataset.dsTab === activeTab);
    });
    ["widgets", "apps", "keys", "links"].forEach((t) => {
      const pane = $(`dsTab${t.charAt(0).toUpperCase() + t.slice(1)}`);
      pane?.classList.toggle("hidden", t !== activeTab);
    });

    if (activeTab === "widgets") renderWidgetsTab();
    else if (activeTab === "apps") renderAppsTab();
    else if (activeTab === "keys") renderKeysTab();
    else if (activeTab === "links") renderLinksTab();
  }

  function renderWidgetsTab() {
    const host = $("dsWidgetsList");
    if (!host) return;
    const q = ($("dsWidgetsSearch")?.value || "").trim().toLowerCase();
    host.innerHTML = "";

    let any = false;
    WIDGET_GROUPS.forEach((grp) => {
      const items = grp.items.filter(
        (it) =>
          !q ||
          it.name.toLowerCase().includes(q) ||
          it.sub.toLowerCase().includes(q) ||
          it.action.toLowerCase().includes(q) ||
          grp.title.toLowerCase().includes(q)
      );
      if (!items.length) return;
      any = true;

      const sec = document.createElement("div");
      sec.className = "ds-lib-group";
      sec.innerHTML = `<div class="ds-group-label">${escHtml(grp.title)}</div>`;
      const grid = document.createElement("div");
      grid.className = "ds-lib-grid";

      items.forEach((it) => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "ds-lib-item";
        b.innerHTML = `
          <span class="ds-ico">${svgFor(it.icon)}</span>
          <span class="ds-lib-text">
            <strong>${escHtml(it.name)}</strong>
            <small>${escHtml(it.sub)}</small>
          </span>
        `;
        b.onclick = () => addTileToPage(it);
        grid.appendChild(b);
      });
      sec.appendChild(grid);
      host.appendChild(sec);
    });

    if (!any) {
      host.innerHTML = `<div class="ds-empty-state">No system presets match "${escHtml(q)}".</div>`;
    }
  }

  // ── MacDock-Style Installed Apps Scanner ──────────────────────────────────
  async function loadInstalledApps(force = false) {
    if (appsLoading) return;
    appsLoading = true;
    renderAppsList();
    try {
      const list = await invoke("list_installed_apps", { forceRefresh: force });
      installedApps = Array.isArray(list) ? list : [];
      appsLoaded = true;
    } catch (e) {
      flashStatus(`App scan error: ${e}`, true);
    } finally {
      appsLoading = false;
      renderAppsList();
    }
  }

  function renderAppsTab() {
    if (!appsLoaded && !appsLoading) loadInstalledApps(false);
    else renderAppsList();
  }

  function renderAppsList() {
    const listEl = $("dsAppsList");
    if (!listEl) return;
    if (appsLoading && !installedApps.length) {
      listEl.innerHTML = `<div class="ds-empty-state">Scanning Windows apps &amp; extracting icons…</div>`;
      return;
    }
    const q = ($("dsAppsSearch")?.value || "").trim().toLowerCase();
    const filtered = installedApps.filter((a) => !q || a.name.toLowerCase().includes(q));
    if (!filtered.length) {
      listEl.innerHTML = `<div class="ds-empty-state">No installed apps match "${escHtml(q)}".</div>`;
      return;
    }

    listEl.innerHTML = "";
    filtered.slice(0, 120).forEach((app) => {
      const row = document.createElement("button");
      row.type = "button";
      row.className = "ds-app-row";
      const iconHtml = app.icon_b64
        ? `<img class="ds-app-img" src="${app.icon_b64}" alt="" />`
        : `<span class="ds-app-fallback">${svgFor("app")}</span>`;
      row.innerHTML = `
        ${iconHtml}
        <span class="ds-app-name">${escHtml(app.name)}</span>
        <span class="ds-app-add">+ Add</span>
      `;
      row.onclick = () =>
        addTileToPage({
          name: app.name.slice(0, 16),
          action: "open_app",
          target: app.path,
          icon: "app",
          size: "1x1",
        });
      listEl.appendChild(row);
    });
  }

  // ── Physical Keyboard Shortcut Recorder + Multi-Step Macro ────────────────
  function eventToCombo(e) {
    const mods = [];
    if (e.ctrlKey) mods.push("ctrl");
    if (e.shiftKey) mods.push("shift");
    if (e.altKey) mods.push("alt");
    if (e.metaKey) mods.push("win");

    const k = e.key;
    if (["Control", "Shift", "Alt", "Meta"].includes(k)) return null;

    let main = k.toLowerCase();
    const map = {
      " ": "space",
      escape: "esc",
      arrowup: "up",
      arrowdown: "down",
      arrowleft: "left",
      arrowright: "right",
      backspace: "backspace",
      delete: "delete",
      enter: "enter",
      tab: "tab",
      home: "home",
      end: "end",
      pageup: "pageup",
      pagedown: "pagedown",
    };
    if (map[main]) main = map[main];
    if (main.length === 1 || /^f([1-9]|1[0-2])$/.test(main) || Object.values(map).includes(main)) {
      return [...mods, main].join("+");
    }
    return null;
  }

  function renderKeycapHtml(combo) {
    if (!combo) return `<span class="ds-rec-placeholder">Click here &amp; press keys…</span>`;
    return combo
      .split("+")
      .map((k) => `<kbd class="ds-kbd">${escHtml(k.toUpperCase())}</kbd>`)
      .join('<span class="ds-kbd-plus">+</span>');
  }

  function renderKeysTab() {
    const box = $("dsKeyRecorderBox");
    if (box) {
      box.classList.toggle("recording", isRecordingNew);
      box.innerHTML = isRecordingNew
        ? `<span class="ds-rec-live">Listening… press any key combo</span>`
        : renderKeycapHtml(recordedCombo);
    }
    const presets = $("dsKeyPresets");
    if (presets && !presets.childElementCount) {
      QUICK_SHORTCUTS.forEach((sc) => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "ds-chip-btn";
        b.innerHTML = `<strong>${escHtml(sc.name)}</strong><span>${escHtml(sc.combo.toUpperCase())}</span>`;
        b.onclick = () =>
          addTileToPage({
            name: sc.name,
            action: "hotkey",
            target: sc.combo,
            icon: "keyboard",
            size: "1x1",
          });
        presets.appendChild(b);
      });
    }
  }

  function renderLinksTab() {
    const presets = $("dsLinkPresets");
    if (presets && !presets.childElementCount) {
      QUICK_LINKS.forEach((lk) => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = "ds-chip-btn";
        b.innerHTML = `<strong>${escHtml(lk.name)}</strong><span>${escHtml(lk.url.replace(/^https?:\/\//, ""))}</span>`;
        b.onclick = () =>
          addTileToPage({
            name: lk.name,
            action: "open_website",
            target: lk.url,
            icon: "globe",
            size: "1x1",
          });
        presets.appendChild(b);
      });
    }
  }

  // ── Tile Inspector (Pure Monochrome — Zero Color Picker) ──────────────────
  function renderInspector(tile) {
    const isSlider = isSliderAction(tile.action);
    const isHotkey = tile.action === "hotkey";
    const needsTarget = [
      "open_app",
      "open_website",
      "open_folder",
      "custom_command",
      "custom_webhook",
      "hotkey",
      "macro_chain",
      "volume_set",
    ].includes(tile.action);

    if ($("dsInspName")) $("dsInspName").value = tile.name || "";
    if ($("dsInspActionBadge")) $("dsInspActionBadge").textContent = tile.action.replace(/_/g, " ").toUpperCase();

    // Button Size Row vs Slider Orientation Row
    $("dsInspSizeRow")?.classList.toggle("hidden", isSlider);
    $("dsInspSliderLayoutRow")?.classList.toggle("hidden", !isSlider);

    if (!isSlider) {
      document.querySelectorAll("[data-ds-size]").forEach((b) => {
        b.classList.toggle("active", b.dataset.dsSize === (tile.size || "1x1"));
      });
    } else {
      document.querySelectorAll("[data-ds-slider-size]").forEach((b) => {
        b.classList.toggle("active", b.dataset.dsSliderSize === (tile.size || "2x1"));
      });
    }

    $("dsInspTargetRow")?.classList.toggle("hidden", !needsTarget || isHotkey);
    if ($("dsInspTarget") && needsTarget && !isHotkey) {
      $("dsInspTarget").value = tile.target || "";
    }

    $("dsInspRecWrap")?.classList.toggle("hidden", !isHotkey);
    const editBox = $("dsInspRecorderBox");
    if (editBox && isHotkey) {
      editBox.classList.toggle("recording", isRecordingEdit);
      editBox.innerHTML = isRecordingEdit
        ? `<span class="ds-rec-live">Listening… press new combo</span>`
        : renderKeycapHtml(tile.target);
    }

    const iconHost = $("dsInspIconPicker");
    if (iconHost) {
      iconHost.innerHTML = "";
      Object.keys(ICONS).forEach((k) => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = `ds-ico-opt ${tile.icon === k ? "active" : ""}`;
        b.innerHTML = ICONS[k];
        b.title = k.replace(/_/g, " ");
        b.onclick = () => {
          saveSettings((s) => {
            const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
            const pg = p?.pages.find((x) => x.id === selectedPageId);
            const t = pg?.buttons?.find((x) => x.id === tile.id);
            if (t) t.icon = k;
          });
        };
        iconHost.appendChild(b);
      });
    }

    $("dsBtnInspTest")?.classList.toggle("hidden", isSlider);
    $("dsBtnInspDup")?.classList.toggle("hidden", isSlider);
  }

  // ── Auto-Context Engine Drawer ────────────────────────────────────────────
  async function loadAutoContext() {
    try {
      acConfig = await invoke("get_auto_context_config");
      renderAutoContextPill();
      renderAutoContextDrawer();
    } catch {}
  }

  function renderAutoContextPill() {
    const pill = $("acStatusPill");
    if (!pill || !acConfig) return;
    pill.textContent = acConfig.enabled ? "Auto ON" : "Auto OFF";
  }

  function renderAutoContextDrawer() {
    if (!acConfig) return;
    if ($("toggleAcEnabled")) $("toggleAcEnabled").checked = !!acConfig.enabled;
    if ($("toggleAcFullscreenGame")) $("toggleAcFullscreenGame").checked = !!acConfig.detect_fullscreen_games;
    if ($("selectAcDebounce")) $("selectAcDebounce").value = String(acConfig.debounce_ms || 650);

    const profSelect = $("inputAcRuleProfile");
    if (profSelect) {
      profSelect.innerHTML = "";
      getProfiles().forEach((p) => {
        const opt = document.createElement("option");
        opt.value = p.name;
        opt.textContent = p.name;
        profSelect.appendChild(opt);
      });
    }

    const list = $("acRulesList");
    if (!list) return;
    const rules = acConfig.custom_rules || [];
    if (!rules.length) {
      list.innerHTML = `<div class="ds-empty-state">No custom rules yet. Built-in rules handle 50+ apps automatically.</div>`;
      return;
    }
    list.innerHTML = "";
    rules.forEach((r, idx) => {
      const row = document.createElement("div");
      row.className = "ds-rule-row";
      row.innerHTML = `
        <span><strong>${escHtml(r.pattern)}</strong> → ${escHtml(r.profile)}</span>
        <button type="button" class="ghost-btn danger">×</button>
      `;
      row.querySelector("button").onclick = async () => {
        acConfig.custom_rules.splice(idx, 1);
        await saveAutoContext();
      };
      list.appendChild(row);
    });
  }

  async function saveAutoContext() {
    if (!acConfig) return;
    try {
      acConfig = await invoke("save_auto_context_config", { config: acConfig });
      renderAutoContextPill();
      renderAutoContextDrawer();
      flashStatus("Auto-Context updated");
    } catch (e) {
      flashStatus(String(e), true);
    }
  }

  // ── Event Binding (Runs Once) ─────────────────────────────────────────────
  function bindEvents() {
    // Tabs
    document.querySelectorAll(".ds-tab-btn").forEach((b) => {
      b.onclick = () => {
        activeTab = b.dataset.dsTab;
        renderLibraryTab();
      };
    });

    // Quick Slider Buttons
    $("dsBtnQuickBright")?.addEventListener("click", () => {
      addTileToPage({ name: "Brightness", action: "widget_brightness", icon: "sun", size: "2x1" });
    });
    $("dsBtnQuickVol")?.addEventListener("click", () => {
      addTileToPage({ name: "Master Volume", action: "widget_volume", icon: "vol", size: "2x1" });
    });

    // Clear Canvas (True 100% Blank Canvas)
    $("dsBtnClearCanvas")?.addEventListener("click", () => {
      saveSettings((s) => {
        const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
        const pg = p?.pages.find((x) => x.id === selectedPageId);
        if (pg) pg.buttons = [];
      }, "Canvas cleared — 100% blank");
      selectedTileId = null;
      selectedEmptyCell = null;
    });

    // Reset Default Layout
    $("dsBtnResetDefault")?.addEventListener("click", () => {
      saveSettings((s) => {
        const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
        const pg = p?.pages.find((x) => x.id === selectedPageId);
        if (pg) pg.buttons = buildDefaultDeckButtons();
      }, "Default Deck restored");
      selectedTileId = null;
      selectedEmptyCell = null;
    });

    // Profiles CRUD
    $("dsBtnNewProfile")?.addEventListener("click", () => {
      const name = window.prompt("New profile name (e.g. Coding, Video, Gaming):", "Custom");
      if (!name || !name.trim()) return;
      const newProf = {
        id: uid("prof"),
        name: name.trim(),
        pages: [{ id: uid("page"), name: "Page 1", buttons: [] }],
      };
      selectedProfileId = newProf.id;
      selectedPageId = newProf.pages[0].id;
      selectedTileId = null;
      selectedEmptyCell = null;
      saveSettings((s) => {
        s.deck_profiles.push(newProf);
        s.active_profile = newProf.id;
      }, `Created "${newProf.name}" (Blank Canvas)`);
    });

    $("dsBtnRenameProfile")?.addEventListener("click", () => {
      const prof = getActiveProfile();
      if (!prof) return;
      const next = window.prompt("Rename profile:", prof.name);
      if (!next || !next.trim()) return;
      saveSettings((s) => {
        const p = s.deck_profiles.find((x) => x.id === prof.id);
        if (p) p.name = next.trim();
      }, "Profile renamed");
    });

    $("dsBtnDelProfile")?.addEventListener("click", () => {
      const profiles = getProfiles();
      if (profiles.length <= 1) return flashStatus("Keep at least 1 profile", true);
      const prof = getActiveProfile();
      if (!prof || !window.confirm(`Delete profile "${prof.name}"?`)) return;
      saveSettings((s) => {
        s.deck_profiles = s.deck_profiles.filter((x) => x.id !== prof.id);
        s.active_profile = s.deck_profiles[0]?.id || "";
      }, "Profile deleted");
      selectedProfileId = null;
      selectedPageId = null;
      selectedTileId = null;
    });

    // Pages CRUD
    $("dsBtnAddPage")?.addEventListener("click", () => {
      const prof = getActiveProfile();
      if (!prof) return;
      const pg = { id: uid("page"), name: `Page ${(prof.pages?.length || 0) + 1}`, buttons: [] };
      selectedPageId = pg.id;
      selectedTileId = null;
      selectedEmptyCell = null;
      saveSettings((s) => {
        const p = s.deck_profiles.find((x) => x.id === prof.id);
        p?.pages.push(pg);
      }, `Added ${pg.name}`);
    });

    $("dsBtnDelPage")?.addEventListener("click", () => {
      const prof = getActiveProfile();
      if (!prof || (prof.pages?.length || 0) <= 1) return;
      const pgId = selectedPageId;
      saveSettings((s) => {
        const p = s.deck_profiles.find((x) => x.id === prof.id);
        if (p) p.pages = p.pages.filter((x) => x.id !== pgId);
      }, "Page removed");
      selectedPageId = null;
      selectedTileId = null;
    });

    // System Presets Filter
    $("dsWidgetsSearch")?.addEventListener("input", () => renderWidgetsTab());

    // Apps Search & Refresh
    $("dsAppsSearch")?.addEventListener("input", () => renderAppsList());
    $("dsBtnRefreshApps")?.addEventListener("click", () => loadInstalledApps(true));

    // Shortcut Recorder (New)
    const recBox = $("dsKeyRecorderBox");
    recBox?.addEventListener("click", () => {
      isRecordingNew = true;
      isRecordingEdit = false;
      renderKeysTab();
      recBox.focus();
    });
    recBox?.addEventListener("blur", () => {
      isRecordingNew = false;
      renderKeysTab();
    });

    // Shortcut Recorder (Inspector Edit)
    const editBox = $("dsInspRecorderBox");
    editBox?.addEventListener("click", () => {
      isRecordingEdit = true;
      isRecordingNew = false;
      renderRightPane();
      editBox.focus();
    });
    editBox?.addEventListener("blur", () => {
      isRecordingEdit = false;
      renderRightPane();
    });

    // Global keydown capture when recorder is active
    window.addEventListener("keydown", (e) => {
      if (!isRecordingNew && !isRecordingEdit) return;
      e.preventDefault();
      e.stopPropagation();
      const combo = eventToCombo(e);
      if (!combo) return;
      if (isRecordingNew) {
        recordedCombo = combo;
        isRecordingNew = false;
        const nameInput = $("dsKeyName");
        if (nameInput && !nameInput.value.trim()) {
          nameInput.value = combo.toUpperCase();
        }
        renderKeysTab();
      } else if (isRecordingEdit && selectedTileId) {
        isRecordingEdit = false;
        saveSettings((s) => {
          const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
          const pg = p?.pages.find((x) => x.id === selectedPageId);
          const t = pg?.buttons?.find((x) => x.id === selectedTileId);
          if (t) t.target = combo;
        }, `Shortcut set to ${combo.toUpperCase()}`);
      }
    });

    $("dsBtnAddShortcut")?.addEventListener("click", () => {
      if (!recordedCombo) return flashStatus("Click the recorder box & press keys first", true);
      const name = $("dsKeyName")?.value.trim() || recordedCombo.toUpperCase();
      addTileToPage({ name, action: "hotkey", target: recordedCombo, icon: "keyboard", size: "1x1" });
      recordedCombo = "";
      if ($("dsKeyName")) $("dsKeyName").value = "";
      renderKeysTab();
    });

    $("dsBtnAddMacro")?.addEventListener("click", () => {
      const name = $("dsMacroName")?.value.trim() || "Macro";
      const steps = $("dsMacroSteps")?.value.trim();
      if (!steps) return flashStatus("Enter macro steps separated by ;", true);
      addTileToPage({ name, action: "macro_chain", target: steps, icon: "macro", size: "1x1" });
      if ($("dsMacroName")) $("dsMacroName").value = "";
      if ($("dsMacroSteps")) $("dsMacroSteps").value = "";
    });

    $("dsBtnAddLink")?.addEventListener("click", () => {
      const kind = $("dsLinkKind")?.value || "open_website";
      const target = $("dsLinkTarget")?.value.trim();
      if (!target) return flashStatus("Enter a URL, folder path, or command", true);
      const name = $("dsLinkName")?.value.trim() || target.replace(/^https?:\/\//, "").split(/[\\/]/)[0] || "Link";
      const iconMap = {
        open_website: "globe",
        open_folder: "folder",
        custom_command: "terminal",
        custom_webhook: "spark",
      };
      addTileToPage({ name, action: kind, target, icon: iconMap[kind] || "globe", size: "1x1" });
      if ($("dsLinkName")) $("dsLinkName").value = "";
      if ($("dsLinkTarget")) $("dsLinkTarget").value = "";
    });

    // Inspector Actions
    $("dsBtnBackLib")?.addEventListener("click", () => {
      selectedTileId = null;
      renderStudio();
    });

    document.querySelectorAll("[data-ds-size]").forEach((b) => {
      b.onclick = () => {
        if (!selectedTileId) return;
        resizeTileIntelligently(selectedTileId, b.dataset.dsSize);
      };
    });

    document.querySelectorAll("[data-ds-slider-size]").forEach((b) => {
      b.onclick = () => {
        if (!selectedTileId) return;
        resizeTileIntelligently(selectedTileId, b.dataset.dsSliderSize);
      };
    });

    $("dsBtnInspSave")?.addEventListener("click", () => {
      if (!selectedTileId) return;
      const name = $("dsInspName")?.value.trim();
      const target = $("dsInspTarget")?.value.trim();
      saveSettings((s) => {
        const p = s.deck_profiles.find((x) => x.id === selectedProfileId);
        const pg = p?.pages.find((x) => x.id === selectedPageId);
        const t = pg?.buttons?.find((x) => x.id === selectedTileId);
        if (!t) return;
        if (name) t.name = name;
        if (!$("dsInspTargetRow")?.classList.contains("hidden") && target !== undefined) {
          t.target = target;
        }
      }, "Tile saved");
    });

    $("dsBtnInspTest")?.addEventListener("click", async () => {
      if (!selectedTileId) return;
      try {
        await invoke("execute_deck_action", { buttonId: selectedTileId, confirmed: false });
        flashStatus("Triggered on PC");
      } catch (e) {
        flashStatus(String(e), true);
      }
    });

    $("dsBtnInspDup")?.addEventListener("click", () => {
      const page = getActivePage();
      const tile = (page?.buttons || []).find((b) => b.id === selectedTileId);
      if (!tile) return;
      addTileToPage({
        name: tile.name,
        action: tile.action,
        target: tile.target,
        icon: tile.icon,
        size: tile.size,
      });
    });

    $("dsBtnInspDel")?.addEventListener("click", () => {
      if (selectedTileId) removeTileFromPage(selectedTileId);
    });

    // Safety toggles
    $("toggleDeckPower")?.addEventListener("change", (e) => {
      saveSettings((s) => {
        s.deck_power_actions_enabled = !!e.target.checked;
      });
    });
    $("toggleDeckConfirmPower")?.addEventListener("change", (e) => {
      saveSettings((s) => {
        s.deck_confirm_power = !!e.target.checked;
      });
    });

    // Auto-Context Drawer
    $("dsBtnToggleAc")?.addEventListener("click", () => {
      acOpen = !acOpen;
      $("dsAutoContextDrawer")?.classList.toggle("hidden", !acOpen);
      if (acOpen && !acConfig) loadAutoContext();
    });
    $("toggleAcEnabled")?.addEventListener("change", (e) => {
      if (!acConfig) return;
      acConfig.enabled = !!e.target.checked;
      saveAutoContext();
    });
    $("toggleAcFullscreenGame")?.addEventListener("change", (e) => {
      if (!acConfig) return;
      acConfig.detect_fullscreen_games = !!e.target.checked;
      saveAutoContext();
    });
    $("selectAcDebounce")?.addEventListener("change", (e) => {
      if (!acConfig) return;
      acConfig.debounce_ms = parseInt(e.target.value, 10) || 650;
      saveAutoContext();
    });
    $("btnAddAcRule")?.addEventListener("click", () => {
      if (!acConfig) return;
      const pattern = $("inputAcRulePattern")?.value.trim();
      const profile = $("inputAcRuleProfile")?.value || getActiveProfile()?.name || "General";
      if (!pattern) return flashStatus("Enter an app or window title keyword", true);
      acConfig.custom_rules = acConfig.custom_rules || [];
      acConfig.custom_rules.push({ pattern, profile });
      if ($("inputAcRulePattern")) $("inputAcRulePattern").value = "";
      saveAutoContext();
    });
  }

  let initialized = false;
  window.__SOLENNE_DECK_STUDIO__ = true;
  window.__solenneRenderDeckStudio = function (state) {
    latestState = state;
    if (!initialized) {
      initialized = true;
      bindEvents();
      loadAutoContext();
    }
    renderStudio();
  };
})();
