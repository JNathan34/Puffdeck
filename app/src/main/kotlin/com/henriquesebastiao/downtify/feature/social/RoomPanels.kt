package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.RoomInvitation
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.feature.player.playerContent
import com.henriquesebastiao.downtify.feature.player.playerTint
import com.henriquesebastiao.downtify.ui.common.PuffSheet

@Composable
internal fun RoomHeader(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun RoomLobby(cover: String?, invitations: List<RoomInvitation>, busy: Boolean, actions: RoomActions) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        RoomHeader {
            CircleButton(DowntifyIcons.Back, "Back", actions.back, containerColor = playerTint(), contentColor = playerContent())
            Text("Rooms", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold)
        }
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = 480.dp).fillMaxWidth()) {
            val size = minOf(244.dp, maxWidth * .62f, (maxHeight - 236.dp).coerceAtLeast(100.dp))
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight).padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (invitations.isEmpty()) {
                    Spacer(Modifier.weight(1f))
                    Artwork(cover, null, Modifier.size(size), shape = RoundedCornerShape(32.dp))
                    Spacer(Modifier.height(24.dp))
                    Text("Listen together", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Invite friends to listen and add songs to a shared queue.",
                        Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center)
                } else {
                    invitations.forEach {
                        InviteCard(it, busy, actions.start, actions.decline)
                        Spacer(Modifier.height(12.dp))
                    }
                }
                Button({ actions.start("") }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 54.dp)) {
                    Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Start a room")
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun RoomPanels(
    panel: RoomPanel?, room: SocialState, busy: Boolean,
    actions: RoomActions, friends: List<Person>?, message: String, show: (RoomPanel?) -> Unit,
) {
    val close = { show(null) }
    when (panel) {
        null -> Unit
        RoomPanel.Exit -> {
            val title = if (room.host) "End room" else "Leave room"
            AlertDialog(
                onDismissRequest = close,
                title = { Text(title + "?") },
                text = { Text(if (room.host) "Everyone will be disconnected. Your music will keep playing."
                    else "Playback on this device will pause.") },
                confirmButton = {
                    TextButton({ close(); actions.leave() }, enabled = !busy) {
                        Text(title, color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(close) { Text("Cancel") } },
            )
        }
        RoomPanel.Invite -> InviteFriendsSheet(room, friends, busy, message, actions.refresh, actions.invite, close)
        RoomPanel.Listeners -> PuffSheet(close) {
            Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
                PanelHeading("Listeners · " + room.members.size, close)
                LazyColumn {
                    items(room.members, key = { it.id }) { person ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RoomAvatar(person, 42.dp)
                            Text(person.name, Modifier.weight(1f).padding(horizontal = 14.dp), maxLines = 2,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            if (person.state == "host") Text("Host", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelHeading(title: String, close: () -> Unit) {
    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        IconButton(close) { Icon(painterResource(DowntifyIcons.Close), "Close") }
    }
}

@Composable
internal fun InviteFriendsSheet(
    room: SocialState?, friends: List<Person>?, busy: Boolean, message: String,
    refresh: suspend () -> Unit, invite: (Int, Boolean) -> Unit, close: () -> Unit,
) {
    PuffSheet(close) {
        Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
            PanelHeading(if (room != null) "Invite friends" else if (busy) "Starting jam…" else "Jam unavailable", close)
            when {
                room != null -> FriendPicker(room, friends, busy, refresh, invite, message)
                busy -> Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
                else -> Text(message.ifBlank { "Couldn’t start a jam. Please try again." },
                    Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
