package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.dto.AddPlaylistTracksRequest
import com.henriquesebastiao.downtify.core.network.dto.CreatePlaylistRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistTitle
import com.henriquesebastiao.downtify.core.network.dto.PlaylistSharing
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class PlaylistWriteTest {
    @Test
    fun titlePhotoAndVisibilityUseTheMobileApi() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = ApiFactory(OkHttpClient()).create(server.url("/music/").toString())
            val name = "Mix & more"
            server.enqueue(MockResponse.Builder().body("""{"name":"Mix & more","display_name":"Night"}""").build())
            assertEquals("Night", api.changeTitle(PlaylistTitle(name, "Night")).toModel().title)
            assertEquals("""{"name":"Mix & more","new_name":"Night"}""", server.takeRequest().body?.utf8())
            server.enqueue(MockResponse.Builder().body("""{"custom_cover":"abc"}""").build())
            api.uploadCover(name, "bytes".encodeToByteArray().toRequestBody("image/jpeg".toMediaType()))
            val upload = server.takeRequest()
            assertEquals("PUT", upload.method)
            assertEquals("/music/api/v1/playlists/cover", upload.url.encodedPath)
            assertEquals(name, upload.url.queryParameter("name"))
            assertEquals("image/jpeg", upload.headers["Content-Type"])
            assertEquals("bytes", upload.body?.utf8())
            server.enqueue(MockResponse.Builder().body("""{"custom_cover":""}""").build())
            api.resetCover(name)
            assertEquals("DELETE", server.takeRequest().method)
            val audience = PlaylistSharing(name, "shared", listOf("listener"))
            server.enqueue(MockResponse.Builder().body("""{"name":"Mix & more","visibility":"shared","shared_with":["listener"],"editors":[]}""").build())
            assertEquals(audience, api.sharePlaylist(audience))
            assertEquals("/music/api/v1/playlists/visibility", server.takeRequest().url.encodedPath)
        }
    }

    @Test
    fun serverNameAndTrackIdsSurviveRoundTrip() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = ApiFactory(OkHttpClient()).create(server.url("/music/").toString())
            server.enqueue(MockResponse.Builder().body("""{"name":"My mix","manual":true,"count":0,"track_ids":[]}""").build())
            val list = api.createPlaylist(CreatePlaylistRequest("My mix"))
            val first = server.takeRequest()
            assertEquals("POST", first.method)
            assertEquals("/music/api/v1/playlists", first.url.encodedPath)
            assertEquals("""{"name":"My mix"}""", first.body?.utf8())
            server.enqueue(MockResponse.Builder().body("""{"name":"My mix","manual":true,"added":2,"track_ids":["b","a"]}""").build())
            val updated = api.addPlaylistTracks(AddPlaylistTracksRequest(list.name, listOf("b", "a")))
            assertEquals(listOf("b", "a"), updated.trackIds)
            val second = server.takeRequest()
            assertEquals("POST", second.method)
            assertEquals("/music/api/v1/playlists/tracks", second.url.encodedPath)
            assertEquals("""{"name":"My mix","add":["b","a"]}""", second.body?.utf8())
            server.enqueue(MockResponse.Builder().body("""[{"name":"Shared","manual":true,"can_edit_tracks":true}]""").build())
            assertTrue(api.playlists().single().canEditTracks)
        }
    }
}
