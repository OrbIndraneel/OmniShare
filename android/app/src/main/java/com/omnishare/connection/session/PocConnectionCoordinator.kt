package com.omnishare.connection.session

import com.omnishare.core.networking.SocketChannelState
import com.omnishare.core.networking.TcpMessageChannel
import com.omnishare.transport.api.ConnectionConfig
import com.omnishare.transport.api.ConnectionState
import com.omnishare.transport.api.DiscoveredPeer
import com.omnishare.transport.api.LinkInfo
import com.omnishare.transport.api.RadioTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PocMessage(
    val id: Long,
    val text: String,
    val isOutgoing: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Transport-agnostic Phase 2 coordinator.
 * Depends solely on [RadioTransport] and [TcpMessageChannel] to establish a bidirectional
 * TCP test-message link once a P2P group is formed (regardless of which side is Group Owner).
 */
class PocConnectionCoordinator(
    private val radioTransport: RadioTransport,
    private val scope: CoroutineScope,
    private val tcpChannel: TcpMessageChannel = TcpMessageChannel(),
    private val tcpPort: Int = TcpMessageChannel.DEFAULT_PORT
) {
    private val socketMutex = Mutex()
    private var messageIdCounter = 0L
    private var lastOpenedLinkKey: String? = null

    private val _linkInfo = MutableStateFlow<LinkInfo?>(null)
    val linkInfo: StateFlow<LinkInfo?> = _linkInfo.asStateFlow()

    val connectionState: StateFlow<ConnectionState> = radioTransport.getConnectionState()
    val socketState: StateFlow<SocketChannelState> = tcpChannel.state
    val socketError: StateFlow<String?> = tcpChannel.lastError

    private val _messages = MutableStateFlow<List<PocMessage>>(emptyList())
    val messages: StateFlow<List<PocMessage>> = _messages.asStateFlow()

    private var observerJob: Job? = null
    private var incomingJob: Job? = null

    init {
        startObservers()
    }

    private fun startObservers() {
        observerJob = scope.launch {
            radioTransport.getConnectionState().collect { state ->
                when (state) {
                    ConnectionState.CONNECTED -> {
                        val info = radioTransport.getConnectionInfo()
                        _linkInfo.value = info
                        if (info != null) {
                            openSocketForLink(info)
                        }
                    }
                    ConnectionState.DISCONNECTED -> {
                        _linkInfo.value = null
                        lastOpenedLinkKey = null
                        tcpChannel.close()
                    }
                    else -> Unit
                }
            }
        }

        incomingJob = scope.launch {
            tcpChannel.incomingMessages.collect { text ->
                appendMessage(text = text, isOutgoing = false)
            }
        }
    }

    suspend fun connectAndOpenChannel(
        peer: DiscoveredPeer,
        config: ConnectionConfig = ConnectionConfig()
    ): Result<LinkInfo> {
        val result = radioTransport.connect(peer, config)
        if (result.isSuccess) {
            val info = result.getOrThrow()
            _linkInfo.value = info
            openSocketForLink(info)
        }
        return result
    }

    private suspend fun openSocketForLink(info: LinkInfo) {
        socketMutex.withLock {
            val key = "${info.isGroupOwner}:${info.groupOwnerAddress.hostAddress}:${info.localAddress?.hostAddress}"
            val currentSocketState = tcpChannel.state.value
            if (lastOpenedLinkKey == key && (
                    currentSocketState == SocketChannelState.LISTENING ||
                    currentSocketState == SocketChannelState.CONNECTING ||
                    currentSocketState == SocketChannelState.CONNECTED
                )
            ) {
                return
            }

            lastOpenedLinkKey = key
            if (info.isGroupOwner) {
                val bound = tcpChannel.startServer(
                    scope = scope,
                    bindAddress = info.groupOwnerAddress,
                    port = tcpPort
                )
                if (bound.isFailure) {
                    // Fallback to wildcard bind if P2P interface address is not yet assigned locally
                    tcpChannel.startServer(scope = scope, bindAddress = null, port = tcpPort)
                }
            } else {
                tcpChannel.connectClient(
                    scope = scope,
                    hostAddress = info.groupOwnerAddress,
                    port = tcpPort,
                    localBindAddress = info.localAddress
                )
            }
        }
    }

    suspend fun sendTestMessage(text: String): Result<Unit> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Message cannot be empty"))
        }
        val result = tcpChannel.sendMessage(trimmed)
        if (result.isSuccess) {
            appendMessage(text = trimmed, isOutgoing = true)
        }
        return result
    }

    suspend fun disconnect() {
        lastOpenedLinkKey = null
        tcpChannel.close()
        radioTransport.disconnect()
        _linkInfo.value = null
    }

    fun clearMessages() {
        _messages.value = emptyList()
    }

    private fun appendMessage(text: String, isOutgoing: Boolean) {
        val id = ++messageIdCounter
        _messages.update { current ->
            current + PocMessage(id = id, text = text, isOutgoing = isOutgoing)
        }
    }

    fun close() {
        observerJob?.cancel()
        incomingJob?.cancel()
        tcpChannel.close()
    }
}
