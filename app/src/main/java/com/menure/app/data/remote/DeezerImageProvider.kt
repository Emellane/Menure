package com.menure.app.data.remote

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeezerImageProvider(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private data class CacheEntry(
        val url: String,
        val updatedAtMs: Long,
    )

    private sealed interface LookupResult {
        data class Found(val url: String) : LookupResult
        data object NotFound : LookupResult
        data object TransientError : LookupResult
    }

    private val artistImageCache = object : LinkedHashMap<String, CacheEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_DISK_ENTRIES
    }
    private val albumCoverCache = object : LinkedHashMap<String, CacheEntry>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_DISK_ENTRIES
    }

    private val cacheLock = Any()
    private val persistMutex = Mutex()
    private val cacheFile by lazy { File(context.cacheDir, CACHE_FILE_NAME) }
    private val cacheTempFile by lazy { File(context.cacheDir, "$CACHE_FILE_NAME.tmp") }

    @Volatile
    private var diskLoaded = false

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
    ) : this(context, okHttpClient, { System.currentTimeMillis() })

    private fun ensureDiskLoaded() {
        if (diskLoaded) return
        synchronized(cacheLock) {
            if (diskLoaded) return
            runCatching {
                if (cacheFile.exists()) {
                    val root = JSONObject(cacheFile.readText())
                    readCacheObject(root.optJSONObject("artists"), artistImageCache)
                    readCacheObject(root.optJSONObject("albums"), albumCoverCache)
                }
            }
            diskLoaded = true
        }
    }

    private fun readCacheObject(obj: JSONObject?, target: LinkedHashMap<String, CacheEntry>) {
        if (obj == null) return
        val now = nowMs()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val entryObj = obj.optJSONObject(k)
            if (entryObj != null) {
                val url = entryObj.optString("u")
                val ts = entryObj.optLong("t", 0L)
                if (!isExpired(url, ts, now)) {
                    target[k] = CacheEntry(url, ts)
                }
            } else {
                // Backward compatibility with previous plain string format
                val raw = obj.optString(k)
                if (raw.isNotBlank()) {
                    target[k] = CacheEntry(raw, now)
                }
            }
        }
    }

    private fun isExpired(url: String, updatedAtMs: Long, now: Long): Boolean {
        val age = (now - updatedAtMs).coerceAtLeast(0L)
        return if (url.isEmpty()) age >= NEGATIVE_TTL_MS else age >= POSITIVE_TTL_MS
    }

    private fun getCached(map: LinkedHashMap<String, CacheEntry>, key: String): Pair<Boolean, String?> {
        val now = nowMs()
        synchronized(cacheLock) {
            val entry = map[key] ?: return false to null
            if (isExpired(entry.url, entry.updatedAtMs, now)) {
                map.remove(key)
                return false to null
            }
            return true to entry.url.ifEmpty { null }
        }
    }

    private suspend fun putAndPersist(map: LinkedHashMap<String, CacheEntry>, key: String, url: String) {
        synchronized(cacheLock) {
            map[key] = CacheEntry(url = url, updatedAtMs = nowMs())
        }
        persistDiskCache()
    }

    private suspend fun persistDiskCache() = persistMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val artistsJson = JSONObject()
                val albumsJson = JSONObject()
                synchronized(cacheLock) {
                    artistImageCache.forEach { (k, v) ->
                        artistsJson.put(k, JSONObject().put("u", v.url).put("t", v.updatedAtMs))
                    }
                    albumCoverCache.forEach { (k, v) ->
                        albumsJson.put(k, JSONObject().put("u", v.url).put("t", v.updatedAtMs))
                    }
                }
                val root = JSONObject()
                    .put("artists", artistsJson)
                    .put("albums", albumsJson)
                cacheFile.parentFile?.mkdirs()
                cacheTempFile.writeText(root.toString())
                if (!cacheTempFile.renameTo(cacheFile)) {
                    cacheFile.writeText(root.toString())
                    cacheTempFile.delete()
                }
            }
        }
    }

    suspend fun clear() = persistMutex.withLock {
        withContext(Dispatchers.IO) {
            synchronized(cacheLock) {
                artistImageCache.clear()
                albumCoverCache.clear()
                diskLoaded = true
            }
            runCatching { cacheTempFile.delete() }
            runCatching { cacheFile.delete() }
        }
    }

    suspend fun findArtistImageUrl(artistName: String): String? {
        val cleaned = artistName.trim()
        if (cleaned.length < 2) return null

        val key = normalize(cleaned)
        if (key.isEmpty()) return null
        withContext(Dispatchers.IO) { ensureDiskLoaded() }
        val (hit, cachedUrl) = getCached(artistImageCache, key)
        if (hit) return cachedUrl

        val result = withContext(Dispatchers.IO) {
            fetchArtistImage(cleaned)
        }

        return when (result) {
            is LookupResult.Found -> {
                putAndPersist(artistImageCache, key, result.url)
                result.url
            }

            LookupResult.NotFound -> {
                putAndPersist(artistImageCache, key, "")
                null
            }

            LookupResult.TransientError -> null
        }
    }

    suspend fun findAlbumCoverUrl(
        albumTitle: String,
        artistName: String? = null,
    ): String? {
        val cleanTitle = cleanReleaseTitle(albumTitle)
        val cleanArtist = artistName?.trim()?.takeIf { it.length >= 2 }
        if (cleanTitle.length < 2) return null

        val cacheKey = "${normalize(cleanArtist.orEmpty())}|${normalize(cleanTitle)}"
        withContext(Dispatchers.IO) { ensureDiskLoaded() }
        val (hit, cachedUrl) = getCached(albumCoverCache, cacheKey)
        if (hit) return cachedUrl

        val query = if (cleanArtist != null) "$cleanArtist $cleanTitle" else cleanTitle
        val result = withContext(Dispatchers.IO) {
            fetchAlbumCover(query, cleanTitle, cleanArtist)
        }

        return when (result) {
            is LookupResult.Found -> {
                putAndPersist(albumCoverCache, cacheKey, result.url)
                result.url
            }

            LookupResult.NotFound -> {
                putAndPersist(albumCoverCache, cacheKey, "")
                null
            }

            LookupResult.TransientError -> null
        }
    }

    private fun fetchArtistImage(cleaned: String): LookupResult = runCatching {
        val url = "$API_BASE_URL/search/artist".toHttpUrl()
            .newBuilder()
            .addQueryParameter("q", cleaned)
            .addQueryParameter("limit", "6")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use LookupResult.TransientError
            val body = response.body?.string() ?: return@use LookupResult.TransientError
            val parsed = parseBestArtistImage(body, cleaned)
            if (parsed != null) LookupResult.Found(parsed) else LookupResult.NotFound
        }
    }.getOrDefault(LookupResult.TransientError)

    private fun fetchAlbumCover(
        query: String,
        cleanTitle: String,
        cleanArtist: String?,
    ): LookupResult = runCatching {
        val url = "$API_BASE_URL/search/album".toHttpUrl()
            .newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("limit", "8")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use LookupResult.TransientError
            val body = response.body?.string() ?: return@use LookupResult.TransientError
            val parsed = parseBestAlbumCover(body, cleanTitle, cleanArtist)
            if (parsed != null) LookupResult.Found(parsed) else LookupResult.NotFound
        }
    }.getOrDefault(LookupResult.TransientError)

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

    internal companion object {
        const val CACHE_FILE_NAME = "deezer_image_cache.json"
        const val MAX_DISK_ENTRIES = 500
        const val NEGATIVE_TTL_MS = 7L * 24 * 60 * 60 * 1000 // 7 days
        const val POSITIVE_TTL_MS = 30L * 24 * 60 * 60 * 1000 // 30 days
        internal var API_BASE_URL = "https://api.deezer.com"
    }
}
