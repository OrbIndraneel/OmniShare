package com.omnishare.ui.transfer

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnishare.OmniShareApplication
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.core.security.SecuritySessionInfo
import com.omnishare.core.security.TrustMode
import com.omnishare.core.storage.SelectedFileInfo
import com.omnishare.data.database.TransferManifestEntity
import com.omnishare.transfer.protocol.FileMetadataPayload
import com.omnishare.transfer.protocol.TransferPausedException
import com.omnishare.transfer.protocol.TransferProgressSnapshot
import com.omnishare.transport.api.LinkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

class TransferViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as OmniShareApplication
    private val fileStorage = app.container.fileStorage
    private val manifestRepo = app.container.manifestRepository
    private val coordinator = app.container.ostpCoordinator
    private val settingsRepo = app.container.settingsRepository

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
        if (settingsRepo.settings.value.requireStrictQrPin &&
            securityInfo.value?.trustMode != TrustMode.FINGERPRINT_PINNED
        ) {
            _uiMessage.value = "Strict QR Pin setting enabled: pair via QR code or enter peer pin first."
            return
        }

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
}
