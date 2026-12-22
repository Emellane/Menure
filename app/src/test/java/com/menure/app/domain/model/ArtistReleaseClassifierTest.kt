package com.menure.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistReleaseClassifierTest {

    private fun sampleAlbum(
        title: String = "420",
        artistId: String? = "ar-1",
        songCount: Int = 12,
        releaseTypes: List<String> = emptyList(),
        isCompilation: Boolean = false,
    ) = Album(
        id = "al-1",
        title = title,
        artist = "Nedoua",
        artistId = artistId,
        year = 2020,
        songCount = songCount,
        durationSeconds = 2000,
        coverArtId = null,
        isStarred = false,
        releaseTypes = releaseTypes,
        isCompilation = isCompilation,
    )

    @Test
    fun `classifies albums, singles, live, and appearances accurately`() {
        assertEquals(
            ArtistReleaseTab.ALBUMS,
            ArtistReleaseClassifier.classify(sampleAlbum(songCount = 12), "ar-1"),
        )
        assertEquals(
            ArtistReleaseTab.SINGLES,
            ArtistReleaseClassifier.classify(sampleAlbum(releaseTypes = listOf("single"), songCount = 1), "ar-1"),
        )
        assertEquals(
            ArtistReleaseTab.SINGLES,
            ArtistReleaseClassifier.classify(sampleAlbum(songCount = 2), "ar-1"),
        )
        assertEquals(
            ArtistReleaseTab.LIVE,
            ArtistReleaseClassifier.classify(sampleAlbum(title = "Planète Rap (Live)"), "ar-1"),
        )
        assertEquals(
            ArtistReleaseTab.APPEARANCES,
            ArtistReleaseClassifier.classify(sampleAlbum(isCompilation = true), "ar-1"),
        )
        assertEquals(
            ArtistReleaseTab.APPEARANCES,
            ArtistReleaseClassifier.classify(sampleAlbum(artistId = "ar-other"), "ar-1"),
        )
    }

    @Test
    fun `tab ordering keeps favorites first and appearances last`() {
        assertEquals(
            listOf(
                ArtistReleaseTab.FAVORITES,
                ArtistReleaseTab.ALBUMS,
                ArtistReleaseTab.SINGLES,
                ArtistReleaseTab.LIVE,
                ArtistReleaseTab.APPEARANCES,
            ),
            ArtistReleaseTab.entries,
        )
    }
}
