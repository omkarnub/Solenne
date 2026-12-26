#!/usr/bin/env node
import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "..");
const CORE = path.join(ROOT, "faces-core");
const PC_OUT = path.join(ROOT, "pc", "frontend", "face-studio");
const ANDROID_OUT = path.join(ROOT, "android", "app", "src", "main", "assets", "face-viewer");
const FACE_STUDIO_JS_OUT = path.join(ROOT, "face-studio", "assets", "js");

const checkOnly = process.argv.includes("--check");

const SHARED_DIRS = ["css", "js", "fonts", "bgs", "presets"];
const PC_FILES = ["index.html"];
const ANDROID_FILES = ["viewer.html"];
const ANDROID_SKIP_JS = new Set(["app.js", "presets.js"]);

function sha256Buf(buf) {
  return crypto.createHash("sha256").update(buf).digest("hex");
}

function sha256(filePath) {
  return sha256Buf(fs.readFileSync(filePath));
}

function getSourceBytes(target, rel, srcPath) {
  const raw = fs.readFileSync(srcPath);
  if (target === "android" && rel === "presets/default_presets.json") {
    try {
      const parsed = JSON.parse(raw.toString("utf8"));
      if (Array.isArray(parsed)) {
        const slim = parsed.map((item) => {
          if (!item || typeof item !== "object") return item;
          const copy = { ...item };
          delete copy.thumbnailDataUrl;
          delete copy.thumbnailLandscapeDataUrl;
          return copy;
        });
        return Buffer.from(JSON.stringify(slim), "utf8");
      }
    } catch (_) {}
  }
  return raw;
}

function listFiles(dir, base = dir) {
  if (!fs.existsSync(dir)) return [];
  const stat = fs.lstatSync(dir);
  if (stat.isSymbolicLink() || !stat.isDirectory()) return [];
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isSymbolicLink()) {
      console.warn(`[sync-faces] Skipping symlink: ${full}`);
      continue;
    }
    if (fs.lstatSync(full).isSymbolicLink()) {
      console.warn(`[sync-faces] Skipping symlink: ${full}`);
      continue;
    }
    if (entry.isDirectory()) out.push(...listFiles(full, base));
    else if (entry.isFile()) out.push(path.relative(base, full).replace(/\\/g, "/"));
  }
  return out.sort();
}

function buildManifest(target) {
  const entries = [];
  for (const dir of SHARED_DIRS) {
    // Include presets for Android too (syncOrCheck strips heavy thumbnails to keep APK slim)
    const srcDir = path.join(CORE, dir);
    for (const rel of listFiles(srcDir)) {
      if (target === "android" && dir === "js" && ANDROID_SKIP_JS.has(rel)) continue;
      entries.push(`${dir}/${rel}`);
    }
  }
  const extraFiles = target === "pc" ? PC_FILES : ANDROID_FILES;
  for (const f of extraFiles) {
    const full = path.join(CORE, f);
    if (fs.existsSync(full) && !fs.lstatSync(full).isSymbolicLink()) {
      entries.push(f);
    }
  }
  return entries.sort();
}

function syncOrCheck(target, outRoot) {
  const manifest = buildManifest(target);
  const expectedSet = new Set(manifest);
  const diffs = [];

  for (const rel of manifest) {
    const src = path.join(CORE, rel);
    const dst = path.join(outRoot, rel);
    if (fs.lstatSync(src).isSymbolicLink()) {
      console.warn(`[sync-faces] Skipping symlink source: ${src}`);
      continue;
    }
    const srcBytes = getSourceBytes(target, rel, src);
    if (fs.existsSync(dst) && fs.lstatSync(dst).isSymbolicLink()) {
      diffs.push({ kind: "symlink", rel });
      if (!checkOnly) {
        fs.unlinkSync(dst);
        fs.writeFileSync(dst, srcBytes);
      }
      continue;
    }
    if (!fs.existsSync(dst)) {
      diffs.push({ kind: "missing", rel });
      if (!checkOnly) {
        fs.mkdirSync(path.dirname(dst), { recursive: true });
        fs.writeFileSync(dst, srcBytes);
      }
      continue;
    }
    if (sha256Buf(srcBytes) !== sha256(dst)) {
      diffs.push({ kind: "modified", rel });
      if (!checkOnly) {
        fs.writeFileSync(dst, srcBytes);
      }
    }
  }

  // Remove stale extra files in managed dirs
  for (const dir of [...SHARED_DIRS]) {
    const dstDir = path.join(outRoot, dir);
    for (const rel of listFiles(dstDir)) {
      const fullRel = `${dir}/${rel}`;
      if (!expectedSet.has(fullRel)) {
        diffs.push({ kind: "extra", rel: fullRel });
        if (!checkOnly) fs.unlinkSync(path.join(outRoot, fullRel));
      }
    }
  }

  return diffs;
}

function syncFaceStudioJs() {
  const srcDir = path.join(CORE, "js");
  if (!fs.existsSync(srcDir) || !fs.existsSync(FACE_STUDIO_JS_OUT)) return [];
  const diffs = [];
  for (const rel of listFiles(FACE_STUDIO_JS_OUT)) {
    const src = path.join(srcDir, rel);
    const dst = path.join(FACE_STUDIO_JS_OUT, rel);
    if (!fs.existsSync(src) || fs.lstatSync(src).isSymbolicLink()) continue;
    if (sha256(src) !== sha256(dst)) {
      diffs.push({ kind: "modified", rel: `js/${rel}` });
      if (!checkOnly) fs.copyFileSync(src, dst);
    }
  }
  return diffs;
}

const pcDiffs = syncOrCheck("pc", PC_OUT);
const androidDiffs = syncOrCheck("android", ANDROID_OUT);
const fsJsDiffs = syncFaceStudioJs();

if (checkOnly) {
  if (pcDiffs.length || androidDiffs.length || fsJsDiffs.length) {
    console.error("[sync-faces] DRIFT DETECTED:");
    for (const d of pcDiffs) console.error(`  pc (${d.kind}): ${d.rel}`);
    for (const d of androidDiffs) console.error(`  android (${d.kind}): ${d.rel}`);
    for (const d of fsJsDiffs) console.error(`  face-studio (${d.kind}): ${d.rel}`);
    console.error("Run: node scripts/sync-faces.mjs");
    process.exit(1);
  }
  console.log("[sync-faces] OK — pc/frontend/face-studio, face-studio/assets/js, and android face-viewer match faces-core.");
} else {
  console.log(`[sync-faces] Synced faces-core -> pc (${pcDiffs.length} updated), face-studio/assets/js (${fsJsDiffs.length} updated) & android (${androidDiffs.length} updated).`);
}
