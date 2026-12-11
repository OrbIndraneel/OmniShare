package com.omnishare.transport.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Transport-independent radio abstraction.
 * Upper layers (ConnectionManager, OSTP TransferEngine, UI) must depend solely on this contract.
 */
interface RadioTransport {
    val transportType: TransportType
    fun isSupported(): Boolean
    fun getCapabilities(): TransportCapabilities
    fun discoverPeers(): Flow<List<DiscoveredPeer>>
    suspend fun connect(peer: DiscoveredPeer, config: ConnectionConfig = ConnectionConfig()): Result<LinkInfo>
    suspend fun disconnect()
    fun getConnectionState(): StateFlow<ConnectionState>
    fun getConnectionInfo(): LinkInfo?
}
