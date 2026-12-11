package com.omnishare.core.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile

data class SelectedFileInfo(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String
)

data class SavedFileResult(
    val displayName: String,
    val locationDescription: String,
    val outputUri: Uri?
)

/**
 * Manages streaming temporary `.part` storage, disk space checks, and collision-safe
 * export to Downloads/OmniShare after SHA-256 verification succeeds.
 */
class TransferFileStorage(private val context: Context) {

    private val transfersDir: File
        get() = File(context.filesDir, "transfers").apply { mkdirs() }

    fun createTempPartFile(transferId: String): File {
        val safeId = transferId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(transfersDir, "$safeId.part").apply {
            if (exists()) delete()
        }
    }

    fun openOrCreateTempPartFile(transferId: String): File {
        val safeId = transferId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(transfersDir, "$safeId.part")
    }

    fun deleteTempPartFile(transferId: String) {
        val safeId = transferId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        File(transfersDir, "$safeId.part").delete()
    }

    fun tempStagingBytes(): Long =
        transfersDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun clearAllTempPartFiles(): Long {
        var cleared = 0L
        transfersDir.listFiles()?.forEach { file ->
            val len = file.length()
            if (file.delete()) cleared += len
        }
        return cleared
    }

    fun availableBytes(): Long {
        val stat = StatFs(transfersDir.absolutePath)
        return stat.availableBytes
    }

    fun hasEnoughSpace(requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        // Leave small margin for filesystem metadata
        return availableBytes() >= requiredBytes
    }

    fun writeChunkAt(partFile: File, offset: Long, data: ByteArray) {
        RandomAccessFile(partFile, "rw").use { raf ->
            raf.seek(offset)
            raf.write(data)
        }
    }

    fun readSelectedFileInfo(uri: Uri): SelectedFileInfo {
        val resolver = context.contentResolver
        var name = "omnishare_file"
        var size = -1L

        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }

        if (size < 0L) {
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length >= 0L) size = afd.length
            }
        }

        val mime = resolver.getType(uri) ?: "application/octet-stream"
        return SelectedFileInfo(
            uri = uri,
            displayName = name,
            sizeBytes = size.coerceAtLeast(0L),
            mimeType = mime
        )
    }

    /**
     * Publishes a verified temporary `.part` file into user-accessible storage without
     * overwriting any existing file, then deletes the temporary `.part` file.
     */
    fun promoteVerifiedFile(
        partFile: File,
        desiredName: String,
        mimeType: String
    ): SavedFileResult {
        val safeName = sanitizeFileName(desiredName)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/OmniShare")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }

            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Failed to create MediaStore Downloads entry for $safeName")

            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(partFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: throw IOException("Failed to open MediaStore output stream")

                val publishValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(itemUri, publishValues, null, null)
                partFile.delete()

                return SavedFileResult(
                    displayName = safeName,
                    locationDescription = "Downloads/OmniShare/$safeName",
                    outputUri = itemUri
                )
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw e
            }
        }

        // API 26–28 fallback: app-scoped external Downloads directory with collision-safe filename
        val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: transfersDir
        targetDir.mkdirs()
        val destFile = resolveUniqueFile(targetDir, safeName)
        FileInputStream(partFile).use { input ->
            destFile.outputStream().use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        partFile.delete()

        return SavedFileResult(
            displayName = destFile.name,
            locationDescription = destFile.absolutePath,
            outputUri = Uri.fromFile(destFile)
        )
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate

        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        return base.ifBlank { "omnishare_received_file" }
            .replace(Regex("[\\r\\n\\t\\u0000]"), "_")
    }
}
