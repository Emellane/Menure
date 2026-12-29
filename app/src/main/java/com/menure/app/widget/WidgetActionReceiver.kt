package com.menure.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.menure.app.player.PlaybackController

/**
 * Internal non-exported receiver for widget playback buttons so third-party apps
 * cannot send explicit broadcasts to control playback.
 */
class WidgetActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun playbackController(): PlaybackController
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, ReceiverEntryPoint::class.java)
        }.getOrNull() ?: return
        val controller = entryPoint.playbackController()
        when (action) {
            ACTION_PLAY_PAUSE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.skipToNext()
            ACTION_PREV -> controller.skipToPrevious()
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.menure.app.widget.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.menure.app.widget.ACTION_NEXT"
        const val ACTION_PREV = "com.menure.app.widget.ACTION_PREV"
    }
}
