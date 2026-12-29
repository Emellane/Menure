package com.menure.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.menure.app.data.local.entity.AlbumEntity
import com.menure.app.data.local.entity.ArtistEntity
import com.menure.app.data.local.entity.HomeSectionEntity
import com.menure.app.data.local.entity.PendingScrobbleEntity
import com.menure.app.data.local.entity.PlaylistEntity
import com.menure.app.data.local.entity.PlaylistTrackCrossRef
import com.menure.app.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    @Query("SELECT * FROM artists ORDER BY name COLLATE NOCASE ASC")
    fun observeArtists(): Flow<List<ArtistEntity>>

    @Query(
        """
        SELECT * FROM artists
        WHERE (:query = '' OR name LIKE '%' || :query || '%')
        AND (:favoritesOnly = 0 OR isStarred = 1)
        AND (:offlineOnly = 0 OR id IN (
            SELECT DISTINCT albums.artistId FROM albums
            INNER JOIN tracks ON albums.id = tracks.albumId
            INNER JOIN downloads ON tracks.id = downloads.trackId
            WHERE downloads.status = 'COMPLETED' AND albums.artistId IS NOT NULL
        ))
        ORDER BY name COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun observeArtistsPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean = false,
    ): Flow<List<ArtistEntity>>

    @Query("SELECT COUNT(*) FROM artists")
    suspend fun countArtists(): Int

    @Query("SELECT * FROM artists WHERE id = :artistId")
    fun observeArtistById(artistId: String): Flow<ArtistEntity?>

    @Query("SELECT * FROM albums ORDER BY title COLLATE NOCASE ASC")
    fun observeAlbums(): Flow<List<AlbumEntity>>

    @Query(
        """
        SELECT * FROM albums
        WHERE (:query = '' OR title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%')
        AND (:favoritesOnly = 0 OR isStarred = 1)
        AND (:offlineOnly = 0 OR id IN (
            SELECT DISTINCT tracks.albumId FROM tracks
            INNER JOIN downloads ON tracks.id = downloads.trackId
            WHERE downloads.status = 'COMPLETED' AND tracks.albumId IS NOT NULL
        ))
        ORDER BY title COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun observeAlbumsPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean = false,
    ): Flow<List<AlbumEntity>>

    @Query(
        """
        SELECT * FROM albums
        WHERE (:query = '' OR title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%')
        AND (:favoritesOnly = 0 OR isStarred = 1)
        AND (:offlineOnly = 0 OR id IN (
            SELECT DISTINCT tracks.albumId FROM tracks
            INNER JOIN downloads ON tracks.id = downloads.trackId
            WHERE downloads.status = 'COMPLETED' AND tracks.albumId IS NOT NULL
        ))
        ORDER BY artist COLLATE NOCASE ASC, title COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun observeAlbumsPagedByArtist(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean = false,
    ): Flow<List<AlbumEntity>>

    @Query(
        """
        SELECT * FROM albums
        WHERE (:query = '' OR title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%')
        AND (:favoritesOnly = 0 OR isStarred = 1)
        AND (:offlineOnly = 0 OR id IN (
            SELECT DISTINCT tracks.albumId FROM tracks
            INNER JOIN downloads ON tracks.id = downloads.trackId
            WHERE downloads.status = 'COMPLETED' AND tracks.albumId IS NOT NULL
        ))
        ORDER BY COALESCE(year, 0) DESC, title COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun observeAlbumsPagedByYear(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean = false,
    ): Flow<List<AlbumEntity>>

    @Query("SELECT COUNT(*) FROM albums")
    suspend fun countAlbums(): Int

    @Query("SELECT * FROM albums WHERE id = :albumId")
    fun observeAlbumById(albumId: String): Flow<AlbumEntity?>

    @Query("SELECT * FROM albums WHERE id IN (:albumIds)")
    suspend fun getAlbumsByIds(albumIds: List<String>): List<AlbumEntity>

    @Query("SELECT * FROM albums WHERE artistId = :artistId ORDER BY year DESC, title COLLATE NOCASE ASC")
    fun observeAlbumsByArtist(artistId: String): Flow<List<AlbumEntity>>

    @Query(
        """
        SELECT albums.* FROM albums
        INNER JOIN home_sections ON albums.id = home_sections.albumId
        WHERE home_sections.sectionType = :sectionType
        ORDER BY home_sections.position ASC
        """,
    )
    fun observeHomeSection(sectionType: String): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeTracks(): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT * FROM tracks
        WHERE (:query = '' OR title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%' OR album LIKE '%' || :query || '%')
        AND (:favoritesOnly = 0 OR isStarred = 1)
        AND (:offlineOnly = 0 OR id IN (
            SELECT trackId FROM downloads WHERE status = 'COMPLETED'
        ))
        ORDER BY title COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun observeTracksPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean = false,
    ): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun countTracks(): Int

    @Query("SELECT id FROM tracks WHERE isStarred = 1")
    fun observeStarredTrackIds(): Flow<List<String>>

    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY discNumber ASC, trackNumber ASC, title COLLATE NOCASE ASC")
    fun observeTracksByAlbum(albumId: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY discNumber ASC, trackNumber ASC, title COLLATE NOCASE ASC")
    suspend fun getTracksByAlbum(albumId: String): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE albumId IN (:albumIds) ORDER BY albumId ASC, discNumber ASC, trackNumber ASC, title COLLATE NOCASE ASC")
    suspend fun getTracksByAlbumIds(albumIds: List<String>): List<TrackEntity>

    @Query(
        """
        SELECT DISTINCT tracks.* FROM tracks
        LEFT JOIN albums ON tracks.albumId = albums.id
        WHERE tracks.isStarred = 1
          AND (
            albums.artistId = :artistId
            OR (:artistName != '' AND (
              LOWER(tracks.artist) = LOWER(:artistName)
              OR LOWER(tracks.artist) LIKE '%' || LOWER(:artistName) || '%'
            ))
          )
        ORDER BY tracks.title COLLATE NOCASE ASC
        """,
    )
    fun observeStarredTracksByArtist(
        artistId: String,
        artistName: String,
    ): Flow<List<TrackEntity>>

    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE ASC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT * FROM playlists
        WHERE (:query = '' OR name LIKE '%' || :query || '%')
        ORDER BY name COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun observePlaylistsPaged(
        query: String,
        limit: Int,
    ): Flow<List<PlaylistEntity>>

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun countPlaylists(): Int

    @Query(
        """
        SELECT DISTINCT tracks.albumId FROM tracks
        INNER JOIN downloads ON tracks.id = downloads.trackId
        WHERE downloads.status = 'COMPLETED' AND tracks.albumId IS NOT NULL
        """,
    )
    fun observeDownloadedAlbumIds(): Flow<List<String>>

    @Query(
        """
        SELECT DISTINCT albums.artistId FROM albums
        INNER JOIN tracks ON albums.id = tracks.albumId
        INNER JOIN downloads ON tracks.id = downloads.trackId
        WHERE downloads.status = 'COMPLETED' AND albums.artistId IS NOT NULL
        """,
    )
    fun observeDownloadedArtistIds(): Flow<List<String>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylistById(playlistId: String): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT tracks.* FROM tracks
        INNER JOIN playlist_tracks ON tracks.id = playlist_tracks.trackId
        WHERE playlist_tracks.playlistId = :playlistId
        ORDER BY playlist_tracks.position ASC
        """,
    )
    fun observeTracksByPlaylist(playlistId: String): Flow<List<TrackEntity>>

    @Upsert
    suspend fun upsertArtists(artists: List<ArtistEntity>)

    @Upsert
    suspend fun upsertAlbums(albums: List<AlbumEntity>)

    @Upsert
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Upsert
    suspend fun upsertHomeSections(items: List<HomeSectionEntity>)

    @Upsert
    suspend fun upsertPlaylists(playlists: List<PlaylistEntity>)

    @Upsert
    suspend fun upsertPlaylistTrackRefs(refs: List<PlaylistTrackCrossRef>)

    @Query("DELETE FROM home_sections WHERE sectionType = :sectionType")
    suspend fun clearHomeSection(sectionType: String)

    @Query("DELETE FROM tracks WHERE albumId = :albumId")
    suspend fun clearTracksForAlbum(albumId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearTracksForPlaylist(playlistId: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId NOT IN (:keepIds)")
    suspend fun deletePlaylistTracksNotIn(keepIds: List<String>)

    @Query("DELETE FROM playlists WHERE id NOT IN (:keepIds)")
    suspend fun deletePlaylistsNotIn(keepIds: List<String>)

    @Transaction
    suspend fun replacePlaylists(playlists: List<PlaylistEntity>) {
        if (playlists.isEmpty()) {
            clearAllPlaylistTracks()
            clearAllPlaylists()
        } else {
            val keepIds = playlists.map { it.id }
            if (keepIds.size <= 500) {
                deletePlaylistTracksNotIn(keepIds)
                deletePlaylistsNotIn(keepIds)
            }
            playlists.chunked(500).forEach { chunk ->
                upsertPlaylists(chunk)
            }
        }
    }

    @Transaction
    suspend fun deletePlaylistAndRefs(playlistId: String) {
        clearTracksForPlaylist(playlistId)
        deletePlaylistById(playlistId)
    }

    @Transaction
    suspend fun replaceHomeSection(
        sectionType: String,
        albums: List<AlbumEntity>,
    ) {
        upsertAlbums(albums)
        clearHomeSection(sectionType)
        val refs = albums.mapIndexed { index, album ->
            HomeSectionEntity(
                sectionType = sectionType,
                albumId = album.id,
                position = index,
            )
        }
        upsertHomeSections(refs)
    }

    @Transaction
    suspend fun replaceAlbumDetail(
        album: AlbumEntity,
        tracks: List<TrackEntity>,
    ) {
        upsertAlbums(listOf(album))
        clearTracksForAlbum(album.id)
        upsertTracks(tracks)
    }

    @Transaction
    suspend fun replacePlaylistDetail(
        playlist: PlaylistEntity,
        tracks: List<TrackEntity>,
    ) {
        upsertPlaylists(listOf(playlist))
        upsertTracks(tracks)
        clearTracksForPlaylist(playlist.id)
        val refs = tracks.mapIndexed { index, track ->
            PlaylistTrackCrossRef(
                playlistId = playlist.id,
                trackId = track.id,
                position = index,
            )
        }
        upsertPlaylistTrackRefs(refs)
    }

    @Query("UPDATE tracks SET isStarred = :starred WHERE id = :trackId")
    suspend fun updateTrackStarred(trackId: String, starred: Boolean)

    @Query("UPDATE albums SET isStarred = :starred WHERE id = :albumId")
    suspend fun updateAlbumStarred(albumId: String, starred: Boolean)

    @Query("UPDATE artists SET isStarred = :starred WHERE id = :artistId")
    suspend fun updateArtistStarred(artistId: String, starred: Boolean)

    @Query("UPDATE artists SET isStarred = 0 WHERE isStarred = 1")
    suspend fun clearAllStarredArtists()

    @Query("UPDATE albums SET isStarred = 0 WHERE isStarred = 1")
    suspend fun clearAllStarredAlbums()

    @Query("UPDATE tracks SET isStarred = 0 WHERE isStarred = 1")
    suspend fun clearAllStarredTracks()

    @Transaction
    suspend fun replaceStarred(
        artists: List<ArtistEntity>,
        albums: List<AlbumEntity>,
        tracks: List<TrackEntity>,
    ) {
        clearAllStarredArtists()
        clearAllStarredAlbums()
        clearAllStarredTracks()
        if (artists.isNotEmpty()) upsertArtists(artists)
        if (albums.isNotEmpty()) upsertAlbums(albums)
        if (tracks.isNotEmpty()) upsertTracks(tracks)
    }

    @Insert
    suspend fun insertPendingScrobble(entity: PendingScrobbleEntity)

    @Query("SELECT * FROM pending_scrobbles ORDER BY timestampMs ASC")
    suspend fun getPendingScrobbles(): List<PendingScrobbleEntity>

    @Query("DELETE FROM pending_scrobbles WHERE id = :id")
    suspend fun deletePendingScrobble(id: Long)

    @Query("DELETE FROM pending_scrobbles")
    suspend fun clearAllPendingScrobbles()

    @Query("DELETE FROM playlist_tracks")
    suspend fun clearAllPlaylistTracks()

    @Query("DELETE FROM playlists")
    suspend fun clearAllPlaylists()

    @Query("DELETE FROM home_sections")
    suspend fun clearAllHomeSections()

    @Query("DELETE FROM tracks")
    suspend fun clearAllTracks()

    @Query("DELETE FROM albums")
    suspend fun clearAllAlbums()

    @Query("DELETE FROM artists")
    suspend fun clearAllArtists()

    @Transaction
    suspend fun clearAll() {
        clearAllPendingScrobbles()
        clearAllPlaylistTracks()
        clearAllPlaylists()
        clearAllHomeSections()
        clearAllTracks()
        clearAllAlbums()
        clearAllArtists()
    }
}
