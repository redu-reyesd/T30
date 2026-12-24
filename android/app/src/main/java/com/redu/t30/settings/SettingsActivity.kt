package com.redu.t30.settings

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.redu.t30.alert.AlertConfig
import com.redu.t30.alert.TtsSpeaker
import com.redu.t30.service.ObdService

/**
 * M4 settings: scanner IP + alert thresholds. Saved values apply
 * immediately — the service reconnects with the new host via
 * [ObdService.ACTION_APPLY_SETTINGS].
 */
class SettingsActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var voiceStatus: TextView
    private var testSpeaker: TtsSpeaker? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0E1115")

        val store = SettingsStore(this)
        val current = store.load()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0E1115"))
            setPadding(dp(16), dp(24), dp(16), dp(16))
        }

        root.addView(TextView(this).apply {
            text = "SETTINGS"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
        }, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()))

        val ipEdit = field(root, "Scanner IP", current.scannerIp)
        val cautionEdit = field(root, "Caution threshold (°C)", current.cautionC.toString())
        val criticalEdit = field(root, "Critical threshold (°C)", current.criticalC.toString())

        val alertsCheck = CheckBox(this).apply {
            text = "Voice alerts enabled"
            setTextColor(Color.WHITE)
            isChecked = current.alertsEnabled
        }
        root.addView(alertsCheck, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()).apply {
            setMargins(0, dp(12), 0, 0)
        })

        voiceStatus = TextView(this).apply {
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 13f
        }
        root.addView(voiceStatus, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()).apply {
            setMargins(0, dp(10), 0, 0)
        })

        // Pre-initialize the voice engine when the screen opens so the TEST
        // button speaks immediately instead of waiting for async init.
        testSpeaker = TtsSpeaker(this)
        refreshVoiceStatus()
        for (delayMs in longArrayOf(800, 2000, 4000)) {
            handler.postDelayed({ refreshVoiceStatus() }, delayMs)
        }

        val testButton = Button(this).apply {
            text = "TEST ALERT (voice)"
            setOnClickListener { testVoice() }
        }
        root.addView(testButton, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()).apply {
            setMargins(0, dp(12), 0, 0)
        })

        val save = Button(this).apply {
            text = "SAVE"
            setOnClickListener {
                val ip = ipEdit.text.toString().trim()
                if (ip.isEmpty()) {
                    Toast.makeText(this@SettingsActivity, "Enter the scanner IP", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val caution = cautionEdit.text.toString().toIntOrNull()
                if (caution == null || caution < 50 || caution > 150) {
                    Toast.makeText(this@SettingsActivity, "Caution must be 50–150 °C", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val critical = criticalEdit.text.toString().toIntOrNull()
                if (critical == null || critical < 50 || critical > 200) {
                    Toast.makeText(this@SettingsActivity, "Critical must be 50–200 °C", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (critical <= caution) {
                    Toast.makeText(this@SettingsActivity, "Critical must be above caution", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                store.save(AlertConfig(ip, caution, critical, alertsCheck.isChecked))
                startForegroundService(
                    Intent(this@SettingsActivity, ObdService::class.java).apply {
                        action = ObdService.ACTION_APPLY_SETTINGS
                    }
                )
                finish()
            }
        }
        root.addView(save, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()).apply {
            setMargins(0, dp(16), 0, 0)
        })

        setContentView(root)
    }

    override fun onDestroy() {
        testSpeaker?.shutdown()
        super.onDestroy()
    }

    /** Speak the exact caution message format the alert engine uses. */
    private fun testVoice() {
        val sp = testSpeaker ?: return
        val audio = getSystemService(AudioManager::class.java)
        val vol = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        if (!sp.isReady) {
            val msg = sp.failReason
                ?: "Voice engine still starting — wait a second and press TEST again"
            Toast.makeText(
                this,
                if (sp.failReason != null) "Voice engine unavailable — $msg" else msg,
                Toast.LENGTH_LONG,
            ).show()
        } else {
            sp.speak("Test alert. Coolant temperature is high. Current temperature 105 degrees Celsius")
            Toast.makeText(
                this,
                if (vol == 0) "Speaking — but ALARM volume is 0! Press VOLUME UP now to hear it"
                else "Speaking on the ALARM stream (volume $vol/${audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)})",
                Toast.LENGTH_LONG,
            ).show()
        }
        refreshVoiceStatus()
    }

    /** Show voice-engine state + alarm volume so silence is never a mystery. */
    private fun refreshVoiceStatus() {
        val sp = testSpeaker
        val audio = getSystemService(AudioManager::class.java)
        val vol = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val engine = when {
            sp == null -> "unknown"
            sp.isReady -> "ready ✓"
            sp.failReason != null ->
                "NOT AVAILABLE — ${sp.failReason}. Install a speech engine (e.g. Google Speech Services) with voice data."
            else -> "initializing…"
        }
        voiceStatus.text = "Voice engine: $engine\nAlarm volume: $vol/$maxVol" +
            (if (vol == 0) "\n⚠ Volume is 0 — alerts would be SILENT. Raise the alarm volume!" else "")
        voiceStatus.setTextColor(
            if (vol == 0) Color.parseColor("#EF5350") else Color.parseColor("#9AA0A6"),
        )
    }

    /** Label + input field appended to [root]; returns the input for later reading. */
    private fun field(root: LinearLayout, label: String, value: String): EditText {
        root.addView(TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 13f
        }, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()).apply {
            setMargins(0, dp(16), 0, dp(4))
        })
        val edit = EditText(this).apply {
            setText(value)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#5F6368"))
            textSize = 16f
        }
        root.addView(edit, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()))
        return edit
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun wrap() = LinearLayout.LayoutParams.WRAP_CONTENT
    private fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h)
}