package com.solenne.app

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class SolennePairStep {
    WELCOME,
    CHOOSE_MODE,
    CODE_ENTRY,
    LINK_ENTRY,
}

/**
 * Monochrome v134 onboarding & Protocol v2 pairing screen.
 * Preserves main's Keystore-backed TLS cert pinning, explicit human SAS confirmation,
 * and pinned QR/link v2 pairing while keeping the calm monochrome v134 aesthetic.
 */
@Composable
fun SolennePairScreen(
    ui: SolenneUiState,
    onPair: (String, String) -> Unit,
    onRescan: () -> Unit,
    onPairUri: (String) -> Unit = {},
    onConfirmSas: () -> Unit = {},
    onRejectSas: () -> Unit = {},
    isFirstTimeWalkthrough: Boolean = true,
) {
    val context = LocalContext.current
    val hostActivity = context as? android.app.Activity
    DisposableEffect(hostActivity) {
        SolenneSecureOverlayGuard.acquire(hostActivity?.window, "pairing_screen")
        onDispose {
            SolenneSecureOverlayGuard.release(hostActivity?.window, "pairing_screen")
        }
    }

    var step by remember(isFirstTimeWalkthrough) {
        mutableStateOf(
            if (isFirstTimeWalkthrough) SolennePairStep.WELCOME else SolennePairStep.CHOOSE_MODE,
        )
    }
    var selectedWired by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf(ui.discoveredHost) }
    var code by remember { mutableStateOf("") }
    var pairLink by remember { mutableStateOf("") }

    LaunchedEffect(ui.discoveredHost) {
        if (!selectedWired && ui.discoveredHost.isNotEmpty() && host.isBlank()) {
            host = ui.discoveredHost
        }
    }

    // Automatically reveal code entry if an active SAS prompt arrives.
    LaunchedEffect(ui.pairPendingSas) {
        if (ui.pairPendingSas != null && step != SolennePairStep.CODE_ENTRY) {
            step = SolennePairStep.CODE_ENTRY
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060607))
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Minimal monochrome brand mark dot + title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
                Text(
                    text = "Solenne",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = (-0.6).sp,
                )
            }

            Spacer(Modifier.height(10.dp))

            // Protocol v2 explicit human-in-the-loop SAS verification card
            AnimatedVisibility(
                visible = ui.pairPendingSas != null,
                enter = fadeIn(tween(220)) + expandVertically(),
                exit = fadeOut(tween(180)) + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 18.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF121418))
                        .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(18.dp))
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "VERIFY MATCHING CODE ON PC",
                        color = Color(0xFF9EA6B2),
                        fontSize = 11.sp,
                        letterSpacing = 1.4.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = ui.pairPendingSas.orEmpty(),
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (ui.pairSasConfirmed) {
                            "Code confirmed. Waiting for PC approval..."
                        } else {
                            "Confirm this exact code matches your PC before pairing."
                        },
                        color = Color(0xFFB4BAC4),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (!ui.pairSasConfirmed) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = onRejectSas) {
                                Text("Cancel", color = Color(0xFFFF6B6B), fontSize = 13.sp)
                            }
                            FrostedGlassButton(
                                onClick = onConfirmSas,
                                shape = RoundedCornerShape(10.dp),
                                topAlpha = 0.28f,
                                bottomAlpha = 0.14f,
                                modifier = Modifier.height(38.dp),
                            ) {
                                Text(
                                    text = "Codes Match · Confirm",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                )
                            }
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "pair_step",
            ) { currentStep ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (currentStep) {
                        SolennePairStep.WELCOME -> {
                            Text(
                                text = "Your calm desk companion for Windows — media, synced lyrics, custom faces, and a monochrome macro deck.",
                                color = Color(0xFF9A9AA2),
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                lineHeight = 20.sp,
                            )
                            Spacer(Modifier.height(28.dp))
                            FrostedGlassButton(
                                onClick = { step = SolennePairStep.CHOOSE_MODE },
                                shape = RoundedCornerShape(14.dp),
                                topAlpha = 0.24f,
                                bottomAlpha = 0.11f,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                            ) {
                                Text("Get Started", color = Color.White, fontSize = 15.sp)
                            }
                        }

                        SolennePairStep.CHOOSE_MODE -> {
                            Text(
                                text = "Choose how to connect to your PC.",
                                color = Color(0xFF9A9AA2),
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(20.dp))
                            PairModeCard(
                                title = "Wi-Fi (6-digit Code)",
                                subtitle = "Encrypted TLS with visual SAS verification",
                                onClick = {
                                    selectedWired = false
                                    if (host == "127.0.0.1") host = ui.discoveredHost
                                    step = SolennePairStep.CODE_ENTRY
                                },
                            )
                            Spacer(Modifier.height(10.dp))
                            PairModeCard(
                                title = "Wired USB (127.0.0.1)",
                                subtitle = "Low-latency local tunnel via Solenne PC",
                                onClick = {
                                    selectedWired = true
                                    host = "127.0.0.1"
                                    step = SolennePairStep.CODE_ENTRY
                                },
                            )
                            Spacer(Modifier.height(10.dp))
                            PairModeCard(
                                title = "Pinned Pairing Link v2",
                                subtitle = "Paste solenne://pair?v=2 link with pinned cert",
                                onClick = { step = SolennePairStep.LINK_ENTRY },
                            )
                        }

                        SolennePairStep.CODE_ENTRY -> {
                            Text(
                                text = if (selectedWired) {
                                    "Enter the 6-digit code shown on Solenne PC."
                                } else {
                                    "Enter your PC address and the 6-digit pairing code."
                                },
                                color = Color(0xFF9A9AA2),
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(18.dp))
                            OutlinedTextField(
                                value = host,
                                onValueChange = { host = it },
                                label = { Text("PC Address (Wi-Fi IP or 127.0.0.1)") },
                                trailingIcon = {
                                    Text(
                                        text = "Scan",
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                host = ""
                                                onRescan()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(6) },
                                label = { Text("6-digit Pairing Code") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(18.dp))
                            FrostedGlassButton(
                                onClick = { onPair(host, code) },
                                shape = RoundedCornerShape(14.dp),
                                topAlpha = 0.24f,
                                bottomAlpha = 0.11f,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                            ) {
                                Text("Pair with PC", color = Color.White, fontSize = 15.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TextButton(onClick = { step = SolennePairStep.CHOOSE_MODE }) {
                                    Text("Back", color = Color(0xFF9A9AA2), fontSize = 12.5.sp)
                                }
                                TextButton(onClick = { step = SolennePairStep.LINK_ENTRY }) {
                                    Text("Use Pairing Link", color = Color(0xFFA0A0A8), fontSize = 12.5.sp)
                                }
                            }
                        }

                        SolennePairStep.LINK_ENTRY -> {
                            Text(
                                text = "Paste a v2 pairing link copied from Solenne PC.",
                                color = Color(0xFF9A9AA2),
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(18.dp))
                            OutlinedTextField(
                                value = pairLink,
                                onValueChange = { pairLink = it },
                                label = { Text("Pairing Link (solenne://pair?v=2...)") },
                                trailingIcon = {
                                    Text(
                                        text = "Paste",
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = cm?.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                                                if (clipText.isNotEmpty()) pairLink = clipText
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(18.dp))
                            FrostedGlassButton(
                                onClick = { onPairUri(pairLink) },
                                shape = RoundedCornerShape(14.dp),
                                topAlpha = 0.24f,
                                bottomAlpha = 0.11f,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                            ) {
                                Text("Pair with Pinned Link", color = Color.White, fontSize = 15.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { step = SolennePairStep.CHOOSE_MODE }) {
                                Text("Back", color = Color(0xFF9A9AA2), fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = ui.errorText != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Text(
                    text = ui.errorText.orEmpty(),
                    color = Color(0xFFFF6B6B),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = ui.statusText,
                color = Color(0xFF636366),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PairModeCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF101114))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = subtitle,
            color = Color(0xFF8E8E93),
            fontSize = 12.sp,
        )
    }
}
