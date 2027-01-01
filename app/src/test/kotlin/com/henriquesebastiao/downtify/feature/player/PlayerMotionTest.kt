package com.henriquesebastiao.downtify.feature.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingStream
import com.henriquesebastiao.downtify.ui.PlaybackScaffold
import com.henriquesebastiao.downtify.ui.navigation.AppDrawer
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class PlayerMotionTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var expansion: PlayerExpansion
    private var pauseTaps = 0

    private fun show(open: Boolean = false) {
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                expansion = remember { PlayerExpansion(open) }
                val scope = rememberCoroutineScope()
                val expand: () -> Unit = { scope.launch { expansion.expand() } }
                val coverUrl = "android.resource://${LocalContext.current.packageName}/${R.drawable.espresso_preview}"
                val state = PlayerState(
                    stream = PlayingStream("preview", "Espresso", "Sabrina Carpenter", coverUrl, "{}"),
                    isPlaying = true, durationMs = 175000, positionMs = 63000,
                )
                AppDrawer(rememberDrawerState(DrawerValue.Closed), null, {}, edgeSwipeEnabled = !expansion.showing) {
                    PlaybackScaffold(
                        layoutType = NavigationSuiteType.ShortNavigationBarCompact,
                        navigationSuiteItems = { item(true, {}, { Text("Home") }) },
                        snackbar = remember { SnackbarHostState() },
                        showMini = true, showingPlayer = expansion.showing,
                        mini = {
                            MiniPlayer(state, expand, { pauseTaps++ },
                                Modifier.padding(12.dp, 8.dp).miniPlayerAnchor(expansion).testTag("dock"),
                                coverModifier = Modifier.onGloballyPositioned { expansion.miniCover = it })
                        },
                        nowPlaying = {
                            ExpandingPlayer(expansion, coverUrl, coverUrl, true,
                                mini = { MiniPlayer(state, expand, {}, coverModifier = it) },
                                full = { cover ->
                                    NowPlayingScreen(state, false, NowPlayingActions(), Modifier.testTag("full"),
                                        coverModifier = cover, expansion = expansion,
                                        details = { Text("Lyrics", Modifier.fillMaxWidth().height(620.dp)) })
                                })
                        },
                        notices = {},
                    ) { Text("Library", Modifier.padding(24.dp)) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(label: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$label.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun drag(start: Offset, dy: Float, label: String) {
        val root = compose.onRoot()
        val frames = mutableListOf<Float>()
        capture("$label-start")
        // One event per recomposition. A single batched swipe hides cancellation on the first frame.
        root.performTouchInput { down(start) }
        repeat(12) { i ->
            root.performTouchInput { moveBy(Offset(0f, dy), 32L) }
            compose.waitForIdle()
            frames += expansion.fraction
            if (i in listOf(0, 3, 7, 11)) capture("$label-$i")
        }
        root.performTouchInput { up() }
        // The spring can reach the edge before its final animation frame.
        compose.mainClock.advanceTimeUntil(2_000) { !expansion.moving }
        compose.waitForIdle()
        capture("$label-end")
        assertTrue(frames.toString(), frames.all { it > 0f && it < 1f })
        assertTrue(frames.toString(), frames.zipWithNext().all { (a, b) -> if (dy < 0) a < b else a > b })
        assertEquals(if (dy < 0) 1f else 0f, expansion.fraction)
        if (dy < 0) compose.onNodeWithTag("full").assertIsDisplayed()
        else {
            assertFalse(expansion.showing)
            compose.onNodeWithTag("full").assertDoesNotExist()
            val previous = pauseTaps
            compose.onNode(hasContentDescription("Pause") and hasAnyAncestor(hasTestTag("dock")))
                .performTouchInput { click() }
            compose.runOnIdle { assertEquals(previous + 1, pauseTaps) }
        }
    }

    @Test fun liftFromMini() {
        show()
        drag(compose.onNodeWithTag("dock").fetchSemanticsNode().boundsInRoot.center, -38f, "lift")
    }

    @Test fun artworkAtDrawerEdgeCanOpenCloseAndOpenAgain() {
        show()
        val mini = compose.onNodeWithTag("dock")
        val start = mini.fetchSemanticsNode().boundsInRoot.center.copy(x = 36f)
        drag(start, -38f, "edge")
        drag(Offset(170f, 200f), 38f, "return")
        mini.assertIsDisplayed()
        drag(start, -38f, "again")
        compose.onRoot().performTouchInput { swipe(Offset(18f, 520f), Offset(180f, 520f)) }
        compose.onNodeWithText("Downloads").assertIsNotDisplayed()
    }

    @Test fun restoredOpenPlayerReleasesTheDockAndDrawerOnCollapse() {
        show(open = true)
        drag(Offset(180f, 190f), 38f, "fold")
        compose.onRoot().performTouchInput { swipe(Offset(18f, 520f), Offset(180f, 520f)) }
        compose.onNodeWithText("Downloads").assertIsDisplayed()
    }
}
