package com.henriquesebastiao.downtify.updates

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.BuildConfig
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.feature.about.VersionEntry
import com.henriquesebastiao.downtify.feature.about.VersionLogSheet
import com.henriquesebastiao.downtify.feature.about.versionLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// This is an installation receipt, independent of music accounts and update preferences.
private const val seenBuild = "seen_build"

internal fun needsNotes(previous: Int, installed: Int, firstInstall: Long, lastUpdate: Long): Boolean =
    if (previous > 0) previous < installed else firstInstall > 0 && lastUpdate > firstInstall

internal fun acknowledge(context: Context) {
    Updates.preferences(context).edit().putInt(seenBuild, BuildConfig.VERSION_CODE).apply()
}

@Suppress("DEPRECATION")
internal fun pendingNotes(context: Context): Boolean {
    val previous = Updates.preferences(context).getInt(seenBuild, 0)
    if (previous == BuildConfig.VERSION_CODE) return false
    // Builds prior to this feature have no saved marker, including users who update by hand.
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val show = needsNotes(previous, BuildConfig.VERSION_CODE, info.firstInstallTime, info.lastUpdateTime)
    if (!show) acknowledge(context)
    return show
}

@Composable
internal fun UpdatePrompt() {
    val context = LocalContext.current.applicationContext
    val offer by Updates.offer.collectAsStateWithLifecycle()
    val dismissed by Updates.dismissed.collectAsStateWithLifecycle()
    var notes by remember { mutableStateOf<Boolean?>(null) }
    var log by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(context) {
        notes = withContext(Dispatchers.IO) { pendingNotes(context) }
    }
    val current = versionLog.firstOrNull { it.version == BuildConfig.VERSION_NAME }
    when {
        log -> VersionLogSheet { log = false }
        notes == null -> return
        notes == true && current != null -> {
            fun close(showLog: Boolean) {
                acknowledge(context)
                notes = false
                log = showLog
            }
            UpdateDialog({ close(false) }) { WhatsNew(current, ::close) }
        }
        else -> offer?.takeUnless { it.release.code == dismissed }?.let { next ->
            val later = { Updates.dismissed.value = next.release.code }
            UpdateDialog(later) {
                UpdateAvailable(
                    next,
                    download = {
                        ProcessLifecycleOwner.get().lifecycleScope.launch {
                            Updates.download(context, next.release)
                        }
                    },
                    later = later,
                )
            }
        }
    }
}

@Composable
internal fun WhatsNew(entry: VersionEntry, dismiss: (Boolean) -> Unit) {
    ReleasePanel("What’s new", "Simply Sound " + entry.version, true, actions = {
        Button({ dismiss(false) }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Got it") }
        TextButton({ dismiss(true) }, Modifier.fillMaxWidth()) { Text("View version log") }
    }) {
        entry.added?.let { Note("New", it) }
        entry.improved?.let { Note("Improved", it) }
        entry.fixed?.let { Note("Fixed", it) }
    }
}

@Composable
private fun Note(label: String, text: String) {
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = type.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Text(text, style = type.bodyMedium)
    }
}

@Composable
internal fun UpdateAvailable(offer: UpdateOffer, download: () -> Unit, later: () -> Unit) {
    val release = offer.release
    val progress = offer.progress
    val size = Formatter.formatShortFileSize(LocalContext.current, release.size)
    val title = when {
        offer.ready -> "Ready to install"
        progress != null -> if (progress < 1f) "Downloading update" else "Verifying update"
        else -> "Update available"
    }
    ReleasePanel(title, "Simply Sound " + release.version, false, actions = {
        val full = Modifier.fillMaxWidth().heightIn(min = 50.dp)
        if (offer.ready) InstallButton(release, full)
        else if (progress == null) {
            Button(download, full) {
                Icon(painterResource(DowntifyIcons.Downloads), null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text((if (offer.failed) "Try again" else "Download") + " · " + size)
            }
        }
        TextButton(later, Modifier.fillMaxWidth()) { Text(if (progress == null) "Later" else "Hide") }
    }) {
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        val detail = when {
            offer.failed -> "We couldn’t download and verify the update. Check your connection and try again."
            offer.ready -> "The update is verified. Installing it will restart Simply Sound. Android may ask for permission."
            progress != null -> "You can hide this and keep listening. Finish installing from Settings → Updates."
            else -> "Keep listening while the update downloads. You choose when to install it."
        }
        Text(detail, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(), color = if (offer.failed) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UpdateDialog(dismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false), content = content)
}

@Composable
private fun ReleasePanel(
    title: String,
    version: String,
    installed: Boolean,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp).widthIn(max = 396.dp).fillMaxWidth(),
        shape = RoundedCornerShape(32.dp), color = colors.surfaceContainerHigh,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                    colors.primaryContainer, colors.surfaceContainerHigh,
                ))).padding(start = 20.dp, end = 20.dp, top = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val bars = listOf(1, 3, 5, 2, 4, 8, 6, 3, 5, 2, 4, 1)
                        val step = (size.width - 96.dp.toPx()).coerceAtLeast(0f) / (2 * bars.size)
                        for (index in bars.indices) {
                            val x = (index + .5f) * step
                            val h = bars[index] * size.height / 21
                            for (position in listOf(x, size.width - x)) {
                                drawLine(colors.primary.copy(alpha = .48f), Offset(position, center.y - h),
                                    Offset(position, center.y + h), step * .45f, StrokeCap.Round)
                            }
                        }
                    }
                    Image(com.henriquesebastiao.downtify.feature.settings.markPainter(), null, Modifier.size(56.dp))
                    if (installed) {
                        Icon(painterResource(DowntifyIcons.CheckCircle), null, tint = colors.primary,
                            modifier = Modifier.offset(25.dp, 22.dp).size(26.dp)
                                .background(colors.surfaceContainerHigh, CircleShape).padding(2.dp))
                    }
                }
                Text(title, Modifier.padding(top = 18.dp).semantics { heading() }, textAlign = TextAlign.Center,
                    style = type.headlineSmall, fontWeight = FontWeight.Bold)
                Text(version, Modifier.padding(top = 3.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            Column(Modifier.fillMaxWidth().padding(22.dp, 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content)
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp), content = actions)
        }
    }
}
