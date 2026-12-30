(() => {
  "use strict";

  const invoke = window.__TAURI__?.core?.invoke || null;

  function isSafeImageDataUrl(url) {
    if (typeof url !== "string" || !url) return false;
    return /^data:image\/(png|jpeg|jpg|webp|gif|bmp);base64,[A-Za-z0-9+/=]+$/.test(url.trim());
  }

  const COLS = 8;
  const ROWS = 3;

  /* =========================================================
     UNIFIED STROKE-1.8 ICON REGISTRY (exact keys shared with Android)
  ========================================================= */
  const ICON_PATHS = {
    spark: '<path d="M12 3l2.2 6.8L21 12l-6.8 2.2L12 21l-2.2-6.8L3 12l6.8-2.2L12 3z"/>',
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"/>',
    moon: '<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>',
    contrast: '<circle cx="12" cy="12" r="9"/><path d="M12 3v18"/>',
    vol: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.5 8.5a5 5 0 0 1 0 7"/><path d="M18.5 5.5a9 9 0 0 1 0 13"/>',
    vol_up: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M16 12h6M19 9v6"/>',
    vol_down: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M16 12h6"/>',
    vol_mute: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><line x1="22" y1="9" x2="16" y2="15"/><line x1="16" y1="9" x2="22" y2="15"/>',
    mic: '<path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" y1="19" x2="12" y2="22"/>',
    headphones: '<path d="M3 18v-6a9 9 0 0 1 18 0v6"/><path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/>',
    play: '<polygon points="5 4 19 12 5 20 5 4"/>',
    skip_prev: '<polygon points="19 20 9 12 19 4 19 20"/><line x1="5" y1="19" x2="5" y2="5"/>',
    skip_next: '<polygon points="5 4 15 12 5 20 5 4"/><line x1="19" y1="5" x2="19" y2="19"/>',
    monitor: '<rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/>',
    cast: '<path d="M2 16.1A5 5 0 0 1 5.9 20M2 12.05A9 9 0 0 1 9.95 20M2 8V6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6"/>',
    captions: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M7 15h4M15 15h2M7 11h2M13 11h4"/>',
    accessibility: '<circle cx="12" cy="4.5" r="1.5"/><path d="M5 8h14M12 8v5M9 21l3-8 3 8"/>',
    keyboard: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M6 9h.01M10 9h.01M14 9h.01M18 9h.01M8 15h8"/>',
    windows: '<rect x="3" y="3" width="8" height="8" rx="1"/><rect x="13" y="3" width="8" height="8" rx="1"/><rect x="3" y="13" width="8" height="8" rx="1"/><rect x="13" y="13" width="8" height="8" rx="1"/>',
    desktop: '<rect x="2" y="4" width="20" height="14" rx="2"/><line x1="2" y1="15" x2="22" y2="15"/><line x1="8" y1="21" x2="16" y2="21"/>',
    camera: '<path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/><circle cx="12" cy="13" r="4"/>',
    smile: '<circle cx="12" cy="12" r="9"/><path d="M8 14s1.5 2 4 2 4-2 4-2"/><line x1="9" y1="9" x2="9.01" y2="9"/><line x1="15" y1="9" x2="15.01" y2="9"/>',
    clipboard: '<rect x="8" y="2" width="8" height="4" rx="1"/><path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"/>',
    layout: '<rect x="3" y="3" width="18" height="18" rx="2"/><line x1="3" y1="9" x2="21" y2="9"/><line x1="9" y1="21" x2="9" y2="9"/>',
    activity: '<polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M4.93 4.93l2.12 2.12M16.95 16.95l2.12 2.12M2 12h3M19 12h3M4.93 19.07l2.12-2.12M16.95 7.05l2.12-2.12"/>',
    calculator: '<rect x="4" y="2" width="16" height="20" rx="2"/><line x1="8" y1="6" x2="16" y2="6"/><line x1="8" y1="12" x2="16" y2="12"/><line x1="8" y1="16" x2="12" y2="16"/>',
    folder: '<path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>',
    file: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/>',
    globe: '<circle cx="12" cy="12" r="9"/><line x1="3" y1="12" x2="21" y2="12"/><path d="M12 3a14 14 0 0 1 4 9 14 14 0 0 1-4 9 14 14 0 0 1-4-9 14 14 0 0 1 4-9z"/>',
    terminal: '<polyline points="4 17 10 11 4 5"/><line x1="12" y1="19" x2="20" y2="19"/>',
    wifi: '<path d="M5 12.55a11 11 0 0 1 14.08 0M1.42 9a16 16 0 0 1 21.16 0M8.53 16.11a6 6 0 0 1 6.95 0"/><circle cx="12" cy="20" r="1"/>',
    bluetooth: '<polyline points="6.5 6.5 17.5 17.5 12 23 12 1 17.5 6.5 6.5 17.5"/>',
    bell_off: '<path d="M13.73 21a2 2 0 0 1-3.46 0M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h14"/><line x1="2" y1="2" x2="22" y2="22"/>',
    battery_saver: '<rect x="2" y="7" width="18" height="10" rx="2"/><line x1="22" y1="10" x2="22" y2="14"/><line x1="7" y1="12" x2="15" y2="12"/>',
    battery_perf: '<rect x="2" y="7" width="18" height="10" rx="2"/><line x1="22" y1="10" x2="22" y2="14"/><polygon points="11 9 8 12 11 12 10 15 14 12 11 12"/>',
    lock: '<rect x="4" y="11" width="16" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/>',
    power: '<path d="M18.36 6.64a9 9 0 1 1-12.73 0"/><line x1="12" y1="2" x2="12" y2="12"/>',
    refresh: '<polyline points="23 4 23 10 17 10"/><path d="M20.49 15a9 9 0 1 1-2.12-9.36L23 10"/>',
    log_out: '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/>',
    layers: '<polygon points="12 2 2 7 12 12 22 7 12 2"/><polyline points="2 17 12 22 22 17"/><polyline points="2 12 12 17 22 12"/>',
    zap: '<polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>',
    command: '<path d="M18 3a3 3 0 0 0-3 3v12a3 3 0 0 0 3 3 3 3 0 0 0 3-3 3 3 0 0 0-3-3H6a3 3 0 0 0-3 3 3 3 0 0 0 3 3 3 3 0 0 0 3-3V6a3 3 0 0 0-3-3 3 3 0 0 0-3 3 3 3 0 0 0 3 3h12a3 3 0 0 0 3-3 3 3 0 0 0-3-3z"/>',
    copy: '<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>',
    save: '<path d="M19 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11l5 5v11a2 2 0 0 1-2 2z"/><polyline points="17 21 17 13 7 13 7 21"/>',
    undo: '<path d="M9 14L4 9l5-5"/><path d="M4 9h10.5a5.5 5.5 0 0 1 0 11H11"/>',
    video: '<rect x="2" y="6" width="14" height="12" rx="2"/><polygon points="22 8 16 12 22 16 22 8"/>',
    gamepad: '<rect x="2" y="6" width="20" height="12" rx="4"/><line x1="6" y1="12" x2="10" y2="12"/><line x1="8" y1="10" x2="8" y2="14"/>',
    code: '<polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/>',
    music: '<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
    message: '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>',
    sliders: '<line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/>',
    search: '<circle cx="11" cy="11" r="7"/><line x1="21" y1="21" x2="16.65" y2="16.65"/>',
    trash: '<polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/>',
    x_square: '<rect x="3" y="3" width="18" height="18" rx="2"/><line x1="9" y1="9" x2="15" y2="15"/><line x1="15" y1="9" x2="9" y2="15"/>',
    app: '<rect x="3" y="3" width="18" height="18" rx="4"/><rect x="9" y="9" width="6" height="6" rx="1"/>',
    youtube: '<rect x="2.5" y="5" width="19" height="14" rx="4"/><polygon points="10 9.2 15.8 12 10 14.8 10 9.2"/>',
    github: '<path d="M9 19c-4.5 1.4-4.5-2.3-6-3m12 6v-3.5c0-1 .1-1.4-.5-2 2.8-.3 5.5-1.4 5.5-6a4.6 4.6 0 0 0-1.3-3.2 4.2 4.2 0 0 0-.1-3.2s-1.1-.3-3.5 1.3a12.3 12.3 0 0 0-6.2 0C6.5 2.8 5.4 3.1 5.4 3.1a4.2 4.2 0 0 0-.1 3.2A4.6 4.6 0 0 0 4 9.5c0 4.6 2.7 5.7 5.5 6-.6.6-.6 1.2-.5 2V22"/>',
    spotify: '<circle cx="12" cy="12" r="9.5"/><path d="M7.5 9.5c3-1 6.5-.8 9.2.6"/><path d="M8.3 12.8c2.4-.7 5.2-.5 7.4.6"/><path d="M9.2 16c1.8-.5 3.9-.3 5.5.5"/>',
    discord: '<path d="M8.5 17.5L7 19.5c-2.2-.7-3.8-2-4.5-3.5.3-4 1.3-7.5 3-10 1.4-1 2.9-1.5 4.2-1.7l.7 1.4a11 11 0 0 1 3.2 0l.7-1.4c1.3.2 2.8.7 4.2 1.7 1.7 2.5 2.7 6 3 10-.7 1.5-2.3 2.8-4.5 3.5l-1.5-2"/><circle cx="9.2" cy="12.5" r="1.4"/><circle cx="14.8" cy="12.5" r="1.4"/>',
    x_social: '<path d="M4 4l16 16M20 4L4 20"/>',
    instagram: '<rect x="3" y="3" width="18" height="18" rx="5"/><circle cx="12" cy="12" r="4"/><circle cx="17.3" cy="6.7" r="0.8"/>',
    reddit: '<circle cx="12" cy="14" r="7"/><path d="M12 7l1.5-4 4 1"/><circle cx="18.5" cy="4.5" r="1.2"/><circle cx="9.5" cy="13.5" r="1"/><circle cx="14.5" cy="13.5" r="1"/><path d="M9.5 17c1.5 1 3.5 1 5 0"/>',
    netflix: '<path d="M6 20V4l12 16V4"/>',
    whatsapp: '<path d="M12 3a9 9 0 0 0-7.8 13.5L3 21l4.7-1.2A9 9 0 1 0 12 3z"/><path d="M9.5 9.5c.3 1.8 1.7 3.7 3.8 4.6l1.2-1.2 1.8.8-.4 1.8c-1.8.3-4.6-1-6.2-2.8-1.5-1.6-2.2-3.5-1.8-4.8l1.6-.2z"/>',
    gmail: '<rect x="2.5" y="4.5" width="19" height="15" rx="2"/><polyline points="3.5 6 12 13 20.5 6"/>',
    chatgpt: '<circle cx="12" cy="12" r="3"/><path d="M12 2.5v4M12 17.5v4M4.2 7.5l3.5 2M16.3 14.5l3.5 2M19.8 7.5l-3.5 2M7.7 14.5l-3.5 2"/><circle cx="12" cy="12" r="9"/>',
    notion: '<rect x="4" y="3" width="16" height="18" rx="2"/><path d="M8.5 16V8l7 8V8"/>',
    figma: '<path d="M9 3h3a2.5 2.5 0 0 1 0 5H9a2.5 2.5 0 0 1 0-5z"/><path d="M9 8h3v5H9a2.5 2.5 0 0 1 0-5z"/><path d="M9 13h3v3.5a2.5 2.5 0 1 1-3-2.5z"/><circle cx="14.5" cy="10.5" r="2.5"/>',
    twitch: '<path d="M4 3h16v11l-4 4h-4l-3 3v-3H4V3z"/><line x1="10" y1="7.5" x2="10" y2="12"/><line x1="15" y1="7.5" x2="15" y2="12"/>',
    linkedin: '<rect x="3" y="3" width="18" height="18" rx="3"/><line x1="8" y1="11" x2="8" y2="16.5"/><circle cx="8" cy="8" r="0.8"/><path d="M12 16.5V11m0 1.8c.6-1.2 1.6-1.8 2.8-1.8 1.5 0 2.2 1 2.2 2.7v2.8"/>',
    chrome: '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="3.5"/><line x1="12" y1="8.5" x2="20.2" y2="8.5"/><line x1="8.9" y1="13.8" x2="4.5" y2="6.2"/><line x1="15" y1="13.8" x2="10.8" y2="20.8"/>',
  };

  const POPULAR_SITES = [
    { label: "YouTube", icon: "youtube", url: "https://youtube.com", match: ["youtube.com", "youtu.be"] },
    { label: "GitHub", icon: "github", url: "https://github.com", match: ["github.com"] },
    { label: "Spotify", icon: "spotify", url: "https://open.spotify.com", match: ["spotify.com"] },
    { label: "Discord", icon: "discord", url: "https://discord.com/app", match: ["discord.com", "discord.gg"] },
    { label: "ChatGPT", icon: "chatgpt", url: "https://chatgpt.com", match: ["chatgpt.com", "openai.com"] },
    { label: "Gmail", icon: "gmail", url: "https://mail.google.com", match: ["mail.google.com", "gmail.com"] },
    { label: "WhatsApp", icon: "whatsapp", url: "https://web.whatsapp.com", match: ["whatsapp.com"] },
    { label: "X", icon: "x_social", url: "https://x.com", match: ["x.com", "twitter.com"] },
    { label: "Instagram", icon: "instagram", url: "https://instagram.com", match: ["instagram.com"] },
    { label: "Reddit", icon: "reddit", url: "https://reddit.com", match: ["reddit.com"] },
    { label: "Netflix", icon: "netflix", url: "https://netflix.com", match: ["netflix.com"] },
    { label: "Notion", icon: "notion", url: "https://notion.so", match: ["notion.so", "notion.site"] },
    { label: "Figma", icon: "figma", url: "https://figma.com", match: ["figma.com"] },
    { label: "Twitch", icon: "twitch", url: "https://twitch.tv", match: ["twitch.tv"] },
    { label: "LinkedIn", icon: "linkedin", url: "https://linkedin.com", match: ["linkedin.com"] },
    { label: "Google", icon: "chrome", url: "https://google.com", match: ["google.com"] },
  ];

  function detectSitePreset(urlStr) {
    const lower = String(urlStr || "").toLowerCase();
    for (const s of POPULAR_SITES) {
      if (s.match.some((m) => lower.includes(m))) return s;
    }
    return null;
  }

  function svgIcon(name) {
    const p = ICON_PATHS[name] || ICON_PATHS.spark;
    return `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${p}</svg>`;
  }

  function escapeHtml(str) {
    return String(str ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function parseSize(size) {
    const [a, b] = String(size || "1x1").toLowerCase().split("x");
    return [Math.max(1, Number(a) || 1), Math.max(1, Number(b) || 1)];
  }

  function isSliderAction(action) {
    return action === "widget_brightness" || action === "widget_volume";
  }

  /* =========================================================
     UI VIEW STATE (Rust PcSettings is sole source of truth)
  ========================================================= */
  let deckState = null;
  let catalog = null;
  let installedApps = [];
  let appsLoaded = false;
  let appsLoading = false;
  let selectedTileId = null;
  let activeLibTab = "controls";
  let searchQuery = "";
  let linkType = "open_website";
  let recordedShortcut = "";
  let isRecordingKey = false;
  let recManualMods = { Win: false, Ctrl: false, Alt: false, Shift: false };
  let recLivePreview = "";
  let recHadNonMod = false;
  let recPeakMods = [];
  let recToggleMode = ""; // "" | "recording" | "toggle"
  let liveVolumePct = 65;
  let liveBrightPct = 75;
  let booted = false;

  const $ = (id) => document.getElementById(id);

  function showError(msg) {
    const b = $("dsErrorBanner");
    const t = $("dsErrorText");
    if (!b || !t) return;
    t.textContent = String(msg);
    b.classList.remove("hidden");
  }

  function hideError() {
    $("dsErrorBanner")?.classList.add("hidden");
  }

  function updateSyncPill(ms, syncing = false) {
    const pill = $("dsSyncPill");
    const text = $("dsSyncText");
    if (!pill || !text) return;
    pill.classList.toggle("syncing", syncing);
    if (syncing) {
      text.textContent = "Syncing…";
    } else if (ms > 0) {
      text.textContent = `Synced · ${ms}ms`;
    } else {
      text.textContent = "Synced";
    }
  }

  function getActiveProfile() {
    if (!deckState || !deckState.profiles.length) return null;
    return (
      deckState.profiles.find((p) => p.name === deckState.active_profile) ||
      deckState.profiles[0]
    );
  }

  function getActivePage() {
    const prof = getActiveProfile();
    if (!prof || !prof.pages.length) return null;
    return (
      prof.pages.find((pg) => pg.id === deckState.active_page_id) ||
      prof.pages[0]
    );
  }

  /* =========================================================
     TAURI COMMAND DISPATCH (NO SILENT CATCHES)
  ========================================================= */
  async function loadDeckFromRust() {
    if (!invoke) {
      showError("Tauri IPC is unavailable.");
      return;
    }
    try {
      const [st, cat] = await Promise.all([
        invoke("deck_get_state"),
        catalog ? Promise.resolve(catalog) : invoke("deck_get_catalog"),
      ]);
      deckState = st;
      catalog = cat;
      hideError();
      renderAll();
    } catch (err) {
      showError(`Failed to load Deck Studio: ${err}`);
    }
  }

  async function sendIntent(intent) {
    if (!invoke) {
      showError("Tauri IPC is unavailable.");
      return null;
    }
    updateSyncPill(0, true);
    try {
      const next = await invoke("deck_apply_intent", { intent });
      deckState = next;
      hideError();
      updateSyncPill(next.last_sync_ms, false);
      $("dsFullBanner")?.classList.toggle("hidden", !next.page_full);
      renderAll();
      return next;
    } catch (err) {
      updateSyncPill(0, false);
      showError(String(err));
      return null;
    }
  }

  async function runUndo() {
    if (!invoke) return;
    try {
      deckState = await invoke("deck_undo");
      selectedTileId = null;
      closePopover();
      hideError();
      updateSyncPill(deckState.last_sync_ms, false);
      renderAll();
    } catch (err) {
      showError(String(err));
    }
  }

  async function runRedo() {
    if (!invoke) return;
    try {
      deckState = await invoke("deck_redo");
      selectedTileId = null;
      closePopover();
      hideError();
      updateSyncPill(deckState.last_sync_ms, false);
      renderAll();
    } catch (err) {
      showError(String(err));
    }
  }

  async function loadInstalledApps(forceRefresh = false) {
    if (!invoke || appsLoading) return;
    appsLoading = true;
    renderLibrary();
    try {
      installedApps = await invoke("deck_list_apps", { forceRefresh });
      appsLoaded = true;
      hideError();
    } catch (err) {
      showError(`Failed to scan Windows apps: ${err}`);
    } finally {
      appsLoading = false;
      renderLibrary();
    }
  }

  async function testTile(buttonId, confirmed = false) {
    if (!invoke) return;
    try {
      const msg = await invoke("deck_test_tile", { buttonId, confirmed });
      hideError();
      updateSyncPill(0, false);
      if ($("dsSyncText")) $("dsSyncText").textContent = msg.replace(/^Deck:\s*/i, "");
    } catch (err) {
      const msg = String(err);
      if (msg.toLowerCase().includes("confirmation required")) {
        openConfirmModal(
          "Confirm Power Action",
          "Power safety confirmation is enabled. Execute this action on your PC now?",
          "Execute",
          () => testTile(buttonId, true)
        );
      } else {
        showError(msg);
      }
    }
  }

  /* =========================================================
     RENDERING
  ========================================================= */
  function renderAll() {
    if (!deckState) return;
    renderProfiles();
    renderPages();
    renderGrid();
    renderLibrary();

    const btnUndo = $("dsBtnUndo");
    const btnRedo = $("dsBtnRedo");
    if (btnUndo) btnUndo.disabled = !deckState.can_undo;
    if (btnRedo) btnRedo.disabled = !deckState.can_redo;

    const pwr = $("toggleDeckPower");
    const cfm = $("toggleDeckConfirmPower");
    if (pwr) pwr.checked = Boolean(deckState.power_actions_enabled);
    if (cfm) cfm.checked = Boolean(deckState.confirm_power);

    if (selectedTileId) {
      const page = getActivePage();
      const btn = page?.buttons.find((b) => b.id === selectedTileId);
      if (btn) {
        renderPopover(btn);
      } else {
        selectedTileId = null;
        closePopover();
      }
    }
  }

  function renderProfiles() {
    const bar = $("dsProfileTabs");
    const phoneProfs = $("dsPhoneProfiles");
    const active = getActiveProfile();
    if (!bar || !phoneProfs || !active) return;

    bar.innerHTML = deckState.profiles
      .map(
        (p) =>
          `<button type="button" class="ds-pill ${p.id === active.id ? "active" : ""}" data-prof-name="${escapeHtml(p.name)}">${escapeHtml(p.name)}</button>`
      )
      .join("");

    phoneProfs.innerHTML = deckState.profiles
      .map(
        (p) =>
          `<span class="ds-phone-chip ${p.id === active.id ? "active" : ""}">${escapeHtml(p.name)}</span>`
      )
      .join("");

    bar.querySelectorAll("[data-prof-name]").forEach((btn) => {
      btn.addEventListener("click", () => {
        selectedTileId = null;
        closePopover();
        sendIntent({ type: "select_profile", profile_name: btn.dataset.profName });
      });
    });

    const delBtn = $("dsBtnDelProfile");
    if (delBtn) {
      delBtn.disabled = deckState.profiles.length <= 1 || isProtectedHomeProfile(active);
    }
    syncAutoContextProfileOptions();
  }

  function isProtectedHomeProfile(p) {
    if (!p) return true;
    const isFirst = Array.isArray(deckState?.profiles) && deckState.profiles.length > 0 && deckState.profiles[0].id === p.id;
    const isHomeName = String(p.name || "").trim().toLowerCase() === "home";
    return isFirst || isHomeName;
  }

  let acConfig = { enabled: false, debounce_ms: 400, fullscreen_gaming: true, custom_rules: [] };
  let acLoaded = false;
  let isDraggingTile = false;

  function syncAutoContextProfileOptions() {
    const sel = $("acRuleProfile");
    if (!sel || !Array.isArray(deckState?.profiles)) return;
    const prev = sel.value;
    sel.innerHTML = deckState.profiles
      .map((p) => `<option value="${escapeHtml(p.name)}">${escapeHtml(p.name)}</option>`)
      .join("");
    if (prev && deckState.profiles.some((p) => p.name === prev)) {
      sel.value = prev;
    }
  }

  function renderAutoContext() {
    const pill = $("acStatusPill");
    if (pill) pill.textContent = acConfig.enabled ? "ON" : "OFF";
    const btn = $("dsBtnToggleAc");
    if (btn) btn.classList.toggle("active", !!acConfig.enabled);
    const togEn = $("toggleAcEnabled");
    if (togEn) togEn.checked = !!acConfig.enabled;
    const togFs = $("toggleAcFullscreen");
    if (togFs) togFs.checked = acConfig.fullscreen_gaming !== false;
    syncAutoContextProfileOptions();

    const listEl = $("acRulesList");
    if (!listEl) return;
    const rules = Array.isArray(acConfig.custom_rules) ? acConfig.custom_rules : [];
    if (!rules.length) {
      listEl.innerHTML = `<div class="row-sub" style="padding:4px 0;">No custom .exe rules yet. Built-in app matching &amp; desktop snap-back still apply when enabled.</div>`;
      return;
    }
    listEl.innerHTML = rules
      .map(
        (r, idx) => `
      <div class="ac-rule-row">
        <div class="ac-rule-meta">
          <span class="ac-rule-tag">${escapeHtml(r.process_contains || "")}</span>
          <span class="row-sub">→ ${escapeHtml(r.profile_name || "")}</span>
        </div>
        <button type="button" class="ghost-btn sm" data-ac-del="${idx}" title="Remove rule">×</button>
      </div>`
      )
      .join("");
    listEl.querySelectorAll("[data-ac-del]").forEach((delBtnEl) => {
      delBtnEl.addEventListener("click", () => {
        const idx = Number(delBtnEl.dataset.acDel);
        if (!Number.isInteger(idx) || idx < 0) return;
        const nextRules = (acConfig.custom_rules || []).filter((_, i) => i !== idx);
        saveAutoContextConfig({ ...acConfig, custom_rules: nextRules });
      });
    });
  }

  async function loadAutoContextConfig() {
    if (!window.__TAURI__?.core?.invoke) return;
    try {
      const cfg = await window.__TAURI__.core.invoke("get_auto_context_config");
      if (cfg && typeof cfg === "object") {
        acConfig = {
          enabled: !!cfg.enabled,
          debounce_ms: 400,
          fullscreen_gaming: cfg.fullscreen_gaming !== false,
          custom_rules: Array.isArray(cfg.custom_rules) ? cfg.custom_rules : [],
        };
        acLoaded = true;
        renderAutoContext();
      }
    } catch (_) {}
  }

  async function saveAutoContextConfig(next) {
    acConfig = {
      enabled: !!next.enabled,
      debounce_ms: 400,
      fullscreen_gaming: next.fullscreen_gaming !== false,
      custom_rules: Array.isArray(next.custom_rules) ? next.custom_rules : [],
    };
    renderAutoContext();
    if (!window.__TAURI__?.core?.invoke) return;
    try {
      const saved = await window.__TAURI__.core.invoke("save_auto_context_config", { config: acConfig });
      if (saved && typeof saved === "object") {
        acConfig = {
          enabled: !!saved.enabled,
          debounce_ms: 400,
          fullscreen_gaming: saved.fullscreen_gaming !== false,
          custom_rules: Array.isArray(saved.custom_rules) ? saved.custom_rules : [],
        };
        renderAutoContext();
      }
    } catch (err) {
      showError?.(`Failed to save Auto-Context settings: ${err}`);
    }
  }

  function renderPages() {
    const tabs = $("dsPageTabs");
    const counter = $("dsSlotCounter");
    const phoneLabel = $("dsPhonePageLabel");
    const prof = getActiveProfile();
    const page = getActivePage();
    if (!tabs || !prof || !page) return;

    tabs.innerHTML = prof.pages
      .map(
        (pg) => `
      <button type="button" class="ds-pill ${pg.id === page.id ? "active" : ""}" data-page-id="${escapeHtml(pg.id)}">
        <span>${escapeHtml(pg.name)}</span>
        ${prof.pages.length > 1 ? `<span class="ds-pill-close" data-del-page="${escapeHtml(pg.id)}" title="Delete page">×</span>` : ""}
      </button>`
      )
      .join("");

    tabs.querySelectorAll("[data-page-id]").forEach((btn) => {
      btn.addEventListener("click", (e) => {
        if (e.target.dataset.delPage) {
          e.stopPropagation();
          selectedTileId = null;
          closePopover();
          sendIntent({ type: "delete_page", page_id: e.target.dataset.delPage });
          return;
        }
        selectedTileId = null;
        closePopover();
        sendIntent({ type: "select_page", page_id: btn.dataset.pageId });
      });
    });

    const used = page.buttons.reduce((acc, b) => {
      const [cs, rs] = parseSize(b.size);
      return acc + cs * rs;
    }, 0);
    if (counter) counter.textContent = `${used} / 24 cells`;
    const idx = prof.pages.findIndex((p) => p.id === page.id) + 1;
    if (phoneLabel) phoneLabel.textContent = `PAGE ${idx} / ${prof.pages.length}`;
  }

  function renderGrid() {
    const layer = $("dsTilesLayer");
    const blank = $("dsBlankOverlay");
    const page = getActivePage();
    if (!layer || !page) return;

    if (blank) blank.classList.toggle("hidden", page.buttons.length > 0);
    layer.innerHTML = "";

    for (const btn of page.buttons) {
      const [cs, rs] = parseSize(btn.size);
      const col = Math.max(0, btn.col);
      const row = Math.max(0, btn.row);

      const el = document.createElement("div");
      el.className = "ds-tile";
      el.dataset.tileId = btn.id;
      el.style.gridColumn = `${col + 1} / span ${cs}`;
      el.style.gridRow = `${row + 1} / span ${rs}`;

      if (btn.id === selectedTileId) el.classList.add("selected");

      if (isSliderAction(btn.action)) {
        const isHoriz = cs > rs;
        el.classList.add("is-slider", isHoriz ? "slider-horiz" : "slider-vert");
        const pct = Math.max(0, Math.min(100, btn.action === "widget_volume" ? liveVolumePct : liveBrightPct));
        const fillStyle = isHoriz ? `width:calc(${pct}% - 4px)` : `height:calc(${pct}% - 4px)`;
        const handleStyle = isHoriz
          ? `left:clamp(8px, calc(${pct}% - 6px), calc(100% - 12px))`
          : `bottom:clamp(8px, calc(${pct}% - 6px), calc(100% - 12px))`;
        const dotsMarkup = Array.from({ length: 10 }, () => `<span class="ds-slider-dot"></span>`).join("");
        el.innerHTML = `
          <div class="ds-slider-track">
            <div class="ds-slider-fill" style="${fillStyle}"></div>
            <div class="ds-slider-dots" aria-hidden="true">${dotsMarkup}</div>
            <div class="ds-slider-handle" style="${handleStyle}" aria-hidden="true"></div>
            <div class="ds-slider-content">
              <div class="ds-slider-meta">
                ${svgIcon(btn.icon)}
                <span class="ds-slider-name">${escapeHtml(btn.name)}</span>
              </div>
              <span class="ds-slider-pct mono-num">${pct}%</span>
            </div>
          </div>
          <div class="ds-resize-handle" data-resize="${escapeHtml(btn.id)}" title="Drag corner to resize"></div>
        `;
      } else {
        if (cs > rs) el.classList.add("wide-btn");
        const iconMarkup = isSafeImageDataUrl(btn.icon_data_url)
          ? `<img src="${escapeHtml(btn.icon_data_url)}" alt="" />`
          : svgIcon(btn.icon);
        const sub =
          btn.action === "hotkey" && btn.target
            ? btn.target
            : btn.action === "macro_chain"
            ? `${(btn.steps || []).length || btn.target.split(";").filter(Boolean).length} steps`
            : "";

        el.innerHTML = `
          <div class="ds-tile-icon">${iconMarkup}</div>
          <div style="min-width:0;max-width:100%;overflow:hidden;">
            <div class="ds-tile-label">${escapeHtml(btn.name)}</div>
            ${sub ? `<div class="ds-tile-sub mono-num">${escapeHtml(sub)}</div>` : ""}
          </div>
          <div class="ds-resize-handle" data-resize="${escapeHtml(btn.id)}" title="Drag corner to resize"></div>
        `;
      }

      attachTileEvents(el, btn);
      layer.appendChild(el);
    }
  }

  /* =========================================================
     LIBRARY (ALWAYS VISIBLE, GLOBAL SEARCH, 4 TABS)
  ========================================================= */
  function renderLibrary() {
    const body = $("dsLibBody");
    if (!body || !catalog) return;

    document.querySelectorAll(".ds-tab-btn").forEach((t) => {
      t.classList.toggle("active", t.dataset.dsTab === activeLibTab);
    });

    const q = searchQuery.trim().toLowerCase();
    if (q) {
      const results = [];
      catalog.controls.forEach((g) =>
        g.items.forEach((it) => {
          if (
            it.label.toLowerCase().includes(q) ||
            it.meta.toLowerCase().includes(q) ||
            it.action.toLowerCase().includes(q)
          ) {
            results.push({ type: "catalog", item: it });
          }
        })
      );
      catalog.shortcut_presets.forEach((it) => {
        if (it.label.toLowerCase().includes(q) || it.meta.toLowerCase().includes(q)) {
          results.push({ type: "catalog", item: it });
        }
      });
      POPULAR_SITES.forEach((site) => {
        if (site.label.toLowerCase().includes(q) || site.url.toLowerCase().includes(q)) {
          results.push({
            type: "catalog",
            item: {
              label: site.label,
              icon: site.icon,
              size: "1x1",
              action: "open_website",
              target: site.url,
              meta: site.url.replace(/^https?:\/\//, ""),
              link_type: "open_website",
            },
          });
        }
      });
      installedApps.forEach((app) => {
        if (app.name.toLowerCase().includes(q) || app.aumid.toLowerCase().includes(q)) {
          results.push({ type: "app", app });
        }
      });

      if (!results.length) {
        body.innerHTML = `<div class="row-sub" style="text-align:center;padding:24px 8px;">No matches for "${escapeHtml(searchQuery)}"</div>`;
        return;
      }
      body.innerHTML = `<div class="ds-group-title"><span>Results (${results.length})</span></div><div class="ds-lib-grid" id="dsSearchResultsGrid"></div>`;
      const grid = $("dsSearchResultsGrid");
      results.forEach((r) => {
        if (r.type === "app") grid.appendChild(buildAppItemEl(r.app));
        else grid.appendChild(buildCatalogItemEl(r.item));
      });
      return;
    }

    body.innerHTML = "";

    if (activeLibTab === "controls") {
      catalog.controls.forEach((group) => {
        const wrap = document.createElement("div");
        wrap.innerHTML = `<div class="ds-group-title"><span>${escapeHtml(group.group)}</span></div>`;
        const grid = document.createElement("div");
        grid.className = "ds-lib-grid";
        group.items.forEach((it) => grid.appendChild(buildCatalogItemEl(it)));
        wrap.appendChild(grid);
        body.appendChild(wrap);
      });
    } else if (activeLibTab === "apps") {
      if (!appsLoaded && !appsLoading) {
        loadInstalledApps(false);
      }
      const head = document.createElement("div");
      head.className = "ds-builder-card";
      head.innerHTML = `
        <div class="inline-actions" style="justify-content:space-between;">
          <span class="field-label" style="margin:0;">Windows &amp; Store Apps (${installedApps.length})</span>
          <div class="inline-actions">
            <button type="button" class="secondary-btn sm" id="dsBtnRefreshApps">${appsLoading ? "Scanning…" : "Refresh"}</button>
            <button type="button" class="primary-btn sm" id="dsBtnBrowseExe">Browse .exe</button>
          </div>
        </div>
      `;
      body.appendChild(head);

      head.querySelector("#dsBtnRefreshApps").addEventListener("click", () => loadInstalledApps(true));
      head.querySelector("#dsBtnBrowseExe").addEventListener("click", async () => {
        try {
          const picked = await invoke("deck_browse_path", { kind: "exe" });
          if (!picked) return;
          const base = picked.split(/[\\/]/).pop().replace(/\.(exe|lnk|bat|cmd)$/i, "");
          addNewButton({
            name: base || "App",
            icon: "app",
            size: "1x1",
            action: "open_app",
            target: picked,
          });
        } catch (err) {
          showError(`Browse failed: ${err}`);
        }
      });

      if (appsLoading && !installedApps.length) {
        const loading = document.createElement("div");
        loading.className = "row-sub";
        loading.style.padding = "18px 4px";
        loading.textContent = "Scanning shell:AppsFolder natively…";
        body.appendChild(loading);
      } else {
        const grid = document.createElement("div");
        grid.className = "ds-lib-grid";
        installedApps.forEach((app) => grid.appendChild(buildAppItemEl(app)));
        body.appendChild(grid);
      }
    } else if (activeLibTab === "shortcuts") {
      const card = document.createElement("div");
      card.className = "ds-builder-card";
      const recDisplay = isRecordingKey
        ? (recLivePreview || "Press any key or combo…")
        : (recordedShortcut || "Click here & press keys");
      const modChips = ["Win", "Ctrl", "Alt", "Shift"]
        .map(
          (m) =>
            `<button type="button" class="ds-type-pill ${recManualMods[m] ? "active" : ""}" data-rec-mod="${m}">${m}</button>`
        )
        .join("");
      card.innerHTML = `
        <span class="field-label" style="margin:0;">Key Recorder (every key + modifiers)</span>
        <div id="dsKeyRecorder" class="ds-rec-box ${isRecordingKey ? "recording" : ""}" tabindex="0">${escapeHtml(recDisplay)}</div>
        <div class="ds-type-pills" title="Toggle modifiers (handy for Win+D, Alt+Tab, etc.)">${modChips}</div>
        <div class="ds-type-pills" style="margin-top:4px;" title="Live tile indicator when tapped">
          <button type="button" class="ds-type-pill ${recToggleMode === "" ? "active" : ""}" data-rec-ind="">Normal</button>
          <button type="button" class="ds-type-pill ${recToggleMode === "recording" ? "active" : ""}" data-rec-ind="recording">● Recording</button>
          <button type="button" class="ds-type-pill ${recToggleMode === "toggle" ? "active" : ""}" data-rec-ind="toggle">Toggle</button>
        </div>
        <div class="inline-actions">
          <input id="dsKeyLabel" class="glass-input" type="text" placeholder="Button label" value="${escapeHtml(recordedShortcut)}" />
          <button id="dsBtnAddKey" class="primary-btn sm" type="button" ${recordedShortcut ? "" : "disabled"}>Add</button>
        </div>
      `;
      body.appendChild(card);

      const recBox = card.querySelector("#dsKeyRecorder");
      recBox.addEventListener("click", () => {
        isRecordingKey = true;
        recLivePreview = "";
        recHadNonMod = false;
        recPeakMods = [];
        renderLibrary();
        $("dsKeyRecorder")?.focus();
      });
      if (isRecordingKey) {
        setTimeout(() => $("dsKeyRecorder")?.focus(), 0);
      }

      card.querySelectorAll("[data-rec-mod]").forEach((btn) => {
        btn.addEventListener("click", () => {
          const m = btn.dataset.recMod;
          recManualMods[m] = !recManualMods[m];
          const activeList = ["Win", "Ctrl", "Alt", "Shift"].filter((k) => recManualMods[k]);
          if (activeList.length && !isRecordingKey) {
            // If user already has a base key, update combo; otherwise start recording with those modifiers
            isRecordingKey = true;
            recLivePreview = activeList.join("+") + " + …";
            recPeakMods = [...activeList];
          }
          renderLibrary();
          if (isRecordingKey) $("dsKeyRecorder")?.focus();
        });
      });

      card.querySelectorAll("[data-rec-ind]").forEach((btn) => {
        btn.addEventListener("click", () => {
          recToggleMode = btn.dataset.recInd || "";
          renderLibrary();
        });
      });

      card.querySelector("#dsBtnAddKey").addEventListener("click", () => {
        if (!recordedShortcut) return;
        const name = card.querySelector("#dsKeyLabel").value.trim() || recordedShortcut;
        addNewButton({
          name,
          icon: recToggleMode === "recording" ? "video" : "command",
          size: "1x1",
          action: "hotkey",
          target: recordedShortcut.toLowerCase(),
          toggle_mode: recToggleMode,
        });
        recordedShortcut = "";
        recManualMods = { Win: false, Ctrl: false, Alt: false, Shift: false };
        recLivePreview = "";
        recToggleMode = "";
        renderLibrary();
      });

      const wrap = document.createElement("div");
      wrap.innerHTML = `<div class="ds-group-title"><span>Presets</span></div>`;
      const grid = document.createElement("div");
      grid.className = "ds-lib-grid";
      catalog.shortcut_presets.forEach((it) => grid.appendChild(buildCatalogItemEl(it)));
      wrap.appendChild(grid);
      body.appendChild(wrap);
    } else if (activeLibTab === "links") {
      const placeholders = {
        open_website: "https://github.com/omkarnub/Solenne",
        open_folder: "C:\\Users\\Omkar\\Projects",
        open_file: "C:\\Docs\\notes.pdf",
        custom_command: "wt.exe -d .",
      };
      const canBrowse = linkType === "open_folder" || linkType === "open_file";
      const card = document.createElement("div");
      card.className = "ds-builder-card";
      card.innerHTML = `
        <div class="ds-type-pills">
          <button type="button" class="ds-type-pill ${linkType === "open_website" ? "active" : ""}" data-lt="open_website">Website</button>
          <button type="button" class="ds-type-pill ${linkType === "open_folder" ? "active" : ""}" data-lt="open_folder">Folder</button>
          <button type="button" class="ds-type-pill ${linkType === "open_file" ? "active" : ""}" data-lt="open_file">File</button>
          <button type="button" class="ds-type-pill ${linkType === "custom_command" ? "active" : ""}" data-lt="custom_command">Command</button>
        </div>
        <input id="dsLinkLabel" class="glass-input" type="text" placeholder="Tile label" />
        <div class="inline-actions">
          <input id="dsLinkTarget" class="glass-input mono-num" type="text" placeholder="${placeholders[linkType]}" />
          ${canBrowse ? `<button type="button" class="secondary-btn sm" id="dsBtnBrowseLink">Browse</button>` : ""}
        </div>
        <button type="button" class="primary-btn sm" id="dsBtnAddLink">Add to Deck</button>
      `;
      body.appendChild(card);

      card.querySelectorAll("[data-lt]").forEach((b) => {
        b.addEventListener("click", () => {
          linkType = b.dataset.lt;
          renderLibrary();
        });
      });

      const browseBtn = card.querySelector("#dsBtnBrowseLink");
      if (browseBtn) {
        browseBtn.addEventListener("click", async () => {
          try {
            const kind = linkType === "open_folder" ? "folder" : "file";
            const picked = await invoke("deck_browse_path", { kind });
            if (picked) {
              card.querySelector("#dsLinkTarget").value = picked;
              const lbl = card.querySelector("#dsLinkLabel");
              if (!lbl.value) lbl.value = picked.split(/[\\/]/).pop() || "Link";
            }
          } catch (err) {
            showError(`Browse failed: ${err}`);
          }
        });
      }

      card.querySelector("#dsBtnAddLink").addEventListener("click", () => {
        const target = card.querySelector("#dsLinkTarget").value.trim();
        if (!target) {
          showError("Enter a URL, path, or command first.");
          return;
        }
        const iconMap = {
          open_website: "globe",
          open_folder: "folder",
          open_file: "file",
          custom_command: "terminal",
        };
        const detected = linkType === "open_website" ? detectSitePreset(target) : null;
        const name =
          card.querySelector("#dsLinkLabel").value.trim() ||
          detected?.label ||
          target.split(/[\\/]/).pop().slice(0, 18) ||
          "Link";
        addNewButton({
          name,
          icon: detected?.icon || iconMap[linkType] || "globe",
          size: "1x1",
          action: linkType,
          target,
          link_type: linkType,
        });
        card.querySelector("#dsLinkLabel").value = "";
        card.querySelector("#dsLinkTarget").value = "";
      });

      // Popular Websites quick-add grid with dedicated monochrome SVGs
      const popWrap = document.createElement("div");
      popWrap.innerHTML = `<div class="ds-group-title"><span>Popular Websites</span></div>`;
      const popGrid = document.createElement("div");
      popGrid.className = "ds-lib-grid";
      POPULAR_SITES.forEach((site) => {
        popGrid.appendChild(
          buildCatalogItemEl({
            label: site.label,
            icon: site.icon,
            size: "1x1",
            action: "open_website",
            target: site.url,
            meta: site.url.replace(/^https?:\/\//, ""),
            link_type: "open_website",
          })
        );
      });
      popWrap.appendChild(popGrid);
      body.appendChild(popWrap);
    }
  }

  function makeButtonPayload(spec) {
    return {
      id: "",
      name: spec.name,
      icon: spec.icon || "spark",
      color: "neutral",
      size: spec.size || "1x1",
      action: spec.action,
      target: spec.target || "",
      col: -1,
      row: -1,
      icon_data_url: spec.icon_data_url || "",
      steps: spec.steps || [],
      link_type: spec.link_type || "",
      toggle_mode: spec.toggle_mode || "",
      hold_to_confirm: Boolean(spec.hold_to_confirm),
    };
  }

  function addNewButton(spec, col = null, row = null) {
    const page = getActivePage();
    if (!page) return;
    sendIntent({
      type: "add_tile",
      page_id: page.id,
      button: makeButtonPayload(spec),
      col,
      row,
    });
  }

  function buildCatalogItemEl(item) {
    const el = document.createElement("div");
    el.className = "ds-lib-item";
    el.innerHTML = `
      <div class="ds-lib-ico">${svgIcon(item.icon)}</div>
      <div class="ds-lib-text">
        <div class="ds-lib-name">${escapeHtml(item.label)}</div>
        <div class="ds-lib-meta mono-num">${escapeHtml(item.meta)}</div>
      </div>
    `;
    attachLibraryDrag(el, {
      name: item.label,
      icon: item.icon,
      size: item.size || "1x1",
      action: item.action,
      target: item.target || "",
      steps: item.steps || [],
      link_type: item.link_type || "",
      toggle_mode: item.toggle_mode || "",
      hold_to_confirm: Boolean(item.hold_to_confirm),
    });
    return el;
  }

  function buildAppItemEl(app) {
    const el = document.createElement("div");
    el.className = "ds-lib-item";
    const safeIconUrl = isSafeImageDataUrl(app.icon_data_url) ? app.icon_data_url : "";
    const ico = safeIconUrl
      ? `<img src="${escapeHtml(safeIconUrl)}" alt="" />`
      : svgIcon("app");
    el.innerHTML = `
      <div class="ds-lib-ico">${ico}</div>
      <div class="ds-lib-text">
        <div class="ds-lib-name">${escapeHtml(app.name)}</div>
        <div class="ds-lib-meta">App</div>
      </div>
    `;
    attachLibraryDrag(el, {
      name: app.name,
      icon: "app",
      size: "1x1",
      action: "open_app",
      target: app.target,
      icon_data_url: safeIconUrl,
    });
    return el;
  }

  /* =========================================================
     POINTER DRAG, DROP, SWAP, REMOVE OFF-GRID, CORNER RESIZE
  ========================================================= */
  function getGridCell(x, y) {
    const grid = $("dsDeckGrid");
    if (!grid) return null;
    const r = grid.getBoundingClientRect();
    if (x < r.left || x > r.right || y < r.top || y > r.bottom) return null;
    return {
      col: Math.min(COLS - 1, Math.max(0, Math.floor(((x - r.left) / r.width) * COLS))),
      row: Math.min(ROWS - 1, Math.max(0, Math.floor(((y - r.top) / r.height) * ROWS))),
    };
  }

  function clearHighlights() {
    document.querySelectorAll(".ds-grid-slot.drop-valid").forEach((s) => s.classList.remove("drop-valid"));
    document.querySelectorAll(".ds-tile.swap-target").forEach((t) => t.classList.remove("swap-target"));
  }

  function getTileAtCell(col, row) {
    const page = getActivePage();
    if (!page) return null;
    return (
      page.buttons.find((b) => {
        const [cs, rs] = parseSize(b.size);
        return col >= b.col && col < b.col + cs && row >= b.row && row < b.row + rs;
      }) || null
    );
  }

  function attachLibraryDrag(el, spec) {
    el.addEventListener("pointerdown", (e) => {
      if (e.button !== 0) return;
      e.preventDefault();
      const sx = e.clientX;
      const sy = e.clientY;
      let dragging = false;
      const ghost = $("dsDragGhost");

      const onMove = (ev) => {
        if (!dragging && Math.hypot(ev.clientX - sx, ev.clientY - sy) > 6) {
          dragging = true;
          isDraggingTile = true;
          ghost.innerHTML = `<span>${escapeHtml(spec.name)}</span>`;
          ghost.classList.remove("hidden", "removing");
        }
        if (!dragging) return;
        ghost.style.left = ev.clientX + "px";
        ghost.style.top = ev.clientY + "px";
        clearHighlights();
        const cell = getGridCell(ev.clientX, ev.clientY);
        if (cell) {
          const slot = document.querySelector(`.ds-grid-slot[data-col="${cell.col}"][data-row="${cell.row}"]`);
          if (slot) slot.classList.add("drop-valid");
        }
      };

      const cleanupLibDrag = () => {
        isDraggingTile = false;
        window.removeEventListener("pointermove", onMove);
        window.removeEventListener("pointerup", onUp);
        window.removeEventListener("pointercancel", onCancel);
        ghost.classList.add("hidden");
        clearHighlights();
      };

      const onUp = (ev) => {
        cleanupLibDrag();
        if (!dragging) {
          addNewButton(spec, null, null);
          return;
        }
        const cell = getGridCell(ev.clientX, ev.clientY);
        if (cell) addNewButton(spec, cell.col, cell.row);
      };

      const onCancel = () => {
        cleanupLibDrag();
      };

      window.addEventListener("pointermove", onMove);
      window.addEventListener("pointerup", onUp);
      window.addEventListener("pointercancel", onCancel);
    });
  }

  function attachTileEvents(el, btn) {
    el.addEventListener("contextmenu", (e) => {
      e.preventDefault();
      selectedTileId = btn.id;
      renderGrid();
      openContextMenu(e.clientX, e.clientY, btn);
    });

    const handle = el.querySelector(".ds-resize-handle");
    if (handle) {
      handle.addEventListener("pointerdown", (e) => {
        if (e.button !== 0) return;
        e.stopPropagation();
        e.preventDefault();
        startResize(btn);
      });
    }

    el.addEventListener("pointerdown", (e) => {
      if (e.button !== 0 || e.target.closest(".ds-resize-handle")) return;
      e.preventDefault();
      closeContextMenu();
      const sx = e.clientX;
      const sy = e.clientY;
      let dragging = false;
      const ghost = $("dsDragGhost");

      const onMove = (ev) => {
        if (!dragging && Math.hypot(ev.clientX - sx, ev.clientY - sy) > 6) {
          dragging = true;
          isDraggingTile = true;
          closePopover();
          el.classList.add("dragging-source");
          ghost.classList.remove("hidden");
        }
        if (!dragging) return;
        ghost.style.left = ev.clientX + "px";
        ghost.style.top = ev.clientY + "px";
        clearHighlights();

        const cell = getGridCell(ev.clientX, ev.clientY);
        if (!cell) {
          ghost.classList.add("removing");
          ghost.textContent = `Release to remove "${btn.name}"`;
          return;
        }
        ghost.classList.remove("removing");
        ghost.textContent = btn.name;

        const target = getTileAtCell(cell.col, cell.row);
        if (target && target.id !== btn.id) {
          document.querySelector(`.ds-tile[data-tile-id="${CSS.escape(String(target.id))}"]`)?.classList.add("swap-target");
        } else {
          document.querySelector(`.ds-grid-slot[data-col="${cell.col}"][data-row="${cell.row}"]`)?.classList.add("drop-valid");
        }
      };

      const cleanupTileDrag = () => {
        isDraggingTile = false;
        window.removeEventListener("pointermove", onMove);
        window.removeEventListener("pointerup", onUp);
        window.removeEventListener("pointercancel", onCancel);
        el.classList.remove("dragging-source");
        ghost.classList.add("hidden");
        clearHighlights();
      };

      const onUp = (ev) => {
        cleanupTileDrag();

        if (!dragging) {
          selectedTileId = btn.id;
          renderGrid();
          renderPopover(btn);
          return;
        }

        const page = getActivePage();
        if (!page) return;
        const cell = getGridCell(ev.clientX, ev.clientY);
        if (!cell) {
          if (selectedTileId === btn.id) selectedTileId = null;
          sendIntent({ type: "remove_tile", page_id: page.id, button_id: btn.id });
          return;
        }
        const target = getTileAtCell(cell.col, cell.row);
        if (target && target.id !== btn.id) {
          sendIntent({ type: "swap_tiles", page_id: page.id, source_id: btn.id, target_id: target.id });
        } else {
          sendIntent({ type: "move_tile", page_id: page.id, button_id: btn.id, col: cell.col, row: cell.row });
        }
      };

      const onCancel = () => {
        cleanupTileDrag();
      };

      window.addEventListener("pointermove", onMove);
      window.addEventListener("pointerup", onUp);
      window.addEventListener("pointercancel", onCancel);
    });
  }

  function startResize(btn) {
    const page = getActivePage();
    const layer = $("dsTilesLayer");
    if (!page || !layer) return;
    isDraggingTile = true;
    closePopover();

    const [origCS, origRS] = parseSize(btn.size);
    const ghost = document.createElement("div");
    ghost.className = "ds-resize-ghost";
    layer.appendChild(ghost);

    let nextCS = origCS;
    let nextRS = origRS;

    function update(cs, rs) {
      nextCS = cs;
      nextRS = rs;
      ghost.style.gridColumn = `${btn.col + 1} / span ${cs}`;
      ghost.style.gridRow = `${btn.row + 1} / span ${rs}`;
      const orient = isSliderAction(btn.action) ? (cs > rs ? " · Horiz" : " · Vert") : "";
      ghost.textContent = `${cs}×${rs}${orient}`;
    }

    update(origCS, origRS);

    const onMove = (ev) => {
      const grid = $("dsDeckGrid");
      const r = grid.getBoundingClientRect();
      const rx = Math.max(0, Math.min(r.width - 1, ev.clientX - r.left));
      const ry = Math.max(0, Math.min(r.height - 1, ev.clientY - r.top));
      const tc = Math.floor((rx / r.width) * COLS);
      const tr = Math.floor((ry / r.height) * ROWS);
      const cs = Math.max(1, Math.min(COLS - btn.col, tc - btn.col + 1));
      const rs = Math.max(1, Math.min(ROWS - btn.row, tr - btn.row + 1));
      update(cs, rs);
    };

    const cleanupResize = () => {
      isDraggingTile = false;
      window.removeEventListener("pointermove", onMove);
      window.removeEventListener("pointerup", onUp);
      window.removeEventListener("pointercancel", onCancel);
      ghost.remove();
    };

    const onUp = () => {
      cleanupResize();
      if (nextCS !== origCS || nextRS !== origRS) {
        sendIntent({
          type: "resize_tile",
          page_id: page.id,
          button_id: btn.id,
          col_span: nextCS,
          row_span: nextRS,
        });
      }
    };

    const onCancel = () => {
      cleanupResize();
    };

    window.addEventListener("pointermove", onMove);
    window.addEventListener("pointerup", onUp);
    window.addEventListener("pointercancel", onCancel);
  }

  /* =========================================================
     FLOATING TILE POPOVER (NEVER REPLACES LIBRARY)
  ========================================================= */
  function closePopover() {
    $("dsTilePopover")?.classList.add("hidden");
  }

  function positionPopover(tileId) {
    const pop = $("dsTilePopover");
    const tileEl = document.querySelector(`.ds-tile[data-tile-id="${CSS.escape(String(tileId))}"]`);
    const libEl = document.querySelector(".ds-library");
    if (!pop || !tileEl) return;

    const tr = tileEl.getBoundingClientRect();
    const maxRight = libEl && window.innerWidth > 1020 ? libEl.getBoundingClientRect().left - 12 : window.innerWidth - 12;
    const popW = 310;
    const popH = Math.min(pop.scrollHeight || 420, window.innerHeight - 90);

    let left = tr.right + 12;
    if (left + popW > maxRight) left = tr.left - popW - 12;
    if (left < 12) left = Math.max(12, Math.min(maxRight - popW, tr.left));

    let top = Math.max(56, Math.min(window.innerHeight - popH - 14, tr.top));
    pop.style.left = left + "px";
    pop.style.top = top + "px";
  }

  function renderPopover(btn) {
    const pop = $("dsTilePopover");
    const page = getActivePage();
    if (!pop || !page || !catalog) return;

    const sizeChoices = isSliderAction(btn.action)
      ? ["1x2", "1x3", "2x3", "2x1", "3x1", "4x1", "6x1", "8x1"]
      : ["1x1", "2x1", "3x1", "4x1", "1x2", "2x2"];

    const sizeHtml = sizeChoices
      .map((s) => `<button type="button" class="ds-size-pill ${btn.size === s ? "active" : ""}" data-pop-size="${s}">${s}</button>`)
      .join("");

    const iconsHtml = catalog.icon_names
      .map(
        (name) =>
          `<button type="button" class="ds-ico-opt ${btn.icon === name && !btn.icon_data_url ? "active" : ""}" data-pop-ico="${name}" title="${name}">${svgIcon(name)}</button>`
      )
      .join("");

    let extraHtml = "";
    if (btn.action === "hotkey") {
      extraHtml = `
        <div class="field-group">
          <span class="field-label">Hotkey</span>
          <div id="dsPopKeyRec" class="ds-rec-box mono-num" tabindex="0">${escapeHtml(btn.target || "Click to record")}</div>
        </div>
      `;
    } else if (["open_app", "open_website", "open_folder", "open_file", "custom_command", "custom_webhook"].includes(btn.action)) {
      extraHtml = `
        <div class="field-group">
          <label class="field-label" for="dsPopTarget">Target</label>
          <input id="dsPopTarget" class="glass-input mono-num" type="text" value="${escapeHtml(btn.target)}" />
        </div>
      `;
    } else if (btn.action === "macro_chain") {
      const steps = btn.steps || [];
      const stepsHtml = steps.length
        ? steps
            .map(
              (st, i) => `
            <div class="ds-macro-step">
              <span class="ds-macro-idx mono-num">${i + 1}</span>
              <span class="ds-macro-text">${escapeHtml(st.label)}</span>
              <button type="button" class="ds-mini-btn" data-mup="${i}" ${i === 0 ? "disabled" : ""}>↑</button>
              <button type="button" class="ds-mini-btn" data-mdown="${i}" ${i === steps.length - 1 ? "disabled" : ""}>↓</button>
              <button type="button" class="ds-mini-btn" data-mdel="${i}">×</button>
            </div>`
            )
            .join("")
        : `<div class="row-sub">No steps yet. Add a step below.</div>`;
      const opts = catalog.macro_step_options
        .map((o, i) => `<option value="${i}">${escapeHtml(o.label)}</option>`)
        .join("");

      extraHtml = `
        <div class="field-group">
          <span class="field-label">Macro Steps (${steps.length})</span>
          <div class="ds-macro-steps">${stepsHtml}</div>
          <div class="inline-actions" style="margin-top:6px;">
            <select id="dsPopMacroSel" class="glass-select" style="flex:1;">${opts}</select>
            <button type="button" id="dsPopMacroAdd" class="primary-btn sm">+ Step</button>
          </div>
        </div>
      `;
    }

    pop.innerHTML = `
      <div class="ds-pop-head">
        <span class="micro-pill">${escapeHtml(btn.action)}</span>
        <div class="inline-actions">
          <button type="button" class="secondary-btn sm" id="dsPopTest">Test</button>
          <button type="button" class="ghost-btn danger" id="dsPopDel">Delete</button>
          <button type="button" class="ghost-btn" id="dsPopClose">×</button>
        </div>
      </div>

      <div class="field-group">
        <label class="field-label" for="dsPopName">Label</label>
        <input id="dsPopName" class="glass-input" type="text" value="${escapeHtml(btn.name)}" maxlength="32" />
      </div>

      <div class="field-group">
        <span class="field-label">Size (${escapeHtml(btn.size)})</span>
        <div class="ds-size-grid">${sizeHtml}</div>
      </div>

      ${extraHtml}

      <div class="field-group">
        <span class="field-label">Tile Indicator</span>
        <div class="ds-type-pills">
          <button type="button" class="ds-type-pill ${(btn.toggle_mode || "") === "" ? "active" : ""}" data-pop-ind="">Normal</button>
          <button type="button" class="ds-type-pill ${btn.toggle_mode === "recording" ? "active" : ""}" data-pop-ind="recording">● Recording</button>
          <button type="button" class="ds-type-pill ${btn.toggle_mode === "toggle" ? "active" : ""}" data-pop-ind="toggle">Toggle</button>
        </div>
      </div>

      <div class="field-group">
        <span class="field-label">Safety</span>
        <div class="ds-type-pills">
          <button type="button" class="ds-type-pill ${!btn.hold_to_confirm ? "active" : ""}" data-pop-hold="0">Instant Tap</button>
          <button type="button" class="ds-type-pill ${btn.hold_to_confirm ? "active" : ""}" data-pop-hold="1">Hold to Confirm</button>
        </div>
      </div>

      <div class="field-group">
        <span class="field-label">Icon</span>
        <div class="ds-ico-picker">${iconsHtml}</div>
      </div>
    `;

    pop.classList.remove("hidden");
    positionPopover(btn.id);

    pop.querySelector("#dsPopClose").addEventListener("click", () => {
      selectedTileId = null;
      closePopover();
      renderGrid();
    });
    pop.querySelector("#dsPopTest").addEventListener("click", () => testTile(btn.id, false));
    pop.querySelector("#dsPopDel").addEventListener("click", () => {
      selectedTileId = null;
      closePopover();
      sendIntent({ type: "remove_tile", page_id: page.id, button_id: btn.id });
    });

    const nameInp = pop.querySelector("#dsPopName");
    nameInp.addEventListener("change", () => {
      sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, name: nameInp.value });
    });

    pop.querySelectorAll("[data-pop-size]").forEach((b) => {
      b.addEventListener("click", () => {
        sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, size: b.dataset.popSize });
      });
    });

    pop.querySelectorAll("[data-pop-ind]").forEach((b) => {
      b.addEventListener("click", () => {
        sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, toggle_mode: b.dataset.popInd || "" });
      });
    });

    pop.querySelectorAll("[data-pop-hold]").forEach((b) => {
      b.addEventListener("click", () => {
        sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, hold_to_confirm: b.dataset.popHold === "1" });
      });
    });

    pop.querySelectorAll("[data-pop-ico]").forEach((b) => {
      b.addEventListener("click", () => {
        sendIntent({
          type: "update_tile",
          page_id: page.id,
          button_id: btn.id,
          icon: b.dataset.popIco,
          icon_data_url: "",
        });
      });
    });

    const targetInp = pop.querySelector("#dsPopTarget");
    if (targetInp) {
      targetInp.addEventListener("change", () => {
        sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, target: targetInp.value });
      });
    }

    const keyRec = pop.querySelector("#dsPopKeyRec");
    if (keyRec) {
      keyRec.addEventListener("click", () => {
        keyRec.classList.add("recording");
        keyRec.textContent = "Press any key or combo…";
        let peakMods = [];
        let done = false;
        const finish = (combo) => {
          if (done) return;
          done = true;
          window.removeEventListener("keydown", onKeyDown, true);
          window.removeEventListener("keyup", onKeyUp, true);
          sendIntent({
            type: "update_tile",
            page_id: page.id,
            button_id: btn.id,
            target: combo.toLowerCase(),
          });
        };
        const onKeyDown = (ev) => {
          ev.preventDefault();
          ev.stopPropagation();
          const mods = getModifierList(ev, false);
          if (mods.length >= peakMods.length) peakMods = mods;
          const combo = formatKeyEvent(ev, false);
          if (combo) {
            finish(combo);
          } else if (mods.length) {
            keyRec.textContent = mods.join("+") + " + …";
          }
        };
        const onKeyUp = (ev) => {
          ev.preventDefault();
          ev.stopPropagation();
          if (!done && peakMods.length && !ev.ctrlKey && !ev.altKey && !ev.shiftKey && !ev.metaKey) {
            finish(peakMods.join("+"));
          }
        };
        window.addEventListener("keydown", onKeyDown, true);
        window.addEventListener("keyup", onKeyUp, true);
      });
    }

    const macroAdd = pop.querySelector("#dsPopMacroAdd");
    if (macroAdd) {
      macroAdd.addEventListener("click", () => {
        const idx = Number(pop.querySelector("#dsPopMacroSel").value);
        const opt = catalog.macro_step_options[idx];
        if (!opt) return;
        const nextSteps = [...(btn.steps || []), { ...opt }];
        sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, steps: nextSteps });
      });
      pop.querySelectorAll("[data-mup]").forEach((b) => {
        b.addEventListener("click", () => {
          const i = Number(b.dataset.mup);
          const nextSteps = [...(btn.steps || [])];
          if (i <= 0) return;
          [nextSteps[i - 1], nextSteps[i]] = [nextSteps[i], nextSteps[i - 1]];
          sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, steps: nextSteps });
        });
      });
      pop.querySelectorAll("[data-mdown]").forEach((b) => {
        b.addEventListener("click", () => {
          const i = Number(b.dataset.mdown);
          const nextSteps = [...(btn.steps || [])];
          if (i >= nextSteps.length - 1) return;
          [nextSteps[i + 1], nextSteps[i]] = [nextSteps[i], nextSteps[i + 1]];
          sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, steps: nextSteps });
        });
      });
      pop.querySelectorAll("[data-mdel]").forEach((b) => {
        b.addEventListener("click", () => {
          const i = Number(b.dataset.mdel);
          const nextSteps = [...(btn.steps || [])];
          nextSteps.splice(i, 1);
          sendIntent({ type: "update_tile", page_id: page.id, button_id: btn.id, steps: nextSteps });
        });
      });
    }
  }

  /* =========================================================
     RIGHT-CLICK CONTEXT MENU & IN-PAGE MODALS
  ========================================================= */
  function openContextMenu(x, y, btn) {
    const menu = $("dsCtxMenu");
    const prof = getActiveProfile();
    const page = getActivePage();
    if (!menu || !prof || !page) return;

    const otherPages = prof.pages
      .filter((p) => p.id !== page.id)
      .map((p) => `<button type="button" class="ds-ctx-item" data-move-pg="${escapeHtml(p.id)}">${escapeHtml(p.name)}</button>`)
      .join("");

    menu.innerHTML = `
      <button type="button" class="ds-ctx-item" data-ctx="edit"><span>Edit</span></button>
      <button type="button" class="ds-ctx-item" data-ctx="dup"><span>Duplicate</span><span class="row-sub">Ctrl+D</span></button>
      <div class="ds-ctx-sep"></div>
      <div class="ds-ctx-label">Move to page</div>
      ${otherPages}
      <button type="button" class="ds-ctx-item" data-ctx="move-new"><span>+ New blank page</span></button>
      <div class="ds-ctx-sep"></div>
      <button type="button" class="ds-ctx-item" data-ctx="del"><span>Delete</span><span class="row-sub">Del</span></button>
    `;

    menu.classList.remove("hidden");
    menu.style.left = Math.min(window.innerWidth - 190, x) + "px";
    menu.style.top = Math.min(window.innerHeight - 220, y) + "px";

    menu.querySelector('[data-ctx="edit"]').addEventListener("click", () => {
      closeContextMenu();
      renderPopover(btn);
    });
    menu.querySelector('[data-ctx="dup"]').addEventListener("click", () => {
      closeContextMenu();
      sendIntent({ type: "duplicate_tile", page_id: page.id, button_id: btn.id });
    });
    menu.querySelector('[data-ctx="del"]').addEventListener("click", () => {
      closeContextMenu();
      selectedTileId = null;
      closePopover();
      sendIntent({ type: "remove_tile", page_id: page.id, button_id: btn.id });
    });
    menu.querySelector('[data-ctx="move-new"]').addEventListener("click", () => {
      closeContextMenu();
      sendIntent({ type: "move_tile_to_page", from_page_id: page.id, to_page_id: null, button_id: btn.id });
    });
    menu.querySelectorAll("[data-move-pg]").forEach((b) => {
      b.addEventListener("click", () => {
        closeContextMenu();
        sendIntent({
          type: "move_tile_to_page",
          from_page_id: page.id,
          to_page_id: b.dataset.movePg,
          button_id: btn.id,
        });
      });
    });
  }

  function closeContextMenu() {
    $("dsCtxMenu")?.classList.add("hidden");
  }

  function openPromptModal(title, initial, onConfirm) {
    const bd = $("dsModalBackdrop");
    const box = $("dsModalBox");
    if (!bd || !box) return;
    box.innerHTML = `
      <div class="card-title-lg">${escapeHtml(title)}</div>
      <input id="dsModalInput" class="glass-input" type="text" value="${escapeHtml(initial)}" maxlength="28" />
      <div class="inline-actions" style="justify-content:flex-end;">
        <button type="button" class="ghost-btn" id="dsModalCancel">Cancel</button>
        <button type="button" class="primary-btn sm" id="dsModalOk">Confirm</button>
      </div>
    `;
    bd.classList.remove("hidden");
    const inp = $("dsModalInput");
    inp.focus();
    inp.select();
    const submit = () => {
      const v = inp.value.trim();
      if (!v) return;
      bd.classList.add("hidden");
      onConfirm(v);
    };
    $("dsModalCancel").addEventListener("click", () => bd.classList.add("hidden"));
    $("dsModalOk").addEventListener("click", submit);
    inp.addEventListener("keydown", (e) => {
      if (e.key === "Enter") submit();
    });
  }

  function openConfirmModal(title, desc, confirmLabel, onConfirm) {
    const bd = $("dsModalBackdrop");
    const box = $("dsModalBox");
    if (!bd || !box) return;
    box.innerHTML = `
      <div class="card-title-lg">${escapeHtml(title)}</div>
      <div class="row-sub">${escapeHtml(desc)}</div>
      <div class="inline-actions" style="justify-content:flex-end;">
        <button type="button" class="ghost-btn" id="dsModalCancel">Cancel</button>
        <button type="button" class="primary-btn sm" id="dsModalOk">${escapeHtml(confirmLabel)}</button>
      </div>
    `;
    bd.classList.remove("hidden");
    $("dsModalCancel").addEventListener("click", () => bd.classList.add("hidden"));
    $("dsModalOk").addEventListener("click", () => {
      bd.classList.add("hidden");
      onConfirm();
    });
  }

  function getModifierList(ev, includeManual = false) {
    const mods = [];
    const hasWin = ev.metaKey || ev.key === "Meta" || (includeManual && recManualMods.Win);
    const hasCtrl = ev.ctrlKey || ev.key === "Control" || (includeManual && recManualMods.Ctrl);
    const hasAlt = ev.altKey || ev.key === "Alt" || (includeManual && recManualMods.Alt);
    const hasShift = ev.shiftKey || ev.key === "Shift" || (includeManual && recManualMods.Shift);
    if (hasWin) mods.push("Win");
    if (hasCtrl) mods.push("Ctrl");
    if (hasAlt) mods.push("Alt");
    if (hasShift) mods.push("Shift");
    return mods;
  }

  function normalizePrimaryKey(ev) {
    if (["Control", "Shift", "Alt", "Meta", "OS"].includes(ev.key)) return null;
    const code = ev.code || "";
    if (/^Key[A-Z]$/.test(code)) return code.slice(3);
    if (/^Digit[0-9]$/.test(code)) return code.slice(5);
    if (/^Numpad[0-9]$/.test(code)) return code;
    if (/^F([1-9]|1[0-9]|2[0-4])$/.test(ev.key)) return ev.key;
    const map = {
      " ": "Space",
      Escape: "Esc",
      ArrowLeft: "Left",
      ArrowRight: "Right",
      ArrowUp: "Up",
      ArrowDown: "Down",
      Delete: "Del",
      Insert: "Ins",
      PageUp: "PageUp",
      PageDown: "PageDown",
      PrintScreen: "PrintScreen",
      CapsLock: "CapsLock",
      NumLock: "NumLock",
      ScrollLock: "ScrollLock",
      Backspace: "Backspace",
      Enter: "Enter",
      Tab: "Tab",
      Home: "Home",
      End: "End",
      Pause: "Pause",
    };
    if (map[ev.key]) return map[ev.key];
    if (ev.key === "+") return "Plus";
    if (ev.key && ev.key.length === 1) return ev.key.toUpperCase();
    return ev.key || null;
  }

  function formatKeyEvent(ev, includeManual = false) {
    const primary = normalizePrimaryKey(ev);
    if (!primary) return null;
    const parts = getModifierList(ev, includeManual);
    parts.push(primary);
    return parts.join("+");
  }

  /* =========================================================
     WIRE STATIC DOM EVENTS ONCE
  ========================================================= */
  function wireEvents() {
    if (booted) return;
    booted = true;

    $("dsErrorDismiss")?.addEventListener("click", hideError);
    $("dsBtnUndo")?.addEventListener("click", runUndo);
    $("dsBtnRedo")?.addEventListener("click", runRedo);

    $("dsBtnNewProfile")?.addEventListener("click", () => {
      openPromptModal("New Profile", "", (name) => sendIntent({ type: "add_profile", name }));
    });
    $("dsBtnRenameProfile")?.addEventListener("click", () => {
      const p = getActiveProfile();
      if (!p) return;
      openPromptModal("Rename Profile", p.name, (name) =>
        sendIntent({ type: "rename_profile", profile_id: p.id, name })
      );
    });
    $("dsBtnDupProfile")?.addEventListener("click", () => {
      const p = getActiveProfile();
      if (p) sendIntent({ type: "duplicate_profile", profile_id: p.id });
    });
    $("dsBtnDelProfile")?.addEventListener("click", () => {
      const p = getActiveProfile();
      if (!p || isProtectedHomeProfile(p)) return;
      openConfirmModal(`Delete "${p.name}"?`, "You can undo this with Ctrl+Z.", "Delete", () => {
        selectedTileId = null;
        closePopover();
        sendIntent({ type: "delete_profile", profile_id: p.id });
      });
    });

    $("dsBtnAddPage")?.addEventListener("click", () => sendIntent({ type: "add_page" }));
    $("dsBtnFullAddPage")?.addEventListener("click", () => sendIntent({ type: "add_page" }));
    $("dsBtnFullDismiss")?.addEventListener("click", () => $("dsFullBanner")?.classList.add("hidden"));

    $("dsBtnClearPage")?.addEventListener("click", () => {
      const pg = getActivePage();
      if (!pg) return;
      selectedTileId = null;
      closePopover();
      sendIntent({ type: "clear_page", page_id: pg.id });
    });

    $("dsBtnResetDefault")?.addEventListener("click", () => {
      openConfirmModal("Reset Deck to Defaults?", "You can undo this with Ctrl+Z.", "Reset", () => {
        selectedTileId = null;
        closePopover();
        sendIntent({ type: "reset_defaults" });
      });
    });

    $("dsBtnToggleAc")?.addEventListener("click", () => {
      const drawer = $("dsAutoContextDrawer");
      if (!drawer) return;
      drawer.classList.toggle("hidden");
      if (!drawer.classList.contains("hidden")) {
        loadAutoContextConfig();
      }
    });
    $("toggleAcEnabled")?.addEventListener("change", (e) => {
      saveAutoContextConfig({ ...acConfig, enabled: !!e.target.checked });
    });
    $("toggleAcFullscreen")?.addEventListener("change", (e) => {
      saveAutoContextConfig({ ...acConfig, fullscreen_gaming: !!e.target.checked });
    });
    const addAcRule = () => {
      const procInput = $("acRuleProc");
      const profSel = $("acRuleProfile");
      const rawProc = String(procInput?.value || "").trim().toLowerCase();
      const proc = rawProc.replace(/\.exe$/i, "");
      const prof = String(profSel?.value || "").trim();
      if (!proc || !prof) return;
      const existing = (acConfig.custom_rules || []).filter(
        (r) => String(r.process_contains || "").trim().toLowerCase().replace(/\.exe$/i, "") !== proc
      );
      existing.push({ process_contains: proc, title_contains: "", profile_name: prof });
      if (procInput) procInput.value = "";
      saveAutoContextConfig({ ...acConfig, custom_rules: existing });
    };
    $("btnAcAddRule")?.addEventListener("click", addAcRule);
    $("acRuleProc")?.addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        e.preventDefault();
        addAcRule();
      }
    });
    if (!acLoaded) loadAutoContextConfig();

    const syncPower = () => {
      sendIntent({
        type: "set_power_safety",
        power_actions_enabled: Boolean($("toggleDeckPower")?.checked),
        confirm_power: Boolean($("toggleDeckConfirmPower")?.checked),
      });
    };
    $("toggleDeckPower")?.addEventListener("change", syncPower);
    $("toggleDeckConfirmPower")?.addEventListener("change", syncPower);

    document.querySelectorAll(".ds-tab-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        activeLibTab = btn.dataset.dsTab;
        isRecordingKey = false;
        renderLibrary();
      });
    });

    $("dsLibSearch")?.addEventListener("input", (e) => {
      searchQuery = e.target.value;
      renderLibrary();
    });

    document.addEventListener("pointerdown", (e) => {
      const pop = $("dsTilePopover");
      const ctx = $("dsCtxMenu");
      if (ctx && !ctx.classList.contains("hidden") && !ctx.contains(e.target)) closeContextMenu();
      if (pop && !pop.classList.contains("hidden") && !pop.contains(e.target) && !e.target.closest(".ds-tile")) {
        selectedTileId = null;
        closePopover();
        renderGrid();
      }
    });

    window.addEventListener(
      "keyup",
      (e) => {
        if (!isRecordingKey) return;
        e.preventDefault();
        e.stopPropagation();
        if (!recHadNonMod && recPeakMods.length && !e.ctrlKey && !e.altKey && !e.shiftKey && !e.metaKey) {
          recordedShortcut = recPeakMods.join("+");
          isRecordingKey = false;
          recLivePreview = "";
          recPeakMods = [];
          recManualMods = { Win: false, Ctrl: false, Alt: false, Shift: false };
          renderLibrary();
        }
      },
      true
    );

    window.addEventListener(
      "keydown",
      (e) => {
        const deckView = $("view-deck");
        if (!deckView || !deckView.classList.contains("active")) return;

        if (isRecordingKey) {
          e.preventDefault();
          e.stopPropagation();
          const mods = getModifierList(e, true);
          if (mods.length >= recPeakMods.length) recPeakMods = mods;
          const combo = formatKeyEvent(e, true);
          if (combo) {
            recHadNonMod = true;
            recordedShortcut = combo;
            isRecordingKey = false;
            recLivePreview = "";
            recPeakMods = [];
            recManualMods = { Win: false, Ctrl: false, Alt: false, Shift: false };
            renderLibrary();
          } else if (mods.length) {
            recLivePreview = mods.join("+") + " + …";
            const box = $("dsKeyRecorder");
            if (box) box.textContent = recLivePreview;
          }
          return;
        }

      const tag = document.activeElement?.tagName || "";
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;

      const mod = e.ctrlKey || e.metaKey;
      if (mod && e.key.toLowerCase() === "z" && !e.shiftKey) {
        e.preventDefault();
        runUndo();
      } else if ((mod && e.key.toLowerCase() === "y") || (mod && e.shiftKey && e.key.toLowerCase() === "z")) {
        e.preventDefault();
        runRedo();
      } else if (mod && e.key.toLowerCase() === "d" && selectedTileId) {
        e.preventDefault();
        const pg = getActivePage();
        if (pg) sendIntent({ type: "duplicate_tile", page_id: pg.id, button_id: selectedTileId });
      } else if ((e.key === "Delete" || e.key === "Backspace") && selectedTileId) {
        e.preventDefault();
        const pg = getActivePage();
        const id = selectedTileId;
        selectedTileId = null;
        closePopover();
        if (pg) sendIntent({ type: "remove_tile", page_id: pg.id, button_id: id });
      } else if (e.key === "Escape") {
        selectedTileId = null;
        closePopover();
        closeContextMenu();
        renderGrid();
      }
      },
      true
    );
  }

  /* =========================================================
     HOOK CALLED BY app.js ON STATE UPDATES
  ========================================================= */
  window.__solenneRenderDeckStudio = function (guiState) {
    wireEvents();
    if (typeof guiState?.volume === "number") {
      liveVolumePct = guiState.volume;
    } else if (guiState?.volume && typeof guiState.volume.master === "number") {
      liveVolumePct = guiState.volume.master;
    }
    if (!deckState) {
      loadDeckFromRust();
    } else if (guiState?.settings) {
      // Only re-render when the Deck view is visible and not mid-drag
      const deckView = document.getElementById("view-deck");
      const isHidden = !deckView || deckView.classList.contains("hidden") || deckView.offsetParent === null;
      if (!isHidden && !isDraggingTile) {
        renderGrid();
      }
    }
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      wireEvents();
      loadDeckFromRust();
    });
  } else {
    wireEvents();
    loadDeckFromRust();
  }
})();
