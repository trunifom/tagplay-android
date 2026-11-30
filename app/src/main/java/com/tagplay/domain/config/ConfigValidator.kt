package com.tagplay.domain.config

import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode

/**
 * Validates merged settings and profiles against schemas/settings.v1.schema.json bounds.
 */
object ConfigValidator {
    private const val EXPECTED_SCHEMA_VERSION = 1
    private const val MIN_VOLUME_PERCENT = 10
    private const val MAX_VOLUME_PERCENT = 100
    private const val MIN_HISTORY_ENTRIES = 50
    private const val MAX_HISTORY_ENTRIES = 2000
    private const val MIN_SIMPLE_TOUCH_TARGET_DP = 64
    private const val MAX_SIMPLE_TOUCH_TARGET_DP = 160
    private const val MIN_SIMPLE_GAP_DP = 12
    private const val MAX_SIMPLE_GAP_DP = 48
    private const val MIN_GRID_COLUMNS = 1
    private const val MAX_GRID_COLUMNS = 4
    private const val MIN_PRESENCE_DELAY_MS = 100
    private const val MAX_PRESENCE_DELAY_MS = 2000
    private const val MIN_SEEK_STEP_SEC = 5
    private const val MAX_SEEK_STEP_SEC = 120
    private const val MIN_SLEEP_TIMER_MIN = 1
    private const val MAX_SLEEP_TIMER_MIN = 240

    fun validate(
        settings: AppSettingsConfig,
        nfcProfile: NfcProfileConfig,
    ): DomainResult<AppSettingsConfig> {
        val violation = findRangeViolation(settings, nfcProfile)
        return when {
            settings.schemaVersion != EXPECTED_SCHEMA_VERSION -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID,
                        "Unsupported settings schemaVersion=${settings.schemaVersion}",
                    ),
                )
            }

            violation != null -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                        violation,
                    ),
                )
            }

            else -> {
                Result.Ok(settings)
            }
        }
    }

    private fun findRangeViolation(
        settings: AppSettingsConfig,
        nfcProfile: NfcProfileConfig,
    ): String? {
        val debounceRange = nfcProfile.debounceBoundsMs.min..nfcProfile.debounceBoundsMs.max
        return when {
            settings.nfc.debounceMs !in debounceRange -> {
                "nfc.debounceMs=${settings.nfc.debounceMs} outside $debounceRange"
            }

            settings.nfc.presenceCheckDelayMs !in MIN_PRESENCE_DELAY_MS..MAX_PRESENCE_DELAY_MS -> {
                "nfc.presenceCheckDelayMs=${settings.nfc.presenceCheckDelayMs} outside " +
                    "$MIN_PRESENCE_DELAY_MS..$MAX_PRESENCE_DELAY_MS"
            }

            settings.kids.maxVolumePercent !in MIN_VOLUME_PERCENT..MAX_VOLUME_PERCENT -> {
                "kids.maxVolumePercent=${settings.kids.maxVolumePercent} outside " +
                    "$MIN_VOLUME_PERCENT..$MAX_VOLUME_PERCENT"
            }

            settings.storage.historyMaxEntries !in MIN_HISTORY_ENTRIES..MAX_HISTORY_ENTRIES -> {
                "storage.historyMaxEntries=${settings.storage.historyMaxEntries} outside " +
                    "$MIN_HISTORY_ENTRIES..$MAX_HISTORY_ENTRIES"
            }

            settings.ui.simple.minTouchTargetDp !in MIN_SIMPLE_TOUCH_TARGET_DP..MAX_SIMPLE_TOUCH_TARGET_DP -> {
                "ui.simple.minTouchTargetDp=${settings.ui.simple.minTouchTargetDp} outside " +
                    "$MIN_SIMPLE_TOUCH_TARGET_DP..$MAX_SIMPLE_TOUCH_TARGET_DP"
            }

            settings.ui.simple.buttonGapDp !in MIN_SIMPLE_GAP_DP..MAX_SIMPLE_GAP_DP -> {
                "ui.simple.buttonGapDp=${settings.ui.simple.buttonGapDp} outside " +
                    "$MIN_SIMPLE_GAP_DP..$MAX_SIMPLE_GAP_DP"
            }

            settings.ui.simple.gridColumns !in MIN_GRID_COLUMNS..MAX_GRID_COLUMNS -> {
                "ui.simple.gridColumns=${settings.ui.simple.gridColumns} outside " +
                    "$MIN_GRID_COLUMNS..$MAX_GRID_COLUMNS"
            }

            settings.media.seekStepSeconds !in MIN_SEEK_STEP_SEC..MAX_SEEK_STEP_SEC -> {
                "media.seekStepSeconds=${settings.media.seekStepSeconds} outside " +
                    "$MIN_SEEK_STEP_SEC..$MAX_SEEK_STEP_SEC"
            }

            settings.media.defaultSleepTimerMin !in MIN_SLEEP_TIMER_MIN..MAX_SLEEP_TIMER_MIN -> {
                "media.defaultSleepTimerMin=${settings.media.defaultSleepTimerMin} outside " +
                    "$MIN_SLEEP_TIMER_MIN..$MAX_SLEEP_TIMER_MIN"
            }

            else -> {
                null
            }
        }
    }
}
