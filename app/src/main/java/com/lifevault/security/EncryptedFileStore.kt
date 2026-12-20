package com.lifevault.security

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

data class VaultFileInfo(val id: String, val name: String, val size: Long)

object EncryptedFileStore {
    private const val MAX_FILE_BYTES = 25 * 1024 * 1024
    private const val MAX_NAME_BYTES = 4096
    private const val IV_BYTES = 12

    private fun directory(context: Context): File =
        File(context.filesDir, "encrypted_vault").apply {
            check(exists() || mkdirs()) { "Could not create the encrypted vault folder." }
        }

    private fun vaultFile(context: Context, id: String): File {
        require(id.matches(Regex("[0-9a-fA-F-]{36}"))) { "Invalid vault file identifier." }
        return File(directory(context), "$id.lvf")
    }

    suspend fun importFile(context: Context, uri: Uri): VaultFileInfo = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = resolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?.take(255)
            ?.ifBlank { null }
            ?: "Private file"

        val bytes = resolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_FILE_BYTES) {
                    "Files must be 25 MB or smaller for this first version."
                }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: error("Could not read the selected file.")

        val nameBytes = displayName.toByteArray(Charsets.UTF_8)
        require(nameBytes.size in 1..MAX_NAME_BYTES) { "The file name is too long." }

        val plain = ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use { data ->
                data.writeInt(nameBytes.size)
                data.write(nameBytes)
                data.writeLong(bytes.size.toLong())
                data.write(bytes)
            }
        }.toByteArray()

        val encrypted = VaultCrypto.encrypt(plain)
        val id = UUID.randomUUID().toString()
        val folder = directory(context)
        val target = File(folder, "$id.lvf")
        val temporary = File(folder, "$id.tmp")
        try {
            temporary.outputStream().buffered().use { output ->
                output.write(encrypted.iv)
                output.write(encrypted.ciphertext)
                output.flush()
            }
            check(temporary.renameTo(target)) { "Could not finish saving the encrypted file." }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
        VaultFileInfo(id, displayName, bytes.size.toLong())
    }

    suspend fun listFiles(context: Context): List<VaultFileInfo> = withContext(Dispatchers.IO) {
        directory(context).listFiles { file -> file.extension == "lvf" }
            .orEmpty()
            .mapNotNull { file ->
                runCatching {
                    val raw = file.readBytes()
                    require(raw.size > IV_BYTES)
                    val plain = VaultCrypto.decrypt(
                        VaultCrypto.EncryptedPayload(
                            raw.copyOfRange(0, IV_BYTES),
                            raw.copyOfRange(IV_BYTES, raw.size)
                        )
                    )
                    DataInputStream(plain.inputStream()).use { data ->
                        val nameLength = data.readInt()
                        require(nameLength in 1..MAX_NAME_BYTES)
                        val nameBytes = ByteArray(nameLength).also(data::readFully)
                        val name = nameBytes.toString(Charsets.UTF_8)
                        val size = data.readLong()
                        require(size in 0..MAX_FILE_BYTES.toLong())
                        require(data.available().toLong() == size)
                        VaultFileInfo(file.nameWithoutExtension, name, size)
                    }
                }.getOrNull()
            }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun exportFile(context: Context, id: String, destination: Uri) = withContext(Dispatchers.IO) {
        val file = vaultFile(context, id)
        require(file.isFile) { "This vault file no longer exists." }
        val raw = file.readBytes()
        require(raw.size > IV_BYTES) { "The encrypted file is damaged." }

        val plain = VaultCrypto.decrypt(
            VaultCrypto.EncryptedPayload(
                raw.copyOfRange(0, IV_BYTES),
                raw.copyOfRange(IV_BYTES, raw.size)
            )
        )
        DataInputStream(plain.inputStream()).use { data ->
            val nameLength = data.readInt()
            require(nameLength in 1..MAX_NAME_BYTES)
            val nameBytes = ByteArray(nameLength).also(data::readFully)
            require(nameBytes.isNotEmpty())
            val size = data.readLong()
            require(size in 0..MAX_FILE_BYTES.toLong())
            require(data.available().toLong() == size) { "The encrypted file contents are incomplete." }
            val bytes = ByteArray(size.toInt()).also(data::readFully)
            context.contentResolver.openOutputStream(destination)?.use { it.write(bytes) }
                ?: error("Could not save the decrypted file.")
        }
    }

    suspend fun deleteFile(context: Context, id: String) = withContext(Dispatchers.IO) {
        val file = vaultFile(context, id)
        if (file.exists()) check(file.delete()) { "Could not delete the encrypted file." }
    }
}
