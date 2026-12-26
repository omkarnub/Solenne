/* ============================================================================
   Solenne Face Maker — Presets, IndexedDB Autosave, Style Presets, ZIP I/O
   - One folder per preset in ZIP:
       <slug>/preset.json
       <slug>/background/<files>
       <slug>/fonts/<used-fonts>
       <slug>/thumbnail.png
   - Supports importing preset ZIPs and legacy solenne_clock_studio.html JSON.
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.Presets = (() => {
  const DB_NAME = "solenne_face_maker_db";
  const DB_VERSION = 1;
  const STORE_PRESETS = "presets";
  const STORE_META = "meta";

  let dbPromise = null;

  function openDb() {
    if (dbPromise) return dbPromise;
    dbPromise = new Promise((resolve) => {
      if (typeof indexedDB === "undefined") { resolve(null); return; }
      const req = indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(STORE_PRESETS)) db.createObjectStore(STORE_PRESETS, { keyPath: "id" });
        if (!db.objectStoreNames.contains(STORE_META)) db.createObjectStore(STORE_META, { keyPath: "key" });
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    });
    return dbPromise;
  }

  async function idbGetAll(store) {
    const db = await openDb();
    if (!db) return [];
    return new Promise((resolve) => {
      const tx = db.transaction(store, "readonly");
      const req = tx.objectStore(store).getAll();
      req.onsuccess = () => resolve(req.result || []);
      req.onerror = () => resolve([]);
    });
  }

  async function idbPut(store, val) {
    const db = await openDb();
    if (!db) return false;
    return new Promise((resolve) => {
      const tx = db.transaction(store, "readwrite");
      tx.objectStore(store).put(val);
      tx.oncomplete = () => resolve(true);
      tx.onerror = () => resolve(false);
    });
  }

  async function idbDelete(store, key) {
    const db = await openDb();
    if (!db) return false;
    return new Promise((resolve) => {
      const tx = db.transaction(store, "readwrite");
      tx.objectStore(store).delete(key);
      tx.oncomplete = () => resolve(true);
      tx.onerror = () => resolve(false);
    });
  }

  async function idbGet(store, key) {
    const db = await openDb();
    if (!db) return null;
    return new Promise((resolve) => {
      const tx = db.transaction(store, "readonly");
      const req = tx.objectStore(store).get(key);
      req.onsuccess = () => resolve(req.result || null);
      req.onerror = () => resolve(null);
    });
  }

  const ALLOWED_BG_EXTS = new Set([
    "html", "htm", "css", "js", "json", "png", "jpg", "jpeg", "webp",
    "svg", "gif", "mp4", "webm", "woff", "woff2", "ttf", "otf", "glsl", "frag", "vert", "txt"
  ]);
  const ALLOWED_LAYER_TYPES = new Set(["clock", "date", "text", "widget"]);
  const FORBIDDEN_KEYS = new Set(["__proto__", "constructor", "prototype"]);
  const MAX_LAYERS_PER_LAYOUT = 50;

  function pickAllowedKeys(src, defaults) {
    const out = {};
    for (const k of Object.keys(defaults)) {
      if (FORBIDDEN_KEYS.has(k)) continue;
      out[k] = defaults[k];
      if (!src || typeof src !== "object" || !Object.prototype.hasOwnProperty.call(src, k)) continue;
      const val = src[k];
      const def = defaults[k];
      if (typeof def === "boolean") {
        if (typeof val === "boolean") out[k] = val;
      } else if (typeof def === "number") {
        if (typeof val === "number" && Number.isFinite(val)) out[k] = val;
      } else if (typeof def === "string") {
        if (typeof val === "string") out[k] = val;
      }
    }
    return out;
  }

  function stripProtoDeep(val, depth = 0) {
    if (depth > 12 || val == null) return val;
    if (typeof val !== "object") return val;
    if (Array.isArray(val)) return val.slice(0, 100).map((item) => stripProtoDeep(item, depth + 1));
    const clean = {};
    for (const k of Object.keys(val)) {
      if (FORBIDDEN_KEYS.has(k)) continue;
      clean[k] = stripProtoDeep(val[k], depth + 1);
    }
    return clean;
  }

  const ALLOWED_ALIGN = new Set(["left", "center", "right", "justify"]);
  const ALLOWED_MATERIALS = new Set(["frost", "regular", "clear", "solid", "none"]);
  const ALLOWED_APPEARANCES = new Set(["dark", "light", "auto"]);
  const ALLOWED_BLEND_MODES = new Set([
    "normal", "multiply", "screen", "overlay", "darken", "lighten",
    "color-dodge", "color-burn", "hard-light", "soft-light", "difference", "exclusion"
  ]);
  const ALLOWED_WIDGET_TYPES = new Set([
    "weather", "battery", "music", "system", "calendar", "stats", "focus", "custom", "nowplaying", "alarm", "steps"
  ]);

  function sanitizeLayer(raw) {
    if (!raw || typeof raw !== "object") return null;
    if (!ALLOWED_LAYER_TYPES.has(raw.type)) return null;
    const clean = stripProtoDeep(raw);
    clean.id = SFM.Security.safeId(clean.id, `layer_${clean.type}`);
    clean.name = typeof clean.name === "string" ? clean.name.slice(0, 64) : clean.type;
    clean.visible = clean.visible !== false;
    clean.locked = Boolean(clean.locked);
    clean.x = SFM.Security.safeNum(clean.x, 50, -50, 150);
    clean.y = SFM.Security.safeNum(clean.y, 50, -50, 150);
    clean.w = SFM.Security.safeNum(clean.w, 50, 1, 200);
    clean.h = SFM.Security.safeNum(clean.h, 15, 1, 200);
    clean.rotation = SFM.Security.safeNum(clean.rotation, 0, -360, 360);
    clean.opacity = SFM.Security.safeNum(clean.opacity, 1, 0, 1);
    if (clean.fontSize != null) clean.fontSize = SFM.Security.safeNum(clean.fontSize, 12, 0.5, 120);
    if (clean.align != null) {
      clean.align = (typeof clean.align === "string" && ALLOWED_ALIGN.has(clean.align)) ? clean.align : "center";
    }
    if (clean.material != null) {
      const m = clean.material === "frosted" ? "frost" : clean.material;
      clean.material = (typeof m === "string" && ALLOWED_MATERIALS.has(m)) ? m : "frost";
    }
    if (clean.appearance != null) {
      clean.appearance = (typeof clean.appearance === "string" && ALLOWED_APPEARANCES.has(clean.appearance)) ? clean.appearance : "dark";
    }
    if (clean.blendMode != null) {
      clean.blendMode = (typeof clean.blendMode === "string" && ALLOWED_BLEND_MODES.has(clean.blendMode)) ? clean.blendMode : "normal";
    }
    if (clean.widgetType != null) {
      clean.widgetType = (typeof clean.widgetType === "string" && ALLOWED_WIDGET_TYPES.has(clean.widgetType)) ? clean.widgetType : "weather";
    }
    if (typeof clean.variant === "string") clean.variant = clean.variant.replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 48);
    if (typeof clean.fontVariant === "string") clean.fontVariant = clean.fontVariant.replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 32);
    if (typeof clean.fontId === "string") clean.fontId = SFM.Security.safeId(clean.fontId, "outfit");
    if (typeof clean.content === "string") clean.content = clean.content.slice(0, 240);
    if (typeof clean.format === "string") clean.format = clean.format.slice(0, 64);
    if (typeof clean.dateFormat === "string") clean.dateFormat = clean.dateFormat.slice(0, 64);
    if (clean.textColor != null) clean.textColor = SFM.Security.safeColor(clean.textColor, "#ffffff");
    if (clean.borderColor != null) clean.borderColor = SFM.Security.safeColor(clean.borderColor, "#ffffff");
    if (clean.tintColor != null) clean.tintColor = SFM.Security.safeColor(clean.tintColor, "#ffffff");
    if (clean.effects && typeof clean.effects === "object") {
      const fx = clean.effects;
      if (fx.fillColor != null) fx.fillColor = SFM.Security.safeColor(fx.fillColor, "#ffffff");
      if (fx.gradStart != null) fx.gradStart = SFM.Security.safeColor(fx.gradStart, "#ffffff");
      if (fx.gradEnd != null) fx.gradEnd = SFM.Security.safeColor(fx.gradEnd, "#7dd3fc");
      if (fx.strokeColor != null) fx.strokeColor = SFM.Security.safeColor(fx.strokeColor, "#ffffff");
      if (fx.glowColor != null) fx.glowColor = SFM.Security.safeColor(fx.glowColor, "#ffffff");
      if (fx.neonColor != null) fx.neonColor = SFM.Security.safeColor(fx.neonColor, "#38bdf8");
      if (fx.extrudeColor != null) fx.extrudeColor = SFM.Security.safeColor(fx.extrudeColor, "#111111");
      if (fx.longShadowColor != null) fx.longShadowColor = SFM.Security.safeColor(fx.longShadowColor, "#000000");
      if (fx.glassTintColor != null) fx.glassTintColor = SFM.Security.safeColor(fx.glassTintColor, "#ffffff");
      if (fx.backingColor != null) fx.backingColor = SFM.Security.safeColor(fx.backingColor, "#000000");
    }
    return clean;
  }

  function sanitizeLayout(rawLayout) {
    if (!rawLayout || typeof rawLayout !== "object") return null;
    const bgTransform = pickAllowedKeys(rawLayout.bgTransform, SFM.defaultBgTransform());
    const layers = Array.isArray(rawLayout.layers)
      ? rawLayout.layers.slice(0, MAX_LAYERS_PER_LAYOUT).map(sanitizeLayer).filter(Boolean)
      : [];
    return { bgTransform, layers };
  }

  function isAllowedBgAsset(rel) {
    if (!SFM.Security.isSafeRelPath(rel)) return false;
    const base = rel.split("/").pop() || "";
    const dot = base.lastIndexOf(".");
    if (dot < 0) return false;
    const ext = base.slice(dot + 1).toLowerCase();
    return ALLOWED_BG_EXTS.has(ext);
  }

  function slugify(name) {
    return (name || "preset").toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 48) || "preset";
  }

  /* Strip runtime-only sample/blob fields and produce clean versioned preset.json */
  function buildPortablePresetJson(preset, slug) {
    const usedFontIds = new Set();
    for (const orient of ["portrait", "landscape"]) {
      const layout = preset.layouts[orient];
      if (!layout) continue;
      for (const l of (layout.layers || [])) {
        if (l.fontId) usedFontIds.add(l.fontId);
      }
    }

    const usedFontFiles = [];
    for (const fid of usedFontIds) {
      const bf = SFM.BUILTIN_FONTS.find((f) => f.id === fid);
      if (bf && bf.files) {
        bf.files.forEach((p) => {
          const fn = p.split("/").pop();
          usedFontFiles.push({ fontId: fid, fileName: fn, path: `fonts/${fn}`, source: "builtin" });
        });
      }
      const cf = (preset.customFonts || []).find((f) => f.id === fid);
      if (cf) {
        usedFontFiles.push({ fontId: cf.id, name: cf.name, fileName: cf.fileName, path: `fonts/${cf.fileName}`, source: "custom" });
      }
    }

    const bgEntryFile = preset.background.sourceType === "uploaded"
      ? preset.background.entryPath
      : (preset.background.entryPath ? preset.background.entryPath.split("/").pop() : null);

    return {
      schema: "solenne-face-preset",
      schemaVersion: SFM.SCHEMA_VERSION,
      id: preset.id,
      slug,
      name: preset.name,
      tags: preset.tags || [],
      createdAt: preset.createdAt,
      updatedAt: new Date().toISOString(),
      coordinateSystem: {
        positionUnit: "percent_of_screen",
        sizeUnit: "percent_of_screen",
        anchor: "center",
        scaleUnit: "u_equals_min_width_height_div_100"
      },
      frame: preset.frame,
      background: {
        sourceType: preset.background.sourceType,
        entryFile: bgEntryFile ? `background/${bgEntryFile}` : null,
        displayName: preset.background.displayName || "",
        adjust: preset.background.adjust,
        overlays: preset.background.overlays,
        playback: preset.background.playback,
        hiddenSelectors: preset.background.hiddenSelectors || []
      },
      fonts: usedFontFiles,
      layouts: preset.layouts,
      thumbnail: "thumbnail.png"
    };
  }

  /* Collect ZIP entries for one preset folder: <slug>/preset.json, background/*, fonts/*, thumbnail.png */
  async function collectPresetZipEntries(preset, thumbnailDataUrl) {
    const slug = slugify(preset.name);
    const enc = new TextEncoder();
    const portable = buildPortablePresetJson(preset, slug);
    const entries = [
      { name: `${slug}/preset.json`, data: enc.encode(JSON.stringify(portable, null, 2)) }
    ];

    /* 1. Background files */
    if (preset.background.sourceType === "uploaded" && preset.background.files) {
      for (const [relPath, fileObj] of Object.entries(preset.background.files)) {
        if (!isAllowedBgAsset(relPath)) continue;
        entries.push({
          name: `${slug}/background/${relPath}`,
          data: SFM.Zip.base64ToBytes(fileObj.base64)
        });
      }
    } else if (preset.background.sourceType === "sample" && preset.background.entryPath) {
      if (SFM.Security.isAllowedSamplePath(preset.background.entryPath)) {
        try {
          const res = await fetch(preset.background.entryPath);
          if (res.ok) {
            const buf = new Uint8Array(await res.arrayBuffer());
            const fn = preset.background.entryPath.split("/").pop();
            entries.push({ name: `${slug}/background/${fn}`, data: buf });
          }
        } catch { /* offline file:// fallback */ }
      }
    }

    /* 2. Used fonts (local built-in + custom uploaded) */
    const addedFonts = new Set();
    for (const fRef of portable.fonts) {
      if (!SFM.Security.isSafeFontFileName(fRef.fileName)) continue;
      if (addedFonts.has(fRef.fileName)) continue;
      addedFonts.add(fRef.fileName);
      if (fRef.source === "custom") {
        const cf = (preset.customFonts || []).find((c) => c.id === fRef.fontId);
        if (cf && cf.base64 && SFM.Security.isSafeFontFileName(cf.fileName)) {
          entries.push({ name: `${slug}/fonts/${cf.fileName}`, data: SFM.Zip.base64ToBytes(cf.base64) });
        }
      } else {
        try {
          const res = await fetch(`fonts/${fRef.fileName}`);
          if (res.ok) {
            const buf = new Uint8Array(await res.arrayBuffer());
            entries.push({ name: `${slug}/fonts/${fRef.fileName}`, data: buf });
          }
        } catch { /* ignore if unavailable */ }
      }
    }

    /* 3. Thumbnail PNG */
    const thumbUrl = thumbnailDataUrl || preset.thumbnailDataUrl;
    if (thumbUrl && thumbUrl.startsWith("data:image/png;base64,")) {
      const b64 = thumbUrl.slice("data:image/png;base64,".length);
      entries.push({ name: `${slug}/thumbnail.png`, data: SFM.Zip.base64ToBytes(b64) });
    }

    return entries;
  }

  function triggerDownload(blob, filename) {
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    setTimeout(() => { URL.revokeObjectURL(url); a.remove(); }, 1000);
  }

  async function exportSingleZip(preset, thumbnailDataUrl) {
    const entries = await collectPresetZipEntries(preset, thumbnailDataUrl);
    const blob = SFM.Zip.write(entries);
    triggerDownload(blob, `${slugify(preset.name)}.solenne.zip`);
    return entries.length;
  }

  async function exportAllZip(presetsList) {
    const allEntries = [];
    for (const p of presetsList) {
      const sub = await collectPresetZipEntries(p, p.thumbnailDataUrl);
      allEntries.push(...sub);
    }
    const blob = SFM.Zip.write(allEntries);
    const stamp = new Date().toISOString().slice(0, 10);
    triggerDownload(blob, `solenne-presets-${stamp}.zip`);
    return allEntries.length;
  }

  function guessMime(path) {
    const ext = (path.split(".").pop() || "").toLowerCase();
    const map = {
      html: "text/html", htm: "text/html", css: "text/css", js: "application/javascript",
      json: "application/json", png: "image/png", jpg: "image/jpeg", jpeg: "image/jpeg",
      webp: "image/webp", svg: "image/svg+xml", gif: "image/gif", woff2: "font/woff2",
      ttf: "font/ttf", otf: "font/otf", glsl: "text/plain", frag: "text/plain", vert: "text/plain"
    };
    return map[ext] || "application/octet-stream";
  }

  /* Import one or more presets from a ZIP file */
  async function importZipFile(file) {
    const buf = await file.arrayBuffer();
    const rawFiles = await SFM.Zip.read(buf);
    const dec = new TextDecoder("utf-8");

    // Find all preset.json files inside the ZIP
    const presetJsonPaths = Object.keys(rawFiles).filter((p) => p === "preset.json" || p.endsWith("/preset.json"));
    if (!presetJsonPaths.length) {
      throw new Error("No preset.json found inside ZIP.");
    }

    const imported = [];
    for (const pjPath of presetJsonPaths) {
      if (!SFM.Security.isSafeRelPath(pjPath)) {
        throw new Error(`Unsafe preset.json path in ZIP: ${pjPath}`);
      }
      const prefix = pjPath.includes("/") ? pjPath.slice(0, pjPath.lastIndexOf("/") + 1) : "";
      const rawData = JSON.parse(dec.decode(rawFiles[pjPath]));
      const data = stripProtoDeep(rawData);
      if (!data || typeof data !== "object") continue;

      const safeName = typeof data.name === "string" ? data.name.slice(0, 80) : "Imported Face";
      const preset = SFM.createDefaultPreset(safeName);
      preset.id = "preset_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 6);
      preset.tags = Array.isArray(data.tags) ? data.tags.filter((t) => typeof t === "string").slice(0, 20).map((t) => t.slice(0, 32)) : [];
      if (data.frame && typeof data.frame === "object") {
        preset.frame = pickAllowedKeys(data.frame, preset.frame);
      }
      if (data.layouts && typeof data.layouts === "object") {
        const pLayout = sanitizeLayout(data.layouts.portrait);
        const lLayout = sanitizeLayout(data.layouts.landscape);
        if (pLayout) preset.layouts.portrait = pLayout;
        if (lLayout) preset.layouts.landscape = lLayout;
      }

      if (data.background && typeof data.background === "object") {
        preset.background.adjust = pickAllowedKeys(data.background.adjust, SFM.defaultBgAdjust());
        preset.background.overlays = pickAllowedKeys(data.background.overlays, SFM.defaultBgOverlays());
        const pb = pickAllowedKeys(data.background.playback, { paused: false, speed: 1 });
        pb.speed = SFM.Security.safeNum(pb.speed, 1, 0.1, 4);
        preset.background.playback = pb;
        preset.background.hiddenSelectors = SFM.Security.sanitizeSelectors(data.background.hiddenSelectors);
        preset.background.displayName = typeof data.background.displayName === "string" ? data.background.displayName.slice(0, 80) : "";

        // Rehydrate bundled background files from <prefix>background/
        const bgPrefix = `${prefix}background/`;
        const bgFiles = Object.create(null);
        let firstHtml = null;
        for (const [fPath, bytes] of Object.entries(rawFiles)) {
          if (fPath.startsWith(bgPrefix)) {
            const rel = fPath.slice(bgPrefix.length);
            if (!isAllowedBgAsset(rel)) {
              throw new Error(`Disallowed background asset in ZIP: ${rel}`);
            }
            bgFiles[rel] = { mime: guessMime(rel), base64: SFM.Zip.bytesToBase64(bytes) };
            if (!firstHtml && /\.html?$/i.test(rel)) firstHtml = rel;
          }
        }
        if (Object.keys(bgFiles).length) {
          preset.background.sourceType = "uploaded";
          const expectedRel = typeof data.background.entryFile === "string"
            ? data.background.entryFile.replace(/^background\//, "")
            : firstHtml;
          preset.background.entryPath = (expectedRel && Object.prototype.hasOwnProperty.call(bgFiles, expectedRel))
            ? expectedRel
            : (firstHtml || Object.keys(bgFiles)[0]);
          preset.background.files = bgFiles;
        }
      }

      // Rehydrate custom fonts from <prefix>fonts/
      preset.customFonts = [];
      for (const fMeta of (Array.isArray(data.fonts) ? data.fonts.slice(0, 32) : [])) {
        if (fMeta && fMeta.source === "custom" && SFM.Security.isSafeFontFileName(fMeta.fileName)) {
          const fp = `${prefix}fonts/${fMeta.fileName}`;
          if (Object.prototype.hasOwnProperty.call(rawFiles, fp)) {
            const rawName = typeof fMeta.name === "string" && SFM.Security.isSafeFontName(fMeta.name)
              ? fMeta.name
              : fMeta.fileName.replace(/\.[^.]+$/, "").replace(/[^a-zA-Z0-9 _-]/g, "").slice(0, 64);
            if (SFM.Security.isSafeFontName(rawName)) {
              preset.customFonts.push({
                id: SFM.Security.safeId(fMeta.fontId, "custom"),
                name: rawName,
                fileName: fMeta.fileName,
                base64: SFM.Zip.bytesToBase64(rawFiles[fp])
              });
            }
          }
        }
      }

      // Rehydrate thumbnail
      const thumbPath = `${prefix}thumbnail.png`;
      if (Object.prototype.hasOwnProperty.call(rawFiles, thumbPath)) {
        const candidate = "data:image/png;base64," + SFM.Zip.bytesToBase64(rawFiles[thumbPath]);
        if (SFM.Security.isSafeImageDataUrl(candidate)) {
          preset.thumbnailDataUrl = candidate;
        }
      }

      imported.push(preset);
    }

    return imported;
  }

  /* Import legacy JSON from old solenne_clock_studio.html */
  function importLegacyJson(jsonObj) {
    const safeRoot = stripProtoDeep(jsonObj);
    if (!safeRoot || typeof safeRoot !== "object") return [];
    const out = [];
    const facesMap = (safeRoot.faces && typeof safeRoot.faces === "object")
      ? safeRoot.faces
      : (safeRoot.clock ? { imported: safeRoot } : {});
    for (const [fid, rawCfg] of Object.entries(facesMap)) {
      if (FORBIDDEN_KEYS.has(fid) || !rawCfg || typeof rawCfg !== "object") continue;
      const cfg = stripProtoDeep(rawCfg);
      const safeName = typeof cfg.name === "string" && cfg.name.trim()
        ? cfg.name.trim().slice(0, 64)
        : String(fid).slice(0, 64);
      const p = SFM.createDefaultPreset(safeName);
      const clock = SFM.createClockLayer("layer_clock");
      if (typeof cfg.clockFont === "string") clock.fontId = SFM.Security.safeId(cfg.clockFont, "font");
      if (typeof cfg.clockVariant === "string") clock.fontVariant = cfg.clockVariant.slice(0, 32);
      if (typeof cfg.clockLayout === "string") clock.layout = cfg.clockLayout.slice(0, 32);
      if (cfg.clockColor != null) clock.effects.fillColor = SFM.Security.safeColor(cfg.clockColor, "#ffffff");
      if (cfg.clockX != null) clock.x = SFM.Security.safeNum(cfg.clockX, 50, -50, 150);
      if (cfg.clockY != null) clock.y = SFM.Security.safeNum(cfg.clockY, 50, -50, 150);
      if (cfg.clockSize != null) {
        clock.fontSize = SFM.Security.safeNum(Number(cfg.clockSize) * 0.25, clock.fontSize, 8, 42);
      }
      const dateLayer = sanitizeLayer(SFM.createDateLayer("layer_date"));
      const clockLayer = sanitizeLayer(clock);
      p.layouts.portrait.layers = [dateLayer, clockLayer].filter(Boolean);
      p.layouts.landscape.layers = p.layouts.portrait.layers.map((l) => sanitizeLayer(JSON.parse(JSON.stringify(l)))).filter(Boolean);
      p.tags = ["imported-v1"];
      out.push(p);
    }
    return out;
  }

  /* Persistence helpers */
  async function loadLibrary() {
    const items = await idbGetAll(STORE_PRESETS);
    return items.sort((a, b) => (b.updatedAt || "").localeCompare(a.updatedAt || ""));
  }

  async function savePreset(preset) {
    preset.updatedAt = new Date().toISOString();
    await idbPut(STORE_PRESETS, preset);
    return preset;
  }

  async function getDeletedDefaultIds() {
    const rec = await idbGet(STORE_META, "deletedDefaultIds");
    return Array.isArray(rec && rec.value) ? rec.value : [];
  }

  async function addDeletedDefaultId(id) {
    if (!id) return;
    const list = await getDeletedDefaultIds();
    if (!list.includes(id)) {
      list.push(id);
      await idbPut(STORE_META, { key: "deletedDefaultIds", value: list });
    }
  }

  async function deletePreset(id) {
    await addDeletedDefaultId(id);
    return idbDelete(STORE_PRESETS, id);
  }

  async function loadStylePresets() {
    const rec = await idbGet(STORE_META, "stylePresets");
    return (rec && rec.value) || [];
  }

  async function saveStylePresets(list) {
    return idbPut(STORE_META, { key: "stylePresets", value: list });
  }

  async function saveAutosave(preset) {
    return idbPut(STORE_META, { key: "autosave", value: preset });
  }

  function migratePreset(p) {
    if (!p || typeof p !== "object") return p;
    if (p.background && p.background.entryPath === "samples/01_fluid_morph.html") {
      p.background.entryPath = "bgs/01 fluid_morph.html";
    }
    if (p.background && typeof p.background.entryPath === "string" && p.background.entryPath.startsWith("samples/")) {
      const base = p.background.entryPath.split("/").pop();
      const map = {
        "01_fluid_morph.html": "bgs/01 fluid_morph.html",
        "02_tlou_part1_window.html": "bgs/02 tlou-part1-window-bg.html",
        "03_holo_mosaic.html": "bgs/03 holo_mosaic.html",
        "04_tlou_part2_boat.html": "bgs/04 tlou-part2-boat-bg.html",
        "05_gradient_ascii.html": "bgs/05 gradient_ascii.html"
      };
      if (map[base]) p.background.entryPath = map[base];
    }
    return p;
  }

  async function loadAutosave() {
    const rec = await idbGet(STORE_META, "autosave");
    return rec && rec.value ? migratePreset(rec.value) : null;
  }

  const DEFAULT_SEED_VERSION = 5;
  const REMOVED_BG_FILES = new Set([
    "02 tlou-part1-window-bg.html",
    "04 tlou-part2-boat-bg.html",
    "09 spirited-away-train-bg.html",
    "11 your-name-comet-bg.html",
    "13 cyberpunk-edgerunners-moon-bg.html",
    "15 chainsawman-darkness-devil-bg.html",
    "16 aurora.html",
    "17 jujutsu-kaisen-bg.html",
    "19 death-note-l-bg.html",
    "20 ballpit.html",
    "21 naruto-dojutsu-bg.html",
    "23 demon-slayer-hinokami-bg.html",
    "24 evangelion-bg.html",
    "33 alpine_meadow_pixel_art_background.html"
  ]);

  /* Seed built-in default presets; on version bump refresh built-in defaults & prune removed ones while preserving custom user faces */
  async function seedDefaults() {
    try {
      const res = await fetch("presets/default_presets.json");
      if (!res.ok) return 0;
      const defaults = await res.json();
      if (!Array.isArray(defaults) || !defaults.length) return 0;
      const verRec = await idbGet(STORE_META, "default_seed_version");
      const curVer = Number(verRec?.value || 0);
      const existing = await idbGetAll(STORE_PRESETS);
      const existingIds = new Set(existing.map((p) => p.id));
      const defaultIds = new Set(defaults.map((p) => p && p.id).filter(Boolean));
      const deletedIds = new Set(await getDeletedDefaultIds());
      let added = 0;

      if (curVer < DEFAULT_SEED_VERSION) {
        // Prune removed built-in presets (never touches user-created faces)
        for (const ex of existing) {
          const ep = String(ex?.background?.entryPath || "").split("/").pop();
          if (ep && REMOVED_BG_FILES.has(ep) && !defaultIds.has(ex.id)) {
            await idbDel(STORE_PRESETS, ex.id);
          }
        }
        // Refresh the 27 calibrated built-in presets
        for (const p of defaults) {
          if (p && p.id && !deletedIds.has(p.id)) {
            await idbPut(STORE_PRESETS, migratePreset(p));
            added++;
          }
        }
        await idbPut(STORE_META, { key: "default_seed_version", value: DEFAULT_SEED_VERSION });
        return added;
      }

      for (const p of defaults) {
        if (p && p.id && !existingIds.has(p.id) && !deletedIds.has(p.id)) {
          await idbPut(STORE_PRESETS, migratePreset(p));
          added++;
        }
      }
      return added;
    } catch (_) {
      return 0;
    }
  }

  return {
    loadLibrary,
    seedDefaults,
    getDeletedDefaultIds,
    migratePreset,
    savePreset,
    deletePreset,
    loadStylePresets,
    saveStylePresets,
    saveAutosave,
    loadAutosave,
    exportSingleZip,
    exportAllZip,
    importZipFile,
    importLegacyJson,
    buildPortablePresetJson
  };
})();
