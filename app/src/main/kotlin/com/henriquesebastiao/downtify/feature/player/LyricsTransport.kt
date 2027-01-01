package com.henriquesebastiao.downtify.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyType
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.core.player.PlayerState

/** Always measured outside the lyrics viewport, including in immersive mode. */
@Composable
internal fun LyricsTransport(
    state: PlayerState,
    controls: NowPlayingActions,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = if (compact) 4.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.durationMs > 0) {
            key(state.track?.id, state.stream?.title, state.episode?.title) {
                LyricsTimeline(state.positionMs, state.durationMs, controls.onSeek)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 28.dp),
        ) {
            IconButton(onClick = controls.onPrevious, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(DowntifyIcons.Previous), stringResource(R.string.player_previous),
                    Modifier.size(32.dp), tint = Color.White)
            }
            FilledIconButton(
                onClick = controls.onTogglePlay,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White, contentColor = Color(0xFF10151C),
                ),
                modifier = Modifier.size(if (compact) 52.dp else 64.dp),
            ) {
                Icon(
                    painterResource(if (state.isPlaying) DowntifyIcons.Pause else DowntifyIcons.Play),
                    stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                    Modifier.size(32.dp),
                )
            }
            IconButton(onClick = controls.onNext, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(DowntifyIcons.Next), stringResource(R.string.player_next),
                    Modifier.size(32.dp), tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsTimeline(position: Long, duration: Long, seek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val progress = drag ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    val slider = rememberSliderState()
    LaunchedEffect(progress) { slider.value = progress }
    val elapsed = formatDuration((drag?.let { (it * duration).toLong() } ?: position) / 1000.0)
    val total = formatDuration(duration / 1000.0)
    val label = stringResource(R.string.player_seek)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(elapsed, style = DowntifyType.dataSmall, color = Color.White, maxLines = 1)
        Slider(
            state = slider,
            onValueChange = {
                slider.value = it
                drag = it
            },
            onValueChangeFinished = {
                drag?.let { seek((it * duration).toLong().coerceIn(0, duration)) }
                drag = null
            },
            modifier = Modifier.weight(1f).height(48.dp).semantics {
                contentDescription = label
                stateDescription = "$elapsed / $total"
            },
            thumb = {
                Box(Modifier.size(if (drag == null) 12.dp else 16.dp).background(Color.White, CircleShape))
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val start = Offset(0f, center.y)
                    val end = Offset(size.width, center.y)
                    drawLine(Color.White.copy(alpha = 0.25f), start, end, size.height, StrokeCap.Round)
                    drawLine(Color.White, start, end.copy(x = size.width * progress), size.height, StrokeCap.Round)
                }
            },
        )
        Text(total, style = DowntifyType.dataSmall, color = Color.White.copy(alpha = 0.78f), maxLines = 1)
    }
}
