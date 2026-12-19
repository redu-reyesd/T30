package com.redu.t30.obd

import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * TCP client for the Wi-Fi ELM327-style scanner (Steren @ 192.168.0.10:35000).
 *
 * Mirrors main.py: send command + "\r", wait briefly, read whatever arrived.
 * Blocking by design — [LiveObdSource] runs it on Dispatchers.IO and owns the
 * reconnect/backoff logic, which keeps this class tiny and JVM-testable.
 */
class ScannerClient(
    private val host: String = "192.168.0.10",
    private val port: Int = 35000,
    private val connectTimeoutMs: Int = 3000,
    private val readTimeoutMs: Int = 2000,
) : ObdTransport {
    private var socket: Socket? = null

    val isConnected: Boolean get() = socket?.isConnected == true && socket?.isClosed == false

    override fun connect() {
        close()
        // NOTE: resolve the address OUTSIDE the apply block — inside it, a bare
        // `port` would resolve to Socket.getPort() (synthetic property of the
        // apply receiver), shadowing this class's `port` and yielding port 0.
        val address = InetSocketAddress(host, port)
        val s = Socket()
        // Pin to the Wi-Fi network before connecting when a binder is installed
        // (see SocketBinding) — otherwise Android may route via mobile data.
        SocketBinding.preConnect?.invoke(s)
        socket = s.apply {
            connect(address, connectTimeoutMs)
            soTimeout = readTimeoutMs
        }
    }

    /**
     * Send a command and return the raw response text ("" on timeout).
     * @param waitMs how long to wait before reading (scanner needs a moment).
     */
    @Throws(java.io.IOException::class)
    override fun sendCommand(command: String, waitMs: Long): String {
        val s = socket ?: throw java.io.IOException("not connected")
        val out: OutputStream = s.getOutputStream()
        out.write((command + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        Thread.sleep(waitMs)
        return try {
            val buf = ByteArray(1024)
            val n = s.getInputStream().read(buf)
            if (n <= 0) "" else String(buf, 0, n, Charsets.US_ASCII)
        } catch (e: SocketTimeoutException) {
            ""
        }
    }

    /** ISO 9141-2 init sequence used by main.py. */
    override fun initProtocol() {
        sendCommand("ATZ", waitMs = 1000)
        sendCommand("ATE0")
        sendCommand("ATL0")
        sendCommand("ATSP3")
    }

    override fun close() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }
}