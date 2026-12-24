package com.lifevault.security

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

data class VaultFileInfo(val id: String, val name: String, val size: Long, val folderId: String = "root")
data class VaultFolderInfo(val id: String, val name: String)

object EncryptedFileStore {
    private const val MAX_FILE_BYTES = 25 * 1024 * 1024
    private const val MAX_NAME_BYTES = 4096
    private const val IV_BYTES = 12

    private fun directory(context: Context): File =
        File(context.filesDir, "encrypted_vault").apply {
            check(exists() || mkdirs()) { "Could not create the encrypted vault folder." }
        }

    private const val ROOT_FOLDER = "root"
    private fun foldersDirectory(context: Context): File =
        File(directory(context), "folders").apply { check(exists() || mkdirs()) }

    private fun folderDirectory(context: Context, folderId: String): File {
        require(folderId == ROOT_FOLDER || folderId.matches(Regex("[0-9a-fA-F-]{36}"))) { "Invalid folder identifier." }
        if (folderId == ROOT_FOLDER) return directory(context)
        return File(foldersDirectory(context), folderId).apply { check(exists() || mkdirs()) }
    }

    suspend fun listFolders(context: Context): List<VaultFolderInfo> = withContext(Dispatchers.IO) {
        val folders = foldersDirectory(context).listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { dir ->
            runCatching {
                val name = File(dir, ".foldername").readText(Charsets.UTF_8)
                require(name.isNotBlank() && name.length <= 60)
                VaultFolderInfo(dir.name, name)
            }.getOrNull()
        }
        listOf(VaultFolderInfo(ROOT_FOLDER, "All files")) + folders.sortedBy { it.name.lowercase() }
    }

    suspend fun createFolder(context: Context, name: String): VaultFolderInfo = withContext(Dispatchers.IO) {
        val clean = name.trim()
        require(clean.isNotEmpty() && clean.length <= 60) { "Folder names must be 1–60 characters." }
        val id = UUID.randomUUID().toString()
        val dir = File(foldersDirectory(context), id)
        check(dir.mkdir()) { "Could not create the folder." }
        try {
            File(dir, ".foldername").writeText(clean, Charsets.UTF_8)
        } catch (error: Throwable) {
            dir.deleteRecursively()
            throw error
        }
        VaultFolderInfo(id, clean)
    }

    private fun vaultFile(context: Context, id: String, folderId: String = ROOT_FOLDER): File {
        require(id.matches(Regex("[0-9a-fA-F-]{36}"))) { "Invalid vault file identifier." }
        return File(folderDirectory(context, folderId), "$id.lvf")
    }

    suspend fun importFile(context: Context, uri: Uri, folderId: String = ROOT_FOLDER): VaultFileInfo = withContext(Dispatchers.IO) {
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
        val folder = folderDirectory(context, folderId)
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
        context.getSharedPreferences("vault_file_index", Context.MODE_PRIVATE).edit()
            .putString("name_$id", displayName).putLong("size_$id", bytes.size.toLong()).apply()
        VaultFileInfo(id, displayName, bytes.size.toLong(), folderId)
    }

    suspend fun listFiles(context: Context, folderId: String = ROOT_FOLDER): List<VaultFileInfo> = withContext(Dispatchers.IO) {
        folderDirectory(context, folderId).listFiles { file -> file.extension == "lvf" }
            .orEmpty()
            .mapNotNull { file ->
                runCatching {
                    val id = file.nameWithoutExtension
                    val cache = context.getSharedPreferences("vault_file_index", Context.MODE_PRIVATE)
                    val cachedName = cache.getString("name_$id", null)
                    val cachedSize = cache.getLong("size_$id", -1L)
                    if (cachedName != null && cachedSize >= 0L) {
                        VaultFileInfo(id, cachedName, cachedSize, folderId)
                    } else {
                        val raw = file.readBytes()
                        require(raw.size > IV_BYTES)
                        val plain = VaultCrypto.decrypt(
                            VaultCrypto.EncryptedPayload(
                                raw.copyOfRange(0, IV_BYTES),
                                raw.copyOfRange(IV_BYTES, raw.size)
                            )
                        )
                        val info = DataInputStream(plain.inputStream()).use { data ->
                            val nameLength = data.readInt()
                            require(nameLength in 1..MAX_NAME_BYTES)
                            val name = ByteArray(nameLength).also(data::readFully).toString(Charsets.UTF_8)
                            val size = data.readLong()
                            require(size in 0..MAX_FILE_BYTES.toLong() && data.available().toLong() == size)
                            VaultFileInfo(id, name, size, folderId)
                        }
                        cache.edit().putString("name_$id", info.name).putLong("size_$id", info.size).apply()
                        info
                    }
                }.getOrNull()
            }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun exportFile(context: Context, id: String, destination: Uri, folderId: String = ROOT_FOLDER) = withContext(Dispatchers.IO) {
        val file = vaultFile(context, id, folderId)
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

    suspend fun readFile(context: Context, id: String, folderId: String = ROOT_FOLDER): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        val file = vaultFile(context, id, folderId)
        require(file.isFile) { "This vault file no longer exists." }
        val raw = file.readBytes()
        require(raw.size > IV_BYTES) { "The encrypted file is damaged." }
        val plain = VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(raw.copyOfRange(0, IV_BYTES), raw.copyOfRange(IV_BYTES, raw.size)))
        DataInputStream(plain.inputStream()).use { data ->
            val nameLength = data.readInt()
            require(nameLength in 1..MAX_NAME_BYTES)
            val name = ByteArray(nameLength).also(data::readFully).toString(Charsets.UTF_8)
            val size = data.readLong()
            require(size in 0..MAX_FILE_BYTES.toLong() && data.available().toLong() == size)
            name to ByteArray(size.toInt()).also(data::readFully)
        }
    }

    suspend fun importFolder(context: Context, treeUri: Uri, destinationFolderId: String = ROOT_FOLDER): Int = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: error("Could not open the selected folder.")
        require(root.isDirectory) { "Please select a folder." }
        var imported = 0
        suspend fun walk(directory: DocumentFile, targetFolderId: String, prefix: String) {
            directory.listFiles().forEach { child ->
                if (child.isDirectory) {
                    val cleanName = child.name?.take(45)?.ifBlank { "Folder" } ?: "Folder"
                    val displayName = (prefix + cleanName).take(60)
                    val newFolder = createFolder(context, displayName)
                    walk(child, newFolder.id, "")
                } else if (child.isFile) {
                    val uri = child.uri
                    importFile(context, uri, targetFolderId)
                    imported++
                }
            }
        }
        walk(root, destinationFolderId, "")
        imported
    }

    suspend fun deleteFile(context: Context, id: String, folderId: String = ROOT_FOLDER) = withContext(Dispatchers.IO) {
        val file = vaultFile(context, id, folderId)
        if (file.exists()) check(file.delete()) { "Could not delete the encrypted file." }\n        context.getSharedPreferences("vault_file_index", Context.MODE_PRIVATE).edit()\n            .remove("name_$id").remove("size_$id").apply()
    }
}
