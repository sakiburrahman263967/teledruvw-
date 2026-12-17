package com.example.domain.model

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class AppPreferences(
    val telegramApiId: Int = 0,
    val telegramApiHash: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reduceMotionEnabled: Boolean = false,
    val autoDownloadEnabled: Boolean = false,
    val autoDownloadImages: Boolean = true,
    val autoDownloadVideos: Boolean = false,
    val autoDownloadDocuments: Boolean = false,
    val wifiOnlyDownloads: Boolean = true,
    val maxConcurrentDownloads: Int = 3,
    val maxConcurrentUploads: Int = 3,
    val autoCleanupDays: Int = 0, // 0 = disabled
    val biometricLockEnabled: Boolean = false,
    val customDownloadTreeUri: String? = null,
    val autoCheckUpdatesEnabled: Boolean = true
) {
    val hasValidTelegramCredentials: Boolean
        get() = telegramApiId > 0 &&
            telegramApiHash.trim().length >= 8 &&
            telegramApiHash.trim() != "YOUR_TELEGRAM_API_HASH"
}
