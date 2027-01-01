package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import android.app.Activity
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import com.henriquesebastiao.downtify.R
import com.meta.wearable.dat.core.registration.RegistrationRequest

/** Owned by the activity ViewModel. Never retain an Activity or replay a completed flow. */
internal class MetaRegistrations {
    var pending by mutableStateOf<RegistrationRequest?>(null)
        private set
    private val recent = linkedSetOf<String>()

    fun offer(request: RegistrationRequest, busy: Boolean) {
        if (request.flowId == pending?.flowId || !recent.add(request.flowId)) return
        if (recent.size > 16) recent.remove(recent.first())
        if (busy || pending != null) decline(request) else pending = request
    }

    fun take(request: RegistrationRequest): Boolean {
        if (pending !== request) return false
        pending = null
        return true
    }

    fun cancel(request: RegistrationRequest) {
        if (take(request)) decline(request)
    }

    private fun decline(request: RegistrationRequest) {
        // Meta AI may have closed its return callback already. DAT requests are single-use.
        runCatching { request.cancelRegistration() }
    }
}

@RequiresApi(29)
@Composable
internal fun MetaRegistrationHost(link: MetaRemote, activity: Activity) {
    val request = link.registrations.pending ?: return
    key(request.flowId) {
        var asking by rememberSaveable { mutableStateOf(false) }
        val cancel = { link.registrations.cancel(request) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            asking = false
            if (granted) {
                link.confirmRegistration(request, activity)
            } else {
                Toast.makeText(activity, "Allow Nearby devices to connect your glasses.", Toast.LENGTH_SHORT).show()
                cancel()
            }
        }
        AlertDialog(
            onDismissRequest = cancel,
            icon = { Icon(painterResource(R.drawable.output_glasses), contentDescription = null) },
            title = { Text("Connect to Meta AI?") },
            text = {
                Text(if (activity.nearbyGranted()) "Continue in Meta AI to connect your glasses to Simply Sound."
                    else "Simply Sound needs Nearby devices access to connect your glasses. You’ll confirm the link in Meta AI.")
            },
            dismissButton = { TextButton(onClick = cancel) { Text("Cancel") } },
            confirmButton = {
                Button(enabled = !asking, onClick = {
                    if (Build.VERSION.SDK_INT >= 31 && !activity.nearbyGranted()) {
                        asking = true
                        try {
                            permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        } catch (_: IllegalStateException) {
                            cancel()
                        }
                    } else link.confirmRegistration(request, activity)
                }) { Text("Continue") }
            },
        )
    }
}
