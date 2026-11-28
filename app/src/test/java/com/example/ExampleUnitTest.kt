package com.example

import com.example.domain.model.AppPreferences
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.ThemeMode
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun fileCategorization_mapsExtensionsAndMimeTypes() {
        assertEquals(FileCategory.IMAGES, CloudFile.categorizeMimeAndName("image/jpeg", "photo.jpg"))
        assertEquals(FileCategory.VIDEOS, CloudFile.categorizeMimeAndName("video/mp4", "clip.mp4"))
        assertEquals(FileCategory.AUDIO, CloudFile.categorizeMimeAndName("audio/mpeg", "track.mp3"))
        assertEquals(FileCategory.DOCUMENTS, CloudFile.categorizeMimeAndName("application/pdf", "report.pdf"))
        assertEquals(
            FileCategory.DOCUMENTS,
            CloudFile.categorizeMimeAndName("application/vnd.android.package-archive", "ModMenu_v2.apk")
        )
        assertEquals(
            FileCategory.DOCUMENTS,
            CloudFile.categorizeMimeAndName("application/octet-stream", "app-release.apk")
        )
        assertEquals(FileCategory.ARCHIVES, CloudFile.categorizeMimeAndName("application/zip", "backup.zip"))
        assertEquals(FileCategory.OTHER, CloudFile.categorizeMimeAndName("application/octet-stream", "blob.bin"))

        val apk = CloudFile(
            id = 1L, accountId = 1L, chatId = 1L, messageId = 1L, fileId = 1,
            name = "Teledruvw.apk", mime = "application/vnd.android.package-archive", size = 1024L, date = 1L
        )
        val xapk = apk.copy(name = "Game.xapk", mime = "application/octet-stream")
        val zip = apk.copy(name = "backup.zip", mime = "application/zip")
        assertTrue(apk.isApk)
        assertTrue(xapk.isApk)
        assertFalse(zip.isApk)
    }

    @Test
    fun formatters_formatsBytesAndSpeeds() {
        assertEquals("0 B", Formatters.formatBytes(0))
        assertEquals("512 B", Formatters.formatBytes(512))
        assertEquals("1.0 KB", Formatters.formatBytes(1024))
        assertEquals("1.5 MB/s", Formatters.formatSpeed(1_572_864L))
    }

    @Test
    fun appPreferences_hasExpectedDefaults() {
        val defaults = AppPreferences()
        assertFalse(defaults.autoDownloadEnabled)
        assertTrue(defaults.wifiOnlyDownloads)
        assertEquals(3, defaults.maxConcurrentDownloads)
        assertEquals(3, defaults.maxConcurrentUploads)
        assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
        assertFalse(defaults.reduceMotionEnabled)
        assertFalse(defaults.biometricLockEnabled)
        assertFalse(defaults.hasValidTelegramCredentials)
    }

    @Test
    fun appPreferences_validatesTelegramApiCredentials() {
        assertFalse(AppPreferences(telegramApiId = 0, telegramApiHash = "0123456789abcdef").hasValidTelegramCredentials)
        assertFalse(AppPreferences(telegramApiId = 12345, telegramApiHash = "").hasValidTelegramCredentials)
        assertFalse(AppPreferences(telegramApiId = 12345, telegramApiHash = "short").hasValidTelegramCredentials)
        assertFalse(AppPreferences(telegramApiId = 12345, telegramApiHash = "YOUR_TELEGRAM_API_HASH").hasValidTelegramCredentials)
        assertTrue(AppPreferences(telegramApiId = 12345678, telegramApiHash = "0123456789abcdef0123456789abcdef").hasValidTelegramCredentials)
    }
}
