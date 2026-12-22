package com.menure.app.data.remote.dto

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDtoParsingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Test
    fun `parses getAlbumList2 response`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "albumList2": {
                  "album": [
                    {
                      "id": "al-1",
                      "name": "Discovery",
                      "artist": "Daft Punk",
                      "artistId": "ar-1",
                      "year": 2001,
                      "songCount": 14,
                      "duration": 3660,
                      "coverArt": "al-1"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val body = json.decodeFromString<SubsonicEnvelope>(raw).response
        assertTrue(body.isOk)
        val albums = body.albumList2?.album.orEmpty()
        assertEquals(1, albums.size)
        assertEquals("Discovery", albums[0].name)
        assertEquals("Daft Punk", albums[0].artist)
        assertEquals(2001, albums[0].year)
    }

    @Test
    fun `parses getArtists response`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "artists": {
                  "index": [
                    {
                      "name": "D",
                      "artist": [
                        { "id": "ar-1", "name": "Daft Punk", "albumCount": 4, "coverArt": "ar-1" }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val body = json.decodeFromString<SubsonicEnvelope>(raw).response
        val artists = body.artists?.index.orEmpty().flatMap { it.artist }
        assertEquals(1, artists.size)
        assertEquals("Daft Punk", artists[0].name)
        assertEquals(4, artists[0].albumCount)
    }

    @Test
    fun `parses getAlbum response with songs`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "album": {
                  "id": "al-1",
                  "name": "Discovery",
                  "artist": "Daft Punk",
                  "artistId": "ar-1",
                  "year": 2001,
                  "songCount": 2,
                  "duration": 640,
                  "coverArt": "al-1",
                  "song": [
                    {
                      "id": "tr-1",
                      "title": "One More Time",
                      "artist": "Daft Punk",
                      "album": "Discovery",
                      "albumId": "al-1",
                      "track": 1,
                      "discNumber": 1,
                      "duration": 320,
                      "bitRate": 320,
                      "suffix": "mp3",
                      "coverArt": "al-1"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val body = json.decodeFromString<SubsonicEnvelope>(raw).response
        val album = body.album
        assertNotNull(album)
        assertEquals("Discovery", album?.name)
        assertEquals(1, album?.song?.size)
        assertEquals("One More Time", album?.song?.first()?.title)
        assertEquals(320, album?.song?.first()?.duration)
    }

    @Test
    fun `parses search3 and getPlaylists responses`() {
        val searchRaw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "searchResult3": {
                  "artist": [{ "id": "ar-1", "name": "Daft Punk", "albumCount": 4 }],
                  "album": [{ "id": "al-1", "name": "Homework", "artist": "Daft Punk" }],
                  "song": [{ "id": "tr-1", "title": "Around the World", "artist": "Daft Punk", "duration": 429 }]
                }
              }
            }
        """.trimIndent()

        val searchBody = json.decodeFromString<SubsonicEnvelope>(searchRaw).response
        assertEquals(1, searchBody.searchResult3?.artist?.size)
        assertEquals(1, searchBody.searchResult3?.album?.size)
        assertEquals("Around the World", searchBody.searchResult3?.song?.first()?.title)

        val playlistsRaw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "playlists": {
                  "playlist": [
                    { "id": "pl-1", "name": "Favorites", "songCount": 12, "duration": 2400 }
                  ]
                }
              }
            }
        """.trimIndent()

        val playlistsBody = json.decodeFromString<SubsonicEnvelope>(playlistsRaw).response
        assertEquals("Favorites", playlistsBody.playlists?.playlist?.first()?.name)
    }

    @Test
    fun `parses OpenSubsonic replayGain on song`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "album": {
                  "id": "al-1",
                  "name": "Discovery",
                  "song": [
                    {
                      "id": "tr-1",
                      "title": "One More Time",
                      "replayGain": {
                        "trackGain": -4.2,
                        "albumGain": -3.8
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val song = json.decodeFromString<SubsonicEnvelope>(raw).response.album?.song?.first()
        assertEquals(-4.2f, song?.replayGain?.trackGain)
        assertEquals(-3.8f, song?.replayGain?.albumGain)
    }

    @Test
    fun `parses OpenSubsonic getLyricsBySongId synced response`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "lyricsList": {
                  "structuredLyrics": [
                    {
                      "synced": true,
                      "lang": "fr",
                      "line": [
                        { "start": 1000, "value": "Première ligne" },
                        { "start": 5000, "value": "Deuxième ligne" }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val lyrics = json.decodeFromString<SubsonicEnvelope>(raw)
            .response.lyricsList?.structuredLyrics?.first()
        assertNotNull(lyrics)
        assertTrue(lyrics!!.synced)
        assertEquals(2, lyrics.line.size)
        assertEquals(5000L, lyrics.line[1].start)
        assertEquals("Deuxième ligne", lyrics.line[1].value)
    }

    @Test
    fun `parses getArtistInfo2 similarArtist response`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "artistInfo2": {
                  "similarArtist": [
                    { "id": "ar-2", "name": "Taleri", "albumCount": 3, "coverArt": "ar-2" }
                  ]
                }
              }
            }
        """.trimIndent()

        val similar = json.decodeFromString<SubsonicEnvelope>(raw)
            .response.artistInfo2?.similarArtist.orEmpty()
        assertEquals(1, similar.size)
        assertEquals("Taleri", similar[0].name)
    }

    @Test
    fun `parses getStarred2 response`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "starred2": {
                  "artist": [{ "id": "ar-1", "name": "Nedoua", "albumCount": 2 }],
                  "album": [{ "id": "al-1", "name": "420", "artist": "Nedoua" }],
                  "song": [{ "id": "tr-1", "title": "93 Bars De Rue", "artist": "Nedoua" }]
                }
              }
            }
        """.trimIndent()

        val starred = json.decodeFromString<SubsonicEnvelope>(raw).response.starred2
        assertNotNull(starred)
        assertEquals("Nedoua", starred?.artist?.first()?.name)
        assertEquals("420", starred?.album?.first()?.name)
        assertEquals("93 Bars De Rue", starred?.song?.first()?.title)
    }
}
