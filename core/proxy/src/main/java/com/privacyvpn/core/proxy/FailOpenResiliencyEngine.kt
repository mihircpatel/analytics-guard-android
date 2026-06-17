package com.privacyvpn.core.proxy

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class FailOpenResiliencyEngine {

    private val failureCounters = ConcurrentHashMap<String, AtomicInteger>()
    private val totalFailures = AtomicLong(0)
    private val totalHandshakeFailures = AtomicLong(0)
    private val totalTransformationFailures = AtomicLong(0)

    fun onHandshakeFailed(connectionId: Int): Boolean {
        totalHandshakeFailures.incrementAndGet()
        totalFailures.incrementAndGet()

        val key = HANDSHAKE_FAILURE_KEY
        val counter = failureCounters.getOrPut(key) { AtomicInteger(0) }
        counter.incrementAndGet()

        return shouldBypassTls(key)
    }

    fun onTransformationFailed(connectionId: Int): Boolean {
        totalTransformationFailures.incrementAndGet()
        totalFailures.incrementAndGet()

        val key = TRANSFORMATION_FAILURE_KEY
        val counter = failureCounters.getOrPut(key) { AtomicInteger(0) }
        counter.incrementAndGet()

        return shouldBypassTransformation(key)
    }

    fun recordFailure(context: String, message: String) {
        totalFailures.incrementAndGet()
        val key = "failure_$context"
        val counter = failureCounters.getOrPut(key) { AtomicInteger(0) }
        counter.incrementAndGet()
    }

    private fun shouldBypassTls(failureKey: String): Boolean {
        val count = failureCounters[failureKey]?.get() ?: 0
        return count >= TLS_BYPASS_THRESHOLD
    }

    private fun shouldBypassTransformation(failureKey: String): Boolean {
        val count = failureCounters[failureKey]?.get() ?: 0
        return count >= TRANSFORM_BYPASS_THRESHOLD
    }

    fun resetCounters() {
        failureCounters.clear()
        totalFailures.set(0)
        totalHandshakeFailures.set(0)
        totalTransformationFailures.set(0)
    }

    fun getStats(): FailOpenStats = FailOpenStats(
        totalFailures = totalFailures.get(),
        handshakeFailures = totalHandshakeFailures.get(),
        transformationFailures = totalTransformationFailures.get(),
        activeCircuitBreakers = failureCounters.size
    )

    data class FailOpenStats(
        val totalFailures: Long,
        val handshakeFailures: Long,
        val transformationFailures: Long,
        val activeCircuitBreakers: Int
    )

    companion object {
        private const val TLS_BYPASS_THRESHOLD = 3
        private const val TRANSFORM_BYPASS_THRESHOLD = 5
        private const val HANDSHAKE_FAILURE_KEY = "handshake"
        private const val TRANSFORMATION_FAILURE_KEY = "transformation"
    }
}
