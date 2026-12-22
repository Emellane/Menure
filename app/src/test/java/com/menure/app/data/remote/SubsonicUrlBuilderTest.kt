package com.menure.app.data.remote

import com.menure.app.data.remote.auth.SubsonicAuthHelper
import com.menure.app.domain.model.ServerCredentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SubsonicUrlBuilderTest {

    private val urlBuilder = SubsonicUrlBuilder()

    @Test
    fun `buildSignedStreamUrl produces valid external URL with auth params and base path`() {
        val creds = ServerCredentials(
            serverUrl = "https://music.example.com/navidrome",
            username = "alice",
            password = "secret",
        )

        val signed = urlBuilder.buildSignedStreamUrl(creds, "tr-42")
        assertNotNull(signed)

        val parsed = signed!!.toHttpUrl()
        assertEquals("https", parsed.scheme)
        assertEquals("music.example.com", parsed.host)
        assertEquals("/navidrome/rest/stream.view", parsed.encodedPath)
        assertEquals("tr-42", parsed.queryParameter("id"))
        assertEquals("alice", parsed.queryParameter("u"))
        assertEquals("json", parsed.queryParameter("f"))

        val salt = parsed.queryParameter("s")!!
        val token = parsed.queryParameter("t")!!
        assertEquals(SubsonicAuthHelper.computeToken("secret", salt), token)
    }
}
