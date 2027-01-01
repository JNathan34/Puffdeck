package com.henriquesebastiao.downtify.feature.social

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.network.SharedSong
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.QueueEntry
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h760dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class RoomsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val tracks = PreviewData.tracks
    private val library = LibrarySnapshot(tracks)
    private val host = SocialState(
        host = true, code = "A12B34C567", members = listOf("Alex", "Sam"),
        track = "t1", queue = listOf("t2"), pending = listOf(SharedSong("t3")),
    )
    private val room = mutableStateOf<SocialState?>(host)
    private val player = PlayerState(
        track = tracks.first(), positionMs = 60000, durationMs = 215000,
        currentIndex = 1, upNext = listOf(QueueEntry(2, "t2", "Undertow", "Kenji Aoki")),
    )
    private var event = ""
    private val actions = RoomActions(
        { event = "back" }, { event = "open" }, { event = "previous" }, { event = "toggle" }, { event = "next" },
        { host, code -> event = if (host) "host" else code }, { event = it.id }, { event = "leave" }, {},
    )

    private fun render() {
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) { RoomContent(room.value, player, library, actions) }
        }
    }

    @Test fun hostCanControlPlaybackAndInspectQueueOnDemand() {
        render()
        compose.onNodeWithText("Low Tide").assertIsDisplayed()
        compose.onNodeWithText("Undertow").assertDoesNotExist()
        compose.onNodeWithText("Song or artist").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play").performClick()
        assertEquals("toggle", event)
        compose.onNodeWithContentDescription("Next song").performClick()
        assertEquals("next", event)
        compose.onNodeWithContentDescription("Previous song").performClick()
        assertEquals("previous", event)
        compose.onNodeWithContentDescription("Copy code").performClick()
        compose.onNodeWithText("Copied").assertExists()
        compose.onNodeWithText("Queue").performClick()
        compose.onNodeWithText("Undertow").assertIsDisplayed()
        compose.onNodeWithText("Salt & Glass").assertIsDisplayed()
        compose.onNodeWithText("Requested").assertIsDisplayed()
        compose.onAllNodesWithText("Add a song").onLast().performClick()
        compose.onNodeWithText("Song or artist").performTextInput("Rivera")
        compose.onNodeWithText("Afterglow").performClick()
        assertEquals("t6", event)
        compose.onNodeWithText("Song or artist").assertDoesNotExist()
    }

    @Test fun guestsSeeListenersAndCanLeaveWithoutHostControls() {
        room.value = host.copy(host = false)
        render()
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
        compose.onNodeWithText("End room").assertDoesNotExist()
        compose.onNodeWithContentDescription("Listeners").performClick()
        compose.onNodeWithText("Sam").assertIsDisplayed()
        compose.onNodeWithText("Host").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Leave room").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals("", event)
        compose.onNodeWithText("Leave room").performClick()
        compose.onAllNodesWithText("Leave room").onLast().performClick()
        assertEquals("leave", event)
    }

    @Test fun lobbyAcceptsPastedCodesAndStartsAnEmptyRoom() {
        room.value = null
        render()
        compose.onNodeWithText("Join").assertIsNotEnabled()
        compose.onNodeWithText("Room code").performTextInput("  a12b34c567 ")
        compose.onNodeWithText("Join").performClick()
        assertEquals("A12B34C567", event)
        compose.onNodeWithText("Start a room").performClick()
        assertEquals("host", event)
    }
}
