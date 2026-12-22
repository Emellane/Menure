package com.menure.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory

@Composable
fun CastButton(
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MediaRouteButton(ctx).apply {
                contentDescription = "Diffuser sur un appareil Cast"
                runCatching {
                    CastButtonFactory.setUpMediaRouteButton(ctx, this)
                }
            }
        },
    )
}
