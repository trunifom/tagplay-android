package com.tagplay.ui.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tagplay.data.backup.BackupImportMode
import com.tagplay.data.db.SafRootEntity
import com.tagplay.domain.backup.BackupReminderStatus

/** Android's hard limit for persisted URI grants (API 30+). */
const val ANDROID_MAX_PERSISTED_GRANTS = 512

/** Test tags for the storage management widgets. */
object StorageTestTags {
    const val GRANT_METER = "storage_grant_meter"
    const val IMPORT_MODE_DIALOG = "storage_import_mode_dialog"
    const val IMPORT_MERGE = "storage_import_merge"
    const val IMPORT_REPLACE = "storage_import_replace"
    const val BACKUP_BANNER = "backup_reminder_banner"
    const val BACKUP_NOW = "backup_reminder_now"
    const val BACKUP_LATER = "backup_reminder_later"

    fun reindex(treeUri: String) = "storage_reindex_$treeUri"

    fun remove(treeUri: String) = "storage_remove_$treeUri"
}

/** Folder management actions plus the live persisted-grant count. */
data class StorageManagementActions(
    val persistedGrantCount: Int = 0,
    val onReindexFolder: (SafRootEntity) -> Unit = {},
    val onRemoveFolder: (SafRootEntity) -> Unit = {},
)

/** Shows `used / 512` Android grants with a progress bar (turns red above 90 %). */
@Composable
fun SafGrantMeter(grantCount: Int) {
    val fraction = (grantCount.toFloat() / ANDROID_MAX_PERSISTED_GRANTS).coerceIn(0f, 1f)
    Column(modifier = Modifier.testTag(StorageTestTags.GRANT_METER), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Android-Freigaben: $grantCount / $ANDROID_MAX_PERSISTED_GRANTS",
            style = MaterialTheme.typography.bodySmall,
        )
        LinearProgressIndicator(
            progress = { fraction },
            color =
                if (fraction >
                    GRANT_WARN_FRACTION
                ) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val GRANT_WARN_FRACTION = 0.9f

/** One indexed folder with re-index and remove buttons. */
@Composable
fun SafRootRow(
    root: SafRootEntity,
    actions: StorageManagementActions,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = "• ${root.displayName} (${root.fileCount} Dateien)", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { actions.onReindexFolder(root) },
                modifier = Modifier.testTag(StorageTestTags.reindex(root.treeUri)),
            ) { Text("Neu indexieren") }
            TextButton(
                onClick = { actions.onRemoveFolder(root) },
                modifier = Modifier.testTag(StorageTestTags.remove(root.treeUri)),
            ) { Text("Entfernen") }
        }
    }
}

/** Lets the user choose between merging into and replacing the local data before the file picker opens. */
@Composable
fun BackupImportModeDialog(
    onChoose: (BackupImportMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(StorageTestTags.IMPORT_MODE_DIALOG),
        title = { Text("Backup importieren") },
        text = {
            Text(
                "Zusammenführen behält vorhandene Zuordnungen und ergänzt neue. " +
                    "Alles ersetzen löscht zuerst die lokalen Zuordnungen.",
            )
        },
        confirmButton = {
            Button(
                onClick = { onChoose(BackupImportMode.MERGE) },
                modifier = Modifier.testTag(StorageTestTags.IMPORT_MERGE),
            ) { Text("Zusammenführen") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { onChoose(BackupImportMode.REPLACE) },
                    modifier = Modifier.testTag(StorageTestTags.IMPORT_REPLACE),
                ) { Text("Alles ersetzen") }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

/** Gentle banner shown on the start tab when a backup is missing or overdue; renders nothing otherwise. */
@Composable
fun BackupReminderBanner(
    status: BackupReminderStatus,
    onBackupNow: () -> Unit,
    onLater: () -> Unit,
) {
    val message =
        when (status) {
            is BackupReminderStatus.NeverBackedUp -> "Du hast noch kein Backup erstellt."
            is BackupReminderStatus.Overdue -> "Das letzte Backup ist ${status.daysSinceBackup} Tage alt."
            else -> return
        }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth().testTag(StorageTestTags.BACKUP_BANNER),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onBackupNow, modifier = Modifier.testTag(StorageTestTags.BACKUP_NOW)) {
                    Text("Backup erstellen")
                }
                TextButton(onClick = onLater, modifier = Modifier.testTag(StorageTestTags.BACKUP_LATER)) {
                    Text("Später")
                }
            }
        }
    }
}
