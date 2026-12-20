package com.lifevault.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

data class VaultLoginSession(val email: String, val token: String)

object VaultSessionSecurity {
    private const val PREFS = "lifevault_session_security"
    private const val KEY_ALIAS = "lifevault_session_keystore_v1"
    private const val SESSION = "encrypted_session"
    private const val PIN_DATA = "encrypted_pin_verifier"
    private const val PIN_LENGTH = "pin_length"
    private const val BIOMETRIC = "biometric_enabled"
    private const val FAILURES = "pin_failures"
    private const val LOCK_UNTIL = "pin_lock_until"
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32
    private const val ITERATIONS = 210_000

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(plain)
        return ByteBuffer.allocate(1 + cipher.iv.size + encrypted.size).put(cipher.iv.size.toByte()).put(cipher.iv).put(encrypted).array()
    }

    private fun decrypt(payload: ByteArray): ByteArray {
        require(payload.size > 13) { "Stored security data is incomplete." }
        val buffer = ByteBuffer.wrap(payload)
        val ivSize = buffer.get().toInt() and 0xff
        require(ivSize == 12 && buffer.remaining() > ivSize) { "Stored security data is invalid." }
        val iv = ByteArray(ivSize).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    @Synchronized fun saveSession(context: Context, email: String, token: String) {
        val raw = (email.trim() + "\n" + token).toByteArray(Charsets.UTF_8)
        prefs(context).edit().putString(SESSION, Base64.encodeToString(encrypt(raw), Base64.NO_WRAP)).commit()
    }

    @Synchronized fun loadSession(context: Context): VaultLoginSession? = runCatching {
        val encoded = prefs(context).getString(SESSION, null) ?: return null
        val raw = decrypt(Base64.decode(encoded, Base64.NO_WRAP)).toString(Charsets.UTF_8)
        val split = raw.indexOf('\n')
        require(split > 0 && split < raw.lastIndex)
        VaultLoginSession(raw.substring(0, split), raw.substring(split + 1))
    }.getOrNull()

    fun hasPin(context: Context) = prefs(context).contains(PIN_DATA)

    @Synchronized fun setPin(context: Context, pin: String) {
        require((pin.length == 4 || pin.length == 6) && pin.all(Char::isDigit))
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, HASH_BYTES * 8)
        val hash = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
        val verifier = ByteBuffer.allocate(SALT_BYTES + HASH_BYTES).put(salt).put(hash).array()
        prefs(context).edit().putString(PIN_DATA, Base64.encodeToString(encrypt(verifier), Base64.NO_WRAP))
            .putInt(PIN_LENGTH, pin.length).putInt(FAILURES, 0).putLong(LOCK_UNTIL, 0L).commit()
    }

    @Synchronized fun verifyPin(context: Context, pin: String): Boolean {
        val p = prefs(context)
        if (remainingLockMillis(context) > 0 || pin.length != p.getInt(PIN_LENGTH, 0) || !pin.all(Char::isDigit)) return false
        val encoded = p.getString(PIN_DATA, null) ?: return false
        val verifier = decrypt(Base64.decode(encoded, Base64.NO_WRAP))
        require(verifier.size == SALT_BYTES + HASH_BYTES)
        val salt = verifier.copyOfRange(0, SALT_BYTES)
        val expected = verifier.copyOfRange(SALT_BYTES, verifier.size)
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, HASH_BYTES * 8)
        val actual = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
        val valid = MessageDigest.isEqual(expected, actual)
        if (valid) p.edit().putInt(FAILURES, 0).putLong(LOCK_UNTIL, 0L).apply()
        else {
            val failures = p.getInt(FAILURES, 0) + 1
            val delay = when { failures >= 8 -> 900_000L; failures == 7 -> 300_000L; failures == 6 -> 60_000L; failures >= 5 -> 30_000L; else -> 0L }
            p.edit().putInt(FAILURES, failures).putLong(LOCK_UNTIL, if (delay > 0) System.currentTimeMillis() + delay else 0L).apply()
        }
        return valid
    }

    fun pinLength(context: Context) = prefs(context).getInt(PIN_LENGTH, 6)
    fun remainingLockMillis(context: Context) = (prefs(context).getLong(LOCK_UNTIL, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
    fun biometricEnabled(context: Context) = prefs(context).getBoolean(BIOMETRIC, false)
    fun setBiometricEnabled(context: Context, enabled: Boolean) { prefs(context).edit().putBoolean(BIOMETRIC, enabled).apply() }
    @Synchronized fun clearSession(context: Context) { prefs(context).edit().remove(SESSION).apply() }
}
