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
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.DjReply
import com.henriquesebastiao.downtify.core.network.DjRequest
import com.henriquesebastiao.downtify.core.network.DjTurn
import com.henriquesebastiao.downtify.core.network.DjArchiveRequest
import com.henriquesebastiao.downtify.core.network.DjConversation
import com.henriquesebastiao.downtify.core.network.DjEntry
import com.henriquesebastiao.downtify.core.network.DjOptions
import java.util.UUID
import kotlinx.coroutines.sync.withLock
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
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

internal val sources = linkedMapOf("Library only" to "library", "Liked songs" to "liked", "Allow downloads" to "downloads")
internal const val maxAttachments = 6
internal typealias Line = com.henriquesebastiao.downtify.core.network.DjLine
internal typealias Pick = com.henriquesebastiao.downtify.core.network.DjPick
internal fun Track.card() = Pick(displayTitle, displayArtist, id)
private fun Pick.label() = (artist + " — " + title).take(160)

internal fun List<Line>.context(): List<DjTurn> {
    val recent = if (size > 12) take(1) + takeLast(11) else this
    return recent.map {
        DjTurn(if (it.mine) "listener" else "dj", it.text.take(900), it.cards.take(6).map(Pick::label))
    }
}

internal val DjState.displayName get() = djName?.takeIf { it.isNotBlank() } ?: "AI DJ"

internal fun cleanDjName(raw: String): String? {
    val value = raw.trim().replace(Regex("\\s+"), " ")
    return value.takeIf { it.length in 1..32 && it.none { c ->
        c.isISOControl() || c.category == CharCategory.FORMAT || c.category == CharCategory.PRIVATE_USE ||
            c.category == CharCategory.UNASSIGNED || c.isWhitespace() && c != ' '
    } }
}

internal val DjState.canSwitch get() = busy.isEmpty() && pending == 0 && !editing && !saveFailed && !locked
internal fun DjState.conversation() = DjConversation(lines, choices, source, draftIndex, draftSource, title, target)

internal data class DjState(
    val chatId: String = UUID.randomUUID().toString(),
    val checking: Boolean = false,
    val likes: Boolean = true,
    val suggestions: Boolean = true,
    val djName: String? = null,
    val naming: Boolean = false,
    val chats: List<DjEntry> = emptyList(),
    val more: Boolean = false,
    val pending: Int = 0,
    val editing: Boolean = false,
    val saveFailed: Boolean = false,
    val settingsFailed: Boolean = false,
    val archiveError: String = "",
    val conflict: Boolean = false,
    val temporary: Boolean = false,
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

    private val syncLock = kotlinx.coroutines.sync.Mutex()
    private var pendingEdit: Job? = null
    private var revision = 0L
    private var archiveEnabled = session.accountId > 0
    private var handoff = false

    init {
        viewModelScope.launch {
            server.session.first { it?.token != session.token || it.accountId != session.accountId || it.baseUrl != session.baseUrl }
            operation?.cancel()
            pendingEdit?.cancel()
            state = DjState()
        }
        start()
    }

    private fun current() = server.session.value?.let {
        it.token == session.token && it.accountId == session.accountId && it.baseUrl == session.baseUrl
    } == true

    private fun active() = check(current())

    private fun start() {
        if (!archiveEnabled) {
            state = state.copy(temporary = true, checking = true)
            request("status")
            return
        }
        state = state.copy(checking = true, error = "", retry = "")
        viewModelScope.launch {
            try {
                val page = api.archive(session, DjArchiveRequest("start", session.accountId))
                if (!current()) return@launch
                val options = checkNotNull(page.options)
                state = state.copy(checking = false, linked = page.connected, email = page.email,
                    personal = options.personal, likes = options.likes, suggestions = options.suggestions, djName = options.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current()) return@launch
                if ((e as? HttpException)?.code() in listOf(404, 405)) {
                    archiveEnabled = false
                    start()
                } else state = state.copy(error = "Couldn’t load your DJ settings.", retry = "start")
            }
        }
    }

    fun takeHandoff(): Boolean {
        if (!handoff || state.code.isEmpty() || !current()) return false
        handoff = false
        return true
    }

    private fun switchTo(chat: DjConversation? = null, entry: DjEntry? = null) {
        created = ""
        added = false
        revision = entry?.revision ?: 0
        state = state.copy(
            chatId = entry?.id ?: UUID.randomUUID().toString(),
            lines = chat?.lines.orEmpty(), choices = chat?.choices.orEmpty(), source = chat?.source.orEmpty(),
            draftIndex = chat?.draftIndex ?: -1, draftSource = chat?.draftSource.orEmpty(),
            title = chat?.title.orEmpty(), songs = chat?.let { it.lines.getOrNull(it.draftIndex)?.cards }.orEmpty(),
            target = chat?.target ?: 0, locked = false, attachments = emptyList(), error = "", retry = "",
            archiveError = "", conflict = false,
        )
    }

    private fun sync(event: String) {
        if (!current() || !archiveEnabled) return
        val id = state.chatId
        state = state.copy(pending = state.pending + 1)
        viewModelScope.launch {
            try {
                syncLock.withLock {
                    if (!current() || state.chatId != id) return@withLock
                    val s = state
                    val cmd = DjArchiveRequest(event.substringBefore(':'), session.accountId)
                    val request = when (cmd.action) {
                        "save" -> {
                            if (s.conflict || s.lines.isEmpty()) return@withLock
                            cmd.copy(id = id, revision = revision, chat = s.conversation())
                        }
                        "options" -> cmd.copy(options = DjOptions(s.personal, s.likes, s.suggestions, s.djName.takeIf { s.naming }))
                        "list" -> cmd.copy(offset = if (event == "list:more") s.chats.size else 0)
                        else -> {
                            val row = s.chats.first { it.id == event.substringAfter(':') }
                            cmd.copy(id = row.id, revision = row.revision)
                        }
                    }
                    val page = api.archive(session, request)
                    if (!current() || state.chatId != id) return@withLock
                    when (cmd.action) {
                        "save" -> {
                            revision = checkNotNull(page.entry).revision
                            state = state.copy(saveFailed = false)
                        }
                        "options" -> state = state.copy(settingsFailed = false, naming = false)
                        "list" -> {
                            val previous = if (request.offset == 0) emptyList() else state.chats
                            state = state.copy(chats = (previous + page.chats).distinctBy { it.id },
                                more = page.more, archiveError = "")
                        }
                        "read" -> switchTo(checkNotNull(page.chat), checkNotNull(page.entry))
                        "delete" -> {
                            if (request.id == id) switchTo()
                            state = state.copy(chats = state.chats.filterNot { it.id == request.id }, archiveError = "")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current() || state.chatId != id) return@launch
                state = when (event) {
                    "save" -> state.copy(saveFailed = true, conflict = (e as? HttpException)?.code() == 409)
                    "options" -> state.copy(settingsFailed = true)
                    else -> state.copy(archiveError = "Couldn’t update previous chats. Refresh and try again.")
                }
            } finally {
                if (current()) state = state.copy(pending = state.pending - 1)
            }
        }
    }

    private fun persist(edit: Boolean = false) {
        if (!archiveEnabled || !current() || state.lines.isEmpty()) return
        pendingEdit?.cancel()
        pendingEdit = null
        if (!edit) {
            state = state.copy(editing = false)
            sync("save")
        } else {
            state = state.copy(editing = true)
            pendingEdit = viewModelScope.launch {
                delay(350)
                if (current()) {
                    state = state.copy(editing = false)
                    sync("save")
                }
            }
        }
    }

    private fun run(label: String, retry: String, block: suspend () -> Unit) {
        if (state.busy.isNotEmpty() || !current()) return
        state = state.copy(busy = label, error = "", retry = "")
        operation = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current()) return@launch
                val http = e as? HttpException
                val reason = when (http?.code()) {
                    422 -> "Update Simply Sound Server to use DJ chat."
                    404, 405, 503 -> "AI DJ needs a Simply Sound server with Codex enabled."
                    409 -> when (retry) {
                        "save" -> "That playlist name is taken. Try another."
                        "disconnect", "cancel" -> "The connection changed. Please try again."
                        else -> "The DJ server couldn’t accept this request. Try again in a moment."
                    }
                    429 -> if (http.response()?.headers()?.get("Retry-After") != null) {
                        "The DJ server is at capacity. Try again in a few seconds."
                    } else "Give the DJ a moment and try again."
                    403 -> "Check your connection and account permissions."
                    else -> when {
                        e is DjTimeout -> "The DJ request timed out. Please try again."
                        created.isNotEmpty() -> "Playlist created. Retry to finish adding songs."
                        else -> "Couldn’t reach the DJ. Try again."
                    }
                }
                state = state.copy(error = reason, retry = retry)
            } finally {
                handoff = false
                if (current()) {
                    state = state.copy(busy = "", code = "", checking = retry == "status" && state.error.isNotEmpty() && !state.linked)
                    if (retry == "chat" || retry == "save") persist()
                }
            }
        }
    }

    fun action(event: String) {
        if (!current()) return
        if (event.startsWith("name:")) {
            val name = cleanDjName(event.substringAfter(':')) ?: return
            if (state.djName != null && state.canSwitch && !state.checking && name != state.djName) {
                state = state.copy(djName = name, naming = true)
                sync("options")
            }
            return
        }
        when (event) {
            "start" -> start()
            "connect" -> if (!state.checking && state.busy.isEmpty()) {
                handoff = true
                request("connect")
            }
            "cancel", "disconnect" -> {
                val old = operation
                viewModelScope.launch {
                    old?.cancel()
                    old?.join()
                    request(event)
                }
            }
            "save" -> save()
            "reset" -> if (state.canSwitch) switchTo()
            "personal", "likes", "suggestions" -> {
                state = when (event) {
                    "personal" -> state.copy(personal = !state.personal)
                    "likes" -> state.copy(likes = !state.likes)
                    else -> state.copy(suggestions = !state.suggestions)
                }
                sync("options")
            }
            "options", "list", "list:more" -> sync(event)
            "resave" -> {
                if (state.conflict) {
                    revision = 0
                    state = state.copy(chatId = UUID.randomUUID().toString(), conflict = false)
                }
                persist()
            }
            else -> if (event.startsWith("read:") || event.startsWith("delete:")) {
                if (state.canSwitch) sync(event)
            } else request(event)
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
        if (state.busy.isNotEmpty() || !state.linked || state.settingsFailed || state.naming || created.isNotEmpty()) return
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
            persist()
            return
        }
        persist()
        request("chat")
    }

    private fun askSource(question: String) {
        state = state.copy(lines = state.lines + Line(question), source = "", choices = sources.keys.toList())
    }

    fun rename(title: String) {
        if (created.isNotEmpty()) return
        state = state.copy(title = title.take(70))
        persist(edit = true)
    }
    fun remove(pick: Pick) {
        if (created.isNotEmpty()) return
        val songs = state.songs - pick
        val lines = state.lines.toMutableList()
        lines[state.draftIndex] = lines[state.draftIndex].copy(cards = songs)
        state = state.copy(songs = songs, lines = lines)
        persist()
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
            val owner = session.accountOwner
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
            if (state.likes) for (id in likes.take(25)) snapshot.byId[id]?.let {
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
        val reply = submit(request)
        active()
        state = state.copy(linked = reply.connected, email = reply.email.ifBlank { state.email })
        when {
            action == "disconnect" -> {
                switchTo()
                state = state.copy(email = "", chats = emptyList())
            }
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

    private suspend fun submit(request: DjRequest): DjReply {
        val connect = request.action == "connect"
        val first = try {
            api.dj(session, request)
        } catch (e: HttpException) {
            if (e.code() != 409 || (!connect && request.action != "chat")) throw e
            // Older servers reject a repeated Connect even if the login already succeeded.
            active()
            val existing = api.dj(session, DjRequest("status"))
            active()
            if (connect && existing.connected) return DjReply(connected = true, email = existing.email)
            if (connect && existing.busy) return poll(existing, login = true)
            if (!connect && existing.busy) {
                state = state.copy(busy = "Finishing the previous request…")
                val previous = poll(existing, login = false)
                if (!previous.connected) return previous
                state = state.copy(busy = "DJ is thinking…")
            }
            // The rejected turn was never accepted. Submit it once, keeping the same
            // candidate order. Never treat a previous chat's result as this turn's reply.
            active()
            api.dj(session, request)
        }
        return poll(first, login = connect || request.action == "status")
    }

    private class DjTimeout : Exception()

    private suspend fun poll(initial: DjReply, login: Boolean): DjReply {
        if (!initial.busy) return initial
        return withTimeoutOrNull(if (login) 900_000L else 200_000L) {
            var reply = initial
            while (reply.busy) {
                active()
                if (login) state = state.copy(code = reply.code)
                delay(if (reply.code.isEmpty()) 1100 else 2200)
                active()
                reply = api.dj(session, DjRequest("status"))
            }
            reply
        } ?: throw DjTimeout()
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
