package com.tagplay.data.saf

import android.content.ContentResolver
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import com.tagplay.data.db.MediaIndexEntity
import com.tagplay.data.db.SafRootEntity
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.data.db.TagPlayRepository
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SafIndexSummary(
    val treeUri: String,
    val displayName: String,
    val indexedFileCount: Int,
    val newlyRelinkedMappings: Int,
    val persistedGrantCount: Int,
)

/**
 * Gateway over Android ContentResolver + DocumentsContract so recursive SAF indexing
 * and < 512 grant monitoring are 100% testable with MatrixCursor mocks.
 */
interface SafContentGateway {
    fun persistedGrantCount(): Int

    fun persistedTreeUris(): Set<Uri>

    fun takePersistableReadPermission(treeUri: Uri)

    fun releasePersistableReadPermission(treeUri: Uri)

    fun queryChildren(
        treeUri: Uri,
        parentDocumentId: String,
        projection: Array<String>,
    ): Cursor?

    fun getTreeDocumentId(treeUri: Uri): String

    fun buildDocumentUriUsingTree(
        treeUri: Uri,
        documentId: String,
    ): Uri
}

class AndroidSafContentGateway(
    private val contentResolver: ContentResolver,
) : SafContentGateway {
    override fun persistedGrantCount(): Int = contentResolver.persistedUriPermissions.size

    override fun persistedTreeUris(): Set<Uri> =
        contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri }
            .toSet()

    override fun takePersistableReadPermission(treeUri: Uri) {
        contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun releasePersistableReadPermission(treeUri: Uri) {
        contentResolver.releasePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun queryChildren(
        treeUri: Uri,
        parentDocumentId: String,
        projection: Array<String>,
    ): Cursor? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        return contentResolver.query(childrenUri, projection, null, null, null)
    }

    override fun getTreeDocumentId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

    override fun buildDocumentUriUsingTree(
        treeUri: Uri,
        documentId: String,
    ): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
}

/**
 * Natural alphanumeric path comparator so "folge_2.mp3" sorts before "folge_10.mp3".
 */
object NaturalPathComparator : Comparator<String> {
    private val TOKEN_REGEX = Regex("""(\d+|\D+)""")

    override fun compare(
        a: String,
        b: String,
    ): Int {
        val tokensA = TOKEN_REGEX.findAll(a.lowercase()).map { it.value }.toList()
        val tokensB = TOKEN_REGEX.findAll(b.lowercase()).map { it.value }.toList()
        val count = minOf(tokensA.size, tokensB.size)
        for (i in 0 until count) {
            val partA = tokensA[i]
            val partB = tokensB[i]
            val numA = partA.toBigIntegerOrNull()
            val numB = partB.toBigIntegerOrNull()
            val cmp =
                if (numA != null && numB != null) {
                    numA.compareTo(numB)
                } else {
                    partA.compareTo(partB)
                }
            if (cmp != 0) return cmp
        }
        return tokensA.size.compareTo(tokensB.size)
    }
}

/**
 * Folder-First SAF Indexer using direct DocumentsContract.buildChildDocumentsUriUsingTree()
 * queries (NEVER slow DocumentFile.listFiles()), enforcing the Android 11+ 512-grant limit,
 * caching results in Room (saf_roots, media_index), and mapping Samsung/SAF SecurityExceptions.
 */
class SafFolderIndexer(
    private val gateway: SafContentGateway,
    private val database: TagPlayDatabase,
    private val repository: TagPlayRepository? = null,
    private val manufacturerProvider: () -> String = { Build.MANUFACTURER.orEmpty() },
) {
    fun createOpenFolderTreeIntent(): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
        }

    suspend fun registerAndIndexFolder(
        treeUri: Uri?,
        displayName: String,
        nowIso: String,
    ): DomainResult<SafIndexSummary> {
        if (treeUri == null) {
            return Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_PICKER_ABORTED, "Folder picker aborted"))
        }

        val grantCheck = ensurePersistableGrant(treeUri)
        if (grantCheck is Result.Err) return grantCheck

        return indexFolderTree(treeUri, displayName, nowIso)
    }

    suspend fun removeFolderRoot(treeUri: Uri): DomainResult<Unit> =
        withContext(Dispatchers.IO) {
            try {
                database.safMediaDao().deleteRoot(treeUri.toString())
                if (treeUri in gateway.persistedTreeUris()) {
                    gateway.releasePersistableReadPermission(treeUri)
                }
                Result.Ok(Unit)
            } catch (ex: SecurityException) {
                Result.Err(mapSecurityException(treeUri, ex))
            } catch (ex: SQLiteException) {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_DB_MIGRATION_FAILED, ex.message))
            }
        }

    /** Number of persisted URI grants currently held by the app (Android limit: 512). */
    fun persistedGrantCount(): Int = gateway.persistedGrantCount()

    fun releaseUnusedGrants(activeRootUris: Set<Uri>): Int {
        var released = 0
        for (persisted in gateway.persistedTreeUris()) {
            if (persisted !in activeRootUris) {
                try {
                    gateway.releasePersistableReadPermission(persisted)
                    released++
                } catch (_: SecurityException) {
                    // Best-effort cleanup of stale grants
                }
            }
        }
        return released
    }

    suspend fun indexFolderTree(
        treeUri: Uri,
        displayName: String,
        nowIso: String,
    ): DomainResult<SafIndexSummary> =
        withContext(Dispatchers.IO) {
            val collected =
                when (val traversed = traverseTree(treeUri)) {
                    is Result.Ok -> traversed.value
                    is Result.Err -> return@withContext traversed
                }

            val sortedItems =
                collected.sortedWith { left, right ->
                    NaturalPathComparator.compare(left.relativePath, right.relativePath)
                }

            val rootEntity =
                SafRootEntity(
                    treeUri = treeUri.toString(),
                    displayName = displayName.ifBlank { treeUri.lastPathSegment ?: "Ordner" },
                    addedAt = nowIso,
                    lastIndexedAt = nowIso,
                    fileCount = sortedItems.size,
                )

            try {
                database.safMediaDao().replaceMediaForRoot(rootEntity, sortedItems)
            } catch (ex: SQLiteException) {
                return@withContext Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_DB_MIGRATION_FAILED, ex.message))
            }

            val relinkedCount = repository?.relinkAllUnresolvedMappings(nowIso)?.getOrNull() ?: 0
            Result.Ok(
                SafIndexSummary(
                    treeUri = rootEntity.treeUri,
                    displayName = rootEntity.displayName,
                    indexedFileCount = sortedItems.size,
                    newlyRelinkedMappings = relinkedCount,
                    persistedGrantCount = gateway.persistedGrantCount(),
                ),
            )
        }

    private fun ensurePersistableGrant(treeUri: Uri): DomainResult<Unit> {
        val alreadyPersisted = treeUri in gateway.persistedTreeUris()
        if (!alreadyPersisted && gateway.persistedGrantCount() >= MAX_PERSISTED_URI_GRANTS) {
            val detail =
                "Android persisted URI grant limit reached " +
                    "(${gateway.persistedGrantCount()}/$MAX_PERSISTED_URI_GRANTS)"
            return Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_SAF_GRANT_LIMIT, detail))
        }
        return try {
            gateway.takePersistableReadPermission(treeUri)
            Result.Ok(Unit)
        } catch (ex: SecurityException) {
            Result.Err(mapSecurityException(treeUri, ex))
        }
    }

    private fun traverseTree(treeUri: Uri): DomainResult<List<MediaIndexEntity>> =
        try {
            val rootDocId = gateway.getTreeDocumentId(treeUri)
            val queue = ArrayDeque<Pair<String, String>>()
            val visited = hashSetOf<String>()
            val items = mutableListOf<MediaIndexEntity>()

            queue.addLast(rootDocId to "")
            visited.add(rootDocId)

            while (queue.isNotEmpty()) {
                val (currentDocId, currentPrefix) = queue.removeFirst()
                scanDirectory(treeUri, currentDocId, currentPrefix, queue, visited, items)
            }
            Result.Ok(items)
        } catch (ex: SecurityException) {
            Result.Err(mapSecurityException(treeUri, ex))
        } catch (ex: IllegalArgumentException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, ex.message))
        }

    private data class SafCursorEntry(
        val docId: String,
        val name: String,
        val mime: String,
        val size: Long,
        val lastModified: Long,
    )

    private fun scanDirectory(
        treeUri: Uri,
        parentDocId: String,
        prefix: String,
        queue: ArrayDeque<Pair<String, String>>,
        visited: MutableSet<String>,
        outItems: MutableList<MediaIndexEntity>,
    ) {
        gateway.queryChildren(treeUri, parentDocId, DOCUMENT_PROJECTION)?.use { cursor ->
            val columns = CursorColumns.from(cursor)
            while (cursor.moveToNext()) {
                val entry = readCursorEntry(cursor, columns) ?: continue
                val relativePath = if (prefix.isEmpty()) entry.name else "$prefix/${entry.name}"
                if (entry.mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (visited.add(entry.docId)) {
                        queue.addLast(entry.docId to relativePath)
                    }
                } else if (isSupportedMedia(entry.mime, entry.name)) {
                    val docUri = gateway.buildDocumentUriUsingTree(treeUri, entry.docId)
                    outItems +=
                        MediaIndexEntity(
                            documentUri = docUri.toString(),
                            rootTreeUri = treeUri.toString(),
                            relativePath = relativePath,
                            fileName = entry.name,
                            fileSizeBytes = entry.size,
                            mimeType = entry.mime,
                            lastModifiedMs = entry.lastModified,
                        )
                }
            }
        }
    }

    private data class CursorColumns(
        val id: Int,
        val name: Int,
        val mime: Int,
        val size: Int,
        val modified: Int,
    ) {
        companion object {
            fun from(cursor: Cursor): CursorColumns =
                CursorColumns(
                    id = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                    name = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    mime = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE),
                    size = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE),
                    modified = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                )
        }
    }

    private fun readCursorEntry(
        cursor: Cursor,
        columns: CursorColumns,
    ): SafCursorEntry? {
        if (columns.id < 0) return null
        return SafCursorEntry(
            docId = cursor.getString(columns.id).orEmpty(),
            name = cursor.getStringOrEmpty(columns.name),
            mime = cursor.getStringOrEmpty(columns.mime),
            size = cursor.getLongOrZero(columns.size),
            lastModified = cursor.getLongOrZero(columns.modified),
        )
    }

    private fun Cursor.getStringOrEmpty(index: Int): String = if (index >= 0) getString(index).orEmpty() else ""

    private fun Cursor.getLongOrZero(index: Int): Long = if (index >= 0 && !isNull(index)) getLong(index) else 0L

    private fun isSupportedMedia(
        mimeType: String,
        fileName: String,
    ): Boolean {
        val lowerMime = mimeType.lowercase()
        if (lowerMime.startsWith("audio/") || lowerMime.startsWith("video/")) {
            return true
        }
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return ext in FALLBACK_MEDIA_EXTENSIONS
    }

    private fun mapSecurityException(
        treeUri: Uri,
        ex: SecurityException,
    ): TagPlayError {
        val isSamsung = manufacturerProvider().equals("samsung", ignoreCase = true)
        val isExternalStorageProvider = treeUri.authority == EXTERNAL_STORAGE_AUTHORITY
        val detail = ex.message.orEmpty()
        return if (isSamsung && isExternalStorageProvider) {
            TagPlayError.of(
                TagPlayErrorCode.ERR_MEDIA_SAMSUNG_EXT_STORAGE_BUG,
                "Samsung ExternalStorage SAF SecurityException on $treeUri: $detail",
            )
        } else {
            TagPlayError.of(
                TagPlayErrorCode.ERR_MEDIA_PERMISSION_REVOKED,
                "SAF permission revoked for $treeUri: $detail",
            )
        }
    }

    companion object {
        const val MAX_PERSISTED_URI_GRANTS = 512
        const val SOFT_GRANT_WARNING_THRESHOLD = 480
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

        val DOCUMENT_PROJECTION: Array<String> =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )

        private val FALLBACK_MEDIA_EXTENSIONS =
            setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav", "mp4", "mkv", "webm")
    }
}
