package com.lifevault

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import android.app.NotificationChannel
import android.app.NotificationManager
import java.util.Calendar

object LifeVaultAlarm {
    private const val PREFS = "lifevault_alarms"
    private const val CHANNEL = "lifevault_alarm_channel_v2"
    const val EXTRA_LABEL = "alarm_label"
    const val EXTRA_ID = "alarm_id"

    fun saveAndSchedule(context: Context, id: Int, hour: Int, minute: Int, label: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putInt("hour_$id", hour).putInt("minute_$id", minute)
            .putString("label_$id", label).putBoolean("enabled_$id", true).apply()
        schedule(context, id, hour, minute, label)
    }

    fun schedule(context: Context, id: Int, hour: Int, minute: Int, label: String) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, LifeVaultAlarmReceiver::class.java).apply {
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_LABEL, label)
        }
        val pending = PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && manager.canScheduleExactAlarms()) {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(next.timeInMillis, pending), pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
            }
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
        }
    }

    fun cancel(context: Context, id: Int) {
        val intent = Intent(context, LifeVaultAlarmReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("hour_$id").remove("minute_$id").remove("label_$id").remove("enabled_$id").apply()
    }

    fun load(context: Context): List<SavedAlarm> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.keys.filter { it.startsWith("hour_") }.mapNotNull { key ->
            val id = key.removePrefix("hour_").toIntOrNull() ?: return@mapNotNull null
            if (!prefs.getBoolean("enabled_$id", false)) return@mapNotNull null
            SavedAlarm(id, prefs.getInt("hour_$id", 7), prefs.getInt("minute_$id", 0), prefs.getString("label_$id", "LifeVault alarm") ?: "LifeVault alarm")
        }.sortedWith(compareBy<SavedAlarm> { it.hour }.thenBy { it.minute })
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(CHANNEL, "LifeVault ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Audible alarm alerts for alarms scheduled in LifeVault"
                setSound(sound, attributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 700, 350, 700, 350, 1000)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    fun notify(context: Context, id: Int, label: String) {
        createChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label.ifBlank { "LifeVault alarm" })
            .setContentText("Your scheduled alarm is due.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setVibrate(longArrayOf(0, 700, 350, 700, 350, 1000))
            .build()
        try { NotificationManagerCompat.from(context).notify(id, notification) } catch (_: SecurityException) { }
    }
}

data class SavedAlarm(val id: Int, val hour: Int, val minute: Int, val label: String)

class LifeVaultAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(LifeVaultAlarm.EXTRA_ID, 0)
        val label = intent.getStringExtra(LifeVaultAlarm.EXTRA_LABEL) ?: "LifeVault alarm"
        LifeVaultAlarm.notify(context, id, label)
    }
}
