package com.tagplay.domain.nfc

import com.tagplay.domain.config.SameTagPolicy
import org.junit.Test
import kotlin.test.assertEquals

class TagScanDebouncerTest {
    @Test
    fun `debounces repeated scans of same tag inside window and applies policy afterwards`() {
        var nowMs = 10_000L
        val debouncer = TagScanDebouncer { nowMs }

        assertEquals(
            DebounceDecision.TRIGGER_NEW,
            debouncer.evaluate("uid:AABBCCDD", activeTagKey = null, debounceMs = 2000, SameTagPolicy.TOGGLE_PAUSE),
        )

        nowMs += 1999L
        assertEquals(
            DebounceDecision.DEBOUNCED,
            debouncer.evaluate(
                "uid:AABBCCDD",
                activeTagKey = "uid:AABBCCDD",
                debounceMs = 2000,
                SameTagPolicy.TOGGLE_PAUSE,
            ),
        )

        nowMs += 1L
        assertEquals(
            DebounceDecision.TOGGLE_PAUSE,
            debouncer.evaluate(
                "uid:AABBCCDD",
                activeTagKey = "uid:AABBCCDD",
                debounceMs = 2000,
                SameTagPolicy.TOGGLE_PAUSE,
            ),
        )

        nowMs += 2000L
        assertEquals(
            DebounceDecision.RESTART,
            debouncer.evaluate("uid:AABBCCDD", activeTagKey = "uid:AABBCCDD", debounceMs = 2000, SameTagPolicy.RESTART),
        )

        nowMs += 2000L
        assertEquals(
            DebounceDecision.IGNORED_BY_POLICY,
            debouncer.evaluate("uid:AABBCCDD", activeTagKey = "uid:AABBCCDD", debounceMs = 2000, SameTagPolicy.IGNORE),
        )
    }

    @Test
    fun `different tag triggers immediately even within debounce window and reset clears state`() {
        var nowMs = 5_000L
        val debouncer = TagScanDebouncer { nowMs }

        assertEquals(
            DebounceDecision.TRIGGER_NEW,
            debouncer.evaluate("uid:11111111", activeTagKey = null, debounceMs = 2000, SameTagPolicy.IGNORE),
        )

        nowMs += 250L
        assertEquals(
            DebounceDecision.TRIGGER_NEW,
            debouncer.evaluate("uid:22222222", activeTagKey = "uid:11111111", debounceMs = 2000, SameTagPolicy.IGNORE),
        )

        debouncer.reset()
        nowMs += 10L
        assertEquals(
            DebounceDecision.TRIGGER_NEW,
            debouncer.evaluate("uid:22222222", activeTagKey = null, debounceMs = 2000, SameTagPolicy.IGNORE),
        )
    }
}
