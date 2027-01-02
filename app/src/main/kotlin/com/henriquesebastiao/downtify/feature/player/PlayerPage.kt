package com.henriquesebastiao.downtify.feature.player

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import kotlinx.coroutines.launch

@Composable
internal fun PlayerPage(
    height: Dp,
    compact: Boolean,
    landscape: Boolean,
    expansion: PlayerExpansion?,
    details: (@Composable () -> Unit)?,
    header: @Composable (Boolean, () -> Unit) -> Unit,
    controls: @Composable ColumnScope.(Boolean) -> Unit,
) {
    val gap = if (landscape) 0.dp else if (compact) Spacing.sm else Spacing.md
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val viewport = height - 64.dp
    val controlsHeight = if (landscape) viewport.coerceAtLeast(212.dp)
        else (viewport - 56.dp).coerceAtLeast(390.dp)
    val threshold = with(LocalDensity.current) { (controlsHeight - 44.dp).roundToPx() }
    val scrolled by remember(scroll, threshold) { derivedStateOf { scroll.value > threshold } }
    val drag = remember(scroll, expansion) { expansion?.let { PlayerPullDown(it, scroll) } }
    Column(Modifier.fillMaxSize().padding(horizontal = Spacing.lg)) {
        header(details != null && scrolled) { scope.launch { scroll.animateScrollTo(0) } }
        if (details == null) {
            Column(
                Modifier.fillMaxSize().padding(top = gap),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap),
            ) { controls(false) }
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth()
                    .then(if (drag == null) Modifier else Modifier.nestedScroll(drag))
                    .verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Leave the first section's heading visible beneath the transport.
                Column(
                    Modifier.fillMaxWidth().height(controlsHeight)
                        .padding(top = gap, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) { controls(scrolled) }
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) { details() }
            }
        }
    }
}

// Only a drag starting at the top folds the player. Scrolling back from the
// biography must stop at the cover even if there's velocity left over.
private class PlayerPullDown(
    private val expansion: PlayerExpansion,
    private val scroll: ScrollState,
) : NestedScrollConnection {
    private var pulling = false
    private var scrolling = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        if (!pulling && (scroll.canScrollBackward || available.y < 0f)) scrolling = true
        if (scrolling || !expansion.expanded) return Offset.Zero
        pulling = true
        expansion.draggable.dispatchRawDelta(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        scrolling = false
        if (!pulling) return Velocity.Zero
        pulling = false
        expansion.settle(available.y)
        return Velocity(0f, available.y)
    }
}

@Composable
internal fun CompactPlayerHeader(
    title: String,
    artist: String,
    cover: String?,
    playing: Boolean,
    actions: NowPlayingActions,
    backToTop: () -> Unit,
    coverModifier: Modifier,
) {
    Row(
        Modifier.height(64.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircleButton(
            DowntifyIcons.Collapse, stringResource(R.string.player_close), actions.onCollapse,
            containerColor = playerTint(), contentColor = playerContent(),
        )
        Row(
            Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.player_back_to_cover), onClick = backToTop),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Artwork(cover, null, Modifier.size(42.dp).then(coverModifier))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        FilledIconButton(onClick = actions.onTogglePlay) {
            Icon(
                painterResource(if (playing) DowntifyIcons.Pause else DowntifyIcons.Play),
                stringResource(if (playing) R.string.player_pause else R.string.player_play),
            )
        }
    }
}
