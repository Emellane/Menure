package com.menure.app.ui.screen.album

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.menure.app.domain.model.Album
import com.menure.app.domain.model.DownloadStatus
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.Track
import com.menure.app.domain.model.TrackDownloadState
import com.menure.app.domain.repository.DownloadRepository
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.player.PlaybackController
import com.menure.app.ui.components.toDisplayMessage
import com.menure.app.ui.navigation.AlbumDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AlbumDetailUiState(
    val album: Album? = null,
    val tracks: List<Track> = emptyList(),
    val similarAlbums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val downloads: Map<String, TrackDownloadState> = emptyMap(),
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
) {
    val allTracksDownloaded: Boolean
        get() = tracks.isNotEmpty() && tracks.all { downloads[it.id]?.status == DownloadStatus.COMPLETED }
}

@HiltViewModel
class AlbumDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val route: AlbumDetailRoute = savedStateHandle.toRoute()

    private val _uiState = MutableStateFlow(AlbumDetailUiState())
    val uiState: StateFlow<AlbumDetailUiState> = _uiState.asStateFlow()

    private var similarLoadedForArtist: String? = null
    private var hasSyncedSingleStar: Boolean = false
    private var pendingSingleStarSync: Boolean = false

    init {
        viewModelScope.launch {
            libraryRepository.observeAlbumDetail(route.albumId).collect { detail ->
                _uiState.update {
                    it.copy(
                        album = detail.album,
                        tracks = detail.tracks,
                    )
                }
                if (pendingSingleStarSync && detail.album != null && detail.tracks.isNotEmpty()) {
                    pendingSingleStarSync = false
                    syncSingleTrackStarIfNeeded(detail.album, detail.tracks)
                }
                val artistId = detail.album?.artistId
                if (detail.album != null && similarLoadedForArtist != (artistId ?: "__none__")) {
                    similarLoadedForArtist = artistId ?: "__none__"
                    loadSimilarAlbums(artistId)
                }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeDownloads().collect { map ->
                _uiState.update { it.copy(downloads = map) }
            }
        }
        viewModelScope.launch {
            libraryRepository.observePlaylistsPaged("", 50).collect { list ->
                _uiState.update { it.copy(playlists = list) }
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            when (val result = libraryRepository.refreshAlbumDetail(route.albumId)) {
                is ResourceResult.Success -> {
                    _uiState.update { it.copy(isRefreshing = false) }
                    pendingSingleStarSync = true
                    val state = _uiState.value
                    val album = state.album
                    if (album != null && state.tracks.isNotEmpty()) {
                        syncSingleTrackStarIfNeeded(album, state.tracks)
                    }
                }
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        errorMessage = result.error.toDisplayMessage(),
                    )
                }
            }
        }
    }

    private fun syncSingleTrackStarIfNeeded(album: Album, tracks: List<Track>) {
        if (hasSyncedSingleStar) return
        val singleTrack = tracks.singleOrNull() ?: return
        if (album.songCount <= 1 && album.isStarred != singleTrack.isStarred) {
            hasSyncedSingleStar = true
            pendingSingleStarSync = false
            viewModelScope.launch {
                if (album.isStarred && !singleTrack.isStarred) {
                    libraryRepository.toggleTrackStar(singleTrack.id, currentlyStarred = false)
                } else if (!album.isStarred && singleTrack.isStarred) {
                    libraryRepository.toggleAlbumStar(album.id, currentlyStarred = false)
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

    fun toggleAlbumDownload() {
        val state = _uiState.value
        val tracks = state.tracks
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            if (state.allTracksDownloaded) {
                tracks.forEach { downloadRepository.removeTrackDownload(it.id) }
            } else {
                downloadRepository.enqueueTracks(tracks)
            }
        }
    }

    fun toggleTrackDownload(track: Track) {
        val currentStatus = _uiState.value.downloads[track.id]?.status ?: DownloadStatus.NONE
        viewModelScope.launch {
            if (currentStatus == DownloadStatus.COMPLETED ||
                currentStatus == DownloadStatus.DOWNLOADING ||
                currentStatus == DownloadStatus.QUEUED
            ) {
                downloadRepository.removeTrackDownload(track.id)
            } else {
                downloadRepository.enqueueTrack(track)
            }
        }
    }

    fun toggleAlbumStar() {
        val state = _uiState.value
        val album = state.album ?: return
        val targetStarred = !album.isStarred
        val singleTrack = state.tracks.singleOrNull()?.takeIf { album.songCount <= 1 }
        hasSyncedSingleStar = true
        viewModelScope.launch {
            val res = libraryRepository.toggleAlbumStar(album.id, album.isStarred)
            if (res is ResourceResult.Success && singleTrack != null && singleTrack.isStarred != targetStarred) {
                libraryRepository.toggleTrackStar(singleTrack.id, singleTrack.isStarred)
            }
        }
    }

    fun toggleTrackStar(track: Track) {
        val state = _uiState.value
        val album = state.album
        val targetStarred = !track.isStarred
        val isSingle = album != null && album.songCount <= 1 && state.tracks.size == 1
        hasSyncedSingleStar = true
        viewModelScope.launch {
            val res = libraryRepository.toggleTrackStar(track.id, track.isStarred)
            if (res is ResourceResult.Success && isSingle && album.isStarred != targetStarred) {
                libraryRepository.toggleAlbumStar(album.id, album.isStarred)
            }
        }
    }

    fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            when (val res = libraryRepository.addTracksToPlaylist(playlistId, trackIds)) {
                is ResourceResult.Success -> Unit
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(errorMessage = res.error.toDisplayMessage())
                }
            }
        }
    }

    fun createPlaylistWithTracks(name: String, trackIds: List<String>) {
        viewModelScope.launch {
            when (val res = libraryRepository.createPlaylist(name, initialTrackIds = trackIds)) {
                is ResourceResult.Success -> Unit
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(errorMessage = res.error.toDisplayMessage())
                }
            }
        }
    }

    private fun loadSimilarAlbums(artistId: String?) {
        viewModelScope.launch {
            val res = libraryRepository.getSimilarAlbums(route.albumId, artistId)
            if (res is ResourceResult.Success) {
                _uiState.update { it.copy(similarAlbums = res.data) }
            }
        }
    }
}
