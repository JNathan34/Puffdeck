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
        compose.onNodeWithText("Describe your playlist").performTextInput("Make me a party mix")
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
            choices = emptyList(), title = "After Hours", target = 3,
            songs = PreviewData.tracks.take(3).map { Pick(it.displayTitle, it.displayArtist, it.id) })
        capture("draft")
        compose.onNodeWithText("Create playlist").performScrollTo().performClick()
        assertEquals("save", tapped)
    }
}
