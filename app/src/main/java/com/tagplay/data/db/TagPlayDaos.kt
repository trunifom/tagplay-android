package com.tagplay.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TagMappingDao {
    @Query("SELECT * FROM tag_mappings ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<TagMappingEntity>>

    @Query("SELECT * FROM tag_mappings WHERE tag_key = :tagKey LIMIT 1")
    fun observeByTagKey(tagKey: String): Flow<TagMappingEntity?>

    @Query("SELECT * FROM tag_mappings ORDER BY updated_at DESC")
    suspend fun getAll(): List<TagMappingEntity>

    @Query("SELECT * FROM tag_mappings WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TagMappingEntity?

    @Query("SELECT * FROM tag_mappings WHERE tag_key = :tagKey LIMIT 1")
    suspend fun getByTagKey(tagKey: String): TagMappingEntity?

    @Query(
        "SELECT * FROM tag_mappings " +
            "WHERE label LIKE '%' || :query || '%' OR tag_key LIKE '%' || :query || '%' " +
            "ORDER BY updated_at DESC",
    )
    fun search(query: String): Flow<List<TagMappingEntity>>

    @Upsert
    suspend fun upsert(entity: TagMappingEntity)

    @Upsert
    suspend fun upsertAll(entities: List<TagMappingEntity>)

    @Query(
        "UPDATE tag_mappings SET relink_status = :status, relink_candidates_json = :candidatesJson, " +
            "action_json = :actionJson, updated_at = :updatedAt WHERE id = :id",
    )
    suspend fun updateRelink(
        id: String,
        status: String,
        candidatesJson: String?,
        actionJson: String,
        updatedAt: String,
    )

    @Query("UPDATE tag_mappings SET play_count = play_count + 1, last_played_at = :playedAt WHERE id = :id")
    suspend fun recordPlay(
        id: String,
        playedAt: String,
    )

    @Query("DELETE FROM tag_mappings WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tag_mappings")
    suspend fun deleteAll()
}

@Dao
interface ScanHistoryDao {
    @Query("SELECT * FROM scan_history ORDER BY id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ScanHistoryEntity>>

    @Query("SELECT * FROM scan_history ORDER BY id DESC")
    suspend fun getAll(): List<ScanHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ScanHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<ScanHistoryEntity>)

    @Query(
        "DELETE FROM scan_history WHERE id NOT IN (" +
            "SELECT id FROM scan_history ORDER BY id DESC LIMIT :maxEntries)",
    )
    suspend fun trimToMaxEntries(maxEntries: Int)

    @Query("DELETE FROM scan_history")
    suspend fun clearAll()
}

@Dao
interface PlaybackResumeDao {
    @Query("SELECT * FROM playback_resume WHERE mapping_id = :mappingId LIMIT 1")
    fun observeByMappingId(mappingId: String): Flow<PlaybackResumeEntity?>

    @Query("SELECT * FROM playback_resume WHERE mapping_id = :mappingId LIMIT 1")
    suspend fun getByMappingId(mappingId: String): PlaybackResumeEntity?

    @Upsert
    suspend fun upsert(entity: PlaybackResumeEntity)

    @Query("DELETE FROM playback_resume WHERE mapping_id = :mappingId")
    suspend fun deleteByMappingId(mappingId: String)
}

@Dao
interface SafMediaDao {
    @Query("SELECT * FROM saf_roots ORDER BY display_name ASC")
    fun observeRoots(): Flow<List<SafRootEntity>>

    @Query("SELECT * FROM saf_roots ORDER BY display_name ASC")
    suspend fun getRoots(): List<SafRootEntity>

    @Upsert
    suspend fun upsertRoot(root: SafRootEntity)

    @Query("DELETE FROM saf_roots WHERE tree_uri = :treeUri")
    suspend fun deleteRoot(treeUri: String)

    @Query("SELECT * FROM media_index ORDER BY relative_path ASC")
    suspend fun getAllMedia(): List<MediaIndexEntity>

    @Query("SELECT * FROM media_index WHERE root_tree_uri = :rootTreeUri ORDER BY relative_path ASC")
    suspend fun getMediaByRoot(rootTreeUri: String): List<MediaIndexEntity>

    @Query("SELECT * FROM media_index WHERE LOWER(relative_path) = LOWER(:relativePath)")
    suspend fun findByRelativePath(relativePath: String): List<MediaIndexEntity>

    @Query(
        "SELECT * FROM media_index WHERE LOWER(file_name) = LOWER(:fileName) AND file_size_bytes = :sizeBytes",
    )
    suspend fun findByFileNameAndSize(
        fileName: String,
        sizeBytes: Long,
    ): List<MediaIndexEntity>

    @Query("SELECT * FROM media_index WHERE LOWER(file_name) = LOWER(:fileName)")
    suspend fun findByFileName(fileName: String): List<MediaIndexEntity>

    @Query("DELETE FROM media_index WHERE root_tree_uri = :rootTreeUri")
    suspend fun deleteMediaByRoot(rootTreeUri: String)

    @Upsert
    suspend fun upsertAllMedia(items: List<MediaIndexEntity>)

    @Query("SELECT COUNT(*) FROM media_index")
    suspend fun countAllMedia(): Int

    @Transaction
    suspend fun replaceMediaForRoot(
        root: SafRootEntity,
        items: List<MediaIndexEntity>,
    ) {
        upsertRoot(root)
        deleteMediaByRoot(root.treeUri)
        if (items.isNotEmpty()) {
            upsertAllMedia(items)
        }
    }
}
