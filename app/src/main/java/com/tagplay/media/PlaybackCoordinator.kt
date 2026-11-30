package com.tagplay.media

import com.tagplay.data.db.PlaybackResumeEntity
import com.tagplay.data.db.TagPlayRepository
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.PlaybackControlCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coordinates local media playback, Room resume persistence, sleep timer,
 * kids-mode volume capping, and typed playback error propagation.
 */
class PlaybackCoordinator(
    private val scope: CoroutineScope,
    private val playerGateway: MediaPlayerGateway,
    private val repository: TagPlayRepository,
    private val volumeCapEnforcer: KidsVolumeCapEnforcer,
    private val nowIsoProvider: () -> String = {
        java.time.Instant
            .now()
            .toString()
    },
) {
    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    val sleepTimerController =
        SleepTimerController(scope) {
            pause()
        }

    private var resumeSaverJob: Job? = null
    private var positionTickerJob: Job? = null
    private var persistJob: Job? = null
    private var currentQueue: List<PlayableQueueItem> = emptyList()

    init {
        scope.launch {
            sleepTimerController.state.collect { timerState ->
                _uiState.value = _uiState.value.copy(sleepTimer = timerState)
            }
        }
    }

    suspend fun playQueue(
        mappingId: String,
        tagKey: String,
        title: String,
        items: List<PlayableQueueItem>,
        resumePlayback: Boolean,
        config: EffectiveAppConfig,
    ): DomainResult<Unit> {
        if (items.isEmpty()) {
            val error = TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, "Empty media queue for $mappingId")
            onPlaybackError(error)
            return Result.Err(error)
        }

        val kidsMode = config.settings.ui.mode == UiMode.SIMPLE
        volumeCapEnforcer.enforceIfNeeded(kidsMode, config.settings.kids.maxVolumePercent)

        var startIndex = 0
        var startPositionMs = 0L
        if (resumePlayback) {
            val saved = repository.getPlaybackResume(mappingId).getOrNull()
            if (saved != null && saved.positionMs > 0L) {
                startIndex = saved.trackIndex.coerceIn(0, items.lastIndex)
                startPositionMs = saved.positionMs
            }
        }

        currentQueue = items
        playerGateway.setQueueAndPlay(items, startIndex, startPositionMs)
        _uiState.value =
            _uiState.value.copy(
                activeMappingId = mappingId,
                activeTagKey = tagKey,
                title = title,
                isPlaying = true,
                isVideo = items[startIndex].isVideo,
                positionMs = startPositionMs,
                currentTrackIndex = startIndex,
                trackCount = items.size,
                queueTitles = items.map { it.title },
                lastError = null,
            )

        startPeriodicResumeSaving(mappingId, config.settings.media.resumeSaveIntervalSec)
        positionTickerJob = launchPositionTicker(scope, positionTickerJob, playerGateway, _uiState, MS_PER_SECOND)
        return Result.Ok(Unit)
    }

    fun togglePlayPause() {
        if (playerGateway.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        playerGateway.play()
        _uiState.value = _uiState.value.copy(isPlaying = true, lastError = null)
        positionTickerJob = launchPositionTicker(scope, positionTickerJob, playerGateway, _uiState, MS_PER_SECOND)
    }

    fun pause() {
        positionTickerJob?.cancel()
        positionTickerJob = null
        playerGateway.pause()
        _uiState.value = _uiState.value.copy(isPlaying = false, positionMs = playerGateway.currentPositionMs)
        persistResumeAsync()
    }

    suspend fun flushResume() {
        persistJob?.join()
        val mappingId = _uiState.value.activeMappingId ?: return
        saveCurrentResume(mappingId)
    }

    fun stop() {
        persistResumeAsync()
        resumeSaverJob?.cancel()
        resumeSaverJob = null
        positionTickerJob?.cancel()
        positionTickerJob = null
        sleepTimerController.cancel()
        playerGateway.stop()
        currentQueue = emptyList()
        _uiState.value = PlaybackUiState()
    }

    fun seekRelative(deltaSeconds: Int) {
        val target = (playerGateway.currentPositionMs + deltaSeconds * MS_PER_SECOND).coerceAtLeast(0L)
        playerGateway.seekTo(target)
        _uiState.value = _uiState.value.copy(positionMs = target)
    }

    /** Sets playback speed (clamped to 0.5x..2.0x) and updates UI state. */
    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
        playerGateway.setPlaybackSpeed(clamped)
        _uiState.value = _uiState.value.copy(playbackSpeed = clamped)
    }

    /** Seeks to an absolute position (clamped to 0..duration when the duration is known). */
    fun seekTo(positionMs: Long) {
        val duration = playerGateway.durationMs
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        playerGateway.seekTo(target)
        _uiState.value = _uiState.value.copy(positionMs = target)
    }

    /** Jumps to the chapter/track at [index]; invalid indices are ignored without side effects. */
    fun skipToTrack(index: Int) {
        if (index !in currentQueue.indices) return
        playerGateway.seekToItem(index)
        onTrackTransition(index)
    }

    fun applyPlaybackControl(
        command: PlaybackControlCommand,
        config: EffectiveAppConfig,
    ) {
        val kidsMode = config.settings.ui.mode == UiMode.SIMPLE
        val maxVol = config.settings.kids.maxVolumePercent
        when (command) {
            PlaybackControlCommand.TOGGLE_PAUSE -> {
                togglePlayPause()
            }

            PlaybackControlCommand.STOP -> {
                stop()
            }

            PlaybackControlCommand.NEXT -> {
                playerGateway.seekToNext()
                onTrackTransition(playerGateway.currentMediaItemIndex)
            }

            PlaybackControlCommand.PREVIOUS -> {
                playerGateway.seekToPrevious()
                onTrackTransition(playerGateway.currentMediaItemIndex)
            }

            PlaybackControlCommand.VOLUME_UP -> {
                volumeCapEnforcer.adjustVolumeStep(+1, kidsMode, maxVol)
            }

            PlaybackControlCommand.VOLUME_DOWN -> {
                volumeCapEnforcer.adjustVolumeStep(-1, kidsMode, maxVol)
            }
        }
    }

    fun startSleepTimer(
        durationMinutes: Int,
        finishCurrentTrack: Boolean,
    ) {
        sleepTimerController.start(durationMinutes, finishCurrentTrack)
        _uiState.value = _uiState.value.copy(sleepTimer = sleepTimerController.state.value)
    }

    fun cancelSleepTimer() {
        sleepTimerController.cancel()
        _uiState.value = _uiState.value.copy(sleepTimer = sleepTimerController.state.value)
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        _uiState.value =
            _uiState.value.copy(
                isPlaying = isPlaying,
                positionMs = playerGateway.currentPositionMs,
                durationMs = playerGateway.durationMs,
            )
        if (isPlaying) {
            positionTickerJob = launchPositionTicker(scope, positionTickerJob, playerGateway, _uiState, MS_PER_SECOND)
        } else {
            positionTickerJob?.cancel()
            positionTickerJob = null
            persistResumeAsync()
        }
    }

    fun onTrackTransition(newTrackIndex: Int) {
        sleepTimerController.onTrackTransitionOrEnd()
        val isVideo = currentQueue.getOrNull(newTrackIndex)?.isVideo ?: _uiState.value.isVideo
        _uiState.value =
            _uiState.value.copy(
                currentTrackIndex = newTrackIndex,
                isVideo = isVideo,
                positionMs = playerGateway.currentPositionMs,
                durationMs = playerGateway.durationMs,
                sleepTimer = sleepTimerController.state.value,
            )
        persistResumeAsync()
    }

    fun onPlaybackError(error: TagPlayError) {
        positionTickerJob?.cancel()
        positionTickerJob = null
        _uiState.value = _uiState.value.copy(isPlaying = false, lastError = error)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(lastError = null)
    }

    private fun startPeriodicResumeSaving(
        mappingId: String,
        intervalSec: Int,
    ) {
        resumeSaverJob?.cancel()
        resumeSaverJob = null
        val intervalMs = (intervalSec.coerceAtLeast(1)) * MS_PER_SECOND
        resumeSaverJob =
            scope.launch {
                while (isActive) {
                    delay(intervalMs)
                    if (playerGateway.isPlaying) {
                        saveCurrentResume(mappingId)
                    }
                }
            }
    }

    private fun persistResumeAsync() {
        val mappingId = _uiState.value.activeMappingId ?: return
        persistJob =
            scope.launch {
                saveCurrentResume(mappingId)
            }
    }

    private suspend fun saveCurrentResume(mappingId: String) {
        val index = playerGateway.currentMediaItemIndex
        val uri = currentQueue.getOrNull(index)?.uri ?: return
        val position = playerGateway.currentPositionMs
        val duration = playerGateway.durationMs
        _uiState.value = _uiState.value.copy(positionMs = position, durationMs = duration)
        repository.savePlaybackResume(
            PlaybackResumeEntity(
                mappingId = mappingId,
                mediaUri = uri,
                trackIndex = index,
                positionMs = position,
                durationMs = duration,
                updatedAt = nowIsoProvider(),
            ),
        )
    }

    companion object {
        private const val MS_PER_SECOND = 1_000L
        private const val MIN_PLAYBACK_SPEED = 0.5f
        private const val MAX_PLAYBACK_SPEED = 2.0f
    }
}

private fun launchPositionTicker(
    scope: CoroutineScope,
    previousJob: Job?,
    playerGateway: MediaPlayerGateway,
    uiState: MutableStateFlow<PlaybackUiState>,
    intervalMs: Long,
): Job {
    previousJob?.cancel()
    return scope.launch {
        while (isActive && playerGateway.isPlaying) {
            delay(intervalMs)
            if (playerGateway.isPlaying) {
                uiState.value =
                    uiState.value.copy(
                        positionMs = playerGateway.currentPositionMs,
                        durationMs = playerGateway.durationMs,
                    )
            }
        }
    }
}
