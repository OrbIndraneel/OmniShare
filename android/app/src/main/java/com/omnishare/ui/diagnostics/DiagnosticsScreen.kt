package com.omnishare.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnishare.core.common.TransferState
import com.omnishare.ui.theme.OmniShareCard
import com.omnishare.ui.theme.OmniShareColors
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    vm: DiagnosticsViewModel = viewModel()
) {
    val wifiEnabled by vm.wifiP2pEnabled.collectAsState()
    val connectionState by vm.connectionState.collectAsState()
    val peers by vm.discoveredPeers.collectAsState()
    val linkInfo by vm.linkInfo.collectAsState()
    val transportStatus by vm.transportStatus.collectAsState()
    val chunkSize by vm.negotiatedChunkSize.collectAsState()
    val securityInfo by vm.securityInfo.collectAsState()
    val transferState by vm.transferState.collectAsState()
    val progress by vm.progress.collectAsState()
    val sessionError by vm.sessionError.collectAsState()
    val manifests by vm.manifests.collectAsState()

    val completedCount = manifests.count { it.state == TransferState.COMPLETED.name }
    val interruptedCount = manifests.count {
        it.state == TransferState.INTERRUPTED.name || it.state == TransferState.PAUSED.name
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Strictly OS-reported and measured telemetry (never simulated).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            DiagCard("Device & Radio Capabilities", OmniShareColors.GoldBorder, OmniShareColors.GoldLightText) {
                DiagLine("Device Model", vm.deviceModel)
                DiagLine("Android SDK", "API ${vm.androidSdkInt}")
                DiagLine("Transport", vm.capabilities.transportType.name)
                DiagLine("P2P Supported", vm.isP2pSupported.toString())
                DiagLine("5 GHz Flag", vm.capabilities.supports5Ghz.toString())
                DiagLine("Band Hint API", vm.capabilities.supportsBandHint.toString())
                DiagLine("Wi-Fi P2P", if (wifiEnabled) "Enabled" else "Off / Unknown")
            }
        }

        item {
            DiagCard("Active P2P Link", OmniShareColors.LimeBorder, OmniShareColors.LimeLightText) {
                DiagLine("State", connectionState.name)
                DiagLine("Discovered Peers", "${peers.size}")
                val link = linkInfo
                if (link == null) {
                    DiagLine("Group Role", "Not connected")
                    DiagLine("Frequency Band", "Not reported")
                    DiagLine("Interface Bind", "Not bound")
                } else {
                    val bandText = when (val f = link.frequencyMhz) {
                        null -> "Not reported by OS"
                        in 2400..2500 -> "$f MHz (2.4 GHz)"
                        in 4900..5900 -> "$f MHz (5 GHz)"
                        else -> "$f MHz"
                    }
                    DiagLine("Group Role", if (link.isGroupOwner) "Group Owner" else "Group Client")
                    DiagLine("Group Owner IP", link.groupOwnerAddress.hostAddress ?: "Unknown")
                    DiagLine("Local P2P IP", link.localAddress?.hostAddress ?: "Not reported")
                    DiagLine("Interface", link.networkInterfaceName ?: "Auto")
                    DiagLine("Operating Freq", bandText)
                }
            }
        }

        item {
            DiagCard("OSTP v1 & TLS 1.3 Security", OmniShareColors.GoldBorder, OmniShareColors.GoldLightText) {
                DiagLine("Session Status", transportStatus.name)
                DiagLine("Transfer State", transferState.name)
                DiagLine("Chunk Size", "${chunkSize / 1024} KB")
                val sec = securityInfo
                if (sec == null) {
                    DiagLine("TLS Channel", "Idle / Not connected")
                } else {
                    val remainingMin = ((sec.expiresAtEpochMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
                    DiagLine("Protocol", sec.tlsProtocol)
                    DiagLine("Cipher Suite", sec.cipherSuite)
                    DiagLine("Trust Mode", sec.trustMode.name)
                    DiagLine("SAS Code", sec.shortAuthString)
                    DiagLine("Peer Cert", sec.shortPeerFingerprint())
                    DiagLine("Session TTL", "$remainingMin min left")
                }
                sessionError?.let { DiagLine("Last Error", it) }
            }
        }

        item {
            DiagCard("Measured Telemetry & Storage", OmniShareColors.LimeBorder, OmniShareColors.LimeLightText) {
                val measuredSpeed = if (progress.transferId.isNotBlank()) {
                    String.format(Locale.US, "%.2f Mbps", progress.throughputMbps)
                } else {
                    "No active measurement"
                }
                DiagLine("Throughput", measuredSpeed)
                DiagLine("Active File", progress.fileName.ifBlank { "Idle" })
                DiagLine("Manifests", "${manifests.size} ($completedCount done, $interruptedCount paused)")
                DiagLine("Free Storage", formatMb(vm.availableStorageBytes()))
                DiagLine("Temp .part Cache", formatKb(vm.stagingBytes()))
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

@Composable
private fun DiagCard(
    title: String,
    borderColor: Color,
    titleColor: Color,
    content: @Composable () -> Unit
) {
    OmniShareCard(borderColor = borderColor) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = titleColor
        )
        content()
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(0.58f)
        )
    }
}

private fun formatMb(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))

private fun formatKb(bytes: Long): String =
    String.format(Locale.US, "%.1f KB", bytes / 1024.0)
