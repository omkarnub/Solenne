package com.solenne.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class SponsorBlockSegment(
    val startMs: Long,
    val endMs: Long,
)

/**
 * Maps a raw Music Video playback timestamp to the studio-audio lyrics timestamp
 * by subtracting all elapsed SponsorBlock `music_offtopic` segments (intros, skits, outros).
 * Zero allocations — safe to call at 60 FPS inside withFrameMillis.
 */
fun adjustPosForSponsorBlock(rawPosMs: Long, segments: List<SponsorBlockSegment>): Long {
    if (segments.isEmpty() || rawPosMs <= 0L) return rawPosMs
    var subtracted = 0L
    for (i in segments.indices) {
        val seg = segments[i]
        when {
            rawPosMs >= seg.endMs -> subtracted += (seg.endMs - seg.startMs)
            rawPosMs > seg.startMs -> {
                // Currently inside a non-music intro/skit: hold lyric clock cleanly at segment start
                subtracted += (rawPosMs - seg.startMs)
                break
            }
            else -> break
        }
    }
    return (rawPosMs - subtracted).coerceAtLeast(0L)
}

/**
 * Inverse mapping for Tap-to-Seek: converts a studio lyric timestamp back to the
 * real YouTube Music Video timestamp so seeking lands on the exact sung line.
 */
fun lyricTimeToRawPosMs(lyricMs: Long, segments: List<SponsorBlockSegment>): Long {
    if (segments.isEmpty() || lyricMs <= 0L) return lyricMs
    var raw = lyricMs
    for (i in segments.indices) {
        val seg = segments[i]
        if (raw >= seg.startMs) {
            raw += (seg.endMs - seg.startMs)
        } else {
            break
        }
    }
    return raw.coerceAtLeast(0L)
}

/**
 * Queries YouTube Music (WEB_REMIX Videos) + YouTube (WEB) InnerTube + SponsorBlock
 * (`music_offtopic`, fallback `intro`/`outro`) to compensate for non-music intros,
 * dialogue skits, and outros on YouTube Music videos.
 * Only triggers when a video's duration matches `track.durationMs` within ±6s so normal
 * studio audio tracks are never shifted.
 */
class SponsorBlockProvider {
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val cache = object : LinkedHashMap<String, List<SponsorBlockSegment>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SponsorBlockSegment>>?): Boolean = size > 120
    }

    fun clearMemoryCache() {
        synchronized(cache) { cache.clear() }
    }

    fun cancelInFlight() {
        runCatching { http.dispatcher.cancelAll() }
    }

    suspend fun fetchOfftopicSegments(track: TrackInfo): List<SponsorBlockSegment> = withContext(Dispatchers.IO) {
        if (track.title.isBlank() || track.durationMs < 30_000L) return@withContext emptyList()
        if (!isLikelyYouTubeOrBrowserSource(track.source)) return@withContext emptyList()

        val durSec = (track.durationMs / 1000L).toInt()
        val cacheKey = "${track.id}|${durSec / 2}"
        synchronized(cache) {
            cache[cacheKey]?.let { return@withContext it }
        }

        // 1. Fast YouTube Music WEB_REMIX Videos search (exact YTM MV catalog, compact JSON)
        val ytmIds = findYtmVideoIds(track, durSec)
        if (!isActive) return@withContext emptyList()

        val tried = HashSet<String>()
        for (vid in ytmIds) {
            if (!isActive) return@withContext emptyList()
            if (!tried.add(vid)) continue
            val segs = fetchSponsorBlockForVideo(vid, durSec)
            if (isValidSegmentSet(segs, track.durationMs)) {
                synchronized(cache) { cache[cacheKey] = segs }
                return@withContext segs
            }
        }

        // 2. Fallback: YouTube WEB search ("<title> <artist> official video")
        val ytIds = findYouTubeWebVideoIds(track, durSec)
        if (!isActive) return@withContext emptyList()

        for (vid in ytIds) {
            if (!isActive) return@withContext emptyList()
            if (!tried.add(vid)) continue
            val segs = fetchSponsorBlockForVideo(vid, durSec)
            if (isValidSegmentSet(segs, track.durationMs)) {
                synchronized(cache) { cache[cacheKey] = segs }
                return@withContext segs
            }
        }

        // No videos found at all usually means the search failed (offline), so retry next time.
        if (tried.isNotEmpty()) synchronized(cache) { cache[cacheKey] = emptyList() }
        emptyList()
    }

    private fun isValidSegmentSet(segs: List<SponsorBlockSegment>, trackDurationMs: Long): Boolean {
        if (segs.isEmpty()) return false
        val totalOffMs = segs.sumOf { it.endMs - it.startMs }
        return totalOffMs >= 1500L && totalOffMs < trackDurationMs - 20_000L
    }

    private fun isLikelyYouTubeOrBrowserSource(source: String): Boolean {
        val s = source.trim().lowercase()
        if (s.isEmpty()) return true
        return s.contains("youtube") ||
            s.contains("yt music") ||
            s.contains("brave") ||
            s.contains("chrome") ||
            s.contains("edge") ||
            s.contains("firefox") ||
            s.contains("opera") ||
            s.contains("vivaldi") ||
            s.contains("arc") ||
            s.contains("zen") ||
            s.contains("browser")
    }

    private fun cleanQueryParts(track: TrackInfo): Pair<String, String> {
        val cleanTitle = track.title
            .substringBefore("|")
            .replace(Regex("\\s*[\\(\\[](?:official|lyric|audio|video|hd|4k|full|visualizer).*?[\\)\\]]", RegexOption.IGNORE_CASE), "")
            .trim()
        val primaryArtist = track.artist
            .replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
            .split(Regex(",|&|·|•|/|\\+|\\s+feat\\.?\\s+|\\s+ft\\.?\\s+", RegexOption.IGNORE_CASE))
            .firstOrNull()?.trim().orEmpty()
        return Pair(cleanTitle, primaryArtist)
    }

    /**
     * Queries YouTube Music's own Videos tab (`WEB_REMIX`, params = Videos filter).
     * Returns videoIds whose duration matches `targetDurSec` within ±6s.
     */
    private fun findYtmVideoIds(track: TrackInfo, targetDurSec: Int): List<String> {
        val (cleanTitle, primaryArtist) = cleanQueryParts(track)
        val query = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return emptyList()

        val payload = JSONObject()
            .put("query", query)
            .put("params", "EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D")
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB_REMIX")
                        .put("clientVersion", "1.20260101.01.00")
                        .put("hl", "en")
                        .put("gl", "US"),
                ),
            )
            .toString()

        val req = Request.Builder()
            .url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", "1.20260101.01.00")
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val body = runCatching {
            SolenneSecurityUtils.executeWithSafeRedirects(http, req, setOf("music.youtube.com", "youtube.com"), maxRedirects = 3)?.use { resp ->
                if (!resp.isSuccessful) null else SolenneSecurityUtils.readBoundedString(resp, SolenneSecurityUtils.MAX_JSON_BYTES)
            }
        }.getOrNull() ?: return emptyList()

        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val matches = ArrayList<Pair<String, Int>>()
        collectYtmVideos(root, targetDurSec, matches)
        return matches.sortedBy { it.second }.map { it.first }.distinct().take(4)
    }

    private fun collectYtmVideos(node: Any?, targetDurSec: Int, out: MutableList<Pair<String, Int>>) {
        if (out.size >= 12) return
        when (node) {
            is JSONObject -> {
                val item = node.optJSONObject("musicResponsiveListItemRenderer")
                if (item != null) {
                    val vid = extractWatchVideoId(item)
                    if (vid != null && vid.length == 11) {
                        val durSec = extractDurationFromRuns(item)
                        if (durSec > 0) {
                            val diff = abs(durSec - targetDurSec)
                            if (diff <= 6) {
                                out.add(Pair(vid, diff))
                            }
                        }
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectYtmVideos(node.opt(keys.next()), targetDurSec, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectYtmVideos(node.opt(i), targetDurSec, out)
                }
            }
        }
    }

    private fun extractWatchVideoId(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val we = node.optJSONObject("watchEndpoint")
                val vid = we?.optString("videoId")?.trim()
                if (!vid.isNullOrBlank() && vid.length == 11) return vid
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = extractWatchVideoId(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = extractWatchVideoId(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun extractDurationFromRuns(node: Any?): Int {
        when (node) {
            is JSONObject -> {
                val text = node.optString("text", "").trim()
                if (text.contains(":") && text.length in 3..8) {
                    val parsed = parseDurationSec(text)
                    if (parsed >= 30) return parsed
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = extractDurationFromRuns(node.opt(keys.next()))
                    if (found > 0) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = extractDurationFromRuns(node.opt(i))
                    if (found > 0) return found
                }
            }
        }
        return 0
    }

    private fun findYouTubeWebVideoIds(track: TrackInfo, targetDurSec: Int): List<String> {
        val (cleanTitle, primaryArtist) = cleanQueryParts(track)
        val query = listOf(cleanTitle, primaryArtist, "official video")
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (query.isBlank()) return emptyList()

        val payload = JSONObject()
            .put("query", query)
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", "2.20260101.00.00")
                        .put("hl", "en")
                        .put("gl", "US"),
                ),
            )
            .toString()

        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", "2.20260101.00.00")
            .header("Origin", "https://www.youtube.com")
            .header("Referer", "https://www.youtube.com/")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val body = runCatching {
            SolenneSecurityUtils.executeWithSafeRedirects(http, req, setOf("www.youtube.com", "youtube.com"), maxRedirects = 3)?.use { resp ->
                if (!resp.isSuccessful) null else SolenneSecurityUtils.readBoundedString(resp, SolenneSecurityUtils.MAX_JSON_BYTES)
            }
        }.getOrNull() ?: return emptyList()

        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val matches = ArrayList<Pair<String, Int>>()
        collectWebVideos(root, targetDurSec, matches)
        return matches.sortedBy { it.second }.map { it.first }.distinct().take(4)
    }

    private fun collectWebVideos(node: Any?, targetDurSec: Int, out: MutableList<Pair<String, Int>>) {
        if (out.size >= 12) return
        when (node) {
            is JSONObject -> {
                val vr = node.optJSONObject("videoRenderer")
                if (vr != null) {
                    val vid = vr.optString("videoId").trim()
                    val lenStr = vr.optJSONObject("lengthText")?.optString("simpleText")?.trim().orEmpty()
                    val durSec = parseDurationSec(lenStr)
                    if (vid.length == 11 && durSec > 0) {
                        val diff = abs(durSec - targetDurSec)
                        if (diff <= 6) {
                            out.add(Pair(vid, diff))
                        }
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectWebVideos(node.opt(keys.next()), targetDurSec, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectWebVideos(node.opt(i), targetDurSec, out)
                }
            }
        }
    }

    private fun parseDurationSec(text: String): Int {
        if (text.isBlank()) return 0
        val parts = text.split(":").mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    private fun fetchSponsorBlockForVideo(videoId: String, targetDurSec: Int): List<SponsorBlockSegment> {
        if (!SolenneSecurityUtils.isValidYouTubeVideoId(videoId)) return emptyList()
        val encodedId = URLEncoder.encode(videoId, "UTF-8")
        val url = "https://sponsor.ajay.app/api/skipSegments?videoID=$encodedId" +
            "&categories=%5B%22music_offtopic%22%2C%22intro%22%2C%22outro%22%5D"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Solenne/1.0.0")
            .build()

        val body = runCatching {
            SolenneSecurityUtils.executeWithSafeRedirects(http, req, setOf("sponsor.ajay.app"), maxRedirects = 3)?.use { resp ->
                if (!resp.isSuccessful) null else SolenneSecurityUtils.readBoundedString(resp, SolenneSecurityUtils.MAX_JSON_BYTES)
            }
        }.getOrNull() ?: return emptyList()

        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val offtopic = ArrayList<SponsorBlockSegment>()
        val introOutro = ArrayList<SponsorBlockSegment>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val sbDur = obj.optDouble("videoDuration", 0.0)
            if (sbDur > 20.0 && abs(sbDur - targetDurSec.toDouble()) > 8.0) continue
            val cat = obj.optString("category", "")
            val seg = obj.optJSONArray("segment") ?: continue
            if (seg.length() < 2) continue
            val startMs = (seg.optDouble(0, -1.0) * 1000.0).toLong()
            val endMs = (seg.optDouble(1, -1.0) * 1000.0).toLong()
            if (startMs >= 0L && endMs > startMs + 400L) {
                val item = SponsorBlockSegment(startMs = startMs, endMs = endMs)
                if (cat == "music_offtopic") offtopic.add(item)
                else if (cat == "intro" || cat == "outro") introOutro.add(item)
            }
        }

        val chosen = if (offtopic.isNotEmpty()) offtopic else introOutro
        if (chosen.isEmpty()) return emptyList()

        chosen.sortBy { it.startMs }
        val merged = ArrayList<SponsorBlockSegment>(chosen.size)
        for (s in chosen) {
            if (merged.isEmpty() || s.startMs > merged.last().endMs) {
                merged.add(s)
            } else {
                val prev = merged.removeAt(merged.lastIndex)
                merged.add(SponsorBlockSegment(prev.startMs, maxOf(prev.endMs, s.endMs)))
            }
        }
        return merged
    }
}
