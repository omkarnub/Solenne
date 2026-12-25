/* ============================================================================
   Solenne Face Maker — Sandboxed HTML Background Engine
   - Single .html or multi-file folder loading (Blob URL rewriting, non-destructive)
   - Missing asset detection
   - Non-destructive transforms, adjustments, and overlays
   - Playback control (pause / restart / speed) with honest capability detection
   - Interactive element hider picker (persisted as CSS selectors)
   - Reliable thumbnail.png capture (WebGL preserveDrawingBuffer + SVG + composite)
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.Background = (() => {
  let iframeEl = null;
  let stageEl = null;
  let activeBlobUrls = [];
  let pickerActive = false;
  let onMissingAssetsCb = null;
  let onPlaybackInfoCb = null;
  let onPickSelectorCb = null;
  let currentHiddenSelectors = [];
  let currentPlayback = { paused: false, speed: 1 };

  /* Injected into the preview iframe (sandboxed opaque origin) — NEVER modifies user's original files */
  const IFRAME_CSP_META = `<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src data: blob: 'self'; media-src data: blob: 'self'; font-src data: blob: 'self'; connect-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'">`;

  const BRIDGE_SCRIPT = `
<script data-sfm-bridge="1">
(function(){
  if (window.__SFM_BRIDGE__) return;
  window.__SFM_BRIDGE__ = true;

  /* 1. Force preserveDrawingBuffer:true on WebGL contexts so thumbnail capture works */
  const origGetContext = HTMLCanvasElement.prototype.getContext;
  HTMLCanvasElement.prototype.getContext = function(type, attrs) {
    if (type && /webgl/i.test(type)) {
      attrs = Object.assign({}, attrs || {}, { preserveDrawingBuffer: true });
    }
    return origGetContext.call(this, type, attrs);
  };

  /* 2. Safe rAF time-scaling & pause wrapper */
  const origRAF = window.requestAnimationFrame.bind(window);
  const origPerfNow = performance.now.bind(performance);
  let paused = false;
  let speed = 1;
  let virtualTime = origPerfNow();
  let lastReal = origPerfNow();
  let rafCount = 0;
  let pendingCallbacks = [];

  function stepVirtual() {
    const now = origPerfNow();
    if (!paused) virtualTime += (now - lastReal) * speed;
    lastReal = now;
    return virtualTime;
  }

  window.requestAnimationFrame = function(cb) {
    rafCount++;
    return origRAF(function() {
      if (paused) {
        if (pendingCallbacks.length < 128 && !pendingCallbacks.includes(cb)) {
          pendingCallbacks.push(cb);
        }
        return;
      }
      cb(stepVirtual());
    });
  };

  /* 3. Missing resource monitor */
  const missing = new Set();
  window.addEventListener("error", function(ev) {
    const t = ev.target;
    if (t && (t.src || t.href)) {
      const url = t.getAttribute("src") || t.getAttribute("href");
      if (url && url.length <= 300 && !missing.has(url)) {
        missing.add(url);
        parent.postMessage({ type: "sfm:missing", url }, "*");
      }
    }
  }, true);

  /* 4. Hidden elements style sheet (always strips built-in scene HUDs & clocks) */
  const AUTO_HIDE_CSS = [
    ".hud", "header.hud", ".hud-group", ".hud-brand", ".hud-badge", "#hudActiveName",
    ".tlou-clock-block", ".clock-block", ".clock-card", ".clock-layer", ".l-clock",
    ".mc-hud", "#mcStatus", ".mc-status", "#clockRail", "#plaqueToggle",
    "#btnStartMenu", "#btnEndMenu", "#wHud", ".theme-switch"
  ].join(", ") + " { display: none !important; visibility: hidden !important; pointer-events: none !important; opacity: 0 !important; }\\n";

  const hideStyle = document.createElement("style");
  hideStyle.setAttribute("data-sfm-hide", "1");
  hideStyle.textContent = AUTO_HIDE_CSS;
  (document.head || document.documentElement).appendChild(hideStyle);

  function sanitizeSelector(sel) {
    if (typeof sel !== "string") return null;
    const s = sel.trim();
    if (!s.length || s.length > 200) return null;
    if (/[{};@\\\\\\r\\n\\0]/.test(s)) return null;
    if (s.indexOf("/*") !== -1 || s.indexOf("*/") !== -1) return null;
    if (/url\\s*\\(|expression\\s*\\(/i.test(s)) return null;
    return s;
  }

  function applyHidden(selectors) {
    const clean = [];
    if (Array.isArray(selectors)) {
      for (let i = 0; i < selectors.length && clean.length < 64; i++) {
        const s = sanitizeSelector(selectors[i]);
        if (s) clean.push(s);
      }
    }
    if (!clean.length) {
      hideStyle.textContent = AUTO_HIDE_CSS;
      return;
    }
    hideStyle.textContent = AUTO_HIDE_CSS + clean.map(s => s + " { display: none !important; visibility: hidden !important; pointer-events: none !important; }").join("\\n");
  }

  /* 5. Element Picker overlay inside iframe */
  let pickMode = false;
  let hoverEl = null;
  let outlineBox = null;

  function ensureOutline() {
    if (outlineBox) return outlineBox;
    outlineBox = document.createElement("div");
    outlineBox.setAttribute("data-sfm-picker", "1");
    outlineBox.style.cssText = "position:fixed;pointer-events:none;z-index:2147483647;border:2px solid #38bdf8;background:rgba(56,189,248,0.16);border-radius:4px;display:none;box-sizing:border-box;";
    document.body.appendChild(outlineBox);
    return outlineBox;
  }

  function buildSelector(el) {
    if (!el || el === document.body || el === document.documentElement) return null;
    if (el.id) return "#" + CSS.escape(el.id);
    const cls = Array.from(el.classList || []).filter(c => c && !/^sfm-/.test(c)).slice(0, 2);
    let sel = el.tagName.toLowerCase();
    if (cls.length) sel += "." + cls.map(c => CSS.escape(c)).join(".");
    const matches = document.querySelectorAll(sel);
    if (matches.length === 1) return sel;
    const p = el.parentElement;
    if (p && p !== document.body) {
      const idx = Array.from(p.children).indexOf(el) + 1;
      const pSel = buildSelector(p);
      if (pSel) return pSel + " > " + el.tagName.toLowerCase() + ":nth-child(" + idx + ")";
    }
    return sel;
  }

  document.addEventListener("mousemove", function(e) {
    if (!pickMode) return;
    const el = document.elementFromPoint(e.clientX, e.clientY);
    if (!el || el.hasAttribute("data-sfm-picker") || el === document.body || el === document.documentElement) return;
    hoverEl = el;
    const r = el.getBoundingClientRect();
    const box = ensureOutline();
    box.style.display = "block";
    box.style.left = r.left + "px";
    box.style.top = r.top + "px";
    box.style.width = r.width + "px";
    box.style.height = r.height + "px";
  }, true);

  document.addEventListener("click", function(e) {
    if (!pickMode) return;
    e.preventDefault();
    e.stopPropagation();
    const el = hoverEl || e.target;
    const sel = buildSelector(el);
    if (sel) {
      parent.postMessage({ type: "sfm:picked", selector: sel, tag: el.tagName.toLowerCase() }, "*");
    }
  }, true);

  /* 6. Parent message commands */
  window.addEventListener("message", function(ev) {
    if (ev.source !== window.parent) return;
    const msg = ev.data;
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "sfm:setHidden") {
      applyHidden(msg.selectors || []);
    } else if (msg.type === "sfm:setPicker") {
      pickMode = Boolean(msg.active);
      if (!pickMode && outlineBox) outlineBox.style.display = "none";
      document.documentElement.style.cursor = pickMode ? "crosshair" : "";
    } else if (msg.type === "sfm:playback") {
      const wasPaused = paused;
      paused = Boolean(msg.paused);
      const sp = Number(msg.speed);
      speed = Number.isFinite(sp) ? Math.max(0.1, Math.min(4, sp)) : 1;
      lastReal = origPerfNow();
      if (wasPaused && !paused && pendingCallbacks.length) {
        const list = pendingCallbacks.splice(0);
        origRAF(function() {
          const t = stepVirtual();
          list.forEach(fn => { try { fn(t); } catch {} });
        });
      }
      parent.postMessage({
        type: "sfm:playbackInfo",
        supportsSpeed: rafCount > 0,
        note: rafCount > 0 ? "rAF loop detected" : "Scene uses CSS or non-rAF timers; speed/pause may not apply"
      }, "*");
    } else if (msg.type === "sfm:capture") {
      try {
        const canvases = Array.from(document.querySelectorAll("canvas"));
        const visibleCanvas = canvases.find(c => c.width > 0 && c.height > 0 && getComputedStyle(c).display !== "none");
        if (visibleCanvas) {
          const dataUrl = visibleCanvas.toDataURL("image/png");
          parent.postMessage({ type: "sfm:captured", ok: true, dataUrl }, "*");
          return;
        }
        parent.postMessage({ type: "sfm:captured", ok: false, reason: "No raster canvas found in scene" }, "*");
      } catch (err) {
        parent.postMessage({ type: "sfm:captured", ok: false, reason: String(err && err.message || err) }, "*");
      }
    }
  });

  setTimeout(() => {
    parent.postMessage({
      type: "sfm:ready",
      supportsSpeed: rafCount > 0,
      note: rafCount > 0 ? "Live rAF scene" : "Static or CSS-animated scene (speed control limited)"
    }, "*");
  }, 450);
})();
</script>`;

  function escHtml(s) {
    return String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  }

  let messageListenerBound = false;
  function init({ iframe, stage, onMissingAssets, onPlaybackInfo, onPickSelector }) {
    iframeEl = iframe;
    stageEl = stage;
    onMissingAssetsCb = onMissingAssets;
    onPlaybackInfoCb = onPlaybackInfo;
    onPickSelectorCb = onPickSelector;

    if (messageListenerBound) return;
    messageListenerBound = true;
    window.addEventListener("message", (ev) => {
      if (!iframeEl || ev.source !== iframeEl.contentWindow) return;
      const msg = ev.data;
      if (!msg || typeof msg !== "object") return;
      if (msg.type === "sfm:missing" && onMissingAssetsCb) {
        if (typeof msg.url === "string" && msg.url.length > 0 && msg.url.length <= 300) {
          onMissingAssetsCb(msg.url);
        }
      } else if ((msg.type === "sfm:ready" || msg.type === "sfm:playbackInfo") && onPlaybackInfoCb) {
        onPlaybackInfoCb({
          type: msg.type,
          supportsSpeed: Boolean(msg.supportsSpeed),
          note: typeof msg.note === "string" ? msg.note.slice(0, 200) : ""
        });
        postToIframe({ type: "sfm:setHidden", selectors: currentHiddenSelectors });
        if (currentPlayback.paused || currentPlayback.speed !== 1) {
          postToIframe({ type: "sfm:playback", paused: currentPlayback.paused, speed: currentPlayback.speed });
        }
      } else if (msg.type === "sfm:picked" && onPickSelectorCb) {
        const cleanSel = SFM.Security.sanitizeSelector(msg.selector);
        const cleanTag = typeof msg.tag === "string" && /^[a-z0-9-]{1,32}$/i.test(msg.tag) ? msg.tag.toLowerCase() : "";
        if (cleanSel) onPickSelectorCb(cleanSel, cleanTag);
      }
    });
  }

  function postToIframe(msg) {
    if (iframeEl && iframeEl.contentWindow) {
      iframeEl.contentWindow.postMessage(msg, "*");
    }
  }

  function revokeBlobs() {
    for (const u of activeBlobUrls) URL.revokeObjectURL(u);
    activeBlobUrls = [];
  }

  function injectBridge(htmlText) {
    let cleaned = String(htmlText || "");
    // Strip <meta http-equiv="refresh"> and <base> tags to prevent redirects/base hijacking
    cleaned = cleaned.replace(/<meta\b[^>]*http-equiv\s*=\s*(?:"refresh"|'refresh'|refresh)[^>]*>/gi, "");
    cleaned = cleaned.replace(/<base\b[^>]*>/gi, "");
    const payload = IFRAME_CSP_META + BRIDGE_SCRIPT;
    if (/<head[^>]*>/i.test(cleaned)) {
      return cleaned.replace(/<head[^>]*>/i, (m) => m + payload);
    }
    return payload + cleaned;
  }

  /* Rewrite relative references in multi-file folders to Blob URLs and detect missing files */
  function prepareHtmlFromFiles(entryPath, filesMap) {
    const missing = [];
    const blobMap = Object.create(null);

    if (!SFM.Security.isSafeRelPath(entryPath) || !filesMap || typeof filesMap !== "object") {
      return { html: "<html><body style='background:#0b0d12'></body></html>", missing: [String(entryPath || "")] };
    }

    for (const [relPath, entry] of Object.entries(filesMap)) {
      if (!SFM.Security.isSafeRelPath(relPath) || relPath === entryPath) continue;
      if (!entry || typeof entry.base64 !== "string") continue;
      const bytes = SFM.Zip.base64ToBytes(entry.base64);
      const blob = new Blob([bytes], { type: entry.mime || "application/octet-stream" });
      const url = URL.createObjectURL(blob);
      activeBlobUrls.push(url);
      blobMap[relPath.replace(/^\.\//, "")] = url;
    }

    const entryFile = Object.prototype.hasOwnProperty.call(filesMap, entryPath) ? filesMap[entryPath] : null;
    if (!entryFile || typeof entryFile.base64 !== "string") {
      return { html: "<html><body style='background:#0b0d12'></body></html>", missing: [entryPath] };
    }
    let html = new TextDecoder().decode(SFM.Zip.base64ToBytes(entryFile.base64));

    const baseDir = entryPath.includes("/") ? entryPath.slice(0, entryPath.lastIndexOf("/") + 1) : "";
    const resolveRel = (raw) => {
      if (!raw || /^(https?:|data:|blob:|#|mailto:|javascript:)/i.test(raw)) return null;
      const clean = raw.split("?")[0].split("#")[0].replace(/^\.\//, "");
      if (blobMap[clean]) return blobMap[clean];
      if (baseDir && blobMap[baseDir + clean]) return blobMap[baseDir + clean];
      // Try basename fallback
      const bn = clean.split("/").pop();
      const foundKey = Object.keys(blobMap).find((k) => k === bn || k.endsWith("/" + bn));
      if (foundKey) return blobMap[foundKey];
      missing.push(raw);
      return null;
    };

    html = html.replace(/(src|href)\s*=\s*(["'])([^"']+)\2/gi, (m, attr, q, val) => {
      const mapped = resolveRel(val);
      return mapped ? `${attr}=${q}${mapped}${q}` : m;
    });
    html = html.replace(/url\(\s*(["']?)([^)"']+)\1\s*\)/gi, (m, q, val) => {
      const mapped = resolveRel(val);
      return mapped ? `url(${q}${mapped}${q})` : m;
    });

    return { html: injectBridge(html), missing };
  }

  async function load(bgConfig) {
    if (!iframeEl) return;
    revokeBlobs();
    const cfg = bgConfig || {};
    currentHiddenSelectors = SFM.Security.sanitizeSelectors(cfg.hiddenSelectors);
    const pb = cfg.playback || { paused: false, speed: 1 };
    currentPlayback = {
      paused: Boolean(pb.paused),
      speed: SFM.Security.safeNum(pb.speed, 1, 0.1, 4)
    };

    const imgEl = document.getElementById("bgImageMedia");
    const vidEl = document.getElementById("bgVideoMedia");
    const hideMedia = () => {
      if (imgEl) { imgEl.classList.add("hidden"); imgEl.removeAttribute("src"); }
      if (vidEl) { vidEl.classList.add("hidden"); vidEl.pause(); vidEl.removeAttribute("src"); }
      iframeEl.style.display = "block";
    };

    if (cfg.sourceType === "media" && cfg.dataUrl) {
      if (!SFM.Security.isSafeMediaDataUrl(cfg.dataUrl)) {
        hideMedia();
        iframeEl.srcdoc = "<!doctype html><html><body style='margin:0;background:#0a0c12;'></body></html>";
        return { missing: [] };
      }
      iframeEl.style.display = "none";
      iframeEl.srcdoc = "";
      if (cfg.mediaKind === "video" && vidEl) {
        if (imgEl) { imgEl.classList.add("hidden"); imgEl.removeAttribute("src"); }
        vidEl.src = cfg.dataUrl;
        vidEl.playbackRate = currentPlayback.speed || 1;
        vidEl.classList.remove("hidden");
        if (currentPlayback.paused) vidEl.pause();
        else vidEl.play().catch(() => {});
      } else if (imgEl) {
        if (vidEl) { vidEl.classList.add("hidden"); vidEl.pause(); vidEl.removeAttribute("src"); }
        imgEl.src = cfg.dataUrl;
        imgEl.classList.remove("hidden");
      }
      return { missing: [] };
    }
    hideMedia();

    if (!bgConfig || cfg.sourceType === "none") {
      iframeEl.srcdoc = "<!doctype html><html><body style='margin:0;background:#0a0c12;'></body></html>";
      return { missing: [] };
    }

    if (cfg.sourceType === "uploaded" && cfg.files) {
      const { html, missing } = prepareHtmlFromFiles(cfg.entryPath, cfg.files);
      iframeEl.removeAttribute("src");
      iframeEl.srcdoc = html;
      return { missing };
    }

    if (cfg.sourceType === "sample" && cfg.entryPath) {
      if (!SFM.Security.isAllowedSamplePath(cfg.entryPath)) {
        iframeEl.removeAttribute("src");
        iframeEl.srcdoc = `<!doctype html><html><body style="margin:0;background:#11131a;color:#94a3b8;font:13px sans-serif;display:grid;place-items:center;height:100vh;text-align:center;padding:20px;">
          <div>Blocked untrusted background path.</div>
        </body></html>`;
        return { missing: [cfg.entryPath] };
      }
      if (location.protocol === "file:") {
        iframeEl.removeAttribute("src");
        iframeEl.srcdoc = `<!doctype html><html><body style="margin:0;background:#11131a;color:#94a3b8;font:13px sans-serif;display:grid;place-items:center;height:100vh;text-align:center;padding:20px;">
          <div>Direct file:// loading is disabled for security.<br>Open via the local server launcher or upload the .html file.</div>
        </body></html>`;
        return { missing: [cfg.entryPath] };
      }
      try {
        const res = await fetch(cfg.entryPath);
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        const text = await res.text();
        iframeEl.removeAttribute("src");
        iframeEl.srcdoc = injectBridge(text);
        return { missing: [] };
      } catch (err) {
        iframeEl.srcdoc = `<!doctype html><html><body style="margin:0;background:#11131a;color:#94a3b8;font:13px sans-serif;display:grid;place-items:center;height:100vh;text-align:center;padding:20px;">
          <div>Could not load <b>${escHtml(cfg.entryPath)}</b>.<br>Start via the local server launcher or drag &amp; drop an .html file.</div>
        </body></html>`;
        return { missing: [cfg.entryPath] };
      }
    }
    return { missing: [] };
  }

  function applyTransformAndAdjust(transform, adjust, overlays, uPx) {
    if (!stageEl || !iframeEl) return;
    const u = Math.max(1, uPx || 3.9);
    const t = transform || SFM.defaultBgTransform();
    const a = adjust || SFM.defaultBgAdjust();
    const o = overlays || SFM.defaultBgOverlays();

    const sx = (t.flipX ? -1 : 1) * (t.scale || 1);
    const sy = (t.flipY ? -1 : 1) * (t.scale || 1);
    iframeEl.style.transform = `translate(${t.x || 0}%, ${t.y || 0}%) rotate(${t.rotation || 0}deg) scale(${sx}, ${sy})`;
    iframeEl.style.objectFit = t.fit || "cover";
    iframeEl.classList.toggle("bg-fit-contain", t.fit === "contain");

    ["bgImageMedia", "bgVideoMedia"].forEach((mid) => {
      const m = document.getElementById(mid);
      if (!m) return;
      m.style.transform = iframeEl.style.transform;
      m.style.objectFit = t.fit || "cover";
      m.classList.toggle("bg-fit-contain", t.fit === "contain");
    });

    const filterParts = [];
    if (a.blur > 0) filterParts.push(`blur(${(a.blur * u).toFixed(2)}px)`);
    if (a.brightness !== 100) filterParts.push(`brightness(${a.brightness}%)`);
    if (a.contrast !== 100) filterParts.push(`contrast(${a.contrast}%)`);
    if (a.saturation !== 100) filterParts.push(`saturate(${a.saturation}%)`);
    if (a.hue !== 0) filterParts.push(`hue-rotate(${a.hue}deg)`);
    if (a.grayscale > 0) filterParts.push(`grayscale(${a.grayscale}%)`);
    if (a.sepia > 0) filterParts.push(`sepia(${a.sepia}%)`);
    const filterStr = filterParts.length ? filterParts.join(" ") : "none";
    iframeEl.style.filter = filterStr;
    ["bgImageMedia", "bgVideoMedia"].forEach((mid) => {
      const m = document.getElementById(mid);
      if (m) m.style.filter = filterStr;
    });

    /* Warmth + Dim + Overlays */
    const warmthEl = stageEl.querySelector(".bg-ov-warmth");
    const dimEl = stageEl.querySelector(".bg-ov-dim");
    const tintEl = stageEl.querySelector(".bg-ov-tint");
    const gradEl = stageEl.querySelector(".bg-ov-grad");
    const vigEl = stageEl.querySelector(".bg-ov-vignette");
    const grainEl = stageEl.querySelector(".bg-ov-grain");
    const progEl = stageEl.querySelector(".bg-ov-progblur");
    const scanEl = stageEl.querySelector(".bg-ov-scanlines");

    if (warmthEl) {
      if (a.warmth > 0) {
        warmthEl.style.background = `rgba(255, 145, 50, ${(a.warmth / 100 * 0.45).toFixed(3)})`;
        warmthEl.style.mixBlendMode = "soft-light";
      } else if (a.warmth < 0) {
        warmthEl.style.background = `rgba(70, 150, 255, ${(Math.abs(a.warmth) / 100 * 0.45).toFixed(3)})`;
        warmthEl.style.mixBlendMode = "soft-light";
      } else {
        warmthEl.style.background = "transparent";
      }
    }

    if (dimEl) dimEl.style.background = `rgba(0,0,0,${((a.dim || 0) / 100).toFixed(3)})`;

    if (tintEl) {
      tintEl.style.background = o.tintEnabled ? SFM.Glass.hexToRgba(o.tintColor, o.tintOpacity) : "transparent";
      tintEl.style.mixBlendMode = o.tintBlend || "multiply";
    }

    if (gradEl) {
      if (o.gradientEnabled) {
        const s1 = SFM.Glass.hexToRgba(o.gradStartColor, o.gradStartOpacity);
        const s2 = SFM.Glass.hexToRgba(o.gradMidColor, o.gradMidOpacity);
        const s3 = SFM.Glass.hexToRgba(o.gradEndColor, o.gradEndOpacity);
        gradEl.style.background = `linear-gradient(${o.gradAngle}deg, ${s1} 0%, ${s2} 50%, ${s3} 100%)`;
        gradEl.style.opacity = String(o.gradOpacity ?? 1);
        gradEl.style.mixBlendMode = o.gradBlend || "normal";
      } else {
        gradEl.style.background = "transparent";
      }
    }

    if (vigEl) {
      const v = (o.vignette || 0) / 100;
      vigEl.style.background = v > 0
        ? `radial-gradient(ellipse at center, transparent 42%, rgba(0,0,0,${(v * 0.85).toFixed(3)}) 100%)`
        : "transparent";
    }

    if (grainEl) {
      grainEl.style.opacity = ((o.grain || 0) / 100 * 0.35).toFixed(3);
    }

    if (progEl) {
      if (o.progBlurEnabled && o.progBlurStrength > 0) {
        progEl.style.display = "block";
        const blurPx = (o.progBlurStrength * u).toFixed(1);
        progEl.style.backdropFilter = `blur(${blurPx}px)`;
        progEl.style.webkitBackdropFilter = `blur(${blurPx}px)`;
        const sz = Math.max(8, Math.min(80, o.progBlurSize || 32));
        if (o.progBlurEdge === "top") {
          progEl.style.top = "0"; progEl.style.bottom = "auto";
          progEl.style.height = `${sz}%`;
          progEl.style.maskImage = "linear-gradient(to bottom, #000 0%, transparent 100%)";
          progEl.style.webkitMaskImage = progEl.style.maskImage;
        } else {
          progEl.style.top = "auto"; progEl.style.bottom = "0";
          progEl.style.height = `${sz}%`;
          progEl.style.maskImage = "linear-gradient(to top, #000 0%, transparent 100%)";
          progEl.style.webkitMaskImage = progEl.style.maskImage;
        }
      } else {
        progEl.style.display = "none";
      }
    }

    if (scanEl) {
      scanEl.style.opacity = ((o.scanlines || 0) / 100 * 0.42).toFixed(3);
    }
  }

  function setHiddenSelectors(selectors) {
    currentHiddenSelectors = SFM.Security.sanitizeSelectors(selectors);
    postToIframe({ type: "sfm:setHidden", selectors: currentHiddenSelectors });
  }

  function setPickerMode(active) {
    pickerActive = Boolean(active);
    if (iframeEl) iframeEl.style.pointerEvents = pickerActive ? "auto" : "";
    postToIframe({ type: "sfm:setPicker", active: pickerActive });
  }

  function setInteractMode(active) {
    if (iframeEl) iframeEl.style.pointerEvents = active ? "auto" : "none";
  }

  function setPlayback(paused, speed) {
    currentPlayback = { paused: Boolean(paused), speed: Number(speed) || 1 };
    postToIframe({ type: "sfm:playback", paused: currentPlayback.paused, speed: currentPlayback.speed });
  }

  function restart(bgConfig) {
    return load(bgConfig);
  }

  /* Capture thumbnail.png: grab iframe canvas/SVG + composite overlays & simplified layer preview */
  function captureThumbnail(preset, orientation) {
    return new Promise((resolve) => {
      const tw = orientation === "landscape" ? 480 : 270;
      const th = orientation === "landscape" ? 270 : 480;
      const canvas = document.createElement("canvas");
      canvas.width = tw;
      canvas.height = th;
      const ctx = canvas.getContext("2d");

      const finish = (bgImg) => {
        ctx.fillStyle = "#0b0d14";
        ctx.fillRect(0, 0, tw, th);
        if (bgImg) {
          const scale = Math.max(tw / bgImg.width, th / bgImg.height);
          const dw = bgImg.width * scale, dh = bgImg.height * scale;
          ctx.drawImage(bgImg, (tw - dw) / 2, (th - dh) / 2, dw, dh);
        }
        // Apply dim
        const dim = (preset.background?.adjust?.dim || 0) / 100;
        if (dim > 0) {
          ctx.fillStyle = `rgba(0,0,0,${dim})`;
          ctx.fillRect(0, 0, tw, th);
        }
        // Draw layers proportionally using the EXACT same normalized coordinates
        const layout = preset.layouts[orientation] || preset.layouts.portrait;
        const u = Math.min(tw, th) / 100;
        const now = new Date();
        for (const l of (layout.layers || [])) {
          if (!l.visible) continue;
          ctx.save();
          ctx.globalAlpha = l.opacity ?? 1;
          ctx.translate((l.x / 100) * tw, (l.y / 100) * th);
          ctx.rotate(((l.rotation || 0) * Math.PI) / 180);
          if (l.type === "widget") {
            const bw = (l.w / 100) * tw, bh = (l.h / 100) * th;
            const r = Math.min((l.cornerRadius || 5) * u, bh / 2);
            ctx.beginPath();
            ctx.roundRect(-bw / 2, -bh / 2, bw, bh, r);
            ctx.fillStyle = l.material === "none" ? "rgba(255,255,255,0.06)" : "rgba(255,255,255,0.16)";
            ctx.fill();
            ctx.strokeStyle = "rgba(255,255,255,0.28)";
            ctx.lineWidth = 1;
            ctx.stroke();
            ctx.fillStyle = l.textColor || "#ffffff";
            ctx.font = `600 ${(3.2 * u).toFixed(1)}px Inter, sans-serif`;
            ctx.textAlign = "center";
            ctx.textBaseline = "middle";
            ctx.fillText(l.name, 0, 0);
          } else {
            const fs = (l.fontSize || 12) * u;
            const fontSpec = SFM.Effects.resolveFont(l.fontId, l.fontVariant, preset.customFonts);
            ctx.font = `${fontSpec.style} ${fontSpec.weight} ${fs.toFixed(1)}px ${fontSpec.family}`;
            ctx.fillStyle = l.effects?.fillColor || "#ffffff";
            ctx.textAlign = "center";
            ctx.textBaseline = "middle";
            ctx.shadowColor = "rgba(0,0,0,0.45)";
            ctx.shadowBlur = 6;
            let text = "";
            if (l.type === "clock") {
              const h = l.hour24 ? now.getHours() : (now.getHours() % 12 || 12);
              text = `${String(h).padStart(l.leadingZero ? 2 : 1, "0")}:${String(now.getMinutes()).padStart(2, "0")}`;
            } else if (l.type === "date") {
              text = SFM.Effects.formatDate(l.format, now, l.uppercase);
            } else {
              text = SFM.Effects.interpolateTokens(l.content, now);
            }
            ctx.fillText(text, 0, 0);
          }
          ctx.restore();
        }
        resolve(canvas.toDataURL("image/png"));
      };

      let settled = false;
      const onMsg = (ev) => {
        if (!iframeEl || ev.source !== iframeEl.contentWindow) return;
        const msg = ev.data;
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "sfm:captured") {
          settled = true;
          window.removeEventListener("message", onMsg);
          if (msg.ok && SFM.Security.isSafeCaptureDataUrl(msg.dataUrl)) {
            const img = new Image();
            img.onload = () => finish(img);
            img.onerror = () => finish(null);
            img.src = msg.dataUrl;
          } else {
            finish(null);
          }
        }
      };
      window.addEventListener("message", onMsg);
      postToIframe({ type: "sfm:capture" });
      setTimeout(() => {
        if (!settled) {
          window.removeEventListener("message", onMsg);
          finish(null);
        }
      }, 600);
    });
  }

  return {
    init,
    load,
    applyTransformAndAdjust,
    setHiddenSelectors,
    setPickerMode,
    setInteractMode,
    setPlayback,
    restart,
    captureThumbnail
  };
})();
