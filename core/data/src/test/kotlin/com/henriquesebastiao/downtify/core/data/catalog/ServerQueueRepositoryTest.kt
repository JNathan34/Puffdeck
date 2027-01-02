package com.henriquesebastiao.downtify.core.data.catalog

import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServerQueueRepositoryTest {
    @Test fun usageAndRetriesArePersonalEvenOnAnOlderServer() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val owner = Session(server.url("/").toString().trimEnd('/'), "server", "", "phone", "token", accountId = 1)
            val sessions = mockk<SessionStore>()
            every { sessions.current } returns owner
            val queue = ServerQueueRepository(sessions, ApiFactory(OkHttpClient()))
            fun reply(body: String) = server.enqueue(MockResponse.Builder().body(body).build())
            val rows = """[
                {"user_ids":[2],"song":{"song_id":"other"},"status":"error"},
                {"user_ids":[1],"song":{"song_id":"complete"},"status":"done"},
                {"user_ids":[1,2],"song":{"song_id":"shared","name":"Demo"},"status":"error"}
            ]"""
            reply("""{"used":6442450944,"limit":null,"unlimited":true,"source":"admin","exceeded":false,"remaining":null}""")
            assertEquals(6442450944L, queue.storage()!!.used)
            reply(rows)
            queue.refresh()
            assertEquals(setOf("shared","complete"), queue.jobs.value.keys)
            reply(rows)
            reply("{}")
            reply(rows)
            assertEquals(ServerResult.Ok(1), queue.retry(setOf("shared","other","complete")))
            repeat(3) { server.takeRequest() }
            val body = server.takeRequest().body!!.utf8()
            assertTrue(body.contains("shared"))
            assertFalse(body.contains("other") || body.contains("complete"))
        } finally {
            server.close()
        }
    }
}
