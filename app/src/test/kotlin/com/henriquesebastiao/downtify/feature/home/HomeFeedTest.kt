package com.henriquesebastiao.downtify.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.discover.Chart
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.*
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
class HomeFeedTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "home-$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun noShowsShortcutBelowSimilarTracks() {
        val state = HomeUiState(loading = false, recentlyAdded = PreviewData.albums,
            showPodcasts = true, seeds = PreviewData.tracks.take(3))
        compose.setContent {
            DowntifyTheme(darkTheme = true) { HomeScreen(state, {}, {}, {}, {}) }
        }
        compose.onNode(hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToKey("similar")
        compose.onNodeWithText("Similar tracks").assertIsDisplayed()
        compose.onNodeWithText("Your shows").assertDoesNotExist()
        compose.onNodeWithText("Podcasts").assertIsDisplayed()
        capture("home-bottom")
    }

    @Test fun fullHomeOpensChartArtistsShowsAndSongChoices() {
        val tracks = PreviewData.tracks
        val lists = PreviewData.playlists
        val entries = lists.mapIndexed { index, playlist ->
            RecentContext(PlaybackContextType.Playlist, playlist.name, playlist.title, null, index.toLong())
        }
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val chartSong = RemoteSong("deezer-1", "Espresso", listOf("Sabrina Carpenter"), "Espresso",
            "android.resource://${context.packageName}/" + R.drawable.espresso_preview,
            0, "https://www.deezer.com/track/1", CatalogSource.Other, "", "", "")
        val state = HomeUiState(
            loading = false, recentlyAdded = PreviewData.albums,
            recentPlaylists = lists, jumpBackIn = recentPicks(tracks, lists, entries),
            weekly = tracks.takeLast(4), seeds = tracks.take(3), showDiscover = true, showPodcasts = true,
            chart = Chart(listOf(chartSong, chartSong.copy(id = "2", title = "A second song", coverUrl = "")),
                listOf(RemoteArtist("42", "Featured artist", ""))),
            shows = listOf(PodcastShow(83, "After hours", "A radio show", "", "", 5, 0)),
        )
        var tapped = ""
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                HomeScreen(state, {}, {}, {}, {}, onSearch = { tapped = it }, onArtist = { tapped = it.id },
                    onWeekly = { tapped = it.id }, onFindSimilar = { tapped = "similar/" + it.id },
                    onShow = { tapped = it.toString() })
            }
        }
        val page = compose.onNode(hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        fun tap(section: String, title: String, expected: String) {
            page.performScrollToKey(section)
            compose.onNodeWithText(title).assertIsDisplayed().performClick()
            compose.waitForIdle()
            assertEquals(expected, tapped)
        }
        capture("feed")
        tap("chart", "Espresso", chartSong.url)
        tap("week", tracks[5].title, tracks[5].id)
        tap("discover", "Featured artist", "42")
        capture("ranks")
        tap("similar", tracks.first().title, "similar/" + tracks.first().id)
        tap("podcasts", "After hours", "83")
        capture("more")
    }

    @Test fun edgeMaskFadesOverSeveralFramesAtBothEnds() {
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                Surface(color = Color.Black) {
                    HomeCarousel("Album row") {
                        items(8) { Box(Modifier.size(140.dp).background(Color.White)) }
                    }
                }
            }
        }
        val row = compose.onNode(hasScrollToIndexAction())
        row.performScrollToIndex(2)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        fun brightness(x: Int, ms: Long): Int {
            compose.mainClock.advanceTimeBy(ms)
            val bitmap = row.captureToImage().asAndroidBitmap()
            return android.graphics.Color.red(bitmap.getPixel(x, bitmap.height / 2))
        }
        fun checkEnd(index: Int, x: Int) {
            row.performScrollToIndex(index)
            val first = brightness(x, 32)
            val middle = brightness(x, 96)
            val last = brightness(x, 400)
            assertTrue("Edge $index was $first, $middle, $last", first < middle && middle < last && last > 245)
        }
        checkEnd(0, 24)
        checkEnd(7, 335)
    }
}
