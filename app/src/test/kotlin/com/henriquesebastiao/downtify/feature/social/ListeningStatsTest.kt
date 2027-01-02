package com.henriquesebastiao.downtify.feature.social

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.listens.*
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.ui.common.PreviewData
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w384dp-h832dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class ListeningStatsTest {
    @get:Rule val compose = createComposeRule()
    private val tracks = PreviewData.tracks
    private val library = LibrarySnapshot(tracks)
    private val counts = listOf(3, 9, 7, 14, 6, 0, 3, 12, 10, 5, 6, 11, 2, 16, 13,
        10, 6, 0, 5, 8, 12, 8, 3, 0, 13, 7, 10, 4, 15, 6)
    private val report = Listening(
        counts.sum(), 46_740, 28, 86,
        tracks.distinctBy { it.artist }.mapIndexed { i, t -> Ranking(t.artist, 52 - i * 8, t.id, t.artist) },
        tracks.mapIndexed { i, t -> Ranking(t.title, 24 - i * 3, t.id, t.artist) },
        ActivitySeries(Interval.Day, counts.mapIndexed { i, count -> PlayCount(LocalDate.of(2026, 6, i + 1), count) }),
    )
    private var period = 0
    private var artist = ""
    private var selected = ""
    private var refreshed = false

    private fun render(data: Listening?, days: Int = 30, light: Boolean = false, scale: Float = 1f, failed: Boolean = false) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                DowntifyTheme(groove = !light, darkTheme = !light) {
                    ListeningStatsScreen(
                        days, data, library, failed, {}, { period = it }, { refreshed = true },
                        { queue, index -> selected = queue[index].id }, { name, _ -> artist = name },
                    )
                }
            }
        }
    }

    private fun capture(name: String) {
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "stats46-$name.png").outputStream().use {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun friendsLeaderboardWorksWithoutPersonalHistory() {
        val board = listOf(
            com.henriquesebastiao.downtify.core.network.Leader(2, "Alex", "", false, 82, 15000, 1),
            com.henriquesebastiao.downtify.core.network.Leader(1, "Sam", "", true, 65, 12500, 2),
            com.henriquesebastiao.downtify.core.network.Leader(3, "Jo", "", false, 37, 7630, 3)
        )
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                val comparing = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                ListeningStatsScreen(7, null, library, false, {}, { period = it }, {}, { _, _ -> }, { _, _ -> },
                    comparing = comparing.value, onCompare = { comparing.value = it }, leaders = board)
            }
        }
        compose.onNodeWithText("Leaderboard").performClick()
        compose.onNodeWithText("You’re #2 of 3").assertIsDisplayed()
        compose.onNodeWithText("17 plays to catch Alex").assertIsDisplayed()
        compose.onNodeWithText("You").assertIsDisplayed()
        capture("friends")
        compose.onNodeWithText("All time").performClick()
        assertEquals(0, period)
        compose.onNodeWithText("My stats").performClick()
        compose.onNodeWithText("You").assertDoesNotExist()
    }

    @Test fun chartAndRankings() {
        render(report)
        compose.onNodeWithText("30 days").assertIsSelected()
        compose.onNodeWithText("14 Jun · 16 plays").assertExists()
        capture("overview")
        val chart = compose.onNodeWithContentDescription("Daily plays")
        chart.performTouchInput { click(center.copy(x = 1f)) }
        compose.onNodeWithText("1 Jun · 3 plays").assertExists()
        chart.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Top songs").assertIsSelected()
        compose.onNodeWithText(tracks[1].title).performScrollTo().performClick()
        assertEquals(tracks[1].id, selected)
        compose.onNodeWithText("Top artists").performClick()
        compose.onNodeWithText("Top artists").assertIsSelected()
        compose.onNodeWithText(tracks.first().artist).performClick()
        assertEquals(tracks.first().artist, artist)
        capture("artists")
        compose.onNodeWithText("7 days").performClick()
        assertEquals(7, period)
        compose.onNodeWithContentDescription("Refresh listening stats").performClick()
        assertEquals(true, refreshed)
    }

    @Test @Config(qualifiers = "en-w320dp-h740dp-mdpi")
    fun largeTypeWeek() {
        render(report.copy(activity = report.activity.copy(counts = report.activity.counts.takeLast(7))),
            days = 7, light = true, scale = 1.3f)
        compose.onNodeWithText("7 days").assertIsSelected()
        capture("week")
        compose.onNodeWithText("Top artists").performScrollTo().performClick()
        compose.onNodeWithText("Top artists").assertIsSelected()
    }

    @Test fun longHistory() {
        val years = listOf(2024, 2025, 2026).mapIndexed { i, year ->
            PlayCount(LocalDate.of(year, 1, 1), 4_930 * (i + 1))
        }
        render(report.copy(
            seconds = 8_999_999L, plays = 29_580, activity = ActivitySeries(Interval.Year, years),
            topTracks = listOf(Ranking("A track removed from the library", 300, "gone", "Artist")) + report.topTracks,
        ), days = 0)
        compose.onNodeWithText("Yearly plays").assertExists()
        compose.onNodeWithText("All time").assertIsSelected()
        compose.onNodeWithText("A track removed from the library").assertHasNoClickAction()
        compose.onNodeWithText(tracks[0].title).performClick()
        assertEquals(tracks[0].id, selected)
        capture("long")
    }

    @Test fun noPlays() {
        render(report.copy(plays = 0))
        compose.onNodeWithText("No plays yet").assertExists()
        compose.onNodeWithText("Top songs").assertDoesNotExist()
        capture("empty")
        compose.onNodeWithText("View all time").performClick()
        assertEquals(0, period)
    }

    @Test fun retry() {
        render(null, failed = true)
        compose.onNodeWithContentDescription("Refresh listening stats").performClick()
        assertEquals(true, refreshed)
    }

    @Test @Config(qualifiers = "en-w840dp-h660dp-mdpi")
    fun wideScreen() {
        render(report, light = true)
        capture("wide")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(tracks.last().title))
        compose.onNodeWithText(tracks.last().title).performClick()
        assertEquals(tracks.last().id, selected)
    }
}
