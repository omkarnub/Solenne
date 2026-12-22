package com.solenne.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.abs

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
    ui: SolenneUiState,
    settings: SolenneSettings,
    onPreviewSettings: (SolenneSettings) -> Unit,
    onCommitSettings: (SolenneSettings) -> Unit,
    onPlayPause: () -> Unit,
    onSetNightDimmed: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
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
    var currentIndex by remember(deck.size) {
        val savedId = prefs.getString("selected_face_id", null)
        val idx = if (savedId != null) deck.indexOfFirst { it.id == savedId } else -1
        mutableIntStateOf(if (idx >= 0) idx else 0)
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
    var alignOffsetX by remember {
        mutableStateOf(prefs.getFloat("align_offset_x", 0f))
    }
    LaunchedEffect(alignOffsetX) {
        prefs.edit().putFloat("align_offset_x", alignOffsetX).apply()
    }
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

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 18.dp, end = 18.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⚙", color = Color.White.copy(alpha = 0.82f), fontSize = 16.sp)
                }
            }
        } else {
            var webViewRef by remember { mutableStateOf<WebView?>(null) }
            var viewerReady by remember { mutableStateOf(false) }
            var lastSwipeMs by remember { mutableLongStateOf(0L) }

            // Push active face preset JSON into the live WebView (debounced so rapid swiping never ANRs)
            LaunchedEffect(viewerReady, currentItem?.id, currentItem?.presetJson) {
                val wv = webViewRef ?: return@LaunchedEffect
                val json = currentItem?.presetJson ?: return@LaunchedEffect
                if (!viewerReady || json.isBlank()) return@LaunchedEffect
                delay(140L)
                val slimJson = runCatching {
                    JSONObject(json).apply {
                        remove("thumbnailDataUrl")
                        remove("thumbnailLandscapeDataUrl")
                    }.toString()
                }.getOrDefault(json)
                val quoted = JSONObject.quote(slimJson)
                wv.evaluateJavascript("window.renderFacePreset && window.renderFacePreset($quoted);", null)
            }

            // Push real live telemetry/weather/music/battery data into viewer (zero sample data)
            val liveDataJson = remember(
                ui.syncedWeather,
                ui.track,
                ui.playback,
                ui.systemStats,
                ui.notifications,
            ) {
                buildSolenneLiveDataJson(context, ui)
            }
            LaunchedEffect(viewerReady, liveDataJson) {
                val wv = webViewRef ?: return@LaunchedEffect
                if (!viewerReady) return@LaunchedEffect
                val quoted = JSONObject.quote(liveDataJson)
                wv.evaluateJavascript("window.setSolenneData && window.setSolenneData($quoted);", null)
            }

            // Apply saved per-device horizontal optical alignment offset
            LaunchedEffect(viewerReady, alignOffsetX) {
                val wv = webViewRef ?: return@LaunchedEffect
                if (!viewerReady) return@LaunchedEffect
                wv.evaluateJavascript("window.setFaceOffset && window.setFaceOffset($alignOffsetX, 0);", null)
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

            // Single persistent live WebView rendering the actual face
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(android.graphics.Color.BLACK)
                        isClickable = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        setOnTouchListener { _, _ -> false }
                        this@apply.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = true
                            allowContentAccess = true
                            @Suppress("DEPRECATION")
                            allowFileAccessFromFileURLs = true
                            @Suppress("DEPRECATION")
                            allowUniversalAccessFromFileURLs = true
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                viewerReady = true
                                val json = currentItem?.presetJson.orEmpty()
                                if (json.isNotBlank()) {
                                    val slimJson = runCatching {
                                        JSONObject(json).apply {
                                            remove("thumbnailDataUrl")
                                            remove("thumbnailLandscapeDataUrl")
                                        }.toString()
                                    }.getOrDefault(json)
                                    val quoted = JSONObject.quote(slimJson)
                                    view?.evaluateJavascript(
                                        "window.renderFacePreset && window.renderFacePreset($quoted);",
                                        null,
                                    )
                                }
                                val quotedData = JSONObject.quote(liveDataJson)
                                view?.evaluateJavascript(
                                    "window.setSolenneData && window.setSolenneData($quotedData);",
                                    null,
                                )
                                view?.evaluateJavascript(
                                    "window.setFaceOffset && window.setFaceOffset($alignOffsetX, 0);",
                                    null,
                                )
                            }
                        }
                        loadUrl("file:///android_asset/face-viewer/viewer.html")
                        webViewRef = this
                    }
                },
            )

            // Dock Mode: gently dim clock + background when PC locks or after inactivity timeout
            var lastTouchMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            var tapWakeUntilMs by remember { mutableLongStateOf(0L) }
            var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            val latestPcLocked by rememberUpdatedState(ui.pcLocked)

            LaunchedEffect(settings.dockModeEnabled, settings.dockIdleTimeoutSec, ui.pcLocked) {
                if (!settings.dockModeEnabled) return@LaunchedEffect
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

            val dockDimAlpha by animateFloatAsState(
                targetValue = if (isDockDimmed) 0.44f else 0f,
                animationSpec = tween(durationMillis = 700),
                label = "dockModeDim",
            )

            if (dockDimAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dockDimAlpha)),
                )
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

            // Minimal auto-fading HUD (hidden during normal display so face stays pure)
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.52f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = currentItem?.name.orEmpty(),
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 18.dp, start = 18.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.52f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "◀",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                alignOffsetX = ((alignOffsetX - 0.5f).coerceIn(-12f, 12f))
                                hudTrigger++
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    val offsetLabel = if (alignOffsetX == 0f) "0%" else String.format("%+.1f%%", alignOffsetX)
                    Text(
                        text = offsetLabel,
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                alignOffsetX = 0f
                                hudTrigger++
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                    Text(
                        text = "▶",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                alignOffsetX = ((alignOffsetX + 0.5f).coerceIn(-12f, 12f))
                                hudTrigger++
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⚙", color = Color.White.copy(alpha = 0.88f), fontSize = 16.sp)
                }
            }
        }
    }
}

private fun buildSolenneLiveDataJson(context: Context, ui: SolenneUiState): String {
    val root = JSONObject()

    // Real Android phone battery
    val batteryIntent = runCatching {
        context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    if (batteryIntent != null) {
        val level = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = batteryIntent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            status == android.os.BatteryManager.BATTERY_STATUS_FULL
        root.put(
            "battery",
            JSONObject()
                .put("phone", pct)
                .put("charging", charging),
        )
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
            root.put(
                "sun",
                JSONObject()
                    .put("nextType", if (w.isDay) "Sunset" else "Sunrise")
                    .put("nextTime", if (w.isDay) w.sunset else w.sunrise)
                    .put("rise", w.sunrise)
                    .put("set", w.sunset)
                    .put("progress", if (w.isDay) 0.5 else 0.0),
            )
        }
    }

    // Real music track & playback
    val tr = ui.track
    if (tr != null && tr.title.isNotBlank()) {
        val pb = ui.playback
        val dur = tr.durationMs.coerceAtLeast(1L)
        val pos = pb.positionMs.coerceIn(0L, dur)
        val pct = ((pos * 100L) / dur).toInt().coerceIn(0, 100)
        fun fmtMs(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            return "${totalSec / 60}:${(totalSec % 60).toString().padStart(2, '0')}"
        }
        root.put(
            "music",
            JSONObject()
                .put("title", tr.title)
                .put("artist", tr.artist)
                .put("elapsed", fmtMs(pos))
                .put("total", fmtMs(dur))
                .put("pct", pct)
                .put("lyric", ""),
        )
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
        root.put(
            "network",
            JSONObject()
                .put("down", String.format(java.util.Locale.US, "%.1f", stats.netDownMbps))
                .put("up", String.format(java.util.Locale.US, "%.1f", stats.netUpMbps))
                .put("ping", "—")
                .put("points", org.json.JSONArray()),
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
