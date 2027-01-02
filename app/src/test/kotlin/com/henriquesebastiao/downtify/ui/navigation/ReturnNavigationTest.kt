package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.feature.home.HomeScreen
import com.henriquesebastiao.downtify.feature.home.HomeUiState
import kotlinx.coroutines.launch
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w656dp-h820dp-mdpi", sdk = [34])
class ReturnNavigationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var nav: NavHostController
    private lateinit var back: () -> Unit

    private fun launchApp() {
        compose.setContent {
            DowntifyTheme {
                nav = rememberNavController()
                val drawer = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()
                AppDrawer(drawer, null, { item ->
                    scope.launch { drawer.close() }
                    nav.navigate(item.route) { launchSingleTop = true }
                }) {
                    CoverMotionHost(nav) {
                        NavHost(nav, HomeRoute) {
                            homePage(nav) {
                                HomeScreen(HomeUiState(loading = false), {}, {}, {}, {},
                                    onOpenMenu = { scope.launch { drawer.openMenu() } })
                            }
                            composable<DjRoute> { entry ->
                                back = nav.backFrom(entry)
                                PageHeader("AI DJ", onBack = back, backLabel = "Back")
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun rapidTapsOnBackAndAvatarKeepHomeAndDrawerUsable() {
        launchApp()
        val home = compose.runOnIdle { nav.currentBackStackEntry!! }
        val avatar = compose.onNodeWithContentDescription("Open menu")
        avatar.performClick()
        compose.onNodeWithText("AI DJ").performClick()
        val point = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot.center
        compose.mainClock.autoAdvance = false
        repeat(3) {
            compose.onRoot().performTouchInput { click(point) }
            compose.mainClock.advanceTimeBy(64)
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertSame(home, nav.currentBackStackEntry) }
        avatar.assertIsDisplayed().performClick()
        compose.onNodeWithText("Friends").assertIsDisplayed()
    }

    @Test fun delayedBackCannotDismissAnotherVisitToTheSamePage() {
        launchApp()
        compose.runOnIdle { nav.navigate(DjRoute) }
        val oldBack = compose.runOnIdle { back }
        compose.runOnIdle { oldBack() }
        compose.runOnIdle { nav.navigate(DjRoute) }
        compose.runOnIdle {
            val second = nav.currentBackStackEntry!!
            oldBack()
            assertSame(second, nav.currentBackStackEntry)
        }
    }
}
