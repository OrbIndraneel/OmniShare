package com.omnishare.ui.transfer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.core.security.TrustMode
import java.util.Locale

@Composable
fun TransferScreen(
    onBack: () -> Unit,
    onOpenDiscovery: () -> Unit,
    vm: TransferViewModel = viewModel()
) {
    val transportStatus by vm.transportStatus.collectAsState()
    val linkInfo by vm.linkInfo.collectAsState()
    val transferState by vm.transferState.collectAsState()
    val progress by vm.progress.collectAsState()
    val pendingIncoming by vm.pendingIncomingRequest.collectAsState()
    val chunkSize by vm.negotiatedChunkSize.collectAsState()
    val securityInfo by vm.securityInfo.collectAsState()
    val localFingerprintShort by vm.localFingerprintShort.collectAsState()
    val localPairingToken by vm.localPairingToken.collectAsState()
    val selectedFile by vm.selectedFile.collectAsState()
    val savedManifests by vm.savedManifests.collectAsState()
    val sessionError by vm.sessionError.collectAsState()
    val transferError by vm.transferError.collectAsState()
    val uiMessage by vm.uiMessage.collectAsState()

    var expectedPinInput by remember { mutableStateOf("") }
    var pairingSecretInput by remember { mutableStateOf("") }
    var showPinEditor by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.onFilePicked(uri)
        }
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
                        text = "Phase 5: Authenticated TLS 1.3 Transfer",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "OSTP v1 over TLS • Chunk: ${chunkSize / 1024} KB • State: $transferState",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onBack) {
                    Text("Back")
                }
            }
        }

        // Session & P2P Status
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "OSTP Session: $transportStatus",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (linkInfo == null) {
                        Text(
                            text = "No active Wi-Fi Direct group. Connect two phones in Wi-Fi Direct PoC first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenDiscovery) {
                            Text("Open Wi-Fi Direct PoC")
                        }
                    } else {
                        val info = linkInfo!!
                        Text(
                            text = "Role: ${if (info.isGroupOwner) "Group Owner" else "Group Client"} • GO IP: ${info.groupOwnerAddress.hostAddress}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    sessionError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Session Security & TLS 1.3 Pinning Card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Session Security (EC P-256 + mTLS)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Local Cert: $localFingerprintShort • Token: ${localPairingToken.take(8)}...",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val sec = securityInfo
                    if (sec != null) {
                        Text(
                            text = "Channel: ${sec.tlsProtocol} (${sec.cipherSuite})",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Peer Cert: ${sec.shortPeerFingerprint()} • Session: ${sec.sessionId.take(12)}...",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        val trustLabel = when {
                            sec.trustMode == TrustMode.FINGERPRINT_PINNED -> "Pinned Certificate Match"
                            sec.sasConfirmedByUser -> "SAS Confirmed (${sec.shortAuthString})"
                            else -> "Verify SAS on both phones: ${sec.shortAuthString}"
                        }
                        Text(
                            text = trustLabel,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sec.sasConfirmedByUser || sec.trustMode == TrustMode.FINGERPRINT_PINNED) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (sec.trustMode == TrustMode.SAS_OUT_OF_BAND && !sec.sasConfirmedByUser) {
                                Button(onClick = { vm.confirmSasMatch() }) {
                                    Text("Confirm SAS ${sec.shortAuthString}")
                                }
                            }
                            OutlinedButton(onClick = { showPinEditor = !showPinEditor }) {
                                Text(if (showPinEditor) "Hide Pin Config" else "Pin / Token")
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.rotateEphemeralIdentity() }) {
                                Text("Rotate Keys")
                            }
                            OutlinedButton(onClick = { showPinEditor = !showPinEditor }) {
                                Text(if (showPinEditor) "Hide Pin Config" else "Configure Pin")
                            }
                        }
                    }

                    if (showPinEditor) {
                        OutlinedTextField(
                            value = expectedPinInput,
                            onValueChange = { expectedPinInput = it },
                            label = { Text("Expected Peer Cert SHA-256 (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = pairingSecretInput,
                            onValueChange = { pairingSecretInput = it },
                            label = { Text("Shared Pairing Token (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = {
                            vm.applySecurityPinAndReconnect(expectedPinInput, pairingSecretInput)
                        }) {
                            Text("Apply Pin & Reconnect")
                        }
                    }
                }
            }
        }

        // Incoming Transfer Approval Prompt
        pendingIncoming?.let { incoming ->
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Incoming File Transfer Request",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${incoming.fileName} (${formatBytes(incoming.fileSize)} • ${incoming.totalChunks} chunks)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "SHA-256: ${incoming.sha256Hex.take(16)}...",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        securityInfo?.let { sec ->
                            Text(
                                text = "Security: ${sec.tlsProtocol} • SAS ${sec.shortAuthString}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.respondToIncoming(true) }) {
                                Text("Accept & Receive")
                            }
                            OutlinedButton(onClick = { vm.respondToIncoming(false) }) {
                                Text("Decline")
                            }
                        }
                    }
                }
            }
        }

        // Sender File Picker & Send Trigger
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Send File",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    selectedFile?.let { file ->
                        Text(
                            text = "${file.displayName} (${formatBytes(file.sizeBytes)})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = file.mimeType,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } ?: Text(
                        text = "Pick any file (supports 1 GB+ resumable streaming with Room manifests).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val isBusy = transferState == TransferState.TRANSFERRING ||
                        transferState == TransferState.VERIFYING ||
                        transferState == TransferState.RESUMING

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                            enabled = !isBusy
                        ) {
                            Text("Choose File")
                        }

                        Button(
                            onClick = { vm.startSendingSelectedFile() },
                            enabled = selectedFile != null &&
                                transportStatus == OstpTransportStatus.SESSION_READY &&
                                !isBusy
                        ) {
                            Text("Send File")
                        }
                    }
                }
            }
        }

        // Live Transfer Progress, Pause/Resume & Verification
        if (progress.transferId.isNotBlank()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${if (progress.isOutgoing) "Sending" else "Receiving"}: ${progress.fileName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        val fraction = if (progress.totalBytes > 0L) {
                            (progress.bytesTransferred.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }

                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            text = "${(fraction * 100).toInt()}% • ${formatBytes(progress.bytesTransferred)} / ${formatBytes(progress.totalBytes)} (${progress.chunksTransferred}/${progress.totalChunks} chunks)",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )

                        val speedStr = String.format(Locale.US, "%.2f Mbps", progress.throughputMbps)
                        val etaStr = progress.etaSeconds?.let { "${it}s" } ?: "--"
                        Text(
                            text = "Speed: $speedStr  |  ETA: $etaStr",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )

                        if (progress.sha256Hex.isNotBlank()) {
                            Text(
                                text = "SHA-256: ${progress.sha256Hex}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Text(
                            text = progress.statusNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        progress.savedLocation?.let { loc ->
                            Text(
                                text = "Saved to: $loc",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (transferState == TransferState.TRANSFERRING) {
                                OutlinedButton(onClick = { vm.pauseTransfer() }) {
                                    Text("Pause")
                                }
                                OutlinedButton(onClick = { vm.cancelTransfer() }) {
                                    Text("Cancel")
                                }
                            } else if ((transferState == TransferState.PAUSED || transferState == TransferState.INTERRUPTED) &&
                                progress.isOutgoing &&
                                transportStatus == OstpTransportStatus.SESSION_READY
                            ) {
                                Button(onClick = { vm.resumeCurrentPausedSend() }) {
                                    Text("Resume")
                                }
                                OutlinedButton(onClick = { vm.cancelTransfer() }) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }

        val errText = transferError ?: uiMessage
        if (!errText.isNullOrBlank()) {
            item {
                Text(
                    text = errText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (transferState == TransferState.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
        }

        // Room Persisted Manifests (History & Resumable Transfers)
        if (savedManifests.isNotEmpty()) {
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Transfer Manifests & History (${savedManifests.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            items(savedManifests, key = { it.transferId }) { manifest ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${manifest.direction}: ${manifest.fileName}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = manifest.state,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "${formatBytes(manifest.bytesTransferred)} / ${formatBytes(manifest.fileSize)} • ${manifest.chunksCompleted}/${manifest.totalChunks} chunks",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        manifest.savedLocation?.let { loc ->
                            Text(
                                text = "Saved: $loc",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val canResumeSend = manifest.direction == "SEND" &&
                                manifest.completedAt == null &&
                                manifest.state != TransferState.COMPLETED.name &&
                                manifest.state != TransferState.CANCELLED.name &&
                                transportStatus == OstpTransportStatus.SESSION_READY
                            if (canResumeSend) {
                                Button(onClick = { vm.resumeOutgoingTransfer(manifest) }) {
                                    Text("Resume Send")
                                }
                            }
                            TextButton(onClick = { vm.deleteManifest(manifest) }) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
