package com.tagplay.nfc

import com.tagplay.domain.config.NfcConfig
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NfcFeedbackControllerTest {
    private class FakeGateway : NfcFeedbackGateway {
        val patterns = mutableListOf<LongArray>()
        val tones = mutableListOf<Pair<String, NfcFeedbackKind>>()

        override fun vibrate(pattern: LongArray) {
            patterns += pattern
        }

        override fun playTone(
            profile: String,
            kind: NfcFeedbackKind,
        ) {
            tones += profile to kind
        }
    }

    @Test
    fun `accepted scan vibrates once and plays gentle tone by default`() {
        val gw = FakeGateway()
        NfcFeedbackController(gw).signal(NfcFeedbackKind.ACCEPTED, NfcConfig())
        assertContentEquals(NfcFeedbackController.ACCEPT_PATTERN, gw.patterns.single())
        assertEquals(listOf(NfcSoundProfile.GENTLE to NfcFeedbackKind.ACCEPTED), gw.tones)
    }

    @Test
    fun `rejected scan uses distinct double pulse and click profile`() {
        val gw = FakeGateway()
        NfcFeedbackController(gw).signal(
            NfcFeedbackKind.REJECTED,
            NfcConfig(feedbackSoundProfile = NfcSoundProfile.CLICK),
        )
        assertContentEquals(NfcFeedbackController.REJECT_PATTERN, gw.patterns.single())
        assertTrue(NfcFeedbackController.REJECT_PATTERN.size > NfcFeedbackController.ACCEPT_PATTERN.size)
        assertEquals(listOf(NfcSoundProfile.CLICK to NfcFeedbackKind.REJECTED), gw.tones)
    }

    @Test
    fun `silent profile and disabled vibration produce no feedback`() {
        val gw = FakeGateway()
        NfcFeedbackController(gw).signal(
            NfcFeedbackKind.ACCEPTED,
            NfcConfig(vibrateOnScan = false, feedbackSoundProfile = NfcSoundProfile.SILENT),
        )
        assertTrue(gw.patterns.isEmpty() && gw.tones.isEmpty())
    }

    @Test
    fun `unknown sound profile is treated as silent`() {
        val gw = FakeGateway()
        NfcFeedbackController(gw).signal(
            NfcFeedbackKind.ACCEPTED,
            NfcConfig(vibrateOnScan = false, feedbackSoundProfile = "loud"),
        )
        assertTrue(gw.tones.isEmpty())
    }
}
