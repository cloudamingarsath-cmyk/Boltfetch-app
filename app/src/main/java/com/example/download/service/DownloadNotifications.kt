package com.example.download.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.FormatUtils

object DownloadNotifications {

    const val CHANNEL_PROGRESS = "boltfetch_progress"
    const val CHANNEL_COMPLETE = "boltfetch_complete"
    const val FOREGROUND_NOTIFICATION_ID = 4100

    const val ACTION_PAUSE_ALL = "com.example.boltfetch.ACTION_PAUSE_ALL"
    const val ACTION_RESUME_ALL = "com.example.boltfetch.ACTION_RESUME_ALL"
    const val ACTION_PAUSE_ONE = "com.example.boltfetch.ACTION_PAUSE_ONE"
    const val ACTION_RESUME_ONE = "com.example.boltfetch.ACTION_RESUME_ONE"
    const val ACTION_CANCEL_ONE = "com.example.boltfetch.ACTION_CANCEL_ONE"
    const val EXTRA_DOWNLOAD_ID = "extra_download_id"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS,
            context.getString(R.string.notif_channel_progress_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_progress_desc)
            setShowBadge(false)
            enableVibration(false)
        }

        val completeChannel = NotificationChannel(
            CHANNEL_COMPLETE,
            context.getString(R.string.notif_channel_complete_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_complete_desc)
        }

        mgr.createNotificationChannel(progressChannel)
        mgr.createNotificationChannel(completeChannel)
    }

    fun buildSummaryNotification(
        context: Context,
        activeCount: Int,
        primaryTitle: String?,
        totalSpeedBytesPerSec: Long,
        progressPercent: Int,
        etaSeconds: Long?,
        indeterminate: Boolean
    ): Notification {
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseAllIntent = PendingIntent.getBroadcast(
            context,
            10,
            Intent(context, DownloadActionReceiver::class.java).apply {
                action = ACTION_PAUSE_ALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            activeCount <= 0 -> "BoltFetch idle"
            activeCount == 1 && !primaryTitle.isNullOrBlank() -> primaryTitle
            else -> "Downloading $activeCount files"
        }

        val speedText = FormatUtils.formatSpeedSmart(totalSpeedBytesPerSec)
        val etaText = etaSeconds?.let { " · ETA ${FormatUtils.formatEta(it)}" }.orEmpty()
        val contentText = if (indeterminate) {
            "$speedText$etaText"
        } else {
            "$progressPercent% · $speedText$etaText"
        }

        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSubText("BoltFetch")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setColor(0xFF22D3EE.toInt())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)
            .addAction(
                android.R.drawable.ic_media_pause,
                context.getString(R.string.action_pause_all),
                pauseAllIntent
            )
            .build()
    }

    fun showCompletedNotification(
        context: Context,
        downloadId: String,
        fileName: String,
        totalBytes: Long,
        verified: Boolean,
        mismatch: Boolean
    ) {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            downloadId.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusLine = when {
            mismatch -> "SHA-256 mismatch · Check integrity"
            verified -> "${FormatUtils.formatBytes(totalBytes)} · SHA-256 verified"
            else -> "${FormatUtils.formatBytes(totalBytes)} · Completed"
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(fileName)
            .setContentText(statusLine)
            .setContentIntent(openAppIntent)
            .setAutoCancel(true)
            .setColor(if (mismatch) 0xFFF43F5E.toInt() else 0xFF10B981.toInt())
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(downloadId.hashCode(), notif)
        }
    }

    fun showFailedNotification(context: Context, downloadId: String, fileName: String, reason: String) {
        ensureChannels(context)
        val retryIntent = PendingIntent.getBroadcast(
            context,
            downloadId.hashCode() + 1,
            Intent(context, DownloadActionReceiver::class.java).apply {
                action = ACTION_RESUME_ONE
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Failed: $fileName")
            .setContentText(reason)
            .setAutoCancel(true)
            .setColor(0xFFF43F5E.toInt())
            .addAction(
                android.R.drawable.ic_menu_rotate,
                context.getString(R.string.action_retry),
                retryIntent
            )
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(downloadId.hashCode(), notif)
        }
    }
}
