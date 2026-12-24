package com.solenne.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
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
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// =============================================================================
// SOLENNE STUDIO TYPOGRAPHY STAGE (v69 — Layout 4: "studio")
// =============================================================================
// Multi-shot director-camera kinetic typography engine ported from lyric-flow
// and expanded to 10 high-craft Swiss / After-Effects motion-graphics templates:
//   1. tShard        — Outlined hero + spinning polygon + italic drop-cap + 90° vertical
//   2. tCollage      — Sliding dark editorial panels + starbursts + clipped negative-space
//   3. tRiver        — Monumental drop-cap + oscillating pillar + animated ink ribbon wave
//   4. tDrop         — Cascading stack + sliding ink curtains revealing negative-space initials
//   5. tGradient     — Monumental condensed gradient hero + gliding pill + geometric blocks
//   6. tNight        — Obsidian stage + 1350px bookend glyphs + dashed animated frame
//   7. tStaircase    — Architectural stepped cascade + animated L-bracket conduits + ghost numeral
//   8. tSplitCurtain — Razor split-screen with dual-clip negative-space seam color inversion
//   9. tKineticStamp — Swiss editorial bento grid with drawn cell borders + angled corner stamp
//  10. tTelescopic   — Monumental hollow opener sliced by animated guillotine cutout band
//
// Performance & UX guarantees (v68+):
//  - Zero recompositions/sec during playback via draw-phase livePosMsProvider
//  - O(log N) binary search for active lyric line
//  - Adaptive fast-rap timing scaling (camera, stagger, whip-in/out)
//  - Seekbar discontinuity guard (>650ms jump or paused -> clean instant settle)
//  - Responsive portrait + landscape camera framing (never clips horizontally/vertically)
//  - Always-dynamic album-art multicolor palette (high-contrast luminance clamping)
//  - Zero offscreen bitmaps, zero setShadowLayer, pre-allocated Paint/Path/RectF
// =============================================================================

private const val ST_STAGE_W = 1920f
private const val ST_STAGE_H = 1080f

// -----------------------------------------------------------------------------
// Math, Easing & Color Helpers (file-private to avoid cross-file collisions)
// -----------------------------------------------------------------------------
private fun stClamp01(v: Float): Float = v.coerceIn(0f, 1f)
private fun stProg(u: Float, s: Float, d: Float): Float = if (d <= 0.001f) {
    if (u >= s) 1f else 0f
} else {
    stClamp01((u - s) / d)
}
private fun stLerp(a: Float, b: Float, k: Float): Float = a + (b - a) * k
private fun stEaseOutExpo(v: Float): Float = if (v >= 1f) 1f else 1f - 2f.pow(-10f * v)
private fun stEaseInExpo(v: Float): Float = if (v <= 0f) 0f else 2f.pow(10f * v - 10f)
private fun stBack(v: Float): Float {
    val t = stClamp01(v)
    val m = t - 1f
    return 1f + 2.4f * m * m * m + 1.4f * m * m
}

private fun stCubicBezier(x1: Float, y1: Float, x2: Float, y2: Float, v: Float): Float {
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

private fun stCamEase(v: Float): Float = stCubicBezier(0.72f, 0f, 0.18f, 1f, v)
private fun stSoftEase(v: Float): Float = stCubicBezier(0.22f, 1f, 0.36f, 1f, v)

private fun stWithAlpha(argb: Int, alpha: Float): Int {
    val a = ((AndroidColor.alpha(argb) / 255f) * alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return (argb and 0x00FFFFFF) or (a shl 24)
}

private fun stBlendArgb(c1: Int, c2: Int, t: Float): Int {
    val k = stClamp01(t)
    val a = (AndroidColor.alpha(c1) + (AndroidColor.alpha(c2) - AndroidColor.alpha(c1)) * k).roundToInt()
    val r = (AndroidColor.red(c1) + (AndroidColor.red(c2) - AndroidColor.red(c1)) * k).roundToInt()
    val g = (AndroidColor.green(c1) + (AndroidColor.green(c2) - AndroidColor.green(c1)) * k).roundToInt()
    val b = (AndroidColor.blue(c1) + (AndroidColor.blue(c2) - AndroidColor.blue(c1)) * k).roundToInt()
    return AndroidColor.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}

private fun stLuminance(argb: Int): Float {
    val r = AndroidColor.red(argb) / 255f
    val g = AndroidColor.green(argb) / 255f
    val b = AndroidColor.blue(argb) / 255f
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

private fun stShiftHue(argb: Int, deg: Float, satMin: Float = 0.52f, valMin: Float = 0.55f, valMax: Float = 0.94f): Int {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(argb, hsv)
    hsv[0] = (hsv[0] + deg + 360f) % 360f
    hsv[1] = hsv[1].coerceIn(satMin, 0.92f)
    hsv[2] = hsv[2].coerceIn(valMin, valMax)
    return AndroidColor.HSVToColor(255, hsv)
}

private fun stIsPureLatin(s: String): Boolean {
    for (ch in s) {
        val code = ch.code
        val ok = (code in 0x0000..0x024F) || (code in 0x2000..0x206F)
        if (!ok) return false
    }
    return true
}

// -----------------------------------------------------------------------------
// Dynamic Album-Art Palette (Always Dynamic — Zero Static Toggles)
// -----------------------------------------------------------------------------
private data class StudioPalette(
    val paper: Int,       // High-luminance album-tinted cream/stock ground
    val ink: Int,         // Deep high-contrast album-tinted ink
    val darkGround: Int,  // Rich deep obsidian ground for tNight / dark panels
    val panelBorder: Int, // Subtle editorial card border
    val accent1: Int,     // Primary vivid album accent
    val accent2: Int,     // Secondary vivid album accent
    val accent3: Int,     // Tertiary harmonic album accent
    val accent4: Int,     // Punchy fourth accent (stars/stamps/slabs)
    val softTint1: Int,   // Light pastel tint 1 (for starbursts / pills)
    val softTint2: Int,   // Light pastel tint 2
    val gradA1: Int,      // Gradient pair A (tGradient hero)
    val gradA2: Int,
    val gradB1: Int,      // Gradient pair B (tGradient ribbon / slabs)
    val gradB2: Int,
    val gradC1: Int,      // Gradient pair C (tGradient collage shapes)
    val gradC2: Int,
)

private fun resolveStudioPalettes(albumPalette: List<Color>, fallbackAccent: Color): List<StudioPalette> {
    val pool = albumPalette + fallbackAccent
    val sorted = pool.sortedByDescending { c ->
        val h = FloatArray(3)
        AndroidColor.colorToHSV(c.toArgb(), h)
        h[1] * (0.45f + 0.55f * h[2])
    }
    val primaryRaw = sorted.firstOrNull()?.toArgb() ?: 0xFF1624D4.toInt()
    val hsv1 = FloatArray(3).also { AndroidColor.colorToHSV(primaryRaw, it) }
    val isMono = hsv1[1] < 0.14f

    val h1 = if (isMono) 232f else hsv1[0]
    val s1 = if (isMono) 0.78f else hsv1[1].coerceIn(0.62f, 0.96f)
    val v1 = if (isMono) 0.52f else hsv1[2].coerceIn(0.38f, 0.58f)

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
        hsv2[1] = (s1 * 0.95f).coerceIn(0.66f, 0.94f)
        hsv2[2] = 0.86f
    }
    val h2 = hsv2[0]
    val s2 = hsv2[1].coerceIn(0.62f, 0.96f)

    val h3 = (h1 + 225f) % 360f
    val h4 = (h2 + 42f) % 360f

    val ivory = AndroidColor.rgb(255, 246, 232)
    val deepObsidian = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.32f, 0.56f), 0.09f))
    val vividPrimary = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.74f, 0.98f), 0.95f))
    val vividSecondary = AndroidColor.HSVToColor(floatArrayOf(h2, s2.coerceIn(0.72f, 0.98f), 0.95f))
    val vividTertiary = AndroidColor.HSVToColor(floatArrayOf(h3, 0.70f, 0.92f))
    val vividFourth = AndroidColor.HSVToColor(floatArrayOf(h4, 0.74f, 0.94f))

    // Colorway 0: Rich Primary Album Ground + Crisp Ivory Ink + Vivid Secondary/Tertiary Accents
    val bgPrimary = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.66f, 0.96f), v1.coerceIn(0.34f, 0.52f)))
    val cw0 = StudioPalette(
        paper = bgPrimary,
        ink = ivory,
        darkGround = deepObsidian,
        panelBorder = stBlendArgb(bgPrimary, ivory, 0.35f),
        accent1 = vividSecondary,
        accent2 = vividFourth,
        accent3 = vividTertiary,
        accent4 = vividPrimary,
        softTint1 = stBlendArgb(bgPrimary, ivory, 0.24f),
        softTint2 = stBlendArgb(bgPrimary, vividSecondary, 0.36f),
        gradA1 = vividSecondary,
        gradA2 = vividFourth,
        gradB1 = vividTertiary,
        gradB2 = ivory,
        gradC1 = vividSecondary,
        gradC2 = vividTertiary,
    )

    // Colorway 1: Deep Album-Tinted Obsidian + Crisp Ivory Ink + Blazing Primary/Secondary Accents
    val cw1 = StudioPalette(
        paper = deepObsidian,
        ink = ivory,
        darkGround = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.42f, 0.70f), 0.16f)),
        panelBorder = stBlendArgb(deepObsidian, ivory, 0.28f),
        accent1 = vividPrimary,
        accent2 = vividSecondary,
        accent3 = vividTertiary,
        accent4 = vividFourth,
        softTint1 = stBlendArgb(deepObsidian, vividPrimary, 0.34f),
        softTint2 = stBlendArgb(deepObsidian, vividSecondary, 0.34f),
        gradA1 = vividPrimary,
        gradA2 = vividSecondary,
        gradB1 = vividTertiary,
        gradB2 = vividPrimary,
        gradC1 = vividSecondary,
        gradC2 = vividFourth,
    )

    // Colorway 2: Rich Secondary Album Ground + Crisp Ivory Ink + Blazing Primary Accent
    val bgSecondary = AndroidColor.HSVToColor(floatArrayOf(h2, s2.coerceIn(0.60f, 0.94f), hsv2[2].coerceIn(0.30f, 0.48f)))
    val cw2 = StudioPalette(
        paper = bgSecondary,
        ink = ivory,
        darkGround = deepObsidian,
        panelBorder = stBlendArgb(bgSecondary, ivory, 0.34f),
        accent1 = vividPrimary,
        accent2 = vividFourth,
        accent3 = vividTertiary,
        accent4 = vividSecondary,
        softTint1 = stBlendArgb(bgSecondary, ivory, 0.24f),
        softTint2 = stBlendArgb(bgSecondary, vividPrimary, 0.36f),
        gradA1 = vividPrimary,
        gradA2 = ivory,
        gradB1 = vividFourth,
        gradB2 = vividTertiary,
        gradC1 = vividPrimary,
        gradC2 = vividFourth,
    )

    // Colorway 3: Album-Tinted Editorial Light Polarity (creates crisp high-contrast polarity switches!)
    val bgLight = AndroidColor.HSVToColor(floatArrayOf(h1, (s1 * 0.26f).coerceIn(0.14f, 0.28f), 0.95f))
    val inkDark = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.60f, 0.92f), 0.19f))
    val accDark1 = AndroidColor.HSVToColor(floatArrayOf(h1, s1.coerceIn(0.72f, 0.96f), 0.56f))
    val accDark2 = AndroidColor.HSVToColor(floatArrayOf(h2, s2.coerceIn(0.70f, 0.96f), 0.54f))
    val cw3 = StudioPalette(
        paper = bgLight,
        ink = inkDark,
        darkGround = deepObsidian,
        panelBorder = stBlendArgb(bgLight, inkDark, 0.22f),
        accent1 = accDark1,
        accent2 = accDark2,
        accent3 = AndroidColor.HSVToColor(floatArrayOf(h3, 0.62f, 0.58f)),
        accent4 = AndroidColor.HSVToColor(floatArrayOf(h4, 0.70f, 0.58f)),
        softTint1 = stBlendArgb(bgLight, accDark1, 0.25f),
        softTint2 = stBlendArgb(bgLight, accDark2, 0.25f),
        gradA1 = accDark1,
        gradA2 = accDark2,
        gradB1 = vividTertiary,
        gradB2 = accDark1,
        gradC1 = accDark2,
        gradC2 = vividFourth,
    )

    // Colorway 4: Deep Album Obsidian Stage + Crisp Ivory Light-Ink + Blazing Accents (for tNight & tTelescopic)
    val cw4 = StudioPalette(
        paper = ivory,
        ink = deepObsidian,
        darkGround = deepObsidian,
        panelBorder = stBlendArgb(deepObsidian, ivory, 0.30f),
        accent1 = vividPrimary,
        accent2 = vividSecondary,
        accent3 = vividTertiary,
        accent4 = vividFourth,
        softTint1 = stBlendArgb(deepObsidian, vividPrimary, 0.35f),
        softTint2 = stBlendArgb(deepObsidian, vividSecondary, 0.35f),
        gradA1 = vividPrimary,
        gradA2 = vividSecondary,
        gradB1 = vividTertiary,
        gradB2 = vividPrimary,
        gradC1 = vividSecondary,
        gradC2 = vividFourth,
    )

    return listOf(cw0, cw1, cw2, cw3, cw4)
}

// -----------------------------------------------------------------------------
// Font Roles (Isolated Layout 4 Typefaces)
// -----------------------------------------------------------------------------
private enum class StudioFontRole {
    SANS, SANS_ITALIC, SERIF, SERIF_ITALIC, COND, COND_ITALIC
}

private data class StudioFonts(
    val sans: Typeface,
    val sansItalic: Typeface,
    val serif: Typeface,
    val serifItalic: Typeface,
    val cond: Typeface,
    val condItalic: Typeface,
) {
    fun resolve(role: StudioFontRole, isLatin: Boolean): Typeface {
        if (!isLatin) return Typeface.DEFAULT_BOLD
        return when (role) {
            StudioFontRole.SANS -> sans
            StudioFontRole.SANS_ITALIC -> sansItalic
            StudioFontRole.SERIF -> serif
            StudioFontRole.SERIF_ITALIC -> serifItalic
            StudioFontRole.COND -> cond
            StudioFontRole.COND_ITALIC -> condItalic
        }
    }

    fun extraSkew(role: StudioFontRole, isLatin: Boolean): Float {
        if (!isLatin) return 0f
        return if (role == StudioFontRole.COND_ITALIC) -0.17f else 0f
    }
}

// -----------------------------------------------------------------------------
// Scene Model: Precomputed Items, Shots & Camera
// -----------------------------------------------------------------------------
private enum class StudioTextStyle { SOLID, OUTLINE }
private enum class StudioRevealMode { RISE, SLIDE, POP }

private data class StudioBox(val l: Float, val t: Float, val r: Float, val b: Float)

private data class StudioShot(
    val at: Float,
    val box: StudioBox,
    val rotRad: Float = 0f,
    val fill: Float = 0.74f,
)

private sealed class StudioItem(val at: Float)

private class StudioTextItem(
    at: Float,
    val text: String,
    var x: Float,
    var y: Float,
    val size: Float,
    val font: StudioFontRole = StudioFontRole.SANS,
    val style: StudioTextStyle = StudioTextStyle.SOLID,
    val mode: StudioRevealMode = StudioRevealMode.RISE,
    val color: Int,
    val faceColor: Int? = null,
    val box2Color: Int? = null,
    val gradShader: Shader? = null,
    val rotRad: Float = 0f,
    val sx: Float = 1f,
    val skew: Float = 0f,
    val lsPx: Float = 0f,
    val strokeW: Float = 0f,
    val w: Float,
    val h: Float,
    var box: StudioBox,
    val isLatin: Boolean,
    val charAdvances: FloatArray, // Precomputed cumulative widths for 0-alloc per-char reveal!
) : StudioItem(at)

private class StudioDrawItem(
    at: Float,
    val drawFn: (AndroidCanvas, StudioPainter, Float, Float) -> Unit, // (canvas, painter, u, speedScale)
) : StudioItem(at)

private class StudioScene(
    val bgColor: Int,
    val items: MutableList<StudioItem>,
    val shots: MutableList<StudioShot>,
)

private data class StudioLineEntry(
    val startMs: Float,
    val durMs: Float,
    val gapToNextMs: Float,
    val dirX: Float,
    val dirY: Float,
    val scene: StudioScene,
)

// -----------------------------------------------------------------------------
// Pre-Allocated Painter (Zero Per-Frame Paint / Path / RectF Allocations)
// -----------------------------------------------------------------------------
private class StudioPainter {
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
        strokeCap = Paint.Cap.ROUND
    }
    val textFillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.LEFT
    }
    val textStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.LEFT
    }
    val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        style = Paint.Style.FILL
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.14f
    }
    val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val path = Path()
    val rectF = RectF()

    var lastVigW = -1f
    var lastVigH = -1f

    // Seekbar discontinuity guard state
    var lastRenderedMs = -1f
    var seekSettleUntilNs = 0L

    fun ensureVignette(w: Float, h: Float) {
        if (abs(w - lastVigW) > 1f || abs(h - lastVigH) > 1f) {
            lastVigW = w
            lastVigH = h
            val r = hypot(w * 0.5f, h * 0.5f).coerceAtLeast(10f)
            vigPaint.shader = RadialGradient(
                w * 0.5f,
                h * 0.5f,
                r * 1.15f,
                intArrayOf(0x00000000, 0x00000000, 0x36000000),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Scene Builder Helpers
// -----------------------------------------------------------------------------
private fun stChunks(words: List<String>, maxK: Int): List<String> {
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

private fun stTimes(n: Int, durMs: Float): FloatArray {
    if (n <= 0) return FloatArray(0)
    val step = min(620f, (durMs * 0.68f) / max(1, n))
    return FloatArray(n) { i -> i * step }
}

private fun stMeasureWidth(
    paint: Paint,
    fonts: StudioFonts,
    text: String,
    role: StudioFontRole,
    size: Float,
    lsPx: Float,
): Float {
    val latin = stIsPureLatin(text)
    paint.typeface = fonts.resolve(role, latin)
    paint.textSize = size
    paint.letterSpacing = if (size > 0.5f && lsPx != 0f) lsPx / size else 0f
    paint.textSkewX = fonts.extraSkew(role, latin)
    return paint.measureText(text).coerceAtLeast(1f)
}

private class StudioSceneBuilder(
    val bgColor: Int,
    val pal: StudioPalette,
    val fonts: StudioFonts,
    val measPaint: Paint,
) {
    val items = mutableListOf<StudioItem>()
    val shots = mutableListOf<StudioShot>()

    fun text(
        t: String,
        px: Float,
        py: Float,
        size: Float,
        at: Float = 0f,
        font: StudioFontRole = StudioFontRole.SANS,
        style: StudioTextStyle = StudioTextStyle.SOLID,
        mode: StudioRevealMode = StudioRevealMode.RISE,
        color: Int = pal.ink,
        faceColor: Int? = pal.paper,
        box2Color: Int? = null,
        gradColors: Pair<Int, Int>? = null,
        rotRad: Float = 0f,
        sx: Float = 1f,
        skew: Float = 0f,
        lsPx: Float = 0f,
        maxW: Float = 0f,
        strokeW: Float = 0f,
    ): StudioTextItem {
        val rawW = stMeasureWidth(measPaint, fonts, t, font, size, lsPx)
        val finalSize = if (maxW > 0f && rawW > maxW) {
            (size * (maxW / rawW)).coerceAtLeast(18f)
        } else {
            size
        }
        val unscaledW = stMeasureWidth(measPaint, fonts, t, font, finalSize, lsPx)
        val w = unscaledW * sx
        val h = finalSize
        val latin = stIsPureLatin(t)

        // Precompute cumulative character advances once at scene build time
        val advances = if (latin && t.isNotEmpty()) {
            FloatArray(t.length) { i ->
                stMeasureWidth(measPaint, fonts, t.substring(0, i + 1), font, finalSize, lsPx)
            }
        } else {
            floatArrayOf(unscaledW)
        }

        val c = abs(cos(rotRad))
        val s = abs(sin(rotRad))
        val bw = w * c + h * s
        val bh = w * s + h * c
        val mx = cos(rotRad) * w * 0.5f
        val my = sin(rotRad) * w * 0.5f
        val box = StudioBox(px + mx - bw * 0.5f, py + my - bh * 0.5f, px + mx + bw * 0.5f, py + my + bh * 0.5f)

        val it = StudioTextItem(
            at = at,
            text = t,
            x = px,
            y = py,
            size = finalSize,
            font = font,
            style = style,
            mode = mode,
            color = color,
            faceColor = faceColor,
            box2Color = box2Color,
            gradShader = gradColors?.let { (c1, c2) ->
                LinearGradient(0f, -finalSize * 0.5f, w.coerceAtLeast(10f), finalSize * 0.5f, c1, c2, Shader.TileMode.CLAMP)
            },
            rotRad = rotRad,
            sx = sx,
            skew = skew,
            lsPx = lsPx,
            strokeW = strokeW,
            w = w,
            h = h,
            box = box,
            isLatin = latin,
            charAdvances = advances,
        )
        items.add(it)
        return it
    }

    fun draw(at: Float = 0f, fn: (AndroidCanvas, StudioPainter, Float, Float) -> Unit) {
        items.add(StudioDrawItem(at, fn))
    }

    fun drawFirst(at: Float = 0f, fn: (AndroidCanvas, StudioPainter, Float, Float) -> Unit) {
        items.add(0, StudioDrawItem(at, fn))
    }

    fun shot(at: Float, boxes: List<StudioBox>, rotRad: Float = 0f, fill: Float = 0.74f) {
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
        shots.add(StudioShot(at = at, box = StudioBox(l, t, r, b), rotRad = rotRad, fill = fill))
    }

    fun build(): StudioScene {
        shots.sortBy { it.at }
        if (shots.isEmpty()) {
            shots.add(StudioShot(0f, StudioBox(0f, -200f, 900f, 300f), 0f, 0.78f))
        }
        return StudioScene(bgColor, items, shots)
    }
}

// -----------------------------------------------------------------------------
// Vector Primitive Helpers (Zero Allocations)
// -----------------------------------------------------------------------------
private fun stDrawPoly(
    nc: AndroidCanvas,
    p: StudioPainter,
    px: Float,
    py: Float,
    r: Float,
    n: Int,
    rotRad: Float,
    fillColor: Int?,
    strokeColor: Int? = null,
    inner: Float = 1f,
    lw: Float = 3f,
    alphaMul: Float = 1f,
) {
    if (r <= 0.5f || n < 3) return
    val path = p.path
    path.reset()
    val m = if (inner == 1f) n else n * 2
    for (i in 0 until m) {
        val a = rotRad + i * (2.0 * PI / m).toFloat()
        val q = if (inner != 1f && i % 2 == 1) {
            r * inner * (1f + 0.12f * sin(i * 7f))
        } else {
            r * (if (inner != 1f) 1f + 0.18f * sin(i * 13f) else 1f)
        }
        val vx = px + cos(a) * q
        val vy = py + sin(a) * q
        if (i == 0) path.moveTo(vx, vy) else path.lineTo(vx, vy)
    }
    path.close()
    if (fillColor != null) {
        p.fillPaint.shader = null
        p.fillPaint.color = stWithAlpha(fillColor, alphaMul)
        nc.drawPath(path, p.fillPaint)
    }
    if (strokeColor != null) {
        p.strokePaint.pathEffect = null
        p.strokePaint.shader = null
        p.strokePaint.color = stWithAlpha(strokeColor, alphaMul)
        p.strokePaint.strokeWidth = lw
        p.strokePaint.strokeJoin = Paint.Join.MITER
        nc.drawPath(path, p.strokePaint)
    }
}

private fun stDrawRect(
    nc: AndroidCanvas,
    p: StudioPainter,
    px: Float,
    py: Float,
    w: Float,
    h: Float,
    fillColor: Int?,
    rotRad: Float = 0f,
    strokeColor: Int? = null,
    lw: Float = 3f,
    alphaMul: Float = 1f,
    fillShader: Shader? = null,
) {
    if (w <= 0.5f || h <= 0.5f) return
    nc.save()
    nc.translate(px + w * 0.5f, py + h * 0.5f)
    if (rotRad != 0f) nc.rotate(rotRad * 180f / PI.toFloat())
    val hw = w * 0.5f
    val hh = h * 0.5f
    if (fillShader != null) {
        p.fillPaint.shader = fillShader
        p.fillPaint.color = stWithAlpha(AndroidColor.WHITE, alphaMul)
        nc.drawRect(-hw, -hh, hw, hh, p.fillPaint)
        p.fillPaint.shader = null
    } else if (fillColor != null) {
        p.fillPaint.shader = null
        p.fillPaint.color = stWithAlpha(fillColor, alphaMul)
        nc.drawRect(-hw, -hh, hw, hh, p.fillPaint)
    }
    if (strokeColor != null) {
        p.strokePaint.pathEffect = null
        p.strokePaint.shader = null
        p.strokePaint.color = stWithAlpha(strokeColor, alphaMul)
        p.strokePaint.strokeWidth = lw
        p.strokePaint.strokeJoin = Paint.Join.MITER
        nc.drawRect(-hw, -hh, hw, hh, p.strokePaint)
    }
    nc.restore()
}

// =============================================================================
// 10 HIGH-CRAFT MOTION-GRAPHICS TEMPLATES
// (6 faithful lyric-flow.html + 4 new Swiss/After-Effects templates)
// =============================================================================

// --- 1. tShard (faithful port) ---
private fun buildTemplateShard(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val c = stChunks(words, 5)
    val t = stTimes(c.size, d)

    val a = sb.text(
        c[0], 0f, 0f, size = 250f, at = t[0],
        style = StudioTextStyle.OUTLINE, mode = StudioRevealMode.POP,
        color = pal.ink, faceColor = pal.paper, maxW = 900f, lsPx = -6f,
    )
    val pr = max(170f, a.w * 0.34f)
    sb.drawFirst(0f) { nc, p, u, sc ->
        val k = stBack(stProg(u, 0f, 620f * sc))
        stDrawPoly(nc, p, a.w * 0.93f, -40f, pr * 1.25f * k, 5, -1.2f + u / 1900f, pal.accent1, pal.ink, 1f, 3f)
    }
    if (a.isLatin && c[0].isNotEmpty()) {
        val f = c[0].substring(0, 1).uppercase()
        val fShiftX = stMeasureWidth(mp, fonts, f, StudioFontRole.SANS, a.size, 0f) * 0.62f
        sb.draw(t[0]) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, t[0] + 120f * sc, 500f * sc))
            if (k > 0.01f) {
                nc.save()
                p.textFillPaint.shader = null
                p.textFillPaint.typeface = fonts.resolve(StudioFontRole.SERIF_ITALIC, true)
                p.textFillPaint.textSize = a.size * 1.3f
                p.textFillPaint.textSkewX = 0f
                p.textFillPaint.letterSpacing = 0f
                p.textFillPaint.color = stWithAlpha(pal.accent2, k)
                val tw = p.textFillPaint.measureText(f)
                val baseY = (1f - k) * -160f + a.size * 0.42f
                nc.drawText(f, fShiftX - tw * 0.5f, baseY, p.textFillPaint)
                nc.restore()
            }
        }
    }

    val boxes = mutableListOf(a.box)
    sb.shot(0f, boxes.toList(), -0.03f, 0.52f)

    if (c.size > 1) {
        val b = sb.text(c[1], 25f, a.size * 0.72f, size = 165f, at = t[1], maxW = 760f, lsPx = -4f)
        boxes.add(b.box)
        sb.draw(t[1]) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, t[1] + 200f * sc, 500f * sc))
            stDrawRect(nc, p, 40f, a.size * 0.72f + 98f, b.w * 0.62f * k, 9f, pal.ink)
        }
        sb.shot(t[1], boxes.toList(), 0.012f, 0.74f)
    }

    var y = a.size * 0.72f + 200f
    if (c.size > 2) {
        val e = sb.text(
            c[2], min(720f, a.w * 0.8f), y - 150f, size = 150f, at = t[2],
            rotRad = (PI / 2.0).toFloat(), maxW = 520f, mode = StudioRevealMode.SLIDE,
        )
        boxes.add(e.box)
        sb.shot(t[2], listOf(e.box, boxes.getOrElse(1) { a.box }), 0.05f, 0.66f)
        y = max(y, e.box.b - 120f)
    }
    if (c.size > 3) {
        val g = sb.text(
            c[3], -30f, y + 130f, size = 330f, at = t[3],
            style = StudioTextStyle.OUTLINE, mode = StudioRevealMode.POP,
            color = pal.ink, faceColor = pal.paper, maxW = 640f,
        )
        boxes.add(g.box)
        sb.draw(t[3]) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, t[3] + 150f * sc, 520f * sc))
            stDrawRect(nc, p, g.w - 90f, y + 170f, 300f * k, 130f, pal.accent1, 0f, pal.ink, 3f)
        }
        sb.shot(t[3], listOf(g.box, StudioBox(g.w, y, g.w + 260f, y + 320f)), -0.035f, 0.70f)
    }
    if (c.size > 4) {
        val x4 = max(560f, if (boxes.size > 2) boxes[2].r + 110f else 560f)
        val h = sb.text(
            c[4], x4, y + 60f, size = 400f, at = t[4],
            rotRad = -0.09f, maxW = 1100f, lsPx = -12f, mode = StudioRevealMode.POP,
        )
        boxes.add(h.box)
        sb.shot(t[4], listOf(h.box), 0.085f, 0.78f)
    }
    sb.shot(d * 0.82f, boxes.toList(), -0.02f, 0.82f)
    return sb.build()
}

// --- 2. tCollage (faithful port) ---
private fun buildTemplateCollage(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val c = stChunks(words, 5)
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    fun addPanel(at: Float, px: Float, py: Float, pw: Float, ph: Float, fromY: Float = 0f) {
        sb.draw(at) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, at, 560f * sc))
            stDrawRect(
                nc, p,
                px + (1f - k) * 500f,
                py + (1f - k) * fromY,
                pw, ph,
                pal.ink,
                (1f - k) * 0.12f,
                pal.panelBorder,
                9f,
            )
        }
    }

    val a = sb.text(
        c[0], 0f, 190f, size = 470f, at = t[0],
        font = StudioFontRole.SERIF, style = StudioTextStyle.OUTLINE,
        mode = StudioRevealMode.SLIDE, maxW = 520f,
    )
    all.add(a.box)
    var px = max(a.w + 30f, 150f)
    sb.shot(0f, listOf(a.box), 0f, 0.62f)

    if (c.size > 1) {
        val b = sb.text(
            c[1], px + 85f, -20f, size = 190f, at = t[1],
            rotRad = (PI / 2.0).toFloat(), style = StudioTextStyle.OUTLINE,
            maxW = 440f, lsPx = -6f,
        )
        all.add(b.box)
        px += 205f
        sb.shot(t[1], all.toList(), 0f, 0.74f)
    }

    val c2 = c.getOrElse(2) { "" }
    val pw = max(520f, if (c2.isNotEmpty()) stMeasureWidth(mp, fonts, c2, StudioFontRole.SERIF, 220f, 0f) + 150f else 520f)
    val p2 = min(820f, pw)
    val at2 = t.getOrElse(2) { 300f }

    sb.draw(at2) { nc, p, u, sc ->
        val k = stBack(stProg(u, at2, 600f * sc))
        p.fillPaint.shader = null
        p.fillPaint.color = pal.accent1
        nc.drawCircle(px + p2 + 90f, 230f, 330f * k, p.fillPaint)
    }

    if (c.size > 2) {
        val panelX = px
        addPanel(t[2], panelX, -40f, p2, 420f)
        sb.draw(t[2]) { nc, p, u, sc ->
            nc.save()
            nc.clipRect(panelX + 10f, -30f, panelX + p2 - 10f, 370f)
            val k = stBack(stProg(u, t[2], 700f * sc))
            stDrawPoly(nc, p, panelX + p2 * 0.36f, 170f, 270f * k, 13, u / 2600f, null, pal.paper, 0.38f, 3f)
            nc.restore()
        }
        val tw2 = min(p2 - 90f, stMeasureWidth(mp, fonts, c2, StudioFontRole.SERIF, 230f, 0f))
        sb.text(
            c2, panelX + (p2 - tw2) * 0.5f, 175f, size = 230f, at = t[2] + 90f,
            font = StudioFontRole.SERIF, color = pal.paper, maxW = p2 - 90f, mode = StudioRevealMode.POP,
        )
        all.add(StudioBox(panelX, -40f, panelX + p2, 380f))
        sb.shot(t[2], all.toList(), 0f, 0.80f)
    }

    if (c.size > 3) {
        val totalW = px + p2
        addPanel(t[3], 0f, 420f, totalW, 400f, 500f)
        sb.draw(t[3]) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, t[3] + 100f * sc, 500f * sc))
            val m = totalW * 0.5f
            if (k > 0.01f) {
                p.path.reset()
                p.path.moveTo(m - 200f, 820f)
                p.path.lineTo(m - 30f, 470f)
                p.path.lineTo(m + 90f, 820f)
                p.path.close()
                p.fillPaint.shader = null
                p.fillPaint.color = stWithAlpha(pal.paper, k)
                nc.drawPath(p.path, p.fillPaint)
                val sk = stBack(stProg(u, t[3] + 250f * sc, 500f * sc))
                stDrawPoly(nc, p, m - 330f, 610f, 70f * sk, 4, u / 600f, null, pal.accent2, 0.22f, 3.5f, k)
            }
        }
        val g = sb.text(
            c[3], 0f, 620f, size = 300f, at = t[3] + 130f,
            font = StudioFontRole.SANS_ITALIC, style = StudioTextStyle.OUTLINE,
            faceColor = pal.ink, color = pal.paper, maxW = max(240f, totalW - 200f), mode = StudioRevealMode.SLIDE,
        )
        g.x = (totalW - g.w) * 0.5f
        g.box = StudioBox(g.x, g.y - g.h * 0.5f, g.x + g.w, g.y + g.h * 0.5f)
        val b3 = StudioBox(0f, 420f, totalW, 820f)
        all.add(b3)
        sb.shot(t[3], listOf(b3), 0f, 0.66f)
    }

    if (c.size > 4) {
        val h = sb.text(
            c[4], px + p2 + 50f, 620f, size = 430f, at = t[4],
            font = StudioFontRole.COND_ITALIC, style = StudioTextStyle.OUTLINE,
            maxW = 700f, sx = 0.72f, skew = -0.10f, strokeW = 6f, mode = StudioRevealMode.SLIDE,
        )
        all.add(h.box)
        sb.shot(t[4], listOf(h.box, StudioBox(px, 200f, px + p2, 800f)), 0f, 0.72f)
    }

    sb.shot(d * 0.78f, all.toList(), -0.015f, 0.86f)
    return sb.build()
}

// --- 3. tRiver (faithful port) ---
private fun buildTemplateRiver(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val c = stChunks(words, 5)
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    val firstLatin = stIsPureLatin(c[0])
    val f0 = if (firstLatin && c[0].isNotEmpty()) c[0].substring(0, 1).uppercase() else c[0]
    val rest = if (firstLatin && c[0].length > 1) c[0].substring(1) else ""
    val fw = stMeasureWidth(mp, fonts, f0, StudioFontRole.SANS, 520f, 0f)

    sb.draw(0f) { nc, p, u, sc ->
        val k = stSoftEase(stProg(u, 150f * sc, 600f * sc))
        stDrawRect(nc, p, -90f, 200f, (fw + 420f) * k, 230f, pal.accent2, 0.008f)
    }

    val a = sb.text(f0, 0f, 0f, size = 520f, at = t[0], mode = StudioRevealMode.POP, maxW = 700f)
    all.add(a.box)

    sb.draw(t[0] + 100f) { nc, p, u, sc ->
        val k = stBack(stProg(u, t[0] + 100f * sc, 550f * sc))
        if (k > 0.01f) {
            nc.save()
            nc.translate(a.w * 0.52f, 30f)
            nc.rotate((-0.05f + sin(u / 900f) * 0.015f) * 180f / PI.toFloat())
            nc.scale(1f, k)
            stDrawRect(nc, p, -34f, -370f, 68f, 740f, pal.paper, 0f, pal.ink, 5f)
            nc.restore()
        }
    }

    var px = a.w + 25f
    var py = -90f
    if (rest.isNotEmpty()) {
        val r = sb.text(rest, px, py, size = 215f, at = t[0] + 160f, lsPx = -5f, maxW = 700f)
        all.add(r.box)
    }
    sb.shot(0f, all.toList(), -0.02f, 0.62f)

    if (c.size > 1) {
        val b = sb.text(
            c[1],
            if (rest.isNotEmpty()) px - 15f else px,
            if (rest.isNotEmpty()) py + 180f else 0f,
            size = 215f, at = t[1], lsPx = -5f, maxW = 700f,
        )
        all.add(b.box)
        px = b.box.r
        py = b.y
        sb.shot(t[1], all.toList(), 0.01f, 0.68f)
    } else {
        px = all.last().r
    }

    val cur2 = px - 40f
    var cur = cur2
    data class RiverSlot(val text: String?, val dy: Float, val sz: Float, val outline: Boolean)
    val slots = listOf(
        RiverSlot(c.getOrNull(2), 190f, 230f, true),
        RiverSlot(c.getOrNull(3), 30f, 360f, false),
        RiverSlot(c.getOrNull(4), 230f, 215f, true),
    )
    slots.forEachIndexed { idx, slot ->
        val txt = slot.text ?: return@forEachIndexed
        val at = t[idx + 2]
        if (idx == 0) {
            sb.draw(at) { nc, p, u, sc ->
                val k = stSoftEase(stProg(u, at, 600f * sc))
                stDrawRect(nc, p, cur2 + 130f, -20f, 760f * k, 300f, pal.accent3, 0.02f)
            }
        }
        val ex = if (idx == 2) cur + 40f else cur + (if (idx > 0) -170f else 0f)
        val e = sb.text(
            txt, ex, py + slot.dy, size = slot.sz, at = at,
            style = if (slot.outline) StudioTextStyle.OUTLINE else StudioTextStyle.SOLID,
            maxW = 720f, lsPx = -4f,
            mode = if (slot.outline) StudioRevealMode.SLIDE else StudioRevealMode.RISE,
        )
        cur = max(cur, e.box.r)
        all.add(e.box)
        sb.shot(
            at,
            listOf(e.box, StudioBox(e.box.l - 420f, e.box.t - 170f, e.box.l, e.box.b)),
            if (idx % 2 == 1) 0.02f else -0.015f,
            0.76f,
        )
    }

    val endX = max(cur, px + 200f)
    val ly = py + 120f
    val waveStart = t.getOrElse(1) { 300f }
    sb.draw(0f) { nc, p, u, _ ->
        val k = stCamEase(stProg(u, waveStart, max(280f, d * 0.6f)))
        if (k > 0.01f) {
            val segs = (72f * k).toInt().coerceAtLeast(1)
            p.path.reset()
            for (i in 0..segs) {
                val q = i / 72f
                val qx = stLerp(-80f, endX - 120f, q)
                val qy = stLerp(120f, ly, q) + sin(q * 8f + u / 700f) * 85f * sin(q * PI.toFloat())
                if (i == 0) p.path.moveTo(qx, qy) else p.path.lineTo(qx, qy)
            }
            p.strokePaint.pathEffect = null
            p.strokePaint.shader = null
            p.strokePaint.color = pal.ink
            p.strokePaint.strokeWidth = 17f
            p.strokePaint.strokeCap = Paint.Cap.ROUND
            nc.drawPath(p.path, p.strokePaint)
        }
    }

    val starAt = t.last() + 350f
    sb.draw(0f) { nc, p, u, sc ->
        val k = stBack(stProg(u, starAt * sc, 500f * sc))
        stDrawPoly(nc, p, endX + 80f, py + 260f, 70f * k, 5, u / 500f - 1.57f, pal.accent4, null, 0.48f)
    }

    all.add(StudioBox(endX, py + 180f, endX + 160f, py + 340f))
    sb.shot(d * 0.80f, all.toList(), -0.03f, 0.86f)
    return sb.build()
}

// --- 4. tDrop (faithful port) ---
private fun buildTemplateDrop(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val c = stChunks(words, min(5, words.size))
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    val a = sb.text(
        c[0], -40f, 0f, size = 430f, at = t[0],
        font = StudioFontRole.SANS_ITALIC, maxW = 1100f, lsPx = -14f, mode = StudioRevealMode.POP,
    )
    all.add(a.box)
    sb.shot(0f, listOf(a.box), -0.03f, 0.68f)

    var y = a.size * 0.48f
    val rows = c.drop(1)
    rows.forEachIndexed { idx, txt ->
        val isLast = idx == rows.lastIndex && rows.size > 1
        val sz = if (isLast) 200f else 250f
        val at = t[idx + 1]
        val latin = stIsPureLatin(txt)
        val firstCh = if (latin && txt.isNotEmpty()) txt.substring(0, 1) else ""
        y += sz * 0.55f
        val yy = y
        val xx = if (isLast) 330f else 20f

        val e = if (isLast) {
            val item = sb.text(
                txt, xx, yy + 10f, size = sz, at = at,
                color = pal.paper, box2Color = pal.ink, maxW = 800f, lsPx = -3f,
            )
            sb.draw(at) { nc, p, u, sc ->
                val k = stSoftEase(stProg(u, at + 420f * sc, 380f * sc))
                if (k > 0.01f) {
                    p.strokePaint.pathEffect = null
                    p.strokePaint.shader = null
                    p.strokePaint.color = pal.accent2
                    p.strokePaint.strokeWidth = 7f
                    nc.drawLine(
                        item.x + item.w * 0.62f,
                        yy - sz * 0.22f,
                        item.x + item.w * 0.62f + item.w * 0.42f * k,
                        yy - sz * 0.22f - item.w * 0.14f * k,
                        p.strokePaint,
                    )
                }
            }
            item
        } else {
            val fw = if (firstCh.isNotEmpty()) stMeasureWidth(mp, fonts, firstCh, StudioFontRole.SANS, sz, -6f) else 0f
            if (latin && firstCh.isNotEmpty()) {
                sb.draw(at) { nc, p, u, sc ->
                    val k = stSoftEase(stProg(u, at, 420f * sc))
                    stDrawRect(nc, p, xx - 12f, yy - sz * 0.5f, fw + 20f, sz * k, pal.ink)
                }
            }
            val item = sb.text(txt, xx, yy, size = sz, at = at, lsPx = -6f, maxW = 900f)
            if (latin && firstCh.isNotEmpty()) {
                val actualFw = stMeasureWidth(mp, fonts, firstCh, StudioFontRole.SANS, item.size, -6f)
                sb.draw(at) { nc, p, u, sc ->
                    val k = stSoftEase(stProg(u, at + 100f * sc, 420f * sc))
                    if (k > 0.01f) {
                        nc.save()
                        nc.clipRect(xx - 12f, yy - item.size * 0.5f, xx - 12f + actualFw + 20f, yy - item.size * 0.5f + item.size * k)
                        p.textFillPaint.shader = null
                        p.textFillPaint.typeface = fonts.resolve(StudioFontRole.SANS, true)
                        p.textFillPaint.textSize = item.size
                        p.textFillPaint.textSkewX = 0f
                        p.textFillPaint.letterSpacing = -6f / item.size
                        p.textFillPaint.color = pal.paper
                        val fm = p.textFillPaint.fontMetrics
                        val baseY = yy - (fm.ascent + fm.descent) * 0.5f
                        nc.drawText(firstCh, xx, baseY, p.textFillPaint)
                        nc.restore()
                    }
                }
            }
            item
        }
        all.add(e.box)
        y += sz * 0.34f
        sb.shot(at, listOf(e.box, StudioBox(0f, yy - 420f, 900f, yy)), if (idx % 2 == 1) 0.018f else -0.012f, 0.82f)
    }

    sb.draw(0f) { nc, p, u, sc ->
        val k = stBack(stProg(u, 250f * sc, 700f * sc))
        stDrawPoly(nc, p, -90f, a.size * 0.5f, 190f * k, 4, u / 1500f, pal.softTint1, pal.ink, 0.22f, 3f)
        stDrawPoly(nc, p, max(a.w, 850f) + 40f, a.size * 0.75f, 380f * k, 11, -u / 2100f, pal.softTint2, pal.ink, 0.40f, 3f)
    }

    sb.shot(d * 0.80f, all.toList(), -0.02f, 0.84f)
    return sb.build()
}

// --- 5. tGradient (faithful port) ---
private fun buildTemplateGradient(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val splitAt = max(1, (words.size * 0.45f).roundToInt())
    val head = words.take(splitAt).joinToString(" ")
    val tail = words.drop(splitAt)
    val c = stChunks(tail, 3)
    val t = stTimes(c.size + 1, d)
    val all = mutableListOf<StudioBox>()

    val a = sb.text(head, 0f, 0f, size = 200f, at = 0f, font = StudioFontRole.SANS_ITALIC, maxW = 1500f, lsPx = -5f, mode = StudioRevealMode.SLIDE)
    all.add(a.box)
    sb.shot(0f, listOf(a.box), 0f, 0.80f)

    val big = c.firstOrNull() ?: head
    val bw = max(a.w, 1000f)
    val at1 = t.getOrElse(1) { 500f }
    val g = sb.text(
        big.uppercase(), 60f, 330f, size = 600f, at = at1,
        font = StudioFontRole.COND_ITALIC, maxW = bw, sx = 0.72f, skew = -0.14f,
        gradColors = pal.gradA1 to pal.gradA2, mode = StudioRevealMode.SLIDE,
    )
    all.add(g.box)
    sb.shot(at1, listOf(g.box, StudioBox(0f, 0f, bw, 300f)), -0.022f, 0.80f)

    // Pre-built gradient shaders for 0-alloc draw frames!
    val pillShader = LinearGradient(-900f, 0f, 900f, 0f, pal.gradB1, pal.gradB2, Shader.TileMode.CLAMP)
    val cx = bw * 0.5f
    val ellShader = LinearGradient(-120f, -100f, 420f, 300f, pal.gradC1, pal.gradC2, Shader.TileMode.CLAMP)
    val vSlabShader = LinearGradient(cx, 160f, cx, 920f, pal.gradC1, pal.accent4, Shader.TileMode.CLAMP)
    val hSlabShader = LinearGradient(cx - 260f, 0f, cx + 560f, 0f, pal.gradB1, pal.gradB2, Shader.TileMode.CLAMP)
    val sqSlabShader = LinearGradient(cx - 420f, 860f, cx + 100f, 440f, pal.gradA1, pal.accent2, Shader.TileMode.CLAMP)
    val circShader = LinearGradient(cx + 200f, 500f, cx + 650f, 900f, pal.accent1, pal.accent3, Shader.TileMode.CLAMP)

    // Sweeping diagonal pill ribbon
    sb.draw(0f) { nc, p, u, sc ->
        val k = stSoftEase(stProg(u, 120f * sc, 900f * sc))
        nc.save()
        nc.translate(bw * 0.5f, 370f)
        nc.rotate((-0.20f + sin(u / 1600f) * 0.012f) * 180f / PI.toFloat())
        p.fillPaint.shader = pillShader
        p.fillPaint.color = stWithAlpha(AndroidColor.WHITE, 0.92f)
        val rx = -1100f + (1f - k) * 1800f + u * 0.03f
        p.rectF.set(rx, -42f, rx + 2200f, 42f)
        nc.drawRoundRect(p.rectF, 42f, 42f, p.fillPaint)
        p.fillPaint.shader = null
        nc.restore()
    }

    val at2 = max(t.getOrElse(2) { 0f }, d * 0.48f)
    sb.draw(max(0f, at2 - 150f)) { nc, p, u, sc ->
        val k = stBack(stProg(u, (at2 - 150f).coerceAtLeast(0f), 600f * sc))
        val j = stSoftEase(stProg(u, at2, 600f * sc))
        val ck = stBack(stProg(u, at2 + 380f * sc, 600f * sc))
        nc.save()
        // Organic rotating ellipse
        if (k > 0.01f) {
            nc.save()
            nc.translate(80f, 520f)
            nc.rotate((u / 2400f) * 180f / PI.toFloat())
            p.fillPaint.shader = ellShader
            p.fillPaint.color = AndroidColor.WHITE
            p.rectF.set(-330f * k, -250f * k, 330f * k, 250f * k)
            nc.drawOval(p.rectF, p.fillPaint)
            p.fillPaint.shader = null
            nc.restore()
        }
        // Geometric gradient slabs
        stDrawRect(nc, p, cx + 170f, 160f, 180f, 760f * j, null, 0.02f, fillShader = vSlabShader)
        stDrawRect(nc, p, cx - 260f, 230f, 820f * j, 330f, null, -0.015f, fillShader = hSlabShader)
        stDrawRect(nc, p, cx - 420f, 440f, 520f, 420f * j, null, 0.012f, fillShader = sqSlabShader)
        if (ck > 0.01f) {
            p.fillPaint.shader = circShader
            p.fillPaint.color = AndroidColor.WHITE
            nc.drawCircle(cx + 430f, 820f, 210f * ck, p.fillPaint)
            p.fillPaint.shader = null
        }
        nc.restore()
    }

    val yBase = 470f
    listOf(c.getOrNull(1), c.getOrNull(2)).forEachIndexed { i, txt ->
        if (txt.isNullOrBlank()) return@forEachIndexed
        val at = t.getOrElse(i + 2) { d * 0.55f } + i * 80f
        val sz = if (i == 1) 230f else 200f
        val up = txt.uppercase()
        val tw = min(720f, stMeasureWidth(mp, fonts, up, StudioFontRole.SANS, sz, -5f))
        val e = sb.text(
            up, cx - tw * 0.5f + (if (i == 1) 60f else -40f), yBase + i * 270f,
            size = sz, at = at,
            box2Color = if (i == 1) pal.softTint1 else pal.softTint2,
            color = if (i == 1) pal.accent1 else pal.ink,
            maxW = 720f, lsPx = -5f, rotRad = if (i == 1) -0.025f else 0.012f,
        )
        all.add(e.box)
        sb.shot(at, listOf(StudioBox(cx - 520f, yBase - 200f, cx + 520f, yBase + i * 270f + 200f)), if (i == 1) -0.02f else 0.018f, 0.80f)
    }

    sb.shot(d * 0.80f, listOf(StudioBox(-60f, -130f, bw + 80f, 940f)), 0.025f, 0.92f)
    return sb.build()
}

// --- 6. tNight (faithful port) ---
private fun buildTemplateNight(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.darkGround, pal, fonts, mp)
    val c = stChunks(words, 4)
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    val key = words.maxByOrNull { it.length } ?: c[0]
    val lc = stIsPureLatin(key) && key.isNotEmpty()
    val leftG = if (lc) key.first().lowercase() else "\u201C"
    val rightG = if (lc) key.last().lowercase() else "\u201D"

    sb.draw(0f) { nc, p, u, sc ->
        val k = stBack(stProg(u, 0f, 800f * sc))
        stDrawPoly(nc, p, 120f, 470f, 430f * k, 13, u / 3200f, null, stWithAlpha(pal.accent1, 0.72f), 0.36f, 4f)
    }

    // Monumental 1350px bookend letters gliding in from opposite sides
    val bookends = listOf(Triple(leftG, -200f, 1f), Triple(rightG, 1340f, -1f))
    bookends.forEachIndexed { idx, (glyph, bx, dir) ->
        sb.draw(0f) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, idx * 90f * sc, 800f * sc))
            nc.save()
            nc.translate(bx - dir * (1f - k) * 700f, 360f + sin(u / 800f + idx) * 14f)
            nc.rotate((0.09f + sin(u / 1300f + idx * 2f) * 0.02f) * 180f / PI.toFloat())
            p.textFillPaint.shader = null
            p.textFillPaint.typeface = fonts.resolve(StudioFontRole.COND_ITALIC, true)
            p.textFillPaint.textSize = 1350f
            p.textFillPaint.textSkewX = fonts.extraSkew(StudioFontRole.COND_ITALIC, true)
            p.textFillPaint.letterSpacing = 0f
            p.textFillPaint.color = stWithAlpha(pal.paper, 0.92f)
            val tw = p.textFillPaint.measureText(glyph)
            val fm = p.textFillPaint.fontMetrics
            val baseY = -60f - (fm.ascent + fm.descent) * 0.5f
            nc.drawText(glyph, -tw * 0.5f, baseY, p.textFillPaint)
            nc.restore()
        }
    }

    c.forEachIndexed { i, txt ->
        val at = t[i] + 200f
        val y = 110f + i * 225f
        val up = txt.uppercase()
        val ls = if (i > 0) max(4f, 70f - up.length * 4f) else 0f
        val e = sb.text(
            up, 0f, y, size = if (i > 0) 200f else 215f, at = at,
            font = StudioFontRole.COND, color = if (i == 0) pal.accent2 else pal.paper,
            lsPx = ls, maxW = 820f, rotRad = 0.09f, mode = StudioRevealMode.SLIDE,
        )
        e.x = 560f - e.w * 0.5f - i * 35f
        e.y = y - e.w * 0.045f
        val bx = StudioBox(e.x, y - 110f, e.x + e.w, y + 110f)
        e.box = bx
        all.add(bx)
        sb.shot(at, listOf(StudioBox(e.x - 100f, y - 260f, e.x + e.w + 100f, y + 240f)), -0.06f + i * 0.025f, 0.80f)
    }

    // Animated drawn-on rectangular editorial border
    sb.draw(0f) { nc, p, u, sc ->
        val k = stSoftEase(stProg(u, 500f * sc, 900f * sc))
        if (k > 0.01f) {
            nc.save()
            nc.translate(560f, 170f)
            nc.rotate(0.05f * 180f / PI.toFloat())
            p.strokePaint.shader = null
            p.strokePaint.color = pal.paper
            p.strokePaint.strokeWidth = 3.5f
            p.strokePaint.pathEffect = if (k < 0.995f) DashPathEffect(floatArrayOf(2400f * k, 2400f), 0f) else null
            nc.drawRect(-190f, -70f, 530f, 150f, p.strokePaint)
            p.strokePaint.pathEffect = null
            nc.restore()
        }
    }

    sb.shot(0f, listOf(StudioBox(120f, -60f, 1000f, 300f)), -0.08f, 0.85f)
    sb.shot(d * 0.76f, listOf(StudioBox(-170f, -60f, 1310f, c.size * 225f + 60f)), 0.015f, 0.96f)
    return sb.build()
}

// --- 7. tStaircase (NEW — Swiss Architectural Cascade + L-Bracket Conduits) ---
private fun buildTemplateStaircase(
    words: List<String>,
    d: Float,
    lineNum: Int,
    pal: StudioPalette,
    fonts: StudioFonts,
    mp: Paint,
): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val c = stChunks(words, min(4, max(2, words.size)))
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    // Giant hollow architectural track index numeral ("01".."99") anchoring upper-left
    val numStr = ((lineNum % 99) + 1).toString().padStart(2, '0')
    sb.draw(0f) { nc, p, u, sc ->
        val k = stSoftEase(stProg(u, 0f, 650f * sc))
        if (k > 0.01f) {
            nc.save()
            nc.translate(-120f + (1f - k) * -90f, 160f)
            p.textStrokePaint.shader = null
            p.textStrokePaint.typeface = fonts.resolve(StudioFontRole.COND, true)
            p.textStrokePaint.textSize = 720f
            p.textStrokePaint.textSkewX = 0f
            p.textStrokePaint.letterSpacing = -0.04f
            p.textStrokePaint.color = stWithAlpha(pal.accent1, 0.24f * k)
            p.textStrokePaint.strokeWidth = 6f
            nc.drawText(numStr, 0f, 240f, p.textStrokePaint)
            nc.restore()
        }
    }

    var curX = 40f
    var curY = 0f
    val stepBoxes = mutableListOf<StudioBox>()
    val anchors = mutableListOf<Pair<Float, Float>>()

    c.forEachIndexed { idx, txt ->
        val at = t[idx]
        val isAccentSlab = idx % 3 == 1
        val isOutline = idx % 3 == 2
        val sz = when {
            idx == 0 -> 285f
            idx == c.lastIndex -> 310f
            else -> 225f
        }
        val role = when {
            idx == 0 -> StudioFontRole.SANS
            isAccentSlab -> StudioFontRole.COND
            else -> StudioFontRole.SANS_ITALIC
        }
        val displayTxt = if (isAccentSlab) txt.uppercase() else txt

        // Draw animated 90-degree L-bracket conduit connecting previous step to this step
        if (idx > 0) {
            val (px, py) = anchors[idx - 1]
            val tx = curX - 28f
            val ty = curY
            val elbowX = px
            val elbowY = ty
            sb.draw(at) { nc, p, u, sc ->
                val k = stSoftEase(stProg(u, at - 60f * sc, 420f * sc))
                if (k > 0.01f) {
                    val seg1 = abs(elbowY - py)
                    val seg2 = abs(tx - elbowX)
                    val totalLen = (seg1 + seg2).coerceAtLeast(1f)
                    val drawn = totalLen * k
                    p.path.reset()
                    p.path.moveTo(px, py)
                    if (drawn <= seg1) {
                        val frac = drawn / seg1.coerceAtLeast(1f)
                        p.path.lineTo(px, stLerp(py, elbowY, frac))
                    } else {
                        p.path.lineTo(elbowX, elbowY)
                        val frac = (drawn - seg1) / seg2.coerceAtLeast(1f)
                        p.path.lineTo(stLerp(elbowX, tx, frac), ty)
                    }
                    p.strokePaint.pathEffect = null
                    p.strokePaint.shader = null
                    p.strokePaint.color = pal.accent1
                    p.strokePaint.strokeWidth = 7f
                    nc.drawPath(p.path, p.strokePaint)

                    // Crisp registration diamond at the elbow
                    if (drawn >= seg1 * 0.85f) {
                        val dk = stBack(stProg(u, at + 80f * sc, 300f * sc))
                        stDrawPoly(nc, p, elbowX, elbowY, 18f * dk, 4, (PI / 4.0).toFloat(), pal.accent2, pal.ink, 1f, 3f)
                    }
                }
            }
        }

        val item = sb.text(
            displayTxt, curX, curY, size = sz, at = at,
            font = role,
            style = if (isOutline) StudioTextStyle.OUTLINE else StudioTextStyle.SOLID,
            mode = if (idx == 0) StudioRevealMode.POP else StudioRevealMode.SLIDE,
            color = if (isAccentSlab) pal.paper else pal.ink,
            faceColor = pal.paper,
            box2Color = if (isAccentSlab) pal.ink else null,
            maxW = 860f,
            lsPx = if (isAccentSlab) 4f else -8f,
        )
        stepBoxes.add(item.box)
        all.add(item.box)
        anchors.add((curX + 36f) to (curY + sz * 0.56f))

        // Camera tracks diagonally down each step with alternating subtle Swiss tilts
        val focusBoxes = if (idx == 0) listOf(item.box) else listOf(stepBoxes[idx - 1], item.box)
        sb.shot(at, focusBoxes, if (idx % 2 == 0) -0.028f else 0.026f, if (idx == 0) 0.64f else 0.76f)

        curX += max(220f, min(360f, item.w * 0.42f))
        curY += sz * 0.92f
    }

    sb.shot(d * 0.80f, all.toList(), -0.02f, 0.86f)
    return sb.build()
}

// --- 8. tSplitCurtain (NEW — Razor Split-Screen + Dual-Clip Seam Color Inversion) ---
private fun buildTemplateSplitCurtain(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val c = stChunks(words, min(4, max(2, words.size)))
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    val seamX = 520f
    // Animated dark curtain wiping in from the left up to the exact razor seam
    sb.drawFirst(0f) { nc, p, u, sc ->
        val k = stCamEase(stProg(u, 0f, 540f * sc))
        val curW = 1900f * k
        stDrawRect(nc, p, seamX - curW, -900f, curW, 2400f, pal.darkGround)
        // Razor vivid accent hairline along the exact seam
        val rk = stSoftEase(stProg(u, 140f * sc, 480f * sc))
        stDrawRect(nc, p, seamX - 4f, -700f, 8f, 2000f * rk, pal.accent1)
    }

    // Chunk 0: Monumental hero word spanning ACROSS the exact seam with dual-clip negative-space inversion!
    val heroText = c[0].uppercase()
    val heroSize = min(380f, 380f * (1020f / max(1f, stMeasureWidth(mp, fonts, heroText, StudioFontRole.SANS, 380f, -10f))))
    val heroW = stMeasureWidth(mp, fonts, heroText, StudioFontRole.SANS, heroSize, -10f)
    val heroX = seamX - heroW * 0.5f
    val heroY = 120f
    val heroBox = StudioBox(heroX, heroY - heroSize * 0.55f, heroX + heroW, heroY + heroSize * 0.55f)
    all.add(heroBox)

    sb.draw(t[0]) { nc, p, u, sc ->
        val k = stSoftEase(stProg(u, t[0], 500f * sc))
        if (k > 0.01f) {
            val latin = stIsPureLatin(heroText)
            p.textFillPaint.shader = null
            p.textFillPaint.typeface = fonts.resolve(StudioFontRole.SANS, latin)
            p.textFillPaint.textSize = heroSize
            p.textFillPaint.textSkewX = 0f
            p.textFillPaint.letterSpacing = if (latin) -10f / heroSize else 0f
            val fm = p.textFillPaint.fontMetrics
            val baseY = heroY - (fm.ascent + fm.descent) * 0.5f + (1f - k) * heroSize * 0.42f

            // Left half (on darkGround) -> crisp PAPER ink
            nc.save()
            nc.clipRect(heroX - 60f, heroY - heroSize * 0.65f, seamX, heroY + heroSize * 0.65f)
            p.textFillPaint.color = stWithAlpha(pal.paper, k)
            nc.drawText(heroText, heroX, baseY, p.textFillPaint)
            nc.restore()

            // Right half (on paper) -> crisp DARK INK
            nc.save()
            nc.clipRect(seamX, heroY - heroSize * 0.65f, heroX + heroW + 60f, heroY + heroSize * 0.65f)
            p.textFillPaint.color = stWithAlpha(pal.ink, k)
            nc.drawText(heroText, heroX, baseY, p.textFillPaint)
            nc.restore()
        }
    }
    sb.shot(0f, listOf(heroBox), -0.02f, 0.72f)

    // Chunk 1: Dark wing (left of seam) — crisp accent-tinted vertical condensed column
    if (c.size > 1) {
        val b = sb.text(
            c[1].uppercase(), seamX - 185f, -240f, size = 165f, at = t[1],
            font = StudioFontRole.COND, color = pal.accent2,
            rotRad = (PI / 2.0).toFloat(), maxW = 540f, lsPx = 6f, mode = StudioRevealMode.SLIDE,
        )
        all.add(b.box)
        sb.shot(t[1], listOf(b.box, StudioBox(seamX - 380f, -240f, seamX + 180f, 340f)), 0.032f, 0.74f)
    }

    // Chunk 2: Light wing (right of seam) — bold inverted box2 stamp
    if (c.size > 2) {
        val e = sb.text(
            c[2], seamX + 55f, 385f, size = 215f, at = t[2],
            font = StudioFontRole.SANS_ITALIC, color = pal.paper, box2Color = pal.accent1,
            maxW = 680f, lsPx = -5f, mode = StudioRevealMode.POP,
        )
        all.add(e.box)
        sb.shot(t[2], listOf(e.box, StudioBox(seamX - 160f, 120f, e.box.r + 40f, e.box.b + 40f)), -0.025f, 0.76f)
    }

    // Chunk 3: Anchored bottom across the seam in outlined serif
    if (c.size > 3) {
        val g = sb.text(
            c[3], seamX - 360f, 640f, size = 250f, at = t[3],
            font = StudioFontRole.SERIF, style = StudioTextStyle.OUTLINE,
            color = pal.accent2, faceColor = pal.darkGround,
            maxW = 920f, mode = StudioRevealMode.RISE,
        )
        all.add(g.box)
        sb.shot(t[3], listOf(g.box), 0.018f, 0.76f)
    }

    sb.shot(d * 0.80f, all.toList(), 0f, 0.86f)
    return sb.build()
}

// --- 9. tKineticStamp (NEW — Swiss Editorial Bento Grid + Drawn Cell Borders + Corner Stamp) ---
private fun buildTemplateKineticStamp(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.paper, pal, fonts, mp)
    val c = stChunks(words, min(4, max(2, words.size)))
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    val gridL = -20f
    val gridT = -60f
    val colSplit = 680f
    val gridR = 1160f
    val rowSplit = 340f
    val gridB = 740f

    // Animated Swiss grid rule lines drawing themselves cleanly on paper
    sb.drawFirst(0f) { nc, p, u, sc ->
        val k1 = stSoftEase(stProg(u, 0f, 520f * sc))
        val k2 = stSoftEase(stProg(u, 140f * sc, 520f * sc))
        p.strokePaint.pathEffect = null
        p.strokePaint.shader = null
        p.strokePaint.color = pal.ink
        p.strokePaint.strokeWidth = 5f
        // Outer perimeter rules
        nc.drawLine(gridL, gridT, stLerp(gridL, gridR, k1), gridT, p.strokePaint)
        nc.drawLine(gridL, gridT, gridL, stLerp(gridT, gridB, k1), p.strokePaint)
        nc.drawLine(gridR, gridB, stLerp(gridR, gridL, k2), gridB, p.strokePaint)
        nc.drawLine(gridR, gridB, gridR, stLerp(gridB, gridT, k2), p.strokePaint)
        // Interior crosshairs
        nc.drawLine(colSplit, gridT, colSplit, stLerp(gridT, gridB, k2), p.strokePaint)
        nc.drawLine(gridL, rowSplit, stLerp(gridL, gridR, k2), rowSplit, p.strokePaint)
    }

    // Cell 0 (Top-Left): Bold condensed italic headline
    val a = sb.text(
        c[0].uppercase(), gridL + 42f, 140f, size = 290f, at = t[0],
        font = StudioFontRole.COND_ITALIC, color = pal.ink,
        maxW = colSplit - gridL - 84f, sx = 0.84f, skew = -0.10f, mode = StudioRevealMode.RISE,
    )
    all.add(StudioBox(gridL, gridT, colSplit, rowSplit))
    sb.shot(0f, listOf(StudioBox(gridL, gridT, colSplit, rowSplit)), -0.025f, 0.72f)

    // Cell 1 (Top-Right): Solid accent1 cell fill + crisp inverted text
    if (c.size > 1) {
        sb.draw(t[1]) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, t[1], 440f * sc))
            stDrawRect(nc, p, colSplit + 4f, gridT + 4f, (gridR - colSplit - 8f) * k, rowSplit - gridT - 8f, pal.accent1)
        }
        val b = sb.text(
            c[1], colSplit + 36f, 145f, size = 195f, at = t[1] + 70f,
            font = StudioFontRole.SANS, color = pal.paper,
            maxW = gridR - colSplit - 72f, lsPx = -5f, mode = StudioRevealMode.POP,
        )
        all.add(StudioBox(colSplit, gridT, gridR, rowSplit))
        sb.shot(t[1], listOf(StudioBox(colSplit - 120f, gridT, gridR, rowSplit)), 0.03f, 0.76f)
    }

    // Cell 2 (Bottom-Left): Dark obsidian cell + outlined paper serif
    if (c.size > 2) {
        sb.draw(t[2]) { nc, p, u, sc ->
            val k = stSoftEase(stProg(u, t[2], 460f * sc))
            stDrawRect(nc, p, gridL + 4f, rowSplit + 4f, colSplit - gridL - 8f, (gridB - rowSplit - 8f) * k, pal.darkGround)
        }
        val e = sb.text(
            c[2], gridL + 42f, 540f, size = 235f, at = t[2] + 80f,
            font = StudioFontRole.SERIF, style = StudioTextStyle.OUTLINE,
            color = pal.paper, faceColor = pal.darkGround,
            maxW = colSplit - gridL - 84f, mode = StudioRevealMode.SLIDE,
        )
        all.add(StudioBox(gridL, rowSplit, colSplit, gridB))
        sb.shot(t[2], listOf(StudioBox(gridL, rowSplit - 80f, colSplit + 120f, gridB)), -0.022f, 0.76f)
    }

    // Cell 3 (Bottom-Right): Punchy angled editorial stamp slamming across the cell corner
    if (c.size > 3) {
        val g = sb.text(
            c[3].uppercase(), colSplit + 34f, 545f, size = 215f, at = t[3],
            font = StudioFontRole.SANS, color = pal.ink, box2Color = pal.accent2,
            maxW = gridR - colSplit - 40f, rotRad = -0.105f, lsPx = -4f, mode = StudioRevealMode.POP,
        )
        all.add(g.box)
        all.add(StudioBox(colSplit, rowSplit, gridR, gridB))
        sb.shot(t[3], listOf(StudioBox(colSplit - 40f, rowSplit - 40f, gridR + 60f, gridB + 40f)), 0.055f, 0.78f)
    }

    sb.shot(d * 0.80f, listOf(StudioBox(gridL - 30f, gridT - 30f, gridR + 30f, gridB + 30f)), -0.015f, 0.88f)
    return sb.build()
}

// --- 10. tTelescopic (NEW — Monumental Hollow Opener + Guillotine Negative-Space Band) ---
private fun buildTemplateTelescopic(words: List<String>, d: Float, pal: StudioPalette, fonts: StudioFonts, mp: Paint): StudioScene {
    val sb = StudioSceneBuilder(pal.darkGround, pal, fonts, mp)
    val c = stChunks(words, min(4, max(2, words.size)))
    val t = stTimes(c.size, d)
    val all = mutableListOf<StudioBox>()

    // Top & bottom architectural registration bars
    sb.drawFirst(0f) { nc, p, u, sc ->
        val k = stSoftEase(stProg(u, 0f, 540f * sc))
        stDrawRect(nc, p, -160f, -255f, 1520f * k, 14f, pal.accent1)
        stDrawRect(nc, p, -160f + (1f - k) * 1520f, 620f, 1520f * k, 14f, pal.accent1)
    }

    // Chunk 0: Monumental hollow outlined opener
    val a = sb.text(
        c[0].uppercase(), 0f, 60f, size = 430f, at = t[0],
        font = StudioFontRole.COND, style = StudioTextStyle.OUTLINE,
        color = pal.paper, faceColor = pal.darkGround,
        maxW = 1220f, strokeW = 7f, mode = StudioRevealMode.POP,
    )
    all.add(a.box)
    sb.shot(0f, listOf(a.box), -0.03f, 0.62f)

    // Chunk 1: Animated vivid guillotine band slicing right across chunk 0, revealing chunk 1 inside!
    if (c.size > 1) {
        val bandY = 18f
        val bandH = 158f
        val bandL = -120f
        val bandW = max(a.w + 260f, 1080f)
        val txt1 = c[1].uppercase()
        val sz1 = min(132f, 132f * ((bandW - 140f) / max(1f, stMeasureWidth(mp, fonts, txt1, StudioFontRole.SANS, 132f, 4f))))

        sb.draw(t[1]) { nc, p, u, sc ->
            val k = stCamEase(stProg(u, t[1], 460f * sc))
            if (k > 0.01f) {
                val curBandW = bandW * k
                nc.save()
                nc.clipRect(bandL, bandY - bandH * 0.5f, bandL + curBandW, bandY + bandH * 0.5f)
                stDrawRect(nc, p, bandL, bandY - bandH * 0.5f, curBandW, bandH, pal.accent2)

                // Negative-space inverted text revealed cleanly inside the sliding band
                val latin = stIsPureLatin(txt1)
                p.textFillPaint.shader = null
                p.textFillPaint.typeface = fonts.resolve(StudioFontRole.SANS, latin)
                p.textFillPaint.textSize = sz1
                p.textFillPaint.textSkewX = 0f
                p.textFillPaint.letterSpacing = if (latin) 4f / sz1 else 0f
                p.textFillPaint.color = pal.darkGround
                val tw = p.textFillPaint.measureText(txt1)
                val fm = p.textFillPaint.fontMetrics
                val baseY = bandY - (fm.ascent + fm.descent) * 0.5f
                nc.drawText(txt1, bandL + (bandW - tw) * 0.5f, baseY, p.textFillPaint)
                nc.restore()
            }
        }
        val b1 = StudioBox(bandL, bandY - bandH * 0.65f, bandL + bandW, bandY + bandH * 0.65f)
        all.add(b1)
        sb.shot(t[1], listOf(b1), 0.022f, 0.78f)
    }

    // Chunk 2: Clean wide-tracked italic line below
    if (c.size > 2) {
        val e = sb.text(
            c[2], 30f, 365f, size = 185f, at = t[2],
            font = StudioFontRole.SANS_ITALIC, color = pal.paper,
            maxW = 1040f, lsPx = 2f, mode = StudioRevealMode.SLIDE,
        )
        all.add(e.box)
        sb.shot(t[2], listOf(e.box, StudioBox(-60f, 60f, max(e.box.r, 900f), e.box.b + 40f)), -0.018f, 0.78f)
    }

    // Chunk 3: Punchline slab in paper + ink with animated double underline
    if (c.size > 3) {
        val g = sb.text(
            c[3].uppercase(), 140f, 520f, size = 155f, at = t[3],
            font = StudioFontRole.COND, color = pal.darkGround, box2Color = pal.paper,
            maxW = 920f, lsPx = 6f, mode = StudioRevealMode.POP,
        )
        all.add(g.box)
        sb.shot(t[3], listOf(g.box, a.box), 0.015f, 0.84f)
    }

    sb.shot(d * 0.80f, all.toList(), 0f, 0.88f)
    return sb.build()
}

// =============================================================================
// BUILD ALL SCENES ONCE PER TRACK
// =============================================================================
private fun buildStudioTimeline(
    lyrics: LyricsResult?,
    romanizedMode: String,
    palettes: List<StudioPalette>,
    fonts: StudioFonts,
): List<StudioLineEntry> {
    val synced = lyrics?.synced ?: return emptyList()
    if (synced.isEmpty()) return emptyList()

    val measPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    val dirs = arrayOf(1f to 0f, 0f to 1f, -1f to 0f, 0f to -1f)
    val entries = ArrayList<StudioLineEntry>(synced.size)

    var templateCounter = 0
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
        // Cap effective animation duration on long instrumental gaps so the scene finishes cleanly
        // and enters the calm overview interlude instead of dragging out for 15 seconds.
        val durMs = rawGap.coerceIn(620f, 5800f)
        val gapToNextMs = (nextMs - (startMs + durMs)).coerceAtLeast(0f)

        // Rotate vibrant album-art colorways across scenes so every phrase shifts dynamically!
        val slot = templateCounter % 10
        val cwIdx = when (slot) {
            0 -> 0 // Rich primary album ground
            1 -> 3 // Album-tinted editorial light polarity
            2 -> 1 // Deep album obsidian
            3 -> 2 // Rich secondary album ground
            4 -> 3 // Split-screen: obsidian vs album-tinted light
            5 -> 0 // Rich primary album ground
            6 -> 3 // Album-tinted Swiss bento grid
            7 -> 1 // Deep obsidian for glowing gradient collage
            8 -> 4 // Deep obsidian + blazing accent guillotine slice
            else -> 4 // Deep obsidian night stage + ivory bookends
        }
        val pal = palettes[cwIdx % palettes.size]
        val scene = when (slot) {
            0 -> buildTemplateShard(words, durMs, pal, fonts, measPaint)
            1 -> buildTemplateCollage(words, durMs, pal, fonts, measPaint)
            2 -> buildTemplateStaircase(words, durMs, templateCounter, pal, fonts, measPaint)
            3 -> buildTemplateRiver(words, durMs, pal, fonts, measPaint)
            4 -> buildTemplateSplitCurtain(words, durMs, pal, fonts, measPaint)
            5 -> buildTemplateDrop(words, durMs, pal, fonts, measPaint)
            6 -> buildTemplateKineticStamp(words, durMs, pal, fonts, measPaint)
            7 -> buildTemplateGradient(words, durMs, pal, fonts, measPaint)
            8 -> buildTemplateTelescopic(words, durMs, pal, fonts, measPaint)
            else -> buildTemplateNight(words, durMs, pal, fonts, measPaint)
        }

        val (dx, dy) = dirs[templateCounter % 4]
        entries.add(StudioLineEntry(startMs, durMs, gapToNextMs, dx, dy, scene))
        templateCounter++
    }
    return entries
}

// O(log N) binary search for active lyric line
private fun findActiveStudioIndex(entries: List<StudioLineEntry>, ms: Float): Int {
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
// MULTI-SHOT DIRECTOR CAMERA (Responsive Portrait + Landscape + Fast-Rap Ready)
// =============================================================================
private data class StudioCameraState(
    val x: Float,
    val y: Float,
    val z: Float,
    val r: Float,
    val sx: Float,
    val sy: Float,
)

private fun computeShotZoom(shot: StudioShot, viewW: Float, viewH: Float): Float {
    val bw = max(1f, shot.box.r - shot.box.l)
    val bh = max(1f, shot.box.b - shot.box.t)
    // Scale relative to actual viewport dimensions (portrait & landscape safe!)
    val zX = (viewW * shot.fill) / bw
    val zY = (viewH * shot.fill) / bh
    val minUnit = min(viewW / ST_STAGE_W, viewH / ST_STAGE_H)
    return min(3.2f * minUnit, min(zX, zY)).coerceAtLeast(0.08f)
}

private fun computeStudioCamera(
    entry: StudioLineEntry,
    u: Float,
    viewW: Float,
    viewH: Float,
    skipWhip: Boolean,
): StudioCameraState {
    val shots = entry.scene.shots
    val s0 = shots[0]
    var cx = (s0.box.l + s0.box.r) * 0.5f
    var cy = (s0.box.t + s0.box.b) * 0.5f
    var lz = ln(computeShotZoom(s0, viewW, viewH))
    var cr = s0.rotRad

    // Fast-rap adaptive camera transition width & lead
    val speedScale = (entry.durMs / 2400f).coerceIn(0.38f, 1f)
    val camWidth = 620f * speedScale
    val camLead = 170f * speedScale

    for (i in 1 until shots.size) {
        val s = shots[i]
        val k = stCamEase(stProg(u, s.at - camLead, camWidth))
        if (k <= 0f) continue
        val tx = (s.box.l + s.box.r) * 0.5f
        val ty = (s.box.t + s.box.b) * 0.5f
        val tz = ln(computeShotZoom(s, viewW, viewH))
        cx = stLerp(cx, tx, k)
        cy = stLerp(cy, ty, k)
        lz = stLerp(lz, tz, k)
        cr = stLerp(cr, s.rotRad, k)
    }

    val p = stClamp01(u / entry.durMs.coerceAtLeast(1f))
    val whipInDur = min(520f, entry.durMs * 0.34f)
    val whipOutDur = min(300f, entry.durMs * 0.22f)

    val inn = if (skipWhip) 0f else (1f - stEaseOutExpo(stProg(u, 0f, whipInDur)))
    // Only whip out when the next line arrives promptly (keeps instrumental pauses calm!)
    val allowWhipOut = !skipWhip && entry.gapToNextMs < 1800f
    val outk = if (allowWhipOut) stEaseInExpo(stProg(u, entry.durMs - whipOutDur, whipOutDur)) else 0f

    val zoomPush = 0.965f + 0.085f * p
    val whipZoom = 1f + inn * 0.26f - outk * 0.18f

    return StudioCameraState(
        x = cx + sin(u / 1700f) * 7f,
        y = cy + cos(u / 2100f) * 6f,
        z = exp(lz) * zoomPush * whipZoom,
        r = cr + sin(u / 2300f) * 0.006f + (p - 0.5f) * 0.012f,
        sx = (inn * entry.dirX - outk * entry.dirX) * viewW * 1.05f,
        sy = (inn * entry.dirY - outk * entry.dirY) * viewH * 1.10f,
    )
}

private fun blendStudioCam(a: StudioCameraState, b: StudioCameraState, t: Float): StudioCameraState =
    StudioCameraState(
        x = stLerp(a.x, b.x, t),
        y = stLerp(a.y, b.y, t),
        z = stLerp(a.z, b.z, t),
        r = stLerp(a.r, b.r, t),
        sx = stLerp(a.sx, b.sx, t),
        sy = stLerp(a.sy, b.sy, t),
    )

// =============================================================================
// PER-CHARACTER KINETIC TEXT RENDERER (Zero-Alloc)
// =============================================================================
private fun drawStudioTextItem(
    nc: AndroidCanvas,
    p: StudioPainter,
    fonts: StudioFonts,
    it: StudioTextItem,
    u: Float,
    speedScale: Float,
    passAlpha: Float,
) {
    val v = u - it.at
    if (v < 0f) return

    nc.save()
    nc.translate(it.x, it.y)
    if (it.rotRad != 0f) nc.rotate(it.rotRad * 180f / PI.toFloat())
    if (it.skew != 0f) nc.skew(it.skew, 0f)
    if (it.sx != 1f) nc.scale(it.sx, 1f)

    val tf = fonts.resolve(it.font, it.isLatin)
    val lsNorm = if (it.size > 0.5f && it.lsPx != 0f) it.lsPx / it.size else 0f
    val extraSkew = fonts.extraSkew(it.font, it.isLatin)

    p.textFillPaint.typeface = tf
    p.textFillPaint.textSize = it.size
    p.textFillPaint.letterSpacing = lsNorm
    p.textFillPaint.textSkewX = extraSkew

    val fm = p.textFillPaint.fontMetrics
    val baselineOff = -(fm.ascent + fm.descent) * 0.5f

    // Expanding inverted background slab (box2)
    if (it.box2Color != null) {
        val g = stSoftEase(stProg(v, 0f, 420f * speedScale))
        val pad = it.size * 0.14f
        val fullW = (it.w / it.sx.coerceAtLeast(0.1f)) + pad * 2f
        p.fillPaint.shader = null
        p.fillPaint.color = stWithAlpha(it.box2Color, passAlpha)
        nc.drawRect(-pad, -it.size * 0.56f, -pad + fullW * g, it.size * 0.54f, p.fillPaint)
    }

    val gradShader = it.gradShader

    fun paintRun(s: String, px: Float, py: Float, charAlpha: Float) {
        val a = (charAlpha * passAlpha).coerceIn(0f, 1f)
        if (a <= 0.01f) return
        if (it.style == StudioTextStyle.OUTLINE) {
            p.textStrokePaint.typeface = tf
            p.textStrokePaint.textSize = it.size
            p.textStrokePaint.letterSpacing = lsNorm
            p.textStrokePaint.textSkewX = extraSkew
            p.textStrokePaint.strokeWidth = if (it.strokeW > 0f) it.strokeW else max(3f, it.size * 0.028f)
            p.textStrokePaint.color = stWithAlpha(it.color, a)
            nc.drawText(s, px, py + baselineOff, p.textStrokePaint)

            p.textFillPaint.shader = null
            p.textFillPaint.color = stWithAlpha(it.faceColor ?: AndroidColor.WHITE, a)
            nc.drawText(s, px, py + baselineOff, p.textFillPaint)
        } else {
            if (gradShader != null) {
                p.textFillPaint.shader = gradShader
                p.textFillPaint.color = stWithAlpha(AndroidColor.WHITE, a)
            } else {
                p.textFillPaint.shader = null
                p.textFillPaint.color = stWithAlpha(it.color, a)
            }
            nc.drawText(s, px, py + baselineOff, p.textFillPaint)
            p.textFillPaint.shader = null
        }
    }

    val charCount = if (it.isLatin) it.text.length else 1
    val step = min(42f, 380f / max(1, charCount)) * speedScale
    val charDur = 480f * speedScale
    val popDur = 420f * speedScale
    val done = v > step * charCount + charDur + 40f

    if (done || !it.isLatin) {
        if (done) {
            paintRun(it.text, 0f, 0f, 1f)
        } else {
            // Non-Latin whole-chunk animation (preserves ligatures/shaping)
            val k = stSoftEase(stProg(v, 0f, charDur))
            if (k > 0.01f) {
                when (it.mode) {
                    StudioRevealMode.RISE -> {
                        nc.save()
                        nc.clipRect(-it.size * 0.2f, -it.size * 0.72f, it.w + it.size * 0.4f, it.size * 0.73f)
                        paintRun(it.text, 0f, (1f - k) * it.size * 0.9f, 1f)
                        nc.restore()
                    }
                    StudioRevealMode.SLIDE -> paintRun(it.text, (1f - k) * it.size * 0.8f, 0f, k)
                    StudioRevealMode.POP -> {
                        val s = stBack(stProg(v, 0f, popDur))
                        nc.save()
                        nc.translate(it.w * 0.5f, 0f)
                        nc.scale(s, s)
                        paintRun(it.text, -it.w * 0.5f, 0f, k)
                        nc.restore()
                    }
                }
            }
        }
    } else {
        var px = 0f
        for (i in 0 until it.text.length) {
            val nextPx = it.charAdvances[i]
            val adv = (nextPx - px).coerceAtLeast(1f)
            val k = stSoftEase(stProg(v, i * step, charDur))
            if (k > 0.01f) {
                val ch = it.text.substring(i, i + 1)
                nc.save()
                when (it.mode) {
                    StudioRevealMode.RISE -> {
                        nc.clipRect(px - it.size * 0.2f, -it.size * 0.72f, px + adv + it.size * 0.2f, it.size * 0.73f)
                        paintRun(ch, px, (1f - k) * it.size * 0.9f, 1f)
                    }
                    StudioRevealMode.SLIDE -> {
                        paintRun(ch, px + (1f - k) * it.size * 0.8f, 0f, k)
                    }
                    StudioRevealMode.POP -> {
                        val s = stBack(stProg(v, i * step, popDur))
                        nc.translate(px + adv * 0.5f, 0f)
                        nc.scale(s, s)
                        paintRun(ch, -adv * 0.5f, 0f, k)
                    }
                }
                nc.restore()
            }
            px = nextPx
        }
    }

    nc.restore()
}

private fun drawStudioScenePass(
    nc: AndroidCanvas,
    p: StudioPainter,
    fonts: StudioFonts,
    entry: StudioLineEntry,
    u: Float,
    cam: StudioCameraState,
    viewW: Float,
    viewH: Float,
    passAlpha: Float,
) {
    val speedScale = (entry.durMs / 2400f).coerceIn(0.38f, 1f)
    nc.save()
    nc.translate(viewW * 0.5f + cam.sx, viewH * 0.5f + cam.sy)
    nc.scale(cam.z, cam.z)
    nc.rotate(cam.r * 180f / PI.toFloat())
    nc.translate(-cam.x, -cam.y)

    for (item in entry.scene.items) {
        if (u < item.at) continue
        when (item) {
            is StudioTextItem -> drawStudioTextItem(nc, p, fonts, item, u, speedScale, passAlpha)
            is StudioDrawItem -> {
                if (passAlpha >= 0.99f) {
                    nc.save()
                    item.drawFn(nc, p, u, speedScale)
                    nc.restore()
                }
            }
        }
    }

    nc.restore()
}

// =============================================================================
// COMPOSABLE ENTRY POINT: SolenneStudioTypographyStage
// =============================================================================
@Composable
internal fun SolenneStudioTypographyStage(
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

    // Idle clock ticks ONLY when no track is loaded (0% CPU when paused, 0 redundant loops during playback)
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

    // Always-dynamic album-art palette (same extraction pipeline as Links/Editorial/Collage/Flight)
    val albumPalette = remember(artworkBitmap, accentColor) {
        extractAlbumLyricPalette(artworkBitmap, accentColor)
    }
    val palettes = remember(albumPalette, accentColor) {
        resolveStudioPalettes(albumPalette, accentColor)
    }
    val palette = palettes[0]

    // Isolated Layout 4 display typefaces (cached once)
    val studioFonts = remember(settings.lyricsFontMode, settings.lyricsCustomFont) {
        if (settings.lyricsFontMode == "single") {
            val singleTf = PosterTypefaceCache.get(context, PosterTypefaceCache.resolveDisplayResId(settings.lyricsCustomFont))
            StudioFonts(singleTf, singleTf, singleTf, singleTf, singleTf, singleTf)
        } else {
            StudioFonts(
                sans = PosterTypefaceCache.get(context, R.font.typo_poppins_black),
                sansItalic = PosterTypefaceCache.get(context, R.font.typo_poppins_bold_italic),
                serif = PosterTypefaceCache.get(context, R.font.typo_opera_lyrics_smooth),
                serifItalic = PosterTypefaceCache.get(context, R.font.typo_instrument_serif_italic),
                cond = PosterTypefaceCache.get(context, R.font.typo_victory_striker_sans),
                condItalic = PosterTypefaceCache.get(context, R.font.typo_victory_striker_sans),
            )
        }
    }

    // Precompute all scenes, word chunks, character advances, and shots ONCE per track/palette
    val timeline = remember(lyrics, settings.lyricsRomanizedMode, palettes, studioFonts) {
        buildStudioTimeline(
            lyrics = lyrics,
            romanizedMode = settings.lyricsRomanizedMode,
            palettes = palettes,
            fonts = studioFonts,
        )
    }

    val painter = remember { StudioPainter() }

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

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                painter.ensureVignette(viewW, viewH)

                val activeIdx = findActiveStudioIndex(timeline, adjustedMs)
                val activeEntry = if (activeIdx in timeline.indices) timeline[activeIdx] else null

                // Intro / Loading / No-Track kinetic Swiss poster state
                if (!hasTrack || activeEntry == null) {
                    painter.fillPaint.shader = null
                    painter.fillPaint.color = palette.paper
                    nc.drawRect(0f, 0f, viewW, viewH, painter.fillPaint)

                    val cx = viewW * 0.5f
                    val cy = viewH * 0.5f
                    val r = min(viewW, viewH) * 0.28f

                    // Crisp geometric registration diamond & rotating starburst behind title
                    stDrawPoly(nc, painter, cx, cy, r * 1.15f, 11, tMs / 3800f, null, stWithAlpha(palette.accent1, 0.42f), 0.42f, 3f)
                    stDrawRect(nc, painter, cx - r * 1.1f, cy - r * 0.58f, r * 2.2f, r * 1.16f, null, -0.025f, stWithAlpha(palette.ink, 0.25f), 2.5f)

                    val titleText = when {
                        !hasTrack -> "SOLENNE STUDIO"
                        isLoading -> "SYNCING LYRICS"
                        trackTitle.isNotBlank() -> trackTitle.uppercase()
                        else -> "INSTRUMENTAL"
                    }
                    val latin = stIsPureLatin(titleText)
                    painter.textFillPaint.shader = null
                    painter.textFillPaint.typeface = studioFonts.resolve(StudioFontRole.COND, latin)
                    painter.textFillPaint.textSize = min(viewW * 0.095f, viewH * 0.17f).coerceAtLeast(26f)
                    painter.textFillPaint.textSkewX = 0f
                    painter.textFillPaint.letterSpacing = 0.02f
                    val tw = painter.textFillPaint.measureText(titleText).coerceAtLeast(1f)
                    if (tw > viewW * 0.80f) {
                        painter.textFillPaint.textSize *= (viewW * 0.80f) / tw
                    }
                    val finalTw = painter.textFillPaint.measureText(titleText)
                    val fm = painter.textFillPaint.fontMetrics
                    val baseY = cy - (fm.ascent + fm.descent) * 0.5f
                    painter.textFillPaint.color = palette.ink
                    nc.drawText(titleText, cx - finalTw * 0.5f, baseY, painter.textFillPaint)

                    if (trackArtist.isNotBlank()) {
                        painter.metaPaint.textSize = (viewH * 0.036f).coerceIn(12f, 22f)
                        painter.metaPaint.color = palette.accent1
                        val sub = trackArtist.uppercase()
                        val sw = painter.metaPaint.measureText(sub)
                        nc.drawText(sub, cx - sw * 0.5f, baseY + painter.textFillPaint.textSize * 0.65f, painter.metaPaint)
                    }

                    nc.drawRect(0f, 0f, viewW, viewH, painter.vigPaint)
                    return@drawIntoCanvas
                }

                // Smooth background crossfade between light paper & dark obsidian scenes
                val rawU = (adjustedMs - activeEntry.startMs).coerceAtLeast(0f)
                val prevBg = if (activeIdx > 0) timeline[activeIdx - 1].scene.bgColor else activeEntry.scene.bgColor
                val curBg = activeEntry.scene.bgColor
                val bgK = stEaseOutExpo(stProg(rawU, 0f, min(320f, activeEntry.durMs * 0.35f)))
                val bgArgb = stBlendArgb(prevBg, curBg, bgK)

                painter.fillPaint.shader = null
                painter.fillPaint.color = bgArgb
                nc.drawRect(0f, 0f, viewW, viewH, painter.fillPaint)

                // Seekbar discontinuity guard (> 650ms jump or paused -> clean instant settle!)
                val nowNs = System.nanoTime()
                if (painter.lastRenderedMs >= 0f && abs(adjustedMs - painter.lastRenderedMs) > 650f) {
                    painter.seekSettleUntilNs = nowNs + 420_000_000L
                }
                painter.lastRenderedMs = adjustedMs
                val isSeekingJump = nowNs < painter.seekSettleUntilNs || !isPlaying

                val camNow = computeStudioCamera(activeEntry, rawU, viewW, viewH, skipWhip = isSeekingJump)
                val prevU = (rawU - 22f).coerceAtLeast(0f)
                val camPrev = if (!isSeekingJump && rawU > 22f) {
                    computeStudioCamera(activeEntry, prevU, viewW, viewH, skipWhip = false)
                } else {
                    camNow
                }

                val velocity = if (isSeekingJump) {
                    0f
                } else {
                    hypot(camNow.sx - camPrev.sx, camNow.sy - camPrev.sy) +
                        hypot(camNow.x - camPrev.x, camNow.y - camPrev.y) * camNow.z +
                        abs(ln((camNow.z / camPrev.z.coerceAtLeast(0.001f)).coerceAtLeast(0.001f))) * 600f +
                        abs(camNow.r - camPrev.r) * 600f
                }

                // Single lightweight trailing whip pass (skipped on rapid <1s lines & seek jumps to save 33-66% GPU!)
                if (velocity in 24f..1100f && !isSeekingJump && activeEntry.durMs >= 1000f) {
                    drawStudioScenePass(
                        nc, painter, studioFonts, activeEntry, rawU,
                        blendStudioCam(camNow, camPrev, 0.36f),
                        viewW, viewH, 0.22f,
                    )
                }

                // Main razor-sharp pass
                drawStudioScenePass(
                    nc, painter, studioFonts, activeEntry, rawU,
                    camNow, viewW, viewH, 1f,
                )

                // Subtle non-overlapping corner ornament stamp (MJ easter egg strictly on MJ tracks)
                val (ornTf, ornGlyph) = pickPosterOrnament(
                    context = context,
                    seed = activeIdx * 37 + trackTitle.hashCode(),
                    isMjTrack = isMjTrack,
                )
                painter.textFillPaint.shader = null
                painter.textFillPaint.typeface = ornTf
                painter.textFillPaint.textSize = (min(viewW, viewH) * 0.098f).coerceIn(30f, 58f)
                painter.textFillPaint.textSkewX = 0f
                painter.textFillPaint.letterSpacing = 0f
                val ornColor = if (stLuminance(bgArgb) < 0.25f) palette.accent2 else palette.accent1
                painter.textFillPaint.color = stWithAlpha(ornColor, 0.68f)
                val ornW = painter.textFillPaint.measureText(ornGlyph)
                nc.drawText(
                    ornGlyph,
                    viewW - ornW - viewW * 0.035f,
                    viewH * 0.125f,
                    painter.textFillPaint,
                )

                // Soft optical cinema vignette
                nc.drawRect(0f, 0f, viewW, viewH, painter.vigPaint)
            }
        }
    }
}
