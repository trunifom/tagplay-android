package com.tagplay.ui.advanced

import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.RelinkCandidate
import com.tagplay.nfc.SimulatedTagPreset
import kotlinx.serialization.json.JsonElement

/**
 * Callback bundle passed from [com.tagplay.MainActivity] into [AdvancedModeScreen].
 */
data class AdvancedUiCallbacks(
    val onPlayPause: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onSeekBackward: () -> Unit = {},
    val onSeekForward: () -> Unit = {},
    val onStartDefaultSleepTimer: () -> Unit = {},
    val onEnterVideoPip: () -> Unit = {},
    val onSeekTo: (Long) -> Unit = {},
    val onSetPlaybackSpeed: (Float) -> Unit = {},
    val onSkipToTrack: (Int) -> Unit = {},
    val onStartSleepTimer: (Int, Boolean) -> Unit = { _, _ -> },
    val onCancelSleepTimer: () -> Unit = {},
    val onPlayMapping: (StoredTagMapping) -> Unit = {},
    val onOpenNewMapping: () -> Unit = {},
    val onEditMapping: (StoredTagMapping) -> Unit = {},
    val onSaveMapping: (TagMapping) -> Unit = {},
    val onDismissAssignment: () -> Unit = {},
    val onFetchYouTubeTitle: (suspend (String) -> com.tagplay.external.OEmbedMetadata?)? = null,
    val onToggleMappingEnabled: (StoredTagMapping) -> Unit = {},
    val onAssignInspectedTag: (String) -> Unit = {},
    val onDeleteMapping: (String) -> Unit = {},
    val onRunRelink: () -> Unit = {},
    val onConfirmRelinkCandidate: (String, RelinkCandidate) -> Unit = { _, _ -> },
    val onSimulatePreset: (SimulatedTagPreset) -> Unit = {},
    val onOpenNfcTagSettings: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onSwitchToKidsMode: () -> Unit = {},
    val onUpdateSetting: (String, JsonElement) -> Unit = { _, _ -> },
    val onResetSetting: (String) -> Unit = {},
    val onResetCategory: (String) -> Unit = {},
    val onResetAllSettings: () -> Unit = {},
    val onAddSafFolder: () -> Unit = {},
    val onExportBackup: () -> Unit = {},
    val onImportBackup: (com.tagplay.data.backup.BackupImportMode) -> Unit = {},
    val storage: StorageManagementActions = StorageManagementActions(),
    val onExportDiagnostics: () -> Unit = {},
    val onClearDiagnostics: () -> Unit = {},
)
