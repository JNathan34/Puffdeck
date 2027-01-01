package com.henriquesebastiao.downtify.feature.search

import com.henriquesebastiao.downtify.ui.ScreenSnackbarHost
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.designsystem.theme.ListStyle
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.ServerJobStatus
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.common.CoverItem
import com.henriquesebastiao.downtify.ui.common.plusBottomBars

@Composable
internal fun CatalogArtistPage(
    search: SearchUiState,
    navigation: SearchNavigation,
    remote: RemoteActions,
    snackbar: SnackbarHostState,
    modifier: Modifier,
    viewModel: CatalogArtistViewModel = hiltViewModel(),
) {
    val catalog by viewModel.state.collectAsStateWithLifecycle()
    val local = search.library?.artistsById?.get(catalog.libraryId)
    LaunchedEffect(local?.id, search.library != null) {
        if (search.library != null && catalog.artist.name.isBlank()) viewModel.resolveLibraryArtist(local)
    }
    CatalogArtistScreen(
        catalog, search, navigation, remote, snackbar, modifier,
        selectRelease = viewModel::selectRelease,
        retrySongs = viewModel::loadSongs,
        retryProfile = viewModel::loadProfile,
        retryReleases = viewModel::loadReleases,
        retryLookup = viewModel::resolveCredit,
    )
}

@Composable
internal fun CatalogArtistRow(artist: RemoteArtist, open: (RemoteArtist) -> Unit) {
    CoverItem(
        compact = true,
        title = artist.name,
        subtitle = stringResource(R.string.search_kind_artist),
        coverUrl = artist.coverUrl.ifBlank { null },
        round = true,
        placeholderIcon = DowntifyIcons.Artist,
        onClick = { open(artist) },
        modifier = Modifier.padding(horizontal = Spacing.screen),
    )
}

private enum class ArtistTab(val label: Int) {
    Releases(R.string.catalog_releases), Songs(R.string.artist_songs), Related(R.string.catalog_related)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogArtistScreen(
    catalog: ArtistCatalog,
    search: SearchUiState,
    navigation: SearchNavigation,
    remote: RemoteActions,
    snackbar: SnackbarHostState,
    modifier: Modifier = Modifier,
    selectRelease: (RemoteAlbum?) -> Unit,
    retrySongs: () -> Unit,
    retryProfile: () -> Unit,
    retryReleases: () -> Unit,
    retryLookup: () -> Unit = {},
) {
    val artist = catalog.artist
    val album = catalog.album
    val saved = remember(search.library, artist, catalog.libraryId) {
        search.library?.artistsById?.get(catalog.libraryId)
            ?: search.library?.artists?.firstOrNull { it.name.equals(artist.name, ignoreCase = true) }
    }
    var tab by rememberSaveable { mutableStateOf(ArtistTab.Releases) }
    val list = rememberLazyListState()
    val tracks = rememberLazyListState()
    val songs = remember(catalog.profile, catalog.songs) { catalog.songList }
    // RemotePlayback resolves every queued song up front. Avoid hundreds of requests for a discography.
    val artistActions = remote.copy(onPlay = { song, rows ->
        val start = rows.indexOf(song).coerceAtLeast(0)
        remote.onPlay(song, rows.subList(start, minOf(start + 10, rows.size)))
    })
    BackHandler(enabled = album != null) { selectRelease(null) }
    SoundScaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageHeader(
                title = if (album != null) artist.name else stringResource(R.string.search_kind_artist),
                onBack = { if (album == null) navigation.onBack() else selectRelease(null) },
            )
        },
        snackbarHost = { ScreenSnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            state = if (album == null) list else tracks,
            contentPadding = PaddingValues(bottom = Spacing.xl).plusBottomBars(),
            verticalArrangement = Arrangement.spacedBy(ListStyle.Separated.gap),
        ) {
            item(key = album?.let { "release:${it.id}" } ?: "artist") {
                ArtistHeading(artist, album, catalog.details?.bio.orEmpty(), saved?.id, navigation)
            }
            if (artist.id.isBlank()) {
                when (val matches = catalog.candidates) {
                    null -> item { StatusLine(stringResource(R.string.catalog_finding_artists), loading = true) }
                    is ServerResult.Ok -> {
                        item {
                            StatusLine(stringResource(
                                if (matches.value.isEmpty()) R.string.catalog_no_artist else R.string.catalog_choose_artist,
                            ))
                        }
                        items(matches.value, key = { "candidate:${it.id}" }) {
                            CatalogArtistRow(it, navigation.onCatalogArtist)
                        }
                    }
                    else -> item { StatusLine(stringResource(R.string.catalog_artist_error), onRetry = retryLookup) }
                }
                return@LazyColumn
            }
            if (album != null) {
                sectionStatus(catalog.tracks, retry = { selectRelease(album) })
                val rows = (catalog.tracks as? ServerResult.Ok)?.value.orEmpty()
                if (rows.isNotEmpty()) item {
                    val missing = remember(rows, search.library, search.jobs) {
                        rows.distinctBy { it.id }.filter { song ->
                            val status = search.jobs[song.id]?.status
                            search.library?.findSong(song) == null &&
                                (status == null || status == ServerJobStatus.Error)
                        }
                    }
                    val savedCount = remember(rows, search.library) {
                        rows.count { search.library?.findSong(it) != null }
                    }
                    Column(Modifier.padding(horizontal = Spacing.screen), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("$savedCount of ${rows.size} tracks on the server", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (missing.isNotEmpty()) {
                            Button(onClick = { remote.onDownloadTracks(album, missing) }, modifier = Modifier.fillMaxWidth(),
                                enabled = album.id !in search.submittingReleases) {
                                Text(if (album.id in search.submittingReleases) "Adding to queue…"
                                    else if (missing.size == rows.size) stringResource(R.string.search_link_download)
                                    else "Download missing tracks (${missing.size})")
                            }
                        }
                    }
                }
                remoteSongs(rows, search, navigation, remote)
                return@LazyColumn
            }
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.background) {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.xs),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(ArtistTab.entries) { option ->
                            SearchPill(stringResource(option.label), tab == option) {
                                if (tab != option) {
                                    list.requestScrollToItem(0)
                                    tab = option
                                }
                            }
                        }
                    }
                }
            }
            when (tab) {
                ArtistTab.Songs -> {
                    remoteSongs(songs, search, navigation, artistActions)
                    sectionStatus(catalog.songs, retrySongs, hasOtherRows = songs.isNotEmpty() || catalog.profile == null)
                }
                ArtistTab.Releases -> {
                    sectionStatus(catalog.releases, retryReleases)
                    val releases = (catalog.releases as? ServerResult.Ok)?.value.orEmpty()
                    if (releases.isNotEmpty()) item {
                        Text(if (releases.size == 1) "1 release" else "${releases.size} releases",
                            modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(releases, key = { "album:${it.id}" }) { release ->
                        CoverItem(
                            modifier = Modifier.padding(horizontal = Spacing.screen),
                            compact = true,
                            title = release.title,
                            subtitle = listOfNotNull(release.description.takeIf { it.isNotBlank() },
                                saved?.albums?.firstOrNull { it.title.equals(release.title, true) }
                                    ?.let { "${it.tracks.size} saved" }).joinToString(" · "),
                            coverUrl = release.coverUrl.ifBlank { null },
                            onClick = {
                                tracks.requestScrollToItem(0)
                                selectRelease(release)
                            },
                        )
                    }
                }
                ArtistTab.Related -> {
                    val related = catalog.details?.related.orEmpty().filterNot { it.id == artist.id }
                    sectionStatus(catalog.profile, retryProfile, hasOtherRows = related.isNotEmpty())
                    items(related, key = { "related:${it.id}" }) { CatalogArtistRow(it, navigation.onCatalogArtist) }
                }
            }
        }
    }
}

private fun LazyListScope.sectionStatus(
    result: ServerResult<*>?,
    retry: () -> Unit,
    hasOtherRows: Boolean = false,
) {
    when (result) {
        null -> item { StatusLine(stringResource(R.string.catalog_load), loading = true) }
        is ServerResult.Ok -> if (!hasOtherRows && (result.value as? List<*>).isNullOrEmpty()) {
            item { StatusLine(stringResource(R.string.catalog_empty)) }
        }
        else -> item { StatusLine(stringResource(R.string.catalog_failed), onRetry = retry) }
    }
}

private val RemoteAlbum.description get() =
    listOf(releaseType, year).filter { it.isNotBlank() }.joinToString(" \u00b7 ")

@Composable
private fun ArtistHeading(
    artist: RemoteArtist,
    album: RemoteAlbum?,
    bio: String,
    savedId: String?,
    navigation: SearchNavigation,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            Artwork(
                url = (album?.coverUrl ?: artist.coverUrl).ifBlank { null },
                contentDescription = null,
                modifier = Modifier.size(100.dp),
                shape = if (album == null) CircleShape else RoundedCornerShape(20.dp),
                placeholderIcon = if (album == null) DowntifyIcons.Artist else DowntifyIcons.Album,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    album?.title ?: artist.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (album != null) {
                    Text(album.description, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                } else if (savedId != null) {
                    TextButton(onClick = { navigation.onArtist(savedId) }, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.catalog_saved))
                    }
                }
            }
        }
        if (album == null && bio.isNotBlank()) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            Text(
                bio,
                modifier = Modifier.clickable { expanded = !expanded },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
