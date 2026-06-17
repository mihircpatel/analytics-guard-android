package com.privacyvpn.core.privacy.strategy

import com.privacyvpn.core.privacy.DomainRule
import java.security.MessageDigest

class MaskingStrategy {

    private val emailPattern = Regex("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")
    private val ipPattern = Regex("^\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}$")
    private val uuidPattern = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    )

    fun mask(value: String, rule: DomainRule): String {
        val char = rule.maskChar
        val length = rule.maskLength

        return when {
            emailPattern.matches(value) -> {
                val atIdx = value.indexOf('@')
                if (atIdx > 0) {
                    val name = value.substring(0, atIdx)
                    val domain = value.substring(atIdx)
                    val maskedName = if (name.length <= 2) {
                        name.first().toString().padEnd(name.length, char)
                    } else {
                        name.first().toString() +
                                name.substring(1, name.length - 1).map { char }.joinToString("") +
                                name.last()
                    }
                    "$maskedName$domain"
                } else {
                    value.first().toString().padEnd(length, char)
                }
            }
            ipPattern.matches(value) -> {
                val parts = value.split(".")
                "${parts[0]}.${parts[1]}.$char$char.$char$char"
            }
            value.length <= 4 -> {
                value.first().toString().padEnd(value.length, char)
            }
            else -> {
                val keepPrefix = minOf(2, value.length / 4)
                val keepSuffix = minOf(2, value.length / 4)
                val prefix = value.take(keepPrefix)
                val suffix = value.takeLast(keepSuffix)
                val maskedLen = value.length - keepPrefix - keepSuffix
                prefix + char.toString().repeat(minOf(maskedLen, length)) + suffix
            }
        }
    }

    fun hash(value: String, rule: DomainRule): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(value.toByteArray())
            hashBytes.joinToString("") { "%02x".format(it) }.take(16)
        } catch (_: Exception) {
            value.first().toString().padEnd(16, 'x')
        }
    }
}
