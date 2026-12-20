package com.example

import android.app.Application
import com.example.data.db.BoltFetchDatabase
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.DownloadRepository
import com.example.download.coordinator.DownloadCoordinator
import com.example.download.engine.DownloadStorage
import com.example.download.service.DownloadNotifications

class BoltFetchApplication : Application() {

    lateinit var database: BoltFetchDatabase
        private set

    lateinit var repository: DownloadRepository
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var storage: DownloadStorage
        private set

    lateinit var coordinator: DownloadCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        DownloadNotifications.ensureChannels(this)
        database = BoltFetchDatabase.getInstance(this)
        repository = DownloadRepository(database.downloadDao())
        settingsRepository = SettingsRepository(this)
        storage = DownloadStorage(this)
        coordinator = DownloadCoordinator(
            context = this,
            repository = repository,
            settingsRepository = settingsRepository,
            storage = storage
        )
        coordinator.recoverInterruptedDownloads()
    }
}
