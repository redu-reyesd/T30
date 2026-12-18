package com.redu.t30.obd

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * M3: live OBD polling engine.
 *
 * Connects to the scanner, polls the PIDs roughly every second and publishes
 * the latest readings as a [StateFlow]. On any failure it reconnects with
 * exponential backoff (1s, 2s, 4s, … capped at 30s), so a dropped Wi-Fi link
 * or a sleepy scanner recovers on its own.
 *
 * [scannerHost] is read on every (re)connect, so a settings change applies
 * after [restart]. NOTE: [transportFactory] must stay nullable-with-default-
 * null — a non-null default lambda would capture the constructor parameter
 * instead of the live property, silently freezing the host. JVM-only
 * (coroutines, no Android); inject a fake transport to unit-test the loop.
 */
class LiveObdSource(
    var scannerHost: String = DEFAULT_SCANNER_HOST,
    private val transportFactory: (() -> ObdTransport)? = null,
) {

    enum class ConnState { DISCONNECTED, CONNECTING, CONNECTED }

    data class Snapshot(
        val state: ConnState = ConnState.DISCONNECTED,
        val tempC: Int? = null,
        val rpm: Int? = null,
        val speedKmh: Int? = null,
        val volts: Double? = null,
        val lastUpdateMs: Long = 0L,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Resolves at call time so [scannerHost] changes apply on reconnect. */
    private fun newTransport(): ObdTransport =
        transportFactory?.invoke() ?: ScannerClient(host = scannerHost)

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { runLoop() }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = Snapshot()
    }

    /** Reconnect from scratch — used after settings (e.g. new scanner IP). */
    fun restart() {
        stop()
        start()
    }

    private suspend fun runLoop() {
        var attempt = 0
        while (currentCoroutineContext().isActive) {
            val transport = newTransport()
            try {
                _state.update { it.copy(state = ConnState.CONNECTING, error = null) }
                transport.connect()
                transport.initProtocol()
                attempt = 0
                _state.update { it.copy(state = ConnState.CONNECTED) }
                while (currentCoroutineContext().isActive) {
                    val temp = PidParser.parseTempC(transport.sendCommand("0105"))
                    val rpm = PidParser.parseRpm(transport.sendCommand("010C"))
                    val speed = PidParser.parseSpeedKmh(transport.sendCommand("010D"))
                    val volts = PidParser.parseVoltage(transport.sendCommand("ATRV"))
                    _state.update { prev ->
                        prev.copy(
                            state = ConnState.CONNECTED,
                            // Keep the last known value when a single command
                            // fails to parse — one bad frame shouldn't blank
                            // the gauges.
                            tempC = temp ?: prev.tempC,
                            rpm = rpm ?: prev.rpm,
                            speedKmh = speed ?: prev.speedKmh,
                            volts = volts ?: prev.volts,
                            lastUpdateMs = System.currentTimeMillis(),
                        )
                    }
                    delay(POLL_DELAY_MS)
                }
            } catch (e: CancellationException) {
                runCatching { transport.close() }
                throw e
            } catch (e: Exception) {
                runCatching { transport.close() }
                _state.update {
                    it.copy(state = ConnState.DISCONNECTED, error = e.message ?: e.toString())
                }
                delay(backoffMsFor(++attempt))
            }
        }
    }

    companion object {
        const val DEFAULT_SCANNER_HOST = "192.168.0.10"
        private const val POLL_DELAY_MS = 300L
        private const val MAX_BACKOFF_MS = 30_000L

        /** Exponential backoff: 1s, 2s, 4s, … capped at 30s. */
        fun backoffMsFor(attempt: Int): Long {
            val exp = (attempt - 1).coerceIn(0, 30)
            return (1000L shl exp).coerceAtMost(MAX_BACKOFF_MS)
        }
    }
}

/**
 * App-wide singleton: [com.redu.t30.service.ObdService] owns start/stop,
 * the Activity observes [state] for the gauges.
 */
object LiveObd {
    private val source = LiveObdSource()

    val state: StateFlow<LiveObdSource.Snapshot> = source.state

    fun start() = source.start()
    fun stop() = source.stop()
    fun restart() = source.restart()

    /** Applies a settings change (scanner IP) to the next reconnect. */
    fun setScannerHost(host: String) {
        source.scannerHost = host
    }
}