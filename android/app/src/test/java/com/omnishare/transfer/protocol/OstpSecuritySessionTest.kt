package com.omnishare.transfer.protocol

import com.omnishare.core.common.TransferState
import com.omnishare.core.security.EphemeralSessionIdentity
import com.omnishare.core.security.TlsSocketFactory
import com.omnishare.core.security.TrustMode
import com.omnishare.transfer.integrity.IntegrityVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class OstpSecuritySessionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test(timeout = 15_000L)
    fun `transfers file over mutual TLS 1_3 with verified pairing token and symmetric SAS`() = runBlocking {
        val txId = EphemeralSessionIdentity.generate("Sender")
        val rxId = EphemeralSessionIdentity.generate("Receiver")
        val sharedSecret = rxId.pairingToken
        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())

        val senderSession = OstpConnectionSession(Dispatchers.IO)
        val receiverSession = OstpConnectionSession(Dispatchers.IO)
        val published = mutableMapOf<String, File>()

        val callbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String {
                val dest = tempFolder.newFile("tls_$fileName")
                partFile.copyTo(dest, overwrite = true)
                partFile.delete()
                published[fileName] = dest
                return dest.absolutePath
            }
        }

        try {
            val rxJob = async(Dispatchers.IO) {
                val accepted = serverSocket.accept()
                val tls = TlsSocketFactory.upgradeServerSocket(accepted, rxId, txId.sha256FingerprintHex)
                receiverSession.startSession(
                    scope = this@runBlocking,
                    connectedSocket = tls.sslSocket,
                    isSessionInitiator = false,
                    localDeviceId = "rx",
                    localDeviceName = "Receiver",
                    callbacks = callbacks,
                    localIdentity = rxId,
                    trustMode = tls.trustMode,
                    sharedPairingSecret = sharedSecret,
                    autoApproveIncoming = { true }
                )
            }
            val txJob = async(Dispatchers.IO) {
                val clientSock = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort)
                val tls = TlsSocketFactory.upgradeClientSocket(clientSock, txId, rxId.sha256FingerprintHex)
                senderSession.startSession(
                    scope = this@runBlocking,
                    connectedSocket = tls.sslSocket,
                    isSessionInitiator = true,
                    localDeviceId = "tx",
                    localDeviceName = "Sender",
                    callbacks = callbacks,
                    localIdentity = txId,
                    trustMode = tls.trustMode,
                    sharedPairingSecret = sharedSecret
                )
            }

            assertTrue(rxJob.await().isSuccess)
            assertTrue(txJob.await().isSuccess)

            val txSec = senderSession.securityInfo.value
            val rxSec = receiverSession.securityInfo.value
            assertNotNull(txSec)
            assertNotNull(rxSec)
            assertEquals("TLSv1.3", txSec!!.tlsProtocol)
            assertEquals("TLSv1.3", rxSec!!.tlsProtocol)
            assertEquals(TrustMode.FINGERPRINT_PINNED, txSec.trustMode)
            assertTrue(txSec.pairingTokenVerified)
            assertTrue(rxSec.pairingTokenVerified)
            assertEquals(txSec.shortAuthString, rxSec.shortAuthString)

            val payload = ByteArray(512 * 1024 + 999) { (it * 31 % 251).toByte() }
            val result = senderSession.sendFile(
                fileName = "secret_payload.bin",
                mimeType = "application/octet-stream",
                senderId = "tx",
                receiverId = "rx",
                openHashStream = { ByteArrayInputStream(payload) },
                openDataStream = { ByteArrayInputStream(payload) }
            )
            assertTrue(result.isSuccess)
            withTimeout(3_000) {
                receiverSession.transferState.first { it == TransferState.COMPLETED }
            }
            assertArrayEquals(payload, published["secret_payload.bin"]!!.readBytes())
            val (_, expectedSha) = IntegrityVerifier.computeSha256(ByteArrayInputStream(payload))
            assertEquals(expectedSha, result.getOrThrow().actualSha256Hex)
        } finally {
            senderSession.close()
            receiverSession.close()
            txId.wipe()
            rxId.wipe()
            serverSocket.close()
        }
    }

    @Test(timeout = 10_000L)
    fun `rejects replayed OSTP frame with duplicate sequence number`() = runBlocking {
        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val receiverSession = OstpConnectionSession(Dispatchers.IO)
        val callbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String = partFile.absolutePath
        }

        val acceptedDeferred = async(Dispatchers.IO) { serverSocket.accept() }
        val rawSender = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort)
        val serverConn = acceptedDeferred.await()

        try {
            val rxInit = async {
                receiverSession.startSession(
                    scope = this@runBlocking,
                    connectedSocket = serverConn,
                    isSessionInitiator = false,
                    localDeviceId = "rx",
                    localDeviceName = "Receiver",
                    callbacks = callbacks
                )
            }

            val out = DataOutputStream(rawSender.getOutputStream())
            // Send valid SESSION_INIT with seq = 1
            OstpFrameCodec.writeFrame(
                out,
                OstpFrame(
                    type = OstpFrameType.SESSION_INIT,
                    sequenceNumber = 1L,
                    payload = OstpPayloads.encodeSessionInit(
                        SessionInitPayload(
                            deviceId = "tx",
                            deviceName = "Sender",
                            preferredChunkSize = 262_144,
                            supportsGzip = true,
                            nonce = 55L,
                            sessionId = "abc123"
                        )
                    )
                )
            )
            out.flush()
            assertTrue(rxInit.await().isSuccess)

            // Inject REPLAYED frame with duplicate sequenceNumber = 1L (not > lastRemoteSequenceNumber)
            OstpFrameCodec.writeFrame(
                out,
                OstpFrame(
                    type = OstpFrameType.TRANSFER_STATUS,
                    sequenceNumber = 1L,
                    payload = OstpPayloads.encodeTransferStatus(TransferStatusPayload("tx-1", 0L, 0))
                )
            )
            out.flush()

            withTimeout(3_000) {
                receiverSession.transferState.first { it == TransferState.FAILED }
            }
            assertTrue(receiverSession.lastError.value?.contains("Replay", ignoreCase = true) == true)
        } finally {
            receiverSession.close()
            runCatching { rawSender.close() }
            serverSocket.close()
        }
    }

    @Test(timeout = 10_000L)
    fun `rejects transfer once session expires`() = runBlocking {
        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val acceptedDeferred = async(Dispatchers.IO) { serverSocket.accept() }
        val clientSocket = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort)
        val serverConn = acceptedDeferred.await()

        val senderSession = OstpConnectionSession(Dispatchers.IO)
        val receiverSession = OstpConnectionSession(Dispatchers.IO)
        val callbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String = partFile.absolutePath
        }

        try {
            val rxInit = async {
                receiverSession.startSession(
                    scope = this@runBlocking,
                    connectedSocket = serverConn,
                    isSessionInitiator = false,
                    localDeviceId = "rx",
                    localDeviceName = "Receiver",
                    callbacks = callbacks,
                    sessionTtlMs = 20L
                )
            }
            val txInit = async {
                senderSession.startSession(
                    scope = this@runBlocking,
                    connectedSocket = clientSocket,
                    isSessionInitiator = true,
                    localDeviceId = "tx",
                    localDeviceName = "Sender",
                    callbacks = callbacks,
                    sessionTtlMs = 20L
                )
            }
            assertTrue(rxInit.await().isSuccess)
            assertTrue(txInit.await().isSuccess)

            delay(50L)

            val data = "expired".toByteArray()
            val res = senderSession.sendFile(
                fileName = "expired.txt",
                mimeType = "text/plain",
                senderId = "tx",
                receiverId = "rx",
                openHashStream = { ByteArrayInputStream(data) },
                openDataStream = { ByteArrayInputStream(data) }
            )
            assertTrue(res.isFailure)
            assertTrue(res.exceptionOrNull() is SecurityException)
        } finally {
            senderSession.close()
            receiverSession.close()
            serverSocket.close()
        }
    }
}
