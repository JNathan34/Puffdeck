package com.henriquesebastiao.downtify.feature.social

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.*
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import com.henriquesebastiao.downtify.ui.common.asHandle
import com.henriquesebastiao.downtify.ui.common.bareUsername
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendsScreen(model: SocialViewModel, back: () -> Unit, open: (Int) -> Unit, openRoom: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var peer by rememberSaveable { mutableIntStateOf(0) }
    var inbox by rememberSaveable { mutableStateOf(false) }
    val library by model.library.collectAsStateWithLifecycle()
    val state = model.friends
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val person = state?.people?.find { it.id == peer && it.state == "friend" }
    LaunchedEffect(model.requestedChat) {
        if (model.requestedChat > 0) {
            adding = false
            peer = model.requestedChat
            model.requestedChat = 0
        }
    }
    fun close() {
        model.clearMessage()
        if (peer != 0) peer = 0 else if (adding) adding = false else back()
    }
    BackHandler(adding || peer != 0) { close() }
    LaunchedEffect(lifecycle, person?.id, adding) {
        if (person != null || adding) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { model.busy }.first { !it }
            model.social()
            while (true) {
                delay(12000)
                try {
                    model.refreshThreads()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the last good list while offline.
                }
            }
        }
    }
    if (person != null) {
        key(person.id) {
            val api = remember { model.friendApi() }
            val playlists by model.playlists.collectAsStateWithLifecycle()
            LifecycleResumeEffect(person.id) {
                model.reading(person.id)
                onPauseOrDispose { model.reading(0) }
            }
            val invitation = model.invitations.firstOrNull { it.sender.id == person.id }
            var attempted by remember { mutableStateOf(false) }
            val playingId by remember(model) {
                model.playback.map { if (it.isPlaying) it.track?.id else null }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null)
            Conversation(person, api, library?.tracks.orEmpty(), model::playChatSong, { open(person.id) }, ::close,
                playingId = playingId, owner = remember(api) { model.chatOwner },
                playlists = playlists, refreshLibrary = model::refreshSharedCollections,
                presence = model.presence[person.id],
                invitation = invitation, inviteBusy = model.busy, inRoom = model.room != null,
                inviteError = if (attempted && model.room == null) model.roomMessage else "",
                join = { attempted = true; model.joinFromChat(it, person.id, openRoom) },
                decline = { attempted = true; model.decline(it) })
        }
        return
    }
    if (adding) {
        AddFriendScreen(state?.people.orEmpty(), model.busy, model.message, ::close,
            search = { model.friendApi().command(SocialCommand("search", query = it)).people },
            respond = { action, id -> model.social(action, peer = id) })
        return
    }
    SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
        FriendsBar({ model.clearMessage(); adding = true }, ::close)
    }) { insets ->
        FriendsList(model.busy, onRefresh = { model.social() }, modifier = Modifier.padding(insets),
            initialLoad = state == null) {
            if (model.message.isNotBlank()) item {
                Text(model.message)
                TextButton(onClick = { model.social() }) { Text("Retry") }
            }
            item { FriendsHeader(model.mine, open) }
            if (state != null) {
                friendList(state.people, model.busy, { peer = it }, { action, id -> model.social(action, peer = id) },
                    model.invitations.map { it.sender.id }.toSet(), model.presence)
                if (state.inbox.isNotEmpty()) item {
                    TextButton(onClick = { inbox = !inbox }) {
                        Text(if (inbox) "Hide shared songs" else "Shared songs (" + state.inbox.size + ")")
                    }
                }
                if (inbox) items(state.inbox) { share ->
                    val track = library?.byId?.get(share.track)
                    MusicRow(track?.displayTitle ?: "Unavailable", "From " + share.name, track?.id) {
                        if (track != null) model.play(track)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendsList(
    busy: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    initialLoad: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    // Invites and other actions also set busy. Only show the spinner for a manual refresh.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pulled, busy) {
        if (!busy) pulled = false
    }
    fun refresh(): Boolean {
        if (busy || pulled) return false
        pulled = true
        onRefresh()
        return true
    }
    PullToRefreshBox(
        isRefreshing = pulled && busy,
        onRefresh = { refresh() },
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().semantics {
                customActions = listOf(CustomAccessibilityAction("Refresh friends") { refresh() })
            },
            contentPadding = PaddingValues(16.dp).plusBottomBars(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (initialLoad && busy && !pulled) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendsBar(add: () -> Unit, back: () -> Unit) {
    PageHeader("Friends", onBack = back, backLabel = "Back") {
        IconButton(onClick = add, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_person_add), "Add friend", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddFriendScreen(
    people: List<Person>, busy: Boolean, error: String, back: () -> Unit,
    search: suspend (String) -> List<Person>, respond: (String, Int) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.bareUsername()
    var results by remember(term) { mutableStateOf<List<Person>?>(null) }
    var failed by remember(term) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(term, retry) {
        if (term.isEmpty()) return@LaunchedEffect
        failed = false
        delay(260)
        try {
            results = search(term)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
        PageHeader("Add friend", onBack = back, backLabel = "Back")
    }) { insets ->
        Column(Modifier.padding(insets).padding(horizontal = 16.dp).imePadding()) {
            OutlinedTextField(query, { query = it.bareUsername().take(32) }, Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true, shape = CircleShape, label = { Text("Username") },
                leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(painterResource(DowntifyIcons.Close), "Clear search")
                    }
                })
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 16.dp).plusBottomBars(),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (error.isNotBlank()) item { Text(error, color = MaterialTheme.colorScheme.error) }
                when {
                    term.isEmpty() -> item { Text("Search for someone on this server.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    failed -> item {
                        Text("Search unavailable. Check your connection and server version.")
                        TextButton(onClick = { retry++ }) { Text("Retry") }
                    }
                    results == null -> item(key = "friend-search-loading") {
                        Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp).semantics { contentDescription = "Searching for friends" },
                                strokeWidth = 3.dp,
                            )
                        }
                    }
                    results.isNullOrEmpty() -> item { Text("No matching usernames. Try a shorter name.") }
                    else -> items(results.orEmpty(), key = { it.id }) { match ->
                        val status = people.find { it.id == match.id }?.state ?: match.state
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Avatar(match.name, match.avatar, 48.dp)
                            Identity(match.name, match.handle.asHandle())
                            when (status) {
                                "friend", "pending" -> Text(if (status == "friend") "Friends" else "Sent",
                                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                else -> {
                                    val incoming = status == "request"
                                    FilledTonalButton(enabled = !busy, onClick = {
                                        respond(if (incoming) "accept" else "invite", match.id)
                                    }) { Text(if (incoming) "Accept" else "Add") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
