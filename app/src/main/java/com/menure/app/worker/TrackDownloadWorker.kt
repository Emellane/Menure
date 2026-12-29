package com.menure.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.menure.app.data.local.dao.DownloadDao
import com.menure.app.data.local.entity.DownloadEntity
import com.menure.app.data.preferences.StreamQuality
import com.menure.app.data.remote.SubsonicUrlBuilder
import com.menure.app.domain.model.DownloadStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

@HiltWorker
class TrackDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val okHttpClient: OkHttpClient,
    private val urlBuilder: SubsonicUrlBuilder,
    private val downloadDao: DownloadDao,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val trackId = inputData.getString(KEY_TRACK_ID) ?: return@withContext Result.failure()
        val rawSuffix = inputData.getString(KEY_SUFFIX)?.takeIf { it.isNotBlank() } ?: "audio"

        val safeTrackId = hashedFileStem(trackId)
        val safeSuffix = sanitizeFileComponent(rawSuffix)?.take(10) ?: "audio"

        val downloadsDir = File(applicationContext.filesDir, "downloads").apply { mkdirs() }
        val canonicalDir = downloadsDir.canonicalPath + File.separator
        val targetFile = File(downloadsDir, "$safeTrackId.$safeSuffix")
        val tempFile = File(downloadsDir, "$safeTrackId.$safeSuffix.tmp")
        if (!targetFile.canonicalPath.startsWith(canonicalDir) ||
            !tempFile.canonicalPath.startsWith(canonicalDir)
        ) {
            return@withContext Result.failure()
        }

        if (isStopped || downloadDao.updateIfPresent(
                trackId = trackId,
                status = DownloadStatus.DOWNLOADING.name,
                progress = 0,
                localPath = null,
                fileSizeBytes = 0L,
            ) == 0
        ) {
            return@withContext Result.failure()
        }

        try {
            val request = Request.Builder()
                .url(urlBuilder.streamUrl(trackId))
                .tag(StreamQuality::class.java, StreamQuality.ORIGINAL)
                .build()

            val call = okHttpClient.newCall(request)
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    markFailed(trackId)
                    val isPermanentClientError = response.code in 400..499 &&
                        response.code != 408 &&
                        response.code != 429
                    return@withContext if (isPermanentClientError) Result.failure() else Result.retry()
                }

                val body = response.body ?: run {
                    markFailed(trackId)
                    return@withContext Result.failure()
                }

                val contentLength = body.contentLength()
                var bytesCopied = 0L
                var lastReportedProgress = -1

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var read = input.read(buffer)
                        while (read >= 0) {
                            if (isStopped) {
                                call.cancel()
                                tempFile.delete()
                                return@withContext Result.failure()
                            }
                            output.write(buffer, 0, read)
                            bytesCopied += read
                            if (contentLength > 0) {
                                val progress = ((bytesCopied * 100) / contentLength).toInt().coerceIn(0, 99)
                                if (progress - lastReportedProgress >= 10) {
                                    lastReportedProgress = progress
                                    val updated = downloadDao.updateIfPresent(
                                        trackId = trackId,
                                        status = DownloadStatus.DOWNLOADING.name,
                                        progress = progress,
                                        localPath = null,
                                        fileSizeBytes = bytesCopied,
                                    )
                                    if (updated == 0) {
                                        call.cancel()
                                        tempFile.delete()
                                        return@withContext Result.failure()
                                    }
                                }
                            }
                            read = input.read(buffer)
                        }
                    }
                }

                if (isStopped || downloadDao.getByTrackId(trackId) == null) {
                    tempFile.delete()
                    targetFile.delete()
                    return@withContext Result.failure()
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                val completedRows = downloadDao.updateIfPresent(
                    trackId = trackId,
                    status = DownloadStatus.COMPLETED.name,
                    progress = 100,
                    localPath = targetFile.absolutePath,
                    fileSizeBytes = targetFile.length(),
                )
                if (completedRows == 0) {
                    targetFile.delete()
                    return@withContext Result.failure()
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (_: Exception) {
            tempFile.delete()
            if (isStopped) return@withContext Result.failure()
            markFailed(trackId)
            Result.retry()
        }
    }

    private suspend fun markFailed(trackId: String) {
        downloadDao.updateIfPresent(
            trackId = trackId,
            status = DownloadStatus.FAILED.name,
            progress = 0,
            localPath = null,
            fileSizeBytes = 0L,
        )
    }

    private fun sanitizeFileComponent(raw: String): String? {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9_-]"), "")
        return cleaned.takeIf { it.isNotEmpty() }
    }

    companion object {
        const val KEY_TRACK_ID = "track_id"
        const val KEY_SUFFIX = "suffix"

        internal fun hashedFileStem(trackId: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(trackId.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }.take(32)
        }
    }
}
