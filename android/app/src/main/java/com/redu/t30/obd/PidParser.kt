package com.redu.t30.obd

/**
 * Pure decoder for ELM327-style OBD2 responses. No Android dependencies —
 * fully unit-testable on the JVM.
 *
 * Response framing notes (matches main.py behavior):
 * - The Wi-Fi scanner (Steren @ 192.168.0.10:35000) echoes the command back,
 *   so raw frames may look like ">0105\r>41 05 7B\r>".
 * - Responses may contain spaces; we normalize to hex-only before matching.
 * - Mode-01 responses start with "41" followed by the PID hex (e.g. 4105).
 */
object PidParser {

    /** Keep only hex digits, uppercase. Used to strip prompts/spaces/echoes. */
    private fun hexOnly(raw: String): String =
        raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }

    /**
     * Coolant temperature, PID 0105.
     * Decoding: value = dataByte - 40 (°C).
     * Looks for the LAST "4105" followed by 2 hex digits (echo-safe).
     */
    fun parseTempC(raw: String): Int? {
        val h = hexOnly(raw)
        var idx = h.lastIndexOf("4105")
        while (idx >= 0) {
            if (idx + 6 <= h.length) {
                val byte = h.substring(idx + 4, idx + 6).toIntOrNull(16)
                if (byte != null) return byte - 40
            }
            idx = h.lastIndexOf("4105", idx - 1)
        }
        return null
    }

    /** Engine RPM, PID 010C. Decoding: (A*256 + B) / 4. */
    fun parseRpm(raw: String): Int? {
        val h = hexOnly(raw)
        var idx = h.lastIndexOf("410C")
        while (idx >= 0) {
            if (idx + 8 <= h.length) {
                val a = h.substring(idx + 4, idx + 6).toIntOrNull(16)
                val b = h.substring(idx + 6, idx + 8).toIntOrNull(16)
                if (a != null && b != null) return (a * 256 + b) / 4
            }
            idx = h.lastIndexOf("410C", idx - 1)
        }
        return null
    }

    /** Vehicle speed, PID 010D. Decoding: dataByte (km/h). */
    fun parseSpeedKmh(raw: String): Int? {
        val h = hexOnly(raw)
        var idx = h.lastIndexOf("410D")
        while (idx >= 0) {
            if (idx + 6 <= h.length) {
                val byte = h.substring(idx + 4, idx + 6).toIntOrNull(16)
                if (byte != null) return byte
            }
            idx = h.lastIndexOf("410D", idx - 1)
        }
        return null
    }

    /** Battery voltage via ATRV command; response looks like ">14.1V". */
    fun parseVoltage(raw: String): Double? {
        val match = Regex("""(\d+[.,]\d+)\s*V""", RegexOption.IGNORE_CASE).find(raw)
            ?: return null
        return match.groupValues[1].replace(',', '.').toDoubleOrNull()
    }
}