package com.lifevault

import android.media.MediaPlayer
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun VaultFileViewerDialog(name: String, bytes: ByteArray, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lower = name.lowercase()
    val isVideo = lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".mov")
    val isAudio = lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".wav") || lower.endsWith(".ogg") || lower.endsWith(".flac")
    val isPdf = lower.endsWith(".pdf")
    val isImage = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp").any(lower::endsWith)
    val tempFile = remember(name, bytes) {
        File(context.cacheDir, "vault-preview-" + System.identityHashCode(bytes) + "-" + name.replace(Regex("[^A-Za-z0-9._-]"), "_")).apply { writeBytes(bytes) }
    }
    DisposableEffect(tempFile) { onDispose { tempFile.delete() } }
    var pdfPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tempFile, isPdf) {
        if (isPdf) withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        val pages = mutableListOf<Bitmap>()
                        for (index in 0 until minOf(renderer.pageCount, 80)) {
                            renderer.openPage(index).use { page ->
                                val width = minOf(page.width * 2, 1800)
                                val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pages.add(bitmap)
                            }
                        }
                        pdfPages = pages
                    }
                }
            }.onFailure { error = it.message ?: "Could not open this PDF." }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, modifier = Modifier.weight(1f), maxLines = 1)
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close preview") }
        } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    isVideo -> AndroidView(
                        factory = { ctx -> VideoView(ctx).apply { setVideoURI(Uri.fromFile(tempFile)); setOnPreparedListener { it.isLooping = false; start() } } },
                        modifier = Modifier.fillMaxWidth().height(260.dp)
                    )
                    isAudio -> AudioPreview(tempFile)
                    isPdf -> {
                        if (pdfPages.isEmpty() && error == null) CircularProgressIndicator()
                        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pdfPages) { bitmap -> Image(bitmap.asImageBitmap(), null, modifier = Modifier.fillMaxWidth()) }
                        }
                    }
                    isImage -> {
                        val bitmap = remember(bytes) { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                        if (bitmap != null) Image(bitmap.asImageBitmap(), null, modifier = Modifier.fillMaxWidth())
                        else Text("This image format could not be displayed.")
                    }
                    lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") || lower.endsWith(".json") || lower.endsWith(".xml") -> {
                        Text(bytes.toString(Charsets.UTF_8), color = MaterialTheme.colorScheme.onSurface)
                    }
                    else -> Text("Preview is not available for this file type yet. Your original file remains encrypted in LifeVault.")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun AudioPreview(file: File) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(file) {
        val media = runCatching { MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnPreparedListener { playing = false }
            setOnCompletionListener { playing = false }
            setOnErrorListener { _, _, _ -> failed = true; true }
            prepareAsync()
        } }.getOrNull()
        player = media
        onDispose { media?.release(); player = null }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconButton(onClick = {
            val media = player ?: return@IconButton
            runCatching { if (media.isPlaying) { media.pause(); playing = false } else { media.start(); playing = true } }
        }, enabled = player != null && !failed) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play")
        }
        Text(if (failed) "Audio playback failed." else if (playing) "Playing audio" else "Tap play to listen")
    }
}
