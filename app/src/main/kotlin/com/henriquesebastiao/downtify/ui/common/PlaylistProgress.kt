package com.henriquesebastiao.downtify.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.model.Playlist
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Automatic refreshes must not cover the playlist while someone is browsing it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryRefresh(
    syncing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(syncing) { if (!syncing) pulled = false }
    PullToRefreshBox(
        isRefreshing = pulled && syncing,
        onRefresh = { pulled = true; onRefresh() },
        modifier = modifier,
        content = content,
    )
}

@Composable
internal fun playlistCount(playlist: Playlist, compact: Boolean = false): String {
    val progress = playlist.importProgress?.takeIf { it.downloaded < it.total }
        ?: return songsCount(playlist.trackIds.size)
    return stringResource(
        if (compact) R.string.playlist_progress_short else R.string.playlist_progress,
        progress.downloaded, progress.total,
    )
}

/** The socket supplies ordinary updates. Also catch a missed update while watching an active import. */
@Composable
internal fun WatchPlaylistImports(active: Boolean, syncing: Boolean, update: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val downloading by rememberUpdatedState(active)
    val busy by rememberUpdatedState(syncing)
    val request by rememberUpdatedState(update)
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!busy) request()
            androidx.compose.runtime.snapshotFlow { downloading }.collectLatest { running ->
                if (running) while (true) {
                    delay(15_000L)
                    if (!busy) request()
                }
            }
        }
    }
}
