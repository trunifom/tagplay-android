package com.tagplay

import android.content.Context
import android.media.AudioManager
import android.nfc.NfcAdapter
import androidx.datastore.preferences.preferencesDataStore
import com.tagplay.data.backup.BackupManager
import com.tagplay.data.config.AndroidAssetConfigLoader
import com.tagplay.data.config.DataStoreConfigOverrideStore
import com.tagplay.data.db.TagPlayDatabase
import com.tagplay.data.db.TagPlayRepository
import com.tagplay.data.saf.AndroidSafContentGateway
import com.tagplay.data.saf.SafFolderIndexer
import com.tagplay.domain.config.ConfigRepository
import com.tagplay.domain.diagnostics.DiagnosticLogBuffer
import com.tagplay.domain.nfc.NfcTagNormalizer
import com.tagplay.domain.nfc.TagScanDebouncer
import com.tagplay.external.AndroidShareStreamMetadataResolver
import com.tagplay.external.OEmbedClient
import com.tagplay.external.ShareTargetHandler
import com.tagplay.external.YouTubeIntentLauncher
import com.tagplay.media.KidsVolumeCapEnforcer
import com.tagplay.media.MediaControllerClient
import com.tagplay.media.PlaybackCoordinator
import com.tagplay.nfc.AndroidNfcAdapterGateway
import com.tagplay.nfc.AndroidNfcFeedbackGateway
import com.tagplay.nfc.NfcBackgroundLaunchManager
import com.tagplay.nfc.NfcFeedbackController
import com.tagplay.nfc.NfcIntentHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.tagPlayConfigDataStore by preferencesDataStore(name = "tagplay_config_overrides")

/**
 * Application-scoped dependency container wiring all TagPlay Android subsystems cleanly.
 */
class TagPlayAppContainer(
    private val appContext: Context,
) {
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val diagnosticLogBuffer = DiagnosticLogBuffer()

    val webhookClient = com.tagplay.external.WebhookClient()

    val backupStatusStore =
        com.tagplay.data.backup
            .BackupStatusStore(appContext)

    val nfcFeedbackController = NfcFeedbackController(AndroidNfcFeedbackGateway(appContext))

    val configRepository: ConfigRepository =
        ConfigRepository(
            assetLoader = AndroidAssetConfigLoader(appContext),
            overrideStore = DataStoreConfigOverrideStore(appContext.tagPlayConfigDataStore),
            isDebugBuild = BuildConfig.DEBUG,
        )

    val database: TagPlayDatabase = TagPlayDatabase.create(appContext)
    val repository: TagPlayRepository = TagPlayRepository(database)
    val backupManager: BackupManager = BackupManager(database, configRepository)

    val safFolderIndexer: SafFolderIndexer =
        SafFolderIndexer(
            gateway = AndroidSafContentGateway(appContext.contentResolver),
            database = database,
            repository = repository,
        )

    val nfcTagNormalizer: NfcTagNormalizer
        get() = NfcTagNormalizer(configRepository.config.value.nfcProfile)

    val tagScanDebouncer = TagScanDebouncer()

    val nfcAdapterGateway = AndroidNfcAdapterGateway { NfcAdapter.getDefaultAdapter(appContext) }
    val nfcBackgroundLaunchManager = NfcBackgroundLaunchManager(appContext)
    val nfcIntentHandler: NfcIntentHandler
        get() = NfcIntentHandler(nfcTagNormalizer)

    val youTubeLauncher = YouTubeIntentLauncher(appContext)
    val oEmbedClient = OEmbedClient()
    val shareTargetHandler =
        ShareTargetHandler(
            database = database,
            streamMetadataResolver = AndroidShareStreamMetadataResolver(appContext.contentResolver),
        )

    val volumeCapEnforcer =
        KidsVolumeCapEnforcer(appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)

    private var coordinatorRef: PlaybackCoordinator? = null

    val mediaControllerClient: MediaControllerClient =
        MediaControllerClient(
            context = appContext,
            onIsPlayingChanged = { playing ->
                coordinatorRef?.onIsPlayingChanged(playing)
            },
            onTrackChanged = { index ->
                coordinatorRef?.onTrackTransition(index)
            },
            onPlaybackError = { error ->
                diagnosticLogBuffer.recordError("MEDIA", error)
                coordinatorRef?.onPlaybackError(error)
            },
        )

    val playbackCoordinator: PlaybackCoordinator =
        PlaybackCoordinator(
            scope = appScope,
            playerGateway = mediaControllerClient,
            repository = repository,
            volumeCapEnforcer = volumeCapEnforcer,
        ).also { coordinatorRef = it }
}
