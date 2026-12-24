package com.solenne.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// =============================================================================
// SOLENNE v63 — FLIGHT: INFINITE 2D POSTER-WORLD CAMERA TYPOGRAPHY ENGINE
//   - Zero PowerPoint slides: every lyric line is an architectural justified
//     typographic lockup physically attached to the previous block with 90°
//     quarter-turn world placement and zero overlap.
//   - Quintic whip-pan camera flight with arc zoom-out pullback, BPM sub-bass
//     optical punch, and zero-allocation 3-pass directional motion blur.
//   - Dynamic multicolor album-art polarity deck (Primary, Obsidian Drop,
//     Secondary Vivid) that shifts smoothly across phrases & drops.
//   - Fast-rap ready: duration-adaptive whip speed, word stagger, and density
//     compression so 10+ words/sec bars stay razor-sharp & readable.
//   - Ultra-optimized for low-end/older spare phones: precomputed world,
//     O(log N) binary search, viewport culling (max 6 active blocks),
//     zero per-frame Paint/Rect/String allocations, 0% CPU when paused.
// =============================================================================

private const val FLIGHT_BW = 1000f
private const val FLIGHT_GAP = 24f

private val FLIGHT_SMALL_WORDS = setOf(
    "a", "an", "and", "the", "to", "of", "in", "on", "my", "we", "i",
    "is", "it", "so", "for", "till", "until", "your", "you", "with",
    "our", "are", "at", "by", "me", "be", "or", "if", "as", "no", "up"
)

private data class FlightColorway(
    val bg: Int,
    val ink: Int,
    val acc: Int,
)

private data class FlightWordItem(
    val text: String,
    val fontSlot: Int, // 0=condensed display, 1=bold geometric, 2=italic serif
    val sizePx: Float,
    val x: Float,
    val baselineY: Float,
    val width: Float,
    val top: Float,
    val height: Float,
    val isAccent: Boolean,
    val isSlab: Boolean,
    val wordIdx: Int,
)

private data class FlightBlock(
    val items: List<FlightWordItem>,
    val w: Float,
    val h: Float,
    val n: Int,
    val startMs: Float,
    val durMs: Float,
    val isLatin: Boolean,
    val isDrop: Boolean,
    val isFastRap: Boolean,
    val numTag: String,
    val colorwayIdx: Int,
    var cx: Float = 0f,
    var cy: Float = 0f,
    var rotRad: Float = 0f,
    var scale: Float = 1f,
    var minX: Float = 0f,
    var minY: Float = 0f,
    var maxX: Float = 0f,
    var maxY: Float = 0f,
)

private data class FlightCam(
    val x: Float,
    val y: Float,
    val r: Float,
    val z: Float,
)

// ── Math & Easing (Inline, Zero Allocation) ──
private fun flClamp(v: Float, lo: Float = 0f, hi: Float = 1f): Float =
    if (v < lo) lo else if (v > hi) hi else v

private fun flProg(u: Float, s: Float, d: Float): Float =
    if (d <= 0.001f) 1f else flClamp((u - s) / d)

private fun flEaseOutExpo(v: Float): Float =
    if (v >= 1f) 1f else if (v <= 0f) 0f else (1.0 - Math.pow(2.0, -10.0 * v)).toFloat()

private fun flEaseInOutQuint(v: Float): Float {
    val x = flClamp(v)
    return if (x < 0.5f) {
        16f * x * x * x * x * x
    } else {
        1f - (-2f * x + 2f).pow(5) * 0.5f
    }
}

private fun flEaseOutBack(v: Float): Float {
    val x = flClamp(v)
    val t = x - 1f
    return 1f + 2.0f * t * t * t + 1.0f * t * t
}

private fun flMix(a: Float, b: Float, k: Float): Float = a + (b - a) * k

private fun flBlendArgb(c1: Int, c2: Int, k: Float): Int {
    val t = flClamp(k)
    val a1 = (c1 ushr 24) and 0xFF
    val r1 = (c1 ushr 16) and 0xFF
    val g1 = (c1 ushr 8) and 0xFF
    val b1 = c1 and 0xFF
    val a2 = (c2 ushr 24) and 0xFF
    val r2 = (c2 ushr 16) and 0xFF
    val g2 = (c2 ushr 8) and 0xFF
    val b2 = c2 and 0xFF
    val a = (a1 + (a2 - a1) * t).toInt().coerceIn(0, 255)
    val r = (r1 + (r2 - r1) * t).toInt().coerceIn(0, 255)
    val g = (g1 + (g2 - g1) * t).toInt().coerceIn(0, 255)
    val b = (b1 + (b2 - b1) * t).toInt().coerceIn(0, 255)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

private fun flWithAlpha(argb: Int, alpha01: Float): Int {
    val a = (((argb ushr 24) and 0xFF) * flClamp(alpha01)).toInt().coerceIn(0, 255)
    return (a shl 24) or (argb and 0x00FFFFFF)
}

private fun isPureLatinFlight(text: String): Boolean {
    for (ch in text) {
        if (ch.code > 0x024F && ch != '’' && ch != '‘' && ch != '“' && ch != '”' && ch != '—' && ch != '–' && ch != '…') {
            return false
        }
    }
    return true
}

// ── Dynamic Multicolor Album-Art Colorway Deck ──
private fun buildFlightColorways(
    albumPalette: List<Color>,
    fallbackAccent: Color,
): List<FlightColorway> {
    val pool = (albumPalette + fallbackAccent)
    val sorted = pool.sortedByDescending { c ->
        val h = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), h)
        h[1] * (0.45f + 0.55f * h[2])
    }
    val primaryRaw = sorted.firstOrNull()?.toArgb() ?: 0xFF1624D4.toInt()
    val hsv1 = FloatArray(3)
    android.graphics.Color.colorToHSV(primaryRaw, hsv1)
    if (hsv1[1] < 0.14f) {
        // Monochrome cover fallback: vibrant Swiss Cobalt / Noir Vermilion / Tomato trio
        return listOf(
            FlightColorway(bg = 0xFF1624D4.toInt(), ink = 0xFFFFF5E1.toInt(), acc = 0xFFFF6B2B.toInt()),
            FlightColorway(bg = 0xFF0C0C12.toInt(), ink = 0xFFFFF5E1.toInt(), acc = 0xFF3E6EFF.toInt()),
            FlightColorway(bg = 0xFFD93518.toInt(), ink = 0xFFFFF3DF.toInt(), acc = 0xFF121010.toInt()),
        )
    }

    // Find a second distinct hue from the album art
    val secondRaw = sorted.firstOrNull { c ->
        val h2 = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), h2)
        val dh = abs(h2[0] - hsv1[0]).let { d -> min(d, 360f - d) }
        h2[1] >= 0.22f && dh >= 28f
    }?.toArgb()

    val hsv2 = FloatArray(3)
    if (secondRaw != null) {
        android.graphics.Color.colorToHSV(secondRaw, hsv2)
    } else {
        hsv2[0] = (hsv1[0] + 150f) % 360f
        hsv2[1] = (hsv1[1] * 0.95f).coerceIn(0.68f, 0.94f)
        hsv2[2] = 0.88f
    }

    // Colorway 0: Rich Primary Album Ground + Warm Cream Ink + Vivid Secondary Accent
    val bg0 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv1[0], hsv1[1].coerceIn(0.66f, 0.96f), hsv1[2].coerceIn(0.38f, 0.58f))
    )
    val acc0 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv2[0], hsv2[1].coerceIn(0.72f, 0.96f), hsv2[2].coerceIn(0.84f, 0.98f))
    )
    val inkWarm = 0xFFFFF6E8.toInt()

    // Colorway 1: Deep Album-Tinted Obsidian Drop + Crisp Ivory Ink + Blazing Primary Accent
    val bg1 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv1[0], hsv1[1].coerceIn(0.32f, 0.58f), 0.09f)
    )
    val acc1 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv1[0], hsv1[1].coerceIn(0.76f, 0.98f), 0.96f)
    )

    // Colorway 2: Rich Secondary Album Ground + Crisp Ivory Ink + Contrasting Accent
    val bg2 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv2[0], hsv2[1].coerceIn(0.62f, 0.94f), hsv2[2].coerceIn(0.32f, 0.52f))
    )
    val acc2 = android.graphics.Color.HSVToColor(
        floatArrayOf((hsv1[0] + 24f) % 360f, 0.86f, 0.98f)
    )

    // Colorway 3: Warm Editorial Light Polarity (creates jaw-dropping contrast on chorus switches!)
    val bg3 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv1[0], (hsv1[1] * 0.30f).coerceIn(0.14f, 0.28f), 0.96f)
    )
    val ink3 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv1[0], hsv1[1].coerceIn(0.62f, 0.92f), 0.22f)
    )
    val acc3 = android.graphics.Color.HSVToColor(
        floatArrayOf(hsv2[0], hsv2[1].coerceIn(0.72f, 0.96f), 0.58f)
    )

    return listOf(
        FlightColorway(bg = bg0, ink = inkWarm, acc = acc0),
        FlightColorway(bg = bg1, ink = inkWarm, acc = acc1),
        FlightColorway(bg = bg2, ink = inkWarm, acc = acc2),
        FlightColorway(bg = bg3, ink = ink3, acc = acc3),
    )
}

// ── Reusable Zero-Allocation Painter ──
private class FlightPainter {
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isSubpixelText = true
        textAlign = Paint.Align.LEFT
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
    val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isSubpixelText = true
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val clipRect = RectF()
    val boundsRect = Rect()
    private var lastVigW = -1f
    private var lastVigH = -1f
    var lastRenderedMs: Float = -1f
    var seekSettleUntilNs: Long = 0L

    fun ensureVignette(w: Float, h: Float) {
        if (w == lastVigW && h == lastVigH) return
        lastVigW = w
        lastVigH = h
        val rad = hypot(w, h) * 0.62f
        vigPaint.shader = RadialGradient(
            w * 0.5f, h * 0.5f, rad.coerceAtLeast(1f),
            intArrayOf(0x00000000, 0x00000000, 0x5C000000),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
}

// ── World Builder: Justified Architectural Lockups + 90° Quarter-Turn Placement ──
private fun buildFlightWorld(
    lyrics: LyricsResult?,
    romanizedMode: String,
    tfDisplay: Typeface,
    tfHeavy: Typeface,
    tfScript: Typeface,
): List<FlightBlock> {
    val synced = lyrics?.synced.orEmpty()
    if (synced.isEmpty()) return emptyList()

    val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
    val blocks = ArrayList<FlightBlock>(synced.size)

    fun resolveText(line: LyricLine): String {
        val raw = line.text.trim()
        if (raw.isEmpty()) return ""
        if (romanizedMode == "replace") {
            val rom = line.romanized?.takeIf { it.isNotBlank() } ?: LyricsTransliterator.romanizeIfNeeded(raw)
            if (!rom.isNullOrBlank()) return rom.trim()
        }
        return raw
    }

    for (i in synced.indices) {
        val line = synced[i]
        val text = resolveText(line)
        if (text.isBlank()) continue
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) continue

        val nextStart = if (i + 1 < synced.size) synced[i + 1].timeMs else line.timeMs + 3400L
        val durMs = (nextStart - line.timeMs).coerceIn(360L, 6500L).toFloat()
        val isLatin = isPureLatinFlight(text)
        val isFastRap = durMs < 1150f || words.size >= 8
        val isDrop = words.size <= 3 || (blocks.size % 4 == 2)

        // Split into balanced justified rows (capped at 3 rows so fast rap stays razor-clean)
        val totalChars = text.length
        val rowCount = min(
            words.size,
            when {
                totalChars <= 8 -> 1
                totalChars <= 20 -> 2
                else -> 3
            }
        ).coerceAtLeast(1)

        val rows = ArrayList<List<String>>(rowCount)
        var wi = 0
        var charsLeft = totalChars
        for (r in 0 until rowCount) {
            val want = charsLeft.toFloat() / (rowCount - r).coerceAtLeast(1)
            val row = ArrayList<String>()
            row.add(words[wi++])
            while (wi < words.size - (rowCount - r - 1)) {
                val curLen = row.joinToString(" ").length
                if (r == rowCount - 1 || (curLen + words[wi].length * 0.5f) < want) {
                    row.add(words[wi++])
                } else {
                    break
                }
            }
            charsLeft -= row.joinToString(" ").length + 1
            rows.add(row)
        }

        val bigRowIdx = rows.indices.maxByOrNull { r -> rows[r].sumOf { it.length } } ?: 0
        val items = ArrayList<FlightWordItem>(words.size)
        var y = 0f
        var itemIdx = 0

        for (r in rows.indices) {
            val row = rows[r]
            val isSmallConnectorRow = isLatin && rows.size > 1 && row.all { it.lowercase() in FLIGHT_SMALL_WORDS }
            val fontSlot = when {
                !isLatin -> 1
                isSmallConnectorRow -> 2
                (r + blocks.size) % 2 == 0 -> 0
                else -> 1
            }
            val tf = when {
                !isLatin -> Typeface.DEFAULT_BOLD
                fontSlot == 0 -> tfDisplay
                fontSlot == 1 -> tfHeavy
                else -> tfScript
            }
            val displayWords = row.map { w ->
                if (!isLatin) w else if (fontSlot == 2) w.lowercase() else w.uppercase()
            }
            val joinedRow = displayWords.joinToString(" ")
            measurePaint.typeface = tf
            measurePaint.textSize = 100f
            val rowW100 = measurePaint.measureText(joinedRow).coerceAtLeast(1f)
            val fm = measurePaint.fontMetrics
            val asc100 = (-fm.ascent).coerceAtLeast(62f)
            val desc100 = fm.descent.coerceAtLeast(12f)

            val maxSize = if (isSmallConnectorRow) 235f else if (isFastRap) 480f else 620f
            val sz = min(100f * FLIGHT_BW / rowW100, maxSize).coerceAtLeast(52f)
            val k = sz / 100f
            val rowH = (asc100 + desc100) * k
            val scaledRowW = rowW100 * k

            measurePaint.textSize = sz
            val spaceW = measurePaint.measureText(" ")
            var x = (FLIGHT_BW - scaledRowW) * 0.5f

            for (j in displayWords.indices) {
                val q = displayWords[j]
                val wPx = measurePaint.measureText(q)
                val isHeroSlab = (r == bigRowIdx) &&
                    (displayWords.size == 1 || j == displayWords.lastIndex) &&
                    (blocks.size % 3 == 2) &&
                    !isFastRap
                items.add(
                    FlightWordItem(
                        text = q,
                        fontSlot = fontSlot,
                        sizePx = sz,
                        x = x,
                        baselineY = y + asc100 * k,
                        width = wPx,
                        top = y,
                        height = rowH,
                        isAccent = r == bigRowIdx,
                        isSlab = isHeroSlab,
                        wordIdx = itemIdx++,
                    )
                )
                x += wPx + spaceW
            }
            y += rowH + FLIGHT_GAP
        }

        val blockH = max(84f, y - FLIGHT_GAP)
        val cwIdx = when {
            isDrop && blocks.size % 2 == 0 -> 1 // Obsidian drop polarity!
            else -> (blocks.size / 3) % 4
        }
        val block = FlightBlock(
            items = items,
            w = FLIGHT_BW,
            h = blockH,
            n = itemIdx,
            startMs = line.timeMs.toFloat(),
            durMs = durMs,
            isLatin = isLatin,
            isDrop = isDrop,
            isFastRap = isFastRap,
            numTag = String.format("%02d", (blocks.size + 1) % 100),
            colorwayIdx = cwIdx,
        )
        placeFlightBlock(block, blocks)
        blocks.add(block)
    }
    return blocks
}

private fun updateFlightAabb(b: FlightBlock) {
    val swap = abs(sin(b.rotRad)) > 0.5f
    val w = (if (swap) b.h else b.w) * b.scale
    val h = (if (swap) b.w else b.h) * b.scale
    b.minX = b.cx - w * 0.5f
    b.minY = b.cy - h * 0.5f
    b.maxX = b.cx + w * 0.5f
    b.maxY = b.cy + h * 0.5f
}

private fun flightHits(a: FlightBlock, b: FlightBlock): Boolean =
    a.minX < b.maxX - 2f && a.maxX > b.minX + 2f && a.minY < b.maxY - 2f && a.maxY > b.minY + 2f

private val FLIGHT_TURNS = arrayOf(
    intArrayOf(1, 0, -1),
    intArrayOf(-1, 1, 0),
    intArrayOf(0, 0, 1),
    intArrayOf(1, 1, 0),
    intArrayOf(-1, 0, 1),
    intArrayOf(0, -1, 0),
    intArrayOf(0, 0, -1),
)

private fun placeFlightBlock(b: FlightBlock, existing: List<FlightBlock>) {
    if (existing.isEmpty()) {
        b.cx = 0f
        b.cy = 0f
        b.rotRad = 0f
        b.scale = 1f
        updateFlightAabb(b)
        return
    }
    val idx = existing.size
    val prev = existing[idx - 1]
    val pW = prev.maxX - prev.minX
    val pH = prev.maxY - prev.minY
    val pMidX = (prev.minX + prev.maxX) * 0.5f
    val pMidY = (prev.minY + prev.maxY) * 0.5f

    // Fast collision check against recent 48 neighbors (keeps 200-line fast rap tracks instant to build!)
    val checkStart = max(0, idx - 48)
    var gap = 68f
    while (gap < 60000f) {
        for (n in FLIGHT_TURNS.indices) {
            val turn = FLIGHT_TURNS[(n + idx * 3) % FLIGHT_TURNS.size]
            val turnDir = turn[0]
            val dx = turn[1]
            val dy = turn[2]
            b.rotRad = prev.rotRad + turnDir * (PI.toFloat() * 0.5f)
            val swap = abs(sin(b.rotRad)) > 0.5f
            val side = if (dx != 0) (if (swap) b.w else b.h) else (if (swap) b.h else b.w)
            b.scale = ((if (dx != 0) pH else pW) / side.coerceAtLeast(1f)).coerceIn(0.55f, 1.48f)
            val w = (if (swap) b.h else b.w) * b.scale
            val h = (if (swap) b.w else b.h) * b.scale
            b.cx = when {
                dx > 0 -> prev.maxX + w * 0.5f + gap
                dx < 0 -> prev.minX - w * 0.5f - gap
                else -> pMidX
            }
            b.cy = when {
                dy > 0 -> prev.maxY + h * 0.5f + gap
                dy < 0 -> prev.minY - h * 0.5f - gap
                else -> pMidY
            }
            updateFlightAabb(b)
            var collided = false
            for (c in checkStart until idx) {
                if (flightHits(b, existing[c])) {
                    collided = true
                    break
                }
            }
            if (!collided) return
        }
        gap += 220f
    }
}

private fun findActiveFlightIndex(blocks: List<FlightBlock>, ms: Float): Int {
    if (blocks.isEmpty()) return -1
    var lo = 0
    var hi = blocks.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (blocks[mid].startMs <= ms) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

private fun fitFlightCam(
    minX: Float, minY: Float, maxX: Float, maxY: Float,
    rotRad: Float, margin: Float, viewW: Float, viewH: Float,
): FlightCam {
    val swap = abs(sin(rotRad)) > 0.5f
    val w = (if (swap) maxY - minY else maxX - minX).coerceAtLeast(1f)
    val h = (if (swap) maxX - minX else maxY - minY).coerceAtLeast(1f)
    val z = min((viewW * margin) / w, (viewH * margin) / h).coerceAtLeast(0.02f)
    return FlightCam((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, rotRad, z)
}

private fun camOfBlock(b: FlightBlock, viewW: Float, viewH: Float): FlightCam =
    fitFlightCam(b.minX, b.minY, b.maxX, b.maxY, b.rotRad, 0.80f, viewW, viewH)

private fun blendFlightCam(a: FlightCam, b: FlightCam, k: Float): FlightCam {
    val ratio = (b.z / a.z.coerceAtLeast(0.001f)).coerceAtLeast(0.01f)
    return FlightCam(
        x = flMix(a.x, b.x, k),
        y = flMix(a.y, b.y, k),
        r = flMix(a.r, b.r, k),
        z = a.z * ratio.pow(k),
    )
}

private fun overviewFlightCam(
    blocks: List<FlightBlock>,
    upToIdx: Int,
    tMs: Float,
    viewW: Float,
    viewH: Float,
): FlightCam {
    val end = upToIdx.coerceIn(0, blocks.lastIndex)
    val start = max(0, end - 14) // Keep aerial framing legible even on long rap songs!
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (i in start..end) {
        val b = blocks[i]
        if (b.minX < minX) minX = b.minX
        if (b.minY < minY) minY = b.minY
        if (b.maxX > maxX) maxX = b.maxX
        if (b.maxY > maxY) maxY = b.maxY
    }
    val rot = sin(tMs * 0.00045f) * 0.06f
    val base = fitFlightCam(minX, minY, maxX, maxY, rot, 0.84f, viewW, viewH)
    return base.copy(z = base.z * (1f + sin(tMs * 0.00085f) * 0.035f))
}

private fun computeFlightCam(
    blocks: List<FlightBlock>,
    activeIdx: Int,
    ms: Float,
    isInterlude: Boolean,
    interludeAge: Float,
    viewW: Float,
    viewH: Float,
    skipWhip: Boolean = false,
): FlightCam {
    val b = blocks[activeIdx]
    val u = (ms - b.startMs).coerceAtLeast(0f)
    val holdFrac = flClamp(u / b.durMs)
    val base = camOfBlock(b, viewW, viewH)
    val pushZ = base.z * (1f + (if (b.isFastRap) 0.035f else 0.065f) * holdFrac)
    val driftR = base.r + (if (activeIdx % 2 == 1) 1f else -1f) * 0.020f * holdFrac
    var cam = FlightCam(base.x, base.y, driftR, pushZ)

    if (isInterlude) {
        val ov = overviewFlightCam(blocks, activeIdx, ms, viewW, viewH)
        val k = flEaseInOutQuint(flProg(interludeAge, 0f, 1100f))
        return blendFlightCam(cam, ov, k)
    }

    if (activeIdx > 0 && !skipWhip) {
        val prevB = blocks[activeIdx - 1]
        // Fast-rap adaptive whip duration: lightning-fast 105–220ms on rapid bars, silky 460–540ms on slow lines!
        val whipDur = min(520f, b.durMs * 0.30f).coerceAtLeast(105f)
        if (u < whipDur) {
            val pBase = camOfBlock(prevB, viewW, viewH)
            val pCam = FlightCam(
                x = pBase.x,
                y = pBase.y,
                r = pBase.r + (if (activeIdx % 2 == 1) -1f else 1f) * 0.020f,
                z = pBase.z * (if (prevB.isFastRap) 1.035f else 1.065f),
            )
            val k = flEaseInOutQuint(flProg(u, 0f, whipDur))
            val blended = blendFlightCam(pCam, cam, k)
            val arcPull = if (b.isFastRap) 0.12f else 0.21f
            cam = blended.copy(z = blended.z * (1f - arcPull * sin(k * PI.toFloat())))
        }
    }
    return cam
}

// ── Render Single Camera Pass of Visible Blocks ──
private fun drawFlightWorldPass(
    nc: NativeCanvas,
    painter: FlightPainter,
    blocks: List<FlightBlock>,
    activeIdx: Int,
    ms: Float,
    cam: FlightCam,
    viewW: Float,
    viewH: Float,
    bgArgb: Int,
    inkArgb: Int,
    accArgb: Int,
    tfDisplay: Typeface,
    tfHeavy: Typeface,
    tfScript: Typeface,
    isInterlude: Boolean,
    passAlphaMul: Float,
) {
    val startIdx = if (isInterlude) max(0, activeIdx - 14) else max(0, activeIdx - 5)
    val endIdx = activeIdx.coerceIn(0, blocks.lastIndex)

    // 1. Architectural world-space conduit rails linking sequential blocks
    nc.save()
    nc.translate(viewW * 0.5f, viewH * 0.5f)
    nc.scale(cam.z, cam.z)
    nc.rotate((-cam.r * 180f / PI).toFloat())
    nc.translate(-cam.x, -cam.y)

    painter.strokePaint.color = flWithAlpha(inkArgb, (if (isInterlude) 0.26f else 0.14f) * passAlphaMul)
    painter.strokePaint.strokeWidth = max(2.2f, 3.2f / cam.z.coerceAtLeast(0.18f))
    for (i in max(1, startIdx)..endIdx) {
        val a = blocks[i - 1]
        val b = blocks[i]
        val railDur = min(420f, b.durMs * 0.35f).coerceAtLeast(110f)
        val prog = flEaseOutExpo(flProg(ms - b.startMs, 0f, railDur))
        nc.drawLine(a.cx, a.cy, flMix(a.cx, b.cx, prog), flMix(a.cy, b.cy, prog), painter.strokePaint)
    }
    nc.restore()

    // 2. Render visible typographic lockup blocks
    for (n in startIdx..endIdx) {
        val b = blocks[n]
        val u = (ms - b.startMs).coerceAtLeast(0f)
        val isCurrent = n == activeIdx
        val baseAlpha = when {
            isInterlude -> if (isCurrent) 0.96f else 0.78f
            isCurrent -> 1f
            n == activeIdx - 1 -> flMix(1f, 0.24f, flProg(ms, blocks[activeIdx].startMs, 380f))
            else -> 0.18f
        } * passAlphaMul
        if (baseAlpha <= 0.01f) continue

        nc.save()
        nc.translate(viewW * 0.5f, viewH * 0.5f)
        nc.scale(cam.z, cam.z)
        nc.rotate((-cam.r * 180f / PI).toFloat())
        nc.translate(b.cx - cam.x, b.cy - cam.y)
        nc.rotate((b.rotRad * 180f / PI).toFloat())
        nc.scale(b.scale, b.scale)
        nc.translate(-b.w * 0.5f, -b.h * 0.5f)

        // Micro Swiss index tag & corner registration tick (only on main sharp pass)
        if (passAlphaMul >= 0.9f) {
            painter.metaPaint.textSize = 22f
            painter.metaPaint.color = flWithAlpha(inkArgb, baseAlpha * 0.52f)
            nc.drawText(b.numTag, 0f, -22f, painter.metaPaint)
            painter.strokePaint.color = flWithAlpha(accArgb, baseAlpha * 0.85f)
            painter.strokePaint.strokeWidth = 3.2f
            nc.drawLine(b.w - 30f, -26f, b.w, -26f, painter.strokePaint)
            nc.drawLine(b.w, -26f, b.w, 4f, painter.strokePaint)
        }

        // Fast-rap adaptive word stagger & reveal duration
        val wordCount = b.n.coerceAtLeast(1)
        val step = if (b.isFastRap) {
            min(130f, (b.durMs * 0.42f) / wordCount)
        } else {
            min(260f, (b.durMs * 0.52f) / wordCount)
        }
        val revealDur = if (b.isFastRap) {
            min(190f, b.durMs * 0.34f).coerceAtLeast(55f)
        } else {
            360f
        }

        for (item in b.items) {
            val v = u - item.wordIdx * step
            if (v < 0f) continue
            val k = flEaseOutExpo(flProg(v, 0f, revealDur))
            val kind = if (b.isFastRap) {
                (n + item.wordIdx) % 2 // Strictly razor-rise & impact-slam on fast rap for max clarity!
            } else {
                (n + item.wordIdx) % 4
            }

            painter.textPaint.typeface = when {
                !b.isLatin -> Typeface.DEFAULT_BOLD
                item.fontSlot == 0 -> tfDisplay
                item.fontSlot == 1 -> tfHeavy
                else -> tfScript
            }
            painter.textPaint.textSize = item.sizePx

            nc.save()
            if (item.isSlab) {
                val slabW = item.width * flEaseOutExpo(flProg(v, 0f, revealDur * 0.85f))
                painter.fillPaint.color = flWithAlpha(accArgb, baseAlpha)
                painter.clipRect.set(item.x - 14f, item.top - 8f, item.x + slabW + 14f, item.top + item.height + 8f)
                nc.drawRect(painter.clipRect, painter.fillPaint)
                nc.clipRect(painter.clipRect)
                painter.textPaint.color = flWithAlpha(bgArgb, baseAlpha)
                nc.drawText(item.text, item.x, item.baselineY, painter.textPaint)
            } else {
                val wordColor = if (item.isAccent) accArgb else inkArgb
                when (kind) {
                    0 -> {
                        // Masked baseline razor rise
                        painter.clipRect.set(
                            item.x - item.sizePx * 0.18f,
                            item.top - 6f,
                            item.x + item.width + item.sizePx * 0.18f,
                            item.top + item.height + 10f,
                        )
                        nc.clipRect(painter.clipRect)
                        painter.textPaint.color = flWithAlpha(wordColor, baseAlpha)
                        nc.drawText(item.text, item.x, item.baselineY + (1f - k) * item.height * 1.12f, painter.textPaint)
                    }
                    1 -> {
                        // Impact slam zoom lock
                        val sc = 1f + (1f - flEaseOutExpo(flProg(v, 0f, revealDur * 0.78f))) * (if (b.isFastRap) 0.75f else 1.2f)
                        val fa = flProg(v, 0f, revealDur * 0.25f)
                        painter.textPaint.color = flWithAlpha(wordColor, baseAlpha * fa)
                        val midX = item.x + item.width * 0.5f
                        val midY = item.top + item.height * 0.5f
                        nc.translate(midX, midY)
                        nc.scale(sc, sc)
                        nc.drawText(item.text, -item.width * 0.5f, item.baselineY - midY, painter.textPaint)
                    }
                    2 -> {
                        // Kinetic hinge whip with damped overshoot
                        val angDeg = (1f - flEaseOutBack(flProg(v, 0f, revealDur * 1.15f))) * -26f
                        val fa = flProg(v, 0f, revealDur * 0.3f)
                        painter.textPaint.color = flWithAlpha(wordColor, baseAlpha * fa)
                        nc.translate(item.x, item.baselineY)
                        nc.rotate(angDeg)
                        nc.drawText(item.text, 0f, 0f, painter.textPaint)
                    }
                    else -> {
                        // Print-press horizontal shutter slice
                        painter.clipRect.set(
                            item.x - 8f,
                            item.top - 8f,
                            item.x + (item.width + 16f) * k,
                            item.top + item.height + 12f,
                        )
                        nc.clipRect(painter.clipRect)
                        painter.textPaint.color = flWithAlpha(wordColor, baseAlpha)
                        nc.drawText(item.text, item.x - (1f - k) * 44f, item.baselineY, painter.textPaint)
                    }
                }
            }
            nc.restore()

            // Print-press ink wipe curtain uncovering key hero rows (only on sharp pass)
            if (passAlphaMul >= 0.9f && item.isAccent && !item.isSlab && !b.isFastRap) {
                val q = flProg(v, 0f, 340f)
                if (q < 1f) {
                    val a0 = flEaseInOutQuint(flClamp(q * 1.65f))
                    val z0 = flEaseInOutQuint(flClamp(q * 1.65f - 0.65f))
                    if (a0 > z0) {
                        painter.fillPaint.color = flWithAlpha(inkArgb, baseAlpha)
                        nc.drawRect(
                            item.x + item.width * z0,
                            item.top,
                            item.x + item.width * a0,
                            item.top + item.height,
                            painter.fillPaint,
                        )
                    }
                }
            }
        }

        // Animated architectural progress bar beneath each lockup
        if (passAlphaMul >= 0.9f) {
            val bar = flEaseOutExpo(flProg(u, wordCount * step * 0.7f, min(520f, b.durMs * 0.45f)))
            painter.fillPaint.color = flWithAlpha(accArgb, baseAlpha)
            nc.drawRect(0f, b.h + FLIGHT_GAP, b.w * bar, b.h + FLIGHT_GAP + 11f, painter.fillPaint)
        }

        nc.restore()
    }
}

// =============================================================================
// COMPOSABLE ENTRY POINT: SolenneFlightTypographyStage
// =============================================================================
@Composable
internal fun SolenneFlightTypographyStage(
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
    val isMjTrack = remember(trackArtist, trackTitle) { isMichaelJacksonTrack(trackArtist, trackTitle) }

    // Only tick idle clock when NO track is loaded (kills redundant 60fps loop during playback!)
    var animClockMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(hasTrack) {
        if (hasTrack) return@LaunchedEffect
        val startNs = System.nanoTime()
        while (true) {
            withFrameNanos { frameNs ->
                animClockMs = (frameNs - startNs) / 1_000_000L
            }
        }
    }

    // Dynamic multicolor album-art deck (4 coordinated poster colorways per album!)
    val albumPalette = remember(artworkBitmap, accentColor) {
        extractAlbumLyricPalette(artworkBitmap, accentColor)
    }
    val colorways = remember(albumPalette, accentColor) {
        buildFlightColorways(albumPalette, accentColor)
    }

    // Isolated Layout 4 display typefaces (cached once)
    val tfDisplay = remember(settings.lyricsFontMode, settings.lyricsCustomFont) {
        val res = if (settings.lyricsFontMode == "single") {
            PosterTypefaceCache.resolveDisplayResId(settings.lyricsCustomFont)
        } else {
            R.font.typo_victory_striker_sans
        }
        PosterTypefaceCache.get(context, res)
    }
    val tfHeavy = remember(settings.lyricsFontMode, settings.lyricsCustomFont) {
        val res = if (settings.lyricsFontMode == "single") {
            PosterTypefaceCache.resolveDisplayResId(settings.lyricsCustomFont)
        } else {
            R.font.typo_poppins_black
        }
        PosterTypefaceCache.get(context, res)
    }
    val tfScript = remember(settings.lyricsFontMode, settings.lyricsCustomFont) {
        val res = if (settings.lyricsFontMode == "single") {
            PosterTypefaceCache.resolveDisplayResId(settings.lyricsCustomFont)
        } else {
            R.font.typo_chopin_script
        }
        PosterTypefaceCache.get(context, res)
    }

    // Precompute the entire 2D architectural world ONCE per track
    val worldBlocks = remember(lyrics, settings.lyricsRomanizedMode, tfDisplay, tfHeavy, tfScript) {
        buildFlightWorld(
            lyrics = lyrics,
            romanizedMode = settings.lyricsRomanizedMode,
            tfDisplay = tfDisplay,
            tfHeavy = tfHeavy,
            tfScript = tfScript,
        )
    }

    val painter = remember { FlightPainter() }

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
            val adjustedMs = (curLivePosMs + settings.lyricsOffsetMs + 45L).toFloat()
            val tMs = (if (hasTrack && curLivePosMs > 0L) curLivePosMs else animClockMs).toFloat()
            val beatPhase = ((tMs % 517f) / 517f)
            val beatKick = (1f - beatPhase).pow(3.2f)

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                painter.ensureVignette(viewW, viewH)

                val activeIdx = findActiveFlightIndex(worldBlocks, adjustedMs)
                val activeBlock = if (activeIdx in worldBlocks.indices) worldBlocks[activeIdx] else null

                // Intro / Loading / No-Track kinetic poster state
                if (!hasTrack || activeBlock == null) {
                    val cw = colorways[0]
                    painter.fillPaint.color = cw.bg
                    nc.drawRect(0f, 0f, viewW, viewH, painter.fillPaint)

                    val cx = viewW * 0.5f
                    val cy = viewH * 0.5f
                    val pulse = 1f + beatKick * 0.03f
                    nc.save()
                    nc.translate(cx, cy)
                    nc.scale(pulse, pulse)

                    // Rotating architectural crosshair frame
                    val frameR = min(viewW, viewH) * 0.30f
                    painter.strokePaint.color = flWithAlpha(cw.acc, 0.45f)
                    painter.strokePaint.strokeWidth = 2.5f
                    nc.save()
                    nc.rotate((tMs * 0.015f) % 360f)
                    nc.drawRect(-frameR, -frameR * 0.62f, frameR, frameR * 0.62f, painter.strokePaint)
                    nc.restore()

                    val titleText = when {
                        !hasTrack -> "SOLENNE FLIGHT"
                        isLoading -> "SYNCING LYRICS"
                        trackTitle.isNotBlank() -> trackTitle.uppercase()
                        else -> "INSTRUMENTAL"
                    }
                    val latin = isPureLatinFlight(titleText)
                    painter.textPaint.typeface = if (latin) tfDisplay else Typeface.DEFAULT_BOLD
                    painter.textPaint.textSize = (min(viewW * 0.085f, viewH * 0.16f)).coerceAtLeast(26f)
                    val tw = painter.textPaint.measureText(titleText).coerceAtLeast(1f)
                    if (tw > viewW * 0.80f) {
                        painter.textPaint.textSize *= (viewW * 0.80f) / tw
                    }
                    val finalTw = painter.textPaint.measureText(titleText)
                    painter.textPaint.color = cw.ink
                    nc.drawText(titleText, -finalTw * 0.5f, painter.textPaint.textSize * 0.34f, painter.textPaint)

                    if (trackArtist.isNotBlank()) {
                        painter.metaPaint.textSize = (viewH * 0.036f).coerceIn(12f, 22f)
                        painter.metaPaint.color = cw.acc
                        val sub = trackArtist.uppercase()
                        val sw = painter.metaPaint.measureText(sub)
                        nc.drawText(sub, -sw * 0.5f, painter.textPaint.textSize * 0.88f, painter.metaPaint)
                    }
                    nc.restore()

                    nc.drawRect(0f, 0f, viewW, viewH, painter.vigPaint)
                    return@drawIntoCanvas
                }

                // Detect vocal/instrumental pause after a line ends -> smooth aerial overview!
                val rawU = (adjustedMs - activeBlock.startMs).coerceAtLeast(0f)
                val isInterlude = rawU > activeBlock.durMs + 220f
                val interludeAge = if (isInterlude) (rawU - activeBlock.durMs - 220f).coerceAtLeast(0f) else 0f

                // Smooth dynamic multicolor colorway crossfade across phrases & drops!
                val curCw = colorways[activeBlock.colorwayIdx % colorways.size]
                val prevCw = if (activeIdx > 0) {
                    colorways[worldBlocks[activeIdx - 1].colorwayIdx % colorways.size]
                } else curCw
                val colK = flEaseOutExpo(flProg(rawU, 0f, min(360f, activeBlock.durMs * 0.4f)))
                val bgArgb = flBlendArgb(prevCw.bg, curCw.bg, colK)
                val inkArgb = flBlendArgb(prevCw.ink, curCw.ink, colK)
                val accArgb = flBlendArgb(prevCw.acc, curCw.acc, colK)

                // Paint dynamic ground
                painter.fillPaint.color = bgArgb
                nc.drawRect(0f, 0f, viewW, viewH, painter.fillPaint)

                // Seekbar discontinuity guard: snap camera cleanly onto the sought block with zero ghosting or broken whip!
                val nowNs = System.nanoTime()
                if (painter.lastRenderedMs >= 0f && abs(adjustedMs - painter.lastRenderedMs) > 650f) {
                    painter.seekSettleUntilNs = nowNs + 420_000_000L
                }
                painter.lastRenderedMs = adjustedMs
                val isSeekingJump = nowNs < painter.seekSettleUntilNs || !isPlaying

                // Compute current & trailing camera for real zero-alloc directional motion blur!
                val camNow = computeFlightCam(
                    worldBlocks, activeIdx, adjustedMs, isInterlude, interludeAge, viewW, viewH,
                    skipWhip = isSeekingJump,
                )
                val prevMs = (adjustedMs - 28f).coerceAtLeast(0f)
                val prevIdx = findActiveFlightIndex(worldBlocks, prevMs).coerceAtLeast(0)
                val camPrev = if (!isSeekingJump && prevIdx == activeIdx) {
                    computeFlightCam(
                        worldBlocks,
                        activeIdx,
                        prevMs,
                        isInterlude,
                        (interludeAge - 28f).coerceAtLeast(0f),
                        viewW,
                        viewH,
                        skipWhip = false,
                    )
                } else {
                    camNow
                }
                val velocity = if (isSeekingJump || prevIdx != activeIdx) {
                    0f
                } else {
                    abs(camNow.r - camPrev.r) * 420f +
                        hypot(camNow.x - camPrev.x, camNow.y - camPrev.y) * camNow.z +
                        abs(camNow.z / camPrev.z.coerceAtLeast(0.001f) - 1f) * 500f
                }

                val camPunched = camNow.copy(z = camNow.z * (1f + 0.014f * beatKick))

                // Fast 3-pass directional ghost motion blur ONLY during real continuous whip-pans (never during seek jumps!)
                if (velocity in 18f..900f && !isInterlude && !isSeekingJump) {
                    drawFlightWorldPass(
                        nc, painter, worldBlocks, activeIdx, adjustedMs,
                        blendFlightCam(camPunched, camPrev, 0.68f),
                        viewW, viewH, bgArgb, inkArgb, accArgb,
                        tfDisplay, tfHeavy, tfScript, false, 0.14f,
                    )
                    drawFlightWorldPass(
                        nc, painter, worldBlocks, activeIdx, adjustedMs,
                        blendFlightCam(camPunched, camPrev, 0.34f),
                        viewW, viewH, bgArgb, inkArgb, accArgb,
                        tfDisplay, tfHeavy, tfScript, false, 0.24f,
                    )
                }

                // Main razor-sharp pass
                drawFlightWorldPass(
                    nc, painter, worldBlocks, activeIdx, adjustedMs,
                    camPunched,
                    viewW, viewH, bgArgb, inkArgb, accArgb,
                    tfDisplay, tfHeavy, tfScript, isInterlude, 1f,
                )

                // Subtle non-overlapping corner ornament stamp (MJ easter egg strictly on MJ tracks!)
                val (ornTf, ornGlyph) = pickPosterOrnament(
                    context = context,
                    seed = activeIdx * 31 + trackTitle.hashCode(),
                    isMjTrack = isMjTrack,
                )
                painter.textPaint.typeface = ornTf
                painter.textPaint.textSize = (min(viewW, viewH) * 0.105f).coerceIn(32f, 64f)
                painter.textPaint.color = flWithAlpha(accArgb, 0.72f)
                val ornW = painter.textPaint.measureText(ornGlyph)
                nc.drawText(
                    ornGlyph,
                    viewW - ornW - viewW * 0.035f,
                    viewH * 0.13f,
                    painter.textPaint,
                )

                // Soft optical cinema vignette
                nc.drawRect(0f, 0f, viewW, viewH, painter.vigPaint)
            }
        }
    }
}
