package com.solenne.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

// =========================================================================
// PURE NEUTRAL OLED OBSIDIAN NUMPAD (UNIFIED WITH PC STATS & FOCUS SUITE)
// Full-screen edge-to-edge tactile 2-zone keypad:
//   Left (29%): Live Echo Tape + Inline Math Preview + ESC / TAB / BKSP
//   Right (71%): Tactile 4x4 Numeric & Operator Grid with spring press feedback
// =========================================================================
private val NumBg = Color(0xFF000000)
private val NumCard = Color(0xFF0C0C0D)
private val NumKeyDigit = Color(0xFF0C0C0D)
private val NumKeyOp = Color(0xFF141416)
private val NumKeyPressed = Color(0xFF222226)
private val NumKeyActive = Color(0xFFF5F5F7)
private val NumKeyActivePressed = Color(0xFFDADADE)
private val NumKeyActiveInk = Color(0xFF050506)
private val NumHairline = Color(0x14FFFFFF)
private val NumInk = Color(0xFFF5F5F7)
private val NumInkSec = Color(0xB3F5F5F7)
private val NumInkMuted = Color(0x66F5F5F7)

private enum class NumKeyStyle { DIGIT, OPERATOR, UTILITY, ENTER }

private data class NumKeySpec(
    val label: String,
    val code: String,
    val style: NumKeyStyle = NumKeyStyle.DIGIT,
)

@Composable
fun SolenneNumpadScreen(
    ui: SolenneUiState,
    onSendKey: (String) -> Unit,
    hapticsEnabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    var echoTape by remember { mutableStateOf("") }
    var lastActionLabel by remember { mutableStateOf("READY") }

    // Subtle blinking cursor & breathing live status dot
    val pulseTrans = rememberInfiniteTransition(label = "numPulse")
    val cursorAlpha by pulseTrans.animateFloat(
        initialValue = 0.12f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(680, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cursorAlpha",
    )

    val livePreview = remember(echoTape) { evaluateSimpleMathPreview(echoTape) }

    fun fireKey(label: String, code: String, isStrong: Boolean = false) {
        if (hapticsEnabled) {
            haptics.performHapticFeedback(
                if (isStrong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
            )
        }
        onSendKey(code)
        when (code) {
            "backspace" -> {
                if (echoTape.isNotEmpty()) echoTape = echoTape.dropLast(1)
                lastActionLabel = "BKSP"
            }
            "enter" -> {
                lastActionLabel = if (livePreview != null) "= $livePreview" else "SENT"
                echoTape = ""
            }
            "esc" -> {
                lastActionLabel = "ESC"
                echoTape = ""
            }
            "tab" -> {
                lastActionLabel = "TAB"
            }
            else -> {
                val next = echoTape + label
                echoTape = if (next.length > 16) next.takeLast(16) else next
                lastActionLabel = label
            }
        }
    }

    val digitRows = remember {
        listOf(
            listOf(
                NumKeySpec("7", "7"),
                NumKeySpec("8", "8"),
                NumKeySpec("9", "9"),
                NumKeySpec("÷", "/", NumKeyStyle.OPERATOR),
            ),
            listOf(
                NumKeySpec("4", "4"),
                NumKeySpec("5", "5"),
                NumKeySpec("6", "6"),
                NumKeySpec("×", "*", NumKeyStyle.OPERATOR),
            ),
            listOf(
                NumKeySpec("1", "1"),
                NumKeySpec("2", "2"),
                NumKeySpec("3", "3"),
                NumKeySpec("−", "-", NumKeyStyle.OPERATOR),
            ),
            listOf(
                NumKeySpec("0", "0"),
                NumKeySpec(".", "."),
                NumKeySpec("ENTER", "enter", NumKeyStyle.ENTER),
                NumKeySpec("+", "+", NumKeyStyle.OPERATOR),
            ),
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(NumBg),
    ) {
        val compact = maxHeight < 375.dp
        val padH = if (compact) 10.dp else 14.dp
        val padTop = if (compact) 8.dp else 10.dp
        val padBottom = 24.dp // Clean clearance above bottom pager dots
        val gap = if (compact) 7.dp else 9.dp

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = padH, end = padH, top = padTop, bottom = padBottom),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            // ===== LEFT ZONE (29%): LIVE ECHO DISPLAY + ESC / TAB / BACKSPACE =====
            Column(
                modifier = Modifier
                    .weight(0.29f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                // Live Keystroke Echo Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1.24f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NumCard)
                        .border(0.6.dp, NumHairline, RoundedCornerShape(16.dp))
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (ui.isConnected) NumInk.copy(alpha = 0.45f + 0.55f * cursorAlpha)
                                        else NumInkMuted.copy(alpha = 0.4f),
                                    ),
                            )
                            Text(
                                text = "NUMPAD",
                                color = NumInkMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp,
                            )
                        }

                        if (echoTape.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        echoTape = ""
                                        lastActionLabel = "CLR"
                                    }
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "CLR",
                                    color = NumInkSec,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        } else {
                            Text(
                                text = lastActionLabel,
                                color = NumInkMuted,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = echoTape.ifEmpty { "0" },
                                color = if (echoTape.isEmpty()) NumInkMuted else NumInk,
                                fontSize = if (compact) 23.sp else 27.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                letterSpacing = (-0.6).sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (echoTape.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = 2.dp)
                                        .width(1.8.dp)
                                        .height(if (compact) 20.dp else 23.dp)
                                        .clip(CircleShape)
                                        .background(NumInk.copy(alpha = cursorAlpha)),
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = livePreview != null,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(120)),
                        ) {
                            Text(
                                text = "= ${livePreview.orEmpty()}",
                                color = NumInkMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Utility Stack: ESC, TAB, BACKSPACE
                NumpadKeycap(
                    spec = NumKeySpec("ESC", "esc", NumKeyStyle.UTILITY),
                    compact = compact,
                    modifier = Modifier.fillMaxWidth().weight(0.92f),
                    onClick = { fireKey("ESC", "esc", isStrong = true) },
                )
                NumpadKeycap(
                    spec = NumKeySpec("TAB", "tab", NumKeyStyle.UTILITY),
                    compact = compact,
                    modifier = Modifier.fillMaxWidth().weight(0.92f),
                    onClick = { fireKey("TAB", "tab") },
                )
                NumpadKeycap(
                    spec = NumKeySpec("⌫", "backspace", NumKeyStyle.UTILITY),
                    compact = compact,
                    modifier = Modifier.fillMaxWidth().weight(0.92f),
                    repeatOnHold = true,
                    onClick = { fireKey("⌫", "backspace") },
                )
            }

            // ===== RIGHT ZONE (71%): TACTILE 4x4 NUMERIC & OPERATOR GRID =====
            Column(
                modifier = Modifier
                    .weight(0.71f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                digitRows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        row.forEach { key ->
                            NumpadKeycap(
                                spec = key,
                                compact = compact,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                onClick = {
                                    fireKey(
                                        label = key.label,
                                        code = key.code,
                                        isStrong = key.style == NumKeyStyle.ENTER,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NumpadKeycap(
    spec: NumKeySpec,
    compact: Boolean,
    modifier: Modifier = Modifier,
    repeatOnHold: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val currentOnClick by rememberUpdatedState(onClick)
    var didRepeat by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, repeatOnHold) {
        if (!pressed) return@LaunchedEffect
        didRepeat = false
        if (repeatOnHold) {
            delay(380L)
            while (true) {
                didRepeat = true
                currentOnClick()
                delay(65L)
            }
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.935f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "numKeyScale",
    )

    val isEnter = spec.style == NumKeyStyle.ENTER
    val isOp = spec.style == NumKeyStyle.OPERATOR
    val isUtil = spec.style == NumKeyStyle.UTILITY

    val bgColor by animateColorAsState(
        targetValue = when {
            isEnter && pressed -> NumKeyActivePressed
            isEnter -> NumKeyActive
            pressed -> NumKeyPressed
            isOp || isUtil -> NumKeyOp
            else -> NumKeyDigit
        },
        animationSpec = tween(110),
        label = "numKeyBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isEnter -> Color.Transparent
            pressed -> Color(0x2EFFFFFF)
            else -> NumHairline
        },
        animationSpec = tween(110),
        label = "numKeyBorder",
    )
    val inkColor = when {
        isEnter -> NumKeyActiveInk
        isOp || isUtil -> NumInkSec
        else -> NumInk
    }

    val corner = if (compact) 14.dp else 16.dp
    val fontSize = when {
        spec.label.length > 2 -> if (compact) 13.sp else 14.5.sp
        isOp -> if (compact) 22.sp else 25.sp
        else -> if (compact) 23.sp else 27.sp
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner))
            .background(bgColor)
            .border(0.6.dp, borderColor, RoundedCornerShape(corner))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    if (!didRepeat) currentOnClick()
                    didRepeat = false
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = spec.label,
            color = inkColor,
            fontSize = fontSize,
            fontWeight = if (isEnter || spec.style == NumKeyStyle.DIGIT) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = if (spec.label.length > 2) 0.8.sp else (-0.3).sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

/**
 * Evaluates a simple arithmetic expression typed on the numpad (e.g. "125×4", "480+20")
 * for an instant soft preview beneath the echo tape. Returns null if not an operation.
 */
private fun evaluateSimpleMathPreview(tape: String): String? {
    val clean = tape
        .replace('×', '*')
        .replace('÷', '/')
        .replace('−', '-')
        .trim()
    if (clean.length < 3) return null
    val opIdx = clean.indexOfAny(charArrayOf('+', '-', '*', '/'), startIndex = 1)
    if (opIdx <= 0 || opIdx >= clean.lastIndex) return null
    // Only evaluate clean binary expressions (a op b)
    if (clean.indexOfAny(charArrayOf('+', '-', '*', '/'), startIndex = opIdx + 1) != -1) return null

    val a = clean.substring(0, opIdx).toDoubleOrNull() ?: return null
    val b = clean.substring(opIdx + 1).toDoubleOrNull() ?: return null
    val res = when (clean[opIdx]) {
        '+' -> a + b
        '-' -> a - b
        '*' -> a * b
        '/' -> if (abs(b) > 1e-9) a / b else return null
        else -> return null
    }
    if (!res.isFinite()) return null
    return if (abs(res - res.toLong().toDouble()) < 1e-6) {
        res.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", res).trimEnd('0').trimEnd('.')
    }
}
