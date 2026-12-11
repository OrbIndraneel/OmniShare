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
import androidx.compose.material3.FilterChip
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
import com.omnishare.ui.theme.OmniShareCard
import com.omnishare.ui.theme.OmniShareColors
import com.omnishare.ui.theme.OmniShareGradientButton
import com.omnishare.ui.theme.OmniShareStatusPill

@Composable
fun WifiDirectPocScreen(
    onOpenTransfer: () -> Unit,
    vm: WifiDirectPocViewModel = viewModel()
) {
    val hasPermissions by vm.hasPermissions.collectAsState()
    val wifiP2pEnabled by vm.wifiP2pEnabled.collectAsState()
    val thisDevice by vm.thisDevice.collectAsState()
    val connectionState by vm.connectionState.collectAsState()
    val linkInfo by vm.linkInfo.collectAsState()
    val socketState by vm.socketState.collectAsState()
    val peers by vm.peers.collectAsState()
    val isDiscovering by vm.isDiscovering.collectAsState()
    val selectedBand by vm.selectedBand.collectAsState()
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
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniShareCard(borderColor = OmniShareColors.GoldBorder) {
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

                if (!hasPermissions) {
                    Text(
                        text = "Runtime permission required: ${WifiDirectPermissionHelper.requiredPermissions().joinToString()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    OmniShareGradientButton(
                        text = "Grant Wi-Fi Direct Permission",
                        onClick = { permissionLauncher.launch(WifiDirectPermissionHelper.requiredPermissions()) }
                    )
                }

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
                        Text(if (isDiscovering) "Stop Scan" else "Discover Peers")
                    }

                    if (connectionState == ConnectionState.CONNECTED || connectionState == ConnectionState.CONNECTING) {
                        OutlinedButton(onClick = { vm.disconnect() }) {
                            Text("Disconnect")
                        }
                    }
                }

                if (connectionState == ConnectionState.CONNECTED) {
                    OmniShareGradientButton(
                        text = "Open File Transfer",
                        onClick = onOpenTransfer
                    )
                }

                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        item {
            OmniShareCard(
                borderColor = if (connectionState == ConnectionState.CONNECTED) {
                    OmniShareColors.LimeBorder
                } else {
                    MaterialTheme.colorScheme.outline
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Connection & TCP Socket",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OmniShareStatusPill(
                        text = "$connectionState",
                        isLime = connectionState == ConnectionState.CONNECTED
                    )
                }
                Text(
                    text = "TCP PoC Channel: $socketState",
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

        item {
            Text(
                text = "Discovered Peers (${peers.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (peers.isEmpty()) {
            item {
                OmniShareCard(cornerRadius = 18.dp) {
                    Text(
                        text = if (isDiscovering) "Scanning for nearby devices running OmniShare / Wi-Fi Direct..." else "Tap 'Discover Peers' on both devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(peers, key = { it.id }) { peer ->
                OmniShareCard(
                    cornerRadius = 18.dp,
                    borderColor = OmniShareColors.LimeBorder,
                    modifier = Modifier.clickable { vm.connectToPeer(peer) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.name, fontWeight = FontWeight.Bold)
                            Text(
                                text = peer.id,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OmniShareStatusPill(
                            text = if (peer.isAvailable) "Connect" else "Busy",
                            isLime = peer.isAvailable
                        )
                    }
                }
            }
        }

        item {
            OmniShareCard {
                Text(
                    text = "PoC TCP Message Check",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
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
                if (messages.isEmpty()) {
                    Text(
                        text = if (isSocketConnected) "TCP socket ready. Send a ping to verify exchange." else "Connect two devices over Wi-Fi Direct to test raw TCP messages.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    messages.forEach { msg ->
                        Text(
                            text = "${if (msg.isOutgoing) "TX ->" else "RX <-"} ${msg.text}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}
