package com.tagplay

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import com.tagplay.data.backup.BackupImportMode
import com.tagplay.data.db.ScanHistoryEntity
import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.LogLevel
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.ActionRouter
import com.tagplay.domain.model.PlaybackCommand
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.nfc.DebounceDecision
import com.tagplay.domain.nfc.NormalizedNfcTag
import com.tagplay.domain.relink.IndexedMediaItem
import com.tagplay.domain.relink.RelinkStatus
import com.tagplay.external.ShareTargetResult
import com.tagplay.media.PlayableQueueItem
import com.tagplay.nfc.NfcFeedbackKind
import com.tagplay.nfc.NfcScanEvent
import com.tagplay.nfc.NfcScanSource
import com.tagplay.ui.advanced.TagAssignmentSeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import java.time.Instant

/**
 * Orchestrates NFC events, interactive unknown-tag & share-target assignment flows,
 * ActionRouter playback commands, SAF folder indexing, JSON v1 backup export/import,
 * and settings updates on behalf of [MainActivity].
 */
class MainActivityController(
    private val container: TagPlayAppContainer,
    private val contentResolver: ContentResolver,
    private val scope: CoroutineScope,
    private val onSwitchToKidsMode: () -> Unit,
    private val onSwitchToAdvancedMode: () -> Unit,
) {
    private val _bannerError = MutableStateFlow<TagPlayError?>(null)
    val bannerError: StateFlow<TagPlayError?> = _bannerError.asStateFlow()

    private val _lastInspectedTag = MutableStateFlow<NormalizedNfcTag?>(null)
    val lastInspectedTag: StateFlow<NormalizedNfcTag?> = _lastInspectedTag.asStateFlow()

    private val _pendingAssignment = MutableStateFlow<TagAssignmentSeed?>(null)
    val pendingAssignment: StateFlow<TagAssignmentSeed?> = _pendingAssignment.asStateFlow()

    private val _indexedMedia = MutableStateFlow<List<IndexedMediaItem>>(emptyList())
    val indexedMedia: StateFlow<List<IndexedMediaItem>> = _indexedMedia.asStateFlow()

    fun dismissError() {
        _bannerError.value = null
        container.playbackCoordinator.clearError()
    }

    /**
     * Opens or dismisses the interactive Tag Assignment / Edit dialog and refreshes indexed SAF media.
     */
    fun openAssignment(seed: TagAssignmentSeed?) {
        _pendingAssignment.value = seed
        if (seed != null) {
            scope.launch {
                _indexedMedia.value =
                    container.repository
                        .getAllIndexedMedia()
                        .getOrNull()
                        .orEmpty()
            }
        }
    }

    /**
     * Persists a validated [TagMapping] into Room and closes the assignment dialog.
     */
    fun saveMapping(mapping: TagMapping) {
        scope.launch {
            when (val res = container.repository.upsertMapping(mapping, RelinkStatus.LINKED)) {
                is Result.Ok -> _pendingAssignment.value = null
                is Result.Err -> recordAndShowError("STORAGE", res.error)
            }
        }
    }

    fun processIncomingIntent(incoming: Intent?) {
        val cfg = container.configRepository.config.value
        val nfcResult = container.nfcIntentHandler.consumeIntent(incoming, cfg.settings.nfc)
        if (nfcResult != null) {
            val event =
                when (nfcResult) {
                    is Result.Ok -> NfcScanEvent.TagDiscovered(nfcResult.value, NfcScanSource.BACKGROUND_INTENT)
                    is Result.Err -> NfcScanEvent.ScanError(nfcResult.error, NfcScanSource.BACKGROUND_INTENT)
                }
            handleNfcEvent(event)
            return
        }

        if (container.shareTargetHandler.isShareIntent(incoming)) {
            scope.launch {
                val shareResult = container.shareTargetHandler.consumeShareIntent(incoming) ?: return@launch
                when (shareResult) {
                    is Result.Ok -> handleShareResult(shareResult.value)
                    is Result.Err -> recordAndShowError("SHARE", shareResult.error)
                }
            }
        }
    }

    fun handleNfcEvent(event: NfcScanEvent) {
        when (event) {
            is NfcScanEvent.TagDiscovered -> {
                container.nfcFeedbackController.signal(
                    NfcFeedbackKind.ACCEPTED,
                    container.configRepository.config.value.settings.nfc,
                )
                handleDiscoveredTag(event.tag)
            }

            is NfcScanEvent.TagRemoved -> {
                if (container.configRepository.config.value.settings.nfc.pauseOnTagRemoved) {
                    container.playbackCoordinator.pause()
                }
            }

            is NfcScanEvent.ScanError -> {
                container.nfcFeedbackController.signal(
                    NfcFeedbackKind.REJECTED,
                    container.configRepository.config.value.settings.nfc,
                )
                recordAndShowError("NFC", event.error)
            }
        }
    }

    fun executeStoredMapping(stored: StoredTagMapping) {
        scope.launch {
            val cfg = container.configRepository.config.value
            val nowIso = Instant.now().toString()
            when (val routed = ActionRouter.route(stored.mapping, cfg)) {
                is Result.Err -> {
                    recordAndShowError("ROUTER", routed.error)
                    recordHistory(stored, outcome = "error", errorCode = routed.error.code.name, nowIso = nowIso)
                }

                is Result.Ok -> {
                    executeCommand(stored, routed.value, cfg)
                    recordHistory(stored, outcome = "matched", errorCode = null, nowIso = nowIso)
                }
            }
        }
    }

    fun updateSettingOverride(
        dotPath: String,
        value: JsonElement,
    ) {
        scope.launch {
            when (val res = container.configRepository.updateOverride(dotPath, value)) {
                is Result.Ok -> {
                    container.diagnosticLogBuffer.setMinLevel(res.value.settings.debug.logLevel)
                    if (dotPath == "nfc.backgroundLaunchAliasEnabled") {
                        container.nfcBackgroundLaunchManager.setAliasEnabled(
                            res.value.settings.nfc.backgroundLaunchAliasEnabled,
                        )
                    }
                }

                is Result.Err -> {
                    recordAndShowError("CONFIG", res.error)
                }
            }
        }
    }

    fun handlePickedSafTree(uri: Uri?) {
        scope.launch {
            val res = container.safFolderIndexer.registerAndIndexFolder(uri, "", Instant.now().toString())
            if (res is Result.Err) {
                recordAndShowError("SAF", res.error)
            } else {
                _indexedMedia.value =
                    container.repository
                        .getAllIndexedMedia()
                        .getOrNull()
                        .orEmpty()
            }
        }
    }

    fun handleExportBackupUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val exported = container.backupManager.exportBackup(BuildConfig.VERSION_NAME, Instant.now().toString())
            when (exported) {
                is Result.Ok -> SafUriTextIo.writeText(contentResolver, uri, exported.value, ::recordAndShowError)
                is Result.Err -> recordAndShowError("BACKUP", exported.error)
            }
        }
    }

    fun handleImportBackupUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val content = SafUriTextIo.readText(contentResolver, uri, ::recordAndShowError) ?: return@launch
            when (val imported = container.backupManager.importBackup(content, BackupImportMode.MERGE)) {
                is Result.Ok -> imported.value.warning?.let { recordAndShowError("BACKUP", it) }
                is Result.Err -> recordAndShowError("BACKUP", imported.error)
            }
        }
    }

    fun handleExportDiagnosticsUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            SafUriTextIo.writeText(
                contentResolver,
                uri,
                container.diagnosticLogBuffer.exportText(),
                ::recordAndShowError,
            )
        }
    }

    private fun handleShareResult(result: ShareTargetResult) {
        val currentTagKey =
            _lastInspectedTag.value
                ?.takeIf { !it.isRandomUid }
                ?.tagKey
                .orEmpty()
        when (result) {
            is ShareTargetResult.YouTubeLink -> {
                val url = result.parsedUrl.canonicalUrl
                container.diagnosticLogBuffer.record(LogLevel.INFO, "SHARE", "Shared YouTube: $url")
                openAssignment(
                    TagAssignmentSeed(
                        tagKey = currentTagKey,
                        initialActionType = TagActionType.YOUTUBE_VIDEO,
                        initialYouTubeUrl = url,
                    ),
                )
            }

            is ShareTargetResult.MatchedIndexedMedia -> {
                val item = result.mediaItem
                container.diagnosticLogBuffer.record(LogLevel.INFO, "SHARE", "Shared SAF media: ${item.relativePath}")
                val type =
                    if (item.mimeType.startsWith("video/")) {
                        TagActionType.LOCAL_VIDEO
                    } else {
                        TagActionType.LOCAL_AUDIO
                    }
                openAssignment(
                    TagAssignmentSeed(
                        tagKey = currentTagKey,
                        initialLabel = item.fileName.substringBeforeLast('.'),
                        initialActionType = type,
                        initialMedia = item,
                    ),
                )
            }

            is ShareTargetResult.RequiresSafCopyOrPicker -> {
                val msg = "Datei '${result.displayName}' erst in SAF-Ordner indexieren"
                container.diagnosticLogBuffer.record(LogLevel.WARN, "SHARE", msg)
                recordAndShowError("SHARE", TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, msg))
            }
        }
    }

    private fun handleDiscoveredTag(tag: NormalizedNfcTag) {
        _lastInspectedTag.value = tag
        // If an assignment dialog is already open without a tag key (e.g. from ACTION_SEND), bind the scanned tag.
        val openDraft = _pendingAssignment.value
        if (openDraft != null && openDraft.tagKey.isBlank() && !tag.isRandomUid) {
            _pendingAssignment.value = openDraft.copy(tagKey = tag.tagKey)
            return
        }

        val cfg = container.configRepository.config.value
        val activeKey = container.playbackCoordinator.uiState.value.activeTagKey
        val decision =
            container.tagScanDebouncer.evaluate(
                tagKey = tag.tagKey,
                activeTagKey = activeKey,
                debounceMs = cfg.settings.nfc.debounceMs,
                sameTagPolicy = cfg.settings.nfc.sameTagPolicy,
            )

        when (decision) {
            DebounceDecision.DEBOUNCED,
            DebounceDecision.IGNORED_BY_POLICY,
            -> {
                return
            }

            DebounceDecision.TOGGLE_PAUSE -> {
                container.playbackCoordinator.togglePlayPause()
            }

            DebounceDecision.RESTART -> {
                container.playbackCoordinator.seekRelative(-Int.MAX_VALUE / 2)
                container.playbackCoordinator.play()
            }

            DebounceDecision.TRIGGER_NEW -> {
                triggerMappedTag(tag)
            }
        }
    }

    private fun triggerMappedTag(tag: NormalizedNfcTag) {
        scope.launch {
            val cfg = container.configRepository.config.value
            val stored = container.repository.getMappingByTagKey(tag.tagKey).getOrNull()
            if (stored == null) {
                if (cfg.settings.storage.recordUnknownTagsInHistory) {
                    container.repository.recordScanHistory(
                        ScanHistoryEntity(
                            tagKey = tag.tagKey,
                            outcome = "unknown",
                            scannedAt = Instant.now().toString(),
                        ),
                        cfg.settings.storage.historyMaxEntries,
                    )
                }
                // In Advanced Mode, immediately offer to assign unknown non-random tags.
                if (cfg.settings.ui.mode == UiMode.ADVANCED && !tag.isRandomUid) {
                    openAssignment(TagAssignmentSeed(tagKey = tag.tagKey))
                }
                return@launch
            }
            executeStoredMapping(stored)
        }
    }

    private suspend fun executeCommand(
        stored: StoredTagMapping,
        command: PlaybackCommand,
        cfg: EffectiveAppConfig,
    ) {
        when (command) {
            is PlaybackCommand.PlayLocalMedia -> {
                playLocalFile(stored, command, cfg)
            }

            is PlaybackCommand.PlayLocalFolder -> {
                playLocalFolder(stored, command, cfg)
            }

            is PlaybackCommand.OpenExternalYouTube -> {
                launchExternalYouTube(command, cfg)
            }

            is PlaybackCommand.ApplySleepTimer -> {
                container.playbackCoordinator.startSleepTimer(command.durationMinutes, command.finishCurrentTrack)
            }

            is PlaybackCommand.ApplyPlaybackControl -> {
                container.playbackCoordinator.applyPlaybackControl(command.control, cfg)
            }

            is PlaybackCommand.ToggleAdminMode -> {
                if (cfg.settings.ui.mode == UiMode.SIMPLE) onSwitchToAdvancedMode() else onSwitchToKidsMode()
            }

            is PlaybackCommand.TriggerWebhook -> {
                container.diagnosticLogBuffer.record(LogLevel.INFO, "WEBHOOK", "Webhook triggered: ${command.url}")
            }
        }
    }

    private suspend fun playLocalFile(
        stored: StoredTagMapping,
        command: PlaybackCommand.PlayLocalMedia,
        cfg: EffectiveAppConfig,
    ) {
        val uri = command.documentUri
        if (uri.isNullOrBlank()) {
            recordAndShowError(
                "MEDIA",
                TagPlayError.of(TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND, "Local file not yet relinked"),
            )
            return
        }
        container.playbackCoordinator.playQueue(
            mappingId = stored.mapping.id,
            tagKey = stored.mapping.tagKey,
            title = stored.mapping.label,
            items = listOf(PlayableQueueItem(uri, stored.mapping.label, command.isVideo)),
            resumePlayback = command.resumePlayback,
            config = cfg,
        )
    }

    private suspend fun playLocalFolder(
        stored: StoredTagMapping,
        command: PlaybackCommand.PlayLocalFolder,
        cfg: EffectiveAppConfig,
    ) {
        val treeUri = command.folderTreeUri
        val items =
            if (!treeUri.isNullOrBlank()) {
                container.database.safMediaDao().getMediaByRoot(treeUri).map {
                    PlayableQueueItem(it.documentUri, it.fileName, it.mimeType.startsWith("video/"))
                }
            } else {
                emptyList()
            }
        container.playbackCoordinator.playQueue(
            mappingId = stored.mapping.id,
            tagKey = stored.mapping.tagKey,
            title = stored.mapping.label,
            items = if (command.shuffle) items.shuffled() else items,
            resumePlayback = command.resumePlayback,
            config = cfg,
        )
    }

    private fun launchExternalYouTube(
        command: PlaybackCommand.OpenExternalYouTube,
        cfg: EffectiveAppConfig,
    ) {
        val launchRes =
            container.youTubeLauncher.launch(
                service = command.service,
                videoId = command.videoId,
                playlistId = command.playlistId,
                startSeconds = command.startSeconds,
                fallbackRawUrl = command.url,
                preferNativeApp = cfg.settings.media.youtubeOpenMode == "native_app",
            )
        if (launchRes is Result.Err) {
            recordAndShowError("YOUTUBE", launchRes.error)
        }
    }

    private suspend fun recordHistory(
        stored: StoredTagMapping,
        outcome: String,
        errorCode: String?,
        nowIso: String,
    ) {
        val maxEntries = container.configRepository.config.value.settings.storage.historyMaxEntries
        container.repository.recordScanHistory(
            ScanHistoryEntity(
                tagKey = stored.mapping.tagKey,
                mappingId = stored.mapping.id,
                labelSnapshot = stored.mapping.label,
                outcome = outcome,
                errorCode = errorCode,
                scannedAt = nowIso,
            ),
            maxEntries,
        )
    }

    private fun recordAndShowError(
        tag: String,
        error: TagPlayError,
    ) {
        container.diagnosticLogBuffer.recordError(tag, error)
        _bannerError.value = error
    }
}
