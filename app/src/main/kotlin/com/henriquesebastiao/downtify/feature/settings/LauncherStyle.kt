package com.henriquesebastiao.downtify.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Alias overrides are persisted by Android, including across in-place updates. */
internal enum class LauncherStyle(
    private val suffix: String,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
) {
    SimplySound("SimplySound", R.string.app_name, R.mipmap.ic_launcher),
    Spotify("Spotify", R.string.spotify_launcher_label, R.mipmap.ic_spotify);

    fun component(context: Context) = ComponentName(context.packageName, context.packageName + ".launcher." + suffix)

    private fun enabled(context: Context) = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == SimplySound
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    fun activate(context: Context) {
        val pm = context.packageManager
        val other = entries.first { it != this }
        val target = component(context)
        val previous = other.component(context)
        val enable = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val disable = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val flags = PackageManager.DONT_KILL_APP
        if (Build.VERSION.SDK_INT >= 33) {
            pm.setComponentEnabledSettings(
                listOf(
                    PackageManager.ComponentEnabledSetting(target, enable, flags),
                    PackageManager.ComponentEnabledSetting(previous, disable, flags),
                ),
            )
        } else {
            // Older Android has no batch operation. Never leave the app without an enabled launcher.
            val original = pm.getComponentEnabledSetting(target)
            pm.setComponentEnabledSetting(target, enable, flags)
            try {
                pm.setComponentEnabledSetting(previous, disable, flags)
            } catch (e: RuntimeException) {
                if (other.enabled(context)) pm.setComponentEnabledSetting(target, original, flags)
                throw e
            }
        }
    }

    companion object {
        fun current(context: Context) = if (Spotify.enabled(context)) Spotify else SimplySound
    }
}

@Composable
internal fun LauncherSheet(selected: LauncherStyle, onSelected: (LauncherStyle) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var failed by remember { mutableStateOf(false) }
    val lifecycleScope = LocalLifecycleOwner.current.lifecycleScope
    PuffSheet(onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.launcher_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.launcher_hint), style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LauncherStyle.entries.forEach { style ->
                    val checked = style == selected
                    val preview = remember(context, style) {
                        requireNotNull(context.getDrawable(style.icon)).toBitmap(192, 192).asImageBitmap()
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (checked) colors.primaryContainer else colors.surfaceContainerHigh,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton) {
                                try {
                                    style.activate(context)
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        runCatching { LauncherShortcut.refresh(context.applicationContext) }
                                    }
                                    onSelected(LauncherStyle.current(context))
                                    onDismiss()
                                } catch (_: RuntimeException) {
                                    failed = true
                                }
                            }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Image(preview, null, Modifier.size(48.dp))
                            Text(stringResource(style.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            RadioButton(selected = checked, onClick = null)
                        }
                    }
                }
            }
            if (selected == LauncherStyle.Spotify) FollowIcon()
            if (failed) Text(stringResource(R.string.launcher_failed), color = colors.error)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun FollowIcon() {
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
