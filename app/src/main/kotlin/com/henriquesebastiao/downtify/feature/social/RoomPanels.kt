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
internal fun RoomLobby(cover: String?, invitations: List<RoomInvitation>, busy: Boolean, actions: RoomActions) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val size = minOf(244.dp, maxWidth * .62f, (maxHeight - 300.dp).coerceAtLeast(100.dp))
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CircleButton(DowntifyIcons.Back, "Back", actions.back, containerColor = playerTint(), contentColor = playerContent())
                Text("Rooms", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(24.dp))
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
        else -> PuffSheet(close) {
            Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
                Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when (panel) {
                        RoomPanel.Invite -> "Invite friends"
                        else -> "Listeners · " + room.members.size
                    }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    IconButton(close) { Icon(painterResource(DowntifyIcons.Close), "Close") }
                }
                when (panel) {
                    RoomPanel.Invite -> FriendPicker(room, friends, busy, actions, message)
                    RoomPanel.Listeners -> LazyColumn {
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
}
