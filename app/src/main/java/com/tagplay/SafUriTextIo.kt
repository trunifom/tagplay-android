package com.tagplay

import android.content.ContentResolver
import android.net.Uri
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Safe SAF URI UTF-8 text I/O helpers converting [IOException] and [SecurityException]
 * into typed [TagPlayError] callbacks without leaking uncaught exceptions to the UI layer.
 */
object SafUriTextIo {
    suspend fun writeText(
        contentResolver: ContentResolver,
        uri: Uri,
        text: String,
        onError: (String, TagPlayError) -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            try {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(text) }
            } catch (ex: IOException) {
                onError("STORAGE", TagPlayError.of(TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED, ex.message))
            } catch (ex: SecurityException) {
                onError("STORAGE", TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_PERMISSION_REVOKED, ex.message))
            }
        }
    }

    suspend fun readText(
        contentResolver: ContentResolver,
        uri: Uri,
        onError: (String, TagPlayError) -> Unit,
    ): String? =
        withContext(Dispatchers.IO) {
            try {
                contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            } catch (ex: IOException) {
                onError("BACKUP", TagPlayError.of(TagPlayErrorCode.ERR_BACKUP_INVALID_JSON, ex.message))
                null
            } catch (ex: SecurityException) {
                onError("BACKUP", TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_PERMISSION_REVOKED, ex.message))
                null
            }
        }
}
