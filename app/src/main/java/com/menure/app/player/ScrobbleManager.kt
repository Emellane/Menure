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

    private var lastStartedTrackId: String? = null
    private var scrobbledTrackId: String? = null
    private var lastPositionMs: Long = 0L

    fun onTrackStarted(track: Track) {
        if (lastStartedTrackId == track.id) return
        lastStartedTrackId = track.id
        scrobbledTrackId = null
        lastPositionMs = 0L
        sendNowPlaying(track)
    }

    fun onProgress(track: Track, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        // Detect REPEAT_MODE_ONE wrap-around back to start after a completed scrobble
        if (scrobbledTrackId == track.id && lastPositionMs >= MIN_PLAY_MS && positionMs < REPEAT_RESET_MS) {
            scrobbledTrackId = null
            sendNowPlaying(track)
        }
        lastPositionMs = positionMs
        if (scrobbledTrackId == track.id) return
        val thresholdMs = min(durationMs / 2L, FOUR_MINUTES_MS)
        if (positionMs >= thresholdMs && positionMs >= MIN_PLAY_MS) {
            scrobbledTrackId = track.id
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
