package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import androidx.compose.ui.graphics.asAndroidBitmap
import com.henriquesebastiao.downtify.core.model.Lyrics
import com.henriquesebastiao.downtify.core.model.LyricLine
import com.henriquesebastiao.downtify.feature.player.LyricsState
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

@GraphicsMode(GraphicsMode.Mode.NATIVE)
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
            onOpenLyrics = { event = "lyrics" }, onPrevious = { event = "previous" }, onTogglePlay = { event = "toggle" }, onNext = { event = "next" },
        ), { event = it.ifEmpty { "host" } }, { event = "declined $it" },
        { id, cancel -> event = "$id $cancel" }, {}, { event = it.id }, { event = "leave" }, {},
    )

    private fun render(invitations: List<RoomInvitation> = listOf(RoomInvitation("session", Person(1, "Alex", "friend")))) {
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) {
                RoomContent(room.value, player, library, actions,
                    friends = listOf(Person(2, "Sam", "friend"), Person(3, "Jo", "friend"), Person(4, "Pete", "incoming")),
                    lyrics = LyricsState.Loaded("t1", Lyrics(listOf(
                        LyricLine(54_000, "The little boats drift"),
                        LyricLine(58_000, "Down to the harbour"),
                        LyricLine(62_000, "Out of the rain"),
                        LyricLine(66_000, "Under the bridge"),
                    ), "")),
                    invitations = invitations)
            }
        }
    }

    @Test fun hostCanControlPlaybackAndInspectQueueOnDemand() {
        render()
        compose.onNodeWithText("Low Tide").assertIsDisplayed()
        screenshot("room-player")
        compose.onNodeWithContentDescription("Collapse room").performClick()
        assertEquals("back", event)
        compose.onNodeWithText("Song or artist").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play").performClick()
        assertEquals("toggle", event)
        compose.onNodeWithContentDescription("Next").performClick()
        assertEquals("next", event)
        compose.onNodeWithContentDescription("Previous").performClick()
        assertEquals("previous", event)
        compose.onNodeWithContentDescription("Copy code").assertDoesNotExist()
        compose.onNodeWithText("Queue").assertDoesNotExist()
        compose.onNodeWithText("Add a song").assertDoesNotExist()
        compose.onNodeWithText("Lyrics").performScrollTo().performClick()
        assertEquals("lyrics", event)
        compose.onNodeWithText("Up next").performScrollTo()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        screenshot("room-details")
        compose.onNodeWithText("Undertow").assertIsDisplayed().performClick()
        assertEquals("t2", event)
        compose.onNodeWithContentDescription("Collapse room").assertIsDisplayed()
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun guestsSeeListenersAndCanLeaveWithoutHostControls() {
        room.value = host.copy(host = false)
        render()
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
        compose.onNodeWithText("End room").assertDoesNotExist()
        compose.onNodeWithText("Invite friends").assertDoesNotExist()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithText("Requested").assertIsDisplayed()
        compose.onNodeWithText("Salt & Glass").performClick()
        assertEquals("t3", event)
        event = ""
        compose.onNodeWithContentDescription("Listeners").performScrollTo().performClick()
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
        compose.onNodeWithText("Queue").assertDoesNotExist()
        compose.onNodeWithText("Add a song").assertDoesNotExist()
    }

    @Config(qualifiers = "w672dp-h840dp-mdpi", sdk = [34])
    @Test fun unfoldedRoomNavigationStaysAtTheScreenEdge() {
        room.value = null
        render(invitations = emptyList())
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        fun checkHeader(label: String) {
            val button = compose.onNodeWithContentDescription(label).assertIsDisplayed()
            val bounds = button.fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue(bounds.left <= 16f && bounds.top <= 16f)
            button.performClick()
            assertEquals("back", event)
            event = ""
        }
        screenshot("room-lobby-fold")
        checkHeader("Back")
        val start = compose.onNodeWithText("Start a room").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(root.center.x, start.center.x, 1f)
        compose.runOnIdle { room.value = host }
        screenshot("room-player-fold")
        checkHeader("Collapse room")
    }

    @Test fun backButtonKeepsItsCircularOutlineWhileHeld() {
        compose.setContent {
            DowntifyTheme {
                Box(Modifier.background(Color.Black)) {
                    CircleButton(DowntifyIcons.Back, "Back", { event = "back" },
                        containerColor = Color.White, contentColor = Color.Black)
                }
            }
        }
        val back = compose.onNodeWithContentDescription("Back")
        compose.mainClock.autoAdvance = false
        back.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(350)
        val held = back.captureToImage().asAndroidBitmap()
        // These points lie inside a rounded square but outside the circular outline.
        for (x in listOf(5, held.width - 6)) {
            for (y in listOf(5, held.height - 6)) {
                assertEquals(android.graphics.Color.BLACK, held.getPixel(x, y))
            }
        }
        back.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals("back", event) }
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

    @Test fun startJamWaitsForTheHostThenOffersFriendsWithoutNavigation() {
        room.value = null
        val menu = mutableStateOf(true)
        val starting = mutableStateOf(false)
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                if (menu.value) com.henriquesebastiao.downtify.feature.player.PlayerMenu(
                    "Evening drive", "Sunday Harbour", true, true, true, 0,
                    NowPlayingActions(onJam = { starting.value = true }),
                    { menu.value = false }, {}, {}, {})
                if (starting.value) InviteFriendsSheet(room.value, listOf(Person(3, "Jo", "friend"), Person(4, "Pete", "incoming")),
                    room.value == null, "", {}, actions.invite, {})
            }
        }
        compose.onNodeWithText("Start a jam", ignoreCase = true).performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("Starting jam…").assertExists()
        compose.onNodeWithText("Invite").assertDoesNotExist()
        room.value = host
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText("Invite friends").assertIsDisplayed()
        compose.onNodeWithText("Pete").assertDoesNotExist()
        compose.onNodeWithText("Invite").performClick()
        assertEquals("3 false", event)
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
