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

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action == ACTION_PLAY_PAUSE || action == ACTION_NEXT || action == ACTION_PREV) {
            val entryPoint = runCatching {
                EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
            }.getOrNull() ?: return
            val controller = entryPoint.playbackController()
            when (action) {
                ACTION_PLAY_PAUSE -> controller.togglePlayPause()
                ACTION_NEXT -> controller.skipToNext()
                ACTION_PREV -> controller.skipToPrevious()
            }
        }
    }

    companion object {
        private const val ACTION_PLAY_PAUSE = "com.menure.app.widget.ACTION_PLAY_PAUSE"
        private const val ACTION_NEXT = "com.menure.app.widget.ACTION_NEXT"
        private const val ACTION_PREV = "com.menure.app.widget.ACTION_PREV"

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var lastCoverArtId: String? = null

        @Volatile
        private var lastCoverBitmap: Bitmap? = null

        @Volatile
        private var latestState: PlaybackState = PlaybackState()

        @Volatile
        private var coverLoadJob: Job? = null

        @Volatile
        private var loadingCoverArtId: String? = null

        fun clearCoverCache() {
            coverLoadJob?.cancel()
            coverLoadJob = null
            loadingCoverArtId = null
            lastCoverArtId = null
            lastCoverBitmap = null
        }

        fun updateWidgets(
            context: Context,
            state: PlaybackState,
            urlBuilder: SubsonicUrlBuilder? = null,
        ) {
            latestState = state
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, MenureWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val track = state.currentTrack
            val coverArtId = track?.coverArtId
            val cachedBitmap = if (coverArtId != null && coverArtId == lastCoverArtId) {
                lastCoverBitmap
            } else {
                null
            }

            val views = buildRemoteViews(appContext, state, cachedBitmap)
            manager.updateAppWidget(ids, views)

            if (coverArtId != null && coverArtId != lastCoverArtId && urlBuilder != null) {
                if (loadingCoverArtId == coverArtId && coverLoadJob?.isActive == true) {
                    return
                }
                coverLoadJob?.cancel()
                loadingCoverArtId = coverArtId
                val coverUrl = urlBuilder.coverArtUrl(coverArtId, 200)
                coverLoadJob = widgetScope.launch {
                    val loaded = loadRoundedBitmap(appContext, coverUrl)
                    if (loadingCoverArtId == coverArtId) {
                        loadingCoverArtId = null
                    }
                    if (loaded != null && latestState.currentTrack?.coverArtId == coverArtId) {
                        lastCoverArtId = coverArtId
                        lastCoverBitmap = loaded
                        val freshIds = manager.getAppWidgetIds(component)
                        if (freshIds.isNotEmpty()) {
                            val updatedViews = buildRemoteViews(appContext, latestState, loaded)
                            manager.updateAppWidget(freshIds, updatedViews)
                        }
                    }
                }
            } else if (coverArtId == null) {
                coverLoadJob?.cancel()
                loadingCoverArtId = null
                lastCoverArtId = null
                lastCoverBitmap = null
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
                actionPendingIntent(context, ACTION_PREV, 1),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                actionPendingIntent(context, ACTION_PLAY_PAUSE, 2),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                actionPendingIntent(context, ACTION_NEXT, 3),
            )
            return views
        }

        private fun actionPendingIntent(
            context: Context,
            action: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, MenureWidgetProvider::class.java).apply {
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
