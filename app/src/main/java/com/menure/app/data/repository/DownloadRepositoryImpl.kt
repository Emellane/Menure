package com.menure.app.data.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.menure.app.data.local.dao.DownloadDao
import com.menure.app.data.local.entity.DownloadEntity
import com.menure.app.domain.model.DownloadStatus
import com.menure.app.domain.model.Track
import com.menure.app.domain.model.TrackDownloadState
import com.menure.app.domain.repository.DownloadRepository
import com.menure.app.worker.TrackDownloadWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
) : DownloadRepository {

    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    override fun observeDownloads(): Flow<Map<String, TrackDownloadState>> =
        downloadDao.observeAll().map { entities ->
            entities.associate { entity ->
                val status = runCatching { DownloadStatus.valueOf(entity.status) }
                    .getOrDefault(DownloadStatus.NONE)
                entity.trackId to TrackDownloadState(
                    trackId = entity.trackId,
                    status = status,
                    progress = entity.progress,
                    localPath = entity.localPath,
                    fileSizeBytes = entity.fileSizeBytes,
                )
            }
        }

    override suspend fun getLocalPathIfDownloaded(trackId: String): String? = withContext(Dispatchers.IO) {
        val path = downloadDao.getCompletedLocalPath(trackId) ?: return@withContext null
        if (File(path).exists()) path else null
    }

    override suspend fun getCompletedLocalPaths(): Map<String, String> = withContext(Dispatchers.IO) {
        downloadDao.getAllCompleted()
            .mapNotNull { entity ->
                val path = entity.localPath?.takeIf { File(it).exists() } ?: return@mapNotNull null
                entity.trackId to path
            }
            .toMap()
    }

    override suspend fun enqueueTrack(track: Track) = withContext(Dispatchers.IO) {
        val existing = downloadDao.getByTrackId(track.id)
        when (existing?.status) {
            DownloadStatus.COMPLETED.name -> {
                if (existing.localPath?.let { File(it).exists() } == true) return@withContext
            }
            DownloadStatus.QUEUED.name,
            DownloadStatus.DOWNLOADING.name,
            -> return@withContext
        }

        val queuedEntity = DownloadEntity(
            trackId = track.id,
            status = DownloadStatus.QUEUED.name,
            progress = 0,
            localPath = null,
            fileSizeBytes = 0L,
        )
        if (existing == null) {
            val inserted = downloadDao.insertIfAbsent(queuedEntity)
            if (inserted == -1L) return@withContext
        } else {
            downloadDao.updateIfPresent(
                trackId = track.id,
                status = queuedEntity.status,
                progress = queuedEntity.progress,
                localPath = queuedEntity.localPath,
                fileSizeBytes = queuedEntity.fileSizeBytes,
            )
        }

        val request = OneTimeWorkRequestBuilder<TrackDownloadWorker>()
            .addTag(TAG_TRACK_DOWNLOAD)
            .setInputData(
                workDataOf(
                    TrackDownloadWorker.KEY_TRACK_ID to track.id,
                    TrackDownloadWorker.KEY_SUFFIX to (track.suffix ?: "audio"),
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(track.id),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    override suspend fun enqueueTracks(tracks: List<Track>) {
        tracks.forEach { enqueueTrack(it) }
    }

    override suspend fun removeTrackDownload(trackId: String) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(uniqueWorkName(trackId))
        val existing = downloadDao.getByTrackId(trackId)
        downloadDao.deleteByTrackId(trackId)
        existing?.localPath?.let { File(it).delete() }
        val hashedPrefix = "${TrackDownloadWorker.hashedFileStem(trackId)}."
        val downloadsDir = File(context.filesDir, "downloads")
        downloadsDir.listFiles()?.forEach { file ->
            if (file.name.startsWith(hashedPrefix)) {
                file.delete()
            }
        }
        Unit
    }

    override suspend fun removeAllDownloads() = withContext(Dispatchers.IO) {
        workManager.cancelAllWorkByTag(TAG_TRACK_DOWNLOAD)
        File(context.filesDir, "downloads").deleteRecursively()
        downloadDao.clearAll()
    }

    private fun uniqueWorkName(trackId: String): String = "download_track_$trackId"

    private companion object {
        const val TAG_TRACK_DOWNLOAD = "menure_track_download"
    }
}
