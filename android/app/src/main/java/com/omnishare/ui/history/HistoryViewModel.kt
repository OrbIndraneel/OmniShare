package com.omnishare.ui.history

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnishare.OmniShareApplication
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.data.database.TransferManifestEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

enum class HistoryFilter(val label: String) {
    ALL("All"),
    COMPLETED("Completed"),
    INTERRUPTED("Interrupted"),
    FAILED("Failed")
}

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as OmniShareApplication
    private val manifestRepo = app.container.manifestRepository
    private val fileStorage = app.container.fileStorage
    private val coordinator = app.container.ostpCoordinator

    val transportStatus: StateFlow<OstpTransportStatus> = coordinator.transportStatus
    val manifests: StateFlow<List<TransferManifestEntity>> =
        manifestRepo.observeTransfers()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedFilter = MutableStateFlow(HistoryFilter.ALL)
    val selectedFilter: StateFlow<HistoryFilter> = _selectedFilter.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun setFilter(filter: HistoryFilter) {
        _selectedFilter.value = filter
    }

    fun resumeOutgoing(manifest: TransferManifestEntity, onStartedNavigateTransfer: () -> Unit) {
        val uriString = manifest.sourceUriString
        if (uriString.isNullOrBlank()) {
            _statusMessage.value = "Original source URI unavailable for ${manifest.fileName}."
            return
        }
        val uri = Uri.parse(uriString)
        viewModelScope.launch {
            val resolver = app.contentResolver
            onStartedNavigateTransfer()
            val result = coordinator.sendFile(
                fileName = manifest.fileName,
                mimeType = manifest.mimeType,
                openHashStream = {
                    resolver.openInputStream(uri)
                        ?: throw IOException("Cannot open file stream for hashing")
                },
                openDataStream = {
                    resolver.openInputStream(uri)
                        ?: throw IOException("Cannot open file stream for resume")
                },
                existingTransferId = manifest.transferId,
                existingFileSize = manifest.fileSize,
                existingSha256 = manifest.expectedSha256,
                sourceUriString = uriString
            )
            result.onFailure { err ->
                _statusMessage.value = err.message ?: "Resume failed"
            }
        }
    }

    fun deleteManifest(manifest: TransferManifestEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            fileStorage.deleteTempPartFile(manifest.transferId)
            manifestRepo.deleteTransfer(manifest.transferId)
        }
    }

    companion object {
        fun matchesFilter(entity: TransferManifestEntity, filter: HistoryFilter): Boolean {
            return when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.COMPLETED -> entity.state == TransferState.COMPLETED.name
                HistoryFilter.INTERRUPTED ->
                    entity.state == TransferState.INTERRUPTED.name ||
                        entity.state == TransferState.PAUSED.name ||
                        entity.state == TransferState.RESUMING.name
                HistoryFilter.FAILED ->
                    entity.state == TransferState.FAILED.name ||
                        entity.state == TransferState.CANCELLED.name
            }
        }
    }
}
