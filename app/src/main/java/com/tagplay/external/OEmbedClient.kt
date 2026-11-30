package com.tagplay.external

import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.youtube.ParsedYouTubeUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class HttpResponseData(
    val statusCode: Int,
    val body: String,
)

fun interface OEmbedHttpTransport {
    fun get(url: String): HttpResponseData
}

class UrlConnectionOEmbedTransport(
    private val connectTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
    private val readTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
) : OEmbedHttpTransport {
    override fun get(url: String): HttpResponseData {
        val connection = (URL(url).openConnection() as HttpURLConnection)
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            val stream = if (code in HTTP_OK_RANGE) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponseData(statusCode = code, body = body)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 5_000
        private val HTTP_OK_RANGE = 200..299
    }
}

@Serializable
private data class YouTubeOEmbedResponse(
    val title: String? = null,
    @SerialName("author_name")
    val authorName: String? = null,
    @SerialName("thumbnail_url")
    val thumbnailUrl: String? = null,
)

data class OEmbedMetadata(
    val title: String?,
    val authorName: String?,
    val thumbnailUrl: String?,
    val warning: TagPlayError? = null,
)

/**
 * Optional API-key-free YouTube oEmbed metadata fetcher:
 * - Always rewrites music.youtube.com to www.youtube.com/watch?v=<ID> via ParsedYouTubeUrl.oEmbedTargetUrl
 *   to prevent HTTP 400 errors.
 * - NEVER blocks tag assignment on HTTP 401/4xx/5xx or offline errors; always provides the
 *   deterministic thumbnail fallback https://img.youtube.com/vi/<ID>/maxresdefault.jpg.
 */
class OEmbedClient(
    private val transport: OEmbedHttpTransport = UrlConnectionOEmbedTransport(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    suspend fun fetchMetadata(parsedUrl: ParsedYouTubeUrl): OEmbedMetadata =
        withContext(Dispatchers.IO) {
            val targetUrl = parsedUrl.oEmbedTargetUrl
            if (targetUrl.isNullOrBlank()) {
                return@withContext fallback(
                    parsedUrl,
                    TagPlayError.of(TagPlayErrorCode.ERR_YT_OEMBED_FAILED, "No oEmbed target URL"),
                )
            }

            val encodedTarget = URLEncoder.encode(targetUrl, StandardCharsets.UTF_8.name())
            val endpoint = "$OEMBED_ENDPOINT?url=$encodedTarget&format=json"

            val response =
                try {
                    transport.get(endpoint)
                } catch (ex: IOException) {
                    return@withContext fallback(
                        parsedUrl,
                        TagPlayError.of(TagPlayErrorCode.ERR_YT_OFFLINE, ex.message),
                    )
                }

            if (response.statusCode !in HTTP_OK_RANGE) {
                return@withContext fallback(
                    parsedUrl,
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_YT_OEMBED_FAILED,
                        "oEmbed HTTP ${response.statusCode} for $targetUrl",
                    ),
                )
            }

            decodeResponse(response.body, parsedUrl)
        }

    private fun decodeResponse(
        body: String,
        parsedUrl: ParsedYouTubeUrl,
    ): OEmbedMetadata =
        try {
            val decoded = json.decodeFromString(YouTubeOEmbedResponse.serializer(), body)
            OEmbedMetadata(
                title = decoded.title?.trim()?.takeIf { it.isNotEmpty() },
                authorName = decoded.authorName?.trim()?.takeIf { it.isNotEmpty() },
                thumbnailUrl = decoded.thumbnailUrl?.takeIf { it.isNotBlank() } ?: parsedUrl.thumbnailFallbackUrl,
                warning = null,
            )
        } catch (ex: SerializationException) {
            fallback(parsedUrl, TagPlayError.of(TagPlayErrorCode.ERR_YT_OEMBED_FAILED, ex.message))
        } catch (ex: IllegalArgumentException) {
            fallback(parsedUrl, TagPlayError.of(TagPlayErrorCode.ERR_YT_OEMBED_FAILED, ex.message))
        }

    private fun fallback(
        parsedUrl: ParsedYouTubeUrl,
        warning: TagPlayError,
    ): OEmbedMetadata =
        OEmbedMetadata(
            title = null,
            authorName = null,
            thumbnailUrl = parsedUrl.thumbnailFallbackUrl,
            warning = warning,
        )

    companion object {
        const val OEMBED_ENDPOINT = "https://www.youtube.com/oembed"
        private val HTTP_OK_RANGE = 200..299
    }
}
