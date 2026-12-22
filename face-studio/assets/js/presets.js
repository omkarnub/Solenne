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
        entries.push({
          name: `${slug}/background/${relPath}`,
          data: SFM.Zip.base64ToBytes(fileObj.base64)
        });
      }
    } else if (preset.background.sourceType === "sample" && preset.background.entryPath) {
      try {
        const res = await fetch(preset.background.entryPath);
        if (res.ok) {
          const buf = new Uint8Array(await res.arrayBuffer());
          const fn = preset.background.entryPath.split("/").pop();
          entries.push({ name: `${slug}/background/${fn}`, data: buf });
        }
      } catch { /* offline file:// fallback */ }
    }

    /* 2. Used fonts (local built-in + custom uploaded) */
    const addedFonts = new Set();
    for (const fRef of portable.fonts) {
      if (addedFonts.has(fRef.fileName)) continue;
      addedFonts.add(fRef.fileName);
      if (fRef.source === "custom") {
        const cf = (preset.customFonts || []).find((c) => c.id === fRef.fontId);
        if (cf && cf.base64) {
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
      const prefix = pjPath.includes("/") ? pjPath.slice(0, pjPath.lastIndexOf("/") + 1) : "";
      const data = JSON.parse(dec.decode(rawFiles[pjPath]));

      const preset = SFM.createDefaultPreset(data.name || "Imported Face");
      preset.id = "preset_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 6);
      preset.tags = Array.isArray(data.tags) ? data.tags : [];
      if (data.frame) preset.frame = Object.assign(preset.frame, data.frame);
      if (data.layouts && data.layouts.portrait) preset.layouts.portrait = data.layouts.portrait;
      if (data.layouts && data.layouts.landscape) preset.layouts.landscape = data.layouts.landscape;

      if (data.background) {
        preset.background.adjust = Object.assign(SFM.defaultBgAdjust(), data.background.adjust || {});
        preset.background.overlays = Object.assign(SFM.defaultBgOverlays(), data.background.overlays || {});
        preset.background.playback = Object.assign({ paused: false, speed: 1 }, data.background.playback || {});
        preset.background.hiddenSelectors = data.background.hiddenSelectors || [];
        preset.background.displayName = data.background.displayName || "";

        // Rehydrate bundled background files from <prefix>background/
        const bgPrefix = `${prefix}background/`;
        const bgFiles = {};
        let firstHtml = null;
        for (const [fPath, bytes] of Object.entries(rawFiles)) {
          if (fPath.startsWith(bgPrefix)) {
            const rel = fPath.slice(bgPrefix.length);
            bgFiles[rel] = { mime: guessMime(rel), base64: SFM.Zip.bytesToBase64(bytes) };
            if (!firstHtml && /\.html?$/i.test(rel)) firstHtml = rel;
          }
        }
        if (Object.keys(bgFiles).length) {
          preset.background.sourceType = "uploaded";
          const expectedRel = data.background.entryFile ? data.background.entryFile.replace(/^background\//, "") : firstHtml;
          preset.background.entryPath = bgFiles[expectedRel] ? expectedRel : (firstHtml || Object.keys(bgFiles)[0]);
          preset.background.files = bgFiles;
        }
      }

      // Rehydrate custom fonts from <prefix>fonts/
      preset.customFonts = [];
      for (const fMeta of (data.fonts || [])) {
        if (fMeta.source === "custom") {
          const fp = `${prefix}fonts/${fMeta.fileName}`;
          if (rawFiles[fp]) {
            preset.customFonts.push({
              id: fMeta.fontId,
              name: fMeta.name || fMeta.fileName.replace(/\.[^.]+$/, ""),
              fileName: fMeta.fileName,
              base64: SFM.Zip.bytesToBase64(rawFiles[fp])
            });
          }
        }
      }

      // Rehydrate thumbnail
      const thumbPath = `${prefix}thumbnail.png`;
      if (rawFiles[thumbPath]) {
        preset.thumbnailDataUrl = "data:image/png;base64," + SFM.Zip.bytesToBase64(rawFiles[thumbPath]);
      }

      imported.push(preset);
    }

    return imported;
  }

  /* Import legacy JSON from old solenne_clock_studio.html */
  function importLegacyJson(jsonObj) {
    const out = [];
    const facesMap = jsonObj.faces || (jsonObj.clock ? { imported: jsonObj } : {});
    for (const [fid, cfg] of Object.entries(facesMap)) {
      const p = SFM.createDefaultPreset(cfg.name || fid);
      const clock = SFM.createClockLayer("layer_clock");
      if (cfg.clockFont) clock.fontId = cfg.clockFont;
      if (cfg.clockVariant) clock.fontVariant = cfg.clockVariant;
      if (cfg.clockLayout) clock.layout = cfg.clockLayout;
      if (cfg.clockColor) clock.effects.fillColor = cfg.clockColor;
      if (cfg.clockX != null) clock.x = Number(cfg.clockX);
      if (cfg.clockY != null) clock.y = Number(cfg.clockY);
      if (cfg.clockSize != null) clock.fontSize = Math.max(8, Math.min(42, Number(cfg.clockSize) * 0.25));
      p.layouts.portrait.layers = [SFM.createDateLayer("layer_date"), clock];
      p.layouts.landscape.layers = JSON.parse(JSON.stringify(p.layouts.portrait.layers));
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

  /* Seed built-in default presets without ever overwriting user-saved faces or re-adding deleted defaults */
  async function seedDefaults() {
    try {
      const res = await fetch("presets/default_presets.json");
      if (!res.ok) return 0;
      const defaults = await res.json();
      if (!Array.isArray(defaults) || !defaults.length) return 0;
      const existing = await idbGetAll(STORE_PRESETS);
      const existingIds = new Set(existing.map((p) => p.id));
      const deletedIds = new Set(await getDeletedDefaultIds());
      let added = 0;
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
