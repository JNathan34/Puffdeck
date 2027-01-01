package com.henriquesebastiao.downtify.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.discover.Chart
import com.henriquesebastiao.downtify.core.data.discover.DiscoverRepository
import com.henriquesebastiao.downtify.core.data.podcasts.PodcastsRepository
import com.henriquesebastiao.downtify.core.data.library.RecentsRepository
import com.henriquesebastiao.downtify.core.model.PodcastShow
import com.henriquesebastiao.downtify.core.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import com.henriquesebastiao.downtify.core.data.library.SyncStatus
import com.henriquesebastiao.downtify.core.data.session.ConnectionState
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.data.sync.SyncCoordinator
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.RecentContext
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class ServerStatus { Streaming, Syncing, Unreachable, DifferentServer }

data class HomeUiState(
    val loading: Boolean = true,
    val serverName: String = "",
    val status: ServerStatus = ServerStatus.Streaming,
    val recentPlaylists: List<Playlist> = emptyList(),
    val playlistTiles: Map<String, List<String>> = emptyMap(),
    val weekly: List<Track> = emptyList(),
    val seeds: List<Track> = emptyList(),
    val chart: Chart = Chart(),
    val shows: List<PodcastShow> = emptyList(),
    /** Only playback from the active account belongs in Jump back in. */
    val jumpBackIn: List<RecentContext> = emptyList(),
    val recentlyAdded: List<Album> = emptyList(),
    val favoritePlaylists: List<Playlist> = emptyList(),
    val music: List<Album> = emptyList(),
    val books: List<Album> = emptyList(),
    val bookPlaylists: List<Playlist> = emptyList(),
    val refreshing: Boolean = false,
    val libraryEmpty: Boolean = false,
    /** What the server can do (`capabilities`): the shortcuts in the header. */
    val showDiscover: Boolean = false,
    val showPodcasts: Boolean = false,
)

private fun String.isBookLabel() = trim().equals("Audiobooks", true) || trim().equals("Audiobook", true)

// Downtify exposes albums and paths, but no distinct audiobook media type.
internal fun Album.isAudiobook() = tracks.any { track ->
    track.file.endsWith(".m4b", ignoreCase = true) ||
        (track.file.contains("audiobook", ignoreCase = true) &&
            track.file.replace('\\', '/').split('/').dropLast(1).any { it.isBookLabel() })
}

internal fun recentPicks(
    songs: List<Track>,
    playlists: List<Playlist>,
    contexts: List<RecentContext>,
): List<RecentContext> {
    val available = playlists.filterNot { it.liked || it.title.substringBeforeLast(".m3u").isBookLabel() }
        .associateBy { it.name }
    val picks = contexts.asSequence().filter { it.type == PlaybackContextType.Playlist }
        .sortedByDescending { it.playedAt }.distinctBy { it.refId }
        .mapNotNull { recent ->
            val list = available[recent.refId] ?: return@mapNotNull null
            if (list.trackIds.isEmpty()) return@mapNotNull null
            recent.copy(title = list.title, coverTrackId = list.trackIds.first())
        }.take(2).toMutableList()
    songs.distinctBy { it.id }.take(4).forEach {
        picks.add(RecentContext(PlaybackContextType.Songs, it.id, it.displayTitle, it.id, 0))
    }
    return picks
}

private data class ListeningPicks(
    val owner: String? = null,
    val contexts: List<RecentContext> = emptyList(),
    val songs: List<String> = emptyList(),
    val weekly: List<String> = emptyList(),
)

private data class FeedKey(val owner: String?, val chart: Boolean, val podcasts: Boolean, val refresh: Int)
private data class Feed(val owner: String?, val chart: Chart = Chart(), val shows: List<PodcastShow> = emptyList())

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val player: PlayerController,
    history: ListeningHistory,
    recent: RecentsRepository,
    discover: DiscoverRepository,
    podcasts: PodcastsRepository,
    private val server: ServerRepository,
    private val sync: SyncCoordinator,
) : ViewModel() {

    private val refreshes = MutableStateFlow(0)

    // Metadata only. Start the two requests independently and keep local Home usable offline.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val feed = combine(server.session, server.serverInfo, server.connection, refreshes) { session, info, connection, refresh ->
        val online = session != null && connection != ConnectionState.DifferentServer && connection != ConnectionState.Unreachable
        FeedKey(session?.accountOwner, online && info?.capabilities?.discover == true,
            online && info?.capabilities?.podcasts == true, refresh)
    }.distinctUntilChanged().flatMapLatest { key ->
        val chart = flow {
            emit(Chart())
            if (key.chart) (discover.chart() as? ServerResult.Ok)?.let { emit(it.value) }
        }
        val shows = flow {
            emit(emptyList<PodcastShow>())
            if (key.podcasts) (podcasts.shows() as? ServerResult.Ok)?.let { emit(it.value.distinctBy { show -> show.id }.take(12)) }
        }
        combine(chart, shows) { music, series -> Feed(key.owner, music, series) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(300_000L, replayExpirationMillis = 0), Feed(null))

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val listens = combine(server.session, refreshes) { session, refresh -> session?.accountOwner to refresh }
        .distinctUntilChanged().flatMapLatest { (owner, _) ->
            if (owner == null) return@flatMapLatest flowOf(ListeningPicks())
            combine(recent.recents(limit = 24, owner = owner), history.reports(owner, 7).map { report ->
                history.recentSongs(owner) to report.topTracks.map { it.trackId }
            }) { contexts, (songs, weekly) -> ListeningPicks(owner, contexts, songs, weekly) }
        }.onStart { emit(ListeningPicks()) }

    val uiState: StateFlow<HomeUiState> = combine(
        combine(library.library, library.playlists, ::Pair),
        listens,
        feed,
        library.syncStatus,
        combine(server.connection, server.session, server.serverInfo, ::Triple),
    ) { (snapshot, playlists), listening, remote, syncStatus, (connection, session, info) ->
        val newest = snapshot?.albums.orEmpty().sortedByDescending { it.added }
        val (books, music) = newest.partition { it.isAudiobook() }
        val owner = session?.accountOwner
        val personal = listening.takeIf { owner != null && it.owner == owner } ?: ListeningPicks()
        val bookIds = books.mapTo(hashSetOf()) { it.id }
        fun musicTrack(id: String) = snapshot?.byId?.get(id)?.takeUnless {
            it.albumId in bookIds || it.file.endsWith(".m4b", ignoreCase = true)
        }
        val latest = personal.songs.mapNotNull(::musicTrack)
        val picks = recentPicks(latest, playlists, personal.contexts)
        val listIds = picks.filter { it.type == PlaybackContextType.Playlist }.map { it.refId }.toSet()
        val recentLists = playlists.filter { it.name in listIds }
        val favoriteLists = playlists.filter { it.favorite && !it.liked }.sortedBy { it.title.lowercase() }
        val bookLists = playlists.filter { !it.liked && it.title.substringBeforeLast(".m3u").isBookLabel() }
        val extras = remote.takeIf { it.owner == owner && owner != null }
        HomeUiState(
            loading = snapshot == null,
            serverName = session?.serverName.orEmpty().ifBlank { session?.baseUrl?.substringAfter("://").orEmpty() },
            status = when {
                connection == ConnectionState.DifferentServer -> ServerStatus.DifferentServer
                syncStatus == SyncStatus.Syncing -> ServerStatus.Syncing
                connection == ConnectionState.Unreachable || syncStatus is SyncStatus.Failed -> ServerStatus.Unreachable
                else -> ServerStatus.Streaming
            },
            jumpBackIn = picks,
            recentPlaylists = recentLists,
            playlistTiles = (recentLists + favoriteLists + bookLists).distinctBy { it.name }.associate { list ->
                list.name to com.henriquesebastiao.downtify.ui.common.mosaicIds(
                    list, list.trackIds.asSequence().mapNotNull { snapshot?.byId?.get(it) },
                )
            },
            weekly = personal.weekly.mapNotNull(::musicTrack),
            seeds = (latest.asSequence() + music.asSequence().mapNotNull { it.tracks.firstOrNull() })
                .filter { it.displayArtist.isNotBlank() }.distinctBy { it.displayArtist.lowercase() }.take(12).toList(),
            chart = extras?.chart ?: Chart(),
            shows = extras?.shows.orEmpty(),
            music = music,
            books = books,
            bookPlaylists = bookLists,
            recentlyAdded = newest.take(RECENTLY_ADDED_SIZE),
            favoritePlaylists = favoriteLists,
            refreshing = syncStatus == SyncStatus.Syncing,
            libraryEmpty = snapshot?.isEmpty == true,
            showDiscover = info?.capabilities?.discover == true,
            showPodcasts = info?.capabilities?.podcasts == true,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS, replayExpirationMillis = 0), HomeUiState())

    fun playPick(id: String) {
        val snapshot = library.library.value ?: return
        val songs = uiState.value.jumpBackIn.filter { it.type == PlaybackContextType.Songs }
            .mapNotNull { snapshot.byId[it.refId] }
        val index = songs.indexOfFirst { it.id == id }
        if (index >= 0) player.play(songs, index, PlaybackContext(PlaybackContextType.Songs, "", ""))
    }

    fun playWeekly(track: Track) {
        val songs = uiState.value.weekly
        val index = songs.indexOfFirst { it.id == track.id }
        if (index >= 0) player.play(songs, index, PlaybackContext(PlaybackContextType.Songs, "", ""))
    }

    /** Pull to refresh also updates the chart, podcasts and seven-day window. */
    fun refresh() {
        refreshes.update { it + 1 }
        sync.requestSync(refresh = true)
    }

    private companion object {
        const val RECENTLY_ADDED_SIZE = 12
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
