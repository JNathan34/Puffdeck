package com.henriquesebastiao.downtify.feature.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.NBSP
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.StreamFormat
import com.henriquesebastiao.downtify.core.model.StreamQuality
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A library track on Now Playing: where it plays from, what the file is, and nothing else in the way. */
@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class NowPlayingTrackTest {
    @get:Rule
    val compose = createComposeRule()

    // FLAC, 44.1 kHz, 912 kbps.
    private val track = PreviewData.tracks[1]

    private fun show(state: PlayerState, actions: NowPlayingActions = NowPlayingActions()) {
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(state = state, isLiked = false, actions = actions)
            }
        }
    }

    private fun playing(quality: StreamQuality? = StreamQuality.Original, context: PlaybackContext? = null) =
        PlayerState(
            track = track,
            isPlaying = true,
            positionMs = 70_000,
            durationMs = 239_000,
            quality = quality,
            context = context,
        )

    @Test fun artistNameOpensCatalogueWithLocalFallback() {
        var selected: ArtistCredit? = null
        show(playing(), NowPlayingActions(onGoToArtist = { selected = it }))
        compose.onNodeWithText(track.displayArtist).performClick()
        assertEquals(ArtistCredit(track.displayArtist, libraryId = track.artistId, songTitle = track.displayTitle), selected)
    }

    @Test fun overflowOpensJamAndExposesPlayerActions() {
        var started = false
        show(playing(), NowPlayingActions(onJam = { started = true }))
        compose.onNodeWithContentDescription("More options").performClick()
        listOf("Queue", "Lyrics", "Sleep timer", "Share", "Audio output").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNodeWithText("Start a Jam").performClick()
        assertEquals(true, started)
    }

    private fun select(label: String, value: Int) {
        compose.onNodeWithContentDescription(label).performSemanticsAction(SemanticsActions.SetProgress) {
            it(value.toFloat())
        }
        compose.waitForIdle()
    }

    @Test
    fun timerSendsExactSecondsAndRejectsZero() {
        var duration = -1
        show(playing(), NowPlayingActions(onSleepTimer = { duration = it }))
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Sleep timer").performClick()
        select("Minutes", 0)
        compose.onNodeWithText("Set timer").assertIsNotEnabled()
        select("Hours", 1)
        select("Minutes", 10)
        select("Seconds", 23)
        compose.onNodeWithText("Set timer").performClick()
        assertEquals(4223, duration)
    }

    @Test
    fun draggingSecondsLeavesOtherWheelsInPlace() {
        var duration = -1
        show(playing(), NowPlayingActions(onSleepTimer = { duration = it }))
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Sleep timer").performClick()
        compose.onNodeWithContentDescription("Seconds").performTouchInput {
            swipeUp(startY = height * 0.7f, endY = height * 0.45f, durationMillis = 650)
        }
        compose.waitForIdle()
        compose.onNodeWithText("Set timer").performClick()
        assertEquals(true, duration in 1801..1859)
    }

    @Test
    fun tappingNextSecondUpdatesActiveTimer() {
        var duration = -1
        compose.setContent { DowntifyTheme { TimerDialog(3752, {}, { duration = it }) } }
        compose.onNodeWithContentDescription("Seconds").performTouchInput {
            click(Offset(centerX, height * 0.7f))
        }
        compose.waitForIdle()
        compose.onNodeWithText("Set timer").performClick()
        assertEquals(3753, duration)
    }

    @Test
    fun canCancelActiveTimer() {
        var duration = -1
        compose.setContent { DowntifyTheme { TimerDialog(70, {}, { duration = it }) } }
        compose.onNodeWithText("Close").assertIsDisplayed()
        compose.onNodeWithText("Cancel timer").performClick()
        assertEquals(0, duration)
    }

    @Test
    fun fileFormatIsHidden() {
        show(playing())
        compose.onNodeWithText("Streaming from", substring = true).assertDoesNotExist()
        compose.onNodeWithText("44.1${NBSP}kHz · 912${NBSP}kbps · FLAC").assertDoesNotExist()
    }

    @Test
    fun convertedFormatIsHidden() {
        show(playing(quality = StreamQuality(StreamFormat.Opus, 160)))
        compose.onNodeWithText("160${NBSP}kbps · OPUS").assertDoesNotExist()
    }

    @Test
    fun theWholeLibraryIsJustNowPlaying() {
        show(playing(context = PlaybackContext(PlaybackContextType.Songs, "", "")))
        compose.onNodeWithText("Now playing").assertIsDisplayed()
    }

    @Test
    fun anAlbumSaysWhereItPlaysFromAndOpensIt() {
        val album = PlaybackContext(PlaybackContextType.Album, "alb-Glass Harbor", "Glass Harbor")
        var opened: PlaybackContext? = null
        show(playing(context = album), NowPlayingActions(onOpenContext = { opened = it }))
        compose.onNodeWithText("PLAYING FROM ALBUM").assertIsDisplayed()
        compose.onNodeWithText("Now playing").assertDoesNotExist()
        compose.onNodeWithText("Glass Harbor").performClick()
        assertEquals(album, opened)
    }

    @Test
    fun thePlayerHasOutputAndKeepsTimerInMenu() {
        show(playing())
        compose.onNodeWithContentDescription("Add to Liked songs").assertIsDisplayed()
        compose.onNodeWithContentDescription("More options").assertIsDisplayed()
        compose.onNodeWithContentDescription("Audio output").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sleep timer").assertDoesNotExist()
        compose.onNodeWithContentDescription("Tracks like ${track.displayTitle}").assertDoesNotExist()
    }
}
