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
        assertEquals(
            FileCategory.DOCUMENTS,
            CloudFile.categorizeMimeAndName("application/octet-stream", "bundle.apks")
        )
        assertEquals(
            FileCategory.DOCUMENTS,
            CloudFile.categorizeMimeAndName("application/octet-stream", "bundle.apkm")
        )
        assertEquals(
            FileCategory.VIDEOS,
            CloudFile.categorizeMimeAndName("video/x-msvideo", "clip.avi")
        )
        assertEquals(
            FileCategory.ARCHIVES,
            CloudFile.categorizeMimeAndName("application/zip", "backup.zip")
        )
        assertFalse(AppPreferences(telegramApiId = 0, telegramApiHash = "0123456789abcdef").hasValidTelegramCredentials)
        assertFalse(AppPreferences(telegramApiId = 12345, telegramApiHash = "").hasValidTelegramCredentials)
        assertFalse(AppPreferences(telegramApiId = 12345, telegramApiHash = "short").hasValidTelegramCredentials)
        assertFalse(AppPreferences(telegramApiId = 12345, telegramApiHash = "YOUR_TELEGRAM_API_HASH").hasValidTelegramCredentials)
        assertTrue(AppPreferences(telegramApiId = 12345678, telegramApiHash = "0123456789abcdef0123456789abcdef").hasValidTelegramCredentials)
    }

    @Test
    fun downloadTaskEntity_preservesPausedResumePercentage() {
        val paused = com.example.data.db.entity.DownloadTaskEntity(
            id = 42L,
            accountId = 1L,
            chatId = -100L,
            messageId = 999L,
            fileId = 555,
            fileName = "movie.mkv",
            mime = "video/x-matroska",
            downloadedOffset = 500L,
            totalSize = 1000L,
            state = com.example.data.db.entity.DownloadTaskState.PAUSED
        )
        val item = paused.toTransferItem()
        assertEquals(-42L, item.id)
        assertEquals(com.example.domain.model.TransferState.PAUSED, item.state)
        assertEquals(0.5f, item.progress, 0.001f)
        assertEquals(500L, item.bytesDone)
        assertEquals(1000L, item.bytesTotal)
    }

    @Test
    fun favoriteEntity_mapsPerAccountDomainFile() {
        val fav = com.example.data.db.entity.FavoriteEntity(
            accountId = 2L,
            chatId = -200L,
            messageId = 77L,
            fileId = 88,
            name = "installer.apk",
            mime = "application/vnd.android.package-archive",
            category = FileCategory.DOCUMENTS.name,
            size = 2048L,
            date = 123456L
        )
        val domain = fav.toDomain(folderName = "Tools")
        assertTrue(domain.isStarred)
        assertEquals(2L, domain.accountId)
        assertEquals(FileCategory.DOCUMENTS, domain.category)
        assertEquals("Tools", domain.folderName)
    }

    @Test
    fun myFolderEntity_andFolderDefaults_preservePinAndOrder() {
        val entry = com.example.data.db.entity.MyFolderEntity(
            accountId = 1L,
            chatId = 99L,
            createdAt = 1000L,
            sortOrder = 0,
            pinned = true
        )
        assertEquals(1L, entry.accountId)
        assertEquals(99L, entry.chatId)
        assertTrue(entry.pinned)

        val folder = com.example.domain.model.Folder(
            id = 1L,
            accountId = 1L,
            chatId = 99L,
            name = "Saved Messages",
            type = com.example.domain.model.FolderType.SAVED_MESSAGES,
            memberCount = 1,
            unreadCount = 0,
            fileCount = 3,
            totalBytes = 4096L,
            lastUpdated = 5000L,
            isInMyFolders = true,
            isPinned = true,
            sortOrder = 0
        )
        assertTrue(folder.isInMyFolders)
        assertTrue(folder.isPinned)
        assertEquals(3, com.example.domain.model.MyFoldersSortOption.entries.size)
    }
}
