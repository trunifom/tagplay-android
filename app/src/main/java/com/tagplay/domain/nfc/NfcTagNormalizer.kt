package com.tagplay.domain.nfc

import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.serialization.Serializable

@Serializable
enum class NfcTechHint {
    NFC_A_NTAG,
    NFC_A_MIFARE_CLASSIC,
    NFC_A_GENERIC,
    ISO_15693_SLIX_L,
    ISO_15693_GENERIC,
    ISO_DEP_SMARTCARD,
    NFC_B,
    NFC_F,
    UNKNOWN,
}

data class NormalizedNfcTag(
    val tagKey: String,
    val rawHex: String,
    val msbHex: String,
    val lsbHex: String,
    val byteLength: Int,
    val isRandomUid: Boolean,
    val techHint: NfcTechHint,
    val techList: List<String>,
)

/**
 * Canonical NFC UID normalizer implementing the shared v1 contract:
 * - ISO-15693 (android.nfc.tech.NfcV) raw Android bytes are reversed to MSB-first (Tonie SLIX-L: E00403...).
 * - Separators (:, -, whitespace) are stripped, uppercase hex is enforced, prefixed with "uid:".
 * - Exact 4-byte UIDs starting with "08" are flagged as Random UIDs and rejected for assignment
 *   with ERR_NFC_RANDOM_UID; 7-byte UIDs starting with "08" are explicitly allowed.
 */
class NfcTagNormalizer(
    private val profile: NfcProfileConfig = NfcProfileConfig(),
) {
    fun inspect(
        rawBytes: ByteArray,
        techList: List<String>,
        isRawAndroidBytes: Boolean = true,
    ): DomainResult<NormalizedNfcTag> {
        if (rawBytes.size !in MIN_UID_BYTES..MAX_UID_BYTES) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_NFC_TAG_LOST,
                    "Invalid UID byte length: ${rawBytes.size} (expected $MIN_UID_BYTES..$MAX_UID_BYTES)",
                ),
            )
        }

        val rawHex = rawBytes.toUpperHex()
        val shouldReverse =
            isRawAndroidBytes &&
                profile.iso15693ReverseByteOrderOnAndroid &&
                techList.contains(TECH_NFC_V)

        val msbBytes = if (shouldReverse) rawBytes.reversedArray() else rawBytes
        val lsbBytes = msbBytes.reversedArray()

        val msbHex = msbBytes.toUpperHex()
        val lsbHex = lsbBytes.toUpperHex()

        val isRandomUid =
            msbBytes.size == profile.randomUidByteLength &&
                msbHex.startsWith(profile.randomUidPrefixHex.uppercase())

        val techHint = detectTechHint(msbHex, techList)

        return Result.Ok(
            NormalizedNfcTag(
                tagKey = "uid:$msbHex",
                rawHex = rawHex,
                msbHex = msbHex,
                lsbHex = lsbHex,
                byteLength = msbBytes.size,
                isRandomUid = isRandomUid,
                techHint = techHint,
                techList = techList,
            ),
        )
    }

    fun inspectHex(
        hexInput: String,
        techList: List<String>,
        isRawAndroidBytes: Boolean,
    ): DomainResult<NormalizedNfcTag> {
        val bytes =
            parseHexString(hexInput) ?: return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_NFC_TAG_LOST,
                    "Invalid NFC UID hex input: '$hexInput'",
                ),
            )
        return inspect(bytes, techList, isRawAndroidBytes)
    }

    fun normalizeForAssignment(
        rawBytes: ByteArray,
        techList: List<String>,
        isRawAndroidBytes: Boolean = true,
        rejectRandomUid08: Boolean = true,
    ): DomainResult<NormalizedNfcTag> =
        when (val inspected = inspect(rawBytes, techList, isRawAndroidBytes)) {
            is Result.Err -> inspected
            is Result.Ok -> enforceRandomUidPolicy(inspected.value, rejectRandomUid08)
        }

    fun normalizeHexForAssignment(
        hexInput: String,
        techList: List<String>,
        isRawAndroidBytes: Boolean,
        rejectRandomUid08: Boolean = true,
    ): DomainResult<NormalizedNfcTag> =
        when (val inspected = inspectHex(hexInput, techList, isRawAndroidBytes)) {
            is Result.Err -> inspected
            is Result.Ok -> enforceRandomUidPolicy(inspected.value, rejectRandomUid08)
        }

    private fun enforceRandomUidPolicy(
        tag: NormalizedNfcTag,
        rejectRandomUid08: Boolean,
    ): DomainResult<NormalizedNfcTag> =
        if (rejectRandomUid08 && tag.isRandomUid) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_NFC_RANDOM_UID,
                    "4-byte Random UID (${tag.tagKey}) cannot be permanently assigned",
                ),
            )
        } else {
            Result.Ok(tag)
        }

    private fun detectTechHint(
        msbHex: String,
        techList: List<String>,
    ): NfcTechHint =
        when {
            techList.contains(TECH_NFC_V) -> {
                if (msbHex.startsWith(profile.tonieSlixLPrefixHex.uppercase())) {
                    NfcTechHint.ISO_15693_SLIX_L
                } else {
                    NfcTechHint.ISO_15693_GENERIC
                }
            }

            techList.contains(TECH_MIFARE_CLASSIC) -> {
                NfcTechHint.NFC_A_MIFARE_CLASSIC
            }

            techList.contains(TECH_ISO_DEP) -> {
                NfcTechHint.ISO_DEP_SMARTCARD
            }

            techList.contains(TECH_NFC_A) &&
                (techList.contains(TECH_NDEF) || techList.contains(TECH_MIFARE_ULTRALIGHT)) -> {
                NfcTechHint.NFC_A_NTAG
            }

            techList.contains(TECH_NFC_A) -> {
                NfcTechHint.NFC_A_GENERIC
            }

            techList.contains(TECH_NFC_B) -> {
                NfcTechHint.NFC_B
            }

            techList.contains(TECH_NFC_F) -> {
                NfcTechHint.NFC_F
            }

            else -> {
                NfcTechHint.UNKNOWN
            }
        }

    companion object {
        const val TECH_NFC_A = "android.nfc.tech.NfcA"
        const val TECH_NFC_B = "android.nfc.tech.NfcB"
        const val TECH_NFC_F = "android.nfc.tech.NfcF"
        const val TECH_NFC_V = "android.nfc.tech.NfcV"
        const val TECH_NDEF = "android.nfc.tech.Ndef"
        const val TECH_ISO_DEP = "android.nfc.tech.IsoDep"
        const val TECH_MIFARE_CLASSIC = "android.nfc.tech.MifareClassic"
        const val TECH_MIFARE_ULTRALIGHT = "android.nfc.tech.MifareUltralight"

        private const val MIN_UID_BYTES = 4
        private const val MAX_UID_BYTES = 10
        private const val HEX_RADIX = 16
        private const val HEX_CHARS_PER_BYTE = 2
        private const val NIBBLE_SHIFT = 4
        private const val NIBBLE_MASK = 0x0F
        private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()

        fun parseHexString(input: String): ByteArray? {
            val cleaned =
                input
                    .replace(":", "")
                    .replace("-", "")
                    .replace(" ", "")
                    .trim()
                    .uppercase()
            if (cleaned.isEmpty() || cleaned.length % HEX_CHARS_PER_BYTE != 0 || !cleaned.all { it in HEX_DIGITS }) {
                return null
            }
            return ByteArray(cleaned.length / HEX_CHARS_PER_BYTE) { index ->
                val hi = cleaned[index * HEX_CHARS_PER_BYTE].digitToInt(HEX_RADIX)
                val lo = cleaned[index * HEX_CHARS_PER_BYTE + 1].digitToInt(HEX_RADIX)
                ((hi shl NIBBLE_SHIFT) or lo).toByte()
            }
        }

        private fun ByteArray.toUpperHex(): String {
            val chars = CharArray(size * HEX_CHARS_PER_BYTE)
            for (i in indices) {
                val unsigned = this[i].toInt() and 0xFF
                chars[i * HEX_CHARS_PER_BYTE] = HEX_DIGITS[unsigned ushr NIBBLE_SHIFT]
                chars[i * HEX_CHARS_PER_BYTE + 1] = HEX_DIGITS[unsigned and NIBBLE_MASK]
            }
            return String(chars)
        }
    }
}
