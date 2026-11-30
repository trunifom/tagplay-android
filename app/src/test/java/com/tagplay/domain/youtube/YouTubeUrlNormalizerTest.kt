package com.tagplay.domain.youtube

import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YouTubeUrlNormalizerTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val normalizer = YouTubeUrlNormalizer()

    @Serializable
    private data class YouTubeFixturesFile(
        val cases: List<YouTubeFixtureCase>,
    )

    @Serializable
    private data class YouTubeFixtureCase(
        val name: String,
        val input: String,
        val expectedService: String? = null,
        val expectedVideoId: String? = null,
        val expectedPlaylistId: String? = null,
        val expectedStartSeconds: Int? = null,
        val expectedError: String? = null,
    )

    @Test
    fun `passes all shared youtube-urls fixtures`() {
        val fixturesFile = resolveRepoFile("test-fixtures/youtube-urls.fixtures.json")
        val fixtures = json.decodeFromString(YouTubeFixturesFile.serializer(), fixturesFile.readText())

        assertTrue(fixtures.cases.isNotEmpty())
        for (case in fixtures.cases) {
            val result = normalizer.normalize(case.input)
            if (case.expectedError != null) {
                val err = assertIs<Result.Err<TagPlayError>>(result, "Expected error for: ${case.name}")
                assertEquals(case.expectedError, err.error.code.name)
            } else {
                val parsed = assertIs<Result.Ok<ParsedYouTubeUrl>>(result, "Expected success for: ${case.name}").value
                val expectedService =
                    when (case.expectedService) {
                        "youtube_music" -> YouTubeService.YOUTUBE_MUSIC
                        "youtube" -> YouTubeService.YOUTUBE
                        else -> error("Unexpected service ${case.expectedService}")
                    }
                assertEquals(expectedService, parsed.service, "service mismatch for: ${case.name}")
                assertEquals(case.expectedVideoId, parsed.videoId, "videoId mismatch for: ${case.name}")
                assertEquals(case.expectedPlaylistId, parsed.playlistId, "playlistId mismatch for: ${case.name}")
                if (case.expectedStartSeconds != null) {
                    assertEquals(
                        case.expectedStartSeconds,
                        parsed.startSeconds,
                        "startSeconds mismatch for: ${case.name}",
                    )
                }
                assertFalse(parsed.canonicalUrl.contains("si="), "si tracking param must be stripped for: ${case.name}")
            }
        }
    }

    @Test
    fun `rewrites music youtube com video url to www youtube com for oEmbed and builds thumbnail fallback`() {
        val parsed =
            assertIs<Result.Ok<ParsedYouTubeUrl>>(
                normalizer.normalize("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=PL12345&t=1m30s&si=abc"),
            ).value

        assertEquals("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=PL12345&t=90", parsed.canonicalUrl)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", parsed.oEmbedTargetUrl)
        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", parsed.thumbnailFallbackUrl)
        assertEquals(90, parsed.startSeconds)
    }

    @Test
    fun `supports shorts embed live and hms timestamps`() {
        val shorts =
            assertIs<Result.Ok<ParsedYouTubeUrl>>(
                normalizer.normalize("https://www.youtube.com/shorts/dQw4w9WgXcQ?t=1h2m3s"),
            ).value
        assertEquals("dQw4w9WgXcQ", shorts.videoId)
        assertEquals(3723, shorts.startSeconds)

        val embed =
            assertIs<Result.Ok<ParsedYouTubeUrl>>(
                normalizer.normalize("https://youtube.com/embed/dQw4w9WgXcQ"),
            ).value
        assertEquals("dQw4w9WgXcQ", embed.videoId)

        val live =
            assertIs<Result.Ok<ParsedYouTubeUrl>>(
                normalizer.normalize("https://m.youtube.com/live/dQw4w9WgXcQ?feature=share&flagonly"),
            ).value
        assertEquals("dQw4w9WgXcQ", live.videoId)

        val playlistOnly =
            assertIs<Result.Ok<ParsedYouTubeUrl>>(
                normalizer.normalize(
                    "https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI&&=empty",
                ),
            ).value
        assertNull(playlistOnly.videoId)
        assertNull(playlistOnly.thumbnailFallbackUrl)
        assertEquals(
            "https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI",
            playlistOnly.oEmbedTargetUrl,
        )

        val zeroAndInvalidTs =
            assertIs<Result.Ok<ParsedYouTubeUrl>>(
                normalizer.normalize("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=0"),
            ).value
        assertEquals(0, zeroAndInvalidTs.startSeconds)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", zeroAndInvalidTs.canonicalUrl)

        val badTs =
            assertIs<Result.Ok<ParsedYouTubeUrl>>(
                normalizer.normalize("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=badvalue"),
            ).value
        assertNull(badTs.startSeconds)
    }

    @Test
    fun `rejects unsafe schemes non-youtube hosts and missing ids`() {
        val invalidUrls =
            listOf(
                "",
                "   ",
                "file:///etc/passwd",
                "http://www.youtube.com/watch?v=dQw4w9WgXcQ",
                "data:text/html,<script>alert(1)</script>",
                "https:///watch?v=dQw4w9WgXcQ",
                "https://example.com/watch?v=dQw4w9WgXcQ",
                "https://www.youtube.com/watch?v=short",
                "https://www.youtube.com/shorts/",
                "https://youtu.be/",
                "https://www.youtube.com/channel/UC12345",
                "https://[broken-uri",
            )
        for (url in invalidUrls) {
            val result = normalizer.normalize(url)
            assertEquals(TagPlayErrorCode.ERR_YT_INVALID_URL, result.errorOrNull()?.code, "Should reject '$url'")
        }
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.isFile }
    }
}
