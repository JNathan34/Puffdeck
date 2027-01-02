package com.henriquesebastiao.downtify.feature.search

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.CatalogSource
import com.henriquesebastiao.downtify.core.model.LinkKind
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.ResolvedLink
import com.henriquesebastiao.downtify.core.model.ServerJob
import com.henriquesebastiao.downtify.core.model.ServerJobStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class SearchServerTest {
    @Test fun playlistsTabShowsPublicResultsAlongsideLocalPlaylists() {
        val list = com.henriquesebastiao.downtify.core.model.RemotePlaylist("456", "Top Songs 2026", "Morgan", 100, "")
        var opened = ""
        var requested = ""
        show(SearchUiState(query = "top songs", filter = SearchFilter.Playlists,
            results = SearchResults(playlists = listOf(
                com.henriquesebastiao.downtify.core.model.Playlist("My Top Songs", false, "", emptyList()))),
            playlistResults = com.henriquesebastiao.downtify.core.data.ServerResult.Ok(listOf(list))),
            RemoteActions(onPreviewPlaylist = { opened = it }, onDownloadPlaylist = { requested = it.url },
                playlistStats = { id ->
                    assertEquals("456", id)
                    com.henriquesebastiao.downtify.core.network.PlaylistStats(7, 12600, 100)
                }))
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("100 songs · 3 hr 30 min · 7 fans").assertExists()
        compose.onNodeWithText("My Top Songs").assertExists()
        compose.onNodeWithText("Not in your library yet").assertExists()
        compose.onNodeWithText("Top Songs 2026").performClick()
        assertEquals("https://www.deezer.com/playlist/456", opened)
        compose.onNodeWithContentDescription("Download playlist Top Songs 2026").performClick()
        assertEquals(opened, requested)
    }

    @Test fun playlistPreviewHasActionsAndCanCalculateLengthWithoutFanData() {
        val link = ResolvedLink("https://www.deezer.com/playlist/765", LinkKind.Playlist,
            "City nights", "Morgan", "", "", listOf(song("1", "One"), song("2", "Two")), emptyList())
        var downloaded = false
        var played = false
        show(SearchUiState(query = link.url, isLink = true, server = ServerResults.Link(link)),
            RemoteActions(onPlayLink = { played = true }, onDownloadLink = { downloaded = true }))
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("2 songs · 8 min").assertExists()
        compose.onNodeWithText("Play all").performClick()
        compose.onNodeWithContentDescription("Download all 2 songs to the server").performClick()
        assertEquals(true, played && downloaded)
    }

    @Test fun allLocalPlaylistOffersOriginalAudioInsteadOfAnEmptyQueue() {
        val link = ResolvedLink(
            "https://open.spotify.com/playlist/abc", LinkKind.Playlist, "Demos", "", "", "",
            emptyList(), emptyList(), "abc",
            listOf(com.henriquesebastiao.downtify.core.model.DeviceTrack(0, "My demo", "Nora Vale")),
        )
        show(SearchUiState(query = link.url, isLink = true, server = ServerResults.Link(link)))
        compose.onNodeWithText("My demo").assertExists()
        compose.onNodeWithText("Choose file").assertExists()
        compose.onNodeWithText("Add audio from device").assertExists()
        compose.onNodeWithText("Find on this phone").assertExists()
    }

    @get:Rule
    val compose = createComposeRule()

    private fun song(id: String, title: String, source: CatalogSource = CatalogSource.YouTube) =
        RemoteSong(id, title, listOf("Nora Vale"), "Harbor Nights", "", 242, "https://x/$id", source, "", "2021", "{}")

    private val album =
        RemoteAlbum("alb", "Harbor Nights", "Nora Vale", "", "2021", "https://music.youtube.com/browse/alb", "Album")

    private fun show(
        state: SearchUiState,
        remote: RemoteActions = RemoteActions(),
        navigation: SearchNavigation = SearchNavigation(),
    ) {
        compose.setContent {
            DowntifyTheme {
                SearchScreen(
                    query = state.query,
                    state = state,
                    navigation = navigation,
                    onQueryChange = {},
                    onFilterChange = {},
                    onPlaySong = {},
                    remote = remote,
                )
            }
        }
    }

    @Test
    fun serverResultsPlayInFullAndDownload() {
        var played: Pair<RemoteSong, List<RemoteSong>>? = null
        var downloaded: RemoteSong? = null
        val harbor = song("s1", "Harbor Song", CatalogSource.Spotify)
        show(
            SearchUiState(
                query = "harbor",
                server = ServerResults.Found(listOf(harbor), listOf(album)),
            ),
            RemoteActions(onPlay = { song, songs -> played = song to songs }, onDownload = { downloaded = it }),
        )
        compose.onNodeWithText("Not in your library yet").assertExists()
        compose.onNodeWithText("Spotify").assertExists()
        compose.onNodeWithContentDescription("Play Harbor Song in full").performClick()
        assertEquals(harbor, played?.first)
        assertEquals(listOf(harbor), played?.second)
        compose.onNodeWithText("Harbor Song").performClick()
        assertEquals(harbor, played?.first)
        compose.onNodeWithContentDescription("More options for Harbor Song").performClick()
        compose.onNodeWithText("Download Harbor Song to the server").performClick()
        assertEquals(harbor, downloaded)
    }

    @Test
    fun serverResultsOfferSimilarFromTheRowMenu() {
        var similar: Pair<String, String>? = null
        val harbor = song("s1", "Harbor Song", CatalogSource.Spotify)
        show(
            SearchUiState(
                query = "harbor",
                server = ServerResults.Found(listOf(harbor), emptyList()),
            ),
            navigation = SearchNavigation(onSimilar = { artist, title -> similar = artist to title }),
        )
        compose.onNodeWithContentDescription("More options for Harbor Song").performClick()
        compose.onNodeWithText("Tracks like Harbor Song").performClick()
        assertEquals("Nora Vale" to "Harbor Song", similar)
    }

    @Test
    fun showsWhatTheServerIsDoingWithRequestedMusic() {
        show(
            SearchUiState(
                query = "harbor",
                server = ServerResults.Found(listOf(song("s1", "Harbor Song")), listOf(album)),
                jobs = mapOf(
                    "s1" to
                        ServerJob(
                            "s1",
                            "Harbor Song",
                            "Nora Vale",
                            "Harbor Nights",
                            "",
                            ServerJobStatus.Done,
                            100f,
                            "",
                        ),
                ),
                requestedAlbums = mapOf("alb" to listOf("s1", "s2", "s3")),
            ),
        )
        compose.onNodeWithContentDescription("Downloaded to the server").assertExists()
        compose.onNodeWithText("Downloading 1/3").assertExists()
    }

    @Test
    fun aDownloadedSongOffersLikeAndLyricsInsteadOfDownload() {
        val downloaded = com.henriquesebastiao.downtify.ui.common.PreviewData.tracks[7]
        var liked: com.henriquesebastiao.downtify.core.model.Track? = null
        var lyrics: com.henriquesebastiao.downtify.core.model.Track? = null
        val harbor = song("s1", "Harbor Song", CatalogSource.Spotify)
        compose.setContent {
            DowntifyTheme {
                RemoteSongRow(
                    song = harbor,
                    job = null,
                    playing = false,
                    resolving = false,
                    onPlay = {},
                    onSimilar = {},
                    onDownload = {},
                    libraryTrack = downloaded,
                    isLiked = false,
                    onToggleLike = { liked = it },
                    onShowLyrics = { lyrics = it },
                )
            }
        }
        compose.onNodeWithContentDescription("More options for Harbor Song").performClick()
        compose.onNodeWithText("Download Harbor Song to the server").assertDoesNotExist()
        compose.onNodeWithText("Add to Liked songs").performClick()
        org.junit.Assert.assertEquals(downloaded, liked)
        compose.onNodeWithContentDescription("More options for Harbor Song").performClick()
        compose.onNodeWithText("Lyrics").performClick()
        org.junit.Assert.assertEquals(downloaded, lyrics)
    }

    @Test
    fun aPastedLinkOffersToDownloadAllOfIt() {
        var asked: ResolvedLink? = null
        val link = ResolvedLink(
            url = "https://open.spotify.com/album/1",
            kind = LinkKind.Album,
            name = "Tides",
            subtitle = "Lumen Field",
            coverUrl = "",
            year = "2020",
            tracks = listOf(song("t1", "One"), song("t2", "Two")),
            albums = emptyList(),
        )
        show(
            SearchUiState(query = link.url, isLink = true, server = ServerResults.Link(link)),
            RemoteActions(onDownloadLink = { asked = it }),
        )
        compose.onNodeWithText("Download all 2 songs to the server").performClick()
        assertEquals(link, asked)
    }

    @Test
    fun aServerAlbumOpensItsLink() {
        var opened: String? = null
        show(
            SearchUiState(
                query = "harbor",
                server = ServerResults.Found(emptyList(), listOf(album)),
            ),
            navigation = SearchNavigation(onOpenLink = { opened = it }),
        )
        compose.onNodeWithText("Harbor Nights").performClick()
        assertEquals("https://music.youtube.com/browse/alb", opened)
    }

    @Test
    fun anUnreachableServerOffersToTryAgain() {
        var retried = false
        show(
            SearchUiState(query = "harbor", server = ServerResults.Unreachable),
            RemoteActions(onRetry = { retried = true }),
        )
        compose.onNodeWithText("Try again").performClick()
        assertEquals(true, retried)
    }
}
