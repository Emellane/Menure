package com.menure.app.data.mapper

import com.menure.app.data.local.entity.AlbumEntity
import com.menure.app.data.local.entity.ArtistEntity
import com.menure.app.data.local.entity.PlaylistEntity
import com.menure.app.data.local.entity.TrackEntity
import com.menure.app.data.remote.dto.AlbumDetailDto
import com.menure.app.data.remote.dto.AlbumDto
import com.menure.app.data.remote.dto.ArtistDetailDto
import com.menure.app.data.remote.dto.ArtistDto
import com.menure.app.data.remote.dto.PlaylistDetailDto
import com.menure.app.data.remote.dto.PlaylistDto
import com.menure.app.data.remote.dto.SongDto
import com.menure.app.domain.model.Album
import com.menure.app.domain.model.Artist
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.Track

fun ArtistDto.toEntity(): ArtistEntity = ArtistEntity(
    id = id,
    name = name,
    albumCount = albumCount,
    coverArtId = coverArt,
    isStarred = starred != null,
)

fun ArtistDetailDto.toEntity(): ArtistEntity = ArtistEntity(
    id = id,
    name = name,
    albumCount = albumCount,
    coverArtId = coverArt,
    isStarred = starred != null,
)

fun ArtistEntity.toDomain(): Artist = Artist(
    id = id,
    name = name,
    albumCount = albumCount,
    coverArtId = coverArtId,
    isStarred = isStarred,
)

fun AlbumDto.toEntity(): AlbumEntity = AlbumEntity(
    id = id,
    title = name,
    artist = artist,
    artistId = artistId,
    year = year,
    songCount = songCount,
    durationSeconds = duration,
    coverArtId = coverArt,
    isStarred = starred != null,
    releaseTypesRaw = releaseTypes.joinToString(","),
    isCompilation = isCompilation,
)

fun AlbumDetailDto.toEntity(): AlbumEntity = AlbumEntity(
    id = id,
    title = name,
    artist = artist,
    artistId = artistId,
    year = year,
    songCount = songCount,
    durationSeconds = duration,
    coverArtId = coverArt,
    isStarred = starred != null,
    releaseTypesRaw = releaseTypes.joinToString(","),
    isCompilation = isCompilation,
)

fun AlbumEntity.toDomain(): Album = Album(
    id = id,
    title = title,
    artist = artist,
    artistId = artistId,
    year = year,
    songCount = songCount,
    durationSeconds = durationSeconds,
    coverArtId = coverArtId,
    isStarred = isStarred,
    releaseTypes = releaseTypesRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() },
    isCompilation = isCompilation,
)

fun SongDto.toEntity(): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    trackNumber = track,
    discNumber = discNumber,
    durationSeconds = duration,
    bitRate = bitRate,
    suffix = suffix,
    coverArtId = coverArt,
    isStarred = starred != null,
    replayGainTrackDb = replayGain?.trackGain,
    replayGainAlbumDb = replayGain?.albumGain,
)

fun TrackEntity.toDomain(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    trackNumber = trackNumber,
    discNumber = discNumber,
    durationSeconds = durationSeconds,
    bitRate = bitRate,
    suffix = suffix,
    coverArtId = coverArtId,
    isStarred = isStarred,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
)

fun PlaylistDto.toEntity(): PlaylistEntity = PlaylistEntity(
    id = id,
    name = name,
    songCount = songCount,
    durationSeconds = duration,
    coverArtId = coverArt,
    comment = comment,
)

fun PlaylistDetailDto.toEntity(): PlaylistEntity = PlaylistEntity(
    id = id,
    name = name,
    songCount = songCount,
    durationSeconds = duration,
    coverArtId = coverArt,
    comment = comment,
)

fun PlaylistEntity.toDomain(): Playlist = Playlist(
    id = id,
    name = name,
    songCount = songCount,
    durationSeconds = durationSeconds,
    coverArtId = coverArtId,
    comment = comment,
)
