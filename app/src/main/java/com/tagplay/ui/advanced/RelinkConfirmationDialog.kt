package com.tagplay.ui.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.tagplay.R
import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.relink.RelinkCandidate
import java.util.Locale

private const val BYTES_PER_KB = 1024L
private const val BYTES_PER_MB = 1024L * 1024L

/**
 * Interactive Material 3 confirmation dialog for resolving [com.tagplay.domain.relink.RelinkStatus.NEEDS_CONFIRMATION]
 * mappings produced during JSON v1 cross-app imports from `tagplay-web` or SAF folder re-indexing.
 *
 * Displays the expected original path/filename and lets parents pick the matching local file
 * with a single tap instead of manually re-configuring the NFC tag.
 */
@Composable
fun RelinkConfirmationDialog(
    stored: StoredTagMapping,
    onSelectCandidate: (RelinkCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        modifier = Modifier.testTag(AdvancedModeTestTags.RELINK_DIALOG),
        onDismissRequest = onDismiss,
        title = { Text(text = "Datei-Kandidaten pruefen") },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Zuordnung: ${stored.mapping.label}",
                    style = MaterialTheme.typography.titleSmall,
                )
                stored.mapping.action.relativePath?.let { expectedPath ->
                    Text(
                        text = "Urspruenglicher Pfad: $expectedPath",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                if (stored.relinkCandidates.isEmpty()) {
                    Text(
                        text = "Keine Kandidaten im SAF-Index gefunden. Fuege zuerst den Medienordner hinzu.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    for ((index, candidate) in stored.relinkCandidates.withIndex()) {
                        Card(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .testTag(AdvancedModeTestTags.relinkCandidateRow(index)),
                            colors =
                                CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                        ) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(text = candidate.fileName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = candidate.relativePath,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Text(
                                        text = formatCandidateSize(candidate.fileSizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Button(
                                    onClick = { onSelectCandidate(candidate) },
                                    modifier = Modifier.testTag(AdvancedModeTestTags.relinkCandidateSelect(index)),
                                ) {
                                    Text("Waehlen")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Formats raw file sizes into compact human-readable German KB/MB strings for candidate comparison.
 */
internal fun formatCandidateSize(bytes: Long): String =
    when {
        bytes <= 0L -> "Ordner / unbekannte Groesse"
        bytes >= BYTES_PER_MB -> String.format(Locale.GERMANY, "%.2f MB", bytes.toDouble() / BYTES_PER_MB)
        bytes >= BYTES_PER_KB -> String.format(Locale.GERMANY, "%.1f KB", bytes.toDouble() / BYTES_PER_KB)
        else -> "$bytes B"
    }
