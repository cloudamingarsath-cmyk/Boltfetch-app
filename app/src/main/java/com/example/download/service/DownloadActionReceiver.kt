package com.example.download.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.BoltFetchApplication

class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? BoltFetchApplication ?: return
        val coordinator = app.coordinator
        val downloadId = intent.getStringExtra(DownloadNotifications.EXTRA_DOWNLOAD_ID)

        when (intent.action) {
            DownloadNotifications.ACTION_PAUSE_ALL -> coordinator.pauseAll()
            DownloadNotifications.ACTION_RESUME_ALL -> coordinator.resumeAll()
            DownloadNotifications.ACTION_PAUSE_ONE -> downloadId?.let { coordinator.pauseDownload(it) }
            DownloadNotifications.ACTION_RESUME_ONE -> downloadId?.let { coordinator.resumeDownload(it) }
            DownloadNotifications.ACTION_CANCEL_ONE -> downloadId?.let { coordinator.cancelDownload(it) }
        }
    }
}
