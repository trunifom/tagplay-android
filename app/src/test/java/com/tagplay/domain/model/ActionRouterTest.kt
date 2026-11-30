package com.tagplay.domain.model

import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.FeatureFlagsConfig
import com.tagplay.domain.config.KidsConfig
import com.tagplay.domain.config.NfcProfileConfig
import com.tagplay.domain.config.UiConfig
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.config.UiThemesConfig
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.youtube.YouTubeService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ActionRouterTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun config(
        mode: UiMode = UiMode.ADVANCED,
        blockExternalLinks: Boolean = true,
        enableModificationCards: Boolean = true,
        enableAdminTag: Boolean = true,
        enableWebhooks: Boolean = false,
    ): EffectiveAppConfig =
        EffectiveAppConfig(
            settings =
                AppSettingsConfig(
                    ui = UiConfig(mode = mode),
                    kids = KidsConfig(blockExternalLinks = blockExternalLinks),
                ),
            themes = UiThemesConfig(),
            features =
                FeatureFlagsConfig(
                    enableModificationCards = enableModificationCards,
                    enableAdminTag = enableAdminTag,
                    enableWebhooks = enableWebhooks,
                ),
            nfcProfile = NfcProfileConfig(),
        )

    private fun mapping(
        action: TagAction,
        enabled: Boolean = true,
    ): TagMapping =
        TagMapping(
            id = "map-1",
            tagKey = "uid:E0040332350121E7",
            label = "Test Mapping",
            action = action,
            enabled = enabled,
            createdAt = "2026-11-30T10:00:00Z",
            updatedAt = "2026-11-30T10:00:00Z",
        )

    @Test
    fun `action types match schemas backup v1 contract exactly`() {
        val schemaFile = resolveRepoFile("schemas/backup.v1.schema.json")
        val root = json.parseToJsonElement(schemaFile.readText()).jsonObject
        val schemaTypes =
            root
                .getValue("properties")
                .jsonObject
                .getValue("mappings")
                .jsonObject
                .getValue("items")
                .jsonObject
                .getValue("properties")
                .jsonObject
                .getValue("action")
                .jsonObject
                .getValue("properties")
                .jsonObject
                .getValue("type")
                .jsonObject
                .getValue("enum")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()

        val encodedTypes =
            TagActionType.entries
                .map { json.encodeToString(TagActionType.serializer(), it).trim('"') }
                .toSet()
        assertEquals(10, schemaTypes.size)
        assertEquals(schemaTypes, encodedTypes)
    }

    @Test
    fun `routes local audio video and folder actions cleanly`() {
        val cfg = config()

        val audioCmd =
            assertIs<Result.Ok<PlaybackCommand>>(
                ActionRouter.route(
                    mapping(TagAction(type = TagActionType.LOCAL_AUDIO, relativePath = "Hoerspiele/01.mp3")),
                    cfg,
                ),
            ).value
        val playAudio = assertIs<PlaybackCommand.PlayLocalMedia>(audioCmd)
        assertEquals(false, playAudio.isVideo)
        assertEquals(true, playAudio.resumePlayback)

        val videoCmd =
            assertIs<Result.Ok<PlaybackCommand>>(
                ActionRouter.route(
                    mapping(
                        TagAction(
                            type = TagActionType.LOCAL_VIDEO,
                            documentUri = "content://doc/1",
                            resumePlayback = false,
                        ),
                    ),
                    cfg,
                ),
            ).value
        val playVideo = assertIs<PlaybackCommand.PlayLocalMedia>(videoCmd)
        assertEquals(true, playVideo.isVideo)
        assertEquals(false, playVideo.resumePlayback)

        val folderCmd =
            assertIs<Result.Ok<PlaybackCommand>>(
                ActionRouter.route(
                    mapping(
                        TagAction(
                            type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                            folderTreeUri = "content://tree/1",
                            shuffle = true,
                        ),
                    ),
                    cfg,
                ),
            ).value
        assertEquals(true, assertIs<PlaybackCommand.PlayLocalFolder>(folderCmd).shuffle)

        val missingFile =
            ActionRouter.route(mapping(TagAction(type = TagActionType.LOCAL_AUDIO)), cfg)
        assertEquals(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, missingFile.errorOrNull()?.code)
    }

    @Test
    fun `enforces kids mode blocking on youtube and webhooks while allowing in advanced mode`() {
        val kidsBlocked = config(mode = UiMode.SIMPLE, blockExternalLinks = true, enableWebhooks = true)
        val kidsAllowed = config(mode = UiMode.SIMPLE, blockExternalLinks = false, enableWebhooks = true)
        val advanced = config(mode = UiMode.ADVANCED, blockExternalLinks = true, enableWebhooks = true)

        val ytMusic = mapping(TagAction(type = TagActionType.YOUTUBE_MUSIC_TRACK, videoId = "dQw4w9WgXcQ"))
        assertEquals(
            TagPlayErrorCode.ERR_YT_BLOCKED_IN_KIDS_MODE,
            ActionRouter.route(ytMusic, kidsBlocked).errorOrNull()?.code,
        )

        val ytMusicCmd = assertIs<Result.Ok<PlaybackCommand>>(ActionRouter.route(ytMusic, kidsAllowed)).value
        assertEquals(YouTubeService.YOUTUBE_MUSIC, assertIs<PlaybackCommand.OpenExternalYouTube>(ytMusicCmd).service)

        val ytPlaylist = mapping(TagAction(type = TagActionType.YOUTUBE_PLAYLIST, playlistId = "PL12345"))
        val ytPlaylistCmd = assertIs<Result.Ok<PlaybackCommand>>(ActionRouter.route(ytPlaylist, advanced)).value
        assertEquals(YouTubeService.YOUTUBE, assertIs<PlaybackCommand.OpenExternalYouTube>(ytPlaylistCmd).service)

        val missingYt = mapping(TagAction(type = TagActionType.YOUTUBE_VIDEO))
        assertEquals(TagPlayErrorCode.ERR_YT_INVALID_URL, ActionRouter.route(missingYt, advanced).errorOrNull()?.code)

        val webhook = mapping(TagAction(type = TagActionType.WEBHOOK_HTTP, url = "https://home.local/hook"))
        assertEquals(
            TagPlayErrorCode.ERR_YT_BLOCKED_IN_KIDS_MODE,
            ActionRouter.route(webhook, kidsBlocked).errorOrNull()?.code,
        )
        assertIs<PlaybackCommand.TriggerWebhook>(
            assertIs<Result.Ok<PlaybackCommand>>(ActionRouter.route(webhook, advanced)).value,
        )

        val insecureWebhook = mapping(TagAction(type = TagActionType.WEBHOOK_HTTP, url = "http://insecure.local"))
        assertEquals(
            TagPlayErrorCode.ERR_YT_INVALID_URL,
            ActionRouter.route(insecureWebhook, advanced).errorOrNull()?.code,
        )
    }

    @Test
    fun `routes modifier cards admin tag and respects disabled flags and mappings`() {
        val enabledCfg = config(enableModificationCards = true, enableAdminTag = true, enableWebhooks = false)
        val disabledCfg = config(enableModificationCards = false, enableAdminTag = false, enableWebhooks = false)

        val sleep = mapping(TagAction(type = TagActionType.MODIFIER_SLEEP_TIMER, durationMinutes = 15))
        val sleepCmd =
            assertIs<PlaybackCommand.ApplySleepTimer>(
                assertIs<Result.Ok<PlaybackCommand>>(ActionRouter.route(sleep, enabledCfg)).value,
            )
        assertEquals(15, sleepCmd.durationMinutes)
        assertEquals(
            TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
            ActionRouter.route(sleep, disabledCfg).errorOrNull()?.code,
        )

        val control =
            mapping(
                TagAction(
                    type = TagActionType.MODIFIER_PLAYBACK_CONTROL,
                    playbackControl = PlaybackControlCommand.NEXT,
                ),
            )
        val controlCmd =
            assertIs<PlaybackCommand.ApplyPlaybackControl>(
                assertIs<Result.Ok<PlaybackCommand>>(ActionRouter.route(control, enabledCfg)).value,
            )
        assertEquals(PlaybackControlCommand.NEXT, controlCmd.control)

        val defaultSleep = mapping(TagAction(type = TagActionType.MODIFIER_SLEEP_TIMER))
        assertEquals(
            30,
            assertIs<PlaybackCommand.ApplySleepTimer>(
                ActionRouter.route(defaultSleep, enabledCfg).getOrNull(),
            ).durationMinutes,
        )

        val defaultControl = mapping(TagAction(type = TagActionType.MODIFIER_PLAYBACK_CONTROL))
        assertEquals(
            PlaybackControlCommand.TOGGLE_PAUSE,
            assertIs<PlaybackCommand.ApplyPlaybackControl>(
                ActionRouter.route(defaultControl, enabledCfg).getOrNull(),
            ).control,
        )

        val ytUrlOnly = mapping(TagAction(type = TagActionType.YOUTUBE_VIDEO, url = "https://youtu.be/dQw4w9WgXcQ"))
        assertIs<PlaybackCommand.OpenExternalYouTube>(ActionRouter.route(ytUrlOnly, enabledCfg).getOrNull())

        val nullWebhook = mapping(TagAction(type = TagActionType.WEBHOOK_HTTP, url = null))
        assertEquals(
            TagPlayErrorCode.ERR_YT_INVALID_URL,
            ActionRouter.route(nullWebhook, config(enableWebhooks = true)).errorOrNull()?.code,
        )
    }

    @Test
    fun `routes admin tag and enforces disabled flags and mappings`() {
        val enabledCfg = config(enableModificationCards = true, enableAdminTag = true, enableWebhooks = false)
        val disabledCfg = config(enableModificationCards = false, enableAdminTag = false, enableWebhooks = false)

        val admin = mapping(TagAction(type = TagActionType.MODIFIER_ADMIN_MODE))
        assertEquals(PlaybackCommand.ToggleAdminMode, ActionRouter.route(admin, enabledCfg).getOrNull())
        assertEquals(
            TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED,
            ActionRouter.route(admin, disabledCfg).errorOrNull()?.code,
        )

        val disabledMapping = mapping(TagAction(type = TagActionType.MODIFIER_ADMIN_MODE), enabled = false)
        assertEquals(
            TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
            ActionRouter.route(disabledMapping, enabledCfg).errorOrNull()?.code,
        )

        val disabledWebhook = mapping(TagAction(type = TagActionType.WEBHOOK_HTTP, url = "https://example.com"))
        assertEquals(
            TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE,
            ActionRouter.route(disabledWebhook, enabledCfg).errorOrNull()?.code,
        )
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.first { it.isFile }
    }
}
