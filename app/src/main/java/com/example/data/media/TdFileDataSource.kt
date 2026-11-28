package com.example.data.media

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.example.data.tdlib.TdLibManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

@UnstableApi
class TdFileDataSourceFactory(
    private val tdLibManager: TdLibManager,
    private val accountId: Long
) : DataSource.Factory {
    override fun createDataSource(): DataSource = TdFileDataSource(tdLibManager, accountId)

    companion object {
        fun buildStreamUri(accountId: Long, fileId: Int, totalSize: Long): Uri =
            Uri.Builder()
                .scheme("td")
                .authority("file")
                .appendPath(fileId.toString())
                .appendQueryParameter("accountId", accountId.toString())
                .appendQueryParameter("size", totalSize.coerceAtLeast(0L).toString())
                .build()
    }
}

/**
 * Progressive Media3 DataSource that reads bytes directly from TDLib's partially downloaded file
 * on disk as TDLib streams chunks starting from the requested offset (supports initial buffering
 * and seeks to arbitrary byte offsets, e.g. MP4 moov atoms or timeline scrubs).
 *
 * Intentionally does NOT cancel the TDLib download inside close() because ExoPlayer frequently
 * closes and reopens DataSources while probing containers and seeking.
 */
@UnstableApi
class TdFileDataSource(
    private val tdLibManager: TdLibManager,
    private val defaultAccountId: Long
) : BaseDataSource(/* isNetwork = */ true) {

    private var uri: Uri? = null
    private var accountId: Long = defaultAccountId
    private var fileId: Int = 0
    private var expectedSize: Long = 0L
    private var totalSize: Long = 0L
    private var position: Long = 0L
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var raf: RandomAccessFile? = null
    private var opened: Boolean = false

    @Volatile
    private var closed: Boolean = false

    private val lock = ReentrantLock()
    private val bytesAvailableCondition = lock.newCondition()
    private var updateCollectorJob: Job? = null

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        closed = false

        val parsedFileId = dataSpec.uri.lastPathSegment?.toIntOrNull()
            ?: throw IOException("Invalid TDLib stream URI: ${dataSpec.uri}")
        fileId = parsedFileId
        accountId = dataSpec.uri.getQueryParameter("accountId")?.toLongOrNull() ?: defaultAccountId
        expectedSize = dataSpec.uri.getQueryParameter("size")?.toLongOrNull() ?: 0L
        position = dataSpec.position

        transferInitializing(dataSpec)

        startObservingFileUpdates()

        var info = runBlocking { tdLibManager.getFileInfo(accountId, fileId) }
        val alreadyComplete = info?.isDownloadingCompleted == true &&
            !info.localPath.isNullOrBlank() &&
            File(info.localPath!!).exists()

        if (!alreadyComplete) {
            info = runBlocking {
                tdLibManager.startDownloadFile(
                    accountId = accountId,
                    fileId = fileId,
                    offset = position,
                    priority = 32
                )
            }
        }

        val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        var localPath = info?.localPath?.takeIf { it.isNotBlank() && File(it).exists() }
        while (localPath == null) {
            checkInterruptedOrClosed()
            if (System.nanoTime() >= deadlineNs) {
                throw IOException("Timed out waiting for TDLib to create local stream file for $fileId")
            }
            lock.withLock {
                bytesAvailableCondition.await(120, TimeUnit.MILLISECONDS)
            }
            val latest = runBlocking { tdLibManager.getFileInfo(accountId, fileId) }
            if (latest != null) {
                info = latest
                localPath = latest.localPath?.takeIf { it.isNotBlank() && File(it).exists() }
            }
        }

        raf = RandomAccessFile(File(localPath), "r").apply {
            seek(position)
        }

        val resolvedSize = (info?.effectiveSize ?: 0L).takeIf { it > 0L } ?: expectedSize
        totalSize = resolvedSize

        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else if (totalSize > 0L) {
            (totalSize - position).coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        if (totalSize > 0L && position >= totalSize) return C.RESULT_END_OF_INPUT

        val fileHandle = raf ?: throw IOException("DataSource not opened")

        var available = queryAvailableContiguousBytes()
        if (available <= 0L) {
            val waitDeadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
            var lastReissueNs = System.nanoTime()
            while (available <= 0L) {
                checkInterruptedOrClosed()
                if (totalSize > 0L && position >= totalSize) {
                    return C.RESULT_END_OF_INPUT
                }
                val nowNs = System.nanoTime()
                if (nowNs >= waitDeadlineNs) {
                    throw IOException("Timed out waiting for Telegram video stream chunks at offset $position")
                }

                // If TDLib stopped active download while more bytes are needed, re-issue at current offset
                if (nowNs - lastReissueNs >= TimeUnit.MILLISECONDS.toNanos(1200)) {
                    lastReissueNs = nowNs
                    val currentInfo = runBlocking { tdLibManager.getFileInfo(accountId, fileId) }
                    if (currentInfo != null &&
                        !currentInfo.isDownloadingCompleted &&
                        !currentInfo.isDownloadingActive
                    ) {
                        runBlocking {
                            runCatching {
                                tdLibManager.startDownloadFile(
                                    accountId = accountId,
                                    fileId = fileId,
                                    offset = position,
                                    priority = 32
                                )
                            }
                        }
                    }
                }

                lock.withLock {
                    bytesAvailableCondition.await(200, TimeUnit.MILLISECONDS)
                }
                available = queryAvailableContiguousBytes()
            }
        }

        val maxBySpec = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length.toLong()
        } else {
            minOf(length.toLong(), bytesRemaining)
        }
        val toRead = minOf(maxBySpec, available).toInt().coerceAtLeast(1)

        fileHandle.seek(position)
        val bytesRead = fileHandle.read(buffer, offset, toRead)
        if (bytesRead == -1) {
            if (bytesRemaining != C.LENGTH_UNSET.toLong() && bytesRemaining > 0L) {
                throw IOException("Unexpected EOF while streaming TDLib file $fileId at $position")
            }
            return C.RESULT_END_OF_INPUT
        }

        position += bytesRead
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining = (bytesRemaining - bytesRead).coerceAtLeast(0L)
        }
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        closed = true
        updateCollectorJob?.cancel()
        updateCollectorJob = null
        lock.withLock {
            bytesAvailableCondition.signalAll()
        }
        try {
            raf?.close()
        } finally {
            raf = null
            uri = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun startObservingFileUpdates() {
        updateCollectorJob?.cancel()
        updateCollectorJob = CoroutineScope(Dispatchers.IO).launch {
            tdLibManager.fileUpdates.collect { update ->
                if (update.id == fileId) {
                    if (update.effectiveSize > 0L) {
                        totalSize = update.effectiveSize
                    }
                    lock.withLock {
                        bytesAvailableCondition.signalAll()
                    }
                }
            }
        }
    }

    private fun queryAvailableContiguousBytes(): Long {
        val prefix = runBlocking {
            tdLibManager.getDownloadedPrefixSize(accountId, fileId, position)
        }
        if (prefix > 0L) return prefix

        val info = runBlocking { tdLibManager.getFileInfo(accountId, fileId) } ?: return 0L
        if (info.effectiveSize > 0L) {
            totalSize = info.effectiveSize
        }
        if (info.isDownloadingCompleted) {
            val len = runCatching { raf?.length() ?: totalSize }.getOrDefault(totalSize)
            return (len - position).coerceAtLeast(0L)
        }
        return 0L
    }

    private fun checkInterruptedOrClosed() {
        if (closed) {
            throw IOException("TDLib stream DataSource closed")
        }
        if (Thread.currentThread().isInterrupted) {
            throw InterruptedIOException("TDLib stream DataSource interrupted")
        }
    }
}
