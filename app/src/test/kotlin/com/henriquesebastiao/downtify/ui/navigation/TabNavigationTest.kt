package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.feature.home.HomeScreen
import com.henriquesebastiao.downtify.feature.home.HomeUiState
import com.henriquesebastiao.downtify.feature.library.LibraryNavigation
import com.henriquesebastiao.downtify.feature.library.LibraryScreen
import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import com.henriquesebastiao.downtify.feature.library.LibraryUiState
import com.henriquesebastiao.downtify.feature.search.SearchActionsViewModel
import com.henriquesebastiao.downtify.feature.search.SearchNavigation
import com.henriquesebastiao.downtify.feature.search.SearchScreen
import com.henriquesebastiao.downtify.feature.search.SearchUiState
import com.henriquesebastiao.downtify.ui.common.PreviewData
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h500dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class TabNavigationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var nav: NavHostController
    private val songs = List(40) { PreviewData.tracks.first().copy(id = "t$it", title = "Song $it") }
    private val albums = List(40) { PreviewData.albums.first().copy(id = "a$it", title = "Album $it") }
    private val home = HomeUiState(loading = false, favoritePlaylists = PreviewData.playlists,
        recentlyAdded = albums, music = albums, weekly = songs, seeds = songs)

    @Before fun launch() {
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                nav = rememberNavController()
                CoverMotionHost(nav) {
                    NavHost(nav, HomeRoute) {
                        homePage(nav) {
                            HomeScreen(home, { nav.navigate(PlaylistRoute(it.refId)) },
                                { nav.navigate(AlbumRoute(it)) }, {}, {})
                        }
                        coverPage<SearchRoute> { entry ->
                            val state = entry.savedStateHandle
                            val query by state.getStateFlow("query", "").collectAsState()
                            SearchScreen(query, SearchUiState(query = query), SearchNavigation(),
                                { state["query"] = it }, {}, {})
                        }
                        coverPage<LibraryRoute> { entry ->
                            val state = entry.savedStateHandle
                            val tab by state.getStateFlow("tab", LibraryTab.Songs).collectAsState()
                            LibraryScreen(LibraryUiState(loading = false, tab = tab, songs = songs, albums = albums),
                                LibraryNavigation(onAlbum = { nav.navigate(AlbumRoute(it)) }),
                                { state["tab"] = it }, {}, { _, _ -> })
                        }
                        coverPage<AlbumRoute> {}
                        coverPage<PlaylistRoute> {}
                    }
                }
            }
        }
    }

    private fun tab(tab: TopLevelDestination) {
        compose.runOnIdle { nav.navigateTopLevel(tab) }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnIdle { nav.popBackStack() }
        compose.waitForIdle()
    }

    @Test fun partiallyScrolledHomeReturnsToTopViaTabAndBack() {
        val first = compose.onNodeWithText("Favorite playlists")
        val top = first.getUnclippedBoundsInRoot().top
        repeat(2) { pass ->
            compose.onRoot().performTouchInput { swipeUp(startY = 340f, endY = 130f, durationMillis = 600) }
            first.assertIsNotDisplayed()
            tab(TopLevelDestination.Search)
            if (pass == 0) tab(TopLevelDestination.Home) else back()
            first.assertIsDisplayed().assertTopPositionInRootIsEqualTo(top)
        }
    }

    @Test fun detailBackKeepsPositionButNewVisitResetsHomeFilterAndList() {
        compose.onNodeWithText("Music").performClick()
        val album = compose.onNodeWithText("Album 0")
        compose.onRoot().performTouchInput { swipeUp(startY = 368f, endY = 116f, durationMillis = 600) }
        album.assertIsNotDisplayed()
        val target = compose.onNodeWithText("Album 6")
        val before = target.getUnclippedBoundsInRoot().top
        target.performClick()
        back()
        target.assertIsDisplayed().assertTopPositionInRootIsEqualTo(before)
        tab(TopLevelDestination.Library)
        tab(TopLevelDestination.Home)
        compose.onNodeWithText("All").assertIsSelected()
        compose.onNodeWithText("Music").performClick()
        album.assertIsDisplayed()
    }

    @Test fun switchingBackDuringTheTransitionResetsHomeToo() {
        compose.onNodeWithText("Music").performClick()
        compose.onNodeWithText("Music").assertIsSelected()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { nav.navigateTopLevel(TopLevelDestination.Search) }
        compose.mainClock.advanceTimeBy(80)
        compose.runOnUiThread { nav.navigateTopLevel(TopLevelDestination.Home) }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("All").assertIsSelected()
    }

    @Test fun carouselResetsWithTheRestOfHome() {
        val first = compose.onNodeWithText("Album 0")
        val left = first.getUnclippedBoundsInRoot().left
        val y = first.getUnclippedBoundsInRoot().top.value + 8
        compose.onRoot().performTouchInput { swipe(Offset(310f, y), Offset(48f, y), durationMillis = 280) }
        first.assertIsNotDisplayed()
        tab(TopLevelDestination.Library)
        tab(TopLevelDestination.Home)
        first.assertIsDisplayed().assertLeftPositionInRootIsEqualTo(left)
    }

    @Test fun pendingRequestSurvivesSearchExitAndIsNotSubmittedTwice() {
        val catalog = mockk<CatalogRepository>()
        val finish = CompletableDeferred<Unit>()
        val album = RemoteAlbum("release", "Example", "Artist", "", "", "", "")
        val tracks = listOf(mockk<RemoteSong>())
        coEvery { catalog.download(tracks) } coAnswers {
            finish.await()
            ServerResult.Ok(Unit)
        }
        val actions = SearchActionsViewModel(mockk(), mockk(), mockk(), catalog)
        tab(TopLevelDestination.Search)
        compose.runOnIdle {
            nav.getBackStackEntry<HomeRoute>().viewModelStore.put("actions", actions)
            actions.downloadRelease(album, tracks)
        }
        tab(TopLevelDestination.Library)
        tab(TopLevelDestination.Search)
        compose.runOnIdle {
            assertEquals(setOf(album.id), actions.submitting.value)
            actions.downloadRelease(album, tracks)
            finish.complete(Unit)
        }
        compose.waitUntil(5000) { actions.submitting.value.isEmpty() }
        coVerify(exactly = 1) { catalog.download(tracks) }
    }

    @Test fun freshTabsDiscardOldQueryLibraryScrollAndNestedDetails() {
        tab(TopLevelDestination.Search)
        compose.onNode(hasSetTextAction()).performTextInput("old query")
        compose.onNodeWithText("old query").assertIsDisplayed()
        tab(TopLevelDestination.Library)
        val first = compose.onNodeWithText("Song 0")
        compose.onRoot().performTouchInput { swipeUp(startY = 300f, endY = 40f, durationMillis = 600) }
        first.assertIsNotDisplayed()
        compose.onNodeWithText("Albums").performClick()
        compose.onNodeWithText("Album 0").performClick()
        tab(TopLevelDestination.Search)
        compose.onNode(hasSetTextAction()).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")),
        )
        tab(TopLevelDestination.Library)
        first.assertIsDisplayed()
        back()
        compose.onNodeWithText("Favorite playlists").assertIsDisplayed()
        compose.runOnIdle { assertNull(nav.previousBackStackEntry) }
    }
}
