package com.example.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList()
)

@Serializable
data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
    @SerialName("content_type") val contentType: String? = null
)

data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val publishedDate: String,
    val rawNotes: String,
    val highlights: List<String>,
    val htmlUrl: String,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long
)

sealed class AppUpdateStatus {
    data object Idle : AppUpdateStatus()
    data object Checking : AppUpdateStatus()
    data class UpToDate(val currentVersion: String) : AppUpdateStatus()
    data class Available(val info: AppUpdateInfo, val currentVersion: String) : AppUpdateStatus()
    data class Downloading(
        val info: AppUpdateInfo,
        val currentVersion: String,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateStatus() {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val currentVersion: String,
        val apkPath: String,
        val needsInstallPermission: Boolean = false
    ) : AppUpdateStatus()

    data class Error(
        val message: String,
        val currentVersion: String,
        val info: AppUpdateInfo? = null
    ) : AppUpdateStatus()
}

data class AppUpdateState(
    val status: AppUpdateStatus = AppUpdateStatus.Idle,
    val currentVersion: String = "",
    val dialogVisible: Boolean = false,
    val pendingInstallPath: String? = null,
    val latestInfo: AppUpdateInfo? = null,
    val upToDateNoticeToken: Long = 0L
)

enum class ApkInstallResult {
    LAUNCHED,
    PERMISSION_REQUIRED,
    FILE_MISSING,
    FAILED
}
