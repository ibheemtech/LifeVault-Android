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

@Composable
fun BackupRestoreSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var action by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Create a protected backup to move your LifeVault data to another device.") }
    var busy by remember { mutableStateOf(false) }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                status = "Encrypting your LifeVault backup…"
                try {
                    val secret = password.toCharArray()
                    try { LifeVaultBackup.export(context, uri, secret) }
                    finally { secret.fill(0.toChar()) }
                    status = "Encrypted backup exported successfully."
                } catch (error: Exception) {
                    status = error.message ?: "Backup export failed."
                } finally {
                    password = ""
                    busy = false
                    action = null
                }
            }
        } else {
            password = ""
            action = null
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                status = "Checking and restoring your encrypted backup…"
                try {
                    val secret = password.toCharArray()
                    val count = try { LifeVaultBackup.restore(context, uri, secret) }
                    finally { secret.fill(0.toChar()) }
                    status = "Restore completed. $count backup items were restored. Reopen the affected sections to refresh their contents."
                } catch (error: Exception) {
                    status = error.message ?: "Backup restore failed."
                } finally {
                    password = ""
                    busy = false
                    action = null
                }
            }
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
                "Move your encrypted LifeVault files, diary, notes, passwords, finance records, recordings, captures, calendar data and private folders to another device.",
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
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(status, style = MaterialTheme.typography.bodySmall)
            Text(
                "The .lvbackup file is not a ZIP. It is encrypted with AES-256-GCM and a password-derived key. Restore decrypts the backup and re-encrypts the data for this device. Restore merges data and may replace items with matching IDs.",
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
                            "Create a backup password of at least 10 characters. You will need this exact password to restore the file on another device."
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
                    if (action == "export") Text("Keep this password somewhere safe. LifeVault cannot recover it.", style = MaterialTheme.typography.labelSmall)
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
