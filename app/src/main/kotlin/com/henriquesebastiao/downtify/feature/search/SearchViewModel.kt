package com.henriquesebastiao.downtify.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.catalog.ServerQueueRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.CatalogLinks
import com.henriquesebastiao.downtify.core.model.LinkKind
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.ResolvedLink
import com.henriquesebastiao.downtify.core.model.ServerJob
import com.henriquesebastiao.downtify.core.model.StreamVideo
import com.henriquesebastiao.downtify.core.model.TextSearch
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.core.player.RemotePlayback
import com.henriquesebastiao.downtify.feature.player.LyricsState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.RemotePlaylist
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchFilter { All, Songs, Albums, Artists, Playlists }

data class SearchResults(
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val songs: List<Track> = emptyList(),
) {
    val isEmpty: Boolean get() = albums.isEmpty() && artists.isEmpty() && playlists.isEmpty() && songs.isEmpty()
}

/** The server's side of the search: its catalog, or what a pasted link points at. */
sealed interface ServerResults {
    /** Nothing asked yet (a blank or one-letter query). */
    data object Idle : ServerResults
    data object Loading : ServerResults
    data object Unreachable : ServerResults

    /** [status]: 400 an unsupported link, 404 nothing there, 502 the upstream failed. */
    data class Failed(val status: Int?) : ServerResults
    data class Found(val songs: List<RemoteSong>, val albums: List<RemoteAlbum>) : ServerResults
    data class Link(val link: ResolvedLink) : ServerResults
}

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.All,
    val results: SearchResults = SearchResults(),
    val currentTrackId: String? = null,
    val isPlaying: Boolean = false,
    val isLink: Boolean = false,
    val server: ServerResults = ServerResults.Idle,
    val playlistResults: ServerResult<List<RemotePlaylist>>? = ServerResult.Ok(emptyList()),
    val artistResults: ServerResult<List<RemoteArtist>>? = ServerResult.Ok(emptyList()),
    /** The server's download queue, by song id. */
    val jobs: Map<String, ServerJob> = emptyMap(),
    /** Albums asked for from here: their songs' ids. */
    val requestedAlbums: Map<String, List<String>> = emptyMap(),
    val submittingReleases: Set<String> = emptySet(),
    /** The video id of the stream playing now, for its row's pause button. Null while resolving. */
    val playingStreamId: String? = null,
    /** A stream whose server address is being resolved. */
    val resolvingStreamId: String? = null,
    /** The synced library, for matching downloaded songs back to tracks. */
    val library: LibrarySnapshot? = null,
    /** Liked library track ids. */
    val likedIds: Set<String> = emptySet(),
)

/** Show a saved artist once. A second artist with the same name keeps their own catalogue id. */
internal fun SearchResults.profileMatches(artistsFound: List<RemoteArtist>): Map<String, RemoteArtist> =
    artists.mapNotNull { artist ->
        artistsFound.firstOrNull { it.name.equals(artist.name, ignoreCase = true) }?.let { artist.id to it }
    }.toMap()

internal fun ServerResults.excludingSaved(library: LibrarySnapshot?): ServerResults {
    if (this !is ServerResults.Found || library == null || library.isEmpty) return this
    return copy(
        songs = songs.filter { library.findSong(it) == null },
        albums = albums.filterNot { album ->
            library.albums.any { it.title.equals(album.title, true) && it.artist.equals(album.artist, true) }
        },
    )
}

/** One-off messages for the snackbar. */
sealed interface SearchMessage {
    data class Queued(val title: String, val count: Int) : SearchMessage
    data object NoStream : SearchMessage
    data object RequestFailed : SearchMessage
    data object Unreachable : SearchMessage
}

/**
 * Searches the library on the phone and, alongside, the server's own search
 * (YouTube Music) — or resolves a pasted Spotify / YouTube Music link — for
 * music to play in full or have the server download.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val library: LibraryRepository,
    private val player: PlayerController,
    private val catalog: CatalogRepository,
    queue: ServerQueueRepository,
    private val remotePlayback: RemotePlayback,
) : ViewModel() {
    private val query = savedState.getStateFlow(KEY_QUERY, "")
    private val filter = savedState.getStateFlow(KEY_FILTER, SearchFilter.All.name)
    private val retries = MutableStateFlow(0)
    private val terms = combine(query.map { it.trim() }.distinctUntilChanged(), retries) { q, _ -> q }

    private val server = combine(terms, filter.map { it == SearchFilter.Playlists.name }.distinctUntilChanged()) { q, onlyLists ->
        q to onlyLists
    }.flatMapLatest { (q, onlyLists) ->
        flow {
            if (onlyLists && !CatalogLinks.isLink(q)) emit(q to ServerResults.Idle)
            else serverResults(q).collect { emit(q to it) }
        }
    }

    private val playlistResults = combine(terms, filter.map {
        it == SearchFilter.Playlists.name || it == SearchFilter.All.name
    }.distinctUntilChanged()) { q, visible -> if (visible) q else "" }.flatMapLatest { q ->
        flow<Pair<String, ServerResult<List<RemotePlaylist>>?>> {
            if (q.length < MIN_SERVER_QUERY || CatalogLinks.isLink(q)) {
                emit(q to ServerResult.Ok(emptyList()))
            } else {
                emit(q to null)
                delay(SERVER_DEBOUNCE_MS)
                emit(q to catalog.playlists(q))
            }
        }
    }

    private val artistResults = terms.flatMapLatest { q ->
        flow<Pair<String, ServerResult<List<RemoteArtist>>?>> {
            if (q.isBlank() || CatalogLinks.isLink(q)) {
                emit(q to ServerResult.Ok(emptyList()))
            } else {
                emit(q to null)
                delay(SERVER_DEBOUNCE_MS)
                emit(q to catalog.artists(q))
            }
        }
    }

    private val local = combine(
        query.debounce(DEBOUNCE_MS),
        filter,
        library.library,
        library.playlists,
    ) { q, f, snapshot, playlists ->
        val selected = SearchFilter.entries.firstOrNull { it.name == f } ?: SearchFilter.All
        val isLink = CatalogLinks.isLink(q)
        SearchUiState(
            query = q,
            filter = selected,
            results = if (q.isBlank() || isLink || snapshot == null) {
                SearchResults()
            } else {
                search(q, selected, snapshot, playlists)
            },
            isLink = isLink,
            library = snapshot,
        )
    }.flowOn(Dispatchers.Default)

    private val remote = combine(
        queue.jobs,
        catalog.requestedAlbums,
        player.nowPlaying,
        remotePlayback.resolvingId,
        library.likedIds.map { it.toSet() },
    ) { jobs, albums, playing, lookup, liked ->
        RemoteState(jobs, albums, playing.streamVideoId, lookup, playing.trackId, playing.isPlaying, liked)
    }

    private val matches = combine(local, server, artistResults, playlistResults) { local, server, artists, lists ->
        val q = local.query.trim()
        local.copy(
            server = if (q == server.first) server.second.excludingSaved(local.library) else ServerResults.Idle,
            playlistResults = lists.second.takeIf { q == lists.first },
            artistResults = artists.second.takeIf { q == artists.first },
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<SearchUiState> = combine(matches, remote) { matches, r ->
        matches.copy(
            jobs = r.jobs,
            requestedAlbums = r.albums,
            playingStreamId = r.playing,
            resolvingStreamId = r.lookup,
            currentTrackId = r.trackId,
            isPlaying = r.isPlaying,
            likedIds = r.likedIds,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SearchUiState())

    private data class RemoteState(
        val jobs: Map<String, ServerJob>,
        val albums: Map<String, List<String>>,
        val playing: String?,
        val lookup: String?,
        val trackId: String?,
        val isPlaying: Boolean,
        val likedIds: Set<String>,
    )

    /** The text field reads this directly (not debounced) so typing stays instant. */
    val queryText: StateFlow<String> = query

    fun onQueryChange(value: String) {
        savedState[KEY_QUERY] = value
    }

    fun onFilterChange(value: SearchFilter) {
        savedState[KEY_FILTER] = value.name
    }

    fun retry() {
        retries.update { it + 1 }
    }

    fun addToQueue(track: Track) = player.addToQueue(track)

    fun playSong(index: Int) {
        player.play(uiState.value.results.songs, index, PlaybackContext(PlaybackContextType.Songs, "", ""))
    }

    private val lyricsSheet = MutableStateFlow<LyricsState?>(null)
    val lyricsFor: StateFlow<LyricsState?> = lyricsSheet

    /** Lyrics of a downloaded song, shown in place instead of its download button. */
    fun showLyrics(track: Track) {
        lyricsSheet.value = LyricsState.Loading
        viewModelScope.launch { lyricsSheet.value = LyricsState.Loaded(track.id, library.lyrics(track.id)) }
    }

    fun hideLyrics() {
        lyricsSheet.value = null
    }

    private fun serverResults(q: String): Flow<ServerResults> = flow {
        val isLink = CatalogLinks.isLink(q)
        if (!isLink && q.length < MIN_SERVER_QUERY) {
            emit(ServerResults.Idle)
            return@flow
        }
        emit(ServerResults.Loading)
        delay(SERVER_DEBOUNCE_MS)
        val result = if (isLink) {
            catalog.resolve(q).map(ServerResults::Link)
        } else {
            catalog.search(q).map { ServerResults.Found(it.songs, it.albums) }
        }
        emit(result)
    }

    private inline fun <T> ServerResult<T>.map(transform: (T) -> ServerResults): ServerResults = when (this) {
        is ServerResult.Ok -> transform(value)
        ServerResult.Unreachable -> ServerResults.Unreachable
        is ServerResult.Failed -> ServerResults.Failed(status)
    }

    private fun search(
        q: String,
        filter: SearchFilter,
        snapshot: LibrarySnapshot,
        playlists: List<Playlist>,
    ): SearchResults {
        fun limit(kind: SearchFilter, all: Int) = when (filter) {
            SearchFilter.All -> all
            kind -> MAX_RESULTS
            else -> 0
        }
        val albums = snapshot.albums.asSequence().filter { TextSearch.matches(q, it.title, it.artist) }
            .take(limit(SearchFilter.Albums, ALL_SECTION)).toList()
        val artists = snapshot.artists.asSequence().filter { TextSearch.matches(q, it.name) }
            .take(limit(SearchFilter.Artists, ALL_SECTION)).toList()
        val lists = playlists.asSequence().filter { !it.liked && TextSearch.matches(q, it.title, it.name) }
            .take(limit(SearchFilter.Playlists, ALL_SECTION)).toList()
        val songs = snapshot.tracks.asSequence().filter { TextSearch.matches(q, it.displayTitle, it.artist, it.album) }
            .take(limit(SearchFilter.Songs, ALL_SONGS)).toList()
        return SearchResults(albums, artists, lists, songs)
    }

    private companion object {
        const val KEY_QUERY = "query"
        const val KEY_FILTER = "filter"
        const val DEBOUNCE_MS = 150L

        /** The server's search goes out to YouTube Music: wait for a pause in the typing. */
        const val SERVER_DEBOUNCE_MS = 600L
        const val MIN_SERVER_QUERY = 2
        const val STOP_TIMEOUT_MS = 5_000L
        const val ALL_SECTION = 3
        const val ALL_SONGS = 5
        const val MAX_RESULTS = 200
    }
}

// Keep playback requests and transfers alive when a fresh tab discards the search query.
// The Home entry owns this model for the lifetime of the signed-in graph.
@HiltViewModel
class SearchActionsViewModel @Inject constructor(
    private val player: PlayerController,
    private val remotePlayback: RemotePlayback,
    private val library: LibraryRepository,
    private val catalog: CatalogRepository,
) : ViewModel() {
    private val messageChannel = Channel<SearchMessage>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()
    val submitting = MutableStateFlow<Set<String>>(emptySet())
    val audioImport = MutableStateFlow(AudioImportState())

    /**
     * Plays [song] in full from the server, with the rest of [songs] queued
     * behind it; pauses when its stream is the one playing. The tapped song
     * starts at once, the rows after it resolve in the background.
     */
    fun playRemote(song: RemoteSong, songs: List<RemoteSong>) {
        val playing = player.nowPlaying.value.streamVideoId
        if (playing != null && StreamVideo.videoIdOf(song) == playing && player.state.value.isPlaying) {
            player.pause()
            return
        }
        val at = songs.indexOf(song).coerceAtLeast(0)
        viewModelScope.launch {
            val played = remotePlayback.play(songs, at, PlaybackContext(PlaybackContextType.Songs, "", ""))
            if (!played) messageChannel.send(SearchMessage.NoStream)
        }
    }

    fun toggleLike(track: Track) {
        viewModelScope.launch { library.setLiked(track.id, track.id !in library.likedIds.value) }
    }

    /** Everything a pasted link points at, in full first: listen before downloading. */
    fun playLink(link: ResolvedLink) {
        val tracks = link.tracks
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val played = remotePlayback.play(tracks, 0, PlaybackContext(PlaybackContextType.Songs, "", ""))
            if (!played) messageChannel.send(SearchMessage.NoStream)
        }
    }

    fun importAudio(selection: AudioSelection) {
        if (audioImport.value.busy) return
        viewModelScope.launch {
            importSelection(selection, catalog, audioImport)
            library.sync(refresh = true)
        }
    }

    fun download(song: RemoteSong) = request(song.title, 1) { catalog.download(listOf(song)) }

    suspend fun playlistStats(id: String) =
        (catalog.playlistStats(id) as? ServerResult.Ok)?.value

    fun downloadPlaylist(list: RemotePlaylist) {
        if (list.url in submitting.value) return
        submitting.value += list.url
        viewModelScope.launch {
            try {
                when (val found = catalog.resolve(list.url)) {
                    is ServerResult.Ok -> {
                        val link = found.value
                        if (link.kind != LinkKind.Playlist || link.tracks.isEmpty()) {
                            messageChannel.send(SearchMessage.RequestFailed)
                        } else {
                            queueLink(link)
                        }
                    }
                    ServerResult.Unreachable -> messageChannel.send(SearchMessage.Unreachable)
                    is ServerResult.Failed -> messageChannel.send(SearchMessage.RequestFailed)
                }
            } finally {
                submitting.value -= list.url
            }
        }
    }

    fun downloadAlbum(album: RemoteAlbum) = request(album.title, 0) { catalog.downloadAlbum(album) }

    fun downloadRelease(album: RemoteAlbum, missing: List<RemoteSong>) {
        if (album.id in submitting.value || missing.isEmpty()) return
        submitting.value += album.id
        request(album.title, missing.size) {
            try {
                catalog.download(missing)
            } finally {
                submitting.value -= album.id
            }
        }
    }

    /** Everything a pasted link points at; a playlist stays a playlist on the server. */
    fun downloadLink(link: ResolvedLink) {
        if (link.url in submitting.value) return
        submitting.value += link.url
        viewModelScope.launch {
            try { queueLink(link) } finally { submitting.value -= link.url }
        }
    }

    private suspend fun queueLink(link: ResolvedLink) {
        val result = catalog.download(link.tracks, playlistUrl = link.url.takeIf { link.kind == LinkKind.Playlist })
        report(link.name, link.tracks.size, result)
    }

    private fun request(title: String, count: Int, block: suspend () -> ServerResult<Unit>) {
        viewModelScope.launch { report(title, count, block()) }
    }

    private suspend fun report(title: String, count: Int, result: ServerResult<Unit>) {
        messageChannel.send(when (result) {
            is ServerResult.Ok -> SearchMessage.Queued(title, count)
            ServerResult.Unreachable -> SearchMessage.Unreachable
            is ServerResult.Failed -> SearchMessage.RequestFailed
        })
    }
}
