package com.lifevault

import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationManagerCompat

class LifeVaultAlarmRingingService : Service() {
    private var ringtone: Ringtone? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var vibrator: Vibrator? = null
    private var activeId: Int = 0
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getIntExtra(LifeVaultAlarm.EXTRA_ID, activeId) ?: activeId
        if (intent?.action == LifeVaultAlarm.ACTION_STOP) {
            stopRinging(id)
            return START_NOT_STICKY
        }
        val label = intent?.getStringExtra(LifeVaultAlarm.EXTRA_LABEL) ?: "LifeVault alarm"\n        val purpose = intent?.getStringExtra(LifeVaultAlarm.EXTRA_PURPOSE) ?: ""
        activeId = id
        try {
            val notification = LifeVaultAlarm.ringingNotification(this, id, label, purpose)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(id, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else startForeground(id, notification)
            startAlarmOutput()
        } catch (_: Exception) {
            stopRinging(id)
        }
        return START_NOT_STICKY
    }

    private fun startAlarmOutput() {
        if (ringtone?.isPlaying == true) return
        val power = getSystemService(POWER_SERVICE) as PowerManager
        if (wakeLock?.isHeld != true) {
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LifeVault:AlarmRinging").apply {
                setReferenceCounted(false)
                acquire(30 * 60 * 1000L)
            }
        }

        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                .setOnAudioFocusChangeListener { }
                .build()
            focusRequest = request
            audioManager?.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager?.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }

        val manager = RingtoneManager(this)
        manager.setType(RingtoneManager.TYPE_ALARM)
        val candidates = listOf(
            LifeVaultAlarm.soundUri(this, activeId),
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ).filterNotNull().distinct()

        var started = false
        for (uri in candidates) {
            try {
                val candidate = RingtoneManager.getRingtone(this, uri) ?: continue
                candidate.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                candidate.streamType = AudioManager.STREAM_ALARM
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) candidate.isLooping = true
                candidate.play()
                if (candidate.isPlaying) {
                    ringtone = candidate
                    started = true
                    break
                } else candidate.stop()
            } catch (_: Exception) { }
        }
        startVibration()
        if (!started) {
            stopRinging(activeId)
            throw IllegalStateException("No playable alarm tone is available")
        }
    }

    private fun startVibration() {
        try {
            @Suppress("DEPRECATION")
            val vib = getSystemService(VIBRATOR_SERVICE) as Vibrator
            vibrator = vib
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 650, 300, 650, 300, 1100), 0))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(longArrayOf(0, 650, 300, 650, 300, 1100), 0)
            }
        } catch (_: Exception) { }
    }

    private fun stopRinging(id: Int) {
        try { ringtone?.stop() } catch (_: Exception) { }
        ringtone = null
        try { vibrator?.cancel() } catch (_: Exception) { }
        vibrator = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager?.abandonAudioFocus(null)
        }
        focusRequest = null
        NotificationManagerCompat.from(this).cancel(id)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        try { ringtone?.stop() } catch (_: Exception) { }
        ringtone = null
        try { vibrator?.cancel() } catch (_: Exception) { }
        vibrator = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        focusRequest?.let { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) audioManager?.abandonAudioFocusRequest(it) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}