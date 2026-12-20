package com.lifevault

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VoiceRecorderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var recordings by remember { mutableStateOf<List<PrivateRecording>>(emptyList()) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeFile by remember { mutableStateOf<File?>(null) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var recording by remember { mutableStateOf(false) }
    var playingId by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playbackFile by remember { mutableStateOf<File?>(null) }
    var status by remember { mutableStateOf("Recordings are encrypted before they are saved.") }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            runCatching { EncryptedRecordingStore.list(context) }
                .onSuccess { recordings = it }
                .onFailure { status = it.message ?: "Could not load recordings." }
        }
    }
    fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingId = null
        playbackFile?.delete()
        playbackFile = null
    }
    fun beginRecording() {
        if (recording || busy) return
        runCatching { createRecorder(context) }.onSuccess { (createdRecorder, output) ->
            recorder = createdRecorder
            activeFile = output
            startedAt = System.currentTimeMillis()
            elapsedMs = 0L
            recording = true
            status = "Recording. Speak close to your phone's microphone."
        }.onFailure {
            status = "Could not start recording: ${it.message ?: "Microphone unavailable"}"
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginRecording()
        else status = "Microphone permission was denied. Allow it in Android app settings to record."
    }

    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(recording) {
        while (recording) {
            elapsedMs = System.currentTimeMillis() - startedAt
            delay(250)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            activeFile?.delete()
            runCatching { player?.stop() }
            runCatching { player?.release() }
            playbackFile?.delete()
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("Voice Recorder", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Private encrypted audio notes", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
            }
            Icon(Icons.Rounded.Lock, null, tint = Color(0xFF9EAEFF))
        }
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(
                Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    if (recording) Icons.Rounded.FiberManualRecord else Icons.Rounded.Mic,
                    null,
                    tint = if (recording) Color(0xFFFF7777) else Color(0xFF9EAEFF),
                    modifier = Modifier.size(48.dp)
                )
                Text(if (recording) "Recording in progress" else "Ready to record", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(formatDuration(if (recording) elapsedMs else 0L), color = Color(0xFFE5EAF8), style = MaterialTheme.typography.headlineMedium)
                Text(if (recording) "Keep LifeVault open until you stop and save." else "Allow microphone access, then tap record.", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                Button(
                    enabled = !busy,
                    onClick = {
                        if (!recording) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                beginRecording()
                            } else {
                                permission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        } else {
                            val activeRecorder = recorder
                            val source = activeFile
                            val duration = System.currentTimeMillis() - startedAt
                            recorder = null
                            recording = false
                            busy = true
                            val stopped = runCatching { activeRecorder?.stop(); true }.getOrElse { false }
                            runCatching { activeRecorder?.reset() }
                            runCatching { activeRecorder?.release() }
                            scope.launch {
                                if (stopped && source != null && source.isFile && source.length() > 512 && duration >= 700) {
                                    runCatching { EncryptedRecordingStore.save(context, source, duration) }
                                        .onSuccess {
                                            status = "Recording saved and encrypted (${formatDuration(duration)})."
                                            refresh()
                                        }
                                        .onFailure { status = it.message ?: "Could not encrypt and save the recording." }
                                } else {
                                    status = "No usable audio was captured. Check microphone permission and try speaking for at least one second."
                                }
                                source?.delete()
                                activeFile = null
                                busy = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (recording) Color(0xFF9B3434) else Color(0xFF354B91))
                ) {
                    Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (recording) "Stop and save securely" else "Start recording")
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Saved recordings", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(recordings.size.toString(), color = Color(0xFFA6B2C8))
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (recordings.isEmpty()) {
            Text("No recordings saved yet.", color = Color(0xFFA6B2C8))
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recordings, key = { it.id }) { item ->
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.GraphicEq, null, tint = Color(0xFF9EAEFF))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Voice recording", color = Color.White, fontWeight = FontWeight.Medium)
                                Text(
                                    SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault()).format(Date(item.createdAt)) +
                                        " • " + formatDuration(item.durationMs),
                                    color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall
                                )
                            }
                            IconButton(onClick = {
                                if (playingId == item.id) stopPlayback() else scope.launch {
                                    stopPlayback()
                                    busy = true
                                    runCatching {
                                        val file = EncryptedRecordingStore.decryptToCache(context, item.id)
                                        playbackFile = file
                                        val media = MediaPlayer()
                                        try {
                                            media.setAudioAttributes(
                                                android.media.AudioAttributes.Builder()
                                                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                                    .build()
                                            )
                                            media.setOnCompletionListener { stopPlayback() }
                                            media.setOnErrorListener { _, what, extra ->
                                                status = "Playback failed (audio error $what/$extra). The saved recording is still encrypted."
                                                stopPlayback()
                                                true
                                            }
                                            media.setDataSource(file.absolutePath)
                                            media.prepare()
                                            media.start()
                                            player = media
                                            playingId = item.id
                                            status = "Playing saved voice recording."
                                        } catch (error: Exception) {
                                            runCatching { media.release() }
                                            file.delete()
                                            playbackFile = null
                                            throw error
                                        }
                                    }.onFailure { status = it.message ?: "Could not play recording." }
                                    busy = false
                                }
                            }) {
                                Icon(if (playingId == item.id) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, "Play recording", tint = Color(0xFFB9C7FF))
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    if (playingId == item.id) stopPlayback()
                                    runCatching { EncryptedRecordingStore.delete(context, item.id) }
                                        .onSuccess { status = "Recording deleted."; refresh() }
                                        .onFailure { status = it.message ?: "Delete failed." }
                                }
                            }) { Icon(Icons.Rounded.DeleteOutline, "Delete", tint = Color(0xFFFF9B9B)) }
                        }
                    }
                }
            }
        }
        Text(status, color = Color(0xFFB9C7FF), style = MaterialTheme.typography.bodySmall)
        Text(
            "Microphone audio is captured in temporary app storage, then encrypted before being kept in your vault. Keep the app open until you stop and save.",
            color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall
        )
    }
}

private fun createRecorder(context: android.content.Context): Pair<MediaRecorder, File> {
    val output = File(context.cacheDir, "recording_${System.currentTimeMillis()}.m4a")
    val mediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
    try {
        mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mediaRecorder.setAudioEncodingBitRate(128000)
        mediaRecorder.setAudioSamplingRate(44100)
        mediaRecorder.setOutputFile(output.absolutePath)
        mediaRecorder.prepare()
        mediaRecorder.start()
        return mediaRecorder to output
    } catch (error: Exception) {
        runCatching { mediaRecorder.reset() }
        runCatching { mediaRecorder.release() }
        output.delete()
        throw error
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000).toInt()
    return "%02d:%02d".format(total / 60, total % 60)
}
