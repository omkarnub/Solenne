(() => {
  const tauri = window.__TAURI__;
  const invoke = tauri?.core?.invoke;
  const listen = tauri?.event?.listen;

  // Navigation & Theme refs
  const navButtons = document.querySelectorAll("[data-nav]");
  const views = document.querySelectorAll(".view");
  const themeCards = document.querySelectorAll("[data-theme-card]");
  const homeProfileSegmented = document.getElementById("homeProfileSegmented");

  // Deck refs (Phase 3)
  const deckFeedback = document.getElementById("deckFeedback");
  const btnDeckAddBtn = document.getElementById("btnDeckAddBtn");
  const btnDeckNewProfile = document.getElementById("btnDeckNewProfile");
  const btnDeckRenameProfile = document.getElementById("btnDeckRenameProfile");
  const btnDeckDeleteProfile = document.getElementById("btnDeckDeleteProfile");
  const deckProfileTabs = document.getElementById("deckProfileTabs");
  const deckEditorCard = document.getElementById("deckEditorCard");
  const deckEditorTitle = document.getElementById("deckEditorTitle");
  const btnDeckEditorClose = document.getElementById("btnDeckEditorClose");
  const deckEditName = document.getElementById("deckEditName");
  const deckEditAction = document.getElementById("deckEditAction");
  const deckEditTargetRow = document.getElementById("deckEditTargetRow");
  const deckEditTargetLabel = document.getElementById("deckEditTargetLabel");
  const deckEditTarget = document.getElementById("deckEditTarget");
  const deckIconPicker = document.getElementById("deckIconPicker");
  const deckColorPicker = document.getElementById("deckColorPicker");
  const deckSizeButtons = document.querySelectorAll("[data-deck-size]");
  const btnDeckDuplicate = document.getElementById("btnDeckDuplicate");
  const btnDeckDelete = document.getElementById("btnDeckDelete");
  const btnDeckCancel = document.getElementById("btnDeckCancel");
  const btnDeckSave = document.getElementById("btnDeckSave");
  const deckPageTabs = document.getElementById("deckPageTabs");
  const btnDeckAddPage = document.getElementById("btnDeckAddPage");
  const btnDeckDelPage = document.getElementById("btnDeckDelPage");
  const btnDeckModeRun = document.getElementById("btnDeckModeRun");
  const btnDeckModeEdit = document.getElementById("btnDeckModeEdit");
  const deckEmpty = document.getElementById("deckEmpty");
  const deckGrid = document.getElementById("deckGrid");
  const toggleDeckPower = document.getElementById("toggleDeckPower");
  const toggleDeckConfirmPower = document.getElementById("toggleDeckConfirmPower");

  // Confirmation modal refs
  const confirmModal = document.getElementById("confirmModal");
  const confirmModalTitle = document.getElementById("confirmModalTitle");
  const confirmModalBody = document.getElementById("confirmModalBody");
  const btnModalCancel = document.getElementById("btnModalCancel");
  const btnModalConfirm = document.getElementById("btnModalConfirm");

  // Titlebar refs
  const tbConnPill = document.getElementById("tbConnPill");
  const tbConnText = document.getElementById("tbConnText");

  // Resource Graph & Clock/Weather refs (v4.4)
  const resCpuVal = document.getElementById("resCpuVal");
  const resRamVal = document.getElementById("resRamVal");
  const resourceCanvas = document.getElementById("resourceCanvas");
  const btnRefreshWeather = document.getElementById("btnRefreshWeather");
  const clockTimeBig = document.getElementById("clockTimeBig");
  const clockDateLine = document.getElementById("clockDateLine");
  const toggleClock24h = document.getElementById("toggleClock24h");
  const toggleClockSeconds = document.getElementById("toggleClockSeconds");
  const weatherUnitButtons = document.querySelectorAll("[data-weather-unit]");
  const weatherTempBig = document.getElementById("weatherTempBig");
  const weatherCondition = document.getElementById("weatherCondition");
  const weatherCityLabel = document.getElementById("weatherCityLabel");
  const weatherFeels = document.getElementById("weatherFeels");
  const weatherHiLo = document.getElementById("weatherHiLo");
  const weatherHumidity = document.getElementById("weatherHumidity");
  const weatherWind = document.getElementById("weatherWind");
  const inputWeatherCity = document.getElementById("inputWeatherCity");
  const btnSaveWeatherCity = document.getElementById("btnSaveWeatherCity");
  const clockFaceButtons = document.querySelectorAll("[data-clock-face]");
  const weatherUpdatedLabel = document.getElementById("weatherUpdatedLabel");
  const weatherIconWrap = document.getElementById("weatherIconWrap");
  const weatherRain = document.getElementById("weatherRain");
  const weatherUv = document.getElementById("weatherUv");
  const weatherSunrise = document.getElementById("weatherSunrise");
  const weatherSunset = document.getElementById("weatherSunset");
  const weatherHourlyStrip = document.getElementById("weatherHourlyStrip");
  const toggleClockHourly = document.getElementById("toggleClockHourly");
  const toggleClockNowPlaying = document.getElementById("toggleClockNowPlaying");
  const toggleClockPixelShift = document.getElementById("toggleClockPixelShift");
  const toggleClockNightDim = document.getElementById("toggleClockNightDim");
  const nightDimHoursRow = document.getElementById("nightDimHoursRow");
  const selectNightStart = document.getElementById("selectNightStart");
  const selectNightEnd = document.getElementById("selectNightEnd");
  const clockBgButtons = document.querySelectorAll("[data-clock-bg]");
  const clockPresetButtons = document.querySelectorAll("[data-clock-preset]");
  const clockFontButtons = document.querySelectorAll("[data-clock-font]");
  const clockDigitButtons = document.querySelectorAll("[data-clock-digit]");
  const clockAccentButtons = document.querySelectorAll("[data-clock-accent]");
  const sliderClockBgDim = document.getElementById("sliderClockBgDim");
  const clockBgDimVal = document.getElementById("clockBgDimVal");
  const toggleClockNightRed = document.getElementById("toggleClockNightRed");
  const sliderClockOpacity = document.getElementById("sliderClockOpacity");
  const clockOpacityVal = document.getElementById("clockOpacityVal");
  const sliderClockWeight = document.getElementById("sliderClockWeight");
  const clockWeightVal = document.getElementById("clockWeightVal");
  const btnMinimize = document.getElementById("btnMinimize");
  const btnMaximize = document.getElementById("btnMaximize");
  const btnClose = document.getElementById("btnClose");

  // Home refs
  const btnCopyIp = document.getElementById("btnCopyIp");
  const pcAddress = document.getElementById("pcAddress");
  const homePhoneName = document.getElementById("homePhoneName");
  const homeConnBadge = document.getElementById("homeConnBadge");
  const homePhoneIp = document.getElementById("homePhoneIp");
  const homePhoneBattery = document.getElementById("homePhoneBattery");
  const btnHomePause = document.getElementById("btnHomePause");
  const btnHomePair = document.getElementById("btnHomePair");

  const homePlayState = document.getElementById("homePlayState");
  const albumArt = document.getElementById("albumArt");
  const artPlaceholder = document.getElementById("artPlaceholder");
  const trackSource = document.getElementById("trackSource");
  const trackTitle = document.getElementById("trackTitle");
  const trackArtist = document.getElementById("trackArtist");
  const scrubTrack = document.getElementById("scrubTrack");
  const scrubFill = document.getElementById("scrubFill");
  const scrubThumb = document.getElementById("scrubThumb");
  const timePos = document.getElementById("timePos");
  const timeDur = document.getElementById("timeDur");
  const btnShuffle = document.getElementById("btnShuffle");
  const btnPrev = document.getElementById("btnPrev");
  const btnPlayPause = document.getElementById("btnPlayPause");
  const iconPlay = document.getElementById("iconPlay");
  const iconPause = document.getElementById("iconPause");
  const btnNext = document.getElementById("btnNext");
  const btnRepeat = document.getElementById("btnRepeat");
  const repeatOneTag = document.getElementById("repeatOneTag");
  const btnMute = document.getElementById("btnMute");
  const iconVolOn = document.getElementById("iconVolOn");
  const iconVolMuted = document.getElementById("iconVolMuted");
  const volSlider = document.getElementById("volSlider");
  const volPct = document.getElementById("volPct");
  const btnMicMute = document.getElementById("btnMicMute");
  const iconMicOn = document.getElementById("iconMicOn");
  const iconMicMuted = document.getElementById("iconMicMuted");

  // Home 3-pill strip refs
  const btnHomeLyrics = document.getElementById("btnHomeLyrics");
  const homeLyricsVal = document.getElementById("homeLyricsVal");
  const btnHomeSleep = document.getElementById("btnHomeSleep");
  const homeSleepVal = document.getElementById("homeSleepVal");

  // Devices refs
  const btnDevicesPair = document.getElementById("btnDevicesPair");
  const pairInstructions = document.getElementById("pairInstructions");
  const pairActiveBox = document.getElementById("pairActiveBox");
  const pairCodeText = document.getElementById("pairCodeText");
  const pairCountdown = document.getElementById("pairCountdown");
  const pairBarFill = document.getElementById("pairBarFill");
  const devicesPcAddr = document.getElementById("devicesPcAddr");
  const pairQrContainer = document.getElementById("pairQrContainer");
  const pairQrPlaceholder = document.getElementById("pairQrPlaceholder");
  const pairedCountPill = document.getElementById("pairedCountPill");
  const pairedEmpty = document.getElementById("pairedEmpty");
  const pairedList = document.getElementById("pairedList");
  const usbStatusPill = document.getElementById("usbStatusPill");
  const btnBridgeUsb = document.getElementById("btnBridgeUsb");
  const toggleUsbBridge = document.getElementById("toggleUsbBridge");
  const selectOnConnect = document.getElementById("selectOnConnect");
  const selectOnDisconnect = document.getElementById("selectOnDisconnect");

  // Music refs (Phase 2 + v5.0 Mixer)
  const mixerCountPill = document.getElementById("mixerCountPill");
  const mixerEmpty = document.getElementById("mixerEmpty");
  const mixerList = document.getElementById("mixerList");
  const mediaModePill = document.getElementById("mediaModePill");
  const btnSessionAuto = document.getElementById("btnSessionAuto");
  const sessionsEmpty = document.getElementById("sessionsEmpty");
  const sessionsList = document.getElementById("sessionsList");
  const ignoredChips = document.getElementById("ignoredChips");
  const inputIgnoreApp = document.getElementById("inputIgnoreApp");
  const btnAddIgnoreApp = document.getElementById("btnAddIgnoreApp");
  const toggleShareSongInfo = document.getElementById("toggleShareSongInfo");
  const lyricsSourcePill = document.getElementById("lyricsSourcePill");
  const localLyricsCountPill = document.getElementById("localLyricsCountPill");
  const btnRescanLyrics = document.getElementById("btnRescanLyrics");
  const musicFoldersEmpty = document.getElementById("musicFoldersEmpty");
  const musicFoldersList = document.getElementById("musicFoldersList");
  const inputAddFolder = document.getElementById("inputAddFolder");
  const btnAddFolder = document.getElementById("btnAddFolder");

  // Appearance glass tint refs
  const glassTintCard = document.getElementById("glassTintCard");
  const glassTintSlider = document.getElementById("glassTintSlider");
  const glassTintPct = document.getElementById("glassTintPct");
  const btnThemeSystem = document.getElementById("btnThemeSystem");
  const accentNamePill = document.getElementById("accentNamePill");
  const accentDots = document.querySelectorAll("[data-accent]");

  // Shortcuts refs (Phase 4)
  const btnResetAllHotkeys = document.getElementById("btnResetAllHotkeys");
  const shortcutClashBanner = document.getElementById("shortcutClashBanner");
  const hkValOpen = document.getElementById("hkValOpen");
  const hkValPair = document.getElementById("hkValPair");
  const hkValPause = document.getElementById("hkValPause");
  const hkRecordButtons = document.querySelectorAll("[data-hk-record]");
  const hkClearButtons = document.querySelectorAll("[data-hk-clear]");
  const hkResetButtons = document.querySelectorAll("[data-hk-reset]");

  // Notifications & Toast refs (Phase 4)
  const toggleNotifyConnected = document.getElementById("toggleNotifyConnected");
  const toggleNotifyDisconnected = document.getElementById("toggleNotifyDisconnected");
  const toggleNotifyErrors = document.getElementById("toggleNotifyErrors");
  const appToast = document.getElementById("appToast");

  // Settings refs (Phase 2)
  const toggleAutostart = document.getElementById("toggleAutostart");
  const toggleStartHidden = document.getElementById("toggleStartHidden");
  const toggleCloseToTray = document.getElementById("toggleCloseToTray");
  const settingsPortPill = document.getElementById("settingsPortPill");
  const inputAdbPath = document.getElementById("inputAdbPath");
  const btnSaveAdb = document.getElementById("btnSaveAdb");
  const btnTestAdb = document.getElementById("btnTestAdb");
  const settingsAdbStatus = document.getElementById("settingsAdbStatus");
  const firewallStatusText = document.getElementById("firewallStatusText");
  const btnCheckFirewall = document.getElementById("btnCheckFirewall");
  const backupFeedback = document.getElementById("backupFeedback");
  const btnExportSettings = document.getElementById("btnExportSettings");
  const btnToggleImport = document.getElementById("btnToggleImport");
  const btnResetSettings = document.getElementById("btnResetSettings");
  const importBox = document.getElementById("importBox");
  const importTextarea = document.getElementById("importTextarea");
  const btnApplyImport = document.getElementById("btnApplyImport");
  const btnCancelImport = document.getElementById("btnCancelImport");

  // Logs refs (Phase 2)
  const btnOpenDataFolder = document.getElementById("btnOpenDataFolder");
  const btnCopyLogs = document.getElementById("btnCopyLogs");
  const btnClearLogs = document.getElementById("btnClearLogs");
  const logFilterButtons = document.querySelectorAll("[data-log-filter]");
  const logsList = document.getElementById("logsList");

  let currentState = null;
  let isDraggingScrub = false;
  let dragScrubPct = 0;
  let isDraggingVol = false;
  let volDebounce = null;
  let activeMixerDragId = null;
  const mixerDebounces = new Map();
  let isDraggingTint = false;
  let tintDebounce = null;
  let pairExpiresAtMs = 0;
  let sleepEndsAtMs = 0;
  let lastArtUrl = null;
  let lastQrSvg = null;
  let activeLogFilter = "all";
  let backupFeedbackTimer = null;
  let deckFeedbackTimer = null;
  let deckPageIndex = 0;
  let deckEditMode = false;
  let editingButtonId = null;
  let editorIcon = "spark";
  let editorColor = "neutral";
  let editorSize = "1x1";
  let dragButtonId = null;
  let pendingModalAction = null;
  let recordingHotkeyKey = null;
  let appToastTimer = null;

  const DEFAULT_HOTKEYS = {
    hotkey_open: "Ctrl+Alt+S",
    hotkey_pair: "Ctrl+Alt+P",
    hotkey_pause: "Ctrl+Alt+M",
  };

  const ACCENT_LABELS = {
    cream: "Default",
    sage: "Sage",
    amber: "Amber",
    slate: "Slate",
    rose: "Rose",
    violet: "Violet",
  };

  const DECK_ICONS = {
    spark: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg>',
    app: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="3"/><line x1="3" y1="9" x2="21" y2="9"/></svg>',
    globe: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><line x1="3" y1="12" x2="21" y2="12"/><path d="M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18"/></svg>',
    vol: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.5 8.5a5 5 0 0 1 0 7"/></svg>',
    mic: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 10a7 7 0 0 0 14 0"/><line x1="12" y1="17" x2="12" y2="22"/></svg>',
    terminal: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="4 17 10 11 4 5"/><line x1="12" y1="19" x2="20" y2="19"/></svg>',
    folder: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>',
    lock: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="11" width="16" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/></svg>',
    sleep: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/></svg>',
    power: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M18.36 6.64a9 9 0 1 1-12.73 0"/><line x1="12" y1="2" x2="12" y2="12"/></svg>',
  };

  const DECK_COLORS = ["neutral", "sage", "amber", "slate", "rose", "violet"];

  const ACTION_LABELS = {
    open_app: "Open App",
    open_website: "Open Website",
    open_folder: "Open Folder",
    custom_command: "Custom Cmd",
    custom_webhook: "Webhook",
    volume_set: "Set Volume",
    volume_up: "Volume +10%",
    volume_down: "Volume -10%",
    mute_audio: "Mute Audio",
    mic_mute: "Mic Mute",
    lock: "Lock PC",
    sleep: "Sleep PC",
    shutdown: "Shutdown",
    restart: "Restart",
  };

  const settingsTabBtns = document.querySelectorAll("[data-settings-tab]");
  const sidebarSettingsSubmenu = document.getElementById("sidebarSettingsSubmenu");
  const sidebarSettingsTabBtns = document.querySelectorAll("[data-sidebar-settings-tab]");
  const settingsPanels = document.querySelectorAll(".settings-panel");

  function switchSettingsTab(subTab) {
    const clean = ["appearance", "general", "connection", "updates"].includes(subTab)
      ? subTab
      : "appearance";
    settingsTabBtns.forEach((btn) => {
      const isAct = btn.dataset.settingsTab === clean;
      btn.classList.toggle("active", isAct);
      btn.setAttribute("aria-selected", isAct ? "true" : "false");
    });
    sidebarSettingsTabBtns.forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.sidebarSettingsTab === clean);
    });
    settingsPanels.forEach((p) => {
      p.classList.toggle("active", p.id === `settings-panel-${clean}`);
    });
  }

  settingsTabBtns.forEach((btn) => {
    btn.addEventListener("click", () => switchSettingsTab(btn.dataset.settingsTab));
  });
  sidebarSettingsTabBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      navigateTo("settings");
      switchSettingsTab(btn.dataset.sidebarSettingsTab);
    });
  });

  function navigateTo(viewId) {
    const legacySettingsMap = {
      appearance: "appearance",
      shortcuts: "general",
      logs: "updates",
      updates: "updates",
    };
    let targetView = viewId;
    if (legacySettingsMap[viewId]) {
      targetView = "settings";
      switchSettingsTab(legacySettingsMap[viewId]);
    }
    navButtons.forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.nav === targetView);
    });
    views.forEach((v) => {
      v.classList.toggle("active", v.id === `view-${targetView}`);
    });
    if (sidebarSettingsSubmenu) {
      sidebarSettingsSubmenu.classList.remove("hidden");
      if (targetView !== "settings") {
        sidebarSettingsTabBtns.forEach((b) => b.classList.remove("active"));
      }
    }
  }

  function showBackupFeedback(msg) {
    if (!backupFeedback) return;
    backupFeedback.textContent = msg;
    backupFeedback.classList.remove("hidden");
    clearTimeout(backupFeedbackTimer);
    backupFeedbackTimer = setTimeout(() => {
      backupFeedback.classList.add("hidden");
    }, 2400);
  }

  function applyGlassTintDom(tint) {
    const t = Math.max(0, Math.min(100, Number(tint ?? 20)));
    // Pure crystal-clear glass at 0% (0.00), gently increasing neutral frost readability up to 0.30 (no white washout)
    const shellAlpha = ((t / 100) * 0.30).toFixed(3);
    const sideAlpha = (0.03 + (t / 100) * 0.24).toFixed(3);
    document.documentElement.style.setProperty("--glass-alpha", shellAlpha);
    document.documentElement.style.setProperty("--glass-sidebar-alpha", sideAlpha);
    if (!isDraggingTint && glassTintSlider) {
      glassTintSlider.value = String(t);
    }
    if (glassTintPct) {
      glassTintPct.textContent = `${t}%`;
    }
    if (glassTintSlider) {
      const fill = getComputedStyle(document.documentElement).getPropertyValue("--track-fill").trim() || "#F4EFE6";
      const bg = getComputedStyle(document.documentElement).getPropertyValue("--track-bg").trim() || "rgba(244,239,230,0.14)";
      glassTintSlider.style.background = `linear-gradient(to right, ${fill} 0%, ${fill} ${t}%, ${bg} ${t}%, ${bg} 100%)`;
    }
  }

  function resolveEffectiveTheme(mode) {
    if (mode === "system") {
      const prefersLight = window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches;
      return prefersLight ? "creamy_white" : "greyish_black";
    }
    return ["blurred_glass", "greyish_black", "creamy_white"].includes(mode)
      ? mode
      : "blurred_glass";
  }

  function applyAccentDom(_accent) {
    document.documentElement.setAttribute("data-accent", "cream");
    if (accentNamePill) accentNamePill.textContent = "Monochrome";
  }

  function applyThemeDom(mode, glassTint, accent) {
    const raw = ["blurred_glass", "greyish_black", "creamy_white", "system"].includes(mode)
      ? mode
      : "blurred_glass";
    const effective = resolveEffectiveTheme(raw);
    document.documentElement.setAttribute("data-theme", effective);
    themeCards.forEach((c) => c.classList.toggle("active", c.dataset.themeCard === raw));
    if (btnThemeSystem) {
      btnThemeSystem.textContent = raw === "system" ? "Following System" : "Use System";
    }
    if (glassTintCard) {
      glassTintCard.classList.toggle("hidden", raw !== "blurred_glass");
    }
    applyAccentDom(accent ?? currentState?.settings?.accent_color ?? "cream");
    applyGlassTintDom(glassTint ?? currentState?.settings?.glass_tint ?? 35);
    if (currentState) {
      updateVolumeFill(currentState.volume, currentState.muted);
    }
  }

  function formatTime(ms) {
    const total = Math.max(0, Math.floor((ms || 0) / 1000));
    return `${Math.floor(total / 60)}:${(total % 60).toString().padStart(2, "0")}`;
  }

  function formatCountdown(secs) {
    const c = Math.max(0, Math.ceil(secs));
    return `${Math.floor(c / 60).toString().padStart(2, "0")}:${(c % 60).toString().padStart(2, "0")}`;
  }

  function formatRelativeTime(tsMs) {
    if (!tsMs || tsMs <= 0) return "Never connected";
    const diffSec = Math.max(0, Math.floor((Date.now() - tsMs) / 1000));
    if (diffSec < 60) return "Just now";
    if (diffSec < 3600) return `${Math.floor(diffSec / 60)}m ago`;
    if (diffSec < 86400) return `${Math.floor(diffSec / 3600)}h ago`;
    return `${Math.floor(diffSec / 86400)}d ago`;
  }

  function formatSourceLabel(raw) {
    if (!raw) return "NOW PLAYING";
    const s = raw.toLowerCase();
    if (s.includes("spotify")) return "SPOTIFY";
    if (s.includes("brave")) return "BRAVE";
    if (s.includes("chrome")) return "CHROME";
    if (s.includes("edge")) return "EDGE";
    if (s.includes("firefox")) return "FIREFOX";
    if (s.includes("vlc")) return "VLC";
    if (s.includes("foobar")) return "FOOBAR2000";
    if (s.includes("musicbee")) return "MUSICBEE";
    if (s.includes("applemusic") || s.includes("itunes")) return "APPLE MUSIC";
    if (s.includes("tidal")) return "TIDAL";
    return raw.replace(/\.exe$/i, "").split("!").pop().split(".").pop().slice(0, 18).toUpperCase();
  }

  function updateVolumeFill(pct, muted) {
    const val = muted ? 0 : Math.max(0, Math.min(100, Number(pct) || 0));
    const fill = getComputedStyle(document.documentElement).getPropertyValue("--track-fill").trim() || "#F4EFE6";
    const bg = getComputedStyle(document.documentElement).getPropertyValue("--track-bg").trim() || "rgba(244,239,230,0.14)";
    volSlider.style.background = `linear-gradient(to right, ${fill} 0%, ${fill} ${val}%, ${bg} ${val}%, ${bg} 100%)`;
  }

  function computeInterpolatedPosMs() {
    if (!currentState?.track || !currentState?.playback) return 0;
    const dur = currentState.track.duration_ms || 0;
    let pos = currentState.playback.position_ms || 0;
    if (currentState.playback.state === "playing" && currentState.playback.updated_at_ms > 0) {
      const elapsed = Math.max(0, Date.now() - currentState.playback.updated_at_ms);
      const rate = currentState.playback.rate > 0 ? currentState.playback.rate : 1.0;
      pos += elapsed * rate;
    }
    return dur > 0 ? Math.min(pos, dur) : pos;
  }

  function renderScrubber() {
    if (!currentState?.track) {
      scrubFill.style.width = "0%";
      scrubThumb.style.left = "0%";
      timePos.textContent = "0:00";
      timeDur.textContent = "0:00";
      return;
    }
    const dur = currentState.track.duration_ms || 0;
    if (isDraggingScrub) {
      const pct = Math.max(0, Math.min(1, dragScrubPct));
      scrubFill.style.width = `${pct * 100}%`;
      scrubThumb.style.left = `${pct * 100}%`;
      timePos.textContent = formatTime(pct * dur);
      timeDur.textContent = formatTime(dur);
      return;
    }
    const pos = computeInterpolatedPosMs();
    const pct = dur > 0 ? Math.max(0, Math.min(1, pos / dur)) : 0;
    scrubFill.style.width = `${pct * 100}%`;
    scrubThumb.style.left = `${pct * 100}%`;
    timePos.textContent = formatTime(pos);
    timeDur.textContent = formatTime(dur);
  }

  function renderPairingCountdown() {
    if (!currentState?.pairing_code || pairExpiresAtMs <= 0) {
      pairActiveBox.classList.add("hidden");
      pairInstructions.classList.remove("hidden");
      pairQrContainer.classList.add("hidden");
      pairQrPlaceholder.classList.remove("hidden");
      return;
    }
    const rem = Math.max(0, (pairExpiresAtMs - Date.now()) / 1000);
    if (rem <= 0) {
      pairActiveBox.classList.add("hidden");
      pairInstructions.classList.remove("hidden");
      pairQrContainer.classList.add("hidden");
      pairQrPlaceholder.classList.remove("hidden");
      return;
    }
    pairActiveBox.classList.remove("hidden");
    pairInstructions.classList.add("hidden");
    pairCountdown.textContent = formatCountdown(rem);
    pairBarFill.style.width = `${Math.max(0, Math.min(100, (rem / 120) * 100))}%`;
  }

  function renderSleepTimerPill() {
    if (sleepEndsAtMs <= 0) {
      btnHomeSleep.classList.remove("active");
      homeSleepVal.textContent = "Off";
      return;
    }
    const rem = Math.max(0, Math.ceil((sleepEndsAtMs - Date.now()) / 1000));
    if (rem <= 0) {
      sleepEndsAtMs = 0;
      btnHomeSleep.classList.remove("active");
      homeSleepVal.textContent = "Off";
      return;
    }
    btnHomeSleep.classList.add("active");
    homeSleepVal.textContent = formatCountdown(rem);
  }

  function renderAppMixer(state) {
    const sessions = Array.isArray(state.audio_sessions) ? state.audio_sessions : [];
    mixerCountPill.textContent = `${sessions.length} ${sessions.length === 1 ? "app" : "apps"}`;
    mixerEmpty.classList.toggle("hidden", sessions.length > 0);
    if (activeMixerDragId) return;

    mixerList.innerHTML = "";
    for (const app of sessions) {
      const row = document.createElement("div");
      row.className = `mixer-row${app.muted ? " is-muted" : ""}`;

      const muteBtn = document.createElement("button");
      muteBtn.type = "button";
      muteBtn.className = `icon-btn${app.muted ? " mic-muted" : ""}`;
      muteBtn.title = app.muted ? `Unmute ${app.name}` : `Mute ${app.name}`;
      muteBtn.innerHTML = app.muted
        ? '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5" fill="currentColor" stroke="none"/><line x1="22" y1="9" x2="16" y2="15"/><line x1="16" y1="9" x2="22" y2="15"/></svg>'
        : '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5" fill="currentColor" stroke="none"/><path d="M15.5 8.5a5 5 0 0 1 0 7"/></svg>';
      muteBtn.addEventListener("click", () => invoke?.("toggle_app_mute", { id: app.id }));

      const nameEl = document.createElement("div");
      nameEl.className = "mixer-app-name";
      nameEl.textContent = app.name;
      nameEl.title = app.id;

      const slider = document.createElement("input");
      slider.type = "range";
      slider.min = "0";
      slider.max = "100";
      slider.value = String(app.volume ?? 100);
      slider.className = "vol-slider mixer-slider";
      const fillPct = app.muted ? 0 : (app.volume ?? 100);
      slider.style.background = `linear-gradient(to right, var(--track-fill) 0%, var(--track-fill) ${fillPct}%, var(--track-bg) ${fillPct}%, var(--track-bg) 100%)`;

      const pctEl = document.createElement("span");
      pctEl.className = "mixer-pct mono-num";
      pctEl.textContent = app.muted ? "Muted" : `${app.volume ?? 100}%`;

      slider.addEventListener("pointerdown", () => { activeMixerDragId = app.id; });
      slider.addEventListener("pointerup", () => { activeMixerDragId = null; });
      slider.addEventListener("input", () => {
        const v = Number(slider.value);
        pctEl.textContent = `${v}%`;
        slider.style.background = `linear-gradient(to right, var(--track-fill) 0%, var(--track-fill) ${v}%, var(--track-bg) ${v}%, var(--track-bg) 100%)`;
        clearTimeout(mixerDebounces.get(app.id));
        mixerDebounces.set(
          app.id,
          setTimeout(() => invoke?.("set_app_volume", { id: app.id, pct: v }), 35),
        );
      });
      slider.addEventListener("change", () => {
        activeMixerDragId = null;
        invoke?.("set_app_volume", { id: app.id, pct: Number(slider.value) });
      });

      row.appendChild(muteBtn);
      row.appendChild(nameEl);
      row.appendChild(slider);
      row.appendChild(pctEl);
      mixerList.appendChild(row);
    }
  }

  function renderLogsList(logs) {
    logsList.innerHTML = "";
    const filtered = (logs || []).filter((e) => {
      if (activeLogFilter === "all") return true;
      return (e.level || "info").toLowerCase() === activeLogFilter;
    });

    if (filtered.length === 0) {
      const empty = document.createElement("div");
      empty.className = "empty-note";
      empty.textContent =
        activeLogFilter === "all"
          ? "No recent log entries."
          : `No ${activeLogFilter} log entries.`;
      logsList.appendChild(empty);
      return;
    }

    for (const entry of [...filtered].reverse()) {
      const row = document.createElement("div");
      row.className = "log-row";
      const dt = new Date(entry.ts_ms || Date.now());
      const tEl = document.createElement("span");
      tEl.className = "log-time";
      tEl.textContent = dt.toTimeString().slice(0, 8);

      const lvl = (entry.level || "info").toLowerCase();
      const lEl = document.createElement("span");
      lEl.className = `log-level lvl-${lvl}`;
      lEl.textContent = lvl.toUpperCase();

      const mEl = document.createElement("span");
      mEl.className = "log-msg";
      mEl.textContent = entry.message || "";

      row.appendChild(tEl);
      row.appendChild(lEl);
      row.appendChild(mEl);
      logsList.appendChild(row);
    }
  }

  function renderState(state) {
    if (!state) return;
    currentState = state;
    if (window.SolenneSetupWizard) window.SolenneSetupWizard.sync(state);
    const s = state.settings || {};

    applyThemeDom(s.theme_mode || "blurred_glass", s.glass_tint ?? 35, s.accent_color || "cream");

    // 1. Connection status (Titlebar + Home)
    const connected = state.connected_devices || [];
    const isOnline = connected.length > 0;
    const first = connected[0] || null;

    tbConnPill.classList.toggle("online", isOnline);
    tbConnText.textContent = isOnline
      ? `Connected · ${first.name}`
      : "Disconnected";

    const addrStr = `${state.pc_ip}:${state.ws_port}`;
    if (pcAddress.textContent !== "Copied") pcAddress.textContent = addrStr;
    devicesPcAddr.textContent = addrStr;
    settingsPortPill.textContent = `TLS :${state.ws_port}`;

    homeConnBadge.classList.toggle("online", isOnline);
    btnHomePair.classList.toggle("hidden", isOnline);
    const dockSvgWrap = document.getElementById("dockedPhoneIllustration");
    const discPhoneIcon = document.getElementById("disconnectedPhoneIcon");
    const dockStatsRow = document.getElementById("homePhoneStatsRow");
    const dockSvgTime = document.getElementById("dockSvgTime");
    const dockSvgSub = document.getElementById("dockSvgSub");
    const statTransport = document.getElementById("homeStatTransport");
    const statProfile = document.getElementById("homeStatProfile");
    const statBattery = document.getElementById("homeStatBattery");

    if (dockSvgWrap) dockSvgWrap.classList.toggle("hidden", !isOnline);
    if (discPhoneIcon) discPhoneIcon.classList.toggle("hidden", isOnline);
    if (dockStatsRow) dockStatsRow.classList.toggle("hidden", !isOnline);

    if (isOnline) {
      const connLabel = first.connection_type || "Wi-Fi";
      const battStr =
        first.battery_pct != null
          ? `${first.battery_pct}%${first.battery_charging ? " · Charging" : ""}`
          : "—";
      homePhoneName.textContent = first.name || "Device Connected";
      homeConnBadge.textContent = state.sharing_paused ? "Paused" : `Live · ${connLabel}`;
      homePhoneIp.textContent = first.ip || "Local session";
      homePhoneBattery.textContent = `Battery ${battStr}`;
      if (statTransport) statTransport.textContent = `${connLabel} · TLS`;
      if (statProfile) statProfile.textContent = `Profile: ${s.active_profile || "Music"}`;
      if (statBattery) statBattery.textContent = `Battery ${battStr}`;
      if (dockSvgTime) {
        const now = new Date();
        const hh = String(now.getHours()).padStart(2, "0");
        const mm = String(now.getMinutes()).padStart(2, "0");
        dockSvgTime.textContent = `${hh}:${mm}`;
      }
      if (dockSvgSub) {
        dockSvgSub.textContent = state.sharing_paused ? "PAUSED" : connLabel.toUpperCase();
      }
    } else {
      homePhoneName.textContent = "No device connected";
      homeConnBadge.textContent = "Disconnected";
      homePhoneIp.textContent = "Open Solenne on your phone or connect a device";
      homePhoneBattery.textContent = "Battery —";
    }

    btnHomePause.classList.toggle("hidden", !isOnline);
    btnHomePause.textContent = state.sharing_paused ? "Resume" : "Pause";
    btnHomePause.classList.toggle("primary-btn", Boolean(state.sharing_paused));
    btnHomePause.classList.toggle("secondary-btn", !state.sharing_paused);

    // 2. Active Profile (Dynamic Home Sync + Deck Render)
    const profiles = Array.isArray(s.deck_profiles) && s.deck_profiles.length > 0
      ? s.deck_profiles
      : [{ id: "prof-music", name: "Music", pages: [] }];
    const activeProf = s.active_profile || profiles[0].name;
    homeProfileSegmented.innerHTML = "";
    for (const prof of profiles) {
      const btn = document.createElement("button");
      btn.className = `seg-btn${prof.name === activeProf ? " active" : ""}`;
      btn.type = "button";
      btn.textContent = prof.name;
      btn.addEventListener("click", async () => {
        if (!invoke) return;
        deckPageIndex = 0;
        const next = await invoke("set_active_profile", { profile: prof.name });
        renderState(next);
      });
      homeProfileSegmented.appendChild(btn);
    }
    renderDeckView(state);

    // 3. Now Playing + Shuffle & Repeat
    const tr = state.track;
    const pb = state.playback || {};
    const isPlaying = pb.state === "playing";
    iconPlay.classList.toggle("hidden", isPlaying);
    iconPause.classList.toggle("hidden", !isPlaying);
    homePlayState.textContent = tr ? (isPlaying ? "Playing" : "Paused") : "Idle";

    btnShuffle.classList.toggle("active", Boolean(pb.shuffle));
    const rep = pb.repeat || "none";
    btnRepeat.classList.toggle("active", rep !== "none");
    repeatOneTag.classList.toggle("hidden", rep !== "track");
    btnRepeat.title =
      rep === "track"
        ? "Repeat: One (click to turn off)"
        : rep === "list"
          ? "Repeat: All (click for One)"
          : "Repeat: Off (click for All)";

    if (tr) {
      trackSource.textContent = formatSourceLabel(tr.source);
      trackTitle.textContent = tr.title || "Untitled";
      trackArtist.textContent = tr.artist || tr.album || "Unknown artist";
      if (tr.art_data_url) {
        if (lastArtUrl !== tr.art_data_url) {
          lastArtUrl = tr.art_data_url;
          albumArt.src = tr.art_data_url;
        }
        albumArt.classList.remove("hidden");
        artPlaceholder.classList.add("hidden");
      } else {
        lastArtUrl = null;
        albumArt.classList.add("hidden");
        artPlaceholder.classList.remove("hidden");
      }
    } else {
      lastArtUrl = null;
      trackSource.textContent = "IDLE";
      trackTitle.textContent = "Nothing playing";
      trackArtist.textContent = "Start playback on your PC to sync";
      albumArt.classList.add("hidden");
      artPlaceholder.classList.remove("hidden");
    }
    renderScrubber();

    // 4. Home Status Strip
    const lyrSrc = state.lyrics_source || "Idle";
    homeLyricsVal.textContent = lyrSrc;
    lyricsSourcePill.textContent = lyrSrc;

    const remSleep = Number(state.sleep_timer_remaining_secs || 0);
    sleepEndsAtMs = remSleep > 0 ? Date.now() + remSleep * 1000 : 0;
    renderSleepTimerPill();

    // 5. Volume & Mic Mute
    const muted = Boolean(state.muted);
    const vol = Number(state.volume ?? 50);
    iconVolOn.classList.toggle("hidden", muted || vol === 0);
    iconVolMuted.classList.toggle("hidden", !(muted || vol === 0));

    const micMuted = Boolean(state.mic_muted);
    btnMicMute.classList.toggle("mic-muted", micMuted);
    btnMicMute.setAttribute("aria-pressed", String(micMuted));
    btnMicMute.title = micMuted ? "Unmute Microphone" : "Mute Microphone";
    iconMicOn.classList.toggle("hidden", micMuted);
    iconMicMuted.classList.toggle("hidden", !micMuted);
    if (!isDraggingVol) {
      volSlider.value = String(vol);
      volPct.textContent = muted ? "Mute" : `${vol}%`;
      updateVolumeFill(vol, muted);
    }

    // 6. Pairing Code & QR SVG
    if (state.pairing_code && state.pairing_ttl_secs > 0) {
      const code = String(state.pairing_code);
      pairCodeText.textContent = code.length === 6 ? `${code.slice(0, 3)} ${code.slice(3)}` : code;
      pairExpiresAtMs = Date.now() + state.pairing_ttl_secs * 1000;
      if (state.pairing_qr_svg) {
        if (lastQrSvg !== state.pairing_qr_svg) {
          lastQrSvg = state.pairing_qr_svg;
          pairQrContainer.innerHTML = state.pairing_qr_svg;
        }
        pairQrContainer.classList.remove("hidden");
        pairQrPlaceholder.classList.add("hidden");
      }
      renderPairingCountdown();
    } else {
      pairExpiresAtMs = 0;
      lastQrSvg = null;
      renderPairingCountdown();
    }

    // 7. Paired Phones List
    const paired = state.paired_devices || [];
    pairedCountPill.textContent = String(paired.length);
    pairedEmpty.classList.toggle("hidden", paired.length > 0);
    pairedList.innerHTML = "";
    for (const dev of paired) {
      const row = document.createElement("div");
      row.className = "device-row";

      const info = document.createElement("div");
      info.className = "device-info";
      const nameEl = document.createElement("div");
      nameEl.className = "row-title";
      nameEl.textContent = dev.name || "Paired Phone";
      const subEl = document.createElement("div");
      subEl.className = "row-sub";
      subEl.textContent = `Last connected: ${formatRelativeTime(dev.last_connected_ms)}`;
      info.appendChild(nameEl);
      info.appendChild(subEl);

      const actions = document.createElement("div");
      actions.className = "device-actions";

      const renameBtn = document.createElement("button");
      renameBtn.className = "ghost-btn";
      renameBtn.type = "button";
      renameBtn.textContent = "Rename";
      renameBtn.addEventListener("click", async () => {
        const nextName = window.prompt("Rename paired phone:", dev.name || "");
        if (nextName && nextName.trim() && invoke) {
          const next = await invoke("rename_device", { id: dev.id, name: nextName.trim() });
          renderState(next);
        }
      });

      const unpairBtn = document.createElement("button");
      unpairBtn.className = "ghost-btn danger";
      unpairBtn.type = "button";
      unpairBtn.textContent = "Unpair";
      unpairBtn.addEventListener("click", async () => {
        if (!invoke) return;
        const next = await invoke("revoke_device", { id: dev.id });
        renderState(next);
      });

      actions.appendChild(renameBtn);
      actions.appendChild(unpairBtn);
      row.appendChild(info);
      row.appendChild(actions);
      pairedList.appendChild(row);
    }

    // 8. USB & Dock Actions
    const usbStatus = state.usb_status || "Idle";
    usbStatusPill.textContent = usbStatus;
    settingsAdbStatus.textContent = usbStatus;
    toggleUsbBridge.checked = Boolean(s.usb_auto_bridge);
    selectOnConnect.value = s.on_connect_action || "none";
    selectOnDisconnect.value = s.on_disconnect_action || "none";

    // 9. Music View (Detected Sessions, Ignored Apps, Privacy, Discord, Local Lyrics)
    const mode = s.media_source_mode || "auto";
    mediaModePill.textContent = mode === "auto" ? "Auto" : `Pinned: ${formatSourceLabel(mode)}`;
    btnSessionAuto.classList.toggle("hidden", mode === "auto");

    const sessions = state.detected_sessions || [];
    sessionsEmpty.classList.toggle("hidden", sessions.length > 0);
    renderAppMixer(state);
    sessionsList.innerHTML = "";
    for (const sess of sessions) {
      const row = document.createElement("div");
      row.className = "device-row";

      const left = document.createElement("div");
      left.className = "session-left";

      const stateTag = document.createElement("span");
      stateTag.className = `badge${sess.is_playing ? " online" : ""}`;
      stateTag.textContent = sess.is_playing ? "Playing" : "Paused";

      const info = document.createElement("div");
      info.className = "device-info";
      const title = document.createElement("div");
      title.className = "row-title";
      title.textContent = sess.label || formatSourceLabel(sess.app_id);

      const badges = document.createElement("div");
      badges.className = "session-badges";
      if (sess.is_followed) {
        const b = document.createElement("span");
        b.className = "badge online";
        b.textContent = "Following";
        badges.appendChild(b);
      }
      const isPinned = mode !== "auto" && mode.toLowerCase() === (sess.app_id || "").toLowerCase();
      if (isPinned) {
        const b = document.createElement("span");
        b.className = "badge";
        b.textContent = "Pinned";
        badges.appendChild(b);
      }
      if (sess.is_ignored) {
        const b = document.createElement("span");
        b.className = "badge";
        b.textContent = "Ignored";
        badges.appendChild(b);
      }
      info.appendChild(title);
      if (badges.childNodes.length > 0) info.appendChild(badges);

      left.appendChild(stateTag);
      left.appendChild(info);

      const actions = document.createElement("div");
      actions.className = "device-actions";

      const pinBtn = document.createElement("button");
      pinBtn.className = "ghost-btn";
      pinBtn.type = "button";
      pinBtn.textContent = isPinned ? "Unpin" : "Pin";
      pinBtn.addEventListener("click", () => {
        saveSettingsPatch({ media_source_mode: isPinned ? "auto" : sess.app_id });
      });

      const ignBtn = document.createElement("button");
      ignBtn.className = `ghost-btn${sess.is_ignored ? "" : " danger"}`;
      ignBtn.type = "button";
      ignBtn.textContent = sess.is_ignored ? "Unignore" : "Ignore";
      ignBtn.addEventListener("click", () => {
        const currentIgnored = Array.isArray(s.ignored_apps) ? [...s.ignored_apps] : [];
        const key = (sess.label || sess.app_id || "").trim().toLowerCase();
        if (!key) return;
        const nextIgnored = sess.is_ignored
          ? currentIgnored.filter((x) => {
              const xl = x.toLowerCase();
              return !sess.app_id.toLowerCase().includes(xl) && !sess.label.toLowerCase().includes(xl);
            })
          : [...new Set([...currentIgnored, key])];
        saveSettingsPatch({ ignored_apps: nextIgnored });
      });

      actions.appendChild(pinBtn);
      actions.appendChild(ignBtn);
      row.appendChild(left);
      row.appendChild(actions);
      sessionsList.appendChild(row);
    }

    // Ignored apps chips
    const ignored = s.ignored_apps || [];
    ignoredChips.innerHTML = "";
    if (ignored.length === 0) {
      const empty = document.createElement("span");
      empty.className = "empty-note";
      empty.textContent = "No ignored apps.";
      ignoredChips.appendChild(empty);
    } else {
      for (const appName of ignored) {
        const chip = document.createElement("span");
        chip.className = "chip";
        const label = document.createElement("span");
        label.textContent = appName;
        const rm = document.createElement("button");
        rm.className = "chip-remove";
        rm.type = "button";
        rm.textContent = "×";
        rm.title = `Remove ${appName}`;
        rm.addEventListener("click", () => {
          const next = ignored.filter((x) => x !== appName);
          saveSettingsPatch({ ignored_apps: next });
        });
        chip.appendChild(label);
        chip.appendChild(rm);
        ignoredChips.appendChild(chip);
      }
    }

    // Privacy toggle
    toggleShareSongInfo.checked = s.share_song_info !== false;

    // Local Lyrics Folder Manager
    localLyricsCountPill.textContent = `${Number(state.local_index_count || 0)} files`;
    const folders = s.music_folders || [];
    musicFoldersEmpty.classList.toggle("hidden", folders.length > 0);
    musicFoldersList.innerHTML = "";
    for (const folderPath of folders) {
      const row = document.createElement("div");
      row.className = "device-row";
      const pathEl = document.createElement("div");
      pathEl.className = "row-title mono-num";
      pathEl.textContent = folderPath;
      const rmBtn = document.createElement("button");
      rmBtn.className = "ghost-btn danger";
      rmBtn.type = "button";
      rmBtn.textContent = "Remove";
      rmBtn.addEventListener("click", () => {
        const next = folders.filter((f) => f !== folderPath);
        saveSettingsPatch({ music_folders: next });
      });
      row.appendChild(pathEl);
      row.appendChild(rmBtn);
      musicFoldersList.appendChild(row);
    }

    // 10. Settings & Firewall
    toggleAutostart.checked = Boolean(s.auto_start);
    toggleStartHidden.checked = Boolean(s.start_hidden);
    toggleCloseToTray.checked = s.close_to_tray !== false;
    if (document.activeElement !== inputAdbPath) {
      inputAdbPath.value = s.adb_path || "adb";
    }
    firewallStatusText.textContent = state.firewall_status || "Not checked yet";
    toggleNotifyConnected.checked = s.notify_connected !== false;
    toggleNotifyDisconnected.checked = Boolean(s.notify_disconnected);
    toggleNotifyErrors.checked = s.notify_errors !== false;
    renderHotkeysView(s);

    // 11. Resource Usage & Clock/Weather
    if (state.resource_usage) {
      ingestMetrics(state.resource_usage);
    }
    renderClockSettingsAndWeather(state);

    // 12. Filtered Logs
    renderLogsList(state.logs || []);
  }

  async function saveSettingsPatch(patch) {
    if (!invoke || !currentState) return;
    const nextSettings = {
      ...currentState.settings,
      ...patch,
    };
    const next = await invoke("update_pc_settings", { settings: nextSettings });
    renderState(next);
  }

  // Sidebar navigation
  navButtons.forEach((btn) => {
    btn.addEventListener("click", () => navigateTo(btn.dataset.nav));
  });

  // 3-Mode theme switching
  function bindThemeSwitch(el, mode) {
    el.addEventListener("click", async () => {
      applyThemeDom(mode);
      if (invoke) {
        const next = await invoke("set_theme_mode", { mode });
        renderState(next);
      }
    });
  }
  themeCards.forEach((c) => bindThemeSwitch(c, c.dataset.themeCard));

  if (glassTintSlider) {
    glassTintSlider.addEventListener("pointerdown", () => { isDraggingTint = true; });
    glassTintSlider.addEventListener("pointerup", () => { isDraggingTint = false; });
    glassTintSlider.addEventListener("input", () => {
      const val = Number(glassTintSlider.value);
      applyGlassTintDom(val);
      clearTimeout(tintDebounce);
      tintDebounce = setTimeout(() => invoke?.("set_glass_tint", { tint: val }), 45);
    });
    glassTintSlider.addEventListener("change", () => {
      isDraggingTint = false;
      invoke?.("set_glass_tint", { tint: Number(glassTintSlider.value) });
    });
  }



  // Window controls
  btnMinimize.addEventListener("click", (e) => {
    e.stopPropagation();
    invoke?.("minimize_window");
  });
  btnMaximize.addEventListener("click", (e) => {
    e.stopPropagation();
    invoke?.("toggle_maximize_window");
  });
  btnClose.addEventListener("click", (e) => {
    e.stopPropagation();
    invoke?.("close_or_hide_window");
  });

  // Home actions
  btnCopyIp.addEventListener("click", async () => {
    const addr = currentState ? `${currentState.pc_ip}:${currentState.ws_port}` : pcAddress.textContent;
    try {
      await navigator.clipboard.writeText(addr);
      pcAddress.textContent = "Copied";
      setTimeout(() => {
        if (pcAddress.textContent === "Copied") pcAddress.textContent = addr;
      }, 1100);
    } catch (_) {}
  });

  btnHomePause.addEventListener("click", async () => {
    if (!invoke) return;
    const next = await invoke("toggle_sharing_paused");
    renderState(next);
  });

  async function triggerPairAndOpenDevices() {
    if (window.SolenneSetupWizard) {
      window.SolenneSetupWizard.open("mode");
      return;
    }
    navigateTo("devices");
    if (!invoke) return;
    const next = await invoke("generate_pair_code");
    renderState(next);
  }
  btnHomePair.addEventListener("click", triggerPairAndOpenDevices);
  btnDevicesPair.addEventListener("click", triggerPairAndOpenDevices);

  // Home 3-pill strip handlers
  btnHomeLyrics.addEventListener("click", () => navigateTo("music"));
  btnHomeSleep.addEventListener("click", async () => {
    if (!invoke) return;
    const remSecs = sleepEndsAtMs > 0 ? Math.max(0, Math.ceil((sleepEndsAtMs - Date.now()) / 1000)) : 0;
    const remMins = remSecs / 60;
    let nextMins = 15;
    if (remMins <= 0) nextMins = 15;
    else if (remMins <= 16) nextMins = 30;
    else if (remMins <= 31) nextMins = 60;
    else nextMins = 0;
    const next = await invoke("set_sleep_timer", { minutes: nextMins });
    renderState(next);
  });

  // Media transport (including Shuffle & Repeat)
  btnShuffle.addEventListener("click", () => invoke?.("media_command", { action: "toggle_shuffle", value: null }));
  btnPrev.addEventListener("click", () => invoke?.("media_command", { action: "prev", value: null }));
  btnPlayPause.addEventListener("click", () => invoke?.("media_command", { action: "play_pause", value: null }));
  btnNext.addEventListener("click", () => invoke?.("media_command", { action: "next", value: null }));
  btnRepeat.addEventListener("click", () => invoke?.("media_command", { action: "cycle_repeat", value: null }));

  // Scrubber
  function pctFromEvent(e) {
    const r = scrubTrack.getBoundingClientRect();
    return r.width > 0 ? Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)) : 0;
  }
  scrubTrack.addEventListener("pointerdown", (e) => {
    if (!currentState?.track?.duration_ms) return;
    isDraggingScrub = true;
    scrubTrack.classList.add("dragging");
    scrubTrack.setPointerCapture(e.pointerId);
    dragScrubPct = pctFromEvent(e);
    renderScrubber();
  });
  scrubTrack.addEventListener("pointermove", (e) => {
    if (!isDraggingScrub) return;
    dragScrubPct = pctFromEvent(e);
    renderScrubber();
  });
  function commitScrub(e) {
    if (!isDraggingScrub) return;
    isDraggingScrub = false;
    scrubTrack.classList.remove("dragging");
    if (scrubTrack.hasPointerCapture(e.pointerId)) scrubTrack.releasePointerCapture(e.pointerId);
    const dur = currentState?.track?.duration_ms || 0;
    if (dur > 0) {
      invoke?.("media_command", { action: "seek", value: Math.round(dragScrubPct * dur) });
    }
  }
  scrubTrack.addEventListener("pointerup", commitScrub);
  scrubTrack.addEventListener("pointercancel", commitScrub);

  // Volume
  btnMute.addEventListener("click", () => invoke?.("toggle_mute"));
  btnMicMute.addEventListener("click", () => invoke?.("toggle_mic_mute"));
  volSlider.addEventListener("pointerdown", () => { isDraggingVol = true; });
  volSlider.addEventListener("pointerup", () => { isDraggingVol = false; });
  volSlider.addEventListener("input", () => {
    const val = Number(volSlider.value);
    volPct.textContent = `${val}%`;
    updateVolumeFill(val, false);
    clearTimeout(volDebounce);
    volDebounce = setTimeout(() => invoke?.("set_volume", { pct: val }), 35);
  });
  volSlider.addEventListener("change", () => {
    isDraggingVol = false;
    invoke?.("set_volume", { pct: Number(volSlider.value) });
  });

  // Devices USB & Dock actions
  async function runUsbBridge() {
    if (!invoke) return;
    usbStatusPill.textContent = "Bridging...";
    settingsAdbStatus.textContent = "Bridging...";
    const next = await invoke("bridge_usb_now");
    renderState(next);
  }
  btnBridgeUsb.addEventListener("click", runUsbBridge);
  btnTestAdb.addEventListener("click", runUsbBridge);

  toggleUsbBridge.addEventListener("change", () =>
    saveSettingsPatch({ usb_auto_bridge: toggleUsbBridge.checked }),
  );
  selectOnConnect.addEventListener("change", () =>
    saveSettingsPatch({ on_connect_action: selectOnConnect.value }),
  );
  selectOnDisconnect.addEventListener("change", () =>
    saveSettingsPatch({ on_disconnect_action: selectOnDisconnect.value }),
  );

  // Music Phase 2 actions
  btnSessionAuto.addEventListener("click", () =>
    saveSettingsPatch({ media_source_mode: "auto" }),
  );

  btnAddIgnoreApp.addEventListener("click", () => {
    const raw = inputIgnoreApp.value.trim();
    if (!raw || !currentState) return;
    const additions = raw.split(/[,;]/).map((x) => x.trim().toLowerCase()).filter(Boolean);
    const existing = Array.isArray(currentState.settings?.ignored_apps)
      ? currentState.settings.ignored_apps
      : [];
    const next = [...new Set([...existing, ...additions])];
    inputIgnoreApp.value = "";
    saveSettingsPatch({ ignored_apps: next });
  });

  toggleShareSongInfo.addEventListener("change", () =>
    saveSettingsPatch({ share_song_info: toggleShareSongInfo.checked }),
  );


  btnRescanLyrics.addEventListener("click", async () => {
    if (!invoke) return;
    btnRescanLyrics.textContent = "Scanning...";
    try {
      const next = await invoke("rescan_local_lyrics");
      renderState(next);
    } finally {
      btnRescanLyrics.textContent = "Re-scan";
    }
  });

  btnAddFolder.addEventListener("click", () => {
    const raw = inputAddFolder.value.trim();
    if (!raw || !currentState) return;
    const additions = raw.split(";").map((x) => x.trim()).filter(Boolean);
    const existing = Array.isArray(currentState.settings?.music_folders)
      ? currentState.settings.music_folders
      : [];
    const next = [...new Set([...existing, ...additions])];
    inputAddFolder.value = "";
    saveSettingsPatch({ music_folders: next });
  });

  // Settings Phase 2 actions
  toggleAutostart.addEventListener("change", () =>
    saveSettingsPatch({ auto_start: toggleAutostart.checked }),
  );
  toggleStartHidden.addEventListener("change", () =>
    saveSettingsPatch({ start_hidden: toggleStartHidden.checked }),
  );
  toggleCloseToTray.addEventListener("change", () =>
    saveSettingsPatch({ close_to_tray: toggleCloseToTray.checked }),
  );
  btnSaveAdb.addEventListener("click", () =>
    saveSettingsPatch({ adb_path: inputAdbPath.value.trim() || "adb" }),
  );

  btnCheckFirewall.addEventListener("click", async () => {
    if (!invoke) return;
    firewallStatusText.textContent = "Checking Windows Firewall...";
    const next = await invoke("check_firewall");
    renderState(next);
  });

  btnExportSettings.addEventListener("click", async () => {
    if (!invoke) return;
    try {
      const jsonStr = await invoke("export_settings_json");
      await navigator.clipboard.writeText(jsonStr);
      showBackupFeedback("Copied JSON");
    } catch (err) {
      showBackupFeedback("Export failed");
      console.error(err);
    }
  });

  btnToggleImport.addEventListener("click", () => {
    importBox.classList.toggle("hidden");
    if (!importBox.classList.contains("hidden")) {
      importTextarea.focus();
    }
  });

  btnCancelImport.addEventListener("click", () => {
    importBox.classList.add("hidden");
    importTextarea.value = "";
  });

  btnApplyImport.addEventListener("click", async () => {
    if (!invoke) return;
    const rawJson = importTextarea.value.trim();
    if (!rawJson) return;
    try {
      const next = await invoke("import_settings_json", { rawJson });
      renderState(next);
      importBox.classList.add("hidden");
      importTextarea.value = "";
      showBackupFeedback("Imported");
    } catch (err) {
      showBackupFeedback("Invalid JSON");
      console.error(err);
    }
  });

  btnResetSettings.addEventListener("click", async () => {
    if (!invoke) return;
    if (!window.confirm("Reset all Solenne preferences to defaults? (Paired phones are kept)")) {
      return;
    }
    const next = await invoke("reset_settings_defaults");
    renderState(next);
    showBackupFeedback("Reset to defaults");
  });

  // Logs Phase 2 actions
  logFilterButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      activeLogFilter = btn.dataset.logFilter || "all";
      logFilterButtons.forEach((b) => b.classList.toggle("active", b === btn));
      renderLogsList(currentState?.logs || []);
    });
  });

  btnOpenDataFolder.addEventListener("click", () => {
    invoke?.("open_data_folder");
  });

  btnCopyLogs.addEventListener("click", async () => {
    const lines = (currentState?.logs || [])
      .filter((e) => activeLogFilter === "all" || (e.level || "info").toLowerCase() === activeLogFilter)
      .map((e) => `${new Date(e.ts_ms).toISOString()} [${(e.level || "info").toUpperCase()}] ${e.message}`);
    try {
      await navigator.clipboard.writeText(lines.join("\n"));
      btnCopyLogs.textContent = "Copied";
      setTimeout(() => { btnCopyLogs.textContent = "Copy"; }, 1100);
    } catch (_) {}
  });

  btnClearLogs.addEventListener("click", async () => {
    if (!invoke) return;
    const next = await invoke("clear_logs");
    renderState(next);
  });

  // =========================================================
  // PHASE 3: DECK & PROFILES LOGIC
  // =========================================================
  function showDeckFeedback(msg) {
    if (!deckFeedback) return;
    deckFeedback.textContent = msg;
    deckFeedback.classList.remove("hidden");
    clearTimeout(deckFeedbackTimer);
    deckFeedbackTimer = setTimeout(() => deckFeedback.classList.add("hidden"), 2200);
  }

  function cloneProfiles() {
    const raw = currentState?.settings?.deck_profiles || [];
    return JSON.parse(JSON.stringify(raw));
  }

  function getActiveProfileIndex(profiles) {
    const activeName = currentState?.settings?.active_profile || "";
    const idx = profiles.findIndex((p) => p.name === activeName);
    return idx >= 0 ? idx : 0;
  }

  function updateEditorTargetVisibility() {
    const act = deckEditAction.value;
    if (act === "open_app") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "App Path or Command";
      deckEditTarget.placeholder = "e.g. wt.exe, notepad.exe or C:\\Path\\App.exe";
    } else if (act === "open_website") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "Website URL";
      deckEditTarget.placeholder = "e.g. https://github.com";
    } else if (act === "open_folder") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "Folder Path";
      deckEditTarget.placeholder = "e.g. C:\\Users\\You\\Downloads or D:\\Projects";
    } else if (act === "custom_command") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "Custom Shell / PowerShell Command";
      deckEditTarget.placeholder = "e.g. wt.exe -d . or powershell -Command ...";
    } else if (act === "custom_webhook") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "Webhook URL (POST default, or prefix with GET )";
      deckEditTarget.placeholder = "e.g. https://hooks.example.com/trigger or GET http://localhost:8080/ping";
    } else if (act === "hotkey") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "Keyboard Hotkey Combo";
      deckEditTarget.placeholder = "e.g. ctrl+shift+m, win+alt+r, alt+f4, f12";
    } else if (act === "macro_chain") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "Multi-Step Macro (semicolon separated)";
      deckEditTarget.placeholder = "e.g. brightness:65; dnd; night_light; open_app:code";
    } else if (act === "volume_set") {
      deckEditTargetRow.classList.remove("hidden");
      deckEditTargetLabel.textContent = "Volume Percentage (0 - 100)";
      deckEditTarget.placeholder = "50";
    } else {
      deckEditTargetRow.classList.add("hidden");
    }
    const runPick = document.getElementById("deckRunningAppPick");
    if (runPick) {
      runPick.classList.toggle("hidden", act !== "open_app");
    }
  }

  function renderEditorPickers() {
    deckIconPicker.innerHTML = "";
    for (const [key, svg] of Object.entries(DECK_ICONS)) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `icon-pick-btn${editorIcon === key ? " active" : ""}`;
      btn.title = key;
      btn.innerHTML = svg;
      btn.addEventListener("click", () => {
        editorIcon = key;
        renderEditorPickers();
      });
      deckIconPicker.appendChild(btn);
    }

    deckColorPicker.innerHTML = "";
    for (const clr of DECK_COLORS) {
      const sw = document.createElement("button");
      sw.type = "button";
      sw.className = `color-swatch swatch-${clr}${editorColor === clr ? " active" : ""}`;
      sw.title = clr;
      sw.addEventListener("click", () => {
        editorColor = clr;
        renderEditorPickers();
      });
      deckColorPicker.appendChild(sw);
    }

    deckSizeButtons.forEach((b) =>
      b.classList.toggle("active", b.dataset.deckSize === editorSize),
    );
  }

  function openDeckEditor(btnObj) {
    editingButtonId = btnObj ? btnObj.id : null;
    deckEditorTitle.textContent = btnObj ? "EDIT BUTTON" : "ADD BUTTON";
    deckEditName.value = btnObj ? btnObj.name || "" : "";
    deckEditAction.value = btnObj ? btnObj.action || "open_app" : "open_app";
    deckEditTarget.value = btnObj ? btnObj.target || "" : "";
    editorIcon = btnObj ? btnObj.icon || "spark" : "spark";
    editorColor = btnObj ? btnObj.color || "neutral" : "neutral";
    editorSize = btnObj ? btnObj.size || "1x1" : "1x1";

    btnDeckDuplicate.classList.toggle("hidden", !btnObj);
    btnDeckDelete.classList.toggle("hidden", !btnObj);
    updateEditorTargetVisibility();
    renderEditorPickers();
    deckEditorCard.classList.remove("hidden");
    deckEditName.focus();
  }

  function closeDeckEditor() {
    editingButtonId = null;
    deckEditorCard.classList.add("hidden");
  }

  function openConfirmModal(title, body, onConfirm) {
    confirmModalTitle.textContent = title;
    confirmModalBody.textContent = body;
    pendingModalAction = onConfirm;
    confirmModal.classList.remove("hidden");
  }

  function closeConfirmModal() {
    pendingModalAction = null;
    confirmModal.classList.add("hidden");
  }

  async function triggerDeckButton(btn) {
    if (!invoke || !currentState) return;
    const s = currentState.settings || {};
    const isPower = ["lock", "sleep", "shutdown", "restart"].includes(btn.action);
    if (isPower && !s.deck_power_actions_enabled) {
      showDeckFeedback("Enable power actions below first");
      return;
    }
    const needsConfirm =
      ["shutdown", "restart"].includes(btn.action) && s.deck_confirm_power !== false;
    if (needsConfirm) {
      const label = btn.action === "shutdown" ? "Shutdown PC" : "Restart PC";
      openConfirmModal(
        `Confirm ${label}`,
        `Are you sure you want to ${btn.action} this Windows PC now?`,
        async () => {
          try {
            const next = await invoke("execute_deck_action", {
              buttonId: btn.id,
              confirmed: true,
            });
            renderState(next);
            showDeckFeedback(`${btn.name} triggered`);
          } catch (err) {
            showDeckFeedback(String(err));
          }
        },
      );
      return;
    }

    try {
      const next = await invoke("execute_deck_action", {
        buttonId: btn.id,
        confirmed: false,
      });
      renderState(next);
      showDeckFeedback(`${btn.name} triggered`);
    } catch (err) {
      showDeckFeedback(String(err));
    }
  }

  function duplicateDeckButton(btnId) {
    const profiles = cloneProfiles();
    const pIdx = getActiveProfileIndex(profiles);
    const prof = profiles[pIdx];
    if (!prof || !prof.pages?.[deckPageIndex]) return;
    const buttons = prof.pages[deckPageIndex].buttons || [];
    const idx = buttons.findIndex((b) => b.id === btnId);
    if (idx < 0) return;
    const copy = {
      ...buttons[idx],
      id: `btn-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      name: `${buttons[idx].name} Copy`,
    };
    buttons.splice(idx + 1, 0, copy);
    closeDeckEditor();
    saveSettingsPatch({ deck_profiles: profiles });
  }

  function deleteDeckButton(btnId) {
    const profiles = cloneProfiles();
    const pIdx = getActiveProfileIndex(profiles);
    const prof = profiles[pIdx];
    if (!prof || !prof.pages?.[deckPageIndex]) return;
    prof.pages[deckPageIndex].buttons = (prof.pages[deckPageIndex].buttons || []).filter(
      (b) => b.id !== btnId,
    );
    closeDeckEditor();
    saveSettingsPatch({ deck_profiles: profiles });
  }

  function renderDeckView(state) {
    if (window.__solenneRenderDeckStudio) {
      window.__solenneRenderDeckStudio(state);
      return;
    }
    if (!deckGrid || !deckProfileTabs) return;
    const s = state.settings || {};
    const profiles = Array.isArray(s.deck_profiles) && s.deck_profiles.length > 0
      ? s.deck_profiles
      : [];
    const pIdx = getActiveProfileIndex(profiles);
    const activeProf = profiles[pIdx];

    // Safety switches
    toggleDeckPower.checked = Boolean(s.deck_power_actions_enabled);
    toggleDeckConfirmPower.checked = s.deck_confirm_power !== false;

    // Profile tabs
    deckProfileTabs.innerHTML = "";
    profiles.forEach((prof, idx) => {
      const tab = document.createElement("button");
      tab.type = "button";
      tab.className = `deck-tab${idx === pIdx ? " active" : ""}`;
      tab.textContent = prof.name;
      tab.addEventListener("click", async () => {
        if (!invoke) return;
        deckPageIndex = 0;
        closeDeckEditor();
        const next = await invoke("set_active_profile", { profile: prof.name });
        renderState(next);
      });
      deckProfileTabs.appendChild(tab);
    });
    btnDeckDeleteProfile.disabled = profiles.length <= 1;

    // Pages
    const pages = activeProf?.pages?.length ? activeProf.pages : [];
    if (deckPageIndex >= pages.length) deckPageIndex = Math.max(0, pages.length - 1);
    btnDeckDelPage.classList.toggle("hidden", pages.length <= 1);

    deckPageTabs.innerHTML = "";
    pages.forEach((pg, idx) => {
      const tab = document.createElement("button");
      tab.type = "button";
      tab.className = `deck-tab${idx === deckPageIndex ? " active" : ""}`;
      tab.textContent = pg.name || `Page ${idx + 1}`;
      tab.addEventListener("click", () => {
        deckPageIndex = idx;
        closeDeckEditor();
        renderDeckView(currentState);
      });
      deckPageTabs.appendChild(tab);
    });

    // Mode toggle state
    btnDeckModeRun.classList.toggle("active", !deckEditMode);
    btnDeckModeEdit.classList.toggle("active", deckEditMode);
    deckGrid.classList.toggle("edit-mode", deckEditMode);

    // Buttons grid
    const buttons = pages[deckPageIndex]?.buttons || [];
    deckEmpty.classList.toggle("hidden", buttons.length > 0);
    deckGrid.innerHTML = "";

    for (const btn of buttons) {
      const tile = document.createElement("div");
      tile.className = `deck-tile clr-${btn.color || "neutral"}${btn.size === "2x1" ? " span-2" : ""}`;
      tile.setAttribute("role", "button");
      tile.setAttribute("tabindex", "0");
      tile.draggable = true;

      const top = document.createElement("div");
      top.className = "deck-tile-top";

      const iconWrap = document.createElement("span");
      iconWrap.className = "deck-tile-icon";
      iconWrap.innerHTML = DECK_ICONS[btn.icon] || DECK_ICONS.spark;

      const tools = document.createElement("div");
      tools.className = "deck-tile-tools";

      const editBtn = document.createElement("button");
      editBtn.type = "button";
      editBtn.className = "tile-mini-btn";
      editBtn.title = "Edit";
      editBtn.textContent = "Edit";
      editBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        openDeckEditor(btn);
      });

      const dupBtn = document.createElement("button");
      dupBtn.type = "button";
      dupBtn.className = "tile-mini-btn";
      dupBtn.title = "Duplicate";
      dupBtn.textContent = "⧉";
      dupBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        duplicateDeckButton(btn.id);
      });

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "tile-mini-btn danger";
      delBtn.title = "Delete";
      delBtn.textContent = "×";
      delBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        deleteDeckButton(btn.id);
      });

      tools.appendChild(editBtn);
      if (deckEditMode) {
        tools.appendChild(dupBtn);
        tools.appendChild(delBtn);
      }
      top.appendChild(iconWrap);
      top.appendChild(tools);

      const meta = document.createElement("div");
      const nameEl = document.createElement("div");
      nameEl.className = "deck-tile-name";
      nameEl.textContent = btn.name || "Untitled";
      const subEl = document.createElement("div");
      subEl.className = "deck-tile-sub";
      const actName = ACTION_LABELS[btn.action] || btn.action;
      subEl.textContent =
        btn.action === "volume_set" && btn.target
          ? `Vol ${btn.target}%`
          : btn.target
            ? `${actName} · ${btn.target.replace(/^https?:\/\//, "")}`
            : actName;
      meta.appendChild(nameEl);
      meta.appendChild(subEl);

      tile.appendChild(top);
      tile.appendChild(meta);

      tile.addEventListener("click", () => {
        if (deckEditMode) {
          openDeckEditor(btn);
        } else {
          triggerDeckButton(btn);
        }
      });

      // Drag-to-reorder
      tile.addEventListener("dragstart", (e) => {
        dragButtonId = btn.id;
        tile.classList.add("dragging");
        if (e.dataTransfer) e.dataTransfer.effectAllowed = "move";
      });
      tile.addEventListener("dragover", (e) => {
        e.preventDefault();
        if (dragButtonId && dragButtonId !== btn.id) {
          tile.classList.add("drag-over");
        }
      });
      tile.addEventListener("dragleave", () => tile.classList.remove("drag-over"));
      tile.addEventListener("drop", (e) => {
        e.preventDefault();
        tile.classList.remove("drag-over");
        if (!dragButtonId || dragButtonId === btn.id) return;
        const nextProfiles = cloneProfiles();
        const pi = getActiveProfileIndex(nextProfiles);
        const list = nextProfiles[pi]?.pages?.[deckPageIndex]?.buttons;
        if (!list) return;
        const fromIdx = list.findIndex((b) => b.id === dragButtonId);
        const toIdx = list.findIndex((b) => b.id === btn.id);
        if (fromIdx < 0 || toIdx < 0) return;
        const [moved] = list.splice(fromIdx, 1);
        list.splice(toIdx, 0, moved);
        dragButtonId = null;
        saveSettingsPatch({ deck_profiles: nextProfiles });
      });
      tile.addEventListener("dragend", () => {
        dragButtonId = null;
        tile.classList.remove("dragging");
      });

      deckGrid.appendChild(tile);
    }
  }

  // Deck event bindings
  btnDeckAddBtn?.addEventListener("click", () => openDeckEditor(null));
  btnDeckEditorClose?.addEventListener("click", closeDeckEditor);
  btnDeckCancel?.addEventListener("click", closeDeckEditor);
  deckEditAction?.addEventListener("change", updateEditorTargetVisibility);
  deckSizeButtons.forEach((b) => {
    b.addEventListener("click", () => {
      editorSize = b.dataset.deckSize || "1x1";
      renderEditorPickers();
    });
  });

  btnDeckSave?.addEventListener("click", () => {
    const name = deckEditName.value.trim();
    if (!name) {
      deckEditName.focus();
      return;
    }
    const profiles = cloneProfiles();
    const pIdx = getActiveProfileIndex(profiles);
    const prof = profiles[pIdx];
    if (!prof) return;
    if (!prof.pages || prof.pages.length === 0) {
      prof.pages = [{ id: `page-${Date.now()}`, name: "Page 1", buttons: [] }];
      deckPageIndex = 0;
    }
    const page = prof.pages[deckPageIndex];
    const payload = {
      id: editingButtonId || `btn-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      name,
      icon: editorIcon,
      color: editorColor,
      size: editorSize,
      action: deckEditAction.value,
      target: deckEditTarget.value.trim(),
    };
    if (editingButtonId) {
      const idx = page.buttons.findIndex((b) => b.id === editingButtonId);
      if (idx >= 0) page.buttons[idx] = payload;
      else page.buttons.push(payload);
    } else {
      page.buttons.push(payload);
    }
    closeDeckEditor();
    saveSettingsPatch({ deck_profiles: profiles });
  });

  btnDeckDuplicate?.addEventListener("click", () => {
    if (editingButtonId) duplicateDeckButton(editingButtonId);
  });
  btnDeckDelete?.addEventListener("click", () => {
    if (editingButtonId) deleteDeckButton(editingButtonId);
  });

  btnDeckNewProfile?.addEventListener("click", () => {
    const name = window.prompt("New profile name (e.g. Coding, Editing, Stream):");
    if (!name || !name.trim()) return;
    const clean = name.trim();
    const profiles = cloneProfiles();
    if (profiles.some((p) => p.name.toLowerCase() === clean.toLowerCase())) {
      showDeckFeedback("Profile name already exists");
      return;
    }
    profiles.push({
      id: `prof-${Date.now()}`,
      name: clean,
      pages: [{ id: `page-${Date.now()}`, name: "Page 1", buttons: [] }],
    });
    deckPageIndex = 0;
    closeDeckEditor();
    saveSettingsPatch({ deck_profiles: profiles, active_profile: clean });
  });

  btnDeckRenameProfile?.addEventListener("click", () => {
    const profiles = cloneProfiles();
    const pIdx = getActiveProfileIndex(profiles);
    const cur = profiles[pIdx];
    if (!cur) return;
    const nextName = window.prompt("Rename profile:", cur.name);
    if (!nextName || !nextName.trim()) return;
    const clean = nextName.trim();
    cur.name = clean;
    saveSettingsPatch({ deck_profiles: profiles, active_profile: clean });
  });

  btnDeckDeleteProfile?.addEventListener("click", () => {
    const profiles = cloneProfiles();
    if (profiles.length <= 1) return;
    const pIdx = getActiveProfileIndex(profiles);
    const cur = profiles[pIdx];
    if (!cur) return;
    if (!window.confirm(`Delete profile "${cur.name}" and its buttons?`)) return;
    profiles.splice(pIdx, 1);
    deckPageIndex = 0;
    closeDeckEditor();
    saveSettingsPatch({ deck_profiles: profiles, active_profile: profiles[0].name });
  });

  btnDeckAddPage?.addEventListener("click", () => {
    const profiles = cloneProfiles();
    const pIdx = getActiveProfileIndex(profiles);
    const prof = profiles[pIdx];
    if (!prof) return;
    const num = (prof.pages?.length || 0) + 1;
    prof.pages.push({ id: `page-${Date.now()}`, name: `Page ${num}`, buttons: [] });
    deckPageIndex = prof.pages.length - 1;
    closeDeckEditor();
    saveSettingsPatch({ deck_profiles: profiles });
  });

  btnDeckDelPage?.addEventListener("click", () => {
    const profiles = cloneProfiles();
    const pIdx = getActiveProfileIndex(profiles);
    const prof = profiles[pIdx];
    if (!prof || prof.pages.length <= 1) return;
    if (!window.confirm(`Delete "${prof.pages[deckPageIndex].name}"?`)) return;
    prof.pages.splice(deckPageIndex, 1);
    deckPageIndex = Math.max(0, deckPageIndex - 1);
    closeDeckEditor();
    saveSettingsPatch({ deck_profiles: profiles });
  });

  btnDeckModeRun?.addEventListener("click", () => {
    deckEditMode = false;
    closeDeckEditor();
    if (currentState) renderDeckView(currentState);
  });
  btnDeckModeEdit?.addEventListener("click", () => {
    deckEditMode = true;
    if (currentState) renderDeckView(currentState);
  });

  toggleDeckPower?.addEventListener("change", () =>
    saveSettingsPatch({ deck_power_actions_enabled: toggleDeckPower.checked }),
  );
  toggleDeckConfirmPower?.addEventListener("change", () =>
    saveSettingsPatch({ deck_confirm_power: toggleDeckConfirmPower.checked }),
  );

  btnModalCancel.addEventListener("click", closeConfirmModal);
  btnModalConfirm.addEventListener("click", async () => {
    const fn = pendingModalAction;
    closeConfirmModal();
    if (fn) await fn();
  });

  // =========================================================
  // PHASE 4: ACCENTS, GLOBAL SHORTCUTS & NOTIFICATIONS
  // =========================================================
  function showAppToast(msg) {
    if (!appToast || !msg) return;
    appToast.textContent = msg;
    appToast.classList.remove("hidden");
    clearTimeout(appToastTimer);
    appToastTimer = setTimeout(() => appToast.classList.add("hidden"), 2800);
  }

  function renderHotkeysView(s) {
    const vals = {
      hotkey_open: (s.hotkey_open || "").trim(),
      hotkey_pair: (s.hotkey_pair || "").trim(),
      hotkey_pause: (s.hotkey_pause || "").trim(),
    };

    // Detect duplicate non-empty shortcuts
    const counts = {};
    for (const v of Object.values(vals)) {
      if (!v) continue;
      const norm = v.toLowerCase();
      counts[norm] = (counts[norm] || 0) + 1;
    }
    const hasClash = Object.values(counts).some((c) => c > 1);
    shortcutClashBanner.classList.toggle("hidden", !hasClash);

    const pills = {
      hotkey_open: hkValOpen,
      hotkey_pair: hkValPair,
      hotkey_pause: hkValPause,
    };
    for (const [key, el] of Object.entries(pills)) {
      const isRec = recordingHotkeyKey === key;
      const val = vals[key];
      el.textContent = isRec ? "Press keys..." : val || "Not set";
      el.classList.toggle("recording", isRec);
      el.classList.toggle("clashed", !isRec && Boolean(val) && counts[val.toLowerCase()] > 1);
    }
  }

  function formatKeyEventToShortcut(e) {
    const mods = [];
    if (e.ctrlKey) mods.push("Ctrl");
    if (e.altKey) mods.push("Alt");
    if (e.shiftKey) mods.push("Shift");
    if (e.metaKey) mods.push("Win");
    if (mods.length === 0) return null;

    const rawKey = e.key || "";
    if (["Control", "Alt", "Shift", "Meta"].includes(rawKey)) return null;

    let keyName = rawKey.length === 1 ? rawKey.toUpperCase() : rawKey;
    if (rawKey === " ") keyName = "Space";
    if (keyName === "Escape") return "CANCEL";
    return `${mods.join("+")}+${keyName}`;
  }

  window.addEventListener("keydown", (e) => {
    if (!recordingHotkeyKey) return;
    e.preventDefault();
    e.stopPropagation();
    if (e.key === "Escape") {
      recordingHotkeyKey = null;
      if (currentState) renderHotkeysView(currentState.settings || {});
      return;
    }
    const combo = formatKeyEventToShortcut(e);
    if (!combo || combo === "CANCEL") return;
    const targetKey = recordingHotkeyKey;
    recordingHotkeyKey = null;
    saveSettingsPatch({ [targetKey]: combo });
  });

  hkRecordButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const key = btn.dataset.hkRecord;
      recordingHotkeyKey = recordingHotkeyKey === key ? null : key;
      if (currentState) renderHotkeysView(currentState.settings || {});
    });
  });

  hkClearButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      recordingHotkeyKey = null;
      saveSettingsPatch({ [btn.dataset.hkClear]: "" });
    });
  });

  hkResetButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      recordingHotkeyKey = null;
      const k = btn.dataset.hkReset;
      saveSettingsPatch({ [k]: DEFAULT_HOTKEYS[k] || "" });
    });
  });

  btnResetAllHotkeys.addEventListener("click", () => {
    recordingHotkeyKey = null;
    saveSettingsPatch({ ...DEFAULT_HOTKEYS });
  });

  btnThemeSystem.addEventListener("click", async () => {
    applyThemeDom("system");
    if (invoke) {
      const next = await invoke("set_theme_mode", { mode: "system" });
      renderState(next);
    }
  });

  accentDots.forEach((dot) => {
    dot.addEventListener("click", () => {
      const acc = dot.dataset.accent || "cream";
      applyAccentDom(acc);
      saveSettingsPatch({ accent_color: acc });
    });
  });

  toggleNotifyConnected.addEventListener("change", () =>
    saveSettingsPatch({ notify_connected: toggleNotifyConnected.checked }),
  );
  toggleNotifyDisconnected.addEventListener("change", () =>
    saveSettingsPatch({ notify_disconnected: toggleNotifyDisconnected.checked }),
  );
  toggleNotifyErrors.addEventListener("change", () =>
    saveSettingsPatch({ notify_errors: toggleNotifyErrors.checked }),
  );

  // =========================================================
  // v4.4: LIVE ANIMATED RESOURCE GRAPH & CLOCK / WEATHER
  // =========================================================
  let metricsHistory = [];
  let metricsAnimProgress = 1;
  let metricsAnimStartMs = 0;

  function ingestMetrics(usage) {
    if (!usage) return;
    resCpuVal.textContent = `${Number(usage.cpu_pct || 0).toFixed(1)}%`;
    resRamVal.textContent = `${Number(usage.ram_mb || 0).toFixed(1)} MB`;
    if (Array.isArray(usage.history) && usage.history.length > 0) {
      metricsHistory = usage.history.slice(-40);
      metricsAnimProgress = 0;
      metricsAnimStartMs = performance.now();
    }
  }

  function drawResourceGraph(nowTs) {
    if (!resourceCanvas) return;
    const rect = resourceCanvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;

    const dpr = window.devicePixelRatio || 1;
    const w = Math.round(rect.width * dpr);
    const h = Math.round(rect.height * dpr);
    if (resourceCanvas.width !== w || resourceCanvas.height !== h) {
      resourceCanvas.width = w;
      resourceCanvas.height = h;
    }

    const ctx = resourceCanvas.getContext("2d");
    if (!ctx) return;
    ctx.save();
    ctx.scale(dpr, dpr);
    const cw = rect.width;
    const ch = rect.height;
    ctx.clearRect(0, 0, cw, ch);

    const style = getComputedStyle(document.documentElement);
    const accent = style.getPropertyValue("--track-fill").trim() || "#F4EFE6";
    const mutedLine = style.getPropertyValue("--border").trim() || "rgba(244,239,230,0.12)";
    const secInk = style.getPropertyValue("--text-secondary").trim() || "rgba(244,239,230,0.55)";

    // Subtle horizontal guide lines
    ctx.strokeStyle = mutedLine;
    ctx.lineWidth = 1;
    for (const frac of [0.25, 0.5, 0.75]) {
      const y = Math.round(ch * frac) + 0.5;
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(cw, y);
      ctx.stroke();
    }

    if (metricsHistory.length < 2) {
      ctx.restore();
      return;
    }

    // Smooth 60fps slide-in ease over 850ms between 1s samples
    const tRaw = Math.min(1, (nowTs - metricsAnimStartMs) / 850);
    metricsAnimProgress = 1 - Math.pow(1 - tRaw, 3);

    const maxPts = 40;
    const padY = 8;
    const plotH = ch - padY * 2;
    const stepX = cw / (maxPts - 1);
    const shiftX = (1 - metricsAnimProgress) * stepX;

    // Auto-scale CPU (min ceiling 15%) and RAM (gentle headroom)
    const cpuCeiling = Math.max(15, Math.ceil(Math.max(...metricsHistory.map((p) => p.cpu_pct || 0)) * 1.3));
    const ramVals = metricsHistory.map((p) => p.ram_mb || 0);
    const ramMin = Math.max(0, Math.min(...ramVals) - 12);
    const ramMax = Math.max(ramMin + 24, Math.max(...ramVals) + 12);

    function buildPoints(getter, minV, maxV) {
      const pts = [];
      const offset = maxPts - metricsHistory.length;
      for (let i = 0; i < metricsHistory.length; i++) {
        const x = (offset + i) * stepX + shiftX;
        const norm = Math.max(0, Math.min(1, (getter(metricsHistory[i]) - minV) / (maxV - minV)));
        const y = padY + plotH * (1 - norm);
        pts.push({ x, y });
      }
      return pts;
    }

    function strokeSmooth(pts, strokeColor, fillAlpha, lineWidth) {
      if (pts.length < 2) return;
      ctx.beginPath();
      ctx.moveTo(pts[0].x, pts[0].y);
      for (let i = 1; i < pts.length; i++) {
        const prev = pts[i - 1];
        const cur = pts[i];
        const midX = (prev.x + cur.x) / 2;
        ctx.quadraticCurveTo(prev.x, prev.y, midX, (prev.y + cur.y) / 2);
      }
      const last = pts[pts.length - 1];
      ctx.lineTo(last.x, last.y);

      ctx.strokeStyle = strokeColor;
      ctx.lineWidth = lineWidth;
      ctx.lineJoin = "round";
      ctx.lineCap = "round";
      ctx.stroke();

      if (fillAlpha > 0) {
        ctx.lineTo(last.x, ch);
        ctx.lineTo(pts[0].x, ch);
        ctx.closePath();
        const grad = ctx.createLinearGradient(0, padY, 0, ch);
        grad.addColorStop(0, strokeColor);
        grad.addColorStop(1, "transparent");
        ctx.save();
        ctx.globalAlpha = fillAlpha;
        ctx.fillStyle = grad;
        ctx.fill();
        ctx.restore();
      }
    }

    const ramPts = buildPoints((p) => p.ram_mb || 0, ramMin, ramMax);
    const cpuPts = buildPoints((p) => p.cpu_pct || 0, 0, cpuCeiling);

    // Draw subtle RAM curve in background, prominent CPU curve in foreground
    strokeSmooth(ramPts, secInk, 0.08, 1.35);
    strokeSmooth(cpuPts, accent, 0.18, 2.0);
    ctx.restore();
  }

  function animateGraphLoop(ts) {
    drawResourceGraph(ts);
    requestAnimationFrame(animateGraphLoop);
  }
  requestAnimationFrame(animateGraphLoop);

  function formatTemp(tempC, unit) {
    if (tempC == null || Number.isNaN(Number(tempC))) return "--°";
    const val = unit === "f" ? (tempC * 9) / 5 + 32 : tempC;
    return `${Math.round(val)}°${unit === "f" ? "F" : "C"}`;
  }

  function renderLiveClock() {
    if (!clockTimeBig || !clockDateLine) return;
    const s = currentState?.settings || {};
    const use24 = Boolean(s.clock_24h);
    const showSec = s.clock_show_seconds !== false;
    const now = new Date();
    clockTimeBig.textContent = now.toLocaleTimeString([], {
      hour: "2-digit",
      minute: "2-digit",
      second: showSec ? "2-digit" : undefined,
      hour12: !use24,
    });
    clockDateLine.textContent = now.toLocaleDateString([], {
      weekday: "long",
      day: "numeric",
      month: "long",
      year: "numeric",
    });
  }

  function buildWeatherSvg(code, isDay, size = 22) {
    const stroke = 'stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" fill="none"';
    if (code === 0 || code === 1) {
      if (isDay) {
        return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" ${stroke}><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M4.93 19.07l1.41-1.41M17.66 6.34l1.41-1.41"/></svg>`;
      }
      return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" ${stroke}><path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8Z"/></svg>`;
    }
    if (code === 45 || code === 48) {
      return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" ${stroke}><path d="M4 10h16M3 14h18M6 18h12"/></svg>`;
    }
    if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
      return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" ${stroke}><path d="M6 15h11a4 4 0 0 0 .5-7.97A5.5 5.5 0 0 0 6.8 6.4 3.5 3.5 0 0 0 6 15Z"/><path d="M8 19v2M12 19v2M16 19v2"/></svg>`;
    }
    if (code >= 95) {
      return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" ${stroke}><path d="M6 15h11a4 4 0 0 0 .5-7.97A5.5 5.5 0 0 0 6.8 6.4 3.5 3.5 0 0 0 6 15Z"/><path d="M13 15l-2 4h3l-2 4"/></svg>`;
    }
    return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" ${stroke}><path d="M6 17h11a4 4 0 0 0 .5-7.97A5.5 5.5 0 0 0 6.8 8.4 3.5 3.5 0 0 0 6 17Z"/></svg>`;
  }

  function formatHourLabel(hour24, use24h) {
    const h = ((Number(hour24) || 0) % 24 + 24) % 24;
    if (use24h) return `${String(h).padStart(2, "0")}:00`;
    const suffix = h >= 12 ? "PM" : "AM";
    const h12 = h % 12 === 0 ? 12 : h % 12;
    return `${h12} ${suffix}`;
  }

  if (selectNightStart && selectNightEnd) {
    for (let h = 0; h < 24; h++) {
      const label = `${String(h).padStart(2, "0")}:00`;
      const o1 = document.createElement("option");
      o1.value = String(h);
      o1.textContent = label;
      selectNightStart.appendChild(o1);
      const o2 = document.createElement("option");
      o2.value = String(h);
      o2.textContent = label;
      selectNightEnd.appendChild(o2);
    }
  }

  function renderClockSettingsAndWeather(state) {
    if (!toggleClock24h) return;
    const s = state.settings || {};
    const unit = s.weather_unit === "f" ? "f" : "c";
    const face = s.clock_face || "matrix_dot";
    const use24 = Boolean(s.clock_24h);
    toggleClock24h.checked = use24;
    toggleClockSeconds.checked = s.clock_show_seconds !== false;
    clockFaceButtons.forEach((b) => b.classList.toggle("active", b.dataset.clockFace === face));
    const bgMode = s.clock_bg_mode || "weather_sky";
    const bgPreset = s.clock_bg_preset || "amber";
    const cFont = s.clock_font || "sans";
    const cDigit = s.clock_digit_style || "solid";
    const cAccent = s.clock_accent || "auto";
    const bgDim = Number.isFinite(Number(s.clock_bg_dim)) ? Number(s.clock_bg_dim) : 35;
    clockBgButtons.forEach((b) => b.classList.toggle("active", b.dataset.clockBg === bgMode));
    clockPresetButtons.forEach((b) => b.classList.toggle("active", b.dataset.clockPreset === bgPreset));
    clockFontButtons.forEach((b) => b.classList.toggle("active", b.dataset.clockFont === cFont));
    clockDigitButtons.forEach((b) => b.classList.toggle("active", b.dataset.clockDigit === cDigit));
    clockAccentButtons.forEach((b) => b.classList.toggle("active", b.dataset.clockAccent === cAccent));
    if (sliderClockBgDim && document.activeElement !== sliderClockBgDim) {
      sliderClockBgDim.value = String(bgDim);
    }
    if (clockBgDimVal) clockBgDimVal.textContent = `${bgDim}%`;
    if (toggleClockNightRed) toggleClockNightRed.checked = s.clock_night_red !== false;
    const cOp = Number.isFinite(Number(s.clock_opacity)) ? Number(s.clock_opacity) : 100;
    const cWt = Number.isFinite(Number(s.clock_weight)) ? Number(s.clock_weight) : 700;
    if (sliderClockOpacity && document.activeElement !== sliderClockOpacity) sliderClockOpacity.value = String(cOp);
    if (clockOpacityVal) clockOpacityVal.textContent = `${cOp}%`;
    if (sliderClockWeight && document.activeElement !== sliderClockWeight) sliderClockWeight.value = String(cWt);
    if (clockWeightVal) clockWeightVal.textContent = `${cWt}`;
    weatherUnitButtons.forEach((b) => b.classList.toggle("active", b.dataset.weatherUnit === unit));
    if (toggleClockHourly) toggleClockHourly.checked = s.clock_show_hourly !== false;
    if (toggleClockNowPlaying) toggleClockNowPlaying.checked = s.clock_show_now_playing !== false;
    if (toggleClockPixelShift) toggleClockPixelShift.checked = s.clock_pixel_shift !== false;
    if (toggleClockNightDim) {
      const nd = s.clock_night_dim !== false;
      toggleClockNightDim.checked = nd;
      if (nightDimHoursRow) nightDimHoursRow.style.opacity = nd ? "1" : "0.45";
    }
    if (selectNightStart) selectNightStart.value = String(s.clock_night_start_hour ?? 23);
    if (selectNightEnd) selectNightEnd.value = String(s.clock_night_end_hour ?? 7);

    if (document.activeElement !== inputWeatherCity) {
      inputWeatherCity.value = s.weather_city || "";
    }
    renderLiveClock();

    const w = state.weather || {};
    if (w.error) {
      weatherTempBig.textContent = "--°";
      weatherCondition.textContent = w.error;
      weatherCityLabel.textContent = w.city || "Enter a city below";
      weatherFeels.textContent = "--°";
      weatherHiLo.textContent = "--° / --°";
      weatherHumidity.textContent = "--%";
      weatherWind.textContent = "-- km/h";
      if (weatherRain) weatherRain.textContent = "--%";
      if (weatherUv) weatherUv.textContent = "--";
      if (weatherSunrise) weatherSunrise.textContent = "--:--";
      if (weatherSunset) weatherSunset.textContent = "--:--";
      if (weatherUpdatedLabel) weatherUpdatedLabel.textContent = "";
      if (weatherIconWrap) weatherIconWrap.innerHTML = buildWeatherSvg(3, true, 24);
      if (weatherHourlyStrip) weatherHourlyStrip.innerHTML = "";
    } else if (w.updated_at_ms > 0) {
      weatherTempBig.textContent = formatTemp(w.temp_c, unit);
      weatherCondition.textContent = w.condition || "Clear";
      weatherCityLabel.textContent = w.city || "Local";
      weatherFeels.textContent = formatTemp(w.feels_like_c, unit);
      weatherHiLo.textContent = `${formatTemp(w.high_c, unit)} / ${formatTemp(w.low_c, unit)}`;
      weatherHumidity.textContent = `${w.humidity_pct ?? 0}%`;
      weatherWind.textContent = `${Math.round(w.wind_kmh || 0)} km/h`;
      if (weatherRain) weatherRain.textContent = `${w.precip_prob_pct ?? 0}%`;
      if (weatherUv) weatherUv.textContent = `${Number(w.uv_index || 0).toFixed(1)}`;
      if (weatherSunrise) weatherSunrise.textContent = w.sunrise || "--:--";
      if (weatherSunset) weatherSunset.textContent = w.sunset || "--:--";
      if (weatherIconWrap) weatherIconWrap.innerHTML = buildWeatherSvg(w.weather_code ?? 0, w.is_day !== false, 24);
      if (weatherUpdatedLabel) {
        const dt = new Date(w.updated_at_ms);
        weatherUpdatedLabel.textContent = `Updated ${dt.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", hour12: !use24 })}`;
      }
      if (weatherHourlyStrip) {
        const list = Array.isArray(w.hourly) ? w.hourly.slice(0, 6) : [];
        weatherHourlyStrip.innerHTML = list
          .map(
            (h) =>
              `<div class="wh-pill"><span class="wh-time">${formatHourLabel(h.hour, use24)}</span>${buildWeatherSvg(h.weather_code ?? 0, h.is_day !== false, 16)}<span class="wh-temp">${formatTemp(h.temp_c, unit)}</span><span class="wh-rain">${h.precip_prob ?? 0}%</span></div>`,
          )
          .join("");
      }
    }
  }

  if (toggleClock24h) {
    toggleClock24h.addEventListener("change", () =>
      saveSettingsPatch({ clock_24h: toggleClock24h.checked }),
    );
  }
  if (toggleClockSeconds) {
    toggleClockSeconds.addEventListener("change", () =>
      saveSettingsPatch({ clock_show_seconds: toggleClockSeconds.checked }),
    );
  }
  weatherUnitButtons.forEach((btn) => {
    btn.addEventListener("click", () =>
      saveSettingsPatch({ weather_unit: btn.dataset.weatherUnit || "c" }),
    );
  });
  clockFaceButtons.forEach((btn) => {
    btn.addEventListener("click", () =>
      saveSettingsPatch({ clock_face: btn.dataset.clockFace || "matrix_dot" }),
    );
  });
  clockBgButtons.forEach((btn) => {
    btn.addEventListener("click", () =>
      saveSettingsPatch({ clock_bg_mode: btn.dataset.clockBg || "weather_sky" }),
    );
  });
  clockPresetButtons.forEach((btn) => {
    btn.addEventListener("click", () =>
      saveSettingsPatch({ clock_bg_preset: btn.dataset.clockPreset || "amber" }),
    );
  });
  clockFontButtons.forEach((btn) => {
    btn.addEventListener("click", () =>
      saveSettingsPatch({ clock_font: btn.dataset.clockFont || "sans" }),
    );
  });
  clockDigitButtons.forEach((btn) => {
    btn.addEventListener("click", () =>
      saveSettingsPatch({ clock_digit_style: btn.dataset.clockDigit || "solid" }),
    );
  });
  clockAccentButtons.forEach((btn) => {
    btn.addEventListener("click", () =>
      saveSettingsPatch({ clock_accent: btn.dataset.clockAccent || "auto" }),
    );
  });
  if (sliderClockBgDim) {
    sliderClockBgDim.addEventListener("input", () => {
      if (clockBgDimVal) clockBgDimVal.textContent = `${sliderClockBgDim.value}%`;
    });
    sliderClockBgDim.addEventListener("change", () =>
      saveSettingsPatch({ clock_bg_dim: Number(sliderClockBgDim.value) || 35 }),
    );
  }
  if (toggleClockNightRed) {
    toggleClockNightRed.addEventListener("change", () =>
      saveSettingsPatch({ clock_night_red: toggleClockNightRed.checked }),
    );
  }
  if (sliderClockOpacity) {
    sliderClockOpacity.addEventListener("input", () => {
      if (clockOpacityVal) clockOpacityVal.textContent = `${sliderClockOpacity.value}%`;
    });
    sliderClockOpacity.addEventListener("change", () =>
      saveSettingsPatch({ clock_opacity: Number(sliderClockOpacity.value) || 100 }),
    );
  }
  if (sliderClockWeight) {
    sliderClockWeight.addEventListener("input", () => {
      if (clockWeightVal) clockWeightVal.textContent = `${sliderClockWeight.value}`;
    });
    sliderClockWeight.addEventListener("change", () =>
      saveSettingsPatch({ clock_weight: Number(sliderClockWeight.value) || 700 }),
    );
  }
  if (toggleClockHourly) {
    toggleClockHourly.addEventListener("change", () =>
      saveSettingsPatch({ clock_show_hourly: toggleClockHourly.checked }),
    );
  }
  if (toggleClockNowPlaying) {
    toggleClockNowPlaying.addEventListener("change", () =>
      saveSettingsPatch({ clock_show_now_playing: toggleClockNowPlaying.checked }),
    );
  }
  if (toggleClockPixelShift) {
    toggleClockPixelShift.addEventListener("change", () =>
      saveSettingsPatch({ clock_pixel_shift: toggleClockPixelShift.checked }),
    );
  }
  if (toggleClockNightDim) {
    toggleClockNightDim.addEventListener("change", () =>
      saveSettingsPatch({ clock_night_dim: toggleClockNightDim.checked }),
    );
  }
  if (selectNightStart) {
    selectNightStart.addEventListener("change", () =>
      saveSettingsPatch({ clock_night_start_hour: Number(selectNightStart.value) || 23 }),
    );
  }
  if (selectNightEnd) {
    selectNightEnd.addEventListener("change", () =>
      saveSettingsPatch({ clock_night_end_hour: Number(selectNightEnd.value) || 7 }),
    );
  }
  if (btnSaveWeatherCity) {
    btnSaveWeatherCity.addEventListener("click", () =>
      saveSettingsPatch({ weather_city: inputWeatherCity.value.trim() }),
    );
  }
  if (btnRefreshWeather) {
    btnRefreshWeather.addEventListener("click", async () => {
      if (!invoke) return;
      btnRefreshWeather.textContent = "Refreshing...";
      try {
        const next = await invoke("refresh_weather");
        renderState(next);
      } finally {
        btnRefreshWeather.textContent = "Refresh Weather";
      }
    });
  }

  // Smooth local ticks
  setInterval(() => {
    if (currentState?.playback?.state === "playing" && !isDraggingScrub) {
      renderScrubber();
    }
    if (pairExpiresAtMs > 0) {
      renderPairingCountdown();
    }
    if (sleepEndsAtMs > 0) {
      renderSleepTimerPill();
    }
    renderLiveClock();
  }, 250);

  // Sidebar footer quick actions & GitHub Release Update Checker
  const btnSidebarVersion = document.getElementById("btnSidebarVersion");
  const sidebarUpdateDot = document.getElementById("sidebarUpdateDot");
  const sidebarVerText = document.getElementById("sidebarVerText");
  const btnSidebarUpdate = document.getElementById("btnSidebarUpdate");
  const btnSidebarExit = document.getElementById("btnSidebarExit");
  const btnCheckUpdate = document.getElementById("btnCheckUpdate");
  const btnInstallUpdate = document.getElementById("btnInstallUpdate");
  const btnOpenRelease = document.getElementById("btnOpenRelease");
  const updateStatusText = document.getElementById("updateStatusText");
  const updateVersionPill = document.getElementById("updateVersionPill");
  const updateNotesBox = document.getElementById("updateNotesBox");
  const updateProgressWrap = document.getElementById("updateProgressWrap");
  const updateProgressFill = document.getElementById("updateProgressFill");
  const updateProgressLabel = document.getElementById("updateProgressLabel");
  const updateProgressPct = document.getElementById("updateProgressPct");
  let latestReleaseUrl = "";
  let latestDownloadUrl = "";
  let latestVersionStr = "";

  if (btnSidebarVersion) {
    btnSidebarVersion.addEventListener("click", () => {
      navigateTo("settings");
      switchSettingsTab("updates");
    });
  }

  if (btnSidebarUpdate) {
    btnSidebarUpdate.addEventListener("click", async () => {
      btnSidebarUpdate.classList.add("spinning");
      try {
        await runUpdateCheck(false, true);
      } finally {
        btnSidebarUpdate.classList.remove("spinning");
      }
    });
  }

  if (btnSidebarExit) {
    btnSidebarExit.addEventListener("click", () => {
      openConfirmModal(
        "Exit Solenne?",
        "This will close Solenne completely, including the background tray daemon and phone sync.",
        () => {
          if (invoke) invoke("quit_app").catch(() => {});
        },
      );
    });
  }

  async function runUpdateCheck(silent = false, notifyToast = false) {
    if (!invoke) return;
    if (!silent && btnCheckUpdate) {
      btnCheckUpdate.disabled = true;
      btnCheckUpdate.textContent = "Checking...";
    }
    if (!silent && updateStatusText) {
      updateStatusText.textContent = "Checking GitHub Releases (omkarnub/Solenne)...";
    }
    try {
      const info = await invoke("check_pc_update");
      if (sidebarVerText && info?.current_version) {
        sidebarVerText.textContent = `v${info.current_version}`;
      }
      if (updateVersionPill && info?.current_version) {
        updateVersionPill.textContent = info.update_available
          ? `v${info.current_version} → v${info.latest_version}`
          : `v${info.current_version}`;
      }
      if (sidebarUpdateDot) {
        sidebarUpdateDot.classList.toggle("hidden", !info?.update_available);
      }
      if (info?.update_available) {
        latestReleaseUrl = info.release_url || "https://github.com/omkarnub/Solenne/releases";
        latestDownloadUrl = info.download_url || "";
        latestVersionStr = info.latest_version || "";
        if (updateStatusText) {
          updateStatusText.textContent = `Update available: v${info.latest_version}`;
        }
        if (notifyToast) {
          showAppToast(`Update available: v${info.latest_version}`);
        }
        if (btnInstallUpdate) {
          btnInstallUpdate.classList.toggle("hidden", !latestDownloadUrl);
        }
        if (btnOpenRelease) btnOpenRelease.classList.remove("hidden");
        if (updateNotesBox && info.release_notes) {
          updateNotesBox.textContent = info.release_notes;
          updateNotesBox.classList.remove("hidden");
        }
      } else {
        latestDownloadUrl = "";
        latestVersionStr = "";
        if (updateStatusText) {
          updateStatusText.textContent = `You're up to date (v${info?.current_version || "1.0.0"}).`;
        }
        if (notifyToast) {
          showAppToast(`Up to date · v${info?.current_version || "1.0.0"}`);
        }
        if (btnInstallUpdate) btnInstallUpdate.classList.add("hidden");
        if (btnOpenRelease) btnOpenRelease.classList.add("hidden");
        if (updateNotesBox) updateNotesBox.classList.add("hidden");
      }
    } catch (err) {
      if (!silent && updateStatusText) {
        updateStatusText.textContent = `Could not check for updates (${err})`;
      }
      if (notifyToast) {
        showAppToast("Could not reach GitHub Releases");
      }
    } finally {
      if (!silent && btnCheckUpdate) {
        btnCheckUpdate.disabled = false;
        btnCheckUpdate.textContent = "Check for Updates";
      }
    }
  }

  if (btnCheckUpdate) {
    btnCheckUpdate.addEventListener("click", () => runUpdateCheck(false));
  }
  if (btnInstallUpdate) {
    btnInstallUpdate.addEventListener("click", async () => {
      if (!invoke || !latestDownloadUrl) return;
      btnInstallUpdate.disabled = true;
      btnInstallUpdate.textContent = "Downloading...";
      if (updateProgressWrap) updateProgressWrap.classList.remove("hidden");
      if (updateProgressFill) updateProgressFill.style.width = "0%";
      if (updateProgressPct) updateProgressPct.textContent = "0%";
      if (updateProgressLabel) updateProgressLabel.textContent = `Downloading Solenne v${latestVersionStr}...`;
      try {
        await invoke("download_and_install_pc_update", {
          downloadUrl: latestDownloadUrl,
          version: latestVersionStr || "latest",
        });
        if (updateProgressLabel) updateProgressLabel.textContent = "Launching installer...";
        showAppToast("Launching installer...");
      } catch (err) {
        btnInstallUpdate.disabled = false;
        btnInstallUpdate.textContent = "Download & Install";
        if (updateProgressLabel) updateProgressLabel.textContent = `Install failed: ${err}`;
        showAppToast("Update download failed");
      }
    });
  }

  if (window.__TAURI__?.event?.listen) {
    window.__TAURI__.event.listen("update_download_progress", (ev) => {
      const p = ev?.payload;
      if (!p) return;
      const pct = Math.max(0, Math.min(100, Number(p.percent || 0)));
      if (updateProgressWrap) updateProgressWrap.classList.remove("hidden");
      if (updateProgressFill) updateProgressFill.style.width = `${pct}%`;
      if (updateProgressPct) updateProgressPct.textContent = `${pct}%`;
      if (updateProgressLabel && p.total > 0) {
        const mbDone = (p.downloaded / (1024 * 1024)).toFixed(1);
        const mbTot = (p.total / (1024 * 1024)).toFixed(1);
        updateProgressLabel.textContent = `Downloading v${latestVersionStr} (${mbDone} / ${mbTot} MB)`;
      }
    });
  }

  if (btnOpenRelease) {
    btnOpenRelease.addEventListener("click", () => {
      if (invoke && latestReleaseUrl) {
        invoke("open_external_url", { url: latestReleaseUrl }).catch(() => {});
      }
    });
  }

  // Boot
  async function init() {
    if (!invoke) return;
    if (listen) {
      await listen("solenne://state", (evt) => renderState(evt.payload));
      await listen("solenne://navigate", (evt) => {
        if (typeof evt.payload === "string") navigateTo(evt.payload);
      });
      await listen("solenne://toast", (evt) => {
        if (typeof evt.payload === "string") showAppToast(evt.payload);
      });
      await listen("solenne://metrics", (evt) => {
        if (evt.payload) ingestMetrics(evt.payload);
      });
    }
    const initial = await invoke("get_ui_state");
    renderState(initial);
  }

  init().catch((err) => console.error("Solenne init failed:", err));
})();

// On-demand Face Studio window launcher (spawns window on click; destroys on close)
document.getElementById("btnOpenFaceStudio")?.addEventListener("click", () => {
  window.__TAURI__?.core?.invoke("open_face_studio").catch((err) => {
    console.error("[Solenne] Failed to open Face Studio:", err);
  });
});

// ── Faces Preset Gallery (replaces old Clock & Weather tab) ──
(() => {
  const grid = document.getElementById("facesPresetGrid");
  const searchEl = document.getElementById("facesSearchInput");
  const countEl = document.getElementById("facesCountLabel");
  const openBtn = document.getElementById("btnFacesOpenStudio");
  const selAllBtn = document.getElementById("btnFacesSelectAll");
  const clearSelBtn = document.getElementById("btnFacesClearSel");
  const selCountEl = document.getElementById("facesSelectedLabel");
  const pushBtn = document.getElementById("btnPushFacesDeck");
  if (!grid) return;

  let allPresets = [];
  const selectedIds = new Set();
  const CYCLE_24H_KEYWORDS = [
    "castle valley", "cozy winter room", "minecraft meadow", "pixel kitchen",
    "sakura dusk alley", "sakura river bridge", "sunlit balcony",
    "spirited away train", "yanagibashi canal", "shiganshina", "24h", "24_hour"
  ];

  function openIdb() {
    return new Promise((resolve) => {
      if (typeof indexedDB === "undefined") { resolve(null); return; }
      const req = indexedDB.open("solenne_face_maker_db", 1);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains("presets")) db.createObjectStore("presets", { keyPath: "id" });
        if (!db.objectStoreNames.contains("meta")) db.createObjectStore("meta", { keyPath: "key" });
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    });
  }

  async function readIdbPresets() {
    const db = await openIdb();
    if (!db) return [];
    return new Promise((resolve) => {
      try {
        const tx = db.transaction("presets", "readonly");
        const req = tx.objectStore("presets").getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => resolve([]);
      } catch (_) {
        resolve([]);
      }
    });
  }

  function badgeFor(p) {
    const hay = `${p.name || ""} ${p.background?.displayName || ""} ${p.background?.entryFile || ""}`.toLowerCase();
    if (hay.includes("weather")) return "Weather";
    if (hay.includes("ink ridges") || hay.includes("ink_ridges")) return "Random";
    if (CYCLE_24H_KEYWORDS.some((k) => hay.includes(k))) return "24h Cycle";
    if (p.custom || String(p.id || "").startsWith("wz_")) return "Custom";
    return "";
  }

  function updateSelLabel() {
    if (selCountEl) selCountEl.textContent = `${selectedIds.size} selected`;
    if (pushBtn) pushBtn.disabled = selectedIds.size === 0;
  }

  async function readDeletedDefaultIds() {
    const db = await openIdb();
    if (!db) return new Set();
    return new Promise((resolve) => {
      try {
        const tx = db.transaction("meta", "readonly");
        const req = tx.objectStore("meta").get("deletedDefaultIds");
        req.onsuccess = () => resolve(new Set((req.result && req.result.value) || []));
        req.onerror = () => resolve(new Set());
      } catch (_) {
        resolve(new Set());
      }
    });
  }

  function render() {
    const q = (searchEl?.value || "").trim().toLowerCase();
    const list = q
      ? allPresets.filter((p) => {
          const hay = `${p.name || ""} ${p.background?.displayName || ""} ${badgeFor(p)}`.toLowerCase();
          return hay.includes(q);
        })
      : allPresets;

    if (countEl) {
      countEl.textContent = `${list.length} preset${list.length === 1 ? "" : "s"}`;
    }
    updateSelLabel();
    grid.innerHTML = "";
    if (!list.length) {
      const empty = document.createElement("div");
      empty.className = "faces-empty";
      empty.textContent = q ? "No matching presets found." : "No presets saved yet. Open Face Studio to create one.";
      grid.appendChild(empty);
      return;
    }

    for (const p of list) {
      const isSel = selectedIds.has(p.id);
      const card = document.createElement("button");
      card.type = "button";
      card.className = `face-card${isSel ? " selected" : ""}`;
      card.dataset.id = p.id;
      const badge = badgeFor(p);
      const layers = (p.layouts?.portrait?.layers || []).length;

      const isCustom = !!(p.custom || String(p.id || "").startsWith("wz_"));
      const wrap = document.createElement("div");
      wrap.className = "face-thumb-wrap";
      const chk = document.createElement("span");
      chk.className = "face-check";
      chk.textContent = "On";
      wrap.appendChild(chk);
      if (isCustom) {
        const delBtn = document.createElement("span");
        delBtn.className = "face-del-btn";
        delBtn.title = "Delete custom face";
        delBtn.textContent = "×";
        delBtn.addEventListener("click", async (ev) => {
          ev.stopPropagation();
          try {
            await window.__TAURI__?.core?.invoke("delete_custom_face", { id: p.id });
            selectedIds.delete(p.id);
            allPresets = allPresets.filter((x) => x.id !== p.id);
            render();
          } catch (err) {
            console.error("[Solenne] Failed to delete custom face:", err);
          }
        });
        wrap.appendChild(delBtn);
      }
      if (p.thumbnailDataUrl) {
        const img = document.createElement("img");
        img.className = "face-thumb";
        img.src = p.thumbnailDataUrl;
        img.alt = "";
        img.loading = "lazy";
        wrap.appendChild(img);
      } else {
        const emptyThumb = document.createElement("div");
        emptyThumb.className = "face-thumb";
        wrap.appendChild(emptyThumb);
      }
      if (badge) {
        const bSpan = document.createElement("span");
        bSpan.className = "face-badge";
        bSpan.textContent = badge;
        wrap.appendChild(bSpan);
      }

      const meta = document.createElement("div");
      meta.className = "face-meta";
      const nameDiv = document.createElement("div");
      nameDiv.className = "face-name";
      nameDiv.textContent = p.name || "Untitled Face";
      const subDiv = document.createElement("div");
      subDiv.className = "face-sub";
      subDiv.textContent = `${layers} layer${layers === 1 ? "" : "s"}`;
      meta.append(nameDiv, subDiv);

      card.append(wrap, meta);
      card.addEventListener("click", () => {
        if (selectedIds.has(p.id)) selectedIds.delete(p.id);
        else selectedIds.add(p.id);
        card.classList.toggle("selected", selectedIds.has(p.id));
        updateSelLabel();
      });
      grid.appendChild(card);
    }
  }

  async function loadFacesGallery() {
    const map = new Map();
    const deletedIds = await readDeletedDefaultIds();
    try {
      const res = await fetch("face-studio/presets/default_presets.json");
      if (res.ok) {
        const defs = await res.json();
        if (Array.isArray(defs)) defs.forEach((p) => { if (p?.id && !deletedIds.has(p.id)) map.set(p.id, p); });
      }
    } catch (_) {}
    const userSaved = await readIdbPresets();
    userSaved.forEach((p) => { if (p?.id) map.set(p.id, p); });
    try {
      const rawCustom = await window.__TAURI__?.core?.invoke("list_custom_faces_meta");
      if (rawCustom) {
        const diskCustom = JSON.parse(rawCustom);
        if (Array.isArray(diskCustom)) {
          diskCustom.forEach((p) => { if (p?.id) map.set(p.id, p); });
        }
      }
    } catch (_) {}
    allPresets = Array.from(map.values()).sort((a, b) => {
      const aCust = a.custom || String(a.id || "").startsWith("wz_") ? 0 : 1;
      const bCust = b.custom || String(b.id || "").startsWith("wz_") ? 0 : 1;
      if (aCust !== bCust) return aCust - bCust;
      return (a.name || "").localeCompare(b.name || "");
    });
    render();
  }

  selAllBtn?.addEventListener("click", () => {
    allPresets.forEach((p) => selectedIds.add(p.id));
    render();
  });
  clearSelBtn?.addEventListener("click", () => {
    selectedIds.clear();
    render();
  });
  const pushWrap = document.getElementById("facesPushProgress");
  const pushStatus = document.getElementById("facesPushStatus");
  const pushPct = document.getElementById("facesPushPct");
  const pushFill = document.getElementById("facesPushFill");
  let pushHideTimer = null;

  function setPushProgress(pct, label, visible = true) {
    if (!pushWrap) return;
    if (pushHideTimer) { clearTimeout(pushHideTimer); pushHideTimer = null; }
    pushWrap.hidden = !visible;
    const clamped = Math.max(0, Math.min(100, Math.round(pct)));
    if (pushFill) pushFill.style.width = `${clamped}%`;
    if (pushPct) pushPct.textContent = `${clamped}%`;
    if (pushStatus && label) pushStatus.textContent = label;
  }

  if (window.__TAURI__?.event?.listen) {
    window.__TAURI__.event.listen("faces-push-progress", (ev) => {
      const p = ev.payload || {};
      const label = p.stage || (p.total > 0 ? `Sending ${p.current} / ${p.total}…` : "Pushing…");
      setPushProgress(p.pct ?? 0, label, true);
    }).catch(() => {});
    window.__TAURI__.event.listen("custom-faces-updated", () => {
      loadFacesGallery();
    }).catch(() => {});
  }
  window.addEventListener("focus", () => {
    const clockView = document.getElementById("view-clock");
    if (clockView && !clockView.hidden && clockView.classList.contains("active")) {
      loadFacesGallery();
    }
  });

  pushBtn?.addEventListener("click", async () => {
    // Hydrate full payloads only for selected _metaOnly custom faces right before pushing
    const selectedRaw = allPresets.filter((p) => selectedIds.has(p.id));
    if (!selectedRaw.length) return;
    const metaOnlyIds = selectedRaw.filter((p) => p._metaOnly).map((p) => p.id);
    const fullById = new Map();
    if (metaOnlyIds.length && window.__TAURI__?.core?.invoke) {
      try {
        const rawFull = await window.__TAURI__.core.invoke("get_custom_faces_by_ids", { ids: metaOnlyIds });
        const parsed = JSON.parse(rawFull || "[]");
        if (Array.isArray(parsed)) parsed.forEach((f) => { if (f?.id) fullById.set(f.id, f); });
      } catch (_) {}
    }
    // Strip unused base64 thumbnails before sending to phone (9.2 MB -> ~350 KB: instant, zero crash/hang!)
    const chosen = selectedRaw.map((p) => {
      const full = fullById.get(p.id) || p;
      const { thumbnailDataUrl, thumbnailLandscapeDataUrl, _metaOnly, ...slim } = full;
      return {
        ...slim,
        id: full.id,
        name: full.name || "Untitled Face",
        badge: badgeFor(full),
        backgroundFile: full.background?.entryFile || full.background?.entryPath || "",
      };
    });
    if (!chosen.length) return;
    pushBtn.textContent = "Pushing...";
    pushBtn.disabled = true;
    setPushProgress(8, `Preparing ${chosen.length} face(s)…`, true);
    try {
      const payload = JSON.stringify(chosen);
      setPushProgress(22, `Sending ${chosen.length} face(s) to phone…`, true);
      const n = await window.__TAURI__?.core?.invoke("push_faces_to_phone", {
        facesJson: payload
      });
      const doneMsg = n > 0 ? `Pushed ${chosen.length} face(s) to ${n} phone(s)` : `Saved ${chosen.length} face(s) for reconnect`;
      setPushProgress(100, doneMsg, true);
      pushBtn.textContent = n > 0 ? `Pushed to ${n} phone(s)` : "Saved for Phone";
      pushHideTimer = setTimeout(() => { setPushProgress(0, "", false); }, 2400);
      setTimeout(() => { pushBtn.textContent = "Push to Phone"; updateSelLabel(); }, 2200);
    } catch (err) {
      console.error("[Solenne] Failed to push faces:", err);
      setPushProgress(0, "Push failed — check phone connection", true);
      pushBtn.textContent = "Push Failed";
      pushHideTimer = setTimeout(() => { setPushProgress(0, "", false); }, 3000);
      setTimeout(() => { pushBtn.textContent = "Push to Phone"; updateSelLabel(); }, 2200);
    }
  });

  searchEl?.addEventListener("input", render);
  openBtn?.addEventListener("click", () => {
    window.__TAURI__?.core?.invoke("open_face_studio").catch(() => {});
  });
  document.querySelector('.nav-item[data-nav="clock"]')?.addEventListener("click", loadFacesGallery);

  loadFacesGallery();
})();
