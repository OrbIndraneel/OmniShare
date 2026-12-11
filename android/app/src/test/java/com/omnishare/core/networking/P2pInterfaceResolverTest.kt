package com.omnishare.core.networking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress

class P2pInterfaceResolverTest {

    @Test
    fun `matches interface sharing Group Owner IPv4 subnet over cellular and home wifi`() {
        val goAddr = InetAddress.getByName("192.168.49.1")
        val interfaces = listOf(
            NetworkInterfaceSnapshot(
                name = "lo",
                isUp = true,
                isLoopback = true,
                addresses = listOf(InetAddress.getByName("127.0.0.1"))
            ),
            NetworkInterfaceSnapshot(
                name = "rmnet0",
                isUp = true,
                isLoopback = false,
                addresses = listOf(InetAddress.getByName("10.120.4.18"))
            ),
            NetworkInterfaceSnapshot(
                name = "wlan0",
                isUp = true,
                isLoopback = false,
                addresses = listOf(InetAddress.getByName("192.168.1.42"))
            ),
            NetworkInterfaceSnapshot(
                name = "p2p-wlan0-0",
                isUp = true,
                isLoopback = false,
                addresses = listOf(InetAddress.getByName("192.168.49.115"))
            )
        )

        val resolved = P2pInterfaceResolver.resolveLocalP2pInterface(goAddr, interfaces)
        assertEquals("p2p-wlan0-0", resolved?.first)
        assertEquals("192.168.49.115", resolved?.second?.hostAddress)
    }

    @Test
    fun `falls back to p2p interface name when subnet differs and ignores down interfaces`() {
        val goAddr = InetAddress.getByName("192.168.49.1")
        val interfaces = listOf(
            NetworkInterfaceSnapshot(
                name = "p2p0",
                isUp = false,
                isLoopback = false,
                addresses = listOf(InetAddress.getByName("10.0.0.2"))
            ),
            NetworkInterfaceSnapshot(
                name = "p2p-wlan0-1",
                isUp = true,
                isLoopback = false,
                addresses = listOf(InetAddress.getByName("172.16.0.5"))
            )
        )

        val resolved = P2pInterfaceResolver.resolveLocalP2pInterface(goAddr, interfaces)
        assertEquals("p2p-wlan0-1", resolved?.first)
        assertEquals("172.16.0.5", resolved?.second?.hostAddress)
    }

    @Test
    fun `returns null when no matching interface exists`() {
        val goAddr = InetAddress.getByName("192.168.49.1")
        val interfaces = listOf(
            NetworkInterfaceSnapshot(
                name = "wlan0",
                isUp = true,
                isLoopback = false,
                addresses = listOf(InetAddress.getByName("192.168.1.10"))
            )
        )

        assertNull(P2pInterfaceResolver.resolveLocalP2pInterface(goAddr, interfaces))
    }
}
