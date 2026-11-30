package com.tagplay.data.backup

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import com.tagplay.data.db.EntityMappers.toDomain
import com.tagplay.data.db.EntityMappers.toEntity
import com.tagplay.data.db.ScanHistoryEntity
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.domain.config.ConfigRepository
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkEngine
import com.tagplay.domain.relink.RelinkOutcome
import com.tagplay.domain.relink.RelinkStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
enum class BackupPlatform {
    @SerialName("pwa")
    PWA,

    @SerialName("android")
    ANDROID,
}

@Serializable
data class BackupHistoryEntry(
    val tagKey: String,
    val mappingId: String? = null,
    val labelSnapshot: String? = null,
    val outcome: String = "matched",
    val errorCode: String? = null,
    val scannedAt: String,
)

/**
 * Backup Envelope v1 matching schemas/backup.v1.schema.json for lossless exchange
 * between tagplay-web (PWA) and tagplay-android (Native Kotlin).
 */
@Serializable
data class BackupEnvelopeV1(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAt: String,
    val sourcePlatform: BackupPlatform,
    val appVersion: String,
    val settingsOverrides: JsonObject? = null,
    val mappings: List<TagMapping>,
    val history: List<BackupHistoryEntry> = emptyList(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

enum class BackupImportMode {
    REPLACE,
    MERGE,
}

data class BackupImportReport(
    val sourcePlatform: BackupPlatform,
    val importedMappings: Int,
    val linkedCount: Int,
    val needsConfirmationCount: Int,
    val missingFileCount: Int,
    val importedHistoryCount: Int,
    val settingsImported: Boolean,
    val warning: TagPlayError? = null,
)

/**
 * Handles JSON v1 backup export/import with schema validation, transactional Room persistence,
 * and automatic 3-stage local media re-linking.
 */
class BackupManager(
    private val database: TagPlayDatabase,
    private val configRepository: ConfigRepository? = null,
    private val json: Json = DefaultBackupJson,
) {
    suspend fun exportBackup(
        appVersion: String,
        exportedAtIso: String,
        includeHistory: Boolean = true,
    ): DomainResult<String> =
        try {
            val mappings = database.tagMappingDao().getAll().map { it.toDomain() }
            val history =
                if (includeHistory) {
                    database.scanHistoryDao().getAll().map { entity ->
                        BackupHistoryEntry(
                            tagKey = entity.tagKey,
                            mappingId = entity.mappingId,
                            labelSnapshot = entity.labelSnapshot,
                            outcome = entity.outcome,
                            errorCode = entity.errorCode,
                            scannedAt = entity.scannedAt,
                        )
                    }
                } else {
                    emptyList()
                }

            val settingsOverrides =
                configRepository
                    ?.exportOverridesJson()
                    ?.let { raw -> json.parseToJsonElement(raw) as? JsonObject }
                    ?.takeIf { it.isNotEmpty() }

            val envelope =
                BackupEnvelopeV1(
                    schemaVersion = BackupEnvelopeV1.CURRENT_SCHEMA_VERSION,
                    exportedAt = exportedAtIso,
                    sourcePlatform = BackupPlatform.ANDROID,
                    appVersion = appVersion,
                    settingsOverrides = settingsOverrides,
                    mappings = mappings,
                    history = history,
                )
            Result.Ok(json.encodeToString(BackupEnvelopeV1.serializer(), envelope))
        } catch (ex: SQLiteException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED, ex.message))
        } catch (ex: SerializationException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, ex.message))
        } catch (ex: IllegalStateException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED, ex.message))
        }

    suspend fun importBackup(
        rawJson: String,
        mode: BackupImportMode = BackupImportMode.MERGE,
    ): DomainResult<BackupImportReport> =
        when (val parsed = parseAndValidateEnvelope(rawJson)) {
            is Result.Ok -> persistImportedEnvelope(parsed.value, mode)
            is Result.Err -> parsed
        }

    private fun parseAndValidateEnvelope(rawJson: String): DomainResult<BackupEnvelopeV1> {
        val rootObject = parseJsonObject(rawJson)
        if (rootObject is Result.Err) return rootObject

        val obj = (rootObject as Result.Ok).value
        val schemaCheck = validateSchemaVersion(obj)
        if (schemaCheck is Result.Err) return schemaCheck

        return decodeAndValidateMappings(obj)
    }

    private fun parseJsonObject(rawJson: String): DomainResult<JsonObject> =
        try {
            val element = json.parseToJsonElement(rawJson)
            if (element is JsonObject) {
                Result.Ok(element)
            } else {
                Result.Err(
                    TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, "Backup root must be a JSON object"),
                )
            }
        } catch (ex: SerializationException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, ex.message))
        } catch (ex: IllegalArgumentException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, ex.message))
        }

    private fun validateSchemaVersion(obj: JsonObject): DomainResult<Int> {
        val schemaVersion = obj["schemaVersion"]?.toString()?.toIntOrNull()
        return when {
            schemaVersion == null -> {
                Result.Err(
                    TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, "Missing or invalid schemaVersion"),
                )
            }

            schemaVersion != BackupEnvelopeV1.CURRENT_SCHEMA_VERSION -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_BACKUP_UNSUPPORTED_SCHEMA,
                        "Unsupported backup schemaVersion=$schemaVersion",
                    ),
                )
            }

            else -> {
                Result.Ok(schemaVersion)
            }
        }
    }

    private fun decodeAndValidateMappings(obj: JsonObject): DomainResult<BackupEnvelopeV1> {
        val envelope =
            try {
                json.decodeFromJsonElement(BackupEnvelopeV1.serializer(), obj)
            } catch (ex: SerializationException) {
                return Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, ex.message))
            } catch (ex: IllegalArgumentException) {
                return Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, ex.message))
            }

        val invalidReason = findInvalidMappingReason(envelope.mappings)
        return if (invalidReason != null) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, invalidReason))
        } else {
            Result.Ok(envelope)
        }
    }

    private fun findInvalidMappingReason(mappings: List<TagMapping>): String? =
        mappings.firstNotNullOfOrNull { mapping ->
            when {
                mapping.id.isBlank() -> {
                    "Mapping has blank id"
                }

                mapping.label.isBlank() -> {
                    "Mapping '${mapping.id}' has blank label"
                }

                !TAG_KEY_REGEX.matches(mapping.tagKey) -> {
                    "Mapping '${mapping.id}' has invalid tagKey '${mapping.tagKey}'"
                }

                else -> {
                    null
                }
            }
        }

    private suspend fun persistImportedEnvelope(
        envelope: BackupEnvelopeV1,
        mode: BackupImportMode,
    ): DomainResult<BackupImportReport> {
        val mediaIndex = database.safMediaDao().getAllMedia().map { it.toDomain() }
        val relinkedOutcomes = envelope.mappings.map { RelinkEngine.relink(it, mediaIndex) }

        val dbWrite = writeToDatabase(relinkedOutcomes, envelope.history, mode)
        if (dbWrite is Result.Err) return dbWrite

        val settingsImported = applySettingsOverrides(envelope.settingsOverrides)
        if (settingsImported is Result.Err) return settingsImported

        return Result.Ok(
            buildImportReport(
                sourcePlatform = envelope.sourcePlatform,
                relinkedOutcomes = relinkedOutcomes,
                importedHistoryCount = envelope.history.size,
                settingsImported = (settingsImported as Result.Ok).value,
            ),
        )
    }

    private suspend fun writeToDatabase(
        relinkedOutcomes: List<RelinkOutcome>,
        history: List<BackupHistoryEntry>,
        mode: BackupImportMode,
    ): DomainResult<Unit> {
        val entities =
            relinkedOutcomes.map { outcome ->
                outcome.mapping.toEntity(
                    relinkStatus = outcome.status,
                    relinkCandidates = outcome.candidates,
                )
            }
        val historyEntities =
            history.map { entry ->
                ScanHistoryEntity(
                    tagKey = entry.tagKey,
                    mappingId = entry.mappingId,
                    labelSnapshot = entry.labelSnapshot,
                    outcome = entry.outcome,
                    errorCode = entry.errorCode,
                    scannedAt = entry.scannedAt,
                )
            }
        return try {
            database.withTransaction {
                if (mode == BackupImportMode.REPLACE) {
                    database.tagMappingDao().deleteAll()
                    database.scanHistoryDao().clearAll()
                }
                if (entities.isNotEmpty()) {
                    database.tagMappingDao().upsertAll(entities)
                }
                if (historyEntities.isNotEmpty()) {
                    database.scanHistoryDao().insertAll(historyEntities)
                }
            }
            Result.Ok(Unit)
        } catch (ex: SQLiteException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_DB_MIGRATION_FAILED, ex.message))
        } catch (ex: IllegalStateException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_DB_MIGRATION_FAILED, ex.message))
        }
    }

    private fun buildImportReport(
        sourcePlatform: BackupPlatform,
        relinkedOutcomes: List<RelinkOutcome>,
        importedHistoryCount: Int,
        settingsImported: Boolean,
    ): BackupImportReport {
        val linkedCount = relinkedOutcomes.count { it.status == RelinkStatus.LINKED }
        val needsConfirmationCount = relinkedOutcomes.count { it.status == RelinkStatus.NEEDS_CONFIRMATION }
        val missingFileCount = relinkedOutcomes.count { it.status == RelinkStatus.MISSING_FILE }
        val warning =
            if (needsConfirmationCount > 0 || missingFileCount > 0) {
                TagPlayError.of(
                    TagPlayErrorCode.ERR_BACKUP_PARTIAL_RELINK,
                    "needsConfirmation=$needsConfirmationCount, missingFile=$missingFileCount",
                )
            } else {
                null
            }
        return BackupImportReport(
            sourcePlatform = sourcePlatform,
            importedMappings = relinkedOutcomes.size,
            linkedCount = linkedCount,
            needsConfirmationCount = needsConfirmationCount,
            missingFileCount = missingFileCount,
            importedHistoryCount = importedHistoryCount,
            settingsImported = settingsImported,
            warning = warning,
        )
    }

    private suspend fun applySettingsOverrides(overrides: JsonObject?): DomainResult<Boolean> {
        val repo = configRepository ?: return Result.Ok(false)
        if (overrides == null || overrides.isEmpty()) {
            return Result.Ok(false)
        }
        val raw = json.encodeToString(JsonObject.serializer(), overrides)
        return when (val imported = repo.importOverridesJson(raw)) {
            is Result.Ok -> Result.Ok(true)
            is Result.Err -> imported
        }
    }

    companion object {
        private val TAG_KEY_REGEX = Regex("""^(uid:[0-9A-F]{8,20}|ndef:.+)$""")

        val DefaultBackupJson: Json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                prettyPrint = true
            }
    }
}
