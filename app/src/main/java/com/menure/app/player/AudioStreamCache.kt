package com.menure.app.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@OptIn(UnstableApi::class)
@Singleton
class AudioStreamCache @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cache: SimpleCache by lazy {
        val cacheDir = File(context.cacheDir, CACHE_DIR_NAME)
        val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
        val dbProvider = StandaloneDatabaseProvider(context)
        SimpleCache(cacheDir, evictor, dbProvider)
    }

    private data class ActivePrefetch(
        val cacheKey: String,
        val writer: CacheWriter,
    )

    private val activePrefetch = AtomicReference<ActivePrefetch?>(null)

    fun createDataSourceFactory(okHttpClient: OkHttpClient): CacheDataSource.Factory {
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        val upstreamFactory = DefaultDataSource.Factory(context, httpFactory)
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun cancelPrefetchIfMatches(cacheKey: String?) {
        while (true) {
            val current = activePrefetch.get() ?: return
            if (cacheKey != null && current.cacheKey != cacheKey) return
            if (activePrefetch.compareAndSet(current, null)) {
                current.writer.cancel()
                return
            }
        }
    }

    suspend fun prefetch(mediaItem: MediaItem, okHttpClient: OkHttpClient) = withContext(Dispatchers.IO) {
        val localConfig = mediaItem.localConfiguration ?: return@withContext
        val uri = localConfig.uri
        if (uri.scheme != "http" && uri.scheme != "https") return@withContext

        val cacheKey = localConfig.customCacheKey?.takeIf { it.isNotBlank() } ?: return@withContext
        val contentLength = ContentMetadata.getContentLength(cache.getContentMetadata(cacheKey))
        val targetBytes = if (contentLength > 0L) minOf(contentLength, PREFETCH_BYTES) else PREFETCH_BYTES
        if (cache.isCached(cacheKey, 0L, targetBytes)) return@withContext

        val dataSpec = DataSpec.Builder()
            .setUri(uri)
            .setKey(cacheKey)
            .setPosition(0L)
            .setLength(PREFETCH_BYTES)
            .build()

        val cacheDataSource = createDataSourceFactory(okHttpClient).createDataSourceForDownloading()
        val writer = CacheWriter(cacheDataSource, dataSpec, null, null)
        val entry = ActivePrefetch(cacheKey, writer)
        activePrefetch.getAndSet(entry)?.writer?.cancel()
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) writer.cancel()
        }
        try {
            writer.cache()
        } catch (e: CancellationException) {
            writer.cancel()
            throw e
        } catch (_: Exception) {
            // Best-effort prefetch; playback will stream directly if prefetch fails
        } finally {
            cancelHandle?.dispose()
            activePrefetch.compareAndSet(entry, null)
        }
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        cancelPrefetchIfMatches(null)
        runCatching {
            cache.keys.toList().forEach { key ->
                cache.removeResource(key)
            }
        }
    }

    private companion object {
        const val CACHE_DIR_NAME = "audio_stream_cache"
        const val MAX_CACHE_BYTES = 256L * 1024L * 1024L // 256 MB LRU
        const val PREFETCH_BYTES = 1_536L * 1024L // 1.5 MB (~45-90s audio) for instant transitions without lock contention
    }
}
