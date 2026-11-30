package com.tagplay.domain.backup

import org.junit.Test
import kotlin.test.assertEquals

class BackupReminderEvaluatorTest {
    private val now = "2026-11-30T12:00:00Z"

    @Test
    fun `disabled when reminderDays is zero or negative`() {
        assertEquals(BackupReminderStatus.Disabled, BackupReminderEvaluator.evaluate(null, now, 0))
        assertEquals(BackupReminderStatus.Disabled, BackupReminderEvaluator.evaluate(null, now, -3))
    }

    @Test
    fun `never backed up for null blank or invalid timestamps`() {
        assertEquals(BackupReminderStatus.NeverBackedUp, BackupReminderEvaluator.evaluate(null, now, 30))
        assertEquals(BackupReminderStatus.NeverBackedUp, BackupReminderEvaluator.evaluate(" ", now, 30))
        assertEquals(BackupReminderStatus.NeverBackedUp, BackupReminderEvaluator.evaluate("garbage", now, 30))
    }

    @Test
    fun `up to date below the limit and overdue at or above it`() {
        assertEquals(
            BackupReminderStatus.UpToDate(29),
            BackupReminderEvaluator.evaluate("2026-11-01T12:00:00Z", now, 30),
        )
        assertEquals(
            BackupReminderStatus.Overdue(30, 0),
            BackupReminderEvaluator.evaluate("2026-10-31T12:00:00Z", now, 30),
        )
        assertEquals(
            BackupReminderStatus.Overdue(60, 30),
            BackupReminderEvaluator.evaluate("2026-10-01T12:00:00Z", now, 30),
        )
    }

    @Test
    fun `future backup timestamp counts as zero days and invalid now disables reminder`() {
        assertEquals(
            BackupReminderStatus.UpToDate(0),
            BackupReminderEvaluator.evaluate("2027-01-01T00:00:00Z", now, 30),
        )
        assertEquals(BackupReminderStatus.Disabled, BackupReminderEvaluator.evaluate(null, "bad", 30))
    }
}
