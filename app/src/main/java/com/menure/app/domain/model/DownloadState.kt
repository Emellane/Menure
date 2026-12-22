package com.menure.app.domain.model

enum class DownloadStatus {
    NONE,
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

data class TrackDownloadState(
    val trackId: String,
    val status: DownloadStatus,
    val progress: Int = 0,
    val localPath: String? = null,
    val fileSizeBytes: Long = 0L,
)
