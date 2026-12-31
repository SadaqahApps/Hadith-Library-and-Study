package com.sadaqahapps.hadithlibrary.data.local.rijal.util

import java.security.MessageDigest

/**
 * Computes reproducible SHA-256 content hashes over exact UTF-8 Arabic transcription text.
 * No normalization or whitespace stripping is performed so any alteration—including diacritics,
 * hamza variants, punctuation, or single-letter edits—changes the digest and invalidates approval.
 */
object TranscriptionHashUtil {

    private const val SHA_256_HEX_LENGTH = 64

    fun computeSha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val v = byte.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4])
            sb.append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    fun isValidSha256Hex(hash: String?): Boolean {
        if (hash == null || hash.length != SHA_256_HEX_LENGTH) return false
        return hash.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun matches(text: String, expectedSha256: String?): Boolean {
        if (!isValidSha256Hex(expectedSha256)) return false
        return computeSha256Hex(text).equals(expectedSha256, ignoreCase = true)
    }
}
