package com.example.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.prefs.UserPreferencesDataStore
import com.example.util.AppLinks
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: UserPreferencesDataStore
) {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val isChecking = AtomicBoolean(false)
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(
        AppUpdateState(currentVersion = readCurrentVersionName())
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    fun checkForUpdatesIfDue() {
        ioScope.launch {
            val enabled = prefs.preferences.first().autoCheckUpdatesEnabled
            if (!enabled) return@launch
            val lastCheck = prefs.getLastUpdateCheckMs()
            val now = System.currentTimeMillis()
            if (now - lastCheck < AUTO_CHECK_COOLDOWN_MS) return@launch
            checkForUpdates(manual = false, silent = false)
        }
    }

    suspend fun checkForUpdates(
        manual: Boolean = false,
        silent: Boolean = false
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        if (!isChecking.compareAndSet(false, true)) {
            return@withContext _state.value.latestInfo
        }
        val currentVersion = readCurrentVersionName()
        try {
            if (!silent) {
                val activeStatus = _state.value.status
                if (activeStatus !is AppUpdateStatus.Downloading) {
                    _state.update {
                        it.copy(
                            currentVersion = currentVersion,
                            status = AppUpdateStatus.Checking
                        )
                    }
                }
            }

            val release = fetchLatestRelease(currentVersion)
            prefs.setLastUpdateCheckMs(System.currentTimeMillis())

            if (release == null) {
                if (!silent) {
                    _state.update {
                        it.copy(
                            currentVersion = currentVersion,
                            latestInfo = null,
                            status = AppUpdateStatus.UpToDate(currentVersion),
                            upToDateNoticeToken = if (manual) System.currentTimeMillis() else it.upToDateNoticeToken
                        )
                    }
                }
                return@withContext null
            }

            val info = toUpdateInfo(release)
            val isNewer = isNewerVersion(info.tagName, currentVersion)
            if (!isNewer) {
                _state.update {
                    it.copy(
                        currentVersion = currentVersion,
                        latestInfo = null,
                        status = AppUpdateStatus.UpToDate(currentVersion),
                        upToDateNoticeToken = if (manual) System.currentTimeMillis() else it.upToDateNoticeToken
                    )
                }
                return@withContext null
            }

            val skippedTag = prefs.getSkippedUpdateTag()
            val shouldShowDialog = when {
                manual -> true
                silent -> false
                skippedTag.equals(info.tagName, ignoreCase = true) -> false
                else -> true
            }

            _state.update { prev ->
                val nextStatus = when (prev.status) {
                    is AppUpdateStatus.Downloading -> prev.status
                    is AppUpdateStatus.ReadyToInstall ->
                        if (prev.status.info.tagName == info.tagName && File(prev.status.apkPath).exists()) {
                            prev.status
                        } else {
                            AppUpdateStatus.Available(info, currentVersion)
                        }
                    else -> AppUpdateStatus.Available(info, currentVersion)
                }
                prev.copy(
                    currentVersion = currentVersion,
                    latestInfo = info,
                    status = nextStatus,
                    dialogVisible = if (shouldShowDialog) true else prev.dialogVisible
                )
            }
            info
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Update check failed: ${t.message}")
            if (!silent) {
                _state.update { prev ->
                    if (prev.status is AppUpdateStatus.Downloading) return@update prev
                    prev.copy(
                        currentVersion = currentVersion,
                        status = if (manual) {
                            AppUpdateStatus.Error(
                                message = t.message?.takeIf { it.isNotBlank() }
                                    ?: "Could not reach GitHub to check for updates.",
                                currentVersion = currentVersion,
                                info = prev.latestInfo
                            )
                        } else {
                            prev.latestInfo?.let { AppUpdateStatus.Available(it, currentVersion) }
                                ?: AppUpdateStatus.Idle
                        },
                        dialogVisible = if (manual && prev.latestInfo == null) false else prev.dialogVisible
                    )
                }
            }
            null
        } finally {
            isChecking.set(false)
        }
    }

    fun showDialogOrCheck() {
        val current = _state.value
        if (current.latestInfo != null ||
            current.status is AppUpdateStatus.Downloading ||
            current.status is AppUpdateStatus.ReadyToInstall
        ) {
            _state.update { it.copy(dialogVisible = true) }
        } else {
            ioScope.launch {
                checkForUpdates(manual = true, silent = false)
            }
        }
    }

    fun dismissDialog() {
        _state.update { it.copy(dialogVisible = false) }
    }

    fun skipVersion(tagName: String) {
        ioScope.launch {
            prefs.setSkippedUpdateTag(tagName)
        }
        _state.update { it.copy(dialogVisible = false) }
    }

    fun downloadUpdate(info: AppUpdateInfo) {
        val downloadUrl = info.apkDownloadUrl
        val currentVersion = readCurrentVersionName()
        if (downloadUrl.isNullOrBlank() || !isTrustedGitHubUrl(downloadUrl)) {
            _state.update {
                it.copy(
                    status = AppUpdateStatus.Error(
                        message = "No direct APK asset found for ${info.tagName}. Open GitHub to download manually.",
                        currentVersion = currentVersion,
                        info = info
                    ),
                    dialogVisible = true
                )
            }
            return
        }

        downloadJob?.cancel()
        downloadJob = ioScope.launch {
            val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
            val safeName = sanitizeFileName(info.apkName ?: "teledruvw-${info.tagName}.apk")
            val targetFile = File(updatesDir, safeName)
            val partFile = File(updatesDir, "$safeName.part")

            // Clean older cached update files
            updatesDir.listFiles()?.forEach { existing ->
                if (existing.name != partFile.name && existing.name != targetFile.name) {
                    existing.delete()
                }
            }

            // Reuse already downloaded APK if size matches
            if (targetFile.exists() && info.apkSizeBytes > 0L && targetFile.length() == info.apkSizeBytes) {
                finalizeAndInstall(info, currentVersion, targetFile)
                return@launch
            }
            if (targetFile.exists()) targetFile.delete()
            if (partFile.exists()) partFile.delete()

            _state.update {
                it.copy(
                    currentVersion = currentVersion,
                    latestInfo = info,
                    dialogVisible = true,
                    status = AppUpdateStatus.Downloading(
                        info = info,
                        currentVersion = currentVersion,
                        bytesDownloaded = 0L,
                        totalBytes = info.apkSizeBytes
                    )
                )
            }

            var connection: HttpURLConnection? = null
            try {
                connection = openTrustedConnection(downloadUrl, currentVersion, acceptHeader = "application/octet-stream")
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: info.apkSizeBytes
                var downloaded = 0L
                var lastEmitAt = 0L

                connection.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastEmitAt >= 150L) {
                                lastEmitAt = now
                                _state.update {
                                    it.copy(
                                        status = AppUpdateStatus.Downloading(
                                            info = info,
                                            currentVersion = currentVersion,
                                            bytesDownloaded = downloaded,
                                            totalBytes = maxOf(contentLength, downloaded)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isActive) {
                    partFile.delete()
                    return@launch
                }

                if (downloaded <= 0L) {
                    partFile.delete()
                    throw IllegalStateException("Downloaded APK file was empty.")
                }

                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                finalizeAndInstall(info, currentVersion, targetFile)
            } catch (ce: CancellationException) {
                partFile.delete()
                throw ce
            } catch (t: Throwable) {
                partFile.delete()
                Log.e(TAG, "APK download failed: ${t.message}", t)
                _state.update {
                    it.copy(
                        status = AppUpdateStatus.Error(
                            message = t.message?.takeIf { it.isNotBlank() } ?: "Failed to download update APK.",
                            currentVersion = currentVersion,
                            info = info
                        ),
                        dialogVisible = true
                    )
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        val current = _state.value
        val info = current.latestInfo
        val currentVersion = readCurrentVersionName()
        _state.update {
            it.copy(
                status = if (info != null) {
                    AppUpdateStatus.Available(info, currentVersion)
                } else {
                    AppUpdateStatus.Idle
                }
            )
        }
    }

    fun canInstallPackages(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
    }

    fun installApk(apkPath: String): ApkInstallResult {
        val file = File(apkPath)
        if (!file.exists() || file.length() <= 0L) {
            _state.update { prev ->
                prev.copy(
                    pendingInstallPath = null,
                    status = prev.latestInfo?.let { AppUpdateStatus.Available(it, readCurrentVersionName()) }
                        ?: AppUpdateStatus.Idle
                )
            }
            return ApkInstallResult.FILE_MISSING
        }

        if (!canInstallPackages()) {
            _state.update { prev ->
                val ready = prev.latestInfo?.let {
                    AppUpdateStatus.ReadyToInstall(it, readCurrentVersionName(), apkPath, needsInstallPermission = true)
                } ?: prev.status
                prev.copy(pendingInstallPath = apkPath, status = ready, dialogVisible = true)
            }
            return ApkInstallResult.PERMISSION_REQUIRED
        }

        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            _state.update { prev ->
                val ready = prev.latestInfo?.let {
                    AppUpdateStatus.ReadyToInstall(it, readCurrentVersionName(), apkPath, needsInstallPermission = false)
                } ?: prev.status
                prev.copy(pendingInstallPath = null, status = ready)
            }
            ApkInstallResult.LAUNCHED
        }.getOrElse { err ->
            Log.e(TAG, "Failed to launch APK installer: ${err.message}", err)
            _state.update { prev ->
                prev.copy(
                    pendingInstallPath = null,
                    status = AppUpdateStatus.Error(
                        message = "Unable to open Android package installer: ${err.message ?: "unknown error"}",
                        currentVersion = readCurrentVersionName(),
                        info = prev.latestInfo
                    ),
                    dialogVisible = true
                )
            }
            ApkInstallResult.FAILED
        }
    }

    fun onAppResumed() {
        val pending = _state.value.pendingInstallPath ?: return
        if (canInstallPackages()) {
            installApk(pending)
        }
    }

    fun openUnknownSourcesSettings(): Result<Unit> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openReleasePage(url: String?): Result<Unit> = runCatching {
        val safeUrl = url?.takeIf { isTrustedGitHubUrl(it) } ?: AppLinks.GITHUB_RELEASES_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun readCurrentVersionName(): String {
        val pmVersion = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        }.getOrNull()
        return pmVersion?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
    }

    private fun finalizeAndInstall(info: AppUpdateInfo, currentVersion: String, file: File) {
        val needsPerm = !canInstallPackages()
        _state.update {
            it.copy(
                currentVersion = currentVersion,
                latestInfo = info,
                pendingInstallPath = if (needsPerm) file.absolutePath else null,
                status = AppUpdateStatus.ReadyToInstall(
                    info = info,
                    currentVersion = currentVersion,
                    apkPath = file.absolutePath,
                    needsInstallPermission = needsPerm
                ),
                dialogVisible = true
            )
        }
        if (!needsPerm) {
            installApk(file.absolutePath)
        }
    }

    private fun fetchLatestRelease(currentVersion: String): GitHubReleaseDto? {
        val conn = openTrustedConnection(
            urlString = AppLinks.GITHUB_LATEST_RELEASE_API,
            currentVersion = currentVersion,
            acceptHeader = "application/vnd.github+json"
        )
        return try {
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val dto = json.decodeFromString(GitHubReleaseDto.serializer(), body)
                    if (dto.draft || dto.tagName.isBlank()) null else dto
                }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                HttpURLConnection.HTTP_FORBIDDEN ->
                    throw IllegalStateException("GitHub API rate limit reached. Please try again later.")
                else ->
                    throw IllegalStateException("GitHub returned HTTP $code.")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openTrustedConnection(
        urlString: String,
        currentVersion: String,
        acceptHeader: String
    ): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS) {
            require(isTrustedGitHubUrl(currentUrl)) { "Blocked untrusted download host." }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", "Teledruvw-Android/$currentVersion")
                if (currentUrl.startsWith("https://api.github.com/")) {
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                }
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header.")
                }
                currentUrl = URI(currentUrl).resolve(location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while contacting GitHub.")
    }

    private fun toUpdateInfo(dto: GitHubReleaseDto): AppUpdateInfo {
        val asset = selectBestApkAsset(dto.assets)
        val cleanVersion = dto.tagName.trim().removePrefix("v").removePrefix("V")
        val rawBody = dto.body.orEmpty().trim()
        return AppUpdateInfo(
            tagName = dto.tagName.trim(),
            versionName = cleanVersion.ifBlank { dto.tagName.trim() },
            releaseTitle = dto.name?.takeIf { it.isNotBlank() } ?: "Teledruvw ${dto.tagName.trim()}",
            publishedDate = formatPublishedDate(dto.publishedAt),
            rawNotes = rawBody,
            highlights = parseChangelogBullets(rawBody),
            htmlUrl = dto.htmlUrl.takeIf { isTrustedGitHubUrl(it) } ?: AppLinks.GITHUB_RELEASES_URL,
            apkName = asset?.name,
            apkDownloadUrl = asset?.browserDownloadUrl,
            apkSizeBytes = asset?.size ?: 0L
        )
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
    }

    companion object {
        private const val TAG = "AppUpdateManager"
        private const val UPDATES_DIR_NAME = "updates"
        private const val MAX_REDIRECTS = 6
        private const val AUTO_CHECK_COOLDOWN_MS = 30L * 60L * 1000L

        private val TRUSTED_HOSTS = setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com",
            "codeload.github.com"
        )

        fun isTrustedGitHubUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            return runCatching {
                val uri = URI(url.trim())
                val scheme = uri.scheme?.lowercase(Locale.US)
                val host = uri.host?.lowercase(Locale.US)
                scheme == "https" && host != null && TRUSTED_HOSTS.contains(host)
            }.getOrDefault(false)
        }

        fun isNewerVersion(remote: String, current: String): Boolean {
            val remoteTrim = remote.trim().removePrefix("v").removePrefix("V")
            val currentTrim = current.trim().removePrefix("v").removePrefix("V")
            if (remoteTrim.isBlank()) return false
            if (currentTrim.isBlank()) return true

            val remoteCore = remoteTrim.substringBefore('-').substringBefore('+')
            val currentCore = currentTrim.substringBefore('-').substringBefore('+')

            val remoteParts = remoteCore.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val currentParts = currentCore.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }

            // Equal numeric segments: stable release is newer than a pre-release/debug tag
            val remoteHasPre = remoteTrim.contains('-')
            val currentHasPre = currentTrim.contains('-')
            return !remoteHasPre && currentHasPre
        }

        fun selectBestApkAsset(assets: List<GitHubAssetDto>): GitHubAssetDto? {
            val validApks = assets.filter {
                it.name.endsWith(".apk", ignoreCase = true) && isTrustedGitHubUrl(it.browserDownloadUrl)
            }
            if (validApks.isEmpty()) return null
            return validApks.firstOrNull { it.name.equals("app-release.apk", ignoreCase = true) }
                ?: validApks.firstOrNull {
                    it.name.contains("release", ignoreCase = true) && !it.name.contains("debug", ignoreCase = true)
                }
                ?: validApks.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
                ?: validApks.first()
        }

        fun parseChangelogBullets(body: String?): List<String> {
            if (body.isNullOrBlank()) return emptyList()
            val markdownLinkRegex = Regex("\\[([^\\]]+)]\\([^)]+\\)")
            val trailingPrRegex = Regex("\\s+by\\s+@[A-Za-z0-9_-]+\\s+in\\s+https?://\\S+$", RegexOption.IGNORE_CASE)
            val trailingHashRegex = Regex("\\s*\\([0-9a-fA-F]{6,12}\\)$")
            val bulletLines = mutableListOf<String>()
            val plainLines = mutableListOf<String>()

            for (rawLine in body.lineSequence()) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed == "---" || trimmed == "***" || trimmed.startsWith("<!--")) continue
                if (trimmed.startsWith("#")) continue
                if (trimmed.startsWith("**Full Changelog**", ignoreCase = true) ||
                    trimmed.startsWith("Full Changelog:", ignoreCase = true)
                ) continue

                val isBullet = trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")
                val withoutMarker = if (isBullet) trimmed.substring(2).trim() else trimmed
                val cleaned = withoutMarker
                    .replace(markdownLinkRegex, "$1")
                    .replace(trailingPrRegex, "")
                    .replace(trailingHashRegex, "")
                    .replace("**", "")
                    .replace("__", "")
                    .replace("`", "")
                    .trim()

                if (cleaned.isEmpty()) continue
                if (isBullet) {
                    bulletLines.add(cleaned)
                } else {
                    plainLines.add(cleaned)
                }
            }

            val chosen = if (bulletLines.isNotEmpty()) bulletLines else plainLines
            return chosen.distinct().take(20)
        }

        fun formatPublishedDate(isoDate: String?): String {
            if (isoDate.isNullOrBlank()) return ""
            return runCatching {
                val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val date = parser.parse(isoDate.trim()) ?: return ""
                val formatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                formatter.format(date)
            }.getOrDefault("")
        }
    }
}
