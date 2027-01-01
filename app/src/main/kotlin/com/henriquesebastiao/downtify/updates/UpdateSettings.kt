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
import androidx.compose.material3.Surface
import com.henriquesebastiao.downtify.BuildConfig
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
internal fun InstallButton(release: Release, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) openInstaller(context, release)
    }
    Button(modifier = modifier, onClick = {
        if (context.packageManager.canRequestPackageInstalls()) {
            openInstaller(context, release)
        } else {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
            runCatching { permission.launch(intent) }.onFailure { openInstaller(context, release) }
        }
    }) { Text("Install " + release.version) }
}

@Composable
internal fun UpdateSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by Updates.automatic.collectAsStateWithLifecycle()
    val busy by Updates.busy.collectAsStateWithLifecycle()
    val message by Updates.status.collectAsStateWithLifecycle()
    val offer by Updates.offer.collectAsStateWithLifecycle()
    Surface(Modifier.padding(horizontal = 16.dp), shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("Simply Sound " + BuildConfig.VERSION_NAME, style = MaterialTheme.typography.titleLarge)
            Text("Installed version", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (message.isNotEmpty()) Text(message, Modifier.padding(top = 8.dp))
            Button(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), enabled = !busy, onClick = {
                scope.launch { Updates.check(context.applicationContext, Check.Manual) }
            }) { Text("Check for updates") }
            offer?.let {
                if (it.ready) InstallButton(it.release, Modifier.fillMaxWidth())
                else TextButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                    scope.launch { Updates.download(context.applicationContext, it.release) }
                }) { Text("Download " + it.release.version) }
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Automatic updates", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = enabled, onCheckedChange = {
                Updates.preferences(context).edit().putBoolean("auto", it).apply()
                UpdateWorker.schedule(context)
                if (it) scope.launch { Updates.check(context.applicationContext, Check.Foreground) }
                else Updates.dismissed.value = Updates.offer.value?.release?.code ?: 0
            })
        }
        Text("Check when Simply Sound opens and every 12 hours on unmetered networks. Install automatically when Android allows.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
