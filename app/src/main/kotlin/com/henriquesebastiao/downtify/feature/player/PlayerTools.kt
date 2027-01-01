package com.henriquesebastiao.downtify.feature.player

import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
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
internal fun PlayerTools(seconds: Int, openTimer: () -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { chooseOutput(context) }) {
            Icon(painterResource(R.drawable.ic_player_headphones), stringResource(R.string.audio_devices))
        }
        val label = stringResource(R.string.sleep_timer)
        if (seconds > 0) {
            FilledTonalButton(onClick = openTimer) {
                Icon(painterResource(R.drawable.ic_player_sleep), label)
                Text(
                    formatDuration(seconds.toDouble()),
                    modifier = Modifier.padding(start = Spacing.sm),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        } else {
            IconButton(onClick = openTimer) {
                Icon(painterResource(R.drawable.ic_player_sleep), label)
            }
        }
    }
}
