package com.lifevault

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class AssistantMode(val label: String, val description: String) {
    PRIVATE("Private", "Local-only personal assistance. No online sharing."),
    ONLINE("Online", "For general questions and web research. Private vault data stays excluded."),
    AUTO("Auto", "Choose local handling for personal questions and online handling for general questions.")
}

@Composable
fun LifeVaultAiScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("lifevault_ai_preferences", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val runtime = remember { LocalAiRuntime(context.applicationContext) }
    var mode by remember { mutableStateOf(runCatching { AssistantMode.valueOf(prefs.getString("mode", "PRIVATE") ?: "PRIVATE") }.getOrDefault(AssistantMode.PRIVATE)) }
    val modules = listOf("Diary", "Notes", "Files", "Finance", "Calendar", "Passwords", "Voice recordings")
    val access = remember { mutableStateMapOf<String, Boolean>().apply { modules.forEach { put(it, prefs.getBoolean("access_$it", false)) } } }
    var showPrivacyInfo by remember { mutableStateOf(false) }
    var modelFile by remember { mutableStateOf(File(context.filesDir, "ai_models/gemma3-1b-it.litertlm").takeIf { it.exists() }) }
    var modelStatus by remember { mutableStateOf(if (modelFile != null) "Model file is ready. Load it to start private chat." else "No local model installed yet.") }
    var modelBusy by remember { mutableStateOf(false) }
    var modelLoaded by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("") }
    var chatBusy by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<Pair<String, String>>() }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            modelBusy = true
            modelStatus = "Copying model into LifeVault private storage…"
            runCatching {
                withContext(Dispatchers.IO) {
                    val directory = File(context.filesDir, "ai_models").apply { mkdirs() }
                    val target = File(directory, "gemma3-1b-it.litertlm")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Could not read the selected model file.")
                    require(target.length() > 0L) { "The selected model file is empty." }
                    target
                }
            }.onSuccess {
                modelFile = it
                modelLoaded = false
                modelStatus = "Model copied (" + (it.length() / (1024 * 1024)) + " MB). Tap Load local model."
            }.onFailure { modelStatus = it.message ?: "Could not copy model." }
            modelBusy = false
        }
    }

    DisposableEffect(runtime) { onDispose { runtime.close() } }

    Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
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
                Text("The local model runs on this phone. Your prompts stay on-device in Private mode. Online AI and web search are not connected yet.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { showPrivacyInfo = true }) { Text("Read privacy rules") }
            }
        }

        Text("Local AI model", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Gemma 3 1B — LiteRT-LM", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Compact on-device model. The quantized variant is approximately 529 MB and may use around 1 GB of RAM. Performance depends on your phone.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                Text(modelStatus, color = Color(0xFFB9C7FF), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { modelPicker.launch(arrayOf("*/*")) }, enabled = !modelBusy, modifier = Modifier.weight(1f)) { Text("Choose model") }
                    Button(onClick = {
                        val selected = modelFile
                        if (selected == null) modelStatus = "Choose the .litertlm model file first."
                        else scope.launch {
                            modelBusy = true
                            modelStatus = "Loading local AI. This can take several seconds…"
                            runCatching { runtime.load(selected) }
                                .onSuccess { modelLoaded = true; modelStatus = "Local AI is ready. Your chat stays on this device." }
                                .onFailure { modelLoaded = false; modelStatus = it.message ?: "Could not load this model." }
                            modelBusy = false
                        }
                    }, enabled = !modelBusy && modelFile != null, modifier = Modifier.weight(1f)) { Text(if (modelBusy) "Please wait…" else "Load model") }
                }
                TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://huggingface.co/litert-community/Gemma3-1B-IT"))) } }) { Text("Get model from Hugging Face") }
            }
        }

        Text("Private chat", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (messages.isEmpty()) Text("Once the model is loaded, chat here without sending questions online.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                messages.forEach { (speaker, message) ->
                    Surface(shape = RoundedCornerShape(12.dp), color = if (speaker == "You") Color(0xFF283A70) else Color(0xFF202B40)) {
                        Column(Modifier.fillMaxWidth().padding(11.dp)) {
                            Text(speaker, color = Color(0xFFB9C7FF), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(message, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                OutlinedTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Ask your local assistant…") }, enabled = modelLoaded && !chatBusy)
                Button(onClick = {
                    val question = prompt.trim()
                    if (question.isNotEmpty() && modelLoaded) {
                        prompt = ""
                        messages.add("You" to question)
                        chatBusy = true
                        scope.launch {
                            runCatching { runtime.ask(question) }
                                .onSuccess { messages.add("LifeVault AI" to it) }
                                .onFailure { messages.add("LifeVault AI" to (it.message ?: "Something went wrong.")) }
                            chatBusy = false
                        }
                    }
                }, enabled = modelLoaded && prompt.isNotBlank() && !chatBusy, modifier = Modifier.fillMaxWidth()) {
                    if (chatBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else { Icon(Icons.Rounded.Send, null); Spacer(Modifier.width(7.dp)); Text("Send privately") }
                }
            }
        }

        Text("Assistant mode", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        AssistantMode.values().forEach { option ->
            Card(onClick = { mode = option; prefs.edit().putString("mode", option.name).apply() }, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = if (mode == option) Color(0xFF283A70) else Color(0xFF151D2E))) {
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
        Text("All permissions start off. Module retrieval is not connected yet; these are saved permission preferences only.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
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
        Text("Passwords and encryption keys are never included in AI context.", color = Color(0xFFFFC6A8), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
    }

    if (showPrivacyInfo) {
        AlertDialog(onDismissRequest = { showPrivacyInfo = false }, title = { Text("LifeVault AI privacy rules") },
            text = { Text("Private mode uses the on-device model only. Online mode and Auto routing are settings for the next integration stage and do not currently send requests anywhere. Private vault data will require explicit per-request approval before any future online sharing. Passwords and encryption keys are never AI context.") },
            confirmButton = { TextButton(onClick = { showPrivacyInfo = false }) { Text("Got it") } })
    }
}
