package com.henriquesebastiao.downtify.feature.dj

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.*
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.feature.social.SocialViewModel
import com.henriquesebastiao.downtify.ui.common.abovePlayerAndKeyboard
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun DjScreen(model: DjViewModel, back: () -> Unit, open: (String) -> Unit, social: SocialViewModel,
    voiceAllowed: Boolean, playerBar: @Composable () -> Unit,
) {
    val library by model.snapshot.collectAsStateWithLifecycle()
    val currentTrack = remember(social) { social.playback.map { it.track }.distinctUntilChanged() }
    val playing by currentTrack.collectAsStateWithLifecycle(initialValue = social.playback.value.track)
    DjContent(
        model.state, back, open, model::action, model::send, model::remove, model::rename,
        library?.tracks.orEmpty(), playing, model::attach, model::detach, model::parseInput,
        takeHandoff = model::takeHandoff, voiceAllowed = voiceAllowed, playerBar = playerBar,
        play = { song -> library?.byId?.get(song.id)?.let(social::play) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DjContent(
    state: DjState,
    back: () -> Unit,
    open: (String) -> Unit,
    action: (String) -> Unit,
    send: (String) -> Unit,
    remove: (Pick) -> Unit,
    rename: (String) -> Unit,
    tracks: List<Track> = emptyList(),
    playing: Track? = null,
    attach: (Track) -> Unit = {},
    detach: (Pick) -> Unit = {},
    parse: (String) -> String = { it },
    play: (Pick) -> Unit = {},
    takeHandoff: () -> Boolean = { false },
    playerBar: @Composable () -> Unit = {},
    voiceAllowed: Boolean = true,
    createVoice: ((String) -> Unit) -> DjVoice = { DjVoice(it) },
) {
    val colors = MaterialTheme.colorScheme
    val login = rememberHandoff(state.code, takeHandoff)
    val type = MaterialTheme.typography
    val scroll = rememberLazyListState()
    val busy = state.busy.isNotEmpty()
    val showChat = state.linked || state.checking
    val reading = !showChat && state.lines.isNotEmpty() && !busy && state.code.isEmpty()
    var input by key(state.chatId) { rememberSaveable(state.linked) { mutableStateOf("") } }
    var startOver by remember { mutableStateOf(false) }
    var previous by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val insert by rememberUpdatedState<(String) -> Unit> { words -> input = parse(appendSpeech(input, words)) }
    val voice = remember(state.chatId) { createVoice { insert(it) } }
    val voiceEnabled = voiceAllowed && state.linked && !state.locked && !previous && !picker && !review && !startOver && !busy
    val startVoice = rememberVoiceStart(voice, voiceEnabled)
    BackHandler(voice.active) { voice.cancel() }
    val canSend = state.linked && !busy && !voice.active && !state.naming && !state.settingsFailed && !state.locked && (input.isNotBlank() || state.attachments.isNotEmpty())
    fun submit() {
        if (canSend) {
            send(input)
            input = ""
            focus.clearFocus()
        }
    }
    LaunchedEffect(state.chatId, state.lines.size, state.error, busy, state.draftIndex) {
        val index = when {
            (!state.linked && !reading) || state.lines.isEmpty() -> 0
            state.error.isNotEmpty() || busy -> state.lines.size
            else -> state.lines.lastIndex
        }
        scroll.animateScrollToItem(index)
    }
    // Follow a shrinking viewport only when the reader was at the end.
    LaunchedEffect(scroll) {
        var height = 0
        var atEnd = true
        snapshotFlow { scroll.layoutInfo.viewportSize.height to scroll.canScrollForward }.collect { (now, more) ->
            if (atEnd && height > now && now > 0 && !scroll.isScrollInProgress) {
                scroll.scrollBy((height - now).toFloat())
            }
            height = now
            atEnd = !scroll.canScrollForward || !more
        }
    }
    SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
        PageHeader(state.displayName, onBack = back, backLabel = "Back") {
            if (!state.temporary) {
                CircleButton(DowntifyIcons.History, "Previous chats", {
                    focus.clearFocus()
                    previous = true
                    action("list")
                }, enabled = !state.checking && state.canSwitch)
            }
        }
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().abovePlayerAndKeyboard(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(3.dp).widthIn(max = 560.dp).fillMaxWidth()) {
                if (state.checking && state.error.isEmpty()) LinearProgressIndicator(Modifier.fillMaxSize())
            }
            LazyColumn(
                modifier = Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth(),
                state = scroll, contentPadding = PaddingValues(16.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.checking || state.linked && state.lines.isEmpty()) item { Intro() }
                if (!showChat && !reading) item { DjLogin(state, login, action) }
                if (state.linked || reading) itemsIndexed(state.lines) { index, line ->
                    val current = index == state.draftIndex
                    val message = if (current) line.copy(cards = state.songs, mix = state.title.ifBlank { "Untitled mix" }) else line
                    Message(message, play, open, if (current && !busy && state.linked) ({ review = true }) else null, state.displayName)
                    if (state.linked && index == state.lines.lastIndex && !busy && !state.locked && !state.settingsFailed && state.choices.isNotEmpty() &&
                        (state.suggestions || state.choices == sources.keys.toList())) {
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.choices.forEach { choice ->
                                OutlinedButton(onClick = { focus.clearFocus(); send(choice) }, enabled = !voice.active && !state.naming,
                                    contentPadding = PaddingValues(14.dp, 8.dp)) { Text(choice, color = colors.primary) }
                            }
                        }
                        if (state.choices == sources.keys.toList()) Text(
                            "You’ll review any downloads before they start.", Modifier.padding(4.dp),
                            style = type.bodySmall, color = colors.onSurfaceVariant,
                        )
                    }
                }
                if (busy) item {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(state.busy, Modifier.weight(1f).padding(start = 12.dp), style = type.bodyMedium)
                        if (state.busy != "Saving playlist…") TextButton(onClick = { action("cancel") }) { Text("Cancel") }
                    }
                }
                if (state.error.isNotEmpty()) item {
                    Text(state.error, Modifier.padding(6.dp), color = colors.error)
                    if (state.retry.isNotEmpty() && state.retry != "connect") TextButton(onClick = { action(state.retry) }) { Text("Retry") }
                }
                if (showChat && !busy && !state.settingsFailed && state.lines.isEmpty() && state.error.isEmpty()) {
                    item {
                        Text("Try asking", Modifier.padding(start = 6.dp, top = 12.dp), style = type.titleMedium)
                    }
                    items(listOf(if (state.personal) "What have I been playing most?" else "What is dream pop?", "Find songs for a late drive", "Make a party playlist")) {
                        Suggestion(it, state.linked && !voice.active && !state.naming) { focus.clearFocus(); send(it) }
                    }
                }
            }
            if (state.linked && (state.settingsFailed || state.saveFailed || state.temporary)) {
                Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val message = when {
                        state.settingsFailed -> "Settings didn’t save."
                        state.conflict -> "Chat changed on another device."
                        state.saveFailed -> "Chat hasn’t saved."
                        else -> "Update your server to keep previous chats."
                    }
                    Text(message, Modifier.weight(1f), style = type.bodySmall, color = colors.onSurfaceVariant)
                    if (!state.temporary) TextButton({
                        action(if (state.settingsFailed) "options" else "resave")
                    }, enabled = state.pending == 0 && !busy) { Text(if (state.conflict) "Save copy" else "Retry") }
                    else TextButton({ startOver = true }) { Text("New chat") }
                }
            }
            if (reading) {
                Button({ action("connect") }, Modifier.padding(12.dp).widthIn(max = 536.dp).fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(painterResource(R.drawable.ic_chatgpt), null)
                    Spacer(Modifier.width(8.dp))
                    Text("Connect ChatGPT to reply")
                }
            }
            playerBar()
            if (showChat && !state.locked) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(12.dp, 8.dp)) {
                    if (state.attachments.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.attachments) { pick ->
                            InputChip(selected = true, onClick = { detach(pick) },
                                label = { Text(pick.title, Modifier.widthIn(max = 150.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                avatar = { Artwork(LocalCoverUrls.current.track(pick.id), null, Modifier.size(24.dp)) },
                                trailingIcon = { Icon(painterResource(DowntifyIcons.Close), "Detach " + pick.title, Modifier.size(16.dp)) })
                        }
                    }
                    if (voice.error.isNotBlank()) Text(voice.error, Modifier.padding(8.dp, 4.dp),
                        style = type.bodySmall, color = colors.error)
                    if (voice.active) VoiceBar(voice)
                    else TextField(input, { voice.error = ""; input = parse(it) }, Modifier.fillMaxWidth(), maxLines = 4, enabled = state.linked,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        shape = RoundedCornerShape(28.dp),
                        colors = TextFieldDefaults.colors(
                            disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        ),
                        placeholder = { Text("Ask " + state.displayName + "…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = {
                            IconButton({ focus.clearFocus(); picker = true }, enabled = state.linked) {
                                Icon(painterResource(DowntifyIcons.Song), "Attach songs", tint = colors.primary)
                            }
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ focus.clearFocus(); startVoice() }, enabled = voiceEnabled && input.length < 600) {
                                    Icon(painterResource(R.drawable.ic_dj_mic), "Voice typing")
                                }
                                if (input.isNotBlank() || state.attachments.isNotEmpty()) {
                                    FilledIconButton(::submit, enabled = canSend) {
                                        Icon(painterResource(DowntifyIcons.ArrowUpward), "Send")
                                    }
                                }
                            }
                        })
                }
            }
        }
    }
    if (picker && state.linked) ModalBottomSheet(
        onDismissRequest = { picker = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        SongPicker(tracks, playing, state.attachments, attach, detach) { picker = false }
    }
    if (review && state.draftIndex >= 0) ModalBottomSheet(
        onDismissRequest = { review = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Review(state, play, remove, rename) { review = false; action("save") }
    }
    if (startOver) AlertDialog(
        onDismissRequest = { startOver = false },
        title = { Text("Start a new chat?") },
        text = { Text("This conversation and any unsaved mix will be cleared.") },
        dismissButton = { TextButton({ startOver = false }) { Text("Cancel") } },
        confirmButton = { TextButton({ startOver = false; input = ""; action("reset") }) { Text("New chat") } },
    )
    if (previous) ModalBottomSheet(onDismissRequest = { previous = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        PreviousChats(state, action) { previous = false }
    }
}

@Composable
private fun Suggestion(text: String, enabled: Boolean, click: () -> Unit) {
    Surface(onClick = click, enabled = enabled, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(painterResource(DowntifyIcons.Forward), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Intro() {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
            .background(Brush.linearGradient(listOf(c.primaryContainer, c.surfaceContainerHigh))).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(60.dp)) {
            val bars = listOf(2,3,5,4,8,5,6,9,12,7,3,4,2,4,6,9,7,4,6,11,8,7,3,2,5,8,6,10,12,9,5,4,7,5,3,4,2)
            val step = size.width / bars.size
            bars.forEachIndexed { index, value ->
                val x = step * (index + .5f)
                val h = size.height * value / 27
                drawLine(if (index < 19) c.primary else c.primary.copy(alpha = .4f),
                    Offset(x, center.y - h), Offset(x, center.y + h), step * .55f, StrokeCap.Round)
            }
        }
        Text("What’s on your mind?",
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
        Text("Ask about music, attach a song or build a playlist together.",
            style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer)
    }
}
