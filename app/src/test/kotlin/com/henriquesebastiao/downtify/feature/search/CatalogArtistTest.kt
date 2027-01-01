package com.henriquesebastiao.downtify.feature.search

import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingStream
import com.henriquesebastiao.downtify.feature.player.NowPlayingActions
import com.henriquesebastiao.downtify.feature.player.NowPlayingScreen
import com.henriquesebastiao.downtify.ui.navigation.CatalogArtistRoute
import com.henriquesebastiao.downtify.ui.navigation.ArtistRoute
import com.henriquesebastiao.downtify.ui.navigation.HomeRoute
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.data.ServerResult.Ok
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.model.*
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalMaterial3Api::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class CatalogArtistTest {
    @get:Rule val compose = createComposeRule()
    private val artist = RemoteArtist("101", "Nora Vale", "")
    private val other = RemoteArtist("202", "Nora Blue", "")
    private val release = RemoteAlbum("303", "Tidal Stories", artist.name, "", "2026", "url", "Album")
    private fun song(title: String) = RemoteSong(
        title, title, listOf(artist.name), release.title, "", 210, "", CatalogSource.Other, "", "2026", "{}",
    )

    @Test
    fun nowPlayingOpensCatalogueThroughTypedNavigation() {
        val repository = mockk<CatalogRepository>()
        val playing = PlayingStream("id", "Deep Cut", artist.name, "", "{}")
        coEvery { repository.artists(artist.name) } returns Ok(listOf(artist.copy(id = "404"), artist))
        coEvery { repository.creditedArtistId(artist.name, playing.title) } returns Ok(artist.id)
        coEvery { repository.profile(artist.id) } returns Ok(ArtistProfile("On tour", emptyList(), emptyList()))
        coEvery { repository.songsBy(artist) } returns Ok(listOf(song("Seabird")))
        coEvery { repository.releases(artist.id) } returns Ok(listOf(release))

        compose.setContent {
            DowntifyTheme(groove = true) {
                val controller = rememberNavController()
                NavHost(controller, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        NowPlayingScreen(
                            PlayerState(stream = playing, isPlaying = true), false,
                            NowPlayingActions(onGoToArtist = { credit ->
                                controller.navigate(
                                    CatalogArtistRoute(
                                        credit.catalogId, credit.name,
                                        libraryId = credit.libraryId, songTitle = credit.songTitle,
                                    ),
                                )
                            }),
                        )
                    }
                    composable<CatalogArtistRoute> {
                        val artistModel = viewModel { CatalogArtistViewModel(createSavedStateHandle(), repository) }
                        CatalogArtistPage(
                            SearchUiState(), SearchNavigation(), RemoteActions(), remember { SnackbarHostState() },
                            Modifier, artistModel,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(artist.name).performClick()
        compose.onNodeWithText(release.title).assertIsDisplayed()
        compose.onNodeWithText("Songs").performClick()
        compose.onNodeWithText("Seabird").assertIsDisplayed()
        compose.onNodeWithText("Releases").performClick()
        compose.onNodeWithText(release.title).assertIsDisplayed()
        coVerify(exactly = 1) { repository.artists(artist.name) }
    }

    @Test
    fun libraryRouteShowsUnsavedReleasesAndOnlyOffersMissingTracks() {
        val library = LibrarySnapshot(PreviewData.tracks)
        val saved = library.artists.single { it.name == artist.name }
        val already = saved.tracks.first()
        val single = release.copy(id = "304", title = "Out at Sea", releaseType = "Single")
        val repository = mockk<CatalogRepository>()
        coEvery { repository.artists(artist.name) } returns Ok(listOf(artist))
        coEvery { repository.profile(artist.id) } returns Ok(ArtistProfile("", emptyList(), emptyList()))
        coEvery { repository.songsBy(artist) } returns Ok(emptyList())
        coEvery { repository.releases(artist.id) } returns Ok(listOf(single, release))
        coEvery { repository.tracksOn(single.id) } returns Ok(listOf(song(already.displayTitle), song("Unheard")))
        var requested = emptyList<RemoteSong>()
        compose.setContent {
            DowntifyTheme(groove = true) {
                val controller = rememberNavController()
                NavHost(controller, startDestination = ArtistRoute(saved.id)) {
                    composable<ArtistRoute> {
                        val model = viewModel { CatalogArtistViewModel(createSavedStateHandle(), repository) }
                        CatalogArtistPage(
                            SearchUiState(library = library), SearchNavigation(),
                            RemoteActions(onDownloadTracks = { _, rows -> requested = rows }),
                            remember { SnackbarHostState() }, Modifier, model,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("2 releases").assertIsDisplayed()
        compose.onNodeWithText("View in your library").assertIsDisplayed()
        screenshot("release-list")
        compose.onNodeWithText(single.title).performClick()
        compose.onNodeWithText("1 of 2 tracks on the server").assertIsDisplayed()
        assertEquals(emptyList<RemoteSong>(), requested)
        screenshot("release-songs")
        compose.onNodeWithText("Download missing tracks (1)").performClick()
        assertEquals(listOf(song("Unheard")), requested)
    }

    @Test
    fun nameLookupIgnoresCaseAndDoesNotGuessBetweenNamesakes() {
        assertEquals(artist, listOf(other, artist).matchingCredit("nora vale"))
        assertEquals(null, listOf(other, artist).matchingCredit("Nora"))
        assertEquals(null, listOf(artist, artist.copy(id = "404")).matchingCredit(artist.name))
    }

    @Test
    fun artistOutsideLibraryOpensBeforeSongSearchFinishes() {
        var opened: RemoteArtist? = null
        val state = SearchUiState(
            query = artist.name, server = ServerResults.Loading, artistResults = Ok(listOf(artist)),
        )
        showSearch(state) { opened = it }
        val local = compose.onNodeWithText("In your library").fetchSemanticsNode().boundsInRoot
        val outside = compose.onNodeWithText("Not in your library yet").fetchSemanticsNode().boundsInRoot
        check(local.bottom <= outside.top)
        compose.onNode(hasText(artist.name) and hasText("Artist")).performClick()
        assertEquals(artist, opened)
    }

    @Test
    fun savedArtistIsShownOnceAndArtistsFilterHidesOtherTypes() {
        var opened: RemoteArtist? = null
        val library = LibrarySnapshot(PreviewData.tracks)
        val local = library.artists.single { it.name == artist.name }
        val found = ServerResults.Found(listOf(song("Cassette Weather"), song("Dunes")), listOf(release))
        assertEquals(listOf(song("Dunes")), (found.excludingSaved(library) as ServerResults.Found).songs)
        showSearch(
            SearchUiState(
                query = "Nora", filter = SearchFilter.Artists, results = SearchResults(artists = listOf(local)),
                library = library, server = found, artistResults = Ok(listOf(artist, other)),
            ),
        ) { opened = it }
        compose.onNodeWithText("Dunes").assertDoesNotExist()
        compose.onNodeWithText(release.title).assertDoesNotExist()
        compose.onNodeWithText(artist.name).performClick()
        assertEquals(artist, opened)
        compose.onNodeWithText(other.name).performClick()
        assertEquals(other, opened)
        screenshot("artist40-search")
    }

    private fun showSearch(state: SearchUiState, open: (RemoteArtist) -> Unit) {
        compose.setContent {
            DowntifyTheme(groove = true) {
                SearchScreen(state.query, state, SearchNavigation(onCatalogArtist = open), {}, {}, {})
            }
        }
    }

    @Test
    fun profileCombinesTopSongsAndCatalogueAndOpensFullRelease() {
        var opened: RemoteArtist? = null
        var played: RemoteSong? = null
        var catalog by mutableStateOf(ArtistCatalog(
            artist,
            profile = Ok(ArtistProfile(
                "Nora Vale is a singer and songwriter from the coast of North Wales.",
                listOf(song("Moonrise")), listOf(other),
            )),
            songs = Ok(listOf(song("Moonrise"), song("Bluff"), song("Driftwood"), song("Tide pools"))),
            releases = Ok(listOf(release)),
        ))
        compose.setContent {
            DowntifyTheme(groove = true) {
                CatalogArtistScreen(
                    catalog, SearchUiState(), SearchNavigation(onCatalogArtist = { opened = it }),
                    RemoteActions(onPlay = { song, _ -> played = song }), remember { SnackbarHostState() },
                    selectRelease = { catalog = catalog.copy(album = it, tracks = Ok(listOf(song("Deep cut")))) },
                    retryProfile = {}, retryReleases = {}, retrySongs = {},
                )
            }
        }
        compose.onNodeWithText("Songs").performClick()
        compose.onNodeWithText("Moonrise").performClick()
        assertEquals(song("Moonrise"), played)
        compose.onNodeWithText("Bluff").assertExists()
        screenshot("artist40-profile")
        compose.onNodeWithText("Similar artists").performClick()
        compose.onNodeWithText(other.name).performClick()
        assertEquals(other, opened)
        compose.onNodeWithText("Releases").performClick()
        compose.onNodeWithText(release.title).performClick()
        compose.onNodeWithText("Deep cut").performClick()
        assertEquals(song("Deep cut"), played)
        compose.onNodeWithText("Moonrise").assertDoesNotExist()
        screenshot("artist40-album")
        compose.runOnIdle { catalog = catalog.copy(album = null) }
        compose.onNodeWithText("Releases").assertExists()
        compose.onNodeWithText(release.title).assertExists()
    }

    @Test
    fun songProviderFailureDoesNotHideArtists() {
        var opened: RemoteArtist? = null
        showSearch(SearchUiState(
            query = "Nora", server = ServerResults.Unreachable, artistResults = Ok(listOf(artist)),
        )) { opened = it }
        compose.onNodeWithText(artist.name).performClick()
        assertEquals(artist, opened)
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        compose.mainClock.advanceTimeBy(500)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
