package com.menure.app.ui.screen.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.menure.app.domain.model.Album
import com.menure.app.domain.model.AlbumSortOrder
import com.menure.app.domain.model.Artist
import com.menure.app.domain.model.DownloadStatus
import com.menure.app.domain.model.Genre
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.DownloadRepository
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.player.PlaybackController
import com.menure.app.ui.components.toDisplayMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LibraryTab(val label: String) {
    ALBUMS("Albums"),
    ARTISTS("Artistes"),
    TRACKS("Titres"),
    PLAYLISTS("Playlists"),
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.ALBUMS,
    val filterQuery: String = "",
    val favoritesOnly: Boolean = false,
    val offlineOnly: Boolean = false,
    val albumSortOrder: AlbumSortOrder = AlbumSortOrder.TITLE_ASC,
    val selectedGenre: String? = null,
    val genres: List<Genre> = emptyList(),
    val albums: List<Album> = emptyList(),
    val serverAlbums: List<Album>? = null,
    val artists: List<Artist> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val allPlaylists: List<Playlist> = emptyList(),
    val downloadedTrackIds: Set<String> = emptySet(),
    val offlineAlbumIds: Set<String> = emptySet(),
    val offlineArtistIds: Set<String> = emptySet(),
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
) {
    val filteredAlbums: List<Album>
        get() {
            val base = serverAlbums ?: albums
            if (serverAlbums == null) {
                return if (!offlineOnly) base else base.filter { it.id in offlineAlbumIds }
            }
            val q = filterQuery.trim()
            return base.filter { album ->
                (!favoritesOnly || album.isStarred) &&
                    (!offlineOnly || album.id in offlineAlbumIds) &&
                    (q.isEmpty() ||
                        album.title.contains(q, ignoreCase = true) ||
                        album.artist.contains(q, ignoreCase = true))
            }
        }

    val filteredArtists: List<Artist>
        get() = if (!offlineOnly) artists else artists.filter { it.id in offlineArtistIds }

    val filteredTracks: List<Track>
        get() = if (!offlineOnly) tracks else tracks.filter { it.id in downloadedTrackIds }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val queryParams = MutableStateFlow(QueryParams())
    private val loadedTabs = mutableSetOf<LibraryTab>()
    private var filterSearchJob: Job? = null
    private var serverAlbumsJob: Job? = null
    private var genresLoaded = false

    private var albumServerOffset = 0
    private var hasMoreServerAlbums = true

    private var serverOrderedAlbumsOffset = 0
    private var hasMoreServerOrderedAlbums = true

    private var artistServerOffset = 0
    private var hasMoreServerArtists = true

    private var trackServerOffset = 0
    private var hasMoreServerTracks = true

    private data class QueryParams(
        val tab: LibraryTab = LibraryTab.ALBUMS,
        val query: String = "",
        val favoritesOnly: Boolean = false,
        val offlineOnly: Boolean = false,
        val albumSortOrder: AlbumSortOrder = AlbumSortOrder.TITLE_ASC,
        val limit: Int = PAGE_SIZE,
    )

    init {
        observeActiveTab()
        observeAllPlaylists()
        observeOfflineIds()
        viewModelScope.launch {
            libraryRepository.refreshStarred()
        }
        ensureTabLoaded(LibraryTab.ALBUMS)
        loadGenresIfNeeded()
    }

    private fun observeAllPlaylists() {
        viewModelScope.launch {
            libraryRepository.observePlaylistsPaged("", 100).collect { list ->
                _uiState.update { it.copy(allPlaylists = list) }
            }
        }
    }

    private fun observeActiveTab() {
        viewModelScope.launch {
            queryParams.flatMapLatest { p ->
                when (p.tab) {
                    LibraryTab.ALBUMS -> libraryRepository.observeAlbumsPaged(
                        query = p.query,
                        favoritesOnly = p.favoritesOnly,
                        limit = p.limit,
                        sortOrder = p.albumSortOrder,
                        offlineOnly = p.offlineOnly,
                    ).map { items -> TabData.Albums(items) }

                    LibraryTab.ARTISTS -> libraryRepository.observeArtistsPaged(
                        query = p.query,
                        favoritesOnly = p.favoritesOnly,
                        limit = p.limit,
                        offlineOnly = p.offlineOnly,
                    ).map { items -> TabData.Artists(items) }

                    LibraryTab.TRACKS -> libraryRepository.observeTracksPaged(
                        query = p.query,
                        favoritesOnly = p.favoritesOnly,
                        limit = p.limit,
                        offlineOnly = p.offlineOnly,
                    ).map { items -> TabData.Tracks(items) }

                    LibraryTab.PLAYLISTS -> libraryRepository.observePlaylistsPaged(p.query, p.limit)
                        .map { items -> TabData.Playlists(items) }
                }
            }.collect { data ->
                _uiState.update { state ->
                    when (data) {
                        is TabData.Albums -> state.copy(albums = data.items)
                        is TabData.Artists -> state.copy(artists = data.items)
                        is TabData.Tracks -> state.copy(tracks = data.items)
                        is TabData.Playlists -> state.copy(playlists = data.items)
                    }
                }
            }
        }
    }

    private fun observeOfflineIds() {
        viewModelScope.launch {
            combine(
                downloadRepository.observeDownloads(),
                libraryRepository.observeDownloadedAlbumIds(),
                libraryRepository.observeDownloadedArtistIds(),
            ) { downloads, albumIds, artistIds ->
                Triple(
                    downloads.values
                        .filter { it.status == DownloadStatus.COMPLETED }
                        .map { it.trackId }
                        .toSet(),
                    albumIds,
                    artistIds,
                )
            }.collect { (trackIds, albumIds, artistIds) ->
                _uiState.update {
                    it.copy(
                        downloadedTrackIds = trackIds,
                        offlineAlbumIds = albumIds,
                        offlineArtistIds = artistIds,
                    )
                }
            }
        }
    }

    private sealed interface TabData {
        data class Albums(val items: List<Album>) : TabData
        data class Artists(val items: List<Artist>) : TabData
        data class Tracks(val items: List<Track>) : TabData
        data class Playlists(val items: List<Playlist>) : TabData
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        queryParams.update { it.copy(tab = tab, limit = PAGE_SIZE) }
        ensureTabLoaded(tab)
    }

    fun selectAlbumSort(order: AlbumSortOrder) {
        if (_uiState.value.albumSortOrder == order) return
        val useServer = order.isServerOrdered || _uiState.value.selectedGenre != null
        if (!useServer) {
            serverAlbumsJob?.cancel()
            serverAlbumsJob = null
        }
        _uiState.update {
            it.copy(
                albumSortOrder = order,
                serverAlbums = if (useServer) emptyList() else null,
                isRefreshing = if (useServer) it.isRefreshing else false,
                isLoadingMore = if (useServer) it.isLoadingMore else false,
            )
        }
        queryParams.update { it.copy(albumSortOrder = order, limit = PAGE_SIZE) }
        if (useServer) {
            loadServerAlbumsPage(reset = true)
        }
    }

    fun selectGenre(genre: String?) {
        if (_uiState.value.selectedGenre == genre) return
        val useServer = genre != null || _uiState.value.albumSortOrder.isServerOrdered
        if (!useServer) {
            serverAlbumsJob?.cancel()
            serverAlbumsJob = null
        }
        _uiState.update {
            it.copy(
                selectedGenre = genre,
                serverAlbums = if (useServer) emptyList() else null,
                isRefreshing = if (useServer) it.isRefreshing else false,
                isLoadingMore = if (useServer) it.isLoadingMore else false,
            )
        }
        if (useServer) {
            loadServerAlbumsPage(reset = true)
        }
    }

    fun loadGenresIfNeeded() {
        if (genresLoaded) return
        genresLoaded = true
        viewModelScope.launch {
            when (val res = libraryRepository.getGenres()) {
                is ResourceResult.Success -> _uiState.update { it.copy(genres = res.data) }
                is ResourceResult.Failure -> genresLoaded = false
            }
        }
    }

    private fun loadServerAlbumsPage(reset: Boolean) {
        serverAlbumsJob?.cancel()
        serverAlbumsJob = viewModelScope.launch {
            val state = _uiState.value
            val nextOffset = if (reset) 0 else serverOrderedAlbumsOffset + PAGE_SIZE
            if (reset) {
                serverOrderedAlbumsOffset = 0
                hasMoreServerOrderedAlbums = true
                _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            } else {
                _uiState.update { it.copy(isLoadingMore = true) }
            }

            val apiType = if (state.selectedGenre != null) "byGenre" else state.albumSortOrder.apiType
            when (
                val res = libraryRepository.fetchAlbumsByListType(
                    type = apiType,
                    genre = state.selectedGenre,
                    offset = nextOffset,
                    size = PAGE_SIZE,
                )
            ) {
                is ResourceResult.Success -> {
                    val fetched = res.data
                    if (fetched.size < PAGE_SIZE) {
                        hasMoreServerOrderedAlbums = false
                    } else {
                        serverOrderedAlbumsOffset = nextOffset
                    }
                    _uiState.update { current ->
                        val merged = if (reset) {
                            fetched.distinctBy { it.id }
                        } else {
                            (current.serverAlbums.orEmpty() + fetched).distinctBy { it.id }
                        }
                        current.copy(
                            serverAlbums = merged,
                            isRefreshing = false,
                            isLoadingMore = false,
                        )
                    }
                }

                is ResourceResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            isLoadingMore = false,
                            errorMessage = res.error.toDisplayMessage(),
                        )
                    }
                }
            }
        }
    }

    fun onFilterQueryChange(query: String) {
        val trimmed = query.trim()
        _uiState.update { it.copy(filterQuery = query) }
        queryParams.update { it.copy(query = trimmed, limit = PAGE_SIZE) }

        filterSearchJob?.cancel()
        if (trimmed.length >= 2 && _uiState.value.selectedTab != LibraryTab.PLAYLISTS) {
            filterSearchJob = viewModelScope.launch {
                delay(350)
                libraryRepository.searchAndCache(trimmed)
            }
        }
    }

    fun toggleFavoritesOnly() {
        val next = !_uiState.value.favoritesOnly
        _uiState.update { it.copy(favoritesOnly = next) }
        queryParams.update { it.copy(favoritesOnly = next, limit = PAGE_SIZE) }
        if (next) {
            viewModelScope.launch {
                libraryRepository.refreshStarred()
            }
        } else {
            ensureTabLoaded(_uiState.value.selectedTab)
        }
    }

    fun toggleOfflineOnly() {
        val next = !_uiState.value.offlineOnly
        _uiState.update { it.copy(offlineOnly = next) }
        queryParams.update { it.copy(offlineOnly = next, limit = PAGE_SIZE) }
    }

    private fun ensureTabLoaded(tab: LibraryTab) {
        if (!loadedTabs.add(tab)) return
        viewModelScope.launch {
            if (tab == LibraryTab.PLAYLISTS && libraryRepository.countPlaylists() > 0) {
                return@launch
            }
            refreshTab(tab, showSpinner = false)
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || state.isRefreshing) return

        // Server-ordered album mode (Genre filter / Newest / Frequent)
        if (state.selectedTab == LibraryTab.ALBUMS && state.serverAlbums != null) {
            if (hasMoreServerOrderedAlbums) {
                loadServerAlbumsPage(reset = false)
            }
            return
        }

        // Increase SQLite page limit for instant local pagination
        queryParams.update { it.copy(limit = it.limit + PAGE_SIZE) }

        if (state.filterQuery.isNotBlank() || state.favoritesOnly || state.offlineOnly) return

        when (state.selectedTab) {
            LibraryTab.ALBUMS -> {
                if (!hasMoreServerAlbums) return
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoadingMore = true) }
                    val nextOffset = albumServerOffset + PAGE_SIZE
                    when (val res = libraryRepository.refreshAlbums(offset = nextOffset, size = PAGE_SIZE)) {
                        is ResourceResult.Success -> {
                            if (res.data < PAGE_SIZE) hasMoreServerAlbums = false else albumServerOffset = nextOffset
                        }

                        is ResourceResult.Failure -> Unit
                    }
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
            }

            LibraryTab.ARTISTS -> {
                if (!hasMoreServerArtists) return
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoadingMore = true) }
                    val nextOffset = artistServerOffset + PAGE_SIZE
                    when (val res = libraryRepository.refreshArtistsPaged(offset = nextOffset, size = PAGE_SIZE)) {
                        is ResourceResult.Success -> {
                            if (res.data < PAGE_SIZE) hasMoreServerArtists = false else artistServerOffset = nextOffset
                        }

                        is ResourceResult.Failure -> Unit
                    }
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
            }

            LibraryTab.TRACKS -> {
                if (!hasMoreServerTracks) return
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoadingMore = true) }
                    val nextOffset = trackServerOffset + PAGE_SIZE
                    when (val res = libraryRepository.refreshTracksPaged(offset = nextOffset, size = PAGE_SIZE)) {
                        is ResourceResult.Success -> {
                            if (res.data < PAGE_SIZE) hasMoreServerTracks = false else trackServerOffset = nextOffset
                        }

                        is ResourceResult.Failure -> Unit
                    }
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
            }

            LibraryTab.PLAYLISTS -> Unit
        }
    }

    fun playFromTrack(index: Int) {
        val tracks = _uiState.value.filteredTracks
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

    fun toggleTrackStar(track: Track) {
        viewModelScope.launch {
            libraryRepository.toggleTrackStar(track.id, track.isStarred)
        }
    }

    fun createPlaylist(name: String, initialTrackIds: List<String> = emptyList()) {
        viewModelScope.launch {
            when (val res = libraryRepository.createPlaylist(name, initialTrackIds)) {
                is ResourceResult.Success -> Unit
                is ResourceResult.Failure -> _uiState.update {
                    it.copy(errorMessage = res.error.toDisplayMessage())
                }
            }
        }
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

    fun refresh() {
        val state = _uiState.value
        val tab = state.selectedTab
        loadedTabs.add(tab)
        if (tab == LibraryTab.ALBUMS && state.serverAlbums != null) {
            loadServerAlbumsPage(reset = true)
            return
        }
        viewModelScope.launch {
            refreshTab(tab, showSpinner = true)
        }
    }

    private suspend fun refreshTab(tab: LibraryTab, showSpinner: Boolean) {
        if (showSpinner) {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
        }
        val result: ResourceResult<*> = when (tab) {
            LibraryTab.ALBUMS -> {
                albumServerOffset = 0
                hasMoreServerAlbums = true
                if (showSpinner) libraryRepository.refreshStarred()
                libraryRepository.refreshAlbums(offset = 0, size = PAGE_SIZE)
            }

            LibraryTab.ARTISTS -> {
                artistServerOffset = 0
                hasMoreServerArtists = true
                if (showSpinner) libraryRepository.refreshStarred()
                libraryRepository.refreshArtistsPaged(offset = 0, size = PAGE_SIZE)
            }

            LibraryTab.TRACKS -> {
                trackServerOffset = 0
                hasMoreServerTracks = true
                if (showSpinner) libraryRepository.refreshStarred()
                libraryRepository.refreshTracksPaged(offset = 0, size = PAGE_SIZE)
            }

            LibraryTab.PLAYLISTS -> libraryRepository.refreshPlaylists()
        }
        val failure = result as? ResourceResult.Failure
        _uiState.update {
            it.copy(
                isRefreshing = false,
                errorMessage = if (showSpinner) failure?.error?.toDisplayMessage() else it.errorMessage,
            )
        }
    }

    private companion object {
        const val PAGE_SIZE = 100
    }
}
