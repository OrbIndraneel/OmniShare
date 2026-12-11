package com.omnishare.ui.discovery

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnishare.core.networking.SocketChannelState
import com.omnishare.transport.api.ConnectionState
import com.omnishare.transport.api.PreferredBand
import com.omnishare.transport.wifidirect.WifiDirectPermissionHelper

@Composable
fun WifiDirectPocScreen(
    onBack: () -> Unit,
    onOpenTransfer: () -> Unit = {},
    vm: WifiDirectPocViewModel = viewModel()
) {
    val hasPermissions by vm.hasPermissions.collectAsState()
    val wifiP2pEnabled by vm.wifiP2pEnabled.collectAsState()
    val thisDevice by vm.thisDevice.collectAsState()
    val isDiscovering by vm.isDiscovering.collectAsState()
    val peers by vm.peers.collectAsState()
    val selectedBand by vm.selectedBand.collectAsState()
    val connectionState by vm.connectionState.collectAsState()
    val linkInfo by vm.linkInfo.collectAsState()
    val socketState by vm.socketState.collectAsState()
    val messages by vm.messages.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    var messageInput by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.refreshPermissions()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Phase 2: Wi-Fi Direct PoC",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Hardware P2P: ${if (vm.isSupported) "Supported" else "Unsupported"} • Wi-Fi P2P: ${if (wifiP2pEnabled) "ON" else "OFF"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    thisDevice?.let {
                        Text(
                            text = "This Device: ${it.name} (${it.id})",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                OutlinedButton(onClick = onBack) {
                    Text("Back")
                }
            }
        }

        if (!hasPermissions) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Wi-Fi Direct Runtime Permission Required",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Android requires NEARBY_WIFI_DEVICES (API 33+) or ACCESS_FINE_LOCATION (API <= 32) to discover and connect to Wi-Fi P2P peers.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = {
                            permissionLauncher.launch(WifiDirectPermissionHelper.requiredPermissions())
                        }) {
                            Text("Grant Permission")
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Preferred Operating Band",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PreferredBand.entries.forEach { band ->
                            FilterChip(
                                selected = selectedBand == band,
                                onClick = { vm.selectBand(band) },
                                label = {
                                    Text(
                                        when (band) {
                                            PreferredBand.AUTO -> "Auto"
                                            PreferredBand.BAND_2_4_GHZ -> "2.4 GHz"
                                            PreferredBand.BAND_5_GHZ -> "5 GHz"
                                        }
                                    )
                                }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (isDiscovering) vm.stopDiscovery() else vm.startDiscovery() },
                            enabled = vm.isSupported && hasPermissions
                        ) {
                            Text(if (isDiscovering) "Stop Discovery" else "Discover Peers")
                        }

                        if (connectionState == ConnectionState.CONNECTED || connectionState == ConnectionState.CONNECTING) {
                            OutlinedButton(onClick = { vm.disconnect() }) {
                                Text("Disconnect")
                            }
                        }
                    }

                    if (connectionState == ConnectionState.CONNECTED) {
                        Button(onClick = onOpenTransfer) {
                            Text("Open File Transfer (Phase 3)")
                        }
                    }

                    statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Connection & Socket Status
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Connection & TCP Socket Status",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "P2P State: $connectionState  |  TCP State: $socketState",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    linkInfo?.let { info ->
                        Text(
                            text = "Role: ${if (info.isGroupOwner) "Group Owner (Server)" else "Group Client"}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "GO IP: ${info.groupOwnerAddress.hostAddress}  |  Local IP: ${info.localAddress?.hostAddress ?: "N/A"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Interface: ${info.networkInterfaceName ?: "default"}  |  Freq: ${info.frequencyMhz?.let { "${it} MHz" } ?: "N/A"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // Discovered Peers
        item {
            Text(
                text = "Discovered Peers (${peers.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (peers.isEmpty()) {
            item {
                Text(
                    text = if (isDiscovering) "Scanning for nearby devices running OmniShare / Wi-Fi Direct..." else "Tap 'Discover Peers' on both devices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(peers, key = { it.id }) { peer ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.connectToPeer(peer) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.name, fontWeight = FontWeight.Medium)
                            Text(
                                text = peer.id,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (peer.isAvailable) "Connect" else "Unavailable",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        // Test Message Exchange
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "TCP Test-Message Exchange",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    val isSocketConnected = socketState == SocketChannelState.CONNECTED
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = messageInput,
                            onValueChange = { messageInput = it },
                            label = { Text("Test message") },
                            singleLine = true,
                            enabled = isSocketConnected,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                vm.sendTestMessage(messageInput)
                                messageInput = ""
                            },
                            enabled = isSocketConnected && messageInput.isNotBlank()
                        ) {
                            Text("Send")
                        }
                    }

                    OutlinedButton(
                        onClick = { vm.sendPing() },
                        enabled = isSocketConnected
                    ) {
                        Text("Send PING")
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    if (messages.isEmpty()) {
                        Text(
                            text = if (isSocketConnected) "TCP socket connected. Send a ping or message to verify bidirectional exchange." else "Connect two devices over Wi-Fi Direct to open the TCP channel.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        messages.forEach { msg ->
                            Text(
                                text = "${if (msg.isOutgoing) "TX →" else "RX ←"} ${msg.text}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}
