package com.lifevault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun VaultFileViewerDialog(name: String, bytes: ByteArray, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lower = name.lowercase()
    val ext = lower.substringAfterLast('.', "")
    val videoExt = setOf("mp4", "m4v", "mkv", "webm", "3gp", "avi", "mov", "ts", "m2ts")
    val audioExt = setOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "3gp", "mid", "midi")
    val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "wbmp", "heic", "heif", "avif")
    val isVideo = ext in videoExt
    val isAudio = ext in audioExt && !isVideo
    val isPdf = ext == "pdf"
    val isImage = ext in imageExt
    val tempFile = remember(name, bytes) {
        File(context.cacheDir, "vault-preview-" + System.identityHashCode(bytes) + "-" +
            name.replace(Regex("[^A-Za-z0-9._-]"), "_")).apply { writeBytes(bytes) }
    }
    DisposableEffect(tempFile) { onDispose { tempFile.delete() } }

    var pdfPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var imageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(tempFile, isPdf, isImage) {
        loading = isPdf || isImage
        error = null
        if (isImage) withContext(Dispatchers.IO) {
            runCatching { decodeVaultImage(tempFile) }
                .onSuccess { imageBitmap = it }
                .onFailure { error = "This image cannot be decoded on this Android version: ${it.message ?: "unsupported format"}" }
        }
        if (isPdf) withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        val pages = mutableListOf<Bitmap>()
                        // Render pages lazily in bounded batches to avoid loading an entire large PDF into RAM.
                        for (index in 0 until minOf(renderer.pageCount, 40)) {
                            renderer.openPage(index).use { page ->
                                val width = minOf(page.width, 1100)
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
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, modifier = Modifier.weight(1f), maxLines = 1)
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close preview") }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 620.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    isVideo -> AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(Uri.fromFile(tempFile))
                                setOnPreparedListener { it.isLooping = false; controller.show(3000) }
                                setOnErrorListener { _, _, _ -> error = "This video codec or container is not supported by this Android device."; true }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(300.dp)
                    )
                    isAudio -> AudioPreview(tempFile)
                    isPdf -> {
                        if (loading && pdfPages.isEmpty()) CircularProgressIndicator()
                        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(pdfPages) { bitmap ->
                                Image(bitmap.asImageBitmap(), null, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        if (pdfPages.size == 40) Text("Showing the first 40 pages in this preview.")
                    }
                    isImage -> {
                        if (loading) CircularProgressIndicator()
                        else imageBitmap?.let { ZoomableVaultImage(it) }
                    }
                    ext in setOf("txt", "md", "csv", "json", "xml", "html", "log") -> {
                        Text(bytes.toString(Charsets.UTF_8), color = MaterialTheme.colorScheme.onSurface)
                    }
                    else -> Text("Preview is not available for this format. The original encrypted file is unchanged.")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (isImage) Text("Pinch to zoom • Drag to move", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private fun decodeVaultImage(file: File): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) {
        val source = ImageDecoder.createSource(file)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val maxDimension = 4096
            val sample = maxOf(1, maxOf(info.size.width, info.size.height) / maxDimension)
            if (sample > 1) decoder.setTargetSampleSize(sample)
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val sample = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 4096)
    return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }) ?: error("Unsupported or damaged image")
}

@Composable
private fun ZoomableVaultImage(bitmap: Bitmap) {
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offsetX by remember(bitmap) { mutableFloatStateOf(0f) }
    var offsetY by remember(bitmap) { mutableFloatStateOf(0f) }
    Image(
        bitmap.asImageBitmap(), null,
        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp)
            .pointerInput(bitmap) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offsetX += pan.x
                    offsetY += pan.y
                    if (scale == 1f) { offsetX = 0f; offsetY = 0f }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offsetX
                translationY = offsetY
            }
    )
}

@Composable
private fun AudioPreview(file: File) {
    var player by remember(file) { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember(file) { mutableStateOf(false) }
    var playing by remember(file) { mutableStateOf(false) }
    var failed by remember(file) { mutableStateOf(false) }
    var duration by remember(file) { mutableIntStateOf(0) }
    var position by remember(file) { mutableIntStateOf(0) }

    DisposableEffect(file) {
        val media = runCatching {
            MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnPreparedListener {
                    duration = it.duration.coerceAtLeast(0)
                    prepared = true
                }
                setOnCompletionListener { playing = false; position = duration }
                setOnErrorListener { _, _, _ -> failed = true; playing = false; true }
                prepareAsync()
            }
        }.getOrNull()
        if (media == null) failed = true
        player = media
        onDispose { media?.release(); player = null }
    }
    LaunchedEffect(player, playing, prepared) {
        while (playing && prepared) {
            player?.let { runCatching { position = it.currentPosition.coerceAtLeast(0) } }
            delay(400)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledIconButton(
                onClick = {
                    val media = player ?: return@FilledIconButton
                    runCatching {
                        if (media.isPlaying) { media.pause(); playing = false }
                        else { media.start(); playing = true }
                    }.onFailure { failed = true }
                },
                enabled = prepared && !failed
            ) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (playing) "Pause" else "Play")
            }
            Text(when {
                failed -> "This audio format could not be played."
                !prepared -> "Loading audio…"
                playing -> "Playing audio"
                else -> "Ready to play"
            })
        }
        Slider(
            value = position.toFloat().coerceIn(0f, duration.coerceAtLeast(1).toFloat()),
            onValueChange = { position = it.toInt() },
            onValueChangeFinished = { runCatching { player?.seekTo(position) } },
            valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
            enabled = prepared && !failed
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatMediaTime(position), style = MaterialTheme.typography.labelSmall)
            Text(formatMediaTime(duration), style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun formatMediaTime(milliseconds: Int): String {
    val seconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
