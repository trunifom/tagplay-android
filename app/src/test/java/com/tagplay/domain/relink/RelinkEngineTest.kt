package com.tagplay.domain.relink

import com.tagplay.domain.model.TagAction
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelinkEngineTest {
    private val sampleIndex =
        listOf(
            IndexedMediaItem(
                documentUri = "content://tree/1/doc/pumuckl1",
                rootTreeUri = "content://tree/1",
                relativePath = "Hoerspiele/Pumuckl/folge_01.mp3",
                fileName = "folge_01.mp3",
                fileSizeBytes = 42_819_044L,
                mimeType = "audio/mpeg",
            ),
            IndexedMediaItem(
                documentUri = "content://tree/1/doc/dup_a",
                rootTreeUri = "content://tree/1",
                relativePath = "AlbumA/track.mp3",
                fileName = "track.mp3",
                fileSizeBytes = 5_000_000L,
                mimeType = "audio/mpeg",
            ),
            IndexedMediaItem(
                documentUri = "content://tree/2/doc/dup_b",
                rootTreeUri = "content://tree/2",
                relativePath = "AlbumB/track.mp3",
                fileName = "track.mp3",
                fileSizeBytes = 5_000_000L,
                mimeType = "audio/mpeg",
            ),
        )

    private fun mapping(action: TagAction): TagMapping =
        TagMapping(
            id = "m-1",
            tagKey = "uid:E004035012345678",
            label = "Pumuckl Folge 1",
            action = action,
            enabled = true,
            createdAt = "2026-11-20T14:00:00Z",
            updatedAt = "2026-11-29T19:12:00Z",
        )

    @Test
    fun `stage 1 links exact normalized relativePath match`() {
        val input =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_AUDIO,
                    relativePath = "/hoerspiele\\pumuckl/folge_01.mp3",
                    fileName = "folge_01.mp3",
                    fileSizeBytes = 42_819_044L,
                ),
            )
        val outcome = RelinkEngine.relink(input, sampleIndex)
        assertEquals(RelinkStatus.LINKED, outcome.status)
        assertEquals("content://tree/1/doc/pumuckl1", outcome.mapping.action.documentUri)
        assertEquals("content://tree/1", outcome.mapping.action.folderTreeUri)
        assertTrue(outcome.candidates.isEmpty())
    }

    @Test
    fun `stage 2 falls back to unique fileName plus fileSizeBytes when path changed`() {
        val input =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_AUDIO,
                    relativePath = "OldFolder/folge_01.mp3",
                    fileName = "FOLGE_01.MP3",
                    fileSizeBytes = 42_819_044L,
                ),
            )
        val outcome = RelinkEngine.relink(input, sampleIndex)
        assertEquals(RelinkStatus.LINKED, outcome.status)
        assertEquals("content://tree/1/doc/pumuckl1", outcome.mapping.action.documentUri)
        assertEquals("Hoerspiele/Pumuckl/folge_01.mp3", outcome.mapping.action.relativePath)
    }

    @Test
    fun `stage 2 marks ambiguous matches or name-only matches as needs_confirmation`() {
        val ambiguous =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_VIDEO,
                    relativePath = "Moved/track.mp3",
                    fileName = "track.mp3",
                    fileSizeBytes = 5_000_000L,
                ),
            )
        val ambiguousOutcome = RelinkEngine.relink(ambiguous, sampleIndex)
        assertEquals(RelinkStatus.NEEDS_CONFIRMATION, ambiguousOutcome.status)
        assertEquals(2, ambiguousOutcome.candidates.size)

        val sizeMismatch =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_AUDIO,
                    relativePath = "Moved/folge_01.mp3",
                    fileName = "folge_01.mp3",
                    fileSizeBytes = 999L,
                ),
            )
        val mismatchOutcome = RelinkEngine.relink(sizeMismatch, sampleIndex)
        assertEquals(RelinkStatus.NEEDS_CONFIRMATION, mismatchOutcome.status)
        assertEquals(1, mismatchOutcome.candidates.size)
    }

    @Test
    fun `stage 3 marks absent files as missing_file and preserves already valid uris`() {
        val missing =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_AUDIO,
                    relativePath = "Gone/missing.mp3",
                    fileName = "missing.mp3",
                    fileSizeBytes = 1234L,
                ),
            )
        val missingOutcome = RelinkEngine.relink(missing, sampleIndex)
        assertEquals(RelinkStatus.MISSING_FILE, missingOutcome.status)

        val alreadyLinked =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_AUDIO,
                    documentUri = "content://tree/1/doc/pumuckl1",
                ),
            )
        assertEquals(RelinkStatus.LINKED, RelinkEngine.relink(alreadyLinked, sampleIndex).status)
    }

    @Test
    fun `relinks local folder playlists and passes through non-local actions`() {
        val folder =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                    relativePath = "Hoerspiele/Pumuckl",
                ),
            )
        val folderOutcome = RelinkEngine.relink(folder, sampleIndex)
        assertEquals(RelinkStatus.LINKED, folderOutcome.status)
        assertEquals("content://tree/1", folderOutcome.mapping.action.folderTreeUri)

        val missingFolder =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                    relativePath = "NonExistentFolder",
                ),
            )
        assertEquals(RelinkStatus.MISSING_FILE, RelinkEngine.relink(missingFolder, sampleIndex).status)

        val ytMapping =
            mapping(
                TagAction(
                    type = TagActionType.YOUTUBE_VIDEO,
                    videoId = "dQw4w9WgXcQ",
                ),
            )
        assertEquals(RelinkStatus.LINKED, RelinkEngine.relink(ytMapping, emptyList()).status)
    }

    @Test
    fun `covers ambiguous folder roots existing tree uris and null folder paths`() {
        val multiRootIndex =
            sampleIndex +
                listOf(
                    IndexedMediaItem(
                        documentUri = "content://tree/2/doc/pumuckl_copy",
                        rootTreeUri = "content://tree/2",
                        relativePath = "Hoerspiele/Pumuckl/folge_02.mp3",
                        fileName = "folge_02.mp3",
                        fileSizeBytes = 123L,
                        mimeType = "audio/mpeg",
                    ),
                )
        val ambiguousFolder =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                    relativePath = "Hoerspiele/Pumuckl",
                ),
            )
        val ambiguousRes = RelinkEngine.relink(ambiguousFolder, multiRootIndex)
        assertEquals(RelinkStatus.NEEDS_CONFIRMATION, ambiguousRes.status)
        assertEquals(2, ambiguousRes.candidates.size)

        val validTree =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                    folderTreeUri = "content://tree/1",
                ),
            )
        assertEquals(RelinkStatus.LINKED, RelinkEngine.relink(validTree, sampleIndex).status)

        val staleTreeNoPath =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                    folderTreeUri = "content://tree/deleted",
                    relativePath = null,
                ),
            )
        assertEquals(RelinkStatus.MISSING_FILE, RelinkEngine.relink(staleTreeNoPath, sampleIndex).status)

        val exactPathFolder =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_FOLDER_PLAYLIST,
                    relativePath = "Hoerspiele/Pumuckl/folge_01.mp3",
                ),
            )
        assertEquals(RelinkStatus.LINKED, RelinkEngine.relink(exactPathFolder, sampleIndex).status)
    }

    @Test
    fun `covers stale uris missing metadata null file size and all passthrough action types`() {
        val staleUriNoSize =
            mapping(
                TagAction(
                    type = TagActionType.LOCAL_AUDIO,
                    documentUri = "content://tree/old/doc/gone",
                    relativePath = "",
                    fileName = "folge_01.mp3",
                    fileSizeBytes = null,
                ),
            )
        val noSizeRes = RelinkEngine.relink(staleUriNoSize, sampleIndex)
        assertEquals(RelinkStatus.NEEDS_CONFIRMATION, noSizeRes.status)
        assertEquals(1, noSizeRes.candidates.size)

        val emptyMetadata = mapping(TagAction(type = TagActionType.LOCAL_AUDIO))
        assertEquals(RelinkStatus.MISSING_FILE, RelinkEngine.relink(emptyMetadata, sampleIndex).status)

        val passthroughTypes =
            listOf(
                TagActionType.YOUTUBE_MUSIC_TRACK,
                TagActionType.YOUTUBE_PLAYLIST,
                TagActionType.MODIFIER_SLEEP_TIMER,
                TagActionType.MODIFIER_PLAYBACK_CONTROL,
                TagActionType.MODIFIER_ADMIN_MODE,
                TagActionType.WEBHOOK_HTTP,
            )
        for (type in passthroughTypes) {
            assertEquals(RelinkStatus.LINKED, RelinkEngine.relink(mapping(TagAction(type = type)), emptyList()).status)
        }
    }
}
