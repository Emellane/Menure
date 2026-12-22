package com.menure.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.menure.app.data.local.dao.DownloadDao
import com.menure.app.data.local.dao.LibraryDao
import com.menure.app.data.local.entity.AlbumEntity
import com.menure.app.data.local.entity.ArtistEntity
import com.menure.app.data.local.entity.DownloadEntity
import com.menure.app.data.local.entity.HomeSectionEntity
import com.menure.app.data.local.entity.PendingScrobbleEntity
import com.menure.app.data.local.entity.PlaylistEntity
import com.menure.app.data.local.entity.PlaylistTrackCrossRef
import com.menure.app.data.local.entity.TrackEntity

@Database(
    entities = [
        ArtistEntity::class,
        AlbumEntity::class,
        TrackEntity::class,
        HomeSectionEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        DownloadEntity::class,
        PendingScrobbleEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun downloadDao(): DownloadDao
}
