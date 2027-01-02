package com.henriquesebastiao.downtify.feature.search

import com.henriquesebastiao.downtify.ui.ScreenSnackbarHost
import com.henriquesebastiao.downtify.ui.navigation.drawerSwipe
import com.henriquesebastiao.downtify.ui.rememberAppSnackbar
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.henriquesebastiao.downtify.ui.navigation.ProfileButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.RemotePlaylist
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.EmptyState
import com.henriquesebastiao.downtify.core.network.PlaylistStats
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.ListStyle
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.ResolvedLink
import com.henriquesebastiao.downtify.core.model.LinkKind
import com.henriquesebastiao.downtify.core.model.ServerDownloadProgress
import com.henriquesebastiao.downtify.core.model.StreamVideo
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.feature.player.LyricsSheet
import com.henriquesebastiao.downtify.ui.common.CoverItem
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.TrackActions
import com.henriquesebastiao.downtify.ui.common.TrackItem
import com.henriquesebastiao.downtify.ui.common.albumSubtitle
import com.henriquesebastiao.downtify.ui.common.artistSubtitle
import com.henriquesebastiao.downtify.ui.common.abovePlayerAndKeyboard
import com.henriquesebastiao.downtify.ui.common.playlistCount

data class SearchNavigation(
    val onAlbum: (String) -> Unit = {},
    val onArtist: (String) -> Unit = {},
    val onPlaylist: (String) -> Unit = {},
    val onSimilar: (artist: String, title: String) -> Unit = { _, _ -> },
    /** Open a server link (a release from an artist page) as a search. */
    val onOpenLink: (String) -> Unit = {},
    val onCatalogArtist: (RemoteArtist) -> Unit = {},
    val onBack: () -> Unit = {},
    val onOpenMenu: () -> Unit = {},
)

@Composable
fun SearchRoute(
    navigation: SearchNavigation,
    actions: SearchActionsViewModel,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
    showArtist: Boolean = false,
) {
    val results by viewModel.uiState.collectAsStateWithLifecycle()
    val pending by actions.submitting.collectAsStateWithLifecycle()
    val state = if (pending.isEmpty()) results else results.copy(submittingReleases = pending)
    val query by viewModel.queryText.collectAsStateWithLifecycle()
    val snackbar = rememberAppSnackbar()
    val resources = LocalContext.current.resources
    LaunchedEffect(actions) {
        actions.messages.collect { message ->
            snackbar.showSnackbar(
                when (message) {
                    is SearchMessage.Queued -> if (message.count > 1) {
                        resources.getQuantityString(
                            R.plurals.search_queued_many,
                            message.count,
                            message.title,
                            message.count,
                        )
                    } else {
                        resources.getString(R.string.search_queued_one, message.title)
                    }

                    SearchMessage.NoStream -> resources.getString(R.string.search_no_stream)

                    SearchMessage.RequestFailed -> resources.getString(R.string.search_request_failed)

                    SearchMessage.Unreachable -> resources.getString(R.string.search_unreachable)
                },
            )
        }
    }
    val remote = RemoteActions(
        importState = actions.audioImport.collectAsStateWithLifecycle().value,
        onImport = actions::importAudio,
        onRetry = viewModel::retry,
        onPlay = actions::playRemote,
        onDownload = actions::download,
        onDownloadAlbum = actions::downloadAlbum,
        onDownloadTracks = actions::downloadRelease,
        onDownloadLink = actions::downloadLink,
        onDownloadPlaylist = actions::downloadPlaylist,
        onPreviewPlaylist = viewModel::onQueryChange,
        playlistStats = actions::playlistStats,
        onPlayLink = actions::playLink,
        onToggleLike = actions::toggleLike,
        onShowLyrics = viewModel::showLyrics,
    )
    if (showArtist) {
        CatalogArtistPage(state, navigation, remote, snackbar, modifier)
    } else {
        SearchScreen(
            query = query,
            state = state,
            navigation = navigation,
            onQueryChange = viewModel::onQueryChange,
            onFilterChange = viewModel::onFilterChange,
            onPlaySong = viewModel::playSong,
            trackActions = TrackActions(onAddToQueue = viewModel::addToQueue),
            remote = remote,
            snackbarHostState = snackbar,
            modifier = modifier,
        )
    }
    val lyrics by viewModel.lyricsFor.collectAsStateWithLifecycle()
    lyrics?.let {
        LyricsSheet(lyrics = it, onDismiss = viewModel::hideLyrics)
    }
}

/** What the server's results can do. */
data class RemoteActions(
    val importState: AudioImportState = AudioImportState(),
    val onImport: (AudioSelection) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onPlay: (RemoteSong, List<RemoteSong>) -> Unit = { _, _ -> },
    val onDownload: (RemoteSong) -> Unit = {},
    val onDownloadAlbum: (RemoteAlbum) -> Unit = {},
    val onDownloadTracks: (RemoteAlbum, List<RemoteSong>) -> Unit = { _, _ -> },
    val onDownloadPlaylist: (RemotePlaylist) -> Unit = {},
    val onPreviewPlaylist: (String) -> Unit = {},
    val playlistStats: suspend (String) -> PlaylistStats? = { null },
    val onDownloadLink: (ResolvedLink) -> Unit = {},
    val onPlayLink: (ResolvedLink) -> Unit = {},
    val onToggleLike: (Track) -> Unit = {},
    val onShowLyrics: (Track) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    query: String,
    state: SearchUiState,
    navigation: SearchNavigation,
    onQueryChange: (String) -> Unit,
    onFilterChange: (SearchFilter) -> Unit,
    onPlaySong: (Int) -> Unit,
    trackActions: TrackActions = TrackActions(),
    modifier: Modifier = Modifier,
    remote: RemoteActions = RemoteActions(),
    snackbarHostState: SnackbarHostState = rememberAppSnackbar(),
) {
    SoundScaffold(
        modifier = modifier.fillMaxSize().drawerSwipe(),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Spacing.screen).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ProfileButton(navigation.onOpenMenu, Modifier.size(40.dp))
                Text(stringResource(R.string.nav_search), Modifier.padding(start = Spacing.lg),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
        },
        snackbarHost = { ScreenSnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).abovePlayerAndKeyboard()) {
            SearchBar(
                inputField = {
                    SearchBarDefaults.InputField(
                        query = query,
                        onQueryChange = onQueryChange,
                        onSearch = {},
                        expanded = false,
                        onExpandedChange = {},
                        placeholder = {
                            Text(
                                stringResource(R.string.search_placeholder),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = { Icon(painterResource(DowntifyIcons.Search), contentDescription = null) },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(
                                        painterResource(DowntifyIcons.Close),
                                        contentDescription = stringResource(R.string.search_clear),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )
                },
                expanded = false,
                onExpandedChange = {},
                windowInsets = WindowInsets(0),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen),
            ) {}
            val filters = rememberLazyListState()
            LazyRow(
                modifier = Modifier.drawerSwipe(row = filters),
                state = filters,
                userScrollEnabled = filters.canScrollBackward || filters.canScrollForward,
                contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                items(SearchFilter.entries) { filter ->
                    SearchPill(stringResource(filter.label), filter == state.filter) { onFilterChange(filter) }
                }
            }
            if (query == state.query) {
                androidx.compose.runtime.key(query, state.filter) {
                    Results(query, state, navigation, onPlaySong, trackActions, remote)
                }
            }
        }
    }
}

@Composable
internal fun SearchPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (selected) colors.primary else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimary else colors.onSurface,
    ) {
        Box(
            Modifier.selectable(selected, role = Role.Tab, onClick = onClick)
                .heightIn(min = 40.dp).widthIn(min = 40.dp).padding(horizontal = Spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun Results(
    query: String,
    state: SearchUiState,
    navigation: SearchNavigation,
    onPlaySong: (Int) -> Unit,
    trackActions: TrackActions,
    remote: RemoteActions,
) {
    val covers = LocalCoverUrls.current
    val results = state.results
    val showServer = state.isLink || query.trim().length >= 2 || state.filter != SearchFilter.Playlists
    val artists = (state.artistResults as? ServerResult.Ok)?.value.orEmpty()
    val profiles = results.profileMatches(artists)
    when {
        query.isBlank() -> EmptyState(
            icon = DowntifyIcons.Search,
            title = stringResource(R.string.search_prompt),
        )

        results.isEmpty && !showServer && state.query == query -> EmptyState(
            icon = DowntifyIcons.Search,
            title = stringResource(R.string.search_no_results, query),
        )

        else -> LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ListStyle.Separated.gap),
        ) {
            if (!state.isLink) {
                item(key = "library") { SectionTitle(stringResource(R.string.search_in_library)) }
                if (results.isEmpty) {
                    item { StatusLine(stringResource(R.string.search_no_results, query)) }
                }
            }
            items(results.artists, key = { "artist:${it.id}" }) { artist ->
                CoverItem(
                    compact = true,
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                    title = artist.name,
                    subtitle = stringResource(
                        R.string.album_subtitle,
                        stringResource(R.string.search_kind_artist),
                        artistSubtitle(artist),
                    ),
                    coverUrl = covers.track(artist.coverTrackId, ServerUrls.COVER_SMALL),
                    onClick = {
                        val profile = profiles[artist.id]
                        if (profile == null) navigation.onArtist(artist.id) else navigation.onCatalogArtist(profile)
                    },
                    round = true,
                    placeholderIcon = DowntifyIcons.Artist,
                )
            }
            items(results.albums, key = { "album:${it.id}" }) { album ->
                CoverItem(
                    compact = true,
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                    title = album.title,
                    subtitle = stringResource(
                        R.string.album_subtitle,
                        stringResource(R.string.search_kind_album),
                        albumSubtitle(album),
                    ),
                    coverUrl = covers.track(album.coverTrackId, ServerUrls.COVER_SMALL),
                    onClick = { navigation.onAlbum(album.id) },
                    coverKey = "album:${album.id}",
                )
            }
            items(results.playlists, key = { "playlist:${it.name}" }) { playlist ->
                CoverItem(
                    compact = true,
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                    title = playlist.title,
                    subtitle = stringResource(
                        R.string.album_subtitle,
                        stringResource(R.string.search_kind_playlist),
                        playlistCount(playlist, compact = true),
                    ),
                    coverUrl = covers.playlist(playlist, null, ServerUrls.COVER_SMALL),
                    tiles = remember(playlist, state.library) {
                        com.henriquesebastiao.downtify.ui.common.mosaicIds(
                            playlist, playlist.trackIds.asSequence().mapNotNull { state.library?.byId?.get(it) },
                        )
                    },
                    onClick = { navigation.onPlaylist(playlist.name) },
                    coverKey = "playlist:${playlist.name}",
                    placeholderIcon = DowntifyIcons.Playlist,
                )
            }
            itemsIndexed(results.songs, key = { _, t -> "song:${t.id}" }) { index, track ->
                TrackItem(
                    compact = true,
                    track = track,
                    onClick = { onPlaySong(index) },
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                    coverUrl = covers.track(track.id.takeIf { track.hasCover }, ServerUrls.COVER_SMALL),
                    isCurrent = track.id == state.currentTrackId,
                    isPlaying = state.isPlaying,
                    actions = trackActions,
                )
            }
            if (showServer) {
                serverSection(query, state, navigation, remote, artists.filterNot { it in profiles.values })
            }
        }
    }
}

private fun LazyListScope.serverSection(
    query: String,
    state: SearchUiState,
    navigation: SearchNavigation,
    remote: RemoteActions,
    artists: List<RemoteArtist>,
) {
    val server = state.server
    val showSongs = state.filter == SearchFilter.All || state.filter == SearchFilter.Songs
    val showAlbums = state.filter == SearchFilter.All || state.filter == SearchFilter.Albums
    val showArtists = !state.isLink && (state.filter == SearchFilter.All || state.filter == SearchFilter.Artists)
    val onlyLists = state.filter == SearchFilter.Playlists
    val showLists = !state.isLink && (onlyLists || state.filter == SearchFilter.All) && query.trim().length >= 2
    if (!showLists && !showArtists && server == ServerResults.Idle) return
    if (!state.isLink) {
        item(key = "server") { SectionTitle(stringResource(R.string.search_not_in_library)) }
    }
    val lists = (state.playlistResults as? ServerResult.Ok)?.value.orEmpty()
    if (showLists) {
        when (state.playlistResults) {
            null -> if (onlyLists) item { StatusLine("Finding playlists…", loading = true) }
            is ServerResult.Ok -> {
                if (onlyLists && lists.isEmpty()) item { StatusLine("No public playlists found.") }
                items(if (onlyLists) lists else lists.take(3), key = { "public-playlist:" + it.id }) { playlist ->
                    PublicPlaylistRow(playlist, playlist.url in state.submittingReleases, remote)
                }
            }
            else -> if (onlyLists) item { StatusLine("Couldn’t search playlists.", onRetry = remote.onRetry) }
        }
        if (onlyLists) return
    }
    if (showArtists) {
        val visible = if (state.filter == SearchFilter.All) artists.take(3) else artists
        items(visible, key = { "profile:${it.id}" }) { artist ->
            CatalogArtistRow(artist, navigation.onCatalogArtist)
        }
        val artistsOnly = state.filter == SearchFilter.Artists || query.trim().length < 2
        when (state.artistResults) {
            null -> if (server != ServerResults.Loading || artistsOnly) {
                item { StatusLine(stringResource(R.string.catalog_finding_artists), loading = true) }
            }
            is ServerResult.Ok -> if (artistsOnly && artists.isEmpty()) {
                item { StatusLine(stringResource(R.string.search_server_nothing, query)) }
            }
            else -> if (artistsOnly || server is ServerResults.Found) {
                item { StatusLine(stringResource(R.string.catalog_artist_error), onRetry = remote.onRetry) }
            }
        }
        if (artistsOnly) return
    }
    when (server) {
        ServerResults.Idle -> Unit

        ServerResults.Loading -> item(key = "server-loading") {
            StatusLine(
                stringResource(if (state.isLink) R.string.search_link_loading else R.string.search_server_loading),
                loading = true,
            )
        }

        ServerResults.Unreachable -> item(key = "server-unreachable") {
            StatusLine(stringResource(R.string.search_server_unreachable), onRetry = remote.onRetry)
        }

        is ServerResults.Failed -> item(key = "server-failed") {
            FailedLine(server.status, state.isLink, remote.onRetry)
        }

        is ServerResults.Found -> {
            if ((!showLists || lists.isEmpty()) && (!showSongs || server.songs.isEmpty()) && (!showAlbums || server.albums.isEmpty()) &&
                (!showArtists || (state.artistResults is ServerResult.Ok && artists.isEmpty()))
            ) {
                item(key = "server-nothing") { StatusLine(stringResource(R.string.search_server_nothing, query)) }
            }
            if (showSongs) remoteSongs(server.songs, state, navigation, remote)
            if (showAlbums) remoteAlbums(server.albums, state, navigation, remote)
        }

        is ServerResults.Link -> linkResults(server.link, state, navigation, remote)
    }
}

@Composable
internal fun PlaylistFacts(
    id: String?, count: Int, seconds: Long?, fetch: suspend (String) -> PlaylistStats?,
) {
    val stats by androidx.compose.runtime.produceState<PlaylistStats?>(null, id) {
        value = null
        if (id != null) {
            // Avoid fetching details for rows that just flash past while scrolling.
            kotlinx.coroutines.delay(240)
            value = fetch(id)
        }
    }
    val songs = stats?.songs?.takeIf { it > 0 } ?: count
    val length = (stats?.duration?.takeIf { it > 0 } ?: seconds)?.takeIf { it > 0 }
    val label = buildList {
        add(if (songs == 1) "1 song" else "$songs songs")
        length?.let {
            val minutes = it / 60
            add(when {
                minutes == 0L -> "<1 min"
                minutes < 60 -> "$minutes min"
                minutes % 60 == 0L -> "${minutes / 60} hr"
                else -> "${minutes / 60} hr ${minutes % 60} min"
            })
        }
        stats?.fans?.takeIf { it >= 0 }?.let {
            add(if (it == 1L) "1 fan" else java.text.NumberFormat.getIntegerInstance().format(it) + " fans")
        }
    }.joinToString(" · ")
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PublicPlaylistRow(list: RemotePlaylist, pending: Boolean, actions: RemoteActions) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen),
        color = colors.surfaceContainer, shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.clickable { actions.onPreviewPlaylist(list.url) }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Artwork(list.cover, null, Modifier.size(56.dp), shape = RoundedCornerShape(12.dp),
                placeholderIcon = DowntifyIcons.Playlist)
            Column(Modifier.weight(1f)) {
                Text(list.title, style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(list.creator.ifBlank { "Deezer" },
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                PlaylistFacts(list.id, list.count, null, actions.playlistStats)
            }
            IconButton({ actions.onDownloadPlaylist(list) }, enabled = !pending) {
                if (pending) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(painterResource(DowntifyIcons.Downloads), "Download playlist " + list.title, Modifier.size(20.dp), tint = colors.primary)
            }
        }
    }
}

private fun LazyListScope.linkResults(
    link: ResolvedLink,
    state: SearchUiState,
    navigation: SearchNavigation,
    remote: RemoteActions,
) {
    item(key = "link") {
        LinkHeader(
            link = link,
            playlistStats = remote.playlistStats,
            requested = link.tracks.isNotEmpty() && link.tracks.all { it.id in state.jobs },
            onDownload = { remote.onDownloadLink(link) },
            onPlay = { remote.onPlayLink(link) },
        )
    }
    if (link.spotifyId.isNotBlank() && link.kind in setOf(LinkKind.Album, LinkKind.Playlist)) {
        item(key = "local:${link.spotifyId}") { LocalFilesPanel(link, remote.importState, remote.onImport) }
    }
    remoteSongs(link.tracks, state, navigation, remote)
    remoteAlbums(link.albums, state, navigation, remote)
}

@Composable
private fun FailedLine(status: Int?, isLink: Boolean, onRetry: () -> Unit) {
    val permanent = status == HTTP_BAD_REQUEST || status == HTTP_NOT_FOUND
    StatusLine(
        stringResource(
            when {
                isLink && status == HTTP_BAD_REQUEST -> R.string.search_link_unsupported
                isLink && status == HTTP_NOT_FOUND -> R.string.search_link_empty
                else -> R.string.search_server_failed
            },
        ),
        onRetry = onRetry.takeUnless { permanent },
    )
}

internal fun LazyListScope.remoteSongs(
    songs: List<RemoteSong>,
    state: SearchUiState,
    navigation: SearchNavigation,
    remote: RemoteActions,
) {
    itemsIndexed(songs, key = { index, song -> "remote:${song.id}:$index" }) { _, song ->
        val libraryTrack = state.library?.findSong(song)
        val playing = state.playingStreamId?.let { StreamVideo.videoIdOf(song) == it } == true
        RemoteSongRow(
            modifier = Modifier.padding(horizontal = Spacing.screen),
            song = song,
            job = state.jobs[song.id],
            playing = playing,
            resolving = state.resolvingStreamId == song.id,
            onPlay = { remote.onPlay(song, songs) },
            onSimilar = { navigation.onSimilar(song.artist, song.title) },
            onDownload = { remote.onDownload(song) },
            libraryTrack = libraryTrack,
            isLiked = libraryTrack != null && libraryTrack.id in state.likedIds,
            isPlaying = playing && state.isPlaying,
            onToggleLike = remote.onToggleLike,
            onShowLyrics = remote.onShowLyrics,
        )
    }
}

private fun LazyListScope.remoteAlbums(
    albums: List<RemoteAlbum>,
    state: SearchUiState,
    navigation: SearchNavigation,
    remote: RemoteActions,
) {
    items(albums, key = { "remote-album:${it.id}" }) { album ->
        RemoteAlbumRow(
            modifier = Modifier.padding(horizontal = Spacing.screen),
            album = album,
            progress = state.requestedAlbums[album.id]?.let { ServerDownloadProgress.of(it, state.jobs) },
            onDownload = { remote.onDownloadAlbum(album) },
            onOpen = { if (album.url.isNotBlank()) navigation.onOpenLink(album.url) },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = Spacing.screen + Spacing.xs, end = Spacing.screen, top = Spacing.sm)
            .semantics { heading() },
    )
}

/** The server's state in words; [loading] adds the indicator, [onRetry] the way out. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StatusLine(text: String, onRetry: (() -> Unit)? = null, loading: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (loading) LoadingIndicator(Modifier.size(40.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (onRetry != null) TextButton(onClick = onRetry) { Text(stringResource(R.string.search_retry)) }
    }
}

private const val HTTP_BAD_REQUEST = 400
private const val HTTP_NOT_FOUND = 404

private val SearchFilter.label: Int
    get() = when (this) {
        SearchFilter.All -> R.string.search_all
        SearchFilter.Songs -> R.string.library_songs
        SearchFilter.Albums -> R.string.library_albums
        SearchFilter.Artists -> R.string.library_artists
        SearchFilter.Playlists -> R.string.library_playlists
    }

@PhonePreviews
@Composable
private fun SearchPreview() {
    DowntifyTheme {
        SearchScreen(
            query = "harbor",
            state = SearchUiState(
                query = "harbor",
                results = SearchResults(
                    albums = PreviewData.albums.take(1),
                    artists = PreviewData.artists.take(1),
                    songs = PreviewData.tracks.take(3),
                ),
            ),
            navigation = SearchNavigation(),
            onQueryChange = {},
            onFilterChange = {},
            onPlaySong = {},
        )
    }
}
