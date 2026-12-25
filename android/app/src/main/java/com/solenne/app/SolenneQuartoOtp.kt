package com.solenne.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class QuartoOtpPhase {
    IDLE,
    FILLING,
    CHECKING,
    OK,
    ERROR,
}

private val QuartoEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val QuartoSparkEase = CubicBezierEasing(0.35f, 0f, 0.15f, 1f)
private val QuartoMergeEase = CubicBezierEasing(0.55f, 0f, 0.2f, 1f)

private data class QuartoMote(
    val angleRad: Float,
    val distDp: Float,
    val radiusDp: Float,
    val pale: Boolean,
)

private const val QUARTO_COUNT = 6

@Composable
fun SolenneQuartoOtpField(
    code: String,
    onCodeChange: (String) -> Unit,
    phase: QuartoOtpPhase,
    errorMessage: String?,
    onComplete: (String) -> Unit,
    onSuccessAnimationComplete: () -> Unit = {},
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalHomePalette.current
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    // Per-slot landing animations (digit pop-in, glow pulse, border spark lap)
    val digitScales = remember { List(QUARTO_COUNT) { Animatable(1f) } }
    val glowProgress = remember { List(QUARTO_COUNT) { Animatable(0f) } }
    val sparkProgress = remember { List(QUARTO_COUNT) { Animatable(0f) } }
    var prevCode by remember { mutableStateOf(code) }

    // Fold -> Circuit -> Wired -> Merge -> Seal sequence
    val foldProgress = remember { Animatable(0f) }
    val wireProgress = remember { Animatable(0f) }
    val mergeProgress = remember { Animatable(0f) }
    val sealProgress = remember { Animatable(0f) }
    val checkProgress = remember { Animatable(0f) }
    val sheenProgress = remember { Animatable(0f) }
    val ring1Progress = remember { Animatable(0f) }
    val ring2Progress = remember { Animatable(0f) }
    val moteProgress = remember { Animatable(0f) }
    var isWired by remember { mutableStateOf(false) }

    val motes = remember {
        List(18) { i ->
            val jitter = (((i * 37) % 11) - 5) * 0.045f
            val angle = (i.toFloat() / 18f) * (2f * PI.toFloat()) + jitter
            val dist = 62f + ((i * 29) % 46)
            val rad = when {
                i % 5 == 0 -> 4.0f
                i % 3 == 0 -> 2.0f
                else -> 3.0f
            }
            QuartoMote(angleRad = angle, distDp = dist, radiusDp = rad, pale = (i % 4 == 1))
        }
    }

    // Auto-focus on entry so keyboard appears cleanly
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
    }

    // Per-digit landing animations + auto-submit on 6th digit
    LaunchedEffect(code) {
        if (!reducedMotion) {
            for (i in 0 until QUARTO_COUNT) {
                val prevCh = prevCode.getOrNull(i)
                val nextCh = code.getOrNull(i)
                if (nextCh != null && nextCh != prevCh) {
                    launch {
                        digitScales[i].snapTo(1.35f)
                        digitScales[i].animateTo(1f, tween(340, easing = QuartoEase))
                    }
                    launch {
                        glowProgress[i].snapTo(0f)
                        glowProgress[i].animateTo(1f, tween(600, easing = FastOutSlowInEasing))
                    }
                    launch {
                        sparkProgress[i].snapTo(0f)
                        sparkProgress[i].animateTo(1f, tween(680, easing = QuartoSparkEase))
                    }
                }
            }
        }
        prevCode = code
        if (code.length == QUARTO_COUNT && phase != QuartoOtpPhase.CHECKING && phase != QuartoOtpPhase.OK) {
            delay(if (reducedMotion) 0L else 320L)
            onComplete(code)
        }
    }

    // Fold / Circuit / Merge / Seal choreography driven by phase
    LaunchedEffect(phase) {
        when (phase) {
            QuartoOtpPhase.CHECKING -> {
                isWired = false
                mergeProgress.snapTo(0f)
                sealProgress.snapTo(0f)
                checkProgress.snapTo(0f)
                sheenProgress.snapTo(0f)
                ring1Progress.snapTo(0f)
                ring2Progress.snapTo(0f)
                moteProgress.snapTo(0f)
                if (!reducedMotion) {
                    foldProgress.animateTo(1f, tween(680, easing = QuartoEase))
                    // Charge all 6 boxes + grow connecting filaments
                    for (i in 0 until QUARTO_COUNT) {
                        launch {
                            delay(i * 40L)
                            sparkProgress[i].snapTo(0f)
                            sparkProgress[i].animateTo(1f, tween(680, easing = QuartoSparkEase))
                        }
                    }
                    wireProgress.animateTo(1f, tween(420, easing = QuartoEase))
                }
            }

            QuartoOtpPhase.OK -> {
                if (reducedMotion) {
                    isWired = true
                    mergeProgress.snapTo(1f)
                    sealProgress.snapTo(1f)
                    checkProgress.snapTo(1f)
                    delay(520L)
                    onSuccessAnimationComplete()
                } else {
                    if (foldProgress.value < 0.99f) {
                        foldProgress.animateTo(1f, tween(560, easing = QuartoEase))
                    }
                    if (wireProgress.value < 0.99f) {
                        wireProgress.animateTo(1f, tween(380, easing = QuartoEase))
                    }
                    isWired = true
                    coroutineScope {
                        for (i in 0 until QUARTO_COUNT) {
                            launch {
                                glowProgress[i].snapTo(0f)
                                glowProgress[i].animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                            }
                        }
                    }
                    mergeProgress.animateTo(1f, tween(480, easing = QuartoMergeEase))
                    coroutineScope {
                        launch {
                            sealProgress.animateTo(
                                1f,
                                spring(
                                    dampingRatio = 0.76f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                            )
                        }
                        launch {
                            delay(70L)
                            ring1Progress.animateTo(1f, tween(860, easing = QuartoEase))
                        }
                        launch {
                            delay(180L)
                            ring2Progress.animateTo(1f, tween(1120, easing = QuartoEase))
                        }
                        launch {
                            delay(220L)
                            checkProgress.animateTo(1f, tween(420, easing = QuartoEase))
                        }
                        launch {
                            delay(360L)
                            sheenProgress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
                        }
                        launch {
                            delay(50L)
                            moteProgress.animateTo(1f, tween(1220, easing = QuartoEase))
                        }
                    }
                    // Brief calm pause after all motes & rings settle before entering Dock Mode
                    delay(320L)
                    onSuccessAnimationComplete()
                }
            }

            QuartoOtpPhase.ERROR, QuartoOtpPhase.IDLE, QuartoOtpPhase.FILLING -> {
                isWired = false
                if (mergeProgress.value > 0f) mergeProgress.snapTo(0f)
                if (sealProgress.value > 0f) sealProgress.snapTo(0f)
                if (wireProgress.value > 0f) {
                    wireProgress.animateTo(0f, tween(200, easing = LinearEasing))
                }
                if (foldProgress.value > 0f) {
                    foldProgress.animateTo(0f, tween(360, easing = QuartoEase))
                }
            }
        }
    }

    // Blinking caret alpha
    val infiniteTransition = rememberInfiniteTransition(label = "quarto_caret")
    val caretPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "quarto_caret_phase",
    )
    val caretAlpha = if (caretPhase < 0.55f) 1f else 0f

    // Monochrome theme colors (Claude Dark & Creamy Light) + statusGreen on verified + destructive on error
    val inkPrimary = palette.textPrimary
    val okColor = palette.statusGreen
    val okTileBg = if (palette.isDark) Color(0xFF1A2921) else Color(0xFFE7F5EC)
    val errColor = palette.destructive
    val errTileBg = palette.destructive.copy(alpha = if (palette.isDark) 0.14f else 0.09f)

    val wireColor by animateColorAsState(
        targetValue = if (isWired) okColor else inkPrimary.copy(alpha = 0.72f),
        animationSpec = tween(280, easing = QuartoEase),
        label = "quarto_wire_color",
    )

    val tileW = 46.dp
    val tileH = 54.dp
    val rowGap = 8.dp
    val foldGapX = 22.dp
    val foldGapY = 18.dp
    val stageHeight = 168.dp

    val tileWPx = with(density) { tileW.toPx() }
    val tileHPx = with(density) { tileH.toPx() }
    val rowGapPx = with(density) { rowGap.toPx() }
    val foldGapXPx = with(density) { foldGapX.toPx() }
    val foldGapYPx = with(density) { foldGapY.toPx() }

    val busy = phase == QuartoOtpPhase.CHECKING || phase == QuartoOtpPhase.OK
    val activeIndex = code.length.coerceAtMost(QUARTO_COUNT - 1)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(stageHeight)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !busy,
                    onClick = { runCatching { focusRequester.requestFocus() } },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Hidden numeric text field capturing keyboard + paste
            if (!busy) {
                BasicTextField(
                    value = code,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(QUARTO_COUNT)
                        onCodeChange(digits)
                    },
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0.01f)
                        .focusRequester(focusRequester)
                        .onFocusChanged { isFocused = it.isFocused },
                    textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                    cursorBrush = SolidColor(Color.Transparent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (code.length == QUARTO_COUNT) onComplete(code)
                        },
                    ),
                )
            }

            // Connecting filaments behind the 3x2 folded grid
            val wp = wireProgress.value
            val mp = mergeProgress.value
            if (wp > 0.001f && mp < 0.99f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val colX = floatArrayOf(
                        cx - (tileWPx + foldGapXPx),
                        cx,
                        cx + (tileWPx + foldGapXPx),
                    )
                    val rowY = floatArrayOf(
                        cy - (tileHPx + foldGapYPx) / 2f,
                        cy + (tileHPx + foldGapYPx) / 2f,
                    )
                    val wireAlpha = (1f - mp).coerceIn(0f, 1f)
                    val wireScale = (wp * (1f - mp * 0.8f)).coerceIn(0f, 1f)
                    val strokePx = 2.5.dp.toPx()

                    // 4 horizontal filaments (2 top, 2 bottom)
                    for (r in 0..1) {
                        for (c in 0..1) {
                            val startX = colX[c] + tileWPx / 2f
                            val endX = startX + foldGapXPx * wireScale
                            drawLine(
                                color = wireColor.copy(alpha = wireAlpha),
                                start = Offset(startX, rowY[r]),
                                end = Offset(endX, rowY[r]),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                    // 3 vertical filaments (left, center, right)
                    for (c in 0..2) {
                        val startY = rowY[0] + tileHPx / 2f
                        val endY = startY + foldGapYPx * wireScale
                        drawLine(
                            color = wireColor.copy(alpha = wireAlpha),
                            start = Offset(colX[c], startY),
                            end = Offset(colX[c], endY),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            // 6 animated digit tiles
            val fp = foldProgress.value
            if (mp < 0.99f) {
                for (i in 0 until QUARTO_COUNT) {
                    val digitChar = code.getOrNull(i)?.toString().orEmpty()
                    val isSlotActive = isFocused && !busy && i == activeIndex && phase != QuartoOtpPhase.ERROR

                    // Flat row position relative to Box center
                    val rowX = (i - 2.5f) * (tileWPx + rowGapPx)
                    val rowY = 0f

                    // Folded 3x2 accordion position (0,2,4 top row; 1,3,5 bottom row)
                    val col = i / 2
                    val row = i % 2
                    val foldX = (col - 1f) * (tileWPx + foldGapXPx)
                    val foldY = (row - 0.5f) * (tileHPx + foldGapYPx)

                    val curX = rowX + (foldX - rowX) * fp
                    val curY = rowY + (foldY - rowY) * fp
                    val finalX = curX * (1f - mp)
                    val finalY = curY * (1f - mp)
                    val tileScale = (1f - 0.04f * sin(fp * PI.toFloat())) * (1f - 0.7f * mp)
                    val tileAlpha = (1f - mp).coerceIn(0f, 1f)

                    val targetTileBg = when {
                        isWired -> okTileBg
                        phase == QuartoOtpPhase.ERROR -> errTileBg
                        isSlotActive || phase == QuartoOtpPhase.CHECKING -> palette.cardRaised
                        else -> palette.card
                    }
                    val targetTileBorder = when {
                        isWired -> okColor
                        phase == QuartoOtpPhase.ERROR -> errColor
                        phase == QuartoOtpPhase.CHECKING -> inkPrimary.copy(alpha = 0.62f)
                        isSlotActive -> inkPrimary
                        digitChar.isNotEmpty() -> palette.border
                        else -> palette.hairline
                    }
                    val tileBg by animateColorAsState(
                        targetValue = targetTileBg,
                        animationSpec = tween(260, easing = QuartoEase),
                        label = "quarto_tile_bg_$i",
                    )
                    val tileBorderColor by animateColorAsState(
                        targetValue = targetTileBorder,
                        animationSpec = tween(260, easing = QuartoEase),
                        label = "quarto_tile_border_$i",
                    )
                    val tileBorderWidth = if (isWired || isSlotActive || phase == QuartoOtpPhase.ERROR || phase == QuartoOtpPhase.CHECKING) 1.5.dp else 1.dp
                    val digitColor = when {
                        isWired -> okColor
                        phase == QuartoOtpPhase.ERROR -> errColor
                        else -> inkPrimary
                    }

                    val gProg = glowProgress[i].value
                    val sProg = sparkProgress[i].value

                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = finalX
                                translationY = finalY
                                scaleX = tileScale
                                scaleY = tileScale
                                alpha = tileAlpha
                            }
                            .size(width = tileW, height = tileH),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Subtle focus halo ring (pure monochrome)
                        if (isSlotActive) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.12f
                                        scaleY = 1.10f
                                    }
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(inkPrimary.copy(alpha = 0.08f)),
                            )
                        }

                        // Soft radial landing glow
                        if (gProg in 0.001f..0.999f) {
                            val glowAlpha = if (gProg < 0.42f) (gProg / 0.42f) * 0.45f else ((1f - gProg) / 0.58f) * 0.45f
                            val glowScale = 0.90f + 0.28f * gProg
                            val glowTint = if (isWired) okColor else inkPrimary
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = glowScale
                                        scaleY = glowScale
                                    }
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(glowTint.copy(alpha = glowAlpha), Color.Transparent),
                                        ),
                                        RoundedCornerShape(18.dp),
                                    ),
                            )
                        }

                        // Tile body
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(tileBg)
                                .border(tileBorderWidth, tileBorderColor, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (digitChar.isNotEmpty()) {
                                Text(
                                    text = digitChar,
                                    color = digitColor,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    modifier = Modifier.graphicsLayer {
                                        val sc = digitScales[i].value
                                        scaleX = sc
                                        scaleY = sc
                                    },
                                )
                            } else if (isSlotActive) {
                                // Crisp monochrome blinking caret
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .height(22.dp)
                                        .alpha(caretAlpha)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(inkPrimary),
                                )
                            }
                        }

                        // Border spark arc sweeping 1 lap around the tile
                        if (sProg in 0.001f..0.999f) {
                            val sparkAlpha = when {
                                sProg < 0.12f -> sProg / 0.12f
                                sProg > 0.78f -> (1f - sProg) / 0.22f
                                else -> 1f
                            }.coerceIn(0f, 1f)
                            val sparkColor = if (isWired) okColor else inkPrimary
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val rPx = 14.dp.toPx()
                                val inset = 1.dp.toPx()
                                val fullPath = Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            rect = Rect(
                                                left = inset,
                                                top = inset,
                                                right = size.width - inset,
                                                bottom = size.height - inset,
                                            ),
                                            cornerRadius = CornerRadius(rPx, rPx),
                                        ),
                                    )
                                }
                                val pm = PathMeasure()
                                pm.setPath(fullPath, false)
                                val len = pm.length
                                val arcLen = len * 0.30f
                                val head = len * sProg
                                val tail = (head - arcLen).coerceAtLeast(0f)
                                val seg = Path()
                                pm.getSegment(tail, head, seg, true)
                                drawPath(
                                    path = seg,
                                    color = sparkColor.copy(alpha = sparkAlpha * 0.9f),
                                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                        }
                    }
                }
            }

            // Seal tile + shockwave rings + 18 glowing motes on verified
            val sp = sealProgress.value
            if (sp > 0.001f) {
                val r1 = ring1Progress.value
                val r2 = ring2Progress.value
                val mt = moteProgress.value

                // Shockwave rings & motes
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val baseSize = 60.dp.toPx()
                    val baseCorner = 16.dp.toPx()

                    if (r1 in 0.001f..0.999f) {
                        val sc = 0.8f + 1.4f * r1
                        val a = (1f - r1) * 0.78f
                        val w = baseSize * sc
                        drawRoundRect(
                            color = okColor.copy(alpha = a),
                            topLeft = Offset(cx - w / 2f, cy - w / 2f),
                            size = Size(w, w),
                            cornerRadius = CornerRadius(baseCorner * sc, baseCorner * sc),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                    if (r2 in 0.001f..0.999f) {
                        val sc = 0.9f + 2.4f * r2
                        val a = (1f - r2) * 0.40f
                        val w = baseSize * sc
                        drawRoundRect(
                            color = okColor.copy(alpha = a),
                            topLeft = Offset(cx - w / 2f, cy - w / 2f),
                            size = Size(w, w),
                            cornerRadius = CornerRadius(baseCorner * sc, baseCorner * sc),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                    if (mt in 0.001f..0.999f) {
                        val moteAlpha = when {
                            mt < 0.2f -> mt / 0.2f
                            mt > 0.58f -> (1f - mt) / 0.42f
                            else -> 1f
                        }.coerceIn(0f, 1f)
                        val dropPx = 16.dp.toPx() * mt * mt
                        for (m in motes) {
                            val distPx = m.distDp.dp.toPx() * mt
                            val mx = cx + cos(m.angleRad) * distPx
                            val my = cy + sin(m.angleRad) * distPx + dropPx
                            val radPx = m.radiusDp.dp.toPx() * (0.35f + 0.65f * (1f - mt * 0.55f))
                            val tint = if (m.pale) Color.White.copy(alpha = moteAlpha * 0.85f) else okColor.copy(alpha = moteAlpha * 0.9f)
                            drawCircle(color = tint, radius = radPx, center = Offset(mx, my))
                        }
                    }
                }

                // Centered Seal Tile with drawing checkmark + diagonal sheen
                val sealScale = 0.32f + 0.68f * sp
                val cp = checkProgress.value
                val sh = sheenProgress.value
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = sealScale
                            scaleY = sealScale
                            alpha = (sp * 3f).coerceIn(0f, 1f)
                        }
                        .size(60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(okTileBg)
                        .border(2.dp, okColor, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Diagonal sheen sweep
                        if (sh in 0.001f..0.999f) {
                            val offsetX = (-size.width * 1.2f) + (size.width * 2.4f) * sh
                            val sheenAlpha = sin(sh * PI.toFloat()) * 0.35f
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(Color.Transparent, Color.White.copy(alpha = sheenAlpha), Color.Transparent),
                                    start = Offset(offsetX - size.width * 0.4f, 0f),
                                    end = Offset(offsetX + size.width * 0.4f, size.height),
                                ),
                            )
                        }
                        // Animated checkmark stroke
                        if (cp > 0.001f) {
                            val s = size.minDimension / 40f
                            val fullCheck = Path().apply {
                                moveTo(11f * s, 20.5f * s)
                                lineTo(17.5f * s, 27f * s)
                                lineTo(29f * s, 15f * s)
                            }
                            val pm = PathMeasure()
                            pm.setPath(fullCheck, false)
                            val drawn = Path()
                            pm.getSegment(0f, pm.length * cp, drawn, true)
                            drawPath(
                                path = drawn,
                                color = okColor,
                                style = Stroke(
                                    width = 3.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // Fixed-height error / status slot so layout never jumps
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            contentAlignment = Alignment.Center,
        ) {
            val statusMsg = when {
                phase == QuartoOtpPhase.ERROR && !errorMessage.isNullOrBlank() -> errorMessage
                phase == QuartoOtpPhase.CHECKING -> "Verifying code..."
                else -> ""
            }
            if (statusMsg.isNotEmpty()) {
                Text(
                    text = statusMsg,
                    color = if (phase == QuartoOtpPhase.ERROR) errColor else palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 13.sp,
                    fontWeight = if (phase == QuartoOtpPhase.ERROR) FontWeight.Medium else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// =========================================================================
// CLEAN MONOCHROME VECTOR SVG ICONS FOR FIRST-TIME SETUP
// =========================================================================
@Composable
internal fun SolenneWifiSvgIcon(
    color: Color,
    modifier: Modifier = Modifier.size(22.dp),
) {
    Canvas(modifier = modifier) {
        val s = size.minDimension / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Outer arc
        drawArc(
            color = color,
            startAngle = -140f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(2f * s, 5f * s),
            size = Size(20f * s, 20f * s),
            style = stroke,
        )
        // Middle arc
        drawArc(
            color = color,
            startAngle = -136f,
            sweepAngle = 92f,
            useCenter = false,
            topLeft = Offset(5.5f * s, 8.8f * s),
            size = Size(13f * s, 13f * s),
            style = stroke,
        )
        // Inner arc
        drawArc(
            color = color,
            startAngle = -132f,
            sweepAngle = 84f,
            useCenter = false,
            topLeft = Offset(9f * s, 12.6f * s),
            size = Size(6f * s, 6f * s),
            style = stroke,
        )
        // Center dot
        drawCircle(
            color = color,
            radius = 1.35f * s,
            center = Offset(12f * s, 18.6f * s),
        )
    }
}

@Composable
internal fun SolenneUsbSvgIcon(
    color: Color,
    modifier: Modifier = Modifier.size(22.dp),
) {
    Canvas(modifier = modifier) {
        val s = size.minDimension / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // USB connector head
        drawRoundRect(
            color = color,
            topLeft = Offset(7.5f * s, 3.5f * s),
            size = Size(9f * s, 6.5f * s),
            cornerRadius = CornerRadius(1.8f * s, 1.8f * s),
            style = stroke,
        )
        // Grip body
        drawRoundRect(
            color = color,
            topLeft = Offset(6f * s, 10f * s),
            size = Size(12f * s, 5.5f * s),
            cornerRadius = CornerRadius(2.2f * s, 2.2f * s),
            style = stroke,
        )
        // Two pin lines inside head
        drawLine(color, Offset(10.3f * s, 6.2f * s), Offset(10.3f * s, 7.6f * s), 1.5f * s, StrokeCap.Round)
        drawLine(color, Offset(13.7f * s, 6.2f * s), Offset(13.7f * s, 7.6f * s), 1.5f * s, StrokeCap.Round)
        // Cable stem
        drawLine(color, Offset(12f * s, 15.5f * s), Offset(12f * s, 20.5f * s), 1.75f * s, StrokeCap.Round)
    }
}

@Composable
internal fun SolenneQrSvgIcon(
    color: Color,
    modifier: Modifier = Modifier.size(22.dp),
) {
    Canvas(modifier = modifier) {
        val s = size.minDimension / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val r = CornerRadius(1.6f * s, 1.6f * s)
        // Top-left finder
        drawRoundRect(color, Offset(3.5f * s, 3.5f * s), Size(6.5f * s, 6.5f * s), r, style = stroke)
        // Top-right finder
        drawRoundRect(color, Offset(14f * s, 3.5f * s), Size(6.5f * s, 6.5f * s), r, style = stroke)
        // Bottom-left finder
        drawRoundRect(color, Offset(3.5f * s, 14f * s), Size(6.5f * s, 6.5f * s), r, style = stroke)
        // Bottom-right data modules
        drawCircle(color, 1.15f * s, Offset(15.2f * s, 15.2f * s))
        drawCircle(color, 1.15f * s, Offset(19.3f * s, 15.2f * s))
        drawCircle(color, 1.15f * s, Offset(15.2f * s, 19.3f * s))
        drawCircle(color, 1.15f * s, Offset(19.3f * s, 19.3f * s))
    }
}

@Composable
internal fun SolenneKeypadSvgIcon(
    color: Color,
    modifier: Modifier = Modifier.size(22.dp),
) {
    Canvas(modifier = modifier) {
        val s = size.minDimension / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(3f * s, 6.5f * s),
            size = Size(18f * s, 11f * s),
            cornerRadius = CornerRadius(3.5f * s, 3.5f * s),
            style = stroke,
        )
        // 3 subtle code dots inside
        drawCircle(color, 1.25f * s, Offset(8f * s, 12f * s))
        drawCircle(color, 1.25f * s, Offset(12f * s, 12f * s))
        drawCircle(color, 1.25f * s, Offset(16f * s, 12f * s))
    }
}

@Composable
internal fun SolenneChevronRightSvgIcon(
    color: Color,
    modifier: Modifier = Modifier.size(16.dp),
) {
    Canvas(modifier = modifier) {
        val s = size.minDimension / 24f
        val p = Path().apply {
            moveTo(9.5f * s, 6.5f * s)
            lineTo(15f * s, 12f * s)
            lineTo(9.5f * s, 17.5f * s)
        }
        drawPath(
            path = p,
            color = color,
            style = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
