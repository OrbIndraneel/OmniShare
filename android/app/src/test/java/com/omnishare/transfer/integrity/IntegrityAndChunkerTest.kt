package com.omnishare.transfer.integrity

import com.omnishare.transfer.chunking.StreamChunkReader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class IntegrityAndChunkerTest {

    @Test
    fun `computeSha256 matches known NIST vectors`() {
        val (emptyLen, emptyHash) = IntegrityVerifier.computeSha256(ByteArrayInputStream(ByteArray(0)))
        assertEquals(0L, emptyLen)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", emptyHash)

        val (abcLen, abcHash) = IntegrityVerifier.computeSha256(ByteArrayInputStream("abc".toByteArray()))
        assertEquals(3L, abcLen)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", abcHash)
    }

    @Test
    fun `StreamChunkReader splits unaligned stream and verifies per-chunk CRC-32`() {
        val totalSize = (256 * 1024) * 2 + 1337
        val source = ByteArray(totalSize) { (it * 31 % 251).toByte() }

        assertEquals(3, StreamChunkReader.calculateTotalChunks(totalSize.toLong(), 256 * 1024))
        assertEquals(0, StreamChunkReader.calculateTotalChunks(0L, 256 * 1024))

        val reassembled = ByteArrayOutputStream()
        val seenIndices = mutableListOf<Int>()

        val chunkCount = StreamChunkReader.readChunks(
            input = ByteArrayInputStream(source),
            chunkSize = 256 * 1024
        ) { idx, data, crc32 ->
            seenIndices.add(idx)
            assertEquals(IntegrityVerifier.computeCrc32(data), crc32)
            reassembled.write(data)
        }

        assertEquals(3, chunkCount)
        assertEquals(listOf(0, 1, 2), seenIndices)
        assertArrayEquals(source, reassembled.toByteArray())
    }
}
