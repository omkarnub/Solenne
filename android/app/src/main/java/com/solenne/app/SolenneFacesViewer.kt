package com.solenne.app

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
    var currentIndex by remember(deck.size) { mutableIntStateOf(0) }
    val safeIndex = if (deck.isEmpty()) 0 else currentIndex.coerceIn(0, deck.lastIndex)
    val currentItem = deck.getOrNull(safeIndex)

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

            // Push active face preset JSON into the live WebView whenever selection changes
            LaunchedEffect(viewerReady, currentItem?.id, currentItem?.presetJson) {
                val wv = webViewRef ?: return@LaunchedEffect
                val json = currentItem?.presetJson ?: return@LaunchedEffect
                if (!viewerReady || json.isBlank()) return@LaunchedEffect
                val quoted = JSONObject.quote(json)
                wv.evaluateJavascript("window.renderFacePreset && window.renderFacePreset($quoted);", null)
            }

            // Forward live weather code to weather sky shader
            val weatherCode = ui.syncedWeather?.weatherCode ?: 0
            LaunchedEffect(viewerReady, weatherCode) {
                val wv = webViewRef ?: return@LaunchedEffect
                if (!viewerReady) return@LaunchedEffect
                wv.evaluateJavascript("window.setSolenneWeather && window.setSolenneWeather($weatherCode);", null)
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
                                    val quoted = JSONObject.quote(json)
                                    view?.evaluateJavascript(
                                        "window.renderFacePreset && window.renderFacePreset($quoted);",
                                        null,
                                    )
                                }
                                view?.evaluateJavascript(
                                    "window.setSolenneWeather && window.setSolenneWeather($weatherCode);",
                                    null,
                                )
                            }
                        }
                        loadUrl("file:///android_asset/face-viewer/viewer.html")
                        webViewRef = this
                    }
                },
            )

            // Fast, glitch-free vertical swipe layer (triggers immediately past threshold,
            // never waits on parent cancellation, plus tap-to-show minimal HUD)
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
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    val label = currentItem?.name.orEmpty()
                    Text(
                        text = if (deck.size > 1) "$label  ·  ${safeIndex + 1} / ${deck.size}" else label,
                        color = Color.White.copy(alpha = 0.9f),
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
