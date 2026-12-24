package com.lifevault

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var alarms by remember { mutableStateOf(LifeVaultAlarm.load(context)) }
    var label by remember { mutableStateOf("LifeVault alarm") }
    var purpose by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedAlarm?>(null) }
    var selectedSound by remember { mutableStateOf<Uri?>(null) }
    var soundLabel by remember { mutableStateOf("Default alarm sound") }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            selectedSound = uri
            soundLabel = uri.lastPathSegment?.substringAfterLast(':')?.take(32) ?: "Custom audio selected"
        }
    }
    LaunchedEffect(Unit) {
        LifeVaultAlarm.createChannel(context)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    var clockNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); clockNow = System.currentTimeMillis() } }
    val now = Calendar.getInstance().apply { timeInMillis = clockNow }
    val currentMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("Alarms", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Your schedule, your sound", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
            }
            Icon(Icons.Rounded.Alarm, null, tint = Color(0xFF9EAEFF), modifier = Modifier.size(28.dp))
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (editing == null) "Create an alarm" else "Edit alarm", color = Color.White, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(value = label, onValueChange = { label = it.take(60) }, label = { Text("Alarm name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = purpose, onValueChange = { purpose = it.take(120) }, label = { Text("What is this alarm for? (Optional)") }, supportingText = { Text("Add a short reason or reminder, or leave it blank.") }, modifier = Modifier.fillMaxWidth(), maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.MusicNote, tint = Color(0xFF9EAEFF), contentDescription = null)
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Alarm sound", color = Color.White, fontWeight = FontWeight.Medium)
                        Text(soundLabel, color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    TextButton(onClick = { soundPicker.launch(arrayOf("audio/*")) }) { Text("Choose song") }
                }
                Button(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.AlarmAdd, null); Spacer(Modifier.width(8.dp))
                    Text(if (editing == null) "Choose time" else "Update alarm time")
                }
                if (editing != null) {
                    TextButton(onClick = { editing = null; label = "LifeVault alarm"; purpose = ""; selectedSound = null; soundLabel = "Default alarm sound" }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel editing") }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(android.content.Context.ALARM_SERVICE) as AlarmManager
            if (!manager.canScheduleExactAlarms()) {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2330))) {
                    Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Precise alarm access is off", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Android may delay alarms until this permission is enabled.", color = Color(0xFFD0C4D8), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                        }) { Text("Allow precise alarms") }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your alarms", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("${alarms.size} saved", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
        }
        if (alarms.isEmpty()) Text("No alarms yet. Create your first alarm above.", color = Color(0xFFA6B2C8))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(alarms, key = { it.id }) { alarm ->
                val passed = alarm.hour * 60 + alarm.minute < currentMinutes
                Card(shape = RoundedCornerShape(17.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Alarm, null, tint = if (passed) Color(0xFF79C9A2) else Color(0xFF9EAEFF))
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute), color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Text(alarm.label, color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                            if (alarm.purpose.isNotBlank()) Text(alarm.purpose, color = Color(0xFFB9C7FF), style = MaterialTheme.typography.labelSmall)
                            Text(if (passed) "Done · time has passed today" else "Upcoming", color = if (passed) Color(0xFF79C9A2) else Color(0xFF9EAEFF), style = MaterialTheme.typography.labelSmall)
                            if (LifeVaultAlarm.soundUri(context, alarm.id) != null) Text("♪ Custom sound", color = Color(0xFFB9C7FF), style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = {
                            editing = alarm
                            label = alarm.label
                            purpose = alarm.purpose
                            selectedSound = LifeVaultAlarm.soundUri(context, alarm.id)
                            soundLabel = if (selectedSound == null) "Default alarm sound" else "Custom audio selected"
                        }) { Icon(Icons.Rounded.Edit, "Edit alarm", tint = Color(0xFFB9C7FF)) }
                        IconButton(onClick = { LifeVaultAlarm.cancel(context, alarm.id); alarms = LifeVaultAlarm.load(context) }) {
                            Icon(Icons.Rounded.DeleteOutline, "Delete alarm", tint = Color(0xFFFF9B9B))
                        }
                    }
                }
            }
        }
        Text("Choose an audio file for each alarm. Alarms are one-shot; a passed time is marked Done for today. Android permissions and battery settings can affect delivery.", color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
    }
    if (showPicker) {
        val initial = editing
        val timeState = rememberTimePickerState(
            initialHour = initial?.hour ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            initialMinute = initial?.minute ?: Calendar.getInstance().get(Calendar.MINUTE)
        )
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(if (editing == null) "Select alarm time" else "Update alarm time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val id = editing?.id ?: (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
                    LifeVaultAlarm.saveAndSchedule(context, id, timeState.hour, timeState.minute, label.ifBlank { "LifeVault alarm" }, purpose)
                    LifeVaultAlarm.setSound(context, id, selectedSound?.toString())
                    alarms = LifeVaultAlarm.load(context)
                    editing = null
                    label = "LifeVault alarm"
                    purpose = ""
                    selectedSound = null
                    soundLabel = "Default alarm sound"
                    showPicker = false
                }) { Text("Save alarm") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        )
    }
}
