package com.menure.app.data.remote.api

import com.menure.app.data.remote.dto.SubsonicEnvelope
import com.menure.app.domain.model.ServerCredentials
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Tag

interface SubsonicApi {
    @GET("rest/ping.view")
    suspend fun ping(
        @Tag credentials: ServerCredentials? = null,
    ): SubsonicEnvelope

    @GET("rest/getArtists.view")
    suspend fun getArtists(): SubsonicEnvelope

    @GET("rest/getArtist.view")
    suspend fun getArtist(
        @Query("id") id: String,
    ): SubsonicEnvelope

    @GET("rest/getAlbum.view")
    suspend fun getAlbum(
        @Query("id") id: String,
    ): SubsonicEnvelope

    @GET("rest/getAlbumList2.view")
    suspend fun getAlbumList2(
        @Query("type") type: String,
        @Query("size") size: Int = 100,
        @Query("offset") offset: Int = 0,
        @Query("genre") genre: String? = null,
    ): SubsonicEnvelope

    @GET("rest/getArtistInfo2.view")
    suspend fun getArtistInfo2(
        @Query("id") id: String,
        @Query("count") count: Int = 15,
    ): SubsonicEnvelope

    @GET("rest/getTopSongs.view")
    suspend fun getTopSongs(
        @Query("artist") artist: String,
        @Query("count") count: Int = 20,
    ): SubsonicEnvelope

    @GET("rest/getSimilarSongs2.view")
    suspend fun getSimilarSongs2(
        @Query("id") id: String,
        @Query("count") count: Int = 40,
    ): SubsonicEnvelope

    @GET("rest/search3.view")
    suspend fun search3(
        @Query("query") query: String,
        @Query("artistCount") artistCount: Int = 100,
        @Query("artistOffset") artistOffset: Int = 0,
        @Query("albumCount") albumCount: Int = 100,
        @Query("albumOffset") albumOffset: Int = 0,
        @Query("songCount") songCount: Int = 100,
        @Query("songOffset") songOffset: Int = 0,
    ): SubsonicEnvelope

    @GET("rest/getPlaylists.view")
    suspend fun getPlaylists(): SubsonicEnvelope

    @GET("rest/getPlaylist.view")
    suspend fun getPlaylist(
        @Query("id") id: String,
    ): SubsonicEnvelope

    @GET("rest/createPlaylist.view")
    suspend fun createPlaylist(
        @Query("name") name: String,
        @Query("songId") songIds: List<String> = emptyList(),
    ): SubsonicEnvelope

    @GET("rest/updatePlaylist.view")
    suspend fun updatePlaylist(
        @Query("playlistId") playlistId: String,
        @Query("name") name: String? = null,
        @Query("songIdToAdd") songIdsToAdd: List<String> = emptyList(),
        @Query("songIndexToRemove") songIndexesToRemove: List<Int> = emptyList(),
    ): SubsonicEnvelope

    @GET("rest/deletePlaylist.view")
    suspend fun deletePlaylist(
        @Query("id") id: String,
    ): SubsonicEnvelope

    @GET("rest/scrobble.view")
    suspend fun scrobble(
        @Query("id") id: String,
        @Query("time") timeMs: Long? = null,
        @Query("submission") submission: Boolean = true,
    ): SubsonicEnvelope

    @GET("rest/star.view")
    suspend fun star(
        @Query("id") id: String? = null,
        @Query("albumId") albumId: String? = null,
        @Query("artistId") artistId: String? = null,
    ): SubsonicEnvelope

    @GET("rest/unstar.view")
    suspend fun unstar(
        @Query("id") id: String? = null,
        @Query("albumId") albumId: String? = null,
        @Query("artistId") artistId: String? = null,
    ): SubsonicEnvelope

    @GET("rest/getLyricsBySongId.view")
    suspend fun getLyricsBySongId(
        @Query("id") id: String,
    ): SubsonicEnvelope

    @GET("rest/getLyrics.view")
    suspend fun getLyrics(
        @Query("artist") artist: String,
        @Query("title") title: String,
    ): SubsonicEnvelope

    @GET("rest/getStarred2.view")
    suspend fun getStarred2(): SubsonicEnvelope

    @GET("rest/getGenres.view")
    suspend fun getGenres(): SubsonicEnvelope

    @GET("rest/getRandomSongs.view")
    suspend fun getRandomSongs(
        @Query("size") size: Int = 40,
    ): SubsonicEnvelope
}
