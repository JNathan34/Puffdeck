package com.henriquesebastiao.downtify.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.library.SyncStatus
import com.henriquesebastiao.downtify.core.data.settings.LibraryLayout
import com.henriquesebastiao.downtify.core.data.settings.LibrarySort
import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import com.henriquesebastiao.downtify.core.data.settings.SettingsRepository
import com.henriquesebastiao.downtify.core.data.sync.SyncCoordinator
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistItem(val playlist: Playlist, val coverTrackId: String?, val tiles: List<String> = emptyList())

data class LibraryUiState(
    val loading: Boolean = true,
    val tab: LibraryTab = LibraryTab.Songs,
    val tabReady: Boolean = true,
    val order: List<LibraryTab> = LibraryTab.entries,
    val layout: LibraryLayout = LibraryLayout.List,
    val sort: LibrarySort = LibrarySort.RecentlyAdded,
    val sortDescending: Boolean = sort.descendingByDefault,
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val songs: List<Track> = emptyList(),
    val refreshing: Boolean = false,
    val currentTrackId: String? = null,
    val isPlaying: Boolean = false,
    val likedIds: Set<String> = emptySet(),
    val likedSongs: List<Track> = emptyList(),
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val sync: SyncCoordinator,
    private val player: PlayerController,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    internal val playlistEditor = PlaylistEditor(library, viewModelScope) { created ->
        if (created) selectTab(LibraryTab.Playlists)
        sync.requestSync(refresh = false)
    }

    // A selection belongs to this visit. A fresh navigation entry uses the
    // account preference, but Back from a detail page keeps the current tab.
    private val tab = savedState.getStateFlow<String?>(KEY_TAB, null)

    /** Only the catalog and sort order can change these sorted lists. */
    private val sorted = combine(
        library.library,
        settings.settings.map { it.librarySort to it.librarySortDescending }.distinctUntilChanged(),
    ) { snapshot, (sort, descending) ->
        snapshot to LibraryUiState(
            loading = snapshot == null,
            sort = sort,
            sortDescending = descending,
            albums = snapshot?.albums.orEmpty().sortedWith(albumOrder(sort, descending)),
            artists = snapshot?.artists.orEmpty().sortedWith(artistOrder(sort, descending)),
            songs = snapshot?.tracks.orEmpty().sortedWith(songOrder(sort, descending)),
        )
    }.flowOn(Dispatchers.Default)

    private val content = combine(
        sorted,
        library.playlists,
        library.likedIds,
        settings.settings.map { Triple(it.libraryLayout, it.libraryStart, it.libraryOrder) }.distinctUntilChanged(),
    ) { (snapshot, lists), playlists, liked, (layout, start, order) ->
        lists.copy(
            tab = start,
            order = order,
            layout = layout,
            playlists = playlistItems(snapshot, playlists),
            likedSongs = snapshot?.tracks(liked).orEmpty(),
            likedIds = liked.toSet(),
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<LibraryUiState> = combine(
        content,
        tab,
        library.syncStatus,
        player.nowPlaying,
    ) { content, tabName, syncStatus, playing ->
        content.copy(
            tab = LibraryTab.entries.firstOrNull { it.name == tabName } ?: content.tab,
            refreshing = syncStatus == SyncStatus.Syncing,
            currentTrackId = playing.trackId,
            isPlaying = playing.isPlaying,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState(tabReady = false))

    fun selectTab(value: LibraryTab) {
        savedState[KEY_TAB] = value.name
    }

    fun refresh() = sync.requestSync(refresh = true)
    fun checkImports() = sync.requestSync()

    fun playSong(tab: LibraryTab, index: Int) {
        // Both lists can be on screen during the transition. Play the list that was tapped.
        val state = uiState.value
        val liked = tab == LibraryTab.Liked
        val tracks = if (liked) state.likedSongs else state.songs
        val type = if (liked) PlaybackContextType.Liked else PlaybackContextType.Songs
        if (index in tracks.indices) player.play(tracks, index, PlaybackContext(type, "", ""))
    }

    private val music get() = checkNotNull(library.localMusic)
    internal val localStatus = kotlinx.coroutines.flow.MutableStateFlow("")
    internal val localBusy = kotlinx.coroutines.flow.MutableStateFlow(false)

    internal fun importTracks(files: List<android.net.Uri>) {
        if (files.isEmpty() || !localBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            var failed = 0
            try {
                val owner = music.owner()
                files.forEachIndexed { index, uri ->
                    localStatus.value = "Opening ${index + 1} of ${files.size}…"
                    try {
                        val track = music.add(uri, owner)
                        if (files.size == 1) playLocal(track)
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        failed++
                    }
                }
                localStatus.value = if (failed == 0) "Saved on this device" else "Couldn’t open $failed of ${files.size} files"
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                localStatus.value = "Sign in to add music"
            } finally {
                localBusy.value = false
            }
        }
    }

    internal fun removeLocal(track: Track) {
        if (!localBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                music.remove(track)
                localStatus.value = "Removed from Local Files"
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                localStatus.value = "Couldn’t remove the local copy"
            } finally {
                localBusy.value = false
            }
        }
    }

    internal fun upload(track: Track) {
        if (!localBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            localStatus.value = "Uploading ${track.displayTitle}…"
            try {
                val title = music.upload(track)
                localStatus.value = "$title saved to server"
                refresh()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                localStatus.value = "Upload failed. Check the server version, connection and audio format."
            } finally {
                localBusy.value = false
            }
        }
    }

    fun playLocal(track: Track) = player.play(listOf(track), 0,
        PlaybackContext(PlaybackContextType.Songs, "", "Local Files"))

    fun addToQueue(track: Track) = player.addToQueue(track)

    fun toggleLike(track: Track) {
        viewModelScope.launch { library.setLiked(track.id, track.id !in uiState.value.likedIds) }
    }

    // [descending] reverses the first key only: an artist's albums stay by year, an album's songs by number.
    private fun albumOrder(sort: LibrarySort, descending: Boolean): Comparator<Album> = when (sort) {
        LibrarySort.RecentlyAdded -> compareBy<Album> { it.added }.directed(descending)

        LibrarySort.Alphabetical ->
            compareBy<Album, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.directed(descending)

        LibrarySort.Artist -> compareBy<Album, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
            .directed(descending)
            .thenBy { it.year }
    }

    private fun artistOrder(sort: LibrarySort, descending: Boolean): Comparator<Artist> = when (sort) {
        LibrarySort.RecentlyAdded -> compareBy<Artist> { a -> a.tracks.maxOfOrNull { it.added } ?: 0 }
        else -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    }.directed(descending)

    private fun songOrder(sort: LibrarySort, descending: Boolean): Comparator<Track> = when (sort) {
        LibrarySort.RecentlyAdded -> compareBy<Track> { it.added }.directed(descending)

        LibrarySort.Alphabetical ->
            compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.displayTitle }.directed(descending)

        LibrarySort.Artist -> compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.albumArtist }
            .directed(descending)
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.album }
            .thenBy { it.trackNumber }
    }

    private fun <T> Comparator<T>.directed(descending: Boolean): Comparator<T> = if (descending) reversed() else this

    // The server also exposes likes as a playlist. The heart tab uses the ordered likes feed.
    private fun playlistItems(snapshot: LibrarySnapshot?, playlists: List<Playlist>): List<PlaylistItem> =
        playlists.filterNot { it.liked }.sortedByDescending { it.favorite }.map { playlist ->
            val cover = playlist.trackIds.firstOrNull { snapshot?.byId?.get(it)?.hasCover == true }
            val tiles = com.henriquesebastiao.downtify.ui.common.mosaicIds(playlist,
                playlist.trackIds.asSequence().mapNotNull { snapshot?.byId?.get(it) })
            PlaylistItem(playlist, cover, tiles)
        }

    private companion object {
        const val KEY_TAB = "tab"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
