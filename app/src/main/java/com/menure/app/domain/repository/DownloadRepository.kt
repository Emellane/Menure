package com.menure.app.domain.repository

import com.menure.app.domain.model.Track
import com.menure.app.domain.model.TrackDownloadState
import kotlinx.coroutines.flow.Flow

interface DownloadRepository {
    fun observeDownloads(): Flow<Map<String, TrackDownloadState>>
    suspend fun getLocalPathIfDownloaded(trackId: String): String?
    suspend fun getCompletedLocalPaths(): Map<String, String>
    suspend fun enqueueTrack(track: Track)
    suspend fun enqueueTracks(tracks: List<Track>)
    suspend fun removeTrackDownload(trackId: String)
    suspend fun removeAllDownloads()
}
