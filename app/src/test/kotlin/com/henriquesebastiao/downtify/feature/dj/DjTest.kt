package com.henriquesebastiao.downtify.feature.dj

import com.henriquesebastiao.downtify.feature.settings.SettingsScreen
import com.henriquesebastiao.downtify.feature.settings.SettingsUiState
import com.henriquesebastiao.downtify.feature.settings.SettingsActions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.henriquesebastiao.downtify.core.network.DjEntry
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.DjReply
import com.henriquesebastiao.downtify.core.network.DjSong
import com.henriquesebastiao.downtify.ui.common.PreviewData
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class DjTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longChatsKeepTheFirstRequestAndRecentSongReferences() {
        val track = PreviewData.tracks.first()
        val lines = (0..40).map { Line("Turn " + it, it % 2 == 0, listOf(track.card())) }
        val turns = lines.context()
        assertEquals(12, turns.size)
        assertEquals("Turn 0", turns.first().text)
        assertEquals("Turn 30", turns[1].text)
        assertEquals("listener", turns.last().role)
        assertEquals(listOf("Kenji Aoki — Low Tide"), turns.last().songs)
    }

    @Test fun picksRespectSourceAndOnlyTrustLocalIndices() {
        val tracks = PreviewData.tracks
        val library = LibrarySnapshot(tracks)
        val draft = DjReply(songs = listOf(
            DjSong(0, "Wrong title"), DjSong(0), DjSong(215),
            DjSong(-1, "New song", "Artist"),
            DjSong(-1, tracks[1].displayTitle, tracks[1].displayArtist),
        ))
        val liked = picks(draft, listOf(tracks.first()), library, "liked")
        assertEquals(listOf(tracks.first().id), liked.map { it.id })
        assertEquals(listOf(tracks.first().id, null, tracks[1].id),
            picks(draft, tracks, library, "downloads").map { it.id })
    }

    @Test fun connectQuestionsAndPreview() {
        val state = mutableStateOf(DjState())
        var tapped = ""
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) {
                DjContent(state.value, {}, {}, { tapped = it }, { tapped = it }, {}, {})
            }
        }
        fun capture(name: String) {
            compose.waitForIdle()
            System.getenv("SOUND_PREVIEWS")?.let { dir ->
                File(dir, "dj-" + name + ".png").outputStream().use {
                    compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        compose.onNodeWithContentDescription("AI DJ settings").assertDoesNotExist()
        capture("start")
        compose.onNodeWithText("Connect ChatGPT").performScrollTo().performClick()
        assertEquals("connect", tapped)
        state.value = DjState(linked = true)
        capture("ready")
        compose.onNodeWithText("Ask AI DJ…").performTextInput("Make me a party mix")
        compose.onNodeWithContentDescription("Send").performClick()
        assertEquals("Make me a party mix", tapped)
        val lines = listOf(Line(tapped, true), Line("Where should I look for songs?"))
        state.value = DjState(linked = true, lines = lines, choices = sources.keys.toList())
        capture("source")
        compose.onNodeWithText("Library only").performClick()
        assertEquals("Library only", tapped)
        state.value = DjState(linked = true, source = "library", lines = lines + Line(tapped, true) +
            Line("What should we start with?"), choices = listOf("Disco classics", "Early 2000s", "Current pop"))
        capture("ask")
        compose.onNodeWithText("Disco classics").performClick()
        assertEquals("Disco classics", tapped)
        state.value = state.value.copy(lines = state.value.lines + Line(tapped, true) + Line("A warm start and a big finish."),
            choices = emptyList(), title = "After Hours", target = 3, draftIndex = state.value.lines.size + 1,
            songs = PreviewData.tracks.take(3).map { Pick(it.displayTitle, it.displayArtist, it.id) })
        capture("draft")
        compose.onNodeWithText("Review playlist").performScrollTo().performClick()
        compose.onNodeWithText("Create playlist").assertIsDisplayed().performClick()
        assertEquals("save", tapped)
    }

    @Test fun attachSearchPlayAndTypeInsteadOfTapping() {
        val tracks = PreviewData.tracks
        val state = mutableStateOf(DjState(linked = true, lines = listOf(
            Line("What goes with this?", true, listOf(tracks.first().card())),
            Line("Try these two for a late drive. Should I keep it mellow?", cards = tracks.takeLast(2).map { it.card() }),
        ), choices = listOf("Keep it mellow", "More energy", "Make a mix")))
        var played: Pick? = null
        var sent = ""
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) {
                DjContent(state.value, {}, {}, {}, { sent = it }, {}, {}, tracks,
                    attach = { state.value = state.value.copy(attachments = listOf(it.card())) },
                    detach = { state.value = state.value.copy(attachments = emptyList()) },
                    play = { played = it })
            }
        }
        fun capture(name: String) {
            compose.waitForIdle()
            System.getenv("SOUND_PREVIEWS")?.let { dir ->
                File(dir, name + ".png").outputStream().use {
                    compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        capture("conversation")
        compose.onNodeWithContentDescription("Play Midnight Atlas").performClick()
        assertEquals(tracks.last().card(), played)
        compose.onNodeWithContentDescription("Attach songs").performClick()
        compose.onNodeWithText("Search songs or artists").performTextInput("Rivera")
        compose.onNodeWithContentDescription("Select Afterglow").performClick()
        compose.onNodeWithText("Done (1/6)").performClick()
        compose.onNodeWithContentDescription("Detach Afterglow").assertExists()
        compose.onNodeWithText("Ask AI DJ…").performTextInput("More like this one")
        compose.mainClock.advanceTimeBy(500)
        capture("attached")
        compose.onNodeWithText("More like this one").performImeAction()
        assertEquals("More like this one", sent)
        compose.onNodeWithContentDescription("Detach Afterglow").performClick()
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Voice typing").assertIsEnabled()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            File(dir, "dj-" + name + ".png").outputStream().use {
                compose.onRoot().captureToImage().asAndroidBitmap()
                    .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun handoffOnlyOnceAndProtectNewClipboardContent() {
        val state = mutableStateOf(DjState(checking = true))
        val clipboard = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSystemService(android.content.ClipboardManager::class.java)!!
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened.add(uri) }
        }
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) {
                CompositionLocalProvider(LocalUriHandler provides handler) {
                    DjContent(state.value, {}, {}, {}, {}, {}, {}, takeHandoff = { true })
                }
            }
        }
        compose.onNodeWithText("Connect ChatGPT").assertDoesNotExist()
        shot("loading")
        state.value = DjState(busy = "Waiting for ChatGPT…", code = "EXAM-PLE")
        shot("code")
        val app = org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication())
        if (opened.isEmpty()) opened.add(app.nextStartedActivity.dataString!!)
        assertEquals(listOf(deviceLogin), opened)
        assertEquals("EXAMPLE", clipboard.primaryClip!!.getItemAt(0).text)
        assertEquals(true, clipboard.primaryClipDescription!!.extras!!.getBoolean("android.content.extra.IS_SENSITIVE"))
        state.value = state.value.copy(busy = "Waiting…")
        compose.waitForIdle()
        assertEquals(1, opened.size)
        assertEquals(null, app.nextStartedActivity)
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("New", "Keep"))
        state.value = DjState(linked = true)
        compose.waitForIdle()
        assertEquals("Keep", clipboard.primaryClip!!.getItemAt(0).text)
        copyCode(clipboard, "test")
        clearCode(clipboard, "test")
        assertEquals(false, clipboard.hasPrimaryClip())
    }

    @Test fun oldChatsCanBeReadBeforePairingThisPhone() {
        compose.setContent {
            DowntifyTheme {
                DjContent(DjState(lines = listOf(Line("Earlier request", true), Line("Saved reply"))),
                    {}, {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Saved reply").assertIsDisplayed()
        compose.onNodeWithText("Connect ChatGPT to reply").assertIsDisplayed()
        compose.onNodeWithText("Ask AI DJ…").assertDoesNotExist()
    }

    @Test fun phoneSettings() {
        val state = mutableStateOf(DjState(linked = true))
        var event = ""
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                SettingsScreen(SettingsUiState(), SettingsActions()) {
                    DjSettings(state.value, { event = it }, {})
                }
            }
        }
        compose.onNodeWithText("Use my listening history").assertDoesNotExist()
        compose.onNodeWithText("AI").performScrollTo().performClick()
        shot("preferences")
        compose.onNodeWithText("Use my listening history").performClick()
        assertEquals("personal", event)
        state.value = state.value.copy(personal = false)
        compose.onNodeWithText("Include liked songs").assertIsNotEnabled()
        compose.onNodeWithText("Suggested replies").performClick()
        assertEquals("suggestions", event)
        compose.onNodeWithText("Disconnect ChatGPT").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals("suggestions", event)
    }

    @Test fun settingsOpenAndResumeOneSignIn() {
        val state = mutableStateOf(DjState())
        val events = mutableListOf<String>()
        compose.setContent {
            DowntifyTheme {
                SettingsScreen(SettingsUiState(), SettingsActions()) {
                    DjSettings(state.value, { events.add(it) }) { events.add("open") }
                }
            }
        }
        compose.onNodeWithText("AI").performScrollTo().performClick()
        compose.onNodeWithText("Connect ChatGPT").performClick()
        state.value = state.value.copy(busy = "Waiting for ChatGPT…")
        compose.onNodeWithText("Continue sign-in").performClick()
        state.value = DjState(linked = true)
        compose.onNodeWithText("Open AI DJ").performClick()
        assertEquals(listOf("connect", "open", "open", "open"), events)
        compose.onNodeWithText("Disconnect ChatGPT").performScrollTo().performClick()
        compose.onNodeWithText("Disconnect").performClick()
        assertEquals("disconnect", events.last())
    }

    @Test fun phoneChats() = chats(true)
    @Config(qualifiers = "w800dp-h1024dp-mdpi", sdk = [34])
    @Test fun lightTabletChats() = chats(false)

    private fun chats(dark: Boolean) {
        var event = ""
        compose.setContent {
            DowntifyTheme(groove = dark, darkTheme = dark) {
                DjContent(DjState(linked = true, chatId = "0", chats = chats), {}, {}, { event = it }, {}, {}, {})
            }
        }
        compose.onNodeWithContentDescription("Previous chats").performClick()
        assertEquals("list", event)
        compose.onNodeWithText("Search chat titles").performTextInput("party")
        compose.onNodeWithText(chats[0].title).assertDoesNotExist()
        compose.onNodeWithText(chats[1].title).performClick()
        assertEquals("read:1", event)
        compose.onNodeWithContentDescription("Delete " + chats[1].title).performClick()
        assertEquals("read:1", event)
        compose.onNodeWithText("Delete").performClick()
        assertEquals("delete:1", event)
    }

    private val chats = listOf("Songs for a late drive", "Friday night party mix", "More like Afterglow",
            "Which artists do I play most?", "What is dream pop?").mapIndexed { index, title ->
                DjEntry(index.toString(), title, 1L, 1798761600000L - index * 95000000L)
            }

    // Robolectric captures the window behind platform dialogs. Render the same panel
    // content in the test window for screenshots, test real dialogs separately above.
    @Test fun phonePanels() = panels(true)

    @Config(qualifiers = "w800dp-h1024dp-mdpi", sdk = [34])
    @Test fun tabletPanels() = panels(false)

    private fun panels(dark: Boolean) {
        val settings = mutableStateOf(true)
        val state = DjState(linked = true, djName = "Nova", chatId = "0", chats = chats)
        compose.setContent {
            DowntifyTheme(groove = dark, darkTheme = dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(Modifier.widthIn(max = 640.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.extraLarge) {
                            if (settings.value) DjSettings(state, {}, {}) else PreviousChats(state, {}, {})
                        }
                    }
                }
            }
        }
        shot(if (dark) "settings" else "tablet-settings")
        settings.value = false
        shot(if (dark) "history" else "tablet")
    }
}
