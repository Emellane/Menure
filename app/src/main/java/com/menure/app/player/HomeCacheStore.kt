package com.menure.app.player

import android.content.Context
import com.menure.app.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HomeCacheStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private val mutex = Mutex()
    private val cacheFile by lazy { File(context.cacheDir, CACHE_FILE_NAME) }
    private val tempFile by lazy { File(context.cacheDir, "$CACHE_FILE_NAME.tmp") }

    suspend fun loadMostPlayedTracks(): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            if (!cacheFile.exists()) return@runCatching emptyList()
            json.decodeFromString<List<SavedTrackDto>>(cacheFile.readText())
                .map { it.toDomain() }
        }.getOrDefault(emptyList())
    }

    suspend fun saveMostPlayedTracks(tracks: List<Track>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = json.encodeToString(tracks.map { it.toSavedDto() })
                cacheFile.parentFile?.mkdirs()
                tempFile.writeText(encoded)
                if (!tempFile.renameTo(cacheFile)) {
                    cacheFile.writeText(encoded)
                    tempFile.delete()
                }
            }
        }
    }

    suspend fun clear() = mutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching { tempFile.delete() }
            runCatching { cacheFile.delete() }
        }
    }

    private companion object {
        const val CACHE_FILE_NAME = "home_most_played.json"
    }
}
