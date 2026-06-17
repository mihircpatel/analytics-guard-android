package com.privacyvpn.core.privacy.strategy

import com.privacyvpn.core.privacy.DomainRule
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class TokenizationStrategy {

    private val tokenRegistry = ConcurrentHashMap<String, String>()
    private val reverseTokenRegistry = ConcurrentHashMap<String, String>()
    private val counter = AtomicLong(1000000)
    private val secureRandom = SecureRandom()

    fun tokenize(value: String, rule: DomainRule): String {
        if (value.isEmpty()) return value

        val existing = tokenRegistry[value]
        if (existing != null) return existing

        val token = generateToken(value, rule)
        tokenRegistry[value] = token
        reverseTokenRegistry[token] = value

        return token
    }

    fun detokenize(token: String): String? {
        return reverseTokenRegistry[token]
    }

    private fun generateToken(value: String, rule: DomainRule): String {
        return when {
            isUuid(value) -> generateUuidToken()
            isEmail(value) -> generateEmailToken(value)
            isNumeric(value) -> generateNumericToken(value)
            else -> generateRandomToken(value)
        }
    }

    private fun isUuid(value: String): Boolean {
        return value.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"))
    }

    private fun isEmail(value: String): Boolean {
        return value.matches(Regex("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$"))
    }

    private fun isNumeric(value: String): Boolean {
        return value.matches(Regex("^\\d+$"))
    }

    private fun generateUuidToken(): String {
        val sb = StringBuilder()
        val hexChars = "0123456789abcdef"
        for (i in 0 until 36) {
            when (i) {
                8, 13, 18, 23 -> sb.append('-')
                14 -> sb.append('4')
                19 -> sb.append(hexChars[(secureRandom.nextInt() and 0x3) or 0x8])
                else -> sb.append(hexChars[secureRandom.nextInt(hexChars.length)])
            }
        }
        return sb.toString()
    }

    private fun generateEmailToken(value: String): String {
        val atIdx = value.indexOf('@')
        val domain = value.substring(atIdx)
        val tokenLocal = "user_${counter.getAndIncrement()}"
        return "$tokenLocal$domain"
    }

    private fun generateNumericToken(value: String): String {
        val tokenNum = counter.getAndIncrement() % 10000000000L
        return tokenNum.toString().padStart(value.length, '0')
    }

    private fun generateRandomToken(value: String): String {
        val tokenLen = minOf(value.length, 16)
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        return (1..tokenLen)
            .map { chars[secureRandom.nextInt(chars.length)] }
            .joinToString("")
    }

    fun clear() {
        tokenRegistry.clear()
        reverseTokenRegistry.clear()
    }

    fun size(): Int = tokenRegistry.size
}
