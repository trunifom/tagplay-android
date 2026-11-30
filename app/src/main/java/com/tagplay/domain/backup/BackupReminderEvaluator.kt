package com.tagplay.domain.backup

import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeParseException

/** Result of checking how old the last JSON v1 backup is against `storage.backupReminderDays`. */
sealed interface BackupReminderStatus {
    /** Reminder disabled (`backupReminderDays <= 0`). */
    data object Disabled : BackupReminderStatus

    /** No (valid) backup timestamp is known yet although reminders are enabled. */
    data object NeverBackedUp : BackupReminderStatus

    /** Last backup is younger than the configured limit. */
    data class UpToDate(
        val daysSinceBackup: Long,
    ) : BackupReminderStatus

    /** Last backup is at least `backupReminderDays` old. */
    data class Overdue(
        val daysSinceBackup: Long,
        val daysOverdue: Long,
    ) : BackupReminderStatus
}

/** Pure, clock-injected evaluation of the backup reminder policy. */
object BackupReminderEvaluator {
    /**
     * @param lastBackupAtIso ISO-8601 instant of the last successful export, or null/blank/invalid.
     * @param nowIso current instant (ISO-8601); an unparsable value is treated as [BackupReminderStatus.Disabled]
     *   because no meaningful age can be computed.
     */
    fun evaluate(
        lastBackupAtIso: String?,
        nowIso: String,
        reminderDays: Int,
    ): BackupReminderStatus {
        if (reminderDays <= 0) return BackupReminderStatus.Disabled
        val now = parse(nowIso) ?: return BackupReminderStatus.Disabled
        val last = lastBackupAtIso?.let(::parse) ?: return BackupReminderStatus.NeverBackedUp
        val days = Duration.between(last, now).toDays().coerceAtLeast(0L)
        return if (days >= reminderDays) {
            BackupReminderStatus.Overdue(days, days - reminderDays)
        } else {
            BackupReminderStatus.UpToDate(days)
        }
    }

    private fun parse(iso: String): Instant? =
        try {
            Instant.parse(iso.trim())
        } catch (_: DateTimeParseException) {
            null
        }
}
