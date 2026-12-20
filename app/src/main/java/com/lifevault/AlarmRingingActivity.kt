package com.lifevault

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class AlarmRingingActivity : Activity() {
    private var alarmId: Int = 0
    private var alarmLabel: String = "LifeVault alarm"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        setFinishOnTouchOutside(false)
        readIntent(intent)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 48, 36, 48)
            setBackgroundColor(Color.rgb(9, 13, 24))
        }
        root.addView(TextView(this).apply {
            text = "LIFEVault"
            textSize = 15f
            setTextColor(Color.rgb(158, 174, 255))
            gravity = Gravity.CENTER
        }, match())
        root.addView(TextView(this).apply {
            text = "ALARM"
            textSize = 38f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 8)
        }, match())
        root.addView(TextView(this).apply {
            text = alarmLabel
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 36)
        }, match())
        root.addView(Button(this).apply {
            text = "Snooze · 5 minutes"
            setOnClickListener { sendAlarmAction(LifeVaultAlarm.ACTION_SNOOZE); finish() }
        }, buttonParams())
        root.addView(Button(this).apply {
            text = "Stop alarm"
            setOnClickListener { sendAlarmAction(LifeVaultAlarm.ACTION_STOP); finish() }
        }, buttonParams())
        setContentView(root)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        alarmId = intent?.getIntExtra(LifeVaultAlarm.EXTRA_ID, 0) ?: 0
        alarmLabel = intent?.getStringExtra(LifeVaultAlarm.EXTRA_LABEL) ?: "LifeVault alarm"
    }

    private fun sendAlarmAction(action: String) {
        sendBroadcast(Intent(this, LifeVaultAlarmActionReceiver::class.java).apply {
            this.action = action
            putExtra(LifeVaultAlarm.EXTRA_ID, alarmId)
            putExtra(LifeVaultAlarm.EXTRA_LABEL, alarmLabel)
        })
    }

    private fun match() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun buttonParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = 14 }
}
