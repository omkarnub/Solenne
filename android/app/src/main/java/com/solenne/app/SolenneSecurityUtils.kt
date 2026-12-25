package com.solenne.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

internal object SolenneSecurityUtils {
    const val MAX_JSON_BYTES = 2 * 1024 * 1024
    const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
    const val MAX_LYRICS_IMPORT_BYTES = 1024 * 1024

    private val YOUTUBE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val HEX_64_REGEX = Regex("^[a-fA-F0-9]{64}$")
    private val HEX_32_REGEX = Regex("^[a-fA-F0-9]{32}$")
    private val ASSET_HASH_REGEX = Regex("^[a-f0-9]{16,64}$")
    private val RFC1123_LABEL_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")

    fun sha256Bytes(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun sha256Hex(input: String): String =
        bytesToHex(sha256Bytes(input.toByteArray(Charsets.UTF_8)))

    fun sha256Hex(bytes: ByteArray): String =
        bytesToHex(sha256Bytes(bytes))

    fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0 || hex.isEmpty()) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = hex[i * 2].digitToIntOrNull(16) ?: return null
            val lo = hex[i * 2 + 1].digitToIntOrNull(16) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    fun constantTimeEqualsHex(a: String?, b: String?): Boolean {
        if (a.isNullOrEmpty() || b.isNullOrEmpty()) return false
        val ba = hexToBytes(a) ?: return false
        val bb = hexToBytes(b) ?: return false
        return MessageDigest.isEqual(ba, bb)
    }

    fun constantTimeEqualsAscii(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8),
        )
    }

    fun isValidYouTubeVideoId(videoId: String?): Boolean =
        videoId != null && YOUTUBE_VIDEO_ID_REGEX.matches(videoId)

    fun isValidHex64(value: String?): Boolean =
        value != null && HEX_64_REGEX.matches(value)

    fun isValidHex32(value: String?): Boolean =
        value != null && HEX_32_REGEX.matches(value)

    fun isValidAssetHash(hash: String?): Boolean =
        hash != null && ASSET_HASH_REGEX.matches(hash)

    fun isValidSolenneHost(raw: String?): Boolean {
        if (raw.isNullOrBlank() || raw.length > 253) return false
        if (raw != raw.trim()) return false
        if (raw.any { it == '@' || it == '/' || it == '?' || it == '#' || it == ':' || it == '[' || it == ']' || it.isWhitespace() || it.code < 0x21 || it.code > 0x7E }) {
            return false
        }
        // Strict dotted-quad IPv4 check
        if (raw.all { it.isDigit() || it == '.' }) {
            val parts = raw.split('.')
            if (parts.size != 4) return false
            return parts.all { part ->
                if (part.isEmpty() || part.length > 3) return false
                if (part.length > 1 && part.startsWith('0')) return false
                val num = part.toIntOrNull() ?: return false
                num in 0..255
            }
        }
        // Strict RFC 1123 hostname
        val labels = raw.split('.')
        if (labels.isEmpty()) return false
        return labels.all { RFC1123_LABEL_REGEX.matches(it) }
    }

    fun isSafeFontStem(stem: String?): Boolean {
        if (stem.isNullOrBlank() || stem.length > 64) return false
        if (stem.startsWith('.') || stem.contains("..") || stem.contains('/') || stem.contains('\\')) return false
        val upper = stem.trim().uppercase(Locale.ROOT)
        val reserved = setOf(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
        )
        return upper !in reserved
    }

    fun isCanonicalChildFile(dir: File, childName: String): File? {
        if (childName.isBlank() || childName.startsWith('.') || childName.contains("..") || childName.contains('/') || childName.contains('\\')) {
            return null
        }
        return runCatching {
            val root = dir.canonicalFile
            val candidate = File(root, childName).canonicalFile
            if (candidate.path.startsWith(root.path + File.separator)) candidate else null
        }.getOrNull()
    }

    fun isSafeHttpsUrl(rawUrl: String?, allowedHostSuffixes: Set<String> = emptySet()): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return false
        if (uri.userInfo != null) return false
        if (isBlockedLiteralIp(host)) return false
        if (allowedHostSuffixes.isEmpty()) return true
        return allowedHostSuffixes.any { suffix ->
            val clean = suffix.lowercase(Locale.ROOT)
            host == clean || host.endsWith(".$clean")
        }
    }

    private fun isBlockedLiteralIp(host: String): Boolean {
        val clean = host.trim('[', ']')
        if (clean == "localhost" || clean.endsWith(".localhost") || clean.endsWith(".local")) return true
        val looksIp = clean.contains(':') || clean.all { it.isDigit() || it == '.' }
        if (!looksIp) return false
        val addr = runCatching { java.net.InetAddress.getByName(clean) }.getOrNull() ?: return true
        return addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress ||
            (addr is java.net.Inet6Address && (addr.address[0].toInt() and 0xfe) == 0xfc)
    }

    fun executeWithSafeRedirects(
        client: okhttp3.OkHttpClient,
        initialRequest: okhttp3.Request,
        allowedHostSuffixes: Set<String>,
        maxRedirects: Int = 3,
    ): Response? {
        var currentReq = initialRequest
        var hops = 0
        while (true) {
            if (!isSafeHttpsUrl(currentReq.url.toString(), allowedHostSuffixes)) return null
            val resp = client.newCall(currentReq).execute()
            val code = resp.code
            if (code in setOf(301, 302, 303, 307, 308)) {
                val loc = resp.header("Location")
                resp.close()
                if (loc.isNullOrBlank() || hops >= maxRedirects) return null
                val nextUrl = currentReq.url.resolve(loc)?.toString() ?: return null
                if (!isSafeHttpsUrl(nextUrl, allowedHostSuffixes)) return null
                val nextMethod = if (code == 303 && currentReq.method != "GET" && currentReq.method != "HEAD") "GET" else currentReq.method
                val nextBody = if (nextMethod == "GET" && currentReq.method != "GET") null else currentReq.body
                currentReq = currentReq.newBuilder().url(nextUrl).method(nextMethod, nextBody).build()
                hops++
                continue
            }
            return resp
        }
    }

    fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun readBoundedBytes(resp: Response, maxBytes: Int = MAX_IMAGE_BYTES): ByteArray? {
        val body = resp.body ?: return null
        val contentLen = body.contentLength()
        if (contentLen > maxBytes.toLong()) return null
        return body.byteStream().use { readBoundedBytes(it, maxBytes) }
    }

    fun readBoundedString(resp: Response, maxBytes: Int = MAX_JSON_BYTES): String? {
        val bytes = readBoundedBytes(resp, maxBytes) ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    fun readBoundedString(conn: HttpURLConnection, maxBytes: Int = MAX_JSON_BYTES): String? {
        val contentLen = conn.contentLengthLong
        if (contentLen > maxBytes.toLong()) return null
        return conn.inputStream.use { inp ->
            val bytes = readBoundedBytes(inp, maxBytes) ?: return@use null
            String(bytes, Charsets.UTF_8)
        }
    }

    fun decodeSampledFile(file: File, maxDim: Int = 720): Bitmap? {
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxSrc = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxSrc <= 0) return null
        var sample = 1
        while (maxSrc / (sample * 2) >= maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }
}

internal object SolenneSecureOverlayGuard {
    private val activeTagsByWindow = java.util.WeakHashMap<android.view.Window, MutableSet<String>>()

    fun acquire(window: android.view.Window?, tag: String) {
        if (window == null) return
        synchronized(activeTagsByWindow) {
            val tags = activeTagsByWindow.getOrPut(window) { HashSet() }
            if (tags.add(tag) && tags.size == 1) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    fun release(window: android.view.Window?, tag: String) {
        if (window == null) return
        synchronized(activeTagsByWindow) {
            val tags = activeTagsByWindow[window] ?: return
            tags.remove(tag)
            if (tags.isEmpty()) {
                activeTagsByWindow.remove(window)
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}
