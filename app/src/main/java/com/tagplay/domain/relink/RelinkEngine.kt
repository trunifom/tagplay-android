package com.tagplay.domain.relink

import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class RelinkStatus {
    @SerialName("linked")
    LINKED,

    @SerialName("needs_confirmation")
    NEEDS_CONFIRMATION,

    @SerialName("missing_file")
    MISSING_FILE,
}

@Serializable
data class IndexedMediaItem(
    val documentUri: String,
    val rootTreeUri: String,
    val relativePath: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String,
)

@Serializable
data class RelinkCandidate(
    val documentUri: String,
    val rootTreeUri: String,
    val relativePath: String,
    val fileName: String,
    val fileSizeBytes: Long,
)

data class RelinkOutcome(
    val mapping: TagMapping,
    val status: RelinkStatus,
    val candidates: List<RelinkCandidate> = emptyList(),
)

/**
 * 3-stage local media re-linking engine for JSON v1 imports from tagplay-web and SAF re-indexing:
 * Stage 1: Exact match on normalized relativePath in SAF media_index.
 * Stage 2: Fallback match on fileName + fileSizeBytes.
 * Stage 3: Mark unresolved/ambiguous items as NEEDS_CONFIRMATION or MISSING_FILE.
 */
object RelinkEngine {
    fun relink(
        mapping: TagMapping,
        mediaIndex: List<IndexedMediaItem>,
    ): RelinkOutcome {
        val action = mapping.action
        return when (action.type) {
            TagActionType.LOCAL_AUDIO,
            TagActionType.LOCAL_VIDEO,
            -> relinkLocalFile(mapping, mediaIndex)

            TagActionType.LOCAL_FOLDER_PLAYLIST -> relinkLocalFolder(mapping, mediaIndex)

            TagActionType.YOUTUBE_VIDEO,
            TagActionType.YOUTUBE_MUSIC_TRACK,
            TagActionType.YOUTUBE_PLAYLIST,
            TagActionType.MODIFIER_SLEEP_TIMER,
            TagActionType.MODIFIER_PLAYBACK_CONTROL,
            TagActionType.MODIFIER_ADMIN_MODE,
            TagActionType.WEBHOOK_HTTP,
            -> RelinkOutcome(mapping = mapping, status = RelinkStatus.LINKED)
        }
    }

    private fun relinkLocalFile(
        mapping: TagMapping,
        mediaIndex: List<IndexedMediaItem>,
    ): RelinkOutcome {
        val action = mapping.action
        val existingUri = action.documentUri
        if (!existingUri.isNullOrBlank() && mediaIndex.any { it.documentUri == existingUri }) {
            return RelinkOutcome(mapping = mapping, status = RelinkStatus.LINKED)
        }

        // Stage 1: Exact match on normalized relativePath
        val targetPath = action.relativePath?.let(::normalizeRelativePath)
        if (!targetPath.isNullOrBlank()) {
            val pathMatches = mediaIndex.filter { normalizeRelativePath(it.relativePath) == targetPath }
            if (pathMatches.isNotEmpty()) {
                return resolveMatches(mapping, pathMatches)
            }
        }

        // Stage 2: Fallback match on fileName + fileSizeBytes
        val targetFileName = action.fileName?.trim()?.lowercase()
        val targetSize = action.fileSizeBytes
        if (!targetFileName.isNullOrBlank()) {
            val nameMatches = mediaIndex.filter { it.fileName.trim().lowercase() == targetFileName }
            if (targetSize != null) {
                val sizeMatches = nameMatches.filter { it.fileSizeBytes == targetSize }
                if (sizeMatches.isNotEmpty()) {
                    return resolveMatches(mapping, sizeMatches)
                }
            }
            if (nameMatches.isNotEmpty()) {
                return RelinkOutcome(
                    mapping = mapping,
                    status = RelinkStatus.NEEDS_CONFIRMATION,
                    candidates = nameMatches.map(::toCandidate),
                )
            }
        }

        // Stage 3: Missing file
        return RelinkOutcome(
            mapping = mapping,
            status = RelinkStatus.MISSING_FILE,
        )
    }

    private fun relinkLocalFolder(
        mapping: TagMapping,
        mediaIndex: List<IndexedMediaItem>,
    ): RelinkOutcome {
        val action = mapping.action
        val existingTree = action.folderTreeUri
        if (!existingTree.isNullOrBlank() && mediaIndex.any { it.rootTreeUri == existingTree }) {
            return RelinkOutcome(mapping = mapping, status = RelinkStatus.LINKED)
        }

        val targetPrefix = action.relativePath?.let(::normalizeRelativePath)
        if (!targetPrefix.isNullOrBlank()) {
            val matchingRoots =
                mediaIndex
                    .filter { item ->
                        val normalized = normalizeRelativePath(item.relativePath)
                        normalized == targetPrefix || normalized.startsWith("$targetPrefix/")
                    }.map { it.rootTreeUri }
                    .distinct()

            if (matchingRoots.size == 1) {
                val updated =
                    mapping.copy(
                        action = action.copy(folderTreeUri = matchingRoots.first()),
                    )
                return RelinkOutcome(mapping = updated, status = RelinkStatus.LINKED)
            }
            if (matchingRoots.size > 1) {
                val candidates =
                    matchingRoots.map { treeUri ->
                        RelinkCandidate(
                            documentUri = treeUri,
                            rootTreeUri = treeUri,
                            relativePath = targetPrefix,
                            fileName = targetPrefix.substringAfterLast('/'),
                            fileSizeBytes = 0L,
                        )
                    }
                return RelinkOutcome(
                    mapping = mapping,
                    status = RelinkStatus.NEEDS_CONFIRMATION,
                    candidates = candidates,
                )
            }
        }

        return RelinkOutcome(mapping = mapping, status = RelinkStatus.MISSING_FILE)
    }

    private fun resolveMatches(
        mapping: TagMapping,
        matches: List<IndexedMediaItem>,
    ): RelinkOutcome =
        if (matches.size == 1) {
            val match = matches.first()
            val updatedAction =
                mapping.action.copy(
                    documentUri = match.documentUri,
                    folderTreeUri = match.rootTreeUri,
                    relativePath = match.relativePath,
                    fileName = match.fileName,
                    fileSizeBytes = match.fileSizeBytes,
                    mimeType = match.mimeType,
                )
            RelinkOutcome(
                mapping = mapping.copy(action = updatedAction),
                status = RelinkStatus.LINKED,
            )
        } else {
            RelinkOutcome(
                mapping = mapping,
                status = RelinkStatus.NEEDS_CONFIRMATION,
                candidates = matches.map(::toCandidate),
            )
        }

    private fun toCandidate(item: IndexedMediaItem): RelinkCandidate =
        RelinkCandidate(
            documentUri = item.documentUri,
            rootTreeUri = item.rootTreeUri,
            relativePath = item.relativePath,
            fileName = item.fileName,
            fileSizeBytes = item.fileSizeBytes,
        )

    fun normalizeRelativePath(path: String): String =
        path
            .replace('\\', '/')
            .trim()
            .trimStart('/')
            .lowercase()
}
