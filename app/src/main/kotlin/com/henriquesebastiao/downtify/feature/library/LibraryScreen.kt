package com.henriquesebastiao.downtify.feature.library

import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.navigation.drawerSwipe
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import com.henriquesebastiao.downtify.ui.common.LibraryRefresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.settings.LibraryLayout
import com.henriquesebastiao.downtify.ui.navigation.ProfileButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.EmptyState
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.component.ScrollbarTouchWidth
import com.henriquesebastiao.downtify.core.designsystem.component.VerticalScrollbar
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.feature.trash.LocalMoveToTrash
import com.henriquesebastiao.downtify.ui.common.ArtistCard
import com.henriquesebastiao.downtify.ui.common.CoverCard
import com.henriquesebastiao.downtify.ui.common.CoverItem
import com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.TrackActions
import com.henriquesebastiao.downtify.ui.common.TrackItem
import com.henriquesebastiao.downtify.ui.common.albumSubtitle
import com.henriquesebastiao.downtify.ui.common.artistSubtitle
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import com.henriquesebastiao.downtify.ui.common.WatchPlaylistImports
import com.henriquesebastiao.downtify.ui.common.playlistCount
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Where the library can navigate to. */
data class LibraryNavigation(
    val onOpenMenu: () -> Unit = {},
    val onDownloads: () -> Unit = {},
    val onSearch: () -> Unit = {},
    val onAlbum: (String) -> Unit = {},
    val onArtist: (String) -> Unit = {},
    val onPlaylist: (String) -> Unit = {},
    val onSimilar: (artist: String, title: String) -> Unit = { _, _ -> },
)

@Composable
fun LibraryRoute(
    navigation: LibraryNavigation,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (state.tab == LibraryTab.Playlists) {
        WatchPlaylistImports(state.playlists.any { it.playlist.importProgress?.active == true },
            state.refreshing, viewModel::checkImports)
    }
    var localSheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (localSheet) LocalMusicSheet(viewModel, state.songs.filter { it.id.startsWith("device-") },
        onCreate = { localSheet = false; viewModel.playlistEditor.start() },
        onDismiss = { localSheet = false })
    LibraryScreen(
        state = state,
        navigation = navigation,
        onSelectTab = viewModel::selectTab,
        onRefresh = viewModel::refresh,
        onPlaySong = viewModel::playSong,
        onCreatePlaylist = { localSheet = true },
        trackActions = TrackActions(
            onAddToPlaylist = viewModel.playlistEditor::pick,
            onToggleLike = viewModel::toggleLike,
            onAddToQueue = viewModel::addToQueue,
            onGoToAlbum = { navigation.onAlbum(it.albumId) },
            onGoToArtist = { navigation.onArtist(it.artistId) },
            onFindSimilar = { artist, title -> navigation.onSimilar(artist, title) },
            onMoveToTrash = LocalMoveToTrash.current,
        ),
        modifier = modifier,
    )
    PlaylistSheet(viewModel.playlistEditor, state.songs)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    navigation: LibraryNavigation,
    onSelectTab: (LibraryTab) -> Unit,
    onRefresh: () -> Unit,
    onPlaySong: (LibraryTab, Int) -> Unit,
    modifier: Modifier = Modifier,
    trackActions: TrackActions = TrackActions(),
    onCreatePlaylist: () -> Unit = {},
) {
    val scrollStates = rememberSaveableStateHolder()
    val order = state.order
    val pager = androidx.compose.runtime.key(order, state.tabReady) {
        rememberPagerState(initialPage = order.indexOf(state.tab)) { order.size }
    }
    val visible = order[pager.currentPage]
    SoundScaffold(
        modifier = modifier.drawerSwipe(edgeOnly = visible != order.first()),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                Header(navigation, onCreatePlaylist)
                if (state.tabReady) LibraryTabs(if (state.loading) state.tab else visible, order, onSelectTab)
            }
        },
    ) { padding ->
        LibraryRefresh(
            syncing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding).padding(top = Spacing.xs),
        ) {
            if (!state.tabReady || state.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            } else {
                val selected by rememberUpdatedState(state.tab)
                val select by rememberUpdatedState(onSelectTab)
                // A swipe already moved the pager. Its saved-state echo must never take
                // control back from a new drag, even when the second swipe started early.
                var reported by androidx.compose.runtime.remember(pager) {
                    androidx.compose.runtime.mutableStateOf<LibraryTab?>(null)
                }
                var pagingByTouch by androidx.compose.runtime.remember(pager) {
                    androidx.compose.runtime.mutableStateOf(false)
                }
                LaunchedEffect(pager, state.tab) {
                    val echo = reported == state.tab
                    reported = null
                    if (!echo) pagingByTouch = false
                    if (!echo && (pager.currentPage != order.indexOf(state.tab) ||
                            pager.currentPageOffsetFraction != 0f || pager.isScrollInProgress)
                    ) {
                        pager.animateScrollToPage(order.indexOf(state.tab), animationSpec = tween(210))
                    }
                }
                LaunchedEffect(pager) {
                    // Cancelling a tab animation can transiently settle on an intermediate
                    // page. Only a physical drag may send a new selection back to the model.
                    launch {
                        pager.interactionSource.interactions.collect {
                            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) pagingByTouch = true
                        }
                    }
                    snapshotFlow { pager.settledPage }.drop(1).collect { index ->
                        if (!pagingByTouch) return@collect
                        val tab = order[index]
                        if (tab != selected) {
                            reported = tab
                            select(tab)
                        }
                    }
                }
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = tween(145)),
                    key = { order[it].name },
                ) { index ->
                    val tab = order[index]
                    // Inside the pager so a start-edge swipe reaches the drawer before paging.
                    Box(Modifier.fillMaxSize().drawerSwipe(edgeOnly = tab != order.first())) {
                        scrollStates.SaveableStateProvider(tab.name) {
                            when (tab) {
                                LibraryTab.Albums -> Albums(state, navigation)
                                LibraryTab.Artists -> Artists(state, navigation)
                                LibraryTab.Playlists -> Playlists(state, navigation)
                                LibraryTab.Songs, LibraryTab.Liked ->
                                    Songs(state, tab, { onPlaySong(tab, it) }, trackActions)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTabs(selected: LibraryTab, order: List<LibraryTab>, onSelect: (LibraryTab) -> Unit) {
    val narrow = LocalConfiguration.current.screenWidthDp < 350
    val gap = if (narrow) Spacing.xs else Spacing.sm
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screen).padding(top = Spacing.xs).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Pin the heart at the end only when it actually belongs there.
        val pinned = order.last() == LibraryTab.Liked
        val row = if (pinned) order.dropLast(1) else order
        val index = row.indexOf(selected)
        val tabs = rememberLazyListState(
            initialFirstVisibleItemIndex = index.coerceAtLeast(0),
        )
        LaunchedEffect(selected, order) {
            if (index < 0) return@LaunchedEffect
            val layout = tabs.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (item == null || item.offset < layout.viewportStartOffset ||
                item.offset + item.size > layout.viewportEndOffset
            ) tabs.animateScrollToItem(index)
        }
        LazyRow(
            Modifier.weight(1f, fill = false).drawerSwipe(row = tabs),
            state = tabs,
            userScrollEnabled = tabs.canScrollBackward || tabs.canScrollForward,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            items(row, key = { it.name }) { tab ->
                LibraryPill(tab, selected == tab, narrow, onSelect)
            }
        }
        if (pinned) LibraryPill(LibraryTab.Liked, selected == LibraryTab.Liked, narrow, onSelect)
    }
}

@Composable
private fun LibraryPill(tab: LibraryTab, selected: Boolean, narrow: Boolean, onSelect: (LibraryTab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val heart = tab == LibraryTab.Liked
    val background by animateColorAsState(
        if (selected) scheme.primary else scheme.surfaceContainerHigh, tween(150), label = "Tab background",
    )
    val foreground by animateColorAsState(
        when {
            selected -> scheme.onPrimary
            heart -> scheme.onSurfaceVariant
            else -> scheme.onSurface
        },
        tween(150), label = "Tab content",
    )
    Surface(shape = CircleShape, color = background, contentColor = foreground) {
        Box(
            Modifier.selectable(selected = selected, role = Role.Tab) { onSelect(tab) }
                .then(if (heart) Modifier.size(40.dp) else Modifier.heightIn(min = 40.dp).padding(horizontal = if (narrow) 6.dp else Spacing.sm)),
            contentAlignment = Alignment.Center,
        ) {
            if (heart) {
                Icon(
                    painterResource(DowntifyIcons.FavoriteFilled),
                    stringResource(tab.label),
                    // The heart path spans y=106..813 in its 960-unit viewport.
                    Modifier.size(20.dp).graphicsLayer { translationY = size.height * 20.5f / 960f },
                )
            } else {
                Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium, fontSize = if (narrow) 12.sp else MaterialTheme.typography.labelMedium.fontSize, letterSpacing = 0.sp)
            }
        }
    }
}

@Composable
private fun Header(navigation: LibraryNavigation, onCreatePlaylist: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Spacing.screen).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileButton(navigation.onOpenMenu, Modifier.size(40.dp))
        Text(
            stringResource(R.string.nav_library),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(16.sp, 24.sp, 1.sp),
            modifier = Modifier.weight(1f).padding(start = Spacing.lg).semantics { heading() },
        )
        IconButton(onClick = navigation.onDownloads) {
            Icon(painterResource(DowntifyIcons.Downloads), stringResource(R.string.nav_downloads))
        }
        IconButton(onClick = navigation.onSearch) {
            Icon(painterResource(DowntifyIcons.Search), stringResource(R.string.library_search))
        }
        IconButton(onClick = onCreatePlaylist) {
            Icon(painterResource(DowntifyIcons.Add), "Add to library", Modifier.size(28.dp))
        }
    }
}

/** Keep two columns on narrow phones and fit more as space permits. */
internal class AtLeastTwoColumns(private val minSize: Dp) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = ((availableSize + spacing) / (minSize.roundToPx() + spacing)).coerceAtLeast(MIN_COLUMNS)
        val room = availableSize - spacing * (count - 1)
        // Spread the remainder pixels, so the cells add up to the available width exactly.
        return List(count) { room / count + if (it < room % count) 1 else 0 }
    }

    private companion object {
        const val MIN_COLUMNS = 2
    }
}

private val CoverGridMinSize = 96.dp
private val gridCells = AtLeastTwoColumns(CoverGridMinSize)

// The end leaves room for the scrollbar; the bottom clears the mini player and the bar.
private val gridPadding: PaddingValues
    @Composable get() =
        PaddingValues(start = Spacing.screen, end = ScrollbarTouchWidth, top = Spacing.sm, bottom = Spacing.xl)
            .plusBottomBars()
private val listPadding: PaddingValues
    @Composable get() = gridPadding
private val listGap = Arrangement.spacedBy(Spacing.xs)

/** The scrollbar along the panel's end, from the first row to just above the mini player and the bar. */
@Composable
private fun BoxScope.Scrollbar(state: LazyListState) {
    VerticalScrollbar(state, scrollbarPlacement())
}

@Composable
private fun BoxScope.Scrollbar(state: LazyGridState) {
    VerticalScrollbar(state, scrollbarPlacement())
}

@Composable
private fun BoxScope.scrollbarPlacement(): Modifier = Modifier
    .align(Alignment.TopEnd)
    .padding(top = Spacing.sm, bottom = Spacing.xl + LocalBottomBarsInset.current)

@Composable
private fun Albums(state: LibraryUiState, navigation: LibraryNavigation) {
    val covers = LocalCoverUrls.current
    if (state.albums.isEmpty()) return Empty(R.string.library_empty_albums)
    Box(Modifier.fillMaxSize()) {
        if (state.layout == LibraryLayout.Grid) {
            val grid = rememberLazyGridState()
            LazyVerticalGrid(
                columns = gridCells,
                state = grid,
                contentPadding = gridPadding,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.albums, key = { it.id }) { album ->
                    CoverCard(album.title, albumSubtitle(album), covers.track(album.coverTrackId), {
                        navigation.onAlbum(album.id)
                    }, coverKey = "album:${album.id}")
                }
            }
            Scrollbar(grid)
        } else {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listPadding, verticalArrangement = listGap) {
                items(state.albums, key = { it.id }) { album ->
                    CoverItem(
                        album.title,
                        albumSubtitle(album),
                        covers.track(album.coverTrackId, ServerUrls.COVER_SMALL),
                        { navigation.onAlbum(album.id) },
                        coverKey = "album:${album.id}",
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        compact = true,
                    )
                }
            }
            Scrollbar(list)
        }
    }
}

@Composable
private fun Artists(state: LibraryUiState, navigation: LibraryNavigation) {
    val covers = LocalCoverUrls.current
    if (state.artists.isEmpty()) return Empty(R.string.library_empty_artists)
    Box(Modifier.fillMaxSize()) {
        if (state.layout == LibraryLayout.Grid) {
            val grid = rememberLazyGridState()
            LazyVerticalGrid(
                columns = gridCells,
                state = grid,
                contentPadding = gridPadding,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.artists, key = { it.id }) { artist ->
                    ArtistCard(artist.name, covers.track(artist.coverTrackId), {
                        navigation.onArtist(artist.id)
                    }, size = 88.dp)
                }
            }
            Scrollbar(grid)
        } else {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listPadding, verticalArrangement = listGap) {
                items(state.artists, key = { it.id }) { artist ->
                    CoverItem(
                        artist.name,
                        artistSubtitle(artist),
                        covers.track(artist.coverTrackId, ServerUrls.COVER_SMALL),
                        { navigation.onArtist(artist.id) },
                        round = true,
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        compact = true,
                        placeholderIcon = DowntifyIcons.Artist,
                    )
                }
            }
            Scrollbar(list)
        }
    }
}

@Composable
private fun Playlists(state: LibraryUiState, navigation: LibraryNavigation) {
    val covers = LocalCoverUrls.current
    if (state.playlists.isEmpty()) return Empty(R.string.library_empty_playlists)
    Box(Modifier.fillMaxSize()) {
        if (state.layout == LibraryLayout.Grid) {
            val grid = rememberLazyGridState()
            LazyVerticalGrid(
                columns = gridCells,
                state = grid,
                contentPadding = gridPadding,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.playlists, key = { it.playlist.name }) { item ->
                    CoverCard(
                        title = item.playlist.title,
                        tiles = item.tiles,
                        coverKey = "playlist:${item.playlist.name}",
                        subtitle = playlistCount(item.playlist, compact = true),
                        coverUrl = covers.playlist(item.playlist, null, 300),
                        onClick = { navigation.onPlaylist(item.playlist.name) },
                        placeholderIcon = DowntifyIcons.Playlist,
                    )
                }
            }
            Scrollbar(grid)
        } else {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listPadding, verticalArrangement = listGap) {
                items(state.playlists, key = { it.playlist.name }) { item ->
                    CoverItem(
                        title = item.playlist.title,
                        tiles = item.tiles,
                        coverKey = "playlist:${item.playlist.name}",
                        subtitle = playlistCount(item.playlist),
                        subtitleLines = 2,
                        coverUrl = covers.playlist(item.playlist, null, 150),
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        compact = true,
                        onClick = { navigation.onPlaylist(item.playlist.name) },
                        placeholderIcon = DowntifyIcons.Playlist,
                    )
                }
            }
            Scrollbar(list)
        }
    }
}

@Composable
private fun Songs(state: LibraryUiState, tab: LibraryTab, onPlay: (Int) -> Unit, actions: TrackActions) {
    val covers = LocalCoverUrls.current
    Box(Modifier.fillMaxSize()) {
        val list = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listPadding, verticalArrangement = listGap) {
            val liked = tab == LibraryTab.Liked
            val tracks = if (liked) state.likedSongs else state.songs
            if (tracks.isEmpty()) item {
                EmptyState(
                    if (liked) DowntifyIcons.Favorite else DowntifyIcons.Song,
                    stringResource(if (liked) R.string.library_empty_liked else R.string.library_empty_songs),
                    body = stringResource(if (liked) R.string.library_empty_liked_body else R.string.library_empty_body),
                )
            }
            itemsIndexed(tracks, key = { _, track: Track -> track.id }) { index, track ->
                TrackItem(
                    track = track,
                    onClick = { onPlay(index) },
                    coverUrl = covers.track(track.id.takeIf { track.hasCover }, 150),
                    isCurrent = track.id == state.currentTrackId,
                    isPlaying = state.isPlaying,
                    isLiked = track.id in state.likedIds,
                    actions = actions,
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    compact = true,
                )
            }
        }
        Scrollbar(list)
    }
}

@Composable
private fun Empty(title: Int) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            EmptyState(
                icon = DowntifyIcons.Library,
                title = stringResource(title),
                body = stringResource(R.string.library_empty_body),
                hero = true,
            )
        }
    }
}

internal val LibraryTab.label: Int
    get() = when (this) {
        LibraryTab.Albums -> R.string.library_albums
        LibraryTab.Artists -> R.string.library_artists
        LibraryTab.Playlists -> R.string.library_playlists
        LibraryTab.Songs -> R.string.library_songs
        LibraryTab.Liked -> R.string.liked_songs
    }

@PhonePreviews
@Composable
private fun LibraryAlbumsPreview() {
    DowntifyTheme {
        LibraryScreen(
            state = LibraryUiState(loading = false, tab = LibraryTab.Albums, albums = PreviewData.albums),
            navigation = LibraryNavigation(),
            onSelectTab = {},
            onRefresh = {},
            onPlaySong = { _, _ -> },
        )
    }
}

@PhonePreviews
@Composable
private fun LibrarySongsPreview() {
    DowntifyTheme {
        LibraryScreen(
            state = LibraryUiState(
                loading = false,
                tab = LibraryTab.Songs,
                songs = PreviewData.tracks,
                currentTrackId = "t2",
            ),
            navigation = LibraryNavigation(),
            onSelectTab = {},
            onRefresh = {},
            onPlaySong = { _, _ -> },
            trackActions = TrackActions(onAddToQueue = {}, onAddToPlaylist = {}),
        )
    }
}
