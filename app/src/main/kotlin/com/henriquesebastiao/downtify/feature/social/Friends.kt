package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.SocialProfile
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.ui.common.asHandle

@Composable
internal fun FriendsHeader(me: SocialProfile?, open: (Int) -> Unit) {
    if (me != null) {
        Surface(onClick = { open(0) }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(me.displayName, me.avatar, 52.dp)
                Identity(me.displayName, "View my profile")
                Icon(painterResource(DowntifyIcons.ChevronRight), null)
            }
        }
    }
}

internal fun LazyListScope.friendList(
    people: List<Person>, busy: Boolean,
    open: (Int) -> Unit, send: (Int) -> Unit, respond: (String, Int) -> Unit,
    inviting: Set<Int> = emptySet(),
) {
    val friends = people.filter { it.state == "friend" }.sortedByDescending { it.id in inviting }
    val invites = people.filter { it.state != "friend" }
    if (invites.isNotEmpty()) item { ListLabel("Requests", invites.size) }
    items(invites, key = { it.id }) { person ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Avatar(person.name, person.avatar, 40.dp)
            Identity(person.name, if (person.state == "pending") "Sent" else person.handle.asHandle())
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
        item { Text("Tap the person with a plus at the top to find friends by username.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        return
    }
    items(friends, key = { it.id }) { person ->
        val invited = person.id in inviting
        Surface(onClick = { if (invited) send(person.id) else open(person.id) }, shape = MaterialTheme.shapes.large,
            color = if (invited) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(person.name, person.avatar, 46.dp)
                Identity(person.name, if (invited) "Invited you to a room" else person.preview.ifBlank { person.handle.asHandle() })
                if (person.unread > 0) Badge(containerColor = MaterialTheme.colorScheme.primary) {
                    Text(if (person.unread > 99) "99+" else person.unread.toString())
                }
                FilledTonalIconButton(onClick = { send(person.id) }, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_chat_bubble), "Chat with " + person.name, Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
internal fun RowScope.Identity(name: String, detail: String) {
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
