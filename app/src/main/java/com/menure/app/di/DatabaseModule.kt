package com.menure.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.menure.app.data.local.AppDatabase
import com.menure.app.data.local.dao.DownloadDao
import com.menure.app.data.local.dao.LibraryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_artists_name` ON `artists` (`name`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_artists_isStarred` ON `artists` (`isStarred`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_albums_title` ON `albums` (`title`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_albums_isStarred` ON `albums` (`isStarred`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_title` ON `tracks` (`title`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_isStarred` ON `tracks` (`isStarred`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlists_name` ON `playlists` (`name`)")
        }
    }

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
    ): AppDatabase = Room.databaseBuilder(
        context,
        AppDatabase::class.java,
        "menure.db",
    )
        .addMigrations(MIGRATION_6_7)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    @Provides
    fun provideLibraryDao(database: AppDatabase): LibraryDao = database.libraryDao()

    @Provides
    fun provideDownloadDao(database: AppDatabase): DownloadDao = database.downloadDao()
}
