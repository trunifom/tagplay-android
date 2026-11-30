package com.tagplay.domain.youtube

import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

@Serializable
enum class YouTubeService {
    @SerialName("youtube")
    YOUTUBE,

    @SerialName("youtube_music")
    YOUTUBE_MUSIC,
}

data class ParsedYouTubeUrl(
    val service: YouTubeService,
    val videoId: String?,
    val playlistId: String?,
    val startSeconds: Int?,
    val canonicalUrl: String,
    val oEmbedTargetUrl: String?,
    val thumbnailFallbackUrl: String?,
)

/**
 * Pure Kotlin YouTube & YouTube Music URL normalizer:
 * - Rejects unsafe schemes (javascript:, file:, data:, etc.) with ERR_YT_INVALID_URL.
 * - Strips tracking params (such as ?si=) while preserving v=, list=, and t=.
 * - Rewrites music.youtube.com video URLs to www.youtube.com/watch?v=<id> for oEmbed (prevents HTTP 400).
 */
class YouTubeUrlNormalizer(
    private val allowedSchemes: Set<String> = setOf("https"),
) {
    fun normalize(rawUrl: String): DomainResult<ParsedYouTubeUrl> {
        val (uri, host) =
            when (val parsed = parseValidatedUri(rawUrl)) {
                is Result.Ok -> parsed.value
                is Result.Err -> return parsed
            }

        val service =
            if (host == HOST_YT_MUSIC) {
                YouTubeService.YOUTUBE_MUSIC
            } else {
                YouTubeService.YOUTUBE
            }

        val queryParams = parseQueryParams(uri.rawQuery)
        val pathSegments =
            uri.path
                .orEmpty()
                .split('/')
                .filter { it.isNotBlank() }

        val videoId = extractVideoId(host, pathSegments, queryParams)?.takeIf { VIDEO_ID_REGEX.matches(it) }
        val playlistId = queryParams["list"]?.takeIf { PLAYLIST_ID_REGEX.matches(it) }
        val startSeconds = queryParams["t"]?.let(::parseTimestampSeconds)

        if (videoId == null && playlistId == null) {
            return invalidUrl("URL contains neither a valid YouTube videoId nor playlistId")
        }

        val canonicalUrl = buildCanonicalUrl(service, videoId, playlistId, startSeconds)
        val oEmbedTargetUrl =
            when {
                videoId != null -> "https://www.youtube.com/watch?v=$videoId"
                playlistId != null -> "https://www.youtube.com/playlist?list=$playlistId"
                else -> null
            }
        val thumbnailFallbackUrl = videoId?.let { "https://img.youtube.com/vi/$it/maxresdefault.jpg" }

        return Result.Ok(
            ParsedYouTubeUrl(
                service = service,
                videoId = videoId,
                playlistId = playlistId,
                startSeconds = startSeconds,
                canonicalUrl = canonicalUrl,
                oEmbedTargetUrl = oEmbedTargetUrl,
                thumbnailFallbackUrl = thumbnailFallbackUrl,
            ),
        )
    }

    private fun parseValidatedUri(rawUrl: String): DomainResult<Pair<URI, String>> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return invalidUri("Empty URL")
        }
        val uri =
            try {
                URI(trimmed)
            } catch (ex: URISyntaxException) {
                return invalidUri("Malformed URI: ${ex.message}")
            }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        return when {
            scheme == null || scheme !in allowedSchemes -> invalidUri("Disallowed URL scheme: '$scheme'")
            host == null -> invalidUri("Missing host")
            host !in SUPPORTED_HOSTS -> invalidUri("Unsupported YouTube host: '$host'")
            else -> Result.Ok(uri to host)
        }
    }

    private fun extractVideoId(
        host: String,
        pathSegments: List<String>,
        queryParams: Map<String, String>,
    ): String? =
        when {
            host == HOST_YOUTU_BE -> pathSegments.firstOrNull()
            pathSegments.firstOrNull() in setOf("shorts", "embed", "live") -> pathSegments.getOrNull(1)
            else -> queryParams["v"]
        }

    private fun buildCanonicalUrl(
        service: YouTubeService,
        videoId: String?,
        playlistId: String?,
        startSeconds: Int?,
    ): String {
        val baseHost =
            if (service == YouTubeService.YOUTUBE_MUSIC) {
                "https://music.youtube.com"
            } else {
                "https://www.youtube.com"
            }

        if (videoId != null) {
            val params = mutableListOf("v=$videoId")
            if (playlistId != null) {
                params += "list=$playlistId"
            }
            if (startSeconds != null && startSeconds > 0) {
                params += "t=$startSeconds"
            }
            return "$baseHost/watch?${params.joinToString("&")}"
        }
        return "$baseHost/playlist?list=$playlistId"
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) {
            return emptyMap()
        }
        val result = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val key =
                if (idx >= 0) {
                    decodeUrlComponent(pair.substring(0, idx))
                } else {
                    decodeUrlComponent(pair)
                }
            val value =
                if (idx >= 0) {
                    decodeUrlComponent(pair.substring(idx + 1))
                } else {
                    ""
                }
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodeUrlComponent(value: String): String =
        try {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            value
        }

    private fun parseTimestampSeconds(raw: String): Int? {
        val cleaned = raw.trim().lowercase()
        val numeric = cleaned.toIntOrNull()
        return if (numeric != null) {
            numeric.takeIf { it >= 0 }
        } else {
            val match = HMS_TIMESTAMP_REGEX.matchEntire(cleaned)
            val total =
                match?.let {
                    val hours = it.groupValues[1].toIntOrNull() ?: 0
                    val minutes = it.groupValues[2].toIntOrNull() ?: 0
                    val seconds = it.groupValues[3].toIntOrNull() ?: 0
                    hours * SECONDS_PER_HOUR + minutes * SECONDS_PER_MINUTE + seconds
                }
            total?.takeIf { it > 0 }
        }
    }

    private fun invalidUrl(detail: String): DomainResult<ParsedYouTubeUrl> =
        Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_YT_INVALID_URL, detail))

    private fun invalidUri(detail: String): DomainResult<Pair<URI, String>> =
        Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_YT_INVALID_URL, detail))

    companion object {
        private const val HOST_YT_MUSIC = "music.youtube.com"
        private const val HOST_YOUTU_BE = "youtu.be"
        private const val SECONDS_PER_MINUTE = 60
        private const val SECONDS_PER_HOUR = 3600

        private val SUPPORTED_HOSTS =
            setOf(
                "youtube.com",
                "www.youtube.com",
                "m.youtube.com",
                HOST_YT_MUSIC,
                HOST_YOUTU_BE,
            )

        private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
        private val PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9_-]{2,128}$")
        private val HMS_TIMESTAMP_REGEX = Regex("""^(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?$""")
    }
}
