package com.menure.app.ui.screen.playlists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.player.PlaybackController
import com.menure.app.ui.components.toDisplayMessage
import com.menure.app.ui.navigation.PlaylistDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistDetailUiState(
    val playlist: Playlist? = null,
    val tracks: List<Track> = emptyList(),
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val route: PlaylistDetailRoute = savedStateHandle.toRoute()

    private val _uiState = MutableStateFlow(PlaylistDetailUiState())
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()
    private var isRemovingTrack = false

    init {
        viewModelScope.launch {
            libraryRepository.observePlaylistDetail(route.playlistId).collect { detail ->
                _uiState.update {
                    it.copy(
                        playlist = detail.playlist,
                        tracks = detail.tracks,
                    )
                }
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            when (val result = libraryRepository.refreshPlaylistDetail(route.playlistId)) {
                is ResourceResult.Success -> _uiState.update { it.copy(isRefreshing = false) }
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        errorMessage = result.error.toDisplayMessage(),
                    )
                }
            }
        }
    }

    fun playFromTrack(index: Int = 0) {
        val tracks = _uiState.value.tracks
        if (tracks.isNotEmpty()) {
            playbackController.playTracks(tracks, startIndex = index)
        }
    }

    fun playNext(tracks: List<Track>) {
        playbackController.playNext(tracks)
    }

    fun addToQueue(tracks: List<Track>) {
        playbackController.addToQueue(tracks)
    }

    fun toggleTrackStar(track: Track) {
        viewModelScope.launch {
            libraryRepository.toggleTrackStar(track.id, track.isStarred)
        }
    }

    fun removeTrackAt(index: Int) {
        if (isRemovingTrack) return
        isRemovingTrack = true
        viewModelScope.launch {
            try {
                when (val res = libraryRepository.removeTrackFromPlaylist(route.playlistId, index)) {
                    is ResourceResult.Success -> Unit
                    is ResourceResult.Failure -> _uiState.update {
                        it.copy(errorMessage = res.error.toDisplayMessage())
                    }
                }
            } finally {
                isRemovingTrack = false
            }
        }
    }

    fun deletePlaylist(onDeleted: () -> Unit) {
        viewModelScope.launch {
            when (val res = libraryRepository.deletePlaylist(route.playlistId)) {
                is ResourceResult.Success -> onDeleted()
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(errorMessage = res.error.toDisplayMessage())
                }
            }
        }
    }
}
