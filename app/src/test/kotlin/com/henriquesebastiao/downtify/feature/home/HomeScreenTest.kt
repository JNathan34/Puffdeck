package com.henriquesebastiao.downtify.feature.home

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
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
    fun twoLatestDistinctPlaylistsLeadEvenWhenTheyAreNotFavourites() {
        val tracks = PreviewData.tracks
        val lists = PreviewData.playlists + PreviewData.playlists.first().copy(name = "Third", favorite = true)
        fun played(name: String, time: Long) = RecentContext(PlaybackContextType.Playlist, name, "Old title", null, time)
        val history = listOf(played("Third", 1), played(lists[0].name, 5), played(lists[1].name, 9),
            played(lists[1].name, 8), played("Deleted", 20))
        val picks = recentPicks(tracks, lists, history)
        assertEquals(listOf(lists[1].name, lists[0].name), picks.take(2).map { it.refId })
        assertEquals(lists[1].title, picks.first().title)
        assertEquals(tracks.take(4).map { it.id }, picks.drop(2).map { it.refId })
        assertTrue(picks.take(2).all { it.type == PlaybackContextType.Playlist })
        assertTrue(picks.drop(2).all { it.type == PlaybackContextType.Songs })
        var opened: RecentContext? = null
        show(state.copy(jumpBackIn = picks, recentPlaylists = lists), onOpenRecent = { opened = it })
        compose.onNodeWithText(lists[1].title).performClick()
        assertEquals(picks.first(), opened)
    }

    @Test fun jumpBackInNeverFillsWithUnplayedMusic() {
        val albums = PreviewData.albums
        val song = albums.first().tracks.first()
        val lists = PreviewData.playlists
        assertTrue(recentPicks(emptyList(), lists, emptyList()).isEmpty())
        val entry = RecentContext(PlaybackContextType.Playlist, lists.first().name, "", null, 25)
        assertEquals(listOf(entry.refId), recentPicks(emptyList(), lists, listOf(entry)).map { it.refId })
        assertEquals(listOf(entry.refId, song.id),
            recentPicks(listOf(song, song), lists, listOf(entry)).map { it.refId })
        assertEquals(4, recentPicks(PreviewData.tracks, emptyList(), emptyList()).size)
        assertEquals(listOf(song.id),
            recentPicks(listOf(song), emptyList(), listOf(entry)).map { it.refId })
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

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w674dp-h842dp-mdpi")
    fun weeklyColumnsFitFold() = checkWeekly(true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun weeklyColumnsScrollOnPhone() = checkWeekly(false)

    private fun checkWeekly(wide: Boolean) {
        val title = "A very long title that must stop before the next column begins"
        val songs = PreviewData.tracks.take(6).toMutableList()
        songs[0] = songs.first().copy(title = title)
        show(state.copy(jumpBackIn = emptyList(), recentlyAdded = emptyList(), weekly = songs))
        val first = compose.onNodeWithText("01").assertIsDisplayed().getBoundsInRoot()
        val label = compose.onNodeWithText(title).getBoundsInRoot()
        val width = compose.onRoot().getBoundsInRoot().right
        assertTrue(first.left >= 15.dp)
        assertTrue(label.right < width)
        if (wide) {
            val fourth = compose.onNodeWithText("04").assertIsDisplayed().getBoundsInRoot()
            assertTrue(label.right < fourth.left)
            assertEquals(first.top, fourth.top)
            compose.onNodeWithText("06").assertIsDisplayed()
        } else {
            compose.onNodeWithText(title).performTouchInput { swipeLeft() }
            compose.waitForIdle()
            compose.onNodeWithText("06").assertIsDisplayed()
        }
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val file = java.io.File(dir, if (wide) "fold.png" else "phone.png")
            file.parentFile?.mkdirs()
            file.outputStream().use {
                compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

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
        show(state.copy(jumpBackIn = recentPicks(emptyList(), PreviewData.playlists, emptyList())))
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
