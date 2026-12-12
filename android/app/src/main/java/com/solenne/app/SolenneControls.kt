package com.solenne.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Signature Apple iOS fluid ease-out curve: fast response, silky deceleration, zero bounce. */
val AppleFluidEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Critically damped Apple fluid spring (no overshoot/wobble). */
fun <T> appleFluidSpring(stiffness: Float = 380f) = spring<T>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = stiffness,
)

/**
 * Apple Music-grade 60 FPS fluid horizontal pill scrubber.
 */
@Composable
fun SolenneScrubber(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    activeColor: Color = Color.White,
    trackColor: Color = Color.White.copy(alpha = 0.18f),
    idleHeight: Dp = 5.dp,
    activeHeight: Dp = 9.dp,
) {
    var isDragging by remember { mutableStateOf(false) }
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)

    val barHeight by animateDpAsState(
        targetValue = if (isDragging) activeHeight else idleHeight,
        animationSpec = tween(durationMillis = 200, easing = AppleFluidEasing),
        label = "scrubber_h",
    )

    val animatedFill by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160, easing = AppleFluidEasing),
        label = "scrubber_fill",
    )
    val displayFill = if (isDragging) value.coerceIn(0f, 1f) else animatedFill

    val fillColor by animateColorAsState(
        targetValue = if (isDragging) Color.White else activeColor,
        animationSpec = tween(180, easing = AppleFluidEasing),
        label = "scrubber_fill_c",
    )
    val bgTrackColor by animateColorAsState(
        targetValue = if (isDragging) Color.White.copy(alpha = 0.28f) else trackColor,
        animationSpec = tween(180, easing = AppleFluidEasing),
        label = "scrubber_track_c",
    )

    Box(
        modifier = modifier
            .height(30.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    currentOnChange(frac)
                    currentOnFinish()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(frac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(frac)
                    },
                    onDragEnd = {
                        isDragging = false
                        currentOnFinish()
                    },
                    onDragCancel = {
                        isDragging = false
                        currentOnFinish()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(barHeight)) {
            val h = size.height
            val r = CornerRadius(h / 2f, h / 2f)
            drawRoundRect(
                color = bgTrackColor,
                topLeft = Offset.Zero,
                size = Size(size.width, h),
                cornerRadius = r,
            )
            val fillW = (size.width * displayFill).coerceAtLeast(if (displayFill > 0.005f) h else 0f)
            if (fillW > 0f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset.Zero,
                    size = Size(fillW.coerceAtMost(size.width), h),
                    cornerRadius = r,
                )
            }
        }
    }
}

/**
 * Apple Control Center-style 60 FPS vertical pill scrubber (bottom = 0%, top = 100%).
 */
@Composable
fun SolenneVerticalScrubber(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    activeColor: Color = Color.White,
    trackColor: Color = Color.White.copy(alpha = 0.18f),
    idleWidth: Dp = 5.dp,
    activeWidth: Dp = 9.dp,
) {
    var isDragging by remember { mutableStateOf(false) }
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)

    val barWidth by animateDpAsState(
        targetValue = if (isDragging) activeWidth else idleWidth,
        animationSpec = tween(durationMillis = 200, easing = AppleFluidEasing),
        label = "v_scrubber_w",
    )

    val animatedFill by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160, easing = AppleFluidEasing),
        label = "v_scrubber_fill",
    )
    val displayFill = if (isDragging) value.coerceIn(0f, 1f) else animatedFill

    val fillColor by animateColorAsState(
        targetValue = if (isDragging) Color.White else activeColor,
        animationSpec = tween(180, easing = AppleFluidEasing),
        label = "v_scrubber_fill_c",
    )
    val bgTrackColor by animateColorAsState(
        targetValue = if (isDragging) Color.White.copy(alpha = 0.28f) else trackColor,
        animationSpec = tween(180, easing = AppleFluidEasing),
        label = "v_scrubber_track_c",
    )

    Box(
        modifier = modifier
            .width(30.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (1f - offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    currentOnChange(frac)
                    currentOnFinish()
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val frac = (1f - offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(frac)
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val frac = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(frac)
                    },
                    onDragEnd = {
                        isDragging = false
                        currentOnFinish()
                    },
                    onDragCancel = {
                        isDragging = false
                        currentOnFinish()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxHeight().width(barWidth)) {
            val w = size.width
            val r = CornerRadius(w / 2f, w / 2f)
            drawRoundRect(
                color = bgTrackColor,
                topLeft = Offset.Zero,
                size = Size(w, size.height),
                cornerRadius = r,
            )
            val fillH = (size.height * displayFill).coerceAtLeast(if (displayFill > 0.005f) w else 0f)
            if (fillH > 0f) {
                val clampedH = fillH.coerceAtMost(size.height)
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(0f, size.height - clampedH),
                    size = Size(w, clampedH),
                    cornerRadius = r,
                )
            }
        }
    }
}

/**
 * Tactile Apple fluid press button.
 */
@Composable
fun PressScaleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pressedScale: Float = 0.90f,
    nudgeX: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = tween(durationMillis = if (pressed) 110 else 220, easing = AppleFluidEasing),
        label = "press_scale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (pressed) 0.78f else 1f,
        animationSpec = tween(durationMillis = 120, easing = AppleFluidEasing),
        label = "press_alpha",
    )
    val tx by animateDpAsState(
        targetValue = if (pressed) nudgeX else 0.dp,
        animationSpec = tween(durationMillis = if (pressed) 120 else 240, easing = AppleFluidEasing),
        label = "press_nudge",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                translationX = tx.toPx()
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
