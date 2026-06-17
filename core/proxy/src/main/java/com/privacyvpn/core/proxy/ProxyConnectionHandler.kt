package com.privacyvpn.core.proxy

import com.privacyvpn.core.proxy.tls.TlsTerminator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket

class ProxyConnectionHandler(
    private val connectionId: Int,
    private val clientSocket: Socket,
    private val tlsTerminator: TlsTerminator,
    private val failOpenEngine: FailOpenResiliencyEngine,
    private val onComplete: () -> Unit
) : AutoCloseable {

    private val isClosed = AtomicBoolean(false)
    private var serverSocket: Socket? = null
    private var sslSocket: SSLSocket? = null

    suspend fun handle() {
        try {
            withContext(Dispatchers.IO) {
                clientSocket.soTimeout = DEFAULT_TIMEOUT_MS

                val (host, port) = readConnectRequest() ?: run {
                    fallthroughToRaw()
                    return@withContext
                }

                val useTls = port == 443 || isHttpsRequest(host)

                if (useTls) {
                    handleTlsConnection(host, port)
                } else {
                    forwardPlaintext(host, port)
                }
            }
        } catch (e: Exception) {
            if (!isClosed.get()) {
                failOpenEngine.onHandshakeFailed(connectionId)
                fallthroughToRaw()
            }
        } finally {
            close()
            onComplete()
        }
    }

    private fun readConnectRequest(): Pair<String, Int>? {
        return try {
            val input = clientSocket.getInputStream()
            val header = readUntilCrLfCrLf(input) ?: return null

            val requestLine = header.lines().firstOrNull() ?: return null
            val parts = requestLine.split(" ")

            when {
                parts[0].equals("CONNECT", ignoreCase = true) -> {
                    val (host, port) = parseHostPort(parts.getOrElse(1) { "" })
                    sendHttpOk(clientSocket.getOutputStream())
                    host to port
                }
                else -> {
                    val urlStr = parts.getOrElse(1) { "" }
                    try {
                        val url = URL(urlStr)
                        val host = url.host
                        val port = if (url.port > 0) url.port else 80
                        forwardHttpRequest(header, host, port)
                        null
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun handleTlsConnection(host: String, port: Int) {
        try {
            sslSocket = tlsTerminator.terminateClient(clientSocket, host)
            val appBuffer = ByteArray(65535)
            val sslInput = sslSocket!!.inputStream

            val bytesRead = sslInput.read(appBuffer)
            if (bytesRead > 0) {
                val decrypted = appBuffer.copyOf(bytesRead)
                processDecryptedPayload(decrypted, host)
            }
        } catch (e: Exception) {
            failOpenEngine.onHandshakeFailed(connectionId)
            fallthroughToRaw()
        }
    }

    private fun processDecryptedPayload(payload: ByteArray, host: String) {
        try {
            val httpHeadersEnd = findHttpHeadersEnd(payload)
            val body = if (httpHeadersEnd > 0) {
                payload.copyOfRange(httpHeadersEnd, payload.size)
            } else {
                payload
            }

            val transformer = com.privacyvpn.core.privacy.PrivacyTransformerEngine()
            val transformedBody = transformer.transform(body, host)

            val responsePayload = if (transformedBody != null && transformedBody.size != body.size) {
                val headerPart = payload.copyOfRange(0, httpHeadersEnd)
                headerPart + transformedBody
            } else {
                payload
            }

            forwardToDestination(responsePayload, host, 443)
        } catch (e: Exception) {
            failOpenEngine.onTransformationFailed(connectionId)
            fallthroughToRaw()
        }
    }

    private fun forwardToDestination(data: ByteArray, host: String, port: Int) {
        try {
            val destSocket = Socket()
            destSocket.connect(InetSocketAddress(host, port), DEFAULT_TIMEOUT_MS)
            destSocket.soTimeout = DEFAULT_TIMEOUT_MS
            serverSocket = destSocket

            val destOutput = destSocket.getOutputStream()
            destOutput.write(data)
            destOutput.flush()

            // relay response back
            val destInput = destSocket.getInputStream()
            val responseBuffer = ByteArray(65535)
            val responseBytes = destInput.read(responseBuffer)
            if (responseBytes > 0) {
                val clientOutput = clientSocket.getOutputStream()
                clientOutput.write(responseBuffer, 0, responseBytes)
                clientOutput.flush()
            }
        } catch (_: Exception) {
            fallthroughToRaw()
        }
    }

    private fun forwardPlaintext(host: String, port: Int) {
        try {
            val destSocket = Socket()
            destSocket.connect(InetSocketAddress(host, port), DEFAULT_TIMEOUT_MS)
            serverSocket = destSocket

            bidirectionalRelay(
                clientSocket.getInputStream(),
                destSocket.getOutputStream(),
                destSocket.getInputStream(),
                clientSocket.getOutputStream()
            )
        } catch (_: Exception) {
            fallthroughToRaw()
        }
    }

    private fun fallthroughToRaw() {
        try {
            val host = clientSocket.inetAddress.hostAddress ?: return
            val port = clientSocket.port

            val rawSocket = Socket()
            rawSocket.connect(InetSocketAddress(host, port), DEFAULT_TIMEOUT_MS)
            serverSocket = rawSocket

            bidirectionalRelay(
                clientSocket.getInputStream(),
                rawSocket.getOutputStream(),
                rawSocket.getInputStream(),
                clientSocket.getOutputStream()
            )
        } catch (_: Exception) {
            // give up on this connection
        }
    }

    private fun bidirectionalRelay(
        clientIn: InputStream,
        serverOut: OutputStream,
        serverIn: InputStream,
        clientOut: OutputStream
    ) {
        val clientThread = Thread {
            try {
                val buffer = ByteArray(65535)
                while (!isClosed.get()) {
                    val read = clientIn.read(buffer)
                    if (read < 0) break
                    serverOut.write(buffer, 0, read)
                    serverOut.flush()
                }
            } catch (_: Exception) {
            }
        }

        val serverThread = Thread {
            try {
                val buffer = ByteArray(65535)
                while (!isClosed.get()) {
                    val read = serverIn.read(buffer)
                    if (read < 0) break
                    clientOut.write(buffer, 0, read)
                    clientOut.flush()
                }
            } catch (_: Exception) {
            }
        }

        clientThread.start()
        serverThread.start()

        try {
            clientThread.join(30000)
            serverThread.join(30000)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun readUntilCrLfCrLf(input: InputStream): String? {
        val sb = StringBuilder()
        var prev = -1
        var prevPrev = -1
        var prevPrevPrev = -1
        var i = 0
        while (i < MAX_HEADER_SIZE) {
            val b = input.read()
            if (b < 0) return null
            sb.append(b.toChar())
            if (prevPrevPrev == '\r'.code && prevPrev == '\n'.code && prev == '\r'.code && b == '\n'.code) {
                return sb.toString()
            }
            prevPrevPrev = prevPrev
            prevPrev = prev
            prev = b
            i++
        }
        return sb.toString()
    }

    private fun sendHttpOk(output: OutputStream) {
        output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
        output.flush()
    }

    private fun parseHostPort(input: String): Pair<String, Int> {
        val parts = input.split(":")
        val host = parts.getOrElse(0) { "localhost" }
        val port = parts.getOrElse(1) { "443" }.toIntOrNull() ?: 443
        return host to port
    }

    private fun isHttpsRequest(host: String): Boolean {
        return host.endsWith(".google-analytics.com") ||
                host.endsWith(".app-measurement.com") ||
                host.endsWith(".doubleclick.net") ||
                host.endsWith(".googletagmanager.com")
    }

    private fun forwardHttpRequest(header: String, host: String, port: Int) {
        try {
            val destSocket = Socket()
            destSocket.connect(InetSocketAddress(host, port), DEFAULT_TIMEOUT_MS)
            serverSocket = destSocket

            val destOut = destSocket.getOutputStream()
            destOut.write(header.toByteArray())
            destOut.flush()

            bidirectionalRelay(
                clientSocket.getInputStream(),
                destOut,
                destSocket.getInputStream(),
                clientSocket.getOutputStream()
            )
        } catch (_: Exception) {
        }
    }

    private fun findHttpHeadersEnd(data: ByteArray): Int {
        val cr = '\r'.code.toByte()
        val lf = '\n'.code.toByte()
        for (i in 0 until data.size - 3) {
            if (data[i] == cr && data[i + 1] == lf &&
                data[i + 2] == cr && data[i + 3] == lf
            ) {
                return i + 4
            }
        }
        return -1
    }

    override fun close() {
        if (isClosed.getAndSet(true)) return
        try {
            sslSocket?.close()
        } catch (_: Exception) {
        }
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        try {
            if (!clientSocket.isClosed) {
                clientSocket.close()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 30000
        private const val MAX_HEADER_SIZE = 32768
    }
}
