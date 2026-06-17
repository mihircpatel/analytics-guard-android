package com.privacyvpn.core.proxy

import com.privacyvpn.core.proxy.tls.TlsTerminator
import kotlinx.coroutines.*
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class EmbeddedProxyServer(
    private val host: String = LOCALHOST,
    private val port: Int = PROXY_PORT,
    private val failOpenEngine: FailOpenResiliencyEngine = FailOpenResiliencyEngine()
) : AutoCloseable {

    private val serverScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob()
    )
    private var serverSocket: ServerSocket? = null
    private val isRunning = AtomicBoolean(false)
    private val activeConnections = ConcurrentHashMap<Int, ProxyConnectionHandler>()
    private val connectionCounter = AtomicInteger(0)

    private lateinit var tlsTerminator: TlsTerminator

    fun start() {
        if (isRunning.getAndSet(true)) return

        try {
            tlsTerminator = TlsTerminator.create()
            serverSocket = ServerSocket()
            serverSocket!!.reuseAddress = true
            serverSocket!!.bind(InetSocketAddress(InetAddress.getByName(host), port))

            serverScope.launch {
                acceptConnections()
            }
        } catch (e: Exception) {
            isRunning.set(false)
            throw ProxyInitializationException("Failed to start proxy server", e)
        }
    }

    private suspend fun acceptConnections() {
        withContext(Dispatchers.IO) {
            try {
                while (isRunning.get() && !serverSocket!!.isClosed) {
                    try {
                        val clientSocket = serverSocket!!.accept()
                        val connectionId = connectionCounter.incrementAndGet()

                        serverScope.launch {
                            handleConnection(connectionId, clientSocket)
                        }
                    } catch (e: java.net.SocketException) {
                        if (isRunning.get()) {
                            handleSystemError("Accept loop", e)
                        }
                        break
                    } catch (e: Exception) {
                        handleSystemError("Accept connection", e)
                    }
                }
            } catch (e: Exception) {
                if (isRunning.get()) {
                    handleSystemError("Accept loop fatal", e)
                }
            }
        }
    }

    private suspend fun handleConnection(connectionId: Int, clientSocket: Socket) {
        val handler = ProxyConnectionHandler(
            connectionId = connectionId,
            clientSocket = clientSocket,
            tlsTerminator = tlsTerminator,
            failOpenEngine = failOpenEngine,
            onComplete = { activeConnections.remove(connectionId) }
        )

        activeConnections[connectionId] = handler

        try {
            handler.handle()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handler.close()
            activeConnections.remove(connectionId)
        }
    }

    fun getPort(): Int = port

    fun getActiveConnectionCount(): Int = activeConnections.size

    fun isOperational(): Boolean = isRunning.get()

    private fun handleSystemError(context: String, throwable: Throwable) {
        try {
            failOpenEngine.recordFailure(context, throwable.message ?: "Unknown error")
        } catch (_: Exception) {
        }
    }

    override fun close() {
        if (!isRunning.getAndSet(false)) return

        serverScope.cancel()

        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }

        activeConnections.values.forEach { handler ->
            try {
                handler.close()
            } catch (_: Exception) {
            }
        }
        activeConnections.clear()
    }

    companion object {
        const val LOCALHOST = "127.0.0.1"
        const val PROXY_PORT = 8443
        const val DEFAULT_READ_TIMEOUT_MS = 30000
    }
}

class ProxyInitializationException(message: String, cause: Throwable) : Exception(message, cause)
