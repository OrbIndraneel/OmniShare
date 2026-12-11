package com.omnishare.transfer.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

enum class CompressionMethod(val code: Byte) {
    NONE(0),
    GZIP(1),
    ZSTD(2);

    companion object {
        private val byCode = entries.associateBy { it.code }
        fun fromCode(code: Byte): CompressionMethod = byCode[code] ?: NONE
    }
}

data class SessionInitPayload(
    val protocolVersion: Int = OstpFrame.PROTOCOL_VERSION.toInt(),
    val deviceId: String,
    val deviceName: String,
    val preferredChunkSize: Int,
    val supportsGzip: Boolean,
    val nonce: Long,
    val sessionId: String = "",
    val pairingProofHex: String = ""
)

data class SessionAcceptPayload(
    val protocolVersion: Int = OstpFrame.PROTOCOL_VERSION.toInt(),
    val selectedChunkSize: Int,
    val supportsGzip: Boolean,
    val responderNonce: Long,
    val sessionId: String = "",
    val pairingProofHex: String = ""
)

data class FileMetadataPayload(
    val transferId: String,
    val senderId: String,
    val receiverId: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val chunkSize: Int,
    val totalChunks: Int,
    val compression: CompressionMethod,
    val sha256Hex: String
)

data class TransferStartPayload(
    val transferId: String,
    val startChunkIndex: Int = 0
)

data class DataChunkPayload(
    val transferId: String,
    val chunkIndex: Int,
    val crc32: Long,
    val uncompressedLength: Int,
    val data: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DataChunkPayload) return false
        return transferId == other.transferId &&
            chunkIndex == other.chunkIndex &&
            crc32 == other.crc32 &&
            uncompressedLength == other.uncompressedLength &&
            data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = transferId.hashCode()
        result = 31 * result + chunkIndex
        result = 31 * result + crc32.hashCode()
        result = 31 * result + uncompressedLength
        result = 31 * result + data.contentHashCode()
        return result
    }
}

data class ChunkAckPayload(
    val transferId: String,
    val lastAckedChunkIndex: Int,
    val totalChunksReceived: Int
)

data class TransferStatusPayload(
    val transferId: String,
    val bytesReceived: Long,
    val chunksReceived: Int
)

data class MissingChunkRequestPayload(
    val transferId: String,
    val missingIndices: List<Int>
)

data class TransferPausePayload(
    val transferId: String,
    val reason: String = "Paused by user"
)

data class TransferResumePayload(
    val transferId: String,
    val storedChunksCount: Int
)

data class TransferCompletePayload(
    val transferId: String,
    val totalChunksSent: Int
)

data class IntegrityResultPayload(
    val transferId: String,
    val verified: Boolean,
    val actualSize: Long,
    val actualSha256Hex: String,
    val message: String
)

data class TransferCancelPayload(
    val transferId: String,
    val reason: String
)

data class ErrorPayload(
    val code: Int,
    val message: String
)

object OstpPayloads {

    fun encodeSessionInit(p: SessionInitPayload): ByteArray = encode { out ->
        out.writeInt(p.protocolVersion)
        writeString(out, p.deviceId)
        writeString(out, p.deviceName)
        out.writeInt(p.preferredChunkSize)
        out.writeBoolean(p.supportsGzip)
        out.writeLong(p.nonce)
        writeString(out, p.sessionId)
        writeString(out, p.pairingProofHex)
    }

    fun decodeSessionInit(bytes: ByteArray): SessionInitPayload = decode(bytes) { input ->
        SessionInitPayload(
            protocolVersion = input.readInt(),
            deviceId = readString(input),
            deviceName = readString(input),
            preferredChunkSize = input.readInt(),
            supportsGzip = input.readBoolean(),
            nonce = input.readLong(),
            sessionId = readString(input),
            pairingProofHex = readString(input)
        )
    }

    fun encodeSessionAccept(p: SessionAcceptPayload): ByteArray = encode { out ->
        out.writeInt(p.protocolVersion)
        out.writeInt(p.selectedChunkSize)
        out.writeBoolean(p.supportsGzip)
        out.writeLong(p.responderNonce)
        writeString(out, p.sessionId)
        writeString(out, p.pairingProofHex)
    }

    fun decodeSessionAccept(bytes: ByteArray): SessionAcceptPayload = decode(bytes) { input ->
        SessionAcceptPayload(
            protocolVersion = input.readInt(),
            selectedChunkSize = input.readInt(),
            supportsGzip = input.readBoolean(),
            responderNonce = input.readLong(),
            sessionId = readString(input),
            pairingProofHex = readString(input)
        )
    }

    fun encodeFileMetadata(p: FileMetadataPayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        writeString(out, p.senderId)
        writeString(out, p.receiverId)
        writeString(out, p.fileName)
        out.writeLong(p.fileSize)
        writeString(out, p.mimeType)
        out.writeInt(p.chunkSize)
        out.writeInt(p.totalChunks)
        out.writeByte(p.compression.code.toInt())
        writeString(out, p.sha256Hex)
    }

    fun decodeFileMetadata(bytes: ByteArray): FileMetadataPayload = decode(bytes) { input ->
        FileMetadataPayload(
            transferId = readString(input),
            senderId = readString(input),
            receiverId = readString(input),
            fileName = readString(input),
            fileSize = input.readLong(),
            mimeType = readString(input),
            chunkSize = input.readInt(),
            totalChunks = input.readInt(),
            compression = CompressionMethod.fromCode(input.readByte()),
            sha256Hex = readString(input)
        )
    }

    fun encodeTransferStart(p: TransferStartPayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        out.writeInt(p.startChunkIndex)
    }

    fun decodeTransferStart(bytes: ByteArray): TransferStartPayload = decode(bytes) { input ->
        TransferStartPayload(
            transferId = readString(input),
            startChunkIndex = input.readInt()
        )
    }

    fun encodeDataChunk(p: DataChunkPayload): ByteArray =
        encodeDataChunkSlice(
            transferId = p.transferId,
            chunkIndex = p.chunkIndex,
            crc32 = p.crc32,
            uncompressedLength = p.uncompressedLength,
            data = p.data,
            offset = 0,
            length = p.data.size
        )

    /**
     * Pre-sizes [ByteArrayOutputStream] cleanly to avoid repeated internal array doublings.
     */
    fun encodeDataChunkSlice(
        transferId: String,
        chunkIndex: Int,
        crc32: Long,
        uncompressedLength: Int,
        data: ByteArray,
        offset: Int = 0,
        length: Int = data.size
    ): ByteArray {
        val idBytes = transferId.toByteArray(StandardCharsets.UTF_8)
        val baos = ByteArrayOutputStream(20 + idBytes.size + length)
        DataOutputStream(baos).use { out ->
            out.writeInt(idBytes.size)
            out.write(idBytes)
            out.writeInt(chunkIndex)
            out.writeInt(crc32.toInt())
            out.writeInt(uncompressedLength)
            out.writeInt(length)
            out.write(data, offset, length)
        }
        return baos.toByteArray()
    }

    fun decodeDataChunk(bytes: ByteArray): DataChunkPayload = decode(bytes) { input ->
        val transferId = readString(input)
        val chunkIndex = input.readInt()
        val crc32 = input.readInt().toUInt().toLong()
        val uncompressedLength = input.readInt()
        val dataLen = input.readInt()
        require(dataLen >= 0 && dataLen <= OstpFrame.MAX_PAYLOAD_BYTES) {
            "Invalid chunk data length: $dataLen"
        }
        val data = ByteArray(dataLen)
        input.readFully(data)
        DataChunkPayload(
            transferId = transferId,
            chunkIndex = chunkIndex,
            crc32 = crc32,
            uncompressedLength = uncompressedLength,
            data = data
        )
    }

    fun encodeChunkAck(p: ChunkAckPayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        out.writeInt(p.lastAckedChunkIndex)
        out.writeInt(p.totalChunksReceived)
    }

    fun decodeChunkAck(bytes: ByteArray): ChunkAckPayload = decode(bytes) { input ->
        ChunkAckPayload(
            transferId = readString(input),
            lastAckedChunkIndex = input.readInt(),
            totalChunksReceived = input.readInt()
        )
    }

    fun encodeTransferStatus(p: TransferStatusPayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        out.writeLong(p.bytesReceived)
        out.writeInt(p.chunksReceived)
    }

    fun decodeTransferStatus(bytes: ByteArray): TransferStatusPayload = decode(bytes) { input ->
        TransferStatusPayload(
            transferId = readString(input),
            bytesReceived = input.readLong(),
            chunksReceived = input.readInt()
        )
    }

    fun encodeMissingChunkRequest(p: MissingChunkRequestPayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        out.writeInt(p.missingIndices.size)
        p.missingIndices.forEach { out.writeInt(it) }
    }

    fun decodeMissingChunkRequest(bytes: ByteArray): MissingChunkRequestPayload = decode(bytes) { input ->
        val transferId = readString(input)
        val count = input.readInt()
        require(count in 0..500_000) { "Invalid missing chunk count: $count" }
        val indices = List(count) { input.readInt() }
        MissingChunkRequestPayload(transferId, indices)
    }

    fun encodeTransferPause(p: TransferPausePayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        writeString(out, p.reason)
    }

    fun decodeTransferPause(bytes: ByteArray): TransferPausePayload = decode(bytes) { input ->
        TransferPausePayload(
            transferId = readString(input),
            reason = readString(input)
        )
    }

    fun encodeTransferResume(p: TransferResumePayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        out.writeInt(p.storedChunksCount)
    }

    fun decodeTransferResume(bytes: ByteArray): TransferResumePayload = decode(bytes) { input ->
        TransferResumePayload(
            transferId = readString(input),
            storedChunksCount = input.readInt()
        )
    }

    fun encodeTransferComplete(p: TransferCompletePayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        out.writeInt(p.totalChunksSent)
    }

    fun decodeTransferComplete(bytes: ByteArray): TransferCompletePayload = decode(bytes) { input ->
        TransferCompletePayload(
            transferId = readString(input),
            totalChunksSent = input.readInt()
        )
    }

    fun encodeIntegrityResult(p: IntegrityResultPayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        out.writeBoolean(p.verified)
        out.writeLong(p.actualSize)
        writeString(out, p.actualSha256Hex)
        writeString(out, p.message)
    }

    fun decodeIntegrityResult(bytes: ByteArray): IntegrityResultPayload = decode(bytes) { input ->
        IntegrityResultPayload(
            transferId = readString(input),
            verified = input.readBoolean(),
            actualSize = input.readLong(),
            actualSha256Hex = readString(input),
            message = readString(input)
        )
    }

    fun encodeTransferCancel(p: TransferCancelPayload): ByteArray = encode { out ->
        writeString(out, p.transferId)
        writeString(out, p.reason)
    }

    fun decodeTransferCancel(bytes: ByteArray): TransferCancelPayload = decode(bytes) { input ->
        TransferCancelPayload(
            transferId = readString(input),
            reason = readString(input)
        )
    }

    fun encodeError(p: ErrorPayload): ByteArray = encode { out ->
        out.writeInt(p.code)
        writeString(out, p.message)
    }

    fun decodeError(bytes: ByteArray): ErrorPayload = decode(bytes) { input ->
        ErrorPayload(
            code = input.readInt(),
            message = readString(input)
        )
    }

    private inline fun encode(block: (DataOutputStream) -> Unit): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { block(it) }
        return baos.toByteArray()
    }

    private inline fun <T> decode(bytes: ByteArray, block: (DataInputStream) -> T): T {
        return DataInputStream(ByteArrayInputStream(bytes)).use { block(it) }
    }

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readString(input: DataInputStream): String {
        val len = input.readInt()
        require(len in 0..65_536) { "Invalid UTF-8 field length: $len" }
        val bytes = ByteArray(len)
        if (len > 0) input.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }
}
