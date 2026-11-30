package com.tagplay.data.saf

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.data.db.TagPlayRepository
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.TagAction
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafFolderIndexerTest {
    private lateinit var database: TagPlayDatabase
    private lateinit var repository: TagPlayRepository

    private class FakeSafGateway(
        var grantCount: Int = 0,
        val persisted: MutableSet<Uri> = linkedSetOf(),
        var throwSecurityOnTake: Boolean = false,
        var throwSecurityOnQuery: Boolean = false,
        val treeChildren: MutableMap<String, List<Array<Any?>>> = linkedMapOf(),
    ) : SafContentGateway {
        override fun persistedGrantCount(): Int = grantCount

        override fun persistedTreeUris(): Set<Uri> = persisted.toSet()

        override fun takePersistableReadPermission(treeUri: Uri) {
            if (throwSecurityOnTake) throw SecurityException("Permission Denial: No persistable grants")
            if (persisted.add(treeUri)) {
                grantCount++
            }
        }

        override fun releasePersistableReadPermission(treeUri: Uri) {
            if (persisted.remove(treeUri)) {
                grantCount = (grantCount - 1).coerceAtLeast(0)
            }
        }

        override fun queryChildren(
            treeUri: Uri,
            parentDocumentId: String,
            projection: Array<String>,
        ): Cursor? {
            if (throwSecurityOnQuery) throw SecurityException("Permission revoked on tree")
            val rows = treeChildren[parentDocumentId] ?: return MatrixCursor(projection)
            return MatrixCursor(projection).apply {
                for (row in rows) {
                    addRow(row)
                }
            }
        }

        override fun getTreeDocumentId(treeUri: Uri): String = "primary:Hoerspiele"

        override fun buildDocumentUriUsingTree(
            treeUri: Uri,
            documentId: String,
        ): Uri = Uri.parse("$treeUri/document/$documentId")
    }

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
    fun `indexes nested directories via DocumentsContract sorts naturally and auto-relinks missing mappings`() =
        runTest {
            val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AHoerspiele")
            val gateway =
                FakeSafGateway().apply {
                    treeChildren["primary:Hoerspiele"] =
                        listOf(
                            arrayOf("doc_dir_pumuckl", "Pumuckl", DocumentsContract.Document.MIME_TYPE_DIR, 0L, 100L),
                            arrayOf("doc_notes", "readme.txt", "text/plain", 50L, 100L),
                        )
                    treeChildren["doc_dir_pumuckl"] =
                        listOf(
                            arrayOf("doc_10", "folge_10.mp3", "audio/mpeg", 1000L, 200L),
                            arrayOf("doc_2", "folge_2.mp3", "audio/mpeg", 2000L, 200L),
                            arrayOf("doc_1", "folge_1.mp3", "audio/mpeg", 3000L, 200L),
                        )
                }

            val missingMapping =
                TagMapping(
                    id = "map-pumuckl-2",
                    tagKey = "uid:E0040332350121E7",
                    label = "Pumuckl 2",
                    action =
                        TagAction(
                            type = TagActionType.LOCAL_AUDIO,
                            relativePath = "Pumuckl/folge_2.mp3",
                            fileName = "folge_2.mp3",
                            fileSizeBytes = 2000L,
                        ),
                    createdAt = "2026-11-30T09:00:00Z",
                    updatedAt = "2026-11-30T09:00:00Z",
                )
            repository.upsertMapping(missingMapping, RelinkStatus.MISSING_FILE)

            val indexer = SafFolderIndexer(gateway, database, repository, manufacturerProvider = { "Google" })
            val summary =
                assertIs<Result.Ok<SafIndexSummary>>(
                    indexer.registerAndIndexFolder(treeUri, "Hoerspiele", "2026-11-30T10:00:00Z"),
                ).value

            assertEquals(3, summary.indexedFileCount)
            assertEquals(1, summary.newlyRelinkedMappings)
            assertEquals(1, summary.persistedGrantCount)

            val indexed = database.safMediaDao().getAllMedia()
            assertEquals(3, indexed.size)
            assertTrue(indexed.none { it.fileName == "readme.txt" })

            // Verify natural ordering directly
            val naturallySorted = indexed.map { it.relativePath }.sortedWith(NaturalPathComparator)
            assertEquals(
                listOf("Pumuckl/folge_1.mp3", "Pumuckl/folge_2.mp3", "Pumuckl/folge_10.mp3"),
                naturallySorted,
            )

            // Verify auto-relink resolved the missing mapping
            val relinked = repository.getMappingByTagKey("uid:E0040332350121E7").getOrNull()
            assertEquals(RelinkStatus.LINKED, relinked?.relinkStatus)
        }

    @Test
    fun `enforces 512 persisted grant limit and releases unused grants cleanly`() =
        runTest {
            val staleUri = Uri.parse("content://com.android.externalstorage.documents/tree/stale")
            val activeUri = Uri.parse("content://com.android.externalstorage.documents/tree/active")
            val newUri = Uri.parse("content://com.android.externalstorage.documents/tree/new")
            val gateway =
                FakeSafGateway(
                    grantCount = SafFolderIndexer.MAX_PERSISTED_URI_GRANTS,
                    persisted = linkedSetOf(staleUri, activeUri),
                )
            val indexer = SafFolderIndexer(gateway, database)

            assertEquals(
                TagPlayErrorCode.ERR_MEDIA_SAF_GRANT_LIMIT,
                indexer.registerAndIndexFolder(newUri, "New", "2026-11-30T10:00:00Z").errorOrNull()?.code,
            )

            val released = indexer.releaseUnusedGrants(setOf(activeUri))
            assertEquals(1, released)
            assertEquals(511, gateway.persistedGrantCount())

            assertEquals(
                TagPlayErrorCode.ERR_MEDIA_PICKER_ABORTED,
                indexer.registerAndIndexFolder(null, "Canceled", "2026-11-30T10:00:00Z").errorOrNull()?.code,
            )
        }

    @Test
    fun `distinguishes Samsung ExternalStorage SAF bug from generic permission revocation`() =
        runTest {
            val extUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")
            val gateway = FakeSafGateway(throwSecurityOnQuery = true)

            val samsungIndexer = SafFolderIndexer(gateway, database, manufacturerProvider = { "samsung" })
            assertEquals(
                TagPlayErrorCode.ERR_MEDIA_SAMSUNG_EXT_STORAGE_BUG,
                samsungIndexer.indexFolderTree(extUri, "Music", "2026-11-30T10:00:00Z").errorOrNull()?.code,
            )

            val pixelIndexer = SafFolderIndexer(gateway, database, manufacturerProvider = { "Google" })
            assertEquals(
                TagPlayErrorCode.ERR_MEDIA_PERMISSION_REVOKED,
                pixelIndexer.indexFolderTree(extUri, "Music", "2026-11-30T10:00:00Z").errorOrNull()?.code,
            )
        }
}
