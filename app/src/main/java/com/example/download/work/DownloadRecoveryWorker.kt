package com.example.download.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BoltFetchApplication
import kotlinx.coroutines.flow.first

/**
 * WorkManager recovery worker triggered after network restoration or process restart
 * to automatically resume interrupted downloads.
 */
class DownloadRecoveryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? BoltFetchApplication ?: return Result.failure()
        val settings = app.settingsRepository.settingsFlow.first()
        if (!settings.autoResumeOnRestart) return Result.success()

        app.coordinator.recoverInterruptedDownloads(forceQueuePump = true)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "boltfetch_download_recovery"

        fun schedule(context: Context, wifiOnly: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .build()

            val request = OneTimeWorkRequestBuilder<DownloadRecoveryWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
