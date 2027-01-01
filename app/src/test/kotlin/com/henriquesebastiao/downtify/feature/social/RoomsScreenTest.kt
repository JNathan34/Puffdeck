package com.henriquesebastiao.downtify.feature.social

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.network.SharedSong
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.RoomInvitation
import com.henriquesebastiao.downtify.feature.player.NowPlayingActions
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
import org.robolectric.annotation.GraphicsMode

@Config(qualifiers = "w360dp-h760dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class RoomsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val tracks = PreviewData.tracks
    private val library = LibrarySnapshot(tracks)
    private val host = SocialState(
        host = true, roomId = "session", members = listOf(Person(1, "Alex", "host"), Person(2, "Sam", "listener")),
        track = "t1", queue = listOf("t2"), pending = listOf(SharedSong("t3")),
    )
    private val room = mutableStateOf<SocialState?>(host)
    private val player = PlayerState(
        track = tracks.first(), positionMs = 60000, durationMs = 215000,
        currentIndex = 1, upNext = listOf(QueueEntry(2, "t2", "Undertow", "Kenji Aoki")),
    )
    private var event = ""
    private val actions = RoomActions(
        { event = "back" }, { event = "open" }, NowPlayingActions(
            onPrevious = { event = "previous" }, onTogglePlay = { event = "toggle" }, onNext = { event = "next" },
        ), { event = it.ifEmpty { "host" } }, { event = "declined $it" },
        { id, cancel -> event = "$id $cancel" }, {}, { event = it.id }, { event = "leave" }, {},
    )

    private fun render() {
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) {
                RoomContent(room.value, player, library, actions,
                    friends = listOf(Person(2, "Sam", "friend"), Person(3, "Jo", "friend"), Person(4, "Pete", "incoming")),
                    invitations = listOf(RoomInvitation("session", Person(1, "Alex", "friend"))))
            }
        }
    }

    @Test fun hostCanControlPlaybackAndInspectQueueOnDemand() {
        render()
        compose.onNodeWithText("Low Tide").assertIsDisplayed()
        compose.onNodeWithText("Undertow").assertDoesNotExist()
        compose.onNodeWithText("Song or artist").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play").performClick()
        assertEquals("toggle", event)
        compose.onNodeWithContentDescription("Next").performClick()
        assertEquals("next", event)
        compose.onNodeWithContentDescription("Previous").performClick()
        assertEquals("previous", event)
        compose.onNodeWithContentDescription("Copy code").assertDoesNotExist()
        compose.onNodeWithText("Queue").assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(600)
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
        compose.onNodeWithText("Invite friends").assertDoesNotExist()
        compose.onNodeWithContentDescription("Listeners").performClick()
        compose.mainClock.advanceTimeBy(600)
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

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h640dp-mdpi", sdk = [34])
    @Test fun compactPlayerKeepsArtworkSquareAndActionsVisible() {
        room.value = host.copy(members = host.members + Person(3, "Jo", "listener"))
        render()
        val art = compose.onNodeWithContentDescription("Album cover").fetchSemanticsNode().size
        org.junit.Assert.assertTrue(art.width >= 120)
        assertEquals(art.width, art.height)
        compose.onNode(hasText("3") or hasText("3 listening")).assertIsDisplayed()
        compose.onNodeWithText("Invite friends").assertIsDisplayed()
        compose.onNodeWithText("Queue").assertIsDisplayed()
        compose.onNodeWithText("Add a song").assertIsDisplayed()
    }

    @Test fun lobbyOnlyJoinsByInvitation() {
        room.value = null
        render()
        compose.onNodeWithText("Room code").assertDoesNotExist()
        compose.onNodeWithText("Decline").performClick()
        assertEquals("declined session", event)
        compose.onNodeWithText("Join").performClick()
        assertEquals("session", event)
        compose.onNodeWithText("Start a room").performClick()
        assertEquals("host", event)
    }

    @Test fun hostCanInviteAndCancelOnlyAcceptedFriendsOutsideRoom() {
        render()
        compose.onNodeWithText("Invite friends").performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("Pete").assertDoesNotExist()
        compose.onNodeWithText("Listening").assertIsDisplayed()
        compose.onNodeWithText("Find a friend").performTextInput("jo")
        compose.onNodeWithText("Sam").assertDoesNotExist()
        compose.onNodeWithText("Invite").performClick()
        assertEquals("3 false", event)
        room.value = host.copy(invited = listOf(3))
        compose.onNodeWithText("Invited").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals("3 true", event)
    }
}
