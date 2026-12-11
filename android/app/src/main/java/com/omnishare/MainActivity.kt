package com.omnishare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.omnishare.ui.discovery.WifiDirectPocScreen
import com.omnishare.ui.theme.OmniShareTheme
import com.omnishare.ui.transfer.TransferScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OmniShareTheme {
                OmniShareNavHost()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OmniShareNavHost() {
    val navController = rememberNavController()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "OmniShare",
                        fontWeight = FontWeight.Bold
                    )
                }
            )
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable("home") {
                HomeDashboardPlaceholder(
                    onOpenDiscovery = { navController.navigate("discovery") },
                    onOpenTransfer = { navController.navigate("transfer") },
                    onOpenDiagnostics = { navController.navigate("diagnostics") }
                )
            }
            composable("discovery") {
                WifiDirectPocScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTransfer = { navController.navigate("transfer") }
                )
            }
            composable("transfer") {
                TransferScreen(
                    onBack = { navController.popBackStack() },
                    onOpenDiscovery = { navController.navigate("discovery") }
                )
            }
            composable("diagnostics") {
                PhasePlaceholderScreen(
                    title = "Network Diagnostics (Phase 6/7)",
                    description = "Measured P2P link info, frequency band, and throughput telemetry will appear here once hardware benchmarks run.",
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

@Composable
private fun HomeDashboardPlaceholder(
    onOpenDiscovery: () -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Decentralized Offline P2P Transfer",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Phase 5 Security active: mutual TLS 1.3 with ephemeral EC P-256 certificates, SHA-256 pinning, SAS verification, replay protection, and resumable Room manifests.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onOpenDiscovery,
                modifier = Modifier.weight(1f)
            ) {
                Text("Wi-Fi Direct PoC")
            }
            Button(
                onClick = onOpenTransfer,
                modifier = Modifier.weight(1f)
            ) {
                Text("File Transfer")
            }
        }

        OutlinedButton(
            onClick = onOpenDiagnostics,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Diagnostics")
        }
    }
}

@Composable
private fun PhasePlaceholderScreen(
    title: String,
    description: String,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedButton(onClick = onBack) {
            Text("Back")
        }
    }
}
