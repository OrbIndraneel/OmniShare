package com.omnishare.transport.api

import java.net.InetAddress

enum class TransportType {
    WIFI_DIRECT,
    WIFI_AWARE,
    BLE_DISCOVERY
}

data class TransportCapabilities(
    val transportType: TransportType,
    val supportsHighThroughputData: Boolean,
    val supports5Ghz: Boolean,
    val supportsBandHint: Boolean,
    val notes: String = ""
)

data class DiscoveredPeer(
    val id: String,
    val name: String,
    val transportType: TransportType,
    val isAvailable: Boolean = true,
    val signalLevel: Int? = null
)

enum class PreferredBand {
    AUTO,
    BAND_2_4_GHZ,
    BAND_5_GHZ
}

data class ConnectionConfig(
    val preferredBand: PreferredBand = PreferredBand.AUTO,
    val groupOwnerIntent: Int = 7,
    val timeoutMs: Long = 15_000L
)

enum class ConnectionState {
    DISCONNECTED,
    DISCOVERING,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class LinkInfo(
    val transportType: TransportType,
    val isGroupOwner: Boolean,
    val groupOwnerAddress: InetAddress,
    val localAddress: InetAddress?,
    val networkInterfaceName: String?,
    val frequencyMhz: Int? = null
)
