package com.tagplay

import android.content.ContentResolver
import android.net.Uri
import androidx.core.net.toUri
import com.tagplay.data.backup.BackupImportMode
import com.tagplay.data.db.SafRootEntity
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Backup export/import (JSON v1) and SAF folder maintenance (re-index / remove).
 * All failures are reported through [onError] as typed [TagPlayError]s.
 */
class StorageActionsController(
    private val container: TagPlayAppContainer,
    private val contentResolver: ContentResolver,
    private val scope: CoroutineScope,
    private val onError: (String, TagPlayError) -> Unit,
) {
    /** Writes the backup to [uri]; the "last backup" timestamp is stored only if writing succeeded. */
    fun handleExportBackupUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val nowIso = Instant.now().toString()
            when (val exported = container.backupManager.exportBackup(BuildConfig.VERSION_NAME, nowIso)) {
                is Result.Ok -> {
                    var failed = false
                    SafUriTextIo.writeText(contentResolver, uri, exported.value) { tag, error ->
                        failed = true
                        onError(tag, error)
                    }
                    if (!failed) container.backupStatusStore.markBackupDone(nowIso)
                }

                is Result.Err -> {
                    onError("BACKUP", exported.error)
                }
            }
        }
    }

    /** Imports the backup at [uri] using [mode] (merge keeps local data, replace wipes it first). */
    fun handleImportBackupUri(
        uri: Uri?,
        mode: BackupImportMode,
    ) {
        if (uri == null) return
        scope.launch {
            val content = SafUriTextIo.readText(contentResolver, uri, onError) ?: return@launch
            when (val imported = container.backupManager.importBackup(content, mode)) {
                is Result.Ok -> imported.value.warning?.let { onError("BACKUP", it) }
                is Result.Err -> onError("BACKUP", imported.error)
            }
        }
    }

    /** Re-scans an already registered folder (keeps its persisted grant). */
    fun reindexFolder(root: SafRootEntity) {
        scope.launch {
            val res =
                container.safFolderIndexer.indexFolderTree(
                    root.treeUri.toUri(),
                    root.displayName,
                    Instant.now().toString(),
                )
            if (res is Result.Err) onError("SAF", res.error)
        }
    }

    /** Removes the folder, cascades its media index and releases the persisted URI grant. */
    fun removeFolder(root: SafRootEntity) {
        scope.launch {
            val res = container.safFolderIndexer.removeFolderRoot(root.treeUri.toUri())
            if (res is Result.Err) onError("SAF", res.error)
        }
    }
}
