package com.redu.t30

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.redu.t30.ui.BatteryBarView
import com.redu.t30.ui.DemoFeed
import com.redu.t30.ui.GaugeView

/**
 * M2 — gauge UI (Canvas dials) driven by [DemoFeed].
 * M3 replaces the feed with live scanner polling in a foreground service.
 * See ANDROID_PLAN.md in the repo root for the full strategy.
 */
class MainActivity : Activity() {

    private val feed = DemoFeed()
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var tempGauge: GaugeView
    private lateinit var rpmGauge: GaugeView
    private lateinit var speedGauge: GaugeView
    private lateinit var batteryBar: BatteryBarView
    private lateinit var statusText: TextView

    private val ticker = object : Runnable {
        override fun run() {
            val r = feed.step()
            tempGauge.value = r.tempC
            rpmGauge.value = r.rpm?.toFloat()
            speedGauge.value = r.speedKmh?.toFloat()
            batteryBar.value = r.volts
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0E1115")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0E1115"))
            setPadding(dp(16), dp(24), dp(16), dp(16))
        }

        root.addView(TextView(this).apply {
            text = "T30 MONITOR"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()))

        statusText = TextView(this).apply {
            text = "DEMO MODE — fake data (live scanner in M3)"
            setTextColor(Color.parseColor("#9AA0A6"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        root.addView(statusText, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()).apply {
            setMargins(0, dp(4), 0, dp(12))
        })

        // Coolant temp — the gauge this app exists for
        tempGauge = gauge("COOLANT °C", 0f, 150f, warning = 105f, critical = 115f)
        root.addView(tempGauge, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(300)))

        // RPM + speed side by side
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rpmGauge = gauge("RPM", 0f, 8000f, critical = 6500f)
        speedGauge = gauge("SPEED km/h", 0f, 180f)
        row.addView(rpmGauge, gaugeRowLp())
        row.addView(speedGauge, gaugeRowLp())
        root.addView(row, lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()))

        batteryBar = BatteryBarView(this)
        root.addView(batteryBar, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)).apply {
            setMargins(0, dp(12), 0, dp(12))
        })

        root.addView(scenarioButtons(), lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap()))

        setContentView(root)
        handler.postDelayed(ticker, 300)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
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
                    statusText.text = "DEMO MODE — scenario: ${scenario.name}"
                }
            }
            row.addView(b, LinearLayout.LayoutParams(0, wrap(), 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            })
        }
        return row
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun wrap() = LinearLayout.LayoutParams.WRAP_CONTENT
    private fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h)
}