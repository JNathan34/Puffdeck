package com.henriquesebastiao.downtify.feature.dj

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.DjReply
import com.henriquesebastiao.downtify.core.network.DjRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException

internal val sources = linkedMapOf("Library only" to "library", "Liked songs" to "liked", "Allow downloads" to "downloads")
internal data class Line(val text: String, val mine: Boolean = false)
internal data class Pick(val title: String, val artist: String, val id: String? = null)
internal data class DjState(
    val linked: Boolean = false,
    val email: String = "",
    val code: String = "",
    val busy: String = "",
    val error: String = "",
    val lines: List<Line> = emptyList(),
    val choices: List<String> = emptyList(),
    val source: String = "",
    val personal: Boolean = true,
    val title: String = "",
    val songs: List<Pick> = emptyList(),
    val target: Int = 0,
    val saved: String = "",
    val locked: Boolean = false,
    val result: String = "",
    val retry: String = "",
)

internal fun picks(reply: DjReply, candidates: List<Track>, library: LibrarySnapshot, source: String): List<Pick> =
    reply.songs.mapNotNull { row ->
        val external = row.index == -1 && source == "downloads" && row.artist.isNotBlank() && row.title.isNotBlank()
        val track = if (external) library.findTrack(row.title, row.artist) else candidates.getOrNull(row.index)
        when {
            track != null -> Pick(track.displayTitle, track.displayArtist, track.id)
            external -> Pick(row.title, row.artist)
            else -> null
        }
    }.distinctBy { it.title.lowercase() to it.artist.lowercase() }.take(100)

@HiltViewModel
internal class DjViewModel @Inject constructor(
    private val server: ServerRepository,
    private val factory: ApiFactory,
    private val library: LibraryRepository,
    private val history: ListeningHistory,
    private val catalog: CatalogRepository,
) : ViewModel() {
    var state by mutableStateOf(DjState())
        private set
    private var operation: Job? = null
    private val session = checkNotNull(server.session.value)
    private val api = factory.dj(session.baseUrl)
    private var created = ""
    private var added = false

    init {
        viewModelScope.launch {
            server.session.first { it != session }
            operation?.cancel()
            state = DjState()
        }
        request("status")
    }

    private fun active() = check(server.session.value == session)

    private fun run(label: String, retry: String, block: suspend () -> Unit) {
        if (state.busy.isNotEmpty() || session != server.session.value) return
        state = state.copy(busy = label, error = "", retry = "")
        operation = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = when ((e as? HttpException)?.code()) {
                    404, 405, 503 -> "AI DJ needs a Simply Sound server with Codex enabled."
                    409 -> if (retry == "save") "That playlist name is taken. Try another." else "A DJ session is busy. Try again shortly."
                    429 -> "Give the DJ a moment and try again."
                    403 -> "Check your connection and account permissions."
                    else -> if (created.isNotEmpty()) "Playlist created. Retry to finish adding songs." else "Couldn’t reach the DJ. Try again."
                }
                state = state.copy(error = reason, retry = retry)
            } finally {
                state = state.copy(busy = "", code = "")
            }
        }
    }

    fun action(event: String) {
        when (event) {
            "cancel", "disconnect" -> {
                val old = operation
                viewModelScope.launch {
                    old?.cancel()
                    old?.join()
                    request(event)
                }
            }
            "save" -> save()
            "reset" -> {
                created = ""
                added = false
                state = DjState(linked = state.linked, email = state.email, personal = state.personal)
            }
            "personal" -> state = state.copy(personal = !state.personal)
            else -> request(event)
        }
    }

    fun send(text: String) {
        val input = text.trim().take(600)
        if (input.isBlank() || state.busy.isNotEmpty() || !state.linked || created.isNotEmpty()) return
        val conversation = state.lines + Line(input, true)
        if (state.lines.isEmpty()) {
            state = state.copy(
                lines = conversation + Line("Where should I look for songs?"),
                choices = sources.keys.toList(),
            )
            return
        }
        if (state.source.isEmpty()) {
            val source = sources[input] ?: return
            state = state.copy(lines = conversation, source = source, choices = emptyList())
            request("ask")
        } else {
            state = state.copy(lines = conversation, choices = emptyList())
            request("mix")
        }
    }

    fun rename(title: String) { if (created.isEmpty()) state = state.copy(title = title.take(70)) }
    fun remove(pick: Pick) { if (created.isEmpty()) state = state.copy(songs = state.songs - pick) }

    private fun request(action: String) = run(when (action) {
        "ask" -> "Finding the right question…"
        "mix" -> "Picking your songs…"
        "connect" -> "Waiting for ChatGPT…"
        else -> "Checking connection…"
    }, action) {
        val generate = action == "ask" || action == "mix"
        val snapshot = library.library.value ?: LibrarySnapshot.Empty
        val likes = if (generate) library.likedIds.value else emptyList()
        val taste = mutableListOf<String>()
        val priority = mutableSetOf<String>()
        if (generate && state.personal) {
            val owner = session.playbackOwner
            val stats = history.report(owner, 0)
            for (row in stats.topArtists.take(8)) taste.add("Top artist: " + row.name)
            for (row in stats.topTracks.take(15)) {
                priority.add(row.trackId)
                taste.add("Played " + row.plays + " times: " + row.artist + " — " + row.name)
            }
            for (id in history.recentSongs(owner).take(12)) snapshot.byId[id]?.let {
                priority.add(id)
                taste.add("Recent: " + it.displayArtist + " — " + it.displayTitle)
            }
            for (id in likes.take(25)) snapshot.byId[id]?.let {
                priority.add(id)
                taste.add("Liked: " + it.displayArtist + " — " + it.displayTitle)
            }
        }
        val candidates = if (action != "mix") emptyList() else withContext(Dispatchers.Default) {
            val pool = if (state.source == "liked") snapshot.tracks(likes) else snapshot.tracks
            val terms = state.lines.filter { it.mine }.flatMap { it.text.lowercase().split(' ') }.filter { it.length > 3 }.take(30)
            pool.shuffled().sortedByDescending { track ->
                val label = (track.displayArtist + " " + track.displayTitle).lowercase()
                terms.count { it in label } + if (track.id in priority) 2 else 0
            }.take(550)
        }
        if (generate && state.source != "downloads" &&
            (snapshot.isEmpty || (state.source == "liked" && likes.isEmpty()))) {
            state = state.copy(source = "", choices = sources.keys.toList(), error = "No songs here yet. Choose another source.")
            return@run
        }
        val lines = state.lines.map { (if (it.mine) "Listener: " else "DJ: ") + it.text }
        val messages = if (lines.size > 10) lines.take(1) + lines.takeLast(9) else lines
        val context = if (state.songs.isEmpty()) emptyList() else state.songs.chunked(50).map { list ->
            "Draft: " + list.joinToString { it.artist + " - " + it.title }
        }
        active()
        var reply = api.dj(DjRequest(
            action, state.source.ifEmpty { "library" }, (messages + context).map { it.take(600) },
            candidates.map { (it.displayArtist + " — " + it.displayTitle).take(110) },
            taste.map { it.take(155) }, state.personal,
        ))
        while (reply.busy) {
            state = state.copy(code = reply.code)
            delay(if (reply.code.isEmpty()) 1100 else 2200)
            active()
            reply = api.dj(DjRequest("status"))
        }
        state = state.copy(linked = reply.connected, email = reply.email.ifBlank { state.email })
        when {
            action == "disconnect" -> state = DjState()
            action == "status" && reply.connected -> Unit
            action == "cancel" && state.source.isNotEmpty() && state.songs.isEmpty() ->
                state = state.copy(choices = sources.keys.toList(), source = "")
            reply.error.isNotEmpty() -> state = state.copy(error = reply.error, retry = action)
            action == "ask" -> state = state.copy(lines = state.lines + Line(reply.question), choices = reply.options)
            action == "mix" -> {
                val list = picks(reply, candidates, snapshot, state.source)
                state = state.copy(
                    lines = state.lines + Line(reply.note), title = reply.title, songs = list, target = reply.target,
                    error = if (list.isEmpty()) "No matches. Try changing your request." else "",
                )
            }
        }
    }

    private fun save() = run("Checking songs…", "save") {
        val list = state.songs
        val local = list.mapNotNull { it.id }
        val wanted = list.filter { it.id == null && state.source == "downloads" }
        val matches = mutableListOf<RemoteSong>()
        for (batch in wanted.chunked(3)) {
            active()
            matches += coroutineScope { batch.map { song -> async { catalog.djMatch(song.title, song.artist) } }.awaitAll().filterNotNull() }
            state = state.copy(busy = "Checking downloads · " + matches.size + " matched")
        }
        if (local.isEmpty() && matches.isEmpty()) {
            state = state.copy(error = "No exact catalogue matches. No playlist was created.")
            return@run
        }
        active()
        state = state.copy(busy = "Saving playlist…")
        if (created.isEmpty()) created = library.createPlaylist(state.title.trim())
        state = state.copy(locked = true)
        active()
        if (!added && local.isNotEmpty()) {
            library.addPlaylistTracks(created, local)
            added = true
        }
        active()
        if (matches.isNotEmpty()) check(catalog.downloadIntoPlaylist(matches.distinctBy { it.id }, created) is ServerResult.Ok)
        val details = buildList {
            add(local.size.toString() + " added")
            if (matches.isNotEmpty()) add(matches.distinctBy { it.id }.size.toString() + " queued for download")
            if (wanted.size > matches.size) add((wanted.size - matches.size).toString() + " unmatched")
        }
        state = state.copy(saved = created, result = details.joinToString(" · "))
    }
}
