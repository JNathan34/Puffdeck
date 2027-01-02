package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.ui.PlaybackScaffold
import com.henriquesebastiao.downtify.ui.navigation.*
import com.henriquesebastiao.downtify.ui.navigation.TopLevelDestination as Tab
import com.henriquesebastiao.downtify.ui.navigationButtons
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
class BottomBarTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, name + ".png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun customButtonsOpenRealRoutesAndReturnHome() {
        val buttons = mutableStateOf(Tab.buttons("Home,Search,DJ,Downloads,Library"))
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                val nav = rememberNavController()
                val entry by nav.currentBackStackEntryAsState()
                val current = buttons.value.find { entry?.destination?.hasRoute(it.route::class) == true }
                PlaybackScaffold(
                    layoutType = NavigationSuiteType.ShortNavigationBarCompact,
                    navigationSuiteItems = {
                        navigationButtons(buttons.value, current ?: Tab.Home) { nav.navigateTopLevel(it) }
                    },
                    snackbar = remember { SnackbarHostState() }, showMini = false, showingPlayer = false,
                    mini = {}, nowPlaying = {}, notices = {},
                ) {
                    NavHost(nav, startDestination = HomeRoute) {
                        composable<HomeRoute> { Text("Home page") }
                        composable<SearchRoute> { Text("Search page") }
                        composable<LibraryRoute> { Text("Library page") }
                        composable<DjRoute> { Text("DJ page") }
                        composable<DownloadsRoute> { Text("Downloads page") }
                    }
                }
            }
        }
        val order = listOf("Home", "Search", "AI DJ", "Downloads", "Library")
        val positions = order.map { compose.onNodeWithText(it).assertIsDisplayed().getBoundsInRoot().left }
        assertEquals(positions.sorted(), positions)
        compose.onNodeWithText("AI DJ").performClick().assertIsSelected()
        compose.onNodeWithText("DJ page").assertIsDisplayed()
        compose.onNodeWithText("Downloads").performClick().assertIsSelected()
        compose.onNodeWithText("Downloads page").assertIsDisplayed()
        capture("bar-live")
        compose.runOnIdle { buttons.value = Tab.buttons("Downloads,Home") }
        compose.onNodeWithText("Search").assertDoesNotExist()
        compose.onNodeWithText("Home").performClick().assertIsSelected()
        compose.onNodeWithText("Home page").assertIsDisplayed()
        compose.runOnIdle { buttons.value = Tab.buttons("DJ") }
        compose.onNodeWithText("Home").assertDoesNotExist()
        compose.onNodeWithText("AI DJ").performClick().assertIsSelected()
    }

    private fun drag(from: String, to: String) {
        val source = compose.onNodeWithContentDescription(from)
        val target = compose.onNodeWithContentDescription(to).fetchSemanticsNode().boundsInRoot.center
        val delta = target - source.fetchSemanticsNode().boundsInRoot.center
        source.performTouchInput { swipe(center, center + delta, 400) }
        compose.waitForIdle()
    }

    @Test fun dragBetweenGroupsAndSaveOne() {
        var saved = ""
        compose.setContent { DowntifyTheme(darkTheme = true) {
            BottomBarEditor("Home", { saved = it }, {})
        } }
        drag("Add AI DJ", "Remove Home")
        drag("Remove Home", "Add Downloads")
        compose.onNodeWithContentDescription("Remove AI DJ").assertIsNotEnabled()
        compose.onNodeWithText("Save").performClick()
        assertEquals("DJ", saved)
        assertEquals(listOf(Tab.DJ), Tab.buttons(saved))
    }

    @Test fun addReorderAndSaveFromAppearance() {
        var saved: String? = null
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                SettingsScreen(SettingsUiState(), SettingsActions(onBottomBar = { saved = it }))
            }
        }
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.onNodeWithText("Bottom bar").performScrollTo().performClick()
        capture("bar-default")
        compose.onNodeWithContentDescription("Add AI DJ").performScrollTo().performClick()
        drag("Remove AI DJ", "Remove Library")
        compose.onNodeWithContentDescription("Add Downloads").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Add Friends").performScrollTo().assertIsNotEnabled()
        assertNull(saved)
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals("Home,Search,DJ,Library,Downloads", saved) }
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi", sdk = [34])
    fun narrowPhoneCanRemoveReplaceAndReset() {
        var saved: String? = null
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                BottomBarEditor("Downloads,Home,Search,DJ,Library", { saved = it }, {})
            }
        }
        capture("bar-narrow")
        for (button in listOf("Search", "Home", "Library")) {
            compose.onNodeWithContentDescription("Remove " + button).performClick()
        }
        compose.onNodeWithContentDescription("Remove AI DJ").performClick()
        compose.onNodeWithContentDescription("Remove Downloads").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Add Friends").performScrollTo().performClick()
        drag("Remove Friends", "Remove Downloads")
        compose.onNodeWithText("Reset").performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals("Home,Search,Library", saved)
    }

    @Test
    @Config(qualifiers = "w674dp-h842dp-mdpi", sdk = [34])
    fun backDiscardsAnUnsavedLayoutOnFoldable() {
        var closed = false
        compose.setContent {
            DowntifyTheme(darkTheme = false) {
                BottomBarEditor("Library,AI,Search,Home", { error("Unexpected save") }, { closed = true })
            }
        }
        compose.onNodeWithContentDescription("Remove Home").performClick()
        compose.onNodeWithContentDescription("Add AI DJ").performScrollTo().performClick()
        capture("bar-fold")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun invalidPreferencesFallBackAndRemovedTabsRemainReachable() {
        for (value in listOf("", "DJ,DJ", "Trash,unknown", "Home,Library,DJ,Rooms,Friends,Downloads")) {
            assertEquals(Tab.defaults, Tab.buttons(value))
        }
        val tabs = Tab.buttons("DJ,Downloads,DJ,unknown")
        assertEquals(listOf(Tab.DJ, Tab.Downloads), tabs)
        val drawer = DrawerDestination.forBar(tabs, false)
        for (tab in Tab.defaults) assertTrue(drawer.any { it.route == tab.route })
        assertTrue(DrawerDestination.Settings in drawer)
        assertFalse(DrawerDestination.Trash in drawer)
        assertTrue(DrawerDestination.forBar(Tab.defaults, true).none { item -> Tab.defaults.any { it.route == item.route } })
    }
}
