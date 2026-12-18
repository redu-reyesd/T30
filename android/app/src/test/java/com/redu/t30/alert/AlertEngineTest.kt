package com.redu.t30.alert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEngineTest {

    private class RecordingSpeaker : Speaker {
        val texts = mutableListOf<String>()
        override fun speak(text: String) { texts += text }
    }

    private val speaker = RecordingSpeaker()
    private val engine = AlertEngine(speaker)
    private val cfg = AlertConfig() // defaults: caution 105, critical 115

    @Test
    fun cautionAlertSpeaksImmediatelyWithTemperature() {
        val a = engine.update(106, cfg, nowMs = 0)
        assertEquals(AlertEngine.Zone.CAUTION, a?.zone)
        assertEquals(106, a?.tempC)
        assertTrue(a!!.text.contains("106"))
        assertTrue(a.text.contains("high"))
        assertEquals(1, speaker.texts.size)
    }

    @Test
    fun noAlertBelowCautionThreshold() {
        assertNull(engine.update(104, cfg, nowMs = 0))
        assertTrue(speaker.texts.isEmpty())
    }

    @Test
    fun cautionRepeatsOnTwoMinuteCadence() {
        assertEquals(AlertEngine.Zone.CAUTION, engine.update(106, cfg, 0)?.zone)      // speak
        assertNull(engine.update(106, cfg, 60_000))                                    // too early
        assertEquals(AlertEngine.Zone.CAUTION, engine.update(106, cfg, 120_000)?.zone) // repeat
        assertNull(engine.update(106, cfg, 150_000))                                   // too early
        assertEquals(AlertEngine.Zone.CAUTION, engine.update(106, cfg, 240_000)?.zone) // repeat
        assertEquals(3, speaker.texts.size)
    }

    @Test
    fun criticalRepeatsEveryFifteenSeconds() {
        assertEquals(AlertEngine.Zone.CRITICAL, engine.update(116, cfg, 0)?.zone)
        assertNull(engine.update(116, cfg, 10_000))
        assertEquals(AlertEngine.Zone.CRITICAL, engine.update(116, cfg, 15_000)?.zone)
        assertNull(engine.update(116, cfg, 20_000))
        assertEquals(2, speaker.texts.size)
    }

    @Test
    fun criticalEscalatesFromCautionImmediately() {
        engine.update(106, cfg, 0)          // caution
        val a = engine.update(116, cfg, 1_000) // escalate — no cadence wait
        assertEquals(AlertEngine.Zone.CRITICAL, a?.zone)
        assertTrue(a!!.text.contains("critical"))
    }

    @Test
    fun hysteresisPreventsFlappingAtThreshold() {
        engine.update(105, cfg, 0)              // activate at 105
        assertNull(engine.update(104, cfg, 1_000)) // dip inside band — stays active, silent
        assertNull(engine.update(105, cfg, 2_000)) // back up — still active, no re-speak
        assertEquals(1, speaker.texts.size)
    }

    @Test
    fun releaseBelowHysteresisBandStopsAlerts() {
        engine.update(105, cfg, 0)                   // activate
        assertNull(engine.update(102, cfg, 1_000))   // below 105-2=103 -> released
        assertEquals(AlertEngine.Zone.CAUTION, engine.update(105, cfg, 2_000)?.zone) // re-armed
        assertEquals(2, speaker.texts.size)
    }

    @Test
    fun criticalReleaseDemotesToCautionWithOneAlert() {
        engine.update(116, cfg, 0)              // critical
        val a = engine.update(112, cfg, 1_000)  // below critical release (113) -> caution
        assertEquals(AlertEngine.Zone.CAUTION, a?.zone)
        assertNull(engine.update(112, cfg, 2_000)) // stable in caution
        assertEquals(2, speaker.texts.size)
    }

    @Test
    fun nullTempSilencesAndRearms() {
        engine.update(106, cfg, 0)
        assertNull(engine.update(null, cfg, 1_000))
        assertEquals(AlertEngine.Zone.CAUTION, engine.update(106, cfg, 2_000)?.zone)
        assertEquals(2, speaker.texts.size)
    }

    @Test
    fun disabledConfigIsSilent() {
        val disabled = cfg.copy(alertsEnabled = false)
        assertNull(engine.update(120, disabled, 0))
        assertTrue(speaker.texts.isEmpty())
    }
}