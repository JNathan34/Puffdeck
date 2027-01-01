package com.henriquesebastiao.downtify.feature.social

import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.GetContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.henriquesebastiao.downtify.core.network.ProfileActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Path
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import java.text.NumberFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.SocialProfile
import com.henriquesebastiao.downtify.core.network.BannerCrop
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import com.henriquesebastiao.downtify.ui.common.asHandle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Photo(encoded: String, label: String, crop: BannerCrop? = null) {
    val bytes = if (encoded.length < 180_000) {
        remember(encoded) { runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() }
    } else key(encoded) {
        produceState<ByteArray?>(null) {
            value = withContext(Dispatchers.Default) {
                runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull()
            }
        }.value
    }
    if (bytes == null) return
    if (crop == null) AsyncImage(bytes, label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else AnimatedBanner(bytes, crop, label)
}

@Composable
internal fun Avatar(name: String, encoded: String, diameter: Dp) {
    Box(Modifier.size(diameter).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        if (encoded.isNotBlank()) Photo(encoded, "Profile photo")
        else Text(name.trim().split(" ").take(2).joinToString("") { it.take(1) }.uppercase(),
            color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, maxLines = 1,
            style = if (diameter > 60.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun ProfileBanner(profile: SocialProfile?, modifier: Modifier) {
    val tint = MaterialTheme.colorScheme.primary
    val shade = MaterialTheme.colorScheme.tertiary
    Box(modifier.background(Color(0xFF091618))) {
        if (profile != null && profile.banner.isNotBlank()) {
            Photo(profile.banner, "Profile banner", profile.bannerCrop)
        } else Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.linearGradient(listOf(tint.copy(.58f), shade.copy(.24f), Color.Transparent)))
            // Grooves and a ribbon of sound make a recognisable cover even without a photo.
            val centre = Offset(w * .76f, h * .56f)
            val radius = h * .84f
            drawCircle(Color(0xFF0A1116), radius, centre)
            repeat(27) { i ->
                drawCircle(shade.copy(if (i % 5 == 0) .24f else .09f), radius * (.34f + i * .024f),
                    centre, style = Stroke(.8.dp.toPx()))
            }
            drawCircle(tint, radius * .3f, centre)
            drawCircle(Color(0xFF091618), radius * .042f, centre)
            repeat(16) { i ->
                val y = h * (.22f + i * .03f)
                val line = Path().apply {
                    moveTo(0f, y)
                    cubicTo(w * .28f, y - h * .58f, w * .28f, h * (1.48f - i * .04f), w * .73f, h * 1.05f)
                }
                drawPath(line, tint.copy(.64f - i * .026f), style = Stroke(1.2.dp.toPx()))
            }
        }
    }
}

@Composable
private fun PhotoEdit(
    label: String, hasImage: Boolean, enabled: Boolean, modifier: Modifier,
    pick: () -> Unit, remove: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        IconButton(onClick = { if (hasImage) open = true else pick() }, enabled = enabled) {
            Box(Modifier.size(32.dp).background(colors.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_profile_pencil), "Edit " + label, Modifier.size(17.dp), tint = colors.onSurface)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(22.dp)) {
            DropdownMenuItem(text = { Text("Change " + label) }, onClick = { open = false; pick() })
            DropdownMenuItem(text = { Text("Remove " + label, color = colors.error) }, onClick = { open = false; remove() })
        }
    }
}

@Composable
private fun PlayingMeter(color: Color) {
    val transition = rememberInfiniteTransition(label = "Playing")
    val phase = transition.animateFloat(0f, 6.283185f,
        infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "Beat")
    Canvas(Modifier.size(14.dp)) {
        repeat(4) { i ->
            val x = size.width * (i + .5f) / 4
            val half = size.height * (.28f + .15f * kotlin.math.sin(phase.value * (1 + i % 2) + i * 2f))
            drawLine(color, Offset(x, center.y - half), Offset(x, center.y + half),
                strokeWidth = size.width / 7, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

@Composable
private fun ProfileSong(activity: ProfileActivity, tracks: List<Track>, play: (Track) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val song = remember(tracks, activity.title, activity.artist) {
        tracks.firstOrNull { it.displayTitle.equals(activity.title, true) && it.displayArtist.equals(activity.artist, true) }
    }
    val accent = if (activity.playing) colors.primary else colors.onSurfaceVariant
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape)
        .background(if (activity.playing) colors.primary.copy(alpha = .12f) else colors.surfaceContainer)
        .then(if (song != null) Modifier.clickable(onClickLabel = "Play ${activity.title}") { play(song) } else Modifier)
        .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (song != null) Artwork(LocalCoverUrls.current.track(song.id), null, Modifier.size(42.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (activity.playing) PlayingMeter(accent)
                Text(if (activity.playing) "Listening now" else "Last played",
                    style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(activity.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (activity.artist.isNotBlank()) Text(activity.artist, style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ProfileHero(
    profile: SocialProfile, editing: Boolean, own: Boolean, enabled: Boolean,
    activity: ProfileActivity?, tracks: List<Track>, play: (Track) -> Unit,
    editImage: (banner: Boolean, remove: Boolean) -> Unit, action: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val recent = activity?.takeIf { !own && it.title.isNotBlank() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().padding(bottom = if (recent != null) 82.dp else 58.dp).aspectRatio(2.5f).clip(RoundedCornerShape(24.dp))) {
                ProfileBanner(profile, Modifier.fillMaxSize())
                if (editing) PhotoEdit("banner", profile.banner.isNotBlank(), enabled,
                    Modifier.align(Alignment.TopEnd).padding(4.dp), { editImage(true, false) }, { editImage(true, true) })
            }
            Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp)) {
                Box(Modifier.background(colors.background, CircleShape).padding(4.dp)) {
                    Avatar(profile.displayName, profile.avatar, 88.dp)
                }
                if (!own && activity?.online == true) {
                    Box(Modifier.align(Alignment.BottomEnd).offset((-4).dp, (-4).dp)
                        .size(22.dp).background(colors.background, CircleShape).padding(3.dp)
                        .background(Color(0xFF24CF70), CircleShape).semantics { contentDescription = "Online" })
                }
                if (editing) PhotoEdit("profile picture", profile.avatar.isNotBlank(), enabled,
                    Modifier.align(Alignment.TopEnd).offset(6.dp, (-5).dp), { editImage(false, false) }, { editImage(false, true) })
            }
            if (recent != null) {
                Box(Modifier.align(Alignment.BottomEnd).padding(start = 110.dp)) {
                    ProfileSong(recent, tracks, play)
                }
            } else if (own && !editing) {
                FilledTonalButton(onClick = action, enabled = enabled,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(start = 116.dp).heightIn(min = 44.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    Icon(painterResource(R.drawable.ic_profile_pencil), null, Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Edit profile")
                }
            } else if (editing) {
                Text(profile.handle.asHandle(), Modifier.align(Alignment.BottomStart).padding(start = 120.dp, bottom = 10.dp),
                    style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!editing) {
            Text(profile.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(profile.handle.asHandle(), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (profile.bio.isNotBlank()) Text(profile.bio, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun count(n: Long) = NumberFormat.getIntegerInstance().format(n)

private fun duration(seconds: Long): String = when {
    seconds >= 36000 -> count(seconds / 3600) + "h"
    seconds >= 3600 -> (seconds / 3600).toString() + "h " + (seconds / 60 % 60) + "m"
    seconds in 1..59 -> "<1m"
    else -> (seconds / 60).toString() + "m"
}

@Composable
private fun ProfileStats(profile: SocialProfile, own: Boolean) {
    val totals = profile.totals?.takeIf { own || profile.shareStats }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val friends = if (profile.friends == 1) "1 friend" else count(profile.friends.toLong()) + " friends"
    if (totals == null) {
        Text(friends, Modifier.fillMaxWidth(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        return
    }
    Surface(shape = RoundedCornerShape(22.dp), color = colors.surfaceContainer,
        onClick = { expanded = !expanded }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                @Composable
                fun RowScope.stat(value: String, caption: String) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1,
                            autoSize = TextAutoSize.StepBased(13.sp, 22.sp, 1.sp))
                        Text(caption, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
                stat(count(totals.tracks), if (totals.tracks == 1L) "Song" else "Songs")
                VerticalDivider(Modifier.height(30.dp))
                stat(duration(totals.seconds), "Listening")
                VerticalDivider(Modifier.height(30.dp))
                stat(count(profile.friends.toLong()), if (profile.friends == 1) "Friend" else "Friends")
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    Text(count(totals.plays) + " plays  /  " + count(totals.artists) + " artists",
                        style = MaterialTheme.typography.titleSmall, color = colors.primary)
                    Text("All-time totals. Songs count once each. Listening time is estimated from the length of every recorded play.",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PinRow(index: Int, track: Track?, editing: Boolean, play: () -> Unit, moveUp: () -> Unit, unpin: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = track?.displayTitle ?: "Song unavailable"
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
        .clickable(enabled = track != null, onClickLabel = "Play " + title, onClick = play)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(LocalCoverUrls.current.track(track?.id), null, Modifier.size(48.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track?.displayArtist ?: "Missing from this library", style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
        }
        if (editing) {
            if (index > 0) IconButton(onClick = moveUp) {
                Icon(painterResource(DowntifyIcons.ArrowUpward), "Move " + title + " up", Modifier.size(20.dp))
            }
            IconButton(onClick = unpin) {
                Icon(painterResource(DowntifyIcons.Close), "Unpin " + title, Modifier.size(20.dp))
            }
        } else if (track != null) {
            Icon(painterResource(DowntifyIcons.Play), null, Modifier.padding(end = 10.dp).size(20.dp), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ProfileScreen(peer: Int, model: SocialViewModel, back: () -> Unit) {
    val own = peer == 0
    val profile = if (own) model.mine else model.visiting?.takeIf { it.first == peer }?.second
    val library by model.library.collectAsStateWithLifecycle()
    DisposableEffect(peer, model) {
        model.viewingProfile(peer)
        onDispose { model.viewingProfile(0) }
    }
    LaunchedEffect(peer, model) {
        snapshotFlow { model.busy }.first { !it }
        model.loadProfile(peer)
    }
    ProfileContent(
        profile = profile, own = own, tracks = library?.tracks.orEmpty(), busy = model.busy,
        message = model.message, back = back, retry = { model.loadProfile(peer) },
        save = model::saveProfile, play = model::play, playPins = model::playPins,
        activity = model.profileActivity?.takeIf { it.id == peer } ?: model.presence[peer]?.let {
            ProfileActivity(peer, true, it.title.isNotBlank(), it.title, it.artist)
        },
        remove = { model.removeFriend(peer, back) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileContent(
    profile: SocialProfile?, own: Boolean, tracks: List<Track>, busy: Boolean,
    message: String, back: () -> Unit, retry: () -> Unit,
    save: (SocialProfile, () -> Unit) -> Unit, play: (Track) -> Unit,
    remove: () -> Unit,
    playPins: (List<Track>, Int) -> Unit = { songs, index -> play(songs[index]) },
    activity: ProfileActivity? = null,
) {
    var draft by remember { mutableStateOf<SocialProfile?>(null) }
    var picking by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<PhotoSource?>(null) }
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
                source = withContext(Dispatchers.IO) { readPhoto(resolver, uri, banner) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: LargeBanner) {
                photoError = "Try a smaller GIF. Banners can be up to 8 MB and 2 megapixels, with a maximum side of 2048 pixels."
            } catch (_: Exception) {
                photoError = "Could not open this picture. Try a different photo."
            } finally {
                loading = false
            }
        }
    }
    source?.let { photo ->
        ProfileCrop(photo, loading, cancel = { source = null }) { crop ->
            loading = true
            scope.launch {
                try {
                    val data = withContext(Dispatchers.Default) { photo.encoded(crop) }
                    draft = if (banner) draft?.copy(banner = data, bannerCrop = photo.gifCrop(crop)) else draft?.copy(avatar = data)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    photoError = "Could not prepare this photo. Try a different picture."
                } finally {
                    loading = false
                    source = null
                }
            }
        }
        return
    }
    fun close() {
        when {
            picking -> picking = false
            editing -> if (!loading && !busy) {
                if (draft != profile) discard = true else { draft = null; photoError = "" }
            }
            else -> back()
        }
    }
    BackHandler(editing || picking) { close() }
    val selected = current?.pinnedSongs.orEmpty()
    val ordered = remember(tracks, selected) {
        selected.map { id -> tracks.find { it.id == id } }
    }
    val available = ordered.filterNotNull()
    val matches = remember(tracks, picking, editing, query, selected) {
        if (!picking) emptyList() else tracks.filter {
            (!editing || it.id !in selected) &&
                (it.displayTitle.contains(query, true) || it.displayArtist.contains(query, true))
        }
    }
    val profileList = rememberLazyListState()
    val editorList = rememberLazyListState()
    val title = when {
        picking -> "Pin a song"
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
            val list = if (picking) rememberLazyListState() else if (editing) editorList else profileList
            LaunchedEffect(message, photoError) {
                if (message.isNotEmpty() || photoError.isNotEmpty()) list.scrollToItem(0)
            }
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                LazyColumn(Modifier.widthIn(max = 620.dp).fillMaxSize().imePadding(), state = list,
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
                        if (matches.isEmpty()) item { Text("No matching library songs") }
                        items(matches) { song ->
                            MusicRow(song.displayTitle, song.displayArtist, song.id) {
                                draft = current.withSongs(selected + song.id)
                                picking = false
                            }
                        }
                        return@LazyColumn
                    }
                    item {
                        ProfileHero(current, editing, own, !loading && !busy, activity, tracks, play, editImage = { isBanner, clear ->
                            if (clear) draft = if (isBanner) current.copy(banner = "", bannerCrop = null) else current.copy(avatar = "")
                            else {
                                banner = isBanner
                                choose.launch("image/*")
                            }
                        }) {
                            draft = current
                            scope.launch { editorList.scrollToItem(0) }
                        }
                    }
                    if (editing) {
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
                    } else item { ProfileStats(current, own) }
                    if (editing || selected.isNotEmpty() || own) item {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Pinned songs", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold)
                                if (editing) Text(selected.size.toString() + if (current.pins == null) " / 1" else " / 3",
                                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else if (available.size > 1) TextButton(onClick = { playPins(available, 0) }) {
                                    Icon(painterResource(DowntifyIcons.Play), null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play all")
                                }
                            }
                            ordered.forEachIndexed { index, song ->
                                PinRow(index, song, editing,
                                    play = { if (song != null) playPins(available, available.indexOf(song)) },
                                    moveUp = {
                                        val next = selected.toMutableList()
                                        next.add(index - 1, next.removeAt(index))
                                        draft = current.withSongs(next)
                                    },
                                    unpin = { draft = current.withSongs(selected.filterIndexed { i, _ -> i != index }) },
                                )
                            }
                            if (editing && selected.size < (if (current.pins == null) 1 else 3)) {
                                TextButton(enabled = !busy && !loading, onClick = { query = ""; picking = true }) {
                                    Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Pin a song")
                                }
                            } else if (!editing && selected.isEmpty()) {
                                Text("Add your favourite songs in Edit profile.", style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (editing) current.shareActivity?.let { enabled ->
                        item {
                            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) {
                                    draft = current.copy(shareActivity = it)
                                }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Share listening activity", style = MaterialTheme.typography.titleMedium)
                                        Text("Let friends see when you’re online, what’s playing and your last song.",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = enabled, onCheckedChange = null)
                                }
                            }
                        }
                    }
                    if (editing) item {
                        if (current.pins == null) {
                            Text("This server supports one pin. Update Simply Sound Server for three pins and listening stats.",
                                style = MaterialTheme.typography.bodySmall)
                        } else {
                            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().toggleable(current.shareStats, role = Role.Switch) {
                                    draft = current.copy(shareStats = it)
                                }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Share listening stats", style = MaterialTheme.typography.titleMedium)
                                        Text("Let friends see your song, artist and play counts and estimated listening time.",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = current.shareStats, onCheckedChange = null)
                                }
                            }
                        }
                    }
                    if (editing) item {
                        Text("Only friends can see your full profile. Requests show your name, username and photo.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (!own) item {
                        TextButton(onClick = { confirm = true }, enabled = !busy) { Text("Remove friend") }
                    }
                }
            }
        }
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("Discard profile changes?") },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
        confirmButton = { TextButton(onClick = { draft = null; discard = false; photoError = "" }) { Text("Discard") } },
    )
    if (confirm && !own) PuffSheet({ confirm = false }) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Remove " + profile?.displayName + "?", style = MaterialTheme.typography.titleLarge)
            Text("This clears your conversation, attachments and shared songs for both of you.")
            Button(onClick = { confirm = false; remove() }, Modifier.fillMaxWidth()) { Text("Remove friend") }
            TextButton(onClick = { confirm = false }, Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}
