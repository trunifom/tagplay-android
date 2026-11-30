package com.tagplay.ui.advanced

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.tagplay.domain.model.TagActionType
import java.util.Locale

private const val MS_PER_SECOND = 1000L
private const val SECONDS_PER_MINUTE = 60L

/**
 * Curated child-friendly accent color palette selectable in [TagAssignmentDialog]
 * and rendered on Library cards and Kids Mode quick tiles.
 */
val TAG_ACCENT_PALETTE: List<Pair<String?, String>> =
    listOf(
        null to "Standard",
        "#E65100" to "Koralle",
        "#1565C0" to "Ozean",
        "#2E7D32" to "Wald",
        "#8E24AA" to "Beere",
        "#F9A825" to "Sonne",
    )

/**
 * Compact 3-tile Material 3 dashboard summary displayed on the Start tab showing
 * live counts of configured NFC mappings, indexed SAF folders, and recorded scan history.
 */
@Composable
fun QuickStatsRow(
    mappingCount: Int,
    safFolderCount: Int,
    historyCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag(AdvancedModeTestTags.QUICK_STATS_ROW),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatTile(value = mappingCount.toString(), label = "NFC-Tags", modifier = Modifier.weight(1f))
        StatTile(value = safFolderCount.toString(), label = "SAF-Ordner", modifier = Modifier.weight(1f))
        StatTile(value = historyCount.toString(), label = "Scans", modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Displays Media3 playback progress bar, formatted `mm:ss / mm:ss` position readout,
 * chapter counter, and configurable `±seekStepSeconds` quick-seek buttons.
 */
@Composable
fun PlaybackProgressSection(
    positionMs: Long,
    durationMs: Long,
    currentTrackIndex: Int,
    trackCount: Int,
    seekStepSeconds: Int,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
) {
    val progress =
        if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${formatDurationMmSs(positionMs)} / ${formatDurationMmSs(durationMs)}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
            )
            if (trackCount > 1) {
                Text(
                    text = "Kapitel ${currentTrackIndex + 1}/$trackCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSeekBackward) {
                Text("-${seekStepSeconds}s")
            }
            OutlinedButton(onClick = onSeekForward) {
                Text("+${seekStepSeconds}s")
            }
        }
    }
}

/**
 * Small circular accent-color indicator shown alongside mapping titles when a custom hex color is set.
 */
@Composable
fun AccentColorBadge(
    hexColor: String?,
    modifier: Modifier = Modifier,
) {
    val parsedColor = parseSafeColor(hexColor) ?: return
    Box(
        modifier =
            modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(parsedColor),
    )
}

/**
 * Formats millisecond durations into compact `mm:ss` labels for the Media3 MiniController.
 */
internal fun formatDurationMmSs(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L)) / MS_PER_SECOND
    val minutes = totalSeconds / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

internal fun parseSafeColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return try {
        Color(hex.toColorInt())
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * Returns a child-friendly visual symbol for each [TagActionType] so tiles and library cards
 * remain recognizable at a glance without mandatory reading.
 */
internal fun actionVisualSymbol(type: TagActionType): String =
    when (type) {
        TagActionType.LOCAL_AUDIO -> "🎵"
        TagActionType.LOCAL_VIDEO -> "🎬"
        TagActionType.LOCAL_FOLDER_PLAYLIST -> "📂"
        TagActionType.YOUTUBE_VIDEO, TagActionType.YOUTUBE_MUSIC_TRACK, TagActionType.YOUTUBE_PLAYLIST -> "📺"
        TagActionType.MODIFIER_SLEEP_TIMER -> "🌙"
        TagActionType.MODIFIER_PLAYBACK_CONTROL -> "🎛"
        TagActionType.MODIFIER_ADMIN_MODE -> "🛡"
        TagActionType.WEBHOOK_HTTP -> "🔗"
    }
