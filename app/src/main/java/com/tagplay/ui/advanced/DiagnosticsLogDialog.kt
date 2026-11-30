package com.tagplay.ui.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.tagplay.R
import com.tagplay.domain.config.LogLevel
import com.tagplay.domain.diagnostics.DiagnosticLogEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val LOG_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

private const val MAX_VISIBLE_LOG_ENTRIES = 100

/**
 * Interactive Material 3 viewer for the local in-memory [com.tagplay.domain.diagnostics.DiagnosticLogBuffer].
 *
 * Allows power users and developers to inspect PAN-redacted NFC, SAF, Media3, and backup events
 * directly on the device with severity filter chips, one-tap clearing, and SAF text export.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsLogDialog(
    entries: List<DiagnosticLogEntry>,
    canExport: Boolean,
    onClear: () -> Unit,
    onExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedLevel by remember { mutableStateOf<LogLevel?>(null) }
    val filtered =
        entries
            .asReversed()
            .filter { entry -> selectedLevel == null || entry.level == selectedLevel }
            .take(MAX_VISIBLE_LOG_ENTRIES)

    AlertDialog(
        modifier = Modifier.testTag(AdvancedModeTestTags.DIAG_DIALOG),
        onDismissRequest = onDismiss,
        title = { Text(text = "Diagnose-Log (${entries.size}/500)") },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = selectedLevel == null,
                        onClick = { selectedLevel = null },
                        label = { Text("Alle") },
                        modifier = Modifier.testTag(AdvancedModeTestTags.diagFilterChip("all")),
                    )
                    for (level in LogLevel.entries) {
                        FilterChip(
                            selected = selectedLevel == level,
                            onClick = { selectedLevel = level },
                            label = { Text(level.name) },
                            modifier = Modifier.testTag(AdvancedModeTestTags.diagFilterChip(level.name.lowercase())),
                        )
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (filtered.isEmpty()) {
                        Text(
                            text = "Keine Diagnose-Eintraege fuer diesen Filter vorhanden.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        for (entry in filtered) {
                            DiagnosticEntryCard(entry = entry)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (entries.isNotEmpty()) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.testTag(AdvancedModeTestTags.DIAG_CLEAR_BUTTON),
                    ) {
                        Text("Leeren")
                    }
                }
                if (canExport) {
                    TextButton(
                        onClick = onExport,
                        modifier = Modifier.testTag(AdvancedModeTestTags.DIAG_EXPORT_BUTTON),
                    ) {
                        Text("Export")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_dismiss))
            }
        },
    )
}

@Composable
private fun DiagnosticEntryCard(entry: DiagnosticLogEntry) {
    val containerColor =
        when (entry.level) {
            LogLevel.ERROR -> MaterialTheme.colorScheme.errorContainer

            LogLevel.WARN -> MaterialTheme.colorScheme.tertiaryContainer

            LogLevel.INFO,
            LogLevel.DEBUG,
            -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val formattedTime = LOG_TIME_FORMATTER.format(Instant.ofEpochMilli(entry.timestampMs))

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "$formattedTime • ${entry.level.name} • [${entry.tag}]",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = entry.message,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
