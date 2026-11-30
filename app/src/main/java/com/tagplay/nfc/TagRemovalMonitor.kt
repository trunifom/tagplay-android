package com.tagplay.nfc

import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Passive tag presence probe abstraction for API 30-36 fallback polling.
 * Implementations MUST NEVER send EMV APDUs (only passive tech presence checks).
 */
fun interface TagPresenceProbe {
    fun isTagStillPresent(): Boolean
}

/**
 * Monitors physical tag removal:
 * - On Android 17 (API 37+): handled natively by ReaderCallback.onTagLost(Tag).
 * - On Android 11-16 (API 30-36): uses NfcAdapter.ignore(..., OnTagRemovedListener, ...)
 *   when available, or passive coroutine presence polling until tag loss.
 */
class TagRemovalMonitor(
    private val scope: CoroutineScope,
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
) {
    private var pollingJob: Job? = null

    fun watchWithAdapterIgnore(
        adapter: NfcAdapter?,
        tag: Tag,
        tagKey: String,
        debounceMs: Int,
        onRemoved: (String) -> Unit,
    ): Boolean {
        if (sdkIntProvider() >= ReaderModeController.API_ANDROID_17) {
            // Handled natively via ReaderCallback.onTagLost on Android 17+
            return true
        }
        val nfcAdapter = adapter ?: return false
        return try {
            nfcAdapter.ignore(
                tag,
                debounceMs,
                NfcAdapter.OnTagRemovedListener { onRemoved(tagKey) },
                Handler(Looper.getMainLooper()),
            )
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }

    fun watchWithPolling(
        tagKey: String,
        pollIntervalMs: Long,
        probe: TagPresenceProbe,
        onRemoved: (String) -> Unit,
    ) {
        stop()
        pollingJob =
            scope.launch {
                while (isActive) {
                    delay(pollIntervalMs)
                    val stillPresent =
                        try {
                            probe.isTagStillPresent()
                        } catch (_: IllegalStateException) {
                            false
                        }
                    if (!stillPresent) {
                        onRemoved(tagKey)
                        break
                    }
                }
            }
    }

    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
    }
}
