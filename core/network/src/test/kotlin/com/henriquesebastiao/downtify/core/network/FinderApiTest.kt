package com.henriquesebastiao.downtify.core.network

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class FinderApiTest {
    @Test
    fun artistAndReleaseRequestsKeepServerPrefixAndIdentifiers() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = ApiFactory(OkHttpClient()).createWeb(server.url("/music/").toString())
            val name = "Sky & Sea / Rio"
            fun respond(body: String) = server.enqueue(MockResponse.Builder().body(body).build())
            respond("""{"artists":[{"artist_id":"18","name":"$name"}]}""")
            val artist = CatalogJson.artists(api.findArtists(name, 25)).single()
            val query = server.takeRequest().url
            assertEquals("/music/api/finder/search", query.encodedPath)
            assertEquals(name, query.queryParameter("query"))
            respond("{}")
            api.artistProfile(artist.id)
            assertEquals("/music/api/finder/artist?artist_id=18", server.takeRequest().url.encodedPathAndQuery())
            respond("""{"songs":[]}""")
            api.artistSongs(artist.id, artist.name)
            val songs = server.takeRequest().url
            assertEquals("/music/api/finder/artist/songs", songs.encodedPath)
            assertEquals("18", songs.queryParameter("artist_id"))
            assertEquals(name, songs.queryParameter("name"))
            respond("""[{"album_id":"78","url":"album","name":"Tides"}]""")
            val release = CatalogJson.albums(api.artistReleases(artist.id)).single()
            assertEquals("/music/api/finder/artist/albums?artist_id=18", server.takeRequest().url.encodedPathAndQuery())
            respond("""{"tracks":[]}""")
            api.releaseTracks(release.id)
            assertEquals("/music/api/finder/album?album_id=78", server.takeRequest().url.encodedPathAndQuery())
        }
    }

    private fun okhttp3.HttpUrl.encodedPathAndQuery() = "$encodedPath?$encodedQuery"
}
