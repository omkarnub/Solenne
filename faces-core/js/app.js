/* ============================================================================
   Solenne Face Maker v2 — Main Editor Controller
   - 4-Step Guided Flow (1. Background -> 2. Clock -> 3. Date -> 4. Widgets)
   - Two-Bar Control Split: Bottom Primary Dock + Spacious Right Inspector
   - True Anchor-Opposite Corner-Drag Resize (scales clock/text fontSize!)
   - One-Folder Scene Queue + Non-Overwriting Save & Auto-Advance
   ============================================================================ */
(() => {
  const $ = (id) => document.getElementById(id);

  /* Core State */
  let preset = SFM.createDefaultPreset("Fluid Morph");
  let library = [];
  let stylePresets = [];
  let orientation = "portrait";
  let selectedId = "background"; // Start on Step 1 (Background)
  let copiedLayer = null;
  let copiedStyle = null;
  let undoStack = [];
  let redoStack = [];
  let pickerActive = false;
  let interactActive = false;
  let playbackNote = "Live scene";
  let autosaveTimer = null;
  let currentUPx = 3.9;
  let loadedBgSig = "";
  let isDragging = false;

  /* Scene Queue (starts with the 5 bundled samples; replaced when user opens their Faces Folder) */
  let sceneQueue = SFM.SAMPLE_BACKGROUNDS.map((s) => ({
    key: s.path,
    name: s.name,
    sourceType: "sample",
    entryPath: s.path,
    files: null,
    done: false
  }));
  let activeSceneIdx = 0;

  /* DOM Refs */
  const phoneBezel = $("phoneBezel");
  const phoneScreen = $("phoneScreen");
  const bgStage = $("bgStage");
  const bgIframe = $("bgIframe");
  const layersStage = $("layersStage");
  const layerList = $("layerList");
  const inspTitle = $("inspTitle");
  const inspSubtitle = $("inspSubtitle");
  const inspBody = $("inspBody");
  const bottomDock = $("bottomDock");
  const snapV = $("snapV");
  const snapH = $("snapH");
  const safeNotch = $("safeNotch");
  const sizeHud = $("sizeHud");
  const presetNameInput = $("presetNameInput");
  const framePresetSelect = $("framePresetSelect");
  const customFrameInputs = $("customFrameInputs");
  const customFrameW = $("customFrameW");
  const customFrameH = $("customFrameH");
  const presetGrid = $("presetGrid");
  const presetSearchInput = $("presetSearchInput");
  const sceneQueueList = $("sceneQueueList");
  const sceneQueueProgress = $("sceneQueueProgress");
  const queueBadge = $("queueBadge");
  const savedBadge = $("savedBadge");
  const stepQuickAction = $("stepQuickAction");
  const stageBanner = $("stageBanner");
  const stageBannerText = $("stageBannerText");
  const stageBannerClose = $("stageBannerClose");
  const dropOverlay = $("dropOverlay");
  const toastEl = $("toast");

  function currentLayout() {
    return preset.layouts[orientation] || preset.layouts.portrait;
  }

  function getSelectedLayer() {
    if (selectedId === "background") return null;
    return currentLayout().layers.find((l) => l.id === selectedId) || null;
  }

  function cleanSceneTitle(filename) {
    return (filename || "Untitled Face")
      .replace(/^.*\//, "")
      .replace(/\.html?$/i, "")
      .replace(/[_-]+/g, " ")
      .replace(/^\d+\s*[·\-–—]?\s*/, "")
      .replace(/\b\w/g, (c) => c.toUpperCase())
      .trim() || "Untitled Face";
  }

  function showToast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.add("show");
    clearTimeout(showToast._t);
    showToast._t = setTimeout(() => toastEl.classList.remove("show"), 2300);
  }

  function escHtml(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  }

  function showBanner(msg, isWarn) {
    let text = String(msg || "");
    if (text.length > 110) text = text.slice(0, 72) + "…" + text.slice(-28);
    stageBannerText.textContent = text;
    stageBanner.classList.toggle("warn", Boolean(isWarn));
    stageBanner.classList.add("show");
  }

  function hideBanner() { stageBanner.classList.remove("show"); }

  function showHud(text) {
    sizeHud.textContent = text;
    sizeHud.classList.add("show");
  }

  function hideHud() { sizeHud.classList.remove("show"); }

  /* Undo / Redo — keep heavy base64 assets outside history snapshots */
  const assetVault = new Map();
  let assetSeq = 1;
  function stashAssets(p) {
    const clone = JSON.parse(JSON.stringify(p));
    if (clone.background && clone.background.files) {
      const key = "files_" + (assetSeq++);
      assetVault.set(key, clone.background.files);
      clone.background.__filesRef = key;
      clone.background.files = null;
    }
    if (clone.background && clone.background.dataUrl) {
      const key = "data_" + (assetSeq++);
      assetVault.set(key, clone.background.dataUrl);
      clone.background.__dataRef = key;
      clone.background.dataUrl = null;
    }
    if (Array.isArray(clone.customFonts) && clone.customFonts.length) {
      const key = "fonts_" + (assetSeq++);
      assetVault.set(key, clone.customFonts);
      clone.__fontsRef = key;
      clone.customFonts = [];
    }
    return JSON.stringify({ preset: clone, orientation, selectedId });
  }
  function restoreAssets(raw) {
    const snap = JSON.parse(raw);
    const p = snap.preset;
    if (p && p.background && p.background.__filesRef) {
      p.background.files = assetVault.get(p.background.__filesRef) || null;
      delete p.background.__filesRef;
    }
    if (p && p.background && p.background.__dataRef) {
      p.background.dataUrl = assetVault.get(p.background.__dataRef) || null;
      delete p.background.__dataRef;
    }
    if (p && p.__fontsRef) {
      p.customFonts = assetVault.get(p.__fontsRef) || [];
      delete p.__fontsRef;
    }
    return snap;
  }

  function sweepAssetVault() {
    const referenced = new Set();
    const scanSnap = (raw) => {
      try {
        const snap = JSON.parse(raw);
        const p = snap && snap.preset;
        if (p && p.background && p.background.__filesRef) referenced.add(p.background.__filesRef);
        if (p && p.background && p.background.__dataRef) referenced.add(p.background.__dataRef);
        if (p && p.__fontsRef) referenced.add(p.__fontsRef);
      } catch (_) {}
    };
    for (const r of undoStack) scanSnap(r);
    for (const r of redoStack) scanSnap(r);
    for (const k of Array.from(assetVault.keys())) {
      if (!referenced.has(k)) assetVault.delete(k);
    }
  }

  function pushUndo() {
    undoStack.push(stashAssets(preset));
    if (undoStack.length > 50) undoStack.shift();
    redoStack = [];
    sweepAssetVault();
    scheduleAutosave();
  }

  function undo() {
    if (!undoStack.length) return showToast("Nothing to undo");
    redoStack.push(stashAssets(preset));
    const snap = restoreAssets(undoStack.pop());
    preset = snap.preset;
    orientation = snap.orientation;
    selectedId = snap.selectedId;
    syncAll(true);
    showToast("Undone");
  }

  function redo() {
    if (!redoStack.length) return showToast("Nothing to redo");
    undoStack.push(stashAssets(preset));
    const snap = restoreAssets(redoStack.pop());
    preset = snap.preset;
    orientation = snap.orientation;
    selectedId = snap.selectedId;
    syncAll(true);
    showToast("Redone");
  }

  function scheduleAutosave() {
    clearTimeout(autosaveTimer);
    autosaveTimer = setTimeout(() => { SFM.Presets.saveAutosave(preset); }, 600);
  }

  /* Custom Fonts Registration */
  const loadedCustomFontIds = new Set();
  const MAX_CUSTOM_FONT_BYTES = 10 * 1024 * 1024;       // 10 MiB per font
  const MAX_TOTAL_CUSTOM_FONT_BYTES = 40 * 1024 * 1024; // 40 MiB total decoded
  let totalCustomFontBytes = 0;
  async function registerCustomFonts() {
    for (const cf of (preset.customFonts || [])) {
      if (!cf || !SFM.Security.isSafeFontName(cf.name)) continue;
      const fontId = SFM.Security.safeId(cf.id, "custom");
      if (loadedCustomFontIds.has(fontId)) continue;
      if (typeof cf.base64 !== "string" || !cf.base64.length) continue;
      const estBytes = Math.ceil((cf.base64.length * 3) / 4);
      if (estBytes > MAX_CUSTOM_FONT_BYTES || totalCustomFontBytes + estBytes > MAX_TOTAL_CUSTOM_FONT_BYTES) {
        console.warn("Skipping oversized custom font:", cf.name);
        continue;
      }
      try {
        const bytes = SFM.Zip.base64ToBytes(cf.base64);
        if (bytes.byteLength > MAX_CUSTOM_FONT_BYTES || totalCustomFontBytes + bytes.byteLength > MAX_TOTAL_CUSTOM_FONT_BYTES) {
          console.warn("Skipping oversized custom font after decode:", cf.name);
          continue;
        }
        const face = new FontFace(cf.name, bytes.buffer);
        await face.load();
        document.fonts.add(face);
        loadedCustomFontIds.add(fontId);
        totalCustomFontBytes += bytes.byteLength;
      } catch (err) {
        console.warn("Font load error:", cf.name, err);
      }
    }
  }

  /* Phone Frame Sizing & Exact Cross-Device Unit --u */
  function updatePhoneFrame() {
    const pane = $("stagePane");
    const availW = Math.max(220, pane.clientWidth - 28);
    const availH = Math.max(220, pane.clientHeight - 28);

    const fw = orientation === "portrait" ? preset.frame.width : preset.frame.height;
    const fh = orientation === "portrait" ? preset.frame.height : preset.frame.width;
    const ratio = fw / fh;

    let screenH = availH - 22;
    let screenW = screenH * ratio;
    if (screenW > availW - 22) {
      screenW = availW - 22;
      screenH = screenW / ratio;
    }

    phoneBezel.style.width = `${Math.round(screenW + 20)}px`;
    phoneBezel.style.height = `${Math.round(screenH + 20)}px`;

    currentUPx = Math.min(screenW, screenH) / 100;
    phoneScreen.style.setProperty("--u", `${currentUPx.toFixed(4)}px`);

    safeNotch.className = "safe-notch " + (preset.frame.notch || "pill");
    SFM.Background.applyTransformAndAdjust(
      currentLayout().bgTransform,
      preset.background.adjust,
      preset.background.overlays,
      currentUPx
    );
    renderCanvasLayers();
  }

  /* Background Sync */
  async function syncBackground(forceReload) {
    const bg = preset.background;
    const sig = `${bg.sourceType}|${bg.entryPath}|${bg.files ? Object.keys(bg.files).length : 0}`;
    if (forceReload || sig !== loadedBgSig) {
      loadedBgSig = sig;
      const res = await SFM.Background.load(bg);
      if (res && res.missing && res.missing.length) {
        showBanner(`Missing scene asset(s): ${res.missing.slice(0, 3).join(", ")}`, true);
      }
    }
    SFM.Background.applyTransformAndAdjust(
      currentLayout().bgTransform,
      bg.adjust,
      bg.overlays,
      currentUPx
    );
    SFM.Background.setHiddenSelectors(bg.hiddenSelectors || []);
  }

  /* 4-Step Guided Flow Logic */
  function getActiveStepNumber() {
    if (selectedId === "background") return 1;
    const l = getSelectedLayer();
    if (!l) return 1;
    if (l.type === "clock") return 2;
    if (l.type === "date" || l.type === "text") return 3;
    if (l.type === "widget") return 4;
    return 1;
  }

  function goToStep(stepNum) {
    const layers = currentLayout().layers;
    if (stepNum === 1) {
      selectedId = "background";
    } else if (stepNum === 2) {
      let clk = layers.find((l) => l.type === "clock");
      if (!clk) {
        pushUndo();
        clk = SFM.createClockLayer();
        layers.push(clk);
      }
      selectedId = clk.id;
    } else if (stepNum === 3) {
      const dt = layers.find((l) => l.type === "date");
      if (dt) {
        selectedId = dt.id;
      } else {
        pushUndo();
        const newDt = SFM.createDateLayer();
        layers.push(newDt);
        selectedId = newDt.id;
        showToast("Date layer added");
      }
    } else if (stepNum === 4) {
      const wdg = layers.find((l) => l.type === "widget");
      if (wdg) {
        selectedId = wdg.id;
      } else {
        $("widgetModal").classList.add("show");
        return;
      }
    }
    syncAll(false);
  }

  function renderStepBar() {
    const activeStep = getActiveStepNumber();
    document.querySelectorAll("#stepBar .step-pill").forEach((btn) => {
      btn.classList.toggle("active", Number(btn.dataset.step) === activeStep);
    });

    stepQuickAction.innerHTML = "";
    const layers = currentLayout().layers;
    if (activeStep === 1) {
      const nextBtn = document.createElement("button");
      nextBtn.type = "button"; nextBtn.className = "btn xs primary"; nextBtn.textContent = "Next: Clock →";
      nextBtn.addEventListener("click", () => goToStep(2));
      stepQuickAction.appendChild(nextBtn);
    } else if (activeStep === 2) {
      const nextBtn = document.createElement("button");
      nextBtn.type = "button"; nextBtn.className = "btn xs primary"; nextBtn.textContent = "Next: Date →";
      nextBtn.addEventListener("click", () => goToStep(3));
      const skipBtn = document.createElement("button");
      skipBtn.type = "button"; skipBtn.className = "btn xs"; skipBtn.textContent = "Skip Date";
      skipBtn.addEventListener("click", () => goToStep(4));
      stepQuickAction.append(nextBtn, skipBtn);
    } else if (activeStep === 3) {
      const hasDate = layers.some((l) => l.type === "date");
      if (hasDate) {
        const remBtn = document.createElement("button");
        remBtn.type = "button"; remBtn.className = "btn xs danger"; remBtn.textContent = "Remove Date";
        remBtn.addEventListener("click", () => {
          pushUndo();
          const idx = layers.findIndex((l) => l.type === "date");
          if (idx >= 0) layers.splice(idx, 1);
          goToStep(4);
        });
        stepQuickAction.appendChild(remBtn);
      }
      const nextBtn = document.createElement("button");
      nextBtn.type = "button"; nextBtn.className = "btn xs primary"; nextBtn.textContent = "Next: Widgets →";
      nextBtn.addEventListener("click", () => goToStep(4));
      stepQuickAction.appendChild(nextBtn);
    } else if (activeStep === 4) {
      const addW = document.createElement("button");
      addW.type = "button"; addW.className = "btn xs"; addW.textContent = "+ Add Widget";
      addW.addEventListener("click", () => $("widgetModal").classList.add("show"));
      const saveB = document.createElement("button");
      saveB.type = "button"; saveB.className = "btn xs primary"; saveB.textContent = "✓ Save & Next";
      saveB.addEventListener("click", () => saveAndAdvance(true));
      stepQuickAction.append(addW, saveB);
    }
  }

  /* Canvas Layer Rendering */
  function renderCanvasLayers() {
    const layout = currentLayout();
    const layers = layout.layers || [];
    const now = new Date();
    const existing = new Map();
    layersStage.querySelectorAll(".canvas-layer").forEach((el) => existing.set(el.dataset.id, el));

    const keepIds = new Set();
    layers.forEach((layer, idx) => {
      keepIds.add(layer.id);
      let node = existing.get(layer.id);
      if (!node) {
        node = document.createElement("div");
        node.className = "canvas-layer";
        node.dataset.id = layer.id;
        node.innerHTML = `<div class="layer-inner"></div>
          <span class="handle nw" data-h="nw" title="Drag corner to resize"></span>
          <span class="handle n" data-h="n"></span>
          <span class="handle ne" data-h="ne" title="Drag corner to resize"></span>
          <span class="handle e" data-h="e"></span>
          <span class="handle se" data-h="se" title="Drag corner to resize"></span>
          <span class="handle s" data-h="s"></span>
          <span class="handle sw" data-h="sw" title="Drag corner to resize"></span>
          <span class="handle w" data-h="w"></span>
          <span class="handle rot" data-h="rot" title="Drag to rotate"></span>`;
        bindLayerPointer(node);
        layersStage.appendChild(node);
      }

      node.style.display = layer.visible ? "flex" : "none";
      node.style.zIndex = String(10 + idx);
      node.style.left = `${layer.x}%`;
      node.style.top = `${layer.y}%`;
      node.style.width = `${layer.w}%`;
      node.style.height = `${layer.h}%`;
      node.style.opacity = String(layer.opacity ?? 1);
      node.style.mixBlendMode = layer.blendMode || "normal";
      node.style.transform = `translate(-50%, -50%) rotate(${layer.rotation || 0}deg)`;
      node.classList.toggle("selected", layer.id === selectedId);
      node.classList.toggle("is-locked", Boolean(layer.locked));

      const inner = node.querySelector(":scope > .layer-inner");
      inner.classList.toggle("widget-inner", layer.type === "widget");

      if (layer.type === "clock") {
        SFM.Effects.renderClockInto(inner, layer, now, currentUPx, preset.customFonts);
      } else if (layer.type === "date" || layer.type === "text") {
        SFM.Effects.renderTextOrDateInto(inner, layer, now, currentUPx, preset.customFonts);
      } else if (layer.type === "widget") {
        SFM.Widgets.renderInto(inner, layer, now, currentUPx, preset.customFonts);
      }
    });

    for (const [id, el] of existing.entries()) {
      if (!keepIds.has(id)) el.remove();
    }
  }

  function tickLiveClock() {
    if (isDragging) return;
    const now = new Date();
    for (const layer of (currentLayout().layers || [])) {
      if (!layer.visible) continue;
      if (layer.type === "clock" || layer.type === "date" || layer.type === "text") {
        const node = layersStage.querySelector(`.canvas-layer[data-id="${layer.id}"]`);
        if (!node) continue;
        const inner = node.querySelector(":scope > .layer-inner");
        if (layer.type === "clock") SFM.Effects.renderClockInto(inner, layer, now, currentUPx, preset.customFonts);
        else SFM.Effects.renderTextOrDateInto(inner, layer, now, currentUPx, preset.customFonts);
      }
    }
  }

  /* ==========================================================================
     ROCK-SOLID FIGMA-GRADE DIRECT MANIPULATION
     - Uses e.preventDefault() + setPointerCapture so fast drags & iframe never drop events
     - Mutates style directly during move/rotate (60fps, zero DOM teardown!)
     - Corner handles anchor opposite corner & proportionally scale fontSize
     ========================================================================== */
  function bindLayerPointer(node) {
    node.addEventListener("pointerdown", (e) => {
      if (interactActive || pickerActive || e.button !== 0) return;
      e.preventDefault();
      e.stopPropagation();

      const id = node.dataset.id;
      const layer = currentLayout().layers.find((l) => l.id === id);
      if (!layer) return;

      const handleEl = e.target.closest ? e.target.closest(".handle") : null;
      const handle = handleEl ? handleEl.dataset.h : null;

      if (selectedId !== id) {
        selectedId = id;
        layersStage.querySelectorAll(".canvas-layer").forEach((el) => {
          el.classList.toggle("selected", el.dataset.id === id);
        });
        renderStepBar();
        renderLayerList();
        renderBottomDock();
        renderInspector();
      }
      if (layer.locked) return;

      const pointerId = e.pointerId;
      try { node.setPointerCapture(pointerId); } catch {}
      isDragging = true;
      document.body.classList.add("is-dragging");

      const rect = phoneScreen.getBoundingClientRect();
      const startX = e.clientX, startY = e.clientY;
      const orig = {
        x: layer.x, y: layer.y, w: layer.w, h: layer.h,
        left: layer.x - layer.w / 2,
        right: layer.x + layer.w / 2,
        top: layer.y - layer.h / 2,
        bottom: layer.y + layer.h / 2,
        rot: layer.rotation || 0,
        fontSize: layer.fontSize || 12
      };
      let moved = false;
      const inner = node.querySelector(":scope > .layer-inner");

      const xTargets = [0, 5, 50, 95, 100];
      const yTargets = [0, 6.2, 50, 95.5, 100];
      for (const other of currentLayout().layers) {
        if (other.id === layer.id || !other.visible) continue;
        xTargets.push(other.x, other.x - other.w / 2, other.x + other.w / 2);
        yTargets.push(other.y, other.y - other.h / 2, other.y + other.h / 2);
      }
      const snapVal = (val, targets, tol) => {
        for (const t of targets) {
          if (Math.abs(val - t) <= tol) return { v: t, snapped: t };
        }
        return { v: val, snapped: null };
      };

      const isCorner = Boolean(handle && ["nw", "ne", "sw", "se"].includes(handle));
      const isTextLike = layer.type === "clock" || layer.type === "date" || layer.type === "text";

      const onMove = (ev) => {
        if (ev.pointerId !== pointerId) return;
        const dxPct = ((ev.clientX - startX) / Math.max(1, rect.width)) * 100;
        const dyPct = ((ev.clientY - startY) / Math.max(1, rect.height)) * 100;
        if (!moved && Math.hypot(ev.clientX - startX, ev.clientY - startY) > 1.5) {
          pushUndo();
          moved = true;
        }
        if (!moved) return;

        snapV.classList.remove("show");
        snapH.classList.remove("show");

        if (handle === "rot") {
          const cx = rect.left + (orig.x / 100) * rect.width;
          const cy = rect.top + (orig.y / 100) * rect.height;
          let deg = Math.round((Math.atan2(ev.clientY - cy, ev.clientX - cx) * 180) / Math.PI + 90);
          if (ev.shiftKey) deg = Math.round(deg / 15) * 15;
          if (Math.abs(deg) < 4) deg = 0;
          layer.rotation = deg;
          node.style.transform = `translate(-50%, -50%) rotate(${deg}deg)`;
          showHud(`${deg}°`);
        } else if (handle) {
          let newLeft = orig.left, newRight = orig.right, newTop = orig.top, newBottom = orig.bottom;
          const minW = 10, minH = 4;

          if (handle.includes("e")) newRight = Math.min(100, Math.max(orig.left + minW, orig.right + dxPct));
          if (handle.includes("w")) newLeft = Math.max(0, Math.min(orig.right - minW, orig.left + dxPct));
          if (handle.includes("s")) newBottom = Math.min(100, Math.max(orig.top + minH, orig.bottom + dyPct));
          if (handle.includes("n")) newTop = Math.max(0, Math.min(orig.bottom - minH, orig.top + dyPct));

          const nw = +(newRight - newLeft).toFixed(2);
          const nh = +(newBottom - newTop).toFixed(2);
          layer.w = nw;
          layer.h = nh;
          layer.x = +(newLeft + nw / 2).toFixed(2);
          layer.y = +(newTop + nh / 2).toFixed(2);

          node.style.left = `${layer.x}%`;
          node.style.top = `${layer.y}%`;
          node.style.width = `${layer.w}%`;
          node.style.height = `${layer.h}%`;

          if (isCorner && isTextLike) {
            const scaleW = nw / Math.max(1, orig.w);
            const scaleH = nh / Math.max(1, orig.h);
            const scale = (scaleW + scaleH) / 2;
            layer.fontSize = +Math.max(0.5, orig.fontSize * scale).toFixed(2);
            const now = new Date();
            if (layer.type === "clock") SFM.Effects.renderClockInto(inner, layer, now, currentUPx, preset.customFonts);
            else SFM.Effects.renderTextOrDateInto(inner, layer, now, currentUPx, preset.customFonts);
            showHud(`Size ${layer.fontSize.toFixed(1)} · ${Math.round(nw)}% × ${Math.round(nh)}%`);
          } else {
            if (layer.type === "widget") {
              SFM.Widgets.renderInto(inner, layer, new Date(), currentUPx, preset.customFonts);
            }
            showHud(`${Math.round(nw)}% × ${Math.round(nh)}%`);
          }
        } else {
          let nx = orig.x + dxPct;
          let ny = orig.y + dyPct;
          if (!ev.altKey) {
            const sx = snapVal(nx, xTargets, 1.4);
            const sy = snapVal(ny, yTargets, 1.2);
            nx = sx.v; ny = sy.v;
            if (sx.snapped !== null) { snapV.style.left = `${sx.snapped}%`; snapV.classList.add("show"); }
            if (sy.snapped !== null) { snapH.style.top = `${sy.snapped}%`; snapH.classList.add("show"); }
          }
          layer.x = Math.max(0, Math.min(100, +nx.toFixed(2)));
          layer.y = Math.max(0, Math.min(100, +ny.toFixed(2)));
          node.style.left = `${layer.x}%`;
          node.style.top = `${layer.y}%`;
          showHud(`X ${layer.x.toFixed(1)}% · Y ${layer.y.toFixed(1)}%`);
        }
      };

      const finish = (ev) => {
        if (ev && ev.pointerId !== undefined && ev.pointerId !== pointerId) return;
        isDragging = false;
        document.body.classList.remove("is-dragging");
        try { node.releasePointerCapture(pointerId); } catch {}
        window.removeEventListener("pointermove", onMove);
        window.removeEventListener("pointerup", finish);
        window.removeEventListener("pointercancel", finish);
        snapV.classList.remove("show");
        snapH.classList.remove("show");
        hideHud();
        if (moved) {
          renderCanvasLayers();
          renderBottomDock();
          renderInspector();
          scheduleAutosave();
        }
      };

      window.addEventListener("pointermove", onMove);
      window.addEventListener("pointerup", finish);
      window.addEventListener("pointercancel", finish);
    });
  }

  /* ==========================================================================
     BOTTOM PRIMARY CONTROLS DOCK (Fast, uncramped everyday controls!)
     ========================================================================== */
  function renderBottomDock() {
    bottomDock.innerHTML = "";

    const makeDockGroup = (label) => {
      const g = document.createElement("div");
      g.className = "dock-group";
      if (label) {
        const l = document.createElement("span");
        l.className = "dock-label";
        l.textContent = label;
        g.appendChild(l);
      }
      return g;
    };

    const makeDockSlider = (label, val, min, max, step, defVal, suffix, onChange) => {
      const wrap = document.createElement("div");
      wrap.className = "dock-slider";
      const lbl = document.createElement("span");
      lbl.className = "dock-label";
      lbl.textContent = label;
      lbl.title = `Double-click to reset (${defVal})`;
      const r = document.createElement("input");
      r.type = "range"; r.min = min; r.max = max; r.step = step; r.value = val;
      r.title = `Double-click to reset (${defVal})`;
      const vSpan = document.createElement("span");
      vSpan.className = "val";
      vSpan.textContent = `${val}${suffix || ""}`;
      r.addEventListener("pointerdown", () => pushUndo());
      r.addEventListener("input", () => {
        const num = Number(r.value);
        vSpan.textContent = `${num}${suffix || ""}`;
        onChange(num);
      });
      const reset = () => { pushUndo(); r.value = defVal; vSpan.textContent = `${defVal}${suffix || ""}`; onChange(defVal); };
      r.addEventListener("dblclick", reset);
      lbl.addEventListener("dblclick", reset);
      wrap.append(lbl, r, vSpan);
      return wrap;
    };

    /* 1. BACKGROUND BOTTOM DOCK */
    if (selectedId === "background") {
      const bg = preset.background;
      const t = currentLayout().bgTransform;
      const a = bg.adjust;
      const updateBg = () => { SFM.Background.applyTransformAndAdjust(t, a, bg.overlays, currentUPx); scheduleAutosave(); };

      const gScene = makeDockGroup("Scene");
      const prevBtn = document.createElement("button");
      prevBtn.type = "button"; prevBtn.className = "btn sm"; prevBtn.textContent = "←";
      prevBtn.title = "Previous HTML background";
      prevBtn.addEventListener("click", () => loadSceneFromQueue(activeSceneIdx - 1));

      const nextBtn = document.createElement("button");
      nextBtn.type = "button"; nextBtn.className = "btn sm"; nextBtn.textContent = "→";
      nextBtn.title = "Next HTML background";
      nextBtn.addEventListener("click", () => loadSceneFromQueue(activeSceneIdx + 1));

      const folderBtn = document.createElement("button");
      folderBtn.type = "button"; folderBtn.className = "btn sm"; folderBtn.textContent = "Folder";
      folderBtn.title = "Open folder of HTML backgrounds";
      folderBtn.addEventListener("click", () => $("folderFileInput").click());

      gScene.append(prevBtn, nextBtn, folderBtn);
      bottomDock.appendChild(gScene);

      const gAdj = makeDockGroup();
      gAdj.appendChild(makeDockSlider("Dim", a.dim, 0, 85, 1, 12, "%", (v) => { a.dim = v; updateBg(); }));
      gAdj.appendChild(makeDockSlider("Blur", a.blur, 0, 6, 0.1, 0, "", (v) => { a.blur = v; updateBg(); }));
      gAdj.appendChild(makeDockSlider("Zoom", t.scale, 0.5, 2.5, 0.02, 1, "×", (v) => { t.scale = v; updateBg(); }));
      bottomDock.appendChild(gAdj);

      const gTools = makeDockGroup();
      const pickBtn = document.createElement("button");
      pickBtn.type = "button";
      pickBtn.className = `btn sm ${pickerActive ? "active" : ""}`;
      pickBtn.textContent = pickerActive ? "Done" : "Hide HUD";
      pickBtn.title = "Hide Scene Clock / HUD elements";
      pickBtn.addEventListener("click", () => togglePicker(!pickerActive));
      gTools.appendChild(pickBtn);
      bottomDock.appendChild(gTools);
      return;
    }

    const layer = getSelectedLayer();
    if (!layer) return;
    const update = () => { renderCanvasLayers(); scheduleAutosave(); };

    /* 2. CLOCK / DATE / TEXT BOTTOM DOCK */
    if (layer.type === "clock" || layer.type === "date" || layer.type === "text") {
      if (layer.type === "clock") {
        const gLay = makeDockGroup("Layout");
        const sel = document.createElement("select");
        sel.className = "ctrl-select";
        sel.style.height = "27px";
        SFM.CLOCK_LAYOUTS.forEach((l) => {
          const o = document.createElement("option");
          o.value = l.id; o.textContent = l.name;
          if (l.id === layer.layout) o.selected = true;
          sel.appendChild(o);
        });
        sel.addEventListener("change", () => { pushUndo(); layer.layout = sel.value; update(); });
        gLay.appendChild(sel);
        bottomDock.appendChild(gLay);
      }

      const gFont = makeDockGroup("Font");
      const fSel = document.createElement("select");
      fSel.className = "ctrl-select";
      fSel.style.cssText = "height:27px;max-width:140px;";
      [
        ...SFM.BUILTIN_FONTS.map((f) => ({ id: f.id, name: f.name })),
        ...(preset.customFonts || []).map((cf) => ({ id: cf.id, name: cf.name }))
      ].forEach((f) => {
        const o = document.createElement("option");
        o.value = f.id; o.textContent = f.name;
        if (f.id === layer.fontId) o.selected = true;
        fSel.appendChild(o);
      });
      fSel.addEventListener("change", () => {
        pushUndo();
        layer.fontId = fSel.value;
        const bf = SFM.BUILTIN_FONTS.find((x) => x.id === fSel.value);
        if (bf && bf.variants && bf.variants.length) layer.fontVariant = bf.variants[0].id;
        update();
        renderInspector();
      });
      gFont.appendChild(fSel);
      gFont.appendChild(makeDockSlider("Size", layer.fontSize, 1, layer.type === "clock" ? 80 : 48, 0.5, layer.type === "clock" ? 22 : 4, "", (v) => { layer.fontSize = v; update(); }));
      bottomDock.appendChild(gFont);

      // Quick Digit Finish Pills (Clean, Outline, Gradient, Liquid Glass, Frosted Glass, Neon, Chrome)
      const gFin = makeDockGroup("Finish");
      const strip = document.createElement("div");
      strip.className = "pill-strip";
      const activeFin = SFM.Effects.detectActiveFinish(layer.effects);
      SFM.DIGIT_FINISHES.forEach((fin) => {
        const b = document.createElement("button");
        b.type = "button";
        b.className = `pill-btn ${activeFin === fin.id ? "active" : ""}`;
        b.textContent = fin.label;
        b.addEventListener("click", () => {
          pushUndo();
          SFM.Effects.applyFinishPreset(layer.effects, fin.id);
          update();
          renderBottomDock();
          renderInspector();
        });
        strip.appendChild(b);
      });
      gFin.appendChild(strip);
      bottomDock.appendChild(gFin);

      // Quick Color Swatches
      const gCol = makeDockGroup();
      const sw = document.createElement("div");
      sw.className = "dock-swatches";
      SFM.COLOR_SWATCHES.slice(0, 8).forEach((c) => {
        const b = document.createElement("button");
        b.type = "button"; b.className = "dock-swatch"; b.style.background = c; b.title = c;
        b.addEventListener("click", () => {
          pushUndo();
          if (layer.effects.liquidGlassEnabled || layer.effects.frostedGlassEnabled) layer.effects.glassTintColor = c;
          else if (layer.effects.neonEnabled) { layer.effects.neonColor = c; layer.effects.strokeColor = c; }
          else if (layer.effects.strokeEnabled && layer.effects.outlineHollow) layer.effects.strokeColor = c;
          else layer.effects.fillColor = c;
          update();
          renderInspector();
        });
        sw.appendChild(b);
      });
      gCol.appendChild(sw);
      bottomDock.appendChild(gCol);
      return;
    }

    /* 3. WIDGET BOTTOM DOCK */
    if (layer.type === "widget") {
      const meta = SFM.WIDGET_CATALOG.find((w) => w.id === layer.widgetType) || SFM.WIDGET_CATALOG[0];

      const gVar = makeDockGroup("Style");
      const vSel = document.createElement("select");
      vSel.className = "ctrl-select";
      vSel.style.height = "27px";
      meta.variants.forEach((v) => {
        const o = document.createElement("option");
        o.value = v.id; o.textContent = v.name;
        if (v.id === layer.variant) o.selected = true;
        vSel.appendChild(o);
      });
      vSel.addEventListener("change", () => { pushUndo(); layer.variant = vSel.value; update(); });
      gVar.appendChild(vSel);
      bottomDock.appendChild(gVar);

      const gSz = makeDockGroup("Size");
      const szStrip = document.createElement("div");
      szStrip.className = "pill-strip";
      SFM.WIDGET_SIZE_PRESETS.forEach((sp) => {
        const b = document.createElement("button");
        b.type = "button"; b.className = "pill-btn"; b.textContent = sp.label;
        b.addEventListener("click", () => { pushUndo(); layer.w = sp.w; layer.h = sp.h; update(); renderInspector(); });
        szStrip.appendChild(b);
      });
      gSz.appendChild(szStrip);
      bottomDock.appendChild(gSz);

      const gMat = makeDockGroup("Glass");
      const mStrip = document.createElement("div");
      mStrip.className = "pill-strip";
      [["liquid", "Liquid"], ["frost", "Frost"], ["none", "None"]].forEach(([id, lbl]) => {
        const b = document.createElement("button");
        b.type = "button"; b.className = `pill-btn ${layer.material === id ? "active" : ""}`; b.textContent = lbl;
        b.addEventListener("click", () => { pushUndo(); layer.material = id; update(); renderBottomDock(); renderInspector(); });
        mStrip.appendChild(b);
      });
      gMat.appendChild(mStrip);
      if (layer.material !== "none") {
        gMat.appendChild(makeDockSlider("Refract", layer.refraction, 0, 48, 1, 24, "", (v) => { layer.refraction = v; update(); }));
      }
      bottomDock.appendChild(gMat);
    }
  }

  /* ==========================================================================
     LEFT PANE: Layers + Scene Queue + Saved Faces Library
     ========================================================================== */
  function renderLayerList() {
    const layers = currentLayout().layers || [];
    layerList.innerHTML = "";

    [...layers].reverse().forEach((layer) => {
      const idx = layers.indexOf(layer);
      const item = document.createElement("div");
      item.className = `layer-item ${layer.id === selectedId ? "selected" : ""} ${!layer.visible ? "is-hidden" : ""}`;
      item.innerHTML = `
        <span class="layer-badge">${layer.type === "widget" ? "WDG" : escHtml(layer.type.slice(0, 3))}</span>
        <span class="layer-title">${escHtml(layer.name)}</span>
        <div class="layer-actions">
          <button type="button" data-act="up" title="Move Up">↑</button>
          <button type="button" data-act="down" title="Move Down">↓</button>
          <button type="button" data-act="vis" title="Toggle Visibility">${layer.visible ? "👁" : "⊘"}</button>
          <button type="button" data-act="lock" title="Toggle Lock">${layer.locked ? "🔒" : "🔓"}</button>
          <button type="button" data-act="dup" title="Duplicate">⧉</button>
          <button type="button" data-act="del" title="Delete">×</button>
        </div>`;

      item.addEventListener("click", (e) => {
        const btn = e.target.closest("button");
        if (btn) {
          e.stopPropagation();
          const act = btn.dataset.act;
          if (act === "vis") { pushUndo(); layer.visible = !layer.visible; }
          else if (act === "lock") { pushUndo(); layer.locked = !layer.locked; }
          else if (act === "up" && idx < layers.length - 1) { pushUndo(); [layers[idx], layers[idx + 1]] = [layers[idx + 1], layers[idx]]; }
          else if (act === "down" && idx > 0) { pushUndo(); [layers[idx], layers[idx - 1]] = [layers[idx - 1], layers[idx]]; }
          else if (act === "dup") { duplicateLayer(layer); return; }
          else if (act === "del") {
            pushUndo();
            layers.splice(idx, 1);
            if (selectedId === layer.id) selectedId = layers[0] ? layers[0].id : "background";
          }
          syncAll(false);
          return;
        }
        selectedId = layer.id;
        syncAll(false);
      });
      layerList.appendChild(item);
    });

    const bgItem = document.createElement("div");
    bgItem.className = `layer-item ${selectedId === "background" ? "selected" : ""}`;
    bgItem.innerHTML = `<span class="layer-badge">BG</span><span class="layer-title">${escHtml(preset.background.displayName || "HTML Background")}</span>`;
    bgItem.addEventListener("click", () => { selectedId = "background"; syncAll(false); });
    layerList.appendChild(bgItem);
  }

  function renderSceneQueue() {
    queueBadge.textContent = String(sceneQueue.length);
    const doneCount = sceneQueue.filter((s) => s.done).length;
    sceneQueueProgress.textContent = doneCount ? `${doneCount}/${sceneQueue.length} saved` : "";
    sceneQueueList.innerHTML = "";
    sceneQueue.forEach((sc, i) => {
      const el = document.createElement("div");
      el.className = `scene-item ${i === activeSceneIdx ? "active" : ""} ${sc.done ? "done" : ""}`;
      el.innerHTML = `<span class="scene-status">${sc.done ? "✓" : (i + 1)}</span><span class="scene-name">${escHtml(sc.name)}</span>`;
      el.addEventListener("click", () => loadSceneFromQueue(i));
      sceneQueueList.appendChild(el);
    });
  }

  /* Switch to a scene from the queue — starts from a clean known state (no style bleed) */
  async function loadSceneFromQueue(idx) {
    if (!sceneQueue.length) return;
    const wrapped = (idx + sceneQueue.length) % sceneQueue.length;
    activeSceneIdx = wrapped;
    const sc = sceneQueue[wrapped];

    pushUndo();
    hideBanner();
    const fresh = SFM.createDefaultPreset ? SFM.createDefaultPreset() : preset;
    preset.id = "preset_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 6);
    preset.name = cleanSceneTitle(sc.name);
    preset.createdAt = new Date().toISOString();
    preset.customFonts = [];
    preset.background = {
      sourceType: sc.sourceType,
      entryPath: sc.entryPath,
      displayName: sc.name,
      files: sc.files || null,
      dataUrl: null,
      adjust: SFM.defaultBgAdjust(),
      overlays: SFM.defaultBgOverlays(),
      playback: { paused: false, speed: 1 },
      hiddenSelectors: []
    };
    if (fresh && fresh.layouts) {
      preset.layouts = fresh.layouts;
    }

    selectedId = "background";
    await syncBackground(true);
    syncAll(false);
    showToast(`Loaded scene: ${sc.name}`);
  }

  function duplicateLayer(layer) {
    pushUndo();
    const copy = JSON.parse(JSON.stringify(layer));
    copy.id = `layer_${copy.type}_${Math.random().toString(36).slice(2, 7)}`;
    copy.name = `${layer.name} Copy`;
    copy.x = Math.min(92, layer.x + 3);
    copy.y = Math.min(92, layer.y + 3);
    copy.locked = false;
    currentLayout().layers.push(copy);
    selectedId = copy.id;
    syncAll(false);
    showToast("Layer duplicated");
  }

  /* ==========================================================================
     RIGHT PANE: PRO PRIORITY INSPECTOR
     - Zero overlap: stacked sliders, Figma 2x2 Transform grid, min-width: 0
     - Strict hierarchy: Most important controls UPFRONT, Detailed drawers at BOTTOM
     ========================================================================== */
  function makeSlider(label, value, min, max, step, defaultVal, onChange, suffix, opts) {
    const noMax = !!(opts && opts.noMax);
    const wrap = document.createElement("div");
    wrap.className = "pro-slider";
    const head = document.createElement("div");
    head.className = "pro-slider-head";
    const lbl = document.createElement("span");
    lbl.className = "pro-slider-label";
    lbl.textContent = label;
    lbl.title = `Double-click to reset (${defaultVal})`;

    const num = document.createElement("input");
    num.type = "number"; num.className = "pro-slider-num";
    num.min = min;
    if (!noMax) num.max = max;
    num.step = step; num.value = value;

    const range = document.createElement("input");
    range.type = "range"; range.min = min; range.max = noMax ? Math.max(max, Number(value) || max) : max;
    range.step = step; range.value = Math.min(Number(range.max), Number(value));
    range.title = `Double-click to reset (${defaultVal})`;

    const commit = (v) => {
      let n = Number(v);
      if (Number.isNaN(n)) return;
      n = Math.max(min, noMax ? n : Math.min(max, n));
      if (noMax && n > Number(range.max)) range.max = n;
      range.value = n; num.value = n;
      onChange(n);
    };
    range.addEventListener("pointerdown", () => pushUndo());
    range.addEventListener("input", () => commit(range.value));
    num.addEventListener("change", () => { pushUndo(); commit(num.value); });
    const reset = () => { pushUndo(); commit(defaultVal); };
    lbl.addEventListener("dblclick", reset);
    range.addEventListener("dblclick", reset);

    head.append(lbl, num);
    wrap.append(head, range);
    return wrap;
  }

  function makeSelect(label, value, options, onChange) {
    const row = document.createElement("div");
    row.className = "pro-field";
    const lbl = document.createElement("span");
    lbl.className = "pro-field-label"; lbl.textContent = label;
    const sel = document.createElement("select");
    sel.className = "ctrl-select";
    options.forEach((opt) => {
      const o = document.createElement("option");
      o.value = opt.value; o.textContent = opt.label;
      if (opt.value === value) o.selected = true;
      sel.appendChild(o);
    });
    sel.addEventListener("change", () => { pushUndo(); onChange(sel.value); });
    row.append(lbl, sel);
    return row;
  }

  function makeCheck(label, checked, onChange) {
    const row = document.createElement("label");
    row.className = "pro-toggle";
    const span = document.createElement("span"); span.textContent = label;
    const inp = document.createElement("input"); inp.type = "checkbox"; inp.checked = Boolean(checked);
    inp.addEventListener("change", () => { pushUndo(); onChange(inp.checked); });
    row.append(span, inp);
    return row;
  }

  function makeColor(label, value, onChange) {
    const row = document.createElement("div");
    row.className = "pro-field";
    const lbl = document.createElement("span"); lbl.className = "pro-field-label"; lbl.textContent = label;
    const wrap = document.createElement("div");
    wrap.className = "pro-color-wrap";
    const inp = document.createElement("input"); inp.type = "color"; inp.value = value || "#ffffff";
    const hex = document.createElement("input"); hex.type = "text"; hex.className = "ctrl-input";
    hex.value = value || "#ffffff";
    let colorPushed = false;
    inp.addEventListener("pointerdown", () => { colorPushed = false; });
    inp.addEventListener("input", () => {
      if (!colorPushed) { pushUndo(); colorPushed = true; }
      hex.value = inp.value; onChange(inp.value);
    });
    inp.addEventListener("change", () => { colorPushed = false; });
    hex.addEventListener("change", () => { pushUndo(); inp.value = hex.value; onChange(hex.value); });
    wrap.append(inp, hex);
    row.append(lbl, wrap);
    return row;
  }

  function makeSection(title) {
    const s = document.createElement("div");
    s.className = "insp-section";
    if (title) {
      const h = document.createElement("div");
      h.className = "insp-section-title"; h.textContent = title;
      s.appendChild(h);
    }
    return s;
  }

  function makeDetailedDivider(text) {
    const d = document.createElement("div");
    d.className = "detailed-divider";
    d.textContent = text || "Detailed";
    return d;
  }

  function makeDrawer(title, openByDefault) {
    const d = document.createElement("details");
    d.className = "adv-drawer";
    if (openByDefault) d.open = true;
    const s = document.createElement("summary");
    s.textContent = title;
    const body = document.createElement("div"); body.className = "drawer-body";
    d.append(s, body);
    return { details: d, body };
  }

  /* Figma-Style Compact 2x2 Transform Grid + Quick Align */
  function makeTransformSection(layer, update) {
    const sec = makeSection("Transform");
    const grid = document.createElement("div");
    grid.className = "tf-grid";

    const cell = (prefix, val, min, max, step, onCommit) => {
      const c = document.createElement("label");
      c.className = "tf-cell";
      const p = document.createElement("span"); p.className = "tf-prefix"; p.textContent = prefix;
      const inp = document.createElement("input");
      inp.type = "number"; inp.className = "tf-input";
      inp.min = min; inp.max = max; inp.step = step; inp.value = +Number(val).toFixed(1);
      inp.addEventListener("change", () => {
        const n = Math.max(min, Math.min(max, Number(inp.value)));
        if (Number.isNaN(n)) return;
        pushUndo(); onCommit(n); inp.value = +n.toFixed(1); update();
      });
      c.append(p, inp);
      return c;
    };

    grid.append(
      cell("X", layer.x, 0, 100, 0.5, (v) => { layer.x = v; }),
      cell("Y", layer.y, 0, 100, 0.5, (v) => { layer.y = v; }),
      cell("W", layer.w, 8, 100, 0.5, (v) => { layer.w = v; }),
      cell("H", layer.h, 4, 100, 0.5, (v) => { layer.h = v; })
    );
    sec.appendChild(grid);

    const alignBar = document.createElement("div");
    alignBar.className = "align-bar";
    const mkAlign = (label, title, fn) => {
      const b = document.createElement("button");
      b.type = "button"; b.className = "btn xs"; b.textContent = label; b.title = title;
      b.addEventListener("click", () => { pushUndo(); fn(); update(); renderInspector(); });
      return b;
    };
    alignBar.append(
      mkAlign("Left", "Align Left", () => { layer.x = +(layer.w / 2 + 4).toFixed(1); }),
      mkAlign("Center H", "Center Horizontally", () => { layer.x = 50; }),
      mkAlign("Center V", "Center Vertically", () => { layer.y = 50; }),
      mkAlign("Right", "Align Right", () => { layer.x = +(96 - layer.w / 2).toFixed(1); })
    );
    sec.appendChild(alignBar);
    return sec;
  }

  function makeFontSelectControl(layer, onChanged) {
    const opts = [];
    SFM.BUILTIN_FONTS.forEach((f) => opts.push({ value: f.id, label: f.name }));
    (preset.customFonts || []).forEach((f) => opts.push({ value: f.id, label: `${f.name} (Custom)` }));
    return makeSelect("Font", layer.fontId, opts, (fid) => {
      layer.fontId = fid;
      const bf = SFM.BUILTIN_FONTS.find((f) => f.id === fid);
      if (bf && bf.variants && bf.variants[0]) layer.fontVariant = bf.variants[0].id;
      onChanged();
      renderBottomDock();
      renderInspector();
    });
  }

  function appendFontWeightAndUpload(parent, layer, onChanged) {
    const bf = SFM.BUILTIN_FONTS.find((f) => f.id === layer.fontId);
    if (bf && bf.variants && bf.variants.length > 1) {
      parent.appendChild(makeSelect("Weight", layer.fontVariant, bf.variants.map((v) => ({ value: v.id, label: v.label })), (v) => {
        layer.fontVariant = v;
        onChanged();
      }));
    }
    const upBtn = document.createElement("button");
    upBtn.type = "button"; upBtn.className = "btn sm";
    upBtn.textContent = "+ Upload Font (.ttf / .otf / .woff2)";
    upBtn.addEventListener("click", () => $("customFontInput").click());
    parent.appendChild(upBtn);
  }

  /* UPFRONT Finish & Color Section (Clean, Outline, Gradient, Liquid Glass, Frosted Glass, Neon, Chrome) */
  function appendUpfrontFinishSection(parent, layer, update) {
    const fx = layer.effects || (layer.effects = SFM.defaultEffects());
    const activeFin = SFM.Effects.detectActiveFinish(fx);

    const sec = makeSection("Finish & Color");
    const grid = document.createElement("div");
    grid.className = "chip-grid";
    SFM.DIGIT_FINISHES.forEach((fin) => {
      const b = document.createElement("button");
      b.type = "button";
      b.className = `chip-btn ${activeFin === fin.id ? "active" : ""}`;
      b.textContent = fin.label;
      b.addEventListener("click", () => {
        pushUndo();
        SFM.Effects.applyFinishPreset(fx, fin.id);
        update(); renderBottomDock(); renderInspector();
      });
      grid.appendChild(b);
    });
    sec.appendChild(grid);

    // Direct controls ONLY for the active finish (never cluttering with irrelevant sliders!)
    if (activeFin === "clean") {
      const sw = document.createElement("div"); sw.className = "swatches";
      SFM.COLOR_SWATCHES.slice(0, 6).forEach((hex) => {
        const c = document.createElement("button"); c.type = "button"; c.className = "swatch";
        c.style.background = hex; c.title = hex;
        c.addEventListener("click", () => { pushUndo(); fx.fillType = "solid"; fx.fillColor = hex; update(); renderInspector(); });
        sw.appendChild(c);
      });
      sec.appendChild(sw);
      sec.appendChild(makeColor("Color", fx.fillColor, (v) => { fx.fillType = "solid"; fx.fillColor = v; update(); }));
    } else if (activeFin === "outline") {
      sec.appendChild(makeCheck("Hollow Outline", fx.outlineHollow, (v) => { fx.outlineHollow = v; update(); }));
      sec.appendChild(makeSlider("Stroke Width", fx.strokeWidth, 0.1, 2.5, 0.05, 0.55, (v) => { fx.strokeWidth = v; update(); }));
      sec.appendChild(makeColor("Stroke Color", fx.strokeColor, (v) => { fx.strokeColor = v; update(); }));
    } else if (activeFin === "gradient") {
      const presetsBox = document.createElement("div"); presetsBox.className = "grad-presets";
      SFM.GRADIENT_PRESETS.forEach((gp) => {
        const b = document.createElement("button");
        b.type = "button"; b.className = "grad-chip"; b.textContent = gp.name;
        b.style.background = `linear-gradient(${gp.angle}deg, ${gp.start}, ${gp.end})`;
        b.addEventListener("click", () => {
          pushUndo(); fx.fillType = "gradient"; fx.gradStart = gp.start; fx.gradEnd = gp.end; fx.gradAngle = gp.angle;
          update(); renderInspector();
        });
        presetsBox.appendChild(b);
      });
      sec.appendChild(presetsBox);
      sec.appendChild(makeColor("Start", fx.gradStart, (v) => { fx.gradStart = v; update(); }));
      sec.appendChild(makeColor("End", fx.gradEnd, (v) => { fx.gradEnd = v; update(); }));
      sec.appendChild(makeSlider("Angle", fx.gradAngle, 0, 360, 1, 165, (v) => { fx.gradAngle = v; update(); }));
    } else if (activeFin === "liquid" || activeFin === "frost") {
      sec.appendChild(makeSelect("Tone", fx.glassTone || "light", [
        { value: "light", label: "Light Glass" },
        { value: "dark", label: "Dark Glass" }
      ], (v) => { fx.glassTone = v; update(); }));
      sec.appendChild(makeSlider("Refraction", fx.glassRefraction ?? 22, 0, 48, 1, 22, (v) => { fx.glassRefraction = v; update(); }));
      if (activeFin === "frost") {
        sec.appendChild(makeSlider("Frost Blur", fx.glassFrost ?? 4.5, 0.5, 12, 0.5, 4.5, (v) => { fx.glassFrost = v; update(); }));
      }
      sec.appendChild(makeSlider("Specular Rim", fx.glassRim ?? 0.72, 0, 1, 0.02, 0.72, (v) => { fx.glassRim = v; update(); }));
      sec.appendChild(makeColor("Glass Tint", fx.glassTintColor || "#ffffff", (v) => { fx.glassTintColor = v; update(); }));
    } else if (activeFin === "neon") {
      sec.appendChild(makeColor("Neon Color", fx.neonColor, (v) => { fx.neonColor = v; fx.strokeColor = v; update(); }));
      sec.appendChild(makeSlider("Glow Power", fx.neonIntensity, 0.5, 10, 0.2, 3.0, (v) => { fx.neonIntensity = v; update(); }));
    }

    parent.appendChild(sec);
  }

  /* DETAILED Bottom Drawers for Text/Clock Effects (Always Collapsed by Default) */
  function appendDetailedEffectsDrawers(parent, layer, update) {
    const fx = layer.effects || (layer.effects = SFM.defaultEffects());

    if (fx.liquidGlassEnabled || fx.frostedGlassEnabled) {
      const dGlass = makeDrawer("Glass Fine-Tuning (Tint & Dispersion)");
      dGlass.body.appendChild(makeSlider("Tint Opacity", fx.glassTintOpacity ?? 0.22, 0, 0.8, 0.02, 0.22, (v) => { fx.glassTintOpacity = v; update(); }));
      dGlass.body.appendChild(makeSlider("Dispersion", fx.glassDispersion ?? 0.16, 0, 0.5, 0.02, 0.16, (v) => { fx.glassDispersion = v; update(); }));
      parent.appendChild(dGlass.details);
    }

    const dShadow = makeDrawer("Shadows, Glow & Outline");
    dShadow.body.appendChild(makeCheck("Outline Stroke", fx.strokeEnabled, (v) => { fx.strokeEnabled = v; update(); renderInspector(); }));
    if (fx.strokeEnabled) {
      dShadow.body.appendChild(makeCheck("Hollow Outline", fx.outlineHollow, (v) => { fx.outlineHollow = v; update(); }));
      dShadow.body.appendChild(makeSlider("Stroke Width", fx.strokeWidth, 0.1, 2.5, 0.05, 0.55, (v) => { fx.strokeWidth = v; update(); }));
      dShadow.body.appendChild(makeColor("Stroke Color", fx.strokeColor, (v) => { fx.strokeColor = v; update(); }));
    }
    (fx.shadows || []).forEach((s, i) => {
      dShadow.body.appendChild(makeCheck(`Shadow ${i + 1}`, s.enabled, (v) => { s.enabled = v; update(); renderInspector(); }));
      if (s.enabled) {
        dShadow.body.appendChild(makeSlider(`S${i + 1} Offset X`, s.x, -6, 6, 0.1, 0, (v) => { s.x = v; update(); }));
        dShadow.body.appendChild(makeSlider(`S${i + 1} Offset Y`, s.y, -6, 6, 0.1, 0.8, (v) => { s.y = v; update(); }));
        dShadow.body.appendChild(makeSlider(`S${i + 1} Blur`, s.blur, 0, 12, 0.2, 3.2, (v) => { s.blur = v; update(); }));
        dShadow.body.appendChild(makeSlider(`S${i + 1} Opacity`, s.opacity, 0, 1, 0.05, 0.45, (v) => { s.opacity = v; update(); }));
        dShadow.body.appendChild(makeColor(`S${i + 1} Color`, s.color, (v) => { s.color = v; update(); }));
      }
    });
    dShadow.body.appendChild(makeCheck("Soft Glow", fx.glowEnabled, (v) => { fx.glowEnabled = v; update(); renderInspector(); }));
    if (fx.glowEnabled) {
      dShadow.body.appendChild(makeColor("Glow Color", fx.glowColor, (v) => { fx.glowColor = v; update(); }));
      dShadow.body.appendChild(makeSlider("Glow Radius", fx.glowIntensity, 0.5, 12, 0.2, 3.5, (v) => { fx.glowIntensity = v; update(); }));
    }
    dShadow.body.appendChild(makeCheck("Letter Blur", fx.blurEnabled, (v) => { fx.blurEnabled = v; update(); renderInspector(); }));
    if (fx.blurEnabled) dShadow.body.appendChild(makeSlider("Blur Amount", fx.blurAmount, 0, 3, 0.05, 0.4, (v) => { fx.blurAmount = v; update(); }));
    parent.appendChild(dShadow.details);

    const d3d = makeDrawer("3D Extrude, Emboss & Curve");
    d3d.body.appendChild(makeCheck("3D Extrude", fx.extrudeEnabled, (v) => { fx.extrudeEnabled = v; update(); renderInspector(); }));
    if (fx.extrudeEnabled) {
      d3d.body.appendChild(makeSlider("Depth", fx.extrudeDepth, 0.2, 4, 0.1, 1.4, (v) => { fx.extrudeDepth = v; update(); }));
      d3d.body.appendChild(makeSlider("Angle", fx.extrudeAngle, 0, 360, 5, 135, (v) => { fx.extrudeAngle = v; update(); }));
      d3d.body.appendChild(makeColor("Color", fx.extrudeColor, (v) => { fx.extrudeColor = v; update(); }));
    }
    d3d.body.appendChild(makeCheck("Emboss", fx.embossEnabled, (v) => { fx.embossEnabled = v; update(); renderInspector(); }));
    if (fx.embossEnabled) d3d.body.appendChild(makeSlider("Strength", fx.embossStrength, 0.1, 2, 0.05, 0.5, (v) => { fx.embossStrength = v; update(); }));
    d3d.body.appendChild(makeCheck("Long Shadow", fx.longShadowEnabled, (v) => { fx.longShadowEnabled = v; update(); renderInspector(); }));
    if (fx.longShadowEnabled) {
      d3d.body.appendChild(makeSlider("Length", fx.longShadowLength, 1, 14, 0.5, 5, (v) => { fx.longShadowLength = v; update(); }));
      d3d.body.appendChild(makeSlider("Angle", fx.longShadowAngle, 0, 360, 5, 135, (v) => { fx.longShadowAngle = v; update(); }));
      d3d.body.appendChild(makeColor("Color", fx.longShadowColor, (v) => { fx.longShadowColor = v; update(); }));
      d3d.body.appendChild(makeSlider("Opacity", fx.longShadowOpacity, 0.05, 1, 0.05, 0.32, (v) => { fx.longShadowOpacity = v; update(); }));
    }
    d3d.body.appendChild(makeCheck("Curved Text", fx.curvedEnabled, (v) => { fx.curvedEnabled = v; update(); renderInspector(); }));
    if (fx.curvedEnabled) d3d.body.appendChild(makeSlider("Curve Arc", fx.curveRadius, -100, 100, 1, 42, (v) => { fx.curveRadius = v; update(); }));
    parent.appendChild(d3d.details);

    const dBack = makeDrawer("Readability Backing (Optional Box)");
    dBack.body.appendChild(makeCheck("Enable Backing", fx.backingEnabled, (v) => { fx.backingEnabled = v; update(); renderInspector(); }));
    if (fx.backingEnabled) {
      dBack.body.appendChild(makeColor("Color", fx.backingColor, (v) => { fx.backingColor = v; update(); }));
      dBack.body.appendChild(makeSlider("Opacity", fx.backingOpacity, 0, 1, 0.02, 0.32, (v) => { fx.backingOpacity = v; update(); }));
      dBack.body.appendChild(makeSlider("Blur", fx.backingBlur, 0, 8, 0.2, 2, (v) => { fx.backingBlur = v; update(); }));
      dBack.body.appendChild(makeSlider("Radius", fx.backingRadius, 0, 12, 0.2, 3, (v) => { fx.backingRadius = v; update(); }));
    }
    parent.appendChild(dBack.details);
  }

  function extractStyle(layer) {
    if (layer.type === "widget") {
      return JSON.parse(JSON.stringify({
        material: layer.material, appearance: layer.appearance, refraction: layer.refraction,
        dispersion: layer.dispersion, frostAmount: layer.frostAmount, tintColor: layer.tintColor,
        tintOpacity: layer.tintOpacity, cornerRadius: layer.cornerRadius, borderWidth: layer.borderWidth,
        borderColor: layer.borderColor, borderOpacity: layer.borderOpacity, shadowStrength: layer.shadowStrength,
        textColor: layer.textColor, fontId: layer.fontId, fontVariant: layer.fontVariant, padding: layer.padding
      }));
    }
    return JSON.parse(JSON.stringify({
      fontId: layer.fontId, fontVariant: layer.fontVariant, letterSpacing: layer.letterSpacing,
      lineHeight: layer.lineHeight, opacity: layer.opacity, blendMode: layer.blendMode, effects: layer.effects
    }));
  }

  function applyStyle(layer, styleObj) {
    Object.assign(layer, JSON.parse(JSON.stringify(styleObj)));
  }

  function appendStylePresetsSection(parent, layer) {
    const dSp = makeDrawer("Saved Style Presets");
    const saveBtn = document.createElement("button");
    saveBtn.type = "button"; saveBtn.className = "btn sm"; saveBtn.textContent = "+ Save Current Style";
    saveBtn.addEventListener("click", async () => {
      const name = prompt("Style preset name:", `${layer.name} Style`);
      if (!name) return;
      stylePresets.push({ id: "sp_" + Date.now().toString(36), name, type: layer.type === "widget" ? "widget" : "text", style: extractStyle(layer) });
      await SFM.Presets.saveStylePresets(stylePresets);
      renderInspector();
      showToast("Style preset saved");
    });
    dSp.body.appendChild(saveBtn);

    stylePresets.filter((sp) => sp.type === (layer.type === "widget" ? "widget" : "text")).forEach((sp) => {
      const row = document.createElement("div");
      row.style.cssText = "display:flex;gap:4px;";
      const ab = document.createElement("button");
      ab.type = "button"; ab.className = "btn sm"; ab.style.flex = "1"; ab.textContent = sp.name;
      ab.addEventListener("click", () => { pushUndo(); applyStyle(layer, sp.style); syncAll(false); showToast(`Applied "${sp.name}"`); });
      const db = document.createElement("button");
      db.type = "button"; db.className = "btn sm danger"; db.textContent = "×";
      db.addEventListener("click", async () => { stylePresets = stylePresets.filter((x) => x.id !== sp.id); await SFM.Presets.saveStylePresets(stylePresets); renderInspector(); });
      row.append(ab, db);
      dSp.body.appendChild(row);
    });
    parent.appendChild(dSp.details);
  }

  function renderInspector() {
    inspBody.innerHTML = "";

    /* 1. BACKGROUND INSPECTOR (Essential Upfront -> Detailed at Bottom) */
    if (selectedId === "background") {
      inspTitle.textContent = "Background";
      inspSubtitle.textContent = preset.background.displayName || "Step 01 · Scene";
      const bg = preset.background;
      const t = currentLayout().bgTransform;
      const a = bg.adjust;
      const o = bg.overlays;
      const updateBg = () => { SFM.Background.applyTransformAndAdjust(t, a, o, currentUPx); scheduleAutosave(); };

      // UPFRONT: Scene Source + Essential Look
      const sSrc = makeSection("Scene");
      const btnRow = document.createElement("div"); btnRow.style.cssText = "display:flex;gap:6px;";
      const folderB = document.createElement("button"); folderB.type = "button"; folderB.className = "btn primary sm"; folderB.style.flex = "1"; folderB.textContent = "Open Folder";
      folderB.addEventListener("click", () => $("folderFileInput").click());
      const fileB = document.createElement("button"); fileB.type = "button"; fileB.className = "btn sm"; fileB.textContent = "+ .html";
      fileB.addEventListener("click", () => $("htmlFileInput").click());
      btnRow.append(folderB, fileB);
      sSrc.appendChild(btnRow);
      sSrc.appendChild(makeSelect("Fit", t.fit, [{ value: "cover", label: "Cover" }, { value: "contain", label: "Contain" }], (v) => { t.fit = v; updateBg(); }));
      inspBody.appendChild(sSrc);

      const sLook = makeSection("Essential Look");
      sLook.appendChild(makeSlider("Dim", a.dim, 0, 85, 1, 14, (v) => { a.dim = v; updateBg(); renderBottomDock(); }));
      sLook.appendChild(makeSlider("Blur", a.blur, 0, 10, 0.2, 0, (v) => { a.blur = v; updateBg(); renderBottomDock(); }));
      sLook.appendChild(makeSlider("Brightness", a.brightness, 30, 180, 1, 100, (v) => { a.brightness = v; updateBg(); }));
      sLook.appendChild(makeSlider("Scale", t.scale, 0.5, 2.4, 0.02, 1, (v) => { t.scale = v; updateBg(); renderBottomDock(); }));
      inspBody.appendChild(sLook);

      // DETAILED CONTROLS AT VERY BOTTOM (Collapsed by default)
      inspBody.appendChild(makeDetailedDivider("Detailed Controls"));

      const dColor = makeDrawer("Color Grading");
      dColor.body.appendChild(makeSlider("Contrast", a.contrast, 40, 180, 1, 100, (v) => { a.contrast = v; updateBg(); }));
      dColor.body.appendChild(makeSlider("Saturation", a.saturation, 0, 200, 1, 100, (v) => { a.saturation = v; updateBg(); }));
      dColor.body.appendChild(makeSlider("Hue", a.hue, -180, 180, 1, 0, (v) => { a.hue = v; updateBg(); }));
      dColor.body.appendChild(makeSlider("Warmth", a.warmth, -50, 50, 1, 0, (v) => { a.warmth = v; updateBg(); }));
      dColor.body.appendChild(makeSlider("Grayscale", a.grayscale, 0, 100, 1, 0, (v) => { a.grayscale = v; updateBg(); }));
      dColor.body.appendChild(makeSlider("Sepia", a.sepia, 0, 100, 1, 0, (v) => { a.sepia = v; updateBg(); }));
      inspBody.appendChild(dColor.details);

      const dOv = makeDrawer("Overlays (Tint, Gradient, Vignette, Grain)");
      dOv.body.appendChild(makeCheck("Color Tint", o.tintEnabled, (v) => { o.tintEnabled = v; updateBg(); renderInspector(); }));
      if (o.tintEnabled) {
        dOv.body.appendChild(makeColor("Tint Color", o.tintColor, (v) => { o.tintColor = v; updateBg(); }));
        dOv.body.appendChild(makeSlider("Tint Alpha", o.tintOpacity, 0, 1, 0.02, 0.25, (v) => { o.tintOpacity = v; updateBg(); }));
        dOv.body.appendChild(makeSelect("Blend", o.tintBlend, SFM.BLEND_MODES.map((m) => ({ value: m, label: m })), (v) => { o.tintBlend = v; updateBg(); }));
      }
      dOv.body.appendChild(makeCheck("Gradient Overlay", o.gradientEnabled, (v) => { o.gradientEnabled = v; updateBg(); renderInspector(); }));
      if (o.gradientEnabled) {
        dOv.body.appendChild(makeSlider("Angle", o.gradAngle, 0, 360, 1, 180, (v) => { o.gradAngle = v; updateBg(); }));
        dOv.body.appendChild(makeColor("Top Stop", o.gradStartColor, (v) => { o.gradStartColor = v; updateBg(); }));
        dOv.body.appendChild(makeSlider("Top Alpha", o.gradStartOpacity, 0, 1, 0.02, 0.35, (v) => { o.gradStartOpacity = v; updateBg(); }));
        dOv.body.appendChild(makeColor("Bottom Stop", o.gradEndColor, (v) => { o.gradEndColor = v; updateBg(); }));
        dOv.body.appendChild(makeSlider("Bottom Alpha", o.gradEndOpacity, 0, 1, 0.02, 0.45, (v) => { o.gradEndOpacity = v; updateBg(); }));
        dOv.body.appendChild(makeSlider("Opacity", o.gradOpacity, 0, 1, 0.02, 0.85, (v) => { o.gradOpacity = v; updateBg(); }));
      }
      dOv.body.appendChild(makeSlider("Vignette", o.vignette, 0, 100, 1, 22, (v) => { o.vignette = v; updateBg(); }));
      dOv.body.appendChild(makeSlider("Film Grain", o.grain, 0, 100, 1, 0, (v) => { o.grain = v; updateBg(); }));
      dOv.body.appendChild(makeSlider("Scanlines", o.scanlines, 0, 100, 1, 0, (v) => { o.scanlines = v; updateBg(); }));
      dOv.body.appendChild(makeCheck("Progressive Blur", o.progBlurEnabled, (v) => { o.progBlurEnabled = v; updateBg(); renderInspector(); }));
      if (o.progBlurEnabled) {
        dOv.body.appendChild(makeSelect("Edge", o.progBlurEdge, [{ value: "top", label: "Top" }, { value: "bottom", label: "Bottom" }], (v) => { o.progBlurEdge = v; updateBg(); }));
        dOv.body.appendChild(makeSlider("Height %", o.progBlurSize, 10, 70, 1, 32, (v) => { o.progBlurSize = v; updateBg(); }));
        dOv.body.appendChild(makeSlider("Strength", o.progBlurStrength, 0.5, 6, 0.1, 2.2, (v) => { o.progBlurStrength = v; updateBg(); }));
      }
      inspBody.appendChild(dOv.details);

      const dTrans = makeDrawer("Transform & Playback");
      dTrans.body.appendChild(makeSlider("Position X", t.x, -60, 60, 1, 0, (v) => { t.x = v; updateBg(); }));
      dTrans.body.appendChild(makeSlider("Position Y", t.y, -60, 60, 1, 0, (v) => { t.y = v; updateBg(); }));
      dTrans.body.appendChild(makeSlider("Rotation", t.rotation, -180, 180, 1, 0, (v) => { t.rotation = v; updateBg(); }));
      const flipRow = document.createElement("div"); flipRow.style.cssText = "display:flex;gap:5px;";
      const fh = document.createElement("button"); fh.type = "button"; fh.className = `btn sm ${t.flipX ? "active" : ""}`; fh.style.flex = "1"; fh.textContent = "Flip H";
      fh.addEventListener("click", () => { pushUndo(); t.flipX = !t.flipX; updateBg(); renderInspector(); });
      const fv = document.createElement("button"); fv.type = "button"; fv.className = `btn sm ${t.flipY ? "active" : ""}`; fv.style.flex = "1"; fv.textContent = "Flip V";
      fv.addEventListener("click", () => { pushUndo(); t.flipY = !t.flipY; updateBg(); renderInspector(); });
      const rst = document.createElement("button"); rst.type = "button"; rst.className = "btn sm"; rst.textContent = "Reset";
      rst.addEventListener("click", () => { pushUndo(); Object.assign(t, SFM.defaultBgTransform()); updateBg(); renderInspector(); renderBottomDock(); });
      flipRow.append(fh, fv, rst);
      dTrans.body.appendChild(flipRow);

      const pRow = document.createElement("div"); pRow.style.cssText = "display:flex;gap:5px;";
      const pauseBtn = document.createElement("button");
      pauseBtn.type = "button"; pauseBtn.className = `btn sm ${bg.playback.paused ? "active" : ""}`; pauseBtn.style.flex = "1";
      pauseBtn.textContent = bg.playback.paused ? "▶ Resume" : "❚❚ Pause";
      pauseBtn.addEventListener("click", () => { bg.playback.paused = !bg.playback.paused; SFM.Background.setPlayback(bg.playback.paused, bg.playback.speed); renderInspector(); });
      const restartBtn = document.createElement("button"); restartBtn.type = "button"; restartBtn.className = "btn sm"; restartBtn.style.flex = "1"; restartBtn.textContent = "↻ Restart";
      restartBtn.addEventListener("click", () => SFM.Background.restart(bg));
      pRow.append(pauseBtn, restartBtn);
      dTrans.body.appendChild(pRow);
      dTrans.body.appendChild(makeSlider("Speed", bg.playback.speed, 0.25, 3, 0.25, 1, (v) => { bg.playback.speed = v; SFM.Background.setPlayback(bg.playback.paused, v); }));
      inspBody.appendChild(dTrans.details);

      const dHide = makeDrawer(`Hide HTML Elements (${(bg.hiddenSelectors || []).length})`);
      const pickBtn = document.createElement("button");
      pickBtn.type = "button"; pickBtn.className = `btn sm ${pickerActive ? "active" : ""}`;
      pickBtn.textContent = pickerActive ? "Cancel Picker" : "Pick Element on Phone to Hide";
      pickBtn.addEventListener("click", () => togglePicker(!pickerActive));
      dHide.body.appendChild(pickBtn);
      if (bg.hiddenSelectors && bg.hiddenSelectors.length) {
        const chips = document.createElement("div"); chips.className = "chip-list";
        bg.hiddenSelectors.forEach((sel, i) => {
          const ch = document.createElement("span"); ch.className = "sel-chip";
          const lblSpan = document.createElement("span"); lblSpan.textContent = sel;
          const delBtn = document.createElement("button"); delBtn.type = "button"; delBtn.title = "Show again"; delBtn.textContent = "×";
          ch.append(lblSpan, delBtn);
          delBtn.addEventListener("click", () => {
            pushUndo(); bg.hiddenSelectors.splice(i, 1); SFM.Background.setHiddenSelectors(bg.hiddenSelectors); renderInspector();
          });
          chips.appendChild(ch);
        });
        dHide.body.appendChild(chips);
      }
      inspBody.appendChild(dHide.details);
      return;
    }

    const layer = getSelectedLayer();
    if (!layer) return;
    const update = () => { renderCanvasLayers(); scheduleAutosave(); };

    /* 2. CLOCK INSPECTOR (Upfront: Transform, Typography, Finish -> Detailed at Bottom) */
    if (layer.type === "clock") {
      inspTitle.textContent = "Clock";
      inspSubtitle.textContent = "Drag layer to move · Drag corners to resize";

      inspBody.appendChild(makeTransformSection(layer, update));

      const sType = makeSection("Typography");
      sType.appendChild(makeFontSelectControl(layer, update));
      sType.appendChild(makeSlider("Size", layer.fontSize, 0.5, 80, 0.5, 20, (v) => { layer.fontSize = v; update(); renderBottomDock(); }, "", { noMax: true }));
      sType.appendChild(makeSelect("Layout", layer.layout, SFM.CLOCK_LAYOUTS.map((x) => ({ value: x.id, label: x.name })), (v) => { layer.layout = v; update(); renderBottomDock(); }));
      appendFontWeightAndUpload(sType, layer, update);
      inspBody.appendChild(sType);

      appendUpfrontFinishSection(inspBody, layer, update);

      // DETAILED AT VERY BOTTOM
      inspBody.appendChild(makeDetailedDivider("Detailed Controls"));

      const dTime = makeDrawer("Time Format & Parts (H / M / : / S)");
      dTime.body.appendChild(makeCheck("24-Hour Clock", layer.hour24, (v) => { layer.hour24 = v; update(); }));
      dTime.body.appendChild(makeCheck("Show Seconds", layer.showSeconds, (v) => { layer.showSeconds = v; update(); }));
      dTime.body.appendChild(makeCheck("Leading Zero", layer.leadingZero, (v) => { layer.leadingZero = v; update(); }));
      dTime.body.appendChild(makeSelect("Colon", layer.colonStyle, SFM.COLON_STYLES.map((c) => ({ value: c.id, label: c.label })), (v) => { layer.colonStyle = v; update(); }));
      dTime.body.appendChild(makeCheck("Blink Colon", layer.colonBlink, (v) => { layer.colonBlink = v; update(); }));
      [["hours", "Hours"], ["minutes", "Minutes"], ["colon", "Colon"], ["seconds", "Seconds"]].forEach(([key, lbl]) => {
        const p = layer.parts[key] || (layer.parts[key] = SFM.defaultPartStyle());
        dTime.body.appendChild(makeCheck(`Custom ${lbl}`, p.enabled, (v) => { p.enabled = v; update(); renderInspector(); }));
        if (p.enabled) {
          dTime.body.appendChild(makeColor(`${lbl} Color`, p.color, (v) => { p.color = v; update(); }));
          dTime.body.appendChild(makeSlider(`${lbl} Opacity`, p.opacity, 0.05, 1, 0.05, 1, (v) => { p.opacity = v; update(); }));
          dTime.body.appendChild(makeSlider(`${lbl} Scale`, p.scale, 0.4, 1.8, 0.05, 1, (v) => { p.scale = v; update(); }));
          dTime.body.appendChild(makeSlider(`${lbl} Offset Y`, p.offsetY, -0.5, 0.5, 0.02, 0, (v) => { p.offsetY = v; update(); }));
        }
      });
      inspBody.appendChild(dTime.details);

      const dSpace = makeDrawer("Spacing, Rotation & Blend");
      dSpace.body.appendChild(makeSlider("Rotation", layer.rotation, -180, 180, 1, 0, (v) => { layer.rotation = v; update(); }));
      dSpace.body.appendChild(makeSlider("Tracking", layer.letterSpacing, -0.15, 0.4, 0.01, -0.02, (v) => { layer.letterSpacing = v; update(); }));
      dSpace.body.appendChild(makeSlider("Line Height", layer.lineHeight, 0.7, 1.6, 0.02, 0.94, (v) => { layer.lineHeight = v; update(); }));
      dSpace.body.appendChild(makeSelect("Align", layer.align, [{ value: "left", label: "Left" }, { value: "center", label: "Center" }, { value: "right", label: "Right" }], (v) => { layer.align = v; update(); }));
      dSpace.body.appendChild(makeSlider("Opacity", layer.opacity, 0.05, 1, 0.02, 1, (v) => { layer.opacity = v; update(); }));
      dSpace.body.appendChild(makeSelect("Blend", layer.blendMode, SFM.BLEND_MODES.map((m) => ({ value: m, label: m })), (v) => { layer.blendMode = v; update(); }));
      inspBody.appendChild(dSpace.details);

      appendDetailedEffectsDrawers(inspBody, layer, update);
      appendStylePresetsSection(inspBody, layer);
      return;
    }

    /* 3. DATE & TEXT INSPECTOR */
    if (layer.type === "date" || layer.type === "text") {
      inspTitle.textContent = layer.type === "date" ? "Date" : "Text";
      inspSubtitle.textContent = "Drag layer to move · Drag corners to resize";

      inspBody.appendChild(makeTransformSection(layer, update));

      const sMain = makeSection(layer.type === "date" ? "Date & Font" : "Text & Font");
      if (layer.type === "date") {
        sMain.appendChild(makeSelect("Format", layer.format, SFM.DATE_FORMATS.map((f) => ({ value: f.id, label: f.label })), (v) => { layer.format = v; update(); renderBottomDock(); }));
      } else {
        const inp = document.createElement("input");
        inp.type = "text"; inp.className = "ctrl-input"; inp.value = layer.content || "";
        inp.placeholder = "Tokens: {day} {date} {month} {battery}";
        inp.addEventListener("input", () => { layer.content = inp.value; update(); });
        sMain.appendChild(inp);
      }
      sMain.appendChild(makeFontSelectControl(layer, update));
      sMain.appendChild(makeSlider("Size", layer.fontSize, 0.5, 48, 0.2, 4.4, (v) => { layer.fontSize = v; update(); renderBottomDock(); }, "", { noMax: true }));
      sMain.appendChild(makeCheck("Uppercase", layer.uppercase, (v) => { layer.uppercase = v; update(); }));
      appendFontWeightAndUpload(sMain, layer, update);
      inspBody.appendChild(sMain);

      appendUpfrontFinishSection(inspBody, layer, update);

      // DETAILED AT VERY BOTTOM
      inspBody.appendChild(makeDetailedDivider("Detailed Controls"));

      const dSpace = makeDrawer("Spacing, Rotation & Blend");
      dSpace.body.appendChild(makeSlider("Rotation", layer.rotation, -180, 180, 1, 0, (v) => { layer.rotation = v; update(); }));
      dSpace.body.appendChild(makeSlider("Tracking", layer.letterSpacing, -0.1, 0.4, 0.01, 0.08, (v) => { layer.letterSpacing = v; update(); }));
      dSpace.body.appendChild(makeSlider("Opacity", layer.opacity, 0.05, 1, 0.02, 0.92, (v) => { layer.opacity = v; update(); }));
      dSpace.body.appendChild(makeSelect("Align", layer.align, [{ value: "left", label: "Left" }, { value: "center", label: "Center" }, { value: "right", label: "Right" }], (v) => { layer.align = v; update(); }));
      dSpace.body.appendChild(makeSelect("Blend", layer.blendMode, SFM.BLEND_MODES.map((m) => ({ value: m, label: m })), (v) => { layer.blendMode = v; update(); }));
      inspBody.appendChild(dSpace.details);

      appendDetailedEffectsDrawers(inspBody, layer, update);
      appendStylePresetsSection(inspBody, layer);
      return;
    }

    /* 4. WIDGET INSPECTOR */
    if (layer.type === "widget") {
      const meta = SFM.WIDGET_CATALOG.find((w) => w.id === layer.widgetType) || SFM.WIDGET_CATALOG[0];
      inspTitle.textContent = layer.name;
      inspSubtitle.textContent = "Drag corners to resize";

      inspBody.appendChild(makeTransformSection(layer, update));

      const sStyle = makeSection("Widget Style");
      if (meta.variants && meta.variants.length > 1) {
        sStyle.appendChild(makeSelect("Variant", layer.variant, meta.variants.map((v) => ({ value: v.id, label: v.name })), (v) => { layer.variant = v; update(); renderBottomDock(); }));
      }
      const matGrid = document.createElement("div"); matGrid.className = "chip-grid";
      [["none", "No Glass"], ["liquid", "Liquid"], ["frost", "Frost"]].forEach(([m, lbl]) => {
        const b = document.createElement("button"); b.type = "button";
        b.className = `chip-btn ${layer.material === m ? "active" : ""}`; b.textContent = lbl;
        b.addEventListener("click", () => { pushUndo(); layer.material = m; update(); renderBottomDock(); renderInspector(); });
        matGrid.appendChild(b);
      });
      sStyle.appendChild(matGrid);
      if (layer.material !== "none") {
        sStyle.appendChild(makeSelect("Glass Tone", layer.appearance, [{ value: "dark", label: "Dark Glass" }, { value: "light", label: "Light Glass" }], (v) => { layer.appearance = v; update(); }));
      }
      sStyle.appendChild(makeColor("Text Color", layer.textColor, (v) => { layer.textColor = v; update(); }));
      inspBody.appendChild(sStyle);

      const sType = makeSection("Typography");
      sType.appendChild(makeFontSelectControl(layer, update));
      sType.appendChild(makeSlider("Font Size", layer.fontSize ?? 3.1, 0.5, 16, 0.2, 3.1, (v) => { layer.fontSize = v; update(); }, "", { noMax: true }));
      sType.appendChild(makeSlider("Letter Spacing", layer.letterSpacing ?? 0, -0.1, 0.5, 0.01, 0, (v) => { layer.letterSpacing = v; update(); }));
      sType.appendChild(makeSlider("Line Height", layer.lineHeight ?? 1.2, 0.7, 2.2, 0.05, 1.2, (v) => { layer.lineHeight = v; update(); }));
      appendFontWeightAndUpload(sType, layer, update);
      inspBody.appendChild(sType);

      // DETAILED AT VERY BOTTOM
      inspBody.appendChild(makeDetailedDivider("Detailed Controls"));

      const dGlass = makeDrawer("Optical Glass Tuning");
      if (layer.material !== "none") {
        dGlass.body.appendChild(makeSlider("Refraction", layer.refraction, 0, 48, 1, 24, (v) => { layer.refraction = v; update(); }));
        if (layer.material === "frost") {
          dGlass.body.appendChild(makeSlider("Frost Blur", layer.frostAmount, 1, 14, 0.5, 4.5, (v) => { layer.frostAmount = v; update(); }));
        }
        dGlass.body.appendChild(makeSlider("Dispersion", layer.dispersion, 0, 0.5, 0.02, 0.16, (v) => { layer.dispersion = v; update(); }));
      }
      dGlass.body.appendChild(makeColor("Tint Color", layer.tintColor, (v) => { layer.tintColor = v; update(); }));
      dGlass.body.appendChild(makeSlider("Tint Opacity", layer.tintOpacity, 0, 0.6, 0.02, 0.06, (v) => { layer.tintOpacity = v; update(); }));
      inspBody.appendChild(dGlass.details);

      const dShape = makeDrawer("Shape & Border");
      dShape.body.appendChild(makeSlider("Corner Radius", layer.cornerRadius, 0, 14, 0.5, 5.5, (v) => { layer.cornerRadius = v; update(); }));
      dShape.body.appendChild(makeSlider("Border Width", layer.borderWidth, 0, 1, 0.05, 0.22, (v) => { layer.borderWidth = v; update(); }));
      dShape.body.appendChild(makeColor("Border Color", layer.borderColor, (v) => { layer.borderColor = v; update(); }));
      dShape.body.appendChild(makeSlider("Border Alpha", layer.borderOpacity, 0, 1, 0.05, 0.18, (v) => { layer.borderOpacity = v; update(); }));
      dShape.body.appendChild(makeSlider("Shadow", layer.shadowStrength, 0, 1, 0.05, 0.35, (v) => { layer.shadowStrength = v; update(); }));
      dShape.body.appendChild(makeSlider("Padding", layer.padding, 0.8, 6, 0.2, 2.6, (v) => { layer.padding = v; update(); }));
      dShape.body.appendChild(makeSlider("Rotation", layer.rotation, -180, 180, 1, 0, (v) => { layer.rotation = v; update(); }));
      dShape.body.appendChild(makeSlider("Opacity", layer.opacity, 0.1, 1, 0.02, 1, (v) => { layer.opacity = v; update(); }));
      inspBody.appendChild(dShape.details);

      appendStylePresetsSection(inspBody, layer);

      const sampleBanner = document.createElement("div");
      sampleBanner.className = "sample-note";
      sampleBanner.textContent = `Preview data only. Saved keys: ${(layer.dataRequirements || meta.dataRequirements).join(", ")}.`;
      inspBody.appendChild(sampleBanner);
    }
  }

  /* ==========================================================================
     SAVED PRESETS LIBRARY (Non-Overwriting Save + Auto-Load Background!)
     ========================================================================== */
  function renderPresetGrid() {
    savedBadge.textContent = String(library.length);
    const q = (presetSearchInput.value || "").trim().toLowerCase();
    const filtered = library.filter((p) => {
      if (!q) return true;
      return (p.name || "").toLowerCase().includes(q) || (p.tags || []).some((t) => t.toLowerCase().includes(q));
    });

    presetGrid.innerHTML = "";
    if (!filtered.length) {
      presetGrid.innerHTML = `<div style="grid-column:1/-1;color:var(--muted);font-size:11.5px;text-align:center;padding:20px 8px;">No saved faces yet. Click <b>Save Face</b> or <b>Save &amp; Next →</b> above.</div>`;
      return;
    }

    filtered.forEach((p) => {
      const card = document.createElement("div");
      card.className = `preset-card ${p.id === preset.id ? "active" : ""}`;
      const thumbDiv = document.createElement("div");
      thumbDiv.className = "preset-thumb";
      if (p.thumbnailDataUrl && SFM.Security.isSafeImageDataUrl(p.thumbnailDataUrl)) {
        const img = document.createElement("img");
        img.src = p.thumbnailDataUrl;
        img.alt = "";
        thumbDiv.appendChild(img);
      } else {
        thumbDiv.textContent = "No preview";
      }
      const metaDiv = document.createElement("div");
      metaDiv.className = "preset-meta";
      const nameDiv = document.createElement("div");
      nameDiv.className = "preset-meta-name";
      nameDiv.textContent = p.name || "";
      const btnsDiv = document.createElement("div");
      btnsDiv.className = "preset-meta-btns";
      btnsDiv.innerHTML = `
            <button type="button" data-a="dup" title="Duplicate">Dup</button>
            <button type="button" data-a="ren" title="Rename">Ren</button>
            <button type="button" data-a="del" title="Delete">Del</button>`;
      metaDiv.append(nameDiv, btnsDiv);
      card.append(thumbDiv, metaDiv);

      card.addEventListener("click", async (e) => {
        const b = e.target.closest("button");
        if (b) {
          e.stopPropagation();
          const act = b.dataset.a;
          if (act === "dup") {
            const clone = JSON.parse(JSON.stringify(p));
            clone.id = "preset_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 5);
            clone.name = `${p.name} Copy`;
            await SFM.Presets.savePreset(clone);
            library = await SFM.Presets.loadLibrary();
            renderPresetGrid();
            showToast("Face duplicated");
          } else if (act === "ren") {
            const nn = prompt("Rename face:", p.name);
            if (!nn) return;
            p.name = nn.trim();
            if (p.id === preset.id) { preset.name = p.name; presetNameInput.value = p.name; }
            await SFM.Presets.savePreset(p);
            library = await SFM.Presets.loadLibrary();
            renderPresetGrid();
          } else if (act === "del") {
            if (!confirm(`Delete face "${p.name}"?`)) return;
            await SFM.Presets.deletePreset(p.id);
            library = await SFM.Presets.loadLibrary();
            renderPresetGrid();
            showToast("Face deleted");
          }
          return;
        }
        // Automatically loads the saved face AND its exact HTML background!
        preset = JSON.parse(JSON.stringify(p));
        selectedId = currentLayout().layers[0] ? currentLayout().layers[0].id : "background";
        await registerCustomFonts();
        syncAll(true);
        showToast(`Loaded "${preset.name}" + background`);
      });

      presetGrid.appendChild(card);
    });
  }

  function nextFaceNumberName() {
    let maxN = 0;
    for (const p of library) {
      const m = /^Face_No_(\d+)$/i.exec(p.name || "");
      if (m) maxN = Math.max(maxN, Number(m[1]));
    }
    return `Face_No_${maxN + 1}`;
  }

  /* Save in place (updates existing face) OR Save as New (Face_No_N) */
  async function saveAndAdvance(advanceToNext, forceNew) {
    preset.thumbnailDataUrl = await SFM.Background.captureThumbnail(preset, "portrait");
    preset.thumbnailLandscapeDataUrl = await SFM.Background.captureThumbnail(preset, "landscape");

    const existing = library.find((p) => p.id === preset.id);
    const toSave = JSON.parse(JSON.stringify(preset));
    if (forceNew || !existing) {
      toSave.id = "preset_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 6);
      if (forceNew) {
        toSave.name = nextFaceNumberName();
      }
      toSave.createdAt = new Date().toISOString();
    }
    toSave.updatedAt = new Date().toISOString();
    await SFM.Presets.savePreset(toSave);
    preset.id = toSave.id;
    preset.name = toSave.name;
    library = await SFM.Presets.loadLibrary();

    if (sceneQueue[activeSceneIdx]) sceneQueue[activeSceneIdx].done = true;
    renderSceneQueue();
    renderPresetGrid();

    if (advanceToNext && sceneQueue.length > 1) {
      showToast(`Saved "${toSave.name}" — loading next background...`);
      await loadSceneFromQueue(activeSceneIdx + 1);
    } else {
      presetNameInput.value = preset.name;
      showToast(`Saved "${toSave.name}" (${library.length} total)`);
    }
  }

  /* Element Hider Picker Toggle */
  function togglePicker(active) {
    pickerActive = Boolean(active);
    SFM.Background.setPickerMode(pickerActive);
    phoneScreen.classList.toggle("interact-mode", pickerActive || interactActive);
    if (pickerActive) showBanner("Click any built-in clock or HUD button inside the HTML background to hide it.");
    else hideBanner();
    renderBottomDock();
    renderInspector();
  }

  /* File size & count caps (F-047) */
  const MAX_IMG_OR_HTML_BYTES = 10 * 1024 * 1024;  // 10 MiB
  const MAX_VIDEO_BYTES = 25 * 1024 * 1024;        // 25 MiB
  const MAX_FONT_BYTES = 5 * 1024 * 1024;          // 5 MiB
  const MAX_ZIP_BYTES = 20 * 1024 * 1024;          // 20 MiB
  const MAX_UPLOAD_FILES = 100;

  function fsAuthHeaders(extra) {
    const h = Object.assign({}, extra || {});
    const tok = window.__SOLENNE_FS_TOKEN__ || window.__SOLENNE_BRIDGE_TOKEN__;
    if (typeof tok === "string" && tok.length > 0) {
      h["X-Solenne-Token"] = tok;
    }
    return h;
  }

  function bridgeAuthHeaders(extra) {
    const h = Object.assign({}, extra || {});
    const tok = window.__SOLENNE_BRIDGE_TOKEN__;
    if (typeof tok === "string" && tok.length > 0) {
      h["X-Solenne-Token"] = tok;
    }
    return h;
  }

  /* Load single .html OR a whole folder of HTML faces into the Scene Queue! */
  async function loadUploadedFiles(fileList) {
    if (!fileList || !fileList.length) return;
    if (fileList.length > MAX_UPLOAD_FILES) {
      showToast(`Too many files (max ${MAX_UPLOAD_FILES})`);
      return;
    }

    // Direct user media support: Image, GIF, MP4, WebM
    if (fileList.length === 1) {
      const f = fileList[0];
      const isVid = f.type.startsWith("video/") || /\.(mp4|webm|mov)$/i.test(f.name);
      const isImg = f.type.startsWith("image/") || /\.(png|jpe?g|webp|gif|bmp)$/i.test(f.name);
      if (isVid || isImg) {
        const cap = isVid ? MAX_VIDEO_BYTES : MAX_IMG_OR_HTML_BYTES;
        if (f.size > cap) {
          showToast(`File too large (max ${Math.round(cap / (1024 * 1024))} MiB)`);
          return;
        }
        const dataUrl = await new Promise((res, rej) => {
          const r = new FileReader();
          r.onload = () => res(r.result);
          r.onerror = rej;
          r.readAsDataURL(f);
        });
        if (!SFM.Security.isSafeMediaDataUrl(dataUrl)) {
          showToast("Unsupported media format (use PNG, JPEG, WebP, GIF, MP4, or WebM)");
          return;
        }
        pushUndo();
        preset.background = {
          ...preset.background,
          sourceType: "media",
          mediaKind: isVid ? "video" : "image",
          mime: f.type || (isVid ? "video/mp4" : "image/png"),
          dataUrl,
          entryFile: f.name,
          entryPath: f.name,
          displayName: f.name.replace(/\.[^.]+$/, "")
        };
        preset.name = preset.background.displayName;
        syncAll(true);
        showToast(`Loaded ${isVid ? "video" : "image"} background`);
        return;
      }
    }

    const allFiles = Object.create(null);
    const htmlPaths = [];
    for (const f of fileList) {
      const rawRel = String(f.webkitRelativePath || f.name || "");
      if (!SFM.Security.isSafeRelPath(rawRel)) {
        showToast(`Rejected unsafe file path: ${rawRel}`);
        return;
      }
      const isVid = f.type.startsWith("video/") || /\.(mp4|webm)$/i.test(rawRel);
      const isFont = /\.(ttf|otf|woff2?)$/i.test(rawRel);
      const cap = isVid ? MAX_VIDEO_BYTES : (isFont ? MAX_FONT_BYTES : MAX_IMG_OR_HTML_BYTES);
      if (f.size > cap) {
        showToast(`File "${f.name}" exceeds ${Math.round(cap / (1024 * 1024))} MiB limit`);
        return;
      }
      let buf;
      try {
        buf = new Uint8Array(await f.arrayBuffer());
      } catch (err) {
        console.error("[Face Studio] Failed to read uploaded file:", f.name, err);
        showToast(`Could not read "${f.name}"`);
        return;
      }
      allFiles[rawRel] = { mime: f.type || "application/octet-stream", base64: SFM.Zip.bytesToBase64(buf) };
      if (/\.html?$/i.test(rawRel)) htmlPaths.push(rawRel);
    }
    if (!htmlPaths.length) {
      showToast("No image, video, or .html files found");
      return;
    }
    htmlPaths.sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));

    if (htmlPaths.length > 1) {
      // Multi-face folder mode! Every .html file becomes a scene in the queue
      sceneQueue = htmlPaths.map((hp) => ({
        key: hp,
        name: hp.split("/").pop(),
        sourceType: "uploaded",
        entryPath: hp,
        files: allFiles,
        done: false
      }));
      activeSceneIdx = 0;
      renderSceneQueue();
      // Switch left pane to Scenes tab so user sees their entire folder immediately
      switchLeftTab("faces");
      await loadSceneFromQueue(0);
      showToast(`Loaded ${htmlPaths.length} HTML faces from folder!`);
    } else {
      const entry = htmlPaths[0];
      const sc = {
        key: entry + "_" + Date.now(),
        name: entry.split("/").pop(),
        sourceType: "uploaded",
        entryPath: entry,
        files: allFiles,
        done: false
      };
      sceneQueue.unshift(sc);
      activeSceneIdx = 0;
      renderSceneQueue();
      await loadSceneFromQueue(0);
    }
  }

  async function readEntryRecursive(entry, prefix = "") {
    if (entry.isFile) {
      return new Promise((resolve) => {
        entry.file((file) => {
          Object.defineProperty(file, "webkitRelativePath", { value: prefix + file.name });
          resolve([file]);
        });
      });
    }
    if (entry.isDirectory) {
      const reader = entry.createReader();
      const entries = await new Promise((resolve) => {
        const all = [];
        const readBatch = () => reader.readEntries((batch) => {
          if (!batch.length) resolve(all);
          else { all.push(...batch); readBatch(); }
        });
        readBatch();
      });
      const files = [];
      for (const child of entries) files.push(...(await readEntryRecursive(child, prefix + entry.name + "/")));
      return files;
    }
    return [];
  }

  function switchLeftTab(tabName) {
    document.querySelectorAll("#leftTabs button").forEach((b) => {
      b.classList.toggle("active", b.dataset.tab === tabName);
    });
    $("tabLayers").style.display = tabName === "layers" ? "flex" : "none";
    $("tabFaces").style.display = tabName === "faces" ? "flex" : "none";
    $("tabPresets").style.display = tabName === "presets" ? "flex" : "none";
    if (tabName === "presets") renderPresetGrid();
    if (tabName === "faces") renderSceneQueue();
  }

  /* Full UI Sync */
  function syncAll(reloadBg) {
    presetNameInput.value = preset.name || "Untitled Face";
    framePresetSelect.value = preset.frame.presetId || "9_19_5";
    customFrameInputs.style.display = preset.frame.presetId === "custom" ? "flex" : "none";
    customFrameW.value = preset.frame.width;
    customFrameH.value = preset.frame.height;

    document.querySelectorAll("#orientSeg button").forEach((b) => {
      b.classList.toggle("active", b.dataset.orient === orientation);
    });

    updatePhoneFrame();
    if (reloadBg) syncBackground(true);
    else syncBackground(false);
    renderStepBar();
    renderLayerList();
    renderSceneQueue();
    renderBottomDock();
    renderInspector();
    renderPresetGrid();
  }

  /* Event Wiring */
  function bindEvents() {
    SFM.FRAME_PRESETS.forEach((fp) => {
      const o = document.createElement("option");
      o.value = fp.id; o.textContent = fp.name;
      framePresetSelect.appendChild(o);
    });
    framePresetSelect.addEventListener("change", () => {
      const fp = SFM.FRAME_PRESETS.find((x) => x.id === framePresetSelect.value);
      if (!fp) return;
      pushUndo();
      preset.frame.presetId = fp.id;
      if (fp.id !== "custom") { preset.frame.width = fp.w; preset.frame.height = fp.h; preset.frame.notch = fp.notch; }
      customFrameInputs.style.display = fp.id === "custom" ? "flex" : "none";
      customFrameW.value = preset.frame.width; customFrameH.value = preset.frame.height;
      updatePhoneFrame();
    });
    [customFrameW, customFrameH].forEach((inp) => {
      inp.addEventListener("change", () => {
        pushUndo();
        preset.frame.width = Math.max(240, Number(customFrameW.value) || 400);
        preset.frame.height = Math.max(240, Number(customFrameH.value) || 860);
        updatePhoneFrame();
      });
    });

    presetNameInput.addEventListener("change", () => {
      pushUndo();
      preset.name = presetNameInput.value.trim() || "Untitled Face";
    });

    document.querySelectorAll("#orientSeg button").forEach((b) => {
      b.addEventListener("click", () => {
        const prevLayer = getSelectedLayer();
        const prevType = prevLayer ? prevLayer.type : null;
        orientation = b.dataset.orient;
        const nextLayers = currentLayout().layers || [];
        if (selectedId !== "background" && !nextLayers.find((l) => l.id === selectedId)) {
          const sameType = prevType ? nextLayers.find((l) => l.type === prevType) : null;
          selectedId = sameType ? sameType.id : (nextLayers[0] ? nextLayers[0].id : "background");
        }
        syncAll(false);
      });
    });

    document.querySelectorAll("#stepBar .step-pill").forEach((b) => {
      b.addEventListener("click", () => goToStep(Number(b.dataset.step)));
    });

    document.querySelectorAll("#leftTabs button").forEach((b) => {
      b.addEventListener("click", () => switchLeftTab(b.dataset.tab));
    });

    $("mirrorOrientBtn").addEventListener("click", () => {
      const target = orientation === "portrait" ? "landscape" : "portrait";
      if (!confirm(`Copy ${orientation} layout to ${target}?`)) return;
      pushUndo();
      preset.layouts[target] = JSON.parse(JSON.stringify(currentLayout()));
      showToast(`Copied layout to ${target}`);
    });

    $("safeGuidesBtn").addEventListener("click", (e) => { phoneScreen.classList.toggle("show-safe"); e.currentTarget.classList.toggle("active"); });
    $("aodBtn").addEventListener("click", (e) => { phoneScreen.classList.toggle("aod-mode"); e.currentTarget.classList.toggle("active"); });
    $("interactBtn").addEventListener("click", (e) => {
      interactActive = !interactActive;
      if (interactActive && pickerActive) togglePicker(false);
      e.currentTarget.classList.toggle("active", interactActive);
      phoneScreen.classList.toggle("interact-mode", interactActive);
      SFM.Background.setInteractMode(interactActive);
      showToast(interactActive ? "Interacting with HTML background" : "Back to editing");
    });
    $("cleanPreviewBtn").addEventListener("click", () => { document.body.classList.add("clean-preview"); setTimeout(updatePhoneFrame, 60); });
    $("exitCleanBtn").addEventListener("click", () => { document.body.classList.remove("clean-preview"); setTimeout(updatePhoneFrame, 60); });
    stageBannerClose.addEventListener("click", () => { if (pickerActive) togglePicker(false); else hideBanner(); });

    $("undoBtn").addEventListener("click", undo);
    $("redoBtn").addEventListener("click", redo);

    $("copyStyleBtn").addEventListener("click", () => {
      const l = getSelectedLayer();
      if (!l) return showToast("Select a layer first");
      copiedStyle = { type: l.type === "widget" ? "widget" : "text", style: extractStyle(l) };
      showToast("Style copied");
    });
    $("pasteStyleBtn").addEventListener("click", () => {
      const l = getSelectedLayer();
      if (!l || !copiedStyle) return showToast("Copy a style first");
      if (copiedStyle.type !== (l.type === "widget" ? "widget" : "text")) return showToast("Style type does not match");
      pushUndo(); applyStyle(l, copiedStyle.style); syncAll(false); showToast("Style pasted");
    });

    $("addClockBtn").addEventListener("click", () => {
      pushUndo();
      const l = SFM.createClockLayer("layer_clock_" + Math.random().toString(36).slice(2, 5));
      currentLayout().layers.push(l); selectedId = l.id; syncAll(false);
    });
    $("addDateBtn").addEventListener("click", () => {
      pushUndo();
      const l = SFM.createDateLayer("layer_date_" + Math.random().toString(36).slice(2, 5));
      currentLayout().layers.push(l); selectedId = l.id; syncAll(false);
    });
    $("addTextBtn").addEventListener("click", () => {
      pushUndo();
      const l = SFM.createTextLayer();
      currentLayout().layers.push(l); selectedId = l.id; syncAll(false);
    });

    const wGrid = $("widgetPickerGrid");
    wGrid.className = "wcat-list";
    wGrid.innerHTML = "";
    const categories = SFM.WIDGET_CATEGORIES || [...new Set(SFM.WIDGET_CATALOG.map((w) => w.category || "Widgets"))];
    const previewNow = new Date();
    categories.forEach((cat) => {
      const items = SFM.WIDGET_CATALOG.filter((w) => (w.category || "Widgets") === cat);
      if (!items.length) return;
      const sec = document.createElement("section");
      sec.className = "wcat-section";
      const title = document.createElement("div");
      title.className = "wcat-title";
      title.innerHTML = `<span>${escHtml(cat)}</span><span>${items.length}</span>`;
      const grid = document.createElement("div");
      grid.className = "widget-picker-grid";
      items.forEach((w) => {
        const btn = document.createElement("button");
        btn.type = "button"; btn.className = "widget-pick-btn";
        const previewHtml = SFM.Widgets.renderBody(
          { widgetType: w.id, variant: w.variants[0]?.id, textColor: "#ffffff" },
          previewNow
        );
        btn.innerHTML = `
          <div class="wp-preview">
            <div class="wp-glass-shell"><div class="w-content">${previewHtml}</div></div>
          </div>
          <div class="wp-meta">
            <b>${escHtml(w.name)}</b>
            <span>${escHtml(w.variants.map((v) => v.name).join(" · "))}</span>
          </div>`;
        btn.addEventListener("click", () => {
          pushUndo();
          const l = SFM.createWidgetLayer(w.id);
          currentLayout().layers.push(l); selectedId = l.id;
          $("widgetModal").classList.remove("show");
          syncAll(false);
        });
        grid.appendChild(btn);
      });
      sec.append(title, grid);
      wGrid.appendChild(sec);
    });
    $("addWidgetBtn").addEventListener("click", () => $("widgetModal").classList.add("show"));
    $("closeWidgetModal").addEventListener("click", () => $("widgetModal").classList.remove("show"));
    $("widgetModal").addEventListener("click", (e) => { if (e.target === $("widgetModal")) $("widgetModal").classList.remove("show"); });

    $("openFacesFolderBtn").addEventListener("click", () => $("folderFileInput").click());
    $("uploadHtmlBtn").addEventListener("click", () => $("htmlFileInput").click());
    $("htmlFileInput").addEventListener("change", (e) => { if (e.target.files.length) loadUploadedFiles(e.target.files); e.target.value = ""; });
    $("folderFileInput").addEventListener("change", (e) => { if (e.target.files.length) loadUploadedFiles(e.target.files); e.target.value = ""; });

    const stagePane = $("stagePane");
    stagePane.addEventListener("dragover", (e) => { e.preventDefault(); dropOverlay.classList.add("show"); });
    stagePane.addEventListener("dragleave", (e) => {
      if (e.target === stagePane || !stagePane.contains(e.relatedTarget)) dropOverlay.classList.remove("show");
    });
    stagePane.addEventListener("drop", async (e) => {
      e.preventDefault(); dropOverlay.classList.remove("show");
      const items = e.dataTransfer.items;
      if (items && items.length && items[0].webkitGetAsEntry) {
        const files = [];
        for (const it of items) {
          const entry = it.webkitGetAsEntry();
          if (entry) files.push(...(await readEntryRecursive(entry)));
        }
        if (files.length) await loadUploadedFiles(files);
      } else if (e.dataTransfer.files.length) {
        await loadUploadedFiles(e.dataTransfer.files);
      }
    });

    $("customFontInput").addEventListener("change", async (e) => {
      const f = e.target.files[0]; if (!f) return;
      if (f.size > MAX_FONT_BYTES) {
        showToast("Font file too large (max 5 MiB)");
        e.target.value = "";
        return;
      }
      if (!SFM.Security.isSafeFontFileName(f.name)) {
        showToast("Invalid font file name or extension");
        e.target.value = "";
        return;
      }
      let bytes;
      try {
        bytes = new Uint8Array(await f.arrayBuffer());
      } catch (err) {
        console.error("[Face Studio] Failed to read custom font:", f.name, err);
        showToast(`Could not read font "${f.name}"`);
        e.target.value = "";
        return;
      }
      const name = f.name.replace(/\.[^.]+$/, "").replace(/[^a-zA-Z0-9 _-]/g, "").slice(0, 64);
      if (!SFM.Security.isSafeFontName(name)) {
        showToast("Invalid font name");
        e.target.value = "";
        return;
      }
      const id = "custom_" + Date.now().toString(36);
      const b64 = SFM.Zip.bytesToBase64(bytes);
      // Persist custom font into %APPDATA%\Solenne\custom_fonts\ when served by standalone Face Studio
      fetch("/api/custom-fonts", {
        method: "POST",
        headers: fsAuthHeaders({ "Content-Type": "application/json" }),
        body: JSON.stringify({ fileName: f.name, base64: b64 })
      }).catch(() => {});
      preset.customFonts = preset.customFonts || [];
      preset.customFonts.push({ id, name, fileName: f.name, base64: b64 });
      await registerCustomFonts();
      const l = getSelectedLayer();
      if (l) l.fontId = id;
      syncAll(false); showToast(`Loaded font "${name}"`);
      e.target.value = "";
    });

    $("savePresetBtn").addEventListener("click", () => saveAndAdvance(false, false));
    $("saveAsNewBtn")?.addEventListener("click", () => saveAndAdvance(false, true));
    $("saveNextBtn").addEventListener("click", () => saveAndAdvance(true, false));

    $("exportZipBtn").addEventListener("click", async () => {
      const thumb = await SFM.Background.captureThumbnail(preset, orientation);
      preset.thumbnailDataUrl = thumb;
      const count = await SFM.Presets.exportSingleZip(preset, thumb);
      showToast(`Exported ZIP (${count} files)`);
    });

    $("exportAllBtn").addEventListener("click", async () => {
      if (!library.length) return showToast("Save at least one face first");
      const count = await SFM.Presets.exportAllZip(library);
      showToast(`Exported ${library.length} faces (${count} files)`);
    });

    $("importBtn").addEventListener("click", () => $("importFileInput").click());
    $("importFileInput").addEventListener("change", async (e) => {
      const f = e.target.files[0]; if (!f) return;
      const isZip = /\.zip$/i.test(f.name);
      const maxSize = isZip ? MAX_ZIP_BYTES : MAX_IMG_OR_HTML_BYTES;
      if (f.size > maxSize) {
        showToast(`Import too large (max ${Math.round(maxSize / (1024 * 1024))} MiB)`);
        e.target.value = "";
        return;
      }
      try {
        let imported = isZip
          ? await SFM.Presets.importZipFile(f)
          : SFM.Presets.importLegacyJson(JSON.parse(await f.text()));
        for (const p of imported) await SFM.Presets.savePreset(p);
        library = await SFM.Presets.loadLibrary();
        if (imported[0]) {
          preset = imported[0];
          selectedId = currentLayout().layers[0] ? currentLayout().layers[0].id : "background";
          await registerCustomFonts();
          syncAll(true);
        }
        showToast(`Imported ${imported.length} face(s)`);
      } catch (err) {
        showToast(`Import failed: ${err.message}`);
      }
      e.target.value = "";
    });

    presetSearchInput.addEventListener("input", renderPresetGrid);

    layersStage.addEventListener("pointerdown", (e) => {
      if (e.target === layersStage) { selectedId = "background"; syncAll(false); }
    });

    window.addEventListener("keydown", (e) => {
      const tag = (e.target && e.target.tagName) || "";
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
      if (e.key === "Escape") {
        if (document.body.classList.contains("clean-preview")) { document.body.classList.remove("clean-preview"); setTimeout(updatePhoneFrame, 60); }
        else if (pickerActive) togglePicker(false);
        return;
      }
      const mod = e.ctrlKey || e.metaKey;
      if (mod && e.key.toLowerCase() === "z") { e.preventDefault(); e.shiftKey ? redo() : undo(); return; }
      if (mod && e.key.toLowerCase() === "y") { e.preventDefault(); redo(); return; }
      const l = getSelectedLayer();
      if (mod && e.key.toLowerCase() === "c" && l) { e.preventDefault(); copiedLayer = JSON.parse(JSON.stringify(l)); showToast("Layer copied"); return; }
      if (mod && e.key.toLowerCase() === "v" && copiedLayer) { e.preventDefault(); duplicateLayer(copiedLayer); return; }
      if (mod && e.key.toLowerCase() === "d" && l) { e.preventDefault(); duplicateLayer(l); return; }
      if ((e.key === "Delete" || e.key === "Backspace") && l && !l.locked) {
        e.preventDefault(); pushUndo();
        const layers = currentLayout().layers;
        const idx = layers.indexOf(l);
        if (idx >= 0) layers.splice(idx, 1);
        selectedId = layers[0] ? layers[0].id : "background";
        syncAll(false); return;
      }
      if (l && !l.locked && ["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight"].includes(e.key)) {
        e.preventDefault(); pushUndo();
        const step = e.shiftKey ? 0.25 : 1;
        if (e.key === "ArrowUp") l.y = Math.max(0, +(l.y - step).toFixed(2));
        if (e.key === "ArrowDown") l.y = Math.min(100, +(l.y + step).toFixed(2));
        if (e.key === "ArrowLeft") l.x = Math.max(0, +(l.x - step).toFixed(2));
        if (e.key === "ArrowRight") l.x = Math.min(100, +(l.x + step).toFixed(2));
        renderCanvasLayers(); renderInspector();
      }
    });

    new ResizeObserver(() => updatePhoneFrame()).observe($("stagePane"));
  }

  async function boot() {
    SFM.Background.init({
      iframe: bgIframe,
      stage: bgStage,
      onMissingAssets: (url) => showBanner(`Missing asset in scene: ${url}`, true),
      onPlaybackInfo: (info) => { playbackNote = info.note || "Live scene"; if (selectedId === "background") renderInspector(); },
      onPickSelector: (selector) => {
        const cleanSel = SFM.Security.sanitizeSelector(selector);
        if (!cleanSel) return;
        pushUndo();
        preset.background.hiddenSelectors = SFM.Security.sanitizeSelectors(preset.background.hiddenSelectors);
        if (!preset.background.hiddenSelectors.includes(cleanSel) && preset.background.hiddenSelectors.length < 64) {
          preset.background.hiddenSelectors.push(cleanSel);
        }
        SFM.Background.setHiddenSelectors(preset.background.hiddenSelectors);
        renderInspector();
        showToast(`Hidden: ${cleanSel}`);
      }
    });

    const saved = await SFM.Presets.loadAutosave();
    if (saved && saved.layouts && saved.layouts.portrait) preset = saved;
    await SFM.Presets.seedDefaults();
    library = await SFM.Presets.loadLibrary();
    stylePresets = await SFM.Presets.loadStylePresets();
    try {
      const r = await fetch("/api/custom-fonts", { headers: fsAuthHeaders() });
      if (r.ok) {
        const list = await r.json();
        if (Array.isArray(list)) {
          for (const cf of list) {
            if (!cf || !cf.url || !cf.name) continue;
            if (!SFM.Security.isSafeFontName(cf.name) || !SFM.Security.isSafeCustomFontUrl(cf.url)) continue;
            const ff = new FontFace(cf.name, `url("${cf.url}")`);
            await ff.load();
            document.fonts.add(ff);
            const safeId = SFM.Security.safeId(cf.id, "custom");
            if (!SFM.BUILTIN_FONTS.some((b) => b.id === safeId)) {
              SFM.BUILTIN_FONTS.push({
                id: safeId,
                name: cf.name,
                family: `'${cf.name}', sans-serif`,
                tag: "User · Custom",
                source: "custom",
                variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
              });
            }
          }
        }
      }
    } catch (_) {}
    await registerCustomFonts();

    bindEvents();
    syncAll(true);
    setInterval(tickLiveClock, 1000);
  }

  boot();
})();
