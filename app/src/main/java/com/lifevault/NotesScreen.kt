package com.lifevault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private fun renderNotePreview(source: String): AnnotatedString = buildAnnotatedString {
    val inlinePattern = Regex("""\*\*(.+?)\*\*|_(.+?)_""")
    val lines = source.lines()
    lines.forEachIndexed { index, rawLine ->
        val heading = rawLine.startsWith("# ")
        val quote = rawLine.startsWith("> ")
        val bullet = rawLine.startsWith("• ") || rawLine.startsWith("- ")
        val line = when {
            heading -> rawLine.removePrefix("# ")
            quote -> rawLine.removePrefix("> ")
            bullet -> "•  " + rawLine.drop(2)
            else -> rawLine
        }
        if (heading) {
            withStyle(SpanStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB9C7FF))) { append(line) }
        } else if (quote) {
            withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, color = Color(0xFF9EAEFF))) { append("“$line”") }
        } else {
            var cursor = 0
            inlinePattern.findAll(line).forEach { match ->
                append(line.substring(cursor, match.range.first))
                val bold = match.value.startsWith("**")
                val content = if (bold) match.groupValues[1] else match.groupValues[2]
                withStyle(SpanStyle(
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (bold) androidx.compose.ui.text.font.FontStyle.Normal else androidx.compose.ui.text.font.FontStyle.Italic
                )) { append(content) }
                cursor = match.range.last + 1
            }
            append(line.substring(cursor))
        }
        if (index != lines.lastIndex) append("\n")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<List<VaultNote>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<VaultNote?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf(TextFieldValue("")) }
    var previewMode by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Your notes are encrypted on this device.") }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            runCatching { EncryptedNoteStore.list(context) }
                .onSuccess { notes = it; status = if (it.isEmpty()) "Your private notebook is ready." else "${it.size} secure note(s) loaded." }
                .onFailure { status = "Could not read your notes: ${it.message ?: "storage error"}" }
        }
    }
    fun newNote() { editing = null; title = ""; body = TextFieldValue(""); previewMode = false; editorOpen = true }
    fun addMarkup(prefix: String, suffix: String = "") {
        val source = body.text
        val start = body.selection.min.coerceIn(0, source.length)
        val end = body.selection.max.coerceIn(start, source.length)
        val selected = source.substring(start, end)
        val updated = source.replaceRange(start, end, prefix + selected + suffix)
        val selection = if (selected.isEmpty()) TextRange(start + prefix.length)
            else TextRange(start + prefix.length, start + prefix.length + selected.length)
        body = TextFieldValue(updated, selection)
        previewMode = false
    }
    fun addLinePrefix(prefix: String) {
        val source = body.text
        val start = body.selection.min.coerceIn(0, source.length)
        val end = body.selection.max.coerceIn(start, source.length)
        val lineStart = if (start == 0) 0 else source.lastIndexOf('\n', start - 1) + 1
        val lineEnd = source.indexOf('\n', end).let { if (it < 0) source.length else it }
        val replacement = source.substring(lineStart, lineEnd).lines()
            .joinToString("\n") { if (it.startsWith(prefix)) it else prefix + it }
        val updated = source.replaceRange(lineStart, lineEnd, replacement)
        body = TextFieldValue(updated, TextRange(lineStart + replacement.length))
        previewMode = false
    }
    LaunchedEffect(Unit) { refresh() }
    val visible = notes.filter { it.title.contains(query, true) || it.body.contains(query, true) }

    if (editorOpen) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { editorOpen = false }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(if (editing == null) "New document" else "Edit document", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Private • Encrypted on this device", color = Color(0xFF9EAEFF), style = MaterialTheme.typography.labelSmall)
                }
                Icon(Icons.Rounded.Lock, null, tint = Color(0xFF9EAEFF))
            }
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(120) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Untitled note") },
                textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, color = Color.White),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                    cursorColor = Color(0xFF9EAEFF)
                )
            )
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { addMarkup("**", "**") }, enabled = !previewMode) { Icon(Icons.Rounded.FormatBold, "Bold selected text", tint = Color.White) }
                    IconButton(onClick = { addMarkup("_", "_") }, enabled = !previewMode) { Icon(Icons.Rounded.FormatItalic, "Italic selected text", tint = Color.White) }
                    IconButton(onClick = { addLinePrefix("# ") }, enabled = !previewMode) { Icon(Icons.Rounded.Title, "Heading", tint = Color.White) }
                    IconButton(onClick = { addLinePrefix("• ") }, enabled = !previewMode) { Icon(Icons.Rounded.FormatListBulleted, "Bullet list", tint = Color.White) }
                    IconButton(onClick = { addLinePrefix("> ") }, enabled = !previewMode) { Icon(Icons.Rounded.FormatQuote, "Quote", tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    Text("${body.text.length}/100000", color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = { previewMode = !previewMode }) { Text(if (previewMode) "Edit" else "Preview") }
                }
            }
            if (previewMode) {
                Card(Modifier.weight(1f).fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF111A2B))) {
                    Text(
                        text = renderNotePreview(body.text),
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        color = Color(0xFFE8EDFA),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            } else {
                OutlinedTextField(
                    value = body, onValueChange = { body = it.copy(text = it.text.take(100000)) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    placeholder = { Text("Start writing… select text and use the toolbar to format it.", color = Color(0xFF8996AE)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color(0xFFE8EDFA)),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFFE8EDFA), unfocusedTextColor = Color(0xFFE8EDFA),
                        focusedBorderColor = Color(0xFF6479C9), unfocusedBorderColor = Color(0xFF34415F),
                        cursorColor = Color(0xFF9EAEFF)
                    ),
                    shape = RoundedCornerShape(18.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { editorOpen = false }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Cancel") }
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            runCatching { EncryptedNoteStore.save(context, editing?.id, title, body.text) }
                                .onSuccess { status = "Note saved securely."; editorOpen = false; refresh() }
                                .onFailure { status = it.message ?: "Could not save note." }
                            busy = false
                        }
                    },
                    enabled = !busy && title.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else { Icon(Icons.Rounded.Lock, null); Spacer(Modifier.width(7.dp)); Text("Save note") }
                }
            }
            if (editing != null) {
                TextButton(onClick = {
                    val id = editing!!.id
                    scope.launch {
                        runCatching { EncryptedNoteStore.delete(context, id) }
                            .onSuccess { editorOpen = false; editing = null; status = "Note deleted."; refresh() }
                            .onFailure { status = it.message ?: "Delete failed." }
                    }
                }) { Text("Delete this note", color = Color(0xFFFF9B9B)) }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text("Private Notebook", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${notes.size} encrypted documents", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
                }
                FilledTonalIconButton(onClick = { newNote() }) { Icon(Icons.Rounded.Add, "New note") }
            }
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF202F59), Color(0xFF151D2E)))).padding(17.dp)) {
                    Text("YOUR THOUGHTS, YOUR SPACE", color = Color(0xFFB9C7FF), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(5.dp))
                    Text("A calmer place to think.", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Create, organise and revisit your private notes.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text("Search your notebook") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
                shape = RoundedCornerShape(16.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("RECENT NOTES", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { newNote() }) { Text("New note") }
            }
            if (visible.isEmpty()) {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.EditNote, null, tint = Color(0xFF9EAEFF), modifier = Modifier.size(38.dp))
                        Text(if (notes.isEmpty()) "Your notebook is empty" else "No matching notes", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(if (notes.isEmpty()) "Create your first note and keep it safely in your vault." else "Try another search.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                        if (notes.isEmpty()) Button(onClick = { newNote() }) { Text("Create first note") }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 14.dp)) {
                    items(visible, key = { it.id }) { note ->
                        Card(
                            onClick = { editing = note; title = note.title; body = TextFieldValue(note.body); previewMode = false; editorOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(note.title, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                                    Icon(Icons.Rounded.ChevronRight, null, tint = Color(0xFF9EAEFF))
                                }
                                Text(note.body.ifBlank { "No additional text" }, color = Color(0xFFA6B2C8), maxLines = 3, style = MaterialTheme.typography.bodyMedium)
                                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.updatedAt)), color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            Text(status, color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
        }
    }
}
