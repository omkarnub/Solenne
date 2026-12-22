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

  let step = 0;
  let orient = "landscape";
  let lastBgKey = "";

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
        enabled: true, format: "EEE_MMM_d", fontId: "google_sans",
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
      material: "frosted", appearance: "dark", tintColor: "#0a0e16", tintOpacity: 0.34,
      cornerRadius: 4.4, borderWidth: 0.2, borderColor: "#ffffff", borderOpacity: 0.16,
      shadowStrength: 0.32, textColor: "#ffffff", fontId: "google_sans", fontVariant: "500",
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

  function exportPresetObject() {
    const mkLayout = (targetOrient) => {
      const prev = orient;
      orient = targetOrient;
      const layers = [buildDateLayer(), buildClockLayer(), buildWidgetLayer()].filter(Boolean);
      orient = prev;
      return { bgTransform: SFM.defaultBgTransform(), layers };
    };
    return {
      schemaVersion: "1.0.0",
      id: "wz_" + Date.now().toString(36),
      name: (state.name || "My Custom Face").trim(),
      createdAt: new Date().toISOString(),
      background: {
        sourceType: state.bg.sourceType,
        entryPath: state.bg.entryPath || "",
        displayName: state.bg.displayName || "Custom Background",
        dataUrl: state.bg.dataUrl || null,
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

  function loadLibrary() {
    try { return JSON.parse(localStorage.getItem(STORAGE_KEY) || "[]"); } catch { return []; }
  }
  function saveLibrary(list) {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(list)); } catch {}
  }
  function renderSavedList() {
    const list = loadLibrary();
    const box = $("wzSavedList");
    box.innerHTML = "";
    if (!list.length) {
      const empty = document.createElement("div");
      empty.className = "wz-sub";
      empty.textContent = "No saved faces yet.";
      box.appendChild(empty);
      return;
    }
    list.forEach((item, idx) => {
      const row = document.createElement("div");
      row.className = "wz-saved-item";
      const nm = document.createElement("span");
      nm.textContent = item.name || "Untitled";
      const del = document.createElement("button");
      del.type = "button";
      del.textContent = "Delete";
      del.onclick = () => {
        list.splice(idx, 1);
        saveLibrary(list);
        renderSavedList();
      };
      row.append(nm, del);
      box.appendChild(row);
    });
  }

  function saveCurrentFace(statusMsg) {
    const list = loadLibrary();
    const obj = exportPresetObject();
    list.unshift(obj);
    saveLibrary(list);
    renderSavedList();
    $("wzStatus").textContent = statusMsg || "Saved!";
    return obj;
  }

  function pushToPhone() {
    const obj = saveCurrentFace("Saving & preparing for phone…");
    if (window.__TAURI__?.core?.invoke) {
      window.__TAURI__.core.invoke("push_faces_to_phone", { facesJson: JSON.stringify([obj]) })
        .then((n) => {
          $("wzStatus").textContent = n > 0 ? `Pushed to ${n} phone(s)!` : "Saved for phone — connects automatically.";
        })
        .catch(() => {
          $("wzStatus").textContent = "Saved locally — open Solenne PC app to push to phone.";
        });
    } else {
      $("wzStatus").textContent = "Saved locally — open Solenne PC app to push to phone.";
    }
  }

  // Bind UI
  populateFonts($("wzClockFont"));
  populateFonts($("wzDateFont"));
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
  $("wzBtnNext").onclick = () => { if (step === 4) saveCurrentFace("Saved!"); else setStep(step + 1); };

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

  $("wzDim").oninput = (e) => { state.bg.dim = Number(e.target.value); $("wzDimVal").textContent = state.bg.dim + "%"; renderPreview(); };
  $("wzBlur").oninput = (e) => { state.bg.blur = Number(e.target.value); $("wzBlurVal").textContent = state.bg.blur + "px"; renderPreview(); };

  $("wzBgUpload").onchange = (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (/\.html?$/i.test(file.name)) {
        state.bg = Object.assign({}, state.bg, { sourceType: "uploaded", entryPath: file.name, displayName: file.name, files: { [file.name]: reader.result } });
      } else {
        state.bg = Object.assign({}, state.bg, { sourceType: "media", mediaKind: file.type.startsWith("video/") ? "video" : "image", displayName: file.name, dataUrl: reader.result });
      }
      lastBgKey = "";
      renderPreview();
    };
    if (/\.html?$/i.test(file.name)) reader.readAsText(file);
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
  $("wzClockSize").oninput = (e) => { state.clock.fontSize = Number(e.target.value); $("wzClockSizeVal").textContent = state.clock.fontSize; renderPreview(); };
  $("wzClockX").oninput = (e) => { state.clock.x = Number(e.target.value); $("wzClockXVal").textContent = state.clock.x + "%"; renderPreview(); };
  $("wzClockY").oninput = (e) => { state.clock.y = Number(e.target.value); $("wzClockYVal").textContent = state.clock.y + "%"; renderPreview(); };
  $("wzClockColor").oninput = (e) => { state.clock.color = e.target.value; renderPreview(); };
  $("wzHour24").onchange = (e) => { state.clock.hour24 = e.target.checked; renderPreview(); };
  $("wzSeconds").onchange = (e) => { state.clock.showSeconds = e.target.checked; renderPreview(); };
  $("wzBlink").onchange = (e) => { state.clock.colonBlink = e.target.checked; renderPreview(); };

  $("wzDateEnabled").onchange = (e) => { state.date.enabled = e.target.checked; syncControlsFromState(); renderPreview(); };
  $("wzDateFormat").onchange = (e) => { state.date.format = e.target.value; renderPreview(); };
  $("wzDateFont").onchange = (e) => { state.date.fontId = e.target.value; renderPreview(); };
  $("wzDateSize").oninput = (e) => { state.date.fontSize = Number(e.target.value); $("wzDateSizeVal").textContent = state.date.fontSize; renderPreview(); };
  $("wzDateX").oninput = (e) => { state.date.x = Number(e.target.value); $("wzDateXVal").textContent = state.date.x + "%"; renderPreview(); };
  $("wzDateY").oninput = (e) => { state.date.y = Number(e.target.value); $("wzDateYVal").textContent = state.date.y + "%"; renderPreview(); };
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
  $("wzWidgetX").oninput = (e) => { state.widget.x = Number(e.target.value); $("wzWidgetXVal").textContent = state.widget.x + "%"; renderPreview(); };
  $("wzWidgetY").oninput = (e) => { state.widget.y = Number(e.target.value); $("wzWidgetYVal").textContent = state.widget.y + "%"; renderPreview(); };
  $("wzWidgetW").oninput = (e) => { state.widget.w = Number(e.target.value); $("wzWidgetWVal").textContent = state.widget.w + "%"; renderPreview(); };

  $("wzFaceName").oninput = (e) => { state.name = e.target.value; };
  $("wzBtnPush").onclick = pushToPhone;
  $("wzBtnSaveLocal").onclick = () => saveCurrentFace("Saved!");

  window.addEventListener("resize", () => renderPreview());
  setInterval(() => {
    if (!document.hidden) renderPreview();
  }, 15000);

  syncControlsFromState();
  setStep(0);
  setTimeout(renderPreview, 120);
})();
