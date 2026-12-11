package com.omnishare.ui.diagnostics

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnishare.OmniShareApplication
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.core.security.SecuritySessionInfo
import com.omnishare.data.database.TransferManifestEntity
import com.omnishare.transfer.protocol.TransferProgressSnapshot
import com.omnishare.transport.api.ConnectionState
import com.omnishare.transport.api.DiscoveredPeer
import com.omnishare.transport.api.LinkInfo
import com.omnishare.transport.api.TransportCapabilities
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class DiagnosticsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as OmniShareApplication).container

    val androidSdkInt: Int = Build.VERSION.SDK_INT
    val deviceModel: String = container.localDeviceName
    val isP2pSupported: Boolean = container.wifiDirectTransport.isSupported()
    val capabilities: TransportCapabilities = container.wifiDirectTransport.getCapabilities()

    val wifiP2pEnabled: StateFlow<Boolean> = container.wifiDirectTransport.wifiP2pEnabled
    val connectionState: StateFlow<ConnectionState> = container.wifiDirectTransport.getConnectionState()
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = container.wifiDirectTransport.peers
    val linkInfo: StateFlow<LinkInfo?> = container.ostpCoordinator.linkInfo
    val transportStatus: StateFlow<OstpTransportStatus> = container.ostpCoordinator.transportStatus
    val negotiatedChunkSize: StateFlow<Int> = container.ostpCoordinator.negotiatedChunkSize
    val securityInfo: StateFlow<SecuritySessionInfo?> = container.ostpCoordinator.securityInfo
    val transferState: StateFlow<TransferState> = container.ostpCoordinator.transferState
    val progress: StateFlow<TransferProgressSnapshot> = container.ostpCoordinator.progress
    val sessionError: StateFlow<String?> = container.ostpCoordinator.sessionError

    val manifests: StateFlow<List<TransferManifestEntity>> =
        container.manifestRepository.observeTransfers()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun availableStorageBytes(): Long = container.fileStorage.availableBytes()
    fun stagingBytes(): Long = container.fileStorage.tempStagingBytes()
}
