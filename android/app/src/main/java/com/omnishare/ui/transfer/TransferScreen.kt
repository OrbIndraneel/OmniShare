package com.omnishare.ui.transfer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.core.security.TrustMode
import com.omnishare.ui.theme.OmniShareCard
import com.omnishare.ui.theme.OmniShareColors
import com.omnishare.ui.theme.OmniShareGradientButton
import com.omnishare.ui.theme.OmniShareStatusPill
import java.util.Locale

@Composable
fun TransferScreen(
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
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Session & P2P Status
        item {
            OmniShareCard(
                borderColor = if (transportStatus == OstpTransportStatus.SESSION_READY) {
                    OmniShareColors.LimeBorder
                } else {
                    OmniShareColors.GoldBorder
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "OSTP v1 Session",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OmniShareStatusPill(
                        text = transportStatus.name,
                        isLime = transportStatus == OstpTransportStatus.SESSION_READY
                    )
                }
                Text(
                    text = "Chunk: ${chunkSize / 1024} KB • State: $transferState",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (linkInfo == null) {
                    Text(
                        text = "No active Wi-Fi Direct group. Connect two phones via Pair QR or Nearby Peers first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OmniShareGradientButton(
                        text = "Open Nearby Peers",
                        onClick = onOpenDiscovery
                    )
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

        // Session Security & TLS 1.3 Card
        item {
            OmniShareCard(borderColor = OmniShareColors.GoldBorder) {
                Text(
                    text = "Mutual TLS 1.3 & Ephemeral Identity",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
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
                        sec.trustMode == TrustMode.FINGERPRINT_PINNED -> "PINNED CERT MATCH"
                        sec.sasConfirmedByUser -> "SAS VERIFIED (${sec.shortAuthString})"
                        else -> "COMPARE SAS: ${sec.shortAuthString}"
                    }
                    OmniShareStatusPill(
                        text = trustLabel,
                        isLime = (sec.sasConfirmedByUser || sec.trustMode == TrustMode.FINGERPRINT_PINNED)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (sec.trustMode == TrustMode.SAS_OUT_OF_BAND && !sec.sasConfirmedByUser) {
                            Button(onClick = { vm.confirmSasMatch() }) {
                                Text("Confirm SAS")
                            }
                        }
                        OutlinedButton(onClick = { showPinEditor = !showPinEditor }) {
                            Text(if (showPinEditor) "Hide Pin" else "Pin / Token")
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.rotateEphemeralIdentity() }) {
                            Text("Rotate Keys")
                        }
                        OutlinedButton(onClick = { showPinEditor = !showPinEditor }) {
                            Text(if (showPinEditor) "Hide Pin" else "Configure Pin")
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
                    OmniShareGradientButton(
                        text = "Apply Pin & Reconnect",
                        onClick = { vm.applySecurityPinAndReconnect(expectedPinInput, pairingSecretInput) }
                    )
                }
            }
        }

        // Incoming Transfer Approval Prompt
        pendingIncoming?.let { incoming ->
            item {
                OmniShareCard(
                    borderColor = OmniShareColors.LimeBorder,
                    containerColor = OmniShareColors.LimeTintBg
                ) {
                    Text(
                        text = "Incoming File Request",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = OmniShareColors.LimeLightText
                    )
                    Text(
                        text = "${incoming.fileName} (${formatBytes(incoming.fileSize)} • ${incoming.totalChunks} chunks)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "SHA-256: ${incoming.sha256Hex.take(16)}...",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    securityInfo?.let { sec ->
                        OmniShareStatusPill(
                            text = "${sec.tlsProtocol} • SAS ${sec.shortAuthString}",
                            isLime = false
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

        // Sender File Picker & Send Trigger
        item {
            OmniShareCard {
                Text(
                    text = "Send File",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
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
                        Text("Send Now")
                    }
                }
            }
        }

        // Live Progress Card
        if (progress.transferId.isNotBlank()) {
            item {
                val fraction = if (progress.totalBytes > 0L) {
                    (progress.bytesTransferred.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                OmniShareCard(borderColor = OmniShareColors.LimeBorder) {
                    Text(
                        text = "${if (progress.isOutgoing) "Sending" else "Receiving"}: ${progress.fileName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.colorScheme.outline)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(8.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(OmniShareColors.GoldLimeHorizontalBrush)
                        )
                    }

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
                        fontFamily = FontFamily.Monospace,
                        color = OmniShareColors.LimeSecondary
                    )

                    if (progress.sha256Hex.isNotBlank()) {
                        Text(
                            text = "SHA-256: ${progress.sha256Hex.take(28)}...",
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
                            OutlinedButton(onClick = { vm.pauseTransfer() }) { Text("Pause") }
                            OutlinedButton(onClick = { vm.cancelTransfer() }) { Text("Cancel") }
                        } else if ((transferState == TransferState.PAUSED || transferState == TransferState.INTERRUPTED) &&
                            progress.isOutgoing &&
                            transportStatus == OstpTransportStatus.SESSION_READY
                        ) {
                            Button(onClick = { vm.resumeCurrentPausedSend() }) { Text("Resume") }
                            OutlinedButton(onClick = { vm.cancelTransfer() }) { Text("Cancel") }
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
                        MaterialTheme.colorScheme.secondary
                    }
                )
            }
        }

        if (savedManifests.isNotEmpty()) {
            item {
                Text(
                    text = "Persisted Manifests (${savedManifests.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(savedManifests.take(5), key = { it.transferId }) { manifest ->
                OmniShareCard(cornerRadius = 18.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${manifest.direction}: ${manifest.fileName}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        OmniShareStatusPill(
                            text = manifest.state,
                            isLime = manifest.state == TransferState.COMPLETED.name
                        )
                    }
                    Text(
                        text = "${formatBytes(manifest.bytesTransferred)} / ${formatBytes(manifest.fileSize)} • ${manifest.chunksCompleted}/${manifest.totalChunks} chunks",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                            Text("Remove", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
