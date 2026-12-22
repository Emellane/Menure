package com.menure.app.data.local

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.menure.app.data.local.dao.DownloadDao
import com.menure.app.data.local.entity.DownloadEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DownloadDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: DownloadDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.downloadDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `getCompletedLocalPath returns path only when COMPLETED`() = runTest {
        dao.upsert(
            DownloadEntity(
                trackId = "tr-1",
                status = "DOWNLOADING",
                progress = 50,
                localPath = "/tmp/tr-1.mp3",
                fileSizeBytes = 1024L,
            ),
        )
        assertNull(dao.getCompletedLocalPath("tr-1"))

        dao.upsert(
            DownloadEntity(
                trackId = "tr-1",
                status = "COMPLETED",
                progress = 100,
                localPath = "/tmp/tr-1.mp3",
                fileSizeBytes = 2048L,
            ),
        )
        assertEquals("/tmp/tr-1.mp3", dao.getCompletedLocalPath("tr-1"))

        dao.deleteByTrackId("tr-1")
        assertNull(dao.getCompletedLocalPath("tr-1"))
        assertEquals(0, dao.observeAll().first().size)
    }

    @Test
    fun `getAllCompleted returns only completed downloads with local path`() = runTest {
        dao.upsert(
            DownloadEntity(
                trackId = "tr-done-1",
                status = "COMPLETED",
                progress = 100,
                localPath = "/tmp/tr-done-1.flac",
                fileSizeBytes = 2048L,
            ),
        )
        dao.upsert(
            DownloadEntity(
                trackId = "tr-done-no-path",
                status = "COMPLETED",
                progress = 100,
                localPath = null,
                fileSizeBytes = 0L,
            ),
        )
        dao.upsert(
            DownloadEntity(
                trackId = "tr-queued",
                status = "QUEUED",
                progress = 0,
                localPath = null,
                fileSizeBytes = 0L,
            ),
        )
        dao.upsert(
            DownloadEntity(
                trackId = "tr-done-2",
                status = "COMPLETED",
                progress = 100,
                localPath = "/tmp/tr-done-2.mp3",
                fileSizeBytes = 1024L,
            ),
        )

        val completed = dao.getAllCompleted().associate { it.trackId to it.localPath }
        assertEquals(
            mapOf(
                "tr-done-1" to "/tmp/tr-done-1.flac",
                "tr-done-2" to "/tmp/tr-done-2.mp3",
            ),
            completed,
        )
    }
}
