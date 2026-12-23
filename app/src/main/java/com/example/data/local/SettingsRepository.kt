package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.EngineSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "pulsedl_settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THREADS = intPreferencesKey("threads_per_download")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val AUTO_CLIPBOARD = booleanPreferencesKey("auto_detect_clipboard")
        val INSTANT_START = booleanPreferencesKey("instant_download_start")
        val NOTIFY_COMPLETE = booleanPreferencesKey("notify_on_complete")
        val SPEED_LIMIT_MBPS = intPreferencesKey("speed_limit_mbps")
        val PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val CUSTOM_DIR_URI = stringPreferencesKey("custom_download_uri")
        val CUSTOM_DIR_LABEL = stringPreferencesKey("custom_download_label")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
    }

    val settings: Flow<EngineSettings> = context.settingsDataStore.data.map { prefs ->
        EngineSettings(
            threadsPerDownload = (prefs[Keys.THREADS] ?: 8).coerceIn(1, 16),
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 2).coerceIn(1, 5),
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            autoDetectClipboard = prefs[Keys.AUTO_CLIPBOARD] ?: true,
            instantDownloadStart = prefs[Keys.INSTANT_START] ?: false,
            notifyOnComplete = prefs[Keys.NOTIFY_COMPLETE] ?: true,
            speedLimitMbps = prefs[Keys.SPEED_LIMIT_MBPS] ?: 0,
            preferredQuality = prefs[Keys.PREFERRED_QUALITY] ?: "Best",
            customDownloadUri = prefs[Keys.CUSTOM_DIR_URI] ?: "",
            customDownloadLabel = prefs[Keys.CUSTOM_DIR_LABEL] ?: "Default (Movies/PulseDL)",
            darkMode = prefs[Keys.DARK_MODE] ?: true
        )
    }

    suspend fun updateThreads(count: Int) {
        context.settingsDataStore.edit { it[Keys.THREADS] = count.coerceIn(1, 16) }
    }

    suspend fun updateMaxConcurrent(count: Int) {
        context.settingsDataStore.edit { it[Keys.MAX_CONCURRENT] = count.coerceIn(1, 5) }
    }

    suspend fun updateWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun updateAutoClipboard(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_CLIPBOARD] = enabled }
    }

    suspend fun updateInstantDownloadStart(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.INSTANT_START] = enabled }
    }

    suspend fun updateNotifyOnComplete(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.NOTIFY_COMPLETE] = enabled }
    }

    suspend fun updateSpeedLimitMbps(mbps: Int) {
        context.settingsDataStore.edit { it[Keys.SPEED_LIMIT_MBPS] = mbps.coerceAtLeast(0) }
    }

    suspend fun updatePreferredQuality(quality: String) {
        context.settingsDataStore.edit { it[Keys.PREFERRED_QUALITY] = quality }
    }

    suspend fun updateCustomDownloadFolder(uri: String, label: String) {
        context.settingsDataStore.edit {
            it[Keys.CUSTOM_DIR_URI] = uri
            it[Keys.CUSTOM_DIR_LABEL] = label
        }
    }

    suspend fun resetDownloadFolder() {
        context.settingsDataStore.edit {
            it[Keys.CUSTOM_DIR_URI] = ""
            it[Keys.CUSTOM_DIR_LABEL] = "Default (Movies/PulseDL)"
        }
    }

    suspend fun updateDarkMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DARK_MODE] = enabled }
    }
}
