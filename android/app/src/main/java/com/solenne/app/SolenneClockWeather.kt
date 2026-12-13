package com.solenne.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// Solenne v6.4 — Modular Clock & Weather (Clean Reset: One Clock at a Time)
// Active modules:
//   1. MatrixDotClock       — Faithful Compose port of React Matrix LED clock
//   2. WigggleCalendarMd01  — Faithful Compose port of @wigggle-ui/calendar-md-01
//   3. WigggleWeatherMd02   — Faithful Compose port of @wigggle-ui/weather-md-02
// ─────────────────────────────────────────────────────────────────────────────

private const val BG_IMAGE_FILE = "solenne_clock_bg.jpg"
private const val FG_IMAGE_FILE = "solenne_clock_fg.png"

object SolenneFocusTimerStore {
    var running by mutableStateOf(false)
    var remainingSec by mutableIntStateOf(0)
}

// Clean registry — we add clock faces one by one cleanly
private val CLOCK_FACES = listOf(
    "matrix_dot" to "Matrix Dot",
)

private val CLOCK_BG_MODES = listOf(
    "black" to "Pure Black",
    "ambient" to "Ambient",
    "weather_sky" to "Weather Sky",
    "photo" to "Photo",
)

private val CLOCK_BG_PRESETS = listOf(
    "amber" to "Amber",
    "aurora" to "Aurora",
    "midnight" to "Midnight",
    "sunset" to "Sunset",
    "rose" to "Rose",
    "forest" to "Forest",
)

private val WIDGET_SURFACES = listOf(
    "borderless" to "Borderless",
    "glass" to "Subtle Glass",
    "card" to "Wigggle Card",
)

private val CLOCK_ACCENTS = listOf(
    "white" to "White",
    "amber" to "Amber",
    "cyan" to "Cyan",
    "emerald" to "Emerald",
    "rose" to "Rose",
    "red" to "Night Red",
    "custom" to "Hue",
)

internal data class ClockPalette(
    val primary: Color,
    val secondary: Color,
    val muted: Color,
    val accent: Color,
    val destructive: Color,
    val offDot: Color,
    val isNightRed: Boolean,
)

// ── Exact 5x7 Matrix Digits [0..9] from user's React Matrix component ─────────

private val MATRIX_DIGITS: Array<Array<IntArray>> = arrayOf(
    // 0
    arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
    ),
    // 1
    arrayOf(
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 1, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 1, 1, 1, 0),
    ),
    // 2
    arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 1, 0, 0, 0),
        intArrayOf(1, 1, 1, 1, 1),
    ),
    // 3
    arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 1, 1, 0),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
    ),
    // 4
    arrayOf(
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 0, 1, 1, 0),
        intArrayOf(0, 1, 0, 1, 0),
        intArrayOf(1, 0, 0, 1, 0),
        intArrayOf(1, 1, 1, 1, 1),
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 0, 0, 1, 0),
    ),
    // 5
    arrayOf(
        intArrayOf(1, 1, 1, 1, 1),
        intArrayOf(1, 0, 0, 0, 0),
        intArrayOf(1, 1, 1, 1, 0),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
    ),
    // 6
    arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 0),
        intArrayOf(1, 0, 0, 0, 0),
        intArrayOf(1, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
    ),
    // 7
    arrayOf(
        intArrayOf(1, 1, 1, 1, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 1, 0, 0, 0),
        intArrayOf(0, 1, 0, 0, 0),
        intArrayOf(0, 1, 0, 0, 0),
    ),
    // 8
    arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
    ),
    // 9
    arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
    ),
)

// Exact 3x7 COLON & COLON_OFF
private val MATRIX_COLON_ON: Array<IntArray> = arrayOf(
    intArrayOf(0, 0, 0),
    intArrayOf(0, 0, 0),
    intArrayOf(0, 1, 0),
    intArrayOf(0, 0, 0),
    intArrayOf(0, 1, 0),
    intArrayOf(0, 0, 0),
    intArrayOf(0, 0, 0),
)

private val MATRIX_COLON_OFF: Array<IntArray> = Array(7) { intArrayOf(0, 0, 0) }

// ── Helpers ──────────────────────────────────────────────────────────────────

internal fun isInNightWindow(hour: Int, startHour: Int, endHour: Int): Boolean {
    return if (startHour == endHour) false
    else if (startHour < endHour) hour in startHour until endHour
    else hour >= startHour || hour < endHour
}

private fun hslToColor(hue: Float, sat: Float = 0.85f, light: Float = 0.65f): Color {
    val hsv = floatArrayOf(((hue % 360f) + 360f) % 360f, sat.coerceIn(0f, 1f), (light * 1.25f).coerceIn(0.25f, 1f))
    return Color(android.graphics.Color.HSVToColor(hsv))
}

internal fun resolvePalette(
    accentKey: String,
    customHue: Float,
    isNightRed: Boolean,
): ClockPalette {
    if (isNightRed) {
        return ClockPalette(
            primary = Color(0xFFFF3B30),
            secondary = Color(0xCCFF3B30),
            muted = Color(0x88FF453A),
            accent = Color(0xFFFF453A),
            destructive = Color(0xFFFF453A),
            offDot = Color(0xFFFF3B30),
            isNightRed = true,
        )
    }
    val onColor = when {
        accentKey == "custom" || customHue >= 0f -> hslToColor(if (customHue >= 0f) customHue else 36f)
        accentKey == "amber" -> Color(0xFFFFB020)
        accentKey == "cyan" -> Color(0xFF38BDF8)
        accentKey == "emerald" -> Color(0xFF34D399)
        accentKey == "rose" -> Color(0xFFFB7185)
        accentKey == "red" -> Color(0xFFFF3B30)
        else -> Color(0xFFFAFAFA)
    }
    return ClockPalette(
        primary = onColor,
        secondary = Color(0xFFE4E4E7),
        muted = Color(0x8CA1A1AA),
        accent = onColor,
        destructive = Color(0xFFEF4444),
        offDot = Color(0xFFA1A1AA),
        isNightRed = false,
    )
}

private fun formatTempInt(tempC: Double, unit: String): Int {
    return if (unit.equals("F", ignoreCase = true)) {
        (tempC * 9.0 / 5.0 + 32.0).roundToInt()
    } else {
        tempC.roundToInt()
    }
}

private fun formatHour12(hour24: Int): String {
    val h = ((hour24 % 24) + 24) % 24
    val ampm = if (h >= 12) "PM" else "AM"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12 $ampm"
}

// ── Background Image & Depth Foreground Helpers ──────────────────────────────

private fun saveImageFileFromUri(context: Context, uri: Uri, filename: String): Bitmap? {
    return runCatching {
        val target = File(context.filesDir, filename)
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        decodeSampledImage(target, 1600)
    }.getOrNull()
}

private fun loadSavedImageFile(context: Context, filename: String): Bitmap? {
    val f = File(context.filesDir, filename)
    if (!f.exists()) return null
    return decodeSampledImage(f, 1600)
}

private fun deleteSavedImageFile(context: Context, filename: String) {
    runCatching { File(context.filesDir, filename).delete() }
}

private fun decodeSampledImage(file: File, maxDim: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    var sample = 1
    while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
        sample *= 2
    }
    val realOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, realOpts)
}

private fun buildAutoDepthForeground(src: Bitmap, thresholdPct: Int): Bitmap? {
    return runCatching {
        val maxW = 480
        val scale = min(1f, maxW.toFloat() / max(1, src.width).toFloat())
        val w = max(1, (src.width * scale).roundToInt())
        val h = max(1, (src.height * scale).roundToInt())
        val small = if (scale < 0.99f) Bitmap.createScaledBitmap(src, w, h, true) else src
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)

        var skyR = 0L
        var skyG = 0L
        var skyB = 0L
        var skyN = 0L
        val topBand = max(1, (h * 0.16f).roundToInt())
        for (y in 0 until topBand) {
            val rowOff = y * w
            for (x in 0 until w step 2) {
                val c = pixels[rowOff + x]
                skyR += (c shr 16) and 0xFF
                skyG += (c shr 8) and 0xFF
                skyB += c and 0xFF
                skyN++
            }
        }
        val sr = (skyR / max(1L, skyN)).toInt()
        val sg = (skyG / max(1L, skyN)).toInt()
        val sb = (skyB / max(1L, skyN)).toInt()
        val thresh = (thresholdPct.coerceIn(10, 90) * 2.2f).roundToInt()

        for (y in 0 until h) {
            val rowOff = y * w
            val yFrac = y.toFloat() / h.toFloat()
            for (x in 0 until w) {
                val idx = rowOff + x
                if (yFrac < 0.18f) {
                    pixels[idx] = 0
                    continue
                }
                val c = pixels[idx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val dr = r - sr
                val dg = g - sg
                val db = b - sb
                val dist = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toDouble()).toInt()
                val localThresh = if (yFrac > 0.62f) (thresh * 0.55f).roundToInt() else thresh
                if (dist < localThresh) {
                    pixels[idx] = 0
                }
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        out
    }.getOrNull()
}

// ─────────────────────────────────────────────────────────────────────────────
// Main Screen Entry Point (Preserves exact signature used by MainActivity.kt)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ClockWeatherPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    onPreviewSettings: (SolenneSettings) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
    onPlayPause: () -> Unit,
    onSetNightDimmed: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val w = ui.syncedWeather

    // Clock & schedule flags
    val use24h = w?.clock24h ?: settings.clock24Hour
    val showSeconds = w?.clockShowSeconds ?: true // Matrix clock defaults to HH:MM:SS
    val pixelShiftEnabled = w?.pixelShift ?: true
    val nightDimEnabled = w?.nightDim ?: true
    val nightStart = w?.nightStartHour ?: 23
    val nightEnd = w?.nightEndHour ?: 7

    // Active settings (local DataStore > PC synced > clean v6.4 defaults)
    val activeFace = settings.clockFaceLocal.takeIf { f -> CLOCK_FACES.any { it.first == f } }
        ?: "matrix_dot"
    val activeBgMode = settings.clockBgModeLocal.ifBlank {
        w?.bgMode?.takeIf { m -> CLOCK_BG_MODES.any { it.first == m } } ?: "black"
    }
    val activeBgPreset = settings.clockBgPresetLocal.ifBlank {
        w?.bgPreset?.takeIf { p -> CLOCK_BG_PRESETS.any { it.first == p } } ?: "amber"
    }
    val activeSurface = settings.clockDigitStyleLocal.takeIf { s -> WIDGET_SURFACES.any { it.first == s } }
        ?: "borderless"
    val activeAccent = settings.clockAccentLocal.ifBlank {
        w?.accent?.takeIf { a -> CLOCK_ACCENTS.any { it.first == a } } ?: "white"
    }
    val activeOpacity = (settings.clockOpacity.coerceIn(15, 100)) / 100f
    val activeScale = settings.clockScale.coerceIn(0.55f, 1.85f)
    val activeBgDim = (if (settings.clockBgDimLocal >= 0) settings.clockBgDimLocal else (w?.bgDim ?: 35))
        .coerceIn(0, 85) / 100f
    val activeBgBlurDp = settings.clockBgBlurDp.coerceIn(0, 24)
    val activeDepthEnabled = settings.clockDepthEnabled
    val activeDepthThreshold = settings.clockDepthThreshold.coerceIn(10, 90)
    val showCalendarWidget = settings.clockShowDate
    val showWeatherWidget = settings.clockShowWeather
    val showNowPlaying = settings.clockShowNowPlayingLocal
    val nightRedEnabled = settings.clockNightRedLocal

    // Live ticking clock state (1s tick)
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var colonVisible by remember { mutableStateOf(true) }
    var editMode by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            colonVisible = ((nowMs / 1000L) % 2L) == 0L
            val nextTickDelay = 1000L - (nowMs % 1000L)
            delay(nextTickDelay.coerceIn(80L, 1000L))
        }
    }

    val cal = remember(nowMs / 1000L) {
        Calendar.getInstance().apply { timeInMillis = nowMs }
    }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    val second = cal.get(Calendar.SECOND)

    val inNightWindow = nightDimEnabled && isInNightWindow(hour24, nightStart, nightEnd)
    val isNightRed = inNightWindow && nightRedEnabled

    LaunchedEffect(inNightWindow) {
        onSetNightDimmed(inNightWindow)
    }

    // OLED Burn-in pixel shift (slow 60s orbit)
    val shiftPhase = (nowMs / 60_000L) % 12L
    val burnShiftX = if (pixelShiftEnabled && !editMode) {
        (cos(shiftPhase * PI / 6.0) * 4.0).toFloat()
    } else 0f
    val burnShiftY = if (pixelShiftEnabled && !editMode) {
        (sin(shiftPhase * PI / 6.0) * 3.0).toFloat()
    } else 0f

    val palette = remember(activeAccent, settings.clockCustomHue, isNightRed) {
        resolvePalette(activeAccent, settings.clockCustomHue, isNightRed)
    }

    // Photo wallpaper & optional Depth foreground snippet
    var bgBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var customFgBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var autoFgBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(activeBgMode) {
        if (activeBgMode == "photo") {
            bgBitmap = withContext(Dispatchers.IO) { loadSavedImageFile(context, BG_IMAGE_FILE) }
            customFgBitmap = withContext(Dispatchers.IO) { loadSavedImageFile(context, FG_IMAGE_FILE) }
        }
    }

    LaunchedEffect(bgBitmap, activeDepthEnabled, activeDepthThreshold, customFgBitmap) {
        autoFgBitmap = if (activeBgMode == "photo" && activeDepthEnabled && customFgBitmap == null && bgBitmap != null) {
            withContext(Dispatchers.Default) { buildAutoDepthForeground(bgBitmap!!, activeDepthThreshold) }
        } else null
    }

    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { saveImageFileFromUri(context, uri, BG_IMAGE_FILE) }
                if (bmp != null) {
                    bgBitmap = bmp
                    onCommitSettings(settings.copy(clockBgModeLocal = "photo"))
                }
            }
        }
    }

    val fgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { saveImageFileFromUri(context, uri, FG_IMAGE_FILE) }
                if (bmp != null) {
                    customFgBitmap = bmp
                    onCommitSettings(settings.copy(clockBgModeLocal = "photo", clockDepthEnabled = true))
                }
            }
        }
    }

    // Local drag/scale live state while editing
    var dragOffsetX by remember(settings.clockOffsetX) { mutableFloatStateOf(settings.clockOffsetX) }
    var dragOffsetY by remember(settings.clockOffsetY) { mutableFloatStateOf(settings.clockOffsetY) }
    var dragScale by remember(activeScale) { mutableFloatStateOf(activeScale) }

    val latestSettings by rememberUpdatedState(settings)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        editMode = !editMode
                    }
                )
            }
    ) {
        // ── Layer 1: Background ──────────────────────────────────────────────
        ClockBackgroundLayer(
            bgMode = activeBgMode,
            bgPreset = activeBgPreset,
            weatherCode = w?.weatherCode ?: 0,
            isDay = w?.isDay ?: (hour24 in 6..18),
            isNightRed = isNightRed,
            bgBitmap = bgBitmap,
            bgBlurDp = activeBgBlurDp,
            bgDim = activeBgDim,
        )

        // ── Layer 2: Main Content (Matrix Clock + Wigggle Widgets) ───────────
        val clockContent: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            ((dragOffsetX + burnShiftX) * density.density).roundToInt(),
                            ((dragOffsetY + burnShiftY) * density.density).roundToInt(),
                        )
                    }
                    .then(
                        if (editMode) {
                            Modifier
                                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetX = (dragOffsetX + dragAmount.x / density.density).coerceIn(-220f, 220f)
                                            dragOffsetY = (dragOffsetY + dragAmount.y / density.density).coerceIn(-180f, 180f)
                                        },
                                        onDragEnd = {
                                            onCommitSettings(
                                                latestSettings.copy(
                                                    clockOffsetX = dragOffsetX,
                                                    clockOffsetY = dragOffsetY,
                                                )
                                            )
                                        }
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (activeFace) {
                    "matrix_dot" -> {
                        MatrixDotClock(
                            hour24 = hour24,
                            minute = minute,
                            second = second,
                            use24h = use24h,
                            showSeconds = showSeconds,
                            colonVisible = colonVisible,
                            scale = dragScale,
                            opacity = activeOpacity,
                            onColor = palette.primary,
                            offColor = palette.offDot,
                            isLandscape = isLandscape,
                        )
                    }
                }

                // Bottom-right corner resize handle in Edit Mode
                if (editMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 10.dp, y = 10.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(2.dp, Color.Black, CircleShape)
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val delta = (dragAmount.x + dragAmount.y) / (260f * density.density)
                                        dragScale = (dragScale + delta).coerceIn(0.55f, 1.85f)
                                    },
                                    onDragEnd = {
                                        onCommitSettings(latestSettings.copy(clockScale = dragScale))
                                    }
                                )
                            }
                    )
                }
            }
        }

        if (isLandscape) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                // Top: Matrix Dot Clock
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (showCalendarWidget || showWeatherWidget) 0.48f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    clockContent()
                }

                // Bottom: @wigggle-ui/calendar-md-01 + @wigggle-ui/weather-md-02
                if (showCalendarWidget || showWeatherWidget) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.52f)
                            .padding(bottom = if (showNowPlaying && !ui.track?.title.isNullOrBlank()) 22.dp else 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showCalendarWidget) {
                            WigggleCalendarMd01(
                                cal = cal,
                                palette = palette,
                                surfaceStyle = activeSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .widthIn(max = 380.dp),
                            )
                        }
                        if (showWeatherWidget) {
                            WigggleWeatherMd02(
                                weather = w,
                                palette = palette,
                                surfaceStyle = activeSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .widthIn(max = 380.dp),
                            )
                        }
                    }
                }
            }
        } else {
            // Portrait layout: Clock top, Calendar middle, Weather bottom
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            ) {
                clockContent()

                if (showCalendarWidget) {
                    WigggleCalendarMd01(
                        cal = cal,
                        palette = palette,
                        surfaceStyle = activeSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                    )
                }

                if (showWeatherWidget) {
                    WigggleWeatherMd02(
                        weather = w,
                        palette = palette,
                        surfaceStyle = activeSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                    )
                }
            }
        }

        // ── Layer 3: Optional Depth Foreground Snippet (Photo mode) ──────────
        val fgToDraw = customFgBitmap ?: autoFgBitmap
        if (activeBgMode == "photo" && activeDepthEnabled && fgToDraw != null) {
            Image(
                bitmap = fgToDraw.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // ── Layer 4: Minimal Now Playing Micro-Bar (Bottom Center) ───────────
        val trackTitle = ui.track?.title.orEmpty()
        val trackArtist = ui.track?.artist.orEmpty()
        val isTrackPlaying = ui.playback.state.equals("playing", ignoreCase = true)
        if (showNowPlaying && trackTitle.isNotBlank() && !editMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable { onPlayPause() }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isTrackPlaying) palette.accent else palette.muted)
                )
                Text(
                    text = if (trackArtist.isNotBlank()) "$trackTitle · $trackArtist" else trackTitle,
                    color = palette.secondary.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 260.dp),
                )
            }
        }

        // ── Layer 5: Subtle Top-Right Controls (Edit / Settings) ─────────────
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (editMode) Color.White.copy(alpha = 0.92f)
                        else Color.White.copy(alpha = 0.08f)
                    )
                    .clickable { editMode = !editMode }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (editMode) "Done" else "Edit",
                    color = if (editMode) Color.Black else Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { onOpenSettings() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "⚙",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                )
            }
        }

        // ── Layer 6: Clean Edit Bar (Long-Press or Tap "Edit") ───────────────
        AnimatedVisibility(
            visible = editMode,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            MatrixClockEditBar(
                settings = settings,
                activeBgMode = activeBgMode,
                activeBgPreset = activeBgPreset,
                activeSurface = activeSurface,
                activeAccent = activeAccent,
                activeScale = dragScale,
                activeOpacity = settings.clockOpacity,
                activeDepthEnabled = activeDepthEnabled,
                showCalendarWidget = showCalendarWidget,
                showWeatherWidget = showWeatherWidget,
                onPreviewSettings = { next ->
                    dragScale = next.clockScale
                    onPreviewSettings(next)
                },
                onCommitSettings = { next ->
                    dragScale = next.clockScale
                    onCommitSettings(next)
                },
                onPickBgPhoto = { bgPicker.launch(arrayOf("image/*")) },
                onPickFgSnippet = { fgPicker.launch(arrayOf("image/png", "image/*")) },
                onClearFgSnippet = {
                    deleteSavedImageFile(context, FG_IMAGE_FILE)
                    customFgBitmap = null
                    onCommitSettings(settings.copy(clockDepthEnabled = false))
                },
                onResetPosition = {
                    dragOffsetX = 0f
                    dragOffsetY = 0f
                    dragScale = 1.0f
                    onCommitSettings(
                        settings.copy(
                            clockOffsetX = 0f,
                            clockOffsetY = 0f,
                            clockScale = 1.0f,
                        )
                    )
                },
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 1. MatrixDotClock — Faithful Compose Port of User's React Matrix LED Clock
//    - Exact 5x7 digits[0..9], 3x7 blinking COLON/COLON_OFF
//    - Smooth per-pixel opacity (300ms ease-out) & scale (150ms) animation
//    - Active dots: 1.1x pop + radial gradient (1.0 -> 0.85 -> 0.6) + soft glow
//    - Inactive dots: dim 0.10 opacity in muted color so the matrix grid shows
// ─────────────────────────────────────────────────────────────────────────────

@Composable
internal fun MatrixDotClock(
    hour24: Int,
    minute: Int,
    second: Int,
    use24h: Boolean,
    showSeconds: Boolean,
    colonVisible: Boolean,
    scale: Float,
    opacity: Float,
    onColor: Color,
    offColor: Color,
    isLandscape: Boolean,
    stretchY: Float = 1.0f,
    fitContainer: Boolean = false,
) {
    val displayHour = if (use24h) hour24 else {
        val h12 = hour24 % 12
        if (h12 == 0) 12 else h12
    }

    val h1 = (displayHour / 10).coerceIn(0, 9)
    val h2 = (displayHour % 10).coerceIn(0, 9)
    val m1 = (minute / 10).coerceIn(0, 9)
    val m2 = (minute % 10).coerceIn(0, 9)
    val s1 = (second / 10).coerceIn(0, 9)
    val s2 = (second % 10).coerceIn(0, 9)

    val colonFrame = if (colonVisible) MATRIX_COLON_ON else MATRIX_COLON_OFF
    val parts = remember(h1, h2, m1, m2, s1, s2, colonVisible, showSeconds) {
        if (showSeconds) {
            listOf(
                MATRIX_DIGITS[h1],
                MATRIX_DIGITS[h2],
                colonFrame,
                MATRIX_DIGITS[m1],
                MATRIX_DIGITS[m2],
                colonFrame,
                MATRIX_DIGITS[s1],
                MATRIX_DIGITS[s2],
            )
        } else {
            listOf(
                MATRIX_DIGITS[h1],
                MATRIX_DIGITS[h2],
                colonFrame,
                MATRIX_DIGITS[m1],
                MATRIX_DIGITS[m2],
            )
        }
    }

    // Compute total grid dimensions (with 1-col gap between digits just like React gap-1)
    // Each digit = 5 cols, colon = 3 cols; 7 rows total.
    val partCols = remember(showSeconds) {
        if (showSeconds) intArrayOf(5, 5, 3, 5, 5, 3, 5, 5)
        else intArrayOf(5, 5, 3, 5, 5)
    }
    val totalCols = remember(showSeconds) { partCols.sum() }
    val numParts = partCols.size
    val rows = 7

    // Build target flat array [rows * totalCols]
    val targetLevels = remember(parts, totalCols) {
        FloatArray(rows * totalCols).also { arr ->
            var colOffset = 0
            for (pIdx in parts.indices) {
                val frame = parts[pIdx]
                val pCols = partCols[pIdx]
                for (r in 0 until rows) {
                    val rowArr = frame[r]
                    for (c in 0 until pCols) {
                        arr[r * totalCols + (colOffset + c)] = rowArr[c].toFloat()
                    }
                }
                colOffset += pCols
            }
        }
    }

    // Smooth per-pixel animation buffer (approximates 300ms ease-out opacity + 150ms scale)
    val currentLevels = remember(totalCols) { FloatArray(rows * totalCols) { targetLevels[it] } }
    var animTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(targetLevels) {
        var settled = false
        var steps = 0
        while (!settled && steps < 28) {
            var maxDiff = 0f
            for (i in currentLevels.indices) {
                val diff = targetLevels[i] - currentLevels[i]
                if (kotlin.math.abs(diff) > 0.008f) {
                    currentLevels[i] += diff * 0.28f
                    maxDiff = max(maxDiff, kotlin.math.abs(diff))
                } else {
                    currentLevels[i] = targetLevels[i]
                }
            }
            animTick++
            settled = maxDiff <= 0.01f
            steps++
            delay(16L)
        }
    }

    // Responsive sizing matching React's size=12, gap=3 scaled cleanly to Redmi 8 screen.
    // When fitContainer=true, width & height are independent and vertical stems elongate
    // with extra crisp circular LED dots rather than stretching dots into distorted ovals.
    val baseDotDp = if (isLandscape) {
        if (showSeconds) 8.5f else 11.5f
    } else {
        if (showSeconds) 6.4f else 9.8f
    }
    val effStretchY = stretchY.coerceIn(0.65f, 4.5f)
    val dotDp = (baseDotDp * scale).dp
    val gapDp = (baseDotDp * 0.28f * scale).dp
    val partGapDp = (baseDotDp * 0.55f * scale).dp

    val canvasWidth = dotDp * totalCols + gapDp * (totalCols - numParts) + partGapDp * (numParts - 1)
    val canvasHeight = (dotDp * rows + gapDp * (rows - 1)) * effStretchY

    Canvas(
        modifier = (if (fitContainer) Modifier.fillMaxSize() else Modifier.size(width = canvasWidth, height = canvasHeight))
            .alpha(opacity)
    ) {
        // Read animTick to trigger redraws during LED transition
        val _tick = animTick
        if (size.width <= 2f || size.height <= 2f) return@Canvas
        val colUnits = (totalCols + 0.28f * (totalCols - numParts) + 0.55f * (numParts - 1)).coerceAtLeast(1f)
        val maxDotByH = (size.height / 7.5f).coerceAtLeast(1.5f)
        val dotPx = if (fitContainer) {
            ((size.width / colUnits) * scale.coerceIn(0.65f, 1.35f)).coerceIn(1.5f, maxDotByH)
        } else {
            dotDp.toPx().coerceAtLeast(1.5f)
        }
        val gapPx = dotPx * 0.28f
        val partGapPx = dotPx * 0.55f
        val baseRadius = ((dotPx / 2f) * 0.9f).coerceAtLeast(0.75f)

        val actualW = dotPx * totalCols + gapPx * (totalCols - numParts) + partGapPx * (numParts - 1)
        val naturalH = dotPx * rows + gapPx * (rows - 1)
        val targetH = if (fitContainer) {
            (size.height * 0.92f).coerceAtLeast(naturalH * 0.72f)
        } else {
            naturalH * effStretchY
        }
        val stepY = if (rows > 1) ((targetH - dotPx) / (rows - 1)).coerceAtLeast(dotPx * 0.95f) else dotPx
        val startX = ((size.width - actualW) * 0.5f).coerceAtLeast(0f)
        val startY = ((size.height - (dotPx + stepY * (rows - 1))) * 0.5f).coerceAtLeast(0f)

        // Helper to draw one crisp, undistorted circular LED dot
        fun drawLedDot(cx: Float, cy: Float, value: Float) {
            val isActive = value > 0.05f
            val dotScale = if (value > 0.5f) 1.0f + 0.10f * ((value - 0.5f) * 2f) else 1.0f
            val radius = (baseRadius * dotScale).coerceAtLeast(0.75f)
            if (isActive) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            onColor.copy(alpha = 0.36f * value),
                            onColor.copy(alpha = 0.0f),
                        ),
                        center = Offset(cx, cy),
                        radius = radius * 2.15f,
                    ),
                    radius = radius * 2.15f,
                    center = Offset(cx, cy),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to onColor.copy(alpha = value),
                            0.7f to onColor.copy(alpha = value * 0.85f),
                            1.0f to onColor.copy(alpha = value * 0.60f),
                        ),
                        center = Offset(cx, cy),
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset(cx, cy),
                )
            } else {
                drawCircle(
                    color = offColor.copy(alpha = 0.12f),
                    radius = baseRadius,
                    center = Offset(cx, cy),
                )
            }
        }

        val naturalStepY = dotPx + gapPx
        val extraSubDots = if (stepY > naturalStepY * 1.45f) {
            ((stepY / naturalStepY).toInt() - 1).coerceIn(1, 6)
        } else 0

        var xCursor = startX
        var colBase = 0
        for (pIdx in partCols.indices) {
            val pCols = partCols[pIdx]
            for (c in 0 until pCols) {
                val cx = xCursor + dotPx / 2f
                val globalCol = colBase + c
                for (r in 0 until rows) {
                    val cy = startY + r * stepY + dotPx / 2f
                    val value = currentLevels[r * totalCols + globalCol].coerceIn(0f, 1f)
                    drawLedDot(cx, cy, value)

                    // When stretched vertically, fill true circular stem dots between lit vertical neighbors
                    if (extraSubDots > 0 && r < rows - 1) {
                        val nextVal = currentLevels[(r + 1) * totalCols + globalCol].coerceIn(0f, 1f)
                        val bridgeVal = min(value, nextVal)
                        for (k in 1..extraSubDots) {
                            val frac = k.toFloat() / (extraSubDots + 1).toFloat()
                            val subY = cy + stepY * frac
                            drawLedDot(cx, subY, bridgeVal)
                        }
                    }
                }
                xCursor += dotPx + if (c < pCols - 1) gapPx else 0f
            }
            colBase += pCols
            if (pIdx < partCols.lastIndex) {
                xCursor += partGapPx
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. WigggleCalendarMd01 — Faithful Compose Port of @wigggle-ui/calendar-md-01
//    Left:  [destructive dayName] [monthName] + huge 2-digit paddedDate
//    Right: 7-col grid (S M T W T F S) with today highlighted in square Badge
// ─────────────────────────────────────────────────────────────────────────────

@Composable
internal fun WigggleCalendarMd01(
    cal: Calendar,
    palette: ClockPalette,
    surfaceStyle: String,
    modifier: Modifier = Modifier,
) {
    val dayName = remember(cal.get(Calendar.DAY_OF_YEAR)) {
        SimpleDateFormat("EEE", Locale.US).format(cal.time)
    }
    val monthName = remember(cal.get(Calendar.MONTH)) {
        SimpleDateFormat("MMM", Locale.US).format(cal.time)
    }
    val todayDate = cal.get(Calendar.DAY_OF_MONTH)
    val paddedDate = todayDate.toString().padStart(2, '0')
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH)

    val calendarCells = remember(year, month) {
        val firstCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val firstDayOfWeek = firstCal.get(Calendar.DAY_OF_WEEK) - 1 // 0 = Sun .. 6 = Sat
        val daysInMonth = firstCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val cells = ArrayList<Int?>(42)
        repeat(firstDayOfWeek) { cells.add(null) }
        for (d in 1..daysInMonth) cells.add(d)
        while (cells.size % 7 != 0) cells.add(null)
        cells
    }
    val weeks = remember(calendarCells) { calendarCells.chunked(7) }
    val dayHeaders = remember { listOf("S", "M", "T", "W", "T", "F", "S") }

    WigggleWidgetContainer(
        surfaceStyle = surfaceStyle,
        isNightRed = palette.isNightRed,
        modifier = modifier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val wDp = maxWidth
            val hDp = maxHeight
            val isCompact = wDp < 205.dp || hDp < 105.dp
            val isTallNarrow = !isCompact && wDp < 245.dp
            val padH = (wDp.value * 0.045f).coerceIn(8f, 16f).dp
            val padV = (hDp.value * 0.06f).coerceIn(6f, 12f).dp

            if (isCompact) {
                // Compact adaptive mode: crisp Day/Month + scaled big date (never squeezes a 7-col grid!)
                val dateSp = (minOf(wDp.value * 0.30f, hDp.value * 0.56f)).coerceIn(22f, 52f).sp
                val labelSp = (minOf(wDp.value * 0.09f, hDp.value * 0.18f)).coerceIn(10f, 16f).sp
                if (wDp > hDp * 1.45f) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = padH, vertical = padV),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.Center) {
                            Text(dayName, color = palette.destructive, fontSize = labelSp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(monthName, color = palette.secondary, fontSize = labelSp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                        Text(
                            text = paddedDate,
                            color = palette.primary,
                            fontSize = dateSp,
                            fontWeight = FontWeight.Light,
                            maxLines = 1,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = padH, vertical = padV),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(dayName, color = palette.destructive, fontSize = labelSp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(monthName, color = palette.secondary, fontSize = labelSp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text(
                            text = paddedDate,
                            color = palette.primary,
                            fontSize = dateSp,
                            fontWeight = FontWeight.Light,
                            maxLines = 1,
                        )
                    }
                }
            } else if (isTallNarrow) {
                // Tall/narrow adaptive mode: compact header on top + dynamically scaled 7-col grid below
                val headerSp = (wDp.value * 0.08f).coerceIn(12f, 18f).sp
                val cellSp = (minOf(wDp.value / 21f, hDp.value / 19f)).coerceIn(8f, 12f).sp
                val badgeDp = (minOf(wDp.value / 10f, hDp.value / 11f)).coerceIn(13f, 20f).dp
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = padH, vertical = padV),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(dayName, color = palette.destructive, fontSize = headerSp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(monthName, color = palette.secondary, fontSize = headerSp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text(paddedDate, color = palette.primary, fontSize = (headerSp.value * 1.25f).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            dayHeaders.forEach { d ->
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    Text(d, color = palette.secondary.copy(alpha = 0.85f), fontSize = cellSp, fontWeight = FontWeight.Medium, maxLines = 1)
                                }
                            }
                        }
                        weeks.forEach { week ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                week.forEach { day ->
                                    val isToday = day == todayDate
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        if (day != null) {
                                            if (isToday) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(badgeDp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(if (palette.isNightRed) palette.destructive else palette.primary),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(day.toString(), color = Color.Black, fontSize = cellSp, fontWeight = FontWeight.Bold, maxLines = 1)
                                                }
                                            } else {
                                                Text(day.toString(), color = palette.muted, fontSize = cellSp, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Full 2-column Wigggle layout with dynamically scaled typography & grid cells
                val dateSp = (minOf(wDp.value * 0.17f, hDp.value * 0.42f)).coerceIn(30f, 68f).sp
                val labelSp = (minOf(wDp.value * 0.052f, hDp.value * 0.125f)).coerceIn(11f, 20f).sp
                val cellSp = (minOf(wDp.value / 33f, hDp.value / 15.5f)).coerceIn(8.5f, 13f).sp
                val badgeDp = (minOf(wDp.value / 18f, hDp.value / 8.5f)).coerceIn(14f, 22f).dp

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(0.42f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(dayName, color = palette.destructive, fontSize = labelSp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(monthName, color = palette.secondary, fontSize = labelSp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text(
                            text = paddedDate,
                            color = palette.primary,
                            fontSize = dateSp,
                            lineHeight = (dateSp.value * 1.03f).sp,
                            fontWeight = FontWeight.Light,
                            fontFamily = FontFamily.SansSerif,
                            maxLines = 1,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            dayHeaders.forEach { d ->
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    Text(d, color = palette.secondary.copy(alpha = 0.85f), fontSize = cellSp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1)
                                }
                            }
                        }
                        weeks.forEach { week ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                week.forEach { day ->
                                    val isToday = day == todayDate
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        if (day != null) {
                                            if (isToday) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(badgeDp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(if (palette.isNightRed) palette.destructive else palette.primary),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(day.toString(), color = Color.Black, fontSize = cellSp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
                                                }
                                            } else {
                                                Text(day.toString(), color = palette.muted, fontSize = cellSp, textAlign = TextAlign.Center, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. WigggleWeatherMd02 — Faithful Compose Port of @wigggle-ui/weather-md-02
//    Header:  Left [City + Large Temp°]  |  Right [Weather Icon]
//    Content: 6-column hourly grid [Time | Small Icon | Temp°]
// ─────────────────────────────────────────────────────────────────────────────

@Composable
internal fun WigggleWeatherMd02(
    weather: SyncedWeatherInfo?,
    palette: ClockPalette,
    surfaceStyle: String,
    modifier: Modifier = Modifier,
) {
    val unit = weather?.weatherUnit ?: "C"

    WigggleWidgetContainer(
        surfaceStyle = surfaceStyle,
        isNightRed = palette.isNightRed,
        modifier = modifier,
    ) {
        if (weather == null || (weather.city.isBlank() && weather.tempC == 0.0 && weather.hourly.isEmpty())) {
            val pulse = rememberInfiniteTransition(label = "weatherPulse")
            val pulseAlpha by pulse.animateFloat(
                initialValue = 0.35f,
                targetValue = 0.85f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1100, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "pulseAlpha",
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Loading weather data...",
                    color = palette.muted.copy(alpha = pulseAlpha),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        } else {
            val currentTemp = formatTempInt(weather.tempC, unit)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val wDp = maxWidth
                val hDp = maxHeight
                val padH = (wDp.value * 0.045f).coerceIn(8f, 16f).dp
                val padV = (hDp.value * 0.06f).coerceIn(6f, 12f).dp
                val isShort = hDp < 105.dp
                val isNarrow = wDp < 185.dp

                if (isShort) {
                    // Compact horizontal bar when resized short
                    val tempSp = (minOf(hDp.value * 0.44f, wDp.value * 0.18f)).coerceIn(18f, 38f).sp
                    val citySp = (hDp.value * 0.16f).coerceIn(10f, 14f).sp
                    val iconDp = (hDp.value * 0.40f).coerceIn(20f, 34f).dp
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = padH, vertical = padV),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WeatherVectorIcon(
                                weatherCode = weather.weatherCode,
                                isDay = weather.isDay,
                                tint = palette.primary,
                                isNightRed = palette.isNightRed,
                                size = iconDp,
                            )
                            Text(
                                text = "${currentTemp}°",
                                color = palette.primary,
                                fontSize = tempSp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        if (wDp >= 145.dp) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = weather.city.ifBlank { "Local" },
                                    color = palette.secondary,
                                    fontSize = citySp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = weather.condition.ifBlank { "Clear" },
                                    color = palette.muted,
                                    fontSize = (citySp.value * 0.85f).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else if (isNarrow) {
                    // Compact square/tall card when resized narrow
                    val tempSp = (minOf(wDp.value * 0.25f, hDp.value * 0.28f)).coerceIn(24f, 44f).sp
                    val citySp = (wDp.value * 0.085f).coerceIn(10f, 14f).sp
                    val iconDp = (minOf(wDp.value * 0.22f, hDp.value * 0.22f)).coerceIn(22f, 36f).dp
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = padH, vertical = padV),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = weather.city.ifBlank { "Weather" },
                                color = palette.secondary,
                                fontSize = citySp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            WeatherVectorIcon(
                                weatherCode = weather.weatherCode,
                                isDay = weather.isDay,
                                tint = palette.primary,
                                isNightRed = palette.isNightRed,
                                size = iconDp,
                            )
                        }
                        Text(
                            text = "${currentTemp}°",
                            color = palette.primary,
                            fontSize = tempSp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        Text(
                            text = "H:${formatTempInt(weather.highC, unit)}° L:${formatTempInt(weather.lowC, unit)}°",
                            color = palette.muted,
                            fontSize = (citySp.value * 0.88f).sp,
                            maxLines = 1,
                        )
                    }
                } else {
                    // Full responsive weather card: adapts hourly count (3..6) & scales every element smoothly
                    val hourlyCount = when {
                        wDp < 235.dp -> 3
                        wDp < 285.dp -> 4
                        wDp < 330.dp -> 5
                        else -> 6
                    }
                    val visibleHours = weather.hourly.take(hourlyCount)
                    val tempSp = (minOf(wDp.value * 0.13f, hDp.value * 0.27f)).coerceIn(26f, 48f).sp
                    val citySp = (minOf(wDp.value * 0.045f, hDp.value * 0.095f)).coerceIn(11f, 16f).sp
                    val heroIconDp = (minOf(wDp.value * 0.11f, hDp.value * 0.23f)).coerceIn(24f, 42f).dp
                    val hrTimeSp = (wDp.value / 34f).coerceIn(8.5f, 11f).sp
                    val hrTempSp = (wDp.value / 26f).coerceIn(10.5f, 14f).sp
                    val hrIconDp = (minOf(wDp.value / 19f, hDp.value / 9.5f)).coerceIn(13f, 20f).dp

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = padH, vertical = padV),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.Start,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = weather.city.ifBlank { "Local Weather" },
                                    color = palette.secondary,
                                    fontSize = citySp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${currentTemp}°",
                                    color = palette.primary,
                                    fontSize = tempSp,
                                    lineHeight = (tempSp.value * 1.04f).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                            WeatherVectorIcon(
                                weatherCode = weather.weatherCode,
                                isDay = weather.isDay,
                                tint = palette.primary,
                                isNightRed = palette.isNightRed,
                                size = heroIconDp,
                            )
                        }

                        if (visibleHours.isNotEmpty() && hDp >= 122.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                visibleHours.forEach { pt ->
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = formatHour12(pt.hour),
                                            color = palette.muted,
                                            fontSize = hrTimeSp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                        WeatherVectorIcon(
                                            weatherCode = pt.weatherCode,
                                            isDay = pt.isDay,
                                            tint = palette.secondary,
                                            isNightRed = palette.isNightRed,
                                            size = hrIconDp,
                                        )
                                        Text(
                                            text = "${formatTempInt(pt.tempC, unit)}°",
                                            color = palette.secondary,
                                            fontSize = hrTempSp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = weather.condition.ifBlank { "Clear" },
                                    color = palette.muted,
                                    fontSize = citySp,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "H:${formatTempInt(weather.highC, unit)}°  L:${formatTempInt(weather.lowC, unit)}°",
                                    color = palette.secondary.copy(alpha = 0.8f),
                                    fontSize = citySp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Clean Wigggle Widget Container (Borderless by default, zero ugly boxes!) ──

@Composable
private fun WigggleWidgetContainer(
    surfaceStyle: String,
    isNightRed: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val mod = when (surfaceStyle) {
        "card" -> modifier
            .clip(shape)
            .background(if (isNightRed) Color(0xFF140505) else Color(0xFF111113))
            .border(
                width = 1.5.dp,
                color = if (isNightRed) Color(0x33FF3B30) else Color.White.copy(alpha = 0.14f),
                shape = shape,
            )
        "glass" -> modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.055f))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.09f),
                shape = shape,
            )
        else -> modifier // "borderless" — clean floating typography & grid, zero card/outline
    }
    Box(modifier = mod, content = content)
}

// ── Minimalist Lucide-Style Weather Icons (WMO Weather Codes) ────────────────

@Composable
private fun WeatherVectorIcon(
    weatherCode: Int,
    isDay: Boolean,
    tint: Color,
    isNightRed: Boolean,
    size: Dp,
) {
    val sunColor = if (isNightRed) tint else Color(0xFFFBBF24)
    val rainColor = if (isNightRed) tint else Color(0xFF60A5FA)
    val cloudColor = tint

    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (weatherCode) {
            0 -> { // Clear
                if (isDay) drawSun(w * 0.5f, h * 0.5f, w * 0.22f, sunColor, stroke)
                else drawMoon(w, h, tint, stroke)
            }
            1, 2 -> { // Mainly clear / Partly cloudy
                if (isDay) {
                    drawSun(w * 0.36f, h * 0.36f, w * 0.15f, sunColor, stroke)
                }
                drawCloud(w * 0.54f, h * 0.62f, w * 0.36f, cloudColor, stroke)
            }
            3, 45, 48 -> { // Overcast / Fog
                drawCloud(w * 0.5f, h * 0.54f, w * 0.40f, cloudColor, stroke)
                if (weatherCode >= 45) {
                    drawLine(cloudColor.copy(alpha = 0.65f), Offset(w * 0.24f, h * 0.80f), Offset(w * 0.76f, h * 0.80f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)
                }
            }
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> { // Rain / Drizzle
                drawCloud(w * 0.5f, h * 0.44f, w * 0.38f, cloudColor, stroke)
                val sw = w * 0.075f
                drawLine(rainColor, Offset(w * 0.35f, h * 0.68f), Offset(w * 0.30f, h * 0.84f), sw, StrokeCap.Round)
                drawLine(rainColor, Offset(w * 0.52f, h * 0.68f), Offset(w * 0.47f, h * 0.86f), sw, StrokeCap.Round)
                drawLine(rainColor, Offset(w * 0.68f, h * 0.68f), Offset(w * 0.63f, h * 0.82f), sw, StrokeCap.Round)
            }
            71, 73, 75, 77, 85, 86 -> { // Snow
                drawCloud(w * 0.5f, h * 0.44f, w * 0.38f, cloudColor, stroke)
                val r = w * 0.045f
                drawCircle(rainColor, r, Offset(w * 0.34f, h * 0.76f))
                drawCircle(rainColor, r, Offset(w * 0.50f, h * 0.82f))
                drawCircle(rainColor, r, Offset(w * 0.66f, h * 0.76f))
            }
            95, 96, 99 -> { // Thunderstorm
                drawCloud(w * 0.5f, h * 0.40f, w * 0.38f, cloudColor, stroke)
                val bolt = Path().apply {
                    moveTo(w * 0.54f, h * 0.58f)
                    lineTo(w * 0.43f, h * 0.74f)
                    lineTo(w * 0.53f, h * 0.74f)
                    lineTo(w * 0.46f, h * 0.90f)
                }
                drawPath(bolt, sunColor, style = stroke)
            }
            else -> {
                if (isDay) drawSun(w * 0.5f, h * 0.5f, w * 0.22f, sunColor, stroke)
                else drawMoon(w, h, tint, stroke)
            }
        }
    }
}

private fun DrawScope.drawSun(cx: Float, cy: Float, r: Float, color: Color, stroke: Stroke) {
    drawCircle(color = color, radius = r, center = Offset(cx, cy), style = stroke)
    val inner = r * 1.45f
    val outer = r * 1.95f
    for (i in 0 until 8) {
        val angle = i * (PI / 4.0)
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        drawLine(
            color = color,
            start = Offset(cx + dx * inner, cy + dy * inner),
            end = Offset(cx + dx * outer, cy + dy * outer),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawMoon(w: Float, h: Float, color: Color, stroke: Stroke) {
    val path = Path().apply {
        addArc(
            oval = androidx.compose.ui.geometry.Rect(w * 0.24f, h * 0.22f, w * 0.76f, h * 0.78f),
            startAngleDegrees = 35f,
            sweepAngleDegrees = 250f,
        )
    }
    drawPath(path, color = color, style = stroke)
}

private fun DrawScope.drawCloud(cx: Float, cy: Float, radius: Float, color: Color, stroke: Stroke) {
    val left = cx - radius * 0.95f
    val right = cx + radius * 0.95f
    val bottom = cy + radius * 0.42f
    val path = Path().apply {
        moveTo(left + radius * 0.35f, bottom)
        lineTo(right - radius * 0.30f, bottom)
        cubicTo(
            right + radius * 0.12f, bottom,
            right + radius * 0.12f, bottom - radius * 0.65f,
            right - radius * 0.38f, bottom - radius * 0.62f,
        )
        cubicTo(
            cx + radius * 0.42f, cy - radius * 0.85f,
            cx - radius * 0.40f, cy - radius * 0.85f,
            left + radius * 0.38f, bottom - radius * 0.60f,
        )
        cubicTo(
            left - radius * 0.12f, bottom - radius * 0.60f,
            left - radius * 0.12f, bottom,
            left + radius * 0.35f, bottom,
        )
        close()
    }
    drawPath(path, color = color, style = stroke)
}

// ── Background Layer ─────────────────────────────────────────────────────────

@Composable
private fun ClockBackgroundLayer(
    bgMode: String,
    bgPreset: String,
    weatherCode: Int,
    isDay: Boolean,
    isNightRed: Boolean,
    bgBitmap: Bitmap?,
    bgBlurDp: Int,
    bgDim: Float,
) {
    if (isNightRed || bgMode == "black") {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        return
    }

    when (bgMode) {
        "photo" -> {
            if (bgBitmap != null) {
                Image(
                    bitmap = bgBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (bgBlurDp > 0) Modifier.blur(bgBlurDp.dp) else Modifier),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = bgDim.coerceIn(0f, 0.88f)))
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black))
            }
        }
        "weather_sky" -> {
            val colors = when {
                !isDay -> listOf(Color(0xFF040711), Color(0xFF0B132B), Color(0xFF050814))
                weatherCode in 51..99 -> listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF0B1120))
                weatherCode in 1..48 -> listOf(Color(0xFF132238), Color(0xFF1E3A5F), Color(0xFF0B1320))
                else -> listOf(Color(0xFF0C2340), Color(0xFF1D4E89), Color(0xFF091628))
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(colors))
                    .background(Color.Black.copy(alpha = bgDim * 0.65f))
            )
        }
        else -> { // "ambient"
            val colors = when (bgPreset) {
                "aurora" -> listOf(Color(0xFF041C2C), Color(0xFF0A3D3F), Color(0xFF07111A))
                "midnight" -> listOf(Color(0xFF080B18), Color(0xFF141B36), Color(0xFF05060D))
                "sunset" -> listOf(Color(0xFF2B1018), Color(0xFF4A1D1F), Color(0xFF0E090C))
                "rose" -> listOf(Color(0xFF260C1A), Color(0xFF3D132A), Color(0xFF0C060A))
                "forest" -> listOf(Color(0xFF071D14), Color(0xFF0E3323), Color(0xFF050F0A))
                else -> listOf(Color(0xFF261606), Color(0xFF3D2208), Color(0xFF0D0803)) // amber
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.radialGradient(colors))
                    .background(Color.Black.copy(alpha = bgDim * 0.55f))
            )
        }
    }
}

// ── Clean Edit Bar (Compact & Uncluttered) ───────────────────────────────────

@Composable
private fun MatrixClockEditBar(
    settings: SolenneSettings,
    activeBgMode: String,
    activeBgPreset: String,
    activeSurface: String,
    activeAccent: String,
    activeScale: Float,
    activeOpacity: Int,
    activeDepthEnabled: Boolean,
    showCalendarWidget: Boolean,
    showWeatherWidget: Boolean,
    onPreviewSettings: (SolenneSettings) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
    onPickBgPhoto: () -> Unit,
    onPickFgSnippet: () -> Unit,
    onClearFgSnippet: () -> Unit,
    onResetPosition: () -> Unit,
) {
    var tab by remember { mutableStateOf("clock") } // "clock" | "widgets" | "bg"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xEE111114))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Tab selector + Reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EditPill("Matrix Clock", tab == "clock") { tab = "clock" }
                EditPill("Widgets", tab == "widgets") { tab = "widgets" }
                EditPill("Background", tab == "bg") { tab = "bg" }
            }
            EditAction("Reset Pos", onResetPosition)
        }

        when (tab) {
            "clock" -> {
                // Color presets
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CLOCK_ACCENTS.forEach { (key, label) ->
                        EditPill(label, activeAccent == key) {
                            onCommitSettings(
                                settings.copy(
                                    clockAccentLocal = key,
                                    clockCustomHue = if (key == "custom") {
                                        if (settings.clockCustomHue >= 0f) settings.clockCustomHue else 36f
                                    } else -1f,
                                )
                            )
                        }
                    }
                }
                if (activeAccent == "custom") {
                    EditSliderRow(
                        label = "Hue",
                        value = if (settings.clockCustomHue >= 0f) settings.clockCustomHue else 36f,
                        range = 0f..360f,
                        valueText = "${(if (settings.clockCustomHue >= 0f) settings.clockCustomHue else 36f).roundToInt()}°",
                        onChange = { onPreviewSettings(settings.copy(clockAccentLocal = "custom", clockCustomHue = it)) },
                        onFinish = { onCommitSettings(settings.copy(clockAccentLocal = "custom", clockCustomHue = it)) },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        EditSliderRow(
                            label = "Size",
                            value = activeScale,
                            range = 0.55f..1.85f,
                            valueText = "${(activeScale * 100).roundToInt()}%",
                            onChange = { onPreviewSettings(settings.copy(clockScale = it)) },
                            onFinish = { onCommitSettings(settings.copy(clockScale = it)) },
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        EditSliderRow(
                            label = "Opacity",
                            value = activeOpacity.toFloat(),
                            range = 15f..100f,
                            valueText = "${activeOpacity}%",
                            onChange = { onPreviewSettings(settings.copy(clockOpacity = it.roundToInt())) },
                            onFinish = { onCommitSettings(settings.copy(clockOpacity = it.roundToInt())) },
                        )
                    }
                }
            }

            "widgets" -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EditPill("Calendar (md-01)", showCalendarWidget) {
                        onCommitSettings(settings.copy(clockShowDate = !showCalendarWidget))
                    }
                    EditPill("Weather (md-02)", showWeatherWidget) {
                        onCommitSettings(settings.copy(clockShowWeather = !showWeatherWidget))
                    }
                    EditPill("Now Playing", settings.clockShowNowPlayingLocal) {
                        onCommitSettings(settings.copy(clockShowNowPlayingLocal = !settings.clockShowNowPlayingLocal))
                    }
                    EditPill("Night Red", settings.clockNightRedLocal) {
                        onCommitSettings(settings.copy(clockNightRedLocal = !settings.clockNightRedLocal))
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WIDGET_SURFACES.forEach { (key, label) ->
                        EditPill(label, activeSurface == key) {
                            onCommitSettings(settings.copy(clockDigitStyleLocal = key))
                        }
                    }
                }
            }

            "bg" -> {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CLOCK_BG_MODES.forEach { (key, label) ->
                        EditPill(label, activeBgMode == key) {
                            onCommitSettings(settings.copy(clockBgModeLocal = key))
                        }
                    }
                }
                if (activeBgMode == "ambient") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CLOCK_BG_PRESETS.forEach { (key, label) ->
                            EditPill(label, activeBgPreset == key) {
                                onCommitSettings(settings.copy(clockBgPresetLocal = key))
                            }
                        }
                    }
                }
                if (activeBgMode == "photo") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EditAction("Pick Photo", onPickBgPhoto)
                        EditPill("Depth Behind", activeDepthEnabled) {
                            onCommitSettings(settings.copy(clockDepthEnabled = !activeDepthEnabled))
                        }
                        EditAction("PNG Snippet", onPickFgSnippet)
                        if (activeDepthEnabled) {
                            EditAction("Clear PNG", onClearFgSnippet)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditPill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) Color.White else Color.White.copy(alpha = 0.09f))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = if (active) Color.Black else Color.White.copy(alpha = 0.82f),
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun EditAction(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun EditSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
    onFinish: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(46.dp),
        )
        Slider(
            value = local.coerceIn(range.start, range.endInclusive),
            onValueChange = {
                local = it
                onChange(it)
            },
            onValueChangeFinished = { onFinish(local) },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp),
        )
        Text(
            text = valueText,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(36.dp),
            textAlign = TextAlign.End,
        )
    }
}
