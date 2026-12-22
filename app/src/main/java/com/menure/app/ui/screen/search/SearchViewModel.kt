package com.menure.app.ui.screen.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.menure.app.data.preferences.SearchHistoryStore
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.SearchResults
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.player.PlaybackController
import com.menure.app.ui.components.toDisplayMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val results: SearchResults = SearchResults(),
    val playlists: List<Playlist> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val errorMessage: String? = null,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
    private val searchHistoryStore: SearchHistoryStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private var activeSearchJob: Job? = null
    private var lastLaunchedQuery: String? = null

    init {
        viewModelScope.launch {
            queryFlow
                .debounce(350L)
                .distinctUntilChanged()
                .collectLatest { q ->
                    if (q.trim() != lastLaunchedQuery) {
                        launchSearch(q)
                    }
                }
        }
        viewModelScope.launch {
            libraryRepository.observePlaylistsPaged("", 50).collect { list ->
                _uiState.update { it.copy(playlists = list) }
            }
        }
        viewModelScope.launch {
            searchHistoryStore.historyFlow.collect { history ->
                _uiState.update { it.copy(recentSearches = history) }
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, errorMessage = null) }
        queryFlow.value = newQuery
    }

    fun submitSearch() {
        val current = _uiState.value.query.trim()
        if (current.isNotEmpty()) {
            viewModelScope.launch { searchHistoryStore.add(current) }
        }
        launchSearch(_uiState.value.query)
    }

    fun selectRecentSearch(query: String) {
        _uiState.update { it.copy(query = query, errorMessage = null) }
        queryFlow.value = query
        viewModelScope.launch { searchHistoryStore.add(query) }
        launchSearch(query)
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch { searchHistoryStore.remove(query) }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { searchHistoryStore.clear() }
    }

    fun recordCurrentSearch() {
        val current = _uiState.value.query.trim()
        if (current.isNotEmpty()) {
            viewModelScope.launch { searchHistoryStore.add(current) }
        }
    }

    private fun launchSearch(rawQuery: String) {
        lastLaunchedQuery = rawQuery.trim()
        activeSearchJob?.cancel()
        activeSearchJob = viewModelScope.launch {
            performSearch(rawQuery)
        }
    }

    fun playTrackAt(index: Int) {
        val tracks = _uiState.value.results.tracks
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

    fun toggleTrackStar(track: Track) {
        val nextStarred = !track.isStarred
        _uiState.update { state ->
            state.copy(
                results = state.results.copy(
                    tracks = state.results.tracks.map {
                        if (it.id == track.id) it.copy(isStarred = nextStarred) else it
                    },
                ),
            )
        }
        viewModelScope.launch {
            val res = libraryRepository.toggleTrackStar(track.id, track.isStarred)
            if (res is ResourceResult.Failure) {
                _uiState.update { state ->
                    state.copy(
                        results = state.results.copy(
                            tracks = state.results.tracks.map {
                                if (it.id == track.id) it.copy(isStarred = track.isStarred) else it
                            },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun performSearch(rawQuery: String) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    results = SearchResults(),
                    isSearching = false,
                    hasSearched = false,
                    errorMessage = null,
                )
            }
            return
        }

        _uiState.update { it.copy(isSearching = true, errorMessage = null) }
        when (val res = libraryRepository.search(trimmed)) {
            is ResourceResult.Success -> {
                _uiState.update {
                    it.copy(
                        results = res.data,
                        isSearching = false,
                        hasSearched = true,
                    )
                }
            }

            is ResourceResult.Failure -> {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        hasSearched = true,
                        errorMessage = res.error.toDisplayMessage(),
                    )
                }
            }
        }
    }
}
