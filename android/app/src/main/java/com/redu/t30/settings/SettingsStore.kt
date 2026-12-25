package com.redu.t30.settings

import android.content.Context
import com.redu.t30.alert.AlertConfig

/** SharedPreferences-backed persistence for [AlertConfig]. */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): AlertConfig = AlertConfig(
        scannerIp = prefs.getString(KEY_IP, AlertConfig.DEFAULT_IP)!!,
        cautionC = prefs.getInt(KEY_CAUTION, AlertConfig.CAUTION_C),
        criticalC = prefs.getInt(KEY_CRITICAL, AlertConfig.CRITICAL_C),
        alertsEnabled = prefs.getBoolean(KEY_ENABLED, true),
        alertStream = prefs.getString(KEY_STREAM, "ALARM")!!,
    )

    fun save(config: AlertConfig) {
        prefs.edit()
            .putString(KEY_IP, config.scannerIp)
            .putInt(KEY_CAUTION, config.cautionC)
            .putInt(KEY_CRITICAL, config.criticalC)
            .putBoolean(KEY_ENABLED, config.alertsEnabled)
            .putString(KEY_STREAM, config.alertStream)
            .apply()
    }

    companion object {
        private const val PREFS = "t30_settings"
        private const val KEY_IP = "scanner_ip"
        private const val KEY_CAUTION = "caution_c"
        private const val KEY_CRITICAL = "critical_c"
        private const val KEY_ENABLED = "alerts_enabled"
        private const val KEY_STREAM = "alert_stream"
    }
}