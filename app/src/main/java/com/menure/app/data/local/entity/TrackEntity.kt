package com.menure.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["albumId"]),
        Index(value = ["title"]),
        Index(value = ["isStarred"]),
    ],
)
data class TrackEntity(
    @PrimaryKey val id: String,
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
