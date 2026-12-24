package com.solenne.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Signature Apple iOS fluid ease-out curve: fast response, silky deceleration, zero bounce. */
val AppleFluidEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Critically damped Apple fluid spring (no overshoot/wobble). */
fun <T> appleFluidSpring(stiffness: Float = 380f) = spring<T>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = stiffness,
)

private const val INLINE_STOP_COUNT = 10

/**
 * Solenne Inline Slider (faithful Compose port of slider.tsx):
 * - Rounded obsidian muted track with 2dp inset fill
 * - 10 evenly spaced tick dots (automatically hidden where overlapping inline text)
 * - Compact inline label (left) + tabular numeric readout (right)
 * - Bouncy 4dp parting handle that splits smoothly into two caps around text edges
 * - 1:1 pixel-tracking drag + spring glide on release/tap, immune to HorizontalPager stealing
 */
@Composable
fun SolenneInlineSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    label: String = "",
    valueLabel: String = "",
    leadingIcon: (@Composable () -> Unit)? = null,
    showTicks: Boolean = true,
    trackColor: Color = Color(0xFF151519),
    borderColor: Color = Color.White.copy(alpha = 0.09f),
    fillColor: Color = Color.White.copy(alpha = 0.16f),
    handleColor: Color = Color(0xFFF5F5F7),
    textColor: Color = Color(0xFFF5F5F7),
    activeTextColor: Color = textColor,
    activeDotColor: Color = handleColor.copy(alpha = 0.25f),
    cornerRadius: Dp = 10.dp,
    height: Dp = 40.dp,
    fillContainer: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onCrossSwipe: ((Int) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val clampedTarget = value.coerceIn(0f, 1f)
    var isDragging by remember { mutableStateOf(false) }
    var isHoldingPress by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    var labelWidthPx by remember { mutableFloatStateOf(0f) }
    var readoutWidthPx by remember { mutableFloatStateOf(0f) }
    var lastHapticDecile by remember { mutableIntStateOf(-1) }

    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnCrossSwipe by rememberUpdatedState(onCrossSwipe)

    val animatedFrac = remember { Animatable(clampedTarget) }

    LaunchedEffect(clampedTarget, isDragging) {
        if (!isDragging) {
            animatedFrac.animateTo(
                targetValue = clampedTarget,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
            )
        }
    }

    val handleScaleY by animateFloatAsState(
        targetValue = if (isDragging) 1.35f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 500f),
        label = "inline_slider_scale_y",
    )
    val holdScale by animateFloatAsState(
        targetValue = if (isHoldingPress) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 480f),
        label = "inline_slider_hold_scale",
    )

    val handleStartPx = with(density) { 8.dp.toPx() }
    val handleEndInsetPx = with(density) { 12.dp.toPx() }
    val textInsetPx = with(density) { 16.dp.toPx() }
    val splitRampPx = with(density) { 6.dp.toPx() }
    val insetPadPx = with(density) { 2.dp.toPx() }
    val handleWidthPx = with(density) { 4.dp.toPx() }
    val tickRadiusPx = with(density) { 2.dp.toPx() }
    val capNudgeMaxPx = with(density) { 2.dp.toPx() }

    fun fracFromX(xPx: Float, widthPx: Float): Float {
        val endX = max(handleStartPx, widthPx - handleEndInsetPx)
        val span = (endX - handleStartPx).coerceAtLeast(1f)
        return ((xPx - handleStartPx) / span).coerceIn(0f, 1f)
    }

    fun emitFrac(f: Float) {
        val decile = (f * 10f).roundToInt()
        if (decile != lastHapticDecile) {
            lastHapticDecile = decile
            if (decile == 0 || decile == 10 || isDragging) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        currentOnChange(f)
    }

    val shape = RoundedCornerShape(cornerRadius)
    val sizeMod = if (fillContainer) modifier.fillMaxSize() else modifier.height(height)

    Box(
        modifier = sizeMod
            .graphicsLayer {
                scaleX = holdScale
                scaleY = holdScale
            }
            .clip(shape)
            .background(trackColor)
            .border(1.dp, borderColor, shape)
            .onSizeChanged { trackWidthPx = it.width.toFloat() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val hasAuxGestures = currentOnLongPress != null || currentOnCrossSwipe != null

                    if (!hasAuxGestures) {
                        down.consume()
                        isDragging = true
                        val startF = fracFromX(startPos.x, w)
                        scope.launch { animatedFrac.snapTo(startF) }
                        emitFrac(startF)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                change.consume()
                                val f = fracFromX(change.position.x, w)
                                scope.launch { animatedFrac.snapTo(f) }
                                emitFrac(f)
                            }
                        } finally {
                            isDragging = false
                            currentOnFinish()
                        }
                    } else {
                        var lockedHorizontal = false
                        var crossSwiped = false
                        var longPressed = false
                        val longPressJob: Job? = if (currentOnLongPress != null) {
                            scope.launch {
                                delay(110L)
                                if (!lockedHorizontal && !crossSwiped) isHoldingPress = true
                                delay(290L)
                                if (!lockedHorizontal && !crossSwiped) {
                                    isHoldingPress = false
                                    longPressed = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnLongPress?.invoke()
                                }
                            }
                        } else null
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    longPressJob?.cancel()
                                    if (!lockedHorizontal && !crossSwiped && !longPressed) {
                                        change.consume()
                                        val tapF = fracFromX(change.position.x, w)
                                        scope.launch { animatedFrac.snapTo(tapF) }
                                        emitFrac(tapF)
                                        currentOnFinish()
                                    }
                                    break
                                }
                                if (longPressed) {
                                    change.consume()
                                    continue
                                }
                                val dx = abs(change.position.x - startPos.x)
                                val dy = abs(change.position.y - startPos.y)
                                if (!lockedHorizontal) {
                                    if (dx > 8f && dx >= dy) {
                                        longPressJob?.cancel()
                                        lockedHorizontal = true
                                        isDragging = true
                                        change.consume()
                                        val f = fracFromX(change.position.x, w)
                                        scope.launch { animatedFrac.snapTo(f) }
                                        emitFrac(f)
                                    } else if (currentOnCrossSwipe != null && dy > 28f && dy > dx * 1.35f) {
                                        longPressJob?.cancel()
                                        crossSwiped = true
                                        change.consume()
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnCrossSwipe?.invoke(if (change.position.y < startPos.y) 1 else -1)
                                        break
                                    } else if (dx > 14f || dy > 14f) {
                                        longPressJob?.cancel()
                                    }
                                } else {
                                    change.consume()
                                    val f = fracFromX(change.position.x, w)
                                    scope.launch { animatedFrac.snapTo(f) }
                                    emitFrac(f)
                                }
                            }
                        } finally {
                            longPressJob?.cancel()
                            isHoldingPress = false
                            if (isDragging) {
                                isDragging = false
                                currentOnFinish()
                            }
                        }
                    }
                }
            },
    ) {
        // Inset fill, 10 tick dots, and parting thumb handle
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val endX = max(handleStartPx, w - handleEndInsetPx)
            val frac = animatedFrac.value.coerceIn(0f, 1f)
            val handleX = handleStartPx + frac * (endX - handleStartPx)

            // 1. Inset fill (slides inside 2dp horizontal inset)
            val fillRight = if (handleX >= endX - 0.5f) w - insetPadPx else (handleX + handleWidthPx * 2f).coerceAtMost(w - insetPadPx)
            val fillW = (fillRight - insetPadPx).coerceAtLeast(0f)
            val cr = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            if (fillW > 0f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(insetPadPx, 0f),
                    size = Size(fillW, h),
                    cornerRadius = cr,
                )
            }

            // Text bounds for tick hiding & thumb parting
            val hasLabel = label.isNotEmpty() || leadingIcon != null
            val hasReadout = valueLabel.isNotEmpty()
            val labelStart = textInsetPx
            val labelEnd = textInsetPx + labelWidthPx
            val readoutStart = w - textInsetPx - readoutWidthPx
            val readoutEnd = w - textInsetPx

            // 2. Ten evenly spaced snap-stop dots, hidden where overlapping text
            if (showTicks && endX > handleStartPx + 8f) {
                val idleDotColor = textColor.copy(alpha = 0.25f)
                for (i in 0 until INLINE_STOP_COUNT) {
                    val tx = handleStartPx + (i.toFloat() / (INLINE_STOP_COUNT - 1)) * (endX - handleStartPx) + handleWidthPx * 0.5f
                    val hitsLabel = hasLabel && labelWidthPx > 0f && (tx + tickRadiusPx >= labelStart && tx - tickRadiusPx <= labelEnd)
                    val hitsReadout = hasReadout && readoutWidthPx > 0f && (tx + tickRadiusPx >= readoutStart && tx - tickRadiusPx <= readoutEnd)
                    if (!hitsLabel && !hitsReadout) {
                        drawCircle(
                            color = if (tx <= fillRight) activeDotColor else idleDotColor,
                            radius = tickRadiusPx,
                            center = Offset(tx, h * 0.5f),
                        )
                    }
                }
            }

            // 3. Parting thumb handle (top cap, center stem, bottom cap)
            fun overlapAmount(start: Float, end: Float): Float {
                if (end <= start) return 0f
                val left = (handleX + handleWidthPx - start) / splitRampPx
                val right = (end - handleX) / splitRampPx
                return max(0f, min(1f, min(left, right)))
            }
            val split = max(
                if (hasLabel) overlapAmount(labelStart, labelEnd) else 0f,
                if (hasReadout) overlapAmount(readoutStart, readoutEnd) else 0f,
            )
            val stemAlpha = (1f - split).coerceIn(0f, 1f)

            val baseHandleH = min(h * 0.62f, 24.dp.toPx())
            val scaledH = (baseHandleH * handleScaleY).coerceAtMost(h - 4.dp.toPx())
            val topY = (h - scaledH) * 0.5f
            val bottomY = topY + scaledH
            val cx = handleX + handleWidthPx * 0.5f
            val capR = handleWidthPx * 0.5f
            val nudge = split * capNudgeMaxPx

            // Stem
            if (stemAlpha > 0.01f) {
                drawRoundRect(
                    color = handleColor.copy(alpha = stemAlpha),
                    topLeft = Offset(handleX, topY),
                    size = Size(handleWidthPx, scaledH),
                    cornerRadius = CornerRadius(capR, capR),
                )
            }
            // Top & bottom cap dots (stay opaque and nudge outward around text)
            drawCircle(
                color = handleColor,
                radius = capR,
                center = Offset(cx, (topY + capR - nudge).coerceAtLeast(capR + 1f)),
            )
            drawCircle(
                color = handleColor,
                radius = capR,
                center = Offset(cx, (bottomY - capR + nudge).coerceAtMost(h - capR - 1f)),
            )
        }

        // Inline label (left) + numeric readout (right)
        if (label.isNotEmpty() || leadingIcon != null || valueLabel.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            ) {
                if (label.isNotEmpty() || leadingIcon != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .widthIn(max = 180.dp)
                            .onSizeChanged { labelWidthPx = it.width.toFloat() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        if (leadingIcon != null) leadingIcon()
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                color = if (animatedFrac.value > 0.22f) activeTextColor else textColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (valueLabel.isNotEmpty()) {
                    Text(
                        text = valueLabel,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = if (animatedFrac.value > 0.82f) activeTextColor else textColor,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .onSizeChanged { readoutWidthPx = it.width.toFloat() },
                    )
                }
            }
        }
    }
}

/**
 * Vertical counterpart of SolenneInlineSlider (for vertical Deck tiles & Music volume bar):
 * - Bottom-up inset fill, 10 vertical tick dots, bouncy horizontal parting thumb
 * - Vertical-axis lock so HorizontalPager swipes pass cleanly over vertical Deck tiles
 */
@Composable
fun SolenneInlineVerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    label: String = "",
    valueLabel: String = "",
    topIcon: (@Composable () -> Unit)? = null,
    isSlim: Boolean = false,
    showTicks: Boolean = true,
    trackColor: Color = Color(0xFF151519),
    borderColor: Color = Color.White.copy(alpha = 0.09f),
    fillColor: Color = Color.White.copy(alpha = 0.16f),
    handleColor: Color = Color(0xFFF5F5F7),
    textColor: Color = Color(0xFFF5F5F7),
    activeTextColor: Color = textColor,
    activeDotColor: Color = handleColor.copy(alpha = 0.25f),
    cornerRadius: Dp = 12.dp,
    onLongPress: (() -> Unit)? = null,
    onCrossSwipe: ((Int) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val clampedTarget = value.coerceIn(0f, 1f)
    var isDragging by remember { mutableStateOf(false) }
    var isHoldingPress by remember { mutableStateOf(false) }
    var topContentHeightPx by remember { mutableFloatStateOf(0f) }
    var bottomContentHeightPx by remember { mutableFloatStateOf(0f) }
    var lastHapticDecile by remember { mutableIntStateOf(-1) }

    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnCrossSwipe by rememberUpdatedState(onCrossSwipe)

    val animatedFrac = remember { Animatable(clampedTarget) }

    LaunchedEffect(clampedTarget, isDragging) {
        if (!isDragging) {
            animatedFrac.animateTo(
                targetValue = clampedTarget,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
            )
        }
    }

    val handleScaleX by animateFloatAsState(
        targetValue = if (isDragging) 1.35f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 500f),
        label = "inline_vslider_scale_x",
    )
    val holdScale by animateFloatAsState(
        targetValue = if (isHoldingPress) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 480f),
        label = "inline_vslider_hold_scale",
    )

    val handleInsetPx = with(density) { 10.dp.toPx() }
    val textInsetPx = with(density) { 10.dp.toPx() }
    val splitRampPx = with(density) { 6.dp.toPx() }
    val insetPadPx = with(density) { 2.dp.toPx() }
    val handleThickPx = with(density) { 4.dp.toPx() }
    val tickRadiusPx = with(density) { 1.8.dp.toPx() }
    val capNudgeMaxPx = with(density) { 2.dp.toPx() }

    fun fracFromY(yPx: Float, heightPx: Float): Float {
        val topY = handleInsetPx
        val bottomY = max(topY + 1f, heightPx - handleInsetPx)
        return (1f - ((yPx - topY) / (bottomY - topY))).coerceIn(0f, 1f)
    }

    fun emitFrac(f: Float) {
        val decile = (f * 10f).roundToInt()
        if (decile != lastHapticDecile) {
            lastHapticDecile = decile
            if (decile == 0 || decile == 10 || isDragging) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        currentOnChange(f)
    }

    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = holdScale
                scaleY = holdScale
            }
            .clip(shape)
            .background(trackColor)
            .border(1.dp, borderColor, shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    var lockedVertical = false
                    var moved = false
                    var crossSwiped = false
                    var longPressed = false
                    val longPressJob: Job? = if (currentOnLongPress != null) {
                        scope.launch {
                            delay(110L)
                            if (!lockedVertical && !moved && !crossSwiped) isHoldingPress = true
                            delay(290L)
                            if (!lockedVertical && !moved && !crossSwiped) {
                                isHoldingPress = false
                                longPressed = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnLongPress?.invoke()
                            }
                        }
                    } else null
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                longPressJob?.cancel()
                                if (!moved && !lockedVertical && !crossSwiped && !longPressed) {
                                    val tapF = fracFromY(change.position.y, h)
                                    scope.launch { animatedFrac.snapTo(tapF) }
                                    emitFrac(tapF)
                                    currentOnFinish()
                                }
                                break
                            }
                            if (longPressed) {
                                change.consume()
                                continue
                            }
                            val dx = abs(change.position.x - startPos.x)
                            val dy = abs(change.position.y - startPos.y)
                            if (!lockedVertical) {
                                if (dy > 6f && dy >= dx) {
                                    longPressJob?.cancel()
                                    lockedVertical = true
                                    moved = true
                                    isDragging = true
                                    change.consume()
                                    val f = fracFromY(change.position.y, h)
                                    scope.launch { animatedFrac.snapTo(f) }
                                    emitFrac(f)
                                } else if (currentOnCrossSwipe != null && dx > 28f && dx > dy * 1.25f) {
                                    longPressJob?.cancel()
                                    crossSwiped = true
                                    moved = true
                                    change.consume()
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnCrossSwipe?.invoke(if (change.position.x < startPos.x) 1 else -1)
                                    break
                                } else if (currentOnCrossSwipe == null && dx > 12f && dx > dy * 1.25f) {
                                    longPressJob?.cancel()
                                    // Horizontal swipe — yield cleanly to HorizontalPager
                                    break
                                } else if (dx > 14f || dy > 14f) {
                                    longPressJob?.cancel()
                                }
                            } else {
                                change.consume()
                                val f = fracFromY(change.position.y, h)
                                scope.launch { animatedFrac.snapTo(f) }
                                emitFrac(f)
                            }
                        }
                    } finally {
                        longPressJob?.cancel()
                        isHoldingPress = false
                        if (isDragging) {
                            isDragging = false
                            currentOnFinish()
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val topBound = handleInsetPx
            val bottomBound = max(topBound + 1f, h - handleInsetPx)
            val frac = animatedFrac.value.coerceIn(0f, 1f)
            val handleY = bottomBound - frac * (bottomBound - topBound)

            // 1. Bottom-up inset fill
            val fillTop = if (frac >= 0.995f) insetPadPx else (handleY - handleThickPx * 1.5f).coerceAtLeast(insetPadPx)
            val fillH = (h - insetPadPx - fillTop).coerceAtLeast(0f)
            val cr = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            if (fillH > 0f && frac > 0.005f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(0f, fillTop),
                    size = Size(w, fillH),
                    cornerRadius = cr,
                )
            }

            val hasTop = topIcon != null || label.isNotEmpty()
            val hasBottom = valueLabel.isNotEmpty()
            val topStart = textInsetPx
            val topEnd = textInsetPx + topContentHeightPx
            val botStart = h - textInsetPx - bottomContentHeightPx
            val botEnd = h - textInsetPx

            // 2. Ten vertical tick dots
            if (showTicks && bottomBound > topBound + 8f) {
                val idleDotColor = textColor.copy(alpha = 0.25f)
                for (i in 0 until INLINE_STOP_COUNT) {
                    val ty = topBound + (i.toFloat() / (INLINE_STOP_COUNT - 1)) * (bottomBound - topBound)
                    val hitsTop = hasTop && topContentHeightPx > 0f && (ty + tickRadiusPx >= topStart && ty - tickRadiusPx <= topEnd)
                    val hitsBot = hasBottom && bottomContentHeightPx > 0f && (ty + tickRadiusPx >= botStart && ty - tickRadiusPx <= botEnd)
                    if (!hitsTop && !hitsBot) {
                        drawCircle(
                            color = if (ty >= fillTop && frac > 0.005f) activeDotColor else idleDotColor,
                            radius = tickRadiusPx,
                            center = Offset(w * 0.5f, ty),
                        )
                    }
                }
            }

            // 3. Horizontal parting thumb handle
            fun overlapAmount(start: Float, end: Float): Float {
                if (end <= start) return 0f
                val a = (handleY + handleThickPx - start) / splitRampPx
                val b = (end - handleY) / splitRampPx
                return max(0f, min(1f, min(a, b)))
            }
            val split = max(
                if (hasTop) overlapAmount(topStart, topEnd) else 0f,
                if (hasBottom) overlapAmount(botStart, botEnd) else 0f,
            )
            val stemAlpha = (1f - split).coerceIn(0f, 1f)

            val baseW = min(w * 0.54f, 24.dp.toPx())
            val scaledW = (baseW * handleScaleX).coerceAtMost(w - 6.dp.toPx())
            val leftX = (w - scaledW) * 0.5f
            val rightX = leftX + scaledW
            val capR = handleThickPx * 0.5f
            val nudge = split * capNudgeMaxPx

            if (stemAlpha > 0.01f) {
                drawRoundRect(
                    color = handleColor.copy(alpha = stemAlpha),
                    topLeft = Offset(leftX, handleY - capR),
                    size = Size(scaledW, handleThickPx),
                    cornerRadius = CornerRadius(capR, capR),
                )
            }
            drawCircle(
                color = handleColor,
                radius = capR,
                center = Offset((leftX + capR - nudge).coerceAtLeast(capR + 1f), handleY),
            )
            drawCircle(
                color = handleColor,
                radius = capR,
                center = Offset((rightX - capR + nudge).coerceAtMost(w - capR - 1f), handleY),
            )
        }

        if (topIcon != null || label.isNotEmpty() || valueLabel.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 10.dp, horizontal = if (isSlim) 4.dp else 8.dp),
            ) {
                if (topIcon != null || label.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .onSizeChanged { topContentHeightPx = it.height.toFloat() },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (topIcon != null) topIcon()
                        if (label.isNotEmpty()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = label,
                                color = if (animatedFrac.value > 0.80f) activeTextColor else textColor,
                                fontSize = if (isSlim) 9.sp else 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (valueLabel.isNotEmpty()) {
                    Text(
                        text = valueLabel,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = if (animatedFrac.value > 0.18f) activeTextColor else textColor,
                        fontSize = if (isSlim) 10.5.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { bottomContentHeightPx = it.height.toFloat() },
                    )
                }
            }
        }
    }
}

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

    // Smoothly glide across 250ms playback ticks using LinearEasing on RenderThread
    // (keeps parent MusicScreen at 4Hz instead of 60Hz while seekbar stays silky 60 FPS).
    val clampedValue = value.coerceIn(0f, 1f)
    val fillAnim = remember { Animatable(clampedValue) }
    LaunchedEffect(clampedValue, isDragging) {
        if (isDragging) {
            fillAnim.snapTo(clampedValue)
        } else {
            val delta = clampedValue - fillAnim.value
            val absDelta = kotlin.math.abs(delta)
            when {
                absDelta > 0.03f -> fillAnim.animateTo(clampedValue, tween(durationMillis = 180, easing = AppleFluidEasing))
                delta > 0.0001f -> fillAnim.animateTo(clampedValue, tween(durationMillis = 260, easing = LinearEasing))
                else -> fillAnim.snapTo(clampedValue)
            }
        }
    }
    val displayFill = if (isDragging) clampedValue else fillAnim.value

    val fillColor by animateColorAsState(
        targetValue = if (isDragging) Color.White.copy(alpha = 0.94f) else activeColor,
        animationSpec = tween(160, easing = AppleFluidEasing),
        label = "scrubber_fill_c",
    )
    val bgTrackColor by animateColorAsState(
        targetValue = if (isDragging) Color.White.copy(alpha = 0.30f) else trackColor,
        animationSpec = tween(160, easing = AppleFluidEasing),
        label = "scrubber_track_c",
    )

    Box(
        modifier = modifier
            .height(30.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isDragging = true
                    val startFrac = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    currentOnChange(startFrac)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            currentOnChange(frac)
                        }
                    } finally {
                        isDragging = false
                        currentOnFinish()
                    }
                }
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
 * Zero-recomposition 60 FPS Apple Music pill scrubber: reads progressProvider() ONLY inside
 * the Canvas draw pass so parent screens recompose 0 times/sec while the pill glides at 60 FPS.
 */
@Composable
fun LiveSolenneScrubber(
    progressProvider: () -> Float,
    onDragChange: (Float) -> Unit,
    onDragFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = Color.White.copy(alpha = 0.62f),
    trackColor: Color = Color.White.copy(alpha = 0.22f),
    idleHeight: Dp = 7.dp,
    activeHeight: Dp = 11.dp,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val curOnChange by rememberUpdatedState(onDragChange)
    val curOnFinish by rememberUpdatedState(onDragFinished)
    val curProgress by rememberUpdatedState(progressProvider)

    val barHeight by animateDpAsState(
        targetValue = if (isDragging) activeHeight else idleHeight,
        animationSpec = tween(durationMillis = 180, easing = AppleFluidEasing),
        label = "live_scrub_h",
    )
    val fillColor by animateColorAsState(
        targetValue = if (isDragging) Color.White.copy(alpha = 0.94f) else activeColor,
        animationSpec = tween(160, easing = AppleFluidEasing),
        label = "live_scrub_fc",
    )
    val bgTrackColor by animateColorAsState(
        targetValue = if (isDragging) Color.White.copy(alpha = 0.30f) else trackColor,
        animationSpec = tween(160, easing = AppleFluidEasing),
        label = "live_scrub_tc",
    )

    Box(
        modifier = modifier
            .height(30.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isDragging = true
                    val startFrac = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    dragFrac = startFrac
                    curOnChange(startFrac)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            dragFrac = frac
                            curOnChange(frac)
                        }
                    } finally {
                        val finalFrac = dragFrac
                        isDragging = false
                        curOnFinish(finalFrac)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(barHeight)) {
            val frac = (if (isDragging) dragFrac else curProgress()).coerceIn(0f, 1f)
            val h = size.height
            val r = CornerRadius(h / 2f, h / 2f)
            drawRoundRect(
                color = bgTrackColor,
                topLeft = Offset.Zero,
                size = Size(size.width, h),
                cornerRadius = r,
            )
            val fillW = (size.width * frac).coerceAtLeast(if (frac > 0.005f) h else 0f)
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
        targetValue = if (isDragging) Color.White.copy(alpha = 0.94f) else activeColor,
        animationSpec = tween(160, easing = AppleFluidEasing),
        label = "v_scrubber_fill_c",
    )
    val bgTrackColor by animateColorAsState(
        targetValue = if (isDragging) Color.White.copy(alpha = 0.30f) else trackColor,
        animationSpec = tween(160, easing = AppleFluidEasing),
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
