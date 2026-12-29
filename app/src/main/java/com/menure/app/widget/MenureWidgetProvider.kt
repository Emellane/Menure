package com.menure.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.widget.RemoteViews
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.menure.app.MainActivity
import com.menure.app.R
import com.menure.app.data.remote.SubsonicUrlBuilder
import com.menure.app.player.PlaybackController
import com.menure.app.player.PlaybackState
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

class MenureWidgetProvider : AppWidgetProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun playbackController(): PlaybackController
        fun urlBuilder(): SubsonicUrlBuilder
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        }.getOrNull()
        val state = entryPoint?.playbackController()?.playbackState?.value ?: PlaybackState()
        updateWidgets(context, state, entryPoint?.urlBuilder())
    }

    companion object {
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val cacheLock = Any()
        private val cacheGeneration = AtomicLong(0L)

        private var lastCoverArtId: String? = null
        private var lastCoverBitmap: Bitmap? = null
        private var latestState: PlaybackState = PlaybackState()
        private var coverLoadJob: Job? = null
        private var loadingCoverArtId: String? = null

        fun clearCoverCache() {
            synchronized(cacheLock) {
                cacheGeneration.incrementAndGet()
                coverLoadJob?.cancel()
                coverLoadJob = null
                loadingCoverArtId = null
                lastCoverArtId = null
                lastCoverBitmap = null
                latestState = PlaybackState()
            }
        }

        fun updateWidgets(
            context: Context,
            state: PlaybackState,
            urlBuilder: SubsonicUrlBuilder? = null,
        ) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, MenureWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)

            val track = state.currentTrack
            val coverArtId = track?.coverArtId
            val cachedBitmap: Bitmap?
            var shouldLaunchLoad = false
            var loadGen = 0L

            synchronized(cacheLock) {
                latestState = state
                cachedBitmap = if (coverArtId != null && coverArtId == lastCoverArtId) {
                    lastCoverBitmap
                } else {
                    null
                }
                if (coverArtId == null) {
                    cacheGeneration.incrementAndGet()
                    coverLoadJob?.cancel()
                    coverLoadJob = null
                    loadingCoverArtId = null
                    lastCoverArtId = null
                    lastCoverBitmap = null
                } else if (ids.isNotEmpty() && coverArtId != lastCoverArtId && urlBuilder != null) {
                    if (!(loadingCoverArtId == coverArtId && coverLoadJob?.isActive == true)) {
                        loadGen = cacheGeneration.incrementAndGet()
                        coverLoadJob?.cancel()
                        loadingCoverArtId = coverArtId
                        shouldLaunchLoad = true
                    }
                }
            }

            if (ids.isEmpty()) return

            val views = buildRemoteViews(appContext, state, cachedBitmap)
            manager.updateAppWidget(ids, views)

            if (shouldLaunchLoad && coverArtId != null && urlBuilder != null) {
                val coverUrl = urlBuilder.coverArtUrl(coverArtId, 200)
                val job = widgetScope.launch {
                    val loaded = loadRoundedBitmap(appContext, coverUrl)
                    var stateForUpdate: PlaybackState? = null
                    synchronized(cacheLock) {
                        if (cacheGeneration.get() != loadGen) return@launch
                        if (loadingCoverArtId == coverArtId) {
                            loadingCoverArtId = null
                        }
                        if (loaded != null && latestState.currentTrack?.coverArtId == coverArtId) {
                            lastCoverArtId = coverArtId
                            lastCoverBitmap = loaded
                            stateForUpdate = latestState
                        }
                    }
                    stateForUpdate?.let { freshState ->
                        val freshIds = manager.getAppWidgetIds(component)
                        if (freshIds.isNotEmpty()) {
                            val updatedViews = buildRemoteViews(appContext, freshState, loaded)
                            manager.updateAppWidget(freshIds, updatedViews)
                        }
                    }
                }
                synchronized(cacheLock) {
                    if (cacheGeneration.get() == loadGen) {
                        coverLoadJob = job
                    } else {
                        job.cancel()
                    }
                }
            }
        }

        private fun buildRemoteViews(
            context: Context,
            state: PlaybackState,
            coverBitmap: Bitmap?,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_menure_player)
            val track = state.currentTrack

            views.setTextViewText(
                R.id.widget_title,
                track?.title?.ifBlank { context.getString(R.string.app_name) }
                    ?: context.getString(R.string.app_name),
            )
            views.setTextViewText(
                R.id.widget_artist,
                track?.artist?.ifBlank { "En attente" } ?: "Aucune lecture",
            )
            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )

            if (coverBitmap != null) {
                views.setImageViewBitmap(R.id.widget_cover, coverBitmap)
            } else {
                views.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_music_note)
            }

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_cover, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_text_container, openAppPending)

            views.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                actionPendingIntent(context, WidgetActionReceiver.ACTION_PREV, 1),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                actionPendingIntent(context, WidgetActionReceiver.ACTION_PLAY_PAUSE, 2),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                actionPendingIntent(context, WidgetActionReceiver.ACTION_NEXT, 3),
            )
            return views
        }

        private fun actionPendingIntent(
            context: Context,
            action: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, WidgetActionReceiver::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private suspend fun loadRoundedBitmap(context: Context, url: String): Bitmap? {
            return runCatching {
                val loader = SingletonImageLoader.get(context)
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(160, 160)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(request)
                if (result is SuccessResult) {
                    roundCorners(result.image.toBitmap(160, 160), 16f)
                } else {
                    null
                }
            }.getOrNull()
        }

        private fun roundCorners(source: Bitmap, radiusPx: Float): Bitmap {
            val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rect = Rect(0, 0, source.width, source.height)
            val rectF = RectF(rect)
            canvas.drawRoundRect(rectF, radiusPx, radiusPx, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(source, rect, rect, paint)
            return output
        }
    }
}
