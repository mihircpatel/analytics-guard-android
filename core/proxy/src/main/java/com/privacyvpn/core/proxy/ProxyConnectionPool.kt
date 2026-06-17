package com.privacyvpn.core.proxy

import java.util.concurrent.BlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ProxyConnectionPool(
    private val maxPoolSize: Int = DEFAULT_POOL_SIZE
) : AutoCloseable {

    private val pool: BlockingQueue<ProxyConnection> = LinkedBlockingQueue(maxPoolSize)
    private val activeCount = AtomicInteger(0)
    private val createdCount = AtomicInteger(0)
    private val isShutdown = java.util.concurrent.atomic.AtomicBoolean(false)

    suspend fun acquire(timeoutMs: Long = ACQUIRE_TIMEOUT_MS): ProxyConnection {
        var conn = pool.poll(timeoutMs, TimeUnit.MILLISECONDS)
        if (conn == null && activeCount.get() < maxPoolSize) {
            conn = createConnection()
        }
        if (conn == null) {
            conn = pool.poll(ACQUIRE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
        return conn ?: createConnection()
    }

    private fun createConnection(): ProxyConnection {
        val id = createdCount.incrementAndGet()
        activeCount.incrementAndGet()
        return ProxyConnection(id)
    }

    fun release(connection: ProxyConnection) {
        if (isShutdown.get()) {
            connection.close()
            return
        }
        if (connection.isActive() && pool.remainingCapacity() > 0) {
            pool.offer(connection)
        } else {
            connection.close()
            activeCount.decrementAndGet()
        }
    }

    fun getActiveCount(): Int = activeCount.get()

    fun getPoolSize(): Int = pool.size

    override fun close() {
        isShutdown.set(true)
        pool.forEach { it.close() }
        pool.clear()
    }

    fun shutdown() = close()

    companion object {
        private const val DEFAULT_POOL_SIZE = 20
        private const val ACQUIRE_TIMEOUT_MS = 5000L
    }
}
