package com.henriquesebastiao.downtify.feature.collection

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.player.PlaybackMode
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.TrackActions
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class CollectionLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val tracks = listOf(
        PreviewData.tracks[0].copy(title = "Please Please Please", artist = "Sabrina Carpenter"),
        PreviewData.tracks[5].copy(title = "How Will I Know", artist = "Whitney Houston"),
        PreviewData.tracks[6].copy(title = "The One That Got Away", artist = "Katy Perry"),
    )

    private fun layout(name: String, album: Boolean = false, light: Boolean = false) {
        val playing = mutableStateOf(true)
        val modes = listOf(PlaybackMode.Normal, PlaybackMode.Shuffle, PlaybackMode.Loop)
        val step = mutableStateOf(0)
        val title = if (album) "Glass Harbor" else "Watermelon"
        val state = CollectionUiState(
            loading = false, title = title,
            tracks = if (album) tracks.mapIndexed { i, track -> track.copy(trackNumber = i + 1) } else tracks,
            kind = if (album) CollectionKind.Album else CollectionKind.Playlist,
            playlist = if (album) null else Playlist(title, false, "", tracks.map { it.id }),
            artist = if (album) "Kenji Aoki" else "",
            year = if (album) "2024" else "",
            currentTrackId = tracks[0].id, isCurrentContext = true,
        )
        var queued = ""
        compose.setContent {
            DowntifyTheme(groove = !light, darkTheme = !light) {
                CollectionScreen(
                    state = state.copy(isPlaying = playing.value, mode = modes[step.value]),
                    onBack = {}, onArtist = {}, onPlay = {}, onPlayOrPause = { playing.value = !playing.value },
                    onCycleMode = { step.value = (step.value + 1) % modes.size }, trackActions = TrackActions(onAddToQueue = { queued = it.id }),
                )
            }
        }

        fun button(label: String) = compose.onNodeWithContentDescription(label)
        fun centre(label: String) = button(label).fetchSemanticsNode().boundsInRoot.center.y
        val y = centre("Pause $title")
        assertEquals(y, centre("Download"), 1f)
        assertEquals(y, centre("Shuffle, off"), 1f)
        if (!album) assertEquals(y, centre("Share playlist"), 1f)

        fun checkRows() {
            for (track in tracks) {
                val row = compose.onNodeWithText(track.displayTitle).fetchSemanticsNode().boundsInRoot
                val menu = button("More options for ${track.displayTitle}").fetchSemanticsNode().boundsInRoot
                assertEquals(row.center.y, menu.center.y, 1f)
                check(menu.height >= 48f && menu.width >= 48f) { menu }
                check(row.height in 54f..60f) { row }
            }
        }
        checkRows()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "compact43-$name.png").outputStream().use {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        button("Shuffle, off").assertIsNotSelected().performClick()
        for (label in listOf("Shuffle, on", "Repeat one")) {
            button(label).assertIsSelected()
            assertEquals(y, centre(label), 1f)
            button("Pause $title").assertExists()
            System.getenv("SOUND_PREVIEWS")?.let { dir ->
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                File(dir, "mode-$name-" + step.value + ".png").outputStream().use {
                    image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            button(label).performClick()
        }
        button("Shuffle, off").assertIsNotSelected()
        button("Pause $title").performClick()
        assertEquals(y, centre("Play $title"), 1f)
        checkRows()
        button("More options for ${tracks[0].displayTitle}").performClick()
        compose.onNodeWithText("Add to queue").performClick()
        assertEquals(tracks[0].id, queued)
    }

    @Test fun phonePlaylist() = layout("phone")
    @Test @Config(qualifiers = "w320dp-h720dp-mdpi") fun narrowPhone() = layout("small")
    @Test @Config(qualifiers = "w800dp-h900dp-mdpi") fun tabletAlbum() = layout("tablet", album = true, light = true)
}
