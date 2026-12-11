package com.omnishare.core.networking

import com.omnishare.connection.session.PocConnectionCoordinator
import com.omnishare.transport.api.ConnectionConfig
import com.omnishare.transport.api.ConnectionState
import com.omnishare.transport.api.DiscoveredPeer
import com.omnishare.transport.api.LinkInfo
import com.omnishare.transport.api.RadioTransport
import com.omnishare.transport.api.TransportCapabilities
import com.omnishare.transport.api.TransportType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class TcpChannelAndCoordinatorTest {

    @Test(timeout = 10_000L)
    fun `TcpMessageChannel exchanges messages bidirectionally over loopback`() = runBlocking {
        val server = TcpMessageChannel(Dispatchers.IO)
        val client = TcpMessageChannel(Dispatchers.IO)

        try {
            val loopback = InetAddress.getLoopbackAddress()
            val portResult = server.startServer(scope = this, bindAddress = loopback, port = 0)
            assertTrue(portResult.isSuccess)
            val port = portResult.getOrThrow()

            val serverMsgDeferred = async(start = CoroutineStart.UNDISPATCHED) { server.incomingMessages.first() }
            val clientMsgDeferred = async(start = CoroutineStart.UNDISPATCHED) { client.incomingMessages.first() }

            val connectResult = client.connectClient(
                scope = this,
                hostAddress = loopback,
                port = port,
                localBindAddress = loopback
            )
            assertTrue(connectResult.isSuccess)

            withTimeout(3_000) {
                server.state.first { it == SocketChannelState.CONNECTED }
            }

            assertTrue(client.sendMessage("HELLO FROM GC").isSuccess)
            assertEquals("HELLO FROM GC", withTimeout(3_000) { serverMsgDeferred.await() })

            assertTrue(server.sendMessage("ACK FROM GO").isSuccess)
            assertEquals("ACK FROM GO", withTimeout(3_000) { clientMsgDeferred.await() })
        } finally {
            client.close()
            server.close()
        }
    }

    @Test(timeout = 10_000L)
    fun `PocConnectionCoordinator opens server and client sockets via RadioTransport abstraction`() = runBlocking {
        val loopback = InetAddress.getLoopbackAddress()
        val goChannel = TcpMessageChannel(Dispatchers.IO)
        val gcChannel = TcpMessageChannel(Dispatchers.IO)

        // Pick an ephemeral free port first by briefly binding, or use a fixed test port
        val freePort = java.net.ServerSocket(0).use { it.localPort }

        val goTransport = FakeRadioTransport(
            linkOnConnect = LinkInfo(
                transportType = TransportType.WIFI_DIRECT,
                isGroupOwner = true,
                groupOwnerAddress = loopback,
                localAddress = loopback,
                networkInterfaceName = "lo"
            )
        )
        val gcTransport = FakeRadioTransport(
            linkOnConnect = LinkInfo(
                transportType = TransportType.WIFI_DIRECT,
                isGroupOwner = false,
                groupOwnerAddress = loopback,
                localAddress = loopback,
                networkInterfaceName = "lo"
            )
        )

        val goCoordinator = PocConnectionCoordinator(goTransport, this, goChannel, freePort)
        val gcCoordinator = PocConnectionCoordinator(gcTransport, this, gcChannel, freePort)

        try {
            val peer = DiscoveredPeer("02:00:00:00:00:01", "Peer", TransportType.WIFI_DIRECT)

            assertTrue(goCoordinator.connectAndOpenChannel(peer).isSuccess)
            assertTrue(gcCoordinator.connectAndOpenChannel(peer).isSuccess)

            withTimeout(3_000) {
                goCoordinator.socketState.first { it == SocketChannelState.CONNECTED }
                gcCoordinator.socketState.first { it == SocketChannelState.CONNECTED }
            }

            assertTrue(gcCoordinator.sendTestMessage("Ping from Client").isSuccess)
            withTimeout(3_000) {
                while (goCoordinator.messages.value.isEmpty()) delay(20)
            }
            assertEquals("Ping from Client", goCoordinator.messages.value.first().text)
            assertEquals(false, goCoordinator.messages.value.first().isOutgoing)
        } finally {
            gcCoordinator.close()
            goCoordinator.close()
        }
    }

    private class FakeRadioTransport(
        private val linkOnConnect: LinkInfo
    ) : RadioTransport {
        private val _state = MutableStateFlow(ConnectionState.DISCONNECTED)
        private var link: LinkInfo? = null

        override val transportType: TransportType = TransportType.WIFI_DIRECT
        override fun isSupported(): Boolean = true
        override fun getCapabilities(): TransportCapabilities = TransportCapabilities(
            transportType = TransportType.WIFI_DIRECT,
            supportsHighThroughputData = true,
            supports5Ghz = true,
            supportsBandHint = true
        )

        override fun discoverPeers(): Flow<List<DiscoveredPeer>> = flowOf(emptyList())

        override suspend fun connect(peer: DiscoveredPeer, config: ConnectionConfig): Result<LinkInfo> {
            link = linkOnConnect
            _state.value = ConnectionState.CONNECTED
            return Result.success(linkOnConnect)
        }

        override suspend fun disconnect() {
            link = null
            _state.value = ConnectionState.DISCONNECTED
        }

        override fun getConnectionState(): StateFlow<ConnectionState> = _state.asStateFlow()
        override fun getConnectionInfo(): LinkInfo? = link
    }
}
