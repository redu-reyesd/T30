package com.redu.t30.obd

/**
 * Transport abstraction for the OBD link.
 *
 * [ScannerClient] implements this against a real Steren adapter; unit tests
 * inject a fake (see LiveObdSourceTest). Keeping [LiveObdSource] independent
 * of socket code makes the polling/reconnect/backoff logic JVM-testable.
 */
interface ObdTransport {
    /** Open the TCP connection (throws on failure). */
    fun connect()

    /** Run the ELM327 init sequence (ATZ/ATE0/ATL0/ATSP3). */
    fun initProtocol()

    /** Send one command and return the raw response text ("" on timeout). */
    fun sendCommand(command: String, waitMs: Long = 250): String

    /** Release the underlying connection. Safe to call repeatedly. */
    fun close()
}