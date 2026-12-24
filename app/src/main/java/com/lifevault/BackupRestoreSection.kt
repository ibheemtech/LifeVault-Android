package com.lifevault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.lifevault.security.LifeVaultBackup
import kotlinx.coroutines.launch\nimport kotlinx.coroutines.delay\nimport java.util.UUID\nimport androidx.work.WorkManager\nimport androidx.work.WorkInfo

@Composable
fun BackupRestoreSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var action by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Create a protected backup to move your LifeVault data to another device.") }
    var busy by remember { mutableStateOf(false) }\n    var activeWorkId by remember { mutableStateOf<UUID?>(null) }\n    var progress by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeWorkId) {
        val id = activeWorkId ?: return@LaunchedEffect
        while (true) {
            val info = runCatching { WorkManager.getInstance(context).getWorkInfoById(id).get() }.getOrNull()
            if (info != null) {
                progress = info.progress.getInt(BackupWork.KEY_PROGRESS, progress)
                status = info.progress.getString(BackupWork.KEY_STATUS)
                    ?: when (info.state) {
                        WorkInfo.State.ENQUEUED -> "Waiting to run in background…"
                        WorkInfo.State.RUNNING -> "Working in background…"
                        WorkInfo.State.SUCCEEDED -> "Backup task completed successfully."
                        WorkInfo.State.FAILED -> info.outputData.getString("error") ?: "Backup task failed."
                        WorkInfo.State.CANCELLED -> "Backup task cancelled."
                        else -> status
                    }
                if (info.state.isFinished) {
                    busy = false
                    activeWorkId = null
                    progress = if (info.state == WorkInfo.State.SUCCEEDED) 100 else 0
                    break
                }
            }
            delay(700)
        }
    }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            runCatching {
                runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                val secret = password.toCharArray()
                try { activeWorkId = BackupWork.enqueue(context, "export", uri, secret) }
                finally { secret.fill('\\u0000') }
                busy = true
                progress = 0
                status = "Backup queued. It will continue in the background; watch the LifeVault notification for progress."
            }.onFailure { status = it.message ?: "Could not start backup."; busy = false }
            password = ""
            action = null
        } else {
            password = ""
            action = null
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val secret = password.toCharArray()
                try { activeWorkId = BackupWork.enqueue(context, "restore", uri, secret) }
                finally { secret.fill('\\u0000') }
                busy = true
                progress = 0
                status = "Restore queued. It will continue in the background; watch the LifeVault notification for progress."
            }.onFailure { status = it.message ?: "Could not start restore."; busy = false }
            password = ""
            action = null
        } else {
            password = ""
            action = null
        }
    }
