package com.henriquesebastiao.downtify.feature.collection

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.ui.common.*
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import io.mockk.*
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h800dp-mdpi")
@RunWith(AndroidJUnit4::class)
class PlaylistPanelTest {
    @get:Rule val compose = createComposeRule()
    @Test fun playlistMenuOpensTheEditorAndOffersJamDownloadAndSharing() {
        val tracks = PreviewData.tracks
        val list = PreviewData.playlists.first().copy(name = "Late night favourites")
        val state = CollectionUiState(loading = false, kind = CollectionKind.Playlist, title = list.title, tracks = tracks,
            playlist = list,coverTrackId = tracks[0].id)
        val library = mockk<LibraryRepository>()
        coEvery { library.playlistDetails(any()) } returns PlaylistDto(list.name, mine = true)
        val tools = PlaylistTools(library, CoroutineScope(Dispatchers.Main.immediate))
        compose.setContent {
            DowntifyTheme(darkTheme = true, groove = true) {
                CollectionScreen(state, {}, {}, {}, {}, {}, trackActions = TrackActions(onAddToQueue = {}), onOptions = { tools.open(PlaylistPanel.Menu, list.name) })
                PlaylistSheets(state, tools, false, {}, {})
            }
        }
        compose.onNodeWithContentDescription("Playlist options").performClick()
        compose.onNodeWithText("Download").assertExists()
        compose.onNodeWithText("Share playlist").assertExists()
        compose.onNodeWithText("Start a Jam", ignoreCase = true).assertExists()
        compose.onNodeWithText("Edit playlist").assertExists()
        compose.onNodeWithText("Edit playlist").performClick()
        compose.onNodeWithText("Choose photo").assertExists()
    }
}
