(() => {
  const invoke = window.__TAURI__?.core?.invoke;

  const BG_PRESETS = [
    { id: "midnight", label: "Midnight", css: "linear-gradient(135deg, #0d1324 0%, #1d2948 52%, #0a0f1d 100%)" },
    { id: "sunset",   label: "Sunset",   css: "linear-gradient(135deg, #2b1025 0%, #6d2842 50%, #c96442 100%)" },
    { id: "aurora",   label: "Aurora",   css: "linear-gradient(135deg, #081c24 0%, #124854 50%, #2a245c 100%)" },
    { id: "custom",   label: "Custom",   css: "linear-gradient(135deg, #1e293b 0%, #0f172a 100%)" },
    { id: "black",    label: "Black",    css: "#000000" },
    { id: "photo",    label: "Photo",    css: "linear-gradient(135deg, #1b2232 0%, #0f1420 100%)" },
  ];

  const LIVE_BGS = [
    "01 fluid_morph.html",
    "02 tlou-part1-window-bg.html",
    "03 holo_mosaic.html",
    "04 tlou-part2-boat-bg.html",
    "05 gradient_ascii.html",
    "06 minecraft-meadow-bg.html",
    "07 denji-reze-coffee-bg.html",
    "08 ghost_fibers.html",
    "09 spirited-away-train-bg.html",
    "10 crt_warp.html",
    "11 your-name-comet-bg.html",
    "12 gradient_waves.html",
    "13 cyberpunk-edgerunners-moon-bg.html",
    "14 light_rays.html",
    "15 chainsawman-darkness-devil-bg.html",
    "16 aurora.html",
    "17 jujutsu-kaisen-bg.html",
    "18 orb.html",
    "19 death-note-l-bg.html",
    "20 ballpit.html",
    "21 naruto-dojutsu-bg.html",
    "22 topography_background.html",
    "23 demon-slayer-hinokami-bg.html",
    "24 evangelion-bg.html",
    "25 ink_ridges.html",
    "26 living-museum-art-bg.html",
    "27 16_9_pixel_art_kitchen_24_hour_loop.html",
    "28 16_9_sunlit_balcony_plant_24_hour_loop.html",
    "29 ridgeline_dither.html",
    "30 koi_pond_water.html",
    "31 weather_sky_shader.html",
    "32 after_the_rain_coastal_hydrangeas_dog.html",
    "33 alpine_meadow_pixel_art_background.html",
    "34 castle_valley_living_pixel_landscape.html",
    "35 cozy_winter_room_living_pixel_scene.html",
    "36 lakeside_wildflower_meadow_pixel_art_background.html",
    "37 sakura_dusk_alley_living_landscape_pixel_scene.html",
    "38 sakura_river_bridge_living_pixel_scene.html",
    "39 solenne_attack_on_titan_shiganshina_24h.html",
    "40 solenne_pixel_ramen_street_background.html",
    "41 solenne_yanagibashi_canal_night_background.html",
  ];

  const FONT_FAMILIES = [
    { id: "SF Pro Display",   label: "SF Pro",     multiWeight: true },
    { id: "Google Sans Flex", label: "Google Sans", multiWeight: true },
    { id: "Outfit",           label: "Outfit",     multiWeight: true },
    { id: "Redaction 50",     label: "Redaction",  multiWeight: true },
    { id: "Instrument Serif", label: "Serif",      multiWeight: false },
    { id: "Anton",            label: "Anton",      multiWeight: false },
    { id: "Lobster",          label: "Lobster",    multiWeight: false },
    { id: "Ndot 57",          label: "Ndot 57",    multiWeight: false },
  ];

  const CLOCK_SWATCHES = [
    "#ffffff", "#e2e8f0", "#fde68a", "#fca5a5",
    "#93c5fd", "#a7f3d0", "#d8b4fe", "#fdba74",
  ];

  const defaultState = () => ({
    orientation: "portrait",
    bg: {
      mode: "midnight",
      grad1: "#1e293b",
      grad2: "#0f172a",
      gradAngle: 135,
      photoDataUrl: null,
      photoZoom: 100,
      photoX: 0,
      photoY: 0,
      liveFile: null,
      blur: 0,
      dim: 14,
    },
    clock: {
      visible: true,
      xPct: 50,
      yPct: 28,
      font: "SF Pro Display",
      sizePct: 100,
      weight: 600,
      stretchY: 100,
      opacity: 100,
      surface: "solid", // "solid" | "glass"
      color: "#ffffff",
      use24h: true,
      showSeconds: false,
      showDate: true,
    },
  });

  let state = defaultState();
  const undoStack = [];
  const redoStack = [];
  let dirty = false;

  const $ = (id) => document.getElementById(id);

  function pushUndo() {
    undoStack.push(JSON.stringify(state));
    if (undoStack.length > 40) undoStack.shift();
    redoStack.length = 0;
    updateHistoryButtons();
  }

  function updateHistoryButtons() {
    $("btnUndo").disabled = undoStack.length === 0;
    $("btnRedo").disabled = redoStack.length === 0;
  }

  function markDirty() {
    dirty = true;
    $("saveStatus").textContent = "Unsaved";
  }

  function formatNow() {
    const d = new Date();
    let h = d.getHours();
    if (!state.clock.use24h) {
      h = h % 12;
      if (h === 0) h = 12;
    }
    const mm = String(d.getMinutes()).padStart(2, "0");
    const ss = String(d.getSeconds()).padStart(2, "0");
    const hh = String(h).padStart(2, "0");
    const timeStr = state.clock.showSeconds ? `${hh}:${mm}:${ss}` : `${hh}:${mm}`;
    const dateStr = d.toLocaleDateString(undefined, { weekday: "short", month: "short", day: "numeric" });
    return { timeStr, dateStr };
  }

  function render() {
    // Orientation
    const bezel = $("phoneBezel");
    bezel.classList.toggle("portrait", state.orientation === "portrait");
    bezel.classList.toggle("landscape", state.orientation === "landscape");
    $("btnPortrait").classList.toggle("active", state.orientation === "portrait");
    $("btnLandscape").classList.toggle("active", state.orientation === "landscape");

    // Background
    const bgLayer = $("bgLayer");
    const bgPhoto = $("bgPhoto");
    const bgLiveFrame = $("bgLiveFrame");
    const { bg } = state;

    if (bg.mode === "live" && bg.liveFile) {
      bgPhoto.classList.add("hidden");
      bgLayer.style.background = "#000";
      bgLiveFrame.classList.remove("hidden");
      if (bgLiveFrame.dataset.loadedFile !== bg.liveFile) {
        bgLiveFrame.dataset.loadedFile = bg.liveFile;
        bgLiveFrame.src = `bgs/${encodeURIComponent(bg.liveFile)}`;
      }
    } else {
      bgLiveFrame.classList.add("hidden");
      if (bgLiveFrame.dataset.loadedFile) {
        bgLiveFrame.dataset.loadedFile = "";
        bgLiveFrame.removeAttribute("src");
      }
      if (bg.mode === "photo" && bg.photoDataUrl) {
        bgLayer.style.background = "#000";
        bgPhoto.src = bg.photoDataUrl;
        bgPhoto.classList.remove("hidden");
        bgPhoto.style.transform = `translate(${bg.photoX}px, ${bg.photoY}px) scale(${bg.photoZoom / 100})`;
      } else {
        bgPhoto.classList.add("hidden");
        if (bg.mode === "custom") {
          bgLayer.style.background = `linear-gradient(${bg.gradAngle}deg, ${bg.grad1} 0%, ${bg.grad2} 100%)`;
        } else {
          const preset = BG_PRESETS.find((p) => p.id === bg.mode) || BG_PRESETS[0];
          bgLayer.style.background = preset.css;
        }
      }
    }
    bgLayer.style.filter = bg.mode === "black" ? "none" : `blur(${bg.blur}px)`;
    $("dimLayer").style.opacity = bg.mode === "black" ? 0 : (bg.dim / 100);

    // Background inspector visibility
    $("customGradGroup").classList.toggle("hidden", bg.mode !== "custom");
    $("photoGroup").classList.toggle("hidden", bg.mode !== "photo");
    $("bgAdjustGroup").classList.toggle("hidden", bg.mode === "black");
    $("gradColor1").value = bg.grad1;
    $("gradColor2").value = bg.grad2;
    $("rngGradAngle").value = bg.gradAngle;
    $("valGradAngle").textContent = `${bg.gradAngle}°`;
    $("rngPhotoZoom").value = bg.photoZoom;
    $("valPhotoZoom").textContent = `${bg.photoZoom}%`;
    $("rngBlur").value = bg.blur;
    $("valBlur").textContent = `${bg.blur} px`;
    $("rngDim").value = bg.dim;
    $("valDim").textContent = `${bg.dim}%`;

    document.querySelectorAll(".preset-tile").forEach((el) => {
      el.classList.toggle("active", el.dataset.bg === bg.mode);
    });
    document.querySelectorAll(".live-bg-item").forEach((el) => {
      el.classList.toggle("active", bg.mode === "live" && el.dataset.file === bg.liveFile);
    });

    // Clock
    const { clock } = state;
    const clockBox = $("clockBox");
    clockBox.classList.toggle("hidden", !clock.visible);
    $("chkShowClock").checked = clock.visible;
    $("clockControlsWrap").classList.toggle("hidden", !clock.visible);

    const { timeStr, dateStr } = formatNow();
    const clockTime = $("clockTime");
    const clockDate = $("clockDate");
    clockTime.textContent = timeStr;
    clockDate.textContent = dateStr;
    clockDate.classList.toggle("hidden", !clock.showDate);

    clockBox.style.left = `${clock.xPct}%`;
    clockBox.style.top = `${clock.yPct}%`;
    clockBox.style.opacity = clock.opacity / 100;

    const basePx = state.orientation === "landscape" ? 84 : 68;
    const sizePx = Math.round(basePx * (clock.sizePct / 100));
    clockTime.style.fontFamily = `"${clock.font}", "SF Pro Display", sans-serif`;
    clockTime.style.fontSize = `${sizePx}px`;
    clockTime.style.fontWeight = clock.weight;
    clockTime.style.transform = `scaleY(${clock.stretchY / 100})`;
    clockDate.style.fontFamily = `"${clock.font}", "SF Pro Display", sans-serif`;

    const isGlass = clock.surface === "glass";
    clockTime.classList.toggle("glass", isGlass);
    if (!isGlass) {
      clockTime.style.color = clock.color;
      clockTime.style.webkitTextStroke = "0px transparent";
      clockTime.style.background = "none";
      clockTime.style.filter = "none";
    } else {
      clockTime.style.color = "transparent";
      clockTime.style.background = `linear-gradient(180deg, ${hexToRgba(clock.color, 0.58)} 0%, ${hexToRgba(clock.color, 0.22)} 52%, ${hexToRgba(clock.color, 0.46)} 100%)`;
      clockTime.style.webkitBackgroundClip = "text";
      clockTime.style.backgroundClip = "text";
      clockTime.style.webkitTextStroke = "1.5px rgba(255,255,255,0.78)";
      clockTime.style.filter = "drop-shadow(0 3px 10px rgba(0,0,0,0.28))";
    }

    // Clock inspector sync
    const fontMeta = FONT_FAMILIES.find((f) => f.id === clock.font) || FONT_FAMILIES[0];
    $("weightRow").classList.toggle("hidden", !fontMeta.multiWeight);
    $("rngClockSize").value = clock.sizePct;
    $("valClockSize").textContent = `${clock.sizePct}%`;
    $("rngClockWeight").value = clock.weight;
    $("valClockWeight").textContent = `${clock.weight}`;
    $("rngStretchY").value = clock.stretchY;
    $("valStretchY").textContent = `${(clock.stretchY / 100).toFixed(2)}×`;
    $("rngClockOpacity").value = clock.opacity;
    $("valClockOpacity").textContent = `${clock.opacity}%`;
    $("btnModeSolid").classList.toggle("active", !isGlass);
    $("btnModeGlass").classList.toggle("active", isGlass);
    $("chip24h").classList.toggle("active", clock.use24h);
    $("chipSeconds").classList.toggle("active", clock.showSeconds);
    $("chipDate").classList.toggle("active", clock.showDate);

    document.querySelectorAll(".font-tile").forEach((el) => {
      el.classList.toggle("active", el.dataset.font === clock.font);
      const prev = el.querySelector(".font-preview");
      if (prev) prev.textContent = timeStr.slice(0, 5);
    });
    document.querySelectorAll(".swatch-dot").forEach((el) => {
      el.classList.toggle("active", el.dataset.color === clock.color);
    });
  }

  function hexToRgba(hex, alpha) {
    const clean = hex.replace("#", "");
    const n = parseInt(clean.length === 3 ? clean.split("").map((c) => c + c).join("") : clean, 16);
    const r = (n >> 16) & 255;
    const g = (n >> 8) & 255;
    const b = n & 255;
    return `rgba(${r}, ${g}, ${b}, ${alpha})`;
  }

  // Build static preset tiles, fonts & swatches
  function buildControls() {
    const bgGrid = $("bgPresetGrid");
    BG_PRESETS.forEach((p) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "preset-tile";
      btn.dataset.bg = p.id;
      btn.style.background = p.css;
      btn.textContent = p.label;
      btn.addEventListener("click", () => {
        pushUndo();
        state.bg.mode = p.id;
        if (p.id === "photo" && !state.bg.photoDataUrl) {
          $("photoFileInput").click();
        }
        markDirty();
        render();
      });
      bgGrid.appendChild(btn);
    });

    const liveList = $("liveBgList");
    $("liveBgCount").textContent = `(${LIVE_BGS.length})`;
    LIVE_BGS.forEach((file) => {
      const m = file.match(/^(\d+)\s+(.+)\.html$/i);
      const num = m ? m[1] : "";
      const name = m ? m[2] : file.replace(/\.html$/i, "");
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "live-bg-item";
      btn.dataset.file = file;
      btn.title = file;
      btn.innerHTML = `<span class="live-bg-num">${num}</span><span class="live-bg-name">${name}</span>`;
      btn.addEventListener("click", () => {
        pushUndo();
        state.bg.mode = "live";
        state.bg.liveFile = file;
        markDirty();
        render();
      });
      liveList.appendChild(btn);
    });

    const fontGrid = $("fontGrid");
    FONT_FAMILIES.forEach((f) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "font-tile";
      btn.dataset.font = f.id;
      btn.innerHTML = `<span class="font-preview" style="font-family:'${f.id}',sans-serif">17:34</span><span class="font-name">${f.label}</span>`;
      btn.addEventListener("click", () => {
        pushUndo();
        state.clock.font = f.id;
        markDirty();
        render();
      });
      fontGrid.appendChild(btn);
    });

    const swRow = $("clockSwatches");
    CLOCK_SWATCHES.forEach((hex) => {
      const dot = document.createElement("button");
      dot.type = "button";
      dot.className = "swatch-dot";
      dot.dataset.color = hex;
      dot.style.background = hex;
      dot.addEventListener("click", () => {
        pushUndo();
        state.clock.color = hex;
        markDirty();
        render();
      });
      swRow.appendChild(dot);
    });
  }

  // Wire Tabs & Inputs
  function wireEvents() {
    document.querySelectorAll(".tab-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const t = btn.dataset.tab;
        document.querySelectorAll(".tab-btn").forEach((b) => b.classList.toggle("active", b.dataset.tab === t));
        document.querySelectorAll(".tab-pane").forEach((p) => p.classList.toggle("active", p.id === `pane-${t}`));
      });
    });

    $("btnPortrait").onclick = () => { state.orientation = "portrait"; render(); };
    $("btnLandscape").onclick = () => { state.orientation = "landscape"; render(); };

    $("btnUndo").onclick = () => {
      if (!undoStack.length) return;
      redoStack.push(JSON.stringify(state));
      state = JSON.parse(undoStack.pop());
      updateHistoryButtons();
      markDirty();
      render();
    };
    $("btnRedo").onclick = () => {
      if (!redoStack.length) return;
      undoStack.push(JSON.stringify(state));
      state = JSON.parse(redoStack.pop());
      updateHistoryButtons();
      markDirty();
      render();
    };

    window.addEventListener("keydown", (e) => {
      if (e.ctrlKey && e.key.toLowerCase() === "z") { e.preventDefault(); $("btnUndo").click(); }
      if (e.ctrlKey && e.key.toLowerCase() === "y") { e.preventDefault(); $("btnRedo").click(); }
      if (e.ctrlKey && e.key.toLowerCase() === "s") { e.preventDefault(); saveDraft(); }
    });

    // Window controls (Close DESTROYS the Face Studio window to free 100% RAM/CPU)
    $("btnStudioMin").onclick = () => invoke?.("minimize_face_studio");
    $("btnStudioMax").onclick = () => invoke?.("toggle_maximize_face_studio");
    $("btnStudioClose").onclick = () => invoke?.("close_face_studio");
    $("btnSaveDraft").onclick = () => saveDraft();

    // Background controls
    $("gradColor1").oninput = (e) => { state.bg.grad1 = e.target.value; markDirty(); render(); };
    $("gradColor2").oninput = (e) => { state.bg.grad2 = e.target.value; markDirty(); render(); };
    $("rngGradAngle").oninput = (e) => { state.bg.gradAngle = +e.target.value; markDirty(); render(); };
    $("rngPhotoZoom").oninput = (e) => { state.bg.photoZoom = +e.target.value; markDirty(); render(); };
    $("rngBlur").oninput = (e) => { state.bg.blur = +e.target.value; markDirty(); render(); };
    $("rngDim").oninput = (e) => { state.bg.dim = +e.target.value; markDirty(); render(); };

    $("btnPickPhoto").onclick = () => $("photoFileInput").click();
    $("btnResetPhoto").onclick = () => {
      pushUndo();
      state.bg.photoZoom = 100; state.bg.photoX = 0; state.bg.photoY = 0;
      markDirty(); render();
    };
    $("photoFileInput").onchange = (e) => {
      const file = e.target.files?.[0];
      if (file) loadPhotoFile(file);
    };

    // Drag & drop photo onto phone frame
    const screen = $("phoneScreen");
    screen.addEventListener("dragover", (e) => { e.preventDefault(); $("dropOverlay").classList.remove("hidden"); });
    screen.addEventListener("dragleave", () => $("dropOverlay").classList.add("hidden"));
    screen.addEventListener("drop", (e) => {
      e.preventDefault();
      $("dropOverlay").classList.add("hidden");
      const file = e.dataTransfer?.files?.[0];
      if (file && file.type.startsWith("image/")) loadPhotoFile(file);
    });

    // Clock controls
    $("chkShowClock").onchange = (e) => { pushUndo(); state.clock.visible = e.target.checked; markDirty(); render(); };
    $("rngClockSize").oninput = (e) => { state.clock.sizePct = +e.target.value; markDirty(); render(); };
    $("rngClockWeight").oninput = (e) => { state.clock.weight = +e.target.value; markDirty(); render(); };
    $("rngStretchY").oninput = (e) => { state.clock.stretchY = +e.target.value; markDirty(); render(); };
    $("rngClockOpacity").oninput = (e) => { state.clock.opacity = +e.target.value; markDirty(); render(); };
    $("btnModeSolid").onclick = () => { pushUndo(); state.clock.surface = "solid"; markDirty(); render(); };
    $("btnModeGlass").onclick = () => { pushUndo(); state.clock.surface = "glass"; markDirty(); render(); };
    $("chip24h").onclick = () => { state.clock.use24h = !state.clock.use24h; markDirty(); render(); };
    $("chipSeconds").onclick = () => { state.clock.showSeconds = !state.clock.showSeconds; markDirty(); render(); };
    $("chipDate").onclick = () => { state.clock.showDate = !state.clock.showDate; markDirty(); render(); };
    $("chipCenter").onclick = () => {
      pushUndo();
      state.clock.xPct = 50;
      state.clock.yPct = state.orientation === "landscape" ? 50 : 28;
      markDirty(); render();
    };

    // Direct mouse drag for clock + stretch handle
    const clockBox = $("clockBox");
    const stretchHandle = $("stretchHandle");

    clockBox.addEventListener("pointerdown", (e) => {
      if (e.target === stretchHandle) return;
      e.preventDefault();
      pushUndo();
      clockBox.classList.add("dragging");
      const rect = screen.getBoundingClientRect();
      const startX = e.clientX;
      const startY = e.clientY;
      const origX = state.clock.xPct;
      const origY = state.clock.yPct;

      const onMove = (ev) => {
        let nx = origX + ((ev.clientX - startX) / rect.width) * 100;
        let ny = origY + ((ev.clientY - startY) / rect.height) * 100;
        nx = Math.max(12, Math.min(88, nx));
        ny = Math.max(10, Math.min(90, ny));
        const snapX = Math.abs(nx - 50) < 2.2;
        const snapY = Math.abs(ny - 50) < 2.2;
        if (snapX) nx = 50;
        if (snapY) ny = 50;
        $("snapV").classList.toggle("hidden", !snapX);
        $("snapH").classList.toggle("hidden", !snapY);
        state.clock.xPct = nx;
        state.clock.yPct = ny;
        markDirty();
        render();
      };
      const onUp = () => {
        clockBox.classList.remove("dragging");
        $("snapV").classList.add("hidden");
        $("snapH").classList.add("hidden");
        window.removeEventListener("pointermove", onMove);
        window.removeEventListener("pointerup", onUp);
      };
      window.addEventListener("pointermove", onMove);
      window.addEventListener("pointerup", onUp);
    });

    stretchHandle.addEventListener("pointerdown", (e) => {
      e.preventDefault();
      e.stopPropagation();
      pushUndo();
      const startX = e.clientX;
      const startY = e.clientY;
      const origSize = state.clock.sizePct;
      const origStretch = state.clock.stretchY;

      const onMove = (ev) => {
        const dx = ev.clientX - startX;
        const dy = ev.clientY - startY;
        state.clock.sizePct = Math.round(Math.max(60, Math.min(180, origSize + dx * 0.45)));
        state.clock.stretchY = Math.round(Math.max(70, Math.min(220, origStretch + dy * 0.65)));
        markDirty();
        render();
      };
      const onUp = () => {
        window.removeEventListener("pointermove", onMove);
        window.removeEventListener("pointerup", onUp);
      };
      window.addEventListener("pointermove", onMove);
      window.addEventListener("pointerup", onUp);
    });
  }

  function loadPhotoFile(file) {
    const reader = new FileReader();
    reader.onload = () => {
      pushUndo();
      state.bg.mode = "photo";
      state.bg.photoDataUrl = reader.result;
      state.bg.photoZoom = 100;
      state.bg.photoX = 0;
      state.bg.photoY = 0;
      markDirty();
      render();
    };
    reader.readAsDataURL(file);
  }

  async function saveDraft() {
    try {
      if (invoke) {
        await invoke("save_face_studio_draft", { json: JSON.stringify(state) });
      }
      dirty = false;
      $("saveStatus").textContent = "Saved";
    } catch (err) {
      $("saveStatus").textContent = "Save failed";
      console.error(err);
    }
  }

  async function loadDraft() {
    try {
      if (invoke) {
        const raw = await invoke("load_face_studio_draft");
        if (raw && raw.trim().startsWith("{")) {
          const parsed = JSON.parse(raw);
          state = {
            ...defaultState(),
            ...parsed,
            bg: { ...defaultState().bg, ...(parsed.bg || {}) },
            clock: { ...defaultState().clock, ...(parsed.clock || {}) },
          };
        }
      }
    } catch (_) {
      // fresh default draft
    }
  }

  buildControls();
  wireEvents();
  loadDraft().then(() => {
    render();
    setInterval(render, 1000);
  });
})();
