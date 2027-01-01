package com.henriquesebastiao.downtify.feature.dj

import androidx.lifecycle.ViewModelStore
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.ui.common.PreviewData
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DjFlowTest {
    @Test fun likedOnlyMixNeverReadsHistoryOrDownloadsAndWaitsForApproval() = runBlocking {
        val s = Session("https://fixture.test", "server", "Music", "phone", "test")
        val server = mockk<ServerRepository>()
        every { server.session } returns MutableStateFlow(s)
        val factory = mockk<ApiFactory>()
        val dj = mockk<DjApi>()
        every { factory.dj(s.baseUrl) } returns dj
        val history = mockk<ListeningHistory>()
        val catalog = mockk<CatalogRepository>()
        val library = mockk<LibraryRepository>()
        val track = PreviewData.tracks.first()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(PreviewData.tracks))
        every { library.likedIds } returns MutableStateFlow(listOf(track.id))
        coEvery { library.createPlaylist("Friday") } returns "Friday"
        coEvery { library.addPlaylistTracks("Friday", listOf(track.id)) } just Runs
        val requests = mutableListOf<DjRequest>()
        coEvery { dj.dj(capture(requests)) } returnsMany listOf(
            DjReply(connected = true),
            DjReply(connected = true, question = "Mood?", options = listOf("Light", "Upbeat", "Soft")),
            DjReply(connected = true, title = "Friday", songs = listOf(DjSong(0), DjSong(-1, "No", "No")), target = 1),
        )
        val store = ViewModelStore()
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val model = DjViewModel(server, factory, library, history, catalog)
            store.put("dj", model)
            model.action("personal")
            model.send("My favourites")
            assertEquals(listOf("status"), requests.map { it.action })
            model.send("Liked songs")
            assertEquals(3, model.state.choices.size)
            model.send("Upbeat")
            withTimeout(5000) { while (model.state.busy.isNotBlank()) delay(10) }
            assertEquals(listOf("status", "ask", "mix"), requests.map { it.action })
            assertEquals(false, requests.last().personal)
            assertEquals(1, requests.last().tracks.size)
            assertEquals(listOf(track.id), model.state.songs.map { it.id })
            coVerify(exactly = 0) { library.createPlaylist(any()) }
            model.action("save")
            assertEquals("Friday", model.state.saved)
            coVerify(exactly = 1) { library.addPlaylistTracks("Friday", listOf(track.id)) }
            verify { listOf(history, catalog) wasNot Called }
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}
