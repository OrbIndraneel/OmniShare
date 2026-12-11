package com.omnishare.transfer.protocol

enum class OstpFrameType(val code: Byte) {
    SESSION_INIT(0x01),
    SESSION_ACCEPT(0x02),
    FILE_METADATA(0x03),
    TRANSFER_START(0x04),
    DATA_CHUNK(0x05),
    CHUNK_ACK(0x06),
    TRANSFER_STATUS(0x07),
    MISSING_CHUNK_REQUEST(0x08),
    TRANSFER_PAUSE(0x09),
    TRANSFER_RESUME(0x0A),
    TRANSFER_COMPLETE(0x0B),
    INTEGRITY_RESULT(0x0C),
    TRANSFER_CANCEL(0x0D),
    ERROR(0x0E);

    companion object {
        private val byCode = entries.associateBy { it.code }
        fun fromCode(code: Byte): OstpFrameType? = byCode[code]
    }
}

data class OstpFrame(
    val version: Short = PROTOCOL_VERSION,
    val type: OstpFrameType,
    val flags: Byte = 0,
    val sequenceNumber: Long,
    val payload: ByteArray
) {
    companion object {
        const val MAGIC: Int = 0x4F535450 // "OSTP"
        const val PROTOCOL_VERSION: Short = 1
        const val HEADER_BYTES: Int = 20
        const val MAX_PAYLOAD_BYTES: Int = 2 * 1024 * 1024 // 2 MB frame safety cap
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OstpFrame) return false
        return version == other.version &&
            type == other.type &&
            flags == other.flags &&
            sequenceNumber == other.sequenceNumber &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = version.toInt()
        result = 31 * result + type.hashCode()
        result = 31 * result + flags.toInt()
        result = 31 * result + sequenceNumber.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}
