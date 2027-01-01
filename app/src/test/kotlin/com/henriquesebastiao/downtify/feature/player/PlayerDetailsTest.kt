package com.henriquesebastiao.downtify.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import com.henriquesebastiao.downtify.core.data.ServerResult.Ok
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.player.PlayerController
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.*
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class PlayerDetailsTest {
    @get:Rule val compose = createComposeRule()
    private val track = PreviewData.tracks[1]
    private val library = LibrarySnapshot(PreviewData.tracks)
    private val credit = artistCredits(track, null, null).first()
    private val remote = RemoteArtist("173", credit.name, "")
    private fun song(title: String) = RemoteSong(
        title, title, listOf(credit.name), "North Pier", "", 210, "", CatalogSource.Other, "", "2026", "{}",
    )
    private val artist = PlayerArtist(
        remote,
        ArtistProfile("Kenji Aoki builds quiet electronic arrangements around field recordings. Glass Harbor was recorded on the coast.", emptyList(), emptyList()),
        listOf(song(track.displayTitle), song("Low Tide"), song("LOW TIDE"), song("Open Skies")),
    )
    private val state = PlayerState(track = track, durationMs = 230000, positionMs = 9000)
    private val lyrics = LyricsState.Loaded(track.id, Lyrics((1..9).map { LyricLine(it * 3000L, "Preview line $it") }, ""))

    @Test fun suggestionsPreferSavedCopiesAndSkipDuplicatesAndCurrentTitle() {
        val rows = suggestions(credit, library, artist)
        assertEquals(4, rows.size)
        assertEquals("Low Tide", rows.first().title)
        assertEquals("t1", rows.first().track?.id)
        assertEquals("Open Skies", rows[1].remote?.title)
        assertFalse(rows.any { it.title == track.displayTitle })
        assertTrue(suggestions(credit, library, null).all { it.track != null })
    }

    @Test fun switchingTracksWhileLyricsLoadDoesNotShowPreviousSong() {
        val songs = MutableStateFlow(state)
        val controller = mockk<PlayerController>(relaxed = true)
        every { controller.state } returns songs
        val repo = mockk<LibraryRepository>(relaxed = true)
        every { repo.library } returns MutableStateFlow(library)
        val first = CompletableDeferred<Lyrics>()
        val next = PreviewData.tracks.last()
        coEvery { repo.lyrics(track.id) } coAnswers { first.await() }
        coEvery { repo.lyrics(next.id) } returns Lyrics(emptyList(), "Second track preview")
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.artists(credit.name) } returns Ok(listOf(remote))
        coEvery { catalog.profile(remote.id) } returns Ok(artist.profile!!.copy(topSongs = artist.songs))
        coEvery { catalog.artists(next.displayArtist) } returns Ok(emptyList())
        val model = PlayerViewModel(controller, repo, mockk(relaxed = true), mockk(), catalog, mockk(relaxed = true), mockk())
        compose.setContent {
            DowntifyTheme {
                val current = songs.collectAsState().value
                val loaded = model.lyrics.collectAsState().value
                androidx.compose.runtime.LaunchedEffect(current.track?.id) { model.loadLyrics() }
                androidx.compose.foundation.layout.Column {
                    PlayerDetailsRoute(model, current, null, loaded, 0L, NowPlayingActions(), true)
                }
            }
        }
        compose.onNodeWithText("Loading lyrics…").assertExists()
        compose.onNodeWithText("Open Skies").assertExists()
        compose.runOnIdle {
            model.loadLyrics()
            songs.value = state.copy(track = next)
        }
        compose.onNodeWithText("Second track preview").assertIsDisplayed()
        compose.runOnIdle { first.complete(Lyrics(emptyList(), "Previous track preview")) }
        compose.onNodeWithText("Second track preview").assertIsDisplayed()
        compose.onNodeWithText("Previous track preview").assertDoesNotExist()
        compose.onNodeWithText("Open Skies").assertDoesNotExist()
        coVerify(exactly = 1) { repo.lyrics(track.id) }
    }

    @Test fun scrollFromCoverToLyricsSongsAndBio() {
        var full = 0
        var toggles = 0
        var played: PlayerSuggestion? = null
        var selected: ArtistCredit? = null
        var similar = ""
        val actions = NowPlayingActions(
            onOpenLyrics = { full++ }, onGoToArtist = { selected = it },
            onSimilar = { who, title -> similar = "$who $title" }, onTogglePlay = { toggles++ },
        )
        val expansion = PlayerExpansion(true)
        compose.setContent {
            DowntifyTheme {
                Box(Modifier.fillMaxSize().expansionDrag(expansion)) {
                    NowPlayingScreen(state, false, actions, expansion = expansion, details = {
                        LyricsPreview(lyrics, 0L, state, actions.onOpenLyrics)
                        ArtistSection(credit, artist, suggestions(credit, library, artist), actions) { played = it; true }
                    })
                }
            }
        }
        compose.onNodeWithContentDescription("Play").assertIsDisplayed()
        screenshot("cover")
        compose.onNodeWithText("Lyrics").performTouchInput {
            swipe(start = center.copy(y = 12f), end = center.copy(y = -540f), durationMillis = 850)
        }
        compose.waitForIdle()
        assertEquals(1f, expansion.fraction)
        compose.onNodeWithText("Preview line 3").assertIsDisplayed().performClick()
        assertEquals(1, full)
        screenshot("lyrics")
        compose.onNodeWithText("Open Skies").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("Open Skies", played?.remote?.title)
        compose.onNodeWithText("Tracks like Undertow").performScrollTo().performClick()
        assertEquals("Kenji Aoki Undertow", similar)
        compose.onNodeWithText("About the artist").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Kenji Aoki builds", substring = true).performScrollTo()
        screenshot("artist")
        compose.onNodeWithText("About the artist").performClick()
        assertEquals(remote.id, selected?.catalogId)
        compose.onAllNodesWithContentDescription("Play").onFirst().assertIsDisplayed().performClick()
        assertEquals(1, toggles)
        compose.onAllNodesWithText(track.displayTitle).onFirst().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More options").assertIsDisplayed()
    }

    @Test fun swipeDownFromCoverStillClosesThePlayer() {
        val expansion = PlayerExpansion(true).apply { fallbackTravel = 720f }
        compose.setContent {
            DowntifyTheme {
                Box(Modifier.fillMaxSize().expansionDrag(expansion)) {
                    NowPlayingScreen(state, false, NowPlayingActions(), expansion = expansion, details = {
                        LyricsPreview(lyrics, 0L, state) {}
                    })
                }
            }
        }
        compose.onRoot().performTouchInput {
            swipe(start = center.copy(y = 180f), end = center.copy(y = 620f), durationMillis = 520)
        }
        compose.waitForIdle()
        assertFalse(expansion.expanded)
        assertEquals(0f, expansion.fraction)
    }

    @Test fun wrappingLyricsKeepArtistSectionInPlace() {
        val line = "A placeholder long enough to wrap onto another line"
        val data = LyricsState.Loaded(track.id, Lyrics(
            listOf("One", line, "Three", "Four", "Five").mapIndexed { i, text -> LyricLine(1000L * i, text) }, "",
        ))
        val position = mutableStateOf(1000L)
        compose.setContent {
            DowntifyTheme {
                androidx.compose.foundation.layout.Column {
                    LyricsPreview(data, 0L, state.copy(positionMs = position.value)) {}
                    ArtistSection(credit, artist, emptyList(), NowPlayingActions()) { true }
                }
            }
        }
        val heading = compose.onNodeWithText("Explore Kenji Aoki")
        val before = heading.getBoundsInRoot().top
        compose.runOnIdle { position.value = 4000L }
        assertEquals(before, heading.getBoundsInRoot().top)
    }

    @Test fun timingFollowsSeekAndPlainAndMissingLyricsReplaceThePreview() {
        val position = mutableStateOf(9000L)
        val offset = mutableStateOf(0L)
        val data = mutableStateOf<LyricsState>(lyrics)
        compose.setContent {
            DowntifyTheme { LyricsPreview(data.value, offset.value, state.copy(positionMs = position.value)) {} }
        }
        compose.onNodeWithText("Preview line 2").assertExists()
        compose.runOnIdle { position.value = 24000 }
        compose.onNodeWithText("Preview line 2").assertDoesNotExist()
        compose.onNodeWithText("Preview line 9").assertExists()
        compose.runOnIdle { offset.value = 9000 }
        compose.onNodeWithText("Preview line 9").assertDoesNotExist()
        compose.runOnIdle { data.value = LyricsState.Loaded("plain", Lyrics(emptyList(), "Plain preview")) }
        compose.onNodeWithText("Plain preview").assertIsDisplayed()
        compose.runOnIdle { data.value = LyricsState.Loaded("missing", Lyrics.Empty) }
        compose.onNodeWithText("Plain preview").assertDoesNotExist()
        compose.onNodeWithText("No lyrics for this song.").assertIsDisplayed()
    }

    @Test fun fullScreenFlowFollowsSeekAndLeavesStaticLyricsReadable() {
        val sample = LyricsState.Loaded(track.id, Lyrics(LrcParser.parse(
            """
            [00:00]The evening train
            [00:02]A trail of blue
            [00:04]Across the window
            [00:06]Past the last stop
            [00:08]<00:08>We <00:08.5>follow <00:09.5>the <00:10>light<00:11>
            [00:11]Into the valley
            [00:13]Clouds drift by
            [00:15]Another mile
            [00:17]A quieter sky
            """.trimIndent(),
        ), ""))
        val current = mutableStateOf(state)
        var seek = -1L
        var toggled = false
        compose.setContent {
            DowntifyTheme {
                LyricsScreen(sample, current.value, NowPlayingActions(
                    onSeek = { seek = it }, onTogglePlay = { toggled = true },
                ), onBack = {})
            }
        }
        compose.onNodeWithContentDescription("Full screen lyrics").performClick()
        compose.onNodeWithText("Synced").assertDoesNotExist()
        compose.onNodeWithText("We follow the light").assertIsDisplayed()
        screenshot("flow")
        current.value = state.copy(positionMs = 10500)
        screenshot("flow-later")
        compose.onNodeWithText("Into the valley").performClick()
        assertEquals(11000L, seek)
        compose.onNodeWithContentDescription("Play").performClick()
        assertTrue(toggled)
        compose.onNodeWithContentDescription("Exit full screen lyrics").performClick()
        compose.onNodeWithText("Static").performClick()
        compose.onNodeWithContentDescription("Full screen lyrics").performClick()
        compose.onNodeWithText("The evening train").assertIsDisplayed()
        compose.onNodeWithText("We follow the light").assertHasNoClickAction()
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        compose.mainClock.advanceTimeBy(500)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
