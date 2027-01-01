package com.henriquesebastiao.downtify.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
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
        if (this is ExpandedWidget) PlaybackWidgets.retireUnusedProvider(context)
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
    private val history: ListeningHistory,
) {
    private val lock = Mutex()
    private var observer: Job? = null

    fun start() {
        if (observer?.isActive == true) return
        observer = scope.launch(Dispatchers.IO) {
            sessions.ensureLoaded()
            combine(sessions.session, playback.live, library.likedIds, library.library) { _, _, _, _ -> Unit }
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
                    playback.send(
                        action, intent?.getStringExtra("track"), intent?.getBooleanExtra("liked", false) == true,
                        intent?.getStringExtra("owner"),
                    )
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
        val manager = AppWidgetManager.getInstance(context)
        val widgets = providers.flatMap { provider ->
            manager.getAppWidgetIds(ComponentName(context, provider)).map { id ->
                id to widgetSizes(manager.getAppWidgetOptions(id), provider == ExpandedWidget::class.java)
            }
        }
        if (widgets.isEmpty()) return@withLock
        val cover = if (session != null && track?.item != null) loadCover(track, session.baseUrl) else null
        val count = widgets.maxOf { (_, sizes) -> sizes.maxOf { it.albumCount } }
        val albums = if (count > 0 && session != null && track?.item != null) {
            loadAlbums(track, session.baseUrl, count)
        } else emptyList()
        val liked = track?.item?.mediaId in library.likedIds.value
        if (sessions.current?.playbackOwner != session?.playbackOwner) return@withLock
        for ((id, sizes) in widgets) {
            manager.updateAppWidget(id, sizes.adaptiveViews { widgetViews(context, it, track, liked, cover, albums) })
        }
    }

    private suspend fun loadAlbums(track: WidgetTrack, baseUrl: String, count: Int): List<WidgetAlbum> {
        val snapshot = library.library.value ?: return emptyList()
        val owner = sessions.current?.takeIf { it.playbackOwner == track.owner } ?: return emptyList()
        val recent = history.recentSongs(owner.accountOwner)
        val covers = mutableListOf<WidgetAlbum>()
        for ((album, songId) in albumCandidates(snapshot, recent, track.item?.mediaId).take(15)) {
            val source = Uri.parse(ServerUrls.cover(baseUrl, songId, ServerUrls.COVER_LARGE))
            val image = artwork.cached(songId, source)?.let { readBitmap(it) }
                ?: localCover(ServerUrls.cover(baseUrl, songId, ServerUrls.COVER_SMALL))
                ?: continue
            covers += WidgetAlbum(album.id, album.title, album.artist, widgetCover(image, 144).image)
            if (covers.size == count) break
        }
        return covers
    }

    // Read only from the app's image cache, including artwork already seen in the library.
    private suspend fun localCover(url: String): Bitmap? {
        val request = ImageRequest.Builder(context).data(url).size(256).allowHardware(false)
            .networkCachePolicy(CachePolicy.DISABLED).build()
        return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    // The cache validates the current account and path. No network requests from the launcher.
    private suspend fun loadCover(track: WidgetTrack, baseUrl: String): WidgetCover? {
        val item = track.item ?: return null
        val source = item.mediaMetadata.artworkUri ?: return null
        val uri = if (source.scheme == "content") source else {
            val url = if (canLike(item.mediaId)) Uri.parse(ServerUrls.cover(baseUrl, item.mediaId, ServerUrls.COVER_LARGE)) else source
            artwork.cached(item.mediaId, url)
                ?: return localCover(url.toString())?.let { widgetCover(it) }
        }
        return readBitmap(uri)?.let { widgetCover(it) }
    }

    private fun readBitmap(uri: Uri): Bitmap? = try {
        artwork.open(uri, "r").use { BitmapFactory.decodeFileDescriptor(it.fileDescriptor) }
    } catch (_: IOException) {
        null
    }

    companion object {
        private val providers = listOf(CompactWidget::class.java, ExpandedWidget::class.java)

        // Some launchers ignore hide_from_picker. Keep the old receiver only while it has live pins.
        fun retireUnusedProvider(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val legacy = ComponentName(context, ExpandedWidget::class.java)
            val packages = context.packageManager
            if (packages.getComponentEnabledSetting(legacy) == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT &&
                manager.getAppWidgetIds(legacy).isEmpty()
            ) {
                packages.setComponentEnabledSetting(
                    legacy, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
                )
            }
        }

        fun installed(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            return providers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
        }
    }
}

// Prefer a recently played song's cached sleeve, then fill spare slots from new releases.
internal fun albumCandidates(snapshot: LibrarySnapshot, recent: List<String>, current: String?) = sequence {
    val seen = mutableSetOf<String>()
    snapshot.byId[current]?.let { seen += it.albumId }
    for (id in recent) {
        val song = snapshot.byId[id] ?: continue
        val album = snapshot.albumsById[song.albumId] ?: continue
        if (song.hasCover && seen.add(album.id)) yield(album to id)
    }
    for (album in snapshot.albums.sortedByDescending { it.added }) {
        val id = album.coverTrackId ?: continue
        if (seen.add(album.id)) yield(album to id)
    }
}
