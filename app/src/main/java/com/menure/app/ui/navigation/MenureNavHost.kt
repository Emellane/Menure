package com.menure.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.menure.app.data.preferences.AudioPreferencesDataStore
import com.menure.app.data.preferences.ReplayGainMode
import com.menure.app.data.preferences.SearchHistoryStore
import com.menure.app.data.remote.DeezerImageProvider
import com.menure.app.domain.model.DownloadStatus
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.ServerCredentials
import com.menure.app.domain.repository.AuthRepository
import com.menure.app.domain.repository.DownloadRepository
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.player.AudioEffectsController
import com.menure.app.player.AudioStreamCache
import com.menure.app.player.EqualizerState
import com.menure.app.player.HomeCacheStore
import com.menure.app.player.PlaybackController
import com.menure.app.player.PlaybackState
import com.menure.app.player.ScrobbleManager
import com.menure.app.ui.components.MiniPlayer
import com.menure.app.ui.components.NavidromePlaceholderInterceptor
import com.menure.app.ui.components.toDisplayMessage
import com.menure.app.widget.MenureWidgetProvider
import com.menure.app.ui.screen.album.AlbumDetailScreen
import com.menure.app.ui.screen.artist.ArtistDetailScreen
import com.menure.app.ui.screen.home.HomeScreen
import com.menure.app.ui.screen.library.LibraryScreen
import com.menure.app.ui.screen.login.LoginScreen
import com.menure.app.ui.screen.player.FullScreenPlayer
import com.menure.app.ui.screen.player.LyricsUiState
import com.menure.app.ui.screen.playlists.PlaylistDetailScreen
import com.menure.app.ui.screen.search.SearchScreen
import com.menure.app.ui.screen.settings.SettingsScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SessionState {
    data object Loading : SessionState
    data object Unauthenticated : SessionState
    data class Authenticated(val credentials: ServerCredentials) : SessionState
}

@HiltViewModel
class SessionViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val authRepository: AuthRepository,
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val audioPreferences: AudioPreferencesDataStore,
    private val searchHistoryStore: SearchHistoryStore,
    private val audioStreamCache: AudioStreamCache,
    private val homeCacheStore: HomeCacheStore,
    private val deezerImageProvider: DeezerImageProvider,
    private val placeholderInterceptor: NavidromePlaceholderInterceptor,
    private val scrobbleManager: ScrobbleManager,
    val audioEffectsController: AudioEffectsController,
    val playbackController: PlaybackController,
) : ViewModel() {

    val sessionState: StateFlow<SessionState> = authRepository.credentialsFlow
        .map { creds ->
            if (creds == null) SessionState.Unauthenticated else SessionState.Authenticated(creds)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SessionState.Loading,
        )

    val playbackState: StateFlow<PlaybackState> = playbackController.playbackState

    val eqState: StateFlow<EqualizerState> = audioEffectsController.eqState

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()
    private var lastLyricsTrackId: String? = null
    private var lyricsJob: Job? = null

    fun loadLyricsForCurrentTrack() {
        val track = playbackState.value.currentTrack ?: return
        if (lastLyricsTrackId == track.id && (_lyricsState.value.lyrics != null || _lyricsState.value.isLoading)) return
        lastLyricsTrackId = track.id
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _lyricsState.value = LyricsUiState(isLoading = true)
            when (val res = libraryRepository.getLyrics(track)) {
                is ResourceResult.Success -> {
                    if (playbackState.value.currentTrack?.id == track.id) {
                        _lyricsState.value = LyricsUiState(isLoading = false, lyrics = res.data)
                    }
                }

                is ResourceResult.Failure -> {
                    if (playbackState.value.currentTrack?.id == track.id) {
                        _lyricsState.value = LyricsUiState(
                            isLoading = false,
                            errorMessage = res.error.toDisplayMessage(),
                        )
                    }
                }
            }
        }
    }

    val replayGainMode: StateFlow<ReplayGainMode> = audioPreferences.replayGainModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ReplayGainMode.TRACK,
        )

    fun setReplayGainMode(mode: ReplayGainMode) {
        viewModelScope.launch {
            audioPreferences.setReplayGainMode(mode)
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        audioEffectsController.setEqualizerEnabled(enabled)
        viewModelScope.launch {
            audioPreferences.setEqualizerEnabled(enabled)
        }
    }

    val downloadedCount: StateFlow<Int> = downloadRepository.observeDownloads()
        .map { map -> map.values.count { it.status == DownloadStatus.COMPLETED } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0,
        )

    val playlists: StateFlow<List<Playlist>> = libraryRepository.observePlaylistsPaged("", 50)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun addCurrentTrackToPlaylist(playlistId: String) {
        val trackId = playbackState.value.currentTrack?.id ?: return
        viewModelScope.launch {
            libraryRepository.addTracksToPlaylist(playlistId, listOf(trackId))
        }
    }

    fun createPlaylistWithCurrentTrack(name: String) {
        val trackId = playbackState.value.currentTrack?.id ?: return
        viewModelScope.launch {
            libraryRepository.createPlaylist(name, initialTrackIds = listOf(trackId))
        }
    }

    fun clearDownloads() {
        viewModelScope.launch {
            downloadRepository.removeAllDownloads()
        }
    }

    private fun clearImageCaches() {
        runCatching {
            val loader = SingletonImageLoader.get(appContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        MenureWidgetProvider.clearCoverCache()
    }

    fun clearCache() {
        viewModelScope.launch {
            audioStreamCache.clearCache()
            homeCacheStore.clear()
            deezerImageProvider.clear()
            placeholderInterceptor.clear()
            clearImageCaches()
            libraryRepository.clearCache()
        }
    }

    fun logout() {
        viewModelScope.launch {
            lyricsJob?.cancel()
            lyricsJob = null
            lastLyricsTrackId = null
            _lyricsState.value = LyricsUiState()
            scrobbleManager.reset()
            playbackController.clearQueue()
            audioStreamCache.clearCache()
            homeCacheStore.clear()
            searchHistoryStore.clear()
            deezerImageProvider.clear()
            placeholderInterceptor.clear()
            clearImageCaches()
            downloadRepository.removeAllDownloads()
            libraryRepository.clearCache()
            authRepository.logout()
        }
    }

    fun resolveCurrentTrackArtistId(onResolved: (String) -> Unit) {
        val track = playbackState.value.currentTrack ?: return
        viewModelScope.launch {
            val fromAlbum = track.albumId?.let { albumId ->
                libraryRepository.observeAlbumDetail(albumId).first().album?.artistId
            }
            if (!fromAlbum.isNullOrBlank()) {
                onResolved(fromAlbum)
                return@launch
            }
            val artistName = track.artist.trim()
            if (artistName.isBlank()) return@launch
            val localMatches = libraryRepository.observeArtistsPaged(artistName, false, 5).first()
            val localExact = localMatches.firstOrNull { it.name.equals(artistName, ignoreCase = true) }
                ?: localMatches.firstOrNull()
            if (localExact != null) {
                onResolved(localExact.id)
                return@launch
            }
            val remote = libraryRepository.search(artistName)
            if (remote is ResourceResult.Success) {
                val remoteMatch = remote.data.artists.firstOrNull { it.name.equals(artistName, ignoreCase = true) }
                    ?: remote.data.artists.firstOrNull()
                if (remoteMatch != null) {
                    onResolved(remoteMatch.id)
                }
            }
        }
    }
}

private data class TopLevelTab(
    val route: Any,
    val label: String,
    val icon: ImageVector,
)

private val topLevelTabs = listOf(
    TopLevelTab(HomeRoute, "Accueil", Icons.Default.Home),
    TopLevelTab(LibraryRoute, "Bibliothèque", Icons.Default.LibraryMusic),
    TopLevelTab(SearchRoute, "Recherche", Icons.Default.Search),
    TopLevelTab(SettingsRoute, "Réglages", Icons.Default.Settings),
)

@Composable
fun MenureNavHost(
    sessionViewModel: SessionViewModel = hiltViewModel(),
) {
    val sessionState by sessionViewModel.sessionState.collectAsStateWithLifecycle()
    val downloadedCount by sessionViewModel.downloadedCount.collectAsStateWithLifecycle()
    val replayGainMode by sessionViewModel.replayGainMode.collectAsStateWithLifecycle()
    val eqState by sessionViewModel.eqState.collectAsStateWithLifecycle()
    val lyricsState by sessionViewModel.lyricsState.collectAsStateWithLifecycle()
    val playlists by sessionViewModel.playlists.collectAsStateWithLifecycle()

    when (val state = sessionState) {
        SessionState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }

        SessionState.Unauthenticated -> {
            val navController = rememberNavController()
            NavHost(
                navController = navController,
                startDestination = LoginRoute,
            ) {
                composable<LoginRoute> {
                    LoginScreen(onLoginSuccess = {})
                }
            }
        }

        is SessionState.Authenticated -> {
            MainScaffold(
                credentials = state.credentials,
                downloadedCount = downloadedCount,
                replayGainMode = replayGainMode,
                eqState = eqState,
                lyricsState = lyricsState,
                playlists = playlists,
                playbackStateFlow = sessionViewModel.playbackState,
                playbackController = sessionViewModel.playbackController,
                onLoadLyrics = sessionViewModel::loadLyricsForCurrentTrack,
                onAddCurrentTrackToPlaylist = sessionViewModel::addCurrentTrackToPlaylist,
                onCreatePlaylistWithCurrentTrack = sessionViewModel::createPlaylistWithCurrentTrack,
                onSelectReplayGain = sessionViewModel::setReplayGainMode,
                onToggleEqEnabled = sessionViewModel::setEqualizerEnabled,
                onSelectEqPreset = sessionViewModel.audioEffectsController::usePreset,
                onEqBandLevelChange = sessionViewModel.audioEffectsController::setBandLevel,
                onEqBassBoostChange = sessionViewModel.audioEffectsController::setBassBoostStrength,
                onEqResetFlat = sessionViewModel.audioEffectsController::resetFlat,
                onClearDownloads = sessionViewModel::clearDownloads,
                onClearCache = sessionViewModel::clearCache,
                onLogout = sessionViewModel::logout,
                onResolveCurrentArtist = sessionViewModel::resolveCurrentTrackArtistId,
            )
        }
    }
}

@Composable
private fun MainScaffold(
    credentials: ServerCredentials,
    downloadedCount: Int,
    replayGainMode: ReplayGainMode,
    eqState: EqualizerState,
    lyricsState: LyricsUiState,
    playlists: List<Playlist>,
    playbackStateFlow: StateFlow<PlaybackState>,
    playbackController: PlaybackController,
    onLoadLyrics: () -> Unit,
    onAddCurrentTrackToPlaylist: (String) -> Unit,
    onCreatePlaylistWithCurrentTrack: (String) -> Unit,
    onSelectReplayGain: (ReplayGainMode) -> Unit,
    onToggleEqEnabled: (Boolean) -> Unit,
    onSelectEqPreset: (Short) -> Unit,
    onEqBandLevelChange: (Short, Short) -> Unit,
    onEqBassBoostChange: (Int) -> Unit,
    onEqResetFlat: () -> Unit,
    onClearDownloads: () -> Unit,
    onClearCache: () -> Unit,
    onLogout: () -> Unit,
    onResolveCurrentArtist: ((String) -> Unit) -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }

    val showBottomBar = currentDestination?.let { dest ->
        dest.hasRoute<HomeRoute>() ||
            dest.hasRoute<LibraryRoute>() ||
            dest.hasRoute<SearchRoute>() ||
            dest.hasRoute<SettingsRoute>()
    } ?: true

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    MiniPlayerSlot(
                        playbackStateFlow = playbackStateFlow,
                        showBottomBar = showBottomBar,
                        onExpand = { isPlayerExpanded = true },
                        onTogglePlayPause = playbackController::togglePlayPause,
                        onSkipNext = playbackController::skipToNext,
                    )
                    if (showBottomBar) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.background,
                            tonalElevation = 0.dp,
                        ) {
                            topLevelTabs.forEach { tab ->
                                val selected = currentDestination?.hasRoute(tab.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                enterTransition = { fadeIn(animationSpec = tween(180)) },
                exitTransition = { fadeOut(animationSpec = tween(140)) },
                popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                popExitTransition = { fadeOut(animationSpec = tween(140)) },
                modifier = Modifier.padding(innerPadding),
            ) {
                composable<HomeRoute> {
                    HomeScreen(
                        onAlbumClick = { albumId ->
                            navController.navigate(AlbumDetailRoute(albumId))
                        },
                    )
                }
                composable<LibraryRoute> {
                    LibraryScreen(
                        onAlbumClick = { albumId ->
                            navController.navigate(AlbumDetailRoute(albumId))
                        },
                        onArtistClick = { artistId ->
                            navController.navigate(ArtistDetailRoute(artistId))
                        },
                        onPlaylistClick = { playlistId ->
                            navController.navigate(PlaylistDetailRoute(playlistId))
                        },
                    )
                }
                composable<SearchRoute> {
                    SearchScreen(
                        onAlbumClick = { albumId ->
                            navController.navigate(AlbumDetailRoute(albumId))
                        },
                        onArtistClick = { artistId ->
                            navController.navigate(ArtistDetailRoute(artistId))
                        },
                    )
                }
                composable<SettingsRoute> {
                    val isCasting by remember(playbackStateFlow) {
                        playbackStateFlow.map { it.isCasting }.distinctUntilChanged()
                    }.collectAsStateWithLifecycle(initialValue = playbackStateFlow.value.isCasting)
                    SettingsScreen(
                        credentials = credentials,
                        downloadedCount = downloadedCount,
                        replayGainMode = replayGainMode,
                        eqState = eqState,
                        isCasting = isCasting,
                        onSelectReplayGain = onSelectReplayGain,
                        onToggleEqEnabled = onToggleEqEnabled,
                        onSelectEqPreset = onSelectEqPreset,
                        onEqBandLevelChange = onEqBandLevelChange,
                        onEqBassBoostChange = onEqBassBoostChange,
                        onEqResetFlat = onEqResetFlat,
                        onClearDownloads = onClearDownloads,
                        onClearCache = onClearCache,
                        onLogout = onLogout,
                    )
                }
                composable<AlbumDetailRoute> {
                    AlbumDetailScreen(
                        onBackClick = { navController.popBackStack() },
                        onArtistClick = { artistId ->
                            navController.navigate(ArtistDetailRoute(artistId))
                        },
                        onAlbumClick = { albumId ->
                            navController.navigate(AlbumDetailRoute(albumId))
                        },
                    )
                }
                composable<ArtistDetailRoute> {
                    ArtistDetailScreen(
                        onBackClick = { navController.popBackStack() },
                        onAlbumClick = { albumId ->
                            navController.navigate(AlbumDetailRoute(albumId))
                        },
                        onArtistClick = { artistId ->
                            navController.navigate(ArtistDetailRoute(artistId))
                        },
                    )
                }
                composable<PlaylistDetailRoute> {
                    PlaylistDetailScreen(
                        onBackClick = { navController.popBackStack() },
                    )
                }
            }
        }

        FullScreenPlayerSlot(
            isExpanded = isPlayerExpanded,
            playbackStateFlow = playbackStateFlow,
            lyricsState = lyricsState,
            playlists = playlists,
            playbackController = playbackController,
            onLoadLyrics = onLoadLyrics,
            onAddCurrentTrackToPlaylist = onAddCurrentTrackToPlaylist,
            onCreatePlaylistWithCurrentTrack = onCreatePlaylistWithCurrentTrack,
            onDismiss = { isPlayerExpanded = false },
            onResolveCurrentArtist = onResolveCurrentArtist,
            onNavigateArtist = { artistId ->
                isPlayerExpanded = false
                navController.navigate(ArtistDetailRoute(artistId))
            },
            onNavigateAlbum = { albumId ->
                isPlayerExpanded = false
                navController.navigate(AlbumDetailRoute(albumId))
            },
        )
    }
}

@Composable
private fun MiniPlayerSlot(
    playbackStateFlow: StateFlow<PlaybackState>,
    showBottomBar: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
) {
    val playbackState by playbackStateFlow.collectAsStateWithLifecycle()
    if (playbackState.currentTrack != null) {
        MiniPlayer(
            playbackState = playbackState,
            onClick = onExpand,
            onTogglePlayPause = onTogglePlayPause,
            onSkipNext = onSkipNext,
            modifier = if (!showBottomBar) Modifier.navigationBarsPadding() else Modifier,
        )
    }
}

@Composable
private fun FullScreenPlayerSlot(
    isExpanded: Boolean,
    playbackStateFlow: StateFlow<PlaybackState>,
    lyricsState: LyricsUiState,
    playlists: List<Playlist>,
    playbackController: PlaybackController,
    onLoadLyrics: () -> Unit,
    onAddCurrentTrackToPlaylist: (String) -> Unit,
    onCreatePlaylistWithCurrentTrack: (String) -> Unit,
    onDismiss: () -> Unit,
    onResolveCurrentArtist: ((String) -> Unit) -> Unit,
    onNavigateArtist: (String) -> Unit,
    onNavigateAlbum: (String) -> Unit,
) {
    val playbackState by playbackStateFlow.collectAsStateWithLifecycle()
    LaunchedEffect(playbackState.currentTrack) {
        if (playbackState.currentTrack == null && isExpanded) {
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = isExpanded && playbackState.currentTrack != null,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it }),
    ) {
        BackHandler(onBack = onDismiss)
        FullScreenPlayer(
            playbackState = playbackState,
            lyricsState = lyricsState,
            playlists = playlists,
            onLoadLyrics = onLoadLyrics,
            onAddCurrentTrackToPlaylist = onAddCurrentTrackToPlaylist,
            onCreatePlaylistWithCurrentTrack = onCreatePlaylistWithCurrentTrack,
            onDismiss = onDismiss,
            onTogglePlayPause = playbackController::togglePlayPause,
            onSeekTo = playbackController::seekTo,
            onSkipNext = playbackController::skipToNext,
            onSkipPrevious = playbackController::skipToPrevious,
            onToggleShuffle = playbackController::toggleShuffle,
            onCycleRepeat = playbackController::cycleRepeatMode,
            onToggleStar = playbackController::toggleCurrentTrackStar,
            onArtistClick = { onResolveCurrentArtist(onNavigateArtist) },
            onAlbumClick = onNavigateAlbum,
            onSelectQueueIndex = playbackController::skipToQueueIndex,
            onRemoveQueueItem = playbackController::removeQueueItem,
            onMoveQueueItem = playbackController::moveQueueItem,
            onClearQueue = {
                playbackController.clearQueue()
                onDismiss()
            },
            onSetSleepTimerMinutes = playbackController::setSleepTimerMinutes,
            onSetSleepTimerEndOfTrack = playbackController::setSleepTimerEndOfTrack,
            onCancelSleepTimer = playbackController::cancelSleepTimer,
            onSetPlaybackSpeed = playbackController::setPlaybackSpeed,
            onToggleSkipSilence = playbackController::toggleSkipSilence,
            onDismissError = playbackController::clearError,
        )
    }
}
