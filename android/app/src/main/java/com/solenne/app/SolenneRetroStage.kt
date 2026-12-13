package com.solenne.app

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// Solenne v8.6 — Low-FPS Ambient Mesh Gradient + Vinyl / Cassette / CD Retro Stage
//   - Engineered specifically for old, slow phones: ~18 FPS capped drift, zero shaders,
//     pure Canvas + graphicsLayer, pauses idle animation when music is paused.
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SolenneAmbientMeshBackground(
    artworkBitmap: Bitmap?,
    accentColor: Color,
    dimAlpha: Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = remember(artworkBitmap, accentColor) {
        extractAlbumLyricPalette(artworkBitmap, accentColor)
    }
    val c1 by animateColorAsState(
        targetValue = palette.getOrElse(0) { accentColor },
        animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing),
        label = "mesh_c1",
    )
    val c2 by animateColorAsState(
        targetValue = palette.getOrElse(1) { accentColor.copy(alpha = 0.7f) },
        animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing),
        label = "mesh_c2",
    )
    val c3 by animateColorAsState(
        targetValue = palette.getOrElse(2) { Color(0xFF1A2233) },
        animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing),
        label = "mesh_c3",
    )

    // Capped ~18 FPS gentle drift (freezes cleanly when paused to keep idle GPU at 0%)
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            delay(55L)
            phase = (phase + 0.012f) % (2f * PI.toFloat())
        }
    }

    val dim = dimAlpha.coerceIn(0.35f, 0.92f)
    val orbAlpha = (1f - dim * 0.58f).coerceIn(0.28f, 0.72f)

    Canvas(modifier = modifier.fillMaxSize().background(Color(0xFF060709))) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val maxDim = maxOf(w, h)

        val x1 = w * (0.28f + 0.16f * cos(phase))
        val y1 = h * (0.30f + 0.15f * sin(phase * 0.8f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1.copy(alpha = orbAlpha), Color.Transparent),
                center = Offset(x1, y1),
                radius = maxDim * 0.78f,
            ),
            radius = maxDim * 0.78f,
            center = Offset(x1, y1),
        )

        val x2 = w * (0.74f + 0.15f * sin(phase * 0.9f + 1.4f))
        val y2 = h * (0.68f + 0.14f * cos(phase * 0.7f + 0.8f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2.copy(alpha = orbAlpha * 0.92f), Color.Transparent),
                center = Offset(x2, y2),
                radius = maxDim * 0.74f,
            ),
            radius = maxDim * 0.74f,
            center = Offset(x2, y2),
        )

        val x3 = w * (0.52f + 0.18f * cos(phase * 0.6f + 3.1f))
        val y3 = h * (0.50f + 0.18f * sin(phase * 1.1f + 2.2f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c3.copy(alpha = orbAlpha * 0.78f), Color.Transparent),
                center = Offset(x3, y3),
                radius = maxDim * 0.68f,
            ),
            radius = maxDim * 0.68f,
            center = Offset(x3, y3),
        )

        // Filmic depth vignette for razor-sharp foreground text legibility
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = (dim * 0.42f).coerceIn(0.15f, 0.75f)),
                    Color.Black.copy(alpha = (dim * 0.30f).coerceIn(0.10f, 0.65f)),
                    Color.Black.copy(alpha = (dim * 0.68f).coerceIn(0.28f, 0.88f)),
                ),
            ),
        )
    }
}

@Composable
fun RetroDeckStageLayout(
    isLandscape: Boolean,
    isPosterMode: Boolean,
    ui: SolenneUiState,
    settings: SolenneSettings,
    isPlaying: Boolean,
    livePosMs: Long,
    accentColor: Color,
    onTogglePoster: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleRemaining: () -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
) {
    val trackTitle = ui.track?.title?.takeIf { it.isNotBlank() } ?: "Not Playing"
    val trackArtist = ui.track?.artist?.takeIf { it.isNotBlank() } ?: "Solenne Deck"
    val durMs = (ui.track?.durationMs ?: 0L).coerceAtLeast(1L)
    val progressFrac = (livePosMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

    // Smooth capped ~30 FPS rotation angle synced to play/pause (zero GPU churn when paused)
    var spinDeg by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            delay(33L)
            spinDeg = (spinDeg + 2.2f) % 360f
        }
    }

    val deckStyle = settings.retroDeckStyle

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTogglePoster,
            ),
    ) {
        val deckSize = if (isLandscape) {
            minOf(maxHeight * 0.80f, maxWidth * 0.44f).coerceIn(170.dp, 290.dp)
        } else {
            minOf(maxWidth * 0.78f, maxHeight * 0.42f).coerceIn(190.dp, 300.dp)
        }

        val deckVisual: @Composable () -> Unit = {
            when (deckStyle) {
                "cassette" -> TransparentCassetteDeckVisual(
                    artwork = ui.displayArt,
                    trackTitle = trackTitle,
                    trackArtist = trackArtist,
                    spinDeg = spinDeg,
                    progressFrac = progressFrac,
                    isPlaying = isPlaying,
                    accentColor = accentColor,
                    widthDp = (deckSize * 1.28f).coerceAtMost(maxWidth * if (isLandscape) 0.48f else 0.90f),
                )
                "cd" -> MinimalCdDeckVisual(
                    artwork = ui.displayArt,
                    spinDeg = spinDeg,
                    isPlaying = isPlaying,
                    accentColor = accentColor,
                    sizeDp = deckSize,
                )
                else -> VinylTurntableVisual(
                    artwork = ui.displayArt,
                    spinDeg = spinDeg,
                    isPlaying = isPlaying,
                    accentColor = accentColor,
                    sizeDp = deckSize,
                )
            }
        }

        val deckPickerRow: @Composable () -> Unit = {
            AnimatedVisibility(
                visible = !isPosterMode,
                enter = fadeIn(tween(240)),
                exit = fadeOut(tween(180)),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf("vinyl" to "Vinyl", "cassette" to "Cassette", "cd" to "CD").forEach { (id, label) ->
                        val active = deckStyle == id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) Color.White else Color.Transparent)
                                .clickable { onCommitSettings(settings.copy(retroDeckStyle = id)) }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.Black else Color.White.copy(alpha = 0.72f),
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1.05f),
                    contentAlignment = Alignment.Center,
                ) {
                    deckVisual()
                }
                Column(
                    modifier = Modifier.weight(0.95f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.Start,
                ) {
                    deckPickerRow()
                    if (!isPosterMode) Spacer(Modifier.height(14.dp))
                    Text(
                        text = trackTitle,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = trackArtist,
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(16.dp))
                    AnimatedVisibility(visible = !isPosterMode, enter = fadeIn(), exit = fadeOut()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SeekBarSection(
                                livePosMs = livePosMs,
                                durationMs = ui.track?.durationMs ?: 0L,
                                accentColor = accentColor,
                                showRemaining = settings.showRemainingTime,
                                onToggleRemaining = onToggleRemaining,
                                onSeek = onSeek,
                            )
                            TransportRow(
                                isPlaying = isPlaying,
                                shuffle = ui.playback.shuffle,
                                repeat = ui.playback.repeat,
                                showShuffleRepeat = settings.showShuffleRepeat,
                                accentColor = accentColor,
                                onPrev = onPrev,
                                onPlayPause = onPlayPause,
                                onNext = onNext,
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                compact = true,
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                deckPickerRow()
                if (!isPosterMode) Spacer(Modifier.height(18.dp))
                deckVisual()
                Spacer(Modifier.height(22.dp))
                Text(
                    text = trackTitle,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.90f),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = trackArtist,
                    color = Color.White.copy(alpha = 0.60f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.84f),
                )
                Spacer(Modifier.height(18.dp))
                AnimatedVisibility(visible = !isPosterMode, enter = fadeIn(), exit = fadeOut()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(0.92f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SeekBarSection(
                            livePosMs = livePosMs,
                            durationMs = ui.track?.durationMs ?: 0L,
                            accentColor = accentColor,
                            showRemaining = settings.showRemainingTime,
                            onToggleRemaining = onToggleRemaining,
                            onSeek = onSeek,
                        )
                        TransportRow(
                            isPlaying = isPlaying,
                            shuffle = ui.playback.shuffle,
                            repeat = ui.playback.repeat,
                            showShuffleRepeat = settings.showShuffleRepeat,
                            accentColor = accentColor,
                            onPrev = onPrev,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            compact = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun VinylTurntableVisual(
    artwork: Bitmap?,
    spinDeg: Float,
    isPlaying: Boolean,
    accentColor: Color,
    sizeDp: Dp,
) {
    val armAngle by animateFloatAsState(
        targetValue = if (isPlaying) 24f else 0f,
        animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
        label = "vinyl_arm",
    )

    Box(
        modifier = Modifier.size(width = sizeDp * 1.18f, height = sizeDp),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Subtle brushed dark plinth backing
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF101216).copy(alpha = 0.72f))
                .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp)),
        )

        // Spinning Vinyl LP + Center Album Label
        Box(
            modifier = Modifier
                .padding(start = sizeDp * 0.06f)
                .size(sizeDp * 0.88f),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = spinDeg },
            ) {
                val r = size.minDimension * 0.5f
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                // Outer matte platter rim
                drawCircle(color = Color(0xFF1B1E24), radius = r, center = c)
                // Deep black vinyl body
                drawCircle(color = Color(0xFF0A0B0E), radius = r * 0.97f, center = c)
                // Micro-grooves
                for (step in 1..14) {
                    val gr = r * (0.40f + step * 0.039f)
                    drawCircle(
                        color = Color.White.copy(alpha = if (step % 3 == 0) 0.07f else 0.035f),
                        radius = gr,
                        center = c,
                        style = Stroke(width = 1.0f),
                    )
                }
                // Diagonal specular sheen
                drawCircle(
                    brush = Brush.sweepGradient(
                        0.00f to Color.Transparent,
                        0.12f to Color.White.copy(alpha = 0.12f),
                        0.24f to Color.Transparent,
                        0.62f to Color.White.copy(alpha = 0.09f),
                        0.76f to Color.Transparent,
                        1.00f to Color.Transparent,
                        center = c,
                    ),
                    radius = r * 0.96f,
                    center = c,
                )
            }

            // Circular Album Art Center Label
            Box(
                modifier = Modifier
                    .size(sizeDp * 0.34f)
                    .graphicsLayer { rotationZ = spinDeg }
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.35f))
                    .border(1.2.dp, Color.White.copy(alpha = 0.20f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (artwork != null) {
                    Image(
                        bitmap = artwork.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Machined center spindle pin
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0C0D10))
                        .border(1.2.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                )
            }
        }

        // Articulated Brushed-Aluminum S-Tonearm
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pivot = Offset(size.width * 0.88f, size.height * 0.22f)
            // Tonearm gimbal base
            drawCircle(color = Color(0xFF262A32), radius = size.minDimension * 0.075f, center = pivot)
            drawCircle(
                color = Color.White.copy(alpha = 0.25f),
                radius = size.minDimension * 0.075f,
                center = pivot,
                style = Stroke(width = 1.4f),
            )
            // Power indicator LED
            drawCircle(
                color = if (isPlaying) accentColor else Color.White.copy(alpha = 0.25f),
                radius = 4.2f,
                center = Offset(size.width * 0.89f, size.height * 0.86f),
            )

            rotate(degrees = armAngle, pivot = pivot) {
                val armLen = size.height * 0.56f
                val armPath = Path().apply {
                    moveTo(pivot.x, pivot.y - size.height * 0.08f)
                    lineTo(pivot.x, pivot.y + armLen * 0.62f)
                    lineTo(pivot.x - size.width * 0.07f, pivot.y + armLen)
                }
                drawPath(
                    path = armPath,
                    color = Color(0xFFD8DEE8),
                    style = Stroke(width = 5.5f, cap = StrokeCap.Round),
                )
                // Counterweight at rear
                drawRoundRect(
                    color = Color(0xFF8C94A2),
                    topLeft = Offset(pivot.x - 8f, pivot.y - size.height * 0.13f),
                    size = Size(16f, 18f),
                    cornerRadius = CornerRadius(4f, 4f),
                )
                // Headshell cartridge
                val tipX = pivot.x - size.width * 0.07f
                val tipY = pivot.y + armLen
                drawRoundRect(
                    color = Color(0xFF242830),
                    topLeft = Offset(tipX - 9f, tipY - 4f),
                    size = Size(18f, 24f),
                    cornerRadius = CornerRadius(4f, 4f),
                )
                drawCircle(color = accentColor, radius = 3.2f, center = Offset(tipX, tipY + 14f))
            }
        }
    }
}

@Composable
internal fun TransparentCassetteDeckVisual(
    artwork: Bitmap?,
    trackTitle: String,
    trackArtist: String,
    spinDeg: Float,
    progressFrac: Float,
    isPlaying: Boolean,
    accentColor: Color,
    widthDp: Dp,
) {
    val heightDp = widthDp * 0.64f
    Box(
        modifier = Modifier
            .size(width = widthDp, height = heightDp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF12151B).copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp)),
    ) {
        // Frosted cassette label strip across upper half
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 14.dp, end = 14.dp)
                .fillMaxWidth()
                .height(heightDp * 0.27f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.09f))
                .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (artwork != null) {
                Image(
                    bitmap = artwork.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = trackTitle,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = trackArtist,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "A · 90",
                color = accentColor.copy(alpha = 0.90f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        // Transparent magnetic tape window + synchronized spinning dual reels
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // 4 tiny corner screws
            val inset = 14f
            listOf(
                Offset(inset, inset),
                Offset(w - inset, inset),
                Offset(inset, h - inset),
                Offset(w - inset, h - inset),
            ).forEach { pt ->
                drawCircle(Color.White.copy(alpha = 0.24f), radius = 4f, center = pt)
            }

            // Center window recess
            val winTop = h * 0.42f
            val winH = h * 0.34f
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.58f),
                topLeft = Offset(w * 0.12f, winTop),
                size = Size(w * 0.76f, winH),
                cornerRadius = CornerRadius(14f, 14f),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset(w * 0.12f, winTop),
                size = Size(w * 0.76f, winH),
                cornerRadius = CornerRadius(14f, 14f),
                style = Stroke(width = 1.2f),
            )

            val reelY = winTop + winH * 0.5f
            val leftCenter = Offset(w * 0.31f, reelY)
            val rightCenter = Offset(w * 0.69f, reelY)
            val hubR = winH * 0.28f

            // Magnetic tape spools dynamically shrink on left & grow on right with track progress!
            val leftTapeR = hubR + (winH * 0.24f) * (1f - progressFrac * 0.72f)
            val rightTapeR = hubR + (winH * 0.24f) * (0.28f + progressFrac * 0.72f)
            drawCircle(color = Color(0xFF2B221D), radius = leftTapeR, center = leftCenter)
            drawCircle(color = Color(0xFF2B221D), radius = rightTapeR, center = rightCenter)

            // Draw both toothed rotating reels
            listOf(leftCenter, rightCenter).forEach { center ->
                rotate(degrees = spinDeg, pivot = center) {
                    drawCircle(color = Color(0xFFE6EAF0), radius = hubR, center = center)
                    drawCircle(color = Color(0xFF0E1014), radius = hubR * 0.52f, center = center)
                    for (tooth in 0 until 6) {
                        val a = tooth * 60f * (PI.toFloat() / 180f)
                        val p1 = Offset(center.x + cos(a) * hubR * 0.45f, center.y + sin(a) * hubR * 0.45f)
                        val p2 = Offset(center.x + cos(a) * hubR * 0.92f, center.y + sin(a) * hubR * 0.92f)
                        drawLine(Color(0xFF0E1014), p1, p2, strokeWidth = 3.2f, cap = StrokeCap.Round)
                    }
                }
            }

            // Bottom trapezoid tape head housing
            val trap = Path().apply {
                moveTo(w * 0.24f, h)
                lineTo(w * 0.30f, h * 0.82f)
                lineTo(w * 0.70f, h * 0.82f)
                lineTo(w * 0.76f, h)
                close()
            }
            drawPath(trap, color = Color.White.copy(alpha = 0.08f))
            drawPath(trap, color = Color.White.copy(alpha = 0.16f), style = Stroke(width = 1.0f))

            // Subtle live playback LED
            drawCircle(
                color = if (isPlaying) accentColor else Color.White.copy(alpha = 0.22f),
                radius = 4f,
                center = Offset(w * 0.50f, h * 0.91f),
            )
        }
    }
}

@Composable
internal fun MinimalCdDeckVisual(
    artwork: Bitmap?,
    spinDeg: Float,
    isPlaying: Boolean,
    accentColor: Color,
    sizeDp: Dp,
) {
    Box(
        modifier = Modifier.size(sizeDp),
        contentAlignment = Alignment.Center,
    ) {
        // Minimalist matte-black Muji/Rams chassis behind CD
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF101216).copy(alpha = 0.72f))
                .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)),
        )

        // Spinning CD Disc
        Box(
            modifier = Modifier
                .size(sizeDp * 0.84f)
                .graphicsLayer { rotationZ = spinDeg }
                .clip(CircleShape)
                .background(Color(0xFFDDE2EC))
                .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (artwork != null) {
                Image(
                    bitmap = artwork.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // Holographic iridescent sheen overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                val r = size.minDimension * 0.5f
                drawCircle(
                    brush = Brush.sweepGradient(
                        0.00f to Color.Transparent,
                        0.15f to Color(0xFF7DD3FC).copy(alpha = 0.24f),
                        0.28f to Color(0xFFFDA4AF).copy(alpha = 0.20f),
                        0.42f to Color.Transparent,
                        0.66f to Color(0xFFBEF264).copy(alpha = 0.20f),
                        0.80f to Color(0xFFC4B5FD).copy(alpha = 0.24f),
                        1.00f to Color.Transparent,
                        center = c,
                    ),
                    radius = r,
                    center = c,
                )
                // Inner polycarbonate clamping ring
                drawCircle(
                    color = Color.White.copy(alpha = 0.32f),
                    radius = r * 0.30f,
                    center = c,
                    style = Stroke(width = 3.5f),
                )
            }
            // Transparent polycarbonate inner ring + machined aluminum hub
            Box(
                modifier = Modifier
                    .size(sizeDp * 0.24f)
                    .clip(CircleShape)
                    .background(Color(0xFF101216).copy(alpha = 0.82f))
                    .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(sizeDp * 0.08f)
                        .clip(CircleShape)
                        .background(if (isPlaying) accentColor else Color.White.copy(alpha = 0.45f)),
                )
            }
        }
    }
}
