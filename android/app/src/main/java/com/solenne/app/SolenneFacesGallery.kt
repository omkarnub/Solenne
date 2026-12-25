package com.solenne.app

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Memory-bounded LRU cache for clock face preview thumbnails (max 8 MB or 1/16th heap).
 * Downsamples oversized PC-pushed thumbnails off the main thread for locked 60fps scrolling.
 */
private object FaceThumbCache {
    private val maxCacheBytes: Int = run {
        val heapBytes = Runtime.getRuntime().maxMemory().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        (heapBytes / 16).coerceIn(2 * 1024 * 1024, 8 * 1024 * 1024)
    }

    private val cache = object : LruCache<String, ImageBitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width * value.height * 4).coerceAtLeast(1)
    }

    fun get(id: String): ImageBitmap? = cache.get(id)

    private fun decodeSampledFile(path: String, maxW: Int = 480, maxH: Int = 270): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxW * 2 || bounds.outHeight / sample > maxH * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    suspend fun load(context: Context, faceId: String): ImageBitmap? {
        cache.get(faceId)?.let { return it }
        return withContext(Dispatchers.IO) {
            val safeId = faceId.replace(Regex("[^A-Za-z0-9_.-]"), "_")
            val localFile = File(File(context.filesDir, "face_thumbs"), "$safeId.webp")
            val decoded = if (localFile.exists()) {
                runCatching { decodeSampledFile(localFile.absolutePath) }.getOrNull()
            } else {
                runCatching {
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    }
                    context.assets.open("face-viewer/starter_thumbs/$safeId.webp").use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                }.getOrNull()
            }
            decoded?.asImageBitmap()?.also { cache.put(faceId, it) }
        }
    }
}

@Composable
private fun rememberFaceThumb(faceId: String): ImageBitmap? {
    val context = LocalContext.current
    val cached = remember(faceId) { FaceThumbCache.get(faceId) }
    var bmp by remember(faceId) { mutableStateOf(cached) }
    LaunchedEffect(faceId) {
        if (bmp == null) {
            bmp = FaceThumbCache.load(context, faceId)
        }
    }
    return bmp
}

@Composable
internal fun FacesPreviewStripSection(
    faces: List<FaceDeckItem>,
    selectedFaceId: String,
    hapticsEnabled: Boolean,
    onSelectFace: (String) -> Unit,
    onOpenFullGallery: () -> Unit,
    onRestoreStarterFaces: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val effectiveSelectedId = remember(faces, selectedFaceId) {
        if (selectedFaceId.isNotBlank() && faces.any { it.id == selectedFaceId }) {
            selectedFaceId
        } else {
            faces.firstOrNull()?.id.orEmpty()
        }
    }

    // Minimal section header with ">" expand button
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "CLOCK FACES",
                color = palette.textMuted,
                fontFamily = SolenneTokens.Font,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            )
            if (faces.isNotEmpty()) {
                Text(
                    text = "${faces.size}",
                    color = palette.textMuted.copy(alpha = 0.72f),
                    fontFamily = SolenneTokens.Font,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(SolenneTokens.PillRadius))
                .background(palette.card)
                .border(1.dp, palette.hairline, RoundedCornerShape(SolenneTokens.PillRadius))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenFullGallery()
                    },
                )
                .padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "All",
                color = palette.textPrimary,
                fontFamily = SolenneTokens.Font,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            MinimalRightChevron(color = palette.textSecondary)
        }
    }

    if (faces.isEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SolenneTokens.TileRadius))
                .background(palette.card)
                .border(1.dp, palette.hairline, RoundedCornerShape(SolenneTokens.TileRadius))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "No clock faces in deck",
                    color = palette.textPrimary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Restore the starter pack or push faces from PC.",
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(SolenneTokens.PillRadius))
                    .background(palette.primaryCtaBg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRestoreStarterFaces()
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "Restore",
                    color = palette.primaryCtaText,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    } else {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(faces, key = { it.id }, contentType = { "face_thumb" }) { face ->
                val isSelected = face.id == effectiveSelectedId
                FaceCompactPreviewCard(
                    face = face,
                    selected = isSelected,
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(220, easing = FastOutSlowInEasing),
                        fadeOutSpec = tween(180, easing = FastOutSlowInEasing),
                    ),
                    onClick = {
                        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectFace(face.id)
                    },
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun FaceCompactPreviewCard(
    face: FaceDeckItem,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val thumb = rememberFaceThumb(face.id)
    val thumbAlpha by animateFloatAsState(
        targetValue = if (thumb != null) 1f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "face_strip_thumb_alpha",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 500f),
        label = "face_strip_scale",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.textPrimary else palette.hairline,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "face_strip_border",
    )

    Column(
        modifier = modifier
            .width(152.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.card)
                .border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(12.dp),
                ),
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = face.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = thumbAlpha },
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(palette.cardRaised, palette.card),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = face.name.take(2).uppercase(),
                        color = palette.textMuted,
                        fontFamily = SolenneTokens.DisplaySerif,
                        fontSize = 18.sp,
                    )
                }
            }

            // Subtle bottom scrim for legibility
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                        ),
                    ),
            )

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Active",
                        color = Color.White,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Text(
                text = face.name,
                color = Color.White.copy(alpha = 0.94f),
                fontFamily = SolenneTokens.Font,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
internal fun SolenneFullFacesGalleryScreen(
    faces: List<FaceDeckItem>,
    selectedFaceId: String,
    hapticsEnabled: Boolean,
    homeThemeMode: String,
    onSelectFace: (String) -> Unit,
    onDeleteFace: (String) -> Unit,
    onRestoreStarterFaces: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = rememberHomePalette(homeThemeMode)
    val haptics = LocalHapticFeedback.current
    val effectiveSelectedId = remember(faces, selectedFaceId) {
        if (selectedFaceId.isNotBlank() && faces.any { it.id == selectedFaceId }) {
            selectedFaceId
        } else {
            faces.firstOrNull()?.id.orEmpty()
        }
    }

    CompositionLocalProvider(LocalHomePalette provides palette) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SolenneBackChevronButton(onClick = onClose)
                    Column {
                        Text(
                            text = "Clock Faces",
                            color = palette.textPrimary,
                            fontFamily = SolenneTokens.DisplaySerif,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Normal,
                        )
                        Text(
                            text = if (faces.size == 1) "1 face in deck" else "${faces.size} faces in deck",
                            color = palette.textMuted,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 12.sp,
                        )
                    }
                }

                Text(
                    text = "Restore defaults",
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(SolenneTokens.PillRadius))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRestoreStarterFaces()
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }

            if (faces.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "No clock faces left",
                            color = palette.textPrimary,
                            fontFamily = SolenneTokens.DisplaySerif,
                            fontSize = 24.sp,
                        )
                        Text(
                            text = "Restore the 10-face starter pack or push custom faces from Solenne PC Face Studio.",
                            color = palette.textSecondary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        SolennePrimaryPillButton(
                            text = "Restore starter pack",
                            onClick = {
                                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRestoreStarterFaces()
                            },
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(faces, key = { it.id }, contentType = { "face_thumb" }) { face ->
                        val isSelected = face.id == effectiveSelectedId
                        FaceGalleryGridCard(
                            face = face,
                            selected = isSelected,
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(220, easing = FastOutSlowInEasing),
                                fadeOutSpec = tween(180, easing = FastOutSlowInEasing),
                            ),
                            onSelect = {
                                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectFace(face.id)
                            },
                            onDelete = {
                                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDeleteFace(face.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FaceGalleryGridCard(
    face: FaceDeckItem,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val thumb = rememberFaceThumb(face.id)
    val thumbAlpha by animateFloatAsState(
        targetValue = if (thumb != null) 1f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "face_grid_thumb_alpha",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 500f),
        label = "face_grid_scale",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.textPrimary else palette.hairline,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "face_grid_border",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(palette.card)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onSelect,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(palette.cardRaised),
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = face.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = thumbAlpha },
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = face.name.take(2).uppercase(),
                        color = palette.textMuted,
                        fontFamily = SolenneTokens.DisplaySerif,
                        fontSize = 20.sp,
                    )
                }
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.5.dp),
                ) {
                    Text(
                        text = "Active",
                        color = Color.White,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Clean monochrome footer: title + subtle delete button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = face.name,
                color = palette.textPrimary,
                fontFamily = SolenneTokens.Font,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDelete,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                MinimalRemoveIcon(color = palette.textMuted)
            }
        }
    }
}

@Composable
private fun MinimalRightChevron(color: Color) {
    Canvas(modifier = Modifier.size(11.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.34f, size.height * 0.18f)
            lineTo(size.width * 0.68f, size.height * 0.50f)
            lineTo(size.width * 0.34f, size.height * 0.82f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun MinimalRemoveIcon(color: Color) {
    Canvas(modifier = Modifier.size(11.dp)) {
        val stroke = 1.4.dp.toPx()
        drawLine(
            color = color,
            start = Offset(size.width * 0.22f, size.height * 0.22f),
            end = Offset(size.width * 0.78f, size.height * 0.78f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.78f, size.height * 0.22f),
            end = Offset(size.width * 0.22f, size.height * 0.78f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
