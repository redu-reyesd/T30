package com.redu.t30.alert

/**
 * User-tunable alert configuration (persisted in SharedPreferences,
 * edited from the M4 settings screen).
 */
data class AlertConfig(
    val scannerIp: String = DEFAULT_IP,
    val cautionC: Int = CAUTION_C,
    val criticalC: Int = CRITICAL_C,
    val alertsEnabled: Boolean = true,
    /** Audio stream for spoken alerts: ALARM (default) / MEDIA / NOTIFICATION / RING. */
    val alertStream: String = "ALARM",
) {
    companion object {
        const val DEFAULT_IP = "192.168.0.10"
        const val CAUTION_C = 105
        const val CRITICAL_C = 115
    }
}