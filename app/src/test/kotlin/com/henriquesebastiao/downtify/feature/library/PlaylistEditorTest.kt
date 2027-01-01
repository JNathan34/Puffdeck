package com.henriquesebastiao.downtify.feature.library

import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.ui.common.PreviewData
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class PlaylistEditorTest {
    @Test
    fun createOnceThenRetrySongSaveWithCanonicalName() = runTest {
        val library = mockk<LibraryRepository>()
        val changes = mutableListOf<Boolean>()
        val editor = PlaylistEditor(library, this) { changes.add(it) }
        coEvery { library.createPlaylist("My/mix") } returns "My_mix"
        coEvery { library.addPlaylistTracks("My_mix", listOf("t2", "t1")) } throws IOException() andThen Unit
        editor.start()
        editor.create("   ")
        assertFalse(editor.busy)
        editor.create("My/mix")
        editor.create("My/mix")
        testScheduler.runCurrent()
        assertEquals(PlaylistStep.AddSongs("My_mix"), editor.step)
        editor.selectedIds.addAll(listOf("t2", "t1"))
        editor.save()
        testScheduler.runCurrent()
        assertNotNull(editor.error)
        assertEquals(PlaylistStep.AddSongs("My_mix"), editor.step)
        editor.save()
        testScheduler.runCurrent()
        assertNull(editor.step)
        assertEquals(listOf(true, false), changes)
        coVerify(exactly = 1) { library.createPlaylist(any()) }
        coVerify(exactly = 2) { library.addPlaylistTracks("My_mix", listOf("t2", "t1")) }
    }

    @Test
    fun songMenuSkipsDuplicatesAndCanCreateWithTheSong() = runTest {
        val library = mockk<LibraryRepository>()
        val editor = PlaylistEditor(library, this) {}
        val song = PreviewData.tracks.first()
        coEvery { library.editablePlaylists() } returns PreviewData.playlists
        coEvery { library.createPlaylist("Test") } returns "Test"
        coEvery { library.addPlaylistTracks(any(), any()) } returns Unit
        editor.pick(song)
        testScheduler.runCurrent()
        editor.choose(PreviewData.playlists.first())
        assertFalse(editor.busy)
        editor.choose(PreviewData.playlists.last())
        testScheduler.runCurrent()
        coVerify(exactly = 1) { library.addPlaylistTracks("Late Night Drive", listOf(song.id)) }
        editor.pick(song)
        testScheduler.runCurrent()
        editor.start()
        editor.create("Test")
        testScheduler.runCurrent()
        coVerify(exactly = 1) { library.addPlaylistTracks("Test", listOf(song.id)) }
        assertNull(editor.step)
    }
}
