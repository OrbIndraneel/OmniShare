package com.omnishare.ui.transfer

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnishare.OmniShareApplication
import com.omnishare.connection.session.OstpTransferCoordinator
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.core.security.SecuritySessionInfo
import com.omnishare.core.storage.SelectedFileInfo
import com.omnishare.data.database.TransferManifestEntity
import com.omnishare.service.TransferForegroundService
import com.omnishare.transfer.protocol.ExistingReceiveManifest
import com.omnishare.transfer.protocol.FileMetadataPayload
import com.omnishare.transfer.protocol.OstpTransferStorageCallbacks
import com.omnishare.transfer.protocol.TransferPausedException
import com.omnishare.transfer.protocol.TransferProgressSnapshot
import com.omnishare.transport.api.LinkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.UUID

class TransferViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as OmniShareApplication
    private val fileStorage = app.container.fileStorage
    private val transport = app.container.wifiDirectTransport
    private val manifestRepo = app.container.manifestRepository

    private val storageCallbacks = object : OstpTransferStorageCallbacks {
        override fun hasEnoughSpace(requiredBytes: Long): Boolean =
            fileStorage.hasEnoughSpace(requiredBytes)

        override fun createTempPartFile(transferId: String): File =
            fileStorage.createTempPartFile(transferId)

        override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String =
            fileStorage.promoteVerifiedFile(partFile, fileName, mimeType).locationDescription

        override suspend fun onManifestCreated(
            meta: FileMetadataPayload,
            direction: String,
            tempFilePath: String?,
            sourceUri: String?
        ) {
            val now = System.currentTimeMillis()
            manifestRepo.saveManifest(
                TransferManifestEntity(
                    transferId = meta.transferId,
                    direction = direction,
                    peerId = if (direction == "SEND") meta.receiverId else meta.senderId,
                    peerName = if (direction == "SEND") meta.receiverId else meta.senderId,
                    fileName = meta.fileName,
                    mimeType = meta.mimeType,
                    fileSize = meta.fileSize,
                    chunkSize = meta.chunkSize,
                    totalChunks = meta.totalChunks,
                    expectedSha256 = meta.sha256Hex,
                    sourceUriString = sourceUri,
                    tempFilePath = tempFilePath,
                    savedLocation = null,
                    state = TransferState.TRANSFERRING.name,
                    bytesTransferred = 0L,
                    chunksCompleted = 0,
                    createdAt = now,
                    updatedAt = now,
                    completedAt = null
                )
            )
        }

        override suspend fun getExistingReceiveManifest(transferId: String): ExistingReceiveManifest? {
            val manifest = manifestRepo.getTransfer(transferId) ?: return null
            if (manifest.direction != "RECEIVE" || manifest.completedAt != null) return null
            val partFile = manifest.tempFilePath?.let { File(it) }
                ?: fileStorage.openOrCreateTempPartFile(transferId)
            val storedIndices = manifestRepo.getStoredChunkIndices(transferId).toSet()
            val storedBytes = manifestRepo.getStoredBytesSum(transferId)
            return ExistingReceiveManifest(
                partFile = partFile,
                fileSize = manifest.fileSize,
                totalChunks = manifest.totalChunks,
                chunkSize = manifest.chunkSize,
                storedChunkIndices = storedIndices,
                storedBytes = storedBytes
            )
        }

        override suspend fun recordChunkStored(
            transferId: String,
            chunkIndex: Int,
            crc32: Long,
            byteLength: Int
        ): Boolean = manifestRepo.recordChunkIfNew(transferId, chunkIndex, crc32, byteLength)

        override suspend fun updateManifestProgress(
            transferId: String,
            state: TransferState,
            bytesTransferred: Long,
            chunksCompleted: Int
        ) {
            manifestRepo.updateProgress(transferId, state, bytesTransferred, chunksCompleted)
        }

        override suspend fun markManifestCompleted(transferId: String, savedLocation: String?) {
            manifestRepo.markCompleted(transferId, savedLocation)
        }
    }

    private val coordinator = OstpTransferCoordinator(
        radioTransport = transport,
        scope = viewModelScope,
        storageCallbacks = storageCallbacks,
        localDeviceId = UUID.randomUUID().toString().take(8),
        localDeviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    )

    val transportStatus: StateFlow<OstpTransportStatus> = coordinator.transportStatus
    val linkInfo: StateFlow<LinkInfo?> = coordinator.linkInfo
    val transferState: StateFlow<TransferState> = coordinator.transferState
    val progress: StateFlow<TransferProgressSnapshot> = coordinator.progress
    val pendingIncomingRequest: StateFlow<FileMetadataPayload?> = coordinator.pendingIncomingRequest
    val negotiatedChunkSize: StateFlow<Int> = coordinator.negotiatedChunkSize
    val securityInfo: StateFlow<SecuritySessionInfo?> = coordinator.securityInfo
    val localFingerprintShort: StateFlow<String> = coordinator.localFingerprintShort
    val localFingerprintHex: StateFlow<String> = coordinator.localFingerprintHex
    val localPairingToken: StateFlow<String> = coordinator.localPairingToken
    val sessionError: StateFlow<String?> = coordinator.sessionError
    val transferError: StateFlow<String?> = coordinator.transferError

    val savedManifests: StateFlow<List<TransferManifestEntity>> =
        manifestRepo.observeTransfers()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedFile = MutableStateFlow<SelectedFileInfo?>(null)
    val selectedFile: StateFlow<SelectedFileInfo?> = _selectedFile.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private var activeOutgoingUri: Uri? = null

    init {
        coordinator.refreshFromCurrentTransport()
        observeForegroundServiceSync()
    }

    private fun observeForegroundServiceSync() {
        viewModelScope.launch {
            combine(transferState, progress) { state, snap -> state to snap }
                .collect { (state, snap) ->
                    when (state) {
                        TransferState.TRANSFERRING,
                        TransferState.RESUMING,
                        TransferState.VERIFYING -> {
                            val pct = if (snap.totalBytes > 0L) {
                                ((snap.bytesTransferred * 100L) / snap.totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                -1
                            }
                            TransferForegroundService.startOrUpdate(
                                context = app,
                                title = if (snap.isOutgoing) "Sending ${snap.fileName}" else "Receiving ${snap.fileName}",
                                status = snap.statusNote,
                                progressPercent = pct
                            )
                        }

                        TransferState.COMPLETED,
                        TransferState.FAILED,
                        TransferState.CANCELLED,
                        TransferState.PAUSED,
                        TransferState.INTERRUPTED -> {
                            TransferForegroundService.stop(app)
                        }

                        else -> Unit
                    }
                }
        }
    }

    fun onFilePicked(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                runCatching {
                    app.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                fileStorage.readSelectedFileInfo(uri)
            }.onSuccess { info ->
                _selectedFile.value = info
                activeOutgoingUri = uri
                _uiMessage.value = null
            }.onFailure { err ->
                _uiMessage.value = "Failed to inspect file: ${err.message}"
            }
        }
    }

    fun startSendingSelectedFile() {
        val file = _selectedFile.value ?: return
        activeOutgoingUri = file.uri
        _uiMessage.value = null
        launchSend(
            uri = file.uri,
            fileName = file.displayName,
            mimeType = file.mimeType,
            existingManifest = null
        )
    }

    fun resumeOutgoingTransfer(manifest: TransferManifestEntity) {
        val uriString = manifest.sourceUriString
        if (uriString.isNullOrBlank()) {
            _uiMessage.value = "Source URI unavailable for ${manifest.fileName}. Re-select file to resend."
            return
        }
        val uri = Uri.parse(uriString)
        activeOutgoingUri = uri
        _uiMessage.value = null
        launchSend(
            uri = uri,
            fileName = manifest.fileName,
            mimeType = manifest.mimeType,
            existingManifest = manifest
        )
    }

    fun resumeCurrentPausedSend() {
        val transferId = progress.value.transferId
        if (transferId.isBlank()) return
        viewModelScope.launch {
            val manifest = manifestRepo.getTransfer(transferId)
            if (manifest != null && manifest.direction == "SEND") {
                resumeOutgoingTransfer(manifest)
            } else {
                val uri = activeOutgoingUri
                val file = _selectedFile.value
                if (uri != null && file != null) {
                    launchSend(
                        uri = uri,
                        fileName = file.displayName,
                        mimeType = file.mimeType,
                        existingManifest = null
                    )
                }
            }
        }
    }

    private fun launchSend(
        uri: Uri,
        fileName: String,
        mimeType: String,
        existingManifest: TransferManifestEntity?
    ) {
        viewModelScope.launch {
            val resolver = app.contentResolver
            val result = coordinator.sendFile(
                fileName = fileName,
                mimeType = mimeType,
                openHashStream = {
                    resolver.openInputStream(uri)
                        ?: throw IOException("Cannot open file stream for hashing")
                },
                openDataStream = {
                    resolver.openInputStream(uri)
                        ?: throw IOException("Cannot open file stream for transfer")
                },
                existingTransferId = existingManifest?.transferId,
                existingFileSize = existingManifest?.fileSize,
                existingSha256 = existingManifest?.expectedSha256,
                sourceUriString = uri.toString()
            )

            result.onSuccess { integrity ->
                _uiMessage.value = "Verified on receiver: ${integrity.actualSize} bytes (SHA-256 match)"
            }.onFailure { err ->
                if (err is TransferPausedException) {
                    _uiMessage.value = "Transfer paused. Tap Resume when ready."
                } else {
                    _uiMessage.value = err.message ?: "Transfer failed"
                }
            }
        }
    }

    fun respondToIncoming(accept: Boolean) {
        coordinator.respondToIncomingTransfer(accept)
    }

    fun pauseTransfer() {
        viewModelScope.launch {
            coordinator.pauseActiveTransfer()
        }
    }

    fun cancelTransfer() {
        viewModelScope.launch {
            coordinator.cancelActiveTransfer()
        }
    }

    fun confirmSasMatch() {
        coordinator.confirmSasVerified()
        _uiMessage.value = "Peer SAS verified for active TLS 1.3 session"
    }

    fun applySecurityPinAndReconnect(expectedFingerprint: String, pairingSecret: String) {
        coordinator.updatePairingSecurityConfig(expectedFingerprint, pairingSecret)
        coordinator.reconnectWithCurrentLink()
        _uiMessage.value = if (expectedFingerprint.isBlank() && pairingSecret.isBlank()) {
            "Cleared pin/token; reconnecting in SAS verification mode"
        } else {
            "Applied peer fingerprint pin; reconnecting over TLS 1.3"
        }
    }

    fun rotateEphemeralIdentity() {
        coordinator.rotateEphemeralIdentity()
        coordinator.reconnectWithCurrentLink()
        _uiMessage.value = "Generated fresh EC P-256 ephemeral identity"
    }

    fun deleteManifest(manifest: TransferManifestEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            fileStorage.deleteTempPartFile(manifest.transferId)
            manifestRepo.deleteTransfer(manifest.transferId)
        }
    }

    override fun onCleared() {
        super.onCleared()
        TransferForegroundService.stop(app)
        coordinator.close()
    }
}
