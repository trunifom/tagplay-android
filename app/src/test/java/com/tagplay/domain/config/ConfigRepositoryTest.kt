package com.tagplay.domain.config

import app.cash.turbine.test
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConfigRepositoryTest {
    private class InMemoryOverrideStore(
        var storedJson: String? = null,
        var failRead: Boolean = false,
        var failWrite: Boolean = false,
    ) : ConfigOverrideStore {
        override suspend fun readOverridesJson(): DomainResult<String?> =
            if (failRead) {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED, "read failure"))
            } else {
                Result.Ok(storedJson)
            }

        override suspend fun writeOverridesJson(json: String): DomainResult<Unit> =
            if (failWrite) {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED, "write failure"))
            } else {
                storedJson = json
                Result.Ok(Unit)
            }
    }

    private fun repoConfigLoader(): ConfigAssetLoader =
        ConfigAssetLoader { fileName ->
            val file = resolveRepoFile("config/$fileName")
            if (file.isFile) {
                Result.Ok(file.readText())
            } else {
                Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID, "Missing $fileName"))
            }
        }

    @Test
    fun `merges tier 1 defaults and tier 2 env overrides for debug and release`() =
        runTest {
            val devRepo = ConfigRepository(repoConfigLoader(), InMemoryOverrideStore(), isDebugBuild = true)
            val devConfig = assertIs<Result.Ok<EffectiveAppConfig>>(devRepo.initialize()).value
            assertEquals(LogLevel.DEBUG, devConfig.settings.debug.logLevel)
            assertTrue(devConfig.features.enableTagSimulator)
            assertEquals(72, devConfig.settings.ui.simple.minTouchTargetDp)
            assertEquals(2000, devConfig.settings.nfc.debounceMs)
            assertTrue(devConfig.overriddenPaths.isEmpty())

            val prodRepo = ConfigRepository(repoConfigLoader(), InMemoryOverrideStore(), isDebugBuild = false)
            val prodConfig = assertIs<Result.Ok<EffectiveAppConfig>>(prodRepo.initialize()).value
            assertEquals(LogLevel.WARN, prodConfig.settings.debug.logLevel)
            assertFalse(prodConfig.features.enableTagSimulator)
        }

    @Test
    fun `applies live gui overrides tracks diffs resets single category and all and roundtrips json`() =
        runTest {
            val store = InMemoryOverrideStore()
            val repo = ConfigRepository(repoConfigLoader(), store, isDebugBuild = false)
            assertIs<Result.Ok<EffectiveAppConfig>>(repo.initialize())

            repo.config.test {
                val initial = awaitItem()
                assertEquals(UiMode.ADVANCED, initial.settings.ui.mode)

                assertIs<Result.Ok<EffectiveAppConfig>>(repo.updateOverride("ui.mode", JsonPrimitive("simple")))
                val afterMode = awaitItem()
                assertEquals(UiMode.SIMPLE, afterMode.settings.ui.mode)
                assertTrue("ui.mode" in afterMode.overriddenPaths)

                assertIs<Result.Ok<EffectiveAppConfig>>(repo.updateOverride("nfc.debounceMs", JsonPrimitive(3500)))
                val afterDebounce = awaitItem()
                assertEquals(3500, afterDebounce.settings.nfc.debounceMs)
                assertEquals(setOf("ui.mode", "nfc.debounceMs"), afterDebounce.overriddenPaths)

                assertIs<Result.Ok<EffectiveAppConfig>>(
                    repo.updateOverride("features.enableWebhooks", JsonPrimitive(true)),
                )
                val afterFeature = awaitItem()
                assertTrue(afterFeature.features.enableWebhooks)
                assertTrue("features.enableWebhooks" in afterFeature.overriddenPaths)

                val exported = repo.exportOverridesJson()
                assertTrue(exported.contains("3500"))

                assertIs<Result.Ok<EffectiveAppConfig>>(repo.resetKey("nfc.debounceMs"))
                val afterKeyReset = awaitItem()
                assertEquals(2000, afterKeyReset.settings.nfc.debounceMs)
                assertFalse("nfc.debounceMs" in afterKeyReset.overriddenPaths)

                assertIs<Result.Ok<EffectiveAppConfig>>(repo.resetCategory("ui"))
                val afterCategoryReset = awaitItem()
                assertEquals(UiMode.ADVANCED, afterCategoryReset.settings.ui.mode)
                assertFalse("ui.mode" in afterCategoryReset.overriddenPaths)

                assertIs<Result.Ok<EffectiveAppConfig>>(repo.resetAll())
                val afterFullReset = awaitItem()
                assertTrue(afterFullReset.overriddenPaths.isEmpty())
                assertFalse(afterFullReset.features.enableWebhooks)

                assertIs<Result.Ok<EffectiveAppConfig>>(repo.importOverridesJson(exported))
                val afterImport = awaitItem()
                assertEquals(UiMode.SIMPLE, afterImport.settings.ui.mode)
                assertEquals(3500, afterImport.settings.nfc.debounceMs)
                assertTrue(afterImport.features.enableWebhooks)

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `rejects out-of-range and malformed overrides without corrupting live state`() =
        runTest {
            val store = InMemoryOverrideStore()
            val repo = ConfigRepository(repoConfigLoader(), store, isDebugBuild = false)
            assertIs<Result.Ok<EffectiveAppConfig>>(repo.initialize())

            val outOfRangeCases =
                listOf(
                    "nfc.debounceMs" to JsonPrimitive(100),
                    "nfc.debounceMs" to JsonPrimitive(9000),
                    "nfc.presenceCheckDelayMs" to JsonPrimitive(10),
                    "nfc.presenceCheckDelayMs" to JsonPrimitive(5000),
                    "kids.maxVolumePercent" to JsonPrimitive(5),
                    "kids.maxVolumePercent" to JsonPrimitive(150),
                    "storage.historyMaxEntries" to JsonPrimitive(10),
                    "storage.historyMaxEntries" to JsonPrimitive(5000),
                    "ui.simple.minTouchTargetDp" to JsonPrimitive(40),
                    "ui.simple.minTouchTargetDp" to JsonPrimitive(200),
                    "ui.simple.buttonGapDp" to JsonPrimitive(4),
                    "ui.simple.buttonGapDp" to JsonPrimitive(99),
                    "ui.simple.gridColumns" to JsonPrimitive(0),
                    "ui.simple.gridColumns" to JsonPrimitive(8),
                    "media.seekStepSeconds" to JsonPrimitive(1),
                    "media.seekStepSeconds" to JsonPrimitive(300),
                    "media.defaultSleepTimerMin" to JsonPrimitive(0),
                    "media.defaultSleepTimerMin" to JsonPrimitive(500),
                )
            for ((path, value) in outOfRangeCases) {
                val res = repo.updateOverride(path, value)
                assertEquals(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    res.errorOrNull()?.code,
                    "Expected out-of-range for $path=$value",
                )
            }

            assertEquals(
                TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                repo.updateOverride("schemaVersion", JsonPrimitive(99)).errorOrNull()?.code,
            )
            assertEquals(
                TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                repo.updateOverride("ui.mode", JsonPrimitive("invalid_mode")).errorOrNull()?.code,
            )
            assertEquals(
                TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                repo.updateOverride("   ", JsonPrimitive(true)).errorOrNull()?.code,
            )
            assertEquals(
                TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                repo.importOverridesJson("not valid json").errorOrNull()?.code,
            )
            assertEquals(
                TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                repo.importOverridesJson("[1,2,3]").errorOrNull()?.code,
            )

            assertEquals(2000, repo.config.value.settings.nfc.debounceMs)
            assertEquals(UiMode.ADVANCED, repo.config.value.settings.ui.mode)
        }

    @Test
    fun `propagates loader and store failures cleanly`() =
        runTest {
            val failingLoader =
                ConfigAssetLoader {
                    Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID, "missing"))
                }
            val repoWithBadLoader = ConfigRepository(failingLoader, InMemoryOverrideStore(), isDebugBuild = true)
            assertEquals(TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID, repoWithBadLoader.initialize().errorOrNull()?.code)

            val failingReadStore = InMemoryOverrideStore(failRead = true)
            val repoWithReadFail = ConfigRepository(repoConfigLoader(), failingReadStore, isDebugBuild = false)
            assertEquals(TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED, repoWithReadFail.initialize().errorOrNull()?.code)

            val corruptStore = InMemoryOverrideStore(storedJson = "{broken")
            val repoWithCorruptStore = ConfigRepository(repoConfigLoader(), corruptStore, isDebugBuild = false)
            assertEquals(
                TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                repoWithCorruptStore.initialize().errorOrNull()?.code,
            )

            val failingWriteStore = InMemoryOverrideStore(failWrite = true)
            val repoWithWriteFail = ConfigRepository(repoConfigLoader(), failingWriteStore, isDebugBuild = false)
            assertIs<Result.Ok<EffectiveAppConfig>>(repoWithWriteFail.initialize())
            assertEquals(
                TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED,
                repoWithWriteFail.updateOverride("nfc.debounceMs", JsonPrimitive(2500)).errorOrNull()?.code,
            )
        }

    @Test
    fun `config merger handles deep removal of nested keys and missing paths`() {
        val base =
            JsonObject(
                mapOf(
                    "a" to JsonObject(mapOf("b" to JsonPrimitive(1), "c" to JsonPrimitive(2))),
                    "leaf" to JsonPrimitive("x"),
                ),
            )
        assertEquals(base, ConfigMerger.removeByPath(base, ""))
        assertEquals(base, ConfigMerger.removeByPath(base, "nonexistent.key"))
        assertEquals(base, ConfigMerger.removeByPath(base, "leaf.nested"))
        val afterB = ConfigMerger.removeByPath(base, "a.b")
        assertEquals(JsonObject(mapOf("c" to JsonPrimitive(2))), afterB["a"])
        val afterC = ConfigMerger.removeByPath(afterB, "a.c")
        assertFalse(afterC.containsKey("a"))
        val overwritten = ConfigMerger.setByPath(base, "leaf.nested", JsonPrimitive(3))
        assertEquals(JsonObject(mapOf("nested" to JsonPrimitive(3))), overwritten["leaf"])
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.isFile }
    }
}
