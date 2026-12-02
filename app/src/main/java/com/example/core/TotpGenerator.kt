package com.example.core

import java.nio.ByteBuffer
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class TotpCodeSnapshot(
    val code: String,
    val secondsRemaining: Int
)

object TotpGenerator {

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun normalizeSecret(raw: String): String {
        val trimmed = raw.trim()
        val otpAuthSecret = Regex("secret=([A-Za-z2-7=\\s]+)", RegexOption.IGNORE_CASE)
            .find(trimmed)
            ?.groupValues
            ?.getOrNull(1)
        val source = otpAuthSecret ?: trimmed
        return source.uppercase(Locale.US)
            .filter { it in 'A'..'Z' || it in '2'..'7' }
    }

    /**
     * Splits a Base32 2FA secret key into 4-character chunks.
     * For a standard 32-character key, this produces exactly 8 parts (groups)
     * e.g. "JBSW Y3DP EHPK 3PXP JBSW Y3DP EHPK 3PXP"
     */
    fun formatChunkedSecret(rawSecret: String): String {
        val clean = normalizeSecret(rawSecret)
        if (clean.isEmpty()) return rawSecret.trim()
        return clean.chunked(4).joinToString(" ")
    }

    fun generateNow(rawSecret: String, nowMs: Long = System.currentTimeMillis()): TotpCodeSnapshot? {
        val clean = normalizeSecret(rawSecret)
        if (clean.length < 8) return null
        val keyBytes = decodeBase32(clean) ?: return null
        if (keyBytes.isEmpty()) return null

        val epochSec = nowMs / 1000L
        val timeStep = epochSec / 30L
        val remaining = (30L - (epochSec % 30L)).toInt().coerceIn(1, 30)

        return runCatching {
            val data = ByteBuffer.allocate(8).putLong(timeStep).array()
            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
            val hash = mac.doFinal(data)
            val offset = hash[hash.size - 1].toInt() and 0x0F
            val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
            val otp = binary % 1_000_000
            TotpCodeSnapshot(
                code = otp.toString().padStart(6, '0'),
                secondsRemaining = remaining
            )
        }.getOrNull()
    }

    private fun decodeBase32(cleanUpper: String): ByteArray? {
        val out = ArrayList<Byte>((cleanUpper.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        for (ch in cleanUpper) {
            val valIdx = BASE32_ALPHABET.indexOf(ch)
            if (valIdx < 0) return null
            buffer = (buffer shl 5) or valIdx
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.add(((buffer shr bitsLeft) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
