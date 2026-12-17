package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppPreferences
import com.example.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "teledruvw_prefs")

@Singleton
class UserPreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val preferences: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val themeStr = prefs[KEY_THEME_MODE] ?: ThemeMode.SYSTEM.name
        AppPreferences(
            telegramApiId = prefs[KEY_TELEGRAM_API_ID] ?: 0,
            telegramApiHash = prefs[KEY_TELEGRAM_API_HASH] ?: "",
            themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM),
            reduceMotionEnabled = prefs[KEY_REDUCE_MOTION] ?: false,
            autoDownloadEnabled = prefs[KEY_AUTO_DOWNLOAD_ENABLED] ?: false,
            autoDownloadImages = prefs[KEY_AUTO_DOWNLOAD_IMAGES] ?: true,
            autoDownloadVideos = prefs[KEY_AUTO_DOWNLOAD_VIDEOS] ?: false,
            autoDownloadDocuments = prefs[KEY_AUTO_DOWNLOAD_DOCUMENTS] ?: false,
            wifiOnlyDownloads = prefs[KEY_WIFI_ONLY_DOWNLOADS] ?: true,
            maxConcurrentDownloads = (prefs[KEY_MAX_DOWNLOADS] ?: 3).coerceIn(1, 5),
            maxConcurrentUploads = (prefs[KEY_MAX_UPLOADS] ?: 3).coerceIn(1, 5),
            autoCleanupDays = prefs[KEY_AUTO_CLEANUP_DAYS] ?: 0,
            biometricLockEnabled = prefs[KEY_BIOMETRIC_LOCK] ?: false,
            customDownloadTreeUri = prefs[KEY_CUSTOM_DOWNLOAD_URI],
            autoCheckUpdatesEnabled = prefs[KEY_AUTO_CHECK_UPDATES] ?: true
        )
    }

    fun observeFolderGridMode(chatId: Long): Flow<Boolean> =
        context.dataStore.data.map { prefs ->
            prefs[booleanPreferencesKey("folder_grid_$chatId")] ?: true
        }

    suspend fun setFolderGridMode(chatId: Long, isGrid: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("folder_grid_$chatId")] = isGrid
        }
    }

    suspend fun setTelegramApiCredentials(apiId: Int, apiHash: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_TELEGRAM_API_ID] = apiId
            prefs[KEY_TELEGRAM_API_HASH] = apiHash.trim()
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setReduceMotionEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_REDUCE_MOTION] = enabled
        }
    }

    suspend fun setAutoDownloadEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_DOWNLOAD_ENABLED] = enabled
        }
    }

    suspend fun setAutoDownloadImages(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_DOWNLOAD_IMAGES] = enabled
        }
    }

    suspend fun setAutoDownloadVideos(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_DOWNLOAD_VIDEOS] = enabled
        }
    }

    suspend fun setAutoDownloadDocuments(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_DOWNLOAD_DOCUMENTS] = enabled
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_WIFI_ONLY_DOWNLOADS] = enabled
        }
    }

    suspend fun setMaxConcurrentDownloads(count: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MAX_DOWNLOADS] = count.coerceIn(1, 5)
        }
    }

    suspend fun setMaxConcurrentUploads(count: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MAX_UPLOADS] = count.coerceIn(1, 5)
        }
    }

    suspend fun setAutoCleanupDays(days: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_CLEANUP_DAYS] = days.coerceAtLeast(0)
        }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_BIOMETRIC_LOCK] = enabled
        }
    }

    suspend fun setCustomDownloadTreeUri(uriString: String?) {
        context.dataStore.edit { prefs ->
            if (uriString.isNullOrBlank()) {
                prefs.remove(KEY_CUSTOM_DOWNLOAD_URI)
            } else {
                prefs[KEY_CUSTOM_DOWNLOAD_URI] = uriString
            }
        }
    }

    suspend fun getActiveAccountId(): Long? =
        context.dataStore.data.map { it[KEY_ACTIVE_ACCOUNT_ID] }.first()?.takeIf { it > 0L }

    suspend fun setActiveAccountId(accountId: Long?) {
        context.dataStore.edit { prefs ->
            if (accountId == null || accountId <= 0L) {
                prefs.remove(KEY_ACTIVE_ACCOUNT_ID)
            } else {
                prefs[KEY_ACTIVE_ACCOUNT_ID] = accountId
            }
        }
    }

    suspend fun hasSeededSavedMessages(accountId: Long): Boolean =
        context.dataStore.data.map { it[booleanPreferencesKey("saved_messages_seeded_$accountId")] ?: false }.first()

    suspend fun markSavedMessagesSeeded(accountId: Long) {
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("saved_messages_seeded_$accountId")] = true
        }
    }

    suspend fun clearSavedMessagesSeeded(accountId: Long) {
        context.dataStore.edit { prefs ->
            prefs.remove(booleanPreferencesKey("saved_messages_seeded_$accountId"))
        }
    }

    fun observeOlderFoldersBannerDismissed(): Flow<Boolean> =
        context.dataStore.data.map { it[KEY_OLDER_FOLDERS_BANNER_DISMISSED] ?: false }

    suspend fun setOlderFoldersBannerDismissed(dismissed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OLDER_FOLDERS_BANNER_DISMISSED] = dismissed
        }
    }

    suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_CHECK_UPDATES] = enabled
        }
    }

    suspend fun getSkippedUpdateTag(): String? =
        context.dataStore.data.map { it[KEY_SKIPPED_UPDATE_TAG] }.first()?.takeIf { it.isNotBlank() }

    suspend fun setSkippedUpdateTag(tag: String?) {
        context.dataStore.edit { prefs ->
            if (tag.isNullOrBlank()) prefs.remove(KEY_SKIPPED_UPDATE_TAG)
            else prefs[KEY_SKIPPED_UPDATE_TAG] = tag
        }
    }

    suspend fun getLastNotifiedUpdateTag(): String? =
        context.dataStore.data.map { it[KEY_LAST_NOTIFIED_UPDATE_TAG] }.first()?.takeIf { it.isNotBlank() }

    suspend fun setLastNotifiedUpdateTag(tag: String?) {
        context.dataStore.edit { prefs ->
            if (tag.isNullOrBlank()) prefs.remove(KEY_LAST_NOTIFIED_UPDATE_TAG)
            else prefs[KEY_LAST_NOTIFIED_UPDATE_TAG] = tag
        }
    }

    suspend fun getLastUpdateCheckMs(): Long =
        context.dataStore.data.map { it[KEY_LAST_UPDATE_CHECK_MS] ?: 0L }.first()

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LAST_UPDATE_CHECK_MS] = timestampMs
        }
    }

    companion object {
        private val KEY_ACTIVE_ACCOUNT_ID = longPreferencesKey("active_account_id")
        private val KEY_TELEGRAM_API_ID = intPreferencesKey("telegram_api_id")
        private val KEY_TELEGRAM_API_HASH = stringPreferencesKey("telegram_api_hash")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_REDUCE_MOTION = booleanPreferencesKey("reduce_motion_enabled")
        private val KEY_AUTO_DOWNLOAD_ENABLED = booleanPreferencesKey("auto_download_enabled")
        private val KEY_AUTO_DOWNLOAD_IMAGES = booleanPreferencesKey("auto_download_images")
        private val KEY_AUTO_DOWNLOAD_VIDEOS = booleanPreferencesKey("auto_download_videos")
        private val KEY_AUTO_DOWNLOAD_DOCUMENTS = booleanPreferencesKey("auto_download_documents")
        private val KEY_WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        private val KEY_MAX_DOWNLOADS = intPreferencesKey("max_concurrent_downloads")
        private val KEY_MAX_UPLOADS = intPreferencesKey("max_concurrent_uploads")
        private val KEY_AUTO_CLEANUP_DAYS = intPreferencesKey("auto_cleanup_days")
        private val KEY_BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        private val KEY_CUSTOM_DOWNLOAD_URI = stringPreferencesKey("custom_download_tree_uri")
        private val KEY_OLDER_FOLDERS_BANNER_DISMISSED = booleanPreferencesKey("older_folders_banner_dismissed")
        private val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates_enabled")
        private val KEY_SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        private val KEY_LAST_NOTIFIED_UPDATE_TAG = stringPreferencesKey("last_notified_update_tag")
        private val KEY_LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
    }
}
