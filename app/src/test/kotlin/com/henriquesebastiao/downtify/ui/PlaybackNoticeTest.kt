package com.henriquesebastiao.downtify.ui

import android.view.View
import com.henriquesebastiao.downtify.core.network.ChatMessage
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.PuffdeckApi
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.feature.social.Conversation
import io.mockk.coEvery
import io.mockk.mockk
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.CatalogSource
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.player.PlayerEvent
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.feature.player.MiniPlayer
import com.henriquesebastiao.downtify.feature.search.*
import com.henriquesebastiao.downtify.ui.common.PreviewData
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class PlaybackNoticeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w674dp-h842dp-mdpi", sdk = [34])
    fun unfoldedPhoneKeepsBottomTabsBelowPlaybackAndMenuAtTopLeft() {
        var opened = false
        lateinit var view: View
        val rail = NavigationSuiteType.NavigationRail
        assertEquals(NavigationSuiteType.ShortNavigationBarCompact, navigationForWidth(842, rail))
        assertEquals(rail, navigationForWidth(1280, rail))
        val state = SearchUiState(query = "Top songs", filter = SearchFilter.Playlists,
            playlistResults = com.henriquesebastiao.downtify.core.data.ServerResult.Ok(listOf(
                com.henriquesebastiao.downtify.core.model.RemotePlaylist("123", "Top songs 2026", "Morgan", 100, ""))))
        compose.setContent {
            view = LocalView.current
            DowntifyTheme(darkTheme = true) {
                PlaybackScaffold(layoutType = navigationForWidth(674, rail),
                    navigationSuiteItems = {
                        for (tab in com.henriquesebastiao.downtify.ui.navigation.TopLevelDestination.entries) {
                            val selected = tab == com.henriquesebastiao.downtify.ui.navigation.TopLevelDestination.Search
                            item(selected = selected, onClick = {}, icon = {
                                Icon(androidx.compose.ui.res.painterResource(if (selected) tab.selectedIcon else tab.icon), null)
                            }, label = {
                                com.henriquesebastiao.downtify.ui.navigation.NavLabel(androidx.compose.ui.res.stringResource(tab.label))
                            })
                        }
                    },
                    snackbar = remember { SnackbarHostState() }, showMini = true, showingPlayer = false,
                    mini = {
                        MiniPlayer(PlayerState(track = PreviewData.tracks[1], isPlaying = true),
                            onOpen = {}, onTogglePlay = {}, modifier = Modifier.padding(12.dp, 8.dp).testTag("mini"))
                    }, nowPlaying = {}, notices = {},
                ) {
                    SearchScreen(state.query, state, SearchNavigation(onOpenMenu = { opened = true }), {}, {}, {},
                        remote = RemoteActions(playlistStats = {
                            com.henriquesebastiao.downtify.core.network.PlaylistStats(19, 12600, 100)
                        }))
                }
            }
        }
        compose.runOnIdle {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48)).build()
            ViewCompat.dispatchApplyWindowInsets(view.parent as View, insets)
        }
        compose.mainClock.advanceTimeBy(600)
        val menu = compose.onNodeWithContentDescription("Open menu")
        val avatar = menu.fetchSemanticsNode().boundsInRoot
        val home = compose.onNodeWithText("Home").fetchSemanticsNode().boundsInRoot
        val library = compose.onNodeWithText("Library").fetchSemanticsNode().boundsInRoot
        assertTrue(avatar.left < 32 && avatar.top < 60)
        assertTrue(home.top == library.top && home.left < library.left && library.bottom <= 842 - 48)
        assertTrue(home.top >= compose.onNodeWithTag("mini").fetchSemanticsNode().boundsInRoot.bottom)
        compose.onNodeWithText("100 songs · 3 hr 30 min · 19 fans").assertIsDisplayed()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "fold.png").outputStream().use {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        menu.performClick()
        assertTrue(opened)
    }

    @Test fun friendChatClearsPlayerAndKeyboard() {
        val api = mockk<PuffdeckApi>()
        val track = PreviewData.tracks[1]
        coEvery { api.command(any()) } returns SocialState(messages = listOf(
            ChatMessage(35, false, "song", track.id, System.currentTimeMillis())))
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            DowntifyTheme(darkTheme = true) {
                PlaybackScaffold(layoutType = NavigationSuiteType.None, navigationSuiteItems = {},
                    snackbar = remember { SnackbarHostState() }, showMini = true, showingPlayer = false,
                    mini = {
                        MiniPlayer(PlayerState(track = track, isPlaying = true),
                            onOpen = {}, onTogglePlay = {}, modifier = Modifier.padding(12.dp, 8.dp).testTag("mini"))
                    }, nowPlaying = {}, notices = {}) {
                    Conversation(Person(2, "Alex", "friend"), api, listOf(track), {}, {}, {}, playingId = track.id)
                }
            }
        }
        fun keyboard(height: Int) {
            compose.runOnIdle {
                val insets = WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height)).build()
                ViewCompat.dispatchApplyWindowInsets(view.parent as View, insets)
            }
            compose.mainClock.advanceTimeBy(600)
        }
        keyboard(0)
        val send = compose.onNodeWithContentDescription("Send")
        val mini = compose.onNodeWithTag("mini")
        compose.onNodeWithContentDescription("Pause song").assertIsDisplayed()
        assertTrue(send.fetchSemanticsNode().boundsInRoot.bottom <= mini.fetchSemanticsNode().boundsInRoot.top)
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "friend-player.png").outputStream().use {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        keyboard(310)
        assertTrue(send.fetchSemanticsNode().boundsInRoot.bottom in 480f..522f)
    }

    @Test fun searchFeedbackClearsPlaybackAndKeyboard() {
        val host = SnackbarHostState()
        val events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 1)
        val visible = mutableStateOf(true)
        val expanded = mutableStateOf(false)
        lateinit var view: View
        var toggles = 0
        var result: SnackbarResult? = null
        val songs = List(14) { i ->
            RemoteSong("$i", "Track ${i + 1}", listOf("Nora Vale"), "Harbor", "", 180,
                "https://example.com/$i", CatalogSource.Spotify, "", "2021", "{}")
        }
        val search = SearchUiState(query = "Nora", server = ServerResults.Found(songs, emptyList()))
        compose.setContent {
            view = LocalView.current
            DowntifyTheme(darkTheme = true) {
                PlaybackScaffold(
                    layoutType = NavigationSuiteType.ShortNavigationBarCompact,
                    navigationSuiteItems = {
                        for (tab in listOf("Home", "Search", "Library")) {
                            item(selected = tab == "Search", onClick = {}, icon = { Text(tab) })
                        }
                    },
                    snackbar = host, showMini = visible.value, showingPlayer = expanded.value,
                    mini = {
                        MiniPlayer(
                            PlayerState(track = PreviewData.tracks[1], isPlaying = true),
                            onOpen = {}, onTogglePlay = { toggles++ },
                            modifier = Modifier.padding(12.dp, 8.dp).testTag("mini"),
                        )
                    },
                    nowPlaying = {
                        if (expanded.value) Surface(Modifier.fillMaxSize().testTag("expanded")) {}
                    },
                    notices = { QueueSnackbarHost(host, events, {}) },
                ) {
                    val messages = rememberAppSnackbar()
                    LaunchedEffect(messages) {
                        result = messages.showSnackbar("Added to queue", "Undo", duration = SnackbarDuration.Indefinite)
                    }
                    SearchScreen(search.query, search, SearchNavigation(), {}, {}, {}, modifier = Modifier.testTag("viewport"))
                }
            }
        }
        fun keyboard(height: Int) {
            compose.runOnIdle {
                val insets = WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                    .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                    .build()
                ViewCompat.dispatchApplyWindowInsets(view.parent as View, insets)
            }
            compose.waitForIdle()
        }
        keyboard(0)
        compose.mainClock.advanceTimeBy(500)
        val undo = compose.onNodeWithText("Undo")
        val mini = compose.onNodeWithTag("mini")
        fun capture(name: String) {
            val dir = System.getenv("SOUND_PREVIEWS") ?: return
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        capture("search-notice")
        fun checkEdge(edge: androidx.compose.ui.unit.Dp) {
            val gap = edge - undo.getBoundsInRoot().bottom
            assertTrue("Undo bottom gap $gap", gap in 0.dp..36.dp)
        }
        checkEdge(mini.getBoundsInRoot().top)
        fun checkLastSong(edge: androidx.compose.ui.unit.Dp) {
            val last = hasText("Track 14")
            compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Track", substring = true)))
                .performScrollToNode(last)
            val song = compose.onNode(last).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("Last song extends below $edge", song.bottom <= edge)
        }
        checkLastSong(mini.getBoundsInRoot().top)
        keyboard(340)
        val keyboardTop = compose.onRoot().getBoundsInRoot().bottom - 340.dp
        checkEdge(keyboardTop)
        checkLastSong(keyboardTop)
        keyboard(0)
        visible.value = false
        checkEdge(compose.onNodeWithTag("viewport").getBoundsInRoot().bottom)
        visible.value = true
        checkEdge(mini.getBoundsInRoot().top)
        expanded.value = true
        checkEdge(compose.onRoot().getBoundsInRoot().bottom - 48.dp)
        expanded.value = false
        checkEdge(mini.getBoundsInRoot().top)
        // A new event should wait behind a screen action, never dismiss it or cover it.
        val message = "The server will download 14 songs from Harbor"
        compose.runOnIdle { assertTrue(events.tryEmit(PlayerEvent.RoomNotice(message))) }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(message).assertDoesNotExist()
        compose.onNodeWithContentDescription("Pause").performTouchInput { click() }
        undo.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, toggles)
            assertEquals(SnackbarResult.ActionPerformed, result)
        }
        compose.mainClock.advanceTimeBy(500)
        val notice = compose.onNodeWithText(message).assertIsDisplayed()
        assertTrue(notice.getBoundsInRoot().bottom < mini.getBoundsInRoot().top)
        capture("search-download")
    }
}
