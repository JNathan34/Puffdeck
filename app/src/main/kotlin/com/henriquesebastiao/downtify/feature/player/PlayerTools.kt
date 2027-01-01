package com.henriquesebastiao.downtify.feature.player

import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.model.formatDuration

internal fun chooseOutput(context: Context) {
    if (Build.VERSION.SDK_INT >= 34) {
        val opened = runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }
        if (opened.getOrDefault(false)) return
    }
    for (action in listOf(Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SOUND_SETTINGS)) {
        if (runCatching { context.startActivity(Intent(action)) }.isSuccess) return
    }
}

@Composable
internal fun PlayerMenu(
    title: String, artist: String, song: Boolean, lyrics: Boolean, jam: Boolean,
    seconds: Int, actions: NowPlayingActions, dismiss: () -> Unit, timer: () -> Unit,
) {
    val context = LocalContext.current
    PuffSheet(dismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Column(Modifier.padding(start = 12.dp, bottom = 16.dp, end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column {
                    @Composable
                    fun option(icon: Int, label: Int, run: () -> Unit) {
                        Row(
                            Modifier.fillMaxWidth().clickable { dismiss(); run() }.heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (label == R.string.sleep_timer && seconds > 0) Text(formatDuration(seconds.toDouble()))
                        }
                    }
                    option(R.drawable.ic_player_share, R.string.player_share) {
                        val share = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, listOf(title, artist).filter(String::isNotBlank).joinToString(" - "))
                        context.startActivity(Intent.createChooser(share, null))
                    }
                    if (lyrics) option(DowntifyIcons.Lyrics, R.string.player_lyrics, actions.onOpenLyrics)
                    if (song) option(DowntifyIcons.Queue, R.string.player_queue, actions.onOpenQueue)
                    if (jam) option(DowntifyIcons.Graphic, if (actions.inJam) R.string.open_jam else R.string.start_jam, actions.onJam)
                    option(R.drawable.ic_player_sleep, R.string.sleep_timer, timer)
                    option(R.drawable.ic_player_headphones, R.string.audio_devices) { chooseOutput(context) }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
