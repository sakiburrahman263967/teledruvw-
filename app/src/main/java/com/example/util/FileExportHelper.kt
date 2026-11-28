package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FileExportHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun openWithExternalApp(localPath: String, mime: String): Result<Unit> = runCatching {
        val file = File(localPath)
        require(file.exists()) { "File not downloaded yet" }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val resolvedMime = when {
            file.name.endsWith(".apk", ignoreCase = true) ||
                mime.contains("android.package-archive", ignoreCase = true) ->
                "application/vnd.android.package-archive"
            mime.isNotBlank() -> mime
            else -> "*/*"
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareFile(localPath: String, mime: String, fileName: String): Result<Unit> = runCatching {
        val file = File(localPath)
        require(file.exists()) { "File must be downloaded before sharing" }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share $fileName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    suspend fun saveToDevice(
        localPath: String,
        fileName: String,
        mime: String,
        customTreeUri: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(localPath)
            require(source.exists()) { "Downloaded file not found" }

            if (!customTreeUri.isNullOrBlank()) {
                val treeUri = Uri.parse(customTreeUri)
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val created = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    mime.ifBlank { "application/octet-stream" },
                    fileName
                ) ?: error("Unable to create document in selected folder")
                context.contentResolver.openOutputStream(created)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Unable to open destination stream")
                return@runCatching created.toString()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Teledruvw")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore insert failed")
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Failed to write to Downloads")
                uri.toString()
            } else {
                val downloadsDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "Teledruvw"
                ).apply { mkdirs() }
                val dest = File(downloadsDir, fileName)
                source.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        }
    }
}
