package com.henriquesebastiao.downtify.feature.dj

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.*
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls

@Composable
internal fun DjScreen(model: DjViewModel, back: () -> Unit, open: (String) -> Unit) {
    DjContent(model.state, back, open, model::action, model::send, model::remove, model::rename)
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
) {
    val colors = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val type = MaterialTheme.typography
    val scroll = rememberLazyListState()
    val busy = state.busy.isNotEmpty()
    var input by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(false) }
    val canType = state.linked && state.saved.isEmpty() && (state.lines.isEmpty() || state.source.isNotEmpty())
    LaunchedEffect(state.lines.size, state.choices, state.error, state.saved, state.busy.isNotEmpty()) {
        if (state.lines.isNotEmpty()) {
            scroll.animateScrollToItem(if (state.error.isNotEmpty() || busy || state.saved.isNotEmpty()) {
                state.lines.size
            } else (state.lines.size - 2).coerceAtLeast(0))
        } else scroll.scrollToItem(0)
    }
    SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
        PageHeader("AI DJ", onBack = back, backLabel = "Back") {
            if (state.linked) {
                if (!busy && state.lines.isNotEmpty()) CircleButton(DowntifyIcons.Add, "New mix", {
                    input = ""
                    action("reset")
                })
                Spacer(Modifier.width(8.dp))
                CircleButton(R.drawable.ic_dj, "DJ connection", { settings = true }, enabled = !busy)
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            LazyColumn(
                modifier = Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth(),
                state = scroll, contentPadding = PaddingValues(16.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.lines.isEmpty()) item { Intro(state.linked) }
                items(state.lines) { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.mine) Arrangement.End else Arrangement.Start) {
                        Surface(
                            shape = RoundedCornerShape(23.dp, 23.dp, if (line.mine) 6.dp else 23.dp, if (line.mine) 23.dp else 6.dp),
                            color = if (line.mine) colors.primaryContainer else colors.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(.89f),
                        ) {
                            Text(line.text, Modifier.padding(16.dp, 13.dp), style = type.bodyLarge)
                        }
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
                    items(listOf("100 dance-pop songs for a party", "A mellow mix for a late drive", "Build a mix around my favourites")) {
                        Suggestion(it) { send(it) }
                    }
                }
                if (!busy && state.saved.isEmpty()) {
                    items(state.choices) { choice -> Suggestion(choice) { send(choice) } }
                    if (state.choices.isNotEmpty() && state.source.isEmpty()) item {
                        Text("Downloads need your approval after you review the mix.", Modifier.padding(6.dp),
                            color = colors.onSurfaceVariant, style = type.bodySmall)
                    }
                }
                if (state.saved.isNotEmpty()) item {
                    Text(state.title, style = type.headlineSmall)
                    Text(state.result, color = colors.onSurfaceVariant)
                    Button({ open(state.saved) }, Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Open playlist") }
                } else if (state.songs.isNotEmpty() && !busy) {
                    val count = state.songs.count { it.id == null }
                    item {
                        OutlinedTextField(state.title, rename, singleLine = true, label = { Text("Playlist name") },
                            shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(), readOnly = state.locked)
                        Text(state.songs.size.toString() + " of " + state.target + " songs · " + count + " to download",
                            Modifier.padding(6.dp, 10.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
                        if (count > 0) Text("Only download music you have permission to use. Exact matches will be queued and added as downloads finish.",
                            style = type.bodySmall, modifier = Modifier.padding(6.dp))
                        Button(onClick = { action("save") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = state.title.isNotBlank()) {
                            Text(if (count > 0) "Create playlist & download " + count else "Create playlist")
                        }
                    }
                    items(state.songs) { pick ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Artwork(LocalCoverUrls.current.track(pick.id), null, Modifier.size(44.dp), RoundedCornerShape(12.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(pick.title, style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(pick.artist, style = type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                            }
                            if (pick.id == null) Icon(painterResource(DowntifyIcons.Downloads), "Download", Modifier.size(18.dp))
                            if (!state.locked) IconButton({ remove(pick) }) { Icon(painterResource(DowntifyIcons.Close), "Remove " + pick.title, Modifier.size(18.dp)) }
                        }
                    }
                }
            }
            if (canType && !busy && !state.locked) {
                fun submit() {
                    if (input.isNotBlank()) {
                        send(input)
                        input = ""
                    }
                }
                TextField(input, { input = it.take(580) },
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(14.dp, 10.dp), maxLines = 4,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    placeholder = { Text(if (state.lines.isEmpty()) "Describe your playlist" else "Reply or refine your mix") },
                    trailingIcon = {
                        FilledIconButton(::submit, enabled = input.isNotBlank()) {
                            Icon(painterResource(DowntifyIcons.ArrowUpward), "Send")
                        }
                    })
            }
        }
    }
    if (settings) ModalBottomSheet(onDismissRequest = { settings = false }) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("DJ connection", style = type.headlineSmall)
            Text(state.email.ifBlank { "ChatGPT connected" })
            Text("Your Codex allowance is used when the DJ asks a follow-up or builds a mix. Disconnecting removes this phone’s login from the music server.")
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
        Text(if (linked) "What’s the mood?" else "Your personal DJ",
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
        Text(if (linked) "Describe a vibe, an artist or a moment. Pick up to 100 songs." else "Turn an idea into a playlist, shaped by the music you play.",
            style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer)
    }
}
