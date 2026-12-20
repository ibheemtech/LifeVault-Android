package com.lifevault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderLock
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lifevault.security.VaultCrypto

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LifeVaultHome() }
    }
}

private data class VaultModule(val title: String, val subtitle: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LifeVaultHome() {
    var darkMode by remember { mutableStateOf(true) }
    var securityStatus by remember { mutableStateOf("Your private space is ready") }

    val modules = listOf(
        VaultModule("Files", "Private documents", Icons.Rounded.FolderLock),
        VaultModule("Passwords", "Secure credentials", Icons.Rounded.Lock),
        VaultModule("Notes", "Private thoughts", Icons.Rounded.Description),
        VaultModule("Finance", "Personal records", Icons.Rounded.AccountBalanceWallet),
        VaultModule("Camera", "Private captures", Icons.Rounded.PhotoCamera),
        VaultModule("Recorder", "Voice recordings", Icons.Rounded.Mic),
        VaultModule("Calendar", "Plans and reminders", Icons.Rounded.CalendarMonth),
        VaultModule("Scanner", "Scan documents", Icons.Rounded.QrCodeScanner)
    )

    val background = if (darkMode) Color(0xFF090D18) else Color(0xFFF2F5FB)
    val surface = if (darkMode) Color(0xFF151D2E) else Color.White
    val foreground = if (darkMode) Color(0xFFF4F7FF) else Color(0xFF172033)
    val muted = if (darkMode) Color(0xFFA6B2C8) else Color(0xFF65718A)
    val accent = Color(0xFF8B9CFF)

    MaterialTheme {
        Scaffold(
            containerColor = background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("LifeVault", fontWeight = FontWeight.Bold, color = foreground)
                            Text("Your life. Securely organised.", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    actions = {
                        Text("Dark", color = muted, style = MaterialTheme.typography.labelSmall)
                        Switch(checked = darkMode, onCheckedChange = { darkMode = it }, modifier = Modifier.padding(horizontal = 12.dp))
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = surface)
                ) {
                    Column(
                        modifier = Modifier.background(
                            Brush.linearGradient(listOf(Color(0xFF283A70), Color(0xFF17243F), surface))
                        ).padding(22.dp)
                    ) {
                        Text("WELCOME TO YOUR VAULT", color = Color(0xFFB9C7FF), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(8.dp))
                        Text("Everything important, in one safe place.", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Text(securityStatus, color = Color(0xFFD2DAF0), style = MaterialTheme.typography.bodySmall)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Your spaces", color = foreground, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = muted)
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(modules) { module ->
                        Card(
                            onClick = { securityStatus = "${module.title} space selected" },
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = surface)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(17.dp)) {
                                Surface(shape = RoundedCornerShape(14.dp), color = accent.copy(alpha = 0.16f)) {
                                    Icon(module.icon, contentDescription = null, tint = accent, modifier = Modifier.padding(11.dp))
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
}
