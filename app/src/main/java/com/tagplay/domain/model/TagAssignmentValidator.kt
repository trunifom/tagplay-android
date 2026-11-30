package com.tagplay.domain.model

import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.relink.IndexedMediaItem
import com.tagplay.domain.youtube.YouTubeService
import com.tagplay.domain.youtube.YouTubeUrlNormalizer
import java.util.UUID

/**
 * Editable form draft collected by the Tag Assignment / Edit UI before domain validation.
 *
 * All raw user inputs are validated strictly by [TagAssignmentValidator.buildMapping],
 * which guarantees that no invalid URL, blank label, missing local URI, or 4-byte `08`
 * Random-UID card can ever enter the Room database.
 */
data class TagAssignmentDraft(
    val rawTagKey: String,
    val label: String,
    val actionType: TagActionType,
    val selectedMedia: IndexedMediaItem? = null,
    val selectedFolderTreeUri: String? = null,
    val selectedFolderDisplayName: String? = null,
    val rawYouTubeUrl: String = "",
    val sleepTimerMinutes: Int = 30,
    val finishCurrentTrack: Boolean = true,
    val playbackControl: PlaybackControlCommand = PlaybackControlCommand.TOGGLE_PAUSE,
    val resumePlayback: Boolean = true,
    val shuffle: Boolean = false,
    val accentColorHex: String? = null,
    val webhooksEnabled: Boolean = false,
    val existingId: String? = null,
    val existingCreatedAt: String? = null,
)

/**
 * Pure domain validator and factory for creating or updating [TagMapping] records.
 *
 * Enforces all hardware and security guardrails:
 * - Normalizes tag keys to canonical `uid:<UPPERCASE_HEX>` form.
 * - Rejects 4-byte UIDs with `08` prefix as [TagPlayErrorCode.ERR_NFC_RANDOM_UID] while
 *   allowing legitimate 7-byte UIDs starting with `08`.
 * - Validates and normalizes YouTube / YouTube Music URLs via [YouTubeUrlNormalizer].
 * - Rejects out-of-range sleep timer durations, invalid hex accent colors, and missing local targets.
 */
object TagAssignmentValidator {
    private const val MIN_SLEEP_MINUTES = 1
    private const val MAX_SLEEP_MINUTES = 240
    private const val RANDOM_UID_HEX_LENGTH = 8
    private const val RANDOM_UID_PREFIX = "08"
    private const val UID_PREFIX = "uid:"
    private val HEX_REGEX = Regex("^[0-9A-F]+$")
    private val ACCENT_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
    private val youTubeNormalizer = YouTubeUrlNormalizer()

    /**
     * Validates [draft] and produces a canonical [TagMapping] ready for Room persistence.
     */
    fun buildMapping(
        draft: TagAssignmentDraft,
        nowIso: String,
        idGenerator: () -> String = { UUID.randomUUID().toString() },
    ): DomainResult<TagMapping> {
        val canonicalKey =
            when (val validatedKey = validateAndNormalizeTagKey(draft.rawTagKey)) {
                is Result.Ok -> validatedKey.value
                is Result.Err -> return validatedKey
            }

        val cleanLabel = draft.label.trim()
        if (cleanLabel.isEmpty()) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    "Tag label must not be empty",
                ),
            )
        }

        val cleanAccent = draft.accentColorHex?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanAccent != null && !ACCENT_COLOR_REGEX.matches(cleanAccent)) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    "Invalid accent color hex: $cleanAccent",
                ),
            )
        }

        val action =
            when (val builtAction = buildAction(draft)) {
                is Result.Ok -> builtAction.value
                is Result.Err -> return builtAction
            }

        return Result.Ok(
            TagMapping(
                id = draft.existingId?.takeIf { it.isNotBlank() } ?: idGenerator(),
                tagKey = canonicalKey,
                label = cleanLabel,
                action = action,
                enabled = true,
                createdAt = draft.existingCreatedAt?.takeIf { it.isNotBlank() } ?: nowIso,
                updatedAt = nowIso,
                accentColorHex = cleanAccent?.uppercase(),
            ),
        )
    }

    private fun validateAndNormalizeTagKey(rawKey: String): DomainResult<String> {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            return Result.Err(
                TagPlayError.of(TagPlayErrorCode.ERR_NFC_TAG_LOST, "Tag key must not be blank"),
            )
        }
        val hexPart =
            trimmed
                .removePrefix(UID_PREFIX)
                .replace(":", "")
                .replace("-", "")
                .replace(" ", "")
                .uppercase()

        if (hexPart.length % 2 != 0 || !HEX_REGEX.matches(hexPart)) {
            return Result.Err(
                TagPlayError.of(TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE, "Invalid hex UID: $rawKey"),
            )
        }
        // Strictly block 4-byte (8-hex-char) Random UIDs starting with 08, never 7-byte 08 UIDs.
        if (hexPart.length == RANDOM_UID_HEX_LENGTH && hexPart.startsWith(RANDOM_UID_PREFIX)) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_NFC_RANDOM_UID,
                    "$UID_PREFIX$hexPart",
                ),
            )
        }
        return Result.Ok("$UID_PREFIX$hexPart")
    }

    private fun buildAction(draft: TagAssignmentDraft): DomainResult<TagAction> =
        when (draft.actionType) {
            TagActionType.LOCAL_AUDIO,
            TagActionType.LOCAL_VIDEO,
            -> {
                buildLocalMediaAction(draft)
            }

            TagActionType.LOCAL_FOLDER_PLAYLIST -> {
                buildLocalFolderAction(draft)
            }

            TagActionType.YOUTUBE_VIDEO,
            TagActionType.YOUTUBE_MUSIC_TRACK,
            TagActionType.YOUTUBE_PLAYLIST,
            -> {
                buildYouTubeAction(draft)
            }

            TagActionType.MODIFIER_SLEEP_TIMER -> {
                buildSleepTimerAction(draft)
            }

            TagActionType.MODIFIER_PLAYBACK_CONTROL -> {
                Result.Ok(
                    TagAction(
                        type = TagActionType.MODIFIER_PLAYBACK_CONTROL,
                        playbackControl = draft.playbackControl,
                    ),
                )
            }

            TagActionType.MODIFIER_ADMIN_MODE -> {
                Result.Ok(TagAction(type = TagActionType.MODIFIER_ADMIN_MODE))
            }

            TagActionType.WEBHOOK_HTTP -> {
                buildWebhookAction(draft)
            }
        }

    private fun buildWebhookAction(draft: TagAssignmentDraft): DomainResult<TagAction> {
        if (!draft.webhooksEnabled) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    "Webhook assignments require feature flag configuration",
                ),
            )
        }
        val cleanUrl = draft.rawYouTubeUrl.trim()
        WebhookUrlValidator.validate(cleanUrl)?.let { return Result.Err(it) }
        return Result.Ok(TagAction(type = TagActionType.WEBHOOK_HTTP, url = cleanUrl))
    }

    private fun buildLocalMediaAction(draft: TagAssignmentDraft): DomainResult<TagAction> {
        val media =
            draft.selectedMedia
                ?: return Result.Err(
                    TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, "No local media file selected"),
                )
        return Result.Ok(
            TagAction(
                type = draft.actionType,
                documentUri = media.documentUri,
                folderTreeUri = media.rootTreeUri,
                relativePath = media.relativePath,
                fileName = media.fileName,
                fileSizeBytes = media.fileSizeBytes,
                mimeType = media.mimeType,
                resumePlayback = draft.resumePlayback,
            ),
        )
    }

    private fun buildLocalFolderAction(draft: TagAssignmentDraft): DomainResult<TagAction> {
        val treeUri =
            draft.selectedFolderTreeUri?.takeIf { it.isNotBlank() }
                ?: return Result.Err(
                    TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, "No SAF media folder selected"),
                )
        return Result.Ok(
            TagAction(
                type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                folderTreeUri = treeUri,
                relativePath = draft.selectedFolderDisplayName,
                resumePlayback = draft.resumePlayback,
                shuffle = draft.shuffle,
            ),
        )
    }

    private fun buildYouTubeAction(draft: TagAssignmentDraft): DomainResult<TagAction> {
        val normalized =
            when (val res = youTubeNormalizer.normalize(draft.rawYouTubeUrl)) {
                is Result.Ok -> res.value
                is Result.Err -> return res
            }
        val effectiveType =
            when {
                normalized.service == YouTubeService.YOUTUBE_MUSIC -> TagActionType.YOUTUBE_MUSIC_TRACK
                normalized.playlistId != null && normalized.videoId == null -> TagActionType.YOUTUBE_PLAYLIST
                else -> draft.actionType
            }
        return Result.Ok(
            TagAction(
                type = effectiveType,
                url = normalized.canonicalUrl,
                videoId = normalized.videoId,
                playlistId = normalized.playlistId,
                startSeconds = normalized.startSeconds,
            ),
        )
    }

    private fun buildSleepTimerAction(draft: TagAssignmentDraft): DomainResult<TagAction> {
        if (draft.sleepTimerMinutes !in MIN_SLEEP_MINUTES..MAX_SLEEP_MINUTES) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    "Sleep timer must be within $MIN_SLEEP_MINUTES..$MAX_SLEEP_MINUTES minutes",
                ),
            )
        }
        return Result.Ok(
            TagAction(
                type = TagActionType.MODIFIER_SLEEP_TIMER,
                durationMinutes = draft.sleepTimerMinutes,
            ),
        )
    }
}
