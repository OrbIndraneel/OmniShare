package com.omnishare.ui.discovery

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnishare.OmniShareApplication
import com.omnishare.connection.session.PocConnectionCoordinator
import com.omnishare.connection.session.PocMessage
import com.omnishare.core.networking.SocketChannelState
import com.omnishare.transport.api.ConnectionConfig
import com.omnishare.transport.api.ConnectionState
import com.omnishare.transport.api.DiscoveredPeer
import com.omnishare.transport.api.LinkInfo
import com.omnishare.transport.api.PreferredBand
import com.omnishare.transport.wifidirect.WifiDirectPermissionHelper
import com.omnishare.transport.wifidirect.WifiDirectTransport
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class WifiDirectPocViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as OmniShareApplication).container
    private val transport = container.wifiDirectTransport
    private val coordinator = PocConnectionCoordinator(transport, viewModelScope)

    val isSupported: Boolean = transport.isSupported()
    val capabilities = transport.getCapabilities()

    val wifiP2pEnabled: StateFlow<Boolean> = transport.wifiP2pEnabled
    val thisDevice: StateFlow<DiscoveredPeer?> = transport.thisDevice
    val connectionState: StateFlow<ConnectionState> = coordinator.connectionState
    val linkInfo: StateFlow<LinkInfo?> = coordinator.linkInfo
    val socketState: StateFlow<SocketChannelState> = coordinator.socketState
    val messages: StateFlow<List<PocMessage>> = coordinator.messages

    private val _hasPermissions = MutableStateFlow(WifiDirectPermissionHelper.hasPermissions(application))
    val hasPermissions: StateFlow<Boolean> = _hasPermissions.asStateFlow()

    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _selectedBand = MutableStateFlow(PreferredBand.AUTO)
    val selectedBand: StateFlow<PreferredBand> = _selectedBand.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var discoveryJob: Job? = null

    fun refreshPermissions() {
        _hasPermissions.value = WifiDirectPermissionHelper.hasPermissions(getApplication())
    }

    fun selectBand(band: PreferredBand) {
        _selectedBand.value = band
    }

    fun startDiscovery() {
        refreshPermissions()
        if (!_hasPermissions.value) {
            _statusMessage.value = "Grant Wi-Fi Direct runtime permission first."
            return
        }
        discoveryJob?.cancel()
        _isDiscovering.value = true
        _statusMessage.value = "Discovering nearby Wi-Fi Direct peers..."

        discoveryJob = viewModelScope.launch {
            try {
                transport.discoverPeers().collect { discovered ->
                    _peers.value = discovered
                }
            } finally {
                _isDiscovering.value = false
            }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _isDiscovering.value = false
        _statusMessage.value = "Peer discovery stopped."
    }

    fun connectToPeer(peer: DiscoveredPeer) {
        stopDiscovery()
        _statusMessage.value = "Connecting to ${peer.name}..."
        viewModelScope.launch {
            val result = coordinator.connectAndOpenChannel(
                peer = peer,
                config = ConnectionConfig(preferredBand = _selectedBand.value)
            )
            result.onSuccess { info ->
                val role = if (info.isGroupOwner) "Group Owner" else "Group Client"
                _statusMessage.value = "Connected as $role (${info.groupOwnerAddress.hostAddress})"
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Connection failed"
            }
        }
    }

    fun sendTestMessage(text: String) {
        viewModelScope.launch {
            val result = coordinator.sendTestMessage(text)
            result.onFailure { err ->
                _statusMessage.value = err.message ?: "Failed to send message"
            }
        }
    }

    fun sendPing() {
        val deviceName = thisDevice.value?.name ?: "OmniShare-Peer"
        sendTestMessage("PING from $deviceName @ ${System.currentTimeMillis() % 100_000}")
    }

    fun disconnect() {
        stopDiscovery()
        viewModelScope.launch {
            coordinator.disconnect()
            _statusMessage.value = "Disconnected from Wi-Fi Direct group."
        }
    }

    override fun onCleared() {
        super.onCleared()
        discoveryJob?.cancel()
        coordinator.close()
    }
}
