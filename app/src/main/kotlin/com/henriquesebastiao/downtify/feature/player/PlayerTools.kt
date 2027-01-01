package com.henriquesebastiao.downtify.feature.player

import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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

@Composable
internal fun TimerDialog(active: Boolean, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    var custom by rememberSaveable { mutableStateOf("") }
    val minutes = custom.toIntOrNull()?.takeIf { it in 1..1440 }
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().semantics { dialog() }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss),
        )
        Surface(
            modifier = Modifier.padding(horizontal = Spacing.lg).widthIn(max = 360.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(stringResource(R.string.sleep_timer), style = MaterialTheme.typography.titleLarge)
                for (row in listOf(listOf(5, 10, 15), listOf(30, 45, 60))) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        for (value in row) {
                            FilledTonalButton(
                                onClick = { onSelect(value) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(Spacing.xs),
                            ) {
                                Text(stringResource(R.string.minutes_short, value))
                            }
                        }
                    }
                }
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = custom,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) custom = it },
                    label = { Text(stringResource(R.string.timer_minutes)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = custom.isNotEmpty() && minutes == null,
                )
                if (active) {
                    TextButton(onClick = { onSelect(0) }) { Text(stringResource(R.string.timer_stop)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                    TextButton(enabled = minutes != null, onClick = { minutes?.let(onSelect) }) {
                        Text(stringResource(R.string.timer_start))
                    }
                }
            }
        }
    }
}
