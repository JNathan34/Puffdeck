package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.layout.*
import com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset
import com.henriquesebastiao.downtify.feature.share.*
import com.henriquesebastiao.downtify.core.model.CatalogLinks
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.ui.common.formatDate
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
import androidx.lifecycle.repeatOnLifecycle
import com.henriquesebastiao.downtify.core.designsystem.component.*
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.feature.settings.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.flow.collectLatest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import com.henriquesebastiao.downtify.ui.common.asHandle
import java.util.Date
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

@Composable
internal fun Conversation(
    person: Person, api: PuffdeckApi, tracks: List<Track>,
    play: (Track) -> Unit, profile: () -> Unit, back: () -> Unit,
    invitation: RoomInvitation? = null, inviteBusy: Boolean = false, inviteError: String = "", inRoom: Boolean = false,
    join: (String) -> Unit = {}, decline: (String) -> Unit = {},
    presence: com.henriquesebastiao.downtify.core.network.FriendPresence? = null,
    playlists: List<Playlist> = emptyList(), refreshLibrary: suspend () -> Unit = {},
    playingId: String? = null, owner: String = "",
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val peer = person.id
    val media = rememberChatFiles(api, peer)
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val list = rememberLazyListState()
    LaunchedEffect(invitation?.roomId) {
        if (invitation != null && list.firstVisibleItemIndex <= 1) list.requestScrollToItem(0)
    }
    val mutex = remember { Mutex() }
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    var history by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var more by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var paging by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var customizing by remember { mutableStateOf(false) }
    val wallpaper = remember(context, owner, peer) { ChatWallpaper(context, owner, peer) }
    var styleKey by remember(peer) { mutableStateOf("default") }
    val theme = ChatColour.parse(styleKey)
    val design = remember(styleKey, wallpaper) { wallpaper.read(styleKey) }
    var studio by rememberSaveable(peer) { mutableStateOf(false) }
    var studioError by remember { mutableStateOf("") }
    var savingStyle by remember { mutableStateOf(false) }
    val covered by rememberUpdatedState(LocalChatCovered.current)
    val tint = theme.tint()
    val playlistIndex = remember(playlists) { playlists.associateBy { it.name } }
    val server = LocalShareServer.current
    val missing = remember(history, server, playlistIndex) {
        history.orEmpty().firstOrNull { entry ->
            entry.kind == "text" && sharedCollection(entry.body, server)?.let { it.playlist && it.id !in playlistIndex } == true
        }?.id
    }
    LaunchedEffect(missing) {
        if (missing != null) try { refreshLibrary() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Keep the message and its link usable offline. */ }
    }
    var songs by remember { mutableStateOf(false) }
    var attachment by remember { mutableStateOf<Uri?>(null) }
    var unsend by remember { mutableStateOf<ChatMessage?>(null) }
    var viewing by remember { mutableStateOf<ChatMessage?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        if (it != null) attachment = it
    }
    suspend fun refresh(older: Boolean = false) = mutex.withLock {
        val previous = history.orEmpty()
        val before = if (older) previous.lastOrNull()?.id ?: 0L else 0L
        try {
            val result = api.command(SocialCommand("messages", peer = peer, before = before, manualRead = true))
            if (!older && !savingStyle) result.chatStyle?.let { styleKey = it }
            val tail = if (!older && result.more) previous.filter { it.id < result.messages.last().id } else emptyList()
            history = if (older) previous + result.messages else result.messages + tail
            if (tail.isEmpty()) more = result.more
            offline = false
            if (!older && list.firstVisibleItemIndex == 0 && history?.firstOrNull()?.id != previous.firstOrNull()?.id)
                list.requestScrollToItem(0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 403) {
                history = emptyList()
                more = false
                viewing = null
                error = "You need to be friends to chat."
            } else offline = true
        }
    }
    // Receipt is separate from visibility. A delivered message may still be below the viewport.
    val received = history?.firstOrNull { !it.mine && it.status == "sent" }?.id
    LaunchedEffect(peer, received) {
        if (received == null) return@LaunchedEffect
        while (true) {
            try {
                api.command(SocialCommand("delivered", receipts = listOf(received)))
                break
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (e is HttpException && e.code() in 400..499) break
                delay(5000)
            }
        }
    }
    LaunchedEffect(lifecycle, peer) {
        var acknowledged = 0L
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow {
                if (covered || customizing || studio || songs || menu || attachment != null || viewing != null || unsend != null) return@snapshotFlow null
                val visible = list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }.toSet()
                history?.firstOrNull { !it.mine && it.id in visible && it.status != "seen" }?.id
            }.collectLatest { key ->
                if (key == null || key <= acknowledged) return@collectLatest
                delay(250)
                while (true) {
                    try {
                        api.command(SocialCommand("read", peer = peer, before = key))
                        acknowledged = key
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (e is HttpException && e.code() in 400..499) break
                        delay(5000)
                    }
                }
            }
        }
    }
    LaunchedEffect(lifecycle, peer) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                refresh()
                delay(if (offline) 9000L else 3500L)
            }
        }
    }
    fun send(block: suspend () -> Unit) {
        if (sending) return
        sending = true
        error = ""
        scope.launch {
            try {
                block()
                refresh()
                list.requestScrollToItem(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = when ((e as? HttpException)?.code()) {
                    403 -> "You need to be friends to chat."
                    413 -> "File too large or storage full. Try a smaller file or remove old attachments."
                    415 -> "Choose a JPEG, PNG, WebP, GIF or MP4."
                    else -> if (e is OversizedMedia) "Choose a file up to 20 MB." else "Couldn’t confirm delivery. Check your connection."
                }
            } finally {
                sending = false
            }
        }
    }
    fun saveStyle(key: String, picture: String?) {
        if (savingStyle) return
        savingStyle = true
        error = ""
        studioError = ""
        scope.launch {
            try {
                mutex.withLock {
                    val result = api.command(SocialCommand("chat_style", peer = peer, text = key))
                    check(result.chatStyle == key)
                    wallpaper.save(key, picture)
                    styleKey = key
                    studio = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val failure = "Couldn’t save this look. Check your connection and server version."
                if (studio) studioError = failure else error = failure
            } finally { savingStyle = false }
        }
    }
    if (studio) ChatStudio(person.name, api, design, theme, savingStyle, studioError,
        close = { studio = false }, apply = ::saveStyle)
    BackHandler(menu) { menu = false }
    ChatTheme(design) {
        SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircleButton(DowntifyIcons.Back, "Back", back)
                Row(Modifier.weight(1f).clickable(onClickLabel = "View profile", onClick = profile).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(person.name, person.avatar, 42.dp)
                    Identity(person.name, person.handle.asHandle(), presence)
                }
                ChatColourMenu(theme.takeIf { design == null }, customizing, !savingStyle, { customizing = it }, studio = {
                    focus.clearFocus()
                    studioError = ""
                    studio = true
                }) { saveStyle(it.key, null) }
            }
        }) { insets ->
            Column(Modifier.fillMaxSize().padding(insets)
                .background(if (theme == ChatColour.Default) Color.Transparent else tint.copy(alpha = .065f))
                // The dock already includes the system navigation area. Reserve its
                // full measured height, then apply only the keyboard extending above it.
                .padding(bottom = LocalBottomBarsInset.current)
                .consumeWindowInsets(WindowInsets(bottom = LocalBottomBarsInset.current))
                .navigationBarsPadding().imePadding().padding(horizontal = 12.dp)) {
                if (offline) Text("Couldn’t refresh. Retrying…", style = MaterialTheme.typography.bodySmall)
                if (history == null && !offline) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (history?.isEmpty() == true && error.isEmpty() && invitation == null) {
                    Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Column(Modifier.clickable(onClickLabel = "View profile", onClick = profile),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(person.name, person.avatar, 76.dp)
                            Text(person.name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
                        }
                        Text("Say hello or share a song.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Bottom)) {
                    if (invitation != null) item(key = "room-" + invitation.roomId) {
                        InviteCard(invitation, inviteBusy, join, decline, inRoom = inRoom)
                    }
                    val messages = history.orEmpty()
                    itemsIndexed(messages, key = { _, entry -> entry.id }) { index, entry ->
                        // Newest first in the reverse list. Keep the date with the day's oldest message.
                        val older = messages.getOrNull(index + 1)
                        val divider = remember(entry.time, older?.time) {
                            formatDate(entry.time).takeIf { older == null || it != formatDate(older.time) }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (divider != null) {
                                Text(divider, Modifier.padding(vertical = 8.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else if (older?.mine != entry.mine) Spacer(Modifier.height(5.dp))
                            Bubble(entry, api, byId[entry.body], play, { viewing = entry }, { unsend = entry },
                                first = divider != null || older?.mine != entry.mine, theme = theme,
                                playlists = playlistIndex, tracks = byId, playing = entry.body == playingId, media = media)
                        }
                    }
                    if (more) item {
                        TextButton(onClick = {
                            paging = true
                            scope.launch { try { refresh(true) } finally { paging = false } }
                        }, enabled = !paging, modifier = Modifier.fillMaxWidth()) { Text("Earlier messages") }
                    }
                }
                if (inviteError.isNotBlank()) Text(inviteError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (sending) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (menu) {
                    fun choose(mime: String) { menu = false; picker.launch(mime) }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp).background(MaterialTheme.colorScheme.surfaceContainer,
                        RoundedCornerShape(24.dp)).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AttachmentOption(R.drawable.ic_chat_photo, "Photo or GIF", Color(0xffbb9cff)) { choose("image/*") }
                        AttachmentOption(R.drawable.ic_chat_video, "Video", Color(0xffff9b80)) { choose("video/*") }
                        AttachmentOption(DowntifyIcons.Song, "Song", MaterialTheme.colorScheme.primary) { menu = false; songs = true }
                    }
                }
                val colors = MaterialTheme.colorScheme
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.weight(1f).background(colors.surfaceContainerHigh, RoundedCornerShape(25.dp)),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { focus.clearFocus(); menu = !menu }, enabled = !sending) {
                            Icon(painterResource(if (menu) DowntifyIcons.Close else DowntifyIcons.Add),
                                if (menu) "Close attachments" else "Attach", tint = colors.primary)
                        }
                        BasicTextField(draft, { if (it.length <= 2000 && !sending) draft = it },
                            Modifier.weight(1f).onFocusChanged { if (it.isFocused) menu = false }
                                .padding(end = 14.dp, top = 10.dp, bottom = 10.dp),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                            cursorBrush = SolidColor(colors.primary), readOnly = sending, maxLines = 4,
                            decorationBox = { inner ->
                                Box {
                                    if (draft.isEmpty()) Text("Message", color = colors.onSurfaceVariant)
                                    inner()
                                }
                            })
                    }
                    FilledIconButton(onClick = {
                        menu = false
                        val text = draft.trim()
                        send {
                            api.command(SocialCommand("message", peer = peer, text = text))
                            draft = ""
                        }
                    }, enabled = !sending && draft.isNotBlank()) { Icon(painterResource(R.drawable.ic_send_chat), "Send") }
                }
            }
        }
    }
    if (songs) PuffSheet({ songs = false }) {
        var query by remember { mutableStateOf("") }
        val matches = remember(tracks, query) {
            tracks.asSequence().filter { it.displayTitle.contains(query, true) || it.displayArtist.contains(query, true) }.take(50).toList()
        }
        Column(Modifier.padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Send a song", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
                placeholder = { Text("Song or artist") })
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (matches.isEmpty()) item { Text("No matching library songs") }
                items(matches) { track ->
                    MusicRow(track.displayTitle, track.displayArtist, track.id) {
                        songs = false
                        send { api.command(SocialCommand("send", peer = peer, track = track.id)) }
                    }
                }
            }
        }
    }
    attachment?.let { uri ->
        PuffSheet({ attachment = null }) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Send to " + person.name + "?", style = MaterialTheme.typography.titleLarge)
                if (context.contentResolver.getType(uri)?.startsWith("video/") == true)
                    Icon(painterResource(R.drawable.ic_chat_video), "Selected video", Modifier.size(68.dp))
                else AsyncImage(uri, "Selected image", Modifier.fillMaxWidth().height(210.dp))
                Text("Up to 20 MB. Original files may include location data.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = {
                    attachment = null
                    send { sendFile(context, api, peer, uri) }
                }, modifier = Modifier.fillMaxWidth()) { Text("Send") }
                TextButton(onClick = { attachment = null }) { Text("Cancel") }
            }
        }
    }
    unsend?.let { entry ->
        AlertDialog(onDismissRequest = { unsend = null }, title = { Text("Remove for both of you?") },
            text = { Text("This removes the message from this conversation.") },
            confirmButton = {
                TextButton(onClick = {
                    unsend = null
                    send {
                        api.command(SocialCommand("unsend", peer = peer, before = entry.id))
                        history = history?.filterNot { it.id == entry.id }
                    }
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }, dismissButton = { TextButton(onClick = { unsend = null }) { Text("Cancel") } })
    }
    viewing?.let { MediaViewer(it, api, media) { viewing = null } }
}

@Composable
private fun RowScope.AttachmentOption(icon: Int, label: String, tint: Color, click: () -> Unit) {
    Column(Modifier.weight(1f).clip(MaterialTheme.shapes.large).clickable(onClick = click).padding(vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(38.dp).background(tint.copy(alpha = .2f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(21.dp),
                tint = if (MaterialTheme.colorScheme.surface.luminance() > .5f) MaterialTheme.colorScheme.onSurface else tint)
        }
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun Bubble(
    entry: ChatMessage, api: PuffdeckApi, track: Track?, play: (Track) -> Unit,
    view: () -> Unit, remove: () -> Unit, first: Boolean = true,
    theme: ChatColour = ChatColour.Default, playlists: Map<String, Playlist> = emptyMap(),
    tracks: Map<String, Track> = emptyMap(), playing: Boolean = false, media: ChatFiles? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val mine = entry.mine
    val server = LocalShareServer.current
    val openCollection = LocalOpenCollection.current
    val context = LocalContext.current
    val look = remember(entry) {
        if (entry.kind == "text") com.henriquesebastiao.downtify.core.data.settings.Look.parseCode(entry.body) else null
    }
    val shared = remember(entry, server) {
        if (entry.kind == "text") sharedCollection(entry.body, server) else null
    }
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    val web = remember(entry, server) {
        entry.body.substringAfterLast('\n').takeIf {
            entry.kind == "text" && (CatalogLinks.isLink(it) || server.isNotEmpty() && it.startsWith(server + "/podcasts/show?"))
        }
    }
    val clock = remember(androidx.compose.ui.platform.LocalConfiguration.current, context) {
        android.text.format.DateFormat.getTimeFormat(context)
    }
    val stamp = remember(entry.time, clock) { clock.format(Date(entry.time)) }
    val plain = entry.kind == "text" && look == null && shared == null
    val design = LocalChatDesign.current
    val corner = 13.dp * ((design?.look?.rounding ?: 100) / 100f)
    val fill = when {
        design != null && mine -> design.look.secondary?.opaque() ?: scheme.primaryContainer
        design != null -> design.look.cards?.opaque() ?: scheme.surfaceContainerHigh
        !mine -> scheme.surfaceContainerHigh
        theme == ChatColour.Default -> scheme.primaryContainer
        else -> theme.bubble
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(shape = RoundedCornerShape(if (!mine && first) minOf(3.dp, corner) else corner,
            if (mine && first) minOf(3.dp, corner) else corner, corner, corner),
            color = fill.copy(alpha = (design?.opacity ?: 100) / 100f),
            contentColor = if (design != null) fill.ink() else if (mine && fill.luminance() < .18f) Color.White else contentColorFor(fill),
            modifier = Modifier.padding(start = if (mine) 36.dp else 0.dp, end = if (mine) 0.dp else 36.dp)
                .widthIn(max = 340.dp).combinedClickable(
                onLongClick = if (mine) remove else null,
                onLongClickLabel = if (mine) "Remove message" else null,
                onClick = {
                    when (entry.kind) {
                        "video", "photo", "gif" -> view()
                        "song" -> track?.let(play)
                        "text" -> if (look != null) copyLink(context, entry.body) else if (shared != null) openCollection(shared) else if (web != null) {
                            runCatching { links.openUri(web) }
                        }
                        else -> Unit
                    }
                },
            )) {
            if (plain) {
                MessageText(entry.body, stamp, entry.status.takeIf { mine })
            } else if (entry.kind == "photo" || entry.kind == "gif" || entry.kind == "video") {
                Box(Modifier.padding(3.dp)) {
                    ChatImage(entry, api, Modifier.width(236.dp), preview = true, media = media)
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        MessageStamp(stamp, entry.status.takeIf { mine }, Modifier.align(Alignment.BottomEnd)
                            .padding(5.dp).background(Color.Black.copy(alpha = .62f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
            } else Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when (entry.kind) {
                    "text" -> if (look != null) {
                        Row(Modifier.width(262.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LookArtwork(look, Modifier.size(44.dp))
                            Identity("Simply Sound look", "Copy code")
                            Icon(painterResource(DowntifyIcons.Copy), null)
                        }
                    } else if (shared != null) {
                        SharedCollectionCard(shared, entry.body, playlists[shared.id], tracks)
                    }
                    "song" -> SharedSongCard(track, playing)
                }
                MessageStamp(stamp, entry.status.takeIf { mine }, Modifier.align(Alignment.End))
            }
        }
    }
}

@Composable
private fun MessageText(body: String, stamp: String, status: String?) {
    // Basic text reports line bounds during measurement. Keep the result across remeasures
    // so a receipt update doesn't need a second layout or a second text shaping pass.
    val lines = remember { object { var result: TextLayoutResult? = null } }
    Layout(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), content = {
        Text(body, style = MaterialTheme.typography.bodyLarge, fontSize = 15.sp, lineHeight = 20.sp,
            onTextLayout = { lines.result = it })
        MessageStamp(stamp, status)
    }) { children, constraints ->
        val text = children[0].measure(constraints)
        val meta = children[1].measure(constraints)
        val last = lines.result
        val end = when {
            last == null -> text.width
            layoutDirection == LayoutDirection.Rtl -> kotlin.math.ceil(text.width - last.getLineLeft(last.lineCount - 1)).toInt()
            else -> kotlin.math.ceil(last.getLineRight(last.lineCount - 1)).toInt()
        }
        val needed = end + 7.dp.roundToPx() + meta.width
        val lastHeight = last?.let { it.getLineBottom(it.lineCount - 1) - it.getLineTop(it.lineCount - 1) }
        val fits = needed <= constraints.maxWidth && meta.height <= (lastHeight ?: text.height.toFloat())
        val width = maxOf(text.width, if (fits) needed else meta.width)
        val height = text.height + if (fits) 0 else meta.height
        layout(width, height) {
            text.placeRelative(0, 0)
            meta.placeRelative(width - meta.width, height - meta.height)
        }
    }
}

@Composable
private fun MessageStamp(time: String, status: String?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(time, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp, lineHeight = 14.sp,
            color = LocalContentColor.current.copy(alpha = .74f))
        if (status != null) Receipt(status)
    }
}

@Composable
private fun Receipt(status: String) {
    val seen = status == "seen"
    val label = if (seen) "Seen" else if (status == "delivered") "Delivered" else "Sent"
    val ink = when {
        !seen -> LocalContentColor.current.copy(alpha = .7f)
        LocalContentColor.current.luminance() < .4f -> Color(0xFF008D45)
        else -> Color(0xFF45F28E)
    }
    androidx.compose.foundation.Canvas(Modifier.size(17.dp, 12.dp).semantics { contentDescription = label }) {
        val scale = size.width / 20
        fun line(x: Float, y: Float, endX: Float, endY: Float) {
            drawLine(ink, androidx.compose.ui.geometry.Offset(x * scale, y * scale),
                androidx.compose.ui.geometry.Offset(endX * scale, endY * scale), 1.8f * scale, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        val x = if (label == "Sent") 5f else 1f
        line(x, 7f, x + 4f, 11f)
        line(x + 4f, 11f, x + 12f, 2f)
        if (x == 1f) {
            line(9f, 9f, 11f, 11f)
            line(11f, 11f, 19f, 2f)
        }
    }
}
