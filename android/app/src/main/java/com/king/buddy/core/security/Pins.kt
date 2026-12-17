package com.king.buddy.core.security

import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

object Pins {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

class CertificateChangedException(val seen: String) :
    CertificateException("The PC's certificate changed. Re-pair if you reinstalled the companion.")

/**
 * Trusts exactly one certificate: the PC's self-signed one, by SHA-256 fingerprint.
 * With [expectedPin] null (manual entry / discovery) it accepts the first certificate and
 * reports it via [onFirstSeen] so the caller can pin it from then on (trust on first use).
 */
class PinTrustManager(
    private val expectedPin: String?,
    private val onFirstSeen: (String) -> Unit = {},
) : X509TrustManager {
    @Volatile var seen: String? = null
        private set

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
        val fp = Pins.sha256Hex(leaf.encoded)
        seen = fp
        if (expectedPin == null) {
            onFirstSeen(fp)
            return
        }
        if (fp != expectedPin) throw CertificateChangedException(fp)
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates aren't used")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
