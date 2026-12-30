/* Solenne PC — Full 5-Step First-Time Setup Wizard (v1.0.0, Android-Twin Flow) */
(() => {
  const getInvoke = () => window.__TAURI__?.core?.invoke;

  let overlay = null;
  let isOpen = false;
  let dismissedThisSession = false;
  let isWalkthrough = true;
  let currentStep = "welcome"; // "welcome" | "appearance" | "system" | "mode" | "wireless" | "wired" | "done"
  let chosenMode = "wireless";
  let lastState = null;
  let usbPollTimer = null;
  let firewallBusy = false;

  // Preferences staged during first-time setup
  let prefAutoStart = false;
  let prefUsbAutoBridge = true;
  let prefInitialized = false;

  const MARK_SVG = `
    <svg width="26" height="26" viewBox="0 0 64 64" fill="currentColor" aria-hidden="true">
      <path d="M9.18,4.00 H24.92 A5.18,5.18 0 0,1 30.10,9.18 A20.92,20.92 0 0,1 9.18,30.10 A5.18,5.18 0 0,1 4.00,24.92 V9.18 A5.18,5.18 0 0,1 9.18,4.00 Z" transform="rotate(0 32 32)"/>
      <path d="M9.18,4.00 H24.92 A5.18,5.18 0 0,1 30.10,9.18 A20.92,20.92 0 0,1 9.18,30.10 A5.18,5.18 0 0,1 4.00,24.92 V9.18 A5.18,5.18 0 0,1 9.18,4.00 Z" transform="rotate(90 32 32)"/>
      <path d="M9.18,4.00 H24.92 A5.18,5.18 0 0,1 30.10,9.18 A20.92,20.92 0 0,1 9.18,30.10 A5.18,5.18 0 0,1 4.00,24.92 V9.18 A5.18,5.18 0 0,1 9.18,4.00 Z" transform="rotate(180 32 32)"/>
      <path d="M9.18,4.00 H24.92 A5.18,5.18 0 0,1 30.10,9.18 A20.92,20.92 0 0,1 9.18,30.10 A5.18,5.18 0 0,1 4.00,24.92 V9.18 A5.18,5.18 0 0,1 9.18,4.00 Z" transform="rotate(270 32 32)"/>
    </svg>`;

  const CHEVRON_SVG = `
    <svg class="sw-chevron" width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
      <path d="M6 3.5L10.5 8L6 12.5"/>
    </svg>`;

  const STEP_INDEX = {
    welcome: 0,
    appearance: 1,
    system: 2,
    mode: 3,
    wireless: 3,
    wired: 3,
    done: 4,
  };

  function buildDom() {
    if (overlay) return;
    overlay = document.createElement("div");
    overlay.id = "solenneSetupWizard";
    overlay.className = "setup-wizard-overlay hidden";
    overlay.setAttribute("role", "dialog");
    overlay.setAttribute("aria-modal", "true");
    overlay.setAttribute("aria-label", "Solenne Setup");

    overlay.innerHTML = `
      <div class="sw-topbar" data-tauri-drag-region>
        <button id="swBtnBack" class="sw-back-btn invisible" type="button" aria-label="Back">
          <svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
            <path d="M10 3.5L5.5 8L10 12.5"/>
          </svg>
        </button>
        <div id="swStepBars" class="sw-step-bars" aria-hidden="true">
          <span class="sw-step-bar" data-idx="0"></span>
          <span class="sw-step-bar" data-idx="1"></span>
          <span class="sw-step-bar" data-idx="2"></span>
          <span class="sw-step-bar" data-idx="3"></span>
          <span class="sw-step-bar" data-idx="4"></span>
        </div>
        <button id="swBtnSkip" class="sw-skip-btn" type="button">Skip</button>
      </div>

      <div class="sw-stage">
        <!-- STEP 1: Welcome -->
        <section class="sw-step active" data-step="welcome">
          <div class="sw-brand-row">
            <span class="sw-brand-icon">${MARK_SVG}</span>
            <h1 class="sw-title">Welcome to Solenne</h1>
          </div>
          <p class="sw-subtitle">Turn your Android phone into a quiet, local desk dock for Windows.</p>

          <div class="sw-feature-list">
            <div class="sw-feature-item">
              <span class="sw-feature-num">01</span>
              <div>
                <div class="sw-feature-title">Live desk clock &amp; media controller</div>
                <div class="sw-feature-sub">Real-time artwork, lyrics, volume mixer, and custom Macro Deck controls.</div>
              </div>
            </div>
            <div class="sw-feature-item">
              <span class="sw-feature-num">02</span>
              <div>
                <div class="sw-feature-title">Private local sync</div>
                <div class="sw-feature-sub">Local-First (Direct LAN / USB Sync) over encrypted TLS — optional weather and lyrics lookups use external services when enabled.</div>
              </div>
            </div>
            <div class="sw-feature-item">
              <span class="sw-feature-num">03</span>
              <div>
                <div class="sw-feature-title">Ultra-light tray daemon</div>
                <div class="sw-feature-sub">Stays under 15 MB RAM in the background when closed to the system tray.</div>
              </div>
            </div>
          </div>

          <div class="sw-footer">
            <button id="swBtnWelcomeNext" class="sw-btn-primary" type="button">Get Started</button>
          </div>
        </section>

        <!-- STEP 2: Appearance (Live 3-Theme Picker) -->
        <section class="sw-step" data-step="appearance">
          <div class="sw-kicker">Step 2 of 5</div>
          <h1 class="sw-title">Choose your look</h1>
          <p class="sw-subtitle">Pick a monochrome surface. You can switch anytime in Settings.</p>

          <div class="sw-theme-grid">
            <button class="sw-theme-card" data-sw-theme="greyish_black" type="button">
              <div class="sw-theme-swatch dark"></div>
              <div class="sw-theme-name">Dark</div>
              <div class="sw-theme-desc">Matte charcoal</div>
            </button>
            <button class="sw-theme-card" data-sw-theme="creamy_white" type="button">
              <div class="sw-theme-swatch light"></div>
              <div class="sw-theme-name">Creamy light</div>
              <div class="sw-theme-desc">Warm paper</div>
            </button>
            <button class="sw-theme-card" data-sw-theme="blurred_glass" type="button">
              <div class="sw-theme-swatch glass"></div>
              <div class="sw-theme-name">Clear glass</div>
              <div class="sw-theme-desc">Frosted acrylic</div>
            </button>
          </div>

          <div class="sw-footer">
            <button id="swBtnThemeNext" class="sw-btn-primary" type="button">Continue</button>
          </div>
        </section>

        <!-- STEP 3: System & Network -->
        <section class="sw-step" data-step="system">
          <div class="sw-kicker">Step 3 of 5</div>
          <h1 class="sw-title">System &amp; network</h1>
          <p class="sw-subtitle">Allow local network sync and choose how Solenne runs in the background.</p>

          <div class="sw-card">
            <div class="sw-row">
              <div>
                <div id="swPcName" class="sw-row-label">Windows PC</div>
                <div id="swPcAddr" class="sw-row-sub">Detecting network...</div>
              </div>
              <span class="sw-ok-text"><span class="sw-dot green"></span>Ready</span>
            </div>
            <div class="sw-row">
              <div>
                <div class="sw-row-label">Windows Firewall</div>
                <div id="swFwSub" class="sw-row-sub">Checking port 9443...</div>
              </div>
              <div id="swFwAction"></div>
            </div>
            <div class="sw-row">
              <div>
                <div class="sw-row-label">Start with Windows</div>
                <div class="sw-row-sub">Launch quietly in the system tray when you sign in</div>
              </div>
              <label class="switch">
                <input id="swToggleAutoStart" type="checkbox" />
                <span class="switch-track"></span>
              </label>
            </div>
            <div class="sw-row">
              <div>
                <div class="sw-row-label">Auto-connect via USB cable</div>
                <div class="sw-row-sub">Automatically link your phone whenever plugged in</div>
              </div>
              <label class="switch">
                <input id="swToggleUsbBridge" type="checkbox" checked />
                <span class="switch-track"></span>
              </label>
            </div>
          </div>

          <div id="swSystemError" class="sw-error"></div>

          <div class="sw-footer">
            <button id="swBtnSystemNext" class="sw-btn-primary" type="button">Continue</button>
          </div>
        </section>

        <!-- STEP 4: Connect Mode (Wi-Fi Pairing or Auto-USB ADB Bridge) -->
        <section class="sw-step" data-step="mode">
          <div id="swModeKicker" class="sw-kicker">Step 4 of 5</div>
          <h1 class="sw-title">Connect your phone</h1>
          <p class="sw-subtitle">Choose how to pair your Android phone with this PC.</p>

          <div class="sw-option-stack">
            <button id="swChooseWireless" class="sw-option-card" type="button">
              <div class="sw-option-icon">
                <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M5 12.55a11 11 0 0 1 14.08 0"/><path d="M8.53 16.11a6 6 0 0 1 6.95 0"/><circle cx="12" cy="19.5" r="1" fill="currentColor"/>
                </svg>
              </div>
              <div class="sw-option-body">
                <div class="sw-option-title">Wi-Fi Pairing</div>
                <div class="sw-option-sub">Enter your PC address and 6-digit pairing code</div>
              </div>
              ${CHEVRON_SVG}
            </button>

            <button id="swChooseWired" class="sw-option-card" type="button">
              <div class="sw-option-icon">
                <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M12 2v14"/><path d="M8 6l4-4 4 4"/><circle cx="12" cy="19" r="3"/><path d="M7 11v2a2 2 0 0 0 2 2h3"/><path d="M17 9v2a2 2 0 0 1-2 2h-3"/>
                </svg>
              </div>
              <div class="sw-option-body">
                <div class="sw-option-title">USB Auto-Bridge</div>
                <div class="sw-option-sub">Connect over USB cable with automatic ADB bridge</div>
              </div>
              ${CHEVRON_SVG}
            </button>
          </div>

          <div class="sw-apk-card" aria-label="Download Solenne Android APK">
            <div id="swModeApkQrBox" class="sw-apk-qr-box" aria-label="Android APK download QR code">
              <span class="sw-ttl" style="color:#555;text-align:center;">QR</span>
            </div>
            <div class="sw-apk-body">
              <div class="sw-apk-kicker">Android companion</div>
              <div class="sw-apk-title">Need the Android app?</div>
              <div class="sw-apk-sub">Scan with your phone camera to download the latest Solenne APK from GitHub Releases.</div>
              <div class="sw-apk-actions">
                <button id="swBtnCopyApkUrl" class="sw-text-btn" type="button">Copy APK link</button>
              </div>
            </div>
          </div>

          <div id="swModeSkipWrap" class="sw-link-row" style="margin-top:16px;">
            <button id="swBtnSkipPairing" class="sw-text-btn" type="button">Skip pairing for now</button>
          </div>
        </section>

        <!-- STEP 4A: Wi-Fi Pairing (6-digit code) -->
        <section class="sw-step" data-step="wireless">
          <div id="swWirelessKicker" class="sw-kicker">Step 4 of 5</div>
          <h1 class="sw-title">Wi-Fi Pairing</h1>
          <div id="swWirelessMeta" class="sw-status-line ready">
            <span class="sw-dot green"></span>
            <span id="swWirelessHost">Ready on Wi-Fi</span>
          </div>

          <div class="sw-wireless-card">
            <div id="swQrBox" class="sw-qr-box" aria-label="Pairing QR code">
              <span class="sw-ttl" style="color:#555;text-align:center;">Generating QR...</span>
            </div>
            <div class="sw-code-col">
              <span class="sw-code-kicker">PC Address</span>
              <div id="swWirelessIpDisplay" class="sw-row-label mono-num" style="font-size:15px;letter-spacing:0.02em;">Detecting...</div>
              <span class="sw-code-kicker" style="margin-top:6px;">6-digit pairing code</span>
              <div id="swCodeDisplay" class="sw-code-big">--- ---</div>
              <div class="sw-code-meta">
                <span id="swCodeTtl" class="sw-ttl">Generating...</span>
                <button id="swBtnRefreshCode" class="sw-text-btn" type="button">New code</button>
              </div>
            </div>
          </div>

          <p class="sw-subtitle" style="margin-top:16px;">Scan the QR code in Solenne on Android, or enter the 6-digit pairing code above.</p>

          <div class="sw-apk-drawer">
            <button id="swBtnToggleApkQr" class="sw-apk-toggle" type="button" aria-expanded="false">
              <span>Need the Android app? Show APK download QR</span>
              <svg class="sw-apk-caret" width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <path d="M4 6l4 4 4-4"/>
              </svg>
            </button>
            <div id="swWirelessApkPanel" class="sw-apk-panel hidden">
              <div id="swWirelessApkQrBox" class="sw-apk-qr-box" aria-label="Android APK download QR code"></div>
              <div class="sw-apk-body">
                <div class="sw-apk-title">Download Solenne APK</div>
                <div class="sw-apk-sub">Scan with your phone camera to open the latest GitHub Release and install Solenne on Android.</div>
                <div class="sw-apk-actions">
                  <button id="swBtnCopyApkUrlWireless" class="sw-text-btn" type="button">Copy APK link</button>
                </div>
              </div>
            </div>
          </div>
        </section>

        <!-- STEP 4B: USB Auto-Bridge (ADB) -->
        <section class="sw-step" data-step="wired">
          <div id="swWiredKicker" class="sw-kicker">Step 4 of 5</div>
          <h1 class="sw-title">USB Auto-Bridge</h1>
          <div id="swWiredStatusLine" class="sw-status-line">
            <span id="swWiredDot" class="sw-dot"></span>
            <span id="swWiredStatusText">Waiting for USB cable...</span>
          </div>

          <div id="swWiredCodeCard" class="sw-wired-code-card" style="display:none;">
            <span class="sw-code-kicker">Host: 127.0.0.1 · 6-digit pairing code</span>
            <div id="swWiredCodeDisplay" class="sw-code-big">--- ---</div>
            <div class="sw-code-meta">
              <span id="swWiredTtl" class="sw-ttl">Generating...</span>
              <button id="swBtnWiredRefreshCode" class="sw-text-btn" type="button">New code</button>
            </div>
          </div>

          <div id="swWiredChecklist" class="sw-wired-steps">
            <div class="sw-wired-line">1. Connect your phone to this PC with a USB cable</div>
            <div class="sw-wired-line">2. Enable USB debugging on Android and tap Allow</div>
            <div class="sw-wired-line">3. Open Solenne on Android, keep host as 127.0.0.1, and enter the 6-digit code</div>
          </div>

          <div class="sw-footer">
            <button id="swBtnRetryUsb" class="sw-btn-primary" type="button">Check USB again</button>
            <div class="sw-link-row">
              <button id="swBtnSwitchWireless" class="sw-text-btn" type="button">Use Wi-Fi Pairing instead</button>
            </div>
          </div>
        </section>

        <!-- STEP 5: Done -->
        <section class="sw-step sw-done-wrap" data-step="done">
          <div class="sw-seal">
            <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M5 12.5l4.5 4.5L19 7.5"/>
            </svg>
          </div>
          <h1 id="swDoneTitle" class="sw-title">You're all set</h1>
          <p id="swDoneSub" class="sw-subtitle">Solenne is ready on your PC. You can connect a phone anytime from Devices.</p>

          <div class="sw-footer" style="width:100%;max-width:260px;">
            <button id="swBtnFinish" class="sw-btn-primary" type="button">Open Solenne</button>
          </div>
        </section>
      </div>
    `;

    document.body.appendChild(overlay);
    bindEvents();
  }

  function updateStepIndicators() {
    const barsWrap = document.getElementById("swStepBars");
    if (barsWrap) {
      barsWrap.classList.toggle("hidden", !isWalkthrough);
      const idx = STEP_INDEX[currentStep] ?? 0;
      barsWrap.querySelectorAll(".sw-step-bar").forEach((bar) => {
        const bIdx = Number(bar.dataset.idx);
        bar.classList.toggle("active", bIdx === idx);
        bar.classList.toggle("done", bIdx < idx);
      });
    }

    ["swModeKicker", "swWirelessKicker", "swWiredKicker"].forEach((id) => {
      const el = document.getElementById(id);
      if (el) el.style.display = isWalkthrough ? "" : "none";
    });

    const skipPairWrap = document.getElementById("swModeSkipWrap");
    if (skipPairWrap) {
      skipPairWrap.style.display = isWalkthrough ? "flex" : "none";
    }
  }

  function setStep(step) {
    currentStep = step;
    stopUsbPoll();

    overlay.querySelectorAll(".sw-step").forEach((el) => {
      el.classList.toggle("active", el.dataset.step === step);
    });

    const backBtn = document.getElementById("swBtnBack");
    const skipBtn = document.getElementById("swBtnSkip");
    const showBack =
      step === "appearance" ||
      step === "system" ||
      step === "mode" ||
      step === "wireless" ||
      step === "wired";
    backBtn.classList.toggle("invisible", !showBack);
    skipBtn.style.visibility = step === "done" ? "hidden" : "visible";
    skipBtn.textContent = isWalkthrough ? "Skip" : "Close";

    updateStepIndicators();

    if (step === "wireless") {
      ensurePairCode();
    } else if (step === "wired") {
      ensurePairCode();
      triggerUsbBridge();
      usbPollTimer = window.setInterval(triggerUsbBridge, 3000);
    }
  }

  function stopUsbPoll() {
    if (usbPollTimer) {
      window.clearInterval(usbPollTimer);
      usbPollTimer = null;
    }
  }

  async function ensurePairCode(force = false) {
    const invoke = getInvoke();
    if (!invoke) return;
    if (force || !lastState?.pairing_code || (lastState?.pairing_ttl_secs ?? 0) < 25) {
      try {
        const next = await invoke("generate_pair_code");
        sync(next);
      } catch (_) {}
    }
  }

  async function triggerUsbBridge() {
    if (document.hidden) return;
    const invoke = getInvoke();
    if (!invoke || !isOpen || currentStep !== "wired") return;
    try {
      const next = await invoke("bridge_usb_now");
      sync(next);
    } catch (_) {}
  }

  async function applyWizardTheme(mode) {
    document.documentElement.setAttribute("data-theme", mode);
    const invoke = getInvoke();
    if (!invoke || !lastState?.settings) return;
    try {
      const next = await invoke("update_pc_settings", {
        settings: { ...lastState.settings, theme_mode: mode },
      });
      sync(next);
    } catch (_) {}
  }

  async function finishWizard() {
    stopUsbPoll();
    dismissedThisSession = true;
    close();
    const invoke = getInvoke();
    if (invoke) {
      try {
        await invoke("complete_setup_wizard", {
          autoStart: isWalkthrough ? prefAutoStart : null,
          usbAutoBridge: isWalkthrough ? prefUsbAutoBridge : null,
        });
      } catch (_) {}
    }
  }

  function open(startStep = "welcome", opts = {}) {
    buildDom();
    isWalkthrough =
      typeof opts.walkthrough === "boolean"
        ? opts.walkthrough
        : startStep === "welcome";
    isOpen = true;
    overlay.classList.remove("hidden");
    requestAnimationFrame(() => overlay.classList.add("visible"));
    setStep(startStep);
    if (lastState) renderWizardData(lastState);
  }

  function close() {
    stopUsbPoll();
    isOpen = false;
    if (!overlay) return;
    overlay.classList.remove("visible");
    window.setTimeout(() => {
      if (!isOpen && overlay) overlay.classList.add("hidden");
    }, 280);
  }

  function formatCode(code) {
    if (!code) return "--- ---";
    const clean = String(code).replace(/\D/g, "");
    return clean.length === 6 ? `${clean.slice(0, 3)} ${clean.slice(3)}` : clean;
  }

  function renderWizardData(state) {
    if (!overlay || !state) return;

    const s = state.settings || {};
    const pcName = state.pc_name || "Windows PC";
    const rawIp = (state.pc_ip || "").trim();
    const hasLanIp = Boolean(rawIp) && rawIp !== "127.0.0.1" && rawIp !== "0.0.0.0";
    const pcIp = hasLanIp ? rawIp : "";
    const wsPort = state.ws_port || 9443;

    // Sync initial toggles once
    if (!prefInitialized) {
      prefAutoStart = s.auto_start ?? false;
      prefUsbAutoBridge = s.usb_auto_bridge ?? true;
      prefInitialized = true;
    }
    const autoEl = document.getElementById("swToggleAutoStart");
    const usbEl = document.getElementById("swToggleUsbBridge");
    if (autoEl) autoEl.checked = prefAutoStart;
    if (usbEl) usbEl.checked = prefUsbAutoBridge;

    // Step 2: Highlight active theme card
    const activeTheme = s.theme_mode || "blurred_glass";
    overlay.querySelectorAll(".sw-theme-card").forEach((card) => {
      card.classList.toggle("active", card.dataset.swTheme === activeTheme);
    });

    // Step 3: Network & Firewall
    const pcNameEl = document.getElementById("swPcName");
    const pcAddrEl = document.getElementById("swPcAddr");
    if (pcNameEl) pcNameEl.textContent = pcName;
    if (pcAddrEl) pcAddrEl.textContent = hasLanIp ? `${pcIp}:${wsPort}` : "No Wi-Fi network detected";

    const fwStatus = state.firewall_status || "Checking...";
    const fwAllowed = fwStatus.toLowerCase().startsWith("allowed");
    const fwSub = document.getElementById("swFwSub");
    const fwAction = document.getElementById("swFwAction");
    if (fwSub) fwSub.textContent = fwAllowed ? `Port ${wsPort} allowed` : fwStatus;
    if (fwAction) {
      if (fwAllowed) {
        fwAction.innerHTML = `<span class="sw-ok-text"><span class="sw-dot green"></span>Allowed</span>`;
      } else {
        fwAction.innerHTML = `<button id="swBtnAllowFw" class="sw-inline-btn" type="button" ${firewallBusy ? "disabled" : ""}>${firewallBusy ? "Allowing..." : "Allow"}</button>`;
        const btn = document.getElementById("swBtnAllowFw");
        if (btn) {
          btn.addEventListener("click", async () => {
            const invoke = getInvoke();
            if (!invoke || firewallBusy) return;
            firewallBusy = true;
            const errEl = document.getElementById("swSystemError");
            if (errEl) errEl.textContent = "";
            renderWizardData(lastState);
            try {
              const next = await invoke("allow_firewall_port");
              firewallBusy = false;
              sync(next);
            } catch (err) {
              firewallBusy = false;
              if (errEl) errEl.textContent = String(err);
              renderWizardData(lastState);
            }
          });
        }
      }
    }

    // Shared 6-digit code & TTL
    const formattedCode = formatCode(state.pairing_code);
    const ttl = state.pairing_ttl_secs || 0;
    const ttlText = ttl > 0 ? `Expires in ${ttl}s` : "Tap New code";

    // Step 4A: Wi-Fi Pairing
    const wHost = document.getElementById("swWirelessHost");
    if (wHost) wHost.textContent = hasLanIp ? `${pcName} · ${pcIp}` : `${pcName} · Connect PC to Wi-Fi`;
    const wIp = document.getElementById("swWirelessIpDisplay");
    if (wIp) wIp.textContent = hasLanIp ? pcIp : "No Wi-Fi LAN IP detected";
    const codeEl = document.getElementById("swCodeDisplay");
    const ttlEl = document.getElementById("swCodeTtl");
    if (codeEl) codeEl.textContent = formattedCode;
    if (ttlEl) ttlEl.textContent = ttlText;

    // Render QR SVGs cleanly as sanitized inline SVG (100% WebView2 + CSP safe, zero innerHTML)
    const renderSanitizedQrSvg = (box, svgStr, ariaLabel) => {
      if (!box) return false;
      const raw = typeof svgStr === "string" ? svgStr.trim() : "";
      if (!raw.includes("<svg")) return false;
      if (box.dataset.lastQr === raw) return true;
      try {
        const doc = new DOMParser().parseFromString(raw, "image/svg+xml");
        const srcSvg = doc.querySelector("svg");
        if (!srcSvg) return false;
        const SVG_NS = "http://www.w3.org/2000/svg";
        const cleanSvg = document.createElementNS(SVG_NS, "svg");
        const vb =
          srcSvg.getAttribute("viewBox") ||
          `0 0 ${srcSvg.getAttribute("width") || "200"} ${srcSvg.getAttribute("height") || "200"}`;
        cleanSvg.setAttribute("viewBox", vb);
        cleanSvg.setAttribute("width", "100%");
        cleanSvg.setAttribute("height", "100%");
        cleanSvg.setAttribute("role", "img");
        cleanSvg.setAttribute("aria-label", ariaLabel);
        cleanSvg.setAttribute("shape-rendering", "crispEdges");
        const ALLOWED_ATTRS = new Set(["x", "y", "width", "height", "d", "fill", "stroke"]);
        srcSvg.querySelectorAll("rect, path").forEach((node) => {
          const el = document.createElementNS(SVG_NS, node.tagName.toLowerCase());
          for (const attr of node.attributes) {
            if (ALLOWED_ATTRS.has(attr.name)) {
              el.setAttribute(attr.name, attr.value);
            }
          }
          cleanSvg.appendChild(el);
        });
        if (cleanSvg.childElementCount === 0) return false;
        box.dataset.lastQr = raw;
        box.replaceChildren(cleanSvg);
        return true;
      } catch (_) {
        return false;
      }
    };

    const qrBox = document.getElementById("swQrBox");
    if (qrBox) {
      const rendered = renderSanitizedQrSvg(qrBox, state.pairing_qr_svg, "Solenne Wi-Fi pairing QR code");
      if (!rendered) {
        const key = hasLanIp ? "__gen__" : "__no_wifi__";
        if (qrBox.dataset.lastQr !== key) {
          qrBox.dataset.lastQr = key;
          qrBox.replaceChildren();
          const sp = document.createElement("span");
          sp.className = "sw-ttl";
          sp.style.color = "#555";
          sp.style.textAlign = "center";
          sp.textContent = hasLanIp ? "Generating QR..." : "Connect PC to Wi-Fi for QR";
          qrBox.appendChild(sp);
        }
      }
    }

    // Render Android APK Download QR on both Mode step and Wireless drawer
    renderSanitizedQrSvg(
      document.getElementById("swModeApkQrBox"),
      state.apk_download_qr_svg,
      "Download Solenne Android APK QR code",
    );
    renderSanitizedQrSvg(
      document.getElementById("swWirelessApkQrBox"),
      state.apk_download_qr_svg,
      "Download Solenne Android APK QR code",
    );

    // Step 4B: Wired USB
    const usbStr = state.usb_status || "";
    const usbOk = usbStr.toLowerCase().includes("bridged");
    const wiredLine = document.getElementById("swWiredStatusLine");
    const wiredDot = document.getElementById("swWiredDot");
    const wiredText = document.getElementById("swWiredStatusText");
    const wiredCodeCard = document.getElementById("swWiredCodeCard");
    const wiredChecklist = document.getElementById("swWiredChecklist");
    const wiredRetryBtn = document.getElementById("swBtnRetryUsb");
    const wiredCodeDisplay = document.getElementById("swWiredCodeDisplay");
    const wiredTtl = document.getElementById("swWiredTtl");

    if (wiredLine) wiredLine.classList.toggle("ready", usbOk);
    if (wiredDot) wiredDot.classList.toggle("green", usbOk);
    if (wiredText) wiredText.textContent = usbOk ? "USB Ready" : "Waiting for USB cable...";
    if (wiredCodeCard) wiredCodeCard.style.display = usbOk ? "flex" : "none";
    if (wiredChecklist) wiredChecklist.style.display = usbOk ? "none" : "block";
    if (wiredRetryBtn) wiredRetryBtn.style.display = usbOk ? "none" : "block";
    if (wiredCodeDisplay) wiredCodeDisplay.textContent = formattedCode;
    if (wiredTtl) wiredTtl.textContent = ttlText;

    // Auto-advance to Step 5 as soon as a phone connects
    const connected = state.connected_devices || [];
    if (isOpen && (currentStep === "wireless" || currentStep === "wired") && connected.length > 0) {
      const dev = connected[0];
      const doneTitle = document.getElementById("swDoneTitle");
      const doneSub = document.getElementById("swDoneSub");
      if (doneTitle) doneTitle.textContent = dev.name || "Connected";
      if (doneSub) {
        doneSub.textContent =
          chosenMode === "wired"
            ? "Paired and connected over USB cable."
            : `Paired and connected over Wi-Fi (${pcIp}).`;
      }
      setStep("done");
    }
  }

  function bindEvents() {
    document.getElementById("swBtnBack").addEventListener("click", () => {
      if (currentStep === "appearance") setStep("welcome");
      else if (currentStep === "system") setStep("appearance");
      else if (currentStep === "mode") {
        if (isWalkthrough) setStep("system");
        else close();
      } else if (currentStep === "wireless" || currentStep === "wired") {
        setStep("mode");
      }
    });

    document.getElementById("swBtnSkip").addEventListener("click", () => {
      if (isWalkthrough) finishWizard();
      else close();
    });

    document.getElementById("swBtnWelcomeNext").addEventListener("click", () => setStep("appearance"));
    document.getElementById("swBtnThemeNext").addEventListener("click", () => setStep("system"));
    document.getElementById("swBtnSystemNext").addEventListener("click", () => setStep("mode"));

    overlay.querySelectorAll(".sw-theme-card").forEach((card) => {
      card.addEventListener("click", () => applyWizardTheme(card.dataset.swTheme));
    });

    document.getElementById("swToggleAutoStart").addEventListener("change", (e) => {
      prefAutoStart = Boolean(e.target.checked);
    });
    document.getElementById("swToggleUsbBridge").addEventListener("change", (e) => {
      prefUsbAutoBridge = Boolean(e.target.checked);
    });

    document.getElementById("swChooseWireless").addEventListener("click", () => {
      chosenMode = "wireless";
      setStep("wireless");
    });

    document.getElementById("swChooseWired").addEventListener("click", () => {
      chosenMode = "wired";
      setStep("wired");
    });

    document.getElementById("swBtnSkipPairing").addEventListener("click", () => {
      const doneTitle = document.getElementById("swDoneTitle");
      const doneSub = document.getElementById("swDoneSub");
      if (doneTitle) doneTitle.textContent = "You're all set";
      if (doneSub) doneSub.textContent = "Solenne is ready on your PC. Pair your phone anytime from Devices.";
      setStep("done");
    });

    document.getElementById("swBtnRefreshCode").addEventListener("click", () => ensurePairCode(true));
    document.getElementById("swBtnWiredRefreshCode").addEventListener("click", () => ensurePairCode(true));
    document.getElementById("swBtnRetryUsb").addEventListener("click", () => triggerUsbBridge());
    document.getElementById("swBtnSwitchWireless").addEventListener("click", () => {
      chosenMode = "wireless";
      setStep("wireless");
    });
    const APK_URL = "https://github.com/omkarnub/Solenne/releases/latest";
    const wireCopyApkBtn = (btnId) => {
      const btn = document.getElementById(btnId);
      if (!btn) return;
      btn.addEventListener("click", async () => {
        try {
          await navigator.clipboard.writeText(APK_URL);
          btn.textContent = "Link copied";
          window.setTimeout(() => {
            btn.textContent = "Copy APK link";
          }, 1400);
        } catch (_) {}
      });
    };
    wireCopyApkBtn("swBtnCopyApkUrl");
    wireCopyApkBtn("swBtnCopyApkUrlWireless");

    const apkToggle = document.getElementById("swBtnToggleApkQr");
    const apkPanel = document.getElementById("swWirelessApkPanel");
    if (apkToggle && apkPanel) {
      apkToggle.addEventListener("click", () => {
        const isHidden = apkPanel.classList.toggle("hidden");
        apkToggle.setAttribute("aria-expanded", String(!isHidden));
        apkToggle.classList.toggle("open", !isHidden);
      });
    }

    document.getElementById("swBtnFinish").addEventListener("click", () => finishWizard());
  }

  function sync(state) {
    if (!state) return;
    lastState = state;
    const s = state.settings || {};
    const hasPaired = (state.paired_devices || []).length > 0;

    if (!isOpen && !dismissedThisSession && !s.setup_completed && !hasPaired) {
      open("welcome", { walkthrough: true });
    } else if (isOpen) {
      renderWizardData(state);
    }
  }

  window.SolenneSetupWizard = {
    sync,
    open: (startStep = "mode", opts = {}) => {
      dismissedThisSession = false;
      open(startStep, opts);
    },
    openFull: () => {
      dismissedThisSession = false;
      prefInitialized = false;
      open("welcome", { walkthrough: true });
    },
    close,
  };

  document.addEventListener("DOMContentLoaded", () => {
    const reopenBtn = document.getElementById("btnOpenSetupWizard");
    if (reopenBtn) {
      reopenBtn.addEventListener("click", () =>
        window.SolenneSetupWizard.open("mode", { walkthrough: false }),
      );
    }
    const replayBtn = document.getElementById("btnReplayOnboarding");
    if (replayBtn) {
      replayBtn.addEventListener("click", () => window.SolenneSetupWizard.openFull());
    }
  });
})();
