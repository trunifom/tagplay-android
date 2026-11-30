package com.tagplay.ui.advanced

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.tagplay.data.db.SafRootEntity
import com.tagplay.data.db.ScanHistoryEntity
import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.TagAction
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.nfc.NfcTagNormalizer
import com.tagplay.domain.nfc.NfcTechHint
import com.tagplay.domain.nfc.NormalizedNfcTag
import com.tagplay.domain.relink.RelinkStatus
import com.tagplay.media.PlaybackUiState
import com.tagplay.nfc.NfcAvailability
import com.tagplay.nfc.NfcTagIntentStatus
import com.tagplay.ui.theme.TagPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class AdvancedModeUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun renderAdvancedScreen(callbacks: AdvancedUiCallbacks = AdvancedUiCallbacks()) {
        val cfg =
            EffectiveAppConfig(
                settings = AppSettingsConfig(),
                themes = UiThemesConfig(),
                features = FeatureFlagsConfig(enableTagSimulator = true),
                nfcProfile = NfcProfileConfig(),
                overriddenPaths = setOf("ui.theme"),
            )
        val inspectedTag =
            NormalizedNfcTag(
                tagKey = "uid:E0040332350121E7",
                rawHex = "E7210135320304E0",
                msbHex = "E0040332350121E7",
                lsbHex = "E7210135320304E0",
                byteLength = 8,
                isRandomUid = false,
                techHint = NfcTechHint.ISO_15693_SLIX_L,
                techList = listOf(NfcTagNormalizer.TECH_NFC_V),
            )
        composeRule.setContent {
            TagPlayTheme(config = cfg) {
                AdvancedModeScreen(
                    config = cfg,
                    nfcAvailability = NfcAvailability.AVAILABLE,
                    tagIntentStatus = NfcTagIntentStatus.ALLOWED,
                    playbackState = PlaybackUiState(title = "Pumuckl Folge 1", isPlaying = true),
                    bannerError = TagPlayError.of(TagPlayErrorCode.ERR_NFC_RANDOM_UID, "uid:08A1B2C3"),
                    lastInspectedTag = inspectedTag,
                    mappings = sampleMappings(),
                    history =
                        listOf(
                            ScanHistoryEntity(
                                id = 1L,
                                tagKey = "uid:E0040332350121E7",
                                labelSnapshot = "Pumuckl Folge 1",
                                outcome = "matched",
                                scannedAt = "2026-11-30T11:00:00Z",
                            ),
                        ),
                    safRoots = listOf(SafRootEntity("content://tree/1", "Hoerspiele", "2026-11-30", "2026-11-30", 12)),
                    diagnosticEventCount = 4,
                    callbacks = callbacks,
                )
            }
        }
    }

    private fun sampleMappings(): List<StoredTagMapping> =
        listOf(
            StoredTagMapping(
                mapping =
                    TagMapping(
                        id = "map-pumuckl",
                        tagKey = "uid:E0040332350121E7",
                        label = "Pumuckl Folge 1",
                        action = TagAction(type = TagActionType.LOCAL_AUDIO, relativePath = "Pumuckl/01.mp3"),
                        createdAt = "2026-11-30T10:00:00Z",
                        updatedAt = "2026-11-30T10:00:00Z",
                    ),
                relinkStatus = RelinkStatus.MISSING_FILE,
                playCount = 3,
                lastPlayedAt = "2026-11-30T11:00:00Z",
            ),
            StoredTagMapping(
                mapping =
                    TagMapping(
                        id = "map-bibi",
                        tagKey = "uid:0485C85A402B80",
                        label = "Bibi Blocksberg",
                        action = TagAction(type = TagActionType.YOUTUBE_VIDEO, videoId = "dQw4w9WgXcQ"),
                        createdAt = "2026-11-30T10:00:00Z",
                        updatedAt = "2026-11-30T10:00:00Z",
                    ),
                relinkStatus = RelinkStatus.LINKED,
                playCount = 1,
                lastPlayedAt = null,
            ),
        )

    @Test
    fun `start tab shows error banner mini controller and library tab filters search`() {
        var dismissedError = false
        var switchedToKids = false

        renderAdvancedScreen(
            AdvancedUiCallbacks(
                onDismissError = { dismissedError = true },
                onSwitchToKidsMode = { switchedToKids = true },
            ),
        )

        composeRule.onNodeWithTag(AdvancedModeTestTags.ERROR_BANNER).assertIsDisplayed()
        composeRule.onNodeWithText("Zufalls-UID blockiert (Kartenschutz)").assertIsDisplayed()
        composeRule.onNodeWithText("ERR_NFC_RANDOM_UID", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Schliessen").performClick()
        assertTrue(dismissedError)
        composeRule.onNodeWithTag(AdvancedModeTestTags.QUICK_STATS_ROW).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.MINI_CONTROLLER).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.SWITCH_TO_KIDS_BUTTON).performClick()
        assertTrue(switchedToKids)
        kotlin.test.assertEquals("02:05", formatDurationMmSs(125_000L))

        composeRule.onNodeWithTag(AdvancedModeTestTags.TAB_LIBRARY).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.RELINK_BANNER).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.mappingRow("map-pumuckl")).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.mappingRow("map-bibi")).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.LIBRARY_SEARCH_INPUT).performTextInput("Bibi")
        composeRule.onNodeWithTag(AdvancedModeTestTags.mappingRow("map-bibi")).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.mappingRow("map-pumuckl")).assertDoesNotExist()
    }

    @Test
    fun `inspector tab shows tag details and settings tab exposes override reset`() {
        var resetAllTriggered = false
        renderAdvancedScreen(AdvancedUiCallbacks(onResetAllSettings = { resetAllTriggered = true }))

        composeRule.onNodeWithTag(AdvancedModeTestTags.TAB_INSPECTOR).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.TAG_INSPECTOR_CARD).assertIsDisplayed()
        composeRule.onNodeWithText("MSB: E0040332350121E7").assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.TONIE_HELP_CARD).assertIsDisplayed()

        composeRule.onNodeWithTag(AdvancedModeTestTags.TAB_SETTINGS).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_OVERRIDDEN_BADGE).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_RESET_ALL).performClick()
        assertTrue(resetAllTriggered)
    }

    @Test
    fun `library supports sorting and enable toggle and inspector allows direct tag assignment`() {
        var toggledId: String? = null
        var assignedKey: String? = null
        renderAdvancedScreen(
            AdvancedUiCallbacks(
                onToggleMappingEnabled = { toggledId = it.mapping.id },
                onAssignInspectedTag = { assignedKey = it },
            ),
        )

        composeRule.onNodeWithTag(AdvancedModeTestTags.TAB_LIBRARY).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.librarySortChip("plays")).performClick()
        composeRule
            .onNodeWithTag(AdvancedModeTestTags.LIBRARY_LIST)
            .performScrollToNode(hasTestTag(AdvancedModeTestTags.mappingRow("map-pumuckl")))
        composeRule.onNodeWithTag(AdvancedModeTestTags.toggleMappingSwitch("map-pumuckl")).performClick()
        composeRule.waitForIdle()
        assertEquals("map-pumuckl", toggledId)

        composeRule.onNodeWithTag(AdvancedModeTestTags.TAB_INSPECTOR).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.INSPECTOR_ASSIGN_BUTTON).performClick()
        assertEquals("uid:E0040332350121E7", assignedKey)
    }

    @Test
    fun `tapping a history entry opens assignment for its tagKey`() {
        var assignedKey: String? = null
        renderAdvancedScreen(AdvancedUiCallbacks(onAssignInspectedTag = { assignedKey = it }))

        composeRule.onNodeWithTag(AdvancedModeTestTags.TAB_INSPECTOR).performClick()
        composeRule
            .onNodeWithTag(AdvancedModeTestTags.INSPECTOR_LIST)
            .performScrollToNode(hasTestTag(AdvancedModeTestTags.historyEntry(1L)))
        composeRule.onNodeWithTag(AdvancedModeTestTags.historyEntry(1L)).performClick()
        assertEquals("uid:E0040332350121E7", assignedKey)
    }
}
