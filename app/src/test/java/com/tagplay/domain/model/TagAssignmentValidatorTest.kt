package com.tagplay.domain.model

import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.relink.IndexedMediaItem
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TagAssignmentValidatorTest {
    private val sampleMedia =
        IndexedMediaItem(
            documentUri = "content://tree/1/doc/pumuckl",
            rootTreeUri = "content://tree/1",
            relativePath = "Hoerspiele/Pumuckl/01.mp3",
            fileName = "01.mp3",
            fileSizeBytes = 10_240L,
            mimeType = "audio/mpeg",
        )

    @Test
    fun `rejects 4-byte 08 random uid but accepts legitimate 7-byte 08 uid`() {
        val randomRes =
            TagAssignmentValidator.buildMapping(
                draft =
                    TagAssignmentDraft(
                        rawTagKey = "08:A1:B2:C3",
                        label = "Kreditkarte",
                        actionType = TagActionType.MODIFIER_ADMIN_MODE,
                    ),
                nowIso = "2026-11-30T12:00:00Z",
            )
        val err = assertIs<Result.Err<*>>(randomRes)
        assertEquals(TagPlayErrorCode.ERR_NFC_RANDOM_UID, (err.error as com.tagplay.domain.error.TagPlayError).code)

        val valid7Byte =
            TagAssignmentValidator.buildMapping(
                draft =
                    TagAssignmentDraft(
                        rawTagKey = "uid:08-01-02-03-04-05-06",
                        label = "Legitimer 7-Byte Tag",
                        actionType = TagActionType.MODIFIER_ADMIN_MODE,
                    ),
                nowIso = "2026-11-30T12:00:00Z",
                idGenerator = { "id-7byte" },
            )
        val ok = assertIs<Result.Ok<TagMapping>>(valid7Byte)
        assertEquals("uid:08010203040506", ok.value.tagKey)
        assertEquals("id-7byte", ok.value.id)
    }

    @Test
    fun `validates blank tag keys malformed hex and blank labels cleanly`() {
        val blankKey =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(rawTagKey = "  ", label = "Test", actionType = TagActionType.MODIFIER_ADMIN_MODE),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_NFC_TAG_LOST, blankKey.errorOrNull()?.code)

        val badHex =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:ZZZ",
                    label = "Test",
                    actionType = TagActionType.MODIFIER_ADMIN_MODE,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE, badHex.errorOrNull()?.code)

        val blankLabel =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:E0040332350121E7",
                    label = "   ",
                    actionType = TagActionType.MODIFIER_ADMIN_MODE,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE, blankLabel.errorOrNull()?.code)
    }

    @Test
    fun `builds local media and folder mappings and preserves existing ids on edit`() {
        val missingMedia =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:E0040332350121E7",
                    label = "Pumuckl",
                    actionType = TagActionType.LOCAL_AUDIO,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, missingMedia.errorOrNull()?.code)

        val validLocal =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:E0040332350121E7",
                    label = "Pumuckl Folge 1",
                    actionType = TagActionType.LOCAL_VIDEO,
                    selectedMedia = sampleMedia,
                    existingId = "existing-42",
                    existingCreatedAt = "2026-11-01T10:00:00Z",
                ),
                "2026-11-30T12:00:00Z",
            )
        val okLocal = assertIs<Result.Ok<TagMapping>>(validLocal)
        assertEquals("existing-42", okLocal.value.id)
        assertEquals("2026-11-01T10:00:00Z", okLocal.value.createdAt)
        assertEquals("content://tree/1/doc/pumuckl", okLocal.value.action.documentUri)

        val missingFolder =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:E0040332350121E7",
                    label = "Ordner",
                    actionType = TagActionType.LOCAL_FOLDER_PLAYLIST,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, missingFolder.errorOrNull()?.code)

        val validFolder =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:E0040332350121E7",
                    label = "Hoerspiele",
                    actionType = TagActionType.LOCAL_FOLDER_PLAYLIST,
                    selectedFolderTreeUri = "content://tree/1",
                    selectedFolderDisplayName = "Hoerspiele",
                    shuffle = true,
                ),
                "2026-11-30T12:00:00Z",
            )
        val okFolder = assertIs<Result.Ok<TagMapping>>(validFolder)
        assertEquals("content://tree/1", okFolder.value.action.folderTreeUri)
        assertTrue(okFolder.value.action.shuffle)
    }

    @Test
    fun `normalizes youtube music and playlist urls cleanly`() {
        val invalidYt =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Bad Link",
                    actionType = TagActionType.YOUTUBE_VIDEO,
                    rawYouTubeUrl = "javascript:alert(1)",
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_YT_INVALID_URL, invalidYt.errorOrNull()?.code)

        val validYtMusic =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Kinderlieder",
                    actionType = TagActionType.YOUTUBE_VIDEO,
                    rawYouTubeUrl = "https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=trackme",
                ),
                "2026-11-30T12:00:00Z",
            )
        val okYt = assertIs<Result.Ok<TagMapping>>(validYtMusic)
        assertEquals(TagActionType.YOUTUBE_MUSIC_TRACK, okYt.value.action.type)
        assertEquals("dQw4w9WgXcQ", okYt.value.action.videoId)

        val playlist =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Playlist",
                    actionType = TagActionType.YOUTUBE_VIDEO,
                    rawYouTubeUrl = "https://www.youtube.com/playlist?list=PL1234567890",
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagActionType.YOUTUBE_PLAYLIST, playlist.getOrNull()?.action?.type)
    }

    @Test
    fun `validates sleep timer bounds playback control modifiers and webhook guard`() {
        val badSleep =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Sleep",
                    actionType = TagActionType.MODIFIER_SLEEP_TIMER,
                    sleepTimerMinutes = 999,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE, badSleep.errorOrNull()?.code)

        val okSleep =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Schlafkarte",
                    actionType = TagActionType.MODIFIER_SLEEP_TIMER,
                    sleepTimerMinutes = 20,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(20, okSleep.getOrNull()?.action?.durationMinutes)

        val okControl =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Weiter",
                    actionType = TagActionType.MODIFIER_PLAYBACK_CONTROL,
                    playbackControl = PlaybackControlCommand.NEXT,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(PlaybackControlCommand.NEXT, okControl.getOrNull()?.action?.playbackControl)

        val webhookErr =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Hook",
                    actionType = TagActionType.WEBHOOK_HTTP,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE, webhookErr.errorOrNull()?.code)
    }

    @Test
    fun `validates optional hex accent color and normalizes uppercase`() {
        val validColor =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Ozean-Karte",
                    actionType = TagActionType.MODIFIER_ADMIN_MODE,
                    accentColorHex = "#1565c0",
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals("#1565C0", validColor.getOrNull()?.accentColorHex)

        val invalidColor =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Bad Color",
                    actionType = TagActionType.MODIFIER_ADMIN_MODE,
                    accentColorHex = "not-a-color",
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE, invalidColor.errorOrNull()?.code)
    }

    @Test
    fun `allows valid https webhook when feature flag enabled and rejects unsafe urls`() {
        val ok =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Licht an",
                    actionType = TagActionType.WEBHOOK_HTTP,
                    rawYouTubeUrl = "https://home.example.com/hook",
                    webhooksEnabled = true,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagActionType.WEBHOOK_HTTP, ok.getOrNull()?.action?.type)
        assertEquals("https://home.example.com/hook", ok.getOrNull()?.action?.url)

        val insecure =
            TagAssignmentValidator.buildMapping(
                TagAssignmentDraft(
                    rawTagKey = "uid:0485C85A402B80",
                    label = "Licht an",
                    actionType = TagActionType.WEBHOOK_HTTP,
                    rawYouTubeUrl = "http://home.example.com/hook",
                    webhooksEnabled = true,
                ),
                "2026-11-30T12:00:00Z",
            )
        assertEquals(TagPlayErrorCode.ERR_YT_INVALID_URL, insecure.errorOrNull()?.code)
    }
}
