package com.solenne.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Minimal Claude-monochrome animated vector illustrations for every step of
 * Solenne's first-time onboarding walkthrough (Welcome, Connect, Wireless,
 * Wired, Auto-Start Permission, Battery Permission, and Ready / Dock Mode).
 */

@Composable
internal fun WelcomeDockAnimArt(
    reducedMotion: Boolean = false,
    height: Dp = 176.dp,
) {
    val palette = LocalHomePalette.current
    val inf = rememberInfiniteTransition(label = "welcome_dock_art")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dock_phase",
    )
    val t = if (reducedMotion) 0.25f else phase

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.52f
        val phoneW = (size.width * 0.62f).coerceAtMost(216.dp.toPx())
        val phoneH = phoneW * 0.52f
        val left = cx - phoneW / 2f
        val top = cy - phoneH / 2f - 6.dp.toPx()
        val corner = 18.dp.toPx()
        val strokeW = 1.6.dp.toPx()
        val ink = palette.textPrimary
        val muted = palette.textMuted
        val cardFill = palette.card

        // Soft ambient desk surface line
        val deskY = top + phoneH + 14.dp.toPx()
        drawLine(
            color = palette.hairline,
            start = Offset(cx - phoneW * 0.62f, deskY),
            end = Offset(cx + phoneW * 0.62f, deskY),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Subtle stand shadow neck
        drawRoundRect(
            color = palette.border,
            topLeft = Offset(cx - phoneW * 0.14f, top + phoneH + 2.dp.toPx()),
            size = Size(phoneW * 0.28f, 9.dp.toPx()),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )

        // Subtle breathing glow ring behind docked phone
        val breath = (0.5f + 0.5f * sin(t * 2f * PI.toFloat()))
        drawRoundRect(
            color = ink.copy(alpha = 0.035f + 0.03f * breath),
            topLeft = Offset(left - 8.dp.toPx(), top - 8.dp.toPx()),
            size = Size(phoneW + 16.dp.toPx(), phoneH + 16.dp.toPx()),
            cornerRadius = CornerRadius(corner + 6.dp.toPx(), corner + 6.dp.toPx()),
        )

        // Docked landscape phone frame
        drawRoundRect(
            color = cardFill,
            topLeft = Offset(left, top),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(corner, corner),
        )
        drawRoundRect(
            color = ink.copy(alpha = 0.72f),
            topLeft = Offset(left, top),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = strokeW),
        )

        // Left side inside docked phone: minimal clock digits + breathing colon
        val clockCenterY = top + phoneH * 0.50f
        val barH = phoneH * 0.28f
        val digitColor = ink.copy(alpha = 0.90f)
        val colonAlpha = 0.28f + 0.68f * (0.5f + 0.5f * sin(t * 4f * PI.toFloat()))

        // Minimal geometric clock bars (10 : 09 abstract editorial glyphs)
        val gLeft = left + phoneW * 0.12f
        // "1"
        drawLine(
            color = digitColor,
            start = Offset(gLeft, clockCenterY - barH / 2f),
            end = Offset(gLeft, clockCenterY + barH / 2f),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        // "0"
        drawRoundRect(
            color = digitColor,
            topLeft = Offset(gLeft + 10.dp.toPx(), clockCenterY - barH / 2f),
            size = Size(13.dp.toPx(), barH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 2.4.dp.toPx()),
        )
        // Breathing ":"
        val colonX = gLeft + 30.dp.toPx()
        drawCircle(
            color = digitColor.copy(alpha = colonAlpha),
            radius = 1.6.dp.toPx(),
            center = Offset(colonX, clockCenterY - 4.5.dp.toPx()),
        )
        drawCircle(
            color = digitColor.copy(alpha = colonAlpha),
            radius = 1.6.dp.toPx(),
            center = Offset(colonX, clockCenterY + 4.5.dp.toPx()),
        )
        // "0"
        drawRoundRect(
            color = digitColor,
            topLeft = Offset(colonX + 7.dp.toPx(), clockCenterY - barH / 2f),
            size = Size(13.dp.toPx(), barH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 2.4.dp.toPx()),
        )
        // "9" minimal pill
        drawRoundRect(
            color = digitColor,
            topLeft = Offset(colonX + 26.dp.toPx(), clockCenterY - barH / 2f),
            size = Size(13.dp.toPx(), barH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 2.4.dp.toPx()),
        )

        // Subtle vertical divider inside dock
        val divX = left + phoneW * 0.60f
        drawLine(
            color = palette.hairline,
            start = Offset(divX, top + phoneH * 0.22f),
            end = Offset(divX, top + phoneH * 0.78f),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Right side inside dock: live music waveform + live emerald dot
        val rightAreaX = divX + phoneW * 0.08f
        val barCount = 5
        val spacing = 7.dp.toPx()
        for (i in 0 until barCount) {
            val wave = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 2f + i * 0.95f))
            val bh = (phoneH * 0.34f) * wave
            val bx = rightAreaX + i * spacing
            drawLine(
                color = ink.copy(alpha = 0.45f + 0.45f * wave),
                start = Offset(bx, clockCenterY - bh / 2f),
                end = Offset(bx, clockCenterY + bh / 2f),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // Tiny live status dot top-right of docked phone
        drawCircle(
            color = palette.statusGreen.copy(alpha = 0.75f + 0.25f * breath),
            radius = 2.8.dp.toPx(),
            center = Offset(left + phoneW - 14.dp.toPx(), top + 14.dp.toPx()),
        )
        // Subtle bottom progress line inside dock
        val progY = top + phoneH - 12.dp.toPx()
        val progLeft = left + phoneW * 0.12f
        val progW = phoneW * 0.76f
        drawLine(
            color = muted.copy(alpha = 0.25f),
            start = Offset(progLeft, progY),
            end = Offset(progLeft + progW, progY),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = ink.copy(alpha = 0.65f),
            start = Offset(progLeft, progY),
            end = Offset(progLeft + progW * (0.35f + 0.30f * breath), progY),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
internal fun ConnectionChoiceAnimArt(
    reducedMotion: Boolean = false,
    height: Dp = 112.dp,
) {
    val palette = LocalHomePalette.current
    val inf = rememberInfiniteTransition(label = "conn_choice_art")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "conn_pulse",
    )
    val t = if (reducedMotion) 0.5f else pulse

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val cy = size.height * 0.52f
        val ink = palette.textPrimary
        val muted = palette.textMuted
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Left: Minimal phone
        val phoneW = 30.dp.toPx()
        val phoneH = 52.dp.toPx()
        val phoneX = size.width * 0.22f - phoneW / 2f
        val phoneY = cy - phoneH / 2f
        drawRoundRect(
            color = palette.card,
            topLeft = Offset(phoneX, phoneY),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
        )
        drawRoundRect(
            color = ink.copy(alpha = 0.8f),
            topLeft = Offset(phoneX, phoneY),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
            style = stroke,
        )
        drawLine(
            color = muted.copy(alpha = 0.6f),
            start = Offset(phoneX + 10.dp.toPx(), phoneY + phoneH - 6.dp.toPx()),
            end = Offset(phoneX + phoneW - 10.dp.toPx(), phoneY + phoneH - 6.dp.toPx()),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Right: Minimal PC display
        val pcW = 66.dp.toPx()
        val pcH = 44.dp.toPx()
        val pcX = size.width * 0.78f - pcW / 2f
        val pcY = cy - pcH / 2f - 4.dp.toPx()
        drawRoundRect(
            color = palette.card,
            topLeft = Offset(pcX, pcY),
            size = Size(pcW, pcH),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        )
        drawRoundRect(
            color = ink.copy(alpha = 0.8f),
            topLeft = Offset(pcX, pcY),
            size = Size(pcW, pcH),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = stroke,
        )
        drawLine(
            color = ink.copy(alpha = 0.6f),
            start = Offset(pcX + pcW * 0.34f, pcY + pcH + 6.dp.toPx()),
            end = Offset(pcX + pcW * 0.66f, pcY + pcH + 6.dp.toPx()),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = ink.copy(alpha = 0.6f),
            start = Offset(pcX + pcW * 0.5f, pcY + pcH),
            end = Offset(pcX + pcW * 0.5f, pcY + pcH + 6.dp.toPx()),
            strokeWidth = 1.6.dp.toPx(),
        )

        // Dashed link line + travelling signal packet
        val startX = phoneX + phoneW + 10.dp.toPx()
        val endX = pcX - 10.dp.toPx()
        drawLine(
            color = palette.border,
            start = Offset(startX, cy),
            end = Offset(endX, cy),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()), 0f),
        )
        val dotX = startX + (endX - startX) * t
        val dotAlpha = sin(t * PI.toFloat()).coerceIn(0f, 1f)
        drawCircle(
            color = ink.copy(alpha = 0.20f * dotAlpha),
            radius = 7.dp.toPx(),
            center = Offset(dotX, cy),
        )
        drawCircle(
            color = ink.copy(alpha = 0.90f * dotAlpha),
            radius = 3.dp.toPx(),
            center = Offset(dotX, cy),
        )
    }
}

@Composable
internal fun WirelessWaveAnimArt(
    pcFound: Boolean,
    reducedMotion: Boolean = false,
    height: Dp = 104.dp,
) {
    val palette = LocalHomePalette.current
    val inf = rememberInfiniteTransition(label = "wireless_wave_art")
    val wave by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wifi_wave",
    )
    val t = if (reducedMotion) 0.45f else wave

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val cx = size.width * 0.5f
        val baseY = size.height * 0.72f
        val accent = if (pcFound) palette.statusGreen else palette.textPrimary

        // Three staggered breathing Wi-Fi arcs
        for (i in 0 until 3) {
            val local = (t + i * 0.33f) % 1f
            val r = (14f + local * 38f).dp.toPx()
            val alpha = (1f - local) * 0.72f
            drawArc(
                color = accent.copy(alpha = alpha),
                startAngle = -140f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(cx - r, baseY - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        // Center anchor dot
        drawCircle(
            color = accent.copy(alpha = 0.92f),
            radius = 3.8.dp.toPx(),
            center = Offset(cx, baseY),
        )
    }
}

@Composable
internal fun WiredUsbAnimArt(
    usbReady: Boolean,
    reducedMotion: Boolean = false,
    height: Dp = 104.dp,
) {
    val palette = LocalHomePalette.current
    val inf = rememberInfiniteTransition(label = "wired_usb_art")
    val slide by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "usb_slide",
    )
    val t = if (reducedMotion) 0.5f else slide

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val cy = size.height * 0.52f
        val cx = size.width * 0.5f
        val ink = palette.textPrimary
        val accent = if (usbReady) palette.statusGreen else ink
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Right-side port receptacle
        val portX = cx + 16.dp.toPx()
        drawRoundRect(
            color = palette.card,
            topLeft = Offset(portX, cy - 16.dp.toPx()),
            size = Size(34.dp.toPx(), 32.dp.toPx()),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            topLeft = Offset(portX, cy - 16.dp.toPx()),
            size = Size(34.dp.toPx(), 32.dp.toPx()),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = stroke,
        )

        // Left-side USB-C plug gently sliding in (locked in when usbReady)
        val gap = if (usbReady) 0f else (14.dp.toPx() * (1f - t))
        val plugRight = portX - gap
        val plugW = 24.dp.toPx()
        val plugH = 16.dp.toPx()
        // Cable tail
        drawLine(
            color = ink.copy(alpha = 0.65f),
            start = Offset(cx - 84.dp.toPx(), cy),
            end = Offset(plugRight - plugW, cy),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        // Plug body
        drawRoundRect(
            color = palette.card,
            topLeft = Offset(plugRight - plugW, cy - plugH / 2f),
            size = Size(plugW, plugH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            topLeft = Offset(plugRight - plugW, cy - plugH / 2f),
            size = Size(plugW, plugH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            style = stroke,
        )
        // Travelling data spark when bridged
        if (usbReady) {
            val sparkX = (cx - 80.dp.toPx()) + (76.dp.toPx() * t)
            drawCircle(
                color = palette.statusGreen,
                radius = 3.dp.toPx(),
                center = Offset(sparkX, cy),
            )
        }
    }
}

@Composable
internal fun PermissionOverlayAnimArt(
    granted: Boolean,
    reducedMotion: Boolean = false,
    height: Dp = 148.dp,
) {
    val palette = LocalHomePalette.current
    val inf = rememberInfiniteTransition(label = "perm_overlay_art")
    val lift by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "overlay_lift",
    )
    val t = if (reducedMotion) 0.6f else lift

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.52f
        val ink = palette.textPrimary
        val accent = if (granted) palette.statusGreen else ink
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Base phone silhouette (dimmed background layer)
        val w = 138.dp.toPx()
        val h = 76.dp.toPx()
        drawRoundRect(
            color = palette.card,
            topLeft = Offset(cx - w / 2f - 8.dp.toPx(), cy - h / 2f + 6.dp.toPx()),
            size = Size(w, h),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
        )
        drawRoundRect(
            color = palette.border,
            topLeft = Offset(cx - w / 2f - 8.dp.toPx(), cy - h / 2f + 6.dp.toPx()),
            size = Size(w, h),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
            style = stroke,
        )

        // Floating Dock overlay card smoothly gliding into front position
        val offsetY = (1f - t) * 10.dp.toPx()
        val cardLeft = cx - w / 2f + 8.dp.toPx()
        val cardTop = cy - h / 2f - 6.dp.toPx() + offsetY
        drawRoundRect(
            color = palette.cardRaised,
            topLeft = Offset(cardLeft, cardTop),
            size = Size(w, h),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            topLeft = Offset(cardLeft, cardTop),
            size = Size(w, h),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
            style = stroke,
        )

        // Minimal dock clock line inside overlay card
        drawLine(
            color = accent.copy(alpha = 0.9f),
            start = Offset(cardLeft + 22.dp.toPx(), cardTop + h * 0.45f),
            end = Offset(cardLeft + 74.dp.toPx(), cardTop + h * 0.45f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = palette.textMuted.copy(alpha = 0.6f),
            start = Offset(cardLeft + 22.dp.toPx(), cardTop + h * 0.65f),
            end = Offset(cardLeft + 54.dp.toPx(), cardTop + h * 0.65f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = palette.statusGreen.copy(alpha = 0.5f + 0.5f * t),
            radius = 3.5.dp.toPx(),
            center = Offset(cardLeft + w - 18.dp.toPx(), cardTop + 18.dp.toPx()),
        )
    }
}

@Composable
internal fun PermissionBatteryAnimArt(
    granted: Boolean,
    reducedMotion: Boolean = false,
    height: Dp = 148.dp,
) {
    val palette = LocalHomePalette.current
    val inf = rememberInfiniteTransition(label = "perm_battery_art")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "battery_wave",
    )
    val t = if (reducedMotion) 0.3f else phase

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.52f
        val ink = palette.textPrimary
        val accent = if (granted) palette.statusGreen else ink
        val stroke = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        val bw = 112.dp.toPx()
        val bh = 58.dp.toPx()
        val left = cx - bw / 2f - 3.dp.toPx()
        val top = cy - bh / 2f

        // Battery body
        drawRoundRect(
            color = palette.card,
            topLeft = Offset(left, top),
            size = Size(bw, bh),
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            topLeft = Offset(left, top),
            size = Size(bw, bh),
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
            style = stroke,
        )
        // Battery cap
        drawRoundRect(
            color = accent.copy(alpha = 0.75f),
            topLeft = Offset(left + bw + 3.dp.toPx(), cy - 11.dp.toPx()),
            size = Size(5.dp.toPx(), 22.dp.toPx()),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
        )

        // Smooth continuous sine wave inside battery (uninterrupted background sync)
        val path = Path()
        val pad = 14.dp.toPx()
        val innerW = bw - pad * 2f
        val steps = 36
        for (i in 0..steps) {
            val f = i.toFloat() / steps.toFloat()
            val x = left + pad + innerW * f
            val env = sin(f * PI.toFloat())
            val y = cy + sin((f * 2.5f - t * 2f) * 2f * PI.toFloat()) * 11.dp.toPx() * env
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = accent.copy(alpha = 0.90f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
internal fun ReadyDockAnimArt(
    reducedMotion: Boolean = false,
    height: Dp = 156.dp,
) {
    val palette = LocalHomePalette.current
    val inf = rememberInfiniteTransition(label = "ready_dock_art")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ready_pulse",
    )
    val t = if (reducedMotion) 0.5f else pulse

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.52f
        val green = palette.statusGreen

        // Soft expanding emerald aura
        drawCircle(
            color = green.copy(alpha = 0.08f + 0.07f * t),
            radius = (42f + 10f * t).dp.toPx(),
            center = Offset(cx, cy),
        )
        // Rounded seal tile
        val s = 64.dp.toPx()
        drawRoundRect(
            color = green.copy(alpha = 0.14f),
            topLeft = Offset(cx - s / 2f, cy - s / 2f),
            size = Size(s, s),
            cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
        )
        drawRoundRect(
            color = green.copy(alpha = 0.45f),
            topLeft = Offset(cx - s / 2f, cy - s / 2f),
            size = Size(s, s),
            cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
            style = Stroke(width = 1.5.dp.toPx()),
        )
        // Crisp checkmark
        val path = Path().apply {
            moveTo(cx - 12.dp.toPx(), cy + 1.dp.toPx())
            lineTo(cx - 3.dp.toPx(), cy + 10.dp.toPx())
            lineTo(cx + 13.dp.toPx(), cy - 9.dp.toPx())
        }
        drawPath(
            path = path,
            color = green,
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
