package com.tagplay.media

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.tagplay.domain.error.TagPlayError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutionException

private const val MIN_SPEED = 0.5f
private const val MAX_SPEED = 2.0f

/**
 * Main-thread lifecycle holder for Jetpack Media3 MediaController:
 * - Connects in onStart() via MediaController.Builder.buildAsync().
 * - Releases in onStop() via MediaController.releaseFuture() to avoid service leaks.
 */
class MediaControllerClient(
    private val context: Context,
    private val onPlayerReady: (Player) -> Unit = {},
    private val onIsPlayingChanged: (Boolean) -> Unit = {},
    private val onTrackChanged: (Int) -> Unit = {},
    private val onPlaybackError: (TagPlayError) -> Unit = {},
) : MediaPlayerGateway {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _player = MutableStateFlow<Player?>(null)

    /** Connected [Player] (null while disconnected); drives the Compose video surface. */
    val player: StateFlow<Player?> = _player.asStateFlow()

    val currentPlayer: Player?
        get() = controller

    private val playerListener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onIsPlayingChanged(isPlaying)
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) {
                controller?.let { onTrackChanged(it.currentMediaItemIndex) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    controller?.let { onTrackChanged(it.currentMediaItemIndex) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                onPlaybackError(MediaErrorMapper.mapPlaybackException(error))
            }
        }

    fun onStart() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, TagPlayPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val connected = future.get()
                    controller = connected
                    _player.value = connected
                    connected.addListener(playerListener)
                    onPlayerReady(connected)
                } catch (ex: ExecutionException) {
                    onPlaybackError(
                        MediaErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_UNSPECIFIED, ex.message),
                    )
                } catch (ex: InterruptedException) {
                    Thread.currentThread().interrupt()
                    onPlaybackError(
                        MediaErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_UNSPECIFIED, ex.message),
                    )
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun onStop() {
        controller?.removeListener(playerListener)
        controller = null
        _player.value = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    override val isPlaying: Boolean
        get() = controller?.isPlaying == true

    override val currentPositionMs: Long
        get() = controller?.currentPosition ?: 0L

    override val durationMs: Long
        get() = controller?.duration?.coerceAtLeast(0L) ?: 0L

    override val currentMediaItemIndex: Int
        get() = controller?.currentMediaItemIndex ?: 0

    override val mediaItemCount: Int
        get() = controller?.mediaItemCount ?: 0

    override fun setQueueAndPlay(
        items: List<PlayableQueueItem>,
        startIndex: Int,
        startPositionMs: Long,
    ) {
        val player = controller ?: return
        val mediaItems =
            items.map { item ->
                MediaItem
                    .Builder()
                    .setUri(item.uri.toUri())
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
                    .build()
            }
        val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
        player.setMediaItems(mediaItems, safeIndex, startPositionMs.coerceAtLeast(0L))
        player.prepare()
        player.play()
    }

    override fun play() {
        controller?.play()
    }

    override fun pause() {
        controller?.pause()
    }

    override fun stop() {
        controller?.stop()
    }

    override fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
    }

    override fun seekToItem(index: Int) {
        val player = controller ?: return
        if (index in 0 until player.mediaItemCount) player.seekToDefaultPosition(index)
    }

    override fun seekToNext() {
        controller?.seekToNextMediaItem()
    }

    override fun seekToPrevious() {
        controller?.seekToPreviousMediaItem()
    }

    override fun setVolume(volume: Float) {
        controller?.volume = volume.coerceIn(0f, 1f)
    }

    override fun setPlaybackSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed.coerceIn(MIN_SPEED, MAX_SPEED))
    }
}
