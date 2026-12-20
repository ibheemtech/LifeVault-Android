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
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var alarms by remember { mutableStateOf(LifeVaultAlarm.load(context)) }
    var label by remember { mutableStateOf("LifeVault alarm") }
    var showPicker by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        LifeVaultAlarm.createChannel(context)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
            Column {
                Text("Alarms", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Ringing alarms with snooze and stop controls", color = Color(0xFFA6B2C8), style = MaterialTheme.typography.labelSmall)
            }
        }
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Create an alarm", color = Color.White, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(value = label, onValueChange = { label = it.take(60) }, label = { Text("Alarm label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.AlarmAdd, null); Spacer(Modifier.width(8.dp)); Text("Choose time")
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(android.content.Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2330))) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Precise alarm access is off", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Android may delay alarms until this permission is enabled.", color = Color(0xFFD0C4D8), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                            }
                        }) { Text("Allow precise alarms") }
                    }
                }
            }
        }
        Text("Your alarms (${alarms.size})", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (alarms.isEmpty()) Text("No alarms yet. Create one above.", color = Color(0xFFA6B2C8))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(alarms, key = { it.id }) { alarm ->
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF151D2E))) {
                    Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Alarm, null, tint = Color(0xFF9EAEFF))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute), color = Color.White, style = MaterialTheme.typography.headlineSmall)
                            Text(alarm.label, color = Color(0xFFA6B2C8), style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = {
                            LifeVaultAlarm.cancel(context, alarm.id)
                            alarms = LifeVaultAlarm.load(context)
                        }) { Icon(Icons.Rounded.DeleteOutline, "Delete alarm", tint = Color(0xFFFF9B9B)) }
                    }
                }
            }
        }
        Text("Alarms are one-shot. When due, LifeVault opens a full-screen alarm with continuous sound and vibration, plus Snooze (5 minutes) and Stop controls. Android notification and full-screen alert permissions, sound settings, and battery restrictions can affect delivery.", color = Color(0xFF8996AE), style = MaterialTheme.typography.labelSmall)
    }
    if (showPicker) {
        val timeState = rememberTimePickerState()
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Select alarm time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val id = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
                    LifeVaultAlarm.saveAndSchedule(context, id, timeState.hour, timeState.minute, label.ifBlank { "LifeVault alarm" })
                    alarms = LifeVaultAlarm.load(context)
                    showPicker = false
                }) { Text("Save alarm") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        )
    }
}
