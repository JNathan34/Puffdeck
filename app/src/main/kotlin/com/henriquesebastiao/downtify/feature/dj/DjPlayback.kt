package com.henriquesebastiao.downtify.feature.dj

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.designsystem.component.*
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.feature.player.PlayerExpansion
import com.henriquesebastiao.downtify.feature.player.miniPlayerAnchor
import com.henriquesebastiao.downtify.feature.player.playingCoverUrl

@Composable
internal fun DjPlaybackBar(
    state: PlayerState, expansion: PlayerExpansion,
    onOpen: () -> Unit, toggle: () -> Unit, next: () -> Unit,
) {
    val title = state.track?.displayTitle ?: state.stream?.title ?: state.episode?.title ?: return
    val artist = state.track?.displayArtist ?: state.stream?.artist ?: state.episode?.showName.orEmpty()
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 12.dp)
            .height(48.dp).miniPlayerAnchor(expansion).clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceContainer).clickable(onClickLabel = "Now playing", onClick = onOpen)
            .padding(start = 7.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(playingCoverUrl(state), null, Modifier.size(34.dp)
            .onGloballyPositioned { expansion.miniCover = it }, shape = RoundedCornerShape(11.dp))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (artist.isNotBlank()) Text(artist, style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(toggle, Modifier.semantics { contentDescription = if (state.isPlaying) "Pause" else "Play" }) {
            androidx.compose.animation.Crossfade(state.isPlaying, animationSpec = androidx.compose.animation.core.tween(150),
                label = "DJ playback") { playing ->
                Icon(painterResource(if (playing) DowntifyIcons.Pause else DowntifyIcons.Play),
                    null, tint = colors.primary)
            }
        }
        IconButton(next) {
            Icon(painterResource(if (state.episode == null) DowntifyIcons.Next else DowntifyIcons.SkipForward),
                if (state.episode == null) "Next" else "Skip forward", Modifier.size(20.dp))
        }
    }
}
