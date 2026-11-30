package com.tagplay.nfc

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import com.tagplay.domain.config.NfcConfig

/** Outcome of a scan as perceived by the user. */
enum class NfcFeedbackKind { ACCEPTED, REJECTED }

/** Sound profiles accepted in `nfc.feedbackSoundProfile`; unknown values behave like [SILENT]. */
object NfcSoundProfile {
    const val SILENT = "silent"
    const val GENTLE = "gentle"
    const val CLICK = "click"
}

/** Platform abstraction so the feedback policy is unit-testable without hardware. */
interface NfcFeedbackGateway {
    /** Vibrates with alternating off/on [pattern] (ms, first entry = initial delay). Must never throw. */
    fun vibrate(pattern: LongArray)

    /** Plays the short tone for [profile] and [kind]. Must never throw. */
    fun playTone(
        profile: String,
        kind: NfcFeedbackKind,
    )
}

/**
 * Applies `nfc.vibrateOnScan` and `nfc.feedbackSoundProfile`: one short pulse for an accepted tag,
 * a distinct double pulse for a rejected one (e.g. ERR_NFC_RANDOM_UID).
 */
class NfcFeedbackController(
    private val gateway: NfcFeedbackGateway,
) {
    fun signal(
        kind: NfcFeedbackKind,
        config: NfcConfig,
    ) {
        if (config.vibrateOnScan) {
            gateway.vibrate(if (kind == NfcFeedbackKind.ACCEPTED) ACCEPT_PATTERN else REJECT_PATTERN)
        }
        val profile = config.feedbackSoundProfile
        if (profile == NfcSoundProfile.GENTLE || profile == NfcSoundProfile.CLICK) {
            gateway.playTone(profile, kind)
        }
    }

    companion object {
        val ACCEPT_PATTERN = longArrayOf(0L, 40L)
        val REJECT_PATTERN = longArrayOf(0L, 60L, 80L, 60L)
    }
}

/** Android implementation; swallows every platform failure (no vibrator, audio busy, ...). */
class AndroidNfcFeedbackGateway(
    private val context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) : NfcFeedbackGateway {
    override fun vibrate(pattern: LongArray) {
        runCatching {
            val vibrator = context.getSystemService(Vibrator::class.java)
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, NO_REPEAT))
            }
        }
    }

    override fun playTone(
        profile: String,
        kind: NfcFeedbackKind,
    ) {
        runCatching {
            val accepted = kind == NfcFeedbackKind.ACCEPTED
            val tone =
                when {
                    profile == NfcSoundProfile.CLICK && accepted -> ToneGenerator.TONE_PROP_BEEP
                    profile == NfcSoundProfile.CLICK -> ToneGenerator.TONE_PROP_BEEP2
                    accepted -> ToneGenerator.TONE_PROP_ACK
                    else -> ToneGenerator.TONE_PROP_NACK
                }
            val generator = ToneGenerator(AudioManager.STREAM_MUSIC, TONE_VOLUME_PERCENT)
            generator.startTone(tone, TONE_DURATION_MS)
            mainHandler.postDelayed({ generator.release() }, TONE_RELEASE_DELAY_MS)
        }
    }

    private companion object {
        const val NO_REPEAT = -1
        const val TONE_VOLUME_PERCENT = 40
        const val TONE_DURATION_MS = 150
        const val TONE_RELEASE_DELAY_MS = 600L
    }
}
