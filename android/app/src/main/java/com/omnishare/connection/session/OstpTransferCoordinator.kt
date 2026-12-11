package com.omnishare.connection.session

import com.omnishare.core.common.TransferState
import com.omnishare.core.security.EphemeralSessionIdentity
import com.omnishare.core.security.SecuritySessionInfo
import com.omnishare.core.security.TlsSocketFactory
import com.omnishare.transfer.protocol.FileMetadataPayload
import com.omnishare.transfer.protocol.IntegrityResultPayload
import com.omnishare.transfer.protocol.OstpConnectionSession
import com.omnishare.transfer.protocol.OstpTransferStorageCallbacks
import com.omnishare.transfer.protocol.TransferProgressSnapshot
import com.omnishare.transport.api.ConnectionState
import com.omnishare.transport.api.LinkInfo
import com.omnishare.transport.api.RadioTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

enum class OstpTransportStatus {
    NO_P2P_LINK,
    LISTENING_FOR_PEER,
    CONNECTING_SESSION,
    SESSION_READY,
    ERROR
}

/**
 * Coordinates establishing the OSTP TCP session on top of any [RadioTransport]
 * and delegates file transfers to [OstpConnectionSession].
 */
class OstpTransferCoordinator(
    private val radioTransport: RadioTransport,
    private val scope: CoroutineScope,
    private val storageCallbacks: OstpTransferStorageCallbacks,
    private val localDeviceId: String,
    private val localDeviceName: String,
    private val ostpPort: Int = OstpConnectionSession.DEFAULT_OSTP_PORT,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val session = OstpConnectionSession(ioDispatcher = ioDispatcher)
    private val connectMutex = Mutex()

    private val _transportStatus = MutableStateFlow(OstpTransportStatus.NO_P2P_LINK)
    val transportStatus: StateFlow<OstpTransportStatus> = _transportStatus.asStateFlow()

    private val _linkInfo = MutableStateFlow<LinkInfo?>(null)
    val linkInfo: StateFlow<LinkInfo?> = _linkInfo.asStateFlow()

    private val _sessionError = MutableStateFlow<String?>(null)
    val sessionError: StateFlow<String?> = _sessionError.asStateFlow()

    val transferState: StateFlow<TransferState> = session.transferState
    val progress: StateFlow<TransferProgressSnapshot> = session.progress
    val pendingIncomingRequest: StateFlow<FileMetadataPayload?> = session.pendingIncomingRequest
    val negotiatedChunkSize: StateFlow<Int> = session.negotiatedChunkSize
    val transferError: StateFlow<String?> = session.lastError
    val securityInfo: StateFlow<SecuritySessionInfo?> = session.securityInfo

    @Volatile
    private var localIdentity: EphemeralSessionIdentity =
        EphemeralSessionIdentity.generate(commonName = localDeviceName)

    private val _localFingerprintShort = MutableStateFlow(localIdentity.shortFingerprint())
    val localFingerprintShort: StateFlow<String> = _localFingerprintShort.asStateFlow()

    private val _localFingerprintHex = MutableStateFlow(localIdentity.sha256FingerprintHex)
    val localFingerprintHex: StateFlow<String> = _localFingerprintHex.asStateFlow()

    private val _localPairingToken = MutableStateFlow(localIdentity.pairingToken)
    val localPairingToken: StateFlow<String> = _localPairingToken.asStateFlow()

    private val _localExpiresAtEpochMs = MutableStateFlow(localIdentity.expiresAtEpochMs)
    val localExpiresAtEpochMs: StateFlow<Long> = _localExpiresAtEpochMs.asStateFlow()

    private val _isPinnedPeerConfigured = MutableStateFlow(false)
    val isPinnedPeerConfigured: StateFlow<Boolean> = _isPinnedPeerConfigured.asStateFlow()

    @Volatile
    private var expectedPeerFingerprint: String? = null

    @Volatile
    private var sharedPairingSecret: String? = null

    private var serverSocket: ServerSocket? = null
    private var acceptOrConnectJob: Job? = null
    private var observerJob: Job? = null
    private var activeLinkKey: String? = null

    init {
        observerJob = scope.launch {
            radioTransport.getConnectionState().collect { state ->
                when (state) {
                    ConnectionState.CONNECTED -> {
                        val info = radioTransport.getConnectionInfo()
                        _linkInfo.value = info
                        if (info != null) {
                            ensureSessionStarted(info)
                        }
                    }
                    ConnectionState.DISCONNECTED -> {
                        _linkInfo.value = null
                        teardownSession()
                    }
                    else -> Unit
                }
            }
        }
    }

    fun updatePairingSecurityConfig(expectedFingerprint: String?, pairingSecret: String?) {
        expectedPeerFingerprint = expectedFingerprint?.trim()?.takeIf { it.isNotEmpty() }
        sharedPairingSecret = pairingSecret?.trim()?.takeIf { it.isNotEmpty() }
        _isPinnedPeerConfigured.value = (expectedPeerFingerprint != null)
    }

    fun updatePreferredChunkSize(chunkSizeBytes: Int) {
        session.updatePreferredChunkSize(chunkSizeBytes)
    }

    fun rotateEphemeralIdentity() {
        val old = localIdentity
        val fresh = EphemeralSessionIdentity.generate(commonName = localDeviceName)
        localIdentity = fresh
        _localFingerprintShort.value = fresh.shortFingerprint()
        _localFingerprintHex.value = fresh.sha256FingerprintHex
        _localPairingToken.value = fresh.pairingToken
        _localExpiresAtEpochMs.value = fresh.expiresAtEpochMs
        old.wipe()
    }

    fun confirmSasVerified() {
        session.confirmSasVerified()
    }

    fun reconnectWithCurrentLink() {
        val info = radioTransport.getConnectionInfo() ?: return
        _linkInfo.value = info
        scope.launch {
            connectMutex.withLock {
                activeLinkKey = null
            }
            ensureSessionStarted(info)
        }
    }

    fun refreshFromCurrentTransport() {
        val info = radioTransport.getConnectionInfo()
        _linkInfo.value = info
        if (info != null) {
            scope.launch { ensureSessionStarted(info) }
        }
    }

    private suspend fun ensureSessionStarted(info: LinkInfo) {
        connectMutex.withLock {
            val key = "${info.isGroupOwner}:${info.groupOwnerAddress.hostAddress}:${info.localAddress?.hostAddress}"
            if (activeLinkKey == key && (
                    _transportStatus.value == OstpTransportStatus.LISTENING_FOR_PEER ||
                    _transportStatus.value == OstpTransportStatus.CONNECTING_SESSION ||
                    _transportStatus.value == OstpTransportStatus.SESSION_READY
                )
            ) {
                return
            }

            teardownSocketsOnly()
            activeLinkKey = key
            _sessionError.value = null

            acceptOrConnectJob = scope.launch(ioDispatcher) {
                if (info.isGroupOwner) {
                    runGroupOwnerListener(info)
                } else {
                    runGroupClientConnect(info)
                }
            }
        }
    }

    private suspend fun runGroupOwnerListener(info: LinkInfo) {
        try {
            val server = try {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(info.groupOwnerAddress, ostpPort))
                }
            } catch (_: IOException) {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), ostpPort))
                }
            }
            serverSocket = server
            _transportStatus.value = OstpTransportStatus.LISTENING_FOR_PEER

            val accepted = server.accept()
            _transportStatus.value = OstpTransportStatus.CONNECTING_SESSION

            val identity = localIdentity
            val tlsUpgrade = TlsSocketFactory.upgradeServerSocket(
                rawSocket = accepted,
                localIdentity = identity,
                expectedPeerFingerprintHex = expectedPeerFingerprint
            )

            val handshake = session.startSession(
                scope = scope,
                connectedSocket = tlsUpgrade.sslSocket,
                isSessionInitiator = false,
                localDeviceId = localDeviceId,
                localDeviceName = localDeviceName,
                callbacks = storageCallbacks,
                localIdentity = identity,
                trustMode = tlsUpgrade.trustMode,
                sharedPairingSecret = sharedPairingSecret
            )
            if (handshake.isSuccess) {
                _transportStatus.value = OstpTransportStatus.SESSION_READY
            } else {
                _sessionError.value = handshake.exceptionOrNull()?.message ?: "OSTP handshake failed"
                _transportStatus.value = OstpTransportStatus.ERROR
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            if (_transportStatus.value != OstpTransportStatus.NO_P2P_LINK) {
                _sessionError.value = e.message ?: "OSTP server socket error"
                _transportStatus.value = OstpTransportStatus.ERROR
            }
        }
    }

    private suspend fun runGroupClientConnect(info: LinkInfo) {
        _transportStatus.value = OstpTransportStatus.CONNECTING_SESSION
        var lastErr: IOException? = null

        for (attempt in 1..12) {
            val socket = Socket()
            try {
                if (info.localAddress != null) {
                    socket.bind(InetSocketAddress(info.localAddress, 0))
                }
                socket.connect(InetSocketAddress(info.groupOwnerAddress, ostpPort), 3_000)

                val identity = localIdentity
                val tlsUpgrade = TlsSocketFactory.upgradeClientSocket(
                    rawSocket = socket,
                    localIdentity = identity,
                    expectedPeerFingerprintHex = expectedPeerFingerprint
                )

                val handshake = session.startSession(
                    scope = scope,
                    connectedSocket = tlsUpgrade.sslSocket,
                    isSessionInitiator = true,
                    localDeviceId = localDeviceId,
                    localDeviceName = localDeviceName,
                    callbacks = storageCallbacks,
                    localIdentity = identity,
                    trustMode = tlsUpgrade.trustMode,
                    sharedPairingSecret = sharedPairingSecret
                )
                if (handshake.isSuccess) {
                    _transportStatus.value = OstpTransportStatus.SESSION_READY
                } else {
                    _sessionError.value = handshake.exceptionOrNull()?.message ?: "OSTP handshake failed"
                    _transportStatus.value = OstpTransportStatus.ERROR
                }
                return
            } catch (ce: CancellationException) {
                runCatching { socket.close() }
                throw ce
            } catch (e: IOException) {
                runCatching { socket.close() }
                lastErr = e
                if (attempt < 12) delay(400L)
            }
        }

        _sessionError.value = lastErr?.message ?: "Unable to connect OSTP session"
        _transportStatus.value = OstpTransportStatus.ERROR
    }

    suspend fun sendFile(
        fileName: String,
        mimeType: String,
        openHashStream: () -> InputStream,
        openDataStream: () -> InputStream,
        existingTransferId: String? = null,
        existingFileSize: Long? = null,
        existingSha256: String? = null,
        sourceUriString: String? = null
    ): Result<IntegrityResultPayload> = withContext(ioDispatcher) {
        if (_transportStatus.value != OstpTransportStatus.SESSION_READY) {
            return@withContext Result.failure(
                IllegalStateException("OSTP session is not ready (${_transportStatus.value})")
            )
        }
        val peerId = _linkInfo.value?.groupOwnerAddress?.hostAddress ?: "peer"
        session.sendFile(
            fileName = fileName,
            mimeType = mimeType,
            senderId = localDeviceId,
            receiverId = peerId,
            openHashStream = openHashStream,
            openDataStream = openDataStream,
            existingTransferId = existingTransferId,
            existingFileSize = existingFileSize,
            existingSha256 = existingSha256,
            sourceUriString = sourceUriString
        )
    }

    fun respondToIncomingTransfer(accept: Boolean) {
        session.respondToIncomingTransfer(accept)
    }

    suspend fun pauseActiveTransfer() {
        session.pauseActiveTransfer()
    }

    suspend fun cancelActiveTransfer() {
        session.cancelActiveTransfer()
    }

    private fun teardownSocketsOnly() {
        acceptOrConnectJob?.cancel()
        acceptOrConnectJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        session.close()
    }

    private fun teardownSession() {
        activeLinkKey = null
        _transportStatus.value = OstpTransportStatus.NO_P2P_LINK
        teardownSocketsOnly()
    }

    fun close() {
        observerJob?.cancel()
        observerJob = null
        teardownSession()
        localIdentity.wipe()
    }
}
