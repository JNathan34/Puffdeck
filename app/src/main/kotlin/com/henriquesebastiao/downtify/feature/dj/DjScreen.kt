package com.henriquesebastiao.downtify.feature.dj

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
import androidx.compose.ui.platform.LocalUriHandler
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
import com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun DjScreen(model: DjViewModel, back: () -> Unit, open: (String) -> Unit, social: SocialViewModel) {
    val library by model.snapshot.collectAsStateWithLifecycle()
    val currentTrack = remember(social) { social.playback.map { it.track }.distinctUntilChanged() }
    val playing by currentTrack.collectAsStateWithLifecycle(initialValue = social.playback.value.track)
    DjContent(
        model.state, back, open, model::action, model::send, model::remove, model::rename,
        library?.tracks.orEmpty(), playing, model::attach, model::detach, model::parseInput,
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
) {
    val colors = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val type = MaterialTheme.typography
    val scroll = rememberLazyListState()
    val busy = state.busy.isNotEmpty()
    var input by rememberSaveable(state.linked) { mutableStateOf("") }
    var startOver by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val canSend = !busy && !state.locked && (input.isNotBlank() || state.attachments.isNotEmpty())
    fun submit() {
        if (canSend) {
            send(input)
            input = ""
            focus.clearFocus()
        }
    }
    LaunchedEffect(state.lines.size, state.error, busy, state.draftIndex) {
        val index = when {
            state.lines.isEmpty() -> 0
            state.error.isNotEmpty() || busy -> state.lines.size
            else -> state.lines.lastIndex
        }
        scroll.animateScrollToItem(index)
    }
    SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
        PageHeader("AI DJ", onBack = back, backLabel = "Back") {
            if (state.linked) {
                if (!busy && state.lines.isNotEmpty()) CircleButton(DowntifyIcons.Add, "New chat", {
                    startOver = true
                })
                Spacer(Modifier.width(8.dp))
                CircleButton(R.drawable.ic_dj, "DJ connection", { settings = true }, enabled = !busy)
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().windowInsetsPadding(
            WindowInsets.ime.union(WindowInsets(bottom = LocalBottomBarsInset.current)).union(WindowInsets.navigationBars)
        ), horizontalAlignment = Alignment.CenterHorizontally) {
            LazyColumn(
                modifier = Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth(),
                state = scroll, contentPadding = PaddingValues(16.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.lines.isEmpty()) item { Intro(state.linked) }
                itemsIndexed(state.lines) { index, line ->
                    val current = index == state.draftIndex
                    val message = if (current) line.copy(cards = state.songs, mix = state.title.ifBlank { "Untitled mix" }) else line
                    Message(message, play, open, if (current && !busy) ({ review = true }) else null)
                    if (index == state.lines.lastIndex && !busy && !state.locked && state.choices.isNotEmpty()) {
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.choices.forEach { choice ->
                                OutlinedButton(onClick = { focus.clearFocus(); send(choice) },
                                    contentPadding = PaddingValues(14.dp, 8.dp)) { Text(choice, color = colors.primary) }
                            }
                        }
                        if (state.choices == sources.keys.toList()) Text(
                            "You’ll review any downloads before they start.", Modifier.padding(4.dp),
                            style = type.bodySmall, color = colors.onSurfaceVariant,
                        )
                    }
                }
                if (state.code.isNotEmpty()) item {
                    Surface(shape = RoundedCornerShape(26.dp), color = colors.surfaceContainerHigh) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Enter this code on OpenAI’s site", style = type.titleMedium)
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(state.code, Modifier.padding(12.dp), style = type.headlineMedium, color = colors.primary)
                            }
                            Text("Only use this code for your own DJ. Never send it to anyone.", style = type.bodyMedium)
                            Button(onClick = { uri.openUri("https://auth.openai.com/codex/device") },
                                modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) { Text("Open OpenAI") }
                        }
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
                if (!state.linked && !busy) item {
                    Text("Connect your ChatGPT account", style = type.titleLarge, modifier = Modifier.padding(top = 12.dp))
                    Text("You’ll sign in on OpenAI’s site. Your questions and mixes use your own Codex allowance. Device code login must be enabled in ChatGPT security settings.",
                        Modifier.padding(vertical = 10.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
                    Text("Only connect to a server you trust. It stores your Codex login for this phone and can access it. Disconnect anytime in DJ connection.",
                        style = type.bodyMedium, color = colors.onSurfaceVariant)
                    Button(onClick = { action("connect") }, modifier = Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Connect ChatGPT")
                        Spacer(Modifier.width(10.dp))
                        Icon(painterResource(DowntifyIcons.Forward), null, Modifier.size(18.dp))
                    }
                }
                if (state.linked && !busy && state.lines.isEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Use my listening history", Modifier.weight(1f), style = type.titleMedium)
                            Switch(checked = state.personal, onCheckedChange = { action("personal") })
                        }
                        Text(if (state.personal) "Codex gets your request, song names, likes, recent plays, top artists and genres."
                            else "Codex gets your request and candidate song names. Listening stats stay private.",
                            Modifier.padding(horizontal = 6.dp), style = type.bodySmall, color = colors.onSurfaceVariant)
                        Text("Try asking", Modifier.padding(start = 6.dp, top = 16.dp), style = type.titleMedium)
                    }
                    items(listOf(if (state.personal) "What have I been playing most?" else "What is dream pop?", "Find songs for a late drive", "Make a party playlist")) {
                        Suggestion(it) { focus.clearFocus(); send(it) }
                    }
                }
            }
            if (state.linked && !state.locked) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(12.dp, 8.dp)) {
                    if (state.attachments.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.attachments) { pick ->
                            InputChip(selected = true, onClick = { detach(pick) },
                                label = { Text(pick.title, Modifier.widthIn(max = 150.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                avatar = { Artwork(LocalCoverUrls.current.track(pick.id), null, Modifier.size(24.dp)) },
                                trailingIcon = { Icon(painterResource(DowntifyIcons.Close), "Detach " + pick.title, Modifier.size(16.dp)) })
                        }
                    }
                    TextField(input, { input = parse(it) }, Modifier.fillMaxWidth(), maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        shape = RoundedCornerShape(28.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        ),
                        placeholder = { Text("Ask AI DJ…") },
                        leadingIcon = {
                            IconButton({ focus.clearFocus(); picker = true }) {
                                Icon(painterResource(DowntifyIcons.Song), "Attach songs", tint = colors.primary)
                            }
                        },
                        trailingIcon = {
                            FilledIconButton(::submit, enabled = canSend) {
                                Icon(painterResource(DowntifyIcons.ArrowUpward), "Send")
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
    if (settings) ModalBottomSheet(onDismissRequest = { settings = false }) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("DJ connection", style = type.headlineSmall)
            Text(state.email.ifBlank { "ChatGPT connected" })
            Text("Each message you send uses your Codex allowance. Disconnecting removes this phone’s login from the music server.")
            FilledTonalButton(onClick = { settings = false; input = ""; action("disconnect") }, modifier = Modifier.fillMaxWidth()) {
                Text("Disconnect ChatGPT")
            }
        }
    }
}

@Composable
private fun Suggestion(text: String, click: () -> Unit) {
    Surface(onClick = click, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(painterResource(DowntifyIcons.Forward), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Intro(linked: Boolean) {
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
        Text(if (linked) "What’s on your mind?" else "Your personal DJ",
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
        Text(if (linked) "Ask about music, attach a song or build a playlist together." else "Chat about music and make playlists shaped by the songs you play.",
            style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer)
    }
}
