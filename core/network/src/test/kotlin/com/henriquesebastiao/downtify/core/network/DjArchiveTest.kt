package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.session.Session
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class DjArchiveTest {
    @Test fun loginIsNeverPartOfTheChatBody() = runTest {
        MockWebServer().use { server ->
            server.start()
            val session = Session(server.url("/music/").toString(), "music", "server", "fixture", "secret", accountId = 11)
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                assertEquals(session, chain.request().tag(Session::class.java))
                chain.proceed(chain.request())
            }.build()
            val api = ApiFactory(client).dj(session.baseUrl)
            server.enqueue(MockResponse.Builder().body("""{"connected":true,"options":{"personal":false}}""").build())
            val page = api.archive(session, DjArchiveRequest("start", 11))
            assertEquals(false, page.options?.personal)
            assertEquals("/music/api/puffdeck/dj/chats", server.takeRequest().url.encodedPath)
            assertNull(page.options?.name)
            server.enqueue(MockResponse.Builder().body("""{"options":{"name":"Nova"}}""").build())
            assertEquals("Nova", api.archive(session, DjArchiveRequest("start", 11)).options?.name)
            server.takeRequest()
            server.enqueue(MockResponse.Builder().body("{}").build())
            api.archive(session, DjArchiveRequest("options", 11, options = DjOptions(personal = false)))
            assertFalse(server.takeRequest().body!!.utf8().contains("\"name\""))
            server.enqueue(MockResponse.Builder().body("{}").build())
            api.archive(session, DjArchiveRequest("options", 11, options = DjOptions(name = "Nova")))
            assertTrue(server.takeRequest().body!!.utf8().contains(""""name":"Nova""""))
            val chat = DjConversation(listOf(DjLine("Question", true), DjLine("Reply")))
            server.enqueue(MockResponse.Builder().body("{}").build())
            api.archive(session, DjArchiveRequest("save", 11, chat = chat))
            val body = server.takeRequest().body!!.utf8()
            assertTrue(body.contains(""""accountId":11"""))
            assertTrue(body.contains("Question"))
            assertFalse(body.contains("secret"))
            assertFalse(body.contains("code"))
            assertFalse(body.contains("email"))
            server.enqueue(MockResponse.Builder().body("""{"connected":true}""").build())
            assertTrue(api.dj(session, DjRequest("status")).connected)
            assertEquals("/music/api/puffdeck/dj", server.takeRequest().url.encodedPath)
        }
    }
}
