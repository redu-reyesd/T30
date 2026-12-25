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
import android.widget.RadioButton
import android.widget.RadioGroup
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
    private lateinit var streamGroup: RadioGroup
    private var testSpeaker: TtsSpeaker? = null
    private var testResult: String? = null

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

        // M4.4: audio-stream selector — on some ROMs one stream is swallowed
        // (e.g. alarm muted by DND policies) while another plays fine.
        root.addView(TextView(this).apply {
            text = "Alert audio stream (switch if alerts stay silent)"
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 13f
        }, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()).apply {
            setMargins(0, dp(12), 0, 0)
        })
        streamGroup = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val names = listOf("ALARM", "MEDIA", "NOTIF", "RING")
        val checkedName = if (current.alertStream in names) current.alertStream else "ALARM"
        for (name in names) {
            streamGroup.addView(RadioButton(this).apply {
                text = name
                setTextColor(Color.WHITE)
                textSize = 12f
                isChecked = name == checkedName
            })
        }
        root.addView(streamGroup, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()))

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
                store.save(
                    AlertConfig(
                        ip, caution, critical, alertsCheck.isChecked, selectedStream(),
                    ),
                )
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
        val stream = selectedStream()
        val audio = getSystemService(AudioManager::class.java)
        val streamId = streamIdFor(stream)
        val vol = audio.getStreamVolume(streamId)
        if (!sp.isReady) {
            val msg = sp.failReason
                ?: "Voice engine still starting — wait a second and press TEST again"
            Toast.makeText(
                this,
                if (sp.failReason != null) "Voice engine unavailable — $msg" else msg,
                Toast.LENGTH_LONG,
            ).show()
        } else {
            testResult = null
            sp.speak("Test alert. Coolant temperature is high. Current temperature 105 degrees Celsius")
            Toast.makeText(
                this,
                if (vol == 0) "Speaking on $stream — but that stream's volume is 0! Press VOLUME UP now"
                else "Speaking on the $stream stream (volume $vol/${audio.getStreamMaxVolume(streamId)})",
                Toast.LENGTH_LONG,
            ).show()
            pollTestResult(20)
        }
        refreshVoiceStatus()
    }

    /** Selected alert-audio-stream name from the radio group. */
    private fun selectedStream(): String {
        for (i in 0 until streamGroup.childCount) {
            val rb = streamGroup.getChildAt(i) as RadioButton
            if (rb.isChecked) return rb.text.toString()
        }
        return "ALARM"
    }

    /** Map a stream name to its AudioManager stream id (for volume reads). */
    private fun streamIdFor(name: String): Int = when (name) {
        "MEDIA" -> AudioManager.STREAM_MUSIC
        "NOTIF" -> AudioManager.STREAM_NOTIFICATION
        "RING" -> AudioManager.STREAM_RING
        else -> AudioManager.STREAM_ALARM
    }

    /**
     * After a test utterance, watch the engine: while it plays, wait; when it
     * stops, report what the engine itself said (DONE / error(code) / nothing).
     * This separates "engine silent failure" from "audio routed elsewhere".
     */
    private fun pollTestResult(attemptsLeft: Int) {
        val sp = testSpeaker ?: return
        if (sp.isSpeaking && attemptsLeft > 0) {
            handler.postDelayed({ pollTestResult(attemptsLeft - 1) }, 400)
            return
        }
        testResult = when (val r = sp.lastResult) {
            "done" -> "engine played it (DONE) ✓"
            null -> "engine never reported an utterance"
            else -> "engine reported $r"
        }
        refreshVoiceStatus()
    }

    /** Show voice-engine state + stream volume + last test result. */
    private fun refreshVoiceStatus() {
        val sp = testSpeaker
        val stream = if (::streamGroup.isInitialized) selectedStream() else "ALARM"
        val audio = getSystemService(AudioManager::class.java)
        val vol = audio.getStreamVolume(streamIdFor(stream))
        val maxVol = audio.getStreamMaxVolume(streamIdFor(stream))
        val engine = when {
            sp == null -> "unknown"
            sp.isReady -> "ready ✓"
            sp.failReason != null ->
                "NOT AVAILABLE — ${sp.failReason}. Install a speech engine (e.g. Google Speech Services) with voice data."
            else -> "initializing…"
        }
        @Suppress("DEPRECATION")
        val btOn = audio.isBluetoothA2dpOn()
        voiceStatus.text = "Voice engine: $engine\n$stream stream volume: $vol/$maxVol" +
            (if (vol == 0) "\n⚠ Volume is 0 — alerts would be SILENT. Raise it!" else "") +
            (if (btOn) "\nℹ Bluetooth audio connected — sound may go to a headset/car stereo" else "") +
            (testResult?.let { "\nLast test: $it" } ?: "")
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