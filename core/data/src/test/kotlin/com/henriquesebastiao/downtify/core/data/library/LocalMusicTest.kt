package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalMusicTest {
    @Test fun localPlaybackAndListsRemainPrivateUntilExplicitUpload() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val server = MockWebServer()
        server.start()
        try {
            val owner = Session(server.url("/").toString().trimEnd('/'), "server", "", "phone", "token", accountId = 1)
            val active = MutableStateFlow<Session?>(owner)
            val sessions = mockk<SessionStore>()
            every { sessions.session } returns active
            every { sessions.current } answers { active.value }
            val dir = File(context.noBackupFilesDir, "music/" + owner.musicOwner()).apply { mkdirs() }
            val id = "device-" + "a".repeat(64)
            File(dir, id).writeText("fixture")
            File(dir, "$id.json").writeText("""{"title":"Test","artist":"Demo","name":"demo.mp3","duration":9,"codec":"mp3"}""")
            val music = LocalMusic(context, sessions, ApiFactory(OkHttpClient()))
            val track = music.tracks.first().single()
            assertEquals("Local Files", LibrarySnapshot(listOf(track)).albums.single().title)
            assertEquals("fixture", File(music.audio(id)!!.path).readText())
            assertNull(music.audio("../secret"))
            repeat(2) { music.attach(owner, listOf(id), "Mix") }
            assertEquals(listOf("Mix"), music.tracks.first().single().playlists)
            active.value = owner.copy(accountId = 2)
            assertNull(music.audio(id))
            assertTrue(music.tracks.first().isEmpty())
            active.value = owner.copy(deviceId = "repaired")
            assertNotNull(music.audio(id))
            assertEquals(0, server.requestCount)
            server.enqueue(MockResponse.Builder().body("""{"title":"Test","already_added":false}""").build())
            assertEquals("Test", music.upload(track))
            assertEquals(1, server.requestCount)
            music.remove(track)
            assertNull(music.audio(id))
            assertTrue(music.tracks.first().isEmpty())
        } finally {
            server.close()
        }
    }
}
