package com.tagplay.media

import android.content.Context
import android.media.AudioManager
import androidx.media3.common.PlaybackException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.tagplay.data.db.PlaybackResumeEntity
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.data.db.TagPlayRepository
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.KidsConfig
import com.tagplay.domain.config.MediaConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiConfig
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.PlaybackControlCommand
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackCoordinatorTest {
    private lateinit var database: TagPlayDatabase
    private lateinit var repository: TagPlayRepository

    private class FakePlayerGateway : MediaPlayerGateway {
        override var isPlaying: Boolean = false
        override var currentPositionMs: Long = 0L
        override var durationMs: Long = 120_000L
        override var currentMediaItemIndex: Int = 0
        override var mediaItemCount: Int = 0

        var lastQueue: List<PlayableQueueItem> = emptyList()
        var lastStartIndex: Int = -1
        var lastStartPositionMs: Long = -1L

        override fun setQueueAndPlay(
            items: List<PlayableQueueItem>,
            startIndex: Int,
            startPositionMs: Long,
        ) {
            lastQueue = items
            lastStartIndex = startIndex
            lastStartPositionMs = startPositionMs
            currentMediaItemIndex = startIndex
            currentPositionMs = startPositionMs
            mediaItemCount = items.size
            isPlaying = true
        }

        override fun play() {
            isPlaying = true
        }

        override fun pause() {
            isPlaying = false
        }

        override fun stop() {
            isPlaying = false
            mediaItemCount = 0
        }

        override fun seekToItem(index: Int) {
            currentMediaItemIndex = index
            currentPositionMs = 0L
        }

        override fun seekTo(positionMs: Long) {
            currentPositionMs = positionMs
        }

        override fun seekToNext() {
            if (currentMediaItemIndex + 1 < mediaItemCount) {
                currentMediaItemIndex++
                currentPositionMs = 0L
            }
        }

        override fun seekToPrevious() {
            if (currentMediaItemIndex > 0) {
                currentMediaItemIndex--
                currentPositionMs = 0L
            }
        }

        var lastSpeed: Float = 1.0f

        override fun setVolume(volume: Float) = Unit

        override fun setPlaybackSpeed(speed: Float) {
            lastSpeed = speed
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room
                .inMemoryDatabaseBuilder(context, TagPlayDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        repository = TagPlayRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun testConfig(
        mode: UiMode = UiMode.ADVANCED,
        maxVolumePercent: Int = 75,
        resumeSaveIntervalSec: Int = 10,
    ): EffectiveAppConfig =
        EffectiveAppConfig(
            settings =
                AppSettingsConfig(
                    ui = UiConfig(mode = mode),
                    kids = KidsConfig(maxVolumePercent = maxVolumePercent),
                    media = MediaConfig(resumeSaveIntervalSec = resumeSaveIntervalSec),
                ),
            themes = UiThemesConfig(),
            features = FeatureFlagsConfig(),
            nfcProfile = NfcProfileConfig(),
        )

    @Test
    fun `restores saved playback resume position enforces kids volume cap and persists on pause`() =
        runTest {
            val audioManager = mockk<AudioManager>(relaxed = true)
            every { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) } returns 20
            every { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) } returns 18

            repository.savePlaybackResume(
                PlaybackResumeEntity(
                    mappingId = "map-1",
                    mediaUri = "content://doc/2",
                    trackIndex = 1,
                    positionMs = 42_000L,
                    durationMs = 120_000L,
                    updatedAt = "2026-11-30T10:00:00Z",
                ),
            )

            val fakePlayer = FakePlayerGateway()
            val coordinator =
                PlaybackCoordinator(
                    scope = backgroundScope,
                    playerGateway = fakePlayer,
                    repository = repository,
                    volumeCapEnforcer = KidsVolumeCapEnforcer(audioManager),
                    nowIsoProvider = { "2026-11-30T11:00:00Z" },
                )

            val queue =
                listOf(
                    PlayableQueueItem("content://doc/1", "Kapitel 1"),
                    PlayableQueueItem("content://doc/2", "Kapitel 2"),
                )

            coordinator.uiState.test {
                assertFalse(awaitItem().isPlaying)

                val result =
                    coordinator.playQueue(
                        mappingId = "map-1",
                        tagKey = "uid:E0040332350121E7",
                        title = "Pumuckl",
                        items = queue,
                        resumePlayback = true,
                        config = testConfig(mode = UiMode.SIMPLE, maxVolumePercent = 75),
                    )
                assertIs<Result.Ok<Unit>>(result)

                val playingState = awaitItem()
                assertTrue(playingState.isPlaying)
                assertEquals(1, fakePlayer.lastStartIndex)
                assertEquals(42_000L, fakePlayer.lastStartPositionMs)
                // 75% of 20 = 15; current volume 18 must be clamped to 15
                verify { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 15, 0) }

                fakePlayer.currentPositionMs = 65_000L
                coordinator.pause()
                val pausedState = awaitItem()
                assertFalse(pausedState.isPlaying)
                coordinator.flushResume()

                val saved = repository.getPlaybackResume("map-1").getOrNull()
                assertEquals(65_000L, saved?.positionMs)

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `sleep timer supports immediate pause and finishCurrentTrack deferral`() =
        runTest {
            val fakePlayer = FakePlayerGateway()
            val coordinator =
                PlaybackCoordinator(
                    scope = backgroundScope,
                    playerGateway = fakePlayer,
                    repository = repository,
                    volumeCapEnforcer = KidsVolumeCapEnforcer(null),
                )

            coordinator.playQueue(
                mappingId = "map-sleep",
                tagKey = "uid:11223344",
                title = "Gute Nacht",
                items = listOf(PlayableQueueItem("content://doc/1", "Track 1")),
                resumePlayback = false,
                config = testConfig(),
            )

            // Defer pause until track finishes
            coordinator.startSleepTimer(durationMinutes = 1, finishCurrentTrack = true)
            advanceTimeBy(60_500L)
            runCurrent()
            assertTrue(fakePlayer.isPlaying)
            assertTrue(coordinator.uiState.value.sleepTimer.awaitingTrackEnd)

            coordinator.onTrackTransition(0)
            assertFalse(fakePlayer.isPlaying)
            assertFalse(coordinator.uiState.value.sleepTimer.active)

            // Immediate pause mode
            coordinator.play()
            coordinator.startSleepTimer(durationMinutes = 1, finishCurrentTrack = false)
            advanceTimeBy(60_500L)
            runCurrent()
            assertFalse(fakePlayer.isPlaying)
        }

    @Test
    fun `maps Media3 error codes and handles empty queue and playback control commands`() =
        runTest {
            val fakePlayer = FakePlayerGateway()
            val coordinator =
                PlaybackCoordinator(
                    scope = backgroundScope,
                    playerGateway = fakePlayer,
                    repository = repository,
                    volumeCapEnforcer = KidsVolumeCapEnforcer(null),
                )

            val emptyResult =
                coordinator.playQueue(
                    mappingId = "map-empty",
                    tagKey = "uid:11223344",
                    title = "Empty",
                    items = emptyList(),
                    resumePlayback = false,
                    config = testConfig(),
                )
            assertEquals(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, emptyResult.errorOrNull()?.code)

            assertEquals(
                TagPlayErrorCode.ERR_MEDIA_CODEC_UNSUPPORTED,
                MediaErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, "codec").code,
            )
            assertEquals(
                TagPlayErrorCode.ERR_MEDIA_PERMISSION_REVOKED,
                MediaErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_IO_NO_PERMISSION, "denied").code,
            )

            coordinator.playQueue(
                mappingId = "map-ctrl",
                tagKey = "uid:11223344",
                title = "Album",
                items = listOf(PlayableQueueItem("u1", "T1"), PlayableQueueItem("u2", "T2")),
                resumePlayback = false,
                config = testConfig(),
            )
            coordinator.applyPlaybackControl(PlaybackControlCommand.NEXT, testConfig())
            assertEquals(1, fakePlayer.currentMediaItemIndex)
            coordinator.applyPlaybackControl(PlaybackControlCommand.PREVIOUS, testConfig())
            assertEquals(0, fakePlayer.currentMediaItemIndex)
            coordinator.applyPlaybackControl(PlaybackControlCommand.STOP, testConfig())
            assertFalse(fakePlayer.isPlaying)
        }

    @Test
    fun `seekTo clamps skipToTrack ignores invalid index and sleep timer can be cancelled`() =
        runTest {
            val fakePlayer = FakePlayerGateway()
            val coordinator =
                PlaybackCoordinator(
                    scope = backgroundScope,
                    playerGateway = fakePlayer,
                    repository = repository,
                    volumeCapEnforcer = KidsVolumeCapEnforcer(null),
                    nowIsoProvider = { "2026-11-30T11:00:00Z" },
                )
            val queue =
                listOf(
                    PlayableQueueItem("content://doc/1", "Kapitel 1"),
                    PlayableQueueItem("content://doc/2", "Kapitel 2"),
                    PlayableQueueItem("content://doc/3", "Kapitel 3"),
                )
            coordinator.playQueue("map-9", "uid:E004", "Buch", queue, false, testConfig())
            assertEquals(listOf("Kapitel 1", "Kapitel 2", "Kapitel 3"), coordinator.uiState.value.queueTitles)

            coordinator.seekTo(500_000L)
            assertEquals(120_000L, fakePlayer.currentPositionMs)
            coordinator.seekTo(-5L)
            assertEquals(0L, fakePlayer.currentPositionMs)
            coordinator.seekTo(30_000L)
            assertEquals(30_000L, coordinator.uiState.value.positionMs)

            coordinator.skipToTrack(2)
            assertEquals(2, fakePlayer.currentMediaItemIndex)
            assertEquals(2, coordinator.uiState.value.currentTrackIndex)
            coordinator.skipToTrack(99)
            coordinator.skipToTrack(-1)
            assertEquals(2, coordinator.uiState.value.currentTrackIndex)

            coordinator.startSleepTimer(15, finishCurrentTrack = false)
            assertTrue(coordinator.uiState.value.sleepTimer.active)
            coordinator.cancelSleepTimer()
            assertFalse(coordinator.uiState.value.sleepTimer.active)
            coordinator.stop()
        }

    @Test
    fun `position ticker updates uiState every second while playing and stops on pause`() =
        runTest {
            val fakePlayer = FakePlayerGateway()
            val coordinator =
                PlaybackCoordinator(
                    scope = backgroundScope,
                    playerGateway = fakePlayer,
                    repository = repository,
                    volumeCapEnforcer = KidsVolumeCapEnforcer(null),
                    nowIsoProvider = { "2026-11-30T11:00:00Z" },
                )
            coordinator.playQueue(
                mappingId = "map-tick",
                tagKey = "uid:E004",
                title = "Ticker",
                items = listOf(PlayableQueueItem("content://doc/1", "Kapitel 1")),
                resumePlayback = false,
                config = testConfig(),
            )
            fakePlayer.currentPositionMs = 1_000L
            testScheduler.advanceTimeBy(1_100L)
            testScheduler.runCurrent()
            assertEquals(1_000L, coordinator.uiState.value.positionMs)

            coordinator.pause()
            coordinator.flushResume()
            fakePlayer.currentPositionMs = 9_999L
            testScheduler.advanceTimeBy(2_000L)
            testScheduler.runCurrent()
            // Must stay at 1_000L because ticker stopped on pause
            assertEquals(1_000L, coordinator.uiState.value.positionMs)
            coordinator.stop()
        }

    @Test
    fun `setPlaybackSpeed clamps to safe range and updates uiState`() =
        runTest {
            val fakePlayer = FakePlayerGateway()
            val coordinator =
                PlaybackCoordinator(
                    scope = backgroundScope,
                    playerGateway = fakePlayer,
                    repository = repository,
                    volumeCapEnforcer = KidsVolumeCapEnforcer(null),
                )
            coordinator.setPlaybackSpeed(1.25f)
            assertEquals(1.25f, fakePlayer.lastSpeed)
            assertEquals(1.25f, coordinator.uiState.value.playbackSpeed)

            coordinator.setPlaybackSpeed(9.0f)
            assertEquals(2.0f, fakePlayer.lastSpeed)
            coordinator.setPlaybackSpeed(0.1f)
            assertEquals(0.5f, fakePlayer.lastSpeed)
        }
}
