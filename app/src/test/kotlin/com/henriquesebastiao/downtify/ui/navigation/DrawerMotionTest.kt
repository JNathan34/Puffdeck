package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import com.henriquesebastiao.downtify.core.network.SocialProfile
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.feature.home.HomeScreen
import com.henriquesebastiao.downtify.feature.home.HomeUiState
import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import com.henriquesebastiao.downtify.feature.library.LibraryNavigation
import com.henriquesebastiao.downtify.feature.library.LibraryScreen
import com.henriquesebastiao.downtify.feature.library.LibraryUiState
import com.henriquesebastiao.downtify.feature.search.SearchNavigation
import com.henriquesebastiao.downtify.feature.search.SearchScreen
import com.henriquesebastiao.downtify.feature.search.SearchUiState
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.LocalSwipeToQueueEnabled
import com.henriquesebastiao.downtify.ui.common.TrackActions
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
class DrawerMotionTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var drawer: DrawerState

    private val profile = mutableStateOf<SocialProfile?>(null)
    private var profileClicks = 0
    private fun home(enabled: Boolean = true, count: Int = 6) {
        compose.setContent {
            DowntifyTheme {
                drawer = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()
                AppDrawer(drawer, null, {}, edgeSwipeEnabled = enabled, synced = profile.value, onProfile = { profileClicks++ }) {
                    HomeScreen(HomeUiState(loading = false, recentlyAdded = PreviewData.albums.take(count)), {}, {}, {}, {},
                        onOpenMenu = { scope.launch { drawer.openMenu() } })
                }
            }
        }
        compose.waitForIdle()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun avatarOpensInOnePass() {
        home()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Open menu").performTouchInput { click() }
        val captures = System.getenv("SOUND_PREVIEWS")
        val visibleWidths = mutableListOf<Float>()
        val offsets = List(40) { frame ->
            if (frame == 5) profile.value = SocialProfile(name = "Updated profile")
            compose.mainClock.advanceTimeByFrame()
            visibleWidths += compose.onNodeWithText("Friends").fetchSemanticsNode().boundsInRoot.width
            if (captures != null && frame in listOf(0, 3, 6, 10, 15, 20, 39)) {
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                java.io.File(captures, "menu-$frame.png").outputStream().use {
                    image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            drawer.currentOffset
        }
        assertTrue(offsets.toString(), offsets.zipWithNext().all { (a, b) -> a <= b + .1f } && offsets.all { it <= .1f })
        assertTrue(drawer.isOpen)
        assertTrue(visibleWidths.toString(), visibleWidths.last() > 100f && visibleWidths.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test fun easyReachAcrossThePage() {
        home()
        compose.onRoot().performTouchInput { swipe(Offset(46f, 520f), Offset(150f, 540f)) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }

    @Test fun repeatedAvatarRequestsCannotRestartTheSlide() {
        home()
        compose.mainClock.autoAdvance = false
        val button = compose.onNodeWithContentDescription("Open menu")
        button.performClick()
        compose.mainClock.advanceTimeBy(96)
        assertTrue(drawer.isAnimationRunning)
        repeat(4) { button.performClick() }
        compose.mainClock.advanceTimeBy(208)
        assertTrue(drawer.isOpen)
        assertFalse(drawer.isAnimationRunning)
    }

    @Test fun swipeStartingOnTheAvatarDoesNotActivateTheProfileBehindIt() {
        home()
        val start = compose.onNodeWithContentDescription("Open menu").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { swipe(start, Offset(235f, start.y + 16f), durationMillis = 540) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
        assertEquals(0, profileClicks)
        compose.onRoot().performTouchInput { swipe(Offset(275f, 550f), Offset(8f, 550f)) }
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
        compose.onNodeWithContentDescription("Open menu").performTouchInput { click() }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
        compose.onRoot().performTouchInput { click(Offset(343f, 550f)) }
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
    }

    @Test fun expandedPlayerBlocksTheGesture() {
        home(enabled = false)
        compose.onRoot().performTouchInput { swipe(Offset(11f, 520f), Offset(183f, 520f)) }
        swipeAcross()
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
    }

    @Test fun aRowWithNothingToScrollShouldAllowEdgeSwipes() {
        home(count = 1)
        val y = compose.onNodeWithText(PreviewData.albums.first().title).fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput { swipe(Offset(38f, y), Offset(131f, y)) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }

    @Test fun verticalDragAndSmallMovementsLeaveTheDrawerClosed() {
        home()
        compose.onRoot().performTouchInput {
            swipe(Offset(32f, 500f), Offset(101f, 675f))
            swipe(Offset(190f, 500f), Offset(230f, 680f))
            swipe(Offset(165f, 460f), Offset(185f, 460f), durationMillis = 300)
        }
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
    }

    private fun swipeAcross(y: Float = 460f, x: Float = 164f) {
        compose.onRoot().performTouchInput { swipe(Offset(x, y), Offset(326f, y + 11f)) }
    }

    @Test fun homeOpensFromBeyondTheMiddle() {
        home()
        swipeAcross(x = 223f)
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }

    private fun search() {
        compose.setContent {
            DowntifyTheme {
                drawer = rememberDrawerState(DrawerValue.Closed)
                AppDrawer(drawer, null, {}) {
                    SearchScreen("", SearchUiState(), SearchNavigation(), {}, {}, {})
                }
            }
        }
    }

    @Test fun searchOpensFromTheMiddle() {
        search()
        swipeAcross()
        compose.runOnIdle { assertTrue(drawer.isOpen) }
    }

    @Test fun searchOpensFromTheStartOfTheFilterStrip() {
        search()
        val y = compose.onNodeWithText("All").fetchSemanticsNode().boundsInRoot.center.y
        swipeAcross(y)
        compose.runOnIdle { assertTrue(drawer.isOpen) }
    }

    private fun swipeSong(queueEnabled: Boolean) {
        var played = false
        var queued = 0
        compose.setContent {
            DowntifyTheme {
                drawer = rememberDrawerState(DrawerValue.Closed)
                AppDrawer(drawer, null, {}) {
                    CompositionLocalProvider(LocalSwipeToQueueEnabled provides queueEnabled) {
                        LibraryScreen(LibraryUiState(loading = false, songs = PreviewData.tracks),
                            LibraryNavigation(), {}, {}, { _, _ -> played = true },
                            trackActions = TrackActions(onAddToQueue = { queued++ }))
                    }
                }
            }
        }
        val y = compose.onNodeWithText(PreviewData.tracks.first().displayTitle).fetchSemanticsNode().boundsInRoot.center.y
        swipeAcross(y)
        compose.runOnIdle {
            assertEquals(!queueEnabled, drawer.isOpen)
            assertEquals(if (queueEnabled) 1 else 0, queued)
            assertFalse(played)
        }
    }

    @Test fun libraryOpensFromTheMiddleOfASongWithoutPlayingIt() = swipeSong(queueEnabled = false)
    @Test fun explicitSwipeToQueueWinsOnSongs() = swipeSong(queueEnabled = true)

    @Test fun swipeLeftOnSongCanPageWithQueueGestureEnabled() {
        val selected = mutableStateOf(LibraryTab.Songs)
        compose.setContent {
            DowntifyTheme {
                CompositionLocalProvider(LocalSwipeToQueueEnabled provides true) {
                    LibraryScreen(LibraryUiState(loading = false, tab = selected.value, songs = PreviewData.tracks),
                        LibraryNavigation(), { selected.value = it }, {}, { _, _ -> error("Unexpected play") },
                        trackActions = TrackActions(onAddToQueue = { error("Unexpected queue") }))
                }
            }
        }
        val y = compose.onNodeWithText(PreviewData.tracks.first().displayTitle).fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput { swipe(Offset(299f, y), Offset(60f, y)) }
        compose.onNodeWithText("Albums").assertIsSelected()
    }

    @Test fun libraryPagesFromTheMiddleAndOpensTheDrawerFromTheEdge() {
        val selected = mutableStateOf(LibraryTab.Artists)
        compose.setContent {
            DowntifyTheme {
                drawer = rememberDrawerState(DrawerValue.Closed)
                AppDrawer(drawer, null, {}) {
                    LibraryScreen(LibraryUiState(loading = false, tab = selected.value),
                        LibraryNavigation(), { selected.value = it }, {}, { _, _ -> })
                }
            }
        }
        swipeAcross(x = 95f)
        compose.onNodeWithText("Albums").assertIsSelected()
        compose.runOnIdle { assertTrue(drawer.isClosed) }
        swipeAcross(x = 26f)
        compose.runOnIdle {
            assertTrue(drawer.isOpen)
            assertEquals(LibraryTab.Albums, selected.value)
        }
    }

    @Test fun previousHomePageTakesPriorityUntilAll() {
        home()
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onNodeWithText("Music").assertIsSelected()
        swipeAcross(x = 95f)
        compose.onNodeWithText("All").assertIsSelected()
        compose.runOnIdle { assertTrue(drawer.isClosed) }
        swipeAcross(x = 95f)
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }

    @Test fun carouselScrollsBackBeforeTheNextSwipeOpensMenu() {
        home()
        val first = compose.onNodeWithText(PreviewData.albums.first().title)
        val y = first.fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput {
            swipe(Offset(225f, y), Offset(135f, y), durationMillis = 650)
        }
        swipeAcross(y, 80f)
        compose.runOnIdle { assertTrue(drawer.isClosed) }
        first.assertIsDisplayed()
        swipeAcross(y)
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }

    @Test fun quickFlick() {
        home()
        compose.onRoot().performTouchInput { swipe(Offset(18f, 500f), Offset(42f, 506f), durationMillis = 48) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }

    @Test fun gentleShortSwipeOpens() {
        home()
        compose.onRoot().performTouchInput { swipe(Offset(13f, 560f), Offset(48f, 564f), durationMillis = 340) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }
}
