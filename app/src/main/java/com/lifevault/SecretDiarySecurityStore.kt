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
    private const val FAILURES = "failed_attempts"
    private const val LOCK_UNTIL = "locked_until"
    private const val LOCK_LEVEL = "lock_level"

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

    fun remainingLockoutSeconds(context: Context): Long {
        val remaining = preferences(context).getLong(LOCK_UNTIL, 0L) - System.currentTimeMillis()
        return if (remaining > 0L) (remaining + 999L) / 1000L else 0L
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val prefs = preferences(context)
        if (remainingLockoutSeconds(context) > 0L) return false
        val value = prefs.getString(KEY, null) ?: return false
        val valid = runCatching {
            val packed = Base64.decode(value, Base64.NO_WRAP)
            require(packed.size > 12)
            val plain = VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(packed.copyOfRange(0, 12), packed.copyOfRange(12, packed.size)))
            require(plain.size == 16 + HASH_BYTES)
            val expected = plain.copyOfRange(16, plain.size)
            val actual = derive(pin, plain.copyOfRange(0, 16))
            val matches = MessageDigest.isEqual(expected, actual)
            actual.fill(0); expected.fill(0); plain.fill(0)
            matches
        }.getOrDefault(false)
        if (valid) {
            prefs.edit().remove(FAILURES).remove(LOCK_UNTIL).remove(LOCK_LEVEL).apply()
        } else {
            val attempts = prefs.getInt(FAILURES, 0) + 1
            val editor = prefs.edit().putInt(FAILURES, attempts)
            if (attempts >= 5) {
                val level = prefs.getInt(LOCK_LEVEL, 0).coerceAtMost(5)
                val duration = (30_000L * (1L shl level)).coerceAtMost(30 * 60 * 1000L)
                editor.putLong(LOCK_UNTIL, System.currentTimeMillis() + duration).putInt(LOCK_LEVEL, level + 1).putInt(FAILURES, 0)
            }
            editor.apply()
        }
        return valid
    }


    private const val RECOVERY_KEY = "secret_recovery_verifier"
    private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /** Creates a one-time-display recovery code. Only its salted verifier is persisted. */
    fun createRecoveryCode(context: Context): String {
        val chars = CharArray(20) { RECOVERY_ALPHABET[SecureRandom().nextInt(RECOVERY_ALPHABET.length)] }
        val code = chars.concatToString()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(code, salt)
        val packed = salt + hash
        preferences(context).edit()
            .putString(RECOVERY_KEY, Base64.encodeToString(packed, Base64.NO_WRAP))
            .apply()
        hash.fill(0)
        return code.chunked(5).joinToString("-")
    }

    /** A recovery code can reset the Secret Diary number on this installation. */
    fun recoverPin(context: Context, recoveryCode: String, newPin: String): Boolean {
        require(newPin.length in 6..12 && newPin.all { it in '0'..'9' }) {
            "Choose a 6 to 12 digit Secret Diary number."
        }
        val prefs = preferences(context)
        if (remainingLockoutSeconds(context) > 0L) return false
        val stored = prefs.getString(RECOVERY_KEY, null) ?: return false
        val normalized = recoveryCode.filter { it != '-' && !it.isWhitespace() }.uppercase()
        val valid = runCatching {
            require(normalized.length == 20 && normalized.all { it in RECOVERY_ALPHABET })
            val packed = Base64.decode(stored, Base64.NO_WRAP)
            require(packed.size == 16 + HASH_BYTES)
            val salt = packed.copyOfRange(0, 16)
            val expected = packed.copyOfRange(16, packed.size)
            val actual = derive(normalized, salt)
            val matches = MessageDigest.isEqual(expected, actual)
            actual.fill(0); expected.fill(0); salt.fill(0)
            matches
        }.getOrDefault(false)
        if (!valid) {
            val attempts = prefs.getInt(FAILURES, 0) + 1
            val editor = prefs.edit().putInt(FAILURES, attempts)
            if (attempts >= 5) {
                val level = prefs.getInt(LOCK_LEVEL, 0).coerceAtMost(5)
                val duration = (30_000L * (1L shl level)).coerceAtMost(30 * 60 * 1000L)
                editor.putLong(LOCK_UNTIL, System.currentTimeMillis() + duration)
                    .putInt(LOCK_LEVEL, level + 1).putInt(FAILURES, 0)
            }
            editor.apply()
            return false
        }
        setPin(context, newPin)
        prefs.edit().remove(FAILURES).remove(LOCK_UNTIL).remove(LOCK_LEVEL).apply()
        return true
    }

    fun hasRecoveryCode(context: Context): Boolean =
        preferences(context).contains(RECOVERY_KEY)

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, HASH_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}