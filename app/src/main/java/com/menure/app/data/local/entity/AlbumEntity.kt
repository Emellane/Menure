package com.menure.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "albums",
    indices = [
        Index(value = ["artistId"]),
        Index(value = ["title"]),
        Index(value = ["isStarred"]),
    ],
)
data class AlbumEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val artistId: String?,
    val year: Int?,
    val songCount: Int,
    val durationSeconds: Int,
    val coverArtId: String?,
    val isStarred: Boolean,
    val releaseTypesRaw: String = "",
    val isCompilation: Boolean = false,
)
