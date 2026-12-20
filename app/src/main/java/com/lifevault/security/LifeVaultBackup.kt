package com.lifevault.security

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.*
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable, password-protected LifeVault backup.
 * Only app-owned encrypted data stores are included. Each record is decrypted
 * with the current device key before being placed inside the authenticated
 * portable container, then re-encrypted with the destination device key on restore.
 */
object LifeVaultBackup {
    private val MAGIC = "LVBACKUP".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private const val ITERATIONS = 310_000
    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val MAX_BACKUP_BYTES = 512L * 1024 * 1024
    private const val MAX_ENTRIES = 20_000
    private val allowedRoots = setOf(
        "encrypted_vault", "encrypted_finance", "encrypted_notes",
        "encrypted_passwords", "encrypted_recordings", "encrypted_diary",
        "private_captures"
    )
    private val allowedRootFiles = setOf("calendar_reminders.lvr")

    suspend fun export(context: Context, destination: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        require(password.size >= 10) { "Use a backup password with at least 10 characters." }
        val entries = collectEntries(context)
        require(entries.size <= MAX_ENTRIES) { "This backup contains too many items." }
        val plainBuffer = ByteArrayOutputStream()
        DataOutputStream(BufferedOutputStream(plainBuffer)).use { out ->
            out.writeInt(entries.size)
            entries.forEach { entry ->
                out.writeUTF(entry.first)
                out.writeInt(entry.second.size)
                out.write(entry.second)
            }
        }
        val plain = plainBuffer.toByteArray()
        require(plain.size.toLong() <= MAX_BACKUP_BYTES) { "Backup is larger than the 512 MB limit." }
        val salt = ByteArray(SALT_SIZE).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV_SIZE).also(SecureRandom()::nextBytes)
        val key = deriveKey(password, salt)
        val header = ByteArrayOutputStream().also { b ->
            DataOutputStream(b).use { d ->
                d.write(MAGIC); d.writeInt(VERSION); d.writeInt(ITERATIONS); d.write(salt); d.write(iv)
            }
        }.toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        val encrypted = cipher.doFinal(plain)
        context.contentResolver.openOutputStream(destination, "w")?.use { stream ->
            stream.write(header)
            stream.write(encrypted)
            stream.flush()
        } ?: error("Could not create the backup file.")
        plain.fill(0)
        encrypted.fill(0)
    }

    suspend fun restore(context: Context, source: Uri, password: CharArray): Int = withContext(Dispatchers.IO) {
        require(password.size >= 10) { "Enter the backup password." }
        val raw = context.contentResolver.openInputStream(source)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                require(total <= MAX_BACKUP_BYTES + 1024 * 1024) { "Backup exceeds the supported size." }
                output.write(buffer, 0, n)
            }
            output.toByteArray()
        } ?: error("Could not read the selected backup.")
        val headerSize = MAGIC.size + 4 + 4 + SALT_SIZE + IV_SIZE
        require(raw.size > headerSize + 16) { "This backup file is incomplete." }
        val header = raw.copyOfRange(0, headerSize)
        val parsed = DataInputStream(ByteArrayInputStream(header))
        val magic = ByteArray(MAGIC.size).also(parsed::readFully)
        require(magic.contentEquals(MAGIC)) { "This is not a LifeVault backup file." }
        require(parsed.readInt() == VERSION) { "This backup version is not supported by this app." }
        val iterations = parsed.readInt()
        require(iterations in 200_000..1_000_000) { "Invalid backup security parameters." }
        val salt = ByteArray(SALT_SIZE).also(parsed::readFully)
        val iv = ByteArray(IV_SIZE).also(parsed::readFully)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        val plain = try {
            cipher.doFinal(raw.copyOfRange(headerSize, raw.size))
        } catch (_: Exception) {
            error("The backup password is incorrect, or the backup file has been damaged.")
        }
        val decoded = ArrayList<Pair<String, ByteArray>>()
        DataInputStream(ByteArrayInputStream(plain)).use { input ->
            val count = input.readInt()
            require(count in 0..MAX_ENTRIES) { "Invalid backup contents." }
            repeat(count) {
                val path = input.readUTF()
                validatePath(path)
                val size = input.readInt()
                require(size in 0..MAX_BACKUP_BYTES && size <= input.available()) { "Invalid backup item." }
                decoded += path to ByteArray(size).also(input::readFully)
            }
            require(input.available() == 0) { "Backup contains unexpected data." }
        }
        // Validate all records before writing any restored data.
        decoded.forEach { (path, bytes) ->
            if (!path.endsWith("/.foldername")) {
                require(bytes.size > IV_SIZE) { "An encrypted backup item is invalid." }
            } else {
                val name = bytes.toString(Charsets.UTF_8)
                require(name.isNotBlank() && name.length <= 60) { "Invalid folder metadata." }
            }
        }
        decoded.forEach { (relative, bytes) ->
            val target = File(context.filesDir, relative)
            require(target.canonicalPath.startsWith(context.filesDir.canonicalPath + File.separator)) {
                "Unsafe backup path."
            }
            if (relative.endsWith("/.foldername")) {
                target.parentFile?.mkdirs()
                writeAtomically(target, bytes)
            } else {
                val oldPayload = VaultCrypto.EncryptedPayload(
                    bytes.copyOfRange(0, IV_SIZE),
                    bytes.copyOfRange(IV_SIZE, bytes.size)
                )
                val decrypted = VaultCrypto.decrypt(oldPayload)
                val replacement = VaultCrypto.encrypt(decrypted)
                target.parentFile?.mkdirs()
                writeAtomically(target, replacement.iv + replacement.ciphertext)
                decrypted.fill(0)
            }
        }
        plain.fill(0)
        decoded.size
    }

    private fun collectEntries(context: Context): List<Pair<String, ByteArray>> {
        val result = ArrayList<Pair<String, ByteArray>>()
        allowedRoots.forEach { root ->
            val dir = File(context.filesDir, root)
            if (dir.exists()) {
                require(dir.isDirectory) { "Invalid local vault storage." }
                dir.walkTopDown().filter { it.isFile }.forEach { file ->
                    val relative = file.relativeTo(context.filesDir).invariantSeparatorsPath
                    validatePath(relative)
                    val raw = file.readBytes()
                    if (relative.endsWith("/.foldername")) {
                        result += relative to raw
                    } else {
                        require(raw.size > IV_SIZE) { "An encrypted local item is damaged: ${file.name}" }
                        val plain = VaultCrypto.decrypt(
                            VaultCrypto.EncryptedPayload(raw.copyOfRange(0, IV_SIZE), raw.copyOfRange(IV_SIZE, raw.size))
                        )
                        result += relative to (VaultCrypto.encrypt(plain).iv + VaultCrypto.encrypt(plain).ciphertext)
                    }
                }
            }
        }
        allowedRootFiles.forEach { name ->
            val file = File(context.filesDir, name)
            if (file.isFile) {
                val raw = file.readBytes()
                require(raw.size > IV_SIZE) { "Calendar data is damaged." }
                val plain = VaultCrypto.decrypt(
                    VaultCrypto.EncryptedPayload(raw.copyOfRange(0, IV_SIZE), raw.copyOfRange(IV_SIZE, raw.size))
                )
                val encrypted = VaultCrypto.encrypt(plain)
                result += name to (encrypted.iv + encrypted.ciphertext)
            }
        }
        return result
    }

    private fun validatePath(path: String) {
        require(path.isNotBlank() && !path.startsWith("/") && !path.contains('\\')) { "Invalid backup path." }
        val parts = path.split('/')
        require(parts.none { it.isBlank() || it == "." || it == ".." }) { "Invalid backup path." }
        require(parts.first() in allowedRoots || (parts.size == 1 && parts.first() in allowedRootFiles)) {
            "Backup contains an unsupported data location."
        }
        require(parts.drop(1).none { it.startsWith(".") && it != ".foldername" }) { "Invalid backup item." }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val temp = File(target.parentFile, target.name + ".restore-tmp")
        try {
            temp.outputStream().buffered().use { it.write(bytes); it.flush() }
            if (target.exists()) check(target.delete()) { "Could not replace an existing backup item." }
            check(temp.renameTo(target)) { "Could not restore a backup item." }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES").also { bytes.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }
}
