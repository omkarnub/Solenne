package com.solenne.app

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// =========================================================================
// PURE OBSIDIAN MONOCHROME LANDSCAPE NUMPAD
// Zero-scroll hardware-style 2-zone mechanical keypad:
// Left: Live Keystroke Echo Display + ESC / TAB / BACKSPACE
// Right: Large Tactile 4x4 Numeric & Operator Grid
// =========================================================================

private val NumBg = Color(0xFF000000)
private val NumKeyBase = Color(0xFF101013)
private val NumKeyOp = Color(0xFF17171B)
private val NumKeyActive = Color(0xFFF5F5F7)
private val NumKeyActiveInk = Color(0xFF050506)
private val NumInk = Color(0xFFF5F5F7)
private val NumInkSec = Color(0x99F5F5F7)
private val NumInkMuted = Color(0x52F5F5F7)
private val NumBorder = Color(0x1EFFFFFF)
private val NumBorderHi = Color(0x36FFFFFF)
private val NumConnGreen = Color(0xFF34D399)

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
) {
    val haptics = LocalHapticFeedback.current
    var echoTape by remember { mutableStateOf("") }
    var lastActionLabel by remember { mutableStateOf("READY") }

    fun fireKey(label: String, code: String, isStrong: Boolean = false) {
        haptics.performHapticFeedback(
            if (isStrong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
        )
        onSendKey(code)
        when (code) {
            "backspace" -> {
                if (echoTape.isNotEmpty()) echoTape = echoTape.dropLast(1)
                lastActionLabel = "BKSP"
            }
            "enter" -> {
                lastActionLabel = "SENT"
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
                echoTape = if (next.length > 14) next.takeLast(14) else next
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
        val compact = maxHeight < 380.dp
        val padH = if (compact) 14.dp else 20.dp
        val padTop = if (compact) 10.dp else 14.dp
        val padBottom = if (compact) 26.dp else 32.dp
        val gap = if (compact) 8.dp else 10.dp

        Row(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = padH, end = padH, top = padTop, bottom = padBottom),
            horizontalArrangement = Arrangement.spacedBy(gap + 2.dp),
        ) {
            // ===== LEFT ZONE: ECHO DISPLAY + UTILITY KEYS (ESC / TAB / BACKSPACE) =====
            Column(
                modifier = Modifier
                    .weight(0.28f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                // Live Keystroke Echo Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1.22f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(NumKeyBase)
                        .border(
                            width = 0.85.dp,
                            brush = Brush.verticalGradient(listOf(NumBorderHi, NumBorder)),
                            shape = RoundedCornerShape(18.dp),
                        )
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
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (ui.isConnected) NumConnGreen else NumInkMuted),
                            )
                            Text(
                                text = "NUMPAD",
                                color = NumInkMuted,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                            )
                        }
                        if (echoTape.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0x14FFFFFF))
                                    .clickable {
                                        echoTape = ""
                                        lastActionLabel = "CLR"
                                    }
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "CLR",
                                    color = NumInkSec,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            Text(
                                text = lastActionLabel,
                                color = NumInkMuted,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            )
                        }
                    }

                    Text(
                        text = echoTape.ifEmpty { "0" },
                        color = if (echoTape.isEmpty()) NumInkMuted else NumInk,
                        fontSize = if (compact) 22.sp else 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        letterSpacing = (-0.5).sp,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                    )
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
                    modifier = Modifier.fillMaxWidth().weight(0.94f),
                    onClick = { fireKey("⌫", "backspace") },
                )
            }

            // ===== RIGHT ZONE: TACTILE 4x4 NUMERIC & OPERATOR GRID =====
            Column(
                modifier = Modifier
                    .weight(0.72f)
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
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "numKeyPress",
    )

    val isEnter = spec.style == NumKeyStyle.ENTER
    val isOp = spec.style == NumKeyStyle.OPERATOR
    val isUtil = spec.style == NumKeyStyle.UTILITY

    val bgColor = when {
        isEnter -> if (pressed) Color(0xFFDCDCE0) else NumKeyActive
        pressed -> Color(0xFF242429)
        isOp || isUtil -> NumKeyOp
        else -> NumKeyBase
    }
    val inkColor = when {
        isEnter -> NumKeyActiveInk
        isOp -> NumInkSec
        isUtil -> NumInkSec
        else -> NumInk
    }
    val corner = if (compact) 15.dp else 18.dp
    val fontSize = when {
        spec.label.length > 2 -> if (compact) 13.sp else 14.5.sp
        isOp -> if (compact) 21.sp else 24.sp
        else -> if (compact) 22.sp else 26.sp
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner))
            .background(bgColor)
            .border(
                width = 0.85.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (isEnter) NumKeyActive else NumBorderHi,
                        if (isEnter) NumKeyActive else NumBorder,
                    )
                ),
                shape = RoundedCornerShape(corner),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = spec.label,
            color = inkColor,
            fontSize = fontSize,
            fontWeight = if (isEnter || spec.style == NumKeyStyle.DIGIT) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = if (spec.label.length > 2) 0.8.sp else (-0.3).sp,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}
