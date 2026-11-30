package com.tagplay.ui.advanced

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tagplay.data.backup.BackupImportMode
import com.tagplay.data.db.SafRootEntity
import com.tagplay.domain.backup.BackupReminderStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class StorageManagementUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val root = SafRootEntity("content://tree/1", "Hoerspiele", "2026-11-30", "2026-11-30", 5)

    @Test
    fun `folder row routes reindex and remove and meter is shown`() {
        val log = mutableListOf<String>()
        val actions =
            StorageManagementActions(
                persistedGrantCount = 12,
                onReindexFolder = { log += "re:${it.displayName}" },
                onRemoveFolder = { log += "rm:${it.displayName}" },
            )
        composeRule.setContent {
            androidx.compose.foundation.layout.Column {
                SafGrantMeter(actions.persistedGrantCount)
                SafRootRow(root, actions)
            }
        }
        composeRule.onNodeWithTag(StorageTestTags.GRANT_METER).assertIsDisplayed()
        composeRule.onNodeWithTag(StorageTestTags.reindex(root.treeUri)).performClick()
        composeRule.onNodeWithTag(StorageTestTags.remove(root.treeUri)).performClick()
        assertEquals(listOf("re:Hoerspiele", "rm:Hoerspiele"), log)
    }

    @Test
    fun `import mode dialog returns merge and replace`() {
        val modes = mutableListOf<BackupImportMode>()
        composeRule.setContent { BackupImportModeDialog(onChoose = { modes += it }, onDismiss = {}) }
        composeRule.onNodeWithTag(StorageTestTags.IMPORT_MERGE).performClick()
        composeRule.onNodeWithTag(StorageTestTags.IMPORT_REPLACE).performClick()
        assertEquals(listOf(BackupImportMode.MERGE, BackupImportMode.REPLACE), modes)
    }

    @Test
    fun `reminder banner shows only when overdue or never and routes buttons`() {
        var now = 0
        var later = 0
        composeRule.setContent {
            BackupReminderBanner(BackupReminderStatus.Overdue(40, 10), { now++ }, { later++ })
        }
        composeRule.onNodeWithTag(StorageTestTags.BACKUP_BANNER).assertIsDisplayed()
        composeRule.onNodeWithTag(StorageTestTags.BACKUP_NOW).performClick()
        composeRule.onNodeWithTag(StorageTestTags.BACKUP_LATER).performClick()
        assertEquals(1 to 1, now to later)
    }

    @Test
    fun `reminder banner is hidden when up to date or disabled`() {
        composeRule.setContent {
            androidx.compose.foundation.layout.Column {
                BackupReminderBanner(BackupReminderStatus.UpToDate(2), {}, {})
                BackupReminderBanner(BackupReminderStatus.Disabled, {}, {})
            }
        }
        composeRule.onNodeWithTag(StorageTestTags.BACKUP_BANNER).assertDoesNotExist()
    }
}
