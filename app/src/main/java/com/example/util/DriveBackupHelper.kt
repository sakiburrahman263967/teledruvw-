package com.example.util

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure Kotlin helpers for incremental folder backup, chunk planning,
 * conflict-safe naming, and SHA-256 verification.
 * Mirrors the logic in teledruvw-drive (Rust) so manifests stay consistent.
 */
object DriveBackupHelper {

    const val DEFAULT_CACHE_LIMIT_GB: Int = 2
    const val MIN_VERSIONS_TO_KEEP: Int = 5
    const val TELEGRAM_SAFE_CHUNK_BYTES: Long = 1_900L * 1024L * 1024L // ~1.9 GiB

    data class ChunkPlanItem(
        val index: Int,
        val offsetBytes: Long,
        val lengthBytes: Long,
        val totalChunks: Int
    )

    data class BackupVersionRecord(
        val version: Int,
        val relativePath: String,
        val sizeBytes: Long,
        val sha256Hex: String,
        val uploadedAtEpochSec: Long
    )

    data class BackupPrefsSnapshot(
        val folderTreeUri: String? = null,
        val schedule: String = "daily",
        val cacheLimitGb: Int = DEFAULT_CACHE_LIMIT_GB,
        val linuxAutostartEnabled: Boolean = false,
        val lastBackupEpochSec: Long = 0L,
        val lastBackupResult: String = "No backup run yet"
    )

    fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256File(file: File): String = file.inputStream().use { sha256(it) }

    fun buildChunkPlan(
        fileSizeBytes: Long,
        maxChunkBytes: Long = TELEGRAM_SAFE_CHUNK_BYTES
    ): List<ChunkPlanItem> {
        require(maxChunkBytes > 0L) { "maxChunkBytes must be > 0" }
        if (fileSizeBytes <= 0L) return emptyList()
        val totalChunks = ((fileSizeBytes + maxChunkBytes - 1L) / maxChunkBytes).toInt()
        val plan = ArrayList<ChunkPlanItem>(totalChunks)
        var offset = 0L
        for (i in 0 until totalChunks) {
            val remaining = fileSizeBytes - offset
            val length = minOf(maxChunkBytes, remaining)
            plan.add(
                ChunkPlanItem(
                    index = i,
                    offsetBytes = offset,
                    lengthBytes = length,
                    totalChunks = totalChunks
                )
            )
            offset += length
        }
        return plan
    }

    /**
     * Never silently overwrite on conflict: append timestamp suffix before extension.
     */
    fun conflictCopyName(fileName: String, timestampMillis: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(timestampMillis))
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) {
            val stem = fileName.substring(0, dot)
            val ext = fileName.substring(dot)
            "$stem.conflict-$stamp$ext"
        } else {
            "$fileName.conflict-$stamp"
        }
    }

    /**
     * Keep at least [MIN_VERSIONS_TO_KEEP] most recent versions per file.
     */
    fun pruneVersions(
        versions: List<BackupVersionRecord>,
        keepCount: Int = MIN_VERSIONS_TO_KEEP
    ): List<BackupVersionRecord> {
        val enforcedKeep = maxOf(keepCount, MIN_VERSIONS_TO_KEEP)
        return versions.sortedByDescending { it.version }.take(enforcedKeep)
    }

    fun encodeManifestJson(recordsByPath: Map<String, List<BackupVersionRecord>>): String {
        val root = JSONObject()
        recordsByPath.forEach { (path, list) ->
            val arr = JSONArray()
            pruneVersions(list).forEach { rec ->
                arr.put(
                    JSONObject().apply {
                        put("version", rec.version)
                        put("relativePath", rec.relativePath)
                        put("sizeBytes", rec.sizeBytes)
                        put("sha256Hex", rec.sha256Hex)
                        put("uploadedAtEpochSec", rec.uploadedAtEpochSec)
                    }
                )
            }
            root.put(path, arr)
        }
        return root.toString()
    }

    fun decodeManifestJson(json: String): Map<String, List<BackupVersionRecord>> {
        if (json.isBlank()) return emptyMap()
        return try {
            val root = JSONObject(json)
            val out = LinkedHashMap<String, List<BackupVersionRecord>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val path = keys.next()
                val arr = root.optJSONArray(path) ?: continue
                val parsed = ArrayList<BackupVersionRecord>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parsed.add(
                        BackupVersionRecord(
                            version = obj.optInt("version", 1),
                            relativePath = obj.optString("relativePath", path),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            sha256Hex = obj.optString("sha256Hex", ""),
                            uploadedAtEpochSec = obj.optLong("uploadedAtEpochSec", 0L)
                        )
                    )
                }
                out[path] = pruneVersions(parsed)
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
