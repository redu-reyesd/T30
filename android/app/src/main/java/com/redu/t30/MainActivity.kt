package com.redu.t30

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.redu.t30.obd.LiveObd
import com.redu.t30.obd.LiveObdSource
import com.redu.t30.service.ObdService
import com.redu.t30.settings.SettingsActivity
import com.redu.t30.settings.SettingsStore
import com.redu.t30.ui.BatteryBarView
import com.redu.t30.ui.DemoFeed
import com.redu.t30.ui.GaugeView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * M3 — dashboard for the live OBD feed.
 *
 * Gauges are driven by [LiveObd]: the foreground service ([ObdService]) polls
 * the Steren scanner with auto-reconnect, so monitoring survives screen-off.
 * DEMO mode keeps the M2 fake feed for UI testing without a scanner.
 * See ANDROID_PLAN.md in the repo root for the full strategy.
 */
class MainActivity : Activity() {

    private val feed = DemoFeed()
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var tempGauge: GaugeView
    private lateinit var rpmGauge: GaugeView
    private lateinit var speedGauge: GaugeView
    private lateinit var batteryBar: BatteryBarView
    private lateinit var statusText: TextView
    private lateinit var modeButton: Button
    private lateinit var monitorButton: Button
    private lateinit var settingsButton: Button

    private var live = true
    private var monitoring = true
    private val settings by lazy { SettingsStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0E1115")
        // M4.4: keep the display awake while the dashboard is open (car-mount
        // use — the gauges must stay visible without touching the phone).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0E1115"))
            setPadding(dp(16), dp(24), dp(16), dp(16))
        }

        root.addView(TextView(this).apply {
            text = "T30 MONITOR"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
        }, matchWrap())

        statusText = TextView(this).apply {
            text = "LIVE — starting…"
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        root.addView(statusText, matchWrap().apply { setMargins(0, dp(4), 0, dp(12)) })

        // Coolant temp — the gauge this app exists for. Zone positions come
        // from the saved alert thresholds (applyThresholds), not hardcoded.
        tempGauge = gauge("COOLANT °C", 0f, 150f)
        root.addView(tempGauge, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(300)))
        applyThresholds()

        // RPM + speed side by side
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rpmGauge = gauge("RPM", 0f, 8000f, critical = 6500f)
        speedGauge = gauge("SPEED km/h", 0f, 180f)
        row.addView(rpmGauge, gaugeRowLp())
        row.addView(speedGauge, gaugeRowLp())
        root.addView(row, matchWrap())

        batteryBar = BatteryBarView(this)
        root.addView(batteryBar, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)).apply {
            setMargins(0, dp(12), 0, dp(4))
        })

        // Controls: LIVE/DEMO toggle + monitoring start/stop
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeButton = Button(this).apply {
            text = "MODE: LIVE"
            textSize = 12f
            setOnClickListener { toggleMode() }
        }
        monitorButton = Button(this).apply {
            text = "STOP MONITORING"
            textSize = 12f
            setOnClickListener { toggleMonitoring() }
        }
        settingsButton = Button(this).apply {
            text = "SETTINGS"
            textSize = 12f
            setOnClickListener {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            }
        }
        controls.addView(modeButton, buttonLp())
        controls.addView(monitorButton, buttonLp())
        controls.addView(settingsButton, buttonLp())
        root.addView(controls, matchWrap().apply { setMargins(0, dp(8), 0, 0) })

        root.addView(scenarioButtons(), matchWrap())

        setContentView(root)

        // Live data → gauges. StateFlow replays the current value on collect,
        // so the UI is immediately consistent after rotation/restart.
        scope.launch {
            LiveObd.state.collect { snap -> if (live) renderLive(snap) }
        }

        // Notification permission (API 33+); no-op when already granted
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }

        startForegroundService(Intent(this, ObdService::class.java))
        handler.postDelayed(demoTicker, 1000)
    }

    override fun onResume() {
        super.onResume()
        // Pick up threshold edits made in SettingsActivity.
        applyThresholds()
    }

    /** Mirror the saved alert thresholds onto the coolant gauge zones. */
    private fun applyThresholds() {
        if (!::tempGauge.isInitialized) return
        val cfg = settings.load()
        tempGauge.warningFrom = cfg.cautionC.toFloat()
        tempGauge.criticalFrom = cfg.criticalC.toFloat()
    }

    override fun onDestroy() {
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** M2 demo ticker: drives [DemoFeed] while in DEMO mode. */
    private val demoTicker = object : Runnable {
        override fun run() {
            if (!live) {
                val r = feed.step()
                tempGauge.value = r.tempC
                rpmGauge.value = r.rpm?.toFloat()
                speedGauge.value = r.speedKmh?.toFloat()
                batteryBar.value = r.volts
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun toggleMode() {
        live = !live
        modeButton.text = if (live) "MODE: LIVE" else "MODE: DEMO"
        if (!live) statusText.text = "DEMO MODE — scenario: ${feed.scenario.name}"
    }

    private fun toggleMonitoring() {
        monitoring = !monitoring
        monitorButton.text = if (monitoring) "STOP MONITORING" else "START MONITORING"
        val intent = Intent(this, ObdService::class.java)
        if (monitoring) {
            startForegroundService(intent)
        } else {
            stopService(intent)
            LiveObd.stop() // immediate reset; the service's onDestroy does this too
        }
    }

    private fun renderLive(snap: LiveObdSource.Snapshot) {
        tempGauge.value = snap.tempC?.toFloat()
        rpmGauge.value = snap.rpm?.toFloat()
        speedGauge.value = snap.speedKmh?.toFloat()
        batteryBar.value = snap.volts?.toFloat()
        statusText.text = when {
            !monitoring -> "Monitoring stopped"
            snap.state == LiveObdSource.ConnState.CONNECTED -> "LIVE — connected to scanner"
            snap.state == LiveObdSource.ConnState.CONNECTING -> "LIVE — connecting to scanner…"
            else -> "LIVE — scanner unreachable, retrying (${snap.error ?: "no response"})"
        }
    }

    private fun gauge(label: String, min: Float, max: Float, warning: Float? = null, critical: Float? = null) =
        GaugeView(this).apply {
            this.label = label
            minValue = min
            maxValue = max
            warningFrom = warning
            criticalFrom = critical
        }

    private fun gaugeRowLp() = LinearLayout.LayoutParams(0, dp(190), 1f).apply {
        setMargins(dp(4), dp(8), dp(4), 0)
    }

    private fun scenarioButtons(): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((text, scenario) in listOf(
            "NORMAL" to DemoFeed.Scenario.NORMAL,
            "WARNING" to DemoFeed.Scenario.WARNING,
            "CRITICAL" to DemoFeed.Scenario.CRITICAL,
        )) {
            val b = Button(this).apply {
                this.text = text
                textSize = 12f
                setOnClickListener {
                    feed.setScenario(scenario)
                    if (!live) statusText.text = "DEMO MODE — scenario: ${scenario.name}"
                }
            }
            row.addView(b, LinearLayout.LayoutParams(0, wrap(), 1f).apply {
                setMargins(dp(4), dp(8), dp(4), 0)
            })
        }
        return row
    }

    private fun buttonLp() = LinearLayout.LayoutParams(0, wrap(), 1f).apply {
        setMargins(dp(4), 0, dp(4), 0)
    }

    private fun matchWrap() = lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap())
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun wrap() = LinearLayout.LayoutParams.WRAP_CONTENT
    private fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h)
}