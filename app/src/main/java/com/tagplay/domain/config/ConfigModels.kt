package com.tagplay.domain.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class UiMode {
    @SerialName("simple")
    SIMPLE,

    @SerialName("advanced")
    ADVANCED,
}

@Serializable
enum class AppThemeMode {
    @SerialName("system")
    SYSTEM,

    @SerialName("light")
    LIGHT,

    @SerialName("dark")
    DARK,

    @SerialName("kids_vibrant")
    KIDS_VIBRANT,

    @SerialName("high_contrast")
    HIGH_CONTRAST,
}

@Serializable
enum class ParentalGateType {
    @SerialName("none")
    NONE,

    @SerialName("hold_3s")
    HOLD_3S,

    @SerialName("math_challenge")
    MATH_CHALLENGE,

    @SerialName("pin")
    PIN,
}

@Serializable
enum class SameTagPolicy {
    @SerialName("ignore")
    IGNORE,

    @SerialName("toggle_pause")
    TOGGLE_PAUSE,

    @SerialName("restart")
    RESTART,
}

@Serializable
enum class LogLevel {
    @SerialName("error")
    ERROR,

    @SerialName("warn")
    WARN,

    @SerialName("info")
    INFO,

    @SerialName("debug")
    DEBUG,
}

@Serializable
data class SimpleUiConfig(
    val buttonSizeScale: Double = 1.2,
    val minTouchTargetDp: Int = 72,
    val buttonGapDp: Int = 16,
    val gridColumns: Int = 2,
    val showTrackTitles: Boolean = false,
    val showCoverArt: Boolean = true,
)

@Serializable
data class UiConfig(
    val mode: UiMode = UiMode.ADVANCED,
    val theme: AppThemeMode = AppThemeMode.SYSTEM,
    val animationsEnabled: Boolean = true,
    val simple: SimpleUiConfig = SimpleUiConfig(),
)

@Serializable
data class KidsConfig(
    val parentalGateType: ParentalGateType = ParentalGateType.MATH_CHALLENGE,
    val pinHash: String? = null,
    val blockExternalLinks: Boolean = true,
    val allowQuickTilesWithoutTag: Boolean = true,
    val lockButtonsMode: Boolean = false,
    val maxVolumePercent: Int = 75,
    val enableScreenPinningPrompt: Boolean = false,
)

@Serializable
data class NfcConfig(
    val debounceMs: Int = 2000,
    val sameTagPolicy: SameTagPolicy = SameTagPolicy.TOGGLE_PAUSE,
    val pauseOnTagRemoved: Boolean = false,
    val presenceCheckDelayMs: Int = 300,
    val suppressPlatformSound: Boolean = true,
    val backgroundLaunchAliasEnabled: Boolean = true,
    val vibrateOnScan: Boolean = true,
    val feedbackSoundProfile: String = "gentle",
    val rejectRandomUid08: Boolean = true,
)

@Serializable
data class MediaConfig(
    val resumePlaybackDefault: Boolean = true,
    val resumeSaveIntervalSec: Int = 10,
    val seekStepSeconds: Int = 15,
    val pauseOnHeadsetUnplug: Boolean = true,
    val defaultSleepTimerMin: Int = 30,
    val sleepTimerFinishTrack: Boolean = true,
    val youtubeOpenMode: String = "native_app",
    val fetchOEmbedMetadata: Boolean = true,
)

@Serializable
data class StorageConfig(
    val historyMaxEntries: Int = 500,
    val recordUnknownTagsInHistory: Boolean = true,
    val backupReminderDays: Int = 30,
    val autoRelinkStrategy: String = "strict_then_size",
    val pwaOpfsCacheLimitMb: Int = 250,
)

@Serializable
data class DebugConfig(
    val logLevel: LogLevel = LogLevel.WARN,
    val showTagInspector: Boolean = true,
)

@Serializable
data class AppSettingsConfig(
    val schemaVersion: Int = 1,
    val ui: UiConfig = UiConfig(),
    val kids: KidsConfig = KidsConfig(),
    val nfc: NfcConfig = NfcConfig(),
    val media: MediaConfig = MediaConfig(),
    val storage: StorageConfig = StorageConfig(),
    val debug: DebugConfig = DebugConfig(),
)

@Serializable
data class ThemePalette(
    val primary: String,
    val background: String,
    val surface: String,
    val textPrimary: String,
    val textSecondary: String,
    val success: String,
    val warning: String,
    val error: String,
    val tilePalette: List<String> = emptyList(),
)

@Serializable
data class LayoutTokens(
    val simpleModeMinTouchTargetDp: Int = 72,
    val simpleModeMinGapDp: Int = 16,
    val advancedModeMinTouchTargetDp: Int = 48,
    val borderRadiusSimpleDp: Int = 20,
    val borderRadiusAdvancedDp: Int = 12,
)

@Serializable
data class UiThemesConfig(
    val schemaVersion: Int = 1,
    val themes: Map<String, ThemePalette> = emptyMap(),
    val layout: LayoutTokens = LayoutTokens(),
)

@Serializable
data class FeatureFlagsConfig(
    val schemaVersion: Int = 1,
    val enableTagSimulator: Boolean = false,
    val enableQrFallback: Boolean = true,
    val enableModificationCards: Boolean = true,
    val enableAdminTag: Boolean = true,
    val enableWebhooks: Boolean = false,
    val enableEmbeddedYouTubePlayer: Boolean = false,
    val enableDiagnosticLogExport: Boolean = true,
)

@Serializable
data class DebounceBounds(
    val min: Int = 500,
    val max: Int = 5000,
    val default: Int = 2000,
)

@Serializable
data class NfcProfileConfig(
    val schemaVersion: Int = 1,
    val randomUidByteLength: Int = 4,
    val randomUidPrefixHex: String = "08",
    val iso15693ReverseByteOrderOnAndroid: Boolean = true,
    val tonieSlixLPrefixHex: String = "E00403",
    val allowedUrlSchemes: List<String> = listOf("https", "vnd.youtube"),
    val debounceBoundsMs: DebounceBounds = DebounceBounds(),
)

/**
 * Combined effective configuration exposed live via ConfigRepository.
 */
data class EffectiveAppConfig(
    val settings: AppSettingsConfig,
    val themes: UiThemesConfig,
    val features: FeatureFlagsConfig,
    val nfcProfile: NfcProfileConfig,
    val overriddenPaths: Set<String> = emptySet(),
)
