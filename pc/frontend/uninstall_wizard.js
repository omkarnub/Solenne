/* Solenne PC — Full Uninstall & AppData Wipe Wizard (v1.0.0, Monochrome 3-Theme) */
(() => {
  const getInvoke = () => window.__TAURI__?.core?.invoke;

  let overlay = null;
  let isOpen = false;
  let step = "review"; // "review" | "confirm" | "running"
  let previewData = null;
  let busy = false;

  function formatBytes(bytes) {
    const n = Number(bytes) || 0;
    if (n <= 0) return "0 KB";
    if (n < 1024) return `${n} B`;
    if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
    return `${(n / (1024 * 1024)).toFixed(2)} MB`;
  }

  function buildDom() {
    if (overlay) return;
    overlay = document.createElement("div");
    overlay.id = "solenneUninstallWizard";
    overlay.className = "setup-wizard-overlay hidden";
    overlay.setAttribute("role", "dialog");
    overlay.setAttribute("aria-modal", "true");
    overlay.setAttribute("aria-label", "Uninstall Solenne");

    overlay.innerHTML = `
      <div class="sw-topbar" data-tauri-drag-region>
        <button id="uwBtnBack" class="sw-back-btn invisible" type="button" aria-label="Back">
          <svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
            <path d="M10 3.5L5.5 8L10 12.5"/>
          </svg>
        </button>
        <div class="sw-step-bars" aria-hidden="true">
          <span class="sw-step-bar active" data-uw-bar="0"></span>
          <span class="sw-step-bar" data-uw-bar="1"></span>
        </div>
        <button id="uwBtnClose" class="sw-skip-btn" type="button">Cancel</button>
      </div>

      <div class="sw-stage">
        <!-- STEP 1: Review Data & Options -->
        <section class="sw-step active" data-uw-step="review">
          <div class="sw-kicker">Uninstall Wizard · Step 1 of 2</div>
          <h1 class="sw-title">Remove Solenne</h1>
          <p class="sw-subtitle">Review what will be removed from this PC, including all AppData folders and cached settings.</p>

          <div class="sw-card">
            <div class="sw-row">
              <div>
                <div class="sw-row-label">Delete all app data &amp; AppData</div>
                <div id="uwDataSizeSub" class="sw-row-sub">Scanning %LOCALAPPDATA% and %APPDATA%...</div>
              </div>
              <label class="switch">
                <input id="uwToggleAllData" type="checkbox" checked />
                <span class="switch-track"></span>
              </label>
            </div>
            <div class="sw-row">
              <div>
                <div class="sw-row-label">Remove Windows Firewall rule</div>
                <div class="sw-row-sub">Delete inbound TCP 9443 rule (brief UAC prompt)</div>
              </div>
              <label class="switch">
                <input id="uwToggleFirewall" type="checkbox" checked />
                <span class="switch-track"></span>
              </label>
            </div>
          </div>

          <div id="uwPathList" class="uw-path-list" aria-label="Folders to remove"></div>
          <div id="uwModeNote" class="uw-mode-note"></div>

          <div class="sw-footer">
            <button id="uwBtnContinue" class="sw-btn-primary" type="button">Continue</button>
          </div>
        </section>

        <!-- STEP 2: Final Confirmation -->
        <section class="sw-step" data-uw-step="confirm">
          <div class="sw-kicker">Uninstall Wizard · Step 2 of 2</div>
          <h1 class="sw-title">Confirm complete removal</h1>
          <p class="sw-subtitle">This permanently removes paired phone keys, Deck Studio profiles, custom faces, custom fonts, and all AppData folders. This action cannot be undone.</p>

          <div id="uwSummaryCard" class="sw-card">
            <div class="sw-row">
              <div>
                <div class="sw-row-label">Windows startup entry</div>
                <div class="sw-row-sub">HKCU\...\Run\Solenne will be removed</div>
              </div>
              <span class="uw-tag">Remove</span>
            </div>
            <div class="sw-row">
              <div>
                <div class="sw-row-label">AppData &amp; WebView2 storage</div>
                <div id="uwConfirmDataSub" class="sw-row-sub">All %LOCALAPPDATA% and %APPDATA% folders</div>
              </div>
              <span id="uwConfirmDataTag" class="uw-tag danger">Wipe</span>
            </div>
            <div class="sw-row">
              <div>
                <div class="sw-row-label">Firewall rule (TCP 9443)</div>
                <div id="uwConfirmFwSub" class="sw-row-sub">Solenne PC Companion inbound rule</div>
              </div>
              <span id="uwConfirmFwTag" class="uw-tag">Remove</span>
            </div>
          </div>

          <div id="uwError" class="sw-error"></div>

          <div class="sw-footer">
            <button id="uwBtnConfirm" class="sw-btn-primary uw-btn-danger" type="button">Uninstall &amp; Wipe All Data</button>
            <div class="sw-link-row">
              <button id="uwBtnCancelConfirm" class="sw-text-btn" type="button">Keep Solenne</button>
            </div>
          </div>
        </section>

        <!-- STEP 3: Running / Closing -->
        <section class="sw-step sw-done-wrap" data-uw-step="running">
          <h1 class="sw-title">Cleaning up...</h1>
          <p class="sw-subtitle">Closing Solenne and wiping all selected AppData folders in the background. This window will close automatically.</p>
        </section>
      </div>
    `;

    document.body.appendChild(overlay);
    bindEvents();
  }

  function setStep(next) {
    step = next;
    if (!overlay) return;
    overlay.querySelectorAll("[data-uw-step]").forEach((el) => {
      el.classList.toggle("active", el.dataset.uwStep === step);
    });
    const backBtn = document.getElementById("uwBtnBack");
    const closeBtn = document.getElementById("uwBtnClose");
    if (backBtn) backBtn.classList.toggle("invisible", step !== "confirm" || busy);
    if (closeBtn) closeBtn.style.visibility = step === "running" ? "hidden" : "visible";

    const bar0 = overlay.querySelector('[data-uw-bar="0"]');
    const bar1 = overlay.querySelector('[data-uw-bar="1"]');
    if (bar0 && bar1) {
      bar0.classList.toggle("active", step === "review");
      bar0.classList.toggle("done", step !== "review");
      bar1.classList.toggle("active", step === "confirm" || step === "running");
      bar1.classList.toggle("done", step === "running");
    }

    if (step === "confirm") {
      syncConfirmSummary();
    }
  }

  function syncConfirmSummary() {
    const wipeData = Boolean(document.getElementById("uwToggleAllData")?.checked);
    const wipeFw = Boolean(document.getElementById("uwToggleFirewall")?.checked);
    const dataTag = document.getElementById("uwConfirmDataTag");
    const dataSub = document.getElementById("uwConfirmDataSub");
    const fwTag = document.getElementById("uwConfirmFwTag");
    const btn = document.getElementById("uwBtnConfirm");

    if (dataTag) {
      dataTag.textContent = wipeData ? "Wipe" : "Keep";
      dataTag.classList.toggle("danger", wipeData);
    }
    if (dataSub) {
      dataSub.textContent = wipeData
        ? `Delete all Solenne folders in %LOCALAPPDATA% and %APPDATA% (${formatBytes(previewData?.total_bytes || 0)})`
        : "Your settings, paired devices, and custom faces will be kept";
    }
    if (fwTag) {
      fwTag.textContent = wipeFw ? "Remove" : "Keep";
    }
    if (btn) {
      btn.textContent = wipeData ? "Uninstall & Wipe All Data" : "Uninstall Solenne";
    }
  }

  function renderPreview(data) {
    previewData = data;
    const sizeSub = document.getElementById("uwDataSizeSub");
    const listEl = document.getElementById("uwPathList");
    const noteEl = document.getElementById("uwModeNote");

    if (sizeSub) {
      const existingCount = (data.targets || []).filter((t) => t.exists).length;
      sizeSub.textContent = `${existingCount} folder${existingCount === 1 ? "" : "s"} found · ${formatBytes(data.total_bytes)} total`;
    }

    if (listEl) {
      listEl.replaceChildren();
      (data.targets || []).forEach((t) => {
        const row = document.createElement("div");
        row.className = "uw-path-row" + (t.exists ? "" : " missing");

        const left = document.createElement("div");
        left.className = "uw-path-left";
        const pathEl = document.createElement("div");
        pathEl.className = "uw-path-code mono-num";
        pathEl.textContent = t.path;
        const lblEl = document.createElement("div");
        lblEl.className = "uw-path-label";
        lblEl.textContent = t.label;
        left.appendChild(pathEl);
        left.appendChild(lblEl);

        const right = document.createElement("span");
        right.className = "uw-path-size mono-num";
        right.textContent = t.exists ? formatBytes(t.size_bytes) : "Not present";

        row.appendChild(left);
        row.appendChild(right);
        listEl.appendChild(row);
      });
    }

    if (noteEl) {
      if (data.is_store_msix) {
        noteEl.textContent = "Microsoft Store build: this wipes all AppData and startup entries. Remove the Store package via Windows Settings → Installed apps if needed.";
      } else if (data.is_dev_build) {
        noteEl.textContent = "Development build detected: wipes all AppData folders, WebView2 data, shortcuts, and startup keys without touching your source repository.";
      } else if (data.has_nsis_uninstaller) {
        noteEl.textContent = "Installed build detected: runs the silent Solenne uninstaller and wipes all AppData folders after closing.";
      } else {
        noteEl.textContent = "Portable build detected: removes all AppData folders, startup entry, and shortcuts after closing.";
      }
    }
  }

  async function open() {
    buildDom();
    busy = false;
    isOpen = true;
    const errEl = document.getElementById("uwError");
    if (errEl) errEl.textContent = "";
    overlay.classList.remove("hidden");
    requestAnimationFrame(() => overlay.classList.add("visible"));
    setStep("review");

    const invoke = getInvoke();
    if (invoke) {
      try {
        const data = await invoke("get_uninstall_preview");
        renderPreview(data);
      } catch (err) {
        const sizeSub = document.getElementById("uwDataSizeSub");
        if (sizeSub) sizeSub.textContent = "Will remove %LOCALAPPDATA% and %APPDATA% Solenne folders";
      }
    }
  }

  function close() {
    if (busy) return;
    isOpen = false;
    if (!overlay) return;
    overlay.classList.remove("visible");
    window.setTimeout(() => {
      if (!isOpen && overlay) overlay.classList.add("hidden");
    }, 260);
  }

  function bindEvents() {
    document.getElementById("uwBtnBack").addEventListener("click", () => {
      if (step === "confirm" && !busy) setStep("review");
    });
    document.getElementById("uwBtnClose").addEventListener("click", close);
    document.getElementById("uwBtnCancelConfirm").addEventListener("click", close);
    document.getElementById("uwBtnContinue").addEventListener("click", () => setStep("confirm"));

    document.getElementById("uwBtnConfirm").addEventListener("click", async () => {
      const invoke = getInvoke();
      if (!invoke || busy) return;
      busy = true;
      const errEl = document.getElementById("uwError");
      if (errEl) errEl.textContent = "";
      const btn = document.getElementById("uwBtnConfirm");
      if (btn) {
        btn.disabled = true;
        btn.textContent = "Removing...";
      }
      const removeAllData = Boolean(document.getElementById("uwToggleAllData")?.checked);
      const removeFirewallRule = Boolean(document.getElementById("uwToggleFirewall")?.checked);
      try {
        setStep("running");
        await invoke("run_uninstall_wizard", {
          removeAllData,
          removeFirewallRule,
        });
      } catch (err) {
        busy = false;
        setStep("confirm");
        if (btn) {
          btn.disabled = false;
          syncConfirmSummary();
        }
        if (errEl) errEl.textContent = String(err);
      }
    });
  }

  window.SolenneUninstallWizard = { open, close };

  document.addEventListener("DOMContentLoaded", () => {
    const btn = document.getElementById("btnOpenUninstallWizard");
    if (btn) {
      btn.addEventListener("click", () => window.SolenneUninstallWizard.open());
    }
  });
})();
