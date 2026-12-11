package com.omnishare.transfer.chunking

import com.omnishare.transfer.integrity.IntegrityVerifier
import java.io.InputStream
import java.util.zip.CRC32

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
     * Streams chunks using a single reusable buffer and reusable CRC32 instance without
     * copying per-chunk arrays unless needed by the caller.
     */
    inline fun readChunkSlices(
        input: InputStream,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        shouldInclude: (chunkIndex: Int) -> Boolean = { true },
        onSlice: (chunkIndex: Int, buffer: ByteArray, length: Int, crc32: Long) -> Unit
    ): Int {
        require(chunkSize > 0) { "chunkSize must be positive" }
        val buffer = ByteArray(chunkSize)
        val crc = CRC32()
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
                val checksum = IntegrityVerifier.computeCrc32Reusable(crc, buffer, 0, filled)
                onSlice(chunkIndex, buffer, filled, checksum)
            }
            chunkIndex++
        }

        return chunkIndex
    }

    /**
     * Convenience wrapper emitting owned per-chunk [ByteArray] copies for tests and consumers
     * retaining chunk buffers asynchronously.
     */
    inline fun readChunks(
        input: InputStream,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        shouldInclude: (chunkIndex: Int) -> Boolean = { true },
        onChunk: (chunkIndex: Int, data: ByteArray, crc32: Long) -> Unit
    ): Int = readChunkSlices(input, chunkSize, shouldInclude) { index, buffer, length, crc ->
        onChunk(index, buffer.copyOf(length), crc)
    }
}
