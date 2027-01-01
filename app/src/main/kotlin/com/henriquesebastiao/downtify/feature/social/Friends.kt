package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.SocialProfile
import com.henriquesebastiao.downtify.core.network.SocialState

@Composable
internal fun FriendsHeader(
    me: SocialProfile?, state: SocialState, busy: Boolean, open: (Int) -> Unit, invite: (String) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (me != null) {
            Surface(onClick = { open(0) }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(me.displayName, me.avatar, me.accent, 52.dp)
                    Identity(me.displayName, "View my profile")
                    Icon(painterResource(DowntifyIcons.ChevronRight), null)
                }
            }
        }
        if (adding || state.people.isEmpty()) {
            CodeCard("Your friend code", state.code)
            CodeInput("Friend code", "Add", busy) { invite(it); adding = false }
            if (state.people.isNotEmpty()) TextButton(onClick = { adding = false }) { Text("Close") }
        } else {
            FilledTonalButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(20.dp))
                Text("Add friends", Modifier.padding(start = 6.dp))
            }
        }
    }
}

internal fun LazyListScope.friendList(
    people: List<Person>, filter: String, change: (String) -> Unit, busy: Boolean,
    open: (Int) -> Unit, send: (Int) -> Unit, respond: (String, Int) -> Unit,
) {
    val friends = people.filter { it.state == "friend" }
    val invites = people.filter { it.state != "friend" }
    if (invites.isNotEmpty()) item { ListLabel("Requests", invites.size) }
    items(invites, key = { it.id }) { person ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Avatar(person.name, person.avatar, person.accent, 40.dp)
            Identity(person.name, if (person.state == "pending") "Sent" else "@" + person.handle)
            if (person.state == "request") {
                FilledTonalButton(onClick = { respond("accept", person.id) }, enabled = !busy) { Text("Accept") }
            }
            IconButton(onClick = { respond("remove", person.id) }, enabled = !busy) {
                Icon(painterResource(DowntifyIcons.Close), "Dismiss request from " + person.name)
            }
        }
    }
    item { ListLabel("My friends", friends.size) }
    if (friends.isEmpty()) {
        item { Text("Swap codes with a listener on this server to share songs and see each other’s profiles.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        return
    }
    item {
        OutlinedTextField(filter, change, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
            leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) },
            placeholder = { Text("Find a friend") })
    }
    val visible = friends.filter { it.name.contains(filter.trim(), true) || it.handle.contains(filter.trim().removePrefix("@"), true) }
    if (visible.isEmpty()) item { Text("No friends match that name.") }
    items(visible, key = { it.id }) { person ->
        Surface(onClick = { open(person.id) }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(person.name, person.avatar, person.accent, 46.dp)
                Identity(person.name, if (person.handle.isEmpty()) "Friend" else "@" + person.handle)
                FilledTonalIconButton(onClick = { send(person.id) }, enabled = !busy) {
                    Icon(painterResource(DowntifyIcons.Song), "Send a song to " + person.name, Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun RowScope.Identity(name: String, detail: String) {
    Column(Modifier.weight(1f)) {
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
        Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ListLabel(label: String, count: Int) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(count.toString(), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary)
    }
}
