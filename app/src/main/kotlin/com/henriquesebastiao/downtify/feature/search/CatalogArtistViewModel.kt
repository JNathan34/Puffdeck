package com.henriquesebastiao.downtify.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.model.ArtistProfile
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.RemoteSong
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
) {
    val details get() = (profile as? ServerResult.Ok)?.value
    val songList get() = (details?.topSongs.orEmpty() + (songs as? ServerResult.Ok)?.value.orEmpty())
        .distinctBy { it.id }
}

@HiltViewModel
internal class CatalogArtistViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val catalog: CatalogRepository,
) : ViewModel() {
    private val route = savedState.toRoute<CatalogArtistRoute>()
    private val artist = RemoteArtist(route.id, route.name, route.coverUrl)
    private val current = MutableStateFlow(ArtistCatalog(artist))
    val state = current.asStateFlow()
    private var trackJob: Job? = null

    init {
        loadProfile()
        loadSongs()
        loadReleases()
    }

    // A missing biography or a failed provider request must not take down the other tabs.
    fun loadProfile() {
        current.update { it.copy(profile = null) }
        viewModelScope.launch {
            val result = catalog.profile(artist.id)
            current.update { it.copy(profile = result) }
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
