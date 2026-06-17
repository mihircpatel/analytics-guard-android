package com.privacyvpn.core.privacy

class DomainRuleMatcher {

    private val defaultRules: Map<String, List<DomainRule>> = buildDefaultRules()

    private val analyticsDomains = listOf(
        "google-analytics.com",
        "analytics.google.com",
        "app-measurement.com",
        "googletagmanager.com",
        "doubleclick.net",
        "adservice.google.com",
        "facebook.com/tr",
        "adsystem.com",
        "ads.yahoo.com",
        "analytics.twitter.com",
        "pixel.quantserve.com",
        "bat.bing.com",
        "amplitude.com",
        "mixpanel.com",
        "segment.io",
        "segment.com",
        "heapanalytics.com",
        "fullstory.com",
        "hotjar.com",
        "mouseflow.com",
        "crazyegg.com"
    )

    fun matchDomain(host: String): List<DomainRule> {
        val lower = host.lowercase()
        val matchedRules = mutableListOf<DomainRule>()

        for (domain in analyticsDomains) {
            if (lower.contains(domain)) {
                matchedRules.addAll(defaultRules[domain] ?: continue)
            }
        }

        if (matchedRules.isEmpty()) {
            matchedRules.addAll(defaultRules[DEFAULT_KEY] ?: emptyList())
        }

        return matchedRules.distinct()
    }

    fun isTrackingDomain(host: String): Boolean {
        val lower = host.lowercase()
        return analyticsDomains.any { lower.contains(it) }
    }

    private fun buildDefaultRules(): Map<String, List<DomainRule>> {
        val rules = mutableMapOf<String, List<DomainRule>>()

        rules[DEFAULT_KEY] = listOf(
            DomainRule(
                domain = "*",
                fieldName = "client_id",
                action = TransformAction.TOKENIZE,
                description = "Analytics client identifier"
            ),
            DomainRule(
                domain = "*",
                fieldName = "userId",
                action = TransformAction.MASK,
                description = "User identifier"
            ),
            DomainRule(
                domain = "*",
                fieldName = "user_id",
                action = TransformAction.MASK,
                description = "User identifier snake_case"
            ),
            DomainRule(
                domain = "*",
                fieldName = "advertising_id",
                action = TransformAction.REDACT,
                description = "Google advertising ID"
            ),
            DomainRule(
                domain = "*",
                fieldName = "aaid",
                action = TransformAction.REDACT,
                description = "Android Advertising ID"
            ),
            DomainRule(
                domain = "*",
                fieldName = "idfa",
                action = TransformAction.REDACT,
                description = "iOS advertising ID"
            ),
            DomainRule(
                domain = "*",
                fieldName = "email",
                action = TransformAction.HASH,
                description = "Email address"
            ),
            DomainRule(
                domain = "*",
                fieldName = "phone",
                action = TransformAction.REDACT,
                description = "Phone number"
            ),
            DomainRule(
                domain = "*",
                fieldName = "phoneNumber",
                action = TransformAction.REDACT,
                description = "Phone number camelCase"
            ),
            DomainRule(
                domain = "*",
                fieldName = "device_id",
                action = TransformAction.TOKENIZE,
                description = "Device identifier"
            ),
            DomainRule(
                domain = "*",
                fieldName = "deviceId",
                action = TransformAction.TOKENIZE,
                description = "Device identifier camelCase"
            ),
            DomainRule(
                domain = "*",
                fieldName = "ip",
                action = TransformAction.MASK,
                description = "IP address"
            ),
            DomainRule(
                domain = "*",
                fieldName = "fingerprint",
                action = TransformAction.REDACT,
                description = "Browser fingerprint"
            )
        )

        rules["google-analytics.com"] = listOf(
            DomainRule(
                domain = "google-analytics.com",
                fieldName = "cid",
                action = TransformAction.TOKENIZE,
                description = "Google Analytics Client ID"
            ),
            DomainRule(
                domain = "google-analytics.com",
                fieldName = "uid",
                action = TransformAction.MASK,
                description = "Google Analytics User ID"
            ),
            DomainRule(
                domain = "google-analytics.com",
                fieldName = "dl",
                action = TransformAction.MASK,
                description = "Document location URL"
            ),
            DomainRule(
                domain = "google-analytics.com",
                fieldName = "dr",
                action = TransformAction.MASK,
                description = "Document referrer"
            ),
            DomainRule(
                domain = "google-analytics.com",
                fieldName = "_ga",
                action = TransformAction.TOKENIZE,
                description = "GA1 cookie/parameter"
            )
        )

        rules["app-measurement.com"] = listOf(
            DomainRule(
                domain = "app-measurement.com",
                fieldName = "app_instance_id",
                action = TransformAction.TOKENIZE,
                description = "Firebase app instance ID"
            ),
            DomainRule(
                domain = "app-measurement.com",
                fieldName = "ad_uid",
                action = TransformAction.REDACT,
                description = "Advertising UID Firebase"
            )
        )

        return rules
    }

    companion object {
        private const val DEFAULT_KEY = "__default__"
    }
}

data class DomainRule(
    val domain: String,
    val fieldName: String? = null,
    val pattern: String? = null,
    val action: TransformAction = TransformAction.MASK,
    val maskChar: Char = '*',
    val maskLength: Int = 8,
    val description: String = ""
) {
    fun matches(path: String): Boolean {
        if (fieldName != null && path.lowercase().contains(fieldName.lowercase())) return true
        if (pattern != null) {
            try {
                return pattern.toRegex().matches(path)
            } catch (_: Exception) {
            }
        }
        return false
    }
}

enum class TransformAction {
    MASK,
    TOKENIZE,
    REDACT,
    HASH
}
