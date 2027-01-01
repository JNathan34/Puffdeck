package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertIsDisplayed
import com.henriquesebastiao.downtify.feature.home.HomeScreen
import com.henriquesebastiao.downtify.feature.home.HomeUiState
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.SwipeToQueue
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class AppDrawerTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(
        initial: DrawerValue,
        selected: DrawerDestination? = null,
        onSelect: (DrawerDestination) -> Unit = {},
    ) {
        compose.setContent {
            DowntifyTheme {
                AppDrawer(rememberDrawerState(initial), selected = selected, onSelect = onSelect) { Text("Home page") }
            }
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp")
    fun settingsStaysAtBottomWhileShortcutsScroll() {
        show(DrawerValue.Open)
        val settings = compose.onNodeWithText("Settings").assertIsDisplayed()
        val bounds = settings.getBoundsInRoot()
        assertTrue(bounds.bottom >= 440.dp)
        compose.onNodeWithText("Downloads").performScrollTo().assertIsDisplayed()
        assertEquals(bounds, settings.getBoundsInRoot())
        compose.onNodeWithText("My profile").performScrollTo().assertIsDisplayed()
        assertEquals(bounds, settings.getBoundsInRoot())
    }

    @Test
    fun closedItStaysOutOfTheWay() {
        show(DrawerValue.Closed)
        compose.onNodeWithText("Home page").assertIsDisplayed()
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
    }

    @Test
    fun bannerOpensTheProfileAndSectionsKeepTheirOrder() {
        var opened = false
        compose.setContent {
            DowntifyTheme {
                AppDrawer(rememberDrawerState(DrawerValue.Open), null, {}, username = "Listener",
                    onProfile = { opened = true }) { Text("Home") }
            }
        }
        compose.onNodeWithText("@Listener").assertIsDisplayed()
        val rows = listOf("View profile", "Social", "Friends", "Rooms", "Your music",
            "Listening stats", "Recents", "Downloads", "Settings")
        val positions = rows.map { compose.onNodeWithText(it).assertIsDisplayed().getBoundsInRoot().top }
        assertTrue(positions.zipWithNext().all { (a, b) -> a < b })
        compose.onNodeWithText("View profile").performClick()
        assertTrue(opened)
    }

    @Test
    fun openItListsDownloadsAndReportsTheTap() {
        var tapped: DrawerDestination? = null
        show(DrawerValue.Open, onSelect = { tapped = it })
        compose.onNodeWithText("My profile").assertIsDisplayed()
        for (page in listOf(DrawerDestination.Friends, DrawerDestination.Rooms, DrawerDestination.Stats, DrawerDestination.Recents)) {
            val label = if (page == DrawerDestination.Stats) "Listening stats" else page.name
            compose.onNodeWithText(label).assertIsDisplayed().performClick()
            assertEquals(page, tapped)
        }
        compose.onNodeWithText("Settings").assertIsDisplayed().performClick()
        assertEquals(DrawerDestination.Settings, tapped)
        compose.onNodeWithText("Downloads").assertIsDisplayed().performClick()
        assertEquals(DrawerDestination.Downloads, tapped)
    }

    @Test
    fun onlyAnInwardEdgeSwipeOpensTheDrawer() {
        show(DrawerValue.Closed)
        val downloads = compose.onNodeWithText("Downloads")
        compose.onRoot().performTouchInput {
            swipe(center, Offset(right - 5f, centerY))
            swipe(Offset(5f, centerY), Offset(10f, centerY - 250f))
            swipe(Offset(5f, centerY), Offset(18f, centerY))
        }
        downloads.assertIsNotDisplayed()
        compose.onRoot().performTouchInput { swipe(Offset(5f, centerY), center) }
        downloads.assertIsDisplayed()
    }

    @Test
    fun recentlyAddedOpensTheDrawerOnlyAtTheStart() {
        compose.setContent {
            DowntifyTheme {
                AppDrawer(rememberDrawerState(DrawerValue.Closed), null, {}) {
                    HomeScreen(
                        HomeUiState(loading = false, recentlyAdded = PreviewData.albums),
                        onOpenRecent = {}, onOpenAlbum = {}, onSeeAll = {}, onRefresh = {},
                    )
                }
            }
        }
        val title = compose.onNodeWithText(PreviewData.albums.first().title)
        val y = title.fetchSemanticsNode().boundsInRoot.center.y
        val downloads = compose.onNodeWithText("Downloads")
        compose.onRoot().performTouchInput { swipe(Offset(5f, y), Offset(centerX, y)) }
        downloads.assertIsDisplayed()
        compose.onRoot().performTouchInput { swipe(Offset(centerX, y), Offset(5f, y)) }
        downloads.assertIsNotDisplayed()
        compose.onRoot().performTouchInput { swipe(Offset(right - 10f, y), Offset(5f, y)) }
        compose.waitForIdle()
        compose.onNodeWithText("All").assertIsSelected()
        compose.onRoot().performTouchInput { swipe(Offset(5f, y), Offset(centerX, y)) }
        downloads.assertIsNotDisplayed()
    }

    @Test
    fun pageSwipeKeepsTheDrawerReservedForTheEdge() {
        compose.setContent {
            DowntifyTheme {
                AppDrawer(rememberDrawerState(DrawerValue.Closed), null, {}) {
                    HomeScreen(HomeUiState(loading = false), {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText("Podcasts").performClick()
        compose.onRoot().performTouchInput { swipe(Offset(centerX / 2, centerY), Offset(right, centerY)) }
        compose.onNodeWithText("Music").assertIsSelected()
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
        compose.onRoot().performTouchInput { swipe(Offset(5f, centerY), center) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
        compose.onNodeWithText("Music").assertIsSelected()
    }

    @Test
    fun queueGestureGetsPriorityAtTheEdge() {
        var added = 0
        compose.setContent {
            DowntifyTheme {
                AppDrawer(rememberDrawerState(DrawerValue.Closed), null, {}) {
                    SwipeToQueue(onAddToQueue = { added++ }) {
                        Text("Track", androidx.compose.ui.Modifier.fillMaxSize())
                    }
                }
            }
        }
        compose.onRoot().performTouchInput { swipe(Offset(5f, centerY), Offset(right - 5f, centerY)) }
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
        compose.runOnIdle { assertEquals(1, added) }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h900dp-mdpi", sdk = [34])
    fun drawerRowsStayNeutralWhenNavigationSelectsThem() {
        // Navigation updates the selection while the sheet is still visible.
        val selected = mutableStateOf<DrawerDestination?>(null)
        compose.setContent {
            DowntifyTheme(groove = true) {
                AppDrawer(rememberDrawerState(DrawerValue.Open), selected.value, { selected.value = it }) {
                    Text("Home")
                }
            }
        }
        for (label in listOf("Friends", "Rooms", "Listening stats", "Recents", "Downloads", "Trash", "Settings")) {
            val row = compose.onNodeWithText(label)
            row.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(180)
            assertNeutral(label)
            row.performTouchInput { up() }
            row.assertIsSelected()
            assertNeutral(label)
        }
    }

    private fun assertNeutral(label: String) {
        val pixels = compose.onNodeWithText(label).captureToImage().toPixelMap()
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val pixel = pixels[x, y]
                assertTrue(label, pixel.green - pixel.red < 0.08f)
            }
        }
    }

    @Test
    fun theOpenDestinationIsSelected() {
        show(DrawerValue.Open, selected = DrawerDestination.Downloads)
        compose.onNodeWithText("Downloads").assertIsSelected()
    }
}
