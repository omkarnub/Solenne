package com.solenne.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.util.AttributeSet
import android.util.Base64
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// Solenne Faces — 100% Native Jetpack Compose Face Engine + Dual-Tier Backgrounds
//   - Clock, Date, Fonts & Minimal Zero-BG SVG Widgets: 100% Native Compose
//   - Shaders on Android 13+ (API 33+): Native AGSL RuntimeShader (0 WebView RAM)
//   - Older Android (API < 33) + 2D Pixel Art Scenes: Direct 1-line WebView
//     (zero viewer.html, zero iframe, zero srcdoc, zero JS bridge)
// ─────────────────────────────────────────────────────────────────────────────

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SolenneFacesPage(
    isLandscape: Boolean,
    isActivePage: Boolean = true,
    isNearViewport: Boolean = isActivePage,
    ui: SolenneUiState,
    settings: SolenneSettings,
    onPreviewSettings: (SolenneSettings) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
    onPlayPause: () -> Unit,
    onSetNightDimmed: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMusic: () -> Unit = {},
    onEditModeChanged: (Boolean) -> Unit = {},
) {
    LaunchedEffect(Unit) {
        onEditModeChanged(false)
        onSetNightDimmed(false)
    }

    val deck = ui.facesDeck
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("solenne_faces_prefs", Context.MODE_PRIVATE)
    }
    val deckIds = remember(deck) { deck.map { it.id } }
    var currentIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(deckIds) {
        if (deck.isEmpty()) return@LaunchedEffect
        val savedId = prefs.getString("selected_face_id", null)
        val idx = if (savedId != null) deck.indexOfFirst { it.id == savedId } else -1
        currentIndex = if (idx >= 0) idx else currentIndex.coerceIn(0, deck.lastIndex)
    }
    // Follow a face picked in the gallery while this screen is still composed.
    DisposableEffect(prefs, deckIds) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "selected_face_id") {
                val idx = deckIds.indexOf(p.getString(key, null))
                if (idx >= 0) currentIndex = idx
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val safeIndex = if (deck.isEmpty()) 0 else currentIndex.coerceIn(0, deck.lastIndex)
    val currentItem = deck.getOrNull(safeIndex)

    LaunchedEffect(currentItem?.id) {
        val id = currentItem?.id ?: return@LaunchedEffect
        prefs.edit().putString("selected_face_id", id).apply()
    }

    // Auto-fading minimal HUD (only visible briefly after swipe or tap)
    var showHud by remember { mutableStateOf(false) }
    var hudTrigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(hudTrigger) {
        if (hudTrigger > 0) {
            showHud = true
            delay(2000L)
            showHud = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (deck.isEmpty() || currentItem == null) {
            EmptyFacesPlaceholder(isLandscape = isLandscape)
        } else {
            var lastSwipeMs by remember { mutableLongStateOf(0L) }
            val faceSwapVeil = remember { Animatable(0f) }

            // Auto-Cycle Faces on user-selected schedule
            LaunchedEffect(isActivePage, settings.faceAutoCycleMin, deck.size, safeIndex) {
                if (!isActivePage || settings.faceAutoCycleMin <= 0 || deck.size <= 1) return@LaunchedEffect
                delay(settings.faceAutoCycleMin.toLong() * 60_000L)
                currentIndex = (safeIndex + 1) % deck.size
            }

            // Hydrate & parse active face preset off-main-thread
            var parsedFace by remember { mutableStateOf<ParsedFacePreset?>(null) }
            var lastLoadedFaceId by remember { mutableStateOf("") }

            LaunchedEffect(currentItem.id, currentItem.presetJson) {
                val isSwap = lastLoadedFaceId.isNotEmpty() && lastLoadedFaceId != currentItem.id
                if (isSwap) {
                    faceSwapVeil.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 150, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                    )
                }
                val parsed = withContext(Dispatchers.IO) {
                    val hydrated = hydrateSingleFaceAssets(context, currentItem.presetJson)
                    parseFacePresetJson(hydrated, currentItem.background)
                }
                parsedFace = parsed
                lastLoadedFaceId = currentItem.id
                if (isSwap) {
                    delay(35L)
                    faceSwapVeil.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 240, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                    )
                } else if (faceSwapVeil.value > 0.001f) {
                    faceSwapVeil.snapTo(0f)
                }
            }

            LaunchedEffect(lastLoadedFaceId) {
                if (faceSwapVeil.value > 0.001f) {
                    faceSwapVeil.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
                }
            }

            // Dock Mode dimming & OLED burn-in shift
            var lastTouchMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            var tapWakeUntilMs by remember { mutableLongStateOf(0L) }
            var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            val latestPcLocked by rememberUpdatedState(ui.pcLocked)

            LaunchedEffect(isActivePage, settings.dockModeEnabled, settings.dockIdleTimeoutSec, ui.pcLocked) {
                if (!isActivePage || !settings.dockModeEnabled) return@LaunchedEffect
                while (true) {
                    nowMs = System.currentTimeMillis()
                    delay(1000L)
                }
            }
            LaunchedEffect(ui.pcLocked) {
                if (!ui.pcLocked) {
                    tapWakeUntilMs = 0L
                    lastTouchMs = System.currentTimeMillis()
                }
            }

            // Arriving on this page counts as activity; a stale timestamp dimmed it immediately.
            LaunchedEffect(isActivePage) {
                if (isActivePage) {
                    lastTouchMs = System.currentTimeMillis()
                    nowMs = lastTouchMs
                }
            }

            val wakeOverride = nowMs < tapWakeUntilMs
            val lockedTrigger = settings.dockDimOnPcLock && ui.isConnected && ui.pcLocked && !wakeOverride
            val phoneIdleSec = ((nowMs - lastTouchMs).coerceAtLeast(0L) / 1000L).toInt()
            val idleTrigger = settings.dockIdleTimeoutSec > 0 &&
                !wakeOverride &&
                phoneIdleSec >= settings.dockIdleTimeoutSec &&
                (!ui.isConnected || ui.pcIdleSec >= settings.dockIdleTimeoutSec)
            val isDockDimmed = settings.dockModeEnabled && (lockedTrigger || idleTrigger)

            var standbyShiftStep by remember { mutableIntStateOf(0) }
            LaunchedEffect(isDockDimmed) {
                if (!isDockDimmed) {
                    standbyShiftStep = 0
                    return@LaunchedEffect
                }
                while (true) {
                    delay(60_000L)
                    standbyShiftStep = (standbyShiftStep + 1) % 8
                }
            }

            val standbyBgAlpha by animateFloatAsState(
                targetValue = if (isDockDimmed) (settings.dockBgDimPct.coerceIn(10, 60) / 100f) else 1f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                label = "standby_bg_dim",
            )

            // Live phone battery (polled every 30s, zero main-thread spam)
            var phoneBatteryPct by remember { mutableIntStateOf(-1) }
            var phoneCharging by remember { mutableStateOf(false) }
            LaunchedEffect(isActivePage) {
                while (true) {
                    val info = readPhoneBattery(context)
                    phoneBatteryPct = info.first
                    phoneCharging = info.second
                    delay(30_000L)
                }
            }

            // Live clock tick (1s when seconds/colonBlink active, else aligned to minute boundary)
            var clockEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            val activeLayers = remember(parsedFace, isLandscape) {
                parsedFace?.layersFor(isLandscape) ?: emptyList()
            }
            val needsSeconds = remember(activeLayers) {
                activeLayers.any { it.type == "clock" && (it.showSeconds || it.colonBlink) }
            }
            LaunchedEffect(isActivePage, needsSeconds) {
                if (!isActivePage) return@LaunchedEffect
                while (true) {
                    val t = System.currentTimeMillis()
                    clockEpochMs = t
                    val waitMs = if (needsSeconds) {
                        (1000L - (t % 1000L) + 15L).coerceIn(50L, 1050L)
                    } else {
                        (60_000L - (t % 60_000L) + 30L).coerceIn(200L, 60_050L)
                    }
                    delay(waitMs)
                }
            }

            // Standalone live Open-Meteo fallback so weather widgets work even when PC isn't connected
            var standaloneWeather by remember { mutableStateOf<SyncedWeatherInfo?>(null) }
            LaunchedEffect(isActivePage, ui.syncedWeather?.hasWeather) {
                if (!isActivePage || ui.syncedWeather?.hasWeather == true) return@LaunchedEffect
                while (true) {
                    val fresh = withContext(Dispatchers.IO) { fetchStandaloneOpenMeteoWeather() }
                    if (fresh != null) standaloneWeather = fresh
                    // Refresh every 30 min so an all-day dock doesn't show old weather; retry sooner on failure.
                    delay(if (fresh != null) 30L * 60_000L else 60_000L)
                }
            }
            val effectiveUi = remember(ui, standaloneWeather) {
                if (ui.syncedWeather?.hasWeather == true || standaloneWeather == null) ui
                else ui.copy(syncedWeather = standaloneWeather)
            }

            // 1. Background Layer (100% verbatim HTML via Direct WebView)
            val face = parsedFace
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = standbyBgAlpha },
            ) {
                if (face != null) {
                    NativeFaceBackground(
                        bg = face.background,
                        isActive = isActivePage && isNearViewport,
                        weatherCode = effectiveUi.syncedWeather?.weatherCode ?: 0,
                    )
                }
            }

            // 2. Native Jetpack Compose Clock, Date, Text & Minimal Vector Widgets (stays 100% crisp in Dock Mode)
            val shiftCoords = remember {
                listOf(0 to 0, 4 to 0, 4 to 4, 0 to 4, -4 to 4, -4 to 0, -4 to -4, 0 to -4)
            }
            val (shiftX, shiftY) = if (isDockDimmed) shiftCoords[standbyShiftStep % shiftCoords.size] else (0 to 0)

            if (activeLayers.isNotEmpty()) {
                NativeFaceLayersOverlay(
                    layers = activeLayers,
                    clockEpochMs = clockEpochMs,
                    clock24Hour = settings.clock24Hour,
                    ui = effectiveUi,
                    phoneBatteryPct = phoneBatteryPct,
                    phoneCharging = phoneCharging,
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(shiftX.dp.roundToPx(), shiftY.dp.roundToPx()) },
                )
            }

            // 3. Fast vertical swipe + tap-to-wake / HUD gesture layer
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(deck.size, safeIndex) {
                        awaitPointerEventScope {
                            var startX = 0f
                            var startY = 0f
                            var active = false
                            var switched = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: continue
                                if (change.pressed && !active) {
                                    startX = change.position.x
                                    startY = change.position.y
                                    active = true
                                    switched = false
                                    val ts = System.currentTimeMillis()
                                    lastTouchMs = ts
                                    nowMs = ts
                                } else if (change.pressed && active && !switched && deck.size > 1) {
                                    val dx = change.position.x - startX
                                    val dy = change.position.y - startY
                                    val now = System.currentTimeMillis()
                                    if (abs(dy) > 72f && abs(dy) > abs(dx) * 1.25f && now - lastSwipeMs > 220L) {
                                        switched = true
                                        lastSwipeMs = now
                                        change.consume()
                                        currentIndex = if (dy < 0f) {
                                            (safeIndex + 1) % deck.size
                                        } else {
                                            (safeIndex - 1 + deck.size) % deck.size
                                        }
                                        hudTrigger++
                                    }
                                } else if (!change.pressed && active) {
                                    if (!switched) {
                                        val dx = change.position.x - startX
                                        val dy = change.position.y - startY
                                        if (abs(dx) < 18f && abs(dy) < 18f) {
                                            val ts = System.currentTimeMillis()
                                            lastTouchMs = ts
                                            nowMs = ts
                                            if (latestPcLocked) {
                                                tapWakeUntilMs = ts + 15_000L
                                            }
                                            hudTrigger++
                                        }
                                    }
                                    active = false
                                    switched = false
                                }
                            }
                        }
                    },
            )

            // 4. Auto-fading minimal face title
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(260)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp),
            ) {
                val baseName = currentItem.name.uppercase(Locale.US)
                val label = if (deck.size > 1) "$baseName  ·  ${safeIndex + 1}/${deck.size}" else baseName
                Text(
                    text = label,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.6.sp,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.65f),
                            offset = Offset(0f, 1f),
                            blurRadius = 6f,
                        ),
                    ),
                )
            }

            // 5. Obsidian cross-fade veil on face switch
            if (faceSwapVeil.value > 0.002f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = faceSwapVeil.value }
                        .background(Color(0xFF060607)),
                )
            }

            // 6. Bare Now Playing single-line caption (only when actively playing)
            val npTitle = ui.track?.title?.trim().orEmpty()
            val npArtist = ui.track?.artist?.trim().orEmpty()
            val showNowPlayingLine = settings.faceNowPlayingLineEnabled &&
                ui.isConnected &&
                ui.playback.state == "playing" &&
                npTitle.isNotBlank()
            AnimatedVisibility(
                visible = showNowPlayingLine,
                enter = fadeIn(tween(340)),
                exit = fadeOut(tween(280)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp, start = 58.dp, end = 58.dp),
            ) {
                val npCaption = if (npArtist.isNotBlank()) "$npTitle  ·  $npArtist" else npTitle
                Box(
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenMusic,
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = npCaption,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.3.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.65f),
                                offset = Offset(0f, 1f),
                                blurRadius = 6f,
                            ),
                        ),
                    )
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Dual-Tier Background Engine: AGSL (API 33+) -> Direct WebView Fallback
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun NativeFaceBackground(
    bg: FaceBgSpec,
    isActive: Boolean,
    weatherCode: Int,
) {
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF06070B))) {
        when {
            bg.sourceType == "media" && bg.mediaDataUrl.isNotBlank() -> {
                val bmp = remember(bg.mediaDataUrl) { decodeBase64DataUrl(bg.mediaDataUrl) }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            bg.inlineHtml.isNotBlank() || bg.entryPath.isNotBlank() -> {
                // Render bundled or user-uploaded HTML background verbatim (100% faithful, zero visual drift)
                DirectBackgroundWebView(
                    entryPath = bg.entryPath,
                    inlineHtml = bg.inlineHtml,
                    isActive = isActive,
                    weatherCode = weatherCode,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Preset dim overlay
        if (bg.dimPct > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (bg.dimPct / 100f).coerceIn(0f, 0.85f))),
            )
        }
        // Subtle editorial vignette
        if (bg.vignettePct > 0f) {
            val vAlpha = (bg.vignettePct / 100f * 0.72f).coerceIn(0f, 0.75f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = vAlpha)),
                        ),
                    ),
            )
        }
    }
}

/**
 * Loads a bundled background HTML directly via WebViewAssetLoader — NO viewer.html,
 * NO iframe, NO srcdoc, NO fetch(), NO CSP conflict. Injects 1 tiny CSS rule to hide
 * any built-in scene HUD/clock so only the pure living background renders.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun DirectBackgroundWebView(
    entryPath: String,
    inlineHtml: String = "",
    isActive: Boolean,
    weatherCode: Int,
    modifier: Modifier = Modifier,
) {
    val cleanRel = remember(entryPath) { normalizeSampleEntryPath(entryPath) }
    val targetUrl = remember(cleanRel, inlineHtml) {
        if (inlineHtml.isNotBlank()) "inline:${inlineHtml.hashCode()}"
        else {
            val encoded = cleanRel.split("/").joinToString("/") { Uri.encode(it) }
            "https://appassets.androidplatform.net/assets/face-viewer/$encoded"
        }
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewFailed by remember(targetUrl, inlineHtml) { mutableStateOf(false) }
    val loadKey = remember(targetUrl, inlineHtml) {
        if (inlineHtml.isNotBlank()) "inline:${inlineHtml.hashCode()}:${inlineHtml.length}" else targetUrl
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wv.onPause()
                Lifecycle.Event.ON_RESUME -> if (isActive) wv.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(webViewRef, isActive) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (isActive) wv.onResume() else wv.onPause()
    }

    LaunchedEffect(webViewRef, loadKey) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (SolenneFacesWebViewPool.lastLoadedKey != loadKey) {
            SolenneFacesWebViewPool.lastLoadedKey = loadKey
            if (inlineHtml.isNotBlank()) {
                wv.loadDataWithBaseURL(
                    "https://appassets.androidplatform.net/assets/face-viewer/",
                    inlineHtml,
                    "text/html",
                    "utf-8",
                    null,
                )
            } else {
                wv.loadUrl(targetUrl)
            }
        }
    }

    LaunchedEffect(webViewRef, weatherCode) {
        SolenneFacesWebViewPool.latestWeatherCode = weatherCode
        val wv = webViewRef ?: return@LaunchedEffect
        wv.evaluateJavascript(
            "window.postMessage({type:'solenne:weather',weatherCode:$weatherCode},'*');",
            null,
        )
    }

    DisposableEffect(loadKey) {
        SolenneFacesWebViewPool.onLoadError = { webViewFailed = true }
        SolenneFacesWebViewPool.onLoadSuccess = { webViewFailed = false }
        onDispose {
            SolenneFacesWebViewPool.onLoadError = null
            SolenneFacesWebViewPool.onLoadSuccess = null
        }
    }

    // Detach only when this background leaves the screen. Doing it on every loadKey change removed
    // the WebView on the first face switch, and AndroidView never re-attaches it: clock, no background.
    DisposableEffect(Unit) {
        onDispose {
            // Pause and detach without destroying Chromium/WebGL so swiping back to Clock Faces is instant (0ms)
            webViewRef?.let { wv ->
                wv.onPause()
                (wv.parent as? ViewGroup)?.removeView(wv)
            }
            webViewRef = null
        }
    }

    if (webViewFailed) {
        Box(
            modifier = modifier.background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E1015), Color(0xFF050507)),
                ),
            ),
        )
        return
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SolenneFacesWebViewPool.latestWeatherCode = weatherCode
            val wv = SolenneFacesWebViewPool.acquire(ctx.applicationContext)
            if (SolenneFacesWebViewPool.lastLoadedKey != loadKey) {
                SolenneFacesWebViewPool.lastLoadedKey = loadKey
                if (inlineHtml.isNotBlank()) {
                    wv.loadDataWithBaseURL(
                        "https://appassets.androidplatform.net/assets/face-viewer/",
                        inlineHtml,
                        "text/html",
                        "utf-8",
                        null,
                    )
                } else {
                    wv.loadUrl(targetUrl)
                }
            }
            webViewRef = wv
            wv
        },
        update = { wv ->
            if (isActive) wv.onResume() else wv.onPause()
        },
    )
}

private const val HIDE_SCENE_HUD_JS =
    "(function(){if(document.getElementById('solenne-hide-hud'))return;" +
        "var s=document.createElement('style');s.id='solenne-hide-hud';" +
        "s.textContent='.hud,header.hud,.hud-group,.hud-brand,.hud-badge,#hudActiveName," +
        ".tlou-clock-block,.clock-block,.clock-card,.clock-layer,.l-clock," +
        ".mc-hud,#mcStatus,.mc-status,#clockRail,#plaqueToggle," +
        "#btnStartMenu,#btnEndMenu,#wHud,.theme-switch{display:none!important;visibility:hidden!important;opacity:0!important;}';" +
        "(document.head||document.documentElement).appendChild(s);})();"

// ═════════════════════════════════════════════════════════════════════════════
// 100% Native Jetpack Compose Layers (Clock, Date, Text, Minimal Vector Widgets)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun NativeFaceLayersOverlay(
    layers: List<FaceLayerSpec>,
    clockEpochMs: Long,
    clock24Hour: Boolean,
    ui: SolenneUiState,
    phoneBatteryPct: Int,
    phoneCharging: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cal = remember(clockEpochMs) {
        Calendar.getInstance().apply { timeInMillis = clockEpochMs }
    }

    BoxWithConstraints(modifier = modifier) {
        val stageW = maxWidth
        val stageH = maxHeight
        val uDp = minOf(stageW, stageH) / 100f

        for (layer in layers) {
            if (!layer.visible) continue
            val boxW = stageW * (layer.wPct / 100f).coerceIn(0.08f, 1.0f)
            val boxH = stageH * (layer.hPct / 100f).coerceIn(0.06f, 1.0f)
            val rawLeft = (stageW * (layer.xPct / 100f)) - (boxW / 2f)
            val rawTop = (stageH * (layer.yPct / 100f)) - (boxH / 2f)
            val leftDp = if (layer.type == "widget") {
                rawLeft.coerceIn(6.dp, (stageW - boxW - 6.dp).coerceAtLeast(6.dp))
            } else {
                rawLeft
            }
            val topDp = if (layer.type == "widget") {
                rawTop.coerceIn(6.dp, (stageH - boxH - 6.dp).coerceAtLeast(6.dp))
            } else {
                rawTop
            }

            val fontFamily = remember(layer.fontId, layer.fontVariant) {
                FaceFontCache.resolve(context, layer.fontId, layer.fontVariant)
            }
            val fontWeight = remember(layer.fontVariant) { parseFontWeight(layer.fontVariant) }
            val fontStyle = remember(layer.fontVariant) {
                if (layer.fontVariant.endsWith("i", ignoreCase = true) || layer.fontVariant.contains("italic", ignoreCase = true)) {
                    FontStyle.Italic
                } else {
                    FontStyle.Normal
                }
            }
            val align = when (layer.align.lowercase(Locale.US)) {
                "left", "start" -> Alignment.CenterStart
                "right", "end" -> Alignment.CenterEnd
                else -> Alignment.Center
            }
            val textAlign = when (layer.align.lowercase(Locale.US)) {
                "left", "start" -> TextAlign.Start
                "right", "end" -> TextAlign.End
                else -> TextAlign.Center
            }

            Box(
                modifier = Modifier
                    .offset(x = leftDp, y = topDp)
                    .size(width = boxW, height = boxH)
                    .graphicsLayer {
                        alpha = layer.opacity.coerceIn(0f, 1f)
                        rotationZ = layer.rotation
                    },
                contentAlignment = align,
            ) {
                when (layer.type) {
                    "clock" -> {
                        val use24 = clock24Hour
                        val hourRaw = cal.get(Calendar.HOUR_OF_DAY)
                        val hourVal = if (use24) hourRaw else {
                            val h12 = hourRaw % 12
                            if (h12 == 0) 12 else h12
                        }
                        val hh = if (layer.leadingZero || use24) String.format(Locale.US, "%02d", hourVal) else hourVal.toString()
                        val mm = String.format(Locale.US, "%02d", cal.get(Calendar.MINUTE))
                        val ss = String.format(Locale.US, "%02d", cal.get(Calendar.SECOND))
                        val isStacked = layer.layout.startsWith("stacked")
                        val colonVisible = !layer.colonBlink || (cal.get(Calendar.SECOND) % 2 == 0)
                        val sep = if (colonVisible) ":" else " "
                        val displayText = when {
                            isStacked -> "$hh\n$mm"
                            layer.showSeconds -> "$hh$sep$mm$sep$ss"
                            else -> "$hh$sep$mm"
                        }
                        // StandBy / desk-distance legible scale: big commanding digits without clipping
                        val rawSp = uDp.value * layer.fontSizeU * if (isStacked) 0.88f else 1.05f
                        val maxSp = if (isStacked) {
                            (stageH.value * 0.41f).coerceIn(96f, 162f)
                        } else {
                            minOf(stageH.value * 0.58f, stageW.value * 0.35f).coerceIn(92f, 225f)
                        }
                        val sizeSp = rawSp.coerceIn(56f, maxSp)
                        val letterSp = (sizeSp * layer.letterSpacing).sp
                        val lineHeightSp = if (isStacked) {
                            (sizeSp * 0.80f).sp
                        } else {
                            (sizeSp * layer.lineHeight.coerceIn(0.86f, 1.08f)).sp
                        }

                        Text(
                            text = displayText,
                            modifier = Modifier.wrapContentSize(align = align, unbounded = true),
                            color = layer.fillColor,
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontStyle = fontStyle,
                            fontSize = sizeSp.sp,
                            letterSpacing = letterSp,
                            lineHeight = lineHeightSp,
                            textAlign = textAlign,
                            maxLines = if (isStacked) 2 else 1,
                            softWrap = false,
                            style = TextStyle(
                                fontFeatureSettings = "tnum",
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.45f),
                                    offset = Offset(0f, 3f),
                                    blurRadius = 14f,
                                ),
                            ),
                        )
                    }

                    "date" -> {
                        val formatted = formatDatePattern(cal.time, layer.dateFormat).let {
                            if (layer.uppercase) it.uppercase(Locale.US) else it
                        }
                        val sizeSp = (uDp.value * layer.fontSizeU * 0.98f).coerceIn(13f, 36f)
                        Text(
                            text = formatted,
                            color = layer.fillColor,
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontStyle = fontStyle,
                            fontSize = sizeSp.sp,
                            letterSpacing = (sizeSp * layer.letterSpacing).sp,
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 8f,
                                ),
                            ),
                        )
                    }

                    "text" -> {
                        val txt = if (layer.uppercase) layer.textContent.uppercase(Locale.US) else layer.textContent
                        if (txt.isNotBlank()) {
                            val sizeSp = (uDp.value * layer.fontSizeU * 0.85f).coerceIn(11f, 36f)
                            Text(
                                text = txt,
                                color = layer.fillColor,
                                fontFamily = fontFamily,
                                fontWeight = fontWeight,
                                fontStyle = fontStyle,
                                fontSize = sizeSp.sp,
                                letterSpacing = (sizeSp * layer.letterSpacing).sp,
                                textAlign = textAlign,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.55f),
                                        offset = Offset(0f, 1.5f),
                                        blurRadius = 8f,
                                    ),
                                ),
                            )
                        }
                    }

                    "widget" -> {
                        val scaleFactor = (uDp.value / 3.9f).coerceIn(0.8f, 1.55f)
                        MinimalFaceWidget(
                            widgetType = layer.widgetType,
                            variant = layer.widgetVariant,
                            tint = layer.fillColor,
                            fontFamily = fontFamily,
                            scaleFactor = scaleFactor,
                            ui = ui,
                            phoneBatteryPct = phoneBatteryPct,
                            phoneCharging = phoneCharging,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFacesPlaceholder(isLandscape: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF06070B), Color(0xFF0A0C12), Color(0xFF050608)),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "SOLENNE FACES",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.8.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "No faces pushed yet",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = if (isLandscape) 22.sp else 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Select faces on PC and click Push to Phone.",
                color = Color.White.copy(alpha = 0.44f),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Preset JSON Parser, Font Cache, Battery & Sun Helpers
// ═════════════════════════════════════════════════════════════════════════════

private data class FaceBgSpec(
    val sourceType: String = "sample",
    val entryPath: String = "",
    val mediaDataUrl: String = "",
    val inlineHtml: String = "",
    val dimPct: Float = 0f,
    val vignettePct: Float = 18f,
)

private data class FaceLayerSpec(
    val id: String,
    val type: String,
    val visible: Boolean,
    val xPct: Float,
    val yPct: Float,
    val wPct: Float,
    val hPct: Float,
    val rotation: Float,
    val opacity: Float,
    val align: String,
    val fontId: String,
    val fontVariant: String,
    val fontSizeU: Float,
    val letterSpacing: Float,
    val lineHeight: Float,
    val fillColor: Color,
    val layout: String,
    val showSeconds: Boolean,
    val leadingZero: Boolean,
    val colonBlink: Boolean,
    val dateFormat: String,
    val uppercase: Boolean,
    val textContent: String,
    val widgetType: String,
    val widgetVariant: String,
)

private data class ParsedFacePreset(
    val background: FaceBgSpec,
    val landscapeLayers: List<FaceLayerSpec>,
    val portraitLayers: List<FaceLayerSpec>,
) {
    fun layersFor(isLandscape: Boolean): List<FaceLayerSpec> =
        if (isLandscape) {
            landscapeLayers.ifEmpty { portraitLayers }
        } else {
            portraitLayers.ifEmpty { landscapeLayers }
        }
}

private fun parseFacePresetJson(rawJson: String, fallbackBgPath: String): ParsedFacePreset {
    val root = runCatching { JSONObject(rawJson) }.getOrNull()
        ?: return ParsedFacePreset(FaceBgSpec(entryPath = fallbackBgPath), emptyList(), emptyList())

    val bgObj = root.optJSONObject("background")
    val sourceType = bgObj?.optString("sourceType", "sample").orEmpty().ifBlank { "sample" }
    val rawEntry = bgObj?.optString("entryPath", "").orEmpty()
        .ifBlank { bgObj?.optString("entryFile", "").orEmpty() }
        .ifBlank { root.optString("backgroundFile", "") }
        .ifBlank { fallbackBgPath }
    val mediaUrl = bgObj?.optString("dataUrl", "").orEmpty()
    val filesObj = bgObj?.optJSONObject("files")
    val inlineHtml = if (sourceType == "uploaded" && filesObj != null) {
        filesObj.optString(rawEntry, "").ifBlank {
            filesObj.keys().asSequence()
                .firstOrNull { it.endsWith(".html", ignoreCase = true) }
                ?.let { filesObj.optString(it, "") }
                .orEmpty()
        }
    } else {
        ""
    }
    val dimPct = bgObj?.optJSONObject("adjust")?.optDouble("dim", 0.0)?.toFloat() ?: 0f
    val vigPct = bgObj?.optJSONObject("overlays")?.optDouble("vignette", 18.0)?.toFloat() ?: 18f

    val bg = FaceBgSpec(
        sourceType = sourceType,
        entryPath = rawEntry,
        mediaDataUrl = mediaUrl,
        inlineHtml = inlineHtml,
        dimPct = dimPct,
        vignettePct = vigPct,
    )

    fun parseLayersFrom(container: JSONObject?): List<FaceLayerSpec> {
        val arr = container?.optJSONArray("layers") ?: return emptyList()
        val out = ArrayList<FaceLayerSpec>(arr.length())
        for (i in 0 until arr.length()) {
            val l = arr.optJSONObject(i) ?: continue
            val type = l.optString("type", "").lowercase(Locale.US)
            val wType = l.optString("widgetType", l.optString("widget", "")).lowercase(Locale.US)

            val effects = l.optJSONObject("effects")
            val hexColor = when {
                type == "widget" -> l.optString("textColor", "#ffffff")
                effects != null -> effects.optString("fillColor", "#ffffff")
                else -> l.optString("color", "#ffffff")
            }
            out.add(
                FaceLayerSpec(
                    id = l.optString("id", "layer_$i"),
                    type = type,
                    visible = l.optBoolean("visible", true),
                    xPct = l.optDouble("x", 50.0).toFloat(),
                    yPct = l.optDouble("y", 50.0).toFloat(),
                    wPct = l.optDouble("w", 50.0).toFloat(),
                    hPct = l.optDouble("h", 16.0).toFloat(),
                    rotation = l.optDouble("rotation", 0.0).toFloat(),
                    opacity = l.optDouble("opacity", 1.0).toFloat(),
                    align = l.optString("align", "center"),
                    fontId = l.optString("fontId", l.optString("font", "inter")),
                    fontVariant = l.optString("fontVariant", "500"),
                    fontSizeU = l.optDouble("fontSize", if (type == "clock") 42.0 else 4.2).toFloat(),
                    letterSpacing = l.optDouble("letterSpacing", 0.0).toFloat(),
                    lineHeight = l.optDouble("lineHeight", 1.0).toFloat(),
                    fillColor = parseHexColorSafe(hexColor),
                    layout = l.optString("layout", "center"),
                    showSeconds = l.optBoolean("showSeconds", false),
                    leadingZero = l.optBoolean("leadingZero", true),
                    colonBlink = l.optBoolean("colonBlink", false),
                    dateFormat = l.optString("format", "EEE_MMM_d"),
                    uppercase = l.optBoolean("uppercase", true),
                    textContent = l.optString("text", l.optString("content", "")),
                    widgetType = wType,
                    widgetVariant = l.optString("variant", "minimal"),
                ),
            )
        }
        return out
    }

    val layouts = root.optJSONObject("layouts")
    val land = parseLayersFrom(layouts?.optJSONObject("landscape") ?: root.optJSONObject("landscape"))
    val port = parseLayersFrom(layouts?.optJSONObject("portrait") ?: root.optJSONObject("portrait"))
    val top = if (land.isEmpty() && port.isEmpty()) parseLayersFrom(root) else emptyList()

    return ParsedFacePreset(
        background = bg,
        landscapeLayers = land.ifEmpty { top },
        portraitLayers = port.ifEmpty { top },
    )
}

private object FaceFontCache {
    private val cache = HashMap<String, FontFamily>()

    fun resolve(context: Context, fontId: String, variant: String): FontFamily {
        val cleanId = fontId.trim().lowercase(Locale.US)
        val cleanVar = variant.trim().lowercase(Locale.US)
        val key = "$cleanId|$cleanVar"
        synchronized(cache) {
            cache[key]?.let { return it }
        }

        val assetFile = when (cleanId) {
            "instrument_serif" -> if (cleanVar.contains("i")) "InstrumentSerif-Italic.ttf" else "InstrumentSerif.ttf"
            "newsreader" -> if (cleanVar.contains("i")) "Newsreader-Italic.ttf" else "Newsreader.ttf"
            "inter" -> "Inter.ttf"
            "inter_black" -> if (cleanVar == "900") "Inter24ptBlack.ttf" else "Inter.ttf"
            "outfit", "solenne_stencil", "solenne_rails" -> "Inter.ttf"
            "tlou" -> when (cleanVar) {
                "rough" -> "TheLastOfUsRough.ttf"
                "extreme" -> "TheLastOfUsExtreme.ttf"
                else -> "TheLastOfUs.ttf"
            }
            "minecraft" -> "Minecraft.ttf"
            "american_captain" -> "AmericanCaptain.otf"
            "niagara_solid" -> "NiagaraSolid.ttf"
            "vellane" -> "Vellane.otf"
            "tempting" -> "Tempting.otf"
            "seniors" -> "Seniors.otf"
            "breaking" -> "Breaking.ttf"
            "square_sans_7", "ndot_57" -> "SquareSansSerif7.ttf"
            "redaction_50" -> if (cleanVar.contains("i")) "Newsreader-Italic.ttf" else "Newsreader.ttf"
            else -> null
        }

        val loaded: FontFamily = if (assetFile != null) {
            runCatching {
                val tf = Typeface.createFromAsset(context.assets, "face-viewer/fonts/$assetFile")
                FontFamily(tf)
            }.getOrDefault(FontFamily.SansSerif)
        } else {
            // Check custom uploaded user font in filesDir/custom_fonts
            val customDir = File(context.filesDir, "custom_fonts")
            val match = customDir.listFiles()?.firstOrNull { f ->
                f.isFile && ("user_${f.nameWithoutExtension.lowercase(Locale.US).replace(' ', '_')}" == cleanId ||
                    f.nameWithoutExtension.equals(fontId, ignoreCase = true))
            }
            if (match != null) {
                runCatching { FontFamily(Typeface.createFromFile(match)) }.getOrDefault(FontFamily.SansSerif)
            } else {
                FontFamily.SansSerif
            }
        }

        synchronized(cache) { cache[key] = loaded }
        return loaded
    }
}

private fun parseFontWeight(variant: String): FontWeight {
    val digits = variant.filter { it.isDigit() }.toIntOrNull()
    return when {
        digits == null -> FontWeight.Medium
        digits <= 250 -> FontWeight.ExtraLight
        digits <= 350 -> FontWeight.Light
        digits <= 450 -> FontWeight.Normal
        digits <= 550 -> FontWeight.Medium
        digits <= 650 -> FontWeight.SemiBold
        digits <= 750 -> FontWeight.Bold
        digits <= 850 -> FontWeight.ExtraBold
        else -> FontWeight.Black
    }
}

private fun parseHexColorSafe(hex: String?): Color {
    if (hex.isNullOrBlank()) return Color.White
    return runCatching { Color(android.graphics.Color.parseColor(hex.trim())) }.getOrDefault(Color.White)
}

private fun formatDatePattern(date: Date, format: String): String {
    val pattern = when (format) {
        "EEE_MMM_d" -> "EEE, MMM d"
        "EEEE_MMMM_d" -> "EEEE, MMMM d"
        "EEE_d_MMM" -> "EEE d MMM"
        "MMM_d_yyyy" -> "MMM d, yyyy"
        "dd_MM_yyyy" -> "dd.MM.yyyy"
        "MM_dd_yyyy" -> "MM/dd/yyyy"
        "EEEE" -> "EEEE"
        else -> "EEE, MMM d"
    }
    return SimpleDateFormat(pattern, Locale.US).format(date)
}

private fun normalizeSampleEntryPath(raw: String): String {
    val clean = raw.trim().replace('\\', '/').removePrefix("./").removePrefix("/")
    if (clean.contains("..")) return "bgs/01 fluid_morph.html"
    return if (clean.startsWith("bgs/")) clean else "bgs/${clean.substringAfterLast('/')}"
}

private fun decodeBase64DataUrl(dataUrl: String): Bitmap? {
    val comma = dataUrl.indexOf(',')
    if (comma <= 0) return null
    return runCatching {
        val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}


/**
 * Single reusable Chromium/WebView instance bound to ApplicationContext so swiping between
 * Clock Faces, Music, Macro Deck, and Home never freezes the UI thread recreating WebView/WebGL.
 */
private object SolenneFacesWebViewPool {
    @Volatile var latestWeatherCode: Int = 0
    @Volatile var lastLoadedKey: String = ""
    @Volatile var onLoadError: (() -> Unit)? = null
    @Volatile var onLoadSuccess: (() -> Unit)? = null
    private var cached: TouchPassthroughFacesWebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun acquire(appCtx: Context): TouchPassthroughFacesWebView {
        val existing = cached
        if (existing != null) {
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(appCtx))
            .build()
        return TouchPassthroughFacesWebView(appCtx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.BLACK)
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val url = request?.url?.toString() ?: return true
                    return !url.startsWith("https://appassets.androidplatform.net/assets/face-viewer/")
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val uri = request?.url
                    val scheme = uri?.scheme?.lowercase(Locale.US)
                    if (scheme == "about" || scheme == "data" || scheme == "blob") {
                        return null
                    }
                    val intercepted = uri?.let { assetLoader.shouldInterceptRequest(it) }
                    if (intercepted != null) return intercepted
                    val host = uri?.host?.lowercase(Locale.US).orEmpty()
                    val path = uri?.path?.lowercase(Locale.US).orEmpty()
                    if (path.endsWith("/three.min.js") || path.endsWith("three.min.js")) {
                        val localJs = runCatching {
                            appCtx.assets.open("face-viewer/bgs/vendor/three.min.js")
                        }.getOrNull()
                        if (localJs != null) {
                            return WebResourceResponse("application/javascript", "utf-8", localJs)
                        }
                    }
                    val allowedHttps = scheme == "https" && (
                        host == "fonts.googleapis.com" ||
                            host == "fonts.gstatic.com" ||
                            host == "api.open-meteo.com" ||
                            host == "collectionapi.metmuseum.org" ||
                            host == "images.metmuseum.org" ||
                            host == "openaccess-api.clevelandart.org" ||
                            host == "openaccess-cdn.clevelandart.org" ||
                            host == "en.wikipedia.org" ||
                            host == "upload.wikimedia.org" ||
                            host == "cdnjs.cloudflare.com"
                        )
                    if (allowedHttps) return null
                    return WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        403,
                        "Forbidden",
                        emptyMap(),
                        ByteArrayInputStream(ByteArray(0)),
                    )
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    onLoadSuccess?.invoke()
                    view?.evaluateJavascript(HIDE_SCENE_HUD_JS, null)
                    view?.evaluateJavascript(
                        "window.postMessage({type:'solenne:weather',weatherCode:$latestWeatherCode},'*');",
                        null,
                    )
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        // Forget the failed page so returning to this face retries instead of staying blank.
                        lastLoadedKey = ""
                        onLoadError?.invoke()
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    cached = null
                    lastLoadedKey = ""
                    onLoadError?.invoke()
                    return true
                }
            }
            cached = this
        }
    }
}

private class TouchPassthroughFacesWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : WebView(context, attrs, defStyleAttr) {
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (event?.action == MotionEvent.ACTION_UP) performClick()
        return false
    }
    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = false
    override fun performClick(): Boolean {
        super.performClick()
        return false
    }
}

private val ASSET_REF_REGEX = Regex("asset_ref:([a-f0-9]{16,64})")

private fun hydrateSingleFaceAssets(context: Context, raw: String): String {
    if (!raw.contains("asset_ref:")) return raw
    val dir = File(context.filesDir, "faces_assets")
    return ASSET_REF_REGEX.replace(raw) { m ->
        val hash = m.groupValues[1]
        val f = SolenneSecurityUtils.isCanonicalChildFile(dir, "$hash.txt") ?: return@replace m.value
        if (f.exists()) runCatching { f.readText() }.getOrDefault(m.value) else m.value
    }
}

private fun readPhoneBattery(context: Context): Pair<Int, Boolean> {
    val intent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull() ?: return Pair(-1, false)
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return Pair(pct, charging)
}

private fun parseClockMinutes(raw: String): Int? {
    val clean = raw.trim().uppercase(Locale.US)
    if (clean.isEmpty()) return null
    val isPm = clean.endsWith("PM")
    val isAm = clean.endsWith("AM")
    val core = clean.removeSuffix("PM").removeSuffix("AM").trim()
    val parts = core.split(":")
    if (parts.size < 2) return null
    var h = parts[0].trim().toIntOrNull() ?: return null
    val m = parts[1].trim().take(2).toIntOrNull() ?: return null
    if (isPm && h in 1..11) h += 12
    if (isAm && h == 12) h = 0
    return (h.coerceIn(0, 23) * 60) + m.coerceIn(0, 59)
}

internal fun computeSunProgress(sunrise: String, sunset: String, isDay: Boolean): Double {
    val riseMin = parseClockMinutes(sunrise)
    val setMin = parseClockMinutes(sunset)
    if (riseMin == null || setMin == null || setMin <= riseMin) {
        return if (isDay) 0.5 else 0.0
    }
    val cal = Calendar.getInstance()
    val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    if (nowMin <= riseMin) return 0.0
    if (nowMin >= setMin) return 1.0
    return ((nowMin - riseMin).toDouble() / (setMin - riseMin).toDouble()).coerceIn(0.0, 1.0)
}

private fun fetchStandaloneOpenMeteoWeather(): SyncedWeatherInfo? {
    return runCatching {
        val url = java.net.URL(
            "https://api.open-meteo.com/v1/forecast?latitude=18.5204&longitude=73.8567" +
                "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m,is_day" +
                "&hourly=temperature_2m,weather_code,is_day" +
                "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset" +
                "&timezone=auto&forecast_days=1",
        )
        val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            requestMethod = "GET"
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val root = JSONObject(body)
        val cur = root.optJSONObject("current") ?: return null
        val tempC = cur.optDouble("temperature_2m", Double.NaN)
        if (tempC.isNaN()) return null
        val code = cur.optInt("weather_code", 0)
        val hum = cur.optInt("relative_humidity_2m", 0)
        val wind = cur.optDouble("wind_speed_10m", 0.0)
        val isDay = cur.optInt("is_day", 1) == 1
        val daily = root.optJSONObject("daily")
        val hi = daily?.optJSONArray("temperature_2m_max")?.optDouble(0, tempC) ?: tempC
        val lo = daily?.optJSONArray("temperature_2m_min")?.optDouble(0, tempC) ?: tempC
        val riseRaw = daily?.optJSONArray("sunrise")?.optString(0, "").orEmpty()
        val setRaw = daily?.optJSONArray("sunset")?.optString(0, "").orEmpty()
        val sunrise = riseRaw.substringAfter('T', "06:30").take(5)
        val sunset = setRaw.substringAfter('T', "18:30").take(5)

        val hourlyList = ArrayList<HourlyForecastInfo>()
        val hObj = root.optJSONObject("hourly")
        val hTimes = hObj?.optJSONArray("time")
        val hTemps = hObj?.optJSONArray("temperature_2m")
        val hCodes = hObj?.optJSONArray("weather_code")
        val hDays = hObj?.optJSONArray("is_day")
        val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hTimes != null && hTemps != null && hCodes != null) {
            for (i in 0 until hTimes.length()) {
                val tStr = hTimes.optString(i, "")
                val hr = tStr.substringAfter('T', "").take(2).toIntOrNull() ?: continue
                if (hr > nowHour && hourlyList.size < 5) {
                    hourlyList.add(
                        HourlyForecastInfo(
                            hour = hr,
                            tempC = hTemps.optDouble(i, tempC),
                            weatherCode = hCodes.optInt(i, code),
                            precipProb = 0,
                            isDay = (hDays?.optInt(i, if (hr in 6..18) 1 else 0) ?: 1) == 1,
                        ),
                    )
                }
            }
        }

        val cond = when {
            code == 0 -> "Clear"
            code == 1 -> "Mostly Clear"
            code == 2 -> "Partly Cloudy"
            code == 3 -> "Overcast"
            code in 45..48 -> "Fog"
            code in 51..67 || code in 80..82 -> "Rain"
            code in 71..77 || code in 85..86 -> "Snow"
            code >= 95 -> "Storm"
            else -> "Clear"
        }

        SyncedWeatherInfo(
            hasWeather = true,
            tempC = tempC,
            feelsLikeC = tempC,
            highC = hi,
            lowC = lo,
            humidityPct = hum,
            windKmh = wind,
            weatherCode = code,
            condition = cond,
            isDay = isDay,
            sunrise = sunrise,
            sunset = sunset,
            hourly = hourlyList,
        )
    }.getOrNull()
}
