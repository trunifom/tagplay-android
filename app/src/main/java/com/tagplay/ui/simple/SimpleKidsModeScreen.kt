package com.tagplay.ui.simple

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tagplay.R
import com.tagplay.data.db.StoredTagMapping
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.ParentalGateType
import com.tagplay.domain.error.Result
import com.tagplay.media.PlaybackUiState
import com.tagplay.ui.advanced.actionVisualSymbol
import com.tagplay.ui.advanced.parseSafeColor
import com.tagplay.ui.theme.LocalTagPlayTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_SIMPLE_GRID_COLUMNS = 4
private const val LIGHT_TILE_LUMINANCE = 0.6f
private const val ACTIVE_TILE_BORDER_DP = 4

/**
 * Simple / Kids Mode screen:
 * - Touch targets strictly >= 64-80 dp (driven by ui.themes.json / app.defaults.json) with >= 12-16 dp gap.
 * - Single-tap only (no double-tap, no drag-and-drop).
 * - Cover/Icon-first without mandatory reading; zero technical UIDs, menus, or delete buttons.
 * - Krabblermodus (kids.lockButtonsMode) locks on-screen buttons while keeping NFC active.
 */
@Composable
fun SimpleKidsModeScreen(
    config: EffectiveAppConfig,
    playbackState: PlaybackUiState,
    quickMappings: List<StoredTagMapping>,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    onQuickTileTap: (StoredTagMapping) -> Unit,
    onUnlockToAdvanced: () -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier,
    isNfcActive: Boolean = false,
    mathChallengeFactory: () -> MathChallenge = { ParentalGateEngine.generateMathChallenge() },
) {
    val tokens = LocalTagPlayTokens.current
    val haptic = LocalHapticFeedback.current
    val kidsConfig = config.settings.kids
    val simpleConfig = config.settings.ui.simple
    val buttonsEnabled = !kidsConfig.lockButtonsMode

    var showParentalDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = tokens.buttonGapDp, vertical = tokens.buttonGapDp),
            verticalArrangement = Arrangement.spacedBy(tokens.buttonGapDp),
        ) {
            KidsHeaderBar(
                lockButtonsMode = kidsConfig.lockButtonsMode,
                isNfcActive = isNfcActive,
                touchTargetDp = tokens.minTouchTargetDp,
                cornerRadiusDp = tokens.cornerRadiusDp,
                onRequestUnlock = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (!ParentalGateEngine.requiresChallenge(kidsConfig.parentalGateType)) {
                        onUnlockToAdvanced()
                    } else {
                        showParentalDialog = true
                    }
                },
            )

            if (playbackState.lastError != null) {
                KidsFriendlyErrorCard(
                    cornerRadiusDp = tokens.cornerRadiusDp,
                    touchTargetDp = tokens.minTouchTargetDp,
                    onDismiss = onClearError,
                )
            }

            if (playbackState.sleepTimer.active) {
                Text(
                    text = "🌙",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.testTag(SimpleModeTestTags.SLEEP_MOON),
                )
            }

            KidsNowPlayingCard(
                playbackState = playbackState,
                showTrackTitles = simpleConfig.showTrackTitles,
                buttonsEnabled = buttonsEnabled,
                touchTargetDp = tokens.minTouchTargetDp,
                gapDp = tokens.buttonGapDp,
                cornerRadiusDp = tokens.cornerRadiusDp,
                onPlayPause = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPlayPause()
                },
                onPrevious = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPrevious()
                },
                onNext = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onNext()
                },
                onStop = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStop()
                },
            )

            if (kidsConfig.allowQuickTilesWithoutTag && quickMappings.isNotEmpty()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(simpleConfig.gridColumns.coerceIn(1, MAX_SIMPLE_GRID_COLUMNS)),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(tokens.buttonGapDp),
                    verticalArrangement = Arrangement.spacedBy(tokens.buttonGapDp),
                ) {
                    itemsIndexed(quickMappings, key = { _, item -> item.mapping.id }) { index, item ->
                        val tileColor =
                            parseSafeColor(item.mapping.accentColorHex)
                                ?: tokens.tilePalette[index % tokens.tilePalette.size]
                        KidsQuickTileButton(
                            item = item,
                            tileColor = tileColor,
                            isActive = playbackState.activeMappingId == item.mapping.id,
                            showTitle = simpleConfig.showTrackTitles,
                            enabled = buttonsEnabled,
                            touchTargetDp = tokens.minTouchTargetDp,
                            cornerRadiusDp = tokens.cornerRadiusDp,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onQuickTileTap(item)
                            },
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }

    if (showParentalDialog) {
        ParentalGateDialog(
            gateType = kidsConfig.parentalGateType,
            storedPinHash = kidsConfig.pinHash,
            mathChallengeFactory = mathChallengeFactory,
            onUnlocked = {
                showParentalDialog = false
                onUnlockToAdvanced()
            },
            onDismiss = { showParentalDialog = false },
        )
    }
}

@Composable
private fun KidsHeaderBar(
    lockButtonsMode: Boolean,
    isNfcActive: Boolean,
    touchTargetDp: Dp,
    cornerRadiusDp: Dp,
    onRequestUnlock: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadiusDp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            val statusText =
                if (lockButtonsMode) {
                    stringResource(R.string.kids_toddler_lock_active)
                } else {
                    stringResource(R.string.kids_nfc_ready_prompt)
                }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (isNfcActive) {
                    NfcPulseBadge()
                }
                Text(
                    text = statusText,
                    modifier =
                        if (lockButtonsMode) {
                            Modifier.testTag(SimpleModeTestTags.LOCKED_BANNER)
                        } else {
                            Modifier
                        },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        OutlinedButton(
            onClick = onRequestUnlock,
            shape = RoundedCornerShape(cornerRadiusDp),
            modifier =
                Modifier
                    .defaultMinSize(minWidth = touchTargetDp, minHeight = touchTargetDp)
                    .testTag(SimpleModeTestTags.UNLOCK_BUTTON),
        ) {
            Text(text = stringResource(R.string.kids_parents_unlock), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun NfcPulseBadge() {
    val transition = rememberInfiniteTransition(label = "kids_nfc_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = NFC_PULSE_MIN_ALPHA,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(NFC_PULSE_DURATION_MS), RepeatMode.Reverse),
        label = "kids_nfc_alpha",
    )
    Text(
        text = "📡",
        style = MaterialTheme.typography.titleMedium,
        modifier =
            Modifier
                .alpha(pulseAlpha)
                .testTag(SimpleModeTestTags.NFC_PULSE_BADGE),
    )
}

private const val NFC_PULSE_MIN_ALPHA = 0.4f
private const val NFC_PULSE_DURATION_MS = 1_100

@Composable
private fun KidsNowPlayingCard(
    playbackState: PlaybackUiState,
    showTrackTitles: Boolean,
    buttonsEnabled: Boolean,
    touchTargetDp: Dp,
    gapDp: Dp,
    cornerRadiusDp: Dp,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadiusDp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(gapDp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gapDp),
        ) {
            val visualSymbol = if (playbackState.isPlaying) "♪" else "◎"
            Text(
                text = visualSymbol,
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.primary,
            )

            if (showTrackTitles && playbackState.title.isNotBlank()) {
                Text(
                    text = playbackState.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gapDp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val prevDesc = stringResource(R.string.cd_previous_track)
                FilledTonalButton(
                    onClick = onPrevious,
                    enabled = buttonsEnabled,
                    shape = RoundedCornerShape(cornerRadiusDp),
                    modifier =
                        Modifier
                            .defaultMinSize(minWidth = touchTargetDp, minHeight = touchTargetDp)
                            .semantics { contentDescription = prevDesc }
                            .testTag(SimpleModeTestTags.PREV_BUTTON),
                ) {
                    Text(text = "⏮", style = MaterialTheme.typography.headlineMedium)
                }

                val playDesc =
                    if (playbackState.isPlaying) {
                        stringResource(R.string.cd_pause)
                    } else {
                        stringResource(R.string.cd_play)
                    }
                Button(
                    onClick = onPlayPause,
                    enabled = buttonsEnabled,
                    shape = RoundedCornerShape(cornerRadiusDp),
                    modifier =
                        Modifier
                            .defaultMinSize(minWidth = touchTargetDp + 16.dp, minHeight = touchTargetDp)
                            .semantics { contentDescription = playDesc }
                            .testTag(SimpleModeTestTags.PLAY_PAUSE_BUTTON),
                ) {
                    Text(
                        text = if (playbackState.isPlaying) "⏸" else "▶",
                        style = MaterialTheme.typography.headlineLarge,
                    )
                }

                val nextDesc = stringResource(R.string.cd_next_track)
                FilledTonalButton(
                    onClick = onNext,
                    enabled = buttonsEnabled,
                    shape = RoundedCornerShape(cornerRadiusDp),
                    modifier =
                        Modifier
                            .defaultMinSize(minWidth = touchTargetDp, minHeight = touchTargetDp)
                            .semantics { contentDescription = nextDesc }
                            .testTag(SimpleModeTestTags.NEXT_BUTTON),
                ) {
                    Text(text = "⏭", style = MaterialTheme.typography.headlineMedium)
                }
            }

            if (playbackState.activeMappingId != null) {
                val stopDesc = stringResource(R.string.cd_stop)
                OutlinedButton(
                    onClick = onStop,
                    enabled = buttonsEnabled,
                    shape = RoundedCornerShape(cornerRadiusDp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = touchTargetDp, minHeight = touchTargetDp)
                            .semantics { contentDescription = stopDesc }
                            .testTag(SimpleModeTestTags.STOP_BUTTON),
                ) {
                    Text(text = "⏹", style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
    }
}

@Composable
private fun KidsQuickTileButton(
    item: StoredTagMapping,
    tileColor: Color,
    isActive: Boolean,
    showTitle: Boolean,
    enabled: Boolean,
    touchTargetDp: Dp,
    cornerRadiusDp: Dp,
    onClick: () -> Unit,
) {
    val tileHeight = maxOf(touchTargetDp, 96.dp)
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(cornerRadiusDp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = tileColor,
                contentColor = if (tileColor.luminance() > LIGHT_TILE_LUMINANCE) Color.Black else Color.White,
            ),
        border = if (isActive) BorderStroke(ACTIVE_TILE_BORDER_DP.dp, MaterialTheme.colorScheme.primary) else null,
        modifier =
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minWidth = touchTargetDp, minHeight = tileHeight)
                .testTag(SimpleModeTestTags.quickTile(item.mapping.id)),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (isActive) "▶" else actionVisualSymbol(item.mapping.action.type),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            if (showTitle) {
                Text(
                    text = item.mapping.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun KidsFriendlyErrorCard(
    cornerRadiusDp: Dp,
    touchTargetDp: Dp,
    onDismiss: () -> Unit,
) {
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(SimpleModeTestTags.KIDS_ERROR_CARD),
        shape = RoundedCornerShape(cornerRadiusDp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.kids_friendly_error_message),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = touchTargetDp, minHeight = touchTargetDp),
            ) {
                Text(text = "✓")
            }
        }
    }
}

@Composable
fun ParentalGateDialog(
    gateType: ParentalGateType,
    storedPinHash: String?,
    mathChallengeFactory: () -> MathChallenge,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    val challenge = remember { mathChallengeFactory() }
    val textFieldState = rememberTextFieldState()
    var failed by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        modifier = Modifier.testTag(SimpleModeTestTags.PARENTAL_DIALOG),
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.parental_gate_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (gateType) {
                    ParentalGateType.MATH_CHALLENGE -> {
                        Text(
                            text = stringResource(R.string.parental_gate_math_prompt, challenge.prompt),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedTextField(
                            state = textFieldState,
                            label = { Text(text = stringResource(R.string.parental_gate_answer_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .testTag(SimpleModeTestTags.PARENTAL_INPUT),
                        )
                    }

                    ParentalGateType.PIN -> {
                        Text(
                            text = stringResource(R.string.parental_gate_pin_prompt),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedTextField(
                            state = textFieldState,
                            label = { Text(text = stringResource(R.string.parental_gate_pin_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .testTag(SimpleModeTestTags.PARENTAL_INPUT),
                        )
                    }

                    ParentalGateType.HOLD_3S -> {
                        Text(text = stringResource(R.string.parental_gate_hold_prompt))
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(72.dp)
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onPress = {
                                                val job =
                                                    scope.launch {
                                                        val steps = 30
                                                        val stepMs = ParentalGateEngine.HOLD_DURATION_MS / steps
                                                        for (step in 1..steps) {
                                                            delay(stepMs)
                                                            holdProgress = step / steps.toFloat()
                                                        }
                                                        onUnlocked()
                                                    }
                                                tryAwaitRelease()
                                                job.cancel()
                                                holdProgress = 0f
                                            },
                                        )
                                    },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(text = stringResource(R.string.parental_gate_hold_button))
                                LinearProgressIndicator(progress = { holdProgress }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }

                    ParentalGateType.NONE -> {}
                }

                if (failed) {
                    Text(
                        text = stringResource(R.string.parental_gate_error_text),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(SimpleModeTestTags.PARENTAL_ERROR),
                    )
                }
            }
        },
        confirmButton = {
            if (gateType == ParentalGateType.MATH_CHALLENGE || gateType == ParentalGateType.PIN) {
                Button(
                    modifier = Modifier.testTag(SimpleModeTestTags.PARENTAL_SUBMIT),
                    onClick = {
                        val answer = textFieldState.text.toString()
                        val verification =
                            if (gateType == ParentalGateType.MATH_CHALLENGE) {
                                ParentalGateEngine.verifyMathAnswer(challenge, answer)
                            } else {
                                ParentalGateEngine.verifyPin(answer, storedPinHash)
                            }
                        if (verification is Result.Ok) {
                            failed = false
                            onUnlocked()
                        } else {
                            failed = true
                        }
                    },
                ) {
                    Text(text = stringResource(R.string.parental_gate_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
