package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.henriquesebastiao.downtify.BuildConfig
import com.henriquesebastiao.downtify.ui.common.GroupedList
import com.henriquesebastiao.downtify.ui.common.GroupedRow
import com.henriquesebastiao.downtify.ui.common.RowAction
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
    var mapping by remember { mutableStateOf<RemoteKey?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf("") }
    var attached by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { attached = false } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        GlassesControls.load(context)
        AudioOutputs.recheck()
    }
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


    val link = if (supportsMeta) (activity as? MainActivity)?.glasses else null
    val status = link?.status ?: MetaStatus()
    var sheet by remember { mutableStateOf<DeviceSheet?>(null) }
    var installed by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && activity != null) {
            link?.register(activity, remove)
            sheet = null
        } else denied = true
    }
    DisposableEffect(link) {
        link?.enter()
        onDispose { link?.leave() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        installed = context.packageManager.getLaunchIntentForPackage(META) != null
        if (context.nearbyGranted()) denied = false
    }
    fun request(unlink: Boolean) {
        if (!installed) return openMeta()
        if (activity == null || link == null) return
        if (!context.nearbyGranted()) {
            remove = unlink
            permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            link.register(activity, unlink)
            sheet = null
        }
    }
    fun controls() { sheet = if (profile.name.isBlank()) DeviceSheet.Audio else DeviceSheet.Controls }
    val outputs = state.devices.filter { it.bluetoothMedia }
    val suggested = outputs.singleOrNull { it.name.isNotBlank() && it.name == status.name }
    val supported = supportsMeta
    val remoteOn = status.remote != RemoteState.Off
    fun startRemote() {
        if (linked == null) {
            if (suggested == null || profile.name.isNotBlank()) {
                sheet = DeviceSheet.Audio
                return
            }
            save(GlassesProfile(suggested.name))
        }
        link?.startRemote()
    }

    GlassesCard(state, profile, status, supported,
        manage = { sheet = DeviceSheet.Connect },
        primary = {
            when {
                remoteOn -> link?.stopRemote()
                !supported -> controls()
                status.linked && context.nearbyGranted() && !status.connected -> openMeta()
                else -> sheet = DeviceSheet.Connect
            }
        })
    val destination = when {
        state.playing && active != null -> active.name
        state.preferred != null -> state.devices.firstOrNull { it.id == state.preferred }?.name
        else -> null
    }
    GroupedList(listOf(
        GroupedRow("Button controls", RowAction.Click(::controls, DowntifyIcons.ChevronRight),
            profile.name.ifBlank { "Set up Bluetooth buttons" }, DowntifyIcons.Graphic),
        GroupedRow("Audio output", RowAction.Click({ output = true }, DowntifyIcons.ChevronRight),
            destination ?: "Choose where to listen", R.drawable.output_bluetooth),
        GroupedRow(if (scanning) "Scanning…" else "Scan PC QR code", RowAction.Click(::scan, DowntifyIcons.ChevronRight),
            scanError.ifEmpty { "Sign in on your computer" }, R.drawable.output_desktop, enabled = !scanning),
    ))
    if (shortcuts?.isRequestPinShortcutSupported == true) {
        TextButton(modifier = Modifier.padding(horizontal = 12.dp), onClick = {
            if (!runCatching { shortcuts.requestPinShortcut(resumeShortcut(context), null) }.getOrDefault(false))
                Toast.makeText(context, "Your launcher couldn't add this shortcut.", Toast.LENGTH_SHORT).show()
        }) {
            Icon(painterResource(DowntifyIcons.Play), null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Pin Resume music")
        }
    }
    if (output) OutputPicker { output = false }
    sheet?.takeIf { mapping == null }?.let { page ->
        PuffSheet({ sheet = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(page.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                when (page) {
                    DeviceSheet.Connect -> {
                        if (status.linked && context.nearbyGranted()) {
                            Hint(if (status.connected) "Connected through Meta AI" else "Paired in Meta AI · Offline")
                            if (link != null && !remoteOn) {
                                GlassesRequestOptions(link, dismiss = { sheet = null })
                                HorizontalDivider()
                            }
                            DeviceRow(R.drawable.output_glasses, "Open Meta AI", "Glasses and gesture settings", ::openMeta)
                            if (status.connected && !remoteOn) DeviceRow(DowntifyIcons.Graphic, "Capture button", "Optional music remote") {
                                sheet = DeviceSheet.Remote
                            }
                            TextButton(onClick = { request(true) }, enabled = !status.pending && !remoteOn) {
                                Text("Disconnect Simply Sound", color = colors.error)
                            }
                        } else {
                            Hint("Connect through Meta AI to request music from your library. Meta controls Assign defaults and the Music touchpad shortcut.")
                            if (BuildConfig.META_BETA) {
                                Hint("Accept the Simply Sound beta invite for your Meta account and turn off Developer Mode before connecting.")
                            } else {
                                Text("Developer Mode", fontWeight = FontWeight.Bold)
                                Hint("In Meta AI, go to App info and tap App version five times. Turn on Developer Mode for your glasses.")
                                Hint("Connecting may replace another developer app, such as Dotcha. Bluetooth controls work without this step.")
                            }
                            if (installed) TextButton(onClick = ::openMeta) { Text("Open Meta AI") }
                            Button(onClick = { request(false) }, modifier = Modifier.fillMaxWidth(), enabled = !status.pending) {
                                Text(if (installed) "Continue in Meta AI" else "Get Meta AI")
                            }
                            OutlinedButton(onClick = ::controls, modifier = Modifier.fillMaxWidth()) {
                                Text("Use Bluetooth controls")
                            }
                        }
                        if (denied) DeviceRow(DowntifyIcons.Settings, "Allow Nearby devices", "Open app permissions") {
                            context.launchDeviceSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                "package:${context.packageName}".toUri()))
                        }
                    }
                    DeviceSheet.Remote -> {
                        Hint("Hold the physical capture button to resume music. Hold it again while playing to switch playlists, favourites first.")
                        Hint("This takes over the capture button during the session. It stops when you take the glasses off or pause for two minutes.")
                        Button(onClick = { sheet = null; startRemote() }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (linked == null && (suggested == null || profile.name.isNotBlank())) "Choose glasses audio" else "Start remote")
                        }
                    }
                    DeviceSheet.Audio -> {
                        Hint("Choose your glasses from connected Bluetooth devices.")
                        if (outputs.isEmpty()) Hint("No Bluetooth audio devices connected.")
                        outputs.sortedByDescending { it.kind() == OutputKind.Glasses }.forEach { device ->
                            val unique = device.name.isNotBlank() && outputs.count { it.name == device.name } == 1
                            DeviceRow(device.kind().icon, device.name.ifBlank { "Unnamed device" },
                                if (unique) "Use these glasses" else "Rename in Bluetooth settings") {
                                if (unique) {
                                    if (profile.name != device.name) {
                                        link?.stopRemote()
                                        save(GlassesProfile(device.name))
                                    }
                                    AudioOutputs.choose(device.id)
                                    sheet = DeviceSheet.Controls
                                } else bluetooth()
                            }
                        }
                        DeviceRow(R.drawable.output_bluetooth, "Bluetooth settings", "Pair or reconnect", ::bluetooth)
                        DeviceRow(R.drawable.output_glasses, if (installed) "Open Meta AI" else "Get Meta AI", "Set up your glasses", ::openMeta)
                    }
                    DeviceSheet.Controls -> {
                        DeviceRow(R.drawable.output_glasses, profile.name, if (linked == null) "Disconnected · Change" else "Connected · Change") {
                            sheet = DeviceSheet.Audio
                        }
                        if (linked != null) {
                            val playing = state.playing && state.routed == linked.id
                            val failed = state.failed && state.failedDevice == linked.id
                            val selected = state.preferred == linked.id
                            if (failed || (!playing && !selected) || actions.hasMedia) {
                                FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = !state.pending, onClick = {
                                    when {
                                        failed -> { sheet = null; output = true }
                                        playing || selected -> actions.onTogglePlayback()
                                        else -> AudioOutputs.choose(linked.id)
                                    }
                                }) { Text(when {
                                    failed -> "Choose output"
                                    playing -> "Pause"
                                    !selected -> "Use glasses"
                                    else -> "Resume music"
                                }) }
                            }
                        }
                        ButtonBindings(profile, onChoose = { mapping = it })
                        if (last.isNotBlank() && linked != null) Hint("Last button · $last")
                        Row(Modifier.fillMaxWidth().toggleable(profile.autoSelect, role = Role.Switch) {
                            save(profile.copy(autoSelect = it))
                            if (it && linked != null) AudioOutputs.choose(linked.id)
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text("Prefer on reconnect", Modifier.weight(1f))
                            Switch(checked = profile.autoSelect, onCheckedChange = null)
                        }
                        TextButton(onClick = {
                            link?.stopRemote()
                            if (linked != null && state.preferred == linked.id) AudioOutputs.choose(null)
                            save(GlassesProfile())
                            sheet = null
                        }) { Text("Forget audio device", color = colors.error) }
                    }
                }
            }
        }
    }
    mapping?.let { button ->
        PuffSheet({ mapping = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(button.gesture(), style = MaterialTheme.typography.titleLarge)
                Hint("Resume or switch playlist picks up where you paused. While playing, it moves to another playlist, favourites first.")
                RemoteAction.entries.sortedBy { if (it == RemoteAction.SMART) 0 else 1 }.forEach { action ->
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

private enum class DeviceSheet(val title: String) {
    Connect("Meta AI"), Remote("Capture button"), Audio("Glasses audio"), Controls("Button controls")
}

@Composable
private fun Hint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

internal fun RemoteKey.gesture() = when (this) {
    RemoteKey.NEXT -> "Double tap"
    RemoteKey.PREVIOUS -> "Triple tap"
    RemoteKey.HOLD -> "Hold play / pause"
}

@Composable
internal fun ButtonBindings(profile: GlassesProfile, onChoose: (RemoteKey) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Hint("Choose what happens when Android sends a media button. Meta’s Spotify Tap stays separate.")
    RemoteKey.entries.forEach { key ->
        val action = profile.action(key)
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(key) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(key.gesture(), fontWeight = FontWeight.SemiBold)
                Text(if (action == RemoteAction.SYSTEM) when (key) {
                    RemoteKey.NEXT -> "Next song"
                    RemoteKey.PREVIOUS -> "Previous song"
                    RemoteKey.HOLD -> "System default"
                } else action.label, style = MaterialTheme.typography.bodyMedium, color = colors.primary)
            }
            Icon(painterResource(DowntifyIcons.ChevronRight), null, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun GlassesCard(
    state: OutputState, profile: GlassesProfile, status: MetaStatus, supported: Boolean,
    manage: () -> Unit, primary: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val device = profile.connected(state.devices)
    val playing = state.playing && device != null && state.routed == device.id
    val remoteOn = status.remote != RemoteState.Off
    val detail = when {
        status.pending -> "Waiting for Meta AI…"
        status.remote == RemoteState.Starting -> "Starting remote…"
        status.remote == RemoteState.Ready -> "Hold the capture button"
        status.linked && !status.connected -> "Meta AI linked · Offline"
        status.connected -> listOfNotNull("Meta AI linked", status.battery?.let { "$it%" }).joinToString(" · ")
        playing -> "Playing here · Bluetooth"
        device != null -> "Bluetooth connected"
        profile.name.isNotEmpty() -> "Bluetooth disconnected"
        !supported -> "Bluetooth controls"
        else -> "Request music from your library"
    }
    Surface(Modifier.padding(horizontal = 16.dp), shape = RoundedCornerShape(26.dp), color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
            colors.primary.copy(alpha = .16f), colors.surfaceContainer, colors.surfaceContainer))).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(58.dp).background(colors.primary.copy(alpha = .13f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.output_glasses), null, Modifier.size(38.dp), tint = colors.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(status.name.ifBlank { profile.name }.ifBlank { "Meta glasses" },
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text(detail, color = if (status.connected || playing) colors.primary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (status.linked && (!status.connected || remoteOn)) IconButton(onClick = manage) {
                    Icon(painterResource(DowntifyIcons.Settings), "Manage Meta AI")
                }
            }
            if (status.message.isNotBlank()) Text(status.message, color = colors.error, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = primary, enabled = !status.pending, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)) {
                Text(when {
                    remoteOn -> "Stop remote"
                    !supported -> "Bluetooth controls"
                    !status.linked -> "Connect Meta AI"
                    !status.connected -> "Open Meta AI"
                    else -> "Music controls"
                })
            }
        }
    }
}
