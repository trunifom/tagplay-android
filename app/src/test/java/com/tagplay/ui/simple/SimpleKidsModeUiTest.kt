package com.tagplay.ui.simple

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.AppThemeMode
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.KidsConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.ParentalGateType
import com.tagplay.domain.config.SimpleUiConfig
import com.tagplay.domain.config.UiConfig
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.TagAction
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkStatus
import com.tagplay.media.PlaybackUiState
import com.tagplay.ui.theme.TagPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SimpleKidsModeUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun kidsConfig(
        lockButtonsMode: Boolean = false,
        gateType: ParentalGateType = ParentalGateType.MATH_CHALLENGE,
    ): EffectiveAppConfig =
        EffectiveAppConfig(
            settings =
                AppSettingsConfig(
                    ui =
                        UiConfig(
                            mode = UiMode.SIMPLE,
                            theme = AppThemeMode.KIDS_VIBRANT,
                            simple = SimpleUiConfig(minTouchTargetDp = 72, buttonGapDp = 16, gridColumns = 2),
                        ),
                    kids =
                        KidsConfig(
                            parentalGateType = gateType,
                            lockButtonsMode = lockButtonsMode,
                            allowQuickTilesWithoutTag = true,
                        ),
                ),
            themes = UiThemesConfig(),
            features = FeatureFlagsConfig(),
            nfcProfile = NfcProfileConfig(),
        )

    private fun sampleMapping(): StoredTagMapping =
        StoredTagMapping(
            mapping =
                TagMapping(
                    id = "tile-1",
                    tagKey = "uid:E0040332350121E7",
                    label = "Pumuckl",
                    action = TagAction(type = TagActionType.LOCAL_AUDIO, relativePath = "Pumuckl/01.mp3"),
                    createdAt = "2026-11-30T10:00:00Z",
                    updatedAt = "2026-11-30T10:00:00Z",
                ),
            relinkStatus = RelinkStatus.LINKED,
            playCount = 0,
            lastPlayedAt = null,
        )

    @Test
    fun `enforces touch target sizes of at least 64 dp and hides technical UIDs in Simple Mode`() {
        val mapping = sampleMapping()
        composeRule.setContent {
            val cfg = kidsConfig()
            TagPlayTheme(config = cfg) {
                SimpleKidsModeScreen(
                    config = cfg,
                    playbackState = PlaybackUiState(activeMappingId = "tile-1", isPlaying = true, title = "Pumuckl"),
                    quickMappings = listOf(mapping),
                    onPlayPause = {},
                    onPrevious = {},
                    onNext = {},
                    onStop = {},
                    onQuickTileTap = {},
                    onUnlockToAdvanced = {},
                    onClearError = {},
                )
            }
        }

        val buttonsToVerify =
            listOf(
                SimpleModeTestTags.PLAY_PAUSE_BUTTON,
                SimpleModeTestTags.PREV_BUTTON,
                SimpleModeTestTags.NEXT_BUTTON,
                SimpleModeTestTags.STOP_BUTTON,
                SimpleModeTestTags.UNLOCK_BUTTON,
                SimpleModeTestTags.quickTile("tile-1"),
            )
        for (tag in buttonsToVerify) {
            composeRule
                .onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertIsEnabled()
                .assertHeightIsAtLeast(64.dp)
                .assertWidthIsAtLeast(64.dp)
        }

        // Technical UIDs must never appear in Kids Mode
        composeRule.onNodeWithText("uid:E0040332350121E7", substring = true).assertDoesNotExist()
    }

    @Test
    fun `toddler lock mode disables playback and tile buttons and shows child friendly error without codes`() {
        composeRule.setContent {
            val cfg = kidsConfig(lockButtonsMode = true)
            TagPlayTheme(config = cfg) {
                SimpleKidsModeScreen(
                    config = cfg,
                    playbackState =
                        PlaybackUiState(
                            lastError = TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND),
                        ),
                    quickMappings = listOf(sampleMapping()),
                    onPlayPause = {},
                    onPrevious = {},
                    onNext = {},
                    onStop = {},
                    onQuickTileTap = {},
                    onUnlockToAdvanced = {},
                    onClearError = {},
                )
            }
        }

        composeRule.onNodeWithTag(SimpleModeTestTags.LOCKED_BANNER).assertIsDisplayed()
        composeRule.onNodeWithTag(SimpleModeTestTags.PLAY_PAUSE_BUTTON).assertIsNotEnabled()
        composeRule.onNodeWithTag(SimpleModeTestTags.quickTile("tile-1")).assertIsNotEnabled()
        composeRule.onNodeWithTag(SimpleModeTestTags.KIDS_ERROR_CARD).assertIsDisplayed()
        composeRule.onNodeWithText("ERR_MEDIA_FILE_NOT_FOUND", substring = true).assertDoesNotExist()
    }

    @Test
    fun `parental gate math challenge blocks wrong answer and unlocks on correct answer`() {
        var unlocked = false
        composeRule.setContent {
            val cfg = kidsConfig(gateType = ParentalGateType.MATH_CHALLENGE)
            TagPlayTheme(config = cfg) {
                SimpleKidsModeScreen(
                    config = cfg,
                    playbackState = PlaybackUiState(),
                    quickMappings = emptyList(),
                    onPlayPause = {},
                    onPrevious = {},
                    onNext = {},
                    onStop = {},
                    onQuickTileTap = {},
                    onUnlockToAdvanced = { unlocked = true },
                    onClearError = {},
                    mathChallengeFactory = {
                        MathChallenge(
                            left = 12,
                            right = 7,
                            operatorSymbol = "+",
                            expectedAnswer = 19,
                        )
                    },
                )
            }
        }

        composeRule.onNodeWithTag(SimpleModeTestTags.UNLOCK_BUTTON).performClick()
        composeRule.onNodeWithTag(SimpleModeTestTags.PARENTAL_DIALOG).assertIsDisplayed()

        // Wrong answer must NOT unlock
        composeRule.onNodeWithTag(SimpleModeTestTags.PARENTAL_INPUT).performTextInput("10")
        composeRule.onNodeWithTag(SimpleModeTestTags.PARENTAL_SUBMIT).performClick()
        assertFalse(unlocked)
        composeRule.onNodeWithTag(SimpleModeTestTags.PARENTAL_ERROR).assertIsDisplayed()

        // Dismiss and re-open with clean input for correct answer
        composeRule.onNodeWithText("Abbrechen").performClick()
        composeRule.onNodeWithTag(SimpleModeTestTags.UNLOCK_BUTTON).performClick()
        composeRule.onNodeWithTag(SimpleModeTestTags.PARENTAL_INPUT).performTextInput("19")
        composeRule.onNodeWithTag(SimpleModeTestTags.PARENTAL_SUBMIT).performClick()
        assertTrue(unlocked)
    }

    @Test
    fun `parental gate engine hashes and verifies 4-digit PIN and hold duration securely`() {
        val hashResult = assertIs<Result.Ok<String>>(ParentalGateEngine.hashPin("4829"))
        assertFalse(hashResult.value.contains("4829"))
        assertIs<Result.Ok<Unit>>(ParentalGateEngine.verifyPin("4829", hashResult.value))
        assertEquals(
            TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED,
            ParentalGateEngine.verifyPin("0000", hashResult.value).errorOrNull()?.code,
        )
        assertEquals(
            TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
            ParentalGateEngine.hashPin("12").errorOrNull()?.code,
        )
        assertEquals(
            TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED,
            ParentalGateEngine.verifyHoldDuration(1_500L).errorOrNull()?.code,
        )
        assertIs<Result.Ok<Unit>>(ParentalGateEngine.verifyHoldDuration(3_000L))
    }

    @Test
    fun `shows moon while sleep timer runs and marks the playing tile`() {
        composeRule.setContent {
            val cfg = kidsConfig()
            TagPlayTheme(config = cfg) {
                SimpleKidsModeScreen(
                    config = cfg,
                    playbackState =
                        PlaybackUiState(
                            activeMappingId = "tile-1",
                            isPlaying = true,
                            sleepTimer = com.tagplay.media.SleepTimerState(active = true, remainingSeconds = 300),
                        ),
                    quickMappings = listOf(sampleMapping()),
                    onPlayPause = {},
                    onPrevious = {},
                    onNext = {},
                    onStop = {},
                    onQuickTileTap = {},
                    onUnlockToAdvanced = {},
                    onClearError = {},
                )
            }
        }
        composeRule.onNodeWithTag(SimpleModeTestTags.SLEEP_MOON).assertIsDisplayed()
        composeRule.onNodeWithText("▶", useUnmergedTree = true).assertExists()
        // No countdown digits or technical codes for children
        composeRule.onNodeWithText("300", substring = true).assertDoesNotExist()
    }

    @Test
    fun `shows pulsing nfc badge only when nfc is active`() {
        composeRule.setContent {
            val cfg = kidsConfig()
            TagPlayTheme(config = cfg) {
                SimpleKidsModeScreen(
                    config = cfg,
                    playbackState = PlaybackUiState(),
                    quickMappings = emptyList(),
                    onPlayPause = {},
                    onPrevious = {},
                    onNext = {},
                    onStop = {},
                    onQuickTileTap = {},
                    onUnlockToAdvanced = {},
                    onClearError = {},
                    isNfcActive = true,
                )
            }
        }
        composeRule.onNodeWithTag(SimpleModeTestTags.NFC_PULSE_BADGE).assertIsDisplayed()
    }
}
