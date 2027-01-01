package com.henriquesebastiao.downtify.feature.dj

import android.net.Uri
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
import com.henriquesebastiao.downtify.core.network.DjTurn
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
internal const val maxAttachments = 6
internal data class Line(
    val text: String,
    val mine: Boolean = false,
    val cards: List<Pick> = emptyList(),
    val mix: String = "",
    val playlist: String = "",
)
internal fun Track.card() = Pick(displayTitle, displayArtist, id)
private fun Pick.label() = (artist + " — " + title).take(160)

internal fun List<Line>.context(): List<DjTurn> {
    val recent = if (size > 12) take(1) + takeLast(11) else this
    return recent.map {
        DjTurn(if (it.mine) "listener" else "dj", it.text.take(900), it.cards.take(6).map(Pick::label))
    }
}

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
    val attachments: List<Pick> = emptyList(),
    val draftIndex: Int = -1,
    val draftSource: String = "",
    val title: String = "",
    val songs: List<Pick> = emptyList(),
    val target: Int = 0,
    val locked: Boolean = false,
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
    val snapshot = library.library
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
                    422 -> "Update Simply Sound Server to use DJ chat."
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

    fun attach(track: Track) {
        if (state.attachments.size < maxAttachments && track.id !in state.attachments.map { it.id }) {
            state = state.copy(attachments = state.attachments + track.card())
        }
    }

    fun detach(song: Pick) { state = state.copy(attachments = state.attachments - song) }

    // Only turn links from this server into references, without sending the URL or track ID.
    fun parseInput(text: String): String {
        val prefix = session.baseUrl.trimEnd('/') + "/library/tracks?"
        if (prefix !in text) return text.take(600)
        val parsed = Regex("""https?://[^\s]+""").replace(text) { match ->
            val link = match.value
            if (!link.startsWith(prefix)) return@replace link
            val id = Uri.parse(link).getQueryParameter("track")
            val track = snapshot.value?.byId?.get(id) ?: return@replace link
            attach(track)
            if (state.attachments.any { it.id == id }) "" else link
        }
        return parsed.trimEnd().take(600)
    }

    fun send(text: String) {
        if (state.busy.isNotEmpty() || !state.linked || created.isNotEmpty()) return
        val input = parseInput(text).trim()
        if (input.isBlank() && state.attachments.isEmpty()) return
        val source = when (input.lowercase()) {
            "library", "library only", "my library" -> "library"
            "liked", "liked songs", "my liked songs" -> "liked"
            "allow downloads", "downloads" -> "downloads"
            else -> state.source.ifEmpty { if (state.choices == sources.keys.toList()) "library" else "" }
        }
        state = state.copy(
            lines = state.lines + Line(input, true, state.attachments),
            source = source, choices = emptyList(), attachments = emptyList(),
        )
        if (source == "liked" && library.likedIds.value.isEmpty()) {
            askSource("You haven’t liked any songs yet. Where else should I look?")
        } else request("chat")
    }

    private fun askSource(question: String) {
        state = state.copy(lines = state.lines + Line(question), source = "", choices = sources.keys.toList())
    }

    fun rename(title: String) { if (created.isEmpty()) state = state.copy(title = title.take(70)) }
    fun remove(pick: Pick) {
        if (created.isNotEmpty()) return
        val songs = state.songs - pick
        val lines = state.lines.toMutableList()
        lines[state.draftIndex] = lines[state.draftIndex].copy(cards = songs)
        state = state.copy(songs = songs, lines = lines)
    }

    private fun request(action: String) = run(when (action) {
        "chat" -> "DJ is thinking…"
        "connect" -> "Waiting for ChatGPT…"
        else -> "Checking connection…"
    }, action) {
        val generate = action == "chat"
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
        val source = state.source.ifEmpty { "library" }
        val chat = state
        val candidates = if (!generate) emptyList() else withContext(Dispatchers.Default) {
            val pool = if (source == "liked") snapshot.tracks(likes) else snapshot.tracks
            val pinned = (chat.lines.takeLast(12).flatMap { it.cards } + chat.songs).mapNotNull { it.id }.toSet()
            val terms = chat.lines.asReversed().filter { it.mine }.flatMap { it.text.lowercase().split(' ') }
                .filter { it.length > 3 }.distinct().take(30)
            pool.shuffled().map { track ->
                val label = (track.displayArtist + " " + track.displayTitle).lowercase()
                val score = when (track.id) {
                    in pinned -> 100
                    else -> terms.count { it in label } + if (track.id in priority) 2 else 0
                }
                track to score
            }.sortedByDescending { it.second }.take(550).map { it.first }
        }
        active()
        val request = if (!generate) DjRequest(action) else DjRequest(
            action = action, source = source, sourceChosen = chat.source.isNotEmpty(),
            tracks = candidates.map { it.card().label() }, taste = taste.map { it.take(155) },
            personal = chat.personal, turns = chat.lines.context(),
            draft = chat.songs.map(Pick::label), title = chat.title,
        )
        var reply = api.dj(request)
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
            reply.error.isNotEmpty() -> state = state.copy(error = reply.error, retry = action)
            generate && reply.kind == "source" -> askSource("Where should I look for songs?")
            generate -> {
                val list = picks(reply, candidates, snapshot, source)
                when {
                    reply.kind == "mix" && list.isNotEmpty() -> state = state.copy(
                        draftIndex = state.lines.size, draftSource = source,
                        lines = state.lines + Line(reply.message, cards = list, mix = reply.title),
                        title = reply.title, songs = list, target = reply.target, choices = reply.options,
                    )
                    reply.kind == "answer" -> state = state.copy(
                        lines = state.lines + Line(reply.message, cards = list), choices = reply.options,
                    )
                    else -> state = state.copy(error = "No DJ reply. Try again.", retry = action)
                }
            }
        }
    }

    private fun save() = run("Checking songs…", "save") {
        val list = state.songs
        val local = list.mapNotNull { it.id }
        val wanted = list.filter { it.id == null && state.draftSource == "downloads" }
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
        val lines = state.lines.toMutableList()
        lines[state.draftIndex] = lines[state.draftIndex].copy(mix = state.title)
        lines += Line("Saved “" + state.title + "” · " + details.joinToString(" · "), playlist = created)
        state = state.copy(
            lines = lines, draftIndex = -1, songs = emptyList(), title = "", locked = false, choices = emptyList(),
        )
        created = ""
        added = false
    }
}
