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
import java.io.IOException
import java.util.concurrent.Executors

@UnstableApi
class OkHttpBitmapLoader(
    private val okHttpClient: OkHttpClient,
    private val deezerImageProvider: DeezerImageProvider? = null,
    private val currentTrackQueryProvider: () -> Pair<String?, String?> = { null to null },
) : BitmapLoader {

    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun supportsMimeType(mimeType: String): Boolean =
        mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        executor.submit<Bitmap> {
            BitmapFactory.decodeByteArray(data, 0, data.size)
                ?: throw IOException("Failed to decode bitmap bytes")
        }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        executor.submit<Bitmap> {
            val url = uri.toString()
            val bitmap = fetchBitmap(url)
            if (url.contains("getCoverArt.view", ignoreCase = true) &&
                NavidromePlaceholderInterceptor.isNavidromeBlueVinyl(bitmap)
            ) {
                bitmap.recycle()
                val (albumOrTitle, artist) = currentTrackQueryProvider()
                val fallbackUrl = if (!albumOrTitle.isNullOrBlank() && deezerImageProvider != null) {
                    runBlocking {
                        deezerImageProvider.findAlbumCoverUrl(
                            albumTitle = albumOrTitle,
                            artistName = artist,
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
        return okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} loading artwork")
            }
            val bytes = response.body?.bytes()
                ?: throw IOException("Empty artwork response")
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IOException("Failed to decode artwork bitmap")
        }
    }
}
