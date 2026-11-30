package com.tagplay.ui.advanced

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.LogLevel
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.diagnostics.DiagnosticLogEntry
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.ui.theme.TagPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class DiagnosticsLogDialogUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `filters diagnostic entries by log level and triggers clear and export callbacks`() {
        var cleared = false
        var exported = false
        val entries =
            listOf(
                DiagnosticLogEntry(
                    timestampMs = 1_764_500_000_000L,
                    level = LogLevel.INFO,
                    tag = "SHARE",
                    message = "Shared YouTube link ready",
                ),
                DiagnosticLogEntry(
                    timestampMs = 1_764_500_005_000L,
                    level = LogLevel.ERROR,
                    tag = "NFC",
                    message = "ERR_NFC_RANDOM_UID (uid:08A1B2C3)",
                    errorCode = TagPlayErrorCode.ERR_NFC_RANDOM_UID,
                ),
            )
        val cfg = EffectiveAppConfig(AppSettingsConfig(), UiThemesConfig(), FeatureFlagsConfig(), NfcProfileConfig())

        composeRule.setContent {
            TagPlayTheme(config = cfg) {
                DiagnosticsLogDialog(
                    entries = entries,
                    canExport = true,
                    onClear = { cleared = true },
                    onExport = { exported = true },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(AdvancedModeTestTags.DIAG_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText("Shared YouTube link ready").assertIsDisplayed()
        composeRule.onNodeWithText("ERR_NFC_RANDOM_UID (uid:08A1B2C3)").assertIsDisplayed()

        // Filter down to ERROR only -> INFO entry must disappear.
        composeRule.onNodeWithTag(AdvancedModeTestTags.diagFilterChip("error")).performClick()
        composeRule.onNodeWithText("ERR_NFC_RANDOM_UID (uid:08A1B2C3)").assertIsDisplayed()
        composeRule.onNodeWithText("Shared YouTube link ready").assertDoesNotExist()

        composeRule.onNodeWithTag(AdvancedModeTestTags.DIAG_CLEAR_BUTTON).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.DIAG_EXPORT_BUTTON).performClick()
        assertTrue(cleared)
        assertTrue(exported)
    }
}
