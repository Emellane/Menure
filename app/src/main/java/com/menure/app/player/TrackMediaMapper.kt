package com.menure.app.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.menure.app.data.remote.SubsonicUrlBuilder
import com.menure.app.domain.model.Track
import java.io.File

object TrackMediaMapper {

    private const val EXTRA_COVER_ART_ID = "extra_cover_art_id"
    private const val EXTRA_ALBUM_ID = "extra_album_id"
    private const val EXTRA_DURATION_SECONDS = "extra_duration_seconds"
    private const val EXTRA_IS_STARRED = "extra_is_starred"
    private const val EXTRA_BIT_RATE = "extra_bit_rate"
    private const val EXTRA_SUFFIX = "extra_suffix"
    private const val EXTRA_IS_LOCAL = "extra_is_local"
    private const val EXTRA_RG_TRACK_DB = "extra_rg_track_db"
    private const val EXTRA_RG_ALBUM_DB = "extra_rg_album_db"

    fun toMediaItem(
        track: Track,
        urlBuilder: SubsonicUrlBuilder,
        localPath: String? = null,
        qualityKey: String = "ORIGINAL",
    ): MediaItem {
        val isLocal = !localPath.isNullOrBlank() && File(localPath).exists()
        val extras = Bundle().apply {
            track.coverArtId?.let { putString(EXTRA_COVER_ART_ID, it) }
            track.albumId?.let { putString(EXTRA_ALBUM_ID, it) }
            putInt(EXTRA_DURATION_SECONDS, track.durationSeconds)
            putBoolean(EXTRA_IS_STARRED, track.isStarred)
            track.bitRate?.let { putInt(EXTRA_BIT_RATE, it) }
            track.suffix?.let { putString(EXTRA_SUFFIX, it) }
            putBoolean(EXTRA_IS_LOCAL, isLocal)
            track.replayGainTrackDb?.let { putFloat(EXTRA_RG_TRACK_DB, it) }
            track.replayGainAlbumDb?.let { putFloat(EXTRA_RG_ALBUM_DB, it) }
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setTrackNumber(track.trackNumber)
            .setDiscNumber(track.discNumber)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setArtworkUri(track.coverArtId?.let { Uri.parse(urlBuilder.coverArtUrl(it, 600)) })
            .setExtras(extras)
            .build()

        val streamUri = if (isLocal) {
            Uri.fromFile(File(localPath))
        } else {
            Uri.parse(urlBuilder.streamUrl(track.id))
        }

        val builder = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(streamUri)
            .setMediaMetadata(metadata)

        if (!isLocal) {
            builder.setCustomCacheKey("track_${track.id}_$qualityKey")
        }

        return builder.build()
    }

    fun isLocalMediaItem(item: MediaItem?): Boolean {
        val extras = item?.mediaMetadata?.extras
        if (extras != null && extras.containsKey(EXTRA_IS_LOCAL)) {
            return extras.getBoolean(EXTRA_IS_LOCAL, false)
        }
        return item?.localConfiguration?.uri?.scheme == "file"
    }

    fun fromMediaItem(item: MediaItem): Track {
        val meta = item.mediaMetadata
        val extras = meta.extras
        val bitRate = if (extras != null && extras.containsKey(EXTRA_BIT_RATE)) {
            extras.getInt(EXTRA_BIT_RATE)
        } else {
            null
        }
        val rgTrack = if (extras != null && extras.containsKey(EXTRA_RG_TRACK_DB)) {
            extras.getFloat(EXTRA_RG_TRACK_DB)
        } else {
            null
        }
        val rgAlbum = if (extras != null && extras.containsKey(EXTRA_RG_ALBUM_DB)) {
            extras.getFloat(EXTRA_RG_ALBUM_DB)
        } else {
            null
        }
        return Track(
            id = item.mediaId,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            album = meta.albumTitle?.toString().orEmpty(),
            albumId = extras?.getString(EXTRA_ALBUM_ID),
            trackNumber = meta.trackNumber ?: 0,
            discNumber = meta.discNumber ?: 1,
            durationSeconds = extras?.getInt(EXTRA_DURATION_SECONDS) ?: 0,
            bitRate = bitRate,
            suffix = extras?.getString(EXTRA_SUFFIX),
            coverArtId = extras?.getString(EXTRA_COVER_ART_ID),
            isStarred = extras?.getBoolean(EXTRA_IS_STARRED) ?: false,
            replayGainTrackDb = rgTrack,
            replayGainAlbumDb = rgAlbum,
        )
    }
}
