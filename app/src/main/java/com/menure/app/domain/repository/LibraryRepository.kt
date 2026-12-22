package com.menure.app.domain.repository

import com.menure.app.domain.model.Album
import com.menure.app.domain.model.AlbumSortOrder
import com.menure.app.domain.model.Artist
import com.menure.app.domain.model.Genre
import com.menure.app.domain.model.HomeSectionType
import com.menure.app.domain.model.Lyrics
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.SearchResults
import com.menure.app.domain.model.Track
import kotlinx.coroutines.flow.Flow

data class ArtistDetail(
    val artist: Artist?,
    val albums: List<Album>,
)

data class ArtistExtraInfo(
    val biography: String? = null,
    val imageUrl: String? = null,
    val similarArtists: List<Artist> = emptyList(),
)

data class AlbumDetail(
    val album: Album?,
    val tracks: List<Track>,
)

data class PlaylistDetail(
    val playlist: Playlist?,
    val tracks: List<Track>,
)

interface LibraryRepository {
    fun observeHomeSection(type: HomeSectionType): Flow<List<Album>>
    suspend fun refreshHomeSections(): ResourceResult<Unit>
    suspend fun getMostPlayedTracks(limit: Int = 10): ResourceResult<List<Track>>
    suspend fun getRandomTracks(count: Int = 40): ResourceResult<List<Track>>

    fun observeArtists(): Flow<List<Artist>>
    fun observeArtistsPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean = false,
    ): Flow<List<Artist>>
    suspend fun countArtists(): Int
    suspend fun refreshArtists(): ResourceResult<Unit>
    suspend fun refreshArtistsPaged(offset: Int = 0, size: Int = 100): ResourceResult<Int>

    fun observeAlbums(): Flow<List<Album>>
    fun observeAlbumsPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        sortOrder: AlbumSortOrder = AlbumSortOrder.TITLE_ASC,
        offlineOnly: Boolean = false,
    ): Flow<List<Album>>
    suspend fun countAlbums(): Int
    suspend fun refreshAlbums(offset: Int = 0, size: Int = 100): ResourceResult<Int>
    suspend fun fetchAlbumsByListType(
        type: String,
        genre: String? = null,
        offset: Int = 0,
        size: Int = 100,
    ): ResourceResult<List<Album>>
    suspend fun getGenres(): ResourceResult<List<Genre>>

    fun observeTracks(): Flow<List<Track>>
    fun observeTracksPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean = false,
    ): Flow<List<Track>>
    suspend fun countTracks(): Int
    suspend fun refreshTracksPaged(offset: Int = 0, size: Int = 100): ResourceResult<Int>

    fun observeArtistDetail(artistId: String): Flow<ArtistDetail>
    suspend fun refreshArtistDetail(artistId: String): ResourceResult<Unit>

    fun observeAlbumDetail(albumId: String): Flow<AlbumDetail>
    suspend fun refreshAlbumDetail(albumId: String): ResourceResult<Unit>

    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylistsPaged(query: String, limit: Int): Flow<List<Playlist>>
    suspend fun countPlaylists(): Int
    suspend fun refreshPlaylists(): ResourceResult<Unit>

    fun observePlaylistDetail(playlistId: String): Flow<PlaylistDetail>
    suspend fun refreshPlaylistDetail(playlistId: String): ResourceResult<Unit>
    suspend fun createPlaylist(name: String, initialTrackIds: List<String> = emptyList()): ResourceResult<Playlist?>
    suspend fun addTracksToPlaylist(playlistId: String, trackIds: List<String>): ResourceResult<Unit>
    suspend fun removeTrackFromPlaylist(playlistId: String, songIndex: Int): ResourceResult<Unit>
    suspend fun deletePlaylist(playlistId: String): ResourceResult<Unit>

    suspend fun search(query: String): ResourceResult<SearchResults>
    suspend fun searchAndCache(query: String): ResourceResult<Unit>

    fun observeDownloadedAlbumIds(): Flow<Set<String>>
    fun observeDownloadedArtistIds(): Flow<Set<String>>
    fun observeStarredTrackIds(): Flow<Set<String>>
    fun observeStarredTracksByArtist(artistId: String, artistName: String): Flow<List<Track>>

    suspend fun getArtistAllTracks(artistId: String): ResourceResult<List<Track>>
    suspend fun getTracksForAlbums(albumIds: List<String>): ResourceResult<List<Track>>

    suspend fun toggleTrackStar(trackId: String, currentlyStarred: Boolean): ResourceResult<Unit>
    suspend fun toggleAlbumStar(albumId: String, currentlyStarred: Boolean): ResourceResult<Unit>
    suspend fun toggleArtistStar(artistId: String, currentlyStarred: Boolean): ResourceResult<Unit>
    suspend fun refreshStarred(): ResourceResult<Unit>

    suspend fun scrobble(trackId: String, timestampMs: Long, submission: Boolean): ResourceResult<Unit>
    suspend fun flushPendingScrobbles()

    suspend fun getLyrics(track: Track): ResourceResult<Lyrics?>

    suspend fun getSimilarArtists(artistId: String): ResourceResult<List<Artist>>
    suspend fun getArtistExtraInfo(artistId: String): ResourceResult<ArtistExtraInfo>
    suspend fun getArtistTopTracks(artistId: String, artistName: String, limit: Int = 10): ResourceResult<List<Track>>
    suspend fun getArtistRadioTracks(artistId: String, count: Int = 40): ResourceResult<List<Track>>
    suspend fun getSimilarAlbums(albumId: String, artistId: String?): ResourceResult<List<Album>>
    suspend fun getArtistAppearances(artistId: String, artistName: String): ResourceResult<List<Album>>

    suspend fun clearCache()
}
