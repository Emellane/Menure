package com.menure.app.ui.screen.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.menure.app.domain.model.Playlist
import com.menure.app.player.PlaybackState
import com.menure.app.ui.components.AddToPlaylistSheet
import com.menure.app.ui.components.CastButton
import com.menure.app.ui.components.CoverArtImage
import com.menure.app.ui.components.ErrorBanner
import com.menure.app.ui.util.formatDuration
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenPlayer(
    playbackState: PlaybackState,
    lyricsState: LyricsUiState,
    playlists: List<Playlist> = emptyList(),
    onLoadLyrics: () -> Unit,
    onAddCurrentTrackToPlaylist: (String) -> Unit = {},
    onCreatePlaylistWithCurrentTrack: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleStar: () -> Unit,
    onArtistClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit = {},
    onSetSleepTimerEndOfTrack: () -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onSetPlaybackSpeed: (Float) -> Unit = {},
    onToggleSkipSilence: () -> Unit = {},
    onDismissError: () -> Unit,
) {
    val track = playbackState.currentTrack ?: return
    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showAddToPlaylistSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showTrackInfoSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }

    var verticalOffset by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(targetValue = verticalOffset, label = "dismissOffset")

    var isScrubbing by remember(track.id) { mutableStateOf(false) }
    var scrubPositionMs by remember(track.id) { mutableFloatStateOf(0f) }

    val displayedPositionMs = if (isScrubbing) {
        scrubPositionMs.toLong()
    } else {
        playbackState.positionMs
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedOffsetY.roundToInt().coerceAtLeast(0)) }
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (verticalOffset > 220f) {
                            onDismiss()
                        }
                        verticalOffset = 0f
                    },
                    onDragCancel = { verticalOffset = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        if (dragAmount > 0f || verticalOffset > 0f) {
                            verticalOffset = (verticalOffset + dragAmount).coerceAtLeast(0f)
                        }
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Fermer le lecteur",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Text(
                    text = track.album.ifBlank { "En cours de lecture" },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                CastButton(modifier = Modifier.size(48.dp))
                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "File d'attente",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            if (playbackState.errorMessage != null) {
                ErrorBanner(
                    message = playbackState.errorMessage,
                    onRetry = onDismissError,
                    actionLabel = "Fermer",
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Cover art with horizontal swipe to skip track & subtle play/pause scale
            var horizontalDragTotal by remember { mutableFloatStateOf(0f) }
            val coverScale by animateFloatAsState(
                targetValue = if (playbackState.isPlaying) 1f else 0.95f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "coverScale",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        scaleX = coverScale
                        scaleY = coverScale
                    }
                    .pointerInput(track.id) {
                        detectHorizontalDragGestures(
                            onDragStart = { horizontalDragTotal = 0f },
                            onDragEnd = {
                                when {
                                    horizontalDragTotal < -120f -> onSkipNext()
                                    horizontalDragTotal > 120f -> onSkipPrevious()
                                }
                                horizontalDragTotal = 0f
                            },
                            onDragCancel = { horizontalDragTotal = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                horizontalDragTotal += dragAmount
                            },
                        )
                    },
            ) {
                CoverArtImage(
                    coverArtId = track.coverArtId,
                    contentDescription = track.title,
                    fallbackQuery = track.album.ifBlank { track.title },
                    fallbackArtist = track.artist,
                    sizePx = 800,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Track info + Favorite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = !track.albumId.isNullOrBlank()) {
                                track.albumId?.let(onAlbumClick)
                            },
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = track.artist.isNotBlank(), onClick = onArtistClick),
                    )
                }
                if (playbackState.hasSleepTimer) {
                    val badgeText = when {
                        playbackState.sleepTimerEndOfTrack -> "Fin"
                        playbackState.sleepTimerRemainingMs != null ->
                            formatDuration(((playbackState.sleepTimerRemainingMs + 999L) / 1000L).toInt())
                        else -> ""
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showSleepTimerSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "Minuteur actif : $badgeText",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                } else {
                    IconButton(onClick = { showSleepTimerSheet = true }) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = "Minuteur de mise en veille",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onToggleStar) {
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
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Audio quality / source badge (clickable for technical details)
            val qualityParts = buildList {
                if (playbackState.isCurrentTrackOffline) add("HORS LIGNE")
                else if (playbackState.isCasting) add("CAST")
                track.suffix?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
                track.bitRate?.takeIf { it > 0 }?.let { add("$it kbps") }
            }
            val badgeLabel = if (qualityParts.isNotEmpty()) {
                qualityParts.joinToString(" • ")
            } else {
                "Infos piste"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showTrackInfoSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Fiche technique",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val isCustomAudio = kotlin.math.abs(playbackState.playbackSpeed - 1.0f) > 0.01f ||
                        playbackState.skipSilenceEnabled
                    val speedText = formatSpeedLabel(playbackState.playbackSpeed) +
                        if (playbackState.skipSilenceEnabled) " • Silences" else ""
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isCustomAudio) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showSpeedSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = "Vitesse de lecture",
                                tint = if (isCustomAudio) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = speedText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isCustomAudio) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isCustomAudio) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onLoadLyrics()
                            showLyricsSheet = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lyrics,
                            contentDescription = "Paroles",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = { showAddToPlaylistSheet = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = "Ajouter à une playlist",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Progress bar
            val maxDuration = playbackState.durationMs.coerceAtLeast(1L).toFloat()
            Slider(
                value = displayedPositionMs.toFloat().coerceIn(0f, maxDuration),
                onValueChange = { value ->
                    isScrubbing = true
                    scrubPositionMs = value
                },
                onValueChangeFinished = {
                    onSeekTo(scrubPositionMs.toLong())
                    isScrubbing = false
                },
                valueRange = 0f..maxDuration,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Progression de la piste" },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatDuration((displayedPositionMs / 1000L).toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatDuration((playbackState.durationMs / 1000L).toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Transport controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Aléatoire",
                        tint = if (playbackState.shuffleEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Précédent",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onTogglePlayPause),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) {
                                Icons.Default.Pause
                            } else {
                                Icons.Default.PlayArrow
                            },
                            contentDescription = if (playbackState.isPlaying) "Pause" else "Lecture",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Suivant",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                }

                IconButton(onClick = onCycleRepeat) {
                    val repeatIcon = if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) {
                        Icons.Default.RepeatOne
                    } else {
                        Icons.Default.Repeat
                    }
                    Icon(
                        imageVector = repeatIcon,
                        contentDescription = "Répéter",
                        tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showLyricsSheet) {
        LaunchedEffect(track.id) {
            onLoadLyrics()
        }
        LyricsSheet(
            trackTitle = track.title,
            lyricsState = lyricsState,
            positionMs = playbackState.positionMs,
            onSeekTo = onSeekTo,
            onDismiss = { showLyricsSheet = false },
        )
    }

    if (showAddToPlaylistSheet) {
        AddToPlaylistSheet(
            playlists = playlists,
            onSelectPlaylist = onAddCurrentTrackToPlaylist,
            onCreateAndAdd = onCreatePlaylistWithCurrentTrack,
            onDismiss = { showAddToPlaylistSheet = false },
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            remainingMs = playbackState.sleepTimerRemainingMs,
            endOfTrack = playbackState.sleepTimerEndOfTrack,
            onSelectMinutes = { minutes ->
                onSetSleepTimerMinutes(minutes)
                showSleepTimerSheet = false
            },
            onSelectEndOfTrack = {
                onSetSleepTimerEndOfTrack()
                showSleepTimerSheet = false
            },
            onCancelTimer = {
                onCancelSleepTimer()
                showSleepTimerSheet = false
            },
            onDismiss = { showSleepTimerSheet = false },
        )
    }

    if (showTrackInfoSheet) {
        TrackInfoSheet(
            track = track,
            isOffline = playbackState.isCurrentTrackOffline,
            isCasting = playbackState.isCasting,
            castDeviceName = playbackState.castDeviceName,
            onDismiss = { showTrackInfoSheet = false },
        )
    }

    if (showSpeedSheet) {
        PlaybackSpeedSheet(
            currentSpeed = playbackState.playbackSpeed,
            skipSilenceEnabled = playbackState.skipSilenceEnabled,
            isCasting = playbackState.isCasting,
            onSelectSpeed = onSetPlaybackSpeed,
            onToggleSkipSilence = onToggleSkipSilence,
            onDismiss = { showSpeedSheet = false },
        )
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        ) {
            val queueListState = rememberLazyListState(
                initialFirstVisibleItemIndex = playbackState.currentIndex.coerceAtLeast(0),
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "File d'attente (${playbackState.queue.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (playbackState.queue.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                showQueueSheet = false
                                onClearQueue()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Vider",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                LazyColumn(
                    state = queueListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp),
                ) {
                    itemsIndexed(
                        items = playbackState.queue,
                        key = { index, item -> "${index}_${item.id}" },
                    ) { index, item ->
                        val isCurrent = index == playbackState.currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectQueueIndex(index)
                                    showQueueSheet = false
                                }
                                .background(
                                    if (isCurrent) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                )
                                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverArtImage(
                                coverArtId = item.coverArtId,
                                contentDescription = item.title,
                                sizePx = 120,
                                modifier = Modifier.size(40.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${item.artist} • ${formatDuration(item.durationSeconds)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onMoveQueueItem(index, index - 1) },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Monter",
                                    tint = if (index > 0) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = { onMoveQueueItem(index, index + 1) },
                                enabled = index < playbackState.queue.lastIndex,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Descendre",
                                    tint = if (index < playbackState.queue.lastIndex) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = { onRemoveQueueItem(index) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Retirer",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerSheet(
    remainingMs: Long?,
    endOfTrack: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = listOf(15, 30, 45, 60)
    val isActive = remainingMs != null || endOfTrack

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Minuteur de mise en veille",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (isActive) {
                        val subtitle = when {
                            endOfTrack -> "Arrêt à la fin de la piste"
                            remainingMs != null -> "Arrêt dans ${formatDuration(((remainingMs + 999L) / 1000L).toInt())}"
                            else -> ""
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (isActive) {
                    TextButton(onClick = onCancelTimer) {
                        Text(
                            text = "Désactiver",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            presets.forEach { minutes ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectMinutes(minutes) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "$minutes minutes",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSelectEndOfTrack)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Fin de la piste",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (endOfTrack) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (endOfTrack) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Sélectionné",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackInfoSheet(
    track: com.menure.app.domain.model.Track,
    isOffline: Boolean,
    isCasting: Boolean,
    castDeviceName: String?,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Fiche technique",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(2.dp))
            TrackInfoRow("Titre", track.title.ifBlank { "—" })
            TrackInfoRow("Artiste", track.artist.ifBlank { "—" })
            TrackInfoRow("Album", track.album.ifBlank { "—" })
            TrackInfoRow(
                "Source",
                when {
                    isCasting -> "Cast • ${castDeviceName ?: "Appareil externe"}"
                    isOffline -> "Stockage local (Hors ligne)"
                    else -> "Streaming Navidrome"
                },
            )
            TrackInfoRow("Format", track.suffix?.uppercase()?.ifBlank { "—" } ?: "—")
            TrackInfoRow("Débit", track.bitRate?.takeIf { it > 0 }?.let { "$it kbps" } ?: "—")
            TrackInfoRow("Durée", formatDuration(track.durationSeconds))
            if (track.trackNumber > 0) {
                val discSuffix = if (track.discNumber > 1) " • Disque ${track.discNumber}" else ""
                TrackInfoRow("Piste", "#${track.trackNumber}$discSuffix")
            }
            if (track.replayGainTrackDb != null || track.replayGainAlbumDb != null) {
                val rg = buildList {
                    track.replayGainTrackDb?.let { add("Piste ${"%.1f".format(it)} dB") }
                    track.replayGainAlbumDb?.let { add("Album ${"%.1f".format(it)} dB") }
                }.joinToString(" • ")
                TrackInfoRow("ReplayGain", rg)
            }
        }
    }
}

@Composable
private fun TrackInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatSpeedLabel(speed: Float): String {
    val rounded = (speed * 100f).roundToInt() / 100f
    return when {
        rounded % 1f == 0f -> "${rounded.toInt()}×"
        (rounded * 10f) % 1f == 0f -> "${"%.1f".format(rounded)}×"
        else -> "${"%.2f".format(rounded)}×"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackSpeedSheet(
    currentSpeed: Float,
    skipSilenceEnabled: Boolean,
    isCasting: Boolean,
    onSelectSpeed: (Float) -> Unit,
    onToggleSkipSilence: () -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Vitesse & Silences",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (kotlin.math.abs(currentSpeed - 1.0f) > 0.01f) {
                    TextButton(onClick = { onSelectSpeed(1.0f) }) {
                        Text(
                            text = "Réinitialiser",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (isCasting) {
                Text(
                    text = "La vitesse et le saut des silences s'appliquent uniquement en lecture locale.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                presets.forEach { preset ->
                    val selected = kotlin.math.abs(currentSpeed - preset) < 0.03f
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isCasting) { onSelectSpeed(preset) },
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = formatSpeedLabel(preset),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Slider(
                value = currentSpeed.coerceIn(0.5f, 2.0f),
                onValueChange = { raw ->
                    val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0.5f, 2.0f)
                    onSelectSpeed(snapped)
                },
                enabled = !isCasting,
                valueRange = 0.5f..2.0f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Vitesse de lecture : ${formatSpeedLabel(currentSpeed)}" },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isCasting, onClick = onToggleSkipSilence)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ignorer les silences",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Coupe automatiquement les passages silencieux",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = skipSilenceEnabled,
                    onCheckedChange = { onToggleSkipSilence() },
                    enabled = !isCasting,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }
    }
}
