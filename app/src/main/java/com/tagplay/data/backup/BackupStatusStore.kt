package com.tagplay.data.backup

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Remembers when the last JSON v1 backup was exported successfully.
 * Kept in a tiny private SharedPreferences file (not part of the cross-app contract / config tiers).
 */
class BackupStatusStore(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _lastBackupAtIso = MutableStateFlow(prefs.getString(KEY_LAST_BACKUP, null))

    /** ISO-8601 instant of the last successful export, or null if none. */
    val lastBackupAtIso: StateFlow<String?> = _lastBackupAtIso.asStateFlow()

    fun markBackupDone(nowIso: String) {
        prefs.edit { putString(KEY_LAST_BACKUP, nowIso) }
        _lastBackupAtIso.value = nowIso
    }

    private companion object {
        const val PREFS_NAME = "tagplay_backup_status"
        const val KEY_LAST_BACKUP = "last_backup_at_iso"
    }
}
