package com.tagplay.external

import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URL

/** Minimal HTTP transport so [WebhookClient] is deterministic in unit tests. Returns the HTTP status code. */
fun interface WebhookTransport {
    @Throws(IOException::class)
    fun send(
        url: String,
        timeoutMs: Int,
    ): Int
}

/** Default transport: plain `GET` via [HttpURLConnection] with strict timeouts and no redirects. */
class UrlConnectionWebhookTransport : WebhookTransport {
    override fun send(
        url: String,
        timeoutMs: Int,
    ): Int {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.instanceFollowRedirects = false
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Safe fire-and-forget webhook trigger (feature flag `features.enableWebhooks` is checked by
 * [com.tagplay.domain.model.ActionRouter] before a command reaches this class).
 *
 * Safety rules: HTTPS only, no credentials in the URL, no loopback/private/link-local literal hosts
 * (unless [allowPrivateHosts]), 5 s timeout, redirects are not followed.
 *
 * Error mapping reuses the frozen shared error catalog: invalid URL -> ERR_YT_INVALID_URL,
 * network failure -> ERR_YT_OFFLINE, non-2xx -> ERR_YT_OEMBED_FAILED (no dedicated webhook codes exist in v1).
 */
class WebhookClient(
    private val transport: WebhookTransport = UrlConnectionWebhookTransport(),
    private val allowPrivateHosts: Boolean = false,
    private val timeoutMs: Int = DEFAULT_TIMEOUT_MS,
) {
    suspend fun trigger(url: String): Result<Unit, TagPlayError> {
        validate(url)?.let { return Result.Err(it) }
        return withContext(Dispatchers.IO) {
            try {
                val status = transport.send(url, timeoutMs)
                if (status in HTTP_OK_RANGE) {
                    Result.Ok(Unit)
                } else {
                    Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_YT_OEMBED_FAILED, "Webhook HTTP $status"))
                }
            } catch (ex: IOException) {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_YT_OFFLINE, ex.message))
            } catch (ex: SecurityException) {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_YT_OFFLINE, ex.message))
            }
        }
    }

    /** Returns an error for unsafe URLs, or null when the URL may be called. */
    internal fun validate(url: String): TagPlayError? {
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

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 5_000
        val HTTP_OK_RANGE = 200..299
        const val IPV4_PARTS = 4
        val LOCAL_NAMES = listOf("localhost", "::1", "::")
        val LOCAL_SUFFIXES = listOf(".localhost", ".local")
        val IPV6_PRIVATE_PREFIXES = listOf("fc", "fd", "fe80")

        /** First octet plus optional second-octet range: this-net, loopback, RFC1918, link-local. */
        val IPV4_PRIVATE_RANGES: List<Pair<Int, IntRange?>> =
            listOf(0 to null, 127 to null, 10 to null, 169 to 254..254, 172 to 16..31, 192 to 168..168)
    }
}
