package com.omnishare.connection.pairing

import com.omnishare.connection.session.OstpTransferCoordinator
import com.omnishare.discovery.qr.PairingQrCodec
import com.omnishare.discovery.qr.PairingQrPayload
import com.omnishare.transport.api.ConnectionConfig
import com.omnishare.transport.api.DiscoveredPeer
import com.omnishare.transport.api.LinkInfo
import com.omnishare.transport.api.PreferredBand
import com.omnishare.transport.wifidirect.WifiDirectTransport

data class QrPairApplicationResult(
    val payload: PairingQrPayload,
    val matchedPeer: DiscoveredPeer?,
    val linkEstablished: LinkInfo?
)

/**
 * Coordinates CameraX QR / manual pairing payloads with [OstpTransferCoordinator] certificate
 * pinning and optional [WifiDirectTransport] peer connection.
 */
class QrPairingCoordinator(
    private val wifiDirectTransport: WifiDirectTransport,
    private val ostpCoordinator: OstpTransferCoordinator
) {
    fun buildLocalQrPayload(
        localDeviceId: String,
        localDeviceName: String
    ): PairingQrPayload {
        val thisPeer = wifiDirectTransport.thisDevice.value
        val validMac = thisPeer?.id?.takeIf { it.contains(":") && it != "02:00:00:00:00:00" }
        return PairingQrPayload(
            version = 1,
            deviceId = localDeviceId,
            deviceName = localDeviceName,
            p2pAddress = validMac,
            certSha256Hex = ostpCoordinator.localFingerprintHex.value,
            pairingToken = ostpCoordinator.localPairingToken.value,
            expiresAtEpochMs = ostpCoordinator.localExpiresAtEpochMs.value
        )
    }

    fun applyScannedPayloadPinOnly(rawQrText: String): Result<PairingQrPayload> {
        val decoded = PairingQrCodec.decode(rawQrText)
        return decoded.onSuccess { payload ->
            ostpCoordinator.updatePairingSecurityConfig(
                expectedFingerprint = payload.certSha256Hex,
                pairingSecret = payload.pairingToken
            )
            ostpCoordinator.reconnectWithCurrentLink()
        }
    }

    suspend fun pairAndConnectFromQr(
        rawQrText: String,
        discoveredPeers: List<DiscoveredPeer>,
        preferredBand: PreferredBand
    ): Result<QrPairApplicationResult> {
        val payload = PairingQrCodec.decode(rawQrText).getOrElse { return Result.failure(it) }

        ostpCoordinator.updatePairingSecurityConfig(
            expectedFingerprint = payload.certSha256Hex,
            pairingSecret = payload.pairingToken
        )

        val matchedPeer = findMatchingPeer(payload, discoveredPeers)
        if (matchedPeer != null) {
            val connectRes = wifiDirectTransport.connect(
                peer = matchedPeer,
                config = ConnectionConfig(preferredBand = preferredBand)
            )
            if (connectRes.isFailure) {
                return Result.failure(connectRes.exceptionOrNull() ?: IllegalStateException("Wi-Fi Direct connect failed"))
            }
            ostpCoordinator.refreshFromCurrentTransport()
            return Result.success(
                QrPairApplicationResult(
                    payload = payload,
                    matchedPeer = matchedPeer,
                    linkEstablished = connectRes.getOrNull()
                )
            )
        }

        // If already connected over Wi-Fi Direct, reconnect TLS 1.3 immediately with the new pin
        ostpCoordinator.reconnectWithCurrentLink()
        return Result.success(
            QrPairApplicationResult(
                payload = payload,
                matchedPeer = null,
                linkEstablished = wifiDirectTransport.getConnectionInfo()
            )
        )
    }

    companion object {
        fun findMatchingPeer(
            payload: PairingQrPayload,
            peers: List<DiscoveredPeer>
        ): DiscoveredPeer? {
            if (!payload.p2pAddress.isNullOrBlank()) {
                peers.firstOrNull { it.id.equals(payload.p2pAddress, ignoreCase = true) }?.let { return it }
            }
            return peers.firstOrNull { it.name.equals(payload.deviceName, ignoreCase = true) }
        }
    }
}
