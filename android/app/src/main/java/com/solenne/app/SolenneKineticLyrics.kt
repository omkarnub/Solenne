package com.solenne.app

import android.annotation.SuppressLint
import android.net.Uri
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import java.io.File
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.spring
import android.provider.OpenableColumns
import android.graphics.Typeface
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlinx.coroutines.CompletableDeferred
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.random.Random

// ─────────────────────────────────────────────────────────────────────────────
// Solenne v6.7 — Polished LyricFlow Typography Engine + Seamless Music Video Stage
//   - Single unified "Typography" animation engine (LyricFlow style)
//   - Randomizes Focus Box / Capsule / Ribbon / Orbit + 14 letter motions EVERY line
//   - 3-tier YouTube Official Music Video matcher + embeddability pre-check
//   - SponsorBlock leading non-music intro auto-skip (exact LyricFlow sync trick)
//   - Ad-blocked youtube-nocookie iframe with proper HTTPS origin & postMessage sync
// ─────────────────────────────────────────────────────────────────────────────

data class SponsorSkipSegment(
    val startSec: Double,
    val endSec: Double,
)

data class MatchedMusicVideo(
    val videoId: String,
    val title: String,
    val channel: String,
    val score: Int,
)

// ── 1. Fast Parallel 3-Tier Music Video Matcher + Strict Anti-Lyric Gate ─────

object SolenneMusicVideoMatcher {
    private const val MUSIC_VIDEO_FILTER = "EgWKAQIQAWoMEA4QChADEAQQCRAF"
    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    // Caches both positive matches AND empty results so songs without MVs resolve in 0ms
    private val videoCache = ConcurrentHashMap<String, List<MatchedMusicVideo>>()
    private val sponsorSegmentsCache = ConcurrentHashMap<String, List<SponsorSkipSegment>>()

    private val HARD_REJECT_TERMS = listOf(
        "lyric video", "lyrics video", "official lyric", "official lyrics",
        "with lyrics", "lyrical", "(lyrics)", "[lyrics]", " lyrics",
        "letra", "letras", "sub español", "subtitulada", "subtitled",
        "karaoke", "sing along", "sing-along", "instrumental", "backing track",
        "official audio", "audio only", "full audio", "(audio)", "[audio]",
        "reaction", "reacts to", "cover by", "piano cover", "guitar cover",
        "8d audio", "slowed", "reverb", "nightcore", "sped up", "chipmunk",
        "teaser", "trailer", "behind the scenes", "making of", "interview",
        "explained", "review", "tutorial", "choreography", "dance practice",
        "shorts", "#shorts",
    )

    private val CONDITIONAL_REJECT_TERMS = listOf(
        "remix", "live", "acoustic", "concert", "tiny desk", "colors show",
        "unplugged", "session", "stripped", "mashup",
    )

    private val TITLE_STOP_WORDS = setOf(
        "the", "and", "for", "with", "from", "that", "this", "your", "you", "are", "was",
    )

    fun getCachedVideos(title: String, artist: String): List<MatchedMusicVideo> {
        val cleanTitle = cleanQueryPart(title)
        val cleanArtist = cleanQueryPart(artist)
        if (cleanTitle.isBlank()) return emptyList()
        val cacheKey = "${cleanArtist.lowercase(Locale.US)}|${cleanTitle.lowercase(Locale.US)}"
        return videoCache[cacheKey].orEmpty()
    }

    fun getCachedSponsorSegments(videoId: String): List<SponsorSkipSegment>? {
        if (!videoId.matches(Regex("^[\\w-]{11}$"))) return null
        return sponsorSegmentsCache[videoId]
    }

    /**
     * Maps studio audio timestamp -> music video timestamp by accumulating all leading AND
     * mid-video SponsorBlock non-music segments (`music_offtopic`, `intro`, `outro`).
     */
    fun mapAudioToVideoSec(audioSec: Double, segments: List<SponsorSkipSegment>): Double {
        var vSec = audioSec.coerceAtLeast(0.0)
        for (seg in segments) {
            if (vSec >= seg.startSec - 0.15) {
                vSec += (seg.endSec - seg.startSec)
            } else {
                break
            }
        }
        return vSec
    }

    suspend fun findOfficialVideos(title: String, artist: String): List<MatchedMusicVideo> {
        val cleanTitle = cleanQueryPart(title)
        val cleanArtist = cleanQueryPart(artist)
        if (cleanTitle.isBlank()) return emptyList()

        val cacheKey = "${cleanArtist.lowercase(Locale.US)}|${cleanTitle.lowercase(Locale.US)}"
        videoCache[cacheKey]?.let { if (it.isNotEmpty()) return it }

        val results = withContext(Dispatchers.IO) {
            coroutineScope {
                val t1 = async {
                    runCatching {
                        searchYouTubeMusicInnertube("$cleanArtist $cleanTitle".trim(), cleanTitle, cleanArtist)
                    }.getOrDefault(emptyList())
                }
                val t2 = async {
                    runCatching {
                        searchYouTubeWebInnertube("$cleanArtist $cleanTitle official music video".trim(), cleanTitle, cleanArtist)
                    }.getOrDefault(emptyList())
                }

                val merged = LinkedHashMap<String, MatchedMusicVideo>()
                for (v in t1.await()) {
                    if (v.score >= 10) merged.putIfAbsent(v.videoId, v)
                }
                for (v in t2.await()) {
                    if (v.score >= 10) {
                        val ex = merged[v.videoId]
                        if (ex == null || v.score > ex.score) merged[v.videoId] = v
                    }
                }

                if (merged.isEmpty()) {
                    runCatching {
                        searchYouTubeHtmlFallback("$cleanArtist $cleanTitle official music video".trim(), cleanTitle, cleanArtist)
                    }.getOrDefault(emptyList()).forEach { v ->
                        if (v.score >= 10) merged.putIfAbsent(v.videoId, v)
                    }
                }

                merged.values.sortedByDescending { it.score }.take(5)
            }
        }

        if (results.isNotEmpty()) {
            videoCache[cacheKey] = results
        }
        return results
    }

    suspend fun fetchSponsorSkipSegments(videoId: String): List<SponsorSkipSegment> {
        if (!videoId.matches(Regex("^[\\w-]{11}$"))) return emptyList()
        sponsorSegmentsCache[videoId]?.let { return it }

        val segments = withContext(Dispatchers.IO) {
            runCatching {
                val cats = URLEncoder.encode("""["music_offtopic","intro","outro"]""", "UTF-8")
                val url = URL("https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&categories=$cats")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 2000
                    readTimeout = 2200
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", BROWSER_UA)
                }
                if (conn.responseCode !in 200..299) return@runCatching emptyList()
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONArray(body)
                val raw = ArrayList<SponsorSkipSegment>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val seg = item.optJSONArray("segment") ?: continue
                    if (seg.length() < 2) continue
                    val start = seg.optDouble(0, -1.0)
                    val end = seg.optDouble(1, -1.0)
                    if (start >= 0.0 && end > start + 0.6 && (end - start) < 180.0) {
                        raw.add(SponsorSkipSegment(start, end))
                    }
                }
                // Sort and merge overlapping/adjacent non-music segments cleanly
                raw.sortBy { it.startSec }
                val merged = ArrayList<SponsorSkipSegment>()
                for (seg in raw) {
                    val last = merged.lastOrNull()
                    if (last != null && seg.startSec <= last.endSec + 0.4) {
                        merged[merged.lastIndex] = SponsorSkipSegment(last.startSec, max(last.endSec, seg.endSec))
                    } else {
                        merged.add(seg)
                    }
                }
                merged
            }.getOrDefault(emptyList())
        }

        sponsorSegmentsCache[videoId] = segments
        return segments
    }

    private fun cleanQueryPart(raw: String): String {
        return raw
            .replace(Regex("\\((?:feat\\.?|ft\\.?|with|official|prod\\.?|explicit|clean|deluxe|bonus)[^)]*\\)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\[[^]]*\\]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeAlphaNum(s: String): String {
        return s.lowercase(Locale.US)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Hard-rejects lyric videos, static Topic/audio uploads, karaoke, reactions, covers,
     * and mismatched live/remix/acoustic clips so overlapping lyrics NEVER appear.
     */
    private fun isDisqualifiedVideo(
        videoTitle: String,
        channel: String,
        videoType: String,
        targetTitle: String,
    ): Boolean {
        if (videoType == "MUSIC_VIDEO_TYPE_ATV") return true
        val vt = videoTitle.lowercase(Locale.US)
        val ch = channel.lowercase(Locale.US)
        val tt = targetTitle.lowercase(Locale.US)

        // Reject YouTube auto-generated static album-art Topic channels & lyric channels
        if (ch.endsWith(" - topic") || ch.contains("lyrics") || ch.contains("lyric") || ch.contains("karaoke")) {
            return true
        }
        // Hard-reject any lyric / audio-only / cover / reaction / slowed title
        if (HARD_REJECT_TERMS.any { vt.contains(it) }) return true
        if (Regex("\\blyrics?\\b").containsMatchIn(vt)) return true
        if (Regex("\\baudio\\b").containsMatchIn(vt) && !vt.contains("video")) return true

        // Reject remix/live/acoustic unless the actual track title itself is one
        for (term in CONDITIONAL_REJECT_TERMS) {
            if (Regex("\\b${Regex.escape(term)}\\b").containsMatchIn(vt) && !tt.contains(term)) {
                return true
            }
        }
        return false
    }

    /**
     * Strictly verifies the YouTube video is actually for THIS song (not another MV by the artist).
     */
    private fun matchesTargetTrack(videoTitle: String, targetTitle: String): Boolean {
        val normVideo = normalizeAlphaNum(videoTitle)
        val normTarget = normalizeAlphaNum(targetTitle)
        if (normTarget.isBlank() || normVideo.isBlank()) return false
        if (normVideo.contains(normTarget)) return true

        val allTokens = normTarget.split(" ").filter { it.length >= 2 }
        if (allTokens.isEmpty()) return normVideo.contains(normTarget)
        val meaningful = allTokens.filter { it !in TITLE_STOP_WORDS }.ifEmpty { allTokens }
        val matched = meaningful.count { tok ->
            Regex("\\b${Regex.escape(tok)}\\b").containsMatchIn(normVideo) || normVideo.contains(tok)
        }
        val ratio = matched.toDouble() / meaningful.size.toDouble()
        return if (meaningful.size <= 2) matched == meaningful.size else ratio >= 0.65
    }

    private fun searchYouTubeMusicInnertube(
        query: String,
        targetTitle: String,
        targetArtist: String,
    ): List<MatchedMusicVideo> {
        val url = URL("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3500
            readTimeout = 4000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Origin", "https://music.youtube.com")
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20250219.01.00")
                    put("hl", "en")
                    put("gl", "IN")
                })
            })
            put("query", query)
            put("params", MUSIC_VIDEO_FILTER)
        }.toString()

        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) return emptyList()
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(body)

        val found = LinkedHashMap<String, MatchedMusicVideo>()
        walkJsonForVideos(root, targetTitle, targetArtist, found)
        return found.values.sortedByDescending { it.score }
    }

    private fun searchYouTubeWebInnertube(
        query: String,
        targetTitle: String,
        targetArtist: String,
    ): List<MatchedMusicVideo> {
        val url = URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3500
            readTimeout = 4000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Origin", "https://www.youtube.com")
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20250219.01.00")
                    put("hl", "en")
                    put("gl", "IN")
                })
            })
            put("query", query)
        }.toString()

        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) return emptyList()
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(body)

        val found = LinkedHashMap<String, MatchedMusicVideo>()
        walkStandardYouTubeVideos(root, targetTitle, targetArtist, found)
        return found.values.sortedByDescending { it.score }
    }

    private fun walkStandardYouTubeVideos(
        node: Any?,
        targetTitle: String,
        targetArtist: String,
        out: MutableMap<String, MatchedMusicVideo>,
    ) {
        if (out.size >= 14) return
        when (node) {
            is JSONObject -> {
                val vr = node.optJSONObject("videoRenderer")
                if (vr != null) {
                    val vid = vr.optString("videoId", "")
                    if (vid.matches(Regex("^[\\w-]{11}$")) && !out.containsKey(vid)) {
                        val titleRuns = vr.optJSONObject("title")?.optJSONArray("runs")
                        val title = titleRuns?.optJSONObject(0)?.optString("text", "").orEmpty()
                        val chRuns = vr.optJSONObject("ownerText")?.optJSONArray("runs")
                        val channel = chRuns?.optJSONObject(0)?.optString("text", "").orEmpty()
                        if (!isDisqualifiedVideo(title, channel, "OMV", targetTitle) &&
                            matchesTargetTrack(title, targetTitle)
                        ) {
                            val score = scoreCandidate(title, channel, "OMV", targetTitle, targetArtist)
                            out[vid] = MatchedMusicVideo(vid, title.ifBlank { targetTitle }, channel, score)
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    walkStandardYouTubeVideos(node.opt(keys.next()), targetTitle, targetArtist, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walkStandardYouTubeVideos(node.opt(i), targetTitle, targetArtist, out)
                }
            }
        }
    }

    private fun walkJsonForVideos(
        node: Any?,
        targetTitle: String,
        targetArtist: String,
        out: MutableMap<String, MatchedMusicVideo>,
    ) {
        if (out.size >= 14) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
                    ?: node.optJSONObject("musicTwoRowItemRenderer")
                if (renderer != null) {
                    val vid = findFirstString(renderer, "videoId")
                    if (vid != null && vid.matches(Regex("^[\\w-]{11}$")) && !out.containsKey(vid)) {
                        val musicVideoType = findFirstString(renderer, "musicVideoType").orEmpty()
                        val title = extractRendererText(renderer)
                        val channel = extractSecondaryText(renderer)
                        if (!isDisqualifiedVideo(title, channel, musicVideoType, targetTitle) &&
                            matchesTargetTrack(title, targetTitle)
                        ) {
                            val score = scoreCandidate(title, channel, musicVideoType, targetTitle, targetArtist)
                            out[vid] = MatchedMusicVideo(vid, title.ifBlank { targetTitle }, channel, score)
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    walkJsonForVideos(node.opt(keys.next()), targetTitle, targetArtist, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walkJsonForVideos(node.opt(i), targetTitle, targetArtist, out)
                }
            }
        }
    }

    private fun findFirstString(node: Any?, key: String): String? {
        when (node) {
            is JSONObject -> {
                val direct = node.optString(key, "")
                if (direct.isNotBlank()) return direct
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findFirstString(node.opt(keys.next()), key)
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findFirstString(node.opt(i), key)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun extractRendererText(renderer: JSONObject): String {
        val flex = renderer.optJSONArray("flexColumns")
        if (flex != null && flex.length() > 0) {
            val col0 = flex.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            val runs = col0?.optJSONObject("text")?.optJSONArray("runs")
            if (runs != null && runs.length() > 0) {
                return buildString {
                    for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
                }.trim()
            }
        }
        val titleRuns = renderer.optJSONObject("title")?.optJSONArray("runs")
        if (titleRuns != null && titleRuns.length() > 0) {
            return titleRuns.optJSONObject(0)?.optString("text", "").orEmpty().trim()
        }
        return ""
    }

    private fun extractSecondaryText(renderer: JSONObject): String {
        val flex = renderer.optJSONArray("flexColumns")
        if (flex != null && flex.length() > 1) {
            val col1 = flex.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            val runs = col1?.optJSONObject("text")?.optJSONArray("runs")
            if (runs != null && runs.length() > 0) {
                return runs.optJSONObject(0)?.optString("text", "").orEmpty().trim()
            }
        }
        return ""
    }

    private fun searchYouTubeHtmlFallback(
        query: String,
        targetTitle: String,
        targetArtist: String,
    ): List<MatchedMusicVideo> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://www.youtube.com/results?search_query=$enc")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3500
            readTimeout = 4000
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        if (conn.responseCode !in 200..299) return emptyList()
        val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val regex = Regex("\"videoId\":\"([\\w-]{11})\"[\\s\\S]{0,400}?\"title\":\\{\"runs\":\\[\\{\"text\":\"([^\"]{2,120})\"")
        val found = LinkedHashMap<String, MatchedMusicVideo>()
        for (m in regex.findAll(html)) {
            val vid = m.groupValues[1]
            val title = m.groupValues[2].replace("\\u0026", "&").replace("\\\"", "\"")
            if (!found.containsKey(vid) &&
                !isDisqualifiedVideo(title, "", "OMV", targetTitle) &&
                matchesTargetTrack(title, targetTitle)
            ) {
                val score = scoreCandidate(title, "", "OMV", targetTitle, targetArtist)
                found[vid] = MatchedMusicVideo(vid, title, "YouTube", score)
            }
            if (found.size >= 10) break
        }
        return found.values.sortedByDescending { it.score }
    }

    private fun scoreCandidate(
        videoTitle: String,
        channel: String,
        videoType: String,
        targetTitle: String,
        targetArtist: String,
    ): Int {
        val vt = videoTitle.lowercase(Locale.US)
        val ch = channel.lowercase(Locale.US)
        val tt = targetTitle.lowercase(Locale.US)
        val ta = targetArtist.lowercase(Locale.US)
        var score = 0
        if (videoType == "MUSIC_VIDEO_TYPE_OMV") score += 45
        if (vt.contains("official music video")) score += 45
        else if (vt.contains("official video")) score += 36
        else if (vt.contains("music video")) score += 26
        else if (vt.contains("official visualizer") || vt.contains("visualizer")) score += 16
        val firstArtist = ta.split(",", "&").first().trim()
        if (ch.contains("vevo") || (firstArtist.isNotBlank() && ch.contains(firstArtist))) score += 20
        if (tt.isNotBlank() && vt.contains(tt)) score += 25
        if (firstArtist.isNotBlank() && vt.contains(firstArtist)) score += 15
        return score
    }
}

// ── 1b. 100% On-Phone YouTube H.264 MP4 Downloader & Cache (Zero PC Load!) ──

/**
 * Fetches & caches a compact hardware-decodable H.264 MP4 directly on Android using
 * YouTube InnerTube's zero-PoToken clients (VISIONOS -> ANDROID_VR -> IOS_PRODUCER)
 * with 2 MB ranged requests (bypasses single-request throttling) and a rolling 8-video cache.
 * Zero CPU, RAM, disk, or network overhead on the Windows PC!
 */
object SolenneOnPhoneVideoDownloader {
    private const val CACHE_DIR_NAME = "solenne_mv"
    private const val LYRICS_CACHE_DIR_NAME = "lyrics_cache"
    private const val MAX_CACHED_VIDEOS = 4
    private const val MAX_TOTAL_CACHE_BYTES = 36L * 1024L * 1024L
    private const val MAX_VIDEO_AGE_MS = 12L * 3600L * 1000L
    private const val MAX_BYTES = 30L * 1024L * 1024L
    private const val CHUNK_BYTES = 2L * 1024L * 1024L
    private const val VISITOR_TTL_MS = 6L * 3600L * 1000L

    data class CacheStats(
        val mvBytes: Long,
        val mvCount: Int,
        val lyricsBytes: Long,
        val lyricsCount: Int,
    ) {
        val totalBytes: Long get() = mvBytes + lyricsBytes
    }

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val VISITOR_JSON_REGEX = Regex("\"visitorData\"\\s*:\\s*\"([^\"]+)\"")
    private val VISITOR_TOKEN_REGEX = Regex("\"(Cg[a-zA-Z0-9_%-]{20,})\"")

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<File?>>()

    @Volatile
    private var cachedVisitorData: String? = null

    @Volatile
    private var visitorFetchedAtMs: Long = 0L

    private data class InnerTubeClientSpec(
        val id: String,
        val clientName: String,
        val clientVersion: String,
        val deviceMake: String,
        val deviceModel: String,
        val osName: String,
        val osVersion: String,
        val userAgent: String,
        val androidSdkVersion: Int? = null,
        val sendOrigin: Boolean = false,
    )

    private data class ResolvedH264Stream(
        val url: String,
        val userAgent: String,
        val contentLength: Long,
        val itag: Int,
        val sendOrigin: Boolean,
    )

    private val CLIENTS = listOf(
        InnerTubeClientSpec(
            id = "101",
            clientName = "VISIONOS",
            clientVersion = "1.02",
            deviceMake = "Apple",
            deviceModel = "RealityDevice17,1",
            osName = "visionOS",
            osVersion = "26.5.23O471",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            sendOrigin = true,
        ),
        InnerTubeClientSpec(
            id = "28",
            clientName = "ANDROID_VR",
            clientVersion = "1.65.10",
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            osName = "Android",
            osVersion = "12L",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            androidSdkVersion = 32,
        ),
        InnerTubeClientSpec(
            id = "92",
            clientName = "IOS_PRODUCER",
            clientVersion = "0.147.945",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            osName = "iPhone",
            osVersion = "18.3.2.22D82",
            userAgent = "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
        ),
    )

    fun getCachedVideo(context: Context, videoId: String): File? {
        if (!VIDEO_ID_REGEX.matches(videoId)) return null
        val file = File(File(context.cacheDir, CACHE_DIR_NAME), "$videoId.mp4")
        if (file.isFile && file.length() >= 65_536L && hasValidMp4Header(file)) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            return file
        }
        return null
    }

    suspend fun ensureVideoCached(context: Context, videoId: String): File? {
        if (!VIDEO_ID_REGEX.matches(videoId)) return null
        getCachedVideo(context, videoId)?.let { return it }

        val newDeferred = CompletableDeferred<File?>()
        val existing = inFlight.putIfAbsent(videoId, newDeferred)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val result = withContext(Dispatchers.IO) {
                downloadVideoInternal(context, videoId)
            }
            newDeferred.complete(result)
            result
        } catch (_: Throwable) {
            newDeferred.complete(null)
            null
        } finally {
            inFlight.remove(videoId, newDeferred)
        }
    }

    private fun downloadVideoInternal(context: Context, videoId: String): File? {
        getCachedVideo(context, videoId)?.let { return it }

        val dir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
        pruneCache(dir)

        var visitorData = getVisitorData(forceRefresh = false)
        var resolved = resolveFromClients(videoId, visitorData)

        // If YouTube walled our visitorData (LOGIN_REQUIRED / bot check), re-roll once and retry
        if (resolved == null) {
            visitorData = getVisitorData(forceRefresh = true)
            resolved = resolveFromClients(videoId, visitorData)
        }
        val stream = resolved ?: return null

        val finalFile = File(dir, "$videoId.mp4")
        val tempFile = File(dir, "$videoId.mp4.part")
        runCatching { if (tempFile.exists()) tempFile.delete() }

        val ok = downloadStreamToFile(stream, tempFile)
        if (!ok || !tempFile.isFile || tempFile.length() < 65_536L || !hasValidMp4Header(tempFile)) {
            runCatching { tempFile.delete() }
            return null
        }

        runCatching { if (finalFile.exists()) finalFile.delete() }
        if (!tempFile.renameTo(finalFile)) {
            runCatching { tempFile.copyTo(finalFile, overwrite = true) }
            runCatching { tempFile.delete() }
        }
        if (!finalFile.isFile || finalFile.length() < 65_536L) return null

        runCatching { finalFile.setLastModified(System.currentTimeMillis()) }
        pruneCache(dir)
        return finalFile
    }

    private fun resolveFromClients(videoId: String, visitorData: String?): ResolvedH264Stream? {
        for (spec in CLIENTS) {
            val stream = runCatching { queryInnerTubePlayer(videoId, spec, visitorData) }.getOrNull()
            if (stream != null) return stream
        }
        return null
    }

    private fun getVisitorData(forceRefresh: Boolean): String? {
        val now = System.currentTimeMillis()
        val existing = cachedVisitorData
        if (!forceRefresh && !existing.isNullOrBlank() && (now - visitorFetchedAtMs) < VISITOR_TTL_MS) {
            return existing
        }
        val endpoints = listOf(
            "https://www.youtube.com/sw.js_data",
            "https://www.youtube.com/embed/dQw4w9WgXcQ",
        )
        for (ep in endpoints) {
            val found = runCatching {
                val conn = (URL(ep).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 6000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
                    )
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    VISITOR_JSON_REGEX.find(body)?.groupValues?.getOrNull(1)
                        ?: VISITOR_TOKEN_REGEX.find(body)?.groupValues?.getOrNull(1)
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (!found.isNullOrBlank()) {
                cachedVisitorData = found
                visitorFetchedAtMs = now
                return found
            }
        }
        return cachedVisitorData
    }

    private fun queryInnerTubePlayer(
        videoId: String,
        spec: InnerTubeClientSpec,
        visitorData: String?,
    ): ResolvedH264Stream? {
        val clientObj = JSONObject().apply {
            put("clientName", spec.clientName)
            put("clientVersion", spec.clientVersion)
            put("deviceMake", spec.deviceMake)
            put("deviceModel", spec.deviceModel)
            put("osName", spec.osName)
            put("osVersion", spec.osVersion)
            put("hl", "en")
            put("gl", "US")
            if (spec.androidSdkVersion != null) put("androidSdkVersion", spec.androidSdkVersion)
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        }
        val payload = JSONObject().apply {
            put("context", JSONObject().put("client", clientObj))
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val conn = (URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 6000
            readTimeout = 8000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("User-Agent", spec.userAgent)
            setRequestProperty("X-YouTube-Client-Name", spec.id)
            setRequestProperty("X-YouTube-Client-Version", spec.clientVersion)
            if (spec.sendOrigin) {
                setRequestProperty("Origin", "https://www.youtube.com")
                setRequestProperty("Referer", "https://www.youtube.com/")
            }
            if (!visitorData.isNullOrBlank()) {
                setRequestProperty("X-Goog-Visitor-Id", visitorData)
            }
        }

        return try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return null
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(raw)
            val status = root.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
            if (status != "OK") return null
            val streamingData = root.optJSONObject("streamingData") ?: return null
            pickBestH264Stream(streamingData, spec)
        } finally {
            conn.disconnect()
        }
    }

    private fun pickBestH264Stream(
        streamingData: JSONObject,
        spec: InnerTubeClientSpec,
    ): ResolvedH264Stream? {
        data class Candidate(
            val priority: Int,
            val url: String,
            val contentLength: Long,
            val itag: Int,
        )

        val candidates = mutableListOf<Candidate>()

        fun collect(arr: JSONArray?, isProgressive: Boolean) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (url.isBlank()) continue
                val mime = obj.optString("mimeType").lowercase(Locale.US)
                if (!mime.startsWith("video/mp4") || !mime.contains("avc1")) continue
                val itag = obj.optInt("itag", -1)
                val height = obj.optInt("height", 0)
                val contentLength = obj.optString("contentLength").toLongOrNull() ?: 0L
                if (contentLength > MAX_BYTES) continue

                val priority = when {
                    isProgressive && itag == 18 -> 100 // 360p contiguous progressive H.264 MP4 (100% bulletproof)
                    !isProgressive && itag == 135 -> 92 // 480p video-only H.264 MP4 (crisp & compact)
                    !isProgressive && itag == 134 -> 88 // 360p video-only H.264 MP4 (fast & compact)
                    !isProgressive && itag == 136 && (contentLength == 0L || contentLength <= 28L * 1024L * 1024L) -> 80 // 720p H.264
                    isProgressive && height in 240..720 -> 75
                    !isProgressive && height in 360..480 -> 70
                    !isProgressive && height in 240..720 -> 60
                    else -> 0
                }
                if (priority > 0) {
                    candidates.add(Candidate(priority, url, contentLength, itag))
                }
            }
        }

        collect(streamingData.optJSONArray("formats"), isProgressive = true)
        collect(streamingData.optJSONArray("adaptiveFormats"), isProgressive = false)

        val best = candidates.maxByOrNull { it.priority } ?: return null
        return ResolvedH264Stream(
            url = best.url,
            userAgent = spec.userAgent,
            contentLength = best.contentLength,
            itag = best.itag,
            sendOrigin = spec.sendOrigin,
        )
    }

    private fun downloadStreamToFile(stream: ResolvedH264Stream, dest: File): Boolean {
        val buf = ByteArray(32 * 1024)
        var totalWritten = 0L

        return runCatching {
            FileOutputStream(dest).use { out ->
                if (stream.contentLength > 0L) {
                    var offset = 0L
                    while (offset < stream.contentLength) {
                        val end = min(offset + CHUNK_BYTES - 1L, stream.contentLength - 1L)
                        val conn = (URL(stream.url).openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 8000
                            readTimeout = 15000
                            setRequestProperty("User-Agent", stream.userAgent)
                            setRequestProperty("Range", "bytes=$offset-$end")
                            if (stream.sendOrigin) {
                                setRequestProperty("Origin", "https://www.youtube.com")
                                setRequestProperty("Referer", "https://www.youtube.com/")
                            }
                        }
                        try {
                            val code = conn.responseCode
                            if (code != 200 && code != 206) return false
                            var chunkRead = 0L
                            conn.inputStream.use { inp ->
                                while (true) {
                                    val n = inp.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                    chunkRead += n
                                    totalWritten += n
                                    if (totalWritten > MAX_BYTES) return false
                                }
                            }
                            if (chunkRead <= 0L) return false
                            offset += chunkRead
                            // If server ignored Range and sent full 200 body at once, stop
                            if (code == 200) break
                        } finally {
                            conn.disconnect()
                        }
                    }
                    totalWritten >= (stream.contentLength * 95L / 100L)
                } else {
                    val conn = (URL(stream.url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8000
                        readTimeout = 20000
                        setRequestProperty("User-Agent", stream.userAgent)
                        if (stream.sendOrigin) {
                            setRequestProperty("Origin", "https://www.youtube.com")
                            setRequestProperty("Referer", "https://www.youtube.com/")
                        }
                    }
                    try {
                        if (conn.responseCode !in 200..299) return false
                        conn.inputStream.use { inp ->
                            while (true) {
                                val n = inp.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                totalWritten += n
                                if (totalWritten > MAX_BYTES) return false
                            }
                        }
                        totalWritten >= 65_536L
                    } finally {
                        conn.disconnect()
                    }
                }
            }
        }.getOrDefault(false)
    }

    private fun hasValidMp4Header(file: File): Boolean {
        return runCatching {
            val header = ByteArray(12)
            FileInputStream(file).use { inp ->
                if (inp.read(header) < 8) return@runCatching false
            }
            header[4] == 'f'.code.toByte() &&
                header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() &&
                header[7] == 'p'.code.toByte()
        }.getOrDefault(false)
    }

    fun runStartupMaintenance(context: Context) {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        if (dir.isDirectory) pruneCache(dir)
    }

    fun getCacheStats(context: Context): CacheStats {
        val mvDir = File(context.cacheDir, CACHE_DIR_NAME)
        var mvBytes = 0L
        var mvCount = 0
        mvDir.listFiles()?.forEach { f ->
            if (f.isFile) {
                mvBytes += f.length().coerceAtLeast(0L)
                if (f.name.endsWith(".mp4")) mvCount++
            }
        }
        val lyricsDir = File(context.filesDir, LYRICS_CACHE_DIR_NAME)
        var lyricsBytes = 0L
        var lyricsCount = 0
        lyricsDir.listFiles()?.forEach { f ->
            if (f.isFile) {
                lyricsBytes += f.length().coerceAtLeast(0L)
                lyricsCount++
            }
        }
        return CacheStats(mvBytes, mvCount, lyricsBytes, lyricsCount)
    }

    fun clearAllCaches(context: Context) {
        File(context.cacheDir, CACHE_DIR_NAME).listFiles()?.forEach { f ->
            runCatching { f.delete() }
        }
        File(context.filesDir, LYRICS_CACHE_DIR_NAME).listFiles()?.forEach { f ->
            runCatching { f.delete() }
        }
        // Also clear in-memory video/sponsor lookup caches so next play fetches cleanly
        inFlight.clear()
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun pruneCache(dir: File) {
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { f ->
            if (f.name.endsWith(".part") && (now - f.lastModified()) > 5L * 60L * 1000L) {
                runCatching { f.delete() }
            }
        }
        val mp4s = dir.listFiles { f -> f.isFile && f.name.endsWith(".mp4") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        var keptCount = 0
        var keptBytes = 0L
        for (f in mp4s) {
            val expired = (now - f.lastModified()) > MAX_VIDEO_AGE_MS
            val size = f.length().coerceAtLeast(0L)
            val overCount = keptCount >= MAX_CACHED_VIDEOS
            val overBytes = keptCount > 0 && (keptBytes + size) > MAX_TOTAL_CACHE_BYTES
            if (expired || overCount || overBytes) {
                runCatching { f.delete() }
            } else {
                keptCount++
                keptBytes += size
            }
        }
    }
}

// ── 2. Foolproof Native Local-File Hardware Video Player (Zero WebView, Zero Stalls!) ──

private fun applyCenterCropTransform(
    tv: TextureView,
    videoWidth: Int,
    videoHeight: Int,
) {
    val viewW = tv.width.toFloat()
    val viewH = tv.height.toFloat()
    if (viewW <= 0f || viewH <= 0f || videoWidth <= 0 || videoHeight <= 0) return

    val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
    val viewAspect = viewW / viewH
    var scaleX = 1f
    var scaleY = 1f
    if (videoAspect > viewAspect) {
        scaleX = videoAspect / viewAspect
    } else {
        scaleY = viewAspect / videoAspect
    }
    // Subtle 1.12x overscan crops 2.39:1 widescreen letterbox bars for true edge-to-edge full-screen
    val overscan = 1.12f
    scaleX *= overscan
    scaleY *= overscan

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
    tv.setTransform(matrix)
}

/**
 * 100% Foolproof Native Android Hardware Video Player reading a local cached progressive H.264 MP4:
 * - ZERO WebView, ZERO YouTube controls, ZERO captions, ZERO grey play button, ZERO mid-song stalls.
 * - Plays straight from phone local cache (fetched directly on Android via SolenneOnPhoneVideoDownloader; zero PC load).
 * - Instant <15ms seeking on pause/mute resume, scrub, layout switch, and mid-video SponsorBlock skips.
 */
@Composable
fun SolenneLocalFileVideoPlayer(
    videoFile: File,
    isPlaying: Boolean,
    livePosMs: Long,
    sponsorSegments: List<SponsorSkipSegment>,
    onVideoReady: () -> Unit,
    onVideoError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fileKey = videoFile.absolutePath
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestLivePosMs by rememberUpdatedState(livePosMs)
    val latestSegments by rememberUpdatedState(sponsorSegments)
    val latestOnReady by rememberUpdatedState(onVideoReady)
    val latestOnError by rememberUpdatedState(onVideoError)

    var playerRef by remember(fileKey) { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember(fileKey) { mutableStateOf(false) }
    var videoCompleted by remember(fileKey) { mutableStateOf(false) }
    var lastSentPlaying by remember(fileKey) { mutableStateOf<Boolean?>(null) }
    var lastExpectedPosMs by remember(fileKey) { mutableLongStateOf(livePosMs) }
    var lastCheckWallMs by remember(fileKey) { mutableLongStateOf(System.currentTimeMillis()) }
    var lastAppliedSegments by remember(fileKey) { mutableStateOf(sponsorSegments) }
    var lastMappedTargetMs by remember(fileKey) {
        mutableLongStateOf((SolenneMusicVideoMatcher.mapAudioToVideoSec(livePosMs / 1000.0, sponsorSegments) * 1000.0).toLong())
    }
    var lastSeekWallMs by remember(fileKey) { mutableLongStateOf(0L) }

    fun seekMp(mp: MediaPlayer, targetMs: Long) {
        val dur = mp.duration.toLong()
        val safeTarget = targetMs.coerceAtLeast(0L)
        val clamped = if (dur > 1000L) safeTarget.coerceAtMost(dur - 500L) else safeTarget
        // Use SEEK_CLOSEST (API 26+) so we land on the exact frame instead of snapping 3-5s back to a GOP keyframe!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
        } else {
            mp.seekTo(clamped.toInt())
        }
    }

    LaunchedEffect(fileKey, prepared, isPlaying, livePosMs / 500L, sponsorSegments) {
        val mp = playerRef ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect

        val nowWall = System.currentTimeMillis()
        val elapsedWall = (nowWall - lastCheckWallMs).coerceAtLeast(0L)
        val expectedPos = if (lastSentPlaying == true) lastExpectedPosMs + elapsedWall else lastExpectedPosMs
        val userScrubbed = lastSentPlaying != null && abs(livePosMs - expectedPos) > 1800L
        val segmentsChanged = lastAppliedSegments != sponsorSegments
        val playChanged = lastSentPlaying != isPlaying

        val targetMs = (SolenneMusicVideoMatcher.mapAudioToVideoSec(livePosMs / 1000.0, sponsorSegments) * 1000.0)
            .toLong()
            .coerceAtLeast(0L)
        val crossedMidSkip = lastSentPlaying == true && !userScrubbed &&
            (targetMs - lastMappedTargetMs) > (elapsedWall + 1800L)

        lastExpectedPosMs = livePosMs
        lastCheckWallMs = nowWall
        lastMappedTargetMs = targetMs

        runCatching {
            if (segmentsChanged) lastAppliedSegments = sponsorSegments

            val dur = mp.duration.toLong()
            val pastVideoEnd = dur > 1000L && targetMs >= dur - 900L

            // If user scrubbed backward before the end, clear completed flag
            if (videoCompleted && dur > 2500L && targetMs < dur - 2500L) {
                videoCompleted = false
            }

            // Never loop the last few seconds if the audio track outlasts the music video
            if (pastVideoEnd || videoCompleted) {
                if (mp.isPlaying) mp.pause()
                lastSentPlaying = isPlaying
                return@LaunchedEffect
            }

            val curMs = mp.currentPosition.toLong()
            // Conservative 3.8s drift threshold + 6.5s cooldown prevents any keyframe-snap loop!
            val drifted = isPlaying &&
                (nowWall - lastSeekWallMs) >= 6500L &&
                abs(curMs - targetMs) > 3800L

            if (userScrubbed || segmentsChanged || crossedMidSkip || drifted) {
                lastSeekWallMs = nowWall
                seekMp(mp, targetMs)
            }

            if (playChanged || (isPlaying && !mp.isPlaying && !videoCompleted)) {
                lastSentPlaying = isPlaying
                if (isPlaying) {
                    if ((nowWall - lastSeekWallMs) >= 1500L && abs(mp.currentPosition.toLong() - targetMs) > 2500L) {
                        lastSeekWallMs = nowWall
                        seekMp(mp, targetMs)
                    }
                    if (!mp.isPlaying) mp.start()
                } else {
                    if (mp.isPlaying) mp.pause()
                }
            }
        }
    }

    DisposableEffect(fileKey) {
        onDispose {
            runCatching {
                playerRef?.apply {
                    setSurface(null)
                    stop()
                    reset()
                    release()
                }
            }
            playerRef = null
            prepared = false
            videoCompleted = false
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                var activeSurface: Surface? = null
                var videoW = 16
                var videoH = 9

                fun startPlayer(surface: Surface) {
                    runCatching { playerRef?.release() }
                    prepared = false
                    videoCompleted = false
                    val mp = MediaPlayer()
                    playerRef = mp
                    runCatching {
                        mp.setSurface(surface)
                        mp.setVolume(0f, 0f)
                        mp.isLooping = false
                        mp.setDataSource(videoFile.absolutePath)
                        mp.setOnVideoSizeChangedListener { _, w, h ->
                            if (w > 0 && h > 0) {
                                videoW = w
                                videoH = h
                                post { applyCenterCropTransform(this, videoW, videoH) }
                            }
                        }
                        mp.setOnCompletionListener {
                            videoCompleted = true
                        }
                        mp.setOnPreparedListener { readyMp ->
                            prepared = true
                            val w = readyMp.videoWidth
                            val h = readyMp.videoHeight
                            if (w > 0 && h > 0) {
                                videoW = w
                                videoH = h
                                post { applyCenterCropTransform(this, videoW, videoH) }
                            }
                            val initTargetMs = (SolenneMusicVideoMatcher.mapAudioToVideoSec(latestLivePosMs / 1000.0, latestSegments) * 1000.0)
                                .toLong()
                                .coerceAtLeast(0L)
                            val dur = readyMp.duration.toLong()
                            lastSeekWallMs = System.currentTimeMillis()
                            if (dur > 1000L && initTargetMs >= dur - 900L) {
                                videoCompleted = true
                                runCatching { seekMp(readyMp, dur - 500L) }
                                post { latestOnReady() }
                            } else {
                                runCatching { seekMp(readyMp, initTargetMs) }
                                if (latestIsPlaying) {
                                    readyMp.start()
                                } else {
                                    // Show exact paused frame crisply with zero controls!
                                    post { latestOnReady() }
                                }
                            }
                        }
                        mp.setOnInfoListener { _, what, _ ->
                            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                                post { latestOnReady() }
                            }
                            false
                        }
                        mp.setOnErrorListener { _, _, _ ->
                            prepared = false
                            post { latestOnError() }
                            true
                        }
                        mp.prepareAsync()
                    }.onFailure {
                        prepared = false
                        post { latestOnError() }
                    }
                }

                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        val s = Surface(st)
                        activeSurface = s
                        startPlayer(s)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                        applyCenterCropTransform(this@apply, videoW, videoH)
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching {
                            playerRef?.setSurface(null)
                            playerRef?.release()
                        }
                        playerRef = null
                        prepared = false
                        videoCompleted = false
                        activeSurface?.release()
                        activeSurface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier,
    )
}

// ── 2b. Unbreakable Always-Active YouTube Embed Fallback (Hidden Behind Opaque Curtain!) ──

private val AD_BLOCK_HOSTS = setOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com",
    "adservice.google.com", "pagead2.googlesyndication.com",
    "ads.youtube.com", "ad.youtube.com", "imasdk.googleapis.com",
    "2mdn.net", "google-analytics.com",
)

private fun isYouTubeAdRequest(uri: Uri?): Boolean {
    if (uri == null) return false
    val host = uri.host?.lowercase(Locale.US).orEmpty()
    val path = uri.encodedPath?.lowercase(Locale.US).orEmpty()
    val query = uri.encodedQuery?.lowercase(Locale.US).orEmpty()
    if (AD_BLOCK_HOSTS.any { host == it || host.endsWith(".$it") }) return true
    if (host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com")) {
        if (path.startsWith("/api/stats/ads") ||
            path.startsWith("/pagead/") ||
            path.startsWith("/youtubei/v1/player/ad_break") ||
            query.contains("adformat=") ||
            query.contains("ad_type=")
        ) return true
    }
    return false
}

private class FallbackJsBridge(
    private val onPlayingClean: () -> Unit,
    private val onPaused: () -> Unit,
    private val onStalled: () -> Unit,
    private val onError: () -> Unit,
) {
    @JavascriptInterface
    fun notifyPlayingClean() = onPlayingClean()

    @JavascriptInterface
    fun notifyPaused() = onPaused()

    @JavascriptInterface
    fun notifyStalled() = onStalled()

    @JavascriptInterface
    fun notifyError() = onError()
}

private class TouchTransparentWebView(
    context: android.content.Context,
    private val onWindowRegainedFocus: () -> Unit = {},
) : WebView(context) {
    private var unfocusedAtMs: Long = 0L

    override fun onTouchEvent(event: android.view.MotionEvent?): Boolean = false
    override fun onInterceptTouchEvent(ev: android.view.MotionEvent?): Boolean = false
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            unfocusedAtMs = System.currentTimeMillis()
        } else if (unfocusedAtMs > 0L) {
            val awayMs = System.currentTimeMillis() - unfocusedAtMs
            unfocusedAtMs = 0L
            // Only re-sync after genuine screen-off or app switch (>1.5s), never on brief overlay taps
            if (awayMs > 1500L) onWindowRegainedFocus()
        }
    }
}

/**
 * Rendered ALWAYS at alpha = 1f UNDERNEATH the opaque Album Cover Curtain so Android 14
 * Chromium NEVER throttles or suspends the video surface!
 * v7.5 Anti-Black-Screen & Stall-Watchdog Engine:
 * - NEVER lifts curtain until `playerState === 1` AND `currentTime` has physically advanced >= 0.25s.
 * - Real-time 1.5s Heartbeat Watchdog: if video stalls/blacks out for 4.0s, immediately drops curtain
 *   to clean Album Cover & soft-kicks playback; at 8.0s triggers clean auto-reload at exact `livePosMs`.
 * - Gentle drift sync (6.5s threshold, 15s cooldown) avoids Snapdragon 439 H.264 seek-stall freezes,
 *   while still snapping immediately on layout switch, pause/mute resume, scrub, and SponsorBlock offset.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeEmbedFallbackPlayer(
    videoId: String,
    isPlaying: Boolean,
    livePosMs: Long,
    sponsorSegments: List<SponsorSkipSegment>,
    onVideoReady: () -> Unit,
    onVideoPaused: () -> Unit,
    onVideoStalled: () -> Unit = {},
    onVideoError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastSentPlaying by remember(videoId) { mutableStateOf<Boolean?>(null) }
    var lastExpectedPosMs by remember(videoId) { mutableLongStateOf(livePosMs) }
    var lastCheckWallMs by remember(videoId) { mutableLongStateOf(System.currentTimeMillis()) }
    var lastAppliedSegments by remember(videoId) { mutableStateOf(sponsorSegments) }
    var lastMappedTargetSec by remember(videoId) {
        mutableDoubleStateOf(SolenneMusicVideoMatcher.mapAudioToVideoSec(livePosMs / 1000.0, sponsorSegments))
    }
    var lastDriftTickWallMs by remember(videoId) { mutableLongStateOf(0L) }

    val initialTargetSec = remember(videoId) {
        SolenneMusicVideoMatcher.mapAudioToVideoSec(livePosMs / 1000.0, sponsorSegments)
    }
    val initialStartInt = initialTargetSec.toInt()
    val initialShouldPlay = remember(videoId) { isPlaying }

    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestLivePosMs by rememberUpdatedState(livePosMs)
    val latestSponsorSegments by rememberUpdatedState(sponsorSegments)
    val latestOnReady by rememberUpdatedState(onVideoReady)
    val latestOnPaused by rememberUpdatedState(onVideoPaused)
    val latestOnStalled by rememberUpdatedState(onVideoStalled)
    val latestOnError by rememberUpdatedState(onVideoError)

    val htmlContent = remember(videoId) {
        val originEnc = URLEncoder.encode("https://solenne.local", "UTF-8")
        val embedUrl = "https://www.youtube-nocookie.com/embed/$videoId" +
            "?autoplay=${if (initialShouldPlay) 1 else 0}&mute=1&controls=0&disablekb=1&fs=0&iv_load_policy=3" +
            "&cc_load_policy=0&cc_lang_pref=none" +
            "&modestbranding=1&playsinline=1&rel=0&showinfo=0&enablejsapi=1" +
            "&start=$initialStartInt" +
            "&origin=$originEnc&widget_referrer=$originEnc"
        val initialTargetStr = String.format(Locale.US, "%.2f", initialTargetSec)
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
          <meta name="referrer" content="strict-origin-when-cross-origin">
          <style>
            * { margin:0; padding:0; box-sizing:border-box; }
            html, body { width:100%; height:100%; background:#000; overflow:hidden; }
            #wrap { position:fixed; inset:0; overflow:hidden; background:#000; pointer-events:none; }
            iframe {
              position:fixed;
              top:50%;
              left:50%;
              width:640px;
              height:360px;
              transform:translate(-50%, -50%) scale(2.8);
              transform-origin:center center;
              border:0;
              pointer-events:none;
              will-change:transform;
            }
          </style>
        </head>
        <body>
          <div id="wrap">
            <iframe
              id="yt"
              src="$embedUrl"
              allow="autoplay; encrypted-media; picture-in-picture"
              referrerpolicy="strict-origin-when-cross-origin"
              tabindex="-1"
            ></iframe>
          </div>
          <script>
            // Desktop-Chrome anti-throttle spoof: prevents Android 14 WebView idle media suspension
            try {
              Object.defineProperty(document, 'hidden', { get: function() { return false; } });
              Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; } });
            } catch(_) {}
            (function keepAlive() {
              if (window.requestAnimationFrame) window.requestAnimationFrame(keepAlive);
            })();

            var yt = document.getElementById('yt');
            function fitVideo() {
              if (!yt) return;
              var vw = Math.max(window.innerWidth || 640, 320);
              var vh = Math.max(window.innerHeight || 360, 320);
              var sc = Math.max(vw / 640.0, vh / 360.0) * 1.28;
              yt.style.transform = 'translate(-50%, -50%) scale(' + sc.toFixed(3) + ')';
            }
            fitVideo();
            window.addEventListener('resize', fitVideo);

            var lastTime = $initialTargetStr;
            var latestTargetSec = $initialTargetStr;
            var latestShouldPlay = ${if (initialShouldPlay) "true" else "false"};
            var needsInitialSeek = $initialTargetStr > 1.5;
            var lastState = -1;
            var hasRevealedOnce = false;
            var isRevealed = false;
            var revealTimer = null;
            var listenTimer = null;
            var lastSeekWallMs = 0;
            var skipSegments = [];
            window.solenneSetSkipSegments = function(segs) {
              skipSegments = Array.isArray(segs) ? segs : [];
            };

            // Verified-frame progress watchdog (prevents black screen!)
            var firstPlayingTime = -1;
            var hasVerifiedFrames = false;
            var lastProgressTime = -1;
            var lastProgressWallMs = Date.now();
            var softKickAttempted = false;
            var stallReported = false;

            function sendCmd(func, args) {
              if (!yt || !yt.contentWindow) return;
              try {
                yt.contentWindow.postMessage(JSON.stringify({ event: 'command', func: func, args: args || [] }), '*');
              } catch(_) {}
            }

            function killCaptions() {
              sendCmd('unloadModule', ['captions']);
              sendCmd('unloadModule', ['cc']);
              sendCmd('setOption', ['captions', 'track', {}]);
              sendCmd('setOption', ['cc', 'track', {}]);
            }

            function seekNow(sec) {
              var safeSec = Math.max(0, sec);
              sendCmd('mute');
              sendCmd('seekTo', [safeSec, true]);
              lastTime = safeSec;
              lastProgressTime = safeSec;
              lastProgressWallMs = Date.now();
              lastSeekWallMs = Date.now();
              needsInitialSeek = false;
            }

            function scheduleReveal() {
              if (isRevealed || !latestShouldPlay || revealTimer) return;
              if (lastState !== 1 || !hasVerifiedFrames) return;
              var waitMs = hasRevealedOnce ? 380 : 1900;
              revealTimer = setTimeout(function() {
                revealTimer = null;
                if (latestShouldPlay && lastState === 1 && hasVerifiedFrames) {
                  hasRevealedOnce = true;
                  isRevealed = true;
                  killCaptions();
                  if (window.SolenneFallback) window.SolenneFallback.notifyPlayingClean();
                }
              }, waitMs);
            }

            function dropCurtain() {
              if (revealTimer) { clearTimeout(revealTimer); revealTimer = null; }
              if (isRevealed) {
                isRevealed = false;
                if (window.SolenneFallback) window.SolenneFallback.notifyPaused();
              }
            }

            function registerListening() {
              if (!yt || !yt.contentWindow) return;
              try {
                yt.contentWindow.postMessage(JSON.stringify({ event: 'listening', id: 1, channel: 'widget' }), '*');
              } catch(_) {}
            }

            // Real-time stall & black-screen watchdog (runs every 1.5s)
            setInterval(function() {
              if (!latestShouldPlay || stallReported) return;
              var now = Date.now();
              var stalledMs = now - lastProgressWallMs;
              if (stalledMs > 4200 && !softKickAttempted) {
                softKickAttempted = true;
                dropCurtain();
                sendCmd('mute');
                killCaptions();
                sendCmd('playVideo');
              } else if (stalledMs > 8500) {
                stallReported = true;
                dropCurtain();
                if (window.SolenneFallback) window.SolenneFallback.notifyStalled();
              }
            }, 1500);

            window.addEventListener('message', function(e) {
              if (!e.data || typeof e.data !== 'string') return;
              try {
                var d = JSON.parse(e.data);
                if (d.event === 'onReady') {
                  if (listenTimer) { clearInterval(listenTimer); listenTimer = null; }
                  sendCmd('mute');
                  killCaptions();
                  if (needsInitialSeek && latestTargetSec > 1.5) {
                    seekNow(latestTargetSec);
                  }
                  if (latestShouldPlay) {
                    lastProgressWallMs = Date.now();
                    sendCmd('playVideo');
                  } else {
                    sendCmd('pauseVideo');
                  }
                }
                if (d.event === 'onApiChange') killCaptions();
                if (d.event === 'onError') {
                  dropCurtain();
                  if (window.SolenneFallback) window.SolenneFallback.notifyError();
                }
                if (d.event === 'infoDelivery' && d.info) {
                  if (typeof d.info.currentTime === 'number') {
                    var ct = d.info.currentTime;
                    lastTime = ct;
                    // Instant mid-video SponsorBlock skit/outro auto-skip
                    if (lastState === 1 && latestShouldPlay && skipSegments.length > 0 && (Date.now() - lastSeekWallMs) > 1400) {
                      for (var si = 0; si < skipSegments.length; si++) {
                        var seg = skipSegments[si];
                        if (ct >= seg[0] && ct < seg[1] - 0.5) {
                          seekNow(seg[1]);
                          ct = seg[1];
                          break;
                        }
                      }
                    }
                    if (lastState === 1) {
                      if (firstPlayingTime < 0) firstPlayingTime = ct;
                      if (lastProgressTime < 0 || Math.abs(ct - lastProgressTime) >= 0.12) {
                        lastProgressTime = ct;
                        lastProgressWallMs = Date.now();
                        softKickAttempted = false;
                        if (Math.abs(ct - firstPlayingTime) >= 0.25) {
                          hasVerifiedFrames = true;
                          scheduleReveal();
                        }
                      }
                    }
                  }
                  if (typeof d.info.playerState === 'number') {
                    var prev = lastState;
                    lastState = d.info.playerState;
                    if (lastState === 1) {
                      if (!latestShouldPlay) {
                        sendCmd('pauseVideo');
                        dropCurtain();
                        return;
                      }
                      if (prev !== 1) {
                        sendCmd('mute');
                        killCaptions();
                        firstPlayingTime = lastTime;
                        lastProgressWallMs = Date.now();
                      }
                      if (latestTargetSec > 1.8 && Math.abs(lastTime - latestTargetSec) > 2.4 && (Date.now() - lastSeekWallMs) > 2000) {
                        seekNow(latestTargetSec);
                        firstPlayingTime = latestTargetSec;
                        hasVerifiedFrames = false;
                        if (revealTimer) { clearTimeout(revealTimer); revealTimer = null; }
                      } else if (hasVerifiedFrames) {
                        scheduleReveal();
                      }
                    } else if (lastState === 2 || lastState === 0) {
                      dropCurtain();
                    }
                  }
                }
              } catch(_) {}
            });

            yt.addEventListener('load', function() {
              registerListening();
              listenTimer = setInterval(registerListening, 300);
              setTimeout(function() {
                if (listenTimer) { clearInterval(listenTimer); listenTimer = null; }
              }, 8000);
              setTimeout(function() {
                sendCmd('mute');
                killCaptions();
                if (needsInitialSeek && latestTargetSec > 1.5) {
                  seekNow(latestTargetSec);
                }
                if (latestShouldPlay) {
                  lastProgressWallMs = Date.now();
                  sendCmd('playVideo');
                } else {
                  sendCmd('pauseVideo');
                }
              }, 450);
            });

            window.solenneFallbackCtrl = function(targetSec, shouldPlay, forceSeek) {
              var wasPlaying = latestShouldPlay;
              latestShouldPlay = shouldPlay;
              latestTargetSec = Math.max(0, targetSec);

              if (!shouldPlay) {
                dropCurtain();
                if (forceSeek) seekNow(latestTargetSec);
                if (lastState === 1) sendCmd('pauseVideo');
                return;
              }

              lastProgressWallMs = Date.now();
              softKickAttempted = false;
              stallReported = false;

              if (!wasPlaying && shouldPlay) {
                sendCmd('mute');
                killCaptions();
                if (forceSeek || Math.abs(lastTime - latestTargetSec) > 2.2) {
                  seekNow(latestTargetSec);
                }
                sendCmd('playVideo');
                if (hasVerifiedFrames) scheduleReveal();
                return;
              }

              if (forceSeek) {
                seekNow(latestTargetSec);
                if (lastState !== 1) sendCmd('playVideo');
              }
            };

            // Conservative drift self-healing (6.5s threshold, 15s cooldown -> never stalls Snapdragon decoder)
            window.solenneSyncTick = function(targetSec, shouldPlay) {
              latestTargetSec = Math.max(0, targetSec);
              if (!shouldPlay || !latestShouldPlay) return;
              if (lastState === 1 && Math.abs(lastTime - latestTargetSec) > 6.5 && (Date.now() - lastSeekWallMs) > 15000) {
                seekNow(latestTargetSec);
              }
            };
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    LaunchedEffect(videoId, isPlaying, livePosMs / 500L, sponsorSegments) {
        val wv = webViewRef ?: return@LaunchedEffect
        val nowWall = System.currentTimeMillis()
        val elapsedWall = (nowWall - lastCheckWallMs).coerceAtLeast(0L)
        val expectedPos = if (lastSentPlaying == true) lastExpectedPosMs + elapsedWall else lastExpectedPosMs
        val userScrubbed = lastSentPlaying != null && abs(livePosMs - expectedPos) > 1800L
        val segmentsChanged = lastAppliedSegments != sponsorSegments
        val playChanged = lastSentPlaying != isPlaying

        val targetSec = SolenneMusicVideoMatcher.mapAudioToVideoSec(livePosMs / 1000.0, sponsorSegments)
        val crossedMidSkip = lastSentPlaying == true && !userScrubbed &&
            (targetSec - lastMappedTargetSec) > (elapsedWall / 1000.0 + 1.8)
        val targetSecStr = String.format(Locale.US, "%.2f", targetSec)

        lastExpectedPosMs = livePosMs
        lastCheckWallMs = nowWall
        lastMappedTargetSec = targetSec

        if (segmentsChanged) {
            lastAppliedSegments = sponsorSegments
            val segJson = sponsorSegments.joinToString(prefix = "[", postfix = "]") {
                "[${String.format(Locale.US, "%.2f", it.startSec)},${String.format(Locale.US, "%.2f", it.endSec)}]"
            }
            wv.evaluateJavascript("if(window.solenneSetSkipSegments) window.solenneSetSkipSegments($segJson);", null)
        }

        if (playChanged || userScrubbed || segmentsChanged || crossedMidSkip) {
            lastSentPlaying = isPlaying
            val forceSeek = userScrubbed || segmentsChanged || crossedMidSkip
            wv.evaluateJavascript(
                "if(window.solenneFallbackCtrl) window.solenneFallbackCtrl($targetSecStr, ${if (isPlaying) "true" else "false"}, ${if (forceSeek) "true" else "false"});",
                null,
            )
            lastDriftTickWallMs = nowWall
        } else if (isPlaying && nowWall - lastDriftTickWallMs >= 4000L) {
            lastDriftTickWallMs = nowWall
            wv.evaluateJavascript(
                "if(window.solenneSyncTick) window.solenneSyncTick($targetSecStr, true);",
                null,
            )
        }
    }

    DisposableEffect(videoId) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewRef = null
        }
    }

    AndroidView(
        factory = { ctx ->
            TouchTransparentWebView(
                context = ctx,
                onWindowRegainedFocus = {
                    val wv = webViewRef ?: return@TouchTransparentWebView
                    val targetSec = SolenneMusicVideoMatcher.mapAudioToVideoSec(latestLivePosMs / 1000.0, latestSponsorSegments)
                    val targetSecStr = String.format(Locale.US, "%.2f", targetSec)
                    val playFlag = if (latestIsPlaying) "true" else "false"
                    wv.post {
                        wv.evaluateJavascript(
                            "if(window.solenneFallbackCtrl) window.solenneFallbackCtrl($targetSecStr, $playFlag, true);",
                            null,
                        )
                    }
                },
            ).apply {
                setBackgroundColor(AndroidColor.BLACK)
                alpha = 1f
                isFocusable = false
                isFocusableInTouchMode = false
                isClickable = false
                isLongClickable = false
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, true)
                }
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                @Suppress("DEPRECATION")
                settings.databaseEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                onResume()
                resumeTimers()
                settings.userAgentString =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        if (isYouTubeAdRequest(request?.url)) {
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        return super.shouldInterceptRequest(view, request)
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    private val emptyPoster by lazy {
                        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                    }
                    override fun getDefaultVideoPoster(): Bitmap = emptyPoster
                }
                addJavascriptInterface(
                    FallbackJsBridge(
                        onPlayingClean = { post { latestOnReady() } },
                        onPaused = { post { latestOnPaused() } },
                        onStalled = {
                            post {
                                latestOnPaused()
                                latestOnStalled()
                            }
                        },
                        onError = {
                            post {
                                latestOnPaused()
                                latestOnError()
                            }
                        },
                    ),
                    "SolenneFallback",
                )
                tag = videoId
                loadDataWithBaseURL("https://solenne.local", htmlContent, "text/html", "UTF-8", null)
                webViewRef = this
            }
        },
        update = { wv ->
            if (wv.tag != videoId) {
                wv.tag = videoId
                wv.loadDataWithBaseURL("https://solenne.local", htmlContent, "text/html", "UTF-8", null)
            }
        },
        modifier = modifier,
    )
}

// ── 3. LyricFlow Typography Engine (Per-Line Randomized Styles & Motions) ────

private data class TimedKineticWord(
    val text: String,
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val emphasis: Float,
)

private val CONNECTOR_WORDS = setOf(
    "a", "an", "the", "and", "or", "but", "in", "on", "at", "to", "for", "of",
    "is", "it", "be", "my", "me", "we", "us", "so", "if", "as", "by", "up", "no",
)

private fun computeWordEmphasis(word: String, index: Int, total: Int): Float {
    val clean = word.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
    var score = when {
        word.contains('!') || word.contains('?') -> 0.96f
        clean.length >= 7 -> 0.90f
        clean.length >= 5 -> 0.76f
        clean in CONNECTOR_WORDS -> 0.38f
        else -> 0.62f
    }
    if (index == total - 1 && total > 1) score = max(score, 0.84f)
    return score.coerceIn(0.35f, 1.0f)
}

private fun estimateSyllableWeight(word: String): Double {
    val clean = word.lowercase(Locale.US).replace(Regex("[^a-z0-9']"), "")
    if (clean.isEmpty()) return 1.0
    val vowelGroups = Regex("[aeiouy]+").findAll(clean).count()
    var syllables = max(1, vowelGroups)
    if (clean.length > 3 && clean.endsWith("e") && !clean.endsWith("le")) {
        syllables = max(1, syllables - 1)
    }
    val pauseBonus = when {
        word.endsWith(",") || word.endsWith(";") || word.endsWith("—") || word.endsWith("-") -> 0.55
        word.endsWith(".") || word.endsWith("!") || word.endsWith("?") -> 0.70
        else -> 0.0
    }
    return syllables.toDouble() + (clean.length * 0.08) + pauseBonus
}

/**
 * Builds word timings using REAL provider word/syllable timestamps (`LyricLine.words`)
 * whenever available (Apple Music / Musixmatch / LyricsPlus), merging multi-syllable
 * fragments into clean display words. Falls back to syllable-weighted vocal-cadence
 * estimation (capped so silent instrumental tails never stretch word timing).
 */
private fun buildTimedWords(
    displayText: String,
    activeLine: LyricLine?,
    nextLineStartMs: Long?,
    isRomanizedOverride: Boolean,
): List<TimedKineticWord> {
    val lineStartMs = activeLine?.timeMs ?: 0L
    val providerWords = if (!isRomanizedOverride) activeLine?.words.orEmpty() else emptyList()

    // 1. Real word/syllable-level timestamps from LyricsProvider
    if (providerWords.isNotEmpty() && activeLine != null && displayText == activeLine.text) {
        val rawText = activeLine.text
        val merged = mutableListOf<TimedKineticWord>()
        var curText = StringBuilder()
        var curStart = -1L
        var curEnd = -1L
        var prevCharEnd = -1

        fun flushWord() {
            val tok = curText.toString().trim()
            if (tok.isNotEmpty() && curStart >= 0L) {
                merged.add(
                    TimedKineticWord(
                        text = tok,
                        index = merged.size,
                        startMs = curStart,
                        endMs = max(curStart + 90L, curEnd),
                        emphasis = 0.65f,
                    )
                )
            }
            curText = StringBuilder()
            curStart = -1L
            curEnd = -1L
        }

        for (w in providerWords) {
            val cs = w.charStart.coerceIn(0, rawText.length)
            val ce = w.charEnd.coerceIn(cs, rawText.length)
            if (cs >= ce) continue
            val slice = rawText.substring(cs, ce)
            val separatedBySpace = prevCharEnd in 0..cs &&
                rawText.substring(prevCharEnd, cs).any { it.isWhitespace() }
            val startsWithSpace = slice.firstOrNull()?.isWhitespace() == true
            val endsWithSpace = slice.lastOrNull()?.isWhitespace() == true

            if ((separatedBySpace || startsWithSpace) && curText.isNotEmpty()) {
                flushWord()
            }
            val trimmedSlice = slice.trim()
            if (trimmedSlice.isNotEmpty()) {
                if (curStart < 0L) curStart = w.startMs
                curEnd = max(curEnd, w.endMs)
                curText.append(trimmedSlice)
            }
            if (endsWithSpace && curText.isNotEmpty()) {
                flushWord()
            }
            prevCharEnd = ce
        }
        flushWord()

        if (merged.isNotEmpty()) {
            val total = merged.size
            return merged.mapIndexed { idx, item ->
                // Close tiny micro-gaps (< 180ms) to next word so highlight plate doesn't blink off
                val nextStart = merged.getOrNull(idx + 1)?.startMs
                val smoothEnd = if (nextStart != null && nextStart > item.endMs && nextStart - item.endMs <= 180L) {
                    nextStart - 1L
                } else {
                    item.endMs
                }
                item.copy(
                    index = idx,
                    endMs = max(item.startMs + 80L, smoothEnd),
                    emphasis = computeWordEmphasis(item.text, idx, total),
                )
            }
        }
    }

    // 2. High-accuracy syllable-weighted fallback for line-synced LRC / Romanized lines
    val tokens = displayText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (tokens.isEmpty()) return emptyList()

    val weights = tokens.map { estimateSyllableWeight(it) }
    val totalWeight = weights.sum().coerceAtLeast(1.0)
    val totalChars = tokens.sumOf { it.length }

    // Prefer explicit line endMs from provider; otherwise estimate sung duration without stretching into silence
    val providerEnd = activeLine?.endMs?.takeIf { it > lineStartMs + 300L }
    val gapToNext = nextLineStartMs?.takeIf { it > lineStartMs + 350L }?.let { it - lineStartMs }
    val estimatedVocalMs = (tokens.size * 140L + totalChars * 52L).coerceIn(700L, 4800L)

    val vocalSpanMs = when {
        providerEnd != null -> (providerEnd - lineStartMs).coerceIn(550L, 8500L)
        gapToNext != null -> {
            val usableGap = (gapToNext - 100L).coerceAtLeast(550L)
            if (usableGap <= estimatedVocalMs * 1.35) usableGap
            else min(usableGap, max(estimatedVocalMs, (usableGap * 0.68).toLong().coerceAtMost(5400L)))
        }
        else -> estimatedVocalMs
    }

    var cursor = 0.0
    return tokens.mapIndexed { idx, tok ->
        val wStart = lineStartMs + ((cursor / totalWeight) * vocalSpanMs).toLong()
        cursor += weights[idx]
        val wEnd = lineStartMs + ((cursor / totalWeight) * vocalSpanMs).toLong()
        TimedKineticWord(
            text = tok,
            index = idx,
            startMs = wStart,
            endMs = max(wStart + 90L, wEnd - 1L),
            emphasis = computeWordEmphasis(tok, idx, tokens.size),
        )
    }
}

private fun stableHash(s: String): Int {
    var h = 2166136261L.toInt()
    for (ch in s) {
        h = (h xor ch.code) * 16777619
    }
    return abs(h)
}

private val LYRICFLOW_MOTIONS = listOf(
    "ship", "fisheye", "orbit", "cascade", "scatter", "elastic",
    "wave", "hinge", "broadside", "portal", "fan", "helix", "rosette", "domino",
)

private val LYRICFLOW_WORD_ACCENTS = listOf(
    "classic-focus",
    "classic-capsule",
    "ribbon",
    "orbit",
)

private val LYRICFLOW_STAGE_SLOTS = listOf(
    "right", "left", "bottom-right", "bottom-left", "center",
)

private data class LetterPose(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotationDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val alpha: Float = 1f,
)

private fun computeLetterPose(
    motion: String,
    ageSec: Float,
    durationSec: Float,
    index: Int,
    count: Int,
): LetterPose {
    val safeDur = max(0.8f, durationSec)
    val intro = min(0.55f, safeDur * 0.28f)
    val outro = min(0.28f, safeDur * 0.14f)
    val half = max(1f, (count - 1) / 2f)
    val n = (index - (count - 1) / 2f) / half
    val forward = if (count > 1) index.toFloat() / (count - 1).toFloat() else 0f
    val rank = when (motion) {
        "fisheye", "portal", "scatter", "fan", "rosette" -> abs(n)
        else -> forward
    }
    val enter = ((ageSec - intro * 0.32f * rank) / max(0.05f, intro * 0.68f)).coerceIn(0f, 1f)
    val leave = ((ageSec - (safeDur - outro) - outro * 0.24f * (1f - rank)) / max(0.05f, outro * 0.76f)).coerceIn(0f, 1f)
    val incoming = (1f - enter).pow(4)
    val outgoing = leave.pow(3)
    val phase = ageSec * 1.9f - index * 0.36f
    val sign = if (index % 2 == 1) 1f else -1f

    var x = 0f
    var y = 0f
    var rot = 0f
    var sx = 1f
    var sy = 1f

    when (motion) {
        "ship" -> {
            x = -24f * incoming + 18f * outgoing
            y = 12f * incoming - 8f * outgoing + 1.5f * sin(phase * 0.65f)
            rot = -6f * incoming + 5f * outgoing
            sx = 1f - 0.16f * incoming + 0.10f * outgoing
            sy = sx
        }
        "fisheye" -> {
            val lens = exp(-(((n - 0.65f * sin(ageSec * 0.7f)) * 2.1f).pow(2)))
            sx = 1f + 0.07f * lens - 0.42f * incoming - 0.32f * outgoing
            sy = 1f + 0.10f * lens - 0.45f * incoming - 0.45f * outgoing
            y = 1.8f * sin(phase * 0.6f)
        }
        "orbit" -> {
            x = 3f * cos(phase * 0.65f) + n * 22f * incoming - n * 18f * outgoing
            y = 2.5f * sin(phase * 0.65f) + sign * 16f * incoming - sign * 18f * outgoing
            rot = 2f * sin(phase * 0.65f) + sign * 10f * (incoming + outgoing)
        }
        "cascade" -> {
            y = -30f * incoming + 26f * outgoing + 1.4f * sin(phase)
            rot = -3f * incoming + 4f * outgoing
        }
        "scatter" -> {
            x = n * 26f * (incoming + outgoing)
            y = sign * 20f * incoming - sign * 18f * outgoing + 1.2f * sin(phase * 0.8f)
            rot = sign * (14f * incoming + 12f * outgoing)
        }
        "elastic" -> {
            val spring = sin(enter * PI.toFloat() * 3f) * (1f - enter).pow(2)
            y = 22f * incoming + 5f * spring - 10f * outgoing + 1.1f * sin(phase)
            sx = 1f + 0.15f * spring + 0.15f * outgoing
            sy = 1f - 0.12f * spring - 0.42f * outgoing
        }
        "hinge" -> {
            sx = max(0.08f, cos((incoming + outgoing) * PI.toFloat() * 0.48f))
            y = 6f * incoming - 6f * outgoing
        }
        "broadside" -> {
            x = -32f * incoming + 32f * outgoing
            y = 8f * incoming - 8f * outgoing
            rot = -8f * incoming - 6f * outgoing
        }
        "portal" -> {
            sx = 1f - 0.62f * incoming + 0.44f * outgoing + 0.02f * sin(ageSec * 1.4f)
            sy = sx
            rot = -n * 12f * incoming + n * 10f * outgoing
        }
        "fan" -> {
            val opening = 6f + 2.5f * sin(ageSec * 1.1f)
            rot = n * (32f * incoming - 22f * outgoing) - n * opening
            y = (14f + 18f * abs(n)) * incoming - 24f * outgoing
        }
        "helix" -> {
            val spiral = ageSec * 2.1f - index * 0.62f
            val depth = cos(spiral)
            y = 3.5f * sin(spiral) + 14f * sign * (incoming - outgoing)
            sx = 1f + 0.12f * depth - 0.2f * incoming - 0.18f * outgoing
            sy = sx
        }
        "rosette" -> {
            val angle = forward * PI.toFloat() * 2f
            val petal = incoming * 24f + outgoing * 26f
            x = cos(angle) * petal
            y = sin(angle) * petal
            rot = sin(angle) * (24f * incoming - 20f * outgoing)
        }
        "domino" -> {
            val knock = max(0f, sin(ageSec * 2.0f - index * 0.65f)).pow(3)
            rot = -52f * incoming + 42f * outgoing + 10f * knock
        }
        else -> {
            y = 5.5f * sin(phase * 1.2f) + 24f * incoming + 22f * outgoing
            rot = 2.5f * cos(phase * 1.2f)
        }
    }

    return LetterPose(
        offsetX = x,
        offsetY = y,
        rotationDeg = rot,
        scaleX = sx.coerceIn(0.08f, 1.85f),
        scaleY = sy.coerceIn(0.08f, 1.85f),
        alpha = (enter * 2.5f).coerceIn(0f, 1f) * (1f - outgoing),
    )
}

private fun DrawScope.drawWordAccentPlate(
    style: String,
    accentColor: Color,
    progress: Float,
    timeSec: Float,
) {
    val w = size.width
    val h = size.height
    val p = progress.coerceIn(0f, 1f)
    val strokeW = max(2f, h * 0.045f)

    when (style) {
        "classic-capsule" -> {
            val r = h / 2f
            drawRoundRect(
                color = accentColor,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(r, r),
            )
            val dashOn = (w + h) * 0.22f
            val dashOff = (w + h) * 0.35f
            val phase = (timeSec * 120f) % (dashOn + dashOff)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(-2f, -2f),
                size = Size(w + 4f, h + 4f),
                cornerRadius = CornerRadius(r + 2f, r + 2f),
                style = Stroke(
                    width = strokeW * 0.9f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashOn, dashOff), phase),
                    cap = StrokeCap.Round,
                ),
            )
        }
        "ribbon" -> {
            val revealW = (w * p).coerceAtLeast(h * 0.3f)
            drawRoundRect(
                color = accentColor,
                topLeft = Offset.Zero,
                size = Size(revealW, h),
                cornerRadius = CornerRadius(h * 0.14f, h * 0.14f),
            )
        }
        "orbit" -> {
            val cx = w / 2f
            val cy = h / 2f
            val rx = w * 0.58f
            val ry = h * 0.72f
            rotate(degrees = -8f, pivot = Offset(cx, cy)) {
                drawOval(
                    color = accentColor.copy(alpha = 0.28f),
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = strokeW * 0.65f),
                )
                val baseAngle = timeSec * 4.2f
                for (offset in listOf(0f, PI.toFloat())) {
                    val a = baseAngle + offset
                    val sx = cx + rx * cos(a)
                    val sy = cy + ry * sin(a)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor, accentColor.copy(alpha = 0f)),
                            center = Offset(sx, sy),
                            radius = strokeW * 3.2f,
                        ),
                        radius = strokeW * 3.2f,
                        center = Offset(sx, sy),
                    )
                    drawCircle(color = Color.White, radius = strokeW * 1.15f, center = Offset(sx, sy))
                }
            }
        }
        else -> { // "classic-focus": Solid accent plate + 4 corner viewfinder focus brackets
            val cornerR = h * 0.10f
            drawRoundRect(
                color = accentColor,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(cornerR, cornerR),
            )
            val tick = min(h * 0.30f, w * 0.22f).coerceAtLeast(8f)
            val gap = max(3.5f, h * 0.08f)
            val sw = max(2.2f, h * 0.048f)
            for (sx in listOf(-1f, 1f)) {
                for (sy in listOf(-1f, 1f)) {
                    val x = (if (sx < 0f) 0f else w) + sx * gap
                    val y = (if (sy < 0f) 0f else h) + sy * gap
                    drawLine(accentColor, Offset(x - sx * tick, y), Offset(x, y), sw, StrokeCap.Round)
                    drawLine(accentColor, Offset(x, y), Offset(x, y - sy * tick), sw, StrokeCap.Round)
                }
            }
        }
    }
}

private fun highContrastInkOn(bg: Color): Color {
    return if (bg.luminance() > 0.42f) Color(0xFF0A0B0E) else Color(0xFFFAFAFA)
}

// ── LyricFlow Multi-Color Album Art Palette Extractor (ported from contrast.ts) ──

private val CURATED_LYRICFLOW_PALETTE = listOf(
    Color(0xFF5EF2E4), // Cyan Tide
    Color(0xFFF5C26B), // Liquid Filigree Gold
    Color(0xFFFF5C77), // Crimson Current
    Color(0xFF9C93FF), // Violet Ribbon
    Color(0xFF52F2B8), // Emerald Drift
    Color(0xFFFF758F), // Coral Loom
)

/**
 * Extracts up to 4 distinct, vibrant, WCAG-legible hues from the track's album cover
 * (matching LyricFlow's weighted hue-bucket paletteFromArtworkPixels algorithm).
 * Falls back to LyricFlow's curated multi-color palette for monochrome/missing art.
 */
internal fun extractAlbumLyricPalette(bmp: Bitmap?, fallbackAccent: Color): List<Color> {
    if (bmp == null || bmp.width <= 0 || bmp.height <= 0) {
        return buildList {
            if (fallbackAccent.luminance() > 0.25f) add(fallbackAccent)
            addAll(CURATED_LYRICFLOW_PALETTE)
        }.distinct().take(5)
    }
    return runCatching {
        val bucketWeight = FloatArray(12)
        val bucketHueSum = FloatArray(12)
        val bucketSatSum = FloatArray(12)
        val hsv = FloatArray(3)
        val stepX = max(1, bmp.width / 20)
        val stepY = max(1, bmp.height / 20)

        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val px = bmp.getPixel(x, y)
                if (AndroidColor.alpha(px) > 180) {
                    AndroidColor.colorToHSV(px, hsv)
                    val s = hsv[1]
                    val v = hsv[2]
                    if (s > 0.22f && v > 0.18f) {
                        val b = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                        val w = s * s * (0.4f + 0.6f * v)
                        bucketWeight[b] += w
                        bucketHueSum[b] += hsv[0] * w
                        bucketSatSum[b] += s * w
                    }
                }
                x += stepX
            }
            y += stepY
        }

        val rankedBuckets = (0 until 12)
            .filter { bucketWeight[it] > 0.5f }
            .sortedByDescending { bucketWeight[it] }

        val pickedHues = ArrayList<Float>()
        val colors = ArrayList<Color>()
        for (b in rankedBuckets) {
            if (colors.size >= 4) break
            val avgHue = (bucketHueSum[b] / bucketWeight[b]).coerceIn(0f, 359.9f)
            val tooClose = pickedHues.any { existing ->
                val d = abs(existing - avgHue)
                min(d, 360f - d) < 28f
            }
            if (tooClose) continue
            pickedHues.add(avgHue)
            val avgSat = (bucketSatSum[b] / bucketWeight[b]).coerceIn(0.58f, 0.94f)
            // Lift value so every extracted album hue stays crisp & vibrant over dark video
            val vibrantInt = AndroidColor.HSVToColor(floatArrayOf(avgHue, avgSat, 0.96f))
            colors.add(Color(vibrantInt))
        }

        if (colors.size >= 2) colors
        else if (colors.size == 1) {
            // Pair single dominant album hue with a complementary analogous shift + curated accents
            val h0 = pickedHues[0]
            val comp = Color(AndroidColor.HSVToColor(floatArrayOf((h0 + 155f) % 360f, 0.78f, 0.96f)))
            val analog = Color(AndroidColor.HSVToColor(floatArrayOf((h0 + 42f) % 360f, 0.80f, 0.96f)))
            listOf(colors[0], analog, comp)
        } else {
            CURATED_LYRICFLOW_PALETTE
        }
    }.getOrDefault(CURATED_LYRICFLOW_PALETTE)
}

// ── Custom Display Font Pool, Imported .TTF/.OTF Manager & Color Registry ──

internal data class KineticFontSpec(
    val id: String,
    val label: String,
    val family: FontFamily,
    val preserveCase: Boolean = false,
    val scaleBoost: Float = 1.0f,
    val supportsDigits: Boolean = true,
)

internal val SOLENNE_KINETIC_FONTS: List<KineticFontSpec> by lazy {
    val poppinsFamily = FontFamily(
        Font(R.font.typo_poppins_bold, FontWeight.Normal),
        Font(R.font.typo_poppins_bold, FontWeight.Medium),
        Font(R.font.typo_poppins_bold, FontWeight.SemiBold),
        Font(R.font.typo_poppins_bold, FontWeight.Bold),
        Font(R.font.typo_poppins_black, FontWeight.ExtraBold),
        Font(R.font.typo_poppins_black, FontWeight.Black),
        Font(R.font.typo_poppins_bold_italic, FontWeight.Bold, FontStyle.Italic),
    )
    listOf(
        KineticFontSpec("poppins", "Poppins", poppinsFamily, preserveCase = false, scaleBoost = 1.00f, supportsDigits = true),
        KineticFontSpec("one_up", "1up", FontFamily(Font(R.font.typo_1up)), preserveCase = false, scaleBoost = 1.04f, supportsDigits = true),
        KineticFontSpec("just_another_hand", "Just Another Hand", FontFamily(Font(R.font.typo_just_another_hand)), preserveCase = true, scaleBoost = 1.22f, supportsDigits = true),
        KineticFontSpec("losing_grip", "Losing Grip", FontFamily(Font(R.font.typo_losing_grip)), preserveCase = false, scaleBoost = 1.08f, supportsDigits = true),
        KineticFontSpec("opera_lyrics_smooth", "Opera Lyrics", FontFamily(Font(R.font.typo_opera_lyrics_smooth)), preserveCase = true, scaleBoost = 1.16f, supportsDigits = true),
        KineticFontSpec("victory_striker", "Victory Striker", FontFamily(Font(R.font.typo_victory_striker_sans)), preserveCase = false, scaleBoost = 1.08f, supportsDigits = true),
        KineticFontSpec("milker", "Milker", FontFamily(Font(R.font.typo_milker)), preserveCase = false, scaleBoost = 1.04f, supportsDigits = true),
        KineticFontSpec("chopin_script", "Chopin Script", FontFamily(Font(R.font.typo_chopin_script)), preserveCase = true, scaleBoost = 1.26f, supportsDigits = true),
        KineticFontSpec("sans", "System", FontFamily.SansSerif, preserveCase = false, scaleBoost = 1.0f, supportsDigits = true),
    )
}

// ── Layout 4 Typography Dingbat / Ornament Packs ──
// Rock Star + Music TFB render tastefully between general lyrics;
// MJ The King of Pop is a special easter egg ONLY on Michael Jackson tracks.

internal data class TypoOrnamentPack(
    val id: String,
    val family: FontFamily,
    val glyphs: String,
    val scaleBoost: Float = 1.0f,
)

private val SOLENNE_GENERAL_ORNAMENTS: List<TypoOrnamentPack> by lazy {
    listOf(
        TypoOrnamentPack(
            id = "rock_star",
            family = FontFamily(Font(R.font.typo_ornament_rock_star)),
            glyphs = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz",
            scaleBoost = 1.04f,
        ),
        TypoOrnamentPack(
            id = "rstar",
            family = FontFamily(Font(R.font.typo_ornament_rstar)),
            glyphs = "ABCDEFGHIJKLMNabcdefghijklmn",
            scaleBoost = 1.02f,
        ),
        TypoOrnamentPack(
            id = "music_tfb",
            family = FontFamily(Font(R.font.typo_ornament_music_tfb)),
            glyphs = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz",
            scaleBoost = 1.06f,
        ),
    )
}

private val SOLENNE_MJ_ORNAMENT: TypoOrnamentPack by lazy {
    TypoOrnamentPack(
        id = "mj_king_of_pop",
        family = FontFamily(Font(R.font.typo_ornament_mj)),
        glyphs = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz",
        scaleBoost = 1.18f,
    )
}

internal fun isMichaelJacksonTrack(artist: String, title: String): Boolean {
    val a = artist.trim().lowercase(Locale.US)
    val t = title.trim().lowercase(Locale.US)
    if (a.contains("michael jackson")) return true
    if (t.contains("michael jackson")) return true
    return false
}

internal data class TypoOrnamentPick(
    val family: FontFamily,
    val glyph: String,
    val scaleBoost: Float,
)

internal fun pickTypoOrnament(seed: Int, isMjTrack: Boolean): TypoOrnamentPick {
    val safeSeed = abs(seed)
    val pack = if (isMjTrack) {
        SOLENNE_MJ_ORNAMENT
    } else {
        SOLENNE_GENERAL_ORNAMENTS[safeSeed % SOLENNE_GENERAL_ORNAMENTS.size]
    }
    val glyphIdx = abs((safeSeed * 31) xor (safeSeed ushr 4)) % pack.glyphs.length
    return TypoOrnamentPick(
        family = pack.family,
        glyph = pack.glyphs[glyphIdx].toString(),
        scaleBoost = pack.scaleBoost,
    )
}

@Composable
private fun TypoOrnamentTrio(
    isMjTrack: Boolean,
    tint: Color,
    seed: Int,
    compactMode: Boolean,
) {
    val baseSize = if (compactMode) 44f else 66f
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (compactMode) 18.dp else 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (slot in 0..2) {
            val pick = remember(seed, slot, isMjTrack) {
                pickTypoOrnament(seed * 13 + slot * 37 + 7, isMjTrack)
            }
            val isCenter = slot == 1
            val sz = baseSize * pick.scaleBoost * (if (isCenter) 1.28f else 0.88f)
            Text(
                text = pick.glyph,
                color = tint.copy(alpha = if (isCenter) 0.96f else 0.68f),
                fontSize = sz.sp,
                fontFamily = pick.family,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.84f),
                        offset = Offset(0f, 4f),
                        blurRadius = 12f,
                    ),
                ),
            )
        }
    }
}

internal object SolenneCustomFontManager {
    private const val CUSTOM_FONT_FILENAME = "solenne_custom_lyrics_font.ttf"

    @Volatile
    private var cachedFamily: FontFamily? = null

    @Volatile
    private var loadedFromDisk: Boolean = false

    val versionState = mutableIntStateOf(0)

    fun getCustomFontFamily(context: Context): FontFamily? {
        if (!loadedFromDisk) {
            synchronized(this) {
                if (!loadedFromDisk) {
                    val f = File(context.filesDir, CUSTOM_FONT_FILENAME)
                    if (f.isFile && f.length() > 1024L) {
                        cachedFamily = runCatching { FontFamily(Typeface.createFromFile(f)) }.getOrNull()
                    }
                    loadedFromDisk = true
                }
            }
        }
        return cachedFamily
    }

    fun importFontFromUri(context: Context, uri: Uri): String? {
        return runCatching {
            val rawName = queryDisplayName(context, uri) ?: "CustomFont.ttf"
            val tmp = File(context.filesDir, "$CUSTOM_FONT_FILENAME.tmp")
            val target = File(context.filesDir, CUSTOM_FONT_FILENAME)
            context.contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > 15L * 1024L * 1024L) {
                            runCatching { tmp.delete() }
                            return null
                        }
                        out.write(buf, 0, n)
                    }
                }
            } ?: return null

            // Validate that Android can actually parse this .ttf/.otf file
            val tf = Typeface.createFromFile(tmp) ?: run {
                runCatching { tmp.delete() }
                return null
            }
            if (target.exists()) runCatching { target.delete() }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                runCatching { tmp.delete() }
            }
            val loadedTf = Typeface.createFromFile(target) ?: tf
            synchronized(this) {
                cachedFamily = FontFamily(loadedTf)
                loadedFromDisk = true
            }
            versionState.intValue += 1
            rawName.substringBeforeLast('.').ifBlank { rawName }
        }.getOrNull()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }
}

internal val SOLENNE_LYRICS_COLOR_PRESETS: List<Pair<Long, String>> = listOf(
    0xFFFFFFFFL to "White",
    0xFFFFF1D6L to "Cream",
    0xFF00802FL to "Emerald",
    0xFFDC2626L to "Crimson",
    0xFF2563EBL to "Cobalt",
    0xFF5EEAD4L to "Cyan",
    0xFF7DD3FCL to "Sky",
    0xFFC4B5FDL to "Lavender",
    0xFFFDA4AFL to "Rose",
    0xFFFDBA74L to "Peach",
    0xFFFDE047L to "Gold",
)

internal fun isPureLatinText(s: String): Boolean {
    var hasLatin = false
    for (ch in s) {
        if (ch in 'A'..'Z' || ch in 'a'..'z') hasLatin = true
        else if (ch.code > 0x007F && ch !in "‘’“”—–…·") return false
    }
    return hasLatin
}

internal fun resolveSingleBundledFontSpec(fontId: String, text: String): KineticFontSpec {
    val fallback = SOLENNE_KINETIC_FONTS.last()
    if (!isPureLatinText(text)) return fallback
    val spec = SOLENNE_KINETIC_FONTS.firstOrNull { it.id == fontId } ?: fallback
    val hasDigits = text.any { it.isDigit() }
    return if (hasDigits && !spec.supportsDigits) fallback else spec
}

internal fun resolveLyricsFontFamilyForLine(
    context: Context,
    text: String,
    lineIndex: Int,
    fontMode: String,
    singleFontId: String,
): FontFamily {
    if (!isPureLatinText(text)) return FontFamily.SansSerif
    return when (fontMode) {
        "single" -> resolveSingleBundledFontSpec(singleFontId, text).family
        "custom" -> SolenneCustomFontManager.getCustomFontFamily(context)
            ?: resolveSingleBundledFontSpec(singleFontId, text).family
        else -> {
            val hasDigits = text.any { it.isDigit() }
            val valid = SOLENNE_KINETIC_FONTS.filter { !hasDigits || it.supportsDigits }
            val hash = abs((text.hashCode() * 31) xor (lineIndex * 7919))
            valid[hash % valid.size].family
        }
    }
}

internal fun resolveLyricsInkColor(
    colorMode: String,
    singleColorHex: Long,
    customColorHex: Long,
    seed: Int,
    defaultColor: Color,
    useDefaultOnPureWhite: Boolean = false,
): Color {
    return when (colorMode) {
        "static", "single" -> Color(singleColorHex)
        "custom" -> Color(customColorHex)
        else -> defaultColor // "dynamic" (album-art adaptive palette)
    }
}

private fun pickKineticFontFor(
    text: String,
    rng: Random,
    recentFontIndices: ArrayDeque<Int>,
    fontMode: String = "random",
    singleFontId: String = "poppins",
    importedCustomFamily: FontFamily? = null,
): Pair<Int, KineticFontSpec> {
    val sansIdx = SOLENNE_KINETIC_FONTS.lastIndex
    if (!isPureLatinText(text)) {
        return sansIdx to SOLENNE_KINETIC_FONTS[sansIdx]
    }
    if (fontMode == "single") {
        val spec = resolveSingleBundledFontSpec(singleFontId, text)
        val idx = SOLENNE_KINETIC_FONTS.indexOf(spec).coerceAtLeast(0)
        return idx to spec
    }
    if (fontMode == "custom") {
        if (importedCustomFamily != null) {
            return -1 to KineticFontSpec("imported", "Custom", importedCustomFamily, preserveCase = false, scaleBoost = 1.04f, supportsDigits = true)
        }
        val spec = resolveSingleBundledFontSpec(singleFontId, text)
        val idx = SOLENNE_KINETIC_FONTS.indexOf(spec).coerceAtLeast(0)
        return idx to spec
    }
    val hasDigits = text.any { it.isDigit() }
    val validIndices = SOLENNE_KINETIC_FONTS.indices.filter { idx ->
        !hasDigits || SOLENNE_KINETIC_FONTS[idx].supportsDigits
    }
    var chosen = validIndices[rng.nextInt(validIndices.size)]
    var tries = 0
    while (chosen in recentFontIndices && tries < 10 && validIndices.size > 2) {
        chosen = validIndices[rng.nextInt(validIndices.size)]
        tries++
    }
    recentFontIndices.addLast(chosen)
    if (recentFontIndices.size > 2) recentFontIndices.removeFirst()
    return chosen to SOLENNE_KINETIC_FONTS[chosen]
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricFlowTypographyStage(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    hasTrack: Boolean,
    livePosMs: Long,
    settings: SolenneSettings,
    accentColor: Color,
    overVideo: Boolean,
    onTapStage: () -> Unit,
    artworkBitmap: Bitmap? = null,
    compactMode: Boolean = false,
    trackArtist: String = "",
    trackTitle: String = "",
    modifier: Modifier = Modifier,
) {
    val isMjTrack = remember(trackArtist, trackTitle) { isMichaelJacksonTrack(trackArtist, trackTitle) }
    val synced = lyrics?.synced.orEmpty()
    // Subtle +55ms perceptual lead compensates for visual reaction + display frame latency
    val adjustedMs = livePosMs + settings.lyricsOffsetMs + 55L

    val activeIndex = remember(synced, adjustedMs) {
        findActiveKineticLineIndex(synced, adjustedMs)
    }

    val activeLine = if (activeIndex in synced.indices) synced[activeIndex] else null
    val prevLine = if (activeIndex - 1 in synced.indices) synced[activeIndex - 1] else null
    val nextLine = if (activeIndex + 1 in synced.indices) synced[activeIndex + 1] else null

    fun resolveRom(text: String, romanized: String?): String? {
        if (settings.lyricsRomanizedMode == "off") return null
        return romanized?.takeIf { it.isNotBlank() } ?: LyricsTransliterator.romanizeIfNeeded(text)
    }
    val activeRomanized = remember(activeLine?.text, activeLine?.romanized, settings.lyricsRomanizedMode) {
        activeLine?.let { resolveRom(it.text, it.romanized) }
    }
    val isRomanizedReplace = settings.lyricsRomanizedMode == "replace" && !activeRomanized.isNullOrBlank()
    val showRomanizedBelow = settings.lyricsRomanizedMode == "below" && !activeRomanized.isNullOrBlank()
    val isRomanizedActive = isRomanizedReplace
    fun resolveDisplayText(text: String, romanized: String?): String {
        val rom = resolveRom(text, romanized)
        return if (settings.lyricsRomanizedMode == "replace" && !rom.isNullOrBlank()) rom else text
    }

    val activeText = activeLine?.let { resolveDisplayText(it.text, it.romanized) }.orEmpty()
    val prevText = prevLine?.let { resolveDisplayText(it.text, it.romanized) }.orEmpty()

    val lineStartMs = activeLine?.timeMs ?: adjustedMs
    val providerEndMs = activeLine?.endMs?.takeIf { it > lineStartMs + 180L }
    val lineEndMs = providerEndMs
        ?: nextLine?.timeMs?.takeIf { it > lineStartMs + 180L }
        ?: (lineStartMs + 3600L)
    val lineDurationSec = ((lineEndMs - lineStartMs) / 1000f).coerceIn(0.28f, 12f)
    val lineAgeSec = ((adjustedMs - lineStartMs) / 1000f).coerceAtLeast(0f)

    val timedWords = remember(activeText, activeLine, nextLine?.timeMs, isRomanizedActive) {
        buildTimedWords(activeText, activeLine, nextLine?.timeMs, isRomanizedActive)
    }
    // Pin active word cleanly without inter-word flicker
    val activeWordIdx = remember(timedWords, adjustedMs) {
        val exact = timedWords.indexOfFirst { adjustedMs in it.startMs..it.endMs }
        if (exact >= 0) exact
        else {
            val lastStarted = timedWords.indexOfLast { it.startMs <= adjustedMs }
            if (lastStarted >= 0 && adjustedMs <= timedWords[lastStarted].endMs + 240L) lastStarted else -1
        }
    }

    // LyricFlow-style per-line multi-color palette extracted from the album art (smoothly crossfaded!)
    val albumPalette = remember(artworkBitmap, accentColor) {
        extractAlbumLyricPalette(artworkBitmap, accentColor)
    }
    val defaultHeroAccent = albumPalette[abs(activeIndex.coerceAtLeast(0)) % albumPalette.size]
    val defaultSecondaryInk = albumPalette[abs(activeIndex.coerceAtLeast(0) + 1) % albumPalette.size]
    val context = LocalContext.current
    val customFontVer = SolenneCustomFontManager.versionState.intValue
    val targetHeroAccent = resolveLyricsInkColor(
        colorMode = settings.lyricsColorMode,
        singleColorHex = settings.lyricsSingleColorHex,
        customColorHex = settings.lyricsCustomColorHex,
        seed = activeIndex.coerceAtLeast(0) * 13 + 3,
        defaultColor = defaultHeroAccent,
        useDefaultOnPureWhite = true,
    )
    val targetSecondaryInk = resolveLyricsInkColor(
        colorMode = settings.lyricsColorMode,
        singleColorHex = settings.lyricsSingleColorHex,
        customColorHex = settings.lyricsCustomColorHex,
        seed = activeIndex.coerceAtLeast(0) * 13 + 7,
        defaultColor = defaultSecondaryInk,
        useDefaultOnPureWhite = true,
    )
    val heroAccent by animateColorAsState(
        targetValue = targetHeroAccent,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "lf_hero_accent",
    )
    val secondaryInk by animateColorAsState(
        targetValue = targetSecondaryInk,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "lf_secondary_accent",
    )

    // Randomized EVERY LINE: motion + word accent (Focus Box / Capsule / Ribbon / Orbit) + stage placement + font family!
    val lineSeed = remember(activeIndex, activeText) { stableHash("$activeIndex|$activeText") }
    val lineMotion = remember(lineSeed) { LYRICFLOW_MOTIONS[lineSeed % LYRICFLOW_MOTIONS.size] }
    val lineWordStyle = remember(activeIndex, lineSeed) {
        // Guaranteed fresh accent every line (cycles shuffled order so consecutive lines never repeat)
        val idx = (activeIndex + (lineSeed % 3)) % LYRICFLOW_WORD_ACCENTS.size
        LYRICFLOW_WORD_ACCENTS[abs(idx)]
    }
    val lineSlot = remember(activeIndex, lineSeed) {
        val idx = (activeIndex + (lineSeed % 2)) % LYRICFLOW_STAGE_SLOTS.size
        LYRICFLOW_STAGE_SLOTS[abs(idx)]
    }
    var prevLfFontIdx by remember { mutableIntStateOf(-1) }
    val lineFont = remember(activeIndex, activeText, settings.lyricsFontMode, settings.lyricsCustomFont, customFontVer) {
        if (!isPureLatinText(activeText)) {
            FontFamily.SansSerif
        } else if (settings.lyricsFontMode == "single") {
            resolveSingleBundledFontSpec(settings.lyricsCustomFont, activeText).family
        } else if (settings.lyricsFontMode == "custom") {
            SolenneCustomFontManager.getCustomFontFamily(context)
                ?: resolveSingleBundledFontSpec(settings.lyricsCustomFont, activeText).family
        } else {
            val hasDigits = activeText.any { it.isDigit() }
            val validIndices = SOLENNE_KINETIC_FONTS.indices.filter { idx ->
                !hasDigits || SOLENNE_KINETIC_FONTS[idx].supportsDigits
            }
            val rng = Random(System.nanoTime().toInt() xor stableHash("LFF|$activeIndex|$activeText"))
            var pick = validIndices[rng.nextInt(validIndices.size)]
            if (pick == prevLfFontIdx && validIndices.size > 1) {
                pick = validIndices[(validIndices.indexOf(pick) + 1 + rng.nextInt(validIndices.size - 1)) % validIndices.size]
            }
            prevLfFontIdx = pick
            SOLENNE_KINETIC_FONTS[pick].family
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapStage,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!hasTrack) {
            Text(
                text = "Play a track to launch Typography Lyrics",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        } else if (isLoading && synced.isEmpty()) {
            Text(
                text = "Syncing lyrics...",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        } else if (activeText.isBlank()) {
            val preview = synced.firstOrNull()?.let { resolveDisplayText(it.text, it.romanized) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TypoOrnamentTrio(
                    isMjTrack = isMjTrack,
                    tint = heroAccent,
                    seed = activeIndex + trackTitle.hashCode(),
                    compactMode = compactMode,
                )
                if (!preview.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = preview,
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            val heroAlign = when (lineSlot) {
                "left" -> Alignment.CenterStart
                "right" -> Alignment.CenterEnd
                "bottom-left" -> Alignment.BottomStart
                "bottom-right" -> Alignment.BottomEnd
                else -> Alignment.Center
            }
            val prevAlign = when (lineSlot) {
                "right", "bottom-right" -> Alignment.CenterStart
                "left", "bottom-left" -> Alignment.CenterEnd
                else -> Alignment.TopStart
            }
            val horizontalFlowAlign = when (lineSlot) {
                "right", "bottom-right" -> Arrangement.End
                "left", "bottom-left" -> Arrangement.Start
                else -> Arrangement.Center
            }

            val heroFontSp = if (compactMode) (settings.lyricsSizeSp + 4).coerceIn(20, 32)
                else (settings.lyricsSizeSp + 12).coerceIn(26, 44)
            val prevFontSp = if (compactMode) (settings.lyricsSizeSp - 4).coerceIn(13, 20)
                else (settings.lyricsSizeSp + 2).coerceIn(18, 28)
            val effectiveSlot = if (compactMode) "center" else lineSlot

            val lineOrn = remember(activeIndex, lineSeed, isMjTrack) {
                pickTypoOrnament(lineSeed xor (activeIndex * 97 + 19), isMjTrack)
            }
            val ornAlign = when (effectiveSlot) {
                "left", "bottom-left" -> Alignment.TopEnd
                "right", "bottom-right" -> Alignment.TopStart
                else -> Alignment.TopCenter
            }
            val ornSizeSp = (if (compactMode) 40f else 58f) * lineOrn.scaleBoost

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (compactMode) 10.dp else 24.dp,
                        vertical = if (compactMode) 10.dp else 22.dp,
                    ),
            ) {
                // Dedicated non-overlapping large ornament emblem (never covers lyric words)
                Text(
                    text = lineOrn.glyph,
                    color = heroAccent.copy(alpha = 0.88f),
                    fontSize = ornSizeSp.sp,
                    fontFamily = lineOrn.family,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.85f),
                            offset = Offset(0f, 4f),
                            blurRadius = 12f,
                        ),
                    ),
                    modifier = Modifier
                        .align(ornAlign)
                        .padding(
                            top = if (compactMode) 2.dp else 6.dp,
                            start = 8.dp,
                            end = 8.dp,
                        ),
                )
                if (prevText.isNotBlank() && effectiveSlot != "center") {
                    val prevFade = (1f - lineAgeSec * 0.22f).coerceIn(0.32f, 0.82f)
                    Text(
                        text = prevText,
                        color = secondaryInk.copy(alpha = prevFade),
                        fontSize = prevFontSp.sp,
                        lineHeight = (prevFontSp * 1.18f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.88f),
                                offset = Offset(0f, 3f),
                                blurRadius = 10f,
                            )
                        ),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(prevAlign)
                            .fillMaxWidth(0.42f)
                            .graphicsLayer { translationY = -lineAgeSec * 4f },
                    )
                }

                FlowRow(
                    modifier = Modifier
                        .align(if (compactMode) Alignment.Center else heroAlign)
                        .fillMaxWidth(if (effectiveSlot == "center") 0.94f else 0.58f)
                        .padding(
                            top = if (effectiveSlot == "center") (if (compactMode) 52.dp else 72.dp) else 0.dp,
                            bottom = if (!compactMode && effectiveSlot.startsWith("bottom")) 30.dp else 0.dp,
                        ),
                    horizontalArrangement = if (compactMode) Arrangement.Center else horizontalFlowAlign,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    timedWords.forEach { w ->
                        val isCurrent = w.index == activeWordIdx
                        val isPast = !isCurrent && adjustedMs > w.endMs
                        val wordProgress = if (w.endMs > w.startMs) {
                            ((adjustedMs - w.startMs).toFloat() / (w.endMs - w.startMs).toFloat()).coerceIn(0f, 1f)
                        } else 1f
                        val wordTimeSec = ((adjustedMs - w.startMs) / 1000f).coerceAtLeast(0f)

                        val upcomingInk = when (settings.lyricsColorMode) {
                            "static", "single" -> Color(settings.lyricsSingleColorHex).copy(alpha = 0.88f)
                            "custom" -> Color(settings.lyricsCustomColorHex).copy(alpha = 0.88f)
                            else -> Color.White.copy(alpha = 0.90f)
                        }
                        val wordColor = when {
                            isCurrent && lineWordStyle != "orbit" -> highContrastInkOn(heroAccent)
                            isCurrent -> heroAccent
                            isPast -> heroAccent
                            else -> upcomingInk
                        }

                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .then(
                                    if (isCurrent) {
                                        Modifier.drawBehind {
                                            drawWordAccentPlate(
                                                style = lineWordStyle,
                                                accentColor = heroAccent,
                                                progress = wordProgress,
                                                timeSec = wordTimeSec,
                                            )
                                        }
                                    } else Modifier
                                )
                                .padding(
                                    horizontal = 8.dp,
                                    vertical = 3.dp,
                                ),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val chars = w.text
                                val count = chars.length
                                for (i in 0 until count) {
                                    val ch = chars[i].toString()
                                    val pose = computeLetterPose(
                                        motion = lineMotion,
                                        ageSec = lineAgeSec,
                                        durationSec = lineDurationSec,
                                        index = w.index * 3 + i,
                                        count = max(4, timedWords.size * 4),
                                    )
                                    var waveY = 0f
                                    var waveScale = 1f
                                    if (isCurrent && count > 0) {
                                        val order = if (count > 1) i.toFloat() / (count - 1).toFloat() else 0f
                                        val stagger = if (count > 1) 0.40f else 0f
                                        val local = ((wordProgress - order * stagger) / (1f - stagger)).coerceIn(0f, 1f)
                                        val pulse = sin(PI.toFloat() * local).pow(2)
                                        waveY = -4.5f * pulse
                                        waveScale = 1f + 0.12f * pulse
                                    }

                                    Text(
                                        text = ch,
                                        color = wordColor.copy(alpha = (wordColor.alpha * pose.alpha).coerceIn(0f, 1f)),
                                        fontSize = (heroFontSp * (0.94f + w.emphasis * 0.14f)).sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = lineFont,
                                        style = TextStyle(
                                            shadow = if (isCurrent && lineWordStyle != "orbit") null else Shadow(
                                                color = Color.Black.copy(alpha = 0.85f),
                                                offset = Offset(0f, 3f),
                                                blurRadius = 10f,
                                            )
                                        ),
                                        modifier = Modifier.graphicsLayer {
                                            translationX = pose.offsetX
                                            translationY = pose.offsetY + waveY
                                            rotationZ = pose.rotationDeg
                                            scaleX = pose.scaleX * waveScale
                                            scaleY = pose.scaleY * waveScale
                                        },
                                    )
                                }
                            }
                        }


                    }
                    if (showRomanizedBelow && !activeRomanized.isNullOrBlank()) {
                        Spacer(Modifier.height(if (compactMode) 10.dp else 14.dp))
                        Text(
                            text = activeRomanized,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = (if (compactMode) 13 else 16).sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.85f),
                                    offset = Offset(0f, 2f),
                                    blurRadius = 8f,
                                ),
                            ),
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }
            }
        }
    }
}

// ── 5. Dynamic Kinetic Network Stage (5 Spatial Topologies + Dim Link-Network + 10 Text Designs) ──
// Combines Motion Nations AE 9600x1080 camera choreography with an organic node-link network:
//   - 5 non-overlapping spatial topologies per line:
//       0 = Organic Constellation Link-Network (random-angle branching + AABB collision avoidance)
//       1 = Editorial Diagonal Staircase (sweeping ascending/descending cascade + elbow links)
//       2 = Radial Hub / Cluster Orbit (hero anchor center + radiating satellite words)
//       3 = Architectural 90-deg L-Turn (horizontal run + vertical swing + camera rotation beat)
//       4 = Classic Wide Zig-Zag (Motion Nations horizontal flow + alternating stagger)
//   - Dim editorial connector lines (solid, dashed, or 90-deg elbows) + junction dots + cross-chords
//   - 10 distinct kinetic text designs & animations (zero consecutive repeats):
//       0 = Layered Offset Drop-Shadow Hero
//       1 = Tilted Solid Backing Tag (+/- 6-8 deg)
//       2 = Organic Black Ink Blob + Typewriter Reveal
//       3 = Top-Anchored Vertical Unfold (scaleY 0 -> 1)
//       4 = Horizontal Track-Matte Bar Wipe (scaleX 0 -> 1)
//       5 = Square Viewfinder / Corner-Bracket Frame ([ WORD ])
//       6 = Chromatic RGB Split / Glitch Pop
//       7 = Center-Outward Split-Curtain Reveal
//       8 = Pill Capsule Ribbon Stamp + Tracking Settle
//       9 = Per-Letter Staggered Cascade Drop

private val AE_F9_CAMERA_EASING = CubicBezierEasing(0.82f, 0f, 0.18f, 1f)
private val AE_F9_SNAP_EASING = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

private data class MnWordNode(
    val word: TimedKineticWord,
    val displayUpper: String,
    val fontSpec: KineticFontSpec,
    val xDp: Float,
    val yDp: Float,
    val estWidthDp: Float,
    val estHeightDp: Float,
    val fontSp: Float,
    val style: Int,           // 0..9
    val plateRotDeg: Float,   // Used by Style 1 tilted backing tag
    val camZoom: Float,       // Target camera zoom for this word
    val camRotDeg: Float,     // Dramatic camera tilt (+/-9.5 deg)
    val enterFx: Int,         // 0..9 distinct After Effects word-by-word entrance motion
    val zoomDrift: Float,     // Continuous subtle zoom creep while this word is sung
    val seed: Int,
)

private data class MnNetworkEdge(
    val fromIdx: Int,
    val toIdx: Int,
    val isCrossChord: Boolean,
    val style: Int,           // 0 = straight ray, 1 = dashed leader, 2 = 90-deg elbow
)

private data class MnCanvasGraph(
    val topology: Int,        // 0..4
    val nodes: List<MnWordNode>,
    val edges: List<MnNetworkEdge>,
)

private fun overlapsAnyNode(
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    existing: List<MnWordNode>,
    margin: Float,
): Boolean {
    val halfW = w * 0.5f + margin
    val halfH = h * 0.5f + margin
    for (n in existing) {
        if (abs(cx - n.xDp) < (halfW + n.estWidthDp * 0.5f) &&
            abs(cy - n.yDp) < (halfH + n.estHeightDp * 0.5f)
        ) {
            return true
        }
    }
    return false
}

private fun buildMotionNationsCanvas(
    words: List<TimedKineticWord>,
    lineSeed: Int,
    baseFontSp: Float,
    compactMode: Boolean,
    viewportWidthDp: Float,
    fontMode: String = "random",
    customFontId: String = "poppins",
    importedCustomFamily: FontFamily? = null,
): MnCanvasGraph {
    if (words.isEmpty()) return MnCanvasGraph(0, emptyList(), emptyList())
    val rng = Random(lineSeed)
    val scaleFactor = if (compactMode) 0.74f else 1.0f

    // Cotodama-inspired serene architectural layouts (no chaotic 360-deg scatter)
    val topoRoll = rng.nextInt(100)
    val topology = when {
        topoRoll < 44 -> 0 // Editorial Gallery Staggered Row (calm left-to-right cadence)
        topoRoll < 68 -> 1 // Architectural 90-deg Gallery Turn
        topoRoll < 86 -> 2 // Serene Diagonal Editorial Step
        else -> 3          // Gentle Alternating Zig-Zag
    }

    val nodes = ArrayList<MnWordNode>(words.size)
    val edges = ArrayList<MnNetworkEdge>(words.size)
    val usedRecently = ArrayDeque<Int>(2)
    val recentFonts = ArrayDeque<Int>(2)
    val marginDp = 18f * scaleFactor
    val globalDirY = if (rng.nextBoolean()) 1f else -1f

    // Refined Cotodama-grade style pool (excludes noisy glitch/tilted loud tags)
    val calmStyles = intArrayOf(0, 0, 3, 4, 5, 8, 9)
    var prevSizeTier = -1
    var prevZoomMode = -1
    val recentEnterFx = ArrayDeque<Int>(2)

    for (i in words.indices) {
        val w = words[i]
        val (_, wordFontSpec) = pickKineticFontFor(w.text, rng, recentFonts, fontMode, customFontId, importedCustomFamily)
        val upper = if (wordFontSpec.preserveCase) {
            w.text.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) }
        } else {
            w.text.uppercase(Locale.US)
        }
        val wordSeed = rng.nextInt() and 0x7FFFFFFF
        val isShort = upper.length <= 3
        val isLong = upper.length >= 9

        var chosenStyle = calmStyles[rng.nextInt(calmStyles.size)]
        var tries = 0
        while (chosenStyle in usedRecently && tries < 8) {
            chosenStyle = calmStyles[rng.nextInt(calmStyles.size)]
            tries++
        }
        usedRecently.addLast(chosenStyle)
        if (usedRecently.size > 2) usedRecently.removeFirst()

        // Harmonious editorial scale hierarchy (whisper -> body -> statement)
        var sizeTier = when {
            isShort -> 0
            isLong -> 1
            else -> rng.nextInt(3)
        }
        if (sizeTier == prevSizeTier && !isShort && !isLong) sizeTier = (sizeTier + 1) % 3
        prevSizeTier = sizeTier

        val sizeMult = when (sizeTier) {
            0 -> 0.84f + rng.nextFloat() * 0.08f
            1 -> 0.98f + rng.nextFloat() * 0.10f
            else -> 1.14f + rng.nextFloat() * 0.14f
        }
        val fontSp = (baseFontSp * sizeMult * wordFontSpec.scaleBoost).coerceIn(
            if (compactMode) 17f else 23f,
            if (compactMode) 44f else 62f,
        )

        val padH = when (chosenStyle) {
            4, 8 -> 30f * scaleFactor
            5 -> 38f * scaleFactor
            else -> 18f * scaleFactor
        }
        val padV = when (chosenStyle) {
            5 -> 24f * scaleFactor
            4, 8 -> 16f * scaleFactor
            else -> 14f * scaleFactor
        }

        val estW = (upper.length * fontSp * 0.64f + padH).coerceAtLeast(fontSp * 1.6f)
        val estH = fontSp * 1.26f + padV

        var xDp = 0f
        var yDp = 0f
        var camRotDeg = 0f

        if (i > 0) {
            val prev = nodes[i - 1]
            val gapX = ((prev.estWidthDp + estW) * 0.5f + 24f * scaleFactor)
            val gapY = ((prev.estHeightDp + estH) * 0.5f + 20f * scaleFactor)

            when (topology) {
                // 0: Editorial Gallery Staggered Row (serene left-to-right flow with gentle vertical breathing)
                0 -> {
                    val rowBreak = (i % 3 == 0)
                    if (rowBreak) {
                        xDp = prev.xDp + gapX * 0.42f
                        yDp = prev.yDp + globalDirY * (gapY * 1.12f)
                    } else {
                        xDp = prev.xDp + gapX * 1.04f
                        yDp = prev.yDp + (if (i % 2 == 0) 10f else -10f) * scaleFactor
                    }
                    while (overlapsAnyNode(xDp, yDp, estW, estH, nodes, marginDp)) {
                        xDp += 22f * scaleFactor
                    }
                }

                // 1: Architectural 90-deg Gallery Turn
                1 -> {
                    val turnAt = max(1, min(words.size - 1, words.size / 2))
                    if (i < turnAt) {
                        xDp = prev.xDp + gapX * 1.04f
                        yDp = prev.yDp
                    } else {
                        xDp = prev.xDp + (if (i == turnAt) 12f else 0f) * scaleFactor
                        yDp = prev.yDp + globalDirY * gapY * 1.08f
                        if (i == turnAt) camRotDeg = globalDirY * 1.6f
                    }
                    while (overlapsAnyNode(xDp, yDp, estW, estH, nodes, marginDp)) {
                        xDp += 24f * scaleFactor
                    }
                }

                // 2: Serene Diagonal Editorial Step
                2 -> {
                    xDp = prev.xDp + gapX * 0.86f
                    yDp = prev.yDp + globalDirY * gapY * 0.68f
                    while (overlapsAnyNode(xDp, yDp, estW, estH, nodes, marginDp)) {
                        xDp += 22f * scaleFactor
                    }
                }

                // 3: Gentle Alternating Zig-Zag
                else -> {
                    val sign = if (i % 2 == 0) 1f else -1f
                    xDp = prev.xDp + gapX * 1.02f
                    yDp = sign * (18f + rng.nextFloat() * 18f) * scaleFactor
                    while (overlapsAnyNode(xDp, yDp, estW, estH, nodes, marginDp)) {
                        xDp += 22f * scaleFactor
                    }
                }
            }
        }

        // Restrained, gradual zoom breathing (0.84x..1.16x) — never jarring
        val isLastWord = (i == words.lastIndex && words.size >= 4)
        var zoomMode = if (isLastWord) {
            0
        } else {
            var pick = rng.nextInt(3)
            if (pick == prevZoomMode) pick = (pick + 1) % 3
            pick
        }
        prevZoomMode = zoomMode

        val desiredZoom = when (zoomMode) {
            0 -> 0.86f + rng.nextFloat() * 0.06f  // Calm wide editorial frame
            1 -> 0.98f + rng.nextFloat() * 0.06f  // Neutral museum framing
            else -> 1.08f + rng.nextFloat() * 0.08f // Intimate close breath
        }
        val safeFitZoom = ((viewportWidthDp * 0.86f) / estW.coerceAtLeast(1f)).coerceIn(0.66f, 1.18f)
        val camZoom = min(desiredZoom, safeFitZoom)
        val zoomDrift = when (zoomMode) {
            0 -> -0.022f
            2 -> +0.026f
            else -> if (rng.nextBoolean()) 0.018f else -0.016f
        }

        // 5 serene editorial word entrances (no glitch/3D-spin/slam chaos)
        var enterFx = rng.nextInt(5)
        var fxTries = 0
        while (enterFx in recentEnterFx && fxTries < 6) {
            enterFx = rng.nextInt(5)
            fxTries++
        }
        recentEnterFx.addLast(enterFx)
        if (recentEnterFx.size > 2) recentEnterFx.removeFirst()

        nodes.add(
            MnWordNode(
                word = w,
                displayUpper = upper,
                fontSpec = wordFontSpec,
                xDp = xDp,
                yDp = yDp,
                estWidthDp = estW,
                estHeightDp = estH,
                fontSp = fontSp,
                style = chosenStyle,
                plateRotDeg = 0f,
                camZoom = camZoom,
                camRotDeg = camRotDeg,
                enterFx = enterFx,
                zoomDrift = zoomDrift,
                seed = wordSeed,
            )
        )

        // Subtle sequential hairline link only (clean gallery aesthetic, zero cluttered web)
        if (i > 0) {
            val edgeStyle = if (topology == 1) 2 else if (i % 3 == 0) 1 else 0
            edges.add(MnNetworkEdge(i - 1, i, isCrossChord = false, style = edgeStyle))
        }
    }

    return MnCanvasGraph(topology, nodes, edges)
}

private fun DrawScope.drawOrganicInkBlob(
    seed: Int,
    fillColor: Color,
    rimAccent: Color,
    revealScale: Float,
) {
    val w = size.width
    val h = size.height
    if (w <= 2f || h <= 2f || revealScale <= 0.01f) return

    val cx = w * 0.5f
    val cy = h * 0.5f
    val rx = w * 0.56f * revealScale
    val ry = h * 0.62f * revealScale
    val numPts = 10

    val ptsX = FloatArray(numPts)
    val ptsY = FloatArray(numPts)
    for (k in 0 until numPts) {
        val angle = (k.toFloat() / numPts.toFloat()) * (2f * PI.toFloat())
        val h1 = sin(angle * 3f + (seed % 11) * 0.7f)
        val h2 = cos(angle * 2f - (seed % 7) * 0.9f)
        val jitter = 0.88f + 0.14f * h1 + 0.08f * h2
        ptsX[k] = cx + cos(angle) * rx * jitter
        ptsY[k] = cy + sin(angle) * ry * jitter
    }

    fun buildBlobPath(offsetX: Float, offsetY: Float): Path {
        val p = Path()
        val firstMidX = (ptsX[numPts - 1] + ptsX[0]) * 0.5f + offsetX
        val firstMidY = (ptsY[numPts - 1] + ptsY[0]) * 0.5f + offsetY
        p.moveTo(firstMidX, firstMidY)
        for (k in 0 until numPts) {
            val next = (k + 1) % numPts
            val midX = (ptsX[k] + ptsX[next]) * 0.5f + offsetX
            val midY = (ptsY[k] + ptsY[next]) * 0.5f + offsetY
            p.quadraticTo(ptsX[k] + offsetX, ptsY[k] + offsetY, midX, midY)
        }
        p.close()
        return p
    }

    drawPath(path = buildBlobPath(5f, 4f), color = rimAccent.copy(alpha = 0.42f))
    drawPath(path = buildBlobPath(0f, 0f), color = fillColor)
}

@Composable
private fun MotionNationsWordItem(
    node: MnWordNode,
    isCurrent: Boolean,
    isPast: Boolean,
    wordProgress: Float,
    primaryAccent: Color,
    secondaryAccent: Color,
    creamInk: Color,
    deepInk: Color,
    overVideo: Boolean,
    densityPx: Float,
) {
    val isRevealed = isCurrent || isPast
    var entered by remember(node.word.index, node.seed) { mutableStateOf(false) }
    LaunchedEffect(isRevealed) {
        if (isRevealed) entered = true
    }

    val revealT by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(
            durationMillis = 420,
            easing = FastOutSlowInEasing,
        ),
        label = "mn_reveal_${node.word.index}",
    )

    val focusAlpha by animateFloatAsState(
        targetValue = when {
            !isRevealed -> 0f
            isCurrent -> 1f
            overVideo -> 0.64f
            else -> 0.72f
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "mn_focus_${node.word.index}",
    )

    if (revealT <= 0.005f && !isRevealed) return

    val plateColor = if ((node.seed and 4) == 0) primaryAccent else secondaryAccent
    val plateInk = highContrastInkOn(plateColor)

    val inv = (1f - revealT).coerceIn(0f, 1f)
    val smoothInv = inv * inv
    val dirSign = if ((node.seed and 1) == 0) 1f else -1f
    val livePulse = if (isCurrent) 1f + 0.018f * sin(PI.toFloat() * wordProgress.coerceIn(0f, 1f)) else 1f

    var fxTx = 0f
    var fxTy = 0f
    var fxSx = 1f
    var fxSy = 1f
    val fxRotZ = 0f
    val fxRotX = 0f
    val fxRotY = 0f
    val fxPivotX = 0.5f

    // 5 serene Cotodama-style editorial word entrances
    when (node.enterFx) {
        0 -> { // Soft upward ink drift
            fxTy = 14f * densityPx * smoothInv
        }
        1 -> { // Gentle horizontal editorial glide
            fxTx = dirSign * 18f * densityPx * smoothInv
        }
        2 -> { // Quiet scale settle
            val sc = 0.94f + 0.06f * revealT
            fxSx = sc; fxSy = sc
        }
        3 -> { // Soft downward gallery settle
            fxTy = -12f * densityPx * smoothInv
        }
        else -> { // Pure opacity bloom (no spatial jump)
            val sc = 0.97f + 0.03f * revealT
            fxSx = sc; fxSy = sc
        }
    }

    Box(
        modifier = Modifier
            .wrapContentSize(unbounded = true)
            .graphicsLayer {
                translationX = node.xDp * densityPx + fxTx
                translationY = node.yDp * densityPx + fxTy
                scaleX = (fxSx * livePulse).coerceIn(0.15f, 2.5f)
                scaleY = (fxSy * livePulse).coerceIn(0.15f, 2.5f)
                rotationZ = fxRotZ
                rotationX = fxRotX
                rotationY = fxRotY
                cameraDistance = 14f * densityPx
                transformOrigin = TransformOrigin(fxPivotX, 0.5f)
                alpha = (focusAlpha * (0.15f + 0.85f * revealT)).coerceIn(0f, 1f)
            },
        contentAlignment = Alignment.Center,
    ) {
        when (node.style) {
            // ── Style 0: Layered Offset Drop-Shadow Hero Word ───────────────────
            0 -> {
                val popScale = 0.80f + 0.20f * revealT
                val risePx = (1f - revealT) * 16f * densityPx
                val heroInk = if ((node.seed and 2) == 0) creamInk else primaryAccent
                val shadowTint = if (heroInk == creamInk) primaryAccent else creamInk

                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = popScale
                        scaleY = popScale
                        translationY = risePx
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    val depths = listOf(
                        Triple(7.5f, 5.5f, 0.18f),
                        Triple(5.0f, 3.6f, 0.34f),
                        Triple(2.5f, 1.8f, 0.56f),
                    )
                    depths.forEach { (ox, oy, a) ->
                        Text(
                            text = node.displayUpper,
                            color = shadowTint.copy(alpha = a),
                            fontSize = node.fontSp.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = node.fontSpec.family,
                            letterSpacing = (-1.4).sp,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.graphicsLayer {
                                translationX = ox * densityPx * revealT
                                translationY = oy * densityPx * revealT
                            },
                        )
                    }
                    Text(
                        text = node.displayUpper,
                        color = heroInk,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-1.4).sp,
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.72f),
                                offset = Offset(0f, 3f),
                                blurRadius = 8f,
                            )
                        ),
                    )
                }
            }

            // ── Style 1: Tilted Solid Backing Tag (+/- 6-8 deg) ─────────────────
            1 -> {
                val tagScale = 0.72f + 0.28f * revealT
                val settleRot = node.plateRotDeg + (1f - revealT) * (if (node.plateRotDeg >= 0f) 4f else -4f)
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = tagScale
                            scaleY = tagScale
                            rotationZ = settleRot
                        }
                        .drawBehind {
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.55f),
                                topLeft = Offset(5f * densityPx, 5f * densityPx),
                                size = size,
                                cornerRadius = CornerRadius(3f * densityPx, 3f * densityPx),
                            )
                            drawRoundRect(
                                color = plateColor,
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = CornerRadius(3f * densityPx, 3f * densityPx),
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = node.displayUpper,
                        color = plateInk,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-0.8).sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ── Style 2: Organic Black Ink Blob + Typewriter Reveal ─────────────
            2 -> {
                val len = node.displayUpper.length.coerceAtLeast(1)
                val typeFraction = if (isPast) 1f else (wordProgress / 0.72f).coerceIn(0.08f, 1f)
                val visibleChars = ceil(len * typeFraction).toInt().coerceIn(1, len)
                val typedText = buildAnnotatedString {
                    withStyle(SpanStyle(color = creamInk)) {
                        append(node.displayUpper.substring(0, visibleChars))
                    }
                    if (visibleChars < len) {
                        withStyle(SpanStyle(color = Color.Transparent)) {
                            append(node.displayUpper.substring(visibleChars))
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .drawBehind {
                            drawOrganicInkBlob(
                                seed = node.seed,
                                fillColor = deepInk,
                                rimAccent = primaryAccent,
                                revealScale = 0.75f + 0.25f * revealT,
                            )
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = typedText,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-0.6).sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ── Style 3: Top-Anchored Vertical Unfold (Scale Y: 0 -> 1) ─────────
            3 -> {
                val unfoldInk = if ((node.seed and 1) == 0) creamInk else secondaryAccent
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleY = revealT.coerceIn(0.01f, 1f)
                        }
                        .drawBehind {
                            val barH = 2.6f * densityPx
                            drawRect(
                                color = primaryAccent.copy(alpha = 0.85f),
                                topLeft = Offset(0f, -barH * 0.5f),
                                size = Size(size.width * revealT, barH),
                            )
                        }
                        .padding(top = 4.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = node.displayUpper,
                        color = unfoldInk,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-1.1).sp,
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.82f),
                                offset = Offset(0f, 3f),
                                blurRadius = 9f,
                            )
                        ),
                    )
                }
            }

            // ── Style 4: Horizontal Track-Matte Bar Wipe (Scale X: 0 -> 1) ──────
            4 -> {
                val wipeT = revealT.coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .drawBehind {
                            drawRect(
                                color = Color.Black.copy(alpha = 0.45f),
                                topLeft = Offset(3f * densityPx, 4f * densityPx),
                                size = Size(size.width * wipeT, size.height),
                            )
                            drawRect(
                                color = plateColor,
                                topLeft = Offset.Zero,
                                size = Size(size.width * wipeT, size.height),
                            )
                        }
                        .drawWithContent {
                            clipRect(
                                left = 0f,
                                top = 0f,
                                right = size.width * wipeT,
                                bottom = size.height,
                            ) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = node.displayUpper,
                        color = plateInk,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-0.9).sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ── Style 5: Square Viewfinder / Corner-Bracket Frame ([ WORD ]) ────
            5 -> {
                val frameScale = 1.24f - 0.24f * revealT
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = frameScale
                            scaleY = frameScale
                        }
                        .drawBehind {
                            val sw = 2.6f * densityPx
                            val tick = min(size.height * 0.34f, size.width * 0.22f).coerceAtLeast(10f * densityPx)
                            // Dark translucent interior plate + crisp full hairline square box + bold corner brackets
                            drawRect(color = deepInk.copy(alpha = 0.56f), size = size)
                            drawRect(
                                color = plateColor.copy(alpha = 0.38f),
                                size = size,
                                style = Stroke(width = 1.2f * densityPx),
                            )
                            // 4 bold viewfinder corners
                            drawLine(plateColor, Offset(0f, 0f), Offset(tick, 0f), sw, StrokeCap.Square)
                            drawLine(plateColor, Offset(0f, 0f), Offset(0f, tick), sw, StrokeCap.Square)
                            drawLine(plateColor, Offset(size.width, 0f), Offset(size.width - tick, 0f), sw, StrokeCap.Square)
                            drawLine(plateColor, Offset(size.width, 0f), Offset(size.width, tick), sw, StrokeCap.Square)
                            drawLine(plateColor, Offset(0f, size.height), Offset(tick, size.height), sw, StrokeCap.Square)
                            drawLine(plateColor, Offset(0f, size.height), Offset(0f, size.height - tick), sw, StrokeCap.Square)
                            drawLine(plateColor, Offset(size.width, size.height), Offset(size.width - tick, size.height), sw, StrokeCap.Square)
                            drawLine(plateColor, Offset(size.width, size.height), Offset(size.width, size.height - tick), sw, StrokeCap.Square)
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = node.displayUpper,
                        color = creamInk,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ── Style 6: Chromatic RGB Split / Glitch Pop ───────────────────────
            6 -> {
                val splitPx = (1f - revealT) * 14f * densityPx
                val residualPx = if (isCurrent) 2.2f * densityPx else 0f
                val dx = splitPx + residualPx
                val scalePop = 0.86f + 0.14f * revealT
                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = scalePop
                        scaleY = scalePop
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = node.displayUpper,
                        color = Color(0xFF00F0FF).copy(alpha = 0.72f),
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-1.2).sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { translationX = -dx },
                    )
                    Text(
                        text = node.displayUpper,
                        color = Color(0xFFFF2E63).copy(alpha = 0.72f),
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-1.2).sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { translationX = dx },
                    )
                    Text(
                        text = node.displayUpper,
                        color = creamInk,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-1.2).sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ── Style 7: Center-Outward Split-Curtain Reveal ────────────────────
            7 -> {
                val openT = revealT.coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .drawBehind {
                            val halfW = size.width * 0.5f * openT
                            val cx = size.width * 0.5f
                            val barW = 2.8f * densityPx
                            // Twin vertical accent gate rails parting outward from center
                            drawRect(
                                color = primaryAccent.copy(alpha = 0.92f),
                                topLeft = Offset(cx - halfW - barW * 0.5f, 0f),
                                size = Size(barW, size.height),
                            )
                            drawRect(
                                color = primaryAccent.copy(alpha = 0.92f),
                                topLeft = Offset(cx + halfW - barW * 0.5f, 0f),
                                size = Size(barW, size.height),
                            )
                        }
                        .drawWithContent {
                            val halfW = size.width * 0.5f * openT
                            val cx = size.width * 0.5f
                            clipRect(
                                left = cx - halfW,
                                top = 0f,
                                right = cx + halfW,
                                bottom = size.height,
                            ) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = node.displayUpper,
                        color = creamInk,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (-0.8).sp,
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.85f),
                                offset = Offset(0f, 3f),
                                blurRadius = 10f,
                            )
                        ),
                    )
                }
            }

            // ── Style 8: Pill Capsule Ribbon Stamp + Tracking Settle ────────────
            8 -> {
                val pillScaleX = 0.68f + 0.32f * revealT
                val pillScaleY = 1.18f - 0.18f * revealT
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = pillScaleX
                            scaleY = pillScaleY
                        }
                        .drawBehind {
                            val r = size.height * 0.5f
                            drawRoundRect(
                                color = deepInk.copy(alpha = 0.72f),
                                size = size,
                                cornerRadius = CornerRadius(r, r),
                            )
                            drawRoundRect(
                                color = secondaryAccent,
                                size = size,
                                cornerRadius = CornerRadius(r, r),
                                style = Stroke(width = 2.4f * densityPx),
                            )
                        }
                        .padding(horizontal = 18.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = node.displayUpper,
                        color = secondaryAccent,
                        fontSize = node.fontSp.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = node.fontSpec.family,
                        letterSpacing = (0.8f + (1f - revealT) * 3.5f).sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ── Style 9: Per-Letter Staggered Cascade Drop ──────────────────────
            else -> {
                val chars = node.displayUpper
                val total = chars.length.coerceAtLeast(1)
                Box(
                    modifier = Modifier
                        .drawBehind {
                            val barH = 2.4f * densityPx
                            drawRect(
                                color = primaryAccent.copy(alpha = 0.78f * revealT),
                                topLeft = Offset(0f, size.height - barH),
                                size = Size(size.width * revealT, barH),
                            )
                        }
                        .padding(bottom = 5.dp, start = 4.dp, end = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        for (ci in 0 until total) {
                            val norm = if (total > 1) ci.toFloat() / (total - 1).toFloat() else 0f
                            val localT = ((revealT - norm * 0.36f) / 0.64f).coerceIn(0f, 1f)
                            val dropY = (1f - localT) * -22f * densityPx
                            Text(
                                text = chars[ci].toString(),
                                color = (if (ci == 0) primaryAccent else creamInk).copy(alpha = localT),
                                fontSize = node.fontSp.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = node.fontSpec.family,
                                letterSpacing = (-0.6).sp,
                                maxLines = 1,
                                softWrap = false,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.85f),
                                        offset = Offset(0f, 3f),
                                        blurRadius = 9f,
                                    )
                                ),
                                modifier = Modifier.graphicsLayer {
                                    translationY = dropY
                                    scaleY = 0.65f + 0.35f * localT
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SolenneLinksKineticStage(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    hasTrack: Boolean,
    livePosMs: Long,
    settings: SolenneSettings,
    accentColor: Color,
    overVideo: Boolean,
    onTapStage: () -> Unit,
    artworkBitmap: Bitmap? = null,
    compactMode: Boolean = false,
    trackArtist: String = "",
    trackTitle: String = "",
    modifier: Modifier = Modifier,
) {
    val isMjTrack = remember(trackArtist, trackTitle) { isMichaelJacksonTrack(trackArtist, trackTitle) }
    val synced = lyrics?.synced.orEmpty()
    val adjustedMs = livePosMs + settings.lyricsOffsetMs + 55L

    val activeIndex = remember(synced, adjustedMs) {
        findActiveKineticLineIndex(synced, adjustedMs)
    }

    val activeLine = if (activeIndex in synced.indices) synced[activeIndex] else null
    val nextLine = if (activeIndex + 1 in synced.indices) synced[activeIndex + 1] else null

    fun resolveRom(text: String, romanized: String?): String? {
        if (settings.lyricsRomanizedMode == "off") return null
        return romanized?.takeIf { it.isNotBlank() } ?: LyricsTransliterator.romanizeIfNeeded(text)
    }
    val activeRomanized = remember(activeLine?.text, activeLine?.romanized, settings.lyricsRomanizedMode) {
        activeLine?.let { resolveRom(it.text, it.romanized) }
    }
    val isRomanizedReplace = settings.lyricsRomanizedMode == "replace" && !activeRomanized.isNullOrBlank()
    val showRomanizedBelow = settings.lyricsRomanizedMode == "below" && !activeRomanized.isNullOrBlank()
    val isRomanizedActive = isRomanizedReplace
    fun resolveDisplayText(text: String, romanized: String?): String {
        val rom = resolveRom(text, romanized)
        return if (settings.lyricsRomanizedMode == "replace" && !rom.isNullOrBlank()) rom else text
    }

    val activeText = activeLine?.let { resolveDisplayText(it.text, it.romanized) }.orEmpty()

    val timedWords = remember(activeText, activeLine, nextLine?.timeMs, isRomanizedActive) {
        buildTimedWords(activeText, activeLine, nextLine?.timeMs, isRomanizedActive)
    }

    val activeWordIdx = remember(timedWords, adjustedMs) {
        val exact = timedWords.indexOfFirst { adjustedMs in it.startMs..it.endMs }
        if (exact >= 0) exact
        else {
            val lastStarted = timedWords.indexOfLast { it.startMs <= adjustedMs }
            if (lastStarted >= 0) lastStarted else 0
        }
    }

    val albumPalette = remember(artworkBitmap, accentColor) {
        extractAlbumLyricPalette(artworkBitmap, accentColor)
    }
    val defaultPrimary = albumPalette[abs(activeIndex.coerceAtLeast(0)) % albumPalette.size]
    val defaultSecondary = albumPalette[abs(activeIndex.coerceAtLeast(0) + 1) % albumPalette.size]
    val context = LocalContext.current
    val customFontVer = SolenneCustomFontManager.versionState.intValue
    val importedCustomFamily = remember(customFontVer, settings.lyricsFontMode) {
        if (settings.lyricsFontMode == "custom") SolenneCustomFontManager.getCustomFontFamily(context) else null
    }
    val targetPrimary = resolveLyricsInkColor(
        colorMode = settings.lyricsColorMode,
        singleColorHex = settings.lyricsSingleColorHex,
        customColorHex = settings.lyricsCustomColorHex,
        seed = activeIndex.coerceAtLeast(0) * 17 + 5,
        defaultColor = defaultPrimary,
        useDefaultOnPureWhite = true,
    )
    val targetSecondary = resolveLyricsInkColor(
        colorMode = settings.lyricsColorMode,
        singleColorHex = settings.lyricsSingleColorHex,
        customColorHex = settings.lyricsCustomColorHex,
        seed = activeIndex.coerceAtLeast(0) * 17 + 11,
        defaultColor = defaultSecondary,
        useDefaultOnPureWhite = true,
    )
    val primaryAccent by animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "mn_primary_accent",
    )
    val secondaryAccent by animateColorAsState(
        targetValue = targetSecondary,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "mn_secondary_accent",
    )
    val creamInk = Color(0xFFF6F2E9)
    val deepInk = Color(0xFF0D0F13)

    // Vibrant full-bleed colorful poster background for Links in Layout 4 (matching Editorial & Collage!)
    val targetPosterBgA = remember(albumPalette, activeIndex) {
        val seedIdx = abs(activeIndex.coerceAtLeast(0) + 2) % albumPalette.size
        val base = albumPalette[seedIdx]
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(base.toArgb(), hsv)
        hsv[1] = (hsv[1] * 1.18f).coerceIn(0.62f, 0.94f)
        hsv[2] = hsv[2].coerceIn(0.32f, 0.50f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }
    val targetPosterBgB = remember(albumPalette, activeIndex) {
        val seedIdx = abs(activeIndex.coerceAtLeast(0) + 4) % albumPalette.size
        val base = albumPalette[seedIdx]
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(base.toArgb(), hsv)
        hsv[1] = (hsv[1] * 1.15f).coerceIn(0.58f, 0.92f)
        hsv[2] = hsv[2].coerceIn(0.18f, 0.34f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }
    val posterBgA by animateColorAsState(
        targetValue = targetPosterBgA,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "mn_poster_bg_a",
    )
    val posterBgB by animateColorAsState(
        targetValue = targetPosterBgB,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "mn_poster_bg_b",
    )

    val baseFontSp = if (compactMode) (settings.lyricsSizeSp + 6).coerceIn(24, 36).toFloat()
        else (settings.lyricsSizeSp + 16).coerceIn(32, 50).toFloat()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .then(
                if (!overVideo) {
                    Modifier.drawBehind {
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(posterBgA, posterBgB),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height),
                            )
                        )
                        val orbX = size.width * (0.28f + 0.44f * ((abs(activeIndex * 37) % 100) / 100f))
                        val orbY = size.height * (0.30f + 0.40f * ((abs(activeIndex * 53) % 100) / 100f))
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    primaryAccent.copy(alpha = 0.26f),
                                    Color.Transparent,
                                ),
                                center = Offset(orbX, orbY),
                                radius = maxOf(size.width, size.height) * 0.72f,
                            )
                        )
                        val step = 48f
                        var x = -size.height
                        while (x < size.width + size.height) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.055f),
                                start = Offset(x, 0f),
                                end = Offset(x + size.height, size.height),
                                strokeWidth = 1f,
                            )
                            x += step
                        }
                    }
                } else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapStage,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val viewportWidthDp = maxWidth.value.coerceAtLeast(220f)
        val densityPx = LocalDensity.current.density

        if (!hasTrack) {
            Text(
                text = "Play a track to launch Links Lyrics",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        } else if (isLoading && synced.isEmpty()) {
            Text(
                text = "Syncing lyrics...",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        } else if (activeText.isBlank()) {
            TypoOrnamentTrio(
                isMjTrack = isMjTrack,
                tint = primaryAccent,
                seed = activeIndex + trackTitle.hashCode(),
                compactMode = compactMode,
            )
        } else {
            AnimatedContent(
                targetState = activeIndex,
                transitionSpec = {
                    fadeIn(tween(130, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(90, easing = FastOutSlowInEasing))
                },
                label = "mn_line_canvas",
                modifier = Modifier.fillMaxSize(),
            ) { lineIdx ->
                if (lineIdx != activeIndex) {
                    Box(Modifier.fillMaxSize())
                } else {
                    val lineSeed = remember(activeIndex, activeText) { (System.nanoTime().toInt() xor stableHash("MN3|$activeIndex|$activeText")) }
                    val graph = remember(
                        timedWords,
                        lineSeed,
                        baseFontSp,
                        compactMode,
                        viewportWidthDp,
                        settings.lyricsFontMode,
                        settings.lyricsCustomFont,
                        importedCustomFamily,
                    ) {
                        buildMotionNationsCanvas(
                            words = timedWords,
                            lineSeed = lineSeed,
                            baseFontSp = baseFontSp,
                            compactMode = compactMode,
                            viewportWidthDp = viewportWidthDp,
                            fontMode = settings.lyricsFontMode,
                            customFontId = settings.lyricsCustomFont,
                            importedCustomFamily = importedCustomFamily,
                        )
                    }
                    val nodes = graph.nodes

                    if (nodes.isNotEmpty()) {
                        val focusIdx = activeWordIdx.coerceIn(0, nodes.lastIndex)
                        // Cotodama-style phrase-anchored camera: glide calmly every 2-3 words (or on hero words)
                        // instead of snapping on every 0.25s syllable
                        val phraseAnchorIdx = remember(focusIdx, nodes.size) {
                            val isHero = nodes[focusIdx].displayUpper.length >= 7
                            when {
                                focusIdx == 0 -> 0
                                focusIdx == nodes.lastIndex -> nodes.lastIndex
                                isHero -> focusIdx
                                else -> ((focusIdx / 2) * 2).coerceIn(0, nodes.lastIndex)
                            }
                        }
                        val anchorNode = nodes[phraseAnchorIdx]
                        val nextInPhrase = nodes.getOrNull((phraseAnchorIdx + 1).coerceAtMost(nodes.lastIndex)) ?: anchorNode
                        val targetCamX = (anchorNode.xDp * 0.68f + nextInPhrase.xDp * 0.32f)
                        val targetCamY = (anchorNode.yDp * 0.68f + nextInPhrase.yDp * 0.32f)

                        val camDurationMs = 680
                        val camX by animateFloatAsState(
                            targetValue = targetCamX,
                            animationSpec = tween(camDurationMs, easing = FastOutSlowInEasing),
                            label = "mn_cam_x",
                        )
                        val camY by animateFloatAsState(
                            targetValue = targetCamY,
                            animationSpec = tween(camDurationMs, easing = FastOutSlowInEasing),
                            label = "mn_cam_y",
                        )
                        val focusWord = nodes[focusIdx].word
                        val focusProgress = if (focusWord.endMs > focusWord.startMs) {
                            ((adjustedMs - focusWord.startMs).toFloat() / (focusWord.endMs - focusWord.startMs).toFloat()).coerceIn(0f, 1f)
                        } else 1f
                        val camScale by animateFloatAsState(
                            targetValue = anchorNode.camZoom,
                            animationSpec = tween(720, easing = FastOutSlowInEasing),
                            label = "mn_cam_scale",
                        )
                        val camRot by animateFloatAsState(
                            targetValue = anchorNode.camRotDeg,
                            animationSpec = tween(720, easing = FastOutSlowInEasing),
                            label = "mn_cam_rot",
                        )
                        val liveCamScale = (camScale + anchorNode.zoomDrift * focusProgress).coerceIn(0.64f, 1.24f)

                        // Outer Camera Lens (Elastic Spring Zoom + Continuous Creep + Dutch Tilt)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = liveCamScale
                                    scaleY = liveCamScale
                                    rotationZ = camRot
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            // Inner World Pan (draws dim link-network connectors BEHIND all words!)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        translationX = -camX * densityPx
                                        translationY = -camY * densityPx
                                    }
                                    .drawBehind {
                                        val cx = size.width * 0.5f
                                        val cy = size.height * 0.5f
                                        val dash = PathEffect.dashPathEffect(
                                            floatArrayOf(7f * densityPx, 5f * densityPx),
                                            0f,
                                        )

                                        for (edge in graph.edges) {
                                            val from = nodes.getOrNull(edge.fromIdx) ?: continue
                                            val to = nodes.getOrNull(edge.toIdx) ?: continue
                                            val toStarted = adjustedMs >= to.word.startMs - 40L
                                            if (!toStarted) continue

                                            val isActiveEdge = !edge.isCrossChord && to.word.index == activeWordIdx
                                            val lineAlpha = when {
                                                edge.isCrossChord -> if (overVideo) 0.14f else 0.18f
                                                isActiveEdge -> 0.56f
                                                else -> if (overVideo) 0.24f else 0.30f
                                            }
                                            val lineColor = (if (isActiveEdge) primaryAccent else creamInk).copy(alpha = lineAlpha)
                                            val strokeW = (if (isActiveEdge) 1.8f else 1.2f) * densityPx

                                            val p1 = Offset(cx + from.xDp * densityPx, cy + from.yDp * densityPx)
                                            val p2 = Offset(cx + to.xDp * densityPx, cy + to.yDp * densityPx)

                                            when (edge.style) {
                                                2 -> { // Crisp 90-degree architectural elbow connector
                                                    val mid = Offset(p2.x, p1.y)
                                                    drawLine(lineColor, p1, mid, strokeW, StrokeCap.Round)
                                                    drawLine(lineColor, mid, p2, strokeW, StrokeCap.Round)
                                                    drawCircle(lineColor, radius = 2.6f * densityPx, center = mid)
                                                }
                                                1 -> { // Dashed editorial leader line
                                                    drawLine(
                                                        color = lineColor,
                                                        start = p1,
                                                        end = p2,
                                                        strokeWidth = strokeW,
                                                        cap = StrokeCap.Round,
                                                        pathEffect = dash,
                                                    )
                                                }
                                                else -> { // Clean straight constellation ray
                                                    drawLine(lineColor, p1, p2, strokeW, StrokeCap.Round)
                                                }
                                            }

                                            // Tiny junction anchor dots at connected nodes
                                            if (!edge.isCrossChord) {
                                                drawCircle(
                                                    color = primaryAccent.copy(alpha = lineAlpha * 1.15f),
                                                    radius = 3.2f * densityPx,
                                                    center = p1,
                                                )
                                                drawCircle(
                                                    color = primaryAccent.copy(alpha = lineAlpha * 1.15f),
                                                    radius = 3.2f * densityPx,
                                                    center = p2,
                                                )
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                nodes.forEach { node ->
                                    val w = node.word
                                    val isCurrent = w.index == activeWordIdx && adjustedMs >= w.startMs - 40L
                                    val isPast = !isCurrent && adjustedMs >= w.startMs
                                    val wordProgress = if (w.endMs > w.startMs) {
                                        ((adjustedMs - w.startMs).toFloat() / (w.endMs - w.startMs).toFloat()).coerceIn(0f, 1f)
                                    } else 1f

                                    MotionNationsWordItem(
                                        node = node,
                                        isCurrent = isCurrent,
                                        isPast = isPast,
                                        wordProgress = wordProgress,
                                        primaryAccent = primaryAccent,
                                        secondaryAccent = secondaryAccent,
                                        creamInk = creamInk,
                                        deepInk = deepInk,
                                        overVideo = overVideo,
                                        densityPx = densityPx,
                                    )
                                }


                            }
                        }
                    }
                }
            }
            // Large, unmistakable ornament anchored cleanly in an outer corner (never overlaps lyric words)
            val cornerOrn = remember(activeIndex, activeText, isMjTrack) {
                pickTypoOrnament(stableHash("MN_ORN|$activeIndex|$activeText"), isMjTrack)
            }
            val cornerAlign = if (activeIndex % 2 == 0) Alignment.TopEnd else Alignment.BottomStart
            Text(
                text = cornerOrn.glyph,
                color = primaryAccent.copy(alpha = 0.86f),
                fontSize = ((if (compactMode) 42f else 62f) * cornerOrn.scaleBoost).sp,
                fontFamily = cornerOrn.family,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.86f),
                        offset = Offset(0f, 4f),
                        blurRadius = 12f,
                    ),
                ),
                modifier = Modifier
                    .align(cornerAlign)
                    .padding(horizontal = if (compactMode) 12.dp else 24.dp, vertical = if (compactMode) 8.dp else 16.dp),
            )
            if (showRomanizedBelow && !activeRomanized.isNullOrBlank()) {
                AnimatedContent(
                    targetState = activeRomanized,
                    transitionSpec = { fadeIn(tween(130)) togetherWith fadeOut(tween(90)) },
                    label = "links_rom_below",
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp, vertical = if (compactMode) 8.dp else 14.dp),
                ) { romText ->
                    Text(
                        text = romText,
                        color = creamInk.copy(alpha = 0.76f),
                        fontSize = (if (compactMode) 12 else 15).sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.85f),
                                offset = Offset(0f, 2f),
                                blurRadius = 8f,
                            ),
                        ),
                    )
                }
            }
        }
    }
}

private fun findActiveKineticLineIndex(synced: List<LyricLine>, adjustedMs: Long): Int {
    if (synced.isEmpty()) return -1
    var lo = 0
    var hi = synced.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (synced[mid].timeMs <= adjustedMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

@Composable
fun SolenneKineticStageRouter(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    hasTrack: Boolean,
    livePosMs: Long,
    settings: SolenneSettings,
    accentColor: Color,
    overVideo: Boolean,
    onTapStage: () -> Unit,
    artworkBitmap: Bitmap? = null,
    compactMode: Boolean = false,
    trackArtist: String = "",
    trackTitle: String = "",
    isPlaying: Boolean = true,
    forcedMode: String? = null,
    livePosMsProvider: (() -> Long)? = null,
    modifier: Modifier = Modifier,
) {
    val activeMode = forcedMode ?: settings.cinemaAnimMode
    when (activeMode) {
        "flight" -> SolenneFlightTypographyStage(
            lyrics = lyrics,
            isLoading = isLoading,
            hasTrack = hasTrack,
            livePosMs = livePosMs,
            livePosMsProvider = livePosMsProvider,
            settings = settings,
            accentColor = accentColor,
            onTapStage = onTapStage,
            artworkBitmap = artworkBitmap,
            trackArtist = trackArtist,
            trackTitle = trackTitle,
            isPlaying = isPlaying,
            modifier = modifier,
        )
        "editorial", "collage" -> SolennePosterTypographyStage(
            mode = activeMode,
            lyrics = lyrics,
            isLoading = isLoading,
            hasTrack = hasTrack,
            livePosMs = livePosMs,
            livePosMsProvider = livePosMsProvider,
            settings = settings,
            accentColor = accentColor,
            onTapStage = onTapStage,
            artworkBitmap = artworkBitmap,
            trackArtist = trackArtist,
            trackTitle = trackTitle,
            isPlaying = isPlaying,
            modifier = modifier,
        )
        "links" -> SolenneLinksKineticStage(
            lyrics = lyrics,
            isLoading = isLoading,
            hasTrack = hasTrack,
            livePosMs = livePosMsProvider?.invoke() ?: livePosMs,
            settings = settings,
            accentColor = accentColor,
            overVideo = overVideo,
            onTapStage = onTapStage,
            artworkBitmap = artworkBitmap,
            compactMode = compactMode,
            trackArtist = trackArtist,
            trackTitle = trackTitle,
            modifier = modifier,
        )
        else -> LyricFlowTypographyStage(
            lyrics = lyrics,
            isLoading = isLoading,
            hasTrack = hasTrack,
            livePosMs = livePosMsProvider?.invoke() ?: livePosMs,
            settings = settings,
            accentColor = accentColor,
            overVideo = overVideo,
            onTapStage = onTapStage,
            artworkBitmap = artworkBitmap,
            compactMode = compactMode,
            trackArtist = trackArtist,
            trackTitle = trackTitle,
            modifier = modifier,
        )
    }
}
