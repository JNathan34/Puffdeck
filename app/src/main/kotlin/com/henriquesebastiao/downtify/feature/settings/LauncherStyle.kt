package com.henriquesebastiao.downtify.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.henriquesebastiao.downtify.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Alias overrides are persisted by Android, including across in-place updates. */
internal enum class LauncherArt(@DrawableRes val icon: Int) {
    Classic(R.mipmap.ic_launcher), Night(R.mipmap.ic_night), Frost(R.mipmap.ic_frost), Sunset(R.mipmap.ic_sunset),
    Vinyl(R.mipmap.ic_vinyl), Pulse(R.mipmap.ic_pulse), Orbit(R.mipmap.ic_orbit), Spotify(R.mipmap.ic_spotify),
}

internal enum class LauncherName(@StringRes val label: Int) {
    Original(R.string.app_name), Sound(R.string.launcher_sound), Music(R.string.launcher_music),
}

internal data class LauncherStyle(val art: LauncherArt, val title: LauncherName = LauncherName.Original) {
    val icon get() = art.icon
    val label get() = if (art == LauncherArt.Spotify) R.string.spotify_launcher_label else title.label
    val name get() = (if (art == LauncherArt.Classic) "SimplySound" else art.name) +
        (if (title == LauncherName.Original) "" else title.name)

    init {
        require(art != LauncherArt.Spotify || title == LauncherName.Original)
    }

    fun component(context: Context) = ComponentName(context.packageName, context.packageName + ".launcher." + name)

    private fun enabled(context: Context) = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == SimplySound
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    fun activate(context: Context) {
        val pm = context.packageManager
        val previous = entries.filter { it != this && it.enabled(context) }
        if (previous.isEmpty() && enabled(context)) return
        val target = component(context)
        val enable = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val disable = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val flags = PackageManager.DONT_KILL_APP
        if (Build.VERSION.SDK_INT >= 33) {
            pm.setComponentEnabledSettings(buildList {
                add(PackageManager.ComponentEnabledSetting(target, enable, flags))
                previous.forEach { add(PackageManager.ComponentEnabledSetting(it.component(context), disable, flags)) }
            })
        } else {
            // Enable the replacement before removing any old aliases. Also repair an interrupted switch.
            val original = pm.getComponentEnabledSetting(target)
            pm.setComponentEnabledSetting(target, enable, flags)
            try {
                previous.forEach { pm.setComponentEnabledSetting(it.component(context), disable, flags) }
            } catch (e: RuntimeException) {
                if (previous.any { it.enabled(context) }) pm.setComponentEnabledSetting(target, original, flags)
                throw e
            }
        }
    }

    companion object {
        val SimplySound = LauncherStyle(LauncherArt.Classic)
        val Spotify = LauncherStyle(LauncherArt.Spotify)
        val entries = LauncherArt.entries.flatMap { art ->
            if (art == LauncherArt.Spotify) listOf(Spotify)
            else LauncherName.entries.map { LauncherStyle(art, it) }
        }

        fun current(context: Context) = entries.firstOrNull { it.enabled(context) } ?: SimplySound
    }
}

@Composable
internal fun FollowIcon() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var supported by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return@launch
            runCatching {
                supported = manager.isRequestPinShortcutSupported
                pinned = manager.pinnedShortcuts.any { it.id == LauncherShortcut.ID }
                installed = withContext(Dispatchers.IO) { LauncherShortcut.source(context.packageManager) != null }
            }
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.launcher_seasonal), style = MaterialTheme.typography.titleMedium)
    Text(
        when {
            !supported && !pinned -> stringResource(R.string.launcher_unsupported)
            !installed -> stringResource(R.string.launcher_needs_spotify)
            pinned -> stringResource(R.string.launcher_following)
            else -> stringResource(R.string.launcher_pin_hint)
        },
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (installed && (supported || pinned)) {
        FilledTonalButton(
            onClick = {
                busy = true
                scope.launch {
                    val success = withContext(Dispatchers.IO) {
                        runCatching {
                            if (pinned) LauncherShortcut.refresh(context) else LauncherShortcut.pin(context)
                        }.getOrDefault(false)
                    }
                    message = when {
                        !success -> context.getString(R.string.launcher_pin_failed)
                        pinned -> context.getString(R.string.launcher_refreshed)
                        else -> null
                    }
                    busy = false
                }
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth(),
        ) { Text(if (pinned) stringResource(R.string.launcher_refresh) else stringResource(R.string.launcher_pin)) }
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
