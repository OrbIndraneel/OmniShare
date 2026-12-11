package com.omnishare.core.security

import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedTrustManager

enum class TrustMode {
    FINGERPRINT_PINNED,
    SAS_OUT_OF_BAND
}

data class SecuritySessionInfo(
    val sessionId: String,
    val tlsProtocol: String,
    val cipherSuite: String,
    val localFingerprintHex: String,
    val peerFingerprintHex: String,
    val shortAuthString: String,
    val trustMode: TrustMode,
    val pairingTokenVerified: Boolean,
    val sasConfirmedByUser: Boolean = false,
    val expiresAtEpochMs: Long
) {
    fun shortLocalFingerprint(): String =
        localFingerprintHex.take(16).chunked(4).joinToString(":")

    fun shortPeerFingerprint(): String =
        peerFingerprintHex.take(16).chunked(4).joinToString(":")

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs >= expiresAtEpochMs
}

data class TlsUpgradeResult(
    val sslSocket: SSLSocket,
    val tlsProtocol: String,
    val cipherSuite: String,
    val peerFingerprintHex: String,
    val trustMode: TrustMode
)

/**
 * Upgrades connected P2P TCP sockets into mutual-authenticated TLS 1.3 sockets using
 * ephemeral EC P-256 certificates and SHA-256 certificate fingerprint pinning.
 */
object TlsSocketFactory {

    private const val PREFERRED_TLS_PROTOCOL = "TLSv1.3"
    private const val FALLBACK_TLS_PROTOCOL = "TLSv1.2"
    private val handshakeRandom = SecureRandom()

    fun upgradeServerSocket(
        rawSocket: Socket,
        localIdentity: EphemeralSessionIdentity,
        expectedPeerFingerprintHex: String? = null
    ): TlsUpgradeResult = upgradeSocket(
        rawSocket = rawSocket,
        localIdentity = localIdentity,
        isClient = false,
        expectedPeerFingerprintHex = expectedPeerFingerprintHex
    )

    fun upgradeClientSocket(
        rawSocket: Socket,
        localIdentity: EphemeralSessionIdentity,
        expectedPeerFingerprintHex: String? = null
    ): TlsUpgradeResult = upgradeSocket(
        rawSocket = rawSocket,
        localIdentity = localIdentity,
        isClient = true,
        expectedPeerFingerprintHex = expectedPeerFingerprintHex
    )

    private fun upgradeSocket(
        rawSocket: Socket,
        localIdentity: EphemeralSessionIdentity,
        isClient: Boolean,
        expectedPeerFingerprintHex: String?
    ): TlsUpgradeResult {
        require(!localIdentity.isWiped) { "Cannot establish TLS with wiped ephemeral identity" }
        val normalizedExpectedPin = expectedPeerFingerprintHex
            ?.takeIf { it.isNotBlank() }
            ?.let { EphemeralSessionIdentity.normalizeFingerprintHex(it) }

        val trustManager = EphemeralPinningTrustManager(normalizedExpectedPin)
        val sslContext = createSslContext(localIdentity, trustManager)

        val peerHost = rawSocket.inetAddress?.hostAddress ?: "127.0.0.1"
        val sslSocket = sslContext.socketFactory.createSocket(
            rawSocket,
            peerHost,
            rawSocket.port,
            false
        ) as SSLSocket

        sslSocket.useClientMode = isClient
        if (!isClient) {
            // Mutual TLS ensures the client also proves possession of its ephemeral keypair
            sslSocket.needClientAuth = true
        }
        configureProtocolPreference(sslSocket)

        try {
            sslSocket.startHandshake()
            val session = sslSocket.session
            val peerCerts = session.peerCertificates
            if (peerCerts.isNullOrEmpty() || peerCerts[0] !is X509Certificate) {
                throw IOException("Peer did not present a valid X.509 certificate during TLS handshake")
            }
            val peerCert = peerCerts[0] as X509Certificate
            val peerFp = EphemeralSessionIdentity.certificateSha256Hex(peerCert)

            // Defense-in-depth double check after handshake completion
            if (normalizedExpectedPin != null) {
                val expectedBytes = hexToBytes(normalizedExpectedPin)
                val actualBytes = EphemeralSessionIdentity.certificateSha256Bytes(peerCert)
                if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                    throw IOException("Pinned certificate fingerprint mismatch after TLS handshake")
                }
            }

            return TlsUpgradeResult(
                sslSocket = sslSocket,
                tlsProtocol = session.protocol ?: "unknown",
                cipherSuite = session.cipherSuite ?: "unknown",
                peerFingerprintHex = peerFp,
                trustMode = if (normalizedExpectedPin != null) {
                    TrustMode.FINGERPRINT_PINNED
                } else {
                    TrustMode.SAS_OUT_OF_BAND
                }
            )
        } catch (e: Exception) {
            runCatching { sslSocket.close() }
            throw if (e is IOException) e else IOException("TLS handshake failed: ${e.message}", e)
        }
    }

    private fun createSslContext(
        identity: EphemeralSessionIdentity,
        trustManager: EphemeralPinningTrustManager
    ): SSLContext {
        val tempPassword = CharArray(24).also { chars ->
            val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
            for (i in chars.indices) {
                chars[i] = alphabet[handshakeRandom.nextInt(alphabet.length)]
            }
        }
        return try {
            val keyStore = identity.buildKeyStore(tempPassword)
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(keyStore, tempPassword)
            }
            val ctx = runCatching { SSLContext.getInstance(PREFERRED_TLS_PROTOCOL) }
                .getOrElse { SSLContext.getInstance("TLS") }
            ctx.init(kmf.keyManagers, arrayOf(trustManager), handshakeRandom)
            ctx
        } finally {
            tempPassword.fill('\u0000')
        }
    }

    private fun configureProtocolPreference(sslSocket: SSLSocket) {
        val supported = sslSocket.supportedProtocols.toSet()
        when {
            PREFERRED_TLS_PROTOCOL in supported -> {
                sslSocket.enabledProtocols = arrayOf(PREFERRED_TLS_PROTOCOL)
            }
            FALLBACK_TLS_PROTOCOL in supported -> {
                sslSocket.enabledProtocols = arrayOf(FALLBACK_TLS_PROTOCOL)
            }
        }
        if (sslSocket.useClientMode) {
            runCatching {
                val params = sslSocket.sslParameters
                params.serverNames = listOf(SNIHostName("omnishare.local"))
                sslSocket.sslParameters = params
            }
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' }) {
            "SHA-256 fingerprint must be 64 hex characters"
        }
        return ByteArray(32) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    /**
     * Trust manager that verifies ephemeral self-signed X.509 validity + self-signature,
     * and enforces strict constant-time SHA-256 fingerprint pinning when an out-of-band
     * pin is configured. Never trusts peer MACs, IPs, or Wi-Fi group names.
     */
    private class EphemeralPinningTrustManager(
        private val expectedSha256Hex: String?
    ) : X509ExtendedTrustManager() {

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            verifyChain(chain)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            verifyChain(chain)
        }

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            socket: Socket?
        ) {
            verifyChain(chain)
        }

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            socket: Socket?
        ) {
            verifyChain(chain)
        }

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            engine: SSLEngine?
        ) {
            verifyChain(chain)
        }

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            engine: SSLEngine?
        ) {
            verifyChain(chain)
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

        private fun verifyChain(chain: Array<out X509Certificate>?) {
            if (chain.isNullOrEmpty()) {
                throw CertificateException("Empty peer certificate chain")
            }
            val leaf = chain[0]
            try {
                leaf.checkValidity()
                // Verify proof-of-possession signature on the self-signed ephemeral cert
                leaf.verify(leaf.publicKey)
            } catch (e: Exception) {
                throw CertificateException("Invalid peer ephemeral certificate: ${e.message}", e)
            }

            if (expectedSha256Hex != null) {
                val expectedBytes = hexToBytes(expectedSha256Hex)
                val actualBytes = EphemeralSessionIdentity.certificateSha256Bytes(leaf)
                if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                    val actualHex = EphemeralSessionIdentity.certificateSha256Hex(leaf)
                    throw CertificateException(
                        "Peer certificate fingerprint mismatch: expected=$expectedSha256Hex actual=$actualHex"
                    )
                }
            }
        }
    }
}
