package com.lifevault

import android.content.Context
import com.lifevault.security.VaultCrypto
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VaultNote(val id: String, val title: String, val body: String, val updatedAt: Long)

object EncryptedNoteStore {
    private fun directory(context: Context) =
        File(context.filesDir, "encrypted_notes").apply { check(exists() || mkdirs()) }

    private fun noteFile(context: Context, id: String): File {
        require(id.matches(Regex("[0-9a-fA-F-]{36}"))) { "Invalid note identifier." }
        return File(directory(context), "$id.lvn")
    }

    suspend fun list(context: Context): List<VaultNote> = withContext(Dispatchers.IO) {
        directory(context).listFiles { f -> f.extension == "lvn" }.orEmpty().mapNotNull { file ->
            runCatching {
                val raw = file.readBytes()
                require(raw.size > 12)
                val plain = VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0, 12), raw.copyOfRange(12, raw.size)))
                DataInputStream(ByteArrayInputStream(plain)).use { input ->
                    val titleSize = input.readInt()
                    require(titleSize in 1..4096)
                    val title = ByteArray(titleSize).also(input::readFully).toString(Charsets.UTF_8)
                    val bodySize = input.readInt()
                    require(bodySize in 0..1_000_000)
                    val body = ByteArray(bodySize).also(input::readFully).toString(Charsets.UTF_8)
                    val updated = input.readLong()
                    require(input.available() == 0)
                    VaultNote(file.nameWithoutExtension, title, body, updated)
                }
            }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    suspend fun save(context: Context, id: String?, title: String, body: String): VaultNote = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty() && cleanTitle.length <= 120) { "A note title is required (maximum 120 characters)." }
        require(body.length <= 100_000) { "Notes are limited to 100,000 characters." }
        val noteId = id ?: UUID.randomUUID().toString()
        val updated = System.currentTimeMillis()
        val titleBytes = cleanTitle.toByteArray(Charsets.UTF_8)
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val plain = ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use { out ->
                out.writeInt(titleBytes.size); out.write(titleBytes)
                out.writeInt(bodyBytes.size); out.write(bodyBytes)
                out.writeLong(updated)
            }
        }.toByteArray()
        val encrypted = VaultCrypto.encrypt(plain)
        val target = noteFile(context, noteId)
        val temp = File(directory(context), "$noteId.tmp")
        try {
            temp.outputStream().buffered().use { out -> out.write(encrypted.iv); out.write(encrypted.ciphertext) }
            check(temp.renameTo(target)) { "Could not safely save this note." }
        } finally { if (temp.exists()) temp.delete() }
        VaultNote(noteId, cleanTitle, body, updated)
    }

    suspend fun delete(context: Context, id: String) = withContext(Dispatchers.IO) {
        val file = noteFile(context, id)
        if (file.exists()) check(file.delete()) { "Could not delete this note." }
    }
}
