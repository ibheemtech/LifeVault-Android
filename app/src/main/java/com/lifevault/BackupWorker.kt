package com.lifevault

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifevault.security.LifeVaultBackup
import com.lifevault.security.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64

object BackupWork {
    const val KEY_OPERATION = "operation"
    const val KEY_URI = "uri"
    const val KEY_PASSWORD = "wrapped_password"
    const val KEY_PROGRESS = "progress"
    const val KEY_STATUS = "status"

    fun enqueue(context: Context, operation: String, uri: Uri, password: CharArray): java.util.UUID {
        require(operation == "export" || operation == "restore")
        val wrapped = VaultCrypto.encrypt(String(password).toByteArray(Charsets.UTF_8))
        val payload = Base64.getEncoder().encodeToString(wrapped.iv + wrapped.ciphertext)
        val input = Data.Builder()
            .putString(KEY_OPERATION, operation)
            .putString(KEY_URI, uri.toString())
            .putString(KEY_PASSWORD, payload)
            .build()
        val request = OneTimeWorkRequestBuilder<BackupWorker>().setInputData(input).build()
        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val notificationId = 7314
    private val channelId = "lifevault_backup_progress"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val operation = inputData.getString(BackupWork.KEY_OPERATION) ?: return@withContext Result.failure()
        val uri = inputData.getString(BackupWork.KEY_URI)?.let(Uri::parse) ?: return@withContext Result.failure()
        val encoded = inputData.getString(BackupWork.KEY_PASSWORD) ?: return@withContext Result.failure()
        val wrapped = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
            ?: return@withContext Result.failure()
        if (wrapped.size <= 12) return@withContext Result.failure()
        val passwordBytes = runCatching {
            VaultCrypto.decrypt(VaultCrypto.EncryptedPayload(wrapped.copyOfRange(0, 12), wrapped.copyOfRange(12, wrapped.size)))
        }.getOrElse { return@withContext Result.failure() }
        val password = passwordBytes.toString(Charsets.UTF_8).toCharArray()
        passwordBytes.fill(0)
        try {
            createChannel()
            val title = if (operation == "export") "Creating LifeVault backup" else "Restoring LifeVault backup"
            setForeground(foregroundInfo(title, 0))
            updateNotification(title, 0, "Preparing secure data…")
            setProgress(Data.Builder().putInt(BackupWork.KEY_PROGRESS, 0).putString(BackupWork.KEY_STATUS, "Preparing").build())
            val progress: (Int) -> Unit = { percent ->
                val safe = percent.coerceIn(0, 100)
                updateNotification(title, safe, if (safe == 100) "Finishing…" else "$safe% complete")
                setProgressAsync(Data.Builder().putInt(BackupWork.KEY_PROGRESS, safe).putString(BackupWork.KEY_STATUS, "$safe% complete").build()).get()
            }
            if (operation == "export") {
                LifeVaultBackup.export(applicationContext, uri, password, progress)
            } else {
                val count = LifeVaultBackup.restore(applicationContext, uri, password, progress)
                updateNotification(title, 100, "Restored $count items successfully.")
            }
            updateNotification(title, 100, "Completed successfully.")
            Result.success()
        } catch (error: Exception) {
            updateNotification("LifeVault backup task failed", 0, error.message ?: "Please try again.")
            Result.failure(Data.Builder().putString("error", error.message ?: "Backup task failed").build())
        } finally {
            password.fill('\u0000')
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(channelId, "Backup and restore progress", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun notification(title: String, percent: Int, text: String) =
        NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(percent < 100)
            .setProgress(100, percent, false)
            .build()

    private fun foregroundInfo(title: String, percent: Int): ForegroundInfo {
        val notification = notification(title, percent, "Starting…")
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, notification)
    }

    private fun updateNotification(title: String, percent: Int, text: String) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId, notification(title, percent, text))
    }
}
