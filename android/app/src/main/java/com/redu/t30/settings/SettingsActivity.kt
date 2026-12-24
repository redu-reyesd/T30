package com.redu.t30.settings

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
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

        val testButton = Button(this).apply {
            text = "TEST ALERT (voice)"
            setOnClickListener {
                // Voice check: speaks the exact caution message format the
                // alert engine uses, on the ALARM audio stream. TTS
                // initializes async, so keep the activity alive 5 s for the
                // queued flush to play before shutdown.
                val speaker = TtsSpeaker(this@SettingsActivity)
                speaker.speak("Test alert. Coolant temperature is high. Current temperature 105 degrees Celsius")
                root.postDelayed({ speaker.shutdown() }, 5000)
            }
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