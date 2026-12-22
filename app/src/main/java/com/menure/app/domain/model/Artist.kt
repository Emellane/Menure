package com.menure.app.domain.model

data class Artist(
    val id: String,
    val name: String,
    val albumCount: Int,
    val coverArtId: String?,
    val isStarred: Boolean = false,
)
