package com.tagplay.domain.config

import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.error.flatMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Loads raw bundled JSON assets from config/ (assets/config/ on Android or file system in tests).
 */
fun interface ConfigAssetLoader {
    fun loadConfigJson(fileName: String): DomainResult<String>
}

/**
 * Persists user GUI configuration overrides (backed by Jetpack DataStore in the Android data layer).
 */
interface ConfigOverrideStore {
    suspend fun readOverridesJson(): DomainResult<String?>

    suspend fun writeOverridesJson(json: String): DomainResult<Unit>
}

/**
 * 3-tier Dual-Configuration Repository (ADR-002):
 * Tier 1: Project defaults (config/app.defaults.json, ui.themes.json, features.flags.json, nfc.profiles.json)
 * Tier 2: Environment overrides (config/env.dev.json vs config/env.prod.json)
 * Tier 3: GUI overrides persisted via ConfigOverrideStore (Jetpack DataStore)
 */
class ConfigRepository(
    private val assetLoader: ConfigAssetLoader,
    private val overrideStore: ConfigOverrideStore,
    private val isDebugBuild: Boolean,
    private val json: Json = DefaultConfigJson,
) {
    private data class BundledConfigs(
        val baseSettingsJson: JsonObject,
        val baseFeaturesJson: JsonObject,
        val themes: UiThemesConfig,
        val nfcProfile: NfcProfileConfig,
    )

    private var baseSettingsJson: JsonObject = JsonObject(emptyMap())
    private var baseFeaturesJson: JsonObject = JsonObject(emptyMap())
    private var themesConfig: UiThemesConfig = UiThemesConfig()
    private var nfcProfileConfig: NfcProfileConfig = NfcProfileConfig()
    private var currentGuiOverrides: JsonObject = JsonObject(emptyMap())

    private val _config =
        MutableStateFlow(
            EffectiveAppConfig(
                settings = AppSettingsConfig(),
                themes = UiThemesConfig(),
                features = FeatureFlagsConfig(),
                nfcProfile = NfcProfileConfig(),
            ),
        )
    val config: StateFlow<EffectiveAppConfig> = _config.asStateFlow()

    suspend fun initialize(): DomainResult<EffectiveAppConfig> {
        val bundled =
            when (val loaded = loadBundledConfigs()) {
                is Result.Ok -> loaded.value
                is Result.Err -> return loaded
            }

        baseSettingsJson = bundled.baseSettingsJson
        baseFeaturesJson = bundled.baseFeaturesJson
        themesConfig = bundled.themes
        nfcProfileConfig = bundled.nfcProfile

        val parsedGuiOverrides =
            when (val stored = loadStoredOverrides()) {
                is Result.Ok -> stored.value
                is Result.Err -> return stored
            }

        return applyOverrides(parsedGuiOverrides, persist = false)
    }

    suspend fun updateOverride(
        dotPath: String,
        value: JsonElement,
    ): DomainResult<EffectiveAppConfig> {
        if (dotPath.isBlank()) {
            return Result.Err(
                TagPlayError.of(TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID, "Config path must not be blank"),
            )
        }
        val candidate = ConfigMerger.setByPath(currentGuiOverrides, dotPath, value)
        return applyOverrides(candidate, persist = true)
    }

    suspend fun resetKey(dotPath: String): DomainResult<EffectiveAppConfig> {
        val candidate = ConfigMerger.removeByPath(currentGuiOverrides, dotPath)
        return applyOverrides(candidate, persist = true)
    }

    suspend fun resetCategory(category: String): DomainResult<EffectiveAppConfig> {
        val candidate = ConfigMerger.removeByPath(currentGuiOverrides, category)
        return applyOverrides(candidate, persist = true)
    }

    suspend fun resetAll(): DomainResult<EffectiveAppConfig> = applyOverrides(JsonObject(emptyMap()), persist = true)

    fun exportOverridesJson(): String = json.encodeToString(JsonObject.serializer(), currentGuiOverrides)

    suspend fun importOverridesJson(rawJson: String): DomainResult<EffectiveAppConfig> =
        when (val parsed = parseJsonObject(rawJson, "imported_overrides")) {
            is Result.Ok -> applyOverrides(parsed.value, persist = true)
            is Result.Err -> parsed
        }

    private fun loadBundledConfigs(): DomainResult<BundledConfigs> {
        val envFile = if (isDebugBuild) FILE_ENV_DEV else FILE_ENV_PROD
        return loadJsonObject(FILE_APP_DEFAULTS).flatMap { defaultsObj ->
            loadJsonObject(FILE_FEATURES_FLAGS).flatMap { featuresObj ->
                loadJsonObject(envFile).flatMap { envObj ->
                    loadDecoded<UiThemesConfig>(FILE_UI_THEMES).flatMap { themes ->
                        loadDecoded<NfcProfileConfig>(FILE_NFC_PROFILES).flatMap { nfcProfile ->
                            val envFeatures = envObj["features"] as? JsonObject ?: JsonObject(emptyMap())
                            val envSettings = JsonObject(envObj.filterKeys { it != "features" })
                            Result.Ok(
                                BundledConfigs(
                                    baseSettingsJson = ConfigMerger.deepMerge(defaultsObj, envSettings),
                                    baseFeaturesJson = ConfigMerger.deepMerge(featuresObj, envFeatures),
                                    themes = themes,
                                    nfcProfile = nfcProfile,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun loadStoredOverrides(): DomainResult<JsonObject> =
        overrideStore.readOverridesJson().flatMap { storedJson ->
            if (storedJson.isNullOrBlank()) {
                Result.Ok(JsonObject(emptyMap()))
            } else {
                parseJsonObject(storedJson, "gui_overrides")
            }
        }

    private suspend fun applyOverrides(
        candidateOverrides: JsonObject,
        persist: Boolean,
    ): DomainResult<EffectiveAppConfig> {
        val featureOverrides = candidateOverrides["features"] as? JsonObject ?: JsonObject(emptyMap())
        val settingsOverrides = JsonObject(candidateOverrides.filterKeys { it != "features" })

        val mergedSettingsJson = ConfigMerger.deepMerge(baseSettingsJson, settingsOverrides)
        val mergedFeaturesJson = ConfigMerger.deepMerge(baseFeaturesJson, featureOverrides)

        val validatedPair =
            decodeElement(AppSettingsConfig.serializer(), mergedSettingsJson)
                .flatMap { settings -> ConfigValidator.validate(settings, nfcProfileConfig) }
                .flatMap { validSettings ->
                    decodeElement(FeatureFlagsConfig.serializer(), mergedFeaturesJson).flatMap { features ->
                        Result.Ok(validSettings to features)
                    }
                }

        val (validSettings, features) =
            when (validatedPair) {
                is Result.Ok -> validatedPair.value
                is Result.Err -> return validatedPair
            }

        if (persist) {
            val serialized = json.encodeToString(JsonObject.serializer(), candidateOverrides)
            val writeResult = overrideStore.writeOverridesJson(serialized)
            if (writeResult is Result.Err) return writeResult
        }

        val settingsDiffs = ConfigMerger.computeDiffPaths(baseSettingsJson, mergedSettingsJson)
        val featureDiffs =
            ConfigMerger
                .computeDiffPaths(baseFeaturesJson, mergedFeaturesJson)
                .map { "features.$it" }
                .toSet()

        currentGuiOverrides = candidateOverrides
        val effective =
            EffectiveAppConfig(
                settings = validSettings,
                themes = themesConfig,
                features = features,
                nfcProfile = nfcProfileConfig,
                overriddenPaths = settingsDiffs + featureDiffs,
            )
        _config.value = effective
        return Result.Ok(effective)
    }

    private fun loadJsonObject(fileName: String): DomainResult<JsonObject> =
        assetLoader.loadConfigJson(fileName).flatMap { raw -> parseJsonObject(raw, fileName) }

    private inline fun <reified T> loadDecoded(fileName: String): DomainResult<T> =
        assetLoader.loadConfigJson(fileName).flatMap { raw -> decodeObject<T>(raw, fileName) }

    private fun <T> decodeElement(
        serializer: kotlinx.serialization.KSerializer<T>,
        element: JsonObject,
    ): DomainResult<T> =
        try {
            Result.Ok(json.decodeFromJsonElement(serializer, element))
        } catch (ex: SerializationException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID, ex.message))
        } catch (ex: IllegalArgumentException) {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID, ex.message))
        }

    private fun parseJsonObject(
        raw: String,
        sourceName: String,
    ): DomainResult<JsonObject> =
        try {
            val element = json.parseToJsonElement(raw)
            if (element is JsonObject) {
                Result.Ok(element)
            } else {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                        "$sourceName root must be a JSON object",
                    ),
                )
            }
        } catch (ex: SerializationException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                    "Invalid JSON in $sourceName: ${ex.message}",
                ),
            )
        } catch (ex: IllegalArgumentException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                    "Invalid JSON in $sourceName: ${ex.message}",
                ),
            )
        }

    private inline fun <reified T> decodeObject(
        raw: String,
        sourceName: String,
    ): DomainResult<T> =
        try {
            Result.Ok(json.decodeFromString<T>(raw))
        } catch (ex: SerializationException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                    "Schema mismatch in $sourceName: ${ex.message}",
                ),
            )
        } catch (ex: IllegalArgumentException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                    "Schema mismatch in $sourceName: ${ex.message}",
                ),
            )
        }

    companion object {
        const val FILE_APP_DEFAULTS = "app.defaults.json"
        const val FILE_UI_THEMES = "ui.themes.json"
        const val FILE_FEATURES_FLAGS = "features.flags.json"
        const val FILE_NFC_PROFILES = "nfc.profiles.json"
        const val FILE_ENV_DEV = "env.dev.json"
        const val FILE_ENV_PROD = "env.prod.json"

        val DefaultConfigJson: Json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                prettyPrint = true
            }
    }
}
