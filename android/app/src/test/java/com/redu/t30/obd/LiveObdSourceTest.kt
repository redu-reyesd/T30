package com.redu.t30.obd

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class LiveObdSourceTest {

    /** Deterministic fake with canned ELM327 responses (values match ScannerClientTest). */
    private class FakeTransport(
        var failConnect: Boolean = false,
        var failSends: Boolean = false,
    ) : ObdTransport {
        override fun connect() {
            if (failConnect) throw IOException("connect failed")
        }

        override fun initProtocol() {}

        override fun sendCommand(command: String, waitMs: Long): String {
            if (failSends) throw IOException("read timeout")
            return when (command) {
                "0105" -> "41 05 7B"    // 83 °C
                "010C" -> "41 0C 0C 8A" // 802 rpm
                "010D" -> "41 0D 64"    // 100 km/h
                else -> "14.1V"
            }
        }

        override fun close() {}
    }

    @Test
    fun backoffGrowsExponentiallyAndIsCapped() {
        assertEquals(1000L, LiveObdSource.backoffMsFor(1))
        assertEquals(2000L, LiveObdSource.backoffMsFor(2))
        assertEquals(4000L, LiveObdSource.backoffMsFor(3))
        assertEquals(30_000L, LiveObdSource.backoffMsFor(10))
        assertEquals(30_000L, LiveObdSource.backoffMsFor(99))
    }

    @Test
    fun scannerHostIsResolvedAtConnectTime() = runBlocking {
        // Regression guard: a non-null default factory lambda would capture
        // the constructor parameter and freeze the host at construction.
        // Poll the host list directly — StateFlow would conflate the repeat
        // "same error" emissions between retries.
        val hosts = mutableListOf<String>()
        var source: LiveObdSource? = null
        source = LiveObdSource(
            scannerHost = "10.0.0.1",
            transportFactory = {
                synchronized(hosts) { hosts += source?.scannerHost.orEmpty() }
                object : ObdTransport {
                    override fun connect(): Unit = throw IOException("stop after creation")
                    override fun initProtocol() {}
                    override fun sendCommand(command: String, waitMs: Long) = ""
                    override fun close() {}
                }
            },
        )
        source.start()
        withTimeout(5_000) { while (synchronized(hosts) { hosts.size } < 1) delay(50) }
        source!!.scannerHost = "10.0.0.2"
        withTimeout(10_000) { while (synchronized(hosts) { hosts.size } < 2) delay(50) }
        assertEquals(listOf("10.0.0.1", "10.0.0.2"), synchronized(hosts) { hosts.toList() })
        source.stop()
    }

    @Test
    fun pollLoopPublishesParsedReadings() = runBlocking {
        val source = LiveObdSource(transportFactory = { FakeTransport() })
        source.start()
        val snap = withTimeout(5_000) {
            source.state.first { it.state == LiveObdSource.ConnState.CONNECTED && it.tempC != null }
        }
        assertEquals(83, snap.tempC)
        assertEquals(802, snap.rpm)
        assertEquals(100, snap.speedKmh)
        assertEquals(14.1, snap.volts!!, 0.001)
        source.stop()
    }

    @Test
    fun connectFailureLandsInDisconnectedWithError() = runBlocking {
        val source = LiveObdSource(transportFactory = { FakeTransport(failConnect = true) })
        source.start()
        val snap = withTimeout(5_000) {
            source.state.first { it.state == LiveObdSource.ConnState.DISCONNECTED && it.error != null }
        }
        assertNotNull(snap.error)
        source.stop()
        assertNull(source.state.value.tempC) // stop() resets the snapshot
    }

    @Test
    fun sendFailureDropsConnectedFeedToDisconnected() = runBlocking {
        val transport = FakeTransport()
        val source = LiveObdSource(transportFactory = { transport })
        source.start()
        withTimeout(5_000) { source.state.first { it.tempC != null } }
        // Break the link after the first good cycle; the next poll must fail over.
        transport.failSends = true
        val snap = withTimeout(5_000) {
            source.state.first { it.state == LiveObdSource.ConnState.DISCONNECTED }
        }
        assertNotNull(snap.error)
        source.stop()
    }
}