package com.omnishare.discovery.qr

import com.omnishare.core.security.EphemeralSessionIdentity
import com.omnishare.transfer.protocol.OstpConnectionSession
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class PairingQrPayload(
    val version: Int = 1,
    val deviceId: String,
    val deviceName: String,
    val p2pAddress: String?,
    val ostpPort: Int = OstpConnectionSession.DEFAULT_OSTP_PORT,
    val certSha256Hex: String,
    val pairingToken: String,
    val expiresAtEpochMs: Long
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs >= expiresAtEpochMs

    fun shortFingerprint(): String =
        certSha256Hex.take(16).chunked(4).joinToString(":")
}

/**
 * Compact, self-validating Version-1 QR pairing payload codec.
 * Format:
 * OMNISHARE1|<deviceId>|<urlEncodedName>|<p2pAddrOrDash>|<port>|<certSha256Hex>|<pairingToken>|<expiresAtEpochMs>
 *
 * Uses pure JDK/Kotlin primitives without android.org.json so it runs cleanly in JVM unit tests.
 */
object PairingQrCodec {

    private const val HEADER_V1 = "OMNISHARE1"
    private val HEX_64_REGEX = Regex("^[0-9a-f]{64}$")

    fun encode(payload: PairingQrPayload): String {
        require(payload.version == 1) { "Unsupported pairing QR version: ${payload.version}" }
        val normalizedFp = EphemeralSessionIdentity.normalizeFingerprintHex(payload.certSha256Hex)
        require(HEX_64_REGEX.matches(normalizedFp)) {
            "certSha256Hex must be 64 hex characters"
        }
        require(payload.deviceId.isNotBlank() && !payload.deviceId.contains('|')) {
            "Invalid deviceId"
        }
        require(payload.ostpPort in 1..65535) { "Invalid OSTP port: ${payload.ostpPort}" }
        require(payload.pairingToken.isNotBlank() && !payload.pairingToken.contains('|')) {
            "Invalid pairingToken"
        }

        val encName = URLEncoder.encode(payload.deviceName.ifBlank { "OmniShare" }, StandardCharsets.UTF_8.name())
        val encAddr = payload.p2pAddress?.takeIf { it.isNotBlank() }?.let {
            URLEncoder.encode(it, StandardCharsets.UTF_8.name())
        } ?: "-"

        return listOf(
            HEADER_V1,
            payload.deviceId.trim(),
            encName,
            encAddr,
            payload.ostpPort.toString(),
            normalizedFp,
            payload.pairingToken.trim(),
            payload.expiresAtEpochMs.toString()
        ).joinToString("|")
    }

    fun decode(raw: String, nowMs: Long = System.currentTimeMillis()): Result<PairingQrPayload> = runCatching {
        val parts = raw.trim().split("|")
        require(parts.size == 8 && parts[0] == HEADER_V1) {
            "Not a valid OmniShare pairing QR code"
        }
        val deviceId = parts[1].also { require(it.isNotBlank()) { "Missing deviceId" } }
        val deviceName = URLDecoder.decode(parts[2], StandardCharsets.UTF_8.name())
            .ifBlank { "OmniShare Peer" }
        val addrDecoded = if (parts[3] == "-") null else URLDecoder.decode(parts[3], StandardCharsets.UTF_8.name())
        val port = parts[4].toIntOrNull()?.takeIf { it in 1..65535 }
            ?: throw IllegalArgumentException("Invalid OSTP port in pairing QR")
        val certSha = EphemeralSessionIdentity.normalizeFingerprintHex(parts[5])
        require(HEX_64_REGEX.matches(certSha)) { "Invalid certificate SHA-256 in pairing QR" }
        val token = parts[6].also { require(it.isNotBlank()) { "Missing pairing token" } }
        val expiresAt = parts[7].toLongOrNull()
            ?: throw IllegalArgumentException("Invalid expiry timestamp in pairing QR")
        require(nowMs < expiresAt) { "Pairing QR has expired; ask peer to refresh QR" }

        PairingQrPayload(
            version = 1,
            deviceId = deviceId,
            deviceName = deviceName,
            p2pAddress = addrDecoded,
            ostpPort = port,
            certSha256Hex = certSha,
            pairingToken = token,
            expiresAtEpochMs = expiresAt
        )
    }
}
