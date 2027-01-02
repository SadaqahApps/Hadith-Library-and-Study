package com.sadaqahapps.hadithlibrary.data.importexport

import android.util.Base64
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Verifies detached ECDSA P-256 (`SHA256withECDSA`) signatures over raw recovery `manifest.json`
 * bytes to establish publisher authenticity beyond SHA-256 integrity checks.
 *
 * Fails closed whenever [publicKeySpkiBase64] is blank, malformed, or the signature does not match.
 * Never embeds any private key, API key, or GitHub token.
 */
class SunnahRecoverySignatureVerifier(
    private val publicKeySpkiBase64: String = TRUSTED_PUBLIC_KEY_SPKI_BASE64
) {
    fun isConfigured(): Boolean = publicKeySpkiBase64.isNotBlank()

    fun verify(manifestBytes: ByteArray, signatureBase64: String): Boolean {
        if (publicKeySpkiBase64.isBlank()) return false
        val cleanSig = signatureBase64.filterNot { it.isWhitespace() }
        if (cleanSig.isEmpty()) return false

        return runCatching {
            val publicKey = decodePublicKey(publicKeySpkiBase64)
            val sigBytes = Base64.decode(cleanSig, Base64.DEFAULT)
            val verifier = Signature.getInstance(SIGNATURE_ALGORITHM)
            verifier.initVerify(publicKey)
            verifier.update(manifestBytes)
            verifier.verify(sigBytes)
        }.getOrDefault(false)
    }

    private fun decodePublicKey(spkiBase64: String): PublicKey {
        val clean = spkiBase64.filterNot { it.isWhitespace() }
        val keyBytes = Base64.decode(clean, Base64.DEFAULT)
        return KeyFactory.getInstance(KEY_ALGORITHM).generatePublic(X509EncodedKeySpec(keyBytes))
    }

    companion object {
        const val KEY_ALGORITHM = "EC"
        const val SIGNATURE_ALGORITHM = "SHA256withECDSA"

        /**
         * Base64-encoded X.509 SPKI DER public key corresponding to the GitHub Actions secret
         * `SUNNAH_RECOVERY_SIGNING_KEY_PEM`.
         */
        const val TRUSTED_PUBLIC_KEY_SPKI_BASE64 =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEPA+n2iSU/8/BNjvsrqT9DDdQNzml1nHhZG4N2RbjELhzuWCSf/ouJPR6Q4wRXATe+ZJu9yGORUqxZN+tLbllHA=="
    }
}
