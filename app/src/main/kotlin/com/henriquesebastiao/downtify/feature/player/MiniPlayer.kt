package com.henriquesebastiao.downtify.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.CoverTheme
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.MiniPlayerButton
import com.henriquesebastiao.downtify.core.designsystem.component.MiniPlayerCard
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingStream
import com.henriquesebastiao.downtify.ui.common.PreviewData

/** Swipe left for next, right for previous. Vertical drags belong to the expansion gesture. */
@Composable
fun MiniPlayer(
    state: PlayerState,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onSkipBack: () -> Unit = {},
    onSkipForward: () -> Unit = {},
    attached: Boolean = false,
    coverModifier: Modifier = Modifier,
    onDevices: (() -> Unit)? = null,
) {
    val track = state.track
    val episode = state.episode
    val stream = state.stream
    if (track == null && episode == null && stream == null) return
    val context = LocalContext.current
    val coverUrl = playingCoverUrl(state)
    val forward by rememberUpdatedState(if (episode == null) onNext else onSkipForward)
    val back by rememberUpdatedState(if (episode == null) onPrevious else onSkipBack)
    val nextLabel = stringResource(if (episode == null) R.string.player_next else R.string.player_skip_forward)
    val previousLabel = stringResource(if (episode == null) R.string.player_previous else R.string.player_skip_back)
    var distance by remember { mutableFloatStateOf(0f) }
    val shift by animateFloatAsState(distance * 0.1f, label = "swipeHint")
    val swipe = Modifier
        .graphicsLayer { translationX = shift }
        .semantics {
            customActions = listOf(
                CustomAccessibilityAction(previousLabel) { back(); true },
                CustomAccessibilityAction(nextLabel) { forward(); true },
            )
        }
        .pointerInput(Unit) {
            val threshold = 48.dp.toPx()
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onDragCancel = { distance = 0f },
                onDragEnd = {
                    when {
                        distance <= -threshold -> forward()
                        distance >= threshold -> back()
                    }
                    distance = 0f
                },
            ) { _, delta ->
                distance = (distance + delta).coerceIn(-2 * threshold, 2 * threshold)
            }
        }
    CoverTheme(coverUrl) {
        MiniPlayerCard(
            title = track?.displayTitle ?: stream?.title ?: episode?.title.orEmpty(),
            subtitle = track?.displayArtist ?: stream?.artist ?: episode?.showName.orEmpty(),
            coverUrl = coverUrl,
            onOpen = onOpen,
            openLabel = stringResource(R.string.player_open),
            attached = attached,
            coverModifier = coverModifier,
            modifier = modifier.then(swipe),
        ) {
            IconButton(onClick = onDevices ?: { chooseOutput(context) }, modifier = Modifier.size(40.dp)) {
                Icon(painterResource(R.drawable.ic_player_headphones), stringResource(R.string.audio_devices))
            }
            MiniPlayerButton(
                if (state.isPlaying) DowntifyIcons.Pause else DowntifyIcons.Play,
                stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                onTogglePlay,
                main = true,
                playing = state.isPlaying,
                buffering = state.isBuffering,
            )
        }
    }
}

@PhonePreviews
@Composable
private fun MiniPlayerPreview() {
    DowntifyTheme {
        Surface {
            MiniPlayer(
                state = PlayerState(
                    track = PreviewData.tracks[1],
                    isPlaying = true,
                    positionMs = 70_000,
                    durationMs = 239_000,
                ),
                onOpen = {},
                onTogglePlay = {},
                modifier = Modifier.padding(Spacing.screen),
            )
        }
    }
}

@PhonePreviews
@Composable
private fun MiniPlayerStreamPreview() {
    DowntifyTheme {
        Surface {
            MiniPlayer(
                state = PlayerState(stream = PlayingStream("id", "A stream with a long title", "Artist", "", "{}")),
                onOpen = {},
                onTogglePlay = {},
                attached = true,
                modifier = Modifier.padding(Spacing.screen),
            )
        }
    }
}
