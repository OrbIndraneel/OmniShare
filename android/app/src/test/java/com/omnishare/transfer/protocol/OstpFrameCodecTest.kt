package com.omnishare.transfer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

class OstpFrameCodecTest {

    @Test
    fun `round-trips all 14 OSTP frame types over byte stream`() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        val frames = OstpFrameType.entries.mapIndexed { idx, type ->
            OstpFrame(
                type = type,
                flags = (idx and 0x0F).toByte(),
                sequenceNumber = (idx + 1).toLong(),
                payload = "payload-$idx".toByteArray()
            )
        }
        frames.forEach { OstpFrameCodec.writeFrame(out, it) }
        out.flush()

        val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        frames.forEach { expected ->
            val decoded = OstpFrameCodec.readFrame(input)
            assertEquals(expected, decoded)
        }
        assertNull(OstpFrameCodec.readFrame(input))
    }

    @Test(expected = IOException::class)
    fun `rejects invalid OSTP magic`() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeInt(0xDEADBEEF.toInt())
        out.writeShort(1)
        out.writeByte(1)
        out.writeByte(0)
        out.writeLong(1L)
        out.writeInt(0)

        OstpFrameCodec.readFrame(DataInputStream(ByteArrayInputStream(baos.toByteArray())))
    }

    @Test(expected = IOException::class)
    fun `rejects oversized payload length`() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeInt(OstpFrame.MAGIC)
        out.writeShort(OstpFrame.PROTOCOL_VERSION.toInt())
        out.writeByte(OstpFrameType.DATA_CHUNK.code.toInt())
        out.writeByte(0)
        out.writeLong(1L)
        out.writeInt(OstpFrame.MAX_PAYLOAD_BYTES + 1)

        OstpFrameCodec.readFrame(DataInputStream(ByteArrayInputStream(baos.toByteArray())))
    }

    @Test
    fun `encodes and decodes typed OSTP payloads accurately`() {
        val init = SessionInitPayload(1, "dev1", "Pixel", 262144, true, 999L)
        assertEquals(init, OstpPayloads.decodeSessionInit(OstpPayloads.encodeSessionInit(init)))

        val accept = SessionAcceptPayload(1, 262144, true, 1234L)
        assertEquals(accept, OstpPayloads.decodeSessionAccept(OstpPayloads.encodeSessionAccept(accept)))

        val meta = FileMetadataPayload(
            transferId = "tx-1",
            senderId = "s1",
            receiverId = "r1",
            fileName = "archive.bin",
            fileSize = 10_000_000_000L,
            mimeType = "application/octet-stream",
            chunkSize = 262144,
            totalChunks = 38147,
            compression = CompressionMethod.GZIP,
            sha256Hex = "a".repeat(64)
        )
        assertEquals(meta, OstpPayloads.decodeFileMetadata(OstpPayloads.encodeFileMetadata(meta)))

        val chunk = DataChunkPayload("tx-1", 7, 0xABCDEF01L, 5, byteArrayOf(1, 2, 3, 4, 5))
        val decodedChunk = OstpPayloads.decodeDataChunk(OstpPayloads.encodeDataChunk(chunk))
        assertEquals(chunk.transferId, decodedChunk.transferId)
        assertEquals(chunk.chunkIndex, decodedChunk.chunkIndex)
        assertEquals(chunk.crc32, decodedChunk.crc32)
        assertArrayEquals(chunk.data, decodedChunk.data)

        val missing = MissingChunkRequestPayload("tx-1", listOf(2, 9, 41))
        assertEquals(missing, OstpPayloads.decodeMissingChunkRequest(OstpPayloads.encodeMissingChunkRequest(missing)))

        val integrity = IntegrityResultPayload("tx-1", true, 5L, "b".repeat(64), "ok")
        assertEquals(integrity, OstpPayloads.decodeIntegrityResult(OstpPayloads.encodeIntegrityResult(integrity)))
    }
}
