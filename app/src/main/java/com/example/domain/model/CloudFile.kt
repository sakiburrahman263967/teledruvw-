package com.example.domain.model

enum class FileCategory(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    ARCHIVES("Archives"),
    OTHER("Other")
}

enum class FileSortOption(val label: String) {
    DATE_DESC("Newest first"),
    DATE_ASC("Oldest first"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Largest first"),
    SIZE_ASC("Smallest first")
}

enum class FileTransferState {
    REMOTE,
    UPLOADING,
    DOWNLOADING,
    DOWNLOADED,
    FAILED
}

data class CloudFile(
    val id: Long,
    val accountId: Long,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val name: String,
    val mime: String,
    val size: Long,
    val date: Long,
    val isStarred: Boolean = false,
    val localPath: String? = null,
    val thumbnailPath: String? = null,
    val thumbnailFileId: Int? = null,
    val state: FileTransferState = FileTransferState.REMOTE,
    val category: FileCategory = categorizeMimeAndName(mime, name),
    val folderName: String = ""
) {
    val isApk: Boolean
        get() = mime.equals("application/vnd.android.package-archive", ignoreCase = true) ||
            mime.contains("android.package-archive", ignoreCase = true) ||
            name.lowercase().let {
                it.endsWith(".apk") || it.endsWith(".xapk") || it.endsWith(".apkm") || it.endsWith(".apks")
            }

    companion object {
        fun categorizeMimeAndName(mime: String, name: String): FileCategory {
            val lowerMime = mime.lowercase()
            val lowerName = name.lowercase()
            return when {
                lowerMime.startsWith("image/") ||
                    lowerName.endsWithAny(".jpg", ".jpeg", ".png", ".webp", ".gif", ".heic") ->
                    FileCategory.IMAGES
                lowerMime.startsWith("video/") ||
                    lowerName.endsWithAny(".mp4", ".mkv", ".mov", ".webm", ".3gp", ".ts", ".avi", ".flv", ".wmv") ->
                    FileCategory.VIDEOS
                lowerMime.startsWith("audio/") ||
                    lowerName.endsWithAny(".mp3", ".ogg", ".oga", ".opus", ".flac", ".wav", ".m4a", ".aac", ".amr", ".wma") ->
                    FileCategory.AUDIO
                lowerMime == "application/vnd.android.package-archive" ||
                    lowerMime.contains("android.package-archive") ||
                    lowerName.endsWithAny(".apk", ".xapk", ".apkm", ".apks") ->
                    FileCategory.DOCUMENTS
                lowerMime.contains("zip") ||
                    lowerMime.contains("rar") ||
                    lowerMime.contains("7z") ||
                    lowerMime.contains("tar") ||
                    lowerMime.contains("gzip") ||
                    lowerName.endsWithAny(".zip", ".rar", ".7z", ".tar", ".gz", ".bz2") ->
                    FileCategory.ARCHIVES
                lowerMime.contains("pdf") ||
                    lowerMime.contains("word") ||
                    lowerMime.contains("document") ||
                    lowerMime.contains("sheet") ||
                    lowerMime.contains("presentation") ||
                    lowerMime.startsWith("text/") ||
                    lowerName.endsWithAny(
                        ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx", ".txt", ".md", ".csv"
                    ) ->
                    FileCategory.DOCUMENTS
                else -> FileCategory.OTHER
            }
        }

        private fun String.endsWithAny(vararg suffixes: String): Boolean =
            suffixes.any { this.endsWith(it) }
    }
}
