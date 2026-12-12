package com.solenne.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
                        NowPlayingTestScreen(ui = ui, onUnpair = { client.unpair() })
                    }
                }
            }
        }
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
        if (host.isEmpty() && ui.discoveredHost.isNotEmpty()) {
            host = ui.discoveredHost
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Solenne", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "PC terminal mein 'pair' type kar aur 6-digit code yahan daal.",
            color = Color(0xFF9A9A9A),
            fontSize = 14.sp,
        )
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
        Button(
            onClick = { onPair(host, code) },
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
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
fun NowPlayingTestScreen(ui: SolenneUiState, onUnpair: () -> Unit) {
    var livePosMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(ui.playback, ui.clockOffsetMs) {
        while (true) {
            val pb = ui.playback
            livePosMs = if (pb.state == "playing") {
                val serverNow = System.currentTimeMillis() + ui.clockOffsetMs
                val elapsed = (serverNow - pb.updatedAtMs).coerceAtLeast(0)
                (pb.positionMs + (elapsed * pb.rate).toLong()).coerceAtLeast(0)
            } else {
                pb.positionMs
            }
            delay(250)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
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
                    modifier = Modifier.size(240.dp).clip(RoundedCornerShape(20.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF1A1A1A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("No Art", color = Color(0xFF555555))
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                ui.track?.title?.ifEmpty { "Waiting for music..." } ?: "Waiting for music...",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                ui.track?.artist ?: "",
                color = Color(0xFFB3B3B3),
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!ui.track?.album.isNullOrEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(ui.track?.album ?: "", color = Color(0xFF777777), fontSize = 13.sp, maxLines = 1)
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            val dur = (ui.track?.durationMs ?: 0L).coerceAtLeast(1L)
            val progress = (livePosMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = Color.White,
                trackColor = Color(0xFF2A2A2A),
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMs(livePosMs), color = Color(0xFF9A9A9A), fontSize = 12.sp)
                Text(ui.playback.state.uppercase(), color = Color(0xFF666666), fontSize = 11.sp)
                Text(formatMs(ui.track?.durationMs ?: 0L), color = Color(0xFF9A9A9A), fontSize = 12.sp)
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(totalSec / 60, totalSec % 60)
}