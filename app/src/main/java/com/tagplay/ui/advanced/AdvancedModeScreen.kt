package com.tagplay.ui.advanced

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tagplay.R
import com.tagplay.data.db.SafRootEntity
import com.tagplay.data.db.ScanHistoryEntity
import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.backup.BackupReminderStatus
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.nfc.NormalizedNfcTag
import com.tagplay.domain.relink.RelinkStatus
import com.tagplay.media.PlaybackUiState
import com.tagplay.nfc.DebugTagSimulator
import com.tagplay.nfc.NfcAvailability
import com.tagplay.nfc.NfcTagIntentStatus
import com.tagplay.ui.player.NowPlayingActions
import com.tagplay.ui.player.NowPlayingSheet

/**
 * Advanced / Pro Mode 4-Tab Material 3 interface:
 * 1. Start & Scan + Media3 MiniController + Debug Tag Simulator
 * 2. Library with instant TextFieldState search, filters, and Re-Link Assistant banner
 * 3. History, Tag Inspector (Raw/MSB/LSB, Tech-List, Random-UID) & Tonie/NFC Help
 * 4. Settings & Data (all 6 categories, SAF folders, JSON v1 backup, diagnostics export)
 */
@Composable
fun AdvancedModeScreen(
    config: EffectiveAppConfig,
    nfcAvailability: NfcAvailability,
    tagIntentStatus: NfcTagIntentStatus,
    playbackState: PlaybackUiState,
    bannerError: TagPlayError?,
    lastInspectedTag: NormalizedNfcTag?,
    mappings: List<StoredTagMapping>,
    history: List<ScanHistoryEntity>,
    safRoots: List<SafRootEntity>,
    diagnosticEventCount: Int,
    callbacks: AdvancedUiCallbacks,
    modifier: Modifier = Modifier,
    pendingAssignment: TagAssignmentSeed? = null,
    indexedMedia: List<com.tagplay.domain.relink.IndexedMediaItem> = emptyList(),
    diagnosticEntries: List<com.tagplay.domain.diagnostics.DiagnosticLogEntry> = emptyList(),
    player: androidx.media3.common.Player? = null,
    backupReminder: BackupReminderStatus = BackupReminderStatus.Disabled,
    safGrantCount: Int = 0,
) {
    var showPlayer by remember { mutableStateOf(false) }
    if (showPlayer) {
        NowPlayingSheet(
            state = playbackState,
            player = player,
            defaultFinishTrack = config.settings.media.sleepTimerFinishTrack,
            actions =
                NowPlayingActions(
                    onPlayPause = callbacks.onPlayPause,
                    onPrevious = callbacks.onPrevious,
                    onNext = callbacks.onNext,
                    onStop = callbacks.onStop,
                    onSeekTo = callbacks.onSeekTo,
                    onSetPlaybackSpeed = callbacks.onSetPlaybackSpeed,
                    onSkipToTrack = callbacks.onSkipToTrack,
                    onStartSleepTimer = callbacks.onStartSleepTimer,
                    onCancelSleepTimer = callbacks.onCancelSleepTimer,
                    onEnterPip = callbacks.onEnterVideoPip,
                    onDismiss = { showPlayer = false },
                ),
        )
    }
    var selectedTab by remember { mutableStateOf(AdvancedTab.START) }
    var relinkTarget by remember { mutableStateOf<StoredTagMapping?>(null) }

    if (pendingAssignment != null) {
        TagAssignmentDialog(
            seed = pendingAssignment,
            indexedMedia = indexedMedia,
            safRoots = safRoots,
            onDismiss = callbacks.onDismissAssignment,
            onSaveMapping = callbacks.onSaveMapping,
            onFetchYouTubeTitle =
                if (config.settings.media.fetchOEmbedMetadata) callbacks.onFetchYouTubeTitle else null,
            webhooksEnabled = config.features.enableWebhooks,
        )
    }

    relinkTarget?.let { target ->
        RelinkConfirmationDialog(
            stored = target,
            onSelectCandidate = { candidate ->
                callbacks.onConfirmRelinkCandidate(target.mapping.id, candidate)
                relinkTarget = null
            },
            onDismiss = { relinkTarget = null },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == AdvancedTab.START,
                    onClick = { selectedTab = AdvancedTab.START },
                    icon = { Text("●") },
                    label = { Text(stringResource(R.string.tab_start)) },
                    modifier = Modifier.testTag(AdvancedModeTestTags.TAB_START),
                )
                NavigationBarItem(
                    selected = selectedTab == AdvancedTab.LIBRARY,
                    onClick = { selectedTab = AdvancedTab.LIBRARY },
                    icon = { Text("♪") },
                    label = { Text(stringResource(R.string.tab_library)) },
                    modifier = Modifier.testTag(AdvancedModeTestTags.TAB_LIBRARY),
                )
                NavigationBarItem(
                    selected = selectedTab == AdvancedTab.INSPECTOR,
                    onClick = { selectedTab = AdvancedTab.INSPECTOR },
                    icon = { Text("ⓘ") },
                    label = { Text(stringResource(R.string.tab_inspector)) },
                    modifier = Modifier.testTag(AdvancedModeTestTags.TAB_INSPECTOR),
                )
                NavigationBarItem(
                    selected = selectedTab == AdvancedTab.SETTINGS,
                    onClick = { selectedTab = AdvancedTab.SETTINGS },
                    icon = { Text("⚙") },
                    label = { Text(stringResource(R.string.tab_settings)) },
                    modifier = Modifier.testTag(AdvancedModeTestTags.TAB_SETTINGS),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            if (bannerError != null) {
                ErrorBanner(error = bannerError, onDismiss = callbacks.onDismissError)
            }

            when (selectedTab) {
                AdvancedTab.START -> {
                    StartAndScanTab(
                        config = config,
                        nfcAvailability = nfcAvailability,
                        tagIntentStatus = tagIntentStatus,
                        playbackState = playbackState,
                        mappingCount = mappings.size,
                        safFolderCount = safRoots.size,
                        historyCount = history.size,
                        callbacks = callbacks,
                        onOpenPlayer = { showPlayer = true },
                        backupReminder = backupReminder,
                        modifier = Modifier.weight(1f),
                    )
                }

                AdvancedTab.LIBRARY -> {
                    LibraryTab(
                        mappings = mappings,
                        onPlayMapping = callbacks.onPlayMapping,
                        onOpenNewMapping = callbacks.onOpenNewMapping,
                        onEditMapping = callbacks.onEditMapping,
                        onToggleMappingEnabled = callbacks.onToggleMappingEnabled,
                        onReviewRelinkCandidates = { relinkTarget = it },
                        onDeleteMapping = callbacks.onDeleteMapping,
                        onRunRelink = callbacks.onRunRelink,
                        modifier = Modifier.weight(1f),
                    )
                }

                AdvancedTab.INSPECTOR -> {
                    InspectorAndHelpTab(
                        showInspector = config.settings.debug.showTagInspector,
                        lastInspectedTag = lastInspectedTag,
                        history = history,
                        onAssignInspectedTag = callbacks.onAssignInspectedTag,
                        modifier = Modifier.weight(1f),
                    )
                }

                AdvancedTab.SETTINGS -> {
                    AdvancedSettingsTab(
                        config = config,
                        safRoots = safRoots,
                        diagnosticEventCount = diagnosticEventCount,
                        onUpdateSetting = callbacks.onUpdateSetting,
                        onResetSetting = callbacks.onResetSetting,
                        onResetCategory = callbacks.onResetCategory,
                        onResetAll = callbacks.onResetAllSettings,
                        onAddSafFolder = callbacks.onAddSafFolder,
                        onExportBackup = callbacks.onExportBackup,
                        onImportBackup = callbacks.onImportBackup,
                        onExportDiagnostics = callbacks.onExportDiagnostics,
                        onSwitchToKidsMode = callbacks.onSwitchToKidsMode,
                        modifier = Modifier.weight(1f),
                        diagnosticEntries = diagnosticEntries,
                        onClearDiagnostics = callbacks.onClearDiagnostics,
                        storageActions = callbacks.storage.copy(persistedGrantCount = safGrantCount),
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    error: TagPlayError,
    onDismiss: () -> Unit,
) {
    // Map domain error code into a structured German title, explanation, and recovery hint.
    val presentation =
        com.tagplay.domain.error.TagPlayErrorUiMapper
            .present(error)
    val containerColor =
        when (presentation.severity) {
            com.tagplay.domain.error.ErrorSeverity.ERROR -> MaterialTheme.colorScheme.errorContainer
            com.tagplay.domain.error.ErrorSeverity.WARNING -> MaterialTheme.colorScheme.tertiaryContainer
            com.tagplay.domain.error.ErrorSeverity.INFO -> MaterialTheme.colorScheme.secondaryContainer
        }
    val contentColor =
        when (presentation.severity) {
            com.tagplay.domain.error.ErrorSeverity.ERROR -> MaterialTheme.colorScheme.onErrorContainer
            com.tagplay.domain.error.ErrorSeverity.WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
            com.tagplay.domain.error.ErrorSeverity.INFO -> MaterialTheme.colorScheme.onSecondaryContainer
        }

    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(AdvancedModeTestTags.ERROR_BANNER),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = presentation.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor,
                )
                Text(
                    text = presentation.userMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )
                Text(
                    text = presentation.recoveryHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                )
                Text(
                    text =
                        buildString {
                            append(presentation.codeName)
                            if (!error.technicalDetail.isNullOrBlank()) {
                                append(" • ")
                                append(error.technicalDetail)
                            }
                        },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_dismiss))
            }
        }
    }
}

@Composable
private fun StartAndScanTab(
    config: EffectiveAppConfig,
    nfcAvailability: NfcAvailability,
    tagIntentStatus: NfcTagIntentStatus,
    playbackState: PlaybackUiState,
    mappingCount: Int,
    safFolderCount: Int,
    historyCount: Int,
    callbacks: AdvancedUiCallbacks,
    onOpenPlayer: () -> Unit,
    backupReminder: BackupReminderStatus,
    modifier: Modifier = Modifier,
) {
    var reminderHidden by remember { mutableStateOf(false) }
    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                Button(
                    onClick = callbacks.onSwitchToKidsMode,
                    modifier = Modifier.testTag(AdvancedModeTestTags.SWITCH_TO_KIDS_BUTTON),
                ) {
                    Text(text = stringResource(R.string.adv_switch_kids_mode))
                }
            }
        }

        item {
            QuickStatsRow(
                mappingCount = mappingCount,
                safFolderCount = safFolderCount,
                historyCount = historyCount,
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val statusText =
                        when (nfcAvailability) {
                            NfcAvailability.AVAILABLE -> stringResource(R.string.adv_nfc_ready)
                            NfcAvailability.DISABLED -> stringResource(R.string.adv_nfc_disabled)
                            NfcAvailability.UNSUPPORTED -> stringResource(R.string.adv_nfc_unsupported)
                        }
                    Text(text = statusText, style = MaterialTheme.typography.titleMedium)
                    if (tagIntentStatus == NfcTagIntentStatus.BLOCKED_BY_OS) {
                        Text(
                            text = stringResource(R.string.adv_nfc_blocked_os),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedButton(onClick = callbacks.onOpenNfcTagSettings) {
                            Text(text = stringResource(R.string.adv_open_nfc_settings))
                        }
                    }
                }
            }
        }

        if (!reminderHidden) {
            item {
                BackupReminderBanner(
                    status = backupReminder,
                    onBackupNow = callbacks.onExportBackup,
                    onLater = { reminderHidden = true },
                )
            }
        }

        item {
            MediaMiniControllerCard(
                playbackState = playbackState,
                seekStepSeconds = config.settings.media.seekStepSeconds,
                onPlayPause = callbacks.onPlayPause,
                onPrevious = callbacks.onPrevious,
                onNext = callbacks.onNext,
                onStop = callbacks.onStop,
                onSeekBackward = callbacks.onSeekBackward,
                onSeekForward = callbacks.onSeekForward,
                onStartSleepTimer = callbacks.onStartDefaultSleepTimer,
                onEnterVideoPip = callbacks.onEnterVideoPip,
                onOpenPlayer = onOpenPlayer,
            )
        }

        if (config.features.enableTagSimulator) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.adv_simulator_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        for (preset in DebugTagSimulator.DEFAULT_PRESETS) {
                            OutlinedButton(
                                onClick = { callbacks.onSimulatePreset(preset) },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .testTag(AdvancedModeTestTags.simulatorPreset(preset.id)),
                            ) {
                                Text(text = "${preset.displayName} (${preset.rawHex})")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaMiniControllerCard(
    playbackState: PlaybackUiState,
    seekStepSeconds: Int,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onStartSleepTimer: () -> Unit,
    onEnterVideoPip: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(AdvancedModeTestTags.MINI_CONTROLLER),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text =
                    playbackState.title.ifBlank {
                        stringResource(R.string.adv_now_playing_idle)
                    },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (playbackState.durationMs > 0L || playbackState.isPlaying) {
                PlaybackProgressSection(
                    positionMs = playbackState.positionMs,
                    durationMs = playbackState.durationMs,
                    currentTrackIndex = playbackState.currentTrackIndex,
                    trackCount = playbackState.trackCount,
                    seekStepSeconds = seekStepSeconds,
                    onSeekBackward = onSeekBackward,
                    onSeekForward = onSeekForward,
                )
            }
            if (playbackState.sleepTimer.active) {
                Text(
                    text = "Sleep-Timer: ${playbackState.sleepTimer.remainingSeconds} s",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPrevious) { Text("⏮") }
                Button(onClick = onPlayPause) {
                    Text(if (playbackState.isPlaying) "⏸" else "▶")
                }
                OutlinedButton(onClick = onNext) { Text("⏭") }
                OutlinedButton(onClick = onStop) { Text("⏹") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onStartSleepTimer) {
                    Text(stringResource(R.string.adv_sleep_timer_btn))
                }
                TextButton(
                    onClick = onOpenPlayer,
                    modifier = Modifier.testTag(AdvancedModeTestTags.OPEN_PLAYER),
                ) {
                    Text(stringResource(R.string.np_open_player))
                }
                if (playbackState.isVideo && playbackState.isPlaying) {
                    TextButton(onClick = onEnterVideoPip) {
                        Text(stringResource(R.string.adv_pip_btn))
                    }
                }
            }
        }
    }
}

private enum class LibraryFilter {
    ALL,
    LOCAL,
    YOUTUBE,
    RELINK,
}

private enum class LibrarySortOrder(
    val key: String,
    val label: String,
) {
    NAME("name", "A–Z"),
    MOST_PLAYED("plays", "Meistgespielt"),
    RECENT("recent", "Zuletzt"),
}

@Composable
private fun LibraryTab(
    mappings: List<StoredTagMapping>,
    onPlayMapping: (StoredTagMapping) -> Unit,
    onOpenNewMapping: () -> Unit,
    onEditMapping: (StoredTagMapping) -> Unit,
    onToggleMappingEnabled: (StoredTagMapping) -> Unit,
    onReviewRelinkCandidates: (StoredTagMapping) -> Unit,
    onDeleteMapping: (String) -> Unit,
    onRunRelink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searchState = rememberTextFieldState()
    var filter by remember { mutableStateOf(LibraryFilter.ALL) }
    var sortOrder by remember { mutableStateOf(LibrarySortOrder.NAME) }
    val query =
        searchState.text
            .toString()
            .trim()
            .lowercase()

    val unresolvedCount = mappings.count { it.relinkStatus != RelinkStatus.LINKED }
    val filtered = filterAndSortMappings(mappings, query, filter, sortOrder)

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                state = searchState,
                label = { Text(stringResource(R.string.lib_search_label)) },
                modifier =
                    Modifier
                        .weight(1f)
                        .testTag(AdvancedModeTestTags.LIBRARY_SEARCH_INPUT),
            )
            Button(
                onClick = onOpenNewMapping,
                modifier = Modifier.testTag(AdvancedModeTestTags.ADD_MAPPING_BUTTON),
            ) {
                Text("+ Neu")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filter == LibraryFilter.ALL,
                onClick = { filter = LibraryFilter.ALL },
                label = { Text(stringResource(R.string.lib_filter_all)) },
            )
            FilterChip(
                selected = filter == LibraryFilter.LOCAL,
                onClick = { filter = LibraryFilter.LOCAL },
                label = { Text(stringResource(R.string.lib_filter_local)) },
            )
            FilterChip(
                selected = filter == LibraryFilter.YOUTUBE,
                onClick = { filter = LibraryFilter.YOUTUBE },
                label = { Text(stringResource(R.string.lib_filter_youtube)) },
            )
            FilterChip(
                selected = filter == LibraryFilter.RELINK,
                onClick = { filter = LibraryFilter.RELINK },
                label = { Text(stringResource(R.string.lib_filter_relink)) },
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in LibrarySortOrder.entries) {
                FilterChip(
                    selected = sortOrder == option,
                    onClick = { sortOrder = option },
                    label = { Text(option.label) },
                    modifier = Modifier.testTag(AdvancedModeTestTags.librarySortChip(option.key)),
                )
            }
        }

        if (unresolvedCount > 0) {
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(AdvancedModeTestTags.RELINK_BANNER),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.lib_relink_banner, unresolvedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = onRunRelink) {
                        Text(text = stringResource(R.string.lib_relink_action))
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Text(text = stringResource(R.string.lib_empty), style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).testTag(AdvancedModeTestTags.LIBRARY_LIST),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.mapping.id }) { item ->
                    LibraryMappingCard(
                        item = item,
                        onPlay = { onPlayMapping(item) },
                        onEdit = { onEditMapping(item) },
                        onToggleEnabled = { onToggleMappingEnabled(item) },
                        onReviewCandidates = { onReviewRelinkCandidates(item) },
                        onDelete = { onDeleteMapping(item.mapping.id) },
                    )
                }
            }
        }
    }
}

private fun filterAndSortMappings(
    mappings: List<StoredTagMapping>,
    query: String,
    filter: LibraryFilter,
    sortOrder: LibrarySortOrder,
): List<StoredTagMapping> {
    val filtered =
        mappings.filter { item ->
            val matchesQuery =
                query.isEmpty() ||
                    item.mapping.label
                        .lowercase()
                        .contains(query) ||
                    item.mapping.tagKey
                        .lowercase()
                        .contains(query)
            val matchesFilter =
                when (filter) {
                    LibraryFilter.ALL -> {
                        true
                    }

                    LibraryFilter.LOCAL -> {
                        item.mapping.action.type in
                            setOf(
                                TagActionType.LOCAL_AUDIO,
                                TagActionType.LOCAL_VIDEO,
                                TagActionType.LOCAL_FOLDER_PLAYLIST,
                            )
                    }

                    LibraryFilter.YOUTUBE -> {
                        item.mapping.action.type in
                            setOf(
                                TagActionType.YOUTUBE_VIDEO,
                                TagActionType.YOUTUBE_MUSIC_TRACK,
                                TagActionType.YOUTUBE_PLAYLIST,
                            )
                    }

                    LibraryFilter.RELINK -> {
                        item.relinkStatus != RelinkStatus.LINKED
                    }
                }
            matchesQuery && matchesFilter
        }
    return when (sortOrder) {
        LibrarySortOrder.NAME -> filtered.sortedBy { it.mapping.label.lowercase() }
        LibrarySortOrder.MOST_PLAYED -> filtered.sortedByDescending { it.playCount }
        LibrarySortOrder.RECENT -> filtered.sortedByDescending { it.lastPlayedAt ?: it.mapping.updatedAt }
    }
}

@Composable
private fun LibraryMappingCard(
    item: StoredTagMapping,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onToggleEnabled: () -> Unit,
    onReviewCandidates: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(AdvancedModeTestTags.mappingRow(item.mapping.id)),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    AccentColorBadge(hexColor = item.mapping.accentColorHex)
                    Text(text = actionVisualSymbol(item.mapping.action.type))
                    Text(text = item.mapping.label, style = MaterialTheme.typography.titleMedium)
                }
                FilterChip(
                    selected = item.mapping.enabled,
                    onClick = onToggleEnabled,
                    label = { Text(if (item.mapping.enabled) "Aktiv" else "Pausiert") },
                    modifier = Modifier.testTag(AdvancedModeTestTags.toggleMappingSwitch(item.mapping.id)),
                )
            }
            Text(
                text =
                    buildString {
                        append("${item.mapping.action.type.name} • ${item.mapping.tagKey}")
                        if (item.playCount > 0) append(" • ${item.playCount}x")
                    },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            if (item.relinkStatus != RelinkStatus.LINKED) {
                Text(
                    text = "Re-Link: ${item.relinkStatus.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPlay) {
                    Text(text = stringResource(R.string.action_play))
                }
                if (item.relinkStatus == RelinkStatus.NEEDS_CONFIRMATION && item.relinkCandidates.isNotEmpty()) {
                    TextButton(
                        onClick = onReviewCandidates,
                        modifier = Modifier.testTag(AdvancedModeTestTags.relinkCandidatesButton(item.mapping.id)),
                    ) {
                        Text("Kandidaten (${item.relinkCandidates.size})")
                    }
                }
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag(AdvancedModeTestTags.editMappingButton(item.mapping.id)),
                ) {
                    Text("Bearbeiten")
                }
                TextButton(onClick = onDelete) {
                    Text(text = stringResource(R.string.action_delete))
                }
            }
        }
    }
}

@Composable
private fun InspectorAndHelpTab(
    showInspector: Boolean,
    lastInspectedTag: NormalizedNfcTag?,
    history: List<ScanHistoryEntity>,
    onAssignInspectedTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(AdvancedModeTestTags.INSPECTOR_LIST),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showInspector) {
            item {
                Card(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AdvancedModeTestTags.TAG_INSPECTOR_CARD),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.inspector_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (lastInspectedTag == null) {
                            Text(text = stringResource(R.string.inspector_empty))
                        } else {
                            Text("tagKey: ${lastInspectedTag.tagKey}", fontFamily = FontFamily.Monospace)
                            Text("Raw: ${lastInspectedTag.rawHex}", fontFamily = FontFamily.Monospace)
                            Text("MSB: ${lastInspectedTag.msbHex}", fontFamily = FontFamily.Monospace)
                            Text("LSB: ${lastInspectedTag.lsbHex}", fontFamily = FontFamily.Monospace)
                            Text("Bytes: ${lastInspectedTag.byteLength} | Hint: ${lastInspectedTag.techHint.name}")
                            Text("Random-UID (08): ${lastInspectedTag.isRandomUid}")
                            Text("Tech-List: ${lastInspectedTag.techList.joinToString(", ")}")
                            if (!lastInspectedTag.isRandomUid) {
                                Button(
                                    onClick = { onAssignInspectedTag(lastInspectedTag.tagKey) },
                                    modifier = Modifier.testTag(AdvancedModeTestTags.INSPECTOR_ASSIGN_BUTTON),
                                ) {
                                    Text("Diesen Tag zuordnen")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(AdvancedModeTestTags.TONIE_HELP_CARD),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.inspector_help_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.inspector_help_body),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        item {
            Text(text = stringResource(R.string.history_title), style = MaterialTheme.typography.titleMedium)
        }

        if (history.isEmpty()) {
            item {
                Text(text = stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            items(history, key = { it.id }) { entry ->
                Card(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { onAssignInspectedTag(entry.tagKey) }
                            .testTag(AdvancedModeTestTags.historyEntry(entry.id)),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = entry.labelSnapshot ?: entry.tagKey,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "${entry.outcome} • ${entry.tagKey} • ${entry.scannedAt}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                        entry.errorCode?.let { code ->
                            Text(
                                text = code,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}
