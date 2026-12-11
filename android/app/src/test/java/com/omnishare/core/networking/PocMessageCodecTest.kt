package com.omnishare.core.networking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

class PocMessageCodecTest {

    @Test
    fun `writes and reads multiple length-prefixed UTF-8 messages cleanly`() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        PocMessageCodec.writeMessage(out, "PING #1")
        PocMessageCodec.writeMessage(out, "Hello Wi-Fi Direct ✓")

        val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        assertEquals("PING #1", PocMessageCodec.readMessage(input))
        assertEquals("Hello Wi-Fi Direct ✓", PocMessageCodec.readMessage(input))
        assertNull(PocMessageCodec.readMessage(input))
    }

    @Test(expected = IOException::class)
    fun `rejects invalid frame magic`() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeInt(0x12345678)
        out.writeInt(4)
        out.writeInt(0)

        val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        PocMessageCodec.readMessage(input)
    }

    @Test(expected = IOException::class)
    fun `rejects oversized frame length`() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeInt(PocMessageCodec.MAGIC)
        out.writeInt(PocMessageCodec.MAX_MESSAGE_BYTES + 1)

        val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        PocMessageCodec.readMessage(input)
    }
}
