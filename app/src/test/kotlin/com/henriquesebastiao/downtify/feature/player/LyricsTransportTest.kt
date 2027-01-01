package com.henriquesebastiao.downtify.feature.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.component.LocalCoverColors
import com.henriquesebastiao.downtify.core.designsystem.component.coverColorScheme
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.LyricLine
import com.henriquesebastiao.downtify.core.model.Lyrics
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class LyricsTransportTest {
    @get:Rule val compose = createComposeRule()
    private val lines = listOf(
        "Slowly the harbour wakes", "Copper wires over the street", "Catch the morning sun",
        "There's a boat at the end of the pier", "Where the water meets the sky",
        "I can see the whole town from here", "And the tide rolling in", "One more turn around the bay",
        "Every window shines", "On the other side", "The last ferry home",
    ).mapIndexed { i, text -> LyricLine(120_000L + i * 4_000L, text) }
    private val lyrics = LyricsState.Loaded("t", Lyrics(lines, ""))
    private val state = PlayerState(
        track = PreviewData.tracks[1], positionMs = 141_650, durationMs = 236_000,
    )

    @Composable
    private fun BlueCover(content: @Composable () -> Unit) {
        DowntifyTheme(darkTheme = true) {
            CompositionLocalProvider(LocalCoverColors provides false) {
                MaterialTheme(colorScheme = coverColorScheme(0xFF0872AC.toInt(), dark = true), content = content)
            }
        }
    }

    @Test fun previewFollowsWrappedLinesAndOpensFromTheWords() {
        var opened = false
        val current = mutableStateOf(state)
        compose.setContent {
            BlueCover {
                Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(16.dp)) {
                        LyricsPreview(lyrics, 0, current.value) { opened = true }
                    }
                }
            }
        }
        screenshot("lyrics-mini")
        compose.onNodeWithText(lines[5].text).assertIsDisplayed().performTouchInput { click() }
        assertTrue(opened)
        current.value = state.copy(positionMs = lines[6].timeMs)
        compose.onNodeWithText(lines[6].text).assertIsDisplayed()
    }

    @Test fun previewGlidesBetweenMeasuredLinesWithoutMovingTheCard() {
        val current = mutableStateOf(state)
        compose.setContent { BlueCover { LyricsPreview(lyrics, 0, current.value) {} } }
        val next = compose.onNodeWithText(lines[6].text, useUnmergedTree = true)
        val header = compose.onNodeWithText("Lyrics").getBoundsInRoot()
        val start = next.getBoundsInRoot().top
        compose.mainClock.autoAdvance = false
        current.value = state.copy(positionMs = lines[6].timeMs)
        repeat(12) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        val middle = next.getBoundsInRoot().top
        compose.mainClock.advanceTimeBy(400)
        val end = next.getBoundsInRoot().top
        assertTrue("Expected glide, got $start, $middle, $end", start > middle && middle > end)
        assertEquals(header, compose.onNodeWithText("Lyrics").getBoundsInRoot())
    }

    @Test fun bothModesKeepControlsBelowLyricsAndSendTransportActions() {
        val actions = mutableListOf<String>()
        val current = mutableStateOf(state.copy(isPlaying = true))
        val controls = NowPlayingActions(
            onPrevious = { actions += "previous" },
            onNext = { actions += "next" },
            onTogglePlay = { current.value = current.value.copy(isPlaying = !current.value.isPlaying) },
            onSeek = { actions += "seek $it" },
        )
        compose.setContent {
            BlueCover { LyricsScreen(lyrics, current.value, controls, onBack = {}) }
        }
        for (mode in listOf("standard", "full")) {
            if (mode == "full") compose.onNodeWithContentDescription("Full screen lyrics").performClick()
            screenshot("lyrics-$mode")
            val seek = compose.onNodeWithContentDescription("Seek")
            val viewport = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(lines[5].text)))
            assertTrue(viewport.getBoundsInRoot().bottom <= seek.getBoundsInRoot().top)
            compose.onNodeWithContentDescription("Previous").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Pause").performClick()
            compose.onNodeWithContentDescription("Play").performClick()
            compose.onNodeWithContentDescription("Next").assertIsDisplayed().performClick()
            seek.performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
            assertEquals(listOf("previous", "next", "seek 118000"), actions)
            actions.clear()
            seek.performTouchInput { swipe(center, center.copy(x = 12f)) }
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            assertEquals("$mode " + seek.printToString(), 1, actions.size)
            assertTrue(actions.single().removePrefix("seek ").toLong() < 20_000)
            actions.clear()
        }
    }

    @Test @Config(qualifiers = "w832dp-h384dp-land-mdpi")
    fun landscapeKeepsTransportBesideTheWords() {
        compose.setContent { BlueCover { LyricsScreen(lyrics, state, NowPlayingActions(), onBack = {}) } }
        compose.onNodeWithContentDescription("Full screen lyrics").performClick()
        screenshot("lyrics-wide")
        val next = compose.onNodeWithContentDescription("Next").assertIsDisplayed()
        val line = compose.onNodeWithText(lines[5].text).assertIsDisplayed()
        assertTrue(next.getBoundsInRoot().right <= line.getBoundsInRoot().left)
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
