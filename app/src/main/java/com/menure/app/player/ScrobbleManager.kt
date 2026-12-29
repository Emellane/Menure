package com.menure.app.player

import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

@Singleton
class ScrobbleManager @Inject constructor(
    private val libraryRepository: LibraryRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val stateLock = Any()
    private var lastStartedTrackId: String? = null
    private var scrobbledTrackId: String? = null
    private var lastPositionMs: Long = 0L

    fun reset() {
        synchronized(stateLock) {
            lastStartedTrackId = null
            scrobbledTrackId = null
            lastPositionMs = 0L
        }
    }

    fun onTrackStarted(track: Track) {
        val shouldSend = synchronized(stateLock) {
            if (lastStartedTrackId == track.id) return@synchronized false
            lastStartedTrackId = track.id
            scrobbledTrackId = null
            lastPositionMs = 0L
            true
        }
        if (shouldSend) sendNowPlaying(track)
    }

    fun onProgress(track: Track, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        var shouldSendNowPlaying = false
        var shouldSubmit = false
        synchronized(stateLock) {
            // Detect REPEAT_MODE_ONE wrap-around back to start after a completed scrobble
            if (scrobbledTrackId == track.id && lastPositionMs >= MIN_PLAY_MS && positionMs < REPEAT_RESET_MS) {
                scrobbledTrackId = null
                shouldSendNowPlaying = true
            }
            lastPositionMs = positionMs
            if (scrobbledTrackId != track.id) {
                val thresholdMs = min(durationMs / 2L, FOUR_MINUTES_MS)
                if (positionMs >= thresholdMs && positionMs >= MIN_PLAY_MS) {
                    scrobbledTrackId = track.id
                    shouldSubmit = true
                }
            }
        }
        if (shouldSendNowPlaying) sendNowPlaying(track)
        if (shouldSubmit) {
            val now = System.currentTimeMillis()
            scope.launch {
                libraryRepository.scrobble(
                    trackId = track.id,
                    timestampMs = now,
                    submission = true,
                )
            }
        }
    }

    private fun sendNowPlaying(track: Track) {
        val now = System.currentTimeMillis()
        scope.launch {
            libraryRepository.scrobble(
                trackId = track.id,
                timestampMs = now,
                submission = false,
            )
        }
    }

    private companion object {
        const val FOUR_MINUTES_MS = 240_000L
        const val MIN_PLAY_MS = 10_000L
        const val REPEAT_RESET_MS = 3_000L
    }
}
