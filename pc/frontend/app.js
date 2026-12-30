function isSafeImageDataUrl(url) {
  if (typeof url !== "string" || !url) return false;
  return /^data:image\/(png|jpeg|jpg|webp|gif|bmp);base64,[A-Za-z0-9+/=]+$/.test(url.trim());
}

(() => {
  const tauri = window.__TAURI__;
  const invoke = tauri?.core?.invoke;
  const listen = tauri?.event?.listen;

  async function safeInvoke(cmd, args) {
    if (!invoke) return undefined;
    try {
      return await invoke(cmd, args);
    } catch (err) {
      console.error(`[Solenne] invoke(${cmd}) failed:`, err);
      return undefined;
    }
  }

  // Navigation & Theme refs
  const navButtons = document.querySelectorAll("[data-nav]");
  const views = document.querySelectorAll(".view");
  const themeCards = document.querySelectorAll("[data-theme-card]");
  const homeProfileSegmented = document.getElementById("homeProfileSegmented");
  const settingsTabBtns = document.querySelectorAll("[data-settings-tab]");
  const sidebarSettingsSubmenu = document.getElementById("sidebarSettingsSubmenu");
  const sidebarSettingsTabBtns = document.querySelectorAll("[data-sidebar-settings-tab]");
  const settingsPanels = document.querySelectorAll(".settings-panel");

  // Confirmation modal refs (shared by Exit Solenne?)
  const confirmModal = document.getElementById("confirmModal");
  const confirmModalTitle = document.getElementById("confirmModalTitle");
  const confirmModalBody = document.getElementById("confirmModalBody");
  const btnModalCancel = document.getElementById("btnModalCancel");
  const btnModalConfirm = document.getElementById("btnModalConfirm");

  // Titlebar refs
  const tbConnPill = document.getElementById("tbConnPill");
  const tbConnText = document.getElementById("tbConnText");
  const btnMinimize = document.getElementById("btnMinimize");
  const btnMaximize = document.getElementById("btnMaximize");
  const btnClose = document.getElementById("btnClose");

  // Resource Graph refs
  const resCpuVal = document.getElementById("resCpuVal");
  const resRamVal = document.getElementById("resRamVal");
  const resourceCanvas = document.getElementById("resourceCanvas");

  // Home refs
  const btnCopyIp = document.getElementById("btnCopyIp");
  const pcAddress = document.getElementById("pcAddress");
  const homePhoneName = document.getElementById("homePhoneName");
  const homeConnBadge = document.getElementById("homeConnBadge");
  const homePhoneIp = document.getElementById("homePhoneIp");
  const homePhoneBattery = document.getElementById("homePhoneBattery");
  const btnHomePause = document.getElementById("btnHomePause");
  const btnHomePair = document.getElementById("btnHomePair");
  const btnHomeReconnect = document.getElementById("btnHomeReconnect");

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

  // Home status strip refs
  const btnHomeLyrics = document.getElementById("btnHomeLyrics");
  const homeLyricsVal = document.getElementById("homeLyricsVal");
  const btnHomeSleep = document.getElementById("btnHomeSleep");
  const homeSleepVal = document.getElementById("homeSleepVal");

  // Devices refs
  const devicesPcAddr = document.getElementById("devicesPcAddr");
  const pairedCountPill = document.getElementById("pairedCountPill");
  const pairedEmpty = document.getElementById("pairedEmpty");
  const pairedList = document.getElementById("pairedList");
  const usbStatusPill = document.getElementById("usbStatusPill");
  const btnBridgeUsb = document.getElementById("btnBridgeUsb");
  const toggleUsbBridge = document.getElementById("toggleUsbBridge");
  const selectOnConnect = document.getElementById("selectOnConnect");
  const selectOnDisconnect = document.getElementById("selectOnDisconnect");

  // Music & Audio refs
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

  // Appearance refs
  const glassTintCard = document.getElementById("glassTintCard");
  const glassTintSlider = document.getElementById("glassTintSlider");
  const glassTintPct = document.getElementById("glassTintPct");
  const btnThemeSystem = document.getElementById("btnThemeSystem");

  // Global Hotkeys refs
  const btnResetAllHotkeys = document.getElementById("btnResetAllHotkeys");
  const shortcutClashBanner = document.getElementById("shortcutClashBanner");
  const hotkeyWarningBanner = document.getElementById("hotkeyWarningBanner");
  const serverErrorBanner = document.getElementById("serverErrorBanner");
  const serverErrorText = document.getElementById("serverErrorText");
  const hkValOpen = document.getElementById("hkValOpen");
  const hkValPair = document.getElementById("hkValPair");
  const hkValPause = document.getElementById("hkValPause");
  const hkRecordButtons = document.querySelectorAll("[data-hk-record]");
  const hkClearButtons = document.querySelectorAll("[data-hk-clear]");
  const hkResetButtons = document.querySelectorAll("[data-hk-reset]");

  // Notifications, Privacy & Toast refs
  const toggleNotifyConnected = document.getElementById("toggleNotifyConnected");
  const toggleNotifyDisconnected = document.getElementById("toggleNotifyDisconnected");
  const toggleNotifyErrors = document.getElementById("toggleNotifyErrors");
  const toggleClipboardSync = document.getElementById("toggleClipboardSync");
  const appToast = document.getElementById("appToast");

  // Settings & Diagnostics refs
  const toggleAutostart = document.getElementById("toggleAutostart");
  const toggleCloseToTray = document.getElementById("toggleCloseToTray");
  const settingsPortPill = document.getElementById("settingsPortPill");
  const inputAdbPath = document.getElementById("inputAdbPath");
  const btnSaveAdb = document.getElementById("btnSaveAdb");
  const btnTestAdb = document.getElementById("btnTestAdb");
  const settingsAdbStatus = document.getElementById("settingsAdbStatus");
  const firewallStatusText = document.getElementById("firewallStatusText");
  const btnAllowFirewall = document.getElementById("btnAllowFirewall");
  const btnCheckFirewall = document.getElementById("btnCheckFirewall");
  const backupFeedback = document.getElementById("backupFeedback");
  const btnExportSettings = document.getElementById("btnExportSettings");
  const btnToggleImport = document.getElementById("btnToggleImport");
  const btnResetSettings = document.getElementById("btnResetSettings");
  const importBox = document.getElementById("importBox");
  const importTextarea = document.getElementById("importTextarea");
  const btnApplyImport = document.getElementById("btnApplyImport");
  const btnCancelImport = document.getElementById("btnCancelImport");

  // Logs refs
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
  let sleepEndsAtMs = 0;
  let lastArtUrl = null;
  let activeLogFilter = "all";
  let backupFeedbackTimer = null;
  let pendingModalAction = null;
  let recordingHotkeyKey = null;
  let appToastTimer = null;
  let metricsHistory = [];
  let metricsAnimStartMs = 0;
  let graphRafId = 0;

  const DEFAULT_HOTKEYS = {
    hotkey_open: "Ctrl+Alt+S",
    hotkey_pair: "Ctrl+Alt+P",
    hotkey_pause: "Ctrl+Alt+M",
  };

  function isHomeActive() {
    return document.getElementById("view-home")?.classList.contains("active") ?? false;
  }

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
      } else {
        const currentTab =
          document.querySelector(".settings-segmented .seg-btn.active")?.dataset?.settingsTab ||
          "appearance";
        sidebarSettingsTabBtns.forEach((b) =>
          b.classList.toggle("active", b.dataset.sidebarSettingsTab === currentTab),
        );
      }
    }
    if (targetView === "home") {
      scheduleGraphFrame();
      updateDockSvgClock();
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
    const t = Math.max(0, Math.min(100, Number(tint ?? 35)));
    // Balanced smoked Windows 11 glass: crisp readability over both bright and dark wallpapers
    const shellAlpha = (0.10 + (t / 100) * 0.38).toFixed(3);
    const sideAlpha = (0.18 + (t / 100) * 0.34).toFixed(3);
    const cardAlpha = (0.28 + (t / 100) * 0.44).toFixed(3);
    const recAlpha = (0.22 + (t / 100) * 0.36).toFixed(3);
    document.documentElement.style.setProperty("--glass-alpha", shellAlpha);
    document.documentElement.style.setProperty("--glass-sidebar-alpha", sideAlpha);
    document.documentElement.style.setProperty("--glass-card-alpha", cardAlpha);
    document.documentElement.style.setProperty("--glass-recessed-alpha", recAlpha);
    if (!isDraggingTint && glassTintSlider) {
      glassTintSlider.value = String(t);
    }
    if (glassTintPct) {
      glassTintPct.textContent = `${t}%`;
    }
    if (glassTintSlider) {
      const style = getComputedStyle(document.documentElement);
      const fill = style.getPropertyValue("--track-fill").trim() || "#F2F0EC";
      const bg = style.getPropertyValue("--track-bg").trim() || "#3E3E3E";
      glassTintSlider.style.background = `linear-gradient(to right, ${fill} 0%, ${fill} ${t}%, ${bg} ${t}%, ${bg} 100%)`;
    }
  }

  function resolveEffectiveTheme(mode) {
    if (mode === "system") {
      const prefersLight =
        window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches;
      return prefersLight ? "creamy_white" : "greyish_black";
    }
    return ["blurred_glass", "greyish_black", "creamy_white"].includes(mode)
      ? mode
      : "blurred_glass";
  }

  function applyThemeDom(mode, glassTint) {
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
    applyGlassTintDom(glassTint ?? currentState?.settings?.glass_tint ?? 35);
    if (currentState) {
      updateVolumeFill(currentState.volume, currentState.muted);
    }
    if (isHomeActive()) scheduleGraphFrame();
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
    if (!volSlider) return;
    const val = muted ? 0 : Math.max(0, Math.min(100, Number(pct) || 0));
    const style = getComputedStyle(document.documentElement);
    const fill = style.getPropertyValue("--track-fill").trim() || "#F2F0EC";
    const bg = style.getPropertyValue("--track-bg").trim() || "#3E3E3E";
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
    if (!scrubFill || !scrubThumb || !timePos || !timeDur) return;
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

  function renderSleepTimerPill() {
    if (!btnHomeSleep || !homeSleepVal) return;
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

  function updateDockSvgClock() {
    const dockSvgTime = document.getElementById("dockSvgTime");
    if (!dockSvgTime) return;
    const now = new Date();
    const hh = String(now.getHours()).padStart(2, "0");
    const mm = String(now.getMinutes()).padStart(2, "0");
    const text = `${hh}:${mm}`;
    if (dockSvgTime.textContent !== text) {
      dockSvgTime.textContent = text;
    }
  }

  function renderAppMixer(state) {
    if (!mixerCountPill || !mixerEmpty || !mixerList) return;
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

      slider.addEventListener("pointerdown", () => {
        activeMixerDragId = app.id;
      });
      const endMixerDrag = () => {
        activeMixerDragId = null;
      };
      slider.addEventListener("pointerup", endMixerDrag);
      slider.addEventListener("pointercancel", endMixerDrag);
      slider.addEventListener("lostpointercapture", endMixerDrag);
      slider.addEventListener("input", () => {
        const v = Number(slider.value);
        pctEl.textContent = `${v}%`;
        slider.style.background = `linear-gradient(to right, var(--track-fill) 0%, var(--track-fill) ${v}%, var(--track-bg) ${v}%, var(--track-bg) 100%)`;
        clearTimeout(mixerDebounces.get(app.id));
        mixerDebounces.set(
          app.id,
          setTimeout(() => safeInvoke("set_app_volume", { id: app.id, pct: v }), 35),
        );
      });
      slider.addEventListener("change", () => {
        activeMixerDragId = null;
        safeInvoke("set_app_volume", { id: app.id, pct: Number(slider.value) });
      });

      row.appendChild(muteBtn);
      row.appendChild(nameEl);
      row.appendChild(slider);
      row.appendChild(pctEl);
      mixerList.appendChild(row);
    }
  }

  function renderLogsList(logs) {
    if (!logsList) return;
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

  let modalHideTimer = null;
  let toastHideTimer = null;

  function openConfirmModal(title, body, onConfirm) {
    if (!confirmModal || !confirmModalTitle || !confirmModalBody) return;
    clearTimeout(modalHideTimer);
    confirmModalTitle.textContent = title;
    confirmModalBody.textContent = body;
    pendingModalAction = onConfirm;
    confirmModal.classList.remove("hidden");
    requestAnimationFrame(() => confirmModal.classList.add("is-open"));
  }

  function closeConfirmModal() {
    pendingModalAction = null;
    if (!confirmModal) return;
    confirmModal.classList.remove("is-open");
    clearTimeout(modalHideTimer);
    modalHideTimer = setTimeout(() => {
      if (!confirmModal.classList.contains("is-open")) {
        confirmModal.classList.add("hidden");
      }
    }, 210);
  }

  let lastApprovalSignature = "";

  function renderPendingApprovals(state) {
    const pairList = Array.isArray(state?.pending_pair_approvals)
      ? state.pending_pair_approvals
      : [];
    const deckPending = state?.pending_deck_confirm || null;
    const hasAny = pairList.length > 0 || Boolean(deckPending);

    let host = document.getElementById("solenneApprovalOverlay");
    if (!hasAny) {
      lastApprovalSignature = "";
      host?.remove();
      return;
    }

    const sig = JSON.stringify({
      p: pairList.map((x) => [x.pending_id, x.device_name, x.sas]),
      d: deckPending ? [deckPending.approval_id, deckPending.button_name] : null,
    });
    if (host && sig === lastApprovalSignature) return;
    lastApprovalSignature = sig;

    if (!host) {
      host = document.createElement("div");
      host.id = "solenneApprovalOverlay";
      host.className = "solenne-approval-backdrop";
      host.setAttribute("role", "dialog");
      host.setAttribute("aria-modal", "true");
      document.body.appendChild(host);
    }
    host.textContent = "";

    const stack = document.createElement("div");
    stack.className = "solenne-approval-stack";

    for (const p of pairList) {
      const card = document.createElement("div");
      card.className = "solenne-approval-card";

      const eyebrow = document.createElement("div");
      eyebrow.className = "solenne-approval-eyebrow";
      eyebrow.textContent = "PAIRING REQUEST";

      const title = document.createElement("div");
      title.className = "solenne-approval-title";
      title.textContent = p.device_name || "Android Device";

      const sub = document.createElement("div");
      sub.className = "solenne-approval-sub";
      sub.textContent = "Confirm this code matches your phone";

      const sas = document.createElement("div");
      sas.className = "solenne-approval-sas";
      sas.textContent = p.sas || "";

      const row = document.createElement("div");
      row.className = "solenne-approval-actions";

      const rejectBtn = document.createElement("button");
      rejectBtn.type = "button";
      rejectBtn.className = "secondary-btn";
      rejectBtn.textContent = "Decline";

      const approveBtn = document.createElement("button");
      approveBtn.type = "button";
      approveBtn.className = "primary-btn";
      approveBtn.textContent = "Approve";

      rejectBtn.addEventListener("click", async () => {
        if (!invoke) return;
        rejectBtn.disabled = true;
        approveBtn.disabled = true;
        const next = await invoke("reject_pairing", { pendingId: p.pending_id });
        renderState(next);
      });

      approveBtn.addEventListener("click", async () => {
        if (!invoke) return;
        rejectBtn.disabled = true;
        approveBtn.disabled = true;
        const next = await invoke("approve_pairing", { pendingId: p.pending_id });
        renderState(next);
      });

      row.append(rejectBtn, approveBtn);
      card.append(eyebrow, title, sub, sas, row);
      stack.appendChild(card);
    }

    if (deckPending) {
      const card = document.createElement("div");
      card.className = "solenne-approval-card";

      const eyebrow = document.createElement("div");
      eyebrow.className = "solenne-approval-eyebrow";
      eyebrow.textContent = "CONFIRM ACTION";

      const title = document.createElement("div");
      title.className = "solenne-approval-title";
      title.textContent = deckPending.button_name || deckPending.button_id || "Deck Action";

      const sub = document.createElement("div");
      sub.className = "solenne-approval-sub";
      sub.textContent = deckPending.reason || "Confirm this action from your phone";

      const row = document.createElement("div");
      row.className = "solenne-approval-actions";

      const rejectBtn = document.createElement("button");
      rejectBtn.type = "button";
      rejectBtn.className = "secondary-btn";
      rejectBtn.textContent = "Deny";

      const approveBtn = document.createElement("button");
      approveBtn.type = "button";
      approveBtn.className = "primary-btn";
      approveBtn.textContent = "Run";

      rejectBtn.addEventListener("click", async () => {
        if (!invoke) return;
        rejectBtn.disabled = true;
        approveBtn.disabled = true;
        const next = await invoke("reject_deck_action", { approvalId: deckPending.approval_id });
        renderState(next);
      });

      approveBtn.addEventListener("click", async () => {
        if (!invoke) return;
        rejectBtn.disabled = true;
        approveBtn.disabled = true;
        const next = await invoke("approve_deck_action", { approvalId: deckPending.approval_id });
        renderState(next);
      });

      row.append(rejectBtn, approveBtn);
      card.append(eyebrow, title, sub, row);
      stack.appendChild(card);
    }

    host.appendChild(stack);
  }

  function renderState(state) {
    if (!state) return;
    currentState = state;
    renderPendingApprovals(state);
    if (window.SolenneSetupWizard) window.SolenneSetupWizard.sync(state);
    const s = state.settings || {};

    applyThemeDom(s.theme_mode || "blurred_glass", s.glass_tint ?? 35);

    // 1. Connection status (Titlebar + Home)
    const connected = state.connected_devices || [];
    const isOnline = connected.length > 0;
    const first = connected[0] || null;

    tbConnPill?.classList.toggle("online", isOnline);
    if (tbConnText) {
      tbConnText.textContent = isOnline ? `Connected · ${first.name}` : "Disconnected";
    }

    const addrStr = `${state.pc_ip}:${state.ws_port}`;
    if (pcAddress && pcAddress.textContent !== "Copied") pcAddress.textContent = addrStr;
    if (devicesPcAddr) devicesPcAddr.textContent = addrStr;
    if (settingsPortPill) settingsPortPill.textContent = `TLS :${state.ws_port}`;

    homeConnBadge?.classList.toggle("online", isOnline);
    const pairedDevices = Array.isArray(state.paired_devices) ? state.paired_devices : [];
    const primaryPaired = pairedDevices[0] || null;

    const dockSvgWrap = document.getElementById("dockedPhoneIllustration");
    const discPhoneIcon = document.getElementById("disconnectedPhoneIcon");
    const dockStatsRow = document.getElementById("homePhoneStatsRow");
    const dockSvgSub = document.getElementById("dockSvgSub");
    const statTransport = document.getElementById("homeStatTransport");
    const statProfile = document.getElementById("homeStatProfile");
    const statBattery = document.getElementById("homeStatBattery");

    dockSvgWrap?.classList.toggle("hidden", !isOnline);
    discPhoneIcon?.classList.toggle("hidden", isOnline);
    dockStatsRow?.classList.toggle("hidden", !isOnline);

    if (isOnline) {
      const connLabel = first.connection_type || "Wi-Fi";
      const battStr =
        first.battery_pct != null
          ? `${first.battery_pct}%${first.battery_charging ? " · Charging" : ""}`
          : "—";
      if (homePhoneName) homePhoneName.textContent = first.name || "Device Connected";
      if (homeConnBadge) {
        homeConnBadge.textContent = state.sharing_paused ? "Paused" : `Live · ${connLabel}`;
      }
      if (homePhoneIp) homePhoneIp.textContent = first.ip || "Local session";
      if (homePhoneBattery) homePhoneBattery.textContent = `Battery ${battStr}`;
      if (statTransport) statTransport.textContent = `${connLabel} · TLS`;
      if (statProfile) statProfile.textContent = `Profile: ${s.active_profile || "Music"}`;
      if (statBattery) statBattery.textContent = `Battery ${battStr}`;
      updateDockSvgClock();
      if (dockSvgSub) {
        dockSvgSub.textContent = state.sharing_paused ? "PAUSED" : connLabel.toUpperCase();
      }
    } else if (primaryPaired) {
      if (homePhoneName) homePhoneName.textContent = primaryPaired.name || "Paired Phone";
      if (homeConnBadge) {
        homeConnBadge.textContent = isManualReconnecting ? "Reconnecting..." : "Offline";
      }
      if (homePhoneIp && !isManualReconnecting) {
        homePhoneIp.textContent = "Paired device offline · Tap Reconnect or open Solenne on phone";
      }
      if (homePhoneBattery) homePhoneBattery.textContent = "Battery —";
    } else {
      if (homePhoneName) homePhoneName.textContent = "No device connected";
      if (homeConnBadge) homeConnBadge.textContent = "Disconnected";
      if (homePhoneIp) {
        homePhoneIp.textContent = "Open Solenne on your phone or connect a device";
      }
      if (homePhoneBattery) homePhoneBattery.textContent = "Battery —";
    }

    if (btnHomeReconnect) {
      btnHomeReconnect.classList.toggle("hidden", isOnline || !primaryPaired);
      if (isOnline && isManualReconnecting) {
        isManualReconnecting = false;
        if (manualReconnectTimer) {
          clearTimeout(manualReconnectTimer);
          manualReconnectTimer = null;
        }
        btnHomeReconnect.disabled = false;
        btnHomeReconnect.textContent = "Reconnect";
      }
    }
    if (btnHomePair) {
      btnHomePair.classList.toggle("hidden", isOnline);
      btnHomePair.textContent = primaryPaired ? "Pair New Device" : "Connect Device";
      btnHomePair.classList.toggle("primary-btn", !primaryPaired);
      btnHomePair.classList.toggle("secondary-btn", Boolean(primaryPaired));
    }

    if (btnHomePause) {
      btnHomePause.classList.toggle("hidden", !isOnline);
      btnHomePause.textContent = state.sharing_paused ? "Resume" : "Pause";
      btnHomePause.classList.toggle("primary-btn", Boolean(state.sharing_paused));
      btnHomePause.classList.toggle("secondary-btn", !state.sharing_paused);
    }

    // 2. Active Profile selector + Deck Studio live sync
    const profiles =
      Array.isArray(s.deck_profiles) && s.deck_profiles.length > 0
        ? s.deck_profiles
        : [{ id: "prof-general", name: "General", pages: [] }];
    const activeProf = s.active_profile || profiles[0].name;
    if (homeProfileSegmented) {
      homeProfileSegmented.innerHTML = "";
      for (const prof of profiles) {
        const btn = document.createElement("button");
        btn.className = `seg-btn${prof.name === activeProf ? " active" : ""}`;
        btn.type = "button";
        btn.textContent = prof.name;
        btn.addEventListener("click", async () => {
          if (!invoke) return;
          const next = await invoke("set_active_profile", { profile: prof.name });
          renderState(next);
        });
        homeProfileSegmented.appendChild(btn);
      }
    }
    window.__solenneRenderDeckStudio?.(state);

    // 3. Now Playing + Shuffle & Repeat
    const tr = state.track;
    const pb = state.playback || {};
    const isPlaying = pb.state === "playing";
    iconPlay?.classList.toggle("hidden", isPlaying);
    iconPause?.classList.toggle("hidden", !isPlaying);
    if (homePlayState) homePlayState.textContent = tr ? (isPlaying ? "Playing" : "Paused") : "Idle";

    btnShuffle?.classList.toggle("active", Boolean(pb.shuffle));
    const rep = pb.repeat || "none";
    if (btnRepeat) {
      btnRepeat.classList.toggle("active", rep !== "none");
      btnRepeat.title =
        rep === "track"
          ? "Repeat: One (click to turn off)"
          : rep === "list"
            ? "Repeat: All (click for One)"
            : "Repeat: Off (click for All)";
    }
    repeatOneTag?.classList.toggle("hidden", rep !== "track");

    if (tr) {
      if (trackSource) trackSource.textContent = formatSourceLabel(tr.source);
      if (trackTitle) trackTitle.textContent = tr.title || "Untitled";
      if (trackArtist) trackArtist.textContent = tr.artist || tr.album || "Unknown artist";
      if (tr.art_data_url && isSafeImageDataUrl(tr.art_data_url) && albumArt && artPlaceholder) {
        if (lastArtUrl !== tr.art_data_url) {
          lastArtUrl = tr.art_data_url;
          albumArt.src = tr.art_data_url;
        }
        albumArt.classList.remove("hidden");
        artPlaceholder.classList.add("hidden");
      } else {
        lastArtUrl = null;
        albumArt?.classList.add("hidden");
        artPlaceholder?.classList.remove("hidden");
      }
    } else {
      lastArtUrl = null;
      if (trackSource) trackSource.textContent = "IDLE";
      if (trackTitle) trackTitle.textContent = "Nothing playing";
      if (trackArtist) trackArtist.textContent = "Start playback on your PC to sync";
      albumArt?.classList.add("hidden");
      artPlaceholder?.classList.remove("hidden");
    }
    renderScrubber();

    // 4. Home status strip
    const lyrSrc = state.lyrics_source || "Idle";
    if (homeLyricsVal) homeLyricsVal.textContent = lyrSrc;
    if (lyricsSourcePill) lyricsSourcePill.textContent = lyrSrc;

    const remSleep = Number(state.sleep_timer_remaining_secs || 0);
    sleepEndsAtMs = remSleep > 0 ? Date.now() + remSleep * 1000 : 0;
    renderSleepTimerPill();

    // 5. Master Volume & Mic Mute
    const muted = Boolean(state.muted);
    const vol = Number(state.volume ?? 50);
    iconVolOn?.classList.toggle("hidden", muted || vol === 0);
    iconVolMuted?.classList.toggle("hidden", !(muted || vol === 0));

    const micMuted = Boolean(state.mic_muted);
    if (btnMicMute) {
      btnMicMute.classList.toggle("mic-muted", micMuted);
      btnMicMute.setAttribute("aria-pressed", String(micMuted));
      btnMicMute.title = micMuted ? "Unmute Microphone" : "Mute Microphone";
    }
    iconMicOn?.classList.toggle("hidden", micMuted);
    iconMicMuted?.classList.toggle("hidden", !micMuted);
    if (!isDraggingVol) {
      if (volSlider) volSlider.value = String(vol);
      if (volPct) volPct.textContent = muted ? "Mute" : `${vol}%`;
      updateVolumeFill(vol, muted);
    }

    // 6. Paired Phones List
    const paired = state.paired_devices || [];
    if (pairedCountPill) pairedCountPill.textContent = String(paired.length);
    pairedEmpty?.classList.toggle("hidden", paired.length > 0);
    if (pairedList) {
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
        info.append(nameEl, subEl);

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

        actions.append(renameBtn, unpairBtn);
        row.append(info, actions);
        pairedList.appendChild(row);
      }
    }

    // 7. USB & Dock Automations
    const usbStatus = state.usb_status || "Idle";
    if (usbStatusPill) usbStatusPill.textContent = usbStatus;
    if (settingsAdbStatus) settingsAdbStatus.textContent = usbStatus;
    if (toggleUsbBridge) toggleUsbBridge.checked = Boolean(s.usb_auto_bridge);
    if (selectOnConnect) selectOnConnect.value = s.on_connect_action || "none";
    if (selectOnDisconnect) selectOnDisconnect.value = s.on_disconnect_action || "none";
    // 7B. Remote Phone Dock Settings (full 2-way sync: PC <-> Android)
    const pd = s.phone_dock || {};
    const setVal = (id, val) => {
      const el = document.getElementById(id);
      if (el && document.activeElement !== el) el.value = String(val);
    };
    const setChk = (id, val) => {
      const el = document.getElementById(id);
      if (el) el.checked = Boolean(val);
    };
    const setSlider = (id, valId, val, fmt) => {
      const el = document.getElementById(id);
      const out = document.getElementById(valId);
      const num = Number(val);
      if (el && document.activeElement !== el) el.value = String(num);
      if (out && (!el || document.activeElement !== el)) out.textContent = fmt(num);
    };
    // Devices -> Dock Behavior
    setVal("pdHomeTheme", pd.home_theme_mode || "dark");
    setVal("pdDefaultScreen", pd.default_dock_screen || "last");
    setVal("pdKeepAwake", pd.keep_screen_on_mode || "always");
    setChk("pdAutoStartPc", pd.auto_start_on_pc_connect ?? false);
    setChk("pdAutoStartCharge", pd.auto_start_on_charge ?? false);
    setChk("pdAutoSwitchMusic", pd.auto_switch_to_music_on_play ?? false);
    setChk("pdAutoEnterMusic", pd.auto_enter_music_on_play ?? false);
    setChk("pdHaptics", pd.haptics_enabled ?? true);
    setChk("pdArtworkGestures", pd.artwork_gestures_enabled ?? true);
    setChk("pdEdgeVolume", pd.edge_volume_gesture_enabled ?? true);
    setChk("pdEdgeBrightness", pd.edge_brightness_gesture_enabled ?? true);
    setChk("pdDoubleTapSeek", pd.double_tap_seek_enabled ?? true);
    setVal("pdDoubleTapSeekSec", pd.double_tap_seek_sec ?? 10);
    setChk("pdHwVolumeKeys", pd.hw_volume_keys_enabled ?? true);
    // Music -> Now Playing Display
    setVal("pdLayoutMode", pd.layout_mode ?? 1);
    setVal("pdCoverStyle", pd.cover_style || "canvas");
    setVal("pdCinemaAnim", pd.cinema_anim_mode || "studio");
    setVal("pdMvAnim", pd.mv_anim_mode || "flow");
    setSlider("pdArtSizeScale", "pdArtSizeScaleVal", pd.art_size_scale ?? 1.0, (v) => `${Math.round(v * 100)}%`);
    setSlider("pdArtCornerDp", "pdArtCornerDpVal", pd.art_corner_dp ?? 22, (v) => `${Math.round(v)} dp`);
    setSlider("pdBgDimAlpha", "pdBgDimAlphaVal", pd.bg_dim_alpha ?? 0.72, (v) => `${Math.round(v * 100)}%`);
    setSlider("pdStandbyClockSize", "pdStandbyClockSizeVal", pd.standby_clock_size_sp ?? 24, (v) => `${Math.round(v)} sp`);
    setVal("pdAutoPosterDelay", pd.auto_poster_delay_sec ?? 0);
    setChk("pdAnimatedArt", pd.animated_art_enabled ?? true);
    setChk("pdHighResArt", pd.high_res_art_enabled ?? true);
    setChk("pdBlurredBg", pd.use_blurred_bg ?? true);
    setChk("pdDynamicAccent", pd.dynamic_accent_enabled ?? true);
    setChk("pdVisualizer", pd.audio_visualizer_enabled ?? true);
    setChk("pdShowSourceLabel", pd.show_source_label ?? true);
    setChk("pdShuffleRepeat", pd.show_shuffle_repeat ?? true);
    setChk("pdShowRemainingTime", pd.show_remaining_time ?? false);
    setChk("pdLiteVisuals", pd.lite_visuals_enabled ?? false);
    setChk("pdStandbyClockEnabled", pd.standby_clock_enabled ?? true);
    setChk("pdPosterModeEnabled", pd.poster_mode_enabled ?? true);
    setChk("pdPauseWhenMuted", pd.pause_when_muted_enabled ?? false);
    setChk("pdSoftVolumeFade", pd.soft_volume_fade_enabled ?? true);
    // Music -> Lyrics Display
    setSlider("pdLyricsSizeSp", "pdLyricsSizeSpVal", pd.lyrics_size_sp ?? 22, (v) => `${Math.round(v)} sp`);
    setSlider("pdLyricsSpacingDp", "pdLyricsSpacingDpVal", pd.lyrics_spacing_dp ?? 16, (v) => `${Math.round(v)} dp`);
    setSlider("pdLyricsOffsetMs", "pdLyricsOffsetMsVal", pd.lyrics_offset_ms ?? 0, (v) => `${v > 0 ? "+" : ""}${Math.round(v)} ms`);
    setSlider("pdLyricsWeight", "pdLyricsWeightVal", pd.standard_lyrics_weight ?? 700, (v) => `${Math.round(v)}`);
    setVal("pdLyricsAlign", pd.lyrics_alignment || "center");
    setVal("pdLyricsAnimMode", pd.lyrics_anim_mode || "smooth");
    setVal("pdLyricsRomanized", pd.lyrics_romanized_mode || "off");
    setVal("pdStandardLyricsFont", pd.standard_lyrics_font || "inter");
    setVal("pdLyricsFontMode", pd.lyrics_font_mode || "random");
    setVal("pdLyricsColorMode", pd.lyrics_color_mode || "dynamic");
    setChk("pdLyricsWordSync", pd.lyrics_word_sync ?? true);
    setChk("pdLyricsFocusSpotlight", pd.lyrics_focus_spotlight ?? true);
    setChk("pdLyricsBlur", pd.lyrics_blur_inactive ?? true);
    setChk("pdLyricsLineScale", pd.lyrics_line_scale ?? true);
    setChk("pdLyricsBeatJump", pd.lyrics_beat_jump_enabled ?? true);
    setChk("pdLyricsGapDots", pd.lyrics_gap_dots ?? true);
    setChk("pdLyricsTapSeek", pd.lyrics_tap_to_seek ?? true);
    setChk("pdLyricsCanvasBg", pd.lyrics_canvas_bg_enabled ?? true);
    setChk("pdLyricsHidePlayed", pd.lyrics_hide_played ?? false);
    setChk("pdLyricsHideUnplayed", pd.lyrics_hide_unplayed ?? false);
    // Faces -> Clock & StandBy
    setSlider("pdDockBgDimPct", "pdDockBgDimPctVal", pd.dock_bg_dim_pct ?? 30, (v) => `${Math.round(v)}%`);
    setVal("pdFaceAutoCycleMin", pd.face_auto_cycle_min ?? 0);
    setVal("pdNightClockDelaySec", pd.night_clock_delay_sec ?? 12);
    setVal("pdDockIdleTimeoutSec", pd.dock_idle_timeout_sec ?? 300);
    setChk("pdClock24h", pd.clock_24h ?? false);
    setChk("pdDockShowClock", pd.dock_show_clock ?? false);
    setChk("pdFaceNowPlaying", pd.face_now_playing_line_enabled ?? true);
    setChk("pdDockModeEnabled", pd.dock_mode_enabled ?? true);
    setChk("pdNightClock", pd.night_clock_mode_enabled ?? true);
    setChk("pdDimOnLock", pd.dock_dim_on_pc_lock ?? true);
    setChk("pdOledShift", pd.oled_burn_in_protection ?? true);
    const pdPill = document.getElementById("phoneDockSyncPill");
    if (pdPill) {
      const online = (state.connected_devices || []).length > 0;
      pdPill.textContent = online ? "Synced live" : "Applies on connect";
    }

    // 8. Music View
    const mode = s.media_source_mode || "auto";
    if (mediaModePill) {
      mediaModePill.textContent = mode === "auto" ? "Auto" : `Pinned: ${formatSourceLabel(mode)}`;
    }
    btnSessionAuto?.classList.toggle("hidden", mode === "auto");

    const sessions = state.detected_sessions || [];
    sessionsEmpty?.classList.toggle("hidden", sessions.length > 0);
    renderAppMixer(state);

    if (sessionsList) {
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
        const isPinned =
          mode !== "auto" && mode.toLowerCase() === (sess.app_id || "").toLowerCase();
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
        left.append(stateTag, info);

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
                return (
                  !sess.app_id.toLowerCase().includes(xl) &&
                  !sess.label.toLowerCase().includes(xl)
                );
              })
            : [...new Set([...currentIgnored, key])];
          saveSettingsPatch({ ignored_apps: nextIgnored });
        });

        actions.append(pinBtn, ignBtn);
        row.append(left, actions);
        sessionsList.appendChild(row);
      }
    }

    // Ignored apps chips
    const ignored = s.ignored_apps || [];
    if (ignoredChips) {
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
            saveSettingsPatch({ ignored_apps: ignored.filter((x) => x !== appName) });
          });
          chip.append(label, rm);
          ignoredChips.appendChild(chip);
        }
      }
    }

    if (toggleShareSongInfo) toggleShareSongInfo.checked = s.share_song_info !== false;

    // Local lyrics folders
    if (localLyricsCountPill) {
      localLyricsCountPill.textContent = `${Number(state.local_index_count || 0)} files`;
    }
    const folders = s.music_folders || [];
    musicFoldersEmpty?.classList.toggle("hidden", folders.length > 0);
    if (musicFoldersList) {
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
          saveSettingsPatch({ music_folders: folders.filter((f) => f !== folderPath) });
        });
        row.append(pathEl, rmBtn);
        musicFoldersList.appendChild(row);
      }
    }

    // 9. Settings, Firewall, Server Errors & Hotkey Warnings
    if (toggleAutostart) toggleAutostart.checked = Boolean(s.auto_start);
    if (toggleCloseToTray) toggleCloseToTray.checked = s.close_to_tray !== false;
    if (inputAdbPath && document.activeElement !== inputAdbPath) {
      inputAdbPath.value = s.adb_path || "adb";
    }
    const fwText = state.firewall_status || "Not checked yet";
    if (firewallStatusText) {
      firewallStatusText.textContent = fwText;
    }
    if (btnAllowFirewall) {
      const showAllow = !fwText.toLowerCase().startsWith("allowed") && fwText !== "Not checked";
      btnAllowFirewall.classList.toggle("hidden", !showAllow);
    }
    if (serverErrorBanner && serverErrorText) {
      const srvErr = (state.server_error || "").trim();
      serverErrorText.textContent = srvErr;
      serverErrorBanner.classList.toggle("hidden", !srvErr);
    }
    if (hotkeyWarningBanner) {
      const hkWarnings = Array.isArray(state.hotkey_warnings) ? state.hotkey_warnings : [];
      hotkeyWarningBanner.textContent =
        hkWarnings.length > 0 ? `Hotkey conflict: ${hkWarnings.join(" · ")}` : "";
      hotkeyWarningBanner.classList.toggle("hidden", hkWarnings.length === 0);
    }
    if (state.is_store_msix) {
      isStoreMsix = true;
      if (btnCheckUpdate && !btnCheckUpdate.disabled) {
        btnCheckUpdate.textContent = "Open Microsoft Store";
      }
      if (updateStatusText && !latestReleaseUrl) {
        updateStatusText.textContent = "Managed and updated through the Microsoft Store.";
      }
    }
    if (toggleNotifyConnected) toggleNotifyConnected.checked = s.notify_connected !== false;
    if (toggleNotifyDisconnected) toggleNotifyDisconnected.checked = Boolean(s.notify_disconnected);
    if (toggleNotifyErrors) toggleNotifyErrors.checked = s.notify_errors !== false;
    if (toggleClipboardSync) toggleClipboardSync.checked = Boolean(s.clipboard_sync_enabled);
    renderHotkeysView(s);

    // 10. Resource usage & Logs
    if (state.resource_usage) ingestMetrics(state.resource_usage);
    renderLogsList(state.logs || []);
  }

  let settingsSaveChain = Promise.resolve();
  function saveSettingsPatch(patch) {
    if (!invoke || !currentState) return Promise.resolve();
    settingsSaveChain = settingsSaveChain.then(async () => {
      if (!invoke || !currentState) return;
      const nextSettings = {
        ...currentState.settings,
        ...patch,
      };
      try {
        const next = await invoke("update_pc_settings", { settings: nextSettings });
        renderState(next);
      } catch (err) {
        console.error("[Solenne] Failed to save settings patch:", err);
      }
    });
    return settingsSaveChain;
  }

  // Sidebar navigation
  navButtons.forEach((btn) => {
    btn.addEventListener("click", () => navigateTo(btn.dataset.nav));
  });

  // 3-Mode theme switching
  themeCards.forEach((card) => {
    card.addEventListener("click", async () => {
      const mode = card.dataset.themeCard;
      applyThemeDom(mode);
      if (invoke) {
        const next = await safeInvoke("set_theme_mode", { mode });
        if (next) renderState(next);
      }
    });
  });

  btnThemeSystem?.addEventListener("click", async () => {
    applyThemeDom("system");
    if (invoke) {
      const next = await safeInvoke("set_theme_mode", { mode: "system" });
      if (next) renderState(next);
    }
  });

  if (glassTintSlider) {
    glassTintSlider.addEventListener("pointerdown", () => {
      isDraggingTint = true;
    });
    const endTintDrag = () => {
      isDraggingTint = false;
    };
    glassTintSlider.addEventListener("pointerup", endTintDrag);
    glassTintSlider.addEventListener("pointercancel", endTintDrag);
    glassTintSlider.addEventListener("lostpointercapture", endTintDrag);
    glassTintSlider.addEventListener("input", () => {
      const val = Number(glassTintSlider.value);
      applyGlassTintDom(val);
      clearTimeout(tintDebounce);
      tintDebounce = setTimeout(() => safeInvoke("set_glass_tint", { tint: val }), 45);
    });
    glassTintSlider.addEventListener("change", () => {
      isDraggingTint = false;
      safeInvoke("set_glass_tint", { tint: Number(glassTintSlider.value) });
    });
  }

  // Window controls
  btnMinimize?.addEventListener("click", (e) => {
    e.stopPropagation();
    invoke?.("minimize_window");
  });
  btnMaximize?.addEventListener("click", (e) => {
    e.stopPropagation();
    invoke?.("toggle_maximize_window");
  });
  btnClose?.addEventListener("click", (e) => {
    e.stopPropagation();
    invoke?.("close_or_hide_window");
  });

  // Home actions
  btnCopyIp?.addEventListener("click", async () => {
    const addr = currentState
      ? `${currentState.pc_ip}:${currentState.ws_port}`
      : pcAddress?.textContent || "";
    try {
      await navigator.clipboard.writeText(addr);
      if (pcAddress) {
        pcAddress.textContent = "Copied";
        setTimeout(() => {
          if (pcAddress.textContent === "Copied") pcAddress.textContent = addr;
        }, 1100);
      }
    } catch (_) {}
  });

  btnHomePause?.addEventListener("click", async () => {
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
  let isManualReconnecting = false;
  let manualReconnectTimer = null;
  btnHomeReconnect?.addEventListener("click", async () => {
    if (!invoke || isManualReconnecting) return;
    isManualReconnecting = true;
    btnHomeReconnect.disabled = true;
    btnHomeReconnect.textContent = "Reconnecting...";
    if (homeConnBadge) homeConnBadge.textContent = "Reconnecting...";
    if (homePhoneIp) homePhoneIp.textContent = "Waking USB bridge & Wi-Fi discovery...";
    try {
      const next = await invoke("manual_reconnect");
      renderState(next);
    } catch (err) {
      showAppToast(String(err));
    }
    if (manualReconnectTimer) clearTimeout(manualReconnectTimer);
    manualReconnectTimer = setTimeout(() => {
      manualReconnectTimer = null;
      if (!isManualReconnecting) return;
      isManualReconnecting = false;
      if (btnHomeReconnect) {
        btnHomeReconnect.disabled = false;
        btnHomeReconnect.textContent = "Reconnect";
      }
      const onlineNow = (currentState?.connected_devices || []).length > 0;
      if (!onlineNow) {
        if (homeConnBadge) homeConnBadge.textContent = "Offline";
        if (homePhoneIp) {
          homePhoneIp.textContent = "Phone didn't reply — open Solenne on your phone or check USB/Wi-Fi";
        }
      }
    }, 8000);
  });
  btnHomePair?.addEventListener("click", triggerPairAndOpenDevices);

  btnHomeLyrics?.addEventListener("click", () => navigateTo("music"));
  btnHomeSleep?.addEventListener("click", async () => {
    if (!invoke) return;
    const remSecs =
      sleepEndsAtMs > 0 ? Math.max(0, Math.ceil((sleepEndsAtMs - Date.now()) / 1000)) : 0;
    const remMins = remSecs / 60;
    let nextMins = 15;
    if (remMins <= 0) nextMins = 15;
    else if (remMins <= 16) nextMins = 30;
    else if (remMins <= 31) nextMins = 60;
    else nextMins = 0;
    const next = await invoke("set_sleep_timer", { minutes: nextMins });
    renderState(next);
  });

  // Media transport
  btnShuffle?.addEventListener("click", () =>
    invoke?.("media_command", { action: "toggle_shuffle", value: null }),
  );
  btnPrev?.addEventListener("click", () =>
    invoke?.("media_command", { action: "prev", value: null }),
  );
  btnPlayPause?.addEventListener("click", () =>
    invoke?.("media_command", { action: "play_pause", value: null }),
  );
  btnNext?.addEventListener("click", () =>
    invoke?.("media_command", { action: "next", value: null }),
  );
  btnRepeat?.addEventListener("click", () =>
    invoke?.("media_command", { action: "cycle_repeat", value: null }),
  );

  // Scrubber
  if (scrubTrack) {
    const pctFromEvent = (e) => {
      const r = scrubTrack.getBoundingClientRect();
      return r.width > 0 ? Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)) : 0;
    };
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
    const commitScrub = (e) => {
      if (!isDraggingScrub) return;
      isDraggingScrub = false;
      scrubTrack.classList.remove("dragging");
      if (scrubTrack.hasPointerCapture(e.pointerId)) scrubTrack.releasePointerCapture(e.pointerId);
      const dur = currentState?.track?.duration_ms || 0;
      if (dur > 0) {
        safeInvoke("media_command", { action: "seek", value: Math.round(dragScrubPct * dur) });
      }
    };
    scrubTrack.addEventListener("pointerup", commitScrub);
    scrubTrack.addEventListener("pointercancel", commitScrub);
    scrubTrack.addEventListener("lostpointercapture", commitScrub);
  }

  // Volume & Mic
  btnMute?.addEventListener("click", () => safeInvoke("toggle_mute"));
  btnMicMute?.addEventListener("click", () => safeInvoke("toggle_mic_mute"));
  if (volSlider) {
    volSlider.addEventListener("pointerdown", () => {
      isDraggingVol = true;
    });
    const endVolDrag = () => {
      isDraggingVol = false;
    };
    volSlider.addEventListener("pointerup", endVolDrag);
    volSlider.addEventListener("pointercancel", endVolDrag);
    volSlider.addEventListener("lostpointercapture", endVolDrag);
    volSlider.addEventListener("input", () => {
      const val = Number(volSlider.value);
      if (volPct) volPct.textContent = `${val}%`;
      updateVolumeFill(val, false);
      clearTimeout(volDebounce);
      volDebounce = setTimeout(() => safeInvoke("set_volume", { pct: val }), 35);
    });
    volSlider.addEventListener("change", () => {
      isDraggingVol = false;
      safeInvoke("set_volume", { pct: Number(volSlider.value) });
    });
  }

  // Devices USB & Dock actions
  async function runUsbBridge() {
    if (!invoke) return;
    if (usbStatusPill) usbStatusPill.textContent = "Bridging...";
    if (settingsAdbStatus) settingsAdbStatus.textContent = "Bridging...";
    const next = await invoke("bridge_usb_now");
    renderState(next);
  }
  btnBridgeUsb?.addEventListener("click", runUsbBridge);
  btnTestAdb?.addEventListener("click", runUsbBridge);
  toggleUsbBridge?.addEventListener("change", () =>
    saveSettingsPatch({ usb_auto_bridge: toggleUsbBridge.checked }),
  );
  selectOnConnect?.addEventListener("change", () =>
    saveSettingsPatch({ on_connect_action: selectOnConnect.value }),
  );
  selectOnDisconnect?.addEventListener("change", () =>
    saveSettingsPatch({ on_disconnect_action: selectOnDisconnect.value }),
  );

  // Remote Phone Dock Settings handlers (full 2-way live sync with Android)
  function savePhoneDockPatch(patch) {
    const cur = (currentState && currentState.settings && currentState.settings.phone_dock) || {};
    saveSettingsPatch({
      phone_dock: { ...cur, ...patch, synced_from_pc: true },
    });
  }
  const bindPdSelect = (id, key, asInt = false) => {
    const el = document.getElementById(id);
    if (!el) return;
    el.addEventListener("change", () =>
      savePhoneDockPatch({ [key]: asInt ? Number(el.value) : el.value }),
    );
  };
  const bindPdToggle = (id, key) => {
    const el = document.getElementById(id);
    if (!el) return;
    el.addEventListener("change", () => savePhoneDockPatch({ [key]: el.checked }));
  };
  const bindPdSlider = (id, valId, key, fmt, asFloat = false) => {
    const el = document.getElementById(id);
    const out = document.getElementById(valId);
    if (!el) return;
    let timer = null;
    const commit = () => {
      const num = asFloat ? Number(parseFloat(el.value).toFixed(2)) : Math.round(Number(el.value));
      savePhoneDockPatch({ [key]: num });
    };
    el.addEventListener("input", () => {
      const num = Number(el.value);
      if (out) out.textContent = fmt(num);
      clearTimeout(timer);
      timer = setTimeout(commit, 120);
    });
    el.addEventListener("change", () => {
      clearTimeout(timer);
      commit();
    });
  };
  // Devices -> Dock Behavior
  bindPdSelect("pdHomeTheme", "home_theme_mode");
  bindPdSelect("pdDefaultScreen", "default_dock_screen");
  bindPdSelect("pdKeepAwake", "keep_screen_on_mode");
  bindPdToggle("pdAutoStartPc", "auto_start_on_pc_connect");
  bindPdToggle("pdAutoStartCharge", "auto_start_on_charge");
  bindPdToggle("pdAutoSwitchMusic", "auto_switch_to_music_on_play");
  bindPdToggle("pdAutoEnterMusic", "auto_enter_music_on_play");
  bindPdToggle("pdHaptics", "haptics_enabled");
  bindPdToggle("pdArtworkGestures", "artwork_gestures_enabled");
  bindPdToggle("pdEdgeVolume", "edge_volume_gesture_enabled");
  bindPdToggle("pdEdgeBrightness", "edge_brightness_gesture_enabled");
  bindPdToggle("pdDoubleTapSeek", "double_tap_seek_enabled");
  bindPdSelect("pdDoubleTapSeekSec", "double_tap_seek_sec", true);
  bindPdToggle("pdHwVolumeKeys", "hw_volume_keys_enabled");
  // Music -> Now Playing Display
  bindPdSelect("pdLayoutMode", "layout_mode", true);
  bindPdSelect("pdCoverStyle", "cover_style");
  bindPdSelect("pdCinemaAnim", "cinema_anim_mode");
  bindPdSelect("pdMvAnim", "mv_anim_mode");
  bindPdSlider("pdArtSizeScale", "pdArtSizeScaleVal", "art_size_scale", (v) => `${Math.round(v * 100)}%`, true);
  bindPdSlider("pdArtCornerDp", "pdArtCornerDpVal", "art_corner_dp", (v) => `${Math.round(v)} dp`, false);
  bindPdSlider("pdBgDimAlpha", "pdBgDimAlphaVal", "bg_dim_alpha", (v) => `${Math.round(v * 100)}%`, true);
  bindPdSlider("pdStandbyClockSize", "pdStandbyClockSizeVal", "standby_clock_size_sp", (v) => `${Math.round(v)} sp`, false);
  bindPdSelect("pdAutoPosterDelay", "auto_poster_delay_sec", true);
  bindPdToggle("pdAnimatedArt", "animated_art_enabled");
  bindPdToggle("pdHighResArt", "high_res_art_enabled");
  bindPdToggle("pdBlurredBg", "use_blurred_bg");
  bindPdToggle("pdDynamicAccent", "dynamic_accent_enabled");
  bindPdToggle("pdVisualizer", "audio_visualizer_enabled");
  bindPdToggle("pdShowSourceLabel", "show_source_label");
  bindPdToggle("pdShuffleRepeat", "show_shuffle_repeat");
  bindPdToggle("pdShowRemainingTime", "show_remaining_time");
  bindPdToggle("pdLiteVisuals", "lite_visuals_enabled");
  bindPdToggle("pdStandbyClockEnabled", "standby_clock_enabled");
  bindPdToggle("pdPosterModeEnabled", "poster_mode_enabled");
  bindPdToggle("pdPauseWhenMuted", "pause_when_muted_enabled");
  bindPdToggle("pdSoftVolumeFade", "soft_volume_fade_enabled");
  // Music -> Lyrics Display
  bindPdSlider("pdLyricsSizeSp", "pdLyricsSizeSpVal", "lyrics_size_sp", (v) => `${Math.round(v)} sp`, false);
  bindPdSlider("pdLyricsSpacingDp", "pdLyricsSpacingDpVal", "lyrics_spacing_dp", (v) => `${Math.round(v)} dp`, false);
  bindPdSlider("pdLyricsOffsetMs", "pdLyricsOffsetMsVal", "lyrics_offset_ms", (v) => `${v > 0 ? "+" : ""}${Math.round(v)} ms`, false);
  bindPdSlider("pdLyricsWeight", "pdLyricsWeightVal", "standard_lyrics_weight", (v) => `${Math.round(v)}`, false);
  bindPdSelect("pdLyricsAlign", "lyrics_alignment");
  bindPdSelect("pdLyricsAnimMode", "lyrics_anim_mode");
  bindPdSelect("pdLyricsRomanized", "lyrics_romanized_mode");
  bindPdSelect("pdStandardLyricsFont", "standard_lyrics_font");
  bindPdSelect("pdLyricsFontMode", "lyrics_font_mode");
  bindPdSelect("pdLyricsColorMode", "lyrics_color_mode");
  bindPdToggle("pdLyricsWordSync", "lyrics_word_sync");
  bindPdToggle("pdLyricsFocusSpotlight", "lyrics_focus_spotlight");
  bindPdToggle("pdLyricsBlur", "lyrics_blur_inactive");
  bindPdToggle("pdLyricsLineScale", "lyrics_line_scale");
  bindPdToggle("pdLyricsBeatJump", "lyrics_beat_jump_enabled");
  bindPdToggle("pdLyricsGapDots", "lyrics_gap_dots");
  bindPdToggle("pdLyricsTapSeek", "lyrics_tap_to_seek");
  bindPdToggle("pdLyricsCanvasBg", "lyrics_canvas_bg_enabled");
  bindPdToggle("pdLyricsHidePlayed", "lyrics_hide_played");
  bindPdToggle("pdLyricsHideUnplayed", "lyrics_hide_unplayed");
  // Faces -> Clock & StandBy
  bindPdSlider("pdDockBgDimPct", "pdDockBgDimPctVal", "dock_bg_dim_pct", (v) => `${Math.round(v)}%`, false);
  bindPdSelect("pdFaceAutoCycleMin", "face_auto_cycle_min", true);
  bindPdSelect("pdNightClockDelaySec", "night_clock_delay_sec", true);
  bindPdSelect("pdDockIdleTimeoutSec", "dock_idle_timeout_sec", true);
  bindPdToggle("pdClock24h", "clock_24h");
  bindPdToggle("pdDockShowClock", "dock_show_clock");
  bindPdToggle("pdFaceNowPlaying", "face_now_playing_line_enabled");
  bindPdToggle("pdDockModeEnabled", "dock_mode_enabled");
  bindPdToggle("pdNightClock", "night_clock_mode_enabled");
  bindPdToggle("pdDimOnLock", "dock_dim_on_pc_lock");
  bindPdToggle("pdOledShift", "oled_burn_in_protection");

  document.querySelectorAll("[data-pd-tab]").forEach((tabBtn) => {
    tabBtn.addEventListener("click", () => {
      const target = tabBtn.getAttribute("data-pd-tab");
      document.querySelectorAll("[data-pd-tab]").forEach((b) => {
        const active = b === tabBtn;
        b.classList.toggle("active", active);
        b.setAttribute("aria-selected", String(active));
      });
      ["music", "lyrics", "dock"].forEach((k) => {
        const p = document.getElementById(`pd-panel-${k}`);
        if (p) p.classList.toggle("active", k === target);
      });
    });
  });

  // Music actions
  btnSessionAuto?.addEventListener("click", () =>
    saveSettingsPatch({ media_source_mode: "auto" }),
  );
  btnAddIgnoreApp?.addEventListener("click", () => {
    const raw = inputIgnoreApp?.value.trim() || "";
    if (!raw || !currentState) return;
    const additions = raw.split(/[,;]/).map((x) => x.trim().toLowerCase()).filter(Boolean);
    const existing = Array.isArray(currentState.settings?.ignored_apps)
      ? currentState.settings.ignored_apps
      : [];
    inputIgnoreApp.value = "";
    saveSettingsPatch({ ignored_apps: [...new Set([...existing, ...additions])] });
  });
  toggleShareSongInfo?.addEventListener("change", () =>
    saveSettingsPatch({ share_song_info: toggleShareSongInfo.checked }),
  );
  btnRescanLyrics?.addEventListener("click", async () => {
    if (!invoke) return;
    btnRescanLyrics.textContent = "Scanning...";
    try {
      const next = await invoke("rescan_local_lyrics");
      renderState(next);
    } finally {
      btnRescanLyrics.textContent = "Re-scan";
    }
  });
  btnAddFolder?.addEventListener("click", () => {
    const raw = inputAddFolder?.value.trim() || "";
    if (!raw || !currentState) return;
    const additions = raw.split(";").map((x) => x.trim()).filter(Boolean);
    const existing = Array.isArray(currentState.settings?.music_folders)
      ? currentState.settings.music_folders
      : [];
    inputAddFolder.value = "";
    saveSettingsPatch({ music_folders: [...new Set([...existing, ...additions])] });
  });

  // Settings actions
  toggleAutostart?.addEventListener("change", () =>
    saveSettingsPatch({
      auto_start: toggleAutostart.checked,
      start_hidden: false,
    }),
  );
  toggleCloseToTray?.addEventListener("change", () =>
    saveSettingsPatch({ close_to_tray: toggleCloseToTray.checked }),
  );
  btnSaveAdb?.addEventListener("click", () =>
    saveSettingsPatch({ adb_path: inputAdbPath?.value.trim() || "adb" }),
  );
  btnCheckFirewall?.addEventListener("click", async () => {
    if (!invoke) return;
    if (firewallStatusText) firewallStatusText.textContent = "Checking Windows Firewall...";
    const next = await invoke("check_firewall");
    renderState(next);
  });
  btnAllowFirewall?.addEventListener("click", async () => {
    if (!invoke) return;
    btnAllowFirewall.disabled = true;
    try {
      const next = await invoke("allow_firewall_port");
      renderState(next);
      showAppToast("Firewall rule updated");
    } catch (err) {
      showAppToast(String(err));
      const next = await invoke("check_firewall").catch(() => null);
      if (next) renderState(next);
    } finally {
      btnAllowFirewall.disabled = false;
    }
  });
  btnExportSettings?.addEventListener("click", async () => {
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
  btnToggleImport?.addEventListener("click", () => {
    if (!importBox) return;
    importBox.classList.toggle("hidden");
    if (!importBox.classList.contains("hidden")) importTextarea?.focus();
  });
  btnCancelImport?.addEventListener("click", () => {
    importBox?.classList.add("hidden");
    if (importTextarea) importTextarea.value = "";
  });
  btnApplyImport?.addEventListener("click", async () => {
    if (!invoke || !importTextarea) return;
    const rawJson = importTextarea.value.trim();
    if (!rawJson) return;
    if (rawJson.length > 512 * 1024) {
      showBackupFeedback("JSON too large (max 512 KB)");
      return;
    }
    try {
      const next = await invoke("import_settings_json", { rawJson });
      renderState(next);
      importBox?.classList.add("hidden");
      importTextarea.value = "";
      showBackupFeedback("Imported");
    } catch (err) {
      showBackupFeedback("Invalid JSON");
      console.error(err);
    }
  });
  btnResetSettings?.addEventListener("click", () => {
    if (!invoke) return;
    openConfirmModal(
      "Reset settings?",
      "All Solenne PC preferences will return to defaults. Paired phones are kept.",
      async () => {
        const next = await invoke("reset_settings_defaults");
        renderState(next);
        showBackupFeedback("Reset to defaults");
      },
    );
  });

  // Logs actions
  logFilterButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      activeLogFilter = btn.dataset.logFilter || "all";
      logFilterButtons.forEach((b) => b.classList.toggle("active", b === btn));
      renderLogsList(currentState?.logs || []);
    });
  });
  btnOpenDataFolder?.addEventListener("click", () => invoke?.("open_data_folder"));
  btnCopyLogs?.addEventListener("click", async () => {
    const lines = (currentState?.logs || [])
      .filter((e) => activeLogFilter === "all" || (e.level || "info").toLowerCase() === activeLogFilter)
      .map(
        (e) =>
          `${new Date(e.ts_ms).toISOString()} [${(e.level || "info").toUpperCase()}] ${e.message}`,
      );
    try {
      await navigator.clipboard.writeText(lines.join("\n"));
      btnCopyLogs.textContent = "Copied";
      setTimeout(() => {
        btnCopyLogs.textContent = "Copy";
      }, 1100);
    } catch (_) {}
  });
  btnClearLogs?.addEventListener("click", async () => {
    if (!invoke) return;
    const next = await invoke("clear_logs");
    renderState(next);
  });

  // Confirmation modal
  btnModalCancel?.addEventListener("click", closeConfirmModal);
  btnModalConfirm?.addEventListener("click", async () => {
    const fn = pendingModalAction;
    closeConfirmModal();
    if (fn) await fn();
  });

  // Notifications & Toast
  function showAppToast(msg) {
    if (!appToast || !msg) return;
    clearTimeout(appToastTimer);
    clearTimeout(toastHideTimer);
    appToast.textContent = msg;
    appToast.classList.remove("hidden");
    requestAnimationFrame(() => appToast.classList.add("is-open"));
    appToastTimer = setTimeout(() => {
      appToast.classList.remove("is-open");
      toastHideTimer = setTimeout(() => {
        if (!appToast.classList.contains("is-open")) {
          appToast.classList.add("hidden");
        }
      }, 220);
    }, 2800);
  }

  toggleNotifyConnected?.addEventListener("change", () =>
    saveSettingsPatch({ notify_connected: toggleNotifyConnected.checked }),
  );
  toggleNotifyDisconnected?.addEventListener("change", () =>
    saveSettingsPatch({ notify_disconnected: toggleNotifyDisconnected.checked }),
  );
  toggleNotifyErrors?.addEventListener("change", () =>
    saveSettingsPatch({ notify_errors: toggleNotifyErrors.checked }),
  );
  toggleClipboardSync?.addEventListener("change", () =>
    saveSettingsPatch({ clipboard_sync_enabled: toggleClipboardSync.checked }),
  );

  // Global Hotkeys
  function renderHotkeysView(s) {
    const vals = {
      hotkey_open: (s.hotkey_open || "").trim(),
      hotkey_pair: (s.hotkey_pair || "").trim(),
      hotkey_pause: (s.hotkey_pause || "").trim(),
    };
    const counts = {};
    for (const v of Object.values(vals)) {
      if (!v) continue;
      const norm = v.toLowerCase();
      counts[norm] = (counts[norm] || 0) + 1;
    }
    const hasClash = Object.values(counts).some((c) => c > 1);
    shortcutClashBanner?.classList.toggle("hidden", !hasClash);

    const pills = {
      hotkey_open: hkValOpen,
      hotkey_pair: hkValPair,
      hotkey_pause: hkValPause,
    };
    for (const [key, el] of Object.entries(pills)) {
      if (!el) continue;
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
  btnResetAllHotkeys?.addEventListener("click", () => {
    recordingHotkeyKey = null;
    saveSettingsPatch({ ...DEFAULT_HOTKEYS });
  });

  // Live Resource Graph — animates only when visible and updating (0 idle RAF!)
  function ingestMetrics(usage) {
    if (!usage) return;
    if (resCpuVal) resCpuVal.textContent = `${Number(usage.cpu_pct || 0).toFixed(1)}%`;
    if (resRamVal) resRamVal.textContent = `${Number(usage.ram_mb || 0).toFixed(1)} MB`;
    if (Array.isArray(usage.history) && usage.history.length > 0) {
      metricsHistory = usage.history.slice(-40);
      metricsAnimStartMs = performance.now();
      scheduleGraphFrame();
    }
  }

  function drawResourceGraph(nowTs) {
    if (!resourceCanvas || !isHomeActive()) return false;
    const rect = resourceCanvas.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return false;

    const dpr = window.devicePixelRatio || 1;
    const w = Math.round(rect.width * dpr);
    const h = Math.round(rect.height * dpr);
    if (resourceCanvas.width !== w || resourceCanvas.height !== h) {
      resourceCanvas.width = w;
      resourceCanvas.height = h;
    }

    const ctx = resourceCanvas.getContext("2d");
    if (!ctx) return false;
    ctx.save();
    ctx.scale(dpr, dpr);
    const cw = rect.width;
    const ch = rect.height;
    ctx.clearRect(0, 0, cw, ch);

    const style = getComputedStyle(document.documentElement);
    const accent = style.getPropertyValue("--track-fill").trim() || "#F2F0EC";
    const mutedLine = style.getPropertyValue("--border").trim() || "rgba(255,255,255,0.12)";
    const secInk = style.getPropertyValue("--text-secondary").trim() || "rgba(255,255,255,0.55)";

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
      return false;
    }

    const rawProgress = Math.min(1, Math.max(0, (nowTs - metricsAnimStartMs) / 650));
    const eased = 1 - Math.pow(1 - rawProgress, 3);
    const maxPts = 40;
    const padY = 6;
    const plotH = ch - padY * 2;
    const stepX = cw / (maxPts - 1);
    const shiftX = (1 - eased) * stepX;

    const cpuCeiling = Math.max(
      15,
      Math.ceil(Math.max(...metricsHistory.map((p) => p.cpu_pct || 0)) * 1.3),
    );
    const ramVals = metricsHistory.map((p) => p.ram_mb || 0);
    const ramMin = Math.max(0, Math.min(...ramVals) - 12);
    const ramMax = Math.max(ramMin + 24, Math.max(...ramVals) + 12);

    const buildPoints = (getter, minV, maxV) => {
      const pts = [];
      const offset = maxPts - metricsHistory.length;
      for (let i = 0; i < metricsHistory.length; i++) {
        const x = (offset + i) * stepX + shiftX;
        const norm = Math.max(0, Math.min(1, (getter(metricsHistory[i]) - minV) / (maxV - minV)));
        pts.push({ x, y: padY + plotH * (1 - norm) });
      }
      return pts;
    };

    const strokeSmooth = (pts, strokeColor, fillAlpha, lineWidth) => {
      if (pts.length < 2) return;
      ctx.beginPath();
      ctx.moveTo(pts[0].x, pts[0].y);
      for (let i = 1; i < pts.length; i++) {
        const prev = pts[i - 1];
        const cur = pts[i];
        ctx.quadraticCurveTo(prev.x, prev.y, (prev.x + cur.x) / 2, (prev.y + cur.y) / 2);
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
    };

    strokeSmooth(buildPoints((p) => p.ram_mb || 0, ramMin, ramMax), secInk, 0.08, 1.35);
    strokeSmooth(buildPoints((p) => p.cpu_pct || 0, 0, cpuCeiling), accent, 0.16, 1.85);
    ctx.restore();
    return rawProgress < 1;
  }

  function scheduleGraphFrame() {
    if (graphRafId || !isHomeActive()) return;
    graphRafId = requestAnimationFrame((ts) => {
      graphRafId = 0;
      const keepGoing = drawResourceGraph(ts);
      if (keepGoing) scheduleGraphFrame();
    });
  }

  window.addEventListener("resize", () => {
    if (isHomeActive()) scheduleGraphFrame();
  });

  // Lightweight tick — only updates active scrubber, sleep countdown, or docked clock
  setInterval(() => {
    if (document.hidden) return;
    if (isHomeActive()) {
      if (currentState?.playback?.state === "playing" && !isDraggingScrub) {
        renderScrubber();
      }
      if ((currentState?.connected_devices || []).length > 0) {
        updateDockSvgClock();
      }
    }
    if (sleepEndsAtMs > 0) {
      renderSleepTimerPill();
    }
  }, 250);

  // Sidebar footer actions & GitHub Release Updater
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
  const STORE_PDP_URI = "ms-windows-store://pdp/?productid=9NN7L4MWN5ZV";
  let isStoreMsix = false;
  let latestReleaseUrl = "";
  let latestDownloadUrl = "";
  let latestChecksumUrl = "";
  let latestAssetName = "";
  let latestVersionStr = "";

  btnSidebarVersion?.addEventListener("click", () => {
    navigateTo("settings");
    switchSettingsTab("updates");
  });

  btnSidebarUpdate?.addEventListener("click", async () => {
    if (isStoreMsix) {
      invoke?.("open_external_url", { url: STORE_PDP_URI }).catch(() => {});
      return;
    }
    btnSidebarUpdate.classList.add("spinning");
    try {
      await runUpdateCheck(false, true);
    } finally {
      btnSidebarUpdate.classList.remove("spinning");
    }
  });

  btnSidebarExit?.addEventListener("click", () => {
    openConfirmModal(
      "Exit Solenne?",
      "This will close Solenne completely, including the background tray daemon and phone sync.",
      () => {
        invoke?.("quit_app").catch(() => {});
      },
    );
  });

  async function runUpdateCheck(silent = false, notifyToast = false) {
    if (!invoke) return;
    if (isStoreMsix) {
      await invoke("open_external_url", { url: STORE_PDP_URI }).catch(() => {});
      return;
    }
    if (!silent && btnCheckUpdate) {
      btnCheckUpdate.disabled = true;
      btnCheckUpdate.textContent = "Checking...";
    }
    if (!silent && updateStatusText) {
      updateStatusText.textContent = "Checking GitHub Releases (omkarnub/Solenne)...";
    }
    try {
      const info = await invoke("check_pc_update");
      if (info?.is_store_msix) {
        isStoreMsix = true;
        if (btnCheckUpdate) btnCheckUpdate.textContent = "Open Microsoft Store";
        if (updateStatusText) {
          updateStatusText.textContent = "Managed and updated through the Microsoft Store.";
        }
        btnInstallUpdate?.classList.add("hidden");
        return;
      }
      if (sidebarVerText && info?.current_version) {
        sidebarVerText.textContent = `v${info.current_version}`;
      }
      if (updateVersionPill && info?.current_version) {
        updateVersionPill.textContent = info.update_available
          ? `v${info.current_version} -> v${info.latest_version}`
          : `v${info.current_version}`;
      }
      sidebarUpdateDot?.classList.toggle("hidden", !info?.update_available);

      if (info?.update_available) {
        latestReleaseUrl = info.release_url || "https://github.com/omkarnub/Solenne/releases";
        latestDownloadUrl = info.download_url || "";
        latestChecksumUrl = info.checksum_url || "";
        latestAssetName = info.asset_name || "";
        latestVersionStr = info.latest_version || "";
        if (updateStatusText) {
          updateStatusText.textContent = `Update available: v${info.latest_version}`;
        }
        if (notifyToast) showAppToast(`Update available: v${info.latest_version}`);
        btnInstallUpdate?.classList.toggle("hidden", !latestDownloadUrl);
        btnOpenRelease?.classList.remove("hidden");
        if (updateNotesBox && info.release_notes) {
          updateNotesBox.textContent = info.release_notes;
          updateNotesBox.classList.remove("hidden");
        }
      } else {
        latestDownloadUrl = "";
        latestChecksumUrl = "";
        latestAssetName = "";
        latestVersionStr = "";
        if (updateStatusText) {
          updateStatusText.textContent = `You're up to date (v${info?.current_version || "1.0.0"}).`;
        }
        if (notifyToast) showAppToast(`Up to date · v${info?.current_version || "1.0.0"}`);
        btnInstallUpdate?.classList.add("hidden");
        btnOpenRelease?.classList.add("hidden");
        updateNotesBox?.classList.add("hidden");
      }
    } catch (err) {
      if (!silent && updateStatusText) {
        updateStatusText.textContent = `Could not check for updates (${err})`;
      }
      if (notifyToast) showAppToast("Could not reach GitHub Releases");
    } finally {
      if (!silent && btnCheckUpdate) {
        btnCheckUpdate.disabled = false;
        btnCheckUpdate.textContent = isStoreMsix ? "Open Microsoft Store" : "Check for Updates";
      }
    }
  }

  btnCheckUpdate?.addEventListener("click", () => runUpdateCheck(false));
  btnInstallUpdate?.addEventListener("click", async () => {
    if (!invoke) return;
    if (isStoreMsix) {
      await invoke("open_external_url", { url: STORE_PDP_URI }).catch(() => {});
      return;
    }
    if (!latestDownloadUrl) return;
    btnInstallUpdate.disabled = true;
    btnInstallUpdate.textContent = "Downloading...";
    updateProgressWrap?.classList.remove("hidden");
    if (updateProgressFill) updateProgressFill.style.transform = "scaleX(0)";
    if (updateProgressPct) updateProgressPct.textContent = "0%";
    if (updateProgressLabel) {
      updateProgressLabel.textContent = `Downloading Solenne v${latestVersionStr}...`;
    }
    try {
      await invoke("download_and_install_pc_update", {
        downloadUrl: latestDownloadUrl,
        version: latestVersionStr || "latest",
        checksumUrl: latestChecksumUrl || null,
        assetName: latestAssetName || null,
      });
      if (updateProgressLabel) updateProgressLabel.textContent = "Launching installer...";
      showAppToast("Launching installer...");
    } catch (err) {
      btnInstallUpdate.disabled = false;
      btnInstallUpdate.textContent = "Download & Install";
      if (updateProgressLabel) updateProgressLabel.textContent = `Install failed: ${err}`;
      showAppToast("Update verification or download failed");
    }
  });

  if (listen) {
    listen("update_download_progress", (ev) => {
      const p = ev?.payload;
      if (!p) return;
      const pct = Math.max(0, Math.min(100, Number(p.percent || 0)));
      updateProgressWrap?.classList.remove("hidden");
      if (updateProgressFill) updateProgressFill.style.transform = `scaleX(${pct / 100})`;
      if (updateProgressPct) updateProgressPct.textContent = `${pct}%`;
      if (updateProgressLabel && p.total > 0) {
        const mbDone = (p.downloaded / (1024 * 1024)).toFixed(1);
        const mbTot = (p.total / (1024 * 1024)).toFixed(1);
        updateProgressLabel.textContent = `Downloading v${latestVersionStr} (${mbDone} / ${mbTot} MB)`;
      }
    }).catch(() => {});
  }

  btnOpenRelease?.addEventListener("click", () => {
    if (invoke && latestReleaseUrl) {
      invoke("open_external_url", { url: latestReleaseUrl }).catch(() => {});
    }
  });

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

// ── Faces Preset Gallery ──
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
    "spirited away train", "yanagibashi canal", "shiganshina", "24h", "24_hour",
  ];

  let cachedIdbPromise = null;
  function openIdb() {
    if (cachedIdbPromise) return cachedIdbPromise;
    cachedIdbPromise = new Promise((resolve) => {
      if (typeof indexedDB === "undefined") {
        resolve(null);
        return;
      }
      const req = indexedDB.open("solenne_face_maker_db", 1);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains("presets")) {
          db.createObjectStore("presets", { keyPath: "id" });
        }
        if (!db.objectStoreNames.contains("meta")) {
          db.createObjectStore("meta", { keyPath: "key" });
        }
      };
      req.onsuccess = () => {
        const db = req.result;
        db.onclose = () => { cachedIdbPromise = null; };
        resolve(db);
      };
      req.onerror = () => {
        cachedIdbPromise = null;
        resolve(null);
      };
    });
    return cachedIdbPromise;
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

  function render() {
    const q = (searchEl?.value || "").trim().toLowerCase();
    const list = q
      ? allPresets.filter((p) =>
          `${p.name || ""} ${p.background?.displayName || ""} ${badgeFor(p)}`.toLowerCase().includes(q),
        )
      : allPresets;

    if (countEl) {
      countEl.textContent = `${list.length} preset${list.length === 1 ? "" : "s"}`;
    }
    updateSelLabel();
    grid.innerHTML = "";
    if (!list.length) {
      const empty = document.createElement("div");
      empty.className = "faces-empty";
      empty.textContent = q
        ? "No matching presets found."
        : "No presets saved yet. Open Face Studio to create one.";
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
      chk.setAttribute("aria-hidden", "true");
      chk.innerHTML =
        '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>';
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

      if (isSafeImageDataUrl(p.thumbnailDataUrl)) {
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
        if (Array.isArray(defs)) {
          defs.forEach((p) => {
            if (p?.id && !deletedIds.has(p.id)) map.set(p.id, p);
          });
        }
      }
    } catch (_) {}
    const userSaved = await readIdbPresets();
    userSaved.forEach((p) => {
      if (p?.id) map.set(p.id, p);
    });
    try {
      const rawCustom = await window.__TAURI__?.core?.invoke("list_custom_faces_meta");
      if (rawCustom) {
        const diskCustom = JSON.parse(rawCustom);
        if (Array.isArray(diskCustom)) {
          diskCustom.forEach((p) => {
            if (p?.id) map.set(p.id, p);
          });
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
    if (pushHideTimer) {
      clearTimeout(pushHideTimer);
      pushHideTimer = null;
    }
    pushWrap.hidden = !visible;
    const clamped = Math.max(0, Math.min(100, Math.round(pct)));
    if (pushFill) pushFill.style.transform = `scaleX(${clamped / 100})`;
    if (pushPct) pushPct.textContent = `${clamped}%`;
    if (pushStatus && label) pushStatus.textContent = label;
  }

  if (window.__TAURI__?.event?.listen) {
    window.__TAURI__.event
      .listen("faces-push-progress", (ev) => {
        const p = ev.payload || {};
        const label = p.stage || (p.total > 0 ? `Sending ${p.current} / ${p.total}…` : "Pushing…");
        setPushProgress(p.pct ?? 0, label, true);
      })
      .catch(() => {});
    window.__TAURI__.event
      .listen("custom-faces-updated", () => {
        loadFacesGallery();
      })
      .catch(() => {});
  }

  window.addEventListener("focus", () => {
    const clockView = document.getElementById("view-clock");
    if (clockView && !clockView.hidden && clockView.classList.contains("active")) {
      loadFacesGallery();
    }
  });

  pushBtn?.addEventListener("click", async () => {
    const selectedRaw = allPresets.filter((p) => selectedIds.has(p.id));
    if (!selectedRaw.length) return;
    const metaOnlyIds = selectedRaw.filter((p) => p._metaOnly).map((p) => p.id);
    const fullById = new Map();
    if (metaOnlyIds.length && window.__TAURI__?.core?.invoke) {
      try {
        const rawFull = await window.__TAURI__.core.invoke("get_custom_faces_by_ids", {
          ids: metaOnlyIds,
        });
        const parsed = JSON.parse(rawFull || "[]");
        if (Array.isArray(parsed)) parsed.forEach((f) => { if (f?.id) fullById.set(f.id, f); });
      } catch (_) {}
    }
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
        facesJson: payload,
      });
      const doneMsg =
        n > 0
          ? `Pushed ${chosen.length} face(s) to ${n} phone(s)`
          : `Saved ${chosen.length} face(s) for reconnect`;
      setPushProgress(100, doneMsg, true);
      pushBtn.textContent = n > 0 ? `Pushed to ${n} phone(s)` : "Saved for Phone";
      pushHideTimer = setTimeout(() => setPushProgress(0, "", false), 2400);
      setTimeout(() => {
        pushBtn.textContent = "Push to Phone";
        updateSelLabel();
      }, 2200);
    } catch (err) {
      console.error("[Solenne] Failed to push faces:", err);
      setPushProgress(0, "Push failed — check phone connection", true);
      pushBtn.textContent = "Push Failed";
      pushHideTimer = setTimeout(() => setPushProgress(0, "", false), 3000);
      setTimeout(() => {
        pushBtn.textContent = "Push to Phone";
        updateSelLabel();
      }, 2200);
    }
  });

  searchEl?.addEventListener("input", render);
  openBtn?.addEventListener("click", () => {
    window.__TAURI__?.core?.invoke("open_face_studio").catch(() => {});
  });
  document.querySelector('.nav-item[data-nav="clock"]')?.addEventListener("click", loadFacesGallery);

  loadFacesGallery();
})();
