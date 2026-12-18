package com.redu.t30.obd

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * TCP client for the Wi-Fi ELM327-style scanner (Steren @ 192.168.0.10:35000).
 *
 * Mirrors main.py: send command + "\r", wait briefly, read whatever arrived.
 * Blocking by design for M1 (kept tiny and testable); M3 wraps this in
 * coroutines + auto-reconnect for the foreground service.
 */
class ScannerClient(
    private val host: String = "192.168.0.10",
    private val port: Int = 35000,
    private val connectTimeoutMs: Int = 3000,
    private val readTimeoutMs: Int = 2000,
) {
    private var socket: Socket? = null

    val isConnected: Boolean get() = socket?.isConnected == true && socket?.isClosed == false

    fun connect() {
        close()
        // NOTE: resolve the address OUTSIDE the apply block — inside it, a bare
        // `port` would resolve to Socket.getPort() (synthetic property of the
        // apply receiver), shadowing this class's `port` and yielding port 0.
        val address = InetSocketAddress(host, port)
        socket = Socket().apply {
            connect(address, connectTimeoutMs)
            soTimeout = readTimeoutMs
        }
    }

    /**
     * Send a command and return the raw response text ("" on timeout).
     * @param waitMs how long to wait before reading (scanner needs a moment).
     */
    @Throws(java.io.IOException::class)
    fun sendCommand(cmd: String, waitMs: Long = 250): String {
        val s = socket ?: throw java.io.IOException("not connected")
        val out: OutputStream = s.getOutputStream()
        out.write((cmd + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        Thread.sleep(waitMs)
        return try {
            val buf = ByteArray(1024)
            val n = s.getInputStream().read(buf)
            if (n <= 0) "" else String(buf, 0, n, Charsets.US_ASCII)
        } catch (e: java.net.SocketTimeoutException) {
            ""
        }
    }

    /** ISO 9141-2 init sequence used by main.py. */
    fun initProtocol() {
        sendCommand("ATZ", waitMs = 1000)
        sendCommand("ATE0")
        sendCommand("ATL0")
        sendCommand("ATSP3")
    }

    fun close() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }
}