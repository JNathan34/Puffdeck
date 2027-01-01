package com.henriquesebastiao.downtify.feature.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.MediaRoute2Info
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.player.AudioOutputs
import com.henriquesebastiao.downtify.core.player.OutputDevice
import com.henriquesebastiao.downtify.core.player.OutputState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val bluetoothMedia = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID,
)

private val permissionNames = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)

private fun Context.hasRoutingAccess() = permissionNames.all {
    checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
}

private enum class Step { Offer, Permission, Transferring, Controls, Instructions }

/** Only offer a system-wide transfer after the app-specific preference was declined. */
@Composable
internal fun OutputRecovery(target: OutputDevice, active: OutputDevice?) = key(target.id, active?.id) {
    val context = LocalContext.current
    val speaker = target.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    val canTransfer = Build.VERSION.SDK_INT >= 35 && active != null &&
        ((speaker && active.type in bluetoothMedia) || target.type in bluetoothMedia)
    var step by remember { mutableStateOf(if (canTransfer) Step.Offer else Step.Controls) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        step = if (context.hasRoutingAccess()) Step.Transferring else Step.Controls
    }
    val transferring = step == Step.Transferring
    if (transferring && Build.VERSION.SDK_INT >= 35) {
        LaunchedEffect(target.id) {
            try {
                transferMedia(context, target)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                // Access can be revoked between discovery and transfer.
            } catch (_: IllegalStateException) {
                // Some manufacturers don't expose the system controller.
            } catch (_: IllegalArgumentException) {
                // The route disappeared.
            } finally {
                step = Step.Controls
            }
        }
    }
    if (step == Step.Offer) {
        val explanation = if (context.hasRoutingAccess()) "This changes Android's media output."
            else "Allow Nearby devices to switch Android's media output here."
        Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(
            onClick = {
                if (context.hasRoutingAccess()) step = Step.Transferring
                else {
                    step = Step.Permission
                    permissions.launch(permissionNames)
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(if (speaker) "Switch to this phone" else "Switch media output")
        }
    }
    if (transferring) {
        Text("Switching media output...", style = MaterialTheme.typography.bodyMedium)
    } else if (step != Step.Permission) {
        if (Build.VERSION.SDK_INT >= 34 && step != Step.Instructions) {
            TextButton(onClick = {
                val shown = runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }
                    .getOrDefault(false)
                if (!shown) step = Step.Instructions
            }, modifier = Modifier.fillMaxWidth()) { Text("Open Android media output") }
        } else {
            Text("Swipe down and choose your device in the media controls.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// AudioDeviceInfo IDs and MediaRoute2Info IDs are unrelated. Never guess between two headphones.
@RequiresApi(35)
internal fun findTransferRoute(target: OutputDevice, routes: List<MediaRoute2Info>): MediaRoute2Info? =
    routes.singleOrNull { route ->
        route.isSystemRoute && when (target.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> route.type == MediaRoute2Info.TYPE_BUILTIN_SPEAKER
            in bluetoothMedia -> route.type in bluetoothMedia && target.name.isNotBlank() &&
                target.name.equals(route.name.toString(), ignoreCase = true)
            else -> false
        }
    }

@RequiresApi(35)
internal suspend fun transferMedia(
    context: Context,
    target: OutputDevice,
    router: MediaRouter2 = MediaRouter2.getInstance(context),
    readOutput: () -> OutputState = {
        AudioOutputs.recheck()
        AudioOutputs.state.value
    },
) {
    val callback = object : MediaRouter2.RouteCallback() {}
    val preference = RouteDiscoveryPreference.Builder(listOf(MediaRoute2Info.FEATURE_LIVE_AUDIO), false).build()
    // Registration keeps the router attached while Android populates the local transferable routes.
    router.registerRouteCallback(context.mainExecutor, callback, preference)
    try {
        var sent = false
        repeat(20) { attempt ->
            val state = readOutput()
            if (!state.playing || state.failedDevice != target.id || target !in state.devices) return
            if (!sent) {
                if (attempt >= 8) return
                val route = findTransferRoute(target, router.systemController.transferableRoutes)
                if (route != null) {
                    router.transferTo(route)
                    sent = true
                }
            }
            delay(200)
        }
    } finally {
        router.unregisterRouteCallback(callback)
    }
}
