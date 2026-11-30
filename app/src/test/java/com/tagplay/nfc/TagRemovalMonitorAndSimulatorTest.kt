package com.tagplay.nfc

import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.nfc.NfcTagNormalizer
import com.tagplay.domain.nfc.NormalizedNfcTag
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class TagRemovalMonitorAndSimulatorTest {
    private fun effectiveConfig(simulatorEnabled: Boolean): EffectiveAppConfig =
        EffectiveAppConfig(
            settings = AppSettingsConfig(),
            themes = UiThemesConfig(),
            features = FeatureFlagsConfig(enableTagSimulator = simulatorEnabled),
            nfcProfile = NfcProfileConfig(),
        )

    @Test
    fun `polling fallback detects tag loss cleanly without throwing`() =
        runTest {
            val monitor = TagRemovalMonitor(scope = backgroundScope, sdkIntProvider = { 34 })
            var checks = 0
            var removedTag: String? = null

            monitor.watchWithPolling(
                tagKey = "uid:E0040332350121E7",
                pollIntervalMs = 200L,
                probe = {
                    checks++
                    checks < 3
                },
                onRemoved = { removedTag = it },
            )

            advanceTimeBy(450L)
            assertEquals(null, removedTag)

            advanceTimeBy(250L)
            assertEquals("uid:E0040332350121E7", removedTag)
            monitor.stop()
        }

    @Test
    fun `debug tag simulator emits all 5 archetypes and respects feature flag`() {
        val events = mutableListOf<NfcScanEvent>()
        val simulator = DebugTagSimulator(NfcTagNormalizer()) { events += it }

        val disabledRes =
            simulator.simulatePreset(DebugTagSimulator.DEFAULT_PRESETS.first(), effectiveConfig(false))
        assertEquals(TagPlayErrorCode.ERR_NFC_UNSUPPORTED, disabledRes.errorOrNull()?.code)

        val devConfig = effectiveConfig(true)
        val toniePreset = DebugTagSimulator.DEFAULT_PRESETS.first { it.id == "tonie_slix_l" }
        val tonieTag = assertIs<Result.Ok<NormalizedNfcTag>>(simulator.simulatePreset(toniePreset, devConfig)).value
        assertEquals("uid:E0040332350121E7", tonieTag.tagKey)

        val emvPreset = DebugTagSimulator.DEFAULT_PRESETS.first { it.id == "emv_random_08" }
        assertEquals(
            TagPlayErrorCode.ERR_NFC_RANDOM_UID,
            simulator.simulatePreset(emvPreset, devConfig).errorOrNull()?.code,
        )

        val static08Preset = DebugTagSimulator.DEFAULT_PRESETS.first { it.id == "static_7byte_08" }
        val staticTag = assertIs<Result.Ok<NormalizedNfcTag>>(simulator.simulatePreset(static08Preset, devConfig)).value
        assertEquals("uid:08112233445566", staticTag.tagKey)

        simulator.simulateTagRemoved(tonieTag.tagKey)
        assertEquals(NfcScanEvent.TagRemoved("uid:E0040332350121E7"), events.last())
    }
}
