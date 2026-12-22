package com.lifevault

import android.os.Bundle
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.lifevault.security.EncryptedFileStore
import com.lifevault.security.VaultFileInfo

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LifeVaultApp() }
    }

    fun applyLauncherIcon(alias: String) {
        val aliases = mapOf("blue" to ".LauncherBlue", "light" to ".LauncherLight", "gold" to ".LauncherGold", "green" to ".LauncherGreen", "purple" to ".LauncherPurple")
        aliases.forEach { (key, className) ->
            packageManager.setComponentEnabledSetting(
                ComponentName(this, packageName + className),
                if (key == alias) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}

private data class VaultModule(val title: String, val subtitle: String, val icon: ImageVector)
private data class VaultSearchMatch(val module: String, val title: String, val detail: String)

@Composable
private fun LifeVaultApp() {
    val context = LocalContext.current
    val appScope = rememberCoroutineScope()
    val host = context as? androidx.fragment.app.FragmentActivity
    val preferences = remember { context.getSharedPreferences("lifevault_appearance", 0) }
    var token by remember { mutableStateOf<String?>(null) }
    var accountEmail by remember { mutableStateOf("") }
    var initialized by remember { mutableStateOf(false) }
    var pinSetup by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var biometricEnabled by remember { mutableStateOf(preferences.getBoolean("biometric_unlock", false)) }
    var darkMode by remember { mutableStateOf(preferences.getBoolean("dark_mode", true)) }
    var selectedModule by remember { mutableStateOf<String?>(null) }
    var moduleBeforeLock by remember { mutableStateOf<String?>(null) }
    var unlockedModules by remember { mutableStateOf<Set<String>>(emptySet()) }
    var backgroundStyle by remember { mutableStateOf(preferences.getString("background_style", "Midnight") ?: "Midnight") }
    var selectedIcon by remember { mutableStateOf(preferences.getString("launcher_icon", "blue") ?: "blue") }
    var splashEnabled by remember { mutableStateOf(preferences.getBoolean("splash_enabled", true)) }
    LaunchedEffect(Unit) {
        val session = AppSecurityStore.loadSession(context)
        if (session != null) {
            accountEmail = session.first
            token = session.second
            pinSetup = !AppSecurityStore.hasPin(context)
            locked = !pinSetup
        } else {
            AppSecurityStore.clearAll(context)
        }
        initialized = true
    }
    var backgroundLockJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    DisposableEffect(host, token, pinSetup) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    // External document/photo pickers briefly stop this Activity. Do not lock
                    // immediately: let Activity Result return to the same screen and save/import.
                    if (token != null && !pinSetup) {
                        backgroundLockJob?.cancel()
                        val timeoutMs = preferences.getLong("auto_lock_timeout_ms", 5 * 60 * 1000L)
                        if (timeoutMs <= 0L) {
                            moduleBeforeLock = selectedModule
                            locked = true
                            selectedModule = null
                        } else {
                            backgroundLockJob = appScope.launch {
                                kotlinx.coroutines.delay(timeoutMs)
                                moduleBeforeLock = selectedModule
                                locked = true
                                selectedModule = null
                            }
                        }
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    backgroundLockJob?.cancel()
                    backgroundLockJob = null
                }
                else -> Unit
            }
        }
        host?.lifecycle?.addObserver(observer)
        onDispose {
            backgroundLockJob?.cancel()
            host?.lifecycle?.removeObserver(observer)
        }
    }
    BackHandler(enabled = token != null && !locked && selectedModule != null) {
        selectedModule = null
    }
    val background = when (backgroundStyle) {
        "Aurora" -> Color(0xFF071B26)
        "Sunset" -> Color(0xFF241326)
        "Forest" -> Color(0xFF0B211B)
        else -> if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB)
    }
    val surface = if (darkMode) Color(0xFF151D2E) else Color.White
    val foreground = if (darkMode) Color(0xFFF4F7FF) else Color(0xFF172033)
    val muted = if (darkMode) Color(0xFFA6B2C8) else Color(0xFF65718A)
    MaterialTheme(colorScheme = if (darkMode) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize(), color = background) {
            when {
                !initialized -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                token == null -> AuthScreen(
                    darkMode, { darkMode = it; preferences.edit().putBoolean("dark_mode", it).apply() }, foreground, muted, surface,
                    onSignedIn = { email, accessToken ->
                        runCatching { AppSecurityStore.saveSession(context, email, accessToken) }.onSuccess {
                            accountEmail = email
                            token = accessToken
                            pinSetup = !AppSecurityStore.hasPin(context)
                            locked = !pinSetup
                        }
                    }
                )
                pinSetup -> PinSetupScreen(darkMode, foreground, muted, surface) { pin, useBiometric ->
                    AppSecurityStore.setPin(context, pin)
                    preferences.edit().putBoolean("biometric_unlock", useBiometric).apply()
                    biometricEnabled = useBiometric
                    pinSetup = false
                    locked = false
                }
                locked -> PinUnlockScreen(
                    darkMode, foreground, muted, surface, biometricEnabled, accountEmail, token.orEmpty(),
                    onUnlocked = {
                        locked = false
                        if (selectedModule == null) selectedModule = moduleBeforeLock
                        moduleBeforeLock = null
                    },
                    onPinRecovered = { recoveredEmail, recoveredToken, newPin ->
                        AppSecurityStore.setPin(context, newPin)
                        AppSecurityStore.saveSession(context, recoveredEmail, recoveredToken)
                        accountEmail = recoveredEmail
                        token = recoveredToken
                        locked = false
                        if (selectedModule == null) selectedModule = moduleBeforeLock
                        moduleBeforeLock = null
                    },
                    onSignOut = {
                        val savedToken = token
                        AppSecurityStore.clearAll(context)
                        token = null; accountEmail = ""; selectedModule = null; pinSetup = false; locked = false
                        if (savedToken != null) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { AuthApi.logout(savedToken) }
                    },
                    onBiometric = {
                        val activity = host
                        if (activity == null) false else {
                            val manager = androidx.biometric.BiometricManager.from(activity)
                            if (manager.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) false
                            else {
                                val prompt = androidx.biometric.BiometricPrompt(activity, activity.mainExecutor,
                                    object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                        override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                                            appScope.launch {
                                                val validation = AuthApi.profile(token.orEmpty())
                                                if (validation.httpCode == 401 || validation.httpCode == 403) {
                                                    AppSecurityStore.clearAll(context)
                                                    token = null; accountEmail = ""; selectedModule = null; pinSetup = false; locked = false
                                                } else {
                                                    locked = false
                                                    if (selectedModule == null) selectedModule = moduleBeforeLock
                                                    moduleBeforeLock = null
                                                }
                                            }
                                        }
                                    })
                                prompt.authenticate(androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                                    .setTitle("Unlock LifeVault")
                                    .setSubtitle("Verify your identity to access your private vault")
                                    .setNegativeButtonText("Use PIN")
                                    .build())
                                true
                            }
                        }
                    }
                )
                else -> Dashboard(
                    darkMode, { darkMode = it }, foreground, muted, surface, accountEmail,
                    onModule = { selectedModule = it },
                    onLogout = {
                        val oldToken = token
                        AppSecurityStore.clearSession(context)
                        token = null; accountEmail = ""; selectedModule = null
                        pinSetup = false; locked = false
                        if (oldToken != null) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { AuthApi.logout(oldToken) }
                    },
                    backgroundStyle = backgroundStyle,
                    onSettings = { selectedModule = "Settings" }
                )
            }
        }
    }
    selectedModule?.let { module ->
        if (ModuleLockStore.isEnabled(context, module) && module !in unlockedModules) {
            ModuleLockGate(module, darkMode, onVerified = { unlockedModules = unlockedModules + module }, onBack = { selectedModule = null })
        } else if (module == "Settings") {
            SettingsScreen(
                darkMode = darkMode,
                onTheme = { darkMode = it; preferences.edit().putBoolean("dark_mode", it).apply() },
                backgroundStyle = backgroundStyle,
                onBackground = { backgroundStyle = it; preferences.edit().putString("background_style", it).apply() },
                selectedIcon = selectedIcon,
                onIcon = { selectedIcon = it; preferences.edit().putString("launcher_icon", it).apply(); (context as? MainActivity)?.applyLauncherIcon(it) },
                splashEnabled = splashEnabled,
                onSplash = { splashEnabled = it; preferences.edit().putBoolean("splash_enabled", it).apply() },
                biometricEnabled = biometricEnabled,
                onBiometric = { biometricEnabled = it; preferences.edit().putBoolean("biometric_unlock", it).apply() },
                moduleLocks = ModuleLockStore.modules().associateWith { ModuleLockStore.isEnabled(context, it) },
                onModuleLock = { name, enabled -> ModuleLockStore.setEnabled(context, name, enabled); unlockedModules = unlockedModules - name },
                accountEmail = accountEmail,
                authToken = token.orEmpty(),
                onEmailChanged = { updatedEmail ->
                    accountEmail = updatedEmail
                    AppSecurityStore.saveSession(context, updatedEmail, token.orEmpty())
                },
                onPasswordChanged = {
                    AppSecurityStore.clearAll(context)
                    token = null
                    accountEmail = ""
                    selectedModule = null
                    pinSetup = false
                    locked = false
                    unlockedModules = emptySet()
                },
                onBack = { selectedModule = null }
            )
        } else if (module == "Files") FilesVaultScreen(onBack = { selectedModule = null })
        else if (module == "Alarms") AlarmScreen(onBack = { selectedModule = null })
        else if (module == "Diary") DiaryScreen(onBack = { selectedModule = null })
        else if (module == "Notes") NotesScreen(onBack = { selectedModule = null })
        else if (module == "Scanner") DocumentScannerScreen(onBack = { selectedModule = null })
        else if (module == "Recorder") VoiceRecorderScreen(onBack = { selectedModule = null })
        else if (module == "Camera") PrivateCameraScreen(onBack = { selectedModule = null })
        else if (module == "Calendar") CalendarScreen(onBack = { selectedModule = null })
        else if (module == "Finance") FinanceScreen(onBack = { selectedModule = null })
        else if (module == "Passwords") PasswordsScreen(onBack = { selectedModule = null })
        else if (module == "AI Assistant") LifeVaultAiScreen(onBack = { selectedModule = null })
        else if (module == "Translator") TranslatorScreen(authToken = token.orEmpty(), onBack = { selectedModule = null })
        else AlertDialog(onDismissRequest = { selectedModule = null }, title = { Text(module) }, text = { Text("This space is planned. We are building its secure functions next.") }, confirmButton = { TextButton(onClick = { selectedModule = null }) { Text("OK") } })
    }
}

@Composable
private fun PinSetupScreen(darkMode: Boolean, foreground: Color, muted: Color, surface: Color, onSave: (String, Boolean) -> Unit) {
    var length by remember { mutableIntStateOf(6) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var biometric by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("A 6-digit PIN is recommended.") }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(if (darkMode) listOf(Color(0xFF080D1B), Color(0xFF19284A), Color(0xFF080D1B)) else listOf(Color(0xFFF5F7FC), Color(0xFFE5ECF8)))).padding(22.dp), verticalArrangement = Arrangement.Center) {
        Card(shape = RoundedCornerShape(30.dp), colors = CardDefaults.cardColors(containerColor = surface), elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Icon(Icons.Rounded.Security, null, tint = Color(0xFF8B9CFF), modifier = Modifier.size(34.dp))
                Text("Secure your LifeVault", color = foreground, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("After this setup, use your PIN whenever you reopen the app. Your email and password will not be needed each time.", color = muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = length == 4, onClick = { length = 4; pin = ""; confirm = ""; message = "4 digits are less secure." }, label = { Text("4 digits") })
                    FilterChip(selected = length == 6, onClick = { length = 6; pin = ""; confirm = ""; message = "6 digits recommended." }, label = { Text("6 digits") })
                }
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(length) }, label = { Text("Create security PIN") }, leadingIcon = { Icon(Icons.Rounded.Lock, null) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                OutlinedTextField(confirm, { confirm = it.filter(Char::isDigit).take(length) }, label = { Text("Confirm security PIN") }, leadingIcon = { Icon(Icons.Rounded.Security, null) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enable fingerprint / face unlock", color = foreground)
                        Text("Only works if supported and enrolled on this device.", color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = biometric, onCheckedChange = { biometric = it })
                }
                Text(message, color = muted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    message = when {
                        pin.length != length -> "Enter exactly " + length + " digits."
                        pin != confirm -> "The PIN entries do not match."
                        else -> { onSave(pin, biometric); "PIN saved." }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Save PIN and continue") }
            }
        }
    }
}

@Composable
private fun PinUnlockScreen(darkMode: Boolean, foreground: Color, muted: Color, surface: Color, biometricEnabled: Boolean, accountEmail: String, sessionToken: String, onUnlocked: () -> Unit, onPinRecovered: (String, String, String) -> Unit, onSignOut: () -> Unit, onBiometric: () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Enter your LifeVault PIN to unlock.") }
    var busy by remember { mutableStateOf(false) }
    var biometricAvailable by remember { mutableStateOf(false) }
    var showRecovery by remember { mutableStateOf(false) }
    var recoveryPassword by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmNewPin by remember { mutableStateOf("") }
    LaunchedEffect(biometricEnabled) {
        val host = context as? androidx.fragment.app.FragmentActivity
        biometricAvailable = biometricEnabled && host != null &&
            androidx.biometric.BiometricManager.from(host).canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
    }
    Column(Modifier.fillMaxSize().background(if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB)).padding(22.dp), verticalArrangement = Arrangement.Center) {
        Card(shape = RoundedCornerShape(25.dp), colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Lock, null, tint = Color(0xFF8B9CFF), modifier = Modifier.size(36.dp))
                Text("Welcome back", color = foreground, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Your encrypted session is saved on this device.", color = muted)
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(AppSecurityStore.pinLength(context)) }, label = { Text("Security PIN") }, leadingIcon = { Icon(Icons.Rounded.Lock, null) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                Button(enabled = !busy && pin.length == AppSecurityStore.pinLength(context), onClick = {
                    scope.launch {
                        busy = true
                        val wait = AppSecurityStore.lockoutRemaining(context)
                        if (wait > 0) message = "Too many attempts. Wait " + ((wait / 1000L) + 1) + " seconds."
                        else if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { AppSecurityStore.verifyPin(context, pin) }) {
                            AppSecurityStore.resetPinFailures(context)
                            val validation = AuthApi.profile(sessionToken)
                            if (validation.httpCode == 401 || validation.httpCode == 403) {
                                message = "Your account session has expired. Please sign in again."
                                onSignOut()
                            } else {
                                if (!validation.success) message = "Offline mode: session could not be checked. Your encrypted vault remains available on this device."
                                onUnlocked()
                            }
                        }
                        else { val delayMs = AppSecurityStore.recordPinFailure(context); message = if (delayMs > 0) "Incorrect PIN. Wait " + (delayMs / 1000L) + " seconds." else "Incorrect PIN. Try again." }
                        pin = ""; busy = false
                    }
                }, modifier = Modifier.fillMaxWidth()) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Unlock") }
                if (biometricAvailable) OutlinedButton(onClick = { onBiometric() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Use fingerprint / face")
                }
                Text(message, color = muted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { showRecovery = true }) { Text("Forgot PIN? Recover with account password") }
                TextButton(onClick = onSignOut) { Text("Sign out instead") }
            }
        }
    }
    if (showRecovery) {
        AlertDialog(
            onDismissRequest = { if (!busy) showRecovery = false },
            title = { Text("Recover your PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Verify your LifeVault account password. This contacts the LifeVault API; your existing PIN is not bypassed until the password is accepted.")
                    OutlinedTextField(value = accountEmail, onValueChange = {}, readOnly = true, label = { Text("Account email") }, singleLine = true)
                    OutlinedTextField(value = recoveryPassword, onValueChange = { recoveryPassword = it }, label = { Text("Account password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = newPin, onValueChange = { newPin = it.filter(Char::isDigit).take(AppSecurityStore.pinLength(context)) }, label = { Text("New PIN") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = confirmNewPin, onValueChange = { confirmNewPin = it.filter(Char::isDigit).take(AppSecurityStore.pinLength(context)) }, label = { Text("Confirm new PIN") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && recoveryPassword.isNotBlank() && newPin.length == AppSecurityStore.pinLength(context) && newPin == confirmNewPin, onClick = {
                    scope.launch {
                        busy = true
                        message = "Verifying account password…"
                        val result = AuthApi.login(accountEmail, recoveryPassword)
                        if (result.success && result.token != null) {
                            onPinRecovered(accountEmail, result.token, newPin)
                            showRecovery = false
                            recoveryPassword = ""; newPin = ""; confirmNewPin = ""
                        } else {
                            message = "Recovery failed: " + result.message
                        }
                        busy = false
                    }
                }) { Text(if (busy) "Verifying…" else "Verify and reset PIN") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { showRecovery = false; recoveryPassword = ""; newPin = ""; confirmNewPin = "" }) { Text("Cancel") } }
        )
    }
}
@Composable
private fun AuthScreen(
    darkMode: Boolean,
    onTheme: (Boolean) -> Unit,
    foreground: Color,
    muted: Color,
    surface: Color,
    onSignedIn: (String, String) -> Unit
) {
    var isRegister by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var revealPassword by remember { mutableStateOf(false) }
    var revealConfirmPassword by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Sign in to access your private space.") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().background(if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB))
            .padding(22.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(17.dp), color = Color(0xFF283A70)) {
                Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.padding(14.dp).size(28.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("LIFEvault", color = foreground, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("YOUR LIFE. YOUR PRIVATE SPACE.", color = muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
            Switch(checked = darkMode, onCheckedChange = onTheme)
        }
        Spacer(Modifier.height(30.dp))
        Card(shape = RoundedCornerShape(30.dp), colors = CardDefaults.cardColors(containerColor = surface), elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text(if (isRegister) "Create your secure account" else "Welcome back", color = foreground, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(if (isRegister) "Create your LifeVault login." else "Sign in to continue to your vault.", color = muted)
                OutlinedTextField(email, { email = it }, label = { Text("Email address") }, leadingIcon = { Icon(Icons.Rounded.Email, null) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, leadingIcon = { Icon(Icons.Rounded.Lock, null) }, trailingIcon = { IconButton(onClick = { revealPassword = !revealPassword }) { Icon(if (revealPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Show or hide password") } }, singleLine = true, visualTransformation = if (revealPassword) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                if (isRegister) {
                    OutlinedTextField(confirmPassword, { confirmPassword = it }, label = { Text("Confirm password") }, trailingIcon = { IconButton(onClick = { revealConfirmPassword = !revealConfirmPassword }) { Icon(if (revealConfirmPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Show or hide password") } }, singleLine = true, visualTransformation = if (revealConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                    Text("Use at least 12 characters.", color = muted, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    enabled = !busy,
                    onClick = {
                        val cleanEmail = email.trim()
                        when {
                            !cleanEmail.contains("@") -> status = "Enter a valid email address."
                            password.isBlank() -> status = "Enter your password."
                            isRegister && password.length < 12 -> status = "Your password must be at least 12 characters."
                            isRegister && password != confirmPassword -> status = "The passwords do not match."
                            else -> scope.launch {
                                busy = true
                                status = if (isRegister) "Creating account…" else "Signing in…"
                                val result = if (isRegister) AuthApi.register(cleanEmail, password) else AuthApi.login(cleanEmail, password)
                                status = result.message
                                if (result.success && !isRegister && result.token != null) onSignedIn(cleanEmail, result.token)
                                if (result.success && isRegister) {
                                    isRegister = false
                                    status = "Account created. Sign in with your new account."
                                    confirmPassword = ""
                                }
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(15.dp)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
                    else Text(if (isRegister) "Create account" else "Sign in")
                }
                TextButton(onClick = { isRegister = !isRegister; status = if (isRegister) "Sign in to your account." else "Create a new account."; password = ""; confirmPassword = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (isRegister) "Already have an account? Sign in" else "New to LifeVault? Create account")
                }
                Text(status, color = muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Your password is sent only to the LifeVault HTTPS API for authentication. Never share it with anyone.", color = muted, style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dashboard(
    darkMode: Boolean,
    onTheme: (Boolean) -> Unit,
    foreground: Color,
    muted: Color,
    surface: Color,
    email: String,
    onModule: (String) -> Unit,
    onLogout: () -> Unit,
    backgroundStyle: String,
    onSettings: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val context = LocalContext.current
    var matchingVaultFiles by remember { mutableStateOf<List<VaultFileInfo>>(emptyList()) }
    var matchingVaultItems by remember { mutableStateOf<List<VaultSearchMatch>>(emptyList()) }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            matchingVaultFiles = emptyList()
            matchingVaultItems = emptyList()
        } else {
            matchingVaultFiles = runCatching {
                val folders = EncryptedFileStore.listFolders(context)
                folders.flatMap { EncryptedFileStore.listFiles(context, it.id) }
                    .filter { it.name.contains(searchQuery, ignoreCase = true) }
                    .take(8)
            }.getOrDefault(emptyList())
            val matches = mutableListOf<VaultSearchMatch>()
            runCatching { EncryptedNoteStore.list(context) }.getOrDefault(emptyList())
                .filter { it.title.contains(searchQuery, true) || it.body.contains(searchQuery, true) }
                .take(8).forEach { matches += VaultSearchMatch("Notes", it.title, it.body.take(90)) }
            runCatching { EncryptedPasswordStore.list(context) }.getOrDefault(emptyList())
                .filter { it.title.contains(searchQuery, true) || it.username.contains(searchQuery, true) || it.website.contains(searchQuery, true) }
                .take(8).forEach { matches += VaultSearchMatch("Passwords", it.title, listOf(it.username, it.website).filter { value -> value.isNotBlank() }.joinToString(" • ")) }
            runCatching { EncryptedFinanceStore.list(context) }.getOrDefault(emptyList())
                .filter { it.category.contains(searchQuery, true) || it.note.contains(searchQuery, true) || it.type.contains(searchQuery, true) }
                .take(8).forEach { matches += VaultSearchMatch("Finance", it.category, it.type + " transaction") }
            runCatching { EncryptedReminderStore.list(context) }.getOrDefault(emptyList())
                .filter { it.title.contains(searchQuery, true) || it.details.contains(searchQuery, true) }
                .take(8).forEach { matches += VaultSearchMatch("Calendar", it.title, it.details.take(90)) }
            runCatching { EncryptedDiaryStore.list(context) }.getOrDefault(emptyList())
                .filter { it.title.contains(searchQuery, true) || it.body.contains(searchQuery, true) }
                .take(8).forEach { matches += VaultSearchMatch("Diary", it.title, it.body.take(90)) }
            matchingVaultItems = matches.take(20)
        }
    }
    val modules = listOf(
        VaultModule("Files", "Private documents", Icons.Rounded.Folder),
        VaultModule("Passwords", "Secure credentials", Icons.Rounded.Lock),
        VaultModule("Notes", "Private thoughts", Icons.Rounded.Description),
        VaultModule("Diary", "Your life story", Icons.Rounded.MenuBook),
        VaultModule("Finance", "Personal records", Icons.Rounded.AccountBalanceWallet),
        VaultModule("Camera", "Private captures", Icons.Rounded.PhotoCamera),
        VaultModule("Recorder", "Voice recordings", Icons.Rounded.Mic),
        VaultModule("Calendar", "Plans and reminders", Icons.Rounded.CalendarMonth),
        VaultModule("Alarms", "Wake-up and reminders", Icons.Rounded.Alarm),
        VaultModule("Scanner", "Scan documents", Icons.Rounded.QrCodeScanner),
        VaultModule("AI Assistant", "Your private personal AI", Icons.Rounded.AutoAwesome),
        VaultModule("Translator", "English, Hausa, Igbo and Yoruba", Icons.Rounded.Translate)
    )
    Scaffold(
        containerColor = when (backgroundStyle) { "Aurora" -> Color(0xFF071B26); "Sunset" -> Color(0xFF241326); "Forest" -> Color(0xFF0B211B); else -> if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("LifeVault", fontWeight = FontWeight.Bold, color = foreground)
                        Text("Your life. Securely organised.", color = muted, style = MaterialTheme.typography.labelSmall)
                    }
                },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Settings", tint = muted) }
                    Switch(checked = darkMode, onCheckedChange = onTheme)
                    IconButton(onClick = onLogout) { Icon(Icons.Rounded.Logout, "Sign out", tint = muted) }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = surface)) {
                Column(
                    Modifier.background(Brush.linearGradient(listOf(Color(0xFF283A70), Color(0xFF17243F), surface))).padding(22.dp)
                ) {
                    Text("YOUR PRIVATE SPACE", color = Color(0xFFB9C7FF), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("Welcome to your vault.", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(email, color = Color(0xFFD2DAF0), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search all LifeVault spaces…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp)
            )
            val visibleModules = modules.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.subtitle.contains(searchQuery, ignoreCase = true)
            }
            if (searchQuery.isNotBlank() && matchingVaultItems.isNotEmpty()) {
                Text("Private content", color = foreground, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                matchingVaultItems.forEach { match ->
                    Card(
                        onClick = { onModule(match.module) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = surface)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                when (match.module) {
                                    "Notes" -> Icons.Rounded.Description
                                    "Passwords" -> Icons.Rounded.Lock
                                    "Finance" -> Icons.Rounded.AccountBalanceWallet
                                    "Diary" -> Icons.Rounded.MenuBook
                                    else -> Icons.Rounded.CalendarMonth
                                },
                                null, tint = Color(0xFF8B9CFF)
                            )
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(match.title, color = foreground, maxLines = 1)
                                Text(match.module + if (match.detail.isBlank()) "" else " • " + match.detail, color = muted, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = muted)
                        }
                    }
                }
            }
            if (searchQuery.isNotBlank()) {
                Text("Matching encrypted files", color = foreground, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (matchingVaultFiles.isEmpty()) {
                    Text("No matching saved files found.", color = muted, style = MaterialTheme.typography.bodySmall)
                } else {
                    matchingVaultFiles.forEach { file ->
                        Card(
                            onClick = { onModule("Files") },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = surface)
                        ) {
                            Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.InsertDriveFile, null, tint = Color(0xFF8B9CFF))
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(file.name, color = foreground, maxLines = 1)
                                    Text("Encrypted vault file", color = muted, style = MaterialTheme.typography.labelSmall)
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = muted)
                            }
                        }
                    }
                }
            }
            Text(
                if (searchQuery.isBlank()) "Your spaces" else "Matching spaces (" + visibleModules.size + ")",
                color = foreground, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(visibleModules) { module ->
                    Card(
                        onClick = { onModule(module.title) },
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = surface)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(17.dp)) {
                            Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFF8B9CFF).copy(alpha = 0.16f)) {
                                Icon(module.icon, null, tint = Color(0xFF8B9CFF), modifier = Modifier.padding(11.dp))
                            }
                            Spacer(Modifier.height(15.dp))
                            Text(module.title, color = foreground, fontWeight = FontWeight.SemiBold)
                            Text(module.subtitle, color = muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun FilesVaultScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<VaultFileInfo>>(emptyList()) }
    var folders by remember { mutableStateOf<List<com.lifevault.security.VaultFolderInfo>>(emptyList()) }
    var selectedFolder by remember { mutableStateOf("root") }
    var folderName by remember { mutableStateOf("") }
    var showCreateFolder by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Files are encrypted on this device before being saved.") }
    var busy by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<VaultFileInfo?>(null) }
    var previewName by remember { mutableStateOf<String?>(null) }
    var previewBytes by remember { mutableStateOf<ByteArray?>(null) }

    fun refresh() {
        scope.launch {
            busy = true
            runCatching {
                folders = EncryptedFileStore.listFolders(context)
                files = EncryptedFileStore.listFiles(context, selectedFolder)
            }.onFailure { status = it.message ?: "Could not read the vault." }
            busy = false
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            status = "Encrypting and saving file…"
            runCatching { EncryptedFileStore.importFile(context, uri, selectedFolder) }
                .onSuccess { status = "${it.name} was encrypted and saved." }
                .onFailure { status = it.message ?: "Could not import this file." }
            refresh()
        }
    }
    val folderImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            status = "Importing folder and encrypting its files..."
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                EncryptedFileStore.importFolder(context, uri, selectedFolder)
            }.onSuccess { status = "Imported $it file(s) from the selected folder." }
                .onFailure { status = it.message ?: "Could not import the selected folder." }
            refresh()
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val selected = pendingExport
        if (uri != null && selected != null) scope.launch {
            busy = true
            runCatching { EncryptedFileStore.exportFile(context, selected.id, uri, selected.folderId) }
                .onSuccess { status = "File decrypted and exported to your chosen location." }
                .onFailure { status = it.message ?: "Could not export this file." }
            busy = false
            pendingExport = null
        } else pendingExport = null
    }
    LaunchedEffect(selectedFolder) { refresh() }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("Encrypted Files", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(if (selectedFolder == "root") "Your private folders and files" else folders.firstOrNull { it.id == selectedFolder }?.name ?: "Folder", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
            }
            if (selectedFolder != "root") IconButton(onClick = { selectedFolder = "root" }) {
                Icon(Icons.Rounded.FolderOpen, "All folders", tint = Color(0xFFB9C7FF))
            }
        }
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.EnhancedEncryption, null, tint = Color(0xFF9EAEFF))
                    Spacer(Modifier.width(9.dp))
                    Text("AES-256-GCM encryption", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Text("Files are encrypted before local storage. Create folders to organise them. Cloud sync and device recovery are not enabled yet.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { importLauncher.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(5.dp)); Text("Add file")
                    }
                    OutlinedButton(onClick = { folderImportLauncher.launch(null) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.FolderOpen, null); Spacer(Modifier.width(5.dp)); Text("Add folder")
                    }
                    OutlinedButton(onClick = { showCreateFolder = true }, enabled = !busy && selectedFolder == "root") {
                        Icon(Icons.Rounded.CreateNewFolder, null); Spacer(Modifier.width(5.dp)); Text("New")
                    }
                }
            }
        }
        if (selectedFolder == "root") {
            Text("Folders", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val userFolders = folders.filter { it.id != "root" }
            if (userFolders.isEmpty()) Text("No folders yet. Create one to organise your files.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
            userFolders.forEach { folder ->
                Card(onClick = { selectedFolder = folder.id }, shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                    Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, null, tint = Color(0xFF9EAEFF))
                        Spacer(Modifier.width(10.dp))
                        Text(folder.name, color = Color.White, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Icon(Icons.Rounded.ChevronRight, null, tint = Color(0xFFA6B2C8))
                    }
                }
            }
            Text("Files in All files", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        } else {
            Text("Files in this folder", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (files.isEmpty()) {
            Text("This folder is empty. Add a file to get started.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                lazyItems(files, key = { it.id }) { file ->
                    Card(onClick = { scope.launch { busy = true; runCatching { EncryptedFileStore.readFile(context, file.id, file.folderId) }.onSuccess { (name, bytes) -> previewName = name; previewBytes = bytes }.onFailure { status = it.message ?: "Could not preview this file." }; busy = false } }, shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                        Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.InsertDriveFile, null, tint = Color(0xFF9EAEFF))
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(file.name, color = Color.White, maxLines = 1)
                                Text("${file.size} bytes • encrypted", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { scope.launch { busy = true; runCatching { EncryptedFileStore.readFile(context, file.id, file.folderId) }.onSuccess { (name, bytes) -> previewName = name; previewBytes = bytes }.onFailure { status = it.message ?: "Could not preview this file." }; busy = false } }) { Icon(Icons.Rounded.Visibility, "Preview", tint = Color(0xFFB9C7FF)) }
                            IconButton(onClick = { pendingExport = file; exportLauncher.launch(file.name) }) {
                                Icon(Icons.Rounded.FileDownload, "Decrypt and export", tint = Color(0xFFB9C7FF))
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching { EncryptedFileStore.deleteFile(context, file.id, file.folderId) }
                                        .onFailure { status = it.message ?: "Delete failed." }
                                    refresh()
                                }
                            }) { Icon(Icons.Rounded.DeleteOutline, "Delete", tint = Color(0xFFFF9B9B)) }
                        }
                    }
                }
            }
        }
        Text(status, color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
        Text("25 MB per file. Folder names are stored in the app's private storage; file contents remain encrypted. Removing app data can permanently destroy the local key and files.", color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
    }

    val openedName = previewName
    val openedBytes = previewBytes
    if (openedName != null && openedBytes != null) {
        VaultFileViewerDialog(openedName, openedBytes) { previewName = null; previewBytes = null }
    }

    if (showCreateFolder) {
        AlertDialog(
            onDismissRequest = { showCreateFolder = false },
            title = { Text("Create folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { if (it.length <= 60) folderName = it },
                    label = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        runCatching { EncryptedFileStore.createFolder(context, folderName) }
                            .onSuccess { status = "Folder created."; folderName = ""; showCreateFolder = false; refresh() }
                            .onFailure { status = it.message ?: "Could not create folder." }
                    }
                }, enabled = folderName.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateFolder = false }) { Text("Cancel") } }
        )
    }
}
