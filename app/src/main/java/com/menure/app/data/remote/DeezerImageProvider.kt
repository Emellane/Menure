package com.menure.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeezerImageProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val artistImageCache = ConcurrentHashMap<String, String>()
    private val albumCoverCache = ConcurrentHashMap<String, String>()

    suspend fun findArtistImageUrl(artistName: String): String? {
        val cleaned = artistName.trim()
        if (cleaned.length < 2) return null

        val key = normalize(cleaned)
        if (key.isEmpty()) return null
        artistImageCache[key]?.let { cached ->
            return cached.ifEmpty { null }
        }

        val resolved = withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://api.deezer.com/search/artist".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", cleaned)
                    .addQueryParameter("limit", "6")
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    val body = response.body?.string() ?: return@runCatching null
                    parseBestArtistImage(body, cleaned)
                }
            }.getOrNull()
        }

        artistImageCache[key] = resolved.orEmpty()
        return resolved
    }

    suspend fun findAlbumCoverUrl(
        albumTitle: String,
        artistName: String? = null,
    ): String? {
        val cleanTitle = cleanReleaseTitle(albumTitle)
        val cleanArtist = artistName?.trim()?.takeIf { it.length >= 2 }
        if (cleanTitle.length < 2) return null

        val cacheKey = "${normalize(cleanArtist.orEmpty())}|${normalize(cleanTitle)}"
        albumCoverCache[cacheKey]?.let { cached ->
            return cached.ifEmpty { null }
        }

        val query = if (cleanArtist != null) "$cleanArtist $cleanTitle" else cleanTitle
        val resolved = withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://api.deezer.com/search/album".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", query)
                    .addQueryParameter("limit", "8")
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    val body = response.body?.string() ?: return@runCatching null
                    parseBestAlbumCover(body, cleanTitle, cleanArtist)
                }
            }.getOrNull()
        }

        albumCoverCache[cacheKey] = resolved.orEmpty()
        return resolved
    }

    private fun parseBestArtistImage(jsonBody: String, targetName: String): String? {
        val root = JSONObject(jsonBody)
        val data = root.optJSONArray("data") ?: return null
        if (data.length() == 0) return null

        val normalizedTarget = normalize(targetName)
        var bestMatch: JSONObject? = null
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val normItem = normalize(item.optString("name"))
            if (normItem == normalizedTarget) {
                bestMatch = item
                break
            }
            if (bestMatch == null && normItem.isNotEmpty() &&
                (normItem.contains(normalizedTarget) || normalizedTarget.contains(normItem))
            ) {
                bestMatch = item
            }
        }
        val candidate = bestMatch ?: return null

        return listOf(
            candidate.optString("picture_xl"),
            candidate.optString("picture_big"),
            candidate.optString("picture_medium"),
        ).firstOrNull { raw ->
            raw.isNotBlank() &&
                raw.startsWith("http", ignoreCase = true) &&
                !raw.contains("/images/artist//", ignoreCase = true)
        }?.replaceFirst("http://", "https://")
    }

    private fun parseBestAlbumCover(
        jsonBody: String,
        targetTitle: String,
        targetArtist: String?,
    ): String? {
        val root = JSONObject(jsonBody)
        val data = root.optJSONArray("data") ?: return null
        if (data.length() == 0) return null

        val normTitle = normalize(targetTitle)
        val normArtist = targetArtist?.let(::normalize)?.takeIf { it.isNotEmpty() }
        if (normTitle.isEmpty()) return null

        var bestMatch: JSONObject? = null
        var bestScore = 0

        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val itemTitle = normalize(cleanReleaseTitle(item.optString("title")))
            val itemArtist = normalize(item.optJSONObject("artist")?.optString("name").orEmpty())
            if (itemTitle.isEmpty()) continue

            val titleMatches = itemTitle == normTitle ||
                (normTitle.length >= 4 && (itemTitle.contains(normTitle) || normTitle.contains(itemTitle)))
            if (!titleMatches) continue

            val artistMatches = when {
                normArtist == null -> true
                itemArtist.isEmpty() -> false
                itemArtist == normArtist -> true
                itemArtist.contains(normArtist) || normArtist.contains(itemArtist) -> true
                else -> false
            }
            if (!artistMatches) continue

            val score = (if (itemTitle == normTitle) 4 else 2) +
                (if (normArtist != null && itemArtist == normArtist) 4 else 1)
            if (score > bestScore) {
                bestScore = score
                bestMatch = item
            }
        }

        val candidate = bestMatch ?: return null
        return listOf(
            candidate.optString("cover_xl"),
            candidate.optString("cover_big"),
            candidate.optString("cover_medium"),
        ).firstOrNull { raw ->
            raw.isNotBlank() &&
                raw.startsWith("http", ignoreCase = true) &&
                !raw.contains("/images/cover//", ignoreCase = true)
        }?.replaceFirst("http://", "https://")
    }

    private fun cleanReleaseTitle(raw: String): String =
        raw.replace(Regex("\\s*[(\\[](?:feat\\.|ft\\.|deluxe|remaster|edition|bonus|explicit)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
    }
}
