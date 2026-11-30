package com.tagplay.ui.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tagplay.R
import com.tagplay.data.db.SafRootEntity
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.error.TagPlayErrorUiMapper
import com.tagplay.domain.model.PlaybackControlCommand
import com.tagplay.domain.model.TagActionType
import com.tagplay.domain.model.TagAssignmentDraft
import com.tagplay.domain.model.TagAssignmentValidator
import com.tagplay.domain.model.TagMapping
import com.tagplay.domain.relink.IndexedMediaItem
import com.tagplay.external.OEmbedMetadata
import kotlinx.coroutines.launch
import java.time.Instant

private val ASSIGNABLE_ACTION_TYPES =
    listOf(
        TagActionType.LOCAL_AUDIO to "Lokales Audio",
        TagActionType.LOCAL_VIDEO to "Lokales Video",
        TagActionType.LOCAL_FOLDER_PLAYLIST to "SAF-Ordner",
        TagActionType.YOUTUBE_VIDEO to "YouTube / YT Music",
        TagActionType.MODIFIER_SLEEP_TIMER to "Sleep-Timer",
        TagActionType.MODIFIER_PLAYBACK_CONTROL to "Steuerung",
        TagActionType.MODIFIER_ADMIN_MODE to "Admin-Karte",
    )

private val SLEEP_PRESET_MINUTES = listOf(15, 30, 45, 60)
private const val MAX_VISIBLE_MEDIA_CHIPS = 12

/**
 * Interactive Material 3 dialog for creating or editing an NFC [TagMapping].
 *
 * Uses Material 3 1.5 [rememberTextFieldState] inputs, delegates all domain rules to
 * [TagAssignmentValidator.buildMapping], supports optional non-blocking YouTube oEmbed
 * title auto-fill, and renders localized inline validation guidance via [TagPlayErrorUiMapper].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagAssignmentDialog(
    seed: TagAssignmentSeed,
    indexedMedia: List<IndexedMediaItem>,
    safRoots: List<SafRootEntity>,
    onDismiss: () -> Unit,
    onSaveMapping: (TagMapping) -> Unit,
    onFetchYouTubeTitle: (suspend (String) -> OEmbedMetadata?)? = null,
    webhooksEnabled: Boolean = false,
) {
    val tagKeyState = rememberTextFieldState(initialText = seed.tagKey)
    val labelState = rememberTextFieldState(initialText = seed.initialLabel)
    val ytUrlState = rememberTextFieldState(initialText = seed.initialYouTubeUrl)
    val scope = rememberCoroutineScope()

    var selectedType by remember(seed) { mutableStateOf(seed.initialActionType) }
    var selectedMedia by remember(seed) { mutableStateOf(seed.initialMedia) }
    var selectedFolder by remember(seed) {
        mutableStateOf(safRoots.firstOrNull { it.treeUri == seed.initialFolderTreeUri })
    }
    var sleepMinutes by remember(seed) { mutableIntStateOf(seed.initialSleepMinutes) }
    var playbackControl by remember(seed) { mutableStateOf(seed.initialControl) }
    var selectedAccentHex by remember(seed) { mutableStateOf(seed.initialAccentColorHex) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var oEmbedHint by remember { mutableStateOf<String?>(null) }
    var isFetchingOEmbed by remember { mutableStateOf(false) }

    val isEditMode = !seed.existingId.isNullOrBlank()

    AlertDialog(
        modifier = Modifier.testTag(AdvancedModeTestTags.ASSIGN_DIALOG),
        onDismissRequest = onDismiss,
        title = { Text(if (isEditMode) "NFC-Zuordnung bearbeiten" else "NFC-Tag zuordnen") },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                validationError?.let { errorText ->
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(AdvancedModeTestTags.ASSIGN_ERROR_TEXT),
                    )
                }
                OutlinedTextField(
                    state = tagKeyState,
                    label = { Text("NFC Tag-UID (z. B. uid:E00403...)") },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AdvancedModeTestTags.ASSIGN_TAG_KEY_INPUT),
                )
                OutlinedTextField(
                    state = labelState,
                    label = { Text("Anzeigename (z. B. Pumuckl Folge 1)") },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag(AdvancedModeTestTags.ASSIGN_LABEL_INPUT),
                )
                Text(text = "Aktionstyp", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((actionType, actionLabel) in availableActionTypes(webhooksEnabled)) {
                        FilterChip(
                            selected = selectedType == actionType,
                            onClick = {
                                selectedType = actionType
                                validationError = null
                                oEmbedHint = null
                            },
                            label = { Text(actionLabel) },
                            modifier = Modifier.testTag(AdvancedModeTestTags.assignTypeChip(actionType.name)),
                        )
                    }
                }
                AssignmentTargetInputs(
                    selectedType = selectedType,
                    ytUrlState = ytUrlState,
                    indexedMedia = indexedMedia,
                    selectedMedia = selectedMedia,
                    onSelectMedia = { selectedMedia = it },
                    safRoots = safRoots,
                    selectedFolder = selectedFolder,
                    onSelectFolder = { selectedFolder = it },
                    sleepMinutes = sleepMinutes,
                    onSelectSleepMinutes = { sleepMinutes = it },
                    playbackControl = playbackControl,
                    onSelectPlaybackControl = { playbackControl = it },
                    canFetchOEmbed = onFetchYouTubeTitle != null,
                    isFetchingOEmbed = isFetchingOEmbed,
                    oEmbedHint = oEmbedHint,
                    webhooksEnabled = webhooksEnabled,
                    onRequestOEmbed = {
                        val fetcher = onFetchYouTubeTitle ?: return@AssignmentTargetInputs
                        scope.launch {
                            isFetchingOEmbed = true
                            oEmbedHint = null
                            val meta = fetcher(ytUrlState.text.toString())
                            isFetchingOEmbed = false
                            when {
                                meta == null -> {
                                    oEmbedHint =
                                        TagPlayErrorUiMapper
                                            .presentCode(TagPlayErrorCode.ERR_YT_INVALID_URL)
                                            .userMessage
                                }

                                !meta.title.isNullOrBlank() -> {
                                    labelState.setTextAndPlaceCursorAtEnd(meta.title)
                                    val author = meta.authorName?.let { " ($it)" }.orEmpty()
                                    oEmbedHint = "Titel uebernommen: ${meta.title}$author"
                                }

                                meta.warning != null -> {
                                    oEmbedHint = TagPlayErrorUiMapper.present(meta.warning).userMessage
                                }
                            }
                        }
                    },
                )
                Text(text = "Farbakzent (Kachel & Liste)", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((hex, name) in TAG_ACCENT_PALETTE) {
                        FilterChip(
                            selected = selectedAccentHex == hex,
                            onClick = { selectedAccentHex = hex },
                            label = { Text(name) },
                            leadingIcon = hex?.let { { AccentColorBadge(hexColor = it) } },
                            modifier =
                                Modifier.testTag(
                                    AdvancedModeTestTags.assignAccentChip(hex ?: "default"),
                                ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val draft =
                        TagAssignmentDraft(
                            rawTagKey = tagKeyState.text.toString(),
                            label = labelState.text.toString(),
                            actionType = selectedType,
                            selectedMedia = selectedMedia,
                            selectedFolderTreeUri = selectedFolder?.treeUri,
                            selectedFolderDisplayName = selectedFolder?.displayName,
                            rawYouTubeUrl = ytUrlState.text.toString(),
                            sleepTimerMinutes = sleepMinutes,
                            playbackControl = playbackControl,
                            accentColorHex = selectedAccentHex,
                            webhooksEnabled = webhooksEnabled,
                            existingId = seed.existingId,
                            existingCreatedAt = seed.existingCreatedAt,
                        )
                    when (val built = TagAssignmentValidator.buildMapping(draft, Instant.now().toString())) {
                        is Result.Ok -> {
                            onSaveMapping(built.value)
                        }

                        is Result.Err -> {
                            val presented = TagPlayErrorUiMapper.present(built.error)
                            validationError = "${presented.title}: ${presented.recoveryHint}"
                        }
                    }
                },
                modifier = Modifier.testTag(AdvancedModeTestTags.ASSIGN_SAVE_BUTTON),
            ) {
                Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssignmentTargetInputs(
    selectedType: TagActionType,
    ytUrlState: androidx.compose.foundation.text.input.TextFieldState,
    indexedMedia: List<IndexedMediaItem>,
    selectedMedia: IndexedMediaItem?,
    onSelectMedia: (IndexedMediaItem) -> Unit,
    safRoots: List<SafRootEntity>,
    selectedFolder: SafRootEntity?,
    onSelectFolder: (SafRootEntity) -> Unit,
    sleepMinutes: Int,
    onSelectSleepMinutes: (Int) -> Unit,
    playbackControl: PlaybackControlCommand,
    onSelectPlaybackControl: (PlaybackControlCommand) -> Unit,
    canFetchOEmbed: Boolean,
    isFetchingOEmbed: Boolean,
    oEmbedHint: String?,
    webhooksEnabled: Boolean,
    onRequestOEmbed: () -> Unit,
) {
    when (selectedType) {
        TagActionType.LOCAL_AUDIO,
        TagActionType.LOCAL_VIDEO,
        -> {
            if (indexedMedia.isEmpty()) {
                Text(
                    text = "Noch keine lokalen Dateien indexiert. Fuege im Tab Einstellungen einen SAF-Ordner hinzu.",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (item in indexedMedia.take(MAX_VISIBLE_MEDIA_CHIPS)) {
                        FilterChip(
                            selected = selectedMedia?.documentUri == item.documentUri,
                            onClick = { onSelectMedia(item) },
                            label = { Text(item.fileName) },
                        )
                    }
                }
            }
        }

        TagActionType.LOCAL_FOLDER_PLAYLIST -> {
            if (safRoots.isEmpty()) {
                Text(
                    text = "Noch kein SAF-Ordner vorhanden. Fuege im Tab Einstellungen einen Ordner hinzu.",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (root in safRoots) {
                        FilterChip(
                            selected = selectedFolder?.treeUri == root.treeUri,
                            onClick = { onSelectFolder(root) },
                            label = { Text("${root.displayName} (${root.fileCount})") },
                        )
                    }
                }
            }
        }

        TagActionType.YOUTUBE_VIDEO,
        TagActionType.YOUTUBE_MUSIC_TRACK,
        TagActionType.YOUTUBE_PLAYLIST,
        -> {
            YouTubeTargetInput(
                ytUrlState = ytUrlState,
                canFetchOEmbed = canFetchOEmbed,
                isFetchingOEmbed = isFetchingOEmbed,
                oEmbedHint = oEmbedHint,
                onRequestOEmbed = onRequestOEmbed,
            )
        }

        TagActionType.MODIFIER_SLEEP_TIMER -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (mins in SLEEP_PRESET_MINUTES) {
                    FilterChip(
                        selected = sleepMinutes == mins,
                        onClick = { onSelectSleepMinutes(mins) },
                        label = { Text("$mins Min.") },
                    )
                }
            }
        }

        TagActionType.MODIFIER_PLAYBACK_CONTROL -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (cmd in PlaybackControlCommand.entries) {
                    FilterChip(
                        selected = playbackControl == cmd,
                        onClick = { onSelectPlaybackControl(cmd) },
                        label = { Text(cmd.name.lowercase()) },
                    )
                }
            }
        }

        TagActionType.MODIFIER_ADMIN_MODE -> {
            Text(
                text = "Diese NFC-Karte schaltet zwischen Kindermodus und Erweitertem Modus um.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        TagActionType.WEBHOOK_HTTP -> {
            WebhookTargetInput(ytUrlState = ytUrlState, webhooksEnabled = webhooksEnabled)
        }
    }
}

private fun availableActionTypes(webhooksEnabled: Boolean): List<Pair<TagActionType, String>> =
    if (webhooksEnabled) {
        ASSIGNABLE_ACTION_TYPES + (TagActionType.WEBHOOK_HTTP to "Webhook (HTTPS)")
    } else {
        ASSIGNABLE_ACTION_TYPES
    }

@Composable
private fun WebhookTargetInput(
    ytUrlState: androidx.compose.foundation.text.input.TextFieldState,
    webhooksEnabled: Boolean,
) {
    if (webhooksEnabled) {
        OutlinedTextField(
            state = ytUrlState,
            label = { Text("HTTPS-Webhook-URL (z. B. https://home.example/hook)") },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(AdvancedModeTestTags.ASSIGN_WEBHOOK_URL_INPUT),
        )
    } else {
        Text(
            text = "Webhooks sind nur ueber das Feature-Flag in features.flags.json aktivierbar.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun YouTubeTargetInput(
    ytUrlState: androidx.compose.foundation.text.input.TextFieldState,
    canFetchOEmbed: Boolean,
    isFetchingOEmbed: Boolean,
    oEmbedHint: String?,
    onRequestOEmbed: () -> Unit,
) {
    OutlinedTextField(
        state = ytUrlState,
        label = { Text("YouTube- oder YouTube-Music-Link") },
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(AdvancedModeTestTags.ASSIGN_YOUTUBE_URL_INPUT),
    )
    if (canFetchOEmbed) {
        OutlinedButton(
            onClick = onRequestOEmbed,
            enabled = !isFetchingOEmbed,
            modifier = Modifier.testTag(AdvancedModeTestTags.ASSIGN_FETCH_OEMBED_BUTTON),
        ) {
            Text(if (isFetchingOEmbed) "Lade Titel…" else "Titel abrufen (oEmbed)")
        }
    }
    oEmbedHint?.let { hint ->
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.testTag(AdvancedModeTestTags.ASSIGN_OEMBED_HINT),
        )
    }
}
