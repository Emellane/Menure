package com.menure.app.ui.screen.album

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.menure.app.domain.model.DownloadStatus
import com.menure.app.domain.model.Track
import com.menure.app.domain.model.TrackDownloadState
import com.menure.app.ui.components.AddToPlaylistSheet
import com.menure.app.ui.components.CoverArtImage
import com.menure.app.ui.components.DetailSkeleton
import com.menure.app.ui.components.ErrorBanner
import com.menure.app.ui.components.MediaOptionsMenu
import com.menure.app.ui.util.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    onBackClick: () -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    viewModel: AlbumDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val album = uiState.album
    var trackIdsForPlaylist by remember { mutableStateOf<List<String>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TopAppBar(
            title = { },
            navigationIcon = {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            },
            actions = {
                if (album != null) {
                    IconButton(onClick = viewModel::toggleAlbumStar) {
                        Icon(
                            imageVector = if (album.isStarred) {
                                Icons.Default.Favorite
                            } else {
                                Icons.Default.FavoriteBorder
                            },
                            contentDescription = "Favori",
                            tint = if (album.isStarred) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    MediaOptionsMenu(
                        onPlayNext = { viewModel.playNext(uiState.tracks) },
                        onAddToQueue = { viewModel.addToQueue(uiState.tracks) },
                        onGoToArtist = album.artistId?.let { id -> { onArtistClick(id) } },
                        onAddToPlaylist = if (uiState.tracks.isNotEmpty()) {
                            { trackIdsForPlaylist = uiState.tracks.map { it.id } }
                        } else {
                            null
                        },
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
            ),
        )

        if (album == null && uiState.isRefreshing) {
            DetailSkeleton()
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (uiState.errorMessage != null) {
                item(key = "error") {
                    ErrorBanner(
                        message = uiState.errorMessage.orEmpty(),
                        onRetry = viewModel::refresh,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (album != null) {
                item(key = "header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CoverArtImage(
                            coverArtId = album.coverArtId,
                            contentDescription = album.title,
                            sizePx = 600,
                            modifier = Modifier.size(220.dp),
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = album.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = album.artist,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable(enabled = album.artistId != null) {
                                album.artistId?.let(onArtistClick)
                            },
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val metaParts = buildList {
                            album.year?.let { add(it.toString()) }
                            add("${album.songCount} titre${if (album.songCount > 1) "s" else ""}")
                            add(formatDuration(album.durationSeconds))
                        }
                        Text(
                            text = metaParts.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (uiState.tracks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { viewModel.playFromTrack(0) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Lire", fontWeight = FontWeight.SemiBold)
                                }

                                OutlinedButton(
                                    onClick = viewModel::toggleAlbumDownload,
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (uiState.allTracksDownloaded) {
                                            Icons.Default.CheckCircle
                                        } else {
                                            Icons.Default.Download
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (uiState.allTracksDownloaded) "Hors ligne" else "Télécharger",
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }

            itemsIndexed(
                items = uiState.tracks,
                key = { _, track -> track.id },
                contentType = { _, _ -> "album_track" },
            ) { index, track ->
                AlbumTrackRow(
                    track = track,
                    downloadState = uiState.downloads[track.id],
                    artistId = album?.artistId,
                    onClick = { viewModel.playFromTrack(index) },
                    onStarClick = { viewModel.toggleTrackStar(track) },
                    onDownloadClick = { viewModel.toggleTrackDownload(track) },
                    onPlayNext = { viewModel.playNext(listOf(track)) },
                    onAddToQueue = { viewModel.addToQueue(listOf(track)) },
                    onGoToArtist = album?.artistId?.let { id -> { onArtistClick(id) } },
                    onAddToPlaylist = { trackIdsForPlaylist = listOf(track.id) },
                )
            }

            if (uiState.similarAlbums.isNotEmpty()) {
                item(key = "similar_albums") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Text(
                            text = "Albums similaires",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = uiState.similarAlbums,
                                key = { "sim_al_${it.id}" },
                            ) { similar ->
                                Column(
                                    modifier = Modifier
                                        .width(132.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onAlbumClick(similar.id) },
                                ) {
                                    CoverArtImage(
                                        coverArtId = similar.coverArtId,
                                        contentDescription = similar.title,
                                        sizePx = 300,
                                        modifier = Modifier.size(132.dp),
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = similar.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = similar.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    }

    trackIdsForPlaylist?.let { ids ->
        AddToPlaylistSheet(
            playlists = uiState.playlists,
            onSelectPlaylist = { playlistId ->
                viewModel.addTracksToPlaylist(playlistId, ids)
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylistWithTracks(name, ids)
            },
            onDismiss = { trackIdsForPlaylist = null },
        )
    }
}

@Composable
private fun AlbumTrackRow(
    track: Track,
    downloadState: TrackDownloadState?,
    artistId: String?,
    onClick: () -> Unit,
    onStarClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onGoToArtist: (() -> Unit)?,
    onAddToPlaylist: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (track.trackNumber > 0) track.trackNumber.toString() else "—",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(24.dp),
        )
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
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artist.isNotBlank()) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = formatDuration(track.durationSeconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onDownloadClick,
                modifier = Modifier.size(36.dp),
            ) {
                when (downloadState?.status) {
                    DownloadStatus.COMPLETED -> Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Téléchargé",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )

                    DownloadStatus.QUEUED,
                    DownloadStatus.DOWNLOADING,
                    -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    else -> Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Télécharger",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            MediaOptionsMenu(
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onGoToArtist = if (artistId != null) onGoToArtist else null,
                onAddToPlaylist = onAddToPlaylist,
            )
        }
    }
}
