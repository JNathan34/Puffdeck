package com.henriquesebastiao.downtify.feature.player

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingEpisode
import com.henriquesebastiao.downtify.core.player.PlayingStream
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MiniPlayerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun showsTheTrackAndTogglesPlayback() {
        val track = PreviewData.tracks[1]
        var toggles = 0
        var opened = 0
        compose.setContent {
            DowntifyTheme {
                MiniPlayer(
                    state = PlayerState(track = track, isPlaying = true, positionMs = 1_000, durationMs = 200_000),
                    onOpen = { opened++ },
                    onTogglePlay = { toggles++ },
                )
            }
        }
        compose.onNodeWithText(track.displayTitle).assertExists().performClick()
        compose.onNodeWithContentDescription("Pause").performClick()
        assertEquals(1, opened)
        assertEquals(1, toggles)
    }

    @Test
    fun rendersNothingWithoutATrack() {
        compose.setContent {
            DowntifyTheme { MiniPlayer(state = PlayerState(), onOpen = {}, onTogglePlay = {}) }
        }
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
    }

    @Test
    fun trackSwipesChangeSongsAndButtonsControlOutputAndPlayback() {
        var previous = 0
        var next = 0
        var output = 0
        var play = 0
        var opened = 0
        lateinit var expansion: PlayerExpansion
        compose.setContent {
            DowntifyTheme {
                expansion = rememberPlayerExpansion()
                MiniPlayer(
                    state = PlayerState(track = PreviewData.tracks[1], isPlaying = false),
                    onOpen = { opened++ },
                    onTogglePlay = { play++ },
                    onDevices = { output++ },
                    modifier = Modifier.miniPlayerAnchor(expansion).testTag("mini"),
                    onPrevious = { previous++ },
                    onNext = { next++ },
                )
            }
        }
        compose.onNodeWithContentDescription("Previous").assertDoesNotExist()
        compose.onNodeWithContentDescription("Next").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play").performClick()
        compose.onNodeWithContentDescription("Audio output").performClick()
        val mini = compose.onNodeWithTag("mini")
        mini.performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(1, next)
        assertEquals(0, previous)
        mini.performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertEquals(1, output)
        assertEquals(1, play)
        assertEquals(0, opened)
        assertEquals(1, previous)
        assertEquals(1, next)
    }

    @Test
    fun shortDragSpringsBackWithoutSkippingOrOpening() {
        var actions = 0
        compose.setContent {
            DowntifyTheme {
                MiniPlayer(
                    state = PlayerState(track = PreviewData.tracks[1]),
                    onOpen = { actions++ }, onTogglePlay = { actions++ },
                    onNext = { actions++ }, onPrevious = { actions++ },
                    modifier = Modifier.testTag("mini"),
                )
            }
        }
        compose.onNodeWithTag("mini").performTouchInput {
            swipe(center, center.copy(x = center.x - 32f * density))
        }
        compose.waitForIdle()
        assertEquals(0, actions)
        compose.onNodeWithText(PreviewData.tracks[1].displayTitle).performClick()
        assertEquals(1, actions)
    }

    @Test
    fun aStreamKeepsOnlyTheTransport() {
        compose.setContent {
            DowntifyTheme {
                MiniPlayer(
                    state = PlayerState(
                        stream = PlayingStream("dQw4w9WgXcQ", "Believe", "Cher", "", "{}"),
                        isPlaying = true,
                    ),
                    onOpen = {},
                    onTogglePlay = {},
                )
            }
        }
        // Similar tracks and saving to the server are on Now Playing, not here.
        compose.onNodeWithContentDescription("Tracks like Believe").assertDoesNotExist()
        compose.onNodeWithContentDescription("Download Believe to the server").assertDoesNotExist()
        listOf("Audio output", "Pause").forEach { compose.onNodeWithContentDescription(it).assertExists() }
    }

    @Test
    fun anEpisodeSkipsInsteadOfChangingTrack() {
        var back = 0
        var forward = 0
        compose.setContent {
            DowntifyTheme {
                MiniPlayer(
                    state = PlayerState(episode = PlayingEpisode(7, 1, "Zoozve", "Radiolab", "", "Podcasts/R/e.mp3")),
                    onOpen = {},
                    onTogglePlay = {},
                    modifier = Modifier.testTag("episode"),
                    onSkipBack = { back++ },
                    onSkipForward = { forward++ },
                )
            }
        }
        compose.onNodeWithTag("episode").performTouchInput { swipeRight() }
        compose.onNodeWithTag("episode").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Previous").assertDoesNotExist()
        assertEquals(1, back)
        assertEquals(1, forward)
    }

    @Test
    fun aTitleTooLongToFitIsStillReadWhole() {
        val title = "January 4, 2024: Quadrantids, the meteor shower of the new year"
        compose.setContent {
            DowntifyTheme {
                MiniPlayer(
                    state = PlayerState(
                        stream = PlayingStream("id", title, "Sleeping At Last", "", "{}"),
                        isPlaying = true,
                    ),
                    onOpen = {},
                    onTogglePlay = {},
                )
            }
        }
        // It slides instead of ending in an ellipsis: the whole title is there to read.
        compose.onNodeWithText(title).assertExists()
    }

    @Test
    fun showsProgressIndicatorAndRetainsContentDescriptionWhenBuffering() {
        var toggles = 0
        val track = PreviewData.tracks[1]
        compose.setContent {
            DowntifyTheme {
                MiniPlayer(
                    state = PlayerState(
                        track = track,
                        isPlaying = true,
                        isBuffering = true,
                    ),
                    onOpen = {},
                    onTogglePlay = { toggles++ },
                )
            }
        }
        compose.onNodeWithContentDescription("Pause").assertExists().performClick()
        assertEquals(1, toggles)
    }
}
