package com.henriquesebastiao.downtify.feature.collection

import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.mosaicIds
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class PlaylistToolsTest {
    @Test fun mosaicSkipsMissingAndRepeatedAlbumsAndHonoursAPhoto() {
        val list = PreviewData.playlists.first()
        val tracks = PreviewData.tracks
        assertEquals(listOf("t1", "t6", "t7", "t8"), mosaicIds(list, tracks.asSequence()))
        assertEquals(listOf("t6", "t7"), mosaicIds(list, tracks.drop(5).take(2).asSequence()))
        assertTrue(mosaicIds(list, sequenceOf(tracks.first().copy(hasCover = false))).isEmpty())
        val photo = PlaylistDto("Roads", customCover = "123").toModel()
        assertTrue(mosaicIds(photo, tracks.asSequence()).isEmpty())
    }

    @Test fun savingChangesUsesOriginalIdentity() = runTest {
        val repo = mockk<LibraryRepository>()
        val list = PlaylistDto("original", mine = true, visibility = "shared", sharedWith = listOf("friend"))
        coEvery { repo.playlistDetails("original") } returns list
        coEvery { repo.updatePlaylist(any(), any(), any(), any()) } returns Unit
        val tools = PlaylistTools(repo, this)
        tools.open(PlaylistPanel.Edit, "original")
        testScheduler.runCurrent()
        tools.title = "New title"
        tools.reset = true
        tools.save()
        testScheduler.runCurrent()
        coVerify { repo.updatePlaylist("original", "New title", null, true) }
        assertNull(tools.panel)
    }

    @Test fun aListenerCannotEditAnotherUsersPlaylist() = runTest {
        val repo = mockk<LibraryRepository>()
        coEvery { repo.playlistDetails("shared") } returns PlaylistDto("shared", mine = false)
        val tools = PlaylistTools(repo, this)
        tools.open(PlaylistPanel.Edit, "shared")
        testScheduler.runCurrent()
        tools.title = "New title"
        tools.save()
        coVerify(exactly = 0) { repo.updatePlaylist(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repo.sharePlaylist(any()) }
    }
}
