package com.henriquesebastiao.downtify.feature.social

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.core.player.ReadAheadBuffer
import com.henriquesebastiao.downtify.core.player.ReadAheadStatus
import com.henriquesebastiao.downtify.ui.common.PreviewData
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomPlaybackTest {
    @Test fun guestTapsAndQueueActionsGoToTheHostInOrderWithoutChangingLocalPlayback() = runTest {
        val tracks = PreviewData.tracks
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(tracks))
        val sessions = mockk<SessionStore>()
        every { sessions.current } returns mockk()
        val ahead = mockk<ReadAheadBuffer>()
        every { ahead.state } returns MutableStateFlow(ReadAheadStatus())
        val controller = PlayerController(mockk(), library, mockk(), sessions, mockk(), ahead, backgroundScope)
        val requests = mutableListOf<Pair<String, Boolean>>()
        controller.enterRoom { track, play -> requests.add(track.id to play) }
        controller.play(tracks, 1, PlaybackContext(PlaybackContextType.Songs, "", ""))
        controller.addToQueue(tracks[2])
        controller.addToQueue(tracks[3])
        assertEquals(listOf(tracks[1].id to true, tracks[2].id to false, tracks[3].id to false), requests)
        assertTrue(controller.inRoom)
        assertFalse(controller.state.value.hasMedia)
        controller.inRoom = false
        assertFalse(controller.inRoom)
    }
}
