package com.lifevault

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
fun ModuleLockGate(module: String, darkMode: Boolean, onVerified: () -> Unit, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Enter your LifeVault PIN to open $module.") }
    var busy by remember { mutableStateOf(false) }
    val background = if (darkMode) Brush.verticalGradient(listOf(Color(0xFF080D1B), Color(0xFF17264A), Color(0xFF080D1B))) else Brush.verticalGradient(listOf(Color(0xFFF4F7FF), Color(0xFFE7EDFA)))
    val foreground = if (darkMode) Color.White else Color(0xFF172033)
    val muted = if (darkMode) Color(0xFFA6B2C8) else Color(0xFF66738D)
    Box(Modifier.fillMaxSize().background(background).padding(22.dp), contentAlignment = Alignment.Center) {
        Card(shape = RoundedCornerShape(30.dp), colors = CardDefaults.cardColors(containerColor = if (darkMode) Color(0xFF141E33) else Color.White)) {
            Column(Modifier.fillMaxWidth().padding(25.dp), verticalArrangement = Arrangement.spacedBy(15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(shape = RoundedCornerShape(22.dp), color = Color(0xFF293D78)) {
                    Icon(Icons.Rounded.Security, null, tint = Color.White, modifier = Modifier.padding(17.dp).size(34.dp))
                }
                Text("LIFEvault  /  PRIVATE ACCESS", color = Color(0xFF9EAEFF), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("$module is locked", style = MaterialTheme.typography.headlineSmall, color = foreground, fontWeight = FontWeight.Bold)
                Text("This area is protected by your personal security PIN.", color = muted, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(AppSecurityStore.pinLength(context)) },
                    label = { Text("Enter security PIN") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                )
                Button(
                    enabled = !busy && pin.length == AppSecurityStore.pinLength(context),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    onClick = {
                        scope.launch {
                            busy = true
                            val wait = ModuleLockStoreWait.remaining(context)
                            if (wait > 0) status = "Please wait before trying again."
                            else if (withContext(Dispatchers.Default) { AppSecurityStore.verifyPin(context, pin) }) {
                                ModuleLockStoreWait.reset(context)
                                onVerified()
                            } else {
                                ModuleLockStoreWait.failed(context)
                                status = "Incorrect PIN. Try again."
                            }
                            pin = ""
                            busy = false
                        }
                    }
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    else {
                        Icon(Icons.Rounded.Fingerprint, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock private area")
                    }
                }
                Text(status, color = muted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onBack) { Text("Go back") }
                Text("YOUR DATA STAYS IN YOUR VAULT", color = muted, style = MaterialTheme.typography.labelSmall)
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
