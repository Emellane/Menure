package com.menure.app.data.remote.lyrics

import com.menure.app.domain.model.Lyrics
import com.menure.app.domain.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
        val fullArtist = track.artist.trim()
        val primaryArtist = fullArtist
            .split(Regex("\\s+(?:feat\\.?|ft\\.?|featuring)\\s+", RegexOption.IGNORE_CASE))
            .firstOrNull()?.trim().orEmpty().ifBlank { fullArtist }
        val artistCandidates = listOf(fullArtist, primaryArtist)
            .filter { it.isNotBlank() }
            .distinct()

        // 1. LRCLIB exact match (try full artist first so "Tyler, The Creator" / "Simon & Garfunkel" stay intact)
        for (artist in artistCandidates) {
            fetchFromLrcLibGet(cleanedTitle, artist, track.album, track.durationSeconds)
                ?.let { return@withContext it }
        }

        // 2. LRCLIB fuzzy search (very effective for rap/hip-hop with feat. or remixes)
        fetchFromLrcLibSearch(cleanedTitle, primaryArtist)
            ?.let { return@withContext it }

        // 3. lyrics.ovh fallback (plain lyrics)
        fetchFromLyricsOvh(primaryArtist, cleanedTitle)
    }

    private suspend fun fetchFromLrcLibGet(
        title: String,
        artist: String,
        album: String,
        durationSeconds: Int,
    ): Lyrics? = try {
        val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
        if (album.isNotBlank()) {
            urlBuilder.addQueryParameter("album_name", album)
        }
        if (durationSeconds > 0) {
            urlBuilder.addQueryParameter("duration", durationSeconds.toString())
        }

        val dto = executeJsonGet<LrcLibResponse>(urlBuilder.build()) ?: return null
        dto.toDomainLyrics()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun fetchFromLrcLibSearch(
        title: String,
        artist: String,
    ): Lyrics? = try {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()

        val results = executeJsonGet<List<LrcLibResponse>>(url) ?: return null
        val best = results.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
            ?: results.firstOrNull { !it.plainLyrics.isNullOrBlank() }
        best?.toDomainLyrics()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun fetchFromLyricsOvh(
        artist: String,
        title: String,
    ): Lyrics? = try {
        val url = "https://api.lyrics.ovh/v1".toHttpUrl().newBuilder()
            .addPathSegment(artist)
            .addPathSegment(title)
            .build()

        val dto = executeJsonGet<LyricsOvhResponse>(url) ?: return null
        dto.lyrics?.let(LrcParser::parsePlainText)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend inline fun <reified T> executeJsonGet(url: okhttp3.HttpUrl): T? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        val body = awaitResponseBody(request) ?: return null
        return json.decodeFromString<T>(body)
    }

    private suspend fun awaitResponseBody(request: Request): String? =
        suspendCancellableCoroutine { cont ->
            val call = plainClient.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (!cont.isActive) return
                        try {
                            if (!it.isSuccessful) {
                                cont.resume(null)
                            } else {
                                cont.resume(it.body?.string())
                            }
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                    }
                }
            })
        }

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
