package com.tagplay.external

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import com.tagplay.data.db.EntityMappers.toDomain
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.relink.IndexedMediaItem
import com.tagplay.domain.youtube.ParsedYouTubeUrl
import com.tagplay.domain.youtube.YouTubeUrlNormalizer

data class SharedStreamMetadata(
    val displayName: String?,
    val sizeBytes: Long?,
)

fun interface ShareStreamMetadataResolver {
    fun resolve(uri: Uri): SharedStreamMetadata
}

class AndroidShareStreamMetadataResolver(
    private val contentResolver: ContentResolver,
) : ShareStreamMetadataResolver {
    override fun resolve(uri: Uri): SharedStreamMetadata =
        try {
            contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) {
                        return SharedStreamMetadata(null, null)
                    }
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else null
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else null
                    SharedStreamMetadata(displayName = name, sizeBytes = size)
                } ?: SharedStreamMetadata(null, null)
        } catch (_: SecurityException) {
            SharedStreamMetadata(null, null)
        }
}

sealed interface ShareTargetResult {
    data class YouTubeLink(
        val parsedUrl: ParsedYouTubeUrl,
        val suggestedTitle: String?,
    ) : ShareTargetResult

    data class MatchedIndexedMedia(
        val mediaItem: IndexedMediaItem,
    ) : ShareTargetResult

    data class RequiresSafCopyOrPicker(
        val temporaryStreamUri: Uri,
        val displayName: String?,
        val sizeBytes: Long?,
        val mimeType: String?,
        val candidates: List<IndexedMediaItem>,
    ) : ShareTargetResult
}

/**
 * Handles incoming Android ACTION_SEND intents (text/plain, audio and video MIME types):
 * - Extracts and normalizes YouTube/YT Music links from EXTRA_TEXT.
 * - Matches EXTRA_STREAM against Room media_index via OpenableColumns.DISPLAY_NAME + SIZE
 *   WITHOUT calling takePersistableUriPermission() (EXTRA_STREAM grants are strictly temporary!).
 * - Marks intent consumed to prevent duplicate processing on configuration changes.
 */
class ShareTargetHandler(
    private val database: TagPlayDatabase,
    private val streamMetadataResolver: ShareStreamMetadataResolver,
    private val youTubeNormalizer: YouTubeUrlNormalizer = YouTubeUrlNormalizer(),
) {
    fun isShareIntent(intent: Intent?): Boolean = intent?.action == Intent.ACTION_SEND

    suspend fun consumeShareIntent(intent: Intent?): DomainResult<ShareTargetResult>? {
        if (intent == null || !isShareIntent(intent)) return null
        if (intent.getBooleanExtra(EXTRA_SHARE_CONSUMED, false)) return null

        val mimeType = intent.type?.lowercase().orEmpty()
        val extraText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val extraSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        val extraStream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)

        intent.putExtra(EXTRA_SHARE_CONSUMED, true)
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.removeExtra(Intent.EXTRA_STREAM)

        return when {
            mimeType.startsWith("text/") || extraText != null -> handleSharedText(extraText, extraSubject)
            extraStream != null -> handleSharedMediaStream(extraStream, mimeType)
            else -> Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, "Empty ACTION_SEND intent"))
        }
    }

    private fun handleSharedText(
        extraText: String?,
        subject: String?,
    ): DomainResult<ShareTargetResult> {
        val urlCandidate = extractFirstUrl(extraText.orEmpty())
        if (urlCandidate == null) {
            return Result.Err(
                TagPlayError.of(TagPlayErrorCode.ERR_YT_INVALID_URL, "Shared text did not contain a valid URL"),
            )
        }
        return when (val normalized = youTubeNormalizer.normalize(urlCandidate)) {
            is Result.Ok -> {
                Result.Ok(
                    ShareTargetResult.YouTubeLink(
                        parsedUrl = normalized.value,
                        suggestedTitle = subject?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
            }

            is Result.Err -> {
                normalized
            }
        }
    }

    private suspend fun handleSharedMediaStream(
        streamUri: Uri,
        mimeType: String,
    ): DomainResult<ShareTargetResult> {
        val metadata = streamMetadataResolver.resolve(streamUri)
        val displayName = metadata.displayName?.trim()?.takeIf { it.isNotEmpty() }
        val sizeBytes = metadata.sizeBytes

        val exactMatches =
            if (displayName != null && sizeBytes != null && sizeBytes > 0L) {
                database.safMediaDao().findByFileNameAndSize(displayName, sizeBytes).map { it.toDomain() }
            } else {
                emptyList()
            }

        if (exactMatches.size == 1) {
            return Result.Ok(ShareTargetResult.MatchedIndexedMedia(exactMatches.first()))
        }

        val candidates =
            when {
                exactMatches.size > 1 -> exactMatches
                displayName != null -> database.safMediaDao().findByFileName(displayName).map { it.toDomain() }
                else -> emptyList()
            }

        return Result.Ok(
            ShareTargetResult.RequiresSafCopyOrPicker(
                temporaryStreamUri = streamUri,
                displayName = displayName,
                sizeBytes = sizeBytes,
                mimeType = mimeType.takeIf { it.isNotBlank() },
                candidates = candidates,
            ),
        )
    }

    private fun extractFirstUrl(text: String): String? = URL_REGEX.find(text)?.value

    companion object {
        const val EXTRA_SHARE_CONSUMED = "com.tagplay.extra.SHARE_INTENT_CONSUMED"
        private val URL_REGEX = Regex("""https?://\S+""")
    }
}
