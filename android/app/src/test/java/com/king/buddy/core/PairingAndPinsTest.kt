package com.king.buddy.core

import com.king.buddy.core.pairing.Pairing
import com.king.buddy.core.pairing.PcProfile
import com.king.buddy.core.security.CertificateChangedException
import com.king.buddy.core.security.PinTrustManager
import com.king.buddy.core.security.Pins
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

class PairingAndPinsTest {
    private val fp = "ab".repeat(32)

    @Test
    fun parsesTheCompanionQr() {
        val p = Pairing.parseUri("pixelbuddy://pair?host=192.168.1.5&port=8765&token=abcd2345&tls=1&name=KRUT-PC&fp=$fp", "id1")
        assertEquals(PcProfile("id1", "KRUT-PC", "192.168.1.5", 8765, "abcd2345", true, fp), p)
        assertEquals("wss://192.168.1.5:8765", p!!.url)
    }

    @Test
    fun plainQrHasNoPinAndUsesWs() {
        val p = Pairing.parseUri("pixelbuddy://pair?host=pc.tail1234.ts.net&token=abcd2345&tls=0&fp=$fp", "x")!!
        assertNull(p.pin)
        assertEquals("ws://pc.tail1234.ts.net:8765", p.url)
    }

    @Test
    fun rejectsBrokenOrHostileQrs() {
        val bad = listOf(
            "https://pair?host=a&token=abcd2345",
            "pixelbuddy://other?host=a&token=abcd2345",
            "pixelbuddy://pair?token=abcd2345",
            "pixelbuddy://pair?host=a",
            "pixelbuddy://pair?host=a&token=ab",
            "pixelbuddy://pair?host=a%20b&token=abcd2345",
            "pixelbuddy://pair?host=a&token=abcd2345&port=70000",
            "pixelbuddy://pair?host=a&token=abcd2345&tls=1&fp=nothex",
            "not a uri at all %%%",
        )
        bad.forEach { assertNull(it, Pairing.parseUri(it, "x")) }
    }

    @Test
    fun manualEntryCleansInput() {
        val p = Pairing.manual("i", "", " ws://192.168.1.9/ ", 8765, " abcd2345 ", true)!!
        assertEquals("192.168.1.9", p.host)
        assertEquals("192.168.1.9", p.name)
        assertEquals("wss://[fe80::1]:8765", p.copy(host = "fe80::1").url)
    }

    @Test
    fun profilesRoundTripAndBadEntriesAreDropped() {
        val list = listOf(
            PcProfile("a", "Desk", "10.0.0.2", 8765, "abcd2345", true, fp),
            PcProfile("b", "Laptop", "10.0.0.3", 9000, "zzzz9999", false, null),
        )
        assertEquals(list, Pairing.listFromJson(Pairing.listToJson(list)))
        val mixed = """[{"id":"a","host":"10.0.0.2","token":"abcd2345"},{"id":"b","host":"bad host","token":"abcd2345"},5]"""
        assertEquals(listOf("a"), Pairing.listFromJson(mixed).map { it.id })
        assertEquals(emptyList<PcProfile>(), Pairing.listFromJson("garbage"))
    }

    private fun fixtureCert(): X509Certificate =
        TestFiles.protocol("test_cert.pem").inputStream().use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }

    private fun expectedFp(): String =
        Json.parseToJsonElement(TestFiles.protocol("messages.json").readText()).jsonObject.str("cert_fingerprint")!!

    @Test
    fun fingerprintMatchesWhatThePythonCompanionPrints() {
        assertEquals(expectedFp(), Pins.sha256Hex(fixtureCert().encoded))
    }

    @Test
    fun pinnedTrustAcceptsOnlyThatCertificate() {
        val cert = fixtureCert()
        PinTrustManager(expectedFp()).checkServerTrusted(arrayOf(cert), "ECDHE_ECDSA")
        try {
            PinTrustManager(fp).checkServerTrusted(arrayOf(cert), "ECDHE_ECDSA")
            fail("a different certificate must be refused")
        } catch (e: CertificateChangedException) {
            assertEquals(expectedFp(), e.seen)
        }
        try {
            PinTrustManager(fp).checkServerTrusted(arrayOf(), "x")
            fail("empty chain must be refused")
        } catch (e: CertificateException) {
            assertNotNull(e.message)
        }
    }

    @Test
    fun trustOnFirstUseReportsTheCertificate() {
        var seen: String? = null
        val tm = PinTrustManager(null) { seen = it }
        tm.checkServerTrusted(arrayOf(fixtureCert()), "x")
        assertEquals(expectedFp(), seen)
        assertEquals(expectedFp(), tm.seen)
    }
}
