package com.lifevault

import android.content.Context
import android.util.Base64
import com.lifevault.security.VaultCrypto
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Device-bound local authentication storage. The API session and PIN verifier are
 * encrypted with the Android Keystore-backed VaultCrypto key; no PIN is sent to the API.
 */
object AppSecurityStore {
    private const val PREFS = "lifevault_local_security"
    private const val SESSION = "encrypted_session"
    private const val PIN_DATA = "encrypted_pin_verifier"
    private const val PIN_LENGTH = "pin_length"
    private const val FAILURES = "pin_failures"
    private const val LOCK_UNTIL = "pin_lock_until"
    private const val ITERATIONS = 250_000
    private const val HASH_BYTES = 32

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun seal(bytes: ByteArray): String {
        val encrypted = VaultCrypto.encrypt(bytes)
        return Base64.encodeToString(encrypted.iv + encrypted.ciphertext, Base64.NO_WRAP)
    }

    private fun open(value: String): ByteArray {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        require(bytes.size > 12) { "Invalid encrypted data." }
        return VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(bytes.copyOfRange(0, 12), bytes.copyOfRange(12, bytes.size)))
    }

    fun saveSession(context: Context, email: String, token: String) {
        require(email.isNotBlank() && token.isNotBlank())
        prefs(context).edit().putString(SESSION, seal((email + "\n" + token).toByteArray(Charsets.UTF_8))).apply()
    }

    fun loadSession(context: Context): Pair<String, String>? {
        val stored = prefs(context).getString(SESSION, null) ?: return null
        return runCatching {
            val parts = String(open(stored), Charsets.UTF_8).split("\n", limit = 2)
            require(parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank())
            parts[0] to parts[1]
        }.getOrNull()
    }

    fun clearSession(context: Context) { prefs(context).edit().remove(SESSION).apply() }
    fun hasPin(context: Context): Boolean = prefs(context).contains(PIN_DATA)
    fun pinLength(context: Context): Int = prefs(context).getInt(PIN_LENGTH, 6)

    fun setPin(context: Context, pin: String) {
        require(pin.length == 4 || pin.length == 6)
        require(pin.all { it in '0'..'9' })
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        prefs(context).edit()
            .putString(PIN_DATA, seal(salt + hash))
            .putInt(PIN_LENGTH, pin.length)
            .putInt(FAILURES, 0)
            .remove(LOCK_UNTIL)
            .apply()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val stored = prefs(context).getString(PIN_DATA, null) ?: return false
        return runCatching {
            val decoded = open(stored)
            require(decoded.size == 16 + HASH_BYTES)
            val salt = decoded.copyOfRange(0, 16)
            val expected = decoded.copyOfRange(16, decoded.size)
            MessageDigest.isEqual(expected, derive(pin, salt))
        }.getOrDefault(false)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, HASH_BYTES * 8)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }

    fun lockoutRemaining(context: Context): Long =
        (prefs(context).getLong(LOCK_UNTIL, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    fun recordPinFailure(context: Context): Long {
        val p = prefs(context)
        val count = p.getInt(FAILURES, 0) + 1
        val delay = when {
            count < 5 -> 0L
            count == 5 -> 30_000L
            count == 6 -> 60_000L
            count == 7 -> 120_000L
            else -> 300_000L
        }
        p.edit().putInt(FAILURES, count)
            .putLong(LOCK_UNTIL, if (delay > 0) System.currentTimeMillis() + delay else 0L)
            .apply()
        return delay
    }

    fun resetPinFailures(context: Context) {
        prefs(context).edit().putInt(FAILURES, 0).remove(LOCK_UNTIL).apply()
    }

    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
