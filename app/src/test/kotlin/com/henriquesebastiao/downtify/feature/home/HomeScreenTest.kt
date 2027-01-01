package com.henriquesebastiao.downtify.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.RecentContext
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val state = HomeUiState(
        loading = false,
        serverName = "nas.local",
        jumpBackIn = PreviewData.albums.map { RecentContext(PlaybackContextType.Album, it.id, it.title, null, 0) },
        recentlyAdded = PreviewData.albums,
        showDiscover = true,
    )

    private fun show(
        state: HomeUiState,
        onOpenRecent: (RecentContext) -> Unit = {},
        onOpenSimilar: () -> Unit = {},
        onOpenDiscover: () -> Unit = {},
        onOpenMenu: () -> Unit = {},
    ) {
        compose.setContent {
            DowntifyTheme {
                HomeScreen(
                    state = state,
                    onOpenRecent = onOpenRecent,
                    onOpenAlbum = {},
                    onSeeAll = {},
                    onRefresh = {},
                    onOpenSimilar = onOpenSimilar,
                    onOpenDiscover = onOpenDiscover,
                    onOpenMenu = onOpenMenu,
                )
            }
        }
    }

    @Test
    fun topRowsRankAlbumsByTotalAndSongsIndividually() {
        val albums = PreviewData.albums
        val first = albums.first().tracks
        val other = albums.last().tracks.first()
        val picks = topPicks(albums, mapOf(other.id to 8L, first[0].id to 6L, first[1].id to 5L))
        assertEquals(listOf(albums.first().id, albums.last().id), picks.take(2).map { it.refId })
        assertEquals(5, picks.size)
        assertTrue(picks.drop(2).all { it.type == PlaybackContextType.Songs })
        assertEquals(other.id, picks[2].refId)
        assertEquals(3, picks.drop(2).map { it.refId }.distinct().size)
    }

    @Test fun jumpBackInNeverFillsWithUnplayedMusic() {
        val albums = PreviewData.albums
        val song = albums.first().tracks.first()
        assertTrue(topPicks(albums, emptyMap()).isEmpty())
        assertTrue(topPicks(albums, mapOf("absent" to 5L, song.id to 0L)).isEmpty())
        assertEquals(listOf(albums.first().id, song.id), topPicks(albums, mapOf(song.id to 1L)).map { it.refId })
    }

    @Test
    fun headerSeparatesTheAvatarAndFillsTheGridWidth() = checkHeader()

    @Test
    @Config(qualifiers = "w412dp-h860dp")
    fun widerHeaderFillsTheGridWidth() = checkHeader()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h640dp")
    fun compactHeaderFitsAllFourLabels() = checkHeader(4)

    private fun checkHeader(gap: Int = 8) {
        show(state.copy(showPodcasts = true))
        val menu = compose.onNodeWithContentDescription("Open menu").getBoundsInRoot()
        compose.onNodeWithText("All").assertIsSelected()
        var edge = menu.right
        listOf("All", "Music", "Podcasts", "Audiobooks").forEach { title ->
            val bounds = compose.onNodeWithText(title).assertIsDisplayed().getBoundsInRoot()
            assertEquals(if (title == "All") 16.dp else gap.dp, bounds.left - edge)
            edge = bounds.right
        }
        val heading = compose.onNodeWithText("Jump back in").getBoundsInRoot()
        val last = compose.onNodeWithText("Audiobooks").fetchSemanticsNode()
        assertEquals(last.size.width.toFloat(), last.boundsInRoot.width, 1f)
        assertEquals(heading.left, menu.left)
        assertEquals(heading.right, edge)
    }

    @Test
    fun emptyAudiobooksAreCentredBelowTheTabs() {
        show(state)
        compose.onNodeWithText("Audiobooks").performClick()
        val heading = compose.onNodeWithText("No audiobooks yet").assertIsDisplayed().getBoundsInRoot()
        assertTrue(heading.top > 300.dp && heading.bottom < 560.dp)
        compose.onNodeWithText("Add a playlist", substring = true).assertIsDisplayed()
    }

    @Test
    fun swipeThroughEveryTabAndBackWithoutWrapping() {
        show(state.copy(recentlyAdded = emptyList()))
        fun swipe(left: Boolean, label: String) {
            compose.onRoot().performTouchInput { if (left) swipeLeft() else swipeRight() }
            compose.onNodeWithText(label).assertIsSelected()
        }
        swipe(true, "Music")
        swipe(true, "Podcasts")
        swipe(true, "Audiobooks")
        swipe(true, "Audiobooks")
        swipe(false, "Podcasts")
        swipe(false, "Music")
        swipe(false, "All")
        swipe(false, "All")
    }

    @Test
    fun pillRowSwipesAndTapsStayInSyncWithPage() {
        show(state)
        compose.onRoot().performTouchInput {
            swipe(Offset(right - 16.dp.toPx(), 28.dp.toPx()), Offset(80.dp.toPx(), 28.dp.toPx()))
        }
        compose.onNodeWithText("Music").assertIsSelected()
        compose.onNodeWithText("Audiobooks").performClick()
        compose.onNodeWithText("No audiobooks yet").assertIsDisplayed()
        compose.onRoot().performTouchInput { swipeRight() }
        compose.onNodeWithText("Podcasts").assertIsSelected()
        compose.onNodeWithText("This server does not offer podcasts.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w280dp-h640dp")
    fun swipingKeepsTheSelectedPillVisibleWhenLabelsOverflow() {
        show(state.copy(recentlyAdded = emptyList()))
        repeat(3) {
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.waitForIdle()
        }
        val tab = compose.onNodeWithText("Audiobooks").assertIsSelected().assertIsDisplayed().fetchSemanticsNode()
        assertEquals(tab.size.width.toFloat(), tab.boundsInRoot.width, 1f)
    }

    @Test
    fun verticalDragStillRefreshesTheCurrentPage() {
        var refreshes = 0
        compose.setContent {
            DowntifyTheme {
                HomeScreen(state, {}, {}, {}, { refreshes++ })
            }
        }
        compose.onNodeWithText("Music").performClick()
        // Start in the list, below the fixed tabs.
        compose.onRoot().performTouchInput {
            swipe(Offset(centerX, 100.dp.toPx()), Offset(centerX, bottom - 10.dp.toPx()))
        }
        compose.onNodeWithText("Music").assertIsSelected()
        assertEquals(1, refreshes)
    }

    @Test
    fun filtersSwitchContentAndReturnToAll() {
        val album = PreviewData.albums.first()
        val book = album.copy(title = "Book One", tracks = listOf(PreviewData.tracks.first().copy(file = "Audiobooks/Ch1.mp3")))
        assertTrue(book.isAudiobook())
        assertTrue(!album.isAudiobook())
        show(state.copy(music = listOf(album), books = listOf(book)))
        compose.onNodeWithText("Music").performClick()
        compose.onNodeWithText(album.title).assertIsDisplayed()
        compose.onNodeWithText("Book One").assertDoesNotExist()
        compose.onNodeWithText("Audiobooks").performClick()
        compose.onNodeWithText("Book One").assertIsDisplayed()
        compose.onNodeWithText(album.title).assertDoesNotExist()
        compose.onNodeWithText("Podcasts").performClick()
        compose.onNodeWithText("This server does not offer podcasts.").assertIsDisplayed()
        compose.onNodeWithText("All").performClick()
        compose.onNodeWithText("Jump back in").assertIsDisplayed()
    }

    @Test
    fun thePageOpensOnMusicWithoutBrandingOrStreamingStatus() {
        show(state)
        listOf("Good morning", "Good afternoon", "Good evening").forEach {
            compose.onNodeWithText(it).assertDoesNotExist()
        }
        compose.onNodeWithText("Streaming from nas.local").assertDoesNotExist()
        compose.onNodeWithText("Downtify").assertDoesNotExist()
        val section = compose.onNodeWithText("Jump back in").fetchSemanticsNode()
        assertTrue(SemanticsProperties.Heading in section.config)
    }

    @Test
    fun aRecentTileAndTheShortcutsOpenWhatTheySay() {
        var opened: RecentContext? = null
        var similar = 0
        var discover = 0
        show(state, onOpenRecent = { opened = it }, onOpenSimilar = { similar++ }, onOpenDiscover = { discover++ })
        fun tap(text: String) {
            // The page, not the carousel of recent albums inside it.
            val page =
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            compose.onNode(page).performScrollToNode(hasText(text))
            compose.onNodeWithText(text).performClick()
        }
        compose.onAllNodesWithText(state.jumpBackIn.first().title)[0].performClick()
        assertEquals(state.jumpBackIn.first(), opened)
        tap("Similar tracks")
        tap("Discover")
        assertEquals(1, similar)
        assertEquals(1, discover)
    }

    @Test
    fun theMenuButtonOpensTheSideMenu() {
        var menu = 0
        show(state, onOpenMenu = { menu++ })
        compose.onNodeWithContentDescription("Settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open menu").performClick()
        assertEquals(1, menu)
    }

    @Test
    fun newListenerWithAFullLibraryHasNoJumpBackSection() {
        show(state.copy(jumpBackIn = topPicks(PreviewData.albums, emptyMap())))
        compose.onNodeWithText("Jump back in").assertDoesNotExist()
        compose.onNodeWithText("Recently added").assertIsDisplayed()
    }

    @Test
    fun anEmptyLibrarySaysSoAndOffersNoDiscover() {
        show(HomeUiState(loading = false, serverName = "nas.local", libraryEmpty = true, showDiscover = true))
        compose.onNodeWithText("Your library is empty").assertExists()
        compose.onNodeWithText("Jump back in").assertDoesNotExist()
        compose.onNodeWithText("Discover").assertDoesNotExist()
    }

    @Test
    fun aServerThatIsntTheOnePairedSaysSoInsteadOfStreaming() {
        show(state.copy(status = ServerStatus.DifferentServer))
        // Whole, on a narrow phone too: it says what to do.
        compose.onNodeWithText("Another server answers at this address · sign in again in Settings").assertExists()
        compose.onNodeWithText("Streaming from nas.local").assertDoesNotExist()
    }

    @Test
    fun directSongsRecentTileDisplaysSongsTitle() {
        val songsRecent = RecentContext(PlaybackContextType.Songs, "", "", null, 0)
        show(state.copy(jumpBackIn = listOf(songsRecent)))
        compose.onNodeWithText("Songs").assertExists()
    }
}
