package com.tagplay.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Configurable sleep timer supporting immediate pause or finishCurrentTrack deferral.
 */
class SleepTimerController(
    private val scope: CoroutineScope,
    private val onPauseRequested: () -> Unit,
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null

    fun start(
        durationMinutes: Int,
        finishCurrentTrack: Boolean,
    ) {
        cancel()
        val totalSeconds = (durationMinutes * SECONDS_PER_MINUTE).coerceAtLeast(1)
        _state.value =
            SleepTimerState(
                active = true,
                remainingSeconds = totalSeconds,
                finishCurrentTrack = finishCurrentTrack,
                awaitingTrackEnd = false,
            )

        timerJob =
            scope.launch {
                var remaining = totalSeconds
                while (isActive && remaining > 0) {
                    delay(ONE_SECOND_MS)
                    remaining--
                    _state.value = _state.value.copy(remainingSeconds = remaining)
                }
                if (!isActive) return@launch

                if (finishCurrentTrack) {
                    _state.value =
                        _state.value.copy(
                            remainingSeconds = 0,
                            awaitingTrackEnd = true,
                        )
                } else {
                    _state.value = SleepTimerState()
                    onPauseRequested()
                }
            }
    }

    fun onTrackTransitionOrEnd() {
        val current = _state.value
        if (current.active && current.awaitingTrackEnd) {
            cancel()
            onPauseRequested()
        }
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState()
    }

    companion object {
        private const val SECONDS_PER_MINUTE = 60
        private const val ONE_SECOND_MS = 1_000L
    }
}
