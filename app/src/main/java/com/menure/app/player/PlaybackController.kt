package com.menure.app.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.menure.app.data.preferences.AudioPreferencesDataStore
import com.menure.app.data.remote.SubsonicUrlBuilder
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.DownloadRepository
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.widget.MenureWidgetProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val urlBuilder: SubsonicUrlBuilder,
    private val downloadRepository: DownloadRepository,
    private val libraryRepository: LibraryRepository,
    private val scrobbleManager: ScrobbleManager,
    private val castManager: CastManager,
    private val sessionStore: PlaybackSessionStore,
    private val audioPreferences: AudioPreferencesDataStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionJob: Job? = null
    private var playTracksJob: Job? = null
    private var restoreSessionJob: Job? = null
    private var sleepTimerJob: Job? = null
    private val pendingActions = ArrayDeque<(MediaController) -> Unit>()
    private var hasRestoredSession: Boolean = false
    private var lastSavedAtMs: Long = 0L
    private var starredTrackIds: Set<String> = emptySet()
    private var starredIdsLoaded: Boolean = false

    init {
        connect()
        observeCastSession()
        observeStarredTracks()
        observeSkipSilence()
        observeWidgetUpdates()
    }

    private fun observeSkipSilence() {
        scope.launch {
            audioPreferences.skipSilenceFlow.collect { enabled ->
                _playbackState.update { it.copy(skipSilenceEnabled = enabled) }
            }
        }
    }

    private fun observeWidgetUpdates() {
        scope.launch {
            _playbackState
                .distinctUntilChangedBy { state ->
                    Triple(state.currentTrack?.id, state.currentTrack?.coverArtId, state.isPlaying)
                }
                .collect { state ->
                    MenureWidgetProvider.updateWidgets(context, state, urlBuilder)
                }
        }
    }

    private fun observeStarredTracks() {
        scope.launch {
            libraryRepository.observeStarredTrackIds().collect { starredIds ->
                starredTrackIds = starredIds
                starredIdsLoaded = true
                _playbackState.update { state ->
                    val current = state.currentTrack?.let { it.copy(isStarred = it.id in starredIds) }
                    val updatedQueue = state.queue.map { track ->
                        val shouldBeStarred = track.id in starredIds
                        if (track.isStarred != shouldBeStarred) track.copy(isStarred = shouldBeStarred) else track
                    }
                    state.copy(
                        currentTrack = current,
                        queue = updatedQueue,
                    )
                }
            }
        }
    }

    private fun observeCastSession() {
        scope.launch {
            var wasCasting = false
            castManager.isCasting.collect { casting ->
                _playbackState.update {
                    it.copy(
                        isCasting = casting,
                        castDeviceName = if (casting) castManager.castDeviceName.value else null,
                        castVolume = castManager.castVolume.value,
                        isCastMuted = castManager.isCastMuted.value,
                    )
                }
                if (casting && !wasCasting) {
                    if (!castManager.hasRemoteMedia()) {
                        val state = _playbackState.value
                        if (state.queue.isNotEmpty() && state.currentIndex >= 0) {
                            castManager.castTracks(
                                tracks = state.queue,
                                startIndex = state.currentIndex,
                                positionMs = state.positionMs,
                            )
                        }
                    }
                } else if (!casting && wasCasting) {
                    val state = _playbackState.value
                    _playbackState.update { it.copy(isPlaying = false, isBuffering = false) }
                    if (state.queue.isNotEmpty()) {
                        val safeIndex = state.currentIndex.coerceIn(0, state.queue.lastIndex)
                        val resumePos = state.positionMs.coerceAtLeast(0L)
                        val mediaItems = buildMediaItems(state.queue)
                        withController { controller ->
                            if (castManager.isCasting.value) return@withController
                            controller.setMediaItems(mediaItems, safeIndex, resumePos)
                            controller.pause()
                        }
                    }
                }
                wasCasting = casting
            }
        }
        scope.launch {
            castManager.castDeviceName.collect { name ->
                _playbackState.update { it.copy(castDeviceName = name) }
            }
        }
        scope.launch {
            castManager.castVolume.collect { volume ->
                _playbackState.update { it.copy(castVolume = volume) }
            }
        }
        scope.launch {
            castManager.isCastMuted.collect { muted ->
                _playbackState.update { it.copy(isCastMuted = muted) }
            }
        }
        scope.launch {
            castManager.castSnapshot.collect { snapshot ->
                if (snapshot != null && castManager.isCasting.value) {
                    val prevState = _playbackState.value
                    val trackChangedOnCast = prevState.sleepTimerEndOfTrack &&
                        prevState.currentIndex >= 0 &&
                        snapshot.currentIndex >= 0 &&
                        snapshot.currentIndex != prevState.currentIndex
                    if (trackChangedOnCast) {
                        castManager.pause()
                    }
                    _playbackState.update { state ->
                        val effectiveQueue = if (state.queue.isNotEmpty()) {
                            state.queue
                        } else {
                            snapshot.remoteQueue
                        }
                        val track = effectiveQueue.getOrNull(snapshot.currentIndex) ?: state.currentTrack
                        val duration = snapshot.durationMs.takeIf { it > 0L }
                            ?: ((track?.durationSeconds ?: 0) * 1000L)
                        state.copy(
                            queue = effectiveQueue,
                            currentTrack = track,
                            currentIndex = snapshot.currentIndex.takeIf { it >= 0 } ?: state.currentIndex,
                            isPlaying = if (trackChangedOnCast) false else snapshot.isPlaying,
                            isBuffering = snapshot.isBuffering,
                            positionMs = snapshot.positionMs,
                            durationMs = duration.coerceAtLeast(0L),
                            sleepTimerEndOfTrack = if (trackChangedOnCast) false else state.sleepTimerEndOfTrack,
                        )
                    }
                }
            }
        }
    }

    private var isConnecting: Boolean = false

    private fun connect() {
        if (isConnecting) return
        isConnecting = true
        val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                isConnecting = false
                runCatching { future.get() }.onSuccess { controller ->
                    mediaController = controller
                    controller.addListener(playerListener)
                    syncFromPlayer(controller)
                    val queuedActions = pendingActions.toList()
                    pendingActions.clear()
                    if (controller.mediaItemCount == 0 && !hasRestoredSession) {
                        restoreSavedSession(controller, afterRestore = queuedActions)
                    } else {
                        queuedActions.forEach { it.invoke(controller) }
                    }
                }.onFailure {
                    controllerFuture = null
                    mediaController = null
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun playTracks(
        tracks: List<Track>,
        startIndex: Int = 0,
        shuffle: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        val orderedTracks = if (shuffle) tracks.shuffled() else tracks
        val safeIndex = if (shuffle) 0 else startIndex.coerceIn(0, orderedTracks.lastIndex)
        if (castManager.isCasting.value) {
            _playbackState.update {
                it.copy(
                    queue = orderedTracks,
                    currentIndex = safeIndex,
                    currentTrack = orderedTracks[safeIndex],
                    shuffleEnabled = shuffle,
                )
            }
            castManager.castTracks(orderedTracks, safeIndex, 0L)
            return
        }
        playTracksJob?.cancel()
        restoreSessionJob?.cancel()
        restoreSessionJob = null
        hasRestoredSession = true
        playTracksJob = scope.launch {
            val targetTrack = orderedTracks[safeIndex].let { track ->
                val isStarred = resolveIsStarred(track)
                if (track.isStarred != isStarred) track.copy(isStarred = isStarred) else track
            }
            _playbackState.update {
                it.copy(
                    queue = orderedTracks,
                    currentIndex = safeIndex,
                    currentTrack = targetTrack,
                    isBuffering = true,
                    positionMs = 0L,
                    durationMs = (targetTrack.durationSeconds * 1000L).coerceAtLeast(0L),
                    shuffleEnabled = false,
                )
            }
            val mediaItems = buildMediaItems(orderedTracks)
            withController { controller ->
                if (castManager.isCasting.value) return@withController
                controller.shuffleModeEnabled = false
                controller.setMediaItems(mediaItems, safeIndex, 0L)
                controller.prepare()
                controller.play()
            }
        }
    }

    fun playNext(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val currentQueue = _playbackState.value.queue
        if (currentQueue.isEmpty()) {
            playTracks(tracks, 0)
            return
        }
        val insertIndex = (_playbackState.value.currentIndex + 1).coerceIn(0, currentQueue.size)
        if (castManager.isCasting.value) {
            val updated = currentQueue.toMutableList().apply { addAll(insertIndex, tracks) }
            _playbackState.update { it.copy(queue = updated) }
            castManager.castTracks(updated, _playbackState.value.currentIndex, _playbackState.value.positionMs)
            return
        }
        scope.launch {
            val mediaItems = buildMediaItems(tracks)
            withController { controller ->
                if (castManager.isCasting.value) return@withController
                val idx = (controller.currentMediaItemIndex + 1).coerceIn(0, controller.mediaItemCount)
                controller.addMediaItems(idx, mediaItems)
            }
        }
    }

    fun addToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val currentQueue = _playbackState.value.queue
        if (currentQueue.isEmpty()) {
            playTracks(tracks, 0)
            return
        }
        if (castManager.isCasting.value) {
            val updated = currentQueue + tracks
            _playbackState.update { it.copy(queue = updated) }
            castManager.castTracks(updated, _playbackState.value.currentIndex, _playbackState.value.positionMs)
            return
        }
        scope.launch {
            val mediaItems = buildMediaItems(tracks)
            withController { controller ->
                if (castManager.isCasting.value) return@withController
                controller.addMediaItems(mediaItems)
            }
        }
    }

    fun togglePlayPause() {
        if (castManager.isCasting.value) {
            castManager.togglePlayPause()
            return
        }
        withController { controller ->
            if (controller.isPlaying) {
                controller.pause()
            } else {
                if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                    controller.prepare()
                }
                controller.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        if (castManager.isCasting.value) {
            castManager.seekTo(positionMs)
            return
        }
        withController { controller ->
            controller.seekTo(positionMs.coerceAtLeast(0L))
            _playbackState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
        }
    }

    fun skipToNext() {
        if (castManager.isCasting.value) {
            castManager.skipToNext()
            return
        }
        withController { controller ->
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
            }
        }
    }

    fun skipToPrevious() {
        if (castManager.isCasting.value) {
            castManager.skipToPrevious()
            return
        }
        withController { controller ->
            if (controller.currentPosition > 3_000L || !controller.hasPreviousMediaItem()) {
                controller.seekTo(0L)
            } else {
                controller.seekToPreviousMediaItem()
            }
        }
    }

    fun skipToQueueIndex(index: Int) {
        if (castManager.isCasting.value) {
            castManager.skipToQueueIndex(index)
            return
        }
        withController { controller ->
            if (index in 0 until controller.mediaItemCount) {
                if (controller.playbackState == Player.STATE_IDLE) {
                    controller.prepare()
                }
                controller.seekToDefaultPosition(index)
                controller.play()
            }
        }
    }

    fun removeQueueItem(index: Int) {
        val currentQueue = _playbackState.value.queue
        if (index !in currentQueue.indices) return
        if (castManager.isCasting.value) {
            val updated = currentQueue.toMutableList().apply { removeAt(index) }
            if (updated.isEmpty()) {
                clearQueue()
                return
            }
            val curIdx = _playbackState.value.currentIndex
            val nextIdx = when {
                index < curIdx -> (curIdx - 1).coerceIn(0, updated.lastIndex)
                index == curIdx -> curIdx.coerceIn(0, updated.lastIndex)
                else -> curIdx.coerceIn(0, updated.lastIndex)
            }
            val pos = if (index == curIdx) 0L else _playbackState.value.positionMs
            _playbackState.update {
                it.copy(
                    queue = updated,
                    currentIndex = nextIdx,
                    currentTrack = updated[nextIdx],
                )
            }
            castManager.castTracks(updated, nextIdx, pos)
            return
        }
        withController { controller ->
            if (index in 0 until controller.mediaItemCount) {
                controller.removeMediaItem(index)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val currentQueue = _playbackState.value.queue
        if (fromIndex !in currentQueue.indices || toIndex !in currentQueue.indices || fromIndex == toIndex) return
        if (castManager.isCasting.value) {
            val updated = currentQueue.toMutableList().apply {
                val item = removeAt(fromIndex)
                add(toIndex, item)
            }
            val curIdx = _playbackState.value.currentIndex
            val nextIdx = when {
                curIdx == fromIndex -> toIndex
                fromIndex < curIdx && toIndex >= curIdx -> curIdx - 1
                fromIndex > curIdx && toIndex <= curIdx -> curIdx + 1
                else -> curIdx
            }.coerceIn(0, updated.lastIndex)
            _playbackState.update {
                it.copy(
                    queue = updated,
                    currentIndex = nextIdx,
                    currentTrack = updated[nextIdx],
                )
            }
            castManager.castTracks(updated, nextIdx, _playbackState.value.positionMs)
            return
        }
        withController { controller ->
            if (fromIndex in 0 until controller.mediaItemCount && toIndex in 0 until controller.mediaItemCount) {
                controller.moveMediaItem(fromIndex, toIndex)
            }
        }
    }

    fun clearQueue() {
        cancelSleepTimer()
        restoreSessionJob?.cancel()
        restoreSessionJob = null
        hasRestoredSession = true
        scope.launch { sessionStore.clear() }
        if (castManager.isCasting.value) {
            castManager.clearQueue()
            _playbackState.update {
                PlaybackState(
                    shuffleEnabled = it.shuffleEnabled,
                    repeatMode = it.repeatMode,
                    playbackSpeed = it.playbackSpeed,
                    skipSilenceEnabled = it.skipSilenceEnabled,
                    isCasting = it.isCasting,
                    castDeviceName = it.castDeviceName,
                    castVolume = it.castVolume,
                    isCastMuted = it.isCastMuted,
                )
            }
            return
        }
        withController { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        _playbackState.update {
            PlaybackState(
                shuffleEnabled = it.shuffleEnabled,
                repeatMode = it.repeatMode,
                playbackSpeed = it.playbackSpeed,
                skipSilenceEnabled = it.skipSilenceEnabled,
            )
        }
    }

    fun toggleShuffle() {
        if (castManager.isCasting.value) return
        withController { controller ->
            controller.shuffleModeEnabled = !controller.shuffleModeEnabled
        }
    }

    fun cycleRepeatMode() {
        if (castManager.isCasting.value) return
        withController { controller ->
            controller.repeatMode = when (controller.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun clearError() {
        _playbackState.update { it.copy(errorMessage = null) }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        sleepTimerJob?.cancel()
        val totalMs = minutes * 60_000L
        _playbackState.update {
            it.copy(
                sleepTimerRemainingMs = totalMs,
                sleepTimerEndOfTrack = false,
            )
        }
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L && isActive) {
                delay(1_000L)
                remaining = (remaining - 1_000L).coerceAtLeast(0L)
                _playbackState.update { it.copy(sleepTimerRemainingMs = remaining) }
            }
            if (isActive) {
                pausePlaybackForSleepTimer()
                _playbackState.update { it.copy(sleepTimerRemainingMs = null) }
            }
        }
    }

    fun setSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _playbackState.update {
            it.copy(
                sleepTimerRemainingMs = null,
                sleepTimerEndOfTrack = true,
            )
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _playbackState.update {
            it.copy(
                sleepTimerRemainingMs = null,
                sleepTimerEndOfTrack = false,
            )
        }
    }

    private fun pausePlaybackForSleepTimer() {
        if (castManager.isCasting.value) {
            castManager.pause()
        } else {
            mediaController?.pause()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackState.update { it.copy(playbackSpeed = clamped) }
        if (!castManager.isCasting.value) {
            withController { controller ->
                controller.setPlaybackSpeed(clamped)
            }
        }
    }

    fun toggleSkipSilence() {
        val next = !_playbackState.value.skipSilenceEnabled
        _playbackState.update { it.copy(skipSilenceEnabled = next) }
        scope.launch {
            audioPreferences.setSkipSilenceEnabled(next)
        }
    }

    fun toggleCurrentTrackStar() {
        val current = _playbackState.value.currentTrack ?: return
        val newStarred = !current.isStarred
        _playbackState.update { state ->
            state.copy(
                currentTrack = current.copy(isStarred = newStarred),
                queue = state.queue.map { if (it.id == current.id) it.copy(isStarred = newStarred) else it },
            )
        }
        scope.launch {
            val result = libraryRepository.toggleTrackStar(current.id, current.isStarred)
            if (result is ResourceResult.Failure) {
                _playbackState.update { state ->
                    state.copy(
                        currentTrack = state.currentTrack?.let {
                            if (it.id == current.id) it.copy(isStarred = current.isStarred) else it
                        },
                        queue = state.queue.map { if (it.id == current.id) it.copy(isStarred = current.isStarred) else it },
                    )
                }
            }
        }
    }

    private fun resolveIsStarred(track: Track): Boolean =
        if (starredIdsLoaded) track.id in starredTrackIds else track.isStarred

    private fun withController(action: (MediaController) -> Unit) {
        val controller = mediaController
        if (controller != null && controller.isConnected) {
            action(controller)
        } else {
            pendingActions.addLast(action)
            if (controller != null && !controller.isConnected) {
                runCatching { controller.release() }
                mediaController = null
                controllerFuture = null
            }
            connect()
        }
    }

    private suspend fun buildMediaItems(tracks: List<Track>): List<MediaItem> {
        val localPaths = downloadRepository.getCompletedLocalPaths()
        val qualityKey = audioPreferences.resolveActiveQualityFresh(context).name
        return withContext(Dispatchers.Default) {
            tracks.map { track ->
                TrackMediaMapper.toMediaItem(track, urlBuilder, localPaths[track.id], qualityKey)
            }
        }
    }

    private fun syncFromPlayer(player: Player, rebuildQueue: Boolean = true) {
        if (castManager.isCasting.value) return
        val currentIndex = player.currentMediaItemIndex
        val currentMediaId = player.currentMediaItem?.mediaId
        val existingQueue = _playbackState.value.queue
        val canReuseQueue = !rebuildQueue &&
            existingQueue.size == player.mediaItemCount &&
            (currentMediaId == null || existingQueue.getOrNull(currentIndex)?.id == currentMediaId)

        val queue = if (canReuseQueue) {
            existingQueue
        } else {
            (0 until player.mediaItemCount).map { index ->
                val mapped = TrackMediaMapper.fromMediaItem(player.getMediaItemAt(index))
                val isStarred = resolveIsStarred(mapped)
                if (mapped.isStarred != isStarred) mapped.copy(isStarred = isStarred) else mapped
            }
        }
        val currentTrack = if (canReuseQueue && currentIndex in queue.indices) {
            queue[currentIndex]
        } else {
            player.currentMediaItem?.let { item ->
                val mapped = TrackMediaMapper.fromMediaItem(item)
                val isStarred = resolveIsStarred(mapped)
                if (mapped.isStarred != isStarred) mapped.copy(isStarred = isStarred) else mapped
            }
        }
        val duration = player.duration.takeIf { it > 0L }
            ?: ((currentTrack?.durationSeconds ?: 0) * 1000L)

        _playbackState.update {
            it.copy(
                currentTrack = currentTrack,
                queue = queue,
                currentIndex = currentIndex,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = duration.coerceAtLeast(0L),
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
                playbackSpeed = player.playbackParameters.speed,
                isCurrentTrackOffline = TrackMediaMapper.isLocalMediaItem(player.currentMediaItem),
            )
        }
        updatePositionPolling(player.isPlaying)
        if (player.isPlaying && currentTrack != null) {
            scrobbleManager.onTrackStarted(currentTrack)
        }
        persistSession(queue, currentIndex, player.currentPosition.coerceAtLeast(0L), force = !player.isPlaying)
    }

    private fun restoreSavedSession(
        controller: MediaController,
        afterRestore: List<(MediaController) -> Unit> = emptyList(),
    ) {
        hasRestoredSession = true
        restoreSessionJob?.cancel()
        restoreSessionJob = scope.launch {
            val saved = sessionStore.load()
            if (saved != null && controller.mediaItemCount == 0 && !castManager.isCasting.value) {
                val (tracks, indexAndPos) = saved
                val (index, posMs) = indexAndPos
                val mediaItems = buildMediaItems(tracks)
                if (controller.mediaItemCount == 0 && !castManager.isCasting.value) {
                    controller.setMediaItems(mediaItems, index, posMs)
                    controller.pause()
                    syncFromPlayer(controller, rebuildQueue = true)
                }
            }
            afterRestore.forEach { it.invoke(controller) }
        }
    }

    private fun persistSession(
        queue: List<Track>,
        currentIndex: Int,
        positionMs: Long,
        force: Boolean = false,
    ) {
        if (queue.isEmpty()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastSavedAtMs < 5_000L) return
        lastSavedAtMs = now
        scope.launch {
            sessionStore.save(queue, currentIndex, positionMs)
        }
    }

    private fun updatePositionPolling(isPlaying: Boolean) {
        positionJob?.cancel()
        if (!isPlaying) return
        positionJob = scope.launch {
            while (isActive) {
                mediaController?.let { controller ->
                    val duration = controller.duration.takeIf { it > 0L }
                        ?: _playbackState.value.durationMs
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    _playbackState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = duration,
                        )
                    }
                    _playbackState.value.currentTrack?.let { track ->
                        scrobbleManager.onProgress(track, pos, duration)
                    }
                    persistSession(
                        queue = _playbackState.value.queue,
                        currentIndex = _playbackState.value.currentIndex,
                        positionMs = pos,
                    )
                }
                delay(500L)
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            mediaController?.let { syncFromPlayer(it, rebuildQueue = false) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            mediaController?.let { syncFromPlayer(it, rebuildQueue = false) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!castManager.isCasting.value &&
                _playbackState.value.sleepTimerEndOfTrack &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                mediaController?.pause()
                _playbackState.update { it.copy(sleepTimerEndOfTrack = false) }
            }
            mediaController?.let { syncFromPlayer(it, rebuildQueue = false) }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            mediaController?.let { syncFromPlayer(it, rebuildQueue = true) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _playbackState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _playbackState.update { it.copy(repeatMode = repeatMode) }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            if (!castManager.isCasting.value) {
                _playbackState.update { it.copy(playbackSpeed = playbackParameters.speed) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Erreur de lecture : ${error.localizedMessage ?: "flux indisponible"}",
                )
            }
        }
    }
}
