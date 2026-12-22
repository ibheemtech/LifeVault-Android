package com.lifevault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(
    darkMode: Boolean,
    onTheme: (Boolean) -> Unit,
    backgroundStyle: String,
    onBackground: (String) -> Unit,
    selectedIcon: String,
    onIcon: (String) -> Unit,
    splashEnabled: Boolean,
    onSplash: (Boolean) -> Unit,
    biometricEnabled: Boolean,
    onBiometric: (Boolean) -> Unit,
    moduleLocks: Map<String, Boolean>,
    onModuleLock: (String, Boolean) -> Unit,
    accountEmail: String,
    authToken: String,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingLock by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var lockPin by remember { mutableStateOf("") }
    var lockStatus by remember { mutableStateOf("") }
    var lockBusy by remember { mutableStateOf(false) }
    val page = if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB)
    val card = if (darkMode) Color(0xFF151D2E) else Color.White
    val text = if (darkMode) Color.White else Color(0xFF172033)
    val muted = if (darkMode) Color(0xFFA6B2C8) else Color(0xFF65718A)
    Column(Modifier.fillMaxSize().background(page).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = text) }
            Column(Modifier.weight(1f)) {
                Text("Personalise LifeVault", color = text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Make your private space feel like yours.", color = muted, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Rounded.Tune, null, tint = Color(0xFF8B9CFF))
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = card)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Appearance", color = text, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Dark appearance", color = text)
                        Text("Switch between light and dark mode.", color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = darkMode, onCheckedChange = onTheme)
                }
                Divider(color = muted.copy(alpha = .2f))
                Text("Choose your background", color = text, fontWeight = FontWeight.SemiBold)
                listOf("Midnight", "Aurora", "Sunset", "Forest").forEach { name ->
                    val swatch = when (name) {
                        "Aurora" -> listOf(Color(0xFF071B26), Color(0xFF176B70))
                        "Sunset" -> listOf(Color(0xFF241326), Color(0xFF8A4160))
                        "Forest" -> listOf(Color(0xFF0B211B), Color(0xFF27634A))
                        else -> listOf(Color(0xFF090D18), Color(0xFF283A70))
                    }
                    Row(
                        Modifier.fillMaxWidth().background(if (backgroundStyle == name) Color(0xFF8B9CFF).copy(alpha = .15f) else Color.Transparent, RoundedCornerShape(14.dp)).clickable { onBackground(name) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(46.dp, 34.dp).background(Brush.linearGradient(swatch), RoundedCornerShape(9.dp)))
                        Spacer(Modifier.width(12.dp))
                        Text(name, color = text, modifier = Modifier.weight(1f))
                        if (backgroundStyle == name) Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF8B9CFF))
                    }
                }
            }
        }
        var lockSeconds by remember { mutableStateOf((context.getSharedPreferences("lifevault_appearance", 0).getLong("auto_lock_timeout_ms", 300_000L) / 1000L).toString()) }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = card)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Automatic app lock", color = text, fontWeight = FontWeight.Bold)
                Text("Choose how quickly LifeVault locks after you leave the app. Returning will require your normal PIN or biometric.", color = muted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(0L, 30L, 60L, 120L, 300L).forEach { seconds ->
                        val label = when (seconds) { 0L -> "Now"; 30L -> "30s"; 60L -> "1m"; 120L -> "2m"; else -> "5m" }
                        OutlinedButton(onClick = {
                            context.getSharedPreferences("lifevault_appearance", 0).edit().putLong("auto_lock_timeout_ms", seconds * 1000L).apply()
                            lockSeconds = seconds.toString()
                        }, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)) { Text(label) }
                    }
                }
                OutlinedTextField(
                    value = lockSeconds,
                    onValueChange = { value -> if (value.length <= 5 && value.all(Char::isDigit)) lockSeconds = value },
                    label = { Text("Custom timeout in seconds") },
                    supportingText = { Text("Enter 0 for immediate locking. Maximum 86,400 seconds (24 hours).") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = {
                    val seconds = lockSeconds.toLongOrNull()
                    if (seconds != null && seconds in 0L..86_400L) {
                        context.getSharedPreferences("lifevault_appearance", 0).edit().putLong("auto_lock_timeout_ms", seconds * 1000L).apply()
                        lockStatus = "Automatic lock timeout saved."
                    } else lockStatus = "Enter a number from 0 to 86,400."
                }, modifier = Modifier.fillMaxWidth()) { Text("Save lock timeout") }
                Text(lockStatus, color = muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = card)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("App icon", color = text, fontWeight = FontWeight.Bold)
                Text("Choose the icon shown on your phone's home screen and app drawer. Your launcher may take a moment to refresh it.", color = muted, style = MaterialTheme.typography.bodySmall)
                val choices = listOf(
                    Triple("blue", "Modern Blue", Color(0xFF087BFF)),
                    Triple("light", "Clean Light", Color(0xFFEAF1FF)),
                    Triple("gold", "Premium Gold", Color(0xFFD6A642)),
                    Triple("green", "Neo Green", Color(0xFF20C982)),
                    Triple("purple", "Cloud Purple", Color(0xFF8C55F6))
                )
                choices.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (id, name, color) ->
                            Card(
                                modifier = Modifier.weight(1f).clickable { onIcon(id) },
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = if (selectedIcon == id) Color(0xFF8B9CFF).copy(alpha = .18f) else page)
                            ) {
                                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(34.dp).background(color, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Lock, null, tint = if (id == "light" || id == "gold") Color(0xFF172033) else Color.White)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(name, color = text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        if (selectedIcon == id) Text("Selected", color = Color(0xFF8B9CFF), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = card)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Welcome animation", color = text, fontWeight = FontWeight.Bold)
                    Text("Show a short animated LifeVault intro when the app opens.", color = muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = splashEnabled, onCheckedChange = onSplash)
            }
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = card)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Biometric unlock", color = text, fontWeight = FontWeight.Bold)
                    Text("Use fingerprint or supported face unlock after the app PIN. PIN remains available as a fallback.", color = muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = biometricEnabled, onCheckedChange = onBiometric)
            }
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = card)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Individual module locks", color = text, fontWeight = FontWeight.Bold)
                Text("Require your LifeVault PIN before opening selected private spaces. Each module locks again when you leave it.", color = muted, style = MaterialTheme.typography.bodySmall)
                moduleLocks.forEach { (name, enabled) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, color = text)
                            Text(if (enabled) "PIN required" else "No separate lock", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(checked = enabled, onCheckedChange = { requested -> pendingLock = name to requested; lockPin = ""; lockStatus = "Confirm your LifeVault PIN to change this setting." })
                    }
                }
            }
        }
        BackupRestoreSection()
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = card)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Account & security", color = text, fontWeight = FontWeight.Bold)
                Text("Signed in as $accountEmail", color = muted, style = MaterialTheme.typography.bodySmall)
                var currentPassword by remember { mutableStateOf("") }
                var newEmail by remember(accountEmail) { mutableStateOf(accountEmail) }
                var newPassword by remember { mutableStateOf("") }
                var accountStatus by remember { mutableStateOf("Verify your current account password before making changes.") }
                var accountBusy by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = currentPassword, onValueChange = { currentPassword = it },
                    label = { Text("Current account password") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newEmail, onValueChange = { newEmail = it.trim() },
                    label = { Text("New email address") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = !accountBusy && currentPassword.isNotBlank() && newEmail.isNotBlank() && newEmail != accountEmail,
                    onClick = {
                        scope.launch {
                            accountBusy = true
                            val result = AuthApi.changeEmail(authToken, currentPassword, newEmail.trim())
                            accountStatus = result.message
                            if (result.success) {
                                onEmailChanged(newEmail.trim())
                                currentPassword = ""
                            }
                            accountBusy = false
                        }
                    }, modifier = Modifier.fillMaxWidth()
                ) { Text("Update email") }
                Divider(color = muted.copy(alpha = .2f))
                OutlinedTextField(
                    value = newPassword, onValueChange = { newPassword = it },
                    label = { Text("New password (12+ characters)") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = !accountBusy && currentPassword.isNotBlank() && newPassword.length >= 12,
                    onClick = {
                        scope.launch {
                            accountBusy = true
                            val result = AuthApi.changePassword(authToken, currentPassword, newPassword)
                            accountStatus = result.message
                            if (result.success) {
                                currentPassword = ""
                                newPassword = ""
                                onPasswordChanged()
                            }
                            accountBusy = false
                        }
                    }, modifier = Modifier.fillMaxWidth()
                ) { Text("Change password") }
                Text(accountStatus, color = muted, style = MaterialTheme.typography.bodySmall)
                if (accountBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Changing your password signs this device out so you can sign in again with the new password.", color = muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        Text("Your appearance, security and welcome-animation preferences are saved on this device.", color = muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(12.dp))
    }
    pendingLock?.let { (moduleName, requestedEnabled) ->
        AlertDialog(
            onDismissRequest = { if (!lockBusy) pendingLock = null },
            title = { Text("Confirm security change") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enter your LifeVault PIN to " + (if (requestedEnabled) "enable" else "disable") + " the " + moduleName + " lock.")
                    OutlinedTextField(
                        value = lockPin,
                        onValueChange = { lockPin = it.filter(Char::isDigit).take(AppSecurityStore.pinLength(context)) },
                        label = { Text("LifeVault PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (lockStatus.isNotBlank()) Text(lockStatus, color = muted, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !lockBusy && lockPin.length == AppSecurityStore.pinLength(context),
                    onClick = {
                        scope.launch {
                            lockBusy = true
                            val valid = withContext(Dispatchers.Default) { AppSecurityStore.verifyPin(context, lockPin) }
                            if (valid) {
                                onModuleLock(moduleName, requestedEnabled)
                                pendingLock = null
                                lockPin = ""
                            } else {
                                lockPin = ""
                                lockStatus = "That PIN is incorrect. Please try again."
                            }
                            lockBusy = false
                        }
                    }
                ) { Text(if (lockBusy) "Checking…" else "Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { if (!lockBusy) pendingLock = null }, enabled = !lockBusy) { Text("Cancel") }
            }
        )
    }
}
