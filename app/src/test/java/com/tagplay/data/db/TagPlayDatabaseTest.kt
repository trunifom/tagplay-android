package com.tagplay.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.tagplay.domain.error.Result
import com.tagplay.domain.model.TagAction
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagPlayDatabaseTest {
    private lateinit var database: TagPlayDatabase
    private lateinit var repository: TagPlayRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room
                .inMemoryDatabaseBuilder(context, TagPlayDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        repository = TagPlayRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `exports room schema v1 json file into app schemas directory`() {
        val schemaCandidates =
            listOf(
                File("schemas/com.tagplay.data.db.TagPlayDatabase/1.json"),
                File("app/schemas/com.tagplay.data.db.TagPlayDatabase/1.json"),
            )
        val schemaFile = schemaCandidates.firstOrNull { it.isFile }
        assertNotNull(schemaFile, "Room exported schema 1.json must exist in app/schemas/")
        val content = schemaFile.readText()
        assertTrue(content.contains("tag_mappings"))
        assertTrue(content.contains("scan_history"))
        assertTrue(content.contains("playback_resume"))
        assertTrue(content.contains("saf_roots"))
        assertTrue(content.contains("media_index"))
    }

    @Test
    fun `supports full CRUD search resume persistence and history trimming`() =
        runTest {
            val mapping =
                TagMapping(
                    id = "m-1",
                    tagKey = "uid:E0040332350121E7",
                    label = "Bibi Blocksberg Folge 1",
                    action = TagAction(type = TagActionType.LOCAL_AUDIO, relativePath = "Bibi/01.mp3"),
                    enabled = true,
                    createdAt = "2026-11-30T10:00:00Z",
                    updatedAt = "2026-11-30T10:00:00Z",
                )
            assertIs<Result.Ok<Unit>>(repository.upsertMapping(mapping))

            val found = assertIs<Result.Ok<StoredTagMapping?>>(repository.getMappingByTagKey(mapping.tagKey)).value
            assertNotNull(found)
            assertEquals("Bibi Blocksberg Folge 1", found.mapping.label)

            val searched = repository.searchMappings("Bibi").first()
            assertEquals(1, searched.size)

            assertIs<Result.Ok<Unit>>(
                repository.savePlaybackResume(
                    PlaybackResumeEntity(
                        mappingId = mapping.id,
                        mediaUri = "content://doc/1",
                        trackIndex = 2,
                        positionMs = 45_000L,
                        durationMs = 180_000L,
                        updatedAt = "2026-11-30T10:05:00Z",
                    ),
                ),
            )
            val resume = assertIs<Result.Ok<PlaybackResumeEntity?>>(repository.getPlaybackResume(mapping.id)).value
            assertEquals(45_000L, resume?.positionMs)

            for (i in 1..5) {
                repository.recordScanHistory(
                    ScanHistoryEntity(
                        tagKey = mapping.tagKey,
                        mappingId = mapping.id,
                        labelSnapshot = "Entry $i",
                        outcome = "matched",
                        scannedAt = "2026-11-30T10:0$i:00Z",
                    ),
                    maxEntries = 3,
                )
            }
            val history = repository.observeRecentHistory(10).first()
            assertEquals(3, history.size)
            assertEquals("Entry 5", history.first().labelSnapshot)

            assertIs<Result.Ok<Unit>>(repository.deleteMapping(mapping.id))
            assertNull(repository.getMappingByTagKey(mapping.tagKey).getOrNull())
            assertNull(repository.getPlaybackResume(mapping.id).getOrNull())
        }

    @Test
    fun `rolls back transaction cleanly on failure and cascades saf_roots delete to media_index`() =
        runTest {
            val root =
                SafRootEntity(
                    treeUri = "content://tree/audio",
                    displayName = "Hoerspiele",
                    addedAt = "2026-11-30T10:00:00Z",
                    lastIndexedAt = "2026-11-30T10:00:00Z",
                    fileCount = 1,
                )
            val item =
                MediaIndexEntity(
                    documentUri = "content://tree/audio/doc/1",
                    rootTreeUri = root.treeUri,
                    relativePath = "Pumuckl/folge_01.mp3",
                    fileName = "folge_01.mp3",
                    fileSizeBytes = 1024L,
                    mimeType = "audio/mpeg",
                )
            database.safMediaDao().replaceMediaForRoot(root, listOf(item))
            assertEquals(1, database.safMediaDao().countAllMedia())

            // Verify transaction rollback leaves database untouched
            assertFailsWith<IllegalStateException> {
                database.withTransaction {
                    database.tagMappingDao().upsert(
                        TagMappingEntity(
                            id = "rollback-id",
                            tagKey = "uid:11223344",
                            label = "Should Rollback",
                            actionType = TagActionType.LOCAL_AUDIO.name,
                            actionJson = """{"type":"local_audio"}""",
                            enabled = true,
                            createdAt = "2026-11-30T10:00:00Z",
                            updatedAt = "2026-11-30T10:00:00Z",
                        ),
                    )
                    error("Simulated mid-transaction crash")
                }
            }
            assertNull(database.tagMappingDao().getById("rollback-id"))

            // Verify relinkAllUnresolvedMappings links missing mapping once SAF root is indexed
            val missing =
                TagMapping(
                    id = "m-missing",
                    tagKey = "uid:AABBCCDD",
                    label = "Pumuckl",
                    action = TagAction(type = TagActionType.LOCAL_AUDIO, relativePath = "Pumuckl/folge_01.mp3"),
                    createdAt = "2026-11-30T10:00:00Z",
                    updatedAt = "2026-11-30T10:00:00Z",
                )
            repository.upsertMapping(missing, relinkStatus = RelinkStatus.MISSING_FILE)
            val relinkedCount = repository.relinkAllUnresolvedMappings("2026-11-30T11:00:00Z").getOrNull()
            assertEquals(1, relinkedCount)
            assertEquals(RelinkStatus.LINKED, repository.getMappingByTagKey("uid:AABBCCDD").getOrNull()?.relinkStatus)

            // Verify foreign-key CASCADE deletion
            database.safMediaDao().deleteRoot(root.treeUri)
            assertEquals(0, database.safMediaDao().countAllMedia())
        }

    @Test
    fun `confirmRelinkCandidate binds selected candidate and clears pending candidates`() =
        runTest {
            val ambiguous =
                TagMapping(
                    id = "m-confirm",
                    tagKey = "uid:11223344556677",
                    label = "Ambiguous Track",
                    action = TagAction(type = TagActionType.LOCAL_AUDIO, relativePath = "Old/track.mp3"),
                    createdAt = "2026-11-30T10:00:00Z",
                    updatedAt = "2026-11-30T10:00:00Z",
                )
            val chosen =
                com.tagplay.domain.relink.RelinkCandidate(
                    documentUri = "content://tree/1/doc/chosen",
                    rootTreeUri = "content://tree/1",
                    relativePath = "New/track.mp3",
                    fileName = "track.mp3",
                    fileSizeBytes = 2048L,
                )
            repository.upsertMapping(ambiguous, relinkStatus = RelinkStatus.NEEDS_CONFIRMATION)

            val confirmed = repository.confirmRelinkCandidate("m-confirm", chosen, "2026-11-30T12:30:00Z")
            assertTrue(confirmed.isOk)

            val reloaded = repository.getMappingByTagKey("uid:11223344556677").getOrNull()
            assertEquals(RelinkStatus.LINKED, reloaded?.relinkStatus)
            assertEquals("content://tree/1/doc/chosen", reloaded?.mapping?.action?.documentUri)
            assertTrue(reloaded?.relinkCandidates.orEmpty().isEmpty())

            val missingErr = repository.confirmRelinkCandidate("non-existent", chosen, "2026-11-30T12:30:00Z")
            assertEquals(
                com.tagplay.domain.error.TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND,
                missingErr.errorOrNull()?.code,
            )
        }
}
