package com.tagplay.data.config

import android.content.Context
import com.tagplay.domain.config.ConfigAssetLoader
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import java.io.IOException

/**
 * Loads synced JSON config files from app/src/main/assets/config/.
 */
class AndroidAssetConfigLoader(
    private val context: Context,
) : ConfigAssetLoader {
    override fun loadConfigJson(fileName: String): DomainResult<String> =
        try {
            val content =
                context.assets
                    .open("$ASSET_CONFIG_DIR/$fileName")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            Result.Ok(content)
        } catch (ex: IOException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                    "Failed to read asset config '$fileName': ${ex.message}",
                ),
            )
        }

    companion object {
        private const val ASSET_CONFIG_DIR = "config"
    }
}
