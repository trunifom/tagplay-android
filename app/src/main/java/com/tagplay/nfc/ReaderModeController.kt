package com.tagplay.nfc

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import com.tagplay.domain.config.NfcConfig
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.nfc.NfcTagNormalizer

/**
 * Abstraction over Android NfcAdapter so ReaderModeController is 100% unit-testable
 * without physical NFC hardware.
 */
interface NfcAdapterGateway {
    fun isSupported(): Boolean

    fun isEnabled(): Boolean

    fun enableReaderMode(
        activity: Activity,
        callback: NfcAdapter.ReaderCallback,
        flags: Int,
        extras: Bundle,
    )

    fun disableReaderMode(activity: Activity)
}

class AndroidNfcAdapterGateway(
    private val adapterProvider: () -> NfcAdapter?,
) : NfcAdapterGateway {
    override fun isSupported(): Boolean = adapterProvider() != null

    override fun isEnabled(): Boolean = adapterProvider()?.isEnabled == true

    override fun enableReaderMode(
        activity: Activity,
        callback: NfcAdapter.ReaderCallback,
        flags: Int,
        extras: Bundle,
    ) {
        adapterProvider()?.enableReaderMode(activity, callback, flags, extras)
    }

    override fun disableReaderMode(activity: Activity) {
        adapterProvider()?.disableReaderMode(activity)
    }
}

/**
 * Foreground NFC reader mode controller:
 * - Strictly enabled in onResume() and disabled in onPause() across all screens.
 * - Passive read-only UID reading (NEVER writes to tags, NEVER sends EMV APDUs).
 * - Uses native ReaderCallback.onTagLost on Android 17 (API 37+) and delegates to
 *   TagRemovalMonitor on API 30-36.
 */
class ReaderModeController(
    private val adapterGateway: NfcAdapterGateway,
    private val normalizer: NfcTagNormalizer,
    private val onEvent: (NfcScanEvent) -> Unit,
    private val onRawTagDiscovered: ((Tag, String) -> Unit)? = null,
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
) {
    private var active: Boolean = false
    private var currentConfig: NfcConfig = NfcConfig()
    private var lastDiscoveredTagKey: String? = null

    val isReaderModeActive: Boolean
        get() = active

    fun availability(): NfcAvailability =
        when {
            !adapterGateway.isSupported() -> NfcAvailability.UNSUPPORTED
            !adapterGateway.isEnabled() -> NfcAvailability.DISABLED
            else -> NfcAvailability.AVAILABLE
        }

    fun onResume(
        activity: Activity,
        nfcConfig: NfcConfig,
    ): DomainResult<Unit> {
        currentConfig = nfcConfig
        return when (availability()) {
            NfcAvailability.UNSUPPORTED -> {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_UNSUPPORTED, "Device has no NFC adapter"))
            }

            NfcAvailability.DISABLED -> {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_DISABLED, "NFC is disabled in system settings"))
            }

            NfcAvailability.AVAILABLE -> {
                enableSafely(activity, nfcConfig)
            }
        }
    }

    fun onPause(activity: Activity): DomainResult<Unit> {
        if (!active) {
            return Result.Ok(Unit)
        }
        return try {
            adapterGateway.disableReaderMode(activity)
            active = false
            Result.Ok(Unit)
        } catch (ex: SecurityException) {
            active = false
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_PERMISSION_DENIED, ex.message))
        } catch (ex: IllegalStateException) {
            active = false
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_TAG_LOST, ex.message))
        }
    }

    fun buildReaderFlags(nfcConfig: NfcConfig): Int {
        var flags = BASE_READER_FLAGS
        if (nfcConfig.suppressPlatformSound) {
            flags = flags or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        }
        return flags
    }

    fun buildReaderExtras(nfcConfig: NfcConfig): Bundle =
        Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, nfcConfig.presenceCheckDelayMs)
        }

    internal fun handleDiscoveredTag(
        rawId: ByteArray?,
        techList: List<String>,
        tag: Tag? = null,
    ) {
        if (rawId == null || rawId.isEmpty()) {
            onEvent(
                NfcScanEvent.ScanError(
                    error = TagPlayError.of(TagPlayErrorCode.ERR_NFC_TAG_LOST, "Discovered NFC tag had empty UID"),
                    source = NfcScanSource.READER_MODE,
                ),
            )
            return
        }

        when (
            val normalized =
                normalizer.normalizeForAssignment(
                    rawBytes = rawId,
                    techList = techList,
                    isRawAndroidBytes = true,
                    rejectRandomUid08 = currentConfig.rejectRandomUid08,
                )
        ) {
            is Result.Ok -> {
                lastDiscoveredTagKey = normalized.value.tagKey
                onEvent(NfcScanEvent.TagDiscovered(normalized.value, NfcScanSource.READER_MODE))
                if (tag != null && sdkIntProvider() < API_ANDROID_17) {
                    onRawTagDiscovered?.invoke(tag, normalized.value.tagKey)
                }
            }

            is Result.Err -> {
                onEvent(NfcScanEvent.ScanError(normalized.error, NfcScanSource.READER_MODE))
            }
        }
    }

    internal fun handleNativeTagLost(tag: Tag?) {
        val lostKey =
            tag
                ?.let { t ->
                    normalizer.inspect(t.id ?: ByteArray(0), t.techList?.toList().orEmpty(), true).getOrNull()?.tagKey
                } ?: lastDiscoveredTagKey
        onEvent(NfcScanEvent.TagRemoved(lostKey))
    }

    private fun enableSafely(
        activity: Activity,
        nfcConfig: NfcConfig,
    ): DomainResult<Unit> =
        try {
            val callback =
                object : NfcAdapter.ReaderCallback {
                    override fun onTagDiscovered(tag: Tag?) {
                        handleDiscoveredTag(
                            rawId = tag?.id,
                            techList = tag?.techList?.toList().orEmpty(),
                            tag = tag,
                        )
                    }

                    override fun onTagLost(tag: Tag) {
                        handleNativeTagLost(tag)
                    }
                }
            adapterGateway.enableReaderMode(
                activity = activity,
                callback = callback,
                flags = buildReaderFlags(nfcConfig),
                extras = buildReaderExtras(nfcConfig),
            )
            active = true
            Result.Ok(Unit)
        } catch (ex: SecurityException) {
            active = false
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_PERMISSION_DENIED, ex.message))
        } catch (ex: IllegalStateException) {
            active = false
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_NFC_DISABLED, ex.message))
        }

    companion object {
        const val API_ANDROID_17 = 37

        const val BASE_READER_FLAGS: Int =
            NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_NFC_BARCODE or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
    }
}
