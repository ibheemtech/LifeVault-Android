package com.lifevault

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class TranslationLanguage(val code: String, val label: String)

private val translationLanguages = listOf(
    TranslationLanguage("en", "English"),
    TranslationLanguage("ha", "Hausa"),
    TranslationLanguage("ig", "Igbo"),
    TranslationLanguage("yo", "Yoruba")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslatorScreen(authToken: String, onBack: () -> Unit) {
    var source by remember { mutableStateOf(translationLanguages[0]) }
    var target by remember { mutableStateOf(translationLanguages[3]) }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Choose languages and enter text to translate.") }
    var busy by remember { mutableStateOf(false) }
    var offlineMode by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var showSourceMenu by remember { mutableStateOf(false) }
    var showTargetMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Translator") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Icon(Icons.Rounded.Translate, contentDescription = null)
                Spacer(Modifier.width(9.dp))
                Text("Nigerian language translator", style = MaterialTheme.typography.titleLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !offlineMode, onClick = { offlineMode = false }, label = { Text("Online") })
                FilterChip(selected = offlineMode, onClick = { offlineMode = true }, label = { Text("Offline") })
            }
            Text(
                if (offlineMode) "On-device translation • English, Hausa, Igbo and Yoruba"
                else "Online translation • English, Hausa, Igbo and Yoruba",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { showSourceMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(source.label)
                    }
                    DropdownMenu(expanded = showSourceMenu, onDismissRequest = { showSourceMenu = false }) {
                        translationLanguages.forEach { language ->
                            DropdownMenuItem(text = { Text(language.label) }, onClick = {
                                source = language
                                if (source.code == target.code) target = translationLanguages.first { it.code != source.code }
                                showSourceMenu = false
                            })
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { showTargetMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(target.label)
                    }
                    DropdownMenu(expanded = showTargetMenu, onDismissRequest = { showTargetMenu = false }) {
                        translationLanguages.forEach { language ->
                            DropdownMenuItem(text = { Text(language.label) }, onClick = {
                                target = language
                                if (source.code == target.code) source = translationLanguages.first { it.code != target.code }
                                showTargetMenu = false
                            })
                        }
                    }
                }
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(2000) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Text to translate") },
                placeholder = { Text("Enter text here…") },
                minLines = 5,
                maxLines = 9
            )
            Text(
                if (offlineMode) "${input.length}/2000 characters. Translation runs on this device after the small language model is downloaded."
                else "${input.length}/2000 characters. Your text is sent to the translation provider only when you tap Translate. Do not enter passwords or other confidential information.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        output = ""
                        status = if (offlineMode) "Preparing offline translation…" else "Translating…"
                        if (offlineMode) {
                            runCatching {
                                OfflineTranslation.translate(
                                    context = context,
                                    text = input.trim(),
                                    source = source.code,
                                    target = target.code,
                                    onProgress = { progress -> status = progress },
                                )
                            }.onSuccess {
                                output = it
                                status = "Offline translation complete."
                            }.onFailure {
                                status = it.message ?: "Offline translation failed. Please try again."
                            }
                        } else {
                            val result = requestLifeVaultTranslation(authToken, input.trim(), source.code, target.code)
                            if (result.first != null) {
                                output = result.first!!
                                status = "Translation complete."
                            } else {
                                status = result.second
                            }
                        }
                        busy = false
                    }
                },
                enabled = !busy && input.isNotBlank() && (offlineMode || authToken.isNotBlank()) &&
                    (!offlineMode || OfflineTranslation.isSupported()),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Translate")
            }
            if (offlineMode && !OfflineTranslation.isSupported()) {
                Text(
                    "Offline translation is available in the QVAC Android 10+ ARM64 build. This standard build continues to support online translation.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (!offlineMode && authToken.isBlank()) {
                Text("Please sign in again to use online translation.", color = MaterialTheme.colorScheme.error)
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (output.isNotBlank()) {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Translation", style = MaterialTheme.typography.titleMedium)
                        Text(output)
                        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(output)) }) {
                            Text("Copy translation")
                        }
                    }
                }
            }
        }
    }
}

private suspend fun requestLifeVaultTranslation(
    token: String,
    text: String,
    source: String,
    target: String
): Pair<String?, String> = withContext(Dispatchers.IO) {
    var connection: HttpURLConnection? = null
    try {
        connection = (URL("https://vsultapi.ncc-pcoy.org.ng/translate.php").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 35000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $token")
        }
        val body = JSONObject().put("text", text).put("source", source).put("target", target)
        connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = JSONObject(raw)
        if (code in 200..299 && json.optString("text").isNotBlank()) {
            json.optString("text") to "Translation complete."
        } else {
            null to json.optString("error").ifBlank { "Translation failed (HTTP $code). Please try again." }
        }
    } catch (e: Exception) {
        null to "Could not reach the translation server. Check your connection and try again."
    } finally {
        connection?.disconnect()
    }
}
