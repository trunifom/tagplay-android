package com.tagplay.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import com.tagplay.R
import com.tagplay.media.PlaybackUiState
import com.tagplay.ui.advanced.formatDurationMmSs

/** Stable test tags for [NowPlayingSheet]. */
object NowPlayingTestTags {
    const val SHEET = "np_sheet"
    const val SEEK_SLIDER = "np_seek_slider"
    const val POSITION_LABEL = "np_position_label"
    const val PLAY_PAUSE = "np_play_pause"
    const val PREVIOUS = "np_previous"
    const val NEXT = "np_next"
    const val STOP = "np_stop"
    const val PIP = "np_pip"
    const val CLOSE = "np_close"
    const val VIDEO_SURFACE = "np_video_surface"
    const val SLEEP_FINISH_SWITCH = "np_sleep_finish_switch"
    const val SLEEP_CANCEL = "np_sleep_cancel"
    const val SLEEP_ACTIVE_LABEL = "np_sleep_active"

    fun sleepPreset(minutes: Int) = "np_sleep_preset_$minutes"

    fun chapter(index: Int) = "np_chapter_$index"

    fun speedPreset(speed: Float) = "np_speed_${(speed * SPEED_PERCENT_SCALE).toInt()}"
}

/** Sleep-timer presets offered in the picker (minutes). */
val SLEEP_TIMER_PRESETS_MIN: List<Int> = listOf(5, 15, 30, 45, 60)
val PLAYBACK_SPEED_PRESETS: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f)

/** Actions the sheet can trigger; all default to no-ops so previews/tests stay trivial. */
data class NowPlayingActions(
    val onPlayPause: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onSeekTo: (Long) -> Unit = {},
    val onSetPlaybackSpeed: (Float) -> Unit = {},
    val onSkipToTrack: (Int) -> Unit = {},
    val onStartSleepTimer: (minutes: Int, finishTrack: Boolean) -> Unit = { _, _ -> },
    val onCancelSleepTimer: () -> Unit = {},
    val onEnterPip: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/**
 * Full-screen player: video surface (video only), exact seek slider, transport controls,
 * sleep-timer picker and chapter list. [player] may be null (tests / disconnected service);
 * the video surface is then skipped instead of crashing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    state: PlaybackUiState,
    player: Player?,
    defaultFinishTrack: Boolean,
    actions: NowPlayingActions,
) {
    Dialog(
        onDismissRequest = actions.onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize().testTag(NowPlayingTestTags.SHEET)) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = state.title.ifBlank { stringResource(R.string.adv_now_playing_idle) },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = actions.onDismiss, modifier = Modifier.testTag(NowPlayingTestTags.CLOSE)) {
                        Text(stringResource(R.string.np_close))
                    }
                }
                if (state.isVideo && player != null) {
                    VideoSurface(player)
                }
                SeekSection(state, actions.onSeekTo)
                TransportRow(state, actions)
                SpeedRow(state.playbackSpeed, actions.onSetPlaybackSpeed)
                if (state.isVideo) {
                    OutlinedButton(onClick = actions.onEnterPip, modifier = Modifier.testTag(NowPlayingTestTags.PIP)) {
                        Text(stringResource(R.string.adv_pip_btn))
                    }
                }
                HorizontalDivider()
                SleepTimerPicker(state, defaultFinishTrack, actions)
                HorizontalDivider()
                ChapterList(state, actions.onSkipToTrack)
            }
        }
    }
}

private const val VIDEO_ASPECT = 16f / 9f
private const val SPEED_PERCENT_SCALE = 100

/** Isolated so the Media3 unstable-API opt-in stays local to a single declaration. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: Player) {
    PlayerSurface(
        player = player,
        modifier = Modifier.fillMaxWidth().aspectRatio(VIDEO_ASPECT).testTag(NowPlayingTestTags.VIDEO_SURFACE),
    )
}

@Composable
private fun SeekSection(
    state: PlaybackUiState,
    onSeekTo: (Long) -> Unit,
) {
    val duration = state.durationMs.coerceAtLeast(1L)
    val sliderState = rememberSliderState(0f, 0, 0f..duration.toFloat())
    var dragging by remember { mutableStateOf(false) }
    // Follow the player unless the user is scrubbing.
    LaunchedEffect(state.positionMs, duration) {
        if (!dragging) sliderState.value = state.positionMs.coerceIn(0L, duration).toFloat()
    }
    Slider(
        state = sliderState,
        onValueChange = { dragging = true },
        onValueChangeFinished = {
            dragging = false
            onSeekTo(sliderState.value.toLong())
        },
        modifier = Modifier.fillMaxWidth().testTag(NowPlayingTestTags.SEEK_SLIDER),
    )
    Text(
        text = "${formatDurationMmSs(state.positionMs)} / ${formatDurationMmSs(state.durationMs)}",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag(NowPlayingTestTags.POSITION_LABEL),
    )
}

@Composable
private fun TransportRow(
    state: PlaybackUiState,
    actions: NowPlayingActions,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = actions.onPrevious,
            modifier = Modifier.testTag(NowPlayingTestTags.PREVIOUS),
        ) { Text("⏮") }
        Button(onClick = actions.onPlayPause, modifier = Modifier.testTag(NowPlayingTestTags.PLAY_PAUSE)) {
            Text(if (state.isPlaying) "⏸" else "▶")
        }
        OutlinedButton(onClick = actions.onNext, modifier = Modifier.testTag(NowPlayingTestTags.NEXT)) { Text("⏭") }
        OutlinedButton(onClick = actions.onStop, modifier = Modifier.testTag(NowPlayingTestTags.STOP)) { Text("⏹") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedRow(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (speed in PLAYBACK_SPEED_PRESETS) {
            FilterChip(
                selected = kotlin.math.abs(currentSpeed - speed) < SPEED_EPSILON,
                onClick = { onSelectSpeed(speed) },
                label = { Text("${speed}x") },
                modifier = Modifier.testTag(NowPlayingTestTags.speedPreset(speed)),
            )
        }
    }
}

private const val SPEED_EPSILON = 0.01f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerPicker(
    state: PlaybackUiState,
    defaultFinishTrack: Boolean,
    actions: NowPlayingActions,
) {
    var finishTrack by remember { mutableStateOf(defaultFinishTrack) }
    var selected by remember { mutableIntStateOf(0) }
    Text(stringResource(R.string.adv_sleep_timer_btn), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (minutes in SLEEP_TIMER_PRESETS_MIN) {
            FilterChip(
                selected = selected == minutes,
                onClick = {
                    selected = minutes
                    actions.onStartSleepTimer(minutes, finishTrack)
                },
                label = { Text(pluralStringResource(R.plurals.np_minutes, minutes, minutes)) },
                modifier = Modifier.testTag(NowPlayingTestTags.sleepPreset(minutes)),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(
            checked = finishTrack,
            onCheckedChange = { finishTrack = it },
            modifier = Modifier.testTag(NowPlayingTestTags.SLEEP_FINISH_SWITCH),
        )
        Text(stringResource(R.string.np_finish_track))
    }
    if (state.sleepTimer.active) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text =
                        stringResource(
                            R.string.np_sleep_remaining,
                            formatDurationMmSs(state.sleepTimer.remainingSeconds * MS_PER_SECOND),
                        ),
                    modifier = Modifier.testTag(NowPlayingTestTags.SLEEP_ACTIVE_LABEL),
                )
                TextButton(
                    onClick = actions.onCancelSleepTimer,
                    modifier = Modifier.testTag(NowPlayingTestTags.SLEEP_CANCEL),
                ) {
                    Text(stringResource(R.string.np_sleep_cancel))
                }
            }
        }
    }
}

private const val MS_PER_SECOND = 1_000L
private const val CHAPTER_LIST_MAX_HEIGHT_DP = 280

@Composable
private fun ChapterList(
    state: PlaybackUiState,
    onSkipToTrack: (Int) -> Unit,
) {
    if (state.queueTitles.size < 2) return
    Text(stringResource(R.string.np_chapters), style = MaterialTheme.typography.titleMedium)
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(max = CHAPTER_LIST_MAX_HEIGHT_DP.dp),
    ) {
        itemsIndexed(state.queueTitles) { index, title ->
            val current = index == state.currentTrackIndex
            Text(
                text = "${index + 1}. $title",
                style = if (current) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSkipToTrack(index) }
                        .padding(vertical = 12.dp)
                        .testTag(NowPlayingTestTags.chapter(index)),
            )
        }
    }
}
