package com.tagplay.nfc

import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.nfc.NormalizedNfcTag

enum class NfcScanSource {
    READER_MODE,
    BACKGROUND_INTENT,
    DEBUG_SIMULATOR,
}

enum class NfcAvailability {
    AVAILABLE,
    DISABLED,
    UNSUPPORTED,
}

enum class NfcTagIntentStatus {
    ALLOWED,
    BLOCKED_BY_OS,
    NOT_APPLICABLE,
}

sealed interface NfcScanEvent {
    data class TagDiscovered(
        val tag: NormalizedNfcTag,
        val source: NfcScanSource,
    ) : NfcScanEvent

    data class TagRemoved(
        val tagKey: String?,
    ) : NfcScanEvent

    data class ScanError(
        val error: TagPlayError,
        val source: NfcScanSource,
    ) : NfcScanEvent
}
