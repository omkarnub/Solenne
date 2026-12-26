package com.solenne.app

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
import android.service.dreams.DreamService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket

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
 * Official Android Screen Saver (DreamService): when selected in Android Screen Saver
 * settings ("While charging" or "While docked"), launches Solenne directly into Dock Mode.
 */
class SolenneDreamService : DreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        isScreenBright = true
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra(EXTRA_START_DOCK, true)
                putExtra(EXTRA_START_REASON, "dream")
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
            }
            startActivity(intent)
        }
        finish()
    }
}

/**
 * Lightweight background listener that wakes Solenne into Dock Mode when:
 * 1) Power is plugged in (if Auto-Start on Charge is enabled), or
 * 2) The paired Windows PC transitions from offline -> online on local Wi-Fi
 *    (if Auto-Start on PC Connect is enabled).
 */
class SolenneAutoStartService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var powerReceiver: BroadcastReceiver? = null
    @Volatile
    private var pcWasReachable: Boolean = true

    override fun onCreate() {
        super.onCreate()
        startForegroundSilently()
        registerPowerListener()
        startPcMonitorLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSilently()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        powerReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        powerReceiver = null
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
                    if (SolenneAppLifecycle.isForeground || SolenneAppLifecycle.isInDockMode) return@launch
                    val s = runCatching { SettingsStore(applicationContext).flow.first() }.getOrNull() ?: return@launch
                    if (s.autoStartOnCharge && !SolenneAppLifecycle.isForeground && !SolenneAppLifecycle.isInDockMode) {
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
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
        }
    }

    private fun startPcMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            val settingsStore = SettingsStore(applicationContext)
            val authStore = AuthStore(applicationContext)
            // Initial probe so we don't fire if PC was already online when service started
            val initialHost = runCatching { authStore.load()?.host.orEmpty() }.getOrDefault("")
            pcWasReachable = if (initialHost.isNotBlank()) probePcHost(initialHost) else false

            while (isActive) {
                delay(if (SolenneAppLifecycle.pendingPcReconnectWake) 2_500L else 5_000L)
                val s = runCatching { settingsStore.flow.first() }.getOrNull() ?: continue
                if (!s.autoStartOnPcConnect && !s.autoStartOnCharge) {
                    stopSelf()
                    return@launch
                }
                if (!s.autoStartOnPcConnect) continue
                if (SolenneAppLifecycle.isForeground) {
                    // User is actively using Solenne; don't re-trigger while PC stays online
                    pcWasReachable = true
                    continue
                }
                if (SolenneAppLifecycle.pendingPcReconnectWake) {
                    // PC explicitly shut down or disconnected — treat as offline so even a fast PC restart wakes Dock
                    pcWasReachable = false
                    SolenneAppLifecycle.pendingPcReconnectWake = false
                }
                val host = runCatching { authStore.load()?.host.orEmpty() }.getOrDefault("")
                val checkUsb = s.connectionMode != "wireless"
                val reachable = (checkUsb && probePcHost("127.0.0.1")) ||
                    (host.isNotBlank() && host != "127.0.0.1" && probePcHost(host))
                if (reachable && !pcWasReachable) {
                    pcWasReachable = true
                    launchDockMode("pc_connect")
                } else if (!reachable) {
                    pcWasReachable = false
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

    private fun probePcHost(host: String): Boolean {
        return runCatching {
            Socket().use { raw ->
                raw.connect(InetSocketAddress(host, 9443), 700)
                raw.soTimeout = 700
                (probeSslFactory.createSocket(raw, host, 9443, true) as javax.net.ssl.SSLSocket).use { ssl ->
                    ssl.soTimeout = 700
                    ssl.startHandshake()
                    true
                }
            }
        }.getOrDefault(false)
    }

    private fun launchDockMode(reason: String) {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            // Only acquire screen wake lock if display is actually asleep; avoids SystemUI contention on USB plug-in
            if (pm != null && !pm.isInteractive) {
                @Suppress("DEPRECATION")
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "solenne:dock_wake",
                )
                wl.acquire(3_000L)
            }
        }
        runCatching {
            val intent = Intent(applicationContext, MainActivity::class.java).apply {
                putExtra(EXTRA_START_DOCK, true)
                putExtra(EXTRA_START_REASON, reason)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
            }
            startActivity(intent)
        }
    }

    companion object {
        private const val NOTIF_ID = 4401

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
                val canWakeFromBg = android.provider.Settings.canDrawOverlays(context.applicationContext)
                if (s != null && s.onboardingCompleted && canWakeFromBg && (s.autoStartOnCharge || s.autoStartOnPcConnect)) {
                    SolenneAutoStartService.sync(context, true)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
