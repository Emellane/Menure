package com.menure.app.data.remote.lyrics

import com.menure.app.domain.model.Lyrics
import com.menure.app.domain.model.LyricsLine

object LrcParser {

    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val FEAT_BRACKETS_REGEX = Regex("""\s*[\(\[]\s*(?:feat\.?|ft\.?|featuring)\s+[^\)\]]+[\)\]]""", RegexOption.IGNORE_CASE)
    private val FEAT_TRAILING_REGEX = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)

    fun parseSyncedLrc(lrcContent: String): Lyrics? {
        val parsed = mutableListOf<LyricsLine>()
        lrcContent.lineSequence().forEach { rawLine ->
            val matches = TIMESTAMP_REGEX.findAll(rawLine).toList()
            if (matches.isNotEmpty()) {
                val text = rawLine.replace(TIMESTAMP_REGEX, "").trim()
                matches.forEach { match ->
                    val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                    val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                    val fracRaw = match.groupValues[3]
                    val millis = when (fracRaw.length) {
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                        3 -> fracRaw.toLongOrNull() ?: 0L
                        else -> 0L
                    }
                    val startMs = (minutes * 60L + seconds) * 1000L + millis
                    parsed.add(LyricsLine(text = text, startMs = startMs))
                }
            }
        }
        if (parsed.isEmpty()) return null
        return Lyrics(
            synced = true,
            lines = parsed.sortedBy { it.startMs ?: Long.MAX_VALUE },
        )
    }

    fun parsePlainText(plain: String): Lyrics? {
        val trimmed = plain.trim()
        if (trimmed.isEmpty()) return null
        return Lyrics(
            synced = false,
            lines = trimmed.lines().map { LyricsLine(text = it) },
        )
    }

    fun cleanTitleForSearch(title: String): String = title
        .replace(FEAT_BRACKETS_REGEX, "")
        .replace(FEAT_TRAILING_REGEX, "")
        .trim()
}
