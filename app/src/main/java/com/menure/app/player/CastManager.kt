package com.menure.app.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.cast.Cast
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.framework.CastContext
import com.menure.app.data.preferences.AuthDataStore
import com.menure.app.data.remote.SubsonicUrlBuilder
import com.menure.app.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class CastPlaybackSnapshot(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentIndex: Int = -1,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val remoteQueue: List<Track> = emptyList(),
)

@OptIn(UnstableApi::class)
@Singleton
class CastManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authDataStore: AuthDataStore,
    private val urlBuilder: SubsonicUrlBuilder,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var castContext: CastContext? = null
    private var remoteCastPlayer: RemoteCastPlayer? = null
    private var positionJob: Job? = null
    private var castLoadJob: Job? = null

    fun getSessionPlayer(): Player? = remoteCastPlayer

    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting.asStateFlow()

    private val _castDeviceName = MutableStateFlow<String?>(null)
    val castDeviceName: StateFlow<String?> = _castDeviceName.asStateFlow()

    private val _castVolume = MutableStateFlow(0.5f)
    val castVolume: StateFlow<Float> = _castVolume.asStateFlow()

    private val _isCastMuted = MutableStateFlow(false)
    val isCastMuted: StateFlow<Boolean> = _isCastMuted.asStateFlow()

    private val _castSnapshot = MutableStateFlow<CastPlaybackSnapshot?>(null)
    val castSnapshot: StateFlow<CastPlaybackSnapshot?> = _castSnapshot.asStateFlow()

    private val castPlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncCastSnapshot()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncCastSnapshot()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncCastSnapshot()
        }

        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
            Log.d(
                TAG,
                "onDeviceInfoChanged: type=${deviceInfo.playbackType}, max=${deviceInfo.maxVolume}, routingId=${deviceInfo.routingControllerId}",
            )
        }

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            val max = remoteCastPlayer?.deviceInfo?.maxVolume?.takeIf { it > 0 } ?: MAX_VOLUME_STEPS
            Log.d(TAG, "onDeviceVolumeChanged: volume=$volume/$max, muted=$muted")
            _castVolume.value = (volume.toFloat() / max.toFloat()).coerceIn(0f, 1f)
            _isCastMuted.value = muted
        }
    }

    init {
        runCatching {
            val cast = Cast.getSingletonInstance(context)
            if (cast.needsInitialization()) {
                cast.initialize()
            }
            val ctx = CastContext.getSharedInstance(context)
            castContext = ctx
            remoteCastPlayer = RemoteCastPlayer.Builder(context)
                .setMediaItemConverter(PreloadingMediaItemConverter())
                .build()
                .apply {
                addListener(castPlayerListener)
                setSessionAvailabilityListener(object : SessionAvailabilityListener {
                    override fun onCastSessionAvailable() {
                        val session = ctx.sessionManager.currentCastSession
                        val name = session?.castDevice?.friendlyName
                        Log.d(TAG, "Cast session available: $name, deviceVol=$deviceVolume/${deviceInfo.maxVolume}, routingId=${deviceInfo.routingControllerId}")
                        _isCasting.value = true
                        _castDeviceName.value = name
                        syncVolumeFromPlayer(this@apply)
                        syncCastSnapshot()
                    }

                    override fun onCastSessionUnavailable() {
                        Log.d(TAG, "Cast session unavailable")
                        castLoadJob?.cancel()
                        castLoadJob = null
                        _isCasting.value = false
                        _castDeviceName.value = null
                        _castSnapshot.value = null
                        positionJob?.cancel()
                    }
                })
                _isCasting.value = isCastSessionAvailable
                _castDeviceName.value = ctx.sessionManager.currentCastSession?.castDevice?.friendlyName
                if (isCastSessionAvailable) {
                    syncVolumeFromPlayer(this)
                    syncCastSnapshot()
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to initialize CastManager", e)
        }
    }

    fun castTracks(tracks: List<Track>, startIndex: Int = 0, positionMs: Long = 0L) {
        val player = remoteCastPlayer ?: return
        if (!player.isCastSessionAvailable || tracks.isEmpty()) return

        castLoadJob?.cancel()
        castLoadJob = scope.launch {
            val credentials = authDataStore.getCredentials() ?: return@launch
            val castItems = withContext(Dispatchers.Default) {
                tracks.mapNotNull { track ->
                    val signedStream = urlBuilder.buildSignedStreamUrl(credentials, track.id)
                        ?: return@mapNotNull null
                    val signedCover = track.coverArtId?.let {
                        urlBuilder.buildSignedCoverArtUrl(credentials, it, 600)
                    }
                    val metadata = MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .setArtworkUri(signedCover?.let(Uri::parse))
                        .build()

                    MediaItem.Builder()
                        .setMediaId(track.id)
                        .setUri(signedStream)
                        .setMimeType(resolveMimeType(track.suffix))
                        .setMediaMetadata(metadata)
                        .build()
                }
            }
            if (isActive &&
                castItems.isNotEmpty() &&
                player.isCastSessionAvailable &&
                authDataStore.getCachedCredentials() == credentials
            ) {
                val safeIndex = startIndex.coerceIn(0, castItems.lastIndex)
                player.setMediaItems(castItems, safeIndex, positionMs)
                player.prepare()
                player.play()
                syncCastSnapshot()
            }
        }
    }

    fun togglePlayPause() {
        val player = remoteCastPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
        syncCastSnapshot()
    }

    fun pause() {
        val player = remoteCastPlayer ?: return
        if (player.isPlaying || player.playWhenReady) {
            player.pause()
            syncCastSnapshot()
        }
    }

    fun clearQueue() {
        castLoadJob?.cancel()
        castLoadJob = null
        val player = remoteCastPlayer
        player?.stop()
        player?.clearMediaItems()
        _castSnapshot.value = null
    }

    fun seekTo(positionMs: Long) {
        val player = remoteCastPlayer ?: return
        player.seekTo(positionMs.coerceAtLeast(0L))
        syncCastSnapshot()
    }

    fun skipToNext() {
        val player = remoteCastPlayer ?: return
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            syncCastSnapshot()
        }
    }

    fun skipToPrevious() {
        val player = remoteCastPlayer ?: return
        if (player.currentPosition > 3_000L || !player.hasPreviousMediaItem()) {
            player.seekTo(0L)
        } else {
            player.seekToPreviousMediaItem()
        }
        syncCastSnapshot()
    }

    fun skipToQueueIndex(index: Int) {
        val player = remoteCastPlayer ?: return
        if (index in 0 until player.mediaItemCount) {
            player.seekToDefaultPosition(index)
            player.play()
            syncCastSnapshot()
        }
    }

    fun setVolume(volume: Float) {
        val player = remoteCastPlayer ?: return
        val max = player.deviceInfo.maxVolume.takeIf { it > 0 } ?: MAX_VOLUME_STEPS
        val steps = (volume.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
        player.setDeviceVolume(steps, 0)
    }

    fun toggleMute() {
        val player = remoteCastPlayer ?: return
        player.setDeviceMuted(!player.isDeviceMuted, 0)
    }

    private fun syncVolumeFromPlayer(player: RemoteCastPlayer) {
        val max = player.deviceInfo.maxVolume.takeIf { it > 0 } ?: MAX_VOLUME_STEPS
        _castVolume.value = (player.deviceVolume.toFloat() / max.toFloat()).coerceIn(0f, 1f)
        _isCastMuted.value = player.isDeviceMuted
    }

    fun hasRemoteMedia(): Boolean {
        val player = remoteCastPlayer ?: return false
        return player.isCastSessionAvailable && player.mediaItemCount > 0
    }

    private fun extractRemoteQueue(player: Player): List<Track> {
        val count = player.mediaItemCount
        if (count <= 0) return emptyList()
        return (0 until count).map { i ->
            val item = player.getMediaItemAt(i)
            val meta = item.mediaMetadata
            Track(
                id = item.mediaId.ifBlank { "cast_$i" },
                title = meta.title?.toString().orEmpty().ifBlank { "Diffusion Cast" },
                artist = meta.artist?.toString().orEmpty(),
                album = meta.albumTitle?.toString().orEmpty(),
                albumId = null,
                trackNumber = i + 1,
                discNumber = 1,
                durationSeconds = ((player.duration.takeIf { it > 0L && i == player.currentMediaItemIndex } ?: 0L) / 1000L).toInt(),
                bitRate = null,
                suffix = null,
                coverArtId = null,
                isStarred = false,
            )
        }
    }

    private fun syncCastSnapshot() {
        val player = remoteCastPlayer ?: return
        if (!_isCasting.value) return
        _castSnapshot.value = CastPlaybackSnapshot(
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            currentIndex = player.currentMediaItemIndex,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.takeIf { it > 0L } ?: 0L,
            remoteQueue = extractRemoteQueue(player),
        )
        updatePolling(player.isPlaying)
    }

    private fun updatePolling(isPlaying: Boolean) {
        positionJob?.cancel()
        if (!isPlaying || !_isCasting.value) return
        positionJob = scope.launch {
            while (isActive) {
                remoteCastPlayer?.let { player ->
                    _castSnapshot.value = CastPlaybackSnapshot(
                        isPlaying = player.isPlaying,
                        isBuffering = player.playbackState == Player.STATE_BUFFERING,
                        currentIndex = player.currentMediaItemIndex,
                        positionMs = player.currentPosition.coerceAtLeast(0L),
                        durationMs = player.duration.takeIf { it > 0L } ?: 0L,
                        remoteQueue = _castSnapshot.value?.remoteQueue.orEmpty().ifEmpty { extractRemoteQueue(player) },
                    )
                }
                delay(500L)
            }
        }
    }

    private fun resolveMimeType(suffix: String?): String = when (suffix?.lowercase()) {
        "mp3" -> MimeTypes.AUDIO_MPEG
        "flac" -> MimeTypes.AUDIO_FLAC
        "m4a", "aac", "mp4" -> MimeTypes.AUDIO_MP4
        "ogg", "oga" -> MimeTypes.AUDIO_OGG
        "opus" -> MimeTypes.AUDIO_OPUS
        "wav" -> MimeTypes.AUDIO_WAV
        else -> MimeTypes.AUDIO_MPEG
    }

    private class PreloadingMediaItemConverter : MediaItemConverter {
        private val delegate = DefaultMediaItemConverter()

        override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
            val base = delegate.toMediaQueueItem(mediaItem)
            return MediaQueueItem.Builder(base)
                .setPreloadTime(CAST_PRELOAD_SECONDS)
                .build()
        }

        override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem =
            delegate.toMediaItem(mediaQueueItem)
    }

    private companion object {
        const val TAG = "CastManager"
        const val MAX_VOLUME_STEPS = 20
        const val CAST_PRELOAD_SECONDS = 10.0
    }
}
