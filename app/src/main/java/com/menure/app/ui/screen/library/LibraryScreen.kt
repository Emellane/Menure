package com.menure.app.ui.screen.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.menure.app.domain.model.Album
import com.menure.app.domain.model.AlbumSortOrder
import com.menure.app.domain.model.Artist
import com.menure.app.domain.model.Genre
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.Track
import com.menure.app.ui.components.AddToPlaylistSheet
import com.menure.app.ui.components.CoverArtImage
import com.menure.app.ui.components.ErrorBanner
import com.menure.app.ui.components.GridSkeleton
import com.menure.app.ui.components.MediaOptionsMenu
import com.menure.app.ui.components.TrackListSkeleton
import com.menure.app.ui.util.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var trackForPlaylist by remember { mutableStateOf<Track?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showGenreSheet by remember { mutableStateOf(false) }

    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Bibliothèque",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = uiState.favoritesOnly,
                    onClick = viewModel::toggleFavoritesOnly,
                    label = {
                        Text(
                            text = "Favoris",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = chipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = uiState.favoritesOnly,
                        borderColor = MaterialTheme.colorScheme.outline,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                )
                FilterChip(
                    selected = uiState.offlineOnly,
                    onClick = viewModel::toggleOfflineOnly,
                    label = {
                        Text(
                            text = "Hors ligne",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.DownloadDone,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = chipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = uiState.offlineOnly,
                        borderColor = MaterialTheme.colorScheme.outline,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibraryTab.entries.forEach { tab ->
                val selected = uiState.selectedTab == tab
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectTab(tab) },
                    label = {
                        Text(
                            text = tab.label,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = chipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outline,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }

        OutlinedTextField(
            value = uiState.filterQuery,
            onValueChange = viewModel::onFilterQueryChange,
            placeholder = {
                Text(
                    text = "Filtrer ${uiState.selectedTab.label.lowercase()}…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = {
                if (uiState.filterQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onFilterQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Effacer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        if (uiState.selectedTab == LibraryTab.ALBUMS) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    val isCustomSort = uiState.albumSortOrder != AlbumSortOrder.TITLE_ASC && uiState.selectedGenre == null
                    FilterChip(
                        selected = isCustomSort,
                        onClick = { showSortMenu = true },
                        label = {
                            Text(
                                text = "Tri : ${uiState.albumSortOrder.label}",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = chipColors,
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isCustomSort,
                            borderColor = MaterialTheme.colorScheme.outline,
                            selectedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AlbumSortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = order.label,
                                        fontWeight = if (uiState.albumSortOrder == order) FontWeight.Bold else FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                },
                                onClick = {
                                    showSortMenu = false
                                    viewModel.selectAlbumSort(order)
                                },
                            )
                        }
                    }
                }

                FilterChip(
                    selected = uiState.selectedGenre != null,
                    onClick = {
                        viewModel.loadGenresIfNeeded()
                        showGenreSheet = true
                    },
                    label = {
                        Text(
                            text = uiState.selectedGenre ?: "Genre : Tous",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    },
                    trailingIcon = if (uiState.selectedGenre != null) {
                        {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Effacer le genre",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { viewModel.selectGenre(null) },
                            )
                        }
                    } else {
                        null
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = chipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = uiState.selectedGenre != null,
                        borderColor = MaterialTheme.colorScheme.outline,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }

        if (uiState.errorMessage != null) {
            ErrorBanner(
                message = uiState.errorMessage.orEmpty(),
                onRetry = viewModel::refresh,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        val hasFilter = uiState.favoritesOnly ||
            uiState.offlineOnly ||
            uiState.filterQuery.isNotBlank() ||
            uiState.selectedGenre != null

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when (uiState.selectedTab) {
                LibraryTab.ALBUMS -> AlbumsGrid(
                    albums = uiState.filteredAlbums,
                    offlineAlbumIds = uiState.offlineAlbumIds,
                    isLoading = uiState.isRefreshing,
                    isLoadingMore = uiState.isLoadingMore,
                    hasActiveFilter = hasFilter,
                    onLoadMore = viewModel::loadMore,
                    onAlbumClick = onAlbumClick,
                )

                LibraryTab.ARTISTS -> ArtistsGrid(
                    artists = uiState.filteredArtists,
                    offlineArtistIds = uiState.offlineArtistIds,
                    isLoading = uiState.isRefreshing,
                    isLoadingMore = uiState.isLoadingMore,
                    hasActiveFilter = hasFilter,
                    onLoadMore = viewModel::loadMore,
                    onArtistClick = onArtistClick,
                )

                LibraryTab.TRACKS -> TracksList(
                    tracks = uiState.filteredTracks,
                    downloadedTrackIds = uiState.downloadedTrackIds,
                    isLoading = uiState.isRefreshing,
                    isLoadingMore = uiState.isLoadingMore,
                    hasActiveFilter = hasFilter,
                    onLoadMore = viewModel::loadMore,
                    onTrackClick = { index -> viewModel.playFromTrack(index) },
                    onStarClick = viewModel::toggleTrackStar,
                    onPlayNext = viewModel::playNext,
                    onAddToQueue = viewModel::addToQueue,
                    onAddToPlaylist = { track -> trackForPlaylist = track },
                )

                LibraryTab.PLAYLISTS -> PlaylistsList(
                    playlists = uiState.playlists,
                    isLoading = uiState.isRefreshing,
                    hasActiveFilter = hasFilter,
                    onLoadMore = viewModel::loadMore,
                    onCreatePlaylistClick = { showCreatePlaylistDialog = true },
                    onPlaylistClick = onPlaylistClick,
                )
            }
        }
    }

    if (showCreatePlaylistDialog) {
        var playlistName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
            title = {
                Text(
                    text = "Nouvelle playlist",
                    color = MaterialTheme.colorScheme.onBackground,
                )
            },
            text = {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    placeholder = { Text("Nom de la playlist") },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = playlistName.trim()
                        if (trimmed.isNotEmpty()) {
                            viewModel.createPlaylist(trimmed)
                            showCreatePlaylistDialog = false
                        }
                    },
                ) {
                    Text("Créer", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text("Annuler", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    trackForPlaylist?.let { selectedTrack ->
        AddToPlaylistSheet(
            playlists = uiState.allPlaylists,
            onSelectPlaylist = { playlistId ->
                viewModel.addTrackToPlaylist(playlistId, selectedTrack.id)
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylist(name, initialTrackIds = listOf(selectedTrack.id))
            },
            onDismiss = { trackForPlaylist = null },
        )
    }

    if (showGenreSheet) {
        GenrePickerSheet(
            genres = uiState.genres,
            selectedGenre = uiState.selectedGenre,
            onSelectGenre = { genre ->
                viewModel.selectGenre(genre)
                showGenreSheet = false
            },
            onDismiss = { showGenreSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenrePickerSheet(
    genres: List<Genre>,
    selectedGenre: String?,
    onSelectGenre: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(genres, search) {
        val q = search.trim()
        if (q.isEmpty()) genres else genres.filter { it.name.contains(q, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Filtrer par genre",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Rechercher un genre…", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedTextColor = MaterialTheme.colorScheme.onBackground,
                    unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                    cursorColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
            ) {
                item(key = "all_genres") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectGenre(null) }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Tous les genres",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selectedGenre == null) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
                items(items = filtered, key = { it.name }) { genre ->
                    val isSelected = selectedGenre == genre.name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectGenre(genre.name) }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = genre.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${genre.albumCount} albums",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverBadges(
    isStarred: Boolean,
    isOffline: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!isStarred && !isOffline) return
    Row(
        modifier = modifier
            .padding(6.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 5.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isStarred) {
            Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = "Favori",
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
        if (isOffline) {
            Icon(
                imageVector = Icons.Default.DownloadDone,
                contentDescription = "Hors ligne",
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
private fun AlbumsGrid(
    albums: List<Album>,
    offlineAlbumIds: Set<String>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasActiveFilter: Boolean,
    onLoadMore: () -> Unit,
    onAlbumClick: (String) -> Unit,
) {
    if (albums.isEmpty() && isLoading) {
        GridSkeleton()
        return
    }
    if (albums.isEmpty() && hasActiveFilter) {
        EmptyFilteredState()
        return
    }

    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total >= 20 && lastVisible >= total - 10
        }
    }
    LaunchedEffect(shouldLoadMore, albums.size) {
        if (shouldLoadMore) onLoadMore()
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(
            items = albums,
            key = { it.id },
            contentType = { "album_card" },
        ) { album ->
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAlbumClick(album.id) },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                ) {
                    CoverArtImage(
                        coverArtId = album.coverArtId,
                        contentDescription = album.title,
                        modifier = Modifier.fillMaxSize(),
                    )
                    CoverBadges(
                        isStarred = album.isStarred,
                        isOffline = album.id in offlineAlbumIds,
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isLoadingMore) {
            item(span = { GridItemSpan(2) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistsGrid(
    artists: List<Artist>,
    offlineArtistIds: Set<String>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasActiveFilter: Boolean,
    onLoadMore: () -> Unit,
    onArtistClick: (String) -> Unit,
) {
    if (artists.isEmpty() && isLoading) {
        GridSkeleton()
        return
    }
    if (artists.isEmpty() && hasActiveFilter) {
        EmptyFilteredState()
        return
    }

    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total >= 20 && lastVisible >= total - 10
        }
    }
    LaunchedEffect(shouldLoadMore, artists.size) {
        if (shouldLoadMore) onLoadMore()
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(
            items = artists,
            key = { it.id },
            contentType = { "artist_card" },
        ) { artist ->
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onArtistClick(artist.id) },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                ) {
                    CoverArtImage(
                        coverArtId = artist.coverArtId,
                        contentDescription = artist.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                    CoverBadges(
                        isStarred = artist.isStarred,
                        isOffline = artist.id in offlineArtistIds,
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${artist.albumCount} album${if (artist.albumCount > 1) "s" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isLoadingMore) {
            item(span = { GridItemSpan(2) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TracksList(
    tracks: List<Track>,
    downloadedTrackIds: Set<String>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasActiveFilter: Boolean,
    onLoadMore: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onStarClick: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    if (tracks.isEmpty() && isLoading) {
        TrackListSkeleton()
        return
    }
    if (tracks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (hasActiveFilter) {
                    "Aucun titre ne correspond aux filtres sélectionnés."
                } else {
                    "Aucun titre chargé. Tire vers le bas pour actualiser."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total >= 20 && lastVisible >= total - 15
        }
    }
    LaunchedEffect(shouldLoadMore, tracks.size) {
        if (shouldLoadMore) onLoadMore()
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(
            items = tracks,
            key = { _, track -> track.id },
            contentType = { _, _ -> "track_row" },
        ) { index, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTrackClick(index) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArtImage(
                    coverArtId = track.coverArtId,
                    contentDescription = track.title,
                    sizePx = 150,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { onStarClick(track) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (track.isStarred) {
                            Icons.Default.Favorite
                        } else {
                            Icons.Default.FavoriteBorder
                        },
                        contentDescription = if (track.isStarred) "Retirer des favoris" else "Ajouter aux favoris",
                        tint = if (track.isStarred) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (track.id in downloadedTrackIds) {
                    Icon(
                        imageVector = Icons.Default.DownloadDone,
                        contentDescription = "Hors ligne",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(14.dp),
                    )
                }
                Text(
                    text = formatDuration(track.durationSeconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MediaOptionsMenu(
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                )
            }
        }
        if (isLoadingMore) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistsList(
    playlists: List<Playlist>,
    isLoading: Boolean,
    hasActiveFilter: Boolean,
    onLoadMore: () -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onPlaylistClick: (String) -> Unit,
) {
    if (playlists.isEmpty() && isLoading) {
        TrackListSkeleton()
        return
    }
    if (playlists.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = if (hasActiveFilter) {
                    "Aucune playlist ne correspond au filtre."
                } else {
                    "Aucune playlist trouvée."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hasActiveFilter) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onCreatePlaylistClick,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nouvelle playlist", color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
        return
    }

    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total >= 20 && lastVisible >= total - 15
        }
    }
    LaunchedEffect(shouldLoadMore, playlists.size) {
        if (shouldLoadMore) onLoadMore()
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "create_playlist_action") {
            OutlinedButton(
                onClick = onCreatePlaylistClick,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Nouvelle playlist", color = MaterialTheme.colorScheme.onBackground)
            }
        }
        items(
            items = playlists,
            key = { it.id },
            contentType = { "playlist_row" },
        ) { playlist ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlaylistClick(playlist.id) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArtImage(
                    coverArtId = playlist.coverArtId,
                    contentDescription = playlist.name,
                    sizePx = 150,
                    modifier = Modifier.size(52.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${playlist.songCount} titres • ${formatDuration(playlist.durationSeconds)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyFilteredState() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Aucun élément pour ces filtres.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
