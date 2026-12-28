package com.menure.app.data.remote.interceptor

import com.menure.app.data.preferences.StreamQuality
import com.menure.app.data.remote.auth.SubsonicAuthHelper
import com.menure.app.domain.model.ServerCredentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class SubsonicAuthInterceptorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `injects fresh salt and token on every request and preserves base path`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val baseUrl = server.url("/navidrome").toString().trimEnd('/')
        val credentials = ServerCredentials(
            serverUrl = baseUrl,
            username = "bob",
            password = "secret",
        )

        val client = OkHttpClient.Builder()
            .addInterceptor(SubsonicAuthInterceptor { credentials })
            .build()

        val request = Request.Builder()
            .url("https://localhost/rest/ping.view")
            .build()

        client.newCall(request).execute().close()
        client.newCall(request).execute().close()

        val recorded1 = server.takeRequest()
        val recorded2 = server.takeRequest()

        val url1 = recorded1.requestUrl!!
        val url2 = recorded2.requestUrl!!

        assertEquals("/navidrome/rest/ping.view", url1.encodedPath)
        assertEquals("bob", url1.queryParameter("u"))
        assertEquals("json", url1.queryParameter("f"))
        assertEquals(SubsonicAuthHelper.CLIENT_NAME, url1.queryParameter("c"))
        assertEquals(SubsonicAuthHelper.API_VERSION, url1.queryParameter("v"))

        val salt1 = url1.queryParameter("s")
        val token1 = url1.queryParameter("t")
        val salt2 = url2.queryParameter("s")
        val token2 = url2.queryParameter("t")

        assertNotNull(salt1)
        assertNotNull(salt2)
        assertNotEquals(salt1, salt2)
        assertNotEquals(token1, token2)
        assertEquals(SubsonicAuthHelper.computeToken("secret", salt1!!), token1)
        assertEquals(SubsonicAuthHelper.computeToken("secret", salt2!!), token2)
    }

    @Test
    fun `allows external hosts without credentials`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"ok\":true}"))

        val client = OkHttpClient.Builder()
            .addInterceptor(SubsonicAuthInterceptor { null })
            .build()

        val externalUrl = server.url("/repos/Emellane/Menure/releases/latest")
        val request = Request.Builder().url(externalUrl).build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }

        val recorded = server.takeRequest()
        assertEquals("/repos/Emellane/Menure/releases/latest", recorded.requestUrl?.encodedPath)
        assertEquals(null, recorded.requestUrl?.queryParameter("u"))
        assertEquals(null, recorded.requestUrl?.queryParameter("t"))
    }

    @Test
    fun `does not inject auth on same host with different port`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val otherPortUrl = server.url("/api").toString()
        val credentials = ServerCredentials(
            serverUrl = "http://${server.hostName}:${server.port + 1}",
            username = "bob",
            password = "secret",
        )
        val client = OkHttpClient.Builder()
            .addInterceptor(
                SubsonicAuthInterceptor(
                    credentialsProvider = { credentials },
                    cachedCredentialsProvider = { credentials },
                ),
            )
            .build()

        client.newCall(Request.Builder().url(otherPortUrl).build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }

        val recorded = server.takeRequest()
        assertEquals(null, recorded.requestUrl?.queryParameter("u"))
        assertEquals(null, recorded.requestUrl?.queryParameter("t"))
    }

    @Test
    fun `external host ignores invalid stored server url and avoids credentials lookup`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        var providerCalls = 0
        val client = OkHttpClient.Builder()
            .addInterceptor(
                SubsonicAuthInterceptor(
                    credentialsProvider = {
                        providerCalls++
                        ServerCredentials("not-a-url", "bob", "secret")
                    },
                ),
            )
            .build()

        val externalUrl = server.url("/search/artist?q=test")
        client.newCall(Request.Builder().url(externalUrl).build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }

        assertEquals(0, providerCalls)
    }

    @Test
    fun `stream quality tag overrides default transcoding for offline downloads`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("audio"))

        val baseUrl = server.url("").toString().trimEnd('/')
        val credentials = ServerCredentials(
            serverUrl = baseUrl,
            username = "bob",
            password = "secret",
        )
        val client = OkHttpClient.Builder()
            .addInterceptor(
                SubsonicAuthInterceptor(
                    credentialsProvider = { credentials },
                    streamQualityProvider = { StreamQuality.OPUS_192 },
                ),
            )
            .build()

        val request = Request.Builder()
            .url("https://localhost/rest/stream.view?id=t1")
            .tag(StreamQuality::class.java, StreamQuality.ORIGINAL)
            .build()

        client.newCall(request).execute().close()
        val recorded = server.takeRequest()
        assertEquals(null, recorded.requestUrl?.queryParameter("format"))
        assertEquals(null, recorded.requestUrl?.queryParameter("maxBitRate"))
    }
}
