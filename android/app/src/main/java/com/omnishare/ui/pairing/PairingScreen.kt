package com.omnishare.ui.pairing

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnishare.connection.pairing.QrPairingCoordinator
import com.omnishare.discovery.qr.CameraXQrAnalyzer
import com.omnishare.ui.theme.OmniShareCard
import com.omnishare.ui.theme.OmniShareColors
import com.omnishare.ui.theme.OmniShareGradientButton
import com.omnishare.ui.theme.OmniShareStatusPill
import java.util.concurrent.Executors

@Composable
fun PairingScreen(
    onOpenTransfer: () -> Unit,
    onOpenDiscovery: () -> Unit,
    vm: PairingViewModel = viewModel()
) {
    val hasCameraPerm by vm.hasCameraPermission.collectAsState()
    val localPayload by vm.localQrPayload.collectAsState()
    val localQrText by vm.localQrText.collectAsState()
    val localBitmap by vm.localQrBitmap.collectAsState()
    val scannedPayload by vm.scannedPayload.collectAsState()
    val nearbyPeers by vm.nearbyPeers.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()
    val isConnecting by vm.isConnecting.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var manualInput by remember { mutableStateOf("") }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        vm.refreshCameraPermission()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clip(RoundedCornerShape(16.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("My Pairing QR", fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        vm.refreshCameraPermission()
                    },
                    text = { Text("Scan Peer QR", fontWeight = FontWeight.Bold) }
                )
            }
        }

        if (selectedTab == 0) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OmniShareStatusPill(text = "EC P-256 EPHEMERAL KEYPAIR", isLime = false)

                    localBitmap?.let { bmp ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.5.dp, OmniShareColors.GoldBorder, RoundedCornerShape(28.dp))
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .padding(10.dp)
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "OmniShare Pairing QR",
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    localPayload?.let { p ->
                        OmniShareCard(
                            cornerRadius = 18.dp,
                            borderColor = OmniShareColors.LimeBorder,
                            containerColor = OmniShareColors.LimeTintBg
                        ) {
                            Text(
                                text = "Cert SHA-256 Pin Ready",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = OmniShareColors.LimeLightText
                            )
                            Text(
                                text = "${p.shortFingerprint()}... • Token: ${p.pairingToken.take(10)}...",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        OmniShareCard(
                            cornerRadius = 18.dp,
                            borderColor = OmniShareColors.GoldBorder
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = p.deviceName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Port ${p.ostpPort} • P2P: ${p.p2pAddress ?: "Auto-discover"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (localQrText.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(localQrText))
                                        }
                                    }
                                ) {
                                    Text("Copy")
                                }
                            }
                        }
                    }

                    OmniShareGradientButton(
                        text = "Rotate Ephemeral Keys & Refresh QR",
                        onClick = { vm.refreshLocalQr(rotateIdentity = true) }
                    )
                }
            }
        } else {
            item {
                if (!hasCameraPerm) {
                    OmniShareCard(borderColor = OmniShareColors.GoldBorder) {
                        Text(
                            text = "Camera Permission Needed",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Grant camera access to scan the peer phone's ephemeral Pairing QR code via CameraX.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OmniShareGradientButton(
                            text = "Grant Camera Permission",
                            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
                        )
                    }
                } else if (scannedPayload == null) {
                    OmniShareCard(borderColor = OmniShareColors.GoldBorder) {
                        Text(
                            text = "Point Camera at Peer Pairing QR",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        CameraQrScannerPreview(
                            onQrDecoded = { vm.onQrTextDetected(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(270.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }
                }
            }

            scannedPayload?.let { scanned ->
                val matchedPeer = QrPairingCoordinator.findMatchingPeer(scanned, nearbyPeers)
                item {
                    OmniShareCard(
                        borderColor = OmniShareColors.LimeBorder,
                        containerColor = OmniShareColors.LimeTintBg
                    ) {
                        Text(
                            text = "Scanned Peer: ${scanned.deviceName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OmniShareColors.LimeLightText
                        )
                        Text(
                            text = "Cert Pin: ${scanned.shortFingerprint()}...",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = if (matchedPeer != null) {
                                "Matched Wi-Fi Direct peer: ${matchedPeer.name} (${matchedPeer.id})"
                            } else {
                                "Not yet discovered in Wi-Fi scan. Apply pin now & connect via Nearby Peers."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.pinAndConnectOverWifiDirect(onOpenTransfer) },
                                enabled = !isConnecting
                            ) {
                                Text(if (matchedPeer != null) "Pin & Connect" else "Apply Pin")
                            }
                            OutlinedButton(onClick = { vm.pinScannedPeerOnly() }) {
                                Text("Pin Only")
                            }
                            OutlinedButton(onClick = { vm.clearScannedPayload() }) {
                                Text("Rescan")
                            }
                        }
                        if (matchedPeer == null) {
                            OutlinedButton(onClick = onOpenDiscovery) {
                                Text("Open Nearby Peers")
                            }
                        }
                    }
                }
            }

            item {
                OmniShareCard {
                    Text(
                        text = "Manual Pairing Code Fallback",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it },
                        label = { Text("Paste OMNISHARE1|... code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OmniShareGradientButton(
                        text = "Verify Pairing Code",
                        onClick = { vm.decodeManualPairingString(manualInput) },
                        enabled = manualInput.isNotBlank()
                    )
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

@Composable
private fun CameraQrScannerPreview(
    onQrDecoded: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            runCatching {
                val provider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .apply {
                        setAnalyzer(analysisExecutor, CameraXQrAnalyzer(onQrDecoded))
                    }
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { cameraProviderFuture.get().unbindAll() }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
