package com.redu.t30

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/**
 * M1 skeleton — the real gauge UI (Compose) arrives in M2.
 * See ANDROID_PLAN.md in the repo root for the full strategy.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val label = TextView(this).apply {
            text = "T30 Monitor — M1 skeleton\n" +
                   "PidParser + ScannerClient ready with unit tests\n" +
                   "(app/src/main/java/com/redu/t30/obd/)"
            textSize = 18f
            setPadding(32, 32, 32, 32)
        }
        setContentView(label)
    }
}