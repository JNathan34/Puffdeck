package com.henriquesebastiao.downtify.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsNotEnabled
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.TrackActions
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

// A phone-sized screen: the lazy list only composes what fits.
@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class LibraryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun playlistProgressUpdatesInListAndGrid() {
        val playlist = com.henriquesebastiao.downtify.core.model.Playlist("Night Mix", false, "", emptyList(),
            importProgress = com.henriquesebastiao.downtify.core.model.PlaylistImport(382, 871, true))
        var state by mutableStateOf(LibraryUiState(loading = false, tab = LibraryTab.Playlists,
            playlists = listOf(PlaylistItem(playlist, null))))
        compose.setContent {
            DowntifyTheme { LibraryScreen(state, LibraryNavigation(), {}, {}, { _, _ -> }) }
        }
        compose.onNodeWithText("382 of 871 downloaded").assertIsDisplayed()
        state = state.copy(layout = com.henriquesebastiao.downtify.core.data.settings.LibraryLayout.Grid,
            playlists = listOf(PlaylistItem(playlist.copy(importProgress = playlist.importProgress!!.copy(downloaded = 383)), null)))
        compose.onNodeWithText("383 / 871 downloaded").assertIsDisplayed()
        val complete = playlist.copy(trackIds = List(145) { it.toString() },
            importProgress = com.henriquesebastiao.downtify.core.model.PlaylistImport(145, 145, true))
        state = state.copy(playlists = listOf(PlaylistItem(complete, null)))
        compose.onNodeWithText("145 songs").assertIsDisplayed()
        compose.onNodeWithText("145 / 145 downloaded").assertDoesNotExist()
    }

    private fun songsState() = LibraryUiState(
        loading = false,
        tab = LibraryTab.Songs,
        songs = PreviewData.tracks,
    )

    private fun swipePage(forward: Boolean) {
        compose.onRoot().performTouchInput {
            val start = Offset(width * .23f, center.y)
            val end = Offset(width * .83f, center.y)
            if (forward) swipe(end, start) else swipe(start, end)
        }
    }

    @Test
    fun repeatedSwipesCanInterruptThePreviousSnapInCustomOrder() {
        val order = listOf(LibraryTab.Playlists, LibraryTab.Liked, LibraryTab.Albums, LibraryTab.Artists, LibraryTab.Songs)
        var state by mutableStateOf(songsState().copy(tab = order.first(), order = order))
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(state, LibraryNavigation(), { state = state.copy(tab = it) },
                    { error("Unexpected refresh") }, { _, _ -> error("Unexpected play") })
            }
        }
        compose.onNodeWithText("Playlists").assertIsSelected()
        fun twice(forward: Boolean) {
            compose.mainClock.autoAdvance = false
            try {
                swipePage(forward)
                compose.mainClock.advanceTimeBy(48)
                swipePage(forward)
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.waitForIdle()
        }
        twice(true)
        compose.onNodeWithText("Albums").assertIsSelected()
        assertEquals(LibraryTab.Albums, state.tab)
        twice(false)
        compose.onNodeWithText("Playlists").assertIsSelected()
        swipePage(true)
        compose.onNodeWithContentDescription("Liked songs").assertIsSelected()
    }

    @Test
    fun swipeThroughAllSectionsAndBackWithoutPlayingOrQueuing() {
        var state by mutableStateOf(songsState().copy(likedSongs = PreviewData.tracks))
        val selected = mutableListOf<LibraryTab>()
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(state, LibraryNavigation(), {
                    selected += it
                    state = state.copy(tab = it)
                }, { error("Unexpected refresh") }, { _, _ -> error("Unexpected play") },
                    trackActions = TrackActions(onAddToQueue = { error("Unexpected queue") }))
            }
        }
        for (tab in LibraryTab.entries.drop(1)) {
            swipePage(true)
            if (tab == LibraryTab.Liked) compose.onNodeWithContentDescription("Liked songs").assertIsSelected()
            else compose.onNodeWithText(tab.name).assertIsSelected()
        }
        swipePage(true)
        for (tab in LibraryTab.entries.dropLast(1).reversed()) {
            swipePage(false)
            compose.onNodeWithText(tab.name).assertIsSelected()
        }
        compose.runOnIdle { assertEquals(LibraryTab.entries.drop(1) + LibraryTab.entries.dropLast(1).reversed(), selected) }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun preferredTabAndExternalSelectionsStayInStepWithSwipes() {
        var state by mutableStateOf(songsState().copy(tab = LibraryTab.Artists))
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(state, LibraryNavigation(), { state = state.copy(tab = it) }, {}, { _, _ -> })
            }
        }
        compose.onNodeWithText("Artists").assertIsSelected()
        swipePage(true)
        compose.onNodeWithText("Playlists").assertIsSelected().assertIsDisplayed()
        compose.runOnIdle { state = state.copy(tab = LibraryTab.Songs) }
        compose.onNodeWithText("Low Tide").assertIsDisplayed()
        swipePage(true)
        compose.onNodeWithText("Albums").assertIsSelected().assertIsDisplayed()
    }

    @Test
    fun verticalScrollingAndCancelledDragsKeepTheCurrentSection() {
        val tracks = List(45) { PreviewData.tracks.first().copy(id = it.toString(), title = "Track " + it) }
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(songsState().copy(songs = tracks), LibraryNavigation(),
                    { error("Unexpected tab change") }, {}, { _, _ -> error("Unexpected play") })
            }
        }
        compose.onRoot().performTouchInput {
            swipe(Offset(width * .74f, height * .83f), Offset(width * .69f, height * .25f))
        }
        compose.onNodeWithText("Songs").assertIsSelected()
        compose.onRoot().performTouchInput {
            swipe(center, Offset(center.x - width * .13f, center.y), durationMillis = 580)
        }
        compose.onNodeWithText("Songs").assertIsSelected()
    }

    @Test
    fun heartIsASelectableTabWithItsOwnTracks() {
        var state by mutableStateOf(songsState().copy(likedSongs = listOf(PreviewData.tracks[1])))
        var played: Pair<LibraryTab, Int>? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(state, LibraryNavigation(), { state = state.copy(tab = it) }, {},
                    { tab, index -> played = tab to index })
            }
        }
        val heart = compose.onNodeWithContentDescription("Liked songs")
        heart.assertIsNotSelected().performClick()
        heart.assertIsSelected()
        compose.onNodeWithText("Songs").assertIsNotSelected()
        compose.onNodeWithText("Low Tide").assertDoesNotExist()
        compose.onNodeWithText("Undertow").performClick()
        assertEquals(LibraryTab.Liked to 0, played)
        compose.onNodeWithText("Songs").performClick()
        heart.assertIsNotSelected()
        compose.onNodeWithText("Low Tide").assertExists()
    }

    @Test
    fun allSectionsUseOneTabRowWithoutToolbars() {
        var state by mutableStateOf(songsState())
        compose.setContent {
            DowntifyTheme { LibraryScreen(state, LibraryNavigation(), { state = state.copy(tab = it) }, {}, { _, _ -> }) }
        }
        for (tab in LibraryTab.entries) {
            val heart = compose.onNodeWithContentDescription("Liked songs")
            val target = if (tab == LibraryTab.Liked) heart else compose.onNodeWithText(tab.name)
            target.performClick().assertIsSelected()
            val bounds = heart.getBoundsInRoot()
            val songs = compose.onNodeWithText("Songs").getBoundsInRoot()
            assertEquals((songs.top.value + songs.bottom.value) / 2, (bounds.top.value + bounds.bottom.value) / 2, 1f)
            assertEquals(bounds.right.value - bounds.left.value, bounds.bottom.value - bounds.top.value, 1f)
            compose.onNodeWithText("Shuffle").assertDoesNotExist()
            compose.onNodeWithContentDescription("Show as list").assertDoesNotExist()
            compose.onNodeWithContentDescription("Show as grid").assertDoesNotExist()
            compose.onNodeWithContentDescription("Sort by: Recently added").assertDoesNotExist()
        }
        compose.onNodeWithText("No liked songs yet").assertExists()
    }

    @Test
    fun songsKeepTheirScrollPositionAfterVisitingLiked() {
        val tracks = List(40) { PreviewData.tracks.first().copy(id = "id$it", title = "Song $it") }
        var state by mutableStateOf(songsState().copy(songs = tracks, likedSongs = tracks.take(1)))
        compose.setContent {
            DowntifyTheme { LibraryScreen(state, LibraryNavigation(), { state = state.copy(tab = it) }, {}, { _, _ -> }) }
        }
        val verticalList = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onNode(verticalList and hasScrollToIndexAction() and hasAnyDescendant(hasText("Song 0")))
            .performScrollToIndex(20)
        val position = compose.onNodeWithText("Song 20").assertIsDisplayed().getBoundsInRoot().top
        compose.onNodeWithContentDescription("Liked songs").performClick()
        compose.onNodeWithText("Song 0").assertIsDisplayed()
        compose.onNodeWithText("Songs").performClick()
        assertEquals(position, compose.onNodeWithText("Song 20").assertIsDisplayed().getBoundsInRoot().top)
    }

    @Test
    fun rapidTabChangesSettleOnFinalSelection() {
        var state by mutableStateOf(songsState().copy(albums = PreviewData.albums))
        compose.setContent {
            DowntifyTheme { LibraryScreen(state, LibraryNavigation(), { state = state.copy(tab = it) }, {}, { _, _ -> }) }
        }
        compose.mainClock.autoAdvance = false
        for (tab in listOf("Albums", "Artists", "Albums", "Playlists", "Songs")) {
            compose.onNodeWithText(tab).performClick()
            compose.mainClock.advanceTimeBy(50)
        }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Songs").assertIsSelected()
        compose.onNodeWithText("Low Tide").assertExists()
        compose.onNodeWithText("No playlists yet").assertDoesNotExist()
    }

    @Test
    fun theTabsSwitchTheLibrarysSection() {
        var picked: LibraryTab? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = { picked = it },
                    onRefresh = {},
                    onPlaySong = { _, _ -> },
                )
            }
        }
        compose.onNodeWithText("Albums").assertIsNotSelected().performClick()
        assertEquals(LibraryTab.Albums, picked)
    }

    @Test
    fun theSongsListIsCompactWithoutADurationLine() {
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onRefresh = {},
                    onPlaySong = { _, _ -> },
                )
            }
        }
        val track = PreviewData.tracks.first()
        compose.onNodeWithText(track.displayTitle).assertExists()
        compose.onNodeWithText(formatDuration(track.duration), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun profileAndLibraryActionsStayAvailableOnEveryTab() {
        var state by mutableStateOf(songsState())
        var opened = ""
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(state, LibraryNavigation(
                    onOpenMenu = { opened = "menu" },
                    onDownloads = { opened = "downloads" },
                    onSearch = { opened = "search" },
                ), { state = state.copy(tab = it) }, {}, { _, _ -> },
                    onCreatePlaylist = { opened = "new" })
            }
        }
        compose.onNodeWithText("Library").assertIsDisplayed()
        val avatar = compose.onNodeWithContentDescription("Open menu")
        val bounds = avatar.getBoundsInRoot()
        assertEquals(16f, bounds.left.value, 1f)
        assertEquals(8f, bounds.top.value, 1f)
        for (label in listOf("Songs", "Albums", "Artists", "Playlists")) {
            compose.onNodeWithText(label).performClick()
            assertEquals(bounds, avatar.assertIsDisplayed().getBoundsInRoot())
        }
        compose.onNodeWithContentDescription("Liked songs").performClick()
        avatar.performClick()
        assertEquals("menu", opened)
        compose.onNodeWithContentDescription("Downloads").performClick()
        assertEquals("downloads", opened)
        compose.onNodeWithContentDescription("Search your library").performClick()
        assertEquals("search", opened)
        compose.onNodeWithContentDescription("Add to library").performClick()
        assertEquals("new", opened)
    }

    @Test
    fun createPlaylistAndKeepSongSelectionAcrossSearch() {
        val library = mockk<LibraryRepository>()
        coEvery { library.createPlaylist("Road trip") } returns "Road trip"
        coEvery { library.addPlaylistTracks(any(), any()) } returns Unit
        compose.setContent {
            DowntifyTheme {
                val scope = rememberCoroutineScope()
                val editor = remember { PlaylistEditor(library, scope) {} }
                LibraryScreen(songsState().copy(songs = emptyList()), LibraryNavigation(), {}, {}, { _, _ -> },
                    onCreatePlaylist = editor::start)
                PlaylistSheet(editor, PreviewData.tracks)
            }
        }
        compose.onNodeWithContentDescription("Add to library").performClick()
        compose.onNodeWithText("Create").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("  Road trip  ")
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithText("Low Tide").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Dani")
        compose.onNodeWithText("Afterglow").performClick()
        compose.onNodeWithText("Add 2 songs").assertIsDisplayed().performClick()
        compose.onNodeWithText("Add songs").assertDoesNotExist()
        coVerify(exactly = 1) { library.addPlaylistTracks("Road trip", listOf("t1", "t6")) }
    }

    @Test
    fun trackMenuFindsSimilarTracks() {
        var similar: Pair<String, String>? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onRefresh = {},
                    onPlaySong = { _, _ -> },
                    trackActions = TrackActions(
                        onFindSimilar = { artist, title -> similar = artist to title },
                    ),
                )
            }
        }
        compose.onNodeWithContentDescription("More options for Low Tide").performClick()
        compose.onNodeWithText("Find similar").performClick()
        assertEquals("Kenji Aoki" to "Low Tide", similar)
    }
}
