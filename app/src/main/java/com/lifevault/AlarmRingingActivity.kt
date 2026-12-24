package com.lifevault

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlarmRingingActivity : Activity() {
    private var alarmId: Int = 0
    private var alarmLabel: String = "LifeVault alarm"
    private var alarmPurpose: String = ""
    private lateinit var clockText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        window.statusBarColor = Color.rgb(8, 13, 25)
        window.navigationBarColor = Color.rgb(8, 13, 25)
        readIntent(intent)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(30), dp(38), dp(30), dp(34))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(8, 13, 25), Color.rgb(17, 29, 51), Color.rgb(8, 13, 25)))
        }
        val brand = TextView(this).apply {
            text = "LIFEVault  /  WAKE-UP"
            textSize = 12f
            letterSpacing = .18f
            setTextColor(Color.rgb(154, 177, 229))
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        root.addView(brand, match())
        val icon = TextView(this).apply {
            text = "◷"
            textSize = 62f
            setTextColor(Color.rgb(142, 169, 255))
            gravity = Gravity.CENTER
            setPadding(0, dp(32), 0, dp(10))
        }
        root.addView(icon, match())
        clockText = TextView(this).apply {
            text = SimpleDateFormat("h:mm", Locale.getDefault()).format(Date())
            textSize = 62f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }
        root.addView(clockText, match())
        val date = TextView(this).apply {
            text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
            textSize = 14f
            setTextColor(Color.rgb(163, 177, 202))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(28))
        }
        root.addView(date, match())
        val divider = android.view.View(this).apply { setBackgroundColor(Color.rgb(48, 65, 96)) }
        val dividerParams = LinearLayout.LayoutParams(dp(54), dp(2)).apply { gravity = Gravity.CENTER; bottomMargin = dp(24) }
        root.addView(divider, dividerParams)
        val heading = TextView(this).apply {
            text = "It’s time"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        root.addView(heading, match())
        val label = TextView(this).apply {
            text = alarmLabel
            textSize = 16f
            setTextColor(Color.rgb(177, 191, 216))
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(42))
        }
        root.addView(label, match())
        if (alarmPurpose.isNotBlank()) {
            val purpose = TextView(this).apply { text = alarmPurpose; textSize = 14f; setTextColor(Color.rgb(142, 169, 255)); gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(28)) }
            root.addView(purpose, match())
        }
        val snooze = makeButton("SNOOZE  ·  5 MINUTES", Color.rgb(74, 105, 178), Color.WHITE)
        snooze.setOnClickListener {
            LifeVaultAlarm.scheduleAfterDelay(this, alarmId, alarmLabel, 5 * 60 * 1000L, alarmPurpose)
            stopCurrentAlarm()
            finish()
        }
        root.addView(snooze, buttonParams())
        val changeTime = makeButton("CHANGE ALARM TIME", Color.rgb(28, 43, 68), Color.rgb(190, 207, 244))
        changeTime.setOnClickListener {
            val now = java.util.Calendar.getInstance()
            TimePickerDialog(this, { _, hour, minute ->
                LifeVaultAlarm.saveAndSchedule(this, alarmId, hour, minute, alarmLabel, alarmPurpose)
                stopCurrentAlarm()
                finish()
            }, now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE),
                android.text.format.DateFormat.is24HourFormat(this)).show()
        }
        root.addView(changeTime, buttonParams().apply { topMargin = dp(12) })
        val stop = makeButton("DISMISS ALARM", Color.rgb(32, 44, 65), Color.rgb(225, 233, 247))
        stop.setOnClickListener { stopCurrentAlarm(); finish() }
        root.addView(stop, buttonParams().apply { topMargin = dp(10) })
        val footer = TextView(this).apply {
            text = "LIFEVault  •  PERSONAL TIME, PROTECTED"
            textSize = 10f
            letterSpacing = .12f
            setTextColor(Color.rgb(106, 126, 160))
            gravity = Gravity.CENTER
            setPadding(0, dp(38), 0, 0)
        }
        root.addView(footer, match())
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
        alarmPurpose = intent?.getStringExtra(LifeVaultAlarm.EXTRA_PURPOSE) ?: ""
    }

    private fun stopCurrentAlarm() {
        // Stop the ringing service directly from the visible alarm screen. This avoids
        // relying on a queued broadcast while the activity is closing.
        stopService(Intent(this, LifeVaultAlarmRingingService::class.java))
        NotificationManagerCompat.from(this).cancel(alarmId)
    }

    private fun makeButton(textValue: String, color: Int, textColor: Int) = Button(this).apply {
        text = textValue
        textSize = 13f
        letterSpacing = .06f
        setTextColor(textColor)
        isAllCaps = false
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(color)
        }
        minHeight = dp(58)
        stateListAnimator = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun match() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    private fun buttonParams() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58))
}