package com.henriquesebastiao.downtify.feature.dj

import androidx.lifecycle.ViewModelStore
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.ui.common.PreviewData
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DjFlowTest {
    private fun conflict() = retrofit2.HttpException(retrofit2.Response.error<Any>(
        409, "{}".toResponseBody(),
    ))

    private suspend fun withDj(
        linked: Boolean,
        respond: (String) -> DjReply,
        check: suspend (DjViewModel, List<DjRequest>) -> Unit,
    ) {
        val session = Session("https://fixture.test", "server", "Music", "phone", "test", accountId = 8)
        val server = mockk<ServerRepository>()
        every { server.session } returns MutableStateFlow(session)
        val factory = mockk<ApiFactory>()
        val dj = mockk<DjApi>()
        every { factory.dj(session.baseUrl) } returns dj
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(PreviewData.tracks))
        every { library.likedIds } returns MutableStateFlow(emptyList())
        coEvery { dj.archive(session, any()) } returns DjArchiveReply(
            connected = linked, options = DjOptions(personal = false), entry = DjEntry("chat", "Mix", 1L, 1L),
        )
        val calls = mutableListOf<DjRequest>()
        coEvery { dj.dj(session, capture(calls)) } coAnswers { respond(secondArg<DjRequest>().action) }
        val store = ViewModelStore()
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val model = DjViewModel(server, factory, library, mockk(), mockk())
            store.put("dj", model)
            check(model, calls)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    private suspend fun DjViewModel.waitForIdle() = withTimeout(6000) {
        while (state.busy.isNotEmpty()) delay(10)
    }

    @Test fun olderServerResumesTheSameDeviceCodeAndHandsItOffOnlyOnce() = runBlocking {
        var pending = true
        withDj(false, { action ->
            if (action == "connect") throw conflict()
            if (pending) DjReply(busy = true, code = "EXAMPLE") else DjReply(connected = true)
        }) { model, calls ->
            model.action("connect")
            model.action("connect")
            assertEquals("EXAMPLE", model.state.code)
            assertEquals(true, model.takeHandoff())
            assertEquals(false, model.takeHandoff())
            pending = false
            model.waitForIdle()
            assertEquals(listOf("connect", "status", "status"), calls.map { it.action })
            assertEquals(true, model.state.linked)
            assertEquals("", model.state.code)
            assertEquals("", model.state.error)
        }
    }

    @Test fun alreadyLinkedOnOlderServerDoesNotCopyAnOldAnswerIntoChat() = runBlocking {
        withDj(false, { action ->
            if (action == "connect") throw conflict()
            DjReply(connected = true, kind = "answer", message = "Previous answer")
        }) { model, calls ->
            model.action("connect")
            model.waitForIdle()
            assertEquals(listOf("connect", "status"), calls.map { it.action })
            assertEquals(true, model.state.linked)
            assertEquals(emptyList<Line>(), model.state.lines)
            assertEquals("", model.state.error)
        }
    }

    @Test fun rejectedTurnWaitsAndReusesTheOriginalCandidatesOnce() = runBlocking {
        var attempt = 0
        var poll = 0
        withDj(true, { action ->
            when {
                action == "status" -> DjReply(connected = true, busy = poll++ == 0, kind = "answer", message = "Old")
                attempt++ == 0 -> throw conflict()
                else -> DjReply(connected = true, kind = "answer", message = "New")
            }
        }) { model, calls ->
            model.send("What should I play?")
            model.waitForIdle()
            assertEquals(listOf("chat", "status", "status", "chat"), calls.map { it.action })
            assertEquals(calls.first(), calls.last())
            assertEquals(listOf("What should I play?", "New"), model.state.lines.map { it.text })
            assertEquals("", model.state.error)
        }
    }

    @Test fun repeatedConflictStopsWithoutCancellingOrDisconnecting() = runBlocking {
        withDj(true, { action ->
            if (action == "chat") throw conflict()
            DjReply(connected = true)
        }) { model, calls ->
            model.send("Test")
            model.waitForIdle()
            assertEquals(listOf("chat", "status", "chat"), calls.map { it.action })
            assertEquals("chat", model.state.retry)
            assertEquals(true, model.state.linked)
            assertEquals(1, model.state.lines.size)
        }
    }

    @Test fun restoreSettingsAndDraftFromServerAndClearOnSignOut() = runBlocking {
        val session = Session("https://fixture.test", "server", "Music", "phone", "test", accountId = 8)
        val sessions = MutableStateFlow<Session?>(session)
        val server = mockk<ServerRepository>()
        every { server.session } returns sessions
        val factory = mockk<ApiFactory>()
        val dj = mockk<DjApi>()
        every { factory.dj(session.baseUrl) } returns dj
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(PreviewData.tracks))
        val card = PreviewData.tracks.first().card()
        val chat = DjConversation(listOf(Line("Dance", true), Line("Try this", cards = listOf(card))),
            choices = listOf("More"), draftIndex = 1, title = "Friday")
        val entry = DjEntry("test", "Dance", 1L, 1234L)
        val requests = mutableListOf<DjArchiveRequest>()
        coEvery { dj.archive(session, capture(requests)) } returnsMany listOf(
            DjArchiveReply(connected = true, options = DjOptions(personal = false, name = "Nova")),
            DjArchiveReply(),
            DjArchiveReply(chats = listOf(entry)),
            DjArchiveReply(entry = entry, chat = chat),
            DjArchiveReply(),
            DjArchiveReply(entry = entry.copy(revision = 2L)),
        )
        Dispatchers.setMain(Dispatchers.Unconfined)
        val store = ViewModelStore()
        try {
            val model = DjViewModel(server, factory, library, mockk(), mockk())
            store.put("dj", model)
            assertEquals(false, model.state.personal)
            assertEquals(true, model.state.linked)
            assertEquals("Nova", model.state.displayName)
            model.action("name:   ")
            assertEquals(1, requests.size)
            model.action("name: Sky   Blue ")
            assertEquals("Sky Blue", requests.last().options?.name)
            assertEquals("Sky Blue", model.state.displayName)
            assertEquals(false, model.state.naming)
            model.action("list")
            model.action("read:" + model.state.chats.single().id)
            assertEquals(chat, model.state.conversation())
            assertEquals(listOf(card), model.state.songs)
            model.action("suggestions")
            assertEquals(false, requests.last().options?.suggestions)
            assertEquals(null, requests.last().options?.name)
            model.remove(card)
            assertEquals(1L, requests.last().revision)
            assertEquals(8L, requests.last().accountId)
            assertEquals(emptyList<Pick>(), requests.last().chat?.lines?.last()?.cards)
            model.action("reset")
            assertEquals(true, model.state.lines.isEmpty())
            coVerify(exactly = 0) { dj.dj(any(), any()) }
            sessions.value = null
            assertEquals(false, model.state.linked)
            assertEquals(true, model.state.chats.isEmpty())
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test fun likedOnlyMixNeverReadsHistoryOrDownloadsAndWaitsForApproval() = runBlocking {
        val s = Session("https://fixture.test", "server", "Music", "phone", "test")
        val server = mockk<ServerRepository>()
        every { server.session } returns MutableStateFlow(s)
        val factory = mockk<ApiFactory>()
        val dj = mockk<DjApi>()
        every { factory.dj(s.baseUrl) } returns dj
        val history = mockk<ListeningHistory>()
        val catalog = mockk<CatalogRepository>()
        val library = mockk<LibraryRepository>()
        val track = PreviewData.tracks.first()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(PreviewData.tracks))
        every { library.likedIds } returns MutableStateFlow(listOf(track.id))
        coEvery { library.createPlaylist("Friday") } returns "Friday"
        coEvery { library.addPlaylistTracks("Friday", listOf(track.id)) } just Runs
        val requests = mutableListOf<DjRequest>()
        coEvery { dj.dj(s, capture(requests)) } returnsMany listOf(
            DjReply(connected = true),
            DjReply(connected = true, kind = "source"),
            DjReply(connected = true, kind = "answer", message = "Mood?", options = listOf("Light", "Upbeat", "Soft")),
            DjReply(connected = true, kind = "mix", title = "Friday", songs = listOf(DjSong(0), DjSong(-1, "No", "No")), target = 1),
            DjReply(connected = true, kind = "answer", message = "It fits the mood.", songs = listOf(DjSong(0))),
        )
        val store = ViewModelStore()
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val model = DjViewModel(server, factory, library, history, catalog)
            store.put("dj", model)
            model.action("personal")
            suspend fun waitForReply() {
                withTimeout(5000) { while (model.state.busy.isNotBlank()) delay(10) }
            }
            val other = "https://other.test/library/tracks?track=" + track.id
            assertEquals(other, model.parseInput(other))
            PreviewData.tracks.forEach { model.attach(it) }
            assertEquals(6, model.state.attachments.size)
            model.state.attachments.forEach { model.detach(it) }
            val url = s.baseUrl + "/library/tracks?track=" + track.id
            assertEquals("", model.parseInput(url))
            model.attach(track)
            assertEquals(listOf(track.card()), model.state.attachments)
            model.send("")
            waitForReply()
            assertEquals(listOf(track.card()), model.state.lines.first().cards)
            assertEquals(emptyList<Pick>(), model.state.attachments)
            assertEquals(1, requests.last().turns.first().songs.size)
            assertEquals(false, requests.last().toString().contains(url))
            assertEquals(sources.keys.toList(), model.state.choices)
            model.send("Liked songs")
            waitForReply()
            assertEquals(3, model.state.choices.size)
            model.send("Upbeat")
            withTimeout(5000) { while (model.state.busy.isNotBlank()) delay(10) }
            assertEquals(listOf("status", "chat", "chat", "chat"), requests.map { it.action })
            assertEquals(false, requests.last().personal)
            assertEquals(1, requests.last().tracks.size)
            assertEquals(listOf(track.id), model.state.songs.map { it.id })
            coVerify(exactly = 0) { library.createPlaylist(any()) }
            model.send("Why this song?")
            waitForReply()
            assertEquals(1, requests.last().draft.size)
            assertEquals("Friday", model.state.title)
            assertEquals(listOf(track.card()), model.state.lines.last().cards)
            assertEquals(listOf(track.card()), model.state.songs)
            model.action("save")
            assertEquals("Friday", model.state.lines.first { it.playlist.isNotBlank() }.playlist)
            coVerify(exactly = 1) { library.addPlaylistTracks("Friday", listOf(track.id)) }
            verify { listOf(history, catalog) wasNot Called }
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}
