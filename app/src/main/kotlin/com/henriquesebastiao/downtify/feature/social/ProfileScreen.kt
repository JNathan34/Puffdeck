package com.henriquesebastiao.downtify.feature.social

import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.GetContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.SocialProfile
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val accents = listOf(
    "Mint" to Color(0xFF58E5A9), "Sky" to Color(0xFF72C9FF), "Lilac" to Color(0xFFBA9CFF),
    "Rose" to Color(0xFFFF90BC), "Coral" to Color(0xFFFF9876), "Honey" to Color(0xFFFFD568),
)

private fun accent(index: Int) = accents.getOrElse(index) { accents.first() }.second

@Composable
private fun Photo(encoded: String, label: String) {
    val bytes = remember(encoded) { runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() }
    AsyncImage(bytes, label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
internal fun Avatar(name: String, encoded: String, index: Int, diameter: Dp) {
    Box(Modifier.size(diameter).clip(CircleShape).background(accent(index)), contentAlignment = Alignment.Center) {
        if (encoded.isNotBlank()) Photo(encoded, "Profile photo")
        else Text(name.trim().split(" ").take(2).joinToString("") { it.take(1) }.uppercase(),
            color = Color(0xFF10231D), fontWeight = FontWeight.Bold, maxLines = 1,
            style = if (diameter > 60.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun ProfileBanner(profile: SocialProfile?, modifier: Modifier) {
    val tint = accent(profile?.accent ?: 0)
    Box(modifier
        .background(Brush.linearGradient(listOf(tint, Color(0xFF112125))))) {
        if (profile != null && profile.banner.isNotBlank()) Photo(profile.banner, "Profile banner")
        else Canvas(Modifier.fillMaxSize()) {
            // A pair of records for listeners who haven't picked a banner.
            for (offset in listOf(Offset(size.width * .10f, size.height * .12f),
                Offset(size.width * .94f, size.height * .98f))) {
                drawCircle(Color.Black.copy(alpha = .32f), size.height * .91f, offset)
                repeat(15) {
                    drawCircle(tint.copy(alpha = .36f), size.height * (.32f + it * .04f), offset, style = Stroke(1.dp.toPx()))
                }
                drawCircle(tint, size.height * .25f, offset)
                drawCircle(Color(0xFF16221E), size.height * .045f, offset)
            }
        }
    }
}

@Composable
internal fun ProfileHero(profile: SocialProfile) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(182.dp), contentAlignment = Alignment.TopCenter) {
            ProfileBanner(profile, Modifier.fillMaxWidth().height(136.dp).clip(RoundedCornerShape(24.dp)))
            Box(Modifier.align(Alignment.BottomCenter).background(MaterialTheme.colorScheme.surface, CircleShape).padding(5.dp)) {
                Avatar(profile.displayName, profile.avatar, profile.accent, 86.dp)
            }
        }
        Text(profile.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("@" + profile.handle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (profile.bio.isNotBlank()) Text(profile.bio, Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Surface(shape = CircleShape, color = accent(profile.accent).copy(alpha = .18f), modifier = Modifier.padding(top = 6.dp)) {
            Text(if (profile.friends == 1) "1 friend" else profile.friends.toString() + " friends",
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun ProfileScreen(peer: Int, model: SocialViewModel, back: () -> Unit) {
    val own = peer == 0
    val profile = if (own) model.mine else model.visiting?.takeIf { it.first == peer }?.second
    val library by model.library.collectAsStateWithLifecycle()
    LaunchedEffect(peer) {
        snapshotFlow { model.busy }.first { !it }
        model.loadProfile(peer)
    }
    ProfileContent(
        profile = profile, own = own, tracks = library?.tracks.orEmpty(), busy = model.busy,
        message = model.message, back = back, retry = { model.loadProfile(peer) },
        save = model::saveProfile, play = model::play,
        send = { model.social("send", peer = peer, track = it.id) },
        remove = { model.removeFriend(peer, back) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileContent(
    profile: SocialProfile?, own: Boolean, tracks: List<Track>, busy: Boolean,
    message: String, back: () -> Unit, retry: () -> Unit,
    save: (SocialProfile, () -> Unit) -> Unit, play: (Track) -> Unit,
    send: (Track) -> Unit, remove: () -> Unit,
) {
    var draft by remember { mutableStateOf<SocialProfile?>(null) }
    var picking by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf("") }
    var banner by remember { mutableStateOf(false) }
    val editing = draft != null
    val current = draft ?: profile
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val choose = rememberLauncherForActivityResult(GetContent()) { uri ->
        if (uri != null && editing) scope.launch {
            loading = true
            photoError = ""
            try {
                val data = withContext(Dispatchers.IO) { profilePhoto(resolver, uri, banner) }
                draft = if (banner) draft?.copy(banner = data) else draft?.copy(avatar = data)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                photoError = "Could not open this picture. Try a different photo."
            } finally {
                loading = false
            }
        }
    }
    fun close() {
        when {
            picking -> picking = false
            editing -> if (!loading && !busy) { draft = null; photoError = "" }
            else -> back()
        }
    }
    BackHandler(editing || picking) { close() }
    val title = when {
        picking -> if (editing) "Pin a song" else "Send a song"
        editing -> "Edit profile"
        own -> "My profile"
        else -> "Profile"
    }
    SoundScaffold(contentWindowInsets = WindowInsets(0), topBar = {
        PageHeader(title, onBack = ::close, backLabel = "Back") {
            if (editing && !picking) Button(enabled = !loading && !busy,
                onClick = { draft?.let { save(it) { draft = null; photoError = "" } } }) { Text("Save") }
        }
    }) { insets ->
        key(editing, picking) {
            val list = rememberLazyListState()
            LaunchedEffect(message, photoError) {
                if (message.isNotEmpty() || photoError.isNotEmpty()) list.scrollToItem(0)
            }
            LazyColumn(Modifier.fillMaxSize().padding(insets).imePadding(), state = list,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp).plusBottomBars(),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (busy || loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (message.isNotEmpty()) item { Text(message, color = MaterialTheme.colorScheme.primary) }
                if (photoError.isNotEmpty()) item { Text(photoError, color = MaterialTheme.colorScheme.error) }
                if (current == null) {
                    if (!busy) item { FilledTonalButton(onClick = retry) { Text("Try again") } }
                    return@LazyColumn
                }
                if (picking) {
                    item {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            shape = CircleShape, placeholder = { Text("Song or artist") })
                    }
                    val songs = tracks.asSequence().filter {
                        it.displayTitle.contains(query, true) || it.displayArtist.contains(query, true)
                    }.take(60).toList()
                    if (songs.isEmpty()) item { Text("No matching library songs") }
                    items(songs) { song ->
                        MusicRow(song.displayTitle, song.displayArtist, song.id) {
                            if (editing) draft = current.copy(anthem = song.id) else send(song)
                            picking = false
                        }
                    }
                    return@LazyColumn
                }
                item { ProfileHero(current) }
                if (editing) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (isBanner in listOf(false, true)) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    FilledTonalButton(onClick = { banner = isBanner; choose.launch("image/*") },
                                        enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                                        Text(if (isBanner) "Banner" else "Photo")
                                    }
                                    if ((if (isBanner) current.banner else current.avatar).isNotBlank()) {
                                        TextButton(enabled = !loading, onClick = {
                                            draft = if (isBanner) current.copy(banner = "") else current.copy(avatar = "")
                                        }) { Text("Remove") }
                                    }
                                }
                            }
                        }
                    }
                    item { AccentPicker(current.accent) { draft = current.copy(accent = it) } }
                    item {
                        OutlinedTextField(current.name, { if (it.length <= 40) draft = current.copy(name = it) },
                            Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.large,
                            label = { Text("Display name") }, placeholder = { Text(current.handle) })
                    }
                    item {
                        OutlinedTextField(current.bio, { if (it.length <= 160) draft = current.copy(bio = it) },
                            Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, shape = MaterialTheme.shapes.large,
                            label = { Text("Bio") }, supportingText = { Text(current.bio.length.toString() + " / 160") })
                    }
                } else {
                    item {
                        Button(onClick = { if (own) draft = current else { query = ""; picking = true } },
                            enabled = !busy, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = accent(current.accent), contentColor = Color(0xFF10231D))) {
                            Text(if (own) "Edit profile" else "Send a song")
                        }
                    }
                }
                if (current.anthem.isNotBlank()) item {
                    val track = tracks.find { it.id == current.anthem }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pinned song", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (track != null) MusicRow(track.displayTitle, track.displayArtist, track.id) { play(track) }
                        else Text("This song is unavailable in your library.")
                    }
                }
                if (editing) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalButton(onClick = { query = ""; picking = true }) {
                                Text(if (current.anthem.isBlank()) "Pin a song" else "Change song")
                            }
                            if (current.anthem.isNotBlank()) TextButton(onClick = { draft = current.copy(anthem = "") }) { Text("Unpin") }
                        }
                    }
                    item { Text("Friends can see your profile. Requests show your name, username and photo.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else if (!own) {
                    item { TextButton(onClick = { confirm = true }, enabled = !busy) { Text("Remove friend") } }
                } else if (current.anthem.isBlank()) {
                    item { Text("Pin a song in Edit profile to share it with friends.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    if (confirm && !own) PuffSheet({ confirm = false }) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Remove " + profile?.displayName + "?", style = MaterialTheme.typography.titleLarge)
            Text("This also removes songs you shared with each other from both inboxes.")
            Button(onClick = { confirm = false; remove() }, Modifier.fillMaxWidth()) { Text("Remove friend") }
            TextButton(onClick = { confirm = false }, Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}

@Composable
private fun AccentPicker(selected: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        accents.forEachIndexed { index, (label, tint) ->
            Box(Modifier.weight(1f).height(48.dp).clip(CircleShape)
                .semantics { contentDescription = label }
                .selectable(selected == index, role = Role.RadioButton) { select(index) },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(34.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                    if (selected == index) Icon(painterResource(DowntifyIcons.Check), null, tint = Color.Black)
                }
            }
        }
    }
}
