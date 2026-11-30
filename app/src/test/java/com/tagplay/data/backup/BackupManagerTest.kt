package com.tagplay.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tagplay.data.db.EntityMappers.relinkStatusEnum
import com.tagplay.data.db.EntityMappers.toDomain
import com.tagplay.data.db.MediaIndexEntity
import com.tagplay.data.db.SafRootEntity
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.domain.config.AppThemeMode
import com.tagplay.domain.config.ConfigAssetLoader
import com.tagplay.domain.config.ConfigOverrideStore
import com.tagplay.domain.config.ConfigRepository
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.relink.RelinkStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupManagerTest {
    private lateinit var database: TagPlayDatabase
    private lateinit var configRepository: ConfigRepository
    private lateinit var backupManager: BackupManager

    private class InMemoryStore : ConfigOverrideStore {
        private var data: String? = null

        override suspend fun readOverridesJson(): DomainResult<String?> = Result.Ok(data)

        override suspend fun writeOverridesJson(json: String): DomainResult<Unit> {
            data = json
            return Result.Ok(Unit)
        }
    }

    @Before
    fun setUp() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            database =
                Room
                    .inMemoryDatabaseBuilder(context, TagPlayDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()

            val loader =
                ConfigAssetLoader { fileName ->
                    val file = resolveRepoFile("config/$fileName")
                    Result.Ok(file.readText())
                }
            configRepository = ConfigRepository(loader, InMemoryStore(), isDebugBuild = false)
            configRepository.initialize()
            backupManager = BackupManager(database, configRepository)
        }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `imports pwa backup-v1 sample fixture with stage 1 exact path relink and settings overrides`() =
        runTest {
            val root =
                SafRootEntity(
                    treeUri = "content://tree/primary",
                    displayName = "Medien",
                    addedAt = "2026-11-30T08:00:00Z",
                    lastIndexedAt = "2026-11-30T08:00:00Z",
                    fileCount = 1,
                )
            database.safMediaDao().replaceMediaForRoot(
                root,
                listOf(
                    MediaIndexEntity(
                        documentUri = "content://tree/primary/doc/pumuckl_01",
                        rootTreeUri = root.treeUri,
                        relativePath = "Hoerspiele/Pumuckl/folge_01.mp3",
                        fileName = "folge_01.mp3",
                        fileSizeBytes = 42_819_044L,
                        mimeType = "audio/mpeg",
                    ),
                ),
            )

            val sampleJson = resolveRepoFile("test-fixtures/backup-v1.sample.json").readText()
            val report =
                assertIs<Result.Ok<BackupImportReport>>(
                    backupManager.importBackup(sampleJson, BackupImportMode.REPLACE),
                ).value

            assertEquals(BackupPlatform.PWA, report.sourcePlatform)
            assertEquals(1, report.importedMappings)
            assertEquals(1, report.linkedCount)
            assertEquals(0, report.missingFileCount)
            assertTrue(report.settingsImported)
            assertNull(report.warning)

            val stored = database.tagMappingDao().getByTagKey("uid:E004035012345678")
            assertNotNull(stored)
            assertEquals(RelinkStatus.LINKED, stored.relinkStatusEnum())
            assertEquals("content://tree/primary/doc/pumuckl_01", stored.toDomain().action.documentUri)

            assertEquals(UiMode.SIMPLE, configRepository.config.value.settings.ui.mode)
            assertEquals(AppThemeMode.KIDS_VIBRANT, configRepository.config.value.settings.ui.theme)
        }

    @Test
    fun `reports partial relink warning when pwa sample media is missing and roundtrips export`() =
        runTest {
            val sampleJson = resolveRepoFile("test-fixtures/backup-v1.sample.json").readText()
            val report =
                assertIs<Result.Ok<BackupImportReport>>(
                    backupManager.importBackup(sampleJson, BackupImportMode.MERGE),
                ).value

            assertEquals(0, report.linkedCount)
            assertEquals(1, report.missingFileCount)
            assertEquals(TagPlayErrorCode.ERR_BACKUP_PARTIAL_RELINK, report.warning?.code)

            val exported =
                assertIs<Result.Ok<String>>(
                    backupManager.exportBackup(appVersion = "0.1.0", exportedAtIso = "2026-11-30T12:00:00Z"),
                ).value
            assertTrue(exported.contains(""""sourcePlatform": "android""""))
            assertTrue(exported.contains(""""schemaVersion": 1"""))
            assertTrue(exported.contains("uid:E004035012345678"))

            val reimported =
                assertIs<Result.Ok<BackupImportReport>>(
                    backupManager.importBackup(exported, BackupImportMode.REPLACE),
                ).value
            assertEquals(BackupPlatform.ANDROID, reimported.sourcePlatform)
            assertEquals(1, reimported.importedMappings)
        }

    @Test
    fun `rejects corrupt json unsupported schema versions and invalid tagKeys`() =
        runTest {
            assertEquals(
                TagPlayErrorCode.ERR_BACKUP_INVALID_JSON,
                backupManager.importBackup("{broken json").errorOrNull()?.code,
            )
            assertEquals(
                TagPlayErrorCode.ERR_BACKUP_INVALID_JSON,
                backupManager.importBackup("[]").errorOrNull()?.code,
            )
            val v2Payload =
                """{"schemaVersion":2,"exportedAt":"2026-11-30T09:00:00Z",""" +
                    """"sourcePlatform":"pwa","appVersion":"1.0","mappings":[]}"""
            assertEquals(
                TagPlayErrorCode.ERR_BACKUP_UNSUPPORTED_SCHEMA,
                backupManager.importBackup(v2Payload).errorOrNull()?.code,
            )
            val invalidTagKeyJson =
                """
                {
                  "schemaVersion": 1,
                  "exportedAt": "2026-11-30T09:00:00Z",
                  "sourcePlatform": "pwa",
                  "appVersion": "1.0.0",
                  "mappings": [
                    {
                      "id": "bad-1",
                      "tagKey": "uid:lowercase-bad",
                      "label": "Bad",
                      "action": { "type": "local_audio" },
                      "enabled": true,
                      "createdAt": "2026-11-30T09:00:00Z",
                      "updatedAt": "2026-11-30T09:00:00Z"
                    }
                  ]
                }
                """.trimIndent()
            assertEquals(
                TagPlayErrorCode.ERR_BACKUP_INVALID_JSON,
                backupManager.importBackup(invalidTagKeyJson).errorOrNull()?.code,
            )
        }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.isFile }
    }
}
