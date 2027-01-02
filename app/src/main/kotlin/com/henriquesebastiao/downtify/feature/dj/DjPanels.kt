package com.henriquesebastiao.downtify.feature.dj

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.DjEntry

@Composable
internal fun DjSettings(state: DjState, action: (String) -> Unit, openDj: () -> Unit) {
    val type = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.checking) {
            if (state.error.isEmpty()) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Loading AI preferences…", style = type.bodyMedium)
            } else {
                Text(state.error, color = c.error)
                FilledTonalButton({ action(state.retry) }) { Text("Retry") }
            }
            return@Column
        }
        Column(Modifier.fillMaxWidth().background(c.surfaceContainer, RoundedCornerShape(24.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(painterResource(R.drawable.ic_chatgpt), null, Modifier.size(36.dp))
                Column(Modifier.weight(1f)) {
                    Text("ChatGPT", style = type.titleLarge)
                    Text(when {
                        state.linked -> state.email.ifBlank { "Connected across devices" }
                        state.busy.isNotEmpty() -> "Sign-in in progress"
                        else -> "Not connected"
                    }, style = type.bodyMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            FilledTonalButton(onClick = {
                if (!state.linked && state.busy.isEmpty()) action("connect")
                openDj()
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(when {
                    state.linked -> "Open AI DJ"
                    state.busy.isNotEmpty() -> "Continue sign-in"
                    else -> "Connect ChatGPT"
                })
            }
            if (state.retry == "disconnect" && state.error.isNotBlank()) Text(state.error, color = c.error)
        }
        Text("AI DJ", Modifier.padding(start = 8.dp), style = type.titleMedium, color = c.primary)
        Column(Modifier.fillMaxWidth().background(c.surfaceContainer, RoundedCornerShape(24.dp))) {
            if (state.djName != null) {
                DjNameSetting(state, action)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outlineVariant)
            }
            Toggle("Use my listening history", "Use recent plays and top artists to tailor recommendations.",
                state.personal, state.busy.isEmpty()) { action("personal") }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outlineVariant)
            Toggle("Include liked songs", if (state.personal) "Share favourites with the DJ for recommendations."
                else "Turn on listening history to include favourites.", state.likes && state.personal,
                state.personal && state.busy.isEmpty()) { action("likes") }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outlineVariant)
            Toggle("Suggested replies", "Show tappable answers below DJ messages.", state.suggestions, true) { action("suggestions") }
        }
        if (state.settingsFailed) TextButton({ action("options") }) { Text("Settings didn’t save · Retry") }
        Text("ChatGPT receives your messages and song suggestions. " +
            if (state.temporary) "Update your server to save chats." else "Simply Sound saves chats and preferences to your account.",
            Modifier.padding(horizontal = 4.dp), style = type.bodySmall, color = c.onSurfaceVariant)
        if (state.linked) {
            OutlinedButton({ confirm = true }, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = state.canSwitch) {
                Text("Disconnect ChatGPT", color = c.error)
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Disconnect ChatGPT?") },
        text = { Text("This disconnects ChatGPT on every device signed in to your Simply Sound account. Saved chats stay in your Simply Sound account.") },
        confirmButton = { TextButton({ confirm = false; action("disconnect") }) { Text("Disconnect", color = c.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
}

@Composable
private fun DjNameSetting(state: DjState, action: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val enabled = state.canSwitch
    if (!editing) {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { editing = true }.padding(16.dp, 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("DJ name", style = MaterialTheme.typography.titleMedium)
                Text(state.displayName, style = MaterialTheme.typography.bodyMedium, color = colors.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("Edit", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        }
        return
    }

    var draft by remember { mutableStateOf(state.displayName) }
    val name = cleanDjName(draft)
    val requester = remember { androidx.compose.ui.focus.FocusRequester() }
    fun save() {
        if (enabled && name != null) {
            action("name:" + name)
            editing = false
        }
    }
    Column(Modifier.fillMaxWidth().padding(12.dp, 8.dp)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= 32) draft = it },
            modifier = Modifier.fillMaxWidth().focusRequester(requester),
            label = { Text("DJ name") }, singleLine = true,
            supportingText = { Text(if (name == null) "Enter a visible name" else "Used in all your chats · " + draft.length + "/32") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            isError = name == null,
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ draft = "AI DJ" }) { Text("Use default") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ editing = false }) { Text("Cancel") }
                FilledTonalButton(::save, enabled = enabled && name != null) { Text("Save") }
            }
        }
    }
    LaunchedEffect(requester) { requester.requestFocus() }
}

@Composable
private fun Toggle(title: String, detail: String, checked: Boolean, enabled: Boolean, change: () -> Unit) {
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch) { change() }.padding(16.dp, 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = type.titleMedium)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = type.bodySmall)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun PreviousChats(state: DjState, action: (String) -> Unit, dismiss: () -> Unit) {
    val type = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    var toDelete by remember { mutableStateOf<DjEntry?>(null) }
    var opening by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(state.chatId, opening) {
        if (state.chatId == opening) dismiss()
    }
    LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(18.dp, 4.dp, 18.dp, 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Previous chats", Modifier.weight(1f), style = type.headlineSmall, fontWeight = FontWeight.Bold)
                IconButton({ action("list") }, enabled = state.canSwitch) {
                    Icon(painterResource(DowntifyIcons.Refresh), "Refresh chats")
                }
            }
        }
        item {
            FilledTonalButton({ dismiss(); action("reset") }, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = state.canSwitch) {
                Icon(painterResource(DowntifyIcons.Add), null)
                Spacer(Modifier.width(8.dp))
                Text("New chat")
            }
        }
        if (state.chats.size > 4 || query.isNotEmpty()) item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
                leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) }, placeholder = { Text("Search chat titles") })
        }
        if (state.pending > 0) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (state.archiveError.isNotEmpty()) item { Text(state.archiveError, color = c.error) }
        val matches = state.chats.filter { it.title.contains(query.trim(), ignoreCase = true) }
        if (matches.isEmpty() && state.pending == 0 && state.archiveError.isEmpty()) item {
            Text(if (query.isEmpty()) "Your conversations will appear here after your first message."
                else "No matching chats here.", Modifier.padding(12.dp), color = c.onSurfaceVariant)
        }
        items(matches, key = { it.id }) { entry ->
            val active = entry.id == state.chatId
            Surface(color = if (active) c.primaryContainer else c.surfaceContainerHigh, shape = RoundedCornerShape(20.dp),
                enabled = state.canSwitch, onClick = {
                    if (active) dismiss() else {
                        opening = entry.id
                        action("read:" + entry.id)
                    }
                }) {
                Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 6.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text((if (active) "Current · " else "") + DateUtils.formatDateTime(context, entry.changed,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH),
                            style = type.bodySmall, color = if (active) c.onPrimaryContainer else c.onSurfaceVariant)
                    }
                    IconButton({ toDelete = entry }, enabled = state.canSwitch) {
                        Icon(painterResource(DowntifyIcons.Delete), "Delete " + entry.title, Modifier.size(21.dp))
                    }
                }
            }
        }
        if (state.more) item {
            TextButton({ action("list:more") }, Modifier.fillMaxWidth(), enabled = state.canSwitch) { Text("Load older chats") }
        }
    }
    toDelete?.let { row ->
        AlertDialog(onDismissRequest = { toDelete = null }, title = { Text("Delete this chat?") },
            text = { Text("“" + row.title + "” and its draft will be removed from your account. Saved playlists will stay.") },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancel") } },
            confirmButton = { TextButton({ toDelete = null; action("delete:" + row.id) }) { Text("Delete", color = c.error) } })
    }
}
