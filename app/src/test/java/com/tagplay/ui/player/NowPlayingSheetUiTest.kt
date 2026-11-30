package com.tagplay.ui.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tagplay.media.PlaybackUiState
import com.tagplay.media.SleepTimerState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class NowPlayingSheetUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val baseState =
        PlaybackUiState(
            title = "Pumuckl",
            isPlaying = true,
            positionMs = 65_000L,
            durationMs = 125_000L,
            currentTrackIndex = 1,
            trackCount = 3,
            queueTitles = listOf("Eins", "Zwei", "Drei"),
        )

    @Test
    fun `shows position label and routes transport chapter and sleep timer actions`() {
        val log = mutableListOf<String>()
        composeRule.setContent {
            NowPlayingSheet(
                state = baseState,
                player = null,
                defaultFinishTrack = true,
                actions =
                    NowPlayingActions(
                        onPlayPause = { log += "pp" },
                        onNext = { log += "next" },
                        onSkipToTrack = { log += "skip$it" },
                        onStartSleepTimer = { m, f -> log += "sleep$m/$f" },
                        onDismiss = { log += "close" },
                    ),
            )
        }
        composeRule.onNodeWithTag(NowPlayingTestTags.POSITION_LABEL).assertIsDisplayed()
        composeRule.onNodeWithTag(NowPlayingTestTags.PLAY_PAUSE).performClick()
        composeRule.onNodeWithTag(NowPlayingTestTags.NEXT).performClick()
        composeRule.onNodeWithTag(NowPlayingTestTags.sleepPreset(30)).performScrollTo().performClick()
        composeRule.onNodeWithTag(NowPlayingTestTags.SLEEP_FINISH_SWITCH).performScrollTo().performClick()
        composeRule.onNodeWithTag(NowPlayingTestTags.sleepPreset(15)).performScrollTo().performClick()
        composeRule.onNodeWithTag(NowPlayingTestTags.chapter(2)).performScrollTo().performClick()
        composeRule.onNodeWithTag(NowPlayingTestTags.CLOSE).performScrollTo().performClick()
        assertEquals(listOf("pp", "next", "sleep30/true", "sleep15/false", "skip2", "close"), log)
    }

    @Test
    fun `active sleep timer shows countdown and cancel button and video pip is hidden for audio`() {
        var cancelled = false
        composeRule.setContent {
            NowPlayingSheet(
                state = baseState.copy(sleepTimer = SleepTimerState(active = true, remainingSeconds = 600)),
                player = null,
                defaultFinishTrack = false,
                actions = NowPlayingActions(onCancelSleepTimer = { cancelled = true }),
            )
        }
        composeRule.onNodeWithTag(NowPlayingTestTags.SLEEP_ACTIVE_LABEL).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(NowPlayingTestTags.SLEEP_CANCEL).performScrollTo().performClick()
        assertEquals(true, cancelled)
        composeRule.onNodeWithTag(NowPlayingTestTags.PIP).assertDoesNotExist()
    }

    @Test
    fun `video state without connected player shows pip button but no surface`() {
        composeRule.setContent {
            NowPlayingSheet(
                state = baseState.copy(isVideo = true),
                player = null,
                defaultFinishTrack = true,
                actions = NowPlayingActions(),
            )
        }
        composeRule.onNodeWithTag(NowPlayingTestTags.PIP).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(NowPlayingTestTags.VIDEO_SURFACE).assertDoesNotExist()
    }

    @Test
    fun `speed chips route selected playback speed`() {
        var selectedSpeed = 1.0f
        composeRule.setContent {
            NowPlayingSheet(
                state = baseState,
                player = null,
                defaultFinishTrack = true,
                actions = NowPlayingActions(onSetPlaybackSpeed = { selectedSpeed = it }),
            )
        }
        composeRule.onNodeWithTag(NowPlayingTestTags.speedPreset(1.25f)).performScrollTo().performClick()
        assertEquals(1.25f, selectedSpeed)
    }
}
