package com.tagplay.ui.advanced

import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.model.PlaybackControlCommand
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.relink.IndexedMediaItem

private const val DEFAULT_SLEEP_MINUTES = 30

/**
 * Initial form values passed into [TagAssignmentDialog] when creating a new NFC mapping
 * (from an unknown tag scan or `ACTION_SEND` share intent) or editing an existing one.
 */
data class TagAssignmentSeed(
    val tagKey: String = "",
    val initialLabel: String = "",
    val initialActionType: TagActionType = TagActionType.LOCAL_AUDIO,
    val initialYouTubeUrl: String = "",
    val initialMedia: IndexedMediaItem? = null,
    val initialFolderTreeUri: String? = null,
    val initialSleepMinutes: Int = DEFAULT_SLEEP_MINUTES,
    val initialControl: PlaybackControlCommand = PlaybackControlCommand.TOGGLE_PAUSE,
    val initialAccentColorHex: String? = null,
    val existingId: String? = null,
    val existingCreatedAt: String? = null,
) {
    companion object {
        /**
         * Builds an edit-mode [TagAssignmentSeed] pre-populated from a persisted [StoredTagMapping].
         */
        fun fromStoredMapping(stored: StoredTagMapping): TagAssignmentSeed {
            val mapping = stored.mapping
            val action = mapping.action
            val matchedMedia =
                if (!action.documentUri.isNullOrBlank()) {
                    IndexedMediaItem(
                        documentUri = action.documentUri,
                        rootTreeUri = action.folderTreeUri.orEmpty(),
                        relativePath = action.relativePath.orEmpty(),
                        fileName = action.fileName ?: mapping.label,
                        fileSizeBytes = action.fileSizeBytes ?: 0L,
                        mimeType = action.mimeType.orEmpty(),
                    )
                } else {
                    null
                }
            return TagAssignmentSeed(
                tagKey = mapping.tagKey,
                initialLabel = mapping.label,
                initialActionType = action.type,
                initialYouTubeUrl = action.url.orEmpty(),
                initialMedia = matchedMedia,
                initialFolderTreeUri = action.folderTreeUri,
                initialSleepMinutes = action.durationMinutes ?: DEFAULT_SLEEP_MINUTES,
                initialControl = action.playbackControl ?: PlaybackControlCommand.TOGGLE_PAUSE,
                initialAccentColorHex = mapping.accentColorHex,
                existingId = mapping.id,
                existingCreatedAt = mapping.createdAt,
            )
        }
    }
}
