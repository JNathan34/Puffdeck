package com.henriquesebastiao.downtify.feature.player

import android.media.AudioDeviceInfo as Device
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.player.AudioOutputs
import com.henriquesebastiao.downtify.core.player.OutputDevice
import com.henriquesebastiao.downtify.core.player.OutputState
import com.henriquesebastiao.downtify.ui.common.PuffSheet

internal enum class OutputKind(val icon: Int, val label: String) {
    Phone(R.drawable.output_phone, "Phone"),
    Tablet(R.drawable.output_tablet, "Tablet"),
    Hub(R.drawable.output_hub, "Smart display"),
    Glasses(R.drawable.output_glasses, "Smart glasses"),
    Buds(R.drawable.output_earbuds, "Earbuds"),
    Headset(R.drawable.output_headset, "Headset"),
    Headphones(R.drawable.ic_player_headphones, "Headphones"),
    Speaker(R.drawable.output_speaker, "Speaker"),
    Laptop(R.drawable.output_laptop, "Laptop"),
    Desktop(R.drawable.output_desktop, "Computer"),
    Projector(R.drawable.output_projector, "Projector"),
    TV(R.drawable.output_tv, "TV"),
    Bluetooth(R.drawable.output_bluetooth, "Bluetooth audio"),
    Car(R.drawable.output_car, "Car audio"),
    USB(R.drawable.output_usb, "USB audio"),
    Hearing(R.drawable.output_hearing, "Hearing aid"),
    Automatic(R.drawable.output_auto, "Automatic"),
}

// Android reports many very different products as A2DP. Prefer specific model names over that transport.
internal fun OutputDevice.kind(): OutputKind {
    val n = name.lowercase().replace('-', ' ').replace('_', ' ')
    fun matches(vararg terms: String) = terms.any { it in n }
    return when {
        type == Device.TYPE_BUILTIN_SPEAKER -> OutputKind.Phone
        matches("nest hub", "home hub", "echo show", "smart display") -> OutputKind.Hub
        matches("rb meta", "ray ban", "rayban", "oakley meta", "smart glasses", "meta glasses", "meta vanguard", "meta hstn") -> OutputKind.Glasses
        matches("projector", "nebula capsule", "freestyle") -> OutputKind.Projector
        matches("ipad", "tablet", "galaxy tab", "pixel tab") -> OutputKind.Tablet
        matches("iphone", "pixel phone", "galaxy phone", "mobile phone") || n == "phone" -> OutputKind.Phone
        matches("laptop", "macbook", "notebook", "surface book", "thinkpad", "chromebook") -> OutputKind.Laptop
        matches("desktop", "imac", "mac mini", "mac studio", "computer", "gaming pc") || n == "pc" || n.endsWith(" pc") -> OutputKind.Desktop
        matches("airpods max", "headphone", "wh 1000", "beats studio pro") -> OutputKind.Headphones
        matches("buds", "airpods", "earpods", "wf 1000", "powerbeats", "earphones", "tws") -> OutputKind.Buds
        matches("headset", "gaming headset", "arctis") -> OutputKind.Headset
        matches("soundbar", "speaker", "nest audio", "nest mini", "home mini", "homepod", "echo dot", "sonos", "jbl flip", "jbl charge", "boom") -> OutputKind.Speaker
        matches("television", "chromecast", "bravia", " tv", "smarttv") || n == "tv" -> OutputKind.TV
        matches("car audio", "tesla", "ford sync", "bmw", "android auto", "toyota") -> OutputKind.Car
        else -> when (type) {
            Device.TYPE_WIRED_HEADPHONES -> OutputKind.Headphones
            Device.TYPE_BLE_HEADSET, Device.TYPE_USB_HEADSET, Device.TYPE_WIRED_HEADSET -> OutputKind.Headset
            Device.TYPE_USB_DEVICE, Device.TYPE_USB_ACCESSORY -> OutputKind.USB
            Device.TYPE_HEARING_AID -> OutputKind.Hearing
            Device.TYPE_HDMI, Device.TYPE_HDMI_ARC, Device.TYPE_HDMI_EARC -> OutputKind.TV
            Device.TYPE_BLUETOOTH_A2DP -> OutputKind.Bluetooth
            else -> OutputKind.Speaker
        }
    }
}

internal fun OutputState.displayKind(): OutputKind {
    val id = routed ?: preferred ?: lastRouted
    return devices.firstOrNull { it.id == id }?.kind() ?: OutputKind.Phone
}

@Composable
internal fun currentOutputIcon(): Int {
    val state by AudioOutputs.state.collectAsStateWithLifecycle()
    return state.displayKind().icon
}

@Composable
internal fun OutputButton(modifier: Modifier = Modifier, onDevices: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = onDevices ?: { open = true }, modifier = modifier) {
        Icon(painterResource(currentOutputIcon()), stringResource(R.string.audio_devices))
    }
    if (open) OutputPicker { open = false }
}

@Composable
internal fun OutputPicker(dismiss: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { AudioOutputs.recheck() }
    val state by AudioOutputs.state.collectAsStateWithLifecycle()
    PuffSheet(dismiss) { OutputList(state, AudioOutputs::choose) }
}

@Composable
internal fun OutputList(state: OutputState, select: (Int?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val target = state.devices.firstOrNull { it.id == state.failedDevice }
    val active = state.devices.firstOrNull { it.id == state.routed }
    val localName = state.devices.firstOrNull { it.type == Device.TYPE_BUILTIN_SPEAKER }?.name
    val ordered = state.devices.sortedBy { it.type != Device.TYPE_BUILTIN_SPEAKER }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 12.dp)) {
                Text(stringResource(R.string.audio_devices), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                Text(
                    when {
                        state.failed && target != null && active != null ->
                            "Still playing on " + active.title(localName) + "."
                        state.failed && target != null -> "Android couldn't confirm the switch."
                        state.failed -> "That output is unavailable. Choose another device."
                        state.pending -> "Switching output..."
                        state.playing && active == null -> "Waiting for Android to confirm the output."
                        state.playing -> "Choose where to listen."
                        else -> "Your choice applies when playback starts."
                    },
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                if (state.failed && state.playing && target != null) {
                    OutputRecovery(target, active)
                }
            }
        }
        item {
            OutputRow(OutputKind.Automatic, "Automatic", "Follow Android's media output", state.preferred == null && active == null,
                playing = false, highlightChoice = active == null, onClick = { select(null) })
        }
        item {
            Text("Connected devices", Modifier.padding(start = 6.dp, top = 14.dp, bottom = 4.dp),
                color = colors.primary, style = MaterialTheme.typography.labelLarge)
        }
        items(ordered, key = { it.id }) { device ->
            val kind = device.kind()
            val local = device.type == Device.TYPE_BUILTIN_SPEAKER
            val title = device.title(localName)
            val playing = device.id == state.routed && state.playing
            val preferred = device.id == state.preferred
            val detail = when {
                playing -> "Playing here"
                preferred && state.pending -> "Connecting..."
                preferred && !state.playing -> "Preferred output"
                local -> "Built-in speaker"
                title != kind.label -> kind.label
                else -> "Connected"
            }
            val chosen = playing || (preferred && !state.playing)
            OutputRow(kind, title, detail, chosen, playing, highlightChoice = active == null) { select(device.id) }
        }
        item {
            Text("To add a device, connect it via Bluetooth, USB or an audio cable.",
                Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun OutputDevice.title(localName: String?): String {
    if (type == Device.TYPE_BUILTIN_SPEAKER) return "This phone"
    return name.takeUnless { it.isBlank() || it == localName || it == "null" } ?: kind().label
}

@Composable
private fun OutputRow(
    kind: OutputKind, title: String, subtitle: String, chosen: Boolean,
    playing: Boolean, highlightChoice: Boolean, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val highlighted = playing || (chosen && highlightChoice)
    Surface(
        onClick = onClick, shape = RoundedCornerShape(18.dp),
        color = if (highlighted) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = if (highlighted) colors.primary else colors.surfaceContainerHighest) {
                Icon(painterResource(kind.icon), null, Modifier.size(42.dp).padding(9.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            if (playing || chosen) Icon(painterResource(if (playing) DowntifyIcons.Graphic else DowntifyIcons.CheckCircle),
                if (chosen) "Selected" else null)
        }
    }
}
