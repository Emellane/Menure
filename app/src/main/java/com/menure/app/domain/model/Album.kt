package com.menure.app.domain.model

data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String?,
    val year: Int?,
    val songCount: Int,
    val durationSeconds: Int,
    val coverArtId: String?,
    val isStarred: Boolean,
    val releaseTypes: List<String> = emptyList(),
    val isCompilation: Boolean = false,
)
