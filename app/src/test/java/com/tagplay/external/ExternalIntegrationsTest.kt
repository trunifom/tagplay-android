package com.tagplay.external

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tagplay.data.db.MediaIndexEntity
import com.tagplay.data.db.SafRootEntity
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.youtube.ParsedYouTubeUrl
import com.tagplay.domain.youtube.YouTubeService
import com.tagplay.domain.youtube.YouTubeUrlNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalIntegrationsTest {
    private lateinit var database: TagPlayDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room
                .inMemoryDatabaseBuilder(context, TagPlayDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `launches YouTube playlists with playnext=1 YT Music with watch+list and falls back to browser`() {
        val launchedIntents = mutableListOf<Intent>()
        val nativeLauncher = YouTubeIntentLauncher { intent -> launchedIntents += intent }

        val ytPlaylist =
            assertIs<Result.Ok<YouTubeLaunchOutcome>>(
                nativeLauncher.launch(
                    service = YouTubeService.YOUTUBE,
                    videoId = null,
                    playlistId = "PL12345",
                ),
            ).value
        assertEquals(YouTubeLaunchTarget.NATIVE_APP, ytPlaylist.target)
        assertEquals(YouTubeIntentLauncher.PACKAGE_YOUTUBE, ytPlaylist.targetPackage)
        assertEquals("https://www.youtube.com/playlist?list=PL12345&playnext=1", ytPlaylist.launchUrl)

        val ytMusic =
            assertIs<Result.Ok<YouTubeLaunchOutcome>>(
                nativeLauncher.launch(
                    service = YouTubeService.YOUTUBE_MUSIC,
                    videoId = "dQw4w9WgXcQ",
                    playlistId = "PL12345",
                ),
            ).value
        assertEquals(YouTubeIntentLauncher.PACKAGE_YOUTUBE_MUSIC, ytMusic.targetPackage)
        assertEquals("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=PL12345", ytMusic.launchUrl)

        // Simulate YouTube app not installed -> falls back cleanly to browser
        var attempts = 0
        val fallbackLauncher =
            YouTubeIntentLauncher { intent ->
                attempts++
                if (intent.`package` != null) {
                    throw ActivityNotFoundException("YouTube app missing")
                }
            }
        val fallbackOutcome =
            assertIs<Result.Ok<YouTubeLaunchOutcome>>(
                fallbackLauncher.launch(YouTubeService.YOUTUBE, videoId = "dQw4w9WgXcQ", playlistId = null),
            ).value
        assertEquals(2, attempts)
        assertEquals(YouTubeLaunchTarget.BROWSER_FALLBACK, fallbackOutcome.target)
        assertNull(fallbackOutcome.targetPackage)

        // Simulate neither native app nor browser installed
        val brokenLauncher = YouTubeIntentLauncher { throw ActivityNotFoundException("No handler") }
        assertEquals(
            TagPlayErrorCode.ERR_YT_APP_NOT_INSTALLED,
            brokenLauncher.launch(YouTubeService.YOUTUBE, "dQw4w9WgXcQ", null).errorOrNull()?.code,
        )
    }

    @Test
    fun `oEmbed rewrites music youtube com and never blocks saving on HTTP 401 or offline error`() =
        runTest {
            val parsed =
                assertIs<Result.Ok<ParsedYouTubeUrl>>(
                    YouTubeUrlNormalizer().normalize("https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=track"),
                ).value

            var requestedUrl = ""
            val okClient =
                OEmbedClient(
                    transport = { url ->
                        requestedUrl = url
                        val payload =
                            """{"title":"Rick Astley","author_name":"Rick",""" +
                                """"thumbnail_url":"https://i.ytimg.com/thumb.jpg"}"""
                        HttpResponseData(statusCode = 200, body = payload)
                    },
                )
            val meta = okClient.fetchMetadata(parsed)
            assertTrue(requestedUrl.contains("www.youtube.com"))
            assertEquals("Rick Astley", meta.title)
            assertEquals("https://i.ytimg.com/thumb.jpg", meta.thumbnailUrl)
            assertNull(meta.warning)

            val http401Client =
                OEmbedClient(transport = { HttpResponseData(statusCode = 401, body = "Unauthorized") })
            val fallback401 = http401Client.fetchMetadata(parsed)
            assertNull(fallback401.title)
            assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", fallback401.thumbnailUrl)
            assertEquals(TagPlayErrorCode.ERR_YT_OEMBED_FAILED, fallback401.warning?.code)

            val offlineClient = OEmbedClient(transport = { throw IOException("No internet") })
            val fallbackOffline = offlineClient.fetchMetadata(parsed)
            assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", fallbackOffline.thumbnailUrl)
            assertEquals(TagPlayErrorCode.ERR_YT_OFFLINE, fallbackOffline.warning?.code)
        }

    @Test
    fun `share target parses YouTube text matches EXTRA_STREAM and blocks rotation duplicate`() =
        runTest {
            val root = SafRootEntity("content://tree/1", "Audio", "2026-11-30T10:00:00Z", "2026-11-30T10:00:00Z", 1)
            database.safMediaDao().replaceMediaForRoot(
                root,
                listOf(
                    MediaIndexEntity(
                        documentUri = "content://tree/1/doc/pumuckl",
                        rootTreeUri = root.treeUri,
                        relativePath = "Pumuckl/folge_01.mp3",
                        fileName = "folge_01.mp3",
                        fileSizeBytes = 12_345L,
                        mimeType = "audio/mpeg",
                    ),
                ),
            )

            val handler =
                ShareTargetHandler(
                    database = database,
                    streamMetadataResolver = { uri ->
                        if (uri.toString().contains("known")) {
                            SharedStreamMetadata("folge_01.mp3", 12_345L)
                        } else {
                            SharedStreamMetadata("unknown.mp3", 99_999L)
                        }
                    },
                )

            // 1. text/plain YouTube share
            val textIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Lieblingslied")
                    putExtra(Intent.EXTRA_TEXT, "Hoer mal rein: https://youtu.be/dQw4w9WgXcQ?si=strip&t=30")
                }
            val textResult = assertIs<Result.Ok<ShareTargetResult>>(handler.consumeShareIntent(textIntent)).value
            val ytLink = assertIs<ShareTargetResult.YouTubeLink>(textResult)
            assertEquals("dQw4w9WgXcQ", ytLink.parsedUrl.videoId)
            assertEquals(30, ytLink.parsedUrl.startSeconds)
            assertEquals("Lieblingslied", ytLink.suggestedTitle)
            // Rotation protection: second consume returns null
            assertNull(handler.consumeShareIntent(textIntent))

            // 2. EXTRA_STREAM matching media_index (NO takePersistableUriPermission!)
            val matchedIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "audio/mpeg"
                    putExtra(Intent.EXTRA_STREAM, Uri.parse("content://temp/known"))
                }
            val matchedResult = assertIs<Result.Ok<ShareTargetResult>>(handler.consumeShareIntent(matchedIntent)).value
            val matched = assertIs<ShareTargetResult.MatchedIndexedMedia>(matchedResult)
            assertEquals("content://tree/1/doc/pumuckl", matched.mediaItem.documentUri)

            // 3. EXTRA_STREAM not in media_index -> SAF copy/picker fallback
            val unmatchedIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "audio/mpeg"
                    putExtra(Intent.EXTRA_STREAM, Uri.parse("content://temp/missing_file"))
                }
            val unmatched = assertIs<Result.Ok<ShareTargetResult>>(handler.consumeShareIntent(unmatchedIntent)).value
            val fallback = assertIs<ShareTargetResult.RequiresSafCopyOrPicker>(unmatched)
            assertEquals("unknown.mp3", fallback.displayName)
            assertEquals(99_999L, fallback.sizeBytes)
        }
}
