package com.tagplay.domain.model

import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.youtube.YouTubeService
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Exhaustive 10 action types defined in schemas/backup.v1.schema.json.
 */
@Serializable
enum class TagActionType {
    @SerialName("local_audio")
    LOCAL_AUDIO,

    @SerialName("local_video")
    LOCAL_VIDEO,

    @SerialName("local_folder_playlist")
    LOCAL_FOLDER_PLAYLIST,

    @SerialName("youtube_video")
    YOUTUBE_VIDEO,

    @SerialName("youtube_music_track")
    YOUTUBE_MUSIC_TRACK,

    @SerialName("youtube_playlist")
    YOUTUBE_PLAYLIST,

    @SerialName("modifier_sleep_timer")
    MODIFIER_SLEEP_TIMER,

    @SerialName("modifier_playback_control")
    MODIFIER_PLAYBACK_CONTROL,

    @SerialName("modifier_admin_mode")
    MODIFIER_ADMIN_MODE,

    @SerialName("webhook_http")
    WEBHOOK_HTTP,
}

@Serializable
enum class PlaybackControlCommand {
    @SerialName("toggle_pause")
    TOGGLE_PAUSE,

    @SerialName("stop")
    STOP,

    @SerialName("next")
    NEXT,

    @SerialName("previous")
    PREVIOUS,

    @SerialName("volume_up")
    VOLUME_UP,

    @SerialName("volume_down")
    VOLUME_DOWN,
}

@Serializable
data class TagAction(
    val type: TagActionType,
    val relativePath: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long? = null,
    val mimeType: String? = null,
    val documentUri: String? = null,
    val folderTreeUri: String? = null,
    val resumePlayback: Boolean? = null,
    val url: String? = null,
    val videoId: String? = null,
    val playlistId: String? = null,
    val startSeconds: Int? = null,
    val durationMinutes: Int? = null,
    val playbackControl: PlaybackControlCommand? = null,
    val shuffle: Boolean = false,
)

@Serializable
data class TagMapping(
    val id: String,
    val tagKey: String,
    val label: String,
    val action: TagAction,
    val enabled: Boolean = true,
    val createdAt: String,
    val updatedAt: String,
    val coverUri: String? = null,
    val accentColorHex: String? = null,
)

sealed interface PlaybackCommand {
    data class PlayLocalMedia(
        val mappingId: String,
        val isVideo: Boolean,
        val documentUri: String?,
        val relativePath: String?,
        val resumePlayback: Boolean,
    ) : PlaybackCommand

    data class PlayLocalFolder(
        val mappingId: String,
        val folderTreeUri: String?,
        val relativePath: String?,
        val shuffle: Boolean,
        val resumePlayback: Boolean,
    ) : PlaybackCommand

    data class OpenExternalYouTube(
        val mappingId: String,
        val service: YouTubeService,
        val videoId: String?,
        val playlistId: String?,
        val startSeconds: Int?,
        val url: String?,
    ) : PlaybackCommand

    data class ApplySleepTimer(
        val durationMinutes: Int,
        val finishCurrentTrack: Boolean,
    ) : PlaybackCommand

    data class ApplyPlaybackControl(
        val control: PlaybackControlCommand,
    ) : PlaybackCommand

    data object ToggleAdminMode : PlaybackCommand

    data class TriggerWebhook(
        val url: String,
    ) : PlaybackCommand
}

/**
 * Pure domain router translating a TagMapping into a PlaybackCommand while enforcing
 * kids-mode guardrails and feature flags from EffectiveAppConfig.
 */
object ActionRouter {
    fun route(
        mapping: TagMapping,
        config: EffectiveAppConfig,
    ): DomainResult<PlaybackCommand> {
        if (!mapping.enabled) {
            return Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    "Mapping '${mapping.id}' is disabled",
                ),
            )
        }

        val blockExternal = config.settings.ui.mode == UiMode.SIMPLE && config.settings.kids.blockExternalLinks
        val action = mapping.action

        return when (action.type) {
            TagActionType.LOCAL_AUDIO,
            TagActionType.LOCAL_VIDEO,
            -> routeLocalMedia(mapping, action, config)

            TagActionType.LOCAL_FOLDER_PLAYLIST -> routeLocalFolder(mapping, action, config)

            TagActionType.YOUTUBE_VIDEO,
            TagActionType.YOUTUBE_MUSIC_TRACK,
            TagActionType.YOUTUBE_PLAYLIST,
            -> routeYouTube(mapping, action, blockExternal)

            TagActionType.MODIFIER_SLEEP_TIMER -> routeSleepTimer(action, config)

            TagActionType.MODIFIER_PLAYBACK_CONTROL -> routePlaybackControl(action, config)

            TagActionType.MODIFIER_ADMIN_MODE -> routeAdminMode(config)

            TagActionType.WEBHOOK_HTTP -> routeWebhook(action, config, blockExternal)
        }
    }

    private fun routeLocalMedia(
        mapping: TagMapping,
        action: TagAction,
        config: EffectiveAppConfig,
    ): DomainResult<PlaybackCommand> =
        if (action.documentUri.isNullOrBlank() && action.relativePath.isNullOrBlank()) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND,
                    "Mapping '${mapping.id}' has no documentUri or relativePath",
                ),
            )
        } else {
            Result.Ok(
                PlaybackCommand.PlayLocalMedia(
                    mappingId = mapping.id,
                    isVideo = action.type == TagActionType.LOCAL_VIDEO,
                    documentUri = action.documentUri,
                    relativePath = action.relativePath,
                    resumePlayback = action.resumePlayback ?: config.settings.media.resumePlaybackDefault,
                ),
            )
        }

    private fun routeLocalFolder(
        mapping: TagMapping,
        action: TagAction,
        config: EffectiveAppConfig,
    ): DomainResult<PlaybackCommand> =
        Result.Ok(
            PlaybackCommand.PlayLocalFolder(
                mappingId = mapping.id,
                folderTreeUri = action.folderTreeUri,
                relativePath = action.relativePath,
                shuffle = action.shuffle,
                resumePlayback = action.resumePlayback ?: config.settings.media.resumePlaybackDefault,
            ),
        )

    private fun routeYouTube(
        mapping: TagMapping,
        action: TagAction,
        blockExternal: Boolean,
    ): DomainResult<PlaybackCommand> {
        val service =
            if (action.type == TagActionType.YOUTUBE_MUSIC_TRACK) {
                YouTubeService.YOUTUBE_MUSIC
            } else {
                YouTubeService.YOUTUBE
            }
        return when {
            blockExternal -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_YT_BLOCKED_IN_KIDS_MODE,
                        "External YouTube playback blocked in Simple/Kids mode",
                    ),
                )
            }

            action.videoId.isNullOrBlank() && action.playlistId.isNullOrBlank() && action.url.isNullOrBlank() -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_YT_INVALID_URL,
                        "Mapping '${mapping.id}' missing YouTube videoId, playlistId, and url",
                    ),
                )
            }

            else -> {
                Result.Ok(
                    PlaybackCommand.OpenExternalYouTube(
                        mappingId = mapping.id,
                        service = service,
                        videoId = action.videoId,
                        playlistId = action.playlistId,
                        startSeconds = action.startSeconds,
                        url = action.url,
                    ),
                )
            }
        }
    }

    private fun routeSleepTimer(
        action: TagAction,
        config: EffectiveAppConfig,
    ): DomainResult<PlaybackCommand> =
        routeModifier(config) {
            PlaybackCommand.ApplySleepTimer(
                durationMinutes = action.durationMinutes ?: config.settings.media.defaultSleepTimerMin,
                finishCurrentTrack = config.settings.media.sleepTimerFinishTrack,
            )
        }

    private fun routePlaybackControl(
        action: TagAction,
        config: EffectiveAppConfig,
    ): DomainResult<PlaybackCommand> =
        routeModifier(config) {
            PlaybackCommand.ApplyPlaybackControl(
                control = action.playbackControl ?: PlaybackControlCommand.TOGGLE_PAUSE,
            )
        }

    private fun routeAdminMode(config: EffectiveAppConfig): DomainResult<PlaybackCommand> =
        if (!config.features.enableAdminTag) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED,
                    "Admin NFC tag feature flag is disabled",
                ),
            )
        } else {
            Result.Ok(PlaybackCommand.ToggleAdminMode)
        }

    private fun routeModifier(
        config: EffectiveAppConfig,
        builder: () -> PlaybackCommand,
    ): DomainResult<PlaybackCommand> =
        if (!config.features.enableModificationCards) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                    "Modification cards feature flag is disabled",
                ),
            )
        } else {
            Result.Ok(builder())
        }

    private fun routeWebhook(
        action: TagAction,
        config: EffectiveAppConfig,
        blockExternal: Boolean,
    ): DomainResult<PlaybackCommand> {
        val targetUrl = action.url?.trim()
        return when {
            blockExternal -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_YT_BLOCKED_IN_KIDS_MODE,
                        "External webhook blocked in Simple/Kids mode",
                    ),
                )
            }

            !config.features.enableWebhooks -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
                        "Webhooks feature flag is disabled",
                    ),
                )
            }

            targetUrl.isNullOrBlank() || !targetUrl.startsWith("https://") -> {
                Result.Err(
                    TagPlayError.of(
                        TagPlayErrorCode.ERR_YT_INVALID_URL,
                        "Webhook requires a valid https:// URL",
                    ),
                )
            }

            else -> {
                Result.Ok(PlaybackCommand.TriggerWebhook(targetUrl))
            }
        }
    }
}
