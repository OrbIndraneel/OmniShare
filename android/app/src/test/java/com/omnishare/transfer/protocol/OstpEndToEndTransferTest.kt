package com.omnishare.transfer.protocol

import com.omnishare.core.common.TransferState
import com.omnishare.transfer.chunking.StreamChunkReader
import com.omnishare.transfer.integrity.IntegrityVerifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class OstpEndToEndTransferTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test(timeout = 15_000L)
    fun `transfers multi-megabyte unaligned file over OSTP TCP socket with SHA-256 match and supports back-to-back transfers`() = runBlocking {
        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port = serverSocket.localPort
        val acceptedDeferred = async(Dispatchers.IO) { serverSocket.accept() }
        val clientSocket = Socket(InetAddress.getLoopbackAddress(), port)
        val serverSocketConn = acceptedDeferred.await()

        val senderSession = OstpConnectionSession(Dispatchers.IO, preferredChunkSize = 256 * 1024)
        val receiverSession = OstpConnectionSession(Dispatchers.IO, preferredChunkSize = 256 * 1024)

        val publishedFiles = mutableMapOf<String, File>()
        val receiverCallbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String {
                val dest = tempFolder.newFile("published_$fileName")
                partFile.copyTo(dest, overwrite = true)
                partFile.delete()
                publishedFiles[fileName] = dest
                return dest.absolutePath
            }
        }
        val senderCallbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.sender.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String = partFile.absolutePath
        }

        try {
            val sessionScope = this
            val rxInit = async {
                receiverSession.startSession(
                    scope = sessionScope,
                    connectedSocket = serverSocketConn,
                    isSessionInitiator = false,
                    localDeviceId = "rx",
                    localDeviceName = "Receiver",
                    callbacks = receiverCallbacks,
                    autoApproveIncoming = { true }
                )
            }
            val txInit = async {
                senderSession.startSession(
                    scope = sessionScope,
                    connectedSocket = clientSocket,
                    isSessionInitiator = true,
                    localDeviceId = "tx",
                    localDeviceName = "Sender",
                    callbacks = senderCallbacks
                )
            }

            assertTrue(rxInit.await().isSuccess)
            assertEquals(256 * 1024, txInit.await().getOrThrow())

            // Transfer #1: 4.3 MB unaligned payload
            val payload1 = ByteArray(4 * 1024 * 1024 + 313_371) { (it * 17 % 253).toByte() }
            val result1 = senderSession.sendFile(
                fileName = "sample_4mb.bin",
                mimeType = "application/octet-stream",
                senderId = "tx",
                receiverId = "rx",
                openHashStream = { ByteArrayInputStream(payload1) },
                openDataStream = { ByteArrayInputStream(payload1) }
            )

            assertTrue("Transfer 1 failed: ${result1.exceptionOrNull()}", result1.isSuccess)
            assertEquals(payload1.size.toLong(), result1.getOrThrow().actualSize)
            assertEquals(TransferState.COMPLETED, senderSession.transferState.value)

            withTimeout(3_000) {
                receiverSession.transferState.first { it == TransferState.COMPLETED }
            }

            val received1 = publishedFiles["sample_4mb.bin"]!!
            assertArrayEquals(payload1, received1.readBytes())
            val (_, expectedSha) = IntegrityVerifier.computeSha256(ByteArrayInputStream(payload1))
            assertEquals(expectedSha, result1.getOrThrow().actualSha256Hex)

            // Transfer #2: back-to-back smaller file on the same open session
            val payload2 = "OmniShare Phase 3 back-to-back transfer check!".toByteArray()
            val result2 = senderSession.sendFile(
                fileName = "note.txt",
                mimeType = "text/plain",
                senderId = "tx",
                receiverId = "rx",
                openHashStream = { ByteArrayInputStream(payload2) },
                openDataStream = { ByteArrayInputStream(payload2) }
            )
            assertTrue("Transfer 2 failed: ${result2.exceptionOrNull()}", result2.isSuccess)
            assertArrayEquals(payload2, publishedFiles["note.txt"]!!.readBytes())
        } finally {
            senderSession.close()
            receiverSession.close()
            serverSocket.close()
        }
    }

    @Test(timeout = 10_000L)
    fun `rejects incoming transfer cleanly when receiver declines`() = runBlocking {
        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val acceptedDeferred = async(Dispatchers.IO) { serverSocket.accept() }
        val clientSocket = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort)
        val serverSocketConn = acceptedDeferred.await()

        val senderSession = OstpConnectionSession(Dispatchers.IO)
        val receiverSession = OstpConnectionSession(Dispatchers.IO)

        val callbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String = partFile.absolutePath
        }

        try {
            val sessionScope = this
            val rxInit = async {
                receiverSession.startSession(
                    scope = sessionScope,
                    connectedSocket = serverSocketConn,
                    isSessionInitiator = false,
                    localDeviceId = "rx",
                    localDeviceName = "Receiver",
                    callbacks = callbacks,
                    autoApproveIncoming = { false }
                )
            }
            val txInit = async {
                senderSession.startSession(
                    scope = sessionScope,
                    connectedSocket = clientSocket,
                    isSessionInitiator = true,
                    localDeviceId = "tx",
                    localDeviceName = "Sender",
                    callbacks = callbacks
                )
            }
            assertTrue(rxInit.await().isSuccess)
            assertTrue(txInit.await().isSuccess)

            val data = "declined".toByteArray()
            val sendRes = senderSession.sendFile(
                fileName = "declined.txt",
                mimeType = "text/plain",
                senderId = "tx",
                receiverId = "rx",
                openHashStream = { ByteArrayInputStream(data) },
                openDataStream = { ByteArrayInputStream(data) }
            )

            assertTrue(sendRes.isFailure)
            assertEquals(TransferState.CANCELLED, senderSession.transferState.value)
        } finally {
            senderSession.close()
            receiverSession.close()
            serverSocket.close()
        }
    }

    @Test(timeout = 15_000L)
    fun `resumes interrupted transfer transmitting only missing chunks with exact SHA-256 verification`() = runBlocking {
        val chunkSize = 64 * 1024
        val payload = ByteArray(chunkSize * 8 + 12_345) { (it * 13 % 241).toByte() } // 9 chunks total
        val totalChunks = StreamChunkReader.calculateTotalChunks(payload.size.toLong(), chunkSize)
        val (_, expectedSha) = IntegrityVerifier.computeSha256(ByteArrayInputStream(payload))
        val transferId = "resume-tx-001"

        // Pre-populate .part file with chunks 0..4 stored (simulate interrupted transfer at 5/9)
        val existingPartFile = tempFolder.newFile("$transferId.part")
        val preStoredIndices = mutableSetOf(0, 1, 2, 3, 4)
        var preStoredBytes = 0L
        RandomAccessFile(existingPartFile, "rw").use { raf ->
            StreamChunkReader.readChunks(ByteArrayInputStream(payload), chunkSize) { idx, bytes, _ ->
                if (idx in preStoredIndices) {
                    raf.seek(idx.toLong() * chunkSize)
                    raf.write(bytes)
                    preStoredBytes += bytes.size.toLong()
                }
            }
        }

        val recordedNewChunks = mutableListOf<Int>()
        val publishedFiles = mutableMapOf<String, File>()

        val receiverCallbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.new.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String {
                val dest = tempFolder.newFile("resumed_$fileName")
                partFile.copyTo(dest, overwrite = true)
                partFile.delete()
                publishedFiles[fileName] = dest
                return dest.absolutePath
            }

            override suspend fun getExistingReceiveManifest(transferId: String): ExistingReceiveManifest? {
                if (transferId != "resume-tx-001") return null
                return ExistingReceiveManifest(
                    partFile = existingPartFile,
                    fileSize = payload.size.toLong(),
                    totalChunks = totalChunks,
                    chunkSize = chunkSize,
                    storedChunkIndices = preStoredIndices.toSet(),
                    storedBytes = preStoredBytes
                )
            }

            override suspend fun recordChunkStored(
                transferId: String,
                chunkIndex: Int,
                crc32: Long,
                byteLength: Int
            ): Boolean {
                recordedNewChunks.add(chunkIndex)
                return preStoredIndices.add(chunkIndex)
            }
        }

        val senderCallbacks = object : OstpTransferStorageCallbacks {
            override fun hasEnoughSpace(requiredBytes: Long): Boolean = true
            override fun createTempPartFile(transferId: String): File = tempFolder.newFile("$transferId.sender.part")
            override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String = partFile.absolutePath
        }

        val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val acceptedDeferred = async(Dispatchers.IO) { serverSocket.accept() }
        val clientSocket = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort)
        val serverSocketConn = acceptedDeferred.await()

        val bgScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val senderSession = OstpConnectionSession(Dispatchers.IO, preferredChunkSize = chunkSize)
        val receiverSession = OstpConnectionSession(Dispatchers.IO, preferredChunkSize = chunkSize)

        try {
            val rxInit = async {
                receiverSession.startSession(
                    scope = bgScope,
                    connectedSocket = serverSocketConn,
                    isSessionInitiator = false,
                    localDeviceId = "rx",
                    localDeviceName = "Receiver",
                    callbacks = receiverCallbacks
                )
            }
            val txInit = async {
                senderSession.startSession(
                    scope = bgScope,
                    connectedSocket = clientSocket,
                    isSessionInitiator = true,
                    localDeviceId = "tx",
                    localDeviceName = "Sender",
                    callbacks = senderCallbacks
                )
            }
            assertTrue(rxInit.await().isSuccess)
            assertEquals(chunkSize, txInit.await().getOrThrow())

            val result = senderSession.sendFile(
                fileName = "large_resumed.bin",
                mimeType = "application/octet-stream",
                senderId = "tx",
                receiverId = "rx",
                openHashStream = { ByteArrayInputStream(payload) },
                openDataStream = { ByteArrayInputStream(payload) },
                existingTransferId = transferId,
                existingFileSize = payload.size.toLong(),
                existingSha256 = expectedSha
            )

            assertTrue("Resume failed: ${result.exceptionOrNull()}", result.isSuccess)
            assertEquals(TransferState.COMPLETED, senderSession.transferState.value)
            withTimeout(3_000) {
                receiverSession.transferState.first { it == TransferState.COMPLETED }
            }

            // Verify ONLY missing chunks 5..8 were transmitted/recorded (chunks 0..4 skipped)
            assertEquals(listOf(5, 6, 7, 8), recordedNewChunks)
            assertArrayEquals(payload, publishedFiles["large_resumed.bin"]!!.readBytes())
        } finally {
            senderSession.close()
            receiverSession.close()
            bgScope.cancel()
            serverSocket.close()
        }
    }
}
