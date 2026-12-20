package com.example.download.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.BoltFetchApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        DownloadNotifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = DownloadNotifications.buildSummaryNotification(
            context = this,
            activeCount = 1,
            primaryTitle = "Preparing download…",
            totalSpeedBytesPerSec = 0L,
            progressPercent = 0,
            etaSeconds = null,
            indeterminate = true
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    DownloadNotifications.FOREGROUND_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(DownloadNotifications.FOREGROUND_NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        acquireWakeLock()
        startMonitorLoop()
        return START_STICKY
    }

    private fun startMonitorLoop() {
        if (monitorJob?.isActive == true) return
        val app = application as? BoltFetchApplication ?: return
        monitorJob = serviceScope.launch {
            var idleTicks = 0
            while (isActive) {
                val summary = app.coordinator.getForegroundSummary()
                if (summary.activeCount > 0) {
                    idleTicks = 0
                    val notif = DownloadNotifications.buildSummaryNotification(
                        context = this@DownloadForegroundService,
                        activeCount = summary.activeCount,
                        primaryTitle = summary.primaryTitle,
                        totalSpeedBytesPerSec = summary.totalSpeedBytesPerSec,
                        progressPercent = summary.overallProgressPercent,
                        etaSeconds = summary.etaSeconds,
                        indeterminate = summary.indeterminate
                    )
                    val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                    mgr.notify(DownloadNotifications.FOREGROUND_NOTIFICATION_ID, notif)
                } else {
                    idleTicks++
                    if (idleTicks >= 3) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        break
                    }
                }
                delay(750L)
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BoltFetch::DownloadWakeLock").apply {
                setReferenceCounted(false)
                acquire(30 * 60 * 1000L) // Safe 30-min cap to prevent leaked wake locks
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun ensureStarted(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java)
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopIfIdle(context: Context) {
            runCatching {
                context.stopService(Intent(context, DownloadForegroundService::class.java))
            }
        }
    }
}
