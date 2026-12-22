package com.menure.app.data.remote.lyrics

import com.menure.app.domain.model.Lyrics
import com.menure.app.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class LrcLibResponse(
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
    val instrumental: Boolean = false,
)

@Serializable
private data class LyricsOvhResponse(
    val lyrics: String? = null,
)

@Singleton
class ExternalLyricsProvider @Inject constructor(
    private val json: Json,
) {
    // Dedicated plain client with NO SubsonicAuthInterceptor so server credentials never leak
    private val plainClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLyrics(track: Track): Lyrics? = withContext(Dispatchers.IO) {
        val cleanedTitle = LrcParser.cleanTitleForSearch(track.title)
        val primaryArtist = track.artist.split(",", "&", "feat.", "ft.", ignoreCase = true)
            .firstOrNull()?.trim().orEmpty().ifBlank { track.artist }

        // 1. LRCLIB exact match
        fetchFromLrcLibGet(cleanedTitle, primaryArtist, track.album, track.durationSeconds)
            ?.let { return@withContext it }

        // 2. LRCLIB fuzzy search (very effective for rap/hip-hop with feat. or remixes)
        fetchFromLrcLibSearch(cleanedTitle, primaryArtist)
            ?.let { return@withContext it }

        // 3. lyrics.ovh fallback (plain lyrics)
        fetchFromLyricsOvh(primaryArtist, cleanedTitle)
    }

    private fun fetchFromLrcLibGet(
        title: String,
        artist: String,
        album: String,
        durationSeconds: Int,
    ): Lyrics? = runCatching {
        val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
        if (album.isNotBlank()) {
            urlBuilder.addQueryParameter("album_name", album)
        }
        if (durationSeconds > 0) {
            urlBuilder.addQueryParameter("duration", durationSeconds.toString())
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
            .build()

        plainClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string() ?: return@use null
            val dto = json.decodeFromString<LrcLibResponse>(body)
            dto.toDomainLyrics()
        }
    }.getOrNull()

    private fun fetchFromLrcLibSearch(
        title: String,
        artist: String,
    ): Lyrics? = runCatching {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        plainClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string() ?: return@use null
            val results = json.decodeFromString<List<LrcLibResponse>>(body)
            val best = results.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
                ?: results.firstOrNull { !it.plainLyrics.isNullOrBlank() }
            best?.toDomainLyrics()
        }
    }.getOrNull()

    private fun fetchFromLyricsOvh(
        artist: String,
        title: String,
    ): Lyrics? = runCatching {
        val url = "https://api.lyrics.ovh/v1".toHttpUrl().newBuilder()
            .addPathSegment(artist)
            .addPathSegment(title)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        plainClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string() ?: return@use null
            val dto = json.decodeFromString<LyricsOvhResponse>(body)
            dto.lyrics?.let(LrcParser::parsePlainText)
        }
    }.getOrNull()

    private fun LrcLibResponse.toDomainLyrics(): Lyrics? {
        if (!syncedLyrics.isNullOrBlank()) {
            LrcParser.parseSyncedLrc(syncedLyrics)?.let { return it }
        }
        if (!plainLyrics.isNullOrBlank()) {
            return LrcParser.parsePlainText(plainLyrics)
        }
        return null
    }

    private companion object {
        const val USER_AGENT = "Menure/0.1.0 (Android Navidrome Client)"
    }
}
