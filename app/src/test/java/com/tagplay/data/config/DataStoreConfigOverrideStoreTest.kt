package com.tagplay.data.config

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tagplay.domain.error.Result
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class DataStoreConfigOverrideStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `persists and reads back gui override json in jetpack datastore`() =
        runTest {
            val dataStore =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tempFolder.root, "tagplay_config.preferences_pb") },
                )
            val store = DataStoreConfigOverrideStore(dataStore)

            val initial = assertIs<Result.Ok<String?>>(store.readOverridesJson())
            assertNull(initial.value)

            val payload = """{"ui":{"mode":"simple"}}"""
            assertIs<Result.Ok<Unit>>(store.writeOverridesJson(payload))

            val loaded = assertIs<Result.Ok<String?>>(store.readOverridesJson())
            assertEquals(payload, loaded.value)
        }
}
