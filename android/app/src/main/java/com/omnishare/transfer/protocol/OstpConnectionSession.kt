package com.omnishare.transfer.protocol

import com.omnishare.core.common.TransferState
import com.omnishare.core.common.TransferStateMachine
import com.omnishare.core.security.EphemeralSessionIdentity
import com.omnishare.core.security.SecuritySessionInfo
import com.omnishare.core.security.TrustMode
import com.omnishare.transfer.chunking.StreamChunkReader
import com.omnishare.transfer.integrity.IntegrityVerifier
import com.omnishare.transfer.recovery.ChunkTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocket

data class TransferProgressSnapshot(
    val transferId: String = "",
    val fileName: String = "",
    val totalBytes: Long = 0L,
    val bytesTransferred: Long = 0L,
    val chunksTransferred: Int = 0,
    val totalChunks: Int = 0,
    val throughputMbps: Double = 0.0,
    val etaSeconds: Long? = null,
    val isOutgoing: Boolean = true,
    val sha256Hex: String = "",
    val savedLocation: String? = null,
    val statusNote: String = ""
)

data class ExistingReceiveManifest(
    val partFile: File,
    val fileSize: Long,
    val totalChunks: Int,
    val chunkSize: Int,
    val storedChunkIndices: Set<Int>,
    val storedBytes: Long
)

class TransferPausedException(message: String = "Transfer paused") : CancellationException(message)

interface OstpTransferStorageCallbacks {
    fun hasEnoughSpace(requiredBytes: Long): Boolean
    fun createTempPartFile(transferId: String): File
    fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String

    // Optional Phase 4 persistence & recovery callbacks
    suspend fun onManifestCreated(
        meta: FileMetadataPayload,
        direction: String,
        tempFilePath: String?,
        sourceUri: String?
    ) {}

    suspend fun getExistingReceiveManifest(transferId: String): ExistingReceiveManifest? = null

    suspend fun recordChunkStored(
        transferId: String,
        chunkIndex: Int,
        crc32: Long,
        byteLength: Int
    ): Boolean = true

    suspend fun updateManifestProgress(
        transferId: String,
        state: TransferState,
        bytesTransferred: Long,
        chunksCompleted: Int
    ) {}

    suspend fun markManifestCompleted(transferId: String, savedLocation: String?) {}
}

/**
 * Full-duplex OSTP v1 session over an active TCP [Socket].
 * Phase 4 adds:
 * - ChunkTracker duplicate skipping and selective MISSING_CHUNK_REQUEST recovery
 * - Graceful TRANSFER_PAUSE / TRANSFER_RESUME preserving .part files across disconnects
 * - Room-backed transfer manifest persistence via [OstpTransferStorageCallbacks]
 */
class OstpConnectionSession(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    @Volatile
    private var preferredChunkSize: Int = StreamChunkReader.DEFAULT_CHUNK_SIZE
) {
    companion object {
        const val DEFAULT_OSTP_PORT = 8989
        private const val SOCKET_BUFFER_BYTES = 512 * 1024
        private const val PROGRESS_PERSIST_INTERVAL = 16
    }

    private val writeMutex = Mutex()
    private val seqCounter = AtomicLong(0L)
    private var lastRemoteSequenceNumber: Long = 0L
    private val random = SecureRandom()

    private var stateMachine = TransferStateMachine(TransferState.INITIALIZED)
    private val _transferState = MutableStateFlow(TransferState.INITIALIZED)
    val transferState: StateFlow<TransferState> = _transferState.asStateFlow()

    private val _progress = MutableStateFlow(TransferProgressSnapshot())
    val progress: StateFlow<TransferProgressSnapshot> = _progress.asStateFlow()

    private val _pendingIncomingRequest = MutableStateFlow<FileMetadataPayload?>(null)
    val pendingIncomingRequest: StateFlow<FileMetadataPayload?> = _pendingIncomingRequest.asStateFlow()

    private val _negotiatedChunkSize = MutableStateFlow(preferredChunkSize)
    val negotiatedChunkSize: StateFlow<Int> = _negotiatedChunkSize.asStateFlow()

    private val _securityInfo = MutableStateFlow<SecuritySessionInfo?>(null)
    val securityInfo: StateFlow<SecuritySessionInfo?> = _securityInfo.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var socket: Socket? = null
    private var output: DataOutputStream? = null
    private var readerJob: Job? = null

    private var storageCallbacks: OstpTransferStorageCallbacks? = null
    private var incomingDecisionDeferred: CompletableDeferred<Boolean>? = null
    private var outgoingStartDeferred: CompletableDeferred<TransferStartPayload>? = null
    private var outgoingIntegrityDeferred: CompletableDeferred<IntegrityResultPayload>? = null
    @Volatile
    private var pendingMissingChunkSet: Set<Int>? = null

    // Active incoming receive state
    private var activeReceiveMeta: FileMetadataPayload? = null
    private var activeChunkTracker: ChunkTracker? = null
    private var activePartFile: File? = null
    private var activePartRaf: RandomAccessFile? = null
    private var activeReceiveStartMs: Long = 0L
    private var activeReceiveBytes: Long = 0L

    @Volatile
    private var activeSendCancelled: Boolean = false
    @Volatile
    private var activeSendPaused: Boolean = false

    private fun transitionState(target: TransferState): Boolean {
        val result = stateMachine.transitionTo(target)
        if (result.isSuccess) {
            _transferState.value = stateMachine.currentState
            return true
        }
        return false
    }

    private fun resetTransferStateMachine(state: TransferState = TransferState.READY) {
        stateMachine = TransferStateMachine(state)
        _transferState.value = state
    }

    suspend fun startSession(
        scope: CoroutineScope,
        connectedSocket: Socket,
        isSessionInitiator: Boolean,
        localDeviceId: String,
        localDeviceName: String,
        callbacks: OstpTransferStorageCallbacks,
        localIdentity: EphemeralSessionIdentity? = null,
        trustMode: TrustMode = TrustMode.SAS_OUT_OF_BAND,
        sharedPairingSecret: String? = null,
        sessionTtlMs: Long = EphemeralSessionIdentity.DEFAULT_IDENTITY_TTL_MS,
        autoApproveIncoming: (suspend (FileMetadataPayload) -> Boolean)? = null
    ): Result<Int> = withContext(ioDispatcher) {
        close()
        _lastError.value = null
        storageCallbacks = callbacks
        seqCounter.set(0L)
        lastRemoteSequenceNumber = 0L

        try {
            if (connectedSocket !is SSLSocket) {
                connectedSocket.tcpNoDelay = true
            } else {
                runCatching { connectedSocket.tcpNoDelay = true }
            }
            runCatching {
                connectedSocket.sendBufferSize = SOCKET_BUFFER_BYTES
                connectedSocket.receiveBufferSize = SOCKET_BUFFER_BYTES
            }

            val out = DataOutputStream(BufferedOutputStream(connectedSocket.getOutputStream(), SOCKET_BUFFER_BYTES))
            val input = DataInputStream(BufferedInputStream(connectedSocket.getInputStream(), SOCKET_BUFFER_BYTES))
            socket = connectedSocket
            output = out

            val sslSession = (connectedSocket as? SSLSocket)?.session
            val tlsProtocol = sslSession?.protocol ?: "TCP (unencrypted test)"
            val cipherSuite = sslSession?.cipherSuite ?: "NONE"
            val peerCert = sslSession?.peerCertificates?.firstOrNull() as? X509Certificate
            val peerFp = peerCert?.let { EphemeralSessionIdentity.certificateSha256Hex(it) } ?: ""
            val localFp = localIdentity?.sha256FingerprintHex ?: ""
            val normalizedSecret = sharedPairingSecret?.trim()?.takeIf { it.isNotEmpty() }

            resetTransferStateMachine(TransferState.INITIALIZED)
            transitionState(TransferState.CONNECTING)
            transitionState(TransferState.AUTHENTICATING)

            val selectedChunkSize: Int
            val sessionId: String
            val initiatorNonce: Long
            val responderNonce: Long
            var pairingTokenVerified = false

            if (isSessionInitiator) {
                sessionId = EphemeralSessionIdentity.generateSessionIdHex()
                initiatorNonce = EphemeralSessionIdentity.generateNonceLong()
                val initProof = if (normalizedSecret != null && peerFp.isNotEmpty() && localFp.isNotEmpty()) {
                    EphemeralSessionIdentity.computeHmacSha256Hex(
                        normalizedSecret,
                        "$sessionId|INIT|$localFp|$peerFp|$initiatorNonce"
                    )
                } else {
                    ""
                }

                sendFrame(
                    out,
                    OstpFrameType.SESSION_INIT,
                    OstpPayloads.encodeSessionInit(
                        SessionInitPayload(
                            deviceId = localDeviceId,
                            deviceName = localDeviceName,
                            preferredChunkSize = preferredChunkSize,
                            supportsGzip = true,
                            nonce = initiatorNonce,
                            sessionId = sessionId,
                            pairingProofHex = initProof
                        )
                    )
                )
                val reply = readValidatedFrame(input)
                    ?: throw IOException("Peer closed connection during OSTP SESSION_INIT")
                if (reply.type != OstpFrameType.SESSION_ACCEPT) {
                    throw IOException("Expected SESSION_ACCEPT, received ${reply.type}")
                }
                val accept = OstpPayloads.decodeSessionAccept(reply.payload)
                if (accept.sessionId.isNotEmpty() && accept.sessionId != sessionId) {
                    throw SecurityException("Mismatched OSTP session ID in SESSION_ACCEPT")
                }
                responderNonce = accept.responderNonce
                if (normalizedSecret != null && peerFp.isNotEmpty() && localFp.isNotEmpty()) {
                    val expectedAcceptProof = EphemeralSessionIdentity.computeHmacSha256Hex(
                        normalizedSecret,
                        "$sessionId|ACCEPT|$peerFp|$localFp|$responderNonce"
                    )
                    if (!MessageDigest.isEqual(
                            expectedAcceptProof.toByteArray(Charsets.UTF_8),
                            accept.pairingProofHex.toByteArray(Charsets.UTF_8)
                        )
                    ) {
                        throw SecurityException("Peer failed pairing token verification")
                    }
                    pairingTokenVerified = true
                }
                selectedChunkSize = accept.selectedChunkSize
            } else {
                val initFrame = readValidatedFrame(input)
                    ?: throw IOException("Peer closed connection before OSTP SESSION_INIT")
                if (initFrame.type != OstpFrameType.SESSION_INIT) {
                    throw IOException("Expected SESSION_INIT, received ${initFrame.type}")
                }
                val init = OstpPayloads.decodeSessionInit(initFrame.payload)
                sessionId = init.sessionId.ifBlank { EphemeralSessionIdentity.generateSessionIdHex() }
                initiatorNonce = init.nonce
                if (normalizedSecret != null && peerFp.isNotEmpty() && localFp.isNotEmpty()) {
                    val expectedInitProof = EphemeralSessionIdentity.computeHmacSha256Hex(
                        normalizedSecret,
                        "$sessionId|INIT|$peerFp|$localFp|$initiatorNonce"
                    )
                    if (!MessageDigest.isEqual(
                            expectedInitProof.toByteArray(Charsets.UTF_8),
                            init.pairingProofHex.toByteArray(Charsets.UTF_8)
                        )
                    ) {
                        throw SecurityException("Client failed pairing token verification")
                    }
                    pairingTokenVerified = true
                }

                selectedChunkSize = minOf(init.preferredChunkSize, preferredChunkSize)
                    .coerceIn(16 * 1024, 1024 * 1024)
                responderNonce = EphemeralSessionIdentity.generateNonceLong()
                val acceptProof = if (normalizedSecret != null && peerFp.isNotEmpty() && localFp.isNotEmpty()) {
                    EphemeralSessionIdentity.computeHmacSha256Hex(
                        normalizedSecret,
                        "$sessionId|ACCEPT|$localFp|$peerFp|$responderNonce"
                    )
                } else {
                    ""
                }

                sendFrame(
                    out,
                    OstpFrameType.SESSION_ACCEPT,
                    OstpPayloads.encodeSessionAccept(
                        SessionAcceptPayload(
                            selectedChunkSize = selectedChunkSize,
                            supportsGzip = true,
                            responderNonce = responderNonce,
                            sessionId = sessionId,
                            pairingProofHex = acceptProof
                        )
                    )
                )
            }

            val sas = if (localFp.isNotEmpty() && peerFp.isNotEmpty()) {
                EphemeralSessionIdentity.computeShortAuthString(
                    localFingerprintHex = localFp,
                    peerFingerprintHex = peerFp,
                    initiatorNonce = initiatorNonce,
                    responderNonce = responderNonce
                )
            } else {
                EphemeralSessionIdentity.computeShortAuthString(
                    localFingerprintHex = sessionId,
                    peerFingerprintHex = sessionId,
                    initiatorNonce = initiatorNonce,
                    responderNonce = responderNonce
                )
            }

            val effectiveTrustMode = if (trustMode == TrustMode.FINGERPRINT_PINNED || pairingTokenVerified) {
                TrustMode.FINGERPRINT_PINNED
            } else {
                TrustMode.SAS_OUT_OF_BAND
            }

            _securityInfo.value = SecuritySessionInfo(
                sessionId = sessionId,
                tlsProtocol = tlsProtocol,
                cipherSuite = cipherSuite,
                localFingerprintHex = localFp,
                peerFingerprintHex = peerFp,
                shortAuthString = sas,
                trustMode = effectiveTrustMode,
                pairingTokenVerified = pairingTokenVerified,
                sasConfirmedByUser = (effectiveTrustMode == TrustMode.FINGERPRINT_PINNED),
                expiresAtEpochMs = System.currentTimeMillis() + sessionTtlMs
            )

            _negotiatedChunkSize.value = selectedChunkSize
            transitionState(TransferState.READY)

            readerJob = scope.launch(ioDispatcher) {
                runReaderLoop(scope, input, autoApproveIncoming)
            }

            Result.success(selectedChunkSize)
        } catch (ce: CancellationException) {
            close()
            throw ce
        } catch (e: Exception) {
            _lastError.value = e.message ?: "OSTP handshake failed"
            transitionState(TransferState.FAILED)
            close()
            Result.failure(e)
        }
    }

    fun confirmSasVerified() {
        _securityInfo.value = _securityInfo.value?.copy(sasConfirmedByUser = true)
    }

    fun updatePreferredChunkSize(chunkSizeBytes: Int) {
        preferredChunkSize = chunkSizeBytes.coerceIn(16 * 1024, 1024 * 1024)
    }

    private fun readValidatedFrame(input: DataInputStream): OstpFrame? {
        val frame = OstpFrameCodec.readFrame(input) ?: return null
        if (frame.sequenceNumber <= 0L || frame.sequenceNumber <= lastRemoteSequenceNumber) {
            throw SecurityException(
                "Replay or out-of-order frame rejected: seq=${frame.sequenceNumber}, lastValid=$lastRemoteSequenceNumber"
            )
        }
        lastRemoteSequenceNumber = frame.sequenceNumber
        return frame
    }

    private suspend fun runReaderLoop(
        scope: CoroutineScope,
        input: DataInputStream,
        autoApproveIncoming: (suspend (FileMetadataPayload) -> Boolean)?
    ) {
        try {
            while (currentCoroutineContext().isActive) {
                val frame = readValidatedFrame(input) ?: break
                if (_securityInfo.value?.isExpired() == true) {
                    throw SecurityException("OSTP session expired; reconnect to continue")
                }
                when (frame.type) {
                    OstpFrameType.FILE_METADATA -> {
                        val meta = OstpPayloads.decodeFileMetadata(frame.payload)
                        scope.launch(ioDispatcher) {
                            handleIncomingMetadata(meta, autoApproveIncoming)
                        }
                    }

                    OstpFrameType.MISSING_CHUNK_REQUEST -> {
                        val req = OstpPayloads.decodeMissingChunkRequest(frame.payload)
                        pendingMissingChunkSet = req.missingIndices.toHashSet()
                    }

                    OstpFrameType.TRANSFER_START -> {
                        val start = OstpPayloads.decodeTransferStart(frame.payload)
                        outgoingStartDeferred?.complete(start)
                    }

                    OstpFrameType.DATA_CHUNK -> {
                        val chunk = OstpPayloads.decodeDataChunk(frame.payload)
                        handleIncomingChunk(chunk)
                    }

                    OstpFrameType.CHUNK_ACK -> {
                        val ack = OstpPayloads.decodeChunkAck(frame.payload)
                        _progress.value = _progress.value.copy(
                            statusNote = "Receiver confirmed ${ack.totalChunksReceived}/${_progress.value.totalChunks} chunks"
                        )
                    }

                    OstpFrameType.TRANSFER_PAUSE -> {
                        val pause = OstpPayloads.decodeTransferPause(frame.payload)
                        handlePeerPaused(pause)
                    }

                    OstpFrameType.TRANSFER_COMPLETE -> {
                        val complete = OstpPayloads.decodeTransferComplete(frame.payload)
                        handleTransferComplete(complete)
                    }

                    OstpFrameType.INTEGRITY_RESULT -> {
                        val res = OstpPayloads.decodeIntegrityResult(frame.payload)
                        outgoingIntegrityDeferred?.complete(res)
                    }

                    OstpFrameType.TRANSFER_CANCEL -> {
                        val cancel = OstpPayloads.decodeTransferCancel(frame.payload)
                        activeSendCancelled = true
                        outgoingStartDeferred?.cancel(CancellationException(cancel.reason))
                        outgoingIntegrityDeferred?.cancel(CancellationException(cancel.reason))
                        deleteActiveTempPartFile()
                        _lastError.value = "Transfer cancelled: ${cancel.reason}"
                        _progress.value = _progress.value.copy(statusNote = "Cancelled: ${cancel.reason}")
                        if (stateMachine.canTransitionTo(TransferState.CANCELLED)) {
                            transitionState(TransferState.CANCELLED)
                        }
                        storageCallbacks?.updateManifestProgress(
                            cancel.transferId,
                            TransferState.CANCELLED,
                            _progress.value.bytesTransferred,
                            _progress.value.chunksTransferred
                        )
                    }

                    OstpFrameType.ERROR -> {
                        val err = OstpPayloads.decodeError(frame.payload)
                        _lastError.value = err.message
                        outgoingStartDeferred?.completeExceptionally(IOException(err.message))
                        outgoingIntegrityDeferred?.completeExceptionally(IOException(err.message))
                        // Keep .part file on error unless explicitly deleted; mark FAILED
                        preserveAndCloseActivePartStream()
                        if (stateMachine.canTransitionTo(TransferState.FAILED)) {
                            transitionState(TransferState.FAILED)
                        }
                    }

                    else -> Unit
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (se: SecurityException) {
            preserveAndCloseActivePartStream()
            _lastError.value = se.message ?: "Security policy violation"
            if (stateMachine.canTransitionTo(TransferState.FAILED)) {
                transitionState(TransferState.FAILED)
            }
            sendErrorFrame(401, se.message ?: "Security policy violation")
            outgoingStartDeferred?.completeExceptionally(se)
            outgoingIntegrityDeferred?.completeExceptionally(se)
            runCatching { socket?.close() }
        } catch (e: IOException) {
            // Preserve partial .part file and Room state on unexpected socket drop
            val meta = activeReceiveMeta
            val tracker = activeChunkTracker
            preserveAndCloseActivePartStream()
            if (stateMachine.currentState == TransferState.TRANSFERRING ||
                stateMachine.currentState == TransferState.VERIFYING ||
                stateMachine.currentState == TransferState.RESUMING
            ) {
                _lastError.value = e.message ?: "Connection dropped during transfer"
                transitionState(TransferState.INTERRUPTED)
                if (meta != null && tracker != null) {
                    storageCallbacks?.updateManifestProgress(
                        meta.transferId,
                        TransferState.INTERRUPTED,
                        activeReceiveBytes,
                        tracker.receivedCount()
                    )
                }
                outgoingStartDeferred?.completeExceptionally(e)
                outgoingIntegrityDeferred?.completeExceptionally(e)
            }
        } finally {
            preserveAndCloseActivePartStream()
        }
    }

    private suspend fun handlePeerPaused(pause: TransferPausePayload) {
        activeSendPaused = true
        outgoingStartDeferred?.cancel(TransferPausedException(pause.reason))
        outgoingIntegrityDeferred?.cancel(TransferPausedException(pause.reason))

        val meta = activeReceiveMeta
        val tracker = activeChunkTracker
        preserveAndCloseActivePartStream()

        if (stateMachine.canTransitionTo(TransferState.PAUSED)) {
            transitionState(TransferState.PAUSED)
        }
        if (meta != null && tracker != null) {
            storageCallbacks?.updateManifestProgress(
                meta.transferId,
                TransferState.PAUSED,
                activeReceiveBytes,
                tracker.receivedCount()
            )
        } else {
            storageCallbacks?.updateManifestProgress(
                pause.transferId,
                TransferState.PAUSED,
                _progress.value.bytesTransferred,
                _progress.value.chunksTransferred
            )
        }
        _progress.value = _progress.value.copy(statusNote = "Paused: ${pause.reason}")
    }

    private suspend fun handleIncomingMetadata(
        meta: FileMetadataPayload,
        autoApproveIncoming: (suspend (FileMetadataPayload) -> Boolean)?
    ) {
        val callbacks = storageCallbacks ?: return

        // Check if we can resume an existing partial transfer manifest
        val existing = callbacks.getExistingReceiveManifest(meta.transferId)?.takeIf {
            it.partFile.exists() &&
                it.fileSize == meta.fileSize &&
                it.totalChunks == meta.totalChunks &&
                it.chunkSize == meta.chunkSize
        }

        if (existing != null) {
            val tracker = ChunkTracker(meta.totalChunks, existing.storedChunkIndices)
            activeReceiveMeta = meta
            activeChunkTracker = tracker
            activePartFile = existing.partFile
            activePartRaf = RandomAccessFile(existing.partFile, "rw")
            activeReceiveStartMs = System.currentTimeMillis()
            activeReceiveBytes = existing.storedBytes

            resetTransferStateMachine(TransferState.RESUMING)
            val missing = tracker.missingIndices()

            _progress.value = TransferProgressSnapshot(
                transferId = meta.transferId,
                fileName = meta.fileName,
                totalBytes = meta.fileSize,
                bytesTransferred = existing.storedBytes,
                chunksTransferred = tracker.receivedCount(),
                totalChunks = meta.totalChunks,
                isOutgoing = false,
                sha256Hex = meta.sha256Hex,
                statusNote = "Resuming (${tracker.receivedCount()}/${meta.totalChunks} stored, ${missing.size} missing)"
            )

            callbacks.updateManifestProgress(
                meta.transferId,
                TransferState.RESUMING,
                existing.storedBytes,
                tracker.receivedCount()
            )

            // Send missing chunks list before TRANSFER_START so sender skips already-stored chunks
            sendControlFrame(
                OstpFrameType.MISSING_CHUNK_REQUEST,
                OstpPayloads.encodeMissingChunkRequest(MissingChunkRequestPayload(meta.transferId, missing))
            )

            transitionState(TransferState.TRANSFERRING)
            sendControlFrame(
                OstpFrameType.TRANSFER_START,
                OstpPayloads.encodeTransferStart(
                    TransferStartPayload(meta.transferId, missing.firstOrNull() ?: meta.totalChunks)
                )
            )
            return
        }

        if (!callbacks.hasEnoughSpace(meta.fileSize)) {
            val msg = "Insufficient free space for ${meta.fileName} (${meta.fileSize} bytes)"
            _lastError.value = msg
            sendErrorFrame(507, msg)
            return
        }

        _pendingIncomingRequest.value = meta
        _progress.value = TransferProgressSnapshot(
            transferId = meta.transferId,
            fileName = meta.fileName,
            totalBytes = meta.fileSize,
            totalChunks = meta.totalChunks,
            isOutgoing = false,
            sha256Hex = meta.sha256Hex,
            statusNote = "Awaiting receiver approval..."
        )

        val approved = if (autoApproveIncoming != null) {
            autoApproveIncoming(meta)
        } else {
            val deferred = CompletableDeferred<Boolean>()
            incomingDecisionDeferred = deferred
            try {
                deferred.await()
            } finally {
                incomingDecisionDeferred = null
            }
        }

        _pendingIncomingRequest.value = null

        if (!approved) {
            sendControlFrame(
                OstpFrameType.TRANSFER_CANCEL,
                OstpPayloads.encodeTransferCancel(TransferCancelPayload(meta.transferId, "Declined by receiver"))
            )
            _progress.value = _progress.value.copy(statusNote = "Declined")
            return
        }

        val partFile = callbacks.createTempPartFile(meta.transferId)
        val tracker = ChunkTracker(meta.totalChunks)
        activeReceiveMeta = meta
        activeChunkTracker = tracker
        activePartFile = partFile
        activePartRaf = RandomAccessFile(partFile, "rw")
        activeReceiveStartMs = System.currentTimeMillis()
        activeReceiveBytes = 0L

        callbacks.onManifestCreated(
            meta = meta,
            direction = "RECEIVE",
            tempFilePath = partFile.absolutePath,
            sourceUri = null
        )

        if (stateMachine.currentState == TransferState.COMPLETED ||
            stateMachine.currentState == TransferState.FAILED ||
            stateMachine.currentState == TransferState.CANCELLED ||
            stateMachine.currentState == TransferState.PAUSED ||
            stateMachine.currentState == TransferState.INTERRUPTED
        ) {
            resetTransferStateMachine(TransferState.READY)
        }
        if (stateMachine.canTransitionTo(TransferState.TRANSFERRING)) {
            transitionState(TransferState.TRANSFERRING)
        }

        sendControlFrame(
            OstpFrameType.TRANSFER_START,
            OstpPayloads.encodeTransferStart(TransferStartPayload(meta.transferId, 0))
        )
    }

    fun respondToIncomingTransfer(accept: Boolean) {
        incomingDecisionDeferred?.complete(accept)
    }

    private suspend fun handleIncomingChunk(chunk: DataChunkPayload) {
        val meta = activeReceiveMeta ?: return
        val raf = activePartRaf ?: return
        val tracker = activeChunkTracker ?: return
        val callbacks = storageCallbacks ?: return
        if (chunk.transferId != meta.transferId) return

        // Duplicate detection: skip rewriting or double-counting already verified chunks
        if (tracker.hasChunk(chunk.chunkIndex)) {
            return
        }

        val actualCrc = IntegrityVerifier.computeCrc32(chunk.data)
        if (actualCrc != chunk.crc32) {
            val msg = "CRC-32 mismatch on chunk #${chunk.chunkIndex}"
            _lastError.value = msg
            sendErrorFrame(422, msg)
            preserveAndCloseActivePartStream()
            transitionState(TransferState.FAILED)
            callbacks.updateManifestProgress(
                meta.transferId,
                TransferState.FAILED,
                activeReceiveBytes,
                tracker.receivedCount()
            )
            return
        }

        val offset = chunk.chunkIndex.toLong() * meta.chunkSize.toLong()
        raf.seek(offset)
        raf.write(chunk.data)

        val isNewInTracker = tracker.markReceived(chunk.chunkIndex)
        if (isNewInTracker) {
            callbacks.recordChunkStored(
                transferId = meta.transferId,
                chunkIndex = chunk.chunkIndex,
                crc32 = chunk.crc32,
                byteLength = chunk.data.size
            )
            activeReceiveBytes += chunk.data.size.toLong()
        }

        val count = tracker.receivedCount()
        val elapsedSec = ((System.currentTimeMillis() - activeReceiveStartMs).coerceAtLeast(1L)) / 1000.0
        val mbps = (activeReceiveBytes * 8.0) / (elapsedSec * 1_000_000.0)
        val remainingBytes = (meta.fileSize - activeReceiveBytes).coerceAtLeast(0L)
        val bytesPerSec = activeReceiveBytes / elapsedSec
        val etaSec = if (bytesPerSec > 1.0) (remainingBytes / bytesPerSec).toLong() else null

        _progress.value = _progress.value.copy(
            bytesTransferred = activeReceiveBytes,
            chunksTransferred = count,
            throughputMbps = mbps,
            etaSeconds = etaSec,
            statusNote = "Receiving chunks ($count/${meta.totalChunks})"
        )

        if (count % PROGRESS_PERSIST_INTERVAL == 0 || count == meta.totalChunks) {
            callbacks.updateManifestProgress(
                meta.transferId,
                TransferState.TRANSFERRING,
                activeReceiveBytes,
                count
            )
            sendControlFrame(
                OstpFrameType.CHUNK_ACK,
                OstpPayloads.encodeChunkAck(
                    ChunkAckPayload(
                        transferId = meta.transferId,
                        lastAckedChunkIndex = chunk.chunkIndex,
                        totalChunksReceived = count
                    )
                )
            )
        }
    }

    private suspend fun handleTransferComplete(complete: TransferCompletePayload) {
        val meta = activeReceiveMeta ?: return
        val partFile = activePartFile ?: return
        val tracker = activeChunkTracker ?: return
        val callbacks = storageCallbacks ?: return
        if (complete.transferId != meta.transferId) return

        // Check if any chunks are still missing before verifying SHA-256
        val missing = tracker.missingIndices()
        if (missing.isNotEmpty()) {
            sendControlFrame(
                OstpFrameType.MISSING_CHUNK_REQUEST,
                OstpPayloads.encodeMissingChunkRequest(MissingChunkRequestPayload(meta.transferId, missing))
            )
            _progress.value = _progress.value.copy(
                statusNote = "Requested ${missing.size} missing chunk(s)..."
            )
            return
        }

        preserveAndCloseActivePartStream()

        if (stateMachine.canTransitionTo(TransferState.VERIFYING)) {
            transitionState(TransferState.VERIFYING)
        }
        _progress.value = _progress.value.copy(statusNote = "Verifying file size & SHA-256...")

        val (actualSize, actualSha256) = IntegrityVerifier.computeSha256(partFile)
        val sizeMatches = (actualSize == meta.fileSize)
        val hashMatches = actualSha256.equals(meta.sha256Hex, ignoreCase = true)

        if (!sizeMatches || !hashMatches) {
            val reason = buildString {
                if (!sizeMatches) append("Size mismatch (expected ${meta.fileSize}, got $actualSize). ")
                if (!hashMatches) append("SHA-256 mismatch.")
            }.trim()

            partFile.delete()
            activeReceiveMeta = null
            activePartFile = null
            activeChunkTracker = null
            _lastError.value = reason
            _progress.value = _progress.value.copy(statusNote = "Verification failed: $reason")
            transitionState(TransferState.FAILED)
            callbacks.updateManifestProgress(meta.transferId, TransferState.FAILED, actualSize, tracker.receivedCount())

            sendControlFrame(
                OstpFrameType.INTEGRITY_RESULT,
                OstpPayloads.encodeIntegrityResult(
                    IntegrityResultPayload(
                        transferId = meta.transferId,
                        verified = false,
                        actualSize = actualSize,
                        actualSha256Hex = actualSha256,
                        message = reason
                    )
                )
            )
            return
        }

        val savedLocation = callbacks.publishVerifiedFile(partFile, meta.fileName, meta.mimeType)
        callbacks.markManifestCompleted(meta.transferId, savedLocation)
        activeReceiveMeta = null
        activePartFile = null
        activeChunkTracker = null

        _progress.value = _progress.value.copy(
            bytesTransferred = actualSize,
            chunksTransferred = meta.totalChunks,
            savedLocation = savedLocation,
            etaSeconds = 0L,
            statusNote = "Verified & saved to $savedLocation"
        )
        transitionState(TransferState.COMPLETED)

        sendControlFrame(
            OstpFrameType.INTEGRITY_RESULT,
            OstpPayloads.encodeIntegrityResult(
                IntegrityResultPayload(
                    transferId = meta.transferId,
                    verified = true,
                    actualSize = actualSize,
                    actualSha256Hex = actualSha256,
                    message = "SHA-256 & size verified"
                )
            )
        )
    }

    /**
     * Sends or resumes a file transfer over the active OSTP socket.
     * Passing [existingTransferId] + [existingFileSize] + [existingSha256] resumes without re-hashing
     * and streams only the chunks requested by the receiver's [MISSING_CHUNK_REQUEST].
     */
    suspend fun sendFile(
        fileName: String,
        mimeType: String,
        senderId: String,
        receiverId: String,
        openHashStream: () -> InputStream,
        openDataStream: () -> InputStream,
        existingTransferId: String? = null,
        existingFileSize: Long? = null,
        existingSha256: String? = null,
        sourceUriString: String? = null
    ): Result<IntegrityResultPayload> = withContext(ioDispatcher) {
        val out = output ?: return@withContext Result.failure(IllegalStateException("OSTP session is not connected"))
        if (_securityInfo.value?.isExpired() == true) {
            return@withContext Result.failure(
                SecurityException("OSTP session expired; reconnect and re-authenticate")
            )
        }
        val callbacks = storageCallbacks
        val chunkSize = _negotiatedChunkSize.value
        val transferId = existingTransferId ?: UUID.randomUUID().toString()
        val isResuming = existingTransferId != null

        activeSendCancelled = false
        activeSendPaused = false
        pendingMissingChunkSet = null
        _lastError.value = null

        try {
            if (isResuming) {
                resetTransferStateMachine(TransferState.RESUMING)
            } else if (stateMachine.currentState != TransferState.READY) {
                resetTransferStateMachine(TransferState.READY)
            }

            _progress.value = TransferProgressSnapshot(
                transferId = transferId,
                fileName = fileName,
                isOutgoing = true,
                statusNote = if (isResuming) "Preparing resume..." else "Calculating SHA-256 checksum..."
            )

            val (fileSize, sha256Hex) = if (existingFileSize != null && !existingSha256.isNullOrBlank()) {
                existingFileSize to existingSha256
            } else {
                openHashStream().use { IntegrityVerifier.computeSha256(it) }
            }
            val totalChunks = StreamChunkReader.calculateTotalChunks(fileSize, chunkSize)

            val meta = FileMetadataPayload(
                transferId = transferId,
                senderId = senderId,
                receiverId = receiverId,
                fileName = fileName,
                fileSize = fileSize,
                mimeType = mimeType,
                chunkSize = chunkSize,
                totalChunks = totalChunks,
                compression = CompressionMethod.NONE,
                sha256Hex = sha256Hex
            )

            if (!isResuming) {
                callbacks?.onManifestCreated(
                    meta = meta,
                    direction = "SEND",
                    tempFilePath = null,
                    sourceUri = sourceUriString
                )
            } else {
                callbacks?.updateManifestProgress(transferId, TransferState.RESUMING, 0L, 0)
            }

            _progress.value = TransferProgressSnapshot(
                transferId = transferId,
                fileName = fileName,
                totalBytes = fileSize,
                totalChunks = totalChunks,
                isOutgoing = true,
                sha256Hex = sha256Hex,
                statusNote = if (isResuming) "Requesting receiver chunk bitmap..." else "Waiting for receiver approval..."
            )

            val startDeferred = CompletableDeferred<TransferStartPayload>()
            val integrityDeferred = CompletableDeferred<IntegrityResultPayload>()
            outgoingStartDeferred = startDeferred
            outgoingIntegrityDeferred = integrityDeferred

            sendControlFrame(OstpFrameType.FILE_METADATA, OstpPayloads.encodeFileMetadata(meta))

            startDeferred.await()
            if (activeSendCancelled) {
                throw CancellationException("Transfer cancelled")
            }
            if (activeSendPaused) {
                throw TransferPausedException()
            }

            val missingFilter = pendingMissingChunkSet
            val alreadySkippedChunks = if (missingFilter != null) {
                (totalChunks - missingFilter.size).coerceAtLeast(0)
            } else {
                0
            }
            val estimatedInitialBytes = alreadySkippedChunks.toLong() * chunkSize.toLong()

            transitionState(TransferState.TRANSFERRING)
            val startTimeMs = System.currentTimeMillis()
            var bytesSentThisSession = 0L
            var chunksSentThisSession = 0

            openDataStream().use { stream ->
                StreamChunkReader.readChunks(
                    input = stream,
                    chunkSize = chunkSize,
                    shouldInclude = { idx -> missingFilter == null || idx in missingFilter }
                ) { idx, chunkBytes, crc32 ->
                    if (activeSendCancelled) {
                        throw CancellationException("Transfer cancelled by user")
                    }
                    if (activeSendPaused) {
                        throw TransferPausedException()
                    }

                    val chunkPayload = OstpPayloads.encodeDataChunk(
                        DataChunkPayload(
                            transferId = transferId,
                            chunkIndex = idx,
                            crc32 = crc32,
                            uncompressedLength = chunkBytes.size,
                            data = chunkBytes
                        )
                    )
                    sendDataFrame(out, chunkPayload)

                    bytesSentThisSession += chunkBytes.size.toLong()
                    chunksSentThisSession++
                    val totalBytesProgress = (estimatedInitialBytes + bytesSentThisSession).coerceAtMost(fileSize)
                    val totalChunksProgress = (alreadySkippedChunks + chunksSentThisSession).coerceAtMost(totalChunks)

                    val elapsedSec = ((System.currentTimeMillis() - startTimeMs).coerceAtLeast(1L)) / 1000.0
                    val mbps = (bytesSentThisSession * 8.0) / (elapsedSec * 1_000_000.0)
                    val remainingBytes = (fileSize - totalBytesProgress).coerceAtLeast(0L)
                    val bytesPerSec = bytesSentThisSession / elapsedSec
                    val etaSec = if (bytesPerSec > 1.0) (remainingBytes / bytesPerSec).toLong() else null

                    _progress.value = _progress.value.copy(
                        bytesTransferred = totalBytesProgress,
                        chunksTransferred = totalChunksProgress,
                        throughputMbps = mbps,
                        etaSeconds = etaSec,
                        statusNote = "Sending chunk $totalChunksProgress/$totalChunks"
                    )

                    if (chunksSentThisSession % PROGRESS_PERSIST_INTERVAL == 0) {
                        callbacks?.updateManifestProgress(
                            transferId,
                            TransferState.TRANSFERRING,
                            totalBytesProgress,
                            totalChunksProgress
                        )
                    }
                }
            }

            if (activeSendPaused) {
                throw TransferPausedException()
            }

            sendControlFrame(
                OstpFrameType.TRANSFER_COMPLETE,
                OstpPayloads.encodeTransferComplete(TransferCompletePayload(transferId, totalChunks))
            )

            transitionState(TransferState.VERIFYING)
            _progress.value = _progress.value.copy(
                etaSeconds = 0L,
                statusNote = "Waiting for receiver SHA-256 verification..."
            )

            val result = integrityDeferred.await()
            if (result.verified) {
                transitionState(TransferState.COMPLETED)
                callbacks?.markManifestCompleted(transferId, null)
                _progress.value = _progress.value.copy(
                    statusNote = "Transfer completed & SHA-256 verified"
                )
                Result.success(result)
            } else {
                _lastError.value = result.message
                transitionState(TransferState.FAILED)
                callbacks?.updateManifestProgress(transferId, TransferState.FAILED, fileSize, totalChunks)
                _progress.value = _progress.value.copy(
                    statusNote = "Verification failed: ${result.message}"
                )
                Result.failure(IOException(result.message))
            }
        } catch (paused: TransferPausedException) {
            if (stateMachine.canTransitionTo(TransferState.PAUSED)) {
                transitionState(TransferState.PAUSED)
            }
            callbacks?.updateManifestProgress(
                transferId,
                TransferState.PAUSED,
                _progress.value.bytesTransferred,
                _progress.value.chunksTransferred
            )
            Result.failure(paused)
        } catch (ce: CancellationException) {
            if (stateMachine.canTransitionTo(TransferState.CANCELLED)) {
                transitionState(TransferState.CANCELLED)
            }
            callbacks?.updateManifestProgress(
                transferId,
                TransferState.CANCELLED,
                _progress.value.bytesTransferred,
                _progress.value.chunksTransferred
            )
            Result.failure(ce)
        } catch (e: Exception) {
            _lastError.value = e.message ?: "Transfer failed"
            val target = if (e is IOException && stateMachine.currentState == TransferState.TRANSFERRING) {
                TransferState.INTERRUPTED
            } else {
                TransferState.FAILED
            }
            if (stateMachine.canTransitionTo(target)) {
                transitionState(target)
            }
            callbacks?.updateManifestProgress(
                transferId,
                stateMachine.currentState,
                _progress.value.bytesTransferred,
                _progress.value.chunksTransferred
            )
            Result.failure(e)
        } finally {
            outgoingStartDeferred = null
            outgoingIntegrityDeferred = null
            pendingMissingChunkSet = null
        }
    }

    suspend fun pauseActiveTransfer(reason: String = "Paused by user") {
        val transferId = _progress.value.transferId
        activeSendPaused = true
        outgoingStartDeferred?.cancel(TransferPausedException(reason))
        outgoingIntegrityDeferred?.cancel(TransferPausedException(reason))

        if (transferId.isNotBlank()) {
            runCatching {
                sendControlFrame(
                    OstpFrameType.TRANSFER_PAUSE,
                    OstpPayloads.encodeTransferPause(TransferPausePayload(transferId, reason))
                )
            }
            storageCallbacks?.updateManifestProgress(
                transferId,
                TransferState.PAUSED,
                _progress.value.bytesTransferred,
                _progress.value.chunksTransferred
            )
        }
        preserveAndCloseActivePartStream()
        if (stateMachine.canTransitionTo(TransferState.PAUSED)) {
            transitionState(TransferState.PAUSED)
        }
        _progress.value = _progress.value.copy(statusNote = "Paused: $reason")
    }

    suspend fun cancelActiveTransfer(reason: String = "Cancelled by user") {
        val transferId = _progress.value.transferId
        activeSendCancelled = true
        outgoingStartDeferred?.cancel(CancellationException(reason))
        outgoingIntegrityDeferred?.cancel(CancellationException(reason))
        if (transferId.isNotBlank()) {
            runCatching {
                sendControlFrame(
                    OstpFrameType.TRANSFER_CANCEL,
                    OstpPayloads.encodeTransferCancel(TransferCancelPayload(transferId, reason))
                )
            }
            storageCallbacks?.updateManifestProgress(
                transferId,
                TransferState.CANCELLED,
                _progress.value.bytesTransferred,
                _progress.value.chunksTransferred
            )
        }
        deleteActiveTempPartFile()
        if (stateMachine.canTransitionTo(TransferState.CANCELLED)) {
            transitionState(TransferState.CANCELLED)
        }
        _progress.value = _progress.value.copy(statusNote = "Cancelled: $reason")
    }

    private suspend fun sendControlFrame(type: OstpFrameType, payload: ByteArray) {
        val out = output ?: throw IOException("Output stream closed")
        writeMutex.withLock {
            sendFrame(out, type, payload)
            out.flush()
        }
    }

    private suspend fun sendDataFrame(out: DataOutputStream, payload: ByteArray) {
        writeMutex.withLock {
            sendFrame(out, OstpFrameType.DATA_CHUNK, payload)
        }
    }

    private fun sendFrame(out: DataOutputStream, type: OstpFrameType, payload: ByteArray) {
        val seq = seqCounter.incrementAndGet()
        OstpFrameCodec.writeFrame(
            out,
            OstpFrame(
                type = type,
                sequenceNumber = seq,
                payload = payload
            )
        )
        if (type != OstpFrameType.DATA_CHUNK) {
            out.flush()
        }
    }

    private suspend fun sendErrorFrame(code: Int, message: String) {
        runCatching {
            sendControlFrame(
                OstpFrameType.ERROR,
                OstpPayloads.encodeError(ErrorPayload(code, message))
            )
        }
    }

    private fun preserveAndCloseActivePartStream() {
        runCatching { activePartRaf?.fd?.sync() }
        runCatching { activePartRaf?.close() }
        activePartRaf = null
    }

    private fun deleteActiveTempPartFile() {
        preserveAndCloseActivePartStream()
        activePartFile?.delete()
        activePartFile = null
        activeReceiveMeta = null
        activeChunkTracker = null
    }

    fun close() {
        readerJob?.cancel()
        readerJob = null
        incomingDecisionDeferred?.cancel()
        incomingDecisionDeferred = null
        outgoingStartDeferred?.cancel()
        outgoingStartDeferred = null
        outgoingIntegrityDeferred?.cancel()
        outgoingIntegrityDeferred = null
        // Preserve temp .part file on disconnect/close so interrupted transfers can resume!
        preserveAndCloseActivePartStream()
        runCatching { output?.close() }
        output = null
        runCatching { socket?.close() }
        socket = null
        _securityInfo.value = null
        lastRemoteSequenceNumber = 0L
        seqCounter.set(0L)
    }
}
