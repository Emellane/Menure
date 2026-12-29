package com.menure.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.menure.app.data.local.entity.DownloadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE trackId = :trackId")
    suspend fun getByTrackId(trackId: String): DownloadEntity?

    @Query("SELECT localPath FROM downloads WHERE trackId = :trackId AND status = 'COMPLETED'")
    suspend fun getCompletedLocalPath(trackId: String): String?

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' AND localPath IS NOT NULL")
    suspend fun getAllCompleted(): List<DownloadEntity>

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: DownloadEntity): Long

    @Query(
        """
        UPDATE downloads
        SET status = :status, progress = :progress, localPath = :localPath, fileSizeBytes = :fileSizeBytes
        WHERE trackId = :trackId
        """,
    )
    suspend fun updateIfPresent(
        trackId: String,
        status: String,
        progress: Int,
        localPath: String?,
        fileSizeBytes: Long,
    ): Int

    @Query("DELETE FROM downloads WHERE trackId = :trackId")
    suspend fun deleteByTrackId(trackId: String)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}
