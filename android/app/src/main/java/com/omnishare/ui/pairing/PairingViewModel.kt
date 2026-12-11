package com.omnishare.ui.pairing

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnishare.OmniShareApplication
import com.omnishare.discovery.qr.PairingQrCodec
import com.omnishare.discovery.qr.PairingQrPayload
import com.omnishare.discovery.qr.QrBitmapGenerator
import com.omnishare.transport.api.DiscoveredPeer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PairingViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as OmniShareApplication
    private val container = app.container
    private val qrCoordinator = container.qrPairingCoordinator
    private val ostpCoordinator = container.ostpCoordinator
    private val wifiDirect = container.wifiDirectTransport
    private val settingsRepo = container.settingsRepository

    val nearbyPeers: StateFlow<List<DiscoveredPeer>> = wifiDirect.peers
    val isPinnedConfigured: StateFlow<Boolean> = ostpCoordinator.isPinnedPeerConfigured

    private val _hasCameraPermission = MutableStateFlow(checkCameraPermission())
    val hasCameraPermission: StateFlow<Boolean> = _hasCameraPermission.asStateFlow()

    private val _localQrPayload = MutableStateFlow<PairingQrPayload?>(null)
    val localQrPayload: StateFlow<PairingQrPayload?> = _localQrPayload.asStateFlow()

    private val _localQrText = MutableStateFlow("")
    val localQrText: StateFlow<String> = _localQrText.asStateFlow()

    private val _localQrBitmap = MutableStateFlow<Bitmap?>(null)
    val localQrBitmap: StateFlow<Bitmap?> = _localQrBitmap.asStateFlow()

    private val _scannedPayload = MutableStateFlow<PairingQrPayload?>(null)
    val scannedPayload: StateFlow<PairingQrPayload?> = _scannedPayload.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    init {
        refreshLocalQr()
    }

    fun refreshCameraPermission() {
        _hasCameraPermission.value = checkCameraPermission()
    }

    private fun checkCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun refreshLocalQr(rotateIdentity: Boolean = false) {
        viewModelScope.launch(Dispatchers.Default) {
            if (rotateIdentity) {
                ostpCoordinator.rotateEphemeralIdentity()
            }
            val payload = qrCoordinator.buildLocalQrPayload(
                localDeviceId = container.localDeviceId,
                localDeviceName = container.localDeviceName
            )
            val encoded = PairingQrCodec.encode(payload)
            val bitmap = QrBitmapGenerator.generateBitmap(encoded, 600)
            _localQrPayload.value = payload
            _localQrText.value = encoded
            _localQrBitmap.value = bitmap
            if (rotateIdentity) {
                _statusMessage.value = "Rotated ephemeral EC P-256 certificate & QR token."
            }
        }
    }

    fun onQrTextDetected(rawText: String) {
        if (_scannedPayload.value != null) return
        val decoded = PairingQrCodec.decode(rawText)
        decoded.onSuccess { payload ->
            _scannedPayload.value = payload
            _statusMessage.value = "Decoded QR for ${payload.deviceName} (Cert ${payload.shortFingerprint()})"
        }.onFailure { err ->
            _statusMessage.value = "Ignored non-OmniShare or invalid QR: ${err.message}"
        }
    }

    fun decodeManualPairingString(rawText: String) {
        val decoded = PairingQrCodec.decode(rawText)
        decoded.onSuccess { payload ->
            _scannedPayload.value = payload
            _statusMessage.value = "Parsed pairing code for ${payload.deviceName}"
        }.onFailure { err ->
            _statusMessage.value = err.message ?: "Invalid pairing code"
        }
    }

    fun clearScannedPayload() {
        _scannedPayload.value = null
        _statusMessage.value = null
    }

    fun pinScannedPeerOnly() {
        val payload = _scannedPayload.value ?: return
        val encoded = PairingQrCodec.encode(payload)
        qrCoordinator.applyScannedPayloadPinOnly(encoded).onSuccess {
            _statusMessage.value = "Pinned ${payload.deviceName} cert & pairing token for next TLS 1.3 session."
        }.onFailure { err ->
            _statusMessage.value = err.message ?: "Failed to pin certificate"
        }
    }

    fun pinAndConnectOverWifiDirect(onConnectedNavigateTransfer: () -> Unit) {
        val payload = _scannedPayload.value ?: return
        val encoded = PairingQrCodec.encode(payload)
        _isConnecting.value = true
        _statusMessage.value = "Pinning cert & connecting to ${payload.deviceName}..."

        viewModelScope.launch {
            val result = qrCoordinator.pairAndConnectFromQr(
                rawQrText = encoded,
                discoveredPeers = nearbyPeers.value,
                preferredBand = settingsRepo.settings.value.preferredBand
            )
            _isConnecting.value = false
            result.onSuccess { res ->
                _statusMessage.value = if (res.linkEstablished != null) {
                    "Pinned & connected to ${payload.deviceName}!"
                } else {
                    "Certificate pinned! Connect peer in Wi-Fi Direct Discovery if not already grouped."
                }
                if (res.linkEstablished != null) {
                    onConnectedNavigateTransfer()
                }
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "QR pairing failed"
            }
        }
    }
}
