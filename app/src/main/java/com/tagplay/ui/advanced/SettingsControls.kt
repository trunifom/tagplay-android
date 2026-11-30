package com.tagplay.ui.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.tagplay.ui.simple.ParentalGateEngine
import kotlin.math.roundToInt

/**
 * Reusable Material 3 card framing a single configuration category in [AdvancedSettingsTab].
 * Displays an "Angepasst" override badge and category-level reset button whenever at least one
 * setting within the category diverges from the bundled project/environment defaults.
 */
@Composable
fun SettingsCategoryCard(
    title: String,
    subtitle: String,
    hasOverrides: Boolean,
    onResetCategory: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
            HorizontalDivider()
            content()
        }
    }
}

/**
 * Boolean toggle row supporting an override indicator (`*`), descriptive helper text, and
 * single-setting reset back to code/environment defaults.
 */
@Composable
fun SettingsToggleRow(
    dotPath: String,
    label: String,
    checked: Boolean,
    isOverridden: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    description: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isOverridden) "$label *" else label,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isOverridden) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag(AdvancedModeTestTags.settingResetButton(dotPath)),
                ) {
                    Text(text = "Standard wiederherstellen", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Discrete integer slider row backed by Material 3 1.5 [SliderState] with live value preview,
 * step snapping, override indicator (`*`), and single-key reset support.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSliderRow(
    dotPath: String,
    label: String,
    value: Int,
    valueLabel: String,
    range: IntRange,
    stepSize: Int,
    isOverridden: Boolean,
    onValueCommitted: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val stepCount = ((range.last - range.first) / stepSize - 1).coerceAtLeast(0)
    val sliderState =
        rememberSliderState(
            value.coerceIn(range.first, range.last).toFloat(),
            stepCount,
            range.first.toFloat()..range.last.toFloat(),
        )
    LaunchedEffect(value) {
        sliderState.value = value.coerceIn(range.first, range.last).toFloat()
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isOverridden) "$label *" else label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            if (isOverridden) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag(AdvancedModeTestTags.settingResetButton(dotPath)),
                ) {
                    Text(text = "Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Slider(
            state = sliderState,
            onValueChange = { raw ->
                val snapped = ((raw - range.first) / stepSize).roundToInt() * stepSize + range.first
                sliderState.value = snapped.coerceIn(range.first, range.last).toFloat()
            },
            onValueChangeFinished = {
                onValueCommitted(sliderState.value.roundToInt().coerceIn(range.first, range.last))
            },
        )
    }
}

/**
 * Wrapping Material 3 [FlowRow] of [FilterChip] options for enum or discrete integer settings,
 * preventing horizontal overflow on narrow smartphone screens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> SettingsChipGroup(
    dotPath: String,
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    optionKey: (T) -> String,
    isOverridden: Boolean,
    onSelected: (T) -> Unit,
    onReset: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isOverridden) "$label *" else label,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (isOverridden) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag(AdvancedModeTestTags.settingResetButton(dotPath)),
                ) {
                    Text(text = "Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for ((option, optionLabel) in options) {
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelected(option) },
                    label = { Text(optionLabel) },
                    modifier = Modifier.testTag(AdvancedModeTestTags.settingChip(dotPath, optionKey(option))),
                )
            }
        }
    }
}

/**
 * Interactive dialog allowing parents to set or update the 4-digit Parental Gate PIN.
 * Uses Material 3 1.5 [rememberTextFieldState] and hashes the PIN locally via salted SHA-256
 * ([ParentalGateEngine.hashPin]) so plaintext PINs are never persisted in DataStore or backups.
 */
@Composable
fun ParentalPinSetupDialog(
    onDismiss: () -> Unit,
    onSavePinHash: (String) -> Unit,
) {
    val pinState = rememberTextFieldState()
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        modifier = Modifier.testTag(AdvancedModeTestTags.SETTINGS_PIN_DIALOG),
        onDismissRequest = onDismiss,
        title = { Text(text = "Eltern-PIN festlegen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Gib eine 4-stellige Ziffern-PIN ein. Sie wird lokal per SHA-256 gehasht gespeichert.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    state = pinState,
                    label = { Text("Neue 4-stellige PIN") },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AdvancedModeTestTags.SETTINGS_PIN_INPUT),
                )
                validationError?.let { errorMsg ->
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val rawPin = pinState.text.toString().trim()
                    when (val hashed = ParentalGateEngine.hashPin(rawPin)) {
                        is com.tagplay.domain.error.Result.Ok -> {
                            // Store only the salted SHA-256 hash; never persist plaintext PINs.
                            onSavePinHash(hashed.value)
                        }

                        is com.tagplay.domain.error.Result.Err -> {
                            validationError = "Bitte genau 4 Ziffern (0–9) eingeben."
                        }
                    }
                },
                modifier = Modifier.testTag(AdvancedModeTestTags.SETTINGS_PIN_SAVE),
            ) {
                Text("PIN speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
