package com.tagplay.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseSchemaIntegrityTest {
    @Test
    fun `exported room v1 schema matches expected tables and database opens cleanly`() {
        val schemaFile = File("schemas/com.tagplay.data.db.TagPlayDatabase/1.json")
        val resolvedFile =
            if (schemaFile.exists()) {
                schemaFile
            } else {
                File(
                    "app/schemas/com.tagplay.data.db.TagPlayDatabase/1.json",
                )
            }
        assertTrue(resolvedFile.exists(), "Room v1 schema JSON must exist in app/schemas/")

        val root = Json.parseToJsonElement(resolvedFile.readText()).jsonObject
        val dbObj = root["database"]!!.jsonObject
        assertEquals(1, dbObj["version"]!!.jsonPrimitive.content.toInt())
        val tableNames =
            dbObj["entities"]!!
                .jsonArray
                .map { it.jsonObject["tableName"]!!.jsonPrimitive.content }
                .toSet()
        assertEquals(setOf("tag_mappings", "playback_resume", "saf_roots", "media_index", "scan_history"), tableNames)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, TagPlayDatabase::class.java).allowMainThreadQueries().build()
        try {
            assertTrue(db.openHelper.writableDatabase.isOpen)
        } finally {
            db.close()
        }
    }
}
