package com.henriquesebastiao.downtify.updates

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private fun openInstaller(context: Context, release: Release) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", Updates.file(context, release.code))
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }.onFailure { Toast.makeText(context, "Couldn’t open the Android installer", Toast.LENGTH_LONG).show() }
}

@Composable
private fun InstallButton(release: Release) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) openInstaller(context, release)
    }
    FilledTonalButton(onClick = {
        if (context.packageManager.canRequestPackageInstalls()) {
            openInstaller(context, release)
        } else {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
            runCatching { permission.launch(intent) }.onFailure { openInstaller(context, release) }
        }
    }) { Text("Install " + release.version) }
}

@Composable
internal fun UpdatePrompt() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Updates.restore(context.applicationContext) }
    val release by Updates.ready.collectAsStateWithLifecycle()
    var dismissed by remember { mutableIntStateOf(0) }
    val next = release ?: return
    if (dismissed == next.code) return
    AlertDialog(
        onDismissRequest = { dismissed = next.code },
        title = { Text("Simply Sound " + next.version + " is ready") },
        text = { Text("Android may ask you to allow Simply Sound to install updates. Installing restarts the app.") },
        confirmButton = { InstallButton(next) },
        dismissButton = { TextButton(onClick = { dismissed = next.code }) { Text("Later") } },
    )
}

@Composable
internal fun UpdateSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by Updates.automatic.collectAsStateWithLifecycle()
    val busy by Updates.busy.collectAsStateWithLifecycle()
    val message by Updates.status.collectAsStateWithLifecycle()
    val release by Updates.ready.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Automatic updates", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = enabled, onCheckedChange = {
                Updates.preferences(context).edit().putBoolean("auto", it).apply()
                UpdateWorker.schedule(context)
            })
        }
        Text("Check GitHub every 12 hours on unmetered networks and install when Android allows it.",
            style = MaterialTheme.typography.bodyMedium)
        if (message.isNotEmpty()) Text(message, Modifier.padding(top = 8.dp))
        TextButton(enabled = !busy, onClick = {
            scope.launch { Updates.check(context.applicationContext, manual = true) }
        }) { Text("Check for updates") }
        release?.let { InstallButton(it) }
    }
}
