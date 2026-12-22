package com.menure.app.data.remote.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun `parseSyncedLrc parses timestamps and sorts lines`() {
        val lrc = """
            [00:12.50] Deuxième ligne
            [00:05.10] Première ligne
            [01:02.005] Troisième ligne
        """.trimIndent()

        val lyrics = LrcParser.parseSyncedLrc(lrc)
        assertNotNull(lyrics)
        assertTrue(lyrics!!.synced)
        assertEquals(3, lyrics.lines.size)
        assertEquals(5_100L, lyrics.lines[0].startMs)
        assertEquals("Première ligne", lyrics.lines[0].text)
        assertEquals(12_500L, lyrics.lines[1].startMs)
        assertEquals(62_005L, lyrics.lines[2].startMs)
    }

    @Test
    fun `cleanTitleForSearch strips feat variations for rap tracks`() {
        assertEquals(
            "Chant De Vision",
            LrcParser.cleanTitleForSearch("Chant De Vision (feat. Taleri)"),
        )
        assertEquals(
            "Chant De Vision",
            LrcParser.cleanTitleForSearch("Chant De Vision feat Taleri"),
        )
        assertEquals(
            "93 Bars De Rue",
            LrcParser.cleanTitleForSearch("93 Bars De Rue [ft. Guest]"),
        )
    }
}
