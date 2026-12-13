package com.solenne.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// Solenne Faces — Simple 3-Part Lock-Screen Editor
//   Step 1: Edit mode, drag + centre snap, curved stretch handle, pinch, multi-face swipe
//   Step 2: Background (3 gradient presets, custom 2-3 colour + angle, pure black,
//           custom photo with pinch-to-crop & swipe filters, blurred album art fallback,
//           Blur & Dim sliders)
// ─────────────────────────────────────────────────────────────────────────────

private data class SimpleClockRect(
    val xFrac: Float,
    val yFrac: Float,
    val wFrac: Float,
    val hFrac: Float,
)

private data class SimpleGradientPreset(
    val id: String,
    val name: String,
    val colors: List<Color>,
)

private val FACE_GRADIENT_PRESETS = listOf(
    SimpleGradientPreset(
        id = "midnight",
        name = "Midnight",
        colors = listOf(Color(0xFF0D1426), Color(0xFF1A2540), Color(0xFF101524), Color(0xFF070910)),
    ),
    SimpleGradientPreset(
        id = "aurora",
        name = "Aurora",
        colors = listOf(Color(0xFF0A1D24), Color(0xFF12333D), Color(0xFF1A1C33), Color(0xFF080A12)),
    ),
    SimpleGradientPreset(
        id = "ember",
        name = "Ember",
        colors = listOf(Color(0xFF241312), Color(0xFF381E1A), Color(0xFF1A1116), Color(0xFF0A0709)),
    ),
)

private val BG_CUSTOM_SWATCHES = listOf(
    0xFF0F172AL, // Slate
    0xFF1D4ED8L, // Cobalt
    0xFF0F766EL, // Teal
    0xFF15803DL, // Forest
    0xFF6D28D9L, // Violet
    0xFFBE185DL, // Berry
    0xFFB91C1CL, // Crimson
    0xFFC2410CL, // Burnt Orange
    0xFFCA8A04L, // Ochre
    0xFF090A0FL, // Obsidian
)

private val PHOTO_FILTERS = listOf(
    "none" to "Original",
    "mono" to "Mono",
    "warm" to "Warm",
    "cool" to "Cool",
    "vivid" to "Vivid",
    "matte" to "Matte",
)

private data class SimpleFaceBackground(
    val mode: String = "gradient", // "gradient", "custom_gradient", "pure_black", "photo", "album_art"
    val presetId: String = "midnight",
    val customColor1Hex: Long = 0xFF1D4ED8L,
    val customColor2Hex: Long = 0xFF6D28D9L,
    val customColor3Hex: Long? = null,
    val customAngleDeg: Float = 135f,
    val photoPath: String? = null,
    val photoScale: Float = 1.0f,
    val photoOffsetX: Float = 0.0f,
    val photoOffsetY: Float = 0.0f,
    val photoFilter: String = "none",
    val blurDp: Float = 0f,
    val dimAlpha: Float = 0.14f,
)

private data class SimpleFaceItem(
    val id: String,
    val name: String,
    val bg: SimpleFaceBackground = SimpleFaceBackground(),
    val portrait: SimpleClockRect = SimpleClockRect(xFrac = 0.50f, yFrac = 0.34f, wFrac = 0.78f, hFrac = 0.24f),
    val landscape: SimpleClockRect = SimpleClockRect(xFrac = 0.50f, yFrac = 0.48f, wFrac = 0.58f, hFrac = 0.44f),
) {
    fun rectFor(isLandscape: Boolean): SimpleClockRect = if (isLandscape) landscape else portrait
    fun withRect(isLandscape: Boolean, rect: SimpleClockRect): SimpleFaceItem =
        if (isLandscape) copy(landscape = rect) else copy(portrait = rect)
}

private data class SimpleFaceCollection(
    val activeFaceId: String,
    val faces: List<SimpleFaceItem>,
)

private object SimpleFacesJsonStore {
    private const val FILE_NAME = "solenne_faces_clean_v1.json"

    fun defaultCollection(): SimpleFaceCollection {
        val f1 = SimpleFaceItem(id = "face_midnight", name = "Midnight", bg = SimpleFaceBackground(mode = "gradient", presetId = "midnight"))
        val f2 = SimpleFaceItem(id = "face_aurora", name = "Aurora", bg = SimpleFaceBackground(mode = "gradient", presetId = "aurora"))
        return SimpleFaceCollection(activeFaceId = f1.id, faces = listOf(f1, f2))
    }

    fun load(context: Context): SimpleFaceCollection {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return defaultCollection()
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("faces") ?: return defaultCollection()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pObj = o.optJSONObject("portrait")
                    val lObj = o.optJSONObject("landscape")
                    val bgObj = o.optJSONObject("bg")
                    val legacyPreset = o.optString("bgPresetId", "midnight")
                    val bg = if (bgObj != null) {
                        SimpleFaceBackground(
                            mode = bgObj.optString("mode", "gradient"),
                            presetId = bgObj.optString("presetId", legacyPreset),
                            customColor1Hex = bgObj.optLong("c1", 0xFF1D4ED8L),
                            customColor2Hex = bgObj.optLong("c2", 0xFF6D28D9L),
                            customColor3Hex = if (bgObj.isNull("c3")) null else bgObj.optLong("c3"),
                            customAngleDeg = bgObj.optDouble("angle", 135.0).toFloat().coerceIn(0f, 360f),
                            photoPath = bgObj.optString("photoPath").takeIf { it.isNotBlank() },
                            photoScale = bgObj.optDouble("photoScale", 1.0).toFloat().coerceIn(1.0f, 3.5f),
                            photoOffsetX = bgObj.optDouble("photoOffX", 0.0).toFloat().coerceIn(-0.6f, 0.6f),
                            photoOffsetY = bgObj.optDouble("photoOffY", 0.0).toFloat().coerceIn(-0.6f, 0.6f),
                            photoFilter = bgObj.optString("photoFilter", "none"),
                            blurDp = bgObj.optDouble("blurDp", 0.0).toFloat().coerceIn(0f, 28f),
                            dimAlpha = bgObj.optDouble("dimAlpha", 0.14).toFloat().coerceIn(0f, 0.85f),
                        )
                    } else {
                        SimpleFaceBackground(mode = "gradient", presetId = legacyPreset)
                    }
                    add(
                        SimpleFaceItem(
                            id = o.optString("id").ifBlank { "face_${UUID.randomUUID().toString().take(8)}" },
                            name = o.optString("name").ifBlank { "Face ${i + 1}" },
                            bg = bg,
                            portrait = parseRect(pObj, 0.50f, 0.34f, 0.78f, 0.24f),
                            landscape = parseRect(lObj, 0.50f, 0.48f, 0.58f, 0.44f),
                        ),
                    )
                }
            }
            if (list.isEmpty()) defaultCollection()
            else {
                val activeId = root.optString("activeFaceId").takeIf { id -> list.any { it.id == id } } ?: list.first().id
                SimpleFaceCollection(activeFaceId = activeId, faces = list)
            }
        } catch (_: Exception) {
            defaultCollection()
        }
    }

    fun save(context: Context, doc: SimpleFaceCollection) {
        try {
            val arr = JSONArray()
            doc.faces.forEach { f ->
                arr.put(
                    JSONObject().apply {
                        put("id", f.id)
                        put("name", f.name)
                        put("bgPresetId", f.bg.presetId)
                        put(
                            "bg",
                            JSONObject().apply {
                                put("mode", f.bg.mode)
                                put("presetId", f.bg.presetId)
                                put("c1", f.bg.customColor1Hex)
                                put("c2", f.bg.customColor2Hex)
                                if (f.bg.customColor3Hex != null) put("c3", f.bg.customColor3Hex) else put("c3", JSONObject.NULL)
                                put("angle", f.bg.customAngleDeg.toDouble())
                                put("photoPath", f.bg.photoPath ?: "")
                                put("photoScale", f.bg.photoScale.toDouble())
                                put("photoOffX", f.bg.photoOffsetX.toDouble())
                                put("photoOffY", f.bg.photoOffsetY.toDouble())
                                put("photoFilter", f.bg.photoFilter)
                                put("blurDp", f.bg.blurDp.toDouble())
                                put("dimAlpha", f.bg.dimAlpha.toDouble())
                            },
                        )
                        put("portrait", rectToJson(f.portrait))
                        put("landscape", rectToJson(f.landscape))
                    },
                )
            }
            val root = JSONObject().apply {
                put("version", 2)
                put("activeFaceId", doc.activeFaceId)
                put("faces", arr)
            }
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            val dst = File(context.filesDir, FILE_NAME)
            tmp.writeText(root.toString())
            tmp.renameTo(dst)
        } catch (_: Exception) {
        }
    }

    fun copyPhotoToAppStorage(context: Context, uri: Uri): String? {
        return try {
            val dir = File(context.filesDir, "face_photos").apply { mkdirs() }
            val dst = File(dir, "photo_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dst).use { out -> input.copyTo(out) }
            } ?: return null
            dst.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun decodeSampledBitmap(path: String, maxDim: Int = 1280): Bitmap? {
        return try {
            val file = File(path)
            if (!file.exists()) return null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val dec = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, dec)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseRect(o: JSONObject?, dx: Float, dy: Float, dw: Float, dh: Float): SimpleClockRect {
        if (o == null) return SimpleClockRect(dx, dy, dw, dh)
        return SimpleClockRect(
            xFrac = o.optDouble("x", dx.toDouble()).toFloat().coerceIn(0.14f, 0.86f),
            yFrac = o.optDouble("y", dy.toDouble()).toFloat().coerceIn(0.10f, 0.90f),
            wFrac = o.optDouble("w", dw.toDouble()).toFloat().coerceIn(0.24f, 0.94f),
            hFrac = o.optDouble("h", dh.toDouble()).toFloat().coerceIn(0.11f, 0.82f),
        )
    }

    private fun rectToJson(r: SimpleClockRect): JSONObject = JSONObject().apply {
        put("x", r.xFrac.toDouble())
        put("y", r.yFrac.toDouble())
        put("w", r.wFrac.toDouble())
        put("h", r.hFrac.toDouble())
    }
}

private fun photoFilterColorMatrix(filterId: String): ColorFilter? {
    return when (filterId) {
        "mono" -> ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        "warm" -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    1.12f, 0f, 0f, 0f, 10f,
                    0f, 1.03f, 0f, 0f, 4f,
                    0f, 0f, 0.88f, 0f, -6f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        "cool" -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0.90f, 0f, 0f, 0f, -6f,
                    0f, 1.02f, 0f, 0f, 2f,
                    0f, 0f, 1.15f, 0f, 12f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        "vivid" -> ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.38f) })
        "matte" -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0.92f, 0f, 0f, 0f, 16f,
                    0f, 0.92f, 0f, 0f, 16f,
                    0f, 0f, 0.94f, 0f, 18f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        else -> null
    }
}

private enum class EditBottomTab {
    NONE,
    BACKGROUND,
    CLOCK,
    FONT,
}

private fun clampSafe(value: Float, lo: Float, hi: Float): Float =
    if (lo >= hi) (lo + hi) * 0.5f else value.coerceIn(lo, hi)

@Composable
fun SolenneFacesPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    onPreviewSettings: (SolenneSettings) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
    onPlayPause: () -> Unit,
    onSetNightDimmed: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onEditModeChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var collection by remember { mutableStateOf(SimpleFacesJsonStore.defaultCollection()) }
    LaunchedEffect(Unit) {
        collection = withContext(Dispatchers.IO) { SimpleFacesJsonStore.load(context) }
    }

    fun persist(next: SimpleFaceCollection) {
        collection = next
        scope.launch(Dispatchers.IO) { SimpleFacesJsonStore.save(context, next) }
    }

    val faces = collection.faces.ifEmpty { SimpleFacesJsonStore.defaultCollection().faces }
    val activeIdx = faces.indexOfFirst { it.id == collection.activeFaceId }.let { if (it >= 0) it else 0 }
    val savedActiveFace = faces[activeIdx]

    var isEditing by remember { mutableStateOf(false) }
    var draftFace by remember(savedActiveFace.id) { mutableStateOf(savedActiveFace) }
    var activeTab by remember { mutableStateOf(EditBottomTab.NONE) }

    // Swipe-view switcher strip (outside edit mode: switch, add, or delete faces)
    var showSwipeStrip by remember { mutableStateOf(false) }
    var swipeDir by remember { mutableIntStateOf(1) }

    // Transient filter toast when swiping photo filters
    var filterToast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(filterToast) {
        if (filterToast != null) {
            delay(1200L)
            filterToast = null
        }
    }

    // Photo picker launcher
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    SimpleFacesJsonStore.copyPhotoToAppStorage(context, uri)
                }
                if (savedPath != null) {
                    draftFace = draftFace.copy(
                        bg = draftFace.bg.copy(
                            mode = "photo",
                            photoPath = savedPath,
                            photoScale = 1.0f,
                            photoOffsetX = 0.0f,
                            photoOffsetY = 0.0f,
                            photoFilter = "none",
                        ),
                    )
                }
            }
        }
    }

    LaunchedEffect(showSwipeStrip, activeIdx, isEditing) {
        if (showSwipeStrip && !isEditing) {
            delay(3600L)
            showSwipeStrip = false
        }
    }

    LaunchedEffect(isEditing) {
        onEditModeChanged(isEditing)
        onSetNightDimmed(false)
        if (isEditing) showSwipeStrip = false
    }
    DisposableEffect(Unit) {
        onDispose { onEditModeChanged(false) }
    }

    fun switchFace(delta: Int) {
        if (faces.size > 1) {
            swipeDir = if (delta >= 0) 1 else -1
            val nextIdx = (activeIdx + delta + faces.size) % faces.size
            persist(collection.copy(activeFaceId = faces[nextIdx].id))
        }
        showSwipeStrip = true
    }

    fun addNewFace() {
        val nextPreset = FACE_GRADIENT_PRESETS[faces.size % FACE_GRADIENT_PRESETS.size]
        val newFace = SimpleFaceItem(
            id = "face_${UUID.randomUUID().toString().take(8)}",
            name = "${nextPreset.name} ${faces.size + 1}",
            bg = SimpleFaceBackground(mode = "gradient", presetId = nextPreset.id),
        )
        swipeDir = 1
        persist(collection.copy(activeFaceId = newFace.id, faces = faces + newFace))
        showSwipeStrip = true
    }

    fun deleteActiveFace() {
        if (faces.size <= 1) return
        val remaining = faces.filterNot { it.id == savedActiveFace.id }
        val nextIdx = activeIdx.coerceAtMost(remaining.lastIndex)
        swipeDir = -1
        persist(collection.copy(activeFaceId = remaining[nextIdx].id, faces = remaining))
        showSwipeStrip = true
    }

    // 1-second clock ticker
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            val nextDelay = 1000L - (nowMs % 1000L)
            delay(nextDelay.coerceIn(80L, 1000L))
        }
    }

    val cal = remember(nowMs / 1000L) {
        Calendar.getInstance().apply { timeInMillis = nowMs }
    }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    val use24h = ui.syncedWeather?.clock24h ?: settings.clock24Hour
    val displayHour = if (use24h) hour24 else {
        val h12 = hour24 % 12
        if (h12 == 0) 12 else h12
    }

    // Smooth shrink into Edit Mode (and lift smoothly when a bottom sheet is open so face stays visible)
    val frameScale by animateFloatAsState(
        targetValue = when {
            isEditing && activeTab != EditBottomTab.NONE -> 0.78f
            isEditing -> 0.90f
            else -> 1.0f
        },
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "face_frame_scale",
    )
    val frameCornerDp by animateFloatAsState(
        targetValue = if (isEditing) 28f else 0f,
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "face_frame_corner",
    )

    var showCenterSnapX by remember { mutableStateOf(false) }
    var showCenterSnapY by remember { mutableStateOf(false) }
    var verticalDragAcc by remember { mutableFloatStateOf(0f) }

    val displayedFace = if (isEditing) draftFace else savedActiveFace
    val curDraft by rememberUpdatedState(draftFace)

    // Decode current face's custom photo bitmap asynchronously (cached by path)
    val activePhotoPath = displayedFace.bg.photoPath
    val photoBitmap by produceState<Bitmap?>(initialValue = null, key1 = activePhotoPath) {
        value = if (activePhotoPath != null) {
            withContext(Dispatchers.IO) { SimpleFacesJsonStore.decodeSampledBitmap(activePhotoPath, 1280) }
        } else null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040508)),
    ) {
        // ── Main Face Canvas ──
        AnimatedContent(
            targetState = displayedFace.id,
            transitionSpec = {
                val offset = if (swipeDir >= 0) 32 else -32
                (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(240, easing = FastOutSlowInEasing)) { offset }) togetherWith
                    (fadeOut(tween(170, easing = FastOutSlowInEasing)) +
                        slideOutVertically(tween(170, easing = FastOutSlowInEasing)) { -offset })
            },
            label = "face_switch_anim",
            modifier = Modifier.fillMaxSize(),
        ) { targetFaceId ->
            val face = if (isEditing) draftFace else (faces.firstOrNull { it.id == targetFaceId } ?: savedActiveFace)
            val rect = face.rectFor(isLandscape)
            val curRect by rememberUpdatedState(rect)

            val facePhotoBmp by produceState<Bitmap?>(initialValue = photoBitmap, key1 = face.bg.photoPath) {
                value = if (face.bg.photoPath == activePhotoPath && photoBitmap != null) {
                    photoBitmap
                } else if (face.bg.photoPath != null) {
                    withContext(Dispatchers.IO) { SimpleFacesJsonStore.decodeSampledBitmap(face.bg.photoPath, 1280) }
                } else null
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = frameScale
                        scaleY = frameScale
                        if (isEditing && activeTab != EditBottomTab.NONE) {
                            translationY = -size.height * 0.11f
                        }
                    }
                    .clip(RoundedCornerShape(frameCornerDp.dp))
                    .then(
                        if (isEditing) {
                            Modifier.border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(frameCornerDp.dp),
                            )
                        } else {
                            Modifier
                        }
                    )
                    .pointerInput(isEditing, faces.size, activeIdx) {
                        if (!isEditing) {
                            detectVerticalDragGestures(
                                onDragStart = { verticalDragAcc = 0f },
                                onDragEnd = {
                                    if (verticalDragAcc <= -65f) switchFace(1)
                                    else if (verticalDragAcc >= 65f) switchFace(-1)
                                    verticalDragAcc = 0f
                                },
                                onDragCancel = { verticalDragAcc = 0f },
                                onVerticalDrag = { _, dragAmount -> verticalDragAcc += dragAmount },
                            )
                        }
                    }
                    .pointerInput(isEditing, savedActiveFace) {
                        if (!isEditing) {
                            detectTapGestures(
                                onLongPress = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draftFace = savedActiveFace
                                    activeTab = EditBottomTab.NONE
                                    isEditing = true
                                },
                            )
                        }
                    },
            ) {
                val canvasW = maxWidth
                val canvasH = maxHeight
                val canvasWPx = with(density) { canvasW.toPx().coerceAtLeast(1f) }
                val canvasHPx = with(density) { canvasH.toPx().coerceAtLeast(1f) }

                // 1. Live Background Layer (with direct pinch-to-crop/position & swipe-for-filters when Photo is active in Edit Mode)
                val bgGestureModifier = if (isEditing) {
                    Modifier.pointerInput(face.bg.mode, face.bg.photoPath) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val isPhotoReady = curDraft.bg.mode == "photo" && curDraft.bg.photoPath != null
                            var moved = false
                            var isMulti = false
                            var swipeAccX = 0f
                            var pScale = curDraft.bg.photoScale
                            var pOffX = curDraft.bg.photoOffsetX
                            var pOffY = curDraft.bg.photoOffsetY

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                if (isPhotoReady && pressed.size >= 2) {
                                    isMulti = true
                                    moved = true
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (abs(zoom - 1f) > 0.002f || pan != Offset.Zero) {
                                        pScale = (pScale * zoom).coerceIn(1.0f, 3.5f)
                                        val maxOff = ((pScale - 1f) * 0.5f).coerceIn(0f, 0.55f)
                                        pOffX = clampSafe(pOffX + pan.x / canvasWPx, -maxOff, maxOff)
                                        pOffY = clampSafe(pOffY + pan.y / canvasHPx, -maxOff, maxOff)
                                        draftFace = curDraft.copy(
                                            bg = curDraft.bg.copy(
                                                photoScale = pScale,
                                                photoOffsetX = pOffX,
                                                photoOffsetY = pOffY,
                                            ),
                                        )
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (!isMulti) {
                                    val ch = pressed.first()
                                    val d = ch.positionChange()
                                    if (d.getDistance() > 2f) {
                                        moved = true
                                        if (isPhotoReady) {
                                            ch.consume()
                                            if (pScale > 1.08f) {
                                                // Zoomed in: 1-finger pan positions photo smoothly
                                                val maxOff = ((pScale - 1f) * 0.5f).coerceIn(0f, 0.55f)
                                                pOffX = clampSafe(pOffX + d.x / canvasWPx, -maxOff, maxOff)
                                                pOffY = clampSafe(pOffY + d.y / canvasHPx, -maxOff, maxOff)
                                                draftFace = curDraft.copy(
                                                    bg = curDraft.bg.copy(
                                                        photoOffsetX = pOffX,
                                                        photoOffsetY = pOffY,
                                                    ),
                                                )
                                            } else {
                                                swipeAccX += d.x
                                            }
                                        }
                                    }
                                }
                            }

                            if (!moved && activeTab != EditBottomTab.NONE) {
                                activeTab = EditBottomTab.NONE
                            } else if (isPhotoReady && !isMulti && pScale <= 1.08f && abs(swipeAccX) > 65f) {
                                val delta = if (swipeAccX < 0f) 1 else -1
                                val curIdx = PHOTO_FILTERS.indexOfFirst { it.first == curDraft.bg.photoFilter }.let { if (it >= 0) it else 0 }
                                val next = PHOTO_FILTERS[(curIdx + delta + PHOTO_FILTERS.size) % PHOTO_FILTERS.size]
                                draftFace = curDraft.copy(bg = curDraft.bg.copy(photoFilter = next.first))
                                filterToast = next.second
                            }
                        }
                    }
                } else {
                    Modifier
                }

                FaceBackgroundSurface(
                    bg = face.bg,
                    photoBitmap = facePhotoBmp,
                    albumArtBitmap = ui.displayArt,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(bgGestureModifier),
                )

                // 2. Thin Centre Snap Guides (visible only while snapping during drag)
                if (isEditing && (showCenterSnapX || showCenterSnapY)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                        if (showCenterSnapX) {
                            val cx = size.width * 0.5f
                            drawLine(Color.White.copy(alpha = 0.78f), Offset(cx, 0f), Offset(cx, size.height), 1.4f, pathEffect = dash)
                        }
                        if (showCenterSnapY) {
                            val cy = size.height * 0.5f
                            drawLine(Color.White.copy(alpha = 0.78f), Offset(0f, cy), Offset(size.width, cy), 1.4f, pathEffect = dash)
                        }
                    }
                }

                // 3. The One Digital Clock (1:1 Drag + Centre Snap + 2-Finger Pinch + Curved Corner Stretch Handle)
                val wDp = canvasW * rect.wFrac
                val hDp = canvasH * rect.hFrac
                val leftDp = (canvasW * rect.xFrac) - (wDp * 0.5f)
                val topDp = (canvasH * rect.yFrac) - (hDp * 0.5f)
                val handlePad = 22.dp

                Box(
                    modifier = Modifier
                        .offset(x = leftDp - handlePad, y = topDp - handlePad)
                        .size(width = wDp + handlePad * 2, height = hDp + handlePad * 2),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(handlePad)
                            .then(
                                if (isEditing) {
                                    Modifier
                                        .border(
                                            width = 1.3.dp,
                                            color = Color.White.copy(alpha = 0.82f),
                                            shape = RoundedCornerShape(18.dp),
                                        )
                                        .pointerInput(isLandscape) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                down.consume()

                                                val startR = curRect
                                                var mode = 0
                                                var accDx = 0f
                                                var accDy = 0f
                                                var pinchW = startR.wFrac
                                                var pinchH = startR.hFrac
                                                var snappedX = false
                                                var snappedY = false

                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val pressed = event.changes.filter { it.pressed }
                                                    if (pressed.isEmpty()) break

                                                    if (pressed.size >= 2) {
                                                        if (mode != 2) {
                                                            mode = 2
                                                            showCenterSnapX = false
                                                            showCenterSnapY = false
                                                            val rNow = curRect
                                                            pinchW = rNow.wFrac
                                                            pinchH = rNow.hFrac
                                                        }
                                                        val zoom = event.calculateZoom()
                                                        if (abs(zoom - 1f) > 0.002f) {
                                                            val rNow = curRect
                                                            val minFactor = maxOf(0.24f / pinchW, 0.11f / pinchH)
                                                            val maxFactor = minOf(0.94f / pinchW, 0.82f / pinchH)
                                                            val factor = clampSafe(zoom, minFactor, maxFactor)
                                                            pinchW = clampSafe(pinchW * factor, 0.24f, 0.94f)
                                                            pinchH = clampSafe(pinchH * factor, 0.11f, 0.82f)
                                                            val halfW = pinchW * 0.5f
                                                            val halfH = pinchH * 0.5f
                                                            val cx = clampSafe(rNow.xFrac, halfW + 0.03f, 1f - halfW - 0.03f)
                                                            val cy = clampSafe(rNow.yFrac, halfH + 0.03f, 1f - halfH - 0.03f)
                                                            draftFace = curDraft.withRect(
                                                                isLandscape,
                                                                SimpleClockRect(cx, cy, pinchW, pinchH),
                                                            )
                                                        }
                                                        event.changes.forEach { it.consume() }
                                                    } else if (mode != 2) {
                                                        val change = pressed.first()
                                                        val delta = change.positionChange()
                                                        if (delta != Offset.Zero) {
                                                            mode = 1
                                                            change.consume()
                                                            accDx += delta.x
                                                            accDy += delta.y

                                                            val rNow = curRect
                                                            val halfW = rNow.wFrac * 0.5f
                                                            val halfH = rNow.hFrac * 0.5f
                                                            var nx = clampSafe(startR.xFrac + accDx / canvasWPx, halfW + 0.03f, 1f - halfW - 0.03f)
                                                            var ny = clampSafe(startR.yFrac + accDy / canvasHPx, halfH + 0.03f, 1f - halfH - 0.03f)

                                                            val hitX = abs(nx - 0.50f) <= 0.022f
                                                            val hitY = abs(ny - 0.50f) <= 0.022f
                                                            if (hitX) nx = 0.50f
                                                            if (hitY) ny = 0.50f

                                                            if ((hitX && !snappedX) || (hitY && !snappedY)) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                            snappedX = hitX
                                                            snappedY = hitY
                                                            showCenterSnapX = hitX
                                                            showCenterSnapY = hitY

                                                            draftFace = curDraft.withRect(
                                                                isLandscape,
                                                                rNow.copy(xFrac = nx, yFrac = ny),
                                                            )
                                                        }
                                                    }
                                                }
                                                showCenterSnapX = false
                                                showCenterSnapY = false
                                            }
                                        }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        StretchVectorDigitalClock(
                            hour = displayHour,
                            minute = minute,
                            color = Color(0xFFF6F7FB),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // Single curved corner handle (bottom-right, 56dp unclipped hit area)
                    if (isEditing) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(56.dp)
                                .pointerInput(isLandscape) {
                                    var initW = 0f
                                    var initH = 0f
                                    var anchorLeft = 0f
                                    var anchorTop = 0f
                                    var accDx = 0f
                                    var accDy = 0f

                                    detectDragGestures(
                                        onDragStart = {
                                            val r = curRect
                                            initW = r.wFrac
                                            initH = r.hFrac
                                            anchorLeft = r.xFrac - r.wFrac * 0.5f
                                            anchorTop = r.yFrac - r.hFrac * 0.5f
                                            accDx = 0f
                                            accDy = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            accDx += dragAmount.x
                                            accDy += dragAmount.y

                                            val maxW = (0.97f - anchorLeft).coerceIn(0.24f, 0.94f)
                                            val maxH = (0.95f - anchorTop).coerceIn(0.11f, 0.82f)
                                            val newW = clampSafe(initW + accDx / canvasWPx, 0.24f, maxW)
                                            val newH = clampSafe(initH + accDy / canvasHPx, 0.11f, maxH)
                                            val newX = anchorLeft + newW * 0.5f
                                            val newY = anchorTop + newH * 0.5f

                                            draftFace = curDraft.withRect(
                                                isLandscape,
                                                SimpleClockRect(newX, newY, newW, newH),
                                            )
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.size(28.dp)) {
                                val arc = Path().apply {
                                    moveTo(size.width * 0.84f, size.height * 0.16f)
                                    lineTo(size.width * 0.84f, size.height * 0.50f)
                                    quadraticBezierTo(
                                        size.width * 0.84f,
                                        size.height * 0.84f,
                                        size.width * 0.50f,
                                        size.height * 0.84f,
                                    )
                                    lineTo(size.width * 0.16f, size.height * 0.84f)
                                }
                                drawPath(
                                    path = arc,
                                    color = Color.Black.copy(alpha = 0.52f),
                                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round),
                                )
                                drawPath(
                                    path = arc,
                                    color = Color.White,
                                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                        }
                    }
                }

                // Transient filter pill when swiping filters on custom photo
                AnimatedVisibility(
                    visible = filterToast != null,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(240)),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Text(
                        text = filterToast ?: "",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xCC0D1017))
                            .border(0.6.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    )
                }
            }
        }

        // ── Swipe-View Face Switcher Strip (outside edit mode: switch, add, or delete faces) ──
        AnimatedVisibility(
            visible = !isEditing && showSwipeStrip,
            enter = fadeIn(tween(180)) + slideInVertically { 24 },
            exit = fadeOut(tween(180)) + slideOutVertically { 24 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp, start = 16.dp, end = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xD910131A))
                    .border(0.7.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = savedActiveFace.name,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    faces.forEachIndexed { idx, _ ->
                        val active = idx == activeIdx
                        Box(
                            modifier = Modifier
                                .size(if (active) 7.dp else 5.dp)
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color.White.copy(alpha = 0.30f)),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(0.7.dp)
                        .height(14.dp)
                        .background(Color.White.copy(alpha = 0.16f)),
                )
                Text(
                    text = "+ Add",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable { addNewFace() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                if (faces.size > 1) {
                    Text(
                        text = "Delete",
                        color = Color(0xFFFF6B63),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { deleteActiveFace() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // ── Edit Mode Top Bar: ONLY Cancel (top-left) and Done (top-right) ──
        AnimatedVisibility(
            visible = isEditing,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Cancel",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC13161E))
                        .border(0.7.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable {
                            showCenterSnapX = false
                            showCenterSnapY = false
                            activeTab = EditBottomTab.NONE
                            draftFace = savedActiveFace
                            isEditing = false
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )

                Text(
                    text = "Done",
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            showCenterSnapX = false
                            showCenterSnapY = false
                            activeTab = EditBottomTab.NONE
                            val nextFaces = faces.map { if (it.id == draftFace.id) draftFace else it }
                            persist(collection.copy(faces = nextFaces))
                            isEditing = false
                        }
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }

        // ── Edit Mode Bottom Bar: ONLY Background, Clock, Font ──
        AnimatedVisibility(
            visible = isEditing && activeTab == EditBottomTab.NONE,
            enter = fadeIn(tween(180)) + slideInVertically { 24 },
            exit = fadeOut(tween(140)) + slideOutVertically { 24 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditBottomButton("Background") { activeTab = EditBottomTab.BACKGROUND }
                EditBottomButton("Clock") { activeTab = EditBottomTab.CLOCK }
                EditBottomButton("Font") { activeTab = EditBottomTab.FONT }
            }
        }

        // ── Single Bottom Sheet (face stays clearly visible above it) ──
        AnimatedVisibility(
            visible = isEditing && activeTab != EditBottomTab.NONE,
            enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            when (activeTab) {
                EditBottomTab.BACKGROUND -> {
                    BackgroundPickerSheet(
                        bg = draftFace.bg,
                        photoBitmap = photoBitmap,
                        albumArtBitmap = ui.displayArt,
                        onUpdateBg = { nextBg -> draftFace = draftFace.copy(bg = nextBg) },
                        onPickPhoto = { photoPicker.launch("image/*") },
                        onClose = { activeTab = EditBottomTab.NONE },
                    )
                }
                EditBottomTab.CLOCK, EditBottomTab.FONT -> {
                    val (title, subtitle) = if (activeTab == EditBottomTab.CLOCK) {
                        "Clock" to "Arrives in Step 3 (styles, colour row, opacity & toggles)."
                    } else {
                        "Font" to "Arrives in Step 4 (.ttf/.otf fonts, import, weight & spacing)."
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xEE11141C))
                            .border(0.7.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Close",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.5.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .clickable { activeTab = EditBottomTab.NONE }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                        Text(subtitle, color = Color.White.copy(alpha = 0.62f), fontSize = 12.5.sp)
                    }
                }
                EditBottomTab.NONE -> {}
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Part 1: Background Rendering & Sheet
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun FaceBackgroundSurface(
    bg: SimpleFaceBackground,
    photoBitmap: Bitmap?,
    albumArtBitmap: Bitmap?,
    modifier: Modifier = Modifier,
) {
    val blurMod = if (bg.mode != "pure_black" && bg.blurDp > 0.5f) {
        Modifier.blur(bg.blurDp.dp)
    } else {
        Modifier
    }

    Box(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize().then(blurMod)) {
            when (bg.mode) {
                "pure_black" -> {
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                }
                "custom_gradient" -> {
                    val cols = buildList {
                        add(Color(bg.customColor1Hex))
                        add(Color(bg.customColor2Hex))
                        if (bg.customColor3Hex != null) add(Color(bg.customColor3Hex))
                    }
                    AngledGradientBox(colors = cols, angleDeg = bg.customAngleDeg, modifier = Modifier.fillMaxSize())
                }
                "photo" -> {
                    if (photoBitmap != null) {
                        Image(
                            bitmap = photoBitmap.asImageBitmap(),
                            contentDescription = "Face Photo",
                            contentScale = ContentScale.Crop,
                            colorFilter = photoFilterColorMatrix(bg.photoFilter),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = bg.photoScale
                                    scaleY = bg.photoScale
                                    translationX = bg.photoOffsetX * size.width
                                    translationY = bg.photoOffsetY * size.height
                                },
                        )
                    } else {
                        val preset = FACE_GRADIENT_PRESETS.firstOrNull { it.id == bg.presetId } ?: FACE_GRADIENT_PRESETS.first()
                        AngledGradientBox(colors = preset.colors, angleDeg = 135f, modifier = Modifier.fillMaxSize())
                    }
                }
                "album_art" -> {
                    Crossfade(
                        targetState = albumArtBitmap,
                        animationSpec = tween(420, easing = FastOutSlowInEasing),
                        label = "face_album_art_bg",
                    ) { bmp ->
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Album Art Background",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.08f
                                        scaleY = 1.08f
                                    },
                            )
                        } else {
                            val preset = FACE_GRADIENT_PRESETS.firstOrNull { it.id == bg.presetId } ?: FACE_GRADIENT_PRESETS.first()
                            AngledGradientBox(colors = preset.colors, angleDeg = 135f, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
                else -> {
                    val preset = FACE_GRADIENT_PRESETS.firstOrNull { it.id == bg.presetId } ?: FACE_GRADIENT_PRESETS.first()
                    AngledGradientBox(colors = preset.colors, angleDeg = 135f, modifier = Modifier.fillMaxSize())
                }
            }
        }

        // Dim overlay (skip on pure black)
        if (bg.mode != "pure_black" && bg.dimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = bg.dimAlpha.coerceIn(0f, 0.85f))),
            )
        }
    }
}

@Composable
private fun AngledGradientBox(
    colors: List<Color>,
    angleDeg: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val rad = angleDeg * (PI / 180.0)
        val dx = cos(rad).toFloat()
        val dy = sin(rad).toFloat()
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val span = maxOf(size.width, size.height) * 0.68f
        drawRect(
            brush = Brush.linearGradient(
                colors = colors,
                start = Offset(cx - dx * span, cy - dy * span),
                end = Offset(cx + dx * span, cy + dy * span),
            ),
        )
    }
}

@Composable
private fun BackgroundPickerSheet(
    bg: SimpleFaceBackground,
    photoBitmap: Bitmap?,
    albumArtBitmap: Bitmap?,
    onUpdateBg: (SimpleFaceBackground) -> Unit,
    onPickPhoto: () -> Unit,
    onClose: () -> Unit,
) {
    var activeCustomStop by remember { mutableIntStateOf(1) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 310.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xF011141C))
            .border(0.7.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Sheet header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Background", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Close",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }

        // Row of large live previews — tap to apply instantly
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 3 Gradient Presets
            FACE_GRADIENT_PRESETS.forEach { preset ->
                val selected = bg.mode == "gradient" && bg.presetId == preset.id
                BgPreviewTile(
                    label = preset.name,
                    selected = selected,
                    onClick = { onUpdateBg(bg.copy(mode = "gradient", presetId = preset.id)) },
                ) {
                    AngledGradientBox(colors = preset.colors, angleDeg = 135f, modifier = Modifier.fillMaxSize())
                }
            }

            // Custom Gradient
            val customCols = buildList {
                add(Color(bg.customColor1Hex))
                add(Color(bg.customColor2Hex))
                if (bg.customColor3Hex != null) add(Color(bg.customColor3Hex))
            }
            BgPreviewTile(
                label = "Custom",
                selected = bg.mode == "custom_gradient",
                onClick = { onUpdateBg(bg.copy(mode = "custom_gradient")) },
            ) {
                AngledGradientBox(colors = customCols, angleDeg = bg.customAngleDeg, modifier = Modifier.fillMaxSize())
            }

            // Pure Black
            BgPreviewTile(
                label = "Black",
                selected = bg.mode == "pure_black",
                onClick = { onUpdateBg(bg.copy(mode = "pure_black")) },
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black))
            }

            // Custom Photo
            BgPreviewTile(
                label = "Photo",
                selected = bg.mode == "photo",
                onClick = {
                    if (bg.photoPath == null) {
                        onPickPhoto()
                    } else {
                        onUpdateBg(bg.copy(mode = "photo"))
                    }
                },
            ) {
                if (photoBitmap != null) {
                    Image(
                        bitmap = photoBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = photoFilterColorMatrix(bg.photoFilter),
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1A1F2E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+ Pick", color = Color.White.copy(alpha = 0.85f), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Blurred Album Art (falls back to gradient when idle)
            BgPreviewTile(
                label = "Album Art",
                selected = bg.mode == "album_art",
                onClick = {
                    val defaultBlur = if (bg.mode != "album_art" && bg.blurDp < 1f) 16f else bg.blurDp
                    onUpdateBg(bg.copy(mode = "album_art", blurDp = defaultBlur))
                },
            ) {
                if (albumArtBitmap != null) {
                    Image(
                        bitmap = albumArtBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(8.dp),
                    )
                } else {
                    val fallback = FACE_GRADIENT_PRESETS.firstOrNull { it.id == bg.presetId } ?: FACE_GRADIENT_PRESETS.first()
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AngledGradientBox(colors = fallback.colors, angleDeg = 135f, modifier = Modifier.fillMaxSize())
                        Text("♪", color = Color.White.copy(alpha = 0.72f), fontSize = 18.sp)
                    }
                }
            }
        }

        // Contextual controls ONLY for the active background mode
        when (bg.mode) {
            "custom_gradient" -> {
                val hasThird = bg.customColor3Hex != null
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StopPill("Colour 1", Color(bg.customColor1Hex), activeCustomStop == 1) { activeCustomStop = 1 }
                    StopPill("Colour 2", Color(bg.customColor2Hex), activeCustomStop == 2) { activeCustomStop = 2 }
                    if (hasThird) {
                        StopPill("Colour 3", Color(bg.customColor3Hex!!), activeCustomStop == 3) { activeCustomStop = 3 }
                        Text(
                            text = "×",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    if (activeCustomStop == 3) activeCustomStop = 2
                                    onUpdateBg(bg.copy(customColor3Hex = null))
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    } else {
                        Text(
                            text = "+ 3rd",
                            color = Color.White.copy(alpha = 0.80f),
                            fontSize = 11.5.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .clickable {
                                    activeCustomStop = 3
                                    onUpdateBg(bg.copy(customColor3Hex = 0xFF0F172AL))
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                // Colour swatch row for selected stop
                val activeHex = when (activeCustomStop) {
                    1 -> bg.customColor1Hex
                    2 -> bg.customColor2Hex
                    else -> bg.customColor3Hex ?: bg.customColor2Hex
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BG_CUSTOM_SWATCHES.forEach { hex ->
                        val isSel = hex == activeHex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isSel) 2.2.dp else 0.8.dp,
                                    color = if (isSel) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape,
                                )
                                .clickable {
                                    val next = when (activeCustomStop) {
                                        1 -> bg.copy(customColor1Hex = hex)
                                        2 -> bg.copy(customColor2Hex = hex)
                                        else -> bg.copy(customColor3Hex = hex)
                                    }
                                    onUpdateBg(next)
                                },
                        )
                    }
                }

                SimpleResetSlider(
                    label = "Angle",
                    valueText = "${bg.customAngleDeg.roundToInt()}°",
                    value = bg.customAngleDeg,
                    range = 0f..360f,
                    defaultValue = 135f,
                    onValueChange = { onUpdateBg(bg.copy(customAngleDeg = it)) },
                )
            }
            "photo" -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (bg.photoPath == null) "Choose Photo" else "Change Photo",
                        color = Color.Black,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = onPickPhoto)
                            .padding(horizontal = 13.dp, vertical = 6.dp),
                    )
                    if (bg.photoPath != null) {
                        Text(
                            text = "Pinch photo to crop · Swipe for filters",
                            color = Color.White.copy(alpha = 0.52f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (bg.photoPath != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        PHOTO_FILTERS.forEach { (id, label) ->
                            val active = bg.photoFilter == id
                            Text(
                                text = label,
                                color = if (active) Color.Black else Color.White.copy(alpha = 0.82f),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) Color.White else Color.White.copy(alpha = 0.10f))
                                    .clickable { onUpdateBg(bg.copy(photoFilter = id)) }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }

        // Two universal sliders only: Blur and Dim (hidden on Pure Black)
        if (bg.mode != "pure_black") {
            SimpleResetSlider(
                label = "Blur",
                valueText = "${bg.blurDp.roundToInt()}dp",
                value = bg.blurDp,
                range = 0f..28f,
                defaultValue = if (bg.mode == "album_art") 16f else 0f,
                onValueChange = { onUpdateBg(bg.copy(blurDp = it)) },
            )
            SimpleResetSlider(
                label = "Dim",
                valueText = "${(bg.dimAlpha * 100f).roundToInt()}%",
                value = bg.dimAlpha,
                range = 0f..0.85f,
                defaultValue = 0.14f,
                onValueChange = { onUpdateBg(bg.copy(dimAlpha = it)) },
            )
        }
    }
}

@Composable
private fun BgPreviewTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 84.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    width = if (selected) 2.2.dp else 0.8.dp,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(14.dp),
                ),
            content = content,
        )
        Text(
            text = label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.62f),
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun StopPill(
    label: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
            .border(
                width = if (selected) 1.dp else 0.6.dp,
                color = if (selected) Color.White.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.16f),
                shape = CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color)
                .border(0.6.dp, Color.White.copy(alpha = 0.5f), CircleShape),
        )
        Text(label, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SimpleResetSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(defaultValue) {
                detectTapGestures(onDoubleTap = { onValueChange(defaultValue) })
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(valueText, color = Color.White.copy(alpha = 0.58f), fontSize = 11.5.sp)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
            modifier = Modifier.height(30.dp),
        )
    }
}

@Composable
private fun EditBottomButton(
    label: String,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = Color.White.copy(alpha = 0.94f),
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0xD612151E))
            .border(0.7.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// True Vector Stretch Digital Clock (iOS Lock Screen feel)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun StretchVectorDigitalClock(
    hour: Int,
    minute: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val h1 = (hour / 10).coerceIn(0, 9)
    val h2 = (hour % 10).coerceIn(0, 9)
    val m1 = (minute / 10).coerceIn(0, 9)
    val m2 = (minute % 10).coerceIn(0, 9)

    Canvas(modifier = modifier) {
        if (size.width <= 4f || size.height <= 4f) return@Canvas

        val unitW = size.width / 5.00f
        val digitW = unitW * 1.00f
        val digitGap = unitW * 0.18f
        val colonGap = unitW * 0.14f
        val colonW = unitW * 0.36f

        val strokeW = min(digitW * 0.175f, size.height * 0.14f).coerceIn(2.5f, 34f)
        val halfStroke = strokeW * 0.5f

        val innerW = (digitW - strokeW).coerceAtLeast(4f)
        val innerH = (size.height - strokeW).coerceAtLeast(8f)
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

        var x = halfStroke
        val y = halfStroke

        drawStretchDigit(h1, x, y, innerW, innerH, color, stroke)
        x += digitW + digitGap

        drawStretchDigit(h2, x, y, innerW, innerH, color, stroke)
        x += digitW + colonGap

        val colonCx = x - halfStroke + colonW * 0.5f
        val dotR = (strokeW * 0.54f).coerceAtLeast(2f)
        drawCircle(color = color.copy(alpha = 0.90f), radius = dotR, center = Offset(colonCx, size.height * 0.35f))
        drawCircle(color = color.copy(alpha = 0.90f), radius = dotR, center = Offset(colonCx, size.height * 0.65f))
        x += colonW + colonGap

        drawStretchDigit(m1, x, y, innerW, innerH, color, stroke)
        x += digitW + digitGap

        drawStretchDigit(m2, x, y, innerW, innerH, color, stroke)
    }
}

private fun DrawScope.drawStretchDigit(
    digit: Int,
    left: Float,
    top: Float,
    w: Float,
    h: Float,
    color: Color,
    stroke: Stroke,
) {
    val right = left + w
    val bottom = top + h
    val midY = top + h * 0.5f
    val r = min(w * 0.46f, h * 0.22f).coerceAtLeast(2f)
    val path = Path()

    when (digit) {
        0 -> {
            path.addRoundRect(
                RoundRect(
                    rect = Rect(left, top, right, bottom),
                    cornerRadius = CornerRadius(r, r),
                ),
            )
        }
        1 -> {
            val stemX = left + w * 0.58f
            path.moveTo(left + w * 0.24f, top + r * 0.85f)
            path.lineTo(stemX, top)
            path.lineTo(stemX, bottom)
        }
        2 -> {
            val archBottom = top + r * 2f
            path.moveTo(left, top + r)
            path.arcTo(
                rect = Rect(left, top, right, archBottom),
                startAngleDegrees = 180f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false,
            )
            val elbowY = (top + h * 0.42f).coerceAtLeast(top + r)
            path.lineTo(right, elbowY)
            path.cubicTo(
                right,
                elbowY + (bottom - elbowY) * 0.35f,
                left,
                elbowY + (bottom - elbowY) * 0.52f,
                left,
                bottom,
            )
            path.lineTo(right, bottom)
        }
        3 -> {
            val r3 = min(w * 0.45f, h * 0.21f).coerceAtLeast(2f)
            path.moveTo(left + w * 0.06f, top + r3 * 0.85f)
            path.arcTo(
                rect = Rect(left, top, right, top + r3 * 2f),
                startAngleDegrees = 195f,
                sweepAngleDegrees = 165f,
                forceMoveTo = false,
            )
            path.lineTo(right, (midY - r3).coerceAtLeast(top + r3))
            path.arcTo(
                rect = Rect(right - r3 * 2f, midY - r3 * 2f, right, midY),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 90f,
                forceMoveTo = false,
            )
            path.lineTo(left + w * 0.36f, midY)
            path.lineTo(right - r3, midY)
            path.arcTo(
                rect = Rect(right - r3 * 2f, midY, right, midY + r3 * 2f),
                startAngleDegrees = -90f,
                sweepAngleDegrees = 90f,
                forceMoveTo = false,
            )
            path.lineTo(right, (bottom - r3).coerceAtLeast(midY + r3))
            path.arcTo(
                rect = Rect(left, bottom - r3 * 2f, right, bottom),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 165f,
                forceMoveTo = false,
            )
        }
        4 -> {
            val stemX = left + w * 0.74f
            val barY = top + h * 0.67f
            path.moveTo(stemX, bottom)
            path.lineTo(stemX, top)
            path.lineTo(left, barY)
            path.lineTo(right, barY)
        }
        5 -> {
            val r5 = min(w * 0.45f, h * 0.21f).coerceAtLeast(2f)
            val bowlTop = top + h * 0.42f
            path.moveTo(right, top)
            path.lineTo(left, top)
            path.lineTo(left, bowlTop)
            path.lineTo(right - r5, bowlTop)
            path.arcTo(
                rect = Rect(right - r5 * 2f, bowlTop, right, bowlTop + r5 * 2f),
                startAngleDegrees = -90f,
                sweepAngleDegrees = 90f,
                forceMoveTo = false,
            )
            path.lineTo(right, (bottom - r5).coerceAtLeast(bowlTop + r5))
            path.arcTo(
                rect = Rect(left, bottom - r5 * 2f, right, bottom),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 165f,
                forceMoveTo = false,
            )
        }
        6 -> {
            val r6 = min(w * 0.46f, h * 0.21f).coerceAtLeast(2f)
            val loopTop = top + h * 0.44f
            path.moveTo(right - w * 0.08f, top + r6 * 0.70f)
            path.arcTo(
                rect = Rect(left, top, right, top + r6 * 2f),
                startAngleDegrees = -25f,
                sweepAngleDegrees = -155f,
                forceMoveTo = false,
            )
            path.lineTo(left, (bottom - r6).coerceAtLeast(loopTop + r6))
            path.addRoundRect(
                RoundRect(
                    rect = Rect(left, loopTop, right, bottom),
                    cornerRadius = CornerRadius(r6, r6),
                ),
            )
        }
        7 -> {
            path.moveTo(left, top)
            path.lineTo(right, top)
            path.lineTo(left + w * 0.30f, bottom)
        }
        8 -> {
            val rTop = min(w * 0.43f, h * 0.20f).coerceAtLeast(2f)
            val rBot = min(w * 0.46f, h * 0.21f).coerceAtLeast(2f)
            val topInset = w * 0.04f
            path.addRoundRect(
                RoundRect(
                    rect = Rect(left + topInset, top, right - topInset, midY),
                    cornerRadius = CornerRadius(rTop, rTop),
                ),
            )
            path.addRoundRect(
                RoundRect(
                    rect = Rect(left, midY, right, bottom),
                    cornerRadius = CornerRadius(rBot, rBot),
                ),
            )
        }
        9 -> {
            val r9 = min(w * 0.46f, h * 0.21f).coerceAtLeast(2f)
            val loopBottom = top + h * 0.56f
            path.addRoundRect(
                RoundRect(
                    rect = Rect(left, top, right, loopBottom),
                    cornerRadius = CornerRadius(r9, r9),
                ),
            )
            path.moveTo(right, top + r9)
            path.lineTo(right, (bottom - r9).coerceAtLeast(loopBottom))
            path.arcTo(
                rect = Rect(left, bottom - r9 * 2f, right, bottom),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 155f,
                forceMoveTo = false,
            )
        }
    }

    drawPath(path = path, color = color, style = stroke)
}
