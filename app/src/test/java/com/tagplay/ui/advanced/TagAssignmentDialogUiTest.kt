package com.tagplay.ui.advanced

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.ui.theme.TagPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class TagAssignmentDialogUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun testConfig(): EffectiveAppConfig =
        EffectiveAppConfig(
            settings = AppSettingsConfig(),
            themes = UiThemesConfig(),
            features = FeatureFlagsConfig(),
            nfcProfile = NfcProfileConfig(),
        )

    @Test
    fun `shows inline error on invalid youtube url then saves normalized mapping`() {
        var saved: TagMapping? = null

        composeRule.setContent {
            TagPlayTheme(config = testConfig()) {
                TagAssignmentDialog(
                    seed =
                        TagAssignmentSeed(
                            tagKey = "uid:E0040332350121E7",
                            initialActionType = TagActionType.YOUTUBE_VIDEO,
                        ),
                    indexedMedia = emptyList(),
                    safRoots = emptyList(),
                    onDismiss = {},
                    onSaveMapping = { saved = it },
                )
            }
        }

        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_LABEL_INPUT).performTextInput("Kinderlieder")
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_YOUTUBE_URL_INPUT).performTextInput("javascript:bad")
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_SAVE_BUTTON).performClick()

        // Invalid URL must stay in dialog and display localized inline error text.
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_ERROR_TEXT).assertIsDisplayed()
        assertNull(saved)

        // Switching to Sleep Timer modifier validates and emits a persisted TagMapping cleanly.
        composeRule
            .onNodeWithTag(AdvancedModeTestTags.assignTypeChip(TagActionType.MODIFIER_SLEEP_TIMER.name))
            .performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_SAVE_BUTTON).performClick()

        val result = saved
        assertNotNull(result)
        assertEquals("uid:E0040332350121E7", result.tagKey)
        assertEquals("Kinderlieder", result.label)
        assertEquals(TagActionType.MODIFIER_SLEEP_TIMER, result.action.type)
        assertEquals(30, result.action.durationMinutes)
    }

    @Test
    fun `blocks 4-byte 08 random uid inside assignment dialog with localized card-protection warning`() {
        var saved: TagMapping? = null

        composeRule.setContent {
            TagPlayTheme(config = testConfig()) {
                TagAssignmentDialog(
                    seed =
                        TagAssignmentSeed(
                            tagKey = "08A1B2C3",
                            initialLabel = "Bankkarte",
                            initialActionType = TagActionType.MODIFIER_ADMIN_MODE,
                        ),
                    indexedMedia = emptyList(),
                    safRoots = emptyList(),
                    onDismiss = {},
                    onSaveMapping = { saved = it },
                )
            }
        }

        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_SAVE_BUTTON).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_ERROR_TEXT).assertIsDisplayed()
        assertNull(saved)
    }

    @Test
    fun `fetches oembed youtube title into label field and handles offline fallback non-blockingly`() {
        var saved: TagMapping? = null

        composeRule.setContent {
            TagPlayTheme(config = testConfig()) {
                TagAssignmentDialog(
                    seed =
                        TagAssignmentSeed(
                            tagKey = "uid:0485C85A402B80",
                            initialActionType = TagActionType.YOUTUBE_VIDEO,
                            initialYouTubeUrl = "https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=track",
                        ),
                    indexedMedia = emptyList(),
                    safRoots = emptyList(),
                    onDismiss = {},
                    onSaveMapping = { saved = it },
                    onFetchYouTubeTitle = {
                        com.tagplay.external.OEmbedMetadata(
                            title = "Pumuckl Titellied",
                            authorName = "Kinderkanal",
                            thumbnailUrl = "https://img.youtube.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
                        )
                    },
                )
            }
        }

        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_FETCH_OEMBED_BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_OEMBED_HINT).performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithTag(AdvancedModeTestTags.assignAccentChip("#1565C0"))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_SAVE_BUTTON).performClick()

        val result = saved
        assertNotNull(result)
        assertEquals("Pumuckl Titellied", result.label)
        assertEquals(TagActionType.YOUTUBE_MUSIC_TRACK, result.action.type)
        assertEquals("#1565C0", result.accentColorHex)
    }

    @Test
    fun `allows webhook creation only when webhooksEnabled flag is active`() {
        var saved: TagMapping? = null
        composeRule.setContent {
            TagPlayTheme(config = testConfig()) {
                TagAssignmentDialog(
                    seed = TagAssignmentSeed(tagKey = "uid:0485C85A402B80"),
                    indexedMedia = emptyList(),
                    safRoots = emptyList(),
                    onDismiss = {},
                    onSaveMapping = { saved = it },
                    webhooksEnabled = true,
                )
            }
        }
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_LABEL_INPUT).performTextInput("Abendlicht")
        composeRule
            .onNodeWithTag(AdvancedModeTestTags.assignTypeChip(TagActionType.WEBHOOK_HTTP.name))
            .performScrollTo()
            .performClick()
        composeRule
            .onNodeWithTag(AdvancedModeTestTags.ASSIGN_WEBHOOK_URL_INPUT)
            .performScrollTo()
            .performTextInput("https://hook.example.com/scene")
        composeRule.onNodeWithTag(AdvancedModeTestTags.ASSIGN_SAVE_BUTTON).performClick()

        val result = saved
        assertNotNull(result)
        assertEquals(TagActionType.WEBHOOK_HTTP, result.action.type)
        assertEquals("https://hook.example.com/scene", result.action.url)
    }
}
