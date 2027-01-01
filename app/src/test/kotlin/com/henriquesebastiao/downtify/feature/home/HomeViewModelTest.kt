package com.henriquesebastiao.downtify.feature.home

import androidx.lifecycle.ViewModelStore
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.discover.DiscoverRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.library.RecentsRepository
import com.henriquesebastiao.downtify.core.data.library.SyncStatus
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.data.podcasts.PodcastsRepository
import com.henriquesebastiao.downtify.core.data.session.ConnectionState
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.*
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.ui.common.PreviewData
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeViewModelTest {
    @Test fun recentPlaylistsAndWeeklySongsFollowTheActiveAccountWhileChartIsUnavailable() = runBlocking {
        val first = Session("https://example.test", "server", "Music", "phone", "A", accountId = 1)
        val next = first.copy(token = "B", accountId = 2)
        val sessions = MutableStateFlow<Session?>(first)
        val server = mockk<ServerRepository>()
        every { server.session } returns sessions
        every { server.connection } returns MutableStateFlow(ConnectionState.Connected)
        every { server.serverInfo } returns MutableStateFlow(ServerInfo("server", "Music", "Downtify", "1", 1, true,
            Capabilities(discover = true, podcasts = true)))
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(PreviewData.tracks))
        every { library.playlists } returns MutableStateFlow(PreviewData.playlists)
        every { library.syncStatus } returns MutableStateFlow(SyncStatus.Idle)
        val recents = mockk<RecentsRepository>()
        val list = PreviewData.playlists.first()
        every { recents.recents(24, first.accountOwner) } returns flowOf(listOf(
            RecentContext(PlaybackContextType.Playlist, list.name, list.title, null, 8L)))
        every { recents.recents(24, next.accountOwner) } returns flowOf(emptyList())
        val discover = mockk<DiscoverRepository>()
        coEvery { discover.chart() } returns ServerResult.Unreachable
        val podcasts = mockk<PodcastsRepository>()
        val show = PodcastShow(5L, "Radio", "Test", "", "", 1, 0)
        coEvery { podcasts.shows() } answers {
            ServerResult.Ok(listOf(show.copy(name = sessions.value!!.token)))
        }
        val player = mockk<PlayerController>(relaxed = true)
        val history = ListeningHistory(RuntimeEnvironment.getApplication())
        val store = ViewModelStore()
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val songs = PreviewData.tracks
            val now = System.currentTimeMillis()
            history.record(first.accountOwner, "count1", now - 500, songs[0])
            history.record(first.accountOwner, "count2", now - 400, songs[0])
            history.record(first.accountOwner, "latest", now, songs[1])
            val model = HomeViewModel(library, player, history, recents, discover, podcasts, server, mockk())
            store.put("home", model)
            val home = withTimeout(8000) { model.uiState.first { it.weekly.isNotEmpty() && it.shows.isNotEmpty() } }
            assertEquals(list.name, home.jumpBackIn.first().refId)
            assertEquals(songs[1].id, home.jumpBackIn.first { it.type == PlaybackContextType.Songs }.refId)
            assertEquals(songs.take(2), home.weekly)
            model.playPick(songs[1].id)
            verify { player.play(listOf(songs[1], songs[0]), 0, any()) }
            model.playWeekly(songs[1])
            verify { player.play(home.weekly, 1, any()) }
            sessions.value = next
            val fresh = withTimeout(8000) { model.uiState.first { it.shows.firstOrNull()?.name == "B" } }
            assertTrue(fresh.jumpBackIn.isEmpty())
            assertTrue(fresh.weekly.isEmpty())
            assertTrue(fresh.recentPlaylists.isEmpty())
        } finally {
            store.clear()
            Dispatchers.resetMain()
            history.close()
        }
    }
}
