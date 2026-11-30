package com.tagplay.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Room MigrationTestHelper verifying exported schema v1 from app/schemas/.
 */
@RunWith(AndroidJUnit4::class)
class TagPlayMigrationTest {
    @get:Rule
    val helper: MigrationTestHelper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            TagPlayDatabase::class.java,
        )

    @Test
    fun createSchemaV1AndVerifyTables() {
        helper.createDatabase(TEST_DB_NAME, TagPlayDatabase.SCHEMA_VERSION).use { db ->
            db.execSQL(
                "INSERT INTO saf_roots (tree_uri, display_name, added_at, last_indexed_at, file_count) " +
                    "VALUES ('content://tree/1', 'Medien', '2026-11-30T10:00:00Z', NULL, 0)",
            )
        }
    }

    companion object {
        private const val TEST_DB_NAME = "tagplay-migration-test.db"
    }
}
