package com.menure.app.domain.model

data class LyricsLine(
    val text: String,
    val startMs: Long? = null,
)

data class Lyrics(
    val synced: Boolean,
    val lines: List<LyricsLine>,
)
