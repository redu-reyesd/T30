package com.redu.t30.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PidParserTest {

    // --- Coolant temp (0105): dataByte - 40 ---

    @Test fun `parses clean temp response`() {
        // 0x7B = 123 -> 83 C
        assertEquals(83, PidParser.parseTempC("41 05 7B"))
    }

    @Test fun `parses temp with echo and prompt`() {
        // Scanner echoes the command first, then responds
        // 0xA3 = 163 -> 123 C
        assertEquals(123, PidParser.parseTempC(">0105\r>41 05 A3\r>"))
    }

    @Test fun `parses overheat temp`() {
        // 0xC3 = 195 -> 155 C
        assertEquals(155, PidParser.parseTempC("4105C3"))
    }

    @Test fun `temp returns null on NO DATA`() {
        assertNull(PidParser.parseTempC("NO DATA"))
        assertNull(PidParser.parseTempC(""))
        assertNull(PidParser.parseTempC("UNABLE TO CONNECT"))
    }

    // --- RPM (010C): (A*256+B)/4 ---

    @Test fun `parses idle rpm`() {
        // 0x0C8A = 3210 -> /4 = 802
        assertEquals(802, PidParser.parseRpm("41 0C 0C 8A"))
    }

    @Test fun `parses high rpm`() {
        // 0x2710 = 10000 -> /4 = 2500... use realistic: 0x1388 = 5000 -> 1250
        assertEquals(1250, PidParser.parseRpm(">410C1388"))
    }

    @Test fun `rpm returns null on garbage`() {
        assertNull(PidParser.parseRpm("NO DATA"))
        assertNull(PidParser.parseRpm("410C")) // truncated
    }

    // --- Speed (010D) ---

    @Test fun `parses speed`() {
        assertEquals(100, PidParser.parseSpeedKmh("41 0D 64")) // 0x64 = 100
        assertEquals(0, PidParser.parseSpeedKmh("410D00"))
    }

    // --- Voltage (ATRV) ---

    @Test fun `parses voltage`() {
        assertEquals(14.1, PidParser.parseVoltage(">14.1V")!!, 0.001)
        assertEquals(12.6, PidParser.parseVoltage("ATRV\r\n12.6V")!!, 0.001)
        assertEquals(13.8, PidParser.parseVoltage("13,8V")!!, 0.001) // comma decimal
    }

    @Test fun `voltage returns null on garbage`() {
        assertNull(PidParser.parseVoltage("NO DATA"))
        assertNull(PidParser.parseVoltage(""))
    }
}