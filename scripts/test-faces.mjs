#!/usr/bin/env node
import http from "node:http";
import net from "node:net";
import os from "node:os";
import fs from "node:fs";
import path from "node:path";
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "..");
const CORE = path.resolve(ROOT, "faces-core");
const OUT = path.join(ROOT, "faces-test-out");
fs.mkdirSync(OUT, { recursive: true });

const MIME = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".ttf": "font/ttf",
  ".otf": "font/otf",
  ".woff": "font/woff",
  ".woff2": "font/woff2",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".webp": "image/webp",
  ".svg": "image/svg+xml"
};

function findBrowserExecutable() {
  const candidates = [
    process.env.BROWSER_PATH,
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe",
    "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe",
    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe",
    "/usr/bin/microsoft-edge",
    "/usr/bin/google-chrome",
    "/usr/bin/chromium",
    "/usr/bin/chromium-browser"
  ].filter(Boolean);
  for (const p of candidates) {
    if (fs.existsSync(p)) return p;
  }
  throw new Error("Could not find Edge/Chrome executable. Set BROWSER_PATH env var.");
}

function getFreePort() {
  return new Promise((resolve, reject) => {
    const s = net.createServer();
    s.unref();
    s.on("error", reject);
    s.listen(0, "127.0.0.1", () => {
      const addr = s.address();
      s.close(() => resolve(addr.port));
    });
  });
}

function startServer() {
  return new Promise((resolve) => {
    const server = http.createServer((req, res) => {
      let urlPath;
      try {
        urlPath = decodeURIComponent((req.url || "/").split("?")[0]);
      } catch {
        res.writeHead(400); res.end("Bad Request"); return;
      }
      if (urlPath.includes("\0")) {
        res.writeHead(400); res.end("Bad Request"); return;
      }
      const rel = urlPath === "/" ? "index.html" : urlPath.replace(/^\/+/, "");
      const file = path.resolve(CORE, rel);
      const isInside = file === CORE || file.startsWith(CORE + path.sep);
      if (!isInside || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
        res.writeHead(404); res.end("Not Found"); return;
      }
      const ext = path.extname(file).toLowerCase();
      res.writeHead(200, { "Content-Type": MIME[ext] || "application/octet-stream" });
      fs.createReadStream(file).pipe(res);
    });
    server.listen(0, "127.0.0.1", () => {
      resolve({ server, port: server.address().port });
    });
  });
}

async function waitForCDP(port, tries = 40) {
  for (let i = 0; i < tries; i++) {
    try {
      const r = await fetch(`http://127.0.0.1:${port}/json/list`);
      if (r.ok) return r.json();
    } catch {}
    await new Promise((r) => setTimeout(r, 250));
  }
  throw new Error("CDP did not become ready");
}

function connectCDP(wsUrl) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(wsUrl);
    let id = 1;
    const pending = new Map();
    const events = [];
    ws.onopen = () => resolve({
      send(method, params = {}, timeoutMs = 10000) {
        return new Promise((res, rej) => {
          const cid = id++;
          const timer = setTimeout(() => { pending.delete(cid); rej(new Error(`timeout ${method}`)); }, timeoutMs);
          pending.set(cid, { res: (v) => { clearTimeout(timer); res(v); }, rej: (e) => { clearTimeout(timer); rej(e); } });
          ws.send(JSON.stringify({ id: cid, method, params }));
        });
      },
      events,
      close() { ws.close(); }
    });
    ws.onerror = reject;
    ws.onmessage = (ev) => {
      const msg = JSON.parse(ev.data);
      if (msg.id && pending.has(msg.id)) {
        const { res, rej } = pending.get(msg.id);
        pending.delete(msg.id);
        if (msg.error) rej(new Error(JSON.stringify(msg.error)));
        else res(msg.result);
      } else if (msg.method) events.push(msg);
    };
  });
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function evalJs(cdp, expr) {
  const r = await cdp.send("Runtime.evaluate", { expression: expr, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text);
  return r.result?.value;
}

async function main() {
  const { server, port } = await startServer();
  const browserPath = findBrowserExecutable();
  const cdpPort = await getFreePort();
  const userDataDir = fs.mkdtempSync(path.join(os.tmpdir(), "solenne-faces-test-"));
  const edge = spawn(browserPath, [
    "--headless=new",
    `--remote-debugging-port=${cdpPort}`,
    `--user-data-dir=${userDataDir}`,
    "--no-first-run",
    "--no-default-browser-check",
    "--window-size=1366,768",
    `http://127.0.0.1:${port}/index.html`
  ], { stdio: "ignore" });

  let failures = [];
  let cdp = null;
  try {
    const targets = await waitForCDP(cdpPort);
    const page = targets.find((t) => t.url.includes(`:${port}`));
    cdp = await connectCDP(page.webSocketDebuggerUrl);
    await cdp.send("Runtime.enable");
    await cdp.send("Network.enable");
    await sleep(2000);

    // 1. Check fresh editor load (no banner, no external requests, no exceptions)
    const edCheck = await evalJs(cdp, `({
      bannerShown: document.getElementById('stageBanner')?.classList.contains('show'),
      bannerText: document.getElementById('stageBannerText')?.textContent,
      drawersCount: document.querySelectorAll('details.adv-drawer').length,
      iframeSandbox: document.getElementById('bgIframe')?.getAttribute('sandbox'),
      sceneCount: document.querySelectorAll('#sceneQueueList .scene-item').length,
    })`);
    console.log("Editor check:", JSON.stringify(edCheck));
    if (edCheck.bannerShown) failures.push(`Editor banner shown on fresh load: ${edCheck.bannerText}`);
    if (edCheck.iframeSandbox !== "allow-scripts") failures.push(`Iframe sandbox should be "allow-scripts", got "${edCheck.iframeSandbox}"`);

    const extReqs = cdp.events
      .filter((e) => e.method === "Network.requestWillBeSent")
      .map((e) => e.params.request.url)
      .filter((u) => /^https?:\/\//i.test(u) && !u.startsWith(`http://127.0.0.1:${port}`));
    console.log("External requests (editor):", extReqs);
    if (extReqs.length) failures.push(`Unexpected external requests from editor: ${extReqs.join(", ")}`);

    // Screenshot editor at 1366x768
    const shotEd = await cdp.send("Page.captureScreenshot", { format: "png" }, 12000);
    fs.writeFileSync(path.join(OUT, "editor_1366x768.png"), Buffer.from(shotEd.data, "base64"));

    // 2. Test viewer.html: sandbox, dim 80 + blur 4 MUST apply, ZERO sample data when empty
    await cdp.send("Page.navigate", { url: `http://127.0.0.1:${port}/viewer.html` });
    await sleep(1200);
    const vCheck = await evalJs(cdp, `(() => {
      const testPreset = {
        id: "test_verify",
        name: "Test Verify",
        background: {
          sourceType: "sample",
          entryPath: "bgs/01 fluid_morph.html",
          adjust: { blur: 4, brightness: 100, contrast: 100, saturation: 100, hue: 0, grayscale: 0, sepia: 0, warmth: 0, dim: 80 },
          overlays: SFM.defaultBgOverlays(),
          playback: { paused: false, speed: 1 },
          hiddenSelectors: []
        },
        layouts: {
          landscape: {
            bgTransform: SFM.defaultBgTransform(),
            layers: [
              { id: "w1", type: "widget", widgetType: "weather", variant: "pill", visible: true, x: 50, y: 75, w: 40, h: 12, rotation: 0, opacity: 1, material: "none", textColor: "#fff" }
            ]
          },
          portrait: {
            bgTransform: SFM.defaultBgTransform(),
            layers: [
              { id: "w1", type: "widget", widgetType: "weather", variant: "pill", visible: true, x: 50, y: 75, w: 60, h: 12, rotation: 0, opacity: 1, material: "none", textColor: "#fff" }
            ]
          }
        }
      };
      window.renderFacePreset(testPreset);
      const iframeSandbox = document.getElementById('bgIframe')?.getAttribute('sandbox');
      const iframeFilter = document.getElementById('bgIframe').style.filter;
      const dimBg = document.querySelector('.bg-ov-dim').style.background;
      const widgetText = document.getElementById('layersStage').textContent.trim();
      return { iframeSandbox, iframeFilter, dimBg, widgetText };
    })()`);
    console.log("Viewer strict check (no live data):", JSON.stringify(vCheck));
    if (vCheck.iframeSandbox !== "allow-scripts") {
      failures.push(`Viewer #bgIframe sandbox should be "allow-scripts", got "${vCheck.iframeSandbox}"`);
    }
    if (!vCheck.iframeFilter || vCheck.iframeFilter === "none" || !vCheck.iframeFilter.includes("blur(")) {
      failures.push(`Viewer blur filter did not apply: "${vCheck.iframeFilter}"`);
    }
    if (!vCheck.dimBg.includes("0.8")) {
      failures.push(`Viewer dim 80 did not apply: "${vCheck.dimBg}"`);
    }
    if (vCheck.widgetText.includes("24°") || vCheck.widgetText.includes("Clear Dusk")) {
      failures.push(`Viewer leaked fake sample data: "${vCheck.widgetText}"`);
    }

    // Now pass real data via setSolenneData
    const liveRes = await evalJs(cdp, `(() => {
      window.setSolenneData({ weather: { temp: "19°", cond: "Misty", city: "Pune", hi: "23°", lo: "15°", hum: "70%", wind: "8 km/h", weatherCode: 45, hourly: [] } });
      return document.getElementById('layersStage').textContent.trim();
    })()`);
    console.log("Viewer with real setSolenneData:", liveRes);
    if (!liveRes.includes("19°") || !liveRes.includes("Misty")) {
      failures.push(`Viewer did not render real setSolenneData: "${liveRes}"`);
    }

    // 3. XSS check: injected HTML/onerror payload in setSolenneData must render as literal text
    const xssRes = await evalJs(cdp, `(() => {
      const payload = '<img src=x onerror=window.__xss=1>';
      window.__xss = undefined;
      window.setSolenneData({ weather: { temp: payload, cond: payload, city: payload, hi: payload, lo: payload, hum: payload, wind: payload, icon: payload, weatherCode: 0, hourly: [] } });
      return new Promise((resolve) => setTimeout(() => {
        const text = document.getElementById('layersStage').textContent;
        const imgs = document.getElementById('layersStage').querySelectorAll('img').length;
        resolve({ xssFlag: window.__xss, text, imgs });
      }, 150));
    })()`);
    console.log("Viewer XSS check:", JSON.stringify(xssRes));
    if (xssRes.xssFlag !== undefined) {
      failures.push(`XSS payload executed! window.__xss=${xssRes.xssFlag}`);
    }
    if (xssRes.imgs > 0) {
      failures.push(`XSS payload injected <img> element(s): ${xssRes.imgs}`);
    }
    if (!xssRes.text.includes("<img src=x onerror=window.__xss=1>")) {
      failures.push(`XSS payload was not rendered as literal text: "${xssRes.text}"`);
    }

    // 4. Verify traversal / bad URI handling on test server
    const travRes = await fetch(`http://127.0.0.1:${port}/../scripts/sync-faces.mjs`);
    if (travRes.status !== 404) {
      failures.push(`Path traversal should return 404, got ${travRes.status}`);
    }
    const badUriRes = await fetch(`http://127.0.0.1:${port}/%E0%A4%A`);
    if (badUriRes.status !== 400) {
      failures.push(`Malformed URI should return 400, got ${badUriRes.status}`);
    }

    const errs = cdp.events.filter((e) => e.method === "Runtime.exceptionThrown");
    if (errs.length) failures.push(`Runtime exceptions: ${JSON.stringify(errs)}`);

    cdp.close();
  } finally {
    if (cdp) { try { cdp.close(); } catch {} }
    edge.kill("SIGTERM");
    server.close();
    await sleep(300);
    try { fs.rmSync(userDataDir, { recursive: true, force: true }); } catch {}
  }

  if (failures.length) {
    console.error("VERIFICATION FAILED:");
    for (const f of failures) console.error("  -", f);
    process.exit(1);
  }
  console.log("ALL AUTOMATED CHECKS PASSED!");
}

main().catch((e) => { console.error(e); process.exit(1); });
