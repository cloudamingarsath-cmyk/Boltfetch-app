package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "boltfetch_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val DEFAULT_CONNECTIONS = intPreferencesKey("default_connections")
        val DYNAMIC_OPTIMIZATION = booleanPreferencesKey("dynamic_optimization")
        val AUTO_RESUME_RESTART = booleanPreferencesKey("auto_resume_restart")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val VERIFY_SHA256 = booleanPreferencesKey("verify_sha256_on_complete")
        val NOTIFY_COMPLETE = booleanPreferencesKey("notify_on_complete")
        val EXPORT_PUBLIC = booleanPreferencesKey("export_public_downloads")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 3).coerceIn(1, 6),
            defaultConnections = (prefs[Keys.DEFAULT_CONNECTIONS] ?: 0).coerceIn(0, 16),
            dynamicOptimization = prefs[Keys.DYNAMIC_OPTIMIZATION] ?: true,
            autoResumeOnRestart = prefs[Keys.AUTO_RESUME_RESTART] ?: true,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            verifySha256OnComplete = prefs[Keys.VERIFY_SHA256] ?: true,
            notifyOnComplete = prefs[Keys.NOTIFY_COMPLETE] ?: true,
            exportToPublicDownloads = prefs[Keys.EXPORT_PUBLIC] ?: true
        )
    }

    suspend fun updateMaxConcurrent(value: Int) {
        context.dataStore.edit { it[Keys.MAX_CONCURRENT] = value.coerceIn(1, 6) }
    }

    suspend fun updateDefaultConnections(value: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_CONNECTIONS] = value.coerceIn(0, 16) }
    }

    suspend fun updateDynamicOptimization(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_OPTIMIZATION] = enabled }
    }

    suspend fun updateAutoResumeOnRestart(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RESUME_RESTART] = enabled }
    }

    suspend fun updateWifiOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun updateVerifySha256(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VERIFY_SHA256] = enabled }
    }

    suspend fun updateNotifyOnComplete(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_COMPLETE] = enabled }
    }

    suspend fun updateExportToPublicDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EXPORT_PUBLIC] = enabled }
    }
}
