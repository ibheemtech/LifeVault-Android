package com.lifevault

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private enum class AssistantMode(val label: String, val description: String) {
    PRIVATE("Private", "Local-only personal assistance. No online sharing."),
    ONLINE("Online", "For general questions and web research. Private vault data stays excluded."),
    AUTO("Auto", "Choose local handling for personal questions and online handling for general questions.")
}

@Composable
fun LifeVaultAiScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("lifevault_ai_preferences", Context.MODE_PRIVATE) }
    var mode by remember { mutableStateOf(runCatching { AssistantMode.valueOf(prefs.getString("mode", "PRIVATE") ?: "PRIVATE") }.getOrDefault(AssistantMode.PRIVATE)) }
    val modules = listOf("Diary", "Notes", "Files", "Finance", "Calendar", "Passwords", "Voice recordings")
    val access = remember {
        mutableStateMapOf<String, Boolean>().apply {
            modules.forEach { put(it, prefs.getBoolean("access_$it", false)) }
        }
    }
    var showPrivacyInfo by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF090D18)).verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("LifeVault AI", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Your private personal assistant", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
            }
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFFB9C7FF), modifier = Modifier.size(28.dp))
        }

        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, tint = Color(0xFF9EAEFF))
                    Spacer(Modifier.width(8.dp))
                    Text("Privacy-first AI", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Text("Personal information is intended to be processed on your phone. Online AI and web search must never receive diary entries, files, finances or other private content unless you approve that exact sharing.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { showPrivacyInfo = true }) { Text("Read privacy rules") }
            }
        }

        Text("Assistant mode", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        AssistantMode.values().forEach { option ->
            Card(
                onClick = { mode = option; prefs.edit().putString("mode", option.name).apply() },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = if (mode == option) Color(0xFF283A70) else Color(0xFF151D2E))
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == option, onClick = { mode = option; prefs.edit().putString("mode", option.name).apply() })
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(option.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(option.description, color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Text("Personal data access", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("All permissions start off. Enable only the LifeVault spaces you want the local assistant to use.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
        modules.forEach { module ->
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(module, color = Color.White, modifier = Modifier.weight(1f))
                    Switch(checked = access[module] == true, onCheckedChange = {
                        access[module] = it
                        prefs.edit().putBoolean("access_$module", it).apply()
                    })
                }
            }
        }
        Text("Passwords are excluded from AI access by default. Keep this permission off; password values should never be sent to an AI model.", color = Color(0xFFFFC6A8), style = MaterialTheme.typography.bodySmall)
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("AI engine status", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Privacy controls and mode preferences are saved on this device. The local model runtime, online model provider and web-search connection have not been connected yet. This screen does not send your data anywhere.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                Text("Next: integrate an on-device model, then add an online provider with a strict private-data firewall and per-request consent.", color = Color(0xFFB9C7FF), style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showPrivacyInfo) {
        AlertDialog(
            onDismissRequest = { showPrivacyInfo = false },
            title = { Text("LifeVault AI privacy rules") },
            text = { Text("Private mode must run locally. Online mode may send only the question you type for general assistance. Auto mode must classify the request without exposing vault content. If an answer needs private context online, LifeVault must show exactly what will be shared and wait for your approval. Passwords and encryption keys are never AI context.") },
            confirmButton = { TextButton(onClick = { showPrivacyInfo = false }) { Text("Got it") } }
        )
    }
}
