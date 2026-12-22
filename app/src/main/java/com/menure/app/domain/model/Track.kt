package com.menure.app.domain.model

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String?,
    val trackNumber: Int,
    val discNumber: Int,
    val durationSeconds: Int,
    val bitRate: Int?,
    val suffix: String?,
    val coverArtId: String?,
    val isStarred: Boolean,
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
)
