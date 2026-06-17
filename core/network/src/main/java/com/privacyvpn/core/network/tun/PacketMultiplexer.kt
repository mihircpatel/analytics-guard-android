package com.privacyvpn.core.network.tun

import android.content.Context
import android.util.Log
import com.privacyvpn.core.proxy.ProxyConnection
import com.privacyvpn.core.proxy.ProxyConnectionPool
import kotlinx.coroutines.*
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class PacketMultiplexer(private val context: Context) : AutoCloseable {

    private val tcpConnections = ConcurrentHashMap<ConnectionKey, TcpRelay>()
    private val udpConnections = ConcurrentHashMap<ConnectionKey, UdpRelay>()
    private val isShutdown = AtomicBoolean(false)
    private val multiplexerScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob()
    )
    private val proxyPool = ProxyConnectionPool()

    fun multiplex(packet: ByteArray, header: IpHeader) {
        if (isShutdown.get()) return

        try {
            when {
                header.isTcp -> handleTcp(packet, header)
                header.isUdp -> handleUdp(packet, header)
                else -> forwardRaw(packet)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Multiplex error: ${e.message}")
            forwardRaw(packet)
        }
    }

    private fun handleTcp(packet: ByteArray, header: IpHeader) {
        val key = ConnectionKey(
            sourceIp = header.sourceAddress,
            destIp = header.destinationAddress,
            sourcePort = header.sourcePort ?: 0,
            destPort = header.destinationPort ?: 0
        )

        val relay = tcpConnections[key]
        if (relay != null && relay.isActive()) {
            relay.sendToProxy(packet)
        } else {
            tcpConnections.remove(key)
            establishTcpRelay(key, packet, header)
        }
    }

    private fun establishTcpRelay(key: ConnectionKey, initialPacket: ByteArray, header: IpHeader) {
        multiplexerScope.launch {
            try {
                val relay = TcpRelay(
                    key = key,
                    destAddr = header.destinationAddress,
                    destPort = header.destinationPort ?: 0,
                    proxyPool = proxyPool
                )
                tcpConnections[key] = relay
                relay.start(initialPacket)
                relay.awaitCompletion()
            } catch (e: Exception) {
                Log.w(TAG, "TCP relay failed: ${e.message}")
                forwardRaw(initialPacket)
            } finally {
                tcpConnections.remove(key)
            }
        }
    }

    private fun handleUdp(packet: ByteArray, header: IpHeader) {
        val key = ConnectionKey(
            sourceIp = header.sourceAddress,
            destIp = header.destinationAddress,
            sourcePort = header.sourcePort ?: 0,
            destPort = header.destinationPort ?: 0
        )

        val relay = udpConnections[key]
        if (relay != null && relay.isActive()) {
            relay.send(packet, header)
        } else {
            val newRelay = UdpRelay(key, header.destinationAddress, header.destinationPort ?: 0)
            udpConnections[key] = newRelay
            newRelay.send(packet, header)
        }
    }

    fun forwardRaw(packet: ByteArray) {
        // tunnel raw encrypted packets directly through
        try {
            TunManager.writeToTun(packet)
        } catch (_: Exception) {
        }
    }

    override fun close() {
        if (isShutdown.getAndSet(true)) return
        multiplexerScope.cancel()
        tcpConnections.values.forEach { it.close() }
        tcpConnections.clear()
        udpConnections.values.forEach { it.close() }
        udpConnections.clear()
        proxyPool.shutdown()
    }

    fun shutdown() = close()

    internal data class ConnectionKey(
        val sourceIp: InetAddress?,
        val destIp: InetAddress?,
        val sourcePort: Int,
        val destPort: Int
    )

    companion object {
        private const val TAG = "PacketMultiplexer"
    }
}

internal class TcpRelay(
    private val key: PacketMultiplexer.ConnectionKey,
    private val destAddr: InetAddress?,
    private val destPort: Int,
    private val proxyPool: ProxyConnectionPool
) {
    private var isActive = AtomicBoolean(true)
    private val job = CompletableDeferred<Unit>()

    fun isActive(): Boolean = isActive.get()

    fun sendToProxy(packet: ByteArray) {
        // hand off to proxy connection
    }

    suspend fun start(initialPacket: ByteArray) {
        try {
            val proxyConn = proxyPool.acquire()
            proxyConn.connect(destAddr, destPort)
            proxyConn.send(initialPacket)
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    suspend fun awaitCompletion() {
        job.await()
    }

    fun close() {
        isActive.set(false)
        job.complete(Unit)
    }
}

internal class UdpRelay(
    private val key: PacketMultiplexer.ConnectionKey,
    private val destAddr: InetAddress?,
    private val destPort: Int
) {
    private var isActive = AtomicBoolean(true)
    private var channel: DatagramChannel? = null

    fun isActive(): Boolean = isActive.get()

    fun send(packet: ByteArray, header: IpHeader) {
        try {
            val chan = getChannel()
            val payload = stripTransportHeader(packet, header)
            chan.send(ByteBuffer.wrap(payload), InetSocketAddress(destAddr, destPort))
        } catch (e: Exception) {
            close()
        }
    }

    private fun getChannel(): DatagramChannel {
        val existing = channel
        if (existing != null && existing.isOpen) return existing
        val newChan = DatagramChannel.open()
        newChan.configureBlocking(false)
        channel = newChan
        return newChan
    }

    private fun stripTransportHeader(packet: ByteArray, header: IpHeader): ByteArray {
        val transportHeaderLen = if (header.protocol == IpHeader.PROTOCOL_TCP) {
            val dataOffset = (packet[header.ihl * 4 + 12].toInt() shr 4) and 0x0F
            dataOffset * 4
        } else {
            8 // UDP header is always 8 bytes
        }
        val startIdx = header.ihl * 4 + transportHeaderLen
        return if (startIdx < packet.size) packet.copyOfRange(startIdx, packet.size) else ByteArray(0)
    }

    fun close() {
        isActive.set(false)
        try {
            channel?.close()
        } catch (_: Exception) {
        }
    }
}

internal object TunManager {
    private var tunRef: TunInterface? = null

    fun register(tun: TunInterface) {
        tunRef = tun
    }

    fun writeToTun(data: ByteArray) {
        tunRef?.write(data)
    }
}
