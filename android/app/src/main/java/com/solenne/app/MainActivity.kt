package com.solenne.app

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private lateinit var client: SolenneClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        client = SolenneClient(applicationContext)
        client.start()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF141414))) {
                val ui by client.state.collectAsState()
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    if (!ui.isPaired) {
                        PairingScreen(ui = ui, onPair = { host, code -> client.pair(host, code) })
                    } else {
                        NowPlayingControlScreen(
                            ui = ui,
                            onPlayPause = { client.playPause() },
                            onNext = { client.nextTrack() },
                            onPrev = { client.prevTrack() },
                            onSeek = { client.seekTo(it) },
                            onVolume = { client.setVolume(it) },
                            onToggleMute = { client.toggleMute() },
                            onUnpair = { client.unpair() },
                        )
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (client.state.value.isConnected) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    client.stepVolume(+4)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    client.stepVolume(-4)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        client.stop()
    }
}

@Composable
fun PairingScreen(ui: SolenneUiState, onPair: (String, String) -> Unit) {
    var host by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    LaunchedEffect(ui.discoveredHost) {
        if (host.isEmpty() && ui.discoveredHost.isNotEmpty()) host = ui.discoveredHost
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Solenne", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("PC terminal mein 'pair' type kar aur 6-digit code daal.", color = Color(0xFF9A9A9A), fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = host,
            onValueChange = { host = it },
            label = { Text("PC IP (auto-filled by Wi-Fi)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { if (it.length <= 6) code = it },
            label = { Text("6-digit Pairing Code") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onPair(host, code) }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text("Pair with PC")
        }
        if (ui.errorText != null) {
            Spacer(Modifier.height(12.dp))
            Text(ui.errorText, color = Color(0xFFFF6B6B), fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        Text(ui.statusText, color = Color(0xFF777777), fontSize = 12.sp)
    }
}

@Composable
fun NowPlayingControlScreen(
    ui: SolenneUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onUnpair: () -> Unit,
) {
    var livePosMs by remember { mutableLongStateOf(0L) }
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragSeekFraction by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(ui.playback, ui.clockOffsetMs) {
        while (true) {
            val pb = ui.playback
            if (!isDraggingSeek) {
                livePosMs = if (pb.state == "playing") {
                    val serverNow = System.currentTimeMillis() + ui.clockOffsetMs
                    val elapsed = (serverNow - pb.updatedAtMs).coerceAtLeast(0)
                    (pb.positionMs + (elapsed * pb.rate).toLong()).coerceAtLeast(0)
                } else {
                    pb.positionMs
                }
            }
            delay(250)
        }
    }

    val dur = (ui.track?.durationMs ?: 0L).coerceAtLeast(1L)
    val sliderVal = if (isDraggingSeek) dragSeekFraction else (livePosMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    val shownPosMs = if (isDraggingSeek) (dragSeekFraction * dur).toLong() else livePosMs

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                ui.statusText,
                color = if (ui.isConnected) Color(0xFF6EE7B7) else Color(0xFFFBBF24),
                fontSize = 13.sp,
            )
            TextButton(onClick = onUnpair) {
                Text("Unpair", color = Color(0xFF888888), fontSize = 12.sp)
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val bmp = ui.thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Album Art",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(210.dp).clip(RoundedCornerShape(20.dp)),
                )
            } else {
                Box(
                    modifier = Modifier.size(210.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF1A1A1A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("No Art", color = Color(0xFF555555))
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                ui.track?.title?.ifEmpty { "Waiting for music..." } ?: "Waiting for music...",
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                ui.track?.artist ?: "",
                color = Color(0xFFB3B3B3),
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = sliderVal,
                onValueChange = {
                    isDraggingSeek = true
                    dragSeekFraction = it
                },
                onValueChangeFinished = {
                    onSeek((dragSeekFraction * dur).toLong())
                    isDraggingSeek = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color(0xFF2E2E2E),
                ),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMs(shownPosMs), color = Color(0xFF9A9A9A), fontSize = 12.sp)
                Text(formatMs(ui.track?.durationMs ?: 0L), color = Color(0xFF9A9A9A), fontSize = 12.sp)
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(onClick = onPrev, shape = CircleShape) {
                    Text("⏮", fontSize = 20.sp)
                }
                Button(
                    onClick = onPlayPause,
                    shape = CircleShape,
                    modifier = Modifier.size(64.dp),
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                ) {
                    Text(if (ui.playback.state == "playing") "⏸" else "▶", fontSize = 24.sp)
                }
                FilledTonalButton(onClick = onNext, shape = CircleShape) {
                    Text("⏭", fontSize = 20.sp)
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onToggleMute, contentPadding = PaddingValues(4.dp)) {
                    Text(if (ui.isMuted) "🔇" else "🔊", fontSize = 18.sp)
                }
                Slider(
                    value = ui.volume.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onVolume(it.toInt()) },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFD4D4D4),
                        activeTrackColor = Color(0xFFD4D4D4),
                        inactiveTrackColor = Color(0xFF2A2A2A),
                    ),
                )
                Text("${ui.volume}%", color = Color(0xFF9A9A9A), fontSize = 12.sp, modifier = Modifier.width(38.dp))
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(totalSec / 60, totalSec % 60)
}
