package com.menure.app.player

import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.Track
import com.menure.app.domain.repository.LibraryRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ScrobbleManagerTest {

    private fun sampleTrack(id: String = "t-1") = Track(
        id = id,
        title = "Track",
        artist = "Artist",
        album = "Album",
        albumId = "al-1",
        trackNumber = 1,
        discNumber = 1,
        durationSeconds = 180,
        bitRate = 320,
        suffix = "flac",
        coverArtId = "al-1",
        isStarred = false,
    )

    @Test
    fun `scrobble submits once past half duration and re-scrobbles on repeat wrap-around`() = runBlocking {
        val repo = mockk<LibraryRepository>(relaxed = true)
        coEvery { repo.scrobble(any(), any(), any()) } returns ResourceResult.Success(Unit)

        val manager = ScrobbleManager(repo)
        val track = sampleTrack("t-repeat")

        manager.onTrackStarted(track)
        manager.onProgress(track, positionMs = 95_000L, durationMs = 180_000L)
        manager.onProgress(track, positionMs = 120_000L, durationMs = 180_000L)
        delay(100L)

        coVerify(exactly = 1) { repo.scrobble("t-repeat", any(), submission = false) }
        coVerify(exactly = 1) { repo.scrobble("t-repeat", any(), submission = true) }

        // Simulate REPEAT_MODE_ONE wrapping back to 0:00 and passing 50% again
        manager.onProgress(track, positionMs = 500L, durationMs = 180_000L)
        manager.onProgress(track, positionMs = 95_000L, durationMs = 180_000L)
        delay(100L)

        coVerify(exactly = 2) { repo.scrobble("t-repeat", any(), submission = false) }
        coVerify(exactly = 2) { repo.scrobble("t-repeat", any(), submission = true) }
    }
}
