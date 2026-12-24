package com.lifevault

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object LifeVaultAlarm {
    private const val PREFS = "lifevault_alarms"
    const val CHANNEL = "lifevault_alarm_channel_v3"
    const val EXTRA_LABEL = "alarm_label"
    const val EXTRA_ID = "alarm_id"
    const val EXTRA_PURPOSE = "alarm_purpose"
    const val ACTION_STOP = "com.lifevault.alarm.STOP"
    const val ACTION_SNOOZE = "com.lifevault.alarm.SNOOZE"

    fun saveAndSchedule(context: Context, id: Int, hour: Int, minute: Int, label: String, purpose: String = "") {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("hour_$id", hour).putInt("minute_$id", minute)
            .putString("label_$id", label).putString("purpose_$id", purpose.take(120)).putBoolean("enabled_$id", true).apply()
        schedule(context, id, hour, minute, label, purpose)
    }

    fun schedule(context: Context, id: Int, hour: Int, minute: Int, label: String, purpose: String = "") {
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        scheduleAt(context, id, label, purpose, next.timeInMillis)
    }

    fun scheduleAfterDelay(context: Context, id: Int, label: String, delayMillis: Long, purpose: String = "") {
        scheduleAt(context, id, label, purpose, System.currentTimeMillis() + delayMillis)
    }

    private fun scheduleAt(context: Context, id: Int, label: String, purpose: String, atMillis: Long) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, LifeVaultAlarmReceiver::class.java).apply {
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_LABEL, label)
            putExtra(EXTRA_PURPOSE, purpose)
        }
        val pending = PendingIntent.getBroadcast(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            // AlarmClock scheduling is the highest-priority exact alarm path and avoids
            // the idle batching that can affect ordinary exact-and-idle alarms.
            val showIntent = PendingIntent.getActivity(
                context,
                id + 500000,
                Intent(context, AlarmRingingActivity::class.java).apply {
                    putExtra(EXTRA_ID, id)
                    putExtra(EXTRA_LABEL, label)
                    putExtra(EXTRA_PURPOSE, purpose)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, showIntent), pending)
        } catch (_: SecurityException) {
            // Retain a best-effort fallback if Android revokes exact-alarm access.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            }
        }
    }

    fun setSound(context: Context, id: Int, uri: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("sound_$id", uri).apply()
    }

    fun soundUri(context: Context, id: Int): android.net.Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("sound_$id", null)?.let { runCatching { android.net.Uri.parse(it) }.getOrNull() }

    fun cancel(context: Context, id: Int) {
        val intent = Intent(context, LifeVaultAlarmReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        stopRinging(context, id)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("hour_$id").remove("minute_$id").remove("label_$id").remove("purpose_$id").remove("enabled_$id").remove("sound_$id").apply()
    }

    fun load(context: Context): List<SavedAlarm> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.keys.filter { it.startsWith("hour_") }.mapNotNull { key ->
            val id = key.removePrefix("hour_").toIntOrNull() ?: return@mapNotNull null
            if (!prefs.getBoolean("enabled_$id", false)) return@mapNotNull null
            SavedAlarm(id, prefs.getInt("hour_$id", 7), prefs.getInt("minute_$id", 0),
                prefs.getString("label_$id", "LifeVault alarm") ?: "LifeVault alarm",
                prefs.getString("purpose_$id", "") ?: "")
        }.sortedWith(compareBy<SavedAlarm> { it.hour }.thenBy { it.minute })
    }

    fun stopRinging(context: Context, id: Int) {
        context.sendBroadcast(Intent(context, LifeVaultAlarmActionReceiver::class.java).apply {
            action = ACTION_STOP
            putExtra(EXTRA_ID, id)
        })
        NotificationManagerCompat.from(context).cancel(id)
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(CHANNEL, "LifeVault ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Persistent controls for alarms currently ringing"
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 700, 350, 700, 350, 1000)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun ringingNotification(context: Context, id: Int, label: String, purpose: String = ""): Notification {
        createChannel(context)
        val openIntent = PendingIntent.getActivity(
            context, id, Intent(context, AlarmRingingActivity::class.java).apply {
                putExtra(EXTRA_ID, id); putExtra(EXTRA_LABEL, label); putExtra(EXTRA_PURPOSE, purpose)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun actionIntent(action: String, request: Int) = PendingIntent.getBroadcast(
            context, request, Intent(context, LifeVaultAlarmActionReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_ID, id)
                putExtra(EXTRA_LABEL, label)
                putExtra(EXTRA_PURPOSE, purpose)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label.ifBlank { "LifeVault alarm" })
            .setContentText("Alarm is ringing")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openIntent)
            .setFullScreenIntent(openIntent, true)
            .addAction(android.R.drawable.ic_media_pause, "Snooze 5 min", actionIntent(ACTION_SNOOZE, id + 100000))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", actionIntent(ACTION_STOP, id + 200000))
            .build()
    }
}

data class SavedAlarm(val id: Int, val hour: Int, val minute: Int, val label: String, val purpose: String = "")

class LifeVaultAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(LifeVaultAlarm.EXTRA_ID, 0)
        val label = intent.getStringExtra(LifeVaultAlarm.EXTRA_LABEL) ?: "LifeVault alarm"
        val purpose = intent.getStringExtra(LifeVaultAlarm.EXTRA_PURPOSE) ?: ""
        try {
            androidx.core.content.ContextCompat.startForegroundService(
                context, Intent(context, LifeVaultAlarmRingingService::class.java).apply {
                    putExtra(LifeVaultAlarm.EXTRA_ID, id)
                    putExtra(LifeVaultAlarm.EXTRA_LABEL, label)
                    putExtra(LifeVaultAlarm.EXTRA_PURPOSE, purpose)
                }
            )
        } catch (_: Exception) {
            // If the device blocks foreground-service launch, retain a visible alarm alert.
            try { NotificationManagerCompat.from(context).notify(id, LifeVaultAlarm.ringingNotification(context, id, label, purpose)) }
            catch (_: SecurityException) { }
        }
    }
}

class LifeVaultAlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(LifeVaultAlarm.EXTRA_ID, 0)
        when (intent.action) {
            LifeVaultAlarm.ACTION_STOP -> {
                context.stopService(Intent(context, LifeVaultAlarmRingingService::class.java))
                NotificationManagerCompat.from(context).cancel(id)
            }
            LifeVaultAlarm.ACTION_SNOOZE -> {
                val label = intent.getStringExtra(LifeVaultAlarm.EXTRA_LABEL) ?: "LifeVault alarm"
                val purpose = intent.getStringExtra(LifeVaultAlarm.EXTRA_PURPOSE) ?: ""
                context.stopService(Intent(context, LifeVaultAlarmRingingService::class.java))
                NotificationManagerCompat.from(context).cancel(id)
                LifeVaultAlarm.scheduleAfterDelay(context, id, label, 5 * 60 * 1000L, purpose)
            }
        }
    }
}

class LifeVaultAlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        // AlarmManager entries are cleared by Android after a reboot or app replacement.
        // Rebuild both alarm types from their persistent stores. Reminder data is encrypted,
        // so load it off the receiver thread and finish the pending broadcast afterwards.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LifeVaultAlarm.load(context).forEach { alarm ->
                    LifeVaultAlarm.schedule(context, alarm.id, alarm.hour, alarm.minute, alarm.label, alarm.purpose)
                }
                runCatching {
                    EncryptedReminderStore.list(context)
                        .filter { it.dueAt > System.currentTimeMillis() }
                        .forEach { reminder ->
                            LifeVaultReminderScheduler.schedule(context, reminder)
                        }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
