package com.tagplay

import android.app.Application
import com.tagplay.domain.error.Result
import kotlinx.coroutines.launch

/**
 * Application entry point for TagPlay Android.
 * Initializes the local-first container and loads the 3-tier ConfigRepository.
 */
class TagPlayApplication : Application() {
    lateinit var container: TagPlayAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = TagPlayAppContainer(this)
        container.appScope.launch {
            when (val initResult = container.configRepository.initialize()) {
                is Result.Ok -> {
                    container.diagnosticLogBuffer.setMinLevel(initResult.value.settings.debug.logLevel)
                }

                is Result.Err -> {
                    container.diagnosticLogBuffer.recordError("CONFIG", initResult.error)
                }
            }
        }
    }
}
