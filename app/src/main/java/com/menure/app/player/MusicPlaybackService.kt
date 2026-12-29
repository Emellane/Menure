package com.menure.app.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.menure.app.MainActivity
import com.menure.app.R
import com.menure.app.data.local.dao.LibraryDao
import com.menure.app.data.mapper.toDomain
import com.menure.app.data.preferences.AudioPreferencesDataStore
import com.menure.app.data.preferences.ReplayGainMode
import com.menure.app.data.remote.DeezerImageProvider
import com.menure.app.data.remote.SubsonicUrlBuilder
import com.menure.app.domain.model.HomeSectionType
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.repository.DownloadRepository
import com.menure.app.domain.repository.LibraryRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

@AndroidEntryPoint
class MusicPlaybackService : MediaLibraryService() {

    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var audioEffectsController: AudioEffectsController

    @Inject
    lateinit var audioPreferences: AudioPreferencesDataStore

    @Inject
    lateinit var libraryDao: LibraryDao

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var downloadRepository: DownloadRepository

    @Inject
    lateinit var urlBuilder: SubsonicUrlBuilder

    @Inject
    lateinit var audioStreamCache: AudioStreamCache

    @Inject
    lateinit var castManager: CastManager

    @Inject
    lateinit var deezerImageProvider: DeezerImageProvider

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var mediaLibrarySession: MediaLibrarySession? = null
    private var bitmapLoader: OkHttpBitmapLoader? = null
    private var currentReplayGainMode: ReplayGainMode = ReplayGainMode.TRACK
    private var prefetchJob: Job? = null

    @Volatile
    private var currentTrackQuery: ArtworkFallbackQuery? = null

    @Volatile
    private var starredTrackIds: Set<String> = emptySet()

    @Volatile
    private var starredIdsLoaded: Boolean = false

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val dataSourceFactory = audioStreamCache.createDataSourceFactory(okHttpClient)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 90_000,
                /* bufferForPlaybackMs = */ 300,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000,
            )
            .setBackBuffer(
                /* backBufferDurationMs = */ 30_000,
                /* retainBackBufferFromKeyframe = */ true,
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                pauseAtEndOfMediaItems = false
                addListener(effectsListener)
            }

        player = exoPlayer

        if (exoPlayer.audioSessionId != C.AUDIO_SESSION_ID_UNSET && exoPlayer.audioSessionId != 0) {
            serviceScope.launch {
                audioEffectsController.attachToAudioSession(exoPlayer.audioSessionId)
            }
        }

        serviceScope.launch {
            audioPreferences.replayGainModeFlow.collect { mode ->
                currentReplayGainMode = mode
                applyCurrentReplayGain()
            }
        }
        serviceScope.launch { audioPreferences.wifiQualityFlow.collect { } }
        serviceScope.launch { audioPreferences.mobileQualityFlow.collect { } }
        serviceScope.launch { audioPreferences.prefetchEnabledFlow.collect { } }
        serviceScope.launch {
            audioPreferences.skipSilenceFlow.collect { enabled ->
                exoPlayer.skipSilenceEnabled = enabled
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val initialPlayer: Player = if (castManager.isCasting.value) {
            castManager.getSessionPlayer() ?: exoPlayer
        } else {
            exoPlayer
        }

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .build()
                .apply {
                    setSmallIcon(R.drawable.ic_notification_menure)
                },
        )

        val loader = OkHttpBitmapLoader(
            okHttpClient = okHttpClient,
            deezerImageProvider = deezerImageProvider,
            currentTrackQueryProvider = { currentTrackQuery },
        )
        bitmapLoader = loader

        mediaLibrarySession = MediaLibrarySession.Builder(
            this,
            initialPlayer,
            LibrarySessionCallback(),
        )
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(loader)
            .setCustomLayout(buildCustomLayout(initialPlayer))
            .build()

        updateCurrentTrackQuery(initialPlayer.currentMediaItem)

        serviceScope.launch {
            libraryRepository.observeStarredTrackIds().collect { ids ->
                starredTrackIds = ids
                starredIdsLoaded = true
                updateSessionCustomLayout()
            }
        }

        serviceScope.launch {
            castManager.isCasting.collect { casting ->
                val session = mediaLibrarySession ?: return@collect
                if (casting) {
                    exoPlayer.pause()
                    val castPlayer = castManager.getSessionPlayer()
                    if (castPlayer != null && session.player !== castPlayer) {
                        session.player = castPlayer
                    }
                } else {
                    if (session.player !== exoPlayer) {
                        session.player = exoPlayer
                    }
                }
            }
        }
    }

    private fun applyCurrentReplayGain() {
        val currentPlayer = player ?: return
        val track = currentPlayer.currentMediaItem?.let(TrackMediaMapper::fromMediaItem)
        currentPlayer.volume = audioEffectsController.applyReplayGain(track, currentReplayGainMode)
    }

    private val effectsListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            serviceScope.launch {
                audioEffectsController.attachToAudioSession(audioSessionId)
                applyCurrentReplayGain()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            updateCurrentTrackQuery(mediaItem)
            prefetchJob?.cancel()
            audioStreamCache.cancelPrefetchIfMatches(null)
            applyCurrentReplayGain()
            prefetchUpcomingTracks()
            updateSessionCustomLayout()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            updateSessionCustomLayout()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                val sid = player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
                if (!audioEffectsController.eqState.value.isAvailable && sid != C.AUDIO_SESSION_ID_UNSET && sid != 0) {
                    serviceScope.launch {
                        audioEffectsController.attachToAudioSession(sid)
                    }
                }
                if (prefetchJob?.isActive != true) {
                    prefetchUpcomingTracks()
                }
            }
        }
    }

    private fun prefetchUpcomingTracks() {
        if (!audioPreferences.currentPrefetchEnabled) return
        val currentPlayer = player ?: return
        val count = currentPlayer.mediaItemCount
        if (count <= 1) return

        val nextIndex = currentPlayer.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex !in 0 until count) return

        val upcomingItems = buildList {
            add(currentPlayer.getMediaItemAt(nextIndex))
            if (!currentPlayer.shuffleModeEnabled &&
                currentPlayer.repeatMode != Player.REPEAT_MODE_ONE &&
                nextIndex + 1 in 0 until count
            ) {
                add(currentPlayer.getMediaItemAt(nextIndex + 1))
            }
        }

        prefetchJob?.cancel()
        prefetchJob = serviceScope.launch {
            // Let the active track start uncontested before prefetching upcoming items
            delay(PREFETCH_START_DELAY_MS)
            for (item in upcomingItems) {
                audioStreamCache.prefetch(item, okHttpClient)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (castManager.isCasting.value) return
        val activePlayer = mediaLibrarySession?.player ?: player
        if (activePlayer == null || !activePlayer.playWhenReady || activePlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        audioEffectsController.release()
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        bitmapLoader?.release()
        bitmapLoader = null
        player?.run {
            removeListener(effectsListener)
            release()
        }
        player = null
        super.onDestroy()
    }

    private inner class LibrarySessionCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(CMD_TOGGLE_STAR)
                .add(CMD_TOGGLE_SHUFFLE)
                .build()
            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
            return MediaSession.ConnectionResult.accept(sessionCommands, playerCommands)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            return when (customCommand.customAction) {
                ACTION_TOGGLE_STAR -> {
                    val trackId = session.player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
                    if (trackId != null) {
                        serviceScope.launch {
                            val currentlyStarred = if (starredIdsLoaded) {
                                trackId in starredTrackIds
                            } else {
                                trackId in libraryDao.observeStarredTrackIds().first()
                            }
                            libraryRepository.toggleTrackStar(trackId, currentlyStarred)
                        }
                    }
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                ACTION_TOGGLE_SHUFFLE -> {
                    val activePlayer = session.player
                    activePlayer.shuffleModeEnabled = !activePlayer.shuffleModeEnabled
                    updateSessionCustomLayout()
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                else -> super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = browsableItem(NODE_ROOT, "Ménure", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            val future = SettableFuture.create<LibraryResult<MediaItem>>()
            future.set(LibraryResult.ofItem(root, params))
            return future
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val items: List<MediaItem> = when {
                    parentId == NODE_ROOT -> listOf(
                        browsableItem(NODE_HOME, "Accueil", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                        browsableItem(NODE_ALBUMS, "Albums", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                        browsableItem(NODE_ARTISTS, "Artistes", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                        browsableItem(NODE_PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    )

                    parentId == NODE_HOME -> {
                        var albums = libraryDao.observeHomeSection(HomeSectionType.RECENT.apiType).first()
                        if (albums.isEmpty()) {
                            libraryRepository.refreshHomeSections()
                            albums = libraryDao.observeHomeSection(HomeSectionType.RECENT.apiType).first()
                        }
                        albums.map { album ->
                            browsableItem(
                                id = "$PREFIX_ALBUM${album.id}",
                                title = album.title,
                                mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                subtitle = album.artist,
                                coverArtId = album.coverArtId,
                            )
                        }
                    }

                    parentId == NODE_ALBUMS -> {
                        var albums = libraryDao.observeAlbumsPaged("", false, 100).first()
                        if (albums.isEmpty()) {
                            libraryRepository.refreshAlbums(offset = 0, size = 100)
                            albums = libraryDao.observeAlbumsPaged("", false, 100).first()
                        }
                        albums.map { album ->
                            browsableItem(
                                id = "$PREFIX_ALBUM${album.id}",
                                title = album.title,
                                mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                subtitle = album.artist,
                                coverArtId = album.coverArtId,
                            )
                        }
                    }

                    parentId == NODE_ARTISTS -> {
                        var artists = libraryDao.observeArtistsPaged("", false, 100).first()
                        if (artists.isEmpty()) {
                            libraryRepository.refreshArtistsPaged(offset = 0, size = 100)
                            artists = libraryDao.observeArtistsPaged("", false, 100).first()
                        }
                        artists.map { artist ->
                            browsableItem(
                                id = "$PREFIX_ARTIST${artist.id}",
                                title = artist.name,
                                mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                                coverArtId = artist.coverArtId,
                            )
                        }
                    }

                    parentId == NODE_PLAYLISTS -> {
                        var playlists = libraryDao.observePlaylistsPaged("", 100).first()
                        if (playlists.isEmpty()) {
                            libraryRepository.refreshPlaylists()
                            playlists = libraryDao.observePlaylistsPaged("", 100).first()
                        }
                        playlists.map { playlist ->
                            browsableItem(
                                id = "$PREFIX_PLAYLIST${playlist.id}",
                                title = playlist.name,
                                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                coverArtId = playlist.coverArtId,
                            )
                        }
                    }

                    parentId.startsWith(PREFIX_ALBUM) -> {
                        val albumId = parentId.removePrefix(PREFIX_ALBUM)
                        val albumEntity = libraryDao.observeAlbumById(albumId).first()
                        var tracks = libraryDao.observeTracksByAlbum(albumId).first()
                        val expectedCount = albumEntity?.songCount ?: 0
                        if (tracks.isEmpty() || expectedCount <= 0 || tracks.size < expectedCount) {
                            libraryRepository.refreshAlbumDetail(albumId)
                            tracks = libraryDao.observeTracksByAlbum(albumId).first()
                        }
                        val localPaths = downloadRepository.getCompletedLocalPaths()
                        tracks.map { entity ->
                            val track = entity.toDomain()
                            TrackMediaMapper.toMediaItem(track, urlBuilder, localPaths[track.id])
                        }
                    }

                    parentId.startsWith(PREFIX_ARTIST) -> {
                        val artistId = parentId.removePrefix(PREFIX_ARTIST)
                        val artistEntity = libraryDao.observeArtistById(artistId).first()
                        var albums = libraryDao.observeAlbumsByArtist(artistId).first()
                        val expectedCount = artistEntity?.albumCount ?: 0
                        if (albums.isEmpty() || expectedCount <= 0 || albums.size < expectedCount) {
                            libraryRepository.refreshArtistDetail(artistId)
                            albums = libraryDao.observeAlbumsByArtist(artistId).first()
                        }
                        albums.map { album ->
                            browsableItem(
                                id = "$PREFIX_ALBUM${album.id}",
                                title = album.title,
                                mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                subtitle = album.artist,
                                coverArtId = album.coverArtId,
                            )
                        }
                    }

                    parentId.startsWith(PREFIX_PLAYLIST) -> {
                        val playlistId = parentId.removePrefix(PREFIX_PLAYLIST)
                        var tracks = libraryDao.observeTracksByPlaylist(playlistId).first()
                        if (tracks.isEmpty()) {
                            libraryRepository.refreshPlaylistDetail(playlistId)
                            tracks = libraryDao.observeTracksByPlaylist(playlistId).first()
                        }
                        val localPaths = downloadRepository.getCompletedLocalPaths()
                        tracks.map { entity ->
                            val track = entity.toDomain()
                            TrackMediaMapper.toMediaItem(track, urlBuilder, localPaths[track.id])
                        }
                    }

                    else -> emptyList()
                }
                future.set(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
            return future
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            val future = SettableFuture.create<LibraryResult<Void>>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val res = libraryRepository.search(query)
                    val count = if (res is ResourceResult.Success) {
                        res.data.tracks.size + res.data.albums.size
                    } else {
                        0
                    }
                    session.notifySearchResultChanged(browser, query, count, params)
                    future.set(LibraryResult.ofVoid(params))
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
            return future
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val items = when (val res = libraryRepository.search(query)) {
                        is ResourceResult.Success -> {
                            val albums = res.data.albums.map { album ->
                                browsableItem(
                                    id = "$PREFIX_ALBUM${album.id}",
                                    title = album.title,
                                    mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                    subtitle = album.artist,
                                    coverArtId = album.coverArtId,
                                )
                            }
                            val localPaths = downloadRepository.getCompletedLocalPaths()
                            val tracks = res.data.tracks.map { track ->
                                TrackMediaMapper.toMediaItem(track, urlBuilder, localPaths[track.id])
                            }
                            albums + tracks
                        }

                        is ResourceResult.Failure -> emptyList()
                    }
                    future.set(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
            return future
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val future = SettableFuture.create<MutableList<MediaItem>>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val needsResolve = mediaItems.any { it.localConfiguration == null }
                    val localPaths = if (needsResolve) downloadRepository.getCompletedLocalPaths() else emptyMap()
                    val qualityKey = if (needsResolve) {
                        audioPreferences.resolveActiveQualityFresh(this@MusicPlaybackService).name
                    } else {
                        "ORIGINAL"
                    }
                    val resolved = mediaItems.map { item ->
                        if (item.localConfiguration != null) {
                            item
                        } else {
                            val track = TrackMediaMapper.fromMediaItem(item)
                            TrackMediaMapper.toMediaItem(track, urlBuilder, localPaths[track.id], qualityKey)
                        }
                    }.toMutableList()
                    future.set(resolved)
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
            return future
        }

        private fun browsableItem(
            id: String,
            title: String,
            mediaType: Int,
            subtitle: String? = null,
            coverArtId: String? = null,
        ): MediaItem {
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(subtitle)
                .setMediaType(mediaType)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setArtworkUri(coverArtId?.let { Uri.parse(urlBuilder.coverArtUrl(it, 400)) })
                .build()

            return MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(metadata)
                .build()
        }
    }

    private fun updateCurrentTrackQuery(mediaItem: MediaItem?) {
        val meta = mediaItem?.mediaMetadata
        val coverArtId = meta?.artworkUri?.getQueryParameter("id")?.takeIf { it.isNotBlank() }
        if (coverArtId == null) {
            currentTrackQuery = null
            return
        }
        val query = meta.albumTitle?.toString()?.takeIf { it.isNotBlank() }
            ?: meta.title?.toString()?.takeIf { it.isNotBlank() }
        val artist = meta.artist?.toString()?.takeIf { it.isNotBlank() }
        currentTrackQuery = ArtworkFallbackQuery(
            coverArtId = coverArtId,
            albumOrTitle = query,
            artist = artist,
        )
    }

    private fun buildCustomLayout(activePlayer: Player): ImmutableList<CommandButton> {
        val currentTrackId = activePlayer.currentMediaItem?.mediaId
        val isStarred = currentTrackId != null && currentTrackId in starredTrackIds
        val shuffleEnabled = activePlayer.shuffleModeEnabled

        val starButton = CommandButton.Builder(
            if (isStarred) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
        )
            .setSessionCommand(CMD_TOGGLE_STAR)
            .setDisplayName(if (isStarred) "Retirer des favoris" else "Ajouter aux favoris")
            .setCustomIconResId(
                if (isStarred) R.drawable.ic_notif_favorite else R.drawable.ic_notif_favorite_border,
            )
            .setEnabled(currentTrackId != null)
            .build()

        val shuffleButton = CommandButton.Builder(
            if (shuffleEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
        )
            .setSessionCommand(CMD_TOGGLE_SHUFFLE)
            .setDisplayName(if (shuffleEnabled) "Désactiver l'aléatoire" else "Activer l'aléatoire")
            .setCustomIconResId(
                if (shuffleEnabled) R.drawable.ic_notif_shuffle_on else R.drawable.ic_notif_shuffle,
            )
            .build()

        return ImmutableList.of(starButton, shuffleButton)
    }

    private fun updateSessionCustomLayout() {
        val session = mediaLibrarySession ?: return
        session.setCustomLayout(buildCustomLayout(session.player))
    }

    private companion object {
        const val PREFETCH_START_DELAY_MS = 350L
        const val ACTION_TOGGLE_STAR = "com.menure.app.action.TOGGLE_STAR"
        const val ACTION_TOGGLE_SHUFFLE = "com.menure.app.action.TOGGLE_SHUFFLE"
        val CMD_TOGGLE_STAR = SessionCommand(ACTION_TOGGLE_STAR, Bundle.EMPTY)
        val CMD_TOGGLE_SHUFFLE = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
        const val NODE_ROOT = "root"
        const val NODE_HOME = "home"
        const val NODE_ALBUMS = "albums"
        const val NODE_ARTISTS = "artists"
        const val NODE_PLAYLISTS = "playlists"
        const val PREFIX_ALBUM = "album:"
        const val PREFIX_ARTIST = "artist:"
        const val PREFIX_PLAYLIST = "playlist:"
    }
}
