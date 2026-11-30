package com.tagplay.domain.model

import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import java.net.URI
import java.net.URISyntaxException

/**
 * Pure domain validator for HTTPS webhook target URLs.
 * Enforces HTTPS-only, rejects embedded credentials, and blocks loopback/private/link-local hosts
 * unless [allowPrivateHosts] is explicitly enabled.
 */
object WebhookUrlValidator {
    private const val IPV4_PARTS = 4
    private val LOCAL_NAMES = listOf("localhost", "::1", "::")
    private val LOCAL_SUFFIXES = listOf(".localhost", ".local")
    private val IPV6_PRIVATE_PREFIXES = listOf("fc", "fd", "fe80")
    private val IPV4_PRIVATE_RANGES: List<Pair<Int, IntRange?>> =
        listOf(0 to null, 127 to null, 10 to null, 169 to 254..254, 172 to 16..31, 192 to 168..168)

    fun validate(
        url: String,
        allowPrivateHosts: Boolean = false,
    ): TagPlayError? {
        val uri =
            try {
                URI(url.trim())
            } catch (_: URISyntaxException) {
                return invalid("Malformed webhook URL")
            }
        val host = uri.host?.lowercase()
        return when {
            uri.scheme?.lowercase() != "https" -> invalid("Webhook requires https://")
            host.isNullOrBlank() -> invalid("Webhook URL has no host")
            uri.userInfo != null -> invalid("Webhook URL must not contain credentials")
            !allowPrivateHosts && isPrivateHost(host) -> invalid("Webhook host is local/private")
            else -> null
        }
    }

    private fun invalid(message: String) = TagPlayError.of(TagPlayErrorCode.ERR_YT_INVALID_URL, message)

    private fun isPrivateHost(host: String): Boolean {
        val h = host.removePrefix("[").removeSuffix("]")
        return isLocalName(h) || (h.contains(':') && isPrivateIpv6(h)) || isPrivateIpv4(h)
    }

    private fun isLocalName(h: String): Boolean = LOCAL_NAMES.any { h == it } || LOCAL_SUFFIXES.any { h.endsWith(it) }

    private fun isPrivateIpv6(h: String): Boolean = IPV6_PRIVATE_PREFIXES.any { h.startsWith(it) }

    private fun isPrivateIpv4(h: String): Boolean {
        val parts = h.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != IPV4_PARTS) return false
        val (a, b) = parts
        return IPV4_PRIVATE_RANGES.any { (first, second) -> a == first && (second == null || b in second) }
    }
}
