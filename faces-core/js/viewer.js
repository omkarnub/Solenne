(function () {
  const bgStage = document.getElementById("bgStage");
  const bgIframe = document.getElementById("bgIframe");
  const layersStage = document.getElementById("layersStage");

  let currentPreset = null;
  let currentOrient = "portrait";
  let tickTimeout = null;
  let lastBgKey = "";
  let lastPresetId = "";
  let lastMinuteKey = "";
  let lastSecondKey = "";
  let lastDataSig = "";
  let pendingWeatherCode = null;
  let layerRefs = [];
  let fadeTimer = null;
  let bgLoadToken = 0;

  // Never show sample/fake data on the phone viewer.
  SFM.Widgets.setStrictMode(true);
  // Use GPU-accelerated frosted glass on Android WebView to avoid CPU feDisplacementMap stalls/ANRs.
  window.__SOLENNE_LITE_GLASS__ = true;

  // Exact init signature expected by SFM.Background
  SFM.Background.init({
    iframe: bgIframe,
    stage: bgStage,
    onPlaybackInfo: () => {
      if (currentPreset && currentPreset.background) {
        const cleanSelectors = SFM.Security.sanitizeSelectors(currentPreset.background.hiddenSelectors);
        SFM.Background.setHiddenSelectors(cleanSelectors);
        if (currentPreset.background.playback) {
          const pb = currentPreset.background.playback;
          SFM.Background.setPlayback(Boolean(pb.paused), pb.speed);
        }
      }
      pushWeatherToFrame();
    }
  });

  function detectOrient() {
    return window.innerWidth > window.innerHeight ? "landscape" : "portrait";
  }

  // Single coordinate rule matching SCHEMA.md & editor:
  // percent of screen (0..100%), u = min(W, H) / 100
  function computeU() {
    const vw = window.innerWidth || 360;
    const vh = window.innerHeight || 780;
    const u = Math.min(vw, vh) / 100;
    document.documentElement.style.setProperty("--u", u + "px");
    return u;
  }

  function resolveBgConfig(bg) {
    const cfg = Object.assign({}, bg || {});
    cfg.hiddenSelectors = SFM.Security.sanitizeSelectors(cfg.hiddenSelectors);

    if (cfg.sourceType === "media" && cfg.dataUrl) {
      if (SFM.Security.isSafeMediaDataUrl(cfg.dataUrl)) return cfg;
      return Object.assign(cfg, { sourceType: "none", dataUrl: "" });
    }
    if (cfg.sourceType === "uploaded" && cfg.files) return cfg;
    if (cfg.sourceType === "none") return cfg;

    const rawPath = String(cfg.entryPath || cfg.entryFile || "");
    if (rawPath && SFM.Security.isAllowedSamplePath(rawPath)) {
      return Object.assign(cfg, { sourceType: "sample", entryPath: rawPath });
    }
    if (rawPath && SFM.Security.isSafeRelPath(rawPath)) {
      const base = rawPath.replace(/^.*\//, "");
      if (base && /\.html?$/i.test(base)) {
        const candidate = "bgs/" + base;
        if (SFM.Security.isAllowedSamplePath(candidate)) {
          return Object.assign(cfg, { sourceType: "sample", entryPath: candidate });
        }
      }
    }
    const name = String(cfg.displayName || "").toLowerCase();
    if (name && Array.isArray(SFM.SAMPLE_BACKGROUNDS)) {
      const hit = SFM.SAMPLE_BACKGROUNDS.find(
        (s) => s.name.toLowerCase() === name || s.path.toLowerCase().includes(name.replace(/^\d+\s*[·\-]?\s*/, ""))
      );
      if (hit && SFM.Security.isAllowedSamplePath(hit.path)) {
        return Object.assign(cfg, { sourceType: "sample", entryPath: hit.path });
      }
    }
    return Object.assign(cfg, { sourceType: "none", entryPath: "" });
  }

  function needsSecondTick(preset) {
    if (!preset || !preset.layouts) return false;
    const layout = preset.layouts[currentOrient] || preset.layouts.portrait;
    if (!layout || !Array.isArray(layout.layers)) return false;
    return layout.layers.some((l) => l && l.visible !== false && (
      (l.type === "clock" && (l.showSeconds || l.colonBlink)) ||
      (l.type === "widget" && (l.widgetType === "stopwatch" || l.widgetType === "analog_dial"))
    ));
  }

  function buildLayers(preset) {
    const u = computeU();
    const layout = (preset.layouts && (preset.layouts[currentOrient] || preset.layouts.portrait)) || { layers: [] };
    const layers = layout.layers || [];
    const customFonts = (preset.customFonts || []).filter((cf) => cf && SFM.Security.isSafeFontName(cf.name));
    const now = new Date();

    layersStage.innerHTML = "";
    layerRefs = [];

    for (const layer of layers) {
      if (!layer || layer.visible === false) continue;
      const node = document.createElement("div");
      node.className = "canvas-layer";
      node.style.left = SFM.Security.safeNum(layer.x, 50, -50, 150) + "%";
      node.style.top = SFM.Security.safeNum(layer.y, 50, -50, 150) + "%";
      node.style.width = SFM.Security.safeNum(layer.w, 50, 1, 200) + "%";
      node.style.height = SFM.Security.safeNum(layer.h, 15, 1, 200) + "%";
      node.style.opacity = String(SFM.Security.safeNum(layer.opacity, 1, 0, 1));
      node.style.mixBlendMode = (Array.isArray(SFM.BLEND_MODES) && SFM.BLEND_MODES.includes(layer.blendMode)) ? layer.blendMode : "normal";
      node.style.transform = `translate(-50%, -50%) rotate(${SFM.Security.safeNum(layer.rotation, 0, -360, 360)}deg)`;

      const inner = document.createElement("div");
      inner.className = layer.type === "widget" ? "layer-inner widget-inner" : "layer-inner";
      node.appendChild(inner);
      layersStage.appendChild(node);

      renderSingleLayer(inner, layer, now, u, customFonts);
      layerRefs.push({ inner, layer, lastSig: "" });
    }

    lastSecondKey = `${now.getHours()}:${now.getMinutes()}:${now.getSeconds()}`;
    lastMinuteKey = `${now.getFullYear()}-${now.getMonth()}-${now.getDate()}-${now.getHours()}:${now.getMinutes()}`;
  }

  function renderSingleLayer(inner, layer, now, u, customFonts) {
    try {
      if (layer.type === "clock") {
        SFM.Effects.renderClockInto(inner, layer, now, u, customFonts);
      } else if (layer.type === "date" || layer.type === "text") {
        SFM.Effects.renderTextOrDateInto(inner, layer, now, u, customFonts);
      } else if (layer.type === "widget") {
        SFM.Widgets.renderInto(inner, layer, now, u, customFonts);
      }
    } catch (e) {
      console.error("[SolenneViewer] layer render error:", layer.type, e);
    }
  }

  function updateChangedLayers(forceWidgets) {
    if (!currentPreset || document.hidden) return;
    const u = computeU();
    const customFonts = (currentPreset.customFonts || []).filter((cf) => cf && SFM.Security.isSafeFontName(cf.name));
    const now = new Date();
    const secKey = `${now.getHours()}:${now.getMinutes()}:${now.getSeconds()}`;
    const minKey = `${now.getFullYear()}-${now.getMonth()}-${now.getDate()}-${now.getHours()}:${now.getMinutes()}`;
    const secChanged = secKey !== lastSecondKey;
    const minChanged = minKey !== lastMinuteKey;
    if (!secChanged && !minChanged && !forceWidgets) return;

    lastSecondKey = secKey;
    lastMinuteKey = minKey;

    for (const ref of layerRefs) {
      const l = ref.layer;
      if (l.type === "clock") {
        if ((l.showSeconds || l.colonBlink) ? secChanged : minChanged) {
          renderSingleLayer(ref.inner, l, now, u, customFonts);
        }
      } else if (l.type === "date" || l.type === "text") {
        if (minChanged) {
          renderSingleLayer(ref.inner, l, now, u, customFonts);
        }
      } else if (l.type === "widget") {
        if (forceWidgets || (l.widgetType === "world_clock" && minChanged) || (l.widgetType === "analog_dial" && secChanged)) {
          renderSingleLayer(ref.inner, l, now, u, customFonts);
        }
      }
    }
  }

  function scheduleNextTick() {
    if (tickTimeout) {
      clearTimeout(tickTimeout);
      tickTimeout = null;
    }
    if (!currentPreset || document.hidden) return;
    const now = Date.now();
    const perSec = needsSecondTick(currentPreset);
    const delay = perSec
      ? (1000 - (now % 1000) + 15)
      : (60000 - (now % 60000) + 25);
    tickTimeout = setTimeout(() => {
      updateChangedLayers(false);
      scheduleNextTick();
    }, Math.max(50, delay));
  }

  function pushWeatherToFrame() {
    if (pendingWeatherCode == null || !bgIframe.contentWindow) return;
    try {
      bgIframe.contentWindow.postMessage({
        type: "solenne:weather",
        weatherCode: pendingWeatherCode
      }, "*");
    } catch (_) {}
  }

  function applyHiddenAndPlayback(bg) {
    SFM.Background.setHiddenSelectors(SFM.Security.sanitizeSelectors(bg && bg.hiddenSelectors));
    if (bg && bg.playback) {
      SFM.Background.setPlayback(Boolean(bg.playback.paused), bg.playback.speed);
    }
  }

  function revealLayersSmooth() {
    requestAnimationFrame(() => requestAnimationFrame(() => {
      layersStage.classList.remove("is-swapping");
    }));
  }

  function applyPresetNow(p) {
    currentPreset = p;
    currentOrient = detectOrient();
    lastPresetId = p.id || "";
    const u = computeU();

    const bg = resolveBgConfig(p.background || {});
    const bgKey = bg.sourceType === "media"
      ? ("media:" + (bg.displayName || "") + ":" + (bg.dataUrl ? bg.dataUrl.length : 0))
      : bg.sourceType === "uploaded"
        ? ("uploaded:" + (bg.entryPath || "") + ":" + Object.keys(bg.files || {}).length)
        : ("bg:" + (bg.entryPath || bg.sourceType || ""));

    const layout = (p.layouts && (p.layouts[currentOrient] || p.layouts.portrait)) || {};

    if (bgKey !== lastBgKey) {
      lastBgKey = bgKey;
      bgStage.classList.add("is-swapping");
      const loadToken = ++bgLoadToken;
      bgIframe.onload = () => {
        if (loadToken !== bgLoadToken) return;
        // Apply hidden selectors strictly via postMessage (sandboxed iframe has no contentDocument access)
        applyHiddenAndPlayback(bg);
        pushWeatherToFrame();
        requestAnimationFrame(() => bgStage.classList.remove("is-swapping"));
      };
      SFM.Background.load(bg);
      setTimeout(() => { if (loadToken === bgLoadToken) bgStage.classList.remove("is-swapping"); }, 450);
    } else {
      applyHiddenAndPlayback(bg);
      bgStage.classList.remove("is-swapping");
    }

    SFM.Background.applyTransformAndAdjust(
      layout.bgTransform || SFM.defaultBgTransform(),
      bg.adjust || SFM.defaultBgAdjust(),
      bg.overlays || SFM.defaultBgOverlays(),
      u
    );

    buildLayers(p);
    revealLayersSmooth();
    scheduleNextTick();
  }

  window.renderFacePreset = function (presetJsonOrObj) {
    try {
      const p = typeof presetJsonOrObj === "string" ? JSON.parse(presetJsonOrObj) : presetJsonOrObj;
      if (!p || typeof p !== "object") return;
      const isSwitch = Boolean(lastPresetId && p.id && p.id !== lastPresetId);
      if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
      if (isSwitch) {
        layersStage.classList.add("is-swapping");
        fadeTimer = setTimeout(() => {
          fadeTimer = null;
          applyPresetNow(p);
        }, 145);
      } else {
        applyPresetNow(p);
      }
    } catch (err) {
      bgStage.classList.remove("is-swapping");
      layersStage.classList.remove("is-swapping");
      console.error("[SolenneViewer] renderFacePreset error:", err);
    }
  };

  window.setSolenneData = function (dataJsonOrObj) {
    try {
      const data = typeof dataJsonOrObj === "string" ? JSON.parse(dataJsonOrObj) : dataJsonOrObj;
      if (!data || typeof data !== "object") return;
      const sig = JSON.stringify(data);
      if (sig === lastDataSig) return;
      lastDataSig = sig;
      SFM.Widgets.setLiveData(data);
      if (data.weather && typeof data.weather.weatherCode === "number") {
        pendingWeatherCode = data.weather.weatherCode;
        pushWeatherToFrame();
      }
      updateChangedLayers(true);
    } catch (err) {
      console.error("[SolenneViewer] setSolenneData error:", err);
    }
  };

  window.setSolenneWeather = function (weatherCode) {
    pendingWeatherCode = Number(weatherCode);
    pushWeatherToFrame();
  };

  // Per-device optical alignment offset (percent of screen, saved in Android SharedPreferences).
  window.setFaceOffset = function (offsetXPct, offsetYPct) {
    const ox = Math.max(-20, Math.min(20, Number(offsetXPct) || 0));
    const oy = Math.max(-20, Math.min(20, Number(offsetYPct) || 0));
    layersStage.style.transform = (ox === 0 && oy === 0) ? "" : `translate(${ox}%, ${oy}%)`;
  };

  document.addEventListener("visibilitychange", () => {
    if (document.hidden) {
      if (tickTimeout) {
        clearTimeout(tickTimeout);
        tickTimeout = null;
      }
      try { SFM.Background.setPlayback(true, 1); } catch (_) {}
    } else {
      try {
        const pb = (currentPreset && currentPreset.background && currentPreset.background.playback) || { paused: false, speed: 1 };
        SFM.Background.setPlayback(Boolean(pb.paused), pb.speed);
      } catch (_) {}
      updateChangedLayers(true);
      scheduleNextTick();
    }
  });

  window.addEventListener("resize", () => {
    if (!currentPreset) return;
    currentOrient = detectOrient();
    const u = computeU();
    const layout = (currentPreset.layouts && (currentPreset.layouts[currentOrient] || currentPreset.layouts.portrait)) || {};
    SFM.Background.applyTransformAndAdjust(
      layout.bgTransform || SFM.defaultBgTransform(),
      (currentPreset.background && currentPreset.background.adjust) || SFM.defaultBgAdjust(),
      (currentPreset.background && currentPreset.background.overlays) || SFM.defaultBgOverlays(),
      u
    );
    buildLayers(currentPreset);
    scheduleNextTick();
  });

  window.setSolenneCustomFonts = async function (listJsonOrArr) {
    try {
      const list = typeof listJsonOrArr === "string" ? JSON.parse(listJsonOrArr) : listJsonOrArr;
      if (!Array.isArray(list)) return;
      for (const cf of list) {
        if (!cf || !cf.url || !cf.name) continue;
        if (!SFM.Security.isSafeFontName(cf.name) || !SFM.Security.isSafeCustomFontUrl(cf.url)) continue;
        try {
          const ff = new FontFace(cf.name, `url("${cf.url}")`);
          await ff.load();
          document.fonts.add(ff);
          const safeId = SFM.Security.safeId(cf.id, "custom");
          if (Array.isArray(SFM.BUILTIN_FONTS) && !SFM.BUILTIN_FONTS.some((b) => b.id === safeId)) {
            SFM.BUILTIN_FONTS.push({
              id: safeId,
              name: cf.name,
              family: `'${cf.name}', sans-serif`,
              tag: "User · Custom",
              source: "custom",
              variants: [{ id: "400", label: "Regular", weight: 400, style: "normal" }]
            });
          }
        } catch (_) {}
      }
      if (currentPreset) buildLayers(currentPreset);
    } catch (err) {
      console.error("[SolenneViewer] setSolenneCustomFonts error:", err);
    }
  };

  window.__SOLENNE_VIEWER_READY__ = true;
})();
