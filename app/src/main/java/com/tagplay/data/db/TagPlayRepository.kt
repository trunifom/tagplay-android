package com.tagplay.data.db

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import com.tagplay.data.db.EntityMappers.decodeRelinkCandidates
import com.tagplay.data.db.EntityMappers.toDomain
import com.tagplay.data.db.EntityMappers.toEntity
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkCandidate
import com.tagplay.domain.relink.RelinkEngine
import com.tagplay.domain.relink.RelinkStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class StoredTagMapping(
    val mapping: TagMapping,
    val relinkStatus: RelinkStatus,
    val playCount: Int,
    val lastPlayedAt: String?,
    val relinkCandidates: List<RelinkCandidate> = emptyList(),
)

/**
 * Safe Room repository wrapping CRUD, search, history trimming, resume persistence,
 * and automatic re-linking in typed Result<T, TagPlayError>.
 */
class TagPlayRepository(
    private val database: TagPlayDatabase,
) {
    fun observeMappings(): Flow<List<StoredTagMapping>> =
        database.tagMappingDao().observeAll().map { list -> list.map(::toStoredMapping) }

    fun searchMappings(query: String): Flow<List<StoredTagMapping>> =
        database.tagMappingDao().search(query.trim()).map { list -> list.map(::toStoredMapping) }

    fun observeRecentHistory(limit: Int): Flow<List<ScanHistoryEntity>> = database.scanHistoryDao().observeRecent(limit)

    fun observeSafRoots(): Flow<List<SafRootEntity>> = database.safMediaDao().observeRoots()

    suspend fun getAllIndexedMedia(): DomainResult<List<com.tagplay.domain.relink.IndexedMediaItem>> =
        runDb { database.safMediaDao().getAllMedia().map { it.toDomain() } }

    suspend fun getMappingByTagKey(tagKey: String): DomainResult<StoredTagMapping?> =
        runDb { database.tagMappingDao().getByTagKey(tagKey)?.let(::toStoredMapping) }

    suspend fun upsertMapping(
        mapping: TagMapping,
        relinkStatus: RelinkStatus = RelinkStatus.LINKED,
    ): DomainResult<Unit> =
        runDb {
            database.tagMappingDao().upsert(mapping.toEntity(relinkStatus = relinkStatus))
        }

    suspend fun deleteMapping(id: String): DomainResult<Unit> =
        runDb {
            database.withTransaction {
                database.tagMappingDao().deleteById(id)
                database.playbackResumeDao().deleteByMappingId(id)
            }
        }

    suspend fun recordScanHistory(
        entry: ScanHistoryEntity,
        maxEntries: Int,
    ): DomainResult<Long> =
        runDb {
            database.withTransaction {
                val id = database.scanHistoryDao().insert(entry)
                database.scanHistoryDao().trimToMaxEntries(maxEntries)
                id
            }
        }

    suspend fun savePlaybackResume(resume: PlaybackResumeEntity): DomainResult<Unit> =
        runDb { database.playbackResumeDao().upsert(resume) }

    suspend fun getPlaybackResume(mappingId: String): DomainResult<PlaybackResumeEntity?> =
        runDb { database.playbackResumeDao().getByMappingId(mappingId) }

    suspend fun relinkAllUnresolvedMappings(updatedAtIso: String): DomainResult<Int> =
        runDb {
            val mediaIndex = database.safMediaDao().getAllMedia().map { it.toDomain() }
            val allMappings = database.tagMappingDao().getAll()
            var newlyLinked = 0
            database.withTransaction {
                for (entity in allMappings) {
                    if (entity.relinkStatus == RelinkStatus.LINKED.name) continue
                    val outcome = RelinkEngine.relink(entity.toDomain(), mediaIndex)
                    val updatedEntity =
                        outcome.mapping.toEntity(
                            relinkStatus = outcome.status,
                            relinkCandidates = outcome.candidates,
                            playCount = entity.playCount,
                            lastPlayedAt = entity.lastPlayedAt,
                        )
                    database.tagMappingDao().updateRelink(
                        id = entity.id,
                        status = updatedEntity.relinkStatus,
                        candidatesJson = updatedEntity.relinkCandidatesJson,
                        actionJson = updatedEntity.actionJson,
                        updatedAt = updatedAtIso,
                    )
                    if (outcome.status == RelinkStatus.LINKED) {
                        newlyLinked++
                    }
                }
            }
            newlyLinked
        }

    /**
     * Resolves an ambiguous [RelinkStatus.NEEDS_CONFIRMATION] mapping by binding it to the
     * user-selected [RelinkCandidate] inside a Room transaction and clearing pending candidates.
     */
    suspend fun confirmRelinkCandidate(
        mappingId: String,
        candidate: RelinkCandidate,
        updatedAtIso: String,
    ): DomainResult<Unit> =
        try {
            val existing =
                database.tagMappingDao().getAll().firstOrNull { it.id == mappingId }
                    ?: return Result.Err(
                        TagPlayError.of(
                            TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND,
                            "Mapping $mappingId not found for relink confirmation",
                        ),
                    )
            val domain = existing.toDomain()
            val updatedAction =
                if (domain.action.type == TagActionType.LOCAL_FOLDER_PLAYLIST) {
                    domain.action.copy(
                        folderTreeUri = candidate.rootTreeUri,
                        relativePath = candidate.relativePath,
                    )
                } else {
                    domain.action.copy(
                        documentUri = candidate.documentUri,
                        folderTreeUri = candidate.rootTreeUri,
                        relativePath = candidate.relativePath,
                        fileName = candidate.fileName,
                        fileSizeBytes = candidate.fileSizeBytes,
                    )
                }
            val updatedEntity =
                domain.copy(action = updatedAction, updatedAt = updatedAtIso).toEntity(
                    relinkStatus = RelinkStatus.LINKED,
                    relinkCandidates = emptyList(),
                    playCount = existing.playCount,
                    lastPlayedAt = existing.lastPlayedAt,
                )
            database.withTransaction {
                database.tagMappingDao().updateRelink(
                    id = existing.id,
                    status = updatedEntity.relinkStatus,
                    candidatesJson = null,
                    actionJson = updatedEntity.actionJson,
                    updatedAt = updatedAtIso,
                )
            }
            Result.Ok(Unit)
        } catch (ex: SQLiteException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED, ex.message))
        }

    private fun toStoredMapping(entity: TagMappingEntity): StoredTagMapping =
        StoredTagMapping(
            mapping = entity.toDomain(),
            relinkStatus =
                RelinkStatus.entries.firstOrNull { it.name == entity.relinkStatus } ?: RelinkStatus.LINKED,
            playCount = entity.playCount,
            lastPlayedAt = entity.lastPlayedAt,
            relinkCandidates = entity.decodeRelinkCandidates(),
        )

    private inline fun <T> runDb(block: () -> T): DomainResult<T> =
        try {
            Result.Ok(block())
        } catch (ex: SQLiteException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_DB_MIGRATION_FAILED, ex.message))
        } catch (ex: IllegalStateException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_DB_MIGRATION_FAILED, ex.message))
        }
}
