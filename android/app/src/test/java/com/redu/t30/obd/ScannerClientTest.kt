package com.redu.t30.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

/**
 * Tests ScannerClient against a fake in-process scanner (a ServerSocket that
 * mimics the Steren Wi-Fi adapter's framing).
 */
class ScannerClientTest {

    /** Fake ELM327 WiFi adapter: replies to known commands. */
    private class FakeScanner(port: Int) : Thread() {
        @Volatile var stop = false
        val server = ServerSocket(port)

        override fun run() {
            while (!stop) {
                try {
                    val client = server.accept()
                    val input = client.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val out = client.getOutputStream()
                    while (!stop) {
                        val line = input.readLine() ?: break
                        val reply = when {
                            line.startsWith("ATZ") -> "ELM327 v1.5\r\n"
                            line.startsWith("0105") -> "41 05 7B\r\n"    // 83 C
                            line.startsWith("010C") -> "41 0C 0C 8A\r\n" // 802 rpm
                            line.startsWith("010D") -> "41 0D 64\r\n"    // 100 km/h
                            line.startsWith("ATRV") -> "14.1V\r\n"
                            else -> "?\r\n"
                        }
                        out.write(reply.toByteArray(Charsets.US_ASCII))
                        out.flush()
                    }
                    client.close()
                } catch (_: Exception) { break }
            }
        }
    }

    /** Full request/response session against a fake scanner on [port]. */
    private fun runSession(port: Int) {
        val client = ScannerClient("127.0.0.1", port)
        client.connect()
        assertTrue(client.isConnected)
        client.initProtocol() // should not throw
        assertEquals(83, PidParser.parseTempC(client.sendCommand("0105")))
        assertEquals(802, PidParser.parseRpm(client.sendCommand("010C")))
        assertEquals(100, PidParser.parseSpeedKmh(client.sendCommand("010D")))
        assertEquals(14.1, PidParser.parseVoltage(client.sendCommand("ATRV"))!!, 0.001)
        client.close()
    }

    @Test fun `full session against fake scanner on fixed port`() {
        val port = 28532
        val fake = FakeScanner(port)
        fake.isDaemon = true
        fake.start()
        try {
            runSession(port)
        } finally {
            fake.stop = true
            fake.server.close()
        }
    }

    @Test fun `full session against fake scanner on ephemeral port`() {
        val fake = FakeScanner(0)
        fake.isDaemon = true
        fake.start()
        try {
            runSession(fake.server.localPort)
        } finally {
            fake.stop = true
            fake.server.close()
        }
    }

    @Test fun `connect to dead port throws`() {
        val client = ScannerClient("127.0.0.1", 1, connectTimeoutMs = 500)
        var threw = false
        try { client.connect() } catch (e: Exception) { threw = true }
        assertTrue(threw)
    }
}