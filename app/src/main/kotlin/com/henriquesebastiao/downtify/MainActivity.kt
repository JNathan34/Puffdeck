package com.henriquesebastiao.downtify

import com.henriquesebastiao.downtify.feature.social.ChatTarget
import com.henriquesebastiao.downtify.feature.social.EXTRA_CHAT
import com.henriquesebastiao.downtify.feature.social.EXTRA_OWNER

import android.app.SearchManager
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import com.henriquesebastiao.downtify.feature.settings.supportsMeta
import com.henriquesebastiao.downtify.feature.settings.MetaRemote
import com.henriquesebastiao.downtify.feature.settings.MetaRegistrationHost
import com.henriquesebastiao.downtify.feature.settings.MetaVoice
import android.provider.MediaStore
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.henriquesebastiao.downtify.core.data.settings.UserSettings
import com.henriquesebastiao.downtify.feature.settings.LocalSyncedPhotos
import com.henriquesebastiao.downtify.feature.settings.LocalThemeImages
import com.henriquesebastiao.downtify.feature.settings.ThemeImages
import com.henriquesebastiao.downtify.feature.settings.SoundTheme
import com.henriquesebastiao.downtify.feature.settings.isDark
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.feature.settings.LauncherShortcut
import com.henriquesebastiao.downtify.feature.settings.PersonalShortcut
import com.henriquesebastiao.downtify.feature.settings.applyTaskIcon
import com.henriquesebastiao.downtify.feature.settings.LauncherStyle
import com.henriquesebastiao.downtify.ui.DowntifyApp
import com.henriquesebastiao.downtify.ui.common.LocalSwipeToQueueEnabled
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var localMusic: com.henriquesebastiao.downtify.core.data.library.LocalMusic
    @Inject lateinit var player: PlayerController
    @Inject lateinit var themeImages: ThemeImages

    internal val glasses by viewModels<MetaRemote>()
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !viewModel.isReady }
        val style = LauncherStyle.current(this)
        val personal = runCatching { PersonalShortcut.read(this) }.getOrNull()
        applyTaskIcon(personal?.name ?: getString(style.label), style, personal?.photo)
        if ((android.os.Build.VERSION.SDK_INT < 31 && style != LauncherStyle.SimplySound) || personal?.photo != null) {
            splash.setOnExitAnimationListener { screen ->
                val view = runCatching { screen.iconView }.getOrNull() ?: return@setOnExitAnimationListener screen.remove()
                val image = com.henriquesebastiao.downtify.feature.settings.appMark(this)
                view.overlay.add(android.graphics.drawable.BitmapDrawable(resources, image).apply {
                    setBounds(0, 0, view.width, view.height)
                })
                screen.view.animate().alpha(0f).setDuration(160).withEndAction { screen.remove() }.start()
            }
        }
        handleIntent(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    viewModel.appState.collectLatest { state ->
                        if (state !is AppState.SignedIn) return@collectLatest
                        while (isActive) {
                            try {
                                player.connectActivity()
                                awaitCancellation()
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                // A transient bind failure must not leave the mini player
                                // absent until another Activity restart. No URLs/tokens logged.
                                Log.w("PlaybackConnection", "Controller connection failed; retrying while visible")
                                delay(1_000)
                            }
                        }
                    }
                } finally {
                    player.release()
                }
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val appearance = settings ?: UserSettings()
            val darkTheme = appearance.isDark(isSystemInDarkTheme())
            DisposableEffect(darkTheme) {
                val bars = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                onDispose {}
            }
            val amoled = darkTheme && settings?.amoled == true
            // The window shows through during transitions and when the keyboard resizes the screen.
            DisposableEffect(amoled) {
                val original = window.decorView.background
                if (amoled) window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
                onDispose { if (amoled) window.setBackgroundDrawable(original) }
            }
            SoundTheme(appearance, darkTheme) {
                CompositionLocalProvider(
                    LocalSwipeToQueueEnabled provides appearance.swipeToQueue,
                    LocalThemeImages provides themeImages,
                    LocalSyncedPhotos provides appearance.looks.syncedPhotos,
                ) {
                    DowntifyApp(viewModel = viewModel)
                }
                BrowserLoginHost(viewModel)
                if (!BuildConfig.DEBUG) {
                    val scan by viewModel.browserScan.collectAsStateWithLifecycle()
                    if (scan == null) com.henriquesebastiao.downtify.updates.UpdatePrompt()
                }
                if (BuildConfig.META_BETA && supportsMeta) MetaRegistrationHost(glasses, this@MainActivity)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { PersonalShortcut.reassign(applicationContext) }
            runCatching { LauncherShortcut.refresh(applicationContext) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (BuildConfig.META_BETA && supportsMeta && intent != null) {
            if (glasses.handleRegistration(intent)) return
            if (glasses.initialize() && MetaVoice.handle(intent, glasses::onVoiceLaunch)) return
        }
        val peer = intent?.getIntExtra(EXTRA_CHAT, 0) ?: 0
        if (peer > 0 && intent != null) {
            viewModel.chatTarget.value = ChatTarget(peer, intent.getStringExtra(EXTRA_OWNER).orEmpty())
            intent.removeExtra(EXTRA_CHAT)
            intent.removeExtra(EXTRA_OWNER)
            return
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri?.scheme == "content" && (intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0 &&
                (intent.type == null || intent.type?.startsWith("audio/") == true)
            ) {
                intent.data = null
                lifecycleScope.launch {
                    try {
                        val track = localMusic.add(uri)
                        player.play(listOf(track), 0, com.henriquesebastiao.downtify.core.model.PlaybackContext(
                            com.henriquesebastiao.downtify.core.model.PlaybackContextType.Songs, "", "Local Files"))
                        viewModel.openPlayer.value = true
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        android.widget.Toast.makeText(this@MainActivity,
                            "Couldn’t open this audio. Sign in and choose a playable file.", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                return
            }
            val request = browserScanId(intent.dataString) ?: return
            intent.data = null
            viewModel.browserScan.value = request
            return
        }
        if (intent?.getBooleanExtra("openPlayer", false) == true) {
            intent.removeExtra("openPlayer")
            viewModel.openPlayer.value = true
        }
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            val query = intent.getStringExtra(SearchManager.QUERY)?.trim().orEmpty()
            intent.action = Intent.ACTION_MAIN
            lifecycleScope.launch {
                try {
                    player.playLibrarySearch(query)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    Log.w("PlaybackConnection", "Could not start library search playback")
                }
            }
        }
    }
}
