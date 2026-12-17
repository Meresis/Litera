package com.litera.app.data.remote.kindle

import com.google.gson.JsonParser
import java.net.URI

object KindleWebSecurity {

    private const val MAX_BRIDGE_PAYLOAD_CHARS = 5 * 1024 * 1024

    private val allowedHostRegex = Regex(
        """^(?:[a-z0-9-]+\.)*(?:amazon\.(?:fr|com|co\.uk|de|es|it|co\.jp|ca|com\.au|in|nl|se|pl|com\.br|com\.mx)|media-amazon\.com|ssl-images-amazon\.com|cloudfront\.net)$""",
        RegexOption.IGNORE_CASE
    )

    private val amazonDomainHostRegex = Regex(
        """^(?:www\.)?amazon\.(?:fr|com|co\.uk|de|es|it|co\.jp|ca|com\.au|in|nl|se|pl|com\.br|com\.mx)$""",
        RegexOption.IGNORE_CASE
    )

    fun isAllowedNavigationUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
        return allowedHostRegex.matches(host)
    }

    fun isAmazonMycdUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (uri.scheme?.equals("https", ignoreCase = true) != true) return false
        val host = uri.host?.lowercase() ?: return false
        if (!amazonDomainHostRegex.matches(host)) return false
        val path = uri.path.orEmpty()
        return path.contains("/hz/mycd", ignoreCase = true)
    }

    fun validateBridgePayload(json: String?): Boolean {
        if (json.isNullOrBlank()) return false
        if (json.length > MAX_BRIDGE_PAYLOAD_CHARS) return false
        return runCatching {
            val elem = JsonParser.parseString(json)
            elem.isJsonArray || elem.isJsonObject
        }.getOrDefault(false)
    }
}
