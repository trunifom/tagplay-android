package com.tagplay.ui.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tagplay.R
import com.tagplay.data.backup.BackupImportMode
import com.tagplay.data.db.SafRootEntity
import com.tagplay.domain.config.AppSettingsConfig
import com.tagplay.domain.config.AppThemeMode
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.LogLevel
import com.tagplay.domain.config.ParentalGateType
import com.tagplay.domain.config.SameTagPolicy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

private val GRID_COLUMN_OPTIONS = listOf(2 to "2 Spalten", 3 to "3 Spalten", 4 to "4 Spalten")
private val SEEK_STEP_OPTIONS = listOf(10 to "10 s", 15 to "15 s", 30 to "30 s")
private val HISTORY_LIMIT_OPTIONS = listOf(50 to "50", 200 to "200", 500 to "500", 1000 to "1000")

/**
 * Tab 4 (Einstellungen & Daten): Full live GUI mirror of the 3-tier Dual-Configuration System
 * (ADR-002). Exposes all 6 categories from `config/app.defaults.json` with live override badges,
 * single-setting / category / full resets, interactive 4-digit SHA-256 Parental PIN setup,
 * SAF folder management, JSON v1 backup export/import, and diagnostics log export.
 */
@Composable
fun AdvancedSettingsTab(
    config: EffectiveAppConfig,
    safRoots: List<SafRootEntity>,
    diagnosticEventCount: Int,
    onUpdateSetting: (String, JsonElement) -> Unit,
    onResetSetting: (String) -> Unit,
    onResetCategory: (String) -> Unit,
    onResetAll: () -> Unit,
    onAddSafFolder: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: (BackupImportMode) -> Unit,
    onExportDiagnostics: () -> Unit,
    onSwitchToKidsMode: () -> Unit,
    modifier: Modifier = Modifier,
    diagnosticEntries: List<com.tagplay.domain.diagnostics.DiagnosticLogEntry> = emptyList(),
    onClearDiagnostics: () -> Unit = {},
    storageActions: StorageManagementActions = StorageManagementActions(),
) {
    val settings = config.settings
    val overrides = config.overriddenPaths
    var showPinDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }

    if (showPinDialog) {
        ParentalPinSetupDialog(
            onDismiss = { showPinDialog = false },
            onSavePinHash = { hash ->
                onUpdateSetting("kids.pinHash", JsonPrimitive(hash))
                onUpdateSetting("kids.parentalGateType", JsonPrimitive("pin"))
                showPinDialog = false
            },
        )
    }

    if (showDiagnosticsDialog) {
        DiagnosticsLogDialog(
            entries = diagnosticEntries,
            canExport = config.features.enableDiagnosticLogExport,
            onClear = onClearDiagnostics,
            onExport = onExportDiagnostics,
            onDismiss = { showDiagnosticsDialog = false },
        )
    }

    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(AdvancedModeTestTags.SETTINGS_LIST),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsHeaderBar(
                overrideCount = overrides.size,
                onSwitchToKidsMode = onSwitchToKidsMode,
                onResetAll = onResetAll,
            )
        }
        item {
            UiSettingsSection(settings, overrides, onUpdateSetting, onResetSetting, onResetCategory)
        }
        item {
            KidsSettingsSection(
                settings = settings,
                overrides = overrides,
                onUpdateSetting = onUpdateSetting,
                onResetSetting = onResetSetting,
                onResetCategory = onResetCategory,
                onOpenPinSetup = { showPinDialog = true },
            )
        }
        item {
            NfcSettingsSection(settings, overrides, onUpdateSetting, onResetSetting, onResetCategory)
        }
        item {
            MediaSettingsSection(settings, overrides, onUpdateSetting, onResetSetting, onResetCategory)
        }
        item {
            StorageSettingsSection(
                settings = settings,
                overrides = overrides,
                safRoots = safRoots,
                onUpdateSetting = onUpdateSetting,
                onResetSetting = onResetSetting,
                onResetCategory = onResetCategory,
                onAddSafFolder = onAddSafFolder,
                onExportBackup = onExportBackup,
                onImportBackup = onImportBackup,
                storageActions = storageActions,
            )
        }
        item {
            DebugSettingsSection(
                config = config,
                overrides = overrides,
                diagnosticEventCount = diagnosticEventCount,
                onUpdateSetting = onUpdateSetting,
                onResetSetting = onResetSetting,
                onResetCategory = onResetCategory,
                onOpenDiagnosticsViewer = { showDiagnosticsDialog = true },
                onExportDiagnostics = onExportDiagnostics,
            )
        }
    }
}

@Composable
private fun SettingsHeaderBar(
    overrideCount: Int,
    onSwitchToKidsMode: () -> Unit,
    onResetAll: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(onClick = onSwitchToKidsMode) {
            Text(text = stringResource(R.string.adv_switch_kids_mode))
        }
        if (overrideCount > 0) {
            OutlinedButton(
                onClick = onResetAll,
                modifier = Modifier.testTag(AdvancedModeTestTags.SETTINGS_RESET_ALL),
            ) {
                Text(text = "${stringResource(R.string.settings_reset_all)} ($overrideCount)")
            }
        }
    }
}

@Composable
private fun UiSettingsSection(
    settings: AppSettingsConfig,
    overrides: Set<String>,
    onUpdate: (String, JsonElement) -> Unit,
    onResetKey: (String) -> Unit,
    onResetCategory: (String) -> Unit,
) {
    SettingsCategoryCard(
        title = stringResource(R.string.settings_cat_ui),
        subtitle = "Theme, Animationen und Kindermodus-Layout",
        hasOverrides = overrides.any { it.startsWith("ui.") },
        onResetCategory = { onResetCategory("ui") },
    ) {
        SettingsChipGroup(
            dotPath = "ui.theme",
            label = "Farbschema",
            options =
                listOf(
                    AppThemeMode.SYSTEM to "System",
                    AppThemeMode.LIGHT to "Hell",
                    AppThemeMode.DARK to "Dunkel",
                    AppThemeMode.KIDS_VIBRANT to "Bunt",
                    AppThemeMode.HIGH_CONTRAST to "Kontrast",
                ),
            selected = settings.ui.theme,
            optionKey = { it.name.lowercase() },
            isOverridden = "ui.theme" in overrides,
            onSelected = { onUpdate("ui.theme", JsonPrimitive(it.name.lowercase())) },
            onReset = { onResetKey("ui.theme") },
        )
        SettingsToggleRow(
            dotPath = "ui.animationsEnabled",
            label = "Animationen aktivieren",
            checked = settings.ui.animationsEnabled,
            isOverridden = "ui.animationsEnabled" in overrides,
            onCheckedChange = { onUpdate("ui.animationsEnabled", JsonPrimitive(it)) },
            onReset = { onResetKey("ui.animationsEnabled") },
        )
        SettingsSliderRow(
            dotPath = "ui.simple.minTouchTargetDp",
            label = "Mindest-Tastengroesse (Kindermodus)",
            value = settings.ui.simple.minTouchTargetDp,
            valueLabel = "${settings.ui.simple.minTouchTargetDp} dp",
            range = 64..120,
            stepSize = 8,
            isOverridden = "ui.simple.minTouchTargetDp" in overrides,
            onValueCommitted = { onUpdate("ui.simple.minTouchTargetDp", JsonPrimitive(it)) },
            onReset = { onResetKey("ui.simple.minTouchTargetDp") },
        )
        SettingsChipGroup(
            dotPath = "ui.simple.gridColumns",
            label = "Kachel-Spalten im Kindermodus",
            options = GRID_COLUMN_OPTIONS,
            selected = settings.ui.simple.gridColumns,
            optionKey = { it.toString() },
            isOverridden = "ui.simple.gridColumns" in overrides,
            onSelected = { onUpdate("ui.simple.gridColumns", JsonPrimitive(it)) },
            onReset = { onResetKey("ui.simple.gridColumns") },
        )
        SettingsToggleRow(
            dotPath = "ui.simple.showTrackTitles",
            label = "Titeltext im Kindermodus zeigen",
            checked = settings.ui.simple.showTrackTitles,
            isOverridden = "ui.simple.showTrackTitles" in overrides,
            onCheckedChange = { onUpdate("ui.simple.showTrackTitles", JsonPrimitive(it)) },
            onReset = { onResetKey("ui.simple.showTrackTitles") },
        )
    }
}

@Composable
private fun KidsSettingsSection(
    settings: AppSettingsConfig,
    overrides: Set<String>,
    onUpdateSetting: (String, JsonElement) -> Unit,
    onResetSetting: (String) -> Unit,
    onResetCategory: (String) -> Unit,
    onOpenPinSetup: () -> Unit,
) {
    SettingsCategoryCard(
        title = stringResource(R.string.settings_cat_kids),
        subtitle = "Parental Gate, Lautstaerke-Obergrenze & Krabblermodus",
        hasOverrides = overrides.any { it.startsWith("kids.") },
        onResetCategory = { onResetCategory("kids") },
    ) {
        SettingsChipGroup(
            dotPath = "kids.parentalGateType",
            label = "Elternsperre (Parental Gate)",
            options =
                listOf(
                    ParentalGateType.MATH_CHALLENGE to "Rechnen",
                    ParentalGateType.HOLD_3S to "3s Halten",
                    ParentalGateType.PIN to "PIN",
                    ParentalGateType.NONE to "Aus",
                ),
            selected = settings.kids.parentalGateType,
            optionKey = { it.name.lowercase() },
            isOverridden = "kids.parentalGateType" in overrides,
            onSelected = { onUpdateSetting("kids.parentalGateType", JsonPrimitive(it.name.lowercase())) },
            onReset = { onResetSetting("kids.parentalGateType") },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onOpenPinSetup,
                modifier = Modifier.testTag(AdvancedModeTestTags.SETTINGS_SET_PIN_BUTTON),
            ) {
                Text(if (settings.kids.pinHash.isNullOrBlank()) "Eltern-PIN festlegen" else "Eltern-PIN aendern")
            }
            if (!settings.kids.pinHash.isNullOrBlank()) {
                OutlinedButton(onClick = { onUpdateSetting("kids.pinHash", JsonNull) }) {
                    Text("PIN entfernen")
                }
            }
        }
        SettingsSliderRow(
            dotPath = "kids.maxVolumePercent",
            label = "Lautstaerke-Obergrenze (Gehoerschutz)",
            value = settings.kids.maxVolumePercent,
            valueLabel = "${settings.kids.maxVolumePercent} %",
            range = 10..100,
            stepSize = 5,
            isOverridden = "kids.maxVolumePercent" in overrides,
            onValueCommitted = { onUpdateSetting("kids.maxVolumePercent", JsonPrimitive(it)) },
            onReset = { onResetSetting("kids.maxVolumePercent") },
        )
        SettingsToggleRow(
            dotPath = "kids.blockExternalLinks",
            label = "Externe Links im Kindermodus sperren",
            checked = settings.kids.blockExternalLinks,
            isOverridden = "kids.blockExternalLinks" in overrides,
            onCheckedChange = { onUpdateSetting("kids.blockExternalLinks", JsonPrimitive(it)) },
            onReset = { onResetSetting("kids.blockExternalLinks") },
        )
        SettingsToggleRow(
            dotPath = "kids.lockButtonsMode",
            label = "Krabblermodus (Tasten sperren, NFC aktiv)",
            checked = settings.kids.lockButtonsMode,
            isOverridden = "kids.lockButtonsMode" in overrides,
            onCheckedChange = { onUpdateSetting("kids.lockButtonsMode", JsonPrimitive(it)) },
            onReset = { onResetSetting("kids.lockButtonsMode") },
        )
        SettingsToggleRow(
            dotPath = "kids.allowQuickTilesWithoutTag",
            label = "Schnellstart-Kacheln ohne NFC-Tag erlauben",
            checked = settings.kids.allowQuickTilesWithoutTag,
            isOverridden = "kids.allowQuickTilesWithoutTag" in overrides,
            onCheckedChange = { onUpdateSetting("kids.allowQuickTilesWithoutTag", JsonPrimitive(it)) },
            onReset = { onResetSetting("kids.allowQuickTilesWithoutTag") },
        )
        SettingsToggleRow(
            dotPath = "kids.enableScreenPinningPrompt",
            label = "Android Bildschirm-Fixierung beim Wechsel anfragen",
            checked = settings.kids.enableScreenPinningPrompt,
            isOverridden = "kids.enableScreenPinningPrompt" in overrides,
            onCheckedChange = { onUpdateSetting("kids.enableScreenPinningPrompt", JsonPrimitive(it)) },
            onReset = { onResetSetting("kids.enableScreenPinningPrompt") },
        )
    }
}

@Composable
private fun NfcSettingsSection(
    settings: AppSettingsConfig,
    overrides: Set<String>,
    onUpdate: (String, JsonElement) -> Unit,
    onResetKey: (String) -> Unit,
    onResetCategory: (String) -> Unit,
) {
    SettingsCategoryCard(
        title = stringResource(R.string.settings_cat_nfc),
        subtitle = "Entprellung, Tag-Entfernung & Hintergrund-Schnellstart",
        hasOverrides = overrides.any { it.startsWith("nfc.") },
        onResetCategory = { onResetCategory("nfc") },
    ) {
        SettingsSliderRow(
            dotPath = "nfc.debounceMs",
            label = "Entprellzeit gegen Doppel-Scans",
            value = settings.nfc.debounceMs,
            valueLabel = "${settings.nfc.debounceMs} ms",
            range = 500..5000,
            stepSize = 250,
            isOverridden = "nfc.debounceMs" in overrides,
            onValueCommitted = { onUpdate("nfc.debounceMs", JsonPrimitive(it)) },
            onReset = { onResetKey("nfc.debounceMs") },
        )
        SettingsChipGroup(
            dotPath = "nfc.sameTagPolicy",
            label = "Verhalten bei erneutem Auflegen desselben Tags",
            options =
                listOf(
                    SameTagPolicy.IGNORE to "Ignorieren",
                    SameTagPolicy.TOGGLE_PAUSE to "Pause / Play",
                    SameTagPolicy.RESTART to "Neu starten",
                ),
            selected = settings.nfc.sameTagPolicy,
            optionKey = { it.name.lowercase() },
            isOverridden = "nfc.sameTagPolicy" in overrides,
            onSelected = { onUpdate("nfc.sameTagPolicy", JsonPrimitive(it.name.lowercase())) },
            onReset = { onResetKey("nfc.sameTagPolicy") },
        )
        SettingsSliderRow(
            dotPath = "nfc.presenceCheckDelayMs",
            label = "Presence-Check-Intervall (ReaderMode)",
            value = settings.nfc.presenceCheckDelayMs,
            valueLabel = "${settings.nfc.presenceCheckDelayMs} ms",
            range = 100..2000,
            stepSize = 100,
            isOverridden = "nfc.presenceCheckDelayMs" in overrides,
            onValueCommitted = { onUpdate("nfc.presenceCheckDelayMs", JsonPrimitive(it)) },
            onReset = { onResetKey("nfc.presenceCheckDelayMs") },
        )
        SettingsToggleRow(
            dotPath = "nfc.backgroundLaunchAliasEnabled",
            label = "Hintergrund-Schnellstart (activity-alias)",
            checked = settings.nfc.backgroundLaunchAliasEnabled,
            isOverridden = "nfc.backgroundLaunchAliasEnabled" in overrides,
            onCheckedChange = { onUpdate("nfc.backgroundLaunchAliasEnabled", JsonPrimitive(it)) },
            onReset = { onResetKey("nfc.backgroundLaunchAliasEnabled") },
        )
        SettingsToggleRow(
            dotPath = "nfc.pauseOnTagRemoved",
            label = "Pause bei Tag-Entfernung (Toniebox-Verhalten)",
            checked = settings.nfc.pauseOnTagRemoved,
            isOverridden = "nfc.pauseOnTagRemoved" in overrides,
            onCheckedChange = { onUpdate("nfc.pauseOnTagRemoved", JsonPrimitive(it)) },
            onReset = { onResetKey("nfc.pauseOnTagRemoved") },
        )
        SettingsToggleRow(
            dotPath = "nfc.suppressPlatformSound",
            label = "Android-NFC-Systemton unterdruecken",
            checked = settings.nfc.suppressPlatformSound,
            isOverridden = "nfc.suppressPlatformSound" in overrides,
            onCheckedChange = { onUpdate("nfc.suppressPlatformSound", JsonPrimitive(it)) },
            onReset = { onResetKey("nfc.suppressPlatformSound") },
        )
        SettingsToggleRow(
            dotPath = "nfc.vibrateOnScan",
            label = "Kurze Vibration bei Tag-Erkennung",
            checked = settings.nfc.vibrateOnScan,
            isOverridden = "nfc.vibrateOnScan" in overrides,
            onCheckedChange = { onUpdate("nfc.vibrateOnScan", JsonPrimitive(it)) },
            onReset = { onResetKey("nfc.vibrateOnScan") },
        )
        SettingsChipGroup(
            dotPath = "nfc.feedbackSoundProfile",
            label = "Feedback-Tonprofil",
            options = listOf("silent" to "Stumm", "gentle" to "Sanft", "click" to "Klick"),
            selected = settings.nfc.feedbackSoundProfile,
            optionKey = { it },
            isOverridden = "nfc.feedbackSoundProfile" in overrides,
            onSelected = { onUpdate("nfc.feedbackSoundProfile", JsonPrimitive(it)) },
            onReset = { onResetKey("nfc.feedbackSoundProfile") },
        )
    }
}

@Composable
private fun MediaSettingsSection(
    settings: AppSettingsConfig,
    overrides: Set<String>,
    onUpdate: (String, JsonElement) -> Unit,
    onResetKey: (String) -> Unit,
    onResetCategory: (String) -> Unit,
) {
    SettingsCategoryCard(
        title = stringResource(R.string.settings_cat_media),
        subtitle = "Hoerspiel-Fortsetzung, Sleep-Timer & YouTube-Start",
        hasOverrides = overrides.any { it.startsWith("media.") },
        onResetCategory = { onResetCategory("media") },
    ) {
        SettingsToggleRow(
            dotPath = "media.resumePlaybackDefault",
            label = "Hoerspiel-Position merken (Resume)",
            checked = settings.media.resumePlaybackDefault,
            isOverridden = "media.resumePlaybackDefault" in overrides,
            onCheckedChange = { onUpdate("media.resumePlaybackDefault", JsonPrimitive(it)) },
            onReset = { onResetKey("media.resumePlaybackDefault") },
        )
        SettingsChipGroup(
            dotPath = "media.seekStepSeconds",
            label = "Sprungweite vor/zurueck",
            options = SEEK_STEP_OPTIONS,
            selected = settings.media.seekStepSeconds,
            optionKey = { it.toString() },
            isOverridden = "media.seekStepSeconds" in overrides,
            onSelected = { onUpdate("media.seekStepSeconds", JsonPrimitive(it)) },
            onReset = { onResetKey("media.seekStepSeconds") },
        )
        SettingsSliderRow(
            dotPath = "media.defaultSleepTimerMin",
            label = "Standard-Sleep-Timer",
            value = settings.media.defaultSleepTimerMin,
            valueLabel = "${settings.media.defaultSleepTimerMin} Min.",
            range = 5..120,
            stepSize = 5,
            isOverridden = "media.defaultSleepTimerMin" in overrides,
            onValueCommitted = { onUpdate("media.defaultSleepTimerMin", JsonPrimitive(it)) },
            onReset = { onResetKey("media.defaultSleepTimerMin") },
        )
        SettingsToggleRow(
            dotPath = "media.sleepTimerFinishTrack",
            label = "Sleep-Timer beendet erst aktuelles Kapitel",
            checked = settings.media.sleepTimerFinishTrack,
            isOverridden = "media.sleepTimerFinishTrack" in overrides,
            onCheckedChange = { onUpdate("media.sleepTimerFinishTrack", JsonPrimitive(it)) },
            onReset = { onResetKey("media.sleepTimerFinishTrack") },
        )
        SettingsToggleRow(
            dotPath = "media.pauseOnHeadsetUnplug",
            label = "Bei Kopfhoerer-Trennung sofort pausieren",
            checked = settings.media.pauseOnHeadsetUnplug,
            isOverridden = "media.pauseOnHeadsetUnplug" in overrides,
            onCheckedChange = { onUpdate("media.pauseOnHeadsetUnplug", JsonPrimitive(it)) },
            onReset = { onResetKey("media.pauseOnHeadsetUnplug") },
        )
        SettingsChipGroup(
            dotPath = "media.youtubeOpenMode",
            label = "YouTube-Oeffnungsmodus",
            options = listOf("native_app" to "YouTube-App", "browser" to "Browser"),
            selected = settings.media.youtubeOpenMode,
            optionKey = { it },
            isOverridden = "media.youtubeOpenMode" in overrides,
            onSelected = { onUpdate("media.youtubeOpenMode", JsonPrimitive(it)) },
            onReset = { onResetKey("media.youtubeOpenMode") },
        )
        SettingsToggleRow(
            dotPath = "media.fetchOEmbedMetadata",
            label = "YouTube-Titel & Vorschaubild automatisch laden (oEmbed)",
            checked = settings.media.fetchOEmbedMetadata,
            isOverridden = "media.fetchOEmbedMetadata" in overrides,
            onCheckedChange = { onUpdate("media.fetchOEmbedMetadata", JsonPrimitive(it)) },
            onReset = { onResetKey("media.fetchOEmbedMetadata") },
        )
    }
}

@Composable
private fun StorageSettingsSection(
    settings: AppSettingsConfig,
    overrides: Set<String>,
    safRoots: List<SafRootEntity>,
    onUpdateSetting: (String, JsonElement) -> Unit,
    onResetSetting: (String) -> Unit,
    onResetCategory: (String) -> Unit,
    onAddSafFolder: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: (BackupImportMode) -> Unit,
    storageActions: StorageManagementActions,
) {
    var showImportMode by remember { mutableStateOf(false) }
    if (showImportMode) {
        BackupImportModeDialog(
            onChoose = {
                showImportMode = false
                onImportBackup(it)
            },
            onDismiss = { showImportMode = false },
        )
    }
    SettingsCategoryCard(
        title = stringResource(R.string.settings_cat_storage),
        subtitle = "Ordner-First-SAF, Cross-App-JSON-v1 & Verlaufslimit",
        hasOverrides = overrides.any { it.startsWith("storage.") },
        onResetCategory = { onResetCategory("storage") },
    ) {
        Text(
            text = "Indexierte SAF-Ordner: ${safRoots.size} (${safRoots.sumOf { it.fileCount }} Dateien)",
            style = MaterialTheme.typography.bodyMedium,
        )
        SafGrantMeter(storageActions.persistedGrantCount)
        for (root in safRoots) {
            SafRootRow(root, storageActions)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddSafFolder) {
                Text(text = stringResource(R.string.settings_add_saf_folder))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onExportBackup) {
                Text(text = stringResource(R.string.settings_export_backup))
            }
            OutlinedButton(onClick = { showImportMode = true }) {
                Text(text = stringResource(R.string.settings_import_backup))
            }
        }
        SettingsChipGroup(
            dotPath = "storage.historyMaxEntries",
            label = "Maximale Scan-Verlaufseintraege",
            options = HISTORY_LIMIT_OPTIONS,
            selected = settings.storage.historyMaxEntries,
            optionKey = { it.toString() },
            isOverridden = "storage.historyMaxEntries" in overrides,
            onSelected = { onUpdateSetting("storage.historyMaxEntries", JsonPrimitive(it)) },
            onReset = { onResetSetting("storage.historyMaxEntries") },
        )
        SettingsToggleRow(
            dotPath = "storage.recordUnknownTagsInHistory",
            label = "Unbekannte NFC-Tags im Verlauf speichern",
            checked = settings.storage.recordUnknownTagsInHistory,
            isOverridden = "storage.recordUnknownTagsInHistory" in overrides,
            onCheckedChange = { onUpdateSetting("storage.recordUnknownTagsInHistory", JsonPrimitive(it)) },
            onReset = { onResetSetting("storage.recordUnknownTagsInHistory") },
        )
        SettingsChipGroup(
            dotPath = "storage.autoRelinkStrategy",
            label = "Auto-Re-Link-Strategie bei Import",
            options =
                listOf(
                    "strict_then_size" to "Pfad + Groesse",
                    "strict_path_only" to "Nur Pfad",
                    "manual" to "Manuell",
                ),
            selected = settings.storage.autoRelinkStrategy,
            optionKey = { it },
            isOverridden = "storage.autoRelinkStrategy" in overrides,
            onSelected = { onUpdateSetting("storage.autoRelinkStrategy", JsonPrimitive(it)) },
            onReset = { onResetSetting("storage.autoRelinkStrategy") },
        )
    }
}

@Composable
private fun DebugSettingsSection(
    config: EffectiveAppConfig,
    overrides: Set<String>,
    diagnosticEventCount: Int,
    onUpdateSetting: (String, JsonElement) -> Unit,
    onResetSetting: (String) -> Unit,
    onResetCategory: (String) -> Unit,
    onOpenDiagnosticsViewer: () -> Unit,
    onExportDiagnostics: () -> Unit,
) {
    SettingsCategoryCard(
        title = stringResource(R.string.settings_cat_debug),
        subtitle = "Tag-Inspektor, Log-Tiefe & Diagnose-Export",
        hasOverrides = overrides.any { it.startsWith("debug.") },
        onResetCategory = { onResetCategory("debug") },
    ) {
        SettingsToggleRow(
            dotPath = "debug.showTagInspector",
            label = "Tag-Inspektor im Tab Inspektor anzeigen",
            checked = config.settings.debug.showTagInspector,
            isOverridden = "debug.showTagInspector" in overrides,
            onCheckedChange = { onUpdateSetting("debug.showTagInspector", JsonPrimitive(it)) },
            onReset = { onResetSetting("debug.showTagInspector") },
        )
        SettingsChipGroup(
            dotPath = "debug.logLevel",
            label = "Diagnose-Log-Level",
            options =
                listOf(
                    LogLevel.ERROR to "Error",
                    LogLevel.WARN to "Warn",
                    LogLevel.INFO to "Info",
                    LogLevel.DEBUG to "Debug",
                ),
            selected = config.settings.debug.logLevel,
            optionKey = { it.name.lowercase() },
            isOverridden = "debug.logLevel" in overrides,
            onSelected = { onUpdateSetting("debug.logLevel", JsonPrimitive(it.name.lowercase())) },
            onReset = { onResetSetting("debug.logLevel") },
        )
        Text(
            text = "Aktuelle Ereignisse im Ringpuffer: $diagnosticEventCount / 500",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onOpenDiagnosticsViewer,
                modifier = Modifier.testTag(AdvancedModeTestTags.DIAG_VIEW_BUTTON),
            ) {
                Text(text = "Log ansehen")
            }
            if (config.features.enableDiagnosticLogExport) {
                OutlinedButton(onClick = onExportDiagnostics) {
                    Text(text = stringResource(R.string.settings_export_diag))
                }
            }
        }
    }
}
