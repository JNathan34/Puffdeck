package com.henriquesebastiao.downtify.feature.share

import android.content.Intent
import com.henriquesebastiao.downtify.core.data.settings.Look
import com.henriquesebastiao.downtify.core.data.settings.Backdrop
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import com.henriquesebastiao.downtify.core.network.dto.PlaylistSharing
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.ui.common.PreviewData
import io.mockk.*
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class ShareSheetTest {
    @get:Rule val compose = createComposeRule()
    private val base = "https://music.example.test/sound"
    private val item = MusicShare(ShareKind.Playlist, "Rock & R&B / #1 🎵", "Weekend drive", "14 songs")
    private val friends = listOf(
        Person(2, "Kai", "friend", "kai", latest = 10),
        Person(3, "Incoming", "request", latest = 99),
        Person(4, "Amelia", "friend", "bluebird", latest = 33),
        Person(5, "Outgoing", "pending"),
        Person(6, "Alex", "friend", "alex"),
        Person(7, "Sam", "friend", "sam"),
        Person(8, "Charlotte", "friend", "charlotte"),
    )

    @Test fun aLookOffersFriendsAndAPortableCodeWithoutTheImage() {
        val look = Look(accent = 0xFFA487, secondary = 0xD3247D, backdrop = Backdrop.Photo,
            photo = "4832d414-93fe-449d-ac71-13ad2f00d921.gif")
        val theme = MusicShare.look(look, "Sunset")
        assertEquals(look.copy(photo = null, backdrop = Backdrop.Solid), Look.parseCode(theme.link(base)))
        assertEquals(theme.link(base), theme.text(base))
        render(friends, theme)
        compose.onNodeWithText("Copy link").assertDoesNotExist()
        compose.onNodeWithText("Copy code").performClick()
        assertTrue(copied)
        preview("look")
        compose.onNodeWithText("Amelia").performClick()
        compose.onNodeWithText("Send to Amelia").performClick()
        assertEquals(4, sent)
    }

    @Test fun shareLinksRespectProxyPathsAndSpecialCharacters() {
        val link = item.link(base)
        assertEquals("/sound/library/playlist", Uri.parse(link).path)
        assertEquals(item.id, Uri.parse(link).getQueryParameter("name"))
        assertEquals(SharedCollection(true, item.id), sharedCollection(item.text(base), base))
        assertNull(sharedCollection(item.text(base + ".bad"), base))
        val album = MusicShare(ShareKind.Album, "album", "A + B", "Björk & Friends")
        assertEquals("Björk & Friends", Uri.parse(album.link(base)).getQueryParameter("artist"))
        assertEquals(SharedCollection(false, "album"), sharedCollection(album.text(base), base))
        assertEquals(base + "/library/tracks?track=t1", MusicShare.song(PreviewData.tracks.first()).link(base))
        assertEquals("https://music.youtube.com/watch?v=video", item.copy(kind = ShareKind.Song, videoId = "video").link(base))
    }

    @Test fun shortcutsUseInstalledHandlersInPriorityOrder() {
        val packages = setOf("com.discord", "com.snapchat.android", "sms", "com.whatsapp", "unrelated")
        assertEquals(listOf("com.whatsapp", "com.snapchat.android", "sms", "com.discord"), shortcuts(packages, "sms"))
        val send = shareIntent(item.text(base), "com.whatsapp")
        assertEquals("com.whatsapp", send.`package`)
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(item.text(base), send.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun friendOnlySharePreservesAccessAndSendsTheNativeSong() = runBlocking {
        val repo = mockk<LibraryRepository>()
        val api = mockk<PuffdeckApi>()
        val factory = mockk<ApiFactory>()
        val owner = Session(base, "srv", "Test", "device", "token")
        val server = mockk<ServerRepository>()
        every { server.session } returns MutableStateFlow(owner)
        every { factory.puffdeck(base) } returns api
        coEvery { api.command(any()) } returns SocialState(people = friends)
        val model = ShareViewModel(server, factory, repo)
        assertEquals(listOf(4, 2, 6, 7, 8), model.friends(owner).map { it.id })
        coEvery { repo.playlistDetails(item.id) } returns PlaylistDto(
            item.id, mine = true, visibility = "shared", sharedWith = listOf("previous"),
        )
        coEvery { repo.sharePlaylist(any()) } answers { firstArg() }
        val theme = MusicShare.look(Look(accent = 0xFA4100), "Sunset")
        model.send(owner, theme, friends.first())
        coVerify { api.command(SocialCommand("message", peer = 2, text = theme.id)) }
        model.send(owner, item, friends.first())
        coVerify { repo.sharePlaylist(PlaylistSharing(item.id, "shared", listOf("previous", "kai"))) }
        coVerify { api.command(SocialCommand("message", peer = 2, text = item.text(base))) }
        model.send(owner, MusicShare.song(PreviewData.tracks.first()), friends.first())
        coVerify { api.command(SocialCommand("send", peer = 2, track = "t1")) }
        assertTrue(runCatching { model.send(owner, item, friends[1]) }.isFailure)
        coVerify(exactly = 0) { api.command(match { it.peer == 3 }) }
        coEvery { repo.playlistDetails(item.id) } returns PlaylistDto(item.id, mine = false)
        assertTrue(runCatching { model.send(owner, item, friends.first()) }.exceptionOrNull() is ShareProblem)
    }

    private var sent = 0
    private var copied = false
    private var app = ""
    private fun render(people: List<Person>, item: MusicShare = this.item) {
        val apps = listOf("WhatsApp", "Snapchat", "Messages", "Telegram").mapIndexed { index, name ->
            val icon = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            icon.eraseColor(listOf(0xff22ca64, 0xffffef00, 0xff2472fa, 0xff239ced)[index].toInt())
            ShareApp(name, name, icon.asImageBitmap())
        }
        compose.setContent {
            DowntifyTheme(darkTheme = true, groove = true) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
                    ShareContent(item, people, apps, false, null, {}, { copied = true },
                        { app = it?.label ?: "More" }, { sent = it.id })
                }
            }
        }
    }

    private fun preview(name: String) {
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "share-" + name + ".png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun searchMatchesOnlyFriendsByNameOrHandleAndRequiresConfirmation() {
        render(friends)
        compose.onNodeWithText("Incoming").assertDoesNotExist()
        compose.onNodeWithText("Outgoing").assertDoesNotExist()
        compose.onNodeWithText("Amelia").assertIsDisplayed()
        preview("friends")
        compose.onNodeWithText("Search").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("@BLUE")
        compose.onNodeWithText("Kai").assertDoesNotExist()
        compose.onNodeWithText("Amelia").performClick()
        assertEquals(0, sent)
        preview("search")
        compose.onNodeWithText("Send to Amelia").performClick()
        assertEquals(4, sent)
    }

    @Test fun noAcceptedFriendsHidesTheWholeRowButKeepsCopyAndExternalTargets() {
        render(friends.filterNot { it.state == "friend" })
        compose.onNodeWithText("Search").assertDoesNotExist()
        compose.onNodeWithText("On this server").assertDoesNotExist()
        preview("empty")
        compose.onNodeWithText("Copy link").performClick()
        assertTrue(copied)
        compose.onNodeWithText("Snapchat").performClick()
        assertEquals("Snapchat", app)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        compose.onNodeWithText("More").performClick()
        assertEquals("More", app)
    }
}
