package com.menure.app.data.remote.dto

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubsonicParsingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Test
    fun `parses OpenSubsonic ping ok response`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "type": "navidrome",
                "serverVersion": "0.53.3",
                "openSubsonic": true,
                "unknownFutureField": "ignored"
              }
            }
        """.trimIndent()

        val envelope = json.decodeFromString<SubsonicEnvelope>(raw)
        val body = envelope.response

        assertTrue(body.isOk)
        assertEquals("1.16.1", body.version)
        assertEquals("navidrome", body.type)
        assertEquals("0.53.3", body.serverVersion)
        assertTrue(body.openSubsonic)
        assertNull(body.error)
    }

    @Test
    fun `parses Subsonic authentication error response`() {
        val raw = """
            {
              "subsonic-response": {
                "status": "failed",
                "version": "1.16.1",
                "error": {
                  "code": 40,
                  "message": "Wrong username or password"
                }
              }
            }
        """.trimIndent()

        val envelope = json.decodeFromString<SubsonicEnvelope>(raw)
        val body = envelope.response

        assertFalse(body.isOk)
        assertEquals(40, body.error?.code)
        assertEquals("Wrong username or password", body.error?.message)
    }
}
