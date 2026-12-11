package com.omnishare.ui.home

import android.app.Application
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as OmniShareApplication).container

    val wifiP2pEnabled: StateFlow<Boolean> = container.wifiDirectTransport.wifiP2pEnabled
    val connectionState: StateFlow<ConnectionState> = container.wifiDirectTransport.getConnectionState()
    val nearbyPeers: StateFlow<List<DiscoveredPeer>> = container.wifiDirectTransport.peers
    val thisDevice: StateFlow<DiscoveredPeer?> = container.wifiDirectTransport.thisDevice
    val linkInfo: StateFlow<LinkInfo?> = container.ostpCoordinator.linkInfo
    val transportStatus: StateFlow<OstpTransportStatus> = container.ostpCoordinator.transportStatus
    val securityInfo: StateFlow<SecuritySessionInfo?> = container.ostpCoordinator.securityInfo
    val transferState: StateFlow<TransferState> = container.ostpCoordinator.transferState
    val progress: StateFlow<TransferProgressSnapshot> = container.ostpCoordinator.progress
    val localShortFingerprint: StateFlow<String> = container.ostpCoordinator.localFingerprintShort

    val recentTransfers: StateFlow<List<TransferManifestEntity>> =
        container.manifestRepository.observeTransfers()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
