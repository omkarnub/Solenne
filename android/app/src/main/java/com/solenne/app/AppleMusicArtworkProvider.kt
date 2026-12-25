package com.solenne.app

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches Apple Music animated album covers (motion artwork) directly via Apple Music's
 * public web-player catalog API + downloads the H.264 HLS stream into a single local MP4 file
 * for smooth hardware-decoded looping on Android's native MediaPlayer.
 */
data class AppleMusicArtResult(
    val mp4File: File? = null,
    val staticArtworkUrl: String? = null,
)

class AppleMusicArtworkProvider(context: Context) {

    private val cacheDir = File(context.cacheDir, "solenne_animated_art").apply { mkdirs() }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun clearMemoryCaches() {
        synchronized(missCache) { missCache.clear() }
        synchronized(staticUrlCache) { staticUrlCache.clear() }
        cachedToken = null
        tokenExpiresAtMs = 0L
    }

    @Volatile private var cachedToken: String? = null
    @Volatile private var tokenExpiresAtMs: Long = 0L

    private val missCache = object : LinkedHashMap<String, Boolean>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 80
    }
    private val staticUrlCache = object : LinkedHashMap<String, String>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 120
    }

    suspend fun fetchAnimatedMp4(track: TrackInfo): File? = fetchMotionAndStaticArt(track).mp4File

    suspend fun fetchMotionAndStaticArt(track: TrackInfo): AppleMusicArtResult = withContext(Dispatchers.IO) {
        val rawTitle = track.title.trim()
        if (rawTitle.isEmpty()) return@withContext AppleMusicArtResult()

        val key = SolenneSecurityUtils.sha256Hex("${rawTitle.lowercase(Locale.ROOT)}|${track.artist.trim().lowercase(Locale.ROOT)}|${track.album.trim().lowercase(Locale.ROOT)}")
        val cachedStatic = synchronized(staticUrlCache) { staticUrlCache[key] }
        val outFile = File(cacheDir, "$key.mp4")
        if (outFile.exists() && outFile.length() > 16_384L) {
            outFile.setLastModified(System.currentTimeMillis())
            return@withContext AppleMusicArtResult(mp4File = outFile, staticArtworkUrl = cachedStatic)
        }

        val knownMotionMiss = synchronized(missCache) { missCache[key] == true }
        if (knownMotionMiss) {
            return@withContext AppleMusicArtResult(mp4File = null, staticArtworkUrl = cachedStatic)
        }

        val (hlsUrl, staticUrl) = runCatching { findMotionAndStaticUrls(track) }.getOrDefault(Pair(null, null))
        if (!staticUrl.isNullOrBlank()) {
            synchronized(staticUrlCache) { staticUrlCache[key] = staticUrl }
        }
        if (hlsUrl.isNullOrBlank()) {
            synchronized(missCache) { missCache[key] = true }
            return@withContext AppleMusicArtResult(mp4File = null, staticArtworkUrl = staticUrl ?: cachedStatic)
        }

        val downloaded = runCatching { downloadHlsToMp4(hlsUrl, outFile) }.getOrDefault(false)
        if (downloaded && outFile.exists() && outFile.length() > 16_384L) {
            pruneCache()
            return@withContext AppleMusicArtResult(mp4File = outFile, staticArtworkUrl = staticUrl ?: cachedStatic)
        }
        outFile.delete()
        AppleMusicArtResult(mp4File = null, staticArtworkUrl = staticUrl ?: cachedStatic)
    }

    private fun findMotionAndStaticUrls(track: TrackInfo): Pair<String?, String?> {
        val token = getDeveloperToken() ?: return Pair(null, null)
        val title = cleanTitle(track.title)
        val artist = cleanArtist(track.artist)
        val album = track.album.trim()

        val deviceCountry = Locale.getDefault().country.lowercase(Locale.US).takeIf { it.length == 2 } ?: "us"
        val storefronts = linkedSetOf(deviceCountry, "in", "us")
        val checkedAlbums = HashSet<String>()
        var bestStatic: String? = null

        for (sf in storefronts) {
            val (motionUrl, staticUrl) = searchStorefront(token, sf, title, artist, album, checkedAlbums)
            if (bestStatic == null && !staticUrl.isNullOrBlank()) bestStatic = staticUrl
            if (!motionUrl.isNullOrBlank()) return Pair(motionUrl, staticUrl ?: bestStatic)
        }
        return Pair(null, bestStatic)
    }

    private fun searchStorefront(
        token: String,
        storefront: String,
        title: String,
        artist: String,
        album: String,
        checkedAlbums: MutableSet<String>,
    ): Pair<String?, String?> {
        val query = listOf(title, artist).filter { it.isNotEmpty() }.joinToString(" ")
        if (query.isEmpty()) return Pair(null, null)

        val searchUrl = "https://amp-api.music.apple.com/v1/catalog/$storefront/search" +
            "?term=${enc(query)}&types=songs&limit=10&extend=editorialVideo&include=albums"
        val root = fetchCatalogJson(token, searchUrl) ?: return Pair(null, null)
        val songs = root.optJSONObject("results")?.optJSONObject("songs")?.optJSONArray("data") ?: return Pair(null, null)

        val targetTitle = norm(title)
        val targetArtist = norm(artist)
        val targetAlbum = norm(album)

        data class Candidate(val score: Int, val attr: JSONObject, val albumId: String?)
        val candidates = ArrayList<Candidate>()

        for (i in 0 until songs.length()) {
            val item = songs.optJSONObject(i) ?: continue
            val attr = item.optJSONObject("attributes") ?: continue
            val name = norm(attr.optString("name"))
            val art = norm(attr.optString("artistName"))
            val alb = norm(attr.optString("albumName"))

            var score = 0
            if (name == targetTitle) score += 60
            else if (name.contains(targetTitle) || targetTitle.contains(name)) score += 35

            if (targetArtist.isNotEmpty()) {
                if (art == targetArtist) score += 40
                else if (art.contains(targetArtist) || targetArtist.contains(art)) score += 25
            }
            if (targetAlbum.isNotEmpty() && (alb.contains(targetAlbum) || targetAlbum.contains(alb))) {
                score += 15
            }
            if (score >= 45) {
                val relAlbumId = item.optJSONObject("relationships")
                    ?.optJSONObject("albums")
                    ?.optJSONArray("data")
                    ?.optJSONObject(0)
                    ?.optString("id")
                    ?.takeIf { it.isNotBlank() }
                    ?: extractAlbumIdFromUrl(attr.optString("url"))
                candidates.add(Candidate(score, attr, relAlbumId))
            }
        }

        candidates.sortByDescending { it.score }

        val topStaticUrl = candidates.firstOrNull()?.attr
            ?.optJSONObject("artwork")
            ?.optString("url")
            ?.replace("{w}", "1200")
            ?.replace("{h}", "1200")
            ?.takeIf { SolenneSecurityUtils.isSafeHttpsUrl(it, ALLOWED_APPLE_HOSTS) }

        for (c in candidates.take(4)) {
            val candStatic = c.attr.optJSONObject("artwork")?.optString("url")
                ?.replace("{w}", "1200")
                ?.replace("{h}", "1200")
                ?.takeIf { SolenneSecurityUtils.isSafeHttpsUrl(it, ALLOWED_APPLE_HOSTS) }
                ?: topStaticUrl
            extractMotionUrl(c.attr.optJSONObject("editorialVideo"))?.let { return Pair(it, candStatic) }
            val albId = c.albumId ?: continue
            if (checkedAlbums.add("$storefront/$albId")) {
                val albumUrl = "https://amp-api.music.apple.com/v1/catalog/$storefront/albums/$albId?extend=editorialVideo"
                val albRoot = fetchCatalogJson(token, albumUrl)
                val albAttr = albRoot?.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("attributes")
                val albStatic = albAttr?.optJSONObject("artwork")?.optString("url")
                    ?.replace("{w}", "1200")
                    ?.replace("{h}", "1200")
                    ?.takeIf { SolenneSecurityUtils.isSafeHttpsUrl(it, ALLOWED_APPLE_HOSTS) }
                    ?: candStatic
                extractMotionUrl(albAttr?.optJSONObject("editorialVideo"))?.let { return Pair(it, albStatic) }
            }
        }
        return Pair(null, topStaticUrl)
    }

    private fun extractMotionUrl(editorialVideo: JSONObject?): String? {
        if (editorialVideo == null) return null
        val keys = listOf("motionDetailSquare", "motionSquareVideo1x1", "motionDetailRaw", "motionDetailTall")
        val urlKeys = listOf("video", "videoUrl", "hlsUrl", "url")
        for (k in keys) {
            val obj = editorialVideo.optJSONObject(k) ?: continue
            for (uk in urlKeys) {
                val u = obj.optString(uk).trim()
                if (SolenneSecurityUtils.isSafeHttpsUrl(u, ALLOWED_APPLE_HOSTS)) return u
            }
        }
        return null
    }

    private fun extractAlbumIdFromUrl(url: String): String? {
        val m = Regex("""/album/(?:[^/?]+/)?(\d+)(?:[?#]|$)""").find(url)
        return m?.groupValues?.getOrNull(1)
    }

    private fun getDeveloperToken(): String? {
        val now = System.currentTimeMillis()
        val existing = cachedToken
        if (existing != null && now + 60_000L < tokenExpiresAtMs) return existing

        synchronized(this) {
            val again = cachedToken
            if (again != null && now + 60_000L < tokenExpiresAtMs) return again

            val html = httpGetText("https://music.apple.com/us/browse") ?: return null
            val jsMatch = Regex("""/assets/index(?:-legacy)?[~-][a-zA-Z0-9_-]+\.js""").find(html) ?: return null
            val jsUrl = "https://music.apple.com${jsMatch.value}"
            val js = httpGetText(jsUrl) ?: return null
            val jwtMatch = Regex("""ey[a-zA-Z0-9_-]+\.ey[a-zA-Z0-9_-]+\.[a-zA-Z0-9_-]+""").find(js) ?: return null
            val jwt = jwtMatch.value
            cachedToken = jwt
            tokenExpiresAtMs = parseJwtExpiryMs(jwt) ?: (now + 3_600_000L)
            return jwt
        }
    }

    private fun parseJwtExpiryMs(jwt: String): Long? {
        return runCatching {
            val parts = jwt.split(".")
            if (parts.size < 2) return null
            val payload = String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
            val expSec = JSONObject(payload).optLong("exp", 0L)
            if (expSec > 0L) expSec * 1000L else null
        }.getOrNull()
    }

    private fun fetchCatalogJson(token: String, url: String): JSONObject? {
        if (!SolenneSecurityUtils.isSafeHttpsUrl(url, ALLOWED_APPLE_HOSTS)) return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .header("Authorization", "Bearer $token")
            .build()
        return runCatching {
            SolenneSecurityUtils.executeWithSafeRedirects(http, req, ALLOWED_APPLE_HOSTS, maxRedirects = 3)?.use { resp ->
                if (resp.code == 401) {
                    cachedToken = null
                    return@use null
                }
                if (!resp.isSuccessful) return@use null
                val body = SolenneSecurityUtils.readBoundedString(resp, SolenneSecurityUtils.MAX_JSON_BYTES) ?: return@use null
                JSONObject(body)
            }
        }.getOrNull()
    }

    private fun downloadHlsToMp4(masterUrl: String, outFile: File): Boolean {
        if (!SolenneSecurityUtils.isSafeHttpsUrl(masterUrl, ALLOWED_APPLE_HOSTS)) return false
        val masterText = httpGetText(masterUrl) ?: return false
        val mediaPlaylistUrl = pickBestVariantUrl(masterUrl, masterText) ?: masterUrl
        if (!SolenneSecurityUtils.isSafeHttpsUrl(mediaPlaylistUrl, ALLOWED_APPLE_HOSTS)) return false
        val mediaText = if (mediaPlaylistUrl == masterUrl) masterText else (httpGetText(mediaPlaylistUrl) ?: return false)

        data class Part(val url: String, val rangeHeader: String?)
        val parts = ArrayList<Part>()

        var pendingByteRange: String? = null
        var nextByteOffset = 0L
        var expectSegment = false

        for (rawLine in mediaText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#EXT-X-MAP:")) {
                val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1) ?: continue
                val br = Regex("BYTERANGE=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                val range = br?.let { parseByteRangeHeader(it, 0L)?.first }
                val resolved = resolveUrl(mediaPlaylistUrl, uri) ?: return false
                parts.add(Part(resolved, range))
            } else if (line.startsWith("#EXT-X-BYTERANGE:")) {
                val spec = line.removePrefix("#EXT-X-BYTERANGE:").trim()
                val parsed = parseByteRangeHeader(spec, nextByteOffset)
                if (parsed != null) {
                    pendingByteRange = parsed.first
                    nextByteOffset = parsed.second
                }
            } else if (line.startsWith("#EXTINF")) {
                expectSegment = true
            } else if (!line.startsWith("#") && expectSegment) {
                val resolved = resolveUrl(mediaPlaylistUrl, line) ?: return false
                parts.add(Part(resolved, pendingByteRange))
                pendingByteRange = null
                expectSegment = false
            }
            if (parts.size > MAX_HLS_SEGMENTS) return false
        }

        if (parts.isEmpty()) return false

        val tmpFile = File.createTempFile("am_", ".tmp", cacheDir)
        var totalBytes = 0L
        val okAll = runCatching {
            FileOutputStream(tmpFile).use { fos ->
                for (part in parts) {
                    if (!SolenneSecurityUtils.isSafeHttpsUrl(part.url, ALLOWED_APPLE_HOSTS)) return@use false
                    val reqBuilder = Request.Builder()
                        .url(part.url)
                        .header("User-Agent", USER_AGENT)
                    if (part.rangeHeader != null) {
                        reqBuilder.header("Range", part.rangeHeader)
                    }
                    val ok = SolenneSecurityUtils.executeWithSafeRedirects(http, reqBuilder.build(), ALLOWED_APPLE_HOSTS, maxRedirects = 3)?.use { resp ->
                        if (!resp.isSuccessful) return@use false
                        val body = resp.body ?: return@use false
                        val buf = ByteArray(16 * 1024)
                        body.byteStream().use { ins ->
                            while (true) {
                                val n = ins.read(buf)
                                if (n <= 0) break
                                totalBytes += n
                                if (totalBytes > MAX_FILE_BYTES) return@use false
                                fos.write(buf, 0, n)
                            }
                        }
                        true
                    } ?: false
                    if (!ok) return@use false
                }
                true
            }
        }.getOrDefault(false)
        if (!okAll) {
            tmpFile.delete()
            return false
        }
        return if (tmpFile.renameTo(outFile)) true else {
            runCatching { tmpFile.copyTo(outFile, overwrite = true) }.isSuccess.also { tmpFile.delete() }
        }
    }

    private fun pickBestVariantUrl(masterUrl: String, masterText: String): String? {
        if (!masterText.contains("#EXT-X-STREAM-INF")) return null
        val lines = masterText.lines()
        var bestUrl: String? = null
        var bestRank = -1

        for (i in lines.indices) {
            val line = lines[i].trim()
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue
            val nextUrlLine = lines.drop(i + 1).firstOrNull { it.trim().isNotEmpty() && !it.trim().startsWith("#") }?.trim() ?: continue
            val height = Regex("""RESOLUTION=\d+x(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val codecs = Regex("CODECS=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1).orEmpty().lowercase(Locale.US)
            val isH264 = codecs.contains("avc1")
            // Strongly prefer crisp H.264 <= 1080p for hardware decoder
            val cappedHeight = if (height in 1..1080) height else if (height > 1080) 720 else 480
            val rank = (if (isH264) 2000 else 0) + cappedHeight
            if (rank > bestRank) {
                val resolved = resolveUrl(masterUrl, nextUrlLine)
                if (resolved != null) {
                    bestRank = rank
                    bestUrl = resolved
                }
            }
        }
        return bestUrl
    }

    private fun parseByteRangeHeader(spec: String, defaultOffset: Long): Pair<String, Long>? {
        val parts = spec.split("@")
        val length = parts[0].toLongOrNull() ?: return null
        val offset = parts.getOrNull(1)?.toLongOrNull() ?: defaultOffset
        val end = offset + length - 1L
        return "bytes=$offset-$end" to (offset + length)
    }

    private fun resolveUrl(baseUrl: String, relative: String): String? {
        val resolved = if (relative.startsWith("https://", ignoreCase = true)) {
            relative
        } else if (relative.startsWith("http://", ignoreCase = true)) {
            return null
        } else {
            runCatching { URI(baseUrl).resolve(relative).toString() }.getOrNull() ?: return null
        }
        return resolved.takeIf { SolenneSecurityUtils.isSafeHttpsUrl(it, ALLOWED_APPLE_HOSTS) }
    }

    private fun httpGetText(url: String): String? {
        if (!SolenneSecurityUtils.isSafeHttpsUrl(url, ALLOWED_APPLE_HOSTS)) return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        return runCatching {
            SolenneSecurityUtils.executeWithSafeRedirects(http, req, ALLOWED_APPLE_HOSTS, maxRedirects = 3)?.use { resp ->
                if (resp.isSuccessful) {
                    SolenneSecurityUtils.readBoundedString(resp, SolenneSecurityUtils.MAX_JSON_BYTES)
                } else null
            }
        }.getOrNull()
    }

    private fun pruneCache() {
        val files = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".mp4") }
            ?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        for ((idx, f) in files.withIndex()) {
            total += f.length()
            if (idx >= 30 || total > MAX_CACHE_BYTES) {
                f.delete()
            }
        }
    }

    private fun cleanTitle(raw: String): String = raw
        .replace(Regex("""\s*[\(\[](official|lyric|lyrics|audio|music\s*video|video|hd|4k|hq|visualizer|full\s*song|from\s*"[^"]*")[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*[\(\[](feat\.?|ft\.?|featuring)\s+[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+(feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*\|.*$"""), "")
        .trim()

    private fun cleanArtist(raw: String): String = raw
        .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
        .split(",", "&", " x ", " X ", "·", "•")
        .firstOrNull()?.trim().orEmpty()

    private fun norm(s: String): String {
        val nfkd = Normalizer.normalize(s, Normalizer.Form.NFKD)
        return nfkd.replace(Regex("""\p{Mn}+"""), "")
            .lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
        private const val MAX_FILE_BYTES = 24L * 1024 * 1024
        private const val MAX_CACHE_BYTES = 48L * 1024 * 1024
        private const val MAX_HLS_SEGMENTS = 128
        private val ALLOWED_APPLE_HOSTS = setOf("apple.com", "mzstatic.com")
    }
}
