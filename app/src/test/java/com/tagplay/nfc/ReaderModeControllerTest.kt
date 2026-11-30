package com.tagplay.nfc

import android.app.Activity
import android.nfc.NfcAdapter
import android.os.Bundle
import com.tagplay.domain.config.NfcConfig
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.nfc.NfcTagNormalizer
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReaderModeControllerTest {
    private class FakeNfcGateway(
        var supported: Boolean = true,
        var enabled: Boolean = true,
        var throwSecurityOnEnable: Boolean = false,
    ) : NfcAdapterGateway {
        var capturedFlags: Int = 0
        var capturedExtras: Bundle? = null
        var enableCount: Int = 0
        var disableCount: Int = 0

        override fun isSupported(): Boolean = supported

        override fun isEnabled(): Boolean = enabled

        override fun enableReaderMode(
            activity: Activity,
            callback: NfcAdapter.ReaderCallback,
            flags: Int,
            extras: Bundle,
        ) {
            if (throwSecurityOnEnable) throw SecurityException("NFC denied")
            enableCount++
            capturedFlags = flags
            capturedExtras = extras
        }

        override fun disableReaderMode(activity: Activity) {
            disableCount++
        }
    }

    @Test
    fun `enables reader mode in onResume with configured flags and delay and disables in onPause`() {
        val gateway = FakeNfcGateway()
        val events = mutableListOf<NfcScanEvent>()
        val controller = ReaderModeController(gateway, NfcTagNormalizer(), onEvent = { events += it })
        val activity = mockk<Activity>(relaxed = true)
        val nfcConfig = NfcConfig(presenceCheckDelayMs = 450, suppressPlatformSound = true)

        assertIs<Result.Ok<Unit>>(controller.onResume(activity, nfcConfig))
        assertTrue(controller.isReaderModeActive)
        assertEquals(1, gateway.enableCount)
        assertTrue(
            gateway.capturedFlags and NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS != 0,
        )
        assertTrue(
            gateway.capturedFlags and NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK != 0,
        )
        assertEquals(450, gateway.capturedExtras?.getInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY))

        assertIs<Result.Ok<Unit>>(controller.onPause(activity))
        assertFalse(controller.isReaderModeActive)
        assertEquals(1, gateway.disableCount)
    }

    @Test
    fun `handles unsupported disabled and security errors cleanly`() {
        val activity = mockk<Activity>(relaxed = true)
        val unsupported = ReaderModeController(FakeNfcGateway(supported = false), NfcTagNormalizer(), {})
        assertEquals(
            TagPlayErrorCode.ERR_NFC_UNSUPPORTED,
            unsupported.onResume(activity, NfcConfig()).errorOrNull()?.code,
        )

        val disabled = ReaderModeController(FakeNfcGateway(enabled = false), NfcTagNormalizer(), {})
        assertEquals(TagPlayErrorCode.ERR_NFC_DISABLED, disabled.onResume(activity, NfcConfig()).errorOrNull()?.code)

        val denied =
            ReaderModeController(FakeNfcGateway(throwSecurityOnEnable = true), NfcTagNormalizer(), {})
        assertEquals(
            TagPlayErrorCode.ERR_NFC_PERMISSION_DENIED,
            denied.onResume(activity, NfcConfig()).errorOrNull()?.code,
        )
    }

    @Test
    fun `reverses NfcV Tonie UID blocks 4-byte 08 random UID and emits native tag lost`() {
        val events = mutableListOf<NfcScanEvent>()
        val controller = ReaderModeController(FakeNfcGateway(), NfcTagNormalizer(), onEvent = { events += it })

        // Tonie ICODE SLIX-L raw LSB-first bytes
        val tonieBytes = byteArrayOf(0xE7.toByte(), 0x21, 0x01, 0x35, 0x32, 0x03, 0x04, 0xE0.toByte())
        controller.handleDiscoveredTag(tonieBytes, listOf(NfcTagNormalizer.TECH_NFC_V))
        val tonieEvent = assertIs<NfcScanEvent.TagDiscovered>(events.last())
        assertEquals("uid:E0040332350121E7", tonieEvent.tag.tagKey)

        // Native onTagLost uses last discovered key
        controller.handleNativeTagLost(tag = null)
        val lostEvent = assertIs<NfcScanEvent.TagRemoved>(events.last())
        assertEquals("uid:E0040332350121E7", lostEvent.tagKey)

        // EMV 4-byte 08 random UID blocked
        val randomBytes = byteArrayOf(0x08, 0xA1.toByte(), 0xB2.toByte(), 0xC3.toByte())
        controller.handleDiscoveredTag(randomBytes, listOf(NfcTagNormalizer.TECH_NFC_A, NfcTagNormalizer.TECH_ISO_DEP))
        val errEvent = assertIs<NfcScanEvent.ScanError>(events.last())
        assertEquals(TagPlayErrorCode.ERR_NFC_RANDOM_UID, errEvent.error.code)
    }
}
