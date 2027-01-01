package com.henriquesebastiao.downtify.feature.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.core.player.PlayerState

@Composable
internal fun FullLyrics(
    state: PlayerState,
    controls: NowPlayingActions,
    modifier: Modifier,
    onExit: () -> Unit,
    content: @Composable () -> Unit,
) {
    BackHandler(onBack = onExit)
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view) {
        val bars = WindowInsetsCompat.Type.systemBars()
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(bars)
        onDispose {
            if (controller != null && previous != null) {
                controller.systemBarsBehavior = previous
                controller.show(bars)
            }
        }
    }

    DisposableEffect(view, state.isPlaying) {
        val keptOn = view.keepScreenOn
        if (state.isPlaying) view.keepScreenOn = true
        onDispose { view.keepScreenOn = keptOn }
    }
    val cover = playingCoverUrl(state, ServerUrls.COVER_LARGE)
    val scheme = MaterialTheme.colorScheme
    val top = lerp(scheme.primary, Color(0xFF143F43), 0.58f)
    val bottom = lerp(scheme.tertiary, Color(0xFF131526), 0.78f)
    val backdrop = Brush.linearGradient(listOf(top, lerp(top, bottom, 0.52f), bottom))
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(modifier.fillMaxSize().background(backdrop)) {
            val wide = maxWidth >= 570.dp && maxWidth > maxHeight * 1.15f && !cover.isNullOrBlank()
            if (!cover.isNullOrBlank()) {
                AsyncImage(
                    cover, null, Modifier.fillMaxSize().blur(48.dp),
                    alpha = 0.26f, contentScale = ContentScale.Crop,
                )
                if (wide) {
                    AsyncImage(
                        cover, null, Modifier.fillMaxWidth(0.49f).fillMaxHeight().edgeFade(horizontal = true),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.55f)),
            )))
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val rail = Modifier.fillMaxWidth(if (wide) 0.4f else 1f)
                Row(
                    rail.align(if (wide) Alignment.BottomStart else Alignment.TopStart)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircleButton(
                        R.drawable.ic_lyrics_collapse, stringResource(R.string.lyrics_collapse), onExit,
                        containerColor = Color.White.copy(alpha = 0.14f), contentColor = Color.White,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.track?.displayTitle ?: state.stream?.title ?: state.episode?.title.orEmpty(),
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            state.track?.displayArtist ?: state.stream?.artist ?: state.episode?.showName.orEmpty(),
                            color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CircleButton(
                        if (state.isPlaying) DowntifyIcons.Pause else DowntifyIcons.Play,
                        stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                        controls.onTogglePlay, containerColor = Color.White, contentColor = bottom,
                    )
                }
                Box(
                    Modifier.align(Alignment.CenterEnd).fillMaxWidth(if (wide) 0.6f else 1f)
                        .fillMaxHeight().padding(top = if (wide) 0.dp else 82.dp)
                        .edgeFade(),
                ) { content() }
            }
        }
    }
}

private fun Modifier.edgeFade(horizontal: Boolean = false) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val mask = if (horizontal) {
            Brush.horizontalGradient(0.64f to Color.Black, 1f to Color.Transparent)
        } else {
            Brush.verticalGradient(
                0f to Color.Transparent, 0.11f to Color.Black, 0.84f to Color.Black, 1f to Color.Transparent,
            )
        }
        drawRect(mask, blendMode = BlendMode.DstIn)
    }
