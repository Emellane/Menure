package com.menure.app.domain.model

enum class ArtistReleaseTab(val label: String) {
    FAVORITES("Favoris"),
    ALBUMS("Albums"),
    SINGLES("Singles"),
    LIVE("Live"),
    APPEARANCES("Apparitions"),
}

object ArtistReleaseClassifier {

    fun classify(album: Album, artistId: String): ArtistReleaseTab {
        val types = album.releaseTypes.map { it.lowercase() }
        return when {
            album.isCompilation ||
                "compilation" in types ||
                (album.artistId != null && album.artistId != artistId) -> ArtistReleaseTab.APPEARANCES

            "live" in types ||
                album.title.contains("live", ignoreCase = true) ||
                album.title.contains("concert", ignoreCase = true) -> ArtistReleaseTab.LIVE

            "single" in types ||
                "ep" in types ||
                (types.isEmpty() && album.songCount in 1..3) -> ArtistReleaseTab.SINGLES

            else -> ArtistReleaseTab.ALBUMS
        }
    }
}
