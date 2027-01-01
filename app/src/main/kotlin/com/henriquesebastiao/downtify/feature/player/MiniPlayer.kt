package com.henriquesebastiao.downtify.feature.player

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
    coverModifier: Modifier = Modifier,
    onDevices: (() -> Unit)? = null,
) {
    val track = state.track
    val episode = state.episode
    val stream = state.stream
    if (track == null && episode == null && stream == null) return
    val coverUrl = playingCoverUrl(state)
    val forward by rememberUpdatedState(if (episode == null) onNext else onSkipForward)
    val back by rememberUpdatedState(if (episode == null) onPrevious else onSkipBack)
    val nextLabel = stringResource(if (episode == null) R.string.player_next else R.string.player_skip_forward)
    val previousLabel = stringResource(if (episode == null) R.string.player_previous else R.string.player_skip_back)
    val scope = rememberCoroutineScope()
    var shift by remember { mutableFloatStateOf(0f) }
    var motion by remember { mutableStateOf<Job?>(null) }
    val swipe = Modifier
        .semantics {
            customActions = listOf(
                CustomAccessibilityAction(previousLabel) { back(); true },
                CustomAccessibilityAction(nextLabel) { forward(); true },
            )
        }
        .pointerInput(episode != null) {
            val threshold = 48.dp.toPx()
            var distance = 0f
            fun settle(commit: Boolean) {
                val direction = distance.sign
                motion = scope.launch {
                    if (commit) {
                        if (episode == null) {
                            animate(shift, direction, animationSpec = tween(80)) { value, _ -> shift = value }
                        }
                        if (direction < 0) forward() else back()
                        if (episode == null) shift = -direction
                    }
                    val bounce = spring<Float>(dampingRatio = 0.86f, stiffness = 420f)
                    animate(shift, 0f, animationSpec = bounce) { value, _ -> shift = value }
                }
            }
            detectHorizontalDragGestures(
                onDragStart = {
                    motion?.cancel()
                    distance = 0f
                },
                onDragCancel = { settle(false) },
                onDragEnd = { settle(abs(distance) >= threshold) },
            ) { _, delta ->
                distance += delta
                val fraction = distance / (size.width * 0.66f).coerceAtLeast(1f)
                shift = if (episode == null) fraction.coerceIn(-1f, 1f) else fraction.coerceIn(-0.22f, 0.22f)
            }
        }
    CoverTheme(coverUrl) {
        MiniPlayerCard(
            title = track?.displayTitle ?: stream?.title ?: episode?.title.orEmpty(),
            subtitle = track?.displayArtist ?: stream?.artist ?: episode?.showName.orEmpty(),
            coverUrl = coverUrl,
            progress = if (state.durationMs > 0) state.progress else null,
            onOpen = onOpen,
            openLabel = stringResource(R.string.player_open),
            coverModifier = coverModifier,
            modifier = modifier.then(swipe),
            contentModifier = Modifier.graphicsLayer {
                translationX = shift * size.width
                alpha = 1f - abs(shift).coerceAtMost(1f)
            },
        ) {
            OutputButton(Modifier.size(40.dp), onDevices)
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
                modifier = Modifier.padding(Spacing.screen),
            )
        }
    }
}
