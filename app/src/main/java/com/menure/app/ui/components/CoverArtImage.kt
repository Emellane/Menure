package com.menure.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.menure.app.data.remote.DeezerImageProvider
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import okhttp3.HttpUrl

private val CoverArtShape = RoundedCornerShape(8.dp)

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface CoverArtEntryPoint {
    fun deezerImageProvider(): DeezerImageProvider
}

@Composable
fun CoverArtImage(
    coverArtId: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    sizePx: Int = 500,
    fallbackQuery: String? = null,
    fallbackArtist: String? = null,
) {
    val context = LocalContext.current
    val effectiveTitle = (fallbackQuery ?: contentDescription)?.trim()?.takeIf { it.length >= 2 }
    val effectiveArtist = fallbackArtist?.trim()?.takeIf { it.length >= 2 }

    var isLoading by remember(coverArtId) { mutableStateOf(false) }
    var isError by remember(coverArtId) { mutableStateOf(coverArtId.isNullOrBlank()) }
    var deezerFallbackUrl by remember(coverArtId, effectiveTitle, effectiveArtist) { mutableStateOf<String?>(null) }
    var deezerFallbackFailed by remember(coverArtId, effectiveTitle, effectiveArtist) { mutableStateOf(false) }

    val deezerProvider = remember(context) {
        runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                CoverArtEntryPoint::class.java,
            ).deezerImageProvider()
        }.getOrNull()
    }

    LaunchedEffect(coverArtId, isError, effectiveTitle, effectiveArtist) {
        if (isError && deezerFallbackUrl == null && !deezerFallbackFailed && effectiveTitle != null && deezerProvider != null) {
            val found = deezerProvider.findAlbumCoverUrl(
                albumTitle = effectiveTitle,
                artistName = effectiveArtist,
            )
            if (found != null) {
                deezerFallbackUrl = found
            } else {
                deezerFallbackFailed = true
            }
        }
    }

    val bucketSize = if (sizePx <= 300) 200 else 600
    val activeRequest = remember(coverArtId, bucketSize, deezerFallbackUrl, isError) {
        when {
            !coverArtId.isNullOrBlank() && !isError -> {
                val url = HttpUrl.Builder()
                    .scheme("https")
                    .host("localhost")
                    .addPathSegments("rest/getCoverArt.view")
                    .addQueryParameter("id", coverArtId)
                    .addQueryParameter("size", bucketSize.toString())
                    .build()
                    .toString()
                val cacheKey = "cover_${coverArtId}_$bucketSize"
                ImageRequest.Builder(context)
                    .data(url)
                    .size(bucketSize, bucketSize)
                    .memoryCacheKey(cacheKey)
                    .diskCacheKey(cacheKey)
                    .crossfade(200)
                    .build()
            }

            !deezerFallbackUrl.isNullOrBlank() && !deezerFallbackFailed -> {
                ImageRequest.Builder(context)
                    .data(deezerFallbackUrl)
                    .size(bucketSize, bucketSize)
                    .crossfade(200)
                    .build()
            }

            else -> null
        }
    }

    Box(
        modifier = modifier
            .clip(CoverArtShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading && !isError) {
            SkeletonBox(modifier = Modifier.fillMaxSize(), shape = CoverArtShape)
        } else if (activeRequest == null || (isError && deezerFallbackFailed)) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            )
        }
        if (activeRequest != null) {
            AsyncImage(
                model = activeRequest,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onState = { state ->
                    if (!coverArtId.isNullOrBlank() && !isError) {
                        isLoading = state is AsyncImagePainter.State.Loading
                        if (state is AsyncImagePainter.State.Error) {
                            isError = true
                            isLoading = false
                        }
                    } else if (state is AsyncImagePainter.State.Error) {
                        deezerFallbackFailed = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
