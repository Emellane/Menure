package com.menure.app.ui.screen.artist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.menure.app.data.remote.DeezerImageProvider
import com.menure.app.domain.model.Album
import com.menure.app.domain.model.Artist
import com.menure.app.domain.model.ArtistReleaseClassifier
import com.menure.app.domain.model.ArtistReleaseTab
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.player.PlaybackController
import com.menure.app.ui.components.toDisplayMessage
import com.menure.app.ui.navigation.ArtistDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ArtistDetailUiState(
    val artist: Artist? = null,
    val albums: List<Album> = emptyList(),
    val appearances: List<Album> = emptyList(),
    val favoriteTracks: List<Track> = emptyList(),
    val showAllFavoriteTracks: Boolean = false,
    val topTracks: List<Track> = emptyList(),
    val showAllTopTracks: Boolean = false,
    val biography: String? = null,
    val isBioExpanded: Boolean = false,
    val heroImageUrl: String? = null,
    val selectedTab: ArtistReleaseTab = ArtistReleaseTab.ALBUMS,
    val similarArtists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val isRefreshing: Boolean = false,
    val isStartingPlayback: Boolean = false,
    val isStartingRadio: Boolean = false,
    val errorMessage: String? = null,
) {
    val latestRelease: Album?
        get() = albums
            .filter { it.year != null && it.year > 0 }
            .maxByOrNull { it.year ?: 0 }
            ?: albums.firstOrNull()

    val totalSongCount: Int
        get() = albums.sumOf { it.songCount }

    val totalDurationSeconds: Int
        get() = albums.sumOf { it.durationSeconds }

    fun albumsByTab(artistId: String): Map<ArtistReleaseTab, List<Album>> {
        val grouped = mutableMapOf<ArtistReleaseTab, MutableList<Album>>()
        val ownIds = mutableSetOf<String>()
        albums.forEach { album ->
            ownIds.add(album.id)
            val tab = ArtistReleaseClassifier.classify(album, artistId)
            grouped.getOrPut(tab) { mutableListOf() }.add(album)
        }
        appearances.forEach { album ->
            if (album.id !in ownIds) {
                grouped.getOrPut(ArtistReleaseTab.APPEARANCES) { mutableListOf() }.add(album)
            }
        }
        return grouped
    }

    fun availableTabs(artistId: String): List<ArtistReleaseTab> {
        val grouped = albumsByTab(artistId)
        return ArtistReleaseTab.entries.filter { tab ->
            if (tab == ArtistReleaseTab.FAVORITES) {
                favoriteTracks.isNotEmpty()
            } else {
                grouped[tab].orEmpty().isNotEmpty()
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
    private val deezerImageProvider: DeezerImageProvider,
) : ViewModel() {

    private val route: ArtistDetailRoute = savedStateHandle.toRoute()
    val artistId: String get() = route.artistId

    private val _uiState = MutableStateFlow(ArtistDetailUiState())
    val uiState: StateFlow<ArtistDetailUiState> = _uiState.asStateFlow()

    private val artistNameFlow = MutableStateFlow("")
    private var extraLoadedForName: String? = null
    private var deezerFallbackAttempted: Boolean = false
    private var nameDataJob: Job? = null
    private var userSelectedTab: Boolean = false

    private fun resolveTab(state: ArtistDetailUiState): ArtistReleaseTab {
        val available = state.availableTabs(route.artistId)
        if (available.isEmpty()) return ArtistReleaseTab.ALBUMS
        if (userSelectedTab && state.selectedTab in available) {
            return state.selectedTab
        }
        return if (ArtistReleaseTab.ALBUMS in available) {
            ArtistReleaseTab.ALBUMS
        } else {
            available.first()
        }
    }

    init {
        viewModelScope.launch {
            artistNameFlow
                .flatMapLatest { name ->
                    libraryRepository.observeStarredTracksByArtist(route.artistId, name)
                }
                .collect { favorites ->
                    _uiState.update { state ->
                        val updated = state.copy(favoriteTracks = favorites)
                        updated.copy(selectedTab = resolveTab(updated))
                    }
                }
        }
        viewModelScope.launch {
            libraryRepository.observeArtistDetail(route.artistId).collect { detail ->
                _uiState.update { state ->
                    val updated = state.copy(
                        artist = detail.artist,
                        albums = detail.albums,
                    )
                    updated.copy(selectedTab = resolveTab(updated))
                }
                val name = detail.artist?.name
                if (!name.isNullOrBlank()) {
                    artistNameFlow.value = name
                }
                if (!name.isNullOrBlank() && extraLoadedForName != name) {
                    extraLoadedForName = name
                    loadNameDependentData(name)
                }
            }
        }
        viewModelScope.launch {
            libraryRepository.observeStarredTrackIds().collect { starredIds ->
                _uiState.update { state ->
                    if (state.topTracks.isEmpty()) {
                        state
                    } else {
                        state.copy(
                            topTracks = state.topTracks.map { track ->
                                val starred = track.id in starredIds
                                if (track.isStarred != starred) track.copy(isStarred = starred) else track
                            },
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            libraryRepository.observePlaylistsPaged("", 50).collect { list ->
                _uiState.update { it.copy(playlists = list) }
            }
        }
        refresh()
    }

    fun selectTab(tab: ArtistReleaseTab) {
        userSelectedTab = true
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun toggleShowAllTopTracks() {
        _uiState.update { it.copy(showAllTopTracks = !it.showAllTopTracks) }
    }

    fun toggleShowAllFavoriteTracks() {
        _uiState.update { it.copy(showAllFavoriteTracks = !it.showAllFavoriteTracks) }
    }

    fun playFavoriteTrackAt(index: Int) {
        val tracks = _uiState.value.favoriteTracks
        if (tracks.isNotEmpty()) {
            playbackController.playTracks(tracks, startIndex = index)
        }
    }

    fun toggleBioExpanded() {
        _uiState.update { it.copy(isBioExpanded = !it.isBioExpanded) }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            coroutineScope {
                val detailDeferred = async { libraryRepository.refreshArtistDetail(route.artistId) }
                val extraDeferred = async { libraryRepository.getArtistExtraInfo(route.artistId) }
                val starredDeferred = async { libraryRepository.refreshStarred() }

                when (val result = detailDeferred.await()) {
                    is ResourceResult.Success -> _uiState.update { it.copy(isRefreshing = false) }
                    is ResourceResult.Failure -> _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            errorMessage = result.error.toDisplayMessage(),
                        )
                    }
                }

                starredDeferred.await()

                val extra = extraDeferred.await()
                if (extra is ResourceResult.Success) {
                    _uiState.update {
                        it.copy(
                            biography = extra.data.biography,
                            heroImageUrl = extra.data.imageUrl ?: it.heroImageUrl,
                            similarArtists = extra.data.similarArtists,
                        )
                    }
                }
            }

            val currentName = _uiState.value.artist?.name
            if (!currentName.isNullOrBlank()) {
                if (_uiState.value.heroImageUrl.isNullOrBlank()) {
                    loadDeezerFallbackImage(currentName)
                }
                if (extraLoadedForName != currentName) {
                    extraLoadedForName = currentName
                    loadNameDependentData(currentName)
                }
            }
        }
    }

    fun onHeroImageLoadFailed() {
        val name = _uiState.value.artist?.name ?: return
        loadDeezerFallbackImage(name)
    }

    private fun loadDeezerFallbackImage(artistName: String) {
        if (deezerFallbackAttempted) return
        deezerFallbackAttempted = true
        viewModelScope.launch {
            val deezerUrl = deezerImageProvider.findArtistImageUrl(artistName)
            if (!deezerUrl.isNullOrBlank()) {
                _uiState.update { it.copy(heroImageUrl = deezerUrl) }
            }
        }
    }

    fun toggleArtistStar() {
        val artist = _uiState.value.artist ?: return
        viewModelScope.launch {
            libraryRepository.toggleArtistStar(artist.id, artist.isStarred)
        }
    }

    fun toggleTrackStar(track: Track) {
        val target = !track.isStarred
        _uiState.update { state ->
            state.copy(
                topTracks = state.topTracks.map {
                    if (it.id == track.id) it.copy(isStarred = target) else it
                },
            )
        }
        viewModelScope.launch {
            val res = libraryRepository.toggleTrackStar(track.id, track.isStarred)
            if (res is ResourceResult.Failure) {
                _uiState.update { state ->
                    state.copy(
                        topTracks = state.topTracks.map {
                            if (it.id == track.id) it.copy(isStarred = track.isStarred) else it
                        },
                    )
                }
            }
        }
    }

    fun playTopTrackAt(index: Int) {
        val tracks = _uiState.value.topTracks
        if (tracks.isNotEmpty()) {
            playbackController.playTracks(tracks, startIndex = index)
        }
    }

    fun playNext(track: Track) {
        playbackController.playNext(listOf(track))
    }

    fun addToQueue(track: Track) {
        playbackController.addToQueue(listOf(track))
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            when (val res = libraryRepository.addTracksToPlaylist(playlistId, listOf(trackId))) {
                is ResourceResult.Success -> Unit
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(errorMessage = res.error.toDisplayMessage())
                }
            }
        }
    }

    fun createPlaylistWithTrack(name: String, trackId: String) {
        viewModelScope.launch {
            when (val res = libraryRepository.createPlaylist(name, initialTrackIds = listOf(trackId))) {
                is ResourceResult.Success -> Unit
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(errorMessage = res.error.toDisplayMessage())
                }
            }
        }
    }

    fun playAllTracks(shuffle: Boolean = false) {
        val state = _uiState.value
        if (state.isStartingPlayback) return

        if (state.selectedTab == ArtistReleaseTab.FAVORITES) {
            val favorites = state.favoriteTracks
            if (favorites.isNotEmpty()) {
                playbackController.playTracks(
                    tracks = favorites,
                    startIndex = 0,
                    shuffle = shuffle,
                )
            } else {
                _uiState.update {
                    it.copy(errorMessage = "Aucun titre favori pour cet artiste.")
                }
            }
            return
        }

        val tabAlbums = state.albumsByTab(route.artistId)[state.selectedTab].orEmpty()
        viewModelScope.launch {
            _uiState.update { it.copy(isStartingPlayback = true, errorMessage = null) }
            val res = if (tabAlbums.isNotEmpty()) {
                libraryRepository.getTracksForAlbums(tabAlbums.map { it.id })
            } else {
                libraryRepository.getArtistAllTracks(route.artistId)
            }
            when (res) {
                is ResourceResult.Success -> {
                    _uiState.update { it.copy(isStartingPlayback = false) }
                    if (res.data.isNotEmpty()) {
                        playbackController.playTracks(
                            tracks = res.data,
                            startIndex = 0,
                            shuffle = shuffle,
                        )
                    } else {
                        _uiState.update {
                            it.copy(errorMessage = "Aucun titre trouvé dans cet onglet.")
                        }
                    }
                }

                is ResourceResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isStartingPlayback = false,
                            errorMessage = res.error.toDisplayMessage(),
                        )
                    }
                }
            }
        }
    }

    fun startArtistRadio() {
        if (_uiState.value.isStartingRadio) return
        viewModelScope.launch {
            _uiState.update { it.copy(isStartingRadio = true, errorMessage = null) }
            when (val res = libraryRepository.getArtistRadioTracks(route.artistId, count = 40)) {
                is ResourceResult.Success -> {
                    _uiState.update { it.copy(isStartingRadio = false) }
                    if (res.data.isNotEmpty()) {
                        playbackController.playTracks(
                            tracks = res.data,
                            startIndex = 0,
                            shuffle = false,
                        )
                    } else {
                        _uiState.update {
                            it.copy(errorMessage = "Impossible de générer une radio pour cet artiste.")
                        }
                    }
                }

                is ResourceResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isStartingRadio = false,
                            errorMessage = res.error.toDisplayMessage(),
                        )
                    }
                }
            }
        }
    }

    private fun loadNameDependentData(artistName: String) {
        nameDataJob?.cancel()
        nameDataJob = viewModelScope.launch {
            val appRes = libraryRepository.getArtistAppearances(route.artistId, artistName)
            if (appRes is ResourceResult.Success) {
                _uiState.update { state ->
                    val updated = state.copy(appearances = appRes.data)
                    updated.copy(selectedTab = resolveTab(updated))
                }
            }
        }
    }
}
