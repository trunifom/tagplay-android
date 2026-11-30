package com.tagplay.data.db

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import com.tagplay.data.db.EntityMappers.toDomain
import com.tagplay.data.db.EntityMappers.toEntity
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkEngine
import com.tagplay.domain.relink.RelinkStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class StoredTagMapping(
    val mapping: TagMapping,
    val relinkStatus: RelinkStatus,
    val playCount: Int,
    val lastPlayedAt: String?,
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

    private fun toStoredMapping(entity: TagMappingEntity): StoredTagMapping =
        StoredTagMapping(
            mapping = entity.toDomain(),
            relinkStatus =
                RelinkStatus.entries.firstOrNull { it.name == entity.relinkStatus } ?: RelinkStatus.LINKED,
            playCount = entity.playCount,
            lastPlayedAt = entity.lastPlayedAt,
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
