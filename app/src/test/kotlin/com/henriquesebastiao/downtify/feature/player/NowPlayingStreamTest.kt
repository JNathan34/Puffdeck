package com.henriquesebastiao.downtify.feature.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class NowPlayingStreamTest {
    @get:Rule
    val compose = createComposeRule()

    private val stream = PlayingStream(
        videoId = "dQw4w9WgXcQ",
        title = "Believe",
        artist = "Cher",
        coverUrl = "",
        raw = "{}",
    )
    private val state = PlayerState(
        stream = stream,
        isPlaying = true,
        positionMs = 83_000,
        durationMs = 224_000,
    )

    @Test
    fun aStreamShowsItselfWithADownloadButton() {
        var downloaded = 0
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(
                    state = state,
                    isLiked = false,
                    actions = NowPlayingActions(onDownloadStream = { downloaded++ }),
                )
            }
        }
        compose.onNodeWithText("Believe").assertIsDisplayed()
        compose.onNodeWithText("Cher").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download Believe to the server").performClick()
        assertEquals(1, downloaded)

        // Nothing to like and no lyrics on a stream.
        compose.onNodeWithContentDescription("Add to Liked songs").assertDoesNotExist()
        compose.onNodeWithContentDescription("Lyrics").assertDoesNotExist()
    }

    @Test
    fun aDownloadedStreamShowsLibraryActionsInsteadOfDownload() {
        var liked = 0
        var lyrics = 0
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(
                    state = state,
                    isLiked = false,
                    actions = NowPlayingActions(
                        onToggleLike = { liked++ },
                        onOpenLyrics = { lyrics++ },
                    ),
                    hasLibraryCopy = true,
                )
            }
        }
        compose.onNodeWithContentDescription("Download Believe to the server").assertDoesNotExist()
        compose.onNodeWithContentDescription("Add to Liked songs").performClick()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Lyrics").performClick()
        assertEquals(1, liked)
        assertEquals(1, lyrics)
    }

    @Test
    fun aFinishedJobHidesTheDownloadUntilTheLibrarySync() {
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(
                    state = state,
                    isLiked = false,
                    actions = NowPlayingActions(),
                    downloadJob = com.henriquesebastiao.downtify.core.model.ServerJob(
                        "dQw4w9WgXcQ",
                        "Believe",
                        "Cher",
                        "",
                        "",
                        com.henriquesebastiao.downtify.core.model.ServerJobStatus.Done,
                        100f,
                        "",
                    ),
                    hasLibraryCopy = false,
                )
            }
        }
        // Nothing to like and no lyrics yet: there is no library id behind them.
        compose.onNodeWithContentDescription("Download Believe to the server").assertDoesNotExist()
        compose.onNodeWithContentDescription("Add to Liked songs").assertDoesNotExist()
        compose.onNodeWithContentDescription("Lyrics").assertDoesNotExist()
    }

    @Test
    fun unsavedStreamOpensProfileByNameWithoutDownloading() {
        var opened: ArtistCredit? = null
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(
                    state.copy(stream = stream.copy(artist = "Sabrina Carpenter")),
                    false, NowPlayingActions(onGoToArtist = { opened = it }),
                )
            }
        }
        compose.onNodeWithText("Sabrina Carpenter").performClick()
        assertEquals(ArtistCredit("Sabrina Carpenter", songTitle = stream.title), opened)
    }

    @Test
    fun creditsKeepPrimaryIdAndDoNotSplitArtistNamesOnPunctuation() {
        val duo = stream.copy(
            artist = "Sky & Sea, Kai",
            raw = """{"artists":["Sky & Sea","Kai"],"deezer_artist_id":"43"}""",
        )
        assertEquals(
            listOf(ArtistCredit("Sky & Sea", "43", songTitle = stream.title), ArtistCredit("Kai", songTitle = stream.title)),
            artistCredits(null, duo, null),
        )
        var opened: ArtistCredit? = null
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(state.copy(stream = duo), false, NowPlayingActions(onGoToArtist = { opened = it }))
            }
        }
        compose.onNodeWithText(duo.artist).performClick()
        compose.onNodeWithText("Kai").performClick()
        assertEquals(ArtistCredit("Kai", songTitle = stream.title), opened)
    }

    @Test
    fun aStreamWithALibraryCopyOpensItsArtist() {
        val copy = com.henriquesebastiao.downtify.ui.common.PreviewData.tracks[0]
        var artist: ArtistCredit? = null
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(
                    state = state,
                    isLiked = false,
                    actions = NowPlayingActions(onGoToArtist = { artist = it }),
                    hasLibraryCopy = true,
                    libraryTrack = copy,
                )
            }
        }
        compose.onNodeWithText("Cher").performClick()
        assertEquals(ArtistCredit("Cher", libraryId = copy.artistId, songTitle = stream.title), artist)
    }

    @Test
    fun theTransportAndTheTogglesKeepTheirOrder() {
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(
                    state = state,
                    isLiked = false,
                    actions = NowPlayingActions(),
                )
            }
        }
        fun x(description: String): Float =
            compose.onNodeWithContentDescription(description).fetchSemanticsNode().positionInRoot.x
        val transport = listOf(x("Previous"), x("Pause"), x("Next"))
        assertEquals(transport.sorted(), transport)
        assertTrue(x("Shuffle, off") < x("Previous"))
        assertTrue(x("Next") < x("Audio output"))
        compose.onNodeWithContentDescription("Add to Liked songs").assertDoesNotExist()
    }
}
