package com.tagplay.domain.error

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Typed domain result matching the TagPlay error-handling contract (no silent catches).
 */
sealed interface Result<out T, out E> {
    data class Ok<out T>(
        val value: T,
    ) : Result<T, Nothing>

    data class Err<out E>(
        val error: E,
    ) : Result<Nothing, E>

    val isOk: Boolean
        get() = this is Ok

    val isErr: Boolean
        get() = this is Err

    fun getOrNull(): T? = (this as? Ok)?.value

    fun errorOrNull(): E? = (this as? Err)?.error
}

typealias DomainResult<T> = Result<T, TagPlayError>

fun <T, E, R> Result<T, E>.map(transform: (T) -> R): Result<R, E> =
    when (this) {
        is Result.Ok -> Result.Ok(transform(value))
        is Result.Err -> this
    }

fun <T, E, R> Result<T, E>.flatMap(transform: (T) -> Result<R, E>): Result<R, E> =
    when (this) {
        is Result.Ok -> transform(value)
        is Result.Err -> this
    }

fun <T, E, F> Result<T, E>.mapError(transform: (E) -> F): Result<T, F> =
    when (this) {
        is Result.Ok -> this
        is Result.Err -> Result.Err(transform(error))
    }

fun <T, E, R> Result<T, E>.fold(
    onOk: (T) -> R,
    onErr: (E) -> R,
): R =
    when (this) {
        is Result.Ok -> onOk(value)
        is Result.Err -> onErr(error)
    }

fun <T, E> Result<T, E>.onOk(action: (T) -> Unit): Result<T, E> {
    if (this is Result.Ok) {
        action(value)
    }
    return this
}

fun <T, E> Result<T, E>.onErr(action: (E) -> Unit): Result<T, E> {
    if (this is Result.Err) {
        action(error)
    }
    return this
}

@Serializable
enum class ErrorCategory {
    @SerialName("nfc")
    NFC,

    @SerialName("media")
    MEDIA,

    @SerialName("youtube")
    YOUTUBE,

    @SerialName("storage")
    STORAGE,

    @SerialName("backup")
    BACKUP,

    @SerialName("config")
    CONFIG,

    @SerialName("security")
    SECURITY,
}

/**
 * Exhaustive 26 error codes defined by schemas/errors.v1.schema.json.
 */
@Serializable
enum class TagPlayErrorCode(
    val category: ErrorCategory,
    val defaultRecoverable: Boolean,
    val defaultMessageKey: String,
) {
    ERR_NFC_UNSUPPORTED(ErrorCategory.NFC, false, "error.nfc.unsupported"),
    ERR_NFC_DISABLED(ErrorCategory.NFC, true, "error.nfc.disabled"),
    ERR_NFC_PERMISSION_DENIED(ErrorCategory.NFC, true, "error.nfc.permission_denied"),
    ERR_NFC_NON_NDEF_WEB(ErrorCategory.NFC, false, "error.nfc.non_ndef_web"),
    ERR_NFC_RANDOM_UID(ErrorCategory.NFC, false, "error.nfc.random_uid"),
    ERR_NFC_TAG_LOST(ErrorCategory.NFC, true, "error.nfc.tag_lost"),
    ERR_NFC_INTENT_BLOCKED_OS(ErrorCategory.NFC, true, "error.nfc.intent_blocked_os"),
    ERR_MEDIA_FILE_NOT_FOUND(ErrorCategory.MEDIA, true, "error.media.file_not_found"),
    ERR_MEDIA_PERMISSION_REVOKED(ErrorCategory.MEDIA, true, "error.media.permission_revoked"),
    ERR_MEDIA_SAF_GRANT_LIMIT(ErrorCategory.MEDIA, true, "error.media.saf_grant_limit"),
    ERR_MEDIA_SAMSUNG_EXT_STORAGE_BUG(ErrorCategory.MEDIA, true, "error.media.samsung_ext_storage_bug"),
    ERR_MEDIA_CODEC_UNSUPPORTED(ErrorCategory.MEDIA, false, "error.media.codec_unsupported"),
    ERR_MEDIA_PICKER_ABORTED(ErrorCategory.MEDIA, true, "error.media.picker_aborted"),
    ERR_YT_APP_NOT_INSTALLED(ErrorCategory.YOUTUBE, true, "error.youtube.app_not_installed"),
    ERR_YT_OFFLINE(ErrorCategory.YOUTUBE, true, "error.youtube.offline"),
    ERR_YT_INVALID_URL(ErrorCategory.YOUTUBE, true, "error.youtube.invalid_url"),
    ERR_YT_OEMBED_FAILED(ErrorCategory.YOUTUBE, true, "error.youtube.oembed_failed"),
    ERR_YT_BLOCKED_IN_KIDS_MODE(ErrorCategory.YOUTUBE, true, "error.youtube.blocked_in_kids_mode"),
    ERR_STORAGE_QUOTA_EXCEEDED(ErrorCategory.STORAGE, true, "error.storage.quota_exceeded"),
    ERR_BACKUP_INVALID_JSON(ErrorCategory.BACKUP, true, "error.backup.invalid_json"),
    ERR_BACKUP_UNSUPPORTED_SCHEMA(ErrorCategory.BACKUP, false, "error.backup.unsupported_schema"),
    ERR_BACKUP_PARTIAL_RELINK(ErrorCategory.BACKUP, true, "error.backup.partial_relink"),
    ERR_DB_MIGRATION_FAILED(ErrorCategory.STORAGE, false, "error.db.migration_failed"),
    ERR_CONFIG_SCHEMA_INVALID(ErrorCategory.CONFIG, true, "error.config.schema_invalid"),
    ERR_CONFIG_VALUE_OUT_OF_RANGE(ErrorCategory.CONFIG, true, "error.config.value_out_of_range"),
    ERR_PARENTAL_GATE_FAILED(ErrorCategory.SECURITY, true, "error.security.parental_gate_failed"),
}

@Serializable
data class TagPlayError(
    val code: TagPlayErrorCode,
    val category: ErrorCategory,
    val recoverable: Boolean,
    val userMessageKey: String,
    val technicalDetail: String? = null,
) {
    companion object {
        fun of(
            code: TagPlayErrorCode,
            technicalDetail: String? = null,
            recoverable: Boolean = code.defaultRecoverable,
            userMessageKey: String = code.defaultMessageKey,
        ): TagPlayError =
            TagPlayError(
                code = code,
                category = code.category,
                recoverable = recoverable,
                userMessageKey = userMessageKey,
                technicalDetail = technicalDetail,
            )
    }
}
