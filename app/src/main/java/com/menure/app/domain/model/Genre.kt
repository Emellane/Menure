package com.menure.app.domain.model

data class Genre(
    val name: String,
    val songCount: Int,
    val albumCount: Int,
)

enum class AlbumSortOrder(
    val label: String,
    val apiType: String,
    val isServerOrdered: Boolean,
) {
    TITLE_ASC("A–Z", "alphabeticalByName", false),
    ARTIST_ASC("Artiste", "alphabeticalByArtist", false),
    YEAR_DESC("Année", "alphabeticalByName", false),
    NEWEST("Ajoutés récemment", "newest", true),
    FREQUENT("Les plus écoutés", "frequent", true),
}
