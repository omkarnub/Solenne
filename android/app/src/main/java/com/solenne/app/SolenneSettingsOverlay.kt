package com.solenne.app

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// =========================================================================
// CLAUDE MOBILE HOME PALETTE (Exact HTML Reference Dark + Light, Zero Orange)
// =========================================================================
internal data class SolenneHomePalette(
    val isDark: Boolean,
    val bg: Color,
    val card: Color,
    val cardRaised: Color,
    val sheet: Color,
    val border: Color,
    val hairline: Color,
    val tableDivider: Color,
    val outline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val primaryCtaBg: Color,
    val primaryCtaText: Color,
    val accent: Color,
    val statusGreen: Color,
    val statusAmber: Color,
    val statusGrey: Color,
    val destructive: Color,
    val rowPressed: Color,
)

internal val ClaudeDarkPalette = SolenneHomePalette(
    isDark = true,
    bg = Color(0xFF262626),
    card = Color(0xFF303030),
    cardRaised = Color(0xFF3A3A3A),
    sheet = Color(0xFF303030),
    border = Color(0xFF3E3E3E),
    hairline = Color(0xFF3E3E3E),
    tableDivider = Color(0xFF4A4A4A),
    outline = Color(0xFF565656),
    textPrimary = Color(0xFFFAF9F5),
    textSecondary = Color(0xFFB0B0AC),
    textMuted = Color(0xFF9D9D98),
    primaryCtaBg = Color(0xFFFAF9F5),
    primaryCtaText = Color(0xFF262626),
    accent = Color(0xFFFAF9F5),
    statusGreen = Color(0xFF30D158),
    statusAmber = Color(0xFFFF9F0A),
    statusGrey = Color(0xFF8E8E93),
    destructive = Color(0xFFFF5C52),
    rowPressed = Color(0x14FFFFFF),
)

internal val ClaudeLightPalette = SolenneHomePalette(
    isDark = false,
    bg = Color(0xFFFAF6EE),           // Warm creamy white canvas
    card = Color(0xFFF2ECE1),         // Soft cream card surface
    cardRaised = Color(0xFFFFFDF9),   // Milk-white raised surface
    sheet = Color(0xFFF7F2E8),        // Warm creamy sheet/modal
    border = Color(0xFFE5DDD0),       // Warm linen border
    hairline = Color(0xFFE6DFD2),     // Subtle cream divider
    tableDivider = Color(0xFFE6DFD2),
    outline = Color(0xFFCBBFA9),      // Warm taupe outline
    textPrimary = Color(0xFF231F1B),  // Deep warm espresso-charcoal ink
    textSecondary = Color(0xFF665F56),
    textMuted = Color(0xFF6B6359),
    primaryCtaBg = Color(0xFF231F1B),
    primaryCtaText = Color(0xFFFAF6EE),
    accent = Color(0xFF231F1B),
    statusGreen = Color(0xFF248A3D),
    statusAmber = Color(0xFF9E5E00),
    statusGrey = Color(0xFF8E8579),
    destructive = Color(0xFFD93025),
    rowPressed = Color(0x0A231F1B),
)

internal val LocalHomePalette = staticCompositionLocalOf { ClaudeDarkPalette }

@Composable
internal fun rememberHomePalette(themeMode: String): SolenneHomePalette {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        "light" -> false
        "system" -> systemDark
        else -> true
    }
    val target = if (useDark) ClaudeDarkPalette else ClaudeLightPalette
    val spec = tween<Color>(durationMillis = 280, easing = FastOutSlowInEasing)
    val bg by animateColorAsState(target.bg, spec, label = "pal_bg")
    val card by animateColorAsState(target.card, spec, label = "pal_card")
    val cardRaised by animateColorAsState(target.cardRaised, spec, label = "pal_raised")
    val sheet by animateColorAsState(target.sheet, spec, label = "pal_sheet")
    val border by animateColorAsState(target.border, spec, label = "pal_border")
    val hairline by animateColorAsState(target.hairline, spec, label = "pal_hairline")
    val outline by animateColorAsState(target.outline, spec, label = "pal_outline")
    val textPrimary by animateColorAsState(target.textPrimary, spec, label = "pal_txt1")
    val textSecondary by animateColorAsState(target.textSecondary, spec, label = "pal_txt2")
    val textMuted by animateColorAsState(target.textMuted, spec, label = "pal_txt3")
    val primaryCtaBg by animateColorAsState(target.primaryCtaBg, spec, label = "pal_cta_bg")
    val primaryCtaText by animateColorAsState(target.primaryCtaText, spec, label = "pal_cta_txt")
    return target.copy(
        bg = bg,
        card = card,
        cardRaised = cardRaised,
        sheet = sheet,
        border = border,
        hairline = hairline,
        tableDivider = hairline,
        outline = outline,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        primaryCtaBg = primaryCtaBg,
        primaryCtaText = primaryCtaText,
        accent = textPrimary,
    )
}

// Shared static tokens preserved for DockQuickSettingsOverlay & existing settings tabs
internal object SolenneTokens {
    val Bg = Color(0xFF262626)
    val Card = Color(0xFF303030)
    val Raised = Color(0xFF3A3A3A)
    val Border = Color(0xFF3E3E3E)
    val BorderWidth = 1.dp

    val TextPrimary = Color(0xFFFAF9F5)
    val TextSecondary = Color(0xFFB0B0AC)
    val Accent = Color(0xFFFAF9F5)

    val StatusGreen = Color(0xFF30D158)
    val StatusAmber = Color(0xFFFF9F0A)
    val StatusGrey = Color(0xFF8E8E93)
    val Destructive = Color(0xFFFF5C52)

    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space20 = 20.dp
    val Space24 = 24.dp
    val Space32 = 32.dp
    val ScreenMargin = 20.dp
    val CardPadding = 16.dp

    val HeroRadius = 20.dp
    val TileRadius = 16.dp
    val SheetRadius = 28.dp
    val PillRadius = 14.dp

    // Clean true-Regular system sans + editorial Serif for Claude wordmark
    val Font: FontFamily = FontFamily.SansSerif
    val DisplaySerif: FontFamily = FontFamily.Serif
    val TitleSp = 30.sp
    val HeroSp = 24.sp
    val TileTitleSp = 16.sp
    val BodySp = 15.sp
    val CaptionSp = 13.sp

    val TabularStyle = TextStyle(fontFamily = Font, fontFeatureSettings = "tnum")
}

@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
            scale == 0f
        } catch (_: Throwable) {
            false
        }
    }
}

@Composable
private fun Modifier.solennePressScale(
    interactionSource: MutableInteractionSource,
    reducedMotion: Boolean,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.98f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "solenne_press_scale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private enum class HomeSettingsPage(val title: String) {
    LOOK("Music & artwork"),
    THEMES("Themes"),
    LYRICS("Lyrics"),
    STANDBY("Faces & StandBy"),
    SCREENS("Screens"),
    CONNECTION("Connection"),
    CONTROLS("Controls & gestures"),
    UPDATES("Check for updates"),
    ABOUT("About & support"),
}

private enum class HomeRowIcon {
    MUSIC,
    THEMES,
    LYRICS,
    FACES,
    SCREENS,
    CONNECTION,
    CONTROLS,
    UPDATES,
    ABOUT,
}

private enum class PcCardState {
    CONNECTED,
    CONNECTING,
    OFFLINE,
    NOT_PAIRED,
}

// =========================================================================
// VECTOR ICONS
// =========================================================================
@Composable
internal fun SolenneMonitorIcon(
    color: Color,
    strokeWidthViewBox: Float,
    modifier: Modifier = Modifier,
    slashed: Boolean = false,
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 64f
        val sy = size.height / 48f
        val sw = strokeWidthViewBox * min(sx, sy)

        // Wide modern desktop display bezel
        drawRoundRect(
            color = color,
            topLeft = Offset(4f * sx, 4f * sy),
            size = Size(56f * sx, 33f * sy),
            cornerRadius = CornerRadius(5.5f * sx, 5.5f * sy),
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Subtle lower display chin divider
        drawLine(
            color = color.copy(alpha = 0.30f),
            start = Offset(5.5f * sx, 30.5f * sy),
            end = Offset(58.5f * sx, 30.5f * sy),
            strokeWidth = sw * 0.8f,
            cap = StrokeCap.Round,
        )
        // Centered minimal status dot on chin
        drawCircle(
            color = color.copy(alpha = 0.65f),
            radius = (1.15f * min(sx, sy)).coerceAtLeast(1.2f),
            center = Offset(32f * sx, 33.7f * sy),
        )
        // Tapered trapezoidal monitor stand neck
        val standPath = Path().apply {
            moveTo(27.5f * sx, 37f * sy)
            lineTo(25f * sx, 44.5f * sy)
            moveTo(36.5f * sx, 37f * sy)
            lineTo(39f * sx, 44.5f * sy)
        }
        drawPath(
            path = standPath,
            color = color,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Slim horizontal base plate
        drawLine(
            color = color,
            start = Offset(19f * sx, 44.5f * sy),
            end = Offset(45f * sx, 44.5f * sy),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        if (slashed) {
            drawLine(
                color = color,
                start = Offset(18f * sx, 28f * sy),
                end = Offset(46f * sx, 8.5f * sy),
                strokeWidth = sw * 1.1f,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun HomeRowSvgIcon(
    kind: HomeRowIcon,
    color: Color,
    modifier: Modifier = Modifier.size(19.dp),
) {
    Canvas(modifier = modifier) {
        val s = min(size.width, size.height) / 24f
        val sw = 1.65f * s
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            HomeRowIcon.MUSIC -> {
                val p = Path().apply {
                    moveTo(9f * s, 18f * s)
                    lineTo(9f * s, 5f * s)
                    lineTo(20f * s, 3f * s)
                    lineTo(20f * s, 16f * s)
                }
                drawPath(p, color = color, style = stroke)
                drawCircle(color = color, radius = 3f * s, center = Offset(6f * s, 18f * s), style = stroke)
                drawCircle(color = color, radius = 3f * s, center = Offset(17f * s, 16f * s), style = stroke)
            }
            HomeRowIcon.THEMES -> {
                drawCircle(color = color, radius = 9f * s, center = Offset(12f * s, 12f * s), style = stroke)
                drawLine(color, Offset(12f * s, 3f * s), Offset(12f * s, 21f * s), strokeWidth = sw, cap = StrokeCap.Round)
            }
            HomeRowIcon.LYRICS -> {
                drawLine(color, Offset(4f * s, 6f * s), Offset(20f * s, 6f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(4f * s, 12f * s), Offset(14f * s, 12f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(4f * s, 18f * s), Offset(17f * s, 18f * s), strokeWidth = sw, cap = StrokeCap.Round)
            }
            HomeRowIcon.FACES -> {
                drawCircle(color = color, radius = 9f * s, center = Offset(12f * s, 12f * s), style = stroke)
                val p = Path().apply {
                    moveTo(12f * s, 7f * s)
                    lineTo(12f * s, 12f * s)
                    lineTo(15f * s, 14f * s)
                }
                drawPath(p, color = color, style = stroke)
            }
            HomeRowIcon.SCREENS -> {
                val r = CornerRadius(2f * s, 2f * s)
                val sz = Size(7f * s, 7f * s)
                drawRoundRect(color, Offset(3f * s, 3f * s), sz, r, style = stroke)
                drawRoundRect(color, Offset(14f * s, 3f * s), sz, r, style = stroke)
                drawRoundRect(color, Offset(3f * s, 14f * s), sz, r, style = stroke)
                drawRoundRect(color, Offset(14f * s, 14f * s), sz, r, style = stroke)
            }
            HomeRowIcon.CONNECTION -> {
                drawCircle(color = color, radius = 1.6f * s, center = Offset(12f * s, 18.5f * s))
                drawArc(
                    color = color,
                    startAngle = -140f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(6.5f * s, 13f * s),
                    size = Size(11f * s, 11f * s),
                    style = stroke,
                )
                drawArc(
                    color = color,
                    startAngle = -140f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(2.5f * s, 9f * s),
                    size = Size(19f * s, 19f * s),
                    style = stroke,
                )
            }
            HomeRowIcon.CONTROLS -> {
                drawLine(color, Offset(4f * s, 8f * s), Offset(14f * s, 8f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(18f * s, 8f * s), Offset(20f * s, 8f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(4f * s, 16f * s), Offset(6f * s, 16f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(10f * s, 16f * s), Offset(20f * s, 16f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawCircle(color, radius = 2f * s, center = Offset(16f * s, 8f * s), style = stroke)
                drawCircle(color, radius = 2f * s, center = Offset(8f * s, 16f * s), style = stroke)
            }
            HomeRowIcon.UPDATES -> {
                drawLine(color, Offset(12f * s, 4.5f * s), Offset(12f * s, 15f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(8f * s, 11.2f * s), Offset(12f * s, 15.2f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(16f * s, 11.2f * s), Offset(12f * s, 15.2f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(5.5f * s, 19f * s), Offset(18.5f * s, 19f * s), strokeWidth = sw, cap = StrokeCap.Round)
            }
            HomeRowIcon.ABOUT -> {
                drawCircle(color = color, radius = 9f * s, center = Offset(12f * s, 12f * s), style = stroke)
                drawLine(color, Offset(12f * s, 11f * s), Offset(12f * s, 17f * s), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(12f * s, 7.5f * s), Offset(12f * s, 8.0f * s), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun ThemeToggleIcon(
    isDark: Boolean,
    color: Color,
    modifier: Modifier = Modifier.size(18.dp),
) {
    Canvas(modifier = modifier) {
        val s = min(size.width, size.height) / 24f
        val sw = 1.7f * s
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (isDark) {
            // Minimal Sun icon (tap to switch to Light)
            drawCircle(color = color, radius = 4.2f * s, center = Offset(12f * s, 12f * s), style = stroke)
            for (i in 0 until 8) {
                val a = (i * 45.0) * PI / 180.0
                val ca = cos(a).toFloat()
                val sa = sin(a).toFloat()
                drawLine(
                    color = color,
                    start = Offset((12f + ca * 7.2f) * s, (12f + sa * 7.2f) * s),
                    end = Offset((12f + ca * 9.5f) * s, (12f + sa * 9.5f) * s),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
            }
        } else {
            // Minimal Crescent Moon icon (tap to switch to Dark)
            val p = Path().apply {
                moveTo(19.5f * s, 14.5f * s)
                cubicTo(18.2f * s, 17.8f * s, 14.9f * s, 20f * s, 11.2f * s, 19.6f * s)
                cubicTo(7.1f * s, 19.2f * s, 4f * s, 15.6f * s, 4.3f * s, 11.5f * s)
                cubicTo(4.6f * s, 7.9f * s, 7.3f * s, 5.1f * s, 10.7f * s, 4.5f * s)
                cubicTo(9.1f * s, 7.6f * s, 9.7f * s, 11.4f * s, 12.4f * s, 13.7f * s)
                cubicTo(14.4f * s, 15.3f * s, 17.1f * s, 15.6f * s, 19.5f * s, 14.5f * s)
                close()
            }
            drawPath(p, color = color, style = stroke)
        }
    }
}

// =========================================================================
// SHARED PILL BUTTONS, BACK ARROW & ROW CHEVRON
// =========================================================================
@Composable
internal fun SolennePrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    reducedMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .solennePressScale(interaction, reducedMotion)
            .clip(RoundedCornerShape(SolenneTokens.PillRadius))
            .background(palette.primaryCtaBg)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
    ) {
        Text(
            text = text,
            color = palette.primaryCtaText,
            fontFamily = SolenneTokens.Font,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SolenneOutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    textColor: Color? = null,
    reducedMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val resolvedBorder = borderColor ?: palette.outline
    val resolvedText = textColor ?: palette.textPrimary
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .solennePressScale(interaction, reducedMotion)
            .clip(RoundedCornerShape(SolenneTokens.PillRadius))
            .background(Color.Transparent)
            .border(1.dp, resolvedBorder, RoundedCornerShape(SolenneTokens.PillRadius))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
    ) {
        Text(
            text = text,
            color = resolvedText,
            fontFamily = SolenneTokens.Font,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SolenneBackChevronButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescriptionText: String = "Back",
) {
    val palette = LocalHomePalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .offset(x = (-12).dp)
            .size(44.dp)
            .clip(CircleShape)
            .semantics { contentDescription = contentDescriptionText }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val s = min(size.width, size.height) / 24f
            val sw = 1.8f * s
            drawLine(
                color = palette.textPrimary,
                start = Offset(19f * s, 12f * s),
                end = Offset(5f * s, 12f * s),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
            val head = Path().apply {
                moveTo(11f * s, 6f * s)
                lineTo(5f * s, 12f * s)
                lineTo(11f * s, 18f * s)
            }
            drawPath(
                path = head,
                color = palette.textPrimary,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
private fun SolenneRowChevron(
    color: Color? = null,
    modifier: Modifier = Modifier.size(16.dp),
) {
    val tint = color ?: LocalHomePalette.current.textMuted
    Canvas(modifier = modifier) {
        val s = min(size.width, size.height) / 24f
        val sw = 1.7f * s
        val path = Path().apply {
            moveTo(9f * s, 6f * s)
            lineTo(15f * s, 12f * s)
            lineTo(9f * s, 18f * s)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

// =========================================================================
// UNIFIED MINIMAL DOCK MODE HUD ICONS (Shared across ALL Dock screens)
// =========================================================================
@Composable
internal fun SolenneDockMinimalBackIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    darkInk: Boolean = false,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .semantics { contentDescription = "Back to home" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val s = min(size.width, size.height) / 24f
            val sw = 1.8.dp.toPx()
            val shadowTint = if (darkInk) Color(0xFFFAF6EE).copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.42f)
            val tint = if (darkInk) Color(0xFF231F1B).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.80f)
            val head = Path().apply {
                moveTo(11f * s, 6f * s)
                lineTo(5f * s, 12f * s)
                lineTo(11f * s, 18f * s)
            }
            drawLine(
                color = shadowTint,
                start = Offset(19f * s, 12f * s),
                end = Offset(5f * s, 12f * s),
                strokeWidth = sw * 1.9f,
                cap = StrokeCap.Round,
            )
            drawPath(
                path = head,
                color = shadowTint,
                style = Stroke(width = sw * 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawLine(
                color = tint,
                start = Offset(19f * s, 12f * s),
                end = Offset(5f * s, 12f * s),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
            drawPath(
                path = head,
                color = tint,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
internal fun SolenneDockMinimalSettingsIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    darkInk: Boolean = false,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .semantics { contentDescription = "Quick settings" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val sw = 1.55.dp.toPx()
            val shadowSw = sw * 2.0f
            val tint = if (darkInk) Color(0xFF231F1B).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.86f)
            val shadow = if (darkInk) Color(0xFFFAF6EE).copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.40f)
            val y1 = h * 0.32f
            val y2 = h * 0.68f
            val k1x = w * 0.66f
            val k2x = w * 0.34f
            val kr = 2.5.dp.toPx()

            fun drawPass(col: Color, width: Float) {
                val st = Stroke(width = width, cap = StrokeCap.Round)
                drawLine(col, Offset(w * 0.10f, y1), Offset(k1x - kr, y1), strokeWidth = width, cap = StrokeCap.Round)
                drawLine(col, Offset(k1x + kr, y1), Offset(w * 0.90f, y1), strokeWidth = width, cap = StrokeCap.Round)
                drawCircle(col, radius = kr, center = Offset(k1x, y1), style = st)
                drawLine(col, Offset(w * 0.10f, y2), Offset(k2x - kr, y2), strokeWidth = width, cap = StrokeCap.Round)
                drawLine(col, Offset(k2x + kr, y2), Offset(w * 0.90f, y2), strokeWidth = width, cap = StrokeCap.Round)
                drawCircle(col, radius = kr, center = Offset(k2x, y2), style = st)
            }
            drawPass(shadow, shadowSw)
            drawPass(tint, sw)
        }
    }
}

// =========================================================================
// SCREEN 1: CLAUDE-STYLE PORTRAIT HOME SCREEN (Dark + Light)
// =========================================================================
@Composable
fun SolenneHomeScreen(
    ui: SolenneUiState,
    settings: SolenneSettings,
    currentTrack: TrackInfo?,
    onImportLocalLyrics: (String, String) -> LyricsResult?,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
    onEnterDockMode: (SolennePage?) -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onUnpair: () -> Unit,
    onOpenPairing: () -> Unit,
    onPair: (String, String) -> Unit = { _, _ -> },
    onRescan: () -> Unit = {},
    onSelectFace: (String) -> Unit = {},
    onDeleteFace: (String) -> Unit = {},
    onRestoreStarterFaces: () -> Unit = {},
) {
    val palette = rememberHomePalette(settings.homeThemeMode)
    val reducedMotion = rememberReducedMotion()
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current

    // Keep Android system bar icons crisp dark on Creamy Light and light on Dark
    DisposableEffect(palette.isDark, view) {
        var ctx = view.context
        while (ctx is ContextWrapper && ctx !is Activity) {
            ctx = ctx.baseContext
        }
        val window = (ctx as? Activity)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, view) }
        controller?.isAppearanceLightStatusBars = !palette.isDark
        controller?.isAppearanceLightNavigationBars = !palette.isDark
        onDispose {
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
        }
    }

    var showDetailsSheet by remember { mutableStateOf(false) }
    var showFailedScreen by remember { mutableStateOf(false) }
    var showManualIpFromFailed by remember { mutableStateOf(false) }
    var activeDetailPage by remember { mutableStateOf<HomeSettingsPage?>(null) }
    var reconnectAttemptNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(reconnectAttemptNonce) {
        if (reconnectAttemptNonce > 0) {
            delay(3500L)
            if (ui.isPaired && !ui.isConnected && !ui.isConnecting) {
                showDetailsSheet = false
                showFailedScreen = true
            }
        }
    }
    LaunchedEffect(ui.isConnected) {
        if (ui.isConnected) {
            showFailedScreen = false
            showManualIpFromFailed = false
        }
    }
    LaunchedEffect(ui.isPaired) {
        if (!ui.isPaired) {
            showDetailsSheet = false
            showFailedScreen = false
        }
    }

    val cardState = when {
        !ui.isPaired -> PcCardState.NOT_PAIRED
        ui.isConnected -> PcCardState.CONNECTED
        ui.isConnecting -> PcCardState.CONNECTING
        else -> PcCardState.OFFLINE
    }

    BackHandler(enabled = showManualIpFromFailed || showFailedScreen || showDetailsSheet || activeDetailPage != null) {
        when {
            showManualIpFromFailed -> showManualIpFromFailed = false
            showFailedScreen -> showFailedScreen = false
            showDetailsSheet -> showDetailsSheet = false
            activeDetailPage != null -> activeDetailPage = null
        }
    }

    CompositionLocalProvider(LocalHomePalette provides palette) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg),
        ) {
            // ---- MAIN PORTRAIT HOME ----
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. Header — Solenne 4-quadrant mark + clean editorial serif wordmark
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_solenne_mark),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(palette.textPrimary),
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = "Solenne",
                            color = palette.textPrimary,
                            fontFamily = SolenneTokens.DisplaySerif,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.sp,
                        )
                    }

                    // 2. PC Status Card (clean Claude grouped card, compact 118dp height)
                    HomePcStatusCard(
                        state = cardState,
                        ui = ui,
                        hostLabel = ui.connectedHost.ifBlank { ui.discoveredHost },
                        connectionMode = settings.connectionMode,
                        reducedMotion = reducedMotion,
                        hapticsEnabled = settings.hapticsEnabled,
                        onCardClick = {
                            if (cardState == PcCardState.NOT_PAIRED) {
                                onOpenPairing()
                            } else {
                                showDetailsSheet = true
                            }
                        },
                        onActionClick = {
                            when (cardState) {
                                PcCardState.CONNECTED, PcCardState.CONNECTING -> showDetailsSheet = true
                                PcCardState.OFFLINE -> {
                                    onReconnect()
                                    reconnectAttemptNonce += 1
                                }
                                PcCardState.NOT_PAIRED -> onOpenPairing()
                            }
                        },
                    )

                    // 2b. Clean Settings Search Bar
                    var settingsSearchQuery by remember { mutableStateOf("") }
                    SolenneSettingsSearchBar(
                        query = settingsSearchQuery,
                        onQueryChange = { settingsSearchQuery = it },
                    )

                    val trimmedSearch = settingsSearchQuery.trim()
                    AnimatedContent(
                        targetState = trimmedSearch.isNotEmpty(),
                        transitionSpec = {
                            fadeIn(tween(180, easing = FastOutSlowInEasing))
                                .togetherWith(fadeOut(tween(120, easing = FastOutSlowInEasing)))
                        },
                        label = "settings_search_transition",
                    ) { isSearching ->
                    if (isSearching) {
                        val matches = remember(trimmedSearch) {
                            val q = trimmedSearch.lowercase()
                            SOLENNE_SETTINGS_SEARCH_INDEX.filter { entry ->
                                entry.title.lowercase().contains(q) ||
                                    entry.section.lowercase().contains(q) ||
                                    entry.keywords.lowercase().contains(q)
                            }
                        }
                        if (matches.isEmpty()) {
                            SettingsGroupCard {
                                Text(
                                    text = "No settings matching \"$trimmedSearch\"",
                                    color = palette.textMuted,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                                )
                            }
                        } else {
                            SettingsGroupCard {
                                matches.forEachIndexed { idx, entry ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                settingsSearchQuery = ""
                                                activeDetailPage = entry.page
                                            }
                                            .padding(horizontal = 16.dp, vertical = 13.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = entry.title,
                                                color = palette.textPrimary,
                                                fontFamily = SolenneTokens.Font,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Text(
                                                text = entry.section,
                                                color = palette.textSecondary,
                                                fontFamily = SolenneTokens.Font,
                                                fontSize = 12.sp,
                                            )
                                        }
                                        Text(
                                            text = "›",
                                            color = palette.textMuted,
                                            fontSize = 18.sp,
                                        )
                                    }
                                    if (idx < matches.lastIndex) {
                                        SettingsHairline()
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                        // 3. Appearance card
                        HomeSettingsSection(title = "Appearance") {
                            HomeDividerRow(
                                icon = HomeRowIcon.MUSIC,
                                label = "Music & artwork",
                                isLast = false,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.LOOK },
                            )
                            HomeDividerRow(
                                icon = HomeRowIcon.THEMES,
                                label = "Themes",
                                trailingNote = when (settings.homeThemeMode) {
                                    "light" -> "Light"
                                    "system" -> "System"
                                    else -> "Dark"
                                },
                                isLast = false,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.THEMES },
                            )
                            HomeDividerRow(
                                icon = HomeRowIcon.LYRICS,
                                label = "Lyrics",
                                isLast = true,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.LYRICS },
                            )
                        }

                        // 4. Dock card
                        HomeSettingsSection(title = "Dock") {
                            HomeDividerRow(
                                icon = HomeRowIcon.FACES,
                                label = "Faces & StandBy",
                                isLast = false,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.STANDBY },
                            )
                            HomeDividerRow(
                                icon = HomeRowIcon.SCREENS,
                                label = "Screens",
                                isLast = true,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.SCREENS },
                            )
                        }

                        // 5. General card
                        HomeSettingsSection(title = "General") {
                            HomeDividerRow(
                                icon = HomeRowIcon.CONNECTION,
                                label = "Connection",
                                trailingNote = when (settings.connectionMode) {
                                    "wired" -> "Wired"
                                    "wireless" -> "Wireless"
                                    else -> "Auto"
                                },
                                isLast = false,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.CONNECTION },
                            )
                            HomeDividerRow(
                                icon = HomeRowIcon.CONTROLS,
                                label = "Controls & gestures",
                                isLast = false,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.CONTROLS },
                            )
                            HomeDividerRow(
                                icon = HomeRowIcon.UPDATES,
                                label = "Check for updates",
                                isLast = false,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.UPDATES },
                            )
                            HomeDividerRow(
                                icon = HomeRowIcon.ABOUT,
                                label = "About & support",
                                isLast = true,
                                hapticsEnabled = settings.hapticsEnabled,
                                onClick = { activeDetailPage = HomeSettingsPage.ABOUT },
                            )
                        }
                        }
                    }
                    }

                    Spacer(Modifier.height(4.dp))
                }

                // 6. Bottom-anchored Start Dock pill CTA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.bg)
                        .padding(top = 12.dp),
                ) {
                    SolennePrimaryPillButton(
                        text = "Start Dock",
                        onClick = { onEnterDockMode(null) },
                        reducedMotion = reducedMotion,
                        hapticsEnabled = settings.hapticsEnabled,
                    )
                }
            }

            var lastDetailPage by remember { mutableStateOf(HomeSettingsPage.LOOK) }
            LaunchedEffect(activeDetailPage) {
                activeDetailPage?.let { lastDetailPage = it }
            }

            // ---- SCREEN 2: PC DETAILS BOTTOM SHEET ----
            AnimatedVisibility(
                visible = showDetailsSheet,
                enter = fadeIn(tween(if (reducedMotion) 80 else 200)) +
                    slideInVertically(tween(if (reducedMotion) 80 else 240, easing = FastOutSlowInEasing)) { it / 6 },
                exit = fadeOut(tween(if (reducedMotion) 80 else 160)) +
                    slideOutVertically(tween(if (reducedMotion) 80 else 200, easing = FastOutSlowInEasing)) { it / 6 },
            ) {
                SolennePcDetailsOverlay(
                    ui = ui,
                    state = cardState,
                    reducedMotion = reducedMotion,
                    hapticsEnabled = settings.hapticsEnabled,
                    onDismiss = { showDetailsSheet = false },
                    onDisconnect = {
                        showDetailsSheet = false
                        onDisconnect()
                    },
                    onReconnect = {
                        showDetailsSheet = false
                        onReconnect()
                        reconnectAttemptNonce += 1
                    },
                    onUnpairConfirmed = {
                        showDetailsSheet = false
                        if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onUnpair()
                    },
                )
            }

            // ---- SCREEN 4: CONNECTION FAILED ----
            AnimatedVisibility(
                visible = showFailedScreen && !showManualIpFromFailed,
                enter = fadeIn(tween(if (reducedMotion) 80 else 200)) +
                    slideInHorizontally(tween(if (reducedMotion) 80 else 240, easing = FastOutSlowInEasing)) { it / 5 },
                exit = fadeOut(tween(if (reducedMotion) 80 else 160)) +
                    slideOutHorizontally(tween(if (reducedMotion) 80 else 200, easing = FastOutSlowInEasing)) { it / 5 },
            ) {
                SolenneConnectionFailedScreen(
                    reducedMotion = reducedMotion,
                    hapticsEnabled = settings.hapticsEnabled,
                    onBack = { showFailedScreen = false },
                    onTryAgain = {
                        showFailedScreen = false
                        onReconnect()
                        reconnectAttemptNonce += 1
                    },
                    onEnterIpAddress = {
                        showManualIpFromFailed = true
                    },
                )
            }

            // ---- MANUAL IP / CODE ENTRY FROM FAILED SCREEN ----
            AnimatedVisibility(
                visible = showManualIpFromFailed,
                enter = fadeIn(tween(if (reducedMotion) 80 else 200)) +
                    slideInHorizontally(tween(if (reducedMotion) 80 else 240, easing = FastOutSlowInEasing)) { it / 5 },
                exit = fadeOut(tween(if (reducedMotion) 80 else 160)) +
                    slideOutHorizontally(tween(if (reducedMotion) 80 else 200, easing = FastOutSlowInEasing)) { it / 5 },
            ) {
                SolennePairScreen(
                    ui = ui,
                    startInManualEntry = true,
                    homeThemeMode = settings.homeThemeMode,
                    onPair = { host, code ->
                        onPair(host, code)
                        showManualIpFromFailed = false
                        showFailedScreen = false
                    },
                    onRescan = onRescan,
                    onBack = { showManualIpFromFailed = false },
                )
            }

            // ---- SUB-SCREEN: SETTINGS DETAIL TABS ----
            AnimatedVisibility(
                visible = activeDetailPage != null,
                enter = fadeIn(tween(if (reducedMotion) 80 else 200)) +
                    slideInHorizontally(tween(if (reducedMotion) 80 else 250, easing = FastOutSlowInEasing)) { (it * 0.22f).toInt() },
                exit = fadeOut(tween(if (reducedMotion) 80 else 160)) +
                    slideOutHorizontally(tween(if (reducedMotion) 80 else 210, easing = FastOutSlowInEasing)) { (it * 0.22f).toInt() },
            ) {
                SolenneSettingsDetailScreen(
                    page = activeDetailPage ?: lastDetailPage,
                    ui = ui,
                    settings = settings,
                    currentTrack = currentTrack,
                    reducedMotion = reducedMotion,
                    onImportLocalLyrics = onImportLocalLyrics,
                    onPreview = onPreview,
                    onCommit = onCommit,
                    onSelectFace = onSelectFace,
                    onDeleteFace = onDeleteFace,
                    onRestoreStarterFaces = onRestoreStarterFaces,
                    onBack = { activeDetailPage = null },
                )
            }
        }
    }
}

@Composable
private fun HomePcStatusCard(
    state: PcCardState,
    ui: SolenneUiState,
    hostLabel: String,
    connectionMode: String,
    reducedMotion: Boolean,
    hapticsEnabled: Boolean,
    onCardClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val isConnected = state == PcCardState.CONNECTED
    val stats = ui.systemStats

    val cardBg by animateColorAsState(
        targetValue = palette.card,
        animationSpec = tween(if (reducedMotion) 60 else 220),
        label = "pc_card_bg",
    )
    val cardBorder by animateColorAsState(
        targetValue = palette.border,
        animationSpec = tween(if (reducedMotion) 60 else 220),
        label = "pc_card_border",
    )
    val dotColor by animateColorAsState(
        targetValue = when (state) {
            PcCardState.CONNECTED -> palette.statusGreen
            PcCardState.CONNECTING -> palette.statusAmber
            PcCardState.OFFLINE, PcCardState.NOT_PAIRED -> palette.statusGrey
        },
        animationSpec = tween(if (reducedMotion) 60 else 240),
        label = "pc_dot_color",
    )
    val pulseTransition = rememberInfiniteTransition(label = "pc_dot_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = if (state == PcCardState.CONNECTING) 0.35f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pc_dot_alpha",
    )

    val statusText = when (state) {
        PcCardState.CONNECTED -> if (ui.pcLocked) "PC Locked" else "Connected"
        PcCardState.CONNECTING -> "Connecting"
        PcCardState.OFFLINE -> "Offline"
        PcCardState.NOT_PAIRED -> "Not paired"
    }
    val subText = when (state) {
        PcCardState.CONNECTED -> {
            val transport = when {
                ui.connectionTransport == "Wired" || ui.connectedHost == "127.0.0.1" -> "Wired (USB)"
                hostLabel.isNotBlank() -> hostLabel
                else -> "Wireless"
            }
            val prof = ui.deckActiveProfile.takeIf { it.isNotBlank() }
            if (prof != null) "$transport · $prof" else transport
        }
        PcCardState.CONNECTING -> when {
            connectionMode == "wired" -> "Looking for USB cable…"
            hostLabel.isNotBlank() -> "Reaching $hostLabel…"
            else -> "Searching on Wi-Fi…"
        }
        PcCardState.OFFLINE -> when {
            connectionMode == "wired" -> "Plug in USB cable to connect"
            hostLabel.isNotBlank() -> "$hostLabel unreachable"
            else -> "PC companion offline"
        }
        PcCardState.NOT_PAIRED -> "Link your Windows PC"
    }
    val actionText = when (state) {
        PcCardState.CONNECTED, PcCardState.CONNECTING -> "Details"
        PcCardState.OFFLINE -> "Reconnect"
        PcCardState.NOT_PAIRED -> "Pair"
    }
    val isPrimaryAction = state == PcCardState.OFFLINE || state == PcCardState.NOT_PAIRED

    val cardInteraction = remember { MutableInteractionSource() }
    val pillInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .solennePressScale(cardInteraction, reducedMotion)
            .clip(RoundedCornerShape(SolenneTokens.HeroRadius))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(SolenneTokens.HeroRadius))
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                role = Role.Button,
            ) {
                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCardClick()
            }
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Two-column header: status left, centered Monitor SVG + Action button right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor.copy(alpha = if (reducedMotion) 1f else dotAlpha)),
                    )
                    Text(
                        text = "Windows PC",
                        color = palette.textSecondary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }

                AnimatedContent(
                    targetState = statusText,
                    transitionSpec = {
                        fadeIn(tween(if (reducedMotion) 60 else 180)) togetherWith
                            fadeOut(tween(if (reducedMotion) 60 else 140))
                    },
                    label = "pc_status_text",
                ) { label ->
                    Text(
                        text = label,
                        color = palette.textPrimary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 30.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.9).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = subText,
                    color = palette.textMuted,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                modifier = Modifier.width(96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SolenneMonitorIcon(
                    color = if (isConnected) palette.textPrimary else palette.textSecondary,
                    strokeWidthViewBox = 2f,
                    modifier = Modifier.size(width = 54.dp, height = 40.dp),
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .solennePressScale(pillInteraction, reducedMotion)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isPrimaryAction) palette.primaryCtaBg else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (isPrimaryAction) Color.Transparent else palette.outline,
                            shape = RoundedCornerShape(11.dp),
                        )
                        .clickable(
                            interactionSource = pillInteraction,
                            indication = null,
                            role = Role.Button,
                        ) {
                            if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onActionClick()
                        }
                        .padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = actionText,
                        color = if (isPrimaryAction) palette.primaryCtaText else palette.textPrimary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        // Minimal borderless live stats strip (zero emojis, pure typography)
        AnimatedVisibility(
            visible = isConnected,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(140)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.hairline),
                )

                val cpuVal = if (stats != null) "${stats.cpuPct.toInt()}%" else "--"
                val ramVal = if (stats != null) "${stats.ramPct.toInt()}%" else "--"
                val thirdLabel = if (stats?.batteryPct != null) "BAT" else "GPU"
                val thirdVal = when {
                    stats?.batteryPct != null -> "${stats.batteryPct}%"
                    stats != null -> "${stats.gpuPct.toInt()}%"
                    else -> "--"
                }
                val volVal = if (ui.isMuted) "Muted" else "${ui.volume}%"

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PcMinimalStat(label = "CPU", value = cpuVal)
                    PcMinimalStat(label = "RAM", value = ramVal)
                    PcMinimalStat(label = thirdLabel, value = thirdVal)
                    PcMinimalStat(label = "VOL", value = volVal)
                }
            }
        }
    }
}

@Composable
private fun PcMinimalStat(
    label: String,
    value: String,
) {
    val palette = LocalHomePalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            color = palette.textMuted,
            fontFamily = SolenneTokens.Font,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
        Text(
            text = value,
            color = palette.textPrimary,
            style = SolenneTokens.TabularStyle,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun HomeSettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalHomePalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = palette.textSecondary,
            fontFamily = SolenneTokens.Font,
            fontSize = 13.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.3.sp,
        )
        // Exact HTML reference: borderless #30302E 16dp rounded card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SolenneTokens.TileRadius))
                .background(palette.card),
        ) {
            content()
        }
    }
}

@Composable
private fun HomeDividerRow(
    icon: HomeRowIcon,
    label: String,
    isLast: Boolean,
    hapticsEnabled: Boolean,
    trailingNote: String? = null,
    onClick: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .background(if (pressed) palette.rowPressed else Color.Transparent)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                ) {
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HomeRowSvgIcon(
                kind = icon,
                color = palette.textPrimary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = label,
                color = palette.textPrimary,
                fontFamily = SolenneTokens.Font,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailingNote != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = trailingNote,
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
            Spacer(Modifier.width(6.dp))
            SolenneRowChevron()
        }
        if (!isLast) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 50.dp, end = 16.dp)
                    .height(1.dp)
                    .background(palette.hairline),
            )
        }
    }
}

// =========================================================================
// SCREEN 2: PC DETAILS BOTTOM SHEET (Full Live Details + 1:1 Swipe Down)
// =========================================================================
@Composable
private fun SolennePcDetailsOverlay(
    ui: SolenneUiState,
    state: PcCardState,
    reducedMotion: Boolean,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onUnpairConfirmed: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var confirmingUnpair by remember { mutableStateOf(false) }

    // 1:1 swipe-down-to-close state (works both on the drag handle AND when inner list is scrolled to top)
    val scrollState = rememberScrollState()
    var rawDragY by remember { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(density) { 92.dp.toPx() }
    val animatedDragY by animateFloatAsState(
        targetValue = rawDragY,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.86f),
        label = "pc_sheet_drag_y",
    )

    fun triggerDismiss() {
        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        rawDragY = 0f
        onDismiss()
    }

    val sheetNestedScroll = remember(scrollState, dismissThresholdPx, hapticsEnabled) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // If sheet is already pulled down, dragging back up retracts sheet first
                if (rawDragY > 0f && available.y < 0f) {
                    val consumedY = available.y.coerceAtLeast(-rawDragY)
                    rawDragY = (rawDragY + consumedY).coerceAtLeast(0f)
                    return Offset(0f, consumedY)
                }
                // If content is at top and user pulls down, pull the sheet down 1:1
                if (scrollState.value == 0 && available.y > 0f && source == NestedScrollSource.UserInput) {
                    rawDragY += available.y
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (scrollState.value == 0 && available.y > 0f && source == NestedScrollSource.UserInput) {
                    rawDragY += available.y
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (rawDragY > 0f) {
                    if (rawDragY >= dismissThresholdPx || available.y > 650f) {
                        triggerDismiss()
                    } else {
                        rawDragY = 0f
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val ipValue = ui.connectedHost.ifBlank { ui.discoveredHost }.ifBlank { "Unavailable" }
    val statusDotLabel = when (state) {
        PcCardState.CONNECTED -> "Connected"
        PcCardState.CONNECTING -> "Connecting…"
        PcCardState.OFFLINE -> "Offline"
        PcCardState.NOT_PAIRED -> "Not paired"
    }
    val statusDotColor = when (state) {
        PcCardState.CONNECTED -> palette.statusGreen
        PcCardState.CONNECTING -> palette.statusAmber
        PcCardState.OFFLINE, PcCardState.NOT_PAIRED -> palette.statusGrey
    }
    val sessionValue = when {
        state != PcCardState.CONNECTED -> "—"
        ui.pcLocked -> "Locked"
        ui.pcIdleSec >= 60 -> "Idle ${ui.pcIdleSec / 60}m"
        else -> "Active"
    }
    val clockSyncValue = if (state == PcCardState.CONNECTED) {
        "${if (ui.clockOffsetMs >= 0) "+" else ""}${ui.clockOffsetMs} ms"
    } else {
        "—"
    }
    val nowPlayingValue = ui.track?.let { t ->
        when {
            t.title.isNotBlank() && t.artist.isNotBlank() -> "${t.title} · ${t.artist}"
            t.title.isNotBlank() -> t.title
            else -> "Nothing playing"
        }
    } ?: "Nothing playing"
    val volumeValue = buildString {
        if (ui.isMuted) append("Muted (${ui.volume}%)") else append("${ui.volume}%")
        if (ui.micMuted) append(" · Mic muted")
    }
    val stats = ui.systemStats
    val cpuRamValue = stats?.let { s ->
        val ramStr = if (s.ramTotalGb > 0f) {
            " · ${"%.1f".format(s.ramUsedGb)}/${"%.0f".format(s.ramTotalGb)} GB"
        } else ""
        "${s.cpuPct.roundToInt()}% CPU$ramStr"
    }
    val gpuValue = stats?.takeIf { it.gpuName.isNotBlank() || it.gpuPct > 0f }?.let { s ->
        val temp = s.gpuTempC?.let { " · ${it.roundToInt()}°C" } ?: ""
        "${s.gpuPct.roundToInt()}%$temp"
    }
    val batteryValue = stats?.batteryPct?.let { pct ->
        if (stats.batteryCharging) "$pct% · Charging" else "$pct%"
    }
    val displaysValue = stats?.monitors?.takeIf { it.isNotEmpty() }?.let { list ->
        if (list.size == 1) "1 display" else "${list.size} displays"
    }
    val modeFlags = buildList {
        if (ui.dndOn) add("Do Not Disturb")
        if (ui.nightLightOn) add("Night Light")
    }.joinToString(" · ")

    val scrimAlpha = (1f - (animatedDragY / (dismissThresholdPx * 3.5f)).coerceIn(0f, 0.45f))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { triggerDismiss() },
            ),
    ) {
        // Dimmed backdrop header matching Solenne_Details.html
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_solenne_mark),
                contentDescription = null,
                colorFilter = ColorFilter.tint(palette.textMuted),
                modifier = Modifier.size(26.dp),
            )
            Text(
                text = "Solenne",
                color = palette.textMuted,
                fontFamily = SolenneTokens.DisplaySerif,
                fontSize = 30.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .graphicsLayer { translationY = animatedDragY.coerceAtLeast(0f) }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(palette.sheet)
                .nestedScroll(sheetNestedScroll)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border),
            )

            // Dedicated swipe-down handle & top bar (always captures downward swipe immediately)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(dismissThresholdPx, hapticsEnabled) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                rawDragY = (rawDragY + dragAmount).coerceAtLeast(0f)
                            },
                            onDragEnd = {
                                if (rawDragY >= dismissThresholdPx) {
                                    triggerDismiss()
                                } else {
                                    rawDragY = 0f
                                }
                            },
                            onDragCancel = { rawDragY = 0f },
                        )
                    }
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
            ) {
                SolenneBackChevronButton(
                    onClick = { triggerDismiss() },
                    contentDescriptionText = "Back to home",
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(width = 40.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.outline),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(scrollState)
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.padding(top = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SolenneMonitorIcon(
                        color = palette.textPrimary,
                        strokeWidthViewBox = 1f,
                        modifier = Modifier.size(width = 148.dp, height = 110.dp),
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Windows PC",
                        color = palette.textPrimary,
                        fontFamily = SolenneTokens.DisplaySerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor),
                        )
                        Text(
                            text = statusDotLabel,
                            color = palette.textSecondary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 14.sp,
                        )
                    }
                }

                // Connection details card
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Connection",
                        color = palette.textSecondary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(SolenneTokens.TileRadius))
                            .background(palette.cardRaised)
                            .padding(horizontal = 16.dp),
                    ) {
                        DetailsInfoRow(
                            label = "IP address",
                            value = if (ui.connectionTransport == "Wired" || ui.connectedHost == "127.0.0.1") "USB Cable" else ipValue,
                            tabular = true,
                            dividerColor = palette.tableDivider,
                        )
                        DetailsInfoRow(
                            label = "Protocol",
                            value = when {
                                ui.connectionTransport == "Wired" || ui.connectedHost == "127.0.0.1" -> "USB Cable (Wired)"
                                else -> "Wi-Fi (Wireless)"
                            },
                            dividerColor = palette.tableDivider,
                        )
                        DetailsInfoRow(
                            label = "PC session",
                            value = sessionValue,
                            dividerColor = palette.tableDivider,
                        )
                        DetailsInfoRow(
                            label = "Clock sync",
                            value = clockSyncValue,
                            tabular = true,
                            isLast = ui.errorText.isNullOrBlank(),
                            dividerColor = palette.tableDivider,
                        )
                        if (!ui.errorText.isNullOrBlank()) {
                            DetailsInfoRow(
                                label = "Last error",
                                value = ui.errorText,
                                isLast = true,
                                dividerColor = palette.tableDivider,
                            )
                        }
                    }
                }

                // Live PC state & hardware telemetry card
                if (state == PcCardState.CONNECTED) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Live status",
                            color = palette.textSecondary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                        val liveRows = buildList {
                            add(Triple("Now playing", nowPlayingValue, false))
                            add(Triple("Audio", volumeValue, true))
                            add(Triple("Deck profile", ui.deckActiveProfile.ifBlank { "Music" }, false))
                            if (cpuRamValue != null) add(Triple("System", cpuRamValue, true))
                            if (gpuValue != null) add(Triple("GPU", gpuValue, true))
                            if (batteryValue != null) add(Triple("PC battery", batteryValue, true))
                            if (displaysValue != null) add(Triple("Displays", displaysValue, false))
                            if (modeFlags.isNotBlank()) add(Triple("Active modes", modeFlags, false))
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(SolenneTokens.TileRadius))
                                .background(palette.cardRaised)
                                .padding(horizontal = 16.dp),
                        ) {
                            liveRows.forEachIndexed { idx, (lbl, valStr, isTab) ->
                                DetailsInfoRow(
                                    label = lbl,
                                    value = valStr,
                                    tabular = isTab,
                                    isLast = idx == liveRows.lastIndex,
                                    dividerColor = palette.tableDivider,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                if (!confirmingUnpair) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SolennePrimaryPillButton(
                            text = if (state == PcCardState.CONNECTED) "Disconnect" else "Reconnect",
                            onClick = if (state == PcCardState.CONNECTED) onDisconnect else onReconnect,
                            reducedMotion = reducedMotion,
                            hapticsEnabled = hapticsEnabled,
                        )
                        SolenneOutlinedPillButton(
                            text = "Unpair PC",
                            onClick = { confirmingUnpair = true },
                            reducedMotion = reducedMotion,
                            hapticsEnabled = hapticsEnabled,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Unpair Windows PC? You’ll need to pair again to reconnect.",
                            color = palette.textSecondary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SolenneOutlinedPillButton(
                                text = "Cancel",
                                onClick = { confirmingUnpair = false },
                                reducedMotion = reducedMotion,
                                hapticsEnabled = hapticsEnabled,
                                modifier = Modifier.weight(1f),
                            )
                            SolenneOutlinedPillButton(
                                text = "Unpair",
                                onClick = onUnpairConfirmed,
                                borderColor = palette.destructive,
                                textColor = palette.destructive,
                                reducedMotion = reducedMotion,
                                hapticsEnabled = hapticsEnabled,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsInfoRow(
    label: String,
    value: String,
    tabular: Boolean = false,
    isLast: Boolean = false,
    dividerColor: Color? = null,
) {
    val palette = LocalHomePalette.current
    val resolvedDivider = dividerColor ?: palette.hairline
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 15.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = palette.textPrimary,
                fontFamily = SolenneTokens.Font,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                color = palette.textSecondary,
                style = if (tabular) SolenneTokens.TabularStyle else TextStyle(fontFamily = SolenneTokens.Font),
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!isLast) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(resolvedDivider),
            )
        }
    }
}

// =========================================================================
// SCREEN 3: PAIR YOUR PC (Step-by-step Claude Monochrome + Quarto OTP)
// =========================================================================
private const val SOLENNE_PC_DOWNLOAD_URL = "https://github.com/omkarnub/Solenne/releases/latest"
private const val SOLENNE_MS_STORE_URL = "https://apps.microsoft.com/detail/9NN7L4MWN5ZV"

private enum class PairStep {
    WELCOME,
    CHOOSE_MODE,
    WIRELESS_METHOD,
    WIRED_SETUP,
    CODE_ENTRY,
    PERM_OVERLAY,
    PERM_BATTERY,
    READY_CHOICE,
}

@Composable
fun SolennePairScreen(
    ui: SolenneUiState,
    onPair: (String, String) -> Unit,
    onRescan: () -> Unit,
    onProbeUsb: () -> Unit = onRescan,
    onPairUri: ((String) -> Unit)? = null,
    onConfirmSas: (() -> Unit)? = null,
    onRejectSas: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onPairingComplete: (() -> Unit)? = null,
    onGoHome: (() -> Unit)? = null,
    isFirstTimeWalkthrough: Boolean = false,
    startInManualEntry: Boolean = false,
    homeThemeMode: String = "dark",
) {
    val palette = rememberHomePalette(homeThemeMode)
    val reducedMotion = rememberReducedMotion()
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    fun readBatteryUnrestricted(): Boolean = runCatching {
        val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    val canOverlay = remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val batteryUnrestricted = remember { mutableStateOf(readBatteryUnrestricted()) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                canOverlay.value = Settings.canDrawOverlays(context)
                batteryUnrestricted.value = readBatteryUnrestricted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var step by remember(startInManualEntry, isFirstTimeWalkthrough) {
        mutableStateOf(
            when {
                startInManualEntry -> PairStep.CODE_ENTRY
                isFirstTimeWalkthrough -> PairStep.WELCOME
                else -> PairStep.CHOOSE_MODE
            },
        )
    }
    var selectedWired by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showManualIpField by remember { mutableStateOf(false) }
    var cameraDeniedMsg by remember { mutableStateOf<String?>(null) }
    var copiedPcLink by remember { mutableStateOf(false) }
    var host by remember {
        mutableStateOf(
            when {
                ui.discoveredHost.isNotBlank() -> ui.discoveredHost
                ui.connectedHost.isNotBlank() -> ui.connectedHost
                else -> ""
            },
        )
    }
    var code by remember { mutableStateOf("") }
    var submittedCode by remember { mutableStateOf(false) }

    LaunchedEffect(ui.discoveredHost) {
        if (!selectedWired && ui.discoveredHost.isNotBlank() && host.isBlank()) {
            host = ui.discoveredHost
        }
    }

    LaunchedEffect(ui.errorText) {
        if (ui.errorText != null) {
            submittedCode = false
        }
    }

    LaunchedEffect(copiedPcLink) {
        if (copiedPcLink) {
            delay(2000)
            copiedPcLink = false
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            cameraDeniedMsg = null
            showQrScanner = true
        } else {
            cameraDeniedMsg = "Camera permission is required to scan QR codes."
        }
    }

    fun launchQrScanner() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.CAMERA,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            cameraDeniedMsg = null
            showQrScanner = true
        } else {
            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    fun openMicrosoftStore() {
        runCatching {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(SOLENNE_MS_STORE_URL),
            ).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun sharePcDownloadLink() {
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Solenne for Windows PC")
            putExtra(
                android.content.Intent.EXTRA_TEXT,
                "Install Solenne on your Windows PC: $SOLENNE_PC_DOWNLOAD_URL",
            )
        }
        runCatching {
            context.startActivity(android.content.Intent.createChooser(shareIntent, "Send PC app link"))
        }
    }

    fun copyPcDownloadLink() {
        runCatching {
            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("Solenne PC download", SOLENNE_PC_DOWNLOAD_URL))
            copiedPcLink = true
            android.widget.Toast.makeText(context, "PC download link copied", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun openOverlayPermissionSettings() {
        runCatching {
            val intent = android.content.Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openBatteryOptimizationSettings() {
        val openedDirect = runCatching {
            val intent = android.content.Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                android.net.Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (!openedDirect) {
            runCatching {
                context.startActivity(
                    android.content.Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            }
        }
    }

    fun navigateBack() {
        when (step) {
            PairStep.WELCOME -> onBack?.invoke()
            PairStep.CHOOSE_MODE -> {
                if (isFirstTimeWalkthrough) {
                    step = PairStep.WELCOME
                } else {
                    onBack?.invoke()
                }
            }
            PairStep.WIRELESS_METHOD, PairStep.WIRED_SETUP -> {
                cameraDeniedMsg = null
                step = PairStep.CHOOSE_MODE
            }
            PairStep.CODE_ENTRY -> {
                if (startInManualEntry && onBack != null) {
                    onBack()
                } else {
                    submittedCode = false
                    code = ""
                    step = if (selectedWired) PairStep.WIRED_SETUP else PairStep.WIRELESS_METHOD
                }
            }
            PairStep.PERM_OVERLAY -> {
                // Already paired; stay on permission slide (use "Not now" to skip)
            }
            PairStep.PERM_BATTERY -> {
                step = PairStep.PERM_OVERLAY
            }
            PairStep.READY_CHOICE -> {
                if (isFirstTimeWalkthrough) {
                    step = PairStep.PERM_BATTERY
                } else {
                    (onGoHome ?: onBack)?.invoke()
                }
            }
        }
    }

    BackHandler(enabled = !showQrScanner && (step != PairStep.WELCOME || onBack != null)) {
        navigateBack()
    }

    val effectiveHost = if (selectedWired) {
        "127.0.0.1"
    } else {
        host.trim().ifBlank { ui.discoveredHost }
    }
    val pcDisplayName = ui.discoveredName.ifBlank { "Windows PC" }

    val otpPhase = when {
        ui.isPaired -> QuartoOtpPhase.OK
        ui.errorText != null -> QuartoOtpPhase.ERROR
        submittedCode || ui.isConnecting -> QuartoOtpPhase.CHECKING
        code.isNotEmpty() -> QuartoOtpPhase.FILLING
        else -> QuartoOtpPhase.IDLE
    }

    CompositionLocalProvider(LocalHomePalette provides palette) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val appleEase = remember { androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
            val completionTriggered = remember { mutableStateOf(false) }
            val fireCompletion: () -> Unit = {
                if (!completionTriggered.value) {
                    completionTriggered.value = true
                    step = if (isFirstTimeWalkthrough) {
                        PairStep.PERM_OVERLAY
                    } else {
                        PairStep.READY_CHOICE
                    }
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(100))
                    } else {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val enterOffset = if (forward) 72 else -56
                        val exitOffset = if (forward) -44 else 56
                        (fadeIn(tween(300, easing = appleEase)) +
                            slideInHorizontally(tween(340, easing = appleEase)) { enterOffset } +
                            scaleIn(initialScale = 0.975f, animationSpec = tween(340, easing = appleEase)))
                            .togetherWith(
                                fadeOut(tween(210, easing = appleEase)) +
                                    slideOutHorizontally(tween(280, easing = appleEase)) { exitOffset } +
                                    scaleOut(targetScale = 0.98f, animationSpec = tween(280, easing = appleEase)),
                            )
                    }
                },
                label = "pair_step_transition",
            ) { activeStep ->
                when (activeStep) {
                    // =====================================================
                    // STEP 0: FIRST-TIME WELCOME HERO
                    // =====================================================
                    PairStep.WELCOME -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Spacer(Modifier.size(36.dp))
                                OnboardingStepDots(currentIndex = 0, totalSteps = 5)
                                if (onBack != null) {
                                    Text(
                                        text = "Skip",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = onBack,
                                            )
                                            .padding(horizontal = 6.dp, vertical = 6.dp),
                                    )
                                } else {
                                    Spacer(Modifier.size(36.dp))
                                }
                            }

                            Spacer(Modifier.weight(0.55f))

                            WelcomeDockAnimArt(
                                reducedMotion = reducedMotion,
                                height = 188.dp,
                            )

                            Spacer(Modifier.height(28.dp))

                            Text(
                                text = "Welcome to Solenne",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.DisplaySerif,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Turn your phone into a calm desk dock — live clock, lyrics, and media synced effortlessly with your Windows PC.",
                                color = palette.textSecondary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp),
                            )

                            Spacer(Modifier.weight(1f))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SolennePrimaryPillButton(
                                    text = "Get started",
                                    onClick = { step = PairStep.CHOOSE_MODE },
                                    reducedMotion = reducedMotion,
                                )
                            }
                        }
                    }

                    // =====================================================
                    // STEP 1: CHOOSE WIRED OR WIRELESS
                    // =====================================================
                    PairStep.CHOOSE_MODE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                if (isFirstTimeWalkthrough || onBack != null) {
                                    SolenneBackChevronButton(onClick = { navigateBack() })
                                } else {
                                    Spacer(Modifier.size(36.dp))
                                }
                                if (isFirstTimeWalkthrough) {
                                    OnboardingStepDots(currentIndex = 1, totalSteps = 5)
                                }
                                if (onBack != null) {
                                    Text(
                                        text = "Skip",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = onBack,
                                            )
                                            .padding(horizontal = 6.dp, vertical = 6.dp),
                                    )
                                } else {
                                    Spacer(Modifier.size(36.dp))
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            ConnectionChoiceAnimArt(
                                reducedMotion = reducedMotion,
                                height = 108.dp,
                            )

                            Spacer(Modifier.height(14.dp))

                            Text(
                                text = "Connect your PC",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.DisplaySerif,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Normal,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Choose how to link this phone.",
                                color = palette.textSecondary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                            )

                            Spacer(Modifier.height(24.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                PairOptionCard(
                                    title = "Wireless",
                                    subtitle = "Same Wi-Fi network",
                                    icon = { SolenneWifiSvgIcon(color = palette.textPrimary) },
                                    onClick = {
                                        selectedWired = false
                                        onRescan()
                                        step = PairStep.WIRELESS_METHOD
                                    },
                                )
                                PairOptionCard(
                                    title = "Wired",
                                    subtitle = "Direct USB cable",
                                    icon = { SolenneUsbSvgIcon(color = palette.textPrimary) },
                                    onClick = {
                                        selectedWired = true
                                        onRescan()
                                        step = PairStep.WIRED_SETUP
                                    },
                                )
                            }

                            Spacer(Modifier.weight(1f))

                            // Prominent yet minimal PC companion download card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .clip(RoundedCornerShape(SolenneTokens.TileRadius))
                                    .background(palette.card)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(SolenneTokens.TileRadius))
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.cardRaised)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Canvas(modifier = Modifier.size(16.dp)) {
                                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                                                width = 1.5.dp.toPx(),
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                                join = androidx.compose.ui.graphics.StrokeJoin.Round,
                                            )
                                            drawRoundRect(
                                                color = palette.textPrimary,
                                                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.08f, size.height * 0.14f),
                                                size = androidx.compose.ui.geometry.Size(size.width * 0.84f, size.height * 0.56f),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                                                style = stroke,
                                            )
                                            drawLine(
                                                color = palette.textPrimary,
                                                start = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.70f),
                                                end = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.88f),
                                                strokeWidth = 1.5.dp.toPx(),
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                            )
                                            drawLine(
                                                color = palette.textPrimary,
                                                start = androidx.compose.ui.geometry.Offset(size.width * 0.30f, size.height * 0.88f),
                                                end = androidx.compose.ui.geometry.Offset(size.width * 0.70f, size.height * 0.88f),
                                                strokeWidth = 1.5.dp.toPx(),
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Need the Windows PC app?",
                                            color = palette.textPrimary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "Install Solenne on your PC before pairing.",
                                            color = palette.textSecondary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp,
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(SolenneTokens.PillRadius))
                                        .background(palette.primaryCtaBg)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { openMicrosoftStore() },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Canvas(modifier = Modifier.size(13.dp)) {
                                            val gap = 1.6.dp.toPx()
                                            val cell = (size.width - gap) / 2f
                                            val c = palette.primaryCtaText
                                            drawRect(c, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Size(cell, cell))
                                            drawRect(c, androidx.compose.ui.geometry.Offset(cell + gap, 0f), androidx.compose.ui.geometry.Size(cell, cell))
                                            drawRect(c, androidx.compose.ui.geometry.Offset(0f, cell + gap), androidx.compose.ui.geometry.Size(cell, cell))
                                            drawRect(c, androidx.compose.ui.geometry.Offset(cell + gap, cell + gap), androidx.compose.ui.geometry.Size(cell, cell))
                                        }
                                        Text(
                                            text = "Get on Microsoft Store",
                                            color = palette.primaryCtaText,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(SolenneTokens.PillRadius))
                                            .background(palette.cardRaised)
                                            .border(1.dp, palette.hairline, RoundedCornerShape(SolenneTokens.PillRadius))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { sharePcDownloadLink() },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Share link",
                                            color = palette.textPrimary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(SolenneTokens.PillRadius))
                                            .background(palette.cardRaised)
                                            .border(
                                                1.dp,
                                                if (copiedPcLink) palette.statusGreen.copy(alpha = 0.55f) else palette.hairline,
                                                RoundedCornerShape(SolenneTokens.PillRadius),
                                            )
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { copyPcDownloadLink() },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = if (copiedPcLink) "Link copied" else "Copy link",
                                            color = if (copiedPcLink) palette.statusGreen else palette.textPrimary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // =====================================================
                    // STEP 2A: WIRELESS - QR OR 6-DIGIT CODE
                    // =====================================================
                    PairStep.WIRELESS_METHOD -> {
                        val foundWifi = ui.discoveredHost.isNotBlank()
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                SolenneBackChevronButton(onClick = { navigateBack() })
                                if (isFirstTimeWalkthrough) {
                                    OnboardingStepDots(currentIndex = 1, totalSteps = 5)
                                }
                                Spacer(Modifier.size(36.dp))
                            }

                            Spacer(Modifier.height(14.dp))

                            WirelessWaveAnimArt(
                                pcFound = foundWifi,
                                reducedMotion = reducedMotion,
                                height = 100.dp,
                            )

                            Spacer(Modifier.height(14.dp))

                            Text(
                                text = "Wireless",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.DisplaySerif,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Normal,
                            )

                            Spacer(Modifier.height(10.dp))

                            // Quiet inline PC detection status
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (foundWifi) palette.statusGreen else palette.textMuted),
                                )
                                if (foundWifi) {
                                    Text(
                                        text = "PC found",
                                        color = palette.textPrimary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "$pcDisplayName  ${ui.discoveredHost}",
                                        color = palette.textMuted,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Text(
                                        text = "Searching on Wi-Fi...",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 14.sp,
                                    )
                                    Text(
                                        text = "Rescan",
                                        color = palette.textPrimary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { onRescan() },
                                            )
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.height(32.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                PairOptionCard(
                                    title = "Scan QR code",
                                    subtitle = "Point camera at your PC",
                                    icon = { SolenneQrSvgIcon(color = palette.textPrimary) },
                                    onClick = { launchQrScanner() },
                                )
                                PairOptionCard(
                                    title = "Enter 6-digit code",
                                    subtitle = "Type the code shown on PC",
                                    icon = { SolenneKeypadSvgIcon(color = palette.textPrimary) },
                                    onClick = {
                                        if (ui.discoveredHost.isNotBlank()) {
                                            host = ui.discoveredHost
                                        }
                                        code = ""
                                        submittedCode = false
                                        step = PairStep.CODE_ENTRY
                                    },
                                )
                            }

                            if (cameraDeniedMsg != null) {
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = cameraDeniedMsg.orEmpty(),
                                    color = palette.destructive,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                )
                            }
                        }
                    }

                    // =====================================================
                    // STEP 2B: WIRED - USB CABLE SETUP
                    // =====================================================
                    PairStep.WIRED_SETUP -> {
                        val usbReady = ui.usbTunnelAvailable
                        LaunchedEffect(usbReady) {
                            if (!usbReady) {
                                onProbeUsb()
                            }
                            while (!usbReady) {
                                delay(2500L)
                                onProbeUsb()
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                SolenneBackChevronButton(onClick = { navigateBack() })
                                if (isFirstTimeWalkthrough) {
                                    OnboardingStepDots(currentIndex = 1, totalSteps = 5)
                                }
                                Spacer(Modifier.size(36.dp))
                            }

                            Spacer(Modifier.height(14.dp))

                            WiredUsbAnimArt(
                                usbReady = usbReady,
                                reducedMotion = reducedMotion,
                                height = 100.dp,
                            )

                            Spacer(Modifier.height(14.dp))

                            Text(
                                text = "Wired",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.DisplaySerif,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Normal,
                            )

                            Spacer(Modifier.height(10.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (usbReady) palette.statusGreen else palette.textMuted),
                                )
                                Text(
                                    text = if (usbReady) "USB cable connected" else "Waiting for USB cable...",
                                    color = if (usbReady) palette.textPrimary else palette.textSecondary,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 14.sp,
                                    fontWeight = if (usbReady) FontWeight.Medium else FontWeight.Normal,
                                )
                            }

                            Spacer(Modifier.height(28.dp))

                            if (!usbReady) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(SolenneTokens.TileRadius))
                                        .background(palette.card)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(SolenneTokens.TileRadius))
                                        .padding(horizontal = 16.dp),
                                ) {
                                    PairStepRow("1. Plug your phone into your PC with a USB cable")
                                    PairStepRow("2. Turn on USB debugging in Developer Options")
                                    PairStepRow("3. Open Solenne on your PC and tap Allow", isLast = true)
                                }
                            } else {
                                PairOptionCard(
                                    title = "Enter 6-digit code",
                                    subtitle = "Direct USB tunnel ready",
                                    icon = { SolenneKeypadSvgIcon(color = palette.textPrimary) },
                                    onClick = {
                                        host = "127.0.0.1"
                                        code = ""
                                        submittedCode = false
                                        step = PairStep.CODE_ENTRY
                                    },
                                )
                            }

                            Spacer(Modifier.weight(1f))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (usbReady) {
                                    SolennePrimaryPillButton(
                                        text = "Continue",
                                        onClick = {
                                            host = "127.0.0.1"
                                            code = ""
                                            submittedCode = false
                                            step = PairStep.CODE_ENTRY
                                        },
                                        reducedMotion = reducedMotion,
                                    )
                                } else {
                                    SolennePrimaryPillButton(
                                        text = "Check again",
                                        onClick = { onRescan() },
                                        reducedMotion = reducedMotion,
                                    )
                                    Text(
                                        text = "Open Developer Options",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(
                                                            android.content.Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                                        )
                                                    }.onFailure {
                                                        runCatching {
                                                            context.startActivity(
                                                                android.content.Intent(Settings.ACTION_SETTINGS)
                                                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                                            )
                                                        }
                                                    }
                                                },
                                            )
                                            .padding(vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    // =====================================================
                    // STEP 3: QUARTO 6-DIGIT VERIFICATION CODE
                    // =====================================================
                    PairStep.CODE_ENTRY -> {
                        val hasTargetHost = effectiveHost.isNotBlank()
                        val showIpInput = !selectedWired && (showManualIpField || !hasTargetHost)

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                SolenneBackChevronButton(onClick = { navigateBack() })
                                if (!selectedWired && otpPhase != QuartoOtpPhase.OK) {
                                    Text(
                                        text = "Scan QR",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { launchQrScanner() },
                                            )
                                            .padding(horizontal = 6.dp, vertical = 6.dp),
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Spacer(Modifier.height(24.dp))

                                AnimatedContent(
                                    targetState = otpPhase == QuartoOtpPhase.OK,
                                    transitionSpec = {
                                        (fadeIn(tween(320, easing = appleEase)) +
                                            slideInVertically(tween(340, easing = appleEase)) { 10 })
                                            .togetherWith(
                                                fadeOut(tween(180)) +
                                                    slideOutVertically(tween(200)) { -10 },
                                            )
                                    },
                                    label = "pair_code_title_swap",
                                ) { isOk ->
                                    Text(
                                        text = if (isOk) "Connected" else "Enter pairing code",
                                        color = if (isOk) palette.statusGreen else palette.textPrimary,
                                        fontFamily = SolenneTokens.DisplaySerif,
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.Normal,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                Spacer(Modifier.height(8.dp))

                                // Detected PC name with dim address
                                if (otpPhase == QuartoOtpPhase.OK) {
                                    Text(
                                        text = if (selectedWired) "Paired over USB cable" else "Paired with $pcDisplayName",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 14.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                } else if (hasTargetHost) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(palette.statusGreen),
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = if (selectedWired) "USB cable" else pcDisplayName,
                                            color = palette.textPrimary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = effectiveHost,
                                            color = palette.textMuted,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 13.sp,
                                        )
                                    }
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            text = "No PC found on Wi-Fi",
                                            color = palette.textSecondary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 14.sp,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Rescan",
                                            color = palette.textPrimary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    onClick = { onRescan() },
                                                )
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                        )
                                    }
                                }

                                Spacer(Modifier.height(20.dp))

                                // Auto-clear wrong OTP code after brief shake feedback so user can re-type immediately
                                LaunchedEffect(ui.errorText) {
                                    if (!ui.errorText.isNullOrBlank() && code.isNotEmpty()) {
                                        delay(750L)
                                        code = ""
                                        submittedCode = false
                                    }
                                }

                                // Monochrome Quarto 6-digit animated OTP field
                                SolenneQuartoOtpField(
                                    code = code,
                                    onCodeChange = { next ->
                                        if (ui.errorText != null && next.length > code.length) {
                                            // Typing over an error starts fresh
                                            code = next.takeLast(1)
                                            submittedCode = false
                                        } else {
                                            code = next
                                            if (next.length < 6) submittedCode = false
                                        }
                                    },
                                    phase = otpPhase,
                                    errorMessage = ui.errorText,
                                    onComplete = { entered ->
                                        if (effectiveHost.isNotBlank() && entered.length == 6 && !submittedCode) {
                                            submittedCode = true
                                            onPair(effectiveHost, entered)
                                        }
                                    },
                                    onSuccessAnimationComplete = fireCompletion,
                                    reducedMotion = reducedMotion,
                                )

                                // Single-step PC approval indicator (phone completes automatically once PC approves)
                                val pendingSas = ui.pairPendingSas
                                AnimatedVisibility(
                                    visible = !pendingSas.isNullOrBlank() && otpPhase != QuartoOtpPhase.OK,
                                    enter = expandVertically(tween(240, easing = appleEase)) + fadeIn(tween(200)),
                                    exit = shrinkVertically(tween(180, easing = appleEase)) + fadeOut(tween(140)),
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 14.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(palette.card)
                                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                    ) {
                                        Text(
                                            text = "Approve on your PC to connect",
                                            color = palette.textPrimary,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Security code: ${pendingSas.orEmpty()}",
                                            color = palette.textMuted,
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            letterSpacing = 0.8.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }

                                if (otpPhase != QuartoOtpPhase.OK) {
                                    if (!selectedWired && hasTargetHost) {
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            text = if (showManualIpField) "Hide IP address" else "Enter IP manually",
                                            color = palette.textMuted,
                                            fontFamily = SolenneTokens.Font,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    onClick = { showManualIpField = !showManualIpField },
                                                )
                                                .padding(vertical = 4.dp),
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = showIpInput,
                                        enter = expandVertically(tween(280, easing = appleEase)) + fadeIn(tween(240)),
                                        exit = shrinkVertically(tween(220, easing = appleEase)) + fadeOut(tween(160)),
                                    ) {
                                        Column {
                                            Spacer(Modifier.height(14.dp))
                                            MonochromeInputField(
                                                label = "PC IP address",
                                                value = host,
                                                onValueChange = { host = it.trim() },
                                                placeholder = "192.168.1.42",
                                                trailingLabel = "Scan",
                                                onTrailingClick = {
                                                    host = ""
                                                    onRescan()
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            if (otpPhase == QuartoOtpPhase.OK) {
                                Spacer(Modifier.height(12.dp))
                                SolennePrimaryPillButton(
                                    text = "Continue",
                                    onClick = fireCompletion,
                                    reducedMotion = reducedMotion,
                                )
                            } else if (showIpInput && code.length == 6 && otpPhase != QuartoOtpPhase.CHECKING) {
                                Spacer(Modifier.height(12.dp))
                                SolennePrimaryPillButton(
                                    text = "Pair with PC",
                                    enabled = effectiveHost.isNotBlank(),
                                    onClick = {
                                        submittedCode = true
                                        onPair(effectiveHost, code)
                                    },
                                    reducedMotion = reducedMotion,
                                )
                            }
                        }
                    }

                    // =====================================================
                    // STEP 4: PERMISSION SLIDE 1 - AUTO-START / OVERLAY
                    // =====================================================
                    PairStep.PERM_OVERLAY -> {
                        val granted = canOverlay.value
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Spacer(Modifier.size(36.dp))
                                OnboardingStepDots(currentIndex = 2, totalSteps = 5)
                                Text(
                                    text = "Not now",
                                    color = palette.textSecondary,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { step = PairStep.PERM_BATTERY },
                                        )
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                )
                            }

                            Spacer(Modifier.weight(0.45f))

                            PermissionOverlayAnimArt(
                                granted = granted,
                                reducedMotion = reducedMotion,
                                height = 156.dp,
                            )

                            Spacer(Modifier.height(26.dp))

                            Text(
                                text = "Auto-start your dock",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.DisplaySerif,
                                fontSize = 29.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Allow Display over other apps so Solenne can wake automatically when your PC turns on or when plugged in during daily use.",
                                color = palette.textSecondary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 14.5.sp,
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                            )

                            if (granted) {
                                Spacer(Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(palette.statusGreen),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Permission granted",
                                        color = palette.statusGreen,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SolennePrimaryPillButton(
                                    text = if (granted) "Continue" else "Allow Auto-Start",
                                    onClick = {
                                        if (granted) {
                                            step = PairStep.PERM_BATTERY
                                        } else {
                                            openOverlayPermissionSettings()
                                        }
                                    },
                                    reducedMotion = reducedMotion,
                                )
                                if (!granted) {
                                    Text(
                                        text = "Skip for now",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { step = PairStep.PERM_BATTERY },
                                            )
                                            .padding(vertical = 6.dp, horizontal = 12.dp),
                                    )
                                }
                            }
                        }
                    }

                    // =====================================================
                    // STEP 5: PERMISSION SLIDE 2 - BACKGROUND / BATTERY
                    // =====================================================
                    PairStep.PERM_BATTERY -> {
                        val granted = batteryUnrestricted.value
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                SolenneBackChevronButton(onClick = { step = PairStep.PERM_OVERLAY })
                                OnboardingStepDots(currentIndex = 3, totalSteps = 5)
                                Text(
                                    text = "Not now",
                                    color = palette.textSecondary,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { step = PairStep.READY_CHOICE },
                                        )
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                )
                            }

                            Spacer(Modifier.weight(0.45f))

                            PermissionBatteryAnimArt(
                                granted = granted,
                                reducedMotion = reducedMotion,
                                height = 156.dp,
                            )

                            Spacer(Modifier.height(26.dp))

                            Text(
                                text = "Stay ready overnight",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.DisplaySerif,
                                fontSize = 29.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Allow unrestricted background battery so Android doesn't pause Solenne's connection or auto-start listener while idle.",
                                color = palette.textSecondary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 14.5.sp,
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                            )

                            if (granted) {
                                Spacer(Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(palette.statusGreen),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Unrestricted battery allowed",
                                        color = palette.statusGreen,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SolennePrimaryPillButton(
                                    text = if (granted) "Continue" else "Allow Background Sync",
                                    onClick = {
                                        if (granted) {
                                            step = PairStep.READY_CHOICE
                                        } else {
                                            openBatteryOptimizationSettings()
                                        }
                                    },
                                    reducedMotion = reducedMotion,
                                )
                                if (!granted) {
                                    Text(
                                        text = "Skip for now",
                                        color = palette.textSecondary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { step = PairStep.READY_CHOICE },
                                            )
                                            .padding(vertical = 6.dp, horizontal = 12.dp),
                                    )
                                }
                            }
                        }
                    }

                    // =====================================================
                    // STEP 6: READY - EXPLICIT CHOICE (NO AUTO-DOCK)
                    // =====================================================
                    PairStep.READY_CHOICE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                if (isFirstTimeWalkthrough) {
                                    SolenneBackChevronButton(onClick = { step = PairStep.PERM_BATTERY })
                                    OnboardingStepDots(currentIndex = 4, totalSteps = 5)
                                } else {
                                    Spacer(Modifier.size(36.dp))
                                }
                                Spacer(Modifier.size(36.dp))
                            }

                            Spacer(Modifier.weight(0.5f))

                            ReadyDockAnimArt(
                                reducedMotion = reducedMotion,
                                height = 164.dp,
                            )

                            Spacer(Modifier.height(26.dp))

                            Text(
                                text = "You're all set",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.DisplaySerif,
                                fontSize = 31.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Connected to $pcDisplayName. Launch Dock Mode whenever you're ready, or explore Home to customize your clock faces first.",
                                color = palette.textSecondary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 14.5.sp,
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                            )

                            Spacer(Modifier.weight(1f))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SolennePrimaryPillButton(
                                    text = "Enter Dock Mode",
                                    onClick = { (onPairingComplete ?: onBack)?.invoke() },
                                    reducedMotion = reducedMotion,
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .clip(RoundedCornerShape(SolenneTokens.PillRadius))
                                        .background(palette.card)
                                        .border(1.dp, palette.hairline, RoundedCornerShape(SolenneTokens.PillRadius))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { (onGoHome ?: onBack)?.invoke() },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Go to Home",
                                        color = palette.textPrimary,
                                        fontFamily = SolenneTokens.Font,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showQrScanner,
                enter = if (reducedMotion) {
                    fadeIn(tween(120))
                } else {
                    fadeIn(tween(260, easing = appleEase)) +
                        scaleIn(initialScale = 0.98f, animationSpec = tween(300, easing = appleEase))
                },
                exit = if (reducedMotion) {
                    fadeOut(tween(100))
                } else {
                    fadeOut(tween(220, easing = appleEase)) +
                        scaleOut(targetScale = 0.985f, animationSpec = tween(220, easing = appleEase))
                },
            ) {
                SolenneQrScannerOverlay(
                    onScanned = { payload ->
                        showQrScanner = false
                        selectedWired = (payload.host == "127.0.0.1")
                        host = payload.host
                        code = payload.code
                        submittedCode = true
                        step = PairStep.CODE_ENTRY
                        val rawUri = payload.rawUri
                        if (!rawUri.isNullOrBlank() && onPairUri != null) {
                            onPairUri(rawUri)
                        } else {
                            onPair(payload.host, payload.code)
                        }
                    },
                    onManualEntry = {
                        showQrScanner = false
                        step = PairStep.CODE_ENTRY
                    },
                    onClose = { showQrScanner = false },
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepDots(
    currentIndex: Int,
    totalSteps: Int,
) {
    val palette = LocalHomePalette.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until totalSteps) {
            val isActive = i == currentIndex
            val isDone = i < currentIndex
            val dotWidth by animateDpAsState(
                targetValue = if (isActive) 18.dp else 6.dp,
                animationSpec = tween(260),
                label = "step_dot_w_$i",
            )
            Box(
                modifier = Modifier
                    .width(dotWidth)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isActive -> palette.textPrimary
                            isDone -> palette.textSecondary.copy(alpha = 0.65f)
                            else -> palette.hairline
                        },
                    ),
            )
        }
    }
}

@Composable
private fun PairOptionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.972f else 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 500f),
        label = "pair_card_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (pressed) palette.cardRaised else palette.card,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "pair_card_bg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .border(1.dp, palette.hairline, RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.cardRaised),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontFamily = SolenneTokens.Font,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontFamily = SolenneTokens.Font,
                fontSize = 13.5.sp,
            )
        }
        SolenneChevronRightSvgIcon(color = palette.textMuted)
    }
}

@Composable
private fun PairStepRow(text: String, isLast: Boolean = false) {
    val palette = LocalHomePalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            color = palette.textPrimary,
            fontFamily = SolenneTokens.Font,
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.padding(vertical = 15.dp),
        )
        if (!isLast) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.hairline),
            )
        }
    }
}

@Composable
private fun MonochromeInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailingLabel: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    val palette = LocalHomePalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = palette.textSecondary,
            fontFamily = SolenneTokens.Font,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = palette.textMuted,
                        style = SolenneTokens.TabularStyle,
                        fontSize = 15.sp,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = SolenneTokens.TabularStyle.copy(
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                    ),
                    cursorBrush = SolidColor(palette.textPrimary),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailingLabel != null && onTrailingClick != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = trailingLabel,
                    color = palette.textPrimary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, palette.outline, RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onTrailingClick,
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

// =========================================================================
// SCREEN 4: CONNECTION FAILED (Claude Dark + Light)
// =========================================================================
@Composable
fun SolenneConnectionFailedScreen(
    reducedMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
    onBack: () -> Unit,
    onTryAgain: () -> Unit,
    onEnterIpAddress: () -> Unit,
) {
    val palette = LocalHomePalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SolenneBackChevronButton(onClick = onBack)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                SolenneMonitorIcon(
                    color = palette.textPrimary,
                    strokeWidthViewBox = 1f,
                    slashed = true,
                    modifier = Modifier.size(width = 160.dp, height = 120.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Couldn’t connect",
                    color = palette.textPrimary,
                    fontFamily = SolenneTokens.DisplaySerif,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp,
                )
                Text(
                    text = "Your PC didn’t respond. Check these, then try again.",
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 15.sp,
                    lineHeight = 22.5.sp,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SolenneTokens.TileRadius))
                    .background(palette.card)
                    .padding(horizontal = 16.dp),
            ) {
                DetailsInfoRow(label = "PC app", value = "Open and running")
                DetailsInfoRow(label = "Wi-Fi", value = "Same network")
                DetailsInfoRow(label = "Firewall", value = "Solenne allowed", isLast = true)
            }
        }

        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SolennePrimaryPillButton(
                text = "Try again",
                onClick = onTryAgain,
                reducedMotion = reducedMotion,
                hapticsEnabled = hapticsEnabled,
            )
            SolenneOutlinedPillButton(
                text = "Enter IP address",
                onClick = onEnterIpAddress,
                reducedMotion = reducedMotion,
                hapticsEnabled = hapticsEnabled,
            )
        }
    }
}

// =========================================================================
// SETTINGS DETAIL SCREEN + INFO POPUP (Claude Dark & Light)
// =========================================================================
private data class SettingInfoData(
    val title: String,
    val body: String,
)

private val LocalShowSettingInfo = staticCompositionLocalOf<(String, String) -> Unit> { { _, _ -> } }

@Composable
private fun SettingInfoButton(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val showInfo = LocalShowSettingInfo.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tint by animateColorAsState(
        targetValue = if (pressed) palette.textPrimary else palette.textMuted,
        animationSpec = tween(140),
        label = "info_btn_tint",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(26.dp)
            .solennePressScale(interaction, reducedMotion = false)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showInfo(title, body)
            }
            .semantics { contentDescription = "About $title" },
    ) {
        Canvas(modifier = Modifier.size(15.dp)) {
            val stroke = 1.35.dp.toPx()
            val radius = (min(size.width, size.height) - stroke) / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f
            drawCircle(
                color = tint,
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = stroke),
            )
            drawCircle(
                color = tint,
                radius = stroke * 0.62f,
                center = Offset(cx, cy - radius * 0.36f),
            )
            drawLine(
                color = tint,
                start = Offset(cx, cy - radius * 0.04f),
                end = Offset(cx, cy + radius * 0.44f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun SolenneSettingInfoPopup(
    info: SettingInfoData?,
    reducedMotion: Boolean,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    val palette = LocalHomePalette.current
    var lastInfo by remember { mutableStateOf(SettingInfoData("", "")) }
    LaunchedEffect(info) {
        if (info != null) lastInfo = info
    }
    BackHandler(enabled = info != null) { onDismiss() }

    AnimatedVisibility(
        visible = info != null,
        enter = fadeIn(tween(if (reducedMotion) 80 else 180)),
        exit = fadeOut(tween(if (reducedMotion) 80 else 140)),
    ) {
        val displayed = info ?: lastInfo
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (palette.isDark) 0.58f else 0.34f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .animateEnterExit(
                        enter = scaleIn(
                            tween(if (reducedMotion) 80 else 210, easing = FastOutSlowInEasing),
                            initialScale = 0.94f,
                        ) + slideInVertically(
                            tween(if (reducedMotion) 80 else 210, easing = FastOutSlowInEasing),
                        ) { it / 14 },
                        exit = scaleOut(
                            tween(if (reducedMotion) 80 else 150),
                            targetScale = 0.96f,
                        ),
                    )
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.sheet)
                    .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(palette.cardRaised)
                            .border(1.dp, palette.border, CircleShape),
                    ) {
                        Canvas(modifier = Modifier.size(15.dp)) {
                            val stroke = 1.4.dp.toPx()
                            val r = (min(size.width, size.height) - stroke) / 2f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            drawCircle(color = palette.textPrimary, radius = r, center = Offset(cx, cy), style = Stroke(stroke))
                            drawCircle(color = palette.textPrimary, radius = stroke * 0.6f, center = Offset(cx, cy - r * 0.36f))
                            drawLine(
                                color = palette.textPrimary,
                                start = Offset(cx, cy - r * 0.04f),
                                end = Offset(cx, cy + r * 0.44f),
                                strokeWidth = stroke,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                    Text(
                        text = displayed.title,
                        color = palette.textPrimary,
                        fontFamily = SolenneTokens.DisplaySerif,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                Text(
                    text = displayed.body,
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 14.5.sp,
                    lineHeight = 21.5.sp,
                )

                Spacer(Modifier.height(2.dp))

                SolennePrimaryPillButton(
                    text = "Got it",
                    onClick = onDismiss,
                    reducedMotion = reducedMotion,
                    hapticsEnabled = hapticsEnabled,
                )
            }
        }
    }
}

@Composable
private fun SolenneSettingsDetailScreen(
    page: HomeSettingsPage,
    ui: SolenneUiState,
    settings: SolenneSettings,
    currentTrack: TrackInfo?,
    reducedMotion: Boolean = false,
    onImportLocalLyrics: (String, String) -> LyricsResult?,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
    onSelectFace: (String) -> Unit = {},
    onDeleteFace: (String) -> Unit = {},
    onRestoreStarterFaces: () -> Unit = {},
    onBack: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var activeInfo by remember { mutableStateOf<SettingInfoData?>(null) }
    var showFullFacesGallery by remember { mutableStateOf(false) }
    BackHandler(enabled = showFullFacesGallery) { showFullFacesGallery = false }

    // Smooth left-edge swipe-right-to-go-back gesture
    var edgeDragPx by remember { mutableFloatStateOf(0f) }
    val animatedDragPx by animateFloatAsState(
        targetValue = edgeDragPx,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.88f),
        label = "detail_edge_drag",
    )
    val edgeThresholdPx = with(density) { 44.dp.toPx() }
    val dismissThresholdPx = with(density) { 88.dp.toPx() }

    CompositionLocalProvider(
        LocalShowSettingInfo provides { title, body -> activeInfo = SettingInfoData(title, body) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = animatedDragPx.coerceAtLeast(0f) }
                .background(palette.bg)
                .pointerInput(page) {
                    var startedFromLeftEdge = false
                    var totalDx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            startedFromLeftEdge = offset.x <= edgeThresholdPx
                            totalDx = 0f
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            if (startedFromLeftEdge && (dragAmount > 0f || totalDx > 0f)) {
                                totalDx = (totalDx + dragAmount).coerceAtLeast(0f)
                                edgeDragPx = (totalDx * 0.55f).coerceAtMost(180f)
                                change.consume()
                            }
                        },
                        onDragEnd = {
                            if (startedFromLeftEdge && totalDx >= dismissThresholdPx) {
                                if (settings.hapticsEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                edgeDragPx = 0f
                                onBack()
                            } else {
                                edgeDragPx = 0f
                            }
                            startedFromLeftEdge = false
                            totalDx = 0f
                        },
                        onDragCancel = {
                            edgeDragPx = 0f
                            startedFromLeftEdge = false
                            totalDx = 0f
                        },
                    )
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolenneBackChevronButton(onClick = {
                        if (settings.hapticsEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onBack()
                    })
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = page.title,
                        color = palette.textPrimary,
                        fontFamily = SolenneTokens.DisplaySerif,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.hairline),
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (page) {
                        HomeSettingsPage.LOOK -> LookAndLayoutsTab(
                            settings = settings,
                            onPreview = onPreview,
                            onCommit = onCommit,
                        )
                        HomeSettingsPage.THEMES -> ThemesSettingsTab(
                            settings = settings,
                            onCommit = onCommit,
                        )
                        HomeSettingsPage.LYRICS -> LyricsCustomizationTab(
                            settings = settings,
                            currentTrack = currentTrack,
                            onImportLocalLyrics = onImportLocalLyrics,
                            onPreview = onPreview,
                            onCommit = onCommit,
                        )
                        HomeSettingsPage.STANDBY -> StandByAndPcTab(
                            ui = ui,
                            settings = settings,
                            onPreview = onPreview,
                            onCommit = onCommit,
                            onSelectFace = onSelectFace,
                            onOpenFullFacesGallery = { showFullFacesGallery = true },
                            onRestoreStarterFaces = onRestoreStarterFaces,
                        )
                        HomeSettingsPage.SCREENS -> ScreensSettingsTab(
                            settings = settings,
                            onCommit = onCommit,
                        )
                        HomeSettingsPage.CONNECTION -> ConnectionSettingsTab(
                            ui = ui,
                            settings = settings,
                            onCommit = onCommit,
                        )
                        HomeSettingsPage.CONTROLS -> ControlsAndGesturesTab(
                            settings = settings,
                            onCommit = onCommit,
                        )
                        HomeSettingsPage.UPDATES -> UpdatesSettingsTab(
                            hapticsEnabled = settings.hapticsEnabled,
                        )
                        HomeSettingsPage.ABOUT -> AboutAndSupportTab(
                            ui = ui,
                            settings = settings,
                            onCommit = onCommit,
                            onRestoreStarterFaces = onRestoreStarterFaces,
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }

            // Full-screen Clock Faces Gallery overlay (expanded from ">" in Faces & StandBy)
            AnimatedVisibility(
                visible = showFullFacesGallery,
                enter = if (reducedMotion) fadeIn(tween(120)) else fadeIn(tween(220)) + slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 5 },
                exit = if (reducedMotion) fadeOut(tween(100)) else fadeOut(tween(180)) + slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 5 },
            ) {
                SolenneFullFacesGalleryScreen(
                    faces = ui.facesDeck,
                    selectedFaceId = ui.selectedFaceId,
                    hapticsEnabled = settings.hapticsEnabled,
                    homeThemeMode = settings.homeThemeMode,
                    onSelectFace = onSelectFace,
                    onDeleteFace = onDeleteFace,
                    onRestoreStarterFaces = onRestoreStarterFaces,
                    onClose = { showFullFacesGallery = false },
                )
            }

            // Clean Claude-styled ⓘ info popup modal
            SolenneSettingInfoPopup(
                info = activeInfo,
                reducedMotion = reducedMotion,
                hapticsEnabled = settings.hapticsEnabled,
                onDismiss = { activeInfo = null },
            )
        }
    }
}

@Composable
private fun ThemesSettingsTab(
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val options = listOf(
        Triple("dark", "Dark", "Warm neutral charcoal tuned for low glare"),
        Triple("light", "Light", "Warm creamy white for bright rooms"),
        Triple("system", "Match device", "Follow your Android system theme automatically"),
    )

    SettingsSectionHeader("Appearance")
    SettingsGroupCard {
        options.forEachIndexed { idx, (key, title, subtitle) ->
            val selected = settings.homeThemeMode == key
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val dotScale by animateFloatAsState(
                targetValue = if (selected) 1f else 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.90f),
                label = "theme_radio_$key",
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 60.dp)
                        .background(if (pressed) palette.rowPressed else Color.Transparent)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.RadioButton,
                        ) {
                            if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCommit(settings.copy(homeThemeMode = key))
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThemeWireframePreviewSvg(
                        mode = key,
                        borderColor = if (selected) palette.textPrimary else palette.border,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = title,
                            color = palette.textPrimary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 15.5.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        )
                        Text(
                            text = subtitle,
                            color = palette.textSecondary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (selected) 2.dp else 1.5.dp,
                                color = if (selected) palette.textPrimary else palette.outline,
                                shape = CircleShape,
                            ),
                    ) {
                        if (dotScale > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .graphicsLayer {
                                        scaleX = dotScale
                                        scaleY = dotScale
                                    }
                                    .clip(CircleShape)
                                    .background(palette.textPrimary),
                            )
                        }
                    }
                }
                if (idx < options.lastIndex) {
                    SettingsHairline()
                }
            }
        }
    }

    Text(
        text = "Applies to Home and Settings. Dock Mode stays tuned for desk displays.",
        color = palette.textMuted,
        fontFamily = SolenneTokens.Font,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun ConnectionSettingsTab(
    ui: SolenneUiState,
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var copiedDiag by remember { mutableStateOf(false) }

    val statusText = when {
        ui.isConnected -> "Connected"
        ui.isConnecting -> "Connecting"
        ui.isPaired -> "Offline"
        else -> "Not paired"
    }
    val isWiredActive = ui.connectionTransport == "Wired" || ui.connectedHost == "127.0.0.1"
    val hostText = if (isWiredActive) "USB Cable" else ui.connectedHost.ifBlank { ui.discoveredHost }.ifBlank { "—" }
    val protocolText = if (isWiredActive) "USB Cable (Wired)" else "Wi-Fi (Wireless)"
    val clockSyncText = if (ui.isConnected) "${if (ui.clockOffsetMs >= 0) "+" else ""}${ui.clockOffsetMs}ms" else "—"

    SettingsSectionHeader("Connection mode")
    SettingsGroupCard {
        SegmentedSettingRow(
            title = "Mode",
            subtitle = when (settings.connectionMode) {
                "wired" -> "USB cable only — no Wi-Fi needed"
                "wireless" -> "Local Wi-Fi network only"
                else -> "Uses USB cable when plugged in, or Wi-Fi automatically"
            },
            options = listOf("auto" to "Auto", "wireless" to "Wireless", "wired" to "Wired"),
            selected = settings.connectionMode,
            info = "Auto picks USB cable whenever your phone is plugged into your PC with Solenne running, and switches to Wi-Fi automatically when unplugged.",
            onSelect = { m -> onCommit(settings.copy(connectionMode = m)) },
        )
        if (settings.connectionMode == "wired" && !isWiredActive) {
            SettingsHairline()
            SettingsActionRow(
                title = "Quick wired setup",
                subtitle = "1. Plug in USB cable  2. Turn on USB Debugging  3. Tap Allow on your phone",
                actionLabel = "Dev Options",
                info = "Opens Android Developer Options so you can turn on USB Debugging once. After that, the Solenne PC app handles the wired connection automatically.",
                onClick = {
                    if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val openedDev = runCatching {
                        context.startActivity(
                            android.content.Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }.isSuccess
                    if (!openedDev) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).apply {
                                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        }
                    }
                },
            )
        }
    }

    SettingsSectionHeader("Status & diagnostics")
    SettingsGroupCard {
        AboutRow("PC status", statusText)
        SettingsHairline()
        AboutRow("Host", hostText)
        SettingsHairline()
        AboutRow("Protocol", protocolText)
        SettingsHairline()
        AboutRow("Clock sync", clockSyncText)
        SettingsHairline()
        SettingsActionRow(
            title = "Copy Connection Info",
            subtitle = "Copies host, mode, status & clock sync",
            actionLabel = if (copiedDiag) "Copied" else "Copy",
            info = "Copies a plain-text connection snapshot (PC status, host, connection mode, clock offset, and app version) to your clipboard.",
            onClick = {
                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val appVersionDiag = runCatching {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0.0"
                val summary = buildString {
                    appendLine("Solenne Diagnostics")
                    appendLine("App Version: $appVersionDiag")
                    appendLine("Status: $statusText")
                    appendLine("Host: $hostText")
                    appendLine("Mode: ${settings.connectionMode} | Protocol: $protocolText")
                    appendLine("Clock Sync: $clockSyncText")
                    appendLine("Layout: ${settings.layoutMode} | Default Screen: ${settings.defaultDockScreen}")
                    append("Enabled Screens: ${settings.enabledPages}")
                }
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Solenne Diagnostics", summary))
                copiedDiag = true
                scope.launch {
                    delay(1800L)
                    copiedDiag = false
                }
            },
        )
    }
}

@Composable
private fun AboutAndSupportTab(
    ui: SolenneUiState,
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
    onRestoreStarterFaces: () -> Unit = {},
) {
    val palette = LocalHomePalette.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var confirmingReset by remember { mutableStateOf(false) }
    var justReset by remember { mutableStateOf(false) }

    val statusText = when {
        ui.isConnected -> "Connected"
        ui.isConnecting -> "Connecting"
        ui.isPaired -> "Offline"
        else -> "Not paired"
    }
    val hostText = ui.connectedHost.ifBlank { ui.discoveredHost }.ifBlank { "—" }
    val clockSyncText = if (ui.isConnected) "${if (ui.clockOffsetMs >= 0) "+" else ""}${ui.clockOffsetMs}ms" else "—"

    SettingsSectionHeader("Feedback & support")
    SettingsGroupCard {
        var launchingFeedback by remember { mutableStateOf(false) }
        val appVersion = remember(context) {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0.0"
        }
        SettingsActionRow(
            title = "Suggest a Feature",
            subtitle = "Share ideas or improvements directly by email",
            actionLabel = "Email",
            info = "Opens your email app addressed to support.solennedeck@gmail.com with \"Solenne\" in the subject line so your suggestion is easy to spot.",
            onClick = {
                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val subject = android.net.Uri.encode("Solenne — Feature Suggestion")
                val body = android.net.Uri.encode(
                    "Hi Solenne Team,\n\nFeature idea:\n\nWhy it would help:\n\n— Sent from Solenne Android (v$appVersion)",
                )
                val mailUri = android.net.Uri.parse("mailto:support.solennedeck@gmail.com?subject=$subject&body=$body")
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_SENDTO, mailUri).apply {
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                }
            },
        )
        SettingsHairline()
        SettingsActionRow(
            title = "Report a Bug / Error",
            subtitle = "Includes device diagnostics & recent app logs",
            actionLabel = if (launchingFeedback) "Preparing…" else "Report",
            enabled = !launchingFeedback,
            info = "Gathers your connection status, device info, recent error state, and recent app logs, then opens your email app to support.solennedeck@gmail.com with \"Solenne\" in the subject.",
            onClick = {
                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                launchingFeedback = true
                scope.launch {
                    val logs = withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val pid = android.os.Process.myPid()
                            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "60", "--pid=$pid"))
                            val txt = proc.inputStream.bufferedReader().use { it.readText() }
                            proc.destroy()
                            txt.takeLast(2400).ifBlank { "(No recent logcat entries)" }
                        }.getOrDefault("(Log capture unavailable)")
                    }
                    val bodyText = buildString {
                        appendLine("Describe what happened:")
                        appendLine()
                        appendLine()
                        appendLine("--- Solenne Diagnostics ---")
                        appendLine("App Version: $appVersion")
                        appendLine("Android: ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
                        appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                        appendLine("PC Status: $statusText")
                        appendLine("Host: $hostText | Clock Sync: $clockSyncText")
                        appendLine("Layout: ${settings.layoutMode} | Default Screen: ${settings.defaultDockScreen}")
                        appendLine("Auto-Start: charge=${settings.autoStartOnCharge}, pc=${settings.autoStartOnPcConnect}")
                        appendLine("Keep Screen On: ${settings.keepScreenOnMode} | Smart Dim: ${settings.dockModeEnabled} (${settings.dockIdleTimeoutSec}s)")
                        if (!ui.errorText.isNullOrBlank()) {
                            appendLine("Last Error: ${ui.errorText}")
                        }
                        appendLine()
                        appendLine("--- Recent App Logs ---")
                        append(logs)
                    }
                    val subject = android.net.Uri.encode("Solenne — Bug Report & Logs")
                    val body = android.net.Uri.encode(bodyText)
                    val mailUri = android.net.Uri.parse("mailto:support.solennedeck@gmail.com?subject=$subject&body=$body")
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_SENDTO, mailUri).apply {
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                    launchingFeedback = false
                }
            },
        )
    }

    SettingsSectionHeader("App")
    SettingsGroupCard {
        AboutRow("Application", "Solenne")
        SettingsHairline()
        AboutRow("Companion", "Windows PC")
        SettingsHairline()
        AboutRow("Build", "1.0")
    }

    SettingsSectionHeader("Reset")
    SettingsGroupCard {
        SettingsActionRow(
            title = if (justReset) "Settings reset" else "Reset All Settings",
            subtitle = "Restore default preferences without unpairing your PC",
            actionLabel = when {
                justReset -> "Done"
                confirmingReset -> "Cancel"
                else -> "Reset"
            },
            destructive = !justReset && !confirmingReset,
            info = "Restores every Solenne display, lyrics, dock, and gesture setting to its clean default. Your Windows PC pairing and theme choice stay untouched.",
            onClick = {
                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (!justReset) {
                    confirmingReset = !confirmingReset
                }
            },
        )
        AnimatedVisibility(
            visible = confirmingReset,
            enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Restore all preferences to defaults?",
                        color = palette.textSecondary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    SolenneOutlinedPillButton(
                        text = "Confirm",
                        borderColor = palette.destructive,
                        textColor = palette.destructive,
                        onClick = {
                            if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCommit(
                                SolenneSettings(
                                    homeThemeMode = settings.homeThemeMode,
                                    onboardingCompleted = settings.onboardingCompleted,
                                ),
                            )
                            onRestoreStarterFaces()
                            confirmingReset = false
                            justReset = true
                            scope.launch {
                                delay(2000L)
                                justReset = false
                            }
                        },
                    )
                }
            }
        }
    }

    Text(
        text = "Solenne pairs with the Windows PC companion over your local Wi-Fi for instant playback, synced lyrics, and desk clock faces.",
        color = palette.textMuted,
        fontFamily = SolenneTokens.Font,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun AboutRow(label: String, value: String) {
    val palette = LocalHomePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = palette.textSecondary,
            fontFamily = SolenneTokens.Font,
            fontSize = 14.5.sp,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            color = palette.textPrimary,
            style = SolenneTokens.TabularStyle,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/**
 * PART 2: Compact Landscape Quick Settings Sheet inside Dock Mode.
 * Stays in Landscape (zero screen rotation on a desk stand!) with high-frequency toggles + Exit Dock Mode.
 */
@Composable
fun DockQuickSettingsOverlay(
    ui: SolenneUiState,
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
    onExitDockMode: () -> Unit,
    onClose: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val palette = rememberHomePalette(settings.homeThemeMode)

    val typoAnimName = when (settings.cinemaAnimMode) {
        "collage" -> "Collage"
        "flight" -> "Flight"
        "studio" -> "Studio"
        "cutout" -> "Cutout"
        else -> "Editorial"
    }
    val keepOnLabel = when (settings.keepScreenOnMode) {
        "always" -> "Always"
        "charging" -> "Charging"
        else -> "Off"
    }
    val romanizedLabel = when (settings.lyricsRomanizedMode) {
        "below" -> "Below"
        "replace" -> "Replace"
        else -> "Off"
    }

    CompositionLocalProvider(LocalHomePalette provides palette) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (palette.isDark) 0.68f else 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                )
                .padding(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.sheet)
                    .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Quick Settings",
                        color = palette.textPrimary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (ui.isConnected) palette.statusGreen else palette.textMuted),
                        )
                        Text(
                            text = if (ui.isConnected) "PC Connected" else "Offline",
                            color = palette.textSecondary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                // 2x3 compact grid of essential Dock-mode controls
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QuickSettingTile(
                            title = "Typography",
                            subtitle = typoAnimName,
                            active = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val order = listOf("editorial", "collage", "flight", "studio", "cutout")
                                val idx = order.indexOf(settings.cinemaAnimMode).let { if (it < 0) 0 else it }
                                val next = order[(idx + 1) % order.size]
                                onCommit(settings.copy(cinemaAnimMode = next))
                            },
                        )
                        QuickSettingTile(
                            title = "Keep Awake",
                            subtitle = keepOnLabel,
                            active = settings.keepScreenOnMode != "off",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val next = when (settings.keepScreenOnMode) {
                                    "always" -> "charging"
                                    "charging" -> "off"
                                    else -> "always"
                                }
                                onCommit(settings.copy(keepScreenOnMode = next))
                            },
                        )
                        QuickSettingTile(
                            title = "Smart Dim",
                            subtitle = if (settings.dockModeEnabled) "Lock & idle" else "Off",
                            active = settings.dockModeEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCommit(settings.copy(dockModeEnabled = !settings.dockModeEnabled))
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QuickSettingTile(
                            title = "Poster Mode",
                            subtitle = if (settings.posterModeEnabled) "Tap to hide" else "Off",
                            active = settings.posterModeEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCommit(settings.copy(posterModeEnabled = !settings.posterModeEnabled))
                            },
                        )
                        QuickSettingTile(
                            title = "Lyrics Color",
                            subtitle = if (settings.lyricsColorMode == "static") "White" else "Dynamic",
                            active = settings.lyricsColorMode != "static",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val next = if (settings.lyricsColorMode == "static") "dynamic" else "static"
                                onCommit(settings.copy(lyricsColorMode = next, lyricsSingleColorHex = 0xFFFFFFFFL))
                            },
                        )
                        QuickSettingTile(
                            title = "Romanized",
                            subtitle = romanizedLabel,
                            active = settings.lyricsRomanizedMode != "off",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val next = when (settings.lyricsRomanizedMode) {
                                    "off" -> "below"
                                    "below" -> "replace"
                                    else -> "off"
                                }
                                onCommit(settings.copy(lyricsRomanizedMode = next))
                            },
                        )
                    }
                }

                // Footer actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PressScaleButton(
                        onClick = {
                            if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExitDockMode()
                        },
                        modifier = Modifier
                            .weight(1.25f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.card)
                            .border(1.dp, palette.border, RoundedCornerShape(14.dp)),
                    ) {
                        Text(
                            text = "Exit Dock · Full Settings",
                            color = palette.textPrimary,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    PressScaleButton(
                        onClick = {
                            if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClose()
                        },
                        modifier = Modifier
                            .weight(0.75f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.primaryCtaBg),
                    ) {
                        Text(
                            text = "Done",
                            color = palette.primaryCtaText,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSettingTile(
    title: String,
    subtitle: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val bg by animateColorAsState(
        targetValue = if (active) palette.cardRaised else palette.card,
        animationSpec = tween(180),
        label = "qtBg",
    )
    val border by animateColorAsState(
        targetValue = if (active) palette.outline else palette.border,
        animationSpec = tween(180),
        label = "qtBorder",
    )
    val dot by animateColorAsState(
        targetValue = if (active) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
        animationSpec = tween(180),
        label = "qtDot",
    )

    PressScaleButton(
        onClick = onClick,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val titleColor by animateColorAsState(
                    targetValue = if (active) palette.textPrimary else palette.textSecondary,
                    animationSpec = tween(180),
                    label = "qtTitleColor",
                )
                Text(
                    text = title,
                    color = titleColor,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dot),
                )
            }
            AnimatedContent(
                targetState = subtitle,
                transitionSpec = {
                    (fadeIn(tween(160)) + slideInVertically(tween(160)) { it / 3 })
                        .togetherWith(fadeOut(tween(110)))
                },
                label = "qtSubtitle",
            ) { sub ->
                Text(
                    text = sub,
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LookAndLayoutsTab(
    settings: SolenneSettings,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("Player layout")
    SettingsGroupCard {
        LayoutGridPicker(
            selected = settings.layoutMode,
            onSelect = { mode -> onCommit(settings.copy(layoutMode = mode)) },
        )
        if (settings.layoutMode == 1) {
            SettingsHairline()
            SettingsToggleItem(
                title = "Dock Clock",
                subtitle = "Show a compact clock above controls in Dock layout",
                checked = settings.dockShowClock,
                info = "Displays a subtle live clock header above the music controls when using Layout 1 (Dock), turning your desk player into a glanceable timepiece.",
            ) { v ->
                onCommit(settings.copy(dockShowClock = v))
            }
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Open Music on Startup",
            subtitle = "Open Music at dock launch if audio is already playing",
            checked = settings.autoSwitchToMusicOnPlay,
            info = "When enabled, launching Dock Mode while music is already playing opens straight to the Music screen instead of your default dock screen.",
        ) { v ->
            onCommit(settings.copy(autoSwitchToMusicOnPlay = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Auto-Enter Music on Play",
            subtitle = "Fade from Clock Faces to Music when playback starts",
            checked = settings.autoEnterMusicOnPlay,
            info = "When you’re on Clock Faces in Dock Mode and start playing music, Solenne smoothly fades to black with an Entering Music Mode loader and opens the Music screen. Swiping back to Clock manually pauses auto-enter until playback stops.",
        ) { v ->
            onCommit(settings.copy(autoEnterMusicOnPlay = v))
        }
    }

    SettingsSectionHeader("Artwork")
    SettingsGroupCard {
        CoverStyleVisualPicker(
            selected = settings.coverStyle,
            onSelect = { style -> onCommit(settings.copy(coverStyle = style)) },
        )
        SettingsHairline()
        SettingsSliderItem(
            label = "Art Size",
            valueLabel = "${(settings.artSizeScale * 100).toInt()}%",
            fraction = ((settings.artSizeScale - 0.72f) / (1.28f - 0.72f)).coerceIn(0f, 1f),
            info = "Scales the album cover larger or smaller relative to the player screen.",
            onChange = { f -> onPreview(settings.copy(artSizeScale = (0.72f + f * (1.28f - 0.72f)).coerceIn(0.72f, 1.28f))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SettingsSliderItem(
            label = "Corner Radius",
            valueLabel = "${settings.artCornerDp}dp",
            fraction = (settings.artCornerDp / 36f).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(artCornerDp = (f * 36f).toInt().coerceIn(0, 36))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Animated Covers",
            subtitle = "Play looping motion artwork when available",
            checked = settings.animatedArtEnabled,
            info = "Automatically fetches and loops animated motion covers (like Apple Music animated artwork) when a matching track is playing.",
        ) { v ->
            onCommit(settings.copy(animatedArtEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "High-Res Art",
            subtitle = "Fetch full-resolution album artwork",
            checked = settings.highResArtEnabled,
            info = "Requests higher-resolution cover art from online metadata sources instead of the smaller Windows media thumbnail.",
        ) { v ->
            onCommit(settings.copy(highResArtEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Online Lyrics",
            subtitle = "Send track details to lyrics services",
            checked = settings.onlineLyricsEnabled,
            info = "When off, Solenne does not query online lyrics providers. Applies from the next track.",
        ) { v ->
            onCommit(settings.copy(onlineLyricsEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Music Video Lookup",
            subtitle = "Search YouTube for official videos",
            checked = settings.mvLookupEnabled,
            info = "When off, Solenne does not search for new music videos. Applies from the next track.",
        ) { v ->
            onCommit(settings.copy(mvLookupEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "SponsorBlock",
            subtitle = "Skip non-music parts of videos",
            checked = settings.sponsorBlockEnabled,
            info = "When off, Solenne does not contact SponsorBlock. Applies from the next track.",
        ) { v ->
            onCommit(settings.copy(sponsorBlockEnabled = v))
        }
    }

    SettingsSectionHeader("Backdrop & display")
    SettingsGroupCard {
        SettingsSliderItem(
            label = "Background Dim",
            valueLabel = "${(settings.bgDimAlpha * 100).toInt()}%",
            fraction = ((settings.bgDimAlpha - 0.35f) / (0.92f - 0.35f)).coerceIn(0f, 1f),
            info = "Adjusts how dark the scrim over the blurred album backdrop is. Higher values increase text and lyrics contrast.",
            onChange = { f -> onPreview(settings.copy(bgDimAlpha = (0.35f + f * (0.92f - 0.35f)).coerceIn(0.35f, 0.92f))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Accent Tint",
            subtitle = "Subtle glow tinted by the current album cover",
            checked = settings.dynamicAccentEnabled,
            info = "Extracts the dominant color from the current track’s artwork to tint highlights and ambient glow in Dock Mode.",
        ) { v ->
            onCommit(settings.copy(dynamicAccentEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Player Label",
            subtitle = "Show the active source app name (Spotify, Chrome…)",
            checked = settings.showSourceLabel,
            info = "Displays which Windows media app is currently providing audio playback.",
        ) { v ->
            onCommit(settings.copy(showSourceLabel = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Show Remaining Time",
            subtitle = "Display time left instead of total track duration",
            checked = settings.showRemainingTime,
            info = "Switches the right-hand timestamp on the playback bar to count down remaining track time (for example, -1:42).",
        ) { v ->
            onCommit(settings.copy(showRemainingTime = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Live Waveform",
            subtitle = "Animated playback bars while music is playing",
            checked = settings.audioVisualizerEnabled,
            info = "Shows subtle reactive equalizer bars alongside the track while audio is playing.",
        ) { v ->
            onCommit(settings.copy(audioVisualizerEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Lite Visuals",
            subtitle = "Reduce shader load for cooler, lighter battery use",
            checked = settings.liteVisualsEnabled,
            info = "Simplifies heavy blur and animated backdrop shaders in Dock Mode—helpful on older phones or when running unplugged.",
        ) { v ->
            onCommit(settings.copy(liteVisualsEnabled = v))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsCustomizationTab(
    settings: SolenneSettings,
    currentTrack: TrackInfo?,
    onImportLocalLyrics: (String, String) -> LyricsResult?,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
) {
    val palette = LocalHomePalette.current

    SettingsSectionHeader("Typography & layout")
    SettingsGroupCard {
        SettingsSliderItem(
            label = "Lyrics Text Size",
            valueLabel = "${settings.lyricsSizeSp}sp",
            fraction = ((settings.lyricsSizeSp - 14f) / (36f - 14f)).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(lyricsSizeSp = (14 + f * 22f).toInt().coerceIn(14, 36))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        SettingsSliderItem(
            label = "Line Spacing",
            valueLabel = "${settings.lyricsSpacingDp}dp",
            fraction = ((settings.lyricsSpacingDp - 8f) / (32f - 8f)).coerceIn(0f, 1f),
            onChange = { f -> onPreview(settings.copy(lyricsSpacingDp = (8 + f * 24f).toInt().coerceIn(8, 32))) },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        LyricsAlignmentVisualPicker(
            selected = settings.lyricsAlignment,
            onSelect = { a -> onCommit(settings.copy(lyricsAlignment = a)) },
        )
        SettingsHairline()
        SegmentedSettingRow(
            title = "Lyrics Color",
            subtitle = "Match current album artwork or keep clean white",
            options = listOf("dynamic" to "Dynamic", "static" to "White"),
            selected = if (settings.lyricsColorMode == "static") "static" else "dynamic",
            info = "Dynamic adapts kinetic lyric highlights to the current album cover’s palette; White keeps lyrics crisp monochrome white across every track.",
            onSelect = { m ->
                onCommit(
                    settings.copy(
                        lyricsColorMode = m,
                        lyricsSingleColorHex = 0xFFFFFFFFL,
                    ),
                )
            },
        )
        SettingsHairline()
        SegmentedSettingRow(
            title = "Romanized Lyrics",
            subtitle = "Transliteration for Hindi, Japanese, Korean & more",
            options = listOf("off" to "Off", "below" to "Below", "replace" to "Replace"),
            selected = settings.lyricsRomanizedMode,
            info = "Converts non-Latin scripts (Devanagari, Japanese, Korean, Cyrillic, etc.) into readable Latin characters—either shown underneath the original line or replacing it.",
            onSelect = { m -> onCommit(settings.copy(lyricsRomanizedMode = m)) },
        )
        SettingsHairline()
        val fontCtx = LocalContext.current
        val fontImportScope = rememberCoroutineScope()
        if (settings.layoutMode !in listOf(4, 5)) {
            var stdFontStatus by remember { mutableStateOf<String?>(null) }
            val stdFontVer = SolenneStandardCustomFontManager.versionState.intValue
            val stdImportedFamily = remember(stdFontVer) {
                SolenneStandardCustomFontManager.getCustomFontFamily(fontCtx)
            }
            val stdFontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    stdFontStatus = "Importing…"
                    fontImportScope.launch {
                        val importedName = withContext(Dispatchers.IO) {
                            SolenneStandardCustomFontManager.importFontFromUri(fontCtx, uri)
                        }
                        if (importedName != null) {
                            onCommit(settings.copy(standardLyricsFont = "custom", standardLyricsCustomFontName = importedName))
                            stdFontStatus = "Loaded $importedName"
                        } else {
                            stdFontStatus = "Invalid .ttf / .otf file"
                        }
                    }
                }
            }
            SegmentedSettingRow(
                title = "Font",
                subtitle = "Typeface for Dock, Split & Pure Lyrics",
                options = listOf(
                    "sf_pro" to "SF Pro",
                    "google_sans" to "Google Sans",
                    "inter" to "Inter",
                    "custom" to "Custom",
                ),
                selected = settings.standardLyricsFont,
                onSelect = { f -> onCommit(settings.copy(standardLyricsFont = f)) },
            )
            SettingsHairline()
            val weightLabel = when (settings.standardLyricsWeight) {
                500 -> "Medium (500)"
                600 -> "SemiBold (600)"
                700 -> "Bold (700)"
                800 -> "Heavy (800)"
                else -> "Black (900)"
            }
            SettingsSliderItem(
                label = "Font Weight",
                valueLabel = weightLabel,
                fraction = ((settings.standardLyricsWeight - 500f) / 400f).coerceIn(0f, 1f),
                onChange = { f ->
                    val stepped = (500 + kotlin.math.round(f * 4f).toInt() * 100).coerceIn(500, 900)
                    onPreview(settings.copy(standardLyricsWeight = stepped))
                },
                onFinish = { onCommit(settings) },
            )
            AnimatedVisibility(
                visible = settings.standardLyricsFont == "custom",
                enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                Column {
                    SettingsHairline()
                    SettingsActionRow(
                        title = if (settings.standardLyricsCustomFontName.isNotBlank() && stdImportedFamily != null) {
                            settings.standardLyricsCustomFontName
                        } else {
                            "Custom Font File"
                        },
                        subtitle = stdFontStatus ?: "Import any .ttf or .otf font from your device",
                        actionLabel = if (stdImportedFamily != null) "Replace" else "Import",
                        titleFontFamily = stdImportedFamily ?: SolenneTokens.Font,
                        onClick = {
                            stdFontPicker.launch(
                                arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype", "*/*")
                            )
                        },
                    )
                }
            }
        } else {
            var typoFontStatus by remember { mutableStateOf<String?>(null) }
            val typoFontVer = SolenneCustomFontManager.versionState.intValue
            val typoImportedFamily = remember(typoFontVer) {
                SolenneCustomFontManager.getCustomFontFamily(fontCtx)
            }
            val typoFontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    typoFontStatus = "Importing…"
                    fontImportScope.launch {
                        val importedName = withContext(Dispatchers.IO) {
                            SolenneCustomFontManager.importFontFromUri(fontCtx, uri)
                        }
                        if (importedName != null) {
                            onCommit(settings.copy(lyricsFontMode = "custom", lyricsCustomFontName = importedName))
                            typoFontStatus = "Loaded $importedName"
                        } else {
                            typoFontStatus = "Invalid .ttf / .otf file"
                        }
                    }
                }
            }
            SegmentedSettingRow(
                title = "Typography Font",
                subtitle = "Applies to Typography & MV layouts only",
                options = listOf("single" to "Single", "random" to "Random", "custom" to "Custom"),
                selected = settings.lyricsFontMode,
                info = "Choose one fixed display typeface, let Solenne randomize kinetic fonts per track, or import your own .ttf/.otf file.",
                onSelect = { m -> onCommit(settings.copy(lyricsFontMode = m)) },
            )
            AnimatedVisibility(
                visible = settings.lyricsFontMode == "single",
                enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val activeChipBg = if (palette.isDark) Color(0xFF424242) else Color(0xFFFFFDF9)
                    SOLENNE_KINETIC_FONTS.forEach { spec ->
                        val isSelected = settings.lyricsCustomFont == spec.id
                        val chipBg by animateColorAsState(
                            targetValue = if (isSelected) activeChipBg else palette.bg,
                            animationSpec = tween(180),
                            label = "kfont_bg",
                        )
                        val chipFg by animateColorAsState(
                            targetValue = if (isSelected) palette.textPrimary else palette.textSecondary,
                            animationSpec = tween(180),
                            label = "kfont_fg",
                        )
                        PressScaleButton(
                            onClick = { onCommit(settings.copy(lyricsCustomFont = spec.id)) },
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(chipBg)
                                .border(
                                    width = if (isSelected) 1.25.dp else 1.dp,
                                    color = if (isSelected) palette.textPrimary else palette.border,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = spec.label,
                                fontFamily = spec.family,
                                color = chipFg,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = settings.lyricsFontMode == "custom",
                enter = expandVertically(tween(220, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                Column {
                    SettingsHairline()
                    SettingsActionRow(
                        title = if (settings.lyricsCustomFontName.isNotBlank() && typoImportedFamily != null) {
                            settings.lyricsCustomFontName
                        } else {
                            "Custom Typography Font"
                        },
                        subtitle = typoFontStatus ?: "Import any .ttf or .otf file for Typography mode",
                        actionLabel = if (typoImportedFamily != null) "Replace" else "Import",
                        titleFontFamily = typoImportedFamily ?: SolenneTokens.Font,
                        onClick = {
                            typoFontPicker.launch(
                                arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype", "*/*")
                            )
                        },
                    )
                }
            }
        }
    }

    SettingsSectionHeader("Sync & animation")
    SettingsGroupCard {
        if (settings.layoutMode == 4 || settings.layoutMode == 5) {
            if (settings.layoutMode == 4) {
                SegmentedSettingRow(
                    title = "Typography Style",
                    subtitle = "Motion preset for kinetic lyrics",
                    options = listOf(
                        "editorial" to "Editorial",
                        "collage" to "Collage",
                        "flight" to "Flight",
                        "studio" to "Studio",
                        "cutout" to "Cutout",
                    ),
                    selected = if (settings.cinemaAnimMode in listOf("editorial", "collage", "flight", "studio", "cutout")) settings.cinemaAnimMode else "editorial",
                    info = "Controls how lines enter, arrange, and animate on screen in Typography layout.",
                    onSelect = { m -> onCommit(settings.copy(cinemaAnimMode = m)) },
                )
            } else {
                SegmentedSettingRow(
                    title = "MV Overlay",
                    subtitle = "Lyrics overlay on top of music videos",
                    options = listOf("flow" to "Flow", "off" to "Off"),
                    selected = if (settings.mvAnimMode in listOf("flow", "off")) settings.mvAnimMode else "flow",
                    info = "Choose Kinetic Flow to float synced lyrics over the music video, or Off for a clean video-only view.",
                    onSelect = { m -> onCommit(settings.copy(mvAnimMode = m)) },
                )
            }
            SettingsHairline()
            SettingsToggleItem(
                title = "Beat Jump",
                subtitle = "Pulse lyrics rhythmically on the beat",
                checked = settings.lyricsBeatJumpEnabled,
                info = "Adds a subtle rhythmic bounce synced to track energy during kinetic typography playback.",
            ) { v ->
                onCommit(settings.copy(lyricsBeatJumpEnabled = v))
            }
        } else {
            SettingsToggleItem(
                title = "Word Sync",
                subtitle = "Highlight each word as it is sung",
                checked = settings.lyricsWordSync,
                info = "Enables syllable/word-level progress highlighting on supported synced lyrics instead of highlighting an entire line at once.",
            ) { v ->
                onCommit(settings.copy(lyricsWordSync = v))
            }
            AnimatedVisibility(
                visible = settings.lyricsWordSync,
                enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
                exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
            ) {
                Column {
                    SettingsHairline()
                    SegmentedSettingRow(
                        title = "Word Animation",
                        subtitle = "Highlight transition style (Layouts 1–3)",
                        options = listOf(
                            "smooth" to "Smooth",
                            "karaoke" to "Karaoke",
                            "character" to "Char",
                            "sharp" to "Sharp",
                        ),
                        selected = settings.lyricsAnimMode,
                        onSelect = { m -> onCommit(settings.copy(lyricsAnimMode = m)) },
                    )
                }
            }
        }
        SettingsHairline()
        val syncCtx = LocalContext.current
        val trackOffsetVer = TrackLyricsOffsetStore.versionState.intValue
        val trackOverrideMs = remember(currentTrack?.title, currentTrack?.artist, trackOffsetVer) {
            TrackLyricsOffsetStore.getOverride(syncCtx, currentTrack)
        }
        if (currentTrack != null && currentTrack.title.isNotBlank()) {
            var localTrackMs by remember(currentTrack.title, currentTrack.artist, trackOverrideMs, settings.lyricsOffsetMs) {
                mutableIntStateOf(trackOverrideMs ?: settings.lyricsOffsetMs)
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = "This Track Offset",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal,
                            )
                            Text(
                                text = currentTrack.title,
                                color = palette.textSecondary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        SettingInfoButton(
                            title = "This Track Offset",
                            body = "Fine-tunes lyric timing only for the currently playing song. Positive values show lyrics earlier; negative values delay them.",
                        )
                    }
                    if (trackOverrideMs != null) {
                        PressScaleButton(
                            onClick = { TrackLyricsOffsetStore.clearOverride(syncCtx, currentTrack) },
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.cardRaised)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "Reset",
                                color = palette.textPrimary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                SettingsSliderItem(
                    label = if (trackOverrideMs != null) "Per-Track Sync" else "Per-Track Sync (Default)",
                    valueLabel = "${if (localTrackMs >= 0) "+" else ""}${"%.2f".format(localTrackMs / 1000f)}s",
                    fraction = ((localTrackMs + 2000f) / 4000f).coerceIn(0f, 1f),
                    onChange = { f ->
                        val ms = (((f * 4000f) - 2000f) / 50f).toInt() * 50
                        localTrackMs = ms.coerceIn(-2000, 2000)
                    },
                    onFinish = {
                        TrackLyricsOffsetStore.setOverride(syncCtx, currentTrack, localTrackMs)
                    },
                )
            }
            SettingsHairline()
        }
        SettingsSliderItem(
            label = "Default Sync Offset",
            valueLabel = "${if (settings.lyricsOffsetMs >= 0) "+" else ""}${"%.1f".format(settings.lyricsOffsetMs / 1000f)}s",
            fraction = ((settings.lyricsOffsetMs + 2000f) / 4000f).coerceIn(0f, 1f),
            info = "Global timing shift applied to all tracks without a per-track override. Resets automatically to 0.0s on every app startup.",
            onChange = { f ->
                val ms = (((f * 4000f) - 2000f) / 100f).toInt() * 100
                onPreview(settings.copy(lyricsOffsetMs = ms.coerceIn(-2000, 2000)))
            },
            onFinish = { onCommit(settings) },
        )
        SettingsHairline()
        val offsetHaptics = LocalHapticFeedback.current
        SettingsActionRow(
            title = "Reset Sync Offset",
            subtitle = if (settings.lyricsOffsetMs == 0) {
                "At default (0.0s)"
            } else {
                "Currently ${if (settings.lyricsOffsetMs > 0) "+" else ""}${"%.1f".format(settings.lyricsOffsetMs / 1000f)}s — tap to restore 0.0s"
            },
            actionLabel = "Reset",
            enabled = settings.lyricsOffsetMs != 0,
            onClick = {
                if (settings.hapticsEnabled) offsetHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val resetSettings = settings.copy(lyricsOffsetMs = 0)
                onPreview(resetSettings)
                onCommit(resetSettings)
            },
        )
        SettingsHairline()
        val lrcImportScope = rememberCoroutineScope()
        var lrcImportStatus by remember(currentTrack?.id) { mutableStateOf<String?>(null) }
        val lrcFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && currentTrack != null) {
                lrcImportStatus = "Importing…"
                lrcImportScope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            var displayName = "lyrics.lrc"
                            syncCtx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (idx >= 0) displayName = c.getString(idx) ?: displayName
                                }
                            }
                            val raw = syncCtx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                ?: return@runCatching null
                            val parsed = onImportLocalLyrics(raw, displayName)
                            parsed?.let { displayName to it }
                        }.getOrNull()
                    }
                    lrcImportStatus = if (result != null) {
                        val (name, parsed) = result
                        val count = if (parsed.synced.isNotEmpty()) "${parsed.synced.size} synced lines" else "${parsed.plain.size} lines"
                        "Loaded $name ($count)"
                    } else {
                        "Could not parse .lrc / .ttml file"
                    }
                }
            }
        }
        val canImportLrc = currentTrack != null && currentTrack.title.isNotBlank()
        SettingsActionRow(
            title = "Import Local .lrc / .ttml",
            subtitle = lrcImportStatus ?: if (canImportLrc) {
                "Attach a lyrics file to \"${currentTrack!!.title}\""
            } else {
                "Play a track first to attach local lyrics"
            },
            actionLabel = "Import",
            enabled = canImportLrc,
            info = "Loads a local .lrc or Apple-style .ttml timestamped lyrics file from your phone and binds it directly to the currently playing track.",
            onClick = {
                if (canImportLrc) {
                    lrcFilePicker.launch(arrayOf("text/*", "application/xml", "application/ttml+xml", "application/octet-stream", "*/*"))
                }
            },
        )
    }

    SettingsSectionHeader("Reading focus")
    SettingsGroupCard {
        val focusStyle = when {
            settings.lyricsHidePlayed || settings.lyricsHideUnplayed -> "current"
            settings.lyricsFocusSpotlight -> "spotlight"
            else -> "full"
        }
        SegmentedSettingRow(
            title = "Focus Style",
            subtitle = "How surrounding lyric lines are emphasized",
            options = listOf("full" to "Full", "spotlight" to "Spotlight", "current" to "Current line"),
            selected = focusStyle,
            info = "Full keeps every line clearly visible; Spotlight dims and scales surrounding lines; Current line hides played and upcoming lines for minimal focus.",
            onSelect = { style ->
                val next = when (style) {
                    "full" -> settings.copy(
                        lyricsFocusSpotlight = false,
                        lyricsLineScale = false,
                        lyricsHidePlayed = false,
                        lyricsHideUnplayed = false,
                    )
                    "current" -> settings.copy(
                        lyricsFocusSpotlight = true,
                        lyricsLineScale = true,
                        lyricsHidePlayed = true,
                        lyricsHideUnplayed = true,
                    )
                    else -> settings.copy(
                        lyricsFocusSpotlight = true,
                        lyricsLineScale = true,
                        lyricsHidePlayed = false,
                        lyricsHideUnplayed = false,
                    )
                }
                onCommit(next)
            },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Blur Inactive",
            subtitle = "Soft depth blur on surrounding lines",
            checked = settings.lyricsBlurInactive,
            info = "Applies a gentle depth-of-field blur to non-active lines so your eye naturally locks onto the line being sung.",
        ) { v ->
            onCommit(settings.copy(lyricsBlurInactive = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Gap Dots",
            subtitle = "Pulsing dots during instrumental breaks",
            checked = settings.lyricsGapDots,
            info = "Shows three softly breathing dots during long instrumental sections so you can see when the next vocal line is about to begin.",
        ) { v ->
            onCommit(settings.copy(lyricsGapDots = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Tap to Seek",
            subtitle = "Jump playback to any lyric line on tap",
            checked = settings.lyricsTapToSeek,
        ) { v ->
            onCommit(settings.copy(lyricsTapToSeek = v))
        }
    }
}

@Composable
private fun ControlsAndGesturesTab(
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
) {
    SettingsSectionHeader("Playback")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Shuffle & Repeat",
            subtitle = "Show shuffle and repeat buttons on the player",
            checked = settings.showShuffleRepeat,
        ) { v ->
            onCommit(settings.copy(showShuffleRepeat = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Mute Auto-Pause",
            subtitle = "Pause playback automatically when muted",
            checked = settings.pauseWhenMutedEnabled,
            info = "When you mute your PC from Solenne, playback pauses automatically so you don’t lose your spot in a song or podcast.",
        ) { v ->
            onCommit(settings.copy(pauseWhenMutedEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Volume Fade",
            subtitle = "Smooth ramp on play, pause, and mute",
            checked = settings.softVolumeFadeEnabled,
            info = "Ramps PC volume gently down and back up instead of cutting audio abruptly when pausing or muting.",
        ) { v ->
            onCommit(settings.copy(softVolumeFadeEnabled = v))
        }
    }

    SettingsSectionHeader("Touch gestures")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Cover Gestures",
            subtitle = "Swipe album art to skip, tap to play or pause",
            checked = settings.artworkGesturesEnabled,
            info = "Swipe left or right across the album cover to change tracks, and tap it to toggle play/pause without reaching for buttons.",
        ) { v ->
            onCommit(settings.copy(artworkGesturesEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Edge Volume",
            subtitle = "Slide vertically on the right edge for PC volume",
            checked = settings.edgeVolumeGestureEnabled,
            info = "Drag up or down along the right edge of the Music screen in Dock Mode to adjust Windows PC volume smoothly.",
        ) { v ->
            onCommit(settings.copy(edgeVolumeGestureEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Edge Brightness",
            subtitle = "Slide vertically on the left edge for brightness",
            checked = settings.edgeBrightnessGestureEnabled,
            info = "Drag up or down along the left edge of the Music screen to dim or brighten your phone display on the fly.",
        ) { v ->
            onCommit(settings.copy(edgeBrightnessGestureEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Double-Tap Seek",
            subtitle = "Double-tap left or right side to skip",
            checked = settings.doubleTapSeekEnabled,
        ) { v ->
            onCommit(settings.copy(doubleTapSeekEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.doubleTapSeekEnabled,
            enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Seek Step",
                    subtitle = "Seconds skipped per double-tap",
                    options = listOf(5 to "5s", 10 to "10s", 15 to "15s", 30 to "30s"),
                    selected = settings.doubleTapSeekSec,
                    onSelect = { sec -> onCommit(settings.copy(doubleTapSeekSec = sec)) },
                )
            }
        }
    }

    SettingsSectionHeader("Poster mode")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Clean Poster Mode",
            subtitle = "Tap background to hide controls for a framed view",
            checked = settings.posterModeEnabled,
            info = "Hides playback buttons and bars when you tap empty background space, leaving only pure artwork and lyrics on your desk.",
        ) { v ->
            onCommit(settings.copy(posterModeEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.posterModeEnabled,
            enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Auto Poster Mode",
                    subtitle = "Hide player controls automatically after idle",
                    options = listOf(0 to "Off", 10 to "10s", 20 to "20s", 45 to "45s"),
                    selected = settings.autoPosterDelaySec,
                    info = "Automatically transitions into Clean Poster Mode if you haven’t touched the Music screen for the selected duration.",
                    onSelect = { sec -> onCommit(settings.copy(autoPosterDelaySec = sec)) },
                )
            }
        }
    }

    SettingsSectionHeader("Device")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Haptic Feedback",
            subtitle = "Crisp tactile clicks on controls and gestures",
            checked = settings.hapticsEnabled,
        ) { v ->
            onCommit(settings.copy(hapticsEnabled = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Hardware Volume Keys",
            subtitle = "Use phone volume rockers to control PC volume",
            checked = settings.hwVolumeKeysEnabled,
            info = "Redirects your phone’s physical volume buttons to adjust your connected Windows PC volume while Solenne is open.",
        ) { v ->
            onCommit(settings.copy(hwVolumeKeysEnabled = v))
        }
    }
}

@Composable
private fun StandByAndPcTab(
    ui: SolenneUiState,
    settings: SolenneSettings,
    onPreview: (SolenneSettings) -> Unit,
    onCommit: (SolenneSettings) -> Unit,
    onSelectFace: (String) -> Unit = {},
    onOpenFullFacesGallery: () -> Unit = {},
    onRestoreStarterFaces: () -> Unit = {},
) {
    val palette = LocalHomePalette.current

    val setupCtx = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    fun readBatteryUnrestricted(): Boolean = runCatching {
        val pm = setupCtx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        pm?.isIgnoringBatteryOptimizations(setupCtx.packageName) == true
    }.getOrDefault(false)
    fun readNotificationsAllowed(): Boolean = runCatching {
        val nm = setupCtx.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        val channelOk = nm?.areNotificationsEnabled() != false
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            channelOk && androidx.core.content.ContextCompat.checkSelfPermission(
                setupCtx,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            channelOk
        }
    }.getOrDefault(false)
    fun readFullScreenIntentAllowed(): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = setupCtx.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            nm?.canUseFullScreenIntent() == true
        } else {
            true
        }
    }.getOrDefault(false)
    val canOverlay = remember { mutableStateOf(Settings.canDrawOverlays(setupCtx)) }
    val batteryUnrestricted = remember { mutableStateOf(readBatteryUnrestricted()) }
    val canNotify = remember { mutableStateOf(readNotificationsAllowed()) }
    val canFullScreen = remember { mutableStateOf(readFullScreenIntentAllowed()) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        canNotify.value = readNotificationsAllowed()
        if (!granted && !canNotify.value) {
            runCatching {
                val intent = android.content.Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, setupCtx.packageName)
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                setupCtx.startActivity(intent)
            }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                canOverlay.value = Settings.canDrawOverlays(setupCtx)
                batteryUnrestricted.value = readBatteryUnrestricted()
                canNotify.value = readNotificationsAllowed()
                canFullScreen.value = readFullScreenIntentAllowed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    FacesPreviewStripSection(
        faces = ui.facesDeck,
        selectedFaceId = ui.selectedFaceId,
        hapticsEnabled = settings.hapticsEnabled,
        onSelectFace = onSelectFace,
        onOpenFullGallery = onOpenFullFacesGallery,
        onRestoreStarterFaces = onRestoreStarterFaces,
    )

    SettingsSectionHeader("Auto-start")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Auto-Start on Charge",
            subtitle = "Launch Dock Mode automatically when plugged in",
            checked = settings.autoStartOnCharge,
            info = "Automatically opens Dock Mode when your phone connects to a charger — works on all Android phones, including devices without Screen Saver.",
        ) { v ->
            onCommit(settings.copy(autoStartOnCharge = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Auto-Start on PC Connect",
            subtitle = "Wake Dock when your PC turns on, and fade out to sleep when it turns off",
            checked = settings.autoStartOnPcConnect,
            info = "Quietly listens on local Wi-Fi for your paired Windows PC turning on and launches straight into Dock Mode over the lock screen. When your PC turns off, Solenne smoothly fades out and lets the screen turn off.",
        ) { v ->
            onCommit(settings.copy(autoStartOnPcConnect = v))
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Background Wake Permission",
            subtitle = if (canOverlay.value) "Allowed — Solenne can wake Dock from background & lock screen" else "Tap to allow \"Display over other apps\" for PC-boot wake",
            checked = canOverlay.value,
            info = "Android requires \"Display over other apps\" permission so Solenne’s background listener can launch Dock Mode automatically when your Windows PC boots up.",
        ) { _ ->
            runCatching {
                val intent = android.content.Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:${setupCtx.packageName}"),
                ).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                setupCtx.startActivity(intent)
            }
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Lock-Screen Notifications",
            subtitle = if (canNotify.value) "Allowed — full-screen wake notifications can fire" else "Tap to allow notifications required for screen-off Auto-Start",
            checked = canNotify.value,
            info = "Android 13+ requires notification permission so Solenne can dispatch its silent full-screen wake trigger when your screen is off or locked.",
        ) { _ ->
            if (!canNotify.value && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else {
                runCatching {
                    val intent = android.content.Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, setupCtx.packageName)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    setupCtx.startActivity(intent)
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            SettingsHairline()
            SettingsToggleItem(
                title = "Lock-Screen Wake (Full-Screen)",
                subtitle = if (canFullScreen.value) "Allowed — Dock can open over your lock screen" else "Tap to allow full-screen wake over the lock screen",
                checked = canFullScreen.value,
                info = "Android 14+ disables full-screen lock-screen launch by default. Allow this permission so Solenne can wake your screen automatically.",
            ) { _ ->
                runCatching {
                    val intent = android.content.Intent(
                        Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                        android.net.Uri.parse("package:${setupCtx.packageName}"),
                    ).apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    setupCtx.startActivity(intent)
                }
            }
        }
        SettingsHairline()
        SettingsToggleItem(
            title = "Unrestricted Battery",
            subtitle = if (batteryUnrestricted.value) "Allowed — background auto-start stays alive overnight" else "Tap to allow unrestricted battery so OEM savers don't kill auto-start",
            checked = batteryUnrestricted.value,
            info = "Prevents Samsung, Xiaomi, OnePlus, and other battery savers from stopping Solenne’s background listener overnight while waiting for your PC or charger.",
        ) { _ ->
            val openedDirect = runCatching {
                val intent = android.content.Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:${setupCtx.packageName}"),
                ).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                setupCtx.startActivity(intent)
            }.isSuccess
            if (!openedDirect) {
                runCatching {
                    setupCtx.startActivity(
                        android.content.Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                }
            }
        }
    }

    SettingsSectionHeader("Screen & power")
    SettingsGroupCard {
        SegmentedSettingRow(
            title = "Keep Screen On",
            subtitle = "Prevent your phone display from sleeping in Dock Mode",
            options = listOf("always" to "Always", "charging" to "Charging", "off" to "Off"),
            selected = settings.keepScreenOnMode,
            info = "Choose whether the display stays awake throughout Dock Mode, only while plugged in, or follows Android’s normal screen timeout.",
            onSelect = { m -> onCommit(settings.copy(keepScreenOnMode = m)) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "AMOLED Burn-In Protection",
            subtitle = "Gently shift dock elements every few minutes",
            checked = settings.oledBurnInProtection,
            info = "Subtly orbits dock content and clock faces by a few pixels every few minutes to prevent static image retention on OLED/AMOLED displays.",
        ) { v ->
            onCommit(settings.copy(oledBurnInProtection = v))
        }
    }

    SettingsSectionHeader("Clock & switching")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Poster StandBy Clock",
            subtitle = "Show live time on the Music screen while paused",
            checked = settings.standbyClockEnabled,
            info = "Displays a large, clean standby clock over the Music screen whenever nothing is playing.",
        ) { v ->
            onCommit(settings.copy(standbyClockEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.standbyClockEnabled,
            enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SettingsSliderItem(
                    label = "Poster Clock Size",
                    valueLabel = "${settings.standbyClockSizeSp}sp",
                    fraction = ((settings.standbyClockSizeSp - 16f) / (52f - 16f)).coerceIn(0f, 1f),
                    onChange = { f -> onPreview(settings.copy(standbyClockSizeSp = (16 + f * 36f).toInt().coerceIn(16, 52))) },
                    onFinish = { onCommit(settings) },
                )
            }
        }
        SettingsHairline()
        SegmentedSettingRow(
            title = "Clock Format",
            subtitle = "Applies to StandBy, Dock, and Clock Faces",
            options = listOf(false to "12-Hour", true to "24-Hour"),
            selected = settings.clock24Hour,
            onSelect = { v -> onCommit(settings.copy(clock24Hour = v)) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Auto Clock Face on Pause",
            subtitle = "Switch to your Clock Face after music pauses",
            checked = settings.nightClockModeEnabled,
            info = "When playback stops for a set delay, Solenne gently fades from the Music screen back to your active Clock Face.",
        ) { v ->
            onCommit(settings.copy(nightClockModeEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.nightClockModeEnabled,
            enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Pause-to-Clock Delay",
                    subtitle = "Wait before switching to Clock Faces",
                    options = listOf(12 to "12s", 30 to "30s", 60 to "1m", 120 to "2m"),
                    selected = settings.nightClockDelaySec,
                    onSelect = { sec -> onCommit(settings.copy(nightClockDelaySec = sec)) },
                )
            }
        }
        SettingsHairline()
        SegmentedSettingRow(
            title = "Auto-Cycle Faces",
            subtitle = "Rotate through your favorite Clock Faces",
            options = listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m"),
            selected = settings.faceAutoCycleMin,
            info = "Automatically cycles to the next Clock Face on the selected interval so your desk display stays fresh.",
            onSelect = { m -> onCommit(settings.copy(faceAutoCycleMin = m)) },
        )
        SettingsHairline()
        SettingsToggleItem(
            title = "Minimal Now Playing Line",
            subtitle = "Compact track bar along the bottom of Clock Faces",
            checked = settings.faceNowPlayingLineEnabled,
            info = "Shows a subtle single-line track title and artist on Clock Faces when music is playing; tap it to jump straight to Music.",
        ) { v ->
            onCommit(settings.copy(faceNowPlayingLineEnabled = v))
        }
    }

    SettingsSectionHeader("Smart standby dimming")
    SettingsGroupCard {
        SettingsToggleItem(
            title = "Smart Standby Dimming",
            subtitle = "Dim on PC lock or true inactivity only",
            checked = settings.dockModeEnabled,
            info = "Softly lowers display brightness when your Windows PC locks or both devices are idle—never while music is playing or while you’re using Deck, Focus, or Numpad.",
        ) { v ->
            onCommit(settings.copy(dockModeEnabled = v))
        }
        AnimatedVisibility(
            visible = settings.dockModeEnabled,
            enter = expandVertically(tween(240, easing = AppleFluidEasing)) + fadeIn(),
            exit = shrinkVertically(tween(180, easing = AppleFluidEasing)) + fadeOut(),
        ) {
            Column {
                SettingsHairline()
                SettingsToggleItem(
                    title = "Dim on PC Lock",
                    subtitle = "Lower brightness when Windows locks or sleeps",
                    checked = settings.dockDimOnPcLock,
                    info = "Automatically dims your phone display to standby level the moment you lock your Windows PC (Win+L), and wakes it when you unlock.",
                ) { v ->
                    onCommit(settings.copy(dockDimOnPcLock = v))
                }
                SettingsHairline()
                SegmentedSettingRow(
                    title = "Auto-Dim After Idle",
                    subtitle = "Only when PC & phone are idle and no music plays",
                    options = listOf(0 to "Off", 300 to "5m", 600 to "10m", 1200 to "20m"),
                    selected = settings.dockIdleTimeoutSec,
                    info = "Dims automatically only when both PC and phone stay untouched, music is paused, and you aren’t actively using Deck, Focus, or Numpad.",
                    onSelect = { sec -> onCommit(settings.copy(dockIdleTimeoutSec = sec)) },
                )
                SettingsHairline()
                SettingsSliderItem(
                    label = "Standby Brightness",
                    valueLabel = "${settings.dockBgDimPct}%",
                    fraction = ((settings.dockBgDimPct - 10f) / 50f).coerceIn(0f, 1f),
                    info = "Target background brightness used when Standby or PC-Lock dimming activates.",
                    onChange = { f -> onPreview(settings.copy(dockBgDimPct = (10 + f * 50f).toInt().coerceIn(10, 60))) },
                    onFinish = { onCommit(settings) },
                )
            }
        }
    }

    val context = LocalContext.current
    val cacheScope = rememberCoroutineScope()
    var cacheStats by remember { mutableStateOf<SolenneOnPhoneVideoDownloader.CacheStats?>(null) }
    var clearingCache by remember { mutableStateOf(false) }
    var justCleared by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cacheStats = withContext(Dispatchers.IO) {
            SolenneOnPhoneVideoDownloader.getCacheStats(context)
        }
    }

    SettingsSectionHeader("Storage & cache")
    SettingsGroupCard {
        val stats = cacheStats
        val mvLabel = if (stats == null) "Calculating…" else {
            val clipWord = if (stats.mvCount == 1) "clip" else "clips"
            "${SolenneOnPhoneVideoDownloader.formatBytes(stats.mvBytes)} · ${stats.mvCount} $clipWord"
        }
        val lyricsLabel = if (stats == null) "Calculating…" else {
            val songWord = if (stats.lyricsCount == 1) "song" else "songs"
            "${SolenneOnPhoneVideoDownloader.formatBytes(stats.lyricsBytes)} · ${stats.lyricsCount} $songWord"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Music Videos", color = palette.textPrimary, fontFamily = SolenneTokens.Font, fontSize = 15.sp)
                Text(
                    "Auto-pruned to 4 clips / 36 MB · 12h expiry",
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.sp,
                )
            }
            Text(
                mvLabel,
                color = palette.textSecondary,
                style = SolenneTokens.TabularStyle,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        SettingsHairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Offline Lyrics", color = palette.textPrimary, fontFamily = SolenneTokens.Font, fontSize = 15.sp)
                Text(
                    "Saved synced & romanized lyrics on phone",
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.sp,
                )
            }
            Text(
                lyricsLabel,
                color = palette.textSecondary,
                style = SolenneTokens.TabularStyle,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        SettingsHairline()
        val hasCache = (stats?.totalBytes ?: 0L) > 0L
        SettingsActionRow(
            title = if (justCleared) "Cache cleared" else "Total · ${SolenneOnPhoneVideoDownloader.formatBytes(stats?.totalBytes ?: 0L)}",
            subtitle = "Frees cached music video clips and offline lyrics",
            actionLabel = when {
                clearingCache -> "Clearing…"
                justCleared -> "Cleared"
                else -> "Clear Cache"
            },
            enabled = hasCache && !clearingCache,
            destructive = hasCache && !justCleared,
            onClick = {
                if (!clearingCache && hasCache) {
                    clearingCache = true
                    cacheScope.launch {
                        withContext(Dispatchers.IO) {
                            SolenneOnPhoneVideoDownloader.clearAllCaches(context)
                        }
                        cacheStats = withContext(Dispatchers.IO) {
                            SolenneOnPhoneVideoDownloader.getCacheStats(context)
                        }
                        clearingCache = false
                        justCleared = true
                        delay(1800L)
                        justCleared = false
                    }
                }
            },
        )
    }
}

@Composable
private fun ScreensSettingsTab(
    settings: SolenneSettings,
    onCommit: (SolenneSettings) -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    val enabledPages = remember(settings.enabledPages) { SolennePage.parseEnabled(settings.enabledPages) }
    val hiddenPages = remember(enabledPages) { SolennePage.entries.filter { it !in enabledPages } }

    var liveOrder by remember { mutableStateOf(enabledPages) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(with(density) { 64.dp.toPx() }) }

    LaunchedEffect(enabledPages, draggingId) {
        if (draggingId == null) {
            liveOrder = enabledPages
        }
    }

    fun saveOrder(next: List<SolennePage>) {
        val distinct = next.distinct()
        val safe = when {
            distinct.isEmpty() -> listOf(SolennePage.CLOCK)
            SolennePage.CLOCK !in distinct -> listOf(SolennePage.CLOCK) + distinct
            else -> distinct
        }
        val safeDefault = if (settings.defaultDockScreen == "last" || safe.any { it.id == settings.defaultDockScreen }) {
            settings.defaultDockScreen
        } else {
            "last"
        }
        onCommit(settings.copy(enabledPages = safe.joinToString(",") { it.id }, defaultDockScreen = safeDefault))
    }

    SettingsSectionHeader("Default dock screen")
    SettingsGroupCard {
        val defaultOptions = remember(enabledPages) {
            listOf("last" to "Last Used") + enabledPages.map { it.id to it.label }
        }
        val resolvedDefault = if (defaultOptions.any { it.first == settings.defaultDockScreen }) {
            settings.defaultDockScreen
        } else {
            "last"
        }
        SegmentedSettingRow(
            title = "Start On",
            subtitle = "Remember your last screen or always open a fixed one",
            options = defaultOptions,
            selected = resolvedDefault,
            info = "Last Used reopens whichever dock screen you had active last time; picking a specific screen always launches straight into it.",
            onSelect = { id -> onCommit(settings.copy(defaultDockScreen = id)) },
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        ) {
            Text(
                text = "Active swipe screens",
                color = palette.textSecondary,
                fontFamily = SolenneTokens.Font,
                fontSize = 13.sp,
                letterSpacing = 0.3.sp,
            )
            Spacer(Modifier.width(4.dp))
            SettingInfoButton(
                title = "Active Swipe Screens",
                body = "Drag the grip handle on the left of any screen to reorder your horizontal Dock Mode swipe order. Toggle screens off to hide them—at least one must stay enabled.",
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hiddenPages.isNotEmpty()) {
                PressScaleButton(
                    onClick = {
                        if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        saveOrder(enabledPages + hiddenPages)
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        "Enable All",
                        color = palette.textPrimary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            PressScaleButton(
                onClick = {
                    if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    saveOrder(SolennePage.entries.toList())
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    "Reset",
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    Text(
        text = "Drag the handle to reorder how screens swipe in Dock Mode.",
        color = palette.textMuted,
        fontFamily = SolenneTokens.Font,
        fontSize = 12.5.sp,
        modifier = Modifier.padding(horizontal = 2.dp),
    )

    SettingsGroupCard {
        liveOrder.forEachIndexed { idx, page ->
            val isDragging = draggingId == page.id
            val scale by animateFloatAsState(
                targetValue = if (isDragging) 1.02f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.82f),
                label = "drag_scale_${page.id}",
            )
            val rowBg by animateColorAsState(
                targetValue = if (isDragging) palette.cardRaised else Color.Transparent,
                animationSpec = tween(140),
                label = "drag_bg_${page.id}",
            )
            if (idx > 0 && !isDragging) SettingsHairline()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 12f else 0f)
                    .onGloballyPositioned { coords ->
                        if (coords.size.height > 0) {
                            rowHeightPx = coords.size.height.toFloat()
                        }
                    }
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                        scaleX = scale
                        scaleY = scale
                    }
                    .then(
                        if (isDragging) {
                            Modifier
                                .shadow(10.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(rowBg)
                                .border(1.dp, palette.outline, RoundedCornerShape(14.dp))
                        } else {
                            Modifier.background(rowBg)
                        }
                    )
                    .defaultMinSize(minHeight = 62.dp)
                    .padding(start = 10.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Dedicated drag grip handle (instant 1:1 vertical drag, consumes gesture so scroll doesn't steal it)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 34.dp, height = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .pointerInput(page.id, liveOrder.size) {
                            detectDragGestures(
                                onDragStart = {
                                    draggingId = page.id
                                    dragOffsetY = 0f
                                    if (settings.hapticsEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (draggingId != page.id) return@detectDragGestures
                                    dragOffsetY += dragAmount.y
                                    val threshold = (rowHeightPx * 0.52f).coerceAtLeast(24f)
                                    val curIdx = liveOrder.indexOfFirst { it.id == page.id }
                                    if (curIdx >= 0) {
                                        if (dragOffsetY > threshold && curIdx < liveOrder.lastIndex) {
                                            val updated = liveOrder.toMutableList()
                                            val item = updated.removeAt(curIdx)
                                            updated.add(curIdx + 1, item)
                                            liveOrder = updated
                                            dragOffsetY -= rowHeightPx
                                            if (settings.hapticsEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        } else if (dragOffsetY < -threshold && curIdx > 0) {
                                            val updated = liveOrder.toMutableList()
                                            val item = updated.removeAt(curIdx)
                                            updated.add(curIdx - 1, item)
                                            liveOrder = updated
                                            dragOffsetY += rowHeightPx
                                            if (settings.hapticsEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    }
                                },
                                onDragEnd = {
                                    val committed = liveOrder
                                    draggingId = null
                                    dragOffsetY = 0f
                                    saveOrder(committed)
                                },
                                onDragCancel = {
                                    val committed = liveOrder
                                    draggingId = null
                                    dragOffsetY = 0f
                                    saveOrder(committed)
                                },
                            )
                        }
                        .semantics { contentDescription = "Drag to reorder ${page.label}" },
                ) {
                    DragGripHandleSvg(
                        color = if (isDragging) palette.textPrimary else palette.textMuted,
                    )
                }

                Spacer(Modifier.width(4.dp))

                // Minimal per-screen SVG preview badge
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isDragging) palette.bg else palette.cardRaised)
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                ) {
                    ScreenPagePreviewSvg(
                        page = page,
                        color = palette.textPrimary,
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = page.label,
                        color = palette.textPrimary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 15.5.sp,
                        fontWeight = if (isDragging) FontWeight.Medium else FontWeight.Normal,
                    )
                    Text(
                        text = page.subtitle,
                        color = palette.textSecondary,
                        fontFamily = SolenneTokens.Font,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(10.dp))

                val canHidePage = page != SolennePage.CLOCK && liveOrder.size > 1
                ClaudeToggleSwitch(
                    checked = true,
                    enabled = canHidePage,
                    onCheckedChange = {
                        if (canHidePage) {
                            if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            saveOrder(liveOrder.filter { it != page })
                        }
                    },
                )
            }
        }
    }

    AnimatedVisibility(
        visible = hiddenPages.isNotEmpty(),
        enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(),
        exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsSectionHeader("Hidden screens")
            SettingsGroupCard {
                hiddenPages.forEachIndexed { idx, page ->
                    if (idx > 0) SettingsHairline()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 58.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Switch,
                            ) {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                saveOrder(enabledPages + page)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bg)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                        ) {
                            ScreenPagePreviewSvg(
                                page = page,
                                color = palette.textMuted,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                page.label,
                                color = palette.textSecondary,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 15.5.sp,
                            )
                            Text(
                                page.subtitle,
                                color = palette.textMuted,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 12.sp,
                            )
                        }
                        ClaudeToggleSwitch(
                            checked = false,
                            onCheckedChange = {
                                if (settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                saveOrder(enabledPages + page)
                            },
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// MINIMAL VECTOR / SVG PREVIEWS (Claude Dark + Light Aware)
// =========================================================================
@Composable
private fun DragGripHandleSvg(color: Color) {
    Canvas(modifier = Modifier.size(width = 12.dp, height = 18.dp)) {
        val r = 1.35.dp.toPx()
        val xs = listOf(size.width * 0.28f, size.width * 0.72f)
        val ys = listOf(size.height * 0.20f, size.height * 0.50f, size.height * 0.80f)
        for (y in ys) {
            for (x in xs) {
                drawCircle(color = color, radius = r, center = Offset(x, y))
            }
        }
    }
}

@Composable
private fun ThemeWireframePreviewSvg(mode: String, borderColor: Color) {
    Canvas(
        modifier = Modifier
            .size(width = 36.dp, height = 28.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, borderColor, RoundedCornerShape(8.dp)),
    ) {
        val w = size.width
        val h = size.height
        val darkBg = ClaudeDarkPalette.bg
        val darkCard = ClaudeDarkPalette.cardRaised
        val darkInk = ClaudeDarkPalette.textPrimary
        val lightBg = ClaudeLightPalette.bg
        val lightCard = ClaudeLightPalette.card
        val lightInk = ClaudeLightPalette.textPrimary

        when (mode) {
            "dark" -> {
                drawRect(color = darkBg)
                drawRoundRect(
                    color = darkCard,
                    topLeft = Offset(w * 0.14f, h * 0.26f),
                    size = Size(w * 0.72f, h * 0.52f),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
                drawLine(
                    color = darkInk.copy(alpha = 0.85f),
                    start = Offset(w * 0.24f, h * 0.45f),
                    end = Offset(w * 0.62f, h * 0.45f),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = darkInk.copy(alpha = 0.35f),
                    start = Offset(w * 0.24f, h * 0.62f),
                    end = Offset(w * 0.50f, h * 0.62f),
                    strokeWidth = 1.3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            "light" -> {
                drawRect(color = lightBg)
                drawRoundRect(
                    color = lightCard,
                    topLeft = Offset(w * 0.14f, h * 0.26f),
                    size = Size(w * 0.72f, h * 0.52f),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
                drawLine(
                    color = lightInk.copy(alpha = 0.85f),
                    start = Offset(w * 0.24f, h * 0.45f),
                    end = Offset(w * 0.62f, h * 0.45f),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = lightInk.copy(alpha = 0.35f),
                    start = Offset(w * 0.24f, h * 0.62f),
                    end = Offset(w * 0.50f, h * 0.62f),
                    strokeWidth = 1.3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            else -> {
                // Split Dark / Light preview for "Match device"
                drawRect(color = darkBg, topLeft = Offset.Zero, size = Size(w * 0.5f, h))
                drawRect(color = lightBg, topLeft = Offset(w * 0.5f, 0f), size = Size(w * 0.5f, h))
                drawRoundRect(
                    color = darkCard,
                    topLeft = Offset(w * 0.12f, h * 0.28f),
                    size = Size(w * 0.34f, h * 0.44f),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                )
                drawRoundRect(
                    color = lightCard,
                    topLeft = Offset(w * 0.54f, h * 0.28f),
                    size = Size(w * 0.34f, h * 0.44f),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                )
            }
        }
    }
}

@Composable
private fun ScreenPagePreviewSvg(page: SolennePage, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val sw = 1.45.dp.toPx()
        when (page) {
            SolennePage.MUSIC -> {
                // Minimal beamed eighth note
                drawCircle(color = color, radius = w * 0.13f, center = Offset(w * 0.28f, h * 0.74f))
                drawCircle(color = color, radius = w * 0.13f, center = Offset(w * 0.72f, h * 0.66f))
                drawLine(color = color, start = Offset(w * 0.39f, h * 0.72f), end = Offset(w * 0.39f, h * 0.24f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.83f, h * 0.64f), end = Offset(w * 0.83f, h * 0.18f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.39f, h * 0.24f), end = Offset(w * 0.83f, h * 0.18f), strokeWidth = sw * 1.15f, cap = StrokeCap.Round)
            }
            SolennePage.CLOCK -> {
                val r = (min(w, h) - sw) * 0.44f
                drawCircle(color = color, radius = r, center = Offset(w / 2f, h / 2f), style = Stroke(sw))
                drawLine(color = color, start = Offset(w / 2f, h / 2f), end = Offset(w / 2f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w / 2f, h / 2f), end = Offset(w * 0.68f, h * 0.56f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            SolennePage.DECK -> {
                val pad = w * 0.14f
                val gap = w * 0.12f
                val tile = (w - pad * 2f - gap) / 2f
                val cr = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                drawRoundRect(color = color, topLeft = Offset(pad, pad), size = Size(tile, tile), cornerRadius = cr, style = Stroke(sw))
                drawRoundRect(color = color, topLeft = Offset(pad + tile + gap, pad), size = Size(tile, tile), cornerRadius = cr, style = Stroke(sw))
                drawRoundRect(color = color, topLeft = Offset(pad, pad + tile + gap), size = Size(tile, tile), cornerRadius = cr, style = Stroke(sw))
                drawRoundRect(color = color, topLeft = Offset(pad + tile + gap, pad + tile + gap), size = Size(tile, tile), cornerRadius = cr, style = Stroke(sw))
            }
            SolennePage.STATS -> {
                // Minimal bar/telemetry graph
                drawLine(color = color, start = Offset(w * 0.22f, h * 0.80f), end = Offset(w * 0.22f, h * 0.52f), strokeWidth = sw * 1.3f, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.50f, h * 0.80f), end = Offset(w * 0.50f, h * 0.22f), strokeWidth = sw * 1.3f, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.78f, h * 0.80f), end = Offset(w * 0.78f, h * 0.38f), strokeWidth = sw * 1.3f, cap = StrokeCap.Round)
            }
            SolennePage.FOCUS -> {
                // Minimal focus target / stopwatch ring
                val r = (min(w, h) - sw) * 0.38f
                drawCircle(color = color, radius = r, center = Offset(w / 2f, h * 0.56f), style = Stroke(sw))
                drawLine(color = color, start = Offset(w * 0.38f, h * 0.14f), end = Offset(w * 0.62f, h * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w / 2f, h * 0.56f), end = Offset(w * 0.64f, h * 0.42f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            SolennePage.NUMPAD -> {
                val r = 1.25.dp.toPx()
                val pts = listOf(0.24f, 0.50f, 0.76f)
                for (y in pts) {
                    for (x in pts) {
                        drawCircle(color = color, radius = r, center = Offset(w * x, h * y))
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutWireframePreviewSvg(mode: Int, tint: Color, active: Boolean) {
    Canvas(modifier = Modifier.size(width = 76.dp, height = 44.dp)) {
        val w = size.width
        val h = size.height
        val sw = 1.25.dp.toPx()
        val frameAlpha = if (active) 0.42f else 0.24f
        val soft = tint.copy(alpha = if (active) 0.36f else 0.26f)
        val mid = tint.copy(alpha = if (active) 0.68f else 0.50f)
        val strong = tint.copy(alpha = if (active) 0.95f else 0.72f)
        val cr = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        // Outer miniature landscape display bezel
        drawRoundRect(
            color = tint.copy(alpha = frameAlpha),
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(w - sw, h - sw),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(sw),
        )
        when (mode) {
            1 -> {
                // Dock: album cover left + title & transport controls right
                drawRoundRect(color = strong, topLeft = Offset(w * 0.10f, h * 0.20f), size = Size(h * 0.60f, h * 0.60f), cornerRadius = cr)
                drawLine(color = strong, start = Offset(w * 0.50f, h * 0.34f), end = Offset(w * 0.87f, h * 0.34f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = soft, start = Offset(w * 0.50f, h * 0.52f), end = Offset(w * 0.76f, h * 0.52f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color = mid, radius = 1.7.dp.toPx(), center = Offset(w * 0.56f, h * 0.74f))
                drawCircle(color = strong, radius = 2.3.dp.toPx(), center = Offset(w * 0.69f, h * 0.74f))
                drawCircle(color = mid, radius = 1.7.dp.toPx(), center = Offset(w * 0.82f, h * 0.74f))
            }
            2 -> {
                // Split: album cover left + stacked synced lyrics right
                drawRoundRect(color = strong, topLeft = Offset(w * 0.10f, h * 0.20f), size = Size(h * 0.60f, h * 0.60f), cornerRadius = cr)
                drawLine(color = soft, start = Offset(w * 0.50f, h * 0.28f), end = Offset(w * 0.82f, h * 0.28f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = strong, start = Offset(w * 0.50f, h * 0.50f), end = Offset(w * 0.88f, h * 0.50f), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = soft, start = Offset(w * 0.50f, h * 0.72f), end = Offset(w * 0.74f, h * 0.72f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
            }
            3 -> {
                // Lyrics: full-width synced lines with highlighted active middle line
                drawLine(color = soft, start = Offset(w * 0.14f, h * 0.26f), end = Offset(w * 0.68f, h * 0.26f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = strong, start = Offset(w * 0.14f, h * 0.50f), end = Offset(w * 0.86f, h * 0.50f), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = soft, start = Offset(w * 0.14f, h * 0.74f), end = Offset(w * 0.58f, h * 0.74f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
            }
            4 -> {
                // Typography: bold editorial staggered kinetic lines
                drawLine(color = strong, start = Offset(w * 0.14f, h * 0.36f), end = Offset(w * 0.64f, h * 0.36f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color = mid, start = Offset(w * 0.34f, h * 0.64f), end = Offset(w * 0.86f, h * 0.64f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }
            else -> {
                // Music Video: cinema play triangle + floating bottom lyric line
                val tri = Path().apply {
                    moveTo(w * 0.43f, h * 0.24f)
                    lineTo(w * 0.62f, h * 0.44f)
                    lineTo(w * 0.43f, h * 0.64f)
                    close()
                }
                drawPath(path = tri, color = strong)
                drawLine(color = mid, start = Offset(w * 0.24f, h * 0.80f), end = Offset(w * 0.76f, h * 0.80f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun CoverStyleVisualPicker(
    selected: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val options = listOf("vinyl" to "Vinyl", "square" to "Square", "rounded" to "Rounded")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Cover Style",
                color = palette.textPrimary,
                fontFamily = SolenneTokens.Font,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Normal,
            )
            Spacer(Modifier.width(4.dp))
            SettingInfoButton(
                title = "Cover Style",
                body = "Switches between a spinning vinyl record disc, sharp edge-to-edge square art, or softly rounded album artwork.",
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Frame style for the album art",
            color = palette.textSecondary,
            fontFamily = SolenneTokens.Font,
            fontSize = 12.5.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (key, label) ->
                val active = selected == key
                val bg by animateColorAsState(
                    targetValue = if (active) palette.cardRaised else palette.bg,
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    label = "cov_bg_$key",
                )
                val fg by animateColorAsState(
                    targetValue = if (active) palette.textPrimary else palette.textSecondary,
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    label = "cov_fg_$key",
                )
                val borderCol by animateColorAsState(
                    targetValue = if (active) palette.textPrimary else palette.border,
                    animationSpec = tween(200),
                    label = "cov_b_$key",
                )
                PressScaleButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(key)
                    },
                    pressedScale = 0.96f,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(13.dp))
                        .background(bg)
                        .border(if (active) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(13.dp))
                        .padding(vertical = 12.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Canvas(modifier = Modifier.size(28.dp)) {
                            val sw = 1.4.dp.toPx()
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            when (key) {
                                "vinyl" -> {
                                    drawCircle(color = fg, radius = size.minDimension * 0.44f, center = Offset(cx, cy), style = Stroke(sw))
                                    drawCircle(color = fg.copy(alpha = 0.35f), radius = size.minDimension * 0.28f, center = Offset(cx, cy), style = Stroke(sw * 0.7f))
                                    drawCircle(color = fg, radius = size.minDimension * 0.11f, center = Offset(cx, cy))
                                }
                                "square" -> {
                                    val inset = 2.dp.toPx()
                                    drawRect(
                                        color = fg,
                                        topLeft = Offset(inset, inset),
                                        size = Size(size.width - inset * 2f, size.height - inset * 2f),
                                        style = Stroke(sw),
                                    )
                                    drawCircle(color = fg.copy(alpha = 0.45f), radius = 2.4.dp.toPx(), center = Offset(cx, cy))
                                }
                                else -> {
                                    val inset = 2.dp.toPx()
                                    drawRoundRect(
                                        color = fg,
                                        topLeft = Offset(inset, inset),
                                        size = Size(size.width - inset * 2f, size.height - inset * 2f),
                                        cornerRadius = CornerRadius(6.5.dp.toPx(), 6.5.dp.toPx()),
                                        style = Stroke(sw),
                                    )
                                    drawCircle(color = fg.copy(alpha = 0.45f), radius = 2.4.dp.toPx(), center = Offset(cx, cy))
                                }
                            }
                        }
                        Text(
                            text = label,
                            color = fg,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsAlignmentVisualPicker(
    selected: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val fontScale = LocalDensity.current.fontScale
    val options = listOf("left" to "Left", "center" to "Center", "right" to "Right")
    val activePillBg = if (palette.isDark) Color(0xFF424242) else Color(0xFFFFFDF9)
    val activePillBorder = if (palette.isDark) Color(0xFF5A5A5A) else Color(0xFFE0D7C8)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = "Text Alignment",
            color = palette.textPrimary,
            fontFamily = SolenneTokens.Font,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Normal,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Horizontal alignment across all lyrics views",
            color = palette.textSecondary,
            fontFamily = SolenneTokens.Font,
            fontSize = 12.5.sp,
        )
        Spacer(Modifier.height(11.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compactStack = maxWidth < 290.dp || fontScale > 1.15f
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bg)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEach { (key, label) ->
                    val active = selected == key
                    val bg by animateColorAsState(
                        targetValue = if (active) activePillBg else Color.Transparent,
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                        label = "align_bg_$key",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (active) palette.textPrimary else palette.textSecondary,
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                        label = "align_fg_$key",
                    )
                    PressScaleButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(key)
                        },
                        pressedScale = 0.96f,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = if (compactStack) 48.dp else 36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(bg)
                            .then(if (active) Modifier.border(1.dp, activePillBorder, RoundedCornerShape(9.dp)) else Modifier)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        val icon = @Composable {
                            Canvas(modifier = Modifier.size(width = 14.dp, height = 12.dp)) {
                                val sw = 1.4.dp.toPx()
                                val w = size.width
                                val h = size.height
                                val widths = listOf(1.0f, 0.65f, 0.85f)
                                val ys = listOf(h * 0.16f, h * 0.50f, h * 0.84f)
                                widths.forEachIndexed { i, frac ->
                                    val lw = w * frac
                                    val startX = when (key) {
                                        "center" -> (w - lw) / 2f
                                        "right" -> w - lw
                                        else -> 0f
                                    }
                                    drawLine(
                                        color = fg,
                                        start = Offset(startX, ys[i]),
                                        end = Offset(startX + lw, ys[i]),
                                        strokeWidth = sw,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                        if (compactStack) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                icon()
                                Text(
                                    text = label,
                                    color = fg,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                icon()
                                Text(
                                    text = label,
                                    color = fg,
                                    fontFamily = SolenneTokens.Font,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// SHARED CLAUDE-STYLED SETTINGS COMPONENTS (Dark + Light, Preserved Slider)
// =========================================================================
@Composable
private fun LayoutGridPicker(selected: Int, onSelect: (Int) -> Unit) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val layouts = listOf(
        1 to "Dock",
        2 to "Split",
        3 to "Lyrics",
        4 to "Typography",
        5 to "Music Video",
    )
    // Uniform, calm Claude-styled horizontal card strip with crisp wireframe SVG previews
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        layouts.forEach { (mode, label) ->
            val active = selected == mode
            val bg by animateColorAsState(
                targetValue = if (active) palette.cardRaised else palette.bg,
                animationSpec = tween(200, easing = FastOutSlowInEasing),
                label = "lgrid_bg_$mode",
            )
            val fg by animateColorAsState(
                targetValue = if (active) palette.textPrimary else palette.textSecondary,
                animationSpec = tween(200, easing = FastOutSlowInEasing),
                label = "lgrid_fg_$mode",
            )
            val borderCol by animateColorAsState(
                targetValue = if (active) palette.textPrimary else palette.border,
                animationSpec = tween(200),
                label = "lgrid_border_$mode",
            )
            PressScaleButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(mode)
                },
                pressedScale = 0.96f,
                modifier = Modifier
                    .width(106.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bg)
                    .border(if (active) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(14.dp))
                    .padding(vertical = 12.dp, horizontal = 10.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    LayoutWireframePreviewSvg(mode = mode, tint = fg, active = active)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (active) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(palette.textPrimary),
                            )
                        }
                        Text(
                            text = label,
                            color = fg,
                            fontFamily = SolenneTokens.Font,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SegmentedSettingRow(
    title: String,
    subtitle: String,
    options: List<Pair<T, String>>,
    selected: T,
    info: String? = null,
    onSelect: (T) -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val fontScale = LocalDensity.current.fontScale
    val activePillBg = if (palette.isDark) Color(0xFF424242) else Color(0xFFFFFDF9)
    val activePillBorder = if (palette.isDark) Color(0xFF5A5A5A) else Color(0xFFE0D7C8)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontFamily = SolenneTokens.Font,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (info != null) {
                Spacer(Modifier.width(4.dp))
                SettingInfoButton(title = title, body = info)
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = palette.textSecondary,
            fontFamily = SolenneTokens.Font,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(11.dp))

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // Estimate required single-row width with generous safety margin so text NEVER clips on any phone or font scale
            val maxChars = options.maxOfOrNull { it.second.length } ?: 4
            val estPerSlotDp = (maxChars * 8.2f * fontScale + 24f).dp
            val fitsSingleRow = options.size <= 3 && (estPerSlotDp * options.size + 16.dp) <= maxWidth

            if (fitsSingleRow) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.bg)
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    options.forEach { (key, label) ->
                        val active = selected == key
                        val bg by animateColorAsState(
                            targetValue = if (active) activePillBg else Color.Transparent,
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            label = "seg_bg",
                        )
                        val fg by animateColorAsState(
                            targetValue = if (active) palette.textPrimary else palette.textSecondary,
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            label = "seg_fg",
                        )
                        PressScaleButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(key)
                            },
                            pressedScale = 0.96f,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(bg)
                                .then(if (active) Modifier.border(1.dp, activePillBorder, RoundedCornerShape(9.dp)) else Modifier)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = label,
                                color = fg,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                // Multi-option or narrow-screen responsive wrapping chip grid — zero cutoffs at any screen size
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { (key, label) ->
                        val active = selected == key
                        val bg by animateColorAsState(
                            targetValue = if (active) activePillBg else palette.bg,
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            label = "chip_bg",
                        )
                        val fg by animateColorAsState(
                            targetValue = if (active) palette.textPrimary else palette.textSecondary,
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            label = "chip_fg",
                        )
                        val borderCol by animateColorAsState(
                            targetValue = if (active) palette.textPrimary else palette.border,
                            animationSpec = tween(200),
                            label = "chip_b",
                        )
                        PressScaleButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(key)
                            },
                            pressedScale = 0.96f,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bg)
                                .border(if (active) 1.25.dp else 1.dp, borderCol, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = label,
                                color = fg,
                                fontFamily = SolenneTokens.Font,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedGlassPillButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalHomePalette.current
    PressScaleButton(
        onClick = onClick,
        pressedScale = 0.96f,
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardRaised)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp),
    ) {
        Text(text, color = palette.textPrimary, fontFamily = SolenneTokens.Font, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SettingsSectionHeader(text: String) {
    val palette = LocalHomePalette.current
    Text(
        text = text,
        color = palette.textSecondary,
        fontFamily = SolenneTokens.Font,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.3.sp,
        modifier = Modifier.padding(top = 4.dp, bottom = 0.dp, start = 2.dp),
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalHomePalette.current
    // Exact Claude Home card style: borderless 16dp rounded surface
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SolenneTokens.TileRadius))
            .background(palette.card)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        content = content,
    )
}

@Composable
private fun SettingsHairline() {
    val palette = LocalHomePalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(palette.hairline),
    )
}

@Composable
private fun ClaudeToggleSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalHomePalette.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            palette.primaryCtaBg
        } else {
            if (palette.isDark) Color(0xFF424242) else Color(0xFFDFD7C8)
        },
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "claude_sw_track",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) {
            palette.primaryCtaText
        } else {
            if (palette.isDark) Color(0xFFB8B8B4) else Color(0xFFFFFFFF)
        },
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "claude_sw_thumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = spring(stiffness = 560f, dampingRatio = 0.92f),
        label = "claude_sw_off",
    )
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(26.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(13.dp))
            .background(trackColor)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
            ) { onCheckedChange(!checked) }
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset { androidx.compose.ui.unit.IntOffset((thumbOffset - 2.dp).roundToPx(), 0) }
                .size(22.dp)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
private fun SettingsToggleItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    info: String? = null,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val contentAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.48f,
        animationSpec = tween(180),
        label = "toggle_enabled_alpha",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .graphicsLayer { alpha = contentAlpha }
            .background(if (pressed && enabled) palette.rowPressed else Color.Transparent)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (info != null) {
                    Spacer(Modifier.width(4.dp))
                    SettingInfoButton(title = title, body = info)
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        ClaudeToggleSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = { next ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(next)
            },
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    enabled: Boolean = true,
    destructive: Boolean = false,
    info: String? = null,
    titleFontFamily: FontFamily = SolenneTokens.Font,
    onClick: () -> Unit,
) {
    val palette = LocalHomePalette.current
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontFamily = titleFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (info != null) {
                    Spacer(Modifier.width(4.dp))
                    SettingInfoButton(title = title, body = info)
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = palette.textSecondary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val btnTextCol = when {
            !enabled -> palette.textMuted
            destructive -> palette.destructive
            else -> palette.textPrimary
        }
        val btnBorderCol = when {
            !enabled -> palette.border
            destructive -> palette.destructive.copy(alpha = 0.55f)
            else -> palette.outline
        }
        PressScaleButton(
            onClick = {
                if (enabled) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            },
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (enabled) palette.cardRaised else palette.bg)
                .border(1.dp, btnBorderCol, RoundedCornerShape(10.dp))
                .padding(horizontal = 13.dp, vertical = 7.dp),
        ) {
            Text(
                text = actionLabel,
                color = btnTextCol,
                fontFamily = SolenneTokens.Font,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SettingsSliderItem(
    label: String,
    valueLabel: String,
    fraction: Float,
    info: String? = null,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
) {
    val palette = LocalHomePalette.current
    // Preserves the exact SolenneInlineSlider geometry, ticks, and drag feel; adapts only colors to Claude Dark/Light
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SolenneInlineSlider(
            value = fraction,
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            label = label,
            valueLabel = valueLabel,
            showTicks = true,
            trackColor = palette.bg,
            borderColor = palette.border,
            fillColor = if (palette.isDark) Color(0x28FFFFFF) else Color(0x1F262624),
            handleColor = palette.textPrimary,
            textColor = palette.textPrimary,
            cornerRadius = 10.dp,
            height = 40.dp,
            modifier = Modifier.weight(1f),
        )
        if (info != null) {
            Spacer(Modifier.width(6.dp))
            SettingInfoButton(title = label, body = info)
        }
    }
}


private data class SettingsSearchEntry(
    val title: String,
    val section: String,
    val page: HomeSettingsPage,
    val keywords: String,
)

private val SOLENNE_SETTINGS_SEARCH_INDEX = listOf(
    SettingsSearchEntry("Player Layout", "Music & artwork · Player layout", HomeSettingsPage.LOOK, "dock split lyrics typography mv layout"),
    SettingsSearchEntry("Dock Clock", "Music & artwork · Player layout", HomeSettingsPage.LOOK, "clock header music controls"),
    SettingsSearchEntry("Open Music on Startup", "Music & artwork · Player layout", HomeSettingsPage.LOOK, "startup playing default open music"),
    SettingsSearchEntry("Cover Style", "Music & artwork · Artwork", HomeSettingsPage.LOOK, "canvas minimal vinyl cassette artwork"),
    SettingsSearchEntry("Art Size & Corner Radius", "Music & artwork · Artwork", HomeSettingsPage.LOOK, "album art size corners radius"),
    SettingsSearchEntry("Animated Covers & High-Res Art", "Music & artwork · Artwork", HomeSettingsPage.LOOK, "motion apple music hd artwork"),
    SettingsSearchEntry("Background Dim & Accent Tint", "Music & artwork · Backdrop & display", HomeSettingsPage.LOOK, "scrim blur glow color tint"),
    SettingsSearchEntry("Online Lyrics", "Music & artwork · Privacy", HomeSettingsPage.LOOK, "privacy network fetch lrclib lyricsplus online"),
    SettingsSearchEntry("Music Video Lookup", "Music & artwork · Privacy", HomeSettingsPage.LOOK, "privacy youtube mv video lookup online"),
    SettingsSearchEntry("SponsorBlock", "Music & artwork · Privacy", HomeSettingsPage.LOOK, "privacy skip intro outro sponsor segment"),
    SettingsSearchEntry("Show Remaining Time", "Music & artwork · Backdrop & display", HomeSettingsPage.LOOK, "countdown time left duration progress"),
    SettingsSearchEntry("Live Waveform & Lite Visuals", "Music & artwork · Backdrop & display", HomeSettingsPage.LOOK, "visualizer equalizer battery shader"),
    SettingsSearchEntry("Theme (Dark / Light / System)", "Themes · Appearance", HomeSettingsPage.THEMES, "dark light creamy white appearance system"),
    SettingsSearchEntry("Lyrics Text Size & Line Spacing", "Lyrics · Typography & layout", HomeSettingsPage.LYRICS, "font size spacing scale"),
    SettingsSearchEntry("Lyrics Alignment", "Lyrics · Typography & layout", HomeSettingsPage.LYRICS, "left center right align"),
    SettingsSearchEntry("Lyrics Color", "Lyrics · Typography & layout", HomeSettingsPage.LYRICS, "dynamic white color mode"),
    SettingsSearchEntry("Romanized Lyrics", "Lyrics · Typography & layout", HomeSettingsPage.LYRICS, "hindi japanese korean transliteration"),
    SettingsSearchEntry("Lyrics Font & Custom .ttf", "Lyrics · Typography & layout", HomeSettingsPage.LYRICS, "sf pro google sans inter poppins import font"),
    SettingsSearchEntry("Typography Animation & Word Sync", "Lyrics · Motion & animation", HomeSettingsPage.LYRICS, "editorial collage flight studio cutout karaoke beat jump"),
    SettingsSearchEntry("Sync Offset & Import .lrc / .ttml", "Lyrics · Sync & files", HomeSettingsPage.LYRICS, "delay bluetooth timing offset local file"),
    SettingsSearchEntry("Focus Style, Blur Inactive & Gap Dots", "Lyrics · Reading focus", HomeSettingsPage.LYRICS, "spotlight current line full blur tap to seek"),
    SettingsSearchEntry("Auto-Start on Charge", "Faces & StandBy · Auto-start", HomeSettingsPage.STANDBY, "charger plug launch dock standby"),
    SettingsSearchEntry("Auto-Start on PC Connect", "Faces & StandBy · Auto-start", HomeSettingsPage.STANDBY, "windows pc boot wake launch dock"),
    SettingsSearchEntry("Background Wake Permission", "Faces & StandBy · Auto-start", HomeSettingsPage.STANDBY, "overlay permission display over apps"),
    SettingsSearchEntry("Lock-Screen Notifications", "Faces & StandBy · Auto-start", HomeSettingsPage.STANDBY, "notification permission screen off wake auto start"),
    SettingsSearchEntry("Lock-Screen Wake (Full-Screen)", "Faces & StandBy · Auto-start", HomeSettingsPage.STANDBY, "full screen intent lock screen wake android 14"),
    SettingsSearchEntry("Unrestricted Battery", "Faces & StandBy · Auto-start", HomeSettingsPage.STANDBY, "battery optimization saver background kill overnight"),
    SettingsSearchEntry("Keep Screen On", "Faces & StandBy · Screen & power", HomeSettingsPage.STANDBY, "awake sleep timeout charging always"),
    SettingsSearchEntry("AMOLED Burn-In Protection", "Faces & StandBy · Screen & power", HomeSettingsPage.STANDBY, "oled pixel shift screen protection"),
    SettingsSearchEntry("Clock Format (12h / 24h) & StandBy Clock", "Faces & StandBy · Clock & switching", HomeSettingsPage.STANDBY, "poster clock size auto cycle faces pause"),
    SettingsSearchEntry("Smart Standby Dimming & Dim on PC Lock", "Faces & StandBy · Smart standby dimming", HomeSettingsPage.STANDBY, "inactivity timeout brightness lock idle"),
    SettingsSearchEntry("Storage & Clear Cache", "Faces & StandBy · Storage & cache", HomeSettingsPage.STANDBY, "music videos offline lyrics cache clear"),
    SettingsSearchEntry("Default Dock Screen", "Screens · Default dock screen", HomeSettingsPage.SCREENS, "start on last used default screen"),
    SettingsSearchEntry("Reorder & Hide Screens", "Screens · Active swipe screens", HomeSettingsPage.SCREENS, "drag drop deck stats focus numpad faces music"),
    SettingsSearchEntry("Playback & Volume Controls", "Controls & gestures · Playback", HomeSettingsPage.CONTROLS, "shuffle repeat mute soft fade hardware volume keys"),
    SettingsSearchEntry("Edge Volume & Brightness Swipes", "Controls & gestures · Touch & edge gestures", HomeSettingsPage.CONTROLS, "swipe double tap seek artwork gestures"),
    SettingsSearchEntry("Poster Mode & Haptics", "Controls & gestures · Poster mode", HomeSettingsPage.CONTROLS, "auto poster vibration feedback"),
    SettingsSearchEntry("Connection Mode (Auto / Wireless / Wired)", "Connection · Connection mode", HomeSettingsPage.CONNECTION, "auto wireless wired usb cable adb wifi"),
    SettingsSearchEntry("Copy Connection Info & Diagnostics", "Connection · Status & diagnostics", HomeSettingsPage.CONNECTION, "ip host status protocol clock sync clipboard"),
    SettingsSearchEntry("Check for Updates", "General · App updates", HomeSettingsPage.UPDATES, "update release version apk download latest github"),
    SettingsSearchEntry("Suggest a Feature", "About & support · Feedback & support", HomeSettingsPage.ABOUT, "email idea feedback request"),
    SettingsSearchEntry("Report a Bug / Error", "About & support · Feedback & support", HomeSettingsPage.ABOUT, "bug crash logs email support"),
    SettingsSearchEntry("Reset All Settings", "About & support · Reset", HomeSettingsPage.ABOUT, "factory default restore reset"),
)

@Composable
private fun SolenneSettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val palette = LocalHomePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(modifier = Modifier.size(15.dp)) {
            val sw = 1.5.dp.toPx()
            val r = size.minDimension * 0.34f
            val c = Offset(size.width * 0.42f, size.height * 0.42f)
            drawCircle(
                color = palette.textMuted,
                radius = r,
                center = c,
                style = Stroke(width = sw),
            )
            drawLine(
                color = palette.textMuted,
                start = Offset(c.x + r * 0.72f, c.y + r * 0.72f),
                end = Offset(size.width * 0.90f, size.height * 0.90f),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search settings…",
                    color = palette.textMuted,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 14.sp,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = palette.textPrimary,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 14.sp,
                ),
                cursorBrush = SolidColor(palette.textPrimary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Text(
                text = "×",
                color = palette.textSecondary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onQueryChange("") }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}
