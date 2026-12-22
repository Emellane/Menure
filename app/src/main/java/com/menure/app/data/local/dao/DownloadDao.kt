package com.menure.app.data.local.dao

import androidx.room.Dao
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

    @Query("DELETE FROM downloads WHERE trackId = :trackId")
    suspend fun deleteByTrackId(trackId: String)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}
