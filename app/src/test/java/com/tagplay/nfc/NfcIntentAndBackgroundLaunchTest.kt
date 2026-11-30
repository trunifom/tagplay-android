package com.tagplay.nfc

import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import androidx.test.core.app.ApplicationProvider
import com.tagplay.domain.config.NfcConfig
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.nfc.NfcTagNormalizer
import com.tagplay.domain.nfc.NormalizedNfcTag
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NfcIntentAndBackgroundLaunchTest {
    @Test
    fun `consumes NFC intent once and prevents duplicate scan on screen rotation`() {
        val handler = NfcIntentHandler(NfcTagNormalizer())
        val intent =
            Intent(NfcAdapter.ACTION_TECH_DISCOVERED).apply {
                putExtra(NfcAdapter.EXTRA_ID, byteArrayOf(0x1A, 0x2B, 0x3C, 0x4D))
            }

        val first = handler.consumeIntent(intent, NfcConfig())
        val tag = assertIs<Result.Ok<NormalizedNfcTag>>(first).value
        assertEquals("uid:1A2B3C4D", tag.tagKey)

        // Second call (e.g., Activity recreation after screen rotation) must return null
        val second = handler.consumeIntent(intent, NfcConfig())
        assertNull(second)
        assertFalse(intent.hasExtra(NfcAdapter.EXTRA_ID))
    }

    @Test
    fun `rejects 4-byte 08 random UID from background intent and ignores non-NFC intents`() {
        val handler = NfcIntentHandler(NfcTagNormalizer())
        assertNull(handler.consumeIntent(Intent(Intent.ACTION_MAIN), NfcConfig()))

        val randomIntent =
            Intent(NfcAdapter.ACTION_TECH_DISCOVERED).apply {
                putExtra(NfcAdapter.EXTRA_ID, byteArrayOf(0x08, 0x11, 0x22, 0x33))
            }
        val result = handler.consumeIntent(randomIntent, NfcConfig(rejectRandomUid08 = true))
        assertEquals(TagPlayErrorCode.ERR_NFC_RANDOM_UID, result?.errorOrNull()?.code)
    }

    @Test
    fun `toggles background launch alias at runtime and checks Android 16 tag intent status`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mockAdapter = mockk<NfcAdapter>(relaxed = true)

        val managerPre16 =
            NfcBackgroundLaunchManager(
                context = context,
                adapterProvider = { mockAdapter },
                sdkIntProvider = { 35 },
            )
        assertEquals(NfcTagIntentStatus.NOT_APPLICABLE, managerPre16.checkTagIntentAllowance().getOrNull())

        val manager16Allowed =
            NfcBackgroundLaunchManager(
                context = context,
                adapterProvider = { mockAdapter },
                sdkIntProvider = { 36 },
                tagIntentAllowedProvider = { true },
            )
        assertEquals(NfcTagIntentStatus.ALLOWED, manager16Allowed.checkTagIntentAllowance().getOrNull())

        val manager16Blocked =
            NfcBackgroundLaunchManager(
                context = context,
                adapterProvider = { mockAdapter },
                sdkIntProvider = { 36 },
                tagIntentAllowedProvider = { false },
            )
        assertEquals(
            TagPlayErrorCode.ERR_NFC_INTENT_BLOCKED_OS,
            manager16Blocked.checkTagIntentAllowance().errorOrNull()?.code,
        )

        assertIs<Result.Ok<Boolean>>(managerPre16.setAliasEnabled(false))
        assertFalse(managerPre16.isAliasEnabled())

        assertIs<Result.Ok<Boolean>>(managerPre16.setAliasEnabled(true))
        assertTrue(managerPre16.isAliasEnabled())

        val settingsIntent = managerPre16.createTagIntentPreferenceSettingsIntent()
        assertEquals(NfcBackgroundLaunchManager.ACTION_CHANGE_TAG_INTENT_PREFERENCE, settingsIntent.action)
    }
}
