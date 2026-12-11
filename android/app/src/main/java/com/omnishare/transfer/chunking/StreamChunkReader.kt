package com.omnishare.transfer.chunking

import com.omnishare.transfer.integrity.IntegrityVerifier
import java.io.InputStream

object StreamChunkReader {

    const val DEFAULT_CHUNK_SIZE: Int = 256 * 1024 // 256 KB baseline per OSTP spec

    fun calculateTotalChunks(fileSize: Long, chunkSize: Int): Int {
        require(fileSize >= 0L) { "fileSize must be non-negative" }
        require(chunkSize > 0) { "chunkSize must be positive" }
        if (fileSize == 0L) return 0
        val count = (fileSize + chunkSize - 1L) / chunkSize
        require(count <= Int.MAX_VALUE) { "Chunk count exceeds 32-bit index limit" }
        return count.toInt()
    }

    /**
     * Streams chunks of exact [chunkSize] (except possibly the final chunk) from [input].
     * Ensures full reads across underlying buffered stream boundaries.
     * When [shouldInclude] returns false for an index, skips allocation and CRC-32 work.
     */
    inline fun readChunks(
        input: InputStream,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        shouldInclude: (chunkIndex: Int) -> Boolean = { true },
        onChunk: (chunkIndex: Int, data: ByteArray, crc32: Long) -> Unit
    ): Int {
        require(chunkSize > 0) { "chunkSize must be positive" }
        val buffer = ByteArray(chunkSize)
        var chunkIndex = 0

        while (true) {
            var filled = 0
            while (filled < chunkSize) {
                val n = input.read(buffer, filled, chunkSize - filled)
                if (n < 0) break
                filled += n
            }
            if (filled == 0) break

            if (shouldInclude(chunkIndex)) {
                val chunkBytes = if (filled == chunkSize) buffer.copyOf() else buffer.copyOf(filled)
                val crc = IntegrityVerifier.computeCrc32(chunkBytes)
                onChunk(chunkIndex, chunkBytes, crc)
            }
            chunkIndex++
        }

        return chunkIndex
    }
}
