package com.example.data.media

import java.io.File
import java.io.RandomAccessFile

/**
 * Inspects MP4/ISO-BMFF and Matroska/WebM headers to determine whether the seek/index metadata
 * (`moov` atom for MP4/MOV, `Cues` element for MKV/WebM) already lives in the leading bytes
 * of the file or is likely located at the tail so the player can prefetch the tail before starting.
 */
object VideoContainerHelper {

    private val EBML_MAGIC = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    private val MKV_CUES_ID = byteArrayOf(0x1C, 0x53, 0xBB.toByte(), 0x6B)
    private val MP4_LEADING_BOXES = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "pnot")

    fun isIsoBmffMp4(bytes: ByteArray, length: Int = bytes.size): Boolean {
        if (length < 8) return false
        val boxType = readAscii4(bytes, 4)
        return boxType in MP4_LEADING_BOXES
    }

    fun isMatroskaOrWebm(bytes: ByteArray, length: Int = bytes.size): Boolean {
        if (length < 4) return false
        return bytes[0] == EBML_MAGIC[0] &&
            bytes[1] == EBML_MAGIC[1] &&
            bytes[2] == EBML_MAGIC[2] &&
            bytes[3] == EBML_MAGIC[3]
    }

    /**
     * Walks top-level ISO BMFF boxes within [0, length) looking for the "moov" container atom.
     */
    fun hasMoovAtomInPrefix(bytes: ByteArray, length: Int = bytes.size): Boolean {
        val limit = length.coerceAtMost(bytes.size)
        var offset = 0L
        var boxesVisited = 0
        while (offset + 8L <= limit && boxesVisited < 128) {
            boxesVisited++
            val off = offset.toInt()
            val rawSize = readUInt32BigEndian(bytes, off)
            val boxType = readAscii4(bytes, off + 4)
            if (boxType == "moov") return true

            val boxSize: Long
            if (rawSize == 1L) {
                if (offset + 16L > limit) break
                boxSize = readInt64BigEndian(bytes, off + 8)
                if (boxSize < 16L) break
            } else if (rawSize == 0L) {
                // Extends to EOF (typically mdat); moov is not in this prefix if we hit EOF box.
                break
            } else {
                if (rawSize < 8L) break
                boxSize = rawSize
            }

            if (boxSize > limit - offset) {
                // Box extends past prefix (commonly mdat before a trailing moov)
                break
            }
            offset += boxSize
        }
        return false
    }

    fun hasMkvCuesInPrefix(bytes: ByteArray, length: Int = bytes.size): Boolean {
        val limit = length.coerceAtMost(bytes.size)
        if (limit < MKV_CUES_ID.size) return false
        val lastStart = limit - MKV_CUES_ID.size
        for (i in 0..lastStart) {
            if (bytes[i] == MKV_CUES_ID[0] &&
                bytes[i + 1] == MKV_CUES_ID[1] &&
                bytes[i + 2] == MKV_CUES_ID[2] &&
                bytes[i + 3] == MKV_CUES_ID[3]
            ) {
                return true
            }
        }
        return false
    }

    fun needsTailIndexPrefetch(
        headBytes: ByteArray,
        length: Int,
        fileName: String,
        mime: String,
        supportsStreaming: Boolean?,
        totalSize: Long
    ): Boolean {
        if (supportsStreaming == true) return false
        if (totalSize <= 4L * 1024L * 1024L) return false
        val limit = length.coerceAtMost(headBytes.size)
        if (limit < 16) return false

        val lowerName = fileName.lowercase()
        val lowerMime = mime.lowercase()
        val looksMp4 = isIsoBmffMp4(headBytes, limit) ||
            lowerMime.contains("mp4") ||
            lowerMime.contains("quicktime") ||
            lowerName.endsWith(".mp4") ||
            lowerName.endsWith(".mov") ||
            lowerName.endsWith(".m4v") ||
            lowerName.endsWith(".3gp")

        if (looksMp4) {
            return !hasMoovAtomInPrefix(headBytes, limit)
        }

        val looksMkv = isMatroskaOrWebm(headBytes, limit) ||
            lowerMime.contains("matroska") ||
            lowerMime.contains("webm") ||
            lowerName.endsWith(".mkv") ||
            lowerName.endsWith(".webm")

        if (looksMkv) {
            return !hasMkvCuesInPrefix(headBytes, limit)
        }

        return false
    }

    fun readFilePrefix(localPath: String, maxBytes: Int): ByteArray? {
        val file = File(localPath)
        if (!file.exists() || !file.isFile) return null
        val available = file.length().coerceAtMost(maxBytes.toLong()).toInt()
        if (available <= 0) return null
        val buffer = ByteArray(available)
        RandomAccessFile(file, "r").use { raf ->
            var readTotal = 0
            while (readTotal < available) {
                val read = raf.read(buffer, readTotal, available - readTotal)
                if (read <= 0) break
                readTotal += read
            }
            return if (readTotal == available) buffer else buffer.copyOf(readTotal)
        }
    }

    private fun readUInt32BigEndian(b: ByteArray, offset: Int): Long {
        return ((b[offset].toLong() and 0xFFL) shl 24) or
            ((b[offset + 1].toLong() and 0xFFL) shl 16) or
            ((b[offset + 2].toLong() and 0xFFL) shl 8) or
            (b[offset + 3].toLong() and 0xFFL)
    }

    private fun readInt64BigEndian(b: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = (result shl 8) or (b[offset + i].toLong() and 0xFFL)
        }
        return result
    }

    private fun readAscii4(b: ByteArray, offset: Int): String {
        val chars = CharArray(4)
        for (i in 0 until 4) {
            chars[i] = (b[offset + i].toInt() and 0xFF).toChar()
        }
        return String(chars)
    }
}
