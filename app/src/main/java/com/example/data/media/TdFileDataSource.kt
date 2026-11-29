package com.example.data.media

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.example.data.tdlib.TdFileInfo
import com.example.data.tdlib.TdLibManager
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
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
 * Progressive Media3 DataSource reading directly from TDLib's partially downloaded local file.
 *
 * Key optimizations:
 * - Zero busy-waiting: blocks on a per-file Condition signalled synchronously by UpdateFile.
 * - Large sequential chunk buffering (512 KB reads from RandomAccessFile, served from RAM).
 * - Skips DownloadFile when GetFileDownloadedPrefixSize shows requested bytes are already local.
 * - Debounces rapid seeks (~300 ms) so only the latest requested offset is sent to TDLib.
 * - Recovers from ~8s stalls and retries TDLib errors up to 3 times with backoff before failing.
 * - Never deletes partial files in close().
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
    private var contiguousKnownEnd: Long = 0L
    private var raf: RandomAccessFile? = null
    private var opened: Boolean = false

    // 512 KB chunk read-ahead buffer (within 256 KB - 1 MB target range)
    private val chunkBuffer = ByteArray(CHUNK_BUFFER_SIZE)
    private var chunkStartPos: Long = -1L
    private var chunkValidLen: Int = 0

    @Volatile
    private var closed: Boolean = false
    private var monitor: TdLibManager.StreamFileMonitor? = null

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        closed = false
        chunkStartPos = -1L
        chunkValidLen = 0

        val parsedFileId = dataSpec.uri.lastPathSegment?.toIntOrNull()
            ?: throw IOException("Invalid TDLib stream URI: ${dataSpec.uri}")
        fileId = parsedFileId
        accountId = dataSpec.uri.getQueryParameter("accountId")?.toLongOrNull() ?: defaultAccountId
        expectedSize = dataSpec.uri.getQueryParameter("size")?.toLongOrNull() ?: 0L
        position = dataSpec.position
        contiguousKnownEnd = position

        val fileMonitor = tdLibManager.getStreamMonitor(fileId)
        monitor = fileMonitor
        val seekSeq = fileMonitor.seekSeq.incrementAndGet()
        fileMonitor.wakeAll()

        Log.d(
            TAG,
            "open(fileId=$fileId, position=$position, length=${dataSpec.length}, expectedSize=$expectedSize)"
        )

        transferInitializing(dataSpec)

        var info = runBlocking { tdLibManager.getFileInfo(accountId, fileId) }
        info?.let { fileMonitor.onFileUpdate(it) }

        val resolvedInitialSize = (info?.effectiveSize ?: 0L).takeIf { it > 0L } ?: expectedSize
        totalSize = resolvedInitialSize

        val alreadyComplete = info?.isDownloadingCompleted == true &&
            !info.localPath.isNullOrBlank() &&
            File(info.localPath!!).exists()

        if (alreadyComplete) {
            contiguousKnownEnd = maxOf(position, totalSize)
            Log.d(
                TAG,
                "DownloadFile skipped fileId=$fileId pos=$position (file already complete, size=$totalSize)"
            )
        } else {
            val existingPrefix = runBlocking {
                tdLibManager.getDownloadedPrefixSize(accountId, fileId, position)
            }
            if (existingPrefix > 0L) {
                contiguousKnownEnd = position + existingPrefix
                Log.d(
                    TAG,
                    "DownloadFile skipped fileId=$fileId pos=$position (available=$existingPrefix contiguous bytes)"
                )
            } else {
                // Debounce rapid seeks (~300 ms) so intermediate scrub offsets never thrash TDLib
                val shouldDebounce = fileMonitor.lastSeekIssueMs > 0L &&
                    (position > 0L || System.currentTimeMillis() - fileMonitor.lastSeekIssueMs < SEEK_DEBOUNCE_MS)
                if (shouldDebounce) {
                    awaitDebounceWindow(fileMonitor, seekSeq)
                }

                // Re-check whether bytes became available or another seek superseded us
                if (fileMonitor.seekSeq.get() != seekSeq) {
                    Log.d(TAG, "Seek superseded before DownloadFile fileId=$fileId pos=$position")
                    throw InterruptedIOException("Seek superseded for $fileId at $position")
                }

                val prefixAfterDebounce = runBlocking {
                    tdLibManager.getDownloadedPrefixSize(accountId, fileId, position)
                }
                if (prefixAfterDebounce > 0L) {
                    contiguousKnownEnd = position + prefixAfterDebounce
                    Log.d(
                        TAG,
                        "DownloadFile skipped after debounce fileId=$fileId pos=$position (available=$prefixAfterDebounce bytes)"
                    )
                } else {
                    fileMonitor.lastSeekIssueMs = System.currentTimeMillis()
                    Log.d(TAG, "DownloadFile issued fileId=$fileId offset=$position priority=32 limit=0")
                    info = try {
                        runBlocking {
                            tdLibManager.downloadFileWithRetry(
                                accountId = accountId,
                                fileId = fileId,
                                offset = position,
                                priority = 32,
                                limit = 0L
                            )
                        }
                    } catch (t: Throwable) {
                        if (t is InterruptedException) {
                            Thread.currentThread().interrupt()
                            throw InterruptedIOException("Interrupted opening TDLib stream for $fileId")
                        }
                        throw IOException("Failed to start stream for $fileId: ${t.message}", t)
                    }
                }
            }
        }

        // Wait via Condition for local partial file path creation (zero busy-waiting)
        val deadlineMs = System.currentTimeMillis() + OPEN_PATH_TIMEOUT_MS
        var localPath = info?.localPath?.takeIf { it.isNotBlank() && File(it).exists() }
            ?: fileMonitor.latestInfo?.localPath?.takeIf { it.isNotBlank() && File(it).exists() }
        while (localPath == null) {
            checkInterruptedOrClosed(fileMonitor, seekSeq)
            val remainingMs = deadlineMs - System.currentTimeMillis()
            if (remainingMs <= 0L) {
                throw IOException("Timed out waiting for TDLib local file handle for $fileId")
            }
            awaitCondition(fileMonitor, minOf(WAIT_SLICE_MS, remainingMs))
            localPath = fileMonitor.latestInfo?.localPath?.takeIf { it.isNotBlank() && File(it).exists() }
                ?: runBlocking { tdLibManager.getFileInfo(accountId, fileId) }
                    ?.also { fileMonitor.onFileUpdate(it) }
                    ?.localPath?.takeIf { it.isNotBlank() && File(it).exists() }
        }

        raf = RandomAccessFile(File(localPath), "r").apply {
            seek(position)
        }

        val finalSize = (fileMonitor.latestInfo?.effectiveSize ?: info?.effectiveSize ?: 0L)
            .takeIf { it > 0L } ?: expectedSize
        totalSize = finalSize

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
        val fileMonitor = monitor ?: tdLibManager.getStreamMonitor(fileId)
        checkInterruptedOrClosed()

        // 1. Fast path: serve from 512 KB RAM chunk buffer if within range
        if (chunkStartPos >= 0L && position >= chunkStartPos && position < chunkStartPos + chunkValidLen) {
            val bufOffset = (position - chunkStartPos).toInt()
            val bufferedAvail = chunkValidLen - bufOffset
            val toCopy = clampToRemaining(minOf(length, bufferedAvail).toLong()).toInt()
            if (toCopy > 0) {
                System.arraycopy(chunkBuffer, bufOffset, buffer, offset, toCopy)
                position += toCopy
                if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                    bytesRemaining = (bytesRemaining - toCopy).coerceAtLeast(0L)
                }
                bytesTransferred(toCopy)
                return toCopy
            }
        }

        // 2. Determine contiguous bytes available on disk from current position without excessive calls
        var available = queryAvailableBytesFast(fileHandle, fileMonitor)
        if (available <= 0L) {
            available = waitForAvailableBytes(fileHandle, fileMonitor)
            if (available == EOF_SENTINEL) {
                return C.RESULT_END_OF_INPUT
            }
        }

        // 3. Read in large chunks (up to 512 KB) from RandomAccessFile
        val maxWanted = clampToRemaining(length.toLong())
        if (maxWanted <= 0L) return C.RESULT_END_OF_INPUT

        if (maxWanted >= CHUNK_BUFFER_SIZE) {
            val directToRead = minOf(maxWanted, available).toInt().coerceAtLeast(1)
            fileHandle.seek(position)
            val bytesRead = fileHandle.read(buffer, offset, directToRead)
            if (bytesRead <= 0) {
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

        val chunkReadSize = minOf(available, clampToRemaining(CHUNK_BUFFER_SIZE.toLong()))
            .coerceAtLeast(1L)
            .toInt()
        fileHandle.seek(position)
        val chunkRead = fileHandle.read(chunkBuffer, 0, chunkReadSize)
        if (chunkRead <= 0) {
            if (bytesRemaining != C.LENGTH_UNSET.toLong() && bytesRemaining > 0L) {
                throw IOException("Unexpected EOF while streaming TDLib file $fileId at $position")
            }
            return C.RESULT_END_OF_INPUT
        }

        chunkStartPos = position
        chunkValidLen = chunkRead

        val toCopy = minOf(maxWanted.toInt(), chunkRead).coerceAtLeast(1)
        System.arraycopy(chunkBuffer, 0, buffer, offset, toCopy)
        position += toCopy
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining = (bytesRemaining - toCopy).coerceAtLeast(0L)
        }
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        closed = true
        monitor?.wakeAll()
        chunkStartPos = -1L
        chunkValidLen = 0
        try {
            raf?.close()
        } finally {
            raf = null
            uri = null
            // Intentionally keep partial files intact on disk when player pauses/seeks/exits.
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun queryAvailableBytesFast(
        fileHandle: RandomAccessFile,
        fileMonitor: TdLibManager.StreamFileMonitor
    ): Long {
        val cached = contiguousKnownEnd - position
        if (cached > 0L) return cached

        val info = fileMonitor.latestInfo
        if (info != null) {
            if (info.effectiveSize > 0L) totalSize = info.effectiveSize
            if (info.isDownloadingCompleted) {
                val len = runCatching { fileHandle.length() }.getOrDefault(totalSize)
                val avail = (len - position).coerceAtLeast(0L)
                if (avail > 0L) {
                    contiguousKnownEnd = position + avail
                    return avail
                }
            } else if (info.downloadOffset <= position &&
                info.downloadOffset + info.downloadedPrefixSize > position
            ) {
                val end = info.downloadOffset + info.downloadedPrefixSize
                val avail = end - position
                contiguousKnownEnd = end
                return avail
            }
        }

        val prefix = runBlocking {
            tdLibManager.getDownloadedPrefixSize(accountId, fileId, position)
        }
        if (prefix > 0L) {
            contiguousKnownEnd = position + prefix
        }
        return prefix
    }

    private fun waitForAvailableBytes(
        fileHandle: RandomAccessFile,
        fileMonitor: TdLibManager.StreamFileMonitor
    ): Long {
        var available = 0L
        var lastBytesArrivalMs = System.currentTimeMillis()
        var stallRecoveries = 0
        var lastObservedPrefix = 0L
        var kickedIdleOnce = false

        Log.d(TAG, "Waiting for bytes fileId=$fileId pos=$position available=0")

        while (available <= 0L) {
            checkInterruptedOrClosed()
            if (totalSize > 0L && position >= totalSize) {
                return EOF_SENTINEL
            }

            // If TDLib isn't downloading right now (e.g. just finished cached prefix from head/previous range),
            // issue DownloadFile immediately instead of sitting idle for 8 seconds.
            val latest = fileMonitor.latestInfo
            if (!kickedIdleOnce && latest != null && !latest.isDownloadingCompleted && !latest.isDownloadingActive) {
                kickedIdleOnce = true
                Log.d(TAG, "DownloadFile issued (continuation) fileId=$fileId offset=$position priority=32 limit=0")
                reissueDownloadWithRetry(position)
                lastBytesArrivalMs = System.currentTimeMillis()
            }

            // Block on Condition signalled synchronously by UpdateFile (zero busy-waiting)
            awaitCondition(fileMonitor, WAIT_SLICE_MS)
            checkInterruptedOrClosed()

            available = queryAvailableBytesFast(fileHandle, fileMonitor)
            if (available > 0L) {
                Log.d(TAG, "Available bytes ready fileId=$fileId pos=$position available=$available")
                return available
            }

            val nowMs = System.currentTimeMillis()
            val curObserved = fileMonitor.lastObservedBytes
            val prefixNow = if (curObserved > lastObservedPrefix && fileMonitor.latestInfo?.downloadOffset == position) {
                curObserved
            } else {
                0L
            }
            if (prefixNow > lastObservedPrefix) {
                lastObservedPrefix = prefixNow
                lastBytesArrivalMs = nowMs
            }

            if (nowMs - lastBytesArrivalMs >= STALL_TIMEOUT_MS) {
                stallRecoveries++
                Log.w(
                    TAG,
                    "Stall detected (${nowMs - lastBytesArrivalMs}ms without new bytes) " +
                        "fileId=$fileId pos=$position recoveryAttempt=$stallRecoveries/$MAX_STALL_RECOVERIES"
                )
                if (stallRecoveries > MAX_STALL_RECOVERIES) {
                    throw IOException(
                        "Telegram video stream stalled at byte $position after $MAX_STALL_RECOVERIES retries"
                    )
                }
                reissueDownloadWithRetry(position)
                lastBytesArrivalMs = System.currentTimeMillis()
            }
        }
        return available
    }

    private fun reissueDownloadWithRetry(offset: Long) {
        try {
            runBlocking {
                tdLibManager.downloadFileWithRetry(
                    accountId = accountId,
                    fileId = fileId,
                    offset = offset,
                    priority = 32,
                    limit = 0L
                )
            }
        } catch (t: Throwable) {
            if (t is InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("Interrupted retrying TDLib download")
            }
            throw IOException("TDLib download failed after retries: ${t.message}", t)
        }
    }

    private fun awaitDebounceWindow(
        fileMonitor: TdLibManager.StreamFileMonitor,
        seekSeq: Long
    ) {
        val deadlineMs = System.currentTimeMillis() + SEEK_DEBOUNCE_MS
        while (true) {
            checkInterruptedOrClosed(fileMonitor, seekSeq)
            val remaining = deadlineMs - System.currentTimeMillis()
            if (remaining <= 0L) break
            awaitCondition(fileMonitor, remaining)
        }
    }

    private fun awaitCondition(fileMonitor: TdLibManager.StreamFileMonitor, timeoutMs: Long) {
        if (timeoutMs <= 0L) return
        try {
            fileMonitor.lock.withLock {
                if (!closed && !Thread.currentThread().isInterrupted) {
                    fileMonitor.condition.await(timeoutMs, TimeUnit.MILLISECONDS)
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("TDLib stream wait interrupted for $fileId")
        }
    }

    private fun clampToRemaining(requested: Long): Long {
        return if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            requested
        } else {
            minOf(requested, bytesRemaining)
        }
    }

    private fun checkInterruptedOrClosed(
        fileMonitor: TdLibManager.StreamFileMonitor? = null,
        expectedSeq: Long = -1L
    ) {
        if (closed) {
            throw IOException("TDLib stream DataSource closed")
        }
        if (Thread.currentThread().isInterrupted) {
            throw InterruptedIOException("TDLib stream DataSource interrupted")
        }
        if (fileMonitor != null && expectedSeq >= 0L && fileMonitor.seekSeq.get() != expectedSeq) {
            throw InterruptedIOException("Seek superseded for $fileId at $position")
        }
    }

    companion object {
        private const val TAG = TdLibManager.TAG_STREAM
        private const val CHUNK_BUFFER_SIZE = 512 * 1024 // 512 KB (within 256 KB - 1 MB)
        private const val SEEK_DEBOUNCE_MS = 300L
        private const val WAIT_SLICE_MS = 1_000L
        private const val STALL_TIMEOUT_MS = 8_000L
        private const val OPEN_PATH_TIMEOUT_MS = 15_000L
        private const val MAX_STALL_RECOVERIES = 3
        private const val EOF_SENTINEL = -1L
    }
}
