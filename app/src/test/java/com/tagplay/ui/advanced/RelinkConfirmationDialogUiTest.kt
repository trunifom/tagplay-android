package com.tagplay.ui.advanced

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.model.TagAction
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkCandidate
import com.tagplay.domain.relink.RelinkStatus
import com.tagplay.ui.theme.TagPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class RelinkConfirmationDialogUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `renders ambiguous candidates with formatted sizes and emits selected candidate`() {
        val candidates =
            listOf(
                RelinkCandidate(
                    documentUri = "content://tree/1/doc/a",
                    rootTreeUri = "content://tree/1",
                    relativePath = "AlbumA/track.mp3",
                    fileName = "track.mp3",
                    fileSizeBytes = 2_097_152L,
                ),
                RelinkCandidate(
                    documentUri = "content://tree/2/doc/b",
                    rootTreeUri = "content://tree/2",
                    relativePath = "AlbumB/track.mp3",
                    fileName = "track.mp3",
                    fileSizeBytes = 4_096L,
                ),
            )
        val stored =
            StoredTagMapping(
                mapping =
                    TagMapping(
                        id = "map-ambig",
                        tagKey = "uid:E0040332350121E7",
                        label = "Mein Hoerspiel",
                        action = TagAction(type = TagActionType.LOCAL_AUDIO, relativePath = "Old/track.mp3"),
                        createdAt = "2026-11-30T10:00:00Z",
                        updatedAt = "2026-11-30T10:00:00Z",
                    ),
                relinkStatus = RelinkStatus.NEEDS_CONFIRMATION,
                playCount = 0,
                lastPlayedAt = null,
                relinkCandidates = candidates,
            )

        var selected: RelinkCandidate? = null
        val cfg = EffectiveAppConfig(AppSettingsConfig(), UiThemesConfig(), FeatureFlagsConfig(), NfcProfileConfig())

        composeRule.setContent {
            TagPlayTheme(config = cfg) {
                RelinkConfirmationDialog(
                    stored = stored,
                    onSelectCandidate = { selected = it },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(AdvancedModeTestTags.RELINK_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText("AlbumA/track.mp3").assertIsDisplayed()
        composeRule.onNodeWithText("AlbumB/track.mp3").assertIsDisplayed()
        composeRule.onNodeWithTag(AdvancedModeTestTags.relinkCandidateSelect(1)).performClick()

        assertEquals(candidates[1], selected)
        assertEquals("Ordner / unbekannte Groesse", formatCandidateSize(0L))
        assertEquals("512 B", formatCandidateSize(512L))
    }
}
