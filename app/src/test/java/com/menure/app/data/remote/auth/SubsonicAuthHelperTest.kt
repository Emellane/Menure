package com.menure.app.data.remote.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubsonicAuthHelperTest {

    @Test
    fun `computeToken returns expected lowercase md5 hex`() {
        // md5("abc123") = e99a18c428cb38d5f260853678922e03
        val token = SubsonicAuthHelper.computeToken(password = "abc", salt = "123")
        assertEquals("e99a18c428cb38d5f260853678922e03", token)
    }

    @Test
    fun `computeToken handles utf8 special characters`() {
        val token = SubsonicAuthHelper.computeToken(password = "p@ss€w0rd!", salt = "s4lt")
        assertEquals(32, token.length)
        assertTrue(token.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `generateSalt returns alphanumeric string of requested length and varies per call`() {
        val salt1 = SubsonicAuthHelper.generateSalt(12)
        val salt2 = SubsonicAuthHelper.generateSalt(12)

        assertEquals(12, salt1.length)
        assertEquals(12, salt2.length)
        assertTrue(salt1.all { it.isLetterOrDigit() })
        assertNotEquals(salt1, salt2)
    }

    @Test
    fun `buildAuthParams includes all required OpenSubsonic parameters`() {
        val params = SubsonicAuthHelper.buildAuthParams(
            username = "alice",
            password = "abc",
            salt = "123",
        )

        assertEquals("alice", params["u"])
        assertEquals("e99a18c428cb38d5f260853678922e03", params["t"])
        assertEquals("123", params["s"])
        assertEquals(SubsonicAuthHelper.API_VERSION, params["v"])
        assertEquals(SubsonicAuthHelper.CLIENT_NAME, params["c"])
        assertEquals(SubsonicAuthHelper.FORMAT_JSON, params["f"])
    }
}
