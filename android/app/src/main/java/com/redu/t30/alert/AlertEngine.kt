package com.redu.t30.alert

/**
 * M4: two-tier voice alert engine with hysteresis.
 *
 * Zones (defaults: caution 105 °C, critical 115 °C — user spec):
 *  - CAUTION:  speak on entry, repeat every 2 min while in zone
 *  - CRITICAL: speak on entry, repeat every 15 s while in zone
 *  - Entering a higher zone escalates immediately (no cadence wait).
 *  - A zone stays active until the temp drops HYST_C below its trigger,
 *    so readings oscillating around a threshold neither flap nor spam.
 *  - Every message includes the current temperature (user requirement).
 *
 * Pure JVM — the speaker and the clock are injected, so all timing logic
 * is unit-testable without Android (see AlertEngineTest).
 */
class AlertEngine(private val speaker: Speaker) {

    enum class Zone { NONE, CAUTION, CRITICAL }

    data class SpokenAlert(val zone: Zone, val tempC: Int, val text: String)

    private var zone: Zone = Zone.NONE
    private var lastSpokenMs: Long = 0L

    /**
     * Evaluate one reading. [nowMs] is injected for deterministic tests.
     * @return the alert spoken on this call, if any.
     */
    fun update(tempC: Int?, config: AlertConfig, nowMs: Long): SpokenAlert? {
        if (!config.alertsEnabled || tempC == null) {
            reset()
            return null
        }
        val newZone = zoneFor(tempC, config)
        return when {
            newZone != zone -> {
                zone = newZone
                if (newZone != Zone.NONE) {
                    lastSpokenMs = nowMs
                    emit(newZone, tempC)
                } else {
                    lastSpokenMs = 0L
                    null
                }
            }
            newZone != Zone.NONE && nowMs - lastSpokenMs >= cadenceMs(newZone) -> {
                lastSpokenMs = nowMs
                emit(newZone, tempC)
            }
            else -> null
        }
    }

    /** Clear all alert state (used when data goes away or alerts are disabled). */
    fun reset() {
        zone = Zone.NONE
        lastSpokenMs = 0L
    }

    private fun zoneFor(tempC: Int, config: AlertConfig): Zone = when {
        // CRITICAL holds until the temp drops below its own release threshold
        zone == Zone.CRITICAL && tempC >= config.criticalC - HYST_C -> Zone.CRITICAL
        tempC >= config.criticalC -> Zone.CRITICAL
        zone == Zone.CAUTION && tempC >= config.cautionC - HYST_C -> Zone.CAUTION
        tempC >= config.cautionC -> Zone.CAUTION
        else -> Zone.NONE
    }

    private fun emit(zone: Zone, tempC: Int): SpokenAlert {
        val text = when (zone) {
            Zone.CRITICAL ->
                "Warning: coolant temperature is critical. Current temperature $tempC degrees Celsius"
            Zone.CAUTION ->
                "Warning: coolant temperature is high. Current temperature $tempC degrees Celsius"
            Zone.NONE -> ""
        }
        speaker.speak(text)
        return SpokenAlert(zone, tempC, text)
    }

    companion object {
        /** Hysteresis band (°C): a zone stays active until temp drops this far below its trigger. */
        const val HYST_C = 2

        private const val CAUTION_REPEAT_MS = 120_000L // every 2 min (user spec)
        private const val CRITICAL_REPEAT_MS = 15_000L // every 15 s (user spec)

        fun cadenceMs(zone: Zone): Long = when (zone) {
            Zone.CRITICAL -> CRITICAL_REPEAT_MS
            Zone.CAUTION -> CAUTION_REPEAT_MS
            Zone.NONE -> Long.MAX_VALUE
        }
    }
}