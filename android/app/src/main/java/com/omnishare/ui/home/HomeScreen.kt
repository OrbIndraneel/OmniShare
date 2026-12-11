package com.omnishare.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.core.security.TrustMode
import com.omnishare.ui.theme.OmniShareCard
import com.omnishare.ui.theme.OmniShareColors
import com.omnishare.ui.theme.OmniShareStatusPill
import java.util.Locale

@Composable
fun HomeScreen(
    onOpenDiscovery: () -> Unit,
    onOpenPairing: () -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    vm: HomeViewModel = viewModel()
) {
    val wifiEnabled by vm.wifiP2pEnabled.collectAsState()
    val nearbyPeers by vm.nearbyPeers.collectAsState()
    val thisDevice by vm.thisDevice.collectAsState()
    val linkInfo by vm.linkInfo.collectAsState()
    val transportStatus by vm.transportStatus.collectAsState()
    val securityInfo by vm.securityInfo.collectAsState()
    val transferState by vm.transferState.collectAsState()
    val progress by vm.progress.collectAsState()
    val localShortFp by vm.localShortFingerprint.collectAsState()
    val recentTransfers by vm.recentTransfers.collectAsState()

    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle contour wave decoration matching Preview A
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val w = size.width
            val h = size.height
            listOf(0.25f, 0.42f, 0.58f).forEachIndexed { idx, factor ->
                val path = Path().apply {
                    moveTo(0f, h * factor)
                    cubicTo(w * 0.28f, h * (factor + 0.35f), w * 0.65f, h * (factor - 0.35f), w, h * factor)
                }
                drawPath(
                    path = path,
                    color = if (idx < 2) {
                        OmniShareColors.GoldPrimary.copy(alpha = 0.14f)
                    } else {
                        OmniShareColors.LimeSecondary.copy(alpha = 0.12f)
                    },
                    style = Stroke(width = 2.2f)
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Header
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "OmniShare",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Direct zero-internet transfer over encrypted Wi-Fi Direct and OSTP v1 chunks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }

            // Dual Preview-A Hero Action Tiles: Send Files (Gold) + Receive Data (Yellow-Green)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HeroActionTile(
                        title = "Send\nFiles",
                        subtitle = "Pick any size",
                        icon = Icons.Default.ArrowUpward,
                        brush = OmniShareColors.GoldHeroBrush,
                        onClick = onOpenTransfer,
                        modifier = Modifier.weight(1f)
                    )
                    HeroActionTile(
                        title = "Receive\nData",
                        subtitle = "Wait for peer",
                        icon = Icons.Default.ArrowDownward,
                        brush = OmniShareColors.LimeHeroBrush,
                        onClick = onOpenTransfer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Middle Wide Security & Link Card
            item {
                OmniShareCard(
                    borderColor = if (securityInfo != null) {
                        OmniShareColors.LimeBorder
                    } else {
                        OmniShareColors.GoldBorder
                    },
                    onClick = onOpenDiagnostics
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (linkInfo != null) {
                                    "Peer Link Ready ($transportStatus)"
                                } else {
                                    "${thisDevice?.name ?: "Local Phone"} Ready"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (linkInfo != null) {
                                    val info = linkInfo!!
                                    val role = if (info.isGroupOwner) "Group Owner" else "Group Client"
                                    "$role • ${info.groupOwnerAddress.hostAddress} • Wi-Fi P2P ${if (wifiEnabled) "ON" else "OFF"}"
                                } else {
                                    "Cert: $localShortFp • Tap Diagnostics or Pair QR"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                val sec = securityInfo
                                if (sec != null) {
                                    val pinLabel = if (sec.trustMode == TrustMode.FINGERPRINT_PINNED) {
                                        "${sec.tlsProtocol} PINNED"
                                    } else {
                                        sec.tlsProtocol
                                    }
                                    OmniShareStatusPill(text = pinLabel, isLime = true)
                                    OmniShareStatusPill(text = "SAS ${sec.shortAuthString}", isLime = false)
                                } else {
                                    OmniShareStatusPill(text = "TLS 1.3 READY", isLime = true)
                                    OmniShareStatusPill(text = "EC P-256", isLime = false)
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(OmniShareColors.LimeTintBg)
                                .border(1.dp, OmniShareColors.LimeBorder, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = "TLS Security",
                                tint = OmniShareColors.LimeSecondary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }

            // Secondary Quick Action Tiles: Pair via QR + Nearby Peers
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CompactUtilityTile(
                        title = "Pair via\nQR Code",
                        subtitle = "CameraX scan",
                        icon = Icons.Default.QrCodeScanner,
                        isLime = false,
                        onClick = onOpenPairing,
                        modifier = Modifier.weight(1f)
                    )
                    CompactUtilityTile(
                        title = "Nearby\nPeers",
                        subtitle = "${nearbyPeers.size} discovered",
                        icon = Icons.Default.WifiFind,
                        isLime = true,
                        onClick = onOpenDiscovery,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Live Progress Strip (shown when active/paused/verifying)
            if (progress.transferId.isNotBlank() &&
                (transferState == TransferState.TRANSFERRING ||
                    transferState == TransferState.PAUSED ||
                    transferState == TransferState.RESUMING ||
                    transferState == TransferState.VERIFYING)
            ) {
                item {
                    val fraction = if (progress.totalBytes > 0L) {
                        (progress.bytesTransferred.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    OmniShareCard(
                        cornerRadius = 18.dp,
                        onClick = onOpenTransfer
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${progress.fileName} • ${(fraction * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = String.format(Locale.US, "%.2f Mbps", progress.throughputMbps),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = OmniShareColors.LimeSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(MaterialTheme.colorScheme.outline)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(OmniShareColors.GoldLimeHorizontalBrush)
                            )
                        }
                    }
                }
            }

            // Recent Transfers Preview Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent transfers",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onOpenHistory) {
                        Text(
                            text = "View All (${recentTransfers.size})",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (recentTransfers.isEmpty()) {
                item {
                    OmniShareCard(cornerRadius = 18.dp) {
                        Text(
                            text = "No transfers yet. Tap Send Files or Pair via QR to start.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(recentTransfers.take(3), key = { it.transferId }) { item ->
                    val ext = item.fileName.substringAfterLast('.', "FILE").uppercase().take(4)
                    OmniShareCard(
                        cornerRadius = 18.dp,
                        onClick = onOpenHistory
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (item.direction == "SEND") OmniShareColors.GoldTintBg
                                        else OmniShareColors.LimeTintBg
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = ext,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (item.direction == "SEND") {
                                        OmniShareColors.GoldLightText
                                    } else {
                                        OmniShareColors.LimeLightText
                                    }
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${item.direction} • ${item.chunksCompleted}/${item.totalChunks} chunks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OmniShareStatusPill(
                                text = item.state,
                                isLime = item.state == TransferState.COMPLETED.name
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun HeroActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    brush: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(152.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(brush)
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(OmniShareColors.ObsidianBg.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = OmniShareColors.ObsidianBg,
                modifier = Modifier.size(25.dp)
            )
        }

        Column(modifier = Modifier.align(Alignment.BottomStart)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = OmniShareColors.ObsidianBg
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = OmniShareColors.ObsidianBg.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun CompactUtilityTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isLime: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OmniShareCard(
        modifier = modifier,
        cornerRadius = 20.dp,
        borderColor = if (isLime) OmniShareColors.LimeBorder else OmniShareColors.GoldBorder,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isLime) OmniShareColors.LimeTintBg else OmniShareColors.GoldTintBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isLime) OmniShareColors.LimeSecondary else OmniShareColors.GoldPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
