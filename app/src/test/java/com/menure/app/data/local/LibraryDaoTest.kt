package com.menure.app.data.local

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.menure.app.data.local.dao.LibraryDao
import com.menure.app.data.local.entity.AlbumEntity
import com.menure.app.data.local.entity.ArtistEntity
import com.menure.app.data.local.entity.DownloadEntity
import com.menure.app.data.local.entity.PendingScrobbleEntity
import com.menure.app.data.local.entity.PlaylistEntity
import com.menure.app.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LibraryDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: LibraryDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.libraryDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `replaceHomeSection preserves order and isolates sections`() = runTest {
        val a1 = album("al-1", "Zulu", year = 2020)
        val a2 = album("al-2", "Alpha", year = 2021)
        val a3 = album("al-3", "Beta", year = 2022)

        dao.replaceHomeSection("recent", listOf(a1, a2))
        dao.replaceHomeSection("newest", listOf(a3))

        val recent = dao.observeHomeSection("recent").first()
        val newest = dao.observeHomeSection("newest").first()

        assertEquals(listOf("al-1", "al-2"), recent.map { it.id })
        assertEquals(listOf("al-3"), newest.map { it.id })

        // Replacing "recent" should not wipe "newest"
        dao.replaceHomeSection("recent", listOf(a2))
        assertEquals(listOf("al-2"), dao.observeHomeSection("recent").first().map { it.id })
        assertEquals(listOf("al-3"), dao.observeHomeSection("newest").first().map { it.id })
    }

    @Test
    fun `replaceAlbumDetail orders tracks by disc and track number`() = runTest {
        val album = album("al-1", "Double Album", year = 2023)
        val tracks = listOf(
            track("t-3", "al-1", trackNumber = 1, discNumber = 2, title = "Disc 2 Track 1"),
            track("t-2", "al-1", trackNumber = 2, discNumber = 1, title = "Disc 1 Track 2"),
            track("t-1", "al-1", trackNumber = 1, discNumber = 1, title = "Disc 1 Track 1"),
        )

        dao.replaceAlbumDetail(album, tracks)

        val storedTracks = dao.observeTracksByAlbum("al-1").first()
        assertEquals(listOf("t-1", "t-2", "t-3"), storedTracks.map { it.id })
    }

    @Test
    fun `clearAll removes all cached entities`() = runTest {
        dao.upsertArtists(listOf(ArtistEntity("ar-1", "Artist", 1, null)))
        dao.replaceHomeSection("recent", listOf(album("al-1", "Album", 2020)))
        dao.upsertTracks(listOf(track("t-1", "al-1", 1, 1, "Song")))

        dao.clearAll()

        assertTrue(dao.observeArtists().first().isEmpty())
        assertTrue(dao.observeAlbums().first().isEmpty())
        assertTrue(dao.observeTracks().first().isEmpty())
        assertTrue(dao.observeHomeSection("recent").first().isEmpty())
    }

    @Test
    fun `replacePlaylistDetail preserves track order`() = runTest {
        val playlist = PlaylistEntity("pl-1", "Mix", 2, 360, null, null)
        val tracks = listOf(
            track("t-2", "al-1", 2, 1, "Second"),
            track("t-1", "al-1", 1, 1, "First"),
        )

        dao.replacePlaylistDetail(playlist, tracks)

        val stored = dao.observeTracksByPlaylist("pl-1").first()
        assertEquals(listOf("t-2", "t-1"), stored.map { it.id })
    }

    @Test
    fun `pending scrobbles queue and delete in order`() = runTest {
        dao.insertPendingScrobble(PendingScrobbleEntity(trackId = "t-1", timestampMs = 1000L))
        dao.insertPendingScrobble(PendingScrobbleEntity(trackId = "t-2", timestampMs = 2000L))

        val pending = dao.getPendingScrobbles()
        assertEquals(listOf("t-1", "t-2"), pending.map { it.trackId })

        dao.deletePendingScrobble(pending.first().id)
        assertEquals(listOf("t-2"), dao.getPendingScrobbles().map { it.trackId })
    }

    @Test
    fun `paged queries separate favorites from full library`() = runTest {
        dao.upsertAlbums(
            listOf(
                album("al-1", "Alpha", 2020).copy(isStarred = true),
                album("al-2", "Beta", 2021).copy(isStarred = false),
            ),
        )
        dao.upsertTracks(
            listOf(
                track("t-1", "al-1", 1, 1, "Fav Song").copy(isStarred = true),
                track("t-2", "al-2", 1, 1, "Regular Song").copy(isStarred = false),
            ),
        )
        dao.upsertArtists(
            listOf(
                ArtistEntity("ar-1", "Fav Artist", 1, null, isStarred = true),
                ArtistEntity("ar-2", "Regular Artist", 2, null, isStarred = false),
            ),
        )

        assertEquals(listOf("al-1", "al-2"), dao.observeAlbumsPaged("", favoritesOnly = false, limit = 100).first().map { it.id })
        assertEquals(listOf("al-1"), dao.observeAlbumsPaged("", favoritesOnly = true, limit = 100).first().map { it.id })

        assertEquals(listOf("t-1", "t-2"), dao.observeTracksPaged("", favoritesOnly = false, limit = 100).first().map { it.id })
        assertEquals(listOf("t-1"), dao.observeTracksPaged("", favoritesOnly = true, limit = 100).first().map { it.id })

        assertEquals(listOf("ar-1", "ar-2"), dao.observeArtistsPaged("", favoritesOnly = false, limit = 100).first().map { it.id })
        assertEquals(listOf("ar-1"), dao.observeArtistsPaged("", favoritesOnly = true, limit = 100).first().map { it.id })

        // replaceStarred clears previously starred items no longer starred on server
        dao.replaceStarred(
            artists = emptyList(),
            albums = listOf(album("al-2", "Beta", 2021).copy(isStarred = true)),
            tracks = emptyList(),
        )
        assertEquals(listOf("al-2"), dao.observeAlbumsPaged("", favoritesOnly = true, limit = 100).first().map { it.id })
        assertTrue(dao.observeTracksPaged("", favoritesOnly = true, limit = 100).first().isEmpty())
    }

    @Test
    fun `observeDownloadedAlbumIds and ArtistIds join downloads accurately`() = runTest {
        dao.upsertArtists(listOf(ArtistEntity("ar-1", "Artist 1", 1, null)))
        dao.upsertAlbums(listOf(album("al-1", "Album 1", 2022)))
        dao.upsertTracks(listOf(track("t-1", "al-1", 1, 1, "Song 1")))
        database.downloadDao().upsert(
            DownloadEntity(
                trackId = "t-1",
                status = "COMPLETED",
                progress = 100,
                localPath = "/tmp/t-1.flac",
                fileSizeBytes = 1024L,
            ),
        )

        assertEquals(listOf("al-1"), dao.observeDownloadedAlbumIds().first())
        assertEquals(listOf("ar-1"), dao.observeDownloadedArtistIds().first())
    }

    @Test
    fun `observeStarredTracksByArtist matches direct artist and featurings`() = runTest {
        dao.upsertAlbums(
            listOf(
                album("al-solo", "Solo", 2022).copy(artist = "BIS", artistId = "ar-bis"),
                album("al-collab", "Audation", 2023).copy(artist = "BIS & Khilo & La Brèche", artistId = "ar-collab"),
            ),
        )
        dao.upsertTracks(
            listOf(
                track("t-solo-fav", "al-solo", 1, 1, "Solo Fav").copy(artist = "BIS", isStarred = true),
                track("t-solo-plain", "al-solo", 2, 1, "Solo Plain").copy(artist = "BIS", isStarred = false),
                track("t-collab-fav", "al-collab", 1, 1, "Audation").copy(
                    artist = "BIS & Khilo & La Brèche",
                    isStarred = true,
                ),
                track("t-other-fav", "al-other", 1, 1, "Other Song").copy(artist = "Autre Artiste", isStarred = true),
            ),
        )

        val starredForKhilo = dao.observeStarredTracksByArtist("ar-khilo", "Khilo").first()
        assertEquals(listOf("t-collab-fav"), starredForKhilo.map { it.id })

        val starredForBis = dao.observeStarredTracksByArtist("ar-bis", "BIS").first()
        assertEquals(listOf("t-collab-fav", "t-solo-fav"), starredForBis.map { it.id })
    }

    private fun album(id: String, title: String, year: Int) = AlbumEntity(
        id = id,
        title = title,
        artist = "Artist",
        artistId = "ar-1",
        year = year,
        songCount = 10,
        durationSeconds = 2000,
        coverArtId = id,
        isStarred = false,
    )

    private fun track(
        id: String,
        albumId: String,
        trackNumber: Int,
        discNumber: Int,
        title: String,
    ) = TrackEntity(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        albumId = albumId,
        trackNumber = trackNumber,
        discNumber = discNumber,
        durationSeconds = 180,
        bitRate = 320,
        suffix = "flac",
        coverArtId = albumId,
        isStarred = false,
    )
}
