package com.omnishare.transfer.compression

import com.omnishare.transfer.protocol.CompressionMethod
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Adaptive, zero-waste compression selector and per-chunk Gzip codec.
 * Skips CPU work on already-compressed media, archives, APKs, and PDFs.
 */
object AdaptiveCompressionEngine {

    private val ALREADY_COMPRESSED_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "heic", "heif", "gif",
        "mp4", "m4v", "mkv", "mov", "avi", "webm", "3gp",
        "mp3", "aac", "ogg", "opus", "flac", "m4a", "wma",
        "zip", "gz", "gzip", "bz2", "xz", "7z", "rar", "tar.gz", "tgz", "zst",
        "apk", "aab", "jar", "pdf", "docx", "xlsx", "pptx"
    )

    private val ALREADY_COMPRESSED_MIME_PREFIXES = listOf(
        "image/", "video/", "audio/"
    )

    private val ALREADY_COMPRESSED_MIMES = setOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/gzip",
        "application/x-gzip",
        "application/x-7z-compressed",
        "application/x-rar-compressed",
        "application/pdf",
        "application/vnd.android.package-archive",
        "application/zstd"
    )

    fun selectCompressionMethod(
        fileName: String,
        mimeType: String,
        adaptiveCompressionEnabled: Boolean,
        fileSize: Long
    ): CompressionMethod {
        if (!adaptiveCompressionEnabled || fileSize < 1024L) {
            return CompressionMethod.NONE
        }

        val lowerMime = mimeType.trim().lowercase(Locale.US)
        if (ALREADY_COMPRESSED_MIME_PREFIXES.any { lowerMime.startsWith(it) } ||
            lowerMime in ALREADY_COMPRESSED_MIMES
        ) {
            return CompressionMethod.NONE
        }

        val ext = fileName.substringAfterLast('.', "").trim().lowercase(Locale.US)
        if (ext in ALREADY_COMPRESSED_EXTENSIONS) {
            return CompressionMethod.NONE
        }

        return CompressionMethod.GZIP
    }

    /**
     * Compresses [rawLength] bytes from [rawBuffer] with Gzip.
     * If Gzip does not shrink the chunk by at least 16 bytes, returns the uncompressed slice
     * so incompressible chunks never expand payload size.
     */
    fun compressChunkIfSmaller(
        rawBuffer: ByteArray,
        rawLength: Int,
        method: CompressionMethod
    ): ByteArray {
        if (method != CompressionMethod.GZIP || rawLength < 64) {
            return if (rawLength == rawBuffer.size) rawBuffer else rawBuffer.copyOf(rawLength)
        }

        val baos = ByteArrayOutputStream(rawLength / 2 + 32)
        GZIPOutputStream(baos).use { gzip ->
            gzip.write(rawBuffer, 0, rawLength)
        }
        val compressed = baos.toByteArray()
        return if (compressed.size <= rawLength - 16) {
            compressed
        } else {
            if (rawLength == rawBuffer.size) rawBuffer else rawBuffer.copyOf(rawLength)
        }
    }

    fun decompressChunkIfNeeded(
        payloadBytes: ByteArray,
        expectedUncompressedLength: Int,
        method: CompressionMethod
    ): ByteArray {
        if (method != CompressionMethod.GZIP || payloadBytes.size == expectedUncompressedLength) {
            require(payloadBytes.size == expectedUncompressedLength) {
                "Unexpected uncompressed chunk length: ${payloadBytes.size} != $expectedUncompressedLength"
            }
            return payloadBytes
        }

        val out = ByteArray(expectedUncompressedLength)
        var offset = 0
        GZIPInputStream(ByteArrayInputStream(payloadBytes)).use { gzip ->
            while (offset < expectedUncompressedLength) {
                val read = gzip.read(out, offset, expectedUncompressedLength - offset)
                if (read < 0) break
                offset += read
            }
            if (gzip.read() != -1) {
                throw IllegalArgumentException("Compressed chunk expands past declared uncompressedLength=$expectedUncompressedLength")
            }
        }
        require(offset == expectedUncompressedLength) {
            "Decompressed length mismatch: $offset != $expectedUncompressedLength"
        }
        return out
    }
}
