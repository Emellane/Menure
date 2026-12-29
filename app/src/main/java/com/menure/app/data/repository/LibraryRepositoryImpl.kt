package com.menure.app.data.repository

import com.menure.app.data.local.dao.LibraryDao
import com.menure.app.data.local.entity.PendingScrobbleEntity
import com.menure.app.data.mapper.toDomain
import com.menure.app.data.mapper.toEntity
import com.menure.app.data.remote.api.SubsonicApi
import com.menure.app.data.remote.dto.SubsonicEnvelope
import com.menure.app.data.remote.dto.SubsonicResponseBody
import com.menure.app.data.remote.lyrics.ExternalLyricsProvider
import com.menure.app.domain.model.Album
import com.menure.app.domain.model.AlbumSortOrder
import com.menure.app.domain.model.AppError
import com.menure.app.domain.model.Artist
import com.menure.app.domain.model.Genre
import com.menure.app.domain.model.HomeSectionType
import com.menure.app.domain.model.Lyrics
import com.menure.app.domain.model.LyricsLine
import com.menure.app.domain.model.Playlist
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.SearchResults
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.AlbumDetail
import com.menure.app.domain.repository.ArtistDetail
import com.menure.app.domain.repository.ArtistExtraInfo
import com.menure.app.domain.repository.LibraryRepository
import com.menure.app.domain.repository.PlaylistDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val api: SubsonicApi,
    private val dao: LibraryDao,
    private val externalLyricsProvider: ExternalLyricsProvider,
) : LibraryRepository {

    private val starredMutex = Mutex()
    private val starredMutationVersion = AtomicLong(0L)
    private val inFlightStarMutations = AtomicInteger(0)
    private val scrobbleFlushMutex = Mutex()

    override fun observeHomeSection(type: HomeSectionType): Flow<List<Album>> =
        dao.observeHomeSection(type.apiType).map { list -> list.map { it.toDomain() } }

    override suspend fun refreshHomeSections(): ResourceResult<Unit> = coroutineScope {
        val results = HomeSectionType.entries.map { section ->
            async {
                executeApiCall(
                    call = { api.getAlbumList2(type = section.apiType, size = 20) },
                    onSuccess = { body ->
                        val albums = body.albumList2?.album.orEmpty().map { it.toEntity() }
                        dao.replaceHomeSection(section.apiType, albums)
                    },
                )
            }
        }.awaitAll()

        val firstFailure = results.filterIsInstance<ResourceResult.Failure>().firstOrNull()
        firstFailure ?: ResourceResult.Success(Unit)
    }

    override suspend fun getMostPlayedTracks(limit: Int): ResourceResult<List<Track>> = coroutineScope {
        var topAlbumIds: List<String> = emptyList()
        val listStatus = executeApiCall(
            call = { api.getAlbumList2(type = "frequent", size = 6) },
            onSuccess = { body ->
                topAlbumIds = body.albumList2?.album.orEmpty().map { it.id }
            },
        )
        if (listStatus is ResourceResult.Failure) return@coroutineScope listStatus
        if (topAlbumIds.isEmpty()) return@coroutineScope ResourceResult.Success(emptyList())

        val fetchResults = topAlbumIds.map { albumId ->
            async {
                var songs: List<Pair<Track, Int>> = emptyList()
                val status = executeApiCall(
                    call = { api.getAlbum(albumId) },
                    onSuccess = { body ->
                        val entities = body.album?.song.orEmpty().map { it.toEntity() }
                        if (entities.isNotEmpty()) dao.upsertTracks(entities)
                        songs = body.album?.song.orEmpty()
                            .filter { (it.playCount ?: 0) > 0 }
                            .map { it.toEntity().toDomain() to (it.playCount ?: 0) }
                    },
                )
                songs to (status as? ResourceResult.Failure)
            }
        }.awaitAll()

        val firstFailure = fetchResults.firstNotNullOfOrNull { it.second }
        val songsWithCount = fetchResults.flatMap { it.first }

        val sorted = songsWithCount
            .distinctBy { it.first.id }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }

        if (sorted.isEmpty() && firstFailure != null) {
            firstFailure
        } else {
            ResourceResult.Success(sorted)
        }
    }

    override suspend fun getRandomTracks(count: Int): ResourceResult<List<Track>> {
        var tracks: List<Track> = emptyList()
        val status = executeApiCall(
            call = { api.getRandomSongs(size = count) },
            onSuccess = { body ->
                val entities = body.randomSongs?.song.orEmpty().map { it.toEntity() }
                if (entities.isNotEmpty()) dao.upsertTracks(entities)
                tracks = entities.map { it.toDomain() }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(tracks)
            is ResourceResult.Failure -> status
        }
    }

    override fun observeArtists(): Flow<List<Artist>> =
        dao.observeArtists().map { list -> list.map { it.toDomain() } }

    override fun observeArtistsPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean,
    ): Flow<List<Artist>> =
        dao.observeArtistsPaged(query, favoritesOnly, limit, offlineOnly).map { list -> list.map { it.toDomain() } }

    override suspend fun countArtists(): Int = dao.countArtists()

    override suspend fun refreshArtists(): ResourceResult<Unit> = executeApiCall(
        call = { api.getArtists() },
        onSuccess = { body ->
            val artists = body.artists?.index.orEmpty()
                .flatMap { it.artist }
                .map { it.toEntity() }
            artists.chunked(1000).forEach { chunk ->
                dao.upsertArtists(chunk)
            }
        },
    )

    override suspend fun refreshArtistsPaged(offset: Int, size: Int): ResourceResult<Int> {
        var fetchedCount = 0
        val status = executeApiCall(
            call = {
                api.search3(
                    query = "",
                    artistCount = size,
                    artistOffset = offset,
                    albumCount = 0,
                    songCount = 0,
                )
            },
            onSuccess = { body ->
                val artists = body.searchResult3?.artist.orEmpty().map { it.toEntity() }
                fetchedCount = artists.size
                artists.chunked(500).forEach { chunk ->
                    dao.upsertArtists(chunk)
                }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(fetchedCount)
            is ResourceResult.Failure -> status
        }
    }

    override fun observeAlbums(): Flow<List<Album>> =
        dao.observeAlbums().map { list -> list.map { it.toDomain() } }

    override fun observeAlbumsPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        sortOrder: AlbumSortOrder,
        offlineOnly: Boolean,
    ): Flow<List<Album>> {
        val source = when (sortOrder) {
            AlbumSortOrder.ARTIST_ASC -> dao.observeAlbumsPagedByArtist(query, favoritesOnly, limit, offlineOnly)
            AlbumSortOrder.YEAR_DESC -> dao.observeAlbumsPagedByYear(query, favoritesOnly, limit, offlineOnly)
            else -> dao.observeAlbumsPaged(query, favoritesOnly, limit, offlineOnly)
        }
        return source.map { list -> list.map { it.toDomain() } }
    }

    override suspend fun countAlbums(): Int = dao.countAlbums()

    override suspend fun refreshAlbums(offset: Int, size: Int): ResourceResult<Int> {
        var fetchedCount = 0
        val status = executeApiCall(
            call = { api.getAlbumList2(type = "alphabeticalByName", size = size, offset = offset) },
            onSuccess = { body ->
                val albums = body.albumList2?.album.orEmpty().map { it.toEntity() }
                fetchedCount = albums.size
                albums.chunked(500).forEach { chunk ->
                    dao.upsertAlbums(chunk)
                }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(fetchedCount)
            is ResourceResult.Failure -> status
        }
    }

    override suspend fun fetchAlbumsByListType(
        type: String,
        genre: String?,
        offset: Int,
        size: Int,
    ): ResourceResult<List<Album>> {
        var resultList: List<Album> = emptyList()
        val status = executeApiCall(
            call = {
                api.getAlbumList2(
                    type = type,
                    size = size,
                    offset = offset,
                    genre = genre,
                )
            },
            onSuccess = { body ->
                val entities = body.albumList2?.album.orEmpty().map { it.toEntity() }
                entities.chunked(500).forEach { chunk ->
                    dao.upsertAlbums(chunk)
                }
                resultList = entities.map { it.toDomain() }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(resultList)
            is ResourceResult.Failure -> status
        }
    }

    override suspend fun getGenres(): ResourceResult<List<Genre>> {
        var resultList: List<Genre> = emptyList()
        val status = executeApiCall(
            call = { api.getGenres() },
            onSuccess = { body ->
                resultList = body.genres?.genre.orEmpty()
                    .filter { it.value.isNotBlank() && (it.albumCount > 0 || it.songCount > 0) }
                    .distinctBy { it.value }
                    .sortedByDescending { it.albumCount }
                    .map { Genre(name = it.value, songCount = it.songCount, albumCount = it.albumCount) }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(resultList)
            is ResourceResult.Failure -> status
        }
    }

    override fun observeTracks(): Flow<List<Track>> =
        dao.observeTracks().map { list -> list.map { it.toDomain() } }

    override fun observeTracksPaged(
        query: String,
        favoritesOnly: Boolean,
        limit: Int,
        offlineOnly: Boolean,
    ): Flow<List<Track>> =
        dao.observeTracksPaged(query, favoritesOnly, limit, offlineOnly).map { list -> list.map { it.toDomain() } }

    override suspend fun countTracks(): Int = dao.countTracks()

    override suspend fun refreshTracksPaged(offset: Int, size: Int): ResourceResult<Int> {
        var fetchedCount = 0
        val status = executeApiCall(
            call = {
                api.search3(
                    query = "",
                    artistCount = 0,
                    albumCount = 0,
                    songCount = size,
                    songOffset = offset,
                )
            },
            onSuccess = { body ->
                val tracks = body.searchResult3?.song.orEmpty().map { it.toEntity() }
                fetchedCount = tracks.size
                tracks.chunked(500).forEach { chunk ->
                    dao.upsertTracks(chunk)
                }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(fetchedCount)
            is ResourceResult.Failure -> status
        }
    }

    override fun observeArtistDetail(artistId: String): Flow<ArtistDetail> = combine(
        dao.observeArtistById(artistId),
        dao.observeAlbumsByArtist(artistId),
    ) { artistEntity, albumEntities ->
        ArtistDetail(
            artist = artistEntity?.toDomain(),
            albums = albumEntities.map { it.toDomain() },
        )
    }

    override suspend fun refreshArtistDetail(artistId: String): ResourceResult<Unit> = executeApiCall(
        call = { api.getArtist(artistId) },
        onSuccess = { body ->
            val detail = body.artist ?: return@executeApiCall
            dao.upsertArtists(listOf(detail.toEntity()))
            dao.upsertAlbums(detail.album.map { it.toEntity() })
        },
    )

    override fun observeAlbumDetail(albumId: String): Flow<AlbumDetail> = combine(
        dao.observeAlbumById(albumId),
        dao.observeTracksByAlbum(albumId),
    ) { albumEntity, trackEntities ->
        AlbumDetail(
            album = albumEntity?.toDomain(),
            tracks = trackEntities.map { it.toDomain() },
        )
    }

    override suspend fun refreshAlbumDetail(albumId: String): ResourceResult<Unit> = executeApiCall(
        call = { api.getAlbum(albumId) },
        onSuccess = { body ->
            val detail = body.album ?: return@executeApiCall
            val albumEntity = detail.toEntity()
            val trackEntities = detail.song.map { it.toEntity() }
            dao.replaceAlbumDetail(albumEntity, trackEntities)
        },
    )

    override fun observePlaylists(): Flow<List<Playlist>> =
        dao.observePlaylists().map { list -> list.map { it.toDomain() } }

    override fun observePlaylistsPaged(query: String, limit: Int): Flow<List<Playlist>> =
        dao.observePlaylistsPaged(query, limit).map { list -> list.map { it.toDomain() } }

    override suspend fun countPlaylists(): Int = dao.countPlaylists()

    override suspend fun refreshPlaylists(): ResourceResult<Unit> = executeApiCall(
        call = { api.getPlaylists() },
        onSuccess = { body ->
            val playlists = body.playlists?.playlist.orEmpty().map { it.toEntity() }
            dao.replacePlaylists(playlists)
        },
    )

    override fun observePlaylistDetail(playlistId: String): Flow<PlaylistDetail> = combine(
        dao.observePlaylistById(playlistId),
        dao.observeTracksByPlaylist(playlistId),
    ) { playlistEntity, trackEntities ->
        PlaylistDetail(
            playlist = playlistEntity?.toDomain(),
            tracks = trackEntities.map { it.toDomain() },
        )
    }

    override suspend fun refreshPlaylistDetail(playlistId: String): ResourceResult<Unit> = executeApiCall(
        call = { api.getPlaylist(playlistId) },
        onSuccess = { body ->
            val detail = body.playlist ?: return@executeApiCall
            dao.replacePlaylistDetail(
                playlist = detail.toEntity(),
                tracks = detail.entry.map { it.toEntity() },
            )
        },
    )

    override suspend fun createPlaylist(
        name: String,
        initialTrackIds: List<String>,
    ): ResourceResult<Playlist?> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return ResourceResult.Success(null)
        var created: Playlist? = null
        val status = executeApiCall(
            call = { api.createPlaylist(name = trimmed, songIds = initialTrackIds) },
            onSuccess = { body ->
                body.playlist?.let { dto ->
                    val entity = dto.toEntity()
                    dao.replacePlaylistDetail(
                        playlist = entity,
                        tracks = dto.entry.map { it.toEntity() },
                    )
                    created = entity.toDomain()
                }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(created)
            is ResourceResult.Failure -> status
        }
    }

    override suspend fun addTracksToPlaylist(
        playlistId: String,
        trackIds: List<String>,
    ): ResourceResult<Unit> {
        if (trackIds.isEmpty()) return ResourceResult.Success(Unit)
        val res = executeApiCall(
            call = { api.updatePlaylist(playlistId = playlistId, songIdsToAdd = trackIds) },
            onSuccess = { },
        )
        if (res is ResourceResult.Success) {
            refreshPlaylistDetail(playlistId)
        }
        return res
    }

    override suspend fun removeTrackFromPlaylist(
        playlistId: String,
        songIndex: Int,
    ): ResourceResult<Unit> {
        val res = executeApiCall(
            call = { api.updatePlaylist(playlistId = playlistId, songIndexesToRemove = listOf(songIndex)) },
            onSuccess = { },
        )
        if (res is ResourceResult.Success) {
            refreshPlaylistDetail(playlistId)
        }
        return res
    }

    override suspend fun deletePlaylist(playlistId: String): ResourceResult<Unit> {
        val res = executeApiCall(
            call = { api.deletePlaylist(id = playlistId) },
            onSuccess = { dao.deletePlaylistAndRefs(playlistId) },
        )
        return res
    }

    override suspend fun search(query: String): ResourceResult<SearchResults> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return ResourceResult.Success(SearchResults())

        var mapped = SearchResults()
        val status = executeApiCall(
            call = { api.search3(query = trimmed) },
            onSuccess = { body ->
                val result = body.searchResult3
                val artists = result?.artist.orEmpty().map { it.toEntity() }
                val albums = result?.album.orEmpty().map { it.toEntity() }
                val tracks = result?.song.orEmpty().map { it.toEntity() }
                if (artists.isNotEmpty()) dao.upsertArtists(artists)
                if (albums.isNotEmpty()) dao.upsertAlbums(albums)
                if (tracks.isNotEmpty()) dao.upsertTracks(tracks)
                mapped = SearchResults(
                    artists = artists.map { it.toDomain() }.distinctBy { it.id },
                    albums = albums.map { it.toDomain() }.distinctBy { it.id },
                    tracks = tracks.map { it.toDomain() }.distinctBy { it.id },
                )
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(mapped)
            is ResourceResult.Failure -> status
        }
    }

    override suspend fun searchAndCache(query: String): ResourceResult<Unit> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return ResourceResult.Success(Unit)
        return executeApiCall(
            call = {
                api.search3(
                    query = trimmed,
                    artistCount = 40,
                    albumCount = 40,
                    songCount = 50,
                )
            },
            onSuccess = { body ->
                val result = body.searchResult3 ?: return@executeApiCall
                val artists = result.artist.map { it.toEntity() }
                val albums = result.album.map { it.toEntity() }
                val tracks = result.song.map { it.toEntity() }
                if (artists.isNotEmpty()) dao.upsertArtists(artists)
                if (albums.isNotEmpty()) dao.upsertAlbums(albums)
                if (tracks.isNotEmpty()) dao.upsertTracks(tracks)
            },
        )
    }

    override fun observeDownloadedAlbumIds(): Flow<Set<String>> =
        dao.observeDownloadedAlbumIds().map { it.toSet() }

    override fun observeDownloadedArtistIds(): Flow<Set<String>> =
        dao.observeDownloadedArtistIds().map { it.toSet() }

    override fun observeStarredTrackIds(): Flow<Set<String>> =
        dao.observeStarredTrackIds().map { it.toSet() }

    override fun observeStarredTracksByArtist(
        artistId: String,
        artistName: String,
    ): Flow<List<Track>> =
        dao.observeStarredTracksByArtist(artistId, artistName).map { list -> list.map { it.toDomain() } }

    override suspend fun getArtistAllTracks(artistId: String): ResourceResult<List<Track>> = coroutineScope {
        // Ensure we have the artist's albums loaded
        var albumIds: List<String> = emptyList()
        val artistStatus = executeApiCall(
            call = { api.getArtist(artistId) },
            onSuccess = { body ->
                val detail = body.artist ?: return@executeApiCall
                dao.upsertArtists(listOf(detail.toEntity()))
                val albumEntities = detail.album
                    .sortedWith(compareByDescending<com.menure.app.data.remote.dto.AlbumDto> { it.year ?: 0 }.thenBy { it.name.lowercase() })
                    .map { it.toEntity() }
                dao.upsertAlbums(albumEntities)
                albumIds = albumEntities.map { it.id }
            },
        )

        if (artistStatus is ResourceResult.Failure && albumIds.isEmpty()) {
            return@coroutineScope artistStatus
        }

        if (albumIds.isEmpty()) {
            return@coroutineScope ResourceResult.Success(emptyList())
        }

        getTracksForAlbums(albumIds)
    }

    override suspend fun getTracksForAlbums(albumIds: List<String>): ResourceResult<List<Track>> = coroutineScope {
        val uniqueIds = albumIds.distinct()
        if (uniqueIds.isEmpty()) {
            return@coroutineScope ResourceResult.Success(emptyList())
        }

        val cachedByAlbum = uniqueIds
            .chunked(500)
            .flatMap { chunk -> dao.getTracksByAlbumIds(chunk) }
            .groupBy { it.albumId.orEmpty() }

        val albumMetaById = uniqueIds
            .chunked(500)
            .flatMap { chunk -> dao.getAlbumsByIds(chunk) }
            .associateBy { it.id }

        val missingIds = uniqueIds.filter { id ->
            val cached = cachedByAlbum[id]
            val expectedCount = albumMetaById[id]?.songCount ?: 0
            cached.isNullOrEmpty() || expectedCount <= 0 || cached.size < expectedCount
        }
        var firstFailure: ResourceResult.Failure? = null
        val fetchedByAlbum: Map<String, List<Track>> = if (missingIds.isEmpty()) {
            emptyMap()
        } else {
            val fetchResults = missingIds.map { albumId ->
                async {
                    var fetched: List<Track> = emptyList()
                    val status = executeApiCall(
                        call = { api.getAlbum(albumId) },
                        onSuccess = { body ->
                            val detail = body.album ?: return@executeApiCall
                            val albumEntity = detail.toEntity()
                            val trackEntities = detail.song.map { it.toEntity() }
                            dao.replaceAlbumDetail(albumEntity, trackEntities)
                            fetched = trackEntities
                                .sortedWith(
                                    compareBy<com.menure.app.data.local.entity.TrackEntity> { it.discNumber }
                                        .thenBy { it.trackNumber }
                                        .thenBy { it.title.lowercase() },
                                )
                                .map { it.toDomain() }
                        },
                    )
                    Triple(albumId, fetched, status as? ResourceResult.Failure)
                }
            }.awaitAll()
            firstFailure = fetchResults.firstNotNullOfOrNull { it.third }
            fetchResults.associate { it.first to it.second }
        }

        val allTracks = uniqueIds.flatMap { albumId ->
            fetchedByAlbum[albumId]?.takeIf { it.isNotEmpty() }
                ?: cachedByAlbum[albumId].orEmpty().map { it.toDomain() }
        }

        if (allTracks.isEmpty() && firstFailure != null) {
            firstFailure
        } else {
            ResourceResult.Success(allTracks)
        }
    }

    override suspend fun toggleTrackStar(
        trackId: String,
        currentlyStarred: Boolean,
    ): ResourceResult<Unit> {
        if (trackId.isBlank()) return ResourceResult.Failure(AppError.Unknown("ID piste manquant"))
        return toggleStar(
            currentlyStarred = currentlyStarred,
            updateLocal = { target -> dao.updateTrackStarred(trackId, target) },
            remoteStar = { target -> if (target) api.star(id = trackId) else api.unstar(id = trackId) },
        )
    }

    override suspend fun toggleAlbumStar(
        albumId: String,
        currentlyStarred: Boolean,
    ): ResourceResult<Unit> {
        if (albumId.isBlank()) return ResourceResult.Failure(AppError.Unknown("ID album manquant"))
        return toggleStar(
            currentlyStarred = currentlyStarred,
            updateLocal = { target -> dao.updateAlbumStarred(albumId, target) },
            remoteStar = { target -> if (target) api.star(albumId = albumId) else api.unstar(albumId = albumId) },
        )
    }

    override suspend fun toggleArtistStar(
        artistId: String,
        currentlyStarred: Boolean,
    ): ResourceResult<Unit> {
        if (artistId.isBlank()) return ResourceResult.Failure(AppError.Unknown("ID artiste manquant"))
        return toggleStar(
            currentlyStarred = currentlyStarred,
            updateLocal = { target -> dao.updateArtistStarred(artistId, target) },
            remoteStar = { target -> if (target) api.star(artistId = artistId) else api.unstar(artistId = artistId) },
        )
    }

    private suspend inline fun toggleStar(
        currentlyStarred: Boolean,
        crossinline updateLocal: suspend (Boolean) -> Unit,
        crossinline remoteStar: suspend (Boolean) -> com.menure.app.data.remote.dto.SubsonicEnvelope,
    ): ResourceResult<Unit> {
        val target = !currentlyStarred
        inFlightStarMutations.incrementAndGet()
        starredMutationVersion.incrementAndGet()
        updateLocal(target)
        val result = try {
            executeApiCall(
                call = { remoteStar(target) },
                onSuccess = { },
            )
        } finally {
            inFlightStarMutations.decrementAndGet()
        }
        if (result is ResourceResult.Failure) {
            starredMutationVersion.incrementAndGet()
            updateLocal(currentlyStarred)
        } else {
            refreshStarred()
        }
        return result
    }

    override suspend fun refreshStarred(): ResourceResult<Unit> = starredMutex.withLock {
        val versionAtStart = starredMutationVersion.get()
        if (inFlightStarMutations.get() > 0) return@withLock ResourceResult.Success(Unit)
        executeApiCall(
            call = { api.getStarred2() },
            onSuccess = { body ->
                if (inFlightStarMutations.get() > 0 || starredMutationVersion.get() != versionAtStart) {
                    return@executeApiCall
                }
                val starred = body.starred2
                dao.replaceStarred(
                    artists = starred?.artist.orEmpty().map { it.toEntity().copy(isStarred = true) },
                    albums = starred?.album.orEmpty().map { it.toEntity().copy(isStarred = true) },
                    tracks = starred?.song.orEmpty().map { it.toEntity().copy(isStarred = true) },
                )
            },
        )
    }

    override suspend fun scrobble(
        trackId: String,
        timestampMs: Long,
        submission: Boolean,
    ): ResourceResult<Unit> {
        val result = executeApiCall(
            call = { api.scrobble(id = trackId, timeMs = timestampMs, submission = submission) },
            onSuccess = { },
        )
        if (result is ResourceResult.Failure && submission) {
            if (isTransientScrobbleError(result.error)) {
                dao.insertPendingScrobble(
                    PendingScrobbleEntity(
                        trackId = trackId,
                        timestampMs = timestampMs,
                    ),
                )
            }
        } else if (result is ResourceResult.Success && submission) {
            flushPendingScrobbles()
        }
        return result
    }

    override suspend fun flushPendingScrobbles() = scrobbleFlushMutex.withLock {
        val pending = dao.getPendingScrobbles()
        for (item in pending) {
            val res = executeApiCall(
                call = { api.scrobble(id = item.trackId, timeMs = item.timestampMs, submission = true) },
                onSuccess = { },
            )
            when {
                res is ResourceResult.Success -> dao.deletePendingScrobble(item.id)
                res is ResourceResult.Failure && !isTransientScrobbleError(res.error) -> {
                    dao.deletePendingScrobble(item.id)
                }
                else -> break
            }
        }
    }

    private fun isTransientScrobbleError(error: AppError): Boolean = when (error) {
        AppError.NetworkUnreachable,
        is AppError.RateLimited,
        -> true
        is AppError.ServerError -> error.code >= 500 || error.code == 408
        else -> false
    }

    override suspend fun getLyrics(track: Track): ResourceResult<Lyrics?> {
        var found: Lyrics? = null
        val structuredResult = executeApiCall(
            call = { api.getLyricsBySongId(track.id) },
            onSuccess = { body ->
                val list = body.lyricsList?.structuredLyrics.orEmpty()
                val preferred = list.firstOrNull { it.synced && it.line.isNotEmpty() }
                    ?: list.firstOrNull { it.line.isNotEmpty() }
                if (preferred != null) {
                    found = Lyrics(
                        synced = preferred.synced,
                        lines = preferred.line.map { LyricsLine(text = it.value, startMs = it.start) },
                    )
                }
            },
        )
        if (found != null) return ResourceResult.Success(found)

        // Fallback to classic getLyrics endpoint
        val plainResult = executeApiCall(
            call = { api.getLyrics(artist = track.artist, title = track.title) },
            onSuccess = { body ->
                val text = body.lyrics?.value?.trim()
                if (!text.isNullOrEmpty()) {
                    found = Lyrics(
                        synced = false,
                        lines = text.lines().map { LyricsLine(text = it) },
                    )
                }
            },
        )
        if (found != null) return ResourceResult.Success(found)

        // Fallback 2: external providers (LRCLIB synced/plain + lyrics.ovh)
        val external = externalLyricsProvider.fetchLyrics(track)
        if (external != null) return ResourceResult.Success(external)

        return when {
            structuredResult is ResourceResult.Failure && plainResult is ResourceResult.Failure -> plainResult
            else -> ResourceResult.Success(null)
        }
    }

    override suspend fun getSimilarArtists(artistId: String): ResourceResult<List<Artist>> {
        return when (val extra = getArtistExtraInfo(artistId)) {
            is ResourceResult.Success -> ResourceResult.Success(extra.data.similarArtists)
            is ResourceResult.Failure -> extra
        }
    }

    override suspend fun getArtistExtraInfo(artistId: String): ResourceResult<ArtistExtraInfo> {
        var extraInfo = ArtistExtraInfo()
        val status = executeApiCall(
            call = { api.getArtistInfo2(id = artistId, count = 15) },
            onSuccess = { body ->
                val info = body.artistInfo2
                val rawBio = info?.biography
                    ?.replace(Regex("<[^>]*>"), "")
                    ?.replace("&quot;", "\"")
                    ?.replace("&amp;", "&")
                    ?.replace("&#39;", "'")
                    ?.replace(Regex("Read more on Last\\.fm.*", RegexOption.IGNORE_CASE), "")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }

                val imgUrl = listOfNotNull(
                    info?.largeImageUrl,
                    info?.mediumImageUrl,
                    info?.smallImageUrl,
                ).firstOrNull { url ->
                    url.isNotBlank() && !url.contains("2a96cbd8b46e442fc41c2b86b821562f", ignoreCase = true)
                }

                val similar = info?.similarArtist.orEmpty()
                    .filter { it.id != artistId }
                    .map { it.toEntity().toDomain() }

                extraInfo = ArtistExtraInfo(
                    biography = rawBio,
                    imageUrl = imgUrl,
                    similarArtists = similar,
                )
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(extraInfo)
            is ResourceResult.Failure -> status
        }
    }

    override suspend fun getArtistTopTracks(
        artistId: String,
        artistName: String,
        limit: Int,
    ): ResourceResult<List<Track>> = coroutineScope {
        val collected = LinkedHashMap<String, Track>()

        // 1. Subsonic getTopSongs (Last.fm / Navidrome top songs for artist)
        if (artistName.isNotBlank()) {
            executeApiCall(
                call = { api.getTopSongs(artist = artistName, count = limit) },
                onSuccess = { body ->
                    val entities = body.topSongs?.song.orEmpty().map { it.toEntity() }
                    if (entities.isNotEmpty()) dao.upsertTracks(entities)
                    entities.forEach { entity ->
                        if (!collected.containsKey(entity.id)) {
                            collected[entity.id] = entity.toDomain()
                        }
                    }
                },
            )
        }

        // 2. Fallback: pull tracks from the artist's albums sorted by playCount / starred / trackNumber
        if (collected.size < 5) {
            var albumDtos: List<com.menure.app.data.remote.dto.AlbumDto> = emptyList()
            executeApiCall(
                call = { api.getArtist(artistId) },
                onSuccess = { body ->
                    albumDtos = body.artist?.album.orEmpty()
                        .sortedByDescending { it.year ?: 0 }
                },
            )

            val candidateSongs = albumDtos.take(6).map { albumDto ->
                async {
                    var songs: List<Pair<Track, Int>> = emptyList()
                    executeApiCall(
                        call = { api.getAlbum(albumDto.id) },
                        onSuccess = { body ->
                            val detail = body.album ?: return@executeApiCall
                            val albumEntity = detail.toEntity()
                            val trackEntities = detail.song.map { it.toEntity() }
                            dao.replaceAlbumDetail(albumEntity, trackEntities)
                            songs = detail.song.map { dto ->
                                val score = (dto.playCount ?: 0) * 10 + (if (dto.starred != null) 25 else 0)
                                dto.toEntity().toDomain() to score
                            }
                        },
                    )
                    songs
                }
            }.awaitAll().flatten()

            candidateSongs
                .sortedWith(
                    compareByDescending<Pair<Track, Int>> { it.second }
                        .thenBy { it.first.trackNumber.takeIf { n -> n > 0 } ?: 99 },
                )
                .forEach { (track, _) ->
                    if (collected.size < limit && !collected.containsKey(track.id)) {
                        collected[track.id] = track
                    }
                }
        }

        ResourceResult.Success(collected.values.take(limit))
    }

    override suspend fun getArtistRadioTracks(
        artistId: String,
        count: Int,
    ): ResourceResult<List<Track>> {
        var tracks: List<Track> = emptyList()
        val status = executeApiCall(
            call = { api.getSimilarSongs2(id = artistId, count = count) },
            onSuccess = { body ->
                val entities = body.similarSongs2?.song.orEmpty().map { it.toEntity() }
                if (entities.isNotEmpty()) dao.upsertTracks(entities)
                tracks = entities.map { it.toDomain() }
            },
        )
        if (tracks.isNotEmpty()) {
            return ResourceResult.Success(tracks)
        }
        return when (val all = getArtistAllTracks(artistId)) {
            is ResourceResult.Success -> ResourceResult.Success(all.data.shuffled().take(count))
            is ResourceResult.Failure -> if (status is ResourceResult.Failure) status else all
        }
    }

    override suspend fun getSimilarAlbums(
        albumId: String,
        artistId: String?,
    ): ResourceResult<List<Album>> {
        val albums = LinkedHashMap<String, Album>()

        // 1. Try similar songs for the artist and extract distinct albums
        if (!artistId.isNullOrBlank()) {
            executeApiCall(
                call = { api.getSimilarSongs2(id = artistId, count = 40) },
                onSuccess = { body ->
                    body.similarSongs2?.song.orEmpty().forEach { song ->
                        val targetAlbumId = song.albumId ?: return@forEach
                        if (targetAlbumId != albumId && !albums.containsKey(targetAlbumId)) {
                            albums[targetAlbumId] = Album(
                                id = targetAlbumId,
                                title = song.album.ifBlank { song.title },
                                artist = song.artist,
                                artistId = null,
                                year = null,
                                songCount = 0,
                                durationSeconds = song.duration,
                                coverArtId = song.coverArt ?: targetAlbumId,
                                isStarred = false,
                            )
                        }
                    }
                },
            )
        }

        // 2. Fallback to random albums from the library if server has no similarity data
        if (albums.isEmpty()) {
            val status = executeApiCall(
                call = { api.getAlbumList2(type = "random", size = 12) },
                onSuccess = { body ->
                    body.albumList2?.album.orEmpty()
                        .filter { it.id != albumId }
                        .forEach { dto ->
                            albums[dto.id] = dto.toEntity().toDomain()
                        }
                },
            )
            if (status is ResourceResult.Failure) return status
        }

        return ResourceResult.Success(albums.values.take(12))
    }

    override suspend fun getArtistAppearances(
        artistId: String,
        artistName: String,
    ): ResourceResult<List<Album>> {
        if (artistName.isBlank()) return ResourceResult.Success(emptyList())
        val appearances = LinkedHashMap<String, Album>()
        val status = executeApiCall(
            call = {
                api.search3(
                    query = artistName,
                    artistCount = 0,
                    albumCount = 10,
                    songCount = 40,
                )
            },
            onSuccess = { body ->
                val result = body.searchResult3 ?: return@executeApiCall
                result.album.forEach { dto ->
                    if (dto.artistId != artistId && !appearances.containsKey(dto.id)) {
                        appearances[dto.id] = dto.toEntity().toDomain()
                    }
                }
                result.song.forEach { song ->
                    val albumId = song.albumId ?: return@forEach
                    val isDifferentMainArtist = !song.artist.equals(artistName, ignoreCase = true)
                    val mentionsArtist = song.title.contains(artistName, ignoreCase = true) ||
                        song.artist.contains(artistName, ignoreCase = true)
                    if (isDifferentMainArtist && mentionsArtist && !appearances.containsKey(albumId)) {
                        appearances[albumId] = Album(
                            id = albumId,
                            title = song.album.ifBlank { song.title },
                            artist = song.artist,
                            artistId = null,
                            year = null,
                            songCount = 0,
                            durationSeconds = song.duration,
                            coverArtId = song.coverArt ?: albumId,
                            isStarred = false,
                        )
                    }
                }
            },
        )
        return when (status) {
            is ResourceResult.Success -> ResourceResult.Success(appearances.values.toList())
            is ResourceResult.Failure -> status
        }
    }

    override suspend fun clearCache() {
        dao.clearAll()
    }

    private suspend inline fun executeApiCall(
        crossinline call: suspend () -> SubsonicEnvelope,
        crossinline onSuccess: suspend (SubsonicResponseBody) -> Unit,
    ): ResourceResult<Unit> {
        return try {
            val body = call().response
            if (body.isOk) {
                onSuccess(body)
                ResourceResult.Success(Unit)
            } else {
                val error = body.error
                when (error?.code) {
                    40, 41 -> ResourceResult.Failure(AppError.InvalidCredentials)
                    else -> ResourceResult.Failure(
                        AppError.ServerError(
                            code = error?.code ?: -1,
                            message = error?.message ?: "Erreur serveur",
                        ),
                    )
                }
            }
        } catch (_: IOException) {
            ResourceResult.Failure(AppError.NetworkUnreachable)
        } catch (e: HttpException) {
            when (e.code()) {
                401, 403 -> ResourceResult.Failure(AppError.InvalidCredentials)
                429 -> {
                    val retry = e.response()?.headers()?.get("Retry-After")?.toIntOrNull()
                    ResourceResult.Failure(AppError.RateLimited(retry))
                }
                else -> ResourceResult.Failure(AppError.ServerError(e.code(), e.message()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ResourceResult.Failure(AppError.Unknown(e.message))
        }
    }
}
