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
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.UUID
import androidx.work.WorkManager
import androidx.work.WorkInfo

@Composable
fun BackupRestoreSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var action by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Create a protected backup to move your LifeVault data to another device.") }
    var busy by remember { mutableStateOf(false) }
    var activeWorkId by remember { mutableStateOf<UUID?>(null) }
    var progress by remember { mutableIntStateOf(0) }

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
                finally { secret.fill('\u0000') }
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
                finally { secret.fill('\u0000') }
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

    Card(shape = RoundedCornerShape(22.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null)
            Text("Backup & restore", style = MaterialTheme.typography.titleMedium)
            Text(
                "Move your encrypted LifeVault data to another device. Backup and restore continue in the background.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = { password = ""; action = "export" },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Backup, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Export full encrypted backup")
            }
            OutlinedButton(
                onClick = { password = ""; action = "restore" },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Restore from backup")
            }
            if (busy) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                Text("$progress% complete · continues in background", style = MaterialTheme.typography.labelSmall)
            }
            Text(status, style = MaterialTheme.typography.bodySmall)
            Text(
                "The .lvbackup file is encrypted with AES-256-GCM. Keep your backup password safe; LifeVault cannot recover it.",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }

    if (action != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) { action = null; password = "" } },
            title = { Text(if (action == "export") "Protect your backup" else "Unlock your backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (action == "export")
                            "Create a backup password of at least 10 characters. You will need it to restore this file."
                        else
                            "Enter the password used when this LifeVault backup was created."
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Backup password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && password.length >= if (action == "export") 10 else 1,
                    onClick = {
                        if (action == "export") exportPicker.launch("LifeVault_Backup.lvbackup")
                        else importPicker.launch(arrayOf("*/*"))
                    }
                ) { Text(if (action == "export") "Choose save location" else "Choose backup file") }
            },
            dismissButton = {
                TextButton(onClick = { action = null; password = "" }, enabled = !busy) { Text("Cancel") }
            }
        )
    }
}
