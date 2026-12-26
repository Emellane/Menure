package com.menure.app.ui.screen.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.menure.app.domain.model.Album
import com.menure.app.domain.model.HomeSectionType
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.player.HomeCacheStore
import com.menure.app.player.PlaybackController
import com.menure.app.ui.components.toDisplayMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val mostPlayedTracks: List<Track> = emptyList(),
    val favoriteAlbums: List<Album> = emptyList(),
    val frequentAlbums: List<Album> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    val newestAlbums: List<Album> = emptyList(),
    val isRefreshing: Boolean = false,
    val isStartingRandomMix: Boolean = false,
    val errorMessage: String? = null,
) {
    val isEmpty: Boolean
        get() = mostPlayedTracks.isEmpty() &&
            favoriteAlbums.isEmpty() &&
            frequentAlbums.isEmpty() &&
            recentAlbums.isEmpty() &&
            newestAlbums.isEmpty()
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val homeCacheStore: HomeCacheStore,
    private val libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        loadCachedMostPlayedTracks()
        observeSections()
        observeStarredTracks()
        refresh()
    }

    private fun loadCachedMostPlayedTracks() {
        viewModelScope.launch {
            val cached = homeCacheStore.loadMostPlayedTracks()
            if (cached.isNotEmpty() && _uiState.value.mostPlayedTracks.isEmpty()) {
                _uiState.update { it.copy(mostPlayedTracks = cached) }
            }
        }
    }

    private fun saveCachedMostPlayedTracks(tracks: List<Track>) {
        viewModelScope.launch {
            homeCacheStore.saveMostPlayedTracks(tracks)
        }
    }

    private fun observeStarredTracks() {
        viewModelScope.launch {
            libraryRepository.observeStarredTrackIds().collect { starredIds ->
                _uiState.update { state ->
                    if (state.mostPlayedTracks.isEmpty()) {
                        state
                    } else {
                        state.copy(
                            mostPlayedTracks = state.mostPlayedTracks.map { track ->
                                val starred = track.id in starredIds
                                if (track.isStarred != starred) track.copy(isStarred = starred) else track
                            },
                        )
                    }
                }
            }
        }
    }

    private fun observeSections() {
        viewModelScope.launch {
            combine(
                libraryRepository.observeHomeSection(HomeSectionType.RECENT),
                libraryRepository.observeHomeSection(HomeSectionType.NEWEST),
                libraryRepository.observeHomeSection(HomeSectionType.FREQUENT),
                libraryRepository.observeAlbumsPaged("", favoritesOnly = true, limit = 20),
            ) { recent, newest, frequent, favorites ->
                HomeAlbumsSnapshot(recent, newest, frequent, favorites)
            }.collect { snap ->
                _uiState.update {
                    it.copy(
                        recentAlbums = snap.recent,
                        newestAlbums = snap.newest,
                        frequentAlbums = snap.frequent,
                        favoriteAlbums = snap.favorites,
                    )
                }
            }
        }
    }

    private data class HomeAlbumsSnapshot(
        val recent: List<Album>,
        val newest: List<Album>,
        val frequent: List<Album>,
        val favorites: List<Album>,
    )

    fun playMostPlayedTrack(index: Int) {
        val tracks = _uiState.value.mostPlayedTracks
        if (tracks.isNotEmpty()) {
            playbackController.playTracks(tracks, startIndex = index)
        }
    }

    fun playRandomMix() {
        if (_uiState.value.isStartingRandomMix) return
        viewModelScope.launch {
            _uiState.update { it.copy(isStartingRandomMix = true, errorMessage = null) }
            when (val res = libraryRepository.getRandomTracks(count = 40)) {
                is ResourceResult.Success -> {
                    _uiState.update { it.copy(isStartingRandomMix = false) }
                    if (res.data.isNotEmpty()) {
                        playbackController.playTracks(res.data, startIndex = 0)
                    } else {
                        _uiState.update { it.copy(errorMessage = "Aucun titre disponible pour le mix aléatoire.") }
                    }
                }

                is ResourceResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isStartingRandomMix = false,
                            errorMessage = res.error.toDisplayMessage(),
                        )
                    }
                }
            }
        }
    }

    fun toggleTrackStar(track: Track) {
        val nextStarred = !track.isStarred
        _uiState.update { state ->
            state.copy(
                mostPlayedTracks = state.mostPlayedTracks.map {
                    if (it.id == track.id) it.copy(isStarred = nextStarred) else it
                },
            )
        }
        viewModelScope.launch {
            val res = libraryRepository.toggleTrackStar(track.id, track.isStarred)
            if (res is ResourceResult.Failure) {
                _uiState.update { state ->
                    state.copy(
                        mostPlayedTracks = state.mostPlayedTracks.map {
                            if (it.id == track.id) it.copy(isStarred = track.isStarred) else it
                        },
                    )
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            coroutineScope {
                val homeDeferred = async { libraryRepository.refreshHomeSections() }
                val starredDeferred = async { libraryRepository.refreshStarred() }
                val tracksDeferred = async { libraryRepository.getMostPlayedTracks(limit = 8) }

                val homeResult = homeDeferred.await()
                starredDeferred.await()
                val tracksResult = tracksDeferred.await()

                val mostPlayed = (tracksResult as? ResourceResult.Success)?.data
                if (mostPlayed != null) {
                    saveCachedMostPlayedTracks(mostPlayed)
                }
                val failure = homeResult as? ResourceResult.Failure
                _uiState.update {
                    it.copy(
                        mostPlayedTracks = mostPlayed ?: it.mostPlayedTracks,
                        isRefreshing = false,
                        errorMessage = failure?.error?.toDisplayMessage(),
                    )
                }
            }
        }
    }
}
