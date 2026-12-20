package com.lifevault

import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat

class LifeVaultAlarmRingingService : Service() {
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var activeId: Int = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getIntExtra(LifeVaultAlarm.EXTRA_ID, activeId) ?: activeId
        if (intent?.action == LifeVaultAlarm.ACTION_STOP) {
            stopRinging(id)
            return START_NOT_STICKY
        }
        val label = intent?.getStringExtra(LifeVaultAlarm.EXTRA_LABEL) ?: "LifeVault alarm"
        activeId = id
        val notification = LifeVaultAlarm.ringingNotification(this, id, label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(id, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(id, notification)
        }
        startAudio()
        return START_NOT_STICKY
    }

    private fun startAudio() {
        if (player?.isPlaying == true) return
        runCatching {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LifeVault:AlarmRinging").apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L)
            }
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                setDataSource(this@LifeVaultAlarmRingingService, uri)
                isLooping = true
                setOnErrorListener { mp, _, _ -> mp.release(); player = null; stopSelf(); true }
                prepare()
                start()
            }
        }.onFailure {
            stopSelf()
        }
    }

    private fun stopRinging(id: Int) {
        runCatching { player?.stop() }
        player?.release()
        player = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        NotificationManagerCompat.from(this).cancel(id)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { player?.stop() }
        player?.release()
        player = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
