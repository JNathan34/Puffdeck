package com.henriquesebastiao.downtify.core.data.library

import androidx.room.Room
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.sync.RoomLibraryStore
import com.henriquesebastiao.downtify.core.model.PlaylistImport
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.dto.PlaylistBatchDto
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistProgressTest {
    @Test
    fun refreshReplacesStalePlaylistAndRepairsTracksEvenWithUnchangedCursor() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DowntifyDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = MockWebServer()
        server.start()
        try {
            val session = Session(server.url("/").toString(), "srv", "test", "phone", "test")
            val sessions = mockk<SessionStore>()
            every { sessions.current } returns session
            val repo = LibraryRepository(db, RoomLibraryStore(db, mockk(), sessions), sessions, ApiFactory(OkHttpClient()), scope)
            fun send(json: String) = server.enqueue(MockResponse.Builder().body(json).build())
            fun page(n: Int) {
                val tracks = (1..n).joinToString { """{"id":"$it","file":"$it.mp3","title":"Track $it"}""" }
                send("""{"full":true,"cursor":8,"tracks":[$tracks]}""")
            }
            fun list(n: Int) {
                val ids = (1..n).joinToString { """"$it"""" }
                send("""[{"name":"Night Mix","mine":true,"track_ids":[$ids]}]""")
            }
            fun progress(n: Int, active: Int) = send(
                """{"playlists":[{"playlist_name":"Night: Mix","downloaded_count":$n,"expected_count":871,"active_in_queue":$active}]}""",
            )
            page(32)
            list(32)
            progress(32, 100)
            send("{}")
            assertTrue(repo.sync())
            withTimeout(5000) { repo.playlists.first { it.singleOrNull()?.importProgress?.downloaded == 32 } }
            send("""{"full":false,"cursor":8,"tracks":[]}""")
            list(382)
            progress(382, 14)
            page(382)
            send("{}")
            assertTrue(repo.sync(refresh = true))
            withTimeout(5000) {
                val playlist = repo.playlists.first { it.single().importProgress?.downloaded == 382 }.single()
                assertEquals(PlaylistImport(382, 871, true), playlist.importProgress)
                assertEquals(382, playlist.trackIds.size)
                repo.library.first { it?.tracks(playlist.trackIds)?.size == 382 }
            }
            val paths = List(9) { server.takeRequest().url.encodedPath }
            assertEquals("/api/playlists/batches", paths[6])
            assertEquals("/api/v1/library", paths[7])

            // Progress can change without membership or a new library cursor.
            send("""{"cursor":8}""")
            list(382)
            progress(390, 0)
            send("{}")
            assertTrue(repo.sync())
            withTimeout(5000) {
                val p = repo.playlists.first { it.single().importProgress == PlaylistImport(390, 871, false) }.single()
                assertEquals(382, p.trackIds.size)
            }
            send("""{"cursor":8}""")
            list(380)
            server.enqueue(MockResponse.Builder().code(404).build())
            send("{}")
            assertTrue(repo.sync())
            withTimeout(5000) { repo.playlists.first { it.single().let { p -> p.trackIds.size == 380 && p.importProgress == null } } }
            Unit
        } finally {
            scope.cancel()
            db.close()
            server.close()
        }
    }

    @Test
    fun unrelatedPlaylistsAndUnknownTotalsNeverShowSomeoneElsesProgress() {
        val report = PlaylistBatchDto("Night Mix", 382, 871, 3)
        val list = PlaylistDto("Night Mix", mine = true)
        for (p in listOf(list.copy(mine = false), list.copy(liked = true), list.copy(manual = true))) {
            assertTrue(playlistImports(listOf(p), listOf(report)).isEmpty())
        }
        assertTrue(playlistImports(listOf(list), listOf(report.copy(expected = 0))).isEmpty())
        assertTrue(playlistImports(listOf(list), listOf(report, report)).isEmpty())
    }
}
