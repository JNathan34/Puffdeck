package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.ChatMessage
import com.henriquesebastiao.downtify.core.network.PuffdeckApi
import io.mockk.mockk
import io.mockk.coEvery
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class ChatBubbleTest {
    @get:Rule val compose = createComposeRule()
    private val api = mockk<PuffdeckApi>()

    @Test fun sharedPlaylistUsesTheLibraryTitleArtworkAndOpensTheCorrectList() {
        val server = "https://music.test"
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = java.io.File(context.cacheDir, "covers")
        val photo = java.io.File(root, "api/v1/playlists/cover")
        photo.parentFile!!.mkdirs()
        context.resources.openRawResource(com.henriquesebastiao.downtify.R.drawable.espresso_preview).use { image ->
            photo.outputStream().use { image.copyTo(it) }
        }
        val covers = com.henriquesebastiao.downtify.ui.common.CoverUrls(android.net.Uri.fromFile(root).toString())
        val tracks = com.henriquesebastiao.downtify.ui.common.PreviewData.tracks.take(6)
        val list = com.henriquesebastiao.downtify.core.model.Playlist(
            "Best Hits 2027", false, "photo:1", tracks.map { it.id })
        val message = ChatMessage(9, false, "text", "Best Hits 2027\n" +
            server + "/library/playlist?name=Best%20Hits%202027", 0)
        var opened = ""
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                CompositionLocalProvider(
                    com.henriquesebastiao.downtify.ui.common.LocalCoverUrls provides covers,
                    com.henriquesebastiao.downtify.feature.share.LocalShareServer provides server,
                    com.henriquesebastiao.downtify.feature.share.LocalOpenCollection provides { opened = it.id }
                ) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Bubble(message, api, null, {}, {}, {}, playlists = mapOf(list.name to list),
                            tracks = tracks.associateBy { it.id })
                        Bubble(ChatMessage(10, true, "song", tracks[0].id, 0, "seen"), api,
                            tracks[0], {}, {}, {}, theme = ChatColour.Violet)
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Best Hits 2027 cover", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("6 songs").assertIsDisplayed()
        compose.waitUntil(timeoutMillis = 8000) {
            compose.mainClock.advanceTimeBy(150)
            val image = compose.onNodeWithContentDescription("Best Hits 2027 cover", useUnmergedTree = true)
                .captureToImage().asAndroidBitmap()
            val colours = (1..8).flatMap { x ->
                (1..8).map { y -> image.getPixel(image.width * x / 9, image.height * y / 9) }
            }
            colours.distinct().size > 30
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Best Hits 2027").performClick()
        assertEquals(list.name, opened)
        compose.onNodeWithContentDescription("Seen", useUnmergedTree = true).assertIsDisplayed()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "cards.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun studioPreviewsAnimatedLooksAndResets() {
        var saved = ""
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                ChatStudio("Alex", api, null, ChatColour.Default, false, "", {}, { key, _ -> saved = key })
            }
        }
        compose.onNodeWithText("Supernova").performScrollTo().performClick()
        compose.onNodeWithText("Wallpaper").performClick()
        compose.onNodeWithText("Stars").assertIsDisplayed()
        compose.onNodeWithText("Waves").performClick()
        compose.waitForIdle()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val image = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
            java.io.File(dir, "studio.png").outputStream().use {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNodeWithText("Colours").performClick()
        compose.onNodeWithText("Sent").performClick()
        compose.onNodeWithText("Bubbles").performClick()
        compose.onNodeWithText("Bubble opacity").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Apply to this chat").performClick()
        assertTrue(saved.contains("Waves"))
        compose.onNodeWithText("Reset").performClick()
        compose.onNodeWithText("Apply to this chat").performClick()
        assertEquals("default", saved)
    }

    @Test fun privateWallpaperDoesNotTravelWithChatStyle() {
        val name = java.util.UUID.randomUUID().toString() + ".gif"
        val design = ChatDesign(com.henriquesebastiao.downtify.core.data.settings.Look(
            backdrop = com.henriquesebastiao.downtify.core.data.settings.Backdrop.Photo, photo = name))
        val key = design.portable()
        assertFalse(name in key)
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val owner = ChatWallpaper(app, "one", 2)
        owner.save(key, name)
        assertEquals(name, owner.read(key)?.look?.photo)
        assertNull(ChatWallpaper(app, "two", 2).read(key)?.look?.photo)
        assertNull(ChatWallpaper(app, "one", 3).read(key)?.look?.photo)
        owner.save("default", null)
        assertNull(owner.read(key)?.look?.photo)
    }

    @Test fun colourMenuSelectsAndCloses() {
        val menu = androidx.compose.runtime.mutableStateOf(false)
        var choice = ChatColour.Default
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                ChatColourMenu(choice, menu.value, true, { menu.value = it }) { choice = it }
            }
        }
        compose.onNodeWithContentDescription("Customise chat").performClick()
        compose.onNodeWithText("Violet").performClick()
        assertEquals(ChatColour.Violet, choice)
        assertFalse(menu.value)
    }

    @Test fun songButtonReflectsPlaybackAndToggles() {
        val track = com.henriquesebastiao.downtify.ui.common.PreviewData.tracks.first()
        val playing = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            DowntifyTheme {
                Bubble(ChatMessage(45, false, "song", track.id, 0), api, track,
                    { playing.value = !playing.value }, {}, {}, playing = playing.value)
            }
        }
        compose.onNodeWithContentDescription("Play song").performClick()
        compose.onNodeWithContentDescription("Pause song").performClick()
        compose.onNodeWithContentDescription("Play song").assertIsDisplayed()
    }

    @Test fun attachmentsReuseDownloadsUntilConversationCloses() = kotlinx.coroutines.runBlocking {
        val root = org.robolectric.RuntimeEnvironment.getApplication().cacheDir
        val files = ChatFiles(root, api)
        val saved = mutableListOf<java.io.File>()
        listOf("photo", "gif", "video").forEachIndexed { index, kind ->
            val entry = ChatMessage(1800000000000000000L + index, false, kind, "", 0)
            coEvery { api.media(entry.id) } answers { byteArrayOf(1, 2, 3).toResponseBody() }
            files.useFile(entry) { preview ->
                saved.add(preview)
                files.useFile(entry) { viewer -> assertEquals(preview, viewer) }
            }
            files.useFile(entry) { assertTrue(it.exists()) }
            io.mockk.coVerify(exactly = 1) { api.media(entry.id) }
        }
        files.close()
        assertTrue(saved.none { it.exists() })
    }

    @Test fun photoCanRetryAndUsesItsOwnAspectRatio() {
        val jpeg = java.io.ByteArrayOutputStream()
        val bitmap = android.graphics.Bitmap.createBitmap(1600, 640, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.CYAN)
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, jpeg)
        bitmap.recycle()
        var requests = 0
        coEvery { api.media(12) } answers {
            if (++requests == 1) byteArrayOf(1, 2, 3).toResponseBody() else jpeg.toByteArray().toResponseBody()
        }
        var opened = false
        compose.setContent {
            DowntifyTheme {
                Bubble(ChatMessage(12, false, "photo", "", 0), api, null, {}, { opened = true }, {})
            }
        }
        compose.waitUntil(8000) { compose.onAllNodesWithText("Retry attachment").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Retry attachment").performClick()
        compose.waitUntil(8000) {
            compose.onAllNodesWithContentDescription("Photo", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val photo = compose.onNodeWithContentDescription("Photo", useUnmergedTree = true)
        val bounds = photo.fetchSemanticsNode().boundsInRoot
        assertEquals(2.5f, bounds.width / bounds.height, .04f)
        photo.performTouchInput { click() }
        compose.waitForIdle()
        assertTrue(opened)
        assertEquals(2, requests)
    }

    @Test fun liveMeterMovesAndStopsWhenOnlyOnline() {
        compose.mainClock.autoAdvance = false
        val song = androidx.compose.runtime.mutableStateOf("City lights")
        compose.setContent {
            DowntifyTheme {
                ListeningStatus(com.henriquesebastiao.downtify.core.network.FriendPresence(2, song.value, "North"))
            }
        }
        val bars = compose.onNodeWithContentDescription("Listening now")
        compose.mainClock.advanceTimeBy(64)
        val first = bars.captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(260)
        val second = bars.captureToImage().asAndroidBitmap()
        assertFalse(first.sameAs(second))
        compose.mainClock.autoAdvance = true
        song.value = ""
        compose.onNodeWithText("Online").assertIsDisplayed()
        bars.assertDoesNotExist()
    }

    @Test fun darkConversation() = conversation(true)
    @Test fun lightConversation() = conversation(false)

    private fun conversation(dark: Boolean) {
        val now = System.currentTimeMillis()
        val samples = listOf(
            ChatMessage(1, false, "text", "My fingers have fallen off", now),
            ChatMessage(2, false, "text", "It's so cold", now),
            ChatMessage(3, true, "text", "Welcome to the club", now, "seen"),
            ChatMessage(4, true, "text", "Hey", now, "delivered"),
            ChatMessage(5, false, "text", "Can you send me the playlist from last night?", now),
            ChatMessage(6, true, "text", "Sure, one second.\nHere you go", now, "sent"),
            ChatMessage(7, true, "song", "missing", now, "seen"),
            ChatMessage(8, true, "text", "https://example.org/" + "abcdef".repeat(10), now, "seen"),
        )
        compose.setContent {
            DowntifyTheme(darkTheme = dark) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    samples.forEachIndexed { i, message ->
                        Bubble(message, api, null, {}, {}, {}, first = message.mine != samples.getOrNull(i - 1)?.mine)
                    }
                }
            }
        }
        compose.waitForIdle()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "chat-$dark.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        val short = compose.onNodeWithText("Hey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val receipt = compose.onNodeWithContentDescription("Delivered", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Receipt belongs beside the text", receipt.left > short.right && receipt.center.y in short.top..short.bottom)
        val multi = compose.onNodeWithText(samples[5].body, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val sent = compose.onNodeWithContentDescription("Sent", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Receipt fits on last line", sent.center.y in multi.center.y..multi.bottom)
        compose.onAllNodesWithContentDescription("Seen").assertCountEquals(3)
    }

    @Test fun largeFontMovesReceiptBelowAFullLine() {
        val body = "Can you send"
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.5f)) {
                    Box(Modifier.width(224.dp)) {
                        Bubble(ChatMessage(1, true, "text", body, 0, "seen"), api, null, {}, {}, {})
                    }
                }
            }
        }
        val text = compose.onNodeWithText(body, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val ticks = compose.onNodeWithContentDescription("Seen", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("No overlap at large font settings", ticks.top >= text.bottom)
        assertTrue(ticks.right <= 224f)
    }
}
