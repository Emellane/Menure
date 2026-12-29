package com.menure.app.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.menure.app.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SavedTrackDto(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 1,
    val durationSeconds: Int = 0,
    val bitRate: Int? = null,
    val suffix: String? = null,
    val coverArtId: String? = null,
    val isStarred: Boolean = false,
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
)

@Serializable
data class SavedPlaybackSession(
    val tracks: List<SavedTrackDto>,
    val currentIndex: Int,
    val positionMs: Long,
)

@Singleton
class PlaybackSessionStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) {
    private val mutex = Mutex()
    private val clearGeneration = AtomicLong(0L)

    suspend fun save(queue: List<Track>, currentIndex: Int, positionMs: Long) = withContext(Dispatchers.IO) {
        if (queue.isEmpty()) {
            clear()
            return@withContext
        }
        val genAtStart = clearGeneration.get()
        val safeIndex = currentIndex.coerceIn(0, queue.lastIndex)
        val windowStart = if (queue.size <= MAX_SAVED_TRACKS) {
            0
        } else {
            (safeIndex - MAX_SAVED_TRACKS / 2).coerceIn(0, queue.size - MAX_SAVED_TRACKS)
        }
        val windowEnd = (windowStart + MAX_SAVED_TRACKS).coerceAtMost(queue.size)
        val capped = queue.subList(windowStart, windowEnd)
        val cappedIndex = (safeIndex - windowStart).coerceIn(0, capped.lastIndex)
        val payload = SavedPlaybackSession(
            tracks = capped.map { it.toSavedDto() },
            currentIndex = cappedIndex,
            positionMs = positionMs.coerceAtLeast(0L),
        )
        runCatching {
            val encoded = json.encodeToString(payload)
            mutex.withLock {
                if (clearGeneration.get() != genAtStart) return@withLock
                dataStore.edit { prefs ->
                    prefs[KEY_SAVED_SESSION] = encoded
                }
            }
        }
    }

    suspend fun load(): Pair<List<Track>, Pair<Int, Long>>? = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val raw = dataStore.data.first()[KEY_SAVED_SESSION] ?: return@runCatching null
                val session = json.decodeFromString<SavedPlaybackSession>(raw)
                if (session.tracks.isEmpty()) return@runCatching null
                val tracks = session.tracks.map { it.toDomain() }
                val safeIndex = session.currentIndex.coerceIn(0, tracks.lastIndex)
                tracks to (safeIndex to session.positionMs.coerceAtLeast(0L))
            }.getOrNull()
        }
    }

    suspend fun clear() {
        clearGeneration.incrementAndGet()
        mutex.withLock {
            runCatching {
                dataStore.edit { prefs ->
                    prefs.remove(KEY_SAVED_SESSION)
                }
            }
        }
    }

    private companion object {
        val KEY_SAVED_SESSION = stringPreferencesKey("saved_playback_session_v1")
        const val MAX_SAVED_TRACKS = 200
    }
}

internal fun Track.toSavedDto() = SavedTrackDto(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    trackNumber = trackNumber,
    discNumber = discNumber,
    durationSeconds = durationSeconds,
    bitRate = bitRate,
    suffix = suffix,
    coverArtId = coverArtId,
    isStarred = isStarred,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
)

internal fun SavedTrackDto.toDomain() = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    trackNumber = trackNumber,
    discNumber = discNumber,
    durationSeconds = durationSeconds,
    bitRate = bitRate,
    suffix = suffix,
    coverArtId = coverArtId,
    isStarred = isStarred,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
)
