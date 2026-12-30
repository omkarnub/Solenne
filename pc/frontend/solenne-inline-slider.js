/* ============================================================================
   Solenne Inline Slider — Progressive Drop-In Enhancer (slider.tsx port)
   Automatically upgrades every <input type="range"> across PC App & Face Studio
   while preserving 100% of existing JS event listeners and .value bindings.
   ============================================================================ */
(function () {
  const STOP_COUNT = 10;
  const HANDLE_START = 8;
  const HANDLE_END_INSET = 12;
  const TEXT_INSET = 16;

  function formatDefault(input, val) {
    const id = input.id || "";
    const step = parseFloat(input.step) || 1;
    const decimals = step < 1 ? Math.min(2, String(step).split(".")[1]?.length || 1) : 0;
    const numStr = decimals > 0 ? Number(val).toFixed(decimals) : String(Math.round(val));
    if (id === "volSlider" || id === "glassTintSlider" || input.classList.contains("mixer-slider")) {
      return `${numStr}%`;
    }
    return numStr;
  }

  function detectMeta(input) {
    let labelText = input.getAttribute("data-label") || input.getAttribute("aria-label") || "";
    let externalReadout = null;
    let compact = false;

    // Face Studio .wz-field pattern: .wz-field-head contains <span>Label</span> + <span class="wz-val">Val</span>
    const wzField = input.closest(".wz-field");
    if (wzField) {
      const head = wzField.querySelector(".wz-field-head");
      if (head) {
        const spans = head.querySelectorAll("span");
        if (spans[0] && !labelText) labelText = spans[0].textContent.trim();
        if (spans[1]) externalReadout = spans[1];
        head.classList.add("sol-islider-absorbed");
      }
    }

    // PC Home Master Volume
    if (input.id === "volSlider") {
      labelText = "Volume";
      compact = true;
      const pct = document.getElementById("volPct");
      if (pct) {
        externalReadout = pct;
        pct.classList.add("sol-islider-absorbed");
      }
    }

    // PC Appearance Glass Tint
    if (input.id === "glassTintSlider") {
      labelText = "Tint";
      compact = true;
      const pct = document.getElementById("glassTintPct");
      if (pct) {
        externalReadout = pct;
        pct.classList.add("sol-islider-absorbed");
      }
      const wrap = input.closest(".tint-slider-wrap");
      if (wrap) {
        wrap.querySelectorAll(".tint-end").forEach((el) => el.classList.add("sol-islider-absorbed"));
      }
    }

    // PC Phone Dock .pd-slider-wrap rows
    const pdWrap = input.closest(".pd-slider-wrap");
    if (pdWrap) {
      compact = true;
      const valEl = pdWrap.querySelector(".pd-slider-val");
      if (valEl) {
        externalReadout = valEl;
        valEl.classList.add("sol-islider-absorbed");
      }
      const pdRow = pdWrap.closest(".pd-row");
      const titleEl = pdRow?.querySelector(".row-title");
      if (titleEl && !labelText) labelText = titleEl.textContent.trim();
    }

    // PC Dynamic Per-App Audio Mixer rows
    if (input.classList.contains("mixer-slider")) {
      compact = true;
      const row = input.parentElement;
      if (row) {
        const nameEl = row.querySelector(".mixer-app-name");
        const pctEl = row.querySelector(".mixer-pct");
        if (nameEl) {
          labelText = nameEl.textContent.trim();
          nameEl.classList.add("sol-islider-absorbed");
        }
        if (pctEl) {
          externalReadout = pctEl;
          pctEl.classList.add("sol-islider-absorbed");
        }
      }
    }

    return { labelText, externalReadout, compact };
  }

  function shouldEnhance(input) {
    if (!input || input.type !== "range") return false;
    if (input.hasAttribute("data-native-slider")) return false;
    // Keep Master Volume & Audio Mixer sliders in their original native style
    if (input.id === "volSlider" || input.classList.contains("mixer-slider")) return false;
    return true;
  }

  function enhanceSlider(input) {
    if (!shouldEnhance(input) || input.dataset.solInlineEnhanced === "1") return;
    input.dataset.solInlineEnhanced = "1";

    const { labelText, externalReadout, compact } = detectMeta(input);

    const root = document.createElement("div");
    root.className = "sol-islider" + (compact ? " is-compact" : "");
    root.setAttribute("role", "slider");
    root.tabIndex = 0;

    const fillClip = document.createElement("div");
    fillClip.className = "sol-islider-fill-clip";
    const fillEl = document.createElement("div");
    fillEl.className = "sol-islider-fill";
    fillClip.appendChild(fillEl);

    const overlay = document.createElement("div");
    overlay.className = "sol-islider-overlay";

    const labelEl = document.createElement("span");
    labelEl.className = "sol-islider-label";
    labelEl.textContent = labelText;

    const readoutEl = document.createElement("span");
    readoutEl.className = "sol-islider-readout";

    const ticksWrap = document.createElement("div");
    ticksWrap.className = "sol-islider-ticks";

    overlay.append(labelEl, readoutEl, ticksWrap);

    const thumb = document.createElement("div");
    thumb.className = "sol-islider-thumb";
    const thumbInner = document.createElement("div");
    thumbInner.className = "sol-islider-thumb-inner";
    const capTop = document.createElement("span");
    capTop.className = "sol-islider-cap-top";
    const stem = document.createElement("span");
    stem.className = "sol-islider-stem";
    const capBot = document.createElement("span");
    capBot.className = "sol-islider-cap-bot";
    thumbInner.append(capTop, stem, capBot);
    thumb.appendChild(thumbInner);

    root.append(fillClip, overlay, thumb);

    // Insert wrapper right where input lives, and keep native input inside hidden
    input.parentNode.insertBefore(root, input);
    root.appendChild(input);
    input.classList.add("sol-islider-native");

    let width = 220;
    let labelWidth = 0;
    let readoutWidth = 0;
    let dragging = false;
    let activePointerId = null;

    function getBounds() {
      const min = parseFloat(input.min);
      const max = parseFloat(input.max);
      const step = parseFloat(input.step);
      return {
        min: Number.isFinite(min) ? min : 0,
        max: Number.isFinite(max) ? max : 100,
        step: Number.isFinite(step) && step > 0 ? step : 1,
      };
    }

    function snapVal(raw) {
      const { min, max, step } = getBounds();
      const snapped = min + Math.round((raw - min) / step) * step;
      const clamped = Math.max(min, Math.min(max, snapped));
      const decimals = step < 1 ? Math.min(4, String(step).split(".")[1]?.length || 1) : 0;
      return Number(clamped.toFixed(decimals));
    }

    function measure() {
      const r = root.getBoundingClientRect();
      if (r.width > 0) width = r.width;
      labelWidth = labelText ? labelEl.getBoundingClientRect().width : 0;
      readoutWidth = readoutEl.getBoundingClientRect().width;
      renderTicks();
      syncVisual(false);
    }

    function renderTicks() {
      ticksWrap.innerHTML = "";
      const endX = Math.max(HANDLE_START, width - HANDLE_END_INSET);
      if (endX <= HANDLE_START + 8) return;
      const labelStart = TEXT_INSET;
      const labelEnd = TEXT_INSET + labelWidth;
      const readoutStart = width - TEXT_INSET - readoutWidth;
      const readoutEnd = width - TEXT_INSET;

      for (let i = 0; i < STOP_COUNT; i++) {
        const x = HANDLE_START + (i / (STOP_COUNT - 1)) * (endX - HANDLE_START);
        const hitsLabel = labelWidth > 0 && x + 2 >= labelStart && x - 2 <= labelEnd;
        const hitsReadout = readoutWidth > 0 && x + 2 >= readoutStart && x - 2 <= readoutEnd;
        if (hitsLabel || hitsReadout) continue;
        const dot = document.createElement("span");
        dot.className = "sol-islider-tick";
        dot.style.left = `${x.toFixed(1)}px`;
        ticksWrap.appendChild(dot);
      }
    }

    function updateReadoutText(val) {
      if (externalReadout && externalReadout.textContent && externalReadout.textContent.trim()) {
        readoutEl.textContent = externalReadout.textContent.trim();
      } else {
        readoutEl.textContent = formatDefault(input, val);
      }
    }

    function syncVisual(glide) {
      const liveRect = root.getBoundingClientRect();
      if (liveRect.width > 0) width = liveRect.width;
      const { min, max } = getBounds();
      const val = parseFloat(input.value);
      const cur = Number.isFinite(val) ? val : min;
      const frac = max > min ? Math.max(0, Math.min(1, (cur - min) / (max - min))) : 0;
      const endX = Math.max(HANDLE_START, width - HANDLE_END_INSET);
      const handleX = HANDLE_START + frac * (endX - HANDLE_START);

      root.classList.toggle("is-gliding", !!glide && !dragging);
      updateReadoutText(cur);

      const fillRight = handleX >= endX - 0.5 ? width - 2 : handleX + 8;
      const fillX = fillRight - width + 2;
      fillEl.style.transform = `translateX(${fillX.toFixed(2)}px)`;
      thumb.style.transform = `translateX(${handleX.toFixed(2)}px)`;

      // Progressive 6px thumb parting around label and readout
      const overlap = (start, end) =>
        end <= start ? 0 : Math.max(0, Math.min(1, (handleX + 4 - start) / 6, (end - handleX) / 6));
      const split = Math.max(
        labelWidth > 0 ? overlap(TEXT_INSET, TEXT_INSET + labelWidth) : 0,
        readoutWidth > 0 ? overlap(width - TEXT_INSET - readoutWidth, width - TEXT_INSET) : 0,
      );
      stem.style.opacity = String((1 - split).toFixed(3));
      capTop.style.transform = `translateY(${(-split * 2).toFixed(2)}px)`;
      capBot.style.transform = `translateY(${(split * 2).toFixed(2)}px)`;

      root.setAttribute("aria-valuemin", String(min));
      root.setAttribute("aria-valuemax", String(max));
      root.setAttribute("aria-valuenow", String(cur));
    }

    function commitFromClientX(clientX, isFinal) {
      const r = root.getBoundingClientRect();
      if (!r.width) return;
      width = r.width;
      const endX = Math.max(HANDLE_START, width - HANDLE_END_INSET);
      const x = Math.max(HANDLE_START, Math.min(endX, clientX - r.left - 2));
      const frac = endX > HANDLE_START ? (x - HANDLE_START) / (endX - HANDLE_START) : 0;
      const { min, max } = getBounds();
      const nextVal = snapVal(min + frac * (max - min));
      const changed = String(nextVal) !== String(input.value);
      if (changed) {
        nativeValueDesc.set.call(input, String(nextVal));
        input.dispatchEvent(new Event("input", { bubbles: true }));
      }
      if (isFinal) {
        input.dispatchEvent(new Event("change", { bubbles: true }));
      }
      syncVisual(false);
    }

    // Intercept programmatic `input.value = ...` updates from app.js / studio-wizard.js
    const nativeValueDesc = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value");
    Object.defineProperty(input, "value", {
      configurable: true,
      get() {
        return nativeValueDesc.get.call(this);
      },
      set(v) {
        nativeValueDesc.set.call(this, v);
        if (!dragging) {
          requestAnimationFrame(() => syncVisual(true));
        }
      },
    });

    let txtObs = null;
    if (externalReadout) {
      txtObs = new MutationObserver(() => {
        readoutEl.textContent = externalReadout.textContent.trim();
        const nw = readoutEl.getBoundingClientRect().width;
        if (Math.abs(nw - readoutWidth) > 2) {
          readoutWidth = nw;
          renderTicks();
        }
      });
      txtObs.observe(externalReadout, { childList: true, characterData: true, subtree: true });
    }

    root.addEventListener("pointerdown", (ev) => {
      if (!ev.isTrusted || ev.target === input || ev.button !== 0 || input.disabled) return;
      ev.preventDefault();
      ev.stopPropagation();
      dragging = true;
      activePointerId = ev.pointerId;
      root.classList.add("is-dragging");
      root.classList.remove("is-gliding");
      try { root.setPointerCapture(ev.pointerId); } catch (_) {}
      input.dispatchEvent(new PointerEvent("pointerdown", { bubbles: false }));
      commitFromClientX(ev.clientX, false);
    });

    root.addEventListener("pointermove", (ev) => {
      if (!dragging || ev.pointerId !== activePointerId) return;
      ev.preventDefault();
      commitFromClientX(ev.clientX, false);
    });

    const endDrag = (ev) => {
      if (!dragging || ev.pointerId !== activePointerId) return;
      dragging = false;
      activePointerId = null;
      root.classList.remove("is-dragging");
      try { root.releasePointerCapture(ev.pointerId); } catch (_) {}
      commitFromClientX(ev.clientX, true);
      input.dispatchEvent(new PointerEvent("pointerup", { bubbles: false }));
      syncVisual(true);
    };

    root.addEventListener("pointerup", endDrag);
    root.addEventListener("pointercancel", endDrag);

    root.addEventListener("keydown", (ev) => {
      if (input.disabled) return;
      const { min, max, step } = getBounds();
      const cur = parseFloat(input.value) || min;
      let next = null;
      if (ev.key === "ArrowRight" || ev.key === "ArrowUp") next = snapVal(cur + step);
      else if (ev.key === "ArrowLeft" || ev.key === "ArrowDown") next = snapVal(cur - step);
      else if (ev.key === "Home") next = min;
      else if (ev.key === "End") next = max;
      if (next !== null) {
        ev.preventDefault();
        nativeValueDesc.set.call(input, String(next));
        input.dispatchEvent(new Event("input", { bubbles: true }));
        input.dispatchEvent(new Event("change", { bubbles: true }));
        syncVisual(true);
      }
    });

    const ro = new ResizeObserver(measure);
    ro.observe(root);
    root.__solenneSliderCleanup = () => {
      try { ro.disconnect(); } catch (_) {}
      try { if (txtObs) txtObs.disconnect(); } catch (_) {}
    };
    requestAnimationFrame(measure);
  }

  function enhanceAll(scope = document) {
    scope.querySelectorAll('input[type="range"]').forEach(enhanceSlider);
  }

  function boot() {
    enhanceAll(document);
    const mo = new MutationObserver((mutations) => {
      for (const m of mutations) {
        for (const node of m.removedNodes) {
          if (node.nodeType !== 1) continue;
          if (typeof node.__solenneSliderCleanup === "function") node.__solenneSliderCleanup();
          if (node.querySelectorAll) {
            node.querySelectorAll(".sis-root").forEach((el) => {
              if (typeof el.__solenneSliderCleanup === "function") el.__solenneSliderCleanup();
            });
          }
        }
        for (const node of m.addedNodes) {
          if (node.nodeType !== 1) continue;
          if (node.matches && node.matches('input[type="range"]')) enhanceSlider(node);
          else if (node.querySelectorAll) enhanceAll(node);
        }
      }
    });
    mo.observe(document.body, { childList: true, subtree: true });
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", boot);
  } else {
    boot();
  }
})();
