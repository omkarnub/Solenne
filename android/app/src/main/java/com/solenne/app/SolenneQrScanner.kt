package com.solenne.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class SolenneQrPayload(
    val host: String,
    val code: String,
    val rawUri: String? = null,
)

/**
 * Parses a Solenne pairing QR payload from any supported format:
 *  - URI:  solenne://pair?host=192.168.1.42&code=123456 (or ip=...)
 *  - JSON: {"host":"192.168.1.42","code":"123456"} (or "ip")
 *  - Pipe: 192.168.1.42|123456
 */
fun parseSolenneQrPayload(raw: String): SolenneQrPayload? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null

    if (trimmed.startsWith("solenne://", ignoreCase = true)) {
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val host = (uri.getQueryParameter("host") ?: uri.getQueryParameter("ip")).orEmpty().trim()
        val code = uri.getQueryParameter("code").orEmpty().filter { it.isDigit() }
        val fp = uri.getQueryParameter("fp").orEmpty().trim()
        val secret = uri.getQueryParameter("secret").orEmpty().trim()
        if (host.isNotBlank() && fp.length == 64 && secret.length >= 16) {
            return SolenneQrPayload(host = host, code = code, rawUri = trimmed)
        }
        if (host.isNotBlank() && code.length == 6) {
            return SolenneQrPayload(host = host, code = code, rawUri = null)
        }
        return null
    }

    if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
        val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        val host = obj.optString("host", obj.optString("ip", "")).trim()
        val code = obj.optString("code", "").filter { it.isDigit() }
        if (host.isNotBlank() && code.length == 6) {
            return SolenneQrPayload(host = host, code = code)
        }
        return null
    }

    if ("|" in trimmed) {
        val parts = trimmed.split("|", limit = 2)
        val host = parts.getOrNull(0).orEmpty().trim()
        val code = parts.getOrNull(1).orEmpty().filter { it.isDigit() }
        if (host.isNotBlank() && code.length == 6) {
            return SolenneQrPayload(host = host, code = code)
        }
    }

    return null
}

@androidx.annotation.OptIn(markerClass = [ExperimentalGetImage::class])
private fun processQrImageProxy(
    scanner: BarcodeScanner,
    imageProxy: ImageProxy,
    handled: AtomicBoolean,
    onResult: (String) -> Unit,
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null || handled.get()) {
        imageProxy.close()
        return
    }
    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
    scanner.process(inputImage)
        .addOnSuccessListener { barcodes ->
            if (handled.get()) return@addOnSuccessListener
            val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
            if (raw != null) {
                onResult(raw)
            }
        }
        .addOnCompleteListener {
            imageProxy.close()
        }
}

@Composable
fun SolenneQrScannerOverlay(
    onScanned: (SolenneQrPayload) -> Unit,
    onManualEntry: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    val handled = remember { AtomicBoolean(false) }
    var invalidHint by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }

    BackHandler(onBack = onClose)

    val disposed = remember { AtomicBoolean(false) }
    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            runCatching {
                val providerFuture = ProcessCameraProvider.getInstance(context)
                if (providerFuture.isDone) {
                    providerFuture.get().unbindAll()
                }
            }
            // Close the ML Kit scanner on the analyzer executor so in-flight frames never race close()
            runCatching {
                cameraExecutor.execute {
                    runCatching { barcodeScanner.close() }
                }
            }
            runCatching { cameraExecutor.shutdown() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
                val mainExecutor = ContextCompat.getMainExecutor(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener(
                    {
                        // Scanner was closed before the camera was ready: don't bind it.
                        if (disposed.get()) return@addListener
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { imageAnalysis ->
                                    imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                        processQrImageProxy(
                                            scanner = barcodeScanner,
                                            imageProxy = imageProxy,
                                            handled = handled,
                                            onResult = { rawValue ->
                                                val parsed = parseSolenneQrPayload(rawValue)
                                                if (parsed != null) {
                                                    if (handled.compareAndSet(false, true)) {
                                                        mainExecutor.execute {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onScanned(parsed)
                                                        }
                                                    }
                                                } else {
                                                    mainExecutor.execute {
                                                        invalidHint = "Not a Solenne pairing QR. Point at the QR shown in the Windows PC app."
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }

                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                        } catch (e: Exception) {
                            cameraError = "Could not start camera. You can enter the 6-digit code instead."
                        }
                    },
                    mainExecutor,
                )
                previewView
            },
        )

        // Subtle dark scrim so the viewfinder corners and copy stay crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f)),
        )

        // Center viewfinder frame
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.size(224.dp)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 3.dp.toPx()
                    val cornerLen = 30.dp.toPx()
                    val w = size.width
                    val h = size.height
                    val c = Color.White.copy(alpha = 0.94f)
                    // Top-left
                    drawLine(c, Offset(0f, cornerLen), Offset(0f, 0f), strokePx, StrokeCap.Round)
                    drawLine(c, Offset(0f, 0f), Offset(cornerLen, 0f), strokePx, StrokeCap.Round)
                    // Top-right
                    drawLine(c, Offset(w - cornerLen, 0f), Offset(w, 0f), strokePx, StrokeCap.Round)
                    drawLine(c, Offset(w, 0f), Offset(w, cornerLen), strokePx, StrokeCap.Round)
                    // Bottom-left
                    drawLine(c, Offset(0f, h - cornerLen), Offset(0f, h), strokePx, StrokeCap.Round)
                    drawLine(c, Offset(0f, h), Offset(cornerLen, h), strokePx, StrokeCap.Round)
                    // Bottom-right
                    drawLine(c, Offset(w - cornerLen, h), Offset(w, h), strokePx, StrokeCap.Round)
                    drawLine(c, Offset(w, h - cornerLen), Offset(w, h), strokePx, StrokeCap.Round)
                }
            }
        }

        // Top controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Close",
                    color = Color.White,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onManualEntry,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Enter 6-digit code",
                    color = Color.White,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // Bottom caption / error pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val caption = cameraError ?: invalidHint ?: "Point at the QR code shown in Solenne on your PC"
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(
                        1.dp,
                        if (cameraError != null || invalidHint != null) Color(0xFFFCA5A5).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                Text(
                    text = caption,
                    color = if (cameraError != null || invalidHint != null) Color(0xFFFCA5A5) else Color.White,
                    fontFamily = SolenneTokens.Font,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
