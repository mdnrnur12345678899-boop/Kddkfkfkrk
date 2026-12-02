package com.example

import com.example.core.TotpGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TotpGeneratorTest {

    @Test
    fun normalizeAndGenerateRfc6238TotpVector() {
        // RFC 6238 SHA-1 test vector for secret "12345678901234567890" (Base32: GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ) at t=59s -> 287082 (6 digits)
        val secret = "GEZD GNBV GY3T QOJQ GEZD GNBV GY3T QOJQ"
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", TotpGenerator.normalizeSecret(secret))

        val snap = TotpGenerator.generateNow(secret, nowMs = 59_000L)
        assertNotNull(snap)
        assertEquals("287082", snap?.code)
        assertEquals(1, snap?.secondsRemaining)

        // otpauth URI extraction
        val otpAuth = "otpauth://totp/Facebook:1000123?secret=JBSWY3DPEHPK3PXP&issuer=Facebook"
        assertEquals("JBSWY3DPEHPK3PXP", TotpGenerator.normalizeSecret(otpAuth))
        assertNotNull(TotpGenerator.generateNow(otpAuth, nowMs = 1_700_000_000_000L))

        // Too short returns null
        assertNull(TotpGenerator.generateNow("ABCD"))
    }
}
