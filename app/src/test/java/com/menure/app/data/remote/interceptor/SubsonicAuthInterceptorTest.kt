package com.menure.app.data.remote.interceptor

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
}
