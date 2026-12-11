package com.omnishare.transfer.integrity

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.CRC32

object IntegrityVerifier {

    private const val STREAM_BUFFER_BYTES = 64 * 1024

    fun computeCrc32(data: ByteArray, offset: Int = 0, length: Int = data.size): Long {
        val crc = CRC32()
        crc.update(data, offset, length)
        return crc.value
    }

    fun computeCrc32Reusable(
        crc: CRC32,
        data: ByteArray,
        offset: Int = 0,
        length: Int = data.size
    ): Long {
        crc.reset()
        crc.update(data, offset, length)
        return crc.value
    }

    /**
     * Streams [input] in 64 KB blocks to compute total byte length and SHA-256 hex digest
     * without loading large files into RAM.
     */
    fun computeSha256(input: InputStream): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var totalBytes = 0L

        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
            totalBytes += read
        }

        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return totalBytes to hex
    }

    fun computeSha256(file: File): Pair<Long, String> {
        return FileInputStream(file).use { computeSha256(it) }
    }
}
