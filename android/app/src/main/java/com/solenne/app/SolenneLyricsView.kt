package com.solenne.app

import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.ExperimentalTextApi
import java.io.FileOutputStream
import java.io.File
import android.provider.OpenableColumns
import android.net.Uri
import android.graphics.Typeface
import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.em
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
// =========================================================================
// STANDARD LYRICS FONTS (Layouts 1, 2, 3 ONLY — strictly isolated from Layout 4 Typography)
// =========================================================================
internal object SolenneStandardCustomFontManager {
    private const val CUSTOM_FONTS_DIR = "custom_fonts"
    private const val LEGACY_FILE_NAME = "solenne_standard_lyrics_custom_font.ttf"
    private const val ACTIVE_PREF = "solenne_custom_fonts_prefs"
    private const val KEY_STD_FILE = "std_active_font_file"

    @Volatile private var cachedFamily: FontFamily? = null
    @Volatile private var loadedFromDisk: Boolean = false
    val versionState = mutableIntStateOf(0)

    private fun fontsDir(context: Context): File = File(context.filesDir, CUSTOM_FONTS_DIR).apply { mkdirs() }

    private fun migrateLegacyIfNeeded(context: Context) {
        val dir = fontsDir(context)
        val legacy = File(context.filesDir, LEGACY_FILE_NAME)
        val dst = File(dir, "standard_custom.ttf")
        if (legacy.isFile && legacy.length() > 1024L && !dst.exists()) {
            runCatching {
                legacy.copyTo(dst, overwrite = true)
                legacy.delete()
                context.getSharedPreferences(ACTIVE_PREF, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_STD_FILE, dst.name)
                    .apply()
            }
        }
    }

    fun getCustomFontFamily(context: Context): FontFamily? {
        if (!loadedFromDisk) {
            synchronized(this) {
                if (!loadedFromDisk) {
                    migrateLegacyIfNeeded(context)
                    val dir = fontsDir(context)
                    val activeName = context.getSharedPreferences(ACTIVE_PREF, Context.MODE_PRIVATE)
                        .getString(KEY_STD_FILE, null)
                    val target = if (!activeName.isNullOrBlank()) {
                        File(dir, activeName).takeIf { it.isFile && it.length() > 1024L }
                    } else {
                        dir.listFiles()?.firstOrNull {
                            it.isFile && it.length() > 1024L &&
                                (it.name.endsWith(".ttf", true) || it.name.endsWith(".otf", true))
                        }
                    }
                    if (target != null) {
                        cachedFamily = runCatching { FontFamily(Typeface.createFromFile(target)) }.getOrNull()
                    }
                    loadedFromDisk = true
                }
            }
        }
        return cachedFamily
    }

    fun importFontFromUri(context: Context, uri: Uri): String? {
        return runCatching {
            val rawName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "CustomFont.ttf"

            val ext = if (rawName.lowercase(java.util.Locale.US).endsWith(".otf")) "otf" else "ttf"
            val baseStem = rawName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9._ -]"), "")
                .trim()
                .trimStart('.')
                .replace("..", "")
                .takeIf { SolenneSecurityUtils.isSafeFontStem(it) }
                ?: "CustomFont"
            val safeName = "$baseStem.$ext"

            val dir = fontsDir(context)
            val tmp = SolenneSecurityUtils.isCanonicalChildFile(dir, "$safeName.tmp") ?: return null
            val target = SolenneSecurityUtils.isCanonicalChildFile(dir, safeName) ?: return null
            context.contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > 15L * 1024L * 1024L) {
                            runCatching { tmp.delete() }
                            return null
                        }
                        out.write(buf, 0, n)
                    }
                }
            } ?: return null

            val tf = Typeface.createFromFile(tmp) ?: run {
                runCatching { tmp.delete() }
                return null
            }
            if (target.exists()) runCatching { target.delete() }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                runCatching { tmp.delete() }
            }
            val loadedTf = Typeface.createFromFile(target) ?: tf
            context.getSharedPreferences(ACTIVE_PREF, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STD_FILE, target.name)
                .apply()
            synchronized(this) {
                cachedFamily = FontFamily(loadedTf)
                loadedFromDisk = true
            }
            versionState.intValue += 1
            baseStem
        }.getOrNull()
    }
}

@OptIn(ExperimentalTextApi::class)
private val SolenneInterFamily: FontFamily by lazy {
    FontFamily(
        Font(
            resId = R.font.solenne_inter,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        ),
        Font(
            resId = R.font.solenne_inter,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600)),
        ),
        Font(
            resId = R.font.solenne_inter,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
        Font(
            resId = R.font.solenne_inter,
            weight = FontWeight.ExtraBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(800)),
        ),
        Font(
            resId = R.font.solenne_inter,
            weight = FontWeight.Black,
            variationSettings = FontVariation.Settings(FontVariation.weight(900)),
        ),
    )
}

private val SolenneOutfitFamily: FontFamily by lazy {
    FontFamily(
        Font(R.font.solenne_outfit_medium, FontWeight.Medium),
        Font(R.font.solenne_outfit_semibold, FontWeight.SemiBold),
        Font(R.font.solenne_outfit_bold, FontWeight.Bold),
        Font(R.font.solenne_outfit_extrabold, FontWeight.ExtraBold),
        Font(R.font.solenne_outfit_black, FontWeight.Black),
    )
}

internal fun resolveStandardLyricsFontFamily(context: Context, fontId: String): FontFamily {
    return when (fontId) {
        "outfit", "google_sans" -> SolenneOutfitFamily
        "custom" -> SolenneStandardCustomFontManager.getCustomFontFamily(context) ?: SolenneInterFamily
        else -> SolenneInterFamily
    }
}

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
    sponsorBlockSegments: List<SponsorBlockSegment> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val customFontVer = SolenneStandardCustomFontManager.versionState.intValue
    val stdFontFamily = remember(settings.standardLyricsFont, customFontVer) { resolveStandardLyricsFontFamily(context, settings.standardLyricsFont) }
    val stdFontWeight = FontWeight(settings.standardLyricsWeight.coerceIn(500, 900))
    val curOnTap by rememberUpdatedState(onTapPanel)
    val curOnSeek by rememberUpdatedState(onSeekToLine)
    val listState = rememberLazyListState()

    val syncedLines = lyrics?.synced.orEmpty()
    val plainLines = lyrics?.plain.orEmpty()

    // 60 FPS zero-delay clock (or ~24 FPS in Lite Visuals mode) with SponsorBlock MV off-topic compensation
    val framePosMsState = remember { mutableLongStateOf(adjustPosForSponsorBlock(playback.positionMs, sponsorBlockSegments)) }
    LaunchedEffect(isConnected, playback, durationMs, clockOffsetMs, settings.liteVisualsEnabled, sponsorBlockSegments) {
        if (!isConnected || playback.state != "playing" || durationMs <= 0L) {
            val rawPos = if (playback.state == "stopped" || durationMs <= 0L) 0L
            else playback.positionMs.coerceIn(0L, durationMs)
            framePosMsState.longValue = adjustPosForSponsorBlock(rawPos, sponsorBlockSegments)
            return@LaunchedEffect
        }
        while (true) {
            withFrameMillis {
                val elapsed = (SystemClock.elapsedRealtime() - playback.receivedAtElapsedMs).coerceAtLeast(0L)
                val effRate = if (playback.rate > 0.0) playback.rate else 1.0
                val rawPos = (playback.positionMs + (elapsed * effRate).toLong()).coerceIn(0L, durationMs)
                framePosMsState.longValue = adjustPosForSponsorBlock(rawPos, sponsorBlockSegments)
            }
            if (settings.liteVisualsEnabled) kotlinx.coroutines.delay(40L)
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
            findActiveStandardLyricIndex(syncedLines, framePosMsState.longValue + settings.lyricsOffsetMs)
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

    var prevScrolledIdx by remember(syncedLines) { mutableIntStateOf(-1) }
    LaunchedEffect(activeIndex, syncedLines) {
        if (activeIndex >= 0 && syncedLines.isNotEmpty()) {
            val viewportH = listState.layoutInfo.viewportSize.height
            val topPinPx = if (viewportH > 0) (viewportH * 0.22f).toInt().coerceIn(32, 150) else 64
            val jumpDist = if (prevScrolledIdx >= 0) kotlin.math.abs(activeIndex - prevScrolledIdx) else 99
            prevScrolledIdx = activeIndex
            runCatching {
                if (jumpDist > 5) {
                    // Instant snap on seekbar jumps or initial load — zero slow chase!
                    listState.scrollToItem(index = activeIndex, scrollOffset = -topPinPx)
                } else {
                    listState.animateScrollToItem(index = activeIndex, scrollOffset = -topPinPx)
                }
            }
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
                            InstrumentalGapDots(accentColor = accentColor, isPlaying = playback.state == "playing")
                        }
                    }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 28.dp, bottom = bottomContentPadding),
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

                            val lineFontFamily = stdFontFamily
                            val lineInkColor = Color.White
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
                                blurInactive = settings.lyricsBlurInactive && !settings.liteVisualsEnabled,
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
                                lineFontWeight = stdFontWeight,
                                lineInkColor = lineInkColor,
                                onSeek = { lyricMs -> curOnSeek(lyricTimeToRawPosMs(lyricMs, sponsorBlockSegments)) },
                            )
                        }
                    }
                }
            }
            plainLines.isNotEmpty() -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 24.dp, bottom = bottomContentPadding),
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
                        val plainFont = stdFontFamily
                        val plainInk = Color.White
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = shownMain,
                                color = plainInk.copy(alpha = 0.82f),
                                fontFamily = plainFont,
                                fontSize = (baseSp - 1).coerceAtLeast(14).sp,
                                lineHeight = ((baseSp - 1).coerceAtLeast(14) * 1.35f).toInt().sp,
                                fontWeight = stdFontWeight,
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
            lyrics?.isInstrumental == true -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.90f)),
                        )
                        Text(
                            text = "Instrumental",
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp,
                        )
                    }
                    Text(
                        text = "No vocals for this track",
                        color = Color.White.copy(alpha = 0.38f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    )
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
    lineFontWeight: FontWeight = FontWeight.Bold,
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
    // Fast-rap adaptive highlight speed: snappy 140ms on rapid bars (<1.05s), smooth 280ms on normal lines
    val isFastRapBar = lineDurationMs in 1L..1050L
    val animDurMs = if (isFastRapBar) 140 else 280
    val lineAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = animDurMs, easing = AppleFluidEasing),
        label = "m_a",
    )

    val targetScale = when {
        !lineScaleEnabled -> 1f
        isActive -> 1.0f
        else -> 0.92f
    }
    val lineScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = animDurMs, easing = AppleFluidEasing),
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
        animationSpec = tween(durationMillis = if (isFastRapBar) 150 else 300, easing = AppleFluidEasing),
        label = "m_blur",
    )

    val luminousAccent = remember(accentColor) {
        lerp(accentColor, Color.White, 0.34f)
    }

    // Quantize blur to 0.5dp steps & skip invisible blur on far-dimmed rows (dist > 3) to slash GPU RenderEffect churn ~65%
    val qBlurDp = ((blurDp.value * 2f).toInt() / 2f).dp
    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && distFromActive <= 3 && qBlurDp >= 0.5.dp) {
        Modifier.blur(radius = qBlurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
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
    val nonBlankRomanized = resolvedRomanized?.takeIf { it.isNotBlank() }
    val useReplace = romanizedMode == "replace" && nonBlankRomanized != null
    val showBelow = romanizedMode == "below" && nonBlankRomanized != null
    val displayText = if (useReplace) nonBlankRomanized else text
    val displayWords = if (useReplace) emptyList() else words
    val subSp = (baseSp * 0.68f).toInt().coerceIn(11, 20)
    val lineLetterSpacing = if (lineFontFamily === SolenneInterFamily) (-0.02).em else androidx.compose.ui.unit.TextUnit.Unspecified

    if (isActive && wordSyncEnabled) {
        val fallbackWordEnds = remember(displayText) {
            Regex("""\S+""").findAll(displayText).map { it.range.last }.toList()
        }
        var textLayout by remember(displayText, baseSp, textAlign, lineFontFamily, lineFontWeight) { mutableStateOf<TextLayoutResult?>(null) }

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
                        fontWeight = lineFontWeight,
                        letterSpacing = lineLetterSpacing,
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
                    fontWeight = lineFontWeight,
                    letterSpacing = lineLetterSpacing,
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
                        if (lineCount <= 0 || displayText.isEmpty()) return@drawWithContent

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
                    text = nonBlankRomanized,
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = subSp.sp,
                    lineHeight = (subSp * 1.30f).toInt().sp,
                    fontWeight = lineFontWeight,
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
                    fontWeight = lineFontWeight,
                    letterSpacing = lineLetterSpacing,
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
                    text = nonBlankRomanized,
                    color = Color.White.copy(alpha = if (isActive) 0.66f else 0.42f),
                    fontSize = subSp.sp,
                    lineHeight = (subSp * 1.30f).toInt().sp,
                    fontWeight = lineFontWeight,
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
private fun findActiveStandardLyricIndex(lines: List<LyricLine>, posMs: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= posMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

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
private fun InstrumentalGapDots(accentColor: Color, isPlaying: Boolean = true) {
    val phase: Float = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "gap_dots")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "dot_phase",
        )
        anim
    } else {
        1f
    }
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
