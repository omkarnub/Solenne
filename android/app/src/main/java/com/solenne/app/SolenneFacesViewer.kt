package com.solenne.app

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewAssetLoader
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// Solenne Faces — Minimal Live Vertical Swipe Deck (Android)
//   - Single persistent WebView renders the actual pushed faces at 60fps
//   - Exact aspect-locked layout stage prevents any misalignment across devices
//   - Strict vertical axis lock + debounce prevents glitches with 4-5+ faces
//   - Pure full-screen face with auto-fading HUD on swipe or tap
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
        if (deck.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF06070B),
                                Color(0xFF0A0C12),
                                Color(0xFF050608),
                            ),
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

                MinimalSettingsIcon(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 14.dp, end = 14.dp),
                )
            }
        } else {
            var webViewRef by remember { mutableStateOf<WebView?>(null) }
            var viewerReady by remember { mutableStateOf(false) }
            var lastSwipeMs by remember { mutableLongStateOf(0L) }
            var lastPushedPresetKey by remember { mutableStateOf("") }
            var lastPushedLiveData by remember { mutableStateOf("") }



            // GPU-composited obsidian veil for silky fade-out -> swap -> fade-in between Faces
            val faceSwapVeil = remember { Animatable(0f) }

            val faceHasWidgets = remember(currentItem?.id, currentItem?.presetJson) {
                val raw = currentItem?.presetJson.orEmpty()
                raw.contains("\"type\":\"widget\"") || raw.contains("\"type\": \"widget\"")
            }

            // Auto-Cycle Faces on user-selected schedule (quietly cross-fades to the next face)
            LaunchedEffect(isActivePage, settings.faceAutoCycleMin, deck.size, safeIndex) {
                if (!isActivePage || settings.faceAutoCycleMin <= 0 || deck.size <= 1) return@LaunchedEffect
                delay(settings.faceAutoCycleMin.toLong() * 60_000L)
                currentIndex = (safeIndex + 1) % deck.size
            }

            // Push active face preset JSON into the live WebView (pre-rendered on first load;
            // silky fade-out -> swap -> fade-in on subsequent face switches; strips legacy music widgets)
            LaunchedEffect(viewerReady, currentItem?.id, currentItem?.presetJson, settings.clock24Hour) {
                val wv = webViewRef ?: return@LaunchedEffect
                val json = currentItem?.presetJson ?: return@LaunchedEffect
                if (!viewerReady || json.isBlank()) return@LaunchedEffect
                val key = "${currentItem?.id}:${json.hashCode()}:${settings.clock24Hour}"
                if (key == lastPushedPresetKey) return@LaunchedEffect
                val isSwap = lastPushedPresetKey.isNotEmpty()
                try {
                    if (isSwap) {
                        faceSwapVeil.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 175, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                        )
                    }
                    val quoted = withContext(Dispatchers.IO) {
                        val hydrated = hydrateSingleFaceAssets(context, json)
                        val slimJson = runCatching {
                            JSONObject(hydrated).apply {
                                remove("thumbnailDataUrl")
                                remove("thumbnailLandscapeDataUrl")
                                // Strip legacy music widgets and sync Android 12h/24h setting into clock layers
                                fun sanitizeLayers(container: JSONObject) {
                                    container.optJSONArray("layers")?.let { arr ->
                                        val kept = org.json.JSONArray()
                                        for (i in 0 until arr.length()) {
                                            val layer = arr.optJSONObject(i) ?: continue
                                            val lType = layer.optString("type", "")
                                            val wType = layer.optString("widgetType", layer.optString("widget", "")).lowercase()
                                            val isMusicWidget = lType == "widget" && (
                                                wType == "music" ||
                                                wType == "now_playing_art" ||
                                                wType.startsWith("music:") ||
                                                wType.startsWith("now_playing")
                                            )
                                            if (!isMusicWidget) {
                                                if (lType == "clock") {
                                                    layer.put("hour24", settings.clock24Hour)
                                                }
                                                kept.put(layer)
                                            }
                                        }
                                        container.put("layers", kept)
                                    }
                                }
                                sanitizeLayers(this)
                                optJSONObject("landscape")?.let { sanitizeLayers(it) }
                                optJSONObject("portrait")?.let { sanitizeLayers(it) }
                            }.toString()
                        }.getOrDefault(hydrated)
                        JSONObject.quote(slimJson)
                    }
                    lastPushedPresetKey = key
                    if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive != true || webViewRef !== wv) return@LaunchedEffect
                    wv.evaluateJavascript("window.renderFacePreset && window.renderFacePreset($quoted);", null)
                    if (isSwap) {
                        delay(45L)
                        faceSwapVeil.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                        )
                    }
                } finally {
                    if (faceSwapVeil.value > 0.001f && !isSwap) {
                        faceSwapVeil.snapTo(0f)
                    }
                }
            }
            // Safety guard: ensure cross-fade veil always clears if a rapid swipe cancels mid-fade
            LaunchedEffect(lastPushedPresetKey) {
                if (faceSwapVeil.value > 0.001f) {
                    faceSwapVeil.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    )
                }
            }

            // Push real live telemetry/weather/battery data ONLY when Faces is active AND the face has widgets
            LaunchedEffect(
                viewerReady,
                isActivePage,
                faceHasWidgets,
                ui.syncedWeather,
                ui.systemStats,
                ui.notifications,
            ) {
                val wv = webViewRef ?: return@LaunchedEffect
                if (!viewerReady || !isActivePage || !faceHasWidgets) return@LaunchedEffect
                val payload = withContext(Dispatchers.Default) {
                    buildSolenneLiveDataJson(context, ui)
                }
                if (payload == lastPushedLiveData) return@LaunchedEffect
                lastPushedLiveData = payload
                if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive != true || webViewRef !== wv) return@LaunchedEffect
                val quoted = JSONObject.quote(payload)
                wv.evaluateJavascript("window.setSolenneData && window.setSolenneData($quoted);", null)
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, webViewRef) {
                val observer = LifecycleEventObserver { _, event ->
                    val wv = webViewRef ?: return@LifecycleEventObserver
                    when (event) {
                        Lifecycle.Event.ON_PAUSE -> wv.onPause()
                        Lifecycle.Event.ON_RESUME -> wv.onResume()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            DisposableEffect(Unit) {
                onDispose {
                    webViewRef?.apply {
                        stopLoading()
                        destroy()
                    }
                    webViewRef = null
                }
            }

            // Single persistent live WebView rendering the actual face via secure WebViewAssetLoader
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val customFontsDir = File(ctx.filesDir, "custom_fonts").apply { mkdirs() }
                    val assetLoader = WebViewAssetLoader.Builder()
                        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                        .addPathHandler("/custom-fonts/") { relPath ->
                            val cleanName = relPath.substringAfterLast('/').takeIf { it.isNotBlank() } ?: return@addPathHandler null
                            if (cleanName.startsWith('.') || cleanName.contains("..")) return@addPathHandler null
                            val stem = cleanName.substringBeforeLast('.')
                            if (!SolenneSecurityUtils.isSafeFontStem(stem)) return@addPathHandler null
                            val target = SolenneSecurityUtils.isCanonicalChildFile(customFontsDir, cleanName) ?: return@addPathHandler null
                            if (!target.isFile) return@addPathHandler null
                            val lower = target.name.lowercase(java.util.Locale.US)
                            val mime = when {
                                lower.endsWith(".otf") -> "font/otf"
                                lower.endsWith(".ttf") -> "font/ttf"
                                else -> return@addPathHandler null
                            }
                            runCatching {
                                WebResourceResponse(
                                    mime,
                                    null,
                                    200,
                                    "OK",
                                    mapOf("X-Content-Type-Options" to "nosniff"),
                                    target.inputStream(),
                                )
                            }.getOrNull()
                        }
                        .build()

                    TouchPassthroughFacesWebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(android.graphics.Color.BLACK)
                        isClickable = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        this@apply.settings.apply {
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
                                val target = request?.url?.toString() ?: return true
                                return target != FACE_VIEWER_URL
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): WebResourceResponse? {
                                val uri = request?.url
                                val intercepted = uri?.let { assetLoader.shouldInterceptRequest(it) }
                                if (intercepted != null) return intercepted
                                // Block all outbound/external network fetches from the faces WebView.
                                return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    403,
                                    "Forbidden",
                                    emptyMap(),
                                    java.io.ByteArrayInputStream(ByteArray(0)),
                                )
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                val fontsArr = org.json.JSONArray()
                                customFontsDir.listFiles()?.forEach { f ->
                                    val low = f.name.lowercase(java.util.Locale.US)
                                    val stem = f.nameWithoutExtension
                                    if (f.isFile && SolenneSecurityUtils.isSafeFontStem(stem) && (low.endsWith(".ttf") || low.endsWith(".otf"))) {
                                        fontsArr.put(
                                            JSONObject()
                                                .put("id", "user_${stem.lowercase(java.util.Locale.US).replace(' ', '_')}")
                                                .put("name", stem)
                                                .put("url", "https://appassets.androidplatform.net/custom-fonts/${android.net.Uri.encode(f.name)}"),
                                        )
                                    }
                                }
                                if (fontsArr.length() > 0) {
                                    val quoted = JSONObject.quote(fontsArr.toString())
                                    view?.evaluateJavascript(
                                        "window.setSolenneCustomFonts && window.setSolenneCustomFonts($quoted);",
                                        null,
                                    )
                                }
                                viewerReady = true
                            }
                        }
                        loadUrl(FACE_VIEWER_URL)
                        webViewRef = this
                    }
                },
            )

            // Dock Mode: gently dim clock + background when PC locks or after inactivity timeout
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

            // Clear temporary tap-wake once PC unlocks so next lock dims immediately
            LaunchedEffect(ui.pcLocked) {
                if (!ui.pcLocked) {
                    tapWakeUntilMs = 0L
                    lastTouchMs = System.currentTimeMillis()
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

            // OLED burn-in protection: nudge bright clock/layer container +-4px every 60s while in standby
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
            val standbyBrightness = (settings.dockBgDimPct.coerceIn(10, 60) / 100f)

            // Dim ONLY the background stage in Standby/Dock Mode — clock, date & widgets stay 100% bright
            LaunchedEffect(viewerReady, isDockDimmed, standbyBrightness, standbyShiftStep, currentItem?.id) {
                val wv = webViewRef ?: return@LaunchedEffect
                if (!viewerReady) return@LaunchedEffect
                val dimFlag = if (isDockDimmed) "true" else "false"
                val shiftCoords = listOf(0 to 0, 4 to 0, 4 to 4, 0 to 4, -4 to 4, -4 to 0, -4 to -4, 0 to -4)
                val (sx, sy) = if (isDockDimmed) shiftCoords[standbyShiftStep % shiftCoords.size] else (0 to 0)
                val bStr = String.format(java.util.Locale.US, "%.2f", standbyBrightness)
                val js = "(function(dim,br,sx,sy){" +
                    "var s=document.getElementById('solenne-standby-bg-dim-style');" +
                    "if(!s){s=document.createElement('style');s.id='solenne-standby-bg-dim-style';" +
                    "s.textContent='#bgStage,.bg-stage,#wzBgStage{transition:filter 700ms ease !important;}" +
                    "#layers,#wzLayers,.layers{transition:transform 1200ms ease !important;}';" +
                    "document.head.appendChild(s);}" +
                    "var bg=document.getElementById('bgStage')||document.querySelector('.bg-stage')||document.getElementById('wzBgStage');" +
                    "if(bg){bg.style.filter=dim?('brightness('+br+')'):'';}" +
                    "var ly=document.getElementById('layers')||document.getElementById('wzLayers')||document.querySelector('.layers');" +
                    "if(ly){ly.style.transform=(dim&&(sx||sy))?('translate('+sx+'px,'+sy+'px)'):'';}" +
                    "})(" + dimFlag + "," + bStr + "," + sx + "," + sy + ");"
                wv.evaluateJavascript(js, null)
            }

            // Fast, glitch-free vertical swipe layer (triggers immediately past threshold,
            // passes horizontal swipes untouched to HorizontalPager, plus tap-to-wake / HUD)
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

            // Ultra-minimal auto-fading face name (bare floating typography, zero pill/card)
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(260)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp),
            ) {
                val baseName = currentItem?.name.orEmpty().uppercase()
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

            // Obsidian cross-fade veil over WebView when switching between Faces
            if (faceSwapVeil.value > 0.002f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = faceSwapVeil.value }
                        .background(Color(0xFF060607)),
                )
            }

            // Minimal bare single-line Now Playing caption (no card/pill; only when music is actively playing)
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

            // Minimal bare vector settings gear (no card, circle, or button chrome)
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(260)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 14.dp),
            ) {
                MinimalSettingsIcon(onClick = onOpenSettings)
            }
        }
    }
}

private const val FACE_VIEWER_URL = "https://appassets.androidplatform.net/assets/face-viewer/viewer.html"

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

@Volatile private var cachedBatteryMs: Long = 0L
@Volatile private var cachedBatteryPct: Int = -1
@Volatile private var cachedBatteryCharging: Boolean = false

private fun buildSolenneLiveDataJson(context: Context, ui: SolenneUiState): String {
    val root = JSONObject()

    // Real Android phone battery (cached for 30s to avoid synchronous Binder IPC every second)
    val now = System.currentTimeMillis()
    if (cachedBatteryPct < 0 || now - cachedBatteryMs > 30_000L) {
        val batteryIntent = runCatching {
            context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        if (batteryIntent != null) {
            val level = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val scale = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            cachedBatteryPct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 0
            cachedBatteryCharging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                status == android.os.BatteryManager.BATTERY_STATUS_FULL
            cachedBatteryMs = now
        }
    }
    if (cachedBatteryPct >= 0 || ui.systemStats?.batteryPct != null) {
        val batObj = JSONObject()
        if (cachedBatteryPct >= 0) {
            batObj.put("phone", cachedBatteryPct)
            batObj.put("charging", cachedBatteryCharging)
        }
        ui.systemStats?.batteryPct?.let { pcPct ->
            batObj.put("pc", pcPct.coerceIn(0, 100))
            batObj.put("pcCharging", ui.systemStats.batteryCharging)
        }
        root.put("battery", batObj)
    }

    // Real synced weather + sunrise/sunset
    val w = ui.syncedWeather
    if (w != null && w.hasWeather) {
        val isF = w.weatherUnit.equals("F", ignoreCase = true)
        fun fmtTemp(c: Double): String {
            val v = if (isF) (c * 9.0 / 5.0 + 32.0) else c
            return "${Math.round(v)}°"
        }
        val hourlyArr = org.json.JSONArray()
        for (h in w.hourly.take(4)) {
            hourlyArr.put(org.json.JSONArray().put("${h.hour}h").put(fmtTemp(h.tempC)))
        }
        root.put(
            "weather",
            JSONObject()
                .put("temp", fmtTemp(w.tempC))
                .put("hi", fmtTemp(w.highC))
                .put("lo", fmtTemp(w.lowC))
                .put("cond", w.condition)
                .put("city", w.city)
                .put("hum", "${w.humidityPct}%")
                .put("wind", "${Math.round(w.windKmh)} km/h")
                .put("weatherCode", w.weatherCode)
                .put("hourly", hourlyArr),
        )
        if (w.sunrise.isNotBlank() || w.sunset.isNotBlank()) {
            val sunProg = computeSunProgress(w.sunrise, w.sunset, w.isDay)
            root.put(
                "sun",
                JSONObject()
                    .put("nextType", if (w.isDay) "Sunset" else "Sunrise")
                    .put("nextTime", if (w.isDay) w.sunset else w.sunrise)
                    .put("rise", w.sunrise)
                    .put("set", w.sunset)
                    .put("progress", sunProg),
            )
        }
    }

    // Real PC telemetry & network
    val stats = ui.systemStats
    if (stats != null) {
        root.put(
            "pcTelemetry",
            JSONObject()
                .put("cpu", Math.round(stats.cpuPct))
                .put("cpuTemp", stats.cpuTempC?.let { Math.round(it) } ?: 0)
                .put("gpu", Math.round(stats.gpuPct))
                .put("gpuTemp", stats.gpuTempC?.let { Math.round(it) } ?: 0)
                .put("ramPct", Math.round(stats.ramPct))
                .put("ramText", String.format(java.util.Locale.US, "%.1fG", stats.ramUsedGb)),
        )
        val netPts = org.json.JSONArray()
        for (pt in ui.netDownHistory.takeLast(16)) {
            netPts.put((pt.coerceAtLeast(0f) * 100f).toInt() / 100.0)
        }
        root.put(
            "network",
            JSONObject()
                .put("down", String.format(java.util.Locale.US, "%.1f", stats.netDownMbps))
                .put("up", String.format(java.util.Locale.US, "%.1f", stats.netUpMbps))
                .put("ping", "—")
                .put("points", netPts),
        )
    }

    // Real notifications
    if (ui.notifications.isNotEmpty()) {
        val arr = org.json.JSONArray()
        for (n in ui.notifications.take(2)) {
            arr.put(
                JSONObject()
                    .put("app", n.title)
                    .put("text", n.body)
                    .put("time", ""),
            )
        }
        root.put(
            "notifications",
            JSONObject()
                .put("unread", ui.notifications.size)
                .put("items", arr),
        )
    }

    return root.toString()
}

private fun parseClockMinutes(raw: String): Int? {
    val clean = raw.trim().uppercase(java.util.Locale.US)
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

private fun computeSunProgress(sunrise: String, sunset: String, isDay: Boolean): Double {
    val riseMin = parseClockMinutes(sunrise)
    val setMin = parseClockMinutes(sunset)
    if (riseMin == null || setMin == null || setMin <= riseMin) {
        return if (isDay) 0.5 else 0.0
    }
    val cal = java.util.Calendar.getInstance()
    val nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
    if (nowMin <= riseMin) return 0.0
    if (nowMin >= setMin) return 1.0
    return ((nowMin - riseMin).toDouble() / (setMin - riseMin).toDouble()).coerceIn(0.0, 1.0)
}

@Composable
private fun MinimalSettingsIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(19.dp)) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val sw = 1.6.dp.toPx()
            val stroke = Stroke(width = sw, cap = StrokeCap.Round)
            val tint = Color.White.copy(alpha = 0.78f)
            val ringR = size.minDimension * 0.30f
            val innerR = size.minDimension * 0.13f
            val toothStart = size.minDimension * 0.36f
            val toothEnd = size.minDimension * 0.48f

            // Subtle dark shadow pass for legibility on bright wallpapers
            val shadowTint = Color.Black.copy(alpha = 0.35f)
            val shadowStroke = Stroke(width = sw * 1.9f, cap = StrokeCap.Round)
            drawCircle(color = shadowTint, radius = ringR, center = Offset(cx, cy), style = shadowStroke)
            for (i in 0 until 8) {
                val a = (i * 45.0) * PI / 180.0
                val ca = cos(a).toFloat()
                val sa = sin(a).toFloat()
                drawLine(
                    color = shadowTint,
                    start = Offset(cx + ca * toothStart, cy + sa * toothStart),
                    end = Offset(cx + ca * toothEnd, cy + sa * toothEnd),
                    strokeWidth = sw * 1.9f,
                    cap = StrokeCap.Round,
                )
            }

            // Crisp monochrome gear stroke
            drawCircle(color = tint, radius = ringR, center = Offset(cx, cy), style = stroke)
            drawCircle(color = tint, radius = innerR, center = Offset(cx, cy), style = stroke)
            for (i in 0 until 8) {
                val a = (i * 45.0) * PI / 180.0
                val ca = cos(a).toFloat()
                val sa = sin(a).toFloat()
                drawLine(
                    color = tint,
                    start = Offset(cx + ca * toothStart, cy + sa * toothStart),
                    end = Offset(cx + ca * toothEnd, cy + sa * toothEnd),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
