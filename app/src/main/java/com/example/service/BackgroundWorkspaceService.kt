package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.core.NoticeSyncManager
import com.example.core.OtpRealtimeCoordinator
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.RcHubResult
import com.example.data.remote.RcHubRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BackgroundWorkspaceService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var backgroundOtpJob: Job? = null
    private val apiRepo by lazy { RcHubRepository() }
    private val prefsRepo by lazy { UserPreferencesRepository(applicationContext) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        acquireWakeLock()
        startFallbackOtpWatcher()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            isServiceRunning = false
            backgroundOtpJob?.cancel()
            runCatching {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
            stopSelf()
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        acquireWakeLock()
        if (backgroundOtpJob?.isActive != true) {
            startFallbackOtpWatcher()
        }

        val statusText = intent?.getStringExtra(EXTRA_STATUS)
            ?.ifBlank { "Listening for incoming OTPs in background" }
            ?: "Listening for incoming OTPs in background"

        val notification = buildForegroundNotification(this, statusText)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }

        val startedForeground = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                serviceType
            )
            true
        }.getOrDefault(false)

        if (!startedForeground) {
            isServiceRunning = false
            stopSelf()
            return START_NOT_STICKY
        }

        isServiceRunning = true
        return START_STICKY
    }

    private fun collectPendingFinalizedDigits(vararg rawJsonList: String): Set<String> {
        val out = linkedSetOf<String>()
        rawJsonList.forEach { raw ->
            if (raw.isBlank()) return@forEach
            runCatching {
                val arr = org.json.JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val otp = obj.optString("otp", "").trim()
                    val numDigits = obj.optString("number", "").filter { it.isDigit() }
                    if (otp.isBlank() && numDigits.isNotBlank()) {
                        out.add(numDigits)
                    }
                }
            }
        }
        return out
    }

    private fun startFallbackOtpWatcher() {
        backgroundOtpJob?.cancel()
        backgroundOtpJob = serviceScope.launch {
            var tick = 0
            while (isActive) {
                delay(4_000L)
                if (OtpRealtimeCoordinator.isViewModelActive()) continue
                tick++
                runCatching {
                    val prefs = prefsRepo.userPrefsFlow.first()
                    if (prefs.apiKey.isBlank()) return@runCatching
                    if (tick % 2 == 1) {
                        NoticeSyncManager.pollAndNotify(applicationContext, apiRepo, prefsRepo)
                    }
                    if (!prefs.autoRefreshEnabled) return@runCatching
                    val pendingDigits = collectPendingFinalizedDigits(
                        prefs.createdAccountsJson,
                        prefs.savedHistoryJson
                    )
                    when (val res = apiRepo.fetchOtpHistory(prefs.baseUrl, prefs.apiKey)) {
                        is RcHubResult.Success -> {
                            val items = res.data
                            val allKeys = items
                                .filter { it.otp.isNotBlank() }
                                .map { OtpRealtimeCoordinator.buildHistoryItemKey(it) }
                            if (!OtpRealtimeCoordinator.hasHistoryBaseline) {
                                OtpRealtimeCoordinator.markHistorySeen(allKeys)
                                OtpRealtimeCoordinator.hasHistoryBaseline = true
                            } else {
                                val newItems = items
                                    .filter { it.otp.isNotBlank() && it.number.isNotBlank() }
                                    .filter { item ->
                                        val digits = item.number.filter { ch -> ch.isDigit() }
                                        digits.isNotBlank() && digits in pendingDigits
                                    }
                                    .filter { !OtpRealtimeCoordinator.isHistoryKeySeen(OtpRealtimeCoordinator.buildHistoryItemKey(it)) }
                                    .asReversed()
                                OtpRealtimeCoordinator.markHistorySeen(allKeys)
                                newItems.forEach { item ->
                                    OtpRealtimeCoordinator.deliverOtpAlert(
                                        context = applicationContext,
                                        number = item.number,
                                        otp = item.otp,
                                        service = item.service,
                                        autoCopyEnabled = prefs.autoCopyOtp,
                                        showSystemNotification = false
                                    )
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        isServiceRunning = false
        backgroundOtpJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RCTools:BackgroundWorkspaceLock")?.apply {
            setReferenceCounted(false)
            acquire(45 * 60 * 1000L) // 45 minutes safety timeout
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Throwable) {
        }
        wakeLock = null
    }

    private fun ensureNotificationChannel() {
        ensureNotificationChannel(this)
    }

    companion object {
        private const val CHANNEL_ID = "rc_background_workspace_channel"
        private const val NOTIFICATION_ID = 8844
        const val ACTION_START = "com.example.service.action.START"
        const val ACTION_STOP = "com.example.service.action.STOP"
        const val EXTRA_STATUS = "extra_status"

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        private fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "RC Tools Background Automation",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Keeps account creation and OTP checks active while minimized"
                        setShowBadge(false)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        private fun buildForegroundNotification(context: Context, statusText: String): Notification {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_otp_notification)
                .setContentTitle("RC TOOLS V2 • OTP Monitor Active")
                .setContentText(statusText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(statusText))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingIntent)
                .build()
        }

        fun start(context: Context, status: String = "Listening for incoming OTPs in background") {
            val cleanStatus = status.ifBlank { "Listening for incoming OTPs in background" }
            if (isServiceRunning) {
                runCatching {
                    ensureNotificationChannel(context)
                    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    manager?.notify(NOTIFICATION_ID, buildForegroundNotification(context, cleanStatus))
                }
                return
            }
            val intent = Intent(context, BackgroundWorkspaceService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STATUS, cleanStatus)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
            }
        }

        fun stop(context: Context) {
            isServiceRunning = false
            val intent = Intent(context, BackgroundWorkspaceService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {
            }
        }
    }
}
