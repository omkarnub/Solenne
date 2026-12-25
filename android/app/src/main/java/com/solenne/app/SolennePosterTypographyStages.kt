package com.solenne.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.res.ResourcesCompat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// ══════════════════════════════════════════════════════════════════════════════
//  Solenne Layout 4 Poster Typography Stages (v59)
//  1. Editorial ("editorial") — 10 full-bleed warm paper / zine kinetic scenes
//  2. Collage   ("collage")   — 10 full-bleed bold poster / 3D sticker scenes
//  Zero WebView, zero background video, zero setShadowLayer GPU stalls,
//  capped 3D extrusion, dedicated kinetic pause/interlude stages (no frozen
//  stripes!), smooth editorial glide exits (no jarring zoom-up!), dynamic
//  album-art + static color support, multi-script safety, & large ornaments.
// ══════════════════════════════════════════════════════════════════════════════

internal object PosterTypefaceCache {
    private val cache = ConcurrentHashMap<Int, Typeface>()

    fun get(context: Context, resId: Int): Typeface {
        cache[resId]?.let { return it }
        val tf = runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        cache[resId] = tf
        return tf
    }

    fun resolveDisplayResId(fontId: String): Int = when (fontId) {
        "one_up" -> R.font.typo_1up
        "just_another_hand" -> R.font.typo_just_another_hand
        "losing_grip" -> R.font.typo_losing_grip
        "opera_lyrics_smooth" -> R.font.typo_opera_lyrics_smooth
        "victory_striker" -> R.font.typo_victory_striker_sans
        "milker" -> R.font.typo_milker
        "instrument_serif_italic", "chopin_script" -> R.font.typo_instrument_serif_italic
        else -> R.font.typo_poppins_black
    }
}

private data class PosterLineData(
    val startMs: Long,
    val durationMs: Long,
    val words: List<String>,
    val fullText: String,
    val isLatin: Boolean,
    val editorialTpl: String,
    val collageTpl: String,
)

private fun findActivePosterLineIndex(lines: List<PosterLineData>, ms: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].startMs <= ms) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

private data class EditorialColors(
    val bg: Int,
    val ink: Int,
    val accent: Int,
    val pale: Int,
)

private data class CollageColors(
    val bg: Int,
    val bgLight: Int,
    val dark: Int,
    val light: Int,
    val spark: Int,
)

private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)
private fun prog(u: Float, s: Float, d: Float = 350f): Float = clamp01((u - s) / d.coerceAtLeast(1f))
private fun easeOutExpo(v: Float): Float = if (v >= 1f) 1f else 1f - 2f.pow(-10f * v)
private fun easeInOutCubic(v: Float): Float = if (v < 0.5f) 4f * v * v * v else 1f - (-2f * v + 2f).pow(3) / 2f
private fun easeOutBack(v: Float): Float = 1f + 2.4f * (v - 1f).pow(3) + 1.4f * (v - 1f).pow(2)
private fun pMod(a: Float, m: Float): Float = if (m <= 0f) 0f else ((a % m) + m) % m
private fun pModInt(a: Int, m: Int): Int = if (m <= 0) 0 else ((a % m) + m) % m
private fun wave(tMs: Float, i: Float = 0f, sp: Float = 420f, amp: Float = 1f): Float =
    sin(tMs / sp + i * 0.9f) * amp

/**
 * Estimates a natural musical beat interval (ms) from the track's synced lyric cadence
 * so Beat Jump adapts to slow ballads (~75 BPM) vs fast tracks (~150 BPM) instead of a fixed 120 BPM.
 */
private fun estimateTrackBeatMs(lines: List<PosterLineData>): Float {
    if (lines.size < 4) return 500f
    val intervals = ArrayList<Float>(lines.size * 2)
    for (i in 0 until lines.size - 1) {
        val gap = (lines[i + 1].startMs - lines[i].startMs).toFloat()
        if (gap in 600f..8000f) {
            // Fold phrase/bar interval into musical beat range (375ms = 160 BPM .. 820ms = 73 BPM)
            var b = gap
            while (b > 820f) b *= 0.5f
            while (b < 375f) b *= 2f
            if (b in 375f..820f) intervals.add(b)
        }
    }
    if (intervals.size < 3) return 500f
    intervals.sort()
    val mid = intervals[intervals.size / 2]
    return mid.coerceIn(375f, 820f)
}

private fun beatPulse(tMs: Float, beatMs: Float = 500f): Float {
    val frac = 1f - pMod(tMs, beatMs) / beatMs
    return frac * frac * frac
}

private fun blendArgb(c1: Int, c2: Int, ratio: Float): Int {
    val t = ratio.coerceIn(0f, 1f)
    val r1 = (c1 shr 16) and 0xFF
    val g1 = (c1 shr 8) and 0xFF
    val b1 = c1 and 0xFF
    val r2 = (c2 shr 16) and 0xFF
    val g2 = (c2 shr 8) and 0xFF
    val b2 = c2 and 0xFF
    val r = (r1 + (r2 - r1) * t).roundToInt().coerceIn(0, 255)
    val g = (g1 + (g2 - g1) * t).roundToInt().coerceIn(0, 255)
    val b = (b1 + (b2 - b1) * t).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

private fun withAlphaArgb(argb: Int, alpha01: Float): Int {
    val a = (alpha01.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return (a shl 24) or (argb and 0x00FFFFFF)
}

private fun resolveEditorialColors(
    settings: SolenneSettings,
    albumPalette: List<Color>,
    fallbackAccent: Color,
): EditorialColors {
    val defaultBg = 0xFFFDFBE3.toInt()
    val defaultInk = 0xFF6F6E87.toInt()
    val defaultAccent = 0xFFB9BB8A.toInt()
    val defaultPale = 0xFFE2E1BF.toInt()

    // Always-dynamic album-art palette: pick the richest saturated swatch from the cover
    val candidates = (albumPalette + fallbackAccent)
    val bestSwatch = candidates.maxByOrNull { c ->
        val h = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), h)
        h[1] * (0.45f + 0.55f * h[2])
    } ?: return EditorialColors(defaultBg, defaultInk, defaultAccent, defaultPale)

    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(bestSwatch.toArgb(), hsv)
    if (hsv[1] < 0.10f) {
        return EditorialColors(defaultBg, defaultInk, defaultAccent, defaultPale)
    }

    // Secondary album color for vivid editorial accents (falls back to warm analogous shift)
    val secondSwatch = candidates.firstOrNull { c ->
        val h2 = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), h2)
        val dh = kotlin.math.abs(h2[0] - hsv[0]).let { d -> minOf(d, 360f - d) }
        h2[1] >= 0.20f && dh >= 26f
    }
    val accHsv = FloatArray(3)
    if (secondSwatch != null) {
        android.graphics.Color.colorToHSV(secondSwatch.toArgb(), accHsv)
        accHsv[1] = accHsv[1].coerceIn(0.56f, 0.88f)
        accHsv[2] = accHsv[2].coerceIn(0.54f, 0.74f)
    } else {
        accHsv[0] = (hsv[0] + 38f) % 360f
        accHsv[1] = (hsv[1] * 0.95f).coerceIn(0.54f, 0.84f)
        accHsv[2] = 0.66f
    }

    // Unmistakably colorful editorial poster paper + rich album-tinted ink & vivid accent
    val paperHsv = floatArrayOf(hsv[0], (hsv[1] * 0.42f).coerceIn(0.20f, 0.36f), 0.95f)
    val paperBg = android.graphics.Color.HSVToColor(paperHsv)
    val inkHsv = floatArrayOf(hsv[0], (hsv[1] * 0.92f).coerceIn(0.52f, 0.84f), 0.28f)
    val inkArgb = android.graphics.Color.HSVToColor(inkHsv)
    val accentArgb = android.graphics.Color.HSVToColor(accHsv)
    val paleArgb = blendArgb(accentArgb, paperBg, 0.46f)
    return EditorialColors(bg = paperBg, ink = inkArgb, accent = accentArgb, pale = paleArgb)
}

private fun resolveCollageColors(
    settings: SolenneSettings,
    albumPalette: List<Color>,
    fallbackAccent: Color,
): CollageColors {
    val classicGreen = 0xFF00802F.toInt()
    val bestSwatch = (albumPalette + fallbackAccent).maxByOrNull { c ->
        val h = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), h)
        h[1] * (0.45f + 0.55f * h[2])
    } ?: fallbackAccent
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(bestSwatch.toArgb(), hsv)

    val bgArgb = if (hsv[1] < 0.10f) {
        classicGreen
    } else {
        val posterHsv = floatArrayOf(hsv[0], hsv[1].coerceIn(0.62f, 0.94f), hsv[2].coerceIn(0.36f, 0.56f))
        android.graphics.Color.HSVToColor(posterHsv)
    }
    val bgLight = blendArgb(bgArgb, 0xFFFFFFFF.toInt(), 0.22f)
    val sparkHsv = floatArrayOf((hsv[0] + 150f) % 360f, 0.78f, 0.96f)
    val spark = android.graphics.Color.HSVToColor(sparkHsv)
    return CollageColors(
        bg = bgArgb,
        bgLight = bgLight,
        dark = 0xFF0C0C0C.toInt(),
        light = 0xFFFFFFFF.toInt(),
        spark = spark,
    )
}

private fun splitRows(words: List<String>, maxRows: Int): List<String> {
    if (words.isEmpty()) return emptyList()
    if (words.size <= maxRows) return words
    val out = ArrayList<String>(maxRows)
    var i = 0
    for (r in 0 until maxRows) {
        val remaining = words.size - i
        val slots = maxRows - r
        val take = (remaining + slots - 1) / slots
        out.add(words.subList(i, (i + take).coerceAtMost(words.size)).joinToString(" "))
        i += take
    }
    return out
}

private fun splitKeyword(words: List<String>): Triple<String, String, String> {
    if (words.isEmpty()) return Triple("", "", "")
    var k = 0
    for (i in words.indices) {
        if (words[i].length >= words[k].length) k = i
    }
    val before = if (k > 0) words.subList(0, k).joinToString(" ") else ""
    val key = words[k]
    val after = if (k + 1 < words.size) words.subList(k + 1, words.size).joinToString(" ") else ""
    return Triple(before, key, after)
}

private fun buildPosterLines(
    synced: List<LyricLine>,
    romanizedMode: String,
): List<PosterLineData> {
    if (synced.isEmpty()) return emptyList()
    val editorialCycle = listOf("stack", "split", "bars", "arch", "box", "mirror", "columns", "ribbon")
    val collageCycle = listOf("hero", "collage", "stamp", "frames", "wave", "heart", "spotlight", "slabs", "stretch")
    var eIdx = 0
    var cIdx = 0
    val nonEmptyCount = synced.count { it.text.isNotBlank() }
    var seenNonEmpty = 0

    return synced.mapIndexed { idx, line ->
        val rom = if (romanizedMode == "off") null else {
            line.romanized?.takeIf { it.isNotBlank() } ?: LyricsTransliterator.romanizeIfNeeded(line.text)
        }
        val resolved = if (romanizedMode == "replace" && !rom.isNullOrBlank()) rom else line.text
        val trimmed = resolved.trim()
        val latin = isPureLatinText(trimmed)
        val rawWords = trimmed.split(' ').filter { it.isNotBlank() }
        val words = if (latin) rawWords.map { it.uppercase(Locale.US) } else rawWords
        val nextStart = synced.getOrNull(idx + 1)?.timeMs ?: (line.timeMs + 3200L)
        val rawEndMs = line.endMs.takeIf { it > line.timeMs + 300L } ?: nextStart
        // Cap a line's display duration at nextStart so overlapping timestamps never collide,
        // and if there's a long instrumental gap (>6.5s) after a line with no endMs, cap at 4.2s
        // so the kinetic Interlude stage takes over cleanly!
        val cappedEnd = if (line.endMs <= 0L && nextStart - line.timeMs > 6500L) {
            line.timeMs + 4200L
        } else {
            min(rawEndMs, nextStart)
        }
        val dur = max(260L, cappedEnd - line.timeMs)

        val sameWords = words.size > 1 && words.all { it == words[0] }
        val eTpl = when {
            words.isEmpty() -> "blank"
            sameWords -> "repeat"
            words.size == 1 && words[0].length <= 7 && latin -> "letters"
            else -> editorialCycle[eIdx++ % editorialCycle.size]
        }
        val cTpl = when {
            words.isEmpty() -> "blank"
            seenNonEmpty == 0 -> "hero"
            seenNonEmpty == nonEmptyCount - 1 && nonEmptyCount > 2 -> "calm"
            else -> collageCycle[cIdx++ % collageCycle.size]
        }
        if (words.isNotEmpty()) seenNonEmpty++

        PosterLineData(
            startMs = line.timeMs,
            durationMs = dur,
            words = words,
            fullText = words.joinToString(" "),
            isLatin = latin,
            editorialTpl = eTpl,
            collageTpl = cTpl,
        )
    }
}

internal fun pickPosterOrnament(context: Context, seed: Int, isMjTrack: Boolean): Pair<Typeface, String> {
    val safe = abs(seed)
    val (resId, glyphs) = if (isMjTrack) {
        R.font.typo_ornament_mj to "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    } else {
        when (safe % 3) {
            0 -> R.font.typo_ornament_rock_star to "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
            1 -> R.font.typo_ornament_rstar to "ABCDEFGHIJKLMNabcdefghijklmn"
            else -> R.font.typo_ornament_music_tfb to "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
        }
    }
    val ch = glyphs[abs((safe * 31) xor (safe ushr 4)) % glyphs.length].toString()
    return PosterTypefaceCache.get(context, resId) to ch
}

// ── Zero-Alloc Native Canvas Drawing Helpers (1280 x 720 virtual stage) ──

private class PosterPainter {
    var lastRenderedMs: Long = -1L
    var seekSettleUntilNs: Long = 0L
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        textAlign = Paint.Align.CENTER
    }
    val rectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val lineStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val path = Path()
    val rectF = RectF()
    private val dashIntervalsBox = floatArrayOf(44f, 24f)
    private val dashIntervalsSlab = floatArrayOf(28f, 18f)
    private var lastDashBucket = Int.MIN_VALUE
    private var cachedBoxDash = DashPathEffect(dashIntervalsBox, 0f)
    private var cachedSlabDash = DashPathEffect(dashIntervalsSlab, 0f)

    fun boxDash(tMs: Float): DashPathEffect {
        // Quantized to 4px steps so DashPathEffect allocates at most ~8x/sec instead of 60x/sec
        val bucket = ((tMs * 0.12f) / 4f).toInt()
        if (bucket != lastDashBucket) {
            lastDashBucket = bucket
            cachedBoxDash = DashPathEffect(dashIntervalsBox, -(bucket * 4f))
            cachedSlabDash = DashPathEffect(dashIntervalsSlab, bucket * 3f)
        }
        return cachedBoxDash
    }

    fun slabDash(tMs: Float): DashPathEffect {
        boxDash(tMs)
        return cachedSlabDash
    }

    fun measureWidth(text: String, sizePx: Float, tf: Typeface, letterSpacingEm: Float = 0f): Float {
        fillPaint.typeface = tf
        fillPaint.textSize = sizePx
        fillPaint.letterSpacing = letterSpacingEm
        val w = fillPaint.measureText(text)
        fillPaint.letterSpacing = 0f
        return w
    }

    fun fitSize(text: String, targetSize: Float, maxWidth: Float, tf: Typeface, letterSpacingEm: Float = 0f): Float {
        if (text.isEmpty()) return targetSize
        val w = measureWidth(text, targetSize, tf, letterSpacingEm).coerceAtLeast(1f)
        return min(targetSize, targetSize * (maxWidth / w))
    }

    fun drawText(
        canvas: android.graphics.Canvas,
        text: String,
        px: Float,
        py: Float,
        sizePx: Float,
        tf: Typeface,
        fillColor: Int? = null,
        strokeColor: Int? = null,
        strokeWidth: Float = 3f,
        alpha: Float = 1f,
        sx: Float = 1f,
        sy: Float = 1f,
        rotRad: Float = 0f,
        align: Paint.Align = Paint.Align.CENTER,
        letterSpacingEm: Float = 0f,
        maxWidth: Float = 0f,
        dropShadowColor: Int? = null,
    ) {
        val a = clamp01(alpha)
        if (a <= 0.01f || text.isEmpty() || sizePx <= 1f) return
        canvas.save()
        canvas.translate(px, py)
        if (rotRad != 0f) canvas.rotate((rotRad * 180f / PI).toFloat())
        var k = 1f
        if (maxWidth > 0f) {
            val w = measureWidth(text, sizePx, tf, letterSpacingEm)
            if (w > maxWidth) k = maxWidth / w
        }
        canvas.scale(sx * k, sy * k)

        fillPaint.typeface = tf
        fillPaint.textSize = sizePx
        fillPaint.letterSpacing = letterSpacingEm
        fillPaint.textAlign = align
        val fm = fillPaint.fontMetrics
        val baselineY = -(fm.ascent + fm.descent) * 0.5f

        // Fast GPU-native crisp drop-text instead of slow CPU Gaussian setShadowLayer!
        if (dropShadowColor != null && fillColor != null) {
            fillPaint.color = withAlphaArgb(dropShadowColor, a * 0.42f)
            canvas.drawText(text, 3.5f, baselineY + 4.5f, fillPaint)
        }
        if (fillColor != null) {
            fillPaint.color = withAlphaArgb(fillColor, a)
            canvas.drawText(text, 0f, baselineY, fillPaint)
        }
        if (strokeColor != null) {
            strokePaint.typeface = tf
            strokePaint.textSize = sizePx
            strokePaint.letterSpacing = letterSpacingEm
            strokePaint.textAlign = align
            strokePaint.color = withAlphaArgb(strokeColor, a)
            strokePaint.strokeWidth = strokeWidth / max(0.25f, k)
            canvas.drawText(text, 0f, baselineY, strokePaint)
        }
        fillPaint.letterSpacing = 0f
        strokePaint.letterSpacing = 0f
        canvas.restore()
    }

    fun drawRect(canvas: android.graphics.Canvas, x: Float, y: Float, w: Float, h: Float, color: Int, alpha: Float = 1f) {
        val a = clamp01(alpha)
        if (a <= 0.01f) return
        rectPaint.color = withAlphaArgb(color, a)
        canvas.drawRect(x, y, x + w, y + h, rectPaint)
    }

    fun drawMarquee(
        canvas: android.graphics.Canvas,
        text: String,
        py: Float,
        speed: Float,
        tMs: Float,
        sizePx: Float,
        tf: Typeface,
        fillColor: Int? = null,
        strokeColor: Int? = null,
        strokeWidth: Float = 3f,
        alpha: Float = 1f,
        sy: Float = 1f,
        letterSpacingEm: Float = 0f,
    ) {
        val unitText = "$text   "
        val unit = measureWidth(unitText, sizePx, tf, letterSpacingEm)
        if (unit < 4f) return
        var px = pMod(tMs * speed, unit) - unit - 260f
        while (px < 1540f + unit) {
            drawText(
                canvas = canvas,
                text = text,
                px = px,
                py = py,
                sizePx = sizePx,
                tf = tf,
                fillColor = fillColor,
                strokeColor = strokeColor,
                strokeWidth = strokeWidth,
                alpha = alpha,
                sy = sy,
                align = Paint.Align.LEFT,
                letterSpacingEm = letterSpacingEm,
            )
            px += unit
        }
    }

    fun drawExtruded(
        canvas: android.graphics.Canvas,
        text: String,
        px: Float,
        py: Float,
        sizePx: Float,
        tf: Typeface,
        faceColor: Int,
        sideColor: Int,
        depth: Int,
        tMs: Float,
        rotRad: Float = 0f,
        skewX: Float = 0f,
        scale: Float = 1f,
        alpha: Float = 1f,
        maxWidth: Float = 0f,
    ) {
        if (scale <= 0.01f || alpha <= 0.01f || text.isEmpty()) return
        // Capped at 8 steps for silky 60fps on low-end GPUs while preserving bold 3D poster depth
        val steps = depth.coerceIn(0, 8)
        val stepMult = if (depth > 8) depth.toFloat() / 8f else 1f
        val dx = (2.1f + wave(tMs, 0f, 500f, 1.3f)) * stepMult
        val dy = (3.1f + wave(tMs, 1f, 650f, 1.0f)) * stepMult

        canvas.save()
        canvas.translate(px, py)
        if (rotRad != 0f) canvas.rotate((rotRad * 180f / PI).toFloat())
        if (skewX != 0f) canvas.skew(skewX, 0f)
        canvas.scale(scale, scale)
        for (i in steps downTo 1) {
            drawText(canvas, text, i * dx, i * dy, sizePx, tf, fillColor = sideColor, alpha = alpha, maxWidth = maxWidth)
        }
        drawText(canvas, text, 0f, 0f, sizePx, tf, fillColor = faceColor, alpha = alpha, maxWidth = maxWidth)
        canvas.restore()
    }

    fun drawTag(
        canvas: android.graphics.Canvas,
        text: String,
        px: Float,
        py: Float,
        sizePx: Float,
        tf: Typeface,
        rotRad: Float,
        bgColor: Int,
        fgColor: Int,
        alpha: Float = 1f,
    ) {
        val a = clamp01(alpha)
        if (a <= 0.01f || text.isEmpty()) return
        val s = fitSize(text, sizePx, 420f, tf)
        val w = measureWidth(text, s, tf) + s * 0.72f
        canvas.save()
        canvas.translate(px, py)
        canvas.rotate((rotRad * 180f / PI).toFloat())
        drawRect(canvas, -w * 0.5f, -s * 0.72f, w, s * 1.44f, bgColor, a)
        drawText(canvas, text, 0f, s * 0.04f, s, tf, fillColor = fgColor, alpha = a)
        canvas.restore()
    }

    fun drawStar(canvas: android.graphics.Canvas, px: Float, py: Float, r: Float, points: Int, rotRad: Float, color: Int, alpha: Float = 1f) {
        if (r <= 1f || alpha <= 0.01f) return
        canvas.save()
        canvas.translate(px, py)
        canvas.rotate((rotRad * 180f / PI).toFloat())
        path.reset()
        for (i in 0 until points * 2) {
            val a = i * PI / points
            val q = if (i % 2 == 1) r * 0.42f else r
            val vx = (cos(a) * q).toFloat()
            val vy = (sin(a) * q).toFloat()
            if (i == 0) path.moveTo(vx, vy) else path.lineTo(vx, vy)
        }
        path.close()
        rectPaint.color = withAlphaArgb(color, alpha)
        canvas.drawPath(path, rectPaint)
        canvas.restore()
    }
}

@Composable
internal fun SolennePosterTypographyStage(
    mode: String, // "editorial" or "collage"
    lyrics: LyricsResult?,
    isLoading: Boolean,
    hasTrack: Boolean,
    livePosMs: Long,
    settings: SolenneSettings,
    accentColor: Color,
    onTapStage: () -> Unit,
    artworkBitmap: Bitmap? = null,
    trackArtist: String = "",
    trackTitle: String = "",
    isPlaying: Boolean = true,
    livePosMsProvider: (() -> Long)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val synced = lyrics?.synced.orEmpty()
    val isMjTrack = remember(trackArtist, trackTitle) { isMichaelJacksonTrack(trackArtist, trackTitle) }

    // Only tick idle clock when NO track is loaded (kills redundant 60fps loop during playback!)
    var animClockMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(hasTrack) {
        if (hasTrack) return@LaunchedEffect
        var lastNs = System.nanoTime()
        while (true) {
            withFrameNanos { nowNs ->
                val dtMs = ((nowNs - lastNs) / 1_000_000L).coerceIn(0L, 50L)
                lastNs = nowNs
                animClockMs += dtMs
            }
        }
    }

    val posterLines = remember(synced, settings.lyricsRomanizedMode) {
        buildPosterLines(synced, settings.lyricsRomanizedMode)
    }
    val albumPalette = remember(artworkBitmap, accentColor) {
        extractAlbumLyricPalette(artworkBitmap, accentColor)
    }
    val editorialColors = remember(albumPalette, accentColor) {
        resolveEditorialColors(settings, albumPalette, accentColor)
    }
    val collageColors = remember(albumPalette, accentColor) {
        resolveCollageColors(settings, albumPalette, accentColor)
    }

    val primaryDisplayRes = remember(mode, settings.lyricsFontMode, settings.lyricsCustomFont) {
        if (settings.lyricsFontMode == "single") {
            PosterTypefaceCache.resolveDisplayResId(settings.lyricsCustomFont)
        } else if (mode == "editorial") {
            R.font.typo_poppins_black
        } else {
            R.font.typo_victory_striker_sans
        }
    }
    val secondaryDisplayRes = remember(mode, settings.lyricsFontMode, settings.lyricsCustomFont) {
        if (settings.lyricsFontMode == "single") {
            PosterTypefaceCache.resolveDisplayResId(settings.lyricsCustomFont)
        } else if (mode == "editorial") {
            R.font.typo_instrument_serif_italic
        } else {
            R.font.typo_milker
        }
    }
    val primaryTf = remember(primaryDisplayRes) { PosterTypefaceCache.get(context, primaryDisplayRes) }
    val secondaryTf = remember(secondaryDisplayRes) { PosterTypefaceCache.get(context, secondaryDisplayRes) }
    val painter = remember { PosterPainter() }
    val trackBeatMs = remember(posterLines) { estimateTrackBeatMs(posterLines) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapStage,
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val viewW = size.width
            val viewH = size.height
            if (viewW <= 2f || viewH <= 2f) return@Canvas

            val curLivePosMs = livePosMsProvider?.invoke() ?: livePosMs
            val adjustedMs = curLivePosMs + settings.lyricsOffsetMs + 55L
            val tMs = (if (hasTrack && curLivePosMs > 0L) curLivePosMs else animClockMs).toFloat()
            val beatVal = if (settings.lyricsBeatJumpEnabled) beatPulse(tMs, trackBeatMs) else 0f

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                // 1. Full-bleed poster background
                val bgArgb = if (mode == "editorial") editorialColors.bg else collageColors.bg
                painter.drawRect(nc, 0f, 0f, viewW, viewH, bgArgb)

                // 2. Map 1280 x 720 virtual stage proportionally into viewport (no clipping on any aspect ratio!)
                val stageScale = min(viewW / 1280f, viewH / 720f)
                val offsetX = (viewW - 1280f * stageScale) * 0.5f
                val offsetY = (viewH - 720f * stageScale) * 0.5f

                nc.save()
                nc.translate(offsetX, offsetY)
                nc.scale(stageScale, stageScale)

                val cx = 640f
                val cy = 360f

                // Find active line in O(log N)
                val activeIdx = findActivePosterLineIndex(posterLines, adjustedMs)
                val activeLine = if (activeIdx in posterLines.indices) posterLines[activeIdx] else null
                val rawU = if (activeLine != null) (adjustedMs - activeLine.startMs).coerceAtLeast(0L).toFloat() else 0f
                val rawD = activeLine?.durationMs?.toFloat()?.coerceAtLeast(260f) ?: 1000f
                // Detect vocal/instrumental pause after a line ends so wipes NEVER freeze on screen!
                val isPostLinePause = activeLine != null && rawU > rawD + 160f

                if (!hasTrack || (isLoading && posterLines.isEmpty()) || activeLine == null || activeLine.words.isEmpty() || isPostLinePause) {
                    val pauseAge = if (isPostLinePause) (rawU - rawD - 160f).coerceAtLeast(0f) else tMs
                    val pauseFadeIn = easeOutExpo(prog(pauseAge, 0f, 360f))
                    renderInterludeStage(
                        nc = nc,
                        painter = painter,
                        mode = mode,
                        tMs = tMs,
                        beatVal = beatVal,
                        fadeIn = pauseFadeIn,
                        hasTrack = hasTrack,
                        isLoading = isLoading && posterLines.isEmpty(),
                        trackTitle = trackTitle,
                        trackArtist = trackArtist,
                        artworkBitmap = artworkBitmap,
                        editorialColors = editorialColors,
                        collageColors = collageColors,
                        primaryTf = primaryTf,
                        secondaryTf = secondaryTf,
                        context = context,
                        isMjTrack = isMjTrack,
                        seed = trackTitle.hashCode() xor max(0, activeIdx) * 19,
                    )
                    nc.restore()
                    return@drawIntoCanvas
                }

                val u = rawU
                val d = rawD
                val p = clamp01(u / d)
                // Fast-rap adaptive envelope: scale in/out & scene timing so 260ms-950ms bars NEVER collide or clip
                val inDur = min(260f, d * 0.24f).coerceAtLeast(60f)
                val outDur = min(155f, d * 0.18f).coerceAtLeast(48f)
                val outK = easeInOutCubic(prog(u, (d - outDur).coerceAtLeast(inDur * 0.5f), outDur))
                val inK = 1f - easeOutExpo(prog(u, 0f, inDur))
                val sceneAlpha = (1f - outK).coerceIn(0f, 1f)
                val rapSpeed = if (d < 1300f) (1300f / d.coerceAtLeast(280f)).coerceIn(1f, 3.6f) else 1f
                val animU = u * rapSpeed
                val animD = d * rapSpeed
                val dir = if (activeIdx % 2 == 1) 1f else -1f

                val lineTf = if (activeLine.isLatin) primaryTf else Typeface.DEFAULT_BOLD
                val echoTf = if (activeLine.isLatin) secondaryTf else Typeface.DEFAULT_BOLD
                val words = activeLine.words
                val fullText = activeLine.fullText

                // Refined camera motion: gentle subtle breathe + smooth vertical glide on exit (ZERO ugly zoom-up!)
                nc.save()
                val exitGlideY = if (mode == "editorial") -28f * outK else 0f
                val exitSlideX = if (mode == "collage") dir * 48f * outK else 0f
                nc.translate(cx + wave(tMs, 0f, 1100f, 9f) + exitSlideX, cy + wave(tMs, 2f, 850f, 6f) + exitGlideY)
                val z = (0.975f + 0.045f * p + beatVal * 0.010f) * (1f + inK * 0.06f - outK * 0.04f)
                val camRotDeg = ((dir * (p - 0.5f) * 0.020f + dir * inK * 0.025f) * 180f / PI).toFloat()
                nc.scale(z, z)
                nc.rotate(camRotDeg)
                nc.translate(-cx, -cy)

                if (mode == "editorial") {
                    renderEditorialScene(
                        nc = nc,
                        painter = painter,
                        tpl = activeLine.editorialTpl,
                        u = animU,
                        d = animD,
                        p = p,
                        tMs = tMs,
                        beatVal = beatVal,
                        sceneAlpha = sceneAlpha,
                        words = words,
                        fullText = fullText,
                        isLatin = activeLine.isLatin,
                        tf = lineTf,
                        echoTf = echoTf,
                        col = editorialColors,
                    )
                } else {
                    renderCollageScene(
                        nc = nc,
                        painter = painter,
                        tpl = activeLine.collageTpl,
                        u = animU,
                        d = animD,
                        p = p,
                        tMs = tMs,
                        beatVal = beatVal,
                        sceneAlpha = sceneAlpha,
                        words = words,
                        fullText = fullText,
                        isLatin = activeLine.isLatin,
                        tf = lineTf,
                        altTf = if (activeLine.isLatin) secondaryTf else Typeface.DEFAULT_BOLD,
                        col = collageColors,
                        artworkBitmap = artworkBitmap,
                        context = context,
                        isMjTrack = isMjTrack,
                        lineIdx = activeIdx,
                    )
                }
                nc.restore()

                // Large, unmistakable, non-overlapping corner ornament emblem (outside lyric safe area)
                val (badgeTf, badgeCh) = pickPosterOrnament(context, activeIdx * 41 + fullText.hashCode(), isMjTrack)
                val badgeOnRight = activeIdx % 2 == 0
                val badgeX = if (badgeOnRight) 1192f else 88f
                val badgeY = if (activeIdx % 3 == 0) 622f else 98f
                val badgeColor = if (mode == "editorial") editorialColors.ink else collageColors.light
                val badgeScale = easeOutBack(prog(u, 110f, 340f)) * (1f + beatVal * 0.08f)
                painter.drawText(
                    canvas = nc,
                    text = badgeCh,
                    px = badgeX,
                    py = badgeY,
                    sizePx = 80f * badgeScale,
                    tf = badgeTf,
                    fillColor = badgeColor,
                    alpha = 0.86f * sceneAlpha,
                    dropShadowColor = if (mode == "collage") collageColors.dark else null,
                )

                // Seekbar discontinuity guard: never flash entrance/exit wipes when scrubbing or paused!
                val nowNs = System.nanoTime()
                if (painter.lastRenderedMs >= 0L && abs(adjustedMs - painter.lastRenderedMs) > 650L) {
                    painter.seekSettleUntilNs = nowNs + 420_000_000L
                }
                painter.lastRenderedMs = adjustedMs
                val allowTransitionWipe = d >= 680f && isPlaying && nowNs >= painter.seekSettleUntilNs

                // Crisp, strictly-bounded scene transitions (skipped on ultra-fast rap bars < 680ms or seek jumps!)
                if (allowTransitionWipe) {
                    val wipeWin = min(155f, d * 0.16f)
                    if (mode == "editorial") {
                        val q = when {
                            u in 0f..wipeWin -> 0.5f + u / (wipeWin * 2f)
                            u in (d - wipeWin)..d -> (u - d + wipeWin) / (wipeWin * 2f)
                            else -> 0f
                        }
                        if (q > 0.02f && q < 0.98f) {
                            nc.save()
                            nc.translate(cx, cy)
                            nc.rotate((dir * 0.18f * 180f / PI).toFloat())
                            painter.drawRect(nc, dir * (q * 2f - 1f) * 1900f - 950f, -950f, 1900f, 1900f, editorialColors.accent, 0.92f)
                            nc.restore()
                        }
                    } else {
                        val q = when {
                            u in 0f..wipeWin -> 1f - u / wipeWin
                            u in (d - wipeWin)..d -> (u - d + wipeWin) / wipeWin
                            else -> 0f
                        }
                        if (q > 0.02f && q < 0.98f) {
                            val stripeH = 720f / 6f
                            for (k in 0 until 6) {
                                val len = 2100f * clamp01(q * 1.4f - k * 0.08f)
                                val sx = if (k % 2 == 1) 1690f - len else -410f
                                val sc = if (k % 2 == 1) collageColors.light else collageColors.dark
                                painter.drawRect(nc, sx, k * stripeH - 1f, len, stripeH + 2f, sc)
                            }
                        }
                    }
                }

                nc.restore()
            }
        }
    }
}

// ── Dedicated Kinetic Pause / Instrumental Interlude Stage (Zero Frozen Stripes!) ──
private fun renderInterludeStage(
    nc: android.graphics.Canvas,
    painter: PosterPainter,
    mode: String,
    tMs: Float,
    beatVal: Float,
    fadeIn: Float,
    hasTrack: Boolean,
    isLoading: Boolean,
    trackTitle: String,
    trackArtist: String,
    artworkBitmap: Bitmap?,
    editorialColors: EditorialColors,
    collageColors: CollageColors,
    primaryTf: Typeface,
    secondaryTf: Typeface,
    context: Context,
    isMjTrack: Boolean,
    seed: Int,
) {
    val cx = 640f
    val cy = 360f
    val safeTitle = when {
        !hasTrack -> "PLAY A TRACK TO LAUNCH"
        isLoading -> "SYNCING LYRICS…"
        trackTitle.isNotBlank() -> trackTitle.uppercase(Locale.US)
        else -> "INSTRUMENTAL"
    }
    val safeArtist = trackArtist.uppercase(Locale.US)

    if (mode == "collage") {
        // Subtle kinetic marquee along top & bottom margins
        if (safeTitle.isNotBlank()) {
            painter.drawMarquee(nc, "$safeTitle  •", 56f, 0.11f, tMs, 46f, primaryTf, fillColor = collageColors.bgLight, alpha = 0.68f * fadeIn)
            painter.drawMarquee(nc, "${safeArtist.ifBlank { safeTitle }}  •", 666f, -0.11f, tMs, 46f, primaryTf, fillColor = collageColors.bgLight, alpha = 0.68f * fadeIn)
        }
        // Pulsing concentric vinyl/poster rings behind center
        painter.lineStrokePaint.strokeWidth = 3.5f
        for (rIdx in 0 until 4) {
            val phase = pMod(tMs / 2400f + rIdx / 4f, 1f)
            val rad = 140f + phase * 260f
            painter.lineStrokePaint.color = withAlphaArgb(collageColors.light, (1f - phase) * 0.32f * fadeIn)
            nc.drawCircle(cx, cy, rad, painter.lineStrokePaint)
        }
        // Center tilted poster card featuring live album artwork (or large ornament emblem)
        nc.save()
        nc.translate(cx, cy + wave(tMs, 0f, 650f, 8f))
        nc.rotate((wave(tMs, 1f, 1100f, 0.045f) * 180f / PI).toFloat())
        val cardScale = (0.94f + 0.06f * fadeIn) * (1f + beatVal * 0.035f)
        nc.scale(cardScale, cardScale)
        if (artworkBitmap != null && !artworkBitmap.isRecycled && artworkBitmap.width > 0 && artworkBitmap.height > 0) {
            painter.drawRect(nc, -152f + 14f, -152f + 16f, 304f, 304f, collageColors.dark, 0.88f * fadeIn)
            painter.drawRect(nc, -156f, -156f, 312f, 312f, collageColors.light, fadeIn)
            nc.save()
            nc.clipRect(-142f, -142f, 142f, 142f)
            val kImg = max(284f / artworkBitmap.width, 284f / artworkBitmap.height)
            val dw = artworkBitmap.width * kImg
            val dh = artworkBitmap.height * kImg
            painter.rectF.set(-dw * 0.5f, -dh * 0.5f, dw * 0.5f, dh * 0.5f)
            painter.bmpPaint.alpha = (fadeIn * 255f).roundToInt().coerceIn(0, 255)
            nc.drawBitmap(artworkBitmap, null, painter.rectF, painter.bmpPaint)
            painter.bmpPaint.alpha = 255
            nc.restore()
            // Crisp sticker badge below artwork
            if (safeTitle.isNotBlank()) {
                painter.drawTag(nc, safeTitle.take(26), 0f, 178f, 30f, primaryTf, -0.02f, collageColors.dark, collageColors.light, fadeIn)
            }
        } else {
            val (ornTf, ornCh) = pickPosterOrnament(context, seed, isMjTrack)
            painter.drawText(nc, ornCh, 0f, -10f, 150f, ornTf, fillColor = collageColors.light, alpha = fadeIn, dropShadowColor = collageColors.dark)
        }
        nc.restore()

        // Two large, crystal-clear flanking ornaments (MJ silhouettes on Michael Jackson tracks!)
        val (leftTf, leftCh) = pickPosterOrnament(context, seed + 17, isMjTrack)
        val (rightTf, rightCh) = pickPosterOrnament(context, seed + 53, isMjTrack)
        painter.drawText(nc, leftCh, 250f, cy + wave(tMs, 2f, 520f, 14f), 110f * (1f + beatVal * 0.07f), leftTf, fillColor = collageColors.light, alpha = 0.88f * fadeIn, dropShadowColor = collageColors.dark)
        painter.drawText(nc, rightCh, 1030f, cy + wave(tMs, 5f, 520f, 14f), 110f * (1f + beatVal * 0.07f), rightTf, fillColor = collageColors.spark, alpha = 0.90f * fadeIn, dropShadowColor = collageColors.dark)
    } else {
        // Editorial Interlude: serene warm zine pause with drifting rules, large ornament trio, and italic track title
        painter.drawMarquee(nc, "$safeTitle   ", 112f, 0.055f, tMs, 110f, primaryTf, strokeColor = editorialColors.pale, strokeWidth = 2.5f, alpha = 0.72f * fadeIn)
        painter.drawMarquee(nc, "${safeArtist.ifBlank { safeTitle }}   ", 608f, -0.055f, tMs, 110f, primaryTf, strokeColor = editorialColors.pale, strokeWidth = 2.5f, alpha = 0.72f * fadeIn)

        val ruleW = 460f + beatVal * 42f
        painter.drawRect(nc, cx - ruleW * 0.5f, cy - 118f, ruleW, 3f, editorialColors.accent, 0.75f * fadeIn)
        painter.drawRect(nc, cx - ruleW * 0.5f, cy + 114f, ruleW, 3f, editorialColors.accent, 0.75f * fadeIn)

        for (slot in -1..1) {
            val (ornTf, ornCh) = pickPosterOrnament(context, seed + slot * 31, isMjTrack)
            val isMid = slot == 0
            val sz = (if (isMid) 138f * (1f + beatVal * 0.08f) else 92f)
            painter.drawText(
                canvas = nc,
                text = ornCh,
                px = cx + slot * 176f,
                py = cy - 16f + wave(tMs, slot.toFloat(), 480f, 10f),
                sizePx = sz,
                tf = ornTf,
                fillColor = if (isMid) editorialColors.ink else editorialColors.accent,
                alpha = (if (isMid) 0.94f else 0.72f) * fadeIn,
            )
        }
        if (safeTitle.isNotBlank()) {
            painter.drawText(
                canvas = nc,
                text = safeTitle.take(36),
                px = cx,
                py = cy + 78f,
                sizePx = 30f,
                tf = if (isPureLatinText(safeTitle)) primaryTf else Typeface.DEFAULT_BOLD,
                fillColor = editorialColors.ink,
                alpha = 0.78f * fadeIn,
                maxWidth = 880f,
            )
        }
        if (safeArtist.isNotBlank() && hasTrack && !isLoading) {
            painter.drawText(
                canvas = nc,
                text = trackArtist.take(32),
                px = cx,
                py = cy + 148f,
                sizePx = 34f,
                tf = if (isPureLatinText(trackArtist)) secondaryTf else Typeface.DEFAULT_BOLD,
                fillColor = editorialColors.ink,
                alpha = 0.58f * fadeIn,
                maxWidth = 760f,
            )
        }
    }
}

private fun renderEditorialScene(
    nc: android.graphics.Canvas,
    painter: PosterPainter,
    tpl: String,
    u: Float,
    d: Float,
    p: Float,
    tMs: Float,
    beatVal: Float,
    sceneAlpha: Float,
    words: List<String>,
    fullText: String,
    isLatin: Boolean,
    tf: Typeface,
    echoTf: Typeface,
    col: EditorialColors,
) {
    val cx = 640f
    val cy = 360f

    fun drawEchoes(word: String, count: Int = 8) {
        val lower = if (isLatin) word.lowercase(Locale.US) else word
        for (i in 0 until count) {
            val dir = if (i % 2 == 1) 1f else -1f
            val px = pMod(i * 397f + tMs * 0.045f * dir * (1f + (i % 3) * 0.45f), 1780f) - 250f
            val py = 70f + pMod(i * 223f, 590f) + wave(tMs, i.toFloat(), 600f, 18f)
            val s = 78f + (i % 3) * 32f
            painter.drawText(
                canvas = nc,
                text = lower,
                px = px,
                py = py,
                sizePx = s,
                tf = echoTf,
                fillColor = if (i % 2 == 1) col.pale else null,
                strokeColor = if (i % 2 == 1) null else col.accent,
                strokeWidth = 1.6f,
                rotRad = wave(tMs, i.toFloat(), 900f, 0.12f),
                alpha = prog(u, i * 60f, 300f) * sceneAlpha,
                maxWidth = 380f,
            )
        }
    }

    fun drawBgRun(word: String) {
        val lanes = arrayOf(
            Triple(140f, 0.09f, true),
            Triple(360f, -0.12f, false),
            Triple(580f, 0.07f, true),
        )
        lanes.forEachIndexed { idx, (y, vel, filled) ->
            painter.drawMarquee(
                canvas = nc,
                text = word,
                py = y + wave(tMs, idx.toFloat(), 800f, 8f),
                speed = vel,
                tMs = tMs,
                sizePx = 220f,
                tf = tf,
                fillColor = if (filled) col.pale else null,
                strokeColor = if (filled) null else col.pale,
                strokeWidth = 3f,
                alpha = 0.72f * prog(u, idx * 80f, 400f) * sceneAlpha,
                letterSpacingEm = 0.08f,
            )
        }
    }

    when (tpl) {
        "letters" -> {
            drawEchoes(fullText, 8)
            val items = if (isLatin) fullText.map { it.toString() } else listOf(fullText)
            val baseS = 330f
            val widths = items.map { painter.measureWidth(it, baseS, tf) + 14f }
            val totalW = (widths.sum() - 14f).coerceAtLeast(1f)
            val kScale = min(1f, 1080f / totalW)
            var px = -totalW * 0.5f
            items.forEachIndexed { i, ch ->
                val k = easeOutBack(prog(u, i * 75f, 380f))
                val ph = pMod(tMs / 500f - i * 0.28f, 3f)
                val on = ph < 1.7f && u > 420f
                val drawX = cx + (px + (widths[i] - 14f) * 0.5f) * kScale
                painter.drawText(
                    canvas = nc,
                    text = ch,
                    px = drawX,
                    py = cy + (1f - k) * 340f + wave(tMs, i.toFloat(), 260f, 18f),
                    sizePx = baseS * kScale,
                    tf = tf,
                    fillColor = if (on) col.ink else null,
                    strokeColor = col.ink,
                    strokeWidth = 4f,
                    alpha = sceneAlpha,
                    sx = k * (1f + beatVal * 0.05f),
                    sy = k * (1f + beatVal * 0.10f),
                    rotRad = wave(tMs, i.toFloat(), 380f, 0.06f),
                )
                px += widths[i]
            }
        }

        "stack" -> {
            val rows = splitRows(words, 4)
            val (_, key, _) = splitKeyword(words)
            drawBgRun(key)
            val step = min(520f, d * 0.6f / rows.size.coerceAtLeast(1))
            val sizes = rows.map { painter.fitSize(it, 210f, 960f, tf) }
            val totalH = sizes.sumOf { (it * 0.88f).toDouble() }.toFloat().coerceAtLeast(1f)
            val z = min(1f, 560f / totalH)
            val curRow = min(rows.lastIndex, (u / step).toInt())
            var y = cy - totalH * z * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 0.88f * z
                if (u >= i * step) {
                    val k = easeOutBack(prog(u, i * step, 320f))
                    val dir = if (i % 2 == 1) 1f else -1f
                    val hi = (i == curRow && u < rows.size * step) || (u >= rows.size * step && pModInt((tMs / 500f).toInt(), rows.size) == i)
                    painter.drawText(
                        canvas = nc,
                        text = t,
                        px = cx + (1f - easeOutExpo(prog(u, i * step, 360f))) * dir * 820f + wave(tMs, i * 2f, 520f, 22f),
                        py = y + h * 0.5f + wave(tMs, i.toFloat(), 330f, 5f),
                        sizePx = sizes[i] * z * (if (hi) 1f + beatVal * 0.055f else 1f),
                        tf = tf,
                        fillColor = if (hi) col.ink else col.bg,
                        strokeColor = col.ink,
                        strokeWidth = 3.5f,
                        alpha = sceneAlpha,
                        sx = (2f - k).coerceIn(0.4f, 1.6f),
                        sy = k.coerceIn(0.4f, 1.35f),
                    )
                }
                y += h
            }
        }

        "split" -> {
            // NEW Editorial Split-Gate: architectural horizontal rules open to reveal hero keyword
            val (before, key, after) = splitKeyword(words)
            val open = easeOutExpo(prog(u, 0f, 440f))
            val ruleY = 148f * open
            painter.drawMarquee(nc, fullText, cy, 0.08f, tMs, 260f, tf, fillColor = col.pale, alpha = 0.52f * sceneAlpha)
            painter.drawRect(nc, 110f, cy - ruleY, 1060f * open, 5f, col.ink, 0.85f * sceneAlpha)
            painter.drawRect(nc, 1170f - 1060f * open, cy + ruleY, 1060f * open, 5f, col.ink, 0.85f * sceneAlpha)
            val sKey = painter.fitSize(key, 240f, 940f, tf)
            val kHero = easeOutBack(prog(u, 120f, 360f))
            painter.drawText(nc, key, cx, cy + 6f, sKey * (1f + beatVal * 0.05f), tf, fillColor = col.ink, alpha = sceneAlpha, sx = kHero, sy = kHero)
            if (before.isNotBlank()) {
                painter.drawText(nc, before, cx - (1f - open) * 420f, cy - ruleY - 58f, 76f, echoTf, fillColor = col.ink, alpha = 0.84f * open * sceneAlpha, maxWidth = 960f)
            }
            if (after.isNotBlank()) {
                painter.drawText(nc, after, cx + (1f - open) * 420f, cy + ruleY + 62f, 76f, echoTf, fillColor = col.ink, alpha = 0.84f * open * sceneAlpha, maxWidth = 960f)
            }
        }

        "arch" -> {
            // NEW Editorial Architectural Staircase: staggered left-to-right cascade + animated progress underlines
            val rows = splitRows(words, 3)
            val step = min(460f, d * 0.58f / rows.size.coerceAtLeast(1))
            val sizes = rows.map { painter.fitSize(it, 170f, 760f, tf) }
            val totalH = sizes.sumOf { (it * 1.18f).toDouble() }.toFloat().coerceAtLeast(1f)
            val z = min(1f, 540f / totalH)
            var y = cy - totalH * z * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.18f * z
                val k = easeOutExpo(prog(u, i * step, 380f))
                if (u >= i * step) {
                    val shiftX = (i - (rows.size - 1) * 0.5f) * 145f
                    val drawX = cx + shiftX + (1f - k) * -280f
                    val drawY = y + h * 0.45f
                    val rowW = painter.measureWidth(t, sizes[i] * z, tf).coerceAtMost(780f)
                    painter.drawText(
                        canvas = nc,
                        text = t,
                        px = drawX,
                        py = drawY,
                        sizePx = sizes[i] * z,
                        tf = tf,
                        fillColor = col.ink,
                        alpha = k * sceneAlpha,
                        maxWidth = 780f,
                    )
                    // Animated editorial underline rule growing across the active row
                    val ruleProg = clamp01((p * rows.size - i).coerceIn(0f, 1f))
                    painter.drawRect(nc, drawX - rowW * 0.5f, drawY + sizes[i] * z * 0.48f, rowW * ruleProg, 6f, col.accent, 0.92f * sceneAlpha)
                }
                y += h
            }
        }

        "mirror" -> {
            // NEW Editorial Typographic Reflection: bold hero line + ghosted reflection + center progress rule
            drawEchoes(words.first(), 5)
            val rows = splitRows(words, 2)
            val topLine = rows.first()
            val botLine = rows.getOrElse(1) { topLine }
            val sTop = painter.fitSize(topLine, 195f, 980f, tf)
            val sBot = painter.fitSize(botLine, 195f, 980f, tf)
            val kTop = easeOutExpo(prog(u, 0f, 360f))
            val kBot = easeOutExpo(prog(u, 180f, 380f))

            painter.drawText(nc, topLine, cx, cy - 108f + (1f - kTop) * 60f, sTop * (1f + beatVal * 0.04f), tf, fillColor = col.ink, alpha = kTop * sceneAlpha, maxWidth = 980f)
            // Sliding center progress bar
            painter.drawRect(nc, 140f, cy - 2f, 1000f, 4f, col.pale, 0.9f * sceneAlpha)
            painter.drawRect(nc, 140f, cy - 3f, 1000f * p, 6f, col.ink, 0.9f * sceneAlpha)
            // Lower line with crisp outline + pale ghost shadow
            painter.drawText(nc, botLine, cx + wave(tMs, 1f, 500f, 14f), cy + 114f - (1f - kBot) * 55f, sBot, tf, fillColor = col.bg, strokeColor = col.ink, strokeWidth = 4f, alpha = kBot * sceneAlpha, maxWidth = 980f)
        }

        "bars" -> {
            val (before, key, after) = splitKeyword(words)
            val j = easeOutExpo(prog(u, 140f, 460f))
            for (q in intArrayOf(-1, 1)) {
                painter.drawMarquee(
                    canvas = nc,
                    text = key,
                    py = cy + q * (212f + wave(tMs, q.toFloat(), 400f, 12f)),
                    speed = q * 0.14f,
                    tMs = tMs,
                    sizePx = 120f,
                    tf = tf,
                    strokeColor = col.accent,
                    strokeWidth = 2.8f,
                    alpha = 0.8f * j * sceneAlpha,
                    sy = -q.toFloat(),
                    letterSpacingEm = 0.14f,
                )
            }
            val s = painter.fitSize(key, 215f, 680f, tf)
            val kw = painter.measureWidth(key, s, tf)
            val gap = kw * 0.5f + 40f + beatVal * 20f
            for (q in intArrayOf(-1, 1)) {
                val len = max(70f, 540f - kw * 0.5f) + wave(tMs, q.toFloat(), 300f, 34f)
                val x0 = if (q < 0) cx - gap - len else cx + gap
                painter.drawRect(nc, x0 + q * (1f - j) * 840f, cy - 32f, len, 64f, col.ink, sceneAlpha)
                painter.drawRect(nc, x0 + pMod(tMs * 0.28f, max(20f, len - 40f)), cy - 32f, 14f, 64f, col.bg, sceneAlpha)
            }
            val kHero = easeOutBack(prog(u, 0f, 350f))
            painter.drawText(nc, key, cx, cy + 6f, s * (1f + beatVal * 0.06f), tf, fillColor = col.ink, alpha = sceneAlpha, sx = kHero, sy = kHero, rotRad = wave(tMs, 0f, 700f, 0.02f))
            if (before.isNotBlank()) painter.drawText(nc, before, cx + (1f - easeOutExpo(prog(u, 170f, 400f))) * -740f + wave(tMs, 1f, 600f, 48f), 92f, 90f, tf, fillColor = col.ink, alpha = sceneAlpha, maxWidth = 980f)
            if (after.isNotBlank()) painter.drawText(nc, after, cx + (1f - easeOutExpo(prog(u, 400f, 400f))) * 740f - wave(tMs, 1f, 600f, 48f), 628f, 90f, tf, fillColor = col.ink, alpha = sceneAlpha, maxWidth = 980f)
        }

        "box" -> {
            val (before, key, after) = splitKeyword(words)
            val j = easeOutExpo(prog(u, 0f, 460f))
            val s = painter.fitSize(key, 275f, 760f, tf)
            val bw = max(500f, painter.measureWidth(key, s, tf) + 120f) + beatVal * 28f
            val bh = 295f + beatVal * 16f
            val inv = ((u / 1000f).toInt() % 2) == 1

            painter.drawMarquee(nc, fullText, 58f, 0.16f, tMs, 56f, tf, fillColor = col.pale, alpha = sceneAlpha)
            painter.drawMarquee(nc, fullText, 662f, -0.16f, tMs, 56f, tf, fillColor = col.pale, alpha = sceneAlpha)

            nc.save()
            nc.translate(cx, cy)
            nc.rotate((wave(tMs, 0f, 650f, 0.032f) * 180f / PI).toFloat())
            if (inv) painter.drawRect(nc, -bw * 0.5f, -bh * 0.5f, bw, bh, col.accent, sceneAlpha)
            for (q in intArrayOf(-1, 1)) {
                painter.drawRect(nc, -bw * 0.5f + q * (1f - j) * 1160f, q * bh * 0.5f - 18f, bw, 36f, col.accent, sceneAlpha)
                painter.drawRect(nc, q * bw * 0.5f - 18f, -bh * 0.5f * j, 36f, bh * j, col.accent, sceneAlpha)
            }
            painter.lineStrokePaint.color = withAlphaArgb(col.ink, sceneAlpha)
            painter.lineStrokePaint.strokeWidth = 6f
            painter.lineStrokePaint.pathEffect = painter.boxDash(tMs)
            nc.drawRect(-bw * 0.5f - 42f, -bh * 0.5f - 42f, bw * 0.5f + 42f, bh * 0.5f + 42f, painter.lineStrokePaint)
            painter.lineStrokePaint.pathEffect = null

            val kBox = easeOutBack(prog(u, 140f, 340f))
            painter.drawText(nc, key, 0f, 10f + wave(tMs, 1f, 240f, 10f), s, tf, fillColor = if (inv) null else col.ink, strokeColor = if (inv) col.bg else col.ink, strokeWidth = 5f, alpha = sceneAlpha, sx = kBox, sy = kBox, maxWidth = bw - 80f)
            nc.restore()
            if (before.isNotBlank()) painter.drawText(nc, before, cx + wave(tMs, 2f, 500f, 56f), 112f - (1f - j) * 240f, 76f, tf, fillColor = col.ink, alpha = sceneAlpha, maxWidth = 860f)
            if (after.isNotBlank()) painter.drawText(nc, after, cx - wave(tMs, 2f, 500f, 56f), 612f + (1f - j) * 240f, 76f, tf, fillColor = col.ink, alpha = sceneAlpha, maxWidth = 860f)
        }

        "columns" -> {
            val uw = painter.measureWidth("$fullText  ", 70f, tf).coerceAtLeast(120f)
            for (c in 0..2) {
                for (side in 0..1) {
                    val px = if (side == 1) 1230f - c * 88f else 50f + c * 88f
                    val off = pMod(tMs * (0.10f + c * 0.045f) * (if (c % 2 == 1) 1f else -1f), uw)
                    nc.save()
                    nc.translate(px, cy)
                    nc.rotate(if (side == 1) 90f else -90f)
                    var q = -500f - uw + off
                    while (q < 500f) {
                        painter.drawText(nc, fullText, q, 0f, 70f, tf, strokeColor = if (c == 1) col.ink else col.accent, strokeWidth = 2f, alpha = prog(u, c * 110f) * sceneAlpha, align = Paint.Align.LEFT)
                        q += uw
                    }
                    nc.restore()
                }
            }
            val rows = splitRows(words, 3)
            val sizes = rows.map { painter.fitSize(it, 210f, 620f, tf) }
            val totalH = sizes.sumOf { (it * 0.92f).toDouble() }.toFloat().coerceAtLeast(1f)
            val z = min(1f, 560f / totalH)
            var y = cy - totalH * z * 0.5f
            rows.forEachIndexed { i, q ->
                val h = sizes[i] * 0.92f * z
                val k = easeOutBack(prog(u, i * 240f, 360f))
                val on = pMod(tMs / 180f - i * 3f, 8f) < 4.5f
                painter.drawText(nc, q, cx, y + h * 0.5f + (1f - k) * (if (i % 2 == 1) 380f else -380f) + wave(tMs, i * 3f, 240f, 10f), sizes[i] * z, tf, fillColor = if (on) col.ink else col.bg, strokeColor = col.ink, strokeWidth = 3.5f, alpha = prog(u, i * 240f, 120f) * sceneAlpha, maxWidth = 640f)
                y += h
            }
        }

        "ribbon" -> {
            val ticker = words.joinToString(" • ") + " •"
            val bands = arrayOf(
                Triple(-0.18f, 112f, 0.26f) to (col.accent to col.bg),
                Triple(0.14f, 610f, -0.22f) to (col.ink to col.bg),
            )
            bands.forEachIndexed { idx, (geom, colors) ->
                val (rot, yPos, vel) = geom
                val (bgC, fgC) = colors
                nc.save()
                nc.translate(cx, yPos)
                nc.rotate(((rot + wave(tMs, idx.toFloat(), 800f, 0.02f)) * 180f / PI).toFloat())
                nc.translate(-cx, (1f - easeOutExpo(prog(u, idx * 100f, 460f))) * (if (idx == 1) 420f else -420f))
                painter.drawRect(nc, -420f, -48f, 2120f, 96f, bgC, sceneAlpha)
                painter.drawMarquee(nc, ticker, 4f, vel, tMs, 70f, tf, fillColor = fgC, alpha = sceneAlpha)
                nc.restore()
            }
            val step = min(460f, d * 0.75f / words.size.coerceAtLeast(1))
            val wIdx = min(words.lastIndex, (u / step).toInt())
            val v = u - wIdx * step
            val k = easeOutBack(prog(v, 0f, 280f))
            val s = painter.fitSize(words[wIdx], 275f, 860f, tf)
            for (e in 3 downTo 1) {
                painter.drawText(nc, words[wIdx], cx, cy + e * wave(tMs, e.toFloat(), 200f, 14f), s * (1f + e * 0.08f + v / 7000f), tf, strokeColor = col.accent, strokeWidth = 2f, alpha = (0.55f - e * 0.13f) * sceneAlpha, sx = k, sy = k)
            }
            painter.drawText(nc, words[wIdx], cx, cy + 8f, s * (1f + v / 8000f + beatVal * 0.05f), tf, fillColor = col.ink, alpha = sceneAlpha, sx = (2f - k).coerceIn(0.4f, 1.6f), sy = k.coerceIn(0.4f, 1.35f), rotRad = (if (wIdx % 2 == 1) 1f else -1f) * (0.02f + (1f - k) * 0.16f) + wave(tMs, 0f, 500f, 0.015f))
        }

        else -> { // "repeat"
            val w0 = words.first()
            drawEchoes(w0, 8)
            val n = min(3, words.size)
            val s = painter.fitSize(w0, 250f, 860f, tf)
            for (i in 0 until n) {
                if (u < i * 340f) continue
                val k = easeOutBack(prog(u, i * 340f, 300f))
                val hi = pModInt((tMs / 250f).toInt(), n) == i
                painter.drawText(nc, w0, cx + wave(tMs, i * 2.2f, 300f, 64f), cy + (i - (n - 1) * 0.5f) * 204f + wave(tMs, i.toFloat(), 250f, 7f), s * (if (hi) 1.07f else 1f), tf, fillColor = if (hi) col.ink else null, strokeColor = col.ink, strokeWidth = 4f, alpha = sceneAlpha, sx = k, sy = k)
            }
        }
    }
}

private fun renderCollageScene(
    nc: android.graphics.Canvas,
    painter: PosterPainter,
    tpl: String,
    u: Float,
    d: Float,
    p: Float,
    tMs: Float,
    beatVal: Float,
    sceneAlpha: Float,
    words: List<String>,
    fullText: String,
    isLatin: Boolean,
    tf: Typeface,
    altTf: Typeface,
    col: CollageColors,
    artworkBitmap: Bitmap?,
    context: Context,
    isMjTrack: Boolean,
    lineIdx: Int,
) {
    val cx = 640f
    val cy = 360f

    fun fitColumn(rows: List<String>, maxW: Float, maxH: Float, baseS: Float, useTf: Typeface = tf): Pair<List<Float>, Float> {
        val raw = rows.map { painter.fitSize(it, baseS, maxW, useTf) }
        val tot = raw.sumOf { (it * 1.15f).toDouble() }.toFloat().coerceAtLeast(1f)
        val z = min(1f, maxH / tot)
        return raw.map { it * z } to (tot * z)
    }

    fun drawConfetti(count: Int) {
        for (i in 0 until count) {
            val px = pMod(i * 431f + tMs * 0.055f * (if (i % 2 == 1) 1f else -1f), 1440f) - 80f
            val py = pMod(i * 277f - tMs * 0.028f, 880f) - 80f
            val rad = (14f + (i % 3) * 14f) * easeOutBack(prog(u, i * 70f, 360f)) * (1f + beatVal * 0.24f)
            painter.drawStar(nc, px, py, rad, if (i % 2 == 1) 4 else 8, tMs / (500f + i * 90f) * (if (i % 2 == 1) 1f else -1f), if (i % 3 != 0) col.dark else col.light, 0.84f * sceneAlpha)
        }
    }

    when (tpl) {
        "hero" -> {
            val rows = splitRows(words, if (words.size > 2) 2 else 1)
            val (sizes, totH) = fitColumn(rows, 920f, 480f, 300f)
            val tagWord = words.last().lowercase(Locale.US) + ".."
            val tagPositions = arrayOf(
                Triple(175f, 92f, 40f),
                Triple(1090f, 82f, 34f),
                Triple(100f, 370f, 28f),
                Triple(245f, 636f, 44f),
                Triple(1025f, 640f, 58f),
                Triple(1175f, 330f, 32f),
            )
            tagPositions.forEachIndexed { i, (px, py, s) ->
                val slide = (1f - easeOutExpo(prog(u, 170f + i * 80f, 440f))) * (if (px < cx) -640f else 640f)
                painter.drawTag(nc, tagWord, px + wave(tMs, i.toFloat(), 700f, 44f) + slide, py + wave(tMs, i * 2f, 480f, 16f), s, tf, wave(tMs, i.toFloat(), 900f, 0.1f), col.dark, col.light, (if (i % 2 == 1) 0.56f else 0.94f) * sceneAlpha)
            }
            var y = cy - totH * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.15f
                if (u >= i * 290f) {
                    val k = easeOutBack(prog(u, i * 290f, 380f))
                    painter.drawExtruded(
                        canvas = nc,
                        text = t,
                        px = cx + wave(tMs, i * 3f, 600f, 20f),
                        py = y + h * 0.5f,
                        sizePx = sizes[i],
                        tf = tf,
                        faceColor = if (i % 2 == 1) col.light else col.dark,
                        sideColor = if (i % 2 == 1) col.dark else col.light,
                        depth = (8f * easeOutExpo(prog(u, i * 290f + 120f, 480f)) + beatVal * 2f).roundToInt(),
                        tMs = tMs,
                        rotRad = -0.065f + wave(tMs, i.toFloat(), 750f, 0.024f),
                        skewX = -0.12f,
                        scale = k * (1f + beatVal * 0.04f),
                        alpha = sceneAlpha,
                        maxWidth = 960f,
                    )
                }
                y += h
            }
        }

        "stamp" -> {
            // NEW Collage Kinetic Stamp Grid: bold slamming tilted poster stamp cards
            val rows = splitRows(words, 3)
            val (sizes, totH) = fitColumn(rows, 820f, 500f, 225f, altTf)
            painter.drawMarquee(nc, "$fullText   ", 64f, 0.18f, tMs, 58f, tf, fillColor = col.bgLight, alpha = 0.72f * sceneAlpha)
            painter.drawMarquee(nc, "$fullText   ", 656f, -0.18f, tMs, 58f, tf, fillColor = col.bgLight, alpha = 0.72f * sceneAlpha)
            var y = cy - totH * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.15f
                val at = i * min(340f, d * 0.5f / rows.size.coerceAtLeast(1))
                if (u >= at) {
                    val slam = easeOutBack(prog(u, at, 320f))
                    val bw = painter.measureWidth(t, sizes[i], altTf) + 64f
                    val bh = h + 10f
                    val tilt = (if (i % 2 == 0) -0.045f else 0.045f) + wave(tMs, i.toFloat(), 600f, 0.015f)
                    val bgC = when (i % 3) { 0 -> col.light; 1 -> col.dark; else -> col.spark }
                    val fgC = if (i % 3 == 1) col.light else col.dark
                    nc.save()
                    nc.translate(cx + (if (i % 2 == 0) -36f else 36f), y + h * 0.5f)
                    nc.rotate((tilt * 180f / PI).toFloat())
                    val sc = slam * (1f + beatVal * 0.035f)
                    nc.scale(sc, sc)
                    painter.drawRect(nc, -bw * 0.5f + 12f, -bh * 0.5f + 12f, bw, bh, col.dark, 0.92f * sceneAlpha)
                    painter.drawRect(nc, -bw * 0.5f, -bh * 0.5f, bw, bh, bgC, sceneAlpha)
                    painter.drawText(nc, t, 0f, sizes[i] * 0.03f, sizes[i], altTf, fillColor = fgC, alpha = sceneAlpha)
                    nc.restore()
                }
                y += h
            }
            drawConfetti(5)
        }

        "wave" -> {
            // NEW Collage Kinetic Sine Ribbon: words ride a live sine wave with high-contrast pill badges
            painter.drawMarquee(nc, words.last(), cy, -0.22f, tMs, 340f, tf, strokeColor = col.bgLight, strokeWidth = 3.5f, alpha = 0.55f * sceneAlpha)
            val displayWords = words.take(6)
            val count = displayWords.size.coerceAtLeast(1)
            val spanW = 1040f
            val stepX = if (count > 1) spanW / (count - 1) else 0f
            val wordS = painter.fitSize(displayWords.maxByOrNull { it.length } ?: "", 135f, (spanW / count) * 1.45f, tf)
            displayWords.forEachIndexed { i, w ->
                val at = i * min(240f, d * 0.55f / count)
                if (u >= at) {
                    val k = easeOutBack(prog(u, at, 320f))
                    val px = if (count == 1) cx else 120f + i * stepX
                    val py = cy + sin(tMs / 360f + i * 0.95f) * 86f
                    val inv = i % 2 == 1
                    painter.drawTag(
                        canvas = nc,
                        text = w,
                        px = px,
                        py = py + (1f - k) * 160f,
                        sizePx = wordS * (1f + beatVal * 0.05f),
                        tf = tf,
                        rotRad = cos(tMs / 360f + i * 0.95f) * 0.12f,
                        bgColor = if (inv) col.light else col.dark,
                        fgColor = if (inv) col.dark else col.light,
                        alpha = sceneAlpha,
                    )
                }
            }
            drawConfetti(5)
        }

        "spotlight" -> {
            // NEW Collage Diagonal Two-Tone Split: razor-sharp diagonal black half + skewed extruded hero
            nc.save()
            nc.translate(cx, cy)
            val open = easeOutExpo(prog(u, 0f, 380f))
            nc.rotate((-14f + wave(tMs, 0f, 900f, 2f)))
            painter.drawRect(nc, -1000f, 0f, 2000f, 900f * open, col.dark, sceneAlpha)
            painter.drawRect(nc, -1000f, -6f, 2000f, 12f, col.light, 0.92f * sceneAlpha)
            nc.restore()

            val rows = splitRows(words, 2)
            val (sizes, totH) = fitColumn(rows, 920f, 440f, 240f)
            var y = cy - totH * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.15f
                val at = i * 240f
                if (u >= at) {
                    val k = easeOutBack(prog(u, at, 360f))
                    painter.drawExtruded(
                        canvas = nc,
                        text = t,
                        px = cx + (if (i == 0) -30f else 30f) + wave(tMs, i.toFloat(), 540f, 18f),
                        py = y + h * 0.5f,
                        sizePx = sizes[i],
                        tf = tf,
                        faceColor = if (i == 0) col.dark else col.light,
                        sideColor = if (i == 0) col.light else col.bgLight,
                        depth = 7,
                        tMs = tMs,
                        rotRad = -0.04f,
                        skewX = -0.10f,
                        scale = k * (1f + beatVal * 0.045f),
                        alpha = sceneAlpha,
                        maxWidth = 940f,
                    )
                }
                y += h
            }
            drawConfetti(4)
        }

        "collage" -> {
            val (_, key, _) = splitKeyword(words)
            painter.drawMarquee(nc, key, 215f, -0.30f, tMs, 380f, tf, fillColor = col.dark, alpha = prog(u, 0f, 200f) * sceneAlpha)
            painter.drawMarquee(nc, key, 590f, 0.20f, tMs, 220f, tf, strokeColor = col.bgLight, strokeWidth = 4f, alpha = sceneAlpha)
            val rows = splitRows(words, 3)
            val (sizes, totH) = fitColumn(rows, 740f, 500f, 235f)
            var y = cy - totH * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.15f
                val at = i * min(380f, d * 0.5f / rows.size.coerceAtLeast(1))
                if (u >= at) {
                    val k = easeOutBack(prog(u, at, 340f))
                    val r = (if (i % 2 == 1) 0.06f else -0.05f) + wave(tMs, i.toFloat(), 520f, 0.025f)
                    val px = cx + (if (rows.size > 1) (if (i % 2 == 1) 140f else -140f) else 0f) + wave(tMs, i.toFloat(), 620f, 30f) + (1f - k) * (if (i % 2 == 1) 780f else -780f)
                    val py = y + h * 0.5f + wave(tMs, i * 2f, 400f, 8f)
                    val bw = painter.measureWidth(t, sizes[i], tf) + 46f
                    nc.save()
                    nc.translate(px, py)
                    nc.rotate((r * 180f / PI).toFloat())
                    val sc = 1f + beatVal * 0.04f
                    nc.scale(sc, sc)
                    painter.drawRect(nc, -bw * 0.5f + 10f, -h * 0.5f + 12f, bw, h - 6f, col.dark, sceneAlpha)
                    painter.drawRect(nc, -bw * 0.5f, -h * 0.5f, bw, h - 6f, if (i % 2 == 1) col.bg else col.light, sceneAlpha)
                    painter.drawText(nc, t, 0f, sizes[i] * 0.03f, sizes[i], tf, fillColor = if (i % 2 == 1) col.light else col.dark, alpha = sceneAlpha)
                    nc.restore()
                }
                y += h
            }
            drawConfetti(5)
        }

        "frames" -> {
            nc.save()
            nc.translate(cx, cy)
            val cols = intArrayOf(col.dark, col.light, col.bg)
            val pFrac = pMod(tMs / 1400f, 1f)
            val baseStep = (tMs / 1400f).toInt()
            for (i in 6 downTo 0) {
                val s = 1.34f.pow(i + pFrac) * easeOutExpo(prog(u, 0f, 520f))
                nc.save()
                nc.rotate((wave(tMs, i.toFloat(), 900f, 0.05f) * 180f / PI).toFloat())
                painter.drawRect(nc, -200f * s, -245f * s, 400f * s, 490f * s, cols[pModInt(i - baseStep, 3)], sceneAlpha)
                nc.restore()
            }
            nc.rotate((wave(tMs, 0f, 800f, 0.025f) * 180f / PI).toFloat())
            painter.drawRect(nc, -215f, -265f, 430f, 530f, col.dark, sceneAlpha)

            nc.save()
            nc.clipRect(-195f, -245f, 195f, 245f)
            val zArt = 1.05f + p * 0.14f + beatVal * 0.025f
            nc.scale(zArt, zArt)
            if (artworkBitmap != null && !artworkBitmap.isRecycled && artworkBitmap.width > 0 && artworkBitmap.height > 0) {
                val kImg = max(390f / artworkBitmap.width, 490f / artworkBitmap.height)
                val dw = artworkBitmap.width * kImg
                val dh = artworkBitmap.height * kImg
                painter.rectF.set(-dw * 0.5f + wave(tMs, 0f, 900f, 8f), -dh * 0.5f, dw * 0.5f + wave(tMs, 0f, 900f, 8f), dh * 0.5f)
                painter.bmpPaint.alpha = (sceneAlpha * 255f).roundToInt().coerceIn(0, 255)
                nc.drawBitmap(artworkBitmap, null, painter.rectF, painter.bmpPaint)
                painter.bmpPaint.alpha = 255
                painter.drawRect(nc, -220f, -270f, 440f, 540f, col.dark, 0.30f * sceneAlpha)
            } else {
                painter.drawRect(nc, -240f, -290f, 480f, 580f, col.bgLight, sceneAlpha)
                painter.lineStrokePaint.strokeWidth = 20f
                for (i in 0 until 7) {
                    painter.lineStrokePaint.color = withAlphaArgb(if (i % 2 == 1) col.bg else col.dark, sceneAlpha)
                    nc.drawCircle(wave(tMs, i.toFloat(), 900f, 22f), 40f, pMod(i * 48f + tMs * 0.08f, 420f), painter.lineStrokePaint)
                }
            }
            nc.restore()

            val rows = splitRows(words, 3)
            rows.forEachIndexed { i, t ->
                val at = i * min(410f, d * 0.55f / rows.size.coerceAtLeast(1))
                if (u >= at) {
                    val py = if (rows.size == 1) 140f else -155f + i * (310f / (rows.size - 1))
                    painter.drawExtruded(nc, t, wave(tMs, i * 2f, 450f, 14f), py, painter.fitSize(t, 114f, 345f, tf), tf, col.light, col.dark, 5, tMs, scale = easeOutBack(prog(u, at, 320f)) * (1f + beatVal * 0.05f), alpha = sceneAlpha)
                }
            }
            painter.drawStar(nc, -215f, -265f, 60f * easeOutBack(prog(u, 260f, 360f)), 7, tMs / 900f, col.dark, sceneAlpha)
            painter.drawStar(nc, 215f, 265f, 44f * easeOutBack(prog(u, 420f, 360f)), 9, -tMs / 700f, col.light, sceneAlpha)
            nc.restore()
            drawConfetti(4)
        }

        "heart" -> {
            val rows = splitRows(words, 3)
            val (sizes, totH) = fitColumn(rows, 580f, 520f, 215f)
            painter.drawMarquee(nc, fullText, 55f, 0.12f, tMs, 50f, tf, fillColor = col.bgLight, alpha = sceneAlpha)
            painter.drawMarquee(nc, fullText, 670f, -0.12f, tMs, 50f, tf, fillColor = col.bgLight, alpha = sceneAlpha)
            var y = cy - totH * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.15f
                val at = i * min(380f, d * 0.5f / rows.size.coerceAtLeast(1))
                if (u >= at) {
                    painter.drawText(nc, t, 86f + wave(tMs, i * 2f, 500f, 16f) + (1f - easeOutExpo(prog(u, at, 320f))) * -540f, y + h * 0.5f, sizes[i] * (1f + beatVal * 0.035f), tf, fillColor = col.light, alpha = sceneAlpha, align = Paint.Align.LEFT, dropShadowColor = col.dark)
                }
                y += h
            }
            nc.save()
            nc.translate(955f + wave(tMs, 0f, 800f, 22f), cy - 16f + wave(tMs, 1f, 500f, 14f))
            val kH = easeOutBack(prog(u, 170f, 440f)) * (1f + beatVal * 0.12f)
            nc.scale(kH, kH)
            nc.rotate(((0.1f + wave(tMs, 0f, 700f, 0.08f)) * 180f / PI).toFloat())
            fun buildHeart(q: Float) {
                painter.path.reset()
                painter.path.moveTo(0f, 145f * q)
                painter.path.cubicTo(-260f * q, -30f * q, -125f * q, -210f * q, 0f, -78f * q)
                painter.path.cubicTo(125f * q, -210f * q, 260f * q, -30f * q, 0f, 145f * q)
                painter.path.close()
            }
            painter.lineStrokePaint.strokeWidth = 4f
            for (i in 0 until 4) {
                val q = 1f + pMod(tMs / 1100f + i / 4f, 1f) * 0.78f
                painter.lineStrokePaint.color = withAlphaArgb(col.light, (1.78f - q) * 0.72f * sceneAlpha)
                buildHeart(q)
                nc.drawPath(painter.path, painter.lineStrokePaint)
            }
            for (i in 0 until 5) {
                buildHeart(1f - i * 0.17f + wave(tMs, i.toFloat(), 260f, 0.025f))
                painter.rectPaint.color = withAlphaArgb(blendArgb(col.bg, col.dark, 0.22f + i * 0.14f), sceneAlpha)
                nc.drawPath(painter.path, painter.rectPaint)
                if (i == 0) {
                    painter.lineStrokePaint.strokeWidth = 5f
                    painter.lineStrokePaint.color = withAlphaArgb(col.light, sceneAlpha)
                    nc.drawPath(painter.path, painter.lineStrokePaint)
                }
            }
            nc.restore()
            drawConfetti(4)
        }

        "stretch" -> {
            val key = words.last()
            val lastChar = if (isLatin) {
                key.lastOrNull { it in "AEIOUY" }?.toString() ?: key.last().toString()
            } else {
                key
            }
            painter.drawMarquee(nc, fullText, 205f, -0.28f, tMs, 310f, tf, fillColor = col.dark, alpha = prog(u, 0f, 200f) * sceneAlpha)
            val s = 290f
            val cw = (painter.measureWidth(lastChar, s, tf) * 0.88f + 10f).coerceAtLeast(90f)
            val off = pMod(tMs * 0.42f, cw)
            nc.save()
            nc.translate((1f - easeOutExpo(prog(u, 100f, 460f))) * 1240f, 0f)
            var i = -1
            while (i * cw - off < 1280f + cw) {
                val px = i * cw - off
                painter.drawExtruded(nc, lastChar, px + cw * 0.5f, 460f + sin(px / 170f + tMs / 170f) * 40f, s, tf, col.dark, col.light, 8, tMs, rotRad = sin(px / 230f + tMs / 260f) * 0.09f, skewX = -0.18f, alpha = sceneAlpha, maxWidth = if (isLatin) 0f else 400f)
                i++
            }
            nc.restore()
            painter.drawTag(nc, fullText, 880f + wave(tMs, 0f, 600f, 60f), 638f + wave(tMs, 1f, 380f, 10f), 68f, tf, -0.06f + wave(tMs, 0f, 700f, 0.04f), col.light, col.bg, sceneAlpha)
            drawConfetti(4)
        }

        "slabs" -> {
            val rows = splitRows(words, 3)
            val step = min(440f, d * 0.6f / rows.size.coerceAtLeast(1))
            nc.save()
            nc.translate(cx, cy)
            nc.rotate(((wave(tMs, 0f, 900f, 0.06f) + 0.03f) * 180f / PI).toFloat())
            val kBg = easeOutBack(prog(u, 0f, 400f))
            painter.drawRect(nc, -340f * kBg, -310f * kBg, 680f * kBg, 620f * kBg, col.dark, sceneAlpha)
            painter.lineStrokePaint.color = withAlphaArgb(col.bgLight, sceneAlpha)
            painter.lineStrokePaint.strokeWidth = 3f
            painter.lineStrokePaint.pathEffect = painter.slabDash(tMs)
            nc.drawRect(-310f * kBg, -280f * kBg, 310f * kBg, 280f * kBg, painter.lineStrokePaint)
            painter.lineStrokePaint.pathEffect = null
            nc.restore()

            val (sizes, totH) = fitColumn(rows, 820f, 540f, 270f, altTf)
            var y = cy - totH * 0.5f
            val slabPals = arrayOf(col.light to col.bgLight, col.dark to col.light, col.bgLight to col.light)
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.15f
                val at = i * step
                if (u >= at) {
                    val zSlab = easeOutBack(prog(u, at, 340f))
                    painter.drawExtruded(nc, t, cx + (if (rows.size > 1) (if (i % 2 == 1) 155f else -155f) else 0f) + wave(tMs, i * 2f, 520f, 34f), y + h * 0.5f + wave(tMs, i.toFloat(), 370f, 10f), sizes[i], altTf, slabPals[i % 3].first, slabPals[i % 3].second, (5f + 3f * easeOutExpo(prog(u, at, 500f)) + beatVal * 2f).roundToInt(), tMs, rotRad = (if (i % 2 == 1) 0.07f else -0.09f) + wave(tMs, i.toFloat(), 680f, 0.04f), skewX = -0.14f, scale = zSlab, alpha = sceneAlpha, maxWidth = 860f)
                }
                y += h
            }
            drawConfetti(5)
        }

        else -> { // "calm"
            for (i in 0 until 36) {
                val py = pMod(i * 137f - tMs * (0.02f + (i % 5) * 0.012f), 720f)
                val px = pMod(i * 313f + wave(tMs, i.toFloat(), 900f, 36f), 1280f)
                painter.rectPaint.color = withAlphaArgb(col.light, (0.25f + 0.25f * wave(tMs, i.toFloat(), 300f)) * sceneAlpha)
                nc.drawCircle(px, py, 1.8f + (i % 4), painter.rectPaint)
            }
            nc.save()
            nc.translate(cx, cy)
            val zCalm = 0.88f + p * 0.16f
            nc.scale(zCalm, zCalm)
            val rows = splitRows(words, 2)
            val (sizes, totH) = fitColumn(rows, 840f, 400f, 165f)
            var y = -totH * 0.5f
            rows.forEachIndexed { i, t ->
                val h = sizes[i] * 1.15f
                val k = easeOutExpo(prog(u, i * 400f, 380f))
                painter.drawText(nc, t, 0f, y + h * 0.5f + (1f - k) * 58f + wave(tMs, i * 4f, 330f, 5f), sizes[i], tf, fillColor = col.light, alpha = prog(u, i * 400f, 200f) * sceneAlpha, maxWidth = 880f, dropShadowColor = col.dark)
                y += h
            }
            val (ornTf, ornCh) = pickPosterOrnament(context, lineIdx * 53 + 11, isMjTrack)
            val topW = if (rows.isNotEmpty()) painter.measureWidth(rows[0], sizes[0], tf) else 200f
            painter.drawText(nc, ornCh, topW * 0.5f + 56f, -totH * 0.5f - 10f, 74f * easeOutBack(prog(u, 600f, 300f)) * (1f + beatVal * 0.14f), ornTf, fillColor = col.spark, alpha = 0.94f * sceneAlpha, dropShadowColor = col.dark)
            nc.restore()
        }
    }
}
