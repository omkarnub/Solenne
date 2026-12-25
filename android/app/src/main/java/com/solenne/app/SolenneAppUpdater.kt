package com.solenne.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private const val SOLENNE_GITHUB_OWNER = "omkarnub"
private const val SOLENNE_GITHUB_REPO = "Solenne"

internal data class SolenneReleaseInfo(
    val tagName: String,
    val versionNormalized: String,
    val releaseName: String,
    val publishedAtRaw: String,
    val publishedAtFormatted: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long,
)

internal sealed class UpdateCheckUiState {
    data object Checking : UpdateCheckUiState()
    data class UpToDate(
        val installedVersion: String,
        val installedBuild: Long,
        val latest: SolenneReleaseInfo?,
    ) : UpdateCheckUiState()
    data class UpdateAvailable(
        val installedVersion: String,
        val installedBuild: Long,
        val latest: SolenneReleaseInfo,
    ) : UpdateCheckUiState()
    data class Error(
        val installedVersion: String,
        val installedBuild: Long,
        val message: String,
    ) : UpdateCheckUiState()
}

internal sealed class ApkDownloadUiState {
    data object Idle : ApkDownloadUiState()
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : ApkDownloadUiState()
    data class ReadyToInstall(val apkFile: File) : ApkDownloadUiState()
    data class Failed(val message: String) : ApkDownloadUiState()
}

internal object SolenneAppUpdater {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun getInstalledVersion(context: Context): Pair<String, Long> {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val vName = info.versionName?.ifBlank { "1.0.0" } ?: "1.0.0"
            val vCode = PackageInfoCompat.getLongVersionCode(info)
            vName to vCode
        } catch (_: Throwable) {
            "1.0.0" to 1L
        }
    }

    suspend fun checkForLatestRelease(context: Context): UpdateCheckUiState = withContext(Dispatchers.IO) {
        val (installedVersion, installedBuild) = getInstalledVersion(context)
        try {
            val latestObj = fetchLatestReleaseJson()
                ?: return@withContext UpdateCheckUiState.UpToDate(
                    installedVersion = installedVersion,
                    installedBuild = installedBuild,
                    latest = null,
                )

            val info = parseReleaseObject(latestObj)
            val cmp = compareSemVer(info.versionNormalized, normalizeVersion(installedVersion))
            if (cmp > 0) {
                UpdateCheckUiState.UpdateAvailable(
                    installedVersion = installedVersion,
                    installedBuild = installedBuild,
                    latest = info,
                )
            } else {
                UpdateCheckUiState.UpToDate(
                    installedVersion = installedVersion,
                    installedBuild = installedBuild,
                    latest = info,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message?.take(140)?.ifBlank { null } ?: "Unable to reach release server"
            UpdateCheckUiState.Error(
                installedVersion = installedVersion,
                installedBuild = installedBuild,
                message = msg,
            )
        }
    }

    private fun fetchLatestReleaseJson(): JSONObject? {
        val latestUrl = "https://api.github.com/repos/$SOLENNE_GITHUB_OWNER/$SOLENNE_GITHUB_REPO/releases/latest"
        val req = Request.Builder()
            .url(latestUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Solenne-Android-Updater")
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) {
                val body = resp.body?.string().orEmpty()
                if (body.isNotBlank()) return JSONObject(body)
            }
            if (resp.code == 404) {
                // Fallback to /releases?per_page=1 in case only pre-releases are published
                val listUrl = "https://api.github.com/repos/$SOLENNE_GITHUB_OWNER/$SOLENNE_GITHUB_REPO/releases?per_page=1"
                val listReq = Request.Builder()
                    .url(listUrl)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Solenne-Android-Updater")
                    .build()
                httpClient.newCall(listReq).execute().use { listResp ->
                    if (listResp.isSuccessful) {
                        val arr = JSONArray(listResp.body?.string().orEmpty())
                        if (arr.length() > 0) return arr.getJSONObject(0)
                        return null
                    }
                    if (listResp.code == 404) return null
                    throw IllegalStateException("GitHub API returned HTTP ${listResp.code}")
                }
            }
            throw IllegalStateException("GitHub API returned HTTP ${resp.code}")
        }
    }

    private fun parseReleaseObject(obj: JSONObject): SolenneReleaseInfo {
        val tag = obj.optString("tag_name", "").trim()
        val norm = normalizeVersion(tag)
        val name = obj.optString("name", "").trim().ifBlank { tag.ifBlank { "Latest Release" } }
        val pubRaw = obj.optString("published_at", "").trim()
        val pubFmt = formatIsoDate(pubRaw)
        val notes = obj.optString("body", "").trim()
        val htmlUrl = obj.optString("html_url", "https://github.com/$SOLENNE_GITHUB_OWNER/$SOLENNE_GITHUB_REPO/releases")

        var bestApkUrl: String? = null
        var bestApkName: String? = null
        var bestApkSize = 0L

        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val aName = asset.optString("name", "")
                val aUrl = asset.optString("browser_download_url", "")
                val aSize = asset.optLong("size", 0L)
                if (aName.lowercase(Locale.US).endsWith(".apk") && aUrl.isNotBlank()) {
                    val isPreferred = aName.lowercase(Locale.US).contains("arm64") ||
                        aName.lowercase(Locale.US).contains("solenne")
                    if (bestApkUrl == null || isPreferred) {
                        bestApkUrl = aUrl
                        bestApkName = aName
                        bestApkSize = aSize
                        if (isPreferred) break
                    }
                }
            }
        }

        return SolenneReleaseInfo(
            tagName = tag.ifBlank { "v$norm" },
            versionNormalized = norm,
            releaseName = name,
            publishedAtRaw = pubRaw,
            publishedAtFormatted = pubFmt,
            releaseNotes = notes,
            htmlUrl = htmlUrl,
            apkUrl = bestApkUrl,
            apkName = bestApkName,
            apkSizeBytes = bestApkSize,
        )
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        expectedSize: Long,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val parsedUri = runCatching { android.net.Uri.parse(apkUrl) }.getOrNull()
        val scheme = parsedUri?.scheme?.lowercase(Locale.US).orEmpty()
        val host = parsedUri?.host?.lowercase(Locale.US).orEmpty()
        val trustedHost = host == "github.com" ||
            host.endsWith(".github.com") ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
        if (scheme != "https" || !trustedHost) {
            throw SecurityException("Refused untrusted update URL")
        }

        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "solenne-update.apk")
        val part = File(dir, "solenne-update.apk.part")
        if (part.exists()) part.delete()

        val req = Request.Builder()
            .url(apkUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", "Solenne-Android-Updater")
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Download failed (HTTP ${resp.code})")
            }
            val body = resp.body ?: throw IllegalStateException("Empty APK response")
            val total = body.contentLength().let { if (it > 0L) it else expectedSize }
            var downloaded = 0L
            var lastEmit = 0L

            body.byteStream().use { input ->
                FileOutputStream(part).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        if (!isActive) {
                            part.delete()
                            throw CancellationException("Download cancelled")
                        }
                        val read = input.read(buf)
                        if (read < 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 80L || (total > 0 && downloaded >= total)) {
                            lastEmit = now
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
        }

        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        target
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    internal fun normalizeVersion(raw: String): String {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val core = cleaned.substringBefore("-").substringBefore("+").trim()
        return core.ifBlank { "0.0.0" }
    }

    internal fun compareSemVer(a: String, b: String): Int {
        val pa = normalizeVersion(a).split(".").map { it.toIntOrNull() ?: 0 }
        val pb = normalizeVersion(b).split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun formatIsoDate(raw: String): String {
        if (raw.isBlank()) return "Unknown date"
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = parser.parse(raw) ?: return raw.take(10)
            SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed)
        } catch (_: Throwable) {
            raw.take(10)
        }
    }

    internal fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
        else String.format(Locale.US, "%.0f KB", bytes.toDouble() / 1024.0)
    }
}

@Composable
internal fun UpdatesSettingsTab(
    hapticsEnabled: Boolean,
) {
    val palette = LocalHomePalette.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var checkState by remember { mutableStateOf<UpdateCheckUiState>(UpdateCheckUiState.Checking) }
    var downloadState by remember { mutableStateOf<ApkDownloadUiState>(ApkDownloadUiState.Idle) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var installNote by remember { mutableStateOf<String?>(null) }

    fun triggerCheck() {
        downloadJob?.cancel()
        downloadJob = null
        downloadState = ApkDownloadUiState.Idle
        installNote = null
        checkState = UpdateCheckUiState.Checking
        scope.launch {
            checkState = SolenneAppUpdater.checkForLatestRelease(context)
        }
    }

    // Always fetch & check latest releases on entry
    LaunchedEffect(Unit) {
        checkState = SolenneAppUpdater.checkForLatestRelease(context)
    }

    val (installedVersion, installedBuild) = remember { SolenneAppUpdater.getInstalledVersion(context) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(260, easing = FastOutSlowInEasing)),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Status Hero Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedContent(
                targetState = checkState,
                transitionSpec = {
                    fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                },
                label = "update_status_anim",
            ) { state ->
                when (state) {
                    is UpdateCheckUiState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = palette.textPrimary,
                                trackColor = palette.border,
                            )
                            Column {
                                Text(
                                    text = "Checking for updates",
                                    color = palette.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "Fetching latest release from GitHub...",
                                    color = palette.textSecondary,
                                    fontSize = 12.5.sp,
                                )
                            }
                        }
                    }

                    is UpdateCheckUiState.UpToDate -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.statusGreen.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Canvas(modifier = Modifier.size(16.dp)) {
                                    val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    val w = size.width
                                    val h = size.height
                                    drawLine(palette.statusGreen, Offset(w * 0.18f, h * 0.52f), Offset(w * 0.42f, h * 0.76f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                                    drawLine(palette.statusGreen, Offset(w * 0.42f, h * 0.76f), Offset(w * 0.84f, h * 0.26f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Solenne is up to date",
                                    color = palette.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                val sub = if (state.latest != null) {
                                    "Latest ${state.latest.tagName} · ${state.latest.publishedAtFormatted}"
                                } else {
                                    "Installed v${state.installedVersion} (build ${state.installedBuild})"
                                }
                                Text(
                                    text = sub,
                                    color = palette.textSecondary,
                                    fontSize = 12.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }

                    is UpdateCheckUiState.UpdateAvailable -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Update available",
                                        color = palette.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${state.latest.tagName} · Released ${state.latest.publishedAtFormatted}",
                                        color = palette.textSecondary,
                                        fontSize = 12.5.sp,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                }
                                if (state.latest.apkSizeBytes > 0L) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(palette.cardRaised)
                                            .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = SolenneAppUpdater.formatBytes(state.latest.apkSizeBytes),
                                            color = palette.textSecondary,
                                            fontSize = 11.5.sp,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                            }

                            if (state.latest.releaseNotes.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.cardRaised)
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = state.latest.releaseNotes,
                                        color = palette.textSecondary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                        maxLines = 8,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    is UpdateCheckUiState.Error -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Couldn't check for updates",
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = state.message,
                                color = palette.textSecondary,
                                fontSize = 12.5.sp,
                            )
                        }
                    }
                }
            }

            // Built-in minimal APK downloader & installer controls
            val avail = checkState as? UpdateCheckUiState.UpdateAvailable
            if (avail != null) {
                val apkUrl = avail.latest.apkUrl
                when (val dl = downloadState) {
                    is ApkDownloadUiState.Idle, is ApkDownloadUiState.Failed -> {
                        if (dl is ApkDownloadUiState.Failed) {
                            Text(
                                text = dl.message,
                                color = palette.destructive,
                                fontSize = 12.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.primaryCtaBg)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (apkUrl != null) {
                                            installNote = null
                                            downloadState = ApkDownloadUiState.Downloading(0L, avail.latest.apkSizeBytes)
                                            downloadJob = scope.launch {
                                                try {
                                                    val file = SolenneAppUpdater.downloadApk(
                                                        context = context,
                                                        apkUrl = apkUrl,
                                                        expectedSize = avail.latest.apkSizeBytes,
                                                        onProgress = { d, t ->
                                                            downloadState = ApkDownloadUiState.Downloading(d, t)
                                                        },
                                                    )
                                                    downloadState = ApkDownloadUiState.ReadyToInstall(file)
                                                    val launched = SolenneAppUpdater.launchApkInstaller(context, file)
                                                    if (!launched) {
                                                        installNote = "Enable \"Allow from this source\", then return and tap Install update."
                                                    }
                                                } catch (ce: CancellationException) {
                                                    downloadState = ApkDownloadUiState.Idle
                                                } catch (t: Throwable) {
                                                    downloadState = ApkDownloadUiState.Failed(
                                                        t.message?.take(120) ?: "Download failed",
                                                    )
                                                }
                                            }
                                        } else {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(avail.latest.htmlUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            runCatching { context.startActivity(intent) }
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (apkUrl != null) "Download & Install" else "View Release",
                                color = palette.primaryCtaText,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    is ApkDownloadUiState.Downloading -> {
                        val rawFrac = if (dl.totalBytes > 0L) {
                            (dl.downloadedBytes.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val animFrac by animateFloatAsState(
                            targetValue = rawFrac,
                            animationSpec = tween(140, easing = FastOutSlowInEasing),
                            label = "apk_dl_progress",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val pct = if (dl.totalBytes > 0L) "${(rawFrac * 100f).toInt()}%" else "Downloading..."
                                Text(
                                    text = "Downloading update · $pct",
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                Text(
                                    text = "Cancel",
                                    color = palette.textSecondary,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            downloadJob?.cancel()
                                            downloadJob = null
                                            downloadState = ApkDownloadUiState.Idle
                                        },
                                    ),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(palette.border),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(animFrac.coerceAtLeast(0.04f))
                                        .clip(CircleShape)
                                        .background(palette.primaryCtaBg),
                                )
                            }
                            if (dl.totalBytes > 0L) {
                                Text(
                                    text = "${SolenneAppUpdater.formatBytes(dl.downloadedBytes)} / ${SolenneAppUpdater.formatBytes(dl.totalBytes)}",
                                    color = palette.textMuted,
                                    fontSize = 11.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }

                    is ApkDownloadUiState.ReadyToInstall -> {
                        if (!installNote.isNullOrBlank()) {
                            Text(
                                text = installNote!!,
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.primaryCtaBg)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val launched = SolenneAppUpdater.launchApkInstaller(context, dl.apkFile)
                                        if (!launched) {
                                            installNote = "Enable \"Allow from this source\", then return and tap Install update."
                                        } else {
                                            installNote = null
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Install update",
                                color = palette.primaryCtaText,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        // Version & Release Comparison Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            val latestInfo = when (val st = checkState) {
                is UpdateCheckUiState.UpToDate -> st.latest
                is UpdateCheckUiState.UpdateAvailable -> st.latest
                else -> null
            }
            UpdateMetaRow("Installed version", "v$installedVersion (build $installedBuild)")
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            UpdateMetaRow("Latest release", latestInfo?.tagName ?: if (checkState is UpdateCheckUiState.Checking) "Checking..." else "—")
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            UpdateMetaRow("Release date", latestInfo?.publishedAtFormatted ?: if (checkState is UpdateCheckUiState.Checking) "Checking..." else "—")
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
            UpdateMetaRow("Channel", "GitHub Releases")
        }

        // Check Again Button
        if (checkState !is UpdateCheckUiState.Checking && downloadState !is ApkDownloadUiState.Downloading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            triggerCheck()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Check again",
                    color = palette.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun UpdateMetaRow(label: String, value: String) {
    val palette = LocalHomePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = palette.textSecondary,
            fontSize = 13.sp,
        )
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}
