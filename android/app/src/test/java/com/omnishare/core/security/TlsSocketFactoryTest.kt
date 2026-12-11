package com.omnishare.core.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class TlsSocketFactoryTest {

    @Test
    fun `generates valid self-signed EC P-256 ephemeral identities with deterministic symmetric SAS`() {
        val idA = EphemeralSessionIdentity.generate("DeviceA")
        val idB = EphemeralSessionIdentity.generate("DeviceB")

        assertNotEquals(idA.sha256FingerprintHex, idB.sha256FingerprintHex)
        assertEquals(64, idA.sha256FingerprintHex.length)
        idA.certificate.verify(idA.certificate.publicKey)
        idB.certificate.verify(idB.certificate.publicKey)

        val sasFromA = EphemeralSessionIdentity.computeShortAuthString(
            localFingerprintHex = idA.sha256FingerprintHex,
            peerFingerprintHex = idB.sha256FingerprintHex,
            initiatorNonce = 101L,
            responderNonce = 202L
        )
        val sasFromB = EphemeralSessionIdentity.computeShortAuthString(
            localFingerprintHex = idB.sha256FingerprintHex,
            peerFingerprintHex = idA.sha256FingerprintHex,
            initiatorNonce = 101L,
            responderNonce = 202L
        )
        assertEquals(sasFromA, sasFromB)
        assertTrue(sasFromA.matches(Regex("\\d{3}-\\d{3}")))

        idA.wipe()
        assertTrue(idA.isWiped)
        idB.wipe()
    }

    @Test(timeout = 10_000L)
    fun `establishes mutual TLS 1_3 session when peer certificate fingerprints match`() = runBlocking<Unit> {
        val serverId = EphemeralSessionIdentity.generate("Server")
        val clientId = EphemeralSessionIdentity.generate("Client")
        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())

        try {
            val acceptedDeferred = async(Dispatchers.IO) {
                val accepted = serverSocket.accept()
                TlsSocketFactory.upgradeServerSocket(
                    rawSocket = accepted,
                    localIdentity = serverId,
                    expectedPeerFingerprintHex = clientId.sha256FingerprintHex
                )
            }
            val clientUpgradeDeferred = async(Dispatchers.IO) {
                val rawClient = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort)
                TlsSocketFactory.upgradeClientSocket(
                    rawSocket = rawClient,
                    localIdentity = clientId,
                    expectedPeerFingerprintHex = serverId.sha256FingerprintHex
                )
            }

            val serverTls = acceptedDeferred.await()
            val clientTls = clientUpgradeDeferred.await()

            try {
                assertEquals("TLSv1.3", clientTls.tlsProtocol)
                assertEquals("TLSv1.3", serverTls.tlsProtocol)
                assertEquals(TrustMode.FINGERPRINT_PINNED, clientTls.trustMode)
                assertEquals(serverId.sha256FingerprintHex, clientTls.peerFingerprintHex)
                assertEquals(clientId.sha256FingerprintHex, serverTls.peerFingerprintHex)

                val out = clientTls.sslSocket.getOutputStream()
                val inp = serverTls.sslSocket.getInputStream()
                out.write(byteArrayOf(0x42, 0x7A))
                out.flush()
                assertEquals(0x42, inp.read())
                assertEquals(0x7A, inp.read())
            } finally {
                runCatching { clientTls.sslSocket.close() }
                runCatching { serverTls.sslSocket.close() }
            }
        } finally {
            serverId.wipe()
            clientId.wipe()
            serverSocket.close()
        }
    }

    @Test(timeout = 10_000L)
    fun `rejects MitM peer presenting wrong certificate fingerprint during TLS handshake`() = runBlocking<Unit> {
        val serverId = EphemeralSessionIdentity.generate("RealServer")
        val wrongPinnedId = EphemeralSessionIdentity.generate("FakePin")
        val clientId = EphemeralSessionIdentity.generate("Client")
        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())

        try {
            val serverJob = async(Dispatchers.IO) {
                runCatching {
                    val accepted = serverSocket.accept()
                    TlsSocketFactory.upgradeServerSocket(accepted, serverId)
                }
            }
            val rawClient = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort)
            var failed = false
            try {
                TlsSocketFactory.upgradeClientSocket(
                    rawSocket = rawClient,
                    localIdentity = clientId,
                    expectedPeerFingerprintHex = wrongPinnedId.sha256FingerprintHex
                )
            } catch (_: IOException) {
                failed = true
            }
            assertTrue("Expected TLS handshake to fail on mismatched fingerprint pin", failed)
            serverJob.await().getOrNull()?.sslSocket?.close()
        } finally {
            serverId.wipe()
            wrongPinnedId.wipe()
            clientId.wipe()
            serverSocket.close()
        }
    }
}
