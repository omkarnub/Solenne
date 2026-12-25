/* ============================================================================
   Solenne Face Maker — Liquid Glass & Liquid Frost Engine
   - Widget surfaces: Lissé Squircle Outline + SVG feDisplacementMap + Specular Rim
   - Digit/Text glyphs: Customizable SVG optical Liquid Glass & Frosted Glass filter
     clipped strictly to letterforms (SourceAlpha), never a rectangular box.
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.Glass = (() => {
  const sat = (x) => (x < 0 ? 0 : x > 1 ? 1 : x);
  const sqrt = Math.sqrt;
  const pow = Math.pow;
  const SMOOTHING = 0.8125;
  const rad = (d) => (d * Math.PI) / 180;
  const COS_SPREAD = Math.cos(1.08);
  const COS_DIFFUSE = Math.cos(1.08 * 0.65);
  const COS_SIDE = Math.cos(0.98);

  const MATERIALS = {
    clear: {
      light: { shadowLift: 0.18, highlightRolloff: 0 },
      dark: { shadowLift: 0.15, highlightRolloff: 0.2 }
    },
    regular: {
      blur: 4.5,
      light: { fillSigma: 15, fillOpacity: 0.34, tone: [0.36, 0.67, -0.1113, 1.1031] },
      dark: { fillSigma: 14, fillOpacity: 0.65, tone: [0.105, 0.83, -0.2091, 1.0648] }
    }
  };

  function detectEngine() {
    const ua = navigator.userAgent || "";
    if (/Firefox\//.test(ua)) return "gecko";
    const brands = navigator.userAgentData?.brands;
    if (brands && brands.length) {
      return brands.some((b) => /Chromium|Google Chrome|Microsoft Edge/i.test(b.brand)) ? "chromium" : "webkit";
    }
    return /(Chrome|Chromium|Edg|SamsungBrowser)\/\d+/.test(ua) && !/Firefox\//.test(ua) ? "chromium" : "webkit";
  }
  const ENGINE = detectEngine();

  const toneCache = new Map();
  function toneTable(material, appearance) {
    const key = `${material}|${appearance}`;
    if (toneCache.has(key)) return toneCache.get(key);
    const dark = appearance === "dark";
    let values;
    if (material === "regular") {
      const [a, b, q] = (dark ? MATERIALS.regular.dark : MATERIALS.regular.light).tone;
      const w = dark ? 0.9 : 0.8;
      values = Array.from({ length: 33 }, (_, n) => {
        const v = n / 32;
        return w * (a + b * v + q * v * v) + (1 - w) * v;
      });
    } else {
      const spec = dark ? MATERIALS.clear.dark : MATERIALS.clear.light;
      values = Array.from({ length: 33 }, (_, n) => {
        const v = n / 32;
        const tone = v + spec.shadowLift * Math.pow(1 - v, 3) - spec.highlightRolloff * Math.pow(v, 3);
        const tinted = dark ? 0.38 * v + 0.2 : 0.78 * v + 0.26;
        const tw = dark ? 0.14 : 0.06;
        return Math.max(0, Math.min(1, (1 - tw) * tone + tw * tinted));
      });
    }
    const str = values.map((v) => v.toFixed(5)).join(" ");
    toneCache.set(key, str);
    return str;
  }

  /* Lissé Squircle Outline */
  const outlineCache = new Map();
  function cornerParams(radius, budget) {
    const e = radius;
    let p = (1 + SMOOTHING) * e;
    const o = 90 * (1 - SMOOTHING);
    const i = Math.sin(rad(o / 2)) * e * Math.SQRT2;
    const g = e * Math.tan(rad((90 - o) / 4));
    const c = g * Math.cos(rad(45 * SMOOTHING));
    const d = c * Math.tan(rad(45 * SMOOTHING));
    let u = (p - i - c - d) / 3;
    let a = 2 * u;
    if (p > budget) {
      const rem = budget - d - i - c;
      const l = rem - rem / 6;
      u = Math.min(u, l);
      a = rem - u;
      p = budget;
    }
    return { a, b: u, c, d, p, i, radius: e };
  }

  function bezier(out, x0, y0, x1, y1, x2, y2, x3, y3, steps) {
    for (let s = 1; s <= steps; s++) {
      const t = s / steps, w = 1 - t;
      out.push(
        x0 * w * w * w + 3 * w * w * t * x1 + 3 * w * t * t * x2 + t * t * t * x3,
        y0 * w * w * w + 3 * w * w * t * y1 + 3 * w * t * t * y2 + t * t * t * y3
      );
    }
  }

  function squircleOutline(w, h, radius) {
    const key = `${w}|${h}|${radius}`;
    if (outlineCache.has(key)) return outlineCache.get(key);
    const hw = w / 2, hh = h / 2, budget = Math.min(hw, hh);
    const r = Math.min(radius, budget);
    if (r < 0.5) {
      const o = {
        corners: [new Float64Array(0), new Float64Array(0), new Float64Array(0), new Float64Array(0)],
        extent: 0,
        polygon: `polygon(0px 0px, ${w}px 0px, ${w}px ${h}px, 0px ${h}px)`,
        width: w, height: h, radius: 0
      };
      outlineCache.set(key, o);
      return o;
    }
    const { a, b, c, d, p, i } = cornerParams(r, budget);
    const pts = [];
    const x0 = hw - p, y0 = -hh;
    bezier(pts, x0, y0, x0 + a, y0, x0 + a + b, y0, x0 + a + b + c, y0 + d, 18);
    const ax = x0 + a + b + c, ay = y0 + d;
    const chord = i * Math.SQRT2, dx = i, dy = i;
    const offset = Math.sqrt(Math.max(0, r * r - (chord * chord) / 4));
    const cx = ax + dx / 2 - (dy / chord) * offset;
    const cy = ay + dy / 2 + (dx / chord) * offset;
    const angle = Math.atan2(ay - cy, ax - cx);
    const extent = 2 * Math.asin(Math.min(1, chord / (2 * r)));
    for (let s = 1; s <= 6; s++) {
      const theta = angle + (extent * s) / 6;
      pts.push(cx + r * Math.cos(theta), cy + r * Math.sin(theta));
    }
    const qx = ax + dx, qy = ay + dy;
    bezier(pts, qx, qy, qx + d, qy + c, qx + d, qy + b + c, qx + d, qy + a + b + c, 18);
    const withAnchors = [x0, y0, ...pts, hw, -hh + p];
    const count = withAnchors.length / 2;
    const trPts = new Float64Array(count * 2), trNormals = new Float64Array(count * 2);
    for (let k = 0; k < count; k++) {
      const px = withAnchors[2 * k], py = withAnchors[2 * k + 1];
      const prevX = withAnchors[2 * Math.max(0, k - 1)], prevY = withAnchors[2 * Math.max(0, k - 1) + 1];
      const nextX = withAnchors[2 * Math.min(count - 1, k + 1)], nextY = withAnchors[2 * Math.min(count - 1, k + 1) + 1];
      let tdx = nextX - prevX, tdy = nextY - prevY;
      if (k === 0) { tdx = 1; tdy = 0; }
      if (k === count - 1) { tdx = 0; tdy = 1; }
      const len = Math.hypot(tdx, tdy) || 1;
      trPts[2 * k] = px; trPts[2 * k + 1] = py;
      trNormals[2 * k] = tdy / len; trNormals[2 * k + 1] = -tdx / len;
    }
    const mirror = (mx, my) => {
      const run = new Float64Array(count * 4);
      const sx = mx ? -1 : 1, sy = my ? -1 : 1;
      for (let k = 0; k < count; k++) {
        run[4 * k] = sx * trPts[2 * k];
        run[4 * k + 1] = sy * trPts[2 * k + 1];
        run[4 * k + 2] = sx * trNormals[2 * k];
        run[4 * k + 3] = sy * trNormals[2 * k + 1];
      }
      return run;
    };
    const tr = mirror(false, false), br = mirror(false, true), bl = mirror(true, true), tl = mirror(true, false);
    const poly = [];
    const push = (run, step) => {
      for (let k = step > 0 ? 0 : count - 1; step > 0 ? k < count : k >= 0; k += step) {
        poly.push(`${(run[4 * k] + hw).toFixed(2)}px ${(run[4 * k + 1] + hh).toFixed(2)}px`);
      }
    };
    push(tr, 1); push(br, -1); push(bl, 1); push(tl, -1);
    const outline = {
      corners: [tr, br, bl, tl],
      extent: p,
      polygon: `polygon(${poly.join(", ")})`,
      width: w, height: h, radius: r
    };
    if (outlineCache.size > 160) outlineCache.delete(outlineCache.keys().next().value);
    outlineCache.set(key, outline);
    return outline;
  }

  function outlineField(px, py, outline) {
    const hw = outline.width / 2, hh = outline.height / 2, p = outline.extent;
    const ax = Math.abs(px), ay = Math.abs(py);
    const qx = ax - (hw - p), qy = ay - (hh - p);
    if (qx > 0 && qy > 0) {
      const run = px >= 0 ? (py < 0 ? outline.corners[0] : outline.corners[1]) : (py < 0 ? outline.corners[3] : outline.corners[2]);
      if (run.length === 0) {
        const dx = ax - hw, dy = ay - hh, dist = Math.hypot(dx, dy);
        return { d: dist, nx: dx / (dist || 1), ny: dy / (dist || 1) };
      }
      let best2 = Infinity, bx = 0, by = 0, bnx = 0, bny = 0;
      const n = run.length / 4;
      for (let k = 0; k < n - 1; k++) {
        const x1 = run[4 * k], y1 = run[4 * k + 1];
        const ex = run[4 * k + 4] - x1, ey = run[4 * k + 5] - y1;
        const len2 = ex * ex + ey * ey;
        const t = len2 > 1e-12 ? sat(((px - x1) * ex + (py - y1) * ey) / len2) : 0;
        const qx2 = x1 + ex * t, qy2 = y1 + ey * t;
        const dx = px - qx2, dy = py - qy2, d2 = dx * dx + dy * dy;
        if (d2 < best2) { best2 = d2; bx = qx2; by = qy2; bnx = run[4 * k + 2]; bny = run[4 * k + 3]; }
      }
      const dist = Math.sqrt(best2), delta = dist > 1e-5 ? 1 / dist : 0;
      const dx = px - bx, dy = py - by;
      const dir = dx * bnx + dy * bny >= 0 ? 1 : -1;
      return { d: dist * dir, nx: dist > 1e-5 ? dx * delta * dir : bnx, ny: dist > 1e-5 ? dy * delta * dir : bny };
    }
    if (qx > qy) return { d: qx - p, nx: Math.sign(px) || 1, ny: 0 };
    return { d: qy - p, nx: 0, ny: Math.sign(py) || 1 };
  }

  const pixelScale = (w, h) => (w * h > 120_000 ? 0.5 : 1);

  function renderCanvases(w, h, radius, bezel, dark) {
    try {
      const outline = squircleOutline(w, h, radius);
      const hw = w / 2, hh = h / 2, p = outline.extent;
      const bz = Math.max(1, Math.min(bezel, hw, hh));
      const k = pixelScale(w, h);
      const mw = Math.max(1, Math.round(w * k)), mh = Math.max(1, Math.round(h * k));
      const fieldCanvas = document.createElement("canvas");
      fieldCanvas.width = mw; fieldCanvas.height = mh;
      const fctx = fieldCanvas.getContext("2d");
      const fimg = fctx.createImageData(mw, mh);

      const pad = 2, bw = w + pad * 2, bh = h + pad * 2;
      const ok = pixelScale(bw, bh);
      const omw = Math.max(1, Math.round(bw * ok)), omh = Math.max(1, Math.round(bh * ok));
      const overlayCanvas = document.createElement("canvas");
      overlayCanvas.width = omw; overlayCanvas.height = omh;
      const octx = overlayCanvas.getContext("2d");
      const oimg = octx.createImageData(omw, omh);

      for (let pass = 0; pass < 2; pass++) {
        const isField = pass === 0;
        const cw = isField ? w : bw, ch = isField ? h : bh;
        const scale = isField ? k : ok;
        const width = isField ? mw : omw, height = isField ? mh : omh;
        const data = (isField ? fimg : oimg).data;
        for (let j = 0; j < height; j++) {
          const py = (j + 0.5) / scale - ch / 2;
          for (let i = 0; i < width; i++) {
            const px = (i + 0.5) / scale - cw / 2;
            const { d, nx, ny } = outlineField(px, py, outline);
            const o = (j * width + i) * 4;
            if (isField) {
              const cov = sat(0.5 - d);
              if (d < -(bz + 4)) {
                data[o] = 128; data[o + 1] = 128; data[o + 2] = 128; data[o + 3] = 255;
                continue;
              }
              const depth = sat(-d / bz);
              const edge = 1 - sat(sqrt((2 - depth) * depth));
              data[o] = Math.round(255 * (0.5 - nx * edge * 0.5));
              data[o + 1] = Math.round(255 * (0.5 - ny * edge * 0.5));
              data[o + 2] = 128;
              data[o + 3] = Math.round(255 * cov);
            } else {
              const qx = Math.abs(px) - (hw - p), qy = Math.abs(py) - (hh - p);
              if (Math.max(qx, qy) - p > pad + 6) continue;
              const cov = sat(0.5 - d);
              const dir = pow(sat((Math.abs(ny) - COS_SPREAD) / (1 - COS_SPREAD)), 1.25);
              const diffDir = pow(sat((Math.abs(ny) - COS_DIFFUSE) / (1 - COS_DIFFUSE)), 1.25);
              const stroke = sat(d + 1.4) * sat(0.5 - d);
              let spec = dir * stroke;
              spec = spec / (1 + 0.5 * (1 - spec));
              const diffuse = diffDir * 0.18 * pow(1 - sat(-d / 4.5), 2) * cov;
              const highlight = sat(spec * (dark ? 0.82 : 1) + diffuse * (dark ? 0.4 : 1));
              const adj = d - 0.5;
              const fall = 1 - sat(-adj / 0.5);
              const ramp = (fall > 0 ? 1 : 0) * 0.25 + fall * 0.75;
              const band = ramp * sat(adj + 1) * sat(-adj + 0.5);
              const wx = sat((nx - COS_SIDE) / (1 - COS_SIDE)) * band;
              const wy = sat((-nx - COS_SIDE) / (1 - COS_SIDE)) * band;
              const shade = (wx / (1 + 0.4 * (1 - wx)) + wy / (1 + 0.4 * (1 - wy))) * (dark ? 0.6 : 0.48);
              const alpha = highlight + shade * (1 - highlight);
              if (alpha <= 0.002) continue;
              const light = ((dark ? 0.82 : 1) * highlight) / Math.max(alpha, 1e-5);
              data[o] = data[o + 1] = data[o + 2] = Math.round(255 * Math.min(1, light));
              data[o + 3] = Math.round(255 * alpha);
            }
          }
        }
        (isField ? fctx : octx).putImageData(isField ? fimg : oimg, 0, 0);
      }
      return { field: fieldCanvas, overlay: overlayCanvas };
    } catch {
      return { field: null, overlay: null };
    }
  }

  const bakeCache = new Map();
  const fieldCache = new Map();
  const overlayCache = new Map();

  function capsuleShape(w, h, r) { return r >= Math.min(w, h) / 2 - 0.75 && w >= h * 2; }
  function capsuleBake(h, r, bz, dark) {
    const key = `b|${h}|${r}|${bz}|${dark ? "d" : "l"}`;
    if (bakeCache.has(key)) return bakeCache.get(key);
    const baked = renderCanvases(h * 3, h, r, bz, dark);
    if (bakeCache.size > 20) bakeCache.delete(bakeCache.keys().next().value);
    bakeCache.set(key, baked);
    return baked;
  }

  function sliceCanvas(source, w, h, srcPad, dstPad) {
    const cap = h / 2, cw = w + dstPad * 2, ch = h + dstPad * 2;
    const scale = pixelScale(cw, ch);
    const c = document.createElement("canvas");
    c.width = Math.max(1, Math.round(cw * scale));
    c.height = Math.max(1, Math.round(ch * scale));
    const ctx = c.getContext("2d");
    const sh = source.height, sk = sh / (h + srcPad * 2);
    const capSrc = (srcPad + cap) * sk;
    const capDst = Math.round((dstPad + cap) * scale);
    const midDst = Math.max(1, c.width - 2 * capDst);
    ctx.drawImage(source, 0, 0, capSrc, sh, 0, 0, capDst, c.height);
    ctx.drawImage(source, capSrc, 0, Math.max(1, source.width - 2 * capSrc), sh, capDst, 0, midDst, c.height);
    ctx.drawImage(source, source.width - capSrc, 0, capSrc, sh, c.width - capDst, 0, capDst, c.height);
    return c.toDataURL("image/png");
  }

  function getMaps(w, h, r, bz, dark) {
    const fKey = `${w}x${h}r${r}b${bz}`;
    const oKey = `${w}x${h}r${r}${dark ? "d" : "l"}`;
    let field = fieldCache.get(fKey);
    let overlay = overlayCache.get(oKey);
    if (!field || !overlay) {
      if (capsuleShape(w, h, r)) {
        const baked = capsuleBake(h, r, bz, dark);
        if (!field && baked.field) field = sliceCanvas(baked.field, w, h, 0, 0);
        if (!overlay && baked.overlay) overlay = sliceCanvas(baked.overlay, w, h, 2, 2);
      } else {
        const rendered = renderCanvases(w, h, r, bz, dark);
        if (!field && rendered.field) field = rendered.field.toDataURL("image/png");
        if (!overlay && rendered.overlay) overlay = rendered.overlay.toDataURL("image/png");
      }
      if (field) {
        if (fieldCache.size > 90) fieldCache.delete(fieldCache.keys().next().value);
        fieldCache.set(fKey, field);
      }
      if (overlay) {
        if (overlayCache.size > 90) overlayCache.delete(overlayCache.keys().next().value);
        overlayCache.set(oKey, overlay);
      }
    }
    return { field: field || "", overlay: overlay || "", clip: squircleOutline(w, h, r).polygon };
  }

  let defsHost = null;
  const filterMap = new Map();
  function ensureHost() {
    if (defsHost) return defsHost;
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    svg.setAttribute("aria-hidden", "true");
    svg.style.cssText = "position:fixed;width:0;height:0;overflow:hidden;pointer-events:none;";
    document.body.appendChild(svg);
    defsHost = svg;
    return svg;
  }

  function createSvgEl(tag, attrs, children) {
    const el = document.createElementNS("http://www.w3.org/2000/svg", tag);
    if (attrs) {
      for (const [k, v] of Object.entries(attrs)) {
        if (v != null) el.setAttribute(k, String(v));
      }
    }
    if (Array.isArray(children)) {
      for (const child of children) {
        if (child) el.appendChild(child);
      }
    }
    return el;
  }

  function acquireFilter(id, nodes) {
    if (filterMap.has(id)) return;
    if (filterMap.size > 160) {
      const oldestKey = filterMap.keys().next().value;
      const oldEl = filterMap.get(oldestKey);
      if (oldEl) oldEl.remove();
      filterMap.delete(oldestKey);
    }
    const f = createSvgEl("filter", {
      id,
      "color-interpolation-filters": "sRGB",
      x: "-20%",
      y: "-20%",
      width: "140%",
      height: "140%"
    }, nodes);
    ensureHost().appendChild(f);
    filterMap.set(id, f);
  }

  function buildFilterNodes({ w, h, field, material, appearance, refraction, dispersion, frostAmount }) {
    const dark = appearance === "dark";
    const spec = material === "regular" ? (dark ? MATERIALS.regular.dark : MATERIALS.regular.light) : null;
    const nodes = [
      createSvgEl("feImage", { href: field, x: 0, y: 0, width: w, height: h, preserveAspectRatio: "none", result: "field" })
    ];
    let base = "SourceGraphic";
    if (spec) {
      const fBlur = Math.max(0.5, frostAmount != null ? frostAmount : MATERIALS.regular.blur);
      nodes.push(
        createSvgEl("feGaussianBlur", { in: "SourceGraphic", stdDeviation: fBlur.toFixed(2), result: "frost" }),
        createSvgEl("feGaussianBlur", { in: "SourceGraphic", stdDeviation: spec.fillSigma, result: "fill" }),
        createSvgEl("feBlend", { in: "frost", in2: "fill", mode: dark ? "darken" : "lighten", result: "blend" }),
        createSvgEl("feComposite", { in: "blend", in2: "frost", operator: "arithmetic", k2: spec.fillOpacity, k3: 1 - spec.fillOpacity, result: "mix" })
      );
      base = "mix";
    }
    if (dispersion > 0 && refraction > 0) {
      const s = refraction * 2;
      nodes.push(
        createSvgEl("feDisplacementMap", { in: base, in2: "field", scale: (s * (1 + dispersion)).toFixed(2), xChannelSelector: "R", yChannelSelector: "G", result: "dr" }),
        createSvgEl("feDisplacementMap", { in: base, in2: "field", scale: s.toFixed(2), xChannelSelector: "R", yChannelSelector: "G", result: "dg" }),
        createSvgEl("feDisplacementMap", { in: base, in2: "field", scale: (s * (1 - dispersion)).toFixed(2), xChannelSelector: "R", yChannelSelector: "G", result: "db" }),
        createSvgEl("feColorMatrix", { in: "dr", type: "matrix", values: "1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 1 0", result: "r" }),
        createSvgEl("feColorMatrix", { in: "dg", type: "matrix", values: "0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 1 0", result: "g" }),
        createSvgEl("feColorMatrix", { in: "db", type: "matrix", values: "0 0 0 0 0 0 0 0 0 0 0 0 1 0 0 0 0 0 1 0", result: "b" }),
        createSvgEl("feBlend", { in: "r", in2: "g", mode: "screen", result: "rg" }),
        createSvgEl("feBlend", { in: "rg", in2: "b", mode: "screen", result: "refracted" })
      );
    } else {
      nodes.push(
        createSvgEl("feDisplacementMap", { in: base, in2: "field", scale: (refraction * 2).toFixed(2), xChannelSelector: "R", yChannelSelector: "G", result: "refracted" })
      );
    }
    const table = toneTable(material, appearance);
    nodes.push(
      createSvgEl("feComponentTransfer", { in: "refracted", result: "tone" }, [
        createSvgEl("feFuncR", { type: "table", tableValues: table }),
        createSvgEl("feFuncG", { type: "table", tableValues: table }),
        createSvgEl("feFuncB", { type: "table", tableValues: table })
      ])
    );
    let color = "tone";
    if (material === "regular") {
      nodes.push(createSvgEl("feColorMatrix", { in: "tone", type: "saturate", values: spec.tone[3], result: "color" }));
      color = "color";
    }
    nodes.push(createSvgEl("feComposite", { in: color, in2: "field", operator: "in" }));
    return nodes;
  }

  /* ==========================================================================
     CUSTOMIZABLE LIQUID GLASS & FROSTED GLASS FOR CLOCK / TEXT DIGITS
     Uses optical bevel normal map (feGaussianBlur + feSpecularLighting) +
     feDisplacementMap refraction + frost grain, clipped strictly to glyphs.
     ========================================================================== */
  function getDigitFilterId({ mode, refraction, frost, rim, dispersion, tone }) {
    const isFrost = mode === "frost";
    const r = Math.round(refraction ?? 22);
    const f = Math.round((frost ?? 4.5) * 10);
    const rm = Math.round((rim ?? 0.72) * 100);
    const dp = Math.round((dispersion ?? 0.16) * 100);
    const dk = tone === "dark" ? "d" : "l";
    const id = `dlg_${isFrost ? "f" : "c"}_r${r}_b${f}_m${rm}_p${dp}_${dk}`;
    if (filterMap.has(id)) return id;

    const bevelSigma = isFrost ? Math.max(1.2, (frost || 4.5) * 0.45) : Math.max(1.6, 1.4 + r * 0.08);
    const specConst = (0.45 + (rim ?? 0.72) * 1.35).toFixed(2);
    const specExp = isFrost ? 14 : 26;
    const dispScale = (isFrost ? Math.max(1, r * 0.18) : Math.max(1.5, r * 0.34)).toFixed(2);
    const turbFreq = isFrost ? "0.085" : "0.022";
    const lightCol = tone === "dark" ? "#cbd5e1" : "#ffffff";

    const nodes = [
      // Soft heightfield from glyph alpha for 3D optical bevel + specular rim
      createSvgEl("feGaussianBlur", { in: "SourceAlpha", stdDeviation: bevelSigma.toFixed(2), result: "heightMap" }),
      createSvgEl("feSpecularLighting", {
        in: "heightMap",
        surfaceScale: (isFrost ? 2.4 : 4.2).toFixed(1),
        specularConstant: specConst,
        specularExponent: specExp,
        "lighting-color": lightCol,
        result: "specTop"
      }, [
        createSvgEl("fePointLight", { x: -80, y: -120, z: 140 })
      ]),
      createSvgEl("feComposite", { in: "specTop", in2: "SourceAlpha", operator: "in", result: "specClipped" }),
      // Subtle optical refraction / frost crystal distortion clipped to glyph
      createSvgEl("feTurbulence", { type: "fractalNoise", baseFrequency: turbFreq, numOctaves: isFrost ? 3 : 2, seed: 7, result: "noise" }),
      createSvgEl("feDisplacementMap", { in: "SourceGraphic", in2: "noise", scale: dispScale, xChannelSelector: "R", yChannelSelector: "G", result: "bodyDisp" }),
      createSvgEl("feComposite", { in: "bodyDisp", in2: "SourceAlpha", operator: "in", result: "bodyClipped" }),
      // Combine glass body with top-left specular rim highlight
      createSvgEl("feBlend", { in: "bodyClipped", in2: "specClipped", mode: "screen", result: "glassLit" }),
      createSvgEl("feComposite", { in: "glassLit", in2: "SourceAlpha", operator: "in", result: "finalGlyph" }),
      // Soft ambient drop shadow beneath the glass digits
      createSvgEl("feDropShadow", { in: "finalGlyph", dx: 0, dy: 3, stdDeviation: isFrost ? 4 : 5, "flood-color": "#000000", "flood-opacity": "0.42" })
    ];
    acquireFilter(id, nodes);
    return id;
  }

  function hexToRgba(hex, alpha) {
    const clean = (hex || "#ffffff").replace("#", "");
    const parsed = parseInt(clean.length === 3 ? clean.split("").map((c) => c + c).join("") : clean, 16);
    const n = Number.isNaN(parsed) ? 0xffffff : parsed;
    const r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
    return `rgba(${r}, ${g}, ${b}, ${alpha})`;
  }

  function clear(el) {
    el.querySelectorAll(":scope > .lg-layer").forEach((n) => n.remove());
    el.classList.remove("lg-active");
    el.style.clipPath = "";
  }

  function apply(el, opts) {
    const {
      material,
      appearance = "dark",
      radiusPx = 20,
      refraction = 24,
      dispersion = 0.16,
      frostAmount = 4.5,
      tintColor = "#ffffff",
      tintOpacity = 0.06
    } = opts;

    if (!material || material === "none") {
      clear(el);
      return;
    }

    const w = Math.round(el.offsetWidth);
    const h = Math.round(el.offsetHeight);
    if (w < 8 || h < 8) return;

    const mappedMat = material === "frost" ? "regular" : "clear";
    const dark = appearance === "dark";
    const r = Math.min(Math.round(radiusPx), Math.floor(Math.min(w, h) / 2));
    const bz = Math.round(Math.min(28, Math.min(w, h) / 2));

    let lens = el.querySelector(":scope > .lg-lens");
    let rim = el.querySelector(":scope > .lg-rim");
    let veil = el.querySelector(":scope > .lg-veil");

    if (!lens) {
      lens = document.createElement("span");
      lens.className = "lg-layer lg-lens";
      lens.setAttribute("aria-hidden", "true");
      lens.style.cssText = "position:absolute;inset:0;z-index:-1;border-radius:inherit;pointer-events:none;";
      el.prepend(lens);
    }
    if (!rim) {
      rim = document.createElement("span");
      rim.className = "lg-layer lg-rim";
      rim.setAttribute("aria-hidden", "true");
      rim.style.cssText = "position:absolute;inset:-2px;z-index:-1;pointer-events:none;background-size:100% 100%;background-repeat:no-repeat;";
      lens.after(rim);
    }
    if (!veil) {
      veil = document.createElement("span");
      veil.className = "lg-layer lg-veil";
      veil.setAttribute("aria-hidden", "true");
      veil.style.cssText = "position:absolute;inset:0;z-index:-1;border-radius:inherit;pointer-events:none;";
      rim.after(veil);
    }

    const { field, overlay, clip } = getMaps(w, h, r, bz, dark);
    const canRefract = ENGINE === "chromium" && field !== "";
    if (canRefract) {
      const fKey = Math.round(frostAmount * 10);
      const fid = `lg_${w}x${h}_r${r}_b${bz}_f${Math.round(refraction)}_${dark ? "d" : "l"}_${mappedMat === "regular" ? "R" + fKey : "C"}_p${Math.round(dispersion * 100)}`;
      acquireFilter(fid, buildFilterNodes({
        w, h, field, material: mappedMat, appearance, refraction, dispersion, frostAmount
      }));
      const bd = `url(#${fid}) blur(0.6px)`;
      lens.style.backdropFilter = bd;
      lens.style.webkitBackdropFilter = bd;
      lens.style.clipPath = clip;
    } else {
      const bd = mappedMat === "regular"
        ? `blur(${Math.max(4, frostAmount * 2).toFixed(1)}px) saturate(1.3) brightness(${dark ? 0.92 : 1.05})`
        : `blur(12px) saturate(1.25) brightness(${dark ? 0.94 : 1.06})`;
      lens.style.backdropFilter = bd;
      lens.style.webkitBackdropFilter = bd;
      lens.style.clipPath = clip;
    }

    rim.style.backgroundImage = overlay ? `url(${overlay})` : "none";
    veil.style.clipPath = clip;
    veil.style.backgroundColor = tintOpacity > 0
      ? hexToRgba(tintColor, tintOpacity)
      : (mappedMat === "clear" && dark ? "rgba(8, 8, 10, 0.08)" : "transparent");
    el.classList.add("lg-active");
  }

  return { apply, clear, hexToRgba, getDigitFilterId, ENGINE };
})();
