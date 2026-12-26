package com.solenne.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Editorial, zero-background, precision vector Jetpack Compose widgets for Solenne Faces.
 *
 * Craft principles:
 * - Zero heavy cards, zero pills, zero emojis.
 * - True Swiss-instrument vector gauges (battery rings, CPU/GPU/RAM arcs, solar horizon arc,
 *   astronomical moon disc, multi-column hourly forecast, hairline-separated telemetry).
 * - Scales proportionally inside its assigned layout box so nothing clips or collides.
 */
@Composable
internal fun MinimalFaceWidget(
    widgetType: String,
    variant: String,
    tint: Color,
    fontFamily: FontFamily,
    scaleFactor: Float,
    ui: SolenneUiState,
    phoneBatteryPct: Int,
    phoneCharging: Boolean,
    modifier: Modifier = Modifier,
) {
    val cleanType = widgetType.lowercase(Locale.US)
    val cleanVariant = variant.lowercase(Locale.US)

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val boxW = maxWidth
        val boxH = maxHeight
        val s = scaleFactor.coerceIn(0.82f, 1.38f)

        when (cleanType) {
            "weather" -> EditorialWeatherWidget(
                variant = cleanVariant,
                weather = ui.syncedWeather,
                tint = tint,
                fontFamily = fontFamily,
                scale = s,
                boxW = boxW,
                boxH = boxH,
            )
            "battery" -> EditorialBatteryRingsWidget(
                phonePct = phoneBatteryPct,
                phoneCharging = phoneCharging,
                pcPct = ui.systemStats?.batteryPct,
                pcCharging = ui.systemStats?.batteryCharging == true,
                tint = tint,
                fontFamily = fontFamily,
                scale = s,
                boxH = boxH,
            )
            "pc_telemetry", "telemetry", "system" -> EditorialPcTelemetryRingsWidget(
                stats = ui.systemStats,
                tint = tint,
                fontFamily = fontFamily,
                scale = s,
                boxH = boxH,
            )
            "sun", "sunrise" -> EditorialSunHorizonWidget(
                weather = ui.syncedWeather,
                tint = tint,
                fontFamily = fontFamily,
                scale = s,
                boxW = boxW,
                boxH = boxH,
            )
            "moon" -> EditorialMoonPhaseWidget(
                tint = tint,
                fontFamily = fontFamily,
                scale = s,
            )
            "music", "now_playing_art" -> EditorialNowPlayingWidget(
                ui = ui,
                tint = tint,
                fontFamily = fontFamily,
                scale = s,
                boxW = boxW,
            )
            "notifications", "notif" -> EditorialNotificationsWidget(
                unreadCount = ui.notifications.size,
                tint = tint,
                fontFamily = fontFamily,
                scale = s,
            )
        }
    }
}

private fun editorialText(
    color: Color,
    fontSize: TextUnit,
    fontFamily: FontFamily,
    weight: FontWeight = FontWeight.Medium,
    letterSpacing: TextUnit = 0.25.sp,
) = TextStyle(
    color = color,
    fontSize = fontSize,
    fontFamily = fontFamily,
    fontWeight = weight,
    letterSpacing = letterSpacing,
    fontFeatureSettings = "tnum",
    shadow = Shadow(
        color = Color.Black.copy(alpha = 0.62f),
        offset = Offset(0f, 1.5f),
        blurRadius = 7f,
    ),
)

@Composable
private fun HairlineDivider(tint: Color, height: Dp) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(height)
            .background(tint.copy(alpha = 0.24f)),
    )
}

// ═════════════════════════════════════════════════════════════════════════════
// 1. Editorial Weather Widgets (Hourly Strip · Atmospheric Telemetry · Clean Readout)
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun EditorialWeatherWidget(
    variant: String,
    weather: SyncedWeatherInfo?,
    tint: Color,
    fontFamily: FontFamily,
    scale: Float,
    boxW: Dp,
    boxH: Dp,
) {
    if (weather == null || !weather.hasWeather) return
    val isF = weather.weatherUnit.equals("F", ignoreCase = true)
    fun fmtTemp(c: Double): String {
        val v = if (isF) (c * 9.0 / 5.0 + 32.0) else c
        return "${v.roundToInt()}°"
    }

    when (variant) {
        "hourly" -> {
            val maxSlots = if (boxW >= 290.dp) 4 else 3
            val slots = weather.hourly.take(maxSlots)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            ) {
                // Hero current condition block
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WeatherVectorIcon(
                        code = weather.weatherCode,
                        isDay = weather.isDay,
                        tint = tint,
                        size = (24f * scale).coerceIn(19f, 30f).dp,
                    )
                    Column(verticalArrangement = Arrangement.Center) {
                        Text(
                            text = fmtTemp(weather.tempC),
                            style = editorialText(
                                color = tint,
                                fontSize = (20f * scale).coerceIn(16f, 25f).sp,
                                fontFamily = fontFamily,
                                weight = FontWeight.Medium,
                                letterSpacing = (-0.4).sp,
                            ),
                            maxLines = 1,
                        )
                        val sub = weather.condition.takeIf { it.isNotBlank() }
                            ?: "H:${fmtTemp(weather.highC)} L:${fmtTemp(weather.lowC)}"
                        Text(
                            text = sub.uppercase(Locale.US),
                            style = editorialText(
                                color = tint.copy(alpha = 0.68f),
                                fontSize = (8.5f * scale).coerceIn(7.5f, 10.5f).sp,
                                fontFamily = fontFamily,
                                weight = FontWeight.Medium,
                                letterSpacing = 1.1.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (slots.isNotEmpty()) {
                    HairlineDivider(tint = tint, height = (30f * scale).coerceIn(22f, 38f).dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        for (h in slots) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "${h.hour}:00",
                                    style = editorialText(
                                        color = tint.copy(alpha = 0.62f),
                                        fontSize = (9f * scale).coerceIn(8f, 11f).sp,
                                        fontFamily = fontFamily,
                                        weight = FontWeight.Normal,
                                        letterSpacing = 0.3.sp,
                                    ),
                                    maxLines = 1,
                                )
                                WeatherVectorIcon(
                                    code = h.weatherCode,
                                    isDay = h.isDay,
                                    tint = tint.copy(alpha = 0.90f),
                                    size = (15f * scale).coerceIn(13f, 19f).dp,
                                )
                                Text(
                                    text = fmtTemp(h.tempC),
                                    style = editorialText(
                                        color = tint.copy(alpha = 0.96f),
                                        fontSize = (12.5f * scale).coerceIn(10.5f, 15f).sp,
                                        fontFamily = fontFamily,
                                        weight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                } else {
                    HairlineDivider(tint = tint, height = (26f * scale).coerceIn(20f, 32f).dp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "H ${fmtTemp(weather.highC)}  ·  L ${fmtTemp(weather.lowC)}",
                            style = editorialText(
                                color = tint.copy(alpha = 0.88f),
                                fontSize = (11f * scale).coerceIn(9.5f, 13f).sp,
                                fontFamily = fontFamily,
                                weight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = "${weather.humidityPct}% HUM  ·  ${weather.windKmh.roundToInt()} KM/H",
                            style = editorialText(
                                color = tint.copy(alpha = 0.64f),
                                fontSize = (8.5f * scale).coerceIn(7.5f, 10.5f).sp,
                                fontFamily = fontFamily,
                                weight = FontWeight.Medium,
                                letterSpacing = 0.8.sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        "telemetry", "station" -> {
            val showMiniHourly = boxW >= 430.dp && weather.hourly.isNotEmpty()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (showMiniHourly) 16.dp else 18.dp, Alignment.CenterHorizontally),
            ) {
                // Hero Weather Readout (desk-distance legible)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    WeatherVectorIcon(
                        code = weather.weatherCode,
                        isDay = weather.isDay,
                        tint = tint,
                        size = (30f * scale).coerceIn(24f, 38f).dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(
                                text = fmtTemp(weather.tempC),
                                style = editorialText(
                                    color = tint,
                                    fontSize = (25f * scale).coerceIn(20f, 32f).sp,
                                    fontFamily = fontFamily,
                                    weight = FontWeight.Medium,
                                    letterSpacing = (-0.5).sp,
                                ),
                                maxLines = 1,
                            )
                            if (weather.condition.isNotBlank()) {
                                Text(
                                    text = weather.condition.uppercase(Locale.US),
                                    style = editorialText(
                                        color = tint.copy(alpha = 0.76f),
                                        fontSize = (9.5f * scale).coerceIn(8.5f, 12f).sp,
                                        fontFamily = fontFamily,
                                        weight = FontWeight.SemiBold,
                                        letterSpacing = 1.1.sp,
                                    ),
                                    modifier = Modifier.padding(bottom = 3.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = "H:${fmtTemp(weather.highC)}  ·  L:${fmtTemp(weather.lowC)}",
                            style = editorialText(
                                color = tint.copy(alpha = 0.66f),
                                fontSize = (9.5f * scale).coerceIn(8.5f, 12f).sp,
                                fontFamily = fontFamily,
                                weight = FontWeight.Medium,
                                letterSpacing = 0.4.sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }

                HairlineDivider(tint = tint, height = (34f * scale).coerceIn(26f, 42f).dp)

                // Humidity metric
                Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "HUMIDITY",
                        style = editorialText(
                            color = tint.copy(alpha = 0.56f),
                            fontSize = (8.5f * scale).coerceIn(7.5f, 10.5f).sp,
                            fontFamily = fontFamily,
                            weight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp,
                        ),
                        maxLines = 1,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DropletVectorIcon(tint.copy(alpha = 0.85f), (14f * scale).coerceIn(12f, 17f).dp)
                        Text(
                            text = "${weather.humidityPct}%",
                            style = editorialText(
                                color = tint.copy(alpha = 0.96f),
                                fontSize = (14.5f * scale).coerceIn(12f, 18f).sp,
                                fontFamily = fontFamily,
                                weight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }

                HairlineDivider(tint = tint, height = (34f * scale).coerceIn(26f, 42f).dp)

                // Wind metric
                Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "WIND",
                        style = editorialText(
                            color = tint.copy(alpha = 0.56f),
                            fontSize = (8.5f * scale).coerceIn(7.5f, 10.5f).sp,
                            fontFamily = fontFamily,
                            weight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp,
                        ),
                        maxLines = 1,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        WindVectorIcon(tint.copy(alpha = 0.85f), (15f * scale).coerceIn(12f, 18f).dp)
                        Text(
                            text = "${weather.windKmh.roundToInt()} km/h",
                            style = editorialText(
                                color = tint.copy(alpha = 0.96f),
                                fontSize = (14.5f * scale).coerceIn(12f, 18f).sp,
                                fontFamily = fontFamily,
                                weight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }

                if (showMiniHourly) {
                    HairlineDivider(tint = tint, height = (34f * scale).coerceIn(26f, 42f).dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (h in weather.hourly.take(3)) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "${h.hour}:00",
                                    style = editorialText(
                                        color = tint.copy(alpha = 0.60f),
                                        fontSize = (8.5f * scale).coerceIn(7.5f, 10.5f).sp,
                                        fontFamily = fontFamily,
                                        weight = FontWeight.Normal,
                                    ),
                                    maxLines = 1,
                                )
                                WeatherVectorIcon(
                                    code = h.weatherCode,
                                    isDay = h.isDay,
                                    tint = tint.copy(alpha = 0.88f),
                                    size = (14f * scale).coerceIn(12f, 18f).dp,
                                )
                                Text(
                                    text = fmtTemp(h.tempC),
                                    style = editorialText(
                                        color = tint.copy(alpha = 0.95f),
                                        fontSize = (12f * scale).coerceIn(10f, 14.5f).sp,
                                        fontFamily = fontFamily,
                                        weight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        else -> {
            // "minimal" / "pill" — clean floating editorial weather readout (zero box)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                WeatherVectorIcon(
                    code = weather.weatherCode,
                    isDay = weather.isDay,
                    tint = tint,
                    size = (21f * scale).coerceIn(17f, 26f).dp,
                )
                Text(
                    text = fmtTemp(weather.tempC),
                    style = editorialText(
                        color = tint,
                        fontSize = (18.5f * scale).coerceIn(15f, 23f).sp,
                        fontFamily = fontFamily,
                        weight = FontWeight.Medium,
                        letterSpacing = (-0.3).sp,
                    ),
                    maxLines = 1,
                )
                val detail = weather.condition.takeIf { it.isNotBlank() }
                    ?: if (weather.highC != 0.0 || weather.lowC != 0.0) {
                        "H:${fmtTemp(weather.highC)} L:${fmtTemp(weather.lowC)}"
                    } else {
                        ""
                    }
                if (detail.isNotEmpty()) {
                    HairlineDivider(tint = tint, height = (14f * scale).coerceIn(11f, 18f).dp)
                    Text(
                        text = detail.uppercase(Locale.US),
                        style = editorialText(
                            color = tint.copy(alpha = 0.80f),
                            fontSize = (10f * scale).coerceIn(8.5f, 12.5f).sp,
                            fontFamily = fontFamily,
                            weight = FontWeight.Medium,
                            letterSpacing = 1.1.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 2. Editorial Battery Rings Widget (True Floating Circular Progress Gauges)
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun EditorialBatteryRingsWidget(
    phonePct: Int,
    phoneCharging: Boolean,
    pcPct: Int?,
    pcCharging: Boolean,
    tint: Color,
    fontFamily: FontFamily,
    scale: Float,
    boxH: Dp,
) {
    if (phonePct < 0 && pcPct == null) return
    val ringSize = (minOf(boxH.value * 0.72f, 48f * scale)).coerceIn(34f, 54f).dp

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
    ) {
        if (phonePct >= 0) {
            CircularDeviceRing(
                pct = phonePct,
                charging = phoneCharging,
                label = "PHONE",
                isLaptop = false,
                tint = tint,
                fontFamily = fontFamily,
                ringSize = ringSize,
                scale = scale,
            )
        }
        if (pcPct != null) {
            CircularDeviceRing(
                pct = pcPct.coerceIn(0, 100),
                charging = pcCharging,
                label = "PC",
                isLaptop = true,
                tint = tint,
                fontFamily = fontFamily,
                ringSize = ringSize,
                scale = scale,
            )
        }
    }
}

@Composable
private fun CircularDeviceRing(
    pct: Int,
    charging: Boolean,
    label: String,
    isLaptop: Boolean,
    tint: Color,
    fontFamily: FontFamily,
    ringSize: Dp,
    scale: Float,
) {
    val activeColor = when {
        pct <= 18 && !charging -> Color(0xFFFF6B6B)
        charging -> Color(0xFF7CE8B4)
        else -> tint
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sw = (size.minDimension * 0.068f).coerceIn(2.0.dp.toPx(), 3.2.dp.toPx())
                val pad = sw / 2f + 1.dp.toPx()
                val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                val topLeft = Offset(pad, pad)
                // Track ring (open bottom 270 deg)
                drawArc(
                    color = tint.copy(alpha = 0.20f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
                // Active progress arc
                val sweep = (270f * (pct.coerceIn(0, 100) / 100f)).coerceAtLeast(4f)
                drawArc(
                    color = activeColor.copy(alpha = 0.95f),
                    startAngle = 135f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (isLaptop) {
                    LaptopVectorIcon(tint.copy(alpha = 0.85f), (ringSize.value * 0.27f).dp)
                } else {
                    PhoneVectorIcon(tint.copy(alpha = 0.85f), (ringSize.value * 0.27f).dp)
                }
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "$pct",
                    style = editorialText(
                        color = tint,
                        fontSize = (ringSize.value * 0.24f).coerceIn(9.5f, 13.5f).sp,
                        fontFamily = fontFamily,
                        weight = FontWeight.SemiBold,
                        letterSpacing = 0.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
        Text(
            text = if (charging) "$label +" else label,
            style = editorialText(
                color = tint.copy(alpha = 0.62f),
                fontSize = (8f * scale).coerceIn(7f, 9.5f).sp,
                fontFamily = fontFamily,
                weight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
            ),
            maxLines = 1,
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 3. Editorial PC Telemetry Rings (CPU · GPU · RAM Swiss Arc Gauges)
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun EditorialPcTelemetryRingsWidget(
    stats: SystemStatsInfo?,
    tint: Color,
    fontFamily: FontFamily,
    scale: Float,
    boxH: Dp,
) {
    if (stats == null) return
    val ringSize = (minOf(boxH.value * 0.72f, 46f * scale)).coerceIn(34f, 52f).dp

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
    ) {
        TelemetryArcGauge(
            pct = stats.cpuPct.roundToInt().coerceIn(0, 100),
            label = "CPU",
            tint = tint,
            fontFamily = fontFamily,
            ringSize = ringSize,
            scale = scale,
        )
        TelemetryArcGauge(
            pct = stats.gpuPct.roundToInt().coerceIn(0, 100),
            label = "GPU",
            tint = tint,
            fontFamily = fontFamily,
            ringSize = ringSize,
            scale = scale,
        )
        TelemetryArcGauge(
            pct = stats.ramPct.roundToInt().coerceIn(0, 100),
            label = "RAM",
            tint = tint,
            fontFamily = fontFamily,
            ringSize = ringSize,
            scale = scale,
        )
    }
}

@Composable
private fun TelemetryArcGauge(
    pct: Int,
    label: String,
    tint: Color,
    fontFamily: FontFamily,
    ringSize: Dp,
    scale: Float,
) {
    val activeColor = if (pct >= 88) Color(0xFFFF7A7A) else tint
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sw = (size.minDimension * 0.068f).coerceIn(2.0.dp.toPx(), 3.0.dp.toPx())
                val pad = sw / 2f + 1.dp.toPx()
                val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                val topLeft = Offset(pad, pad)
                drawArc(
                    color = tint.copy(alpha = 0.20f),
                    startAngle = 140f,
                    sweepAngle = 260f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
                val sweep = (260f * (pct / 100f)).coerceAtLeast(4f)
                drawArc(
                    color = activeColor.copy(alpha = 0.94f),
                    startAngle = 140f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
            }
            Text(
                text = "$pct%",
                style = editorialText(
                    color = tint,
                    fontSize = (ringSize.value * 0.24f).coerceIn(9.5f, 13f).sp,
                    fontFamily = fontFamily,
                    weight = FontWeight.SemiBold,
                    letterSpacing = 0.sp,
                ),
                maxLines = 1,
            )
        }
        Text(
            text = label,
            style = editorialText(
                color = tint.copy(alpha = 0.64f),
                fontSize = (8f * scale).coerceIn(7f, 9.5f).sp,
                fontFamily = fontFamily,
                weight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
            ),
            maxLines = 1,
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 4. Editorial Solar Horizon Arc Widget (Wide Precision Daylight Trajectory)
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun EditorialSunHorizonWidget(
    weather: SyncedWeatherInfo?,
    tint: Color,
    fontFamily: FontFamily,
    scale: Float,
    boxW: Dp,
    boxH: Dp,
) {
    val rise = weather?.sunrise?.takeIf { it.isNotBlank() } ?: "06:30"
    val set = weather?.sunset?.takeIf { it.isNotBlank() } ?: "18:30"
    val isDay = weather?.isDay ?: (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 6..18)
    val prog = computeSunProgress(rise, set, isDay).toFloat().coerceIn(0f, 1f)

    val arcW = minOf(boxW.value * 0.86f, 168f * scale).coerceIn(112f, 210f).dp
    val arcH = minOf(boxH.value * 0.56f, 44f * scale).coerceIn(28f, 54f).dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.size(width = arcW, height = arcH)) {
            val w = size.width
            val h = size.height
            val horizonY = h * 0.86f
            val padX = w * 0.08f
            val spanW = w - padX * 2f
            val radiusY = h * 0.72f

            // Subtle dashed horizon line
            drawLine(
                color = tint.copy(alpha = 0.28f),
                start = Offset(0f, horizonY),
                end = Offset(w, horizonY),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
            )

            // Remaining full arc (subtle)
            val arcTopLeft = Offset(padX, horizonY - radiusY)
            val arcSize = Size(spanW, radiusY * 2f)
            drawArc(
                color = tint.copy(alpha = 0.24f),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
            )

            // Traversed daylight arc (crisp)
            if (prog > 0.01f) {
                drawArc(
                    color = tint.copy(alpha = 0.92f),
                    startAngle = 180f,
                    sweepAngle = 180f * prog,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Horizon endpoint ticks
            drawCircle(tint.copy(alpha = 0.45f), 2.dp.toPx(), Offset(padX, horizonY))
            drawCircle(tint.copy(alpha = 0.45f), 2.dp.toPx(), Offset(w - padX, horizonY))

            // Sun position halo + crisp dot
            val rad = PI * (1.0 - prog.toDouble())
            val sx = (w * 0.5f) + (spanW * 0.5f) * cos(rad).toFloat()
            val sy = horizonY - radiusY * sin(rad).toFloat()
            drawCircle(
                color = tint.copy(alpha = 0.24f),
                radius = 6.5.dp.toPx(),
                center = Offset(sx, sy),
            )
            drawCircle(
                color = tint,
                radius = 3.2.dp.toPx(),
                center = Offset(sx, sy),
            )
        }

        Row(
            modifier = Modifier.width(arcW),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "↑ $rise",
                style = editorialText(
                    color = tint.copy(alpha = 0.84f),
                    fontSize = (9.5f * scale).coerceIn(8.5f, 11.5f).sp,
                    fontFamily = fontFamily,
                    weight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Text(
                text = if (isDay) "DAYLIGHT" else "NIGHT",
                style = editorialText(
                    color = tint.copy(alpha = 0.52f),
                    fontSize = (7.5f * scale).coerceIn(7f, 9f).sp,
                    fontFamily = fontFamily,
                    weight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                ),
                maxLines = 1,
            )
            Text(
                text = "↓ $set",
                style = editorialText(
                    color = tint.copy(alpha = 0.84f),
                    fontSize = (9.5f * scale).coerceIn(8.5f, 11.5f).sp,
                    fontFamily = fontFamily,
                    weight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 5. Editorial Moon Phase Widget (Astronomical Phase Disc + Label)
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun EditorialMoonPhaseWidget(
    tint: Color,
    fontFamily: FontFamily,
    scale: Float,
) {
    val now = System.currentTimeMillis()
    val synodic = 29.53058867
    val knownNewMoonMs = 947182440000L
    val ageDays = (((now - knownNewMoonMs) / 86_400_000.0) % synodic + synodic) % synodic
    val frac = ageDays / synodic
    val illum = ((1.0 - cos(frac * 2.0 * PI)) * 50.0).roundToInt().coerceIn(0, 100)
    val phaseName = when {
        frac < 0.03 || frac > 0.97 -> "NEW MOON"
        frac < 0.22 -> "WAXING CRESCENT"
        frac < 0.28 -> "FIRST QUARTER"
        frac < 0.47 -> "WAXING GIBBOUS"
        frac < 0.53 -> "FULL MOON"
        frac < 0.72 -> "WANING GIBBOUS"
        frac < 0.78 -> "LAST QUARTER"
        else -> "WANING CRESCENT"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        MoonVectorIcon(tint, (22f * scale).coerceIn(18f, 28f).dp)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "$illum%",
                style = editorialText(
                    color = tint,
                    fontSize = (14.5f * scale).coerceIn(12f, 18f).sp,
                    fontFamily = fontFamily,
                    weight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Text(
                text = phaseName,
                style = editorialText(
                    color = tint.copy(alpha = 0.64f),
                    fontSize = (8f * scale).coerceIn(7f, 10f).sp,
                    fontFamily = fontFamily,
                    weight = FontWeight.SemiBold,
                    letterSpacing = 1.1.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 6. Editorial Floating Now Playing Strip (Zero heavy card, crisp cover + bars)
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun EditorialNowPlayingWidget(
    ui: SolenneUiState,
    tint: Color,
    fontFamily: FontFamily,
    scale: Float,
    boxW: Dp,
) {
    val track = ui.track ?: return
    val title = track.title.trim()
    if (title.isBlank()) return
    val artist = track.artist.trim()
    val art = ui.displayArt
    val isPlaying = ui.playback.state == "playing"
    val thumbSize = (32f * scale).coerceIn(26f, 40f).dp

    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        // Crisp rounded-square artwork thumbnail (not a pill)
        if (art != null) {
            Image(
                bitmap = art.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(thumbSize)
                    .clip(RoundedCornerShape(5.dp))
                    .border(0.8.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(5.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(5.dp)),
                contentAlignment = Alignment.Center,
            ) {
                MusicWaveVectorIcon(tint.copy(alpha = 0.85f), thumbSize * 0.55f, isPlaying)
            }
        }

        Column(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = editorialText(
                    color = tint,
                    fontSize = (12.5f * scale).coerceIn(10.5f, 15.5f).sp,
                    fontFamily = fontFamily,
                    weight = FontWeight.SemiBold,
                    letterSpacing = 0.1.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.isNotBlank()) {
                Text(
                    text = artist,
                    style = editorialText(
                        color = tint.copy(alpha = 0.72f),
                        fontSize = (10f * scale).coerceIn(8.5f, 12.5f).sp,
                        fontFamily = fontFamily,
                        weight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (boxW >= 160.dp) {
            MusicWaveVectorIcon(
                tint = tint.copy(alpha = if (isPlaying) 0.88f else 0.42f),
                size = (15f * scale).coerceIn(12f, 18f).dp,
                active = isPlaying,
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 7. Editorial Notifications Counter (hidden when 0)
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun EditorialNotificationsWidget(
    unreadCount: Int,
    tint: Color,
    fontFamily: FontFamily,
    scale: Float,
) {
    if (unreadCount <= 0) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        BellVectorIcon(tint.copy(alpha = 0.90f), (16f * scale).coerceIn(13f, 20f).dp)
        Text(
            text = "$unreadCount",
            style = editorialText(
                color = tint.copy(alpha = 0.94f),
                fontSize = (13f * scale).coerceIn(11f, 16f).sp,
                fontFamily = fontFamily,
                weight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Precision Stroke-Vector Icons (Zero raster assets, zero emojis)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun WeatherVectorIcon(code: Int, isDay: Boolean, tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = (this.size.minDimension * 0.088f).coerceIn(1.3.dp.toPx(), 2.2.dp.toPx())
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when {
            code == 0 || code == 1 -> {
                if (isDay) drawSun(tint, stroke, center, this.size.minDimension * 0.24f)
                else drawCrescentMoon(tint, stroke)
            }
            code == 2 -> {
                if (isDay) {
                    drawSun(
                        tint.copy(alpha = 0.85f),
                        stroke,
                        Offset(this.size.width * 0.34f, this.size.height * 0.34f),
                        this.size.minDimension * 0.14f,
                    )
                }
                drawCloud(tint, stroke, offsetY = this.size.height * 0.12f, scale = 0.82f)
            }
            code == 3 -> drawCloud(tint, stroke, offsetY = 0f, scale = 0.92f)
            code in 45..48 -> {
                val w = this.size.width
                val h = this.size.height
                drawLine(tint, Offset(w * 0.14f, h * 0.32f), Offset(w * 0.84f, h * 0.32f), sw, StrokeCap.Round)
                drawLine(tint.copy(alpha = 0.82f), Offset(w * 0.10f, h * 0.52f), Offset(w * 0.78f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(tint.copy(alpha = 0.64f), Offset(w * 0.20f, h * 0.72f), Offset(w * 0.88f, h * 0.72f), sw, StrokeCap.Round)
            }
            code >= 95 -> {
                drawCloud(tint, stroke, offsetY = -this.size.height * 0.12f, scale = 0.82f)
                val w = this.size.width
                val h = this.size.height
                val bolt = Path().apply {
                    moveTo(w * 0.54f, h * 0.54f)
                    lineTo(w * 0.43f, h * 0.73f)
                    lineTo(w * 0.54f, h * 0.73f)
                    lineTo(w * 0.45f, h * 0.94f)
                }
                drawPath(bolt, tint, style = stroke)
            }
            code in 71..77 || code in 85..86 -> {
                drawCloud(tint, stroke, offsetY = -this.size.height * 0.12f, scale = 0.82f)
                val w = this.size.width
                val h = this.size.height
                drawCircle(tint, sw * 0.65f, Offset(w * 0.34f, h * 0.78f))
                drawCircle(tint, sw * 0.65f, Offset(w * 0.52f, h * 0.86f))
                drawCircle(tint, sw * 0.65f, Offset(w * 0.68f, h * 0.78f))
            }
            else -> {
                drawCloud(tint, stroke, offsetY = -this.size.height * 0.12f, scale = 0.82f)
                val w = this.size.width
                val h = this.size.height
                drawLine(tint, Offset(w * 0.36f, h * 0.68f), Offset(w * 0.30f, h * 0.88f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.54f, h * 0.70f), Offset(w * 0.48f, h * 0.90f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.70f, h * 0.68f), Offset(w * 0.64f, h * 0.88f), sw, StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawSun(tint: Color, stroke: Stroke, center: Offset, radius: Float) {
    drawCircle(color = tint, radius = radius, center = center, style = stroke)
    val r1 = radius * 1.45f
    val r2 = radius * 1.90f
    for (i in 0 until 8) {
        val a = (i * 45.0) * PI / 180.0
        val dx = cos(a).toFloat()
        val dy = sin(a).toFloat()
        drawLine(
            color = tint,
            start = Offset(center.x + dx * r1, center.y + dy * r1),
            end = Offset(center.x + dx * r2, center.y + dy * r2),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawCloud(tint: Color, stroke: Stroke, offsetY: Float, scale: Float) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.54f + offsetY
    val s = minOf(w, h) * scale
    val path = Path().apply {
        moveTo(cx - s * 0.30f, cy + s * 0.18f)
        lineTo(cx + s * 0.30f, cy + s * 0.18f)
        cubicTo(
            cx + s * 0.46f, cy + s * 0.18f,
            cx + s * 0.46f, cy - s * 0.08f,
            cx + s * 0.28f, cy - s * 0.09f,
        )
        cubicTo(
            cx + s * 0.25f, cy - s * 0.30f,
            cx - s * 0.04f, cy - s * 0.34f,
            cx - s * 0.14f, cy - s * 0.14f,
        )
        cubicTo(
            cx - s * 0.38f, cy - s * 0.16f,
            cx - s * 0.46f, cy + s * 0.18f,
            cx - s * 0.30f, cy + s * 0.18f,
        )
        close()
    }
    drawPath(path, tint, style = stroke)
}

private fun DrawScope.drawCrescentMoon(tint: Color, stroke: Stroke) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(w * 0.62f, h * 0.18f)
        cubicTo(w * 0.34f, h * 0.22f, w * 0.24f, h * 0.56f, w * 0.44f, h * 0.76f)
        cubicTo(w * 0.56f, h * 0.86f, w * 0.74f, h * 0.84f, w * 0.84f, h * 0.72f)
        cubicTo(w * 0.64f, h * 0.74f, w * 0.48f, h * 0.58f, w * 0.50f, h * 0.38f)
        cubicTo(w * 0.52f, h * 0.28f, w * 0.56f, h * 0.22f, w * 0.62f, h * 0.18f)
        close()
    }
    drawPath(path, tint, style = stroke)
}

@Composable
private fun MoonVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = (this.size.minDimension * 0.09f).coerceIn(1.2.dp.toPx(), 2.0.dp.toPx())
        drawCrescentMoon(tint, Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun PhoneVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 1.25.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.24f, h * 0.10f),
            size = Size(w * 0.52f, h * 0.80f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = sw),
        )
        drawLine(
            color = tint.copy(alpha = 0.75f),
            start = Offset(w * 0.42f, h * 0.78f),
            end = Offset(w * 0.58f, h * 0.78f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun LaptopVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 1.25.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.16f, h * 0.20f),
            size = Size(w * 0.68f, h * 0.48f),
            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
            style = Stroke(width = sw),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.06f, h * 0.78f),
            end = Offset(w * 0.94f, h * 0.78f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun DropletVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 1.3.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            cubicTo(w * 0.78f, h * 0.48f, w * 0.80f, h * 0.84f, w * 0.50f, h * 0.86f)
            cubicTo(w * 0.20f, h * 0.84f, w * 0.22f, h * 0.48f, w * 0.50f, h * 0.14f)
            close()
        }
        drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun WindVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 1.3.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawLine(tint, Offset(w * 0.12f, h * 0.34f), Offset(w * 0.72f, h * 0.34f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.18f, h * 0.54f), Offset(w * 0.88f, h * 0.54f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, h * 0.74f), Offset(w * 0.58f, h * 0.74f), sw, StrokeCap.Round)
    }
}

@Composable
private fun MusicWaveVectorIcon(tint: Color, size: Dp, active: Boolean) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 1.7.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val h1 = if (active) 0.55f else 0.32f
        val h2 = if (active) 0.84f else 0.44f
        val h3 = if (active) 0.62f else 0.34f
        drawLine(tint, Offset(w * 0.22f, h * (0.5f - h1 / 2f)), Offset(w * 0.22f, h * (0.5f + h1 / 2f)), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.50f, h * (0.5f - h2 / 2f)), Offset(w * 0.50f, h * (0.5f + h2 / 2f)), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.78f, h * (0.5f - h3 / 2f)), Offset(w * 0.78f, h * (0.5f + h3 / 2f)), sw, StrokeCap.Round)
    }
}

@Composable
private fun BellVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 1.3.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.72f)
            lineTo(w * 0.78f, h * 0.72f)
            lineTo(w * 0.72f, h * 0.58f)
            cubicTo(w * 0.72f, h * 0.26f, w * 0.28f, h * 0.26f, w * 0.28f, h * 0.58f)
            close()
        }
        drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(w * 0.44f, h * 0.84f), Offset(w * 0.56f, h * 0.84f), sw, StrokeCap.Round)
    }
}
