package com.menure.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import coil3.intercept.Interceptor
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Rejects Navidrome's built-in blue vinyl placeholder returned with HTTP 200 by getCoverArt.view,
 * allowing CoverArtImage to fall back cleanly to Deezer or Ménure's monochrome placeholder.
 * Caches per coverArtId so verified covers keep full Hardware Bitmap acceleration.
 */
@Singleton
class NavidromePlaceholderInterceptor @Inject constructor() : Interceptor {

    private val verifiedCovers = object : LinkedHashMap<String, Boolean>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
            size > MAX_VERIFIED_COVERS
    }
    private val idRegex = Regex("[?&]id=([^&]+)")

    fun clear() {
        synchronized(verifiedCovers) {
            verifiedCovers.clear()
        }
    }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data?.toString().orEmpty()
        if (!url.contains("getCoverArt.view", ignoreCase = true)) {
            return chain.proceed()
        }

        val coverId = idRegex.find(url)?.groupValues?.getOrNull(1)
        if (coverId != null) {
            val cached = synchronized(verifiedCovers) { verifiedCovers[coverId] }
            when (cached) {
                true -> return chain.proceed()
                false -> return ErrorResult(
                    image = null,
                    request = chain.request,
                    throwable = IOException("Navidrome default blue vinyl placeholder rejected (cached)"),
                )
                null -> Unit
            }
        }

        val probeRequest = chain.request.newBuilder()
            .size(PROBE_SIZE_PX, PROBE_SIZE_PX)
            .allowHardware(false)
            .memoryCacheKey(null as String?)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val probeResult = chain.withRequest(probeRequest).proceed()
        if (probeResult is SuccessResult) {
            val bitmap = runCatching { probeResult.image.toBitmap() }.getOrNull()
            val isBlueVinyl = bitmap != null && isNavidromeBlueVinyl(bitmap)
            if (coverId != null) {
                synchronized(verifiedCovers) {
                    verifiedCovers[coverId] = !isBlueVinyl
                }
            }
            if (isBlueVinyl) {
                return ErrorResult(
                    image = null,
                    request = chain.request,
                    throwable = IOException("Navidrome default blue vinyl placeholder rejected"),
                )
            }
            return chain.proceed()
        }
        return probeResult
    }

    companion object {
        private const val MAX_VERIFIED_COVERS = 1000
        private const val PROBE_SIZE_PX = 64

        fun isNavidromeBlueVinyl(bitmap: Bitmap): Boolean {
            val w = bitmap.width
            val h = bitmap.height
            if (w < 32 || h < 32) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
                return false
            }

            fun sample(fx: Float, fy: Float): Int {
                val x = (w * fx).toInt().coerceIn(0, w - 1)
                val y = (h * fy).toInt().coerceIn(0, h - 1)
                return bitmap.getPixel(x, y)
            }

            // 1. Center label must be dark (black/charcoal)
            val center = sample(0.50f, 0.50f)
            if (Color.red(center) > 65 || Color.green(center) > 65 || Color.blue(center) > 65) {
                return false
            }

            // 2. Four cardinal vinyl groove points must all be Navidrome's saturated royal blue
            val ringPoints = arrayOf(
                sample(0.50f, 0.22f),
                sample(0.22f, 0.50f),
                sample(0.78f, 0.50f),
                sample(0.50f, 0.78f),
            )
            val allRingBlue = ringPoints.all { px ->
                val a = Color.alpha(px)
                val r = Color.red(px)
                val b = Color.blue(px)
                a > 200 && b > 180 && r < 65 && (b - r) > 130
            }
            if (!allRingBlue) return false

            // 3. Four outer corners must be transparent or neutral (outside the vinyl circle)
            val corners = arrayOf(
                sample(0.03f, 0.03f),
                sample(0.97f, 0.03f),
                sample(0.03f, 0.97f),
                sample(0.97f, 0.97f),
            )
            return corners.all { px ->
                Color.alpha(px) < 40 || abs(Color.red(px) - Color.blue(px)) < 30
            }
        }
    }
}
