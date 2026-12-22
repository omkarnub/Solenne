/* ============================================================================
   Solenne Face Maker — 14 Minimal Lockscreen Widgets + Liquid Glass Integration
   Sample data is clearly marked as preview-only; preset.json stores only
   dataRequirements metadata.
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.Widgets = (() => {
  function esc(s) {
    return String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  }

  function cityTime(offsetMin) {
    const now = new Date();
    const utc = now.getTime() + now.getTimezoneOffset() * 60000;
    const t = new Date(utc + offsetMin * 60000);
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
    const tc = layer.textColor || "#ffffff";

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
        const w = d.weather;
        const temp = w.temp ?? "—";
        const cond = w.cond ?? "—";
        const city = w.city ?? "";
        const hi = w.hi ?? "—";
        const lo = w.lo ?? "—";
        const hum = w.hum ?? "—";
        const wind = w.wind ?? "—";
        if (v === "hourly" && Array.isArray(w.hourly) && w.hourly.length) {
          return `<div class="w-weather-card">
            <div class="w-weather-main">
              <span class="w-icon">${w.icon || "◐"}</span>
              <span class="w-weather-temp">${temp}</span>
              <div class="w-weather-meta"><span class="w-title">${cond}</span>${city ? `<span class="w-sub">${city}</span>` : ""}</div>
            </div>
            <span class="w-sep"></span>
            <div class="w-hourly">${w.hourly.map(([hr, tp]) => `<div class="w-hr"><span>${hr}</span><b>${tp}</b></div>`).join("")}</div>
          </div>`;
        }
        if (v === "telemetry" || v === "hourly") {
          return `<div class="w-weather-card">
            <div class="w-weather-main">
              <span class="w-icon">${w.icon || "◐"}</span>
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
        return `<div class="w-row w-gap"><span class="w-icon">${w.icon || "◐"}</span><span class="w-big">${temp}</span><span class="w-sep" style="height:1.2em"></span><span class="w-sub">${cond}</span></div>`;
      }

      case "music": {
        const m = d.music;
        if (v === "vinyl") {
          return `<div class="w-row w-between">
            <div class="w-row w-gap"><span class="w-vinyl"></span><div class="w-col"><b class="w-title">${m.title}</b><span class="w-sub">${m.artist}</span></div></div>
            <span class="w-play">❚❚</span>
          </div>`;
        }
        if (v === "lyrics") {
          return `<div class="w-col w-full"><span class="w-sub w-caps">${m.title} · ${m.artist}</span><span class="w-italic">“${m.lyric}”</span></div>`;
        }
        if (v === "waveform") {
          return `<div class="w-row w-between">
            <div class="w-col"><b class="w-title">${m.title}</b><span class="w-sub">${m.artist}</span></div>
            <div class="w-wave">${[35, 78, 52, 94, 62, 84, 42, 70].map((h) => `<i style="height:${h}%"></i>`).join("")}</div>
          </div>`;
        }
        return `<div class="w-col w-full">
          <div class="w-row w-between"><b class="w-title">${m.title} <span class="w-sub">· ${m.artist}</span></b><span class="w-mono">${m.elapsed}</span></div>
          <div class="w-bar"><i style="width:${m.pct}%"></i></div>
        </div>`;
      }

      case "calendar": {
        const c = d.calendar;
        if (v === "agenda") {
          return `<div class="w-col w-full w-gap-xs">
            <div class="w-row w-between"><span class="w-title"><i class="w-dot"></i>${c.nextTitle}</span><span class="w-mono">${c.nextTime}</span></div>
            <div class="w-row w-between" style="opacity:0.65"><span class="w-sub"><i class="w-dot"></i>${c.secondTitle}</span><span class="w-mono">${c.secondTime}</span></div>
          </div>`;
        }
        if (v === "daytile") {
          const day = (now || new Date()).getDate();
          return `<div class="w-row w-gap">
            <div class="w-daybox">${day}</div>
            <div class="w-col"><b class="w-title">${c.nextTitle}</b><span class="w-sub">${c.nextTime} · ${c.inMin}</span></div>
          </div>`;
        }
        return `<div class="w-row w-between"><div class="w-col"><b class="w-title">${c.nextTitle}</b><span class="w-sub">${c.inMin}</span></div><span class="w-mono">${c.nextTime}</span></div>`;
      }

      case "battery": {
        const b = d.battery;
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
            const p = Math.max(0, Math.min(100, Number(pct) || 0));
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
              <span class="w-big w-mono">${b.phone}%</span>
            </div>
            <div class="w-bar w-bar-lg"><i style="width:${b.phone}%"></i></div>
          </div>`;
        }
        const dev = (lbl, pct) => `<div class="w-col" style="flex:1;min-width:0">
          <div class="w-row w-between"><span class="w-caps">${lbl}</span><span class="w-mono" style="font-size:0.82em">${pct}%</span></div>
          <div class="w-bar"><i style="width:${pct}%"></i></div>
        </div>`;
        return `<div class="w-row" style="gap:0.85em">${dev("PHN", b.phone)}${b.pc != null ? dev("PC", b.pc) : ""}${b.buds != null ? dev("BDS", b.buds) : ""}</div>`;
      }

      case "pc_telemetry": {
        const pt = d.pcTelemetry;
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
            const p = Math.max(0, Math.min(100, Number(pct) || 0));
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
            ${ring("CPU", pt.cpu)}
            ${ring("GPU", pt.gpu)}
            ${ring("RAM", pt.ramPct)}
          </div>`;
        }
        if (v === "compact") {
          return `<div class="w-row w-between w-mono">
            <span>CPU <b>${pt.cpu}%</b></span>
            <span>GPU <b>${pt.gpu}%</b></span>
            <span>RAM <b>${pt.ramText}</b></span>
          </div>`;
        }
        const barRow = (lbl, pct, val) => `<div class="w-tel-row">
          <span class="w-caps w-tel-lbl">${lbl}</span>
          <div class="w-bar" style="margin:0;flex:1"><i style="width:${pct}%"></i></div>
          <span class="w-mono w-tel-val">${val}</span>
        </div>`;
        return `<div class="w-col w-full w-gap-xs">
          ${barRow("CPU", pt.cpu, pt.cpu + "%")}
          ${barRow("GPU", pt.gpu, pt.gpu + "%")}
          ${barRow("RAM", pt.ramPct, pt.ramText)}
        </div>`;
      }

      case "network": {
        const net = d.network;
        if (v === "pill") {
          return `<div class="w-row w-between w-mono"><span>↓ <b>${net.down}</b></span><span>↑ <b>${net.up}</b></span><span class="w-sub">${net.ping}</span></div>`;
        }
        if (v === "graph") {
          const pts = net.points.map((y, i) => `${(i * (100 / (net.points.length - 1))).toFixed(1)},${(28 - y * 0.25).toFixed(1)}`).join(" ");
          return `<div class="w-col w-full">
            <div class="w-row w-between"><b class="w-mono">↓ ${net.down} Mbps</b><span class="w-sub w-mono">↑ ${net.up} · ${net.ping}</span></div>
            <svg viewBox="0 0 100 30" class="w-spark" preserveAspectRatio="none">
              <polyline points="${pts}" fill="none" stroke="#38bdf8" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
          </div>`;
        }
        return `<div class="w-row w-between">
          <div class="w-col"><span class="w-sub w-caps">↓ Down</span><b class="w-big w-mono">${net.down}<span class="w-sub"> Mbps</span></b></div>
          <div class="w-col w-right"><span class="w-sub w-caps">↑ Up</span><b class="w-title w-mono">${net.up}</b><span class="w-sub">${net.ping}</span></div>
        </div>`;
      }

      case "notifications": {
        const n = d.notifications;
        if (v === "badge") {
          return `<div class="w-row w-between"><span class="w-row w-gap"><i class="w-dot" style="background:#f43f5e"></i><b class="w-title">Notifications</b></span><b class="w-mono">${n.unread} unread</b></div>`;
        }
        return `<div class="w-col w-full w-gap-xs">${n.items.map((it) => `<div class="w-row w-between" style="gap:calc(1.6 * var(--u))">
          <div class="w-row w-gap" style="min-width:0;flex:1"><i class="w-dot" style="background:#38bdf8"></i><span class="w-title" style="font-size:calc(2.6 * var(--u))"><b>${esc(it.app)}</b> ${esc(it.text)}</span></div>
          <span class="w-sub w-mono">${it.time}</span>
        </div>`).join("")}</div>`;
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
        const mn = d.moon;
        const moonSvg = `<svg viewBox="0 0 36 36" class="w-moon-svg">
          <circle cx="18" cy="18" r="14" fill="rgba(255,255,255,0.12)" stroke="${tc}" stroke-opacity="0.35" stroke-width="1"/>
          <path d="M18 4 A14 14 0 1 1 18 32 A7 14 0 1 0 18 4 Z" fill="${tc}" fill-opacity="0.9"/>
        </svg>`;
        if (v === "pill") {
          return `<div class="w-row w-between">${moonSvg}<div class="w-col w-right"><b class="w-mono">${mn.illum}%</b><span class="w-sub">${mn.nextFull}</span></div></div>`;
        }
        return `<div class="w-row w-gap" style="width:100%">${moonSvg}<div class="w-col"><b class="w-title">${mn.phase}</b><span class="w-sub">${mn.illum}% · ${mn.nextFull}</span></div></div>`;
      }

      case "now_playing_art": {
        const m = d.music;
        if (v === "ring") {
          const r = 17, circ = 2 * Math.PI * r, dash = (m.pct / 100) * circ;
          return `<div class="w-row w-gap" style="width:100%">
            <div class="w-gauge-wrap">
              <svg viewBox="0 0 42 42" class="w-gauge-svg">
                <circle cx="21" cy="21" r="${r}" fill="none" stroke="rgba(255,255,255,0.16)" stroke-width="3"/>
                <circle cx="21" cy="21" r="${r}" fill="none" stroke="#ffffff" stroke-width="3" stroke-linecap="round"
                  stroke-dasharray="${dash.toFixed(1)} ${circ.toFixed(1)}" transform="rotate(-90 21 21)"/>
              </svg>
              <span class="w-art-dot"></span>
            </div>
            <div class="w-col" style="min-width:0;flex:1"><b class="w-title">${m.title}</b><span class="w-sub">${m.artist}</span></div>
          </div>`;
        }
        return `<div class="w-row w-gap" style="width:100%">
          <div class="w-art-sq">♪</div>
          <div class="w-col" style="min-width:0;flex:1;gap:0.12em">
            <b class="w-title">${m.title}</b>
            <span class="w-sub">${m.artist}</span>
            <div class="w-bar" style="margin-top:0.18em"><i style="width:${m.pct}%"></i></div>
          </div>
        </div>`;
      }

      case "focus": {
        const f = d.focus;
        if (v === "ring") {
          return `<div class="w-row w-gap">
            <svg viewBox="0 0 36 36" class="w-ring-svg">
              <circle cx="18" cy="18" r="14" fill="none" stroke="${tc}" stroke-opacity="0.2" stroke-width="3"/>
              <circle cx="18" cy="18" r="14" fill="none" stroke="${tc}" stroke-width="3" stroke-linecap="round"
                stroke-dasharray="${(f.pct * 0.88).toFixed(1)} 88" transform="rotate(-90 18 18)"/>
            </svg>
            <div class="w-col"><b class="w-big">${f.remaining}</b><span class="w-sub">${f.label}</span></div>
          </div>`;
        }
        if (v === "minimal") {
          return `<div class="w-row w-between"><span class="w-sub w-caps">FOCUS</span><b class="w-big w-mono">${f.remaining}</b></div>`;
        }
        return `<div class="w-col w-center"><span class="w-sub w-caps">${f.label}</span><b class="w-big w-mono">${f.remaining}</b></div>`;
      }

      case "world_clock": {
        const cities = d.worldClock;
        if (v === "dual") {
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub">${cities[0].city}</span><b class="w-big w-mono">${cityTime(cities[0].offset)}</b></div>
            <div class="w-col w-right"><span class="w-sub">${cities[1].city}</span><b class="w-big w-mono">${cityTime(cities[1].offset)}</b></div>
          </div>`;
        }
        if (v === "utc") {
          return `<div class="w-row w-between"><span class="w-sub w-caps">ZULU / UTC</span><b class="w-big w-mono">${cityTime(0)}Z</b></div>`;
        }
        return `<div class="w-row w-between">${cities.map((c) => `<div class="w-col w-center"><span class="w-sub">${c.city}</span><b class="w-mono">${cityTime(c.offset)}</b></div>`).join("")}</div>`;
      }

      case "habits": {
        const hb = d.habits;
        const doneCount = hb.filter((h) => h.done).length;
        if (v === "rings") {
          return `<div class="w-row w-between">${hb.map((h) => `<div class="w-col w-center">
            <span class="w-hdot ${h.done ? "done" : ""}"></span><span class="w-sub">${h.name}</span>
          </div>`).join("")}</div>`;
        }
        if (v === "streak") {
          return `<div class="w-row w-between"><span class="w-title">Habits</span><b class="w-mono">${doneCount}/${hb.length} · 12d streak</b></div>`;
        }
        return `<div class="w-row w-between">${hb.map((h) => `<span class="w-chip ${h.done ? "done" : ""}">${h.done ? "✓" : "○"} ${h.name}</span>`).join("")}</div>`;
      }

      case "quote": {
        const q = d.quote;
        if (v === "accent") {
          return `<div class="w-quote-bar"><div class="w-col"><span class="w-title">${q.text}</span><span class="w-sub">— ${q.author}</span></div></div>`;
        }
        if (v === "mono") {
          return `<div class="w-col w-full"><span class="w-mono" style="font-size:88%">"${q.text}"</span><span class="w-sub w-right">${q.author}</span></div>`;
        }
        return `<div class="w-col w-center"><span class="w-italic">“${q.text}”</span><span class="w-sub">${q.author}</span></div>`;
      }

      case "date_badge": {
        const dt = now || new Date();
        if (v === "yearbar") {
          const start = new Date(dt.getFullYear(), 0, 0);
          const dayOfYear = Math.floor((dt - start) / 86400000);
          const pct = Math.min(100, Math.round((dayOfYear / 365) * 100));
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-sub">${dt.getFullYear()} PROGRESS</span><b class="w-mono">${pct}%</b></div>
            <div class="w-bar"><i style="width:${pct}%"></i></div>
          </div>`;
        }
        if (v === "stack") {
          return `<div class="w-col w-center"><span class="w-sub w-caps">${SFM.Effects.formatDate("EEE_MMM_d", dt, true)}</span><b class="w-big">${dt.getDate()}</b></div>`;
        }
        return `<div class="w-row w-center"><b class="w-title w-caps">${SFM.Effects.formatDate("EEE_MMM_d", dt, true)}</b></div>`;
      }

      /* 5 NEW USER-SELECTED WIDGETS */
      case "countdown": {
        const cd = d.countdown;
        if (v === "detailed") {
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub w-caps">${cd.label}</span><b class="w-mono w-big">${cd.days}d ${cd.hours}h ${cd.mins}m</b></div>
          </div>`;
        }
        if (v === "bar") {
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-title">${cd.label}</span><b class="w-mono">${cd.days}d left</b></div>
            <div class="w-bar"><i style="width:${cd.pct}%"></i></div>
          </div>`;
        }
        return `<div class="w-row w-between"><span class="w-sub w-caps">${cd.label}</span><b class="w-big w-mono">${cd.days}<span class="w-sub">d</span></b></div>`;
      }

      case "sun": {
        const s = d.sun;
        if (v === "dual") {
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub">↑ SUNRISE</span><b class="w-mono">${s.rise}</b></div>
            <div class="w-col w-right"><span class="w-sub">↓ SUNSET</span><b class="w-mono">${s.set}</b></div>
          </div>`;
        }
        if (v === "pill") {
          return `<div class="w-row w-between"><span class="w-sub w-caps">${s.nextType}</span><b class="w-big w-mono">${s.nextTime}</b></div>`;
        }
        const cx = 8 + s.progress * 64;
        const cy = 22 - Math.sin(s.progress * Math.PI) * 16;
        return `<div class="w-row w-between">
          <div class="w-col"><span class="w-sub w-caps">${s.nextType}</span><b class="w-big w-mono">${s.nextTime}</b></div>
          <svg viewBox="0 0 80 28" style="width:42%;height:auto;overflow:visible;">
            <path d="M 8 22 Q 40 -6 72 22" fill="none" stroke="${tc}" stroke-opacity="0.3" stroke-width="2"/>
            <circle cx="${cx.toFixed(1)}" cy="${cy.toFixed(1)}" r="3.5" fill="${tc}"/>
          </svg>
        </div>`;
      }

      case "aqi": {
        const a = d.aqi;
        if (v === "bar") {
          const pct = Math.min(100, Math.round((a.index / 300) * 100));
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-sub">AQI · ${a.category}</span><b class="w-mono">${a.index}</b></div>
            <div class="w-bar w-aqi-bar"><i style="width:${pct}%;background:${a.color}"></i></div>
          </div>`;
        }
        if (v === "detail") {
          return `<div class="w-row w-between">
            <div class="w-col"><span class="w-sub">AQI</span><b class="w-big w-mono">${a.index}</b></div>
            <div class="w-col w-right"><b class="w-title" style="color:${a.color}">${a.category}</b><span class="w-sub">PM2.5 ${a.pm25}</span></div>
          </div>`;
        }
        return `<div class="w-row w-between"><span class="w-row w-gap"><i class="w-dot" style="background:${a.color}"></i><span class="w-title">${a.category}</span></span><b class="w-big w-mono">${a.index}</b></div>`;
      }

      case "todo": {
        const items = d.todo;
        const done = items.filter((t) => t.done).length;
        if (v === "compact") {
          const next = items.find((t) => !t.done) || items[0];
          return `<div class="w-row w-between"><span class="w-title">○ ${esc(next.text)}</span><span class="w-mono w-sub">${done}/${items.length}</span></div>`;
        }
        if (v === "progress") {
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-title">To-Do</span><b class="w-mono">${done}/${items.length}</b></div>
            <div class="w-bar"><i style="width:${Math.round((done / items.length) * 100)}%"></i></div>
          </div>`;
        }
        return `<div class="w-col w-full w-gap-xs">${items.map((t) => `<div class="w-todo-row ${t.done ? "done" : ""}"><span>${t.done ? "✓" : "○"}</span><span>${esc(t.text)}</span></div>`).join("")}</div>`;
      }

      case "stopwatch": {
        const sw = d.stopwatch;
        if (v === "laps") {
          return `<div class="w-col w-full">
            <div class="w-row w-between"><span class="w-sub w-caps">STOPWATCH</span><b class="w-big w-mono">${sw.display}</b></div>
            <span class="w-sub w-mono">${sw.lap}</span>
          </div>`;
        }
        if (v === "minimal") {
          return `<div class="w-row w-center"><b class="w-big w-mono">${sw.display}</b></div>`;
        }
        return `<div class="w-row w-between"><span class="w-sub w-caps">CHRONO</span><b class="w-big w-mono">${sw.display}</b></div>`;
      }

      default:
        return `<div class="w-row w-center"><span class="w-sub">Widget</span></div>`;
    }
  }

  function renderInto(innerEl, layer, now, uPx, customFonts) {
    const u = Math.max(1, uPx || 3.9);
    const fontSpec = SFM.Effects.resolveFont(layer.fontId, layer.fontVariant, customFonts);
    const radiusPx = Math.max(0, (layer.cornerRadius || 0) * u);
    const rawPadPx = Math.max(2, (layer.padding || 2.2) * u);
    const borderPx = Math.max(0, (layer.borderWidth || 0) * u);

    // Measure actual box height so padding and font size NEVER clip text vertically.
    const boxH = innerEl.getBoundingClientRect().height ||
      (innerEl.parentElement && innerEl.parentElement.getBoundingClientRect().height) ||
      ((layer.h || 14) / 100) * (window.innerHeight || 412);
    const padY = Math.min(rawPadPx, Math.max(4, boxH * 0.14));
    const padX = Math.min(rawPadPx * 1.4, Math.max(10, boxH * 0.28));
    const innerH = Math.max(16, boxH - padY * 2);

    innerEl.style.fontFamily = fontSpec.family;
    innerEl.style.fontWeight = fontSpec.weight;
    innerEl.style.fontStyle = fontSpec.style;
    innerEl.style.color = layer.textColor || "#ffffff";
    innerEl.style.borderRadius = `${radiusPx.toFixed(1)}px`;
    innerEl.style.padding = `${padY.toFixed(1)}px ${padX.toFixed(1)}px`;
    const calmBorderPx = borderPx > 0 ? Math.min(1, Math.max(0.6, borderPx)) : 0;
    innerEl.style.border = calmBorderPx > 0
      ? `${calmBorderPx.toFixed(2)}px solid ${SFM.Glass.hexToRgba(layer.borderColor || "#ffffff", Math.min(0.18, layer.borderOpacity ?? 0.14))}`
      : "none";
    innerEl.style.boxShadow = layer.shadowStrength > 0
      ? `0 ${(2.5 * u * layer.shadowStrength).toFixed(1)}px ${(9 * u * layer.shadowStrength).toFixed(1)}px rgba(0,0,0,${(0.28 * layer.shadowStrength).toFixed(2)})`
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
    const desiredFs = (layer.fontSize != null && layer.fontSize > 0) ? (layer.fontSize * u) : (3.0 * u);
    const finalFs = Math.min(desiredFs, maxFitFs);
    body.style.fontSize = `${finalFs.toFixed(1)}px`;
    if (layer.letterSpacing != null) {
      body.style.letterSpacing = `${layer.letterSpacing}em`;
    } else {
      body.style.letterSpacing = "";
    }
    if (layer.lineHeight != null && layer.lineHeight > 0) {
      body.style.lineHeight = String(layer.lineHeight);
    } else {
      body.style.lineHeight = "";
    }

    // Apply glass material: GPU-accelerated frosted CSS on Android WebView (zero ANR),
    // full optical SVG Liquid Glass on desktop editor.
    if (layer.material === "none") {
      SFM.Glass.clear(innerEl);
      innerEl.style.backgroundColor = layer.tintOpacity > 0
        ? SFM.Glass.hexToRgba(layer.tintColor, layer.tintOpacity)
        : "transparent";
      innerEl.style.backdropFilter = "none";
      innerEl.style.webkitBackdropFilter = "none";
    } else if (window.__SOLENNE_LITE_GLASS__) {
      SFM.Glass.clear(innerEl);
      const dark = (layer.appearance || "dark") === "dark";
      const tintAlpha = Math.max(dark ? 0.28 : 0.16, Math.min(0.65, layer.tintOpacity ?? 0.24));
      innerEl.style.backgroundColor = SFM.Glass.hexToRgba(layer.tintColor || (dark ? "#0b0d12" : "#ffffff"), tintAlpha);
      const blurPx = Math.max(8, Math.min(20, (layer.frostAmount ?? 4.5) * 3.0));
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
          refraction: layer.refraction ?? 24,
          dispersion: layer.dispersion ?? 0.16,
          frostAmount: layer.frostAmount ?? 4.5,
          tintColor: layer.tintColor || "#ffffff",
          tintOpacity: layer.tintOpacity ?? 0.06
        });
      });
    }
  }

  return { renderInto, renderBody, setLiveData, setStrictMode, getDataBucket };
})();
