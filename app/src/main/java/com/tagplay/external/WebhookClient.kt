package com.tagplay.external

import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.WebhookUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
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
 */
class WebhookClient(
    private val transport: WebhookTransport = UrlConnectionWebhookTransport(),
    private val allowPrivateHosts: Boolean = false,
    private val timeoutMs: Int = DEFAULT_TIMEOUT_MS,
) {
    suspend fun trigger(url: String): Result<Unit, TagPlayError> {
        WebhookUrlValidator.validate(url, allowPrivateHosts)?.let { return Result.Err(it) }
        return withContext(Dispatchers.IO) {
            try {
                val status = transport.send(url.trim(), timeoutMs)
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

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 5_000
        val HTTP_OK_RANGE = 200..299
    }
}
