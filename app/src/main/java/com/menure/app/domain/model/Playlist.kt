package com.menure.app.domain.model

data class Playlist(
    val id: String,
    val name: String,
    val songCount: Int,
    val durationSeconds: Int,
    val coverArtId: String?,
    val comment: String? = null,
)
