package com.omnishare.transfer.protocol

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

/**
 * Length-prefixed binary encoder/decoder for OSTP frames over TCP/TLS byte streams.
 *
 * Wire format (20-byte big-endian header + N-byte payload):
 *   0..3   (4B): magic = 0x4F535450 ("OSTP")
 *   4..5   (2B): version
 *   6      (1B): frameType (0x01..0x0E)
 *   7      (1B): flags
 *   8..15  (8B): sequenceNumber
 *   16..19 (4B): payloadLength
 *   20..   (NB): payload
 */
object OstpFrameCodec {

    fun writeFrame(output: DataOutputStream, frame: OstpFrame) {
        require(frame.payload.size <= OstpFrame.MAX_PAYLOAD_BYTES) {
            "Payload too large: ${frame.payload.size} bytes (max ${OstpFrame.MAX_PAYLOAD_BYTES})"
        }
        output.writeInt(OstpFrame.MAGIC)
        output.writeShort(frame.version.toInt())
        output.writeByte(frame.type.code.toInt())
        output.writeByte(frame.flags.toInt())
        output.writeLong(frame.sequenceNumber)
        output.writeInt(frame.payload.size)
        if (frame.payload.isNotEmpty()) {
            output.write(frame.payload)
        }
    }

    /**
     * Reads one complete OSTP frame from [input].
     * Returns null on clean EOF before a frame header begins.
     */
    fun readFrame(input: DataInputStream): OstpFrame? {
        val magic = try {
            input.readInt()
        } catch (_: EOFException) {
            return null
        }

        if (magic != OstpFrame.MAGIC) {
            throw IOException("Invalid OSTP magic: 0x${magic.toUInt().toString(16)}")
        }

        val version = input.readShort()
        if (version != OstpFrame.PROTOCOL_VERSION) {
            throw IOException("Unsupported OSTP version: $version")
        }

        val typeByte = input.readByte()
        val type = OstpFrameType.fromCode(typeByte)
            ?: throw IOException("Unknown OSTP frame type: 0x${typeByte.toUByte().toString(16)}")

        val flags = input.readByte()
        val sequenceNumber = input.readLong()
        val payloadLength = input.readInt()

        if (payloadLength < 0 || payloadLength > OstpFrame.MAX_PAYLOAD_BYTES) {
            throw IOException("Invalid OSTP payload length: $payloadLength")
        }

        val payload = ByteArray(payloadLength)
        if (payloadLength > 0) {
            input.readFully(payload)
        }

        return OstpFrame(
            version = version,
            type = type,
            flags = flags,
            sequenceNumber = sequenceNumber,
            payload = payload
        )
    }
}
