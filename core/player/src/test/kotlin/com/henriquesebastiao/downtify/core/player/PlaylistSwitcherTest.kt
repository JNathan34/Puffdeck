package com.henriquesebastiao.downtify.core.player

import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.library.RecentsRepository
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistSwitcherTest {
    private val paired = Session("https://fixture.test", "server", "Test", "device", "fixture")
    private val song = Track(
        id = "one", file = "one.flac", title = "First", artist = "Artist",
        artists = listOf("Artist"), album = "Album", albumArtist = "Artist",
        albumId = "album", artistId = "artist", trackNumber = 1, year = "2026",
        duration = 123.0, codec = "flac", bitrate = 900_000, sampleRate = 44_100, channels = 2,
        size = 100, added = 0, hasCover = false, playlists = emptyList(),
    )
    private val snapshot = LibrarySnapshot(listOf(song, song.copy(id = "two"), song.copy(id = "book", file = "b.m4b")))
    private val a = Playlist("a.m3u", false, "", listOf("gone", "one", "two"), displayName = "A")
    private val b = Playlist("b.m3u", false, "", listOf("two"), favorite = true, displayName = "B")
    private val aContext = PlaybackContext(PlaybackContextType.Playlist, a.name, a.title)
    private val bContext = PlaybackContext(PlaybackContextType.Playlist, b.name, b.title)
    private val lists = MutableStateFlow(listOf(a, b))
    private val recents = mockk<RecentsRepository>(relaxed = true)
    private val sessions = mockk<SessionStore>().also { every { it.current } returns paired }
    private val library = mockk<LibraryRepository>().also {
        every { it.library } returns MutableStateFlow<LibrarySnapshot?>(snapshot)
        every { it.playlists } returns lists
        every { it.likedIds } returns MutableStateFlow(emptyList())
    }
    private val switcher = PlaylistSwitcher(library, recents, sessions)

    @Test fun namedRequestChangesTheQueueOnlyForAnActiveListenerAndAUniqueMatch() = runTest {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setLooper(Looper.getMainLooper()).build()
        val catalog = CarLibrary(snapshot, lists.value, emptyList(), emptySet())
        try {
            player.setMediaItems(listOf(MediaItems.from(song, paired.baseUrl)), 0, 12_345L)
            assertFalse(switcher.playNamed(player, paired, catalog, "play song First", false) { true })
            assertFalse(switcher.playNamed(player, paired, catalog, "play playlist B", false) { false })
            var checks = 0
            assertFalse(switcher.playNamed(player, paired, catalog, "play playlist B", false) { ++checks == 1 })
            every { sessions.current } returns null
            assertFalse(switcher.playNamed(player, paired, catalog, "play playlist B", false) { true })
            every { sessions.current } returns paired.copy(token = "other")
            assertFalse(switcher.playNamed(player, paired, catalog, "play playlist B", false) { true })
            assertEquals("one", player.currentMediaItem?.mediaId)
            assertEquals(12_345L, player.currentPosition)
            assertFalse(player.playWhenReady)
            every { sessions.current } returns paired
            assertTrue(switcher.playNamed(player, paired, catalog, "play playlist B", false) { true })
            assertEquals("two", player.currentMediaItem?.mediaId)
            assertEquals(bContext, MediaItems.contextOf(player.playlistMetadata))
            assertTrue(player.playWhenReady)
            coVerify(exactly = 1) { recents.record(paired, bContext, null, any()) }
        } finally {
            player.release()
        }
    }

    @Test fun cycleSkipsUnplayableListsAndNeverRestartsTheOnlyEligiblePlaylist() {
        val all = listOf(
            a, b, a.copy(name = "liked", liked = true), a.copy(name = "empty", trackIds = emptyList()),
            a.copy(name = "deleted", trackIds = listOf("gone")), a.copy(name = "book", trackIds = listOf("book")),
            a.copy(name = "books", displayName = "Audiobooks"),
        )
        assertEquals(bContext, nextMusicPlaylist(snapshot, all, null)?.context)
        assertEquals(aContext, nextMusicPlaylist(snapshot, all, bContext)?.context)
        assertEquals(bContext, nextMusicPlaylist(snapshot, all, aContext)?.context)
        assertNull(nextMusicPlaylist(snapshot, all - b, aContext))
        assertNull(nextMusicPlaylist(snapshot, emptyList(), null))
    }

    @Test fun firstPressRestoresPositionThenConsecutivePressesChangePlaylistsAndUpdateHome() = runTest {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setLooper(Looper.getMainLooper()).build()
        try {
            player.setMediaItems(listOf(MediaItems.from(song, paired.baseUrl)), 0, 12_345L)
            assertEquals(Player.STATE_IDLE, player.playbackState)
            assertTrue(switcher.run(player, paired) { true })
            assertTrue(player.playWhenReady)
            assertEquals(12_345L, player.currentPosition)
            assertEquals("one", player.currentMediaItem?.mediaId)
            assertTrue(switcher.run(player, paired) { true })
            assertEquals("two", player.currentMediaItem?.mediaId)
            assertEquals(bContext, MediaItems.contextOf(player.playlistMetadata))
            assertTrue(switcher.run(player, paired) { true })
            assertEquals(aContext, MediaItems.contextOf(player.playlistMetadata))
            assertEquals(2, player.mediaItemCount)
            assertEquals("one", player.currentMediaItem?.mediaId)
            player.pause()
            assertTrue(switcher.run(player, paired) { true })
            assertEquals(aContext, MediaItems.contextOf(player.playlistMetadata))
            coVerify(exactly = 1) { recents.record(paired, aContext, null, any()) }
            coVerify(exactly = 1) { recents.record(paired, bContext, null, any()) }
        } finally {
            player.release()
        }
    }

    @Test fun emptyQueueCanStartAPlaylistButNoAlternativesOrLostRouteOrAccountCannotReplaceIt() = runTest {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setLooper(Looper.getMainLooper()).build()
        try {
            var activeChecks = 0
            assertFalse(switcher.run(player, paired) { ++activeChecks == 1 })
            assertEquals(0, player.mediaItemCount)
            assertTrue(switcher.run(player, paired) { true })
            assertEquals("two", player.currentMediaItem?.mediaId)
            lists.value = listOf(b)
            assertFalse(switcher.run(player, paired) { true })
            assertEquals("two", player.currentMediaItem?.mediaId)
            player.pause()
            every { sessions.current } returns paired.copy(token = "other", accountId = 2)
            assertFalse(switcher.run(player, paired) { true })
            assertFalse(player.playWhenReady)
        } finally {
            player.release()
        }
    }
}
