package com.tagplay.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.tagplay.domain.model.TagAction
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.IndexedMediaItem
import com.tagplay.domain.relink.RelinkCandidate
import com.tagplay.domain.relink.RelinkStatus
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Entity(
    tableName = "tag_mappings",
    indices = [
        Index(value = ["tag_key"], unique = true),
        Index(value = ["label"]),
    ],
)
data class TagMappingEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "tag_key")
    val tagKey: String,
    val label: String,
    @ColumnInfo(name = "action_type")
    val actionType: String,
    @ColumnInfo(name = "action_json")
    val actionJson: String,
    val enabled: Boolean,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
    @ColumnInfo(name = "cover_uri")
    val coverUri: String? = null,
    @ColumnInfo(name = "accent_color_hex")
    val accentColorHex: String? = null,
    @ColumnInfo(name = "relink_status")
    val relinkStatus: String = RelinkStatus.LINKED.name,
    @ColumnInfo(name = "relink_candidates_json")
    val relinkCandidatesJson: String? = null,
    @ColumnInfo(name = "play_count")
    val playCount: Int = 0,
    @ColumnInfo(name = "last_played_at")
    val lastPlayedAt: String? = null,
)

@Entity(
    tableName = "scan_history",
    indices = [
        Index(value = ["scanned_at"]),
        Index(value = ["tag_key"]),
    ],
)
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "tag_key")
    val tagKey: String,
    @ColumnInfo(name = "mapping_id")
    val mappingId: String? = null,
    @ColumnInfo(name = "label_snapshot")
    val labelSnapshot: String? = null,
    val outcome: String,
    @ColumnInfo(name = "error_code")
    val errorCode: String? = null,
    @ColumnInfo(name = "scanned_at")
    val scannedAt: String,
)

@Entity(tableName = "playback_resume")
data class PlaybackResumeEntity(
    @PrimaryKey
    @ColumnInfo(name = "mapping_id")
    val mappingId: String,
    @ColumnInfo(name = "media_uri")
    val mediaUri: String,
    @ColumnInfo(name = "track_index")
    val trackIndex: Int = 0,
    @ColumnInfo(name = "position_ms")
    val positionMs: Long = 0L,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0L,
    @ColumnInfo(name = "updated_at")
    val updatedAt: String,
)

@Entity(tableName = "saf_roots")
data class SafRootEntity(
    @PrimaryKey
    @ColumnInfo(name = "tree_uri")
    val treeUri: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "added_at")
    val addedAt: String,
    @ColumnInfo(name = "last_indexed_at")
    val lastIndexedAt: String? = null,
    @ColumnInfo(name = "file_count")
    val fileCount: Int = 0,
)

@Entity(
    tableName = "media_index",
    foreignKeys = [
        ForeignKey(
            entity = SafRootEntity::class,
            parentColumns = ["tree_uri"],
            childColumns = ["root_tree_uri"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["root_tree_uri"]),
        Index(value = ["relative_path"]),
        Index(value = ["file_name", "file_size_bytes"]),
    ],
)
data class MediaIndexEntity(
    @PrimaryKey
    @ColumnInfo(name = "document_uri")
    val documentUri: String,
    @ColumnInfo(name = "root_tree_uri")
    val rootTreeUri: String,
    @ColumnInfo(name = "relative_path")
    val relativePath: String,
    @ColumnInfo(name = "file_name")
    val fileName: String,
    @ColumnInfo(name = "file_size_bytes")
    val fileSizeBytes: Long,
    @ColumnInfo(name = "mime_type")
    val mimeType: String,
    @ColumnInfo(name = "last_modified_ms")
    val lastModifiedMs: Long = 0L,
)

object EntityMappers {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun TagMapping.toEntity(
        relinkStatus: RelinkStatus = RelinkStatus.LINKED,
        relinkCandidates: List<RelinkCandidate> = emptyList(),
        playCount: Int = 0,
        lastPlayedAt: String? = null,
    ): TagMappingEntity =
        TagMappingEntity(
            id = id,
            tagKey = tagKey,
            label = label,
            actionType = action.type.name,
            actionJson = json.encodeToString(TagAction.serializer(), action),
            enabled = enabled,
            createdAt = createdAt,
            updatedAt = updatedAt,
            coverUri = coverUri,
            accentColorHex = accentColorHex,
            relinkStatus = relinkStatus.name,
            relinkCandidatesJson =
                relinkCandidates
                    .takeIf { it.isNotEmpty() }
                    ?.let { json.encodeToString(ListSerializer(RelinkCandidate.serializer()), it) },
            playCount = playCount,
            lastPlayedAt = lastPlayedAt,
        )

    fun TagMappingEntity.toDomain(): TagMapping =
        TagMapping(
            id = id,
            tagKey = tagKey,
            label = label,
            action = json.decodeFromString(TagAction.serializer(), actionJson),
            enabled = enabled,
            createdAt = createdAt,
            updatedAt = updatedAt,
            coverUri = coverUri,
            accentColorHex = accentColorHex,
        )

    fun TagMappingEntity.relinkStatusEnum(): RelinkStatus =
        RelinkStatus.entries.firstOrNull { it.name == relinkStatus } ?: RelinkStatus.LINKED

    fun TagMappingEntity.relinkCandidates(): List<RelinkCandidate> =
        relinkCandidatesJson?.let {
            json.decodeFromString(ListSerializer(RelinkCandidate.serializer()), it)
        } ?: emptyList()

    fun TagMappingEntity.decodeRelinkCandidates(): List<RelinkCandidate> {
        val raw = relinkCandidatesJson ?: return emptyList()
        return try {
            json.decodeFromString(ListSerializer(RelinkCandidate.serializer()), raw)
        } catch (_: kotlinx.serialization.SerializationException) {
            emptyList()
        }
    }

    fun MediaIndexEntity.toDomain(): IndexedMediaItem =
        IndexedMediaItem(
            documentUri = documentUri,
            rootTreeUri = rootTreeUri,
            relativePath = relativePath,
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            mimeType = mimeType,
        )
}
