package com.omnishare.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnishare.data.repository.ThemeMode
import com.omnishare.transport.api.PreferredBand
import com.omnishare.ui.theme.OmniShareCard
import com.omnishare.ui.theme.OmniShareColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: SettingsViewModel = viewModel()
) {
    val settings by vm.settings.collectAsState()
    val stagingBytes by vm.stagingBytes.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    val chunkOptions = listOf(
        64 * 1024 to "64 KB",
        256 * 1024 to "256 KB",
        512 * 1024 to "512 KB",
        1024 * 1024 to "1 MB"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniShareCard(borderColor = OmniShareColors.GoldBorder) {
                Text("Appearance Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { vm.setThemeMode(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        }

        item {
            OmniShareCard(borderColor = OmniShareColors.LimeBorder) {
                Text("Preferred Wi-Fi Direct Band", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        PreferredBand.AUTO to "Auto",
                        PreferredBand.BAND_2_4_GHZ to "2.4 GHz (Range)",
                        PreferredBand.BAND_5_GHZ to "5 GHz (Speed)"
                    ).forEach { (band, label) ->
                        FilterChip(
                            selected = settings.preferredBand == band,
                            onClick = { vm.setPreferredBand(band) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        item {
            OmniShareCard {
                Text("Preferred OSTP Chunk Size", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    chunkOptions.forEach { (bytes, label) ->
                        FilterChip(
                            selected = settings.preferredChunkSizeBytes == bytes,
                            onClick = { vm.setPreferredChunkSizeBytes(bytes) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        item {
            OmniShareCard(borderColor = OmniShareColors.GoldBorder) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Require QR Certificate Pin",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Block file sends unless peer certificate SHA-256 was pinned via QR or Pairing Token.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.requireStrictQrPin,
                        onCheckedChange = { vm.setRequireStrictQrPin(it) }
                    )
                }
            }
        }

        item {
            OmniShareCard {
                Text("Temporary .part Cache", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "Current staging usage: ${String.format(Locale.US, "%.1f KB", stagingBytes / 1024.0)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
                OutlinedButton(onClick = { vm.clearTempStagingFiles() }) {
                    Text("Clear Temp Staging Files")
                }
            }
        }

        statusMessage?.let { msg ->
            item {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}
