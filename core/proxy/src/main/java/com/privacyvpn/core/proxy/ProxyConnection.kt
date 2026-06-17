package com.privacyvpn.core.proxy

import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class ProxyConnection(
    private val connectionId: Int
) : AutoCloseable {

    private var socket: Socket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private val isActive = AtomicBoolean(false)
    private val isClosed = AtomicBoolean(false)

    fun connect(host: InetAddress?, port: Int, timeoutMs: Int = 15000) {
        if (host == null) throw IllegalArgumentException("Host cannot be null")

        val sock = Socket()
        sock.connect(InetSocketAddress(host, port), timeoutMs)
        sock.soTimeout = timeoutMs
        sock.keepAlive = true
        socket = sock
        inputStream = sock.getInputStream()
        outputStream = sock.getOutputStream()
        isActive.set(true)
    }

    fun send(data: ByteArray) {
        val out = outputStream ?: throw IllegalStateException("Connection not established")
        out.write(data)
        out.flush()
    }

    fun receive(buffer: ByteArray): Int {
        val `in` = inputStream ?: throw IllegalStateException("Connection not established")
        return `in`.read(buffer)
    }

    fun isActive(): Boolean = isActive.get() && !isClosed.get()

    fun reset() {
        close()
    }

    override fun close() {
        if (isClosed.getAndSet(true)) return
        isActive.set(false)
        try {
            inputStream?.close()
        } catch (_: Exception) {
        }
        try {
            outputStream?.close()
        } catch (_: Exception) {
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
    }
}
