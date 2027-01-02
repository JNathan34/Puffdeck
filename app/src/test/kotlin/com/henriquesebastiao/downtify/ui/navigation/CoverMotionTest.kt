package com.henriquesebastiao.downtify.ui.navigation

import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.*
import com.henriquesebastiao.downtify.feature.collection.*
import com.henriquesebastiao.downtify.feature.home.*
import com.henriquesebastiao.downtify.feature.library.*
import com.henriquesebastiao.downtify.feature.podcasts.*
import com.henriquesebastiao.downtify.feature.search.*
import com.henriquesebastiao.downtify.core.data.settings.LibraryLayout
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.CoverUrls
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.R
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class CoverMotionTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var nav: NavHostController

    private fun show(start: @Composable () -> Unit, end: @Composable () -> Unit, covers: CoverUrls = CoverUrls.None) {
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                nav = rememberNavController()
                CompositionLocalProvider(LocalCoverUrls provides covers) {
                    CoverMotionHost(nav) {
                        NavHost(nav, HomeRoute) {
                            coverPage<HomeRoute> { start() }
                            coverPage<PlaylistRoute> { end() }
                            coverPage<AlbumRoute> { end() }
                            coverPage<ShowRoute> { end() }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun frame(name: String): android.graphics.Bitmap {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        System.getenv("SOUND_PREVIEWS")?.let { path ->
            java.io.File(path, "$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        return bitmap
    }

    @Test fun exactTileMovesAndReturns() {
        show({
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                val link = coverLink("mix", { nav.navigate(PlaylistRoute("mix")) })
                Box(Modifier.offset(20.dp, 430.dp).then(link.artwork).size(48.dp)
                    .background(Color.Magenta).testTag("tile").clickable(onClick = link.open))
            }
        }, {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                Box(Modifier.offset(96.dp, 66.dp).destinationCover().size(168.dp).background(Color.Magenta))
            }
        })
        fun widths(prefix: String) = List(12) { i ->
            compose.mainClock.advanceTimeBy(48L)
            val picture = frame("$prefix-$i")
            val pixels = IntArray(picture.width * picture.height)
            picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
            val visible = pixels.count { (it and 255) > 160 && (it shr 16 and 255) > 160 && (it shr 8 and 255) < 60 }
            kotlin.math.sqrt(visible.toDouble()).toInt()
        }
        compose.onNodeWithTag("tile").performClick()
        val forward = widths("open")
        compose.runOnUiThread { nav.popBackStack() }
        val back = widths("close")
        for (sizes in listOf(forward, back.reversed())) {
            assertTrue("$forward / $back", sizes.distinct().size >= 6 && sizes.zipWithNext().all { (a,b) -> b >= a - 2 })
            assertTrue(sizes.toString(), sizes.first() in 47..54 && sizes.last() in 165..169)
        }
    }

    @Test fun playlistFromHome() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val root = java.io.File(context.cacheDir, "motion")
        val cover = java.io.File(root, "api/v1/tracks/t1/cover")
        cover.parentFile!!.mkdirs()
        context.resources.openRawResource(R.drawable.espresso_preview).use { input ->
            cover.outputStream().use { input.copyTo(it) }
        }
        val list = PreviewData.playlists.first().copy(trackIds = listOf("t1"))
        val recent = RecentContext(PlaybackContextType.Playlist, list.name, list.name, null, 0L)
        var origin: String? = null
        show({
            HomeScreen(HomeUiState(loading = false, recentPlaylists = listOf(list), jumpBackIn = listOf(recent),
                favoritePlaylists = listOf(list), recentlyAdded = PreviewData.albums),
                { nav.navigate(PlaylistRoute(it.refId)) }, {}, {}, {})
        }, {
            origin = coverOrigin()?.key
            CollectionScreen(CollectionUiState(loading = false, title = list.name, playlist = list,
                kind = CollectionKind.Playlist, tracks = PreviewData.tracks.take(1)), {}, {}, {}, {}, {})
        }, CoverUrls(root.absolutePath))
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 5000) {
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            val pixel = bitmap.getPixel(36, 236)
            android.graphics.Color.blue(pixel) > 65 || android.graphics.Color.red(pixel) > 65
        }
        compose.mainClock.autoAdvance = false
        frame("home")
        compose.onAllNodesWithText(list.name)[1].performClick()
        repeat(12) {
            compose.mainClock.advanceTimeBy(48)
            frame("mix-$it")
        }
        compose.onNodeWithText(list.name).assertIsDisplayed()
        assertTrue(origin.orEmpty().contains("Favorite playlists"))
        compose.runOnUiThread { nav.popBackStack() }
        repeat(12) {
            compose.mainClock.advanceTimeBy(48)
            frame("back-$it")
        }
        compose.onAllNodesWithText(list.name).assertCountEquals(2)
    }

    @Test fun libraryPlaylistGrid() = library(LibraryLayout.Grid)
    @Test fun libraryPlaylistList() = library(LibraryLayout.List)

    private fun library(layout: LibraryLayout) {
        val list = PreviewData.playlists.first()
        var origin: String? = null
        show({
            LibraryScreen(
                LibraryUiState(loading = false, layout = layout, tab = LibraryTab.Playlists,
                    playlists = listOf(PlaylistItem(list, null, list.trackIds))),
                LibraryNavigation(onPlaylist = { nav.navigate(PlaylistRoute(it)) }), {}, {}, { _, _ -> },
            )
        }, {
            origin = coverOrigin()?.key
            CollectionScreen(CollectionUiState(loading = false, title = list.name, playlist = list,
                kind = CollectionKind.Playlist, tracks = PreviewData.tracks), {}, {}, {}, {}, {})
        })
        compose.onNodeWithText(list.name).performClick()
        compose.mainClock.advanceTimeBy(210)
        frame("playlist-$layout")
        assertTrue(origin.orEmpty().endsWith("playlist:${list.name}"))
        compose.mainClock.advanceTimeBy(400)
        compose.runOnUiThread { nav.popBackStack() }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText(list.name).assertIsDisplayed()
    }

    @Test fun searchAlbum() {
        val album = PreviewData.albums.first()
        var origin: String? = null
        show({
            SearchScreen("music", SearchUiState(query = "music", results = SearchResults(albums = listOf(album))),
                SearchNavigation(onAlbum = { nav.navigate(AlbumRoute(it)) }), {}, {}, {})
        }, {
            origin = coverOrigin()?.key
            CollectionScreen(CollectionUiState(loading = false, title = album.title, tracks = album.tracks),
                {}, {}, {}, {}, {})
        })
        compose.onNodeWithText(album.title).performClick()
        compose.mainClock.advanceTimeBy(210)
        frame("album")
        assertTrue(origin.orEmpty().endsWith("album:${album.id}"))
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText(album.title).assertIsDisplayed()
    }

    @Test fun showHeaderAppearsBeforeEpisodesArrive() {
        val podcast = PodcastShow(8, "In the booth", "Studio", "", "", 10, 0)
        show({
            HomeScreen(HomeUiState(loading = false, showPodcasts = true, shows = listOf(podcast)),
                {}, {}, {}, {}, onShow = { nav.navigate(ShowRoute(it)) })
        }, {
            ShowScreen(ShowUiState(loading = true), {}, {}, EpisodeActions())
        })
        compose.onNodeWithText(podcast.name).performClick()
        compose.mainClock.advanceTimeBy(610)
        compose.onNodeWithText(podcast.name).assertIsDisplayed()
    }
}
