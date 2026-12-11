package com.omnishare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.omnishare.data.repository.ThemeMode
import com.omnishare.ui.diagnostics.DiagnosticsScreen
import com.omnishare.ui.discovery.WifiDirectPocScreen
import com.omnishare.ui.history.HistoryScreen
import com.omnishare.ui.home.HomeScreen
import com.omnishare.ui.pairing.PairingScreen
import com.omnishare.ui.settings.SettingsScreen
import com.omnishare.ui.theme.OmniShareColors
import com.omnishare.ui.theme.OmniShareIconPillButton
import com.omnishare.ui.theme.OmniShareTheme
import com.omnishare.ui.transfer.TransferScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsRepo = (application as OmniShareApplication).container.settingsRepository
        setContent {
            val settings by settingsRepo.settings.collectAsState()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            OmniShareTheme(darkTheme = darkTheme) {
                OmniShareNavHost(isDarkTheme = darkTheme)
            }
        }
    }
}

@Composable
fun OmniShareNavHost(isDarkTheme: Boolean = true) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"

    fun navigateTopLevel(route: String) {
        if (currentRoute != route) {
            navController.navigate(route) {
                popUpTo("home") { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val topTitle = when (currentRoute) {
        "home" -> "OFFLINE DIRECT LINK"
        "discovery" -> "Nearby Peers"
        "pairing" -> "QR Security Pair"
        "transfer" -> "Transfer"
        "history" -> "My Transfers"
        "diagnostics" -> "Radio & Link"
        "settings" -> "Settings"
        else -> "OmniShare"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isDarkTheme) {
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF17140B),
                            OmniShareColors.ObsidianBg,
                            Color(0xFF0C100B)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.background
                        )
                    )
                }
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                OmniShareTopHeader(
                    title = topTitle,
                    isHome = currentRoute == "home",
                    onBack = { navController.popBackStack() },
                    onOpenDiscovery = { navigateTopLevel("discovery") },
                    onOpenPairing = { navigateTopLevel("pairing") },
                    onOpenDiagnostics = { navigateTopLevel("diagnostics") },
                    onOpenSettings = { navigateTopLevel("settings") }
                )
            },
            bottomBar = {
                FloatingBottomDock(
                    currentRoute = currentRoute,
                    onHome = { navigateTopLevel("home") },
                    onQuickTransfer = { navigateTopLevel("transfer") },
                    onFiles = { navigateTopLevel("history") }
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
                    HomeScreen(
                        onOpenDiscovery = { navigateTopLevel("discovery") },
                        onOpenPairing = { navigateTopLevel("pairing") },
                        onOpenTransfer = { navigateTopLevel("transfer") },
                        onOpenHistory = { navigateTopLevel("history") },
                        onOpenDiagnostics = { navigateTopLevel("diagnostics") }
                    )
                }
                composable("discovery") {
                    WifiDirectPocScreen(
                        onOpenTransfer = { navigateTopLevel("transfer") }
                    )
                }
                composable("pairing") {
                    PairingScreen(
                        onOpenTransfer = { navigateTopLevel("transfer") },
                        onOpenDiscovery = { navigateTopLevel("discovery") }
                    )
                }
                composable("transfer") {
                    TransferScreen(
                        onOpenDiscovery = { navigateTopLevel("discovery") }
                    )
                }
                composable("history") {
                    HistoryScreen(
                        onOpenTransfer = { navigateTopLevel("transfer") }
                    )
                }
                composable("diagnostics") {
                    DiagnosticsScreen()
                }
                composable("settings") {
                    SettingsScreen()
                }
            }
        }
    }
}

@Composable
private fun OmniShareTopHeader(
    title: String,
    isHome: Boolean,
    onBack: () -> Unit,
    onOpenDiscovery: () -> Unit,
    onOpenPairing: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (isHome) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OmniShareIconPillButton(
                    icon = Icons.Default.WifiFind,
                    contentDescription = "Wi-Fi Direct Discovery",
                    onClick = onOpenDiscovery
                )
                OmniShareIconPillButton(
                    icon = Icons.Default.QrCodeScanner,
                    contentDescription = "QR Pairing",
                    onClick = onOpenPairing
                )
            }
        } else {
            OmniShareIconPillButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack
            )
        }

        if (isHome) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary
            )
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OmniShareIconPillButton(
                icon = Icons.Default.Info,
                contentDescription = "Diagnostics",
                onClick = onOpenDiagnostics
            )
            OmniShareIconPillButton(
                icon = Icons.Default.Settings,
                contentDescription = "Settings",
                onClick = onOpenSettings
            )
        }
    }
}

@Composable
private fun FloatingBottomDock(
    currentRoute: String,
    onHome: () -> Unit,
    onQuickTransfer: () -> Unit,
    onFiles: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockNavItem(
                    icon = Icons.Default.Home,
                    label = "Home",
                    selected = currentRoute == "home",
                    selectedColor = MaterialTheme.colorScheme.primary,
                    onClick = onHome
                )
                Box(modifier = Modifier.size(54.dp))
                DockNavItem(
                    icon = Icons.Default.Folder,
                    label = "Files",
                    selected = currentRoute == "history",
                    selectedColor = MaterialTheme.colorScheme.secondary,
                    onClick = onFiles
                )
            }
        }

        // Raised Central Circular Quick Transfer (+) FAB matching Preview A
        Box(
            modifier = Modifier
                .offset(y = (-14).dp)
                .size(56.dp)
                .shadow(12.dp, CircleShape)
                .clip(CircleShape)
                .background(OmniShareColors.GoldLimeHorizontalBrush)
                .border(3.dp, MaterialTheme.colorScheme.background, CircleShape)
                .clickable(onClick = onQuickTransfer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Send or Receive Transfer",
                tint = OmniShareColors.ObsidianBg,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun DockNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    selectedColor: Color,
    onClick: () -> Unit
) {
    val tint = if (selected) selectedColor else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint
        )
    }
}
