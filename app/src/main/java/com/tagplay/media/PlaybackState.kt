package com.tagplay.media

import com.tagplay.domain.error.TagPlayError

data class SleepTimerState(
    val active: Boolean = false,
    val remainingSeconds: Int = 0,
    val finishCurrentTrack: Boolean = true,
    val awaitingTrackEnd: Boolean = false,
)

data class PlaybackUiState(
    val activeMappingId: String? = null,
    val activeTagKey: String? = null,
    val title: String = "",
    val isPlaying: Boolean = false,
    val isVideo: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val currentTrackIndex: Int = 0,
    val trackCount: Int = 0,
    /** Display titles of the active queue (chapters/tracks), used by the full-screen player. */
    val queueTitles: List<String> = emptyList(),
    val playbackSpeed: Float = 1.0f,
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val lastError: TagPlayError? = null,
)

data class PlayableQueueItem(
    val uri: String,
    val title: String,
    val isVideo: Boolean = false,
)

/**
 * Clean abstraction over Media3 Player / MediaController so playback state, resume,
 * sleep timer, and error paths are 100% deterministic in unit & Turbine tests.
 */
interface MediaPlayerGateway {
    val isPlaying: Boolean
    val currentPositionMs: Long
    val durationMs: Long
    val currentMediaItemIndex: Int
    val mediaItemCount: Int

    fun setQueueAndPlay(
        items: List<PlayableQueueItem>,
        startIndex: Int = 0,
        startPositionMs: Long = 0L,
    )

    fun play()

    fun pause()

    fun stop()

    fun seekTo(positionMs: Long)

    /** Jumps to the start of the queue item at [index]; out-of-range indices are ignored. */
    fun seekToItem(index: Int)

    fun seekToNext()

    fun seekToPrevious()

    fun setVolume(volume: Float)

    fun setPlaybackSpeed(speed: Float)
}
