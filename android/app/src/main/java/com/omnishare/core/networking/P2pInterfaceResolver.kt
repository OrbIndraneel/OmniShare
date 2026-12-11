package com.omnishare.core.networking

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

data class NetworkInterfaceSnapshot(
    val name: String,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val addresses: List<InetAddress>
)

/**
 * Resolves the local IPv4 address & interface belonging to an active Wi-Fi Direct group
 * so outgoing sockets bind to the P2P interface instead of cellular or home Wi-Fi.
 */
object P2pInterfaceResolver {

    fun resolveLocalP2pInterface(
        groupOwnerAddress: InetAddress,
        interfaces: List<NetworkInterfaceSnapshot> = readSystemInterfaces()
    ): Pair<String, InetAddress>? {
        val goBytes = groupOwnerAddress.address
        val upNonLoopback = interfaces.filter { it.isUp && !it.isLoopback }

        // 1. Exact subnet /24 match against the Group Owner IPv4 (typical 192.168.49.x)
        if (groupOwnerAddress is Inet4Address && goBytes.size == 4) {
            val subnetMatch = upNonLoopback.firstNotNullOfOrNull { iface ->
                iface.addresses
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { addr ->
                        val b = addr.address
                        b.size == 4 && b[0] == goBytes[0] && b[1] == goBytes[1] && b[2] == goBytes[2]
                    }
                    ?.let { iface.name to it }
            }
            if (subnetMatch != null) return subnetMatch
        }

        // 2. Fallback to Android Wi-Fi Direct interface naming convention (p2p-wlan0-0, p2p0, etc.)
        return upNonLoopback
            .filter { it.name.startsWith("p2p", ignoreCase = true) }
            .firstNotNullOfOrNull { iface ->
                iface.addresses
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull()
                    ?.let { iface.name to it }
            }
    }

    fun readSystemInterfaces(): List<NetworkInterfaceSnapshot> {
        val enumIfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
        val result = mutableListOf<NetworkInterfaceSnapshot>()
        while (enumIfaces.hasMoreElements()) {
            val iface = enumIfaces.nextElement()
            val addrs = mutableListOf<InetAddress>()
            val enumAddrs = iface.inetAddresses
            while (enumAddrs.hasMoreElements()) {
                addrs.add(enumAddrs.nextElement())
            }
            result.add(
                NetworkInterfaceSnapshot(
                    name = iface.name,
                    isUp = runCatching { iface.isUp }.getOrDefault(false),
                    isLoopback = runCatching { iface.isLoopback }.getOrDefault(false),
                    addresses = addrs
                )
            )
        }
        return result
    }
}
