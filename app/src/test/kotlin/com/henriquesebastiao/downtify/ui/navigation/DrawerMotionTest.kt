package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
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
import com.henriquesebastiao.downtify.ui.common.PreviewData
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
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
    }

    @Test fun aRowWithNothingToScrollShouldAllowEdgeSwipes() {
        home(count = 1)
        val y = compose.onNodeWithText(PreviewData.albums.first().title).fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput { swipe(Offset(38f, y), Offset(131f, y)) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }

    @Test fun verticalDragAndSwipesAwayFromTheEdgeRemainAvailableToContent() {
        home()
        compose.onRoot().performTouchInput {
            swipe(Offset(32f, 500f), Offset(101f, 675f))
            swipe(Offset(95f, 460f), Offset(265f, 460f))
        }
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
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
