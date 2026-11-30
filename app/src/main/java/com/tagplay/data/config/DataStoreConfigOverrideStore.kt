package com.tagplay.data.config

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tagplay.domain.config.ConfigOverrideStore
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Jetpack DataStore-backed persistence for Tier-3 GUI configuration overrides.
 */
class DataStoreConfigOverrideStore(
    private val dataStore: DataStore<Preferences>,
) : ConfigOverrideStore {
    override suspend fun readOverridesJson(): DomainResult<String?> =
        try {
            val prefs = dataStore.data.first()
            Result.Ok(prefs[KEY_GUI_OVERRIDES_JSON])
        } catch (ex: IOException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED,
                    "Failed to read DataStore config overrides: ${ex.message}",
                ),
            )
        }

    override suspend fun writeOverridesJson(json: String): DomainResult<Unit> =
        try {
            dataStore.edit { prefs ->
                prefs[KEY_GUI_OVERRIDES_JSON] = json
            }
            Result.Ok(Unit)
        } catch (ex: IOException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED,
                    "Failed to persist DataStore config overrides: ${ex.message}",
                ),
            )
        }

    companion object {
        val KEY_GUI_OVERRIDES_JSON = stringPreferencesKey("gui_overrides_json")
    }
}
