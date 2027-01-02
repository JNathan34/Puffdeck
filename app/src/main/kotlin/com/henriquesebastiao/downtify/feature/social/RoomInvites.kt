package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.RoomInvitation
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.ui.common.asHandle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun RoomAvatar(person: Person, size: Dp) {
    if (person.avatar.isNotBlank()) Avatar(person.name, person.avatar, size)
    else Box(Modifier.size(size).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(DowntifyIcons.Person), null, Modifier.size(size * .65f),
            tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
internal fun RoomInviteHost(model: SocialViewModel, inRooms: Boolean, open: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle, inRooms) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.clearPresence()
            while (true) {
                try {
                    model.refreshInvitations()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    model.clearPresence()
                    // Offline or older servers must not interrupt solo playback.
                    delay(22_000)
                }
                delay(if (inRooms) 4_000 else 5_000)
            }
        }
    }
    if (model.room != null) return
    val invite = model.invitations.firstOrNull { it.sender.id != model.visibleChat } ?: return
    var hidden by rememberSaveable(invite.roomId, invite.eventId) { mutableStateOf(false) }
    LaunchedEffect(inRooms, invite.roomId, invite.eventId) {
        if (!inRooms) delay(15_000)
        hidden = true
    }
    if (!inRooms && !hidden) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), contentAlignment = Alignment.TopCenter) {
            InviteCard(invite, model.busy, { model.startRoom(it); open() }, model::decline, { hidden = true })
        }
    }
}

@Composable
internal fun InviteCard(
    invite: RoomInvitation, busy: Boolean, join: (String) -> Unit, decline: (String) -> Unit,
    dismiss: (() -> Unit)? = null,
    inRoom: Boolean = false,
) {
    Surface(Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoomAvatar(invite.sender, 48.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(invite.sender.name, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (inRoom) "Leave your current room to join" else "Invited you to listen together",
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (dismiss != null) IconButton(dismiss) { Icon(painterResource(DowntifyIcons.Close), "Dismiss") }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton({ decline(invite.roomId) }, Modifier.weight(1f), enabled = !busy) { Text("Decline") }
                Button({ join(invite.roomId) }, Modifier.weight(1f), enabled = !busy && !inRoom) { Text("Join") }
            }
        }
    }
}

@Composable
internal fun ColumnScope.FriendPicker(
    room: SocialState, friends: List<Person>?, busy: Boolean, refresh: suspend () -> Unit,
    invite: (Int, Boolean) -> Unit, message: String,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(reload, busy && friends == null) {
        if (busy && friends == null) return@LaunchedEffect
        failed = false
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val accepted = friends.orEmpty().filter { it.state == "friend" }
    val matches = accepted.filter { it.name.contains(query.trim(), true) || it.handle.contains(query.trim().removePrefix("@"), true) }
    if (failed) {
        TextButton({ reload++ }) { Text("Couldn’t refresh friends. Retry") }
    }
    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
    when {
        friends == null -> if (!failed) LinearProgressIndicator(Modifier.fillMaxWidth())
        accepted.isEmpty() -> Text("Add someone in Friends first. Once they accept, you can invite them here.",
            Modifier.padding(vertical = 18.dp))
        else -> {
            OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Find a friend") },
                leadingIcon = { Icon(painterResource(DowntifyIcons.Search), null) },
                shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth())
            if (matches.isEmpty()) Text("No matching friends", Modifier.padding(vertical = 18.dp))
            LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(vertical = 10.dp)) {
                items(matches, key = { it.id }) { person ->
                    val joined = room.members.any { it.id == person.id }
                    val invited = person.id in room.invited
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RoomAvatar(person, 46.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(person.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(when {
                                joined -> "Listening"
                                invited -> "Invited"
                                else -> person.handle.asHandle()
                            }, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!joined) {
                            if (invited) TextButton({ invite(person.id, true) }, enabled = !busy) { Text("Cancel") }
                            else Button({ invite(person.id, false) }, enabled = !busy) { Text("Invite") }
                        }
                    }
                }
            }
        }
    }
}
