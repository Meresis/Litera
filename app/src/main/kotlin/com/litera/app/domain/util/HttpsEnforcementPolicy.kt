package com.litera.app.domain.util

import java.net.InetAddress
import java.net.URI

object HttpsEnforcementPolicy {

    private val localHostnames = setOf("localhost", "127.0.0.1", "::1", "[::1]", "10.0.2.2")
    private val localSuffixes = listOf(".local", ".lan", ".home.arpa", ".internal")

    fun isPrivateOrLocalHost(rawHost: String?): Boolean {
        val host = rawHost?.trim()?.lowercase()?.removeSurrounding("[", "]")
            ?.takeIf { it.isNotEmpty() } ?: return false
        if (host in localHostnames) return true
        if (localSuffixes.any { host.endsWith(it) }) return true

        // Parse IPv4 literal deterministically without DNS lookup
        val ipv4 = parseIpv4(host)
        if (ipv4 != null) {
            val b0 = ipv4[0]
            val b1 = ipv4[1]
            return b0 == 127 ||
                b0 == 10 ||
                (b0 == 172 && b1 in 16..31) ||
                (b0 == 192 && b1 == 168) ||
                (b0 == 169 && b1 == 254)
        }

        // Literal IPv6 (contains ':')
        if (host.contains(':')) {
            return runCatching {
                val addr = InetAddress.getByName(host)
                addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
            }.getOrDefault(false)
        }

        return false
    }

    fun isUrlAllowed(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        return when (scheme) {
            "https" -> !uri.host.isNullOrBlank()
            "http" -> isPrivateOrLocalHost(uri.host)
            else -> false
        }
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            octets[i] = v
        }
        return octets
    }
}
