package com.henriquesebastiao.downtify.core.network

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test

class ChatApiTest {
    @Test
    fun messagesAndAttachmentsUnderServerPath() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = ApiFactory(OkHttpClient()).puffdeck(server.url("/music/").toString())
            server.enqueue(MockResponse.Builder().body("""{"people":[{"name":"Kai","id":42,"handle":"kaim","avatar":"abc","state":"new"}]}""").build())
            assertEquals("abc", api.command(SocialCommand("search", query = "kai")).people.single().avatar)
            assertTrue(server.takeRequest().body!!.utf8().contains("kai"))
            val id = 1798790460001234567L
            server.enqueue(MockResponse.Builder().body("""{"messages":[{"id":$id,"kind":"gif","mine":true,"time":1798790460001}]}""").build())
            assertEquals(id, api.upload(42, "test".toRequestBody()).messages.single().id)
            val upload = server.takeRequest()
            assertEquals("/music/api/puffdeck/upload/42", upload.url.encodedPath)
            assertEquals("test", upload.body!!.utf8())
            server.enqueue(MockResponse.Builder().body("test").build())
            assertEquals("test", api.media(id).use { it.string() })
            assertEquals("/music/api/puffdeck/media/$id", server.takeRequest().url.encodedPath)
        }
    }
}
