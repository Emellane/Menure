package com.menure.app.ui.screen.artist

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.menure.app.domain.model.Artist
import com.menure.app.domain.model.ArtistReleaseTab
import com.menure.app.domain.model.Track
import com.menure.app.ui.components.AddToPlaylistSheet
import com.menure.app.ui.components.CoverArtImage
import com.menure.app.ui.components.ErrorBanner
import com.menure.app.ui.components.GridSkeleton
import com.menure.app.ui.components.MediaOptionsMenu
import com.menure.app.ui.util.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    onBackClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    viewModel: ArtistDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var trackForPlaylist by remember { mutableStateOf<Track?>(null) }
    val grouped = remember(uiState.albums, uiState.appearances, viewModel.artistId) {
        uiState.albumsByTab(viewModel.artistId)
    }
    val availableTabs = remember(grouped, uiState.favoriteTracks) {
        uiState.availableTabs(viewModel.artistId)
    }
    val displayedAlbums = grouped[uiState.selectedTab].orEmpty()

    if (uiState.artist == null && uiState.isRefreshing) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            GridSkeleton()
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Haut : grande image artiste + nom + nombre d'albums & titres + boutons Tout lire / Aléatoire
        item(span = { GridItemSpan(2) }, key = "hero_header") {
            ArtistHeroHeader(
                artist = uiState.artist,
                heroImageUrl = uiState.heroImageUrl,
                fallbackCoverArtId = uiState.artist?.coverArtId ?: uiState.latestRelease?.coverArtId,
                albumCount = uiState.albums.size,
                totalSongs = uiState.totalSongCount,
                isStartingPlayback = uiState.isStartingPlayback,
                isStartingRadio = uiState.isStartingRadio,
                hasAlbums = uiState.albums.isNotEmpty() ||
                    uiState.appearances.isNotEmpty() ||
                    uiState.favoriteTracks.isNotEmpty(),
                onBackClick = onBackClick,
                onToggleStar = viewModel::toggleArtistStar,
                onPlayAll = { viewModel.playAllTracks(shuffle = false) },
                onShuffleAll = { viewModel.playAllTracks(shuffle = true) },
                onStartRadio = viewModel::startArtistRadio,
                onHeroImageError = viewModel::onHeroImageLoadFailed,
            )
        }

        if (availableTabs.isNotEmpty()) {
            item(span = { GridItemSpan(2) }, key = "release_tabs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    availableTabs.forEach { tab ->
                        val count = if (tab == ArtistReleaseTab.FAVORITES) {
                            uiState.favoriteTracks.size
                        } else {
                            grouped[tab]?.size ?: 0
                        }
                        val selected = uiState.selectedTab == tab
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            label = {
                                Text(
                                    text = "${tab.label} ($count)",
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            leadingIcon = if (tab == ArtistReleaseTab.FAVORITES) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outline,
                                selectedBorderColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        }

        if (uiState.errorMessage != null) {
            item(span = { GridItemSpan(2) }, key = "error_banner") {
                ErrorBanner(
                    message = uiState.errorMessage.orEmpty(),
                    onRetry = viewModel::refresh,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        if (uiState.selectedTab == ArtistReleaseTab.FAVORITES) {
            itemsIndexed(
                items = uiState.favoriteTracks,
                key = { _, track -> "fav_${track.id}" },
                span = { _, _ -> GridItemSpan(2) },
            ) { index, track ->
                ArtistFavoriteTrackRow(
                    track = track,
                    onClick = { viewModel.playFavoriteTrackAt(index) },
                    onStarClick = { viewModel.toggleTrackStar(track) },
                    onPlayNext = { viewModel.playNext(track) },
                    onAddToQueue = { viewModel.addToQueue(track) },
                    onAddToPlaylist = { trackForPlaylist = track },
                )
            }
        } else {
            itemsIndexed(
                items = displayedAlbums,
                key = { _, album -> "${uiState.selectedTab}_${album.id}" },
                contentType = { _, _ -> "artist_album" },
            ) { index, album ->
                Column(
                    modifier = Modifier
                        .padding(
                            start = if (index % 2 == 0) 16.dp else 0.dp,
                            end = if (index % 2 == 1) 16.dp else 0.dp,
                        )
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onAlbumClick(album.id) },
                ) {
                    CoverArtImage(
                        coverArtId = album.coverArtId,
                        contentDescription = album.title,
                        fallbackArtist = album.artist.ifBlank { uiState.artist?.name },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = buildList {
                        album.year?.let { add(it.toString()) }
                        if (uiState.selectedTab == ArtistReleaseTab.APPEARANCES && album.artist.isNotBlank()) {
                            add(album.artist)
                        } else if (album.songCount > 0) {
                            add("${album.songCount} titre${if (album.songCount > 1) "s" else ""}")
                        }
                    }.joinToString(" • ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (uiState.similarArtists.isNotEmpty()) {
            item(span = { GridItemSpan(2) }, key = "similar_artists") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = "Artistes similaires",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = uiState.similarArtists,
                            key = { "sim_${it.id}" },
                        ) { similar ->
                            Column(
                                modifier = Modifier
                                    .width(104.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onArtistClick(similar.id) },
                            ) {
                                CoverArtImage(
                                    coverArtId = similar.coverArtId,
                                    contentDescription = similar.name,
                                    sizePx = 250,
                                    modifier = Modifier.size(104.dp),
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = similar.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    trackForPlaylist?.let { selectedTrack ->
        AddToPlaylistSheet(
            playlists = uiState.playlists,
            onSelectPlaylist = { playlistId ->
                viewModel.addTrackToPlaylist(playlistId, selectedTrack.id)
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylistWithTrack(name, selectedTrack.id)
            },
            onDismiss = { trackForPlaylist = null },
        )
    }
}

@Composable
private fun ArtistHeroHeader(
    artist: Artist?,
    heroImageUrl: String?,
    fallbackCoverArtId: String?,
    albumCount: Int,
    totalSongs: Int,
    isStartingPlayback: Boolean,
    isStartingRadio: Boolean,
    hasAlbums: Boolean,
    onBackClick: () -> Unit,
    onToggleStar: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onStartRadio: () -> Unit,
    onHeroImageError: () -> Unit,
) {
    val bgColor = MaterialTheme.colorScheme.background
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp),
        ) {
            CoverArtImage(
                coverArtId = fallbackCoverArtId,
                contentDescription = artist?.name,
                sizePx = 800,
                modifier = Modifier.fillMaxSize(),
            )
            if (!heroImageUrl.isNullOrBlank()) {
                var heroUrlFailed by remember(heroImageUrl) { mutableStateOf(false) }
                if (!heroUrlFailed) {
                    val context = LocalContext.current
                    val req = remember(heroImageUrl) {
                        ImageRequest.Builder(context)
                            .data(heroImageUrl)
                            .crossfade(250)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = artist?.name,
                        contentScale = ContentScale.Crop,
                        onError = {
                            heroUrlFailed = true
                            onHeroImageError()
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.50f),
                                0.45f to Color.Black.copy(alpha = 0.35f),
                                0.82f to bgColor.copy(alpha = 0.88f),
                                1.0f to bgColor,
                            ),
                        ),
                    ),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f)),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = Color.White,
                    )
                }

                if (artist != null) {
                    IconButton(
                        onClick = onToggleStar,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)),
                    ) {
                        Icon(
                            imageVector = if (artist.isStarred) {
                                Icons.Default.Favorite
                            } else {
                                Icons.Default.FavoriteBorder
                            },
                            contentDescription = if (artist.isStarred) {
                                "Retirer des favoris"
                            } else {
                                "Ajouter aux favoris"
                            },
                            tint = if (artist.isStarred) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White
                            },
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = artist?.name.orEmpty(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaParts = buildList {
                    if (albumCount > 0) add("$albumCount album${if (albumCount > 1) "s" else ""}")
                    if (totalSongs > 0) add("$totalSongs titre${if (totalSongs > 1) "s" else ""}")
                }
                if (metaParts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (hasAlbums) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onPlayAll,
                    enabled = !isStartingPlayback,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isStartingPlayback) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Tout lire",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onShuffleAll,
                    enabled = !isStartingPlayback,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Aléatoire",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                OutlinedButton(
                    onClick = onStartRadio,
                    enabled = !isStartingRadio && !isStartingPlayback,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    if (isStartingRadio) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Radio,
                            contentDescription = "Radio artiste",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Radio",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistFavoriteTrackRow(
    track: Track,
    onClick: () -> Unit,
    onStarClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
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
                text = buildList {
                    if (track.album.isNotBlank()) add(track.album)
                    add(formatDuration(track.durationSeconds))
                }.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = onStarClick,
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
        MediaOptionsMenu(
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
        )
    }
}
