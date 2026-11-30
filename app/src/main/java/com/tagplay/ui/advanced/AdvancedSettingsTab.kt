package com.tagplay.ui.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tagplay.R
import com.tagplay.data.db.SafRootEntity
import com.tagplay.domain.config.AppThemeMode
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.ParentalGateType
import com.tagplay.domain.config.SameTagPolicy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * Tab 4 (Einstellungen & Daten): Exposes all 6 configuration categories with live override
 * badges, single/category/full reset, SAF folder management, JSON v1 backup, and diagnostics export.
 */
@Composable
fun AdvancedSettingsTab(
    config: EffectiveAppConfig,
    safRoots: List<SafRootEntity>,
    diagnosticEventCount: Int,
    onUpdateSetting: (String, JsonElement) -> Unit,
    onResetCategory: (String) -> Unit,
    onResetAll: () -> Unit,
    onAddSafFolder: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExportDiagnostics: () -> Unit,
    onSwitchToKidsMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = config.settings
    val overrides = config.overriddenPaths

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
                Button(onClick = onSwitchToKidsMode) {
                    Text(text = stringResource(R.string.adv_switch_kids_mode))
                }
                if (overrides.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onResetAll,
                        modifier = Modifier.testTag(AdvancedModeTestTags.SETTINGS_RESET_ALL),
                    ) {
                        Text(text = stringResource(R.string.settings_reset_all))
                    }
                }
            }
        }

        // Category 1: UI & Design
        item {
            SettingsCategoryCard(
                title = stringResource(R.string.settings_cat_ui),
                hasOverrides = overrides.any { it.startsWith("ui.") },
                onResetCategory = { onResetCategory("ui") },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (theme in listOf(
                        AppThemeMode.SYSTEM to "System",
                        AppThemeMode.LIGHT to "Hell",
                        AppThemeMode.DARK to "Dunkel",
                        AppThemeMode.KIDS_VIBRANT to "Bunt",
                        AppThemeMode.HIGH_CONTRAST to "Kontrast",
                    )) {
                        FilterChip(
                            selected = settings.ui.theme == theme.first,
                            onClick = {
                                onUpdateSetting("ui.theme", JsonPrimitive(theme.first.name.lowercase()))
                            },
                            label = { Text(theme.second) },
                        )
                    }
                }
                SettingsToggleRow(
                    label = "Animationen",
                    checked = settings.ui.animationsEnabled,
                    isOverridden = "ui.animationsEnabled" in overrides,
                    onCheckedChange = { onUpdateSetting("ui.animationsEnabled", JsonPrimitive(it)) },
                )
            }
        }

        // Category 2: Kids Mode & Parental Gate
        item {
            SettingsCategoryCard(
                title = stringResource(R.string.settings_cat_kids),
                hasOverrides = overrides.any { it.startsWith("kids.") },
                onResetCategory = { onResetCategory("kids") },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (gate in listOf(
                        ParentalGateType.MATH_CHALLENGE to "Rechnen",
                        ParentalGateType.HOLD_3S to "3s Halten",
                        ParentalGateType.PIN to "PIN",
                        ParentalGateType.NONE to "Aus",
                    )) {
                        FilterChip(
                            selected = settings.kids.parentalGateType == gate.first,
                            onClick = {
                                onUpdateSetting("kids.parentalGateType", JsonPrimitive(gate.first.name.lowercase()))
                            },
                            label = { Text(gate.second) },
                        )
                    }
                }
                SettingsToggleRow(
                    label = "Externe Links im Kindermodus sperren",
                    checked = settings.kids.blockExternalLinks,
                    isOverridden = "kids.blockExternalLinks" in overrides,
                    onCheckedChange = { onUpdateSetting("kids.blockExternalLinks", JsonPrimitive(it)) },
                )
                SettingsToggleRow(
                    label = "Krabblermodus (Tasten sperren, NFC aktiv)",
                    checked = settings.kids.lockButtonsMode,
                    isOverridden = "kids.lockButtonsMode" in overrides,
                    onCheckedChange = { onUpdateSetting("kids.lockButtonsMode", JsonPrimitive(it)) },
                )
                Text(
                    text = "Lautstaerke-Obergrenze: ${settings.kids.maxVolumePercent} %",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        // Category 3: NFC
        item {
            SettingsCategoryCard(
                title = stringResource(R.string.settings_cat_nfc),
                hasOverrides = overrides.any { it.startsWith("nfc.") },
                onResetCategory = { onResetCategory("nfc") },
            ) {
                Text(
                    text = "Entprellzeit: ${settings.nfc.debounceMs} ms | Policy: ${settings.nfc.sameTagPolicy.name}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (policy in SameTagPolicy.entries) {
                        FilterChip(
                            selected = settings.nfc.sameTagPolicy == policy,
                            onClick = {
                                onUpdateSetting("nfc.sameTagPolicy", JsonPrimitive(policy.name.lowercase()))
                            },
                            label = { Text(policy.name.lowercase()) },
                        )
                    }
                }
                SettingsToggleRow(
                    label = "Hintergrund-Schnellstart (Alias)",
                    checked = settings.nfc.backgroundLaunchAliasEnabled,
                    isOverridden = "nfc.backgroundLaunchAliasEnabled" in overrides,
                    onCheckedChange = { onUpdateSetting("nfc.backgroundLaunchAliasEnabled", JsonPrimitive(it)) },
                )
                SettingsToggleRow(
                    label = "Pause bei Tag-Entfernung",
                    checked = settings.nfc.pauseOnTagRemoved,
                    isOverridden = "nfc.pauseOnTagRemoved" in overrides,
                    onCheckedChange = { onUpdateSetting("nfc.pauseOnTagRemoved", JsonPrimitive(it)) },
                )
            }
        }

        // Category 4: Media
        item {
            SettingsCategoryCard(
                title = stringResource(R.string.settings_cat_media),
                hasOverrides = overrides.any { it.startsWith("media.") },
                onResetCategory = { onResetCategory("media") },
            ) {
                SettingsToggleRow(
                    label = "Hoerspiel-Position merken (Resume)",
                    checked = settings.media.resumePlaybackDefault,
                    isOverridden = "media.resumePlaybackDefault" in overrides,
                    onCheckedChange = { onUpdateSetting("media.resumePlaybackDefault", JsonPrimitive(it)) },
                )
                SettingsToggleRow(
                    label = "Sleep-Timer beendet aktuelles Kapitel",
                    checked = settings.media.sleepTimerFinishTrack,
                    isOverridden = "media.sleepTimerFinishTrack" in overrides,
                    onCheckedChange = { onUpdateSetting("media.sleepTimerFinishTrack", JsonPrimitive(it)) },
                )
            }
        }

        // Category 5: SAF & JSON v1 Backup
        item {
            SettingsCategoryCard(
                title = stringResource(R.string.settings_cat_storage),
                hasOverrides = overrides.any { it.startsWith("storage.") },
                onResetCategory = { onResetCategory("storage") },
            ) {
                Text(
                    text = "Indexierte SAF-Ordner: ${safRoots.size} (${safRoots.sumOf { it.fileCount }} Dateien)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                for (root in safRoots) {
                    Text(
                        text = "• ${root.displayName} (${root.fileCount} Dateien)",
                        style = MaterialTheme.typography.bodySmall,
                    )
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
                    OutlinedButton(onClick = onImportBackup) {
                        Text(text = stringResource(R.string.settings_import_backup))
                    }
                }
            }
        }

        // Category 6: Diagnostics
        item {
            SettingsCategoryCard(
                title = stringResource(R.string.settings_cat_debug),
                hasOverrides = overrides.any { it.startsWith("debug.") },
                onResetCategory = { onResetCategory("debug") },
            ) {
                SettingsToggleRow(
                    label = "Tag-Inspektor anzeigen",
                    checked = settings.debug.showTagInspector,
                    isOverridden = "debug.showTagInspector" in overrides,
                    onCheckedChange = { onUpdateSetting("debug.showTagInspector", JsonPrimitive(it)) },
                )
                Text(
                    text = "Log-Level: ${settings.debug.logLevel.name} | Ereignisse im Puffer: $diagnosticEventCount",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (config.features.enableDiagnosticLogExport) {
                    OutlinedButton(onClick = onExportDiagnostics) {
                        Text(text = stringResource(R.string.settings_export_diag))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    title: String,
    hasOverrides: Boolean,
    onResetCategory: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                if (hasOverrides) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssistChip(
                            onClick = onResetCategory,
                            label = { Text(text = stringResource(R.string.settings_badge_overridden)) },
                            modifier = Modifier.testTag(AdvancedModeTestTags.SETTINGS_OVERRIDDEN_BADGE),
                        )
                        TextButton(onClick = onResetCategory) {
                            Text(text = "Reset")
                        }
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    isOverridden: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val displayLabel = if (isOverridden) "$label *" else label
        Text(
            text = displayLabel,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
