package com.menure.app.player

import androidx.media3.common.Player
import com.menure.app.domain.model.Track

data class PlaybackState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val isCasting: Boolean = false,
    val castDeviceName: String? = null,
    val castVolume: Float = 0.5f,
    val isCastMuted: Boolean = false,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerEndOfTrack: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val skipSilenceEnabled: Boolean = false,
    val isCurrentTrackOffline: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasSleepTimer: Boolean
        get() = sleepTimerRemainingMs != null || sleepTimerEndOfTrack
    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}
