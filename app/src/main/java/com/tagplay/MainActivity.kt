package com.tagplay

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.lifecycleScope
import com.tagplay.data.backup.BackupImportMode
import com.tagplay.domain.backup.BackupReminderEvaluator
import com.tagplay.domain.config.LogLevel
import com.tagplay.domain.config.UiMode
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.model.PlaybackControlCommand
import com.tagplay.media.VideoPipHelper
import com.tagplay.nfc.DebugTagSimulator
import com.tagplay.nfc.NfcAvailability
import com.tagplay.nfc.NfcScanEvent
import com.tagplay.nfc.NfcTagIntentStatus
import com.tagplay.nfc.ReaderModeController
import com.tagplay.nfc.TagRemovalMonitor
import com.tagplay.ui.advanced.AdvancedModeScreen
import com.tagplay.ui.advanced.AdvancedUiCallbacks
import com.tagplay.ui.advanced.StorageManagementActions
import com.tagplay.ui.advanced.TagAssignmentSeed
import com.tagplay.ui.simple.ScreenPinningHelper
import com.tagplay.ui.simple.SimpleKidsModeScreen
import com.tagplay.ui.theme.TagPlayTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Main activity coordinating:
 * - Foreground NFC ReaderMode strictly in onResume()/onPause().
 * - Media3 MediaController strictly in onStart()/onStop() on the main thread.
 * - Background NFC discovery intents & Android ACTION_SEND Share Target.
 * - Live switching between Simple/Kids Mode and Advanced 4-Tab Mode.
 */
class MainActivity : ComponentActivity() {
    private val container: TagPlayAppContainer
        get() = (application as TagPlayApplication).container

    private lateinit var controller: MainActivityController
    private lateinit var readerModeController: ReaderModeController
    private lateinit var tagRemovalMonitor: TagRemovalMonitor
    private lateinit var debugSimulator: DebugTagSimulator

    private val nfcAvailability = MutableStateFlow(NfcAvailability.UNSUPPORTED)
    private val tagIntentStatus = MutableStateFlow(NfcTagIntentStatus.NOT_APPLICABLE)

    private val openSafTreeLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            controller.handlePickedSafTree(uri)
        }

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            controller.storage.handleExportBackupUri(uri)
        }

    private var pendingImportMode = BackupImportMode.MERGE

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            controller.storage.handleImportBackupUri(uri, pendingImportMode)
        }

    private val createDiagnosticsLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            controller.handleExportDiagnosticsUri(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        controller =
            MainActivityController(
                container = container,
                contentResolver = contentResolver,
                scope = lifecycleScope,
                onSwitchToKidsMode = ::switchToKidsMode,
                onSwitchToAdvancedMode = ::switchToAdvancedMode,
            )
        tagRemovalMonitor = TagRemovalMonitor(lifecycleScope)
        readerModeController =
            ReaderModeController(
                adapterGateway = container.nfcAdapterGateway,
                normalizer = container.nfcTagNormalizer,
                onEvent = controller::handleNfcEvent,
                onRawTagDiscovered = ::watchTagRemoval,
            )
        debugSimulator = DebugTagSimulator(container.nfcTagNormalizer, controller::handleNfcEvent)

        controller.processIncomingIntent(intent)
        setContent { TagPlayRootContent() }
    }

    @Composable
    private fun TagPlayRootContent() {
        val config by container.configRepository.config.collectAsState()
        val playbackState by container.playbackCoordinator.uiState.collectAsState()
        val mappings by container.repository.observeMappings().collectAsState(initial = emptyList())
        val history by container.repository
            .observeRecentHistory(config.settings.storage.historyMaxEntries)
            .collectAsState(initial = emptyList())
        val safRoots by container.repository.observeSafRoots().collectAsState(initial = emptyList())
        val currentError by controller.bannerError.collectAsState()
        val inspected by controller.lastInspectedTag.collectAsState()
        val pendingAssignment by controller.pendingAssignment.collectAsState()
        val indexedMedia by controller.indexedMedia.collectAsState()
        val availability by nfcAvailability.collectAsState()
        val intentStatus by tagIntentStatus.collectAsState()
        val mediaPlayer by container.mediaControllerClient.player.collectAsState()
        val lastBackup by container.backupStatusStore.lastBackupAtIso.collectAsState()
        val backupReminder =
            BackupReminderEvaluator.evaluate(
                lastBackup,
                Instant.now().toString(),
                config.settings.storage.backupReminderDays,
            )

        TagPlayTheme(config = config) {
            if (config.settings.ui.mode == UiMode.SIMPLE) {
                SimpleKidsModeScreen(
                    config = config,
                    playbackState = playbackState,
                    quickMappings = mappings.filter { it.mapping.enabled },
                    onPlayPause = { container.playbackCoordinator.togglePlayPause() },
                    onPrevious = {
                        container.playbackCoordinator.applyPlaybackControl(PlaybackControlCommand.PREVIOUS, config)
                    },
                    onNext = {
                        container.playbackCoordinator.applyPlaybackControl(PlaybackControlCommand.NEXT, config)
                    },
                    onStop = { container.playbackCoordinator.stop() },
                    onQuickTileTap = controller::executeStoredMapping,
                    onUnlockToAdvanced = ::switchToAdvancedMode,
                    isNfcActive = availability == NfcAvailability.AVAILABLE,
                    onClearError = controller::dismissError,
                )
            } else {
                AdvancedModeScreen(
                    config = config,
                    nfcAvailability = availability,
                    tagIntentStatus = intentStatus,
                    playbackState = playbackState,
                    bannerError = currentError ?: playbackState.lastError,
                    lastInspectedTag = inspected,
                    mappings = mappings,
                    history = history,
                    safRoots = safRoots,
                    diagnosticEventCount = container.diagnosticLogBuffer.snapshot().size,
                    callbacks = buildAdvancedCallbacks(),
                    pendingAssignment = pendingAssignment,
                    player = mediaPlayer,
                    backupReminder = backupReminder,
                    safGrantCount = remember(safRoots) { container.safFolderIndexer.persistedGrantCount() },
                    indexedMedia = indexedMedia,
                    diagnosticEntries = container.diagnosticLogBuffer.snapshot(),
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.mediaControllerClient.onStart()
    }

    override fun onResume() {
        super.onResume()
        val cfg = container.configRepository.config.value
        nfcAvailability.value = readerModeController.availability()
        readerModeController.onResume(this, cfg.settings.nfc)
        tagIntentStatus.value =
            when (val status = container.nfcBackgroundLaunchManager.checkTagIntentAllowance()) {
                is Result.Ok -> {
                    status.value
                }

                is Result.Err -> {
                    if (status.error.code == TagPlayErrorCode.ERR_NFC_INTENT_BLOCKED_OS) {
                        NfcTagIntentStatus.BLOCKED_BY_OS
                    } else {
                        NfcTagIntentStatus.NOT_APPLICABLE
                    }
                }
            }
    }

    override fun onPause() {
        readerModeController.onPause(this)
        tagRemovalMonitor.stop()
        super.onPause()
    }

    override fun onStop() {
        lifecycleScope.launch { container.playbackCoordinator.flushResume() }
        container.mediaControllerClient.onStop()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        controller.processIncomingIntent(intent)
    }

    /**
     * API 30-36 tag-removal fallback: when `nfc.pauseOnTagRemoved` is on, asks the adapter to report
     * removal of [tag]; the callback is turned into a [NfcScanEvent.TagRemoved] (pauses playback).
     * On API 37 the native ReaderCallback.onTagLost is used instead (see ReaderModeController).
     */
    private fun watchTagRemoval(
        tag: android.nfc.Tag,
        tagKey: String,
    ) {
        val nfcCfg = container.configRepository.config.value.settings.nfc
        if (!nfcCfg.pauseOnTagRemoved) return
        val watching =
            tagRemovalMonitor.watchWithAdapterIgnore(
                adapter = android.nfc.NfcAdapter.getDefaultAdapter(this),
                tag = tag,
                tagKey = tagKey,
                debounceMs = nfcCfg.presenceCheckDelayMs,
                onRemoved = { key -> controller.handleNfcEvent(NfcScanEvent.TagRemoved(key)) },
            )
        if (!watching) {
            container.diagnosticLogBuffer.record(LogLevel.INFO, "NFC", "Tag removal watching unavailable for $tagKey")
        }
    }

    private fun buildAdvancedCallbacks(): AdvancedUiCallbacks =
        AdvancedUiCallbacks(
            onPlayPause = container.playbackCoordinator::togglePlayPause,
            onPrevious = { applyControl(PlaybackControlCommand.PREVIOUS) },
            onNext = { applyControl(PlaybackControlCommand.NEXT) },
            onStop = container.playbackCoordinator::stop,
            onSeekBackward = { seekByStep(-1) },
            onSeekForward = { seekByStep(1) },
            onStartDefaultSleepTimer = {
                val mediaCfg = container.configRepository.config.value.settings.media
                container.playbackCoordinator.startSleepTimer(
                    durationMinutes = mediaCfg.defaultSleepTimerMin,
                    finishCurrentTrack = mediaCfg.sleepTimerFinishTrack,
                )
            },
            onEnterVideoPip = {
                val state = container.playbackCoordinator.uiState.value
                VideoPipHelper.enterPipIfVideoPlaying(this, state.isVideo && state.isPlaying)
            },
            onSeekTo = container.playbackCoordinator::seekTo,
            onSetPlaybackSpeed = container.playbackCoordinator::setPlaybackSpeed,
            onSkipToTrack = container.playbackCoordinator::skipToTrack,
            onStartSleepTimer = { minutes, finish ->
                container.playbackCoordinator.startSleepTimer(minutes, finish)
            },
            onCancelSleepTimer = container.playbackCoordinator::cancelSleepTimer,
            onPlayMapping = controller::executeStoredMapping,
            onOpenNewMapping = { controller.openAssignment(TagAssignmentSeed()) },
            onEditMapping = { controller.openAssignment(TagAssignmentSeed.fromStoredMapping(it)) },
            onSaveMapping = controller::saveMapping,
            onDismissAssignment = { controller.openAssignment(null) },
            onFetchYouTubeTitle = ::fetchYouTubeTitle,
            onToggleMappingEnabled = ::toggleMappingEnabled,
            onAssignInspectedTag = ::assignInspectedTag,
            onDeleteMapping = { id -> lifecycleScope.launch { container.repository.deleteMapping(id) } },
            onRunRelink = {
                lifecycleScope.launch { container.repository.relinkAllUnresolvedMappings(Instant.now().toString()) }
            },
            onConfirmRelinkCandidate = ::confirmRelinkCandidate,
            onSimulatePreset = { debugSimulator.simulatePreset(it, container.configRepository.config.value) },
            onOpenNfcTagSettings = {
                startActivity(container.nfcBackgroundLaunchManager.createTagIntentPreferenceSettingsIntent())
            },
            onDismissError = controller::dismissError,
            onSwitchToKidsMode = ::switchToKidsMode,
            onUpdateSetting = controller::updateSettingOverride,
            onResetSetting = { path -> lifecycleScope.launch { container.configRepository.resetKey(path) } },
            onResetCategory = { cat -> lifecycleScope.launch { container.configRepository.resetCategory(cat) } },
            onResetAllSettings = { lifecycleScope.launch { container.configRepository.resetAll() } },
            onAddSafFolder = { openSafTreeLauncher.launch(null) },
            onExportBackup = { createBackupLauncher.launch("tagplay-backup-v1.json") },
            onImportBackup = ::launchBackupImport,
            storage =
                StorageManagementActions(
                    onReindexFolder = controller.storage::reindexFolder,
                    onRemoveFolder = controller.storage::removeFolder,
                ),
            onExportDiagnostics = { createDiagnosticsLauncher.launch("tagplay-diagnostics.log") },
            onClearDiagnostics = container.diagnosticLogBuffer::clear,
        )

    private fun seekByStep(direction: Int) {
        val sec = container.configRepository.config.value.settings.media.seekStepSeconds
        container.playbackCoordinator.seekRelative(direction * sec)
    }

    private suspend fun fetchYouTubeTitle(rawUrl: String): com.tagplay.external.OEmbedMetadata? {
        val parsed =
            com.tagplay.domain.youtube
                .YouTubeUrlNormalizer()
                .normalize(rawUrl)
                .getOrNull() ?: return null
        return container.oEmbedClient.fetchMetadata(parsed)
    }

    private fun confirmRelinkCandidate(
        mappingId: String,
        candidate: com.tagplay.domain.relink.RelinkCandidate,
    ) {
        lifecycleScope.launch {
            container.repository.confirmRelinkCandidate(mappingId, candidate, Instant.now().toString())
        }
    }

    private fun launchBackupImport(mode: BackupImportMode) {
        pendingImportMode = mode
        openBackupLauncher.launch(arrayOf("application/json", "*/*"))
    }

    private fun toggleMappingEnabled(stored: com.tagplay.data.db.StoredTagMapping) {
        lifecycleScope.launch {
            container.repository.upsertMapping(
                stored.mapping.copy(
                    enabled = !stored.mapping.enabled,
                    updatedAt = Instant.now().toString(),
                ),
                stored.relinkStatus,
            )
        }
    }

    private fun assignInspectedTag(tagKey: String) {
        lifecycleScope.launch {
            val existing = container.repository.getMappingByTagKey(tagKey).getOrNull()
            val seed =
                if (existing != null) {
                    TagAssignmentSeed.fromStoredMapping(existing)
                } else {
                    TagAssignmentSeed(tagKey = tagKey)
                }
            controller.openAssignment(seed)
        }
    }

    private fun applyControl(command: PlaybackControlCommand) {
        container.playbackCoordinator.applyPlaybackControl(command, container.configRepository.config.value)
    }

    private fun switchToKidsMode() {
        controller.updateSettingOverride("ui.mode", kotlinx.serialization.json.JsonPrimitive("simple"))
        if (container.configRepository.config.value.settings.kids.enableScreenPinningPrompt) {
            ScreenPinningHelper.startScreenPinning(this)
        }
    }

    private fun switchToAdvancedMode() {
        ScreenPinningHelper.stopScreenPinning(this)
        controller.updateSettingOverride("ui.mode", kotlinx.serialization.json.JsonPrimitive("advanced"))
    }
}
