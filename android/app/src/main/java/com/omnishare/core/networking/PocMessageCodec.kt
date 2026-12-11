package com.omnishare.core.networking

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Length-prefixed binary framing for Phase 2 PoC test-message exchange over TCP.
 * Ensures message boundaries are preserved regardless of TCP segmentation.
 *
 * Wire format:
 *   [4B magic = 0x4F504F43 ("OPOC")] [4B payloadLength] [N bytes UTF-8 text]
 */
object PocMessageCodec {
    const val MAGIC: Int = 0x4F504F43
    const val MAX_MESSAGE_BYTES: Int = 64 * 1024

    fun writeMessage(output: DataOutputStream, message: String) {
        val bytes = message.toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= MAX_MESSAGE_BYTES) {
            "Message exceeds max PoC frame size (${bytes.size} > $MAX_MESSAGE_BYTES)"
        }
        output.writeInt(MAGIC)
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    /**
     * Reads one framed message, blocking until complete or EOF.
     * Returns null cleanly on clean stream EOF before a frame header starts.
     */
    fun readMessage(input: DataInputStream): String? {
        val magic = try {
            input.readInt()
        } catch (_: EOFException) {
            return null
        }

        if (magic != MAGIC) {
            throw IOException(
                "Invalid PoC frame magic: 0x${magic.toUInt().toString(16)}"
            )
        }

        val length = input.readInt()
        if (length < 0 || length > MAX_MESSAGE_BYTES) {
            throw IOException("Invalid PoC frame length: $length")
        }

        val buffer = ByteArray(length)
        input.readFully(buffer)
        return String(buffer, StandardCharsets.UTF_8)
    }
}
