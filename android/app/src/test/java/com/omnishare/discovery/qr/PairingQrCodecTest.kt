package com.omnishare.discovery.qr

import com.omnishare.connection.pairing.QrPairingCoordinator
import com.omnishare.core.security.EphemeralSessionIdentity
import com.omnishare.transport.api.DiscoveredPeer
import com.omnishare.transport.api.TransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingQrCodecTest {

    @Test
    fun `encodes and decodes PairingQrPayload round-trip preserving special chars, MAC, and pin`() {
        val id = EphemeralSessionIdentity.generate("Galaxy S24")
        val now = 1_700_000_000_000L
        val payload = PairingQrPayload(
            version = 1,
            deviceId = "dev-99a1",
            deviceName = "Indraneel's Pixel & Lab",
            p2pAddress = "aa:bb:cc:dd:ee:ff",
            ostpPort = 8989,
            certSha256Hex = id.sha256FingerprintHex.uppercase(),
            pairingToken = id.pairingToken,
            expiresAtEpochMs = now + 600_000L
        )

        val encoded = PairingQrCodec.encode(payload)
        assertTrue(encoded.startsWith("OMNISHARE1|"))

        val decoded = PairingQrCodec.decode(encoded, nowMs = now).getOrThrow()
        assertEquals("dev-99a1", decoded.deviceId)
        assertEquals("Indraneel's Pixel & Lab", decoded.deviceName)
        assertEquals("aa:bb:cc:dd:ee:ff", decoded.p2pAddress)
        assertEquals(8989, decoded.ostpPort)
        assertEquals(id.sha256FingerprintHex, decoded.certSha256Hex)
        assertEquals(id.pairingToken, decoded.pairingToken)
        id.wipe()
    }

    @Test
    fun `rejects expired or malformed pairing QR strings`() {
        val id = EphemeralSessionIdentity.generate("Peer")
        val expired = PairingQrPayload(
            deviceId = "d1",
            deviceName = "Peer",
            p2pAddress = null,
            certSha256Hex = id.sha256FingerprintHex,
            pairingToken = id.pairingToken,
            expiresAtEpochMs = 1_000L
        )
        val encodedExpired = PairingQrCodec.encode(expired)
        assertTrue(PairingQrCodec.decode(encodedExpired, nowMs = 2_000L).isFailure)
        assertTrue(PairingQrCodec.decode("RANDOM_TEXT_NOT_OMNISHARE").isFailure)
        assertTrue(PairingQrCodec.decode("OMNISHARE1|a|b|c|badport|deadbeef|tok|9999999999999").isFailure)
        id.wipe()
    }

    @Test
    fun `generates ZXing QR matrix and matches peer by MAC or device name`() {
        val id = EphemeralSessionIdentity.generate("Receiver")
        val payload = PairingQrPayload(
            deviceId = "rx-1",
            deviceName = "Samsung A26",
            p2pAddress = "12:34:56:78:9a:bc",
            certSha256Hex = id.sha256FingerprintHex,
            pairingToken = id.pairingToken,
            expiresAtEpochMs = System.currentTimeMillis() + 300_000L
        )
        val encoded = PairingQrCodec.encode(payload)
        val matrix = QrBitmapGenerator.generateMatrix(encoded, sizePx = 256)
        assertEquals(matrix.width, matrix.height)
        assertTrue(matrix.width >= 256)
        assertTrue(matrix.darkModules.any { it })
        assertTrue(matrix.darkModules.any { !it })

        val peers = listOf(
            DiscoveredPeer("00:11:22:33:44:55", "Other Phone", TransportType.WIFI_DIRECT),
            DiscoveredPeer("12:34:56:78:9A:BC", "Samsung A26 Renamed", TransportType.WIFI_DIRECT)
        )
        val matched = QrPairingCoordinator.findMatchingPeer(payload, peers)
        assertEquals("12:34:56:78:9A:BC", matched?.id)

        val nameFallback = payload.copy(p2pAddress = null)
        assertNull(QrPairingCoordinator.findMatchingPeer(nameFallback, peers))
        assertEquals(
            "00:11:22:33:44:55",
            QrPairingCoordinator.findMatchingPeer(payload.copy(p2pAddress = null, deviceName = "Other Phone"), peers)?.id
        )
        id.wipe()
    }
}
