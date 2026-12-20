package com.lifevault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun NotesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<List<VaultNote>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<VaultNote?>(null) }
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Notes are encrypted locally on this device.") }
    var busy by remember { mutableStateOf(false) }

    fun refresh() { scope.launch { notes = runCatching { EncryptedNoteStore.list(context) }.getOrDefault(emptyList()) } }
    LaunchedEffect(Unit) { refresh() }
    val visible = notes.filter { it.title.contains(query, true) || it.body.contains(query, true) }

    Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("Private Notes", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${notes.size} encrypted notes", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
            }
            FilledTonalIconButton(onClick = { editing = null; title = ""; body = ""; creating = true }) {
                Icon(Icons.Rounded.Add, "New note")
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, placeholder = { Text("Search your notes") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } }
        )
        if (visible.isEmpty()) {
            Text(if (notes.isEmpty()) "No notes yet. Tap + to create your first private note." else "No notes match your search.", color = Color(0xFFA6B2C8))
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(visible, key = { it.id }) { note ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            editing = note; title = note.title; body = note.body; creating = true
                        },
                        shape = RoundedCornerShape(17.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))
                    ) {
                        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(note.title, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { EncryptedNoteStore.delete(context, note.id) }
                                            .onSuccess { status = "Note deleted."; refresh() }
                                            .onFailure { status = it.message ?: "Delete failed." }
                                    }
                                }) { Icon(Icons.Rounded.DeleteOutline, "Delete note", tint = Color(0xFFFF9B9B)) }
                            }
                            Text(note.body.ifBlank { "No additional text" }, color = Color(0xFFA6B2C8), maxLines = 3, style = MaterialTheme.typography.bodySmall)
                            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.updatedAt)), color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Text(status, color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
        Text("Note titles and contents are encrypted before storage. They remain on this device; cloud sync and recovery are not enabled.", color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(if (editing == null) "New private note" else "Edit note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it.take(120) }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it.take(100000) }, label = { Text("Write your note") }, minLines = 5, maxLines = 9)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && title.isNotBlank(), onClick = {
                    scope.launch {
                        busy = true
                        runCatching { EncryptedNoteStore.save(context, editing?.id, title, body) }
                            .onSuccess { status = "Note securely saved."; creating = false; refresh() }
                            .onFailure { status = it.message ?: "Could not save note." }
                        busy = false
                    }
                }) { Text(if (busy) "Saving…" else "Save") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } }
        )
    }
}
