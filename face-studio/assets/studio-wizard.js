/* ============================================================================
   Solenne Face Studio — Step-by-Step Beginner Wizard Controller
   Uses the exact shared faces-core renderer (SFM.Effects, SFM.Widgets, SFM.Background).
   ============================================================================ */
(function () {
  const STEP_HINTS = [
    "Step 1 of 5 · Choose a background",
    "Step 2 of 5 · Style your clock",
    "Step 3 of 5 · Configure or skip the date",
    "Step 4 of 5 · Add an optional minimal widget",
    "Step 5 of 5 · Save or push to phone"
  ];
  const SWATCHES = ["#ffffff", "#f5f0e6", "#93c5fd", "#fde68a", "#fca5a5", "#1a1a1a"];
  const STORAGE_KEY = "solenne_wz_library_v1";
  const BRIDGE_PORT = (Number.isInteger(window.__SOLENNE_BRIDGE_PORT__) && window.__SOLENNE_BRIDGE_PORT__ >= 1 && window.__SOLENNE_BRIDGE_PORT__ <= 65535)
    ? window.__SOLENNE_BRIDGE_PORT__
    : 9444;
  const PC_BRIDGE = `http://127.0.0.1:${BRIDGE_PORT}`;
  const MAX_IMAGE_OR_HTML_BYTES = 10 * 1024 * 1024;
  const MAX_VIDEO_BYTES = 25 * 1024 * 1024;
  const MAX_FONT_BYTES = 5 * 1024 * 1024; // Reserved for custom font upload validation

  function isSafeImageDataUrl(url) {
    return typeof url === "string" && /^data:image\/(?:png|jpe?g|webp|gif|bmp|avif);base64,[A-Za-z0-9+/=\s]+$/i.test(url);
  }

  function isSafeVideoDataUrl(url) {
    return typeof url === "string" && /^data:video\/(?:mp4|webm|ogg|quicktime);base64,[A-Za-z0-9+/=\s]+$/i.test(url);
  }

  function isSafeCustomFontUrl(url) {
    if (typeof url !== "string" || !url.length || url.length > 512) return false;
    if (/[\s"'\\()<>%;{}\x00-\x1f\x7f]/.test(url) || url.includes("..")) return false;
    return /^\/custom-fonts\/[A-Za-z0-9._-]+\.(?:ttf|otf|woff2?)$/i.test(url);
  }

  function isSafeFontName(name) {
    if (SFM.Security && typeof SFM.Security.isSafeFontName === "function") {
      return SFM.Security.isSafeFontName(name);
    }
    return typeof name === "string" && /^[a-zA-Z0-9 _-]{1,64}$/.test(name);
  }

  function safeFontId(id) {
    if (SFM.Security && typeof SFM.Security.safeId === "function") {
      return SFM.Security.safeId(id, "custom");
    }
    return (typeof id === "string" && /^[a-zA-Z0-9_-]{1,64}$/.test(id)) ? id : `custom_${Date.now()}`;
  }

  function bytesToBase64(bytes) {
    let bin = "";
    const chunk = 0x8000;
    for (let i = 0; i < bytes.length; i += chunk) {
      bin += String.fromCharCode(...bytes.subarray(i, i + chunk));
    }
    return btoa(bin);
  }

  function fsHeaders(extra = {}) {
    const h = Object.assign({}, extra);
    if (window.__SOLENNE_FS_TOKEN__) {
      h["X-Solenne-Token"] = window.__SOLENNE_FS_TOKEN__;
    }
    return h;
  }

  function bridgeHeaders(extra = {}) {
    const h = Object.assign({}, extra);
    if (window.__SOLENNE_BRIDGE_TOKEN__) {
      h["X-Solenne-Token"] = window.__SOLENNE_BRIDGE_TOKEN__;
    }
    return h;
  }

  let step = 0;
  let orient = "landscape";
  let lastBgKey = "";
  let editingId = null;
  let previewRaf = 0;

  const state = createDefaultState();

  function createDefaultState() {
    const firstScene = (SFM.SAMPLE_BACKGROUNDS && SFM.SAMPLE_BACKGROUNDS[0]) || {
      path: "bgs/01 fluid_morph.html", name: "01 · Fluid Morph"
    };
    return {
      name: "My Custom Face",
      bg: { sourceType: "sample", entryPath: firstScene.path, displayName: firstScene.name, dim: 15, blur: 0 },
      clock: {
        layout: "center", fontId: "instrument_serif", fontSize: 52,
        x: 50, y: 44, color: "#ffffff", hour24: false, showSeconds: false, colonBlink: false
      },
      date: {
        enabled: true, format: "EEE_MMM_d", fontId: "outfit",
        fontSize: 3.6, x: 50, y: 15, color: "#ffffff", uppercase: true
      },
      widget: {
        key: "weather:telemetry", x: 50, y: 80, w: 62, h: 18
      }
    };
  }

  const $ = (id) => document.getElementById(id);
  const bgStage = $("wzBgStage");
  const bgIframe = $("wzBgIframe");
  const layersEl = $("wzLayers");
  const screenEl = $("wzScreen");
  const deviceEl = $("wzDevice");

  SFM.Background.init({ iframe: bgIframe, stage: bgStage });
  SFM.Widgets.setLiveData({
    weather: { temp: "22°", cond: "Clear", icon: "◐", hi: "26°", lo: "16°", hum: "48%", wind: "8 km/h", city: "Tokyo" },
    battery: { phone: 82, pc: 94, buds: 68, charging: false },
    music: { title: "Afterthought", artist: "Tame Impala", elapsed: "1:42", pct: 46 },
    pcTelemetry: { cpu: 34, cpuTemp: 52, gpu: 61, gpuTemp: 64, ramPct: 48, ramText: "15.4G" }
  });

  function computeU() {
    const r = screenEl.getBoundingClientRect();
    const u = Math.max(1.2, Math.min(r.width || 720, r.height || 320) / 100);
    screenEl.style.setProperty("--u", u.toFixed(2) + "px");
    return u;
  }

  function populateFonts(sel) {
    sel.innerHTML = "";
    for (const f of SFM.BUILTIN_FONTS || []) {
      const opt = document.createElement("option");
      opt.value = f.id;
      opt.textContent = f.name;
      sel.appendChild(opt);
    }
  }

  function renderSceneGrid() {
    const grid = $("wzSceneGrid");
    grid.innerHTML = "";
    for (const s of SFM.SAMPLE_BACKGROUNDS || []) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "wz-scene-btn" + (state.bg.entryPath === s.path ? " active" : "");
      btn.textContent = s.name.replace(/^\d+\s*[·\-]?\s*/, "");
      btn.title = s.name;
      btn.onclick = () => {
        state.bg = Object.assign({}, state.bg, { sourceType: "sample", entryPath: s.path, displayName: s.name, dataUrl: null });
        grid.querySelectorAll(".wz-scene-btn").forEach((b) => b.classList.remove("active"));
        btn.classList.add("active");
        renderPreview();
      };
      grid.appendChild(btn);
    }
  }

  function buildClockLayer() {
    const fx = SFM.defaultEffects();
    fx.fillColor = state.clock.color;
    fx.shadows = [{ enabled: true, x: 0, y: 0.6, blur: 2.6, color: "#000000", opacity: 0.35 }];
    return {
      id: "layer_clock", type: "clock", name: "Clock", visible: true, locked: false,
      x: state.clock.x, y: state.clock.y, w: orient === "portrait" ? 86 : 74, h: orient === "portrait" ? 22 : 48,
      rotation: 0, opacity: 1, blendMode: "normal",
      layout: state.clock.layout, align: state.clock.layout === "left" ? "left" : state.clock.layout === "right" ? "right" : "center",
      fontId: state.clock.fontId, fontVariant: "500",
      fontSize: orient === "portrait" ? Math.min(34, state.clock.fontSize * 0.52) : state.clock.fontSize,
      letterSpacing: 0.01, lineHeight: 0.96,
      hour24: state.clock.hour24, showSeconds: state.clock.showSeconds,
      leadingZero: true, colonStyle: "colon", colonBlink: state.clock.colonBlink,
      parts: {}, effects: fx
    };
  }

  function buildDateLayer() {
    if (!state.date.enabled) return null;
    const fx = SFM.defaultEffects();
    fx.fillColor = state.date.color;
    fx.shadows = [{ enabled: true, x: 0, y: 0.4, blur: 1.8, color: "#000000", opacity: 0.4 }];
    return {
      id: "layer_date", type: "date", name: "Date", visible: true, locked: false,
      x: state.date.x, y: state.date.y, w: 64, h: 8, rotation: 0, opacity: 0.88, blendMode: "normal",
      format: state.date.format, uppercase: state.date.uppercase,
      fontId: state.date.fontId, fontVariant: "500",
      fontSize: state.date.fontSize, letterSpacing: 0.18, lineHeight: 1.1, align: "center",
      effects: fx
    };
  }

  function buildWidgetLayer() {
    if (!state.widget.key || state.widget.key === "none") return null;
    const [widgetType, variant] = state.widget.key.split(":");
    return {
      id: "layer_widget", type: "widget", name: widgetType, visible: true, locked: false,
      widgetType, variant: variant || "minimal",
      x: state.widget.x, y: state.widget.y, w: orient === "portrait" ? Math.max(76, state.widget.w) : state.widget.w,
      h: orient === "portrait" ? 13 : state.widget.h,
      rotation: 0, opacity: 1, blendMode: "normal",
      material: "frost", appearance: "dark", tintColor: "#0a0e16", tintOpacity: 0.34,
      cornerRadius: 4.4, borderWidth: 0.2, borderColor: "#ffffff", borderOpacity: 0.16,
      shadowStrength: 0.32, textColor: "#ffffff", fontId: "outfit", fontVariant: "500",
      padding: 2.0, fontSize: 3.4, dataRequirements: [widgetType]
    };
  }

  function renderPreview() {
    const u = computeU();
    const bgKey = state.bg.sourceType === "media"
      ? "media:" + (state.bg.displayName || "") + ":" + (state.bg.dataUrl ? state.bg.dataUrl.length : 0)
      : "bg:" + (state.bg.entryPath || "");
    if (bgKey !== lastBgKey) {
      lastBgKey = bgKey;
      SFM.Background.load(state.bg);
    }
    const adj = Object.assign(SFM.defaultBgAdjust(), { dim: state.bg.dim, blur: state.bg.blur });
    SFM.Background.applyTransformAndAdjust(SFM.defaultBgTransform(), adj, SFM.defaultBgOverlays(), u);

    const now = new Date();
    const layers = [buildDateLayer(), buildClockLayer(), buildWidgetLayer()].filter(Boolean);
    layersEl.innerHTML = "";
    for (const layer of layers) {
      const node = document.createElement("div");
      node.className = "canvas-layer";
      node.dataset.layerId = layer.id;
      node.style.left = layer.x + "%";
      node.style.top = layer.y + "%";
      node.style.width = layer.w + "%";
      node.style.height = layer.h + "%";
      node.style.opacity = String(layer.opacity);
      node.style.transform = "translate(-50%, -50%)";
      const inner = document.createElement("div");
      inner.className = layer.type === "widget" ? "layer-inner widget-inner" : "layer-inner";
      node.appendChild(inner);
      layersEl.appendChild(node);
      if (layer.type === "clock") SFM.Effects.renderClockInto(inner, layer, now, u, []);
      else if (layer.type === "date") SFM.Effects.renderTextOrDateInto(inner, layer, now, u, []);
      else if (layer.type === "widget") SFM.Widgets.renderInto(inner, layer, now, u, []);
    }
  }

  function scheduleRenderPreview() {
    if (previewRaf) return;
    previewRaf = requestAnimationFrame(() => {
      previewRaf = 0;
      renderPreview();
    });
  }

  function applyBgAdjustFast() {
    const u = computeU();
    const adj = Object.assign(SFM.defaultBgAdjust(), { dim: state.bg.dim, blur: state.bg.blur });
    SFM.Background.applyTransformAndAdjust(SFM.defaultBgTransform(), adj, SFM.defaultBgOverlays(), u);
  }

  function applyLayerPosFast(layerId, x, y, w) {
    const node = layersEl.querySelector(`.canvas-layer[data-layer-id="${layerId}"]`);
    if (!node) {
      scheduleRenderPreview();
      return;
    }
    if (typeof x === "number") node.style.left = x + "%";
    if (typeof y === "number") node.style.top = y + "%";
    if (typeof w === "number") node.style.width = (orient === "portrait" ? Math.max(76, w) : w) + "%";
  }

  function compressImageDataUrl(rawDataUrl, maxEdge = 1600, quality = 0.88) {
    return new Promise((resolve) => {
      if (!isSafeImageDataUrl(rawDataUrl)) return resolve(null);
      const img = new Image();
      img.onload = () => {
        try {
          const w = img.naturalWidth || img.width || 0;
          const h = img.naturalHeight || img.height || 0;
          if (!w || !h) return resolve(rawDataUrl);
          const scale = Math.min(1, maxEdge / Math.max(w, h));
          const tw = Math.max(1, Math.round(w * scale));
          const th = Math.max(1, Math.round(h * scale));
          const cv = document.createElement("canvas");
          cv.width = tw;
          cv.height = th;
          const ctx = cv.getContext("2d");
          if (!ctx) return resolve(rawDataUrl);
          ctx.drawImage(img, 0, 0, tw, th);
          resolve(cv.toDataURL("image/jpeg", quality));
        } catch (_) {
          resolve(rawDataUrl);
        }
      };
      img.onerror = () => resolve(rawDataUrl);
      img.src = rawDataUrl;
    });
  }

  function fetchWithTimeout(url, options = {}, timeoutMs = 8000) {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), timeoutMs);
    return fetch(url, Object.assign({}, options, { signal: ctrl.signal }))
      .finally(() => clearTimeout(timer));
  }

  function generateLightThumbnail() {
    return new Promise((resolve) => {
      let settled = false;
      const done = (val) => { if (!settled) { settled = true; resolve(val); } };
      setTimeout(() => done(null), 1500);

      try {
        const W = 360, H = 180;
        const cv = document.createElement("canvas");
        cv.width = W;
        cv.height = H;
        const ctx = cv.getContext("2d");
        if (!ctx) return done(null);

        const drawForeground = () => {
          try {
            const dimAlpha = Math.max(0, Math.min(0.85, (state.bg.dim || 0) / 100));
            if (dimAlpha > 0) {
              ctx.fillStyle = `rgba(0,0,0,${dimAlpha.toFixed(2)})`;
              ctx.fillRect(0, 0, W, H);
            }

            const now = new Date();
            const hh = state.clock.hour24 ? now.getHours() : ((now.getHours() % 12) || 12);
            const mm = String(now.getMinutes()).padStart(2, "0");
            const timeStr = `${String(hh).padStart(2, "0")}:${mm}`;

            ctx.save();
            ctx.textAlign = state.clock.layout === "left" ? "left" : state.clock.layout === "right" ? "right" : "center";
            ctx.textBaseline = "middle";
            ctx.shadowColor = "rgba(0,0,0,0.45)";
            ctx.shadowBlur = 8;
            ctx.shadowOffsetY = 2;

            if (state.date.enabled) {
              const days = ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"];
              const mons = ["JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"];
              const dateStr = `${days[now.getDay()]} ${mons[now.getMonth()]} ${now.getDate()}`;
              ctx.fillStyle = state.date.color || "#ffffff";
              ctx.globalAlpha = 0.85;
              ctx.font = `600 11px "Outfit", system-ui, sans-serif`;
              ctx.fillText(dateStr, (state.date.x / 100) * W, (state.date.y / 100) * H);
              ctx.globalAlpha = 1;
            }

            const fontObj = (SFM.BUILTIN_FONTS || []).find((f) => f.id === state.clock.fontId);
            const fontFamily = (fontObj && fontObj.family) || "system-ui, sans-serif";
            const pxSize = Math.max(24, Math.min(68, Math.round((state.clock.fontSize || 52) * 0.92)));
            ctx.fillStyle = state.clock.color || "#ffffff";
            ctx.font = `600 ${pxSize}px ${fontFamily}`;
            const cx = (state.clock.x / 100) * W;
            const cy = (state.clock.y / 100) * H;
            if (state.clock.layout === "stacked_center") {
              ctx.fillText(String(hh).padStart(2, "0"), cx, cy - pxSize * 0.44);
              ctx.fillText(mm, cx, cy + pxSize * 0.44);
            } else {
              ctx.fillText(timeStr, cx, cy);
            }
            ctx.restore();

            if (state.widget.key && state.widget.key !== "none") {
              const wx = (state.widget.x / 100) * W;
              const wy = (state.widget.y / 100) * H;
              const ww = Math.min(W * 0.72, Math.max(88, (state.widget.w / 100) * W));
              const wh = 22;
              const rx = wx - ww / 2, ry = wy - wh / 2, r = wh / 2;
              ctx.save();
              ctx.fillStyle = "rgba(14,16,22,0.52)";
              ctx.strokeStyle = "rgba(255,255,255,0.18)";
              ctx.lineWidth = 1;
              ctx.beginPath();
              ctx.moveTo(rx + r, ry);
              ctx.arcTo(rx + ww, ry, rx + ww, ry + wh, r);
              ctx.arcTo(rx + ww, ry + wh, rx, ry + wh, r);
              ctx.arcTo(rx, ry + wh, rx, ry, r);
              ctx.arcTo(rx, ry, rx + ww, ry, r);
              ctx.closePath();
              ctx.fill();
              ctx.stroke();
              ctx.fillStyle = "rgba(255,255,255,0.88)";
              ctx.font = `500 9.5px system-ui, sans-serif`;
              ctx.textAlign = "center";
              ctx.textBaseline = "middle";
              ctx.fillText(state.widget.key.split(":")[0].toUpperCase(), wx, wy);
              ctx.restore();
            }

            done(cv.toDataURL("image/jpeg", 0.78));
          } catch (_) {
            done(null);
          }
        };

        if (state.bg.sourceType === "media" && state.bg.dataUrl && state.bg.mediaKind !== "video" && isSafeImageDataUrl(state.bg.dataUrl)) {
          const img = new Image();
          img.onload = () => {
            try {
              const iw = img.naturalWidth || img.width || W;
              const ih = img.naturalHeight || img.height || H;
              const scale = Math.max(W / iw, H / ih);
              const dw = iw * scale;
              const dh = ih * scale;
              if (state.bg.blur > 0) ctx.filter = `blur(${Math.min(10, state.bg.blur * 0.45).toFixed(1)}px)`;
              ctx.drawImage(img, (W - dw) / 2, (H - dh) / 2, dw, dh);
              ctx.filter = "none";
            } catch (_) {}
            drawForeground();
          };
          img.onerror = () => {
            ctx.fillStyle = "#111216";
            ctx.fillRect(0, 0, W, H);
            drawForeground();
          };
          img.src = state.bg.dataUrl;
        } else {
          const g = ctx.createLinearGradient(0, 0, W, H);
          g.addColorStop(0, "#191c26");
          g.addColorStop(0.55, "#101218");
          g.addColorStop(1, "#090a0e");
          ctx.fillStyle = g;
          ctx.fillRect(0, 0, W, H);
          drawForeground();
        }
      } catch (_) {
        done(null);
      }
    });
  }

  async function exportPresetObject() {
    const mkLayout = (targetOrient) => {
      const prev = orient;
      orient = targetOrient;
      const layers = [buildDateLayer(), buildClockLayer(), buildWidgetLayer()].filter(Boolean);
      orient = prev;
      return { bgTransform: SFM.defaultBgTransform(), layers };
    };
    const thumbnailDataUrl = await generateLightThumbnail();
    const faceId = editingId || ("wz_" + Date.now().toString(36));
    editingId = faceId;
    return {
      schemaVersion: "1.0.0",
      id: faceId,
      name: (state.name || "My Custom Face").trim(),
      custom: true,
      createdAt: new Date().toISOString(),
      thumbnailDataUrl,
      background: {
        sourceType: state.bg.sourceType,
        mediaKind: state.bg.mediaKind || "image",
        entryPath: state.bg.entryPath || "",
        displayName: state.bg.displayName || "Custom Background",
        dataUrl: state.bg.dataUrl || null,
        files: state.bg.files || null,
        adjust: Object.assign(SFM.defaultBgAdjust(), { dim: state.bg.dim, blur: state.bg.blur }),
        overlays: SFM.defaultBgOverlays(),
        playback: { paused: false, speed: 1 },
        hiddenSelectors: []
      },
      layouts: {
        portrait: mkLayout("portrait"),
        landscape: mkLayout("landscape")
      }
    };
  }

  function setStep(next) {
    step = Math.max(0, Math.min(4, next));
    document.querySelectorAll(".wz-step").forEach((el) => el.classList.toggle("active", Number(el.dataset.step) === step));
    document.querySelectorAll(".wz-pane").forEach((el) => el.classList.toggle("active", Number(el.dataset.pane) === step));
    $("wzStageHint").textContent = STEP_HINTS[step];
    $("wzBtnBack").disabled = step === 0;
    $("wzBtnBack").style.opacity = step === 0 ? "0.35" : "1";
    $("wzBtnNext").textContent = step === 4 ? "Save" : "Next →";
    if (step === 4) renderSavedList();
  }

  function syncControlsFromState() {
    $("wzDim").value = state.bg.dim; $("wzDimVal").textContent = state.bg.dim + "%";
    $("wzBlur").value = state.bg.blur; $("wzBlurVal").textContent = state.bg.blur + "px";
    $("wzClockFont").value = state.clock.fontId;
    $("wzClockSize").value = state.clock.fontSize; $("wzClockSizeVal").textContent = state.clock.fontSize;
    $("wzClockX").value = state.clock.x; $("wzClockXVal").textContent = state.clock.x + "%";
    $("wzClockY").value = state.clock.y; $("wzClockYVal").textContent = state.clock.y + "%";
    $("wzClockColor").value = state.clock.color;
    $("wzHour24").checked = state.clock.hour24;
    $("wzSeconds").checked = state.clock.showSeconds;
    $("wzBlink").checked = state.clock.colonBlink;
    $("wzDateEnabled").checked = state.date.enabled;
    $("wzDateControls").style.display = state.date.enabled ? "flex" : "none";
    $("wzDateControls").style.flexDirection = "column";
    $("wzDateControls").style.gap = "14px";
    $("wzDateFormat").value = state.date.format;
    $("wzDateFont").value = state.date.fontId;
    $("wzDateSize").value = state.date.fontSize; $("wzDateSizeVal").textContent = state.date.fontSize;
    $("wzDateX").value = state.date.x; $("wzDateXVal").textContent = state.date.x + "%";
    $("wzDateY").value = state.date.y; $("wzDateYVal").textContent = state.date.y + "%";
    $("wzDateColor").value = state.date.color;
    $("wzDateUpper").checked = state.date.uppercase;
    $("wzWidgetX").value = state.widget.x; $("wzWidgetXVal").textContent = state.widget.x + "%";
    $("wzWidgetY").value = state.widget.y; $("wzWidgetYVal").textContent = state.widget.y + "%";
    $("wzWidgetW").value = state.widget.w; $("wzWidgetWVal").textContent = state.widget.w + "%";
    $("wzWidgetPos").style.display = state.widget.key === "none" ? "none" : "flex";
    $("wzWidgetPos").style.flexDirection = "column";
    $("wzWidgetPos").style.gap = "14px";
    $("wzFaceName").value = state.name;
  }

  function loadLocalLibrary() {
    try { return JSON.parse(localStorage.getItem(STORAGE_KEY) || "[]"); } catch { return []; }
  }
  function saveLocalLibrary(list) {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(list)); } catch {}
  }

  async function fetchSharedLibrary() {
    if (window.__TAURI__?.core?.invoke) {
      try {
        const raw = await window.__TAURI__.core.invoke("list_custom_faces");
        const parsed = JSON.parse(raw || "[]");
        if (Array.isArray(parsed)) return parsed;
      } catch (_) {}
    }
    try {
      const res = await fetchWithTimeout(`${PC_BRIDGE}/api/custom-faces`, {
        headers: bridgeHeaders()
      }, 3500);
      if (res.ok) {
        const parsed = await res.json();
        if (Array.isArray(parsed)) return parsed;
      }
    } catch (_) {}
    return loadLocalLibrary();
  }

  async function persistFaceToSolenne(obj) {
    if (window.__TAURI__?.core?.invoke) {
      try {
        await window.__TAURI__.core.invoke("save_custom_face", { faceJson: JSON.stringify(obj) });
        return true;
      } catch (_) {}
    }
    try {
      const res = await fetchWithTimeout(`${PC_BRIDGE}/api/custom-faces`, {
        method: "POST",
        headers: bridgeHeaders({ "Content-Type": "application/json" }),
        body: JSON.stringify(obj)
      }, 8000);
      if (res.ok) return true;
    } catch (_) {}
    const list = loadLocalLibrary().filter((x) => x && x.id !== obj.id);
    list.unshift(obj);
    saveLocalLibrary(list);
    return false;
  }

  async function deleteFaceFromSolenne(id) {
    if (window.__TAURI__?.core?.invoke) {
      try {
        await window.__TAURI__.core.invoke("delete_custom_face", { id });
        return;
      } catch (_) {}
    }
    try {
      const res = await fetchWithTimeout(`${PC_BRIDGE}/api/custom-faces/${encodeURIComponent(id)}`, {
        method: "DELETE",
        headers: bridgeHeaders()
      }, 4000);
      if (res.ok) return;
    } catch (_) {}
    const list = loadLocalLibrary().filter((x) => x.id !== id);
    saveLocalLibrary(list);
  }

  async function renderSavedList() {
    const list = await fetchSharedLibrary();
    const box = $("wzSavedList");
    box.innerHTML = "";
    if (!list.length) {
      const empty = document.createElement("div");
      empty.className = "wz-sub";
      empty.textContent = "No saved faces yet.";
      box.appendChild(empty);
      return;
    }
    function loadSavedFaceIntoState(item) {
      if (!item) return;
      editingId = item.id || null;
      state.name = item.name || "My Custom Face";
      if (item.background) {
        const b = item.background;
        const adj = b.adjust || b.adjustments || {};
        const safeDataUrl = b.mediaKind === "video"
          ? (isSafeVideoDataUrl(b.dataUrl) ? b.dataUrl : null)
          : (isSafeImageDataUrl(b.dataUrl) ? b.dataUrl : null);
        state.bg = Object.assign({}, state.bg, {
          sourceType: b.sourceType || "sample",
          mediaKind: b.mediaKind || "image",
          entryPath: b.entryPath || "",
          displayName: b.displayName || "",
          dataUrl: b.sourceType === "media" ? safeDataUrl : null,
          files: b.files || null,
          dim: typeof adj.dim === "number" ? adj.dim : (typeof b.dim === "number" ? b.dim : 15),
          blur: typeof adj.blur === "number" ? adj.blur : (typeof b.blur === "number" ? b.blur : 0)
        });
      }
      const layers = (item.layouts?.landscape?.layers || item.layouts?.portrait?.layers || []);
      const clk = layers.find((l) => l.type === "clock");
      if (clk) {
        state.clock = Object.assign({}, state.clock, {
          layout: clk.layout || "center",
          fontId: clk.fontId || "instrument_serif",
          fontSize: Number(clk.fontSize) || 52,
          x: Number(clk.x) || 50,
          y: Number(clk.y) || 44,
          color: clk.effects?.fillColor || "#ffffff",
          hour24: !!clk.hour24,
          showSeconds: !!clk.showSeconds,
          colonBlink: !!clk.colonBlink
        });
      }
      const dt = layers.find((l) => l.type === "date");
      if (dt) {
        state.date = Object.assign({}, state.date, {
          enabled: true,
          format: dt.format || dt.dateFormat || "EEE_MMM_d",
          fontId: dt.fontId || "outfit",
          fontSize: Number(dt.fontSize) || 3.6,
          x: Number(dt.x) || 50,
          y: Number(dt.y) || 15,
          color: dt.effects?.fillColor || "#ffffff",
          uppercase: dt.uppercase !== false
        });
      } else {
        state.date.enabled = false;
      }
      const wg = layers.find((l) => l.type === "widget");
      if (wg && wg.widgetType) {
        state.widget = Object.assign({}, state.widget, {
          key: `${wg.widgetType}:${wg.variant || "minimal"}`,
          x: Number(wg.x) || 50,
          y: Number(wg.y) || 80,
          w: Number(wg.w) || 62,
          h: Number(wg.h) || 18
        });
      } else {
        state.widget.key = "none";
      }
      lastBgKey = "";
      syncControlsFromState();
      renderSceneGrid();
      renderPreview();
      $("wzStatus").textContent = `Editing "${state.name}"`;
    }

    list.forEach((item) => {
      const row = document.createElement("div");
      row.className = "wz-saved-item" + (editingId === item.id ? " is-editing" : "");
      const nm = document.createElement("span");
      nm.className = "wz-saved-name";
      nm.textContent = item.name || "Untitled";
      nm.title = "Click to edit this face";
      nm.onclick = () => {
        loadSavedFaceIntoState(item);
        setStep(0);
      };
      const actions = document.createElement("div");
      actions.className = "wz-saved-actions";
      const editBtn = document.createElement("button");
      editBtn.type = "button";
      editBtn.textContent = "Edit";
      editBtn.onclick = () => {
        loadSavedFaceIntoState(item);
        setStep(0);
      };
      const del = document.createElement("button");
      del.type = "button";
      del.textContent = "Delete";
      del.onclick = async () => {
        if (editingId === item.id) editingId = null;
        await deleteFaceFromSolenne(item.id);
        renderSavedList();
      };
      actions.append(editBtn, del);
      row.append(nm, actions);
      box.appendChild(row);
    });
  }

  async function saveCurrentFace(statusMsg) {
    $("wzStatus").textContent = statusMsg || "Saving face…";
    const obj = await exportPresetObject();
    const synced = await persistFaceToSolenne(obj);
    let pushedCount = 0;
    if (synced) {
      try {
        if (window.__TAURI__?.core?.invoke) {
          pushedCount = Number(await window.__TAURI__.core.invoke("push_faces_to_phone", { facesJson: JSON.stringify([obj]) }) || 0);
        } else {
          const res = await fetchWithTimeout(`${PC_BRIDGE}/api/push-face`, {
            method: "POST",
            headers: bridgeHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify(obj)
          }, 8000);
          if (res.ok) {
            const data = await res.json();
            pushedCount = Number(data.receivers || 0);
          }
        }
      } catch (_) {}
    }
    await renderSavedList();
    $("wzStatus").textContent = statusMsg || (
      pushedCount > 0
        ? `Saved & pushed to ${pushedCount} phone(s)!`
        : synced
          ? "Saved to Solenne Faces list — will sync when phone connects."
          : "Saved locally (open Solenne PC to sync)."
    );
    return { obj, synced };
  }

  async function pushToPhone() {
    const btn = $("wzBtnPush");
    if (btn) { btn.disabled = true; btn.textContent = "Pushing…"; }
    $("wzStatus").textContent = "Building preview & pushing to phone…";
    let obj = null;
    try {
      obj = await exportPresetObject();
      if (window.__TAURI__?.core?.invoke) {
        await window.__TAURI__.core.invoke("save_custom_face", { faceJson: JSON.stringify(obj) });
        const n = await window.__TAURI__.core.invoke("push_faces_to_phone", { facesJson: JSON.stringify([obj]) });
        await renderSavedList();
        $("wzStatus").textContent = n > 0
          ? `Pushed to ${n} phone(s) & added to Faces list!`
          : "Added to Faces list — will sync when phone connects.";
      } else {
        const res = await fetchWithTimeout(`${PC_BRIDGE}/api/push-face`, {
          method: "POST",
          headers: bridgeHeaders({ "Content-Type": "application/json" }),
          body: JSON.stringify(obj)
        }, 10000);
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        const data = await res.json();
        const n = Number(data.receivers || 0);
        await renderSavedList();
        $("wzStatus").textContent = n > 0
          ? `Pushed to ${n} phone(s) & added to Faces list!`
          : "Added to Faces list — will sync when phone connects.";
      }
    } catch (err) {
      try {
        if (!obj) obj = await exportPresetObject();
        const list = loadLocalLibrary().filter((x) => x && x.id !== obj.id);
        list.unshift(obj);
        saveLocalLibrary(list);
        await renderSavedList();
      } catch (_) {}
      $("wzStatus").textContent = `Bridge unreachable (${err?.message || "timeout"}) — restart Solenne PC app and retry.`;
    } finally {
      if (btn) { btn.disabled = false; btn.textContent = "Push to Phone"; }
    }
  }

  // Bind UI
  populateFonts($("wzClockFont"));
  populateFonts($("wzDateFont"));
  fetch("/api/custom-fonts", { headers: fsHeaders() }).then((r) => (r.ok ? r.json() : [])).then(async (list) => {
    if (!Array.isArray(list) || !list.length) return;
    const MAX_FETCH_FONT_BYTES = 10 * 1024 * 1024;
    for (const cf of list) {
      if (!cf || !isSafeCustomFontUrl(cf.url) || !isSafeFontName(cf.name)) continue;
      const fid = safeFontId(cf.id);
      try {
        const res = await fetch(cf.url, { headers: fsHeaders() });
        if (!res.ok) continue;
        const buf = await res.arrayBuffer();
        if (!buf.byteLength || buf.byteLength > MAX_FETCH_FONT_BYTES) continue;
        const ff = new FontFace(cf.name, buf);
        await ff.load();
        document.fonts.add(ff);
        if (Array.isArray(SFM.BUILTIN_FONTS) && !SFM.BUILTIN_FONTS.some((b) => b.id === fid)) {
          SFM.BUILTIN_FONTS.push({
            id: fid,
            name: cf.name,
            family: `'${cf.name}', sans-serif`,
            tag: "User · Custom",
            source: "custom",
            variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
          });
        }
      } catch (_) {}
    }
    populateFonts($("wzClockFont"));
    populateFonts($("wzDateFont"));
  }).catch(() => {});
  renderSceneGrid();

  const swBox = $("wzClockSwatches");
  for (const hex of SWATCHES) {
    const b = document.createElement("button");
    b.type = "button"; b.className = "wz-sw"; b.style.background = hex;
    b.onclick = () => { state.clock.color = hex; $("wzClockColor").value = hex; renderPreview(); };
    swBox.appendChild(b);
  }

  document.querySelectorAll(".wz-step").forEach((b) => b.onclick = () => setStep(Number(b.dataset.step)));
  $("wzBtnBack").onclick = () => setStep(step - 1);
  $("wzBtnNext").onclick = () => { if (step === 4) saveCurrentFace(); else setStep(step + 1); };

  $("wzOrientLand").onclick = () => {
    orient = "landscape";
    deviceEl.className = "wz-device landscape";
    $("wzOrientLand").classList.add("active");
    $("wzOrientPort").classList.remove("active");
    setTimeout(renderPreview, 210);
  };
  $("wzOrientPort").onclick = () => {
    orient = "portrait";
    deviceEl.className = "wz-device portrait";
    $("wzOrientPort").classList.add("active");
    $("wzOrientLand").classList.remove("active");
    setTimeout(renderPreview, 210);
  };

  $("wzDim").oninput = (e) => { state.bg.dim = Number(e.target.value); $("wzDimVal").textContent = state.bg.dim + "%"; applyBgAdjustFast(); };
  $("wzBlur").oninput = (e) => { state.bg.blur = Number(e.target.value); $("wzBlurVal").textContent = state.bg.blur + "px"; applyBgAdjustFast(); };

  $("wzBgUpload").onchange = (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    const isHtml = /\.html?$/i.test(file.name);
    const isVideo = file.type.startsWith("video/") || /\.(?:mp4|webm|ogg|mov)$/i.test(file.name);
    const maxBytes = isVideo ? MAX_VIDEO_BYTES : MAX_IMAGE_OR_HTML_BYTES;
    if (file.size > maxBytes) {
      const limitMb = Math.round(maxBytes / (1024 * 1024));
      const msg = `File too large (max ${limitMb} MiB).`;
      $("wzStageHint").textContent = msg;
      $("wzStatus").textContent = msg;
      e.target.value = "";
      return;
    }
    const uploadLabel = e.target.parentElement;
    const reader = new FileReader();
    reader.onload = async () => {
      if (isHtml) {
        const text = typeof reader.result === "string" ? reader.result : "";
        const b64 = bytesToBase64(new TextEncoder().encode(text));
        const safeName = (SFM.Security && typeof SFM.Security.isSafeRelPath === "function" && SFM.Security.isSafeRelPath(file.name))
          ? file.name
          : "index.html";
        const filesMap = Object.create(null);
        filesMap[safeName] = { mime: "text/html", base64: b64 };
        state.bg = Object.assign({}, state.bg, {
          sourceType: "uploaded",
          entryPath: safeName,
          displayName: safeName,
          dataUrl: null,
          files: filesMap
        });
      } else {
        const rawUrl = reader.result;
        const safe = isVideo ? isSafeVideoDataUrl(rawUrl) : isSafeImageDataUrl(rawUrl);
        if (!safe) {
          const msg = "Unsupported or unsafe media file format.";
          $("wzStageHint").textContent = msg;
          $("wzStatus").textContent = msg;
          e.target.value = "";
          return;
        }
        const isGif = file.type === "image/gif" || /\.gif$/i.test(file.name);
        const compressed = (!isVideo && !isGif)
          ? await compressImageDataUrl(rawUrl, 1600, 0.88)
          : rawUrl;
        const finalUrl = isVideo
          ? (isSafeVideoDataUrl(compressed) ? compressed : null)
          : (isSafeImageDataUrl(compressed) ? compressed : null);
        if (!finalUrl) {
          const msg = "Could not process uploaded media.";
          $("wzStageHint").textContent = msg;
          $("wzStatus").textContent = msg;
          e.target.value = "";
          return;
        }
        state.bg = Object.assign({}, state.bg, {
          sourceType: "media",
          mediaKind: isVideo ? "video" : "image",
          entryPath: "",
          displayName: file.name,
          dataUrl: finalUrl,
          files: null
        });
      }
      document.querySelectorAll("#wzSceneGrid .wz-scene-btn").forEach((b) => b.classList.remove("active"));
      if (uploadLabel) {
        const inputEl = $("wzBgUpload");
        uploadLabel.textContent = "";
        uploadLabel.appendChild(inputEl);
        uploadLabel.appendChild(document.createTextNode(`✓ ${file.name}`));
      }
      lastBgKey = "";
      renderPreview();
    };
    if (isHtml) reader.readAsText(file);
    else reader.readAsDataURL(file);
  };

  document.querySelectorAll("#wzClockLayouts .wz-chip").forEach((b) => {
    b.onclick = () => {
      document.querySelectorAll("#wzClockLayouts .wz-chip").forEach((x) => x.classList.remove("active"));
      b.classList.add("active");
      state.clock.layout = b.dataset.layout;
      renderPreview();
    };
  });
  $("wzClockFont").onchange = (e) => { state.clock.fontId = e.target.value; renderPreview(); };
  $("wzClockSize").oninput = (e) => { state.clock.fontSize = Number(e.target.value); $("wzClockSizeVal").textContent = state.clock.fontSize; scheduleRenderPreview(); };
  $("wzClockX").oninput = (e) => { state.clock.x = Number(e.target.value); $("wzClockXVal").textContent = state.clock.x + "%"; applyLayerPosFast("layer_clock", state.clock.x, state.clock.y); };
  $("wzClockY").oninput = (e) => { state.clock.y = Number(e.target.value); $("wzClockYVal").textContent = state.clock.y + "%"; applyLayerPosFast("layer_clock", state.clock.x, state.clock.y); };
  $("wzClockColor").oninput = (e) => { state.clock.color = e.target.value; renderPreview(); };
  $("wzHour24").onchange = (e) => { state.clock.hour24 = e.target.checked; renderPreview(); };
  $("wzSeconds").onchange = (e) => { state.clock.showSeconds = e.target.checked; renderPreview(); };
  $("wzBlink").onchange = (e) => { state.clock.colonBlink = e.target.checked; renderPreview(); };

  $("wzDateEnabled").onchange = (e) => { state.date.enabled = e.target.checked; syncControlsFromState(); renderPreview(); };
  $("wzDateFormat").onchange = (e) => { state.date.format = e.target.value; renderPreview(); };
  $("wzDateFont").onchange = (e) => { state.date.fontId = e.target.value; renderPreview(); };
  $("wzDateSize").oninput = (e) => { state.date.fontSize = Number(e.target.value); $("wzDateSizeVal").textContent = state.date.fontSize; scheduleRenderPreview(); };
  $("wzDateX").oninput = (e) => { state.date.x = Number(e.target.value); $("wzDateXVal").textContent = state.date.x + "%"; applyLayerPosFast("layer_date", state.date.x, state.date.y); };
  $("wzDateY").oninput = (e) => { state.date.y = Number(e.target.value); $("wzDateYVal").textContent = state.date.y + "%"; applyLayerPosFast("layer_date", state.date.x, state.date.y); };
  $("wzDateColor").oninput = (e) => { state.date.color = e.target.value; renderPreview(); };
  $("wzDateUpper").onchange = (e) => { state.date.uppercase = e.target.checked; renderPreview(); };

  document.querySelectorAll("#wzWidgetGrid .wz-wcard").forEach((b) => {
    b.onclick = () => {
      document.querySelectorAll("#wzWidgetGrid .wz-wcard").forEach((x) => x.classList.remove("active"));
      b.classList.add("active");
      state.widget.key = b.dataset.w;
      syncControlsFromState();
      renderPreview();
    };
  });
  $("wzWidgetX").oninput = (e) => { state.widget.x = Number(e.target.value); $("wzWidgetXVal").textContent = state.widget.x + "%"; applyLayerPosFast("layer_widget", state.widget.x, state.widget.y, state.widget.w); };
  $("wzWidgetY").oninput = (e) => { state.widget.y = Number(e.target.value); $("wzWidgetYVal").textContent = state.widget.y + "%"; applyLayerPosFast("layer_widget", state.widget.x, state.widget.y, state.widget.w); };
  $("wzWidgetW").oninput = (e) => { state.widget.w = Number(e.target.value); $("wzWidgetWVal").textContent = state.widget.w + "%"; applyLayerPosFast("layer_widget", state.widget.x, state.widget.y, state.widget.w); };

  $("wzFaceName").oninput = (e) => { state.name = e.target.value; };
  $("wzBtnPush").onclick = pushToPhone;
  $("wzBtnSaveLocal").onclick = () => saveCurrentFace();

  window.addEventListener("resize", () => renderPreview());
  setInterval(() => {
    if (!document.hidden) renderPreview();
  }, 15000);

  syncControlsFromState();
  setStep(0);
  setTimeout(renderPreview, 120);
})();
