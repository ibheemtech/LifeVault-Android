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

data class VaultCredential(
    val id: String, val title: String, val username: String,
    val password: String, val website: String, val note: String, val updatedAt: Long
)

object EncryptedPasswordStore {
    private fun directory(context: Context) =
        File(context.filesDir, "encrypted_passwords").apply { check(exists() || mkdirs()) }

    private fun file(context: Context, id: String): File {
        require(id.matches(Regex("[0-9a-fA-F-]{36}"))) { "Invalid credential identifier." }
        return File(directory(context), "$id.lvp")
    }

    suspend fun list(context: Context): List<VaultCredential> = withContext(Dispatchers.IO) {
        directory(context).listFiles { f -> f.extension == "lvp" }.orEmpty().mapNotNull { f ->
            runCatching {
                val raw = f.readBytes(); require(raw.size > 12)
                val plain = VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0,12), raw.copyOfRange(12,raw.size)))
                DataInputStream(ByteArrayInputStream(plain)).use { d ->
                    fun readText(max: Int): String {
                        val n=d.readInt(); require(n in 0..max)
                        return ByteArray(n).also(d::readFully).toString(Charsets.UTF_8)
                    }
                    val title=readText(512); val username=readText(2048); val password=readText(8192)
                    val website=readText(2048); val note=readText(8192); val updated=d.readLong()
                    require(d.available()==0 && title.isNotBlank())
                    VaultCredential(f.nameWithoutExtension,title,username,password,website,note,updated)
                }
            }.getOrNull()
        }.sortedBy { it.title.lowercase() }
    }

    suspend fun save(context: Context, id: String?, title: String, username: String, password: String, website: String, note: String): VaultCredential = withContext(Dispatchers.IO) {
        val clean=title.trim()
        require(clean.isNotEmpty() && clean.length<=100) { "Enter a name for this login (maximum 100 characters)." }
        require(password.isNotEmpty() && password.length<=2048) { "Enter a password (maximum 2,048 characters)." }
        val values=listOf(clean,username,password,website,note)
        val limits=listOf(512,2048,8192,2048,8192)
        val updated=System.currentTimeMillis()
        val plain=ByteArrayOutputStream().also { b -> DataOutputStream(b).use { d ->
            values.zip(limits).forEach { (value,limit) ->
                val bytes=value.toByteArray(Charsets.UTF_8); require(bytes.size<=limit)
                d.writeInt(bytes.size); d.write(bytes)
            }
            d.writeLong(updated)
        } }.toByteArray()
        val credentialId=id ?: UUID.randomUUID().toString()
        val encrypted=VaultCrypto.encrypt(plain); val target=file(context,credentialId)
        val temp=File(directory(context),"$credentialId.tmp")
        try {
            temp.outputStream().buffered().use { it.write(encrypted.iv); it.write(encrypted.ciphertext) }
            check(temp.renameTo(target)) { "Could not securely save this login." }
        } finally { if(temp.exists()) temp.delete() }
        VaultCredential(credentialId,clean,username,password,website,note,updated)
    }

    suspend fun delete(context: Context,id: String)=withContext(Dispatchers.IO) {
        val f=file(context,id); if(f.exists()) check(f.delete()) { "Could not delete this login." }
    }
}
