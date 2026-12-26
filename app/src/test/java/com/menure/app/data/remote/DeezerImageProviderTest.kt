package com.menure.app.data.remote

import android.app.Application
import android.content.Context
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DeezerImageProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var tempDir: File
    private lateinit var context: Context
    private lateinit var originalBaseUrl: String

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("deezer_cache_test").toFile()
        context = mockk {
            every { cacheDir } returns tempDir
        }
        originalBaseUrl = DeezerImageProvider.API_BASE_URL
        DeezerImageProvider.API_BASE_URL = server.url("").toString().trimEnd('/')
    }

    @After
    fun tearDown() {
        DeezerImageProvider.API_BASE_URL = originalBaseUrl
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `transient server error is not persisted as negative cache`() = runBlocking {
        val provider = DeezerImageProvider(context, OkHttpClient(), { 1_000L }, persistDebounceMs = 0L)
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":[{"name":"Booba","picture_xl":"https://cdn.example/booba.jpg"}]}"""),
        )

        assertNull(provider.findArtistImageUrl("Booba"))
        assertEquals("https://cdn.example/booba.jpg", provider.findArtistImageUrl("Booba"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `confirmed 200 empty result is persisted until TTL expires and clear removes disk cache`() = runBlocking {
        var clock = 1_000L
        val first = DeezerImageProvider(context, OkHttpClient(), { clock }, persistDebounceMs = 0L)
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[]}"""))

        assertNull(first.findArtistImageUrl("ArtisteInconnu"))
        assertEquals(1, server.requestCount)

        // New instance reads negative cache from disk without hitting network
        val second = DeezerImageProvider(context, OkHttpClient(), { clock }, persistDebounceMs = 0L)
        assertNull(second.findArtistImageUrl("ArtisteInconnu"))
        assertEquals(1, server.requestCount)

        // Advance past negative TTL -> fresh network request
        clock += DeezerImageProvider.NEGATIVE_TTL_MS + 1L
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":[{"name":"ArtisteInconnu","picture_big":"https://cdn.example/found.jpg"}]}"""),
        )
        assertEquals("https://cdn.example/found.jpg", second.findArtistImageUrl("ArtisteInconnu"))
        assertEquals(2, server.requestCount)

        second.clear()
        assertFalse(File(tempDir, DeezerImageProvider.CACHE_FILE_NAME).exists())
    }

    @Test
    fun `debounced clear cancels pending disk write`() = runBlocking {
        val provider = DeezerImageProvider(context, OkHttpClient(), { 1_000L }, persistDebounceMs = 200L)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":[{"name":"Booba","picture_xl":"https://cdn.example/booba.jpg"}]}"""),
        )

        assertEquals("https://cdn.example/booba.jpg", provider.findArtistImageUrl("Booba"))
        provider.clear()
        delay(300L)
        assertFalse(File(tempDir, DeezerImageProvider.CACHE_FILE_NAME).exists())
    }
}
