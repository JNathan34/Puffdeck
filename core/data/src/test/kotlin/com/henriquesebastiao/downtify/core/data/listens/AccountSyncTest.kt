package com.henriquesebastiao.downtify.core.data.listens

import androidx.room.Room
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.henriquesebastiao.downtify.core.data.settings.Backdrop
import com.henriquesebastiao.downtify.core.data.settings.Look
import com.henriquesebastiao.downtify.core.data.settings.LookBook
import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import com.henriquesebastiao.downtify.core.data.settings.SettingsRepository
import com.henriquesebastiao.downtify.core.data.settings.ThemeMode
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.db.TrackEntity
import com.henriquesebastiao.downtify.core.data.library.RecentsRepository
import com.henriquesebastiao.downtify.core.data.playback.PlaybackCodec
import com.henriquesebastiao.downtify.core.model.PlaybackSnapshot
import com.henriquesebastiao.downtify.core.model.SavedPlaybackItem
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.AuthInterceptor
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountSyncTest {
    private val song = Track(
        id = "one", file = "one.flac", title = "Song", artist = "Artist",
        artists = listOf("Artist"), album = "Record", albumArtist = "Artist",
        albumId = "album", artistId = "artist", trackNumber = 1, year = "2026",
        duration = 90.0, codec = "flac", bitrate = 900_000, sampleRate = 44_100, channels = 2,
        size = 100, added = 0, hasCover = false, playlists = emptyList(),
    )

    @Test fun wallpaperRequestsAreBoundToTheCurrentAccount() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val session = Session(server.url("/").toString(), "s", "Music", "phone", "alice", "Alice", 10)
            val sessions = mockk<SessionStore>()
            every { sessions.current } returns session
            val factory = ApiFactory(OkHttpClient.Builder().addInterceptor(AuthInterceptor(sessions)).build())
            val api = factory.account(session.baseUrl)
            val name = "fa3134e9-0d96-4a76-92ed-455a729b70a1.gif"
            server.enqueue(MockResponse.Builder().code(204).build())
            api.uploadWallpaper(session, 10, name, "image".toRequestBody())
            val upload = server.takeRequest()
            assertEquals("/api/puffdeck/wallpaper/10/" + name, upload.url.encodedPath)
            assertEquals("Bearer alice", upload.headers["Authorization"])
            assertEquals("image", upload.body!!.utf8())
            server.enqueue(MockResponse.Builder().body("image").build())
            assertEquals("image", api.wallpaper(session, 10, name).use { it.string() })
            assertEquals("Bearer alice", server.takeRequest().headers["Authorization"])
            every { sessions.current } returns session.copy(token = "bob", accountId = 11)
            server.enqueue(MockResponse.Builder().code(403).build())
            assertTrue(runCatching { api.wallpaper(session, 10, name).close() }.isFailure)
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun themeAndLibraryRestoreOnFreshPhoneWithOnlyEditedKeysSent() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, DowntifyDatabase::class.java).build()
        db.tracks().upsert(listOf(TrackEntity.from(song)))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val sessions = mockk<SessionStore>(relaxed = true)
        val history = ListeningHistory(context)
        try {
            MockWebServer().use { server ->
                server.start()
                val a = Session(server.url("/").toString(), "server", "Music", "phone", "alice", "Alice", 10)
                val paired = MutableStateFlow<Session?>(a)
                every { sessions.session } returns paired
                every { sessions.current } answers { paired.value }
                val factory = ApiFactory(OkHttpClient.Builder().addInterceptor(AuthInterceptor(sessions)).build())
                scope.cancel()
                val account = AccountSync(sessions, factory, db, history, scope)
                fun reply(body: String) = server.enqueue(MockResponse.Builder().body(body).build())
                val device = object : DataStore<Preferences> {
                    override val data = MutableStateFlow(emptyPreferences())
                    override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                        transform(data.value).also { data.value = it }
                }
                val settings = SettingsRepository(device, account)
                val name = "fa3134e9-0d96-4a76-92ed-455a729b70a1.gif"
                val book = LookBook(Look(backdrop = Backdrop.Stars),
                    mapOf("Mine" to Look(backdrop = Backdrop.Photo, photo = name)), setOf(name))
                settings.setLooks(book)
                settings.setAppScale(90)
                settings.setLibraryStart(LibraryTab.Artists)
                settings.setBottomBar("Downloads,Home,DJ")
                val raw = account.read(a, "preferences").single()
                val page = JSONObject().put("accountId", 10).put("preferences", raw).toString()
                reply("""{"accountId":10}""")
                reply(page)
                assertTrue(account.sync(a))
                val fields = JSONObject(server.takeRequest().body!!.utf8()).getJSONArray("fields")
                assertEquals(setOf("theme_studio_v1", "app_scale", "library_start", "bottom_bar_v1"),
                    (0 until fields.length()).map(fields::getString).toSet())
                server.takeRequest()
                history.writableDatabase.delete("account_state", null, null)
                val fresh = a.copy(deviceId = "fresh", token = "tablet")
                paired.value = fresh
                assertEquals(LookBook(), settings.settings.first().looks)
                reply(page)
                assertTrue(account.sync(fresh))
                assertEquals("Bearer tablet", server.takeRequest().headers["Authorization"])
                val restored = settings.settings.first()
                assertEquals(book, restored.looks)
                assertEquals(90, restored.appScale)
                assertEquals(LibraryTab.Artists, restored.libraryStart)
                assertEquals("Downloads,Home,DJ", restored.bottomBar)
                settings.setTheme(ThemeMode.Dark)
                reply("""{"accountId":10}""")
                reply(page)
                assertTrue(account.sync(fresh))
                assertEquals("""["theme"]""", JSONObject(server.takeRequest().body!!.utf8()).getJSONArray("fields").toString())
            }
        } finally {
            scope.cancel()
            history.close()
            db.close()
        }
    }

    @Test fun serverHistoryIsPrivateAcrossSwitchReinstallAndOfflineRetry() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, DowntifyDatabase::class.java).build()
        db.tracks().upsert(listOf(TrackEntity.from(song)))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val sessions = mockk<SessionStore>(relaxed = true)
        val history = ListeningHistory(context)
        try {
            MockWebServer().use { server ->
                server.start()
                val a = Session(server.url("/").toString(), "server", "Music", "phone", "alice", "Alice", 10)
                val b = a.copy(token = "bob", username = "Bob", accountId = 11)
                val paired = MutableStateFlow<Session?>(a)
                every { sessions.session } returns paired
                every { sessions.current } answers { paired.value }
                val factory = ApiFactory(OkHttpClient.Builder().addInterceptor(AuthInterceptor(sessions)).build())
                val account = AccountSync(sessions, factory, db, history, scope)
                val reporter = ListenReporter(context, db, sessions, factory, history, account)
                fun reply(body: String) = server.enqueue(MockResponse.Builder().body(body).build())
                val recent = """{"key":"Album:album","type":"Album","title":"Record","id":"album","time":20}"""
                val played = """{"id":3,"play":"play1","time":20,"title":"Song","artist":"Artist","album":"Record","seconds":90}"""
                val page = """{"accountId":10,"total":1,"plays":[$played],"preferences":"{}","recent":[${JSONObject.quote(recent)}]}"""
                reply(page)
                assertTrue(account.sync(a))
                assertEquals("Bearer alice", server.takeRequest().headers["Authorization"])
                assertEquals(mapOf("one" to 1L), history.counts(a.accountOwner).first())
                assertEquals("Record", RecentsRepository(account).recents(owner = a.accountOwner).first().single().title)
                assertTrue(RecentsRepository(account).recents(owner = b.accountOwner).first().isEmpty())
                history.record(a.accountOwner, "offline", 40, song)
                paired.value = b
                assertEquals(ListenFlusher.Result.Done, reporter.flush())
                assertEquals(1, server.requestCount)
                assertTrue(history.pending(b.accountOwner).isEmpty())
                assertEquals("offline", history.pending(a.accountOwner).single().playId)
                reply("""{"accountId":11}""")
                assertTrue(account.sync(b))
                assertEquals("Bearer bob", server.takeRequest().headers["Authorization"])
                assertTrue(history.counts(b.accountOwner).first().isEmpty())
                assertTrue(RecentsRepository(account).recents().first().isEmpty())
                assertTrue(account.read(b, "preferences").isEmpty())
                assertFalse(account.sync(a))
                reply(page)
                assertFalse(account.sync(b))
                server.takeRequest()
                assertTrue(history.recentSongs(b.accountOwner).isEmpty())
                val again = a.copy(deviceId = "new", token = "fresh", username = "Renamed")
                paired.value = again
                assertEquals(a.accountOwner, again.accountOwner)
                reply("""{"accountId":10}""")
                reply("""{"accountId":10,"total":2,"plays":[${played.replace("play1","offline").replace(":3,",":4,")}]}""")
                assertEquals(ListenFlusher.Result.Done, reporter.flush())
                val attempt = server.takeRequest()
                assertEquals("Bearer fresh", attempt.headers["Authorization"])
                assertEquals("offline", JSONObject(attempt.body!!.utf8()).getString("play"))
                assertEquals(3L, JSONObject(server.takeRequest().body!!.utf8()).getLong("after"))
                assertTrue(history.pending(a.accountOwner).isEmpty())
                assertEquals(2, history.report(a.accountOwner, 0).plays)
                history.writableDatabase.delete("listens", null, null)
                reply(page)
                assertTrue(account.sync(again))
                assertEquals("one", history.lastSong(again.accountOwner))
                reply("""{"accountId":10,"total":0}""")
                reply("""{"accountId":10,"total":0}""")
                assertTrue(account.sync(again))
                assertNull(history.lastSong(again.accountOwner))
            }
        } finally {
            scope.cancel()
            history.close()
            db.close()
        }
    }

    @Test fun preferencesAndUnsentQueuesBelongToTheAccountThatEditedThem() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, DowntifyDatabase::class.java).build()
        val history = ListeningHistory(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val sessions = mockk<SessionStore>(relaxed = true)
        val owner = Session("https://fixture.invalid", "s", "Music", "device", "first", "One", 1)
        val other = owner.copy(token = "second", accountId = 2)
        val paired = MutableStateFlow<Session?>(owner)
        every { sessions.current } answers { paired.value }
        every { sessions.session } returns paired
        val account = AccountSync(sessions, mockk(), db, history, scope)
        val device = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
        val settings = SettingsRepository(device, account)
        try {
            settings.setTheme(ThemeMode.Dark)
            assertFalse(settings.settings.first().swipeToQueue)
            assertFalse(settings.settings.first().mixAudio)
            assertEquals(LibraryTab.Songs, settings.settings.first().libraryStart)
            settings.setLibraryStart(LibraryTab.Artists)
            settings.setBottomBar("Home,Search,DJ,Library")
            settings.setMixAudio(true)
            settings.setSwipeToQueue(true)
            assertTrue(JSONObject(account.read(owner, "preferences").single()).getBoolean("swipe_to_queue"))
            settings.setOfflineDirectory("content://local-folder")
            assertFalse(account.read(owner, "preferences").single().contains("local-folder"))
            account.edit(owner, "playback") { """{"index":2}""" }
            paired.value = other
            assertEquals(ThemeMode.System, settings.settings.first().theme)
            assertEquals("", settings.settings.first().bottomBar)
            assertEquals(LibraryTab.Songs, settings.settings.first().libraryStart)
            assertFalse(settings.settings.first().swipeToQueue)
            assertEquals("content://local-folder", settings.settings.first().offlineDirectoryUri)
            assertTrue(account.read(other, "playback").isEmpty())
            settings.setTheme(ThemeMode.Light)
            account.edit(owner, "playback") { "{}" }
            paired.value = owner.copy(token = "reconnected", deviceId = "another")
            assertEquals(ThemeMode.Dark, settings.settings.first().theme)
            assertTrue(SettingsRepository(device, account).settings.first().swipeToQueue)
            assertTrue(SettingsRepository(device, account).settings.first().mixAudio)
            assertEquals(LibraryTab.Artists, SettingsRepository(device, account).settings.first().libraryStart)
            assertEquals("Home,Search,DJ,Library", SettingsRepository(device, account).settings.first().bottomBar)
            settings.setMixAudio(false)
            assertFalse(settings.settings.first().mixAudio)
            settings.setSwipeToQueue(false)
            assertFalse(settings.settings.first().swipeToQueue)
            assertFalse(JSONObject(account.read(owner, "preferences").single()).getBoolean("swipe_to_queue"))
            assertEquals("""{"index":2}""", account.read(owner, "playback").single())
        } finally {
            scope.cancel()
            history.close()
            db.close()
        }
    }

    @Test fun savedQueueRoundTripsAndClearingRemovesIt() {
        val snapshot = PlaybackSnapshot(listOf(SavedPlaybackItem("one", "Song", "Artist")), 0, 12_345)
        assertEquals(snapshot, PlaybackCodec.restore("owner", PlaybackCodec.cloud(snapshot)))
        assertNull(PlaybackCodec.restore("owner", PlaybackCodec.cloud(null)))
        val longQueue = PlaybackSnapshot(List(5000) { SavedPlaybackItem("song-$it", "Song", "Band") }, 416, 3500)
        assertEquals(longQueue, PlaybackCodec.restore("owner", PlaybackCodec.cloud(longQueue)))
    }
}
