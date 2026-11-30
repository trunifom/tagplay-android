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
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.ui.simple.ParentalGateEngine
import com.tagplay.ui.theme.TagPlayTheme
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class AdvancedSettingsTabUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun testConfig(overriddenPaths: Set<String> = emptySet()): EffectiveAppConfig =
        EffectiveAppConfig(
            settings = AppSettingsConfig(),
            themes = UiThemesConfig(),
            features = FeatureFlagsConfig(enableDiagnosticLogExport = true),
            nfcProfile = NfcProfileConfig(),
            overriddenPaths = overriddenPaths,
        )

    @Test
    fun `updates theme chip and triggers single setting reset and full reset`() {
        val updates = mutableListOf<Pair<String, JsonElement>>()
        val resetKeys = mutableListOf<String>()
        var resetAllCalled = false

        composeRule.setContent {
            val cfg = testConfig(overriddenPaths = setOf("ui.theme"))
            TagPlayTheme(config = cfg) {
                AdvancedSettingsTab(
                    config = cfg,
                    safRoots = listOf(SafRootEntity("content://tree/1", "Hoerspiele", "2026-11-30", "2026-11-30", 5)),
                    diagnosticEventCount = 3,
                    onUpdateSetting = { path, value -> updates += path to value },
                    onResetSetting = { path -> resetKeys += path },
                    onResetCategory = {},
                    onResetAll = { resetAllCalled = true },
                    onAddSafFolder = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onExportDiagnostics = {},
                    onSwitchToKidsMode = {},
                )
            }
        }

        composeRule.onNodeWithTag(AdvancedModeTestTags.settingChip("ui.theme", "dark")).performClick()
        assertEquals("ui.theme" to JsonPrimitive("dark"), updates.last())

        composeRule.onNodeWithTag(AdvancedModeTestTags.settingResetButton("ui.theme")).performClick()
        assertEquals(listOf("ui.theme"), resetKeys)

        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_RESET_ALL).performClick()
        assertTrue(resetAllCalled)
    }

    @Test
    fun `parental pin setup dialog rejects invalid input and persists salted sha256 hash`() {
        val updates = mutableListOf<Pair<String, JsonElement>>()

        composeRule.setContent {
            val cfg = testConfig()
            TagPlayTheme(config = cfg) {
                AdvancedSettingsTab(
                    config = cfg,
                    safRoots = emptyList(),
                    diagnosticEventCount = 0,
                    onUpdateSetting = { path, value -> updates += path to value },
                    onResetSetting = {},
                    onResetCategory = {},
                    onResetAll = {},
                    onAddSafFolder = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onExportDiagnostics = {},
                    onSwitchToKidsMode = {},
                )
            }
        }

        composeRule
            .onNodeWithTag(AdvancedModeTestTags.SETTINGS_LIST)
            .performScrollToNode(hasTestTag(AdvancedModeTestTags.SETTINGS_SET_PIN_BUTTON))
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_SET_PIN_BUTTON).performClick()
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_PIN_DIALOG).assertIsDisplayed()

        // Invalid 2-digit PIN must show validation error and emit no config updates.
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_PIN_INPUT).performTextInput("12")
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_PIN_SAVE).performClick()
        composeRule.onNodeWithText("Bitte genau 4 Ziffern (0–9) eingeben.").assertIsDisplayed()
        assertTrue(updates.isEmpty())

        // Append two more digits to reach valid 4-digit PIN "1234".
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_PIN_INPUT).performTextInput("34")
        composeRule.onNodeWithTag(AdvancedModeTestTags.SETTINGS_PIN_SAVE).performClick()

        val savedHash = (updates.first { it.first == "kids.pinHash" }.second as JsonPrimitive).content
        assertNotEquals("1234", savedHash)
        assertTrue(ParentalGateEngine.verifyPin("1234", savedHash).isOk)
        assertTrue(updates.any { it == ("kids.parentalGateType" to JsonPrimitive("pin")) })
    }

    @Test
    fun `allows switching debug log level after scrolling to diagnostics section`() {
        val updates = mutableListOf<Pair<String, JsonElement>>()

        composeRule.setContent {
            val cfg = testConfig()
            TagPlayTheme(config = cfg) {
                AdvancedSettingsTab(
                    config = cfg,
                    safRoots = emptyList(),
                    diagnosticEventCount = 12,
                    onUpdateSetting = { path, value -> updates += path to value },
                    onResetSetting = {},
                    onResetCategory = {},
                    onResetAll = {},
                    onAddSafFolder = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onExportDiagnostics = {},
                    onSwitchToKidsMode = {},
                )
            }
        }

        val debugChipTag = AdvancedModeTestTags.settingChip("debug.logLevel", "debug")
        composeRule
            .onNodeWithTag(AdvancedModeTestTags.SETTINGS_LIST)
            .performScrollToNode(hasTestTag(debugChipTag))
        composeRule.onNodeWithTag(debugChipTag).performClick()

        assertEquals("debug.logLevel" to JsonPrimitive("debug"), updates.last())
    }
}
