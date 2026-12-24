package com.solenne.app

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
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
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// =============================================================================
// SOLENNE CUTOUT TYPOGRAPHY STAGE (v72 — Layout 4: "cutout")
// =============================================================================
// Physical stop-motion ransom / zine / torn-paper kinetic typography engine
// ported from lyric-cutouts.html and elevated with:
//   - Genuine physical torn-paper craft: precomputed deckled Paths, fibrous white
//     ripped-paper inner rims, dynamic drop-height landing shadows (zero setShadowLayer),
//     folded crease highlights, serrated translucent masking tape, staples & pushpins
//   - Live track Album Art mounted inside Polaroid, Zine Spread, and Vinyl Sleeve!
//   - Always-dynamic album-art multicolor desk backdrops & paper swatch deck
//   - 10 high-craft tactile layouts (6 enhanced lyric-cutouts + 4 new):
//       1. pRansom        — Newsprint backing + halftone + starburst + ransom clippings
//       2. pBig           — Giant 30-pt starburst + massive ransom hero + marker circle/arrow
//       3. pPhoto         — Gridded cutting mat + live Album Art Polaroid + mixed stack
//       4. pStairs        — Stepped diagonal torn sheets + Dutch-tilt camera track
//       5. pColumns       — Opposing colored sheets + gutter-crossing clippings
//       6. pNotes         — Lined notebook + highlighter slab + marker circle
//       7. pZineSpread    — Open 2-page punk zine with center spine, staples & album cutout
//       8. pEvidenceBoard — Pinned index cards connected by animated taut accent strings
//       9. pVinylSleeve   — Live Album Art sleeve + sliding spinning vinyl disc + clippings
//      10. pStickerBomb   — Die-cut white-bordered vinyl stickers + perforated ticket stub
//
// Performance & UX guarantees (v68+):
//   - Zero recompositions/sec via draw-phase livePosMsProvider
//   - All torn Paths, letter advances, & shots precomputed ONCE per track
//   - Zero setShadowLayer, zero per-frame Bitmaps, zero offscreen blur buffers
//   - O(log N) binary search, fast-rap adaptive scaling, seekbar jump guard
// =============================================================================

private const val CT_STAGE_W = 1920f
private const val CT_STAGE_H = 1080f

// -----------------------------------------------------------------------------
// Math, Deterministic PRNG & Easing Helpers
// -----------------------------------------------------------------------------
private fun ctClamp01(v: Float): Float = v.coerceIn(0f, 1f)
private fun ctProg(u: Float, s: Float, d: Float): Float =
    if (d <= 0.001f) (if (u >= s) 1f else 0f) else ctClamp01((u - s) / d)
private fun ctLerp(a: Float, b: Float, k: Float): Float = a + (b - a) * k
private fun ctEaseOutExpo(v: Float): Float = if (v >= 1f) 1f else 1f - 2f.pow(-10f * v)
private fun ctEaseInExpo(v: Float): Float = if (v <= 0f) 0f else 2f.pow(10f * v - 10f)
private fun ctBack(v: Float): Float {
    val t = ctClamp01(v)
    val m = t - 1f
    return 1f + 2.4f * m * m * m + 1.4f * m * m
}

private fun ctCubicBezier(x1: Float, y1: Float, x2: Float, y2: Float, v: Float): Float {
    if (v <= 0f) return 0f
    if (v >= 1f) return 1f
    var lo = 0f
    var hi = 1f
    var t = v
    for (i in 0 until 16) {
        t = (lo + hi) * 0.5f
        val u = 1f - t
        val cx = 3f * x1 * t * u * u + 3f * x2 * t * t * u + t * t * t
        if (cx < v) lo = t else hi = t
    }
    val u = 1f - t
    return 3f * y1 * t * u * u + 3f * y2 * t * t * u + t * t * t
}

private fun ctCamEase(v: Float): Float = ctCubicBezier(0.72f, 0f, 0.18f, 1f, v)
private fun ctSoftEase(v: Float): Float = ctCubicBezier(0.22f, 1f, 0.36f, 1f, v)

private fun ctRnd(n: Float): Float {
    val s = sin(n * 127.1f + 31.7f) * 43758.5453f
    return s - floor(s)
}

private fun ctHash(s: String): Int {
    var a = 7
    for (ch in s) a = (a * 31 + ch.code) % 99991
    return abs(a)
}

private fun ctWithAlpha(argb: Int, alpha: Float): Int {
    val a = ((AndroidColor.alpha(argb) / 255f) * alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return (argb and 0x00FFFFFF) or (a shl 24)
}

private fun ctBlendArgb(c1: Int, c2: Int, t: Float): Int {
    val k = ctClamp01(t)
    val a = (AndroidColor.alpha(c1) + (AndroidColor.alpha(c2) - AndroidColor.alpha(c1)) * k).roundToInt()
    val r = (AndroidColor.red(c1) + (AndroidColor.red(c2) - AndroidColor.red(c1)) * k).roundToInt()
    val g = (AndroidColor.green(c1) + (AndroidColor.green(c2) - AndroidColor.green(c1)) * k).roundToInt()
    val b = (AndroidColor.blue(c1) + (AndroidColor.blue(c2) - AndroidColor.blue(c1)) * k).roundToInt()
    return AndroidColor.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}

private fun ctIsPureLatin(s: String): Boolean {
    for (ch in s) {
        val code = ch.code
        if (code !in 0x0000..0x024F && code !in 0x2000..0x206F) return false
    }
    return true
}

// -----------------------------------------------------------------------------
// Dynamic Album-Art Cutout Palette & Paper Swatch Deck
// -----------------------------------------------------------------------------
private enum class PaperTextureKind { NONE, NEWS, DOTS, LINES, GRID }
private enum class DeskKind { KRAFT, PRIMARY, MAT, SECONDARY, OBSIDIAN, LIGHT }

private data class PaperSwatch(
    val bg: Int,
    val fg: Int,
    val tex: PaperTextureKind,
    val rim: Int = 0xD8FFF8EA.toInt(),
)

private data class CutoutDeck(
    val deskKraft: Int,
    val deskPrimary: Int,
    val deskMat: Int,
    val deskSecondary: Int,
    val deskObsidian: Int,
    val deskLight: Int,
    val accent1: Int,
    val accent2: Int,
    val accent3: Int,
    val accent4: Int,
    val ink: Int,
    val ivory: Int,
    val newsprint: Int,
    val tapeColor: Int,
    val papers: List<PaperSwatch>,
)

private fun buildCutoutDeck(albumPalette: List<Color>, fallbackAccent: Color): CutoutDeck {
    val pool = albumPalette + fallbackAccent
    val sorted = pool.sortedByDescending { c ->
        val h = FloatArray(3)
        AndroidColor.colorToHSV(c.toArgb(), h)
        h[1] * (0.45f + 0.55f * h[2])
    }
    val primaryRaw = sorted.firstOrNull()?.toArgb() ?: 0xFFD7263D.toInt()
    val hsv1 = FloatArray(3).also { AndroidColor.colorToHSV(primaryRaw, it) }
    val isMono = hsv1[1] < 0.14f

    val h1 = if (isMono) 352f else hsv1[0]
    val s1 = if (isMono) 0.78f else hsv1[1].coerceIn(0.58f, 0.96f)
    val v1 = if (isMono) 0.72f else hsv1[2].coerceIn(0.42f, 0.78f)

    val secondRaw = if (isMono) null else sorted.firstOrNull { c ->
        val h = FloatArray(3)
        AndroidColor.colorToHSV(c.toArgb(), h)
        val dh = abs(h[0] - h1).let { d -> min(d, 360f - d) }
        h[1] >= 0.22f && dh >= 28f
    }?.toArgb()

    val hsv2 = FloatArray(3)
    if (secondRaw != null) {
        AndroidColor.colorToHSV(secondRaw, hsv2)
    } else {
        hsv2[0] = (h1 + 148f) % 360f
        hsv2[1] = (s1 * 0.92f).coerceIn(0.62f, 0.94f)
        hsv2[2] = 0.86f
    }
    val h2 = hsv2[0]
    val s2 = hsv2[1].coerceIn(0.58f, 0.96f)
    val h3 = (h1 + 220f) % 360f
    val h4 = (h2 + 44f) % 360f

    val ink = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.18f, 0.36f), 0.09f))
    val ivory = AndroidColor.rgb(253, 248, 236)
    val newsprint = stCtBlendWarm(ivory, AndroidColor.HSVToColor(floatArrayOf(h1, 0.22f, 0.90f)), 0.24f)

    val acc1 = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.70f, 0.96f), 0.86f))
    val acc2 = AndroidColor.HSVToColor(floatArrayOf(h2, s2.coerceIn(0.68f, 0.96f), 0.92f))
    val acc3 = AndroidColor.HSVToColor(floatArrayOf(h3, 0.68f, 0.84f))
    val acc4 = AndroidColor.HSVToColor(floatArrayOf(h4, 0.72f, 0.92f))

    val acc1Dark = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.68f, 0.95f), 0.56f))
    val acc2Dark = AndroidColor.HSVToColor(floatArrayOf(h2, s2.coerceIn(0.64f, 0.94f), 0.50f))
    val acc3Dark = AndroidColor.HSVToColor(floatArrayOf(h3, 0.64f, 0.50f))
    val blush = AndroidColor.HSVToColor(floatArrayOf(h4, 0.36f, 0.94f))

    // Rich dynamic album-tinted tabletops!
    val deskKraft = stCtBlendWarm(AndroidColor.rgb(198, 166, 122), acc1Dark, 0.22f)
    val deskPrimary = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.62f, 0.92f), v1.coerceIn(0.38f, 0.56f)))
    val deskMat = AndroidColor.HSVToColor(floatArrayOf(h3, 0.56f, 0.42f))
    val deskSecondary = AndroidColor.HSVToColor(floatArrayOf(h2, s2.coerceIn(0.58f, 0.90f), 0.42f))
    val deskObsidian = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.28f, 0.52f), 0.10f))
    val deskLight = AndroidColor.HSVToColor(floatArrayOf(h1, (s1 * 0.22f).coerceIn(0.10f, 0.24f), 0.88f))
    val tapeColor = AndroidColor.rgb(235, 224, 178)

    val papers = listOf(
        PaperSwatch(newsprint, ink, PaperTextureKind.NEWS),
        PaperSwatch(ink, ivory, PaperTextureKind.NONE, rim = 0x55FFFFFF),
        PaperSwatch(acc1Dark, ivory, PaperTextureKind.NONE),
        PaperSwatch(acc2, ink, PaperTextureKind.DOTS),
        PaperSwatch(acc3Dark, ivory, PaperTextureKind.DOTS),
        PaperSwatch(ivory, acc1Dark, PaperTextureKind.LINES),
        PaperSwatch(blush, ink, PaperTextureKind.NONE),
        PaperSwatch(acc2Dark, ivory, PaperTextureKind.NONE),
        PaperSwatch(stCtBlendWarm(newsprint, acc2, 0.16f), ink, PaperTextureKind.NEWS),
    )

    return CutoutDeck(
        deskKraft = deskKraft,
        deskPrimary = deskPrimary,
        deskMat = deskMat,
        deskSecondary = deskSecondary,
        deskObsidian = deskObsidian,
        deskLight = deskLight,
        accent1 = acc1,
        accent2 = acc2,
        accent3 = acc3,
        accent4 = acc4,
        ink = ink,
        ivory = ivory,
        newsprint = newsprint,
        tapeColor = tapeColor,
        papers = papers,
    )
}

private fun stCtBlendWarm(c1: Int, c2: Int, t: Float): Int = ctBlendArgb(c1, c2, t)

// -----------------------------------------------------------------------------
// Font Roles (Isolated Layout 4 Display Fonts — Zero Chopin Script!)
// -----------------------------------------------------------------------------
private enum class CutoutFont { SANS, SERIF, COND, SERIF_ITALIC, MARKER, HEAVY, DISPLAY, HAND }

private data class CutoutFonts(
    val sans: Typeface,
    val serif: Typeface,
    val cond: Typeface,
    val serifItalic: Typeface,
    val marker: Typeface,
    val heavy: Typeface,
    val display: Typeface,
    val hand: Typeface,
) {
    fun resolve(role: CutoutFont, isLatin: Boolean): Typeface {
        if (!isLatin) return Typeface.DEFAULT_BOLD
        return when (role) {
            CutoutFont.SANS -> sans
            CutoutFont.SERIF -> serif
            CutoutFont.COND -> cond
            CutoutFont.SERIF_ITALIC -> serifItalic
            CutoutFont.MARKER -> marker
            CutoutFont.HEAVY -> heavy
            CutoutFont.DISPLAY -> display
            CutoutFont.HAND -> hand
        }
    }
}

private val CT_RANSOM_FACES = arrayOf(
    CutoutFont.SANS,
    CutoutFont.SERIF,
    CutoutFont.COND,
    CutoutFont.SERIF_ITALIC,
    CutoutFont.HEAVY,
    CutoutFont.DISPLAY,
    CutoutFont.MARKER,
)

// -----------------------------------------------------------------------------
// Precomputed Torn-Edge Paper Path Builder (Built ONCE per Track)
// -----------------------------------------------------------------------------
private fun buildTornPath(
    w: Float,
    h: Float,
    seed: Int,
    amp: Float,
    centered: Boolean = true,
    maxPerEdge: Int = 14,
): Path {
    val path = Path()
    val ox = if (centered) -w * 0.5f else 0f
    val oy = if (centered) -h * 0.5f else 0f
    var n = 0
    fun s(i: Int) = (ctRnd(seed + 900f + i) - 0.5f) * amp * 2.4f
    val x0 = ox + s(0); val y0 = oy + s(1)
    val x1 = ox + w + s(2); val y1 = oy + s(3)
    val x2 = ox + w + s(4); val y2 = oy + h + s(5)
    val x3 = ox + s(6); val y3 = oy + h + s(7)

    fun edge(ax: Float, ay: Float, bx: Float, by: Float) {
        val len = hypot(bx - ax, by - ay).coerceAtLeast(1f)
        val k = (len / 48f).toInt().coerceIn(2, maxPerEdge)
        val nx = -(by - ay) / len
        val ny = (bx - ax) / len
        for (i in 0 until k) {
            val q = i.toFloat() / k
            n++
            val j = (ctRnd(seed + n.toFloat()) - 0.5f) * amp * 2f
            val px = ctLerp(ax, bx, q) + nx * j
            val py = ctLerp(ay, by, q) + ny * j
            if (n == 1) path.moveTo(px, py) else path.lineTo(px, py)
        }
    }
    edge(x0, y0, x1, y1)
    edge(x1, y1, x2, y2)
    edge(x2, y2, x3, y3)
    edge(x3, y3, x0, y0)
    path.close()
    return path
}

// -----------------------------------------------------------------------------
// Reusable Zero-Alloc Painter
// -----------------------------------------------------------------------------
private val CT_VINYL_GROOVES = floatArrayOf(215f, 185f, 155f, 128f)

// Process-wide pre-baked repeating BitmapShader tiles (built ONCE per app session, <90 KB RAM)
private object CutoutTileShaders {
    val newsShader: BitmapShader by lazy {
        val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint().apply { color = 0x2628231E; style = Paint.Style.FILL }
        var yy = 8f
        var row = 0
        while (yy < 124f) {
            var xx = 4f
            var col = 0
            while (xx < 124f) {
                val segL = 16f + ctRnd(row * 31f + col * 7f) * 34f
                c.drawRect(xx, yy, min(124f, xx + segL), yy + 4f, p)
                xx += segL + 8f
                col++
            }
            yy += 14f
            row++
        }
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    val dotsShader: BitmapShader by lazy {
        val bmp = Bitmap.createBitmap(44, 44, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x24000000; style = Paint.Style.FILL }
        c.drawCircle(11f, 11f, 3.6f, p)
        c.drawCircle(33f, 11f, 3.6f, p)
        c.drawCircle(22f, 33f, 3.6f, p)
        c.drawCircle(0f, 33f, 3.6f, p)
        c.drawCircle(44f, 33f, 3.6f, p)
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    val linesShader: BitmapShader by lazy {
        val bmp = Bitmap.createBitmap(32, 30, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint().apply { color = 0x42285AC8; style = Paint.Style.FILL }
        c.drawRect(0f, 27f, 32f, 29.4f, p)
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    val gridShader: BitmapShader by lazy {
        val bmp = Bitmap.createBitmap(36, 36, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint().apply { color = 0x26000000; style = Paint.Style.FILL }
        c.drawRect(0f, 0f, 36f, 1.8f, p)
        c.drawRect(0f, 0f, 1.8f, 36f, p)
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    val matGridShader: BitmapShader by lazy {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = Paint().apply { color = 0x22FFFFFF; style = Paint.Style.FILL }
        c.drawRect(0f, 0f, 64f, 1.8f, p)
        c.drawRect(0f, 0f, 1.8f, 64f, p)
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    fun shaderFor(kind: PaperTextureKind): BitmapShader? = when (kind) {
        PaperTextureKind.NEWS -> newsShader
        PaperTextureKind.DOTS -> dotsShader
        PaperTextureKind.LINES -> linesShader
        PaperTextureKind.GRID -> gridShader
        PaperTextureKind.NONE -> null
    }
}

private class CutoutPainter {
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val texPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
    }
    val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        style = Paint.Style.FILL
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.14f
    }
    val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val scratchPath = Path()
    val rectF = RectF()
    val srcRect = Rect()

    var lastVigW = -1f
    var lastVigH = -1f
    var lastRenderedMs = -1f
    var seekSettleUntilNs = 0L

    val matGridShader: BitmapShader get() = CutoutTileShaders.matGridShader
    fun shaderFor(kind: PaperTextureKind): BitmapShader? = CutoutTileShaders.shaderFor(kind)

    fun ensureVignette(w: Float, h: Float) {
        if (abs(w - lastVigW) > 1f || abs(h - lastVigH) > 1f) {
            lastVigW = w
            lastVigH = h
            val r = hypot(w * 0.5f, h * 0.5f).coerceAtLeast(10f)
            vigPaint.shader = RadialGradient(
                w * 0.5f, h * 0.5f, r * 1.12f,
                intArrayOf(0x00000000, 0x00000000, 0x4A000000),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Physical Cutout Drawing Primitives (Hardware-Fast, Tactile Paper Craft!)
// -----------------------------------------------------------------------------
private fun drawPhysicalScrap(
    nc: AndroidCanvas,
    p: CutoutPainter,
    tornPath: Path,
    fibrousPath: Path,
    w: Float,
    h: Float,
    swatch: PaperSwatch,
    seed: Int,
    dropHeight: Float, // 0f = landed flat, 1f = mid-air dropping onto desk
    passAlpha: Float,
    addCrease: Boolean = false,
    stickerBorder: Boolean = false,
    drawTexture: Boolean = true,
) {
    // 1. Dynamic 3D-height contact shadow (1 crisp GPU pass, zero setShadowLayer!)
    val lift = 1f + dropHeight * 1.85f
    p.fillPaint.shader = null
    p.fillPaint.color = stCtAlpha(0x4C000000, passAlpha * (1f - dropHeight * 0.42f))
    nc.save()
    nc.translate(8.5f * lift, 12.5f * lift)
    nc.drawPath(tornPath, p.fillPaint)
    nc.restore()

    // 2. Fibrous white torn-paper under-rim (or thick white die-cut sticker halo)
    if (stickerBorder) {
        p.fillPaint.color = stCtAlpha(0xFFFDFBF5.toInt(), passAlpha)
        nc.save()
        nc.scale(1.06f, 1.12f)
        nc.drawPath(fibrousPath, p.fillPaint)
        nc.restore()
    } else {
        p.fillPaint.color = stCtAlpha(swatch.rim, passAlpha * 0.90f)
        nc.save()
        nc.translate(-2.4f, -2.0f)
        nc.drawPath(fibrousPath, p.fillPaint)
        nc.restore()
    }

    // 3. Main paper face
    p.fillPaint.color = stCtAlpha(swatch.bg, passAlpha)
    nc.drawPath(tornPath, p.fillPaint)

    // 4. Hardware-accelerated BitmapShader paper texture (1 drawPath, ZERO clipPath, ZERO loops!)
    if (drawTexture && swatch.tex != PaperTextureKind.NONE) {
        val sh = p.shaderFor(swatch.tex)
        if (sh != null) {
            p.texPaint.shader = sh
            p.texPaint.alpha = (passAlpha * 255f).roundToInt().coerceIn(0, 255)
            nc.drawPath(tornPath, p.texPaint)
        }
    }

    // 5. Optional magazine fold spine line (1 fast line, zero clipPath)
    if (addCrease) {
        p.strokePaint.shader = null
        p.strokePaint.color = stCtAlpha(0x22000000, passAlpha)
        p.strokePaint.strokeWidth = 3f
        nc.drawLine(0f, -h * 0.46f, 0f, h * 0.46f, p.strokePaint)
    }
}

private fun stCtAlpha(argb: Int, alphaMul: Float): Int = ctWithAlpha(argb, alphaMul)

private fun drawStaple(nc: AndroidCanvas, p: CutoutPainter, px: Float, py: Float, rotRad: Float, passAlpha: Float) {
    nc.save()
    nc.translate(px, py)
    nc.rotate(rotRad * 180f / PI.toFloat())
    p.strokePaint.shader = null
    p.strokePaint.color = stCtAlpha(0x55000000, passAlpha)
    p.strokePaint.strokeWidth = 6f
    nc.drawLine(-16f, 3f, 16f, 3f, p.strokePaint)
    p.strokePaint.color = stCtAlpha(0xFFDCE2E8.toInt(), passAlpha)
    p.strokePaint.strokeWidth = 4.5f
    nc.drawLine(-16f, 0f, 16f, 0f, p.strokePaint)
    p.strokePaint.color = stCtAlpha(0xFFFFFFFF.toInt(), passAlpha * 0.85f)
    p.strokePaint.strokeWidth = 1.6f
    nc.drawLine(-14f, -1f, 14f, -1f, p.strokePaint)
    nc.restore()
}

private fun drawPushpin(nc: AndroidCanvas, p: CutoutPainter, px: Float, py: Float, color: Int, passAlpha: Float) {
    p.fillPaint.shader = null
    p.fillPaint.color = stCtAlpha(0x4A000000, passAlpha)
    nc.drawCircle(px + 6f, py + 9f, 17f, p.fillPaint)
    p.fillPaint.color = stCtAlpha(color, passAlpha)
    nc.drawCircle(px, py, 16f, p.fillPaint)
    p.fillPaint.color = stCtAlpha(0x66FFFFFF, passAlpha)
    nc.drawCircle(px - 5f, py - 5f, 5.5f, p.fillPaint)
}

// -----------------------------------------------------------------------------
// Scene Model & Physical Landing Styles (v74 — Stop-Motion Overdrive!)
// -----------------------------------------------------------------------------
private enum class CutoutLandStyle { DROP, FLIP_Y, FLIP_X, STAMP_SLAM, WHIP_SLIDE, RIP_OPEN }

private data class CutoutBox(val l: Float, val t: Float, val r: Float, val b: Float)
private data class CutoutShot(
    val at: Float,
    val box: CutoutBox,
    val rotRad: Float = 0f,
    val fill: Float = 0.80f,
    val punchZoom: Float = 0f, // Extra crash-zoom overshoot on arrival
)

private class CutoutScene(
    val bgColor: Int,
    val deskKind: DeskKind,
    val items: MutableList<(AndroidCanvas, CutoutPainter, Float, Float, Float, Bitmap?) -> Unit>,
    val shots: MutableList<CutoutShot>,
    val impacts: FloatArray, // Exact local timestamps (pre-speedScale) that trigger physical desk shake!
    val entrySpinRad: Float, // Wild Dutch-roll whip-in spin angle
    val entryCrashZoom: Float, // Crash-zoom multiplier on line entry
)

private data class CutoutLineEntry(
    val startMs: Float,
    val durMs: Float,
    val gapToNextMs: Float,
    val dirX: Float,
    val dirY: Float,
    val flip: Float,
    val index: Int,
    val scene: CutoutScene,
)

private fun ctChunks(words: List<String>, maxK: Int): List<String> {
    if (words.isEmpty()) return emptyList()
    val c = words.toMutableList()
    val target = maxK.coerceAtLeast(1)
    while (c.size > target) {
        var bestIdx = 0
        var bestLen = Int.MAX_VALUE
        for (i in 0 until c.size - 1) {
            val l = c[i].length + c[i + 1].length
            if (l < bestLen) {
                bestLen = l
                bestIdx = i
            }
        }
        c[bestIdx] = "${c[bestIdx]} ${c[bestIdx + 1]}"
        c.removeAt(bestIdx + 1)
    }
    return c
}

private fun ctTimes(n: Int, durMs: Float): FloatArray {
    if (n <= 0) return FloatArray(0)
    val step = min(640f, (durMs * 0.58f) / max(1, n))
    return FloatArray(n) { i -> i * step }
}

private fun ctLongestIdx(list: List<String>): Int {
    var best = 0
    for (i in list.indices) {
        if (list[i].length >= list[best].length) best = i
    }
    return best
}

private fun ctMeasure(mp: Paint, fonts: CutoutFonts, text: String, role: CutoutFont, size: Float): Float {
    val latin = ctIsPureLatin(text)
    mp.typeface = fonts.resolve(role, latin)
    mp.textSize = size
    return mp.measureText(text).coerceAtLeast(1f)
}

// -----------------------------------------------------------------------------
// Cutout Scene Builder (Precomputes Every Torn Path, Shot & Impact Shake Once!)
// -----------------------------------------------------------------------------
private class CutoutSceneBuilder(
    val bgColor: Int,
    val deskKind: DeskKind,
    val deck: CutoutDeck,
    val fonts: CutoutFonts,
    val mp: Paint,
    var entrySpinRad: Float = 0.24f,
    var entryCrashZoom: Float = 0.42f,
) {
    val items = mutableListOf<(AndroidCanvas, CutoutPainter, Float, Float, Float, Bitmap?) -> Unit>()
    val shots = mutableListOf<CutoutShot>()
    val impactList = mutableListOf<Float>()

    fun impact(at: Float) {
        if (impactList.size < 6) impactList.add(at)
    }

    fun shot(
        at: Float,
        boxes: List<CutoutBox>,
        rotRad: Float = 0f,
        fill: Float = 0.80f,
        punchZoom: Float = 0.08f,
    ) {
        if (boxes.isEmpty()) return
        var l = Float.POSITIVE_INFINITY
        var t = Float.POSITIVE_INFINITY
        var r = Float.NEGATIVE_INFINITY
        var b = Float.NEGATIVE_INFINITY
        for (q in boxes) {
            if (q.l < l) l = q.l
            if (q.t < t) t = q.t
            if (q.r > r) r = q.r
            if (q.b > b) b = q.b
        }
        shots.add(CutoutShot(at, CutoutBox(l, t, r, b), rotRad, fill, punchZoom))
    }

    // Physical multi-style stop-motion placement (DROP, FLIP_Y, FLIP_X, STAMP_SLAM, WHIP_SLIDE, RIP_OPEN)
    private fun addPlaced(
        px: Float,
        py: Float,
        rotRad: Float,
        at: Float,
        seed: Int,
        boil: Float = 1f,
        landStyle: CutoutLandStyle = CutoutLandStyle.DROP,
        triggerImpact: Boolean = false,
        drawBody: (AndroidCanvas, CutoutPainter, Float, Float, Float, Bitmap?) -> Unit,
    ) {
        val driftX = (ctRnd(seed.toFloat()) - 0.5f) * 340f
        val spinStart = (ctRnd(seed + 2f) - 0.5f) * 1.45f
        val slideDir = if (seed % 2 == 0) -1f else 1f
        val landBase = when (landStyle) {
            CutoutLandStyle.STAMP_SLAM -> 175f
            CutoutLandStyle.WHIP_SLIDE -> 225f
            CutoutLandStyle.FLIP_Y, CutoutLandStyle.FLIP_X -> 245f
            CutoutLandStyle.RIP_OPEN -> 235f
            CutoutLandStyle.DROP -> 255f
        }
        if (triggerImpact) impact(at + landBase * 0.78f)

        items.add { nc, p, u, sc, passAlpha, art ->
            val v = u - at * sc
            if (v < 0f) return@add
            val landDur = landBase * sc
            val rawK = ctProg(v, 0f, landDur)
            val k = ctSoftEase(rawK)
            val dropH = (1f - k).coerceIn(0f, 1f)

            // 12fps analog stop-motion boil
            val q = floor(u / 84f)
            val bx = (ctRnd(seed + q) - 0.5f) * 4.6f * boil
            val by = (ctRnd(seed + q + 50f) - 0.5f) * 4.6f * boil
            val br = (ctRnd(seed + q + 99f) - 0.5f) * 0.025f * boil

            val alpha = (min(1f, v / (30f * sc).coerceAtLeast(8f)) * passAlpha).coerceIn(0f, 1f)
            if (alpha <= 0.01f) return@add

            nc.save()
            when (landStyle) {
                CutoutLandStyle.STAMP_SLAM -> {
                    val slamK = ctBack(rawK)
                    val scPop = (2.65f - 1.65f * slamK).coerceIn(0.88f, 2.75f)
                    nc.translate(px + bx, py + by - dropH * 60f)
                    nc.rotate((rotRad + br + dropH * spinStart * 0.55f) * 180f / PI.toFloat())
                    nc.scale(scPop, scPop)
                }
                CutoutLandStyle.FLIP_Y -> {
                    val flipK = ctBack(rawK)
                    val sy = (0.06f + 0.94f * flipK).coerceIn(0.05f, 1.16f)
                    val sx = 1f + dropH * 0.16f
                    nc.translate(px + bx, py + by - dropH * 95f)
                    nc.rotate((rotRad + br) * 180f / PI.toFloat())
                    nc.skew(dropH * 0.38f * slideDir, 0f)
                    nc.scale(sx, sy)
                }
                CutoutLandStyle.FLIP_X -> {
                    val flipK = ctBack(rawK)
                    val sx = (0.08f + 0.92f * flipK).coerceIn(0.06f, 1.15f)
                    val sy = 1f + dropH * 0.12f
                    nc.translate(px + bx + dropH * 90f * slideDir, py + by)
                    nc.rotate((rotRad + br) * 180f / PI.toFloat())
                    nc.skew(0f, dropH * 0.30f * slideDir)
                    nc.scale(sx, sy)
                }
                CutoutLandStyle.WHIP_SLIDE -> {
                    val slideK = ctEaseOutExpo(rawK)
                    val rem = 1f - slideK
                    nc.translate(px + bx + rem * 740f * slideDir, py + by + rem * 110f)
                    nc.rotate((rotRad + br + rem * 0.24f * slideDir) * 180f / PI.toFloat())
                    nc.skew(-rem * 0.42f * slideDir, 0f)
                    val scPop = 1f + rem * 0.18f
                    nc.scale(scPop, 1f - rem * 0.08f)
                }
                CutoutLandStyle.RIP_OPEN -> {
                    val ripK = ctEaseOutExpo(rawK)
                    nc.translate(px + bx, py + by)
                    nc.rotate((rotRad + br) * 180f / PI.toFloat())
                    val scPop = 1.08f - 0.08f * ripK
                    nc.scale(scPop, scPop)
                    val halfClip = 980f * ripK.coerceAtLeast(0.02f)
                    nc.clipRect(-halfClip, -420f, halfClip, 420f)
                }
                CutoutLandStyle.DROP -> {
                    nc.translate(px + bx + dropH * driftX, py + by - dropH * 155f)
                    nc.rotate((rotRad + br + dropH * spinStart) * 180f / PI.toFloat())
                    val scPop = 1f + dropH * 0.92f
                    nc.scale(scPop, scPop)
                }
            }
            drawBody(nc, p, v, dropH, alpha, art)
            nc.restore()
        }
    }

    // Chisel-tip fluorescent highlighter bar that ZIPS across behind words!
    fun highlighterZip(px: Float, py: Float, w: Float, h: Float, color: Int, rotRad: Float, at: Float) {
        items.add { nc, p, u, sc, passAlpha, _ ->
            val v = u - at * sc
            if (v < 0f) return@add
            val k = ctEaseOutExpo(ctProg(v, 0f, 190f * sc))
            if (k <= 0.01f) return@add
            val curW = w * k
            val hw = w * 0.5f
            val hh = h * 0.5f
            val slant = h * 0.28f
            nc.save()
            nc.translate(px, py)
            nc.rotate(rotRad * 180f / PI.toFloat())
            p.scratchPath.reset()
            p.scratchPath.moveTo(-hw + slant, -hh)
            p.scratchPath.lineTo(-hw + curW + slant, -hh)
            p.scratchPath.lineTo(-hw + curW - slant, hh)
            p.scratchPath.lineTo(-hw - slant, hh)
            p.scratchPath.close()
            p.fillPaint.shader = null
            p.fillPaint.color = stCtAlpha(color, 0.88f * passAlpha)
            nc.drawPath(p.scratchPath, p.fillPaint)
            nc.restore()
        }
    }

    // Heavy double-bordered punk rubber ink stamp that SLAMS onto the desk & triggers shake!
    fun rubberStamp(text: String, px: Float, py: Float, rotRad: Float, color: Int, at: Float, size: Float = 72f) {
        val label = text.uppercase().take(14)
        val tw = ctMeasure(mp, fonts, label, CutoutFont.COND, size)
        val bw = tw + 66f
        val bh = size + 44f
        val tf = fonts.resolve(CutoutFont.COND, ctIsPureLatin(label))
        addPlaced(px, py, rotRad, at, ctHash(label) + 73, boil = 0.35f, landStyle = CutoutLandStyle.STAMP_SLAM, triggerImpact = true) { nc, p, _, _, alpha, _ ->
            val hw = bw * 0.5f
            val hh = bh * 0.5f
            p.strokePaint.shader = null
            p.strokePaint.color = stCtAlpha(color, 0.90f * alpha)
            p.strokePaint.strokeWidth = 7f
            p.rectF.set(-hw, -hh, hw, hh)
            nc.drawRoundRect(p.rectF, 12f, 12f, p.strokePaint)
            p.strokePaint.strokeWidth = 2.6f
            p.rectF.set(-hw + 10f, -hh + 10f, hw - 10f, hh - 10f)
            nc.drawRoundRect(p.rectF, 6f, 6f, p.strokePaint)

            p.textPaint.shader = null
            p.textPaint.typeface = tf
            p.textPaint.textSize = size
            p.textPaint.color = stCtAlpha(color, 0.92f * alpha)
            val fm = p.textPaint.fontMetrics
            nc.drawText(label, 0f, -(fm.ascent + fm.descent) * 0.5f, p.textPaint)
        }
    }

    // Criss-cross translucent masking tape X slapping down over a corner!
    fun tapeCross(px: Float, py: Float, at: Float, len: Float = 150f) {
        tape(px, py, 0.68f, at, len)
        tape(px, py, -0.68f, at + 70f, len)
    }

    // Giant diagonal 35mm filmstrip with perforated sprockets & LIVE Album Art frames!
    fun filmStrip(px: Float, py: Float, rotRad: Float, at: Float) {
        val stripW = 1960f
        val stripH = 320f
        val frameW = 240f
        val frameH = 216f
        val step = 285f
        items.add { nc, p, u, sc, passAlpha, art ->
            val v = u - at * sc
            if (v < 0f) return@add
            val enterK = ctEaseOutExpo(ctProg(v, 0f, 340f * sc))
            val scroll = (u * 0.24f) % step
            nc.save()
            nc.translate(px + (1f - enterK) * 820f, py)
            nc.rotate(rotRad * 180f / PI.toFloat())
            // Shadow + black celluloid body
            p.fillPaint.shader = null
            p.fillPaint.color = stCtAlpha(0x45000000, passAlpha)
            nc.drawRect(-stripW * 0.5f + 12f, -stripH * 0.5f + 16f, stripW * 0.5f + 12f, stripH * 0.5f + 16f, p.fillPaint)
            p.fillPaint.color = stCtAlpha(0xFF121216.toInt(), passAlpha)
            nc.drawRect(-stripW * 0.5f, -stripH * 0.5f, stripW * 0.5f, stripH * 0.5f, p.fillPaint)

            // Sprocket holes (top & bottom rows)
            p.fillPaint.color = stCtAlpha(deck.ivory, 0.85f * passAlpha)
            var sx = -stripW * 0.5f - scroll
            while (sx < stripW * 0.5f) {
                nc.drawRect(sx, -stripH * 0.5f + 14f, sx + 28f, -stripH * 0.5f + 36f, p.fillPaint)
                nc.drawRect(sx, stripH * 0.5f - 36f, sx + 28f, stripH * 0.5f - 14f, p.fillPaint)
                sx += 58f
            }

            // Live Album Art film frames!
            var fx = -stripW * 0.5f + 40f - scroll
            var fIdx = 0
            while (fx < stripW * 0.5f) {
                if (art != null && !art.isRecycled && art.width > 0 && art.height > 0) {
                    p.srcRect.set(0, 0, art.width, art.height)
                    p.rectF.set(fx, -frameH * 0.5f, fx + frameW, frameH * 0.5f)
                    p.bitmapPaint.alpha = (passAlpha * 235f).roundToInt().coerceIn(0, 255)
                    nc.drawBitmap(art, p.srcRect, p.rectF, p.bitmapPaint)
                } else {
                    p.fillPaint.color = stCtAlpha(if (fIdx % 2 == 0) deck.accent1 else deck.accent2, passAlpha)
                    nc.drawRect(fx, -frameH * 0.5f, fx + frameW, frameH * 0.5f, p.fillPaint)
                }
                fx += step
                fIdx++
            }
            nc.restore()
        }
    }

    // Every character (or 2-char pair on long lines) a hand-ripped clipping + Xerox registration flash!
    fun ransom(
        t: String,
        cx: Float,
        cy: Float,
        size: Float,
        at: Float,
        maxW: Float = 1520f,
        tiltRad: Float = 0f,
        addStaples: Boolean = false,
        landStyle: CutoutLandStyle = CutoutLandStyle.DROP,
        heroImpact: Boolean = false,
    ): CutoutBox {
        val latin = ctIsPureLatin(t)
        val pieces: List<String> = when {
            !latin -> listOf(t)
            t.length <= 10 -> t.map { it.toString() }
            else -> {
                val out = ArrayList<String>(t.length / 2 + 2)
                var idx = 0
                while (idx < t.length) {
                    if (t[idx] == ' ') {
                        out.add(" ")
                        idx++
                    } else if (idx + 1 < t.length && t[idx + 1] != ' ' && out.size % 3 != 0) {
                        out.add(t.substring(idx, idx + 2))
                        idx += 2
                    } else {
                        out.add(t[idx].toString())
                        idx++
                    }
                }
                out
            }
        }
        val seed = ctHash(t) + cx.toInt()
        if (heroImpact) impact(at + 140f)

        data class Piece(
            val ch: String,
            val gap: Boolean,
            val face: CutoutFont,
            val swatch: PaperSwatch,
            val fs: Float,
            val w: Float,
            val h: Float,
            val torn: Path?,
            val fib: Path?,
            val idx: Int,
        )

        val ps = pieces.mapIndexed { i, rawCh ->
            if (rawCh == " ") {
                Piece(" ", true, CutoutFont.SANS, deck.papers[0], size, size * 0.34f, size, null, null, i)
            } else {
                val face = if (latin) CT_RANSOM_FACES[(seed + i * 3) % CT_RANSOM_FACES.size] else CutoutFont.SANS
                val sw = deck.papers[(seed + i * 4) % deck.papers.size]
                val ch = if (latin) (if (ctRnd(seed + i.toFloat()) > 0.45f) rawCh.uppercase() else rawCh.lowercase()) else rawCh
                val fs = size * (0.88f + ctRnd(seed + i * 5f) * 0.24f)
                val pw = max(size * 0.52f, ctMeasure(mp, fonts, ch, face, fs) + size * 0.24f)
                val ph = size * (1.14f + ctRnd(seed + i * 9f) * 0.14f)
                val torn = buildTornPath(pw, ph, seed + i * 19, 4.4f, maxPerEdge = 4)
                val fib = buildTornPath(pw + 6f, ph + 6f, seed + i * 19 + 7, 5.2f, maxPerEdge = 4)
                Piece(ch, false, face, sw, fs, pw, ph, torn, fib, i)
            }
        }

        val tot = ps.sumOf { (it.w + size * 0.025f).toDouble() }.toFloat().coerceAtLeast(1f)
        val z = min(1f, maxW / tot)
        var px = -tot * 0.5f
        val step = min(46f, 340f / max(1, pieces.size))

        ps.forEach { piece ->
            val mx = (px + piece.w * 0.5f) * z
            px += piece.w + size * 0.025f
            if (piece.gap || piece.torn == null || piece.fib == null) return@forEach
            val dy = (ctRnd(seed + piece.idx * 11f) - 0.5f) * size * 0.15f * z
            val pRot = tiltRad + (ctRnd(seed + piece.idx * 13f) - 0.5f) * 0.22f
            val tx = cx + mx * cos(tiltRad)
            val ty = cy + mx * sin(tiltRad) + dy
            val tf = fonts.resolve(piece.face, latin)
            val hasStaple = addStaples && piece.idx % 3 == 0
            val pieceStyle = if (landStyle == CutoutLandStyle.DROP && piece.idx % 2 == 1) CutoutLandStyle.FLIP_Y else landStyle

            addPlaced(tx, ty, pRot, at + piece.idx * step, seed + piece.idx, boil = 1.15f, landStyle = pieceStyle) { nc, p, v, dropH, alpha, _ ->
                nc.scale(z, z)
                drawPhysicalScrap(nc, p, piece.torn, piece.fib, piece.w, piece.h, piece.swatch, seed + piece.idx, dropH, alpha, drawTexture = false)
                p.textPaint.shader = null
                p.textPaint.typeface = tf
                p.textPaint.textSize = piece.fs
                val fm = p.textPaint.fontMetrics
                val baseY = -(fm.ascent + fm.descent) * 0.5f + piece.fs * 0.02f
                // 110ms analog Xerox / CMYK misregistration print echo right on impact!
                if (v < 135f) {
                    val ghostAlpha = (1f - v / 135f) * 0.65f * alpha
                    p.textPaint.color = stCtAlpha(deck.accent2, ghostAlpha)
                    nc.drawText(piece.ch, 6f, baseY - 4f, p.textPaint)
                }
                p.textPaint.color = stCtAlpha(piece.swatch.fg, alpha)
                nc.drawText(piece.ch, 0f, baseY, p.textPaint)
                if (hasStaple) {
                    drawStaple(nc, p, 0f, -piece.h * 0.42f, (ctRnd(seed + piece.idx * 5f) - 0.5f) * 0.4f, alpha)
                }
            }
        }

        val hw = tot * z * 0.5f + 16f
        val hh = size * 0.78f * z + abs(sin(tiltRad)) * hw
        return CutoutBox(cx - hw, cy - hh, cx + hw, cy + hh)
    }

    // One torn paper strip holding a whole word/chunk with physical landing style + Xerox flash
    fun strip(
        t: String,
        cx: Float,
        cy: Float,
        size: Float,
        at: Float,
        paperIdx: Int = 0,
        face: CutoutFont = CutoutFont.MARKER,
        maxW: Float = 1100f,
        tiltRad: Float = 0f,
        stickerBorder: Boolean = false,
        pushpinColor: Int? = null,
        landStyle: CutoutLandStyle = CutoutLandStyle.FLIP_Y,
        triggerImpact: Boolean = false,
    ): CutoutBox {
        val rawW = ctMeasure(mp, fonts, t, face, size)
        val fs = if (rawW > maxW) (size * maxW / rawW).coerceAtLeast(22f) else size
        val w = ctMeasure(mp, fonts, t, face, fs) + fs * 0.72f
        val h = fs * 1.40f
        val sw = deck.papers[paperIdx % deck.papers.size]
        val seed = ctHash(t) + paperIdx * 17
        val torn = buildTornPath(w, h, seed, if (stickerBorder) 3.5f else 6.8f, maxPerEdge = 10)
        val fib = buildTornPath(w + 7f, h + 7f, seed + 11, 7.8f, maxPerEdge = 10)
        val latin = ctIsPureLatin(t)
        val tf = fonts.resolve(face, latin)

        addPlaced(cx, cy, tiltRad, at, seed, boil = 0.85f, landStyle = landStyle, triggerImpact = triggerImpact) { nc, p, v, dropH, alpha, _ ->
            drawPhysicalScrap(nc, p, torn, fib, w, h, sw, seed, dropH, alpha, stickerBorder = stickerBorder)
            p.textPaint.shader = null
            p.textPaint.typeface = tf
            p.textPaint.textSize = fs
            val fm = p.textPaint.fontMetrics
            val baseY = -(fm.ascent + fm.descent) * 0.5f + fs * 0.02f
            if (v < 140f) {
                val gAlpha = (1f - v / 140f) * 0.62f * alpha
                p.textPaint.color = stCtAlpha(deck.accent1, gAlpha)
                nc.drawText(t, -6f, baseY + 4f, p.textPaint)
            }
            p.textPaint.color = stCtAlpha(sw.fg, alpha)
            nc.drawText(t, 0f, baseY, p.textPaint)
            if (pushpinColor != null) {
                drawPushpin(nc, p, 0f, -h * 0.44f, pushpinColor, alpha)
            }
        }

        val c = abs(cos(tiltRad)); val s = abs(sin(tiltRad))
        val hw = (w * c + h * s) * 0.5f
        val hh = (w * s + h * c) * 0.5f
        return CutoutBox(cx - hw, cy - hh, cx + hw, cy + hh)
    }

    // Large torn backing paper sheet with optional fold crease
    fun sheet(
        px: Float,
        py: Float,
        w: Float,
        h: Float,
        color: Int,
        tex: PaperTextureKind,
        at: Float,
        rotRad: Float = 0f,
        addCrease: Boolean = true,
        landStyle: CutoutLandStyle = CutoutLandStyle.FLIP_X,
    ) {
        val seed = (w * 3f + h).toInt()
        val torn = buildTornPath(w, h, seed, 9.8f, maxPerEdge = 14)
        val fib = buildTornPath(w + 8f, h + 8f, seed + 13, 11.2f, maxPerEdge = 14)
        val sw = PaperSwatch(color, deck.ink, tex)
        addPlaced(px, py, rotRad, at, seed, boil = 0.4f, landStyle = landStyle) { nc, p, _, dropH, alpha, _ ->
            drawPhysicalScrap(nc, p, torn, fib, w, h, sw, seed, dropH, alpha, addCrease = addCrease)
        }
    }

    // Translucent serrated masking tape strip
    fun tape(px: Float, py: Float, rotRad: Float, at: Float, len: Float = 195f) {
        val tapePath = buildTornPath(len, 52f, len.toInt() + 77, 3.2f, centered = true, maxPerEdge = 6)
        items.add { nc, p, u, sc, passAlpha, _ ->
            val k = ctSoftEase(ctProg(u, at * sc, 210f * sc))
            if (k <= 0.01f) return@add
            nc.save()
            nc.translate(px, py)
            nc.rotate(rotRad * 180f / PI.toFloat())
            nc.clipRect(-len * 0.55f, -34f, -len * 0.5f + len * k + 12f, 34f)
            p.fillPaint.shader = null
            p.fillPaint.color = stCtAlpha(deck.tapeColor, 0.78f * passAlpha)
            nc.drawPath(tapePath, p.fillPaint)
            p.strokePaint.shader = null
            p.strokePaint.color = stCtAlpha(0x55FFFFFF, passAlpha)
            p.strokePaint.strokeWidth = 2f
            nc.drawLine(-len * 0.45f, -14f, len * 0.45f, -14f, p.strokePaint)
            nc.restore()
        }
    }

    // Hand-drawn animated marker strokes (stop-motion jittered ink)
    fun marker(type: String, px: Float, py: Float, w: Float, h: Float, color: Int, at: Float, lw: Float = 11f) {
        items.add { nc, p, u, sc, passAlpha, _ ->
            val k = ctCamEase(ctProg(u, at * sc, 420f * sc))
            if (k <= 0.01f) return@add
            val q = floor(u / 110f)
            nc.save()
            nc.translate(px, py)
            p.strokePaint.shader = null
            p.strokePaint.color = stCtAlpha(color, passAlpha)
            p.strokePaint.strokeWidth = lw
            p.strokePaint.strokeCap = Paint.Cap.ROUND
            p.strokePaint.strokeJoin = Paint.Join.ROUND
            val passes = if (type == "arrow") 2 else 1
            val steps = 24
            val maxI = (steps * k).toInt().coerceAtLeast(1)
            for (pass in 0 until passes) {
                p.scratchPath.reset()
                for (i in 0..maxI) {
                    val s = i.toFloat() / steps
                    val j = (ctRnd(q * 7f + pass * 31f + (i / 3).toFloat()) - 0.5f) * 6.5f
                    val qx: Float
                    val qy: Float
                    when (type) {
                        "circle" -> {
                            val a = -2.6f + s * 6.9f
                            qx = cos(a) * w * 0.5f * (1f + 0.06f * s)
                            qy = sin(a) * h * 0.5f * (1f - 0.08f * s)
                        }
                        "scribble" -> {
                            qx = (s - 0.5f) * w
                            qy = sin(s * 28f) * h * 0.5f
                        }
                        else -> {
                            qx = (s - 0.5f) * w
                            qy = sin(s * PI.toFloat()) * h + pass * 9f
                        }
                    }
                    if (i == 0) p.scratchPath.moveTo(qx + j, qy + j) else p.scratchPath.lineTo(qx + j, qy + j)
                }
                nc.drawPath(p.scratchPath, p.strokePaint)
            }
            if (type == "arrow" && k > 0.94f) {
                p.scratchPath.reset()
                p.scratchPath.moveTo(w * 0.5f - 46f, -8f)
                p.scratchPath.lineTo(w * 0.5f, 4f)
                p.scratchPath.lineTo(w * 0.5f - 34f, 40f)
                nc.drawPath(p.scratchPath, p.strokePaint)
            }
            nc.restore()
        }
    }

    // Spinning jagged paper starburst cutout
    fun burst(px: Float, py: Float, r: Float, n: Int, color: Int, at: Float, speed: Float = 2200f) {
        val starPath = Path()
        for (i in 0 until n * 2) {
            val a = i * PI.toFloat() / n
            val q = if (i % 2 == 1) r * 0.58f else r * (0.90f + ctRnd((i + n).toFloat()) * 0.18f)
            val vx = cos(a) * q
            val vy = sin(a) * q
            if (i == 0) starPath.moveTo(vx, vy) else starPath.lineTo(vx, vy)
        }
        starPath.close()
        items.add { nc, p, u, sc, passAlpha, _ ->
            val v = u - at * sc
            if (v < 0f) return@add
            val k = ctBack(ctProg(v, 0f, 360f * sc))
            if (k <= 0.01f) return@add
            nc.save()
            nc.translate(px, py)
            nc.rotate((u / speed) * 180f / PI.toFloat())
            nc.scale(k, k)
            p.fillPaint.shader = null
            p.fillPaint.color = stCtAlpha(0x38000000, passAlpha)
            nc.save()
            nc.translate(10f, 14f)
            nc.drawPath(starPath, p.fillPaint)
            nc.restore()
            p.fillPaint.color = stCtAlpha(color, passAlpha)
            nc.drawPath(starPath, p.fillPaint)
            nc.restore()
        }
    }

    // Spinning Ben-Day halftone dot cluster (pre-baked into 1 single Path — 1 GPU draw call!)
    fun halftone(px: Float, py: Float, r: Float, color: Int, at: Float) {
        val dotsPath = Path()
        val step = 42f
        var a = -r
        while (a <= r) {
            var b = -r
            while (b <= r) {
                val d = hypot(a, b)
                if (d < r) {
                    dotsPath.addCircle(a, b, 13.5f * (1f - d / r) + 1.8f, Path.Direction.CW)
                }
                b += step
            }
            a += step
        }
        items.add { nc, p, u, sc, passAlpha, _ ->
            val k = ctBack(ctProg(u, at * sc, 480f * sc))
            if (k <= 0.01f) return@add
            nc.save()
            nc.translate(px, py)
            nc.rotate((u / 3400f) * 180f / PI.toFloat())
            nc.scale(k, k)
            p.fillPaint.shader = null
            p.fillPaint.color = stCtAlpha(color, passAlpha)
            nc.drawPath(dotsPath, p.fillPaint)
            nc.restore()
        }
    }

    // Physical Polaroid frame automatically displaying the LIVE track Album Art!
    fun polaroid(px: Float, py: Float, rotRad: Float, at: Float, label: String) {
        val framePath = buildTornPath(460f, 540f, 41, 2.8f, maxPerEdge = 8)
        val fibPath = buildTornPath(465f, 545f, 49, 3.2f, maxPerEdge = 8)
        val frameSw = PaperSwatch(0xFFFDFBF5.toInt(), deck.ink, PaperTextureKind.NONE)
        val labelSz = min(46f, 46f * 380f / max(1f, ctMeasure(mp, fonts, label, CutoutFont.HAND, 46f)))
        val latin = ctIsPureLatin(label)
        val tf = fonts.resolve(CutoutFont.HAND, latin)
        val fallbackGrad = LinearGradient(0f, -240f, 0f, 150f, deck.accent1, deck.deskObsidian, Shader.TileMode.CLAMP)

        addPlaced(px, py, rotRad, at, (px + py).toInt(), boil = 0.55f, landStyle = CutoutLandStyle.STAMP_SLAM, triggerImpact = true) { nc, p, v, dropH, alpha, art ->
            drawPhysicalScrap(nc, p, framePath, fibPath, 460f, 540f, frameSw, 41, dropH, alpha, drawTexture = false)
            nc.save()
            nc.clipRect(-200f, -240f, 200f, 150f)
            if (art != null && !art.isRecycled && art.width > 0 && art.height > 0) {
                val scale = max(400f / art.width, 390f / art.height) * (1.04f + v * 0.00003f)
                val dw = art.width * scale
                val dh = art.height * scale
                p.srcRect.set(0, 0, art.width, art.height)
                p.rectF.set(-dw * 0.5f, -45f - dh * 0.5f, dw * 0.5f, -45f + dh * 0.5f)
                p.bitmapPaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                nc.drawBitmap(art, p.srcRect, p.rectF, p.bitmapPaint)
            } else {
                p.fillPaint.shader = fallbackGrad
                p.fillPaint.color = stCtAlpha(AndroidColor.WHITE, alpha)
                nc.drawRect(-200f, -240f, 200f, 150f, p.fillPaint)
                p.fillPaint.shader = null
                p.fillPaint.color = stCtAlpha(deck.accent2, alpha)
                nc.drawCircle(40f, -70f + sin(v / 900f) * 8f, 72f, p.fillPaint)
            }
            nc.restore()

            p.textPaint.shader = null
            p.textPaint.typeface = tf
            p.textPaint.textSize = labelSz
            p.textPaint.color = stCtAlpha(deck.ink, alpha)
            nc.drawText(label, 0f, 214f, p.textPaint)
        }
    }

    // Animated taut detective pinboard string snapping from (ax,ay) to (bx,by)
    fun pinString(ax: Float, ay: Float, bx: Float, by: Float, color: Int, at: Float) {
        items.add { nc, p, u, sc, passAlpha, _ ->
            val k = ctSoftEase(ctProg(u, at * sc, 280f * sc))
            if (k <= 0.01f) return@add
            val ex = ctLerp(ax, bx, k)
            val ey = ctLerp(ay, by, k)
            p.strokePaint.shader = null
            p.strokePaint.color = stCtAlpha(0x38000000, passAlpha)
            p.strokePaint.strokeWidth = 7f
            nc.drawLine(ax + 5f, ay + 8f, ex + 5f, ey + 8f, p.strokePaint)
            p.strokePaint.color = stCtAlpha(color, passAlpha)
            p.strokePaint.strokeWidth = 5.5f
            nc.drawLine(ax, ay, ex, ey, p.strokePaint)
        }
    }

    fun build(): CutoutScene {
        shots.sortBy { it.at }
        if (shots.isEmpty()) shots.add(CutoutShot(0f, CutoutBox(-500f, -300f, 500f, 300f), 0f, 0.80f))
        return CutoutScene(bgColor, deskKind, items, shots, impactList.toFloatArray(), entrySpinRad, entryCrashZoom)
    }
}

// =============================================================================
// 12 CRAZY PHYSICAL CUTOUT LAYOUTS (Zero AI Slop, Wild Camera Choreography!)
// =============================================================================

// --- 1. pXeroxCrash (NEW — Punk Photocopy Crash-Zoom + Highlighter Zips + Stamp Slam) ---
private fun buildCutoutXeroxCrash(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskObsidian, DeskKind.OBSIDIAN, deck, fonts, mp, entrySpinRad = -0.34f, entryCrashZoom = 0.58f)
    val c = ctChunks(w, min(3, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    sb.halftone(-540f, -240f, 320f, deck.accent1, 0f)
    sb.burst(540f, 240f, 250f, 18, deck.accent2, 80f, 1700f)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 265f
        val ox = if (i % 2 == 0) -110f else 110f
        val tilt = if (i % 2 == 0) -0.14f else 0.13f
        val at = t[i]
        sb.highlighterZip(ox, y, 1080f, 130f, if (i % 2 == 0) deck.accent2 else deck.accent1, tilt * 0.7f, at)
        val b = if (i == ctLongestIdx(c)) {
            sb.ransom(txt, ox, y, 225f, at + 40f, 1280f, tilt, addStaples = true, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = true)
        } else {
            sb.strip(txt.uppercase(), ox, y, 175f, at + 40f, if (i == 0) 4 else 1, CutoutFont.HEAVY, 1080f, tilt, landStyle = CutoutLandStyle.WHIP_SLIDE, triggerImpact = true)
        }
        all.add(b)
        sb.shot(at, listOf(b), -tilt * 1.45f, 0.86f, punchZoom = 0.16f)
    }

    sb.rubberStamp(c.last().split(" ").last(), 440f, -270f, 0.24f, deck.accent1, t.last() + 180f, 64f)
    sb.tapeCross(-520f, -220f, 260f, 165f)
    sb.shot(d * 0.80f, all, 0.06f, 0.88f, punchZoom = 0.10f)
    return sb.build()
}

// --- 2. pRansom (Upgraded — Heavy Crash-Zoom + Tape X + Wild Dutch Swings) ---
private fun buildCutoutRansom(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskPrimary, DeskKind.PRIMARY, deck, fonts, mp, entrySpinRad = 0.28f, entryCrashZoom = 0.48f)
    val c = ctChunks(w, min(3, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    sb.sheet(0f, 0f, 1240f, 760f, deck.newsprint, PaperTextureKind.NEWS, 0f, -0.05f, addCrease = true, landStyle = CutoutLandStyle.FLIP_X)
    sb.halftone(-520f, -260f, 270f, deck.accent2, 70f)
    sb.burst(550f, 240f, 200f, 18, deck.accent1, 140f)
    sb.tapeCross(-540f, -310f, 160f, 170f)
    sb.tapeCross(540f, 300f, 250f, 160f)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 265f
        val tilt = if (i % 2 == 0) -0.09f else 0.08f
        val at = t[i]
        val b = if (i == 0 || i == c.lastIndex) {
            sb.ransom(txt, 0f, y, 210f, at, 1340f, tilt, addStaples = true, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = (i == 0))
        } else {
            sb.strip(txt, 0f, y, 165f, at, 3, CutoutFont.MARKER, 1140f, tilt, landStyle = CutoutLandStyle.WHIP_SLIDE, triggerImpact = true)
        }
        all.add(b)
        sb.shot(at, listOf(b), if (i % 2 == 0) 0.22f else -0.20f, 0.84f, punchZoom = 0.14f)
    }

    sb.shot(d * 0.80f, all, -0.05f, 0.86f, punchZoom = 0.08f)
    return sb.build()
}

// --- 3. pFilmStrip (NEW — 35mm Contact Sheet + Live Album Art Frames + Razor Cuts!) ---
private fun buildCutoutFilmStrip(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskMat, DeskKind.MAT, deck, fonts, mp, entrySpinRad = 0.36f, entryCrashZoom = 0.52f)
    val c = ctChunks(w, min(3, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf(CutoutBox(-720f, -340f, 720f, 340f))

    sb.filmStrip(0f, -40f, -0.14f, 0f)
    sb.shot(0f, listOf(CutoutBox(-620f, -260f, 620f, 240f)), -0.22f, 0.84f, punchZoom = 0.12f)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 235f
        val ox = if (i % 2 == 0) -140f else 150f
        val tilt = if (i % 2 == 0) -0.11f else 0.09f
        val at = t[i]
        val b = if (i == ctLongestIdx(c)) {
            sb.ransom(txt, ox, y, 200f, at, 1200f, tilt, landStyle = CutoutLandStyle.FLIP_Y, heroImpact = true)
        } else {
            sb.strip(txt.uppercase(), ox, y, 165f, at, if (i % 2 == 0) 1 else 2, CutoutFont.COND, 960f, tilt, stickerBorder = true, landStyle = CutoutLandStyle.WHIP_SLIDE, triggerImpact = true)
        }
        all.add(b)
        sb.shot(at, listOf(b), if (i % 2 == 0) 0.18f else -0.24f, 0.84f, punchZoom = 0.15f)
    }

    sb.tapeCross(-520f, 220f, 280f, 155f)
    sb.rubberStamp("35MM", 520f, -270f, -0.18f, deck.accent2, t.last() + 140f, 58f)
    sb.shot(d * 0.80f, all, 0.04f, 0.88f)
    return sb.build()
}

// --- 4. pBig (Upgraded — Giant 24-pt Starburst + Massive Hero Slam + Crash-Zoom!) ---
private fun buildCutoutBig(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskObsidian, DeskKind.OBSIDIAN, deck, fonts, mp, entrySpinRad = -0.30f, entryCrashZoom = 0.55f)
    val c = ctChunks(w, min(3, max(1, w.size)))
    val hi = ctLongestIdx(c)
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    sb.burst(0f, 0f, 700f, 24, deck.accent1, 0f, 2100f)

    var y = -340f
    c.forEachIndexed { i, txt ->
        val at = t[i]
        val b: CutoutBox
        if (i == hi) {
            sb.highlighterZip(0f, y + 100f, 1360f, 170f, deck.accent2, -0.05f, at)
            b = sb.ransom(txt, 0f, y + 100f, 255f, at + 30f, 1500f, -0.06f, addStaples = true, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = true)
            sb.marker("circle", 0f, y + 100f, b.r - b.l + 150f, b.b - b.t + 120f, deck.ivory, at + 240f, 13f)
            y += 330f
            sb.shot(at, listOf(b), 0.20f, 0.90f, punchZoom = 0.18f)
        } else {
            b = sb.strip(txt, (if (i < hi) -1f else 1f) * 200f, y, 138f, at, if (i % 2 == 0) 4 else 1, CutoutFont.COND, 960f, (if (i < hi) -1f else 1f) * 0.10f, landStyle = CutoutLandStyle.WHIP_SLIDE)
            y += 225f
            sb.shot(at, listOf(b), (if (i < hi) -0.18f else 0.16f), 0.80f, punchZoom = 0.12f)
        }
        all.add(b)
    }

    sb.marker("arrow", -430f, 310f, 260f, 45f, deck.accent2, d * 0.54f, 12f)
    sb.shot(d * 0.80f, all, -0.04f, 0.86f)
    return sb.build()
}

// --- 5. pPhoto (Upgraded — Live Album Art Polaroid Slam + Bold Dutch Roll!) ---
private fun buildCutoutPhoto(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskMat, DeskKind.MAT, deck, fonts, mp, entrySpinRad = 0.26f, entryCrashZoom = 0.44f)
    val c = ctChunks(w, 3)
    val t = ctTimes(c.size, d)
    val all = mutableListOf(CutoutBox(-680f, -290f, -150f, 290f))

    sb.polaroid(-430f, 0f, -0.10f, 0f, c[0])
    sb.tapeCross(-575f, -245f, 190f, 150f)
    sb.shot(0f, listOf(CutoutBox(-680f, -290f, -150f, 290f)), -0.22f, 0.80f, punchZoom = 0.14f)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 240f
        val at = t[i]
        val b = if (i == 1) {
            sb.ransom(txt, 290f, y, 190f, at, 940f, 0.07f, landStyle = CutoutLandStyle.FLIP_Y, heroImpact = true)
        } else {
            sb.strip(txt, 290f, y, 148f, at, intArrayOf(1, 3, 2)[i % 3], if (i == 0) CutoutFont.SERIF else CutoutFont.MARKER, 900f, (if (i % 2 == 0) -1f else 1f) * 0.08f, landStyle = CutoutLandStyle.WHIP_SLIDE)
        }
        all.add(b)
        sb.shot(at, listOf(b), if (i % 2 == 0) 0.16f else -0.18f, 0.82f, punchZoom = 0.12f)
    }

    sb.shot(d * 0.80f, all, 0.04f, 0.88f)
    return sb.build()
}

// --- 6. pZineSpread (Upgraded — Open 2-Page Punk Zine + Live Album Cutout + Stamp) ---
private fun buildCutoutZineSpread(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskObsidian, DeskKind.OBSIDIAN, deck, fonts, mp, entrySpinRad = -0.24f, entryCrashZoom = 0.45f)
    val c = ctChunks(w, 3)
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    sb.sheet(-360f, 0f, 700f, 760f, deck.newsprint, PaperTextureKind.NEWS, 0f, -0.03f, addCrease = false, landStyle = CutoutLandStyle.FLIP_X)
    sb.sheet(360f, 0f, 700f, 760f, deck.ivory, PaperTextureKind.GRID, 45f, 0.03f, addCrease = false, landStyle = CutoutLandStyle.FLIP_X)

    // Center zine spine shadow + metallic staples
    sb.items.add { nc, p, u, sc, passAlpha, _ ->
        val k = ctSoftEase(ctProg(u, 50f * sc, 220f * sc))
        if (k <= 0.01f) return@add
        p.fillPaint.shader = null
        p.fillPaint.color = stCtAlpha(0x36000000, passAlpha * k)
        nc.drawRect(-14f, -370f, 14f, 370f, p.fillPaint)
        drawStaple(nc, p, 0f, -200f, PI.toFloat() * 0.5f, passAlpha * k)
        drawStaple(nc, p, 0f, 200f, PI.toFloat() * 0.5f, passAlpha * k)
    }

    // Live Album Art torn cutout pasted on the left page!
    val artPath = buildTornPath(380f, 380f, 313, 5f, maxPerEdge = 8)
    val artFib = buildTornPath(386f, 386f, 319, 6f, maxPerEdge = 8)
    val artSw = PaperSwatch(deck.accent1, deck.ink, PaperTextureKind.NONE)
    sb.items.add { nc, p, u, sc, passAlpha, art ->
        val k = ctSoftEase(ctProg(u, 60f * sc, 240f * sc))
        if (k <= 0.01f) return@add
        val dropH = 1f - k
        nc.save()
        nc.translate(-355f, -120f - dropH * 90f)
        nc.rotate((-0.08f + dropH * 0.25f) * 180f / PI.toFloat())
        val sp = 1f + dropH * 0.55f
        nc.scale(sp, sp)
        drawPhysicalScrap(nc, p, artPath, artFib, 380f, 380f, artSw, 313, dropH, passAlpha, drawTexture = false)
        if (art != null && !art.isRecycled && art.width > 0 && art.height > 0) {
            nc.save()
            nc.clipRect(-176f, -176f, 176f, 176f)
            val s = max(352f / art.width, 352f / art.height)
            p.srcRect.set(0, 0, art.width, art.height)
            p.rectF.set(-art.width * s * 0.5f, -art.height * s * 0.5f, art.width * s * 0.5f, art.height * s * 0.5f)
            p.bitmapPaint.alpha = (passAlpha * 255f).roundToInt().coerceIn(0, 255)
            nc.drawBitmap(art, p.srcRect, p.rectF, p.bitmapPaint)
            nc.restore()
        }
        nc.restore()
    }
    sb.tapeCross(-510f, -290f, 190f, 145f)

    val b0 = sb.strip(c[0].uppercase(), -355f, 195f, 125f, t[0], 4, CutoutFont.HEAVY, 600f, -0.07f, landStyle = CutoutLandStyle.STAMP_SLAM, triggerImpact = true)
    all.add(CutoutBox(-680f, -350f, 680f, 350f))
    sb.shot(0f, listOf(CutoutBox(-610f, -340f, -90f, 310f)), -0.18f, 0.84f, punchZoom = 0.14f)

    for (i in 1 until c.size) {
        val y = if (c.size == 2) 0f else (if (i == 1) -145f else 145f)
        val at = t[i]
        val b = if (i == c.lastIndex) {
            sb.ransom(c[i], 355f, y, 168f, at, 620f, 0.08f, addStaples = true, landStyle = CutoutLandStyle.FLIP_Y, heroImpact = true)
        } else {
            sb.strip(c[i], 355f, y, 138f, at, 2, CutoutFont.MARKER, 600f, -0.06f, landStyle = CutoutLandStyle.WHIP_SLIDE)
        }
        all.add(b)
        sb.shot(at, listOf(b), if (i % 2 == 0) -0.20f else 0.18f, 0.84f, punchZoom = 0.14f)
    }
    sb.rubberStamp("ISSUE 01", 495f, -275f, 0.22f, deck.accent1, t.last() + 140f, 52f)
    sb.shot(d * 0.80f, all, 0.04f, 0.90f)
    return sb.build()
}

// --- 7. pStairs (Upgraded — Stepped Diagonal Sheets + Hard ±28° Dutch-Tilt Camera!) ---
private fun buildCutoutStairs(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskLight, DeskKind.LIGHT, deck, fonts, mp, entrySpinRad = 0.34f, entryCrashZoom = 0.50f)
    val c = ctChunks(w, min(4, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    c.forEachIndexed { i, txt ->
        val x = (i - (c.size - 1) * 0.5f) * 350f
        val y = (i - (c.size - 1) * 0.5f) * 200f
        val tilt = -0.14f + i * 0.075f
        val at = t[i]
        sb.sheet(x, y, 640f, 250f, if (i % 2 == 0) deck.accent1 else deck.accent2, PaperTextureKind.DOTS, at, tilt, addCrease = false, landStyle = CutoutLandStyle.WHIP_SLIDE)
        val b = if (i == c.lastIndex) {
            sb.ransom(txt, x, y, 180f, at + 50f, 700f, tilt, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = true)
        } else {
            sb.strip(txt, x, y, 140f, at + 50f, if (i % 2 == 0) 4 else 1, CutoutFont.COND, 620f, tilt, landStyle = CutoutLandStyle.FLIP_Y)
        }
        all.add(b)
        sb.shot(at, listOf(b), tilt * 1.9f, 0.82f, punchZoom = 0.16f)
    }

    sb.shot(d * 0.80f, all, -0.06f, 0.88f)
    return sb.build()
}

// --- 8. pEvidenceBoard (Upgraded — Pinned Index Cards + Taut Strings + Zoom-Hops!) ---
private fun buildCutoutEvidenceBoard(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskPrimary, DeskKind.PRIMARY, deck, fonts, mp, entrySpinRad = -0.26f, entryCrashZoom = 0.46f)
    val c = ctChunks(w, min(4, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()
    val pinPts = mutableListOf<Pair<Float, Float>>()

    val coords = arrayOf(-450f to -195f, 340f to -150f, -280f to 200f, 430f to 195f)
    c.forEachIndexed { i, txt ->
        val (px, py) = coords[i % coords.size]
        val tilt = (if (i % 2 == 0) -1f else 1f) * (0.09f + (i % 3) * 0.03f)
        val at = t[i]
        val pinCol = if (i % 2 == 0) deck.accent1 else deck.accent2
        val b = sb.strip(
            txt.uppercase(), px, py, 145f, at,
            if (i == ctLongestIdx(c)) 2 else 0,
            if (i % 2 == 0) CutoutFont.COND else CutoutFont.MARKER,
            720f, tilt, pushpinColor = pinCol,
            landStyle = if (i % 2 == 0) CutoutLandStyle.STAMP_SLAM else CutoutLandStyle.FLIP_Y,
            triggerImpact = true,
        )
        val pinY = py - (b.b - b.t) * 0.40f
        pinPts.add(px to pinY)
        if (i > 0) {
            val (ax, ay) = pinPts[i - 1]
            sb.pinString(ax, ay, px, pinY, deck.accent1, at + 80f)
        }
        all.add(b)
        sb.shot(at, listOf(b), -tilt * 1.9f, 0.82f, punchZoom = 0.16f)
    }

    sb.rubberStamp("CONFIRMED", -420f, 285f, -0.14f, deck.accent2, t.last() + 140f, 52f)
    sb.shot(d * 0.80f, all, 0.04f, 0.90f)
    return sb.build()
}

// --- 9. pVinylSleeve (Upgraded — Live Album Sleeve + Spinning Disc + Slam Clippings!) ---
private fun buildCutoutVinylSleeve(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskPrimary, DeskKind.PRIMARY, deck, fonts, mp, entrySpinRad = 0.25f, entryCrashZoom = 0.45f)
    val c = ctChunks(w, 3)
    val t = ctTimes(c.size, d)
    val all = mutableListOf(CutoutBox(-720f, -340f, 760f, 340f))

    sb.items.add { nc, p, u, sc, passAlpha, _ ->
        val slide = ctSoftEase(ctProg(u, 60f * sc, 480f * sc))
        val discX = -430f + slide * 260f
        val r = 248f
        nc.save()
        nc.translate(discX, 0f)
        nc.rotate((u * 0.055f) % 360f)
        p.fillPaint.shader = null
        p.fillPaint.color = stCtAlpha(0x40000000, passAlpha)
        nc.drawCircle(10f, 14f, r, p.fillPaint)
        p.fillPaint.color = stCtAlpha(0xFF141418.toInt(), passAlpha)
        nc.drawCircle(0f, 0f, r, p.fillPaint)
        p.strokePaint.shader = null
        p.strokePaint.color = stCtAlpha(0x28FFFFFF, passAlpha)
        p.strokePaint.strokeWidth = 2.5f
        for (gr in CT_VINYL_GROOVES) nc.drawCircle(0f, 0f, gr, p.strokePaint)
        p.fillPaint.color = stCtAlpha(deck.accent2, passAlpha)
        nc.drawCircle(0f, 0f, 82f, p.fillPaint)
        p.fillPaint.color = stCtAlpha(deck.deskPrimary, passAlpha)
        nc.drawCircle(0f, 0f, 14f, p.fillPaint)
        nc.restore()
    }

    val sleevePath = buildTornPath(520f, 520f, 707, 3.2f, maxPerEdge = 8)
    val sleeveFib = buildTornPath(525f, 525f, 711, 3.8f, maxPerEdge = 8)
    val sleeveSw = PaperSwatch(deck.ivory, deck.ink, PaperTextureKind.NONE)
    sb.impact(180f)
    sb.items.add { nc, p, u, sc, passAlpha, art ->
        val k = ctSoftEase(ctProg(u, 0f, 260f * sc))
        val dropH = (1f - k).coerceIn(0f, 1f)
        nc.save()
        nc.translate(-450f - dropH * 190f, 0f)
        nc.rotate((-0.05f - dropH * 0.22f) * 180f / PI.toFloat())
        drawPhysicalScrap(nc, p, sleevePath, sleeveFib, 520f, 520f, sleeveSw, 707, dropH, passAlpha, drawTexture = false)
        nc.save()
        nc.clipRect(-246f, -246f, 246f, 246f)
        if (art != null && !art.isRecycled && art.width > 0 && art.height > 0) {
            val s = max(492f / art.width, 492f / art.height)
            p.srcRect.set(0, 0, art.width, art.height)
            p.rectF.set(-art.width * s * 0.5f, -art.height * s * 0.5f, art.width * s * 0.5f, art.height * s * 0.5f)
            p.bitmapPaint.alpha = (passAlpha * 255f).roundToInt().coerceIn(0, 255)
            nc.drawBitmap(art, p.srcRect, p.rectF, p.bitmapPaint)
        } else {
            p.fillPaint.shader = null
            p.fillPaint.color = stCtAlpha(deck.accent1, passAlpha)
            nc.drawRect(-246f, -246f, 246f, 246f, p.fillPaint)
        }
        nc.restore()
        nc.restore()
    }

    sb.shot(0f, listOf(CutoutBox(-720f, -290f, 80f, 290f)), -0.18f, 0.80f, punchZoom = 0.14f)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 230f
        val at = t[i]
        val b = if (i == ctLongestIdx(c)) {
            sb.ransom(txt, 360f, y, 180f, at, 820f, -0.07f, addStaples = true, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = true)
        } else {
            sb.strip(txt, 360f, y, 142f, at, intArrayOf(1, 3, 2)[i % 3], CutoutFont.COND, 760f, if (i % 2 == 0) 0.08f else -0.08f, stickerBorder = true, landStyle = CutoutLandStyle.WHIP_SLIDE)
        }
        all.add(b)
        sb.shot(at, listOf(b, CutoutBox(-80f, y - 160f, b.r + 60f, y + 160f)), if (i % 2 == 0) 0.16f else -0.18f, 0.82f, punchZoom = 0.12f)
    }

    sb.shot(d * 0.80f, all, 0.04f, 0.90f)
    return sb.build()
}

// --- 10. pColumns (Upgraded — Opposing Sheets + Highlighter Zip + Gutter Clippings!) ---
private fun buildCutoutColumns(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskObsidian, DeskKind.OBSIDIAN, deck, fonts, mp, entrySpinRad = -0.32f, entryCrashZoom = 0.50f)
    val c = ctChunks(w, min(3, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    sb.sheet(-360f, 0f, 640f, 880f, deck.accent1, PaperTextureKind.NEWS, 0f, -0.06f, landStyle = CutoutLandStyle.FLIP_X)
    sb.sheet(360f, 0f, 640f, 880f, deck.accent2, PaperTextureKind.GRID, 60f, 0.06f, landStyle = CutoutLandStyle.FLIP_X)
    sb.tapeCross(0f, -330f, 160f, 165f)
    sb.tapeCross(0f, 330f, 240f, 165f)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 265f
        val x = if (i % 2 == 0) -140f else 140f
        val at = t[i]
        val b = if (i == 0) {
            sb.ransom(txt, x, y, 200f, at, 1180f, -0.07f, addStaples = true, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = true)
        } else {
            sb.strip(txt, x, y, 162f, at, if (i % 2 == 0) 4 else 1, CutoutFont.MARKER, 1020f, if (i % 2 == 0) -0.08f else 0.08f, landStyle = CutoutLandStyle.RIP_OPEN)
        }
        all.add(b)
        sb.shot(at, listOf(b), if (i % 2 == 0) -0.20f else 0.20f, 0.82f, punchZoom = 0.14f)
    }

    sb.shot(d * 0.80f, all, 0.03f, 0.88f)
    return sb.build()
}

// --- 11. pNotes (Upgraded — Lined Notebook + Electric Chisel Highlighter + Rip-Open!) ---
private fun buildCutoutNotes(w: List<String>, d: Float, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskLight, DeskKind.LIGHT, deck, fonts, mp, entrySpinRad = 0.24f, entryCrashZoom = 0.44f)
    val c = ctChunks(w, min(3, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    sb.sheet(0f, 0f, 1180f, 800f, deck.ivory, PaperTextureKind.LINES, 0f, 0.04f, addCrease = true, landStyle = CutoutLandStyle.FLIP_Y)
    sb.tapeCross(-520f, -340f, 130f, 165f)
    sb.tapeCross(520f, 340f, 210f, 165f)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 245f
        val at = t[i]
        if (i == c.lastIndex) sb.highlighterZip(0f, y, 1020f, 145f, deck.accent2, -0.04f, at)
        val b = if (i == c.lastIndex) {
            sb.ransom(txt, 0f, y, 200f, at + 40f, 1180f, -0.05f, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = true)
        } else {
            sb.strip(txt, 0f, y, 152f, at, 1, if (i == 0) CutoutFont.SERIF_ITALIC else CutoutFont.HAND, 1020f, (if (i % 2 == 0) -1f else 1f) * 0.06f, landStyle = CutoutLandStyle.RIP_OPEN)
        }
        all.add(b)
        sb.shot(at, listOf(b), if (i % 2 == 0) 0.16f else -0.18f, 0.82f, punchZoom = 0.14f)
    }

    val last = all.last()
    sb.marker("circle", (last.l + last.r) * 0.5f, (last.t + last.b) * 0.5f, last.r - last.l + 125f, last.b - last.t + 95f, deck.accent1, t.last() + 260f, 12f)
    sb.shot(d * 0.80f, all, -0.04f, 0.88f)
    return sb.build()
}

// --- 12. pStickerBomb (Upgraded — Die-Cut Vinyl Stickers + Perforated Ticket + Stamp!) ---
private fun buildCutoutStickerBomb(w: List<String>, d: Float, lineIdx: Int, deck: CutoutDeck, fonts: CutoutFonts, mp: Paint): CutoutScene {
    val sb = CutoutSceneBuilder(deck.deskMat, DeskKind.MAT, deck, fonts, mp, entrySpinRad = -0.32f, entryCrashZoom = 0.52f)
    val c = ctChunks(w, min(4, max(2, w.size)))
    val t = ctTimes(c.size, d)
    val all = mutableListOf<CutoutBox>()

    sb.halftone(520f, -240f, 300f, deck.accent2, 0f)
    sb.burst(-580f, 240f, 205f, 16, deck.accent1, 100f)

    val stubLabel = "ADMIT ONE · NO.${((lineIdx % 99) + 1).toString().padStart(2, '0')}"
    sb.strip(stubLabel, -440f, -340f, 54f, 0f, 3, CutoutFont.COND, 540f, -0.12f, stickerBorder = true, landStyle = CutoutLandStyle.WHIP_SLIDE)

    c.forEachIndexed { i, txt ->
        val y = (i - (c.size - 1) * 0.5f) * 218f
        val ox = if (i % 2 == 0) -105f else 115f
        val tilt = if (i % 2 == 0) -0.12f else 0.11f
        val at = t[i]
        val b = if (i == ctLongestIdx(c)) {
            sb.ransom(txt, ox, y, 215f, at, 1180f, tilt, landStyle = CutoutLandStyle.STAMP_SLAM, heroImpact = true)
        } else {
            sb.strip(txt.uppercase(), ox, y, 168f, at, intArrayOf(2, 1, 4, 6)[i % 4], CutoutFont.HEAVY, 980f, tilt, stickerBorder = true, landStyle = CutoutLandStyle.FLIP_Y, triggerImpact = true)
        }
        all.add(b)
        sb.shot(at, listOf(b), -tilt * 1.65f, 0.80f, punchZoom = 0.15f)
    }

    sb.marker("scribble", 0f, all.last().b + 48f, 640f, 44f, deck.accent2, t.last() + 260f, 12f)
    sb.shot(d * 0.80f, all, -0.05f, 0.88f)
    return sb.build()
}

// =============================================================================
// BUILD ALL SCENES ONCE PER TRACK
// =============================================================================
private fun buildCutoutTimeline(
    lyrics: LyricsResult?,
    romanizedMode: String,
    deck: CutoutDeck,
    fonts: CutoutFonts,
): List<CutoutLineEntry> {
    val synced = lyrics?.synced ?: return emptyList()
    if (synced.isEmpty()) return emptyList()

    val mp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    val dirs = arrayOf(1f to 0f, 0f to 1f, -1f to 0f, 0f to -1f)
    val entries = ArrayList<CutoutLineEntry>(synced.size)

    var n = 0
    for (i in synced.indices) {
        val raw = synced[i].text.trim()
        if (raw.isEmpty()) continue
        val text = if (romanizedMode == "replace") {
            val rom = synced[i].romanized?.takeIf { it.isNotBlank() } ?: LyricsTransliterator.romanizeIfNeeded(raw)
            if (!rom.isNullOrBlank()) rom.trim() else raw
        } else {
            raw
        }
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) continue

        val startMs = synced[i].timeMs.toFloat()
        val nextMs = if (i + 1 < synced.size) synced[i + 1].timeMs.toFloat() else startMs + 4200f
        val rawGap = (nextMs - startMs).coerceAtLeast(620f)
        val durMs = rawGap.coerceIn(620f, 5800f)
        val gapToNextMs = (nextMs - (startMs + durMs)).coerceAtLeast(0f)

        val scene = when (n % 12) {
            0 -> buildCutoutXeroxCrash(words, durMs, deck, fonts, mp)
            1 -> buildCutoutRansom(words, durMs, deck, fonts, mp)
            2 -> buildCutoutFilmStrip(words, durMs, deck, fonts, mp)
            3 -> buildCutoutBig(words, durMs, deck, fonts, mp)
            4 -> buildCutoutPhoto(words, durMs, deck, fonts, mp)
            5 -> buildCutoutZineSpread(words, durMs, deck, fonts, mp)
            6 -> buildCutoutStairs(words, durMs, deck, fonts, mp)
            7 -> buildCutoutEvidenceBoard(words, durMs, deck, fonts, mp)
            8 -> buildCutoutVinylSleeve(words, durMs, deck, fonts, mp)
            9 -> buildCutoutColumns(words, durMs, deck, fonts, mp)
            10 -> buildCutoutNotes(words, durMs, deck, fonts, mp)
            else -> buildCutoutStickerBomb(words, durMs, n, deck, fonts, mp)
        }

        val (dx, dy) = dirs[n % 4]
        entries.add(CutoutLineEntry(startMs, durMs, gapToNextMs, dx, dy, if (n % 2 == 1) -1f else 1f, n, scene))
        n++
    }
    return entries
}

private fun findActiveCutoutIndex(entries: List<CutoutLineEntry>, ms: Float): Int {
    if (entries.isEmpty() || ms < entries[0].startMs) return -1
    var lo = 0
    var hi = entries.lastIndex
    var ans = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (entries[mid].startMs <= ms) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

// =============================================================================
// OVERDRIVE DIRECTOR CAMERA (Crash-Zooms, Hard Dutch Rolls, Desk Impact Shake!)
// =============================================================================
private data class CutoutCam(val x: Float, val y: Float, val z: Float, val r: Float, val sx: Float, val sy: Float)

private fun computeCutoutShotZoom(shot: CutoutShot, viewW: Float, viewH: Float): Float {
    val bw = max(1f, shot.box.r - shot.box.l)
    val bh = max(1f, shot.box.b - shot.box.t)
    // Pull framing back ~16% for comfortable breathing room around cutouts & Dutch tilts
    val framedFill = (shot.fill * 0.83f).coerceIn(0.56f, 0.76f)
    val zX = (viewW * framedFill) / bw
    val zY = (viewH * framedFill) / bh
    val minUnit = min(viewW / CT_STAGE_W, viewH / CT_STAGE_H)
    return min(1.82f * minUnit, min(zX, zY)).coerceAtLeast(0.08f)
}

private fun computeCutoutCamera(
    entry: CutoutLineEntry,
    u: Float,
    viewW: Float,
    viewH: Float,
    skipWhip: Boolean,
): CutoutCam {
    val shots = entry.scene.shots
    val s0 = shots[0]
    var cx = (s0.box.l + s0.box.r) * 0.5f
    var cy = (s0.box.t + s0.box.b) * 0.5f
    var lz = ln(computeCutoutShotZoom(s0, viewW, viewH))
    var cr = s0.rotRad * 0.62f
    var shotPunch = 0f

    // Keep word/shot start times dead-on sync (timeScale <= 1f), while camera glide breathes smoothly on normal songs!
    val timeScale = (entry.durMs / 2400f).coerceIn(0.42f, 1.0f)
    val camGlide = (entry.durMs / 2500f).coerceIn(0.45f, 1.25f)
    val camWidth = 620f * camGlide
    val camLead = 185f * timeScale

    for (i in 1 until shots.size) {
        val s = shots[i]
        val rawK = ctProg(u, s.at * timeScale - camLead, camWidth)
        if (rawK <= 0f) continue
        val k = ctCamEase(rawK)
        val tx = (s.box.l + s.box.r) * 0.5f
        val ty = (s.box.t + s.box.b) * 0.5f
        val tz = ln(computeCutoutShotZoom(s, viewW, viewH))
        cx = ctLerp(cx, tx, k)
        cy = ctLerp(cy, ty, k)
        lz = ctLerp(lz, tz, k)
        cr = ctLerp(cr, s.rotRad * 0.62f, k)
        if (rawK < 1f && s.punchZoom > 0f) {
            shotPunch += sin(rawK * PI.toFloat()) * (s.punchZoom * 0.40f)
        }
    }

    // Crisp, weighted Physical Desk Impact Shake (damped 140ms thud without manic jitter)
    var shakeX = 0f
    var shakeY = 0f
    var shakeR = 0f
    var shakeZ = 0f
    if (!skipWhip) {
        val impacts = entry.scene.impacts
        for (i in impacts.indices) {
            val dt = u - impacts[i] * timeScale
            if (dt in 0f..145f) {
                val env = (1f - dt / 145f) * (1f - dt / 145f)
                val osc = sin(dt * 0.115f + i * 2.1f)
                shakeX += osc * 9.5f * env
                shakeY += cos(dt * 0.135f + i * 1.4f) * 8.5f * env
                shakeR += osc * 0.016f * env
                shakeZ += env * 0.024f
            }
        }
    }

    // Subtle 10fps analog rostrum gate weave
    val gateTick = floor(u / 100f)
    val gateX = (ctRnd(gateTick + entry.index * 7f) - 0.5f) * 2.2f
    val gateY = (ctRnd(gateTick + entry.index * 13f + 41f) - 0.5f) * 2.2f

    val p = ctClamp01(u / entry.durMs.coerceAtLeast(1f))
    val whipInDur = min(560f, entry.durMs * 0.34f)
    val whipOutDur = min(320f, entry.durMs * 0.22f)
    val inn = if (skipWhip) 0f else (1f - ctEaseOutExpo(ctProg(u, 0f, whipInDur)))
    val allowOut = !skipWhip && entry.gapToNextMs < 1800f
    val outk = if (allowOut) ctEaseInExpo(ctProg(u, entry.durMs - whipOutDur, whipOutDur)) else 0f

    val crashZ = entry.scene.entryCrashZoom * 0.44f
    val entrySpin = entry.scene.entrySpinRad * 0.58f

    return CutoutCam(
        x = cx + sin(u / 1850f) * 7f,
        y = cy + cos(u / 2250f) * 6f,
        z = exp(lz) * (0.96f + 0.06f * p + shotPunch + shakeZ) * (1f + inn * crashZ - outk * 0.14f),
        r = cr + inn * entrySpin - outk * (entrySpin * 0.72f) + shakeR + sin(u / 2400f) * 0.008f,
        sx = (inn * entry.dirX - outk * entry.dirX) * viewW * 0.26f + shakeX + gateX,
        sy = (inn * entry.dirY - outk * entry.dirY) * viewH * 0.26f + shakeY + gateY,
    )
}

private fun drawDeskSurface(nc: AndroidCanvas, p: CutoutPainter, bgArgb: Int, kind: DeskKind, viewW: Float, viewH: Float) {
    p.fillPaint.shader = null
    p.fillPaint.color = bgArgb
    nc.drawRect(0f, 0f, viewW, viewH, p.fillPaint)

    if (kind == DeskKind.MAT) {
        p.texPaint.shader = p.matGridShader
        p.texPaint.alpha = 255
        nc.drawRect(0f, 0f, viewW, viewH, p.texPaint)
    }
}

// Page-tear wipe: a giant ragged sheet sweeps cleanly across the cut!
private fun drawPageTearWipe(
    nc: AndroidCanvas,
    p: CutoutPainter,
    entry: CutoutLineEntry,
    u: Float,
    viewW: Float,
    viewH: Float,
    deck: CutoutDeck,
    tearPath: Path,
) {
    if (entry.durMs < 950f) return
    val dur = min(220f, entry.durMs * 0.19f)
    val prog: Float? = when {
        u < dur -> 0.5f + (u / dur) * 0.5f
        entry.gapToNextMs < 1800f && u > entry.durMs - dur -> ((u - (entry.durMs - dur)) / dur) * 0.5f
        else -> null
    }
    if (prog == null) return
    val e = ctCamEase(ctClamp01(prog))
    val px = (1f - e * 2f) * (viewW * 1.28f) * entry.flip
    val col = when (entry.index and 3) {
        0 -> deck.newsprint
        1 -> deck.accent2
        2 -> deck.ink
        else -> deck.accent1
    }

    nc.save()
    nc.translate(viewW * 0.5f + px, viewH * 0.5f)
    nc.rotate(4.5f * entry.flip)
    nc.scale(viewW / 1400f, viewH / 900f)
    p.fillPaint.shader = null
    p.fillPaint.color = 0x3A000000
    nc.save()
    nc.translate(14f, 16f)
    nc.drawPath(tearPath, p.fillPaint)
    nc.restore()
    p.fillPaint.color = col
    nc.drawPath(tearPath, p.fillPaint)
    nc.restore()
}

private fun drawCutoutScenePass(
    nc: AndroidCanvas,
    p: CutoutPainter,
    entry: CutoutLineEntry,
    u: Float,
    cam: CutoutCam,
    viewW: Float,
    viewH: Float,
    passAlpha: Float,
    art: Bitmap?,
) {
    val speedScale = (entry.durMs / 2400f).coerceIn(0.42f, 1.0f)
    nc.save()
    nc.translate(viewW * 0.5f + cam.sx, viewH * 0.5f + cam.sy)
    nc.scale(cam.z, cam.z)
    nc.rotate(cam.r * 180f / PI.toFloat())
    nc.translate(-cam.x, -cam.y)
    for (item in entry.scene.items) {
        item(nc, p, u, speedScale, passAlpha, art)
    }
    nc.restore()
}

// =============================================================================
// COMPOSABLE ENTRY POINT: SolenneCutoutTypographyStage
// =============================================================================
@Composable
internal fun SolenneCutoutTypographyStage(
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

    // Idle clock ticks ONLY when no track is loaded (0% CPU when paused!)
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

    // Always-dynamic album-art palette & paper swatch deck
    val albumPalette = remember(artworkBitmap, accentColor) {
        extractAlbumLyricPalette(artworkBitmap, accentColor)
    }
    val deck = remember(albumPalette, accentColor) {
        buildCutoutDeck(albumPalette, accentColor)
    }

    // Isolated Layout 4 display typefaces
    val cutoutFonts = remember(settings.lyricsFontMode, settings.lyricsCustomFont) {
        if (settings.lyricsFontMode == "single") {
            val tf = PosterTypefaceCache.get(context, PosterTypefaceCache.resolveDisplayResId(settings.lyricsCustomFont))
            CutoutFonts(tf, tf, tf, tf, tf, tf, tf, tf)
        } else {
            CutoutFonts(
                sans = PosterTypefaceCache.get(context, R.font.typo_poppins_black),
                serif = PosterTypefaceCache.get(context, R.font.typo_opera_lyrics_smooth),
                cond = PosterTypefaceCache.get(context, R.font.typo_victory_striker_sans),
                serifItalic = PosterTypefaceCache.get(context, R.font.typo_instrument_serif_italic),
                marker = PosterTypefaceCache.get(context, R.font.typo_poppins_bold_italic),
                heavy = PosterTypefaceCache.get(context, R.font.typo_milker),
                display = PosterTypefaceCache.get(context, R.font.typo_1up),
                hand = PosterTypefaceCache.get(context, R.font.typo_just_another_hand),
            )
        }
    }

    // Precompute all torn Paths, paper swatches, ransom pieces, & camera shots ONCE per track!
    val timeline = remember(lyrics, settings.lyricsRomanizedMode, deck, cutoutFonts) {
        buildCutoutTimeline(
            lyrics = lyrics,
            romanizedMode = settings.lyricsRomanizedMode,
            deck = deck,
            fonts = cutoutFonts,
        )
    }

    val tearPath = remember { buildTornPath(1750f, 1200f, 505, 32f) }
    val introCardPath = remember { buildTornPath(760f, 260f, 99, 8f) }
    val introCardFib = remember { buildTornPath(766f, 266f, 107, 9f) }
    val painter = remember { CutoutPainter() }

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
            val adjustedMs = (curLivePosMs + settings.lyricsOffsetMs + 110L).toFloat()
            val tMs = (if (hasTrack && curLivePosMs > 0L) curLivePosMs else animClockMs).toFloat()

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                painter.ensureVignette(viewW, viewH)

                val activeIdx = findActiveCutoutIndex(timeline, adjustedMs)
                val activeEntry = if (activeIdx in timeline.indices) timeline[activeIdx] else null

                // Intro / Loading / No-Track physical cutout card state
                if (!hasTrack || activeEntry == null) {
                    drawDeskSurface(nc, painter, deck.deskMat, DeskKind.MAT, viewW, viewH)

                    val cx = viewW * 0.5f
                    val cy = viewH * 0.5f
                    val scale = (min(viewW / 920f, viewH / 520f)).coerceIn(0.45f, 1.35f)
                    val boil = floor(tMs / 100f)
                    val bx = (ctRnd(boil) - 0.5f) * 3f
                    val by = (ctRnd(boil + 40f) - 0.5f) * 3f

                    nc.save()
                    nc.translate(cx + bx, cy + by)
                    nc.rotate(-2.2f)
                    nc.scale(scale, scale)
                    val sw = PaperSwatch(deck.newsprint, deck.ink, PaperTextureKind.NEWS)
                    drawPhysicalScrap(nc, painter, introCardPath, introCardFib, 760f, 260f, sw, 99, 0f, 1f, addCrease = true)

                    val titleText = when {
                        !hasTrack -> "SOLENNE CUTOUT"
                        isLoading -> "SYNCING LYRICS"
                        trackTitle.isNotBlank() -> trackTitle.uppercase()
                        else -> "INSTRUMENTAL"
                    }
                    val latin = ctIsPureLatin(titleText)
                    painter.textPaint.shader = null
                    painter.textPaint.typeface = cutoutFonts.resolve(CutoutFont.COND, latin)
                    painter.textPaint.textSize = 96f
                    val tw = painter.textPaint.measureText(titleText).coerceAtLeast(1f)
                    if (tw > 660f) painter.textPaint.textSize *= 660f / tw
                    painter.textPaint.color = deck.ink
                    val fm = painter.textPaint.fontMetrics
                    nc.drawText(titleText, 0f, -(fm.ascent + fm.descent) * 0.5f - 14f, painter.textPaint)

                    if (trackArtist.isNotBlank()) {
                        painter.metaPaint.textSize = 24f
                        painter.metaPaint.color = deck.accent1
                        val sub = trackArtist.uppercase()
                        val swTxt = painter.metaPaint.measureText(sub)
                        nc.drawText(sub, -swTxt * 0.5f, 72f, painter.metaPaint)
                    }
                    nc.restore()

                    nc.drawRect(0f, 0f, viewW, viewH, painter.vigPaint)
                    return@drawIntoCanvas
                }

                // Smooth tabletop color crossfade between scenes
                val rawU = (adjustedMs - activeEntry.startMs).coerceAtLeast(0f)
                val prevBg = if (activeIdx > 0) timeline[activeIdx - 1].scene.bgColor else activeEntry.scene.bgColor
                val bgK = ctEaseOutExpo(ctProg(rawU, 0f, min(320f, activeEntry.durMs * 0.35f)))
                val bgArgb = ctBlendArgb(prevBg, activeEntry.scene.bgColor, bgK)
                drawDeskSurface(nc, painter, bgArgb, activeEntry.scene.deskKind, viewW, viewH)

                // Seekbar discontinuity guard (> 650ms jump or paused -> clean instant settle!)
                val nowNs = System.nanoTime()
                if (painter.lastRenderedMs >= 0f && abs(adjustedMs - painter.lastRenderedMs) > 650f) {
                    painter.seekSettleUntilNs = nowNs + 420_000_000L
                }
                painter.lastRenderedMs = adjustedMs
                val isSeekingJump = nowNs < painter.seekSettleUntilNs || !isPlaying

                val camNow = computeCutoutCamera(activeEntry, rawU, viewW, viewH, skipWhip = isSeekingJump)

                // Single razor-sharp hardware pass (zero triple-draw overhead on fast lyrics!)
                drawCutoutScenePass(nc, painter, activeEntry, rawU, camNow, viewW, viewH, 1f, artworkBitmap)

                // Physical torn-paper page-wipe transition (suppressed on seek jumps!)
                if (!isSeekingJump) {
                    drawPageTearWipe(nc, painter, activeEntry, rawU, viewW, viewH, deck, tearPath)
                }

                // Subtle corner ornament stamp (MJ easter egg strictly on MJ tracks!)
                val (ornTf, ornGlyph) = pickPosterOrnament(
                    context = context,
                    seed = activeIdx * 43 + trackTitle.hashCode(),
                    isMjTrack = isMjTrack,
                )
                painter.textPaint.shader = null
                painter.textPaint.typeface = ornTf
                painter.textPaint.textSize = (min(viewW, viewH) * 0.095f).coerceIn(28f, 56f)
                painter.textPaint.color = stCtAlpha(deck.accent2, 0.72f)
                val ornW = painter.textPaint.measureText(ornGlyph)
                nc.drawText(ornGlyph, viewW - ornW * 0.5f - viewW * 0.04f, viewH * 0.125f, painter.textPaint)

                // Warm cinema tabletop vignette
                nc.drawRect(0f, 0f, viewW, viewH, painter.vigPaint)
            }
        }
    }
}
