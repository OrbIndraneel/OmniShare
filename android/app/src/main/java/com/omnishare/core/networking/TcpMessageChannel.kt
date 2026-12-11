package com.omnishare.core.networking

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

enum class SocketChannelState {
    IDLE,
    LISTENING,
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
    ERROR
}

/**
 * Bidirectional TCP socket channel for Phase 2 PoC message exchange.
 * Group Owner runs [startServer]; Group Client runs [connectClient].
 * Once connected, either peer can send and receive frames symmetrically.
 */
class TcpMessageChannel(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        const val DEFAULT_PORT = 8988
        private const val SOCKET_CONNECT_TIMEOUT_MS = 3_000
        private const val MAX_CONNECT_ATTEMPTS = 10
        private const val CONNECT_RETRY_DELAY_MS = 400L
    }

    private val _state = MutableStateFlow(SocketChannelState.IDLE)
    val state: StateFlow<SocketChannelState> = _state.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val incomingMessages: Flow<String> = _incomingMessages.asSharedFlow()

    private val writeMutex = Mutex()
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var outputStream: DataOutputStream? = null
    private var readerJob: Job? = null

    val boundPort: Int?
        get() = serverSocket?.localPort ?: clientSocket?.localPort

    suspend fun startServer(
        scope: CoroutineScope,
        bindAddress: InetAddress? = null,
        port: Int = DEFAULT_PORT
    ): Result<Int> = withContext(ioDispatcher) {
        closeQuietly()
        _lastError.value = null
        try {
            val server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(bindAddress ?: InetAddress.getByName("0.0.0.0"), port))
            }
            serverSocket = server
            _state.value = SocketChannelState.LISTENING

            readerJob = scope.launch(ioDispatcher) {
                try {
                    val accepted = server.accept()
                    attachSocketAndRead(accepted)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: IOException) {
                    if (_state.value != SocketChannelState.DISCONNECTED) {
                        _lastError.value = e.message ?: "Server socket error"
                        _state.value = SocketChannelState.ERROR
                    }
                }
            }

            Result.success(server.localPort)
        } catch (e: IOException) {
            _lastError.value = e.message ?: "Failed to bind TCP server"
            _state.value = SocketChannelState.ERROR
            Result.failure(e)
        }
    }

    suspend fun connectClient(
        scope: CoroutineScope,
        hostAddress: InetAddress,
        port: Int = DEFAULT_PORT,
        localBindAddress: InetAddress? = null
    ): Result<Unit> = withContext(ioDispatcher) {
        closeQuietly()
        _lastError.value = null
        _state.value = SocketChannelState.CONNECTING

        var lastException: IOException? = null
        for (attempt in 1..MAX_CONNECT_ATTEMPTS) {
            val socket = Socket()
            try {
                socket.tcpNoDelay = true
                if (localBindAddress != null) {
                    socket.bind(InetSocketAddress(localBindAddress, 0))
                }
                socket.connect(InetSocketAddress(hostAddress, port), SOCKET_CONNECT_TIMEOUT_MS)

                val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                clientSocket = socket
                outputStream = out
                _state.value = SocketChannelState.CONNECTED

                readerJob = scope.launch(ioDispatcher) {
                    readLoop(socket, input)
                }
                return@withContext Result.success(Unit)
            } catch (ce: CancellationException) {
                runCatching { socket.close() }
                throw ce
            } catch (e: IOException) {
                runCatching { socket.close() }
                lastException = e
                if (attempt < MAX_CONNECT_ATTEMPTS) {
                    delay(CONNECT_RETRY_DELAY_MS)
                }
            }
        }

        val error = lastException ?: IOException("Unable to connect to $hostAddress:$port")
        _lastError.value = error.message
        _state.value = SocketChannelState.ERROR
        Result.failure(error)
    }

    private suspend fun attachSocketAndRead(socket: Socket) {
        socket.tcpNoDelay = true
        clientSocket = socket
        outputStream = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        _state.value = SocketChannelState.CONNECTED
        readLoop(socket, input)
    }

    private suspend fun readLoop(socket: Socket, input: DataInputStream) {
        try {
            while (currentCoroutineContext().isActive) {
                val msg = PocMessageCodec.readMessage(input) ?: break
                _incomingMessages.emit(msg)
            }
            if (_state.value == SocketChannelState.CONNECTED) {
                _state.value = SocketChannelState.DISCONNECTED
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            if (_state.value != SocketChannelState.DISCONNECTED) {
                _lastError.value = e.message ?: "Socket read error"
                _state.value = SocketChannelState.ERROR
            }
        } finally {
            runCatching { socket.close() }
            outputStream = null
        }
    }

    suspend fun sendMessage(message: String): Result<Unit> = withContext(ioDispatcher) {
        val out = outputStream
            ?: return@withContext Result.failure(IllegalStateException("TCP channel is not connected"))

        writeMutex.withLock {
            runCatching {
                PocMessageCodec.writeMessage(out, message)
            }.onFailure { err ->
                _lastError.value = err.message
                _state.value = SocketChannelState.ERROR
            }
        }
    }

    fun close() {
        _state.value = SocketChannelState.DISCONNECTED
        closeQuietly()
    }

    private fun closeQuietly() {
        readerJob?.cancel()
        readerJob = null
        runCatching { outputStream?.close() }
        outputStream = null
        runCatching { clientSocket?.close() }
        clientSocket = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}
