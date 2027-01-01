package com.henriquesebastiao.downtify.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.henriquesebastiao.downtify.DowntifyApplication
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.player.SessionArtworkCache
import com.henriquesebastiao.downtify.core.player.WidgetAction
import com.henriquesebastiao.downtify.core.player.WidgetPlayback
import com.henriquesebastiao.downtify.core.player.WidgetTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class CompactWidget : PlayerWidget()
class ExpandedWidget : PlayerWidget()

abstract class PlayerWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = WidgetAction.entries.firstOrNull { it.name == intent.action }
        if (action == null) {
            super.onReceive(context, intent)
        } else {
            run(context, action, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = run(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        run(context)

    override fun onDisabled(context: Context) {
        if (!PlaybackWidgets.installed(context)) widgets(context).stop()
    }

    private fun widgets(context: Context) = (context.applicationContext as DowntifyApplication).widgets.get()

    private fun run(context: Context, action: WidgetAction? = null, intent: Intent? = null) {
        val pending = goAsync()
        val widgets = widgets(context)
        widgets.start()
        widgets.update(action, intent).invokeOnCompletion { pending?.finish() }
    }
}

@Singleton
class PlaybackWidgets @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val sessions: SessionStore,
    private val playback: WidgetPlayback,
    private val artwork: SessionArtworkCache,
    private val library: LibraryRepository,
) {
    private val lock = Mutex()
    private var observer: Job? = null

    fun start() {
        if (observer?.isActive == true) return
        observer = scope.launch(Dispatchers.IO) {
            sessions.ensureLoaded()
            combine(sessions.session, playback.live, library.likedIds) { _, _, _ -> Unit }
                .collectLatest { safely { render() } }
        }
    }

    fun stop() {
        observer?.cancel()
        observer = null
    }

    fun update(action: WidgetAction?, intent: Intent?) = scope.launch(Dispatchers.IO) {
        safely {
            withTimeoutOrNull(8000) {
                sessions.ensureLoaded()
                if (action != null && sessions.current != null) {
                    playback.send(action, intent?.getStringExtra("track"), intent?.getBooleanExtra("liked", false) == true)
                }
                render()
            }
        }
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("PlaybackWidgets", "Could not update player widget", e)
        }
    }

    private suspend fun render() = lock.withLock {
        val session = sessions.current
        val track = session?.let {
            val live = playback.live.value
            if (live == null) playback.saved(it.playbackOwner, it.baseUrl) else live.takeIf { t -> t.owner == it.playbackOwner }
        }
        val cover = if (session != null && track?.item != null) loadCover(track, session.baseUrl) else null
        val liked = track?.item?.mediaId in library.likedIds.value
        if (sessions.current?.playbackOwner != session?.playbackOwner) return@withLock
        val manager = AppWidgetManager.getInstance(context)
        for (provider in providers) {
            for (id in manager.getAppWidgetIds(ComponentName(context, provider))) {
                val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val views = widgetViews(context, provider == ExpandedWidget::class.java, width, track, liked, cover)
                manager.updateAppWidget(id, views)
            }
        }
    }

    // The cache validates the current account and path. No network requests from the launcher.
    private suspend fun loadCover(track: WidgetTrack, baseUrl: String): WidgetCover? {
        val item = track.item ?: return null
        val source = item.mediaMetadata.artworkUri ?: return null
        val uri = if (source.scheme == "content") source else {
            val url = if (canLike(item.mediaId)) Uri.parse(ServerUrls.cover(baseUrl, item.mediaId, ServerUrls.COVER_LARGE)) else source
            artwork.cached(item.mediaId, url) ?: return null
        }
        return try {
            artwork.open(uri, "r").use {
                BitmapFactory.decodeFileDescriptor(it.fileDescriptor)?.let(::widgetCover)
            }
        } catch (_: IOException) {
            null
        }
    }

    companion object {
        private val providers = listOf(CompactWidget::class.java, ExpandedWidget::class.java)

        fun installed(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            return providers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
        }
    }
}
