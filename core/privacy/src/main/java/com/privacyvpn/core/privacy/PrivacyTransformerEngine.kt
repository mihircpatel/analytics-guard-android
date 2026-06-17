package com.privacyvpn.core.privacy

import android.util.Log
import com.privacyvpn.core.privacy.strategy.MaskingStrategy
import com.privacyvpn.core.privacy.strategy.TokenizationStrategy
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class PrivacyTransformerEngine(
    private val maskingStrategy: MaskingStrategy = MaskingStrategy(),
    private val tokenizationStrategy: TokenizationStrategy = TokenizationStrategy(),
    private val domainRuleMatcher: DomainRuleMatcher = DomainRuleMatcher()
) {

    fun transform(
        rawPayload: ByteArray,
        host: String,
        contentType: String? = null
    ): ByteArray? {
        return try {
            val domainRules = domainRuleMatcher.matchDomain(host)
            if (domainRules.isEmpty()) return null

            val bodyStr = String(rawPayload, StandardCharsets.UTF_8)
            val transformed: String = when {
                contentType?.contains("json", ignoreCase = true) == true ||
                        bodyStr.trimStart().startsWith("{") ||
                        bodyStr.trimStart().startsWith("[") -> {
                    transformJson(bodyStr, domainRules)
                }
                contentType?.contains("form-urlencoded", ignoreCase = true) == true ||
                        bodyStr.contains("=") && bodyStr.contains("&") -> {
                    transformFormEncoded(bodyStr, domainRules)
                }
                else -> {
                    transformRaw(bodyStr, domainRules)
                }
            }

            if (transformed != bodyStr) {
                transformed.toByteArray(StandardCharsets.UTF_8)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Transformation failed for $host: ${e.message}")
            null
        }
    }

    private fun transformJson(json: String, rules: List<DomainRule>): String {
        return try {
            val trimmed = json.trimStart()
            when {
                trimmed.startsWith("[") -> {
                    val array = JSONArray(json)
                    transformJsonArray(array, rules)
                    array.toString()
                }
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(json)
                    transformJsonObject(obj, rules, "")
                    obj.toString()
                }
                else -> json
            }
        } catch (_: Exception) {
            json
        }
    }

    private fun transformJsonObject(obj: JSONObject, rules: List<DomainRule>, path: String) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val currentPath = if (path.isEmpty()) key else "$path.$key"
            val value = obj.get(key)

            when {
                value is JSONObject -> {
                    transformJsonObject(value, rules, currentPath)
                }
                value is JSONArray -> {
                    transformJsonArray(value, rules, currentPath)
                }
                shouldTransformField(currentPath, key, rules) -> {
                    val transformed = applyTransformation(value.toString(), currentPath, rules)
                    obj.put(key, transformed)
                }
            }
        }
    }

    private fun transformJsonArray(array: JSONArray, rules: List<DomainRule>, path: String = "") {
        for (i in 0 until array.length()) {
            val value = array.opt(i)
            when {
                value is JSONObject -> transformJsonObject(value, rules, path)
                value is JSONArray -> transformJsonArray(value, rules, path)
            }
        }
    }

    private fun transformFormEncoded(body: String, rules: List<DomainRule>): String {
        return try {
            val pairs = body.split("&").map { pair ->
                val eqIdx = pair.indexOf('=')
                if (eqIdx > 0) {
                    val key = URLDecoder.decode(pair.substring(0, eqIdx), "UTF-8")
                    val value = if (eqIdx < pair.length - 1) {
                        URLDecoder.decode(pair.substring(eqIdx + 1), "UTF-8")
                    } else ""

                    if (shouldTransformField(key, key, rules)) {
                        val transformed = applyTransformation(value, key, rules)
                        val encodedKey = URLEncoder.encode(key, "UTF-8")
                        val encodedValue = URLEncoder.encode(transformed, "UTF-8")
                        "$encodedKey=$encodedValue"
                    } else {
                        pair
                    }
                } else {
                    pair
                }
            }
            pairs.joinToString("&")
        } catch (_: Exception) {
            body
        }
    }

    private fun transformRaw(body: String, rules: List<DomainRule>): String {
        var result = body
        for (rule in rules) {
            if (rule.pattern != null) {
                try {
                    result = result.replace(rule.pattern.toRegex()) {
                        applyTransformation(it.value, rule.fieldName ?: "unknown", rules)
                    }
                } catch (_: Exception) {
                }
            }
        }
        return result
    }

    private fun shouldTransformField(path: String, fieldName: String, rules: List<DomainRule>): Boolean {
        return rules.any { rule ->
            val lowerField = fieldName.lowercase()
            val lowerPath = path.lowercase()

            when {
                rule.fieldName != null -> {
                    lowerField == rule.fieldName.lowercase() ||
                            lowerPath.contains(rule.fieldName.lowercase())
                }
                rule.pattern != null -> {
                    rule.pattern.toRegex().matches(fieldName)
                }
                else -> false
            }
        }
    }

    private fun applyTransformation(value: String, path: String, rules: List<DomainRule>): String {
        for (rule in rules) {
            if (rule.matches(path)) {
                return when (rule.action) {
                    TransformAction.MASK -> maskingStrategy.mask(value, rule)
                    TransformAction.TOKENIZE -> tokenizationStrategy.tokenize(value, rule)
                    TransformAction.REDACT -> REDACTED_PLACEHOLDER
                    TransformAction.HASH -> maskingStrategy.hash(value, rule)
                }
            }
        }
        return value
    }

    fun shutdown() {
        // cleanup resources
    }

    companion object {
        private const val TAG = "PrivacyTransformer"
        private const val REDACTED_PLACEHOLDER = "[REDACTED]"
    }
}
