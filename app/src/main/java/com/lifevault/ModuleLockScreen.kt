package com.lifevault

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ModuleLockStore {
    private const val PREFS = "lifevault_module_locks"
    private val protected = setOf("Diary", "Finance", "Passwords", "Files", "Notes")
    fun modules(): List<String> = protected.toList()
    fun isEnabled(context: Context, module: String): Boolean =
        module in protected && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(module, false)
    fun setEnabled(context: Context, module: String, enabled: Boolean) {
        require(module in protected)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(module, enabled).apply()
    }
}

@Composable
fun ModuleLockGate(
    module: String,
    darkMode: Boolean,
    onVerified: () -> Unit,
    onBack: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Enter your LifeVault PIN to open $module.") }
    var busy by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB)).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = if (darkMode) Color(0xFF151D2E) else Color.White)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Lock, null, tint = Color(0xFF8B9CFF), modifier = Modifier.size(34.dp))
                Text("$module is locked", style = MaterialTheme.typography.titleLarge, color = if (darkMode) Color.White else Color(0xFF172033))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(AppSecurityStore.pinLength(context)) },
                    label = { Text("LifeVault PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = !busy && pin.length == AppSecurityStore.pinLength(context),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            busy = true
                            val wait = ModuleLockStoreWait.remaining(context)
                            if (wait > 0) status = "Please wait before trying again."
                            else if (withContext(Dispatchers.Default) { AppSecurityStore.verifyPin(context, pin) }) {
                                ModuleLockStoreWait.reset(context); onVerified()
                            } else {
                                ModuleLockStoreWait.failed(context)
                                status = "Incorrect PIN. Try again."
                            }
                            pin = ""; busy = false
                        }
                    }
                ) { Text(if (busy) "Checking…" else "Unlock module") }
                Text(status, color = if (darkMode) Color(0xFFA6B2C8) else Color(0xFF65718A), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onBack) { Text("Go back") }
            }
        }
    }
}

private object ModuleLockStoreWait {
    private const val PREFS = "lifevault_module_lock_attempts"
    fun remaining(context: Context) = (context.getSharedPreferences(PREFS, 0).getLong("until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
    fun failed(context: Context) {
        val p = context.getSharedPreferences(PREFS, 0)
        val count = p.getInt("count", 0) + 1
        val delay = when { count < 5 -> 0L; count == 5 -> 30_000L; count == 6 -> 60_000L; count == 7 -> 120_000L; else -> 300_000L }
        p.edit().putInt("count", count).putLong("until", System.currentTimeMillis() + delay).apply()
    }
    fun reset(context: Context) { context.getSharedPreferences(PREFS, 0).edit().clear().apply() }
}
