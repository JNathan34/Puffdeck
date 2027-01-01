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
    fun invitationUsesRecipientAndReturnsListenerPhotos() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = ApiFactory(OkHttpClient()).puffdeck(server.url("/music/").toString())
            server.enqueue(MockResponse.Builder().body("""{"invited":[42]}""").build())
            assertEquals(listOf(42), api.command(SocialCommand("room_invite", "session", 42)).invited)
            val request = server.takeRequest().body!!.utf8()
            assertTrue(request.contains(""""peer":42"""))
            assertTrue(request.contains(""""roomId":"session""""))
            assertFalse(request.contains("code"))
            val host = """{"id":7,"name":"Kai","avatar":"abc","state":"host"}"""
            server.enqueue(MockResponse.Builder().body("""{"invitations":[{"roomId":"session","sender":$host}]}""").build())
            val invite = api.command(SocialCommand("room_inbox")).invitations.single()
            assertEquals("abc", invite.sender.avatar)
            server.enqueue(MockResponse.Builder().body("""{"roomId":"session","members":[$host],"roster":2}""").build())
            val room = api.command(SocialCommand("room_join", invite.roomId))
            assertEquals(invite.sender, room.members.single())
            assertEquals(2, room.roster)
        }
    }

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
