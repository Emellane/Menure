package com.menure.app.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import com.menure.app.data.remote.DeezerImageProvider
import com.menure.app.ui.components.NavidromePlaceholderInterceptor
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class ArtworkFallbackQuery(
    val coverArtId: String,
    val albumOrTitle: String?,
    val artist: String?,
)

@UnstableApi
class OkHttpBitmapLoader(
    okHttpClient: OkHttpClient,
    private val deezerImageProvider: DeezerImageProvider? = null,
    private val currentTrackQueryProvider: () -> ArtworkFallbackQuery? = { null },
) : BitmapLoader {

    private val client: OkHttpClient = okHttpClient.newBuilder()
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    fun release() {
        executor.shutdownNow()
    }

    override fun supportsMimeType(mimeType: String): Boolean =
        mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        executor.submit<Bitmap> {
            decodeSampledBitmap(data, MAX_BITMAP_DIM_PX)
                ?: throw IOException("Failed to decode bitmap bytes")
        }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        executor.submit<Bitmap> {
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") {
                throw IOException("Unsupported artwork URI scheme: $scheme")
            }
            val url = uri.toString()
            val bitmap = fetchBitmap(url)
            if (url.contains("getCoverArt.view", ignoreCase = true) &&
                NavidromePlaceholderInterceptor.isNavidromeBlueVinyl(bitmap)
            ) {
                bitmap.recycle()
                val requestedId = uri.getQueryParameter("id")
                val current = currentTrackQueryProvider()
                val matchesCurrent = !requestedId.isNullOrBlank() && current?.coverArtId == requestedId
                val fallbackUrl = if (matchesCurrent &&
                    !current?.albumOrTitle.isNullOrBlank() &&
                    deezerImageProvider != null
                ) {
                    runBlocking {
                        deezerImageProvider.findAlbumCoverUrl(
                            albumTitle = current.albumOrTitle,
                            artistName = current.artist,
                        )
                    }
                } else {
                    null
                }
                if (!fallbackUrl.isNullOrBlank()) {
                    return@submit fetchBitmap(fallbackUrl)
                }
                throw IOException("Navidrome default blue vinyl placeholder rejected")
            }
            bitmap
        }

    private fun fetchBitmap(url: String): Bitmap {
        val request = Request.Builder().url(url).build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} loading artwork")
            }
            val body = response.body ?: throw IOException("Empty artwork response")
            val contentLength = body.contentLength()
            if (contentLength > MAX_IMAGE_BYTES) {
                throw IOException("Artwork too large: $contentLength bytes")
            }
            val bytes = body.byteStream().use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                var read = input.read(buffer)
                while (read >= 0) {
                    total += read
                    if (total > MAX_IMAGE_BYTES) {
                        throw IOException("Artwork exceeded max size")
                    }
                    out.write(buffer, 0, read)
                    read = input.read(buffer)
                }
                out.toByteArray()
            }
            decodeSampledBitmap(bytes, MAX_BITMAP_DIM_PX)
                ?: throw IOException("Failed to decode artwork bitmap")
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDimPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDimPx * 2 ||
            bounds.outHeight / sampleSize > maxDimPx * 2
        ) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private companion object {
        const val CALL_TIMEOUT_SECONDS = 15L
        const val MAX_IMAGE_BYTES = 8 * 1024 * 1024 // 8 MB
        const val MAX_BITMAP_DIM_PX = 600
    }
}
