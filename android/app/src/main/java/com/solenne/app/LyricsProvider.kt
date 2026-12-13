package com.solenne.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class LyricWord(
    val startMs: Long,
    val endMs: Long,
    val charStart: Int,
    val charEnd: Int,
)

data class LyricLine(
    val timeMs: Long,
    val endMs: Long = 0L,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val romanized: String? = null,
)

data class LyricsResult(
    val synced: List<LyricLine> = emptyList(),
    val plain: List<String> = emptyList(),
    val source: String = "LRCLIB",
    val hasWordSync: Boolean = false,
) {
    val isEmpty: Boolean get() = synced.isEmpty() && plain.isEmpty()
}

/**
 * Multi-provider synced lyrics fetcher modeled on Morphe:
 * 1. LyricsPlus (Apple Music / Musixmatch / Spotify word-by-word syllable sync, 3 official mirrors)
 * 2. SimpMusic (YouTube Music / Hindi / Indie synced LRC)
 * 3. LRCLIB (exact /api/get + duration-matched /api/search fallback)
 */
class LyricsProvider(
    private val context: Context? = null,
) {
    private val diskCacheDir: File? by lazy {
        context?.let { File(it.filesDir, "lyrics_cache").apply { mkdirs() } }
    }
    private val http = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .callTimeout(4500, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    // Skip slow/dead LyricsPlus mirrors for 5 minutes so they never stall subsequent songs
    private val deadHostUntilMs = ConcurrentHashMap<String, Long>()

    private val cache = object : LinkedHashMap<String, LyricsResult>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsResult>?): Boolean {
            return size > 40
        }
    }

    private val lyricsPlusHosts = listOf(
        "https://lyricsplus.prjktla.my.id",
        "https://lyricsplus.binimum.org",
        "https://lyricsplus.prjktla.workers.dev",
    )

    fun getCachedLyrics(track: TrackInfo): LyricsResult? {
        val rawTitle = track.title.trim()
        if (rawTitle.isBlank()) return null
        val cacheKey = "${rawTitle.lowercase()}|${track.artist.trim().lowercase()}"
        synchronized(cache) {
            cache[cacheKey]?.let { return if (it.isEmpty) null else it }
        }
        return loadFromDiskCache(cacheKey)?.also { cached ->
            synchronized(cache) { cache[cacheKey] = cached }
        }
    }

    suspend fun fetchLyrics(track: TrackInfo): LyricsResult? = withContext(Dispatchers.IO) {
        val rawTitle = track.title.trim()
        if (rawTitle.isBlank()) return@withContext null

        val cacheKey = "${rawTitle.lowercase()}|${track.artist.trim().lowercase()}"
        synchronized(cache) {
            cache[cacheKey]?.let { return@withContext if (it.isEmpty) null else it }
        }

        // Persistent on-device disk cache (instant, 100% offline)
        loadFromDiskCache(cacheKey)?.let { cached ->
            synchronized(cache) { cache[cacheKey] = cached }
            return@withContext cached
        }

        val cleanTitle = cleanTrackTitle(rawTitle)
        val cleanArtist = cleanArtistName(track.artist)
        val cleanAlbum = track.album.trim()
        val durationSec = (track.durationMs / 1000L).toInt()

        // Race LyricsPlus (word-sync), LRCLIB (fast synced), and SimpMusic in parallel!
        // Never wait sequentially on a dead or slow mirror.
        val winner: LyricsResult? = coroutineScope {
            val lpDeferred = async(Dispatchers.IO) {
                runCatching { fetchLyricsPlusParallel(cleanTitle, cleanArtist, cleanAlbum, durationSec) }.getOrNull()
            }
            val lrcDeferred = async(Dispatchers.IO) {
                runCatching {
                    val exact = async(Dispatchers.IO) { fetchLrclibExact(cleanTitle, cleanArtist, cleanAlbum, durationSec) }
                    val search = async(Dispatchers.IO) { fetchLrclibSearch(cleanTitle, cleanArtist, durationSec) }
                    val ex = exact.await()
                    if (ex != null && ex.synced.isNotEmpty()) ex
                    else search.await()?.takeIf { it.synced.isNotEmpty() } ?: ex ?: search.await()
                }.getOrNull()
            }
            val simpDeferred = async(Dispatchers.IO) {
                runCatching { fetchSimpMusic(cleanTitle, cleanArtist, durationSec) }.getOrNull()
            }

            // Channel emits (providerId, result) as each finishes
            val ch = Channel<Pair<Int, LyricsResult?>>(3)
            val j1 = launch { ch.send(0 to lpDeferred.await()) }
            val j2 = launch { ch.send(1 to lrcDeferred.await()) }
            val j3 = launch { ch.send(2 to simpDeferred.await()) }

            var bestSynced: LyricsResult? = null
            var bestPlain: LyricsResult? = null
            var lpDone = false
            var received = 0

            while (received < 3) {
                val item = if (bestSynced != null && !lpDone) {
                    // We already have synced lyrics from LRCLIB/SimpMusic!
                    // Give LyricsPlus a tiny 450ms grace window for syllable-sync, then return instantly.
                    withTimeoutOrNull(450L) { ch.receive() } ?: break
                } else {
                    ch.receive()
                }
                received++
                val (pid, res) = item
                if (pid == 0) lpDone = true

                if (res != null && res.synced.isNotEmpty()) {
                    if (pid == 0 && res.hasWordSync) {
                        bestSynced = res
                        break // Best possible result (word-by-word sync), return immediately!
                    }
                    if (bestSynced == null || pid == 0) {
                        bestSynced = res
                    }
                    if (lpDone) break // Already have synced and LyricsPlus finished
                } else if (res != null && !res.isEmpty && bestPlain == null) {
                    bestPlain = res
                }
            }

            j1.cancel(); j2.cancel(); j3.cancel()
            lpDeferred.cancel(); lrcDeferred.cancel(); simpDeferred.cancel()
            ch.close()
            bestSynced ?: bestPlain
        }

        if (winner != null && !winner.isEmpty) {
            synchronized(cache) { cache[cacheKey] = winner }
            saveToDiskCache(cacheKey, winner)
            return@withContext winner
        }
        null
    }

    private suspend fun fetchLyricsPlusParallel(
        title: String,
        artist: String,
        album: String,
        durationSec: Int,
    ): LyricsResult? = coroutineScope {
        val now = System.currentTimeMillis()
        val healthy = lyricsPlusHosts.filter { (deadHostUntilMs[it] ?: 0L) <= now }
        val hosts = if (healthy.isNotEmpty()) healthy else lyricsPlusHosts

        val ch = Channel<Pair<Boolean, LyricsResult?>>(hosts.size)
        val jobs = hosts.map { host ->
            launch(Dispatchers.IO) {
                val sb = StringBuilder("$host/v1/ttml/get?title=${enc(title)}")
                if (artist.isNotBlank()) sb.append("&artist=").append(enc(artist))
                if (album.isNotBlank()) sb.append("&album=").append(enc(album))
                if (durationSec > 0) sb.append("&duration=").append(durationSec)

                val body = httpGet(
                    sb.toString(),
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
                )
                if (body == null) {
                    deadHostUntilMs[host] = System.currentTimeMillis() + 5L * 60_000L
                    ch.send(false to null)
                } else {
                    val parsed = parseLyricsPlusJson(body)
                    ch.send(true to parsed)
                }
            }
        }

        var winner: LyricsResult? = null
        for (i in hosts.indices) {
            val reply = withTimeoutOrNull(4500L) { ch.receive() } ?: break
            val res = reply.second
            if (res != null && !res.isEmpty) {
                winner = res
                break
            }
        }
        jobs.forEach { it.cancel() }
        ch.close()
        winner
    }

    /**
     * Parses local/embedded lyrics pushed directly from the Solenne PC daemon over LAN.
     * Supports both synced LRC timestamps and plain unsynced lyrics, with offline romanization.
     */
    fun parseLocalLyrics(
        syncedLrc: String?,
        plainRaw: String?,
        source: String = "Local File",
    ): LyricsResult? {
        val synced = if (!syncedLrc.isNullOrBlank()) parseLrc(syncedLrc) else emptyList()
        val plain = if (!plainRaw.isNullOrBlank()) {
            plainRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else emptyList()
        if (synced.isEmpty() && plain.isEmpty()) return null
        return LyricsResult(
            synced = synced,
            plain = plain,
            source = source.ifBlank { "Local File" },
            hasWordSync = false,
        )
    }

    private fun diskCacheFile(cacheKey: String): File? {
        val dir = diskCacheDir ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(cacheKey.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
        return File(dir, "$hex.json")
    }

    private fun loadFromDiskCache(cacheKey: String): LyricsResult? {
        val file = diskCacheFile(cacheKey) ?: return null
        if (!file.isFile) return null
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val source = obj.optString("source", "Offline Cache")
            val hasWordSync = obj.optBoolean("hasWordSync", false)

            val synced = mutableListOf<LyricLine>()
            val syncedArr = obj.optJSONArray("synced")
            if (syncedArr != null) {
                for (i in 0 until syncedArr.length()) {
                    val item = syncedArr.optJSONObject(i) ?: continue
                    val words = mutableListOf<LyricWord>()
                    val wordsArr = item.optJSONArray("words")
                    if (wordsArr != null) {
                        for (w in 0 until wordsArr.length()) {
                            val wo = wordsArr.optJSONObject(w) ?: continue
                            words.add(
                                LyricWord(
                                    startMs = wo.optLong("s", 0L),
                                    endMs = wo.optLong("e", 0L),
                                    charStart = wo.optInt("cs", 0),
                                    charEnd = wo.optInt("ce", 0),
                                ),
                            )
                        }
                    }
                    val rom = item.optString("rom", "").ifBlank { null }
                    synced.add(
                        LyricLine(
                            timeMs = item.optLong("t", 0L),
                            endMs = item.optLong("e", 0L),
                            text = item.optString("x", ""),
                            words = words,
                            romanized = rom,
                        ),
                    )
                }
            }

            val plain = mutableListOf<String>()
            val plainArr = obj.optJSONArray("plain")
            if (plainArr != null) {
                for (i in 0 until plainArr.length()) {
                    val line = plainArr.optString(i, "").trim()
                    if (line.isNotEmpty()) plain.add(line)
                }
            }

            val res = LyricsResult(
                synced = synced,
                plain = plain,
                source = source,
                hasWordSync = hasWordSync,
            )
            if (res.isEmpty) null else res
        }.getOrNull()
    }

    private fun saveToDiskCache(cacheKey: String, result: LyricsResult) {
        if (result.isEmpty) return
        val file = diskCacheFile(cacheKey) ?: return
        runCatching {
            val obj = JSONObject()
                .put("source", result.source)
                .put("hasWordSync", result.hasWordSync)

            val syncedArr = JSONArray()
            for (line in result.synced) {
                val lo = JSONObject()
                    .put("t", line.timeMs)
                    .put("e", line.endMs)
                    .put("x", line.text)
                if (!line.romanized.isNullOrBlank()) {
                    lo.put("rom", line.romanized)
                }
                if (line.words.isNotEmpty()) {
                    val wa = JSONArray()
                    for (w in line.words) {
                        wa.put(
                            JSONObject()
                                .put("s", w.startMs)
                                .put("e", w.endMs)
                                .put("cs", w.charStart)
                                .put("ce", w.charEnd),
                        )
                    }
                    lo.put("words", wa)
                }
                syncedArr.put(lo)
            }
            obj.put("synced", syncedArr)

            val plainArr = JSONArray()
            for (p in result.plain) plainArr.put(p)
            obj.put("plain", plainArr)

            file.writeText(obj.toString(), Charsets.UTF_8)

            // Keep disk cache tidy (max 250 tracks)
            val dir = diskCacheDir
            if (dir != null) {
                val files = dir.listFiles()
                if (files != null && files.size > 250) {
                    files.sortedBy { it.lastModified() }
                        .take(files.size - 220)
                        .forEach { it.delete() }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // PROVIDER 1: LyricsPlus (Word-by-Word Syllable Sync)
    // -------------------------------------------------------------------------
    private fun fetchLyricsPlus(
        title: String,
        artist: String,
        album: String,
        durationSec: Int,
    ): LyricsResult? {
        for (host in lyricsPlusHosts) {
            val sb = StringBuilder("$host/v1/ttml/get?title=${enc(title)}")
            if (artist.isNotBlank()) sb.append("&artist=").append(enc(artist))
            if (album.isNotBlank()) sb.append("&album=").append(enc(album))
            if (durationSec > 0) sb.append("&duration=").append(durationSec)

            val body = httpGet(
                sb.toString(),
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            ) ?: continue

            val parsed = parseLyricsPlusJson(body)
            if (parsed != null && !parsed.isEmpty) return parsed
        }
        return null
    }

    private fun parseLyricsPlusJson(body: String): LyricsResult? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val arr = root.optJSONArray("lyrics") ?: return null
        if (arr.length() == 0) return null

        val synced = ArrayList<LyricLine>(arr.length())
        var anyWords = false

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val lineTime = item.optLong("time", -1L)
            val lineDur = item.optLong("duration", 0L)
            val lineEnd = if (lineTime >= 0L && lineDur > 0L) lineTime + lineDur else 0L
            val syllabus = item.optJSONArray("syllabus")

            if (syllabus != null && syllabus.length() > 0 && lineTime >= 0L) {
                val words = ArrayList<LyricWord>(syllabus.length())
                val sb = StringBuilder()

                for (s in 0 until syllabus.length()) {
                    val syl = syllabus.optJSONObject(s) ?: continue
                    if (syl.optBoolean("isBackground", false)) continue
                    val rawWord = syl.optString("text", "")
                    if (rawWord.isEmpty()) continue

                    val wStart = syl.optLong("time", lineTime)
                    val wDur = syl.optLong("duration", 0L).coerceAtLeast(60L)
                    val wEnd = wStart + wDur

                    val charStart = sb.length
                    sb.append(rawWord)
                    val charEnd = sb.length
                    if (rawWord.isNotBlank()) {
                        words.add(LyricWord(wStart, wEnd, charStart, charEnd))
                    }
                }

                val fullText = sb.toString().trim()
                if (fullText.isNotEmpty()) {
                    // Trim leading spaces offset if any
                    val leadTrim = sb.length - sb.toString().trimStart().length
                    val adjustedWords = if (leadTrim > 0) {
                        words.map { w ->
                            LyricWord(
                                startMs = w.startMs,
                                endMs = w.endMs,
                                charStart = (w.charStart - leadTrim).coerceIn(0, fullText.length),
                                charEnd = (w.charEnd - leadTrim).coerceIn(0, fullText.length),
                            )
                        }
                    } else {
                        words.map { w ->
                            w.copy(
                                charStart = w.charStart.coerceIn(0, fullText.length),
                                charEnd = w.charEnd.coerceIn(0, fullText.length),
                            )
                        }
                    }
                    if (adjustedWords.size >= 2) anyWords = true
                    val nativeRom = extractLyricsPlusRomanized(item)
                    val rom = nativeRom ?: LyricsTransliterator.romanizeIfNeeded(fullText)
                    synced.add(LyricLine(timeMs = lineTime, endMs = lineEnd, text = fullText, words = adjustedWords, romanized = rom))
                }
            } else {
                val rawText = item.optString("text", "").trim()
                if (rawText.isNotEmpty() && lineTime >= 0L) {
                    val nativeRom = extractLyricsPlusRomanized(item)
                    val rom = nativeRom ?: LyricsTransliterator.romanizeIfNeeded(rawText)
                    synced.add(LyricLine(timeMs = lineTime, endMs = lineEnd, text = rawText, romanized = rom))
                }
            }
        }

        if (synced.isEmpty()) return null
        synced.sortBy { it.timeMs }
        return LyricsResult(synced = synced, source = "LyricsPlus", hasWordSync = anyWords)
    }

    // -------------------------------------------------------------------------
    // PROVIDER 2: SimpMusic (YouTube Music / Hindi / Indie Synced LRC)
    // -------------------------------------------------------------------------
    private fun fetchSimpMusic(title: String, artist: String, durationSec: Int): LyricsResult? {
        val query = if (artist.isNotBlank()) "$title $artist" else title
        val searchUrl = "https://api-lyrics.simpmusic.org/v1/search?q=${enc(query)}&limit=8"
        val searchBody = httpGet(searchUrl, "SimpMusicLyrics/1.0") ?: return null
        val root = runCatching { JSONObject(searchBody) }.getOrNull() ?: return null
        val data = root.optJSONArray("data") ?: return null
        if (data.length() == 0) return null

        val normTitle = normalizeForCompare(title)
        val normArtist = normalizeForCompare(artist)

        var bestVideoId: String? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until data.length()) {
            val entry = data.optJSONObject(i) ?: continue
            val vid = entry.optString("videoId", "").trim()
            if (vid.isEmpty()) continue
            val eTitle = normalizeForCompare(entry.optString("title", ""))
            val eArtist = normalizeForCompare(entry.optString("artist", ""))
            val eDur = entry.optLong("durationSeconds", 0L).toInt()

            var score = 0
            if (eTitle == normTitle) score += 80
            else if (eTitle.contains(normTitle) || normTitle.contains(eTitle)) score += 45
            if (normArtist.isNotBlank() && (eArtist.contains(normArtist) || normArtist.contains(eArtist))) score += 40
            if (durationSec > 0 && eDur > 0) {
                val diff = abs(durationSec - eDur)
                score += when {
                    diff <= 3 -> 40
                    diff <= 8 -> 20
                    diff <= 15 -> 0
                    else -> -40
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestVideoId = vid
            }
        }

        if (bestVideoId == null || bestScore < 35) return null

        val lyricsBody = httpGet("https://api-lyrics.simpmusic.org/v1/${enc(bestVideoId)}", "SimpMusicLyrics/1.0")
            ?: return null
        val lRoot = runCatching { JSONObject(lyricsBody) }.getOrNull() ?: return null
        val entries = lRoot.optJSONArray("data") ?: return null

        var bestPlain: List<String> = emptyList()
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val syncedRaw = entry.optString("syncedLyrics", "").trim()
            if (syncedRaw.isNotEmpty() && syncedRaw != "null") {
                val lines = parseLrc(decodeHtmlEntities(syncedRaw))
                if (lines.isNotEmpty()) {
                    return LyricsResult(synced = lines, source = "SimpMusic", hasWordSync = false)
                }
            }
            val plainRaw = entry.optString("plainLyrics", "").trim()
            if (bestPlain.isEmpty() && plainRaw.isNotEmpty() && plainRaw != "null") {
                bestPlain = decodeHtmlEntities(plainRaw).lines().map { it.trim() }.filter { it.isNotEmpty() }
            }
        }
        return if (bestPlain.isNotEmpty()) LyricsResult(plain = bestPlain, source = "SimpMusic") else null
    }

    // -------------------------------------------------------------------------
    // PROVIDER 3: LRCLIB (Exact + Duration-Matched Search Fallback)
    // -------------------------------------------------------------------------
    private fun fetchLrclibExact(
        title: String,
        artist: String,
        album: String,
        durationSec: Int,
    ): LyricsResult? {
        if (artist.isBlank()) return null
        val sb = StringBuilder("https://lrclib.net/api/get?track_name=")
            .append(enc(title))
            .append("&artist_name=").append(enc(artist))
        if (album.isNotBlank()) sb.append("&album_name=").append(enc(album))
        if (durationSec > 0) sb.append("&duration=").append(durationSec)

        val body = httpGet(sb.toString()) ?: return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return parseLrclibObject(obj)
    }

    private fun fetchLrclibSearch(title: String, artist: String, durationSec: Int): LyricsResult? {
        val query = if (artist.isNotBlank()) "$title $artist" else title
        val url = "https://lrclib.net/api/search?q=${enc(query)}"
        val body = httpGet(url) ?: return null
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        if (arr.length() == 0) return null

        val normTitle = normalizeForCompare(title)
        val normArtist = normalizeForCompare(artist)

        var bestObj: JSONObject? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val hasSynced = !obj.optString("syncedLyrics", "").isNullOrBlank()
            val hasPlain = !obj.optString("plainLyrics", "").isNullOrBlank()
            if (!hasSynced && !hasPlain) continue

            val tName = normalizeForCompare(obj.optString("trackName", ""))
            val aName = normalizeForCompare(obj.optString("artistName", ""))
            val dur = obj.optDouble("duration", -1.0).toInt()

            var score = 0
            if (hasSynced) score += 120 else score += 20
            if (tName == normTitle) score += 60
            else if (tName.contains(normTitle) || normTitle.contains(tName)) score += 30
            if (normArtist.isNotBlank()) {
                if (aName.contains(normArtist) || normArtist.contains(aName)) score += 40
            }
            if (durationSec > 0 && dur > 0) {
                val diff = abs(durationSec - dur)
                score += when {
                    diff <= 3 -> 45
                    diff <= 8 -> 20
                    diff <= 15 -> 0
                    else -> -40
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestObj = obj
            }
        }

        return bestObj?.let { parseLrclibObject(it) }
    }

    private fun parseLrclibObject(obj: JSONObject): LyricsResult? {
        val syncedRaw = obj.optString("syncedLyrics", "").trim()
        val plainRaw = obj.optString("plainLyrics", "").trim()
        val synced = if (syncedRaw.isNotEmpty() && syncedRaw != "null") parseLrc(syncedRaw) else emptyList()
        val plain = if (plainRaw.isNotEmpty() && plainRaw != "null") {
            plainRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else emptyList()
        if (synced.isEmpty() && plain.isEmpty()) return null
        return LyricsResult(synced = synced, plain = plain, source = "LRCLIB", hasWordSync = false)
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val tagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        val out = mutableListOf<LyricLine>()
        for (line in raw.lines()) {
            val matches = tagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(tagRegex, "").trim()
            if (text.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracStr = m.groupValues[3]
                val ms = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                out.add(
                    LyricLine(
                        timeMs = min * 60_000L + sec * 1000L + ms,
                        text = text,
                        romanized = LyricsTransliterator.romanizeIfNeeded(text),
                    ),
                )
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun decodeHtmlEntities(s: String): String {
        return s
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun httpGet(
        url: String,
        userAgent: String = "Solenne/2.6 (https://github.com/omkarnub/Solenne)",
    ): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun extractLyricsPlusRomanized(item: JSONObject): String? {
        val direct = item.optString("romanized", "").trim()
            .ifEmpty { item.optString("transliteration", "").trim() }
            .ifEmpty { item.optString("transliteratedText", "").trim() }
        if (direct.isNotEmpty() && direct != "null") return direct
        val transObj = item.optJSONObject("transliteration")
        if (transObj != null) {
            val t = transObj.optString("text", "").trim()
            if (t.isNotEmpty() && t != "null") return t
        }
        return null
    }

    private fun cleanTrackTitle(raw: String): String = raw
        .replace(Regex("""\.(mp3|flac|m4a|wav|ogg|opus|aac|wma|mp4|mkv|webm|avi)$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""^\s*\d{1,3}\s*[-._]\s*"""), "")
        .replace(Regex("""\s*[\(\[](official|lyric|lyrics|audio|music\s*video|video|hd|4k|hq|visualizer|full\s*song|from\s*"[^"]*")[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*[\(\[](feat\.?|ft\.?|featuring)\s+[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+(feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*\|.*$"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun cleanArtistName(raw: String): String = raw
        .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
        .split(",", "&", " x ", " X ", " feat. ", " ft. ")
        .firstOrNull()
        ?.trim()
        .orEmpty()

    private fun normalizeForCompare(s: String): String = s
        .lowercase()
        .replace(Regex("""[^a-z0-9\u0900-\u097f]+"""), " ")
        .trim()
}


/**
 * Lightweight offline romanizer for Devanagari (Hindi/Marathi/Punjabi-Devanagari -> Hinglish),
 * Hangul (Korean -> Revised Romanization), and Hiragana/Katakana (Japanese -> Romaji).
 * Returns null if the line is already Latin script so zero extra text is shown on English songs.
 */
object LyricsTransliterator {
    fun romanizeIfNeeded(input: String): String? {
        var hasDevanagari = false
        var hasHangul = false
        var hasKana = false
        for (ch in input) {
            when (ch.code) {
                in 0x0900..0x097F -> hasDevanagari = true
                in 0xAC00..0xD7A3 -> hasHangul = true
                in 0x3040..0x30FF -> hasKana = true
            }
        }
        if (!hasDevanagari && !hasHangul && !hasKana) return null

        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val code = ch.code
            when {
                code in 0x0900..0x097F -> {
                    val consumed = appendDevanagari(input, i, sb)
                    i += consumed
                }
                code in 0xAC00..0xD7A3 -> {
                    appendHangul(ch, sb)
                    i++
                }
                code in 0x3040..0x30FF -> {
                    val consumed = appendKana(input, i, sb)
                    i += consumed
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        val out = sb.toString().replace(Regex("""\s+"""), " ").trim()
        return if (out.isNotEmpty() && out != input) out else null
    }

    private val devVowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
        'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e",
        'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
    )

    private val devMatras = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "ee", 'ु' to "u",
        'ू' to "oo", 'ृ' to "ri", 'े' to "e", 'ै' to "ai",
        'ो' to "o", 'ौ' to "au", 'ॅ' to "e", 'ॉ' to "o",
    )

    private val devConsonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        'क़' to "q", 'ख़' to "kh", 'ग़' to "gh", 'ज़' to "z",
        'ड़' to "r", 'ढ़' to "rh", 'फ़' to "f",
    )

    private fun appendDevanagari(s: String, idx: Int, sb: StringBuilder): Int {
        val ch = s[idx]
        val next = s.getOrNull(idx + 1)
        if (ch == 'ं' || ch == 'ँ') {
            sb.append("n")
            return 1
        }
        if (ch == 'ः') {
            sb.append("h")
            return 1
        }
        if (ch == '।' || ch == '॥') {
            sb.append(" ")
            return 1
        }
        devVowels[ch]?.let {
            sb.append(it)
            return 1
        }
        devConsonants[ch]?.let { base ->
            var baseSound = base
            var step = 1
            if (s.getOrNull(idx + step) == '़') { // Nukta
                baseSound = when (ch) {
                    'क' -> "q"
                    'ख' -> "kh"
                    'ग' -> "gh"
                    'ज' -> "z"
                    'ड' -> "r"
                    'ढ' -> "rh"
                    'फ' -> "f"
                    else -> baseSound
                }
                step++
            }
            val after = s.getOrNull(idx + step)
            when {
                after == '्' -> { // Halant / Virama (suppress inherent 'a')
                    sb.append(baseSound)
                    return step + 1
                }
                after != null && devMatras.containsKey(after) -> {
                    sb.append(baseSound).append(devMatras[after])
                    return step + 1
                }
                else -> {
                    // Hindi schwa deletion at word end
                    val isWordEnd = after == null || after.isWhitespace() || after !in 'ऀ'..'ॿ'
                    sb.append(baseSound)
                    if (!isWordEnd) sb.append("a")
                    return step
                }
            }
        }
        if (next == null && devMatras.containsKey(ch)) {
            sb.append(devMatras[ch])
        }
        return 1
    }

    private val hangulChoseong = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h",
    )
    private val hangulJungseong = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i",
    )
    private val hangulJongseong = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t", "l", "l", "l", "l", "l", "l", "l", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t",
    )

    private fun appendHangul(ch: Char, sb: StringBuilder) {
        val code = ch.code - 0xAC00
        val cho = code / (21 * 28)
        val jung = (code % (21 * 28)) / 28
        val jong = code % 28
        sb.append(hangulChoseong[cho]).append(hangulJungseong[jung]).append(hangulJongseong[jong])
    }

    private val kanaMap = mapOf(
        'あ' to "a", 'い' to "i", 'う' to "u", 'え' to "e", 'お' to "o",
        'か' to "ka", 'き' to "ki", 'く' to "ku", 'け' to "ke", 'こ' to "ko",
        'さ' to "sa", 'し' to "shi", 'す' to "su", 'せ' to "se", 'そ' to "so",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'な' to "na", 'に' to "ni", 'ぬ' to "nu", 'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi", 'ふ' to "fu", 'へ' to "he", 'ほ' to "ho",
        'ま' to "ma", 'み' to "mi", 'む' to "mu", 'め' to "me", 'も' to "mo",
        'や' to "ya", 'ゆ' to "yu", 'よ' to "yo",
        'ら' to "ra", 'り' to "ri", 'る' to "ru", 'れ' to "re", 'ろ' to "ro",
        'わ' to "wa", 'を' to "wo", 'ん' to "n",
        'が' to "ga", 'ぎ' to "gi", 'ぐ' to "gu", 'げ' to "ge", 'ご' to "go",
        'ざ' to "za", 'じ' to "ji", 'ず' to "zu", 'ぜ' to "ze", 'ぞ' to "zo",
        'だ' to "da", 'ぢ' to "ji", 'づ' to "zu", 'で' to "de", 'ど' to "do",
        'ば' to "ba", 'び' to "bi", 'ぶ' to "bu", 'べ' to "be", 'ぼ' to "bo",
        'ぱ' to "pa", 'ぴ' to "pi", 'ぷ' to "pu", 'ぺ' to "pe", 'ぽ' to "po",
        'ぁ' to "a", 'ぃ' to "i", 'ぅ' to "u", 'ぇ' to "e", 'ぉ' to "o",
        'ゃ' to "ya", 'ゅ' to "yu", 'ょ' to "yo",
    )

    private fun toHiragana(ch: Char): Char {
        return if (ch.code in 0x30A1..0x30F6) (ch.code - 0x60).toChar() else ch
    }

    private fun appendKana(s: String, idx: Int, sb: StringBuilder): Int {
        val h = toHiragana(s[idx])
        if (h == 'ー') {
            if (sb.isNotEmpty()) sb.append(sb.last())
            return 1
        }
        if (h == 'っ') {
            val nextH = s.getOrNull(idx + 1)?.let { toHiragana(it) }
            val nextRom = nextH?.let { kanaMap[it] }
            if (!nextRom.isNullOrEmpty()) sb.append(nextRom[0])
            return 1
        }
        val nextH = s.getOrNull(idx + 1)?.let { toHiragana(it) }
        if (nextH == 'ゃ' || nextH == 'ゅ' || nextH == 'ょ') {
            val base = kanaMap[h]
            val small = kanaMap[nextH]
            if (base != null && small != null && base.length >= 2) {
                val stem = if (base == "shi") "sh" else if (base == "chi") "ch" else if (base == "ji") "j" else base.dropLast(1)
                sb.append(stem).append(if (stem in listOf("sh", "ch", "j")) small.drop(1) else small)
                return 2
            }
        }
        kanaMap[h]?.let { sb.append(it) } ?: sb.append(s[idx])
        return 1
    }
}
