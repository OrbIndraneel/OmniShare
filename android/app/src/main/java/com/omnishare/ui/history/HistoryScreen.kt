package com.omnishare.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnishare.connection.session.OstpTransportStatus
import com.omnishare.core.common.TransferState
import com.omnishare.ui.theme.OmniShareCard
import com.omnishare.ui.theme.OmniShareColors
import com.omnishare.ui.theme.OmniShareStatusPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    onOpenTransfer: () -> Unit,
    vm: HistoryViewModel = viewModel()
) {
    val manifests by vm.manifests.collectAsState()
    val filter by vm.selectedFilter.collectAsState()
    val transportStatus by vm.transportStatus.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    val completedList = manifests.filter { it.state == TransferState.COMPLETED.name }
    val resumableList = manifests.filter {
        it.state == TransferState.INTERRUPTED.name ||
            it.state == TransferState.PAUSED.name ||
            it.state == TransferState.RESUMING.name
    }
    val completedBytes = completedList.sumOf { it.fileSize }
    val resumableBytes = resumableList.sumOf { it.fileSize }

    val filtered = manifests.filter { HistoryViewModel.matchesFilter(it, filter) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Folder Summary Cards matching Preview A Left Screen
        item {
            SummaryFolderCard(
                title = "Downloads / OmniShare",
                subtitle = "${completedList.size} verified files • ${formatSize(completedBytes)}",
                icon = Icons.Default.Folder,
                isLime = true
            )
        }

        item {
            SummaryFolderCard(
                title = "Resumable Queue",
                subtitle = "${resumableList.size} paused/interrupted manifests • ${formatSize(resumableBytes)}",
                icon = Icons.Default.Schedule,
                isLime = false
            )
        }

        item {
            Text(
                text = "Recent transfers",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                HistoryFilter.entries.forEach { option ->
                    FilterChip(
                        selected = (filter == option),
                        onClick = { vm.setFilter(option) },
                        label = { Text(option.label) }
                    )
                }
            }
        }

        statusMessage?.let { msg ->
            item {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                OmniShareCard(cornerRadius = 18.dp) {
                    Text(
                        text = "No transfers match '${filter.label}'.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filtered, key = { it.transferId }) { m ->
                val fraction = if (m.fileSize > 0L) {
                    (m.bytesTransferred.toFloat() / m.fileSize.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val ext = m.fileName.substringAfterLast('.', "FILE").uppercase().take(4)
                val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(m.updatedAt))

                OmniShareCard(cornerRadius = 20.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(
                                    if (m.direction == "SEND") OmniShareColors.GoldTintBg
                                    else OmniShareColors.LimeTintBg
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ext,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (m.direction == "SEND") {
                                    OmniShareColors.GoldLightText
                                } else {
                                    OmniShareColors.LimeLightText
                                }
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = m.fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${m.direction} • ${formatSize(m.fileSize)} • $dateStr",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OmniShareStatusPill(
                            text = m.state,
                            isLime = m.state == TransferState.COMPLETED.name
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.colorScheme.outline)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(OmniShareColors.GoldLimeHorizontalBrush)
                        )
                    }

                    Text(
                        text = "${(fraction * 100).toInt()}% • ${m.chunksCompleted}/${m.totalChunks} chunks (${m.chunkSize / 1024} KB) • SHA-256 ${m.expectedSha256.take(16)}...",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    m.savedLocation?.let { saved ->
                        Text(
                            text = "Saved: $saved",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val canResumeSend = m.direction == "SEND" &&
                            m.completedAt == null &&
                            m.state != TransferState.COMPLETED.name &&
                            m.state != TransferState.CANCELLED.name &&
                            transportStatus == OstpTransportStatus.SESSION_READY
                        if (canResumeSend) {
                            Button(onClick = { vm.resumeOutgoing(m, onOpenTransfer) }) {
                                Text("Resume Send")
                            }
                        }
                        TextButton(onClick = { vm.deleteManifest(m) }) {
                            Text("Remove", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

@Composable
private fun SummaryFolderCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isLime: Boolean
) {
    OmniShareCard(
        cornerRadius = 20.dp,
        borderColor = if (isLime) OmniShareColors.LimeBorder else OmniShareColors.GoldBorder
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isLime) OmniShareColors.LimeTintBg else OmniShareColors.GoldTintBg)
                    .border(
                        width = 1.dp,
                        color = if (isLime) OmniShareColors.LimeBorder else OmniShareColors.GoldBorder,
                        shape = RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isLime) OmniShareColors.LimeSecondary else OmniShareColors.GoldPrimary,
                    modifier = Modifier.size(23.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
