package com.henriquesebastiao.downtify.ui.common

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class TrackItemTest {
    @get:Rule
    val compose = createComposeRule()

    private val track = PreviewData.tracks[1]

    @Test
    fun theRowPlaysAndTheRoundButtonOpensTheMenuInstead() {
        var plays = 0
        var queued = 0
        compose.setContent {
            DowntifyTheme {
                TrackItem(
                    track = track,
                    onClick = { plays++ },
                    actions = TrackActions(onAddToQueue = { queued++ }),
                )
            }
        }
        compose.onNodeWithText(track.displayTitle).performClick()
        assertEquals(1, plays)
        compose.onNodeWithContentDescription("More options for ${track.displayTitle}").performClick()
        compose.onNodeWithText("Add to queue").performClick()
        assertEquals(1, queued)
        assertEquals(1, plays)
    }

    @Test
    fun swipingAcrossSongsChangesPageUnlessQueueGestureIsEnabled() {
        val enabled = mutableStateOf(false)
        var queued = 0
        compose.setContent {
            DowntifyTheme {
                CompositionLocalProvider(LocalSwipeToQueueEnabled provides enabled.value) {
                    val pager = rememberPagerState(initialPage = 1) { 2 }
                    HorizontalPager(state = pager, modifier = Modifier.testTag("pages")) { page ->
                        if (page == 0) Text("Previous page")
                        else TrackItem(
                            track = track, onClick = {}, compact = true,
                            actions = TrackActions(onAddToQueue = { queued++ }),
                        )
                    }
                }
            }
        }
        val pages = compose.onNodeWithTag("pages")
        pages.performTouchInput { swipeRight() }
        compose.onNodeWithText("Previous page").assertIsDisplayed()
        assertEquals(0, queued)
        pages.performTouchInput { swipeLeft() }
        compose.onNodeWithText(track.displayTitle).assertIsDisplayed()

        compose.runOnIdle { enabled.value = true }
        pages.performTouchInput { swipeRight() }
        compose.onNodeWithText(track.displayTitle).assertIsDisplayed()
        assertEquals(1, queued)

        compose.runOnIdle { enabled.value = false }
        pages.performTouchInput { swipeRight() }
        compose.onNodeWithText("Previous page").assertIsDisplayed()
        assertEquals(1, queued)
    }

    @Test
    fun aDownloadedSongSaysSo() {
        compose.setContent { DowntifyTheme { TrackItem(track = track, onClick = {}, downloaded = true) } }
        compose.onNodeWithContentDescription("Downloaded").assertExists()
    }
}
