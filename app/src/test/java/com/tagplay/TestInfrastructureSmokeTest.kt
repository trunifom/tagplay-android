package com.tagplay

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

/**
 * Verifies that JUnit 4, kotlin.test, and kotlinx-coroutines-test are configured cleanly.
 */
class TestInfrastructureSmokeTest {
    @Test
    fun `junit and kotlin test assertions work`() {
        val appName = "TagPlay"
        assertEquals("TagPlay", appName)
    }

    @Test
    fun `coroutines test dispatcher advances virtual time`() =
        runTest {
            val deferred =
                async {
                    delay(1_000L)
                    "ready"
                }
            assertEquals("ready", deferred.await())
        }
}
