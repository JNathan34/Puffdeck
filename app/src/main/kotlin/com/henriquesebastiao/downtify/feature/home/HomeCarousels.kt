package com.henriquesebastiao.downtify.feature.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.SectionHeader
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.CatalogLinks
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.ui.common.CoverCard
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.albumSubtitle
import com.henriquesebastiao.downtify.ui.navigation.drawerSwipe

// Keep a sideways fling inside the carousel, even at the ends of the row.
private object HomeRowScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
        Velocity(available.x, 0f)
}

@Composable
internal fun HomeCarousel(
    title: String,
    action: (() -> Unit)? = null,
    hint: String? = null,
    content: LazyListScope.() -> Unit,
) {
    Column(Modifier.padding(top = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        SectionHeader(title, actionLabel = stringResource(R.string.home_see_all), onAction = action)
        if (hint != null) {
            Text(hint, Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.sm),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val scroll = rememberLazyListState()
        val start = animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, tween(260), label = "Start fade")
        val end = animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, tween(260), label = "End fade")
        val background = Color.Black
        LazyRow(
            state = scroll,
            // A shelf that fits on screen must not swallow drawer or pager gestures.
            userScrollEnabled = scroll.canScrollBackward || scroll.canScrollForward,
            contentPadding = PaddingValues(horizontal = Spacing.screen),
            modifier = Modifier.fillMaxWidth().drawerSwipe(row = scroll).nestedScroll(HomeRowScroll).graphicsLayer {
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
                    val fadeLeft = if (rtl) end.value else start.value
                    val fadeRight = if (rtl) start.value else end.value
                    if (fadeLeft > 0f) {
                        drawRect(left, alpha = fadeLeft, size = edge, blendMode = BlendMode.DstOut)
                    }
                    if (fadeRight > 0f) {
                        drawRect(right, alpha = fadeRight, topLeft = Offset(size.width - width, 0f), size = edge, blendMode = BlendMode.DstOut)
                    }
                }
            },
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            content()
        }
    }
}

@Composable
internal fun RecentlyAdded(albums: List<Album>, onOpenAlbum: (String) -> Unit, onSeeAll: () -> Unit) {
    val covers = LocalCoverUrls.current
    HomeCarousel(stringResource(R.string.home_recently_added), onSeeAll) {
        items(albums, key = { it.id }) { album ->
            CoverCard(album.title, albumSubtitle(album), covers.track(album.coverTrackId),
                { onOpenAlbum(album.id) }, Modifier.width(132.dp), shape = DowntifyShape.Artwork, coverKey = "recent:${album.id}")
        }
    }
}

internal fun LazyListScope.homeShelves(
    state: HomeUiState,
    discover: () -> Unit,
    similar: () -> Unit,
    podcasts: () -> Unit,
    findSimilar: (Track) -> Unit,
    search: (String) -> Unit,
    artist: (RemoteArtist) -> Unit,
    weekly: (Track) -> Unit,
    show: (Long) -> Unit,
) {
    val chart = state.chart
    if (chart.tracks.isNotEmpty()) item(key = "chart") {
        HomeCarousel(stringResource(R.string.home_trending), hint = stringResource(R.string.home_chart_source)) {
            itemsIndexed(chart.tracks, key = { _, song -> song.id }) { index, song ->
                Box {
                    CoverCard(song.title, song.artist, song.coverUrl, {
                        search(song.url.takeIf(CatalogLinks::isLink) ?: "${song.artist} ${song.title}")
                    }, Modifier.width(146.dp), shape = DowntifyShape.Artwork, placeholderIcon = DowntifyIcons.Song)
                    Text((index + 1).toString(), Modifier.padding(8.dp).background(Color.Black.copy(.78f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White,
                        fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (state.weekly.isNotEmpty()) item(key = "week") {
        val covers = LocalCoverUrls.current
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Measure against the shelf viewport. A lazy item's forced parent fraction
            // can exceed a widthIn cap and draw outside the space the row reserves.
            val available = maxWidth - Spacing.screen * 2
            val columnWidth = when {
                state.weekly.size <= 3 -> available
                available >= 560.dp -> (available - Spacing.sm) / 2
                else -> available * .81f
            }
            HomeCarousel(stringResource(R.string.home_week)) {
                val rows = if (state.weekly.size == 4) 2 else 3
                itemsIndexed(state.weekly.chunked(rows)) { group, songs ->
                    Column(Modifier.width(columnWidth)) {
                        songs.forEachIndexed { index, song ->
                            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                                .clickable(role = Role.Button) { weekly(song) }.padding(vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text((group * rows + index + 1).toString().padStart(2, '0'),
                                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                                Artwork(covers.track(song.id), null, Modifier.size(54.dp), shape = DowntifyShape.ArtworkThumb,
                                    placeholderIcon = DowntifyIcons.Song)
                                Column(Modifier.weight(1f)) {
                                    Text(song.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(song.displayArtist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (state.showDiscover && chart.artists.isNotEmpty()) item(key = "discover") {
        HomeCarousel(stringResource(R.string.home_shortcut_discover), discover) {
            items(chart.artists, key = { it.id }) { person ->
                CoverCard(person.name, null, person.coverUrl, { artist(person) },
                    Modifier.width(120.dp), shape = CircleShape, centered = true, placeholderIcon = DowntifyIcons.Artist)
            }
        }
    }
    if (state.seeds.isNotEmpty()) item(key = "similar") {
        val covers = LocalCoverUrls.current
        HomeCarousel(stringResource(R.string.home_shortcut_similar), similar, stringResource(R.string.home_similar_hint)) {
            items(state.seeds, key = { it.id }) { track ->
                Box {
                    CoverCard(track.displayTitle, track.displayArtist, covers.track(track.id), { findSimilar(track) },
                        Modifier.width(132.dp), shape = DowntifyShape.Artwork, placeholderIcon = DowntifyIcons.Song)
                    Icon(painterResource(DowntifyIcons.Graphic), null, Modifier.align(Alignment.TopEnd).padding(8.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape).padding(6.dp).size(18.dp),
                        tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
    if (state.showPodcasts && state.shows.isNotEmpty()) item(key = "podcasts") {
        HomeCarousel(stringResource(R.string.home_shows), podcasts) {
            items(state.shows, key = { it.id }) { podcast ->
                CoverCard(podcast.name, podcast.author, podcast.artworkUrl, { show(podcast.id) },
                    Modifier.width(144.dp), shape = RoundedCornerShape(16.dp), placeholderIcon = DowntifyIcons.Podcasts,
                    coverKey = "shelf:${podcast.id}", showPreview = podcast)
            }
        }
    }

    // Keep destinations accessible when a server is offline or has nothing to preview.
    val missingArtists = state.showDiscover && !state.libraryEmpty && chart.artists.isEmpty()
    val missingShows = state.showPodcasts && state.shows.isEmpty()
    if (missingArtists || missingShows || state.seeds.isEmpty()) item(key = "browse") {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen).padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (missingArtists) BrowseButton(DowntifyIcons.Explore, R.string.home_shortcut_discover, discover)
            if (missingShows) BrowseButton(DowntifyIcons.Podcasts, R.string.home_shows, podcasts)
            if (state.seeds.isEmpty()) BrowseButton(DowntifyIcons.Graphic, R.string.home_shortcut_similar, similar)
        }
    }
}

@Composable
private fun BrowseButton(icon: Int, title: Int, open: () -> Unit) {
    FilledTonalButton(open, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Icon(painterResource(icon), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(title))
    }
}
