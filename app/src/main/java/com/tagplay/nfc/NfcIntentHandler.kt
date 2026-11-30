package com.tagplay.nfc

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import androidx.core.content.IntentCompat
import com.tagplay.domain.config.NfcConfig
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.nfc.NfcTagNormalizer
import com.tagplay.domain.nfc.NormalizedNfcTag

/**
 * Extracts passive NFC tags from ACTION_TECH_DISCOVERED / ACTION_TAG_DISCOVERED intents
 * type-safely via IntentCompat and consumes intent extras to guarantee that screen rotations
 * or Activity recreations NEVER trigger a second scan.
 */
class NfcIntentHandler(
    private val normalizer: NfcTagNormalizer,
) {
    fun isNfcDiscoveryIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action in NFC_DISCOVERY_ACTIONS
    }

    fun consumeIntent(
        intent: Intent?,
        nfcConfig: NfcConfig,
    ): DomainResult<NormalizedNfcTag>? {
        if (intent == null || !isNfcDiscoveryIntent(intent)) {
            return null
        }
        if (intent.getBooleanExtra(EXTRA_TAGPLAY_CONSUMED, false)) {
            return null
        }

        val tag = IntentCompat.getParcelableExtra(intent, NfcAdapter.EXTRA_TAG, Tag::class.java)
        val rawId = tag?.id ?: intent.getByteArrayExtra(NfcAdapter.EXTRA_ID)
        val techList = tag?.techList?.toList().orEmpty()

        // Mark intent as consumed and strip NFC extras immediately to prevent duplicate handling on rotation
        intent.putExtra(EXTRA_TAGPLAY_CONSUMED, true)
        intent.removeExtra(NfcAdapter.EXTRA_TAG)
        intent.removeExtra(NfcAdapter.EXTRA_ID)
        intent.removeExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)

        if (rawId == null || rawId.isEmpty()) {
            return Result.Err(
                TagPlayError.of(TagPlayErrorCode.ERR_NFC_TAG_LOST, "NFC intent contained no tag UID"),
            )
        }

        return normalizer.normalizeForAssignment(
            rawBytes = rawId,
            techList = techList,
            isRawAndroidBytes = true,
            rejectRandomUid08 = nfcConfig.rejectRandomUid08,
        )
    }

    companion object {
        const val EXTRA_TAGPLAY_CONSUMED = "com.tagplay.extra.NFC_INTENT_CONSUMED"

        private val NFC_DISCOVERY_ACTIONS =
            setOf(
                NfcAdapter.ACTION_TECH_DISCOVERED,
                "android.nfc.action.TAG_DISCOVERED",
                NfcAdapter.ACTION_NDEF_DISCOVERED,
            )
    }
}
