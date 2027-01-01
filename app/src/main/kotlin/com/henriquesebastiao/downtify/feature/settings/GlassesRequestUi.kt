package com.henriquesebastiao.downtify.feature.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.BuildConfig
import com.henriquesebastiao.downtify.R
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus

@RequiresApi(29)
@Composable
internal fun GlassesRequestOptions(link: MetaRemote, dismiss: () -> Unit) {
    val requests = link.requests
    val context = LocalContext.current
    var enabling by rememberSaveable { mutableStateOf(false) }
    val contract = remember { Wearables.RequestPermissionContract() }
    val permission = rememberLauncherForActivityResult(contract) { result ->
        if (result.getOrNull() == PermissionStatus.Granted && link.status.linked) {
            if (enabling) requests.enable() else {
                dismiss()
                requests.start()
            }
        } else {
            requests.disable()
            Toast.makeText(context, "Glasses microphone access is off.", Toast.LENGTH_SHORT).show()
        }
    }
    fun ask(automatic: Boolean) {
        enabling = automatic
        try {
            permission.launch(Permission.MICROPHONE)
        } catch (_: Exception) {
            Toast.makeText(context, "Open Meta AI and check your glasses.", Toast.LENGTH_SHORT).show()
        }
    }
    val ready = link.status.connected && !link.status.pending && link.status.remote == RemoteState.Off
    RequestControls(BuildConfig.META_BETA, requests.enabled, ready,
        toggle = { if (it) ask(true) else requests.disable() }, once = { ask(false) })
}

@Composable
internal fun RequestControls(beta: Boolean, enabled: Boolean, ready: Boolean, toggle: (Boolean) -> Unit, once: () -> Unit) {
    if (beta) {
        Row(Modifier.fillMaxWidth().toggleable(enabled, enabled = ready || enabled, role = Role.Switch,
            onValueChange = toggle), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Listen after voice launch", style = MaterialTheme.typography.titleMedium)
                Text("Say “Hey Meta, start Simply Sound” with Launch with Hey Meta enabled in Meta AI.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = enabled, onCheckedChange = null, enabled = ready || enabled)
        }
    }
    Text("After the tone, say “Play” and a song, artist, album or playlist. Your glasses listen once for up to 8 seconds.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = once, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text("Request music") }
}

@RequiresApi(29)
@Composable
internal fun GlassesRequestHost(requests: GlassesRequests) {
    val stage = requests.stage ?: return
    AlertDialog(
        onDismissRequest = requests::cancel,
        icon = { Icon(painterResource(R.drawable.output_glasses), contentDescription = null) },
        title = { Text(when (stage) {
            RequestStage.Preparing -> "Connecting to glasses…"
            RequestStage.Listening -> "Listening on glasses"
            RequestStage.Finding -> "Checking your library…"
        }) },
        text = {
            if (stage == RequestStage.Listening) {
                Text("Say “Play” followed by a song, artist, album or playlist.")
            }
        },
        confirmButton = { TextButton(onClick = requests::cancel) { Text("Cancel") } },
    )
}
