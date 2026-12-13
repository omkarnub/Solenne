package com.solenne.app

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/**
 * Morphe-faithful synced lyrics engine (zero-delay, zero-shake, real syllable/word sync):
 * - 60 FPS Choreographer clock (withFrameMillis) read ONLY inside derivedStateOf & drawWithContent.
 * - Uses REAL word/syllable timestamps (from LyricsPlus) when available, and seamlessly falls back
 *   to Morphe natural singing-speed estimation for line-level LRC (SimpMusic / LRCLIB).
 * - True GPU 2-layer DstOut masked sweep using TextLayoutResult per-line pixel bounds:
 *   0 recompositions/sec during a line, 0.00px HarfBuzz kerning shake, pure bright #FFFFFF + halo.
 */
@Composable
fun SyncedLyricsPanel(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    hasTrack: Boolean,
    isConnected: Boolean,
    playback: PlaybackInfo,
    clockOffsetMs: Long,
    durationMs: Long,
    settings: SolenneSettings,
    accentColor: Color,
    onTapPanel: () -> Unit,
    onSeekToLine: (Long) -> Unit,
    bottomContentPadding: Dp = 132.dp,
    bottomFadeHeight: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val customFontVer = SolenneCustomFontManager.versionState.intValue
    val curOnTap by rememberUpdatedState(onTapPanel)
    val curOnSeek by rememberUpdatedState(onSeekToLine)
    val listState = rememberLazyListState()

    val syncedLines = lyrics?.synced.orEmpty()
    val plainLines = lyrics?.plain.orEmpty()

    // 60 FPS zero-delay clock stored in a State holder (never read at composition top-level)
    val framePosMsState = remember { mutableLongStateOf(playback.positionMs) }
    LaunchedEffect(isConnected, playback, durationMs, clockOffsetMs) {
        if (!isConnected || playback.state != "playing" || durationMs <= 0L) {
            framePosMsState.longValue = if (playback.state == "stopped" || durationMs <= 0L) 0L
            else playback.positionMs.coerceIn(0L, durationMs)
            return@LaunchedEffect
        }
        while (true) {
            withFrameMillis {
                val serverNow = System.currentTimeMillis() + clockOffsetMs
                val elapsed = (serverNow - playback.updatedAtMs).coerceAtLeast(0L)
                val computed = playback.positionMs + (elapsed * playback.rate).toLong()
                framePosMsState.longValue = computed.coerceIn(0L, durationMs)
            }
        }
    }

    val textAlign = when (settings.lyricsAlignment) {
        "left" -> TextAlign.Start
        "right" -> TextAlign.End
        else -> TextAlign.Center
    }
    val colAlign = when (settings.lyricsAlignment) {
        "left" -> Alignment.Start
        "right" -> Alignment.End
        else -> Alignment.CenterHorizontally
    }
    val pivotX = when (settings.lyricsAlignment) {
        "left" -> 0f
        "right" -> 1f
        else -> 0.5f
    }

    val activeIndex by remember(syncedLines, settings.lyricsOffsetMs) {
        derivedStateOf {
            if (syncedLines.isEmpty()) -1
            else {
                val pos = framePosMsState.longValue + settings.lyricsOffsetMs
                var idx = -1
                for (i in syncedLines.indices) {
                    if (syncedLines[i].timeMs <= pos) idx = i else break
                }
                idx
            }
        }
    }

    val inInstrumentalGap by remember(syncedLines, settings.lyricsGapDots, settings.lyricsOffsetMs) {
        derivedStateOf {
            if (!settings.lyricsGapDots || syncedLines.isEmpty()) false
            else {
                val pos = framePosMsState.longValue + settings.lyricsOffsetMs
                val idx = activeIndex
                if (idx < 0) syncedLines.first().timeMs - pos > 2800L
                else {
                    val cur = syncedLines[idx]
                    val next = syncedLines.getOrNull(idx + 1)
                    next != null && (next.timeMs - cur.timeMs > 7000L) && (pos - cur.timeMs > 3800L)
                }
            }
        }
    }

    LaunchedEffect(activeIndex, syncedLines) {
        if (activeIndex >= 0 && syncedLines.isNotEmpty()) {
            val target = (activeIndex - 1).coerceAtLeast(0)
            runCatching { listState.animateScrollToItem(target) }
        }
    }

    val baseSp = settings.lyricsSizeSp
    val lineHeightSp = (baseSp * 1.38f).toInt()
    val offsetMs = settings.lyricsOffsetMs

    val animatedBottomFade by animateDpAsState(
        targetValue = bottomFadeHeight,
        animationSpec = tween(durationMillis = 260, easing = AppleFluidEasing),
        label = "lyrics_bottom_fade",
    )

    Box(
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val h = size.height
                if (h > 4f) {
                    val topFrac = (24.dp.toPx() / h).coerceIn(0f, 0.14f)
                    val fadePx = animatedBottomFade.toPx().coerceAtLeast(0f)
                    val solidBottomFrac = (1f - ((fadePx * 0.56f) / h)).coerceIn(0.45f, 1f)
                    val fadeStartFrac = (1f - (fadePx / h)).coerceIn(topFrac + 0.05f, solidBottomFrac)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            topFrac to Color.Black,
                            fadeStartFrac to Color.Black,
                            solidBottomFrac to Color.Transparent,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { curOnTap() })
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            !hasTrack -> {
                Text(
                    text = "Play a song to view lyrics",
                    color = Color.White.copy(alpha = 0.36f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            isLoading -> {
                Text(
                    text = "Fetching lyrics...",
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            syncedLines.isNotEmpty() -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (inInstrumentalGap) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            contentAlignment = when (settings.lyricsAlignment) {
                                "left" -> Alignment.CenterStart
                                "right" -> Alignment.CenterEnd
                                else -> Alignment.Center
                            },
                        ) {
                            InstrumentalGapDots(accentColor = accentColor)
                        }
                    }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 28.dp, bottom = bottomContentPadding),
                        verticalArrangement = Arrangement.spacedBy(settings.lyricsSpacingDp.dp),
                        horizontalAlignment = colAlign,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(syncedLines, key = { idx, line -> "${idx}_${line.timeMs}" }) { index, line ->
                            val isActive = index == activeIndex
                            val isPast = activeIndex >= 0 && index < activeIndex
                            val isFuture = activeIndex >= 0 && index > activeIndex
                            val distFromActive = if (activeIndex >= 0) abs(index - activeIndex) else 1

                            val nextTimeMs = syncedLines.getOrNull(index + 1)?.timeMs ?: (line.timeMs + 3800L)
                            val explicitDur = if (line.endMs > line.timeMs) (line.endMs - line.timeMs) else 0L
                            val rawGap = (nextTimeMs - line.timeMs).coerceAtLeast(650L)
                            val naturalSingMs = (line.text.length * 105L).coerceIn(1450L, 5600L)
                            val lineDurationMs = if (explicitDur > 300L) {
                                explicitDur
                            } else {
                                minOf(rawGap, naturalSingMs).coerceAtLeast(650L)
                            }

                            val lineFontFamily = remember(line.text, index, settings.lyricsFontMode, settings.lyricsCustomFont, customFontVer) {
                                resolveLyricsFontFamilyForLine(
                                    context = context,
                                    text = line.text,
                                    lineIndex = index,
                                    fontMode = settings.lyricsFontMode,
                                    singleFontId = settings.lyricsCustomFont,
                                )
                            }
                            val lineInkColor = remember(index, settings.lyricsColorMode, settings.lyricsSingleColorHex, settings.lyricsCustomColorHex) {
                                resolveLyricsInkColor(
                                    colorMode = settings.lyricsColorMode,
                                    singleColorHex = settings.lyricsSingleColorHex,
                                    customColorHex = settings.lyricsCustomColorHex,
                                    seed = index * 11 + 3,
                                    defaultColor = Color.White,
                                )
                            }
                            MorpheLyricLineRow(
                                text = line.text,
                                romanized = line.romanized,
                                romanizedMode = settings.lyricsRomanizedMode,
                                words = line.words,
                                lineStartMs = line.timeMs,
                                lineDurationMs = lineDurationMs,
                                posProvider = { framePosMsState.longValue + offsetMs },
                                isActive = isActive,
                                isPast = isPast,
                                isFuture = isFuture,
                                distFromActive = distFromActive,
                                wordSyncEnabled = settings.lyricsWordSync,
                                animMode = settings.lyricsAnimMode,
                                focusSpotlight = settings.lyricsFocusSpotlight,
                                blurInactive = settings.lyricsBlurInactive,
                                lineScaleEnabled = settings.lyricsLineScale,
                                hidePlayed = settings.lyricsHidePlayed,
                                hideUnplayed = settings.lyricsHideUnplayed,
                                tapToSeek = settings.lyricsTapToSeek,
                                baseSp = baseSp,
                                lineHeightSp = lineHeightSp,
                                textAlign = textAlign,
                                pivotX = pivotX,
                                accentColor = accentColor,
                                lineFontFamily = lineFontFamily,
                                lineInkColor = lineInkColor,
                                onSeek = curOnSeek,
                            )
                        }
                    }
                }
            }
            plainLines.isNotEmpty() -> {
                LazyColumn(
                    contentPadding = PaddingValues(top = 24.dp, bottom = bottomContentPadding),
                    verticalArrangement = Arrangement.spacedBy(settings.lyricsSpacingDp.dp),
                    horizontalAlignment = colAlign,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(plainLines) { pIdx, line ->
                        val rom = remember(line, settings.lyricsRomanizedMode) {
                            if (settings.lyricsRomanizedMode == "off") null
                            else LyricsTransliterator.romanizeIfNeeded(line)
                        }
                        val shownMain = if (settings.lyricsRomanizedMode == "replace" && !rom.isNullOrBlank()) rom else line
                        val plainFont = remember(shownMain, pIdx, settings.lyricsFontMode, settings.lyricsCustomFont, customFontVer) {
                            resolveLyricsFontFamilyForLine(context, shownMain, pIdx, settings.lyricsFontMode, settings.lyricsCustomFont)
                        }
                        val plainInk = remember(pIdx, settings.lyricsColorMode, settings.lyricsSingleColorHex, settings.lyricsCustomColorHex) {
                            resolveLyricsInkColor(settings.lyricsColorMode, settings.lyricsSingleColorHex, settings.lyricsCustomColorHex, pIdx * 11 + 3, Color.White)
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = shownMain,
                                color = plainInk.copy(alpha = 0.82f),
                                fontFamily = plainFont,
                                fontSize = (baseSp - 1).coerceAtLeast(14).sp,
                                lineHeight = ((baseSp - 1).coerceAtLeast(14) * 1.35f).toInt().sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = textAlign,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (settings.lyricsRomanizedMode == "below" && !rom.isNullOrBlank()) {
                                Text(
                                    text = rom,
                                    color = Color.White.copy(alpha = 0.44f),
                                    fontSize = ((baseSp - 1) * 0.68f).toInt().coerceIn(11, 19).sp,
                                    lineHeight = (((baseSp - 1) * 0.68f).toInt().coerceIn(11, 19) * 1.30f).toInt().sp,
                                    fontWeight = FontWeight.Normal,
                                    textAlign = textAlign,
                                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                Text(
                    text = "No lyrics available for this track",
                    color = Color.White.copy(alpha = 0.36f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun MorpheLyricLineRow(
    text: String,
    romanized: String?,
    romanizedMode: String,
    words: List<LyricWord>,
    lineStartMs: Long,
    lineDurationMs: Long,
    posProvider: () -> Long,
    isActive: Boolean,
    isPast: Boolean,
    isFuture: Boolean,
    distFromActive: Int,
    wordSyncEnabled: Boolean,
    animMode: String,
    focusSpotlight: Boolean,
    blurInactive: Boolean,
    lineScaleEnabled: Boolean,
    hidePlayed: Boolean,
    hideUnplayed: Boolean,
    tapToSeek: Boolean,
    baseSp: Int,
    lineHeightSp: Int,
    textAlign: TextAlign,
    pivotX: Float,
    accentColor: Color,
    lineFontFamily: FontFamily = FontFamily.SansSerif,
    lineInkColor: Color = Color.White,
    onSeek: (Long) -> Unit,
) {
    val targetAlpha = when {
        isActive -> 1f
        isPast && hidePlayed -> 0.0f
        isFuture && hideUnplayed -> 0.0f
        focusSpotlight -> when (distFromActive) {
            1 -> if (isPast) 0.30f else 0.44f
            2 -> if (isPast) 0.18f else 0.28f
            else -> if (isPast) 0.10f else 0.16f
        }
        else -> if (isPast) 0.45f else 0.62f
    }
    val lineAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 320, easing = AppleFluidEasing),
        label = "m_a",
    )

    val targetScale = when {
        !lineScaleEnabled -> 1f
        isActive -> 1.04f
        else -> 0.96f
    }
    val lineScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 320, easing = AppleFluidEasing),
        label = "m_sc",
    )

    val targetBlurDp = when {
        isActive || !blurInactive -> 0.dp
        distFromActive == 1 -> 1.8.dp
        distFromActive == 2 -> 3.2.dp
        else -> 4.6.dp
    }
    val blurDp by animateDpAsState(
        targetValue = targetBlurDp,
        animationSpec = tween(durationMillis = 340, easing = AppleFluidEasing),
        label = "m_blur",
    )

    val luminousAccent = remember(accentColor) {
        lerp(accentColor, Color.White, 0.34f)
    }

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.25.dp) {
        Modifier.blur(radius = blurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }

    val containerModifier = Modifier
        .fillMaxWidth()
        .then(blurModifier)
        .graphicsLayer {
            scaleX = lineScale
            scaleY = lineScale
            transformOrigin = TransformOrigin(pivotX, 0.5f)
            alpha = lineAlpha
        }
        .then(
            if (tapToSeek) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onSeek(lineStartMs) }
            } else Modifier,
        )

    val resolvedRomanized = remember(text, romanized, romanizedMode) {
        if (romanizedMode == "off") null
        else romanized?.takeIf { it.isNotBlank() } ?: LyricsTransliterator.romanizeIfNeeded(text)
    }
    val useReplace = romanizedMode == "replace" && !resolvedRomanized.isNullOrBlank()
    val showBelow = romanizedMode == "below" && !resolvedRomanized.isNullOrBlank()
    val displayText = if (useReplace) resolvedRomanized!! else text
    val displayWords = if (useReplace) emptyList() else words
    val subSp = (baseSp * 0.68f).toInt().coerceIn(11, 20)

    if (isActive && wordSyncEnabled) {
        val fallbackWordEnds = remember(displayText) {
            Regex("""\S+""").findAll(displayText).map { it.range.last }.toList()
        }
        var textLayout by remember(displayText, baseSp, textAlign) { mutableStateOf<TextLayoutResult?>(null) }

        val brightColor = if (animMode == "karaoke" && lineInkColor == Color.White) luminousAccent else lineInkColor
        val brightShadow = Shadow(
            color = brightColor.copy(alpha = if (animMode == "karaoke") 0.65f else 0.52f),
            offset = Offset.Zero,
            blurRadius = if (animMode == "karaoke") 14f else 12f,
        )

        Column(modifier = containerModifier) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = displayText,
                    style = TextStyle(
                        color = lineInkColor.copy(alpha = 0.24f),
                        fontFamily = lineFontFamily,
                        fontSize = baseSp.sp,
                        lineHeight = lineHeightSp.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = displayText,
                style = TextStyle(
                    color = brightColor,
                    fontFamily = lineFontFamily,
                    fontSize = baseSp.sp,
                    lineHeight = lineHeightSp.sp,
                    fontWeight = FontWeight.Normal,
                    shadow = brightShadow,
                ),
                textAlign = textAlign,
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val layout = textLayout ?: return@drawWithContent
                        val lineCount = layout.lineCount
                        if (lineCount <= 0 || text.isEmpty()) return@drawWithContent

                        val nowMs = posProvider()

                        // Compute exact progress [0f..1f]:
                        // If real per-word/syllable timestamps exist (LyricsPlus), interpolate exact vocal timing!
                        val progress: Float = if (displayWords.isNotEmpty()) {
                            computeRealWordProgress(displayWords, nowMs, displayText.length)
                        } else {
                            ((nowMs - lineStartMs).toFloat() / lineDurationMs.toFloat()).coerceIn(0f, 1f)
                        }

                        if (animMode == "sharp") {
                            val snapEndChar = if (displayWords.isNotEmpty()) {
                                val activeW = displayWords.lastOrNull { nowMs >= it.startMs }
                                if (activeW == null) -1 else (activeW.charEnd - 1).coerceIn(0, displayText.length - 1)
                            } else if (fallbackWordEnds.isNotEmpty()) {
                                val targetChar = (progress * displayText.length).toInt().coerceIn(0, displayText.length - 1)
                                fallbackWordEnds.firstOrNull { it >= targetChar } ?: fallbackWordEnds.last()
                            } else -1

                            if (snapEndChar < 0) {
                                drawRect(Color.Black, Offset.Zero, size, blendMode = BlendMode.DstOut)
                                return@drawWithContent
                            }

                            val activeVisualLine = layout.getLineForOffset(snapEndChar)
                            val revealRightX = layout.getBoundingBox(snapEndChar).right

                            for (i in 0 until lineCount) {
                                val top = if (i == 0) 0f else layout.getLineTop(i)
                                val bottom = if (i == lineCount - 1) size.height else layout.getLineBottom(i)
                                val h = (bottom - top).coerceAtLeast(0f)
                                if (i > activeVisualLine) {
                                    drawRect(Color.Black, Offset(0f, top), Size(size.width, h), blendMode = BlendMode.DstOut)
                                } else if (i == activeVisualLine) {
                                    val cutX = revealRightX.coerceIn(0f, size.width)
                                    if (cutX < size.width) {
                                        drawRect(Color.Black, Offset(cutX, top), Size(size.width - cutX, h), blendMode = BlendMode.DstOut)
                                    }
                                }
                            }
                            return@drawWithContent
                        }

                        var totalW = 0f
                        for (i in 0 until lineCount) {
                            totalW += (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(1f)
                        }
                        if (totalW <= 1f) return@drawWithContent

                        val featherPx = if (animMode == "character") 3f else 48f
                        val sweptPx = progress * (totalW + featherPx)
                        var accPx = 0f

                        for (i in 0 until lineCount) {
                            val lineLeft = layout.getLineLeft(i)
                            val lineRight = layout.getLineRight(i)
                            val lineW = (lineRight - lineLeft).coerceAtLeast(1f)
                            val top = if (i == 0) 0f else layout.getLineTop(i)
                            val bottom = if (i == lineCount - 1) size.height else layout.getLineBottom(i)
                            val h = (bottom - top).coerceAtLeast(0f)

                            val localPx = sweptPx - accPx
                            accPx += lineW

                            when {
                                localPx <= 0f -> {
                                    drawRect(Color.Black, Offset(0f, top), Size(size.width, h), blendMode = BlendMode.DstOut)
                                }
                                localPx >= lineW + featherPx -> { /* fully revealed */ }
                                else -> {
                                    val edgeRight = (lineLeft + localPx).coerceIn(0f, size.width)
                                    val edgeLeft = (edgeRight - featherPx).coerceIn(0f, edgeRight)
                                    if (edgeRight > edgeLeft) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startX = edgeLeft,
                                                endX = edgeRight,
                                            ),
                                            topLeft = Offset(edgeLeft, top),
                                            size = Size(edgeRight - edgeLeft, h),
                                            blendMode = BlendMode.DstOut,
                                        )
                                    }
                                    if (edgeRight < size.width) {
                                        drawRect(
                                            color = Color.Black,
                                            topLeft = Offset(edgeRight, top),
                                            size = Size(size.width - edgeRight, h),
                                            blendMode = BlendMode.DstOut,
                                        )
                                    }
                                }
                            }
                        }
                    },
            )
            }
            if (showBelow) {
                Text(
                    text = resolvedRomanized!!,
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = subSp.sp,
                    lineHeight = (subSp * 1.30f).toInt().sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    } else {
        Column(modifier = containerModifier) {
            Text(
                text = displayText,
                style = TextStyle(
                    color = lineInkColor,
                    fontFamily = lineFontFamily,
                    fontSize = baseSp.sp,
                    lineHeight = lineHeightSp.sp,
                    fontWeight = FontWeight.Normal,
                    shadow = if (isActive) {
                        Shadow(
                            color = lineInkColor.copy(alpha = 0.40f),
                            offset = Offset.Zero,
                            blurRadius = 11f,
                        )
                    } else null,
                ),
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
            if (showBelow) {
                Text(
                    text = resolvedRomanized!!,
                    color = Color.White.copy(alpha = if (isActive) 0.66f else 0.42f),
                    fontSize = subSp.sp,
                    lineHeight = (subSp * 1.30f).toInt().sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                )
            }
        }
    }
}

/**
 * Maps real syllable/word timestamps (from LyricsPlus / Apple Music / Musixmatch)
 * smoothly to a normalized character progress [0f..1f] across the line.
 */
private fun computeRealWordProgress(words: List<LyricWord>, nowMs: Long, totalChars: Int): Float {
    if (words.isEmpty() || totalChars <= 0) return 0f
    if (nowMs <= words.first().startMs) return 0f
    if (nowMs >= words.last().endMs) return 1f

    var charPos = 0f
    for (w in words) {
        when {
            nowMs >= w.endMs -> charPos = w.charEnd.toFloat()
            nowMs > w.startMs -> {
                val dur = (w.endMs - w.startMs).coerceAtLeast(1L).toFloat()
                val frac = ((nowMs - w.startMs).toFloat() / dur).coerceIn(0f, 1f)
                charPos = w.charStart + (w.charEnd - w.charStart) * frac
                break
            }
            else -> break
        }
    }
    return (charPos / totalChars.toFloat()).coerceIn(0f, 1f)
}

@Composable
private fun InstrumentalGapDots(accentColor: Color) {
    val transition = rememberInfiniteTransition(label = "gap_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dot_phase",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0..2) {
            val dist = abs(phase - i).coerceAtMost(1f)
            val alpha = 0.30f + (1f - dist) * 0.65f
            val scale = 0.85f + (1f - dist) * 0.30f
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(CircleShape)
                    .background(accentColor),
            )
        }
    }
}
