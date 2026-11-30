package com.tagplay.domain.nfc

import com.tagplay.domain.config.SameTagPolicy

enum class DebounceDecision {
    TRIGGER_NEW,
    DEBOUNCED,
    IGNORED_BY_POLICY,
    TOGGLE_PAUSE,
    RESTART,
}

/**
 * Debounces repeated NFC scans of the same tag within debounceMs and applies sameTagPolicy
 * once the debounce window has elapsed. Different tags always trigger immediately.
 */
class TagScanDebouncer(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private var lastTagKey: String? = null
    private var lastAcceptedTimestampMs: Long = Long.MIN_VALUE

    fun evaluate(
        tagKey: String,
        activeTagKey: String?,
        debounceMs: Int,
        sameTagPolicy: SameTagPolicy,
    ): DebounceDecision {
        val now = clockMs()
        val elapsedMs =
            if (lastAcceptedTimestampMs == Long.MIN_VALUE) {
                Long.MAX_VALUE
            } else {
                now - lastAcceptedTimestampMs
            }

        if (tagKey == lastTagKey && elapsedMs in 0 until debounceMs.toLong()) {
            return DebounceDecision.DEBOUNCED
        }

        lastTagKey = tagKey
        lastAcceptedTimestampMs = now

        return when {
            tagKey != activeTagKey -> DebounceDecision.TRIGGER_NEW
            sameTagPolicy == SameTagPolicy.IGNORE -> DebounceDecision.IGNORED_BY_POLICY
            sameTagPolicy == SameTagPolicy.TOGGLE_PAUSE -> DebounceDecision.TOGGLE_PAUSE
            else -> DebounceDecision.RESTART
        }
    }

    fun reset() {
        lastTagKey = null
        lastAcceptedTimestampMs = Long.MIN_VALUE
    }
}
