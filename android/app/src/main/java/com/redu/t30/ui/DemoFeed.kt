package com.redu.t30.ui

import kotlin.random.Random

/**
 * M2 fake data source — stands in for the Steren scanner until M3
 * replaces it with live polling (ANDROID_PLAN.md §6, milestone 2).
 */
class DemoFeed {

    enum class Scenario { NORMAL, WARNING, CRITICAL }

    data class Reading(
        val tempC: Float?,
        val rpm: Int?,
        val speedKmh: Int?,
        val volts: Float?,
    )

    var scenario: Scenario = Scenario.NORMAL
        private set

    private var temp = 87f
    private var rpm = 2200f
    private var speed = 65f
    private var volts = 14.2f

    fun setScenario(s: Scenario) {
        scenario = s
    }

    /** Advance the simulation one tick (call ~1/s from the UI). */
    fun step(): Reading {
        val t = when (scenario) {
            Scenario.NORMAL -> Targets(87f, 2200f, 65f, 14.2f)
            Scenario.WARNING -> Targets(109f, 2400f, 45f, 13.8f)
            Scenario.CRITICAL -> Targets(118f, 3100f, 18f, 12.6f)
        }
        temp = drift(temp, t.temp, 0.8f)
        rpm = drift(rpm, t.rpm, 120f)
        speed = drift(speed, t.speed, 2f)
        volts = drift(volts, t.volts, 0.05f)
        return Reading(
            tempC = temp,
            rpm = rpm.toInt(),
            speedKmh = speed.toInt(),
            volts = volts,
        )
    }

    private data class Targets(val temp: Float, val rpm: Float, val speed: Float, val volts: Float)

    private fun drift(current: Float, target: Float, jitter: Float): Float =
        current + (target - current) * 0.35f + Random.nextFloat() * 2f * jitter - jitter
}