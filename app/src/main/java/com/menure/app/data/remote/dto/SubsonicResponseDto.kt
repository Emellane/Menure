package com.menure.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SubsonicEnvelope(
    @SerialName("subsonic-response")
    val response: SubsonicResponseBody,
)

@Serializable
data class SubsonicResponseBody(
    val status: String,
    val version: String,
    val type: String? = null,
    val serverVersion: String? = null,
    val openSubsonic: Boolean = false,
    val error: SubsonicErrorDto? = null,
    val artists: ArtistsIndexesDto? = null,
    val artist: ArtistDetailDto? = null,
    val albumList2: AlbumList2Dto? = null,
    val album: AlbumDetailDto? = null,
    val searchResult3: SearchResult3Dto? = null,
    val playlists: PlaylistsDto? = null,
    val playlist: PlaylistDetailDto? = null,
    val lyricsList: LyricsListDto? = null,
    val lyrics: PlainLyricsDto? = null,
    val artistInfo2: ArtistInfo2Dto? = null,
    val topSongs: TopSongsDto? = null,
    val similarSongs2: SimilarSongs2Dto? = null,
    val starred2: Starred2Dto? = null,
    val genres: GenresDto? = null,
    val randomSongs: RandomSongsDto? = null,
) {
    val isOk: Boolean get() = status.equals("ok", ignoreCase = true)
}

@Serializable
data class SubsonicErrorDto(
    val code: Int,
    val message: String,
)

@Serializable
data class ArtistsIndexesDto(
    val index: List<ArtistIndexDto> = emptyList(),
)

@Serializable
data class ArtistIndexDto(
    val name: String,
    val artist: List<ArtistDto> = emptyList(),
)

@Serializable
data class ArtistDto(
    val id: String,
    val name: String,
    val albumCount: Int = 0,
    val coverArt: String? = null,
    val starred: String? = null,
)

@Serializable
data class ArtistDetailDto(
    val id: String,
    val name: String,
    val albumCount: Int = 0,
    val coverArt: String? = null,
    val starred: String? = null,
    val album: List<AlbumDto> = emptyList(),
)

@Serializable
data class AlbumList2Dto(
    val album: List<AlbumDto> = emptyList(),
)

@Serializable
data class AlbumDto(
    val id: String,
    val name: String,
    val artist: String = "",
    val artistId: String? = null,
    val year: Int? = null,
    val songCount: Int = 0,
    val duration: Int = 0,
    val coverArt: String? = null,
    val starred: String? = null,
    val releaseTypes: List<String> = emptyList(),
    val isCompilation: Boolean = false,
)

@Serializable
data class AlbumDetailDto(
    val id: String,
    val name: String,
    val artist: String = "",
    val artistId: String? = null,
    val year: Int? = null,
    val songCount: Int = 0,
    val duration: Int = 0,
    val coverArt: String? = null,
    val starred: String? = null,
    val releaseTypes: List<String> = emptyList(),
    val isCompilation: Boolean = false,
    val song: List<SongDto> = emptyList(),
)

@Serializable
data class SongDto(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val albumId: String? = null,
    val track: Int = 0,
    val discNumber: Int = 1,
    val duration: Int = 0,
    val bitRate: Int? = null,
    val suffix: String? = null,
    val coverArt: String? = null,
    val starred: String? = null,
    val playCount: Int? = null,
    val replayGain: ReplayGainDto? = null,
)

@Serializable
data class ReplayGainDto(
    val trackGain: Float? = null,
    val albumGain: Float? = null,
    val trackPeak: Float? = null,
    val albumPeak: Float? = null,
)

@Serializable
data class SearchResult3Dto(
    val artist: List<ArtistDto> = emptyList(),
    val album: List<AlbumDto> = emptyList(),
    val song: List<SongDto> = emptyList(),
)

@Serializable
data class PlaylistsDto(
    val playlist: List<PlaylistDto> = emptyList(),
)

@Serializable
data class PlaylistDto(
    val id: String,
    val name: String,
    val songCount: Int = 0,
    val duration: Int = 0,
    val coverArt: String? = null,
    val comment: String? = null,
)

@Serializable
data class PlaylistDetailDto(
    val id: String,
    val name: String,
    val songCount: Int = 0,
    val duration: Int = 0,
    val coverArt: String? = null,
    val comment: String? = null,
    val entry: List<SongDto> = emptyList(),
)

@Serializable
data class LyricsListDto(
    val structuredLyrics: List<StructuredLyricsDto> = emptyList(),
)

@Serializable
data class StructuredLyricsDto(
    val synced: Boolean = false,
    val lang: String? = null,
    val line: List<LyricsLineDto> = emptyList(),
)

@Serializable
data class LyricsLineDto(
    val value: String = "",
    val start: Long? = null,
)

@Serializable
data class PlainLyricsDto(
    val artist: String? = null,
    val title: String? = null,
    val value: String? = null,
)

@Serializable
data class ArtistInfo2Dto(
    val biography: String? = null,
    val musicBrainzId: String? = null,
    val lastFmUrl: String? = null,
    val smallImageUrl: String? = null,
    val mediumImageUrl: String? = null,
    val largeImageUrl: String? = null,
    val similarArtist: List<ArtistDto> = emptyList(),
)

@Serializable
data class TopSongsDto(
    val song: List<SongDto> = emptyList(),
)

@Serializable
data class SimilarSongs2Dto(
    val song: List<SongDto> = emptyList(),
)

@Serializable
data class Starred2Dto(
    val artist: List<ArtistDto> = emptyList(),
    val album: List<AlbumDto> = emptyList(),
    val song: List<SongDto> = emptyList(),
)

@Serializable
data class GenresDto(
    val genre: List<GenreDto> = emptyList(),
)

@Serializable
data class GenreDto(
    val value: String = "",
    val songCount: Int = 0,
    val albumCount: Int = 0,
)

@Serializable
data class RandomSongsDto(
    val song: List<SongDto> = emptyList(),
)
