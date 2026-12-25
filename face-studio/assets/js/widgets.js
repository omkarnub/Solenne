/* ============================================================================
   Solenne Face Maker — 14 Minimal Lockscreen Widgets + Liquid Glass Integration
   Sample data is clearly marked as preview-only; preset.json stores only
   dataRequirements metadata.
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.Widgets = (() => {
  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  }

  function clampPct(v) {
    const n = Number(v);
    if (!Number.isFinite(n)) return 0;
    return Math.max(0, Math.min(100, n));
  }

  function safeColor(c, fallback = "#ffffff") {
    return SFM.Security ? SFM.Security.safeColor(c, fallback) : (
      typeof c === "string" && /^#(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i.test(c.trim()) ? c.trim() : fallback
    );
  }

  function safeNum(v, fallback = 0, min = -Infinity, max = Infinity) {
    const n = Number(v);
    if (!Number.isFinite(n)) return fallback;
    return Math.max(min, Math.min(max, n));
  }

  function cityTime(offsetMin) {
    const off = safeNum(offsetMin, 0, -840, 840);
    const now = new Date();
    const utc = now.getTime() + now.getTimezoneOffset() * 60000;
    const t = new Date(utc + off * 60000);
    return `${String(t.getHours()).padStart(2, "0")}:${String(t.getMinutes()).padStart(2, "0")}`;
  }

  let liveData = null;
  let strictMode = false;

  function setLiveData(data) {
    liveData = data && typeof data === "object" ? data : null;
  }

  function setStrictMode(enabled) {
    strictMode = Boolean(enabled);
  }

  function getDataBucket(key) {
    if (liveData && liveData[key] != null) return liveData[key];
    if (strictMode) return null;
    return SFM.SAMPLE_DATA ? SFM.SAMPLE_DATA[key] : null;
  }

  function emptyState(label) {
    return `<div class="w-row w-center"><span class="w-sub">${esc(label || "—")}</span></div>`;
  }

  function renderBody(layer, now) {
    const d = strictMode ? (liveData || {}) : (liveData ? Object.assign({}, SFM.SAMPLE_DATA, liveData) : SFM.SAMPLE_DATA);
    const v = layer.variant;
    const tc = safeColor(layer.textColor, "#ffffff");

    // In strict mode (phone), never fall back to sample data if a provider has no value.
    const needsKey = {
      weather: "weather",
      music: "music",
      now_playing_art: "music",
      calendar: "calendar",
      battery: "battery",
      pc_telemetry: "pcTelemetry",
      network: "network",
      notifications: "notifications",
      focus: "focus",
      world_clock: "worldClock",
      habits: "habits",
      quote: "quote",
      countdown: "countdown",
      sun: "sun",
      moon_phase: "moon",
      aqi: "aqi",
      todo: "todo",
      stopwatch: "stopwatch"
    }[layer.widgetType];
    if (strictMode && needsKey && !getDataBucket(needsKey)) {
      return emptyState("—");
    }

    switch (layer.widgetType) {
      case "weather": {
        const w = d.weather || {};
        const icon = esc(w.icon || "◐");
        const temp = esc(w.temp ?? "—");
        const cond = esc(w.cond ?? "—");
        const city = esc(w.city ?? "");
        const hi = esc(w.hi ?? "—");
        const lo = esc(w.lo ?? "—");
        const hum = esc(w.hum ?? "—");
        const wind = esc(w.wind ?? "—");
        if (v === "hourly" && Array.isArray(w.hourly) && w.hourly.length) {
          return `<div class="w-weather-card">
            <div class="w-weather-main">
              <span class="w-icon">${icon}</span>
              <span class="w-weather-temp">${temp}</span>
              <div class="w-weather-meta"><span class="w-title">${cond}</span>${city ? `<span class="w-sub">${city}</span>` : ""}</div>
            </div>
            <span class="w-sep"></span>
            <div class="w-hourly">${w.hourly.slice(0, 12).map((entry) => {
              const hr = Array.isArray(entry) ? entry[0] : "";
              const tp = Array.isArray(entry) ? entry[1] : "";
              return `<div class="w-hr"><span>${esc(hr)}</span><b>${esc(tp)}</b></div>`;
            }).join("")}</div>
          </div>`;
        }
        if (v === "telemetry" || v === "hourly") {
          return `<div class="w-weather-card">
            <div class="w-weather-main">
              <span class="w-icon">${icon}</span>
              <span class="w-weather-temp">${temp}</span>
              <div class="w-weather-meta">
                <span class="w-title">${cond}</span>
                <span class="w-sub">${city ? `${city} · ` : ""}H ${hi} L ${lo}</span>
              </div>
            </div>
            <span class="w-sep"></span>
            <div class="w-weather-stats">
              <div class="w-wstat"><span class="w-wstat-lbl">HUM</span><span class="w-wstat-val">${hum}</span></div>
              <div class="w-wstat"><span class="w-wstat-lbl">WIND</span><span class="w-wstat-val">${wind}</span></div>
              <div class="w-wstat"><span class="w-wstat-lbl">RANGE</span><span class="w-wstat-val">${hi}/${lo}</span></div>
            </div>
          </div>`;
        }
        if (v === "editorial") {
          return `<div class="w-col w-center"><span class="w-caps">${city ? `${city} · ` : ""}${cond}</span><span class="w-weather-temp">${temp} <span class="w-sub">(${hi}/${lo})</span></span></div>`;
        }
        return `<div class="w-row w-gap"><span class="w-icon">${icon}</span><span class="w-big">${temp}</span><span class="w-sep" style="height:1.2em"></span><span class="w-sub">${cond}</span></div>`;
      }

      case "music": {
        const m = d.music || {};
        const title = esc(m.title ?? "");
        const artist = esc(m.artist ?? "");
        const lyric = esc(m.lyric ?? "");
        const elapsed = esc(m.elapsed ?? "");
        const pct = clampPct(m.pct);
        if (v === "vinyl") {
          return `<div class="w-row w-between">
            <div class="w-row w-gap"><span class="w-vinyl"></span><div class="w-col"><b class="w-title">${title}</b><span class="w-sub">${artist}</span></div></div>
            <span class="w-play">❚❚</span>
          </div>`;
        }
        if (v === "lyrics") {
          return `<div class="w-col w-full"><span class="w-sub w-caps">${title} · ${artist}</span><span class="w-italic">“${lyric}”</span></div>`;
        }
        if (v === "waveform") {
          return `<div class="w-row w-between">
            <div class="w-col"><b class="w-title">${title}</b><span class="w-sub">${artist}</span></div>
            <div class="w-wave">${[35, 78, 52, 94, 62, 84, 42, 70].map((h) => `<i style="height:${h}%"></i>`).join("")}</div>
          </div>`;
        }
        return `<div class="w-col w-full">
          <div class="w-row w-between"><b class="w-title">${title} <span class="w-sub">· ${artist}</span></b><span class="w-mono">${elapsed}</span></div>
          <div class="w-bar"><i style="width:${pct}%"></i></div>
        </div>`;
      }

      case "calendar": {
        const c = d.calendar || {};
        const nextTitle = esc(c.nextTitle ?? "");
        const nextTime = esc(c.nextTime ?? "");
        const secondTitle = esc(c.secondTitle ?? "");
        const secondTime = esc(c.secondTime ?? "");
        const inMin = esc(c.inMin ?? "");
        if (v === "agenda") {
          return `<div class="w-col w-full w-gap-xs">
            <div class="w-row w-between"><span class="w-title"><i class="w-dot"></i>${nextTitle}</span><span class="w-mono">${nextTime}</span></div>
            <div class="w-row w-between" style="opacity:0.65"><span class="w-sub"><i class="w-dot"></i>${secondTitle}</span><span class="w-mono">${secondTime}</span></div>
          </div>`;
        }
        if (v === "daytile") {
          const day = (now || new Date()).getDate();
          return `<div class="w-row w-gap">
            <div class="w-daybox">${day}</div>
            <div class="w-col"><b class="w-title">${nextTitle}</b><span class="w-sub">${nextTime} · ${inMin}</span></div>
          </div>`;
        }
        return `<div class="w-row w-between"><div class="w-col"><b class="w-title">${nextTitle}</b><span class="w-sub">${inMin}</span></div><span class="w-mono">${nextTime}</span></div>`;
      }

      case "battery": {
        const b = d.battery || {};
        const phonePct = clampPct(b.phone);
        const iconSvg = (kind, chg) => {
          if (kind === "PHONE") {
            return chg
              ? `<svg viewBox="0 0 24 24" class="w-ring-ico" fill="none" stroke="#fff" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M13 2L4.5 13H12l-1 9 8.5-11H12l1-9z" fill="#fff" fill-opacity="0.95"/></svg>`
              : `<svg viewBox="0 0 24 24" class="w-ring-ico" fill="none" stroke="#fff" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="7" y="3" width="10" height="18" rx="2.4"/><line x1="10.5" y1="18" x2="13.5" y2="18"/></svg>`;
          }
          if (kind === "PC") {
            return `<svg viewBox="0 0 24 24" class="w-ring-ico" fill="none" stroke="#fff" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="5" width="16" height="11" rx="1.8"/><line x1="2" y1="19" x2="22" y2="19"/></svg>`;
          }
          return `<svg viewBox="0 0 24 24" class="w-ring-ico" fill="none" stroke="#fff" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M7.5 12a3 3 0 1 1 3-3v8.5a1 1 0 0 1-2 0V12z"/><path d="M16.5 12a3 3 0 1 0-3-3v8.5a1 1 0 0 0 2 0V12z"/></svg>`;
        };
        if (v === "rings") {
          const ring = (lbl, pct, chg) => {
            const p = clampPct(pct);
            const r = 17, circ = 2 * Math.PI * r;
            const dash = (p / 100) * circ;
            return `<div class="w-gauge">
              <div class="w-gauge-wrap">
                <svg viewBox="0 0 42 42" class="w-gauge-svg">
                  <circle cx="21" cy="21" r="${r}" fill="none" stroke="rgba(255,255,255,0.22)" stroke-width="2.9"/>
                  <circle cx="21" cy="21" r="${r}" fill="none" stroke="#ffffff" stroke-width="2.9" stroke-linecap="round"
                    stroke-dasharray="${dash.toFixed(1)} ${circ.toFixed(1)}" transform="rotate(-90 21 21)"/>
                </svg>
                <span class="w-gauge-val">${iconSvg(lbl, chg)}</span>
              </div>
              <span class="w-gauge-pct">${p}%</span>
            </div>`;
          };
          return `<div class="w-gauges-row">${ring("PHONE", b.phone, b.charging)}${b.pc != null ? ring("PC", b.pc, false) : ""}${b.buds != null ? ring("BUDS", b.buds, false) : ""}</div>`;
        }
        if (v === "bar") {
          return `<div class="w-col w-full">
            <div class="w-row w-between">
              <span class="w-title">${b.charging ? "Charging" : "Battery"}</span>
              <span class="w-big w-mono">${phonePct}%</span>
            </div>
            <div class="w-bar w-bar-lg"><i style="width:${phonePct}%"></i></div>
          </div>`;
        }
        const dev = (lbl, pct) => {
          const p = clampPct(pct);
          return `<div class="w-col" style="flex:1;min-width:0">
          <div class="w-row w-between"><span class="w-caps">${esc(lbl)}</span><span class="w-mono" style="font-size:0.82em">${p}%</span></div>
          <div class="w-bar"><i style="width:${p}%"></i></div>
        </div>`;
        };
        return `<div class="w-row" style="gap:0.85em">${dev("PHN", b.phone)}${b.pc != null ? dev("PC", b.pc) : ""}${b.buds != null ? dev("BDS", b.buds) : ""}</div>`;
      }

      case "pc_telemetry": {
        const pt = d.pcTelemetry || {};
        const cpu = clampPct(pt.cpu);
        const gpu = clampPct(pt.gpu);
        const ramPct = clampPct(pt.ramPct);
        const ramText = esc(pt.ramText ?? "—");
        const telIcon = (kind) => {
          if (kind === "CPU") {
            return `<svg viewBox="0 0 24 24" class="w-ring-ico" fill="none" stroke="#fff" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round"><rect x="7" y="7" width="10" height="10" rx="1.6"/><path d="M9 4v3M15 4v3M9 17v3M15 17v3M4 9h3M4 15h3M17 9h3M17 15h3"/></svg>`;
          }
          if (kind === "GPU") {
            return `<svg viewBox="0 0 24 24" class="w-ring-ico" fill="none" stroke="#fff" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="6" width="16" height="12" rx="2"/><circle cx="10" cy="12" r="2.6"/><circle cx="16.2" cy="10.2" r="0.9" fill="#fff"/><circle cx="16.2" cy="13.8" r="0.9" fill="#fff"/></svg>`;
          }
          return `<svg viewBox="0 0 24 24" class="w-ring-ico" fill="none" stroke="#fff" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="8" width="18" height="8" rx="1.5"/><path d="M7 11v2M10.5 11v2M14 11v2M17 11v2M6 16v2M18 16v2"/></svg>`;
        };
        if (v === "rings") {
          const ring = (lbl, pct) => {
            const p = clampPct(pct);
            const r = 17, circ = 2 * Math.PI * r;
            const dash = (p / 100) * circ;
            return `<div class="w-gauge">
              <div class="w-gauge-wrap">
                <svg viewBox="0 0 42 42" class="w-gauge-svg">
                  <circle cx="21" cy="21" r="${r}" fill="none" stroke="rgba(255,255,255,0.22)" stroke-width="2.9"/>
                  <circle cx="21" cy="21" r="${r}" fill="none" stroke="#ffffff" stroke-width="2.9" stroke-linecap="round"
                    stroke-dasharray="${dash.toFixed(1)} ${circ.toFixed(1)}" transform="rotate(-90 21 21)"/>
                </svg>
                <span class="w-gauge-val">${telIcon(lbl)}</span>
              </div>
              <span class="w-gauge-pct">${p}%</span>
            </div>`;
          };
          return `<div class="w-gauges-row">
            ${ring("CPU", cpu)}
            ${ring("GPU", gpu)}
            ${ring("RAM", ramPct)}
          </div>`;
        }
        if (v === "compact") {
          return `<div class="w-row w-between w-mono">
            <span>CPU <b>${cpu}%</b></span>
            <span>GPU <b>${gpu}%</b></span>
            <span>RAM <b>${ramText}</b></span>
          </div>`;
        }
        const barRow = (lbl, pct, val) => `<div class="w-tel-row">
          <span class="w-caps w-tel-lbl">${esc(lbl)}</span>
          <div class="w-bar" style="margin:0;flex:1"><i style="width:${clampPct(pct)}%"></i></div>
          <span class="w-mono w-tel-val">${esc(val)}</span>
        </div>`;
        return `<div class="w-col w-full w-gap-xs">
          ${barRow("CPU", cpu, cpu + "%")}
          ${barRow("GPU", gpu, gpu + "%")}
          ${barRow("RAM", ramPct, pt.ramText ?? "—")}
        </div>`;
      }

      case "network": {
        const net = d.network || {};
        const down = esc(net.down ?? "0");
        const up = esc(net.up ?? "0");
        const ping = esc(net.ping ?? "—");
        if (v === "pill") {
          return `<div class="w-row w-between w-mono"><span>↓ <b>${down}</b></span><span>↑ <b>${up}</b></span><span class="w-sub">${ping}</span></div>`;
        }
        if (v === "graph") {
          const rawPts = Array.isArray(net.points) ? net.points.slice(0, 64) : [];
          const denom = Math.max(1, rawPts.length - 1);
          const pts = rawPts.map((y, i) => `${(i * (100 / denom)).toFixed(1)},${(28 - clampPct(y) * 0.25).toFixed(1)}`).join(" ");
          return `<div class="w-col w-full">
            <div class="w-row w-between"><b class="w-mono">↓ ${down} Mbps</b><span class="w-sub w-mono">↑ ${up} · ${ping}</span></div>
            <svg viewBox="0 0 100 30" class="w-spark" preserveAspectRatio="none">
              <polyline points="${pts}" fill="none" stroke="#38bdf8" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
          </div>`;
        }
        return `<div class="w-row w-between">
          <div class="w-col"><span class="w-sub w-caps">↓ Down</span><b class="w-big w-mono">${down}<span class="w-sub"> Mbps</span></b></div>
          <div class="w-col w-right"><span class="w-sub w-caps">↑ Up</span><b class="w-title w-mono">${up}</b><span class="w-sub">${ping}</span></div>
        </div>`;
      }

      case "notifications": {
        const n = d.notifications || {};
        const unread = esc(n.unread ?? 0);
        if (v === "badge") {
          return `<div class="w-row w-between"><span class="w-row w-gap"><i class="w-dot" style="background:#f43f5e"></i><b class="w-title">Notifications</b></span><b class="w-mono">${unread} unread</b></div>`;
        }
        const items = Array.isArray(n.items) ? n.items.slice(0, 20) : [];
        return `<div class="w-col w-full w-gap-xs">${items.map((it) => {
          const item = it || {};
          return `<div class="w-row w-between" style="gap:calc(1.6 * var(--u))">
          <div class="w-row w-gap" style="min-width:0;flex:1"><i class="w-dot" style="background:#38bdf8"></i><span class="w-title" style="font-size:calc(2.6 * var(--u))"><b>${esc(item.app)}</b> ${esc(item.text)}</span></div>
          <span class="w-sub w-mono">${esc(item.time)}</span>
        </div>`;
        }).join("")}</div>`;
      }

      case "analog_dial": {
        const dt = now || new Date();
        const s = dt.getSeconds(), m = dt.getMinutes(), h = dt.getHours() % 12;
        const hAng = (h + m / 60) * 30;
        const mAng = (m + s / 60) * 6;
        const ticks = Array.from({ length: 12 }, (_, i) => {
          const a = (i * 30) * Math.PI / 180;
          const x1 = 50 + Math.sin(a) * 39, y1 = 50 - Math.cos(a) * 39;
          const x2 = 50 + Math.sin(a) * (i % 3 === 0 ? 31 : 35), y2 = 50 - Math.cos(a) * (i % 3 === 0 ? 31 : 35);
          return `<line x1="${x1.toFixed(1)}" y1="${y1.toFixed(1)}" x2="${x2.toFixed(1)}" y2="${y2.toFixed(1)}" stroke="${tc}" stroke-opacity="${i % 3 === 0 ? 0.9 : 0.4}" stroke-width="${i % 3 === 0 ? 2.8 : 1.6}" stroke-linecap="round"/>`;
        }).join("");
        const svgDial = `<svg viewBox="0 0 100 100" class="w-dial-svg">
          <circle cx="50" cy="50" r="44" fill="none" stroke="${tc}" stroke-opacity="0.24" stroke-width="2"/>
          ${ticks}
          <line x1="50" y1="50" x2="50" y2="27" stroke="${tc}" stroke-width="4" stroke-linecap="round" transform="rotate(${hAng.toFixed(1)} 50 50)"/>
          <line x1="50" y1="50" x2="50" y2="17" stroke="${tc}" stroke-width="2.6" stroke-linecap="round" transform="rotate(${mAng.toFixed(1)} 50 50)"/>
          <circle cx="50" cy="50" r="3.4" fill="${tc}"/>
        </svg>`;
        if (v === "roman") {
          const hh = String(dt.getHours()).padStart(2, "0");
          const mm = String(dt.getMinutes()).padStart(2, "0");
          return `<div class="w-col w-center">${svgDial}<span class="w-sub w-mono">${hh}:${mm}</span></div>`;
        }
        return `<div class="w-row w-center">${svgDial}</div>`;
      }

      case "moon_phase": {
        const mn = d.moon || {};
        const illum = clampPct(mn.illum);
        const phase = esc(mn.phase ?? "");
        const nextFull = esc(mn.nextFull ?? "");
        const moonSvg = `<svg viewBox="0 0 36 36" class="w-moon-svg">
          <circle cx="18" cy="18" r="14" fill="rgba(255,255,255,0.12)" stroke="${tc}" stroke-opacity="0.35" stroke-width="1"/>
          <path d="M18 4 A14 14 0 1 1 18 32 A7 14 0 1 0 18 4 Z" fill="${tc}" fill-opacity="0.9"/>
        </svg>`;
        if (v === "pill") {
          return `<div class="w-row w-between">${moonSvg}<div class="w-col w-right"><b class="w-mono">${illum}%</b><span class="w-sub">${nextFull}</span></div></div>`;
        }
        return `<div class="w-row w-gap" style="width:100%">${moonSvg}<div class="w-col"><b class="w-title">${phase}</b><span class="w-sub">${illum}% · ${nextFull}</span></div></div>`;
      }

      case "now_playing_art": {
        const m = d.music || {};
        const title = esc(m.title ?? "");
        const artist = esc(m.artist ?? "");
        const pct = clampPct(m.pct);
        if (v === "ring") {
          const r = 17, circ = 2 * Math.PI * r, dash = (pct / 100) * circ;
          return `<div class="w-row w-gap" style="width:100%">
            <div class="w-gauge-wrap">
              <svg viewBox="0 0 42 42" class="w-gauge-svg">
                <circle cx="21" cy="21" r="${r}" fill="none" stroke="rgba(255,255,255,0.16)" stroke-width="3"/>
                <circle cx="21" cy="21" r="${r}" fill="none" stroke="#ffffff" stroke-width="3" stroke-linecap="round"
                  stroke-dasharray="${dash.toFixed(1)} ${circ.toFixed(1)}" transform="rotate(-90 21 21)"/>
              </svg>
              <span class="w-art-dot"></span>
            </div>
            <div class="w-col" style="min-width:0;flex:1"><b class="w-title">${title}</b><span class="w-sub">${artist}</span></div>
          </div>`;
        }
        return `<div class="w-row w-gap" style="width:100%">
          <div class="w-art-sq">♪</div>
          <div class="w-col" style="min-width:0;flex:1;gap:0.12em">
            <b class="w-title">${title}</b>
            <span class="w-sub">${artist}</span>
            <div class="w-bar" style="margin-top:0.18em"><i style="width:${pct}%"></i></div>
          </div>
        </div>`;
      }

      case "focus": {
        const f = d.focus || {};
        const pct = clampPct(f.pct);
        const remaining = esc(f.remaining ?? "");
        const label = esc(f.label ?? "");
        if (v === "ring") {
          return `<div class="w-row w-gap">
            <svg viewBox="0 0 36 36" class="w-ring-svg">
              <circle cx="18" cy="18" r="14" fill="none" stroke="${tc}" stroke-opacity="0.2" stroke-width="3"/>
              <circle cx="18" cy="18" r="14" fill="none" stroke="${tc}" stroke-width="3" stroke-linecap="round"
                stroke-dasharray="${(pct * 0.88).toFixed(1)} 88" transform="rotate(-90 18 18)"/>
            </svg>
            <div class="w-col"><b class="w-big">${remaining}</b><span class="w-sub">${label}</span></div>
          </div>`;
        }
        if (v === "minimal") {
          return `<div class="w-row w-between"><span class="w-sub w-caps">FOCUS</span><b class="w-big w-mono">${remaining}</b></div>`;
        }
        return `<div class="w-col w-center"><span class="w-sub w-caps">${label}</span><b class="w-big w-mono">${remaining}</b></div>`;
      }

      case "world_clock": {
        const cities = Array.isArray(d.worldClock) ? d.worldClock.slice(0, 8) : [];
        if (!cities.length) return emptyState("—");
        if (v === "dual" && cities.length >= 2) {
          const c0 = cities[0] || {};
          const c1 = cities[1] || {};
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub">${esc(c0.city)}</span><b class="w-big w-mono">${cityTime(c0.offset)}</b></div>
            <div class="w-col w-right"><span class="w-sub">${esc(c1.city)}</span><b class="w-big w-mono">${cityTime(c1.offset)}</b></div>
          </div>`;
        }
        if (v === "utc") {
          return `<div class="w-row w-between"><span class="w-sub w-caps">ZULU / UTC</span><b class="w-big w-mono">${cityTime(0)}Z</b></div>`;
        }
        return `<div class="w-row w-between">${cities.map((c) => {
          const entry = c || {};
          return `<div class="w-col w-center"><span class="w-sub">${esc(entry.city)}</span><b class="w-mono">${cityTime(entry.offset)}</b></div>`;
        }).join("")}</div>`;
      }

      case "habits": {
        const hb = Array.isArray(d.habits) ? d.habits.slice(0, 12) : [];
        const doneCount = hb.filter((h) => h && h.done).length;
        if (v === "rings") {
          return `<div class="w-row w-between">${hb.map((h) => {
            const item = h || {};
            return `<div class="w-col w-center">
            <span class="w-hdot ${item.done ? "done" : ""}"></span><span class="w-sub">${esc(item.name)}</span>
          </div>`;
          }).join("")}</div>`;
        }
        if (v === "streak") {
          return `<div class="w-row w-between"><span class="w-title">Habits</span><b class="w-mono">${doneCount}/${hb.length} · 12d streak</b></div>`;
        }
        return `<div class="w-row w-between">${hb.map((h) => {
          const item = h || {};
          return `<span class="w-chip ${item.done ? "done" : ""}">${item.done ? "✓" : "○"} ${esc(item.name)}</span>`;
        }).join("")}</div>`;
      }

      case "quote": {
        const q = d.quote || {};
        const qText = esc(q.text ?? "");
        const qAuthor = esc(q.author ?? "");
        if (v === "accent") {
          return `<div class="w-quote-bar"><div class="w-col"><span class="w-title">${qText}</span><span class="w-sub">— ${qAuthor}</span></div></div>`;
        }
        if (v === "mono") {
          return `<div class="w-col w-full"><span class="w-mono" style="font-size:88%">"${qText}"</span><span class="w-sub w-right">${qAuthor}</span></div>`;
        }
        return `<div class="w-col w-center"><span class="w-italic">“${qText}”</span><span class="w-sub">${qAuthor}</span></div>`;
      }

      case "date_badge": {
        const dt = now || new Date();
        if (v === "yearbar") {
          const start = new Date(dt.getFullYear(), 0, 0);
          const dayOfYear = Math.floor((dt - start) / 86400000);
          const pct = clampPct(Math.round((dayOfYear / 365) * 100));
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-sub">${dt.getFullYear()} PROGRESS</span><b class="w-mono">${pct}%</b></div>
            <div class="w-bar"><i style="width:${pct}%"></i></div>
          </div>`;
        }
        if (v === "stack") {
          return `<div class="w-col w-center"><span class="w-sub w-caps">${esc(SFM.Effects.formatDate("EEE_MMM_d", dt, true))}</span><b class="w-big">${dt.getDate()}</b></div>`;
        }
        return `<div class="w-row w-center"><b class="w-title w-caps">${esc(SFM.Effects.formatDate("EEE_MMM_d", dt, true))}</b></div>`;
      }

      /* 5 NEW USER-SELECTED WIDGETS */
      case "countdown": {
        const cd = d.countdown || {};
        const label = esc(cd.label ?? "");
        const days = esc(cd.days ?? 0);
        const hours = esc(cd.hours ?? 0);
        const mins = esc(cd.mins ?? 0);
        const pct = clampPct(cd.pct);
        if (v === "detailed") {
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub w-caps">${label}</span><b class="w-mono w-big">${days}d ${hours}h ${mins}m</b></div>
          </div>`;
        }
        if (v === "bar") {
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-title">${label}</span><b class="w-mono">${days}d left</b></div>
            <div class="w-bar"><i style="width:${pct}%"></i></div>
          </div>`;
        }
        return `<div class="w-row w-between"><span class="w-sub w-caps">${label}</span><b class="w-big w-mono">${days}<span class="w-sub">d</span></b></div>`;
      }

      case "sun": {
        const s = d.sun || {};
        const rise = esc(s.rise ?? "");
        const set = esc(s.set ?? "");
        const nextType = esc(s.nextType ?? "");
        const nextTime = esc(s.nextTime ?? "");
        const progress = safeNum(s.progress, 0, 0, 1);
        if (v === "dual") {
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub">↑ SUNRISE</span><b class="w-mono">${rise}</b></div>
            <div class="w-col w-right"><span class="w-sub">↓ SUNSET</span><b class="w-mono">${set}</b></div>
          </div>`;
        }
        if (v === "pill") {
          return `<div class="w-row w-between"><span class="w-sub w-caps">${nextType}</span><b class="w-big w-mono">${nextTime}</b></div>`;
        }
        const cx = 8 + progress * 64;
        const cy = 22 - Math.sin(progress * Math.PI) * 16;
        return `<div class="w-row w-between">
          <div class="w-col"><span class="w-sub w-caps">${nextType}</span><b class="w-big w-mono">${nextTime}</b></div>
          <svg viewBox="0 0 80 28" style="width:42%;height:auto;overflow:visible;">
            <path d="M 8 22 Q 40 -6 72 22" fill="none" stroke="${tc}" stroke-opacity="0.3" stroke-width="2"/>
            <circle cx="${cx.toFixed(1)}" cy="${cy.toFixed(1)}" r="3.5" fill="${tc}"/>
          </svg>
        </div>`;
      }

      case "aqi": {
        const a = d.aqi || {};
        const idxNum = safeNum(a.index, 0, 0, 999);
        const category = esc(a.category ?? "");
        const pm25 = esc(a.pm25 ?? "");
        const color = safeColor(a.color, "#34d399");
        if (v === "bar") {
          const pct = clampPct(Math.round((idxNum / 300) * 100));
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-sub">AQI · ${category}</span><b class="w-mono">${esc(idxNum)}</b></div>
            <div class="w-bar w-aqi-bar"><i style="width:${pct}%;background:${color}"></i></div>
          </div>`;
        }
        if (v === "detail") {
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub">AQI</span><b class="w-big w-mono">${esc(idxNum)}</b></div>
            <div class="w-col w-right"><b class="w-title" style="color:${color}">${category}</b><span class="w-sub">PM2.5 ${pm25}</span></div>
          </div>`;
        }
        return `<div class="w-row w-between"><span class="w-row w-gap"><i class="w-dot" style="background:${color}"></i><span class="w-title">${category}</span></span><b class="w-big w-mono">${esc(idxNum)}</b></div>`;
      }

      case "todo": {
        const items = Array.isArray(d.todo) ? d.todo.slice(0, 20) : [];
        if (!items.length) return emptyState("—");
        const done = items.filter((t) => t && t.done).length;
        if (v === "compact") {
          const next = items.find((t) => t && !t.done) || items[0] || {};
          return `<div class="w-row w-between"><span class="w-title">○ ${esc(next.text)}</span><span class="w-mono w-sub">${done}/${items.length}</span></div>`;
        }
        if (v === "progress") {
          const pct = clampPct(Math.round((done / items.length) * 100));
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-title">To-Do</span><b class="w-mono">${done}/${items.length}</b></div>
            <div class="w-bar"><i style="width:${pct}%"></i></div>
          </div>`;
        }
        return `<div class="w-col w-full w-gap-xs">${items.map((t) => {
          const item = t || {};
          return `<div class="w-todo-row ${item.done ? "done" : ""}"><span>${item.done ? "✓" : "○"}</span><span>${esc(item.text)}</span></div>`;
        }).join("")}</div>`;
      }

      case "stopwatch": {
        const sw = d.stopwatch || {};
        const display = esc(sw.display ?? "00:00.00");
        const lap = esc(sw.lap ?? "");
        if (v === "laps") {
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-sub w-caps">STOPWATCH</span><b class="w-big w-mono">${display}</b></div>
            <span class="w-sub w-mono">${lap}</span>
          </div>`;
        }
        if (v === "minimal") {
          return `<div class="w-row w-center"><b class="w-big w-mono">${display}</b></div>`;
        }
        return `<div class="w-row w-between"><span class="w-sub w-caps">CHRONO</span><b class="w-big w-mono">${display}</b></div>`;
      }

      default:
        return `<div class="w-row w-center"><span class="w-sub">Widget</span></div>`;
    }
  }

  function renderInto(innerEl, layer, now, uPx, customFonts) {
    const u = Math.max(1, safeNum(uPx, 3.9, 0.5, 50));
    const fontSpec = SFM.Effects.resolveFont(layer.fontId, layer.fontVariant, customFonts);
    const radiusPx = Math.max(0, safeNum(layer.cornerRadius, 0, 0, 100) * u);
    const rawPadPx = Math.max(2, safeNum(layer.padding, 2.2, 0, 50) * u);
    const borderPx = Math.max(0, safeNum(layer.borderWidth, 0, 0, 20) * u);
    const shadowStrength = safeNum(layer.shadowStrength, 0, 0, 5);
    const textColor = safeColor(layer.textColor, "#ffffff");
    const borderColor = safeColor(layer.borderColor, "#ffffff");
    const tintColor = safeColor(layer.tintColor, "#ffffff");

    // Measure actual box height so padding and font size NEVER clip text vertically.
    const boxH = innerEl.getBoundingClientRect().height ||
      (innerEl.parentElement && innerEl.parentElement.getBoundingClientRect().height) ||
      ((safeNum(layer.h, 14, 1, 200) / 100) * (window.innerHeight || 412));
    const padY = Math.min(rawPadPx, Math.max(4, boxH * 0.14));
    const padX = Math.min(rawPadPx * 1.4, Math.max(10, boxH * 0.28));
    const innerH = Math.max(16, boxH - padY * 2);

    innerEl.style.fontFamily = fontSpec.family;
    innerEl.style.fontWeight = fontSpec.weight;
    innerEl.style.fontStyle = fontSpec.style;
    innerEl.style.color = textColor;
    innerEl.style.borderRadius = `${radiusPx.toFixed(1)}px`;
    innerEl.style.padding = `${padY.toFixed(1)}px ${padX.toFixed(1)}px`;
    const calmBorderPx = borderPx > 0 ? Math.min(1, Math.max(0.6, borderPx)) : 0;
    innerEl.style.border = calmBorderPx > 0
      ? `${calmBorderPx.toFixed(2)}px solid ${SFM.Glass.hexToRgba(borderColor, Math.min(0.18, safeNum(layer.borderOpacity, 0.14, 0, 1)))}`
      : "none";
    innerEl.style.boxShadow = shadowStrength > 0
      ? `0 ${(2.5 * u * shadowStrength).toFixed(1)}px ${(9 * u * shadowStrength).toFixed(1)}px rgba(0,0,0,${Math.min(1, 0.28 * shadowStrength).toFixed(2)})`
      : "none";

    // Keep glass layers intact while updating content
    let body = innerEl.querySelector(":scope > .w-content");
    if (!body) {
      body = document.createElement("div");
      body.className = "w-content";
      innerEl.appendChild(body);
    }
    body.innerHTML = renderBody(layer, now);

    // Clamp font size to fit inner height cleanly with zero top/bottom slicing.
    const wt = layer.widgetType;
    const vr = layer.variant;
    const isRings = (wt === "battery" || wt === "pc_telemetry") && vr === "rings";
    const isMultiLine = wt === "now_playing_art" || wt === "calendar" || wt === "notifications" || wt === "todo" ||
      (wt === "music" && vr !== "vinyl") || (wt === "battery" && vr === "bar");
    const isTelemetry = (wt === "weather" && (vr === "telemetry" || vr === "hourly")) || wt === "world_clock" || wt === "quote";
    const divisor = isRings ? 4.35 : isMultiLine ? 3.15 : isTelemetry ? 2.85 : 1.95;
    const maxFitFs = Math.max(7.5, innerH / divisor);
    const desiredFs = (layer.fontSize != null && safeNum(layer.fontSize, 0, 0, 80) > 0) ? (safeNum(layer.fontSize, 3.0, 0.5, 80) * u) : (3.0 * u);
    const finalFs = Math.min(desiredFs, maxFitFs);
    body.style.fontSize = `${finalFs.toFixed(1)}px`;
    if (layer.letterSpacing != null) {
      body.style.letterSpacing = `${safeNum(layer.letterSpacing, 0, -0.5, 2)}em`;
    } else {
      body.style.letterSpacing = "";
    }
    if (layer.lineHeight != null && safeNum(layer.lineHeight, 0, 0, 5) > 0) {
      body.style.lineHeight = String(safeNum(layer.lineHeight, 1.2, 0.5, 5));
    } else {
      body.style.lineHeight = "";
    }

    // Apply glass material: GPU-accelerated frosted CSS on Android WebView (zero ANR),
    // full optical SVG Liquid Glass on desktop editor.
    const tintOpacity = safeNum(layer.tintOpacity, 0.06, 0, 1);
    const frostAmount = safeNum(layer.frostAmount, 4.5, 0, 30);
    if (layer.material === "none") {
      SFM.Glass.clear(innerEl);
      innerEl.style.backgroundColor = tintOpacity > 0
        ? SFM.Glass.hexToRgba(tintColor, tintOpacity)
        : "transparent";
      innerEl.style.backdropFilter = "none";
      innerEl.style.webkitBackdropFilter = "none";
    } else if (window.__SOLENNE_LITE_GLASS__) {
      SFM.Glass.clear(innerEl);
      const dark = (layer.appearance || "dark") === "dark";
      const tintAlpha = Math.max(dark ? 0.28 : 0.16, Math.min(0.65, layer.tintOpacity != null ? tintOpacity : 0.24));
      innerEl.style.backgroundColor = SFM.Glass.hexToRgba(layer.tintColor ? tintColor : (dark ? "#0b0d12" : "#ffffff"), tintAlpha);
      const blurPx = Math.max(8, Math.min(20, frostAmount * 3.0));
      innerEl.style.backdropFilter = `blur(${blurPx.toFixed(1)}px) saturate(1.25)`;
      innerEl.style.webkitBackdropFilter = innerEl.style.backdropFilter;
    } else {
      innerEl.style.backgroundColor = "transparent";
      innerEl.style.backdropFilter = "none";
      innerEl.style.webkitBackdropFilter = "none";
      requestAnimationFrame(() => {
        SFM.Glass.apply(innerEl, {
          material: layer.material,
          appearance: layer.appearance || "dark",
          radiusPx,
          refraction: safeNum(layer.refraction, 24, 0, 80),
          dispersion: safeNum(layer.dispersion, 0.16, 0, 1),
          frostAmount,
          tintColor,
          tintOpacity
        });
      });
    }
  }

  return { renderInto, renderBody, setLiveData, setStrictMode, getDataBucket };
})();
