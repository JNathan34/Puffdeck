package com.henriquesebastiao.downtify

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.henriquesebastiao.downtify.core.data.offline.OfflineRepository
import com.henriquesebastiao.downtify.core.data.sync.SyncCoordinator
import com.henriquesebastiao.downtify.core.network.di.DefaultClient
import com.henriquesebastiao.downtify.widget.PlaybackWidgets
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import okhttp3.OkHttpClient

@HiltAndroidApp
class DowntifyApplication :
    Application(),
    Configuration.Provider,
    SingletonImageLoader.Factory {

    @Inject lateinit var widgets: Lazy<PlaybackWidgets>

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var syncCoordinator: SyncCoordinator
    @Inject lateinit var socialAlerts: com.henriquesebastiao.downtify.feature.social.SocialAlerts

    @Inject lateinit var offline: OfflineRepository

    @Inject
    @DefaultClient
    lateinit var httpClient: Lazy<OkHttpClient>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        syncCoordinator.start()
        socialAlerts.start()
        offline.start()
        PlaybackWidgets.retireUnusedProvider(this)
        if (PlaybackWidgets.installed(this)) widgets.get().start()
        if (!BuildConfig.DEBUG) {
            com.henriquesebastiao.downtify.updates.UpdateWorker.schedule(this)
            com.henriquesebastiao.downtify.updates.Updates.observe(this)
        }
    }

    /** Covers load through the app's OkHttp client, so they carry the device token. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { httpClient.get() }))
            if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory())
            else add(coil3.gif.GifDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, MEMORY_CACHE_PERCENT).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("covers")).maxSizeBytes(DISK_CACHE_BYTES).build() }
        .crossfade(true)
        .build()

    private companion object {
        const val MEMORY_CACHE_PERCENT = 0.2
        const val DISK_CACHE_BYTES = 256L * 1024 * 1024
    }
}
