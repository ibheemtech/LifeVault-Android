package com.lifevault

import android.content.Context
import android.util.Base64
import com.lifevault.security.VaultCrypto
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Separate verifier for the Secret Diary; never reuses the main app PIN. */
object SecretDiarySecurityStore {
    private const val PREFS = "lifevault_secret_diary_security"
    private const val KEY = "secret_pin_verifier"
    private const val ITERATIONS = 310_000
    private const val HASH_BYTES = 32

    private fun preferences(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isConfigured(context: Context): Boolean = preferences(context).contains(KEY)

    fun setPin(context: Context, pin: String) {
        require(pin.length in 6..12 && pin.all { it in '0'..'9' }) {
            "Choose a 6 to 12 digit Secret Diary number."
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        val encrypted = VaultCrypto.encrypt(salt + hash)
        val packed = encrypted.iv + encrypted.ciphertext
        preferences(context).edit()
            .putString(KEY, Base64.encodeToString(packed, Base64.NO_WRAP))
            .apply()
        hash.fill(0)
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val value = preferences(context).getString(KEY, null) ?: return false
        return runCatching {
            val packed = Base64.decode(value, Base64.NO_WRAP)
            require(packed.size > 12)
            val plain = VaultCrypto.decrypt(
                VaultCrypto.EncryptedPayload(packed.copyOfRange(0, 12), packed.copyOfRange(12, packed.size))
            )
            require(plain.size == 16 + HASH_BYTES)
            val expected = plain.copyOfRange(16, plain.size)
            val actual = derive(pin, plain.copyOfRange(0, 16))
            MessageDigest.isEqual(expected, actual).also { actual.fill(0); plain.fill(0) }
        }.getOrDefault(false)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, HASH_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}