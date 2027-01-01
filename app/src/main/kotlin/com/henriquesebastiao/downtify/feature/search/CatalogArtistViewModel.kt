package com.henriquesebastiao.downtify.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.model.ArtistProfile
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.TextSearch
import com.henriquesebastiao.downtify.ui.navigation.CatalogArtistRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ArtistCatalog(
    val artist: RemoteArtist,
    val profile: ServerResult<ArtistProfile>? = null,
    val songs: ServerResult<List<RemoteSong>>? = null,
    val releases: ServerResult<List<RemoteAlbum>>? = null,
    val album: RemoteAlbum? = null,
    val tracks: ServerResult<List<RemoteSong>>? = null,
    val libraryId: String = "",
    val candidates: ServerResult<List<RemoteArtist>>? = null,
) {
    val details get() = (profile as? ServerResult.Ok)?.value
    val songList get() = (details?.topSongs.orEmpty() + (songs as? ServerResult.Ok)?.value.orEmpty())
        .distinctBy { it.id }
}

// Don't guess between artists who share a name or substitute the first fuzzy search hit.
internal fun List<RemoteArtist>.matchingCredit(name: String): RemoteArtist? {
    val exact = filter { it.name.equals(name, ignoreCase = true) }
    if (exact.isNotEmpty()) return exact.singleOrNull()
    val normalized = TextSearch.normalize(name)
    return singleOrNull { TextSearch.normalize(it.name) == normalized }
}

internal suspend fun CatalogRepository.resolveArtist(
    options: List<RemoteArtist>,
    name: String,
    recording: String,
): RemoteArtist? {
    options.matchingCredit(name)?.let { return it }
    if (recording.isBlank()) return null
    val namesakes = options.filter { TextSearch.normalize(it.name) == TextSearch.normalize(name) }
    if (namesakes.size < 2) return null
    val credit = creditedArtistId(name, recording)
    return namesakes.firstOrNull { it.id == (credit as? ServerResult.Ok)?.value }
}

@HiltViewModel
internal class CatalogArtistViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val catalog: CatalogRepository,
) : ViewModel() {
    private val route = savedState.get<String>("artistId")?.let {
        CatalogArtistRoute(name = "", libraryId = it)
    } ?: savedState.toRoute<CatalogArtistRoute>()
    private var initial = RemoteArtist(route.id, route.name, route.coverUrl)
    private var recording = route.songTitle
    private val current = MutableStateFlow(ArtistCatalog(initial, libraryId = route.libraryId))
    private val artist get() = current.value.artist
    val state = current.asStateFlow()
    private var trackJob: Job? = null

    init {
        if (initial.id.isNotBlank()) loadArtist(initial)
        else if (initial.name.isNotBlank()) resolveCredit()
    }

    // The library route contains a local id, never a provider id.
    fun resolveLibraryArtist(saved: Artist?) {
        if (initial.name.isNotBlank()) return
        if (saved == null) {
            current.update { it.copy(candidates = ServerResult.Ok(emptyList())) }
            return
        }
        initial = initial.copy(name = saved.name)
        recording = saved.tracks.firstOrNull()?.displayTitle.orEmpty()
        current.update { it.copy(artist = initial) }
        resolveCredit()
    }

    fun resolveCredit() {
        current.update { it.copy(candidates = null) }
        viewModelScope.launch {
            val result = catalog.artists(initial.name)
            val options = (result as? ServerResult.Ok)?.value.orEmpty()
            val match = catalog.resolveArtist(options, initial.name, recording)
            if (match == null) current.update { it.copy(candidates = result) } else loadArtist(match)
        }
    }

    private fun loadArtist(match: RemoteArtist) {
        current.update { it.copy(artist = match) }
        loadProfile()
        loadSongs()
        loadReleases()
    }

    // A missing biography or a failed provider request must not take down the other tabs.
    fun loadProfile() {
        current.update { it.copy(profile = null) }
        viewModelScope.launch {
            val result = catalog.profile(artist.id)
            val photo = (result as? ServerResult.Ok)?.value?.coverUrl.orEmpty()
            current.update {
                it.copy(profile = result, artist = it.artist.copy(coverUrl = it.artist.coverUrl.ifBlank { photo }))
            }
        }
    }

    fun loadSongs() {
        current.update { it.copy(songs = null) }
        viewModelScope.launch {
            val result = catalog.songsBy(artist)
            current.update { it.copy(songs = result) }
        }
    }

    fun loadReleases() {
        current.update { it.copy(releases = null) }
        viewModelScope.launch {
            val result = catalog.releases(artist.id)
            current.update { it.copy(releases = result) }
            val selected = savedState.get<String>("releaseId") ?: return@launch
            (result as? ServerResult.Ok)?.value?.firstOrNull { it.id == selected }?.let(::selectRelease)
        }
    }

    fun selectRelease(album: RemoteAlbum?) {
        trackJob?.cancel()
        savedState["releaseId"] = album?.id
        current.update { it.copy(album = album, tracks = null) }
        if (album == null) return
        trackJob = viewModelScope.launch {
            val result = catalog.tracksOn(album.id)
            current.update { if (it.album == album) it.copy(tracks = result) else it }
        }
    }
}
