package com.omnishare.transport.wifidirect

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.MacAddress
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.omnishare.core.networking.P2pInterfaceResolver
import com.omnishare.transport.api.ConnectionConfig
import com.omnishare.transport.api.ConnectionState
import com.omnishare.transport.api.DiscoveredPeer
import com.omnishare.transport.api.LinkInfo
import com.omnishare.transport.api.PreferredBand
import com.omnishare.transport.api.RadioTransport
import com.omnishare.transport.api.TransportCapabilities
import com.omnishare.transport.api.TransportType
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import kotlin.coroutines.resume

/**
 * Android Wi-Fi Direct implementation of [RadioTransport].
 * Encapsulates WifiP2pManager, system P2P broadcast events, peer discovery,
 * Group Owner negotiation, and LinkInfo acquisition.
 */
class WifiDirectTransport(
    context: Context
) : RadioTransport {

    private val appContext = context.applicationContext
    private val manager: WifiP2pManager? =
        appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager

    private var channel: WifiP2pManager.Channel? = null
    private var receiverRegistered = false

    private val _wifiP2pEnabled = MutableStateFlow(false)
    val wifiP2pEnabled: StateFlow<Boolean> = _wifiP2pEnabled.asStateFlow()

    private val _thisDevice = MutableStateFlow<DiscoveredPeer?>(null)
    val thisDevice: StateFlow<DiscoveredPeer?> = _thisDevice.asStateFlow()

    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    private val _linkInfo = MutableStateFlow<LinkInfo?>(null)

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    override val transportType: TransportType = TransportType.WIFI_DIRECT

    private val p2pReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(
                        WifiP2pManager.EXTRA_WIFI_STATE,
                        WifiP2pManager.WIFI_P2P_STATE_DISABLED
                    )
                    _wifiP2pEnabled.value = (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED)
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    requestCurrentPeers()
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    refreshConnectionAndGroupInfo()
                }

                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    val device = extractThisDevice(intent)
                    if (device != null) {
                        _thisDevice.value = device.toDiscoveredPeer()
                    }
                }
            }
        }
    }

    init {
        initializeIfNeeded()
    }

    fun initializeIfNeeded() {
        if (manager == null) return
        if (channel == null) {
            channel = manager.initialize(appContext, Looper.getMainLooper()) {
                channel = null
                _connectionState.value = ConnectionState.DISCONNECTED
                _linkInfo.value = null
            }
        }
        if (!receiverRegistered && channel != null) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(
                appContext,
                p2pReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        }
    }

    override fun isSupported(): Boolean {
        val hasFeature = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
        return hasFeature && manager != null && channel != null
    }

    override fun getCapabilities(): TransportCapabilities {
        val bandHintSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        return TransportCapabilities(
            transportType = TransportType.WIFI_DIRECT,
            supportsHighThroughputData = true,
            supports5Ghz = true,
            supportsBandHint = bandHintSupported,
            notes = if (bandHintSupported) {
                "Android Wi-Fi Direct with API 29+ operating band hint"
            } else {
                "Android Wi-Fi Direct (legacy config; band hint requires API 29+)"
            }
        )
    }

    @SuppressLint("MissingPermission")
    override fun discoverPeers(): Flow<List<DiscoveredPeer>> = callbackFlow {
        initializeIfNeeded()
        val mgr = manager
        val ch = this@WifiDirectTransport.channel

        if (!isSupported() || mgr == null || ch == null) {
            _lastError.value = "Wi-Fi Direct is not supported on this device"
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        if (!WifiDirectPermissionHelper.hasPermissions(appContext)) {
            _lastError.value = "Missing runtime Wi-Fi Direct permission"
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        _lastError.value = null
        if (_connectionState.value == ConnectionState.DISCONNECTED) {
            _connectionState.value = ConnectionState.DISCOVERING
        }

        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                requestCurrentPeers()
            }

            override fun onFailure(reason: Int) {
                _lastError.value = "Peer discovery failed: ${reasonMessage(reason)}"
                if (_connectionState.value == ConnectionState.DISCOVERING) {
                    _connectionState.value = ConnectionState.DISCONNECTED
                }
            }
        })

        // Emit peer updates while active without blocking awaitClose
        val collectJob = launch {
            _peers.collect { list ->
                trySend(list)
            }
        }

        awaitClose {
            collectJob.cancel()
            runCatching { mgr.stopPeerDiscovery(ch, null) }
            if (_connectionState.value == ConnectionState.DISCOVERING) {
                _connectionState.value = ConnectionState.DISCONNECTED
            }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(peer: DiscoveredPeer, config: ConnectionConfig): Result<LinkInfo> {
        initializeIfNeeded()
        val mgr = manager
        val ch = this@WifiDirectTransport.channel

        if (!isSupported() || mgr == null || ch == null) {
            return Result.failure(IllegalStateException("Wi-Fi Direct not supported"))
        }
        if (!WifiDirectPermissionHelper.hasPermissions(appContext)) {
            return Result.failure(SecurityException("Missing Wi-Fi Direct runtime permission"))
        }

        _lastError.value = null
        _linkInfo.value = null
        _connectionState.value = ConnectionState.CONNECTING

        val p2pConfig = buildWifiP2pConfig(peer.id, config)

        val requestResult = suspendCancellableCoroutine<Result<Unit>> { cont ->
            mgr.connect(ch, p2pConfig, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    if (cont.isActive) cont.resume(Result.success(Unit))
                }

                override fun onFailure(reason: Int) {
                    if (cont.isActive) {
                        cont.resume(
                            Result.failure(
                                IllegalStateException("Wi-Fi Direct connect failed: ${reasonMessage(reason)}")
                            )
                        )
                    }
                }
            })
        }

        if (requestResult.isFailure) {
            _connectionState.value = ConnectionState.ERROR
            _lastError.value = requestResult.exceptionOrNull()?.message
            return Result.failure(requestResult.exceptionOrNull()!!)
        }

        // Wait for group formation and WifiP2pInfo callback
        val formedLink = withTimeoutOrNull(config.timeoutMs) {
            _linkInfo.filterNotNull().first()
        }

        return if (formedLink != null) {
            _connectionState.value = ConnectionState.CONNECTED
            Result.success(formedLink)
        } else {
            runCatching { mgr.cancelConnect(ch, null) }
            _connectionState.value = ConnectionState.ERROR
            val msg = "Timed out waiting for Wi-Fi Direct group formation (${config.timeoutMs} ms)"
            _lastError.value = msg
            Result.failure(IllegalStateException(msg))
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect() {
        val mgr = manager ?: return
        val ch = channel ?: return

        suspendCancellableCoroutine<Unit> { cont ->
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    if (cont.isActive) cont.resume(Unit)
                }

                override fun onFailure(reason: Int) {
                    runCatching { mgr.cancelConnect(ch, null) }
                    if (cont.isActive) cont.resume(Unit)
                }
            })
        }
        _linkInfo.value = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    override fun getConnectionState(): StateFlow<ConnectionState> = _connectionState.asStateFlow()

    override fun getConnectionInfo(): LinkInfo? = _linkInfo.value

    fun shutdown() {
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(p2pReceiver) }
            receiverRegistered = false
        }
        channel = null
    }

    @SuppressLint("MissingPermission")
    private fun requestCurrentPeers() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!WifiDirectPermissionHelper.hasPermissions(appContext)) return

        mgr.requestPeers(ch) { peerList: WifiP2pDeviceList ->
            _peers.value = peerList.deviceList.map { it.toDiscoveredPeer() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun refreshConnectionAndGroupInfo() {
        val mgr = manager ?: return
        val ch = channel ?: return

        mgr.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
            val goAddress = info?.groupOwnerAddress
            if (info == null || !info.groupFormed || goAddress == null) {
                _linkInfo.value = null
                if (_connectionState.value == ConnectionState.CONNECTED) {
                    _connectionState.value = ConnectionState.DISCONNECTED
                }
                return@requestConnectionInfo
            }

            if (WifiDirectPermissionHelper.hasPermissions(appContext)) {
                mgr.requestGroupInfo(ch) { group ->
                    val freq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && group != null && group.frequency > 0) {
                        group.frequency
                    } else {
                        null
                    }
                    publishLinkInfo(info, goAddress, freq)
                }
            } else {
                publishLinkInfo(info, goAddress, null)
            }
        }
    }

    private fun publishLinkInfo(
        info: WifiP2pInfo,
        goAddress: InetAddress,
        frequencyMhz: Int?
    ) {
        val resolved = P2pInterfaceResolver.resolveLocalP2pInterface(goAddress)
        val localAddr = if (info.isGroupOwner) goAddress else resolved?.second
        val ifaceName = resolved?.first

        _linkInfo.value = LinkInfo(
            transportType = TransportType.WIFI_DIRECT,
            isGroupOwner = info.isGroupOwner,
            groupOwnerAddress = goAddress,
            localAddress = localAddr,
            networkInterfaceName = ifaceName,
            frequencyMhz = frequencyMhz
        )
        _connectionState.value = ConnectionState.CONNECTED
    }

    private fun buildWifiP2pConfig(deviceAddress: String, config: ConnectionConfig): WifiP2pConfig {
        val clampedIntent = config.groupOwnerIntent.coerceIn(0, 15)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val builder = WifiP2pConfig.Builder()
                    .setDeviceAddress(MacAddress.fromString(deviceAddress))
                when (config.preferredBand) {
                    PreferredBand.BAND_2_4_GHZ ->
                        builder.setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_2GHZ)
                    PreferredBand.BAND_5_GHZ ->
                        builder.setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_5GHZ)
                    PreferredBand.AUTO ->
                        builder.setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
                }
                return builder.build().apply {
                    groupOwnerIntent = clampedIntent
                }
            } catch (_: IllegalArgumentException) {
                // Fall back to legacy WifiP2pConfig if address string isn't a standard MAC literal
            }
        }

        return WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            this.groupOwnerIntent = clampedIntent
        }
    }

    private fun extractThisDevice(intent: Intent): WifiP2pDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE, WifiP2pDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE)
        }
    }

    private fun WifiP2pDevice.toDiscoveredPeer(): DiscoveredPeer {
        return DiscoveredPeer(
            id = deviceAddress,
            name = deviceName.ifBlank { deviceAddress },
            transportType = TransportType.WIFI_DIRECT,
            isAvailable = status == WifiP2pDevice.AVAILABLE || status == WifiP2pDevice.CONNECTED
        )
    }

    private fun reasonMessage(reason: Int): String = when (reason) {
        WifiP2pManager.P2P_UNSUPPORTED -> "P2P unsupported on hardware"
        WifiP2pManager.BUSY -> "Framework busy (try again)"
        WifiP2pManager.ERROR -> "Internal Wi-Fi P2P error"
        else -> "Error code $reason"
    }
}
