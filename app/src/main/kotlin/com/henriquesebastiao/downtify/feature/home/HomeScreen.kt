package com.henriquesebastiao.downtify.feature.home

import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Velocity
import com.henriquesebastiao.downtify.ui.navigation.LocalDrawerEdge
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import com.henriquesebastiao.downtify.feature.podcasts.PodcastsRoute
import com.henriquesebastiao.downtify.ui.common.CoverItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.ArtworkTone
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.EmptyState
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.component.SectionCard
import com.henriquesebastiao.downtify.core.designsystem.component.SectionHeader
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.RecentContext
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.ui.common.CoverCard
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.albumSubtitle
import com.henriquesebastiao.downtify.ui.common.EmptyMediaCollection
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import com.henriquesebastiao.downtify.ui.navigation.ProfileButton

private enum class HomeFilter(val label: Int) {
    All(R.string.search_all),
    Music(R.string.home_music),
    Podcasts(R.string.home_shortcut_podcasts),
    Audiobooks(R.string.home_audiobooks),
}

@Composable
fun HomeRoute(
    onOpenMenu: () -> Unit,
    onOpenRecent: (RecentContext) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onSeeAll: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenPodcasts: () -> Unit,
    onShow: (Long) -> Unit,
    onOpenSimilar: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        state,
        { entry ->
            if (entry.type == PlaybackContextType.Songs && entry.refId.isNotEmpty()) viewModel.playPick(entry.refId)
            else onOpenRecent(entry)
        },
        onOpenAlbum,
        onSeeAll,
        viewModel::refresh,
        modifier,
        onOpenDiscover,
        onOpenPodcasts,
        onOpenSimilar,
        onOpenMenu = onOpenMenu,
        onShow = onShow,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpenRecent: (RecentContext) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onSeeAll: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDiscover: () -> Unit = {},
    onOpenPodcasts: () -> Unit = {},
    onOpenSimilar: () -> Unit = {},
    onOpenMenu: () -> Unit = {},
    onShow: (Long) -> Unit = {},
) {
    val pager = rememberPagerState { HomeFilter.entries.size }
    val covers = LocalCoverUrls.current
    SoundScaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = Spacing.screen).heightIn(min = 56.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileButton(onOpenMenu, Modifier.size(40.dp))
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                    HomeTabs(pager, Modifier.weight(1f))
                }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize().padding(padding),
            key = { HomeFilter.entries[it].name },
        ) { page ->
            val filter = HomeFilter.entries[page]
            val pageModifier = Modifier.fillMaxSize().then(LocalDrawerEdge.current)
            if (filter == HomeFilter.Podcasts && state.showPodcasts) {
                PodcastsRoute(onBack = null, onShow = onShow, modifier = pageModifier)
                return@HorizontalPager
            }
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = onRefresh,
                modifier = pageModifier,
            ) {
                if (filter == HomeFilter.Audiobooks && !state.loading &&
                    state.books.isEmpty() && state.bookPlaylists.isEmpty()
                ) {
                    Column {
                        ServerStatusLine(state, Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.sm))
                        EmptyMediaCollection(
                            icon = DowntifyIcons.Library,
                            title = stringResource(R.string.home_books_empty),
                            body = stringResource(R.string.home_books_help),
                        )
                    }
                    return@PullToRefreshBox
                }
                LazyColumn(
                    contentPadding = PaddingValues(bottom = Spacing.xl).plusBottomBars(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "status") {
                        ServerStatusLine(state, Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.sm))
                    }
                    when {
                        state.loading -> item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(Spacing.xxl), contentAlignment = Alignment.Center) {
                                LoadingIndicator()
                            }
                        }

                        filter == HomeFilter.Podcasts -> item {
                            EmptyState(DowntifyIcons.Podcasts, stringResource(R.string.home_podcasts_disabled))
                        }

                        filter == HomeFilter.Music || filter == HomeFilter.Audiobooks -> {
                            val books = filter == HomeFilter.Audiobooks
                            val albums = if (books) state.books else state.music
                            if (books) {
                                items(state.bookPlaylists, key = { "playlist:" + it.name }) { playlist ->
                                    val ref = RecentContext(PlaybackContextType.Playlist, playlist.name, playlist.title,
                                        playlist.trackIds.firstOrNull(), 0)
                                    CoverItem(
                                        title = playlist.title, subtitle = null,
                                        coverUrl = covers.playlist(playlist, ref.coverTrackId, 128),
                                        onClick = { onOpenRecent(ref) },
                                        modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                                        placeholderIcon = DowntifyIcons.Playlist,
                                    )
                                }
                            }
                            if (!books && albums.isEmpty()) {
                                item { EmptyState(DowntifyIcons.Album, stringResource(R.string.home_no_music)) }
                            }
                            items(albums, key = { "album:" + it.id }) { album ->
                                CoverItem(
                                    title = album.title, subtitle = albumSubtitle(album),
                                    coverUrl = covers.track(album.coverTrackId),
                                    onClick = { onOpenAlbum(album.id) },
                                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                                )
                            }
                        }

                        state.libraryEmpty -> item(key = "empty") {
                            if (state.favoritePlaylists.isNotEmpty()) HomeAccess(state, onOpenRecent)
                            EmptyState(
                                icon = DowntifyIcons.Library,
                                title = stringResource(R.string.home_empty_title),
                                body = stringResource(R.string.home_empty_body),
                                hero = true,
                            )
                        }

                        else -> {
                            if (state.jumpBackIn.isNotEmpty() || state.favoritePlaylists.isNotEmpty()) {
                                item(key = "access") { HomeAccess(state, onOpenRecent) }
                            }
                            if (state.recentlyAdded.isNotEmpty()) {
                                item(key = "recent") { RecentlyAdded(state.recentlyAdded, onOpenAlbum, onSeeAll) }
                            }
                        }
                    }
                    if (!state.loading && filter == HomeFilter.All) {
                        if (state.showDiscover && !state.libraryEmpty) {
                            item(key = "discover") {
                                Shortcut(DowntifyIcons.Explore, stringResource(R.string.home_shortcut_discover),
                                    stringResource(R.string.home_shortcut_discover_body), onOpenDiscover)
                            }
                        }
                        if (state.showPodcasts) {
                            item(key = "podcasts") {
                                Shortcut(DowntifyIcons.Podcasts, stringResource(R.string.home_shows),
                                    stringResource(R.string.home_shortcut_podcasts_body), onOpenPodcasts)
                            }
                        }
                        item(key = "shortcuts") {
                            Shortcut(
                                icon = DowntifyIcons.Graphic,
                                title = stringResource(R.string.home_shortcut_similar),
                                body = stringResource(R.string.home_shortcut_similar_body),
                                onClick = onOpenSimilar,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Allow sync and connection warnings to wrap so recovery instructions stay readable. */
@Composable
private fun ServerStatusLine(state: HomeUiState, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (icon, tint, text) = when (state.status) {
        ServerStatus.Streaming -> return

        ServerStatus.Syncing ->
            Triple(DowntifyIcons.Refresh, scheme.primary, stringResource(R.string.home_syncing, state.serverName))

        ServerStatus.Unreachable ->
            Triple(DowntifyIcons.Offline, scheme.outline, stringResource(R.string.home_unreachable, state.serverName))

        ServerStatus.DifferentServer ->
            Triple(DowntifyIcons.Warning, scheme.error, stringResource(R.string.home_different_server))
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
    }
}

/** Keep the natural width of every label, sharing extra pixels between the pills.
 * On narrow screens or with large type, scroll the tabs without moving the profile. */
@Composable
private fun HomeTabs(pager: PagerState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val strip = rememberScrollState()
    val requesters = remember { HomeFilter.entries.map { BringIntoViewRequester() } }
    val active = pager.currentPage
    val overflow = strip.maxValue > 0
    LaunchedEffect(active, overflow) {
        if (overflow) requesters[active].bringIntoView()
    }
    Layout(
        // Drag the pages from the pills too, unless the labels themselves need to scroll.
        modifier = modifier.scrollable(
            state = pager,
            orientation = Orientation.Horizontal,
            enabled = !overflow,
            reverseDirection = LocalLayoutDirection.current == LayoutDirection.Ltr,
            flingBehavior = PagerDefaults.flingBehavior(pager),
        ).horizontalScroll(strip, enabled = overflow),
        content = {
            HomeFilter.entries.forEachIndexed { index, option ->
                HomePill(stringResource(option.label), active == index, Modifier.bringIntoViewRequester(requesters[index])) {
                    scope.launch { pager.animateScrollToPage(index) }
                }
            }
        },
    ) { children, constraints ->
        val gap = if (constraints.minWidth < 264.dp.roundToPx()) Spacing.xs.roundToPx() else Spacing.sm.roundToPx()
        val widths = children.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val natural = widths.sum() + gap * (children.size - 1)
        val extra = (constraints.minWidth - natural).coerceAtLeast(0)
        val pills = children.mapIndexed { i, child ->
            val share = extra * (i + 1) / children.size - extra * i / children.size
            child.measure(Constraints.fixedWidth(widths[i] + share))
        }
        val height = pills.maxOf { it.height }
        layout(natural + extra, height) {
            var x = 0
            pills.forEach { pill ->
                pill.placeRelative(x, (height - pill.height) / 2)
                x += pill.width + gap
            }
        }
    }
}

@Composable
private fun HomePill(title: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) scheme.primary else scheme.surfaceContainerHigh,
        contentColor = if (active) scheme.onPrimary else scheme.onSurface,
        modifier = modifier.semantics { selected = active; role = Role.Tab },
    ) {
        Box(Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp).padding(horizontal = Spacing.xs), contentAlignment = Alignment.Center) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontSize = 12.sp, letterSpacing = 0.sp, maxLines = 1)
        }
    }
}

@Composable
private fun Shortcut(icon: Int, title: String, body: String, onClick: () -> Unit) {
    SectionCard(
        icon = icon,
        title = title,
        onClick = onClick,
        trailing = {
            Icon(
                painterResource(DowntifyIcons.ChevronRight),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.sm),
    ) {
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HomeAccess(state: HomeUiState, onOpen: (RecentContext) -> Unit) {
    val favorites = state.favoritePlaylists.map { playlist ->
        RecentContext(PlaybackContextType.Playlist, playlist.name, playlist.title, playlist.trackIds.firstOrNull(), 0)
    }
    val playlists = state.favoritePlaylists.associateBy { it.name }
    BoxWithConstraints {
        val columns = 2
        val recentTitle = stringResource(R.string.home_jump_back_in)
        val favoriteTitle = stringResource(R.string.favorite_playlists)
        if (maxWidth >= 840.dp && state.jumpBackIn.isNotEmpty() && favorites.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                QuickAccessSection(recentTitle, state.jumpBackIn, playlists, columns, onOpen, Modifier.weight(1f))
                QuickAccessSection(favoriteTitle, favorites, playlists, columns, onOpen, Modifier.weight(1f))
            }
        } else {
            Column {
                if (state.jumpBackIn.isNotEmpty()) {
                    QuickAccessSection(recentTitle, state.jumpBackIn, playlists, columns, onOpen)
                }
                if (favorites.isNotEmpty()) QuickAccessSection(favoriteTitle, favorites, playlists, columns, onOpen)
            }
        }
    }
}

@Composable
private fun QuickAccessSection(
    title: String,
    entries: List<RecentContext>,
    playlists: Map<String, Playlist>,
    columns: Int,
    onOpen: (RecentContext) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier.padding(horizontal = Spacing.screen, vertical = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).semantics {
                    heading()
                },
            )
            if (entries.size > 6) TextButton(onClick = { expanded = true }) { Text(stringResource(R.string.home_see_all)) }
        }
        entries.take(6).chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                row.forEach { entry -> QuickAccessTile(entry, playlists, onOpen, Modifier.weight(1f)) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    if (expanded) {
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text(title) },
            text = {
                LazyColumn(
                    Modifier.heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(entries) { entry ->
                        QuickAccessTile(entry, playlists, {
                            expanded = false
                            onOpen(it)
                        }, Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expanded = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

/** A recent album, artist or playlist as a compact tile: its cover in a squircle, its name on two lines. */
@Composable
private fun QuickAccessTile(
    entry: RecentContext,
    playlists: Map<String, Playlist>,
    onOpen: (RecentContext) -> Unit,
    modifier: Modifier = Modifier,
) {
    val covers = LocalCoverUrls.current
    val playlist = if (entry.type == PlaybackContextType.Playlist) playlists[entry.refId] else null
    val title = when (entry.type) {
        PlaybackContextType.Liked -> stringResource(R.string.liked_songs)
        PlaybackContextType.Songs -> entry.title.ifBlank { stringResource(R.string.library_songs) }
        else -> entry.title.ifEmpty { stringResource(R.string.library_songs) }
    }
    Surface(
        onClick = { onOpen(entry) },
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.heightIn(min = 54.dp),
    ) {
        Row(
            Modifier.padding(start = Spacing.sm, end = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Artwork(
                url = if (playlist != null) {
                    covers.playlist(playlist, playlist.trackIds.firstOrNull())
                } else {
                    covers.track(entry.coverTrackId, ServerUrls.COVER_SMALL)
                },
                contentDescription = null,
                shape = if (entry.type == PlaybackContextType.Artist) CircleShape else DowntifyShape.ArtworkThumb,
                placeholderIcon = when (entry.type) {
                    PlaybackContextType.Liked -> DowntifyIcons.FavoriteFilled
                    PlaybackContextType.Artist -> DowntifyIcons.Artist
                    PlaybackContextType.Playlist -> DowntifyIcons.Playlist
                    PlaybackContextType.Songs -> DowntifyIcons.Song
                    else -> DowntifyIcons.Album
                },
                tone = if (entry.type == PlaybackContextType.Liked) ArtworkTone.Primary else ArtworkTone.Neutral,
                modifier = Modifier.size(40.dp),
            )
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// Keep excess drag and fling distance at the ends of the album row out of the pager.
private object AlbumRowScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
        Velocity(available.x, 0f)
}

@Composable
private fun RecentlyAdded(albums: List<Album>, onOpenAlbum: (String) -> Unit, onSeeAll: () -> Unit) {
    val covers = LocalCoverUrls.current
    Column(Modifier.padding(top = Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        SectionHeader(
            stringResource(R.string.home_recently_added),
            actionLabel = stringResource(R.string.home_see_all),
            onAction = onSeeAll,
        )
        val scroll = rememberLazyListState()
        val background = MaterialTheme.colorScheme.background
        LazyRow(
            state = scroll,
            // Keep the gutters inside the scroll target so an edge drag cannot open the drawer.
            contentPadding = PaddingValues(horizontal = Spacing.screen),
            modifier = Modifier.fillMaxWidth().nestedScroll(AlbumRowScroll).graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }.drawWithCache {
                val inset = Spacing.screen.toPx()
                val width = inset + minOf(Spacing.xxl.toPx(), size.width / 4)
                val edge = Size(width, size.height)
                val clear = background.copy(alpha = 0f)
                val left = Brush.horizontalGradient(listOf(background, clear), startX = inset, endX = width)
                val right = Brush.horizontalGradient(listOf(clear, background), startX = size.width - width, endX = size.width - inset)
                val rtl = layoutDirection == LayoutDirection.Rtl
                onDrawWithContent {
                    drawContent()
                    val fadeLeft = if (rtl) scroll.canScrollForward else scroll.canScrollBackward
                    val fadeRight = if (rtl) scroll.canScrollBackward else scroll.canScrollForward
                    if (fadeLeft) {
                        drawRect(left, size = edge, blendMode = BlendMode.DstOut)
                    }
                    if (fadeRight) {
                        drawRect(right, topLeft = Offset(size.width - width, 0f), size = edge, blendMode = BlendMode.DstOut)
                    }
                }
            },
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(albums, key = { it.id }) { album ->
                CoverCard(
                    title = album.title,
                    subtitle = albumSubtitle(album),
                    coverUrl = covers.track(album.coverTrackId),
                    onClick = { onOpenAlbum(album.id) },
                    shape = DowntifyShape.Artwork,
                    modifier = Modifier.width(132.dp),
                )
            }
        }
    }
}

private val previewState = HomeUiState(
    loading = false,
    serverName = "nas.local",
    jumpBackIn = topPicks(PreviewData.albums, emptyMap()),
    recentlyAdded = PreviewData.albums,
    showDiscover = true,
    showPodcasts = true,
)

@PhonePreviews
@Composable
private fun HomePreview() {
    DowntifyTheme {
        HomeScreen(
            state = previewState,
            onOpenRecent = {},
            onOpenAlbum = {},
            onSeeAll = {},
            onRefresh = {},
        )
    }
}

@PhonePreviews
@Composable
private fun HomeEmptyPreview() {
    DowntifyTheme {
        HomeScreen(
            state = HomeUiState(loading = false, serverName = "nas.local", libraryEmpty = true),
            onOpenRecent = {},
            onOpenAlbum = {},
            onSeeAll = {},
            onRefresh = {},
        )
    }
}
