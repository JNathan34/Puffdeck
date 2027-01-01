package com.henriquesebastiao.downtify.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    /** "Jump back in": only songs and albums this listener has played. */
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

internal fun topPicks(albums: List<Album>, counts: Map<String, Long>): List<RecentContext> {
    val played = counts.filterValues { it > 0L }
    if (played.isEmpty()) return emptyList()
    val topAlbums = albums.map { album -> album to album.tracks.sumOf { played[it.id] ?: 0L } }
        .filter { it.second > 0 }.sortedByDescending { it.second }.take(2).map { it.first }
    val tracks = albums.flatMap { it.tracks }.associateBy { it.id }
    val songs = played.entries.sortedByDescending { it.value }.mapNotNull { tracks[it.key] }.take(4)
    return buildList {
        topAlbums.forEach { add(RecentContext(PlaybackContextType.Album, it.id, it.title, it.coverTrackId, 0)) }
        songs.forEach { add(RecentContext(PlaybackContextType.Songs, it.id, it.displayTitle, it.id, 0)) }
    }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val player: PlayerController,
    history: ListeningHistory,
    server: ServerRepository,
    private val sync: SyncCoordinator,
) : ViewModel() {

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HomeUiState> = combine(
        combine(library.library, library.playlists, ::Pair),
        server.session.flatMapLatest { session ->
            val owner = session?.accountOwner
            val counts = if (owner == null) flowOf(emptyMap()) else history.counts(owner).onStart { emit(emptyMap()) }
            counts.map { owner to it }
        },
        library.syncStatus,
        combine(server.connection, server.session, server.serverInfo, ::Triple),
    ) { (snapshot, playlists), (owner, counts), syncStatus, (connection, session, info) ->
        val newest = snapshot?.albums.orEmpty().sortedByDescending { it.added }
        val (books, music) = newest.partition { it.isAudiobook() }
        HomeUiState(
            loading = snapshot == null,
            serverName = session?.serverName.orEmpty().ifBlank { session?.baseUrl?.substringAfter("://").orEmpty() },
            status = when {
                connection == ConnectionState.DifferentServer -> ServerStatus.DifferentServer
                syncStatus == SyncStatus.Syncing -> ServerStatus.Syncing
                connection == ConnectionState.Unreachable || syncStatus is SyncStatus.Failed -> ServerStatus.Unreachable
                else -> ServerStatus.Streaming
            },
            jumpBackIn = if (session?.accountOwner == owner) topPicks(music, counts) else emptyList(),
            music = music,
            books = books,
            bookPlaylists = playlists.filter { !it.liked && it.title.substringBeforeLast(".m3u").isBookLabel() },
            recentlyAdded = newest.take(RECENTLY_ADDED_SIZE),
            favoritePlaylists = playlists.filter { it.favorite && !it.liked }.sortedBy { it.title.lowercase() },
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

    /** Pull to refresh: the server rescans its folder, then the app syncs. */
    fun refresh() = sync.requestSync(refresh = true)

    private companion object {
        const val RECENTLY_ADDED_SIZE = 12
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
