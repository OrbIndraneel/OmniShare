package com.omnishare.core.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Ephemeral per-session EC P-256 identity and self-signed X.509 v3 certificate.
 * Eliminates hardcoded keys and removes any reliance on MAC/IP/group names for identity.
 */
class EphemeralSessionIdentity private constructor(
    val keyPair: KeyPair,
    val certificate: X509Certificate,
    val sha256FingerprintHex: String,
    val pairingToken: String,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long
) {
    @Volatile
    var isWiped: Boolean = false
        private set

    fun buildKeyStore(password: CharArray): KeyStore {
        check(!isWiped) { "Ephemeral session identity has been wiped" }
        return KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry(
                "omnishare-ephemeral",
                keyPair.private,
                password,
                arrayOf(certificate)
            )
        }
    }

    fun shortFingerprint(): String =
        sha256FingerprintHex.take(16).chunked(4).joinToString(":")

    fun computePairingProofHex(
        sessionId: String,
        peerFingerprintHex: String,
        sharedPairingToken: String
    ): String = computeHmacSha256Hex(
        secret = sharedPairingToken,
        message = "$sessionId|${sha256FingerprintHex.lowercase()}|${peerFingerprintHex.lowercase()}"
    )

    fun wipe() {
        isWiped = true
        runCatching { keyPair.private.destroy() }
    }

    companion object {
        private val random = SecureRandom()
        const val DEFAULT_IDENTITY_TTL_MS: Long = 4 * 60 * 60 * 1000L // 4 hours

        fun generate(
            commonName: String = "OmniShare-Session",
            ttlMs: Long = DEFAULT_IDENTITY_TTL_MS
        ): EphemeralSessionIdentity {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"), random)
            val keyPair = kpg.generateKeyPair()

            val nowMs = System.currentTimeMillis()
            // Allow 60 seconds backward skew for peer clock variance
            val notBefore = Date(nowMs - 60_000L)
            val expiresAt = nowMs + ttlMs
            val notAfter = Date(expiresAt)

            val certDer = Asn1X509Builder.buildSelfSignedEcP256Cert(
                keyPair = keyPair,
                commonName = commonName,
                notBefore = notBefore,
                notAfter = notAfter,
                random = random
            )
            val cf = CertificateFactory.getInstance("X.509")
            val cert = cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
            val fp = certificateSha256Hex(cert)
            val tokenBytes = ByteArray(16).also { random.nextBytes(it) }
            val pairingToken = tokenBytes.joinToString("") { "%02x".format(it) }.uppercase()

            return EphemeralSessionIdentity(
                keyPair = keyPair,
                certificate = cert,
                sha256FingerprintHex = fp,
                pairingToken = pairingToken,
                createdAtEpochMs = nowMs,
                expiresAtEpochMs = expiresAt
            )
        }

        fun generateSessionIdHex(): String {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun generateNonceLong(): Long = random.nextLong()

        fun certificateSha256Bytes(cert: X509Certificate): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded)

        fun certificateSha256Hex(cert: X509Certificate): String =
            certificateSha256Bytes(cert).joinToString("") { "%02x".format(it) }

        fun normalizeFingerprintHex(raw: String): String =
            raw.trim().replace(":", "").replace(" ", "").lowercase()

        /**
         * Computes a symmetric 6-digit Short Authentication String (SAS) shown as "XXX-XXX"
         * bound to both peer certificates and both protocol nonces.
         */
        fun computeShortAuthString(
            localFingerprintHex: String,
            peerFingerprintHex: String,
            initiatorNonce: Long,
            responderNonce: Long
        ): String {
            val a = normalizeFingerprintHex(localFingerprintHex)
            val b = normalizeFingerprintHex(peerFingerprintHex)
            val (first, second) = if (a <= b) a to b else b to a
            val input = "OMNISHARE-SAS-v1|$first|$second|$initiatorNonce|$responderNonce"
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val value = ((digest[0].toInt() and 0x7F) shl 24) or
                ((digest[1].toInt() and 0xFF) shl 16) or
                ((digest[2].toInt() and 0xFF) shl 8) or
                (digest[3].toInt() and 0xFF)
            val code = (value % 1_000_000).toString().padStart(6, '0')
            return "${code.substring(0, 3)}-${code.substring(3, 6)}"
        }

        fun computeHmacSha256Hex(secret: String, message: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(message.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Pure ASN.1 DER X.509 v3 self-signed certificate builder (RFC 5280) using SHA256withECDSA.
 * Works identically on Android API 26+ (Conscrypt) and desktop JDK 17/21 unit tests without
 * relying on internal sun.security.* classes or external BouncyCastle artifacts.
 */
internal object Asn1X509Builder {
    // OID 1.2.840.10045.4.3.2 -> ecdsa-with-SHA256
    private val OID_ECDSA_WITH_SHA256 = byteArrayOf(
        0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x04, 0x03, 0x02
    )
    // OID 2.5.4.3 -> commonName (CN)
    private val OID_COMMON_NAME = byteArrayOf(0x55, 0x04, 0x03)
    // OID 2.5.29.19 -> basicConstraints
    private val OID_BASIC_CONSTRAINTS = byteArrayOf(0x55, 0x1D, 0x13)
    // OID 2.5.29.15 -> keyUsage
    private val OID_KEY_USAGE = byteArrayOf(0x55, 0x1D, 0x0F)

    fun buildSelfSignedEcP256Cert(
        keyPair: KeyPair,
        commonName: String,
        notBefore: Date,
        notAfter: Date,
        random: SecureRandom
    ): ByteArray {
        val serial = BigInteger(120, random).abs().max(BigInteger.ONE)
        val sigAlgId = derSequence(derOid(OID_ECDSA_WITH_SHA256))
        val name = buildCommonNameDn(commonName.ifBlank { "OmniShare" }.take(64))

        val validity = derSequence(
            derUtcTime(notBefore),
            derUtcTime(notAfter)
        )

        // SubjectPublicKeyInfo is already X.509 SubjectPublicKeyInfo DER from KeyPair.public.encoded
        val spki = keyPair.public.encoded

        // Extensions: basicConstraints (CA:FALSE) + keyUsage (digitalSignature, keyEncipherment)
        val basicConstraintsExt = derSequence(
            derOid(OID_BASIC_CONSTRAINTS),
            byteArrayOf(0x01, 0x01, 0xFF.toByte()), // critical = TRUE
            derOctetString(derSequence()) // empty SEQUENCE => cA = FALSE
        )
        val keyUsageExt = derSequence(
            derOid(OID_KEY_USAGE),
            byteArrayOf(0x01, 0x01, 0xFF.toByte()), // critical = TRUE
            derOctetString(byteArrayOf(0x03, 0x02, 0x05, 0xA0.toByte())) // digitalSignature | keyEncipherment
        )
        val extensions = derTag(0xA3, derSequence(basicConstraintsExt, keyUsageExt))

        val tbsCertificate = derSequence(
            derTag(0xA0, derInteger(BigInteger.valueOf(2))), // v3 (2)
            derInteger(serial),
            sigAlgId,
            name, // issuer
            validity,
            name, // subject (self-signed)
            spki,
            extensions
        )

        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private, random)
        signer.update(tbsCertificate)
        val signatureBytes = signer.sign()

        return derSequence(
            tbsCertificate,
            sigAlgId,
            derBitString(signatureBytes)
        )
    }

    private fun buildCommonNameDn(cn: String): ByteArray {
        val cnBytes = cn.toByteArray(Charsets.UTF_8)
        val attrTypeAndValue = derSequence(
            derOid(OID_COMMON_NAME),
            derTag(0x0C, cnBytes) // UTF8String
        )
        val rdn = derTag(0x31, attrTypeAndValue) // SET
        return derSequence(rdn)
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derInteger(value: BigInteger): ByteArray =
        derTag(0x02, value.toByteArray())

    private fun derOid(oidContent: ByteArray): ByteArray =
        derTag(0x06, oidContent)

    private fun derOctetString(content: ByteArray): ByteArray =
        derTag(0x04, content)

    private fun derBitString(content: ByteArray): ByteArray {
        val withUnusedBits = ByteArray(content.size + 1)
        withUnusedBits[0] = 0x00 // 0 unused bits
        System.arraycopy(content, 0, withUnusedBits, 1, content.size)
        return derTag(0x03, withUnusedBits)
    }

    private fun derSequence(vararg elements: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        elements.forEach { body.write(it) }
        return derTag(0x30, body.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        if (len < 128) {
            out.write(len)
        } else {
            val lenBytes = mutableListOf<Byte>()
            var rem = len
            while (rem > 0) {
                lenBytes.add(0, (rem and 0xFF).toByte())
                rem = rem ushr 8
            }
            out.write(0x80 or lenBytes.size)
            lenBytes.forEach { out.write(it.toInt()) }
        }
        out.write(content)
        return out.toByteArray()
    }
}
