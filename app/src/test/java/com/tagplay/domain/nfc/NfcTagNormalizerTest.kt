package com.tagplay.domain.nfc

import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NfcTagNormalizerTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class NfcFixturesFile(
        val cases: List<NfcFixtureCase>,
    )

    @Serializable
    private data class NfcFixtureCase(
        val name: String,
        val input: String,
        val techList: List<String>,
        val isRawAndroidBytes: Boolean,
        val expectedTagKey: String,
        val expectedRandomUid: Boolean,
        val expectedTechHint: String? = null,
        val expectedError: String? = null,
    )

    private fun loadNormalizer(): NfcTagNormalizer {
        val profileFile = resolveRepoFile("config/nfc.profiles.json")
        val profile = json.decodeFromString(NfcProfileConfig.serializer(), profileFile.readText())
        return NfcTagNormalizer(profile)
    }

    @Test
    fun `passes all shared nfc-uids fixtures`() {
        val normalizer = loadNormalizer()
        val fixturesFile = resolveRepoFile("test-fixtures/nfc-uids.fixtures.json")
        val fixtures = json.decodeFromString(NfcFixturesFile.serializer(), fixturesFile.readText())

        assertTrue(fixtures.cases.isNotEmpty())
        for (case in fixtures.cases) {
            val inspected = normalizer.inspectHex(case.input, case.techList, case.isRawAndroidBytes)
            val tag = assertIs<Result.Ok<NormalizedNfcTag>>(inspected, "Inspect failed for: ${case.name}").value

            assertEquals(case.expectedTagKey, tag.tagKey, "tagKey mismatch for: ${case.name}")
            assertEquals(case.expectedRandomUid, tag.isRandomUid, "randomUid mismatch for: ${case.name}")
            if (case.expectedTechHint != null) {
                assertEquals(case.expectedTechHint, tag.techHint.name, "techHint mismatch for: ${case.name}")
            }

            val assignment = normalizer.normalizeHexForAssignment(case.input, case.techList, case.isRawAndroidBytes)
            if (case.expectedError != null) {
                val err = assertIs<Result.Err<*>>(assignment, "Expected error for: ${case.name}")
                assertEquals(case.expectedError, (err.error as com.tagplay.domain.error.TagPlayError).code.name)
            } else {
                val ok = assertIs<Result.Ok<NormalizedNfcTag>>(assignment, "Assignment failed for: ${case.name}")
                assertEquals(case.expectedTagKey, ok.value.tagKey)
            }
        }
    }

    @Test
    fun `raw byte array normalization reverses NfcV and preserves raw and lsb hex`() {
        val normalizer = loadNormalizer()
        val rawTonieBytes = byteArrayOf(0xE7.toByte(), 0x21, 0x01, 0x35, 0x32, 0x03, 0x04, 0xE0.toByte())

        val result = normalizer.normalizeForAssignment(rawTonieBytes, listOf(NfcTagNormalizer.TECH_NFC_V))
        val tag = assertIs<Result.Ok<NormalizedNfcTag>>(result).value

        assertEquals("uid:E0040332350121E7", tag.tagKey)
        assertEquals("E7210135320304E0", tag.rawHex)
        assertEquals("E0040332350121E7", tag.msbHex)
        assertEquals("E7210135320304E0", tag.lsbHex)
        assertEquals(8, tag.byteLength)
        assertEquals(NfcTechHint.ISO_15693_SLIX_L, tag.techHint)
    }

    @Test
    fun `random uid 08 policy can be toggled when disabled in config`() {
        val normalizer = loadNormalizer()
        val randomBytes = byteArrayOf(0x08, 0xA1.toByte(), 0xB2.toByte(), 0xC3.toByte())

        val rejected =
            normalizer.normalizeForAssignment(
                rawBytes = randomBytes,
                techList = listOf(NfcTagNormalizer.TECH_NFC_A, NfcTagNormalizer.TECH_ISO_DEP),
                rejectRandomUid08 = true,
            )
        assertEquals(TagPlayErrorCode.ERR_NFC_RANDOM_UID, rejected.errorOrNull()?.code)

        val allowed =
            normalizer.normalizeForAssignment(
                rawBytes = randomBytes,
                techList = listOf(NfcTagNormalizer.TECH_NFC_A, NfcTagNormalizer.TECH_ISO_DEP),
                rejectRandomUid08 = false,
            )
        val tag = assertIs<Result.Ok<NormalizedNfcTag>>(allowed).value
        assertTrue(tag.isRandomUid)
        assertEquals(NfcTechHint.ISO_DEP_SMARTCARD, tag.techHint)
    }

    @Test
    fun `rejects invalid hex strings and out-of-bounds byte lengths`() {
        val normalizer = loadNormalizer()

        assertEquals(
            TagPlayErrorCode.ERR_NFC_TAG_LOST,
            normalizer.inspectHex("", listOf(NfcTagNormalizer.TECH_NFC_A), true).errorOrNull()?.code,
        )
        assertEquals(
            TagPlayErrorCode.ERR_NFC_TAG_LOST,
            normalizer.inspectHex("04:AB:C", listOf(NfcTagNormalizer.TECH_NFC_A), true).errorOrNull()?.code,
        )
        assertEquals(
            TagPlayErrorCode.ERR_NFC_TAG_LOST,
            normalizer.inspectHex("ZZ:11:22:33", listOf(NfcTagNormalizer.TECH_NFC_A), true).errorOrNull()?.code,
        )
        assertEquals(
            TagPlayErrorCode.ERR_NFC_TAG_LOST,
            normalizer.normalizeForAssignment(byteArrayOf(0x01, 0x02, 0x03), emptyList()).errorOrNull()?.code,
        )
        assertEquals(
            TagPlayErrorCode.ERR_NFC_TAG_LOST,
            normalizer.inspect(ByteArray(11) { 0x01 }, emptyList()).errorOrNull()?.code,
        )
        assertEquals(
            TagPlayErrorCode.ERR_NFC_TAG_LOST,
            normalizer.normalizeHexForAssignment("INVALID", emptyList(), true).errorOrNull()?.code,
        )
    }

    @Test
    fun `detects all remaining tech hints cleanly`() {
        val normalizer = loadNormalizer()

        assertEquals(
            NfcTechHint.ISO_15693_GENERIC,
            normalizer.inspectHex("E007001122334455", listOf(NfcTagNormalizer.TECH_NFC_V), false).getOrNull()?.techHint,
        )
        assertEquals(
            NfcTechHint.NFC_A_NTAG,
            normalizer
                .inspectHex(
                    "04:11:22:33:44:55:66",
                    listOf(NfcTagNormalizer.TECH_NFC_A, NfcTagNormalizer.TECH_MIFARE_ULTRALIGHT),
                    true,
                ).getOrNull()
                ?.techHint,
        )
        assertEquals(
            NfcTechHint.NFC_A_GENERIC,
            normalizer.inspectHex("04:11:22:33", listOf(NfcTagNormalizer.TECH_NFC_A), true).getOrNull()?.techHint,
        )
        assertEquals(
            NfcTechHint.NFC_B,
            normalizer.inspectHex("11:22:33:44", listOf(NfcTagNormalizer.TECH_NFC_B), true).getOrNull()?.techHint,
        )
        assertEquals(
            NfcTechHint.NFC_F,
            normalizer
                .inspectHex(
                    "01:02:03:04:05:06:07:08",
                    listOf(NfcTagNormalizer.TECH_NFC_F),
                    true,
                ).getOrNull()
                ?.techHint,
        )
        assertEquals(
            NfcTechHint.UNKNOWN,
            normalizer.inspectHex("11 22 33 44", emptyList(), true).getOrNull()?.techHint,
        )
        assertFalse(
            normalizer
                .inspectHex("08:11:22:33:44:55:66", listOf(NfcTagNormalizer.TECH_NFC_A), true)
                .getOrNull()!!
                .isRandomUid,
        )
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.isFile }
    }
}
