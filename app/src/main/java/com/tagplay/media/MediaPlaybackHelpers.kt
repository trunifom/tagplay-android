package com.tagplay.media

import android.app.Activity
import android.app.PictureInPictureParams
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import androidx.media3.common.PlaybackException
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlin.math.floor

/**
 * Enforces kids-mode volume ceiling (kids.maxVolumePercent, 10..100%) on Android STREAM_MUSIC.
 */
class KidsVolumeCapEnforcer(
    private val audioManager: AudioManager?,
) {
    fun computeMaxStreamVolume(
        deviceMaxVolume: Int,
        maxVolumePercent: Int,
    ): Int {
        val clampedPercent = maxVolumePercent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return floor(deviceMaxVolume * (clampedPercent / PERCENT_DIVISOR)).toInt().coerceIn(0, deviceMaxVolume)
    }

    fun enforceIfNeeded(
        kidsModeActive: Boolean,
        maxVolumePercent: Int,
    ): Boolean {
        val manager = audioManager ?: return false
        if (!kidsModeActive) return false

        val maxStream = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val currentStream = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val allowedMax = computeMaxStreamVolume(maxStream, maxVolumePercent)
        if (currentStream > allowedMax) {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, allowedMax, 0)
            return true
        }
        return false
    }

    fun adjustVolumeStep(
        delta: Int,
        kidsModeActive: Boolean,
        maxVolumePercent: Int,
    ) {
        val manager = audioManager ?: return
        val maxStream = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cap = if (kidsModeActive) computeMaxStreamVolume(maxStream, maxVolumePercent) else maxStream
        val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val target = (current + delta).coerceIn(0, cap)
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    companion object {
        private const val MIN_PERCENT = 10
        private const val MAX_PERCENT = 100
        private const val PERCENT_DIVISOR = 100.0
    }
}

/**
 * Maps Media3 PlaybackException error codes to canonical TagPlayError codes.
 */
object MediaErrorMapper {
    fun mapPlaybackException(exception: PlaybackException): TagPlayError =
        mapErrorCode(exception.errorCode, exception.message)

    fun mapErrorCode(
        errorCode: Int,
        detail: String?,
    ): TagPlayError =
        when (errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            -> {
                TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, detail)
            }

            PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> {
                TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_PERMISSION_REVOKED, detail)
            }

            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            -> {
                TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_CODEC_UNSUPPORTED, detail)
            }

            else -> {
                TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, "Media3 error=$errorCode: $detail")
            }
        }
}

/**
 * Helper for entering/configuring Android Picture-in-Picture mode during local video playback.
 */
object VideoPipHelper {
    private const val ASPECT_NUMERATOR = 16
    private const val ASPECT_DENOMINATOR = 9

    fun buildPipParams(
        autoEnterWhenPlayingVideo: Boolean,
        sourceRectHint: Rect? = null,
    ): PictureInPictureParams {
        val builder =
            PictureInPictureParams
                .Builder()
                .setAspectRatio(Rational(ASPECT_NUMERATOR, ASPECT_DENOMINATOR))
        if (sourceRectHint != null) {
            builder.setSourceRectHint(sourceRectHint)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterWhenPlayingVideo)
        }
        return builder.build()
    }

    fun enterPipIfVideoPlaying(
        activity: Activity,
        isVideoPlaying: Boolean,
    ): Boolean {
        if (!isVideoPlaying) return false
        return try {
            activity.enterPictureInPictureMode(buildPipParams(autoEnterWhenPlayingVideo = true))
        } catch (_: IllegalStateException) {
            false
        }
    }
}
