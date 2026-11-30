package com.tagplay.nfc

import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.nfc.NfcTagNormalizer
import com.tagplay.domain.nfc.NormalizedNfcTag

data class SimulatedTagPreset(
    val id: String,
    val displayName: String,
    val rawHex: String,
    val techList: List<String>,
    val isRawAndroidBytes: Boolean = true,
)

/**
 * Debug-only NFC Tag Simulator (enabled via config/env.dev.json -> features.enableTagSimulator)
 * allowing full end-to-end verification of all 5 NFC hardware archetypes without physical tags.
 */
class DebugTagSimulator(
    private val normalizer: NfcTagNormalizer,
    private val onEvent: (NfcScanEvent) -> Unit,
) {
    fun simulatePreset(
        preset: SimulatedTagPreset,
        config: EffectiveAppConfig,
    ): DomainResult<NormalizedNfcTag> =
        simulateHex(
            rawHex = preset.rawHex,
            techList = preset.techList,
            isRawAndroidBytes = preset.isRawAndroidBytes,
            config = config,
        )

    fun simulateHex(
        rawHex: String,
        techList: List<String>,
        isRawAndroidBytes: Boolean = true,
        config: EffectiveAppConfig,
    ): DomainResult<NormalizedNfcTag> {
        if (!config.features.enableTagSimulator) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_NFC_UNSUPPORTED,
                    "Tag simulator is disabled in current build configuration",
                ),
            )
        }
        val result =
            normalizer.normalizeHexForAssignment(
                hexInput = rawHex,
                techList = techList,
                isRawAndroidBytes = isRawAndroidBytes,
                rejectRandomUid08 = config.settings.nfc.rejectRandomUid08,
            )
        when (result) {
            is Result.Ok -> onEvent(NfcScanEvent.TagDiscovered(result.value, NfcScanSource.DEBUG_SIMULATOR))
            is Result.Err -> onEvent(NfcScanEvent.ScanError(result.error, NfcScanSource.DEBUG_SIMULATOR))
        }
        return result
    }

    fun simulateTagRemoved(tagKey: String?) {
        onEvent(NfcScanEvent.TagRemoved(tagKey))
    }

    companion object {
        val DEFAULT_PRESETS: List<SimulatedTagPreset> =
            listOf(
                SimulatedTagPreset(
                    id = "ntag215",
                    displayName = "NTAG215 Sticker",
                    rawHex = "04:85:C8:5A:40:2B:80",
                    techList = listOf(NfcTagNormalizer.TECH_NFC_A, NfcTagNormalizer.TECH_NDEF),
                ),
                SimulatedTagPreset(
                    id = "tonie_slix_l",
                    displayName = "Tonie ICODE SLIX-L (LSB NfcV)",
                    rawHex = "E7:21:01:35:32:03:04:E0",
                    techList = listOf(NfcTagNormalizer.TECH_NFC_V),
                ),
                SimulatedTagPreset(
                    id = "hotel_mifare",
                    displayName = "Hotel MIFARE Classic",
                    rawHex = "1A:2B:3C:4D",
                    techList = listOf(NfcTagNormalizer.TECH_NFC_A, NfcTagNormalizer.TECH_MIFARE_CLASSIC),
                ),
                SimulatedTagPreset(
                    id = "emv_random_08",
                    displayName = "Kreditkarte Random-UID (08)",
                    rawHex = "08:A1:B2:C3",
                    techList = listOf(NfcTagNormalizer.TECH_NFC_A, NfcTagNormalizer.TECH_ISO_DEP),
                ),
                SimulatedTagPreset(
                    id = "static_7byte_08",
                    displayName = "7-Byte UID mit Praefix 08",
                    rawHex = "08:11:22:33:44:55:66",
                    techList = listOf(NfcTagNormalizer.TECH_NFC_A),
                ),
            )
    }
}
