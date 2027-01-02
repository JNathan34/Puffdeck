package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.layout.*
import com.henriquesebastiao.downtify.core.network.ProfileActivity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalMaterial3Api::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class SocialProfileTest {
    @get:Rule val compose = createComposeRule()
    private val me = SocialProfile(name = "Mira Lane", handle = "miralane", friends = 4,
        bio = "Late nights, loud guitars and a little soul.", anthem = PreviewData.tracks.first().id, pins = listOf("t1"),
        totals = ProfileTotals(tracks = 456, plays = 2021, seconds = 454200, artists = 77))

    @Test
    fun photoAndBannerUseBoundedCentreCrops() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = java.io.File.createTempFile("picture", ".png", context.cacheDir)
        try {
            val original = android.graphics.Bitmap.createBitmap(2400, 900, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(original)
            canvas.drawColor(android.graphics.Color.RED)
            canvas.drawRect(740f, 0f, 1660f, 900f, android.graphics.Paint().apply { color = android.graphics.Color.BLUE })
            source.outputStream().use { original.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            for (banner in listOf(true, false)) {
                val encoded = profilePhoto(context.contentResolver, android.net.Uri.fromFile(source), banner)
                val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                assertEquals(if (banner) 1080 else 256, bitmap.width)
                assertEquals(if (banner) 432 else 256, bitmap.height)
                val pixel = bitmap.getPixel(8, 20)
                assertEquals(banner, android.graphics.Color.red(pixel) > android.graphics.Color.blue(pixel))
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun gifBannerPreservesAnimationAndSendsThePreviewRectangle() {
        // Same two-frame, partial-update fixture as the server's test_banner.py.
        val gif = "R0lGODlhKAAYAIEAAP////8AAAAAAAAAACH/C05FVFNDQVBFMi4wAwECAAAh/gdwcml2YXRlACH5BAAKAAAALAAAAAAoABgAAAhNAAEIHEiwoMGDCBMqXMiwocOHECNKnEixosWLGDM+DMCxo8ePHymCHDlSJMmTHE2iJKlyJciWLj3CjJlyIs2XGnPq3Mmzp8+fQIM6DAgAIfkEASAAAgAsFAAIABQACACB////AAD/AAAAAAAACBcAAwgcSLCgwYMIEypcyLChw4cQIx4MCAA7"
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = java.io.File.createTempFile("banner", ".dat", context.cacheDir)
        try {
            source.writeBytes(android.util.Base64.decode(gif, android.util.Base64.DEFAULT))
            val uri = android.net.Uri.fromFile(source)
            val photo = readPhoto(context.contentResolver, uri, banner = true)
            val crop = Crop(zoom = 2f, x = 1f, y = .5f)
            val submitted = me.copy(banner = photo.encoded(crop), bannerCrop = photo.gifCrop(crop))
            val request = SocialCommand("update_profile", profile = submitted)
            val wire = NetworkJson.encodeToString(SocialCommand.serializer(), request)
            val received = checkNotNull(NetworkJson.decodeFromString(SocialCommand.serializer(), wire).profile)
            assertEquals(gif, received.banner)
            assertEquals(BannerCrop(20, 8, 20, 8, 40, 24), received.bannerCrop)
            assertEquals(null, readPhoto(context.contentResolver, uri, banner = false).gif)
            var accepted = false
            compose.setContent {
                DowntifyTheme(darkTheme = true) { ProfileCrop(photo, false, {}) { accepted = true } }
            }
            compose.onNodeWithText("Use GIF").assertIsDisplayed().performClick()
            assertEquals(true, accepted)
        } finally {
            source.delete()
        }
    }

    @Test
    fun cropPreviewMatchesExportAndPinsRemainCompatible() {
        val bitmap = android.graphics.Bitmap.createBitmap(900, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.RED)
        canvas.drawRect(600f, 0f, 900f, 300f, android.graphics.Paint().apply { color = android.graphics.Color.BLUE })
        val photo = PhotoSource(bitmap, 256, 256)
        var exported: Crop? = null
        compose.setContent {
            DowntifyTheme(darkTheme = true) { ProfileCrop(photo, false, {}) { exported = it } }
        }
        val preview = compose.onNodeWithContentDescription("Photo preview")
        preview.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Use photo").performClick()
        val crop = checkNotNull(exported)
        val data = photo.jpeg(crop)
        val result = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size)
        org.junit.Assert.assertTrue(android.graphics.Color.blue(result.getPixel(128, 128)) > 220)
        assertEquals(listOf("t1"), me.copy(pins = null).pinnedSongs)
        assertEquals(listOf("a", "b", "c"), me.withSongs(listOf("a", "b", "a", "c", "d")).pins)
    }

    @Test
    fun editProfileWithPencilsAndNoColourPicker() {
        var result: SocialProfile? = null
        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, true, PreviewData.tracks, false, "", {}, {},
                    { data, done -> result = data; done() }, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").performClick()
        compose.onNodeWithContentDescription("Lilac").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit banner").assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit profile picture").assertIsDisplayed()
        compose.onNodeWithText("Display name").performTextReplacement("Mira")
        compose.onNodeWithText("Save").performClick()
        assertEquals(me.copy(name = "Mira"), result)
    }

    @Test
    fun pinThreeReorderAndRemove() {
        var saved: SocialProfile? = null
        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, true, PreviewData.tracks, false, "", {}, {},
                    { data, done -> saved = data; done() }, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").performClick()
        for (name in listOf("Afterglow", "Undertow")) {
            compose.onNodeWithText("Pin a song").performScrollTo().performClick()
            compose.onNodeWithText("Low Tide").assertDoesNotExist()
            compose.onNodeWithText(name).performScrollTo().performClick()
        }
        compose.onNodeWithText("Pin a song").assertDoesNotExist()
        compose.onNodeWithContentDescription("Move Afterglow up").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Unpin Undertow").performScrollTo().performClick()
        compose.onNodeWithText("Share listening stats").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("t6", "t1"), saved?.pins)
        assertEquals("t6", saved?.anthem)
        assertEquals(true, saved?.shareStats)
    }

    @Test
    fun profileShowsTotalsAndPlaysAvailablePinsInOrder() {
        val profile = me.withSongs(listOf("t1", "t6", "t8"))
        var queue = listOf<String>()
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                ProfileContent(profile, true, PreviewData.tracks, false, "", {}, {}, { _, _ -> }, {}, {},
                    playPins = { songs, index -> queue = songs.drop(index).map { it.id } })
            }
        }
        compose.onNodeWithText("456").assertIsDisplayed()
        compose.onNodeWithText("126h").assertIsDisplayed()
        compose.onNodeWithText("Play all").performClick()
        assertEquals(profile.pins, queue)
        compose.onNodeWithText("Afterglow").performClick()
        assertEquals(listOf("t6", "t8"), queue)
        compose.onNodeWithText("Listening").performClick()
        compose.onNodeWithText("77 artists", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi", sdk = [34])
    fun missingSongCanBeRemoved() {
        val profile = me.withSongs(listOf("missing", "t1"))
        compose.setContent {
            DowntifyTheme(darkTheme = false) {
                ProfileContent(profile, true, PreviewData.tracks, false, "", {}, {}, { _, _ -> }, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").performClick()
        compose.onNodeWithContentDescription("Unpin Song unavailable").performScrollTo().performClick()
        compose.onNodeWithText("Song unavailable").assertDoesNotExist()
    }

    @Test
    fun friendsShowLiveAndLastPlayedWithoutASeparateSendAction() {
        val song = PreviewData.tracks[1]
        val activity = mutableStateOf<ProfileActivity?>(ProfileActivity(2, true, true, song.displayTitle, song.displayArtist))
        var played = ""

        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, false, PreviewData.tracks, false, "", {}, {}, { _, _ -> }, { played = it.id }, {}, activity = activity.value)
            }
        }
        compose.onNodeWithText("Edit profile").assertDoesNotExist()
        compose.onNodeWithText("456").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit banner").assertDoesNotExist()
        compose.onNodeWithText("Send a song").assertDoesNotExist()
        compose.onNodeWithContentDescription("Online").assertIsDisplayed()
        compose.onNodeWithText("Listening now").assertIsDisplayed()
        screenshot("friend-live")
        compose.onNodeWithText(song.displayTitle).performClick()
        assertEquals(song.id, played)
        activity.value = activity.value!!.copy(online = false, playing = false)
        compose.onNodeWithContentDescription("Online").assertDoesNotExist()
        compose.onNodeWithText("Last played").assertIsDisplayed()
        screenshot("friend-last")
        activity.value = null
        compose.onNodeWithText("Last played").assertDoesNotExist()
    }

    @Test
    fun wholeFriendRowOpensChatAndOwnProfileStaysSeparate() {
        val people = listOf(Person(1, "Kai Jones", "friend", "kjones", preview = "You have to hear this", unread = 2),
            Person(2, "Lena Park", "friend", "lenap", preview = "You · Song"),
            Person(3, "Sam Reid", "friend", "reid", preview = "GIF"),
            Person(4, "Theo", "request", "theo"))
        var opened = -1
        val chats = mutableListOf<Int>()
        var adding = false
        compose.setContent {
            DowntifyTheme(groove = true) {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        FriendsBar({ adding = true }, {})
                        FriendsList(busy = false, onRefresh = {}) {
                            item { FriendsHeader(me) { opened = it } }
                            friendList(people, false, { chats.add(it) }, { _, _ -> }, inviting = setOf(3), presence = mapOf(
                                1 to com.henriquesebastiao.downtify.core.network.FriendPresence(1, "City lights", "North"),
                                2 to com.henriquesebastiao.downtify.core.network.FriendPresence(2),
                            ))
                        }
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Listening now", useUnmergedTree = true).assertIsDisplayed()
        screenshot("friends")
        compose.onNodeWithText("City lights · North").assertIsDisplayed()
        compose.onNodeWithText("Online").assertIsDisplayed()
        compose.onNodeWithText("You have to hear this").assertIsDisplayed()
        compose.onNodeWithText("Friend code").assertDoesNotExist()
        compose.onNodeWithText("Add friend").assertDoesNotExist()
        compose.onNodeWithContentDescription("Add friend").assertIsDisplayed().performClick()
        assertEquals(true, adding)
        compose.onNodeWithContentDescription("Chat with", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Lena Park").performClick()
        compose.onNodeWithText("LP", useUnmergedTree = true).performTouchInput { click() }
        compose.onNodeWithText("Lena Park").performTouchInput { click(centerRight - androidx.compose.ui.geometry.Offset(12f, 0f)) }
        compose.onNodeWithText("You have to hear this").performClick()
        compose.onNodeWithText("Invited you to a room").performClick()
        assertEquals(listOf(2, 2, 2, 1, 3), chats)
        assertEquals(-1, opened)
        compose.onNodeWithText("View my profile").performClick()
        assertEquals(0, opened)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun compactFriendsBarKeepsFullTapTarget() {
        var adds = 0
        compose.setContent {
            DowntifyTheme(darkTheme = false) {
                FriendsBar({ adds++ }, {})
            }
        }
        screenshot("friends-compact")
        compose.onNodeWithText("Friends").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add friend")
            .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp).performClick()
        assertEquals(1, adds)
    }

    @Test
    fun pullToRefreshFriendsOnlyAtTopAndOnceWhileBusy() {
        var busy by mutableStateOf(false)
        var requests = 0
        compose.setContent {
            DowntifyTheme(groove = true) {
                Column {
                    FriendsBar({}, {})
                    FriendsList(busy, onRefresh = { requests++; busy = true }) {
                        items(60) { Text("Friend $it", Modifier.height(64.dp)) }
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Refresh", substring = true).assertDoesNotExist()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(30)
        list.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(0, requests) }
        list.performScrollToIndex(0)
        list.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(1, requests) }
        list.performTouchInput { swipeDown() }
        compose.runOnIdle {
            assertEquals(1, requests)
            busy = false
        }
        compose.mainClock.advanceTimeBy(600)
        list.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(2, requests) }
    }

    @Test
    @Config(qualifiers = "w840dp-h640dp-mdpi")
    fun emptyFriendsListRefreshesEvenWithoutScrollableRows() {
        var requests = 0
        compose.setContent {
            DowntifyTheme(groove = true) {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        FriendsBar({}, {})
                        FriendsList(busy = false, onRefresh = { requests++ }) {
                            friendList(emptyList(), false, {}, { _, _ -> })
                        }
                    }
                }
            }
        }
        screenshot("friends-empty-wide")
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun friendSearchSpinnerIsCenteredUntilTheRequestFinishes() {
        val response = kotlinx.coroutines.CompletableDeferred<List<Person>>()
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                CompositionLocalProvider(com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset provides 64.dp) {
                    AddFriendScreen(emptyList(), false, "", {}, { response.await() }, { _, _ -> })
                }
            }
        }
        val spinner = compose.onNodeWithContentDescription("Searching for friends")
        spinner.assertDoesNotExist()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("alex")
        compose.mainClock.advanceTimeBy(800)
        spinner.assertIsDisplayed().assertWidthIsEqualTo(32.dp).assertHeightIsEqualTo(32.dp)
        val center = spinner.fetchSemanticsNode().boundsInRoot.center
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(screen.center.x, center.x, 1f)
        assertEquals((field.fetchSemanticsNode().boundsInRoot.bottom + screen.bottom - 64f) / 2f, center.y, 1f)
        screenshot("friend-search-loading")
        response.complete(listOf(Person(5, "Alex Rivera", "new", "alex")))
        compose.waitForIdle()
        spinner.assertDoesNotExist()
        compose.onNodeWithText("Alex Rivera").assertIsDisplayed()
    }

    @Test
    fun searchAsYouTypeAndRequest() {
        var invited = 0
        val users = listOf(Person(5, "Alex Rivera", "new", "alex"),
            Person(6, "Alexandra", "pending", "alexandra"),
            Person(7, "Lex Monroe", "friend", "alexm"),
            Person(8, "Alex Lane", "request", "alexlane"))
        compose.setContent {
            DowntifyTheme(groove = true) {
                AddFriendScreen(emptyList(), false, "", {}, { if (it == "alex") users else emptyList() },
                    { action, id -> if (action == "invite") invited = id })
            }
        }
        val field = compose.onNodeWithText("Username")
        field.assert(!hasText("@"))
        field.performTextInput("@alex")
        field.assertTextContains("alex").assert(!hasText("@alex"))
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("@alex").assertIsDisplayed()
        compose.onNodeWithText("@alexandra").assertIsDisplayed()
        screenshot("addfriend")
        compose.onNodeWithText("Add").performClick()
        assertEquals(5, invited)
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("@alexm").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi", sdk = [34])
    fun chatSendsEmojiTextAndOpensAttachments() {
        val person = Person(2, "Lena Park", "friend", "lenap")
        val tracks = PreviewData.tracks
        var messages = listOf(
            ChatMessage(3, false, "text", "That bass line 🎧", 1798790460000),
            ChatMessage(2, true, "song", tracks.first().id, 1798790400000, status = "seen"),
            ChatMessage(1, false, "text", "What are you listening to?", 1798790400000),
        )
        val api = object : PuffdeckApi {
            override suspend fun account() = error("Unexpected account lookup")
            override suspend fun saveAccount(fields: Map<String, String>) = error("Unexpected account update")
            override suspend fun command(request: SocialCommand): SocialState {
                if (request.action == "delivered") {
                    assertEquals(listOf(3L), request.receipts)
                    return SocialState()
                }
                assertEquals(2, request.peer)
                if (request.action == "message") {
                    messages = listOf(ChatMessage(4, true, "text", request.text, 1798790520000)) + messages
                }
                return SocialState(messages = messages)
            }
            override suspend fun upload(peer: Int, data: okhttp3.RequestBody): SocialState = error("No upload expected")
            override suspend fun media(id: Long): okhttp3.ResponseBody = error("No media expected")
        }
        var invite by mutableStateOf<RoomInvitation?>(RoomInvitation("abc", person))
        var decision = ""
        var profiles = 0
        compose.setContent {
            DowntifyTheme(groove = true) {
                Conversation(person, api, tracks, {}, { profiles++ }, {}, invitation = invite,
                    join = { decision = "join $it"; invite = null },
                    decline = { decision = "decline $it"; invite = null },
                    presence = FriendPresence(2, "City lights", "North"))
            }
        }
        compose.onNodeWithText("Join").assertIsDisplayed()
        compose.onNodeWithContentDescription("Listening now", useUnmergedTree = true).assertIsDisplayed()
        screenshot("chat-invite")
        compose.onNodeWithText("LP", useUnmergedTree = true).performTouchInput { click() }
        compose.onNode(hasText("Lena Park") and hasAnySibling(hasText("City lights · North")), useUnmergedTree = true)
            .performTouchInput { click() }
        assertEquals(2, profiles)
        compose.onNodeWithText("Decline").performClick()
        assertEquals("decline abc", decision)
        compose.onNodeWithText("Join").assertDoesNotExist()
        compose.runOnIdle { invite = RoomInvitation("second", person) }
        compose.onNodeWithText("Join").performClick()
        assertEquals("join second", decision)
        compose.onNodeWithText("Decline").assertDoesNotExist()
        compose.onNodeWithText("Message").performTextInput("On repeat 🔥")
        compose.onNodeWithContentDescription("Send").performClick()
        compose.onNodeWithText("On repeat 🔥").assertIsDisplayed()
        assertEquals("On repeat 🔥", messages.first().body)
        screenshot("chat")
        compose.onNodeWithContentDescription("Sent").assertIsDisplayed()
        compose.onNodeWithContentDescription("Seen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Attach").performClick()
        screenshot("chat-attachments")
        compose.onNodeWithText("Photo or GIF").assertIsDisplayed()
        compose.onNodeWithText("Video").assertIsDisplayed()
        compose.onNodeWithText("Song").performClick()
        compose.onNodeWithText("Send a song").assertIsDisplayed()
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        compose.mainClock.advanceTimeBy(500)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
