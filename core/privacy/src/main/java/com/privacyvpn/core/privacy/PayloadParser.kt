package com.privacyvpn.core.privacy

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets

class PayloadParser {

    data class ParsedPayload(
        val raw: ByteArray,
        val text: String,
        val contentType: ContentType,
        val fields: Map<String, String>,
        val parsedJson: Any? = null
    )

    enum class ContentType {
        JSON,
        FORM_URLENCODED,
        XML,
        PLAINTEXT,
        UNKNOWN
    }

    fun parse(raw: ByteArray, contentType: String? = null): ParsedPayload {
        val text = String(raw, StandardCharsets.UTF_8)
        val detectedType = detectContentType(text, contentType)
        val fields = extractFields(text, detectedType)

        val parsedJson = when (detectedType) {
            ContentType.JSON -> tryParseJson(text)
            else -> null
        }

        return ParsedPayload(
            raw = raw,
            text = text,
            contentType = detectedType,
            fields = fields,
            parsedJson = parsedJson
        )
    }

    fun serialize(payload: ParsedPayload, transformedFields: Map<String, String>): ByteArray {
        return when (payload.contentType) {
            ContentType.JSON -> serializeJson(payload, transformedFields)
            ContentType.FORM_URLENCODED -> serializeForm(payload, transformedFields)
            else -> payload.raw
        }
    }

    private fun detectContentType(text: String, contentType: String?): ContentType {
        if (contentType != null) {
            val lower = contentType.lowercase()
            if (lower.contains("json")) return ContentType.JSON
            if (lower.contains("x-www-form-urlencoded")) return ContentType.FORM_URLENCODED
            if (lower.contains("xml")) return ContentType.XML
        }

        val trimmed = text.trimStart()
        return when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> ContentType.JSON
            trimmed.startsWith("<") && trimmed.endsWith(">") -> ContentType.XML
            text.contains("=") && text.contains("&") -> ContentType.FORM_URLENCODED
            else -> ContentType.PLAINTEXT
        }
    }

    private fun extractFields(text: String, contentType: ContentType): Map<String, String> {
        val fields = mutableMapOf<String, String>()

        try {
            when (contentType) {
                ContentType.JSON -> {
                    val trimmed = text.trimStart()
                    when {
                        trimmed.startsWith("{") -> {
                            val obj = JSONObject(text)
                            extractJsonFields(obj, "", fields)
                        }
                        trimmed.startsWith("[") -> {
                            val arr = JSONArray(text)
                            if (arr.length() > 0 && arr.get(0) is JSONObject) {
                                extractJsonFields(arr.getJSONObject(0), "", fields)
                            }
                        }
                    }
                }
                ContentType.FORM_URLENCODED -> {
                    text.split("&").forEach { pair ->
                        val eqIdx = pair.indexOf('=')
                        if (eqIdx > 0) {
                            val key = java.net.URLDecoder.decode(
                                pair.substring(0, eqIdx), "UTF-8"
                            )
                            val value = if (eqIdx < pair.length - 1) {
                                java.net.URLDecoder.decode(
                                    pair.substring(eqIdx + 1), "UTF-8"
                                )
                            } else ""
                            fields[key] = value
                        }
                    }
                }
                else -> {
                    // best-effort extraction
                }
            }
        } catch (_: Exception) {
        }

        return fields
    }

    private fun extractJsonFields(obj: JSONObject, prefix: String, fields: MutableMap<String, String>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val fullPath = if (prefix.isEmpty()) key else "$prefix.$key"
            val value = obj.get(key)
            when (value) {
                is String -> fields[fullPath] = value
                is Number -> fields[fullPath] = value.toString()
                is Boolean -> fields[fullPath] = value.toString()
                is JSONObject -> extractJsonFields(value, fullPath, fields)
                is JSONArray -> {
                    if (value.length() > 0 && value.get(0) is JSONObject) {
                        extractJsonFields(value.getJSONObject(0), fullPath, fields)
                    }
                }
            }
        }
    }

    private fun tryParseJson(text: String): Any? {
        return try {
            val trimmed = text.trimStart()
            when {
                trimmed.startsWith("{") -> JSONObject(text)
                trimmed.startsWith("[") -> JSONArray(text)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun serializeJson(payload: ParsedPayload, transformedFields: Map<String, String>): ByteArray {
        return try {
            val text = payload.text
            val trimmed = text.trimStart()
            when {
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(text)
                    applyTransformations(obj, "", transformedFields)
                    obj.toString().toByteArray(StandardCharsets.UTF_8)
                }
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(text)
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i)
                        if (item != null) {
                            applyTransformations(item, "", transformedFields)
                        }
                    }
                    arr.toString().toByteArray(StandardCharsets.UTF_8)
                }
                else -> payload.raw
            }
        } catch (_: Exception) {
            payload.raw
        }
    }

    private fun applyTransformations(obj: JSONObject, prefix: String, fields: Map<String, String>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val fullPath = if (prefix.isEmpty()) key else "$prefix.$key"
            val value = obj.get(key)
            when (value) {
                is String -> {
                    val transformed = fields[fullPath]
                    if (transformed != null) {
                        obj.put(key, transformed)
                    }
                }
                is JSONObject -> applyTransformations(value, fullPath, fields)
                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        val item = value.optJSONObject(i)
                        if (item != null) {
                            applyTransformations(item, fullPath, fields)
                        }
                    }
                }
            }
        }
    }

    private fun serializeForm(payload: ParsedPayload, transformedFields: Map<String, String>): ByteArray {
        return try {
            val parts = payload.text.split("&").map { pair ->
                val eqIdx = pair.indexOf('=')
                if (eqIdx > 0) {
                    val key = java.net.URLDecoder.decode(pair.substring(0, eqIdx), "UTF-8")
                    val transformed = transformedFields[key]
                    if (transformed != null) {
                        val encodedKey = java.net.URLEncoder.encode(key, "UTF-8")
                        val encodedValue = java.net.URLEncoder.encode(transformed, "UTF-8")
                        "$encodedKey=$encodedValue"
                    } else {
                        pair
                    }
                } else {
                    pair
                }
            }
            parts.joinToString("&").toByteArray(StandardCharsets.UTF_8)
        } catch (_: Exception) {
            payload.raw
        }
    }
}
