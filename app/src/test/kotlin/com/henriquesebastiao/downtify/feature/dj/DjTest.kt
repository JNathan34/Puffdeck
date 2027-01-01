package com.henriquesebastiao.downtify.feature.dj

import androidx.compose.runtime.mutableStateOf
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
        capture("attached")
        compose.onNodeWithText("More like this one").performImeAction()
        assertEquals("More like this one", sent)
        compose.onNodeWithContentDescription("Detach Afterglow").performClick()
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
    }
}
