package com.henriquesebastiao.downtify.feature.settings

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.henriquesebastiao.downtify.MainActivity
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.browserScanId
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.player.*
import com.henriquesebastiao.downtify.feature.player.OutputKind
import com.henriquesebastiao.downtify.feature.player.OutputPicker
import com.henriquesebastiao.downtify.feature.player.kind
import com.henriquesebastiao.downtify.ui.common.PuffSheet

private const val META = "com.facebook.stella"

private fun Context.launchDeviceSettings(intent: Intent?) {
    if (intent == null || runCatching { startActivity(intent) }.isFailure) {
        Toast.makeText(this, "Open this setting on your phone.", Toast.LENGTH_SHORT).show()
    }
}

internal fun resumeShortcut(context: Context): ShortcutInfo = ShortcutInfo.Builder(context, "simply-sound.resume")
    .setShortLabel("Resume music")
    .setActivity(LauncherStyle.current(context).component(context))
    .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
    .setIntent(Intent(context, MainActivity::class.java).setAction(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH))
    .build()

@Composable
internal fun DevicesSection(actions: SettingsActions) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val state by AudioOutputs.state.collectAsStateWithLifecycle()
    val profile by GlassesControls.profile.collectAsStateWithLifecycle()
    val last by GlassesControls.lastButton.collectAsStateWithLifecycle()
    val linked = profile.connected(state.devices)
    val active = state.devices.find { it.id == state.routed }
    val colors = MaterialTheme.colorScheme
    var output by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    var mapping by remember { mutableStateOf<RemoteKey?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf("") }
    var attached by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { attached = false } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        GlassesControls.load(context)
        AudioOutputs.recheck()
    }
    val meta = remember { context.packageManager.getLaunchIntentForPackage(META) }
    val shortcuts = remember { context.getSystemService(ShortcutManager::class.java) }

    fun scan() {
        if (scanning) return
        scanning = true
        scanError = ""
        val unavailable = "Scanner unavailable. Use your phone camera to scan the code and open Simply Sound."
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
        try {
            GmsBarcodeScanning.getClient(activity ?: context, options).startScan()
                .addOnCompleteListener { task ->
                    if (!attached) return@addOnCompleteListener
                    scanning = false
                    if (task.isCanceled) return@addOnCompleteListener
                    if (!task.isSuccessful) {
                        scanError = unavailable
                        return@addOnCompleteListener
                    }
                    val id = browserScanId(task.result.rawValue)
                    if (id == null) scanError = "Use the QR code on the Simply Sound login page."
                    else actions.onBrowserScan(id)
                }
        } catch (_: Exception) {
            scanning = false
            scanError = unavailable
        }
    }
    fun save(value: GlassesProfile) {
        GlassesControls.save(context, value)
        AudioOutputs.recheck()
    }
    fun bluetooth() = context.launchDeviceSettings(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    fun openMeta() = context.launchDeviceSettings(context.packageManager.getLaunchIntentForPackage(META)
        ?: Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=com.facebook.stella".toUri()))

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        DeviceCard {
            DeviceRow(R.drawable.output_desktop, if (scanning) "Scanning…" else "Scan PC QR code",
                "Choose QR login on your computer, then check the matching number.", ::scan)
            if (scanError.isNotEmpty()) Text(scanError, Modifier.padding(16.dp), color = colors.error)
        }

        GlassesCard(state, profile, last, actions.hasMedia, { choose = true }, ::openMeta, meta != null,
            actions.onTogglePlayback, { linked?.let { AudioOutputs.choose(it.id) } }, { output = true })

        if (profile.name.isNotBlank()) {
            DeviceCard {
                Row(Modifier.fillMaxWidth().toggleable(profile.autoSelect, role = Role.Switch) {
                    save(profile.copy(autoSelect = it))
                    if (it && linked != null) AudioOutputs.choose(linked.id)
                }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Prefer these glasses", fontWeight = FontWeight.SemiBold)
                        Text("Select them when they reconnect without starting playback.",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Switch(checked = profile.autoSelect, onCheckedChange = null)
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                RemoteKey.entries.forEach { button ->
                    Row(Modifier.fillMaxWidth().clickable { mapping = button }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(button.label, Modifier.weight(1f))
                        Text(profile.action(button).label, color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        Icon(painterResource(DowntifyIcons.ChevronRight), null, Modifier.size(18.dp))
                    }
                }
                Text("Bindings apply to Android media keys while these glasses are the output. A hold assigned to Meta AI or another service stays with Meta.",
                    Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                TextButton(onClick = {
                    if (linked != null && state.preferred == linked.id) AudioOutputs.choose(null)
                    save(GlassesProfile())
                }, modifier = Modifier.padding(horizontal = 6.dp)) { Text("Forget in Simply Sound", color = colors.error) }
            }
        }
        DeviceCard {
            DeviceRow(R.drawable.output_bluetooth, "Audio output",
                active?.name?.takeIf { state.playing } ?: "Choose a connected device", { output = true })
            DeviceRow(DowntifyIcons.Settings, "Bluetooth settings", "Pair or reconnect an audio device", ::bluetooth)
            if (shortcuts?.isRequestPinShortcutSupported == true) {
                DeviceRow(DowntifyIcons.Play, "Pin Resume music", "Put a shortcut to your last queue on your home screen") {
                    if (runCatching { shortcuts.requestPinShortcut(resumeShortcut(context), null) }.getOrDefault(false).not())
                        Toast.makeText(context, "Your launcher couldn't add this shortcut.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    if (output) OutputPicker { output = false }
    if (choose) PuffSheet({ choose = false }) {
        val devices = state.devices.filter { it.bluetoothMedia }.sortedByDescending { it.kind() == OutputKind.Glasses }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Link your glasses", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Pair in Meta AI first. Select the Bluetooth name of your glasses below.",
                color = colors.onSurfaceVariant)
            if (devices.isEmpty()) Text("No Bluetooth audio devices connected.", Modifier.padding(vertical = 12.dp))
            devices.forEach { device ->
                val unique = device.name.isNotBlank() && devices.count { it.name == device.name } == 1
                DeviceRow(device.kind().icon, device.name.ifBlank { "Unnamed device" },
                    if (unique) "Use as glasses" else "Give these glasses a unique name in Bluetooth settings") {
                    if (unique) {
                        if (profile.name != device.name) save(GlassesProfile(device.name))
                        AudioOutputs.choose(device.id)
                        choose = false
                    } else bluetooth()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = ::openMeta) { Text("Meta AI") }
                FilledTonalButton(onClick = ::bluetooth) { Text("Bluetooth") }
            }
        }
    }
    mapping?.let { button ->
        PuffSheet({ mapping = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(button.label, style = MaterialTheme.typography.titleLarge)
                RemoteAction.entries.forEach { action ->
                    Row(Modifier.fillMaxWidth().clickable {
                        save(profile.copy(bindings = profile.bindings + (button to action)))
                        mapping = null
                    }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(action.label, Modifier.weight(1f))
                        if (profile.action(button) == action) Icon(painterResource(DowntifyIcons.Check), "Selected", tint = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun DeviceRow(icon: Int, title: String, detail: String, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = action).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = colors.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(painterResource(DowntifyIcons.ChevronRight), null, Modifier.size(18.dp))
    }
}

@Composable
internal fun GlassesCard(
    state: OutputState, profile: GlassesProfile, last: String, hasMedia: Boolean,
    choose: () -> Unit, openMeta: () -> Unit, installed: Boolean,
    toggle: () -> Unit, route: () -> Unit, outputs: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val device = profile.connected(state.devices)
    val selected = device != null && device.id == state.preferred
    val playing = state.playing && device != null && state.routed == device.id
    val failed = device != null && state.failedDevice == device.id && state.failed
    val status = when {
        playing -> "Playing here"
        failed -> "Check audio output"
        selected && state.pending -> "Switching…"
        selected -> "Selected for playback"
        device != null -> "Connected"
        profile.name.isNotEmpty() -> "Disconnected"
        else -> "Bluetooth audio"
    }
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
        colors.primary.copy(alpha = .18f), colors.surfaceContainer, colors.surfaceContainer)),
        RoundedCornerShape(26.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(58.dp).background(colors.primary.copy(alpha = .14f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.output_glasses), null, Modifier.size(38.dp), tint = colors.primary)
            }
            Column(Modifier.weight(1f)) {
                Text("Meta glasses", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (profile.name.isNotBlank()) Text(profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status, color = if (failed) colors.error else colors.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (device != null) {
            Button(onClick = when {
                failed -> outputs
                playing || selected -> toggle
                else -> route
            }, enabled = failed || (!state.pending && ((!selected && !playing) || hasMedia)), modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    failed -> "Choose output"
                    playing -> "Pause"
                    !selected -> "Use glasses"
                    !hasMedia -> "Choose a song in your library"
                    else -> "Resume music"
                })
            }
            if (last.isNotBlank()) Text("Last button received · " + last, color = colors.primary, style = MaterialTheme.typography.labelLarge)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = choose, modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                Text(if (profile.name.isBlank()) "Link glasses" else "Change")
            }
            OutlinedButton(onClick = openMeta, modifier = Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                Text(if (installed) "Open Meta AI" else "Get Meta AI")
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Text("Playback controls", fontWeight = FontWeight.SemiBold)
        fun assigned(key: RemoteKey, standard: String) =
            profile.action(key).takeUnless { it == RemoteAction.SYSTEM }?.label ?: standard
        buildList {
            add("One tap" to "Play / pause")
            add("Two taps" to assigned(RemoteKey.NEXT, "Next"))
            add("Three taps" to assigned(RemoteKey.PREVIOUS, "Previous"))
            add("Swipe" to "Volume")
            if (profile.action(RemoteKey.HOLD) != RemoteAction.SYSTEM) {
                add("Hold play / pause" to profile.action(RemoteKey.HOLD).label)
            }
        }.forEach { (key, action) ->
            Row(Modifier.fillMaxWidth()) {
                Text(key, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Text(action, Modifier.weight(1.3f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
        Text("Start a song in Simply Sound, then try “Hey Meta, pause” or “Hey Meta, play”. Meta decides which app receives voice commands and which services can be the default.",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
