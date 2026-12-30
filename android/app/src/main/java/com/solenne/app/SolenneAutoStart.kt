package com.solenne.app

import android.app.ActivityOptions
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Locale

internal const val EXTRA_START_DOCK = "solenne_extra_start_dock"
internal const val EXTRA_START_REASON = "solenne_extra_start_reason"

internal object SolenneAppLifecycle {
    @Volatile
    var isForeground: Boolean = false

    @Volatile
    var isInDockMode: Boolean = false

    /** Set when PC shuts down or disconnects so a quick PC restart (<5s) still triggers wake. */
    @Volatile
    var pendingPcReconnectWake: Boolean = false
}

/**
 * Lightweight background listener that wakes Solenne into Dock Mode (including over the lock screen) when:
 * 1) Power is plugged in (if Auto-Start on Charge is enabled), or
 * 2) The paired Windows PC transitions from offline -> online on USB or local Wi-Fi
 *    (if Auto-Start on PC Connect is enabled), verified against the pinned PC certificate fingerprint.
 */
class SolenneAutoStartService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var powerReceiver: BroadcastReceiver? = null
    private var dozeReceiver: BroadcastReceiver? = null
    private val dozeWakeChannel = Channel<Unit>(Channel.CONFLATED)

    private val prefs by lazy {
        applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun loadPcWasReachable(): Boolean = prefs.getBoolean(KEY_PC_WAS_REACHABLE, false)

    private fun savePcWasReachable(value: Boolean) {
        prefs.edit().putBoolean(KEY_PC_WAS_REACHABLE, value).apply()
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundSilently()
        registerPowerListener()
        registerDozeWakeReceiver()
        startPcMonitorLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSilently()
        if (intent?.action == ACTION_DOZE_PROBE) {
            dozeWakeChannel.trySend(Unit)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        cancelDozeProbeAlarm()
        powerReceiver?.let { runCatching { unregisterReceiver(it) } }
        powerReceiver = null
        dozeReceiver?.let { runCatching { unregisterReceiver(it) } }
        dozeReceiver = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSilently() {
        val channelId = "solenne_autostart_channel"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            channelId,
            "Solenne Auto-Start",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "Listens for your Windows PC or charger to launch Dock Mode"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            this,
            1001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Solenne Dock Ready")
            .setContentText("Listening for charger or Windows PC")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
        }
    }

    private fun registerPowerListener() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_POWER_CONNECTED) return
                serviceScope.launch {
                    // Let SystemUI finish USB/charging/ADB handshake before touching Activity/WindowManager
                    delay(900L)
                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                    val screenInteractive = pm?.isInteractive != false
                    if (SolenneAppLifecycle.isForeground && screenInteractive) return@launch
                    val s = runCatching { SettingsStore(applicationContext).flow.first() }.getOrNull() ?: return@launch
                    val stillVisible = SolenneAppLifecycle.isForeground && (pm?.isInteractive != false)
                    if (s.onboardingCompleted && s.autoStartOnCharge && !stillVisible) {
                        launchDockMode("charge")
                    }
                }
            }
        }
        powerReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // System broadcast ACTION_POWER_CONNECTED needs RECEIVER_EXPORTED on Android 13-15 / OEM ROMs
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
        }
    }

    private fun registerDozeWakeReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == ACTION_DOZE_PROBE) {
                    dozeWakeChannel.trySend(Unit)
                }
            }
        }
        dozeReceiver = receiver
        val filter = IntentFilter(ACTION_DOZE_PROBE)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
        }
    }

    private fun dozeProbePendingIntent(): PendingIntent {
        val intent = Intent(ACTION_DOZE_PROBE).setPackage(packageName)
        return PendingIntent.getBroadcast(
            applicationContext,
            DOZE_ALARM_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun scheduleDozeProbeAlarm(delayMs: Long) {
        runCatching {
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                dozeProbePendingIntent(),
            )
        }
    }

    private fun cancelDozeProbeAlarm() {
        runCatching {
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.cancel(dozeProbePendingIntent())
        }
    }

    private fun startPcMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            val settingsStore = SettingsStore(applicationContext)
            val authStore = AuthStore(applicationContext)
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            var pcWasReachable = loadPcWasReachable()

            while (isActive) {
                val screenOff = pm != null && !pm.isInteractive
                val pollDelayMs = when {
                    SolenneAppLifecycle.pendingPcReconnectWake -> 2_500L
                    screenOff -> 15_000L
                    else -> 5_000L
                }
                if (screenOff) {
                    scheduleDozeProbeAlarm(30_000L)
                } else {
                    cancelDozeProbeAlarm()
                }
                withTimeoutOrNull(pollDelayMs) {
                    dozeWakeChannel.receive()
                }

                val s = runCatching { settingsStore.flow.first() }.getOrNull() ?: continue
                if (!s.autoStartOnPcConnect && !s.autoStartOnCharge) {
                    cancelDozeProbeAlarm()
                    stopSelf()
                    return@launch
                }
                if (!s.autoStartOnPcConnect) continue
                // Keep probing while Solenne is open (without launching) so the saved state matches
                // the real PC. Assuming "online" here swallowed the wake when the PC booted later.
                if (!SolenneAppLifecycle.isForeground && SolenneAppLifecycle.pendingPcReconnectWake) {
                    // PC explicitly shut down or disconnected — treat as offline so even a fast PC restart wakes Dock
                    pcWasReachable = false
                    savePcWasReachable(false)
                    SolenneAppLifecycle.pendingPcReconnectWake = false
                }
                val pairing = runCatching { authStore.load() }.getOrNull()
                val host = pairing?.host.orEmpty()
                val expectedFp = pairing?.certFp?.lowercase(Locale.ROOT).orEmpty()
                if (expectedFp.isBlank()) {
                    if (pcWasReachable) {
                        pcWasReachable = false
                        savePcWasReachable(false)
                    }
                    continue
                }

                val checkUsb = s.connectionMode != "wireless"
                val probeWakeLock = if (pm != null && !pm.isInteractive) {
                    runCatching {
                        pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "solenne:pc_probe").apply {
                            acquire(4_000L)
                        }
                    }.getOrNull()
                } else {
                    null
                }
                try {
                    val reachable = (checkUsb && probePcHost("127.0.0.1", expectedFp)) ||
                        (host.isNotBlank() && host != "127.0.0.1" && probePcHost(host, expectedFp))
                    if (reachable && !pcWasReachable) {
                        pcWasReachable = true
                        savePcWasReachable(true)
                        if (!SolenneAppLifecycle.isForeground) launchDockMode("pc_connect")
                    } else if (!reachable && pcWasReachable) {
                        pcWasReachable = false
                        savePcWasReachable(false)
                    }
                } finally {
                    runCatching {
                        if (probeWakeLock?.isHeld == true) probeWakeLock.release()
                    }
                }
            }
        }
    }

    private val probeSslFactory: javax.net.ssl.SSLSocketFactory by lazy {
        val tm = object : javax.net.ssl.X509TrustManager {
            override fun checkClientTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = emptyArray()
        }
        javax.net.ssl.SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<javax.net.ssl.TrustManager>(tm), java.security.SecureRandom())
        }.socketFactory
    }

    private fun probePcHost(host: String, expectedFp: String): Boolean {
        return runCatching {
            Socket().use { raw ->
                raw.connect(InetSocketAddress(host, 9443), 800)
                raw.soTimeout = 800
                (probeSslFactory.createSocket(raw, host, 9443, true) as javax.net.ssl.SSLSocket).use { ssl ->
                    ssl.soTimeout = 800
                    ssl.startHandshake()
                    val cert = ssl.session.peerCertificates.firstOrNull() ?: return@use false
                    val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                    val observedFp = digest.joinToString("") { "%02x".format(it) }
                    observedFp.equals(expectedFp, ignoreCase = true)
                }
            }
        }.getOrDefault(false)
    }

    private fun launchDockMode(reason: String) {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            putExtra(EXTRA_START_DOCK, true)
            putExtra(EXTRA_START_REASON, reason)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
        }
        val balOptions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
        } else {
            null
        }

        // Post Full-Screen Intent FIRST while screen is still off/locked; waking display beforehand causes Android to demote FSI to a banner
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val fsiChannel = NotificationChannel(
                FSI_CHANNEL_ID,
                "Solenne Dock Auto-Launch",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Wakes Solenne Dock Mode automatically over the lock screen"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(fsiChannel)
            nm.cancel(FSI_NOTIF_ID)

            val fullScreenPi = PendingIntent.getActivity(
                applicationContext,
                FSI_REQ_CODE,
                launchIntent,
                // No ActivityOptions here: the sender-side BAL mode is illegal when creating a
                // PendingIntent on Android 14+ and would abort the full-screen notification.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val fsiText = if (reason == "charge") {
                "Charger connected — launching Dock Mode"
            } else {
                "Connected to your Windows PC"
            }
            val fsiNotif = Notification.Builder(this, FSI_CHANNEL_ID)
                .setContentTitle("Solenne Dock")
                .setContentText(fsiText)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setFullScreenIntent(fullScreenPi, true)
                .setAutoCancel(true)
                .setTimeoutAfter(5_000L)
                .build()
            nm.notify(FSI_NOTIF_ID, fsiNotif)
        }

        // Wake screen after FSI dispatch and also invoke direct startActivity (succeeds when Overlay/BAL permission is granted)
        runCatching {
            if (pm != null && !pm.isInteractive) {
                @Suppress("DEPRECATION")
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "solenne:dock_wake",
                )
                wl.acquire(4_000L)
            }
        }
        runCatching {
            if (balOptions != null) {
                startActivity(launchIntent, balOptions)
            } else {
                startActivity(launchIntent)
            }
        }
    }

    companion object {
        private const val NOTIF_ID = 4401
        private const val FSI_NOTIF_ID = 4402
        private const val FSI_REQ_CODE = 4403
        private const val DOZE_ALARM_REQ_CODE = 4404
        private const val FSI_CHANNEL_ID = "solenne_dock_wake_fsi"
        private const val PREFS_NAME = "solenne_autostart_prefs"
        private const val KEY_PC_WAS_REACHABLE = "pc_was_reachable"
        private const val ACTION_DOZE_PROBE = "com.solenne.app.DOZE_PROBE_TICK"

        fun cancelWakeNotification(context: Context) {
            runCatching {
                val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(FSI_NOTIF_ID)
            }
        }

        fun sync(context: Context, enabled: Boolean) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, SolenneAutoStartService::class.java)
            if (enabled) {
                runCatching {
                    appCtx.startForegroundService(intent)
                }
            } else {
                runCatching { appCtx.stopService(intent) }
            }
        }
    }
}

class SolenneBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val s = runCatching { SettingsStore(context.applicationContext).flow.first() }.getOrNull()
                if (s != null && s.onboardingCompleted && (s.autoStartOnCharge || s.autoStartOnPcConnect)) {
                    SolenneAutoStartService.sync(context, true)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
