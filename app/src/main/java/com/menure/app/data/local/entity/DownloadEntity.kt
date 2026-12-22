package com.menure.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val trackId: String,
    val status: String,
    val progress: Int,
    val localPath: String?,
    val fileSizeBytes: Long,
)
