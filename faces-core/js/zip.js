/* ============================================================================
   Solenne Face Maker — Zero-Dependency Offline ZIP Writer & Reader
   - Writer: CRC32 + STORE (adapted from clock_studio_reference.html)
   - Reader: STORE (method 0) + DEFLATE (method 8 via browser DecompressionStream)
   ============================================================================ */
window.SFM = window.SFM || {};

SFM.Zip = (() => {
  const CRC_TABLE = new Uint32Array(256);
  for (let i = 0; i < 256; i++) {
    let c = i;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    CRC_TABLE[i] = c >>> 0;
  }

  function crc32(bytes) {
    let c = 0xffffffff;
    for (let i = 0; i < bytes.length; i++) c = CRC_TABLE[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
  }

  function write(entries) {
    const enc = new TextEncoder();
    const parts = [];
    const central = [];
    let offset = 0;

    for (const e of entries) {
      const cleanName = String(e.name || "").replace(/^\/+/, "");
      validateEntryName(cleanName);
      const nameB = enc.encode(cleanName);
      const dataB = e.data instanceof Uint8Array
        ? e.data
        : (typeof e.data === "string" ? enc.encode(e.data) : new Uint8Array(e.data));
      const crc = crc32(dataB);

      const lh = new ArrayBuffer(30);
      const lv = new DataView(lh);
      lv.setUint32(0, 0x04034b50, true);
      lv.setUint16(4, 20, true);
      lv.setUint16(6, 0x0800, true); // UTF-8 filename flag
      lv.setUint16(8, 0, true);      // STORE
      lv.setUint32(14, crc, true);
      lv.setUint32(18, dataB.length, true);
      lv.setUint32(22, dataB.length, true);
      lv.setUint16(26, nameB.length, true);
      parts.push(new Uint8Array(lh), nameB, dataB);

      const ch = new ArrayBuffer(46);
      const cv = new DataView(ch);
      cv.setUint32(0, 0x02014b50, true);
      cv.setUint16(4, 20, true);
      cv.setUint16(6, 20, true);
      cv.setUint16(8, 0x0800, true);
      cv.setUint16(10, 0, true);
      cv.setUint32(16, crc, true);
      cv.setUint32(20, dataB.length, true);
      cv.setUint32(24, dataB.length, true);
      cv.setUint16(28, nameB.length, true);
      cv.setUint32(42, offset, true);
      central.push(new Uint8Array(ch), nameB);

      offset += 30 + nameB.length + dataB.length;
    }

    const cSize = central.reduce((a, b) => a + b.length, 0);
    const eocd = new ArrayBuffer(22);
    const ev = new DataView(eocd);
    ev.setUint32(0, 0x06054b50, true);
    ev.setUint16(8, entries.length, true);
    ev.setUint16(10, entries.length, true);
    ev.setUint32(12, cSize, true);
    ev.setUint32(16, offset, true);

    return new Blob([...parts, ...central, new Uint8Array(eocd)], { type: "application/zip" });
  }

  const MAX_ENTRIES = 500;
  const MAX_ENTRY_BYTES = 25 * 1024 * 1024;  // 25 MiB per entry
  const MAX_TOTAL_BYTES = 64 * 1024 * 1024;  // 64 MiB total uncompressed

  function validateEntryName(name) {
    if (typeof name !== "string" || !name.length) {
      throw new Error("Invalid ZIP entry name.");
    }
    if (name.includes("\0") || name.includes("\\")) {
      throw new Error(`Unsafe ZIP entry path: ${name}`);
    }
    if (name.startsWith("/") || /^[a-zA-Z]:/.test(name)) {
      throw new Error(`Absolute ZIP entry path rejected: ${name}`);
    }
    const parts = name.split("/");
    for (const seg of parts) {
      if (seg === "..") {
        throw new Error(`ZIP path traversal rejected: ${name}`);
      }
    }
    return true;
  }

  async function inflateRaw(compressed, maxBytes, expectedSize) {
    if (typeof DecompressionStream === "undefined") {
      throw new Error("Browser does not support DecompressionStream for deflated ZIP files.");
    }
    if (expectedSize > maxBytes) {
      throw new Error("ZIP entry exceeds maximum allowed uncompressed size.");
    }
    const ds = new DecompressionStream("deflate-raw");
    const writer = ds.writable.getWriter();
    const reader = ds.readable.getReader();

    let aborted = false;
    const writePromise = writer.write(compressed)
      .then(() => writer.close())
      .catch((err) => {
        if (!aborted) throw err;
      });

    const chunks = [];
    let total = 0;
    try {
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        if (value && value.byteLength) {
          total += value.byteLength;
          if (total > maxBytes) {
            aborted = true;
            await reader.cancel("ZIP size limit exceeded").catch(() => {});
            await writer.abort("ZIP size limit exceeded").catch(() => {});
            throw new Error("ZIP entry exceeds maximum allowed uncompressed size.");
          }
          chunks.push(value);
        }
      }
      await writePromise;
    } catch (err) {
      aborted = true;
      await reader.cancel().catch(() => {});
      await writer.abort().catch(() => {});
      throw err;
    }

    const out = new Uint8Array(total);
    let offset = 0;
    for (const c of chunks) {
      out.set(c, offset);
      offset += c.byteLength;
    }
    return out;
  }

  async function read(arrayBuffer) {
    const viewSrc = arrayBuffer instanceof Uint8Array
      ? arrayBuffer
      : new Uint8Array(arrayBuffer);
    const bytes = viewSrc;
    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    const dec = new TextDecoder("utf-8");

    if (bytes.length < 22) {
      throw new Error("Invalid ZIP archive (file too small).");
    }

    // Locate EOCD signature 0x06054b50 from end
    let eocdPos = -1;
    const minPos = Math.max(0, bytes.length - 65557);
    for (let i = bytes.length - 22; i >= minPos; i--) {
      if (view.getUint32(i, true) === 0x06054b50) {
        eocdPos = i;
        break;
      }
    }
    if (eocdPos < 0) throw new Error("Invalid ZIP archive (EOCD not found).");

    const diskNum = view.getUint16(eocdPos + 4, true);
    const cdDisk = view.getUint16(eocdPos + 6, true);
    const diskEntries = view.getUint16(eocdPos + 8, true);
    const entryCount = view.getUint16(eocdPos + 10, true);
    const cdSize = view.getUint32(eocdPos + 12, true);
    const cdOffset = view.getUint32(eocdPos + 16, true);

    if (
      diskNum === 0xffff || cdDisk === 0xffff || diskEntries === 0xffff ||
      entryCount === 0xffff || cdSize === 0xffffffff || cdOffset === 0xffffffff
    ) {
      throw new Error("ZIP64 archives are not supported.");
    }
    if (diskNum !== 0 || cdDisk !== 0 || diskEntries !== entryCount) {
      throw new Error("Multi-disk ZIP archives are not supported.");
    }
    if (entryCount > MAX_ENTRIES) {
      throw new Error(`ZIP archive has too many entries (${entryCount} > ${MAX_ENTRIES}).`);
    }
    if (cdOffset > eocdPos || cdSize > eocdPos - cdOffset) {
      throw new Error("Invalid ZIP central directory bounds.");
    }

    const files = Object.create(null);
    let pos = cdOffset;
    const cdEnd = cdOffset + cdSize;
    let totalExtracted = 0;

    for (let i = 0; i < entryCount; i++) {
      if (pos + 46 > cdEnd || pos + 46 > bytes.length) {
        throw new Error("Truncated ZIP central directory entry.");
      }
      if (view.getUint32(pos, true) !== 0x02014b50) {
        throw new Error("Invalid ZIP central directory signature.");
      }
      const method = view.getUint16(pos + 10, true);
      const crcExpected = view.getUint32(pos + 16, true);
      const compSize = view.getUint32(pos + 20, true);
      const uncompSize = view.getUint32(pos + 24, true);
      const nameLen = view.getUint16(pos + 28, true);
      const extraLen = view.getUint16(pos + 30, true);
      const commentLen = view.getUint16(pos + 32, true);
      const localOffset = view.getUint32(pos + 42, true);

      if (compSize === 0xffffffff || uncompSize === 0xffffffff || localOffset === 0xffffffff) {
        throw new Error("ZIP64 entry fields are not supported.");
      }

      const nextPos = pos + 46 + nameLen + extraLen + commentLen;
      if (nextPos > cdEnd || nextPos > bytes.length) {
        throw new Error("ZIP central directory entry exceeds archive bounds.");
      }

      const name = dec.decode(bytes.subarray(pos + 46, pos + 46 + nameLen));
      pos = nextPos;

      validateEntryName(name);
      if (name.endsWith("/")) continue;

      if (localOffset + 30 > bytes.length || view.getUint32(localOffset, true) !== 0x04034b50) {
        throw new Error(`Invalid local file header for ${name}`);
      }
      const lhNameLen = view.getUint16(localOffset + 26, true);
      const lhExtraLen = view.getUint16(localOffset + 28, true);
      const dataStart = localOffset + 30 + lhNameLen + lhExtraLen;
      if (dataStart > bytes.length || compSize > bytes.length - dataStart) {
        throw new Error(`ZIP entry data out of bounds for ${name}`);
      }
      if (uncompSize > MAX_ENTRY_BYTES) {
        throw new Error(`ZIP entry "${name}" exceeds ${MAX_ENTRY_BYTES} byte limit.`);
      }
      const remaining = MAX_TOTAL_BYTES - totalExtracted;
      if (remaining < 0 || uncompSize > remaining) {
        throw new Error(`ZIP archive exceeds total uncompressed size limit (${MAX_TOTAL_BYTES} bytes).`);
      }

      const raw = bytes.subarray(dataStart, dataStart + compSize);
      let extracted;
      if (method === 0) {
        if (compSize > MAX_ENTRY_BYTES || compSize > remaining) {
          throw new Error(`ZIP entry "${name}" exceeds size limit.`);
        }
        extracted = bytes.slice(dataStart, dataStart + compSize);
      } else if (method === 8) {
        extracted = await inflateRaw(raw, Math.min(MAX_ENTRY_BYTES, remaining), uncompSize);
      } else {
        throw new Error(`Unsupported ZIP compression method ${method} for ${name}`);
      }

      if (extracted.length !== uncompSize) {
        throw new Error(`ZIP entry size mismatch for ${name}`);
      }
      if (crc32(extracted) !== crcExpected) {
        throw new Error(`ZIP CRC-32 mismatch for ${name}`);
      }

      totalExtracted += extracted.length;
      if (totalExtracted > MAX_TOTAL_BYTES) {
        throw new Error(`ZIP archive exceeds total uncompressed size limit (${MAX_TOTAL_BYTES} bytes).`);
      }

      if (Object.prototype.hasOwnProperty.call(files, name)) {
        throw new Error(`Duplicate ZIP entry rejected: ${name}`);
      }
      files[name] = extracted;
    }

    return files;
  }

  function bytesToBase64(bytes) {
    let bin = "";
    const chunk = 0x8000;
    for (let i = 0; i < bytes.length; i += chunk) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(bin);
  }

  function base64ToBytes(b64) {
    const bin = atob(b64);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  return { write, read, crc32, bytesToBase64, base64ToBytes };
})();
