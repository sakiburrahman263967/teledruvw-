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

    @Test
    fun videoContainerHelper_detectsFastStartAndTailMoov() {
        // Box helper: 4-byte big-endian size + 4-byte ASCII type
        fun box(type: String, totalSize: Int): ByteArray {
            val b = ByteArray(minOf(totalSize, 64))
            b[0] = ((totalSize ushr 24) and 0xFF).toByte()
            b[1] = ((totalSize ushr 16) and 0xFF).toByte()
            b[2] = ((totalSize ushr 8) and 0xFF).toByte()
            b[3] = (totalSize and 0xFF).toByte()
            type.toByteArray(Charsets.US_ASCII).copyInto(b, 4)
            return b
        }

        // Fast-start MP4: ftyp (24B) followed immediately by moov (32B)
        val fastStartBytes = box("ftyp", 24).copyOf(24) + box("moov", 32).copyOf(32)
        assertTrue(com.example.data.media.VideoContainerHelper.isIsoBmffMp4(fastStartBytes))
        assertTrue(com.example.data.media.VideoContainerHelper.hasMoovAtomInPrefix(fastStartBytes))
        assertFalse(
            com.example.data.media.VideoContainerHelper.needsTailIndexPrefetch(
                headBytes = fastStartBytes,
                length = fastStartBytes.size,
                fileName = "clip.mp4",
                mime = "video/mp4",
                supportsStreaming = false,
                totalSize = 50L * 1024L * 1024L
            )
        )

        // Tail-moov MP4: ftyp (24B) followed by huge mdat (40 MB) spanning past first 1 MB
        val tailMoovBytes = box("ftyp", 24).copyOf(24) + box("mdat", 40_000_000).copyOf(32)
        assertFalse(com.example.data.media.VideoContainerHelper.hasMoovAtomInPrefix(tailMoovBytes))
        assertTrue(
            com.example.data.media.VideoContainerHelper.needsTailIndexPrefetch(
                headBytes = tailMoovBytes,
                length = tailMoovBytes.size,
                fileName = "movie.mp4",
                mime = "video/mp4",
                supportsStreaming = false,
                totalSize = 50L * 1024L * 1024L
            )
        )
        // If supportsStreaming == true, never forces tail prefetch
        assertFalse(
            com.example.data.media.VideoContainerHelper.needsTailIndexPrefetch(
                headBytes = tailMoovBytes,
                length = tailMoovBytes.size,
                fileName = "movie.mp4",
                mime = "video/mp4",
                supportsStreaming = true,
                totalSize = 50L * 1024L * 1024L
            )
        )
    }

    @Test
    fun formatters_andStreamMonitor_workCleanly() {
        assertEquals("0.00 MB/s", Formatters.formatSpeedMbPerSec(0L))
        assertEquals("2.50 MB/s", Formatters.formatSpeedMbPerSec((2.5 * 1024 * 1024).toLong()))

        val monitor = com.example.data.tdlib.TdLibManager.StreamFileMonitor(777)
        monitor.onFileUpdate(
            com.example.data.tdlib.TdFileInfo(
                id = 777,
                size = 10_000_000L,
                expectedSize = 10_000_000L,
                localPath = "/tmp/777.mp4",
                downloadedSize = 524_288L,
                downloadOffset = 0L,
                downloadedPrefixSize = 524_288L,
                isDownloadingActive = true,
                isDownloadingCompleted = false,
                uploadedSize = 0L,
                isUploadingActive = false,
                isUploadingCompleted = false
            )
        )
        assertEquals(524_288L, monitor.lastObservedBytes)
        assertEquals("/tmp/777.mp4", monitor.latestInfo?.localPath)
    }

    @Test
    fun audioFormattingAndExtensions_workCleanly() {
        assertEquals("0:00", Formatters.formatDuration(0L))
        assertEquals("0:00", Formatters.formatDuration(-500L))
        assertEquals("0:09", Formatters.formatDuration(9_000L))
        assertEquals("3:45", Formatters.formatDuration(225_000L))
        assertEquals("1:02:05", Formatters.formatDuration(3_725_000L))

        assertEquals(FileCategory.AUDIO, CloudFile.categorizeMimeAndName("application/octet-stream", "voice.opus"))
        assertEquals(FileCategory.AUDIO, CloudFile.categorizeMimeAndName("application/octet-stream", "voice.oga"))
        assertEquals(FileCategory.AUDIO, CloudFile.categorizeMimeAndName("application/octet-stream", "note.amr"))
        assertEquals(FileCategory.AUDIO, CloudFile.categorizeMimeAndName("application/octet-stream", "song.wma"))
    }

    @Test
    fun appUpdateManagerHelpers_compareVersionsParseNotesAndValidateUrls() {
        assertTrue(com.example.data.update.AppUpdateManager.isNewerVersion("v1.0.12", "1.0.2"))
        assertTrue(com.example.data.update.AppUpdateManager.isNewerVersion("v1.1.0", "1.0.99"))
        assertTrue(com.example.data.update.AppUpdateManager.isNewerVersion("v1.0.0", "1.0.0-beta"))
        assertFalse(com.example.data.update.AppUpdateManager.isNewerVersion("v1.0.5", "1.0.5"))
        assertFalse(com.example.data.update.AppUpdateManager.isNewerVersion("v1.0.2", "1.0.12"))

        val notes = """
            ## What's New
            
            - Added built-in **audio** player (`ExoPlayer`)
            * Added GitHub auto-updater by @sakibur in https://github.com/sakiburrahman263967/teledruvw-/pull/12
            - Fixed streaming pause ([a1b2c3d](https://github.com/example/commit/a1b2c3d))
            
            **Full Changelog**: https://github.com/sakiburrahman263967/teledruvw-/compare/v1.0.1...v1.0.2
            ---
            Install **app-release.apk** below.
        """.trimIndent()
        val bullets = com.example.data.update.AppUpdateManager.parseChangelogBullets(notes)
        assertEquals(
            listOf(
                "Added built-in audio player (ExoPlayer)",
                "Added GitHub auto-updater",
                "Fixed streaming pause"
            ),
            bullets
        )

        val assets = listOf(
            com.example.data.update.GitHubAssetDto(
                name = "app-debug.apk",
                browserDownloadUrl = "https://github.com/sakiburrahman263967/teledruvw-/releases/download/v1.0.2/app-debug.apk",
                size = 20_000_000L
            ),
            com.example.data.update.GitHubAssetDto(
                name = "app-release.apk",
                browserDownloadUrl = "https://github.com/sakiburrahman263967/teledruvw-/releases/download/v1.0.2/app-release.apk",
                size = 12_000_000L
            ),
            com.example.data.update.GitHubAssetDto(
                name = "app-release.apk",
                browserDownloadUrl = "https://evil.example.com/app-release.apk",
                size = 1_000L
            )
        )
        val picked = com.example.data.update.AppUpdateManager.selectBestApkAsset(assets)
        assertEquals("app-release.apk", picked?.name)
        assertTrue(picked?.browserDownloadUrl?.startsWith("https://github.com/") == true)

        assertTrue(com.example.data.update.AppUpdateManager.isTrustedGitHubUrl("https://objects.githubusercontent.com/foo.apk"))
        assertFalse(com.example.data.update.AppUpdateManager.isTrustedGitHubUrl("http://github.com/foo.apk"))
        assertFalse(com.example.data.update.AppUpdateManager.isTrustedGitHubUrl("https://evil-github.com/foo.apk"))
    }
}
