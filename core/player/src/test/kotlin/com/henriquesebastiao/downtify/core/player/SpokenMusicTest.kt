package com.henriquesebastiao.downtify.core.player

import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpokenMusicTest {
    private val first = Track(
        id = "a", file = "a.flac", title = "Été", artist = "Léa & Joey", artists = listOf("Léa", "Joey"),
        album = "North", albumArtist = "Léa", albumId = "north1", artistId = "lea", trackNumber = 1,
        year = "2026", duration = 120.0, codec = "flac", bitrate = 0, sampleRate = 44100, channels = 2,
        size = 100L, added = 0L, hasCover = true, playlists = emptyList(),
    )
    private val second = first.copy(id = "b", title = "Stand by Me", trackNumber = 2)
    private val third = first.copy(
        id = "c", artist = "Río", artists = listOf("Río"), albumArtist = "Río", artistId = "rio", albumId = "north2",
    )
    private val list = Playlist("mood.m3u", false, "", listOf("a", "missing", "b", "a"), displayName = "Night Ride")
    private val catalog = CarLibrary(
        LibrarySnapshot(listOf(first, second, third)),
        listOf(list, list.copy(name = "gone", displayName = "Empty", trackIds = listOf("gone"))),
        listOf("c", "a"), emptySet(),
    )

    @Test fun songMatchesArtistIncludingCollaboratorsAndPunctuation() {
        assertNull(catalog.spokenMusic("play Été"))
        assertEquals(listOf(first), catalog.spokenMusic("PLAY the song Ete by Joey!")?.tracks)
        assertEquals(listOf(first), catalog.spokenMusic("play ete by lea and joey")?.tracks)
        assertEquals(listOf(third), catalog.spokenMusic("Été by Rio on Simply Sound.")?.tracks)
        assertEquals(listOf(second), catalog.spokenMusic("Stand by Me")?.tracks)
        assertEquals(listOf(second), catalog.spokenMusic("Play Stand by Me by Lea.")?.tracks)
        assertNull(catalog.spokenMusic("play Stand by Me by Rio"))
    }

    @Test fun artistAndAlbumResolveFullCollectionsInLibraryOrder() {
        assertEquals(listOf(second, first), catalog.spokenMusic("Play music by Lea")?.tracks)
        assertEquals("lea", catalog.spokenMusic("play artist Lea")?.context?.refId)
        assertEquals(listOf(third), catalog.spokenMusic("play Rio")?.tracks)
        assertNull(catalog.spokenMusic("play album North"))
        val album = catalog.spokenMusic("play the album North by Léa")
        assertEquals(listOf(first, second), album?.tracks)
        assertEquals("north1", album?.context?.refId)
    }

    @Test fun aSongAndItsSingleReleaseCanAgreeOnOneQueue() {
        val single = third.copy(album = third.title)
        val index = CarLibrary(LibrarySnapshot(listOf(single)), emptyList(), emptyList(), emptySet())
        assertEquals(listOf(single), index.spokenMusic("play Ete by Rio")?.tracks)
        assertEquals(PlaybackContextType.Album, index.spokenMusic("play album Ete")?.context?.type)
    }

    @Test fun playlistUsesItsDisplayNameAndPreservesRepeats() {
        val result = catalog.spokenMusic("play my playlist Night Ride")
        assertEquals("mood.m3u", result?.context?.refId)
        assertEquals(listOf(first, second, first), result?.tracks)
        assertEquals(result, catalog.spokenMusic("Night Ride"))
        assertNull(catalog.spokenMusic("play playlist Empty"))
        assertEquals(PlaybackContextType.Liked, catalog.spokenMusic("play liked songs")?.context?.type)
        assertEquals(listOf(third, first), catalog.spokenMusic("play playlist Liked Songs")?.tracks)
    }

    @Test fun collisionsNeedAnExplicitTypeOrAnotherName() {
        val other = list.copy(name = "copy.m3u", displayName = "Stand by Me")
        val index = CarLibrary(catalog.snapshot, listOf(other, list, list.copy(name = "duplicate")), emptyList(), emptySet())
        assertNull(index.spokenMusic("play Stand by Me"))
        assertEquals("copy.m3u", index.spokenMusic("play playlist Stand by Me")?.context?.refId)
        assertEquals(listOf(second), index.spokenMusic("play track Stand by Me")?.tracks)
        assertNull(index.spokenMusic("play playlist night ride"))
    }

    @Test fun onlyAndroidSearchAllowsUniquePartialTracks() {
        assertEquals(listOf(second), catalog.spokenMusic("Stand", androidSearch = true)?.tracks)
        assertNull(catalog.spokenMusic("Stand"))
        assertNull(catalog.spokenMusic("play stand", androidSearch = true))
        assertNull(catalog.spokenMusic("album Stand", androidSearch = true))
        assertNull(catalog.spokenMusic("ete", androidSearch = true))
    }

    @Test fun rejectsEmptyOversizedUnknownAndUnsupportedRequests() {
        for (query in listOf(" ", ".", "play", "play album", "play station North", "a".repeat(513), "missing", "https://x.test")) {
            assertNull(query, catalog.spokenMusic(query))
        }
    }
}
