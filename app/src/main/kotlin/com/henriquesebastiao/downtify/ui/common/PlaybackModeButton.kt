package com.henriquesebastiao.downtify.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.player.PlaybackMode

/** The mark below the icon keeps the active state visible without relying on colour. */
@Composable
internal fun PlaybackModeButton(mode: PlaybackMode, onCycle: () -> Unit, enabled: Boolean = true) {
    val active = mode != PlaybackMode.Normal
    val scheme = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (active) scheme.primary else Color.Transparent,
        label = "Playback mode",
    )
    val icon = when (mode) {
        PlaybackMode.Loop -> DowntifyIcons.RepeatOne
        PlaybackMode.RepeatAll -> DowntifyIcons.Repeat
        else -> DowntifyIcons.Shuffle
    }
    val label = when (mode) {
        PlaybackMode.Normal -> R.string.player_shuffle_off
        PlaybackMode.Shuffle -> R.string.player_shuffle_on
        PlaybackMode.Loop -> R.string.player_repeat_one
        PlaybackMode.RepeatAll -> R.string.player_repeat_all
    }
    IconButton(
        onClick = onCycle,
        enabled = enabled,
        modifier = Modifier.semantics { selected = active },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = background,
            contentColor = if (active) scheme.onPrimary else scheme.onPrimaryContainer,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), stringResource(label), Modifier.size(22.dp))
            if (active) {
                Surface(Modifier.offset(y = 14.dp).size(4.dp), shape = CircleShape, color = scheme.onPrimary) {}
            }
        }
    }
}
