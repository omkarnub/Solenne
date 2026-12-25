/* ============================================================================
   Solenne Face Maker — Modular Text & Clock Effects + Layouts Engine
   Includes customizable Liquid Glass, Frosted Glass, Outline (Hollow/Filled),
   Gradient, Neon, Chrome, 3D Extrude, Emboss, Long Shadow, and Curved Text.
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.Effects = (() => {
  const DAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
  const DAYS_SHORT = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
  const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
  const MONTHS_SHORT = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
  const ONES = ["ZERO", "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT", "NINE", "TEN",
    "ELEVEN", "TWELVE", "THIRTEEN", "FOURTEEN", "FIFTEEN", "SIXTEEN", "SEVENTEEN", "EIGHTEEN", "NINETEEN"];
  const TENS = ["", "", "TWENTY", "THIRTY", "FORTY", "FIFTY"];

  function hexToRgba(hex, a) { return SFM.Glass.hexToRgba(hex, a); }

  function resolveFont(fontId, variantId, customFonts) {
    if (customFonts && customFonts.length) {
      const cf = customFonts.find((f) => f.id === fontId);
      if (cf) return { family: `'${cf.name}', sans-serif`, weight: 400, style: "normal", special: null };
    }
    const LEGACY_FONT_MAP = {
      sf_pro: "inter",
      new_york: "newsreader",
      google_sans: "outfit"
    };
    const canonicalId = LEGACY_FONT_MAP[fontId] || fontId;
    const font = SFM.BUILTIN_FONTS.find((f) => f.id === canonicalId) || SFM.BUILTIN_FONTS[5] || SFM.BUILTIN_FONTS[0];
    const variant = (font.variants || []).find((v) => v.id === variantId) || (font.variants && font.variants[0]) || { weight: 400, style: "normal" };
    return {
      family: variant.familyOverride || font.family,
      weight: variant.weight || 400,
      style: variant.style || "normal",
      special: font.special || null
    };
  }

  function numberToWords(n) {
    if (n < 20) return ONES[n];
    const t = Math.floor(n / 10), o = n % 10;
    return o ? `${TENS[t]} ${ONES[o]}` : TENS[t];
  }

  function formatDate(formatId, dateObj, uppercase) {
    const d = dateObj || new Date();
    const dow = DAYS[d.getDay()], dowS = DAYS_SHORT[d.getDay()];
    const mon = MONTHS[d.getMonth()], monS = MONTHS_SHORT[d.getMonth()];
    const day = d.getDate(), day2 = String(day).padStart(2, "0");
    const m2 = String(d.getMonth() + 1).padStart(2, "0");
    const yr = d.getFullYear();
    let out = `${dowS}, ${monS} ${day}`;
    switch (formatId) {
      case "EEEE_MMMM_d": out = `${dow}, ${mon} ${day}`; break;
      case "EEE_d_MMM": out = `${dowS} ${day} ${monS}`; break;
      case "dd_MMM_yyyy": out = `${day2} ${monS} ${yr}`; break;
      case "MM_dd_yyyy": out = `${m2}/${day2}/${yr}`; break;
      case "yyyy_MM_dd": out = `${yr}.${m2}.${day2}`; break;
      case "d_MMMM": out = `${day} ${mon}`; break;
      default: out = `${dowS}, ${monS} ${day}`;
    }
    return uppercase ? out.toUpperCase() : out;
  }

  function interpolateTokens(str, dateObj) {
    const d = dateObj || new Date();
    const hh = String(d.getHours()).padStart(2, "0");
    const mm = String(d.getMinutes()).padStart(2, "0");
    return String(str || "")
      .replace(/\{day\}/gi, DAYS[d.getDay()])
      .replace(/\{dayShort\}/gi, DAYS_SHORT[d.getDay()])
      .replace(/\{date\}/gi, String(d.getDate()))
      .replace(/\{month\}/gi, MONTHS[d.getMonth()])
      .replace(/\{monthShort\}/gi, MONTHS_SHORT[d.getMonth()])
      .replace(/\{year\}/gi, String(d.getFullYear()))
      .replace(/\{time\}/gi, `${hh}:${mm}`)
      .replace(/\{battery\}/gi, `${SFM.SAMPLE_DATA.battery.phone}%`)
      .replace(/\{temp\}/gi, SFM.SAMPLE_DATA.weather.temp)
      .replace(/\{city\}/gi, SFM.SAMPLE_DATA.weather.city);
  }

  /* Apply a one-click digit finish preset while preserving customizability */
  function applyFinishPreset(fx, finishId) {
    fx.chromeEnabled = false;
    fx.liquidGlassEnabled = false;
    fx.frostedGlassEnabled = false;
    fx.neonEnabled = false;
    fx.outlineHollow = false;

    if (finishId === "clean") {
      fx.fillType = "solid";
      fx.strokeEnabled = false;
    } else if (finishId === "outline") {
      fx.fillType = "solid";
      fx.strokeEnabled = true;
      fx.outlineHollow = true;
      fx.strokeWidth = fx.strokeWidth || 0.55;
      fx.strokeColor = fx.fillColor || "#ffffff";
    } else if (finishId === "gradient") {
      fx.fillType = "gradient";
      fx.strokeEnabled = false;
    } else if (finishId === "liquid") {
      fx.liquidGlassEnabled = true;
      fx.strokeEnabled = false;
    } else if (finishId === "frost") {
      fx.frostedGlassEnabled = true;
      fx.strokeEnabled = false;
    } else if (finishId === "neon") {
      fx.neonEnabled = true;
      fx.strokeEnabled = true;
      fx.outlineHollow = true;
      fx.strokeWidth = 0.5;
      fx.strokeColor = fx.neonColor || "#38bdf8";
    } else if (finishId === "chrome") {
      fx.chromeEnabled = true;
      fx.strokeEnabled = false;
    }
  }

  function detectActiveFinish(fx) {
    if (fx.liquidGlassEnabled) return "liquid";
    if (fx.frostedGlassEnabled) return "frost";
    if (fx.chromeEnabled) return "chrome";
    if (fx.neonEnabled) return "neon";
    if (fx.strokeEnabled && fx.outlineHollow) return "outline";
    if (fx.fillType === "gradient") return "gradient";
    return "clean";
  }

  /* Compute letter-only CSS style object from effects config & unit size uPx */
  function buildTextEffectStyles(fx, uPx) {
    const u = Math.max(1, uPx || 3.9);
    const shadows = [];
    const filters = [];
    const css = {};

    const tintCol = fx.glassTintColor || "#ffffff";
    const tintOp = fx.glassTintOpacity != null ? fx.glassTintOpacity : 0.22;
    const rimOp = fx.glassRim != null ? fx.glassRim : 0.72;
    const isDarkGlass = fx.glassTone === "dark";

    if (fx.chromeEnabled) {
      css.backgroundImage = "linear-gradient(180deg, #ffffff 0%, #c8d2de 38%, #525d6d 52%, #e6edf5 74%, #9aa6b8 100%)";
      css.webkitBackgroundClip = "text";
      css.backgroundClip = "text";
      css.color = "transparent";
      css.webkitTextStroke = `${(0.18 * u).toFixed(2)}px rgba(255,255,255,0.45)`;
    } else if (fx.liquidGlassEnabled) {
      const topHi = isDarkGlass ? hexToRgba(tintCol, Math.min(1, 0.52 + tintOp * 0.6)) : hexToRgba(tintCol, Math.min(1, 0.78 + tintOp * 0.4));
      const midClear = isDarkGlass ? "rgba(18, 22, 32, 0.28)" : hexToRgba(tintCol, Math.max(0.08, tintOp * 0.55));
      const botRefl = hexToRgba(tintCol, Math.min(1, 0.58 + tintOp * 0.5));
      css.backgroundImage = `linear-gradient(162deg, ${topHi} 0%, ${midClear} 44%, ${hexToRgba(tintCol, 0.14)} 60%, ${botRefl} 100%)`;
      css.webkitBackgroundClip = "text";
      css.backgroundClip = "text";
      css.color = "transparent";
      css.webkitTextStroke = `${(0.32 * u).toFixed(2)}px ${hexToRgba("#ffffff", rimOp)}`;
      const fid = SFM.Glass.getDigitFilterId({
        mode: "liquid",
        refraction: fx.glassRefraction,
        frost: fx.glassFrost,
        rim: fx.glassRim,
        dispersion: fx.glassDispersion,
        tone: fx.glassTone
      });
      filters.push(`url(#${fid})`);
    } else if (fx.frostedGlassEnabled) {
      const topFrost = isDarkGlass ? hexToRgba(tintCol, Math.min(1, 0.42 + tintOp * 0.55)) : hexToRgba(tintCol, Math.min(1, 0.76 + tintOp * 0.35));
      const botFrost = isDarkGlass ? "rgba(24, 28, 38, 0.46)" : hexToRgba(tintCol, Math.min(1, 0.36 + tintOp * 0.5));
      css.backgroundImage = `linear-gradient(180deg, ${topFrost} 0%, ${botFrost} 100%)`;
      css.webkitBackgroundClip = "text";
      css.backgroundClip = "text";
      css.color = "transparent";
      css.webkitTextStroke = `${(0.26 * u).toFixed(2)}px ${hexToRgba("#ffffff", rimOp * 0.82)}`;
      const fid = SFM.Glass.getDigitFilterId({
        mode: "frost",
        refraction: fx.glassRefraction,
        frost: fx.glassFrost,
        rim: fx.glassRim,
        dispersion: fx.glassDispersion,
        tone: fx.glassTone
      });
      filters.push(`url(#${fid})`);
    } else if (fx.fillType === "gradient") {
      css.backgroundImage = `linear-gradient(${fx.gradAngle}deg, ${fx.gradStart}, ${fx.gradEnd})`;
      css.webkitBackgroundClip = "text";
      css.backgroundClip = "text";
      css.color = "transparent";
    } else {
      css.backgroundImage = "none";
      css.webkitBackgroundClip = "";
      css.backgroundClip = "";
      css.color = fx.outlineHollow ? "transparent" : (fx.fillColor || "#ffffff");
    }

    /* Stroke / Outline */
    if (fx.strokeEnabled) {
      css.webkitTextStroke = `${(fx.strokeWidth * u).toFixed(2)}px ${fx.strokeColor}`;
      css.paintOrder = "stroke fill";
      if (fx.outlineHollow) {
        css.color = "transparent";
        css.backgroundImage = "none";
      }
    } else if (!fx.chromeEnabled && !fx.liquidGlassEnabled && !fx.frostedGlassEnabled) {
      css.webkitTextStroke = "0px transparent";
    }

    /* Stackable Shadows */
    if (Array.isArray(fx.shadows)) {
      for (const s of fx.shadows) {
        if (!s || !s.enabled) continue;
        shadows.push(`${(s.x * u).toFixed(2)}px ${(s.y * u).toFixed(2)}px ${(s.blur * u).toFixed(2)}px ${hexToRgba(s.color, s.opacity)}`);
      }
    }

    /* Soft Glow */
    if (fx.glowEnabled) {
      const g = fx.glowIntensity * u;
      shadows.push(`0 0 ${g.toFixed(1)}px ${fx.glowColor}`);
      shadows.push(`0 0 ${(g * 2.2).toFixed(1)}px ${hexToRgba(fx.glowColor, 0.45)}`);
    }

    /* Neon */
    if (fx.neonEnabled) {
      const n = fx.neonIntensity * u;
      filters.push(`drop-shadow(0 0 ${(n * 0.5).toFixed(1)}px ${fx.neonColor})`);
      filters.push(`drop-shadow(0 0 ${(n * 1.6).toFixed(1)}px ${fx.neonColor})`);
    }

    /* 3D Extrude */
    if (fx.extrudeEnabled && fx.extrudeDepth > 0) {
      const steps = Math.max(2, Math.min(14, Math.round(fx.extrudeDepth * 4)));
      const rad = (fx.extrudeAngle * Math.PI) / 180;
      const dx = Math.cos(rad), dy = Math.sin(rad);
      const maxPx = fx.extrudeDepth * u;
      for (let i = 1; i <= steps; i++) {
        const d = (maxPx * i) / steps;
        shadows.push(`${(dx * d).toFixed(2)}px ${(dy * d).toFixed(2)}px 0px ${fx.extrudeColor}`);
      }
    }

    /* Emboss */
    if (fx.embossEnabled) {
      const s = Math.max(0.1, fx.embossStrength) * u * 0.45;
      shadows.push(`${(-s).toFixed(2)}px ${(-s).toFixed(2)}px ${(s * 0.6).toFixed(2)}px rgba(255,255,255,0.55)`);
      shadows.push(`${s.toFixed(2)}px ${s.toFixed(2)}px ${(s * 0.8).toFixed(2)}px rgba(0,0,0,0.65)`);
    }

    /* Long Shadow */
    if (fx.longShadowEnabled && fx.longShadowLength > 0) {
      const steps = Math.max(6, Math.min(28, Math.round(fx.longShadowLength * 4)));
      const rad = (fx.longShadowAngle * Math.PI) / 180;
      const dx = Math.cos(rad), dy = Math.sin(rad);
      const maxPx = fx.longShadowLength * u;
      const col = hexToRgba(fx.longShadowColor, fx.longShadowOpacity);
      for (let i = 1; i <= steps; i++) {
        const d = (maxPx * i) / steps;
        shadows.push(`${(dx * d).toFixed(2)}px ${(dy * d).toFixed(2)}px 0px ${col}`);
      }
    }

    /* Blur */
    if (fx.blurEnabled && fx.blurAmount > 0) {
      filters.push(`blur(${(fx.blurAmount * u).toFixed(2)}px)`);
    }

    const usesClipText = css.color === "transparent" && css.backgroundImage && css.backgroundImage !== "none";
    if (usesClipText) {
      if (Array.isArray(fx.shadows) && !fx.liquidGlassEnabled && !fx.frostedGlassEnabled) {
        for (const s of fx.shadows) {
          if (!s || !s.enabled) continue;
          filters.push(`drop-shadow(${(s.x * u).toFixed(1)}px ${(s.y * u).toFixed(1)}px ${(s.blur * u * 0.6).toFixed(1)}px ${hexToRgba(s.color, s.opacity)})`);
        }
      }
      if (fx.glowEnabled) {
        filters.push(`drop-shadow(0 0 ${(fx.glowIntensity * u).toFixed(1)}px ${fx.glowColor})`);
      }
      css.textShadow = "none";
    } else {
      css.textShadow = shadows.length ? shadows.join(", ") : "none";
    }

    css.filter = filters.length ? filters.join(" ") : "none";
    return css;
  }

  function applyStyleObj(el, styleObj) {
    for (const [k, v] of Object.entries(styleObj)) el.style[k] = v;
  }

  function applyReadabilityBacking(container, fx, uPx) {
    const u = Math.max(1, uPx || 3.9);
    if (fx.backingEnabled) {
      container.style.backgroundColor = hexToRgba(fx.backingColor, fx.backingOpacity);
      container.style.backdropFilter = fx.backingBlur > 0 ? `blur(${(fx.backingBlur * u).toFixed(1)}px)` : "none";
      container.style.webkitBackdropFilter = container.style.backdropFilter;
      container.style.padding = `${(fx.backingPadY * u).toFixed(1)}px ${(fx.backingPadX * u).toFixed(1)}px`;
      container.style.borderRadius = `${(fx.backingRadius * u).toFixed(1)}px`;
    } else {
      container.style.backgroundColor = "transparent";
      container.style.backdropFilter = "none";
      container.style.webkitBackdropFilter = "none";
      container.style.padding = "0";
      container.style.borderRadius = "0";
    }
  }

  function escapeHtml(s) {
    return String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  }

  function renderCurvedTextSVG(text, fontSpec, fontSizePx, fx, uPx, uid) {
    const curve = fx.curveRadius || 0;
    const width = Math.max(200, fontSizePx * Math.max(4, text.length * 0.72));
    const height = Math.max(fontSizePx * 2.4, Math.abs(curve) * 2.2 + fontSizePx * 1.4);
    const midY = height / 2 + (curve > 0 ? fontSizePx * 0.35 : -fontSizePx * 0.15);
    const ctrlY = midY - curve * 1.8;
    const pathId = `curve_${uid}`;
    const gradId = `grad_${uid}`;
    let fillAttr = fx.outlineHollow ? "none" : (fx.fillColor || "#ffffff");
    let defs = "";
    if (fx.chromeEnabled) {
      defs += `<linearGradient id="${gradId}" x1="0%" y1="0%" x2="0%" y2="100%">
        <stop offset="0%" stop-color="#ffffff"/><stop offset="38%" stop-color="#c8d2de"/>
        <stop offset="52%" stop-color="#525d6d"/><stop offset="74%" stop-color="#e6edf5"/>
        <stop offset="100%" stop-color="#9aa6b8"/>
      </linearGradient>`;
      fillAttr = `url(#${gradId})`;
    } else if (fx.fillType === "gradient") {
      defs += `<linearGradient id="${gradId}" gradientTransform="rotate(${fx.gradAngle || 180})">
        <stop offset="0%" stop-color="${fx.gradStart}"/><stop offset="100%" stop-color="${fx.gradEnd}"/>
      </linearGradient>`;
      fillAttr = `url(#${gradId})`;
    }
    const strokeAttr = fx.strokeEnabled
      ? `stroke="${fx.strokeColor}" stroke-width="${(fx.strokeWidth * uPx).toFixed(2)}" paint-order="stroke fill"`
      : "";
    return `<svg class="curved-text-svg" viewBox="0 0 ${width.toFixed(0)} ${height.toFixed(0)}" style="width:100%;height:100%;overflow:visible;">
      <defs>
        ${defs}
        <path id="${pathId}" d="M 16 ${midY.toFixed(1)} Q ${(width / 2).toFixed(1)} ${ctrlY.toFixed(1)} ${(width - 16).toFixed(1)} ${midY.toFixed(1)}" fill="none"/>
      </defs>
      <text font-family="${fontSpec.family.replace(/"/g, "'")}" font-weight="${fontSpec.weight}" font-style="${fontSpec.style}"
        font-size="${fontSizePx.toFixed(1)}" fill="${fillAttr}" ${strokeAttr} text-anchor="middle">
        <textPath href="#${pathId}" startOffset="50%">${escapeHtml(text)}</textPath>
      </text>
    </svg>`;
  }

  function renderSpecialClockSVG(kind, timeStr, fontSizePx, fx, uPx, uid) {
    const color = fx.fillColor || "#ffffff";
    const w = Math.max(180, fontSizePx * Math.max(3.2, timeStr.length * 0.68));
    const h = fontSizePx * 1.25;
    const maskId = `st_${uid}`;
    if (kind === "stencil") {
      return `<svg viewBox="0 0 ${w.toFixed(0)} ${h.toFixed(0)}" style="width:100%;height:100%;overflow:visible;">
        <defs>
          <mask id="${maskId}">
            <rect width="100%" height="100%" fill="#fff"/>
            <rect x="0" y="${(h * 0.46).toFixed(1)}" width="100%" height="${Math.max(2, h * 0.065).toFixed(1)}" fill="#000"/>
          </mask>
        </defs>
        <text x="50%" y="54%" dominant-baseline="middle" text-anchor="middle" mask="url(#${maskId})"
          font-family="'Outfit', sans-serif" font-weight="900" font-size="${fontSizePx.toFixed(1)}"
          letter-spacing="0.04em" fill="${color}">${escapeHtml(timeStr)}</text>
      </svg>`;
    }
    if (kind === "rails") {
      return `<svg viewBox="0 0 ${w.toFixed(0)} ${h.toFixed(0)}" style="width:100%;height:100%;overflow:visible;">
        <text x="50%" y="54%" dominant-baseline="middle" text-anchor="middle"
          font-family="'Outfit', sans-serif" font-weight="800" font-size="${fontSizePx.toFixed(1)}"
          letter-spacing="0.06em" fill="none" stroke="${color}" stroke-width="${Math.max(1.5, uPx * 0.55).toFixed(2)}">${escapeHtml(timeStr)}</text>
        <text x="50%" y="54%" dominant-baseline="middle" text-anchor="middle"
          font-family="'Outfit', sans-serif" font-weight="800" font-size="${fontSizePx.toFixed(1)}"
          letter-spacing="0.06em" fill="none" stroke="rgba(0,0,0,0.65)" stroke-width="${Math.max(0.8, uPx * 0.22).toFixed(2)}">${escapeHtml(timeStr)}</text>
      </svg>`;
    }
    return "";
  }

  function partSpan(text, partCfg, extraClass) {
    const p = partCfg || {};
    const styles = [];
    if (p.enabled) {
      if (p.color) {
        styles.push(`color:${p.color}`, `-webkit-background-clip:initial`, `background-clip:initial`, `background-image:none`);
      }
      if (p.opacity != null && p.opacity !== 1) styles.push(`opacity:${p.opacity}`);
      if (p.scale && p.scale !== 1) styles.push(`font-size:${(p.scale * 100).toFixed(1)}%`);
      if (p.weight && p.weight > 0) styles.push(`font-weight:${p.weight}`);
      if (p.offsetY) styles.push(`transform:translateY(${p.offsetY}em)`);
    }
    return `<span class="clk-part ${extraClass || ""}" style="${styles.join(";")}">${escapeHtml(text)}</span>`;
  }

  function renderClockInto(innerEl, layer, dateObj, uPx, customFonts) {
    const d = dateObj || new Date();
    const rawH = d.getHours();
    const hVal = layer.hour24 ? rawH : (rawH % 12 || 12);
    const hStr = layer.leadingZero ? String(hVal).padStart(2, "0") : String(hVal);
    const mStr = String(d.getMinutes()).padStart(2, "0");
    const sStr = String(d.getSeconds()).padStart(2, "0");
    const colonObj = SFM.COLON_STYLES.find((c) => c.id === layer.colonStyle) || SFM.COLON_STYLES[0];
    const colonChar = colonObj.char;
    const blinkOff = layer.colonBlink && (d.getSeconds() % 2 === 1);

    const fontSpec = resolveFont(layer.fontId, layer.fontVariant, customFonts);
    const fontSizePx = layer.fontSize * uPx;
    const fx = layer.effects || SFM.defaultEffects();
    const textCss = buildTextEffectStyles(fx, uPx);

    applyReadabilityBacking(innerEl, fx, uPx);

    innerEl.style.fontFamily = fontSpec.family;
    innerEl.style.fontWeight = fontSpec.weight;
    innerEl.style.fontStyle = fontSpec.style;
    innerEl.style.fontSize = `${fontSizePx.toFixed(2)}px`;
    innerEl.style.letterSpacing = `${layer.letterSpacing}em`;
    innerEl.style.lineHeight = String(layer.lineHeight);
    innerEl.style.textAlign = layer.align || "center";
    innerEl.style.justifyContent = layer.align === "left" ? "flex-start" : (layer.align === "right" ? "flex-end" : "center");

    const plainTime = layer.showSeconds ? `${hStr}${colonChar}${mStr}${colonChar}${sStr}` : `${hStr}${colonChar}${mStr}`;

    if (fx.curvedEnabled && Math.abs(fx.curveRadius) > 0.5) {
      innerEl.style.filter = textCss.filter;
      innerEl.innerHTML = renderCurvedTextSVG(plainTime, fontSpec, fontSizePx, fx, uPx, layer.id);
      return;
    }

    if (fontSpec.special) {
      innerEl.style.filter = textCss.filter;
      innerEl.innerHTML = renderSpecialClockSVG(fontSpec.special, plainTime, fontSizePx, fx, uPx, layer.id);
      return;
    }

    const parts = layer.parts || {};
    const hHtml = partSpan(hStr, parts.hours, "clk-h");
    const mHtml = partSpan(mStr, parts.minutes, "clk-m");
    const cHtml = colonChar ? partSpan(colonChar, parts.colon, `clk-c ${blinkOff ? "clk-blink-off" : ""}`) : "";
    const sHtml = layer.showSeconds
      ? `${colonChar ? partSpan(colonChar, parts.colon, `clk-c ${blinkOff ? "clk-blink-off" : ""}`) : ""}${partSpan(sStr, parts.seconds, "clk-s")}`
      : "";

    let html = "";
    switch (layer.layout) {
      case "left":
        innerEl.style.justifyContent = "flex-start"; innerEl.style.textAlign = "left";
        html = `<div class="clk-text-run">${hHtml}${cHtml}${mHtml}${sHtml}</div>`;
        break;
      case "right":
        innerEl.style.justifyContent = "flex-end"; innerEl.style.textAlign = "right";
        html = `<div class="clk-text-run">${hHtml}${cHtml}${mHtml}${sHtml}</div>`;
        break;
      case "stacked_center":
        innerEl.style.justifyContent = "center"; innerEl.style.textAlign = "center";
        html = `<div class="clk-text-run clk-stacked" style="text-align:center"><div>${hHtml}</div><div>${mHtml}</div>${layer.showSeconds ? `<div style="font-size:40%;opacity:0.75">${sHtml}</div>` : ""}</div>`;
        break;
      case "stacked_left":
        innerEl.style.justifyContent = "flex-start";
        html = `<div class="clk-text-run clk-stacked" style="text-align:left"><div>${hHtml}</div><div>${mHtml}</div>${layer.showSeconds ? `<div style="font-size:40%;opacity:0.75">${sHtml}</div>` : ""}</div>`;
        break;
      case "stacked_offset":
        html = `<div class="clk-text-run clk-stacked clk-offset"><div style="text-align:left;padding-right:0.35em">${hHtml}</div><div style="text-align:right;padding-left:0.35em">${mHtml}</div></div>`;
        break;
      case "word_clock": {
        const hw = numberToWords(hVal);
        const mw = d.getMinutes() === 0 ? "O'CLOCK" : numberToWords(d.getMinutes());
        html = `<div class="clk-text-run clk-word" style="font-size:42%;line-height:1.1;text-align:${layer.align}"><div>${escapeHtml(hw)}</div><div style="opacity:0.68">${escapeHtml(mw)}</div></div>`;
        break;
      }
      case "inline_slim": {
        const dayStr = `${DAYS_SHORT[d.getDay()].toUpperCase()} ${d.getDate()}`;
        html = `<div class="clk-text-run" style="font-size:48%;letter-spacing:0.08em"><span style="opacity:0.65">${dayStr} · </span>${hHtml}${cHtml}${mHtml}${sHtml}</div>`;
        break;
      }
      case "analog_hybrid": {
        const hDeg = ((d.getHours() % 12) + d.getMinutes() / 60) * 30;
        const mDeg = d.getMinutes() * 6;
        const dialSize = Math.max(24, fontSizePx * 0.85);
        const strokeCol = fx.fillColor || "#ffffff";
        html = `<div class="clk-text-run clk-hybrid">
          <svg width="${dialSize.toFixed(0)}" height="${dialSize.toFixed(0)}" viewBox="0 0 40 40" style="flex-shrink:0;overflow:visible;">
            <circle cx="20" cy="20" r="18" fill="none" stroke="${strokeCol}" stroke-width="1.8" opacity="0.85"/>
            <line x1="20" y1="20" x2="20" y2="10" stroke="${strokeCol}" stroke-width="2" stroke-linecap="round" transform="rotate(${hDeg.toFixed(1)} 20 20)"/>
            <line x1="20" y1="20" x2="20" y2="6" stroke="${strokeCol}" stroke-width="1.4" stroke-linecap="round" opacity="0.85" transform="rotate(${mDeg.toFixed(1)} 20 20)"/>
            <circle cx="20" cy="20" r="1.6" fill="${strokeCol}"/>
          </svg>
          <span>${hHtml}${cHtml}${mHtml}${sHtml}</span>
        </div>`;
        break;
      }
      case "split_corners":
        html = `<div class="clk-text-run clk-split"><span>${hHtml}</span><span style="opacity:0.35">${cHtml}</span><span>${mHtml}</span></div>`;
        break;
      default:
        innerEl.style.justifyContent = "center"; innerEl.style.textAlign = "center";
        html = `<div class="clk-text-run">${hHtml}${cHtml}${mHtml}${sHtml}</div>`;
    }

    innerEl.innerHTML = html;
    const run = innerEl.querySelector(".clk-text-run");
    if (run) applyStyleObj(run, textCss);
  }

  function renderTextOrDateInto(innerEl, layer, dateObj, uPx, customFonts) {
    const fontSpec = resolveFont(layer.fontId, layer.fontVariant, customFonts);
    const fontSizePx = layer.fontSize * uPx;
    const fx = layer.effects || SFM.defaultEffects();
    const textCss = buildTextEffectStyles(fx, uPx);

    const rawText = layer.type === "date"
      ? formatDate(layer.format, dateObj, layer.uppercase)
      : (() => {
          const t = interpolateTokens(layer.content, dateObj);
          return layer.uppercase ? t.toUpperCase() : t;
        })();

    applyReadabilityBacking(innerEl, fx, uPx);

    innerEl.style.fontFamily = fontSpec.family;
    innerEl.style.fontWeight = fontSpec.weight;
    innerEl.style.fontStyle = fontSpec.style;
    innerEl.style.fontSize = `${fontSizePx.toFixed(2)}px`;
    innerEl.style.letterSpacing = `${layer.letterSpacing}em`;
    innerEl.style.lineHeight = String(layer.lineHeight);
    innerEl.style.textAlign = layer.align || "center";
    innerEl.style.justifyContent = layer.align === "left" ? "flex-start" : (layer.align === "right" ? "flex-end" : "center");

    if (fx.curvedEnabled && Math.abs(fx.curveRadius) > 0.5) {
      innerEl.style.filter = textCss.filter;
      innerEl.innerHTML = renderCurvedTextSVG(rawText, fontSpec, fontSizePx, fx, uPx, layer.id);
      return;
    }

    innerEl.innerHTML = `<div class="clk-text-run">${escapeHtml(rawText)}</div>`;
    const run = innerEl.querySelector(".clk-text-run");
    if (run) applyStyleObj(run, textCss);
  }

  return {
    resolveFont,
    formatDate,
    interpolateTokens,
    applyFinishPreset,
    detectActiveFinish,
    buildTextEffectStyles,
    renderClockInto,
    renderTextOrDateInto
  };
})();
