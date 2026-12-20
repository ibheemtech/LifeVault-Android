package com.lifevault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LifeVaultApp() }
    }
}

private data class VaultModule(val title: String, val subtitle: String, val icon: ImageVector)

@Composable
private fun LifeVaultApp() {
    var token by remember { mutableStateOf<String?>(null) }
    var accountEmail by remember { mutableStateOf("") }
    var darkMode by remember { mutableStateOf(true) }
    var selectedModule by remember { mutableStateOf<String?>(null) }

    val background = if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB)
    val surface = if (darkMode) Color(0xFF151D2E) else Color.White
    val foreground = if (darkMode) Color(0xFFF4F7FF) else Color(0xFF172033)
    val muted = if (darkMode) Color(0xFFA6B2C8) else Color(0xFF65718A)

    MaterialTheme(colorScheme = if (darkMode) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize(), color = background) {
            if (token == null) {
                AuthScreen(
                    darkMode, { darkMode = it }, foreground, muted, surface,
                    onSignedIn = { email, accessToken -> accountEmail = email; token = accessToken }
                )
            } else {
                Dashboard(
                    darkMode, { darkMode = it }, foreground, muted, surface, accountEmail,
                    onModule = { selectedModule = it },
                    onLogout = { token = null; accountEmail = ""; selectedModule = null }
                )
            }
        }
    }
    selectedModule?.let { module ->
        AlertDialog(
            onDismissRequest = { selectedModule = null },
            title = { Text(module) },
            text = { Text("This space is planned. We are building its secure functions next.") },
            confirmButton = { TextButton(onClick = { selectedModule = null }) { Text("OK") } }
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
                Text("LifeVault", color = foreground, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Your life. Securely organised.", color = muted, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = darkMode, onCheckedChange = onTheme)
        }
        Spacer(Modifier.height(30.dp))
        Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text(if (isRegister) "Create your account" else "Welcome back", color = foreground, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(if (isRegister) "Create your LifeVault login." else "Sign in to continue to your vault.", color = muted)
                OutlinedTextField(email, { email = it }, label = { Text("Email address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                if (isRegister) {
                    OutlinedTextField(confirmPassword, { confirmPassword = it }, label = { Text("Confirm password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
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
    onLogout: () -> Unit
) {
    val modules = listOf(
        VaultModule("Files", "Private documents", Icons.Rounded.Folder),
        VaultModule("Passwords", "Secure credentials", Icons.Rounded.Lock),
        VaultModule("Notes", "Private thoughts", Icons.Rounded.Description),
        VaultModule("Finance", "Personal records", Icons.Rounded.AccountBalanceWallet),
        VaultModule("Camera", "Private captures", Icons.Rounded.PhotoCamera),
        VaultModule("Recorder", "Voice recordings", Icons.Rounded.Mic),
        VaultModule("Calendar", "Plans and reminders", Icons.Rounded.CalendarMonth),
        VaultModule("Scanner", "Scan documents", Icons.Rounded.QrCodeScanner)
    )
    Scaffold(
        containerColor = if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("LifeVault", fontWeight = FontWeight.Bold, color = foreground)
                        Text("Your life. Securely organised.", color = muted, style = MaterialTheme.typography.labelSmall)
                    }
                },
                actions = {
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
            Text("Your spaces", color = foreground, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(modules) { module ->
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
